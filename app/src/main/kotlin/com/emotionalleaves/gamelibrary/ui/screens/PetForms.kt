package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Companion forms (see Pet.FORMS): markings and little features layered into drawPet once it's a Fluff.
 * Everything is in body units: (cx, baseY) is the bottom-centre of the body, bw × bh its size, so the top of the head is
 * baseY - bh. Head-top features are drawn before the hat, so a hat sits over them naturally. No allocation per frame:
 * shapes go through the shared scratch() path, positions live in the constant arrays below, strokes are drawLine.
 */

private val INK = Color(0xFF2A2238)

// Mage: twinkling star speckles (x, y as fractions of bw from cx and bh from baseY). The last two appear from Wingling.
private val MAGE_STARS = floatArrayOf(-0.33f, -0.78f, 0.36f, -0.74f, -0.4f, -0.4f, 0.07f, -0.93f, -0.2f, -0.16f, 0.41f, -0.52f, -0.06f, -0.1f)
private val MAGE_SATCHEL = Color(0xFF9A5B34)
private val MAGE_FLAP = Color(0xFF7A4326)
private val MAGE_STRAP = Color(0xFF5B2F1C)
private val STAR_GOLD = Color(0xFFFFD84A)
private val MAGE_CAPE = Color(0xFF4B3FA6)
private val MAGE_CAPE_DARK = Color(0xFF362C82)

// Confetti: sprinkles (x, y, angle in degrees); the last three from Wingling.
private val SPRINKLES = floatArrayOf(
    -0.36f, -0.74f, 30f, 0.33f, -0.8f, -40f, -0.42f, -0.42f, 70f, 0.42f, -0.46f, 10f, -0.22f, -0.15f, -20f, 0.24f, -0.12f, 50f,
    0.02f, -0.92f, 80f, -0.3f, -0.28f, -60f, 0.36f, -0.27f, 100f,
)
private val SPRINKLE_COLORS = longArrayOf(0xFFFF5C8A, 0xFFFFD23F, 0xFF3DDCFF, 0xFF7CE38B, 0xFFB18CFF, 0xFFFF9F43)

// Snug: fluff bumps peeking out around the body (x, y, radius as fractions of bw / bh / bw).
private val SNUG_FLUFF = floatArrayOf(-0.48f, -0.52f, 0.085f, -0.5f, -0.33f, 0.09f, -0.46f, -0.15f, 0.08f, 0.48f, -0.52f, 0.085f, 0.5f, -0.33f, 0.09f, 0.46f, -0.15f, 0.08f)
// The cosy collar: (x, y-offset) along the neck, as fractions of bw / bh.
private val SNUG_COLLAR = floatArrayOf(-0.42f, 0f, -0.28f, 0.035f, -0.14f, 0.055f, 0f, 0.06f, 0.14f, 0.055f, 0.28f, 0.035f, 0.42f, 0f)
private val CREAM = Color(0xFFFBF5EA)
private val CREAM_SHADE = Color(0xFFE6DACB)
private val PARKA = Color(0xFF3E6EA8)
private val PARKA_DARK = Color(0xFF2C5185)

// Puzzler: argyle diamonds on the flanks (x, y, size).
private val DIAMONDS = floatArrayOf(-0.38f, -0.52f, 0.09f, -0.4f, -0.28f, 0.08f, 0.38f, -0.52f, 0.09f, 0.4f, -0.28f, 0.08f, -0.24f, -0.12f, 0.06f, 0.24f, -0.12f, 0.06f)
private val SPRING = Color(0xFFC9D2DE)
private val SPRING_DARK = Color(0xFF7E8A9C)

// Tinker
private val BRASS = Color(0xFFE0A93B)
private val BRASS_DARK = Color(0xFF9C6B1C)
private val LENS = Color(0xFF9FE3FF)
private val COS8 = FloatArray(8) { cos(it * PI / 4).toFloat() }
private val SIN8 = FloatArray(8) { sin(it * PI / 4).toFloat() }

// Wanderer
private val SCARF = Color(0xFFE5534B)
private val SCARF_DARK = Color(0xFFB5352F)
private val SCARF_STRIPE = Color(0xFFFFD6A0)

// Ace
private val VISOR = Color(0xFF42E6FF)
private val CHEVRON = Color(0xFFFF9F1C)

