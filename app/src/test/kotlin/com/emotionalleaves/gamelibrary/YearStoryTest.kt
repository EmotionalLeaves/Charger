package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.YearStory
import com.emotionalleaves.gamelibrary.domain.YearStory.Slide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId

/** "Your year in games": which year, when Today shows it, and every slide's numbers, including small and empty years. */
class YearStoryTest {
    private val utc = ZoneId.of("UTC")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long = LocalDateTime.of(y, m, d, h, min).atZone(utc).toEpochSecond()
    private fun snap(a: Int, y: Int, m: Int, d: Int, play: Int, h: Int = 12) = Logic.Snap(a, at(y, m, d, h), play)
    /** A sync where only something outside the library changed: it marks when the games were last seen untouched. */
    private var ticks = 0
    private fun tick(y: Int, m: Int, d: Int, h: Int = 12) = Logic.Snap(TICK, at(y, m, d, h), ++ticks)
    private val TICK = 99999
    private val dec2026 = LocalDate.of(2026, 12, 2)

    private fun build(games: List<com.emotionalleaves.gamelibrary.domain.GameView>, snaps: List<Logic.Snap>, today: LocalDate = dec2026, year: Int = 2026,
                      f: (YearStory.Inputs) -> YearStory.Inputs = { it }) =
        YearStory.build(f(YearStory.Inputs(year, today, utc, games, snaps)))

    // ------------------------------------------------------------------ which year, and the teaser window

    @Test fun teaserWindowIsDecemberToMidJanuary() {
        assertFalse(YearStory.teaserVisible(LocalDate.of(2026, 11, 30)))
        assertTrue(YearStory.teaserVisible(LocalDate.of(2026, 12, 1)))
        assertTrue(YearStory.teaserVisible(LocalDate.of(2026, 12, 31)))
        assertTrue(YearStory.teaserVisible(LocalDate.of(2027, 1, 15)))
        assertFalse(YearStory.teaserVisible(LocalDate.of(2027, 1, 16)))
        assertFalse(YearStory.teaserVisible(LocalDate.of(2027, 6, 1)))
    }

    @Test fun theNewYearLooksBackUntilFebruaryEnds() {
        assertEquals(2026, YearStory.storyYear(LocalDate.of(2026, 12, 2)))
        assertEquals(2026, YearStory.storyYear(LocalDate.of(2027, 1, 1)))
        assertEquals(2026, YearStory.storyYear(LocalDate.of(2027, 1, 16)))   // no two-week-old "quiet year"
        assertEquals(2026, YearStory.storyYear(LocalDate.of(2027, 2, 28)))
        assertEquals(2027, YearStory.storyYear(LocalDate.of(2027, 3, 1)))
        assertEquals(2027, YearStory.storyYear(LocalDate.of(2027, 7, 4)))
    }

    @Test fun aYearBarelyBegunLooksAheadNotBack() {
        val s = build(listOf(gv(1)), emptyList(), today = LocalDate.of(2027, 3, 10), year = 2027) { it.copy(petName = "Mochi") }
        assertTrue(s.quiet && s.partial && s.fresh)
        assertTrue(s.introLine(), s.introLine().contains("just getting started"))
        assertTrue(s.outroLine(), s.outroLine().contains("Plenty of year"))
        assertFalse(s.outroLine().contains("resting"))
        assertTrue(s.petLine()!!, s.petLine()!!.contains("year ahead"))
        // A whole quiet year is still told gently, as a restful one.
        assertFalse(build(listOf(gv(1)), emptyList()).fresh)
    }

    // ------------------------------------------------------------------ empty and tiny years

    @Test fun emptyYearIsShortAndKind() {
        val s = build(listOf(gv(1), gv(2)), emptyList())
        assertTrue(s.quiet)
        assertEquals(listOf(Slide.Intro, Slide.Quiet, Slide.Outro, Slide.Poster), s.slides)
        assertEquals(0, s.minutes); assertNull(s.goty); assertNull(s.busiest); assertNull(s.since)
        assertTrue(YearStory.posterStats(s).isEmpty())   // no zeros on the poster
        assertTrue(s.outroLine().contains("resting"))
        // Never guilt: nothing in the words counts games you didn't play.
        listOf(s.introLine(), s.hoursLine(), s.outroLine()).forEach { assertFalse(it, it.contains("only") || it.contains("unplayed")) }
    }

