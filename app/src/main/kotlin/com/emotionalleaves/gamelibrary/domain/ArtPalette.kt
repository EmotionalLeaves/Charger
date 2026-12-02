package com.emotionalleaves.gamelibrary.domain

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * "Theme from a game": turns a game's art (as ARGB pixels) into a full app palette.
 *
 * Pure maths, no Android: a hue histogram finds the art's most vivid colour (the accent), a second colour far
 * enough round the wheel to contrast with it, and the hue that covers most of the picture, which tints the dark
 * backgrounds. Every result is checked for readability: white text on the background ≥ 7:1, white and muted text
 * on cards ≥ 4.5:1, both accents ≥ 3:1 on cards, white button text on the deep accent ≥ 4.5:1 (and ≥ 2.5:1 on the bright accent).
 */
object ArtPalette {
    /** TextMain and Muted from the theme (kept here as ints so this stays plain Kotlin). */
    const val TEXT = 0xFFFFFFFF.toInt()
    const val MUTED = 0xFFB4ADD6.toInt()
    const val MIN_BG = 7.0
    const val MIN_CARD = 4.5
    const val MIN_ACCENT = 3.0
    const val MIN_BUTTON = 4.5
    /** White on the accent itself (the bright end of a button): about what the built-in themes give. */
    const val MIN_ACCENT_TEXT = 2.5

    /** The theme's colours as ARGB ints, in the order of [com.emotionalleaves.gamelibrary.ui.Palette]. */
    data class Colors(
        val accent: Int, val accentDeep: Int, val accent2: Int,
        val bg: Int, val surface: Int, val card: Int, val cardHi: Int, val line: Int,
    ) {
        fun toList() = listOf(accent, accentDeep, accent2, bg, surface, card, cardHi, line)
        companion object {
            fun fromList(l: List<Int>): Colors? = if (l.size != 8) null else Colors(l[0], l[1], l[2], l[3], l[4], l[5], l[6], l[7])
        }
    }

    /** A theme the user chose, as kept in settings: "appid|8 hex colours|name" (the name last, so it may hold anything). */
    data class Saved(val appid: Int, val name: String, val colors: Colors) {
        fun encode(): String = "$appid|" + colors.toList().joinToString("|") { "%08x".format(it) } + "|$name"
        companion object {
            fun decode(s: String): Saved? = runCatching {
                val parts = s.split("|", limit = 10)
                if (parts.size != 10) return null
                val colors = Colors.fromList(parts.subList(1, 9).map { it.toLong(16).toInt() }) ?: return null
                Saved(parts[0].toInt(), parts[9].ifBlank { return null }, colors)
            }.getOrNull()
        }
    }

    // ------------------------------------------------------------------ colour maths

