"""App shell: state, navigation, background sync, updates, launching games."""
from __future__ import annotations

import asyncio
import os
import random
import time
import traceback

import flet as ft

from version import APP_NAME, APP_VERSION

from . import android_install, gamify, progress, safety, steam, sync, updater
from .db import DB
from .logic import GameView, ignored_reminders, played_message
from .steam import SteamClient, SteamError
from .ui import fx
from .ui import theme as T


# Your history counts: 10 XP per game you'd already played, up to level ~7, so day one feels like progress.
WELCOME_XP_PER_GAME = 10
WELCOME_MAX_XP = 1500


SFX = ("tick", "chime", "claim", "levelup")


class App:
    def __init__(self, page: ft.Page):
        self.page = page
        self.db = DB()
        self.games: list[GameView] = []
        self.dlc_total = 0
        self.persona = self.db.get("persona", "")
        self.steamid = self.db.get("steamid", "")
        self.client = SteamClient(self.db.get("steam_key", "") or "")
        self.launcher = ft.UrlLauncher()
        # Services are created once, up front, so they're registered before first use.
        self.share = ft.Share()
        self.picker = ft.FilePicker()
        self.connectivity = ft.Connectivity()
        self.haptics = ft.HapticFeedback()
        self.clipboard = ft.Clipboard()
        self.sfx = {}
        try:
            import flet_audio as fa
            for name in SFX:
                self.sfx[name] = fa.Audio(src=f"sfx/{name}.wav", volume=0.6)
        except Exception:
            self.sfx = {}
        self.notifications = None
        try:
            import flet_notifications as ftn
            self.notifications = ftn.Notifications()
        except Exception:
            self.notifications = None
        self.tab = 0
        self.nav = None
        self.aurora = None
        self._last_push = 0.0
        self.screens = {}
        self.library = None
        self.today = None
        self.pending_celebration: str | None = None
        self.last_pick: set[int] = set()
        self._enriching = False
        self._updating = False
        self.update_banner = ft.Container(visible=False)
        self.body = ft.Container(expand=True)
        self.status_line = ft.Text("", size=12, color=T.MUTED)
        self.ignored = 0

    # ------------------------------------------------------------------ start
    def apply_theme(self):
        T.apply_theme(self.db.get("theme", "Nebula") or "Nebula")
        p = self.page
        p.theme = T.theme()
        p.dark_theme = T.theme()
        p.bgcolor = T.BG

    def start(self):
        self.apply_theme()
        p = self.page
        p.title = APP_NAME
        p.theme_mode = ft.ThemeMode.DARK
        p.fonts = T.FONTS
        p.padding = 0
        p.on_view_pop = self._on_view_pop
        p.on_app_lifecycle_state_change = self._on_lifecycle
        self.reload_games()
        if not (self.db.get("steam_key") and self.steamid):
            self.show_setup()
        else:
            self.show_shell()
            if self.db.get("onboarded"):
                self.welcome_bonus()
            else:
                self.show_onboarding(after=self.welcome_bonus)
            p.run_task(self.background_sync)
        p.run_task(self.check_updates, False)

    def reload_games(self):
        self.games = sync.load_games(self.db)
        self.dlc_total = sync.dlc_total(self.db)

    # ------------------------------------------------------------------ views
    def _set_root(self, controls: list[ft.Control], nav: ft.NavigationBar | None = None):
        v = self.page.views[0]
        v.controls = controls
        v.navigation_bar = nav
        v.bgcolor = T.BG
        v.padding = 0
        del self.page.views[1:]
        self.page.update()

    def show_setup(self, editing: bool = False):
        from .ui.setup import build_setup
        self._set_root([ft.SafeArea(build_setup(self, editing), expand=True)])

    def show_shell(self):
        from .ui.library import LibraryScreen
        from .ui.today import TodayScreen
        self.today = TodayScreen(self)
        self.library = LibraryScreen(self)
        self.nav = nav = ft.NavigationBar(
            selected_index=self.tab, bgcolor=T.SURFACE, indicator_color=ft.Colors.with_opacity(0.35, T.ACCENT),
            on_change=self._on_tab,
            destinations=[
                ft.NavigationBarDestination(icon=ft.Icons.WB_SUNNY_OUTLINED, selected_icon=ft.Icons.WB_SUNNY, label="Today"),
                ft.NavigationBarDestination(icon=ft.Icons.GRID_VIEW_OUTLINED, selected_icon=ft.Icons.GRID_VIEW, label="Library"),
                ft.NavigationBarDestination(icon=ft.Icons.EMOJI_EVENTS_OUTLINED, selected_icon=ft.Icons.EMOJI_EVENTS,
                                            label="Progress"),
                ft.NavigationBarDestination(icon=ft.Icons.TUNE, label="Settings"),
            ])
        self._show_tab()
        if self.aurora:
            self.aurora.running = False
        self.aurora = T.Aurora()
        self._set_root([ft.Stack([self.aurora.root,
                                  ft.SafeArea(ft.Column([self.update_banner, self.body], spacing=0, expand=True),
                                              left=0, top=0, right=0, bottom=0)], expand=True)], nav)
        self.page.run_task(self.aurora.run, self.page)

    def _on_tab(self, e):
        self.tab = e.control.selected_index
        self._show_tab()
        self._haptic("light")
        self.page.update()

    def go_tab(self, i: int):
        self.tab = i
        if self.nav:
            self.nav.selected_index = i
        self._show_tab()
        self.page.update()

    def _show_tab(self):
        with safety.timed(f"tab{self.tab}"):
            self._show_tab_inner()

    def _show_tab_inner(self):
        if self.tab == 0:
            self.today.refresh(update=False)
            self.body.content = self.today.root
        elif self.tab == 1:
            self.body.content = self.library.root
            self.library.on_show()
        elif self.tab == 2:
            from .ui.stats import build_stats
            self.body.content = build_stats(self)
        else:
            from .ui.settings import build_settings
            self.body.content = build_settings(self)

    def refresh_all(self):
        self.reload_games()
        if self.library:
            self.library.mark_dirty()
        if self.today and self.tab == 0 and len(self.page.views) == 1:
            self.today.refresh()

    def push(self, view: ft.View):
        now = time.monotonic()
        # A quick double tap would otherwise open the same screen twice.
        if now - self._last_push < 0.6 and self.page.views and self.page.views[-1].route == view.route:
            return
        self._last_push = now
        view.bgcolor = T.BG
        view.padding = 0
        self.page.views.append(view)
        self.page.update()

    def pop(self, e=None):
        if len(self.page.views) > 1:
            self.page.views.pop()
        if self.today and self.tab == 0:
            self.today.refresh(update=False)
        self.page.update()

    def _on_view_pop(self, e):
        self.pop()

    def detail_view(self, title: str, controls: list[ft.Control], route: str = "/detail") -> ft.View:
        bar = ft.AppBar(title=ft.Text(title, color=T.TEXT, max_lines=1, overflow=ft.TextOverflow.ELLIPSIS),
                        bgcolor=T.SURFACE, leading=ft.IconButton(ft.Icons.ARROW_BACK, icon_color=T.TEXT, on_click=self.pop))
        return ft.View(route=route, appbar=bar, controls=controls)

    def open_game(self, appid: int):
        from .ui.game import build_game_view
        self.push(build_game_view(self, appid))

    def open_group(self, root, group):
        from .ui.group import build_group_view
        self.push(build_group_view(self, root, group))

    def start_pick(self, mood=None, appid: int | None = None):
        from .ui.session import build_session_view, running_session
        running = running_session(self)
        if running:
            self.push(build_session_view(self, resume=running))
            return
        self.push(build_session_view(self, mood=mood, appid=appid))

    def resume_session(self):
        from .ui.session import build_session_view, running_session
        running = running_session(self)
        if running:
            self.push(build_session_view(self, resume=running))

    def game(self, appid: int) -> GameView | None:
        return next((g for g in self.games if g.appid == appid), None)

    # ------------------------------------------------------------------ rewards
    ONBOARDING = [
        ("🎮", "Play a little, earn XP", "Start a short session, spin the wheel, or just play like you always do. "
                                         "It all earns XP and levels."),
        ("📜", "Quests and trophies", "Three small quests a day and trophies to unlock. All optional. "
                                      "Tap a finished quest to claim it."),
        ("💜", "Nothing can be lost", "No streaks, no penalties, nothing goes down. Skip a day or a month, "
                                      "your progress waits for you."),
    ]

    def show_onboarding(self, after=None):
        """Three quick cards, once. Explains the rewards and that nothing can be lost."""
        step = {"i": 0}
        icon = ft.Text("", size=56, text_align=ft.TextAlign.CENTER)
        title = ft.Text("", size=22, weight=ft.FontWeight.W_900, color=T.TEXT, text_align=ft.TextAlign.CENTER)
        body = ft.Text("", size=15, color=T.MUTED, text_align=ft.TextAlign.CENTER)
        dots = ft.Row(alignment=ft.MainAxisAlignment.CENTER, spacing=6)
        btn = ft.TextButton("Next")

        def render():
            e_, t_, b_ = self.ONBOARDING[step["i"]]
            icon.value, title.value, body.value = e_, t_, b_
            dots.controls = [ft.Container(width=18 if j == step["i"] else 8, height=8, border_radius=4,
                                          bgcolor=T.ACCENT if j == step["i"] else T.SOFT)
                             for j in range(len(self.ONBOARDING))]
            btn.content = "Let's go" if step["i"] == len(self.ONBOARDING) - 1 else "Next"

        def nxt(e):
            if step["i"] < len(self.ONBOARDING) - 1:
                step["i"] += 1
                render()
                dlg.update()
            else:
                self.db.set("onboarded", True)
                self.page.pop_dialog()
                if after:
                    after()
        btn.on_click = nxt
        render()
        dlg = ft.AlertDialog(bgcolor=T.CARD, modal=True,
                             content=ft.Column([icon, title, body, dots], tight=True, spacing=12,
                                               horizontal_alignment=ft.CrossAxisAlignment.CENTER),
                             actions=[btn], actions_alignment=ft.MainAxisAlignment.CENTER)
        self.page.show_dialog(dlg)

    def welcome_bonus(self):
        """One-time XP for the games you'd already played before installing, so you don't start from zero."""
        played = sum(1 for g in self.games if g.playtime > 0)
        if not played or self.db.one("SELECT 1 FROM xp_events WHERE ref='welcome:v1'"):
            return
        before = gamify.level_for(gamify.total_xp(self.db)).level
        amount = min(WELCOME_MAX_XP, played * WELCOME_XP_PER_GAME)
        gamify.award(self.db, "welcome", "welcome:v1", amount, label=f"Welcome bonus: {played} games already played")
        r = progress.evaluate(self.db, self.games_by_id())
        r.xp += amount
        r.level_before = before
        self.reward(r)

    def games_by_id(self) -> dict:
        return {g.appid: g for g in self.games}

    def _ready_quests(self) -> set:
        try:
            return {st.ref for st in progress.quest_states(self.db, self.games_by_id()) if st.done and not st.claimed}
        except Exception:
            return set()

    def record(self, kind: str, bonus: tuple | None = None, **kw) -> "progress.Rewards":
        ready_before = self._ready_quests()
        try:
            r = progress.record(self.db, self.games_by_id(), kind, **kw)
        except Exception as ex:
            safety.record(ex, f"record {kind}")
            return progress.Rewards()
        newly = self._ready_quests() - ready_before
        if bonus:
            r.xp += bonus[1]
            r.note = bonus[0]
        self.reward(r, quest_ready=bool(newly))
        return r

    def reward(self, r: "progress.Rewards", quest_ready: bool = False):
        """Celebrate in order of size: level-up, then badges, then a small XP pop."""
        if quest_ready and r and not r.badges and not r.leveled_up:
            self.page.show_dialog(ft.SnackBar(
                ft.Row([ft.Text("🎁", size=18), ft.Text((f"{r.note} " if r.note else "") +
                                                        "Quest complete! Claim it on Today" +
                                                        (f"  ·  +{r.xp} XP" if r.xp else ""),
                                                        color="#1a1033", weight=ft.FontWeight.BOLD, expand=True)]),
                bgcolor=fx.GOLD, behavior=ft.SnackBarBehavior.FLOATING, duration=ft.Duration(seconds=3)))
            self._haptic("light")
            self.play("chime")
            if self.today and self.tab == 0 and len(self.page.views) == 1:
                self.today.refresh()
            return
        if not r or (not r.xp and not r.badges):
            return
        dialogs = []
        if r.leveled_up:
            unlocked = [n for n, pal in T.THEMES.items() if r.level_before < pal["level"] <= r.level_after]
            dialogs.append(lambda close: fx.level_up_dialog(gamify.level_for(gamify.total_xp(self.db)), close,
                                                            unlocked))
        for b in r.badges:
            dialogs.append(lambda close, b=b: fx.badge_dialog(b, close))
        if r.xp:
            bits = [q.title for q in r.quests][:2]
            text = f"+{r.xp} XP" + (f" · Quest done: {bits[0]}" if bits else "")
            if getattr(r, "note", ""):
                text = f"{r.note} {text}"
            self.page.show_dialog(ft.SnackBar(
                ft.Row([ft.Text("✨", size=18), ft.Text(text, color="#1a1033", weight=ft.FontWeight.BOLD, expand=True)]),
                bgcolor=fx.GOLD, behavior=ft.SnackBarBehavior.FLOATING, duration=ft.Duration(seconds=3)))
        self._haptic("heavy" if dialogs else "light")
        self.play("levelup" if r.leveled_up else "chime" if r.badges else "claim")
        self._show_dialog_chain(dialogs)
        if self.today and self.tab == 0 and len(self.page.views) == 1:
            self.today.refresh()

    def _show_dialog_chain(self, makers: list):
        if not makers:
            return
        first, rest = makers[0], makers[1:]

        def close(e):
            self.page.pop_dialog()
            self._show_dialog_chain(rest)
        self.page.show_dialog(first(close))

    def play(self, name: str):
        """Short sound effect, if sounds are on (Settings)."""
        a = self.sfx.get(name)
        if not a or not self.db.get("sound", True):
            return

        async def go():
            try:
                await a.play()
            except Exception:
                pass
        try:
            self.page.run_task(go)
        except Exception:
            pass

    def _haptic(self, kind: str = "light"):
        async def go():
            try:
                if kind == "heavy":
                    await self.haptics.heavy_impact()
                else:
                    await self.haptics.light_impact()
            except Exception:
                pass
        try:
            self.page.run_task(go)
        except Exception:
            pass

    # ------------------------------------------------------------------ feedback
    def toast(self, text: str, undo=None):
        sb = ft.SnackBar(ft.Text(text), bgcolor=T.CARD_HI, behavior=ft.SnackBarBehavior.FLOATING,
                         duration=ft.Duration(seconds=5) if undo else ft.Duration(seconds=3))
        if undo:
            sb.action = "Undo"
            sb.on_action = lambda e: undo()
        self.page.show_dialog(sb)

    def celebrate(self, title: str, text: str):
        dlg = ft.AlertDialog(
            title=ft.Text(f"✨ {title}", color=T.TEXT), bgcolor=T.CARD,
            content=ft.Text(text, color=T.MUTED, size=16),
            actions=[ft.TextButton("Thanks", on_click=lambda e: self.page.pop_dialog())])
        self.page.show_dialog(dlg)

    # ------------------------------------------------------------------ launch
    async def launch_game(self, appid: int):
        url = steam.run_url(appid)
        try:
            ok = await self.launcher.can_launch_url(url)
        except Exception:
            ok = False
        try:
            if ok:
                await self.launcher.launch_url(url, mode=ft.LaunchMode.EXTERNAL_APPLICATION)
                return True
        except Exception:
            pass
        try:
            await self.launcher.launch_url(steam.store_url(appid), mode=ft.LaunchMode.EXTERNAL_APPLICATION)
            self.toast("Couldn't open the Steam app here, so I opened the store page instead.")
        except Exception:
            self.toast("Couldn't open Steam on this phone.")
        return False

    async def open_url(self, url: str):
        try:
            await self.launcher.launch_url(url, mode=ft.LaunchMode.EXTERNAL_APPLICATION)
        except Exception:
            self.toast("Couldn't open the link.")

    # ------------------------------------------------------------------ sync
    async def background_sync(self, force: bool = False) -> sync.SyncResult | None:
        if not (self.steamid and self.client.api_key):
            return None
        try:
            res = await asyncio.to_thread(sync.sync_library, self.db, self.client, self.steamid, force=force)
            if res.ran:
                try:
                    summary = await asyncio.to_thread(self.client.player_summary, self.steamid)
                    if summary.get("personaname"):
                        self.persona = summary["personaname"]
                        self.db.set("persona", self.persona)
                        self.db.set("avatar", summary.get("avatarfull", ""))
                except SteamError:
                    pass
            if res.hidden:
                self.db.set("library_hidden", True)
            elif res.ran:
                self.db.set("library_hidden", False)
            self.refresh_all()
            msg = played_message(res.gains or {}, {g.appid: g.name for g in self.games})
            if msg:
                self.toast(msg)
            if res.ran:
                self._sync_rewards(res)
            if self.db.get("onboarded"):
                self.welcome_bonus()
            self.db.set("key_problem", bool(res.error and res.error.kind == "auth"))
            if res.error and res.error.kind == "auth":
                self.refresh_all()
            if not self._enriching:
                self.page.run_task(self.enrich_loop)
            return res
        except Exception as ex:
            safety.record(ex, "background_sync")
            return None

    def _sync_rewards(self, res):
        """Play that happened outside the app still earns XP and counts for quests."""
        from datetime import date as _date
        day = _date.today().isoformat()
        total = progress.Rewards(level_before=gamify.level_for(gamify.total_xp(self.db)).level)
        gid = self.games_by_id()
        names = {g.appid: g.name for g in self.games}
        try:
            for appid in res.discoveries or []:
                total.merge(progress.record(self.db, gid, "discovery", appid=appid, ref=f"discovery:{appid}",
                                            label=f"Discovered {names.get(appid, 'a game')}"))
            for appid in res.comebacks or []:
                total.merge(progress.record(self.db, gid, "comeback", appid=appid, ref=f"comeback:{appid}:{day}",
                                            label=f"Back to {names.get(appid, 'a game')}"))
            for appid in (res.gains or {}):
                total.merge(progress.record(self.db, gid, "played", appid=appid, ref=f"played:{appid}:{day}",
                                            label=f"Played {names.get(appid, 'a game')}"))
        except Exception:
            traceback.print_exc()
        self.reward(total)

    async def enrich_loop(self):
        """Fetch store details + tags in the background, gently, so games sort into genres."""
        self._enriching = True
        try:
            # 1) Official store tags in a few batched requests: shelves fill in within seconds.
            try:
                if await asyncio.to_thread(sync.tags_pass, self.db, self.client):
                    self.refresh_all()
            except SteamError:
                pass
            # 2) Store details (descriptions, DLC) slowly, one game at a time. This runs quietly:
            #    nothing on screen is rebuilt while it works, so the app stays smooth.
            todo = await asyncio.to_thread(sync.pending_details, self.db)
            for appid in todo:
                try:
                    await asyncio.to_thread(sync.enrich_one, self.db, self.client, appid)
                except SteamError as e:
                    if e.kind == "offline":
                        break
                    if "slow down" in str(e):
                        await asyncio.sleep(60)
                except Exception:
                    traceback.print_exc()
            if todo:
                self.reload_games()
                if self.library:
                    self.library.mark_dirty()
        finally:
            self._enriching = False

    # ------------------------------------------------------------------ updates
    async def check_updates(self, manual: bool = False):
        self.db.set("last_update_check", int(time.time()))
        status, upd = await asyncio.to_thread(updater.check, APP_VERSION)
        if status == updater.UpdateStatus.OK and upd:
            if not manual and self.db.get("dismissed_update") == upd.version and not self.db.get("auto_update", True):
                return
            await self._auto_update(upd, manual)
        elif manual:
            if status == updater.UpdateStatus.NONE:
                self.toast(f"You're on the newest version ({APP_VERSION}).")
            elif status == updater.UpdateStatus.NEEDS_PAGE:
                self._show_page_banner()
            else:
                self.toast("Couldn't check right now. No worries, it'll try again later.")

    async def _on_wifi(self) -> bool:
        try:
            kinds = await self.connectivity.get_connectivity()
            return any(k in (ft.ConnectivityType.WIFI, ft.ConnectivityType.ETHERNET) for k in kinds)
        except Exception:
            return False

    async def _auto_update(self, upd: updater.Update, manual: bool):
        """Download in the background and hand it to Android's installer.
        Falls back to the browser link if in-app install isn't available."""
        if self._updating:
            return
        if not await asyncio.to_thread(android_install.available):
            self._show_update(upd)
            return
        cache = await asyncio.to_thread(android_install.cache_dir) or os.getenv("FLET_APP_STORAGE_CACHE") or "/tmp"
        path = os.path.join(cache, f"game-library-{upd.version}.apk")
        self._cleanup_old_apks(cache, path)
        if os.path.exists(path) and os.path.getsize(path) > 0:
            self._show_ready(upd, path, auto=not manual)
            return
        auto = bool(self.db.get("auto_update", True))
        wifi_only = bool(self.db.get("update_wifi_only", True))
        if manual or (auto and (not wifi_only or await self._on_wifi())):
            await self._download(upd, path, auto=auto and not manual)
        else:
            async def dl(e):
                await self._download(upd, path, auto=False)

            def close(e):
                self.db.set("dismissed_update", upd.version)
                self.update_banner.visible = False
                self.page.update()
            self._banner(f"Version {upd.version} is ready", (upd.note or "") + " It'll download on Wi-Fi.",
                         "Get it now", dl, close)

    def _cleanup_old_apks(self, cache: str, keep: str):
        try:
            for f in os.listdir(cache):
                full = os.path.join(cache, f)
                if f.startswith("game-library-") and f.endswith(".apk") and full != keep:
                    os.remove(full)
        except OSError:
            pass

    async def _download(self, upd: updater.Update, path: str, auto: bool):
        self._updating = True
        try:
            self._banner(f"Getting version {upd.version}…", "Downloading in the background. Keep using the app.",
                         "", None, None)
            tmp = path + ".part"
            ok = await asyncio.to_thread(updater.download, upd, tmp)
            if not ok:
                self._show_update(upd)
                return
            os.replace(tmp, path)
            self._show_ready(upd, path, auto=auto)
        except Exception:
            traceback.print_exc()
            self._show_update(upd)
        finally:
            self._updating = False

    def _show_ready(self, upd: updater.Update, path: str, auto: bool):
        async def install(e=None):
            await self._install(path)

        def close(e):
            self.update_banner.visible = False
            self.page.update()
        self._banner(f"Version {upd.version} is ready to install", upd.note or "Tap Install. Your data stays.",
                     "Install", install, close)
        if auto and self.db.get("auto_install_prompted") != upd.version:
            self.db.set("auto_install_prompted", upd.version)
            self.page.run_task(install)

    async def _install(self, path: str):
        if not await asyncio.to_thread(android_install.can_install):
            def go(e):
                self.page.pop_dialog()
                android_install.open_install_permission_settings()
            self.page.show_dialog(ft.AlertDialog(
                title=ft.Text("One-time permission", color=T.TEXT), bgcolor=T.CARD,
                content=ft.Text("To update itself, Game Library needs “Install unknown apps”.\n\n"
                                "1. Tap Open settings.\n2. Turn on “Allow from this source”.\n"
                                "3. Come back and tap Install on the banner.", color=T.MUTED, size=15),
                actions=[ft.TextButton("Not now", on_click=lambda e: self.page.pop_dialog()),
                         ft.TextButton("Open settings", on_click=go)]))
            return
        if not await asyncio.to_thread(android_install.install, path):
            self.toast("Couldn't open the installer. Opening the Releases page instead.")
            await self.open_url(updater.releases_page())

    def _banner(self, text: str, sub: str, action: str, on_action, on_close):
        row = [ft.Icon(ft.Icons.SYSTEM_UPDATE, color=T.ACCENT_2),
               ft.Column([ft.Text(text, color=T.TEXT, weight=ft.FontWeight.W_600),
                          ft.Text(sub, color=T.MUTED, size=12, max_lines=2)], spacing=2, expand=True)]
        if action and on_action:
            row.append(ft.TextButton(action, on_click=on_action))
        if on_close:
            row.append(ft.IconButton(ft.Icons.CLOSE, icon_color=T.SOFT, on_click=on_close))
        self.update_banner.content = ft.Container(ft.Row(row, spacing=8), bgcolor=T.CARD_HI,
                                                  padding=ft.Padding.only(left=14, right=4, top=8, bottom=8))
        self.update_banner.visible = True
        self.page.update()

    def _show_update(self, upd: updater.Update):
        """Fallback: open the APK link in the browser."""
        async def install(e):
            if not self.db.get("install_help_seen"):
                self.db.set("install_help_seen", True)
                self.show_install_help(after=lambda: self.page.run_task(self.open_url, upd.download_url))
                return
            await self.open_url(upd.download_url)

        def close(e):
            self.db.set("dismissed_update", upd.version)
            self.update_banner.visible = False
            self.page.update()
        self._banner(f"Version {upd.version} is ready", upd.note or "Tap Install to get it.", "Install", install, close)

    def _show_page_banner(self):
        async def open_page(e):
            await self.open_url(updater.releases_page())

        def close(e):
            self.update_banner.visible = False
            self.page.update()
        self._banner("Updates", "Open the Releases page to get the newest version.", "Open", open_page, close)

    def show_install_help(self, after=None):
        def done(e):
            self.page.pop_dialog()
            if after:
                after()
        steps = ("1. Tap Install. Your browser downloads the update.\n"
                 "2. Open the download. If Android says installs from this source aren't allowed, tap Settings.\n"
                 "3. Turn on “Allow from this source”, go back, and tap Install.\n"
                 "4. Install over the current app. Never uninstall first, so your data stays.")
        self.page.show_dialog(ft.AlertDialog(
            title=ft.Text("Installing updates", color=T.TEXT), bgcolor=T.CARD,
            content=ft.Text(steps, color=T.MUTED, size=15),
            actions=[ft.TextButton("Got it", on_click=done)]))

    # ------------------------------------------------------------------ lifecycle
    def _on_lifecycle(self, e):
        state = str(getattr(e, "state", "")).lower()
        if "resume" in state:
            if self.today and self.tab == 0 and len(self.page.views) == 1:
                self.today.refresh()
            self.page.run_task(self.background_sync)
            if time.time() - (self.db.get("last_update_check", 0) or 0) > 3600:
                self.page.run_task(self.check_updates, False)

    def note_open(self):
        """Track app opens for the 'ignored reminders' check. Returns ignored count before this open."""
        now = int(time.time())
        r = self.db.get("reminder", {}) or {}
        ignored = 0
        if r.get("on"):
            ignored = ignored_reminders(r.get("since", 0), self.db.get("last_open", 0) or 0, now,
                                        r.get("hour", 19), r.get("minute", 0))
        self.db.set("last_open", now)
        return ignored


def main(page: ft.Page):
    app = App(page)
    page.data = app
    safety.install(lambda ex: app.toast("Oops, that didn't work. It's been noted; try again."))
    try:
        app.ignored = app.note_open()
        app.start()
    except Exception:
        traceback.print_exc()
        page.add(ft.SafeArea(ft.Text("Something went wrong while starting. Please reopen the app.", color="#ffffff")))
