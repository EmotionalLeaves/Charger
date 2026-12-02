package com.emotionalleaves.gamelibrary.ui.screens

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

private val SEA_TOP = Color(0xFF081329)
private val SEA_BOTTOM = Color(0xFF0B0A24)

@Composable
fun WorldScreen(state: AppState) {
    val repo = state.repo
    val games by repo.games.collectAsState()
    val map = remember(games) { World.build(games) }
    var selected by remember { mutableStateOf<World.Island?>(null) }
    val scale = remember { Animatable(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val t = rememberInfiniteTransition(label = "sea")
    val drift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
    val wave by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "wave")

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
    val explored = map.islands.count { it.discovered }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(SEA_TOP, SEA_BOTTOM)))) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Start zoomed so the archipelago fills the screen height-wise; pan sideways to see the rest.
            val fit = minOf(maxWidth.value / map.width * 1.7f, (maxHeight.value - 130f) / map.height).coerceIn(0.2f, 1.2f)
            val vw = maxWidth.value; val vh = maxHeight.value
            LaunchedEffect(map.width) {
                scale.snapTo(fit)
                with(density) { pan = Offset(((vw - map.width * fit) / 2).dp.toPx(), ((vh - map.height * fit) / 2).coerceAtLeast(70f).dp.toPx()) }
            }
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(map) {
                        detectTransformGestures { c, d, z, _ ->
                            val old = scale.value; val new = (old * z).coerceIn(0.2f, 2.5f)
                            scope.launch { scale.snapTo(new) }
                            pan = (pan - c) * (new / old) + c + d
                        }
                    }
                    .pointerInput(map) {
                        detectTapGestures { tap ->
                            val x = (tap.x - pan.x) / scale.value / density.density
                            val y = (tap.y - pan.y) / scale.value / density.density
                            selected = World.hit(map, x, y)
                            if (selected != null) state.sfx.play("tick", 0.5f)
                        }
                    },
            ) {
                Box(
                    Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(map.width.dp, map.height.dp)
                        .graphicsLayer { transformOrigin = TransformOrigin(0f, 0f); scaleX = scale.value; scaleY = scale.value; translationX = pan.x; translationY = pan.y },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val d = density.density
                        // Sea sparkle
                        for (k in 0 until 90) {
                            val sx = ((k * 73) % 997) / 997f * size.width; val sy = ((k * 151) % 991) / 991f * size.height
                            val a = 0.05f + 0.08f * (0.5f + 0.5f * sin((wave * 6.283f) + k))
                            drawCircle(Color.White.copy(alpha = a), 1.4f * d, Offset(sx, sy))
                        }
                        for (isl in map.islands) {
                            val c = Color(isl.color)
                            val coast = World.coast(isl)
                            val path = Path().apply {
                                coast.forEachIndexed { i, (x, y) ->
                                    val nx = coast[(i + 1) % coast.size]
                                    val mx = (x + nx.first) / 2 * d; val my = (y + nx.second) / 2 * d
                                    if (i == 0) moveTo(mx, my) else quadraticTo(x * d, y * d, mx, my)
                                }
                                val f = coast[0]; val nx = coast[1]
                                quadraticTo(f.first * d, f.second * d, (f.first + nx.first) / 2 * d, (f.second + nx.second) / 2 * d)
                                close()
                            }
                            val ctr = Offset(isl.x * d, isl.y * d)
                            // shallow water glow, ring-waves
                            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.28f), Color.Transparent), ctr, isl.r * 1.6f * d), isl.r * 1.6f * d, ctr)
                            drawCircle(Color.White.copy(alpha = 0.07f * (1 - wave)), isl.r * (1.05f + 0.25f * wave) * d, ctr, style = Stroke(1.5f * d))
                            // land
                            drawPath(path, Brush.radialGradient(listOf(c.copy(alpha = if (isl.discovered) 0.95f else 0.45f), c.copy(alpha = 0.55f), Color(0xFF1B1640)), ctr, isl.r * d))
                            drawPath(path, Color(0xFFFDE68A).copy(alpha = if (isl.discovered) 0.55f else 0.2f), style = Stroke(3f * d))
                            // settlements for every game you've played there
                            World.towns(isl).forEach { (_, x, y) ->
                                drawCircle(Color(0x66000000), 4.2f * d, Offset(x * d, y * d + 1.5f * d))
                                drawCircle(Gold, 3.2f * d, Offset(x * d, y * d))
                            }
                            // fog of war over the unplayed share
                            World.fog(isl, shownExplored(isl)).forEachIndexed { k, (x, y, r) ->
                                val dx = cos(k + drift * 3f) * 6f * d; val dy = sin(k * 1.7f + drift * 2f) * 4f * d
                                drawCircle(Brush.radialGradient(listOf(Color(0xE6C7C3E6), Color(0x00C7C3E6)), Offset(x * d + dx, y * d + dy), r * d),
                                    r * d, Offset(x * d + dx, y * d + dy))
                            }
                            if (selected?.group == isl.group) drawPath(path, Color.White, style = Stroke(4f * d))
                        }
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
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(SEA_TOP, Color.Transparent))).padding(bottom = 20.dp)) {
            ScreenBar(state, "Your world")
            Text("$explored of ${map.islands.size} lands discovered · play a game to lift its fog", color = Muted, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp))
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