// Meadow
private val LEAF = Color(0xFF5DC46A)
private val LEAF_DARK = Color(0xFF2F8F45)
private val FRECKLE = Color(0xFF8A4B2E)

// Confetti
private val BOW = Color(0xFF2E3A8C)
private val BOW_DOT = Color(0xFFFFD23F)

/** Extra height (in bh) the form stands at: the Puzzler bobs on its springs. */
internal fun formLift(form: String, t: Float): Float = if (form == "puzzler") 0.14f + 0.03f * sin(t * 5f) else 0f

/** Behind the body: tails, springs, fluff. [lift] is how far (px) the body is raised above the ground by [formLift]. */
internal fun DrawScope.drawFormBack(form: String, stage: Int, cx: Float, baseY: Float, bw: Float, bh: Float, t: Float, lift: Float,
                                    body: Color, shade: Color, light: Color) {
    when (form) {
        "puzzler" -> {
            // Two springy coils down to the ground.
            val ground = baseY + lift + bh * 0.02f
            for (side in SIDES) {
                val fx = cx + side * bw * 0.22f
                val top = baseY - bh * 0.02f
                val n = 5
                val seg = (ground - top) / n
                var x0 = fx - bw * 0.07f; var y0 = top
                for (k in 1..n) {
                    val x1 = if (k % 2 == 1) fx + bw * 0.07f else fx - bw * 0.07f
                    val y1 = top + seg * k
                    drawLine(if (k % 2 == 1) SPRING else SPRING_DARK, Offset(x0, y0), Offset(x1, y1), bw * 0.045f, StrokeCap.Round)
                    x0 = x1; y0 = y1
                }
                drawRoundRect(SPRING_DARK, Offset(fx - bw * 0.1f, ground - bh * 0.03f), Size(bw * 0.2f, bh * 0.05f), CornerRadius(bh * 0.025f))
            }
        }
        "scrapper" -> {
            // A zigzag lightning tail, flicking.
            val wag = sin(t * 4f) * 8f
            rotate(wag, Offset(cx + bw * 0.42f, baseY - bh * 0.2f)) {
                val x = cx + bw * 0.42f; val y = baseY - bh * 0.2f
                val p = scratch().apply { reset()
                    moveTo(x, y - bh * 0.06f); lineTo(x + bw * 0.2f, y - bh * 0.16f); lineTo(x + bw * 0.15f, y - bh * 0.24f)
                    lineTo(x + bw * 0.32f, y - bh * 0.36f); lineTo(x + bw * 0.22f, y - bh * 0.12f); lineTo(x + bw * 0.27f, y - bh * 0.06f)
                    lineTo(x, y + bh * 0.06f); close() }
                drawPath(p, shade)
            }
        }
        "meadow" -> {
            // A big leaf for a tail.
            val sway = sin(t * 1.6f) * 6f
            rotate(-35f + sway, Offset(cx + bw * 0.4f, baseY - bh * 0.18f)) {
                val x = cx + bw * 0.4f; val y = baseY - bh * 0.18f
                val p = scratch().apply { reset()
                    moveTo(x, y); quadraticTo(x + bw * 0.16f, y - bh * 0.2f, x + bw * 0.38f, y - bh * 0.02f)
                    quadraticTo(x + bw * 0.16f, y + bh * 0.16f, x, y); close() }
                drawPath(p, LEAF)
                drawLine(LEAF_DARK, Offset(x, y), Offset(x + bw * 0.34f, y - bh * 0.02f), bw * 0.018f, StrokeCap.Round)
            }
        }
        "snug" -> {
            // Fluffy edges and a pom-pom tail.
            for (i in SNUG_FLUFF.indices step 3) drawCircle(body, bw * SNUG_FLUFF[i + 2], Offset(cx + bw * SNUG_FLUFF[i], baseY + bh * SNUG_FLUFF[i + 1]))
            val tc = Offset(cx + bw * 0.5f, baseY - bh * 0.12f + sin(t * 2.5f) * bh * 0.01f)
            drawCircle(CREAM_SHADE, bw * 0.12f, tc)
            drawCircle(CREAM, bw * 0.1f, Offset(tc.x - bw * 0.01f, tc.y - bw * 0.015f))
        }
        "wanderer" -> {
            // The long end of the scarf streams out behind in the breeze.
            val y = baseY - bh * 0.3f
            val wave = sin(t * 4f)
            val p = scratch().apply { reset()
                moveTo(cx + bw * 0.3f, y - bh * 0.04f)
                quadraticTo(cx + bw * 0.5f, y - bh * (0.1f + 0.05f * wave), cx + bw * 0.68f, y - bh * (0.04f + 0.06f * wave))
                lineTo(cx + bw * 0.66f, y + bh * (0.08f - 0.05f * wave))
                quadraticTo(cx + bw * 0.5f, y + bh * (0.04f + 0.04f * wave), cx + bw * 0.3f, y + bh * 0.08f); close() }
            drawPath(p, SCARF_DARK)
            for (k in 0..2) {
                val fx = cx + bw * 0.665f
                val fy = y - bh * (0.02f + 0.06f * wave) + k * bh * 0.04f
                drawLine(SCARF_DARK, Offset(fx, fy), Offset(fx + bw * 0.06f, fy + bh * 0.01f * wave), bw * 0.02f, StrokeCap.Round)
            }
        }
    }
}

