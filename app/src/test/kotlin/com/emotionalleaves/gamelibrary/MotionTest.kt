package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.ui.CoverFlight
import com.emotionalleaves.gamelibrary.ui.CoverOrigin
import com.emotionalleaves.gamelibrary.ui.Motion
import com.emotionalleaves.gamelibrary.ui.MotionLevel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    @After fun clear() = CoverFlight.byDepth.clear()

    @Test fun levelFollowsCalmLowEnergyAndSystemSwitch() {
        assertEquals(MotionLevel.Full, Motion.level(calm = false, lowEnergy = false, animatorScale = 1f))
        assertEquals(MotionLevel.Full, Motion.level(calm = false, lowEnergy = false, animatorScale = 0.5f))
        assertEquals(MotionLevel.Reduced, Motion.level(calm = true, lowEnergy = false, animatorScale = 1f))
        assertEquals(MotionLevel.Reduced, Motion.level(calm = false, lowEnergy = true, animatorScale = 1f))
        // "Remove animations" wins over everything.
        assertEquals(MotionLevel.Off, Motion.level(calm = false, lowEnergy = false, animatorScale = 0f))
        assertEquals(MotionLevel.Off, Motion.level(calm = true, lowEnergy = true, animatorScale = 0f))
        assertEquals(MotionLevel.Off, Motion.level(calm = false, lowEnergy = false, animatorScale = Float.NaN))
    }

    @Test fun directionByDepth() {
        assertEquals(Motion.Dir.Forward, Motion.direction(0, 1))
        assertEquals(Motion.Dir.Forward, Motion.direction(2, 3))
        assertEquals(Motion.Dir.Back, Motion.direction(3, 2))
        assertEquals(Motion.Dir.Back, Motion.direction(1, 0))
        // A shortcut that replaces the stack at the same depth still opens forward.
        assertEquals(Motion.Dir.Forward, Motion.direction(1, 1))
        assertEquals(Motion.Dir.None, Motion.direction(1, 1, same = true))
    }

    @Test fun staggerIsShortAndCapped() {
        assertEquals(0L, Motion.staggerMs(0))
        assertEquals(35L, Motion.staggerMs(1))
        assertEquals(Motion.staggerMs(7), Motion.staggerMs(50))
        assertTrue(Motion.staggerMs(50) <= 250L)
        assertEquals(0L, Motion.staggerMs(-3))
    }

    @Test fun backGestureShrinksGentlyAndStaysInRange() {
        assertEquals(1f, Motion.backScale(0f), 0f)
        assertEquals(0.9f, Motion.backScale(1f), 1e-6f)
        assertEquals(0.9f, Motion.backScale(4f), 1e-6f)
        var last = 1f
        for (i in 1..10) { val s = Motion.backScale(i / 10f); assertTrue(s < last); last = s }
        assertTrue(Motion.backShift(1f, fromLeft = true) > 0f)
        assertTrue(Motion.backShift(1f, fromLeft = false) < 0f)
        assertEquals(0f, Motion.backShift(0f, fromLeft = true), 0f)
    }

    @Test fun cornersMeltAsTheCoverGrows() {
        assertEquals(1f, Motion.cornerFraction(100f, 1000f), 0f)
        assertEquals(0f, Motion.cornerFraction(1000f, 1000f), 0f)
        assertEquals(0.5f, Motion.cornerFraction(700f, 1000f), 1e-5f)
        assertEquals(1f, Motion.cornerFraction(500f, 0f), 0f)
    }

    @Test fun tabPillStretchesOnlyWhileTravelling() {
        assertEquals(1f, Motion.stretch(2f, 2), 0f)
        assertEquals(1.15f, Motion.stretch(1.5f, 2), 1e-5f)
        assertEquals(1.3f, Motion.stretch(0f, 4), 1e-5f)
    }

    @Test fun onlyTheTappedCoverFliesAndBackLandsOnIt() {
        // Library (depth 0) → a game from the "Continue" shelf.
        CoverFlight.record(413150, "shelf:▶ Continue", fromDepth = 0)
        assertTrue(CoverFlight.isSource(413150, "shelf:▶ Continue", depth = 0))
        // The same game on another shelf, or in the grid, stays put.
        assertFalse(CoverFlight.isSource(413150, "shelf:✨ Never tried", depth = 0))
        assertFalse(CoverFlight.isSource(413150, "", depth = 0))
        assertTrue(CoverFlight.isTarget(413150, depth = 1))
        assertFalse(CoverFlight.isTarget(620, depth = 1))
        // From that page, a similar game opens on top: its own pair, and the first one is still remembered for going back.
        CoverFlight.record(620, "similar", fromDepth = 1)
        assertTrue(CoverFlight.isSource(620, "similar", depth = 1))
        assertTrue(CoverFlight.isTarget(620, depth = 2))
        assertFalse(CoverFlight.isSource(620, "similar", depth = 2))
        assertTrue(CoverFlight.isSource(413150, "shelf:▶ Continue", depth = 0))
        assertTrue(CoverFlight.isTarget(413150, depth = 1))
    }

    @Test fun theFlightMapFollowsTheStack() {
        CoverFlight.byDepth.clear()
        CoverFlight.entering(1, CoverOrigin(413150, "grid", 0))           // Library → a game (from its cover)
        CoverFlight.entering(2, null)                                      // → Insights (no cover)
        CoverFlight.entering(3, null)                                      // → a game pushed straight from a chart
        assertFalse("no stale hero flight", CoverFlight.isTarget(413150, 3))
        assertTrue(CoverFlight.isTarget(413150, 1))
        // Back to depth 1 and then a different screen at depth 2: what was deeper is gone.
        CoverFlight.entering(2, CoverOrigin(620, "similar", 1))
        CoverFlight.trimAbove(2)
        assertEquals(setOf(1, 2), CoverFlight.byDepth.keys.toSet())
        CoverFlight.trimAbove(1)                                           // popped to depth 1: depth 1 still flies back
        assertEquals(setOf(1), CoverFlight.byDepth.keys.toSet())
        CoverFlight.trimAbove(0)                                           // stack cleared (a tab shortcut)
        assertTrue(CoverFlight.byDepth.isEmpty())
    }
}
