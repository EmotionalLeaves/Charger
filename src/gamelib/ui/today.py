"""Today: one clear primary action ("Just 15 minutes") plus at most 3 gentle suggestions."""
from __future__ import annotations

import time

import flet as ft

from .. import logic, sync
from ..logic import MOODS, fmt_hours
from . import theme as T


class TodayScreen:
    def __init__(self, app):
        self.app = app
        self.mood: str | None = app.db.get("last_mood")
        self.col = ft.ListView(spacing=16, padding=ft.Padding.only(left=16, right=16, top=16, bottom=32), expand=True)
        self.root = ft.RefreshIndicator(content=self.col, on_refresh=self._on_refresh, expand=True)

    async def _on_refresh(self, e):
        last = self.app.db.get("last_sync", 0) or 0
        res = await self.app.background_sync(force=False)
        if res and not res.ran and not res.error:
            mins = max(1, int((time.time() - last) / 60))
            self.app.toast(f"Synced {mins} min ago. Steam updates every so often, so this is fresh enough.")
        elif res and res.error:
            self.app.toast("Couldn't reach Steam right now. Showing what's saved.")

    # ------------------------------------------------------------------ build
    def refresh(self, update: bool = True):
        app = self.app
        c: list[ft.Control] = []
        hello = f"Hey {app.persona}" if app.persona else "Hey"
        c.append(ft.Column([T.h1(hello, 26), T.muted("No pressure. Just a little fun, if you feel like it.", 15)],
                           spacing=4))
        if app.db.get("library_hidden"):
            from .setup import PRIVACY_STEPS
            c.append(T.card(ft.Column([T.h2("Steam is hiding your games"), T.muted(PRIVACY_STEPS, 15)], spacing=8),
                            color=T.CARD_HI))
        followup = self._followup_card()
        if followup:
            c.append(followup)
        c.append(self._fifteen_card())
        goal = self._goal_line()
        if goal:
            c.append(goal)
        sugg = logic.rediscovery(app.games, int(time.time()))
        if sugg:
            c.append(T.h2("Maybe these?"))
            for kind, g in sugg:
                c.append(self._suggestion(kind, g))
        insight = self._mood_insight()
        if insight:
            c.append(T.card(ft.Row([ft.Text("🌱", size=22), T.muted(insight, 15, expand=True)], spacing=12)))
        pause = self._reminder_pause_card()
        if pause:
            c.append(pause)
        self.col.controls = c
        if update:
            app.page.update()

    def _fifteen_card(self) -> ft.Control:
        def set_mood(m):
            self.mood = None if self.mood == m else m
            self.app.db.set("last_mood", self.mood)
            self.refresh()
        chips = ft.Row([T.chip(label, selected=self.mood == key, on_click=lambda e, k=key: set_mood(k))
                        for key, label in MOODS.items()], wrap=True, spacing=8, run_spacing=8)
        return T.card(ft.Column([
            ft.Row([ft.Text("⏱️", size=28), ft.Column([T.h2("Just 15 minutes", 20),
                                                      T.muted("One game, a short timer, stop whenever you like.")],
                                                     spacing=2, expand=True)], spacing=12),
            T.primary_button("Pick one for me", lambda e: self.app.start_pick(self.mood), ft.Icons.PLAY_ARROW_ROUNDED),
            T.muted("In the mood for…", 13),
            chips,
        ], spacing=14), glow_color=T.ACCENT, color=T.CARD)

    def _suggestion(self, kind: str, g) -> ft.Control:
        if kind == "continue":
            text = f"Pick up {g.name} where you left off?"
        elif kind == "revisit":
            text = f"You played {g.name} for {fmt_hours(g.playtime)}. Want to revisit?"
        else:
            text = f"{g.name} has been waiting quietly. Curious?"
        return T.card(ft.Row([T.header_img(g.appid, g.name, 96, 45, 8), ft.Text(text, color=T.TEXT, size=15, expand=True)],
                             spacing=12), padding=12, on_click=lambda e, a=g.appid: self.app.open_game(a))

    def _goal_line(self) -> ft.Control | None:
        target = int(self.app.db.get("weekly_goal", 0) or 0)
        if target <= 0:
            return None
        start, end = logic.week_bounds(int(time.time()))
        starts = [r[0] for r in self.app.db.q("SELECT started_at FROM sessions WHERE started_at >= ?", (start,))]
        days = logic.play_days(sync.snapshots(self.app.db, start - 14 * 86400), starts, start, end)
        st = logic.goal_state(target, len(days))
        dots = ft.Row([ft.Container(width=14, height=14, border_radius=7,
                                    bgcolor=T.ACCENT_2 if i < st.done else ft.Colors.with_opacity(0.25, T.SOFT))
                       for i in range(max(target, st.done))], spacing=6)
        return T.card(ft.Column([T.muted(st.message, 15), dots], spacing=10), padding=14)

    def _mood_insight(self) -> str | None:
        pairs = [(r[0], r[1]) for r in self.app.db.q(
            "SELECT mood_before, mood_after FROM sessions WHERE mood_before IS NOT NULL AND mood_after IS NOT NULL")]
        return logic.mood_insight(pairs)

    def _followup_card(self) -> ft.Control | None:
        """A session that ended while the app was closed: offer the optional 'how was it?' tap."""
        now = int(time.time())
        r = self.app.db.one("SELECT * FROM sessions WHERE ended_at IS NULL AND started_at > ? "
                            "AND started_at + planned_min*60 < ? ORDER BY started_at DESC LIMIT 1",
                            (now - 12 * 3600, now))
        if not r:
            return None
        g = self.app.game(r["appid"])
        sid = r["id"]

        def answer(v):
            self.app.db.x("UPDATE sessions SET mood_after=?, ended_at=? WHERE id=?", (v, int(time.time()), sid))
            self.app.toast(logic.celebration())
            self.refresh()

        def skip(e):
            self.app.db.x("UPDATE sessions SET ended_at=? WHERE id=?", (int(time.time()), sid))
            self.refresh()
        faces = ft.Row([ft.Container(ft.Text(f, size=28), on_click=lambda e, v=i + 1: answer(v), padding=6,
                                     border_radius=12, ink=True) for i, f in enumerate(logic.MOOD_FACES)],
                       alignment=ft.MainAxisAlignment.SPACE_BETWEEN)
        return T.card(ft.Column([
            T.h2(f"Nice, you played{(' ' + g.name) if g else ''}."),
            T.muted("How do you feel now? Totally optional.", 15), faces,
            ft.TextButton("Skip", on_click=skip)], spacing=10), color=T.CARD_HI)

    def _reminder_pause_card(self) -> ft.Control | None:
        r = self.app.db.get("reminder", {}) or {}
        if not r.get("on") or self.app.ignored < 3 or self.app.db.get("pause_offer_dismissed_at", 0) > r.get("since", 0):
            return None

        async def pause(e):
            from .settings import set_reminder
            await set_reminder(self.app, False)
            self.app.ignored = 0
            self.app.toast("Reminders paused. You can turn them back on any time.")
            self.refresh()

        def keep(e):
            self.app.db.set("pause_offer_dismissed_at", int(time.time()))
            self.refresh()
        return T.card(ft.Column([
            T.h2("Reminders taking a break?"),
            T.muted("The last few didn't land at a good time. Want to pause them for now?", 15),
            ft.Row([T.soft_button("Pause them", pause), ft.TextButton("Keep them", on_click=keep)], spacing=8),
        ], spacing=10))
