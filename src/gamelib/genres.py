"""Sort every game into one primary group, from Steam genres, categories and tags."""
from __future__ import annotations

import re

ROOT_GAMES = "Games"
ROOT_FREE = "Free-to-Play & Free Games"
ROOT_DEMOS = "Demos, Trials & Prologues"
ROOT_TOOLS = "Tools & Utilities"
ROOTS = [ROOT_GAMES, ROOT_FREE, ROOT_DEMOS, ROOT_TOOLS]

UNSORTED = "Still sorting"

# (group, colour, keywords). Order matters only to break ties.
GROUPS: list[tuple[str, str, list[str]]] = [
    ("Roguelikes & Roguelites", "#ff6b9d", ["roguelike", "roguelite", "rogue-like", "rogue-lite", "action roguelike", "roguelike deckbuilder"]),
    ("Looter Shooters", "#ffb020", ["looter shooter", "loot"]),
    ("Tactical & Military Shooters", "#8fb339", ["tactical", "military", "realistic", "milsim", "war"]),
    ("Shooters", "#ff7849", ["fps", "shooter", "extraction shooter", "sniper", "third-person shooter", "first-person", "arena shooter", "hero shooter", "bullet hell"]),
    ("Co-op/Heist & Party", "#c084fc", ["heist", "party game", "party", "local co-op", "online co-op", "co-op", "social deduction"]),
    ("Factory & Automation", "#f59e0b", ["automation", "factory", "logistics", "base building"]),
    ("City/Colony & Management", "#60a5fa", ["city builder", "colony sim", "management", "god game", "building", "economy", "tycoon"]),
    ("Farming & Life Sims", "#86efac", ["farming sim", "farming", "life sim", "cozy", "cute", "dating sim", "relaxing"]),
    ("Idle & Incremental", "#fde047", ["idler", "clicker", "incremental", "idle"]),
    ("Survival & Crafting", "#4ade80", ["survival", "crafting", "open world survival craft", "survival horror"]),
    ("Sandbox & Physics", "#38bdf8", ["sandbox", "physics", "voxel", "destruction"]),
    ("Stealth", "#94a3b8", ["stealth", "assassin"]),
    ("Strategy & Tower Defense", "#fb923c", ["tower defense", "strategy", "rts", "turn-based strategy", "grand strategy", "4x", "card game", "deckbuilding", "wargame", "auto battler"]),
    ("RPGs", "#a78bfa", ["rpg", "jrpg", "crpg", "action rpg", "party-based rpg", "souls-like", "mmorpg", "dungeon crawler"]),
    ("Story & Narrative", "#f472b6", ["story rich", "visual novel", "narrative", "interactive fiction", "walking simulator", "choices matter", "point & click", "detective", "mystery"]),
    ("Puzzle & Platformers", "#2dd4bf", ["puzzle", "logic", "platformer", "puzzle platformer", "2d platformer", "3d platformer", "metroidvania", "precision platformer"]),
    ("Simulation", "#22d3ee", ["simulation", "driving", "racing", "flight", "sports", "space sim", "job simulator"]),
    ("Arcade & Casual", "#facc15", ["casual", "arcade", "rhythm", "match 3", "minigames", "hidden object", "beat 'em up", "fighting", "3d fighter", "2d fighter"]),
    ("Action-Adventure", "#f87171", ["action-adventure", "adventure", "action", "hack and slash", "open world", "exploration", "horror"]),
]
GROUP_NAMES = [g[0] for g in GROUPS]

# Steam's own genres are few and curated, so one of them is worth about a top-3 tag.
GENRE_WEIGHT = 1.8
# Broad groups that match almost everything ("Action", "Open World") would swallow the
# library; damping them lets a more specific match win (Cyberpunk 2077 -> RPGs, not Action-Adventure).
CATCH_ALL = {"Action-Adventure": 0.55, "Simulation": 0.8, "Arcade & Casual": 0.8}
COLORS = {g: c for g, c, _ in GROUPS}
COLORS.update({
    UNSORTED: "#64748b",
    ROOT_GAMES: "#a78bfa", ROOT_FREE: "#34d399", ROOT_DEMOS: "#fbbf24", ROOT_TOOLS: "#60a5fa",
    "Aim Trainers": "#f87171", "Test branches & servers": "#64748b", "Streaming & Desktop Apps": "#818cf8", "Utilities": "#94a3b8",
    "Free-to-Play": "#34d399", "Demos & Prologues": "#fbbf24",
})

TOOL_GENRES = {"utilities", "software training", "video production", "animation & modeling",
               "design & illustration", "audio production", "web publishing", "photo editing",
               "game development", "education", "accounting"}
