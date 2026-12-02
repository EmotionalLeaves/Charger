"""Glue between Steam and the local database."""
from __future__ import annotations

import json
import time
from dataclasses import dataclass

from . import genres
from .db import DB
from .logic import GameView, snapshot_rows
from .steam import SteamClient, SteamError, owned_games_hidden, parse_owned_games

SYNC_GAP = 30 * 60
COMEBACK_GAP = 60 * 86400  # "Comeback": playing a game again after two months away
DETAILS_MAX_AGE = 30 * 86400
ACH_MAX_AGE = 6 * 3600


@dataclass
class SyncResult:
    ran: bool
    count: int = 0
    hidden: bool = False
    error: SteamError | None = None
    gains: dict | None = None  # appid -> minutes played since the previous sync
    discoveries: list | None = None  # first time ever played (playtime went from 0 to >0)
    comebacks: list | None = None    # played again after 60+ days away


def store_owned(db: DB, raw: dict, now: int | None = None) -> SyncResult:
    now = now or int(time.time())
    if owned_games_hidden(raw):
        return SyncResult(ran=True, count=0, hidden=True)
    games = parse_owned_games(raw)
    prev = {r[0]: (r[1], r[2]) for r in db.q("SELECT appid, playtime_forever, rtime_last_played FROM games")}
    rows = [(g.appid, g.name, g.playtime_forever, g.playtime_2weeks, g.rtime_last_played, g.img_icon_url,
             int(g.has_stats), now, now) for g in games]
    db.xmany(
        "INSERT INTO games(appid,name,playtime_forever,playtime_2weeks,rtime_last_played,img_icon_url,has_stats,"
        "first_seen,last_seen) VALUES(?,?,?,?,?,?,?,?,?) ON CONFLICT(appid) DO UPDATE SET name=excluded.name, "
        "playtime_forever=excluded.playtime_forever, playtime_2weeks=excluded.playtime_2weeks, "
        "rtime_last_played=excluded.rtime_last_played, img_icon_url=excluded.img_icon_url, "
        "has_stats=excluded.has_stats, last_seen=excluded.last_seen",
        rows,
    )
    # playtime history: only store what changed
    last = {r["appid"]: r["p"] for r in db.q(
        "SELECT appid, playtime_forever AS p FROM snapshots s WHERE taken_at = "
        "(SELECT MAX(taken_at) FROM snapshots WHERE appid = s.appid)")}
    current = {g.appid: g.playtime_forever for g in games}
    changed = snapshot_rows(current, last)
    if changed:
        db.xmany("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,?)",
                 [(a, now, p) for a, p in changed])
    db.set("last_sync", now)
    gains = {a: p - last[a] for a, p in changed if a in last and p > last[a]}
    discoveries = [g.appid for g in games if g.appid in prev and prev[g.appid][0] == 0 and g.playtime_forever > 0]
    comebacks = [g.appid for g in games if g.appid in prev and prev[g.appid][0] > 0
                 and g.playtime_forever > prev[g.appid][0] and prev[g.appid][1]
                 and g.rtime_last_played - prev[g.appid][1] > COMEBACK_GAP]
    return SyncResult(ran=True, count=len(games), gains=gains, discoveries=discoveries, comebacks=comebacks)


def sync_library(db: DB, client: SteamClient, steamid: str, *, force: bool = False) -> SyncResult:
    last = db.get("last_sync", 0) or 0
    if not force and time.time() - last < SYNC_GAP:
        return SyncResult(ran=False, count=db.one("SELECT COUNT(*) FROM games")[0])
    try:
        raw = client.owned_games_raw(steamid)
    except SteamError as e:
        return SyncResult(ran=False, error=e, count=db.one("SELECT COUNT(*) FROM games")[0])
    return store_owned(db, raw)


def pending_details(db: DB, now: int | None = None) -> list[int]:
    now = now or int(time.time())
    rows = db.q(
        "SELECT g.appid FROM games g LEFT JOIN appdetails d ON d.appid = g.appid "
        "WHERE d.appid IS NULL OR d.fetched_at < ? ORDER BY g.playtime_forever DESC",
        (now - DETAILS_MAX_AGE,))
    return [r[0] for r in rows]


def save_details(db: DB, details, tags: list[str], now: int | None = None) -> None:
    now = now or int(time.time())
    db.x(
        "INSERT INTO appdetails(appid,fetched_at,ok,type,is_free,short_description,header_image,genres,categories,"
        "tags,dlc) VALUES(?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(appid) DO UPDATE SET fetched_at=excluded.fetched_at,"
        "ok=excluded.ok,type=excluded.type,is_free=excluded.is_free,short_description=excluded.short_description,"
        "header_image=excluded.header_image,genres=excluded.genres,categories=excluded.categories,"
        "tags=excluded.tags,dlc=excluded.dlc",
        (details.appid, now, int(details.ok), details.type, int(details.is_free), details.short_description,
         details.header_image, json.dumps(details.genres), json.dumps(details.categories), json.dumps(tags),
         json.dumps(details.dlc)),
    )


def enrich_one(db: DB, client: SteamClient, appid: int) -> None:
    """Store details (description, DLC, genres). Tags come from the batched tags pass."""
    save_details(db, client.appdetails(appid), [])


TAG_BATCH = 50  # GetItems handles this many ids per request comfortably
TAGS_MAX_AGE = 30 * 86400


def pending_tags(db: DB, now: int | None = None) -> list[int]:
    now = now or int(time.time())
    return [r[0] for r in db.q(
        "SELECT g.appid FROM games g LEFT JOIN store_tags t ON t.appid=g.appid "
        "WHERE t.appid IS NULL OR t.fetched_at < ? ORDER BY g.playtime_forever DESC", (now - TAGS_MAX_AGE,))]


