"""App shell: state, navigation, background sync, updates, launching games."""
from __future__ import annotations

import asyncio
import os
import random
import time
import traceback

import flet as ft

from version import APP_NAME, APP_VERSION

from . import android_install, steam, sync, updater
from .db import DB
from .logic import GameView, ignored_reminders, played_message
from .steam import SteamClient, SteamError
from .ui import theme as T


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
        self.notifications = None
        try:
            import flet_notifications as ftn
            self.notifications = ftn.Notifications()
        except Exception:
            self.notifications = None
        self.tab = 0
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
    def start(self):
        p = self.page
        p.title = APP_NAME
        p.theme_mode = ft.ThemeMode.DARK
        p.theme = T.theme()
        p.dark_theme = T.theme()
        p.bgcolor = T.BG
        p.padding = 0
        p.on_view_pop = self._on_view_pop
        p.on_app_lifecycle_state_change = self._on_lifecycle
        self.reload_games()
        if not (self.db.get("steam_key") and self.steamid):
            self.show_setup()
        else:
            self.show_shell()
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
        nav = ft.NavigationBar(
            selected_index=self.tab, bgcolor=T.SURFACE, indicator_color=ft.Colors.with_opacity(0.35, T.ACCENT),
            on_change=self._on_tab,
            destinations=[
                ft.NavigationBarDestination(icon=ft.Icons.WB_SUNNY_OUTLINED, selected_icon=ft.Icons.WB_SUNNY, label="Today"),
                ft.NavigationBarDestination(icon=ft.Icons.GRID_VIEW_OUTLINED, selected_icon=ft.Icons.GRID_VIEW, label="Library"),
                ft.NavigationBarDestination(icon=ft.Icons.INSIGHTS_OUTLINED, selected_icon=ft.Icons.INSIGHTS, label="Stats"),
                ft.NavigationBarDestination(icon=ft.Icons.TUNE, label="Settings"),
            ])
        self._show_tab()
        self._set_root([ft.SafeArea(ft.Column([self.update_banner, self.body], spacing=0, expand=True), expand=True)], nav)

    def _on_tab(self, e):
        self.tab = e.control.selected_index
        self._show_tab()
        self.page.update()

    def _show_tab(self):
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
            self.library.refresh()
        if self.today and self.tab == 0:
            self.today.refresh()

    def push(self, view: ft.View):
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
        from .ui.session import build_session_view
        self.push(build_session_view(self, mood=mood, appid=appid))

    def game(self, appid: int) -> GameView | None:
        return next((g for g in self.games if g.appid == appid), None)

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
            if res.error and res.error.kind == "auth":
                self.toast("Steam didn't accept the API key. You can update it in Settings.")
            if not self._enriching:
                self.page.run_task(self.enrich_loop)
            return res
        except Exception:
            traceback.print_exc()
            return None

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
            # 2) Store details (descriptions, DLC) slowly, one game at a time.
            todo = await asyncio.to_thread(sync.pending_details, self.db)
            total = len(todo)
            for i, appid in enumerate(todo, 1):
                if self.library:
                    self.library.set_progress(f"Fetching game details… {i}/{total}")
                    if i % 5 == 1:
                        self.page.update()
                try:
                    await asyncio.to_thread(sync.enrich_one, self.db, self.client, appid)
                except SteamError as e:
                    if e.kind == "offline":
                        break
                    if "slow down" in str(e):
                        await asyncio.sleep(60)
                except Exception:
                    traceback.print_exc()
                if i % 15 == 0 or i == total:
                    self.reload_games()
                    if self.library:
                        self.library.refresh()
            if self.library:
                self.library.set_progress("")
            self.refresh_all()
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
    try:
        app.ignored = app.note_open()
        app.start()
    except Exception:
        traceback.print_exc()
        page.add(ft.SafeArea(ft.Text("Something went wrong while starting. Please reopen the app.", color="#ffffff")))
