package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.Ask
import com.emotionalleaves.gamelibrary.domain.Feel
import com.emotionalleaves.gamelibrary.domain.Feel.Check
import com.emotionalleaves.gamelibrary.domain.Feel.Daypart
import com.emotionalleaves.gamelibrary.domain.Feel.Length
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.random.Random

/** 🌤️ What lifts you: lifts per game, group, length and time of day, comfort games, and the plain words for them. */
class FeelTest {
    private val zone = ZoneOffset.UTC
    private val day0 = LocalDate.of(2026, 9, 1)

    /** A session on day [d] at [hour] (UTC) that really lasted [min] minutes. */
    private fun c(appid: Int, before: Int?, after: Int?, d: Int = 0, hour: Int = 20, min: Int = 30, planned: Int = 30): Check {
        val start = day0.plusDays(d.toLong()).atTime(hour, 0).toEpochSecond(zone)
        return Check(appid, start, start + min * 60L, planned, before, after)
    }

    private val INFO = mapOf(
        1 to Feel.Info("Stardew Valley", "Farming & Life Sims"),
        2 to Feel.Info("Hades", "Roguelikes & Roguelites"),
        3 to Feel.Info("Elden Ring", "RPGs"),
        4 to Feel.Info("Spiritfarer", "Farming & Life Sims"),
    )

    @After fun reset() { Logic.comfortHints = emptySet(); Logic.feelHints = emptyMap() }

    @Test fun nothingWithoutMoods() {
        val r = Feel.build(emptyList(), INFO, zone)
        assertFalse(r.enough); assertEquals(0, r.checks); assertTrue(r.lines.isEmpty()); assertTrue(r.comfort.isEmpty())
        // Sessions with no faces, or only the one before (or after), don't count at all.
        val half = (0 until 20).map { c(1, 2, null, it) } + (0 until 20).map { c(1, null, 4, it) } + (0 until 5).map { c(1, null, null, it) }
        val r2 = Feel.build(half, INFO, zone)
        assertFalse(r2.enough); assertEquals(0, r2.checks)
        assertTrue(Feel.comfort(half, INFO).isEmpty())
    }

    @Test fun tinyDataSaysNothingYet() {
        val seven = (0 until 7).map { c(1, 2, 5, it) }
        val r = Feel.build(seven, INFO, zone)
        assertFalse("seven isn't enough", r.enough); assertEquals(7, r.checks)
        assertTrue(r.games.isEmpty()); assertTrue(r.lines.isEmpty())
        assertTrue(Feel.comfort(seven).isEmpty())
        assertTrue(Feel.build(seven + c(1, 2, 5, 8), INFO, zone).enough)
        // Out-of-range faces (a bad import) are ignored, not counted.
        assertFalse(Feel.usable(c(1, 0, 4))); assertFalse(Feel.usable(c(1, 3, 6)))
    }

    @Test fun perGameLiftAndHowOften() {
        // Stardew: 5 of 6 better. Hades: 2 sessions only (not enough to say). Elden Ring: 3, about the same.
        val checks = listOf(c(1, 2, 4, 0), c(1, 3, 4, 1), c(1, 2, 3, 2), c(1, 3, 5, 3), c(1, 1, 3, 4), c(1, 4, 4, 5),
            c(2, 3, 4, 6), c(2, 3, 4, 7), c(3, 3, 3, 8), c(3, 4, 3, 9), c(3, 3, 4, 10))
        val r = Feel.build(checks, INFO, zone)
        assertTrue(r.enough); assertEquals(11, r.checks)
        assertEquals(listOf(1, 3), r.games.map { it.appid })
        val s = r.games[0].stat
        assertEquals(6, s.n); assertEquals(5, s.better); assertEquals(1, s.same); assertEquals(0, s.lower)
        assertEquals(8.0 / 6, s.lift, 1e-9)
        assertEquals(15.0 / 6, s.before, 1e-9); assertEquals(23.0 / 6, s.after, 1e-9)
        assertTrue(r.lines.any { it.text == "Stardew Valley usually leaves you feeling better — 5 of 6 times" && it.appid == 1 })
        assertFalse("never a line about a game that doesn't lift you", r.lines.any { "Elden Ring" in it.text })
        assertEquals("Play left you feeling better 8 of 11 times", r.lines.first().text)
    }

    @Test fun tiesBreakTheSameWayEveryTime() {
        // Two games with identical lifts: more check-ins first, then by name.
        val a = (0 until 4).map { c(1, 2, 4, it) }
        val b = (0 until 4).map { c(4, 2, 4, it + 10) }
        val r = Feel.build(a + b, INFO, zone)
        assertEquals(listOf("Spiritfarer", "Stardew Valley").sorted(), r.games.map { it.name })
        assertEquals(r.games, Feel.build((b + a).shuffled(Random(1)), INFO, zone).games)
        val more = Feel.build(a + b + c(1, 2, 4, 30), INFO, zone)
        assertEquals("the same lift: more check-ins first", "Stardew Valley", more.games.first().name)
    }

