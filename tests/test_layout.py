from gamelib import genres
from gamelib.logic import GameView
from gamelib.ui import layout as L


def games(n=240):
    out = []
    for i in range(n):
        g = genres.GROUP_NAMES[i % len(genres.GROUP_NAMES)]
        root = genres.ROOT_FREE if i % 17 == 0 else genres.ROOT_GAMES
        out.append(GameView(i, f"Game {i}", i * 7, 0, root, g))
    out.append(GameView(9999, "Aim Lab", 10, 0, genres.ROOT_TOOLS, "Aim Trainers"))
    return out


def overlaps(a, b):
    return a.x < b.x + b.w and b.x < a.x + a.w and a.y < b.y + b.h and b.y < a.y + a.h


def test_map_layout_no_overlap_and_edges_resolve():
    gs = games()
    nodes, edges, w, h = L.map_layout(gs, {f"g:{genres.ROOT_GAMES}:RPGs"})
    ids = {n.id for n in nodes}
    assert all(e.a in ids and e.b in ids for e in edges)
    same_col = [n for n in nodes if n.kind in ("group", "game")]
    for i, a in enumerate(same_col):
        for b in same_col[i + 1:]:
            assert not overlaps(a, b)
    games_nodes = [n for n in nodes if n.kind == "game"]
    assert len(games_nodes) == sum(1 for g in gs if g.group == "RPGs" and g.root == genres.ROOT_GAMES)
    assert all(n.y + n.h <= h + 1 and n.x + n.w <= w for n in nodes)


def test_web_layout_bubbles_inside_canvas():
    nodes, edges, size = L.web_layout(games())
    for n in nodes:
        assert 0 <= n.x and n.x + n.w <= size and 0 <= n.y and n.y + n.h <= size
    groups = [n for n in nodes if n.kind == "group"]
    assert len(groups) == len({(g.root, g.group) for g in games()})


def test_empty_library():
    nodes, edges, w, h = L.map_layout([], set())
    assert [n.kind for n in nodes] == ["root"]
