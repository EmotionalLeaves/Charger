package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.World
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Celebration
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.XpBar
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

private val SEA_TOP = Color(0xFF081329)
private val SEA_BOTTOM = Color(0xFF0B0A24)

/**
 * The sea follows your real clock: bright teal by day, warm at sunrise and sunset, deep blue at night (when the
 * stars come out and the towns glow brighter). Returns (top, bottom, night 0..1, warm 0..1).
 */
internal fun skyFor(hour: Float): Triple<Pair<Color, Color>, Float, Float> {
    val night = when { hour < 5f -> 1f; hour < 7f -> 1f - (hour - 5f) / 2f; hour < 18f -> 0f; hour < 20.5f -> (hour - 18f) / 2.5f; else -> 1f }
    val warm = (1f - kotlin.math.abs(hour - 6.5f) / 1.5f).coerceAtLeast(0f) + (1f - kotlin.math.abs(hour - 19f) / 1.7f).coerceAtLeast(0f)
    val dayTop = Color(0xFF0E4A6B); val dayBottom = Color(0xFF0B2C55)
    val warmTop = Color(0xFF5B2A5E); val warmBottom = Color(0xFF2A1840)
    fun mix(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))
    val top = mix(mix(dayTop, warmTop, warm), SEA_TOP, night)
    val bottom = mix(mix(dayBottom, warmBottom, warm), SEA_BOTTOM, night)
    return Triple(top to bottom, night, warm.coerceIn(0f, 1f))
}

@Composable
fun WorldScreen(state: AppState) = com.emotionalleaves.gamelibrary.ui.ForceDark { WorldScreenBody(state) }

