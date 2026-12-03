package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.notify.Notifier
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.Soft
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.XpPill
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

private enum class Phase { WHEEL, PICK, TIMER, AFTER }

val WHEEL_COLORS = listOf(0xFF8B5CF6, 0xFF22D3EE, 0xFFF472B6, 0xFFFBBF24, 0xFF34D399, 0xFF60A5FA, 0xFFFB923C, 0xFFE879F9).map { Color(it) }
const val DURATION_DEFAULT = 15
val DURATIONS = listOf(5, 15, 30, 60)

@Composable
fun ScreenBar(state: AppState, title: String, onBack: () -> Unit = { state.pop() }, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = TextMain) }
        // A long title (or large text) shrinks a little before it's cut short.
        com.emotionalleaves.gamelibrary.ui.FitText(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = TextMain, minScale = 0.8f)
        trailing()
    }
}

@Composable
fun PlayScreen(state: AppState, mood: String?, appid: Int?, planned: Int? = null) {
    val repo = state.repo
    val running = remember { runningSession(state) }
    var phase by remember { mutableStateOf(when { running != null -> Phase.TIMER; appid != null -> Phase.PICK; else -> Phase.WHEEL }) }
    var game by remember { mutableStateOf(running?.let { repo.game(it.appid) } ?: appid?.let { repo.game(it) }) }
    // Opened from a widget or shortcut before the library loaded: pick the game up as soon as it arrives.
    val allGames by repo.games.collectAsState()
    LaunchedEffect(allGames) {
        if (game == null) (running?.appid ?: appid)?.let { a -> allGames.firstOrNull { it.appid == a } }?.let { game = it }
        // The widget's game isn't in the library any more: let the wheel choose instead of showing an empty page.
        if (game == null && allGames.isNotEmpty() && phase == Phase.PICK) phase = Phase.WHEEL
    }
    var sid by remember { mutableLongStateOf(running?.id ?: -1L) }
    var starting by remember { mutableStateOf(false) }
    var startedAt by remember { mutableLongStateOf(running?.startedAt ?: 0L) }
    var minutes by remember { mutableIntStateOf(running?.minutes ?: planned ?: repo.db.int("session_minutes", DURATION_DEFAULT)) }
    var moodBefore by remember { mutableStateOf<Int?>(null) }
    var landed by remember { mutableStateOf(false) }
    val notifPerm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        // Ask once, the first time you play: the timer needs it to tell you when time's up.
        if (android.os.Build.VERSION.SDK_INT >= 33 && !repo.db.bool("asked_notif") &&
            state.context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            state.scope.launch(Dispatchers.IO) { repo.db.set("asked_notif", true) }; notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, when (phase) { Phase.WHEEL -> feature("wheel").title; Phase.PICK -> "🎮 Let's play"; Phase.TIMER -> "⏱️ Playing"; Phase.AFTER -> "✨ Nice!" })
        AnimatedContent(phase, transitionSpec = { (fadeIn(tween(300)) + scaleIn(tween(300), 0.96f)) togetherWith fadeOut(tween(150)) }, label = "phase") { ph ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                when (ph) {
                    Phase.WHEEL -> Wheel(state, mood) { g -> game = g; landed = true; phase = Phase.PICK }
                    Phase.PICK -> game?.let { g ->
                        PickView(state, g, landed, minutes, moodBefore, onMinutes = { minutes = it; state.scope.launch(Dispatchers.IO) { repo.db.set("session_minutes", it) } },
                            onMood = { moodBefore = if (moodBefore == it) null else it }, onRespin = { landed = false; phase = Phase.WHEEL }) {
                            if (starting) return@PickView   // a double tap must not start two sessions
                            starting = true
                            state.scope.launch {
                                val now = ProgressStore.now()
                                val id = withContext(Dispatchers.IO) {
                                    val newId = repo.db.insert("INSERT INTO sessions(appid,started_at,planned_min,mood_before) VALUES(?,?,?,?)", g.appid, now, minutes, moodBefore)
                                    if ((repo.db.userGame(g.appid).status ?: "Backlog") == "Backlog") repo.db.updateUserGame(g.appid, status = "Playing")
                                    if (moodBefore != null) { repo.progress.log("mood", g.appid); repo.progress.award("mood", "mood:$newId:before", appid = g.appid, label = "Mood check-in") }
                                    newId
                                }
                                sid = id; startedAt = now
                                state.record("session_start", g.appid, "session:$id:start", mapOf("minutes" to minutes), "Started ${g.name}")
                                runCatching { Notifier.scheduleTimer(state.context, (now + minutes * 60) * 1000) }
                                Notifier.showCountdown(state.context, g.name, (now + minutes * 60) * 1000)
                                phase = Phase.TIMER
                                state.launchGame(g.appid)
                            }
                        }
                    }
                    Phase.TIMER -> game?.let { g -> TimerView(state, g, startedAt, minutes) { phase = Phase.AFTER; Notifier.cancelTimer(state.context) } }
                    Phase.AFTER -> game?.let { g -> AfterView(state, g, sid) }
                }
            }
        }
    }
}

