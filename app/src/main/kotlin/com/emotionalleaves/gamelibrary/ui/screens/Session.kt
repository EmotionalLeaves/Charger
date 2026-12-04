package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.spotlightTarget
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.domain.ArtPalette
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Goal
import com.emotionalleaves.gamelibrary.domain.Goals
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.PlaySession
import com.emotionalleaves.gamelibrary.notify.PlaySessions
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.ArtTheme
import com.emotionalleaves.gamelibrary.ui.ButtonPair
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.ForceDark
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.GoldFill
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.GreenFill
import com.emotionalleaves.gamelibrary.ui.IconTap
import com.emotionalleaves.gamelibrary.ui.LocalMotion
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Mode
import com.emotionalleaves.gamelibrary.ui.MotionLevel
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.XpPill
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Session mode: while you play, the Play screen turns into a calm companion. The game's art, blurred and drifting
 * slowly, in its own colours; a large ring that counts down the plan (then quietly counts the time played); the game's
 * ★ Next up goal as "This session: …" (tap to tick it); a way to jot a thought down without leaving; and two big
 * answers, "I'm done" and "+15 min". After 22:00 it dims to a night look. Calm visuals and Low-energy keep it still.
 * The rules live in domain/PlaySession; the shade notification and the care moments in notify/PlaySessions.
 */

/** Hand-offs into the Play screen: the shade's "Done" (straight to the check-in) and the screen tour's night look. */
internal object SessionNav {
    @Volatile var done = false
    /** Bumped with each "Done" from the shade, so a Play screen already showing can act on it (pushing an equal screen changes nothing). */
    var doneTick by androidx.compose.runtime.mutableIntStateOf(0)
    fun requestDone() { done = true; doneTick++ }
    /** The session view is on screen right now (its own card speaks, so no notification over it). */
    @Volatile var visible = false
    /** Forces the night look on or off (the screen tour); null follows the clock. */
    @Volatile var night: Boolean? = null
    fun takeDone(): Boolean = done.also { done = false }
}

/** The colours a session is drawn in: the art's mood (night dims and warms it). */
private class SessionLook(val accent: Color, val accent2: Color, val ground: Color, val night: Boolean)

private val NightWarm = Color(0xFFF2B872)

@Composable
private fun rememberSessionLook(state: AppState, g: GameView, night: Boolean, still: Boolean): SessionLook {
    var art by remember(g.appid) { mutableStateOf<ArtPalette.Colors>(ArtTheme.cached(g.appid) ?: ArtTheme.fallback(g)) }
    LaunchedEffect(g.appid) { if (ArtTheme.cached(g.appid) == null) ArtTheme.extract(state.context, g.appid)?.let { art = it } }
    val p = LocalPalette.current
    val black = p.mode == Mode.AMOLED
    val a0 = Color(art.accent); val a2 = Color(art.accent2)
    val accent = if (night) lerp(a0, NightWarm, 0.55f).copy(alpha = 0.85f) else a0
    val accent2 = if (night) lerp(a2, NightWarm, 0.45f).copy(alpha = 0.85f) else a2
    val ground = if (black) Color.Black else lerp(p.bg, Color(art.bg), 0.6f).let { if (night) lerp(it, Color.Black, 0.45f) else it }
    // One soft blend when the art's own colours arrive (snapped when things are kept still).
    val spec = tween<Color>(if (still) 0 else 900)
    val ac by animateColorAsState(accent, spec, label = "sAccent")
    val ac2 by animateColorAsState(accent2, spec, label = "sAccent2")
    val gr by animateColorAsState(ground, spec, label = "sGround")
    return SessionLook(ac, ac2, gr, night)
}

/** The art behind everything: blurred, slowly drifting (still in Calm visuals / Low-energy), under a scrim in its colours. */
@Composable
private fun SessionBackdrop(g: GameView, look: SessionLook, drift: State<Float>?) {
    Box(Modifier.fillMaxSize().background(look.ground)) {
        HeroArt(g, Modifier.fillMaxSize().graphicsLayer {
            val t = drift?.value ?: 0f
            val s = 1.2f + 0.05f * sin(t * 0.06f)
            scaleX = s; scaleY = s
            translationX = sin(t * 0.043f) * size.width * 0.05f
            translationY = cos(t * 0.029f) * size.height * 0.03f
            alpha = if (look.night) 0.45f else 0.7f
        }.blur(30.dp, BlurredEdgeTreatment.Rectangle))
        val ground = look.ground
        val accent = look.accent
        val night = look.night
        Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.verticalGradient(listOf(ground.copy(alpha = 0.55f), ground.copy(alpha = 0.78f), ground.copy(alpha = 0.95f))))
            drawRect(Brush.radialGradient(listOf(accent.copy(alpha = if (night) 0.10f else 0.22f), Color.Transparent),
                Offset(size.width / 2, size.height * 0.3f), size.minDimension * 0.75f))
            if (night) drawRect(Color.Black.copy(alpha = 0.25f))
        })
    }
}

