"""SQLite storage with forward-only migrations.

Every schema change is a new entry in MIGRATIONS. Never edit or remove an old
entry: phones that already ran it would skip the change, and phones that did
not would lose data.
"""
from __future__ import annotations

import json
import os
import sqlite3
import threading
import time
from pathlib import Path

MIGRATIONS: list[str] = [
    # 1: first schema
    """
    CREATE TABLE IF NOT EXISTS settings (
        key TEXT PRIMARY KEY,
        value TEXT
    );
    CREATE TABLE IF NOT EXISTS games (
        appid INTEGER PRIMARY KEY,
        name TEXT NOT NULL,
        playtime_forever INTEGER NOT NULL DEFAULT 0,
        playtime_2weeks INTEGER NOT NULL DEFAULT 0,
        rtime_last_played INTEGER NOT NULL DEFAULT 0,
        img_icon_url TEXT,
        has_stats INTEGER NOT NULL DEFAULT 0,
        first_seen INTEGER NOT NULL,
        last_seen INTEGER NOT NULL
    );
    CREATE TABLE IF NOT EXISTS appdetails (
        appid INTEGER PRIMARY KEY,
        fetched_at INTEGER NOT NULL,
        ok INTEGER NOT NULL DEFAULT 0,
        type TEXT,
        is_free INTEGER NOT NULL DEFAULT 0,
        short_description TEXT,
        header_image TEXT,
        genres TEXT,
        categories TEXT,
        tags TEXT,
        dlc TEXT
    );
    CREATE TABLE IF NOT EXISTS user_game (
        appid INTEGER PRIMARY KEY,
        status TEXT,
        notes TEXT,
        feel INTEGER,
        group_override TEXT,
        status_changed INTEGER
    );
    CREATE TABLE IF NOT EXISTS snapshots (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        appid INTEGER NOT NULL,
        taken_at INTEGER NOT NULL,
        playtime_forever INTEGER NOT NULL
    );
    CREATE INDEX IF NOT EXISTS idx_snap_app ON snapshots(appid, taken_at);
    CREATE TABLE IF NOT EXISTS sessions (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        appid INTEGER NOT NULL,
        started_at INTEGER NOT NULL,
        planned_min INTEGER NOT NULL DEFAULT 15,
        mood_before INTEGER,
        mood_after INTEGER,
        ended_at INTEGER
    );
    CREATE TABLE IF NOT EXISTS achievements (
        appid INTEGER PRIMARY KEY,
        fetched_at INTEGER NOT NULL,
        achieved INTEGER NOT NULL,
        total INTEGER NOT NULL,
        best_seen_pct INTEGER NOT NULL DEFAULT 0,
        detail TEXT
    );
    CREATE TABLE IF NOT EXISTS dlc_names (
        appid INTEGER PRIMARY KEY,
        parent INTEGER NOT NULL,
        name TEXT NOT NULL
    );
    """,
    # 2: official Steam store tags, fetched in batches (fast genre sorting)
    """
    CREATE TABLE IF NOT EXISTS store_tags (
        appid INTEGER PRIMARY KEY,
        fetched_at INTEGER NOT NULL,
        type TEXT,
        is_free INTEGER NOT NULL DEFAULT 0,
        tags TEXT
    );
    """,
    # 3: rewards. XP ledger (each ref counted once), activity log for quests/badges, earned badges
    """
    CREATE TABLE IF NOT EXISTS xp_events (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        kind TEXT NOT NULL,
        ref TEXT NOT NULL UNIQUE,
        amount INTEGER NOT NULL,
        appid INTEGER,
        label TEXT,
        at INTEGER NOT NULL
    );
    CREATE TABLE IF NOT EXISTS activity (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        kind TEXT NOT NULL,
        appid INTEGER,
        at INTEGER NOT NULL,
        meta TEXT
    );
    CREATE INDEX IF NOT EXISTS idx_activity ON activity(kind, at);
    CREATE TABLE IF NOT EXISTS badges (
        id TEXT PRIMARY KEY,
        earned_at INTEGER NOT NULL
    );
    """,
    # 4: "where I left off" note per session
    """
    ALTER TABLE sessions ADD COLUMN note TEXT;
    """,
]


