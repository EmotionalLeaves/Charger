package com.emotionalleaves.gamelibrary.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

@androidx.compose.runtime.Immutable
data class GameView(
    val appid: Int,
    val name: String,
    val playtime: Int,          // minutes
    val lastPlayed: Long,       // unix seconds, 0 = never
    val root: String,
    val group: String,
    val status: String? = null,
    val firstSeen: Long = 0,
    val recent: Int = 0,        // minutes in the last two weeks
    val tags: List<String> = emptyList(),
    /** Which play setups suit it (see [Setup.flags]), from the store categories; [Setup.UNKNOWN] until they arrive. */
    val setup: Int = Setup.UNKNOWN,
) {
    val hours: Double get() = playtime / 60.0
}

object Logic {
    val STATUSES = listOf("Backlog", "Playing", "Finished", "Dropped", "Not for me")
    private val ACTIVE = setOf(null, "Backlog", "Playing")
    val MOODS = linkedMapOf("cozy" to "Cozy", "short" to "Short", "known" to "I already know", "new" to "New", "low" to "Feeling low")
    val MOOD_FACES = listOf("😞", "🙁", "😐", "🙂", "😄")

    private val COZY_GROUPS = setOf("Farming & Life Sims", "Puzzle & Platformers", "Arcade & Casual", "Idle & Incremental", "City/Colony & Management")
    private val COZY_TAGS = setOf("Cozy", "Relaxing", "Wholesome", "Cute", "Farming Sim", "Life Sim", "Family Friendly", "Colorful", "Casual", "Idler", "Building", "Nature")
    private val NOT_COZY = setOf("Horror", "Psychological Horror", "Survival Horror", "Gore", "Violent", "Difficult", "Souls-like", "PvP", "Competitive", "Military", "War", "Precision Platformer")
    private val SHORT_GROUPS = setOf("Arcade & Casual", "Roguelikes & Roguelites", "Puzzle & Platformers", "Idle & Incremental")
    private val SHORT_TAGS = setOf("Short", "Arcade", "Roguelike", "Roguelite", "Action Roguelike", "Score Attack", "Bullet Heaven", "Party Game", "Casual", "Puzzle", "Rhythm", "Card Game", "Idler", "Minigames", "Level Editor")
    private val NOT_SHORT = setOf("Open World", "Open World Survival Craft", "MMORPG", "Massively Multiplayer", "Story Rich", "Grand Strategy", "4X", "Colony Sim", "City Builder", "Automation")

    fun eligible(g: GameView) = g.root != Genres.ROOT_TOOLS && g.root != Genres.ROOT_DEMOS && g.status in ACTIVE

    fun isCozy(g: GameView): Boolean {
        val top = g.tags.take(8).toSet()
        if (top.any { it in NOT_COZY }) return false
        return g.group in COZY_GROUPS || top.count { it in COZY_TAGS } >= 2
    }

    /** How much better you tend to feel after each game (average mood after minus before, from 2+ check-ins). Set by the repo. */
    @Volatile var feelHints: Map<Int, Float> = emptyMap()

    /** 🌤️ Comfort games: the ones that have reliably lifted you when you started low (see [Feel.comfort]). Set by the repo. */
    @Volatile var comfortHints: Set<Int> = emptySet()

    /** Median minutes players spend per game (from SteamSpy), when known. Set by the repo; empty in tests. */
    @Volatile var lengthHints: Map<Int, Int> = emptyMap()
    /** Under 5 hours for most players counts as short; over 20 never does, whatever the tags say. */
    const val SHORT_MINUTES = 300
    const val LONG_MINUTES = 1200

    fun isShort(g: GameView): Boolean {
        lengthHints[g.appid]?.let { len -> if (len in 1..SHORT_MINUTES) return true; if (len >= LONG_MINUTES) return false }
        val top = g.tags.take(8).toSet()
        if (top.any { it in NOT_SHORT }) return false
        return g.group in SHORT_GROUPS || top.any { it in SHORT_TAGS }
    }