/**
 * The full-screen session. [clock] is the session's (it changes with +15 min); [care] its care state. Everything
 * that saves goes through the callbacks (off the main thread in [PlayScreen]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SessionView(
    state: AppState, g: GameView, clock: PlaySession.Clock, care: PlaySession.CareState, keepOn: Boolean, goal: Goal?, ticked: List<String>,
    onBack: () -> Unit, onDone: () -> Unit, onExtend: () -> Unit, onSnooze: () -> Unit, onCare: (Boolean) -> Unit, onKeepOn: (Boolean) -> Unit,
    onTick: (Goal) -> Unit, onJot: (String, asGoal: Boolean) -> Unit,
) = ForceDark {
    val still = LocalMotion.current != MotionLevel.Full
    // One frame clock for the whole view: milliseconds and the drift are only read while drawing; the seconds drive the text.
    val nowMs = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val drift = remember { mutableFloatStateOf(0f) }
    var nowS by remember { mutableLongStateOf(ProgressStore.now()) }
    LaunchedEffect(still) {
        val t0 = withInfiniteAnimationFrameMillis { it }
        var lastDraw = 0L
        while (true) {
            // Still: wake once a second for the text. Moving: the drift is ~100 s long, so ~15 fps looks the same and spares the blur.
            if (still) kotlinx.coroutines.delay(1000 - System.currentTimeMillis() % 1000)
            withInfiniteAnimationFrameMillis { f ->
                val ms = System.currentTimeMillis()
                if (!still && f - lastDraw >= 66) { lastDraw = f; nowMs.longValue = ms; drift.floatValue = (f - t0) / 1000f }
                val s = ms / 1000
                if (s != nowS) { nowS = s; if (still) nowMs.longValue = ms }
            }
        }
    }
    val minute = nowS / 60
    val night = SessionNav.night ?: remember(minute) { LocalTime.now().let { PlaySession.night(it.hour * 60 + it.minute) } }
    val look = rememberSessionLook(state, g, night, still)
    KeepScreenOn(keepOn)
    val showing = PlaySession.showing(nowS, clock, care)
    // A soft chime once, when time's up arrives while you're looking (sound only if it's on in Settings).
    var lastShowing by remember { mutableStateOf(showing) }
    LaunchedEffect(showing) { if (showing != null && lastShowing == null) state.sfx.play("chime", 0.3f); lastShowing = showing }

    Box(Modifier.fillMaxSize()) {
        SessionBackdrop(g, look, if (still) null else drift)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTap("Back. Your session keeps running", onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = TextMain) }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    com.emotionalleaves.gamelibrary.ui.GameLogo(g.appid, g.name, Modifier.fillMaxWidth(0.8f), maxHeight = 44.dp,
                        textStyle = MaterialTheme.typography.titleMedium, centered = true)
                }
                IconTap("Open ${g.name} again", onClick = { state.launchGame(g.appid) }) { Icon(Icons.Rounded.OpenInNew, null, tint = Muted, modifier = Modifier.size(22.dp)) }
            }
            // Everything else sits in the middle of the room it has, and scrolls when that's not enough (a small phone, large text).
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val ring = minOf(maxWidth - 48.dp, maxHeight * 0.5f, 360.dp).coerceAtLeast(180.dp)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
                SessionRing(clock, nowMs, look, still, ring) { RingCenter(clock, nowS, ring) }
                AnimatedVisibility(showing != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    showing?.let { CareCard(it, PlaySession.careCopy(it, g.name, nowS, clock), look, onSnooze) }
                }
                ThisSession(goal, ticked, look, still, onTick, onAddGoal = { t -> onJot(t, true) })
                Box(Modifier.spotlightTarget("session_jot")) { Jot(look, onJot) }
                // The two big answers land in the hand with a firm tap (the rest of the app's taps are lighter).
                val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                ButtonPair(
                    { m -> SoftButton("+${PlaySession.EXTEND_MIN} min", m, Icons.Rounded.Add) { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onExtend() } },
                    { m -> PrimaryButton("I'm done", m, Icons.Rounded.Check) { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onDone() } },
                    secondWeight = 1.3f,
                )
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("☀️ Keep screen on", keepOn, look.accent) { onKeepOn(!keepOn) }
                    Chip("🌿 Gentle check-ins", care.on, look.accent) { onCare(!care.on) }
                }
                Text(if (care.on) "One soft “time's up”, and a water-and-stretch nudge only on a long session. Never more."
                    else "No check-ins this time. The timer stays in your notifications.",
                    color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 12.dp))
            }
            }
        }
    }
}

/** FLAG_KEEP_SCREEN_ON while [on] (and only while this screen shows). */
@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) {
        val window = (view.context as? android.app.Activity)?.window
            ?: generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull()?.window
        if (on) window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

/** The big ring: the plan filling up, a glowing head, and (once it's done) a soft full ring that breathes unless kept still. */
@Composable
private fun SessionRing(clock: PlaySession.Clock, nowMs: LongState, look: SessionLook, still: Boolean, ringSize: Dp, inner: @Composable () -> Unit) {
    val accent = look.accent; val accent2 = look.accent2
    val gold = if (look.night) NightWarm.copy(alpha = 0.8f) else GoldFill
    val track = Color.White.copy(alpha = if (look.night) 0.07f else 0.11f)
    Box(Modifier.size(ringSize), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val ms = nowMs.longValue
            val frac = clock.progress(ms)
            val over = ms / 1000 >= clock.endsAt
            val sw = (ringSize.toPx() * 0.04f).coerceIn(8.dp.toPx(), 14.dp.toPx())
            val r = size.minDimension / 2 - sw * 1.8f
            val tl = Offset(center.x - r, center.y - r); val sz = Size(r * 2, r * 2)
            val breath = if (still) 0.5f else 0.5f + 0.5f * sin(ms / 1000f * 0.9f)
            // A soft halo behind the ring.
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.10f + 0.12f * (if (over) breath else 0.4f)), Color.Transparent), center, r * 1.45f), r * 1.45f)
            // Minute ticks, the passed ones lit.
            for (i in 0 until 60) {
                val ang = (-90f + i * 6f) * PI.toFloat() / 180f
                val lit = over || i / 60f <= frac
                val r1 = r + sw * 1.05f; val r2 = r1 + if (i % 5 == 0) 5.dp.toPx() else 2.5.dp.toPx()
                drawLine(if (lit) accent2.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.12f),
                    Offset(center.x + cos(ang) * r1, center.y + sin(ang) * r1), Offset(center.x + cos(ang) * r2, center.y + sin(ang) * r2), 1.2.dp.toPx(), StrokeCap.Round)
            }
            drawCircle(track, r, style = Stroke(sw))
            // The arc's gradient starts where the arc does (twelve o'clock).
            rotate(-90f) {
                val brush = Brush.sweepGradient(listOf(accent2, accent, gold, accent2), center)
                if (over) drawArc(brush, 0f, 360f, false, tl, sz, alpha = 0.55f + 0.35f * breath, style = Stroke(sw, cap = StrokeCap.Round))
                else if (frac > 0f) drawArc(brush, 0f, 360f * frac, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            }
            if (!over) {
                val head = (-90f + 360f * frac) * PI.toFloat() / 180f
                val hp = Offset(center.x + cos(head) * r, center.y + sin(head) * r)
                drawCircle(Brush.radialGradient(listOf(gold.copy(alpha = 0.7f), Color.Transparent), hp, sw * 2.4f), sw * 2.4f, hp)
                drawCircle(Color.White.copy(alpha = 0.92f), sw * 0.42f, hp)
            }
        }
        inner()
    }
}

