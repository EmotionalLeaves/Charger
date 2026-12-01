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


PILL_W, PILL_H = 270.0, 58.0
GAME_W, GAME_H = 230.0, 40.0
BRANCH_W, BRANCH_H = 210.0, 50.0
X_ROOT, X_BRANCH, X_GROUP, X_GAME = 30.0, 170.0, 470.0, 820.0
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
                gy = pill.y
                for g in sorted(items, key=lambda g: (-g.playtime, g.name.lower())):
                    nodes.append(Node(f"a:{g.appid}:{gid}", "game", g.name, X_GAME, gy, GAME_W, GAME_H, color,
                                      root=root, group=group, appid=g.appid))
                    edges.append(Edge(gid, f"a:{g.appid}:{gid}", color, color))
                    gy += GAME_H + GAP_GAME
                y = max(y, gy + GAP_GROUP)
        bottom = y - GAP_GROUP
        bid = f"b:{root}"
        color = genres.COLORS.get(root, "#a78bfa")
        bn = Node(bid, "branch", root, X_BRANCH, (top + bottom) / 2 - BRANCH_H / 2, BRANCH_W, BRANCH_H, color,
                  sum(len(v) for v in groups.values()), root)
        branch_nodes.append(bn)
        for group in groups:
            edges.append(Edge(bid, f"g:{root}:{group}", color, genres.COLORS.get(group, color)))
        y += GAP_BRANCH
    height = max(y, 300.0)
    rootn = Node("root", "root", "", X_ROOT, height / 2 - 40, 80, 80, "#8b5cf6")
    for bn in branch_nodes:
        edges.append(Edge("root", bn.id, "#8b5cf6", bn.color))
    nodes = [rootn] + branch_nodes + nodes
    width = X_GAME + GAME_W + 60 if any(n.kind == "game" for n in nodes) else X_GROUP + PILL_W + 60
    return nodes, edges, width, height


def anchor_out(n: Node) -> tuple[float, float]:
    return n.x + n.w, n.y + n.h / 2


def anchor_in(n: Node) -> tuple[float, float]:
    return n.x, n.y + n.h / 2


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
    r_outer = max(330.0, 60.0 * n / math.pi + 140)
    size = 2 * r_outer + 300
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
        hx, hy = c + 170 * math.cos(mid), c + 170 * math.sin(mid)
        hub = Node(f"h:{root}", "hub", root, hx - 60, hy - 22, 120, 44, color,
                   sum(len(v) for v in t[root].values()), root)
        nodes.append(hub)
        edges.append(Edge("user", hub.id, "#8b5cf6", color))
        for j, (group, items) in enumerate(t[root].items()):
            ang = 2 * math.pi * (idx + j + 0.5) / n - math.pi / 2
            d = 70 + 50 * min(1.0, math.sqrt(len(items)) / 8)
            bx, by = c + r_outer * math.cos(ang), c + r_outer * math.sin(ang)
            gc = genres.COLORS.get(group, color)
            nodes.append(Node(f"g:{root}:{group}", "group", group, bx - d / 2, by - d / 2, d, d, gc, len(items),
                              root, group, appids=_top_ids(items, 4)))
            edges.append(Edge(hub.id, f"g:{root}:{group}", color, gc))
        idx += k
    return nodes, edges, size


def center(n: Node) -> tuple[float, float]:
    return n.x + n.w / 2, n.y + n.h / 2
