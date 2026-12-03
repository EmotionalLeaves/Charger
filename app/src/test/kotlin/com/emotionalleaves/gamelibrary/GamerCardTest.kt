package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.GamerCard
import com.emotionalleaves.gamelibrary.domain.GamerCard.Stat
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.YearStory.TimeOfDay
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 🪪 Your gamer card: which stats show, the three games, the vibe line, the copied text and the saved choices. */
class GamerCardTest {
    private fun g(id: Int, play: Int, root: String = "Games", name: String = "Game $id") = GameView(id, name, play, 0, root, "RPGs")

    @Test fun statsAreChosenUpToFourAndNeverNone() {
        var s = listOf("hours_year")
        s = GamerCard.toggleStat(s, "finished"); s = GamerCard.toggleStat(s, "rarest"); s = GamerCard.toggleStat(s, "trophies")
        assertEquals(listOf("hours_year", "finished", "rarest", "trophies"), s)
        assertEquals(s, GamerCard.toggleStat(s, "cards"))                       // a fifth doesn't fit
        assertEquals(listOf("hours_year", "rarest", "trophies"), GamerCard.toggleStat(s, "finished"))
        assertEquals(listOf("cards"), GamerCard.toggleStat(listOf("cards"), "cards"))   // the last one stays
    }

    @Test fun shownStatsKeepTheChosenOrderAndSkipWhatHasNoData() {
        val n = GamerCard.Numbers(year = 2026, minutesYear = 7710, finished = 1, rarest = null, trophies = 9, played = 12, owned = 30, topGenre = "RPGs")
        val shown = GamerCard.shown(listOf("trophies", "rarest", "hours_year", "bogus", "tried"), n)
        assertEquals(listOf(Stat.Trophies, Stat.HoursYear, Stat.Tried), shown.map { it.stat })
        assertEquals("128 h", shown[1].value); assertEquals("played in 2026", shown[1].label)
        assertEquals("40%", shown[2].value)
        assertEquals("game finished", GamerCard.show(Stat.Finished, n)!!.label)   // singular
        assertEquals("1 trophy", GamerCard.show(Stat.Trophies, n.copy(trophies = 1))!!.let { "${it.value} ${it.label}" })
        assertNull(GamerCard.show(Stat.Tried, n.copy(owned = 0)))
        val rare = GamerCard.show(Stat.Rarest, n.copy(rarest = GamerCard.Rare("Hades", "Escaped", 0.84f)))!!
        assertEquals("0.8%", rare.value); assertEquals("Escaped · Hades", rare.detail)
        assertEquals("5%", GamerCard.pct(5f)); assertEquals("37%", GamerCard.pct(36.6f)); assertEquals("45 min", GamerCard.hours(45))
    }

    @Test fun topGamesAreYourChoicesThenYourMostPlayed() {
        val lib = listOf(g(1, 100), g(2, 900), g(3, 0), g(4, 500), g(5, 9999, root = Genres.ROOT_TOOLS), g(6, 50))
        assertEquals(listOf(2, 4, 1), GamerCard.topGames(lib, emptyList()).map { it.appid })      // tools never count
        assertEquals(listOf(3, 2, 4), GamerCard.topGames(lib, listOf(3, 77)).map { it.appid })   // a game you no longer have is skipped
        assertEquals(listOf(6, 1, 2), GamerCard.topGames(lib, listOf(6, 1, 2, 4)).map { it.appid })
        assertEquals(listOf(3, 7), GamerCard.topGames(listOf(g(3, 0), g(7, 0)), emptyList()).map { it.appid })   // nothing played yet
    }

    @Test fun vibeLineReadsNaturally() {
        assertEquals("Cozy evening explorer", GamerCard.vibe(listOf("Farming Sim", "Pixel Graphics"), TimeOfDay.Evening, "Explorer").line)
        // "Cozy … cozy wanderer" would say it twice.
        assertEquals("Cozy night-owl wanderer", GamerCard.vibe(listOf("Cozy"), TimeOfDay.Night, "Cozy Wanderer").line)
        assertEquals("Fearless deep diver", GamerCard.vibe(listOf("Souls-like", "RPG"), null, "Deep Diver").line)
        assertEquals("Morning player", GamerCard.vibe(listOf("Unheard Of"), TimeOfDay.Morning, null).line)
        assertEquals("Just getting started", GamerCard.vibe(emptyList(), null, null).line)
        val v = GamerCard.vibe(listOf("Story Rich"), TimeOfDay.Afternoon, "Completionist")
        assertEquals("Story-loving afternoon completionist", v.line)
        assertEquals(3, v.why.size); assertTrue(v.why[0].contains("Story Rich"))
    }

