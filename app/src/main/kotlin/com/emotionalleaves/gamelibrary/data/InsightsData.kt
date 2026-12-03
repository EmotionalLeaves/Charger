package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.Insights
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.YearStory
import java.time.LocalDate
import java.time.ZoneId

/**
 * Reads what "Insights" needs from the phone (no network): a handful of queries, nothing per game. Call off the main
 * thread. The dashboards (both ranges) are worked out by [Insights.build].
 */
fun loadInsights(repo: Repo, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Map<Insights.Range, Insights.Dashboard> {
    val db = repo.db
    val s = Logic.dayStart(Insights.loadStart(today), zone)
    val firstSync = db.one("SELECT MIN(taken_at) FROM snapshots") { if (it.isNull(0)) null else it.getLong(0) }
    // Everything since the start, and before it each game's highest playtime (when it first got there) as its baseline.
    val snaps = db.query(
        "SELECT appid, taken_at, playtime_forever FROM snapshots WHERE taken_at >= ? " +
            "UNION ALL SELECT p.appid, MIN(p.taken_at), p.playtime_forever FROM snapshots p " +
            "JOIN (SELECT appid, MAX(playtime_forever) AS top FROM snapshots WHERE taken_at < ? GROUP BY appid) b ON b.appid = p.appid AND p.playtime_forever = b.top " +
            "WHERE p.taken_at < ? GROUP BY p.appid ORDER BY 1, 2",
        s, s, s,
    ) { Logic.Snap(it.getInt(0), it.getLong(1), it.getInt(2)) }
    val syncBefore = db.one("SELECT MAX(taken_at) FROM snapshots WHERE taken_at < ?", s) { if (it.isNull(0)) null else it.getLong(0) }
    val sessions = db.query("SELECT appid, started_at, ended_at, planned_min FROM sessions WHERE started_at >= ?", s) {
        Insights.Session(it.getInt(0), it.getLong(1), if (it.isNull(2)) null else it.getLong(2), it.getInt(3))
    }
    val finished = ArrayList<YearStory.Event>()
    val discovered = ArrayList<YearStory.Event>()
    db.query("SELECT kind, appid, at FROM activity WHERE at >= ? AND appid IS NOT NULL AND kind IN ('finished','discovery')", s) {
        Triple(it.getString(0), it.getInt(1), it.getLong(2))
    }.forEach { (kind, appid, at) -> if (kind == "finished") finished += YearStory.Event(appid, at) else discovered += YearStory.Event(appid, at) }
    finished += db.query("SELECT appid, status_changed FROM user_game WHERE status='Finished' AND status_changed >= ?", s) {
        YearStory.Event(it.getInt(0), it.getLong(1))
    }
    val achs = repo.achievementsEarned(s, Long.MAX_VALUE).map { (a, ach) -> YearStory.Event(a, ach.at) }
    return Insights.build(Insights.Inputs(today, zone, repo.games.value, snaps, sessions, finished, discovered, achs, firstSync, syncBefore))
}
