import json
import random
import time
from datetime import date, datetime
from pathlib import Path

import pytest

from gamelib import genres, logic, steam, sync, updater
from gamelib.db import DB, MIGRATIONS

FX = Path(__file__).parent / "fixtures"


def fx(name):
    return json.loads((FX / name).read_text())


# ------------------------------------------------------------ Steam parsing
def test_owned_games_parsing_skips_broken_rows():
    games = steam.parse_owned_games(fx("owned_games.json"))
    assert [g.appid for g in games] == [413150, 1145360, 730, 1091500]
    sv = games[0]
    assert sv.name == "Stardew Valley" and sv.playtime_forever == 2410 and sv.playtime_2weeks == 35
    assert sv.has_stats is True


def test_private_library_detected():
    assert steam.owned_games_hidden(fx("owned_private.json"))
    assert not steam.owned_games_hidden(fx("owned_games.json"))


def test_appdetails_parsing():
    d = steam.parse_appdetails(413150, fx("appdetails_stardew.json"))
    assert d.ok and d.type == "game" and not d.is_free
    assert "Simulation" in d.genres and "Online Co-op" in d.categories
    assert d.dlc == [123, 456]
    assert "<b>" not in d.short_description and "You've" in d.short_description
    assert not steam.parse_appdetails(999, fx("appdetails_fail.json")).ok


def test_steamspy_tags_sorted_by_votes():
    assert steam.parse_steamspy_tags(fx("steamspy_stardew.json"))[:2] == ["Farming Sim", "Life Sim"]


def test_achievements_parsing():
    a = steam.parse_achievements(fx("achievements_player.json"), fx("achievements_schema.json"))
    assert a["achieved"] == 2 and a["total"] == 4
    assert a["items"][0]["name"] == "Greenhorn"
    assert a["items"][3]["name"] == "Achievement_3"  # missing from schema: falls back to api name


# ------------------------------------------------------------ SteamID resolution
@pytest.mark.parametrize("text,expected", [
    ("https://steamcommunity.com/id/gabelogannewell/", ("vanity", "gabelogannewell")),
    ("steamcommunity.com/profiles/76561197960287930", ("id", "76561197960287930")),
    ("76561197960287930", ("id", "76561197960287930")),
    ("  my_name-1 ", ("vanity", "my_name-1")),
])
def test_parse_vanity_input(text, expected):
    assert steam.parse_vanity_input(text) == expected


def test_parse_vanity_input_rejects_junk():
    with pytest.raises(ValueError):
        steam.parse_vanity_input("")
    with pytest.raises(ValueError):
        steam.parse_vanity_input("hello there friend")


def test_resolve_vanity_response():
    assert steam.parse_resolve_vanity(fx("vanity_ok.json")) == "76561197960287930"
    assert steam.parse_resolve_vanity(fx("vanity_missing.json")) is None


class FakeResp:
    def __init__(self, status=200, data=None, headers=None, content=b""):
        self.status_code = status
        self._data = data
        self.headers = headers or {}
        self.content = content

    def json(self):
        return self._data


class FakeHttp:
    def __init__(self, responses):
        self.responses = list(responses)
        self.calls = []

    def get(self, url, params=None, headers=None):
        self.calls.append((url, dict(params or {}), dict(headers or {})))
        r = self.responses.pop(0)
        if isinstance(r, Exception):
            raise r
        return r


def test_resolve_uses_api_and_key_only_on_api_host():
    http = FakeHttp([FakeResp(200, fx("vanity_ok.json")), FakeResp(200, fx("appdetails_stardew.json"))])
    c = steam.SteamClient("ABCDEF0123456789ABCDEF0123456789", http=http)
    c.store_gap = 0
    assert c.resolve("https://steamcommunity.com/id/someone") == "76561197960287930"
    c.appdetails(413150)
    (u1, p1, _), (u2, p2, _) = http.calls
    assert "api.steampowered.com" in u1 and p1["key"]
    assert "store.steampowered.com" in u2 and "key" not in p2