@Composable
private fun Wheel(state: AppState, mood: String?, onLanded: (GameView) -> Unit) {
    val all by state.repo.games.collectAsState()
    val games = state.cloudFilter(all)
    var wMood by remember { mutableStateOf(mood) }
    // "coll:<name>" spins only that collection (from its Library shelf); "smart:<id>" a ✨ smart one (as last worked out, from memory).
    val collIds = remember(wMood) { wMood?.let { m -> when {
        m.startsWith("coll:") -> state.repo.collections()[m.removePrefix("coll:")]?.toSet()
        m.startsWith("smart:") -> state.repo.smart.peek(m.removePrefix("smart:"))?.toSet()
        else -> null
    } } }
    LaunchedEffect(wMood, games.isEmpty()) {
        if (collIds != null && games.isNotEmpty() && games.count { it.appid in collIds } < 2) state.toast("That collection needs at least 2 games to spin, so the wheel uses your whole library.")
    }
    val slices = remember(wMood, games.isEmpty()) { collIds?.let { ids -> games.filter { it.appid in ids }.takeIf { it.size >= 2 }?.shuffled()?.take(8) } ?: (Logic.moodFilter(games, wMood).ifEmpty { Logic.moodFilter(games, null) }).filter { it.appid !in state.lastPick }.ifEmpty { games.filter(Logic::eligible) }
            // Weighted shuffle: games you feel good after are a bit likelier to make the wheel.
            .sortedByDescending { Math.pow(kotlin.random.Random.nextDouble(), 1.0 / (1.0 + (Logic.feelHints[it.appid] ?: 0f).coerceIn(0f, 1f))) }.take(8) }
    val rot = remember { Animatable(0f) }
    var spinning by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val sweep = 360f / slices.size.coerceAtLeast(1)
    val landedIdx = remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    val pointerKick = remember { Animatable(0f) }
    // A tick (sound + haptic) every time a slice edge passes the pointer, slowing down with the wheel.
    LaunchedEffect(sweep) {   // restarts when the mood changes the slice count, so ticks stay on the real edges
        var lastSlice = floor((rot.value + sweep / 2) / sweep).toInt()
        snapshotFlow { rot.value }.collect { v ->
            val s = floor((v + sweep / 2) / sweep).toInt()
            if (spinning && s != lastSlice) {
                lastSlice = s; state.sfx.play("tick", 0.35f); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch { pointerKick.snapTo(-22f); pointerKick.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.3f, stiffness = 900f)) }
            }
        }
    }
    val fx = rememberInfiniteTransition(label = "bulbs")
    val clock by fx.animateFloat(0f, 1000f, infiniteRepeatable(tween(1_000_000, easing = LinearEasing)), label = "clock")
    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Anything", wMood == null) { if (!spinning) wMood = null }
        Logic.MOODS.forEach { (k, v) -> Chip(v, wMood == k) { if (!spinning) wMood = if (wMood == k) null else k } }
    }
    if (slices.isEmpty()) { Text("Nothing to spin yet.", color = Muted); return }
    val ctx = state.context
    val typeface = remember { ResourcesCompat.getFont(ctx, R.font.jakarta_bold) }
    val paint = remember {
        android.graphics.Paint().apply { color = android.graphics.Color.WHITE; isAntiAlias = true; this.typeface = typeface; setShadowLayer(4f, 0f, 1f, android.graphics.Color.argb(140, 0, 0, 0)) }
    }
    val tilt = com.emotionalleaves.gamelibrary.ui.LocalTilt.current
    val landed = landedIdx.intValue
    val rayPower by androidx.compose.animation.core.animateFloatAsState(if (landed >= 0) 1.1f else if (spinning) 0.45f else 0.2f, tween(500), label = "rays")
    Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
        com.emotionalleaves.gamelibrary.ui.LightRays(if (landed >= 0) WHEEL_COLORS[landed % WHEEL_COLORS.size] else Gold, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.3f; scaleY = 1.3f }, intensity = rayPower)
        Box(Modifier.fillMaxSize().padding(14.dp).graphicsLayer {
            // A little 3D: the wheel leans back and follows your phone.
            rotationX = 16f + tilt.value.y * 8f; rotationY = tilt.value.x * 10f; cameraDistance = 18f * density
        }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = rot.value }) {
                val r = size.minDimension / 2
                val c = center
                val speed = kotlin.math.abs(rot.velocity)
                val blur = (speed / 1400f).coerceIn(0f, 1f)
                paint.textSize = 12.sp.toPx()
                paint.alpha = (255 * (1f - blur * 0.85f)).toInt()
                slices.forEachIndexed { i, g ->
                    val start = -90f - sweep / 2 + i * sweep
                    val col = WHEEL_COLORS[i % WHEEL_COLORS.size]
                    drawArc(Brush.radialGradient(listOf(col.copy(alpha = 0.7f), col, col.copy(red = col.red * 0.7f, green = col.green * 0.7f, blue = col.blue * 0.7f)), c, r), start, sweep, true)
                    if (i == landed) {
                        val pulse = 0.35f + 0.35f * sin(clock * 9f)
                        drawArc(Color.White.copy(alpha = pulse), start, sweep, true)
                    }
                    drawArc(Color(0xFF0D0A22), start, sweep, true, style = Stroke(3.dp.toPx()))
                    // Labels on the left half would read upside down: turn those around so every name reads left to right.
                    val screenAngle = ((start + sweep / 2 + rot.value) % 360f + 360f) % 360f
                    val flip = screenAngle > 90f && screenAngle < 270f
                    rotate(start + sweep / 2 + if (flip) 180f else 0f, c) {
                        val label = if (g.name.length > 16) g.name.take(15) + "…" else g.name
                        paint.textAlign = if (flip) android.graphics.Paint.Align.RIGHT else android.graphics.Paint.Align.LEFT
                        val x = if (flip) c.x - r * 0.22f else c.x + r * 0.22f
                        drawContext.canvas.nativeCanvas.drawText(label, x, c.y + 5.dp.toPx(), paint)
                    }
                }
                // Motion blur at speed: soft spinning streaks over the face.
                if (blur > 0.05f) for (k in 0 until 3) drawCircle(Brush.sweepGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.22f * blur), Color.Transparent, Color.White.copy(alpha = 0.12f * blur), Color.Transparent), c),
                    r * (0.45f + k * 0.18f), c, style = Stroke(r * 0.16f))
                // Metallic rim with chasing lights (faster while spinning).
                drawCircle(Brush.sweepGradient(listOf(Color(0xFF3A2F7A), Color(0xFFB4ADD6), Color(0xFF2A2160), Color(0xFFFDE68A), Color(0xFF3A2F7A)), c), r, c, style = Stroke(12.dp.toPx()))
                val chase = (clock * (if (spinning) 14f else 2.5f)).toInt()
                for (k in 0 until 24) {
                    val a = (k * 15f) * PI.toFloat() / 180f
                    val on = (k + chase) % 3 == 0
                    val pos = Offset(c.x + cos(a) * (r - 1.dp.toPx()), c.y + sin(a) * (r - 1.dp.toPx()))
                    if (on) drawCircle(GoldFill.copy(alpha = 0.35f), 8.dp.toPx(), pos)
                    drawCircle(if (on) Color(0xFFFFF3C4) else Color(0xFF7D76A6), 3.5.dp.toPx(), pos)
                }
                drawCircle(Color(0xFF0D0A22), 30.dp.toPx(), c)
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF7D6), GoldFill, Color(0xFFB45309)), c - Offset(6.dp.toPx(), 6.dp.toPx()), 30.dp.toPx()), 25.dp.toPx(), c)
            }
            // Gloss that stays still while the wheel turns underneath, like light on glass.
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), Offset(center.x - r * 0.35f - tilt.value.x * r * 0.2f, center.y - r * 0.45f), r * 0.9f), r - 6.dp.toPx(), center)
            }
        }
        // Pointer: flicks back each time a peg passes it.
        Canvas(Modifier.size(38.dp).align(Alignment.TopCenter).graphicsLayer {
            rotationZ = pointerKick.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.1f)
        }) {
            val path = Path().apply { moveTo(size.width / 2, size.height); lineTo(size.width * 0.08f, 0f); lineTo(size.width * 0.92f, 0f); close() }
            drawPath(path, Color(0x66000000), style = Stroke(6f))
            drawPath(path, Brush.verticalGradient(listOf(Color(0xFFFFF3C4), GoldFill, Color(0xFFB45309))))
            drawCircle(Color.White.copy(alpha = 0.8f), 3.dp.toPx(), Offset(size.width / 2, size.height * 0.22f))
        }
    }
    PrimaryButton(if (spinning) "Spinning…" else "Spin!", Modifier.fillMaxWidth(), Icons.Rounded.Casino, enabled = !spinning) {
        spinning = true
        landedIdx.intValue = -1
        val idx = Random.nextInt(slices.size)
        val base = floor(rot.value / 360f) * 360f
        // Clockwise rotation that brings slice idx under the top pointer, plus 6 full turns.
        val target = base + 6 * 360f + (360f - idx * sweep)
        scope.launch {
            rot.animateTo(target, tween(4200, easing = CubicBezierEasing(0.12f, 0.8f, 0.2f, 1f)))
            spinning = false
            landedIdx.intValue = idx
            state.sfx.play("legendary", 0.55f); state.confetti.burst(90)
            com.emotionalleaves.gamelibrary.ui.Haptics.burst(state.context)
            val g = slices[idx]
            state.lastPick = setOf(g.appid)
            state.record("spin", g.appid)
            delay(1100)
            onLanded(g)
        }
    }
    Text("${slices.size} games from your backlog are on the wheel. Pick a mood to change them.", color = Muted,
        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    // Rather choose than leave it to chance?
    TextButton({ state.push(com.emotionalleaves.gamelibrary.ui.Screen.Showdown) }) { Text("⚔️ Rather choose yourself? Try a Showdown", color = LocalPalette.current.accent2, textAlign = TextAlign.Center) }
}

