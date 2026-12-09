package com.emotionalleaves.gamelibrary.domain

import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * 🌤️ What lifts you: a gentle mirror of how play tends to leave you feeling, worked out only from the faces you pick
 * before and after a session (1 😞 … 5 😄). Per game and per genre group: the average lift (after minus before) and
 * how often you felt better; which session lengths and times of day tend to feel best; and "comfort games", the ones
 * that have reliably lifted you when you started low.
 *
 * It never guesses from too little: nothing shows until [MIN_CHECKS] sessions have both faces, a game needs
 * [MIN_PER_GAME], and a length or time of day [MIN_PER_BUCKET]. Differences smaller than [TIE] are "about the same",
 * so no line is drawn from them. The words are plain and kind: no scores, no streaks, never "you should". Pure, so
 * it's unit-tested.
 */
object Feel {
    /** One session's check-in: [before] and [after] are 1..5, or null when that face wasn't picked. */
    data class Check(val appid: Int, val startedAt: Long, val endedAt: Long?, val plannedMin: Int, val before: Int?, val after: Int?)

    /** A game's name and genre group, for the words. */
    data class Info(val name: String, val group: String)

    /** Sessions with both faces before anything is said. */
    const val MIN_CHECKS = 8
    const val MIN_PER_GAME = 3
    const val MIN_PER_BUCKET = 3
    /** A group needs a few more, from more than one game (or it's just that game again). */
    const val MIN_PER_GROUP = 4
    /** A face this low or lower is a low start (😞 or 🙁). */
    const val LOW = 2
    /** Differences in average lift smaller than this are about the same. */
    const val TIE = 0.3
    /** A session longer than this was surely left running: its plan is used instead. */
    private const val MAX_REAL_MIN = 12 * 60

    enum class Length(val label: String, val phrase: String) {
        QUICK("under 20 min", "Quick sessions (under 20 min)"),
        SHORT("20–45 min", "Shorter sessions (20–45 min)"),
        MEDIUM("45–90 min", "Sessions of 45–90 min"),
        LONG("90+ min", "Long sessions (90+ min)");

        companion object {
            fun of(minutes: Int): Length = when { minutes < 20 -> QUICK; minutes < 45 -> SHORT; minutes < 90 -> MEDIUM; else -> LONG }
        }
    }

    enum class Daypart(val label: String, val plural: String) {
        MORNING("Morning", "mornings"), AFTERNOON("Afternoon", "afternoons"), EVENING("Evening", "evenings"), NIGHT("Late night", "late nights");

        companion object {
            fun of(hour: Int): Daypart = when (hour) { in 5..11 -> MORNING; in 12..16 -> AFTERNOON; in 17..21 -> EVENING; else -> NIGHT }
        }
    }

    /** How a set of sessions went: how many, the average lift and faces, and how often you felt better, the same or lower. */
    data class Stat(val n: Int, val lift: Double, val better: Int, val same: Int, val lower: Int, val before: Double, val after: Double) {
        val betterShare: Double get() = if (n == 0) 0.0 else better.toDouble() / n
    }

    data class GameFeel(
        val appid: Int, val name: String, val group: String, val stat: Stat,
        /** Sessions started low ([LOW] or lower), how many of those ended higher, and their average lift. */
        val lowStarts: Int, val lowLifted: Int, val lowLift: Double,
    )

    data class Bucket<K>(val key: K, val stat: Stat)

    /** One plain sentence for the top of the page. [appid]: the game it's about, if any. */
    data class Line(val emoji: String, val text: String, val appid: Int? = null)

