"""Rewards that only ever go up: XP, levels, quests, badges.

Design rules (the user's wellbeing comes first):
- Nothing is ever taken away. No streaks, no decay, no "you missed" messages.
- Quests are optional and rotate by date; unfinished ones simply aren't there tomorrow.
- Every award has a unique `ref`, so the same thing can never be counted twice.
"""
from __future__ import annotations

import hashlib
import math
import time
from dataclasses import dataclass
from datetime import date, datetime, timedelta

from .db import DB

# ------------------------------------------------------------------ XP values
# Small, frequent wins: a single 15-minute session (start + finish + check-in) is ~60 XP,
# which is just over half of level 2 — the first level-up comes on day one.
XP = {
    "session_start": 20,
    "session_done": 30,
    "mood": 5,
    "played": 10,        # played something outside the app (seen on sync), once per game per day
    "discovery": 40,     # first time ever playing a game
    "finished": 100,
    "organize": 2,       # setting a status / feeling; capped per day
    "milestone": 25,     # achievement milestone
    "comeback": 25,      # came back to a game after 60+ days
    "lucky": 25,         # occasional surprise bonus after a session
    "quest": 0,          # quests carry their own XP
    "badge": 0,          # badges carry their own XP
}
ORGANIZE_DAILY_CAP = 10

TITLES = [
    (1, "Couch Rookie"), (3, "Weekend Wanderer"), (5, "Backlog Explorer"), (8, "Pixel Adventurer"),
    (12, "Quest Seeker"), (16, "Genre Hopper"), (20, "Library Keeper"), (25, "Seasoned Player"),
    (32, "Collection Curator"), (40, "Library Legend"), (50, "Grand Archivist"),
]


def level_threshold(level: int) -> int:
    """Total XP needed to reach `level` (level 1 = 0). Gentle curve: 100, 230, 380, 550…"""
    if level <= 1:
        return 0
    n = level - 1
    return int(round(100 * n + 15 * n * (n - 1)))


@dataclass
class Level:
    level: int
    title: str
    xp: int
    into: int      # XP gained inside this level
    needed: int    # XP this level needs in total

    @property
    def frac(self) -> float:
        return 0.0 if self.needed <= 0 else min(1.0, self.into / self.needed)


def level_for(xp: int) -> Level:
    lvl = 1
    while level_threshold(lvl + 1) <= xp:
        lvl += 1
    base, nxt = level_threshold(lvl), level_threshold(lvl + 1)
    title = TITLES[0][1]
    for at, t in TITLES:
        if lvl >= at:
            title = t
    return Level(lvl, title, xp, xp - base, nxt - base)


# ------------------------------------------------------------------ ledger
def total_xp(db: DB) -> int:
    return int(db.one("SELECT COALESCE(SUM(amount),0) FROM xp_events")[0])


def award(db: DB, kind: str, ref: str, amount: int | None = None, appid: int | None = None,
          label: str = "", at: int | None = None) -> int:
    """Add XP once per `ref`. Returns the XP actually added (0 if already counted or capped)."""
    amount = XP.get(kind, 0) if amount is None else amount
    if amount <= 0:
        return 0
    at = at or int(time.time())
    if kind == "organize":
        day0 = int(datetime.combine(date.fromtimestamp(at), datetime.min.time()).timestamp())
        today = db.one("SELECT COALESCE(SUM(amount),0) FROM xp_events WHERE kind='organize' AND at>=?", (day0,))[0]
        amount = min(amount, ORGANIZE_DAILY_CAP - today)
        if amount <= 0:
            return 0
    if db.one("SELECT 1 FROM xp_events WHERE ref=?", (ref,)):
        return 0
    db.x("INSERT INTO xp_events(kind, ref, amount, appid, label, at) VALUES(?,?,?,?,?,?)",
         (kind, ref, amount, appid, label, at))
    return amount


# ------------------------------------------------------------------ quests
@dataclass(frozen=True)
class QuestDef:
    id: str
    title: str
    hint: str
    xp: int
    emoji: str


