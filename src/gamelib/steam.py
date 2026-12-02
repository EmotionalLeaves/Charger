"""Steam Web API + Store API client and response parsing.

The API key only ever goes to api.steampowered.com, and it never appears in
an error message or log line: every error passes through `_scrub`.
"""
from __future__ import annotations

import re
import time
from dataclasses import dataclass, field
from urllib.parse import urlparse

API_HOST = "api.steampowered.com"
STORE_HOST = "store.steampowered.com"
TIMEOUT = 20.0


class SteamError(Exception):
    """A friendly, key-free error. `kind` is one of: offline, auth, private, notfound, other."""

    def __init__(self, message: str, kind: str = "other"):
        super().__init__(message)
        self.kind = kind


def _scrub(text: str) -> str:
    text = re.sub(r"(?i)(key=)[^&\s'\"]+", r"\1***", str(text))
    return re.sub(r"\b[0-9A-F]{32}\b", "***", text)


@dataclass
class OwnedGame:
    appid: int
    name: str
    playtime_forever: int = 0
    playtime_2weeks: int = 0
    rtime_last_played: int = 0
    img_icon_url: str = ""
    has_stats: bool = False


@dataclass
class AppDetails:
    appid: int
    ok: bool
    type: str = ""
    is_free: bool = False
    short_description: str = ""
    header_image: str = ""
    genres: list[str] = field(default_factory=list)
    categories: list[str] = field(default_factory=list)
    dlc: list[int] = field(default_factory=list)


# ---------------------------------------------------------------- parsing
def parse_vanity_input(text: str) -> tuple[str, str]:
    """Turn what the user typed into ("id", steamid64) or ("vanity", name)."""
    t = (text or "").strip().rstrip("/")
    if not t:
        raise ValueError("empty")
    m = re.search(r"steamcommunity\.com/profiles/(\d{17})", t)
    if m:
        return "id", m.group(1)
    m = re.search(r"steamcommunity\.com/id/([^/?#]+)", t)
    if m:
        return "vanity", m.group(1)
    if re.fullmatch(r"7656\d{13}", t):
        return "id", t
    if re.fullmatch(r"[A-Za-z0-9_-]{2,32}", t):
        return "vanity", t
    raise ValueError("not a profile")


def parse_resolve_vanity(data: dict) -> str | None:
    r = (data or {}).get("response", {})
    if r.get("success") == 1 and r.get("steamid"):
        return str(r["steamid"])
    return None


def parse_owned_games(data: dict) -> list[OwnedGame]:
    r = (data or {}).get("response", {}) or {}
    out = []
    for g in r.get("games", []) or []:
        try:
            out.append(OwnedGame(
                appid=int(g["appid"]),
                name=str(g.get("name") or f"App {g['appid']}"),
                playtime_forever=int(g.get("playtime_forever", 0) or 0),
                playtime_2weeks=int(g.get("playtime_2weeks", 0) or 0),
                rtime_last_played=int(g.get("rtime_last_played", 0) or 0),
                img_icon_url=str(g.get("img_icon_url") or ""),
                has_stats=bool(g.get("has_community_visible_stats", False)),
            ))
        except (KeyError, TypeError, ValueError):
            continue
    return out


def owned_games_hidden(data: dict) -> bool:
    """Steam returns an empty `response` when Game details are private."""
    r = (data or {}).get("response", None)
    return r is None or (isinstance(r, dict) and "games" not in r and not r.get("game_count"))


def parse_player_summary(data: dict) -> dict:
    players = ((data or {}).get("response", {}) or {}).get("players", []) or []
    return players[0] if players else {}


def parse_appdetails(appid: int, data: dict) -> AppDetails:
    entry = (data or {}).get(str(appid)) or {}
    if not entry.get("success"):
        return AppDetails(appid=appid, ok=False)
    d = entry.get("data") or {}
    return AppDetails(
        appid=appid,
        ok=True,
        type=str(d.get("type") or ""),
        is_free=bool(d.get("is_free", False)),
        short_description=_strip_html(str(d.get("short_description") or "")),
        header_image=str(d.get("header_image") or ""),
        genres=[str(x.get("description", "")) for x in d.get("genres", []) or [] if x.get("description")],
        categories=[str(x.get("description", "")) for x in d.get("categories", []) or [] if x.get("description")],
        dlc=[int(x) for x in d.get("dlc", []) or [] if str(x).isdigit()],
    )