def save_store_items(db: DB, appids: list[int], items: dict[int, dict], now: int | None = None) -> None:
    now = now or int(time.time())
    rows = []
    for a in appids:
        it = items.get(a) or {"tags": [], "type": "", "is_free": False}
        rows.append((a, now, it["type"], int(it["is_free"]), json.dumps(it["tags"])))
    db.xmany("INSERT INTO store_tags(appid,fetched_at,type,is_free,tags) VALUES(?,?,?,?,?) ON CONFLICT(appid) DO "
             "UPDATE SET fetched_at=excluded.fetched_at,type=excluded.type,is_free=excluded.is_free,tags=excluded.tags",
             rows)


def tags_pass(db: DB, client: SteamClient) -> int:
    """Fetch official tags for every game that lacks them. Returns how many apps were updated."""
    todo = pending_tags(db)
    if not todo:
        return 0
    names = db.get("tag_names_cache") or {}
    if not names or time.time() - (db.get("tag_names_at", 0) or 0) > TAGS_MAX_AGE:
        fresh = client.tag_names()
        if fresh:
            names = {str(k): v for k, v in fresh.items()}
            db.set("tag_names_cache", names)
            db.set("tag_names_at", int(time.time()))
    tag_names = {int(k): v for k, v in names.items()}
    done = 0
    for i in range(0, len(todo), TAG_BATCH):
        chunk = todo[i:i + TAG_BATCH]
        items = client.store_items(chunk, tag_names)
        save_store_items(db, chunk, items)
        done += len(chunk)
    return done


def _j(s):
    try:
        return json.loads(s) if s else []
    except ValueError:
        return []


def load_games(db: DB) -> list[GameView]:
    rows = db.q(
        "SELECT g.*, d.ok, d.type, d.is_free, d.genres, d.categories, d.tags, u.status, u.group_override, "
        "t.tags AS stags, t.type AS stype, t.is_free AS sfree "
        "FROM games g LEFT JOIN appdetails d ON d.appid=g.appid LEFT JOIN user_game u ON u.appid=g.appid "
        "LEFT JOIN store_tags t ON t.appid=g.appid")
    out = []
    for r in rows:
        stags = _j(r["stags"])
        tags = stags or _j(r["tags"])
        app_type = (r["type"] if r["ok"] else "") or r["stype"] or ""
        is_free = bool(r["is_free"]) if r["ok"] else bool(r["sfree"])
        if r["ok"] is None and not stags and not r["group_override"]:
            root = genres.root_for(r["name"])
            group = genres.tool_subgroup(r["name"]) if root == genres.ROOT_TOOLS else (
                "Demos & Prologues" if root == genres.ROOT_DEMOS else genres.UNSORTED)
        else:
            root, group = genres.classify(r["name"], app_type=app_type, is_free=is_free,
                                          genres=_j(r["genres"]), categories=_j(r["categories"]),
                                          tags=tags, override=r["group_override"])
        out.append(GameView(appid=r["appid"], name=r["name"], playtime=r["playtime_forever"],
                            last_played=r["rtime_last_played"], root=root, group=group, status=r["status"],
                            first_seen=r["first_seen"], recent=r["playtime_2weeks"], tags=tuple(tags)))
    out.sort(key=lambda g: g.name.lower())
    return out


def details(db: DB, appid: int) -> dict:
    r = db.one("SELECT * FROM appdetails WHERE appid=?", (appid,))
    if not r:
        return {}
    d = dict(r)
    for k in ("genres", "categories", "tags", "dlc"):
        d[k] = _j(d[k])
    return d


def dlc_total(db: DB) -> int:
    n = 0
    for r in db.q("SELECT dlc FROM appdetails WHERE ok=1"):
        n += len(_j(r[0]))
    return n


def cached_achievements(db: DB, appid: int) -> dict | None:
    r = db.one("SELECT * FROM achievements WHERE appid=?", (appid,))
    return dict(r) if r else None


def refresh_achievements(db: DB, client: SteamClient, steamid: str, appid: int) -> tuple[dict, int | None]:
    """Returns (row, milestone) where milestone is a newly crossed 25/50/75/100 %."""
    prev = cached_achievements(db, appid)
    if prev and time.time() - prev["fetched_at"] < ACH_MAX_AGE:
        return prev, None
    a = client.achievements(steamid, appid)
    pct = int(100 * a["achieved"] / a["total"]) if a["total"] else 0
    best = prev["best_seen_pct"] if prev else None
    milestone = None
    if best is not None:
        for m in (100, 75, 50, 25):
            if best < m <= pct:
                milestone = m
                break
    db.x("INSERT INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(?,?,?,?,?,?) "
         "ON CONFLICT(appid) DO UPDATE SET fetched_at=excluded.fetched_at, achieved=excluded.achieved, "
         "total=excluded.total, best_seen_pct=MAX(best_seen_pct, excluded.best_seen_pct), detail=excluded.detail",
         (appid, int(time.time()), a["achieved"], a["total"], pct, json.dumps(a["items"][:300])))
    return cached_achievements(db, appid), milestone


def snapshots(db: DB, since: int = 0) -> list[tuple[int, int, int]]:
    return [(r[0], r[1], r[2]) for r in db.q(
        "SELECT appid, taken_at, playtime_forever FROM snapshots WHERE taken_at >= ? OR appid IN "
        "(SELECT appid FROM snapshots WHERE taken_at >= ?) ORDER BY appid, taken_at", (since, since))]
