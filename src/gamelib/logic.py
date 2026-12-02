"""Pure logic: mood picker, soft goals, mood insights, snapshot diffs, rediscovery.

Everything here is side-effect free so it can be unit-tested without Steam or Flet.
"""
from __future__ import annotations

import random
from dataclasses import dataclass
from datetime import date, datetime, timedelta

# ------------------------------------------------------------------ games
ACTIVE_STATUSES = (None, "Backlog", "Playing")
STATUSES = ["Backlog", "Playing", "Finished", "Dropped", "Not for me"]


@dataclass
class GameView:
    appid: int
    name: str
    playtime: int  # minutes
    last_played: int  # unix seconds, 0 = never
    root: str
    group: str
    status: str | None = None
    first_seen: int = 0
    recent: int = 0  # minutes in the last two weeks
    tags: tuple = ()  # Steam store tags, most-voted first

    @property
    def hours(self) -> float:
        return self.playtime / 60.0


# ------------------------------------------------------------------ picker
MOODS = {
    "cozy": "Something cozy",
    "short": "Something short",
    "known": "Something I already know",
    "new": "Something new",
}
COZY_GROUPS = {"Farming & Life Sims", "Puzzle & Platformers", "Arcade & Casual", "Idle & Incremental",
               "City/Colony & Management"}
COZY_TAGS = {"Cozy", "Relaxing", "Wholesome", "Cute", "Farming Sim", "Life Sim", "Family Friendly", "Colorful",
             "Casual", "Idler", "Building", "Nature"}
NOT_COZY_TAGS = {"Horror", "Psychological Horror", "Survival Horror", "Gore", "Violent", "Difficult", "Souls-like",
                 "PvP", "Competitive", "Military", "War", "Precision Platformer"}
SHORT_GROUPS = {"Arcade & Casual", "Roguelikes & Roguelites", "Puzzle & Platformers", "Idle & Incremental"}
SHORT_TAGS = {"Short", "Arcade", "Roguelike", "Roguelite", "Action Roguelike", "Score Attack", "Bullet Heaven",
              "Party Game", "Casual", "Puzzle", "Rhythm", "Card Game", "Idler", "Minigames", "Level Editor"}
NOT_SHORT_TAGS = {"Open World", "Open World Survival Craft", "MMORPG", "Massively Multiplayer", "Story Rich",
                  "Grand Strategy", "4X", "Colony Sim", "City Builder", "Automation"}


def _top(g, n=8) -> set:
    return set(list(g.tags)[:n])


def is_cozy(g: GameView) -> bool:
    top = _top(g)
    if top & NOT_COZY_TAGS:
        return False
    return g.group in COZY_GROUPS or len(top & COZY_TAGS) >= 2


def is_short(g: GameView) -> bool:
    top = _top(g)
    if top & NOT_SHORT_TAGS:
        return False
    return g.group in SHORT_GROUPS or bool(top & SHORT_TAGS)


def eligible(g: GameView) -> bool:
    from .genres import ROOT_TOOLS, ROOT_DEMOS
    return g.root not in (ROOT_TOOLS, ROOT_DEMOS) and g.status in ACTIVE_STATUSES


def mood_filter(games: list[GameView], mood: str | None) -> list[GameView]:
    pool = [g for g in games if eligible(g)]
    if mood == "cozy":
        pool = [g for g in pool if is_cozy(g)]
    elif mood == "short":
        pool = [g for g in pool if is_short(g)]
    elif mood == "known":
        pool = [g for g in pool if g.playtime >= 120]
    elif mood == "new":
        pool = [g for g in pool if g.playtime < 30]
    return pool


def pick(games: list[GameView], mood: str | None = None, *, rng: random.Random | None = None,
         avoid: set[int] | None = None) -> GameView | None:
    """One gentle pick. Falls back to the whole backlog if a mood has no matches,
    so the button never feels like it failed."""
    rng = rng or random.Random()
    pool = mood_filter(games, mood) or mood_filter(games, None)
    if avoid:
        pool = [g for g in pool if g.appid not in avoid] or pool
    if not pool:
        return None
    # Light weighting: games marked Playing and games with a little history come up a bit more.
    weights = []
    for g in pool:
        w = 1.0
        if g.status == "Playing":
            w += 1.0
        if 0 < g.playtime < 600:
            w += 0.5
        weights.append(w)
    return rng.choices(pool, weights=weights, k=1)[0]


