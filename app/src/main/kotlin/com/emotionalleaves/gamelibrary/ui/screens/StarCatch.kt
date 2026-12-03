package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.domain.Pet
import com.emotionalleaves.gamelibrary.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** One falling star. Positions are fractions of the play area; times are seconds since the round began. */
private class Falling(val x: Float, val born: Float, val speed: Float, val spin: Float) {
    var caughtAt = -1f
    var caughtFrom = Offset.Zero
}

private class Spark(val at: Offset, val born: Float, val angle: Float)

/**
 * Star Catch: a 30-second game with your companion. Tap the falling stars; each one you catch flies to your
 * companion, who hops. Missing one costs nothing. The day's first round earns a little XP.
 */
@Composable
fun StarCatchScreen(state: AppState) = com.emotionalleaves.gamelibrary.ui.ForceDark { StarCatchScreenBody(state) }

/** Dark by design: stays dark in the light mode too (see ForceDark). */
@Composable
private fun StarCatchScreenBody(state: AppState) {
    val repo = state.repo
    val p = LocalPalette.current
    val pet by rememberIO(Unit, null as com.emotionalleaves.gamelibrary.data.Repo.PetState?) { repo.pet() }
    var round by remember { mutableIntStateOf(0) }       // 0 = not started
    var caught by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(false) }
    var hop by remember { mutableIntStateOf(0) }
    val best by rememberIO(finished, 0) { repo.db.int("starcatch_best", 0) }
    val clock = remember { mutableFloatStateOf(0f) }
    val stars = remember { ArrayList<Falling>() }
    val sparks = remember { ArrayList<Spark>() }
    val dust = remember { val r = Random(11); FloatArray(70 * 3) { r.nextFloat() } }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    LaunchedEffect(round) {
        if (round == 0) return@LaunchedEffect
        stars.clear(); sparks.clear(); caught = 0; finished = false
        val rnd = Random(round * 7919 + System.nanoTime().toInt())
        var nextSpawn = 0.3f
        val t0 = withInfiniteAnimationFrameMillis { it }
        while (true) {
            val t = withInfiniteAnimationFrameMillis { (it - t0) / 1000f }
            clock.floatValue = t
            if (t >= ROUND_SECONDS) break
            if (t >= nextSpawn) {
                // Stars come a little faster as the round goes on.
                val pace = 1f + t / ROUND_SECONDS
                stars += Falling(0.08f + rnd.nextFloat() * 0.84f, t, (0.22f + rnd.nextFloat() * 0.12f) * pace, rnd.nextFloat() * 2f - 1f)
                nextSpawn = t + (0.75f - 0.35f * t / ROUND_SECONDS) * (0.7f + rnd.nextFloat() * 0.6f)
            }
            stars.removeAll { (it.caughtAt < 0 && (t - it.born) * it.speed > 1.1f) || (it.caughtAt >= 0 && t - it.caughtAt > 0.5f) }
            sparks.removeAll { t - it.born > 0.6f }
        }
        state.sfx.play("chime", 0.5f)
        // Saved and celebrated in the app's scope, so tapping Play again or Done straight away can't lose it.
        val score = caught
        state.scope.launch { val r = withContext(Dispatchers.IO) { repo.starCatchDone(score) }; state.reward(r) }
        finished = true
    }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("starcatch").title)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0A0820), Color(0xFF1C1450), Color(0xFF2A1E63))))) {
            val running = round > 0 && !finished
            Canvas(Modifier.fillMaxSize().pointerInput(running) {
                if (!running) return@pointerInput
                detectTapGestures { tap ->
                    val t = clock.floatValue
                    val w = size.width.toFloat(); val h = size.height.toFloat()
                    val hit = stars.filter { it.caughtAt < 0 }.minByOrNull { s -> (Offset(s.x * w, (t - s.born) * s.speed * h) - tap).getDistanceSquared() }
                    if (hit != null) {
                        val pos = Offset(hit.x * w, (t - hit.born) * hit.speed * h)
                        if ((pos - tap).getDistance() < 56.dp.toPx()) {
                            hit.caughtAt = t; hit.caughtFrom = pos
                            repeat(8) { sparks += Spark(pos, t, it * PI.toFloat() / 4) }
                            caught++; hop++
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            state.sfx.play("tick", 0.35f)
                        }
                    }
                }
            }) {
                val t = clock.floatValue
                val w = size.width; val h = size.height
                val petAt = Offset(w / 2, h - 90.dp.toPx())
                for (i in 0 until dust.size / 3) drawCircle(Color.White.copy(alpha = 0.12f + 0.3f * dust[i * 3 + 2]), (0.8f + dust[i * 3 + 2] * 1.2f) * density,
                    Offset(dust[i * 3] * w, dust[i * 3 + 1] * h))
                val path = Path()
                stars.forEach { s ->
                    val pos = if (s.caughtAt < 0) Offset(s.x * w, (t - s.born) * s.speed * h)
                    else { val k = ((t - s.caughtAt) / 0.5f).coerceIn(0f, 1f); s.caughtFrom + (petAt - s.caughtFrom) * (k * k) }
                    val r = 16.dp.toPx() * (if (s.caughtAt >= 0) 1f - ((t - s.caughtAt) / 0.5f).coerceIn(0f, 0.8f) else 1f)
                    drawCircle(Brush.radialGradient(listOf(Color(0x66FFE08A), Color.Transparent), pos, r * 2.4f), r * 2.4f, pos)
                    path.reset()
                    val rot = t * 2f * s.spin
                    for (i in 0 until 10) {
                        val a = rot + i * PI.toFloat() / 5 - PI.toFloat() / 2
                        val rr = if (i % 2 == 0) r else r * 0.45f
                        val pt = Offset(pos.x + cos(a) * rr, pos.y + sin(a) * rr)
                        if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                    }
                    path.close()
                    drawPath(path, Color(0xFFFFD54A))
                }
                sparks.forEach { sp ->
                    val k = ((t - sp.born) / 0.6f).coerceIn(0f, 1f)
                    val d = 40.dp.toPx() * k
                    drawCircle(Color(0xFFFFF3C4).copy(alpha = 1f - k), 3.dp.toPx() * (1f - k * 0.5f), sp.at + Offset(cos(sp.angle) * d, sin(sp.angle) * d))
                }
                // Timer bar along the top.
                if (round > 0) {
                    val left = (1f - t / ROUND_SECONDS).coerceIn(0f, 1f)
                    drawRect(Color.White.copy(alpha = 0.1f), Offset.Zero, androidx.compose.ui.geometry.Size(w, 4.dp.toPx()))
                    drawRect(Brush.horizontalGradient(listOf(p.accent2, GoldFill)), Offset.Zero, androidx.compose.ui.geometry.Size(w * left, 4.dp.toPx()))
                }
            }
            pet?.let { pt ->
                PetCreature(pt.stage, pt.hue, Pet.Mood.Happy, pt.level, Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp).size(120.dp),
                    hat = pt.hat, bounceKey = hop, form = pt.form)
            }
            Text("⭐ $caught", color = TextMain, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp))
            if (round == 0 || finished) Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (finished) {
                    Text(if (caught >= best && caught > 0) "New best! 🎉" else "Lovely catching!", style = MaterialTheme.typography.headlineSmall, color = TextMain)
                    Text("You caught $caught star${if (caught == 1) "" else "s"}" + (pet?.let { " for ${it.name}" } ?: "") + ". Best: ${maxOf(best, caught)}",
                        color = Muted, textAlign = TextAlign.Center)
                    PrimaryButton("Play again", Modifier.fillMaxWidth()) { round++ }
                    TextButton({ state.pop() }) { Text("Done", color = p.accent2) }
                } else {
                    Text("Tap the falling stars", style = MaterialTheme.typography.headlineSmall, color = TextMain)
                    Text("${ROUND_SECONDS.toInt()} seconds. Every star you catch goes to ${pet?.name ?: "your companion"}. Missing one is fine.",
                        color = Muted, textAlign = TextAlign.Center)
                    if (best > 0) Text("Your best: $best", color = Gold, style = MaterialTheme.typography.labelLarge)
                    PrimaryButton("Start", Modifier.fillMaxWidth()) { round++ }
                }
            }
        }
    }
}

private const val ROUND_SECONDS = 30f
