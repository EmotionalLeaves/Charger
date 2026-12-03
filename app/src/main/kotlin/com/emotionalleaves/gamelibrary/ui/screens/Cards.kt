package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import com.emotionalleaves.gamelibrary.ui.recordInto
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.zIndex
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.Cards
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.XpBar
import com.emotionalleaves.gamelibrary.ui.holoFoil
import com.emotionalleaves.gamelibrary.ui.LightRays
import com.emotionalleaves.gamelibrary.ui.LocalTilt
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val RAINBOW = listOf(Color(0x00FFFFFF), Color(0x66FF6BD5), Color(0x6670E1FF), Color(0x66FFF27A), Color(0x667CFFB2), Color(0x00FFFFFF))

/** Animated rainbow sheen that slides across foil and Legendary cards. [tilt] shifts it as you drag the card. */
fun Modifier.holo(on: Boolean, phase: () -> Float, tilt: Float = 0f): Modifier = if (!on) this else this.drawWithContent {
    drawContent()
    val w = size.width
    val x = (phase() + tilt) * w * 2 - w
    drawRect(Brush.linearGradient(RAINBOW, start = Offset(x, 0f), end = Offset(x + w, size.height)), blendMode = BlendMode.Screen)
}

/** Epic and Legendary cards get a frame where light runs round the edge. */
@Composable
private fun Modifier.livingFrame(c: Color): Modifier {
    val t = rememberInfiniteTransition(label = "frame")
    val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "a")
    return this.drawWithCache {
        val b = Brush.sweepGradient(listOf(c, Color.White, c, c.copy(alpha = 0.4f), Color(0xFFF472B6), c.copy(alpha = 0.4f), c))
        onDrawBehind { rotate(a) { drawCircle(b, size.maxDimension, center) } }
    }
}

/** The same frame, standing still (built once). */
private fun Modifier.staticFrame(c: Color): Modifier = this.drawWithCache {
    val b = Brush.sweepGradient(listOf(c, Color.White, c, c.copy(alpha = 0.4f), Color(0xFFF472B6), c.copy(alpha = 0.4f), c))
    onDrawBehind { drawCircle(b, size.maxDimension, center) }
}

/** A collectible game card. */
@Composable
fun GameCard(g: GameView, modifier: Modifier = Modifier, foil: Boolean = false, copies: Int = 0, isNew: Boolean = false, width: Dp = 150.dp, tilt: Offset = Offset.Zero,
             /** Off in grids: no tilt, running frame or moving foil per card (dozens at once made scrolling stutter). */
             lively: Boolean = true) {    com.emotionalleaves.gamelibrary.ui.OverArt {   // a dark card: light text in every mode

    val rarity = Cards.rarity(g)
    val rc = Color(rarity.color)
    val shiny = foil || rarity == Cards.Rarity.LEGENDARY
    val shape = RoundedCornerShape(width * 0.08f)
    val phoneTilt = LocalTilt.current
    Box(
        modifier.then(if (lively) Modifier.graphicsLayer {
            // Every card leans with your phone, like holding a real one under a light.
            val t = phoneTilt.value
            rotationY = t.x * 10f; rotationX = -t.y * 8f; cameraDistance = 16f * density
        } else Modifier).width(width).aspectRatio(0.69f)
            // Coloured shadows are costly; in grids (not lively) a small plain one looks the same at that size.
            .shadow(if (!lively) 4.dp else if (shiny) 22.dp else 10.dp, shape, ambientColor = if (lively) rc else Color.Black, spotColor = if (lively) rc else Color.Black).clip(shape)
            .background(Brush.verticalGradient(listOf(rc.copy(alpha = 0.95f), Color(0xFF15112F), rc.copy(alpha = 0.8f))))
            .then(if (rarity >= Cards.Rarity.EPIC) (if (lively) Modifier.livingFrame(rc) else Modifier.staticFrame(rc)) else Modifier)
            .padding(width * 0.035f),
    ) {
        Column(Modifier.fillMaxSize().clip(RoundedCornerShape(width * 0.06f)).background(Color(0xFF110D28))) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                Cover(g.appid, g.name, Modifier.fillMaxSize(), radius = 0.dp)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color(0xCC110D28)))))
                val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale   // badges are part of the card art: they scale with the card
                Text(rarity.label.uppercase(), fontSize = (width.value * 0.065f / fs).sp, maxLines = 1, color = Color(0xFF1A1033), style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(width * 0.04f).clip(RoundedCornerShape(6.dp)).background(rc).padding(horizontal = 6.dp, vertical = 1.dp))
                if (isNew) Text("NEW!", fontSize = (width.value * 0.07f / fs).sp, maxLines = 1, color = Color.White, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.TopEnd).padding(width * 0.04f).clip(RoundedCornerShape(6.dp)).background(Color(0xFFEF4444)).padding(horizontal = 6.dp, vertical = 1.dp))
                if (foil) Text("FOIL", fontSize = (width.value * 0.06f / fs).sp, maxLines = 1, color = Color.White, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(width * 0.04f).clip(RoundedCornerShape(6.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFFF472B6), Color(0xFF22D3EE)))).padding(horizontal = 6.dp, vertical = 1.dp))
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = width * 0.05f, vertical = width * 0.035f)) {
                Text(g.name, color = TextMain, fontSize = (width.value * 0.085f).sp, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("★".repeat(rarity.stars), color = rc, fontSize = (width.value * 0.07f).sp, modifier = Modifier.weight(1f))
                    Text("⚡${Cards.power(g)}", color = Gold, fontSize = (width.value * 0.07f).sp, style = MaterialTheme.typography.labelSmall)
                }
                Text(g.group, color = Muted, fontSize = (width.value * 0.055f).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (copies > 1) Text("×$copies", color = Color.White, fontSize = (width.value * 0.07f).sp, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomStart).offset(width * 0.02f).clip(RoundedCornerShape(6.dp)).background(Color(0xCC000000)).padding(horizontal = 5.dp))
        if (lively) Box(Modifier.fillMaxSize().holoFoil(shiny, Offset(tilt.x / 250f, tilt.y / 250f)))
    }
    }
}