def test_key_never_appears_in_errors():
    key = "ABCDEF0123456789ABCDEF0123456789"

    class Boom(Exception):
        pass
    http = FakeHttp([Boom(f"failed https://api.steampowered.com/x?key={key}&steamid=1")])
    c = steam.SteamClient(key, http=http)
    with pytest.raises(steam.SteamError) as e:
        c.owned_games_raw("1")
    assert key not in str(e.value)
    assert key not in steam._scrub(f"x key={key} y {key}")


def test_key_refused_for_other_hosts():
    c = steam.SteamClient("k", http=FakeHttp([]))
    with pytest.raises(steam.SteamError):
        c._get("https://evil.example/api", {}, with_key=True)


def test_bad_key_is_auth_error():
    c = steam.SteamClient("k", http=FakeHttp([FakeResp(403, {})]))
    with pytest.raises(steam.SteamError) as e:
        c.owned_games_raw("1")
    assert e.value.kind == "auth"


# ------------------------------------------------------------ genres
def test_stardew_is_farming():
    root, group = genres.classify("Stardew Valley", app_type="game", genres=["Indie", "Simulation", "RPG"],
                                  tags=["Farming Sim", "Life Sim", "Pixel Graphics", "RPG"])
    assert (root, group) == (genres.ROOT_GAMES, "Farming & Life Sims")


def test_roots():
    assert genres.root_for("Some Game Demo") == genres.ROOT_DEMOS
    assert genres.root_for("Aim Lab") == genres.ROOT_TOOLS
    assert genres.root_for("Wallpaper Engine") == genres.ROOT_TOOLS
    assert genres.root_for("Warframe", is_free=True) == genres.ROOT_FREE
    assert genres.tool_subgroup("Aim Lab") == "Aim Trainers"


def test_override_wins():
    assert genres.classify("Stardew Valley", tags=["Farming Sim"], override="RPGs")[1] == "RPGs"


def test_unknown_is_unsorted():
    assert genres.group_for() == genres.UNSORTED


def test_every_group_has_color():
    for g in genres.GROUP_NAMES:
        assert g in genres.COLORS


# ------------------------------------------------------------ picker
def gv(appid, group="RPGs", playtime=0, status=None, root=genres.ROOT_GAMES, last=0, first=0):
    return logic.GameView(appid, f"G{appid}", playtime, last, root, group, status, first)


def test_mood_filters():
    games = [gv(1, "Farming & Life Sims", 0), gv(2, "Arcade & Casual", 500), gv(3, "RPGs", 5000),
             gv(4, "Utilities", 0, root=genres.ROOT_TOOLS), gv(5, "RPGs", 0, status="Finished")]
    assert {g.appid for g in logic.mood_filter(games, "cozy")} == {1, 2}
    assert {g.appid for g in logic.mood_filter(games, "short")} == {2}
    assert {g.appid for g in logic.mood_filter(games, "known")} == {2, 3}
    assert {g.appid for g in logic.mood_filter(games, "new")} == {1}
    assert 4 not in {g.appid for g in logic.mood_filter(games, None)}
    assert 5 not in {g.appid for g in logic.mood_filter(games, None)}


def test_mood_tags():
    horror = logic.GameView(9, "H", 0, 0, genres.ROOT_GAMES, "Puzzle & Platformers", tags=("Horror", "Puzzle"))
    cozy = logic.GameView(8, "C", 0, 0, genres.ROOT_GAMES, "Simulation", tags=("Relaxing", "Cute", "Building"))
    epic = logic.GameView(7, "E", 0, 0, genres.ROOT_GAMES, "Arcade & Casual", tags=("Open World", "Casual"))
    assert not logic.is_cozy(horror) and logic.is_cozy(cozy)
    assert logic.is_short(horror) and not logic.is_short(epic)


def test_pick_falls_back_when_mood_empty():
    games = [gv(1, "Shooters", 500)]
    assert logic.pick(games, "cozy", rng=random.Random(1)).appid == 1


