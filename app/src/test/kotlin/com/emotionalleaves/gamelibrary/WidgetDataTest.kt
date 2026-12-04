package com.emotionalleaves.gamelibrary

import androidx.compose.ui.graphics.Color
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Goal
import com.emotionalleaves.gamelibrary.domain.Plan
import com.emotionalleaves.gamelibrary.domain.PlaySession
import com.emotionalleaves.gamelibrary.ui.Shades
import com.emotionalleaves.gamelibrary.widget.NextStepPick
import com.emotionalleaves.gamelibrary.widget.SessionCard
import com.emotionalleaves.gamelibrary.widget.WidgetArtCrop
import com.emotionalleaves.gamelibrary.widget.WidgetLook
import com.emotionalleaves.gamelibrary.widget.WidgetPicks
import com.emotionalleaves.gamelibrary.widget.Widgets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import kotlin.random.Random

/** Widgets 2.0: what each home-screen widget chooses to show (pure rules), and that its words read on any art. */
class WidgetDataTest {
    private fun game(appid: Int, status: String? = null, lastPlayed: Long = 0, playtime: Int = 100) =
        GameView(appid, "Game $appid", playtime, lastPlayed, "Games", "Action", status)

    private fun goal(id: Long, appid: Int, text: String = "Goal $id", parent: Long? = null, done: Long? = null, created: Long = id) =
        Goal(id, appid, parent, text, id.toInt(), done, false, created)

    private val day = LocalDate.of(2026, 12, 3)

    // ------------------------------------------------------------------ Today's pick: ↻

    @Test fun rerollRecordRoundTripsAndOnlyCountsForItsTurn() {
        val r = WidgetPicks.Reroll(day, 7, 440)
        assertEquals(r, WidgetPicks.Reroll.decode(r.encode()))
        assertNull(WidgetPicks.Reroll.decode("nonsense"))
        assertNull(WidgetPicks.Reroll.decode("2026-13-40|1|2"))
        assertEquals(440, WidgetPicks.fromWidget(r.encode(), day, 7, null))
        // Another day, another turn ("Something else" in the app since), or a mood chosen: the app picks as usual.
        assertNull(WidgetPicks.fromWidget(r.encode(), day.plusDays(1), 7, null))
        assertNull(WidgetPicks.fromWidget(r.encode(), day, 8, null))
        assertNull(WidgetPicks.fromWidget(r.encode(), day, 7, "cozy"))
        assertNull(WidgetPicks.fromWidget("", day, 7, null))
    }

    @Test fun shownListIsForToday() {
        val s = WidgetPicks.encodeShown(day, listOf(1, 2, 2, 3))
        assertEquals(listOf(1, 2, 3), WidgetPicks.shown(s, day))
        assertEquals(emptyList<Int>(), WidgetPicks.shown(s, day.plusDays(1)))
        assertEquals(emptyList<Int>(), WidgetPicks.shown("", day))
        // Bounded, whatever happens.
        assertEquals(40, WidgetPicks.shown(WidgetPicks.encodeShown(day, (1..100).toList()), day).size)
    }

    @Test fun rerollNeverRepeatsTheGameOnScreenAndWalksThroughNewOnes() {
        val games = (1..5).map { game(it) } + game(6, status = "Finished") + game(7, status = "Dropped")
        val seen = mutableListOf<Int>()
        var cur = 1
        repeat(4) { i ->
            val n = WidgetPicks.next(games, cur, seen, emptyList(), emptySet(), Random(i))!!
            assertNotEquals(cur, n.appid)
            assertFalse("not shown again today", n.appid in seen)
            assertTrue("finished and dropped games aren't picks", n.appid <= 5)
            seen += cur; cur = n.appid
        }
        // Everything has had its turn: the round starts again, still never the same game twice in a row.
        seen += cur
        repeat(10) { i -> assertNotEquals(cur, WidgetPicks.next(games, cur, seen, emptyList(), emptySet(), Random(i))!!.appid) }
    }

