"""Pure geometry for the Map (mind-map tree) and Web (radial) views. No Flet here."""
from __future__ import annotations

import math
from dataclasses import dataclass, field

from .. import genres


@dataclass
class Node:
    id: str
    kind: str  # root | branch | group | game | user | hub
    label: str
    x: float
    y: float
    w: float
    h: float
    color: str
    count: int = 0
    root: str = ""
    group: str = ""
    appid: int = 0
    appids: list[int] = field(default_factory=list)


@dataclass
class Edge:
    a: str
    b: str
    color_a: str
    color_b: str


# Sized so the collapsed tree is about 560 px wide: on a phone it opens at ~0.7x and stays readable.
PILL_W, PILL_H = 250.0, 56.0
GAME_W, GAME_H = 220.0, 40.0  # indented under the pill, same right edge
BRANCH_W, BRANCH_H = 170.0, 50.0
X_ROOT, X_BRANCH, X_GROUP, X_GAME = 12.0, 96.0, 316.0, 346.0
GAP_GROUP, GAP_GAME, GAP_BRANCH = 18.0, 8.0, 36.0


def tree(games) -> dict[str, dict[str, list]]:
    """root -> group -> [GameView] (only non-empty roots, groups sorted by size)."""
    out: dict[str, dict[str, list]] = {}
    for g in games:
        out.setdefault(g.root, {}).setdefault(g.group, []).append(g)
    ordered = {}
    for r in genres.ROOTS:
        if r in out:
            ordered[r] = dict(sorted(out[r].items(), key=lambda kv: (-len(kv[1]), kv[0])))
    return ordered


def _top_ids(games, n=3) -> list[int]:
    return [g.appid for g in sorted(games, key=lambda g: -g.playtime)[:n]]


def map_layout(games, expanded: set[str]) -> tuple[list[Node], list[Edge], float, float]:
    """Horizontal tree: root -> branches -> group pills -> (expanded) games."""
    t = tree(games)
    nodes: list[Node] = []
    edges: list[Edge] = []
    y = 40.0
    branch_nodes = []
    for root, groups in t.items():
        top = y
        for group, items in groups.items():
            gid = f"g:{root}:{group}"
            color = genres.COLORS.get(group, "#94a3b8")
            pill = Node(gid, "group", group, X_GROUP, y, PILL_W, PILL_H, color, len(items), root, group,
                        appids=_top_ids(items))
            nodes.append(pill)
            y += PILL_H + GAP_GROUP
            if gid in expanded:
                # Games hang *under* their genre, indented, so a phone never has to scroll sideways.
                gy = pill.y + PILL_H + GAP_GAME
                for g in sorted(items, key=lambda g: (-g.playtime, g.name.lower())):
                    nodes.append(Node(f"a:{g.appid}:{gid}", "game", g.name, X_GAME, gy, GAME_W, GAME_H, color,
                                      root=root, group=group, appid=g.appid))
                    edges.append(Edge(gid, f"a:{g.appid}:{gid}", color, color))
                    gy += GAME_H + GAP_GAME
                y = gy + GAP_GROUP
        bottom = y - GAP_GROUP
        bid = f"b:{root}"
        color = genres.COLORS.get(root, "#a78bfa")
        # Branch sits level with its first genres (not centred), so the top of the map is never empty.
        bn = Node(bid, "branch", root, X_BRANCH, top + (PILL_H - BRANCH_H) / 2, BRANCH_W, BRANCH_H, color,
                  sum(len(v) for v in groups.values()), root)
        branch_nodes.append(bn)
        for group in groups:
            edges.append(Edge(bid, f"g:{root}:{group}", color, genres.COLORS.get(group, color)))
        y += GAP_BRANCH
    height = max(y, 300.0)
    rootn = Node("root", "root", "", X_ROOT, 40 + (PILL_H - 64) / 2, 64, 64, "#8b5cf6")
    for bn in branch_nodes:
        edges.append(Edge("root", bn.id, "#8b5cf6", bn.color))
    nodes = [rootn] + branch_nodes + nodes
    width = X_GROUP + PILL_W + 12
    return nodes, edges, width, height


def anchor_out(n: Node) -> tuple[float, float]:
    return n.x + n.w, n.y + n.h / 2


def anchor_in(n: Node) -> tuple[float, float]:
    return n.x, n.y + n.h / 2


