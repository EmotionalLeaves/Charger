package com.emotionalleaves.gamelibrary.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * "Your year in games": everything the year-in-review story shows, worked out from plain inputs (so it's unit-tested;
 * the database reading is in data/YearData.kt). Hours come from Steam's playtime at each sync, like "Your week": a rise
 * between two snapshots is play spread evenly over the time between the two syncs (so a long gap over New Year splits
 * fairly between the years), never more than the time that passed, and the very first snapshot of a game is a baseline.
 *
 * Everything is framed kindly. Missing or zero facts don't become slides; a quiet year gets a short, gentle story.
 * There is deliberately no streak (the app never counts streaks) and nothing about games you haven't played.
 */
object YearStory {
    // ------------------------------------------------------------------ which year, and when Today shows it

    /**
     * The year the story opens on, on [today]: the year that just ended until the end of February (a few weeks into a new
     * year there's nothing to tell yet), then this one. Other years with history can be picked on the story itself.
     */
    fun storyYear(today: LocalDate): Int = if (today.monthValue <= LOOK_BACK_MONTHS) today.year - 1 else today.year

    /** The story looks back at the year before through February. */
    const val LOOK_BACK_MONTHS = 2

    /** Today's teaser shows from December 1st to January 15th (the story stays in Explore and Progress all year). */
    fun teaserVisible(today: LocalDate): Boolean = today.monthValue == 12 || (today.monthValue == 1 && today.dayOfMonth <= TEASER_JAN_DAYS)

    const val TEASER_JAN_DAYS = 15

    /** Played again after at least this long away counts as a comeback (the same gap as the Comeback trophy). */
    const val COMEBACK_DAYS = 60

    /** Day-of-week and time-of-day only mean something with a few sessions to go on. */
    const val RHYTHM_MIN_SESSIONS = 5

    /** This many games turning up already played at one sync is an import or another Steam account, not play. */
    const val JOINED_BURST = 3

    /** Play between two syncs at most this far apart can be pinned to a day (its biggest one). */
    const val PLAY_DAY_WINDOW = 48 * 3600L

    // ------------------------------------------------------------------ inputs

    data class Session(val appid: Int, val at: Long, val moodBefore: Int? = null, val moodAfter: Int? = null, val note: Boolean = false)

    /** An achievement you have, with when you unlocked it (Steam's time) and how many players have it (-1 unknown). */
    data class Ach(val appid: Int, val name: String, val at: Long, val pct: Float = -1f)

    /** Something that happened to a game at a time (a comeback, a Showdown win, a game marked finished). */
    data class Event(val appid: Int, val at: Long)

    data class Inputs(
        val year: Int,
        val today: LocalDate,
        val zone: ZoneId,
        val games: List<GameView>,
        /**
         * Playtime snapshots, any order. Everything up to the end of the year (earlier years give the baselines) and
         * the first sync after it; anything later is ignored. Before the year, each game's highest playtime (at the time it
         * first got there) is enough, as long as [firstSync] and [syncBeforeYear] are given.
         */
        val snaps: List<Logic.Snap>,
        /** Rows from other years are ignored, so callers can pass a little extra. */
        val sessions: List<Session> = emptyList(),
        val achievements: List<Ach> = emptyList(),
        /** Achievements the app noticed you unlock this year (activity log), in case Steam's times aren't stored. */
        val achLogged: Int = 0,
        val comebacks: List<Event> = emptyList(),
        /** Trophies (badge id, earned at). */
        val badges: List<Pair<String, Long>> = emptyList(),
        val newCards: Int = 0,
        val newFoils: Int = 0,
        val packs: Int = 0,
        /** XP from before the year started, and XP earned in it. */
        val xpBefore: Int = 0,
        val xpYear: Int = 0,
        /** The companion's name; null when it's hidden. */
        val petName: String? = null,
        val seasonStars: List<YearMonth> = emptyList(),
        val champions: List<Event> = emptyList(),
        val finished: List<Event> = emptyList(),
        /** When the history began (the very first sync); null works it out from [snaps]. */
        val firstSync: Long? = null,
        /** The last sync before the year began, for any game; null works it out from [snaps]. */
        val syncBeforeYear: Long? = null,
    )

