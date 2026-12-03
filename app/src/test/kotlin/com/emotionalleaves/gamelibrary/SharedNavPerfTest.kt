package com.emotionalleaves.gamelibrary

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.emotionalleaves.gamelibrary.ui.LocalNavDepth
import com.emotionalleaves.gamelibrary.ui.LocalNavScope
import com.emotionalleaves.gamelibrary.ui.LocalSharedHost
import com.emotionalleaves.gamelibrary.ui.FlightHost
import com.emotionalleaves.gamelibrary.ui.LocalNavAnchor
import com.emotionalleaves.gamelibrary.ui.NavAnchor
import com.emotionalleaves.gamelibrary.ui.flightLayer
import com.emotionalleaves.gamelibrary.ui.navAnchor
import com.emotionalleaves.gamelibrary.ui.coverSource
import com.emotionalleaves.gamelibrary.ui.coverTarget
import com.emotionalleaves.gamelibrary.ui.CoverFlight
import com.emotionalleaves.gamelibrary.ui.LocalMotion
import com.emotionalleaves.gamelibrary.ui.MotionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the shared-transition layer around the navigation costs when nothing is flying: scrolling a 2,000-game grid
 * (with the real cover modifier on every cover) inside the app's navigation wrapper, against the same grid on its own.
 * Counts layout passes (exact, machine-independent) and prints timings ("PERF …"); the time assertion is generous.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class SharedNavPerfTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private class Counts { var items = 0; var outer = 0 }

    /** Runs [block] on the main thread and makes sure the next frame sees what it changed (the clock is held). */
    private fun ui(block: () -> Unit) {
        rule.runOnUiThread(block)
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }

    /** Like the Library grid: a cover (with the real flight modifier) and a "NEW" badge, the name and the hours under it. */
    @Composable
    private fun Grid(state: LazyGridState, c: Counts) {
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), state) {
            items((0 until 2000).toList(), key = { it }) { i ->
                Column(Modifier.layout { m, k -> c.items++; val p = m.measure(k); layout(p.width, p.height) { p.place(0, 0) } }.padding(4.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).coverSource(10_000 + i, slot = "grid").clip(RoundedCornerShape(14.dp)).background(Color(0xFF2A2160))) {
                        if (i % 3 == 0) Text("NEW", fontSize = 9.sp, modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF34D399)).padding(horizontal = 5.dp))
                    }
                    Text("Star Valley Legend #$i", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${i % 97} h", maxLines = 1, fontSize = 11.sp)
                }
            }
        }
    }

    private enum class Nav { Plain, SharedLayout, FlightLayer }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Composable
    private fun Variant(nav: Nav, grid: LazyGridState, c: Counts) {
        val outer = Modifier.layout { m, k -> c.outer++; val p = m.measure(k); layout(p.width, p.height) { p.place(0, 0) } }
        val view = LocalView.current
        val scope = rememberCoroutineScope()
        when (nav) {
            Nav.Plain -> Box(outer) { Grid(grid, c) }
            // What the navigation used to be wrapped in (2.72–2.73).
            Nav.SharedLayout -> SharedTransitionLayout(Modifier.fillMaxSize()) {
                AnimatedContent(targetState = 0, label = "nav") { _ -> Box(outer) { Grid(grid, c) } }
            }
            // What it is now.
            Nav.FlightLayer -> {
                val host = remember { FlightHost(view, scope) }
                Box(Modifier.fillMaxSize().flightLayer(host)) {
                    CompositionLocalProvider(LocalSharedHost provides host) {
                        AnimatedContent(targetState = 0, label = "nav") { _ ->
                            val anchor = remember { NavAnchor() }
                            CompositionLocalProvider(LocalNavScope provides this, LocalNavDepth provides 0, LocalNavAnchor provides anchor) {
                                Box(outer.navAnchor(anchor)) { Grid(grid, c) }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Each wrapper in turn (three rounds, alternating, so the JIT warms them alike): 480 frames of scrolling down the grid.
     * Item measures are exact (the same rows come into view each time); times are the best of the three rounds.
     */
    @Test fun scrollingABigGridInsideTheNavigation() {
        val c = Counts()
        var nav by mutableStateOf(Nav.Plain)
        var grid by mutableStateOf(LazyGridState())
        rule.setContent { key(nav, grid) { Variant(nav, grid, c) } }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        fun scroll(frames: Int, px: Float) = repeat(frames) {
            ui { grid.dispatchRawDelta(px) }
            rule.mainClock.advanceTimeByFrame()
        }
        val best = HashMap<Nav, Double>(); val measures = HashMap<Nav, Int>(); val idle = HashMap<Nav, Int>()
        repeat(3) { round ->
            for (n in Nav.entries) {
                ui { nav = n; grid = LazyGridState() }
                repeat(5) { rule.mainClock.advanceTimeByFrame() }
                scroll(60, 41f); ui { grid.dispatchRawDelta(-1e6f) }; repeat(3) { rule.mainClock.advanceTimeByFrame() }
                c.items = 0; c.outer = 0
                val t0 = System.nanoTime()
                scroll(480, 41f)
                val ms = (System.nanoTime() - t0) / 1e6
                measures[n] = c.items
                assertEquals("$n: scrolling never re-lays out the screen", 0, c.outer)
                // Idle frames lay nothing out again.
                c.items = 0
                repeat(30) { rule.mainClock.advanceTimeByFrame() }
                idle[n] = c.items + c.outer
                best[n] = minOf(best[n] ?: Double.MAX_VALUE, ms)
                if (round == 2) println("PERF %-34s %8.2f ms  item-measures=%d".format("scroll 2000-game grid, ${n.name}", best.getValue(n), measures.getValue(n)))
            }
        }
        val plain = measures.getValue(Nav.Plain)
        assertTrue(plain > 100)
        // The shared-transition layout measured every row that scrolled into view twice (lookahead, then for real)…
        assertEquals(2 * plain, measures.getValue(Nav.SharedLayout))
        // …the flight layer adds nothing.
        assertEquals("the navigation adds no layout work while scrolling", plain, measures.getValue(Nav.FlightLayer))
        Nav.entries.forEach { assertEquals("$it idle", 0, idle.getValue(it)) }
        // Generous (machines vary): only catches the layer costing something like a second layout pass.
        assertTrue("flight ${best[Nav.FlightLayer]} ms vs bare ${best[Nav.Plain]} ms", best.getValue(Nav.FlightLayer) < best.getValue(Nav.Plain) * 1.6 + 50)
    }

    /** A cover tapped on one screen flies into the next screen's hero, lands, and the layer goes quiet again; and back. */
    @Test fun aCoverFliesAndLands() {
        CoverFlight.byDepth.clear()
        val target = mutableStateOf(0)
        lateinit var host: FlightHost
        rule.setContent {
            val view = LocalView.current
            val scope = rememberCoroutineScope()
            host = remember { FlightHost(view, scope) }
            CompositionLocalProvider(LocalMotion provides MotionLevel.Full) {
                Box(Modifier.fillMaxSize().flightLayer(host)) {
                    CompositionLocalProvider(LocalSharedHost provides host) {
                        AnimatedContent(targetState = target.value, label = "nav") { depth ->
                            val anchor = remember { NavAnchor() }
                            CompositionLocalProvider(LocalNavScope provides this, LocalNavDepth provides depth, LocalNavAnchor provides anchor) {
                                Box(Modifier.fillMaxSize().navAnchor(anchor)) {
                                    if (depth == 0) Box(Modifier.size(80.dp, 120.dp).coverSource(620, slot = "grid")) { Text("Portal 2") }
                                    else Box(Modifier.fillMaxWidth().aspectRatio(4f / 3.1f).coverTarget(620)) { Text("Hero") }
                                }
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        assertEquals(0, host.flying)
        ui { CoverFlight.record(620, "grid", 0); target.value = 1 }
        rule.mainClock.advanceTimeBy(100)
        assertEquals("both covers take part", 2, host.parts.size)
        assertEquals("in the air", 620, host.flying)
        rule.mainClock.advanceTimeBy(600)
        assertEquals("landed", 0, host.flying)
        assertEquals("nothing left taking part once it's landed", 0, host.parts.size)
        // Back: the hero flies home to the same cover.
        ui { target.value = 0 }
        rule.mainClock.advanceTimeBy(100)
        assertEquals(620, host.flying)
        rule.mainClock.advanceTimeBy(600)
        assertEquals(0, host.flying)
        // A page opened without a cover (a stale entry trimmed away by the stack): no flight, nothing unmatched.
        ui { CoverFlight.entering(1, null); target.value = 1 }
        rule.mainClock.advanceTimeBy(100)
        assertEquals(0, host.flying)
    }

}