    @Test fun emptyYearStillShowsTheCompanion() {
        val s = build(emptyList(), emptyList()) { it.copy(petName = "Mochi") }
        assertEquals(listOf(Slide.Intro, Slide.Quiet, Slide.Pet, Slide.Outro, Slide.Poster), s.slides)
        assertTrue(s.petLine()!!.startsWith("Mochi"))
    }

    @Test fun tinyYearCelebratesWhatHappened() {
        // One game, half an hour, one day: hours and a game of the year, but no top list, months chart or rhythm.
        val s = build(listOf(gv(7, "Celeste", playtime = 130)), listOf(snap(7, 2026, 1, 5, 100), tick(2026, 3, 2), snap(7, 2026, 3, 3, 130)))
        assertFalse(s.quiet)
        assertEquals(30, s.minutes)
        assertEquals(listOf(Slide.Intro, Slide.Hours, Slide.Goty, Slide.Outro, Slide.Poster), s.slides)
        assertEquals("Every minute of it counted.", s.hoursLine())
        assertNull(s.hoursSub())
        assertEquals(listOf("1" to "game played"), YearStory.posterStats(s))
    }

    // ------------------------------------------------------------------ a full year

    @Test fun fullYearHoursTopGamesMonthsAndNewGames() {
        val games = listOf(gv(1, "Stardew Valley", playtime = 9000), gv(2, "Hades", playtime = 3000), gv(3, "Celeste", playtime = 300),
            gv(4, "Wallpaper Engine", root = Genres.ROOT_TOOLS, playtime = 99999), gv(5, "Portal 2", playtime = 900))
        val snaps = listOf(
            // Baselines from last year: not play this year.
            snap(1, 2025, 12, 20, 5000), snap(2, 2025, 12, 20, 2400), snap(3, 2025, 12, 20, 0), snap(4, 2025, 12, 20, 90000), snap(5, 2025, 12, 20, 900),
            // Syncs the day before each rise (two days before the last), so each one's play lands in its own month.
            tick(2026, 1, 9), tick(2026, 2, 9), tick(2026, 3, 4), tick(2026, 3, 18), tick(2026, 4, 6), tick(2026, 5, 4),
            snap(1, 2026, 1, 10, 6000), snap(1, 2026, 3, 5, 7000), snap(1, 2026, 3, 20, 9000),   // 4000 min, 3000 of it in March
            snap(2, 2026, 2, 10, 2700), snap(2, 2026, 4, 7, 3000),                              // 600 min (never two months away)
            snap(3, 2026, 5, 5, 300),                                                            // first ever play: new this year
            snap(4, 2026, 6, 1, 99999),                                                          // a tool: never counted
            tick(2027, 1, 1), snap(1, 2027, 1, 2, 9500),                                         // next year: ignored
        )
        val s = build(games, snaps)
        assertEquals(4000 + 600 + 300, s.minutes)
        assertEquals(listOf(1, 2, 3), s.top.map { it.first.appid })
        assertEquals(1 to 4000, s.goty!!.first.appid to s.goty!!.second)
        assertEquals(Month.MARCH to 3000, s.busiest)
        assertEquals(12, s.months.size)
        assertEquals(1000, s.months[0]); assertEquals(300, s.months[1]); assertEquals(300, s.months[3]); assertEquals(300, s.months[4]); assertEquals(0, s.months[5])
        assertNull(s.comeback)
        assertEquals(listOf(3), s.newGames.map { it.appid })
        assertEquals(6, s.playDays)
        assertNull(s.since)
        assertTrue(s.partial.not())   // December: the year, not "so far"
        assertEquals("Your 2026 in games", s.title())
        assertEquals(listOf(Slide.Intro, Slide.Hours, Slide.Goty, Slide.Top, Slide.Months, Slide.NewGames, Slide.Outro, Slide.Poster), s.slides)
        assertTrue(s.hoursLine(), s.hoursLine().contains("whole days") || s.hoursLine().contains("films"))
        assertEquals("On 6 different days, across 3 games.", s.hoursSub())
        assertTrue(s.busiestLine()!!.startsWith("March"))
        assertEquals("3" to "games played", YearStory.posterStats(s).first())
    }