private fun Modifier.offset(x: Dp) = this.then(Modifier.padding(start = x, bottom = x))

/** The back of a card, before you flip it. */
@Composable
fun CardBack(width: Dp, glowColor: Color, skin: CardSkin = LocalCardSkin.current) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(width * 0.08f)
    val colors = skin.colors ?: listOf(p.accentDeep, Color(0xFF15112F), p.accent)
    Box(
        Modifier.width(width).aspectRatio(0.69f).shadow(12.dp, shape, ambientColor = glowColor, spotColor = glowColor).clip(shape)
            .background(Brush.linearGradient(colors)).then(if (skin.holo) Modifier.holoFoil(true) else Modifier)
            .border(3.dp, Color(skin.border).copy(alpha = 0.7f), shape),
        contentAlignment = Alignment.Center,
    ) { Text(skin.emoji, fontSize = (width.value * 0.3f).sp) }
}

/** Card-back designs, unlocked by level (purely for looks). */
data class CardSkin(val id: String, val name: String, val level: Int, val emoji: String, val colors: List<Color>?, val border: Long, val holo: Boolean = false)

val CARD_SKINS = listOf(
    CardSkin("classic", "Classic", 1, "🎮", null, 0xFFFBBF24),
    CardSkin("stars", "Starfield", 4, "⭐", listOf(Color(0xFF0B1030), Color(0xFF1E3A8A), Color(0xFF0B1030)), 0xFF93C5FD),
    CardSkin("ember", "Ember", 7, "🔥", listOf(Color(0xFF7F1D1D), Color(0xFFEA580C), Color(0xFF450A0A)), 0xFFFDBA74),
    CardSkin("forest", "Forest", 10, "🌿", listOf(Color(0xFF052E16), Color(0xFF15803D), Color(0xFF052E16)), 0xFF86EFAC),
    CardSkin("royal", "Royal", 14, "👑", listOf(Color(0xFF3B0764), Color(0xFF7E22CE), Color(0xFFA16207)), 0xFFFDE047),
    CardSkin("holo", "Holo", 20, "💎", listOf(Color(0xFF1E1B4B), Color(0xFF6D28D9), Color(0xFF0E7490)), 0xFFE9D5FF, holo = true),
) + JOURNEY_SKINS

val LocalCardSkin = androidx.compose.runtime.staticCompositionLocalOf { CARD_SKINS[0] }

// ------------------------------------------------------------------ pack opening
private enum class PackStage { SEALED, TEARING, REVEAL }

@Composable
fun PacksScreen(state: AppState) = com.emotionalleaves.gamelibrary.ui.ForceDark { PacksScreenBody(state) }

