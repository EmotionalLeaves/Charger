package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.Journey
import com.emotionalleaves.gamelibrary.domain.Trophies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth
import java.time.ZoneOffset

class TrophyTest {
    private val utc = ZoneOffset.UTC

    @Test fun earnedMedalsComeFirstNewestFirstThenClosestToEarn() {
        val t = Gamify.Totals(sessionsDone = 1, cozySessions = 4, moodChecks = 1)
        val slots = Trophies.slots(mapOf("first_steps" to 100L, "finisher" to 300L), t)
        assertEquals(Gamify.BADGES.size, slots.size)
        assertEquals(listOf("finisher", "first_steps"), slots.take(2).map { it.badge.id })
        assertTrue(slots.take(2).all { it.earned })
        // 4 of 5 cozy sessions is the closest of the rest.
        assertEquals("cozy_soul", slots[2].badge.id)
        assertFalse(slots[2].earned)
        assertEquals(4 to 5, slots[2].have to slots[2].goal)
    }

    @Test fun hintsAreKindAndShowProgressOnlyOnceStarted() {
        val cozy = Gamify.BADGE_BY_ID.getValue("cozy_soul")
        assertEquals("Play 5 cozy sessions", Trophies.hint(Trophies.Slot(cozy, null, 0, 5)))
        assertEquals("Play 5 cozy sessions · 2 of 5", Trophies.hint(Trophies.Slot(cozy, null, 2, 5)))
        val finisher = Gamify.BADGE_BY_ID.getValue("finisher")
        assertEquals(finisher.desc, Trophies.hint(Trophies.Slot(finisher, null, 0, 1)))
        assertEquals("Play 5 cozy sessions · on its way", Trophies.hint(Trophies.Slot(cozy, null, 5, 5)))
    }

    @Test fun plaquesAreFinishedGamesNewestFirstWithUndatedLast() {
        val games = listOf(
            GameView(1, "Zelda-like", 600, 0, "r", "g", status = "Finished"),
            GameView(2, "Alpha", 30, 0, "r", "g", status = "Finished"),
            GameView(3, "Beta", 90, 0, "r", "g", status = "Finished"),
            GameView(4, "Still going", 90, 0, "r", "g", status = "Playing"),
        )
        val p = Trophies.plaques(games, mapOf(1 to 1000L, 3 to 5000L, 4 to 9000L))
        assertEquals(listOf(3, 1, 2), p.map { it.appid })
        assertNull(p.last().finishedAt)
        // A finished game without a date never shows a made-up one.
        assertEquals("Finished. Every ending counts.", Trophies.exhibit(p.last(), utc).lines.first())
        assertEquals("Finished 1 Jan 1970", Trophies.exhibit(p[0], utc).lines.first())
    }

    @Test fun gemsAreTheSixRarestEachOnce() {
        fun g(app: Int, name: String, pct: Float) = Trophies.Gem(app, "Game $app", name, "", "", pct, 0)
        val owned = listOf(g(1, "A", 40f), g(1, "B", 2.1f), g(2, "C", 0.4f), g(2, "C", 0.4f), g(3, "D", -1f), g(3, "E", 12f),
            g(4, "F", 60f), g(4, "G", 9f), g(5, "H", 33f), g(5, "I", 80f))
        val gems = Trophies.gems(owned)
        assertEquals(listOf("C", "B", "G", "E", "H", "A"), gems.map { it.name })
    }

    @Test fun rarityWordsAndPercentLabels() {
        assertEquals("only 2.1% of players", Trophies.pctLabel(2.1f))
        assertEquals("only 3% of players", Trophies.pctLabel(3.0f))
        assertEquals("only 12% of players", Trophies.pctLabel(12.7f))
        assertEquals("fewer than 0.1% of players", Trophies.pctLabel(0.05f))
        assertEquals("64% of players", Trophies.pctLabel(64f))
        assertEquals(Trophies.Rarity.Mythic, Trophies.rarity(0.5f))
        assertEquals(Trophies.Rarity.Legendary, Trophies.rarity(2.1f))
        assertEquals(Trophies.Rarity.Uncommon, Trophies.rarity(70f))
        val e = Trophies.exhibit(Trophies.Gem(1, "Hades", "Rare", "Beat it", "", 2.1f, 0), utc)
        assertEquals("Legendary find", e.kicker)
        assertTrue(e.lines.contains("Only 2.1% of players have this"))
    }

    @Test fun starsAreParsedSortedAndUnique() {
        val s = Trophies.stars(listOf("2026-11", "garbage", "2026-02", "2026-11"))
        assertEquals(listOf(YearMonth.of(2026, 2), YearMonth.of(2026, 11)), s.map { it.month })
        assertEquals(Journey.season(YearMonth.of(2026, 11)).name, s[1].season.name)
        assertEquals("November 2026", Trophies.exhibit(s[1]).lines.last())
    }

    @Test fun championsNeedAGameStillInTheLibrary() {
        val c = Trophies.champions(listOf(1 to 10L, 2 to 20L), mapOf(2 to "Hades"))
        assertEquals(listOf("Hades"), c.map { it.name })
    }

    @Test fun lockedTrophyExhibitIsGentle() {
        val b = Gamify.BADGE_BY_ID.getValue("explorer")
        val e = Trophies.exhibit(Trophies.Slot(b, null, 2, 5), utc)
        assertFalse(e.earned)
        assertEquals("Still to come", e.kicker)
        assertTrue(e.lines.contains("2 of 5 so far"))
        val won = Trophies.exhibit(Trophies.Slot(b, 0L, 5, 5), utc)
        assertEquals("Silver trophy", won.kicker)
        assertTrue(won.lines.contains("Earned 1 Jan 1970"))
    }
}