    fun argb(r: Int, g: Int, b: Int, a: Int = 255): Int = (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    fun red(c: Int) = (c shr 16) and 255
    fun green(c: Int) = (c shr 8) and 255
    fun blue(c: Int) = c and 255
    fun alpha(c: Int) = (c ushr 24) and 255

    /** [hue 0–360, saturation 0–1, value 0–1]. */
    fun rgbToHsv(c: Int): FloatArray {
        val r = red(c) / 255f; val g = green(c) / 255f; val b = blue(c) / 255f
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val d = mx - mn
        val h = when {
            d == 0f -> 0f
            mx == r -> 60f * (((g - b) / d) % 6f)
            mx == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return floatArrayOf(h, if (mx == 0f) 0f else d / mx, mx)
    }

    fun hsvToRgb(h: Float, s: Float, v: Float): Int {
        val hh = ((h % 360f) + 360f) % 360f; val ss = s.coerceIn(0f, 1f); val vv = v.coerceIn(0f, 1f)
        val c = vv * ss; val x = c * (1f - abs((hh / 60f) % 2f - 1f)); val m = vv - c
        val (r, g, b) = when ((hh / 60f).toInt()) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        fun ch(f: Float) = Math.round((f + m) * 255f)
        return argb(ch(r), ch(g), ch(b))
    }

    /** WCAG relative luminance. */
    fun luminance(c: Int): Double {
        fun lin(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * lin(red(c)) + 0.7152 * lin(green(c)) + 0.0722 * lin(blue(c))
    }

    /** WCAG contrast ratio, 1–21. */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** Shortest distance between two hues, 0–180. */
    fun hueDistance(a: Float, b: Float): Float { val d = abs(a - b) % 360f; return if (d > 180f) 360f - d else d }

    // ------------------------------------------------------------------ palette

    private const val BINS = 24   // 15° each

    /** Background luminances that match the built-in themes (bg, surface, card, cardHi, line). */
    private val LUMS = doubleArrayOf(0.0048, 0.0085, 0.0145, 0.025, 0.046)

    /**
     * Builds a palette from the art's [pixels] (ARGB). With no pixels at all (art not loaded yet), it builds one
     * from [seed] instead (e.g. the game's genre colour), so there is always a valid theme.
     */
    fun derive(pixels: IntArray, seed: Int = 0xFF8B5CF6.toInt()): Colors {
        if (pixels.none { alpha(it) >= 128 }) return derive(intArrayOf(seed or (0xFF shl 24)), 0xFF8B5CF6.toInt())
        val vivid = DoubleArray(BINS); val area = DoubleArray(BINS)
        val hx = DoubleArray(BINS); val hy = DoubleArray(BINS); val sat = DoubleArray(BINS)
        var total = 0; var chroma = 0
        for (px in pixels) {
            if (alpha(px) < 128) continue
            total++
            val (h, s, v) = rgbToHsv(px)
            // Near-black and grey pixels say nothing reliable about hue.
            if (v < 0.07f || s < 0.14f || s * v < 0.05f) continue
            chroma++
            val bin = ((h / 360f) * BINS).toInt().coerceIn(0, BINS - 1)
            val w = (s * s * (0.35f + v)).toDouble()   // favour saturated, lit pixels
            vivid[bin] += w; area[bin] += 1.0
            val rad = Math.toRadians(h.toDouble())
            hx[bin] += cos(rad) * w; hy[bin] += sin(rad) * w; sat[bin] += s * w
        }
        val chromaFrac = if (total == 0) 0.0 else chroma.toDouble() / total

        val accentH: Float; val accentS: Float; val accent2H: Float; val accent2S: Float; val accent2V: Float
        val bgH: Float; val bgS: Float
        if (chroma == 0 || chromaFrac < 0.03) {
            // Greyscale art: a near-monochrome theme with just a breath of the seed's hue.
            val sh = rgbToHsv(seed)[0]
            accentH = sh; accentS = 0.3f
            accent2H = sh + 20f; accent2S = 0.08f; accent2V = 1f
            bgH = sh; bgS = 0.07f
        } else {
            fun smooth(a: DoubleArray, i: Int) = a[i] + 0.5 * (a[(i + BINS - 1) % BINS] + a[(i + 1) % BINS])
            fun meanHue(i: Int): Float {
                var x = 0.0; var y = 0.0
                for (k in -1..1) { val j = (i + k + BINS) % BINS; x += hx[j]; y += hy[j] }
                val d = Math.toDegrees(atan2(y, x)).toFloat()
                return if (d < 0f) d + 360f else d
            }
            fun meanSat(i: Int): Float {
                var s = 0.0; var w = 0.0
                for (k in -1..1) { val j = (i + k + BINS) % BINS; s += sat[j]; w += vivid[j] }
                return if (w == 0.0) 0.6f else (s / w).toFloat()
            }
            val score = DoubleArray(BINS) { smooth(vivid, it) }
            val a = score.indices.maxBy { score[it] }
            accentH = meanHue(a); accentS = (meanSat(a) * 1.1f).coerceIn(0.5f, 0.92f)
            // Second accent: the strongest colour at least 50° away; failing that, a pale tint of the first.
            val b = score.indices.filter { hueDistance((it + 0.5f) * 360f / BINS, accentH) >= 50f && score[it] >= score[a] * 0.06 }.maxByOrNull { score[it] }
            if (b != null) { accent2H = meanHue(b); accent2S = (meanSat(b) * 1.05f).coerceIn(0.4f, 0.85f); accent2V = 0.95f }
            else { accent2H = accentH + 25f; accent2S = 0.28f; accent2V = 1f }
            // Backgrounds: the hue that covers the most of the picture, as colourful as the art itself is.
            val areaScore = DoubleArray(BINS) { smooth(area, it) }
            bgH = meanHue(areaScore.indices.maxBy { areaScore[it] })
            bgS = (0.22 + 0.4 * min(1.0, chromaFrac * 1.4)).toFloat().coerceIn(0.22f, 0.6f)
        }

        // Dark backgrounds at fixed luminances (so a yellow theme is as dark as a blue one), darker still if needed.
        var k = 1.0; var bgs: List<Int>
        do {
            bgs = LUMS.mapIndexed { i, l -> atLuminance(bgH, if (i == 4) bgS * 0.9f else bgS, l * k) }
            k *= 0.85
        } while (contrast(TEXT, bgs[0]) < MIN_BG || contrast(TEXT, bgs[2]) < MIN_CARD || contrast(MUTED, bgs[2]) < MIN_CARD)
        val card = bgs[2]

        val accent = tame(lift(accentH, accentS, 0.95f, card, MIN_ACCENT), card)
        val accent2 = lift(accent2H, accent2S, accent2V, card, MIN_ACCENT)
        val deep = deepen(accentH, min(1f, rgbToHsv(accent)[1] + 0.08f), rgbToHsv(accent)[2] * 0.72f)
        return Colors(accent, deep, accent2, bgs[0], bgs[1], card, bgs[3], bgs[4])
    }

    /** The colour of hue [h] and saturation [s] whose luminance is closest to [target] (found by halving). */
    private fun atLuminance(h: Float, s: Float, target: Double): Int {
        var lo = 0f; var hi = 1f
        repeat(22) { val mid = (lo + hi) / 2f; if (luminance(hsvToRgb(h, s, mid)) > target) hi = mid else lo = mid }
        return hsvToRgb(h, s, lo)
    }

    /** Brightens (then whitens) a colour until it stands out from [against] by [min]. */
    private fun lift(h: Float, s0: Float, v0: Float, against: Int, min: Double): Int {
        var s = s0; var v = v0; var c = hsvToRgb(h, s, v); var guard = 0
        while (contrast(c, against) < min && guard++ < 200) {
            if (v < 1f) v = min(1f, v + 0.03f) else s = max(0f, s - 0.03f)
            c = hsvToRgb(h, s, v)
        }
        return c
    }

    /**
     * Very luminous hues (neon green, yellow) would make buttons too pale for their white text: deepen them a little,
     * to about where the built-in themes sit, but never so far that they stop standing out on cards.
     */
    private fun tame(c: Int, card: Int): Int {
        val (h, s, v0) = rgbToHsv(c)
        var v = v0; var out = c; var guard = 0
        while (contrast(TEXT, out) < MIN_ACCENT_TEXT && guard++ < 100) {
            val next = hsvToRgb(h, s, v - 0.02f)
            if (contrast(next, card) < MIN_ACCENT) break
            v -= 0.02f; out = next
        }
        return out
    }

    /** Darkens a colour until white text on it is easy to read. */
    private fun deepen(h: Float, s: Float, v0: Float): Int {
        var v = v0; var c = hsvToRgb(h, s, v); var guard = 0
        while (contrast(TEXT, c) < MIN_BUTTON && guard++ < 200) { v = max(0f, v - 0.02f); c = hsvToRgb(h, s, v) }
        return c
    }
}
