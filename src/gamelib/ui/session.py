"""The play flow: spin the wheel (or take today's pick), optional mood tap, launch, timer, rewards."""
from __future__ import annotations

import asyncio
import math
import random
import time
from datetime import timedelta

import flet as ft

from .. import gamify, logic, progress
from ..logic import MOODS, fmt_hours
from . import fx
from . import theme as T

NOTIFY_ID = 1501
# 5 minutes is the "tiny step" option for days when 15 feels like a lot.
DURATIONS = (5, 15, 30)
WHEEL_SLICES = 8
SPIN_SECONDS = 3.2
WHEEL_SIZE = 300


class Session:
    def __init__(self, app, mood=None, appid=None, resume: dict | None = None):
        self.app = app
        self.mood = mood
        self.minutes = int(app.db.get("session_minutes", 15) or 15)
        self.mood_before: int | None = None
        self.sid: int | None = None
        self.started = 0
        self.running = False
        self.angle = 0.0
        self._spinning = False
        self.slices: list = []
        self.game = app.game(appid) if appid else None
        self.content = ft.Column(spacing=16, horizontal_alignment=ft.CrossAxisAlignment.STRETCH)
        self.confetti = fx.Confetti(width=420, height=760)
        self.timer_text = ft.Text("", size=56, weight=ft.FontWeight.W_900, font_family=T.F_BLACK, color=T.TEXT, text_align=ft.TextAlign.CENTER)
        self.ring = ft.ProgressRing(value=0, width=230, height=230, stroke_width=12, color=T.ACCENT_2,
                                    bgcolor=ft.Colors.with_opacity(0.15, T.SOFT))
        if resume:
            # Back to a timer that's still running (the app was closed or you went back to Today).
            self.game = app.game(resume["appid"])
            self.sid, self.started, self.minutes = resume["id"], resume["started_at"], resume["planned_min"]
            self.running = True
            self.show_timer()
            app.page.run_task(self.tick)
        elif self.game:
            self.show_pick()
        else:
            self.show_wheel_idle()

    # ------------------------------------------------------------------ wheel
    def _candidates(self) -> list:
        pool = logic.mood_filter(self.app.games, self.mood) or logic.mood_filter(self.app.games, None)
        pool = [g for g in pool if g.appid not in self.app.last_pick] or pool
        return random.Random().sample(pool, min(WHEEL_SLICES, len(pool)))

    def show_wheel_idle(self):
        self.slices = self._candidates()
        if not self.slices:
            self.content.controls = [T.h2("Nothing to spin yet"), T.muted("Once your library syncs, the wheel fills up.")]
            return
        self.wheel_box = ft.Container(fx.wheel([g.name for g in self.slices], WHEEL_SIZE), width=WHEEL_SIZE,
                                      height=WHEEL_SIZE, rotate=ft.Rotate(self.angle, alignment=ft.Alignment.CENTER),
                                      animate_rotation=ft.Animation(int(SPIN_SECONDS * 1000),
                                                                    ft.AnimationCurve.EASE_OUT_CUBIC))
        self.spin_btn = T.primary_button("Spin!", self.spin, ft.Icons.CASINO)
        self.content.controls = [
            ft.Text(MOODS.get(self.mood, "Anything goes"), size=14, color=T.MUTED, text_align=ft.TextAlign.CENTER),
            ft.Column([fx.pointer(), ft.Container(self.wheel_box, alignment=ft.Alignment.CENTER)], spacing=0,
                      horizontal_alignment=ft.CrossAxisAlignment.CENTER),
            self.spin_btn,
        ]

    async def spin(self, e=None):
        if self._spinning or not self.slices:
            return
        self._spinning = True
        idx = random.randrange(len(self.slices))
        full = 2 * math.pi
        self.angle = math.floor(self.angle / full) * full + fx.wheel_angle_for(idx, len(self.slices))
        self.wheel_box.rotate = ft.Rotate(self.angle, alignment=ft.Alignment.CENTER)
        self.spin_btn.opacity = 0.4
        self.app._haptic("light")
        self.app.page.update()
        # Ticks that slow down with the wheel (ease-out), then a chime when it lands.
        elapsed = 0.0
        for k in range(14):
            gap = 0.06 + 0.035 * k
            if elapsed + gap > SPIN_SECONDS:
                break
            await asyncio.sleep(gap)
            elapsed += gap
            self.app.play("tick")
        await asyncio.sleep(max(0.0, SPIN_SECONDS + 0.15 - elapsed))
        self.app.play("chime")
        self.game = self.slices[idx]
        self.app.last_pick = {self.game.appid}
        self.app._haptic("heavy")
        self.app.record("spin", appid=self.game.appid)
        self.show_pick(landed=True)
        self.app.page.update()
        self._spinning = False
        await self.confetti.burst(self.app.page)

    # ------------------------------------------------------------------ the pick
    def show_pick(self, landed: bool = False):
        g = self.game
        sub = f"{fmt_hours(g.playtime)} played" if g.playtime else "Never played · +40 XP discovery bonus"

        def face(i, f):
            sel = self.mood_before == i + 1
            return ft.Container(ft.Text(f, size=28), padding=6, border_radius=14, ink=True,
                                bgcolor=ft.Colors.with_opacity(0.35, T.ACCENT) if sel else None,
                                on_click=lambda e, v=i + 1: self._set_mood_before(v))

        reward = gamify.XP["session_start"] + gamify.XP["session_done"]
        self.content.controls = [
            ft.Text("🎉 The wheel picked" if landed else "Ready when you are", size=14,
                    color=fx.GOLD if landed else T.MUTED, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD, text_align=ft.TextAlign.CENTER),
            ft.Container(T.header_img(g.appid, g.name, 380, 178, 18), alignment=ft.Alignment.CENTER,
                         shadow=T.glow(T.ACCENT, 0.4), border_radius=18,
                         on_click=lambda e: self.app.open_game(g.appid)),
            ft.Column([T.h1(g.name, 24), T.muted(f"{g.group} · {sub}", 14)], spacing=2),
            ft.Row([T.chip(f"{m} min", selected=self.minutes == m, on_click=lambda e, m=m: self._set_minutes(m))
                    for m in DURATIONS] + [ft.Container(expand=True), fx.xp_pill(reward)],
                   spacing=8, vertical_alignment=ft.CrossAxisAlignment.CENTER),
            T.card(ft.Column([T.muted("Mood right now? Optional, +5 XP", 13),
                              ft.Row([face(i, f) for i, f in enumerate(logic.MOOD_FACES)],
                                     alignment=ft.MainAxisAlignment.SPACE_BETWEEN)], spacing=6), padding=12),
            T.primary_button(f"Play for {self.minutes} minutes", self.start, ft.Icons.PLAY_ARROW_ROUNDED),
            ft.Row([T.soft_button("Spin again", self.respin, ft.Icons.CASINO, expand=True),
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

    async def respin(self, e=None):
        self.show_wheel_idle()
        self.app.page.update()
        await asyncio.sleep(0.3)
        await self.spin()

    # ------------------------------------------------------------------ timer
    async def start(self, e=None):
        g = self.game
        self.started = int(time.time())
        self.sid = self.app.db.x("INSERT INTO sessions(appid,started_at,planned_min,mood_before) VALUES(?,?,?,?)",
                                 (g.appid, self.started, self.minutes, self.mood_before))
        if (self.app.db.user_game(g.appid).get("status") or "Backlog") == "Backlog":
            self.app.db.update_user_game(g.appid, status="Playing")
        if self.mood_before:
            progress.log(self.app.db, "mood", g.appid)
            gamify.award(self.app.db, "mood", f"mood:{self.sid}:before", appid=g.appid, label="Mood check-in")
        self.app.record("session_start", appid=g.appid, ref=f"session:{self.sid}:start",
                        meta={"minutes": self.minutes}, label=f"Started {g.name}")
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
                await n.schedule(NOTIFY_ID, when=timedelta(minutes=self.minutes),
                                 title=f"{self.minutes} minutes are up ✨",
                                 body="Nice! Open Game Library to collect your XP. Stopping or keeping going are both great.")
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
        art = ft.Stack([
            T.breathe(ft.Container(T.header_img(g.appid, g.name, 900, 320, 0), left=0, top=0, right=0, bottom=0)),
            ft.Container(left=0, top=0, right=0, bottom=0, blur=18,
                         bgcolor=ft.Colors.with_opacity(0.45, T.BG)),
            ft.Container(ft.Stack([self.ring, ft.Container(self.timer_text, alignment=ft.Alignment.CENTER,
                                                           width=230, height=230)], width=230, height=230),
                         alignment=ft.Alignment.CENTER, left=0, top=0, right=0, bottom=0),
        ], height=320)
        self.content.controls = [
            T.h2(g.name, 20),
            ft.Container(art, border_radius=24, clip_behavior=ft.ClipBehavior.ANTI_ALIAS,
                         border=ft.Border.all(1, ft.Colors.with_opacity(0.5, T.LINE))),
            ft.Text("Enjoy it. When the timer ends, come back to collect your XP.", size=15, color=T.MUTED,
                    text_align=ft.TextAlign.CENTER),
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
                self.timer_text.update()
                self.ring.update()
            except Exception:
                return
            if done:
                self.running = False
                self.show_after(timer_done=True)
                self.app.page.update()
                await self.confetti.burst(self.app.page)
                return
            await asyncio.sleep(1)

    # ------------------------------------------------------------------ rewards
    async def finish(self, e=None):
        self.running = False
        await self._cancel_notification()
        self.show_after(timer_done=False)
        self.app.page.update()
        await self.confetti.burst(self.app.page)

    def _complete(self, mood: int | None):
        g = self.game
        note = (self.note_field.value or "").strip()[:200] if getattr(self, "note_field", None) else ""
        self.app.db.x("UPDATE sessions SET mood_after=?, ended_at=?, note=? WHERE id=?",
                      (mood, int(time.time()), note or None, self.sid))
        if mood:
            progress.log(self.app.db, "mood", g.appid)
            gamify.award(self.app.db, "mood", f"mood:{self.sid}:after", appid=g.appid, label="Mood check-in")
        lucky = 0
        if random.random() < gamify.LUCKY_CHANCE:
            lucky = gamify.award(self.app.db, "lucky", f"lucky:{self.sid}", appid=g.appid, label="🍀 Lucky bonus")
        self.app.record("session_done", appid=g.appid, ref=f"session:{self.sid}:done", label=f"Played {g.name}",
                        bonus=("🍀 Lucky bonus!", lucky) if lucky else None)

    def show_after(self, timer_done: bool):
        g = self.game
        title = "Time's up! Stop or keep going, both are great." if timer_done else "Session complete!"

        def answer(v):
            self._complete(v)
            self.app.pop()

        def collect(e):
            self._complete(None)
            self.app.pop()

        async def keep(e):
            self._complete(None)
            await self.app.launch_game(g.appid)
            self.app.pop()

        self.note_field = ft.TextField(hint_text="Where did you leave off? (optional, shows up next time)",
                                       filled=True, fill_color=T.CARD, border_radius=14, text_size=14, dense=True)
        faces = ft.Row([ft.Container(ft.Text(f, size=32), padding=8, border_radius=14, ink=True,
                                     on_click=lambda e, v=i + 1: answer(v))
                        for i, f in enumerate(logic.MOOD_FACES)], alignment=ft.MainAxisAlignment.SPACE_BETWEEN)
        self.content.controls = [
            ft.Text("🏆", size=56, text_align=ft.TextAlign.CENTER),
            ft.Text(title, size=22, weight=ft.FontWeight.W_900, font_family=T.F_BLACK, color=T.TEXT, text_align=ft.TextAlign.CENTER),
            ft.Container(fx.xp_pill(gamify.XP["session_done"]), alignment=ft.Alignment.CENTER),
            T.muted(logic.celebration(), 15),
            T.card(ft.Column([T.muted("How do you feel now? Tap to collect (+5 XP)", 13), faces], spacing=8),
                   padding=12),
            self.note_field,
            ft.Row([T.soft_button("Keep playing", keep, expand=True),
                    T.soft_button("Collect XP", collect, expand=True)], spacing=10),
        ]


def running_session(app) -> dict | None:
    """A session whose timer is still counting down, if any."""
    now = int(time.time())
    r = app.db.one("SELECT * FROM sessions WHERE ended_at IS NULL AND started_at + planned_min*60 > ? "
                   "ORDER BY started_at DESC LIMIT 1", (now,))
    return dict(r) if r and app.game(r["appid"]) else None


def build_session_view(app, mood=None, appid=None, resume: dict | None = None) -> ft.View:
    s = Session(app, mood, appid, resume)
    body = ft.Stack([ft.Container(ft.ListView([s.content], padding=20), left=0, top=0, right=0, bottom=0),
                     s.confetti.root], expand=True)
    v = app.detail_view("Let's play", [body], route="/session")
    v.data = s

    def on_back(e):
        s.running = False
        app.pop()
    v.appbar.leading.on_click = on_back
    return v
