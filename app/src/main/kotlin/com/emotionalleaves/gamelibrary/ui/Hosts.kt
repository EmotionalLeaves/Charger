package com.emotionalleaves.gamelibrary.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay

val TIER_COLORS = mapOf("Bronze" to Color(0xFFD97706), "Silver" to Color(0xFFCBD5E1), "Gold" to Color(0xFFFBBF24))

@Composable
fun ToastHost(state: AppState) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 84.dp, start = 16.dp, end = 16.dp), contentAlignment = Alignment.BottomCenter) {
        val t = state.toast
        AnimatedVisibility(t != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            if (t != null) {
                LaunchedEffect(t) { delay(if (t.second != null) 5000 else 3200); if (state.toast === t) state.toast = null }
                Row(
                    Modifier.fillMaxWidth().shadow(12.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(p.cardHi)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(t.first, color = TextMain, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    t.second?.let { undo -> TextButton(onClick = { undo(); state.toast = null }) { Text("Undo", color = p.accent2) } }
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 8.dp, start = 16.dp, end = 16.dp), contentAlignment = Alignment.TopCenter) {
        val g = state.goldToast
        AnimatedVisibility(g != null, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            if (g != null) {
                LaunchedEffect(g) { delay(3000); if (state.goldToast === g) state.goldToast = null }
                Row(
                    Modifier.shadow(16.dp, RoundedCornerShape(20.dp), ambientColor = Gold, spotColor = Gold).clip(RoundedCornerShape(20.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFFFDE68A), GoldFill))).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("✨", fontSize = 18.sp)
                    Text(g, color = Color(0xFF1A1033), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun CelebrationHost(state: AppState) {
    val c = state.celebrations.firstOrNull() ?: return
    if (c is Celebration.LevelUp) { LevelUpCinematic(state, c); return }
    if (c is Celebration.Showcase) { com.emotionalleaves.gamelibrary.ui.screens.NewForYou(state, c); return }
    val p = LocalPalette.current
    val glow = when (c) { is Celebration.LevelUp -> Gold; is Celebration.Badge -> Color(c.badge.color); else -> p.accent2 }
    Dialog(onDismissRequest = { state.celebrations.removeAt(0) }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        val pop = remember(c) { Animatable(0.6f) }
        LaunchedEffect(c) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 300f)) }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        // God-rays behind every celebration, in its colour.
        LightRays(glow, Modifier.size(560.dp).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha; alpha = ((pop.value - 0.6f) / 0.4f).coerceIn(0f, 1f) }, intensity = if (c is Celebration.Message) 0.5f else 1f)
        Column(
            Modifier.padding(horizontal = 28.dp).widthIn(max = 380.dp).scale(pop.value).shadow(24.dp, RoundedCornerShape(28.dp), ambientColor = p.accent, spotColor = p.accent)
                .clip(RoundedCornerShape(28.dp)).background(Brush.verticalGradient(listOf(p.cardHi, p.card)))
                .border(1.5.dp, p.accent.copy(alpha = 0.6f), RoundedCornerShape(28.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // On a small phone or with large text the middle scrolls, so the button below is always on screen.
            Column(Modifier.weight(1f, fill = false).verticalScroll(androidx.compose.foundation.rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (c) {
                is Celebration.LevelUp -> {
                    Text("LEVEL UP!", style = MaterialTheme.typography.headlineLarge, color = Gold)
                    val spin = remember(c) { Animatable(-360f) }
                    LaunchedEffect(c) { spin.animateTo(0f, tween(1100, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
                    Box(
                        Modifier.size(120.dp).graphicsLayer { rotationY = spin.value; cameraDistance = 12f * density }
                            .shadow(28.dp, CircleShape, ambientColor = Gold, spotColor = Gold).clip(CircleShape)
                            .background(Brush.radialGradient(listOf(Color(0xFFFDE68A), GoldFill, Color(0xFFD97706)))).holoFoil(true),
                        contentAlignment = Alignment.Center,
                    ) { Text("${c.level.level}", style = MaterialTheme.typography.displayLarge, color = Color(0xFF1A1033)) }
                    Text(c.level.title, style = MaterialTheme.typography.headlineSmall, color = TextMain)
                    Text("You earned this just by playing. Enjoy it.", color = Muted, textAlign = TextAlign.Center)
                    if (c.packs > 0) Text("🃏 +${c.packs} card pack${if (c.packs > 1) "s" else ""}", color = TextMain, style = MaterialTheme.typography.titleMedium)
                    if (c.unlockedSkins.isNotEmpty()) Text("🃏 New card back: ${c.unlockedSkins.joinToString()} (Cards tab)", color = p.accent2, textAlign = TextAlign.Center)
                    // New colour themes, with a one-tap try-on.
                    THEMES.filter { it.name in c.unlockedThemes }.forEach { t ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(TextMain.copy(alpha = 0.13f)).pressable {
                            state.themeName = t.name; state.repo.db.set("theme", t.name); state.sfx.play("sparkle", 0.5f)
                        }.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.size(34.dp).clip(CircleShape).background(Brush.linearGradient(listOf(t.accent, t.accent2))))
                            Text("🎨 New theme: ${t.name}", color = TextMain, modifier = Modifier.weight(1f))
                            Text(if (state.themeName == t.name) "On ✓" else "Try it", color = p.accent2, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                is Celebration.Badge -> {
                    Text("NEW TROPHY", style = MaterialTheme.typography.labelLarge, color = readable(Color(c.badge.color)))
                    Medal(c.badge, true, 110)
                    Text(c.badge.name, style = MaterialTheme.typography.headlineSmall, color = TextMain)
                    Text(c.badge.desc, color = Muted, textAlign = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(c.badge.tier.uppercase(), style = MaterialTheme.typography.labelSmall, color = Color(0xFF1A1033),
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(TIER_COLORS.getValue(c.badge.tier)).padding(horizontal = 8.dp, vertical = 2.dp))
                        if (c.badge.xp > 0) XpPill(c.badge.xp)
                        Text("+🃏", color = TextMain, style = MaterialTheme.typography.labelMedium)
                    }
                }
                is Celebration.Message -> {
                    Text(c.title, style = MaterialTheme.typography.headlineSmall, color = TextMain, textAlign = TextAlign.Center)
                    Text(c.text, color = Muted, textAlign = TextAlign.Center)
                }
                is Celebration.WhatsNew -> {
                    Text(if (c.lately) "What's new lately\u00A0✨" else if (c.entries.size > 1) "${c.entries.size} updates since you last looked\u00A0✨" else "What's new\u00A0✨",
                        style = MaterialTheme.typography.headlineSmall, color = TextMain, textAlign = TextAlign.Center)
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        c.entries.forEach { e ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${e.title}\u00A0\u00A0·\u00A0\u00A0${e.version}", color = p.accent2, style = MaterialTheme.typography.titleSmall)
                                e.lines.filterNot { it.startsWith("Includes everything") }.forEach { l -> Text(l, color = Muted, style = MaterialTheme.typography.bodySmall) }
                                // Jump straight to anything this update mentions.
                                // Matched on the update's title, so a passing mention of another screen doesn't get a button.
                                val text = e.title.lowercase()
                                com.emotionalleaves.gamelibrary.ui.screens.FEATURES.filter { f -> f.name.lowercase() in text || f.name.lowercase().removePrefix("your ") in text }.distinctBy { it.name }.take(2).forEach { f ->
                                    Text("${f.emoji} Open ${f.name} ›", color = Gold, style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).pressable { state.celebrations.removeAt(0); f.open(state) }.padding(vertical = 4.dp))
                                }
                            }
                        }
                    }
                }
                is Celebration.Showcase -> {}
                is Celebration.PetGrew -> {
                    val P = com.emotionalleaves.gamelibrary.domain.Pet
                    val stageName = P.STAGES[c.stage]
                    val f = P.form(c.form)
                    val grew = c.grew
                    Text(when {
                        !grew -> "✨ ${c.name} found their style: ${f.name}"
                        c.stage == 1 -> "${c.name} hatched!"
                        else -> "${c.name} grew!"
                    }, style = MaterialTheme.typography.headlineSmall, color = TextMain, textAlign = TextAlign.Center)
                    com.emotionalleaves.gamelibrary.ui.screens.PetCreature(c.stage, c.hue, com.emotionalleaves.gamelibrary.domain.Pet.Mood.Happy, c.level, Modifier.size(150.dp),
                        form = c.form, bounceKey = 1)
                    Text(when {
                        c.stage == 1 -> "Say hello to your new $stageName. It grows as you keep playing."
                        !grew -> "${f.emoji} Inspired by ${f.vibe}. You can switch looks any time: long-press ${c.name} on Today."
                        c.found -> "${c.name} is now a $stageName, and found their style: ${f.emoji} ${f.name}, inspired by ${f.vibe}. Long-press them on Today to switch looks."
                        else -> "${c.name} is now a $stageName."
                    }, color = Muted, textAlign = TextAlign.Center)
                }
            }
            }
            PrimaryButton(if (c is Celebration.LevelUp) "Yay!" else "Nice!", Modifier.fillMaxWidth()) { state.celebrations.removeAt(0) }
            (c as? Celebration.Message)?.undo?.let { (label, act) ->
                androidx.compose.material3.TextButton({ state.celebrations.removeAt(0); act() }, Modifier.fillMaxWidth()) { Text(label, color = Muted) }
            }
        }
        }
    }
}

@Composable
fun Medal(b: com.emotionalleaves.gamelibrary.domain.Gamify.Badge, earned: Boolean, size: Int = 58, shine: Boolean = true) {
    val c = Color(b.color)
    Box(
        Modifier.size(size.dp).then(if (earned) Modifier.shadow(14.dp, CircleShape, ambientColor = c, spotColor = c) else Modifier).clip(CircleShape)
            .background(if (earned) Brush.radialGradient(listOf(c, c.copy(alpha = 0.35f))) else Brush.radialGradient(listOf(TextMain.copy(0.08f), TextMain.copy(0.04f))))
            .border(3.dp, if (earned) TIER_COLORS.getValue(b.tier) else Soft.copy(alpha = 0.3f), CircleShape)
            .then(if (earned && shine) Modifier.holoFoil(b.tier == "Gold") else Modifier),
        contentAlignment = Alignment.Center,
    ) { Text(b.emoji, fontSize = (size * 0.48f).sp, modifier = Modifier.graphicsLayer { alpha = if (earned) 1f else 0.35f }) }
}


/**
 * Level up, full screen: the dark falls, two shockwaves ring out, the new level number spins in on a gold medal,
 * your new title types itself out, and the rewards slide up one by one.
 */
@Composable
private fun LevelUpCinematic(state: AppState, c: Celebration.LevelUp) {
    val p = LocalPalette.current
    val dim = remember(c) { Animatable(0f) }
    val ring = remember(c) { Animatable(0f) }
    val medal = remember(c) { Animatable(0f) }
    val spin = remember(c) { Animatable(-540f) }
    var typed by remember(c) { mutableStateOf(0) }
    var shown by remember(c) { mutableStateOf(0) }
    val lines = remember(c) {
        buildList {
            add("You earned this just by playing. Enjoy it.")
            if (c.packs > 0) add("🃏 +${c.packs} card pack${if (c.packs > 1) "s" else ""}")
            c.unlockedSkins.forEach { add("🃏 New card back: $it") }
            c.unlockedThemes.forEach { add("🎨 New theme: $it") }
        }
    }
    val calm = LocalCalm.current
    LaunchedEffect(c) {
        if (calm) {   // Calm visuals: everything appears with a simple fade, no spin or shockwaves.
            spin.snapTo(0f); ring.snapTo(1f); typed = c.level.title.length
            launch { dim.animateTo(1f, tween(300)) }
            medal.animateTo(1f, tween(400))
            shown = lines.size
            return@LaunchedEffect
        }
        launch { dim.animateTo(1f, tween(350)) }
        kotlinx.coroutines.delay(200)
        launch { ring.animateTo(1f, tween(1300, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) }
        launch { medal.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 160f)) }
        spin.animateTo(0f, tween(1200, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        Haptics.legendary(state.context)
        for (i in 1..c.level.title.length) { typed = i; kotlinx.coroutines.delay(35) }
        for (i in 1..lines.size) { kotlinx.coroutines.delay(220); shown = i }
    }
    Dialog(onDismissRequest = { state.celebrations.removeAt(0) }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { OverArt {   // a dark stage in every mode
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = dim.value }.background(Brush.radialGradient(listOf(p.accentDeep.copy(alpha = 0.92f), Color(0xF20D0A22)))),
            contentAlignment = Alignment.Center) {
            LightRays(Gold, Modifier.fillMaxSize(), intensity = 1.1f)
            Canvas(Modifier.fillMaxSize()) {
                val t = ring.value
                if (t in 0.001f..0.999f) for (k in 0..1) {
                    val tk = ((t - k * 0.15f) / 0.85f).coerceIn(0f, 1f)
                    if (tk > 0f) drawCircle(GoldFill.copy(alpha = (1f - tk) * 0.8f), size.maxDimension * 0.7f * tk, center, style = androidx.compose.ui.graphics.drawscope.Stroke((22f - 18f * tk) * density))
                }
            }
            ScaleDownToFit(Modifier.systemBarsPadding()) {
            Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("LEVEL UP", style = MaterialTheme.typography.headlineLarge, color = Gold, modifier = Modifier.graphicsLayer {
                    alpha = medal.value.coerceIn(0f, 1f); translationY = (1f - medal.value) * -40.dp.toPx()
                })
                Box(Modifier.size(170.dp).graphicsLayer { scaleX = medal.value; scaleY = medal.value; rotationY = spin.value; cameraDistance = 12f * density }
                    .shadow(40.dp, CircleShape, ambientColor = Gold, spotColor = Gold).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color(0xFFFDE68A), GoldFill, Color(0xFFB45309)))).holoFoil(true),
                    contentAlignment = Alignment.Center) {
                    Text("${c.level.level}", style = MaterialTheme.typography.displayLarge, color = Color(0xFF1A1033), fontSize = 76.sp)
                }
                Text(c.level.title.take(typed), style = MaterialTheme.typography.headlineSmall, color = TextMain, textAlign = TextAlign.Center)
                lines.forEachIndexed { i, l ->
                    val vis by androidx.compose.animation.core.animateFloatAsState(if (shown > i) 1f else 0f, tween(350), label = "l$i")
                    Text(l, color = if (i == 0) Muted else TextMain, textAlign = TextAlign.Center, style = if (i == 0) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                        modifier = Modifier.graphicsLayer { alpha = vis; translationY = (1f - vis) * 24.dp.toPx() })
                }
                THEMES.filter { it.name in c.unlockedThemes }.forEach { t ->
                    SoftButton(if (state.themeName == t.name) "🎨 ${t.name} is on ✓" else "🎨 Try ${t.name} now", Modifier.fillMaxWidth()) {
                        state.themeName = t.name; state.repo.db.set("theme", t.name); state.sfx.play("sparkle", 0.5f)
                    }
                }
                PrimaryButton("Yay!", Modifier.fillMaxWidth().graphicsLayer { alpha = if (shown >= 1) 1f else 0f }, enabled = shown >= 1) { state.celebrations.removeAt(0) }
            }
            }
        }
    } }
}

