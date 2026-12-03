package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.YearStory
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Reads what "Your year in games" needs from the phone (no network): one query per table, nothing per game.
 * Call off the main thread. The story itself is worked out by [YearStory.build].
 */
fun loadYearStory(repo: Repo, year: Int, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): YearStory.Story {
    val db = repo.db
    val s = Logic.dayStart(LocalDate.of(year, 1, 1), zone)
    val e = Logic.dayStart(LocalDate.of(year + 1, 1, 1), zone)

    // Everything before the year's end: earlier snapshots are the baselines (and show how long a game sat untouched).
    val snaps = db.query("SELECT appid, taken_at, playtime_forever FROM snapshots WHERE taken_at < ? ORDER BY appid, taken_at", e) {
        Logic.Snap(it.getInt(0), it.getLong(1), it.getInt(2))
    }
    val sessions = db.query("SELECT appid, started_at, mood_before, mood_after, note FROM sessions WHERE started_at >= ? AND started_at < ?", s, e) {
        YearStory.Session(it.getInt(0), it.getLong(1), if (it.isNull(2)) null else it.getInt(2), if (it.isNull(3)) null else it.getInt(3), !it.getStringOrNull(4).isNullOrBlank())
    }
    // Unlock times are Steam's own, so achievements earned outside the app count too.
    val achs = repo.achievementsEarned(s, e).map { (a, ach) -> YearStory.Ach(a, ach.name, ach.at, ach.pct) }

    var achLogged = 0
    val comebacks = ArrayList<YearStory.Event>()
    val champions = ArrayList<YearStory.Event>()
    db.query("SELECT kind, appid, at, meta FROM activity WHERE at >= ? AND at < ? AND kind IN ('ach_unlock','comeback','showdown')", s, e) {
        Triple(it.getString(0), if (it.isNull(1)) null else it.getInt(1), it.getLong(2)) to it.getStringOrNull(3)
    }.forEach { (row, meta) ->
        val (kind, appid, at) = row
        when (kind) {
            "ach_unlock" -> achLogged += Regex("\"n\":(\\d+)").find(meta ?: "")?.groupValues?.get(1)?.toIntOrNull() ?: 1
            "comeback" -> if (appid != null) comebacks += YearStory.Event(appid, at)
            "showdown" -> if (appid != null) champions += YearStory.Event(appid, at)
        }
    }
    val badges = db.query("SELECT id, earned_at FROM badges WHERE earned_at >= ? AND earned_at < ?", s, e) { it.getString(0) to it.getLong(1) }
    val (cards, foils) = db.one("SELECT COUNT(*), COALESCE(SUM(foil),0) FROM cards WHERE first_at >= ? AND first_at < ?", s, e) { it.getInt(0) to it.getInt(1) } ?: (0 to 0)
    val packs = db.long("SELECT COUNT(*) FROM pack_log WHERE opened_at >= ? AND opened_at < ?", s, e).toInt()
    val (xpBefore, xpYear) = db.one("SELECT COALESCE(SUM(CASE WHEN at < ? THEN amount END),0), COALESCE(SUM(CASE WHEN at >= ? AND at < ? THEN amount END),0) FROM xp_events", s, s, e) {
        it.getInt(0) to it.getInt(1)
    } ?: (0 to 0)
    val finished = db.query("SELECT appid, status_changed FROM user_game WHERE status='Finished' AND status_changed >= ? AND status_changed < ?", s, e) {
        YearStory.Event(it.getInt(0), it.getLong(1))
    }
    val stars = repo.journey.stamps().mapNotNull { runCatching { YearMonth.parse(it.trim()) }.getOrNull() }
    val pet = if (db.bool("pet_hidden")) null else db.str("pet_name").ifEmpty { null }

    return YearStory.build(YearStory.Inputs(
        year, today, zone, repo.games.value, snaps, sessions, achs, achLogged, comebacks, badges, cards, foils, packs,
        xpBefore, xpYear, pet, stars, champions, finished,
    ))
}