    @Test fun sessionLengthSweetSpot() {
        assertEquals(Length.QUICK, Length.of(19)); assertEquals(Length.SHORT, Length.of(20)); assertEquals(Length.SHORT, Length.of(44))
        assertEquals(Length.MEDIUM, Length.of(45)); assertEquals(Length.MEDIUM, Length.of(89)); assertEquals(Length.LONG, Length.of(90))
        // Real length when it ended; the plan when it never did, or when it was left running for a day.
        assertEquals(30, Feel.minutes(c(1, 3, 4, min = 30, planned = 15)))
        assertEquals(15, Feel.minutes(Check(1, 1000, null, 15, 3, 4)))
        assertEquals(15, Feel.minutes(Check(1, 1000, 1000 + 20 * 3600, 15, 3, 4)))
        assertEquals(15, Feel.minutes(Check(1, 1000, 900, 15, 3, 4)))
        val short = (0 until 5).map { c(1, 2, 4, it, min = 30) }
        val long = (0 until 5).map { c(3, 3, 3, it + 10, min = 120) }
        val r = Feel.build(short + long, INFO, zone)
        assertEquals(Length.SHORT, r.sweetSpot)
        assertTrue(r.lines.any { it.text == "Shorter sessions (20–45 min) tend to feel best" })
        // About the same lift at every length: no sweet spot.
        val tie = (0 until 5).map { c(1, 2, 4, it, min = 30) } + (0 until 5).map { c(1, 2, 4, it + 10, min = 120) }
        assertNull(Feel.build(tie, INFO, zone).sweetSpot)
        // Only one length with enough sessions: nothing to compare with.
        assertNull(Feel.build(short + short, INFO, zone).sweetSpot)
    }

    @Test fun timeOfDay() {
        assertEquals(Daypart.MORNING, Daypart.of(5)); assertEquals(Daypart.AFTERNOON, Daypart.of(12)); assertEquals(Daypart.EVENING, Daypart.of(21))
        assertEquals(Daypart.NIGHT, Daypart.of(22)); assertEquals(Daypart.NIGHT, Daypart.of(2))
        val eve = (0 until 5).map { c(1, 2, 4, it, hour = 19) }
        val morn = (0 until 4).map { c(1, 3, 3, it + 10, hour = 8) }
        val r = Feel.build(eve + morn, INFO, zone)
        assertEquals(Daypart.EVENING to Daypart.MORNING, r.bestTime)
        assertTrue(r.lines.any { it.text == "Evenings lift you more than mornings" })
        // The same in another time zone: the hours move, so the pattern does too.
        assertEquals("19:00 UTC is the next morning in Auckland", Daypart.MORNING to Daypart.EVENING,
            Feel.build(eve + morn, INFO, java.time.ZoneId.of("Pacific/Auckland")).bestTime)
        // A tie: nothing said.
        val tie = (0 until 4).map { c(1, 2, 4, it, hour = 19) } + (0 until 4).map { c(1, 2, 4, it + 10, hour = 8) }
        assertNull(Feel.build(tie, INFO, zone).bestTime)
    }

    @Test fun genreGroups() {
        // Farming & Life Sims (two games) lift; RPGs don't.
        val checks = (0 until 3).map { c(1, 2, 4, it) } + (0 until 3).map { c(4, 3, 4, it + 5) } + (0 until 4).map { c(3, 3, 3, it + 10) }
        val r = Feel.build(checks, INFO, zone)
        assertEquals("RPGs: one game, so not a group pattern", listOf("Farming & Life Sims"), r.groups.map { it.key })
        assertTrue(r.lines.any { it.text.startsWith("Farming & Life Sims tend to feel good") })
        val f = r.groups.first().stat
        assertEquals(6, f.n); assertEquals(6, f.better)
    }

