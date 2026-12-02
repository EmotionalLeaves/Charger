"""Reward visuals: level header, XP bar, quests, badges, spin wheel, confetti, level-up."""
from __future__ import annotations

import asyncio
import math
import random

import flet as ft
import flet.canvas as cv

from .. import gamify, genres
from . import theme as T

GOLD = "#fbbf24"
GREEN = "#34d399"


def xp_bar(frac: float, height: int = 12, width: float | None = None) -> ft.Control:
    frac = max(0.0, min(1.0, frac))
    fill = ft.Container(
        height=height, border_radius=height // 2, expand=max(1, int(frac * 1000)) if frac > 0 else None,
        gradient=ft.LinearGradient(colors=[T.ACCENT, T.ACCENT_2]), shadow=T.glow(T.ACCENT_2, 0.5),
        width=0 if frac <= 0 else None,
    )
    rest = ft.Container(height=height, expand=max(1, int((1 - frac) * 1000)) if frac < 1 else None)
    return ft.Container(ft.Row([fill, rest] if frac < 1 else [fill], spacing=0), height=height, width=width,
                        border_radius=height // 2, bgcolor=ft.Colors.with_opacity(0.18, T.SOFT),
                        clip_behavior=ft.ClipBehavior.ANTI_ALIAS)


def avatar(url: str, size: int = 56) -> ft.Control:
    inner = (ft.Image(src=url, width=size, height=size, fit=ft.BoxFit.COVER, border_radius=size,
                      error_content=ft.Icon(ft.Icons.PERSON, color=T.TEXT))
             if url else ft.Icon(ft.Icons.PERSON, color=T.TEXT, size=size * 0.55))
    return ft.Container(inner, width=size, height=size, border_radius=size, alignment=ft.Alignment.CENTER,
                        bgcolor=T.ACCENT_DEEP, border=ft.Border.all(2.5, T.ACCENT), shadow=T.glow(T.ACCENT, 0.6))


def level_header(name: str, avatar_url: str, lvl: gamify.Level, on_click=None) -> ft.Control:
    badge = ft.Container(ft.Text(f"LV {lvl.level}", size=12, weight=ft.FontWeight.W_900, font_family=T.F_BLACK, color="#1a1033"),
                         bgcolor=GOLD, border_radius=8, padding=ft.Padding.symmetric(horizontal=7, vertical=2),
                         shadow=T.glow(GOLD, 0.5))
    ring = ft.Stack([
        ft.ProgressRing(value=max(0.02, lvl.frac), width=70, height=70, stroke_width=5, color=GOLD,
                        bgcolor=ft.Colors.with_opacity(0.15, T.TEXT)),
        ft.Container(avatar(avatar_url, 56), left=7, top=7),
    ], width=70, height=70)
    return ft.Container(
        ft.Row([
            ring,
            ft.Column([
                ft.Row([ft.Text(name or "Player", size=20, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD, color=T.TEXT,
                                max_lines=1, overflow=ft.TextOverflow.ELLIPSIS, expand=True), badge], spacing=8),
                ft.Text(lvl.title, size=13, color=T.ACCENT_2, weight=ft.FontWeight.W_600, font_family=T.F_BOLD),
                xp_bar(lvl.frac),
                ft.Text(f"{lvl.into} / {lvl.needed} XP to level {lvl.level + 1}", size=11, color=T.MUTED),
            ], spacing=4, expand=True),
        ], spacing=14, vertical_alignment=ft.CrossAxisAlignment.CENTER),
        padding=16, border_radius=22, on_click=on_click, ink=on_click is not None,
        gradient=ft.LinearGradient(begin=ft.Alignment.TOP_LEFT, end=ft.Alignment.BOTTOM_RIGHT,
                                   colors=[T.CARD_HI, T.SURFACE]),
        border=ft.Border.all(1, ft.Colors.with_opacity(0.5, T.LINE)), shadow=T.glow(T.ACCENT, 0.25),
    )


def xp_pill(xp: int, done: bool = False) -> ft.Control:
    return ft.Container(ft.Text(f"+{xp} XP", size=12, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD,
                                color="#1a1033" if not done else T.MUTED),
                        bgcolor=GOLD if not done else ft.Colors.with_opacity(0.2, T.SOFT),
                        border_radius=10, padding=ft.Padding.symmetric(horizontal=8, vertical=3))


