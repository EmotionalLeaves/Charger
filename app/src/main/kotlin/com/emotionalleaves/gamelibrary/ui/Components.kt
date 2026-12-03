package com.emotionalleaves.gamelibrary.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.drawText
import androidx.compose.ui.semantics.selected
import coil3.compose.SubcomposeAsyncImage
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.domain.Gamify
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Cards drawn in the home screens' quiet style ([Glass] reads it): solid, no glow shadows or rim light, a hairline in
 * the card's own colour and a faint wash of it from the top. One look for every card on the page, and cheaper to draw.
 */
val LocalQuietCards = staticCompositionLocalOf { false }

/** Slightly see-through card with a hairline border, so the aurora glows through. */
@Composable
fun Glass(modifier: Modifier = Modifier, glow: Color? = null, onClick: (() -> Unit)? = null, padding: Dp = 16.dp,
          color: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    if (LocalQuietCards.current) { QuietCard(modifier, glow, onClick, padding, color, content); return }
    val p = LocalPalette.current
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .then(if (glow != null) Modifier.shadow(18.dp, shape, ambientColor = glow, spotColor = glow) else Modifier)
            .clip(shape)
            .background(color ?: p.card.copy(alpha = 0.78f))
            .border(1.dp, (glow ?: p.line).copy(alpha = if (glow != null) 0.7f else 0.45f), shape)
            .drawWithCache {
                // A thin bright rim where the "light" hits the card, built once per size (it used to follow tilt,
                // which redrew every card on screen many times a second).
                val rim = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.38f), Color.Transparent), Offset(size.width * 0.5f, -size.height * 0.2f), size.maxDimension * 0.7f)
                val corner = androidx.compose.ui.geometry.CornerRadius(22.dp.toPx()); val stroke = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())
                onDrawWithContent { drawContent(); drawRoundRect(rim, cornerRadius = corner, style = stroke) }
            }
            .then(if (onClick != null) Modifier.pressable(onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun QuietCard(modifier: Modifier, glow: Color?, onClick: (() -> Unit)?, padding: Dp, color: Color?, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(20.dp)
    val ground = color ?: p.card
    Column(
        modifier
            .clip(shape)
            .drawWithCache {
                // A highlighted card (gold for rewards, pink for the year…) says so with a soft wash from the top and its
                // hairline, never a glow shadow: the page stays calm, and nothing translucent stacks up while scrolling.
                val wash = glow?.let { Brush.verticalGradient(listOf(it.copy(alpha = if (p.light) 0.10f else 0.16f), Color.Transparent), 0f, size.height * 0.8f) }
                val corner = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx())
                val w = 1.dp.toPx()
                val edge = (glow ?: p.line).copy(alpha = if (glow != null) 0.55f else if (p.light) 0.7f else 0.4f)
                onDrawBehind {
                    drawRoundRect(ground, cornerRadius = corner)
                    if (wash != null) drawRect(wash)
                    drawRoundRect(edge, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), corner, style = Stroke(w))
                }
            }
            .then(if (onClick != null) Modifier.pressable(onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** Press feedback everywhere: a soft squish (see [PressScale]) and a light haptic. */
fun Modifier.pressable(onClick: () -> Unit): Modifier = this.then(PressableModifier(onClick))

@Composable
private fun pressScale(source: MutableInteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    return animateFloatAsState(if (pressed) 0.96f else 1f, spring(stiffness = 800f), label = "press").value
}

/** Same press feel, plus a long-press action (with a stronger buzz). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.pressable(onLongClick: () -> Unit, onClick: () -> Unit): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    // Same squish node as the plain version: drawn, not recomposed, so long grids of long-pressable tiles stay smooth.
    this.combinedClickable(interactionSource = null, indication = PressScale,
        onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() }) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
}

private fun PressableModifier(onClick: () -> Unit): Modifier = Modifier.composedPress(onClick)

private fun Modifier.composedPress(onClick: () -> Unit): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    // The press "squish" is an Indication node: nothing is created per tile until it's actually touched,
    // and the scale is applied while drawing (no recomposition), which keeps long grids smooth.
    this.clickable(interactionSource = null, indication = PressScale) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
}

/**
 * Shrinks what's pressed to 97% and springs softly back when let go. Calm motion: a smaller, plain dip with no spring;
 * animations off: a still 98.5% while held. Drawn, never recomposed.
 */
private object PressScale : androidx.compose.foundation.IndicationNodeFactory {
    override fun create(interactionSource: androidx.compose.foundation.interaction.InteractionSource): androidx.compose.ui.node.DelegatableNode = Node(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 7

    private val pressIn = spring<Float>(dampingRatio = 1f, stiffness = 1400f)
    private val letGo = spring<Float>(dampingRatio = 0.55f, stiffness = 520f)
    private val calmDip = tween<Float>(90)

    private class Node(private val source: androidx.compose.foundation.interaction.InteractionSource) :
        androidx.compose.ui.Modifier.Node(), androidx.compose.ui.node.DrawModifierNode, androidx.compose.ui.node.CompositionLocalConsumerModifierNode {
        private val s = androidx.compose.animation.core.Animatable(1f)
        override fun onAttach() {
            coroutineScope.launch {
                source.interactions.collect { i ->
                    val pressed = when (i) {
                        is androidx.compose.foundation.interaction.PressInteraction.Press -> true
                        is androidx.compose.foundation.interaction.PressInteraction.Release, is androidx.compose.foundation.interaction.PressInteraction.Cancel -> false
                        else -> return@collect
                    }
                    val level = currentValueOf(LocalMotion)
                    coroutineScope.launch {
                        when (level) {
                            MotionLevel.Full -> s.animateTo(if (pressed) 0.97f else 1f, if (pressed) pressIn else letGo) { invalidateDraw() }
                            MotionLevel.Reduced -> s.animateTo(if (pressed) 0.985f else 1f, calmDip) { invalidateDraw() }
                            MotionLevel.Off -> { s.snapTo(if (pressed) 0.985f else 1f); invalidateDraw() }
                        }
                    }
                }
            }
        }
        override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.draw() {
            val v = s.value
            if (v == 1f) drawContent() else withTransform({ scale(v, v) }) { this@draw.drawContent() }
        }
    }
}

/** A diagonal shine that sweeps across every few seconds, like light catching glossy plastic. Idle between sweeps. */
@Composable
fun Modifier.sheen(periodMs: Int = 3400, strength: Float = 0.28f): Modifier {
    if (LocalCalm.current) return this
    // Sweeps in the first 45% of each cycle, then holds still (no redraws) until the next one.
    val ph by rememberInfiniteTransition(label = "sheen").animateFloat(0f, 1f, infiniteRepeatable(androidx.compose.animation.core.keyframes {
        durationMillis = periodMs; 0f at 0 using LinearEasing; 1f at periodMs * 45 / 100; 1f at periodMs
    }, initialStartOffset = androidx.compose.animation.core.StartOffset((periodMs * kotlin.random.Random.nextFloat()).toInt())), label = "ph")
    return this.drawWithCache {
        // One gradient per size; each frame only slides it along (nothing new is made per frame).
        val shine = Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = strength), Color.Transparent),
            start = Offset.Zero, end = Offset(size.height * 1.6f, size.height))
        onDrawWithContent {
            drawContent()
            val k = ph
            if (k < 1f) {
                val w = size.width
                val x = -w * 0.4f + k * w * 1.8f
                translate(x, 0f) { drawRect(shine, topLeft = Offset(-x, 0f), size = size) }
            }
        }
    }
}

/**
 * Text for a fixed space (buttons, tiles): at its normal size when it fits, otherwise it steps down a little at a time
 * (to [minScale] of its size) until it fits on [maxLines] without cutting a word in half, then ellipsizes as a last
 * resort. Large system text or a narrow phone is when that happens; at the default size nothing changes.
 */
@Composable
fun FitText(text: String, modifier: Modifier = Modifier, style: androidx.compose.ui.text.TextStyle = androidx.compose.material3.LocalTextStyle.current,
            color: Color = Color.Unspecified, fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
            maxLines: Int = 1, textAlign: TextAlign? = null, minScale: Float = 0.72f) {
    val base = style.merge(androidx.compose.ui.text.TextStyle(fontSize = fontSize))
    var scale by remember(text, base) { androidx.compose.runtime.mutableFloatStateOf(1f) }
    var ready by remember(text, base) { mutableStateOf(false) }
    var lastMax by remember(text, base) { androidx.compose.runtime.mutableIntStateOf(-1) }
    val fs = if (base.fontSize.isSpecified) base.fontSize * scale else androidx.compose.ui.unit.TextUnit.Unspecified
    val lh = if (base.lineHeight.isSpecified && base.lineHeight.isSp) base.lineHeight * scale else base.lineHeight
    Text(text, modifier.drawWithContent { if (ready) drawContent() }, color = color, style = base.copy(fontSize = fs, lineHeight = lh),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis, textAlign = textAlign,
        onTextLayout = { r ->
            // More room than when it was shrunk (e.g. after a resize): start again from full size.
            val mw = r.layoutInput.constraints.maxWidth
            if (lastMax >= 0 && mw > lastMax && scale < 1f) { lastMax = mw; scale = 1f; return@Text }
            lastMax = mw
            val brokeWord = (1 until r.lineCount).any { i ->
                val at = r.getLineStart(i)
                fun word(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’'
                at in 1..text.lastIndex && word(text[at - 1]) && word(text[at])
            }
            if ((r.hasVisualOverflow || brokeWord) && scale > minScale && base.fontSize.isSpecified) scale = (scale - 0.06f).coerceAtLeast(minScale)
            else ready = true
        })
}

/**
 * Lays its content out at full size and, only if that's taller than the space it has, shrinks it evenly (around the
 * centre) until it fits, instead of letting it spill. For screens built like a poster (story slides); taps still land.
 */
@Composable
fun ScaleDownToFit(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, modifier) { measurables, c ->
        val m = measurables.firstOrNull() ?: return@Layout layout(c.minWidth, c.minHeight) {}
        val pl = m.measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
        val room = if (c.hasBoundedHeight) c.maxHeight else pl.height
        val k = if (pl.height > room && pl.height > 0) room.toFloat() / pl.height else 1f
        val w = pl.width.coerceIn(c.minWidth, c.maxWidth)
        val h = kotlin.math.ceil(pl.height * k).toInt().coerceIn(c.minHeight, room.coerceAtLeast(c.minHeight))
        layout(w, h) {
            if (k == 1f) pl.place((w - pl.width) / 2, (h - pl.height) / 2)
            else pl.placeWithLayer((w - pl.width) / 2, (h - pl.height) / 2) { scaleX = k; scaleY = k }
        }
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier.height(52.dp).shadow(16.dp, shape, ambientColor = p.accent, spotColor = p.accent).clip(shape)
            .background(Brush.horizontalGradient(listOf(p.accent, p.accentDeep))).then(if (enabled) Modifier.sheen() else Modifier).alpha(if (enabled) 1f else 0.5f)
            .semantics { role = androidx.compose.ui.semantics.Role.Button }.then(if (enabled) Modifier.pressable(onClick) else Modifier).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = Color.White); Spacer(Modifier.width(8.dp)) }
        FitText(text, style = MaterialTheme.typography.titleMedium, color = Color.White, fontSize = 17.sp)
    }
}