/** Inside the ring: time left (or, once the plan is done, the time played), sized to the ring rather than the text setting. */
@Composable
private fun RingCenter(clock: PlaySession.Clock, nowS: Long, ring: Dp) {
    val big = with(LocalDensity.current) { (ring * 0.2f).toSp() }
    val small = with(LocalDensity.current) { (ring * 0.052f).coerceAtLeast(12.dp).toSp() }
    val over = clock.overtime(nowS)
    val time = PlaySession.clock(if (over) clock.elapsed(nowS) else clock.left(nowS))
    // "1:02:03" is two digits longer than "45:00": smaller, so it still fits inside the ring.
    val fs = if (time.length > 5) big * 0.7f else big
    val digits = MaterialTheme.typography.displayLarge.copy(fontSize = fs, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum", lineHeight = fs * 1.1f)
    // Read in words, to the minute ("12 minutes left of 45 min"), rather than "11:58" changing every second.
    val said = if (over) "${PlaySession.duration(clock.minutes)} done. ${PlaySession.duration((clock.elapsed(nowS) / 60).toInt().coerceAtLeast(1))} played so far"
        else "${((clock.left(nowS) + 59) / 60).let { if (it == 1L) "1 minute" else "$it minutes" }} left of ${PlaySession.duration(clock.minutes)}"
    Column(Modifier.fillMaxWidth(0.76f).clearAndSetSemantics { contentDescription = said }, horizontalAlignment = Alignment.CenterHorizontally) {
        if (over) Text("✓ ${PlaySession.duration(clock.minutes)} done", color = Green, fontSize = small, maxLines = 1, style = MaterialTheme.typography.labelLarge)
        Text(time, style = digits, color = TextMain, maxLines = 1, softWrap = false)
        Text(if (over) "played so far" else "left of ${PlaySession.duration(clock.minutes)}", color = Muted, fontSize = small, maxLines = 1)
    }
}

/** The gentle check-in card, with the easy way to say "I'm fine, leave me be" for the rest of this session. */
@Composable
private fun CareCard(care: PlaySession.Care, copy: PlaySession.Copy, look: SessionLook, onSnooze: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Color.White.copy(alpha = 0.07f)).border(1.dp, look.accent2.copy(alpha = 0.45f), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (care == PlaySession.Care.STRETCH) "💧" else "🌿", fontSize = 22.sp)
            Column(Modifier.weight(1f)) {
                Text(copy.title, color = TextMain, style = MaterialTheme.typography.titleSmall)
                Text(copy.text, color = Muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text("I'm still happily playing", color = look.accent2, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(12.dp)).semantics { role = Role.Button }.pressable(onSnooze)
                .heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 12.dp))
    }
}