/** Dark by design: stays dark in the light mode too (see ForceDark). */
@Composable
private fun PacksScreenBody(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val packs by rememberIO(version, 0) { repo.progress.packsAvailable() }
    var stage by remember { mutableStateOf(PackStage.SEALED) }
    var pulls by remember { mutableStateOf<List<Cards.Pull>>(emptyList()) }
    var fresh by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val flipped = remember { mutableStateListOf<Int>() }
    val haptic = LocalHapticFeedback.current
    val wiggle = rememberInfiniteTransition(label = "wiggle")
    val wob by wiggle.animateFloat(-3f, 3f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "w")
    val tear = remember { Animatable(1f) }
    val charge = remember { Animatable(0f) }
    val shake = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    var flashColor by remember { mutableStateOf(Color.White) }
    val tilt = LocalTilt.current
    // The rays behind the reveal take the colour of the best card you've flipped so far.
    val best = pulls.filterIndexed { i, _ -> i in flipped }.maxByOrNull { it.rarity.ordinal }
    val rayColor = best?.let { Color(it.rarity.color) } ?: Gold
    val rayPower by animateFloatAsState(when {
        stage != PackStage.REVEAL -> 0.45f
        best == null -> 0.25f
        best.rarity == Cards.Rarity.LEGENDARY -> 1.3f
        best.rarity == Cards.Rarity.EPIC -> 1f
        best.rarity == Cards.Rarity.RARE -> 0.7f
        else -> 0.35f
    }, tween(600), label = "rays")

    // The burst: a shockwave ring and a spray of light shards flying out from the pack.
    val wave = remember { Animatable(1f) }
    suspend fun quake(power: Float) {
        shake.snapTo(power)
        shake.animateTo(0f, tween(450, easing = LinearEasing))
    }

    Box(Modifier.fillMaxSize().graphicsLayer {
        val k = shake.value
        translationX = k * 18f * kotlin.math.sin(System.nanoTime() / 1.6e7).toFloat()
        translationY = k * 12f * kotlin.math.cos(System.nanoTime() / 1.3e7).toFloat()
    }) {
        LightRays(rayColor, Modifier.fillMaxSize(), intensity = rayPower)
        Column(Modifier.fillMaxSize()) {
            ScreenBar(state, feature("packs").title) { Text("$packs left", color = Muted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 16.dp)) }
            Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                when (stage) {
                    PackStage.SEALED, PackStage.TEARING -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                        if (packs <= 0 && stage == PackStage.SEALED) {
                            Text("No packs right now", style = MaterialTheme.typography.headlineSmall, color = TextMain)
                            Text("You earn one for every finished session, every new game you try, each level-up and each trophy.", color = Muted, textAlign = TextAlign.Center)
                            PrimaryButton("See your binder", Modifier.fillMaxWidth()) { state.pop(); state.push(Screen.Binder) }
                        } else {
                            SealedPack(Modifier.graphicsLayer {
                                val c = charge.value
                                rotationZ = if (stage == PackStage.SEALED) wob else c * 6f * kotlin.math.sin(System.nanoTime() / 2.5e7).toFloat()
                                rotationY = tilt.value.x * 18f; rotationX = -tilt.value.y * 12f; cameraDistance = 14f * density
                                scaleX = tear.value + c * 0.12f; scaleY = tear.value + c * 0.12f; alpha = (2.2f - tear.value).coerceIn(0f, 1f)
                            }.pressable {
                                if (stage != PackStage.SEALED) return@pressable
                                stage = PackStage.TEARING   // set before any work, so a double tap can't open two
                                state.scope.launch {
                                    val res = withContext(Dispatchers.IO) { repo.openPack() }
                                    if (res == null) { stage = PackStage.SEALED; return@launch }
                                    // Charge up: three rising rumbles, then it bursts.
                                    for (k in 1..3) {
                                        com.emotionalleaves.gamelibrary.ui.Haptics.charge(state.context, k / 3f); state.sfx.play("tick", 0.3f + k * 0.15f)
                                        charge.animateTo(k / 3f, tween(220))
                                    }
                                    com.emotionalleaves.gamelibrary.ui.Haptics.burst(state.context); state.sfx.play("burst", 0.8f)
                                    val top = res.first.maxOf { it.rarity }
                                    flashColor = if (top >= Cards.Rarity.EPIC) Color(top.color) else Color.White
                                    launch { flash.snapTo(1f); flash.animateTo(0f, tween(650)) }
                                    launch { quake(if (top >= Cards.Rarity.EPIC) 1f else 0.6f) }
                                    launch { wave.snapTo(0f); wave.animateTo(1f, tween(if (top >= Cards.Rarity.EPIC) 1400 else 1000, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) }
                                    state.confetti.burst(if (top >= Cards.Rarity.EPIC) 90 else 40)
                                    tear.animateTo(1.35f, tween(160)); tear.animateTo(2.2f, tween(200))
                                    pulls = res.first; fresh = res.second; flipped.clear()
                                    stage = PackStage.REVEAL
                                    tear.snapTo(1f); charge.snapTo(0f)
                                    state.record("pack")
                                }
                            })
                            Text(if (stage == PackStage.TEARING) "…" else "Tap the pack to rip it open", color = Muted)
                        }
                    }
                    PackStage.REVEAL -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        Text(when {
                            flipped.size < pulls.size -> "Tap each card to flip it"
                            best?.rarity == Cards.Rarity.LEGENDARY -> "✨ LEGENDARY PULL ✨"
                            else -> "Added to your binder!"
                        }, color = if (flipped.size < pulls.size) Muted else Gold, style = MaterialTheme.typography.titleMedium)
                        val rows = pulls.withIndex().chunked(3)
                        rows.forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { (i, pull) ->
                                    FlipCard(pull, i in flipped, pull.game.appid in fresh, delayMs = i * 90,
                                        hero = flipped.size == pulls.size && pull.rarity >= Cards.Rarity.EPIC && pull == pulls.maxBy { it.rarity.ordinal }) {
                                        if (i !in flipped) {
                                            flipped += i
                                            val big = pull.rarity >= Cards.Rarity.EPIC || pull.foil
                                            state.sfx.play(when {
                                                pull.rarity == Cards.Rarity.LEGENDARY -> "legendary"
                                                big -> "levelup"
                                                pull.rarity == Cards.Rarity.RARE -> "sparkle"
                                                else -> "flip"
                                            }, if (big) 0.6f else 0.55f)
                                            haptic.performHapticFeedback(if (big) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
                                            if (big) {
                                                if (pull.rarity == Cards.Rarity.LEGENDARY) com.emotionalleaves.gamelibrary.ui.Haptics.legendary(state.context)
                                                state.confetti.burst(if (pull.rarity == Cards.Rarity.LEGENDARY) 140 else 60)
                                                flashColor = Color(pull.rarity.color)
                                                state.scope.launch { flash.snapTo(if (pull.rarity == Cards.Rarity.LEGENDARY) 0.85f else 0.5f); flash.animateTo(0f, tween(700)) }
                                                state.scope.launch { quake(if (pull.rarity == Cards.Rarity.LEGENDARY) 1.2f else 0.5f) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (flipped.size < pulls.size) SoftButton("Flip all", Modifier.fillMaxWidth()) { pulls.indices.forEach { if (it !in flipped) flipped += it }; state.confetti.burst(50) }
                        else {
                            val binder: @Composable (Modifier) -> Unit = { m -> SoftButton("Binder", m) { state.pop(); state.push(Screen.Binder) } }
                            if (repo.progress.packsAvailable() > 0) com.emotionalleaves.gamelibrary.ui.ButtonPair({ m -> PrimaryButton("Open another", m) { stage = PackStage.SEALED } }, binder)
                            else binder(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val t = wave.value
            if (t >= 1f) return@Canvas
            val c = Offset(size.width / 2, size.height * 0.48f)
            val maxR = size.maxDimension * 0.75f
            // Two rings, the second a beat behind.
            for (k in 0..1) {
                val tk = ((t - k * 0.12f) / (1f - k * 0.12f)).coerceIn(0f, 1f)
                if (tk <= 0f) continue
                drawCircle(flashColor.copy(alpha = (1f - tk) * 0.9f), maxR * tk, c, style = androidx.compose.ui.graphics.drawscope.Stroke((26f - 20f * tk) * density))
            }
            // Shards: each flies out on its own angle and speed, slows, and falls a little.
            for (i in 0 until 48) {
                val ang = (i * 137.508f) * (Math.PI / 180f).toFloat()
                val sp = 0.35f + ((i * 7919) % 100) / 100f * 0.65f
                val d = maxR * 0.9f * sp * (1f - (1f - t) * (1f - t))
                val p = Offset(c.x + kotlin.math.cos(ang) * d, c.y + kotlin.math.sin(ang) * d + t * t * 160f * density)
                val r = (2.5f + (i % 4)) * density * (1f - t * 0.6f)
                drawCircle(if (i % 3 == 0) Color.White.copy(alpha = 1f - t) else flashColor.copy(alpha = (1f - t) * 0.95f), r, p)
            }
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = flash.value }.background(Brush.radialGradient(listOf(Color.White, flashColor, flashColor.copy(alpha = 0.6f)))))
    }
}

@Composable
private fun SealedPack(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "foil")
    val ph by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "ph")
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier.width(210.dp).height(300.dp).shadow(30.dp, shape, ambientColor = Color(0xFFF472B6), spotColor = Color(0xFF8B5CF6)).clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF6D28D9), Color(0xFFDB2777), Color(0xFF0EA5E9))))
            .border(3.dp, Brush.linearGradient(listOf(Gold, Color.White, Gold)), shape).holo(true, { ph }),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🎮", fontSize = 64.sp)
            Text("GAME LIBRARY", color = Color.White, style = MaterialTheme.typography.titleLarge)
            Text("5 cards · 1 Rare or better", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
        }
        Box(Modifier.fillMaxWidth().height(18.dp).align(Alignment.TopCenter).background(Brush.horizontalGradient(listOf(Color(0x55FFFFFF), Color(0x22FFFFFF), Color(0x55FFFFFF)))))
    }
}