def test_pick_avoids_last_pick_when_possible():
    games = [gv(1), gv(2)]
    for seed in range(20):
        assert logic.pick(games, None, rng=random.Random(seed), avoid={1}).appid == 2
    assert logic.pick([], None) is None


def test_rediscovery_caps_at_three():
    now = int(time.time())
    games = [gv(i, playtime=3000, last=now - 200 * 86400) for i in range(5)] + [gv(10 + i) for i in range(5)]
    out = logic.rediscovery(games, now)
    assert len(out) == 3
    assert out[0][0] == "revisit"


# ------------------------------------------------------------ snapshots
def test_snapshot_rows_only_changes():
    assert sorted(logic.snapshot_rows({1: 10, 2: 20, 3: 0}, {1: 10, 2: 15})) == [(2, 20), (3, 0)]


def test_played_minutes_between():
    snaps = [(1, 100, 60), (1, 200, 90), (1, 300, 150), (2, 100, 0), (2, 250, 40)]
    assert logic.played_minutes_between(snaps, 150, 400) == {1: 90, 2: 40}
    assert logic.played_minutes_between(snaps, 250, 400) == {1: 60, 2: 40}
    assert logic.played_minutes_between(snaps, 0, 150) == {}


def test_play_days_counts_sessions_and_gains():
    d1 = int(datetime(2026, 3, 2, 12).timestamp())
    d2 = int(datetime(2026, 3, 4, 12).timestamp())
    snaps = [(1, d1 - 86400 * 3, 10), (1, d1, 30)]
    days = logic.play_days(snaps, [d2], d1 - 3600, d2 + 3600)
    assert days == {date(2026, 3, 2), date(2026, 3, 4)}


# ------------------------------------------------------------ goals
def test_goal_wording_never_negative():
    for target in (0, 1, 3, 5):
        for done in range(0, 7):
            msg = logic.goal_state(target, done).message.lower()
            for bad in ("miss", "fail", "behind", "only", "streak", "lost"):
                assert bad not in msg
    assert logic.goal_state(3, 3).met and not logic.goal_state(3, 2).met
    assert not logic.goal_state(0, 4).met


def test_week_bounds_start_monday():
    now = int(datetime(2026, 12, 3, 15).timestamp())  # Thursday
    start, end = logic.week_bounds(now)
    assert date.fromtimestamp(start) == date(2026, 11, 30) and end - start == 7 * 86400


def test_mood_insight():
    assert logic.mood_insight([(2, 3)]) is None
    assert "better" in logic.mood_insight([(2, 3), (3, 4), (3, 3)])
    assert logic.mood_insight([(4, 2), (4, 2), (4, 2)])


def test_ignored_reminders():
    base = int(datetime(2026, 3, 1, 8).timestamp())
    now = int(datetime(2026, 3, 4, 21).timestamp())
    assert logic.ignored_reminders(base, base, now, 19, 0) == 4
    assert logic.ignored_reminders(base, int(datetime(2026, 3, 4, 20).timestamp()), now, 19, 0) == 0
    assert logic.ignored_reminders(0, base, now, 19, 0) == 0


# ------------------------------------------------------------ DB + migrations
def test_migrations_fresh_and_idempotent(tmp_path):
    p = tmp_path / "a.db"
    db = DB(p)
    assert db.schema_version() == len(MIGRATIONS)
    db.set("x", {"a": 1})
    db.conn.close()
    db2 = DB(p)  # reopening must not wipe anything
    assert db2.get("x") == {"a": 1}
    assert db2.schema_version() == len(MIGRATIONS)


def test_migration_upgrade_keeps_data(tmp_path, monkeypatch):
    import gamelib.db as dbmod
    p = tmp_path / "b.db"
    monkeypatch.setattr(dbmod, "MIGRATIONS", MIGRATIONS[:1])
    db = DB(p)
    db.set("steam_key", "secret")
    db.conn.close()
    monkeypatch.setattr(dbmod, "MIGRATIONS", MIGRATIONS + ["CREATE TABLE extra (id INTEGER)"])
    db2 = DB(p)
    assert db2.schema_version() == len(MIGRATIONS) + 1
    assert db2.get("steam_key") == "secret"


