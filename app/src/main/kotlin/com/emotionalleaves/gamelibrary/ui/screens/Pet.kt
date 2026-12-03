package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.TextMain
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.Pet
import com.emotionalleaves.gamelibrary.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The companion's card on Today: tap to pat it, long-press to rename it or change its colour. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PetCard(state: AppState, pet: Repo.PetState) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf(false) }
    // A pat gets a little reaction for a few seconds, then the bubble goes back to the day's line.
    var reaction by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reaction) { if (reaction != null) { kotlinx.coroutines.delay(3500); reaction = null } }
    val said = reaction ?: pet.line
    val color = Color.hsv(pet.hue, 0.42f, 0.96f)
    // A companion that was already grown before forms existed finds its style on the next visit: say so, once.
    LaunchedEffect(pet.form) {
        if (pet.stage >= Pet.FORM_STAGE && withContext(Dispatchers.IO) { state.repo.takePetFormNews() })
            state.celebrations += Celebration.PetGrew(pet.name, pet.hue, pet.stage, pet.level, pet.form, found = true, grew = false)
    }
    Glass(padding = 12.dp, glow = color.copy(alpha = 0.5f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PetCreature(pet.stage, pet.hue, pet.mood, pet.level, Modifier.size(112.dp), hat = pet.hat, form = pet.form,
                onPat = {
                    scope.launch {
                        state.sfx.play("sparkle", 0.3f)
                        val r = withContext(Dispatchers.IO) { state.repo.patPet() }
                        reaction = listOf("Hehe ♥", "Again!", "*purr*", "That's the spot.", "♥♥♥").filter { it != reaction }.random()
                        state.reward(r)
                    }
                },
                onLongPress = { renaming = true })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(pet.name, style = MaterialTheme.typography.titleMedium, color = TextMain, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Text(Pet.STAGES[pet.stage] + (if (pet.stage >= Pet.FORM_STAGE && pet.form != Pet.CLASSIC) " · ${Pet.form(pet.form).name}" else ""), color = com.emotionalleaves.gamelibrary.ui.readable(color), style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 2.dp))
                }
                // Speech bubble.
                Box(Modifier.clip(RoundedCornerShape(topStart = 4.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 14.dp))
                    .background(TextMain.copy(alpha = 0.08f)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    androidx.compose.animation.AnimatedContent(said, label = "said") { Text(it, color = TextMain, style = MaterialTheme.typography.bodyMedium) }
                }
                val next = Pet.toNextStage(pet.level)
                Text(
                    (if (next != null) "Grows into a ${Pet.STAGES[pet.stage + 1]}${if (pet.stage + 1 == Pet.FORM_STAGE) " (and finds its style)" else ""} in $next level${if (next > 1) "s" else ""}" else "Fully grown ✨") +
                        if (!pet.pettedToday) " · tap for a pat" else "",
                    color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                // Two small pills instead of two long links (they wrap onto a second line when the text is large).
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp)) {
                    if (pet.stage > 0) PetPill("🌟 Star Catch") { state.push(Screen.StarCatch) }
                    PetPill("🏠 Their room") { state.push(Screen.Room) }
                }
            }
        }
    }
    if (renaming) RenamePetDialog(pet, onDismiss = { renaming = false }) { name, hue, hat, form ->
        renaming = false
        scope.launch(Dispatchers.IO) { state.repo.renamePet(name, hue, hat, form) }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RenamePetDialog(pet: Repo.PetState, onDismiss: () -> Unit, onSave: (String, Int, String, String?) -> Unit) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf(pet.name) }
    var hue by remember { mutableIntStateOf(Pet.HUES.indexOf(pet.hue).coerceAtLeast(0)) }
    var hat by remember { mutableStateOf(pet.hat) }
    var form by remember { mutableStateOf(pet.form) }
    val today = remember { java.time.LocalDate.now() }
    AlertDialog(onDismiss, containerColor = p.surface,
        title = { Text("Your companion", color = TextMain) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PetCreature(pet.stage, Pet.HUES[hue], Pet.Mood.Happy, pet.level, Modifier.size(96.dp), hat = hat, form = form, bounceKey = form.hashCode())
                OutlinedTextField(name, { name = it.take(16) }, singleLine = true, label = { Text("Name") },
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pet.HUES.forEachIndexed { i, h ->
                        Box(Modifier.size(30.dp).clip(CircleShape).background(Color.hsv(h, 0.42f, 0.96f))
                            .then(if (i == hue) Modifier.border(2.5.dp, TextMain, CircleShape) else Modifier)
                            .semantics { contentDescription = "Colour ${i + 1}"; selected = i == hue }
                            .pressable { hue = i }, contentAlignment = Alignment.Center) { if (i == hue) Text("✓", color = Color.Black.copy(alpha = 0.6f)) }
                    }
                }
                if (pet.stage >= Pet.FORM_STAGE) {
                    FormPicker(pet.earnedForms, form) { form = it }
                }
                if (pet.stage > 0) {
                    Text("Something to wear", color = Muted, style = MaterialTheme.typography.labelMedium)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pet.HATS.filter { !it.journey || it.id in pet.ownedHats }.forEach { h ->
                            val open = Pet.hatUnlocked(h, pet.level, today, pet.ownedHats)
                            Column(Modifier.clip(RoundedCornerShape(12.dp)).background(if (h.id == hat) p.accent.copy(alpha = 0.35f) else TextMain.copy(alpha = 0.06f))
                                .then(if (open) Modifier.pressable { hat = h.id } else Modifier).padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (open) h.emoji else "🔒", fontSize = 20.sp)
                                Text(if (open) h.name else if (h.month != 0) "In season" else "Level ${h.level}", color = if (open) TextMain else Muted,
                                    style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ onSave(name, hue, hat, form.takeIf { it != pet.form }) }) { Text("Save", color = p.accent2) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = Muted) } })
}

