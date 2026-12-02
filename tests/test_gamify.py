import json
import time
from datetime import date, timedelta
from pathlib import Path

from gamelib import gamify, genres, progress, sync
from gamelib.db import DB
from gamelib.logic import GameView

FX = Path(__file__).parent / "fixtures"


def test_levels_monotonic_and_first_level_quick():
    prev = 0
    for lvl in range(2, 60):
        t = gamify.level_threshold(lvl)
        assert t > prev
        prev = t
    assert gamify.level_for(0).level == 1
    assert gamify.level_for(100).level == 2
    l = gamify.level_for(150)
    assert l.level == 2 and 0 < l.frac < 1 and l.title


def test_award_once_per_ref_and_organize_cap(tmp_path):
    db = DB(tmp_path / "a.db")
    assert gamify.award(db, "session_done", "s:1") == 30
    assert gamify.award(db, "session_done", "s:1") == 0
    got = sum(gamify.award(db, "organize", f"o:{i}") for i in range(20))
    assert got == gamify.ORGANIZE_DAILY_CAP
    assert gamify.total_xp(db) == 30 + gamify.ORGANIZE_DAILY_CAP


def test_daily_quests_stable_per_day_and_rotate():
    d = date(2026, 12, 1)
    a, b = gamify.daily_quests(d), gamify.daily_quests(d)
    assert a == b and len(a) == 3 and a[0].id == "any_session"
    days = {tuple(q.id for q in gamify.daily_quests(d + timedelta(days=i))) for i in range(7)}
    assert len(days) > 1


def gv(appid, group="RPGs", playtime=0, tags=()):
    return GameView(appid, f"G{appid}", playtime, 0, genres.ROOT_GAMES, group, tags=tags)


def test_session_completes_quest_and_first_badge(tmp_path):
    db = DB(tmp_path / "b.db")
    games = {1: gv(1, "Farming & Life Sims", tags=("Cozy", "Relaxing"))}
    r1 = progress.record(db, games, "session_start", appid=1, meta={"minutes": 15})
    assert r1.xp == 20 and not r1.quests  # quests wait for a tap to claim
    st = next(s for s in progress.quest_states(db, games) if s.quest.id == "any_session")
    assert st.done and not st.claimed
    rc = progress.claim(db, games, st)
    assert rc.xp == st.quest.xp and rc.quests
    assert progress.claim(db, games, st).xp == 0
    assert next(s for s in progress.quest_states(db, games) if s.quest.id == "any_session").claimed
    r2 = progress.record(db, games, "session_done", appid=1)
    assert any(b.id == "first_steps" for b in r2.badges)
    # nothing is counted twice
    r3 = progress.evaluate(db, games)
    assert r3.xp == 0 and not r3.badges and not r3.quests
    assert gamify.total_xp(db) > 100 and r2.level_after >= 2


def test_level_badges_unlock(tmp_path):
    db = DB(tmp_path / "c.db")
    gamify.award(db, "finished", "big", amount=gamify.level_threshold(10))
    r = progress.evaluate(db, {})
    ids = {b.id for b in r.badges}
    assert {"level5", "level10"} <= ids


def test_sync_detects_discoveries_and_comebacks(tmp_path):
    db = DB(tmp_path / "d.db")
    raw = json.loads((FX / "owned_games.json").read_text())
    sync.store_owned(db, raw, now=1000)
    raw["response"]["games"][1]["playtime_forever"] = 30         # Hades: first time
    raw["response"]["games"][3]["playtime_forever"] = 90         # Cyberpunk: played again
    raw["response"]["games"][3]["rtime_last_played"] = 1600000000 + 100 * 86400
    r = sync.store_owned(db, raw, now=2000)
    assert r.discoveries == [1145360]
    assert r.comebacks == [1091500]


def test_genre_discovery():
    games = [gv(1, "RPGs", 10), gv(2, "RPGs", 0), gv(3, "Shooters", 0)]
    assert progress.genre_discovery(games)[0] == ("RPGs", 1, 2)


def test_next_badge_and_recap(tmp_path):
    db = DB(tmp_path / "e.db")
    games = {1: gv(1)}
    progress.record(db, games, "discovery", appid=1, ref="discovery:1")
    b, have, goal = progress.next_badge(db, games)
    assert goal >= have >= 0
    monday = date(2026, 12, 7)
    last_week = int(time.mktime((monday - timedelta(days=3)).timetuple()))
    gamify.award(db, "finished", "f:old", at=last_week)
    r = progress.week_recap(db, monday)
    assert r and r["xp"] >= 100
    assert progress.week_recap(db, monday + timedelta(days=14)) is None


def test_swap_quest_once_per_day(tmp_path):
    db = DB(tmp_path / "s.db")
    d = date.today()
    first = [s.quest.id for s in progress.quest_states(db, {}, d) if not s.weekly]
    target = first[1]
    assert progress.swap_quest(db, target, d)
    after = [s.quest.id for s in progress.quest_states(db, {}, d) if not s.weekly]
    assert target not in after and len(after) == 3
    assert not progress.swap_quest(db, after[1], d)
    assert not progress.can_swap(db, d)