private fun Modifier.alpha(a: Float) = this.graphicsLayer { alpha = a }

@Composable
fun SoftButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier.height(52.dp).clip(RoundedCornerShape(26.dp)).background(p.cardHi.copy(alpha = 0.9f))
            .semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable(onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = Muted, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)) }
        FitText(text, style = MaterialTheme.typography.labelLarge, color = TextMain)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, color: Color = LocalPalette.current.accent, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(
        text, style = MaterialTheme.typography.labelMedium, color = if (selected) TextMain else Muted,
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(if (selected) color.copy(alpha = 0.35f) else p.card.copy(alpha = 0.8f))
            .border(1.dp, if (selected) color else p.line.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
            .semantics { this.selected = selected; role = androidx.compose.ui.semantics.Role.Tab }.pressable(onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
fun XpPill(xp: Int, done: Boolean = false) {
    Text(
        "+$xp XP", style = MaterialTheme.typography.labelSmall, color = if (done) Muted else OnGold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (done) Soft.copy(alpha = 0.2f) else Gold).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
fun XpBar(frac: Float, modifier: Modifier = Modifier, height: Dp = 10.dp, animate: Boolean = true) {
    val p = LocalPalette.current
    val f by animateFloatAsState(frac.coerceIn(0f, 1f), tween(if (animate) 900 else 0, easing = FastOutSlowInEasing), label = "xp")
    Box(modifier.height(height).clip(RoundedCornerShape(height / 2)).background(Soft.copy(alpha = 0.18f))) {
        Box(Modifier.fillMaxWidth(f).height(height).clip(RoundedCornerShape(height / 2))
            .background(Brush.horizontalGradient(listOf(p.accent, p.accent2))))   // no endless sheen: many bars sit on Today
    }
}

@Composable
fun Dot(color: Color, size: Dp = 10.dp) = Box(Modifier.size(size).shadow(6.dp, CircleShape, ambientColor = color, spotColor = color).clip(CircleShape).background(color))

/** Steam cover art with graceful fallbacks: portrait → wide header → the game's name. */
@Composable
fun Cover(appid: Int, name: String, modifier: Modifier = Modifier, wide: Boolean = false, small: Boolean = false, radius: Dp = 12.dp) {
    val p = LocalPalette.current
    val urls = if (wide) listOf(if (small) SteamUrls.capsule(appid) else SteamUrls.header(appid)) else listOf(SteamUrls.cover(appid), SteamUrls.header(appid))
    var idx by remember(appid) { mutableStateOf(0) }
    var failed by remember(appid) { mutableStateOf(false) }
    var loaded by remember(appid) { mutableStateOf(false) }
    // Plain AsyncImage (not the subcomposing one): much cheaper in long scrolling grids.
    Box(modifier.clip(RoundedCornerShape(radius)).background(p.cardHi), contentAlignment = Alignment.Center) {
        if (failed) CoverName(name, Muted, Modifier.fillMaxSize().padding(4.dp))
        else {
            if (!loaded) Shimmer()
            coil3.compose.AsyncImage(
                model = urls[idx], contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                onSuccess = { loaded = true },
                onError = { if (idx < urls.lastIndex) idx++ else failed = true },
            )
        }
    }
}

/**
 * A cover's name in its place when the picture can't load: on a narrow cover it steps down a little rather than splitting
 * a word ("Stard / ew"). Worked out while drawing, for the size it's given, so nothing changes size and nothing re-measures
 * (a shrink-to-fit text measured twice inside a dialog could go back and forth forever).
 */
@Composable
private fun CoverName(name: String, color: Color, modifier: Modifier) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 8)
    val style = MaterialTheme.typography.labelSmall.copy(color = color, textAlign = TextAlign.Center)
    Spacer(modifier.semantics { this.text = androidx.compose.ui.text.AnnotatedString(name) }.drawWithCache {
        val w = size.width.toInt().coerceAtLeast(1)
        fun word(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’'
        var best: androidx.compose.ui.text.TextLayoutResult? = null
        var k = 1f
        while (k >= 0.55f) {
            val l = measurer.measure(name, style.copy(fontSize = style.fontSize * k, lineHeight = style.lineHeight * k), overflow = TextOverflow.Ellipsis,
                maxLines = 4, constraints = androidx.compose.ui.unit.Constraints(maxWidth = w, maxHeight = size.height.toInt().coerceAtLeast(1)))
            best = l
            val broke = (1 until l.lineCount).any { i -> val at = l.getLineStart(i); at in 1..name.lastIndex && word(name[at - 1]) && word(name[at]) }
            if (!l.hasVisualOverflow && !broke) break
            k -= 0.08f
        }
        val l = best!!
        val at = Offset((size.width - l.size.width) / 2f, (size.height - l.size.height) / 2f)
        onDrawBehind { drawText(l, topLeft = at) }
    })
}

@Composable
fun Shimmer(modifier: Modifier = Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    // A still, soft highlight while the picture loads (one animation per tile, in long grids, added up to real jank).
    Box(modifier.drawWithCache {
        val hi = Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.07f), Color.Transparent), start = Offset(0f, 0f), end = Offset(size.width, size.height))
        onDrawBehind { drawRect(p.cardHi); drawRect(hi) }
    })
}