DAILY_POOL = [
    QuestDef("any_session", "Play for a few minutes", "Any session from the app counts", 40, "🎮"),
    QuestDef("mood", "Check in with a face", "Before or after a session", 15, "🙂"),
    QuestDef("cozy", "Play something cozy", "Pick the cozy mood, then play", 35, "🍵"),
    QuestDef("new", "Open a game you've never played", "Even five minutes counts", 50, "🧭"),
    QuestDef("known", "Revisit an old favourite", "Something you've played before", 35, "💜"),
    QuestDef("organize", "Sort one game", "Mark a status or how it felt", 15, "🗂️"),
    QuestDef("short5", "Try a 5-minute session", "Tiny steps are real steps", 30, "⏱️"),
    QuestDef("spin", "Spin the wheel", "Let it choose for you", 15, "🎡"),
    QuestDef("pick", "Play your pick of the day", "The big card on Today", 45, "⭐"),
]
WEEKLY_POOL = [
    QuestDef("w_three_days", "Play on 3 different days", "This week, at your own pace", 120, "🌟"),
    QuestDef("w_two_genres", "Play 2 different genres", "Variety is fun", 100, "🎨"),
    QuestDef("w_discover", "Discover a new game", "Something you've never opened", 120, "🔭"),
]


def _seed(*parts) -> int:
    return int(hashlib.sha256("|".join(map(str, parts)).encode()).hexdigest(), 16)


def daily_quests(day: date, n: int = 3, skip: set | list | None = None) -> list[QuestDef]:
    """Three quests per day, the same all day, different tomorrow. 'any_session' is always one.
    `skip` holds quests swapped out today; the next one in today's order takes their place."""
    skip = set(skip or [])
    rest = [q for q in DAILY_POOL if q.id != "any_session" and q.id not in skip]
    rest.sort(key=lambda q: _seed(day.isoformat(), q.id))
    return [DAILY_POOL[0]] + rest[: n - 1]


def weekly_quest(day: date) -> QuestDef:
    ws = day - timedelta(days=day.weekday())
    return WEEKLY_POOL[_seed(ws.isoformat()) % len(WEEKLY_POOL)]


@dataclass
class Facts:
    """What happened in a time window, gathered from the database."""
    sessions: int = 0
    short_sessions: int = 0
    mood_checks: int = 0
    cozy_sessions: int = 0
    known_sessions: int = 0
    new_games: int = 0
    organized: int = 0
    spins: int = 0
    play_days: int = 0
    genres_played: int = 0
    pick_sessions: int = 0


def quest_done(q: QuestDef, f: Facts) -> bool:
    return {
        "any_session": f.sessions >= 1,
        "mood": f.mood_checks >= 1,
        "cozy": f.cozy_sessions >= 1,
        "new": f.new_games >= 1,
        "known": f.known_sessions >= 1,
        "organize": f.organized >= 1,
        "short5": f.short_sessions >= 1,
        "spin": f.spins >= 1,
        "pick": f.pick_sessions >= 1,
        "w_three_days": f.play_days >= 3,
        "w_two_genres": f.genres_played >= 2,
        "w_discover": f.new_games >= 1,
    }.get(q.id, False)


def quest_progress(q: QuestDef, f: Facts) -> tuple[int, int]:
    if q.id == "w_three_days":
        return min(f.play_days, 3), 3
    if q.id == "w_two_genres":
        return min(f.genres_played, 2), 2
    return (1 if quest_done(q, f) else 0), 1


# ------------------------------------------------------------------ badges
@dataclass(frozen=True)
class BadgeDef:
    id: str
    name: str
    desc: str
    emoji: str
    xp: int
    color: str

    @property
    def tier(self) -> str:
        """Bronze / Silver / Gold, from how much effort the trophy takes."""
        if self.id.startswith("level") or self.xp >= 250:
            return "Gold"
        return "Silver" if self.xp >= 120 else "Bronze"


