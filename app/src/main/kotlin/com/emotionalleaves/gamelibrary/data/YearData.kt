package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.YearStory
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Reads what "Your year in games" needs from the phone (no network): a handful of queries, nothing per game.
 * Call off the main thread. The story itself is worked out by [YearStory.build]. [year] null opens on the default year
 * ([YearStory.storyYear], or the first year with history if that's later).
 */
fun loadYearStory(repo: Repo, year: Int? = null, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): YearStory.Story {
    val db = repo.db
    fun yearOf(at: Long) = Instant.ofEpochSecond(at).atZone(zone).year
    // When the history begins and ends: which years there are to look at.
    val span = db.one("SELECT MIN(taken_at), MAX(taken_at) FROM snapshots") { if (it.isNull(0)) null else it.getLong(0) to it.getLong(1) }
    val firstYear = span?.let { yearOf(it.first) }
    val y = year ?: YearStory.storyYear(today).let { if (firstYear != null && it < firstYear) minOf(firstYear, today.year) else it }
    val years = if (span == null) listOf(y) else (minOf(firstYear!!, y)..maxOf(minOf(yearOf(span.second), today.year), y)).toList()
    val s = Logic.dayStart(LocalDate.of(y, 1, 1), zone)
    val e = Logic.dayStart(LocalDate.of(y + 1, 1, 1), zone)

    // The year's snapshots and the first sync after it (play late in December may only show up then). Before the year,
    // each game's highest playtime is its baseline, with when it first got there (how long a game sat untouched).
    val next = db.one("SELECT MIN(taken_at) FROM snapshots WHERE taken_at >= ?", e) { if (it.isNull(0)) null else it.getLong(0) }
    val snaps = db.query(
        "SELECT appid, taken_at, playtime_forever FROM snapshots WHERE taken_at >= ? AND taken_at <= ? " +
            "UNION ALL SELECT p.appid, MIN(p.taken_at), p.playtime_forever FROM snapshots p " +
            "JOIN (SELECT appid, MAX(playtime_forever) AS top FROM snapshots WHERE taken_at < ? GROUP BY appid) b ON b.appid = p.appid AND p.playtime_forever = b.top " +
            "WHERE p.taken_at < ? GROUP BY p.appid ORDER BY 1, 2",
        s, next ?: (e - 1), s, s,
    ) { Logic.Snap(it.getInt(0), it.getLong(1), it.getInt(2)) }
    val syncBefore = db.one("SELECT MAX(taken_at) FROM snapshots WHERE taken_at < ?", s) { if (it.isNull(0)) null else it.getLong(0) }
    val sessions = db.query("SELECT appid, started_at, mood_before, mood_after, note FROM sessions WHERE started_at >= ? AND started_at < ?", s, e) {
        YearStory.Session(it.getInt(0), it.getLong(1), if (it.isNull(2)) null else it.getInt(2), if (it.isNull(3)) null else it.getInt(3), !it.getStringOrNull(4).isNullOrBlank())
    }
    // Unlock times are Steam's own, so achievements earned outside the app count too.
    val achs = repo.achievementsEarned(s, e).map { (a, ach) -> YearStory.Ach(a, ach.name, ach.at, ach.pct) }

    var achLogged = 0
    val comebacks = ArrayList<YearStory.Event>()
    val champions = ArrayList<YearStory.Event>()
    val finished = ArrayList<YearStory.Event>()
    db.query("SELECT kind, appid, at, meta FROM activity WHERE at >= ? AND at < ? AND kind IN ('ach_unlock','comeback','showdown','finished')", s, e) {
        Triple(it.getString(0), if (it.isNull(1)) null else it.getInt(1), it.getLong(2)) to it.getStringOrNull(3)
    }.forEach { (row, meta) ->
        val (kind, appid, at) = row
        when (kind) {
            "ach_unlock" -> achLogged += Regex("\"n\":(\\d+)").find(meta ?: "")?.groupValues?.get(1)?.toIntOrNull() ?: 1
            "comeback" -> if (appid != null) comebacks += YearStory.Event(appid, at)
            "showdown" -> if (appid != null) champions += YearStory.Event(appid, at)
            // Marked finished this year, even if it's since been set back to Playing.
            "finished" -> if (appid != null) finished += YearStory.Event(appid, at)
        }
    }
    val badges = db.query("SELECT id, earned_at FROM badges WHERE earned_at >= ? AND earned_at < ?", s, e) { it.getString(0) to it.getLong(1) }
    val (cards, foils) = db.one("SELECT COUNT(*), COALESCE(SUM(foil),0) FROM cards WHERE first_at >= ? AND first_at < ?", s, e) { it.getInt(0) to it.getInt(1) } ?: (0 to 0)
    val packs = db.long("SELECT COUNT(*) FROM pack_log WHERE opened_at >= ? AND opened_at < ?", s, e).toInt()
    val (xpBefore, xpYear) = db.one("SELECT COALESCE(SUM(CASE WHEN at < ? THEN amount END),0), COALESCE(SUM(CASE WHEN at >= ? AND at < ? THEN amount END),0) FROM xp_events", s, s, e) {
        it.getInt(0) to it.getInt(1)
    } ?: (0 to 0)
    finished += db.query("SELECT appid, status_changed FROM user_game WHERE status='Finished' AND status_changed >= ? AND status_changed < ?", s, e) {
        YearStory.Event(it.getInt(0), it.getLong(1))
    }
    val stars = repo.journey.stamps().mapNotNull { runCatching { YearMonth.parse(it.trim()) }.getOrNull() }
    val pet = if (db.bool("pet_hidden")) null else db.str("pet_name").ifEmpty { null }

    return YearStory.build(YearStory.Inputs(
        y, today, zone, repo.games.value, snaps, sessions, achs, achLogged, comebacks, badges, cards, foils, packs,
        xpBefore, xpYear, pet, stars, champions, finished, firstSync = span?.first, syncBeforeYear = syncBefore,
    )).copy(years = years)
}