@Composable
private fun PickView(state: AppState, g: GameView, landed: Boolean, minutes: Int, moodBefore: Int?, onMinutes: (Int) -> Unit, onMood: (Int) -> Unit,
                     onRespin: () -> Unit, onStart: () -> Unit) {
    val color = Color(Genres.color(g.group))
    if (landed) {
        Text("🎉 The wheel picked", color = Gold, style = MaterialTheme.typography.titleMedium)
        // The winner's card spins in under a spotlight.
        val enter = remember { Animatable(0f) }
        LaunchedEffect(Unit) { enter.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 120f)) }
        Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
            com.emotionalleaves.gamelibrary.ui.LightRays(color, Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha; alpha = enter.value; scaleX = 1.4f; scaleY = 1.4f }, intensity = 0.9f)
            Box(Modifier.graphicsLayer {
                rotationY = (1f - enter.value) * 540f; scaleX = 0.3f + 0.7f * enter.value; scaleY = 0.3f + 0.7f * enter.value
                translationY = (1f - enter.value) * 200f; cameraDistance = 14f * density
            }) { com.emotionalleaves.gamelibrary.ui.screens.GameCard(g, width = 170.dp) }
        }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 8.5f).shadow(20.dp, RoundedCornerShape(22.dp), ambientColor = color, spotColor = color).clip(RoundedCornerShape(22.dp))
        .pressable { state.push(com.emotionalleaves.gamelibrary.ui.Screen.Game(g.appid)) }) {
        KenBurns(Modifier.fillMaxSize()) { m -> HeroArt(g, m) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD0D0A22)))))
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) { com.emotionalleaves.gamelibrary.ui.OverArt {
            Text(g.name, style = MaterialTheme.typography.headlineMedium, color = TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${g.group} · ${if (g.playtime > 0) Logic.fmtHours(g.playtime) + " played" else "never played · +40 XP discovery"}", color = Muted, style = MaterialTheme.typography.bodySmall)
        } }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        DURATIONS.forEach { m -> Chip("$m min", minutes == m) { onMinutes(m) } }
        Spacer(Modifier.weight(1f))
        XpPill(Gamify.XP.getValue("session_start") + Gamify.XP.getValue("session_done")); Text("+🃏", color = TextMain)
    }
    Glass(padding = 12.dp) {
        Text("Mood right now? Optional, +5 XP", color = Muted, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Logic.MOOD_FACES.forEachIndexed { i, f ->
                Text(f, fontSize = 28.sp, modifier = Modifier.clip(CircleShape).background(if (moodBefore == i + 1) LocalPalette.current.accent.copy(alpha = 0.35f) else Color.Transparent)
                    .pressable { onMood(i + 1) }.padding(8.dp))
            }
        }
    }
    PrimaryButton("Play for $minutes minutes", Modifier.fillMaxWidth(), Icons.Rounded.PlayArrow, onClick = onStart)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SoftButton("Spin again", Modifier.weight(1f), Icons.Rounded.Casino, onClick = onRespin)
        SoftButton("Not now", Modifier.weight(1f)) { state.pop() }
    }
}

