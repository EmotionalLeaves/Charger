"""Progress: level, trophies, genre discovery, then neutral play stats. No money, no shaming."""
from __future__ import annotations

import time
from datetime import date, timedelta

import flet as ft

from .. import gamify, genres, logic, progress, sync
from . import fx
from ..logic import fmt_hours
from . import theme as T


def _bar(label: str, value: float, maxv: float, color: str, right: str) -> ft.Control:
    frac = 0 if maxv <= 0 else max(0.02, value / maxv)
    return ft.Column([
        ft.Row([ft.Text(label, color=T.TEXT, size=14, expand=True, max_lines=1, overflow=ft.TextOverflow.ELLIPSIS),
                T.muted(right, 13)]),
        ft.ProgressBar(value=frac, color=color, bgcolor=ft.Colors.with_opacity(0.12, T.SOFT), bar_height=10,
                       border_radius=5),
    ], spacing=4)


def build_stats(app) -> ft.Control:
    games = [g for g in app.games if g.root != genres.ROOT_TOOLS]
    now = int(time.time())
    total = sum(g.playtime for g in games)
    snaps = sync.snapshots(app.db, 0)
    ws, we = logic.week_bounds(now)
    month_start = int(time.mktime(date.today().replace(day=1).timetuple()))
    week = sum(logic.played_minutes_between(snaps, ws, we).values())
    month = sum(logic.played_minutes_between(snaps, month_start, now + 1).values())
    started = sum(1 for g in games if g.playtime > 0)
    untouched = len(games) - started
    since = app.db.one("SELECT MIN(taken_at) FROM snapshots")[0]

    def tile(label, value):
        return T.card(ft.Column([T.muted(label, 13), ft.Text(value, size=24, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD, color=T.TEXT)],
                                spacing=2), expand=True, padding=14)

    c: list[ft.Control] = []
    xp = gamify.total_xp(app.db)
    lvl = gamify.level_for(xp)
    c.append(fx.level_header(app.persona, app.db.get("avatar", ""), lvl))
    c.append(ft.Row([T.muted(f"{xp} XP earned in total. It only ever goes up.", 13)]))

    # trophies
    earned = progress.earned_badges(app.db)
    tot = progress.totals(app.db, app.games_by_id())
    order = sorted(gamify.BADGES, key=lambda b: (b.id not in earned, -earned.get(b.id, 0)))
    tiles = []
    def show(b, have, goal):
        app.page.show_dialog(fx.badge_detail(b, earned.get(b.id), have, goal, lambda e: app.page.pop_dialog()))
    for b in order:
        have, goal = gamify.badge_progress(b, tot)
        tiles.append(fx.badge_tile(b, b.id in earned, have, goal,
                                   on_click=lambda e, b=b, h=have, g=goal: show(b, h, g)))
    c.append(T.card(ft.Column([
        ft.Row([T.h2("Trophies"), ft.Text(f"{len(earned)}/{len(gamify.BADGES)}", color=fx.GOLD,
                                          weight=ft.FontWeight.BOLD, font_family=T.F_BOLD)], alignment=ft.MainAxisAlignment.SPACE_BETWEEN),
        ft.Row(tiles, wrap=True, spacing=2, run_spacing=10, alignment=ft.MainAxisAlignment.START),
    ], spacing=12)))

    # library explored ring
    tried, total_lib = progress.library_explored(app.games)
    if total_lib:
        frac = tried / total_lib
        ring = ft.Stack([ft.ProgressRing(value=frac, width=96, height=96, stroke_width=10, color=fx.GOLD,
                                         bgcolor=ft.Colors.with_opacity(0.15, T.SOFT)),
                         ft.Container(ft.Text(f"{round(frac * 100)}%", size=20, weight=ft.FontWeight.W_900, font_family=T.F_BLACK,
                                              color=T.TEXT), width=96, height=96, alignment=ft.Alignment.CENTER)],
                        width=96, height=96)
        c.append(T.card(ft.Row([ring, ft.Column([T.h2("Library explored"),
                                                 T.muted(f"{tried} of {total_lib} games played at least once. "
                                                         "Every new one is +40 XP.", 13)], spacing=4, expand=True)],
                               spacing=16)))

    # genre discovery
    disc = progress.genre_discovery(app.games)[:10]
    if disc:
        rows = [T.h2("Genres discovered")]
        for group, tried, total_g in disc:
            rows.append(_bar(group, tried, total_g, genres.COLORS.get(group, T.SOFT), f"{tried} / {total_g}"))
        c.append(T.card(ft.Column(rows, spacing=12)))

    # recent XP
    rec = progress.recent_xp(app.db, 5)
    if rec:
        c.append(T.card(ft.Column([T.h2("Recent rewards")] + [
            ft.Row([ft.Text(label, color=T.TEXT, size=14, expand=True, max_lines=1, overflow=ft.TextOverflow.ELLIPSIS),
                    fx.xp_pill(amount)]) for label, amount, _ in rec], spacing=10)))

    c.append(T.h2("Your play", 20))
    c.append(ft.Row([tile("All time", fmt_hours(total)), tile("This week", fmt_hours(week))], spacing=12))
    c.append(ft.Row([tile("This month", fmt_hours(month)), tile("Games started", f"{started}")], spacing=12))
    c.append(T.muted(f"{started} played at least once · {untouched} still to discover", 14))
    if since:
        c.append(T.muted(f"Weekly and monthly hours count from {date.fromtimestamp(since):%-d %b %Y}, "
                         "when this app first synced.", 12))

    # last 8 weeks
    weeks = []
    for i in range(7, -1, -1):
        s = ws - i * 7 * 86400
        weeks.append((date.fromtimestamp(s), sum(logic.played_minutes_between(snaps, s, s + 7 * 86400).values())))
    mx = max([m for _, m in weeks] + [1])
    bars = ft.Row([ft.Column([ft.Container(height=max(4, 110 * m / mx), width=22, border_radius=6,
                                           bgcolor=T.ACCENT_2 if m else ft.Colors.with_opacity(0.2, T.SOFT),
                                           tooltip=fmt_hours(m)),
                              T.muted(f"{d:%-d/%-m}", 10)], spacing=4,
                             horizontal_alignment=ft.CrossAxisAlignment.CENTER, alignment=ft.MainAxisAlignment.END)
                   for d, m in weeks], alignment=ft.MainAxisAlignment.SPACE_BETWEEN,
                  vertical_alignment=ft.CrossAxisAlignment.END, height=140)
    if any(m for _, m in weeks):
        c.append(T.card(ft.Column([T.h2("Recent weeks"), bars], spacing=12)))
    else:
        c.append(T.card(ft.Column([T.h2("Recent weeks"),
                                   T.muted("This fills in by itself as you play. Nothing to do here.", 14)],
                                  spacing=8)))

    # hours by genre
    by = {}
    for g in games:
        by[g.group] = by.get(g.group, 0) + g.playtime
    top = sorted(((k, v) for k, v in by.items() if v > 0), key=lambda kv: -kv[1])[:8]
    if top:
        mxg = top[0][1]
        c.append(T.card(ft.Column([T.h2("Where your hours went")] +
                                  [_bar(k, v, mxg, genres.COLORS.get(k, T.SOFT), fmt_hours(v)) for k, v in top],
                                  spacing=12)))

    # statuses
    counts = {}
    for g in games:
        s = g.status or "Backlog"
        counts[s] = counts.get(s, 0) + 1
    c.append(T.card(ft.Column([T.h2("Your shelves")] + [
        ft.Row([ft.Text(s, color=T.TEXT, expand=True), T.muted(str(counts.get(s, 0)))]) for s in logic.STATUSES],
        spacing=8)))

    pairs = [(r[0], r[1]) for r in app.db.q(
        "SELECT mood_before, mood_after FROM sessions WHERE mood_before IS NOT NULL AND mood_after IS NOT NULL")]
    insight = logic.mood_insight(pairs)
    n_sessions = app.db.one("SELECT COUNT(*) FROM sessions")[0]
    if n_sessions:
        c.append(T.card(ft.Column([T.h2("Little sessions"), T.muted(f"{n_sessions} started from this app.", 14)] +
                                  ([T.muted(insight, 14)] if insight else []), spacing=6)))
    return ft.ListView(c, spacing=14, padding=16, expand=True)