/** "This session: <goal>", tap to tick it. No goal yet? One tap to set one. Ticked ones stay listed for the session. */
@Composable
private fun ThisSession(goal: Goal?, ticked: List<String>, look: SessionLook, still: Boolean, onTick: (Goal) -> Unit, onAddGoal: (String) -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(shape).background(Color.Black.copy(alpha = 0.22f)).border(1.dp, Color.White.copy(alpha = 0.10f), shape)
        .padding(horizontal = 6.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ticked.forEach { t ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("✓", color = Green, style = MaterialTheme.typography.titleSmall)
                Text(t, color = Muted, style = MaterialTheme.typography.bodyMedium, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (goal != null) key(goal.id) {
            var ticking by remember { mutableStateOf(false) }
            val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).semantics(mergeDescendants = true) {
                role = Role.Checkbox; stateDescription = if (ticking) "Done" else "Not done"; contentDescription = "This session: ${goal.text}"
            }.pressable { if (!ticking) { ticking = true; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) } }.heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TickRing(ticking, look, still) { onTick(goal) }
                Column(Modifier.weight(1f)) {
                    Text("THIS SESSION", color = look.accent2, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.2.sp)
                    Text(goal.text, color = TextMain, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        } else if (adding) {
            QuickField("A boss, a secret, a place to find…", "Set it", look, onCancel = { adding = false }) { t -> adding = false; onAddGoal(t) }
        } else {
            Text(if (ticked.isEmpty()) "🎯  Want a goal for this session?" else "🎯  Another goal?", color = Muted, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).semantics { role = Role.Button }.pressable { adding = true }
                    .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 14.dp))
        }
    }
}