STORE_TYPE = {0: "game", 1: "demo", 4: "dlc", 6: "software", 7: "video", 8: "hardware", 11: "music"}


def parse_tag_list(data: dict) -> dict[int, str]:
    tags = ((data or {}).get("response") or {}).get("tags") or []
    return {int(t["tagid"]): str(t["name"]).strip() for t in tags if "tagid" in t and t.get("name")}


def parse_store_items(data: dict, tag_names: dict[int, str]) -> dict[int, dict]:
    """IStoreBrowseService/GetItems -> {appid: {tags:[names by weight], type, is_free}}."""
    out = {}
    for it in ((data or {}).get("response") or {}).get("store_items") or []:
        appid = it.get("appid") or it.get("id")
        if not appid or not it.get("success", 1) == 1:
            continue
        tags = sorted(it.get("tags") or [], key=lambda t: -int(t.get("weight", 0)))
        names = [tag_names[int(t["tagid"])] for t in tags if int(t.get("tagid", -1)) in tag_names]
        out[int(appid)] = {"tags": names, "type": STORE_TYPE.get(it.get("type"), ""),
                           "is_free": bool(it.get("is_free", False))}
    return out


def parse_steamspy_tags(data: dict) -> list[str]:
    tags = (data or {}).get("tags") or {}
    if isinstance(tags, dict):
        return [k for k, _ in sorted(tags.items(), key=lambda kv: -int(kv[1] or 0))][:20]
    return []


def parse_achievements(player: dict, schema: dict | None = None) -> dict:
    """Returns {achieved, total, items:[{name, achieved}]}. Empty total = game has none / hidden."""
    ps = (player or {}).get("playerstats", {}) or {}
    names, icons = {}, {}
    for a in (((schema or {}).get("game") or {}).get("availableGameStats") or {}).get("achievements", []) or []:
        names[a.get("name")] = a.get("displayName") or a.get("name")
        icons[a.get("name")] = (a.get("icon") or "", a.get("icongray") or "")
    items = []
    for a in ps.get("achievements", []) or []:
        api = a.get("apiname")
        got = bool(a.get("achieved"))
        icon = icons.get(api, ("", ""))
        items.append({"name": names.get(api, api), "achieved": got, "icon": icon[0] if got else icon[1],
                      "at": int(a.get("unlocktime") or 0)})
    return {"achieved": sum(1 for i in items if i["achieved"]), "total": len(items), "items": items}


def _strip_html(s: str) -> str:
    s = re.sub(r"<[^>]+>", "", s)
    return (s.replace("&quot;", '"').replace("&amp;", "&").replace("&#39;", "'")
            .replace("&lt;", "<").replace("&gt;", ">").strip())


# ---------------------------------------------------------------- images
def cover_url(appid: int) -> str:
    return f"https://shared.cloudflare.steamstatic.com/store_item_assets/steam/apps/{appid}/library_600x900.jpg"


def header_url(appid: int) -> str:
    return f"https://shared.cloudflare.steamstatic.com/store_item_assets/steam/apps/{appid}/header.jpg"


def capsule_url(appid: int) -> str:
    return f"https://shared.cloudflare.steamstatic.com/store_item_assets/steam/apps/{appid}/capsule_184x69.jpg"


def run_url(appid: int) -> str:
    return f"steam://rungameid/{appid}"


def store_url(appid: int) -> str:
    return f"https://store.steampowered.com/app/{appid}/"