DEMO_RE = re.compile(r"\b(demo|prologue|playtest|trial|test server|public test|beta)\b", re.I)
# Test branches, dedicated servers and SDKs show up in libraries but aren't games to pick.
TESTBRANCH_RE = re.compile(r"(\bexperimental$|staging branch|public test(ing)?\b|\btest server|dedicated server|"
                           r"\bsdk\b|\bbenchmark\b|\bsoundtrack\b|- testing$|\bplaytest\b)", re.I)
AIM_RE = re.compile(r"aim ?lab|kovaak|aimbeast|aim hero|aim trainer|3d aim", re.I)
STREAM_RE = re.compile(r"wallpaper engine|\\bobs\\b|streamlabs|voicemod|soundpad|lossless scaling|vtube", re.I)


def root_for(name: str, *, app_type: str = "", is_free: bool = False, genres: list[str] | None = None,
             tags: list[str] | None = None) -> str:
    genres_l = {g.lower() for g in (genres or [])}
    tags_l = {t.lower() for t in (tags or [])}
    if app_type in ("demo", "advertising") or DEMO_RE.search(name or ""):
        return ROOT_DEMOS
    if TESTBRANCH_RE.search(name or ""):
        return ROOT_TOOLS
    if app_type in ("tool", "application", "software") or genres_l & TOOL_GENRES or AIM_RE.search(name or "") \
            or STREAM_RE.search(name or "") or {"utilities", "software"} & {t.lower() for t in (tags or [])[:2]}:
        return ROOT_TOOLS
    if is_free or "free to play" in genres_l or "free to play" in tags_l:
        return ROOT_FREE
    return ROOT_GAMES


def tool_subgroup(name: str, tags: list[str] | None = None) -> str:
    tl = " ".join(tags or []).lower()
    if TESTBRANCH_RE.search(name or ""):
        return "Test branches & servers"
    if AIM_RE.search(name or "") or "aim" in tl and "trainer" in tl:
        return "Aim Trainers"
    if STREAM_RE.search(name or "") or "streaming" in tl:
        return "Streaming & Desktop Apps"
    return "Utilities"


# Tags are ordered by how many players applied them; the first few describe a game best.
TAG_DECAY = 0.78
MAX_TAGS = 12
# Niche tags say more than broad ones: one "Looter Shooter" or "Stealth" tag should beat a pile of
# "Action", "Adventure", "Open World" tags.
SPECIFIC = {"looter shooter", "stealth", "roguelike", "roguelite", "action roguelike", "tower defense",
            "farming sim", "life sim", "colony sim", "city builder", "automation", "idler", "incremental",
            "heist", "open world survival craft", "souls-like", "visual novel", "precision platformer",
            "puzzle platformer", "extraction shooter", "assassin"}
SPECIFIC_BOOST = 1.5


def group_for(*, genres: list[str] | None = None, categories: list[str] | None = None,
              tags: list[str] | None = None) -> str:
    """Best gameplay group. Tags (ordered by votes) weigh most, then genres, then categories."""
    scores: dict[str, float] = {}
    weighted: list[tuple[str, float]] = []
    for i, t in enumerate((tags or [])[:MAX_TAGS]):
        weighted.append((t.lower().strip(), 3.0 * TAG_DECAY ** i))
    for g in genres or []:
        weighted.append((g.lower(), GENRE_WEIGHT))
    for c in categories or []:
        cl = c.lower()
        if "co-op" in cl or "multi-player" in cl and "pvp" not in cl:
            weighted.append(("co-op", 0.3))
    for word, w in weighted:
        if word in ("assassins",):
            word = "assassin"
        for group, _, keys in GROUPS:
            if word in keys:
                bonus = 1.0 + 0.3 * (len(keys) - keys.index(word)) / len(keys)
                if word in SPECIFIC:
                    bonus *= SPECIFIC_BOOST
                scores[group] = scores.get(group, 0.0) + w * bonus
    if not scores:
        return UNSORTED
    for group, factor in CATCH_ALL.items():
        if group in scores:
            scores[group] *= factor
    return max(scores.items(), key=lambda kv: (kv[1], -GROUP_NAMES.index(kv[0])))[0]


def classify(name: str, *, app_type: str = "", is_free: bool = False, genres=None, categories=None,
             tags=None, override: str | None = None) -> tuple[str, str]:
    """Return (root, group). A user override wins for the group (and moves it under Games
    when it's a gameplay group)."""
    root = root_for(name, app_type=app_type, is_free=is_free, genres=genres, tags=tags)
    if override:
        if override in GROUP_NAMES:
            return (ROOT_GAMES if root not in (ROOT_FREE,) else root), override
        if override in ROOTS:
            return override, group_for(genres=genres, categories=categories, tags=tags)
    if root == ROOT_TOOLS:
        return root, tool_subgroup(name, tags)
    if root == ROOT_DEMOS:
        return root, "Demos & Prologues"
    return root, group_for(genres=genres, categories=categories, tags=tags)
