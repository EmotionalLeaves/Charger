package com.emotionalleaves.gamelibrary.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

/**
 * One shared clock for the app's idle decoration (the background's drifting clouds, the companion breathing, the
 * level halo turning, the pick's slow Ken Burns zoom).
 *
 * Measured on a real Android runtime (scripts/jank), these were what kept Today from ever going still: each ran its
 * own animation, so between them the whole screen was redrawn on every display refresh, and while you scrolled each
 * one added its own work to every frame. Now they all move together, [FPS] times a second (one redraw serves them
 * all), and they hold still while you scroll, fling or move between screens, then carry on from where they were.
 * Nothing about how they look changes: they are slow, soft motions.
 */
@Stable
class AmbientClock {
    /** Seconds of ambient motion so far. Only moves while nothing else is going on. */
    val seconds = mutableFloatStateOf(0f)

    /** Until when (System.nanoTime) the user is busy: scrolling, flinging, or a screen change is running. */
    @Volatile private var busyUntil = 0L
    private val held = androidx.compose.runtime.mutableIntStateOf(0)

    /** A screen change is running (readable in composition: it changes twice per screen change). */
    val holding: Boolean get() = held.intValue > 0

    /** Something is moving under the user's finger: hold the decoration still for a moment. */
    fun nudge(ms: Long = HOLD_MS) {
        val t = System.nanoTime() + ms * 1_000_000L
        if (t > busyUntil) busyUntil = t
    }

    /** Held still until [release] (a screen change in progress). */
    fun hold() { held.intValue++ }
    fun release() { held.intValue = (held.intValue - 1).coerceAtLeast(0); nudge() }

    fun busy(now: Long = System.nanoTime()): Boolean = (held.intValue > 0 || now < busyUntil) && !PerfKnobs.off("fixes")

    /** Feeds scrolls and flings anywhere below it into [nudge]. */
    val scrollWatcher: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { nudge(); return Offset.Zero }
        override suspend fun onPreFling(available: Velocity): Velocity { nudge(FLING_MS); return Velocity.Zero }
        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity { nudge(); return Velocity.Zero }
    }

    companion object {
        const val FPS = 30
        internal const val STEP_NS = 1_000_000_000L / FPS - 2_000_000L   // a little slack so 60 Hz frames land on every other one
        const val HOLD_MS = 280L
        const val FLING_MS = 900L
    }
}

/** The app's clock (provided at the root); null where nothing provides one, see [rememberAmbient]. */
val LocalAmbient = staticCompositionLocalOf<AmbientClock?> { null }

/**
 * Runs [clock]: [AmbientClock.FPS] ticks a second, none while busy, in calm visuals or while [enabled] is false.
 * Driven by the frame clock, so it follows the display and tests see ordinary animation.
 */
@Composable
fun AmbientTicker(clock: AmbientClock, enabled: Boolean = true) {
    val calm = LocalCalm.current
    LaunchedEffect(clock, calm, enabled) {
        if (calm || !enabled || PerfKnobs.off("ambient")) return@LaunchedEffect
        var last = -1L
        while (true) androidx.compose.animation.core.withInfiniteAnimationFrameNanos { now ->
            if (last < 0) last = now
            val dt = now - last
            if (dt >= AmbientClock.STEP_NS) {
                last = now
                // While busy the time doesn't move, so motion picks up exactly where it paused (no jump).
                if (!clock.busy()) clock.seconds.floatValue += dt.coerceAtMost(100_000_000L) / 1e9f
            }
        }
    }
}

/** The shared clock, or (outside the app's root, e.g. a preview) one of its own. */
@Composable
fun rememberAmbient(): AmbientClock {
    LocalAmbient.current?.let { return it }
    val own = remember { AmbientClock() }
    AmbientTicker(own)
    return own
}

/** Holds [clock] still while [running] (a screen change). */
@Composable
fun AmbientHoldWhile(clock: AmbientClock, running: Boolean) {
    androidx.compose.runtime.DisposableEffect(clock, running) {
        if (running) clock.hold()
        onDispose { if (running) clock.release() }
    }
}

/** Scrolls inside this report to [clock] (see [AmbientClock.scrollWatcher]). */
fun Modifier.ambientScrollWatch(clock: AmbientClock): Modifier = nestedScroll(clock.scrollWatcher)