BADGES = [
    BadgeDef("first_steps", "First Steps", "Finish your first session", "👣", 50, "#a78bfa"),
    BadgeDef("explorer", "Explorer", "Discover 5 games you'd never played", "🧭", 150, "#22d3ee"),
    BadgeDef("cartographer", "Cartographer", "Discover 15 new games", "🗺️", 300, "#38bdf8"),
    BadgeDef("finisher", "Finisher", "Mark a game as Finished", "🏁", 120, "#fbbf24"),
    BadgeDef("completionist", "Completionist", "Finish 5 games", "🏆", 300, "#f59e0b"),
    BadgeDef("genre_hopper", "Genre Hopper", "Play games from 5 genres", "🎨", 150, "#f472b6"),
    BadgeDef("cozy_soul", "Cozy Soul", "5 cozy sessions", "🍵", 120, "#86efac"),
    BadgeDef("heart_check", "Heart Check", "10 mood check-ins", "💗", 100, "#fb7185"),
    BadgeDef("comeback", "Comeback", "Return to a game after 60+ days", "🔁", 100, "#c084fc"),
    BadgeDef("tiny_steps", "Tiny Steps", "Do three 5-minute sessions", "🐾", 80, "#fde047"),
    BadgeDef("quester", "Quester", "Complete 10 quests", "📜", 150, "#a3e635"),
    BadgeDef("librarian", "Librarian", "Sort 20 games", "📚", 100, "#60a5fa"),
    BadgeDef("wheel", "Wheel of Fun", "Spin the wheel 10 times", "🎡", 80, "#e879f9"),
    BadgeDef("level5", "Rising Star", "Reach level 5", "⭐", 0, "#facc15"),
    BadgeDef("level10", "Shining Star", "Reach level 10", "🌟", 0, "#fbbf24"),
    BadgeDef("collector", "Collector", "Discover 30 new games", "💎", 500, "#67e8f9"),
    BadgeDef("quest_master", "Quest Master", "Complete 40 quests", "👑", 400, "#fde047"),
    BadgeDef("level20", "Superstar", "Reach level 20", "🌠", 0, "#f0abfc"),
]
BADGE_BY_ID = {b.id: b for b in BADGES}


@dataclass
class Totals:
    sessions_done: int = 0
    discoveries: int = 0
    finished: int = 0
    genres_played: int = 0
    cozy_sessions: int = 0
    mood_checks: int = 0
    comebacks: int = 0
    short_sessions: int = 0
    quests: int = 0
    organized: int = 0
    spins: int = 0
    level: int = 1


def badge_earned(b: BadgeDef, t: Totals) -> bool:
    return {
        "first_steps": t.sessions_done >= 1,
        "explorer": t.discoveries >= 5,
        "cartographer": t.discoveries >= 15,
        "finisher": t.finished >= 1,
        "completionist": t.finished >= 5,
        "genre_hopper": t.genres_played >= 5,
        "cozy_soul": t.cozy_sessions >= 5,
        "heart_check": t.mood_checks >= 10,
        "comeback": t.comebacks >= 1,
        "tiny_steps": t.short_sessions >= 3,
        "quester": t.quests >= 10,
        "librarian": t.organized >= 20,
        "wheel": t.spins >= 10,
        "level5": t.level >= 5,
        "level10": t.level >= 10,
        "collector": t.discoveries >= 30,
        "quest_master": t.quests >= 40,
        "level20": t.level >= 20,
    }.get(b.id, False)


def badge_progress(b: BadgeDef, t: Totals) -> tuple[int, int]:
    goal_of = {"first_steps": (t.sessions_done, 1), "explorer": (t.discoveries, 5), "cartographer": (t.discoveries, 15),
               "finisher": (t.finished, 1), "completionist": (t.finished, 5), "genre_hopper": (t.genres_played, 5),
               "cozy_soul": (t.cozy_sessions, 5), "heart_check": (t.mood_checks, 10), "comeback": (t.comebacks, 1),
               "tiny_steps": (t.short_sessions, 3), "quester": (t.quests, 10), "librarian": (t.organized, 20),
               "wheel": (t.spins, 10), "level5": (t.level, 5), "level10": (t.level, 10),
               "collector": (t.discoveries, 30), "quest_master": (t.quests, 40), "level20": (t.level, 20)}
    have, goal = goal_of.get(b.id, (0, 1))
    return min(have, goal), goal


# Roughly one session in six gets a surprise bonus: rare enough to feel like luck, never something to grind.
LUCKY_CHANCE = 1 / 6