    @Test fun earlierInTheYearItsSoFar() {
        val s = build(listOf(gv(1, playtime = 200)), listOf(snap(1, 2025, 6, 1, 0), snap(1, 2026, 4, 1, 200)), today = LocalDate.of(2026, 8, 1))
        assertTrue(s.partial)
        assertEquals("Your 2026 so far", s.title())
        assertEquals("So far this year you played", s.hoursKicker())
    }

    // ------------------------------------------------------------------ history that starts part-way through

    @Test fun midYearStartSaysSoHonestly() {
        val games = listOf(gv(1, "Hades", playtime = 1500).copy(firstSeen = at(2026, 6, 14)), gv(2, "Balatro", playtime = 240).copy(firstSeen = at(2026, 10, 3)))
        val snaps = listOf(
            snap(1, 2026, 6, 14, 1000),                                // the first sync: a baseline, however big
            snap(1, 2026, 6, 20, 1200), snap(1, 2026, 9, 1, 1500),
            snap(2, 2026, 10, 3, 240),                                 // bought later and played before the next sync: all new play
        )
        val s = build(games, snaps)
        assertEquals(YearMonth.of(2026, 6), s.since)
        assertEquals(500 + 240, s.minutes)
        assertEquals(listOf(2), s.newGames.map { it.appid })
        assertTrue(s.introLine(), s.introLine().contains("June"))
        // A game owned all along, whose first snapshot is late only because it never changed, isn't new play.
        val owned = build(listOf(games[0], games[1].copy(firstSeen = at(2026, 6, 14))), snaps)
        assertEquals(500, owned.minutes)
        assertTrue(owned.newGames.isEmpty())
        assertTrue(s.hoursKicker(), s.hoursKicker().contains("June"))
    }

    @Test fun historyFromEarlyJanuaryCountsAsTheWholeYear() {
        val s = build(listOf(gv(1, playtime = 100)), listOf(snap(1, 2026, 1, 6, 0), snap(1, 2026, 2, 1, 100)))
        assertNull(s.since)
        assertEquals("In 2026 you played", s.hoursKicker())
    }

    @Test fun brandNewHistoryFallsBackToSteamsLastPlayed() {
        // Installed in late November: no rises yet, but Steam knows what was played this year.
        val games = listOf(gv(1, "Elden Ring", playtime = 7000, lastPlayed = at(2026, 11, 20)), gv(2, "Hades", playtime = 3000, lastPlayed = at(2026, 4, 2)),
            gv(3, "Old Game", playtime = 500, lastPlayed = at(2024, 3, 3)), gv(4, "Unplayed"))
        val snaps = games.map { snap(it.appid, 2026, 11, 28, it.playtime) }
        val s = build(games, snaps)
        assertEquals(YearMonth.of(2026, 11), s.since)
        assertEquals(0, s.minutes)
        assertFalse(s.quiet)
        assertEquals(listOf(1, 2), s.played.map { it.appid })
        assertEquals(listOf(Slide.Intro, Slide.Played, Slide.Outro, Slide.Poster), s.slides)
    }

    // ------------------------------------------------------------------ the year boundary

    @Test fun januaryLooksBackAtLastYearWithExactBoundaries() {
        val today = LocalDate.of(2027, 1, 10)
        val games = listOf(gv(1, "Hades", playtime = 500))
        // Play between two syncs either side of midnight is split by the hour: half of each New Year's Eve window is in 2026.
        val snaps = listOf(snap(1, 2025, 12, 31, 100, h = 22), snap(1, 2026, 1, 1, 160, h = 2), snap(1, 2026, 12, 31, 300, h = 23),
            snap(1, 2027, 1, 1, 400, h = 1), snap(1, 2027, 1, 5, 500))
        val s = build(games, snaps, today = today, year = YearStory.storyYear(today)) {
            it.copy(sessions = listOf(YearStory.Session(1, at(2026, 12, 31, 22)), YearStory.Session(1, at(2027, 1, 2, 20))),
                badges = listOf("first_steps" to at(2026, 12, 31, 23, 59), "explorer" to at(2027, 1, 1, 0, 1)))
        }
        assertEquals(2026, s.year)
        assertFalse(s.partial)
        assertEquals(30 + 140 + 50, s.minutes)  // 2 of 4 hours, all of the year, then 1 of 2 hours (Jan 5 2027 is next year's)
        assertEquals(1, s.sessions)
        assertEquals(listOf("first_steps"), s.trophies.map { it.id })
        assertNull(s.since)                      // history began the year before
        // And 2027 so far gets the other half of New Year's Eve, plus January.
        assertEquals(50 + 100, build(games, snaps, today = today, year = 2027).minutes)
    }

