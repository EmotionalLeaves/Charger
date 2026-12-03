package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Everything the "Your week" story shows, for one Monday-to-Monday week. Hours come from Steam's playtime at each
 * sync (so play outside the app counts); the rest from the app's own logs. Worked out once, off the main thread.
 */
data class WeekStory(
    /** The Monday the week starts on. */
    val start: LocalDate,
    /** True for "this week so far" (the week isn't over yet). */
    val current: Boolean,
    /** Minutes played this week, and in the week before (up to the same point, for a week still going). */
    val minutes: Int,
    val prevMinutes: Int,
    /** Minutes per day, Monday first (always seven entries). */
    val days: List<Int>,
    /** Games played this week with their minutes, most first. */
    val games: List<Pair<GameView, Int>>,
    /** Sessions started from the app, how many games they were in, and mood check-ins. */
    val sessions: Int,
    val sessionGames: Int,
    val moodChecks: Int,
    /** Average change in mood from before to after a session (null without any before-and-after pairs). */
    val moodLift: Double?,
    val packs: Int,
    val cardsPulled: Int,
    val newCards: Int,
    val draws: Int,
    val xp: Int,
    val levelBefore: Gamify.Level,
    val levelAfter: Gamify.Level,
    /** Achievements earned, and the game you earned the most in. */
    val achievements: Int,
    val achTop: GameView?,
    /** One game to suggest for next week, with a short reason. */
    val next: GameView?,
    val nextWhy: String,
) {
    val end: LocalDate get() = start.plusDays(7)
    val top: Pair<GameView, Int>? get() = games.firstOrNull()
    val playDays: Int get() = days.count { it > 0 }
    /** Nothing at all happened (nothing to tell except "a restful week"). */
    val quiet: Boolean get() = minutes == 0 && sessions == 0 && xp == 0 && packs == 0 && achievements == 0 && draws == 0
    val levelsGained: Int get() = levelAfter.level - levelBefore.level

    /** Always kind: more, less or none, every week is a good week. */
    fun hoursLine(): String = when {
        minutes == 0 -> "A restful week 🌙"
        prevMinutes == 0 -> "You came back to play. Lovely to see."
        minutes >= prevMinutes * 1.1 -> "That's ${Logic.fmtHours(minutes - prevMinutes)} more than ${if (current) "this time " else ""}last week ✨"
        minutes * 1.1 >= prevMinutes -> "Steady as ever, right in step with last week."
        else -> "A gentler week than last. Balance is good 🌿"
    }

    fun hoursSub(): String = when {
        minutes == 0 -> "Rest is part of play too. Your games will be right here."
        playDays >= 5 -> "You played on $playDays days. What a rhythm."
        playDays > 1 -> "Spread over $playDays days."
        else -> "Every minute of it counted."
    }

    /** What your companion has to say about the week. */
    fun petLine(name: String): String = when {
        quiet -> "$name curled up for a cosy, quiet week. Ready whenever you are."
        sessions >= 3 -> "$name loved every one of your $sessions sessions together 💜"
        minutes >= 600 -> "$name is buzzing after ${Logic.fmtHours(minutes)} of adventures!"
        levelsGained > 0 -> "$name grew a little with you this week ✨"
        else -> "$name had a lovely week hanging out with you."
    }

    companion object {
        /** The Monday of the week [d] falls in. */
        fun monday(d: LocalDate): LocalDate = d.minusDays((d.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())

        /** The most recent week that's over. */
        fun lastCompleted(today: LocalDate): LocalDate = monday(today).minusWeeks(1)

        private fun achN(meta: String?): Int = meta?.let {
            runCatching { ((Json.parseToJsonElement(it) as JsonObject)["n"] as? JsonPrimitive)?.intOrNull }.getOrNull()
        } ?: 1

        fun of(repo: Repo, weekStart: LocalDate, now: Long = ProgressStore.now(), zone: ZoneId = ZoneId.systemDefault()): WeekStory {
            val db = repo.db
            val mon = monday(weekStart)
            val s = Logic.dayStart(mon, zone)
            val e = Logic.dayStart(mon.plusDays(7), zone)
            val current = now in s until e
            val ps = Logic.dayStart(mon.minusDays(7), zone)
            // A week still going is compared with the same stretch of last week, so Wednesday isn't measured against a whole week.
            val pe = if (current) minOf(s, ps + (now - s)) else s
            val gm = repo.gameMap()

            // Play from Steam's playtime snapshots: each rise between two syncs is play at the later one (the first is a baseline).
            val perGame = HashMap<Int, Int>()
            val days = IntArray(7)
            var prev = 0
            var prevApp = -1
            var prevPlay = 0
            db.query("SELECT appid, taken_at, playtime_forever FROM snapshots WHERE taken_at < ? ORDER BY appid, taken_at", e) {
                Triple(it.getInt(0), it.getLong(1), it.getInt(2))
            }.forEach { (a, at, p) ->
                if (a != prevApp) { prevApp = a; prevPlay = p; return@forEach }
                // The highest playtime seen is the baseline: a drop (another account) and the way back up aren't play.
                val d = p - prevPlay; prevPlay = maxOf(prevPlay, p)
                if (d <= 0) return@forEach
                if (at in s until e) {
                    perGame[a] = (perGame[a] ?: 0) + d
                    val i = (Instant.ofEpochSecond(at).atZone(zone).toLocalDate().toEpochDay() - mon.toEpochDay()).toInt()
                    if (i in 0..6) days[i] = (days[i] + d).coerceAtMost(24 * 60)
                } else if (at in ps until pe) prev += d
            }
            val minutes = days.sum()
            val games = perGame.entries.mapNotNull { (a, m) -> gm[a]?.let { it to m } }.sortedByDescending { it.second }

            data class Sess(val appid: Int, val before: Int?, val after: Int?)
            val sess = db.query("SELECT appid, mood_before, mood_after FROM sessions WHERE started_at >= ? AND started_at < ?", s, e) {
                Sess(it.getInt(0), if (it.isNull(1)) null else it.getInt(1), if (it.isNull(2)) null else it.getInt(2))
            }
            val pairs = sess.filter { it.before != null && it.after != null }
            val moodLift = if (pairs.isEmpty()) null else pairs.map { it.after!! - it.before!! }.average()

            val packRows = db.query("SELECT cards FROM pack_log WHERE opened_at >= ? AND opened_at < ?", s, e) { it.getStringOrNull(0) ?: "" }
            val newCards = db.long("SELECT COUNT(*) FROM cards WHERE first_at >= ? AND first_at < ?", s, e).toInt()
            val draws = db.long("SELECT COUNT(*) FROM activity WHERE kind='daily_draw' AND at >= ? AND at < ?", s, e).toInt()

            val xpBefore = db.long("SELECT COALESCE(SUM(amount),0) FROM xp_events WHERE at < ?", s).toInt()
            val xp = db.long("SELECT COALESCE(SUM(amount),0) FROM xp_events WHERE at >= ? AND at < ?", s, e).toInt()

            val ach = db.query("SELECT appid, meta FROM activity WHERE kind='ach_unlock' AND at >= ? AND at < ?", s, e) {
                (if (it.isNull(0)) null else it.getInt(0)) to achN(it.getStringOrNull(1))
            }
            val achTop = ach.filter { it.first != null }.groupBy { it.first!! }.mapValues { (_, v) -> v.sumOf { it.second } }
                .maxByOrNull { it.value }?.key?.let { gm[it] }

            val (next, why) = suggest(repo, games, mon)
            return WeekStory(
                mon, current, minutes, prev, days.toList(), games,
                sess.size, sess.map { it.appid }.distinct().size, sess.sumOf { (if (it.before != null) 1 else 0) + (if (it.after != null) 1 else 0) }, moodLift,
                packRows.size, packRows.sumOf { r -> r.split(',').count { it.isNotBlank() } }, newCards, draws,
                xp, Gamify.levelFor(xpBefore), Gamify.levelFor(xpBefore + xp),
                ach.sumOf { it.second }, achTop, next, why,
            )
        }

        /** Keep going with this week's favourite if it's still on the go; else your Up next; else something gentle. */
        private fun suggest(repo: Repo, games: List<Pair<GameView, Int>>, mon: LocalDate): Pair<GameView?, String> {
            val snoozed = repo.snoozed()
            fun ok(g: GameView) = Logic.eligible(g) && g.appid !in snoozed
            games.firstOrNull { ok(it.first) }?.let { return it.first to "Keep the good thing going." }
            val gm = repo.gameMap()
            repo.db.intList("up_next").firstNotNullOfOrNull { gm[it]?.takeIf(::ok) }?.let { return it to "It's on your Up next list." }
            val pool = repo.games.value.filter(::ok)
            pool.filter { it.status == "Playing" }.maxByOrNull { it.lastPlayed }?.let { return it to "You're in the middle of it." }
            // Steady for the whole week, so the suggestion doesn't change every time the story opens.
            return Logic.pick(pool, "cozy", kotlin.random.Random(mon.toEpochDay()))?.let { it to "Something cosy to ease in." }
                ?: (pool.firstOrNull() to "Fifteen minutes is plenty.")
        }
    }
}
