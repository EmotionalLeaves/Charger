package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.PlaySession
import com.emotionalleaves.gamelibrary.domain.PlaySession.Care
import com.emotionalleaves.gamelibrary.domain.PlaySession.CareState
import com.emotionalleaves.gamelibrary.domain.PlaySession.Clock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Session mode's timing rules: the clock, +15 min, the two care moments, the alarm's next look, the night look and the words. */
class PlaySessionTest {
    private val T0 = 1_700_000_000L
    private fun c(min: Int = 45) = Clock(T0, min)
    private fun at(min: Double) = T0 + (min * 60).toLong()

    @Test fun clockCountsDownThenOver() {
        val k = c(45)
        assertEquals(45 * 60L, k.left(T0))
        assertEquals(15 * 60L, k.left(at(30.0)))
        assertFalse(k.overtime(at(44.9)))
        assertTrue(k.overtime(at(45.0)))
        assertEquals(0L, k.left(at(50.0)))
        assertEquals(5 * 60L, k.over(at(50.0)))
        assertEquals(0.5f, k.progress(at(22.5) * 1000), 0.001f)
        assertEquals(1f, k.progress(at(90.0) * 1000), 0f)
        assertEquals(0f, k.progress((T0 - 10) * 1000), 0f)
    }

    @Test fun liveUntilLongAfterThePlan() {
        val k = c(30)
        assertTrue(k.live(at(30.0 + 3 * 60)))
        assertFalse(k.live(k.endsAt + PlaySession.LIVE_AFTER_S))
    }

    @Test fun extendAddsToThePlanOrFromNow() {
        // Still running: on top of the plan.
        assertEquals(60, PlaySession.extend(c(45), at(10.0)))
        // Over: 15 minutes from now, never time that's already gone.
        assertEquals(70, PlaySession.extend(c(45), at(54.5)))   // 54.5 → 55 played, + 15
        assertEquals(60, PlaySession.extend(c(45), at(45.0)))
        // Capped, and never shorter than it was.
        assertEquals(PlaySession.MAX_MIN, PlaySession.extend(c(PlaySession.MAX_MIN - 5), at(1.0)))
        assertEquals(PlaySession.MAX_MIN, PlaySession.extend(c(PlaySession.MAX_MIN), at(1.0)))
    }

    @Test fun timeUpOnceAtThePlansEnd() {
        val k = c(45); var st = CareState()
        assertNull(PlaySession.due(at(44.0), k, st))
        assertEquals(Care.TIME_UP, PlaySession.due(at(45.0), k, st))
        st = PlaySession.given(Care.TIME_UP, k, st)
        // No repeated nagging.
        assertNull(PlaySession.due(at(46.0), k, st))
        assertNull(PlaySession.due(at(60.0), k, st))
    }

    @Test fun aSleptThroughMomentIsLetGo() {
        val k = c(45)
        assertEquals(Care.TIME_UP, PlaySession.due(k.endsAt + PlaySession.STALE_S, k, CareState()))
        assertNull(PlaySession.due(k.endsAt + PlaySession.STALE_S + 1, k, CareState()))
    }

    @Test fun extendingEarnsAFreshTimeUp() {
        var k = c(45); var st = PlaySession.given(Care.TIME_UP, k, CareState())
        k = k.copy(minutes = PlaySession.extend(k, at(46.0)))   // 46 played → 61
        assertEquals(61, k.minutes)
        assertNull(PlaySession.due(at(50.0), k, st))
        assertEquals(Care.TIME_UP, PlaySession.due(at(61.0), k, st))
        st = PlaySession.given(Care.TIME_UP, k, st)
        assertNull(PlaySession.due(at(62.0), k, st))
    }

    @Test fun stretchOnlyWellBeyondThePlanAndOnce() {
        // A short plan: two hours in (that's well past 15 minutes).
        val short = c(15)
        assertEquals(T0 + PlaySession.LONG_S, PlaySession.dueAt(Care.STRETCH, short))
        // A long plan: never before the plan is done, and only well past it.
        val long = c(150)
        assertEquals(long.endsAt + PlaySession.BEYOND_S, PlaySession.dueAt(Care.STRETCH, long))
        var st = PlaySession.given(Care.TIME_UP, short, CareState())
        assertNull(PlaySession.due(at(119.0), short, st))
        assertEquals(Care.STRETCH, PlaySession.due(at(120.0), short, st))
        st = PlaySession.given(Care.STRETCH, short, st)
        assertNull(PlaySession.due(at(125.0), short, st))
        assertNull(PlaySession.due(at(200.0), short, st))
    }

    @Test fun stretchCoversAMissedTimeUp() {
        // The plan ended at 2h, the stretch moment is at 2h45: if both are somehow due, only the later one goes out.
        val k = c(120)
        val st = CareState()
        val both = PlaySession.dueAt(Care.STRETCH, k)
        assertEquals(Care.STRETCH, PlaySession.due(both, k, st))
        val after = PlaySession.given(Care.STRETCH, k, st)
        assertNull(PlaySession.due(both + 60, k, after))
    }

    @Test fun snoozedOrOffMeansQuiet() {
        val k = c(15)
        for (st in listOf(CareState(snoozed = true), CareState(on = false))) {
            assertNull(PlaySession.due(k.endsAt, k, st))
            assertNull(PlaySession.due(PlaySession.dueAt(Care.STRETCH, k), k, st))
            assertNull(PlaySession.showing(at(30.0), k, st))
        }
    }