/** Ears for forms with their own; false = draw the usual ones. */
internal fun DrawScope.drawFormEars(form: String, cx: Float, baseY: Float, bw: Float, bh: Float, t: Float,
                                    body: Color, shade: Color, light: Color): Boolean {
    when (form) {
        "scrapper" -> for (side in SIDES) {
            // Tall and pointy, swept outwards; the left one has a little nick.
            val ex = cx + side * bw * 0.28f; val ey = baseY - bh * 0.84f
            val wig = sin(t * 3f + side) * bw * 0.015f
            val p = scratch().apply { reset()
                moveTo(ex - bw * 0.14f, ey + bh * 0.06f)
                if (side < 0) { lineTo(ex - bw * 0.1f + wig, ey - bh * 0.22f); lineTo(ex - bw * 0.04f, ey - bh * 0.24f); lineTo(ex - bw * 0.1f + wig, ey - bh * 0.3f) }
                else lineTo(ex + side * bw * 0.1f + wig, ey - bh * 0.42f)
                if (side < 0) lineTo(ex - bw * 0.12f + wig, ey - bh * 0.42f)
                lineTo(ex + bw * 0.14f, ey + bh * 0.06f); close() }
            drawPath(p, body)
            drawLine(shade.copy(alpha = 0.6f), Offset(ex + side * bw * 0.02f, ey + bh * 0.02f), Offset(ex + side * bw * 0.06f + wig, ey - bh * 0.26f), bw * 0.04f, StrokeCap.Round)
        }
        "puzzler" -> for (side in SIDES) {
            // Crisp triangles, like puzzle pieces.
            val ex = cx + side * bw * 0.27f; val ey = baseY - bh * 0.88f
            val p = scratch().apply { reset(); moveTo(ex - bw * 0.14f, ey + bh * 0.1f); lineTo(ex + side * bw * 0.04f, ey - bh * 0.27f); lineTo(ex + bw * 0.14f, ey + bh * 0.1f); close() }
            drawPath(p, body)
            val q = scratch().apply { reset(); moveTo(ex - bw * 0.06f, ey + bh * 0.06f); lineTo(ex + side * bw * 0.03f, ey - bh * 0.14f); lineTo(ex + bw * 0.06f, ey + bh * 0.06f); close() }
            drawPath(q, light)
        }
        "snug" -> for (side in SIDES) {
            // Round, fluffy and a bit fuzzy.
            val c = Offset(cx + side * bw * 0.31f, baseY - bh * 0.92f + sin(t * 2f + side) * bh * 0.008f)
            drawCircle(body, bw * 0.13f, c)
            drawCircle(CREAM, bw * 0.08f, Offset(c.x + side * bw * 0.005f, c.y + bh * 0.01f))
        }
        "meadow" -> for (side in SIDES) {
            // Soft, droopy, petal-like ears.
            rotate(side * (55f + sin(t * 2f + side) * 4f), Offset(cx + side * bw * 0.3f, baseY - bh * 0.84f)) {
                val c = Offset(cx + side * bw * 0.3f, baseY - bh * 0.84f)
                drawOval(body, Offset(c.x - bw * 0.09f, c.y - bh * 0.3f), Size(bw * 0.18f, bh * 0.32f))
                drawOval(light.copy(alpha = 0.7f), Offset(c.x - bw * 0.045f, c.y - bh * 0.24f), Size(bw * 0.09f, bh * 0.2f))
            }
        }
        else -> return false
    }
    return true
}