def drop(a: Node, b: Node, radius: float = 10.0) -> list[tuple]:
    """Connector from the bottom-left of a genre pill down into an indented game row."""
    x1, y1 = a.x + 16, a.y + a.h
    x2, y2 = anchor_in(b)
    return [("M", x1, y1), ("L", x1, y2 - radius), ("Q", x1, y2, x1 + radius, y2), ("L", x2, y2)]


def elbow(a: Node, b: Node, radius: float = 14.0) -> list[tuple]:
    """Tidy tree connector: out of `a`, down a shared trunk, rounded corner into `b`.
    Returns path ops: ("M", x, y), ("L", x, y), ("Q", cx, cy, x, y)."""
    x1, y1 = anchor_out(a)
    x2, y2 = anchor_in(b)
    trunk = x1 + min(28.0, (x2 - x1) / 2)
    dy = y2 - y1
    if abs(dy) < 2 * radius:
        dx = (x2 - x1) / 2
        return [("M", x1, y1), ("C", x1 + dx, y1, x2 - dx, y2, x2, y2)]
    sgn = 1 if dy > 0 else -1
    return [("M", x1, y1), ("L", trunk - radius, y1), ("Q", trunk, y1, trunk, y1 + sgn * radius),
            ("L", trunk, y2 - sgn * radius), ("Q", trunk, y2, trunk + radius, y2), ("L", x2, y2)]


def curve(a: Node, b: Node) -> tuple[tuple[float, float], tuple[float, float], tuple[float, float], tuple[float, float]]:
    x1, y1 = anchor_out(a)
    x2, y2 = anchor_in(b)
    dx = (x2 - x1) * 0.5
    return (x1, y1), (x1 + dx, y1), (x2 - dx, y2), (x2, y2)


# ------------------------------------------------------------------ web
def web_layout(games) -> tuple[list[Node], list[Edge], float]:
    """Radial network: user in the centre, root hubs around it, group bubbles outside."""
    t = tree(games)
    groups = [(root, group, items) for root, gs in t.items() for group, items in gs.items()]
    n = max(len(groups), 1)
    # Two staggered rings keep many genres from spreading the web too wide for a phone.
    r_outer = max(260.0, 38.0 * n / math.pi + 140)
    size = 2 * (r_outer + 50) + 200
    c = size / 2
    nodes = [Node("user", "user", "", c - 50, c - 50, 100, 100, "#8b5cf6")]
    edges = []
    # angle span per root proportional to its group count
    idx = 0
    roots = list(t.keys())
    for root in roots:
        k = len(t[root])
        a0 = 2 * math.pi * idx / n
        a1 = 2 * math.pi * (idx + k) / n
        mid = (a0 + a1) / 2 - math.pi / 2
        color = genres.COLORS.get(root, "#a78bfa")
        # Small roots sit next to each other; alternate their distance so hub labels never collide.
        hr = 150 if roots.index(root) % 2 == 0 else 225
        hx, hy = c + hr * math.cos(mid), c + hr * math.sin(mid)
        hub = Node(f"h:{root}", "hub", root, hx - 60, hy - 22, 120, 44, color,
                   sum(len(v) for v in t[root].values()), root)
        nodes.append(hub)
        edges.append(Edge("user", hub.id, "#8b5cf6", color))
        for j, (group, items) in enumerate(t[root].items()):
            ang = 2 * math.pi * (idx + j + 0.5) / n - math.pi / 2
            d = 70 + 50 * min(1.0, math.sqrt(len(items)) / 8)
            r = r_outer + (40 if (idx + j) % 2 else -40)
            bx, by = c + r * math.cos(ang), c + r * math.sin(ang)
            gc = genres.COLORS.get(group, color)
            nodes.append(Node(f"g:{root}:{group}", "group", group, bx - d / 2, by - d / 2, d, d, gc, len(items),
                              root, group, appids=_top_ids(items, 4)))
            edges.append(Edge(hub.id, f"g:{root}:{group}", color, gc))
        idx += k
    return nodes, edges, size


def center(n: Node) -> tuple[float, float]:
    return n.x + n.w / 2, n.y + n.h / 2


def fit_scale(content_w: float, viewport_w: float, lo: float = 0.3, hi: float = 1.0) -> float:
    """Initial zoom so the content's width fits the screen."""
    if content_w <= 0 or viewport_w <= 0:
        return 1.0
    return max(lo, min(hi, (viewport_w - 8) / content_w))
