package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Insights
import com.emotionalleaves.gamelibrary.domain.Insights.Range
import com.emotionalleaves.gamelibrary.domain.Insights.TopSpan
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.YearStory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** "Insights": the fair spread into days, the calendar, the genre river, comings and goings, the clock and the tiles. */
class InsightsTest {
    private val utc = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 2)
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0, zone: ZoneId = utc): Long = LocalDateTime.of(y, m, d, h, min).atZone(zone).toEpochSecond()
    private fun snap(a: Int, y: Int, m: Int, d: Int, play: Int, h: Int = 12) = Logic.Snap(a, at(y, m, d, h), play)
    private var ticks = 0
    /** A sync where only something outside the library changed: it marks when the games were last seen untouched. */
    private fun tick(y: Int, m: Int, d: Int, h: Int = 12) = Logic.Snap(TICK, at(y, m, d, h), ++ticks)
    private val TICK = 99999
    /** Where the history begins, well before anything below. */
    private val origin = at(2025, 6, 1)

    private fun game(appid: Int, name: String = "Game $appid", playtime: Int = 0, group: String = "RPGs", root: String = Genres.ROOT_GAMES, firstSeen: Long = origin) =
        GameView(appid, name, playtime, 0, root, group, firstSeen = firstSeen)

    private fun build(games: List<GameView>, snaps: List<Logic.Snap>, zone: ZoneId = utc, f: (Insights.Inputs) -> Insights.Inputs = { it }) =
        Insights.build(f(Insights.Inputs(today, zone, games, snaps)))

    private fun minutesOn(d: Insights.Dashboard, date: LocalDate) = d.calendar.minutesOn(date)

    // ------------------------------------------------------------------ empty and short histories

    @Test fun nothingAtAllIsCalmNotBroken() {
        for (d in build(emptyList(), emptyList()).values) {
            assertTrue(d.tiles.isEmpty())
            assertEquals(0, d.calendar.total)
            assertNull(d.calendar.historyStart)
            assertEquals(0, d.river.total)
            assertTrue(d.river.groups.isEmpty())
            assertTrue(d.flow.empty)
            assertTrue(d.flow.line(), d.flow.line().contains("perfectly fine"))
            assertNull(d.clock)
            assertTrue(d.top.values.all { it.isEmpty() })
            assertEquals("No genre history yet.", Insights.describeRiver(d.river))
            assertTrue(Insights.describeCalendar(d.calendar, d.range).contains("No play recorded yet"))
            // Every day is untracked, so a tap shows "before your history" rather than a rest day.
            assertFalse(d.day(today).tracked)
        }
        // The calendar is whole weeks: Monday first, through today.
        val y = build(emptyList(), emptyList())[Range.Year]!!
        assertEquals(DayOfWeek.MONDAY, y.calendar.start.dayOfWeek)
        assertEquals(52 * 7 + 3, y.calendar.days)   // 52 full weeks, then Monday to Wednesday
        assertEquals(13, build(emptyList(), emptyList())[Range.Quarter]!!.river.buckets.size)
        assertEquals(12, y.river.buckets.size)
    }

    @Test fun aShortHistoryIsHonestAboutWhereItBegins() {
        val g = game(1, "Hades", firstSeen = at(2026, 11, 20))
        val snaps = listOf(snap(1, 2026, 11, 20, 100), snap(1, 2026, 11, 21, 160), snap(1, 2026, 11, 22, 220))
        val d = build(listOf(g), snaps)[Range.Year]!!
        assertEquals(LocalDate.of(2026, 11, 20), d.calendar.historyStart)
        assertFalse(d.calendar.tracked(LocalDate.of(2026, 11, 19)))
        assertTrue(d.calendar.tracked(LocalDate.of(2026, 11, 20)))
        assertEquals(120, d.calendar.total)
        // Spread evenly over each day between syncs (noon to noon: half on each day).
        assertEquals(30, minutesOn(d, LocalDate.of(2026, 11, 20)))
        assertEquals(60, minutesOn(d, LocalDate.of(2026, 11, 21)))
        assertEquals(30, minutesOn(d, LocalDate.of(2026, 11, 22)))
        assertTrue(Insights.describeCalendar(d.calendar, d.range), Insights.describeCalendar(d.calendar, d.range).contains("History begins on 20 November"))
        // A day before the history isn't a "rest day".
        assertFalse(d.day(LocalDate.of(2026, 11, 1)).tracked)
        assertTrue(d.day(LocalDate.of(2026, 11, 25)).tracked)
        // The very first snapshot is a baseline: its 100 minutes aren't play, and the library you started with isn't "new arrivals".
        assertEquals(0, d.flow.added)
        assertEquals(listOf(g to 120), d.top[TopSpan.Month])
    }

    // ------------------------------------------------------------------ playtime that can't be play

    @Test fun anAccountSwitchSpikeIsCappedOrIgnored() {
        val start = snap(1, 2025, 6, 1, 100)
        // Another Steam account: a whole library turning up at once, all played before. That's a baseline, not play.
        val others = (10..14).map { game(it, playtime = 3000, firstSeen = at(2026, 5, 1)) }
        val switched = build(listOf(game(1)) + others, listOf(start, tick(2026, 4, 30)) + others.map { snap(it.appid, 2026, 5, 1, 3000) })[Range.Year]!!
        assertEquals(0, switched.calendar.total)
        assertEquals(0, switched.flow.started)
        assertTrue(switched.top[TopSpan.ThisYear]!!.isEmpty())
        // (They did arrive in the library, though.)
        assertEquals(5, switched.flow.added)

        // A rise bigger than the time that passed is cut to it: never more than a whole day in a day.
        val capped = build(listOf(game(1)), listOf(start, tick(2026, 2, 1), snap(1, 2026, 2, 2, 9100)))[Range.Year]!!
        assertEquals(24 * 60, capped.calendar.total)
        assertTrue(capped.calendar.minutes.all { it <= 24 * 60 })
        // Two games can't share more than that time either.
        val shared = build(listOf(game(1), game(3)), listOf(start, snap(3, 2025, 6, 1, 0), tick(2026, 2, 1), snap(1, 2026, 2, 2, 1100), snap(3, 2026, 2, 2, 1000)))[Range.Year]!!
        assertEquals(24 * 60, shared.calendar.total)

        // A drop (another account, a refund) and the way back up aren't play.
        val drop = build(listOf(game(1)), listOf(start, snap(1, 2026, 3, 1, 0), snap(1, 2026, 3, 5, 100), snap(1, 2026, 3, 8, 130)))[Range.Year]!!
        assertEquals(30, drop.calendar.total)
    }

    @Test fun toolsAndDemosArentPlay() {
        val tool = game(2, "Wallpaper Engine", root = Genres.ROOT_TOOLS)
        val d = build(listOf(game(1), tool), listOf(snap(1, 2025, 6, 1, 0), snap(2, 2025, 6, 1, 0), snap(2, 2026, 11, 30, 600), snap(1, 2026, 11, 30, 60)))[Range.Year]!!
        assertTrue(d.top[TopSpan.Month]!!.none { it.first.appid == 2 })
        assertEquals(listOf(1), d.top[TopSpan.Month]!!.map { it.first.appid })
    }

    // ------------------------------------------------------------------ boundaries

    @Test fun aWindowOverAMonthBoundaryIsSplitFairly() {
        // 960 minutes between noon on January 31st and noon on February 2nd: 20 an hour.
        val games = listOf(game(1, group = "RPGs"))
        val snaps = listOf(snap(1, 2025, 6, 1, 1000), tick(2026, 1, 31), snap(1, 2026, 2, 2, 1960))
        val d = build(games, snaps)[Range.Year]!!
        assertEquals(240, minutesOn(d, LocalDate.of(2026, 1, 31)))
        assertEquals(480, minutesOn(d, LocalDate.of(2026, 2, 1)))
        assertEquals(240, minutesOn(d, LocalDate.of(2026, 2, 2)))
        // The river's months: January then February (the twelve months run January to December this year).
        assertEquals(LocalDate.of(2026, 1, 1), d.river.buckets.first())
        assertEquals(listOf("RPGs"), d.river.groups)
        assertEquals(240, d.river.minutes[0][0]); assertEquals(720, d.river.minutes[0][1])
        assertEquals(1, d.river.peak(0))
        // "This year" counts from January 1st; nothing in the last 30 days.
        assertEquals(960, d.top[TopSpan.ThisYear]!!.single().second)
        assertTrue(d.top[TopSpan.Month]!!.isEmpty())
        // Three months can't see it.
        assertEquals(0, build(games, snaps)[Range.Quarter]!!.river.total)
    }

    @Test fun daysFollowYourTimeZone() {
        // 240 minutes between 20:00 and 04:00 UTC.
        val snaps = listOf(snap(1, 2025, 6, 1, 100), tick(2026, 11, 10, 20), snap(1, 2026, 11, 11, 340, h = 4))
        val u = build(listOf(game(1)), snaps)[Range.Year]!!
        assertEquals(120, minutesOn(u, LocalDate.of(2026, 11, 10)))
        assertEquals(120, minutesOn(u, LocalDate.of(2026, 11, 11)))
        // In Tokyo that's 05:00 to 13:00 on the 11th: one day.
        val tokyo = ZoneId.of("Asia/Tokyo")
        val t = build(listOf(game(1)), snaps, tokyo)[Range.Year]!!
        assertEquals(0, minutesOn(t, LocalDate.of(2026, 11, 10)))
        assertEquals(240, minutesOn(t, LocalDate.of(2026, 11, 11)))
        // Across a daylight-saving change nothing is lost or made up.
        val chicago = ZoneId.of("America/Chicago")
        val dst = listOf(snap(1, 2025, 6, 1, 100), Logic.Snap(TICK, at(2026, 10, 31, 12, zone = chicago), 1), Logic.Snap(1, at(2026, 11, 2, 12, zone = chicago), 1100))
        val c = build(listOf(game(1)), dst, chicago)[Range.Year]!!
        assertEquals(1000, c.calendar.total, 1.0)
        assertTrue(minutesOn(c, LocalDate.of(2026, 11, 1)) > minutesOn(c, LocalDate.of(2026, 10, 31)))   // a 25-hour day
    }

    private fun assertEquals(expected: Int, actual: Int, delta: Double) = assertEquals(expected.toDouble(), actual.toDouble(), delta)

    // ------------------------------------------------------------------ comings and goings

    @Test fun comingsAndGoingsAreCountedOnceAndSaidKindly() {
        val bought = game(5, "Celeste", firstSeen = at(2026, 10, 3))
        val games = listOf(game(1), game(2), bought, game(6, "A demo", root = Genres.ROOT_DEMOS, firstSeen = at(2026, 10, 4)))
        val snaps = listOf(snap(1, 2025, 6, 1, 0), snap(2, 2025, 6, 1, 0), snap(5, 2026, 10, 3, 0),
            snap(1, 2026, 10, 9, 60), snap(1, 2026, 10, 12, 90), tick(2026, 11, 1), snap(5, 2026, 11, 2, 45))
        val d = build(games, snaps) {
            it.copy(finished = listOf(YearStory.Event(1, at(2026, 11, 5)), YearStory.Event(1, at(2026, 11, 20))),
                discovered = listOf(YearStory.Event(2, at(2026, 11, 6))))
        }[Range.Quarter]!!
        assertEquals(listOf(10, 11, 12), d.flow.months.map { it.month.monthValue })
        val oct = d.flow.months[0]; val nov = d.flow.months[1]
        assertEquals(1, oct.added)          // Celeste (the demo doesn't count; the starting library isn't new)
        assertEquals(1, oct.started)        // game 1's first play
        assertEquals(2, nov.started)        // Celeste, and game 2 (a discovery from the app)
        assertEquals(1, nov.finished)       // finished twice, counted once
        val line = d.flow.line()
        assertEquals("1 new arrival, 3 games started and 1 game finished — nice ✨", line)
        assertFalse(line.lowercase().contains("only"))
        assertEquals("2 new arrivals and 1 game started. Fresh adventures 🌱", Insights.Flow(listOf(Insights.FlowMonth(java.time.YearMonth.of(2026, 1), 2, 1, 0))).line())
        assertTrue(Insights.describeFlow(d.flow).contains("Oct: 1 added, 1 started, 0 finished"))
    }

    // ------------------------------------------------------------------ when you play

    @Test fun theClockNeedsAFewSessionsAndSplitsThemByHour() {
        val few = (1..4).map { Insights.Session(1, at(2026, 11, it, 20), at(2026, 11, it, 21)) }
        val d4 = build(listOf(game(1)), emptyList()) { it.copy(sessions = few) }[Range.Year]!!
        assertNull(d4.clock); assertEquals(4, d4.sessions)
        // Five evening sessions (Monday the 16th to Friday the 20th), one of them 20:30 to 21:30, plus a Monday morning.
        val s = (16..20).map { Insights.Session(1, at(2026, 11, it, 20, 30), at(2026, 11, it, 21, 30), planned = 60) } + Insights.Session(1, at(2026, 11, 23, 9), null, planned = 20)
        val c = build(listOf(game(1)), emptyList()) { it.copy(sessions = s) }[Range.Year]!!.clock!!
        assertEquals(6, c.sessions)
        assertEquals(150, c.hours[20]); assertEquals(150, c.hours[21]); assertEquals(20, c.hours[9])   // a session with no end counts as planned
        assertEquals(YearStory.TimeOfDay.Evening, c.timeOfDay)
        assertEquals(DayOfWeek.MONDAY, c.favouriteDay)
        assertTrue(c.line(), c.line().startsWith("Mostly evenings"))
        assertTrue(Insights.describeClock(c).contains("8 pm to 9 pm"))
        // In another time zone the same sessions fall in other hours.
        val ny = build(listOf(game(1)), emptyList(), ZoneId.of("America/New_York")) { it.copy(sessions = s) }[Range.Year]!!.clock!!
        assertEquals(150, ny.hours[15])
        // A session left running overnight is cut to twelve hours.
        val long = s + Insights.Session(1, at(2026, 11, 24, 8), at(2026, 11, 26, 8), planned = 48 * 60)
        val dl = build(listOf(game(1)), emptyList()) { it.copy(sessions = long) }[Range.Year]!!
        assertEquals("12 h", dl.tiles.first { it.label == "longest session" }.value)
    }

    // ------------------------------------------------------------------ tiles and top games

    @Test fun tilesSkipWhatsMissingAndTopGamesRankFairly() {
        val games = listOf(game(1, "Hades", playtime = 3000, group = "Roguelikes & Roguelites"), game(2, "Stardew Valley", playtime = 9000, group = "Farming & Life Sims"),
            game(3, "Never played"))
        val snaps = listOf(snap(1, 2025, 6, 1, 0), snap(2, 2025, 6, 1, 0), snap(3, 2025, 6, 1, 0),
            tick(2026, 12, 1, 0), snap(1, 2026, 12, 1, 600), snap(2, 2026, 12, 1, 120), snap(2, 2026, 3, 1, 60))
        val d = build(games, snaps)[Range.Year]!!
        // No sessions: no "longest session" tile.
        assertEquals(listOf("played in December", "most-played genre", "games played"), d.tiles.map { it.label })
        assertEquals("Roguelikes", d.tiles[1].value)
        assertEquals("2", d.tiles[2].value)
        assertEquals("11 h", d.tiles[0].value)
        assertEquals(listOf("Hades", "Stardew Valley"), d.top[TopSpan.Month]!!.map { it.first.name })
        assertEquals(listOf("Stardew Valley", "Hades"), d.top[TopSpan.AllTime]!!.map { it.first.name })
        assertEquals(listOf(9000, 3000), d.top[TopSpan.AllTime]!!.map { it.second })
        assertEquals("Roguelikes", Insights.shortGroup("Roguelikes & Roguelites"))
        assertEquals("1 h 20 min", Insights.duration(80)); assertEquals("45 min", Insights.duration(45)); assertEquals("3 h", Insights.duration(180))
    }

    @Test fun theRiverKeepsFiveGroupsAndPoolsTheRest() {
        val groups = listOf("RPGs", "Shooters", "Stealth", "Simulation", "Puzzle & Platformers", "Story & Narrative", "Arcade & Casual")
        val games = groups.mapIndexed { k, g -> game(k + 1, group = g) } + game(20, group = Genres.UNSORTED)
        val snaps = games.map { snap(it.appid, 2025, 6, 1, 0) } + tick(2026, 11, 1) +
            games.mapIndexed { k, g -> snap(g.appid, 2026, 11, 2, 100 - k * 10) }
        val r = build(games, snaps)[Range.Year]!!.river
        assertEquals(listOf("RPGs", "Shooters", "Stealth", "Simulation", "Puzzle & Platformers", Insights.OTHER), r.groups)
        assertEquals(50 + 40 + 30, r.groupTotal(5))    // the two smallest groups and the unsorted game
        assertEquals(r.total, (0 until r.buckets.size).sumOf { r.bucketTotal(it) })
        assertTrue(Insights.describeRiver(r).startsWith("Hours per genre: RPGs"))
        // Three months: thirteen weeks, Monday first.
        val q = build(games, snaps)[Range.Quarter]!!.river
        assertTrue(q.weekly)
        assertEquals(DayOfWeek.MONDAY, q.buckets.first().dayOfWeek)
        assertEquals(r.total, q.total)
    }

    @Test fun aDayListsWhatYouPlayedWithSessionsAndAchievements() {
        val games = listOf(game(1, "Hades"), game(2, "Celeste"))
        val snaps = listOf(snap(1, 2025, 6, 1, 0), snap(2, 2025, 6, 1, 0), tick(2026, 11, 28, 1), snap(1, 2026, 11, 28, 90, h = 23), snap(2, 2026, 11, 28, 30, h = 23))
        val d = build(games, snaps) {
            it.copy(sessions = listOf(Insights.Session(1, at(2026, 11, 28, 20), at(2026, 11, 28, 21), planned = 60)), achievements = listOf(YearStory.Event(1, at(2026, 11, 28, 21))))
        }[Range.Quarter]!!
        val day = d.day(LocalDate.of(2026, 11, 28))
        assertEquals(listOf("Hades" to 90, "Celeste" to 30), day.games.map { it.first.name to it.second })
        assertEquals(1, day.sessions); assertEquals(60, day.sessionMinutes); assertEquals(1, day.achievements)
        assertTrue(day.tracked)
        val rest = d.day(LocalDate.of(2026, 11, 27))
        assertTrue(rest.games.isEmpty() && rest.tracked)
        assertNotNull(d.calendar.busiest)
        assertEquals(4, d.calendar.level(120)); assertEquals(0, d.calendar.level(0))
    }
}
