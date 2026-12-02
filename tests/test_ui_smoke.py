"""Build every screen against a fake page, to catch bad control arguments before the APK build."""
import json
from pathlib import Path

import flet as ft
import pytest

FX = Path(__file__).parent / "fixtures"


class FakePage:
    def __init__(self):
        self.views = [ft.View(route="/")]
        self.dialogs = []
        self.tasks = []
        self.data = None

    def update(self, *a):
        pass

    def show_dialog(self, d):
        self.dialogs.append(d)

    def pop_dialog(self):
        return self.dialogs.pop() if self.dialogs else None

    def run_task(self, fn, *a, **k):
        self.tasks.append((fn, a, k))

    def add(self, *c):
        self.views[0].controls.extend(c)


@pytest.fixture
def app(tmp_path, monkeypatch):
    monkeypatch.setenv("FLET_APP_STORAGE_DATA", str(tmp_path))
    from gamelib import steam, sync
    from gamelib.app import App
    page = FakePage()
    a = App(page)
    a.db.set("steam_key", "k")
    a.db.set("steamid", "1")
    a.steamid = "1"
    a.persona = "Jade"
    sync.store_owned(a.db, json.loads((FX / "owned_games.json").read_text()), now=1000)
    d = steam.parse_appdetails(413150, json.loads((FX / "appdetails_stardew.json").read_text()))
    sync.save_details(a.db, d, ["Farming Sim"])
    a.start()
    return a


def test_shell_and_tabs(app):
    assert app.library is not None and app.today is not None
    for tab in range(4):
        app.tab = tab
        app._show_tab()


def test_library_modes(app):
    for mode in ("map", "web", "shelf"):
        app.library.mode = mode
        app.library._render_body()
    app.library._toggle("g:Games:Farming & Life Sims")
    app.library.query = "star"
    app.library._render_body()


def test_detail_views(app):
    app.open_game(413150)
    app.open_group(None, None)
    app.open_group("Games", "Farming & Life Sims")   # double tap on the same kind of screen: ignored
    app.start_pick(None)
    app._last_push = 0
    app.start_pick("cozy")
    assert len(app.page.views) == 5


def test_session_flow_screens(app):
    from gamelib.ui.session import Session
    s = Session(app, None, 413150)
    s.started = 1
    s.show_timer()
    s.show_after(True)


def test_setup_screen(app):
    app.show_setup(editing=True)


def test_update_banner(app):
    from gamelib import updater
    app._show_update(updater.Update("9.9.9", "note", "https://x/y.apk", False, None, "p"))
    app._show_page_banner()
    app.show_install_help()


def test_celebrate_and_toast(app):
    app.celebrate("t", "x")
    app.toast("hi", undo=lambda: None)


def _pack(obj):
    import msgpack
    from flet.controls.base_control import BaseControl
    from flet.messaging.protocol import configure_encode_object_for_msgpack
    return msgpack.packb(obj, default=configure_encode_object_for_msgpack(BaseControl))


def test_everything_serializes(app):
    for tab in range(4):
        app.tab = tab
        app._show_tab()
        _pack(app.page.views[0])
    for mode in ("map", "web", "shelf"):
        app.library.mode = mode
        app.library._render_body()
        _pack(app.library.root)
    app.open_game(413150)
    app.open_group(None, None)
    app.start_pick("cozy")
    for v in app.page.views:
        _pack(v)
    for d in app.page.dialogs:
        _pack(d)
    app.show_setup(editing=True)
    _pack(app.page.views[0])


def test_auto_update_falls_back_to_browser_off_android(app):
    import asyncio
    from gamelib import updater
    upd = updater.Update("9.9.9", "note", "https://x/y.apk", False, None, "p")
    asyncio.run(app._auto_update(upd, manual=False))
    assert app.update_banner.visible
    _pack(app.update_banner)


def test_ready_banner(app, tmp_path):
    from gamelib import updater
    upd = updater.Update("9.9.9", "note", "https://x/y.apk", False, None, "p")
    app._show_ready(upd, str(tmp_path / "a.apk"), auto=True)
    _pack(app.update_banner)
    app.tab = 3
    app._show_tab()
    _pack(app.body)


def test_spin_lands_on_a_game(app, monkeypatch):
    import asyncio
    from gamelib.ui import session, fx
    monkeypatch.setattr(session, "SPIN_SECONDS", 0)

    async def no_burst(self, page):
        return None
    monkeypatch.setattr(fx.Confetti, "burst", no_burst)
    s = session.Session(app, None, None)
    _pack(s.content)
    asyncio.run(s.spin())
    assert s.game is not None
    _pack(s.content)
    s.show_after(True)
    _pack(s.content)


def test_rewards_ui(app):
    from gamelib import gamify, progress
    r = progress.Rewards(xp=50, quests=[gamify.DAILY_POOL[0]], badges=[gamify.BADGES[0]], level_before=1, level_after=2)
    app.reward(r)
    for d in app.page.dialogs:
        _pack(d)
    app.tab = 2
    app._show_tab()
    _pack(app.body)