# ---------------------------------------------------------------- client
class SteamClient:
    def __init__(self, api_key: str, http=None):
        self.api_key = (api_key or "").strip()
        self._http = http
        self._last_store = 0.0
        self.store_gap = 1.6  # seconds between store calls (Steam allows ~200 per 5 min)

    def _client(self):
        if self._http is None:
            import httpx
            self._http = httpx.Client(timeout=TIMEOUT, follow_redirects=True,
                                      headers={"User-Agent": "GameLibrary/1.0"})
        return self._http

    def _get(self, url: str, params: dict, *, with_key: bool) -> dict:
        host = urlparse(url).hostname
        params = dict(params)
        if with_key:
            if host != API_HOST:  # hard guard: the key never leaves Steam's API host
                raise SteamError("refusing to send key", "other")
            params["key"] = self.api_key
        try:
            r = self._client().get(url, params=params)
        except Exception as e:  # httpx errors include the URL; never surface it
            name = type(e).__name__
            kind = "offline" if any(w in name for w in ("Connect", "Timeout", "Network")) else "other"
            raise SteamError("Couldn't reach Steam" if kind == "offline" else _scrub(f"Steam request failed ({name})"), kind) from None
        if r.status_code in (401, 403):
            raise SteamError("Steam didn't accept the API key", "auth")
        if r.status_code == 429:
            raise SteamError("Steam asked us to slow down", "other")
        if r.status_code >= 400:
            raise SteamError(f"Steam answered {r.status_code}", "notfound" if r.status_code == 404 else "other")
        try:
            return r.json()
        except Exception:
            raise SteamError("Steam sent something unexpected", "other") from None

    def _api(self, path: str, **params) -> dict:
        return self._get(f"https://{API_HOST}/{path}", params, with_key=True)

    def _store_wait(self):
        gap = time.monotonic() - self._last_store
        if gap < self.store_gap:
            time.sleep(self.store_gap - gap)
        self._last_store = time.monotonic()

    # -- API calls
    def resolve(self, text: str) -> str:
        kind, value = parse_vanity_input(text)
        if kind == "id":
            return value
        sid = parse_resolve_vanity(self._api("ISteamUser/ResolveVanityURL/v1/", vanityurl=value))
        if not sid:
            raise SteamError("Couldn't find that Steam profile", "notfound")
        return sid

    def player_summary(self, steamid: str) -> dict:
        return parse_player_summary(self._api("ISteamUser/GetPlayerSummaries/v2/", steamids=steamid))

    def owned_games_raw(self, steamid: str) -> dict:
        return self._api("IPlayerService/GetOwnedGames/v1/", steamid=steamid,
                         include_appinfo=1, include_played_free_games=1, format="json")

    def recent_raw(self, steamid: str) -> dict:
        return self._api("IPlayerService/GetRecentlyPlayedGames/v1/", steamid=steamid, format="json")

    def achievements(self, steamid: str, appid: int) -> dict:
        try:
            player = self._api("ISteamUserStats/GetPlayerAchievements/v1/", steamid=steamid, appid=appid, l="english")
        except SteamError as e:
            if e.kind in ("notfound", "other", "auth"):
                return {"achieved": 0, "total": 0, "items": []}
            raise
        try:
            schema = self._api("ISteamUserStats/GetSchemaForGame/v2/", appid=appid, l="english")
        except SteamError:
            schema = None
        return parse_achievements(player, schema)

    def appdetails(self, appid: int) -> AppDetails:
        self._store_wait()
        data = self._get(f"https://{STORE_HOST}/api/appdetails", {"appids": appid, "l": "english"}, with_key=False)
        return parse_appdetails(appid, data)

    def tag_names(self) -> dict[int, str]:
        return parse_tag_list(self._get(f"https://{API_HOST}/IStoreService/GetTagList/v1/",
                                        {"language": "english"}, with_key=False))

    def store_items(self, appids: list[int], tag_names: dict[int, str]) -> dict[int, dict]:
        """Official store tags for up to ~50 apps in one request. No key needed."""
        q = {"ids": [{"appid": int(a)} for a in appids],
             "context": {"language": "english", "country_code": "US"},
             "data_request": {"include_tag_count": 20}}
        import json as _json
        data = self._get(f"https://{API_HOST}/IStoreBrowseService/GetItems/v1/",
                         {"input_json": _json.dumps(q, separators=(",", ":"))}, with_key=False)
        return parse_store_items(data, tag_names)

    def steamspy_tags(self, appid: int) -> list[str]:
        try:
            data = self._get("https://steamspy.com/api.php", {"request": "appdetails", "appid": appid}, with_key=False)
        except SteamError:
            return []
        return parse_steamspy_tags(data)
