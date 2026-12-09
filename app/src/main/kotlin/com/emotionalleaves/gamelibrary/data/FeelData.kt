package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.Feel
import com.emotionalleaves.gamelibrary.domain.Logic
import java.time.ZoneId

/** Every session with both faces picked. One small query; call off the main thread. */
fun feelChecks(db: Db): List<Feel.Check> =
    db.query("SELECT appid, started_at, ended_at, planned_min, mood_before, mood_after FROM sessions WHERE mood_before IS NOT NULL AND mood_after IS NOT NULL") {
        Feel.Check(it.getInt(0), it.getLong(1), if (it.isNull(2)) null else it.getLong(2), it.getInt(3), it.getInt(4), it.getInt(5))
    }

/**
 * What "🌤️ What lifts you" shows, worked out by [Feel.build] from your own check-ins (no network). Also refreshes the
 * comfort games Today and Ask lean on a little on low days. Call off the main thread.
 */
fun loadFeel(repo: Repo, zone: ZoneId = ZoneId.systemDefault()): Feel.Report {
    val info = repo.gameMap().mapValues { (_, g) -> Feel.Info(g.name, g.group) }
    return Feel.build(feelChecks(repo.db), info, zone).also { r -> Logic.comfortHints = r.comfort.map { it.appid }.toSet() }
}
