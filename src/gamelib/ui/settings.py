"""Settings: Steam account, soft goal, optional reminder, updates."""
from __future__ import annotations

import time
from datetime import datetime, time as dtime

import flet as ft

from version import APP_NAME, APP_VERSION

from . import theme as T

REMINDER_ID = 2001
REMINDER_TEXTS = "Fancy a little game? No pressure, just an invitation."


async def set_reminder(app, on: bool, hour: int | None = None, minute: int | None = None):
    r = app.db.get("reminder", {}) or {}
    hour = r.get("hour", 19) if hour is None else hour
    minute = r.get("minute", 0) if minute is None else minute
    n = app.notifications
    if n:
        try:
            await n.cancel(REMINDER_ID)
        except Exception:
            pass
    if on and n:
        try:
            import flet_notifications as ftn
            if not await n.request_permissions():
                app.toast("Notifications are off for this app in Android settings.")
                on = False
            else:
                now = datetime.now()
                when = now.replace(hour=hour, minute=minute, second=0, microsecond=0)
                if when <= now:
                    from datetime import timedelta
                    when += timedelta(days=1)
                await n.schedule(REMINDER_ID, when=when, title="Game time?", body=REMINDER_TEXTS,
                                 match_components=ftn.DateTimeComponents.TIME)
        except Exception:
            app.toast("Couldn't set the reminder on this phone.")
            on = False
    app.db.set("reminder", {"on": on, "hour": hour, "minute": minute, "since": int(time.time()) if on else 0})


