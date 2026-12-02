"""Turns what you do into XP, quest completions and badges (database side of gamify.py)."""
from __future__ import annotations

import json
import time
from dataclasses import dataclass, field
from datetime import date, datetime, timedelta

from . import gamify, logic
from .db import DB
from .gamify import BADGES, Facts, Totals


def log(db: DB, kind: str, appid: int | None = None, meta: dict | None = None, at: int | None = None) -> None:
    db.x("INSERT INTO activity(kind, appid, at, meta) VALUES(?,?,?,?)",
         (kind, appid, at or int(time.time()), json.dumps(meta or {})))


def _day_bounds(d: date) -> tuple[int, int]:
    s = int(datetime.combine(d, datetime.min.time()).timestamp())
    return s, s + 86400


def facts(db: DB, games_by_id: dict, start: int, end: int) -> Facts:
    rows = db.q("SELECT kind, appid, at, meta FROM activity WHERE at>=? AND at<?", (start, end))
    f = Facts()
    pick = db.get(f"pick:{date.fromtimestamp(start).isoformat()}") if end - start <= 86400 else None
    days, groups = set(), set()
    for kind, appid, at, meta in rows:
        g = games_by_id.get(appid)
        m = json.loads(meta or "{}")
        if kind == "session_start":
            f.sessions += 1
            if m.get("minutes") == 5:
                f.short_sessions += 1
            if g and logic.is_cozy(g):
                f.cozy_sessions += 1
            if g and g.playtime >= 120:
                f.known_sessions += 1
            if pick and appid == pick:
                f.pick_sessions += 1
        elif kind == "mood":
            f.mood_checks += 1
        elif kind == "discovery":
            f.new_games += 1
        elif kind == "organize":
            f.organized += 1
        elif kind == "spin":
            f.spins += 1
        if kind in ("session_start", "played", "discovery", "comeback"):
            days.add(date.fromtimestamp(at))
            if g:
                groups.add(g.group)
    f.play_days = len(days)
    f.genres_played = len(groups)
    return f


def totals(db: DB, games_by_id: dict) -> Totals:
    t = Totals()
    for kind, n in db.q("SELECT kind, COUNT(*) FROM activity GROUP BY kind"):
        if kind == "session_done":
            t.sessions_done = n
        elif kind == "discovery":
            t.discoveries = n
        elif kind == "finished":
            t.finished = n
        elif kind == "mood":
            t.mood_checks = n
        elif kind == "comeback":
            t.comebacks = n
        elif kind == "organize":
            t.organized = n
        elif kind == "spin":
            t.spins = n
    groups = set()
    for kind, appid, meta in db.q("SELECT kind, appid, meta FROM activity WHERE kind IN "
                                  "('session_start','played','discovery','comeback')"):
        g = games_by_id.get(appid)
        if g:
            groups.add(g.group)
        if kind == "session_start":
            if g and logic.is_cozy(g):
                t.cozy_sessions += 1
            if json.loads(meta or "{}").get("minutes") == 5:
                t.short_sessions += 1
    t.genres_played = len(groups)
    t.quests = db.one("SELECT COUNT(*) FROM xp_events WHERE kind='quest'")[0]
    t.level = gamify.level_for(gamify.total_xp(db)).level
    return t


@dataclass
class QuestState:
    quest: gamify.QuestDef
    done: bool
    have: int
    goal: int
    weekly: bool = False
    claimed: bool = False
    ref: str = ""


@dataclass
class Rewards:
    """What just happened, for the UI to celebrate."""
    xp: int = 0
    quests: list = field(default_factory=list)   # QuestDef
    badges: list = field(default_factory=list)   # BadgeDef
    level_before: int = 1
    level_after: int = 1
    note: str = ""

    @property
    def leveled_up(self) -> bool:
        return self.level_after > self.level_before

    def merge(self, other: "Rewards") -> "Rewards":
        self.xp += other.xp
        self.quests += other.quests
        self.badges += other.badges
        self.level_after = max(self.level_after, other.level_after)
        return self