/** Dark by design: stays dark in the light mode too (see ForceDark). */
@Composable
private fun WorldScreenBody(state: AppState) {
    val repo = state.repo
    val games by repo.games.collectAsState()
    val map = remember(games) { World.build(games) }
    var selected by remember { mutableStateOf<World.Island?>(null) }
    val scale = remember { androidx.compose.runtime.mutableFloatStateOf(1f) }   // updated immediately so fast pinches don't drift
    var pan by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val t = rememberInfiniteTransition(label = "sea")
    val wave by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "wave")
    val clock by t.animateFloat(0f, 10_000f, infiniteRepeatable(tween(10_000_000, easing = LinearEasing)), label = "clock")
    val tilt = com.emotionalleaves.gamelibrary.ui.LocalTilt.current
    // Coastlines and trees are built once per map, not every frame.
    val paths = remember(map, density) {
        val d = density.density
        map.islands.map { isl ->
            val coast = World.coast(isl)
            Path().apply {
                coast.forEachIndexed { i, (x, y) ->
                    val nx = coast[(i + 1) % coast.size]
                    val mx = (x + nx.first) / 2 * d; val my = (y + nx.second) / 2 * d
                    if (i == 0) moveTo(mx, my) else quadraticTo(x * d, y * d, mx, my)
                }
                val f = coast[0]; val nx = coast[1]
                quadraticTo(f.first * d, f.second * d, (f.first + nx.first) / 2 * d, (f.second + nx.second) / 2 * d)
                close()
            }
        }
    }
    val trees = remember(map) {
        map.islands.map { isl ->
            val rng = kotlin.random.Random(isl.seed * 7 + 3)
            List((isl.r / 9f).toInt().coerceIn(3, 14)) {
                val a = rng.nextDouble() * 2 * Math.PI; val dd = (0.25 + 0.5 * rng.nextDouble()) * isl.r
                Triple(isl.x + (kotlin.math.cos(a) * dd).toFloat(), isl.y + (kotlin.math.sin(a) * dd).toFloat(), rng.nextBoolean())
            }
        }
    }
    val wavePath = remember(map, density) {
        val d = density.density
        Path().apply {
            moveTo(0f, 0f); var x = 0f
            while (x <= map.width * d + 60f * d * 6.3f) { lineTo(x, 5f * d * kotlin.math.sin(x / (60f * d))); x += 18f * d }
        }
    }
    val boatRoute = remember(map) { map.islands.filter { it.discovered }.sortedByDescending { it.total }.take(2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }

    // First footsteps on a genre island: celebrate it once and hand out a pack.
    LaunchedEffect(map) {
        val known = withContext(Dispatchers.IO) { repo.db.query("SELECT region FROM world") { it.getString(0) }.toSet() }
        val fresh = World.newlyDiscovered(map, known)
        if (fresh.isEmpty()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            fresh.forEach { repo.db.exec("INSERT OR IGNORE INTO world(region, revealed_at) VALUES(?,?)", it.group, ProgressStore.now()) }
            // The first visit maps everything you'd already played; only regions found after that earn packs.
            if (known.isNotEmpty()) repo.progress.grantPacks(fresh.size, "world:${fresh.joinToString(",") { it.group }}")
        }
        if (known.isNotEmpty()) {
            state.celebrations += Celebration.Message("New land discovered! 🗺️",
                "You set foot on ${fresh.joinToString(", ") { it.group }}. The fog lifts a little more. +${fresh.size} 🃏")
            state.confetti.burst(80); state.sfx.play("levelup", 0.5f)
        } else state.toast("Your world is mapped: ${fresh.size} lands discovered so far.")
        repo.bump()
    }

    // Fog that lifted since your last visit melts away on screen.
    val seen = remember { repo.db.getJson("world_seen") as? kotlinx.serialization.json.JsonObject }
    val lift = remember { Animatable(0f) }
    val lifted = remember(map) { map.islands.filter { isl -> (seen?.get(isl.group) as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull()?.let { it < isl.tried } == true } }
    fun shownExplored(isl: World.Island): Float {
        val before = (seen?.get(isl.group) as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() ?: return isl.explored
        if (before >= isl.tried || isl.total == 0) return isl.explored
        return (before + (isl.tried - before) * lift.value) / isl.total
    }
    LaunchedEffect(map) {
        if (lifted.isNotEmpty()) {
            kotlinx.coroutines.delay(700)
            state.toast("The fog lifted over ${lifted.joinToString(", ") { it.group }} ✨")
            state.sfx.play("chime", 0.4f)
            lift.animateTo(1f, tween(2600))
        }
        repo.db.setJson("world_seen", kotlinx.serialization.json.JsonObject(map.islands.associate { it.group to kotlinx.serialization.json.JsonPrimitive(it.tried) }))
    }
    var treasureTick by remember { mutableStateOf(0) }
    val explored = map.islands.count { it.discovered }
    // Re-read the clock each minute (cheap), so the sky shifts while you look.
    val hour by androidx.compose.runtime.produceState(java.time.LocalTime.now().let { it.hour + it.minute / 60f }) {
        // Frame-clock based (tests and the system see a normal animation), but it only changes once a minute.
        var last = 0L
        while (true) androidx.compose.animation.core.withInfiniteAnimationFrameNanos { now ->
            if (now - last > 60_000_000_000L) { last = now; value = java.time.LocalTime.now().let { it.hour + it.minute / 60f } }
        }
    }
    val (seaCols, night, warm) = remember(hour) { skyFor(hour) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(seaCols.first, seaCols.second)))) {
        // Night sky: faint stars over the water, and a moon (or a low sun at dawn and dusk).
        if (night > 0.05f || warm > 0.05f) Canvas(Modifier.fillMaxSize()) {
            val px = 1.dp.toPx()
            if (night > 0.05f) for (k in 0 until 70) {
                val x = ((k * 7919) % 1000) / 1000f * size.width; val y = ((k * 3571) % 1000) / 1000f * size.height * 0.7f
                drawCircle(Color.White.copy(alpha = night * (0.15f + 0.35f * ((k * 13) % 10) / 10f)), (0.8f + (k % 3) * 0.5f) * px, Offset(x, y))
            }
            val orb = Offset(size.width * 0.82f, size.height * 0.12f)
            val glow = if (night > 0.5f) Color(0xFFE0E7FF) else Color(0xFFFDBA74)
            drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.35f * maxOf(night, warm)), Color.Transparent), orb, 120f * px), 120f * px, orb)
            drawCircle(glow.copy(alpha = 0.9f * maxOf(night, warm)), 16f * px, orb)
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Start zoomed so the archipelago fills the screen height-wise; pan sideways to see the rest.
            val fit = minOf(maxWidth.value / map.width * 1.7f, (maxHeight.value - 130f) / map.height).coerceIn(0.2f, 1.2f)
            val vw = maxWidth.value; val vh = maxHeight.value
            LaunchedEffect(map.width) {
                scale.floatValue = fit
                with(density) { pan = Offset(((vw - map.width * fit) / 2).dp.toPx(), ((vh - map.height * fit) / 2).coerceAtLeast(70f).dp.toPx()) }
            }
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(map) {
                        detectTransformGestures { c, d, z, _ ->
                            val old = scale.floatValue; val new = (old * z).coerceIn(0.2f, 2.5f)
                            scale.floatValue = new
                            pan = (pan - c) * (new / old) + c + d
                        }
                    }
                    .pointerInput(map) {
                        detectTapGestures { tap ->
                            val x = (tap.x - pan.x) / scale.floatValue / density.density
                            val y = (tap.y - pan.y) / scale.floatValue / density.density
                            selected = World.hit(map, x, y)
                            selected?.let { isl ->
                                state.sfx.play("tick", 0.5f)
                                // Glide the camera to the island (leaving room for the sheet below).
                                val startPan = pan; val startScale = scale.floatValue
                                val endScale = maxOf(startScale, 0.9f)
                                val target = Offset(size.width / 2f - isl.x * density.density * endScale, size.height * 0.32f - isl.y * density.density * endScale)
                                scope.launch {
                                    androidx.compose.animation.core.animate(0f, 1f, animationSpec = tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { v, _ ->
                                        pan = startPan + (target - startPan) * v
                                        scale.floatValue = startScale + (endScale - startScale) * v
                                    }
                                }
                            }
                        }
                    },
            ) {
                Box(
                    Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(map.width.dp, map.height.dp)
                        .graphicsLayer { transformOrigin = TransformOrigin(0f, 0f); scaleX = scale.floatValue; scaleY = scale.floatValue; translationX = pan.x; translationY = pan.y },
                ) {
                    // Built once: tree shapes per island, and unit-size glow brushes that are moved and scaled per frame
                    // (so the frame loop allocates almost nothing).
                    // Towns and settled fog only change with the map, so they're worked out once, not every frame.
                    val townsCache = remember(map) { map.islands.map { World.towns(it) } }
                    val fogCache = remember(map, lift.isRunning) { map.islands.map { World.fog(it, shownExplored(it)) } }
                    val treePaths = remember(trees, density) {
                        val d = density.density
                        trees.map { list -> Path().apply { list.forEach { (x, y, big) ->
                            val h = (if (big) 9f else 6f) * d
                            moveTo(x * d, y * d - h); lineTo(x * d - h * 0.6f, y * d); lineTo(x * d + h * 0.6f, y * d); close()
                        } } }
                    }
                    val puffA = remember { Brush.radialGradient(listOf(Color(0xCCD6D3EE), Color(0x00C7C3E6)), Offset.Zero, 1f) }
                    val puffB = remember { Brush.radialGradient(listOf(Color(0x99FFFFFF), Color(0x00C7C3E6)), Offset.Zero, 1f) }
                    val townGlow = remember { Brush.radialGradient(listOf(GoldFill, Color.Transparent), Offset.Zero, 1f) }
                    val cloudShadow = remember { Brush.radialGradient(listOf(Color(0x40000000), Color.Transparent), Offset.Zero, 1f) }
                    val hull = remember { Path() }; val sail = remember { Path() }; val flag = remember { Path() }
                    Canvas(Modifier.fillMaxSize()) {
                        val d = density.density
                        val tv = tilt.value
                        // What's on screen, in map units: lands outside it are skipped entirely.
                        val sc = scale.floatValue
                        val visL = -pan.x / d / sc; val visT = -pan.y / d / sc
                        val visR = visL + vw / sc; val visB = visT + vh / sc
                        // Rolling swell lines across the whole sea.
                        // One wave shape, built once, slid sideways and bobbed per row (no new paths each frame).
                        val period = 60f * d * 6.2832f
                        val rows = (size.height / (46f * d)).toInt() + 1
                        for (row in 0 until rows) {
                            val y0 = row * 46f * d + 10f * d * sin(clock * 0.6f + row)
                            val shift = -((clock * 78f * d + row * 0.7f * 60f * d) % period)
                            translate(shift, y0) { drawPath(wavePath, Color.White.copy(alpha = 0.035f + 0.02f * sin(clock + row)), style = Stroke(1.2f * d)) }
                        }
                        // Soft cloud shadows drifting across the sea by day.
                        if (night < 0.9f) for (k in 0 until 5) {
                            val cx = ((k * 0.23f + clock * 0.004f * (1 + k % 2)) % 1.3f - 0.15f) * size.width
                            val cy = (0.15f + 0.17f * k) * size.height
                            val r = (140f + 60f * (k % 3)) * d
                            translate(cx, cy) { scale(r * 1.6f, r, Offset.Zero) { drawCircle(cloudShadow, 1f, Offset.Zero, alpha = 0.55f * (1f - night)) } }
                        }
                        // Sea sparkle
                        for (k in 0 until 110) {
                            val sx = ((k * 73) % 997) / 997f * size.width; val sy = ((k * 151) % 991) / 991f * size.height
                            val a = 0.04f + 0.12f * (0.5f + 0.5f * sin(clock * 2.2f + k * 1.7f)).let { it * it * it }
                            drawCircle(Color.White.copy(alpha = a), 1.4f * d, Offset(sx, sy))
                        }
                        // A little boat sails between your two biggest discovered lands.
                        boatRoute?.let { (a0, b0) ->
                            val k = (0.5f - 0.5f * cos(clock * 0.12f))
                            val bx = (a0.x + (b0.x - a0.x) * k) * d; val by = (a0.y + (b0.y - a0.y) * k) * d + 3f * d * sin(clock * 2f)
                            val dir = if (sin(clock * 0.12f) >= 0) 1f else -1f
                            drawOval(Color.White.copy(alpha = 0.12f), Offset(bx - (18f + 10f * dir) * d, by + 2f * d), androidx.compose.ui.geometry.Size(26f * d, 4f * d))
                            hull.apply { reset(); moveTo(bx - 9f * d, by); lineTo(bx + 9f * d, by); lineTo(bx + 6f * d, by + 5f * d); lineTo(bx - 6f * d, by + 5f * d); close() }
                            drawPath(hull, Color(0xFF7C4A2D))
                            sail.apply { reset(); moveTo(bx, by - 1f * d); lineTo(bx, by - 15f * d); lineTo(bx + 9f * dir * d, by - 3f * d); close() }
                            drawPath(sail, Color(0xFFF8FAFC))
                        }
                        for ((idx, isl) in map.islands.withIndex()) {
                            val m = isl.r * 1.8f + 40f
                            if (isl.x + m < visL || isl.x - m > visR || isl.y + m < visT || isl.y - m > visB) continue
                            val c = Color(isl.color)
                            val path = paths[idx]
                            val ctr = Offset(isl.x * d, isl.y * d)
                            // shallow water glow and a breathing ring of surf
                            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.3f), Color(0x3322D3EE), Color.Transparent), ctr, isl.r * 1.7f * d), isl.r * 1.7f * d, ctr)
                            drawCircle(Color.White.copy(alpha = 0.08f * (1 - wave)), isl.r * (1.05f + 0.3f * wave) * d, ctr, style = Stroke(1.5f * d))
                            // drop shadow, then land with light from the top-left
                            translate(5f * d, 8f * d) { drawPath(path, Color(0x66000000)) }
                            drawPath(path, Brush.radialGradient(listOf(c.copy(alpha = if (isl.discovered) 1f else 0.5f), c.copy(alpha = 0.6f), Color(0xFF1B1640)), ctr, isl.r * d))
                            drawPath(path, Brush.radialGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                                Offset(ctr.x - isl.r * 0.35f * d - tv.x * 10f * d, ctr.y - isl.r * 0.4f * d - tv.y * 10f * d), isl.r * 0.9f * d))
                            // foam: a bright beach line and a soft spray around it
                            drawPath(path, Color.White.copy(alpha = 0.10f + 0.06f * sin(clock * 1.6f + idx)), style = Stroke(9f * d))
                            drawPath(path, Color(0xFFFDE68A).copy(alpha = if (isl.discovered) 0.7f else 0.25f), style = Stroke(2.5f * d))
                            // trees and hills on lands you've visited
                            if (isl.discovered) treePaths.getOrNull(idx)?.let { tp ->
                                drawPath(tp, Color(0xFF14532D).copy(alpha = 0.85f))
                                drawPath(tp, Color.White.copy(alpha = 0.15f), style = Stroke(0.8f * d))
                            }
                            // glowing settlements for every game you've played there
                            townsCache[idx].forEachIndexed { k, (_, x, y) ->
                                val glowA = ((0.35f + 0.25f * sin(clock * 2f + k)) * (1f + night * 0.8f)).coerceAtMost(1f)
                                translate(x * d, y * d) { scale(9f * d, Offset.Zero) { drawCircle(townGlow, 1f, Offset.Zero, alpha = glowA) } }
                                drawCircle(Color(0x66000000), 3.8f * d, Offset(x * d, y * d + 1.5f * d))
                                drawCircle(Color(0xFFFFF3C4), 2.8f * d, Offset(x * d, y * d))
                            }
                            // a flag waves on lands you've fully explored
                            if (isl.explored >= 1f) {
                                val fx = ctr.x; val fy = ctr.y - isl.r * 0.15f * d
                                drawLine(Color(0xFFE2E8F0), Offset(fx, fy), Offset(fx, fy - 22f * d), 2f * d)
                                val flutter = 3f * d * sin(clock * 5f)
                                flag.apply { reset(); moveTo(fx, fy - 22f * d); quadraticTo(fx + 8f * d, fy - 22f * d + flutter, fx + 16f * d, fy - 18f * d); lineTo(fx, fy - 13f * d); close() }
                                drawPath(flag, GoldFill)
                            }
                            // fog of war over the unplayed share: two drifting layers that shift a little with your tilt
                            val fog = if (lift.isRunning) World.fog(isl, shownExplored(isl)) else fogCache[idx]
                            for (layer in 0..1) fog.forEachIndexed { k, (x, y, r) ->
                                val sp = if (layer == 0) 1f else -0.7f
                                val dx = (cos(k + clock * 0.25f * sp) * 7f + tv.x * (6f + layer * 8f)) * d
                                val dy = (sin(k * 1.7f + clock * 0.2f * sp) * 5f + tv.y * (4f + layer * 6f)) * d
                                val rr = r * (if (layer == 0) 1f else 0.7f) * d
                                translate(x * d + dx, y * d + dy) { scale(rr, Offset.Zero) { drawCircle(if (layer == 0) puffA else puffB, 1f, Offset.Zero) } }
                            }
                            if (selected?.group == isl.group) {
                                val pk = (clock * 1.2f) % 1f
                                drawCircle(Color.White.copy(alpha = 0.6f * (1 - pk)), isl.r * (1.0f + 0.5f * pk) * d, ctr, style = Stroke(3f * d))
                                drawPath(path, Color.White, style = Stroke(3f * d))
                            }
                        }
                    }
                    // Today's treasure sits on one of your lands (a different one each day).
                    val today = java.time.LocalDate.now()
                    val found by rememberIO(treasureTick to today, true) { state.repo.treasureFound(today) }
                    val lands = map.islands.filter { it.discovered }
                    // The land is chosen once per day and remembered, so finding a new land doesn't move the chest.
                    val chosen by rememberIO(today to lands.size, null as String?) {
                        state.repo.db.str("treasure_land:$today").ifEmpty {
                            lands.getOrNull(Math.floorMod(today.toEpochDay() * 31, lands.size.toLong().coerceAtLeast(1)).toInt())?.group?.also { state.repo.db.set("treasure_land:$today", it) } ?: ""
                        }
                    }
                    val isl = lands.firstOrNull { it.group == chosen }
                    if (!found && isl != null) {
                        val bob = rememberInfiniteTransition(label = "chest").animateFloat(-4f, 4f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "b")
                        Text("🎁", fontSize = 26.sp, modifier = Modifier.offset((isl.x + isl.r * 0.35f - 13).dp, (isl.y - isl.r * 0.55f - 13).dp)
                            .graphicsLayer { translationY = bob.value * 3f }
                            .pressable {
                                state.scope.launch {
                                    val res = withContext(Dispatchers.IO) { state.repo.claimTreasure() } ?: return@launch
                                    treasureTick++
                                    state.sfx.play("claim", 0.7f); state.confetti.burst(60)
                                    state.toast("🎁 Treasure on ${isl.group}: ${res.first}! Come back tomorrow for another.")
                                    state.reward(res.second)
                                }
                            })
                    }
                    map.islands.forEach { isl ->
                        Column(Modifier.offset((isl.x - 80).dp, (isl.y + isl.r + 4).dp).width(160.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text((if (isl.discovered) "" else "❓ ") + isl.group, color = if (isl.discovered) TextMain else Muted, style = MaterialTheme.typography.labelLarge,
                                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${(isl.explored * 100).toInt()}% explored", color = if (isl.explored >= 1f) Gold else Muted, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(seaCols.first, Color.Transparent))).padding(bottom = 20.dp)) {
            ScreenBar(state, feature("world").title)
            Text("$explored of ${map.islands.size} lands discovered · play a game to lift its fog", color = Muted, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp))
            // A one-tap expedition: a game from a land you haven't set foot on yet (or the foggiest one).
            val gm = remember(games) { games.associateBy { it.appid } }
            val target = remember(map) {
                (map.islands.filter { !it.discovered }.ifEmpty { map.islands.filter { it.explored < 1f }.sortedBy { it.explored } })
                    .firstNotNullOfOrNull { isl -> isl.appids.mapNotNull { gm[it] }.filter { it.playtime == 0 && Logic.eligible(it) }.randomOrNull()?.let { isl to it } }
            }
            target?.let { (isl, g) ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp))
                    // A nearly solid backing, so the islands underneath don't show through the words.
                    .background(Color(0xE60D0A22)).background(Brush.horizontalGradient(listOf(Color(isl.color).copy(alpha = 0.5f), Color.Transparent)))
                    .pressable { state.push(Screen.Play(null, g.appid)) }.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("🧭", fontSize = 18.sp)
                    Column {
                        Text("Set sail for ${isl.group}", color = TextMain, style = MaterialTheme.typography.labelLarge)
                        Text("Try ${g.name} · +40 XP and a pack", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        AnimatedVisibility(selected != null, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            selected?.let { isl -> IslandSheet(state, isl, games) { selected = null } }
        }
    }
}

@Composable
private fun IslandSheet(state: AppState, isl: World.Island, games: List<com.emotionalleaves.gamelibrary.domain.GameView>, onClose: () -> Unit) {
    val p = LocalPalette.current
    val c = Color(isl.color)
    val gm = remember(games) { games.associateBy { it.appid } }
    val unexplored = isl.appids.mapNotNull { gm[it] }.filter { it.playtime == 0 && Logic.eligible(it) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(p.surface).navigationBarsPadding().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(isl.group, style = MaterialTheme.typography.titleLarge, color = TextMain)
                Text("${isl.tried} of ${isl.total} explored", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            Text("✕", color = Muted, fontSize = 20.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(p.card).padding(horizontal = 12.dp, vertical = 6.dp)
                .then(Modifier.pointerInput(Unit) { detectTapGestures { onClose() } }))
        }
        XpBar(isl.explored)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(isl.appids.take(20)) { a -> gm[a]?.let { CoverTile(state, it, 78.dp) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (unexplored.isNotEmpty()) PrimaryButton("Explore (+40 XP)", Modifier.weight(1f)) {
                Logic.pick(unexplored, null)?.let { onClose(); state.push(Screen.Play(null, it.appid)) }
            }
            SoftButton("All games", Modifier.weight(1f)) { onClose(); state.push(Screen.Group(gm[isl.appids.first()]?.root, isl.group)) }
        }
    }
}