    @Test fun aLongGapOverNewYearIsSplitFairlyAcrossMonthsAndYears() {
        // Synced on November 20th, then not again until January 4th: 450 minutes over 45 days, 10 a day.
        val games = listOf(gv(1, "Hades", playtime = 1500))
        val snaps = listOf(snap(1, 2026, 11, 20, 1000, h = 0), snap(1, 2027, 1, 4, 1450, h = 0), snap(1, 2027, 1, 10, 1500, h = 0))
        val y26 = build(games, snaps, today = LocalDate.of(2027, 1, 20), year = 2026)
        assertEquals(110 + 310, y26.minutes)
        assertEquals(110, y26.months[10]); assertEquals(310, y26.months[11])
        assertEquals(Month.DECEMBER to 310, y26.busiest)
        // Nobody can say which days those were, so a long gap adds no "days of play".
        assertEquals(0, y26.playDays)
        val y27 = build(games, snaps, today = LocalDate.of(2027, 1, 20), year = 2027)
        assertEquals(30 + 50, y27.minutes)
        assertEquals(80, y27.months[0])
    }

    // ------------------------------------------------------------------ playtime that can't be play

    @Test fun aGameThatAppearsLateIsntALifetimeOfPlay() {
        val start = snap(1, 2025, 6, 1, 100)   // the history begins
        // Bought (or a new account) on May 1st, already at 5000 minutes; the sync before was the evening of April 30th.
        val late = gv(2, "Elden Ring", playtime = 5000).copy(firstSeen = at(2026, 5, 1))
        val s = build(listOf(gv(1), late), listOf(start, tick(2026, 1, 1, 0), snap(1, 2026, 4, 30, 160, h = 18), snap(2, 2026, 5, 1, 5000)))
        assertEquals("at most the 18 hours since the last sync", 60 + 18 * 60, s.minutes)
        assertEquals(listOf(2), s.newGames.map { it.appid })

        // Another Steam account: a whole library turning up at once, all played before. That's a baseline, not play.
        val others = (10..14).map { gv(it, playtime = 3000).copy(firstSeen = at(2026, 5, 1)) }
        val switched = build(listOf(gv(1)) + others, listOf(start, tick(2026, 4, 30)) + others.map { snap(it.appid, 2026, 5, 1, 3000) })
        assertEquals(0, switched.minutes)
        assertTrue(switched.newGames.isEmpty())

        // A rise bigger than the time that passed is cut to it, and two games can't share more than that time either.
        val capped = build(listOf(gv(1), gv(3)), listOf(start, snap(3, 2025, 6, 1, 0), tick(2026, 2, 1), snap(1, 2026, 2, 2, 5100)))
        assertEquals(24 * 60, capped.minutes)
        val shared = build(listOf(gv(1), gv(3)), listOf(start, snap(3, 2025, 6, 1, 0), tick(2026, 2, 1), snap(1, 2026, 2, 2, 1100), snap(3, 2026, 2, 2, 1000)))
        assertEquals(24 * 60, shared.minutes)
        assertEquals(720, shared.top.first { it.first.appid == 1 }.second)
    }

    @Test fun aDropAndTheWayBackUpArentPlay() {
        // Another account shows a lower playtime for a while; coming back to 1000 isn't play, only the 100 after it is.
        val snaps = listOf(snap(1, 2026, 1, 1, 1000, h = 0), snap(1, 2026, 2, 1, 200), snap(1, 2026, 3, 1, 1000), snap(1, 2026, 4, 1, 1100))
        assertEquals(100, build(listOf(gv(1)), snaps).minutes)
        // "Your week" uses the same rule.
        assertEquals(mapOf(1 to 100), Logic.playedMinutesBetween(snaps, at(2026, 1, 1, 0), at(2027, 1, 1, 0)))
        assertEquals(mapOf(1 to 300), Logic.playedMinutesBetween(listOf(snap(1, 2026, 1, 1, 0), snap(1, 2026, 1, 2, 100), snap(1, 2026, 1, 3, 50), snap(1, 2026, 1, 4, 300)),
            at(2026, 1, 1, 0), at(2027, 1, 1, 0)))
    }