    fun moodFilter(games: List<GameView>, mood: String?): List<GameView> {
        val pool = games.filter(::eligible)
        return when (mood) {
            "cozy" -> pool.filter(::isCozy)
            "short" -> pool.filter(::isShort)
            "known" -> pool.filter { it.playtime >= 120 }
            "new" -> pool.filter { it.playtime < 30 }
            // A low day: something cozy, or a game that has lifted you before.
            "low" -> pool.filter { isCozy(it) || it.appid in comfortHints }
            else -> pool
        }
    }

    /** One gentle pick. Falls back to the whole backlog if a mood has no matches. */
    fun pick(games: List<GameView>, mood: String?, rng: Random = Random.Default, avoid: Set<Int> = emptySet()): GameView? {
        var pool = moodFilter(games, mood).ifEmpty { moodFilter(games, null) }
        if (avoid.isNotEmpty()) pool = pool.filter { it.appid !in avoid }.ifEmpty { pool }
        if (pool.isEmpty()) return null
        // Games you usually feel better after get a gentle nudge up (never a guarantee: variety still matters).
        val weights = pool.map { g -> 1.0 + (if (g.status == "Playing") 1.0 else 0.0) + (if (g.playtime in 1..599) 0.5 else 0.0) + (feelHints[g.appid]?.coerceIn(0f, 1f) ?: 0f) +
            (if (mood == "low" && g.appid in comfortHints) 1.5 else 0.0) }
        var r = rng.nextDouble() * weights.sum()
        for ((i, w) in weights.withIndex()) { r -= w; if (r <= 0) return pool[i] }
        return pool.last()
    }

    /** At most [limit] suggestions: continue, revisit, untouched. */
    fun rediscovery(games: List<GameView>, now: Long, limit: Int = 3): List<Pair<String, GameView>> {
        val day = Instant.ofEpochSecond(now).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val rng = Random(day)
        val pool = games.filter(::eligible)
        val revisit = pool.filter { it.playtime >= 600 && it.lastPlayed > 0 && now - it.lastPlayed > 60 * 86400 }
            .shuffled(rng).sortedByDescending { it.playtime }
        val untouched = pool.filter { it.playtime == 0 && (it.firstSeen == 0L || now - it.firstSeen > 14 * 86400) }.shuffled(rng)
        val out = ArrayList<Pair<String, GameView>>()
        pool.filter { it.recent > 0 || it.status == "Playing" }.maxByOrNull { it.lastPlayed }?.let { out += "continue" to it }
        for (g in revisit.take(2)) if (out.size < limit && out.none { it.second.appid == g.appid }) out += "revisit" to g
        for (g in untouched) { if (out.size >= limit) break; if (out.none { it.second.appid == g.appid }) out += "untouched" to g }
        return out.take(limit)
    }

    // ------------------------------------------------------------------ snapshots
    data class Snap(val appid: Int, val at: Long, val playtime: Int)

    fun snapshotRows(current: Map<Int, Int>, last: Map<Int, Int>): List<Pair<Int, Int>> =
        current.filter { (a, p) -> last[a] != p }.map { it.key to it.value }

