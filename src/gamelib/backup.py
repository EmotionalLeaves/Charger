"""Backup of the things only you created (statuses, notes, feelings, moods, sessions, goal).

The Steam key is never included. Restoring merges: it never deletes anything.
"""
from __future__ import annotations

import json
import time

from .db import DB

FORMAT = "game-library-backup"
VERSION = 1
SAFE_SETTINGS = ("weekly_goal", "session_minutes", "library_mode", "last_mood", "list_sort", "list_grid")


def export(db: DB) -> dict:
    return {
        "format": FORMAT,
        "version": VERSION,
        "exported_at": int(time.time()),
        "user_game": [dict(r) for r in db.q("SELECT * FROM user_game")],
        "sessions": [dict(r) for r in db.q("SELECT appid, started_at, planned_min, mood_before, mood_after, ended_at "
                                            "FROM sessions")],
        "settings": {k: db.get(k) for k in SAFE_SETTINGS if db.get(k) is not None},
        "xp_events": [dict(r) for r in db.q("SELECT kind, ref, amount, appid, label, at FROM xp_events")],
        "activity": [dict(r) for r in db.q("SELECT kind, appid, at, meta FROM activity")],
        "badges": [dict(r) for r in db.q("SELECT id, earned_at FROM badges")],
    }


def export_bytes(db: DB) -> bytes:
    return json.dumps(export(db), indent=1).encode("utf-8")


def restore(db: DB, data: dict) -> tuple[int, int]:
    """Merge a backup into the database. Returns (games restored, sessions added)."""
    if not isinstance(data, dict) or data.get("format") != FORMAT:
        raise ValueError("not a Game Library backup")
    games = 0
    for ug in data.get("user_game", []) or []:
        try:
            appid = int(ug["appid"])
        except (KeyError, TypeError, ValueError):
            continue
        current = db.user_game(appid)
        fields = {k: ug.get(k) for k in ("status", "notes", "feel", "group_override")
                  if ug.get(k) not in (None, "") and current.get(k) in (None, "")}
        if fields:
            db.update_user_game(appid, **fields)
            games += 1
    existing = {(r[0], r[1]) for r in db.q("SELECT appid, started_at FROM sessions")}
    added = 0
    for s in data.get("sessions", []) or []:
        try:
            key = (int(s["appid"]), int(s["started_at"]))
        except (KeyError, TypeError, ValueError):
            continue
        if key in existing:
            continue
        db.x("INSERT INTO sessions(appid,started_at,planned_min,mood_before,mood_after,ended_at) VALUES(?,?,?,?,?,?)",
             (key[0], key[1], int(s.get("planned_min") or 15), s.get("mood_before"), s.get("mood_after"),
              s.get("ended_at") or key[1]))
        existing.add(key)
        added += 1
    for e in data.get("xp_events", []) or []:
        try:
            db.x("INSERT OR IGNORE INTO xp_events(kind, ref, amount, appid, label, at) VALUES(?,?,?,?,?,?)",
                 (e["kind"], e["ref"], int(e["amount"]), e.get("appid"), e.get("label"), int(e["at"])))
        except (KeyError, TypeError, ValueError):
            continue
    have_act = {(r[0], r[1], r[2]) for r in db.q("SELECT kind, appid, at FROM activity")}
    for a in data.get("activity", []) or []:
        key = (a.get("kind"), a.get("appid"), a.get("at"))
        if a.get("kind") and a.get("at") and key not in have_act:
            db.x("INSERT INTO activity(kind, appid, at, meta) VALUES(?,?,?,?)", (key[0], key[1], key[2], a.get("meta")))
            have_act.add(key)
    for b in data.get("badges", []) or []:
        if b.get("id"):
            db.x("INSERT OR IGNORE INTO badges(id, earned_at) VALUES(?,?)", (b["id"], int(b.get("earned_at") or 0)))
    for k, v in (data.get("settings") or {}).items():
        if k in SAFE_SETTINGS and db.get(k) is None:
            db.set(k, v)
    return games, added