def build_settings(app) -> ft.Control:
    r = app.db.get("reminder", {}) or {}
    goal = int(app.db.get("weekly_goal", 0) or 0)

    def set_goal(v):
        app.db.set("weekly_goal", v)
        app.toast("Goal off. Play whenever you like." if v == 0 else f"Soft goal: {v} play days a week. Missing it is fine.")
        app._show_tab()
        app.page.update()

    goal_row = ft.Row([T.chip("Off" if v == 0 else f"{v}×", selected=goal == v, on_click=lambda e, v=v: set_goal(v))
                       for v in (0, 1, 2, 3, 5)], spacing=8, wrap=True)

    time_label = ft.Text(f"{r.get('hour', 19):02d}:{r.get('minute', 0):02d}", color=T.TEXT, size=16)

    async def toggle(e):
        await set_reminder(app, e.control.value)
        app._show_tab()
        app.page.update()

    async def picked(e):
        t = tp.value
        if t:
            await set_reminder(app, True, t.hour, t.minute)
            app._show_tab()
            app.page.update()

    tp = ft.TimePicker(value=dtime(r.get("hour", 19), r.get("minute", 0)), on_change=picked,
                       help_text="When should the invitation come?")

    def pick_time(e):
        app.page.show_dialog(tp)

    async def check(e):
        await app.check_updates(manual=True)

    async def export_backup(e):
        from .. import backup
        name = f"game-library-backup-{datetime.now():%Y-%m-%d}.json"
        try:
            await app.share.share_files([ft.ShareFile.from_bytes(backup.export_bytes(app.db), mime_type="application/json",
                                                                  name=name)], title="Game Library backup")
        except Exception:
            app.toast("Couldn't open the share sheet on this phone.")

    async def restore_backup(e):
        import json
        from .. import backup
        try:
            files = await app.picker.pick_files(dialog_title="Choose a Game Library backup",
                                                     file_type=ft.FilePickerFileType.CUSTOM,
                                                     allowed_extensions=["json"], with_data=True)
        except Exception:
            app.toast("Couldn't open the file picker.")
            return
        if not files:
            return
        f = files[0]
        try:
            raw = f.bytes if f.bytes else open(f.path, "rb").read()
            games, sessions = backup.restore(app.db, json.loads(raw))
        except Exception:
            app.toast("That file doesn't look like a Game Library backup.")
            return
        app.reload_games()
        app.toast(f"Restored notes for {games} games and {sessions} sessions.")

    async def copy_diag(e):
        from .. import safety
        text = f"{APP_NAME} {APP_VERSION}\n" + (safety.read_log() or "No errors logged. Nice.")
        try:
            await app.clipboard.set(text)
            app.toast("Copied. Paste it anywhere.")
        except Exception:
            app.toast("Couldn't copy on this phone.")

    from .. import gamify
    lvl = gamify.level_for(gamify.total_xp(app.db)).level
    current = app.db.get("theme", "Nebula") or "Nebula"

    def set_theme(name):
        app.db.set("theme", name)
        app.apply_theme()
        app.show_shell()
        app.toast(f"{name} theme on. Looking good.")

    theme_chips = []
    for name, pal in T.THEMES.items():
        unlocked = lvl >= pal["level"]
        theme_chips.append(ft.Container(
            ft.Row([ft.Container(width=14, height=14, border_radius=7, bgcolor=pal["ACCENT"]),
                    ft.Text(name if unlocked else f"🔒 Lv {pal['level']}", size=13,
                            color=T.TEXT if unlocked else T.SOFT,
                            weight=ft.FontWeight.BOLD if name == current else None, font_family=T.F_BOLD if name == current else None)], spacing=6, tight=True),
            padding=ft.Padding.symmetric(horizontal=12, vertical=9), border_radius=18,
            bgcolor=pal["CARD_HI"] if unlocked else T.CARD,
            border=ft.Border.all(2 if name == current else 1, pal["ACCENT"] if name == current else T.LINE),
            on_click=(lambda e, n=name: set_theme(n)) if unlocked else None, ink=unlocked))

    last = app.db.get("last_sync", 0) or 0
    synced = datetime.fromtimestamp(last).strftime("%-d %b, %H:%M") if last else "not yet"

    c = [
        T.h1("Settings", 24),
        T.card(ft.Column([
            T.h2("Steam account"),
            T.muted(f"{app.persona or 'Connected'} · last synced {synced}", 14),
            T.soft_button("Change key or profile", lambda e: app.show_setup(editing=True), ft.Icons.EDIT),
        ], spacing=10)),
        T.card(ft.Column([
            T.h2("Theme"),
            T.muted(f"New colours unlock as you level up. You're level {lvl}.", 14),
            ft.Row(theme_chips, wrap=True, spacing=8, run_spacing=8),
        ], spacing=10)),
        T.card(ft.Row([ft.Column([T.h2("Sound effects"), T.muted("Spin ticks, chimes and a level-up fanfare.", 13)],
                                 spacing=4, expand=True),
                       ft.Switch(value=bool(app.db.get("sound", True)),
                                 on_change=lambda e: app.db.set("sound", e.control.value))])),
        T.card(ft.Column([
            T.h2("Soft weekly goal"),
            T.muted("Play days per week. No streaks, nothing resets loudly, nothing red.", 14),
            goal_row,
        ], spacing=10)),
    ]
    if app.notifications:
        c.append(T.card(ft.Column([
            ft.Row([T.h2("Daily invitation"), ft.Switch(value=bool(r.get("on")), on_change=toggle)],
                   alignment=ft.MainAxisAlignment.SPACE_BETWEEN),
            T.muted("A gentle nudge, once a day. Off unless you turn it on.", 14),
            ft.Row([T.muted("Time", 14), time_label, ft.TextButton("Change", on_click=pick_time)], spacing=10),
        ], spacing=10)))
    c += [
        T.card(ft.Column([
            T.h2("Updates"),
            T.muted(f"{APP_NAME} {APP_VERSION}", 14),
            ft.Row([ft.Text("Update automatically", color=T.TEXT, expand=True),
                    ft.Switch(value=bool(app.db.get("auto_update", True)),
                              on_change=lambda e: app.db.set("auto_update", e.control.value))]),
            ft.Row([ft.Text("Only download on Wi-Fi", color=T.TEXT, expand=True),
                    ft.Switch(value=bool(app.db.get("update_wifi_only", True)),
                              on_change=lambda e: app.db.set("update_wifi_only", e.control.value))]),
            T.muted("New versions download in the background and the installer opens by itself. "
                    "Android always asks you to tap Install, that part can't be skipped.", 13),
            ft.Row([T.soft_button("Check for updates", check, ft.Icons.SYSTEM_UPDATE),
                    ft.TextButton("How installing works", on_click=lambda e: app.show_install_help())], wrap=True),
        ], spacing=10)),
        T.card(ft.Column([
            T.h2("Backup"),
            T.muted("Save your statuses, notes, feelings and mood check-ins to a file (no Steam key inside). "
                    "Restoring only adds, it never deletes.", 14),
            ft.Row([T.soft_button("Save a backup", export_backup, ft.Icons.IOS_SHARE),
                    ft.TextButton("Restore", on_click=restore_backup)], wrap=True),
        ], spacing=10)),
        T.card(ft.Column([
            T.h2("Something not working?"),
            T.muted("Copies a short error log (no Steam key inside) that you can paste to whoever helps you.", 13),
            T.soft_button("Copy diagnostics", copy_diag, ft.Icons.BUG_REPORT_OUTLINED),
        ], spacing=10)),
        T.card(ft.Column([
            T.h2("Privacy"),
            T.muted("Everything stays on this phone. Your Steam key only goes to Steam. Mood check-ins never leave "
                    "the app.", 14),
        ], spacing=8)),
    ]
    return ft.ListView(c, spacing=14, padding=16, expand=True)