@Composable
private fun FlipCard(pull: Cards.Pull, flipped: Boolean, isNew: Boolean, delayMs: Int, hero: Boolean = false, onFlip: () -> Unit) {
    val rot by animateFloatAsState(if (flipped) 180f else 0f, tween(if (pull.rarity >= Cards.Rarity.EPIC) 900 else 520, easing = FastOutSlowInEasing), label = "flip")
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); enter.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 260f)) }
    val heroScale by animateFloatAsState(if (hero) 1.22f else 1f, spring(dampingRatio = 0.5f, stiffness = 200f), label = "hero")
    // Anticipation: before you flip it, a rare card's back glows and an Epic or Legendary one trembles.
    val t = rememberInfiniteTransition(label = "tease")
    val tremble by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(90), RepeatMode.Reverse), label = "tr")
    val pulse by t.animateFloat(0.4f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pu")
    val tease = !flipped && pull.rarity >= Cards.Rarity.RARE
    val shake = !flipped && pull.rarity >= Cards.Rarity.EPIC
    val w = 104.dp
    Box(
        Modifier.zIndex(if (hero) 1f else 0f).graphicsLayer {
            rotationY = rot; cameraDistance = 14f * density; scaleX = enter.value * heroScale; scaleY = enter.value * heroScale; translationY = (1f - enter.value) * 300f
            // They fly out of the pack spinning (each from its own angle), then rare ones tremble until flipped.
            rotationZ = (1f - enter.value) * ((delayMs / 90) - 2) * 35f + if (shake) tremble * (if (pull.rarity == Cards.Rarity.LEGENDARY) 2.5f else 1.2f) else 0f
        }.pressable(onFlip),
        contentAlignment = Alignment.Center,
    ) {
        if (tease) Box(Modifier.size(w * 1.25f, w * 1.6f).graphicsLayer { alpha = pulse }
            .background(Brush.radialGradient(listOf(Color(pull.rarity.color).copy(alpha = 0.7f), Color.Transparent))))
        if (rot <= 90f) CardBack(w, Color(pull.rarity.color))
        else Box(Modifier.graphicsLayer { rotationY = 180f }) { GameCard(pull.game, foil = pull.foil, isNew = isNew, width = w) }
    }
}