/**
 * Slowly drifting coloured light behind the main screens (where the shader background isn't available).
 * Like the shader one, it holds still when something covers it ([animate] false) or in calm mode.
 */
@Composable
fun Aurora(modifier: Modifier = Modifier, animate: Boolean = true) {
    val p = LocalPalette.current
    val calm = LocalCalm.current
    // Seconds of drift so far; pausing keeps the place, so it carries on from there.
    val time = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(animate, calm) {
        if (!animate || calm) return@LaunchedEffect
        val base = time.floatValue
        var start = -1L
        while (true) androidx.compose.animation.core.withInfiniteAnimationFrameNanos { now ->
            if (start < 0) start = now
            time.floatValue = base + (now - start) / 1e9f
        }
    }
    Spacer(modifier.fillMaxSize().drawWithCache {
        // Each glow is built once per size, centred on the origin; a frame only moves it (nothing new per frame).
        // Light: softer glows on the pale page. Black: none (a pure black page).
        val strength = when (p.mode) { Mode.LIGHT -> 0.2f; Mode.AMOLED -> 0f; Mode.DARK -> 0.42f }
        fun glow(c: Color, r: Float) = Brush.radialGradient(listOf(c.copy(alpha = strength), Color.Transparent), Offset.Zero, r)
        val r1 = size.width * 0.75f; val r2 = size.width * 0.6f; val r3 = size.width * 0.5f
        val g1 = glow(p.accent, r1); val g2 = glow(p.accent2, r2); val g3 = glow(Color(0xFFF472B6), r3)
        onDrawBehind {
            drawRect(p.bg)
            val t = time.floatValue
            val a = pingPong(t, 14f); val b = pingPong(t, 19f)
            fun orb(br: Brush, cx: Float, cy: Float, r: Float) = translate(cx, cy) { drawCircle(br, r, Offset.Zero) }
            orb(g1, size.width * (0.1f + 0.7f * a), size.height * (0.15f + 0.2f * b), r1)
            orb(g2, size.width * (0.9f - 0.6f * b), size.height * (0.55f + 0.25f * a), r2)
            orb(g3, size.width * (0.3f + 0.5f * b), size.height * (0.95f - 0.2f * a), r3)
        }
    })
}

