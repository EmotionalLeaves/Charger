"""First-run setup: Steam API key + profile, with phone-friendly steps."""
from __future__ import annotations

import asyncio

import flet as ft

from .. import sync
from ..steam import SteamClient, SteamError
from . import theme as T

KEY_STEPS = ("1. Tap “Get my key” and sign in to Steam.\n"
             "2. Domain name: type anything, for example localhost.\n"
             "3. Tick the agreement and tap Register.\n"
             "4. Long-press the Key, copy it, and paste it below.")
PROFILE_STEPS = ("In the Steam app: tap your picture → your profile → ⋯ or Share → Copy link.\n"
                 "Or type your custom profile name.")
PRIVACY_STEPS = ("Steam can't see your games yet. That's a privacy setting:\n"
                 "1. Steam app → tap your picture → Profile → Edit profile.\n"
                 "2. Open Privacy settings.\n"
                 "3. Set “Game details” to Public.\n"
                 "4. Come back here and tap Continue again.")


def build_setup(app, editing: bool = False) -> ft.Control:
    key = ft.TextField(label="Steam Web API key", password=True, can_reveal_password=True,
                       value=app.db.get("steam_key", "") if editing else "", border_radius=14, filled=True,
                       fill_color=T.CARD, text_size=16)
    profile = ft.TextField(label="Profile link or custom name", value=app.db.get("profile_input", "") if editing else "",
                           border_radius=14, filled=True, fill_color=T.CARD, text_size=16)
    msg = ft.Text("", color=T.WARM, size=15)
    privacy = T.card(ft.Column([T.h2("One quick setting"), T.muted(PRIVACY_STEPS, 15)], spacing=8),
                     color=T.CARD_HI)
    privacy.visible = False
    busy = ft.ProgressRing(visible=False, width=24, height=24)

    async def get_key(e):
        await app.open_url("https://steamcommunity.com/dev/apikey")

    async def go(e):
        msg.value = ""
        privacy.visible = False
        k = (key.value or "").strip()
        p = (profile.value or "").strip()
        if not k or not p:
            msg.value = "Both boxes are needed. Take your time."
            app.page.update()
            return
        busy.visible = True
        app.page.update()
        client = SteamClient(k)
        try:
            steamid = await asyncio.to_thread(client.resolve, p)
            raw = await asyncio.to_thread(client.owned_games_raw, steamid)
            summary = await asyncio.to_thread(client.player_summary, steamid)
        except ValueError:
            msg.value = "That doesn't look like a profile link or name. Try copying the link from Steam."
        except SteamError as err:
            msg.value = {
                "auth": "Steam didn't accept that key. Check it's copied fully.",
                "offline": "Couldn't reach Steam. Check your connection and try again.",
                "notfound": "Couldn't find that profile. Try pasting the full profile link.",
            }.get(err.kind, str(err))
        else:
            app.db.set("steam_key", k)
            app.db.set("key_problem", False)
            app.db.set("steamid", steamid)
            app.db.set("profile_input", p)
            app.db.set("persona", summary.get("personaname", ""))
            app.db.set("avatar", summary.get("avatarfull", ""))
            app.client = client
            app.steamid = steamid
            app.persona = summary.get("personaname", "")
            res = sync.store_owned(app.db, raw)
            if res.hidden:
                privacy.visible = True
            else:
                app.reload_games()
                app.show_shell()
                app.toast(f"Found {res.count} games. Sorting them onto shelves now.")
                app.page.run_task(app.enrich_loop)
                if app.db.get("onboarded"):
                    app.welcome_bonus()
                else:
                    app.show_onboarding(after=app.welcome_bonus)
                return
        busy.visible = False
        app.page.update()

    controls = [
        T.h1("Let's find your games", 26),
        T.muted("Two things from Steam, once. They stay on this phone and only ever go to Steam.", 15),
        T.card(ft.Column([T.h2("1 · Your Steam API key"), T.muted(KEY_STEPS, 15),
                          T.soft_button("Get my key", get_key, ft.Icons.OPEN_IN_NEW), key], spacing=12)),
        T.card(ft.Column([T.h2("2 · Your Steam profile"), T.muted(PROFILE_STEPS, 15), profile], spacing=12)),
        privacy,
        msg,
        ft.Row([T.primary_button("Continue", go, expand=True), busy], spacing=12),
    ]
    if editing:
        controls.append(T.soft_button("Cancel", lambda e: app.show_shell()))
    return ft.ListView(controls, spacing=16, padding=20, expand=True)