internal val SIDES = floatArrayOf(-1f, 1f)
private val SPECKLES = floatArrayOf(0.3f, 0.3f, 0.62f, 0.42f, 0.42f, 0.62f, 0.7f, 0.7f, 0.25f, 0.75f)
/**
 * One path reused for every shape, so a creature redrawing 60 times a second doesn't churn out garbage. Safe because
 * drawing happens on the main thread and each shape is drawn (and recorded) before the path is reset for the next.
 */
private val scratchPath = ThreadLocal<Path>()   // one per thread: the widget renders off the main thread
internal fun scratch(): Path = scratchPath.get() ?: Path().also { scratchPath.set(it) }

internal class Heart(val born: Float, val dx: Float, val size: Float)

/**
 * The creature itself, drawn by hand so it can breathe, blink, look at your finger, bounce when patted and
 * grow ears, wings and a crown as you level up. All motion is read inside draw, so only this canvas redraws.
 */
@Composable
fun PetCreature(stage: Int, hue: Float, mood: Pet.Mood, level: Int, modifier: Modifier = Modifier,
                onPat: (() -> Unit)? = null, onLongPress: (() -> Unit)? = null, hat: String = "none",
                /** Change this to make it hop, e.g. when something good happens nearby. */
                bounceKey: Int = 0,
                /** Its look from Fluff on (Pet.FORMS id). */
                form: String = Pet.CLASSIC) {
    val calm = LocalCalm.current
    // Idle motion (breathing, blinking) runs on the app's shared ambient clock: ~30 fps, in step with the rest of the
    // idle decoration (one redraw for all of it), and still while you scroll. Calm visuals: its own ~12 fps.
    val ambient = com.emotionalleaves.gamelibrary.ui.rememberAmbient()
    val own = remember { mutableFloatStateOf(0f) }
    val clock = if (calm) own else ambient.seconds
    LaunchedEffect(calm) {
        if (!calm || com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("ambient")) return@LaunchedEffect
        val step = 80L
        val clock = own
        var last = -1000L
        val t0 = withInfiniteAnimationFrameMillis { it }
        while (true) withInfiniteAnimationFrameMillis { if (it - last >= step) { last = it; clock.floatValue = (it - t0) / 1000f } }
    }
    val bounce = remember { Animatable(0f) }
    LaunchedEffect(bounceKey) { if (bounceKey != 0) { bounce.snapTo(0.8f); bounce.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = 300f)) } }
    val hearts = remember { ArrayList<Heart>() }   // plain list: the canvas redraws every frame anyway
    var look by remember { mutableStateOf(Offset.Zero) }   // -1..1 in each axis
    var awake by remember { mutableFloatStateOf(-10f) }      // a pat briefly wakes a sleepy pet
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val patNow by rememberUpdatedState(onPat)
    val longNow by rememberUpdatedState(onLongPress)
    val input = if (onPat == null && onLongPress == null) Modifier else Modifier.pointerInput(Unit) {
        detectTapGestures(
            onTap = { pos ->
                look = Offset((pos.x / size.width - 0.5f) * 2f, (pos.y / size.height - 0.5f) * 2f)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val t = clock.floatValue
                awake = t
                if (hearts.size < 12) repeat(3) { hearts += Heart(t + it * 0.08f, (Math.random().toFloat() - 0.5f) * 0.7f, 0.7f + Math.random().toFloat() * 0.5f) }
                scope.launch { bounce.snapTo(1f); bounce.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = 260f)) }
                patNow?.invoke()
            },
            onLongPress = { longNow?.invoke() })
    }
    Canvas(modifier.then(input)) {
        val t = clock.floatValue
        for (i in hearts.indices.reversed()) if (t - hearts[i].born > 1.6f) hearts.removeAt(i)
        drawPet(stage, hue, mood, level, t, look, bounce.value, awake, hearts, hat, form)
    }
}

