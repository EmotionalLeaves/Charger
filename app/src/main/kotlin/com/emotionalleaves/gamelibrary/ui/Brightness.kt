package com.emotionalleaves.gamelibrary.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.emotionalleaves.gamelibrary.domain.ArtPalette

/** How light the app is: chosen in Settings → Theme. Stored by [key]. */
enum class Brightness(val key: String, val label: String, val emoji: String) {
    DARK("dark", "Dark", "🌙"),
    LIGHT("light", "Light", "☀️"),
    BLACK("amoled", "Black", "⚫"),
    SYSTEM("system", "Like my phone", "📱");

    /** The mode this choice gives, with [systemDark] for "Like my phone". */
    fun resolve(systemDark: Boolean): Mode = when (this) {
        DARK -> Mode.DARK; LIGHT -> Mode.LIGHT; BLACK -> Mode.AMOLED
        SYSTEM -> if (systemDark) Mode.DARK else Mode.LIGHT
    }

    companion object {
        const val SETTING = "brightness"
        fun of(key: String?): Brightness = entries.firstOrNull { it.key == key } ?: DARK
    }
}

/** What a palette is drawn as: the original dark look, a light one, or dark on pure black (for OLED screens). */
enum class Mode { DARK, LIGHT, AMOLED }

/** The colours the dark themes have always used for text, gold and green (kept as they were). */
object DarkInk {
    val text = Color(0xFFFFFFFF)
    val muted = Color(0xFFB4ADD6)
    val soft = Color(0xFF7D76A6)
    val gold = Color(0xFFFBBF24)
    val green = Color(0xFF34D399)
    /** Dark ink on gold and green badges. */
    val onGold = Color(0xFF1A1033)
}

/**
 * Turns any dark palette (the built-in themes and "theme from a game" alike) into its light or black version,
 * from one set of rules, so every theme gets both without being written out twice:
 *
 * - Light: a soft off-white page tinted by the accent, near-white cards, ink-dark text in the accent's hue,
 *   and the accents deepened until they read on white (and white reads on them, for buttons).
 * - Black: the same colours on a pure black page, cards a little lifted off it.
 *
 * Every light colour used for text is checked against the page and the cards (WCAG: ≥ 4.5:1).
 */
object Shades {
    const val MIN_TEXT = 4.5
    const val MIN_SOFT = 3.0

    fun of(p: Palette, mode: Mode): Palette = when {
        p.mode == mode -> p
        p.mode != Mode.DARK -> p   // already derived: only dark palettes are turned
        mode == Mode.LIGHT -> light(p)
        mode == Mode.AMOLED -> black(p)
        else -> p
    }

    private fun black(p: Palette) = p.copy(
        mode = Mode.AMOLED, bg = Color.Black,
        surface = lerp(Color.Black, p.surface, 0.6f),   // cards keep their colour: lifted off the black page
        scrim = Color(0xCC000000),
    )

    private val PAPER = Color(0xFFFBFAFD)

    private fun light(p: Palette): Palette {
        val a = p.accent
        val bg = lerp(PAPER, a, 0.075f)
        val surface = lerp(Color.White, a, 0.04f)
        val card = lerp(Color.White, a, 0.02f)
        val cardHi = lerp(Color.White, a, 0.12f)
        val line = lerp(Color.White, a, 0.3f)
        // Text must read on the page, on cards and on the raised blocks (buttons, chips).
        val grounds = listOf(bg, surface, card, cardHi)
        val hue = hsv(a)[0]
        val text = readable(Color(ArtPalette.hsvToRgb(hue, 0.42f, 0.16f)), grounds, 12.0)
        val muted = readable(Color(ArtPalette.hsvToRgb(hue, 0.22f, 0.42f)), grounds, MIN_TEXT)
        val soft = readable(Color(ArtPalette.hsvToRgb(hue, 0.16f, 0.6f)), grounds, MIN_SOFT)
        // Buttons are accent → accentDeep with white text; accent2 is mostly used as text (labels, links).
        val accent = readable(a, listOf(Color.White, bg), MIN_TEXT)
        val accentDeep = readable(p.accentDeep, listOf(Color.White), 6.0)
        val accent2 = readable(p.accent2, grounds, MIN_TEXT)
        val gold = readable(Color(0xFFD97706), grounds, MIN_TEXT)   // from a deeper amber: darkened bright gold turns olive
        val green = readable(DarkInk.green, grounds, MIN_TEXT)
        return p.copy(
            mode = Mode.LIGHT, accent = accent, accentDeep = accentDeep, accent2 = accent2,
            bg = bg, surface = surface, card = card, cardHi = cardHi, line = line,
            text = text, textMuted = muted, textSoft = soft, gold = gold, green = green, onGold = Color.White,
            scrim = Color(0x80140F24),
        )
    }

    fun hsv(c: Color): FloatArray = ArtPalette.rgbToHsv(c.toArgb())

    fun contrast(a: Color, b: Color): Double = ArtPalette.contrast(a.toArgb(), b.toArgb())

    /** [c], darkened step by step (same hue and saturation) until it reaches [min] against every one of [grounds]. */
    fun readable(c: Color, grounds: List<Color>, min: Double): Color {
        val (h, s, v0) = hsv(c).let { Triple(it[0], it[1], it[2]) }
        var v = v0
        var out = c
        while (v > 0f && grounds.any { contrast(out, it) < min }) {
            v -= 0.01f
            out = Color(ArtPalette.hsvToRgb(h, s, v))
        }
        return out
    }
}
