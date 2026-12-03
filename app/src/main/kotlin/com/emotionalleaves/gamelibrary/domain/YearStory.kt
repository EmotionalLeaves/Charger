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
 * between two snapshots is play at the later one, and the very first snapshot of a game is only a baseline.
 *
 * Everything is framed kindly. Missing or zero facts don't become slides; a quiet year gets a short, gentle story.
 * There is deliberately no streak (the app never counts streaks) and nothing about games you haven't played.
 */
object YearStory {
    // ------------------------------------------------------------------ which year, and when Today shows it

    /** The year the story is about on [today]: the year that just ended until January 15th, then this one. */
    fun storyYear(today: LocalDate): Int = if (today.monthValue == 1 && today.dayOfMonth <= TEASER_JAN_DAYS) today.year - 1 else today.year

    /** Today's teaser shows from December 1st to January 15th (the story stays in Explore and Progress all year). */
    fun teaserVisible(today: LocalDate): Boolean = today.monthValue == 12 || (today.monthValue == 1 && today.dayOfMonth <= TEASER_JAN_DAYS)

    const val TEASER_JAN_DAYS = 15

    /** Played again after at least this long away counts as a comeback (the same gap as the Comeback trophy). */
    const val COMEBACK_DAYS = 60

    /** Day-of-week and time-of-day only mean something with a few sessions to go on. */
    const val RHYTHM_MIN_SESSIONS = 5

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
        /** Playtime snapshots, any order. Everything up to the end of the year (earlier years give the baselines). */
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
    ) {
        val goty: Pair<GameView, Int>? get() = top.firstOrNull()
        val busiest: Pair<Month, Int>? get() = months.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.let { Month.of(it.index + 1) to it.value }
        val activeMonths: Int get() = months.count { it > 0 }
        val petStageStart: Int get() = Pet.stage(levelStart.level)
        val petStageEnd: Int get() = Pet.stage(levelEnd.level)
        val levelsGained: Int get() = levelEnd.level - levelStart.level
        /** Nothing much to tell: a short, gentle story instead. */
        val quiet: Boolean get() = minutes == 0 && played.isEmpty() && achievements == 0 && sessions == 0 && finished.isEmpty()

        fun title(): String = if (partial) "Your $year so far" else "Your $year in games"

        fun introLine(): String = when {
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
                quiet -> "$n kept your spot warm all year 💜"
                else -> "$n was right there with you all year 💜"
            }
        }

        fun outroLine(): String = when {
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

        val snaps = i.snaps.filter { it.at < end }.sortedWith(compareBy({ it.appid }, { it.at }))
        // When Game Library's history begins: the first sync. Games that show up later joined the library after it.
        val trackingStart = snaps.minOfOrNull { it.at }
        val syncTimes = snaps.map { it.at }.distinct().sorted().toLongArray()
        /** The last sync before [at], whatever game it was for: the latest time the game was known to be untouched. */
        fun syncBefore(at: Long): Long? { var k = java.util.Arrays.binarySearch(syncTimes, at); if (k < 0) k = -k - 1; return if (k > 0) syncTimes[k - 1] else null }

        val perGame = HashMap<Int, Int>()
        val months = IntArray(12)
        val days = HashSet<LocalDate>()
        val started = LinkedHashSet<Int>()
        // appid → (days away, minutes played from the return on)
        val back = HashMap<Int, Int>()
        var app = -1; var prev = 0; var prevAt = 0L
        fun credit(a: Int, at: Long, d: Int) {
            if (game(a) == null) return   // tools (and games no longer in the library) aren't play
            perGame[a] = (perGame[a] ?: 0) + d
            months[date(at).monthValue - 1] += d
            days += date(at)
        }
        for (s in snaps) {
            if (s.appid != app) {
                app = s.appid; prev = s.playtime; prevAt = s.at
                // A game that joined the library this year, already played by its first sync: all of that is new play.
                // (Both its first snapshot and the day it showed up in the library come after the history began.)
                val joined = trackingStart != null && s.at > trackingStart + 86400 && (gm[s.appid]?.firstSeen ?: 0L) > trackingStart + 86400
                if (inYear(s.at) && joined && s.playtime > 0) {
                    credit(s.appid, s.at, s.playtime); if (game(s.appid) != null) started += s.appid
                }
                continue
            }
            val d = s.playtime - prev
            if (d > 0 && inYear(s.at)) {
                credit(s.appid, s.at, d)
                if (prev == 0) { if (game(s.appid) != null) started += s.appid }
                else {
                    // Away for a long time first? Measured from its last play to the last sync before this one, so a
                    // long gap between syncs (rather than between plays) never counts.
                    val idle = syncBefore(s.at)?.let { it - prevAt } ?: 0L
                    if (idle >= COMEBACK_DAYS * 86400L) back[s.appid] = maxOf(back[s.appid] ?: 0, (idle / 86400).toInt())
                }
            }
            if (d != 0) { prev = s.playtime; prevAt = s.at }
        }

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

        val newGames = started.mapNotNull { game(it) }.sortedByDescending { perGame[it.appid] ?: 0 }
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