# ------------------------------------------------------------------ rediscovery
def rediscovery(games: list[GameView], now: int, *, limit: int = 3, rng: random.Random | None = None) -> list[tuple[str, GameView]]:
    """At most `limit` gentle suggestions: ("revisit", g) or ("untouched", g)."""
    rng = rng or random.Random(date.fromtimestamp(now).toordinal())  # stable for the day
    pool = [g for g in games if eligible(g)]
    revisit = [g for g in pool if g.playtime >= 600 and g.last_played and now - g.last_played > 60 * 86400]
    untouched = [g for g in pool if g.playtime == 0 and (not g.first_seen or now - g.first_seen > 14 * 86400)]
    rng.shuffle(revisit)
    rng.shuffle(untouched)
    revisit.sort(key=lambda g: -g.playtime)
    out: list[tuple[str, GameView]] = []
    # Lowest-friction option first: something already in motion.
    current = sorted([g for g in pool if g.recent > 0 or g.status == "Playing"],
                     key=lambda g: -(g.last_played or 0))
    if current:
        out.append(("continue", current[0]))
    for g in revisit[:2]:
        if len(out) >= limit:
            break
        if all(g.appid != o.appid for _, o in out):
            out.append(("revisit", g))
    for g in untouched:
        if len(out) >= limit:
            break
        if all(g.appid != o.appid for _, o in out):
            out.append(("untouched", g))
    return out[:limit]


# ------------------------------------------------------------------ snapshots
def snapshot_rows(current: dict[int, int], last: dict[int, int]) -> list[tuple[int, int]]:
    """Which (appid, playtime) to store: new games and games whose playtime changed."""
    return [(a, p) for a, p in current.items() if last.get(a) != p]


def played_minutes_between(snaps: list[tuple[int, int, int]], start: int, end: int) -> dict[int, int]:
    """snaps: (appid, taken_at, playtime) sorted by appid, taken_at.
    Minutes gained per app with the later snapshot inside [start, end)."""
    out: dict[int, int] = {}
    prev: dict[int, tuple[int, int]] = {}
    for appid, t, p in sorted(snaps, key=lambda s: (s[0], s[1])):
        if appid in prev:
            gain = p - prev[appid][1]
            if gain > 0 and start <= t < end:
                out[appid] = out.get(appid, 0) + gain
        prev[appid] = (t, p)
    return out


def play_days(snaps: list[tuple[int, int, int]], session_starts: list[int], start: int, end: int) -> set[date]:
    """Days in [start, end) with any playtime gain or an in-app session."""
    days: set[date] = set()
    prev: dict[int, int] = {}
    for appid, t, p in sorted(snaps, key=lambda s: (s[0], s[1])):
        if appid in prev and p > prev[appid] and start <= t < end:
            days.add(date.fromtimestamp(t))
        prev[appid] = p
    for s in session_starts:
        if start <= s < end:
            days.add(date.fromtimestamp(s))
    return days


# ------------------------------------------------------------------ goals
def week_start(d: date) -> date:
    return d - timedelta(days=d.weekday())


def week_bounds(now: int) -> tuple[int, int]:
    ws = week_start(date.fromtimestamp(now))
    start = int(datetime.combine(ws, datetime.min.time()).timestamp())
    return start, start + 7 * 86400


@dataclass
class GoalState:
    target: int
    done: int
    message: str

    @property
    def met(self) -> bool:
        return self.target > 0 and self.done >= self.target


def goal_state(target: int, days_played: int) -> GoalState:
    """Soft weekly goal. Never negative wording. A new week simply starts at zero."""
    if target <= 0:
        return GoalState(0, days_played, "")
    if days_played == 0:
        msg = "A fresh week. Any little session counts."
    elif days_played < target:
        msg = f"{days_played} of {target} this week. Nice."
    elif days_played == target:
        msg = f"{target} of {target} this week. That's lovely."
    else:
        msg = f"{days_played} play days this week. Enjoy it."
    return GoalState(target, days_played, msg)


