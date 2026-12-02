"""Colours and small reusable widgets. Dark navy/purple, rounded, soft glow."""
from __future__ import annotations

import flet as ft

from .. import steam

BG = "#0d0a22"
SURFACE = "#15112f"
CARD = "#1e1844"
CARD_HI = "#2a2160"
LINE = "#3a2f7a"
ACCENT = "#8b5cf6"
ACCENT_2 = "#22d3ee"
WARM = "#fbbf24"
TEXT = "#ffffff"
MUTED = "#b4add6"
SOFT = "#7d76a6"


ACCENT_DEEP = "#6d28d9"

# Plus Jakarta Sans (SIL OFL), as three static weights: Flet maps one file per family.
F_BODY, F_BOLD, F_BLACK = "Jakarta", "JakartaBold", "JakartaBlack"
FONTS = {F_BODY: "fonts/Jakarta-500.ttf", F_BOLD: "fonts/Jakarta-700.ttf", F_BLACK: "fonts/Jakarta-800.ttf"}

# Colour themes unlock as you level up: a reward you can see everywhere in the app.
THEMES = {
    "Nebula": {"level": 1, "ACCENT": "#8b5cf6", "ACCENT_DEEP": "#6d28d9", "ACCENT_2": "#22d3ee",
               "BG": "#0d0a22", "SURFACE": "#15112f", "CARD": "#1e1844", "CARD_HI": "#2a2160", "LINE": "#3a2f7a"},
    "Ocean": {"level": 3, "ACCENT": "#0ea5e9", "ACCENT_DEEP": "#0369a1", "ACCENT_2": "#2dd4bf",
              "BG": "#06131f", "SURFACE": "#0b1d2e", "CARD": "#10263b", "CARD_HI": "#16344f", "LINE": "#1f4a6e"},
    "Sakura": {"level": 6, "ACCENT": "#ec4899", "ACCENT_DEEP": "#be185d", "ACCENT_2": "#fda4af",
               "BG": "#1a0b16", "SURFACE": "#241020", "CARD": "#2e1529", "CARD_HI": "#3d1c37", "LINE": "#5c2a52"},
    "Ember": {"level": 10, "ACCENT": "#f97316", "ACCENT_DEEP": "#c2410c", "ACCENT_2": "#facc15",
              "BG": "#160c06", "SURFACE": "#20120a", "CARD": "#2a180e", "CARD_HI": "#3a2213", "LINE": "#5a3519"},
    "Aurora": {"level": 15, "ACCENT": "#10b981", "ACCENT_DEEP": "#047857", "ACCENT_2": "#a78bfa",
               "BG": "#04140f", "SURFACE": "#081d16", "CARD": "#0c271e", "CARD_HI": "#123629", "LINE": "#1d5440"},
}


def apply_theme(name: str) -> None:
    pal = THEMES.get(name) or THEMES["Nebula"]
    g = globals()
    for k, v in pal.items():
        if k != "level":
            g[k] = v


def theme() -> ft.Theme:
    return ft.Theme(color_scheme_seed=ACCENT, use_material3=True, font_family=F_BODY)


# Glass cards: slightly see-through with a backdrop blur, so the aurora behind them glows through.
GLASS_OPACITY = 0.72
GLASS_BLUR = 14


BREATHERS: list = []  # controls that slowly zoom in and out with the aurora (cover art "Ken Burns")


def breathe(control: ft.Control) -> ft.Control:
    control.scale = 1.0
    control.animate_scale = ft.Animation(9000, ft.AnimationCurve.EASE_IN_OUT_SINE)
    BREATHERS.append(control)
    del BREATHERS[:-6]
    return control


class Aurora:
    """Slow-drifting coloured light behind the main screens. Three soft orbs, moved every few seconds."""

    DRIFT_MS = 9000

    def __init__(self):
        import random as _r
        self._r = _r.Random()
        self.orbs = []
        for color, size in ((ACCENT, 420), (ACCENT_2, 360), ("#f472b6", 300)):
            o = ft.Container(width=size, height=size, border_radius=size,
                             gradient=ft.RadialGradient(colors=[ft.Colors.with_opacity(0.5, color),
                                                                ft.Colors.with_opacity(0.0, color)]),
                             left=self._r.uniform(-150, 250), top=self._r.uniform(-120, 600),
                             animate_position=ft.Animation(self.DRIFT_MS, ft.AnimationCurve.EASE_IN_OUT_SINE))
            self.orbs.append(o)
        self.root = ft.Stack(self.orbs, left=0, top=0, right=0, bottom=0)
        self.running = False

    def step(self):
        for o in self.orbs:
            o.left = self._r.uniform(-200, 260)
            o.top = self._r.uniform(-160, 640)
        self.flip = not getattr(self, "flip", False)
        for c in list(BREATHERS):
            c.scale = 1.08 if self.flip else 1.0

    async def run(self, page):
        import asyncio as _a
        self.running = True
        while self.running:
            await _a.sleep(self.DRIFT_MS / 1000)
            try:
                self.step()
                self.root.update()
            except Exception:
                return
            for c in list(BREATHERS):
                try:
                    c.update()
                except Exception:
                    BREATHERS.remove(c)


def glow(color: str | None = None, strength: float = 0.35) -> list[ft.BoxShadow]:
    color = color or ACCENT
    return [ft.BoxShadow(blur_radius=18, spread_radius=0, color=ft.Colors.with_opacity(strength, color),
                         offset=ft.Offset(0, 4))]