    @Test fun usualTimeNeedsAHabit() {
        assertNull(GamerCard.usualTime(listOf(20, 21)))                         // too few to say
        assertEquals(TimeOfDay.Evening, GamerCard.usualTime(listOf(19, 20, 21, 9, 14)))
        assertNull(GamerCard.usualTime(listOf(8, 13, 19, 23, 9, 14, 20, 1)))     // spread evenly: no habit
        assertEquals(TimeOfDay.Night, GamerCard.usualTime(listOf(23, 0, 1, 2, 13)))
    }

    @Test fun settingsSurviveARoundTripAndBadDataGivesDefaults() {
        val s = GamerCard.Settings(listOf(5, 5, 6, 7, 8), listOf("cards", "nope", "cards", "finished"), 0xFF8B5CF6L, "theme:Nebula",
            "  Touch grass, then play more grass games okay", GamerCard.Style.Paper)
        val back = GamerCard.Settings.from(s.toJson())
        assertEquals(listOf(5, 6, 7), back.games)
        assertEquals(listOf("cards", "finished"), back.stats)
        assertEquals(0xFF8B5CF6L, back.color); assertEquals("theme:Nebula", back.colorFrom)
        assertEquals(GamerCard.MOTTO_MAX, back.motto.length); assertFalse(back.motto.startsWith(" "))
        assertEquals(GamerCard.Style.Paper, back.style)
        // Saved as text (an older backup) reads the same.
        assertEquals(back, GamerCard.Settings.from(JsonPrimitive(s.toJson().toString())))
        assertEquals(GamerCard.Settings(), GamerCard.Settings.from(null))
        assertEquals(GamerCard.Settings(), GamerCard.Settings.from(JsonPrimitive("{oops")))
        assertEquals(GamerCard.DEFAULT_STATS, GamerCard.Settings.from(kotlinx.serialization.json.Json.parseToJsonElement("""{"stats":[]}""")).stats)
        assertEquals(GamerCard.Style.Holo, GamerCard.Style.of("chrome"))
    }

    @Test fun mottoIsOneLineAndNeverCutsAnEmoji() {
        assertEquals("gg ez", GamerCard.cleanMotto("gg\n  ez"))
        val m = GamerCard.cleanMotto("🎮".repeat(50))
        assertEquals(GamerCard.MOTTO_MAX, m.codePointCount(0, m.length))
        assertTrue(m.endsWith("🎮"))
    }

    @Test fun machineLineAndProfileText() {
        assertEquals("GL<PLAYER<<DAFFY<DERP<<LV12<<2026<<<<<<<", GamerCard.machineLine("Daffy Derp", 12, 2026))
        assertEquals("GL<PLAYER<<ZOE<<LV3<<2026", GamerCard.machineLine("zoë!", 3, 2026, length = 25))
        assertTrue(GamerCard.machineLine("ツ", 1, 2026).contains("<<PLAYER<<LV1"))
        val shown = GamerCard.shown(listOf("hours_year", "trophies"), GamerCard.Numbers(year = 2026, minutesYear = 600, trophies = 3))
        val t = GamerCard.profileText("Daffy", Gamify.levelFor(0), "Cozy evening explorer", "gg", shown, listOf("Hades", "Celeste"))
        assertEquals(listOf("🪪 Daffy · Level 1 Couch Rookie", "Cozy evening explorer", "“gg”", "⏱️ 10 h played in 2026 · 🏆 3 trophies",
            "Top games: Hades, Celeste", "Made with Game Library"), t.lines())
        assertFalse(GamerCard.profileText("", Gamify.levelFor(0), "x", "", emptyList(), emptyList()).contains("“"))
    }
}