def quest_states(db: DB, games_by_id: dict, today: date | None = None) -> list[QuestState]:
    today = today or date.today()
    s, e = _day_bounds(today)
    fd = facts(db, games_by_id, s, e)
    claimed = {r[0] for r in db.q("SELECT ref FROM xp_events WHERE kind='quest'")}
    out = []
    for q in gamify.daily_quests(today, skip=db.get(f"quest_skip:{today.isoformat()}", []) or []):
        have, goal = gamify.quest_progress(q, fd)
        ref = f"quest:{today.isoformat()}:{q.id}"
        out.append(QuestState(q, gamify.quest_done(q, fd), have, goal, claimed=ref in claimed, ref=ref))
    ws = today - timedelta(days=today.weekday())
    wf = facts(db, games_by_id, _day_bounds(ws)[0], _day_bounds(ws + timedelta(days=7))[0])
    wq = gamify.weekly_quest(today)
    have, goal = gamify.quest_progress(wq, wf)
    ref = f"quest:{ws.isoformat()}:{wq.id}"
    out.append(QuestState(wq, gamify.quest_done(wq, wf), have, goal, weekly=True, claimed=ref in claimed, ref=ref))
    return out


def claim(db: DB, games_by_id: dict, st: QuestState) -> Rewards:
    """Collect a finished quest's XP. Tapping to collect is the fun part, so it isn't automatic."""
    xp_before = gamify.total_xp(db)
    r = Rewards(level_before=gamify.level_for(xp_before).level)
    if not st.done:
        return r
    got = gamify.award(db, "quest", st.ref, st.quest.xp, label=f"Quest: {st.quest.title}")
    if got:
        r.quests.append(st.quest)
    r.merge(evaluate(db, games_by_id, xp_before=xp_before + got))
    r.xp += got
    r.level_before = gamify.level_for(xp_before).level
    r.level_after = gamify.level_for(gamify.total_xp(db)).level
    return r


def evaluate(db: DB, games_by_id: dict, today: date | None = None, xp_before: int | None = None) -> Rewards:
    """Award any quests and badges that are now complete. Safe to call any time, as often as you like."""
    today = today or date.today()
    before = gamify.level_for(gamify.total_xp(db) if xp_before is None else xp_before).level
    r = Rewards(level_before=before)
    # badges can unlock each other (levels), so loop until stable
    for _ in range(3):
        t = totals(db, games_by_id)
        have = {row[0] for row in db.q("SELECT id FROM badges")}
        new = [b for b in BADGES if b.id not in have and gamify.badge_earned(b, t)]
        if not new:
            break
        for b in new:
            db.x("INSERT OR IGNORE INTO badges(id, earned_at) VALUES(?,?)", (b.id, int(time.time())))
            r.xp += gamify.award(db, "badge", f"badge:{b.id}", b.xp, label=b.name)
            r.badges.append(b)
    r.level_after = gamify.level_for(gamify.total_xp(db)).level
    return r


def record(db: DB, games_by_id: dict, kind: str, *, appid: int | None = None, ref: str | None = None,
           meta: dict | None = None, xp_kind: str | None = None, label: str = "") -> Rewards:
    """Log an activity, give its XP, then check quests and badges."""
    xp_before = gamify.total_xp(db)
    log(db, kind, appid, meta)
    got = 0
    if xp_kind or kind in gamify.XP:
        got = gamify.award(db, xp_kind or kind, ref or f"{kind}:{appid}:{time.time_ns()}", appid=appid, label=label)
    r = evaluate(db, games_by_id, xp_before=xp_before)
    r.xp += got
    return r


def earned_badges(db: DB) -> dict[str, int]:
    return {row[0]: row[1] for row in db.q("SELECT id, earned_at FROM badges")}