    // ------------------------------------------------------------------ the story

    enum class Slide { Intro, Hours, Played, Goty, Top, Months, Rhythm, NewGames, Comeback, Finished, Achievements, Collection, Pet, Quiet, Outro, Poster }

    enum class TimeOfDay(val label: String, val short: String, val emoji: String) {
        Morning("in the mornings", "mornings", "🌅"), Afternoon("in the afternoons", "afternoons", "☀️"),
        Evening("in the evenings", "evenings", "🌆"), Night("late at night", "nights", "🌙");

        companion object {
            fun of(hour: Int): TimeOfDay = when (hour) { in 5..11 -> Morning; in 12..16 -> Afternoon; in 17..21 -> Evening; else -> Night }
        }
    }

    data class Comeback(val game: GameView, val awayDays: Int?, val minutes: Int)

    data class Story(
        val year: Int,
        /** The year isn't nearly over yet (looked at before December): words say "so far". */
        val partial: Boolean,
        /** When Game Library's history starts part-way through this year, the month it starts (else null). */
        val since: YearMonth?,
        val minutes: Int,
        val playDays: Int,
        /** Minutes per month, January first (always twelve). */
        val months: List<Int>,
        /** Your most-played games this year with their minutes, most first (up to five). */
        val top: List<Pair<GameView, Int>>,
        /** Every game played this year (from the history, or Steam's "last played"), most played first. */
        val played: List<GameView>,
        /** Games you played for the very first time this year. */
        val newGames: List<GameView>,
        val sessions: Int,
        val weekday: DayOfWeek?,
        val timeOfDay: TimeOfDay?,
        val moodLift: Double?,
        val notes: Int,
        val achievements: Int,
        val rarest: Pair<GameView, Ach>?,
        val comeback: Comeback?,
        val finished: List<GameView>,
        val trophies: List<Gamify.Badge>,
        val newCards: Int,
        val newFoils: Int,
        val packs: Int,
        val xp: Int,
        val levelStart: Gamify.Level,
        val levelEnd: Gamify.Level,
        val petName: String?,
        val stars: List<YearMonth>,
        val champions: List<GameView>,
        val slides: List<Slide>,
        /** Years there's history for (the story can switch between them), oldest first. Empty: just this one. */
        val years: List<Int> = emptyList(),
    ) {
        val goty: Pair<GameView, Int>? get() = top.firstOrNull()
        val busiest: Pair<Month, Int>? get() = months.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.let { Month.of(it.index + 1) to it.value }
        val activeMonths: Int get() = months.count { it > 0 }
        val petStageStart: Int get() = Pet.stage(levelStart.level)
        val petStageEnd: Int get() = Pet.stage(levelEnd.level)
        val levelsGained: Int get() = levelEnd.level - levelStart.level
        /** Nothing much to tell: a short, gentle story instead. */
        val quiet: Boolean get() = minutes == 0 && played.isEmpty() && achievements == 0 && sessions == 0 && finished.isEmpty()
        /** Quiet only because the year has barely begun: words look ahead, not back. */
        val fresh: Boolean get() = quiet && partial

        fun title(): String = if (partial) "Your $year so far" else "Your $year in games"

        fun introLine(): String = when {
            fresh -> "Your year's just getting started 🌱 No pressure, no scores."
            quiet -> "A gentle look back. No pressure, no scores."
            since != null -> "Since you started using Game Library in ${monthName(since.month)}, here's what your play looked like."
            partial -> "Here's your year of play so far, in a few taps."
            else -> "Here's what your year of play looked like, in a few taps."
        }

        /** The kicker over the hours: honest about when the history starts. */
        fun hoursKicker(): String = when {
            since != null -> "Since ${monthName(since.month)} you played"
            partial -> "So far this year you played"
            else -> "In $year you played"
        }

        fun hoursLine(): String {
            val h = minutes / 60
            return when {
                h >= 48 -> "That's ${h / 24} whole days of adventures."
                h >= 10 -> "That's about ${h / 2} films' worth of stories."
                minutes > 0 -> "Every minute of it counted."
                else -> "Rest is part of play too."
            }
        }

        fun hoursSub(): String? {
            val games = played.size
            return when {
                playDays >= 2 && games >= 2 -> "On $playDays different days, across $games games."
                playDays >= 2 -> "On $playDays different days."
                games >= 2 -> "Across $games games."
                else -> null
            }
        }

        fun busiestLine(): String? = busiest?.let { (m, _) ->
            if (activeMonths <= 2) "${monthName(m)} was your busiest month." else "${monthName(m)} was your busiest month, out of $activeMonths with play."
        }

        fun rhythmLine(): String = when {
            weekday != null && timeOfDay != null -> "${dayName(weekday)} ${timeOfDay.short} were your time to play."
            weekday != null -> "${dayPlural(weekday)} were your favourite day to play."
            timeOfDay != null -> "You liked to play ${timeOfDay.label}."
            else -> ""
        }

        fun petLine(): String? = petName?.let { n ->
            val a = petStageStart; val b = petStageEnd
            when {
                b > a -> "$n grew from ${Pet.STAGES[a]} to ${Pet.STAGES[b]} with you this year 🌱"
                fresh -> "$n is ready for the year ahead with you 💜"
                quiet -> "$n kept your spot warm all year 💜"
                else -> "$n was right there with you all year 💜"
            }
        }

        fun outroLine(): String = when {
            fresh -> "Plenty of year still to come. Your games will be right here whenever you want them ✨"
            quiet -> "Some years are for resting. Your games will be right here whenever you want them 🌙"
            partial -> "And the year isn't over yet ✨"
            else -> "Here's to whatever ${year + 1} brings ✨"
        }
    }