def test_store_owned_and_snapshots(tmp_path):
    db = DB(tmp_path / "c.db")
    r = sync.store_owned(db, fx("owned_games.json"), now=1000)
    assert r.count == 4 and not r.hidden
    assert len(db.q("SELECT * FROM snapshots")) == 4
    raw = fx("owned_games.json")
    raw["response"]["games"][0]["playtime_forever"] = 2500
    sync.store_owned(db, raw, now=2000)
    assert len(db.q("SELECT * FROM snapshots")) == 5  # only Stardew changed
    assert logic.played_minutes_between(sync.snapshots(db), 1500, 3000) == {413150: 90}
    assert sync.store_owned(db, fx("owned_private.json")).hidden


def test_load_games_classifies(tmp_path):
    db = DB(tmp_path / "d.db")
    sync.store_owned(db, fx("owned_games.json"), now=1000)
    d = steam.parse_appdetails(413150, fx("appdetails_stardew.json"))
    sync.save_details(db, d, steam.parse_steamspy_tags(fx("steamspy_stardew.json")))
    games = {g.appid: g for g in sync.load_games(db)}
    assert games[413150].group == "Farming & Life Sims"
    assert games[730].group == genres.UNSORTED
    assert sync.dlc_total(db) == 2
    db.update_user_game(413150, group_override="RPGs")
    assert {g.appid: g for g in sync.load_games(db)}[413150].group == "RPGs"


def test_user_game_update_returns_previous_for_undo(tmp_path):
    db = DB(tmp_path / "e.db")
    before = db.update_user_game(5, status="Dropped")
    assert before["status"] is None
    assert db.user_game(5)["status"] == "Dropped"
    db.update_user_game(5, status=before["status"])
    assert db.user_game(5)["status"] is None


# ------------------------------------------------------------ updater
def test_version_compare():
    assert updater.is_newer("v1.2.0", "1.1.9")
    assert updater.is_newer("1.10", "1.9.9")
    assert not updater.is_newer("v1.0.0", "1.0.0")
    assert not updater.is_newer("latest", "1.0.0")


def test_asset_selection_public_vs_key():
    rel = fx("release_latest.json")
    url, auth, sha = updater.pick_asset(rel, None)
    assert url.startswith("https://github.com/") and url.endswith(".apk") and not auth and sha == "DEADBEEF"
    url, auth, _ = updater.pick_asset(rel, "tok")
    assert url == "https://api.github.com/repos/o/r/releases/assets/2" and auth


def test_parse_release_note_and_skips():
    u = updater.parse_release(fx("release_latest.json"), "1.0.0", None)
    assert u.version == "1.2.0" and u.note == "Shelves now scroll faster."
    assert updater.parse_release(fx("release_latest.json"), "1.2.0", None) is None
    pre = dict(fx("release_latest.json"), prerelease=True)
    assert updater.parse_release(pre, "1.0.0", None) is None


@pytest.mark.parametrize("url", [
    "https://objects.githubusercontent.com/x", "https://github.com/o/r", "http://api.github.com/x",
    "https://api.github.com.evil.com/x", "https://evil.com/?h=api.github.com",
])
def test_key_never_sent_off_api_host(url):
    assert "Authorization" not in updater.headers_for(url, "tok")


def test_key_sent_to_api_host():
    assert updater.headers_for("https://api.github.com/repos/o/r", "tok")["Authorization"] == "Bearer tok"