    /**
     * Minutes played per game between [start] and [end]: each rise in playtime, seen at the later snapshot. The baseline is
     * the highest playtime seen so far, so a drop (another Steam account, a refund) and the way back up aren't play.
     */
    fun playedMinutesBetween(snaps: List<Snap>, start: Long, end: Long): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        val best = HashMap<Int, Int>()
        for (s in snaps.sortedWith(compareBy({ it.appid }, { it.at }))) {
            val p = best[s.appid]
            if (p != null && s.playtime > p && s.at in start until end) out[s.appid] = (out[s.appid] ?: 0) + s.playtime - p
            if (p == null || s.playtime > p) best[s.appid] = s.playtime
        }
        return out
    }

    fun weekBounds(now: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
        val d = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        val start = d.minusDays((d.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong()).atStartOfDay(zone).toEpochSecond()
        return start to start + 7 * 86400
    }

    fun dayStart(d: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long = d.atStartOfDay(zone).toEpochSecond()

    val CELEBRATIONS = listOf(
        "Nice, you played. That counts.", "A little session is still a session.", "Good on you for starting.",
        "That's one nice moment for today.", "You showed up for some fun.",
    )

    fun moodInsight(pairs: List<Pair<Int, Int>>): String? {
        if (pairs.size < 3) return null
        val up = pairs.count { it.second > it.first }
        val same = pairs.count { it.second == it.first }
        val n = pairs.size.toDouble()
        return when {
            up / n >= 0.5 -> "Sessions often ended a bit better than they started."
            (up + same) / n >= 0.6 -> "Most sessions left you feeling the same or a little better."
            else -> "Some sessions help more than others. That's normal. Cozy picks might be worth a try."
        }
    }

    fun ignoredReminders(enabledSince: Long, lastOpen: Long, now: Long, hour: Int, minute: Int, zone: ZoneId = ZoneId.systemDefault()): Int {
        if (enabledSince == 0L) return 0
        val start = maxOf(enabledSince, lastOpen)
        var d = Instant.ofEpochSecond(start).atZone(zone).toLocalDate()
        val end = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        var count = 0
        while (!d.isAfter(end)) {
            val fire = LocalDateTime.of(d.year, d.month, d.dayOfMonth, hour, minute).atZone(zone).toEpochSecond()
            if (fire in (start + 1)..now) count++
            d = d.plusDays(1)
        }
        return count
    }

    fun fmtHours(minutes: Int): String = when {
        minutes < 60 -> "$minutes min"
        minutes / 60.0 < 10 -> "%.1f h".format(minutes / 60.0)
        else -> "${Math.round(minutes / 60.0)} h"
    }

    fun stars(g: GameView): Int = when {
        g.status == "Finished" -> 3
        g.playtime >= 60 -> 2
        g.playtime > 0 -> 1
        else -> 0
    }

    fun pickReason(g: GameView, mood: String?, lastNote: String? = null): String { val len = lengthHints[g.appid] ?: 0; return when {
        mood == "low" && g.appid in comfortHints -> "It's often lifted you before 🌤️"
        !lastNote.isNullOrBlank() -> "Last time: $lastNote"
        (feelHints[g.appid] ?: 0f) >= 0.75f -> "You usually feel better after this one 🙂"
        g.recent > 0 -> "You've been playing this lately"
        g.playtime == 0 -> "Never played · +40 XP discovery bonus" + (if (len > 0) " · about ${fmtHours(len).replace(' ', '\u00A0')} for most" else "")
        mood == "cozy" -> "Cozy and low-key"
        mood == "low" -> "Something gentle for today"
        mood == "short" -> "Good for a short session"
        // Close to the usual finish line: worth saying so.
        len >= 120 && g.playtime in (len * 7 / 10) until len -> "You're ${g.playtime * 100 / len}% through a typical playthrough"
        g.playtime >= 600 -> "An old favourite · ${fmtHours(g.playtime)} played"
        else -> "${fmtHours(g.playtime)} played · worth another look"
    } }

    private val NON_WORD = Regex("[^a-z0-9' ]+")
    private fun norm(t: String) = t.lowercase().replace("™", "").replace("®", "").replace("’", "'").replace(NON_WORD, " ")

    /** Every word must appear in the name, genre or tags. Name matches rank first. */
    fun search(games: List<GameView>, query: String, limit: Int = 60): List<GameView> {
        val words = norm(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return games.mapNotNull { g ->
            val name = norm(g.name)
            val hay = "$name ${norm(g.group)} ${norm(g.tags.take(12).joinToString(" "))}"
            if (!words.all { it in hay }) null
            else Triple(if (name.startsWith(words[0])) 0 else if (words.all { it in name }) 1 else 2, g, g.name.lowercase())
        }.sortedWith(compareBy({ it.first }, { -it.second.playtime }, { it.third })).take(limit).map { it.second }
    }
}