    @Test fun rerollTakesPinnedUpNextFirstAndLetsSnoozedRest() {
        val games = (1..5).map { game(it) }
        assertEquals(4, WidgetPicks.next(games, 1, emptyList(), listOf(1, 4, 5), emptySet(), Random(0))!!.appid)
        assertEquals(5, WidgetPicks.next(games, 4, listOf(1), listOf(1, 4, 5), emptySet(), Random(0))!!.appid)
        // A snoozed game isn't picked, pinned or not.
        repeat(20) { i -> assertNotEquals(3, WidgetPicks.next(games, 1, emptyList(), listOf(3), setOf(3), Random(i))!!.appid) }
        // Nothing else to offer.
        assertNull(WidgetPicks.next(listOf(game(1)), 1, emptyList(), emptyList(), emptySet(), Random(0)))
        assertNull(WidgetPicks.next(emptyList(), null, emptyList(), emptyList(), emptySet(), Random(0)))
    }

    @Test fun reasonSaysWhy() {
        val g = game(1, playtime = 0)
        assertTrue(WidgetPicks.reason(g, Plan.Item(day, 1, 45), null).startsWith("📅 Planned for today · "))
        assertTrue(WidgetPicks.reason(g, Plan.Item(day, 1, 45), null).endsWith("45 min"))
        assertEquals("Last time: the boss", WidgetPicks.reason(game(2), null, "the boss"))
        assertTrue(WidgetPicks.reason(g, null, null).startsWith("Never played"))
    }

    // ------------------------------------------------------------------ 🎯 Next step

    @Test fun nextStepFollowsTheSessionThenThePickThenWhatYouPlay() {
        val games = listOf(game(1, "Playing", lastPlayed = 100), game(2, "Playing", lastPlayed = 300), game(3, lastPlayed = 900), game(4))
        val ups = mapOf(1 to goal(11, 1), 2 to goal(12, 2), 3 to goal(13, 3))
        // In a session: that game's, even when it has no next step yet (never another game's goal).
        assertEquals(NextStepPick.Choice(1, ups[1], NextStepPick.Why.SESSION), NextStepPick.choose(ups, 1, 2, games))
        assertEquals(NextStepPick.Choice(4, null, NextStepPick.Why.SESSION), NextStepPick.choose(ups, 4, 2, games))
        // Else today's pick, if it has one…
        assertEquals(NextStepPick.Choice(3, ups[3], NextStepPick.Why.PICK), NextStepPick.choose(ups, null, 3, games))
        // …else the game you're playing that you played last…
        assertEquals(NextStepPick.Choice(2, ups[2], NextStepPick.Why.PLAYING), NextStepPick.choose(ups, null, 4, games))
        // …else any game with a next step, most recently played first.
        assertEquals(NextStepPick.Choice(3, ups[3], NextStepPick.Why.RECENT), NextStepPick.choose(mapOf(3 to goal(13, 3), 4 to goal(14, 4)), null, null, games))
        assertNull(NextStepPick.choose(emptyMap(), null, 1, games))
        // A goal of a game that's left the library isn't shown.
        assertNull(NextStepPick.choose(mapOf(99 to goal(1, 99)), null, null, games))
    }

    @Test fun addTargetAndStepLines() {
        val games = listOf(game(1, lastPlayed = 100), game(2, lastPlayed = 500), game(3))
        assertEquals(7, NextStepPick.addTarget(7, 1, games))
        assertEquals(1, NextStepPick.addTarget(null, 1, games))
        assertEquals(2, NextStepPick.addTarget(null, null, games))
        assertNull(NextStepPick.addTarget(null, null, listOf(game(3))))

        val all = listOf(goal(1, 1, "Reach the lighthouse"), goal(2, 1, "Get the lamp", parent = 1, done = 50), goal(3, 1, "Find the key", parent = 1),
            goal(4, 1, "Climb up", parent = 1))
        assertEquals("Reach the lighthouse", NextStepPick.partOf(all[2], all))
        assertEquals("Step 2 of 3", NextStepPick.stepOf(all[2], all))
        assertEquals("Step 3 of 3", NextStepPick.stepOf(all[3], all))
        assertNull(NextStepPick.partOf(all[0], all))
        assertNull(NextStepPick.stepOf(all[0], all))
    }