/** 0 → 1 → 0 over twice [period] seconds, in straight lines (what a reversing linear animation does). */
private fun pingPong(t: Float, period: Float): Float { val ph = (t / period) % 2f; return if (ph <= 1f) ph else 2f - ph }

@Composable
fun Avatar(url: String, size: Dp) {
    val p = LocalPalette.current
    Box(Modifier.size(size).clip(CircleShape).background(p.accentDeep).border(2.5.dp, p.accent, CircleShape), contentAlignment = Alignment.Center) {
        if (url.isNotEmpty()) SubcomposeAsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Text("🙂", fontSize = (size.value * 0.45f).sp)
    }
}

@Composable
fun LevelRing(frac: Float, size: Dp, content: @Composable BoxScope.() -> Unit) {
    val f by animateFloatAsState(frac, tween(1100, easing = FastOutSlowInEasing), label = "ring")
    val track = TextMain.copy(alpha = 0.15f)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 5.dp.toPx()
            drawArc(track, 0f, 360f, false, style = Stroke(sw), topLeft = Offset(sw / 2, sw / 2), size = Size(this.size.width - sw, this.size.height - sw))
            drawArc(GoldFill, -90f, 360f * f.coerceAtLeast(0.02f), false, style = Stroke(sw, cap = StrokeCap.Round), topLeft = Offset(sw / 2, sw / 2),
                size = Size(this.size.width - sw, this.size.height - sw))
        }
        content()
    }
}