def quest_row(st, on_claim=None, on_swap=None) -> ft.Control:
    q = st.quest
    ready = st.done and not st.claimed
    if ready and on_claim:
        claim_btn = ft.Container(ft.Text(f"Claim +{q.xp}", size=13, weight=ft.FontWeight.W_900, font_family=T.F_BLACK, color="#1a1033"),
                                 bgcolor=GOLD, border_radius=14, padding=ft.Padding.symmetric(horizontal=12, vertical=8),
                                 shadow=T.glow(GOLD, 0.8), on_click=lambda e: on_claim(st), ink=True,
                                 animate_scale=ft.Animation(300, ft.AnimationCurve.ELASTIC_OUT))
    else:
        claim_btn = xp_pill(q.xp, st.claimed)
    st_done_visual = st.claimed
    check = ft.Container(
        ft.Icon(ft.Icons.CHECK_ROUNDED, color="#06281c", size=18) if st.done else ft.Text(q.emoji, size=18),
        width=36, height=36, border_radius=18, alignment=ft.Alignment.CENTER,
        bgcolor=GREEN if st.done else ft.Colors.with_opacity(0.12, T.TEXT),
        shadow=T.glow(GREEN, 0.5) if st.done else None)
    title = ft.Text(q.title, size=15, color=T.MUTED if st_done_visual else T.TEXT, weight=ft.FontWeight.W_600, font_family=T.F_BOLD,
                    style=ft.TextStyle(decoration=ft.TextDecoration.LINE_THROUGH) if st_done_visual else None)
    sub: list[ft.Control] = [title]
    if st.goal > 1 and not st.done:
        sub.append(ft.Row([ft.Container(xp_bar(st.have / st.goal, 6), expand=True),
                           ft.Text(f"{st.have}/{st.goal}", size=11, color=T.MUTED)], spacing=8))
    else:
        sub.append(ft.Text("Collected!" if st.claimed else ("Done! Tap to claim" if ready else q.hint),
                           size=12, color=GOLD if ready else T.MUTED))
    swap = []
    if on_swap and not st.done and not st.weekly and st.quest.id != "any_session":
        swap = [ft.IconButton(ft.Icons.SWAP_HORIZ_ROUNDED, icon_color=T.SOFT, icon_size=18, tooltip="Swap this quest",
                              on_click=lambda e: on_swap(st), width=32, height=32, padding=0)]
    return ft.Row([check, ft.Column(sub, spacing=2, expand=True)] + swap + [claim_btn], spacing=8,
                  vertical_alignment=ft.CrossAxisAlignment.CENTER)


def quests_card(states, on_claim=None, on_swap=None) -> ft.Control:
    daily = [s for s in states if not s.weekly]
    weekly = [s for s in states if s.weekly]
    done = sum(1 for s in daily if s.claimed)
    rows: list[ft.Control] = [ft.Row([T.h2("Today's quests"), ft.Text(f"{done}/{len(daily)}", color=T.MUTED)],
                                     alignment=ft.MainAxisAlignment.SPACE_BETWEEN)]
    rows += [quest_row(s, on_claim, on_swap) for s in daily]
    if weekly:
        rows += [ft.Divider(height=8, color=ft.Colors.with_opacity(0.2, T.LINE)),
                 T.muted("This week", 12), quest_row(weekly[0], on_claim)]
    rows.append(T.muted("Optional, always. New ones every day." +
                        (" You can swap one ↔ per day." if on_swap else ""), 11))
    return T.card(ft.Column(rows, spacing=12), padding=16)


TIER_COLORS = {"Bronze": "#d97706", "Silver": "#cbd5e1", "Gold": "#fbbf24"}


def badge_tile(b: gamify.BadgeDef, earned: bool, have: int = 0, goal: int = 1, size: int = 82,
               on_click=None) -> ft.Control:
    medal = ft.Container(
        ft.Text(b.emoji, size=28, opacity=1 if earned else 0.35), width=54, height=54, border_radius=27,
        alignment=ft.Alignment.CENTER,
        gradient=ft.RadialGradient(colors=[b.color, ft.Colors.with_opacity(0.3, b.color)]) if earned else None,
        bgcolor=None if earned else ft.Colors.with_opacity(0.1, T.TEXT),
        border=ft.Border.all(3, TIER_COLORS[b.tier] if earned else ft.Colors.with_opacity(0.25, T.SOFT)),
        shadow=T.glow(b.color, 0.6) if earned else None)
    lines: list[ft.Control] = [medal, ft.Text(b.name, size=10, weight=ft.FontWeight.W_600, font_family=T.F_BOLD, color=T.TEXT if earned else T.MUTED,
                                              text_align=ft.TextAlign.CENTER, max_lines=2)]
    if not earned:
        lines.append(ft.Text(f"{have}/{goal}", size=10, color=T.SOFT))
    return ft.Container(ft.Column(lines, spacing=4, horizontal_alignment=ft.CrossAxisAlignment.CENTER),
                        width=size, tooltip=b.desc, padding=4, on_click=on_click, ink=on_click is not None,
                        border_radius=12)


