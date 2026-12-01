"""Self-update from GitHub Releases.

The repo is public, so no key is needed. If a read-only key is baked in at
build time (private repo), it is only ever sent to api.github.com and is
dropped before following the redirect to the download CDN.
"""
from __future__ import annotations

import hashlib
import re
from dataclasses import dataclass
from urllib.parse import urlparse

API_HOST = "api.github.com"

try:  # generated in CI
    from . import _build_config as _cfg  # type: ignore
    REPO = getattr(_cfg, "REPO", "EmotionalLeaves/Charger")
    UPDATE_TOKEN = getattr(_cfg, "UPDATE_TOKEN", "")
except Exception:  # local runs and tests
    REPO = "EmotionalLeaves/Charger"
    UPDATE_TOKEN = ""


def releases_page(repo: str = REPO) -> str:
    return f"https://github.com/{repo}/releases"


def latest_url(repo: str = REPO) -> str:
    return f"https://{API_HOST}/repos/{repo}/releases/latest"


def parse_version(tag: str) -> tuple[int, ...]:
    m = re.match(r"v?(\d+(?:\.\d+)*)", (tag or "").strip())
    if not m:
        return (0,)
    return tuple(int(x) for x in m.group(1).split("."))


def is_newer(tag: str, current: str) -> bool:
    a, b = parse_version(tag), parse_version(current)
    n = max(len(a), len(b))
    return a + (0,) * (n - len(a)) > b + (0,) * (n - len(b))


@dataclass
class Update:
    version: str
    note: str
    download_url: str  # what to open / fetch
    needs_auth: bool
    sha256: str | None
    page: str


def headers_for(url: str, token: str | None) -> dict:
    """The only place auth headers are built. Key goes to api.github.com only."""
    h = {"Accept": "application/vnd.github+json", "User-Agent": "GameLibrary"}
    if token and urlparse(url).hostname == API_HOST and urlparse(url).scheme == "https":
        h["Authorization"] = f"Bearer {token}"
    return h


def pick_asset(release: dict, token: str | None) -> tuple[str, bool, str | None] | None:
    """Choose the APK and the URL to use: API asset url with a key, public link without."""
    for a in release.get("assets", []) or []:
        name = str(a.get("name", ""))
        if name.lower().endswith(".apk"):
            digest = a.get("digest") or ""
            sha = digest.split(":", 1)[1] if digest.startswith("sha256:") else None
            if token and a.get("url"):
                return a["url"], True, sha
            if a.get("browser_download_url"):
                return a["browser_download_url"], False, sha
    return None


def one_line_note(body: str) -> str:
    for line in (body or "").splitlines():
        line = line.strip().lstrip("-*# ").strip()
        if line and not line.lower().startswith(("sha-256", "install")):
            return line[:140]
    return ""


def parse_release(release: dict, current: str, token: str | None, repo: str = REPO) -> Update | None:
    tag = str(release.get("tag_name", ""))
    if release.get("draft") or release.get("prerelease") or not is_newer(tag, current):
        return None
    chosen = pick_asset(release, token)
    if not chosen:
        return None
    url, auth, sha = chosen
    return Update(version=tag.lstrip("v"), note=one_line_note(release.get("body", "")),
                  download_url=url, needs_auth=auth, sha256=sha, page=releases_page(repo))


class UpdateStatus:
    OK = "ok"
    NONE = "none"
    OFFLINE = "offline"
    NEEDS_PAGE = "page"  # missing/expired key or private repo: show "Open Releases page"


def check(current: str, *, http=None, token: str | None = UPDATE_TOKEN, repo: str = REPO) -> tuple[str, Update | None]:
    """Returns (status, update). Never raises."""
    try:
        import httpx
        client = http or httpx.Client(timeout=15.0, follow_redirects=False)
        url = latest_url(repo)
        r = client.get(url, headers=headers_for(url, token))
    except Exception:
        return UpdateStatus.OFFLINE, None
    if r.status_code in (401, 403, 404):
        return UpdateStatus.NEEDS_PAGE, None
    if r.status_code != 200:
        return UpdateStatus.OFFLINE, None
    try:
        upd = parse_release(r.json(), current, token, repo)
    except Exception:
        return UpdateStatus.OFFLINE, None
    return (UpdateStatus.OK, upd) if upd else (UpdateStatus.NONE, None)


def download(update: Update, dest: str, *, http=None, token: str | None = UPDATE_TOKEN) -> bool:
    """Download with manual redirect handling: auth only on api.github.com, none on the CDN.
    Verifies SHA-256 when the release publishes one."""
    import httpx
    client = http or httpx.Client(timeout=60.0, follow_redirects=False)
    url = update.download_url
    h = headers_for(url, token if update.needs_auth else None)
    h["Accept"] = "application/octet-stream"
    for _ in range(5):
        r = client.get(url, headers=h)
        if r.status_code in (301, 302, 303, 307, 308):
            url = r.headers["location"]
            h = {"Accept": "application/octet-stream", "User-Agent": "GameLibrary"}  # drop auth for the CDN
            continue
        break
    if r.status_code != 200:
        return False
    data = r.content
    if update.sha256 and hashlib.sha256(data).hexdigest().lower() != update.sha256.lower():
        return False
    with open(dest, "wb") as f:
        f.write(data)
    return True
