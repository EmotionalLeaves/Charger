"""Library screen: header, search, Map | Web | Shelf, Go to, Pick, zoom buttons."""
from __future__ import annotations

import asyncio

import flet as ft
import flet.canvas as cv

from .. import genres, steam
from ..logic import fmt_hours
from . import fx
from . import layout as L
from . import theme as T
from .theme import card, cover, dot, glow, h1, h2, header_img, muted


def _gradient_paint(x1, y1, x2, y2, c1, c2, width=3.0, opacity=0.85) -> ft.Paint:
    return ft.Paint(
        style=ft.PaintingStyle.STROKE, stroke_width=width, stroke_cap=ft.StrokeCap.ROUND,
        gradient=ft.PaintLinearGradient(begin=ft.Offset(x1, y1), end=ft.Offset(x2, y2),
                                        colors=[ft.Colors.with_opacity(opacity, c1),
                                                ft.Colors.with_opacity(opacity, c2)]),
    )


# Covers per shelf before "See all": keeps the Shelf view light even with thousands of games.
SHELF_MAX = 20


class LibraryScreen:
    def __init__(self, app):
        self.app = app
        self.mode = app.db.get("library_mode", "map")
        self.expanded: set[str] = set(app.db.get("map_expanded", []) or [])
        self.query = ""
        self.viewer: ft.InteractiveViewer | None = None
        self.body = ft.Container(left=0, top=0, right=0, bottom=0)
        self.zoom_col = ft.Column(spacing=10)
        self.progress = muted("", size=12, visible=False)
        self._fit_factor = 1.0
        self._viewers: dict = {}
        self._shown_mode = ""
        self._needs_fit = False
        self._dirty = True  # built lazily the first time the tab opens
        self.root = self._build()

    # ------------------------------------------------------------ frame
    def _stats_line(self) -> str:
        games = self.app.games
        n_groups = len({(g.root, g.group) for g in games if g.group != genres.UNSORTED})
        dlc = self.app.dlc_total
        import time as _t
        last = self.app.db.get("last_sync", 0) or 0
        mins = int((_t.time() - last) / 60) if last else None
        synced = "" if mins is None else (" · synced just now" if mins < 2 else
                                          f" · synced {mins} min ago" if mins < 120 else f" · synced {mins // 60} h ago")
        return f"{len(games)} games & apps · {dlc} DLC available · {n_groups} genres{synced}"

    def _build(self) -> ft.Control:
        name = self.app.persona or "Your"
        self.title = h1(f"{name}'s library" if self.app.persona else "Your library", 24)
        self.stats = muted(self._stats_line())
        self.search = ft.TextField(
            hint_text="Find a game or DLC", prefix_icon=ft.Icons.SEARCH, border_radius=28, filled=True,
            fill_color=T.CARD, border_color=ft.Colors.with_opacity(0.5, T.LINE), dense=False,
            on_change=self._on_search, text_size=16, content_padding=ft.Padding.symmetric(horizontal=16, vertical=14),
        )
        self.seg = ft.SegmentedButton(
            segments=[ft.Segment(value="map", label="Map"), ft.Segment(value="web", label="Web"),
                      ft.Segment(value="shelf", label="Shelf")],
            selected=[self.mode], show_selected_icon=False, on_change=self._on_mode,
        )
        goto = ft.PopupMenuButton(
            content=ft.Container(ft.Row([ft.Text("Go to", color=T.TEXT), ft.Icon(ft.Icons.ARROW_DROP_DOWN, color=T.MUTED)],
                                        spacing=2, tight=True),
                                 padding=ft.Padding.symmetric(horizontal=12, vertical=10), border_radius=20,
                                 bgcolor=T.CARD),
            items=self._goto_items(),
        )
        self.goto = goto
        pick = ft.Container(
            content=ft.Text("🎲 Pick", size=15, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD, color=T.TEXT),
            padding=ft.Padding.symmetric(horizontal=16, vertical=10), border_radius=20,
            gradient=ft.LinearGradient(colors=[T.ACCENT, "#db2777"]), shadow=glow(T.ACCENT, 0.5),
            on_click=lambda e: self.app.start_pick(None), ink=True,
        )
        controls_row = ft.Row([self.seg, goto, pick], spacing=8, scroll=ft.ScrollMode.HIDDEN)
        header = ft.Container(
            ft.Column([self.title, self.stats, self.progress, self.search, controls_row], spacing=10),
            padding=ft.Padding.only(left=16, right=16, top=12, bottom=8),
        )
        zoom = ft.Container(self.zoom_col, right=16, bottom=16)
        return ft.Column([header, ft.Stack([self.body, zoom], expand=True)], spacing=0, expand=True)

    def _goto_items(self):
        items = [ft.PopupMenuItem(content="All games (sort & filter)", on_click=lambda e: self.app.open_group(None, None))]
        for root, groups in L.tree(self.app.games).items():
            for group, games in groups.items():
                items.append(ft.PopupMenuItem(
                    content=f"{group} ({len(games)})",
                    on_click=lambda e, r=root, g=group: self.app.open_group(r, g)))
        return items

    def _visible(self) -> bool:
        return self.app.tab == 1 and len(self.app.page.views) == 1

    def mark_dirty(self):
        """Data changed. Rebuild now if on screen, otherwise next time the tab opens."""
        self._dirty = True
        if self._visible():
            self.refresh()

    def refresh(self):
        self._dirty = False
        self.title.value = f"{self.app.persona}'s library" if self.app.persona else "Your library"
        self.stats.value = self._stats_line()
        self.goto.items = self._goto_items()
        self._render_body()
        self._update()

    def _update(self):
        try:
            self.root.update()
        except Exception:
            self.app.page.update()

    def set_progress(self, text: str):
        self.progress.value = text
        self.progress.visible = bool(text)

    # ------------------------------------------------------------ events
    def _on_mode(self, e):
        sel = list(self.seg.selected or [])
        self.mode = sel[0] if sel else "map"
        self.app.db.set("library_mode", self.mode)
        self._render_body()
        self._update()

    def _on_search(self, e):
        self.query = (self.search.value or "").strip()
        self._render_body()
        self._update()

    async def _zoom(self, factor):
        if self.viewer:
            try:
                await self.viewer.zoom(factor)
            except Exception:
                pass

    async def _fit(self, e=None, delay: float = 0.0):
        if self.viewer:
            try:
                if delay:
                    await asyncio.sleep(delay)
                await self.viewer.reset()
                if self._fit_factor and abs(self._fit_factor - 1) > 0.02:
                    await self.viewer.zoom(self._fit_factor)
            except Exception:
                pass

    def _viewport_w(self) -> float:
        try:
            return float(self.app.page.width or 400)
        except Exception:
            return 400.0

    def _schedule_fit(self):
        """Zoom to fit once the viewer is actually on screen (zooming a hidden viewer is lost)."""
        self._needs_fit = True
        if self.app.tab == 1 and len(self.app.page.views) == 1:
            self._needs_fit = False
            try:
                self.app.page.run_task(self._fit, None, 0.35)
            except Exception:
                pass

    def on_show(self):
        if self._dirty:
            self._dirty = False
            self.title.value = f"{self.app.persona}'s library" if self.app.persona else "Your library"
            self.stats.value = self._stats_line()
            self.goto.items = self._goto_items()
            self._render_body()
        if self._needs_fit and self.viewer:
            self._schedule_fit()

    def _zoom_buttons(self, show: bool):
        def b(icon, handler):
            return ft.Container(ft.Icon(icon, color=T.TEXT), width=48, height=48, border_radius=24, bgcolor=T.CARD_HI,
                                alignment=ft.Alignment.CENTER, on_click=handler, ink=True, shadow=glow(T.ACCENT, 0.3))
        async def zin(e):
            await self._zoom(1.25)
        async def zout(e):
            await self._zoom(0.8)
        self.zoom_col.controls = [b(ft.Icons.ADD, zin), b(ft.Icons.REMOVE, zout), b(ft.Icons.FIT_SCREEN, self._fit)] if show else []

    # ------------------------------------------------------------ body
    def _render_body(self):
        from ..safety import timed
        with timed(f"library.{self.mode}{'.search' if self.query else ''}"):
            self._render_body_inner()

    def _render_body_inner(self):
        if not self.app.games:
            self._zoom_buttons(False)
            self.body.content = ft.Container(
                card(ft.Column([h2("Nothing here yet"),
                                muted("Pull down on the Today tab to sync, or check Settings → Steam account.")]),
                     ), padding=16)
            return
        if self.query:
            self._shown_mode = "search"
            self._zoom_buttons(False)
            self.body.content = self._search_results()
            return
        if self.mode == "web":
            self.body.content = self._web()
            self._zoom_buttons(True)
        elif self.mode == "shelf":
            self.viewer = None
            self._shown_mode = "shelf"
            self._zoom_buttons(False)
            self.body.content = self._shelf()
        else:
            self.body.content = self._map()
            self._zoom_buttons(True)

    # ---- search
    def _search_results(self) -> ft.Control:
        from ..logic import search
        games = search(self.app.games, self.query)
        dlc = self.app.db.q("SELECT d.appid, d.name, d.parent, g.name AS pname FROM dlc_names d "
                            "LEFT JOIN games g ON g.appid=d.parent WHERE d.name LIKE ? LIMIT 30", (f"%{self.query}%",))
        rows: list[ft.Control] = []
        for g in games:
            rows.append(ft.ListTile(
                leading=header_img(g.appid, g.name, 92, 43, 6), title=ft.Text(g.name, color=T.TEXT),
                subtitle=ft.Text(f"{g.group} · {fmt_hours(g.playtime)}" if g.playtime else g.group, color=T.MUTED),
                on_click=lambda e, a=g.appid: self.app.open_game(a)))
        if dlc:
            rows.append(ft.Container(muted("DLC (available for games you own)"), padding=ft.Padding.only(left=16, top=8)))
            for d in dlc:
                rows.append(ft.ListTile(
                    leading=ft.Icon(ft.Icons.EXTENSION, color=T.SOFT), title=ft.Text(d["name"], color=T.TEXT),
                    subtitle=ft.Text(f"for {d['pname'] or 'a game'}", color=T.MUTED),
                    on_click=lambda e, a=d["parent"]: self.app.open_game(a)))
        if not rows:
            rows.append(ft.Container(muted("No matches. Some DLC names only show up after you open the game once."),
                                     padding=16))
        return ft.ListView(rows, expand=True, padding=ft.Padding.only(bottom=24))

    # ---- map
    def _toggle(self, gid):
        if gid in self.expanded:
            self.expanded.discard(gid)
        else:
            self.expanded.add(gid)
        self.app.db.set("map_expanded", sorted(self.expanded))
        self._render_body()
        self._update()

    def _map(self) -> ft.Control:
        nodes, edges, w, h = L.map_layout(self.app.games, self.expanded)
        by_id = {n.id: n for n in nodes}
        shapes = []
        for e in edges:
            a, b = by_id[e.a], by_id[e.b]
            ops = L.drop(a, b) if b.kind == "game" else L.elbow(a, b)
            elems = []
            for op in ops:
                if op[0] == "M":
                    elems.append(cv.Path.MoveTo(op[1], op[2]))
                elif op[0] == "L":
                    elems.append(cv.Path.LineTo(op[1], op[2]))
                elif op[0] == "Q":
                    elems.append(cv.Path.QuadraticTo(op[1], op[2], op[3], op[4]))
                else:
                    elems.append(cv.Path.CubicTo(*op[1:]))
            (x1, y1), (x2, y2) = (ops[0][1], ops[0][2]), L.anchor_in(b)
            shapes.append(cv.Path(elems, paint=_gradient_paint(x1, y1, x2, y2, e.color_a, e.color_b,
                                                               2.0 if b.kind == "game" else 3.0)))
        items: list[ft.Control] = [cv.Canvas(shapes=shapes, width=w, height=h, left=0, top=0)]
        for n in nodes:
            items.append(self._map_node(n))
        return self._viewer_for("map", items, w, h, L.fit_scale(w, self._viewport_w(), lo=0.55))

    def _viewer_for(self, mode: str, items, w, h, fit: float) -> ft.InteractiveViewer:
        """Reuse one viewer per mode so expanding a genre keeps your zoom and position."""
        cached = self._viewers.get(mode)
        if cached:
            viewer, stack = cached
            stack.controls = items
            stack.width, stack.height = w, h
        else:
            stack = ft.Stack(items, width=w, height=h)
            viewer = ft.InteractiveViewer(content=stack, constrained=False, min_scale=0.2, max_scale=3.0,
                                          boundary_margin=ft.Margin.all(400), expand=True)
            self._viewers[mode] = (viewer, stack)
            self._fit_factor = fit
            self.viewer = viewer
            self._schedule_fit()
        self.viewer = viewer
        if mode != self._shown_mode:
            self._fit_factor = fit
            if cached:
                self._schedule_fit()
        self._shown_mode = mode
        return viewer

    def _map_node(self, n: L.Node) -> ft.Control:
        if n.kind == "root":
            return ft.Container(ft.Icon(ft.Icons.SPORTS_ESPORTS, color=T.TEXT, size=32), left=n.x, top=n.y,
                                width=n.w, height=n.h, border_radius=n.w, alignment=ft.Alignment.CENTER,
                                gradient=ft.RadialGradient(colors=[T.ACCENT, T.ACCENT_DEEP]), shadow=glow(T.ACCENT, 0.7))
        if n.kind == "branch":
            return ft.Container(
                ft.Row([dot(n.color, 12), ft.Text(n.label, color=T.TEXT, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD, size=14,
                                                  expand=True, max_lines=2), ft.Text(str(n.count), color=T.MUTED)],
                       spacing=8),
                left=n.x, top=n.y, width=n.w, height=n.h, padding=ft.Padding.symmetric(horizontal=12),
                bgcolor=T.CARD_HI, border_radius=n.h / 2, border=ft.Border.all(1.5, n.color), shadow=glow(n.color, 0.35))
        if n.kind == "game":
            return ft.Container(
                ft.Row([header_img(n.appid, n.label, 56, 26, 5),
                        ft.Text(n.label, color=T.TEXT, size=13, expand=True, max_lines=1, overflow=ft.TextOverflow.ELLIPSIS)],
                       spacing=8),
                left=n.x, top=n.y, width=n.w, height=n.h, padding=ft.Padding.symmetric(horizontal=7),
                bgcolor=T.CARD, border_radius=n.h / 2, border=ft.Border.all(1, ft.Colors.with_opacity(0.6, n.color)),
                on_click=lambda e, a=n.appid: self.app.open_game(a), ink=True)
        # group pill
        expanded = n.id in self.expanded
        thumbs = ft.Stack([ft.Container(header_img(a, "", 44, 21, 4), left=i * 14, top=i * 3,
                                        border=ft.Border.all(1, T.BG), border_radius=5)
                           for i, a in enumerate(n.appids[:2])], width=44 + 14, height=24)
        return ft.Container(
            ft.Row([dot(n.color), ft.Column([ft.Text(n.label, color=T.TEXT, size=14, weight=ft.FontWeight.W_600, font_family=T.F_BOLD,
                                                     max_lines=1, overflow=ft.TextOverflow.ELLIPSIS),
                                             ft.Text(f"{n.count}", color=T.MUTED, size=12)], spacing=0, expand=True),
                    thumbs,
                    ft.Icon(ft.Icons.ARROW_DROP_DOWN if expanded else ft.Icons.ARROW_RIGHT, color=T.MUTED)],
                   spacing=8, vertical_alignment=ft.CrossAxisAlignment.CENTER),
            left=n.x, top=n.y, width=n.w, height=n.h, padding=ft.Padding.only(left=12, right=4),
            bgcolor=T.CARD, border_radius=n.h / 2, border=ft.Border.all(1.5, ft.Colors.with_opacity(0.8, n.color)),
            shadow=glow(n.color, 0.25), on_click=lambda e, gid=n.id: self._toggle(gid),
            on_long_press=lambda e, r=n.root, g=n.group: self.app.open_group(r, g), ink=True,
        )

    # ---- web
    def _web(self) -> ft.Control:
        nodes, edges, size = L.web_layout(self.app.games)
        by_id = {n.id: n for n in nodes}
        shapes = []
        for e in edges:
            (x1, y1), (x2, y2) = L.center(by_id[e.a]), L.center(by_id[e.b])
            shapes.append(cv.Line(x1, y1, x2, y2, paint=_gradient_paint(x1, y1, x2, y2, e.color_a, e.color_b, 2.5, 0.7)))
        items: list[ft.Control] = [cv.Canvas(shapes=shapes, width=size, height=size, left=0, top=0)]
        for n in nodes:
            items.append(self._web_node(n))
        return self._viewer_for("web", items, size, size, L.fit_scale(size, self._viewport_w(), lo=0.25))

    def _web_node(self, n: L.Node) -> ft.Control:
        if n.kind == "user":
            avatar = self.app.db.get("avatar", "")
            inner = (ft.Image(src=avatar, width=n.w, height=n.h, fit=ft.BoxFit.COVER, border_radius=n.w,
                              error_content=ft.Icon(ft.Icons.PERSON, color=T.TEXT, size=48))
                     if avatar else ft.Icon(ft.Icons.PERSON, color=T.TEXT, size=48))
            return ft.Container(inner, left=n.x, top=n.y, width=n.w, height=n.h, border_radius=n.w,
                                alignment=ft.Alignment.CENTER, bgcolor=T.ACCENT_DEEP,
                                border=ft.Border.all(3, T.ACCENT), shadow=glow(T.ACCENT, 0.8))
        if n.kind == "hub":
            return ft.Container(ft.Text(n.label, color=T.TEXT, size=11, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD,
                                        text_align=ft.TextAlign.CENTER, max_lines=2),
                                left=n.x, top=n.y, width=n.w, height=n.h, border_radius=n.h / 2,
                                alignment=ft.Alignment.CENTER, bgcolor=T.CARD_HI, border=ft.Border.all(1.5, n.color),
                                padding=ft.Padding.symmetric(horizontal=6), shadow=glow(n.color, 0.4))
        # group bubble: circular collage of covers + count, label underneath
        d = n.w
        ids = n.appids[:4] or [0]
        if len(ids) == 1:
            collage = header_img(ids[0], n.label, d * 1.8, d, 0)
        else:
            half = d / 2
            tiles = [ft.Container(header_img(a, "", half * 1.6, half, 0), left=(i % 2) * half - half * 0.3,
                                  top=(i // 2) * half) for i, a in enumerate(ids[:4])]
            collage = ft.Stack(tiles, width=d, height=d)
        bubble = ft.Container(collage, width=d, height=d, border_radius=d, clip_behavior=ft.ClipBehavior.ANTI_ALIAS,
                              border=ft.Border.all(2.5, n.color), shadow=glow(n.color, 0.6))
        badge = ft.Container(ft.Text(str(n.count), size=11, color=T.TEXT, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD),
                             bgcolor=n.color, border_radius=10, padding=ft.Padding.symmetric(horizontal=6, vertical=1),
                             right=0, top=0)
        label = ft.Text(n.label, size=11, color=T.TEXT, text_align=ft.TextAlign.CENTER, max_lines=2, width=d + 60)
        return ft.Container(
            ft.Column([ft.Stack([bubble, badge], width=d, height=d), label], spacing=4,
                      horizontal_alignment=ft.CrossAxisAlignment.CENTER),
            left=n.x - 30, top=n.y, width=d + 60,
            on_click=lambda e, r=n.root, g=n.group: self.app.open_group(r, g))

    # ---- shelf
    def _shelf(self) -> ft.Control:
        shelves: list[ft.Control] = []
        cont = sorted([g for g in self.app.games if g.recent > 0 or g.status == "Playing"],
                      key=lambda g: -(g.last_played or 0))[:SHELF_MAX]
        pinned = [self.app.game(a) for a in (self.app.db.get("up_next", []) or [])]
        for title, items, color in (("Continue", cont, T.ACCENT_2), ("📌 Up next", [p for p in pinned if p], fx.GOLD)):
            if items:
                shelves.append(ft.Container(ft.Column([
                    ft.Row([dot(color), ft.Text(title, color=T.TEXT, size=16, weight=ft.FontWeight.W_600, font_family=T.F_BOLD)], spacing=8),
                    ft.ListView([fx.cover_card(g, 104, 156, lambda e, a=g.appid: self.app.open_game(a)) for g in items],
                                horizontal=True, height=184, spacing=10)], spacing=6),
                    padding=ft.Padding.symmetric(horizontal=16, vertical=6)))
        for root, groups in L.tree(self.app.games).items():
            shelves.append(ft.Container(muted(root.upper(), 12), padding=ft.Padding.only(left=16, top=12)))
            for group, games in groups.items():
                color = genres.COLORS.get(group, "#94a3b8")
                head = ft.Row([dot(color), ft.Text(group, color=T.TEXT, size=16, weight=ft.FontWeight.W_600, font_family=T.F_BOLD, expand=True),
                               ft.TextButton(f"See all {len(games)}",
                                             on_click=lambda e, r=root, g=group: self.app.open_group(r, g))],
                              spacing=8)
                tiles = [fx.cover_card(g, 104, 156, lambda e, a=g.appid: self.app.open_game(a))
                         for g in sorted(games, key=lambda g: (-g.playtime, g.name.lower()))[:SHELF_MAX]]
                shelves.append(ft.Container(ft.Column([head, ft.ListView(tiles, horizontal=True, height=184, spacing=10)],
                                                      spacing=6),
                                            padding=ft.Padding.symmetric(horizontal=16, vertical=6)))
        return ft.ListView(shelves, expand=True, padding=ft.Padding.only(bottom=24))
