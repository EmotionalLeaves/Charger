"""The "Just 15 minutes" flow: one pick, optional mood tap, launch, gentle timer."""
from __future__ import annotations

import asyncio
import random
import time
from datetime import timedelta

import flet as ft

from .. import logic
from ..logic import MOODS, fmt_hours
from . import theme as T

NOTIFY_ID = 1501
# Gets slower like a wheel settling; total ~1.3 s so it stays fun, not a wait.
# 5 minutes is the "tiny step" option for days when 15 feels like a lot.
DURATIONS = (5, 15, 30)
SPIN_DELAYS = [0.06, 0.06, 0.07, 0.08, 0.1, 0.12, 0.15, 0.2, 0.26, 0.3]


class Session:
    def __init__(self, app, mood=None, appid=None):
        self.app = app
        self.mood = mood
        self.minutes = int(app.db.get("session_minutes", 15) or 15)
        self.mood_before: int | None = None
        self.sid: int | None = None
        self.started = 0
        self.running = False
        self.game = app.game(appid) if appid else self._pick()
        self.content = ft.Column(spacing=18, horizontal_alignment=ft.CrossAxisAlignment.STRETCH)
        self.timer_text = ft.Text("", size=56, weight=ft.FontWeight.BOLD, color=T.TEXT, text_align=ft.TextAlign.CENTER)
        self.ring = ft.ProgressRing(value=0, width=220, height=220, stroke_width=10, color=T.ACCENT_2,
                                    bgcolor=ft.Colors.with_opacity(0.15, T.SOFT))
        self.show_pick()

    def _pick(self):
        g = logic.pick(self.app.games, self.mood, avoid=self.app.last_pick)
        if g:
            self.app.last_pick = {g.appid}
        return g

    # ------------------------------------------------------------------ step 1: the pick
    def show_pick(self):
        g = self.game
        if not g:
            self.content.controls = [T.h2("Nothing to pick from yet"),
                                     T.muted("Once your library syncs, I'll pick something here.")]
            return
        mood_label = MOODS.get(self.mood, "")
        sub = f"{g.group} · {fmt_hours(g.playtime)} played" if g.playtime else f"{g.group} · not started yet"

        def face(i, f):
            sel = self.mood_before == i + 1
            return ft.Container(ft.Text(f, size=30), padding=8, border_radius=14, ink=True,
                                bgcolor=ft.Colors.with_opacity(0.35, T.ACCENT) if sel else None,
                                on_click=lambda e, v=i + 1: self._set_mood_before(v))

        self.content.controls = [
            T.muted(f"{mood_label} → here's one" if mood_label else "Here's one", 14),
            ft.Container(T.header_img(g.appid, g.name, 360, 168, 18), alignment=ft.Alignment.CENTER,
                         on_click=lambda e: self.app.open_game(g.appid)),
            T.h1(g.name, 24),
            T.muted(sub, 15),
            T.card(ft.Column([T.muted("How are you feeling right now? (optional, one tap)", 14),
                              ft.Row([face(i, f) for i, f in enumerate(logic.MOOD_FACES)],
                                     alignment=ft.MainAxisAlignment.SPACE_BETWEEN)], spacing=8), padding=12),
            ft.Row([T.chip(f"{m} min", selected=self.minutes == m, on_click=lambda e, m=m: self._set_minutes(m))
                    for m in DURATIONS], spacing=8, alignment=ft.MainAxisAlignment.CENTER),
            T.primary_button(f"Play for {self.minutes} minutes", self.start, ft.Icons.PLAY_ARROW_ROUNDED),
            ft.Row([T.soft_button("Another one", self.another, ft.Icons.CASINO, expand=True),
                    T.soft_button("Not now", lambda e: self.app.pop(), expand=True)], spacing=10),
        ]

    def _set_minutes(self, m):
        self.minutes = m
        self.app.db.set("session_minutes", m)
        self.show_pick()
        self.app.page.update()

    def _set_mood_before(self, v):
        self.mood_before = None if self.mood_before == v else v
        self.show_pick()
        self.app.page.update()

    async def another(self, e=None):
        await self.spin()

    async def spin(self):
        """A short slot-machine shuffle before landing on the pick. Pure fun, about a second."""
        final = self._pick()
        pool = logic.mood_filter(self.app.games, self.mood) or logic.mood_filter(self.app.games, None)
        if not final or len(pool) < 2:
            self.game = final
            self.show_pick()
            self.app.page.update()
            return
        img = ft.Container(alignment=ft.Alignment.CENTER)
        name = ft.Text("", size=22, weight=ft.FontWeight.BOLD, color=T.TEXT, text_align=ft.TextAlign.CENTER)
        self.content.controls = [T.muted("Spinning…", 14), img, name]
        rng = random.Random()
        for delay in SPIN_DELAYS:
            g = rng.choice(pool)
            img.content = T.header_img(g.appid, g.name, 360, 168, 18)
            name.value = g.name
            self.app.page.update()
            await asyncio.sleep(delay)
        self.game = final
        self.show_pick()
        self.app.page.update()

    # ------------------------------------------------------------------ step 2: timer
    async def start(self, e=None):
        g = self.game
        self.started = int(time.time())
        self.sid = self.app.db.x("INSERT INTO sessions(appid,started_at,planned_min,mood_before) VALUES(?,?,?,?)",
                                 (g.appid, self.started, self.minutes, self.mood_before))
        if (self.app.db.user_game(g.appid).get("status") or "Backlog") == "Backlog":
            self.app.db.update_user_game(g.appid, status="Playing")
        await self._schedule_notification()
        self.show_timer()
        self.app.page.update()
        await self.app.launch_game(g.appid)
        self.running = True
        self.app.page.run_task(self.tick)

    async def _schedule_notification(self):
        n = self.app.notifications
        if not n:
            return
        try:
            if await n.request_permissions():
                await n.schedule(NOTIFY_ID, when=timedelta(minutes=self.minutes), title=f"{self.minutes} minutes are up",
                                 body="Nice. You can stop here or keep going, both are great.")
        except Exception:
            pass

    async def _cancel_notification(self):
        try:
            if self.app.notifications:
                await self.app.notifications.cancel(NOTIFY_ID)
        except Exception:
            pass

    def show_timer(self):
        g = self.game

        async def reopen(e):
            await self.app.launch_game(g.appid)
        self.content.controls = [
            T.h2(g.name, 20),
            ft.Container(ft.Stack([self.ring, ft.Container(self.timer_text, alignment=ft.Alignment.CENTER,
                                                           width=220, height=220)], width=220, height=220),
                         alignment=ft.Alignment.CENTER, padding=10),
            T.muted(f"Enjoy it. I'll let you know when {self.minutes} minutes are up.", 15),
            T.soft_button("Open the game again", reopen, ft.Icons.OPEN_IN_NEW),
            ft.TextButton("I'm done", on_click=self.finish),
        ]
        self._update_clock()

    def _update_clock(self) -> bool:
        total = self.minutes * 60
        left = max(0, total - (int(time.time()) - self.started))
        self.timer_text.value = f"{left // 60:02d}:{left % 60:02d}"
        self.ring.value = 1 - left / total
        return left == 0

    async def tick(self):
        while self.running:
            done = self._update_clock()
            try:
                self.app.page.update()
            except Exception:
                return
            if done:
                self.running = False
                self.show_after(timer_done=True)
                self.app.page.update()
                return
            await asyncio.sleep(1)

    # ------------------------------------------------------------------ step 3: after
    async def finish(self, e=None):
        self.running = False
        await self._cancel_notification()
        self.show_after(timer_done=False)
        self.app.page.update()

    def show_after(self, timer_done: bool):
        g = self.game
        title = "Nice, you can stop or keep going." if timer_done else "Nice. That counts."

        def answer(v):
            self.app.db.x("UPDATE sessions SET mood_after=?, ended_at=? WHERE id=?", (v, int(time.time()), self.sid))
            self.close()

        def skip(e):
            self.app.db.x("UPDATE sessions SET ended_at=? WHERE id=?", (int(time.time()), self.sid))
            self.close()

        async def keep(e):
            self.app.db.x("UPDATE sessions SET ended_at=? WHERE id=?", (int(time.time()), self.sid))
            await self.app.launch_game(g.appid)
            self.app.pop()

        faces = ft.Row([ft.Container(ft.Text(f, size=32), padding=8, border_radius=14, ink=True,
                                     on_click=lambda e, v=i + 1: answer(v))
                        for i, f in enumerate(logic.MOOD_FACES)], alignment=ft.MainAxisAlignment.SPACE_BETWEEN)
        self.content.controls = [
            ft.Text("✨", size=48, text_align=ft.TextAlign.CENTER),
            T.h1(title, 24),
            T.muted(logic.celebration(), 16),
            T.card(ft.Column([T.muted("How do you feel now? (optional)", 14), faces], spacing=8), padding=12),
            ft.Row([T.soft_button("Keep playing", keep, expand=True),
                    T.soft_button("Done for now", skip, expand=True)], spacing=10),
        ]

    def close(self):
        self.app.pop()


def build_session_view(app, mood=None, appid=None) -> ft.View:
    s = Session(app, mood, appid)
    v = app.detail_view("Just 15 minutes", [ft.ListView([s.content], padding=20, expand=True)], route="/session")
    v.data = s
    if not appid:
        app.page.run_task(s.spin)

    def on_back(e):
        s.running = False
        app.pop()
    v.appbar.leading.on_click = on_back
    return v