def card(content: ft.Control, *, padding: int = 16, color: str | None = None, glow_color: str | None = None,
         on_click=None, radius: int = 20, margin=None, expand=None) -> ft.Container:
    return ft.Container(
        content=content, padding=padding, border_radius=radius, blur=GLASS_BLUR,
        bgcolor=color or ft.Colors.with_opacity(GLASS_OPACITY, CARD),
        shadow=glow(glow_color) if glow_color else None, on_click=on_click, margin=margin,
        border=ft.Border.all(1, ft.Colors.with_opacity(0.35, LINE)), expand=expand,
        ink=on_click is not None,
    )


def h1(text: str, size: int = 26) -> ft.Text:
    return ft.Text(text, size=size, weight=ft.FontWeight.BOLD, font_family=F_BOLD, color=TEXT)


def h2(text: str, size: int = 18) -> ft.Text:
    return ft.Text(text, size=size, weight=ft.FontWeight.W_600, font_family=F_BOLD, color=TEXT)


def muted(text: str, size: int = 14, **kw) -> ft.Text:
    return ft.Text(text, size=size, color=MUTED, **kw)


def dot(color: str, size: int = 10) -> ft.Container:
    return ft.Container(width=size, height=size, border_radius=size, bgcolor=color,
                        shadow=glow(color, 0.6))


def primary_button(text: str, on_click, icon=None, expand=False, height: int = 54) -> ft.Container:
    return ft.Container(
        content=ft.Row(
            ([ft.Icon(icon, color=TEXT, size=22)] if icon else []) +
            [ft.Text(text, size=17, weight=ft.FontWeight.BOLD, font_family=F_BOLD, color=TEXT)],
            spacing=8, alignment=ft.MainAxisAlignment.CENTER),
        height=height, border_radius=height // 2, on_click=on_click, ink=True, expand=expand,
        gradient=ft.LinearGradient(begin=ft.Alignment.CENTER_LEFT, end=ft.Alignment.CENTER_RIGHT,
                                   colors=[ACCENT, ACCENT_DEEP]),
        shadow=glow(ACCENT, 0.5), padding=ft.Padding.symmetric(horizontal=20),
    )


def soft_button(text: str, on_click, icon=None, expand=False) -> ft.Container:
    return ft.Container(
        content=ft.Row(([ft.Icon(icon, color=MUTED, size=20)] if icon else []) +
                       [ft.Text(text, size=15, color=TEXT)], spacing=6,
                       alignment=ft.MainAxisAlignment.CENTER),
        height=48, border_radius=24, bgcolor=CARD_HI, on_click=on_click, ink=True, expand=expand,
        padding=ft.Padding.symmetric(horizontal=16),
    )


def chip(text: str, *, selected: bool = False, on_click=None, color: str | None = None) -> ft.Container:
    color = color or ACCENT
    return ft.Container(
        content=ft.Text(text, size=14, color=TEXT if selected else MUTED,
                        weight=ft.FontWeight.W_600 if selected else None, font_family=F_BOLD if selected else None),
        padding=ft.Padding.symmetric(horizontal=14, vertical=10), border_radius=20,
        bgcolor=ft.Colors.with_opacity(0.35, color) if selected else CARD,
        border=ft.Border.all(1, color if selected else ft.Colors.with_opacity(0.4, LINE)),
        on_click=on_click, ink=on_click is not None,
    )


def fallback_tile(name: str, w: float, h: float, color: str | None = None) -> ft.Container:
    return ft.Container(width=w, height=h, bgcolor=color or CARD_HI, border_radius=10, padding=6,
                        alignment=ft.Alignment.CENTER,
                        content=ft.Text(name, size=11, color=MUTED, text_align=ft.TextAlign.CENTER,
                                        max_lines=4, overflow=ft.TextOverflow.ELLIPSIS))


# Decode images at roughly the size they're shown (x2 for sharp screens) instead of full resolution:
# a 460x215 header decoded for a 44 px thumbnail wastes memory and makes scrolling stutter.
DPR = 2


def _cache(w: float) -> int | None:
    return int(min(w, 600) * DPR) if w and w < 900 else 900


def cover(appid: int, name: str, w: float = 100, h: float = 150, radius: int = 12) -> ft.Image:
    """Portrait cover, falling back to the wide header, then to the name."""
    return ft.Image(
        src=steam.cover_url(appid), width=w, height=h, fit=ft.BoxFit.COVER, border_radius=radius,
        cache_width=_cache(w), gapless_playback=True,
        error_content=ft.Image(src=steam.header_url(appid), width=w, height=h, fit=ft.BoxFit.COVER,
                               border_radius=radius, cache_width=_cache(w * 2),
                               error_content=fallback_tile(name, w, h)),
    )


def header_img(appid: int, name: str, w: float, h: float, radius: int = 10) -> ft.Image:
    """Wide art. Small sizes use Steam's small capsule image to save bandwidth and memory."""
    src = steam.capsule_url(appid) if w <= 120 else steam.header_url(appid)
    return ft.Image(src=src, width=w, height=h, fit=ft.BoxFit.COVER, border_radius=radius,
                    cache_width=_cache(w), gapless_playback=True,
                    error_content=fallback_tile(name, w, h))