def test_download_drops_auth_on_redirect(tmp_path):
    import hashlib
    body = b"apk-bytes"
    upd = updater.Update("1.2.0", "", "https://api.github.com/repos/o/r/releases/assets/2", True,
                         hashlib.sha256(body).hexdigest(), "page")
    http = FakeHttp([FakeResp(302, headers={"location": "https://objects.githubusercontent.com/abc?sig=1"}),
                     FakeResp(200, content=body)])
    assert updater.download(upd, str(tmp_path / "a.apk"), http=http, token="tok")
    (u1, _, h1), (u2, _, h2) = http.calls
    assert h1["Authorization"] == "Bearer tok" and h1["Accept"] == "application/octet-stream"
    assert "Authorization" not in h2
    # wrong checksum is rejected
    bad = updater.Update("1.2.0", "", upd.download_url, True, "00", "page")
    http = FakeHttp([FakeResp(200, content=body)])
    assert not updater.download(bad, str(tmp_path / "b.apk"), http=http, token="tok")


def test_check_statuses():
    assert updater.check("1.0.0", http=FakeHttp([FakeResp(404, {})]), token="t")[0] == updater.UpdateStatus.NEEDS_PAGE
    assert updater.check("1.0.0", http=FakeHttp([OSError("offline")]))[0] == updater.UpdateStatus.OFFLINE
    st, u = updater.check("1.0.0", http=FakeHttp([FakeResp(200, fx("release_latest.json"))]), token=None)
    assert st == updater.UpdateStatus.OK and u.version == "1.2.0"


# ------------------------------------------------------------ real responses (probe, Dec 2026)
@pytest.mark.parametrize("appid,expected", [
    (1091500, (genres.ROOT_GAMES, "RPGs")),
    (730, (genres.ROOT_FREE, "Shooters")),
])
def test_real_store_data_classifies(appid, expected):
    d = steam.parse_appdetails(appid, fx(f"real_appdetails_{appid}.json"))
    t = steam.parse_steamspy_tags(fx(f"real_steamspy_{appid}.json"))
    assert d.ok and d.header_image.startswith("https://")
    assert genres.classify("x", app_type=d.type, is_free=d.is_free, genres=d.genres,
                           categories=d.categories, tags=t) == expected


def test_rediscovery_continue_first_and_no_duplicates():
    now = int(time.time())
    playing = gv(1, playtime=3000, status="Playing", last=now - 100 * 86400)
    recent = logic.GameView(2, "R", 300, now - 3600, genres.ROOT_GAMES, "RPGs", None, 0, recent=60)
    out = logic.rediscovery([playing, recent, gv(3)], now)
    assert out[0] == ("continue", recent)
    ids = [g.appid for _, g in out]
    assert len(ids) == len(set(ids)) <= 3


def test_gains_and_played_message(tmp_path):
    db = DB(tmp_path / "g.db")
    sync.store_owned(db, fx("owned_games.json"), now=1000)
    raw = fx("owned_games.json")
    raw["response"]["games"][1]["playtime_forever"] = 45
    r = sync.store_owned(db, raw, now=2000)
    assert r.gains == {1145360: 45}
    assert logic.played_message(r.gains, {1145360: "Hades"}) == "Nice, you played Hades since last time (45 min)."
    assert logic.played_message({1: 2}, {}) is None
    assert "and 1 other game" in logic.played_message({1: 30, 2: 10}, {1: "A"})


def test_real_library_sample_classifies():
    """Tags/genres captured from a real 187-game library (Dec 2026)."""
    wrong = []
    for r in fx("real_library_sample.json"):
        _, group = genres.classify(r["name"], app_type=r["type"], is_free=r["is_free"], genres=r["genres"],
                                   tags=r["tags"])
        if group != r["expected"]:
            wrong.append((r["name"], group, r["expected"]))
    assert not wrong


def test_store_items_parsing():
    names = steam.parse_tag_list(fx("real_taglist.json"))
    assert len(names) > 300 and names[19] == "Action"
    items = steam.parse_store_items(fx("real_store_items.json"), names)
    assert items[431960]["type"] == "software"
    assert items[730]["is_free"] and "FPS" in items[730]["tags"][:3]
    assert genres.root_for("Wallpaper Engine", app_type=items[431960]["type"]) == genres.ROOT_TOOLS
    assert genres.classify("Hades", app_type="game", tags=items[1145360]["tags"])[1] == "Roguelikes & Roguelites"