def genre_discovery(games) -> list[tuple[str, int, int]]:
    """(group, tried, total) for gameplay groups, biggest first."""
    from . import genres
    out = {}
    for g in games:
        if g.root in (genres.ROOT_TOOLS, genres.ROOT_DEMOS) or g.group == genres.UNSORTED:
            continue
        tried, total = out.get(g.group, (0, 0))
        out[g.group] = (tried + (1 if g.playtime > 0 else 0), total + 1)
    return sorted(((k, a, b) for k, (a, b) in out.items()), key=lambda x: (-x[2], x[0]))


KIND_LABEL = {"session_start": "Started a session", "session_done": "Finished a session", "mood": "Mood check-in",
              "played": "Played a game", "discovery": "New discovery", "finished": "Finished a game",
              "organize": "Sorted your library", "milestone": "Achievement milestone", "comeback": "Comeback",
              "quest": "Quest complete", "badge": "New trophy"}


def recent_xp(db: DB, limit: int = 6) -> list[tuple[str, int, int]]:
    return [(r[0] or KIND_LABEL.get(r[1], r[1]), r[2], r[3]) for r in db.q(
        "SELECT label, kind, amount, at FROM xp_events ORDER BY at DESC, id DESC LIMIT ?", (limit,))]


def next_badge(db: DB, games_by_id: dict):
    """The unearned trophy you're closest to, as (BadgeDef, have, goal), or None."""
    t = totals(db, games_by_id)
    have = earned_badges(db)
    best = None
    for b in BADGES:
        if b.id in have:
            continue
        h, g = gamify.badge_progress(b, t)
        frac = h / g if g else 0
        if best is None or frac > best[0]:
            best = (frac, b, h, g)
    return None if best is None else best[1:]


def week_recap(db: DB, today: date | None = None) -> dict | None:
    """Last week's numbers, for a Monday celebration card. None if nothing happened."""
    today = today or date.today()
    ws = today - timedelta(days=today.weekday())
    start, end = _day_bounds(ws - timedelta(days=7))[0], _day_bounds(ws)[0]
    xp = db.one("SELECT COALESCE(SUM(amount),0) FROM xp_events WHERE at>=? AND at<?", (start, end))[0]
    if not xp:
        return None
    sessions = db.one("SELECT COUNT(*) FROM activity WHERE kind='session_start' AND at>=? AND at<?", (start, end))[0]
    games = db.one("SELECT COUNT(DISTINCT appid) FROM activity WHERE kind IN ('session_start','played','discovery') "
                   "AND at>=? AND at<?", (start, end))[0]
    return {"xp": int(xp), "sessions": sessions, "games": games, "week_of": ws - timedelta(days=7)}


def recent_mood(db: DB, n: int = 3) -> float | None:
    rows = db.q("SELECT COALESCE(mood_after, mood_before) FROM sessions WHERE COALESCE(mood_after, mood_before) "
                "IS NOT NULL ORDER BY started_at DESC LIMIT ?", (n,))
    vals = [r[0] for r in rows]
    return sum(vals) / len(vals) if len(vals) >= 2 else None


def swap_quest(db: DB, quest_id: str, today: date | None = None) -> bool:
    """Swap one daily quest for another, once a day. Returns False if today's swap is used."""
    today = today or date.today()
    key = f"quest_skip:{today.isoformat()}"
    used = db.get(key, []) or []
    if used or quest_id == "any_session":
        return False
    db.set(key, [quest_id])
    return True


def can_swap(db: DB, today: date | None = None) -> bool:
    today = today or date.today()
    return not (db.get(f"quest_skip:{today.isoformat()}", []) or [])


def library_explored(games) -> tuple[int, int]:
    from . import genres
    pool = [g for g in games if g.root not in (genres.ROOT_TOOLS, genres.ROOT_DEMOS)]
    return sum(1 for g in pool if g.playtime > 0), len(pool)