    @Test fun shorterInputsGiveTheSameStory() {
        // The database hands over only each game's best playtime before the year, plus when the history began and the
        // last sync before the year: the story must come out the same as from every snapshot.
        val games = listOf(gv(1, "Hades", playtime = 2000), gv(2, "Celeste", playtime = 900), gv(3, "Tunic", playtime = 400).copy(firstSeen = at(2026, 2, 3)))
        val all = listOf(
            snap(1, 2024, 3, 1, 100), snap(1, 2025, 1, 5, 800), snap(1, 2025, 4, 1, 300), snap(1, 2025, 4, 9, 800), snap(2, 2024, 3, 1, 0), tick(2025, 12, 30),
            tick(2026, 2, 2), snap(3, 2026, 2, 3, 120), snap(1, 2026, 2, 3, 950), snap(2, 2026, 6, 6, 400), snap(1, 2026, 12, 20, 1500), snap(2, 2027, 1, 3, 900), snap(1, 2027, 2, 1, 2000),
        )
        val first = all.minOf { it.at }
        val yStart = at(2026, 1, 1, 0); val yEnd = at(2027, 1, 1, 0)
        val next = all.filter { it.at >= yEnd }.minOf { it.at }
        val base = all.filter { it.at < yStart }.groupBy { it.appid }.map { (_, rows) -> val top = rows.maxOf { it.playtime }; rows.filter { it.playtime == top }.minBy { it.at } }
        val short = base + all.filter { it.at in yStart..next }
        val full = build(games, all)
        val fromShort = build(games, short.shuffled(java.util.Random(4))) { it.copy(firstSync = first, syncBeforeYear = all.filter { it.at < yStart }.maxOf { it.at }) }
        assertEquals(full.copy(slides = emptyList()), fromShort.copy(slides = emptyList()))
        assertEquals(full.slides, fromShort.slides)
        assertTrue(full.minutes > 0)
        assertEquals(listOf(2, 3), full.newGames.map { it.appid })
        assertEquals(1, full.comeback!!.game.appid)
    }

    // ------------------------------------------------------------------ rhythm, comebacks, achievements, collection

    @Test fun rhythmNeedsAFewSessions() {
        // Saturdays (Jan 3, 10, 17, 24, 31 2026) in the evening, plus one Tuesday morning.
        val sats = listOf(3, 10, 17, 24, 31).map { YearStory.Session(1, at(2026, 1, it, 19)) } + YearStory.Session(1, at(2026, 1, 6, 8))
        val s = build(listOf(gv(1)), emptyList()) { it.copy(sessions = sats) }
        assertEquals(DayOfWeek.SATURDAY, s.weekday)
        assertEquals(YearStory.TimeOfDay.Evening, s.timeOfDay)
        assertTrue(Slide.Rhythm in s.slides)
        assertTrue(s.rhythmLine(), s.rhythmLine() == "Saturday evenings were your time to play.")
        val few = build(listOf(gv(1)), emptyList()) { it.copy(sessions = sats.take(3)) }
        assertNull(few.weekday); assertNull(few.timeOfDay); assertFalse(Slide.Rhythm in few.slides)
    }