    data class Report(
        /** Sessions with both faces. */
        val checks: Int,
        val enough: Boolean,
        val overall: Stat?,
        /** Games with at least [MIN_PER_GAME] check-ins, the biggest lift first. */
        val games: List<GameFeel>,
        val groups: List<Bucket<String>>,
        val lengths: List<Bucket<Length>>,
        val dayparts: List<Bucket<Daypart>>,
        val sweetSpot: Length?,
        /** The time of day that lifts you most, and the one it lifts you more than. */
        val bestTime: Pair<Daypart, Daypart>?,
        /** Games that have reliably lifted you on low days, most reliable first. */
        val comfort: List<GameFeel>,
        val lines: List<Line>,
    ) {
        companion object { val EMPTY = Report(0, false, null, emptyList(), emptyList(), emptyList(), emptyList(), null, null, emptyList(), emptyList()) }
    }

    /** Both faces picked (and real faces). */
    fun usable(c: Check): Boolean = c.before in 1..5 && c.after in 1..5

    /** How long the session really was: its end minus its start, or its plan when it never ended (or ran on for hours). */
    fun minutes(c: Check): Int {
        val end = c.endedAt
        if (end != null && end > c.startedAt) {
            val m = ((end - c.startedAt) / 60.0).roundToInt()
            if (m in 1..MAX_REAL_MIN) return m
        }
        return c.plannedMin.coerceAtLeast(1)
    }

    fun stat(list: List<Check>): Stat {
        val ok = list.filter(::usable)
        if (ok.isEmpty()) return Stat(0, 0.0, 0, 0, 0, 0.0, 0.0)
        val d = ok.map { it.after!! - it.before!! }
        return Stat(ok.size, d.average(), d.count { it > 0 }, d.count { it == 0 }, d.count { it < 0 },
            ok.map { it.before!!.toDouble() }.average(), ok.map { it.after!!.toDouble() }.average())
    }

    private fun gameFeel(appid: Int, list: List<Check>, info: Info?): GameFeel {
        val low = list.filter { it.before!! <= LOW }
        return GameFeel(appid, info?.name ?: "A game", info?.group ?: "", stat(list), low.size, low.count { it.after!! > it.before!! },
            if (low.isEmpty()) 0.0 else low.map { it.after!! - it.before!! }.average())
    }

    /** It has lifted you on low days, again and again: at least two low starts, two in three of them ending higher, by a face or more on average. */
    fun isComfort(g: GameFeel): Boolean = g.stat.n >= MIN_PER_GAME && g.lowStarts >= 2 && g.lowLifted * 3 >= g.lowStarts * 2 && g.lowLift >= 1.0

    /** How sure we are it's a comfort game: lifted more often (with a little caution for few low days), and by more. */
    fun comfortScore(g: GameFeel): Double = (g.lowLifted + 1.0) / (g.lowStarts + 2.0) * g.lowLift

    private val byBest: Comparator<GameFeel> = compareByDescending<GameFeel> { it.stat.lift }.thenByDescending { it.stat.betterShare }
        .thenByDescending { it.stat.n }.thenBy { it.name.lowercase() }.thenBy { it.appid }

    /** Comfort games from [checks], most reliable first (empty until there are [MIN_CHECKS] check-ins). */
    fun comfort(checks: List<Check>, info: Map<Int, Info> = emptyMap()): List<GameFeel> {
        val ok = checks.filter(::usable)
        if (ok.size < MIN_CHECKS) return emptyList()
        return ok.groupBy { it.appid }.map { (a, l) -> gameFeel(a, l, info[a]) }.filter(::isComfort)
            .sortedWith(compareByDescending<GameFeel> { comfortScore(it) }.thenByDescending { it.lowStarts }.thenBy { it.name.lowercase() }.thenBy { it.appid })
    }

    /** The best bucket, when it stands out from the next best by more than [TIE] and really lifts you; null on a tie. */
    private fun <K> standout(buckets: List<Bucket<K>>): Bucket<K>? {
        val ranked = buckets.filter { it.stat.n >= MIN_PER_BUCKET }.sortedByDescending { it.stat.lift }
        if (ranked.size < 2) return null
        val best = ranked[0]
        return best.takeIf { it.stat.lift > 0 && it.stat.lift - ranked[1].stat.lift >= TIE }
    }

