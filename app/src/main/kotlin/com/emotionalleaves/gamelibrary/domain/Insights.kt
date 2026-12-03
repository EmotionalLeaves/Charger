package com.emotionalleaves.gamelibrary.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * "Insights": a living dashboard of how you play, worked out from plain inputs (so it's unit-tested; the database reading
 * is in data/InsightsData.kt). Hours come from Steam's playtime at each sync, spread fairly over the time between syncs
 * exactly like "Your year" ([YearStory]): never more than the time that passed, never more than that time for all games
 * together, the first snapshot of a game is a baseline, a drop (another account, a refund) and the way back up aren't play,
 * and a whole library turning up at once is an import, not play.
 *
 * Nothing here is a score: no streaks, no "you only…", nothing about games you haven't played. Missing facts are left out.
 */
object Insights {
    // ------------------------------------------------------------------ ranges

    /** How far back the dashboard looks. Three months shows weeks (a closer look); twelve shows months. */
    enum class Range(val months: Int, val label: String, val weeks: Int) {
        Quarter(3, "3 months", 13), Year(12, "12 months", 53);
    }

    /** The three spans of the "Top games" chart. */
    enum class TopSpan(val label: String) { Month("30 days"), ThisYear("This year"), AllTime("All time") }

    /** "When you play" only means something with a few sessions to go on. */
    const val CLOCK_MIN_SESSIONS = YearStory.RHYTHM_MIN_SESSIONS

    /** A timed session longer than this was left running (the phone went to sleep): it's cut to this. */
    const val SESSION_CAP_MIN = 12 * 60

    /** How many genre groups get a band of their own (the rest are "Other"). */
    const val RIVER_GROUPS = 5

    const val OTHER = "Other"

    /** The first day of the [range]'s play calendar: the Monday [Range.weeks] weeks back (so the grid is whole weeks). */
    fun calendarStart(today: LocalDate, range: Range): LocalDate = monday(today).minusWeeks(range.weeks - 1L)

    /** The first month of the [range]'s monthly charts. */
    fun firstMonth(today: LocalDate, range: Range): YearMonth = YearMonth.from(today).minusMonths(range.months - 1L)

    /** The earliest day anything needs: the twelve-month calendar, the twelve months, or January 1st (for "This year"). */
    fun loadStart(today: LocalDate): LocalDate =
        minOf(calendarStart(today, Range.Year), firstMonth(today, Range.Year).atDay(1), LocalDate.of(today.year, 1, 1), today.minusDays(29))

