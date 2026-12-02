package com.emotionalleaves.gamelibrary

import com.emotionalleaves.gamelibrary.domain.ArtPalette
import com.emotionalleaves.gamelibrary.domain.ArtPalette.contrast
import com.emotionalleaves.gamelibrary.domain.ArtPalette.hsvToRgb
import com.emotionalleaves.gamelibrary.domain.ArtPalette.rgbToHsv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ArtPaletteTest {
    private fun rgb(r: Int, g: Int, b: Int) = ArtPalette.argb(r, g, b)
    private fun hue(c: Int) = rgbToHsv(c)[0]
    private fun lum(c: Int) = ArtPalette.luminance(c)

    /** A fake 48×48 picture: each colour fills its share of the pixels, with a little noise. */
    private fun art(vararg parts: Pair<Int, Double>, seed: Int = 1): IntArray {
        val rnd = Random(seed); val out = IntArray(48 * 48); var i = 0
        parts.forEach { (c, share) ->
            repeat((share * out.size).toInt()) {
                if (i < out.size) out[i++] = rgb(ArtPalette.red(c) + rnd.nextInt(-6, 7), ArtPalette.green(c) + rnd.nextInt(-6, 7), ArtPalette.blue(c) + rnd.nextInt(-6, 7))
            }
        }
        while (i < out.size) out[i++] = parts.last().first
        return out
    }

    /** Every palette, whatever the art, must be readable. */
    private fun assertReadable(c: ArtPalette.Colors, label: String) {
        val t = ArtPalette.TEXT
        assertTrue("$label: text on bg ${contrast(t, c.bg)}", contrast(t, c.bg) >= 7.0)
        assertTrue("$label: text on surface", contrast(t, c.surface) >= 7.0)
        assertTrue("$label: text on card ${contrast(t, c.card)}", contrast(t, c.card) >= 4.5)
        assertTrue("$label: muted on card ${contrast(ArtPalette.MUTED, c.card)}", contrast(ArtPalette.MUTED, c.card) >= 4.5)
        assertTrue("$label: accent on card ${contrast(c.accent, c.card)}", contrast(c.accent, c.card) >= 3.0)
        assertTrue("$label: accent2 on card ${contrast(c.accent2, c.card)}", contrast(c.accent2, c.card) >= 3.0)
        assertTrue("$label: accent on bg", contrast(c.accent, c.bg) >= 3.0)
        assertTrue("$label: button text on deep accent ${contrast(t, c.accentDeep)}", contrast(t, c.accentDeep) >= 4.5)
        assertTrue("$label: button text on accent ${contrast(t, c.accent)}", contrast(t, c.accent) >= 2.5)
        // Backgrounds stay dark and get lighter in order: bg < surface < card < cardHi < line.
        val steps = listOf(c.bg, c.surface, c.card, c.cardHi, c.line).map(::lum)
        assertTrue("$label: layers in order $steps", steps.zipWithNext().all { (a, b) -> a < b })
        assertTrue("$label: bg is dark", lum(c.bg) < 0.02)
        listOf(c.bg, c.surface, c.card, c.cardHi, c.line).forEach { assertTrue("$label: opaque", ArtPalette.alpha(it) == 255) }
    }

    @Test fun hsvRoundTrips() {
        listOf(rgb(255, 0, 0), rgb(0, 255, 0), rgb(0, 0, 255), rgb(139, 92, 246), rgb(250, 204, 21), rgb(12, 12, 12), rgb(255, 255, 255), rgb(0, 0, 0)).forEach { c ->
            val (h, s, v) = rgbToHsv(c)
            assertEquals(c, hsvToRgb(h, s, v))
        }
        assertEquals(0f, hue(rgb(255, 0, 0)), 0.01f)
        assertEquals(120f, hue(rgb(0, 255, 0)), 0.01f)
        assertEquals(240f, hue(rgb(0, 0, 255)), 0.01f)
        assertEquals(0f, rgbToHsv(rgb(128, 128, 128))[1], 0.001f)
    }

    @Test fun contrastMatchesWcag() {
        assertEquals(21.0, contrast(rgb(255, 255, 255), rgb(0, 0, 0)), 0.01)
        assertEquals(1.0, contrast(rgb(90, 40, 200), rgb(90, 40, 200)), 0.0001)
        // #767676 on white is the classic 4.54:1.
        assertEquals(4.54, contrast(rgb(0x76, 0x76, 0x76), rgb(255, 255, 255)), 0.01)
        assertEquals(contrast(rgb(10, 20, 30), rgb(200, 100, 50)), contrast(rgb(200, 100, 50), rgb(10, 20, 30)), 1e-9)
        assertEquals(20f, ArtPalette.hueDistance(350f, 10f), 0.001f)
        assertEquals(180f, ArtPalette.hueDistance(0f, 180f), 0.001f)
    }

    @Test fun accentComesFromTheMostVividColourAndBackgroundFromTheLargest() {
        // Mostly a dull dark teal sky, with a small, very vivid orange: the orange is the accent, the teal tints the dark.
        val c = ArtPalette.derive(art(rgb(30, 70, 80) to 0.8, rgb(255, 120, 20) to 0.2))
        assertReadable(c, "teal+orange")
        assertTrue("accent is orange: ${hue(c.accent)}", hue(c.accent) in 15f..40f)
        assertTrue("bg is teal: ${hue(c.bg)}", hue(c.bg) in 170f..210f)
        // The teal is far enough round the wheel to be the second accent.
        assertTrue("accent2 is teal: ${hue(c.accent2)}", hue(c.accent2) in 165f..215f)
        assertTrue("accent is vivid", rgbToHsv(c.accent)[1] >= 0.45f)
    }

    @Test fun oneColourArtGetsAPaleTintAsSecondAccent() {
        val c = ArtPalette.derive(art(rgb(200, 30, 60) to 1.0))
        assertReadable(c, "mono red")
        assertTrue(ArtPalette.hueDistance(hue(c.accent), 348f) < 15f)
        assertTrue("accent2 is a pale tint", rgbToHsv(c.accent2)[1] < 0.4f && rgbToHsv(c.accent2)[2] > 0.9f)
    }

    @Test fun greyscaleArtMakesANearMonochromeTheme() {
        val grey = IntArray(48 * 48) { val v = (it * 7) % 256; rgb(v, v, v) }
        val c = ArtPalette.derive(grey)
        assertReadable(c, "greyscale")
        assertTrue("backgrounds barely tinted", rgbToHsv(c.card)[1] < 0.15f)
        assertTrue("accent is soft", rgbToHsv(c.accent)[1] <= 0.35f)
    }

    @Test fun veryBrightArtStillGivesADarkReadableTheme() {
        val c1 = ArtPalette.derive(art(rgb(255, 255, 250) to 0.6, rgb(255, 240, 120) to 0.4))
        assertReadable(c1, "bright yellow")
        assertTrue(hue(c1.accent) in 40f..65f)
        assertReadable(ArtPalette.derive(IntArray(48 * 48) { rgb(255, 255, 255) }), "pure white")
        // Neon greens and yellows are very bright: the backgrounds must still be as dark as a blue theme's.
        val green = ArtPalette.derive(art(rgb(60, 255, 40) to 1.0))
        val blue = ArtPalette.derive(art(rgb(30, 60, 255) to 1.0))
        assertReadable(green, "neon green"); assertReadable(blue, "pure blue")
        assertEquals(lum(blue.bg), lum(green.bg), 0.002)
    }

    @Test fun veryDarkArtStillFindsItsHueAndLightsTheAccent() {
        val c = ArtPalette.derive(art(rgb(8, 8, 10) to 0.7, rgb(20, 24, 70) to 0.3))
        assertReadable(c, "dark navy")
        assertTrue("accent is blue: ${hue(c.accent)}", hue(c.accent) in 215f..250f)
        assertTrue("accent is lit", rgbToHsv(c.accent)[2] >= 0.85f)
        assertReadable(ArtPalette.derive(IntArray(48 * 48) { rgb(0, 0, 0) }), "pure black")
    }

    @Test fun pureBlueAccentIsLiftedUntilVisible() {
        val c = ArtPalette.derive(art(rgb(0, 0, 255) to 1.0))
        assertReadable(c, "blue")
        assertTrue("lifted above pure blue", lum(c.accent) > lum(rgb(0, 0, 255)))
    }

    @Test fun noArtFallsBackToTheSeedColour() {
        val c = ArtPalette.derive(IntArray(0), 0xFF34D399.toInt())
        assertReadable(c, "seed")
        assertTrue(ArtPalette.hueDistance(hue(c.accent), hue(0xFF34D399.toInt())) < 12f)
        // Fully transparent art counts as no art.
        assertReadable(ArtPalette.derive(IntArray(100) { 0x00FF0000 }, 0xFF94A3B8.toInt()), "transparent")
        assertReadable(ArtPalette.derive(IntArray(0), 0xFF808080.toInt()), "grey seed")
    }

    @Test fun randomArtIsAlwaysReadable() {
        val rnd = Random(42)
        repeat(300) { n ->
            val k = rnd.nextInt(1, 6)
            val colours = List(k) { rgb(rnd.nextInt(256), rnd.nextInt(256), rnd.nextInt(256)) to rnd.nextDouble(0.05, 1.0) }
            val total = colours.sumOf { it.second }
            assertReadable(ArtPalette.derive(art(*colours.map { it.first to it.second / total }.toTypedArray(), seed = n)), "random #$n")
        }
    }

    @Test fun savedThemeRoundTripsAndRejectsJunk() {
        val c = ArtPalette.derive(art(rgb(140, 60, 200) to 1.0))
        val s = ArtPalette.Saved(367520, "From Hollow Knight | Voidheart Edition", c)
        val back = ArtPalette.Saved.decode(s.encode())
        assertNotNull(back); assertEquals(s, back)
        assertNull(ArtPalette.Saved.decode(""))
        assertNull(ArtPalette.Saved.decode("abc|1|2"))
        assertNull(ArtPalette.Saved.decode("12|zz|00|00|00|00|00|00|00|Name"))
        assertNull(ArtPalette.Saved.decode(s.copy(name = "X").encode().dropLast(1) + " "))
    }
}