def test_tags_pass_batches(tmp_path):
    db = DB(tmp_path / "t.db")
    sync.store_owned(db, fx("owned_games.json"), now=1000)

    class C:
        calls = 0
        def tag_names(self):
            return {1: "Farming Sim", 2: "FPS"}
        def store_items(self, ids, names):
            C.calls += 1
            return {413150: {"tags": ["Farming Sim"], "type": "game", "is_free": False}}
    assert sync.tags_pass(db, C()) == 4 and C.calls == 1
    assert sync.pending_tags(db) == []
    g = {x.appid: x for x in sync.load_games(db)}
    assert g[413150].group == "Farming & Life Sims"


def test_backup_roundtrip_never_contains_key_and_merges(tmp_path):
    from gamelib import backup
    a = DB(tmp_path / "a.db")
    a.set("steam_key", "SECRETKEY")
    a.set("weekly_goal", 3)
    a.update_user_game(1, status="Finished", notes="loved it", feel=5)
    a.x("INSERT INTO sessions(appid,started_at,planned_min,mood_before,mood_after) VALUES(1,100,15,2,4)")
    raw = backup.export_bytes(a)
    assert b"SECRETKEY" not in raw and b"steam_key" not in raw
    b = DB(tmp_path / "b.db")
    b.update_user_game(1, notes="already here")
    games, sessions = backup.restore(b, json.loads(raw))
    assert sessions == 1 and b.user_game(1)["notes"] == "already here" and b.user_game(1)["status"] == "Finished"
    assert backup.restore(b, json.loads(raw))[1] == 0  # idempotent
    assert b.get("weekly_goal") == 3
    with pytest.raises(ValueError):
        backup.restore(b, {"format": "nope"})


def test_safety_wraps_handlers_and_scrubs(tmp_path, monkeypatch):
    import asyncio
    import flet as ft
    from gamelib import safety
    monkeypatch.setenv("FLET_APP_STORAGE_DATA", str(tmp_path))
    seen = []
    safety.install(lambda ex: seen.append(ex))

    def boom(e):
        raise RuntimeError("bad key=ABCDEF0123456789ABCDEF0123456789")
    b = ft.Button("x", on_click=boom)
    asyncio.run(b._trigger_event("click", None))
    assert seen and "ABCDEF0123456789ABCDEF0123456789" not in safety.read_log()
    assert "RuntimeError" in safety.read_log()


def test_backup_keeps_xp(tmp_path):
    from gamelib import backup, gamify
    a = DB(tmp_path / "x.db")
    gamify.award(a, "finished", "finished:1", label="Finished X")
    a.x("INSERT INTO badges(id, earned_at) VALUES('finisher', 5)")
    b = DB(tmp_path / "y.db")
    backup.restore(b, json.loads(backup.export_bytes(a)))
    backup.restore(b, json.loads(backup.export_bytes(a)))
    assert gamify.total_xp(b) == gamify.XP["finished"]
    assert b.one("SELECT COUNT(*) FROM badges")[0] == 1


def test_search_names_genres_tags():
    gs = [logic.GameView(1, "Hades™", 10, 0, genres.ROOT_GAMES, "Roguelikes & Roguelites", tags=("Action Roguelike",)),
          logic.GameView(2, "Stardew Valley", 0, 0, genres.ROOT_GAMES, "Farming & Life Sims", tags=("Cozy",)),
          logic.GameView(3, "Hades II", 0, 0, genres.ROOT_GAMES, "Roguelikes & Roguelites")]
    assert [g.appid for g in logic.search(gs, "hades")] == [1, 3]
    assert [g.appid for g in logic.search(gs, "cozy")] == [2]
    assert [g.appid for g in logic.search(gs, "roguelike hades ii")] == [3]
    assert logic.search(gs, "   ") == []