    fun monthName(m: Month): String = m.getDisplayName(TextStyle.FULL, Locale.getDefault())
    fun dayName(d: DayOfWeek): String = d.getDisplayName(TextStyle.FULL, Locale.getDefault())
    fun dayPlural(d: DayOfWeek): String = dayName(d) + "s"

    private fun isGame(g: GameView) = g.root != Genres.ROOT_TOOLS && g.root != Genres.ROOT_DEMOS

    // ------------------------------------------------------------------ building it

    fun build(i: Inputs): Story {
        val zone = i.zone
        val start = Logic.dayStart(LocalDate.of(i.year, 1, 1), zone)
        val end = Logic.dayStart(LocalDate.of(i.year + 1, 1, 1), zone)
        fun inYear(at: Long) = at in start until end
        fun date(at: Long): LocalDate = Instant.ofEpochSecond(at).atZone(zone).toLocalDate()
        val gm = i.games.associateBy { it.appid }
        fun game(a: Int) = gm[a]?.takeIf(::isGame)

        // By game, then time (the database already reads them that way, so usually there's nothing to sort).
        val sorted = if (i.snaps.zipWithNext().all { (a, b) -> a.appid < b.appid || (a.appid == b.appid && a.at <= b.at) }) i.snaps
            else i.snaps.sortedWith(compareBy({ it.appid }, { it.at }))
        // The first sync after the year can still hold play from its last days (a long gap over New Year); later ones can't.
        var nextSync = Long.MAX_VALUE
        for (s in sorted) if (s.at >= end && s.at < nextSync) nextSync = s.at
        val snaps = sorted.filter { it.at < end || it.at == nextSync }
        // When Game Library's history begins: the first sync. Games that show up later joined the library after it.
        val trackingStart = i.firstSync ?: snaps.minOfOrNull { it.at }
        val syncTimes = run {
            val t = LongArray(snaps.size + 1); var n = 0
            for (s in snaps) t[n++] = s.at
            i.syncBeforeYear?.let { t[n++] = it }
            java.util.Arrays.sort(t, 0, n)
            var m = 0
            for (k in 0 until n) if (m == 0 || t[k] != t[m - 1]) t[m++] = t[k]
            t.copyOf(m)
        }
        /** The last sync before [at], whatever game it was for: the latest time the game was known to be untouched. */
        fun syncBefore(at: Long): Long? { var k = java.util.Arrays.binarySearch(syncTimes, at); if (k < 0) k = -k - 1; return if (k > 0) syncTimes[k - 1] else null }

        // A game that joined the library after the history began, already played by its first sync: that's new play.
        // (Both its first snapshot and the day it showed up in the library come after the history began.)
        fun joined(s: Logic.Snap) = trackingStart != null && s.playtime > 0 && s.at > trackingStart + 86400 && (gm[s.appid]?.firstSeen ?: 0L) > trackingStart + 86400
        // Several of those at one sync is a library import or another Steam account, not play: they're only baselines.
        val joinedAt = HashMap<Long, Int>()
        run { var a = -1; for (s in snaps) if (s.appid != a) { a = s.appid; if (game(a) != null && joined(s)) joinedAt[s.at] = (joinedAt[s.at] ?: 0) + 1 } }

        // Every rise in playtime, as play somewhere between the sync before it and the sync that saw it. The baseline is
        // the highest playtime seen so far: a drop (another account, a refund) is ignored, so getting back up isn't play.
        // No rise is more than the time that passed (a game appearing with years of playtime isn't a year's play).
        class Rise(val appid: Int, val from: Long, val to: Long, val minutes: Long, val first: Boolean, val awayDays: Int)
        val rises = ArrayList<Rise>()
        var app = -1; var prev = 0; var prevAt = 0L
        for (s in snaps) {
            if (s.appid != app) {
                app = s.appid; prev = s.playtime; prevAt = s.at
                if (game(app) != null && joined(s) && (joinedAt[s.at] ?: 0) < JOINED_BURST) {
                    // With no sync before it there's no telling when that play happened: a baseline only.
                    syncBefore(s.at)?.let { from -> rises += Rise(app, from, s.at, minOf(s.playtime.toLong(), (s.at - from) / 60), true, 0) }
                }
                continue
            }
            if (s.playtime <= prev) continue
            val d = s.playtime - prev
            val from = maxOf(prevAt, syncBefore(s.at) ?: prevAt)
            if (game(app) != null) {
                // Away for a long time first? Measured from its last play to the last sync before this one, so a
                // long gap between syncs (rather than between plays) never counts.
                val idle = from - prevAt
                val away = if (prev > 0 && idle >= COMEBACK_DAYS * 86400L) (idle / 86400).toInt() else 0
                rises += Rise(app, from, s.at, minOf(d.toLong(), (s.at - from) / 60), prev == 0, away)
            }
            prev = s.playtime; prevAt = s.at
        }

        // Nor can all the games together have been played for longer than the time between two syncs.
        val windowTotal = HashMap<Long, Long>()
        for (r in rises) windowTotal[r.to] = (windowTotal[r.to] ?: 0L) + r.minutes
        val playedIn = HashMap<Long, Double>()   // window end → minutes played in it (the window starts at the sync before)
        val perGameExact = HashMap<Int, Double>()
        val started = LinkedHashSet<Int>()
        // appid → longest time away (in days) before a return this year
        val back = HashMap<Int, Int>()
        for (r in rises) {
            if (r.minutes <= 0) continue
            val span = (r.to - r.from).toDouble()
            val m = r.minutes * minOf(1.0, (span / 60) / (windowTotal[r.to] ?: 1L))
            val inside = (minOf(r.to, end) - maxOf(r.from, start)).coerceAtLeast(0)
            if (inside == 0L) continue
            perGameExact[r.appid] = (perGameExact[r.appid] ?: 0.0) + m * inside / span
            playedIn[r.to] = (playedIn[r.to] ?: 0.0) + m
            // New, or a comeback, in the year the window mostly falls in.
            if (inYear(r.from + (r.to - r.from) / 2)) {
                if (r.first) started += r.appid
                if (r.awayDays > 0) back[r.appid] = maxOf(back[r.appid] ?: 0, r.awayDays)
            }
        }

        // Spread each window's play evenly over its days, keeping only the part inside the year. A day only counts as a
        // day of play when the window is short enough to say which day it was (then its biggest day).
        val monthsExact = DoubleArray(12)
        val days = HashSet<LocalDate>()
        for ((to, mins) in playedIn) {
            val from = syncBefore(to) ?: continue
            val rate = mins / (to - from)
            var d = date(maxOf(from, start))
            var dayAt = Logic.dayStart(d, zone)
            val stop = minOf(to, end)
            while (dayAt < stop) {
                val next = Logic.dayStart(d.plusDays(1), zone)
                monthsExact[d.monthValue - 1] += rate * (minOf(next, stop) - maxOf(dayAt, from))
                d = d.plusDays(1); dayAt = next
            }
            if (to - from <= PLAY_DAY_WINDOW) {
                var best: LocalDate? = null; var bestLen = -1L
                var e = date(from); var eAt = Logic.dayStart(e, zone)
                while (eAt < to) {
                    val next = Logic.dayStart(e.plusDays(1), zone)
                    val len = minOf(next, to) - maxOf(eAt, from)
                    if (len >= bestLen) { best = e; bestLen = len }
                    e = e.plusDays(1); eAt = next
                }
                best?.takeIf { inYear(Logic.dayStart(it, zone)) }?.let { days += it }
            }
        }
        val months = IntArray(12) { Math.round(monthsExact[it]).toInt() }
        val perGame = HashMap<Int, Int>()
        for ((a, m) in perGameExact) Math.round(m).toInt().takeIf { it > 0 }?.let { perGame[a] = it }

        val tracked = perGame.entries.mapNotNull { (a, m) -> game(a)?.let { it to m } }.sortedWith(compareByDescending<Pair<GameView, Int>> { it.second }.thenBy { it.first.name })
        val minutes = tracked.sumOf { it.second }
        // Steam's "last played" fills in games played before the history began (only the latest play is known, so it's a top-up).
        val steamPlayed = i.games.filter { isGame(it) && it.playtime > 0 && inYear(it.lastPlayed) && it.appid !in perGame }.sortedByDescending { it.playtime }
        val played = tracked.map { it.first } + steamPlayed

        val sess = i.sessions.filter { inYear(it.at) }
        sess.forEach { days += date(it.at) }
        val rhythm = sess.size >= RHYTHM_MIN_SESSIONS
        val weekday = if (!rhythm) null else sess.groupingBy { date(it.at).dayOfWeek }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<DayOfWeek, Int>> { it.value }.thenBy { it.key }).first().takeIf { it.value >= 2 }?.key
        val tod = if (!rhythm) null else sess.groupingBy { TimeOfDay.of(Instant.ofEpochSecond(it.at).atZone(zone).hour) }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<TimeOfDay, Int>> { it.value }.thenBy { it.key }).first().takeIf { it.value >= 2 }?.key
        val pairs = sess.filter { it.moodBefore != null && it.moodAfter != null }
        val moodLift = if (pairs.size < 2) null else pairs.map { it.moodAfter!! - it.moodBefore!! }.average()

        val achs = i.achievements.filter { inYear(it.at) }
        val rarest = achs.filter { it.pct >= 0f }.sortedBy { it.pct }.firstNotNullOfOrNull { a -> game(a.appid)?.let { it to a } }

        // The longest time away wins (one only in the log counts as the trophy's 60 days), then the most played.
        val comebackIds = back.keys + i.comebacks.filter { inYear(it.at) }.map { it.appid }
        val comeback = comebackIds.distinct().mapNotNull { a -> game(a)?.let { Comeback(it, back[a], perGame[a] ?: 0) } }
            .sortedWith(compareByDescending<Comeback> { it.awayDays ?: COMEBACK_DAYS }.thenByDescending { it.minutes }).firstOrNull()

        val newGames = started.filter { it in perGame }.mapNotNull { game(it) }.sortedByDescending { perGame[it.appid] ?: 0 }
        val finished = i.finished.filter { inYear(it.at) }.sortedBy { it.at }.mapNotNull { game(it.appid) }.distinctBy { it.appid }
        val trophies = i.badges.filter { inYear(it.second) }.sortedBy { it.second }.mapNotNull { Gamify.BADGE_BY_ID[it.first] }
        val stars = i.seasonStars.filter { it.year == i.year }.distinct().sorted()
        val champs = i.champions.filter { inYear(it.at) }.sortedByDescending { it.at }.mapNotNull { game(it.appid) }.distinctBy { it.appid }

        val since = trackingStart?.let { date(it) }?.takeIf { it.year == i.year && it.dayOfYear > 14 }?.let { YearMonth.from(it) }
        val partial = i.today.year == i.year && i.today.monthValue < 12

        val draft = Story(
            i.year, partial, since, minutes, days.size, months.toList(), tracked.take(5), played, newGames,
            sess.size, weekday, tod, moodLift, sess.count { it.note },
            maxOf(achs.size, i.achLogged), rarest, comeback, finished, trophies,
            i.newCards, i.newFoils, i.packs, i.xpYear, Gamify.levelFor(i.xpBefore), Gamify.levelFor(i.xpBefore + i.xpYear),
            i.petName, stars, champs, emptyList(),
        )
        return draft.copy(slides = slidesFor(draft))
    }

    fun slidesFor(s: Story): List<Slide> = buildList {
        add(Slide.Intro)
        if (s.quiet) add(Slide.Quiet)
        else {
            if (s.minutes > 0) add(Slide.Hours) else if (s.played.isNotEmpty()) add(Slide.Played)
            if (s.goty != null) add(Slide.Goty)
            if (s.top.size >= 2) add(Slide.Top)
            if (s.activeMonths >= 2) add(Slide.Months)
            if (s.weekday != null || s.timeOfDay != null) add(Slide.Rhythm)
            if (s.newGames.isNotEmpty()) add(Slide.NewGames)
            if (s.comeback != null) add(Slide.Comeback)
            if (s.finished.isNotEmpty()) add(Slide.Finished)
            if (s.achievements > 0) add(Slide.Achievements)
        }
        if (s.trophies.isNotEmpty() || s.newCards > 0 || s.packs > 0 || s.stars.isNotEmpty() || s.champions.isNotEmpty()) add(Slide.Collection)
        if (s.petName != null) add(Slide.Pet)
        add(Slide.Outro)
        add(Slide.Poster)
    }

    /** The poster's numbers: hours first, then the best of the rest. Never a zero (it's a picture you might share). */
    fun posterStats(s: Story): List<Pair<String, String>> {
        fun pl(n: Int, one: String, many: String) = if (n == 1) one else many
        return listOfNotNull(
            ("${s.played.size}" to pl(s.played.size, "game played", "games played")).takeIf { s.played.isNotEmpty() },
            ("${s.achievements}" to pl(s.achievements, "achievement", "achievements")).takeIf { s.achievements > 0 },
            ("${s.newGames.size}" to pl(s.newGames.size, "new adventure", "new adventures")).takeIf { s.newGames.isNotEmpty() },
            ("${s.playDays}" to pl(s.playDays, "day of play", "days of play")).takeIf { s.playDays > 1 },
            ("${s.finished.size}" to pl(s.finished.size, "game finished", "games finished")).takeIf { s.finished.isNotEmpty() },
            ("${s.trophies.size}" to pl(s.trophies.size, "trophy", "trophies")).takeIf { s.trophies.isNotEmpty() },
            ("${s.newCards}" to pl(s.newCards, "new card", "new cards")).takeIf { s.newCards > 0 },
            ("${s.sessions}" to pl(s.sessions, "session", "sessions")).takeIf { s.sessions > 0 },
        ).take(4)
    }
}