/** Markings on the body, under the face. */
internal fun DrawScope.drawFormBody(form: String, stage: Int, cx: Float, baseY: Float, bw: Float, bh: Float, t: Float,
                                    body: Color, shade: Color, light: Color, hat: String) {
    when (form) {
        "mage" -> {
            val n = if (stage >= 3) MAGE_STARS.size / 2 else MAGE_STARS.size / 2 - 2
            for (i in 0 until n) {
                if (i == 3 && hat != "none") continue   // the forehead star hides under a hat
                val tw = 0.8f + 0.3f * sin(t * 3f + i * 1.7f)
                val c = Offset(cx + bw * MAGE_STARS[i * 2], baseY + bh * MAGE_STARS[i * 2 + 1])
                sparkle(c, bw * 0.085f * tw, shade.copy(alpha = 0.55f))
                sparkle(c, bw * 0.07f * tw, STAR_GOLD)
            }
        }
        "confetti" -> {
            val n = if (stage >= 3) SPRINKLES.size / 3 else SPRINKLES.size / 3 - 3
            for (i in 0 until n) {
                if (i == 6 && hat != "none") continue
                val x = cx + bw * SPRINKLES[i * 3]; val y = baseY + bh * SPRINKLES[i * 3 + 1]
                val a = SPRINKLES[i * 3 + 2] * (PI.toFloat() / 180f)
                val dx = cos(a) * bw * 0.04f; val dy = sin(a) * bw * 0.04f
                drawLine(Color(SPRINKLE_COLORS[i % SPRINKLE_COLORS.size]), Offset(x - dx, y - dy), Offset(x + dx, y + dy), bw * 0.035f, StrokeCap.Round)
            }
        }
        "puzzler" -> {
            for (i in DIAMONDS.indices step 3) {
                val c = Offset(cx + bw * DIAMONDS[i], baseY + bh * DIAMONDS[i + 1]); val s = bw * DIAMONDS[i + 2]
                val p = scratch().apply { reset(); moveTo(c.x, c.y - s); lineTo(c.x + s * 0.75f, c.y); lineTo(c.x, c.y + s); lineTo(c.x - s * 0.75f, c.y); close() }
                drawPath(p, if ((i / 3) % 2 == 0) shade.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.7f))
            }
            // A puzzle piece on the tummy.
            val col = shade.copy(alpha = 0.7f)
            val s = bw * 0.13f; val x = cx - s / 2; val y = baseY - bh * 0.27f
            drawRoundRect(col, Offset(x, y), Size(s, s), CornerRadius(s * 0.15f))
            drawCircle(col, s * 0.22f, Offset(cx, y - s * 0.08f))
            drawCircle(col, s * 0.22f, Offset(x + s * 1.08f, y + s / 2))
        }
        "tinker" -> {
            // A cog mark on the tummy, turning slowly.
            val c = Offset(cx, baseY - bh * 0.24f); val r = bw * 0.075f
            val turn = t * 0.6f; val ct = cos(turn); val st = sin(turn)
            val col = shade.copy(alpha = 0.75f)
            for (k in 0 until 8) {
                val ax = COS8[k] * ct - SIN8[k] * st; val ay = SIN8[k] * ct + COS8[k] * st
                drawLine(col, Offset(c.x + ax * r, c.y + ay * r), Offset(c.x + ax * r * 1.45f, c.y + ay * r * 1.45f), r * 0.5f)
            }
            drawCircle(col, r * 1.1f, c)
            drawCircle(light, r * 0.45f, c)
        }
        "ace" -> for (k in 0..1) {
            // Two rank chevrons on the arm.
            val x = cx - bw * 0.38f; val y = baseY - bh * (0.36f - k * 0.1f)
            drawLine(CHEVRON, Offset(x - bw * 0.07f, y - bh * 0.03f), Offset(x, y + bh * 0.02f), bw * 0.035f, StrokeCap.Round)
            drawLine(CHEVRON, Offset(x, y + bh * 0.02f), Offset(x + bw * 0.07f, y - bh * 0.03f), bw * 0.035f, StrokeCap.Round)
        }
        "scrapper" -> {
            // Spiky tufts: cheeks and the top of the head.
            for (side in SIDES) for (k in 0..1) {
                val y = baseY - bh * (0.5f - k * 0.14f)
                val x = cx + side * bw * 0.47f
                val p = scratch().apply { reset(); moveTo(x - side * bw * 0.04f, y - bh * 0.07f); lineTo(x + side * bw * 0.1f, y - bh * 0.02f + k * bh * 0.03f); lineTo(x - side * bw * 0.04f, y + bh * 0.05f); close() }
                drawPath(p, body)
            }
            if (hat == "none") {
                val top = baseY - bh
                val p = scratch().apply { reset()
                    moveTo(cx - bw * 0.14f, top + bh * 0.07f); lineTo(cx - bw * 0.1f, top - bh * 0.1f); lineTo(cx - bw * 0.03f, top + bh * 0.03f)
                    lineTo(cx + bw * 0.03f, top - bh * 0.14f); lineTo(cx + bw * 0.07f, top + bh * 0.03f); lineTo(cx + bw * 0.14f, top - bh * 0.08f)
                    lineTo(cx + bw * 0.15f, top + bh * 0.08f); close() }
                drawPath(p, body)
            }
        }
        "snug" -> {
            // A fluffy winter coat: a fleecy lower half with a scalloped trim and two toggles.
            val y = baseY - bh * 0.27f
            drawOval(PARKA_DARK, Offset(cx - bw * 0.53f, y - bh * 0.01f), Size(bw * 1.06f, bh * 0.32f))
            drawOval(PARKA, Offset(cx - bw * 0.52f, y - bh * 0.03f), Size(bw * 1.04f, bh * 0.3f))
            val trim = scratch().apply { reset()
                moveTo(cx - bw * 0.5f, y - bh * 0.02f); quadraticTo(cx, y + bh * 0.1f, cx + bw * 0.5f, y - bh * 0.02f)
                lineTo(cx + bw * 0.48f, y + bh * 0.07f); quadraticTo(cx, y + bh * 0.2f, cx - bw * 0.48f, y + bh * 0.07f); close() }
            drawPath(trim, CREAM_SHADE)
            for (i in SNUG_COLLAR.indices step 2) drawCircle(CREAM, bw * 0.085f, Offset(cx + bw * SNUG_COLLAR[i] * 1.08f, y + bh * SNUG_COLLAR[i + 1] * 0.75f))
            for (k in 0..1) drawRoundRect(CREAM, Offset(cx - bw * 0.05f, y + bh * (0.15f + k * 0.07f)), Size(bw * 0.1f, bh * 0.035f), CornerRadius(bh * 0.02f))
        }
    }
}