// ------------------------------------------------------------------ binder
@Composable
fun BinderScreen(state: AppState, asTab: Boolean = false) {
    val repo = state.repo
    val games by repo.games.collectAsState()
    val version by repo.version.collectAsState()
    val owned by rememberIO(version, emptyMap<Int, Repo.OwnedCard>()) { repo.cards() }
    val packs by rememberIO(version, 0) { repo.progress.packsAvailable() }
    val dlc by rememberIO(version, emptyList<Pair<Int, Repo.Dlc>>()) { repo.ownedDlc() }
    val shards by rememberIO(version, 0) { repo.shards() }
    var missing by remember { mutableStateOf<GameView?>(null) }
    var filter by remember { mutableStateOf<Cards.Rarity?>(null) }
    var setsView by remember { mutableStateOf(false) }
    val sets = remember(games, owned) { Cards.sets(games, owned.keys) }
    LaunchedEffect(owned) {
        if (owned.isEmpty()) return@LaunchedEffect
        val fresh = withContext(Dispatchers.IO) { repo.claimSets() }
        if (fresh.isNotEmpty()) {
            state.celebrations += com.emotionalleaves.gamelibrary.ui.Celebration.Message("Set complete! 📒",
                "You collected every card in ${fresh.joinToString(", ")}. That's +${fresh.size * Cards.SET_PACKS}\u00A0card\u00A0packs.")
            state.confetti.burst(100); state.sfx.play("levelup", 0.5f)
            state.reward(withContext(Dispatchers.IO) { repo.progress.evaluate(repo.gameMap()) })
        }
    }
    var detail by remember { mutableStateOf<GameView?>(null) }
    val pool = remember(games) { games.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS } }
    val collected = remember(pool, owned, filter) { pool.filter { it.appid in owned }.sortedWith(compareBy({ -Cards.rarity(it).ordinal }, { -it.playtime }))
        .filter { filter == null || Cards.rarity(it) == filter } }

    Column(Modifier.fillMaxSize()) {
        if (!asTab) ScreenBar(state, "📒 Your binder")
        LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (asTab) Text("Cards", style = MaterialTheme.typography.headlineLarge, color = TextMain)
                    // Showcase: your best cards on a 3D carousel. Swipe through them; tap one to hold it.
                    val showcase = remember(owned, games) { pool.filter { it.appid in owned }.sortedWith(compareBy({ -Cards.rarity(it).ordinal }, { -it.playtime })).take(12) }
                    if (showcase.size >= 3) CardCarousel(showcase, owned) { detail = it }
                    Glass {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${owned.size} / ${pool.size} collected", style = MaterialTheme.typography.titleLarge, color = TextMain)
                                Text("${owned.values.count { it.foil }} foil · ✨ $shards shards (spare copies craft missing cards)", color = Muted, style = MaterialTheme.typography.bodySmall)
                            }
                            Text("📒", fontSize = 34.sp)
                        }
                        XpBar(if (pool.isEmpty()) 0f else owned.size.toFloat() / pool.size)
                        if (shards >= com.emotionalleaves.gamelibrary.data.SHARDS_PER_PACK) SoftButton("✨ Trade ${com.emotionalleaves.gamelibrary.data.SHARDS_PER_PACK} shards for a pack", Modifier.fillMaxWidth()) {
                            state.scope.launch {
                                if (withContext(Dispatchers.IO) { repo.tradeShardsForPack() }) { state.sfx.play("claim", 0.6f); state.toast("Traded! A fresh pack is waiting 🃏") }
                            }
                        }
                        // Side by side when there's room; stacked on a narrow phone or with large text, so neither gets cut off.
                        com.emotionalleaves.gamelibrary.ui.ButtonPair(
                            { m -> PrimaryButton(if (packs > 0) "Open packs ($packs)" else "Get packs", m) { state.push(Screen.Packs) } },
                            { m -> SoftButton("🤺 Duel", m) { state.push(Screen.Duel) } }, secondWeight = 0.7f)
                    }
                    CardBackPicker(state)
                    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("📚 Sets ${sets.count { it.complete }}/${sets.size}", setsView, Gold) { setsView = !setsView; filter = null }
                        Chip("All", filter == null && !setsView) { filter = null; setsView = false }
                        Cards.Rarity.entries.reversed().forEach { r -> Chip(r.label, filter == r, Color(r.color)) { filter = if (filter == r) null else r; setsView = false } }
                    }
                    if (dlc.isNotEmpty() && filter == null && !setsView) Glass(padding = 12.dp) {
                        Text("🧩 ${dlc.size} expansion card${if (dlc.size == 1) "" else "s"} · DLC you own", color = TextMain, style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            dlc.forEach { (parent, d) ->
                                Column(Modifier.width(120.dp).pressable { state.push(Screen.Game(parent)) }) {
                                    Box(Modifier.fillMaxWidth().aspectRatio(184f / 69f).clip(RoundedCornerShape(8.dp))
                                        .border(2.dp, Brush.linearGradient(listOf(Gold, Color(0xFFF472B6), Color(0xFF22D3EE))), RoundedCornerShape(8.dp))) {
                                        Cover(d.appid, d.name ?: "", Modifier.fillMaxSize(), wide = true, small = true, radius = 8.dp)
                                    }
                                    Text(d.name ?: (games.firstOrNull { it.appid == parent }?.name ?: "") + " DLC", color = Muted, style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    if (setsView) Text("Collect every card of a genre to complete its set: +${Cards.SET_PACKS} packs each.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    else if (collected.isEmpty()) Text(if (owned.isEmpty()) "Open your first pack to start your collection!" else "No cards of this rarity yet.", color = Muted)
                }
            }
            if (setsView) items(sets, key = { "set:" + it.group }, span = { GridItemSpan(maxLineSpan) }) { s -> SetRow(state, s, owned, { detail = it }) { missing = it } }
            else items(collected, key = { it.appid }) { g ->
                val c = owned.getValue(g.appid)
                GameCard(g, Modifier.animateItem().pressable { detail = g }, foil = c.foil, copies = c.copies, width = 108.dp, lively = false)
            }
        }
    }
    detail?.let { g -> CardDetail(state, g, owned[g.appid]) { detail = null } }
    missing?.let { g -> CraftDialog(state, g, shards) { missing = null } }
}

@Composable
private fun CraftDialog(state: AppState, g: GameView, shards: Int, onClose: () -> Unit) {
    val p = LocalPalette.current
    val cost = Cards.craftCost(Cards.rarity(g))
    Dialog(onClose) {
        Column(Modifier.clip(RoundedCornerShape(26.dp)).background(p.surface).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.graphicsLayer { alpha = 0.55f }) { GameCard(g, width = 150.dp) }
            Text("You don't have ${g.name} yet", style = MaterialTheme.typography.titleMedium, color = TextMain, textAlign = TextAlign.Center)
            Text("Craft it with ✨ $cost shards (you have $shards), or play it: a new game you try earns a pack.", color = Muted,
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            PrimaryButton(if (shards >= cost) "Craft for $cost ✨" else "Need ${cost - shards} more ✨", Modifier.fillMaxWidth(), enabled = shards >= cost) {
                state.scope.launch {
                    if (withContext(Dispatchers.IO) { state.repo.craft(g.appid) }) {
                        state.sfx.play("claim"); state.confetti.burst(50); state.goldToast = "Crafted ${g.name}! ✨"
                        state.reward(withContext(Dispatchers.IO) { state.repo.progress.evaluate(state.repo.gameMap()) })
                        onClose()
                    }
                }
            }
            SoftButton("Play it instead", Modifier.fillMaxWidth()) { onClose(); state.push(Screen.Play(null, g.appid)) }
        }
    }
}

/** Big card you can tilt with your finger: the foil shimmer follows. */
@Composable
private fun CardDetail(state: AppState, g: GameView, card: Repo.OwnedCard?, onClose: () -> Unit) {
    var tilt by remember { mutableStateOf(Offset.Zero) }
    var back by remember { mutableStateOf(false) }
    val flip by animateFloatAsState(if (back) 180f else 0f, spring(dampingRatio = 0.7f, stiffness = 220f), label = "flip")
    val rx by animateFloatAsState(-tilt.y * 0.06f, spring(), label = "rx")
    val ry by animateFloatAsState(tilt.x * 0.06f, spring(), label = "ry")
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 200f)) }
    val rarity = Cards.rarity(g)
    val rc = Color(rarity.color)
    val shot = androidx.compose.ui.graphics.rememberGraphicsLayer()
    Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            LightRays(rc, Modifier.size(560.dp).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha; alpha = enter.value }, intensity = 0.35f + rarity.ordinal * 0.18f)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.graphicsLayer {
                    rotationX = rx.coerceIn(-18f, 18f); rotationY = ry.coerceIn(-18f, 18f) + flip + (1f - enter.value) * 90f
                    scaleX = 0.6f + 0.4f * enter.value; scaleY = 0.6f + 0.4f * enter.value; cameraDistance = 12f * density
                }.pointerInput(Unit) { detectDragGestures(onDragEnd = { tilt = Offset.Zero }) { ch, d -> ch.consume(); tilt += d } }
                    .pressable { back = !back; state.sfx.play("flip", 0.6f) }) {
                    if (flip <= 90f) Box(Modifier.recordInto(shot)) {
                        GameCard(g, foil = card?.foil == true, copies = card?.copies ?: 0, width = 270.dp, tilt = tilt)
                    }
                    else Box(Modifier.graphicsLayer { rotationY = 180f }) { CardStats(g, card, 270.dp) }
                }
                Text("Drag to tilt · tap to turn it over", color = Muted, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Game page") { onClose(); state.push(Screen.Game(g.appid)) }
                    SoftButton("Share") { if (!back) shareCard(state, shot) }
                    PrimaryButton("Play", Modifier.width(104.dp)) { onClose(); state.push(Screen.Play(null, g.appid)) }
                }
            }
        }
    }
}