    @Test fun tickedRoundTripsShowsForAMomentAndUndoesForLonger() {
        val t = NextStepPick.Ticked(1000, 5, 10, listOf(3L, 4L), 3L, 6L, "Beat | the Hydra\nnow")
        val back = NextStepPick.Ticked.decode(t.encode())!!
        assertEquals(t.copy(text = "Beat | the Hydra now"), back)
        assertEquals(NextStepPick.Ticked(1, 2, 0, listOf(9L), null, null, "x"), NextStepPick.Ticked.decode(NextStepPick.Ticked(1, 2, 0, listOf(9L), null, null, "x").encode()))
        assertNull(NextStepPick.Ticked.decode(""))
        assertNull(NextStepPick.Ticked.decode("1|2|3||||nothing ticked"))
        assertTrue(t.fresh(1000 + NextStepPick.UNDO_S))
        assertFalse(t.fresh(1001 + NextStepPick.UNDO_S))
        assertFalse(t.fresh(999))
        assertTrue(t.undoable(1000 + 3600))
        assertFalse(t.undoable(1001 + NextStepPick.UNDO_MAX_S))
        assertEquals("✓ Beat | the Hydra · +10 XP", NextStepPick.tickedLine(t.copy(text = "Beat | the Hydra")))
        assertEquals("✓ Find it", NextStepPick.tickedLine(t.copy(text = "Find it", xp = 0)))
        assertTrue(NextStepPick.tickedLine(t.copy(text = "x".repeat(80))).length < 40)
    }

    // ------------------------------------------------------------------ ⏱️ Session

    @Test fun sessionLineAndClock() {
        val c = PlaySession.Clock(10_000, 30)
        assertEquals("of 30 min · until 4:45 pm", SessionCard.line(10_000 + 60, c, "4:45 pm"))
        assertEquals("30 min done ✓ · Done when you're ready", SessionCard.line(10_000 + 30 * 60, c, "4:45 pm"))
        assertEquals("1 h 15 min done ✓ · Done when you're ready", SessionCard.line(20_000, c.copy(minutes = 75), ""))
        assertEquals("until 4:45 pm", SessionCard.line(10_000 + 60, c, "4:45 pm", short = true))
        assertEquals("30 min done ✓", SessionCard.line(10_000 + 30 * 60, c, "4:45 pm", short = true))
        // The chronometer counts the time played: base = now (on its clock) minus what's passed since the start.
        assertEquals(500_000L - 125_000L, SessionCard.chronoBase(10_125_000L, 10_000, 500_000L))
        // A start "in the future" (clock change) never counts backwards.
        assertEquals(500_000L, SessionCard.chronoBase(9_000_000L, 10_000, 500_000L))
    }

    // ------------------------------------------------------------------ art

    @Test fun artIsCroppedToFourByThreeAndNeverOver600() {
        // Steam's library hero: 1920×620 → the middle 826×620, scaled to about 600×450.
        val r = WidgetArtCrop.centre(1920, 620)
        assertEquals(620, r[3] - r[1])
        assertEquals((1920 - (r[2] - r[0])) / 2, r[0])
        assertEquals(826, r[2] - r[0])
        val (ow, oh) = WidgetArtCrop.outSize(r[2] - r[0], r[3] - r[1])
        assertTrue("$ow×$oh", ow in 598..600 && oh in 448..450)
        // A tall picture loses its top and bottom.
        val t = WidgetArtCrop.centre(600, 900)
        assertEquals(listOf(0, 225, 600, 675), t.toList())
        // Small art isn't blown up (the launcher scales it), and nothing breaks on an empty picture.
        assertEquals(460 to 215, WidgetArtCrop.outSize(460, 215))
        assertEquals(listOf(0, 0, 0, 0), WidgetArtCrop.centre(0, 10).toList())
        for ((w, h) in listOf(1920 to 620, 600 to 900, 3000 to 3000, 4000 to 100)) {
            val c = WidgetArtCrop.centre(w, h)
            val (ow, oh) = WidgetArtCrop.outSize(c[2] - c[0], c[3] - c[1])
            assertTrue("$w×$h → $ow×$oh", ow <= 600 && oh <= 450 && ow > 0 && oh > 0)
            // RGB_565: two bytes a pixel, well under a megabyte in the RemoteViews.
            assertTrue(ow * oh * 2 < 600_000)
        }
    }