/** The tick: a ring that fills and draws its check, then reports it landed (at once when kept still). */
@Composable
private fun TickRing(done: Boolean, look: SessionLook, still: Boolean, onLanded: () -> Unit) {
    val k = remember { Animatable(0f) }
    val landed by rememberUpdatedState(onLanded)
    LaunchedEffect(done) {
        if (!done) return@LaunchedEffect
        if (still) k.snapTo(1f) else k.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        landed()
    }
    val ring = look.accent2
    Canvas(Modifier.size(30.dp)) {
        val v = k.value
        val r = size.minDimension / 2 - 1.5.dp.toPx()
        drawCircle(ring.copy(alpha = 0.8f), r, style = Stroke(2.dp.toPx()))
        if (v > 0f) {
            drawCircle(GreenFill.copy(alpha = v), r)
            val path = Path().apply {
                moveTo(size.width * 0.28f, size.height * 0.52f); lineTo(size.width * 0.44f, size.height * 0.67f); lineTo(size.width * 0.73f, size.height * 0.36f)
            }
            val m = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
            val part = Path(); m.getSegment(0f, m.length * v, part, true)
            drawPath(part, Color.White, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** "💭 Jot something": a thought kept without leaving the session, as a note on the game or as a goal. */
@Composable
private fun Jot(look: SessionLook, onJot: (String, Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    if (!open) {
        Text("💭  Jot something", color = TextMain, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f)).semantics { role = Role.Button }
                .pressable { open = true }.heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 14.dp))
        return
    }
    var text by remember { mutableStateOf("") }
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Color.Black.copy(alpha = 0.22f)).border(1.dp, Color.White.copy(alpha = 0.10f), shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("💭 Jot something", color = TextMain, style = MaterialTheme.typography.labelLarge)
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        OutlinedTextField(text, { text = it.take(400) }, Modifier.fillMaxWidth().focusRequester(focus), maxLines = 4,
            placeholder = { Text("A thought, a spot to come back to, a name…", color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            shape = RoundedCornerShape(14.dp), colors = sessionFieldColors(look))
        val ok = text.isNotBlank()
        ButtonPair(
            { m -> Text("Save as note", color = if (ok) look.accent2 else Muted, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                modifier = m.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).semantics { role = Role.Button; if (!ok) disabled() }
                    .pressable { if (ok) { onJot(text.trim(), false); text = ""; open = false } }.heightIn(min = 48.dp).padding(12.dp)) },
            { m -> Text("Make it a goal", color = if (ok) look.accent2 else Muted, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                modifier = m.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).semantics { role = Role.Button; if (!ok) disabled() }
                    .pressable { if (ok) { onJot(text.trim(), true); text = ""; open = false } }.heightIn(min = 48.dp).padding(12.dp)) },
        )
        Text("Close", color = Muted, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(10.dp)).semantics { role = Role.Button }.pressable { open = false }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 14.dp))
    }
}

@Composable
private fun QuickField(hint: String, action: String, look: SessionLook, onCancel: () -> Unit, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun done() { Goals.clean(text)?.let(onDone) }
    OutlinedTextField(text, { text = it.take(Goals.MAX_TEXT) }, Modifier.fillMaxWidth().padding(4.dp).focusRequester(focus), singleLine = true,
        placeholder = { Text(hint, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = { Text(if (text.isBlank()) "Cancel" else action, color = look.accent2, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).semantics { role = Role.Button }.pressable { if (text.isBlank()) onCancel() else done() }
                .padding(horizontal = 12.dp, vertical = 10.dp)) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { done() }),
        shape = RoundedCornerShape(14.dp), colors = sessionFieldColors(look))
}

@Composable
private fun sessionFieldColors(look: SessionLook) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedContainerColor = Color.Black.copy(alpha = 0.25f),
    unfocusedContainerColor = Color.Black.copy(alpha = 0.2f), focusedBorderColor = look.accent2, unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
    cursorColor = look.accent2)

/**
 * Asked once, the first time you start a session (Android 13+): why the app would like to show notifications, before
 * the system asks. "Skip for now" starts the session all the same.
 */
@Composable
internal fun NotifyAsk(onYes: () -> Unit, onNo: () -> Unit) {
    val p = LocalPalette.current
    AlertDialog(onNo, containerColor = p.surface,
        title = { Text("A quiet timer in your notifications?", color = TextMain) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("So you can put the phone down and play. Your session's time sits in the notification shade, with +15 min and “I’m done” right there.",
                    color = Muted, style = MaterialTheme.typography.bodyMedium)
                Text("When your time's up you'll get one soft note, and a water-and-stretch nudge only if a session runs very long. Nothing else, and you can turn them off.",
                    color = Muted, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onYes) { Text("Sounds good", color = p.accent2) } },
        dismissButton = { TextButton(onNo) { Text("Skip for now", color = Muted) } })
}