    @Test fun comebackAfterALongBreakButNotAfterALongGapBetweenSyncs() {
        val games = listOf(gv(1, "Hollow Knight", playtime = 900), gv(2, "Stardew", playtime = 2000), gv(3, "Terraria", playtime = 500))
        val snaps = listOf(
            snap(1, 2026, 1, 1, 600, h = 0), snap(1, 2026, 1, 20, 700),                  // played in January…
            snap(2, 2026, 1, 1, 1000, h = 0), snap(2, 2026, 2, 1, 1200), snap(2, 2026, 6, 1, 1500), snap(2, 2026, 9, 1, 1900),   // (the app kept syncing)
            snap(1, 2026, 9, 2, 900),                                                    // …and again in September: a comeback
        )
        val s = build(games, snaps)
        val c = s.comeback!!
        assertEquals(1, c.game.appid)
        assertTrue("${c.awayDays}", c.awayDays!! >= 200)
        assertEquals(300, c.minutes)
        assertTrue(Slide.Comeback in s.slides)

        // A game paused for two months mid-year loses to one picked up again after much longer, however much it was played.
        val both = build(games + gv(4, "Elden Ring", playtime = 9000), snaps + listOf(snap(4, 2026, 1, 1, 0, h = 0), snap(4, 2026, 3, 1, 3000), snap(4, 2026, 6, 2, 9000)))
        assertEquals(1, both.comeback!!.game.appid)

        // Only one sync in eight months: the play could have been any time, so it isn't called a comeback.
        val sparse = build(games, listOf(snap(3, 2025, 12, 1, 100), snap(3, 2026, 8, 1, 500)))
        assertNull(sparse.comeback)
    }

    @Test fun loggedComebackCountsWhenTheHistoryCantTell() {
        val s = build(listOf(gv(1, "Hades", playtime = 100)), listOf(snap(1, 2026, 3, 1, 50), snap(1, 2026, 3, 9, 100))) {
            it.copy(comebacks = listOf(YearStory.Event(1, at(2026, 3, 9)), YearStory.Event(1, at(2025, 3, 9))))
        }
        assertEquals(1, s.comeback!!.game.appid)
        assertNull(s.comeback!!.awayDays)
    }

    @Test fun achievementsThisYearWithTheRarest() {
        val games = listOf(gv(1, "Hades"), gv(2, "Celeste"))
        val s = build(games, emptyList()) {
            it.copy(achievements = listOf(
                YearStory.Ach(1, "Escaped", at(2026, 2, 2), 12.5f), YearStory.Ach(2, "Golden Strawberry", at(2026, 5, 5), 1.2f),
                YearStory.Ach(2, "Old one", at(2025, 5, 5), 0.1f), YearStory.Ach(1, "Unknown pct", at(2026, 6, 6)),
            ), achLogged = 2)
        }
        assertEquals(3, s.achievements)
        assertEquals("Golden Strawberry", s.rarest!!.second.name)
        assertEquals(2, s.rarest!!.first.appid)
        assertFalse(s.quiet)
        assertTrue(Slide.Achievements in s.slides)
        // The app's own log is used when Steam's unlock times aren't stored.
        assertEquals(4, build(games, emptyList()) { it.copy(achLogged = 4) }.achievements)
    }

    @Test fun collectionAndCompanionMilestones() {
        val games = listOf(gv(1, "Hades"), gv(2, "Celeste"))
        val s = build(games, emptyList()) {
            it.copy(badges = listOf("first_steps" to at(2026, 3, 3), "nope" to at(2026, 3, 4)), newCards = 12, newFoils = 2, packs = 5,
                seasonStars = listOf(YearMonth.of(2026, 10), YearMonth.of(2025, 10)), champions = listOf(YearStory.Event(2, at(2026, 4, 4)), YearStory.Event(2, at(2026, 5, 5))),
                finished = listOf(YearStory.Event(1, at(2026, 9, 9)), YearStory.Event(2, at(2025, 9, 9))),
                xpBefore = 0, xpYear = 1400, petName = "Pip")
        }
        assertEquals(listOf("first_steps"), s.trophies.map { it.id })      // unknown ids are skipped
        assertEquals(listOf(YearMonth.of(2026, 10)), s.stars)
        assertEquals(listOf(2), s.champions.map { it.appid })
        assertEquals(listOf(1), s.finished.map { it.appid })
        assertEquals(0, s.petStageStart); assertEquals(2, s.petStageEnd)
        assertTrue(s.petLine()!!, s.petLine()!!.contains("grew from Egg to Fluff"))
        assertTrue(s.levelsGained > 0)
        assertTrue(Slide.Collection in s.slides && Slide.Pet in s.slides && Slide.Finished in s.slides)
        assertNotNull(YearStory.posterStats(s).firstOrNull { it.second == "game finished" })
    }
}