@Composable
fun LevelHeader(name: String, avatar: String, lvl: Gamify.Level, onClick: () -> Unit) {
    val p = LocalPalette.current
    Glass(onClick = onClick, color = Color.Transparent, padding = 0.dp, glow = p.accent) {
        Row(
            Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(p.cardHi, p.surface))).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                // A soft halo slowly turns around your level ring.
                if (!LocalCalm.current && !PerfKnobs.off("ambient")) {
                // A turn every 7 s on the shared ambient clock (in step with the other idle motion, still while you scroll).
                val ambient = rememberAmbient()
                // Drawn once; only the layer turns (no redraw per frame).
                Spacer(Modifier.size(86.dp).graphicsLayer { rotationZ = (ambient.seconds.floatValue / 7f * 360f) % 360f }.drawWithCache {
                    val b = Brush.sweepGradient(listOf(Color.Transparent, p.accent2.copy(alpha = 0.55f), Color.Transparent, GoldFill.copy(alpha = 0.45f), Color.Transparent))
                    val st = androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx())
                    onDrawBehind { drawCircle(b, size.minDimension / 2, style = st) }
                })
                }
                LevelRing(lvl.frac, 70.dp) { Avatar(avatar, 56.dp) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Steps down a little before it ever cuts the name off (narrow phones, large text).
                    FitText(name.ifEmpty { "Player" }, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = TextMain)
                    Text("LV ${lvl.level}", style = MaterialTheme.typography.labelSmall, color = OnGold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Gold).padding(horizontal = 7.dp, vertical = 2.dp))
                }
                Text(lvl.title, style = MaterialTheme.typography.labelMedium, color = p.accent2)
                XpBar(lvl.frac)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The XP number counts up when it changes.
                    val shown by androidx.compose.animation.core.animateIntAsState(lvl.into, tween(900, easing = FastOutSlowInEasing), label = "xpCount")
                    Text("$shown / ${lvl.needed} XP", style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ confetti
class ConfettiState {
    data class Piece(val x: Float, val vx: Float, val vy: Float, val rot: Float, val color: Color, val w: Float, val h: Float)
    val bursts = mutableStateListOf<Pair<Long, List<Piece>>>()
    fun burst(count: Int = 60) {
        val r = Random(System.nanoTime())
        val cols = listOf(GoldFill, Color(0xFFF472B6), Color(0xFF22D3EE), Color(0xFFA78BFA), GreenFill, Color(0xFFFB923C), Color.White)
        bursts += System.currentTimeMillis() to List(count) {
            Piece(r.nextFloat(), (r.nextFloat() - 0.5f) * 0.9f, -0.6f - r.nextFloat() * 0.9f, r.nextFloat() * 360f, cols.random(r), 6f + r.nextFloat() * 6f, 8f + r.nextFloat() * 10f)
        }
    }
}

@Composable
fun Confetti(state: ConfettiState, modifier: Modifier = Modifier) {
    for ((key, pieces) in state.bursts.toList()) {
        val prog = remember(key) { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(key) { prog.animateTo(1f, tween(2200, easing = LinearEasing)); state.bursts.removeAll { it.first == key } }
        Canvas(modifier.fillMaxSize()) {
            val t = prog.value
            for (pc in pieces) {
                val x = size.width * (pc.x + pc.vx * t)
                val y = size.height * (0.35f + pc.vy * t + 1.6f * t * t)
                rotate(pc.rot + 720f * t, Offset(x, y)) {
                    drawRect(pc.color.copy(alpha = (1f - t).coerceIn(0f, 1f)), Offset(x, y), Size(pc.w.dp.toPx() / 2, pc.h.dp.toPx() / 2))
                }
            }
        }
    }
}

/**
 * A small control that is only a symbol (✕, an arrow, an emoji): it gets the full 48dp touch area Android asks for,
 * however small it looks, and [label] is what a screen reader says for it (give the symbol inside no description).
 */
@Composable
fun IconTap(label: String, modifier: Modifier = Modifier, size: Dp = 48.dp, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.size(size).clip(CircleShape).semantics { contentDescription = label; role = androidx.compose.ui.semantics.Role.Button }.pressable(onClick),
        contentAlignment = Alignment.Center, content = content)
}

/**
 * Two buttons side by side when their labels have room, stacked full width on a narrow phone or with large text
 * (instead of both shrinking to "Open anot…"). [stackBelow] is the width, at normal text size, under which they stack.
 */
@Composable
fun ButtonPair(first: @Composable (Modifier) -> Unit, second: (@Composable (Modifier) -> Unit)?, modifier: Modifier = Modifier,
               firstWeight: Float = 1f, secondWeight: Float = 1f, stackBelow: Dp = 230.dp) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        val roomy = second == null || maxWidth / androidx.compose.ui.platform.LocalDensity.current.fontScale >= stackBelow
        if (roomy) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            first(Modifier.weight(firstWeight)); second?.invoke(Modifier.weight(secondWeight))
        } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            first(Modifier.fillMaxWidth()); second?.invoke(Modifier.fillMaxWidth())
        }
    }
}