/** Draws the creature at time [t] (seconds). Shared by the app and the home-screen widget. */
internal fun DrawScope.drawPet(stage: Int, hue: Float, mood: Pet.Mood, level: Int, t: Float, look: Offset = Offset.Zero, b: Float = 0f,
                               awake: Float = -10f, hearts: List<Heart> = emptyList(), hat: String = "none", form: String = Pet.CLASSIC) {
    val body = Color.hsv(hue, 0.42f, 0.96f)
    val shade = Color.hsv(hue, 0.55f, 0.72f)
    val light = Color.hsv(hue, 0.18f, 1f)
    val w = size.width; val h = size.height
    val sleepy = mood == Pet.Mood.Sleepy && t - awake > 4f
    // Idle hop: the happy pet does a little hop every few seconds.
    val hopPhase = (t % 3.2f) / 3.2f
    val hop = if (mood == Pet.Mood.Happy && stage > 0 && hopPhase < 0.12f) sin(hopPhase / 0.12f * PI.toFloat()) else 0f
    val lift = (hop * 0.08f + b * 0.12f) * h
    val breath = sin(t * (if (sleepy) 1.2f else 2.2f)) * 0.025f
    // Shadow
    val shW = w * (0.55f - (lift / h) * 0.8f)
    drawOval(Color.Black.copy(alpha = 0.25f), Offset(w / 2 - shW / 2, h * 0.86f), Size(shW, h * 0.07f))

    if (stage == 0) { drawEgg(t, level, body, shade, light, b); drawHearts(hearts, t); return }

    // Forms only show from Fluff on (the Sprout is still finding itself).
    val fm = if (stage >= Pet.FORM_STAGE) form else Pet.CLASSIC
    val bw = w * 0.62f; val bh = h * 0.56f
    val formUp = formLift(fm, t) * bh
    val cx = w / 2; val baseY = h * 0.88f - lift - formUp
    val sy = 1f + breath - b * 0.12f; val sx = 1f - breath + b * 0.1f
    // Starling aura
    if (stage >= 4) for (i in 0 until 5) {
        val a = t * 0.9f + i * (2 * PI.toFloat() / 5)
        val r = w * 0.42f
        val sp = Offset(cx + cos(a) * r, baseY - bh * 0.55f + sin(a) * r * 0.45f)
        drawStar(sp, w * 0.035f * (0.7f + 0.3f * sin(t * 4 + i)), Color(0xFFFFE08A).copy(alpha = 0.85f))
    }
    // Wings (behind the body), flapping.
    if (stage >= 3) {
        val flap = sin(t * (if (sleepy) 1.5f else 7f)) * 18f
        for (side in SIDES) {
            rotate(side * (20f + flap), Offset(cx + side * bw * 0.42f, baseY - bh * 0.6f)) {
                drawOval(light.copy(alpha = 0.9f), Offset(cx + side * bw * 0.42f - (if (side < 0) bw * 0.38f else 0f), baseY - bh * 0.78f), Size(bw * 0.38f, bh * 0.3f))
            }
        }
    }
    scale(sx, sy, Offset(cx, baseY)) {
        if (fm != Pet.CLASSIC) drawFormBack(fm, stage, cx, baseY, bw, bh, t, formUp, body, shade, light)
        // Ears
        if (stage >= 2 && !drawFormEars(fm, cx, baseY, bw, bh, t, body, shade, light)) for (side in SIDES) {
            val ear = scratch().apply { reset();
                val ex = cx + side * bw * 0.3f; val ey = baseY - bh * 0.9f
                val wig = sin(t * 3f + side) * bw * 0.02f
                moveTo(ex - bw * 0.13f, ey + bh * 0.1f); quadraticTo(ex + side * bw * 0.05f + wig, ey - bh * 0.55f, ex + bw * 0.13f, ey + bh * 0.1f); close()
            }
            drawPath(ear, body); drawPath(ear, shade.copy(alpha = 0.35f), style = Stroke(1.dp.toPx()))
        }
        // Body: a soft rounded blob, flatter at the bottom.
        drawRoundRect(Brush.verticalGradient(listOf(light, body, shade), baseY - bh, baseY), Offset(cx - bw / 2, baseY - bh), Size(bw, bh),
            CornerRadius(bw * 0.48f, bh * 0.55f))
        // Belly
        drawOval(light.copy(alpha = 0.55f), Offset(cx - bw * 0.25f, baseY - bh * 0.45f), Size(bw * 0.5f, bh * 0.38f))
        if (fm != Pet.CLASSIC) drawFormBody(fm, stage, cx, baseY, bw, bh, t, body, shade, light, hat)
        // Little feet
        for (side in SIDES) drawOval(shade, Offset(cx + side * bw * 0.22f - bw * 0.1f, baseY - bh * 0.06f), Size(bw * 0.2f, bh * 0.1f))
        // Face
        val eyeY = baseY - bh * 0.62f
        val eyeDx = bw * 0.19f
        val er = bw * 0.085f
        val blinkPhase = (t % 3.7f)
        val blink = if (blinkPhase > 3.56f) 0.1f else 1f
        val pupil = Offset(look.x.coerceIn(-1f, 1f) * er * 0.35f, look.y.coerceIn(-1f, 1f) * er * 0.3f)
        for (side in SIDES) {
            val ec = Offset(cx + side * eyeDx, eyeY)
            when {
                sleepy -> drawArc(Color(0xFF2A2238), 0f, 180f, false, Offset(ec.x - er, ec.y - er * 0.5f), Size(er * 2, er), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                mood == Pet.Mood.Happy && b < 0.3f && blinkPhase in 1.8f..2.6f ->
                    drawArc(Color(0xFF2A2238), 180f, 180f, false, Offset(ec.x - er, ec.y - er * 0.3f), Size(er * 2, er * 1.4f), style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
                else -> {
                    drawOval(Color(0xFF2A2238), Offset(ec.x - er + pupil.x, ec.y - er * 1.2f * blink + pupil.y), Size(er * 2, er * 2.4f * blink))
                    if (blink > 0.5f) {
                        drawCircle(Color.White, er * 0.38f, Offset(ec.x - er * 0.3f + pupil.x, ec.y - er * 0.5f + pupil.y))
                        drawCircle(Color.White.copy(alpha = 0.7f), er * 0.18f, Offset(ec.x + er * 0.35f + pupil.x, ec.y + er * 0.4f + pupil.y))
                    }
                }
            }
            // Blush
            if (!sleepy) drawOval(Color(0xFFFF7FA8).copy(alpha = if (mood == Pet.Mood.Happy || b > 0.1f) 0.45f else 0.22f),
                Offset(ec.x + side * er * 0.6f - er, ec.y + er * 1.4f), Size(er * 2f, er * 0.9f))
        }
        // Mouth
        val my = eyeY + er * 2.1f
        when {
            sleepy -> drawCircle(Color(0xFF2A2238), er * 0.35f, Offset(cx, my + er * 0.2f))
            mood == Pet.Mood.Happy || b > 0.1f -> {
                val m = scratch().apply { reset(); moveTo(cx - er * 0.9f, my); quadraticTo(cx, my + er * 1.6f, cx + er * 0.9f, my); close() }
                drawPath(m, Color(0xFF2A2238)); drawOval(Color(0xFFFF7F9E), Offset(cx - er * 0.45f, my + er * 0.45f), Size(er * 0.9f, er * 0.45f))
            }
            else -> drawArc(Color(0xFF2A2238), 20f, 140f, false, Offset(cx - er * 0.7f, my - er * 0.6f), Size(er * 1.4f, er * 1.1f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
        if (fm != Pet.CLASSIC) drawFormFront(fm, stage, cx, baseY, bw, bh, t, eyeY, eyeDx, er, sleepy, hat)
        if (hat != "none") drawHat(hat, cx, baseY - bh, bw, bh, t)
        // Crown (only when it isn't wearing something else)
        if (stage >= 4 && hat == "none") {
            val cy = baseY - bh * 1.0f
            val crown = scratch().apply { reset();
                moveTo(cx - bw * 0.16f, cy + bh * 0.08f); lineTo(cx - bw * 0.18f, cy - bh * 0.08f); lineTo(cx - bw * 0.08f, cy)
                lineTo(cx, cy - bh * 0.13f); lineTo(cx + bw * 0.08f, cy); lineTo(cx + bw * 0.18f, cy - bh * 0.08f); lineTo(cx + bw * 0.16f, cy + bh * 0.08f); close()
            }
            drawPath(crown, Color(0xFFFFC94A)); drawCircle(Color(0xFFFF6B9A), bw * 0.025f, Offset(cx, cy + bh * 0.01f))
        }
    }
    // Sleepy Zs drift up.
    if (sleepy) for (i in 0 until 3) {
        val ph = ((t * 0.35f + i / 3f) % 1f)
        drawZ(Offset(cx + bw * 0.35f + ph * w * 0.12f, baseY - bh - ph * h * 0.3f), w * (0.04f + ph * 0.04f), Color.White.copy(alpha = (1f - ph) * 0.8f))
    }
    drawHearts(hearts, t)
}

private fun DrawScope.drawEgg(t: Float, level: Int, body: Color, shade: Color, light: Color, b: Float) {
    val w = size.width; val h = size.height
    // Wobbles more often as hatching gets closer (level 1 → 2).
    val period = if (level >= 2) 1.6f else 3f
    val ph = t % period
    val wob = if (ph < 0.6f) sin(ph / 0.6f * PI.toFloat() * 3) * 7f * (1f - ph / 0.6f) else 0f
    rotate(wob + b * 12f, Offset(w / 2, h * 0.88f)) {
        val ew = w * 0.5f; val eh = h * 0.66f
        val tl = Offset(w / 2 - ew / 2, h * 0.88f - eh)
        drawOval(Brush.verticalGradient(listOf(light, body, shade), tl.y, tl.y + eh), tl, Size(ew, eh))
        // Speckles
        for (i in SPECKLES.indices step 2) drawCircle(shade.copy(alpha = 0.5f), ew * 0.06f, Offset(tl.x + ew * SPECKLES[i], tl.y + eh * SPECKLES[i + 1]))
        drawOval(Color.White.copy(alpha = 0.35f), Offset(tl.x + ew * 0.2f, tl.y + eh * 0.12f), Size(ew * 0.2f, eh * 0.18f))
        // A crack appears at level 2.
        if (level >= 2) {
            val c = scratch().apply { reset();
                val y = tl.y + eh * 0.42f
                moveTo(tl.x + ew * 0.12f, y); lineTo(tl.x + ew * 0.3f, y + eh * 0.06f); lineTo(tl.x + ew * 0.45f, y - eh * 0.04f)
                lineTo(tl.x + ew * 0.6f, y + eh * 0.05f); lineTo(tl.x + ew * 0.78f, y - eh * 0.02f)
            }
            drawPath(c, Color(0xFF2A2238).copy(alpha = 0.7f), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

private fun DrawScope.drawHearts(hearts: List<Heart>, t: Float) {
    hearts.forEach { hh ->
        val age = (t - hh.born).coerceAtLeast(0f) / 1.6f
        if (age <= 0f || age >= 1f) return@forEach
        val pos = Offset(size.width * (0.5f + hh.dx * 0.6f + sin(age * 8f) * 0.03f), size.height * (0.45f - age * 0.45f))
        val s = size.width * 0.06f * hh.size * (0.6f + age * 0.6f)
        val path = scratch().apply { reset();
            moveTo(pos.x, pos.y + s * 0.9f)
            cubicTo(pos.x - s * 1.4f, pos.y - s * 0.1f, pos.x - s * 0.6f, pos.y - s * 1.1f, pos.x, pos.y - s * 0.35f)
            cubicTo(pos.x + s * 0.6f, pos.y - s * 1.1f, pos.x + s * 1.4f, pos.y - s * 0.1f, pos.x, pos.y + s * 0.9f)
        }
        drawPath(path, Color(0xFFFF5C8A).copy(alpha = (1f - age).coerceIn(0f, 1f)))
    }
}

private fun DrawScope.drawStar(c: Offset, r: Float, color: Color) {
    val path = scratch().apply { reset() }
    for (i in 0 until 8) {
        val a = i * PI.toFloat() / 4 - PI.toFloat() / 2
        val rr = if (i % 2 == 0) r else r * 0.4f
        val pt = Offset(c.x + cos(a) * rr, c.y + sin(a) * rr)
        if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
    }
    path.close(); drawPath(path, color)
}

private fun DrawScope.drawZ(at: Offset, s: Float, color: Color) {
    val path = scratch().apply { reset(); moveTo(at.x, at.y); lineTo(at.x + s, at.y); lineTo(at.x, at.y + s); lineTo(at.x + s, at.y + s) }
    drawPath(path, color, style = Stroke(s * 0.18f, cap = StrokeCap.Round))
}


/** Hats sit on top of the head; (cx, top) is the top-centre of the body. */
private fun DrawScope.drawHat(hat: String, cx: Float, top: Float, bw: Float, bh: Float, t: Float) {
    val ink = Color(0xFF2A2238)
    when (hat) {
        "party" -> {
            val p = scratch().apply { reset(); moveTo(cx - bw * 0.17f, top + bh * 0.06f); lineTo(cx + bw * 0.02f, top - bh * 0.42f); lineTo(cx + bw * 0.19f, top + bh * 0.06f); close() }
            drawPath(p, Color(0xFFFF6FAE))
            for (k in 1..3) { val y = top + bh * 0.06f - k * bh * 0.12f; val half = bw * 0.18f * (1f - k * 0.27f)
                drawLine(Color(0xFFFFE066), Offset(cx + bw * 0.01f - half, y), Offset(cx + bw * 0.01f + half, y), bw * 0.03f) }
            drawCircle(Color(0xFFFFE066), bw * 0.06f, Offset(cx + bw * 0.02f, top - bh * 0.44f))
        }
        "santa" -> {
            val sway = sin(t * 2f) * bw * 0.03f
            val p = scratch().apply { reset(); moveTo(cx - bw * 0.3f, top + bh * 0.08f); quadraticTo(cx - bw * 0.05f, top - bh * 0.5f, cx + bw * 0.32f + sway, top - bh * 0.18f)
                lineTo(cx + bw * 0.3f, top + bh * 0.08f); close() }
            drawPath(p, Color(0xFFE53950))
            drawRoundRect(Color.White, Offset(cx - bw * 0.34f, top + bh * 0.0f), androidx.compose.ui.geometry.Size(bw * 0.68f, bh * 0.13f), CornerRadius(bh * 0.07f))
            drawCircle(Color.White, bw * 0.07f, Offset(cx + bw * 0.33f + sway, top - bh * 0.18f))
        }
        "beanie" -> {
            drawArc(Color(0xFF4FB3BF), 180f, 180f, true, Offset(cx - bw * 0.33f, top - bh * 0.22f), androidx.compose.ui.geometry.Size(bw * 0.66f, bh * 0.5f))
            drawRoundRect(Color(0xFF2E8C99), Offset(cx - bw * 0.35f, top - bh * 0.02f), androidx.compose.ui.geometry.Size(bw * 0.7f, bh * 0.13f), CornerRadius(bh * 0.06f))
            for (k in -2..2) drawLine(Color(0xFF3FA2AE), Offset(cx + k * bw * 0.1f, top - bh * 0.17f), Offset(cx + k * bw * 0.1f, top - bh * 0.03f), bw * 0.015f)
            drawCircle(Color(0xFFF5F0E6), bw * 0.07f, Offset(cx, top - bh * 0.24f))
        }
        "wizard" -> {
            drawOval(Color(0xFF3B3F9E), Offset(cx - bw * 0.36f, top - bh * 0.02f), androidx.compose.ui.geometry.Size(bw * 0.72f, bh * 0.12f))
            val p = scratch().apply { reset(); moveTo(cx - bw * 0.2f, top + bh * 0.03f); quadraticTo(cx - bw * 0.02f, top - bh * 0.3f, cx + bw * 0.12f, top - bh * 0.62f)
                quadraticTo(cx + bw * 0.08f, top - bh * 0.25f, cx + bw * 0.2f, top + bh * 0.03f); close() }
            drawPath(p, Color(0xFF4A50C4))
            drawCircle(Color(0xFFFFE08A), bw * 0.03f * (0.8f + 0.2f * sin(t * 3f)), Offset(cx - bw * 0.02f, top - bh * 0.18f))
            drawCircle(Color(0xFFFFE08A), bw * 0.02f, Offset(cx + bw * 0.08f, top - bh * 0.36f))
        }
        "headphones" -> {
            drawArc(ink, 190f, 160f, false, Offset(cx - bw * 0.46f, top - bh * 0.12f), androidx.compose.ui.geometry.Size(bw * 0.92f, bh * 0.7f),
                style = Stroke(bw * 0.05f, cap = StrokeCap.Round))
            for (side in SIDES) {
                drawRoundRect(Color(0xFFFF6B9A), Offset(cx + side * bw * 0.47f - bw * 0.08f, top + bh * 0.12f), androidx.compose.ui.geometry.Size(bw * 0.16f, bh * 0.26f), CornerRadius(bw * 0.06f))
            }
        }
        "flower" -> {
            val c = Offset(cx - bw * 0.22f, top + bh * 0.02f)
            for (k in 0 until 5) {
                val a = k * 2 * PI.toFloat() / 5 + t * 0.3f
                drawCircle(Color(0xFFFFB3D1), bw * 0.06f, Offset(c.x + cos(a) * bw * 0.06f, c.y + sin(a) * bw * 0.06f))
            }
            drawCircle(Color(0xFFFFD84D), bw * 0.04f, c)
        }
        else -> drawJourneyHat(hat, cx, top, bw, bh, t)
    }
}


/** Every look you've played a little of: switch freely, nothing to grind for. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun FormPicker(earned: Set<String>, selected: String, onPick: (String) -> Unit) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Form", color = Muted, style = MaterialTheme.typography.labelMedium)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pet.FORMS.forEach { f ->
                val open = f.id in earned
                Column(Modifier.clip(RoundedCornerShape(12.dp)).background(if (f.id == selected) p.accent.copy(alpha = 0.35f) else TextMain.copy(alpha = 0.06f))
                    .then(if (open) Modifier.pressable { onPick(f.id) } else Modifier).padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(f.emoji, fontSize = 20.sp, modifier = if (open) Modifier else Modifier.graphicsLayerAlpha(0.35f))
                    Text(f.name, color = if (open) TextMain else Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
        if (earned.size < Pet.FORMS.size)
            Text("More looks appear as you dip into other kinds of games.", color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}

private fun Modifier.graphicsLayerAlpha(a: Float) = this.then(Modifier.graphicsLayer { alpha = a })

@Composable
private fun PetPill(text: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(text, color = TextMain, style = MaterialTheme.typography.labelMedium, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(p.accent2.copy(alpha = 0.16f)).pressable(onClick).padding(horizontal = 10.dp, vertical = 6.dp))
}
