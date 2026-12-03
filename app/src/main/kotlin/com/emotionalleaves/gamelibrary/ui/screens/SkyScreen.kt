package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.TextMain
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.domain.Sky
import com.emotionalleaves.gamelibrary.ui.*
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Your sky: every game you've played is a star, sized by hours, gathered into a constellation per genre.
 * Pinch to zoom, drag to look around, tap a star to see which game it is.
 */
@Composable
fun SkyScreen(state: AppState) = com.emotionalleaves.gamelibrary.ui.ForceDark { SkyScreenBody(state) }

/** Dark by design: stays dark in the light mode too (see ForceDark). */
@Composable
private fun SkyScreenBody(state: AppState) {
    val games by state.repo.games.collectAsState()
    // Built off the main thread: a big library takes a moment to lay out.
    val sky by produceState(emptyList<Sky.Constellation>(), games) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Sky.build(games) } }
    val stars = remember(sky) { sky.flatMap { it.stars } }
    val p = LocalPalette.current
    val calm = LocalCalm.current
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(calm) {
        val step = if (calm) 250L else 0L
        var last = -1000L
        val t0 = withInfiniteAnimationFrameMillis { it }
        while (true) withInfiniteAnimationFrameMillis { if (it - last >= step) { last = it; clock.floatValue = (it - t0) / 1000f } }
    }
    // Dust: faint background stars that never move, generated once.
    val dust = remember { val r = Random(7); FloatArray(260 * 3) { i -> when (i % 3) { 0 -> r.nextFloat(); 1 -> r.nextFloat() * Sky.HEIGHT; else -> r.nextFloat() } } }
    var zoom by remember { mutableFloatStateOf(1f) }
    var origin by remember { mutableStateOf<Offset?>(null) }   // screen position of the sky's top-left; null = centred
    var picked by remember { mutableStateOf<Sky.Star?>(null) }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(2200)) }
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Color.White.copy(alpha = 0.55f), fontSize = 10.sp, letterSpacing = 2.sp)
    val nameStyle = TextStyle(color = Color.White, fontSize = 12.sp)
    // Text is measured once per star/constellation, not every frame.
    val layouts = remember(sky) { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }
    val glowWhite = remember { Brush.radialGradient(listOf(Color(0x8CDDE6FF), Color.Transparent), Offset.Zero, 1f) }
    val glowGold = remember { Brush.radialGradient(listOf(Color(0x8CFFE08A), Color.Transparent), Offset.Zero, 1f) }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("sky").title)
        Box(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF05040F), Color(0xFF0E0B2A), Color(0xFF1A1240))))
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, dPan, dZoom, _ ->
                        val w = size.width.toFloat(); val h = size.height.toFloat()
                        val o = origin ?: skyOffset(w, h)
                        val nz = (zoom * dZoom).coerceIn(1f, 5f)
                        // Zoom around the fingers, then pan, keeping at least part of the sky on screen.
                        val next = (o - centroid) * (nz / zoom) + centroid + dPan
                        val unit = fitUnit(w, h) * nz
                        origin = Offset(next.x.coerceIn(w * 0.5f - unit, w * 0.5f), next.y.coerceIn(h * 0.5f - unit * Sky.HEIGHT, h * 0.5f))
                        zoom = nz
                        if (zoom <= 1.001f) origin = null
                    }
                }
                .pointerInput(sky) {
                    detectTapGestures { tap ->
                        val scale = fitUnit(size.width.toFloat(), size.height.toFloat()) * zoom
                        val off = origin ?: skyOffset(size.width.toFloat(), size.height.toFloat())
                        picked = stars.minByOrNull { s -> (Offset(s.x * scale, s.y * scale) + off - tap).getDistanceSquared() }
                            ?.takeIf { s -> (Offset(s.x * scale, s.y * scale) + off - tap).getDistance() < 36.dp.toPx() }
                    }
                }) {
                val t = clock.floatValue
                val w = size.width
                val unit = fitUnit(w, size.height) * zoom
                val off = origin ?: skyOffset(w, size.height)
                fun at(x: Float, y: Float) = Offset(x * unit + off.x, y * unit + off.y)
                // A soft milky band across the sky.
                for (k in 0 until 5) {
                    val c = at(0.1f + k * 0.2f, Sky.HEIGHT * (0.25f + k * 0.13f))
                    drawCircle(Brush.radialGradient(listOf(Color(0x22A78BFA), Color.Transparent), c, unit * 0.35f), unit * 0.35f, c)
                }
                // Background dust, twinkling a little.
                for (i in 0 until dust.size / 3) {
                    val tw = 0.5f + 0.5f * sin(t * (0.6f + dust[i * 3 + 2] * 1.6f) + i)
                    drawCircle(Color.White.copy(alpha = (0.1f + 0.35f * dust[i * 3 + 2]) * tw), (0.6f + dust[i * 3 + 2]) * density * 0.8f, at(dust[i * 3], dust[i * 3 + 1]))
                }
                // A shooting star now and then.
                val sp = (t % 9f) / 0.9f
                if (sp < 1f) {
                    val k = (t / 9f).toInt()
                    val sx = 0.15f + ((k * 37) % 70) / 100f; val sy = 0.1f + ((k * 53) % 90) / 100f
                    val head = at(sx + sp * 0.25f, sy + sp * 0.12f); val tail = at(sx + sp * 0.25f - 0.08f, sy + sp * 0.12f - 0.04f)
                    drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.8f * (1f - sp))), tail, head), tail, head, 1.6f * density)
                }
                val rv = reveal.value
                sky.forEachIndexed { ci, c ->
                    // Constellations light up one after another as the screen opens.
                    val cr = ((rv * (sky.size + 2) - ci) / 2f).coerceIn(0f, 1f)
                    if (cr <= 0f) return@forEachIndexed
                    c.links.forEach { (a, b) ->
                        val sa = c.stars[a]; val sb = c.stars[b]
                        drawLine(p.accent2.copy(alpha = 0.28f * cr), at(sa.x, sa.y), at(sb.x, sb.y), 1.2f * density)
                    }
                    c.stars.forEach { s ->
                        val pos = at(s.x, s.y)
                        if (pos.x < -40 * density || pos.y < -40 * density || pos.x > w + 40 * density || pos.y > size.height + 40 * density) return@forEach
                        val tw = 0.85f + 0.15f * sin(t * 2.2f + s.appid % 97)
                        val r = (2.2f + 6.5f * s.mag) * density * (0.6f + 0.4f * zoom.coerceAtMost(2f)) * cr
                        val col = if (s.recent) Color(0xFFFFE08A) else Color(0xFFDDE6FF)
                        // Soft glow: one shared unit-size gradient per colour, moved and scaled into place.
                        translate(pos.x, pos.y) { scale(r * 3.2f, Offset.Zero) {
                            drawCircle(if (s.recent) glowGold else glowWhite, 1f, Offset.Zero, alpha = tw)
                        } }
                        drawCircle(col.copy(alpha = tw), r * 0.55f, pos)
                        drawCircle(Color.White, r * 0.28f, pos)
                        if (s == picked) drawCircle(p.accent2, r * 1.6f, pos, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f * density))
                        // Star names appear once you zoom in.
                        if (zoom >= 2.2f && s.mag > 0.3f) {
                            val tl = layouts.getOrPut("s${s.appid}") { measurer.measure(s.name, nameStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                constraints = androidx.compose.ui.unit.Constraints(maxWidth = (120 * density).toInt())) }
                            drawText(tl, topLeft = Offset(pos.x + r + 4 * density, pos.y - tl.size.height / 2f), alpha = 0.8f * cr)
                        }
                    }
                    val tl = layouts.getOrPut("g${c.group}") { measurer.measure(c.label.uppercase(), labelStyle, maxLines = 1) }
                    val lc = at(c.cx, c.top - 0.035f)
                    // Keep the name on screen at the edges.
                    val lx = (lc.x - tl.size.width / 2f).let { if (zoom <= 1.001f) it.coerceIn(4 * density, w - tl.size.width - 4 * density) else it }
                    drawText(tl, topLeft = Offset(lx, lc.y - tl.size.height), alpha = cr)
                }
            }
            if (stars.isEmpty()) Text("Your sky fills with stars as you play. Each game you play becomes one.", color = Muted,
                modifier = Modifier.align(Alignment.Center).padding(32.dp))
            else Text("${stars.size} stars · ${sky.size} constellations · pinch to zoom", color = Muted, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
            androidx.compose.animation.AnimatedVisibility(visible = picked != null, modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
                val s = picked
                if (s != null) Glass(padding = 12.dp, onClick = { state.push(Screen.Game(s.appid)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Cover(s.appid, s.name, Modifier.size(96.dp, 45.dp), wide = true, small = true, radius = 8.dp)
                        Column(Modifier.weight(1f)) {
                            Text(s.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${if (s.hours >= 10) s.hours.toInt().toString() else "%.1f".format(s.hours)} h · in ${s.group}" + if (s.recent) " · ✨ played lately" else "",
                                color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("›", color = Muted, style = MaterialTheme.typography.titleLarge)
                    }
                    val inGroup = stars.count { it.group == s.group }
                    if (inGroup >= 1) Text("Open ${s.group} in your library ›", color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.pressable { state.push(Screen.Group(s.root, s.group)) }.padding(top = 6.dp))
                }
            }
        }
    }
}

/** Centres the sky vertically on screen at zoom 1. */
private fun skyOffset(w: Float, h: Float) = fitUnit(w, h).let { u -> Offset((w - u) / 2f, (h - Sky.HEIGHT * u) / 2f) }

/** Pixels per sky unit at zoom 1: the whole sky fits, in portrait or landscape. */
private fun fitUnit(w: Float, h: Float) = minOf(w, h / Sky.HEIGHT)