/**
 * A friendly "nothing here yet" card: an emoji, one calm line, and (optionally) the one obvious next step.
 * For lists and screens that would otherwise just be blank.
 */
@Composable
fun EmptyNote(emoji: String, text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Glass(modifier.fillMaxWidth(), padding = 20.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(emoji, fontSize = 34.sp)
            Text(text, color = Muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            if (action != null && onAction != null) SoftButton(action, Modifier.fillMaxWidth(), onClick = onAction)
        }
    }
}

/**
 * A still, soft block the size of what's loading (a card, a row, a line), so the screen doesn't jump when the real
 * thing arrives. No animation: lists of these cost nothing while they wait.
 */
@Composable
fun Placeholder(height: Dp, modifier: Modifier = Modifier, radius: Dp = 22.dp) {
    Shimmer(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(radius)).semantics { contentDescription = "Loading" })
}

/**
 * A row that keeps its controls on the same line as [title] when there's room, and puts them on a line of their own
 * under it on a narrow phone or with large text (instead of squeezing the title into three lines).
 * [stackBelow] is the width, at normal text size, under which they stack.
 */
@Composable
fun TitleWithControls(title: @Composable (Modifier) -> Unit, modifier: Modifier = Modifier, stackBelow: Dp = 340.dp,
                      controls: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        val roomy = maxWidth / androidx.compose.ui.platform.LocalDensity.current.fontScale >= stackBelow
        if (roomy) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { title(Modifier.weight(1f)); controls() }
        else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            title(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), content = controls)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, color = TextMain, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun Stars(n: Int, modifier: Modifier = Modifier) {
    Text("★".repeat(n) + "☆".repeat(3 - n), color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xCC0D0A22)).padding(horizontal = 5.dp, vertical = 1.dp))
}