@Composable
private fun TimerView(state: AppState, g: GameView, startedAt: Long, minutes: Int, onDone: () -> Unit) {
    val p = LocalPalette.current
    var now by remember { mutableLongStateOf(ProgressStore.now()) }
    LaunchedEffect(Unit) { while (true) { now = ProgressStore.now(); if (now >= startedAt + minutes * 60) { onDone(); break }; delay(1000) } }
    val total = minutes * 60
    val left = (startedAt + total - now).coerceAtLeast(0)
    val frac by androidx.compose.animation.core.animateFloatAsState(1f - left.toFloat() / total, tween(1000, easing = LinearEasing), label = "frac")
    val breathe = rememberInfiniteTransition(label = "breathe")
    val glowA by breathe.animateFloat(0.25f, 0.6f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "glow")
    // The ring and embers borrow the game's own colour once its art has loaded.
    var art by remember { mutableStateOf<Color?>(null) }
    val tint by androidx.compose.animation.animateColorAsState(art ?: p.accent, tween(900), label = "tint")
    // Frame clock for the drifting embers: read only inside draw, so only that canvas redraws.
    val clock = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val calm = com.emotionalleaves.gamelibrary.ui.LocalCalm.current
    if (!calm) LaunchedEffect(Unit) { val t0 = androidx.compose.animation.core.withInfiniteAnimationFrameMillis { it }; while (true) androidx.compose.animation.core.withInfiniteAnimationFrameMillis { clock.floatValue = (it - t0) / 1000f } }
    val embers = remember { List(26) { floatArrayOf(Random.nextFloat(), Random.nextFloat(), 0.4f + Random.nextFloat() * 0.8f, 1.5f + Random.nextFloat() * 2.5f) } }
    // A ripple bursts from the ring at each quarter, with a little word of encouragement.
    val ripple = remember { Animatable(1f) }
    var milestone by remember { mutableStateOf<String?>(null) }
    // Whole numbers only: reading the animated fraction here would rebuild the screen every frame.
    val quarter = ((total - left) * 4 / total.coerceAtLeast(1)).toInt().coerceIn(0, 4)
    var lastQuarter by remember { mutableStateOf(-1) }
    LaunchedEffect(quarter) {
        if (lastQuarter in 0 until quarter && quarter in 1..3) {
            milestone = when (quarter) { 1 -> "A quarter in ✨"; 2 -> "Halfway there 🌗"; else -> "Last stretch 🏁" }
            ripple.snapTo(0f); ripple.animateTo(1f, tween(1400, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            delay(2200); milestone = null
        }
        lastQuarter = quarter
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1.05f).clip(RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) {
        KenBurns(Modifier.fillMaxSize()) { m -> HeroArt(g, m, onColor = { art = it }) }
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(p.bg.copy(alpha = 0.6f), p.bg.copy(alpha = 0.86f)))))
        if (!calm) Canvas(Modifier.fillMaxSize()) {
            val t = clock.floatValue
            embers.forEach { e ->
                val y = 1f - ((e[1] + t * e[2] * 0.05f) % 1f)
                val x = e[0] + sin(t * 0.6f * e[2] + e[1] * 6f) * 0.03f
                val a = (sin(y * PI.toFloat())).coerceAtLeast(0f) * 0.55f
                drawCircle(tint.copy(alpha = a * 0.35f), e[3].dp.toPx() * 3f, Offset(x * size.width, y * size.height))
                drawCircle(Color.White.copy(alpha = a), e[3].dp.toPx() * 0.6f, Offset(x * size.width, y * size.height))
            }
        }
        Canvas(Modifier.size(250.dp)) {
            val sw = 14.dp.toPx()
            val rr = (size.width - sw) / 2 - 6.dp.toPx()
            val tl = Offset(center.x - rr, center.y - rr); val sz = Size(rr * 2, rr * 2)
            // Minute ticks around the outside; the passed ones light up.
            val ticks = 60
            for (i in 0 until ticks) {
                val ang = (-90f + i * 6f) * PI.toFloat() / 180f
                val lit = i / ticks.toFloat() <= frac
                val r1 = rr + sw * 0.9f; val r2 = r1 + (if (i % 5 == 0) 6.dp.toPx() else 3.dp.toPx())
                drawLine(if (lit) tint.copy(alpha = 0.9f) else p.text.copy(alpha = 0.15f),
                    Offset(center.x + cos(ang) * r1, center.y + sin(ang) * r1), Offset(center.x + cos(ang) * r2, center.y + sin(ang) * r2), 1.5.dp.toPx(), StrokeCap.Round)
            }
            drawArc(p.text.copy(alpha = 0.12f), 0f, 360f, false, style = Stroke(sw), topLeft = tl, size = sz)
            // Soft breathing halo behind the ring.
            drawCircle(Brush.radialGradient(listOf(Color.Transparent, tint.copy(alpha = glowA * 0.5f), Color.Transparent), center, rr * 1.3f), rr * 1.3f)
            drawArc(Brush.sweepGradient(listOf(p.accent2, tint, GoldFill, p.accent2)), -90f, 360f * frac, false, style = Stroke(sw, cap = StrokeCap.Round), topLeft = tl, size = sz)
            // Quarter ripple.
            if (ripple.value < 1f) drawCircle(tint.copy(alpha = (1f - ripple.value) * 0.7f), rr * (1f + ripple.value * 0.6f), style = Stroke(3.dp.toPx() * (1f - ripple.value) + 0.5f))
            // A glowing comet head travels along the ring with a fading tail.
            for (k in 0 until 8) {
                val ang = (-90f + 360f * frac - k * 3f) * PI.toFloat() / 180f
                val pos = Offset(center.x + cos(ang) * rr, center.y + sin(ang) * rr)
                drawCircle(Color.White.copy(alpha = 0.9f * (1f - k / 8f)), (sw * 0.55f) * (1f - k / 10f), pos)
            }
            val head = (-90f + 360f * frac) * PI.toFloat() / 180f
            val hp = Offset(center.x + cos(head) * rr, center.y + sin(head) * rr)
            drawCircle(Brush.radialGradient(listOf(GoldFill.copy(alpha = 0.8f), Color.Transparent), hp, sw * 2.2f), sw * 2.2f, hp)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("%02d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.displayLarge, color = TextMain, fontSize = 58.sp)
            com.emotionalleaves.gamelibrary.ui.GameLogo(g.appid, g.name, Modifier.fillMaxWidth(0.55f), maxHeight = 48.dp, textStyle = MaterialTheme.typography.bodyMedium, centered = true)
        }
        androidx.compose.animation.AnimatedVisibility(milestone != null, Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it }, exit = androidx.compose.animation.fadeOut()) {
            Text(milestone ?: "", color = TextMain, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(tint.copy(alpha = 0.35f)).padding(horizontal = 14.dp, vertical = 6.dp))
        }
    }
    Text("Enjoy it. When the timer ends, come back for your XP and a card pack.", color = Muted, textAlign = TextAlign.Center)
    SoftButton("Open the game again", Modifier.fillMaxWidth(), Icons.Rounded.OpenInNew) { state.launchGame(g.appid) }
    TextButton(onDone) { Text("I'm done", color = p.accent2) }
}

