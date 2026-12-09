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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import com.emotionalleaves.gamelibrary.domain.PlaySession
import com.emotionalleaves.gamelibrary.notify.PlaySessions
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

/** What the Play screen opens on: the session that's still open, if any (read off the main thread). */
private class PlayStart(val live: PlaySessions.Live?)

/**
 * Play: spin the wheel (or start from a game), then the session itself, full screen (see Session.kt), then its
 * check-in. An open session always comes first: tapping Play anywhere brings you back to it, unless its plan has
 * long ended and you've picked a different game (then starting the new one wraps the old one up for you).
 */
@Composable
fun PlayScreen(state: AppState, mood: String?, appid: Int?, planned: Int? = null, go: Boolean = false) {
    val repo = state.repo
    val ctx = state.context
    val start by rememberIO(Unit, null as PlayStart?) { PlayStart(PlaySessions.open(repo.db)) }
    var phase by remember { mutableStateOf<Phase?>(null) }
    var live by remember { mutableStateOf<PlaySessions.Live?>(null) }
    var endedAt by remember { mutableLongStateOf(0L) }
    var game by remember { mutableStateOf(appid?.let { repo.game(it) }) }
    var starting by remember { mutableStateOf(false) }
    var minutes by remember { mutableIntStateOf(planned ?: repo.db.int("session_minutes", DURATION_DEFAULT)) }
    var moodBefore by remember { mutableStateOf<Int?>(null) }
    var landed by remember { mutableStateOf(false) }
    var care by remember { mutableStateOf(PlaySession.CareState()) }
    var keepOn by remember { mutableStateOf(false) }
    var goal by remember { mutableStateOf<com.emotionalleaves.gamelibrary.domain.Goal?>(null) }
    var ticked by remember { mutableStateOf(emptyList<String>()) }
    // A widget's ▶ Play: straight into the session once the game is known (the pick page isn't shown for it).
    var autoStart by remember { mutableStateOf(go) }
    fun io(block: () -> Unit) { state.scope.launch(Dispatchers.IO) { runCatching(block) } }

    /** "I'm done" (here or from the shade): the session ends now; the check-in follows. */
    fun finish(at: Long) {
        val l = live ?: return
        endedAt = at; phase = Phase.AFTER
        io { repo.db.exec("UPDATE sessions SET ended_at=? WHERE id=? AND ended_at IS NULL", at, l.id); PlaySessions.end(ctx, l.id); repo.bump() }
    }

    // "Done" from the shade while this Play screen is already showing.
    val tick0 = remember { SessionNav.doneTick }
    LaunchedEffect(SessionNav.doneTick) {
        if (SessionNav.doneTick == tick0 || !SessionNav.takeDone()) return@LaunchedEffect
        if (live != null && phase == Phase.TIMER) finish(ProgressStore.now())
    }
    DisposableEffect(phase) {
        SessionNav.visible = phase == Phase.TIMER
        onDispose { SessionNav.visible = false }
    }
    LaunchedEffect(start) {
        val s = start ?: return@LaunchedEffect
        if (phase != null) return@LaunchedEffect
        val r = s.live
        val now = ProgressStore.now()
        val done = SessionNav.takeDone()
        when {
            r != null && done -> { live = r; game = repo.game(r.appid) ?: game; finish(now) }
            done -> state.pop()   // the shade's Done, but the session already ended elsewhere
            r != null && (appid == null || appid == r.appid || !r.clock.overtime(now)) -> { live = r; game = repo.game(r.appid) ?: game; phase = Phase.TIMER }
            appid != null -> phase = Phase.PICK
            else -> phase = Phase.WHEEL
        }
    }
    // Opened from a widget or shortcut before the library loaded: pick the game up as soon as it arrives.
    val allGames by repo.games.collectAsState()
    LaunchedEffect(allGames, phase) {
        if (game == null) (live?.appid ?: appid)?.let { a -> allGames.firstOrNull { it.appid == a } }?.let { game = it }
        // The widget's game isn't in the library any more: let the wheel choose instead of showing an empty page.
        if (game == null && allGames.isNotEmpty() && phase == Phase.PICK) phase = Phase.WHEEL
    }
    // The session as saved: +15 min or "I'm still happily playing" from the shade, care switched, a goal ticked elsewhere.
    val version by repo.version.collectAsState()
    val sid = live?.id
    LaunchedEffect(version, sid) {
        val id = sid ?: return@LaunchedEffect
        if (phase != Phase.TIMER) return@LaunchedEffect
        val a = live?.appid ?: return@LaunchedEffect
        val fresh = withContext(Dispatchers.IO) { PlaySessions.get(repo.db, id) }
        val (c, k, gl) = withContext(Dispatchers.IO) { Triple(PlaySessions.care(repo.db, id), repo.db.bool(PlaySessions.KEEP_ON), repo.goals.nextUp(a)) }
        if (phase != Phase.TIMER) return@LaunchedEffect
        // Collected somewhere else (Today's check-in): nothing left to show here.
        if (fresh == null) { state.pop(); return@LaunchedEffect }
        if (fresh.clock != live?.clock) live = fresh
        care = c; keepOn = k; goal = gl
    }

    fun begin(g: GameView) {
        if (starting) return   // a double tap must not start two sessions
        starting = true
        state.scope.launch {
            val now = ProgressStore.now()
            val (id, old) = withContext(Dispatchers.IO) {
                // A session still open from before (its plan long done) is wrapped up for you, XP and all.
                val old = PlaySessions.open(repo.db, now)?.also { o ->
                    repo.db.exec("UPDATE sessions SET ended_at=? WHERE id=? AND ended_at IS NULL", minOf(now, o.clock.endsAt), o.id)
                }
                val newId = repo.db.insert("INSERT INTO sessions(appid,started_at,planned_min,mood_before) VALUES(?,?,?,?)", g.appid, now, minutes, moodBefore)
                if ((repo.db.userGame(g.appid).status ?: "Backlog") == "Backlog") repo.db.updateUserGame(g.appid, status = "Playing")
                if (moodBefore != null) { repo.progress.log("mood", g.appid); repo.progress.award("mood", "mood:$newId:before", appid = g.appid, label = "Mood check-in") }
                newId to old
            }
            old?.let { o -> state.record("session_done", o.appid, "session:${o.id}:done", label = "Played ${repo.game(o.appid)?.name ?: "a game"}") }
            live = PlaySessions.Live(id, g.appid, PlaySession.Clock(now, minutes)); game = g
            phase = Phase.TIMER
            state.record("session_start", g.appid, "session:$id:start", mapOf("minutes" to minutes), "Started ${g.name}")
            withContext(Dispatchers.IO) { runCatching { PlaySessions.refresh(ctx, repo, id, now) } }
            state.launchGame(g.appid)
        }
    }
    // Notifications: asked once, the first time you start a session, after a kind word about why (Android 13+).
    var waiting by remember { mutableStateOf<GameView?>(null) }
    var asking by remember { mutableStateOf<GameView?>(null) }
    val askedBefore by rememberIO(Unit, true) { repo.db.bool("asked_notif") }
    val notifPerm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {
        waiting?.let { g -> waiting = null; begin(g) }
    }
    fun onStart(g: GameView) {
        val need = android.os.Build.VERSION.SDK_INT >= 33 && !askedBefore && asking == null &&
            ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        if (need) asking = g else begin(g)
    }
    LaunchedEffect(phase, game) {
        if (!autoStart) return@LaunchedEffect
        val g = game
        when {
            phase == Phase.PICK && g != null -> { autoStart = false; onStart(g) }
            // Back to a running session, or the game is gone (the wheel then): nothing to start.
            phase != null && phase != Phase.PICK -> autoStart = false
        }
    }
    asking?.let { g ->
        fun asked() = io { repo.db.set("asked_notif", true) }
        NotifyAsk(onYes = {
            asking = null; asked(); waiting = g
            runCatching { notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS) }.onFailure { waiting = null; begin(g) }
        }, onNo = { asking = null; asked(); begin(g) })
    }

    val mode = when (phase) { null -> 0; Phase.WHEEL, Phase.PICK -> if (autoStart) 0 else 1; Phase.TIMER -> 2; Phase.AFTER -> 3 }
    androidx.compose.animation.Crossfade(mode, label = "playMode") { m ->
        when (m) {
            0 -> Box(Modifier.fillMaxSize())
            2 -> { val g = game; val l = live; if (g != null && l != null) SessionView(state, g, l.clock, care, keepOn, goal, ticked,
                onBack = { state.pop() },
                onDone = { finish(ProgressStore.now()) },
                onExtend = {
                    val now = ProgressStore.now()
                    live = l.copy(clock = l.clock.copy(minutes = PlaySession.extend(l.clock, now)))
                    io { PlaySessions.extend(ctx, repo, l.id, now) }
                    state.toast("Another ${PlaySession.EXTEND_MIN} minutes. Enjoy ✨")
                },
                onSnooze = {
                    care = care.copy(snoozed = true); io { PlaySessions.snooze(ctx, repo, l.id) }
                    state.toast("Lovely. No more check-ins this session 🌿")
                },
                onCare = { on -> care = care.copy(on = on); io { PlaySessions.setCare(ctx, repo, on) } },
                onKeepOn = { on -> keepOn = on; io { repo.db.set(PlaySessions.KEEP_ON, on) } },
                onTick = { gl ->
                    ticked = ticked + gl.text; goal = null
                    state.sfx.play("tick", 0.4f)
                    state.scope.launch {
                        val c = withContext(Dispatchers.IO) { repo.goals.complete(gl.id, repo.gameMap()).also { runCatching { PlaySessions.refresh(ctx, repo, l.id) } } }
                        if (c.rewards.xp > 0) c.rewards.note = "🎯 ${if (gl.isStep) "Step" else "Goal"} done"
                        state.reward(c.rewards)
                        repo.bump()
                    }
                },
                onJot = { text, asGoal -> state.scope.launch {
                    if (asGoal) {
                        val added = withContext(Dispatchers.IO) { repo.goals.add(g.appid, text, next = goal == null) } ?: return@launch
                        repo.bump()
                        state.toast("🎯 Added to ${g.name}'s goals") { io { repo.goals.delete(added.id); repo.bump() } }
                    } else {
                        val before = withContext(Dispatchers.IO) {
                            val cur = repo.db.userGame(g.appid).notes
                            val line = "💭 ${java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))}: $text"
                            repo.db.updateUserGame(g.appid, notes = if (cur.isBlank()) line else cur.trimEnd() + "\n" + line)
                        }
                        repo.bump()
                        state.toast("💭 Saved to ${g.name}'s notes") { io { repo.db.updateUserGame(g.appid, notes = before.notes); repo.bump() } }
                    }
                } },
            ) }
            3 -> { val g = game; val l = live; if (g != null && l != null) SessionAfter(state, g, l.id, l.clock, endedAt) }
            else -> Column(Modifier.fillMaxSize()) {
                ScreenBar(state, if (phase == Phase.WHEEL) feature("wheel").title else "🎮 Let's play")
                AnimatedContent(phase, transitionSpec = { (fadeIn(tween(300)) + scaleIn(tween(300), 0.96f)) togetherWith fadeOut(tween(150)) }, label = "phase") { ph ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        when (ph) {
                            Phase.WHEEL -> Wheel(state, mood) { g -> game = g; landed = true; phase = Phase.PICK }
                            Phase.PICK -> game?.let { g ->
                                PickView(state, g, landed, minutes, moodBefore, onMinutes = { minutes = it; state.scope.launch(Dispatchers.IO) { repo.db.set("session_minutes", it) } },
                                    onMood = { moodBefore = if (moodBefore == it) null else it }, onRespin = { landed = false; phase = Phase.WHEEL }) { onStart(g) }
                            }
                            else -> Unit
                        }
                    }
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
    // Calm visuals / Low-energy: the rim's bulbs and the winner's glow hold still (the spin itself still turns).
    val still = com.emotionalleaves.gamelibrary.ui.LocalMotion.current != com.emotionalleaves.gamelibrary.ui.MotionLevel.Full
    val clockState = if (still) null else rememberInfiniteTransition(label = "bulbs")
        .animateFloat(0f, 1000f, infiniteRepeatable(tween(1_000_000, easing = LinearEasing)), label = "clock")
    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Anything", wMood == null) { if (!spinning) wMood = null }
        Logic.MOODS.forEach { (k, v) -> Chip(v, wMood == k) { if (!spinning) wMood = if (wMood == k) null else k } }
    }
    if (slices.isEmpty()) {
        com.emotionalleaves.gamelibrary.ui.EmptyNote("🎡", "Nothing to spin yet. Once your games arrive from Steam, they'll be on the wheel.",
            action = "Open your library") { state.go(1) }
        return
    }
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
                val clock = clockState?.value ?: 0f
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
                        val pulse = if (still) 0.45f else 0.35f + 0.35f * sin(clock * 9f)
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
    // Held until the winner's card opens: a tap in the moment between landing and the pick page started a second spin
    // that the first one's page then cut short.
    PrimaryButton(if (spinning) "Spinning…" else if (landed >= 0) "🎉 ${slices.getOrNull(landed)?.name ?: ""}" else "Spin!", Modifier.fillMaxWidth(),
        if (landed >= 0) null else Icons.Rounded.Casino, enabled = !spinning && landed < 0) {
        if (spinning || landedIdx.intValue >= 0) return@PrimaryButton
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
    // Says where the games came from: a collection's own shelf, or your backlog (and only offers moods when they apply).
    val fromShelf = collIds != null && games.count { it.appid in collIds } >= 2
    Text(if (fromShelf) "${slices.size} games from this collection are on the wheel."
        else "${slices.size} games from your backlog are on the wheel. Pick a mood to change them.", color = Muted,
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
        XpPill(Gamify.XP.getValue("session_start") + Gamify.XP.getValue("session_done"))
        Text("+🃏", color = TextMain, modifier = Modifier.semantics { contentDescription = "and a card pack" })
    }
    Glass(padding = 12.dp) {
        Text("Mood right now? Optional, +5 XP", color = Muted, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Logic.MOOD_FACES.forEachIndexed { i, f ->
                Text(f, fontSize = 28.sp, modifier = Modifier.clip(CircleShape).background(if (moodBefore == i + 1) LocalPalette.current.accent.copy(alpha = 0.35f) else Color.Transparent)
                    .semantics { contentDescription = "Feeling ${MOOD_WORDS[i]}"; role = Role.Button; selected = moodBefore == i + 1 }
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