    /**
     * The words on art read on the brightest picture: the scrim's alphas are read from widget_art_scrim.xml itself,
     * and the text bands are where the layouts put words (the bottom 45% for body text, up to 60% for the big title).
     */
    @Test fun wordsOnArtReadOnWhiteArt() {
        val f = listOf(File("src/main/res/drawable/widget_art_scrim.xml"), File("app/src/main/res/drawable/widget_art_scrim.xml")).first { it.exists() }
        val alphas = Regex("android:(start|center|end)Color=\"#([0-9A-Fa-f]{2})000000\"").findAll(f.readText()).map { it.groupValues[2].toInt(16) / 255f }.toList()
        assertEquals("two gradients of three stops", 6, alphas.size)
        val (b0, b1, b2) = alphas.take(3)   // bottom → middle → top
        val (t0, t1, t2) = alphas.drop(3)   // top → middle → bottom
        fun lerp(a: Float, b: Float, x: Float) = a + (b - a) * x
        fun grad(s: Float, c: Float, e: Float, x: Float) = if (x <= 0.5f) lerp(s, c, x * 2) else lerp(c, e, (x - 0.5f) * 2)
        /** The scrim's darkness at [fromBottom] (0 = bottom edge, 1 = top). */
        fun scrim(fromBottom: Float): Float {
            val a = grad(b0, b1, b2, fromBottom)
            val b = grad(t0, t1, t2, 1f - fromBottom)
            return 1f - (1f - a) * (1f - b)
        }
        fun over(top: Color, alpha: Float, under: Color) = Color(
            top.red * alpha + under.red * (1 - alpha), top.green * alpha + under.green * (1 - alpha), top.blue * alpha + under.blue * (1 - alpha))
        val white = Color.White
        for (i in 0..45) {
            val y = i / 100f
            val ground = over(Color.Black, scrim(y), white)
            assertTrue("title at $y", Shades.contrast(Widgets.ON_ART, ground) >= Shades.MIN_TEXT)
            val soft = over(Widgets.ON_ART_SOFT.copy(alpha = 1f), Widgets.ON_ART_SOFT.alpha, ground)
            assertTrue("reason at $y", Shades.contrast(soft, ground) >= Shades.MIN_TEXT)
            assertTrue("next goal at $y", Shades.contrast(Widgets.ON_ART_ACCENT, ground) >= Shades.MIN_TEXT)
        }
        // The big title (large text: 3:1) can sit a little higher.
        for (i in 45..60) assertTrue(Shades.contrast(Widgets.ON_ART, over(Color.Black, scrim(i / 100f), white)) >= Shades.MIN_SOFT)
        // Chips (0x99 black, before the scrim even helps) carry their words anywhere.
        val chip = over(Color.Black, 0x99 / 255f, white)
        assertTrue(Shades.contrast(over(Color.White, Widgets.ON_ART_SOFT.alpha, chip), chip) >= Shades.MIN_TEXT)
        // The Play pill's ink.
        assertTrue(Shades.contrast(Widgets.PILL_INK, Color(0xFFF8F7FC)) >= 7.0)
    }

    @Test fun theTickedLineReadsInEveryLook() {
        for (g in listOf(WidgetLook.LIGHT_BG, WidgetLook.LIGHT_CARD_END)) assertTrue(Shades.contrast(WidgetLook.GOOD_LIGHT, g) >= Shades.MIN_TEXT)
        assertTrue(Shades.contrast(WidgetLook.GOOD_DARK, WidgetLook.DARK_BG) >= Shades.MIN_TEXT)
        assertTrue(Shades.contrast(WidgetLook.GOOD_DARK, Color(0xFF2A1F5C)) >= Shades.MIN_TEXT)
        // The tick circle (a control: 3:1) on both cards.
        val ring = Color(0xFF8B5CF6)
        for (g in listOf(WidgetLook.LIGHT_BG, WidgetLook.LIGHT_CARD_END, WidgetLook.DARK_BG, Color(0xFF2A1F5C))) assertTrue("ring on $g", Shades.contrast(ring, g) >= 3.0)
        assertNotNull(WidgetLook.of(com.emotionalleaves.gamelibrary.ui.Brightness.BLACK).good)
    }
}