def badge_detail(b: gamify.BadgeDef, earned_at: int | None, have: int, goal: int, on_close) -> ft.AlertDialog:
    import datetime as _dt
    earned = earned_at is not None
    lines = [ft.Container(badge_tile(b, earned, have, goal, size=150), alignment=ft.Alignment.CENTER),
             ft.Container(ft.Text(b.tier.upper(), size=11, weight=ft.FontWeight.W_900, font_family=T.F_BLACK, color="#1a1033"),
                          bgcolor=TIER_COLORS[b.tier], border_radius=8,
                          padding=ft.Padding.symmetric(horizontal=8, vertical=2)),
             ft.Text(b.desc, size=15, color=T.TEXT, text_align=ft.TextAlign.CENTER)]
    if earned:
        lines.append(T.muted(f"Earned {_dt.date.fromtimestamp(earned_at):%-d %b %Y}" if earned_at else "Earned", 13))
    else:
        lines += [ft.Container(xp_bar(have / goal if goal else 0, 10), width=220), T.muted(f"{have} / {goal}", 13)]
    if b.xp:
        lines.append(xp_pill(b.xp, earned))
    return ft.AlertDialog(bgcolor=T.CARD, content=ft.Column(lines, tight=True, spacing=10,
                                                             horizontal_alignment=ft.CrossAxisAlignment.CENTER),
                          actions=[ft.TextButton("Close", on_click=on_close)],
                          actions_alignment=ft.MainAxisAlignment.CENTER)


# ------------------------------------------------------------------ spin wheel
WHEEL_COLORS = ["#8b5cf6", "#22d3ee", "#f472b6", "#fbbf24", "#34d399", "#60a5fa", "#fb923c", "#e879f9"]


def wheel(names: list[str], size: float = 300) -> ft.Control:
    """A wheel with one slice per name; slice 0 starts at the top (pointer position)."""
    n = max(1, len(names))
    r = size / 2
    sweep = 2 * math.pi / n
    shapes = []
    for i, name in enumerate(names):
        start = -math.pi / 2 - sweep / 2 + i * sweep
        shapes.append(cv.Arc(0, 0, size, size, start, sweep, use_center=True,
                             paint=ft.Paint(color=WHEEL_COLORS[i % len(WHEEL_COLORS)], style=ft.PaintingStyle.FILL)))
        shapes.append(cv.Arc(0, 0, size, size, start, sweep, use_center=True,
                             paint=ft.Paint(color="#0d0a22", style=ft.PaintingStyle.STROKE, stroke_width=3)))
        mid = start + sweep / 2
        tx, ty = r + math.cos(mid) * r * 0.58, r + math.sin(mid) * r * 0.58
        label = name if len(name) <= 14 else name[:13] + "…"
        shapes.append(cv.Text(tx, ty, label, alignment=ft.Alignment.CENTER, rotate=mid,
                              style=ft.TextStyle(size=11, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD, color="#ffffff")))
    shapes.append(cv.Circle(r, r, 26, paint=ft.Paint(color="#0d0a22")))
    shapes.append(cv.Circle(r, r, 22, paint=ft.Paint(color=GOLD)))
    return cv.Canvas(shapes=shapes, width=size, height=size)


def wheel_angle_for(index: int, n: int, turns: int = 5) -> float:
    """Rotation (radians, clockwise) that brings slice `index` under the top pointer."""
    sweep = 2 * math.pi / n
    return turns * 2 * math.pi - index * sweep


def pointer() -> ft.Control:
    return ft.Container(ft.Icon(ft.Icons.ARROW_DROP_DOWN_ROUNDED, color=GOLD, size=56), alignment=ft.Alignment.CENTER,
                        height=40)


# ------------------------------------------------------------------ confetti
CONFETTI_COLORS = ["#fbbf24", "#f472b6", "#22d3ee", "#a78bfa", "#34d399", "#fb923c", "#ffffff"]