    @Test fun comfortGamesLiftYouWhenYouStartLow() {
        val checks = listOf(
            // Stardew: 3 low starts, all lifted by 2: a comfort game.
            c(1, 1, 3, 0), c(1, 2, 4, 1), c(1, 2, 4, 2), c(1, 4, 4, 3),
            // Spiritfarer: 2 low starts, both lifted by 1: a comfort game, less sure.
            c(4, 2, 3, 4), c(4, 2, 3, 5), c(4, 3, 4, 6),
            // Hades lifts you on good days, but has only one low start: not (yet) a comfort game.
            c(2, 2, 4, 7), c(2, 4, 5, 8), c(2, 4, 5, 9),
            // Elden Ring: low starts that didn't lift.
            c(3, 2, 2, 10), c(3, 1, 3, 11), c(3, 2, 1, 12),
        )
        val r = Feel.build(checks, INFO, zone)
        assertEquals(listOf(1, 4), r.comfort.map { it.appid })
        assertEquals(listOf(1, 4), Feel.comfort(checks, INFO).map { it.appid })
        val s = r.comfort[0]
        assertEquals(3, s.lowStarts); assertEquals(3, s.lowLifted); assertEquals(2.0, s.lowLift, 1e-9)
        assertEquals("Lifted you 3 of 3 times you started low", Feel.comfortLine(s))
        assertTrue(Feel.comfortScore(r.comfort[0]) > Feel.comfortScore(r.comfort[1]))
        // Two of three low starts lifted is still reliable; one of two isn't.
        val g = r.comfort[0]
        assertTrue(Feel.isComfort(g.copy(lowStarts = 3, lowLifted = 2)))
        assertFalse(Feel.isComfort(g.copy(lowStarts = 2, lowLifted = 1)))
        assertFalse("a small lift isn't enough", Feel.isComfort(g.copy(lowLift = 0.5)))
    }

    @Test fun comfortTiesRankByLowDaysThenName() {
        val a = listOf(c(1, 2, 4, 0), c(1, 2, 4, 1), c(1, 3, 3, 2))
        val b = listOf(c(4, 2, 4, 3), c(4, 2, 4, 4), c(4, 3, 3, 5))
        val pad = (0 until 3).map { c(3, 3, 3, it + 10) }
        assertEquals(listOf(4, 1), Feel.comfort(a + b + pad, INFO).map { it.appid })   // Spiritfarer before Stardew Valley
        assertEquals(listOf(4, 1), Feel.comfort((b + pad + a).reversed(), INFO).map { it.appid })
    }

    @Test fun wordsStayKind() {
        val bad = listOf("should", "must", "score", "streak", "worse", "fail", "bad")
        val sets = listOf(
            (0 until 10).map { c(1, 2, 4, it) },
            (0 until 10).map { c(3, 4, 2, it) },
            (0 until 10).map { c(3, 3, 3, it) },
        )
        for (s in sets) for (l in Feel.build(s, INFO, zone).lines) for (w in bad) assertFalse(l.text, w in l.text.lowercase())
        assertEquals("🌧️", Feel.build(sets[1], INFO, zone).lines.single().emoji)
        assertTrue(Feel.build(sets[2], INFO, zone).lines.single().text.startsWith("Play has mostly been a steady place"))
    }

    private fun game(appid: Int, name: String, tags: List<String>, playtime: Int = 600) =
        GameView(appid, name, playtime, 0, Genres.ROOT_GAMES, Genres.groupFor(tags = tags), tags = tags)

    @Test fun lowDaysLeanOnComfortGames() {
        val stardew = game(1, "Stardew Valley", listOf("Farming Sim", "Life Sim", "Cozy", "Relaxing"))
        val elden = game(3, "Elden Ring", listOf("Souls-like", "Open World", "Dark Fantasy", "RPG"))
        val factorio = game(5, "Factorio", listOf("Automation", "Base Building", "Resource Management"))
        val lib = listOf(stardew, elden, factorio)
        // Without comfort games, a low day keeps to cozy ones.
        assertEquals(listOf(1), Logic.moodFilter(lib, "low").map { it.appid })
        Logic.comfortHints = setOf(5)
        assertEquals(listOf(1, 5), Logic.moodFilter(lib, "low").map { it.appid })
        assertEquals("It's often lifted you before 🌤️", Logic.pickReason(factorio, "low", lastNote = "built the red belts"))
        assertEquals("Last time: built the red belts", Logic.pickReason(factorio, null, lastNote = "built the red belts"))
        // A gentle nudge, not a guarantee: picked more often than its even share on low days.
        val picks = (0 until 400).map { Logic.pick(lib, "low", Random(it))!!.appid }
        assertTrue(picks.count { it == 5 } > 240)
        assertTrue("still variety", picks.count { it == 1 } > 40)
        // Ask: "I'm sad" ranks the comfort game first and says why.
        val q = Ask.parse("I'm sad")
        assertEquals(Ask.Energy.GENTLE, q.energy)
        Logic.comfortHints = setOf(1)
        val a = Ask.answer(lib, q, 1_780_000_000L)
        assertEquals(1, a.pick!!.game.appid)
        assertTrue(a.pick!!.why, a.pick!!.why.contains("it's often lifted you before"))
        Logic.comfortHints = emptySet()
        assertFalse(Ask.answer(lib, q, 1_780_000_000L).pick!!.why.contains("lifted"))
    }
}
