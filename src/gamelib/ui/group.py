"""A list of games (one group, or everything) with sort and filter."""
from __future__ import annotations

import flet as ft

from .. import genres
from ..logic import fmt_hours
from . import theme as T

SORTS = {"name": "Name", "playtime": "Playtime", "last": "Last played", "added": "Recently added"}
FILTERS = {"all": "All", "played": "Played", "unplayed": "Not started"}


def sort_games(games, key: str):
    if key == "playtime":
        return sorted(games, key=lambda g: (-g.playtime, g.name.lower()))
    if key == "last":
        return sorted(games, key=lambda g: (-(g.last_played or 0), g.name.lower()))
    if key == "added":
        return sorted(games, key=lambda g: (-(g.first_seen or 0), g.name.lower()))
    return sorted(games, key=lambda g: g.name.lower())


def filter_games(games, played: str, group: str | None):
    out = games
    if group:
        out = [g for g in out if g.group == group]
    if played == "played":
        out = [g for g in out if g.playtime > 0]
    elif played == "unplayed":
        out = [g for g in out if g.playtime == 0]
    return out


def build_group_view(app, root, group) -> ft.View:
    state = {"sort": app.db.get("list_sort", "name"), "played": "all", "group": None, "grid": app.db.get("list_grid", True)}
    body = ft.Container(expand=True)
    bar = ft.Column(spacing=8)

    def base():
        gs = app.games
        if root and group:
            gs = [g for g in gs if g.root == root and g.group == group]
        return gs

    def render():
        gs = sort_games(filter_games(base(), state["played"], state["group"]), state["sort"])
        sort_dd = ft.Dropdown(value=state["sort"], options=[ft.DropdownOption(key=k, text=v) for k, v in SORTS.items()],
                              on_select=lambda e: setv("sort", e.control.value), dense=True, width=170, label="Sort")
        played_dd = ft.Dropdown(value=state["played"], options=[ft.DropdownOption(key=k, text=v) for k, v in FILTERS.items()],
                                on_select=lambda e: setv("played", e.control.value), dense=True, width=150, label="Show")
        row = [sort_dd, played_dd]
        if not group:
            gnames = sorted({g.group for g in app.games})
            row.append(ft.Dropdown(value=state["group"] or "", label="Genre", dense=True, width=220,
                                   options=[ft.DropdownOption(key="", text="Any genre")] +
                                           [ft.DropdownOption(key=n, text=n) for n in gnames],
                                   on_select=lambda e: setv("group", e.control.value or None)))
        row.append(ft.IconButton(ft.Icons.VIEW_LIST if state["grid"] else ft.Icons.GRID_VIEW, icon_color=T.MUTED,
                                 on_click=lambda e: setv("grid", not state["grid"])))
        bar.controls = [ft.Row(row, scroll=ft.ScrollMode.AUTO, spacing=8), T.muted(f"{len(gs)} games", 13)]
        if not gs:
            body.content = ft.Container(T.muted("Nothing matches. Try a different filter.", 15), padding=20)
        elif state["grid"]:
            body.content = ft.GridView(
                [ft.Container(ft.Column([T.cover(g.appid, g.name, 110, 165),
                                         ft.Text(g.name, size=12, color=T.MUTED, max_lines=1,
                                                 overflow=ft.TextOverflow.ELLIPSIS)], spacing=4),
                              on_click=lambda e, a=g.appid: app.open_game(a)) for g in gs],
                max_extent=124, child_aspect_ratio=0.56, spacing=10, run_spacing=10, expand=True,
                padding=ft.Padding.only(left=16, right=16, bottom=24))
        else:
            body.content = ft.ListView(
                [ft.ListTile(leading=T.header_img(g.appid, g.name, 92, 43, 6), title=ft.Text(g.name, color=T.TEXT),
                             subtitle=ft.Text(f"{g.group} · {fmt_hours(g.playtime)}" if g.playtime else g.group,
                                              color=T.MUTED),
                             on_click=lambda e, a=g.appid: app.open_game(a)) for g in gs],
                expand=True, padding=ft.Padding.only(bottom=24))

    def setv(k, v):
        state[k] = v
        if k == "sort":
            app.db.set("list_sort", v)
        if k == "grid":
            app.db.set("list_grid", v)
        render()
        app.page.update()

    render()
    title = group or "All games"
    color = genres.COLORS.get(group or "", T.ACCENT)
    return app.detail_view(title, [ft.Container(bar, padding=ft.Padding.only(left=16, right=16, top=8)), body],
                           route="/group")