fun polar(cx: Float, cy: Float, r: Float, angleDeg: Float) = Offset(cx + r * cos(angleDeg * PI.toFloat() / 180f), cy + r * sin(angleDeg * PI.toFloat() / 180f))


/**
 * The game's official logo (transparent PNG) when Steam has one, with a soft shadow so it reads over any art;
 * falls back to the name as text. It fades and rises in once loaded.
 */
@Composable
fun GameLogo(appid: Int, name: String, modifier: Modifier = Modifier, maxHeight: Dp = 72.dp, textStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineMedium,
             centered: Boolean = false) {
    var failed by remember(appid) { mutableStateOf(false) }
    var loaded by remember(appid) { mutableStateOf(false) }
    val rise by animateFloatAsState(if (loaded) 1f else 0f, tween(600), label = "logo")
    val ta = if (centered) androidx.compose.ui.text.style.TextAlign.Center else null
    if (failed) { Text(name, style = textStyle, color = TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = ta, modifier = modifier); return }
    Box(modifier, contentAlignment = if (centered) Alignment.Center else Alignment.TopStart) {
        if (!loaded) Text(name, style = textStyle, color = TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = ta)
        coil3.compose.AsyncImage(SteamUrls.logo(appid), name, contentScale = androidx.compose.ui.layout.ContentScale.Fit, alignment = if (centered) Alignment.Center else Alignment.BottomStart,
            onSuccess = { loaded = true }, onError = { failed = true },
            modifier = Modifier.fillMaxWidth(if (centered) 1f else 0.78f).heightIn(max = maxHeight).graphicsLayer {
                alpha = rise; translationY = (1f - rise) * 14.dp.toPx()
                shadowElevation = 0f
            }.drawBehind {
                // A dark glow behind the logo so light logos stay readable on bright art.
                drawRect(Brush.radialGradient(listOf(Color(0x99000000), Color.Transparent), center, size.maxDimension * 0.6f), alpha = rise)
            })
    }
}

/**
 * A sideways-scrolling row that softly fades out at whichever edge has more to see, so cut-off chips read as
 * "swipe for more" instead of looking broken. The scroll position is only read while drawing.
 */
fun Modifier.fadingHScroll(): Modifier = composed {
    val st = androidx.compose.foundation.rememberScrollState()
    val fade = with(androidx.compose.ui.platform.LocalDensity.current) { 28.dp.toPx() }
    this.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (st.canScrollForward) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), size.width - fade, size.width),
                Offset(size.width - fade, 0f), androidx.compose.ui.geometry.Size(fade, size.height), blendMode = androidx.compose.ui.graphics.BlendMode.DstOut)
            if (st.canScrollBackward) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), 0f, fade),
                Offset.Zero, androidx.compose.ui.geometry.Size(fade, size.height), blendMode = androidx.compose.ui.graphics.BlendMode.DstOut)
        }
        .then(Modifier.horizontalScroll(st))
}