    fun monday(d: LocalDate): LocalDate = d.minusDays((d.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())

    // ------------------------------------------------------------------ inputs

    /** A session timed in the app: when it started and ended (null: still running or never stopped; [planned] stands in). */
    data class Session(val appid: Int, val start: Long, val end: Long? = null, val planned: Int = 15)

    data class Inputs(
        val today: LocalDate,
        val zone: ZoneId,
        val games: List<GameView>,
        /**
         * Playtime snapshots, any order: everything from [loadStart] on, plus each game's highest playtime before it (as
         * [YearStory.Inputs.snaps] does), with [firstSync] and [syncBefore] given.
         */
        val snaps: List<Logic.Snap>,
        val sessions: List<Session> = emptyList(),
        /** Games marked finished (activity log and status changes; a game counts once, the first time). */
        val finished: List<YearStory.Event> = emptyList(),
        /** "New discovery" events (a never-played game started from the app). */
        val discovered: List<YearStory.Event> = emptyList(),
        /** Achievement unlock times (Steam's own). */
        val achievements: List<YearStory.Event> = emptyList(),
        /** When the history began (the very first sync); null works it out from [snaps]. */
        val firstSync: Long? = null,
        /** The last sync before [loadStart], for any game; null works it out from [snaps]. */
        val syncBefore: Long? = null,
    )

    // ------------------------------------------------------------------ outputs

    /** One headline number. [value] is already formatted; [label] says what it is. */
    data class Tile(val emoji: String, val value: String, val label: String)

    /** The play calendar: minutes on each day from [start] (a Monday) to [today], and when the history begins. */
    data class Calendar(val start: LocalDate, val today: LocalDate, val minutes: IntArray, val historyStart: LocalDate?) {
        val days: Int get() = minutes.size
        fun minutesOn(d: LocalDate): Int = (d.toEpochDay() - start.toEpochDay()).toInt().let { if (it in minutes.indices) minutes[it] else 0 }
        /** Before the history began nobody knows: those days are blank, not empty. */
        fun tracked(d: LocalDate): Boolean = historyStart != null && !d.isBefore(historyStart)
        /** The four colour steps' upper bounds (minutes), from your own days (so a light player's calendar isn't all pale). */
        val levels: IntArray by lazy {
            val v = minutes.filter { it > 0 }.sorted()
            fun q(f: Double) = v[((v.size - 1) * f).toInt()]
            if (v.isEmpty()) intArrayOf(1, 2, 3, 4) else intArrayOf(q(0.25), q(0.5), q(0.75), v.last())
        }
        /** 0 (none) to 4 (your biggest days). */
        fun level(m: Int): Int { if (m <= 0) return 0; val l = levels; return when { m >= l[3] -> 4; m <= l[0] -> 1; m <= l[1] -> 2; m <= l[2] -> 3; else -> 4 } }
        val playDays: Int get() = minutes.count { it > 0 }
        val total: Int get() = minutes.sum()
        val busiest: Pair<LocalDate, Int>? get() = minutes.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.let { start.plusDays(it.index.toLong()) to it.value }
        override fun equals(other: Any?) = other is Calendar && other.start == start && other.today == today && other.minutes.contentEquals(minutes) && other.historyStart == historyStart
        override fun hashCode() = start.hashCode() * 31 + minutes.contentHashCode()
    }

    /** What you played on one day (approximate: spread between syncs), with timed sessions and achievements. */
    data class Day(val date: LocalDate, val games: List<Pair<GameView, Int>>, val sessions: Int, val sessionMinutes: Int, val achievements: Int, val tracked: Boolean) {
        val minutes: Int get() = games.sumOf { it.second }
    }

    /** Hours per genre group per bucket (months, or weeks for three months), [groups] biggest first with "Other" last. */
    data class River(val buckets: List<LocalDate>, val weekly: Boolean, val groups: List<String>, val minutes: List<IntArray>) {
        val total: Int get() = minutes.sumOf { it.sum() }
        fun groupTotal(g: Int): Int = minutes[g].sum()
        fun bucketTotal(i: Int): Int = minutes.sumOf { it[i] }
        /** The bucket with the most of group [g]. */
        fun peak(g: Int): Int? = minutes[g].withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.index
    }

    data class FlowMonth(val month: YearMonth, val added: Int, val started: Int, val finished: Int)

    data class Flow(val months: List<FlowMonth>) {
        val added: Int get() = months.sumOf { it.added }
        val started: Int get() = months.sumOf { it.started }
        val finished: Int get() = months.sumOf { it.finished }
        val empty: Boolean get() = added == 0 && started == 0 && finished == 0

        /** Always kind: arrivals are exciting, finishes are lovely, and a quiet stretch is fine. Never "only". */
        fun line(): String {
            if (empty) return "A calm stretch: nothing new in or out, and that's perfectly fine 🌿"
            val bits = listOfNotNull(
                pl(added, "new arrival", "new arrivals").takeIf { added > 0 },
                pl(started, "game started", "games started").takeIf { started > 0 },
                pl(finished, "game finished", "games finished").takeIf { finished > 0 },
            )
            val joined = if (bits.size <= 2) bits.joinToString(" and ") else bits.dropLast(1).joinToString(", ") + " and " + bits.last()
            val end = when {
                finished > 0 -> " — nice ✨"
                started > 0 -> ". Fresh adventures 🌱"
                else -> ". Plenty to look forward to 🎁"
            }
            return joined.replaceFirstChar { it.uppercase() } + end
        }
    }

    /** When you play, from sessions timed in the app: minutes per hour of the day and sessions per weekday (Monday first). */
    data class Clock(val sessions: Int, val hours: IntArray, val weekdays: IntArray) {
        val peakHour: Int? get() = hours.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.index
        val timeOfDay: YearStory.TimeOfDay? get() = if (hours.all { it == 0 }) null else
            YearStory.TimeOfDay.entries.maxByOrNull { t -> hours.withIndex().filter { YearStory.TimeOfDay.of(it.index) == t }.sumOf { it.value } }
        val favouriteDay: DayOfWeek? get() = weekdays.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.let { DayOfWeek.of(it.index + 1) }
        fun line(): String {
            val t = timeOfDay ?: return ""
            val d = favouriteDay
            return if (d != null && weekdays.count { it == weekdays[d.value - 1] } == 1) "Mostly ${t.short}, and ${dayName(d)}s are a favourite." else "You mostly play ${t.label}."
        }
        override fun equals(other: Any?) = other is Clock && other.sessions == sessions && other.hours.contentEquals(hours) && other.weekdays.contentEquals(weekdays)
        override fun hashCode() = sessions * 31 + hours.contentHashCode()
    }

    data class Dashboard(
        val range: Range,
        val today: LocalDate,
        val tiles: List<Tile>,
        val calendar: Calendar,
        /** What you played on each day of the calendar with play, sessions or achievements. */
        val days: Map<LocalDate, Day>,
        val river: River,
        val flow: Flow,
        /** Null with fewer than [CLOCK_MIN_SESSIONS] sessions in the range ([sessions] says how many there were). */
        val clock: Clock?,
        val sessions: Int,
        val top: Map<TopSpan, List<Pair<GameView, Int>>>,
    ) {
        fun day(d: LocalDate): Day = days[d] ?: Day(d, emptyList(), 0, 0, 0, calendar.tracked(d))
    }

    // ------------------------------------------------------------------ words

    fun pl(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
    fun monthName(m: YearMonth, style: TextStyle = TextStyle.FULL): String = m.month.getDisplayName(style, Locale.getDefault())
    fun dayName(d: DayOfWeek): String = d.getDisplayName(TextStyle.FULL, Locale.getDefault())

    /** "1 h 20 min", "45 min", "3 h". */
    fun duration(minutes: Int): String = when {
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0 || minutes >= 600 -> "${Math.round(minutes / 60.0)} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }

    /** A group name short enough for a tile or a legend ("City/Colony & Management" → "City/Colony"). */
    fun shortGroup(g: String): String = g.substringBefore(" & ").substringBefore(" (").trim()

    /** A summary of the calendar for screen readers. */
    fun describeCalendar(c: Calendar, range: Range): String = buildString {
        append("Play calendar for the last ${range.label}. ")
        if (c.total == 0) append("No play recorded yet.")
        else {
            append("About ${Logic.fmtHours(c.total)} over ${pl(c.playDays, "day", "days")}. ")
            c.busiest?.let { (d, m) -> append("Busiest day: ${d.dayOfMonth} ${monthName(YearMonth.from(d))}, ${duration(m)}. ") }
        }
        c.historyStart?.takeIf { it.isAfter(c.start) }?.let { append("History begins on ${it.dayOfMonth} ${monthName(YearMonth.from(it))}.") }
    }.trim()

    fun describeRiver(r: River): String = if (r.total == 0) "No genre history yet." else
        "Hours per genre: " + r.groups.indices.filter { r.groupTotal(it) > 0 }.joinToString("; ") { "${r.groups[it]} ${Logic.fmtHours(r.groupTotal(it))}" } + "."

    fun describeFlow(f: Flow): String = "Library flow by month: " + f.months.joinToString("; ") {
        "${monthName(it.month, TextStyle.SHORT)}: ${it.added} added, ${it.started} started, ${it.finished} finished"
    } + ". " + f.line()

    fun describeClock(c: Clock): String = "When you play, from ${pl(c.sessions, "session", "sessions")}. " + c.line() +
        (c.peakHour?.let { " Busiest hour: ${hourLabel(it)} to ${hourLabel((it + 1) % 24)}." } ?: "")

    fun hourLabel(h: Int): String = when (h) { 0 -> "midnight"; 12 -> "noon"; in 1..11 -> "$h am"; else -> "${h - 12} pm" }

    // ------------------------------------------------------------------ the fair spread

    private fun isGame(g: GameView) = g.root != Genres.ROOT_TOOLS && g.root != Genres.ROOT_DEMOS

    /** Minutes per day per game between [from] (inclusive) and [to] (exclusive), plus the games first played in it. */
    class Spread(val from: LocalDate, val perDay: Array<HashMap<Int, Double>>, val firstPlayed: Map<Int, Long>, val trackingStart: Long?) {
        fun minutes(d: LocalDate): Map<Int, Double> = (d.toEpochDay() - from.toEpochDay()).toInt().let { if (it in perDay.indices) perDay[it] else emptyMap() }
        /** Minutes per game over the days from [a] to [b] inclusive. */
        fun perGame(a: LocalDate, b: LocalDate): Map<Int, Double> {
            val out = HashMap<Int, Double>()
            var d = maxOf(a, from)
            while (!d.isAfter(b)) { minutes(d).forEach { (k, v) -> out[k] = (out[k] ?: 0.0) + v }; d = d.plusDays(1) }
            return out
        }
    }

    /**
     * Every rise in playtime, spread evenly over the time between the sync before it and the sync that saw it, then cut
     * into days in [zone]. The same rules as [YearStory.build] (see there for why each one is there).
     */
    fun spread(i: Inputs, from: LocalDate, to: LocalDate): Spread {
        val zone = i.zone
        val start = Logic.dayStart(from, zone)
        val end = Logic.dayStart(to, zone)
        val gm = i.games.associateBy { it.appid }
        fun game(a: Int) = gm[a]?.takeIf(::isGame)
        val snaps = if (i.snaps.zipWithNext().all { (a, b) -> a.appid < b.appid || (a.appid == b.appid && a.at <= b.at) }) i.snaps
            else i.snaps.sortedWith(compareBy({ it.appid }, { it.at }))
        val trackingStart = i.firstSync ?: snaps.minOfOrNull { it.at }
        val syncTimes = run {
            val t = LongArray(snaps.size + 1); var n = 0
            for (s in snaps) t[n++] = s.at
            i.syncBefore?.let { t[n++] = it }
            java.util.Arrays.sort(t, 0, n)
            var m = 0
            for (k in 0 until n) if (m == 0 || t[k] != t[m - 1]) t[m++] = t[k]
            t.copyOf(m)
        }
        fun syncBefore(at: Long): Long? { var k = java.util.Arrays.binarySearch(syncTimes, at); if (k < 0) k = -k - 1; return if (k > 0) syncTimes[k - 1] else null }
        fun joined(s: Logic.Snap) = trackingStart != null && s.playtime > 0 && s.at > trackingStart + 86400 && (gm[s.appid]?.firstSeen ?: 0L) > trackingStart + 86400
        val joinedAt = HashMap<Long, Int>()
        run { var a = -1; for (s in snaps) if (s.appid != a) { a = s.appid; if (game(a) != null && joined(s)) joinedAt[s.at] = (joinedAt[s.at] ?: 0) + 1 } }

        class Rise(val appid: Int, val from: Long, val to: Long, val minutes: Long, val first: Boolean)
        val rises = ArrayList<Rise>()
        var app = -1; var prev = 0; var prevAt = 0L
        for (s in snaps) {
            if (s.appid != app) {
                app = s.appid; prev = s.playtime; prevAt = s.at
                if (game(app) != null && joined(s) && (joinedAt[s.at] ?: 0) < YearStory.JOINED_BURST) {
                    syncBefore(s.at)?.let { f -> rises += Rise(app, f, s.at, minOf(s.playtime.toLong(), (s.at - f) / 60), true) }
                }
                continue
            }
            if (s.playtime <= prev) continue
            val f = maxOf(prevAt, syncBefore(s.at) ?: prevAt)
            if (game(app) != null) rises += Rise(app, f, s.at, minOf((s.playtime - prev).toLong(), (s.at - f) / 60), prev == 0)
            prev = s.playtime; prevAt = s.at
        }
        val windowTotal = HashMap<Long, Long>()
        for (r in rises) windowTotal[r.to] = (windowTotal[r.to] ?: 0L) + r.minutes

        val n = (to.toEpochDay() - from.toEpochDay()).toInt().coerceAtLeast(0)
        val perDay = Array(n) { HashMap<Int, Double>() }
        val firstPlayed = HashMap<Int, Long>()
        for (r in rises) {
            if (r.minutes <= 0 || r.to <= r.from) continue
            val span = (r.to - r.from).toDouble()
            val m = r.minutes * minOf(1.0, (span / 60) / (windowTotal[r.to] ?: 1L))
            if (r.first) firstPlayed.merge(r.appid, r.from + (r.to - r.from) / 2, ::minOf)
            val a = maxOf(r.from, start); val b = minOf(r.to, end)
            if (b <= a) continue
            val rate = m / span
            var d = Instant.ofEpochSecond(a).atZone(zone).toLocalDate()
            var dayAt = Logic.dayStart(d, zone)
            while (dayAt < b) {
                val next = Logic.dayStart(d.plusDays(1), zone)
                val k = (d.toEpochDay() - from.toEpochDay()).toInt()
                val part = rate * (minOf(next, b) - maxOf(dayAt, a))
                if (k in 0 until n && part > 0) perDay[k].merge(r.appid, part, Double::plus)
                d = d.plusDays(1); dayAt = next
            }
        }
        return Spread(from, perDay, firstPlayed, trackingStart)
    }

    // ------------------------------------------------------------------ building it

    /** Both ranges at once: the spread (the costly part) is worked out once. */
    fun build(i: Inputs): Map<Range, Dashboard> {
        val from = loadStart(i.today)
        val sp = spread(i, from, i.today.plusDays(1))
        val top = topGames(i, sp)
        return Range.entries.associateWith { dashboard(i, sp, it, top) }
    }

    private fun topGames(i: Inputs, sp: Spread): Map<TopSpan, List<Pair<GameView, Int>>> {
        val gm = i.games.associateBy { it.appid }
        fun rank(m: Map<Int, Double>) = m.entries.mapNotNull { (a, v) -> gm[a]?.takeIf(::isGame)?.let { it to Math.round(v).toInt() } }
            .filter { it.second > 0 }.sortedWith(compareByDescending<Pair<GameView, Int>> { it.second }.thenBy { it.first.name }).take(TOP_N)
        return mapOf(
            TopSpan.Month to rank(sp.perGame(i.today.minusDays(29), i.today)),
            TopSpan.ThisYear to rank(sp.perGame(LocalDate.of(i.today.year, 1, 1), i.today)),
            TopSpan.AllTime to i.games.filter { isGame(it) && it.playtime > 0 }.sortedWith(compareByDescending<GameView> { it.playtime }.thenBy { it.name })
                .take(TOP_N).map { it to it.playtime },
        )
    }

    const val TOP_N = 6

    fun dashboard(i: Inputs, sp: Spread, range: Range, top: Map<TopSpan, List<Pair<GameView, Int>>> = topGames(i, sp)): Dashboard {
        val zone = i.zone
        val today = i.today
        val gm = i.games.associateBy { it.appid }
        fun date(at: Long): LocalDate = Instant.ofEpochSecond(at).atZone(zone).toLocalDate()
        val calStart = calendarStart(today, range)
        val month0 = firstMonth(today, range)
        // The range's own first day: the calendar's (whole weeks) or the first month's, whichever is earlier.
        val rangeStart = minOf(calStart, month0.atDay(1))
        val rangeStartAt = Logic.dayStart(rangeStart, zone)
        val endAt = Logic.dayStart(today.plusDays(1), zone)
        val historyStart = sp.trackingStart?.let { date(it) }

        // ---- the calendar, and each day's games
        val nDays = (today.toEpochDay() - calStart.toEpochDay()).toInt() + 1
        val dayMinutes = IntArray(nDays) { k -> Math.round(sp.minutes(calStart.plusDays(k.toLong())).values.sum()).toInt() }
        val calendar = Calendar(calStart, today, dayMinutes, historyStart)

        val sess = i.sessions.filter { it.start in rangeStartAt until endAt }
        // The check-in can come hours later (the next morning), so a session never runs past what was planned (as in Journal and Notes).
        fun sessEnd(s: Session) = (s.end ?: (s.start + s.planned * 60L))
            .coerceIn(s.start, s.start + minOf(SESSION_CAP_MIN.toLong(), s.planned.coerceAtLeast(1).toLong()) * 60L)
        val sessByDay = sess.groupBy { date(it.start) }
        val achByDay = i.achievements.filter { it.at in rangeStartAt until endAt }.groupingBy { date(it.at) }.eachCount()
        val days = HashMap<LocalDate, Day>()
        for (k in 0 until nDays) {
            val d = calStart.plusDays(k.toLong())
            val g = sp.minutes(d).entries.mapNotNull { (a, v) -> gm[a]?.let { it to Math.round(v).toInt() } }.filter { it.second > 0 }
                .sortedWith(compareByDescending<Pair<GameView, Int>> { it.second }.thenBy { it.first.name })
            val s = sessByDay[d].orEmpty()
            val ach = achByDay[d] ?: 0
            if (g.isNotEmpty() || s.isNotEmpty() || ach > 0)
                days[d] = Day(d, g, s.size, s.sumOf { ((sessEnd(it) - it.start) / 60).toInt() }, ach, calendar.tracked(d))
        }

        // ---- genre river
        val weekly = range == Range.Quarter
        val buckets: List<LocalDate> = if (weekly) (0 until range.weeks).map { calStart.plusWeeks(it.toLong()) }
            else (0 until range.months).map { month0.plusMonths(it.toLong()).atDay(1) }
        fun bucketOf(d: LocalDate): Int = if (weekly) ((d.toEpochDay() - calStart.toEpochDay()) / 7).toInt()
            else ((YearMonth.from(d).year - month0.year) * 12 + YearMonth.from(d).monthValue - month0.monthValue)
        val byGroup = HashMap<String, DoubleArray>()
        val riverStart = if (weekly) calStart else month0.atDay(1)
        var d = riverStart
        while (!d.isAfter(today)) {
            val b = bucketOf(d)
            if (b in buckets.indices) for ((a, v) in sp.minutes(d)) {
                val g = gm[a] ?: continue
                byGroup.getOrPut(g.group.takeIf { it != Genres.UNSORTED && it.isNotBlank() } ?: OTHER) { DoubleArray(buckets.size) }[b] += v
            }
            d = d.plusDays(1)
        }
        val ranked = byGroup.entries.filter { it.key != OTHER }.sortedByDescending { it.value.sum() }.filter { it.value.sum() >= 0.5 }
        val named = ranked.take(RIVER_GROUPS)
        val other = DoubleArray(buckets.size).also { o ->
            byGroup[OTHER]?.forEachIndexed { k, v -> o[k] += v }
            ranked.drop(RIVER_GROUPS).forEach { e -> e.value.forEachIndexed { k, v -> o[k] += v } }
        }
        val riverGroups = named.map { it.key } + (if (other.sum() >= 0.5) listOf(OTHER) else emptyList())
        val riverValues = named.map { e -> IntArray(buckets.size) { Math.round(e.value[it]).toInt() } } +
            (if (other.sum() >= 0.5) listOf(IntArray(buckets.size) { Math.round(other[it]).toInt() }) else emptyList())
        val river = River(buckets, weekly, riverGroups, riverValues)

        // ---- backlog flow (always by month)
        val months = (0 until range.months).map { month0.plusMonths(it.toLong()) }
        fun monthIndex(at: Long): Int { val m = YearMonth.from(date(at)); return (m.year - month0.year) * 12 + m.monthValue - month0.monthValue }
        val added = IntArray(months.size); val started = IntArray(months.size); val finished = IntArray(months.size)
        // The library as it was when the history began is where you started from, not new arrivals.
        val importEnd = (listOfNotNull(sp.trackingStart, i.games.filter { it.firstSeen > 0 }.minOfOrNull { it.firstSeen }).minOrNull() ?: Long.MAX_VALUE) + 86400
        for (g in i.games) if (isGame(g) && g.firstSeen > importEnd && g.firstSeen < endAt) monthIndex(g.firstSeen).takeIf { it in months.indices }?.let { added[it]++ }
        val firstStart = HashMap<Int, Long>()
        sp.firstPlayed.forEach { (a, at) -> if (gm[a]?.let(::isGame) == true) firstStart.merge(a, at, ::minOf) }
        i.discovered.forEach { e -> if (gm[e.appid]?.let(::isGame) == true) firstStart.merge(e.appid, e.at, ::minOf) }
        for ((_, at) in firstStart) if (at < endAt) monthIndex(at).takeIf { it in months.indices }?.let { started[it]++ }
        val firstFinish = HashMap<Int, Long>()
        i.finished.forEach { e -> if (gm[e.appid]?.let(::isGame) == true) firstFinish.merge(e.appid, e.at, ::minOf) }
        for ((_, at) in firstFinish) if (at < endAt) monthIndex(at).takeIf { it in months.indices }?.let { finished[it]++ }
        val flow = Flow(months.mapIndexed { k, m -> FlowMonth(m, added[k], started[k], finished[k]) })

        // ---- when you play
        val clock = if (sess.size < CLOCK_MIN_SESSIONS) null else {
            val hours = DoubleArray(24); val wd = IntArray(7)
            for (s in sess) {
                wd[date(s.start).dayOfWeek.value - 1]++
                // Each minute goes to the hour it was in (a session from 9:40 to 10:20 is in both).
                var t = s.start; val e = sessEnd(s)
                if (e <= t) { hours[Instant.ofEpochSecond(t).atZone(zone).hour] += 1.0; continue }
                while (t < e) {
                    val z = Instant.ofEpochSecond(t).atZone(zone)
                    val next = z.withMinute(0).withSecond(0).withNano(0).plusHours(1).toEpochSecond()
                    hours[z.hour] += (minOf(next, e) - t) / 60.0
                    t = next
                }
            }
            Clock(sess.size, IntArray(24) { Math.round(hours[it]).toInt() }, wd)
        }

        // ---- headline tiles (any without a number is left out)
        val monthStart = today.withDayOfMonth(1)
        val thisMonth = Math.round(sp.perGame(monthStart, today).values.sum()).toInt()
        val longest = sess.maxOfOrNull { ((sessEnd(it) - it.start) / 60).toInt() } ?: 0
        val inRange = sp.perGame(rangeStart, today).filter { it.value >= 0.5 && gm[it.key]?.let(::isGame) == true }
        val touched = inRange.keys + sess.map { it.appid }.filter { gm[it]?.let(::isGame) == true }
        val topGroup = inRange.entries.groupBy { gm[it.key]!!.group }.filterKeys { it != Genres.UNSORTED && it.isNotBlank() }
            .mapValues { (_, v) -> v.sumOf { it.value } }.maxByOrNull { it.value }?.key
        val tiles = listOfNotNull(
            Tile("⏱️", Logic.fmtHours(thisMonth), "played in ${monthName(YearMonth.from(today))}").takeIf { thisMonth > 0 },
            Tile("🎯", duration(longest), "longest session").takeIf { longest > 0 },
            topGroup?.let { Tile("🧭", shortGroup(it), "most-played genre") },
            Tile("🎮", "${touched.size}", if (touched.size == 1) "game played" else "games played").takeIf { touched.isNotEmpty() },
        )

        return Dashboard(range, today, tiles, calendar, days, river, flow, clock, sess.size, top)
    }
}