/** The back of a card: its stats, like a real trading card. */
@Composable
private fun CardStats(g: GameView, card: Repo.OwnedCard?, width: Dp) {    com.emotionalleaves.gamelibrary.ui.OverArt {   // a dark card: light text in every mode

    val rarity = Cards.rarity(g)
    val rc = Color(rarity.color)
    val shape = RoundedCornerShape(width * 0.08f)
    val next = Cards.Rarity.entries.getOrNull(rarity.ordinal + 1)
    val nextAt = when (next) { Cards.Rarity.UNCOMMON -> 2; Cards.Rarity.RARE -> 10; Cards.Rarity.EPIC -> 50; Cards.Rarity.LEGENDARY -> 150; else -> null }
    Column(Modifier.width(width).aspectRatio(0.69f).shadow(20.dp, shape, ambientColor = rc, spotColor = rc).clip(shape)
        .background(Brush.linearGradient(listOf(Color(0xFF1E1844), Color(0xFF0D0A22), rc.copy(alpha = 0.5f)))).border(3.dp, rc, shape).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(g.name, color = TextMain, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("${"★".repeat(rarity.stars)} ${rarity.label}${if (card?.foil == true) " · Foil" else ""}", color = rc, style = MaterialTheme.typography.titleSmall)
        @Composable fun stat(k: String, v: String) = Row(Modifier.fillMaxWidth()) {
            Text(k, color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f)); Text(v, color = TextMain, style = MaterialTheme.typography.titleSmall)
        }
        stat("⚡ Power", "${Cards.power(g)}")
        stat("⏱ Played", if (g.playtime > 0) Logic.fmtHours(g.playtime) else "Not yet")
        stat("🗂 Genre", g.group)
        stat("📇 Copies", "${card?.copies ?: 0}" + if (card?.foil != true) " / ${Cards.COPIES_FOR_FOIL} for foil" else "")
        card?.let { stat("📅 Collected", java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy").format(java.time.Instant.ofEpochSecond(it.firstAt).atZone(java.time.ZoneId.systemDefault()))) }
        Spacer(Modifier.weight(1f))
        Text(if (next != null && nextAt != null) "Evolves to ${next.label} at ${nextAt} h played." else "Maximum rarity reached ✨",
            color = Gold, style = MaterialTheme.typography.labelLarge)
    }
    }
}

// ------------------------------------------------------------------ daily draw (Today)
/** One free card a day. Shown until you flip it; after that it stays face-up until you leave Today. */
@Composable
fun DailyDrawCard(state: AppState, ready: Boolean) {
    // [ready] comes from Today's snapshot, so the card doesn't rebuild on every data change.
    val repo = state.repo
    var pull by remember { mutableStateOf<Pair<Cards.Pull, Boolean>?>(null) }
    if (!ready && pull == null) return
    val haptic = LocalHapticFeedback.current
    val p = LocalPalette.current
    Glass(glow = pull?.let { Color(it.first.rarity.color) } ?: p.accent2) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val got = pull
            if (got == null) {
                // The waiting card wiggles (read while drawing, so only its layer moves); calm visuals hold it still.
                val calm = com.emotionalleaves.gamelibrary.ui.LocalCalm.current
                val wig = if (calm) null else rememberInfiniteTransition(label = "dd")
                val w = wig?.animateFloat(-4f, 4f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "w")
                Box(Modifier.graphicsLayer { rotationZ = w?.value ?: 0f }.pressable {
                    state.scope.launch {
                        val r = withContext(Dispatchers.IO) { repo.dailyDraw() } ?: return@launch
                        pull = r
                        val big = r.first.rarity >= Cards.Rarity.EPIC || r.first.foil
                        state.sfx.play(if (r.first.rarity == Cards.Rarity.LEGENDARY) "legendary" else if (big) "levelup" else "sparkle", 0.55f)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (big) state.confetti.burst(70)
                        state.reward(withContext(Dispatchers.IO) { repo.progress.evaluate(repo.gameMap()) })
                    }
                }) { CardBack(84.dp, p.accent2) }
            } else {
                FlipCard(got.first, true, got.second, 0) {}
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (got == null) "🎴 Daily draw" else "${got.first.rarity.label}${if (got.first.foil) " foil" else ""}!", style = MaterialTheme.typography.titleMedium,
                    color = if (got == null) TextMain else Color(got.first.rarity.color))
                Text(if (got == null) "One free card, every day. Tap it to flip." else if (got.second) "${got.first.game.name} joins your binder." else "Another copy of ${got.first.game.name}. Three make it foil.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
                if (got != null) Text("Next one tomorrow ✨", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun SetRow(state: AppState, s: Cards.SetProgress, owned: Map<Int, Repo.OwnedCard>, onCard: (GameView) -> Unit, onMissing: (GameView) -> Unit) {
    val c = Color(Genres.color(s.group))
    Glass(glow = if (s.complete) Gold else null, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.group, color = TextMain, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (s.complete) "✓ Complete" else "${s.have}/${s.total}", color = if (s.complete) Gold else Muted, style = MaterialTheme.typography.labelLarge)
        }
        XpBar(s.have.toFloat() / s.total, height = 6.dp)
        Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            s.games.take(24).forEach { g ->
                val have = g.appid in owned
                Box(Modifier.width(52.dp).aspectRatio(0.69f).clip(RoundedCornerShape(6.dp)).background(if (have) c.copy(alpha = 0.3f) else TextMain.copy(alpha = 0.05f))
                    .border(1.5.dp, if (have) c else TextMain.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                    .pressable { if (have) onCard(g) else onMissing(g) }, contentAlignment = Alignment.Center) {
                    if (have) Cover(g.appid, g.name, Modifier.fillMaxSize(), radius = 6.dp) else Text("?", color = Muted, fontSize = 20.sp)
                }
            }
        }
    }
}


/** Pick the design on the back of your cards (new ones unlock as you level up). */
@Composable
private fun CardBackPicker(state: AppState) {
    val lv by rememberIO(state.repo.version.collectAsState().value, null as Pair<Int, Set<String>>?) { state.repo.progress.level().level to state.repo.journey.ownedBacks() }
    val (level, ownedBacks) = lv ?: return   // wait for your level, so nothing flashes as locked
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Card backs", color = Muted, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CARD_SKINS.filter { it.level < JOURNEY_ONLY || it.id in ownedBacks }.forEach { sk ->   // Journey backs show once earned
                val open = level >= sk.level || sk.id in ownedBacks
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable {
                    if (!open) state.toast("${sk.name} unlocks at level ${sk.level}.")
                    else { state.cardSkin = sk.id; state.scope.launch(Dispatchers.IO) { state.repo.db.set("card_back", sk.id) }; state.sfx.play("flip", 0.5f) }
                }) {
                    Box(Modifier.graphicsLayer { alpha = if (open) 1f else 0.45f }.then(if (state.cardSkin == sk.id) Modifier.border(2.dp, TextMain, RoundedCornerShape(6.dp)) else Modifier)) {
                        CardBack(44.dp, Color(sk.border), sk)
                    }
                    Text(if (open) sk.name else "🔒 Lv ${sk.level}", color = if (open) TextMain else Muted, fontSize = 10.sp)
                }
            }
        }
    }
}