    fun build(checks: List<Check>, info: Map<Int, Info>, zone: ZoneId = ZoneId.systemDefault()): Report {
        val ok = checks.filter(::usable)
        if (ok.size < MIN_CHECKS) return Report.EMPTY.copy(checks = ok.size)
        val overall = stat(ok)
        val byGame = ok.groupBy { it.appid }
        val all = byGame.map { (a, l) -> gameFeel(a, l, info[a]) }
        val games = all.filter { it.stat.n >= MIN_PER_GAME }.sortedWith(byBest)
        val groups = ok.filter { !info[it.appid]?.group.isNullOrBlank() }.groupBy { info.getValue(it.appid).group }
            .filter { (_, l) -> l.size >= MIN_PER_GROUP && l.map { it.appid }.toSet().size >= 2 }
            .map { (g, l) -> Bucket(g, stat(l)) }.sortedWith(compareByDescending<Bucket<String>> { it.stat.lift }.thenBy { it.key })
        val lengths = ok.groupBy { Length.of(minutes(it)) }.map { (k, l) -> Bucket(k, stat(l)) }.sortedBy { it.key.ordinal }
        val dayparts = ok.groupBy { Daypart.of(Instant.ofEpochSecond(it.startedAt).atZone(zone).hour) }.map { (k, l) -> Bucket(k, stat(l)) }.sortedBy { it.key.ordinal }
        val sweet = standout(lengths)?.key
        val times = dayparts.filter { it.stat.n >= MIN_PER_BUCKET }.sortedWith(compareByDescending<Bucket<Daypart>> { it.stat.lift }.thenBy { it.key.ordinal })
        val bestTime = if (times.size >= 2 && times.first().stat.lift > 0 && times.first().stat.lift - times.last().stat.lift >= TIE)
            times.first().key to times.last().key else null
        val comfort = all.filter(::isComfort)
            .sortedWith(compareByDescending<GameFeel> { comfortScore(it) }.thenByDescending { it.lowStarts }.thenBy { it.name.lowercase() }.thenBy { it.appid })

        val lines = ArrayList<Line>()
        when {
            overall.better * 2 >= overall.n -> lines += Line("🌤️", "Play left you feeling better ${overall.better} of ${overall.n} times")
            overall.same >= overall.lower -> lines += Line("🌿", "Play has mostly been a steady place: ${overall.same} of ${overall.n} times you felt about the same")
            else -> lines += Line("🌧️", "Some days play is just play. That's okay, and moods have lots of causes")
        }
        games.filter { it.stat.lift > 0 && it.stat.betterShare >= 0.6 }.take(2).forEachIndexed { i, g ->
            lines += Line("💛", if (i == 0) "${g.name} usually leaves you feeling better — ${g.stat.better} of ${g.stat.n} times"
                else "${g.name} often lifts you too — ${g.stat.better} of ${g.stat.n} times", g.appid)
        }
        sweet?.let { lines += Line("⏱️", "${it.phrase} tend to feel best") }
        bestTime?.let { (b, w) -> lines += Line(if (b == Daypart.MORNING) "🌅" else if (b == Daypart.AFTERNOON) "☀️" else "🌙",
            "${b.plural.replaceFirstChar { it.uppercase() }} lift you more than ${w.plural}") }
        groups.firstOrNull()?.takeIf { it.stat.lift > 0 && it.stat.betterShare >= 0.6 && (groups.size == 1 || it.stat.lift - groups[1].stat.lift >= TIE) }?.let {
            lines += Line("🧺", "${it.key} tend to feel good — you felt better after ${it.stat.better} of ${it.stat.n}")
        }
        return Report(ok.size, true, overall, games, groups, lengths, dayparts, sweet, bestTime, comfort, lines)
    }

    /** "Lifted you 3 of 4 times you started low". */
    fun comfortLine(g: GameFeel): String = "Lifted you ${g.lowLifted} of ${g.lowStarts} times you started low"
}