// ------------------------------------------------------------------ after the session

/** What the summary line says, read once off the main thread. */
private class AfterInfo(val summary: String, val xp: Int)

/**
 * The end of a session, in the session's own look: a tiny summary ("45 min of Hades · ticked ‘Beat the Hydra’ · +60 XP"),
 * the card you earned, how you feel (tap to collect), where you left off, and "Anything to remember for next time?".
 * Leaving without collecting still collects (quietly): a session you finished is never lost.
 */
@Composable
internal fun SessionAfter(state: AppState, g: GameView, sid: Long, clock: PlaySession.Clock, endedAt: Long) = ForceDark {
    val still = LocalMotion.current != MotionLevel.Full
    val night = SessionNav.night ?: remember { LocalTime.now().let { PlaySession.night(it.hour * 60 + it.minute) } }
    val look = rememberSessionLook(state, g, night, still)
    var note by remember { mutableStateOf("") }
    var claimed by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<Int?>(null) }
    var cardNew by remember { mutableStateOf<Boolean?>(null) }
    var newAch by remember { mutableStateOf<List<com.emotionalleaves.gamelibrary.data.Achievement>>(emptyList()) }
    var newAchXp by remember { mutableStateOf(0) }
    val info by rememberIO(sid, null as AfterInfo?) {
        val db = state.repo.db
        val ticked = state.repo.goals.forGame(g.appid).filter { (it.doneAt ?: -1L) in clock.startedAt..(endedAt + 5) }
            .sortedBy { it.doneAt }.map { it.text }
        val earned = db.long("SELECT COALESCE(SUM(amount),0) FROM xp_events WHERE appid=? AND at>=?", g.appid, clock.startedAt).toInt()
        val xp = earned + Gamify.XP.getValue("session_done")
        AfterInfo(PlaySession.summary(PlaySession.played(clock, endedAt), g.name, ticked, xp), xp)
    }
    LaunchedEffect(Unit) {
        state.confetti.burst(if (still) 30 else 90); state.sfx.play("chime")
        cardNew = withContext(Dispatchers.IO) { state.repo.sessionCard(g.appid, sid) }
    }
    // Did you earn any achievements while you played? Steam usually knows within seconds.
    // Runs in the app's scope, so leaving straight away doesn't lose the news (it arrives as a toast instead).
    var left by remember { mutableStateOf(false) }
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
        val n = note
        state.scope.launch {
            val lucky = withContext(Dispatchers.IO) {
                state.repo.db.exec("UPDATE sessions SET mood_after=?, ended_at=?, note=? WHERE id=?", mood, endedAt, n.trim().take(200).ifEmpty { null }, sid)
                if (mood != null) { state.repo.progress.log("mood", g.appid); state.repo.progress.award("mood", "mood:$sid:after", appid = g.appid, label = "Mood check-in") }
                if (kotlin.random.Random.nextDouble() < Gamify.LUCKY_CHANCE) state.repo.progress.award("lucky", "lucky:$sid", appid = g.appid, label = "🍀 Lucky bonus") else 0
            }
            state.record("session_done", g.appid, "session:$sid:done", label = "Played ${g.name}", bonus = if (lucky > 0) "🍀 Lucky!" to lucky else null)
            then()
        }
    }
    // Leaving any other way (back) still collects, quietly.
    val completeNow by rememberUpdatedState({ complete(null) {} })
    DisposableEffect(Unit) { onDispose { if (!claimed) completeNow() } }

    Box(Modifier.fillMaxSize()) {
        SessionBackdrop(g, look, null)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val enter = remember { Animatable(if (still) 1f else 0f) }
            LaunchedEffect(Unit) { if (!still) enter.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 180f)) }
            val glow = look.accent
            Box(Modifier.fillMaxWidth().height(210.dp).drawBehind {
                // A soft glow in the game's colour behind the card (no hard-edged rays: this is the calm end of a session).
                drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.35f), Color.Transparent), center, size.minDimension * 0.75f), size.minDimension * 0.75f)
            }, contentAlignment = Alignment.Center) {
                Box(Modifier.graphicsLayer { scaleX = enter.value; scaleY = enter.value; rotationZ = (1f - enter.value) * -20f }) { GameCard(g, width = 130.dp) }
            }
            Text(when (cardNew) { true -> "New card for your binder!"; false -> "+1 copy of this card"; null -> " " }, color = Gold, style = MaterialTheme.typography.labelLarge)
            Text("Nice session ✨", style = MaterialTheme.typography.headlineMedium, color = TextMain, textAlign = TextAlign.Center)
            // The tiny summary.
            Text(info?.summary ?: " ", color = TextMain, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f)).border(1.dp, look.accent2.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp).semantics { contentDescription = "Summary: ${info?.summary.orEmpty()}" })
            Text(remember { Logic.CELEBRATIONS.random() }, color = Muted, textAlign = TextAlign.Center)
            val petName by rememberIO(Unit, null as String?) { state.repo.db.str("pet_name").takeIf { it.isNotEmpty() && !state.repo.db.bool("pet_hidden") } }
            petName?.let { name -> PetLine(state, name) }
            if (newAch.isNotEmpty()) Glass(padding = 12.dp, glow = Gold) {
                Text("🏅 You earned ${newAch.size} achievement${if (newAch.size > 1) "s" else ""} this session!" + if (newAchXp > 0) " +$newAchXp XP" else "", color = Gold, style = MaterialTheme.typography.titleSmall)
                newAch.take(4).forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        coil3.compose.AsyncImage(a.icon, a.name, Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            if (a.pct >= 0f) Text(when {
                                a.pct < 0.1f -> "💎 Fewer than 0.1% of players have this"
                                a.pct < 10f -> "💎 Only ${"%.1f".format(a.pct)}% of players have this"
                                else -> "${a.pct.roundToInt()}% of players have this"
                            },
                                color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            Glass(padding = 12.dp, color = Color.Black.copy(alpha = 0.25f)) {
                Text("How do you feel now? Tap to collect (+5 XP)", color = Muted, style = MaterialTheme.typography.bodySmall)
                // Five equal places, so all five faces fit on a narrow phone or with large text. The one you tap lights up
                // (the others fade) with a firm tap in the hand, so the answer is seen before the screen closes.
                val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                Row(Modifier.fillMaxWidth()) {
                    Logic.MOOD_FACES.forEachIndexed { i, f ->
                        val picked = chosen == i + 1
                        Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                            .background(if (picked) look.accent2.copy(alpha = 0.30f) else Color.Transparent)
                            .graphicsLayer { alpha = if (chosen != null && !picked) 0.4f else 1f }
                            .semantics { contentDescription = "Felt ${MOOD_WORDS[i]}"; role = Role.Button; selected = picked }
                            .pressable {
                                if (claimed) return@pressable
                                chosen = i + 1; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                complete(i + 1) { state.pop() }
                            }, contentAlignment = Alignment.Center) { Text(f, fontSize = 30.sp, maxLines = 1, softWrap = false) }
                    }
                }
            }
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), placeholder = { Text("Where did you leave off? (optional)", color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true, shape = RoundedCornerShape(14.dp), colors = sessionFieldColors(look))
            GoalCheckIn(state, g.appid)
            MemoryCheckIn(state, g.appid)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                XpPill(Gamify.XP.getValue("session_done")); Text("+🃏 card pack", color = TextMain, modifier = Modifier.semantics { contentDescription = "and a card pack" })
            }
            ButtonPair(
                { m -> SoftButton("Keep playing", m) { complete(null) { state.launchGame(g.appid); state.pop() } } },
                { m -> PrimaryButton("Collect", m) { complete(null) { state.pop() } } },
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Your companion is thrilled too. */
@Composable
private fun PetLine(state: AppState, name: String) {
    val P = com.emotionalleaves.gamelibrary.domain.Pet
    val pet by rememberIO(name, null as Triple<Int, Int, String>?) {
        Triple(state.repo.progress.level().level, state.repo.db.int("pet_hue", 0).coerceIn(0, P.HUES.lastIndex), state.repo.db.str("pet_form").ifEmpty { P.CLASSIC })
    }
    val (lvl, hue, form) = pet ?: return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PetCreature(P.stage(lvl), P.HUES[hue], com.emotionalleaves.gamelibrary.domain.Pet.Mood.Happy, lvl, Modifier.size(56.dp), form = form)
        Text(if (P.stage(lvl) == 0) "Your egg wobbled happily!" else "$name is wide awake and happy!", color = TextMain, style = MaterialTheme.typography.bodyMedium)
    }
}