@Composable
private fun AfterView(state: AppState, g: GameView, sid: Long) {
    var note by remember { mutableStateOf("") }
    var claimed by remember { mutableStateOf(false) }
    var cardNew by remember { mutableStateOf<Boolean?>(null) }
    var newAch by remember { mutableStateOf<List<com.emotionalleaves.gamelibrary.data.Achievement>>(emptyList()) }
    var newAchXp by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        state.confetti.burst(90); state.sfx.play("chime")
        cardNew = withContext(Dispatchers.IO) { state.repo.sessionCard(g.appid, sid) }
    }
    // Did you earn any achievements while you played? Steam usually knows within seconds.
    // Runs in the app's scope, so tapping a face and leaving straight away doesn't lose the news (it arrives as a toast instead).
    var left by remember { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { left = true } }
    LaunchedEffect(Unit) { if (state.repo.hasAccount) state.scope.launch {
        kotlinx.coroutines.delay(1500)
        val st = runCatching { state.repo.achievements(g.appid, force = true) }.getOrNull() ?: return@launch
        if (st.newOnes.isNotEmpty()) {
            if (left) state.toast("🏅 ${st.newOnes.size} new achievement${if (st.newOnes.size > 1) "s" else ""} in ${g.name}!")
            else { newAch = st.newOnes; newAchXp = st.xp }
            state.sfx.play("legendary", 0.5f); state.confetti.burst(70)
        }
        st.milestone?.let { m -> if (st.xp > 0) state.celebrations += com.emotionalleaves.gamelibrary.ui.Celebration.Message("$m% of achievements", "You've reached $m% in ${g.name}. Lovely.") }
        state.reward(st.rewards)
    } }
    fun complete(mood: Int?, then: () -> Unit) {
        if (claimed) return
        claimed = true; left = true   // leaving now: late achievement news goes to a toast
        state.scope.launch {
            val lucky = withContext(Dispatchers.IO) {
                state.repo.db.exec("UPDATE sessions SET mood_after=?, ended_at=?, note=? WHERE id=?", mood, ProgressStore.now(), note.trim().take(200).ifEmpty { null }, sid)
                if (mood != null) { state.repo.progress.log("mood", g.appid); state.repo.progress.award("mood", "mood:$sid:after", appid = g.appid, label = "Mood check-in") }
                if (Random.nextDouble() < Gamify.LUCKY_CHANCE) state.repo.progress.award("lucky", "lucky:$sid", appid = g.appid, label = "🍀 Lucky bonus") else 0
            }
            state.record("session_done", g.appid, "session:$sid:done", label = "Played ${g.name}", bonus = if (lucky > 0) "🍀 Lucky!" to lucky else null)
            then()
        }
    }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 180f)) }
    Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
        com.emotionalleaves.gamelibrary.ui.LightRays(Gold, Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha; alpha = enter.value.coerceIn(0f, 1f); scaleX = 1.4f; scaleY = 1.4f }, intensity = 0.8f)
        Box(Modifier.graphicsLayer { scaleX = enter.value; scaleY = enter.value; rotationZ = (1f - enter.value) * -25f }) { GameCard(g, width = 150.dp) }
    }
    Text(when (cardNew) { true -> "New card for your binder!"; false -> "+1 copy of this card"; null -> "" }, color = Gold, style = MaterialTheme.typography.labelLarge)
    Text("Session complete!", style = MaterialTheme.typography.headlineMedium, color = TextMain, textAlign = TextAlign.Center)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { XpPill(Gamify.XP.getValue("session_done")); Text("+🃏 card pack", color = TextMain) }
    Text(remember { Logic.CELEBRATIONS.random() }, color = Muted)
    // Your companion is thrilled too.
    val petName = remember { state.repo.db.str("pet_name").takeIf { it.isNotEmpty() && !state.repo.db.bool("pet_hidden") } }
    if (petName != null) {
        val P = com.emotionalleaves.gamelibrary.domain.Pet
        val lvl = remember { state.repo.progress.level().level }
        val form = remember { state.repo.db.str("pet_form").ifEmpty { P.CLASSIC } }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PetCreature(P.stage(lvl), P.HUES[state.repo.db.int("pet_hue", 0).coerceIn(0, P.HUES.lastIndex)], com.emotionalleaves.gamelibrary.domain.Pet.Mood.Happy, lvl, Modifier.size(64.dp),
                form = form)
            Text(if (P.stage(lvl) == 0) "Your egg wobbled happily!" else "$petName is wide awake and happy!", color = TextMain, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (newAch.isNotEmpty()) Glass(padding = 12.dp, glow = Gold) {
        Text("🏅 You earned ${newAch.size} achievement${if (newAch.size > 1) "s" else ""} this session!" + if (newAchXp > 0) " +$newAchXp XP" else "", color = Gold, style = MaterialTheme.typography.titleSmall)
        newAch.take(4).forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                coil3.compose.AsyncImage(a.icon, a.name, Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)))
                Column(Modifier.weight(1f)) {
                    Text(a.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    if (a.pct >= 0f) Text(if (a.pct < 10f) "💎 Only ${"%.1f".format(a.pct)}% of players have this" else "${a.pct.toInt()}% of players have this",
                        color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    Glass(padding = 12.dp) {
        Text("How do you feel now? Tap to collect (+5 XP)", color = Muted, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Logic.MOOD_FACES.forEachIndexed { i, f -> Text(f, fontSize = 32.sp, modifier = Modifier.clip(CircleShape).pressable { complete(i + 1) { state.pop() } }.padding(8.dp)) }
        }
    }
    OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), placeholder = { Text("Where did you leave off? (optional)") }, singleLine = true,
        shape = RoundedCornerShape(14.dp), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain))
    GoalCheckIn(state, g.appid)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SoftButton("Keep playing", Modifier.weight(1f)) { complete(null) { state.launchGame(g.appid); state.pop() } }
        PrimaryButton("Collect", Modifier.weight(1f)) { complete(null) { state.pop() } }
    }
}
