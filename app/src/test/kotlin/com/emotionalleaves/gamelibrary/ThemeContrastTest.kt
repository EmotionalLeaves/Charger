package com.emotionalleaves.gamelibrary

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.emotionalleaves.gamelibrary.domain.ArtPalette
import com.emotionalleaves.gamelibrary.ui.ArtTheme
import com.emotionalleaves.gamelibrary.ui.Brightness
import com.emotionalleaves.gamelibrary.ui.Mode
import com.emotionalleaves.gamelibrary.ui.Palette
import com.emotionalleaves.gamelibrary.ui.Shades
import com.emotionalleaves.gamelibrary.ui.THEMES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every theme, in every mode, keeps its text readable (WCAG AA: ≥ 4.5:1 for body text). */
class ThemeContrastTest {
    /** The built-in themes plus "theme from a game" palettes from very different art (dark, bright, grey, yellow). */
    private val palettes: List<Palette> = THEMES + listOf(0xFF8B5CF6, 0xFFFACC15, 0xFF22C55E, 0xFF9CA3AF, 0xFFEF4444, 0xFF0EA5E9).map {
        ArtTheme.palette("From test", ArtPalette.derive(IntArray(0), it.toInt()))
    }

    private fun shaded() = palettes.flatMap { p -> Mode.entries.map { m -> Shades.of(p, m) } }

    /** The grounds text sits on: the page, the bars, cards (drawn see-through over the page, as Glass does) and raised blocks. */
    private fun grounds(p: Palette) = listOf("bg" to p.bg, "surface" to p.surface, "card" to p.card.copy(alpha = 0.78f).compositeOver(p.bg), "cardHi" to p.cardHi)

    private fun check(p: Palette, what: String, c: Color, min: Double, on: List<Pair<String, Color>> = grounds(p)) {
        for ((name, g) in on) {
            val r = Shades.contrast(c, g)
            assertTrue("${p.name} (${p.mode}): $what on $name is %.2f:1, needs %.1f:1".format(r, min), r >= min)
        }
    }

    @Test fun bodyTextReadsEverywhere() {
        for (p in shaded()) {
            check(p, "text", p.text, 4.5)
            check(p, "muted text", p.textMuted, 4.5)
        }
    }

    @Test fun lightModeHighlightsRead() {
        // In the light mode the accents, gold and green are also used for text (labels, links, prices).
        for (p in shaded().filter { it.light }) {
            check(p, "accent2", p.accent2, 4.5)
            check(p, "gold", p.gold, 4.5)
            check(p, "green", p.green, 4.5)
            check(p, "soft text", p.textSoft, 3.0)
            check(p, "accent", p.accent, 4.5, listOf("bg" to p.bg))
        }
    }

    @Test fun buttonTextReads() {
        // Buttons are an accent → accentDeep gradient with white text; badges are gold or green with their own ink.
        for (p in shaded()) check(p, "white on accentDeep", Color.White, 4.5, listOf("accentDeep" to p.accentDeep))
        for (p in shaded().filter { it.light }) {
            check(p, "white on accent", Color.White, 4.5, listOf("accent" to p.accent))
            check(p, "badge ink", p.onGold, 4.5, listOf("gold" to p.gold, "green" to p.green))
        }
    }

    @Test fun modesLookRight() {
        for (p in palettes) {
            assertEquals("dark is the original", p, Shades.of(p, Mode.DARK))
            val black = Shades.of(p, Mode.AMOLED)
            assertEquals(Color.Black, black.bg)
            assertTrue("${p.name}: black cards are lifted off the page", Shades.contrast(black.card, Color.Black) > 1.15)
            val light = Shades.of(p, Mode.LIGHT)
            assertTrue("${p.name}: light page is light", Shades.contrast(light.bg, Color.Black) > 15)
            assertTrue("${p.name}: light page is tinted, not plain white", light.bg != Color.White)
            // Deriving twice changes nothing.
            assertEquals(light, Shades.of(light, Mode.LIGHT))
        }
    }

    @Test fun brightnessSetting() {
        assertEquals(Brightness.DARK, Brightness.of(null))
        assertEquals(Brightness.DARK, Brightness.of("nonsense"))
        Brightness.entries.forEach { assertEquals(it, Brightness.of(it.key)) }
        assertEquals(Mode.LIGHT, Brightness.SYSTEM.resolve(systemDark = false))
        assertEquals(Mode.DARK, Brightness.SYSTEM.resolve(systemDark = true))
        assertEquals(Mode.AMOLED, Brightness.BLACK.resolve(systemDark = false))
    }
}