class Confetti:
    """Drop-in overlay: put `.root` on top of a Stack, then `await burst()`."""

    def __init__(self, width: float = 400, height: float = 700, count: int = 36):
        self.w, self.h = width, height
        rng = random.Random()
        self.pieces = []
        for _ in range(count):
            size = rng.uniform(6, 11)
            c = ft.Container(width=size, height=size * rng.choice([1, 0.5, 1.6]), border_radius=2,
                             bgcolor=rng.choice(CONFETTI_COLORS), left=rng.uniform(0, width), top=-30, opacity=0,
                             rotate=rng.uniform(0, 3),
                             animate_position=ft.Animation(rng.randint(1100, 1900), ft.AnimationCurve.EASE_OUT_QUAD),
                             animate_opacity=ft.Animation(1600, ft.AnimationCurve.EASE_IN),
                             animate_rotation=ft.Animation(1800, ft.AnimationCurve.EASE_OUT))
            self.pieces.append(c)
        self.root = ft.Stack(self.pieces, left=0, top=0, right=0, bottom=0, visible=False)

    async def burst(self, page):
        rng = random.Random()
        self.root.visible = True
        for c in self.pieces:
            c.top, c.opacity = rng.uniform(-40, 40), 1
            c.left = rng.uniform(self.w * 0.2, self.w * 0.8)
        page.update()
        await asyncio.sleep(0.05)
        for c in self.pieces:
            c.top = rng.uniform(self.h * 0.45, self.h)
            c.left = max(0, min(self.w - 10, c.left + rng.uniform(-160, 160)))
            c.rotate = (c.rotate or 0) + rng.uniform(4, 12)
        page.update()
        await asyncio.sleep(1.2)
        for c in self.pieces:
            c.opacity = 0
        page.update()
        await asyncio.sleep(0.8)
        self.root.visible = False
        page.update()


def level_up_dialog(lvl: gamify.Level, on_close, unlocked: list[str] | None = None) -> ft.AlertDialog:
    star = ft.Container(ft.Text(str(lvl.level), size=44, weight=ft.FontWeight.W_900, font_family=T.F_BLACK, color="#1a1033"),
                        width=110, height=110, border_radius=55, alignment=ft.Alignment.CENTER,
                        gradient=ft.RadialGradient(colors=["#fde68a", GOLD, "#d97706"]), shadow=T.glow(GOLD, 0.9))
    return ft.AlertDialog(
        bgcolor=T.CARD,
        content=ft.Column([
            ft.Text("LEVEL UP!", size=28, weight=ft.FontWeight.W_900, font_family=T.F_BLACK, color=GOLD, text_align=ft.TextAlign.CENTER),
            ft.Container(star, alignment=ft.Alignment.CENTER, padding=10),
            ft.Text(lvl.title, size=20, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD, color=T.TEXT, text_align=ft.TextAlign.CENTER),
            ft.Text("You earned this just by playing. Enjoy it.", size=14, color=T.MUTED,
                    text_align=ft.TextAlign.CENTER),
            *([ft.Container(ft.Text(f"🎨 New theme unlocked: {', '.join(unlocked)} (Settings → Theme)", size=13,
                                    color=T.TEXT, text_align=ft.TextAlign.CENTER),
                            bgcolor=T.CARD_HI, border_radius=12, padding=10)] if unlocked else []),
        ], tight=True, spacing=8, horizontal_alignment=ft.CrossAxisAlignment.CENTER),
        actions=[ft.TextButton("Yay!", on_click=on_close)], actions_alignment=ft.MainAxisAlignment.CENTER,
    )


def badge_dialog(b: gamify.BadgeDef, on_close) -> ft.AlertDialog:
    return ft.AlertDialog(
        bgcolor=T.CARD,
        content=ft.Column([
            ft.Text("NEW BADGE", size=14, weight=ft.FontWeight.W_900, font_family=T.F_BLACK, color=b.color, text_align=ft.TextAlign.CENTER),
            ft.Container(badge_tile(b, True, size=140), alignment=ft.Alignment.CENTER),
            ft.Text(b.desc, size=14, color=T.MUTED, text_align=ft.TextAlign.CENTER),
            ft.Container(xp_pill(b.xp), alignment=ft.Alignment.CENTER, visible=b.xp > 0),
        ], tight=True, spacing=8, horizontal_alignment=ft.CrossAxisAlignment.CENTER),
        actions=[ft.TextButton("Nice!", on_click=on_close)], actions_alignment=ft.MainAxisAlignment.CENTER,
    )