CELEBRATIONS = [
    "Nice, you played. That counts.",
    "A little session is still a session.",
    "Good on you for starting.",
    "That's one nice moment for today.",
    "You showed up for some fun.",
]


def played_message(gains: dict[int, int], names: dict[int, str]) -> str | None:
    """Warm one-liner for play that happened outside the app (seen on sync)."""
    gains = {a: m for a, m in (gains or {}).items() if m >= 5}
    if not gains:
        return None
    top = max(gains, key=gains.get)
    name = names.get(top, "a game")
    extra = len(gains) - 1
    tail = f" and {extra} other game{'s' if extra > 1 else ''}" if extra else ""
    return f"Nice, you played {name}{tail} since last time ({fmt_hours(sum(gains.values()))})."


def celebration(rng: random.Random | None = None) -> str:
    return (rng or random.Random()).choice(CELEBRATIONS)


# ------------------------------------------------------------------ mood
MOOD_FACES = ["😞", "🙁", "😐", "🙂", "😄"]


def mood_insight(pairs: list[tuple[int, int]]) -> str | None:
    """pairs: (before, after) 1–5. Gentle line once there's a little data."""
    pairs = [(b, a) for b, a in pairs if b and a]
    if len(pairs) < 3:
        return None
    up = sum(1 for b, a in pairs if a > b)
    same = sum(1 for b, a in pairs if a == b)
    n = len(pairs)
    if up / n >= 0.5:
        return "Sessions often ended a bit better than they started."
    if (up + same) / n >= 0.6:
        return "Most sessions left you feeling the same or a little better."
    return "Some sessions help more than others. That's normal. Cozy picks might be worth a try."


# ------------------------------------------------------------------ reminders
def ignored_reminders(enabled_since: int, last_open: int, now: int, hour: int, minute: int) -> int:
    """How many reminders fired since the app was last opened."""
    if not enabled_since:
        return 0
    start = max(enabled_since, last_open)
    count = 0
    d = date.fromtimestamp(start)
    end = date.fromtimestamp(now)
    while d <= end:
        fire = int(datetime(d.year, d.month, d.day, hour, minute).timestamp())
        if start < fire <= now:
            count += 1
        d += timedelta(days=1)
    return count


def fmt_hours(minutes: int) -> str:
    if minutes < 60:
        return f"{minutes} min"
    h = minutes / 60
    return f"{h:.1f} h" if h < 10 else f"{round(h)} h"


def stars(g: GameView) -> int:
    """Collection stars on a cover: tried ★, an hour in ★★, finished ★★★."""
    if g.status == "Finished":
        return 3
    if g.playtime >= 60:
        return 2
    return 1 if g.playtime > 0 else 0


def pick_reason(g: GameView, mood: str | None, last_note: str | None = None) -> str:
    """One short, honest line about why this game came up."""
    if last_note:
        return f"Last time: {last_note}"
    if g.recent > 0:
        return "You've been playing this lately"
    if g.playtime == 0:
        return "Never played · +40 XP discovery bonus"
    if mood == "cozy":
        return "Cozy and low-key"
    if mood == "short":
        return "Good for a short session"
    if g.playtime >= 600:
        return f"An old favourite · {fmt_hours(g.playtime)} played"
    return f"{fmt_hours(g.playtime)} played · worth another look"


def _norm(text: str) -> str:
    import re as _re
    text = (text or "").lower().replace("™", "").replace("®", "").replace("’", "'")
    return _re.sub(r"[^a-z0-9' ]+", " ", text)


def search(games: list[GameView], query: str, limit: int = 60) -> list[GameView]:
    """Every word must appear in the name, genre or tags. Name matches rank first."""
    words = _norm(query).split()
    if not words:
        return []
    scored = []
    for g in games:
        name = _norm(g.name)
        hay = f"{name} {_norm(g.group)} {_norm(' '.join(g.tags[:12]))}"
        if all(w in hay for w in words):
            score = (0 if name.startswith(words[0]) else 1 if all(w in name for w in words) else 2)
            scored.append((score, -g.playtime, g.name.lower(), g))
    scored.sort(key=lambda x: x[:3])
    return [x[3] for x in scored[:limit]]