    @Test fun whatTheViewShows() {
        val k = c(15); val st = CareState()
        assertNull(PlaySession.showing(at(10.0), k, st))
        assertEquals(Care.TIME_UP, PlaySession.showing(at(16.0), k, st))
        // Already given as a notification: the view still says it (it's a card, not a nag).
        assertEquals(Care.TIME_UP, PlaySession.showing(at(16.0), k, PlaySession.given(Care.TIME_UP, k, st)))
        assertEquals(Care.STRETCH, PlaySession.showing(at(121.0), k, st))
        assertNull(PlaySession.showing(k.endsAt + PlaySession.LIVE_AFTER_S, k, st))
    }

    @Test fun notificationSchedule() {
        val k = c(30); var st = CareState()
        // Before the end: the end (the chronometer turns to time played, maybe time's up).
        assertEquals(k.endsAt, PlaySession.nextWake(at(5.0), k, st))
        // After it: the stretch moment.
        assertEquals(T0 + PlaySession.LONG_S, PlaySession.nextWake(at(31.0), k, st))
        // Stretch given (or care snoozed): only the tidy-up when the session stops being live.
        st = PlaySession.given(Care.STRETCH, k, st)
        assertEquals(k.endsAt + PlaySession.LIVE_AFTER_S, PlaySession.nextWake(at(125.0), k, st))
        assertEquals(k.endsAt + PlaySession.LIVE_AFTER_S, PlaySession.nextWake(at(31.0), k, CareState(snoozed = true)))
        // Care off: the end still wakes (for the shade), then the tidy-up.
        assertEquals(k.endsAt, PlaySession.nextWake(at(1.0), k, CareState(on = false)))
        assertNull(PlaySession.nextWake(k.endsAt + PlaySession.LIVE_AFTER_S, k, st))
    }

    @Test fun shadeCountsDownThenCountsUp() {
        val k = c(45)
        val run = PlaySession.shade(at(10.0), k, "Hades", "Beat the Hydra")
        assertTrue(run.countDown); assertEquals(k.endsAt * 1000, run.whenMs)
        assertEquals("Playing Hades", run.title); assertEquals("This session: Beat the Hydra", run.text)
        val over = PlaySession.shade(at(50.0), k, "Hades", null)
        assertFalse(over.countDown); assertEquals(T0 * 1000, over.whenMs)
        assertTrue(over.title.contains("45 min done"))
    }

    @Test fun nightLook() {
        assertFalse(PlaySession.night(21 * 60 + 59))
        assertTrue(PlaySession.night(22 * 60))
        assertTrue(PlaySession.night(0))
        assertTrue(PlaySession.night(5 * 60 + 59))
        assertFalse(PlaySession.night(6 * 60))
        assertFalse(PlaySession.night(14 * 60))
    }

    @Test fun gentleWords() {
        val k = c(15)
        val up = PlaySession.careCopy(Care.TIME_UP, "Hades", at(15.0), k)
        assertEquals("Time's up for Hades", up.title)
        assertEquals("Finish your moment, then stretch?", up.text)
        assertEquals("You've been at it ~2 hours", PlaySession.careCopy(Care.STRETCH, "Hades", at(121.0), k).title)
        assertEquals("~2½ hours", PlaySession.aboutHours(2 * 3600 + 30 * 60))
        assertEquals("~3 hours", PlaySession.aboutHours(2 * 3600 + 50 * 60))
        // Never "~1 hour" or less: the stretch moment is always about a long session.
        assertEquals("~2 hours", PlaySession.aboutHours(600))
        // Nothing that sounds like a telling-off.
        val all = listOf(up, PlaySession.careCopy(Care.STRETCH, "Hades", at(121.0), k)).joinToString { it.title + it.text }.lowercase()
        listOf("too long", "should", "stop", "enough", "warning").forEach { assertFalse(it, all.contains(it)) }
    }

    @Test fun clockAndDurationText() {
        assertEquals("00:00", PlaySession.clock(0))
        assertEquals("04:59", PlaySession.clock(299))
        assertEquals("59:59", PlaySession.clock(3599))
        assertEquals("1:02:03", PlaySession.clock(3723))
        assertEquals("45 min", PlaySession.duration(45))
        assertEquals("1 h", PlaySession.duration(60))
        assertEquals("1 h 20 min", PlaySession.duration(80))
    }

    @Test fun summaryLine() {
        val k = c(45)
        assertEquals(45, PlaySession.played(k, at(45.2)))
        assertEquals(1, PlaySession.played(k, T0 + 5))
        assertEquals("45 min of Hades · ticked ‘Beat the Hydra’ · +60 XP", PlaySession.summary(45, "Hades", listOf("Beat the Hydra"), 60))
        assertEquals("10 min of Hades", PlaySession.summary(10, "Hades", emptyList(), 0))
        val many = PlaySession.summary(90, "Hades", listOf("A", "B", "C", "D"), 80)
        assertEquals("1 h 30 min of Hades · ticked ‘A’ · ticked ‘B’ · +2 more ticked · +80 XP", many)
        assertTrue(PlaySession.summary(5, "X", listOf("x".repeat(80)), 0).contains("…"))
    }
}