def hero_card(appid: int, name: str, group: str, sub: str, on_play, on_spin, on_open, minutes: int) -> ft.Control:
    """Big cover-art card for today's pick."""
    color = genres.COLORS.get(group, T.ACCENT)
    art = ft.Stack([
        T.breathe(ft.Container(T.header_img(appid, name, 1000, 200, 0), left=0, top=0, right=0, bottom=0)),
        ft.Container(left=0, right=0, top=0, bottom=0,
                     gradient=ft.LinearGradient(begin=ft.Alignment.TOP_CENTER, end=ft.Alignment.BOTTOM_CENTER,
                                                colors=["#00000000", "#cc0d0a22"])),
        ft.Container(ft.Row([T.dot(color, 8), ft.Text(group, size=12, color=T.TEXT)], spacing=6, tight=True),
                     left=12, top=12, bgcolor=ft.Colors.with_opacity(0.55, "#000000"), border_radius=12,
                     padding=ft.Padding.symmetric(horizontal=10, vertical=4)),
        ft.Container(ft.Column([ft.Text(name, size=22, weight=ft.FontWeight.W_900, font_family=T.F_BLACK, color=T.TEXT, max_lines=2),
                                ft.Text(sub, size=12, color=T.MUTED)], spacing=0), left=14, right=14, bottom=10),
    ], height=200)
    return ft.Container(
        ft.Column([
            ft.Container(art, on_click=on_open, clip_behavior=ft.ClipBehavior.ANTI_ALIAS),
            ft.Container(ft.Row([T.primary_button(f"Play {minutes} min", on_play, ft.Icons.PLAY_ARROW_ROUNDED, expand=True),
                                 ft.Container(ft.Text("🎡", size=24), width=54, height=54, border_radius=27,
                                              alignment=ft.Alignment.CENTER, bgcolor=T.CARD_HI, on_click=on_spin,
                                              ink=True, tooltip="Spin the wheel")], spacing=10),
                         padding=ft.Padding.only(left=12, right=12, top=12, bottom=12)),
        ], spacing=0),
        border_radius=22, bgcolor=T.CARD, clip_behavior=ft.ClipBehavior.ANTI_ALIAS,
        border=ft.Border.all(1.5, ft.Colors.with_opacity(0.7, color)), shadow=T.glow(color, 0.35),
    )


def star_row(n: int) -> ft.Control:
    return ft.Container(ft.Text("★" * n + "☆" * (3 - n), size=11, color=GOLD), bgcolor="#cc0d0a22",
                        border_radius=8, padding=ft.Padding.symmetric(horizontal=5, vertical=1), left=6, bottom=6)


def cover_card(g, w: float, h: float, on_click) -> ft.Control:
    """Portrait cover with collection stars and the name underneath."""
    from .. import logic
    n = logic.stars(g)
    art = ft.Stack([T.cover(g.appid, g.name, w, h)] + ([star_row(n)] if n else []), width=w, height=h)
    return ft.Container(ft.Column([art, ft.Text(g.name, size=12, color=T.MUTED, width=w, max_lines=1,
                                                overflow=ft.TextOverflow.ELLIPSIS)], spacing=4),
                        on_click=on_click)


class Toggle:
    """Pill-shaped segmented toggle in the app's own style (Material's looked out of place)."""

    def __init__(self, options: list[tuple[str, str]], value: str, on_change):
        self.options, self.value, self.on_change = options, value, on_change
        self.row = ft.Row(spacing=0, tight=True)
        self.root = ft.Container(self.row, padding=4, border_radius=22,
                                 bgcolor=ft.Colors.with_opacity(0.7, T.CARD),
                                 border=ft.Border.all(1, ft.Colors.with_opacity(0.5, T.LINE)))
        self._build()

    def _build(self):
        self.row.controls = [
            ft.Container(ft.Text(label, size=13, color=T.TEXT if key == self.value else T.MUTED,
                                 weight=ft.FontWeight.BOLD if key == self.value else None,
                                 font_family=T.F_BOLD if key == self.value else None),
                         padding=ft.Padding.symmetric(horizontal=14, vertical=8), border_radius=18,
                         gradient=ft.LinearGradient(colors=[T.ACCENT, T.ACCENT_DEEP]) if key == self.value else None,
                         shadow=T.glow(T.ACCENT, 0.4) if key == self.value else None,
                         on_click=lambda e, k=key: self._pick(k), ink=True,
                         animate=ft.Animation(200, ft.AnimationCurve.EASE_OUT))
            for key, label in self.options]

    def _pick(self, key):
        if key == self.value:
            return
        self.value = key
        self._build()
        try:
            self.root.update()
        except Exception:
            pass
        self.on_change(key)