def default_db_path() -> Path:
    base = os.getenv("FLET_APP_STORAGE_DATA") or os.path.join(Path.home(), ".gamelibrary")
    Path(base).mkdir(parents=True, exist_ok=True)
    return Path(base) / "gamelibrary.db"


class DB:
    """Thread-safe thin wrapper. All writes go through one lock."""

    def __init__(self, path: str | os.PathLike | None = None):
        self.path = str(path or default_db_path())
        self._lock = threading.RLock()
        self.conn = sqlite3.connect(self.path, check_same_thread=False)
        self.conn.row_factory = sqlite3.Row
        self.conn.execute("PRAGMA journal_mode=WAL")
        self.migrate()

    # ---- migrations -------------------------------------------------
    def schema_version(self) -> int:
        return self.conn.execute("PRAGMA user_version").fetchone()[0]

    def migrate(self) -> None:
        with self._lock:
            current = self.schema_version()
            for i, sql in enumerate(MIGRATIONS[current:], start=current + 1):
                try:
                    self.conn.execute("BEGIN")
                    for stmt in [s for s in sql.split(";") if s.strip()]:
                        self.conn.execute(stmt)
                    self.conn.execute(f"PRAGMA user_version = {i}")
                    self.conn.execute("COMMIT")
                except Exception:
                    self.conn.execute("ROLLBACK")
                    raise

    # ---- helpers ------------------------------------------------------
    def q(self, sql: str, args: tuple | list = ()) -> list[sqlite3.Row]:
        with self._lock:
            return self.conn.execute(sql, args).fetchall()

    def one(self, sql: str, args: tuple | list = ()):
        with self._lock:
            return self.conn.execute(sql, args).fetchone()

    def x(self, sql: str, args: tuple | list = ()) -> int:
        with self._lock:
            cur = self.conn.execute(sql, args)
            self.conn.commit()
            return cur.lastrowid

    def xmany(self, sql: str, rows: list) -> None:
        with self._lock:
            self.conn.executemany(sql, rows)
            self.conn.commit()

    # ---- settings -----------------------------------------------------
    def get(self, key: str, default=None):
        row = self.one("SELECT value FROM settings WHERE key=?", (key,))
        if row is None or row[0] is None:
            return default
        try:
            return json.loads(row[0])
        except (ValueError, TypeError):
            return row[0]

    def set(self, key: str, value) -> None:
        self.x(
            "INSERT INTO settings(key,value) VALUES(?,?) "
            "ON CONFLICT(key) DO UPDATE SET value=excluded.value",
            (key, json.dumps(value)),
        )

    def delete_setting(self, key: str) -> None:
        self.x("DELETE FROM settings WHERE key=?", (key,))

    # ---- user state ---------------------------------------------------
    def user_game(self, appid: int) -> dict:
        row = self.one("SELECT * FROM user_game WHERE appid=?", (appid,))
        return dict(row) if row else {"appid": appid, "status": None, "notes": "", "feel": None,
                                      "group_override": None, "status_changed": None}

    def update_user_game(self, appid: int, **fields) -> dict:
        before = self.user_game(appid)
        merged = {**before, **fields}
        if "status" in fields:
            merged["status_changed"] = int(time.time())
        self.x(
            "INSERT INTO user_game(appid,status,notes,feel,group_override,status_changed) "
            "VALUES(?,?,?,?,?,?) ON CONFLICT(appid) DO UPDATE SET status=excluded.status, "
            "notes=excluded.notes, feel=excluded.feel, group_override=excluded.group_override, "
            "status_changed=excluded.status_changed",
            (appid, merged["status"], merged["notes"], merged["feel"], merged["group_override"],
             merged["status_changed"]),
        )
        return before
