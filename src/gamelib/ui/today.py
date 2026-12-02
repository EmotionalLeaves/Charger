"""Today: your level, one big pick, today's quests, and at most two gentle suggestions."""
from __future__ import annotations

import random
import time
from datetime import date

import flet as ft

from .. import gamify, logic, progress
from ..logic import MOODS, fmt_hours
from . import fx
from . import theme as T


class TodayScreen:
    def __init__(self, app):
        self.app = app
        self.mood: str | None = app.db.get("last_mood")
        self.pick_id: int | None = None
        self.col = ft.ListView(spacing=16, padding=ft.Padding.only(left=16, right=16, top=12, bottom=32), expand=True)
        self.root = ft.RefreshIndicator(content=self.col, on_refresh=self._on_refresh, expand=True)

    async def _on_refresh(self, e):
        last = self.app.db.get("last_sync", 0) or 0
        res = await self.app.background_sync(force=False)
        if res and not res.ran and not res.error:
            mins = max(1, int((time.time() - last) / 60))
            self.app.toast(f"Already up to date (synced {mins} min ago).")
        elif res and res.error:
            self.app.toast("Couldn't reach Steam right now. Showing what's saved.")

    # ------------------------------------------------------------------ pick of the day
    def _todays_pick(self):
        """Stable for the day and mood, so the hero doesn't jump around every time you look."""
        if self.pick_id:
            g = self.app.game(self.pick_id)
            if g and logic.eligible(g):
                return g
        seed = f"{date.today().isoformat()}|{self.mood}|{self.app.db.get('reroll', 0)}"
        g = logic.pick(self.app.games, self.mood, rng=random.Random(seed))
        self.pick_id = g.appid if g else None
        return g

    def _reroll(self, e=None):
        self.app.db.set("reroll", int(self.app.db.get("reroll", 0) or 0) + 1)
        self.pick_id = None
        self.refresh()

    # ------------------------------------------------------------------ build
    def refresh(self, update: bool = True):
        app = self.app
        c: list[ft.Control] = []
        lvl = gamify.level_for(gamify.total_xp(app.db))
        c.append(fx.level_header(app.persona, app.db.get("avatar", ""), lvl, on_click=lambda e: app.go_tab(2)))
        if app.db.get("library_hidden"):
            from .setup import PRIVACY_STEPS
            c.append(T.card(ft.Column([T.h2("Steam is hiding your games"), T.muted(PRIVACY_STEPS, 15)], spacing=8),
                            color=T.CARD_HI))
        followup = self._followup_card()
        if followup:
            c.append(followup)
        c.append(self._hero())
        c.append(fx.quests_card(progress.quest_states(app.db, app.games_by_id()), on_claim=self._claim))
        sugg = [s for s in logic.rediscovery(app.games, int(time.time())) if s[1].appid != self.pick_id][:2]
        if sugg:
            c.append(T.h2("Maybe these?"))
            c.append(ft.Row([self._suggestion(k, g) for k, g in sugg], spacing=12))
        insight = self._mood_insight()
        if insight:
            c.append(T.card(ft.Row([ft.Text("🌱", size=22), T.muted(insight, 14, expand=True)], spacing=12), padding=14))
        pause = self._reminder_pause_card()
        if pause:
            c.append(pause)
        self.col.controls = c
        if update:
            try:
                self.col.update()
            except Exception:
                app.page.update()

    def _claim(self, st):
        r = progress.claim(self.app.db, self.app.games_by_id(), st)
        self.app.reward(r)
        if not r.xp:
            self.refresh()

    def _hero(self) -> ft.Control:
        g = self._todays_pick()
        minutes = int(self.app.db.get("session_minutes", 15) or 15)

        def set_mood(m):
            self.mood = None if self.mood == m else m
            self.app.db.set("last_mood", self.mood)
            self.pick_id = None
            self.refresh()
        chips = ft.Row([T.chip(label.replace("Something ", "").capitalize(), selected=self.mood == key,
                               on_click=lambda e, k=key: set_mood(k)) for key, label in MOODS.items()],
                       spacing=8, scroll=ft.ScrollMode.HIDDEN)
        head = ft.Row([T.h2("Your pick for today", 18),
                       ft.TextButton("Another", icon=ft.Icons.REFRESH_ROUNDED, on_click=self._reroll)],
                      alignment=ft.MainAxisAlignment.SPACE_BETWEEN)
        if not g:
            return ft.Column([head, T.card(T.muted("Once your library syncs, I'll pick something here."))])
        last = self.app.db.one("SELECT note FROM sessions WHERE appid=? AND note IS NOT NULL ORDER BY started_at DESC "
                               "LIMIT 1", (g.appid,))
        sub = logic.pick_reason(g, self.mood, last[0] if last else None)
        card = fx.hero_card(g.appid, g.name, g.group, sub,
                            on_play=lambda e: self.app.start_pick(self.mood, appid=g.appid),
                            on_spin=lambda e: self.app.start_pick(self.mood),
                            on_open=lambda e: self.app.open_game(g.appid), minutes=minutes)
        return ft.Column([head, card, chips], spacing=10)

    def _suggestion(self, kind: str, g) -> ft.Control:
        label = {"continue": "Pick up again", "revisit": f"{fmt_hours(g.playtime)} played · revisit?",
                 "untouched": "Waiting quietly"}.get(kind, "")
        return ft.Container(
            ft.Column([T.header_img(g.appid, g.name, 400, 80, 12),
                       ft.Text(g.name, size=14, weight=ft.FontWeight.W_600, color=T.TEXT, max_lines=1,
                               overflow=ft.TextOverflow.ELLIPSIS),
                       ft.Text(label, size=12, color=T.MUTED, max_lines=1)], spacing=6),
            expand=True, padding=10, border_radius=18, bgcolor=T.CARD, ink=True,
            border=ft.Border.all(1, ft.Colors.with_opacity(0.4, T.LINE)),
            on_click=lambda e, a=g.appid: self.app.open_game(a))

    def _mood_insight(self) -> str | None:
        pairs = [(r[0], r[1]) for r in self.app.db.q(
            "SELECT mood_before, mood_after FROM sessions WHERE mood_before IS NOT NULL AND mood_after IS NOT NULL")]
        return logic.mood_insight(pairs)

    def _followup_card(self) -> ft.Control | None:
        """A session that ended while the app was closed: let the user claim it."""
        now = int(time.time())
        r = self.app.db.one("SELECT * FROM sessions WHERE ended_at IS NULL AND started_at > ? "
                            "AND started_at + planned_min*60 < ? ORDER BY started_at DESC LIMIT 1",
                            (now - 12 * 3600, now))
        if not r:
            return None
        g = self.app.game(r["appid"])
        sid, appid = r["id"], r["appid"]

        def finish(mood):
            self.app.db.x("UPDATE sessions SET mood_after=?, ended_at=? WHERE id=?", (mood, int(time.time()), sid))
            if mood:
                progress.log(self.app.db, "mood", appid)
                gamify.award(self.app.db, "mood", f"mood:{sid}:after", appid=appid, label="Mood check-in")
            self.app.record("session_done", appid=appid, ref=f"session:{sid}:done", label="Session complete")
            self.refresh()
        faces = ft.Row([ft.Container(ft.Text(f, size=28), on_click=lambda e, v=i + 1: finish(v), padding=6,
                                     border_radius=12, ink=True) for i, f in enumerate(logic.MOOD_FACES)],
                       alignment=ft.MainAxisAlignment.SPACE_BETWEEN)
        return T.card(ft.Column([
            T.h2(f"Session complete{(': ' + g.name) if g else ''} ✨"),
            T.muted("Tap how you feel to collect your XP, or just collect it.", 14), faces,
            ft.Row([fx.xp_pill(gamify.XP["session_done"]), ft.TextButton("Collect", on_click=lambda e: finish(None))],
                   alignment=ft.MainAxisAlignment.SPACE_BETWEEN)], spacing=10),
            color=T.CARD_HI, glow_color=fx.GOLD)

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
