"""Per-game page: status, feel rating, notes, playtime, achievements, DLC, group override."""
from __future__ import annotations

import asyncio
import json
import time
from datetime import datetime

import flet as ft

from .. import genres, logic, steam, sync
from ..logic import STATUSES, fmt_hours
from . import fx
from . import theme as T

# A short queue: three is enough to choose from without it becoming another list to manage.
UP_NEXT_MAX = 3

STATUS_NOTES = {
    "Dropped": "Totally fine. Not every game has to be finished.",
    "Not for me": "Good to know. Fewer choices next time.",
    "Finished": "",
    "Playing": "",
    "Backlog": "",
}


def build_game_view(app, appid: int) -> ft.View:
    g = app.game(appid)
    name = g.name if g else f"App {appid}"
    col = ft.Column(spacing=16)
    view = app.detail_view(name, [ft.ListView([col], padding=16, expand=True)], route=f"/game/{appid}")
    ach_box = ft.Column([T.muted("Checking achievements…", 14)], spacing=6)
    dlc_box = ft.Column(spacing=4)

    def render():
        ug = app.db.user_game(appid)
        det = sync.details(app.db, appid)
        row = app.db.one("SELECT * FROM games WHERE appid=?", (appid,))
        status = ug.get("status") or "Backlog"
        group = g.group if g else genres.UNSORTED

        def set_status(s):
            before = app.db.update_user_game(appid, status=s)
            app.reload_games()
            render()
            note = STATUS_NOTES.get(s, "")

            def undo():
                app.db.update_user_game(appid, status=before.get("status"))
                app.reload_games()
                render()
                app.page.update()
            if s == "Finished" and before.get("status") != "Finished":
                app.record("finished", appid=appid, ref=f"finished:{appid}", label=f"Finished {name}")
                app.celebrate("You finished it! 🏁", f"{name} is done. That's a really nice thing to have done.")
            else:
                app.toast(note or f"Marked as {s}.", undo=undo)
                app.record("organize", appid=appid, ref=f"organize:{appid}:{s}", label="Sorted your library")
            app.page.update()

        def set_feel(v):
            app.db.update_user_game(appid, feel=None if ug.get("feel") == v else v)
            app.record("organize", appid=appid, ref=f"feel:{appid}", label="Rated how a game felt")
            render()
            app.page.update()

        def save_notes(e):
            app.db.update_user_game(appid, notes=notes.value or "")

        async def play(e):
            app.start_pick(appid=appid)

        async def open_steam(e):
            await app.launch_game(appid)

        async def store(e):
            await app.open_url(steam.store_url(appid))

        notes = ft.TextField(value=ug.get("notes") or "", multiline=True, min_lines=2, max_lines=6, filled=True,
                             fill_color=T.CARD, border_radius=14, hint_text="Notes for future you",
                             on_blur=save_notes, on_change=save_notes)
        last = row["rtime_last_played"] if row else 0
        facts = [("Played", fmt_hours(row["playtime_forever"]) if row and row["playtime_forever"] else "Not yet"),
                 ("Last played", datetime.fromtimestamp(last).strftime("%-d %b %Y") if last else "—")]
        if row and row["playtime_2weeks"]:
            facts.append(("Last 2 weeks", fmt_hours(row["playtime_2weeks"])))

        status_chips = ft.Row([T.chip(s, selected=s == status, on_click=lambda e, s=s: set_status(s))
                               for s in STATUSES], wrap=True, spacing=8, run_spacing=8)
        feel = ft.Row([ft.Container(ft.Text(f, size=28), padding=6, border_radius=12, ink=True,
                                    bgcolor=ft.Colors.with_opacity(0.35, T.ACCENT) if ug.get("feel") == i + 1 else None,
                                    on_click=lambda e, v=i + 1: set_feel(v))
                       for i, f in enumerate(logic.MOOD_FACES)], alignment=ft.MainAxisAlignment.SPACE_BETWEEN)
        color = genres.COLORS.get(group, T.ACCENT)
        hero = ft.Container(ft.Stack([
            T.breathe(ft.Container(T.header_img(appid, name, 1000, 210, 0), left=0, top=0, right=0, bottom=0)),
            ft.Container(left=0, right=0, top=0, bottom=0,
                         gradient=ft.LinearGradient(begin=ft.Alignment.TOP_CENTER, end=ft.Alignment.BOTTOM_CENTER,
                                                    colors=["#00000000", "#ee0d0a22"])),
            ft.Container(ft.Row([T.dot(color, 8), ft.Text(group, size=12, color=T.TEXT)], spacing=6, tight=True),
                         left=12, top=12, bgcolor=ft.Colors.with_opacity(0.55, "#000000"), border_radius=12,
                         padding=ft.Padding.symmetric(horizontal=10, vertical=4), on_click=lambda e: pick_group(),
                         tooltip="Tap to move it to another genre"),
            ft.Container(ft.Text(name, size=24, weight=ft.FontWeight.W_900, font_family=T.F_BLACK, color=T.TEXT, max_lines=2),
                         left=14, right=14, bottom=12),
        ], height=210), border_radius=20, clip_behavior=ft.ClipBehavior.ANTI_ALIAS,
            border=ft.Border.all(1.5, ft.Colors.with_opacity(0.7, color)), shadow=T.glow(color, 0.35))

        def stat(k, v):
            return ft.Container(ft.Column([T.muted(k, 11), ft.Text(v, color=T.TEXT, size=16, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD)],
                                          spacing=2), expand=True, padding=12, border_radius=16, bgcolor=T.CARD)
        up_next = list(app.db.get("up_next", []) or [])
        pinned = appid in up_next

        def toggle_pin(e):
            lst = list(app.db.get("up_next", []) or [])
            if appid in lst:
                lst.remove(appid)
                app.toast("Unpinned.")
            else:
                lst = ([appid] + lst)[:UP_NEXT_MAX]
                app.toast("Pinned. It'll be your pick on Today.")
            app.db.set("up_next", lst)
            if app.today:
                app.today.pick_id = None
            render()
            app.page.update()

        last_note = app.db.one("SELECT note, started_at FROM sessions WHERE appid=? AND note IS NOT NULL "
                               "ORDER BY started_at DESC LIMIT 1", (appid,))
        col.controls = [
            hero,
            *([T.card(ft.Row([ft.Text("📌", size=18), T.muted(f"Last time: {last_note[0]}", 14, expand=True)],
                             spacing=10), padding=12)] if last_note else []),
            ft.Row([stat(k, v) for k, v in facts], spacing=10),
            T.primary_button(f"Play for {int(app.db.get('session_minutes', 15) or 15)} minutes", play,
                             ft.Icons.PLAY_ARROW_ROUNDED),
            ft.Row([T.soft_button("Open in Steam", open_steam, ft.Icons.SPORTS_ESPORTS, expand=True),
                    T.soft_button("Store page", store, ft.Icons.STOREFRONT, expand=True)], spacing=10),
            T.soft_button("Unpin from Up next" if pinned else "Pin to Up next (shows on Today)", toggle_pin,
                          ft.Icons.PUSH_PIN if pinned else ft.Icons.PUSH_PIN_OUTLINED),
            ft.Row([T.h2("Where is it for you?"), ft.Container(expand=True), T.muted("Finished = +100 XP", 12)]),
            status_chips,
            T.h2("How did it feel?"), feel,
            T.h2("Achievements"), ach_box,
            T.h2("Notes"), notes,
        ]
        if det.get("short_description"):
            col.controls.append(T.muted(det["short_description"], 14))
        similar = sorted([x for x in app.games if x.group == group and x.appid != appid and x.root == (g.root if g else x.root)],
                         key=lambda x: (x.playtime == 0, -x.playtime))[:8]
        if similar:
            col.controls += [T.h2(f"More {group} in your library"),
                             ft.ListView([fx.cover_card(x, 96, 144, lambda e, a=x.appid: app.open_game(a)) for x in similar],
                                         horizontal=True, height=172, spacing=10)]
        if det.get("dlc"):
            col.controls += [T.h2(f"Available DLC ({len(det['dlc'])})"),
                             T.muted("Steam doesn't share which DLC you own, so this is what exists for the game.", 13),
                             dlc_box]

    def pick_group():
        def choose(gname):
            before = app.db.user_game(appid).get("group_override")
            app.db.update_user_game(appid, group_override=gname)
            app.page.pop_dialog()
            app.reload_games()
            nonlocal g
            g = app.game(appid)
            render()

            def undo():
                app.db.update_user_game(appid, group_override=before)
                app.reload_games()
                nonlocal g
                g = app.game(appid)
                render()
                app.page.update()
            app.toast(f"Moved to {gname or 'its automatic group'}.", undo=undo)
            if app.library:
                app.library.refresh()
            app.page.update()
        options = [ft.ListTile(title=ft.Text("Automatic", color=T.TEXT), on_click=lambda e: choose(None))]
        options += [ft.ListTile(leading=T.dot(genres.COLORS[n]), title=ft.Text(n, color=T.TEXT),
                                on_click=lambda e, n=n: choose(n)) for n in genres.GROUP_NAMES]
        options += [ft.ListTile(title=ft.Text(r, color=T.TEXT), on_click=lambda e, r=r: choose(r))
                    for r in genres.ROOTS[1:]]
        app.page.show_dialog(ft.AlertDialog(title=ft.Text("Move to…", color=T.TEXT), bgcolor=T.CARD,
                                            content=ft.Column(options, scroll=ft.ScrollMode.AUTO, height=420, tight=True)))

    async def load_extras():
        # achievements (lazy + cached)
        try:
            ach, milestone = await asyncio.to_thread(sync.refresh_achievements, app.db, app.client, app.steamid, appid)
        except Exception:
            ach, milestone = sync.cached_achievements(app.db, appid), None
        if ach and ach["total"]:
            pct = ach["achieved"] / ach["total"]
            items = json.loads(ach.get("detail") or "[]")
            # Recently unlocked first, then a few still to get (greyed), as small icons.
            got = sorted([i for i in items if i.get("achieved")], key=lambda i: -i.get("at", 0))[:8]
            todo = [i for i in items if not i.get("achieved")][:4]
            icons = [ft.Container(ft.Image(src=i["icon"], width=44, height=44, border_radius=8, cache_width=88,
                                           error_content=ft.Icon(ft.Icons.EMOJI_EVENTS, color=T.SOFT)),
                                  tooltip=i["name"], opacity=1 if i.get("achieved") else 0.45)
                     for i in got + todo if i.get("icon")]
            ach_box.controls = [ft.Row([ft.Container(fx.xp_bar(pct, 10), expand=True),
                                        ft.Text(f"{round(pct * 100)}%", color=T.TEXT, weight=ft.FontWeight.BOLD, font_family=T.F_BOLD)]),
                                T.muted(f"{ach['achieved']} of {ach['total']} unlocked", 13)]
            if icons:
                ach_box.controls.append(ft.Row(icons, wrap=True, spacing=8, run_spacing=8))
        else:
            ach_box.controls = [T.muted("No achievements to show for this one.", 14)]
        app.page.update()
        if milestone:
            app.record("milestone", appid=appid, ref=f"milestone:{appid}:{milestone}",
                       label=f"{milestone}% achievements in {name}")
            app.celebrate(f"{milestone}% of achievements", f"You've reached {milestone}% in {name}. Lovely.")
        # DLC names (lazy, gentle)
        det = sync.details(app.db, appid)
        ids = det.get("dlc", [])[:12]
        known = {r[0]: r[1] for r in app.db.q(
            f"SELECT appid, name FROM dlc_names WHERE appid IN ({','.join('?' * len(ids))})", ids)} if ids else {}
        for d in ids:
            if d not in known:
                try:
                    dd = await asyncio.to_thread(_dlc_name, app, d)
                except Exception:
                    break
                if dd:
                    app.db.x("INSERT OR REPLACE INTO dlc_names(appid,parent,name) VALUES(?,?,?)", (d, appid, dd))
                    known[d] = dd
        dlc_box.controls = [ft.Text(f"• {known[d]}", color=T.TEXT, size=14) for d in ids if d in known]
        if len(det.get("dlc", [])) > len(ids):
            dlc_box.controls.append(T.muted(f"…and {len(det['dlc']) - len(ids)} more on the store page.", 13))
        app.page.update()

    render()
    app.page.run_task(load_extras)
    return view


def _dlc_name(app, dlc_appid: int) -> str | None:
    app.client._store_wait()
    data = app.client._get(f"https://{steam.STORE_HOST}/api/appdetails",
                           {"appids": dlc_appid, "filters": "basic"}, with_key=False)
    entry = (data or {}).get(str(dlc_appid)) or {}
    return (entry.get("data") or {}).get("name") if entry.get("success") else None