/**
 * Your best cards on a turning 3D carousel: the centre card faces you and glows, neighbours swing away into depth,
 * with a soft reflection underneath. Swipe through; tap the front card to pick it up.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CardCarousel(cards: List<GameView>, owned: Map<Int, Repo.OwnedCard>, onOpen: (GameView) -> Unit) {
    val pager = androidx.compose.foundation.pager.rememberPagerState { cards.size }
    val current = cards[pager.currentPage.coerceIn(0, cards.size - 1)]
    val glow by androidx.compose.animation.animateColorAsState(Color(Cards.rarity(current).color), tween(500), label = "glow")
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
        LightRays(glow, Modifier.fillMaxSize(), intensity = 0.5f)
        // Fixed page width so the card is always full size, centred whatever the screen width.
        val pageW = 168.dp
        androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = ((maxWidth - pageW) / 2).coerceAtLeast(0.dp)),
            pageSize = androidx.compose.foundation.pager.PageSize.Fixed(pageW), pageSpacing = (-28).dp, beyondViewportPageCount = 2) { i ->
            val g = cards[i]
            Box(Modifier.fillMaxSize().zIndex(-kotlin.math.abs(pager.currentPage - i).toFloat()), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.graphicsLayer {
                    // Offset from the centre, in pages (fractional while swiping): drives the swing, depth and fade.
                    val o = ((pager.currentPage - i) + pager.currentPageOffsetFraction).coerceIn(-2f, 2f)
                    val a = kotlin.math.abs(o)
                    rotationY = o * 38f
                    cameraDistance = 14f * density
                    scaleX = 1f - 0.16f * a; scaleY = scaleX
                    alpha = 1f - 0.35f * a
                    translationY = a * 10.dp.toPx()
                }.pressable { if (i == pager.currentPage) onOpen(g) }) {
                    GameCard(g, foil = owned[g.appid]?.foil == true, width = 150.dp, lively = i == pager.currentPage)
                    // Reflection: the card mirrored below, fading into the floor.
                    Box(Modifier.width(150.dp).height(44.dp).clipToBounds()) {
                        Box(Modifier.graphicsLayer { scaleY = -1f; alpha = 0.22f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = size.height - 44.dp.toPx(), endY = size.height),
                                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                            }.wrapContentHeight(Alignment.Top, unbounded = true)) {
                            GameCard(g, foil = false, width = 150.dp, lively = false)
                        }
                    }
                }
            }
        }
        Text("${pager.currentPage + 1} / ${cards.size}", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.BottomCenter))
    }
}