/** Accessories in front of the face (brows, visor, goggles, scarf, satchel…), drawn before the hat. */
internal fun DrawScope.drawFormFront(form: String, stage: Int, cx: Float, baseY: Float, bw: Float, bh: Float, t: Float,
                                     eyeY: Float, eyeDx: Float, er: Float, sleepy: Boolean, hat: String) {
    when (form) {
        "mage" -> {
            // A little starry capelet…
            val ny = baseY - bh * 0.3f
            val cape = scratch().apply { reset()
                moveTo(cx - bw * 0.47f, ny - bh * 0.04f); quadraticTo(cx, ny + bh * 0.06f, cx + bw * 0.47f, ny - bh * 0.04f)
                quadraticTo(cx + bw * 0.52f, ny + bh * 0.1f, cx + bw * 0.44f, ny + bh * 0.16f)
                quadraticTo(cx, ny + bh * 0.26f, cx - bw * 0.44f, ny + bh * 0.16f)
                quadraticTo(cx - bw * 0.52f, ny + bh * 0.1f, cx - bw * 0.47f, ny - bh * 0.04f); close() }
            drawPath(cape, MAGE_CAPE)
            drawLine(MAGE_CAPE_DARK, Offset(cx - bw * 0.44f, ny + bh * 0.13f), Offset(cx - bw * 0.2f, ny + bh * 0.19f), bw * 0.02f, StrokeCap.Round)
            sparkle(Offset(cx - bw * 0.27f, ny + bh * 0.09f), bw * 0.035f, STAR_GOLD)
            sparkle(Offset(cx + bw * 0.12f, ny + bh * 0.14f), bw * 0.03f, STAR_GOLD)
            // …held with a star clasp, and a satchel on a strap (full of scrolls, presumably).
            val x = cx + bw * 0.2f; val y = baseY - bh * 0.2f
            drawLine(MAGE_STRAP, Offset(cx, ny + bh * 0.03f), Offset(x + bw * 0.12f, y + bh * 0.02f), bw * 0.035f, StrokeCap.Round)
            drawCircle(MAGE_STRAP, bw * 0.05f, Offset(cx, ny + bh * 0.03f))
            sparkle(Offset(cx, ny + bh * 0.03f), bw * 0.06f, STAR_GOLD)
            drawRoundRect(MAGE_SATCHEL, Offset(x, y), Size(bw * 0.3f, bh * 0.24f), CornerRadius(bw * 0.05f))
            drawRoundRect(MAGE_FLAP, Offset(x, y), Size(bw * 0.3f, bh * 0.11f), CornerRadius(bw * 0.05f))
            sparkle(Offset(x + bw * 0.15f, y + bh * 0.11f), bw * 0.05f, STAR_GOLD)
        }
        "scrapper" -> {
            // Determined brows, and a plaster from the last run.
            for (side in SIDES) {
                val ex = cx + side * eyeDx
                val inner = if (sleepy) er * 1.6f else er * 1.25f
                drawLine(INK, Offset(ex + side * er * 1.05f, eyeY - er * 1.95f), Offset(ex - side * er * 0.75f, eyeY - inner), er * 0.45f, StrokeCap.Round)
            }
            rotate(-25f, Offset(cx + eyeDx + er * 0.6f, eyeY + er * 1.85f)) {
                val c = Offset(cx + eyeDx + er * 0.6f, eyeY + er * 1.85f)
                drawRoundRect(Color(0xFFF6D7B0), Offset(c.x - er * 1.1f, c.y - er * 0.4f), Size(er * 2.2f, er * 0.8f), CornerRadius(er * 0.35f))
                drawRect(Color(0xFFE7B98A), Offset(c.x - er * 0.35f, c.y - er * 0.4f), Size(er * 0.7f, er * 0.8f))
            }
        }
        "meadow" -> {
            // Freckles…
            for (side in SIDES) {
                val ex = cx + side * eyeDx
                drawCircle(FRECKLE.copy(alpha = 0.6f), er * 0.17f, Offset(ex + side * er * 0.15f, eyeY + er * 1.55f))
                drawCircle(FRECKLE.copy(alpha = 0.6f), er * 0.17f, Offset(ex + side * er * 0.75f, eyeY + er * 1.4f))
                drawCircle(FRECKLE.copy(alpha = 0.6f), er * 0.17f, Offset(ex + side * er * 0.5f, eyeY + er * 1.95f))
            }
            // …and a little sprout on the head.
            val top = baseY - bh
            val sway = sin(t * 1.5f) * 7f
            // Off to one side when a Starling's crown is showing, so the two don't tangle.
            val base = Offset(cx + bw * (if (stage >= 4 && hat == "none") 0.26f else 0.05f), top + bh * (if (stage >= 4 && hat == "none") 0.1f else 0.05f))
            rotate(sway, base) {
                val stem = Offset(base.x + bw * 0.02f, top - bh * 0.15f)
                drawLine(LEAF_DARK, base, stem, bw * 0.03f, StrokeCap.Round)
                rotate(-30f, stem) { drawOval(LEAF, Offset(stem.x - bw * 0.19f, stem.y - bh * 0.055f), Size(bw * 0.19f, bh * 0.11f)) }
                rotate(30f, stem) { drawOval(LEAF_DARK, Offset(stem.x, stem.y - bh * 0.055f), Size(bw * 0.17f, bh * 0.1f)) }
            }
        }
        "tinker" -> {
            // Goggles pushed up on the forehead.
            val y = eyeY - er * 2.55f
            drawLine(Color(0xFF4A3B33), Offset(cx - bw * 0.36f, y + er * 0.2f), Offset(cx + bw * 0.36f, y + er * 0.2f), er * 0.7f, StrokeCap.Round)
            for (side in SIDES) {
                val c = Offset(cx + side * er * 1.3f, y)
                drawCircle(BRASS_DARK, er * 1.2f, Offset(c.x, c.y + er * 0.12f))
                drawCircle(BRASS, er * 1.12f, c)
                drawCircle(LENS, er * 0.78f, c)
                drawCircle(Color.White.copy(alpha = 0.85f), er * 0.24f, Offset(c.x - er * 0.3f, c.y - er * 0.28f))
            }
            drawLine(BRASS_DARK, Offset(cx - er * 0.25f, y), Offset(cx + er * 0.25f, y), er * 0.35f)
        }
        "wanderer" -> {
            // A cosy scarf with a knot and a hanging end.
            val y = baseY - bh * 0.3f
            val p = scratch().apply { reset()
                moveTo(cx - bw * 0.49f, y - bh * 0.06f); quadraticTo(cx, y + bh * 0.04f, cx + bw * 0.49f, y - bh * 0.06f)
                lineTo(cx + bw * 0.5f, y + bh * 0.05f); quadraticTo(cx, y + bh * 0.15f, cx - bw * 0.5f, y + bh * 0.05f); close() }
            drawPath(p, SCARF)
            for (k in -2..2) { val x = cx + k * bw * 0.18f
                drawLine(SCARF_STRIPE.copy(alpha = 0.8f), Offset(x, y - bh * 0.03f + (if (k == 0) bh * 0.05f else bh * 0.02f * (2 - kotlin.math.abs(k)))), Offset(x, y + bh * 0.07f + (if (k == 0) bh * 0.04f else bh * 0.02f * (2 - kotlin.math.abs(k)))), bw * 0.025f) }
            val sway = sin(t * 2.2f) * 4f
            rotate(sway, Offset(cx - bw * 0.24f, y + bh * 0.06f)) {
                drawRoundRect(SCARF_DARK, Offset(cx - bw * 0.31f, y + bh * 0.04f), Size(bw * 0.14f, bh * 0.26f), CornerRadius(bw * 0.03f))
                drawLine(SCARF_STRIPE.copy(alpha = 0.8f), Offset(cx - bw * 0.31f, y + bh * 0.2f), Offset(cx - bw * 0.17f, y + bh * 0.2f), bw * 0.025f)
            }
            drawCircle(SCARF_DARK, bw * 0.055f, Offset(cx - bw * 0.24f, y + bh * 0.06f))
        }
        "ace" -> {
            // A tinted visor across the eyes.
            val y = eyeY - er * 1.35f
            drawRoundRect(VISOR.copy(alpha = 0.38f), Offset(cx - bw * 0.42f, y), Size(bw * 0.84f, er * 2.7f), CornerRadius(er * 1.1f))
            drawLine(Color.White.copy(alpha = 0.7f), Offset(cx - bw * 0.3f, y + er * 0.45f), Offset(cx + bw * 0.12f, y + er * 0.45f), er * 0.3f, StrokeCap.Round)
            drawLine(VISOR, Offset(cx - bw * 0.4f, y + er * 2.6f), Offset(cx + bw * 0.4f, y + er * 2.6f), er * 0.3f, StrokeCap.Round)
            for (side in SIDES) drawCircle(INK, er * 0.55f, Offset(cx + side * bw * 0.43f, y + er * 1.35f))
        }
        "snug" -> for (side in SIDES) {
            // Fluffy boots over the feet.
            drawOval(CREAM_SHADE, Offset(cx + side * bw * 0.22f - bw * 0.12f, baseY - bh * 0.08f), Size(bw * 0.24f, bh * 0.12f))
            drawOval(CREAM, Offset(cx + side * bw * 0.22f - bw * 0.12f, baseY - bh * 0.1f), Size(bw * 0.24f, bh * 0.11f))
        }
        "confetti" -> {
            // A dotty bow tie.
            val c = Offset(cx, baseY - bh * 0.27f)
            val wig = sin(t * 3f) * bh * 0.01f
            for (side in SIDES) {
                val p = scratch().apply { reset(); moveTo(c.x, c.y); lineTo(c.x + side * bw * 0.17f, c.y - bh * 0.08f + wig); lineTo(c.x + side * bw * 0.17f, c.y + bh * 0.08f - wig); close() }
                drawPath(p, BOW)
                drawCircle(BOW_DOT, bw * 0.018f, Offset(c.x + side * bw * 0.115f, c.y - bh * 0.01f))
            }
            drawCircle(BOW, bw * 0.045f, c)
        }
    }
}

/** A four-point twinkle. */
private fun DrawScope.sparkle(c: Offset, r: Float, color: Color) {
    val p = scratch().apply { reset()
        moveTo(c.x, c.y - r); quadraticTo(c.x, c.y, c.x + r, c.y); quadraticTo(c.x, c.y, c.x, c.y + r); quadraticTo(c.x, c.y, c.x - r, c.y); quadraticTo(c.x, c.y, c.x, c.y - r); close() }
    drawPath(p, color)
}
