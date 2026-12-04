package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.loadYearStory
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.Trophies
import com.emotionalleaves.gamelibrary.domain.YearStory
import com.emotionalleaves.gamelibrary.domain.YearStory.Slide
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.FitText
import com.emotionalleaves.gamelibrary.ui.GameLogo
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LightRays
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.ScaleDownToFit
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.recordInto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * "Your year in games": a full-screen, tap-through story (tap right for the next slide, left to go back, swipe down or
 * ✕ to close; a right tap on the poster at the end closes it too), ending in a poster you can share. Worked out once,
 * off the main thread, by [loadYearStory]; slides with nothing to say are left out, and a quiet year gets a short,
 * gentle version. No timer: every slide waits for you. Years with history can be switched at the top.
 */
@Composable
fun WrappedScreen(state: AppState) = com.emotionalleaves.gamelibrary.ui.ForceDark { WrappedScreenBody(state) }

/** Dark by design: stays dark in the light mode too (see ForceDark). */
@Composable
private fun WrappedScreenBody(state: AppState) {
    val repo = state.repo
    val calm = LocalCalm.current
    // null: the default year (the one that just ended, through February). The switch at the top picks another.
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    // Story and companion together, so the slide list never changes while you're in it. A failure is shown, never thrown.
    val loaded by rememberIO(chosen to attempt, null as Result<Pair<YearStory.Story, Repo.PetState?>>?) {
        runCatching {
            val story = loadYearStory(repo, chosen)
            story to (if (story.petName == null) null else runCatching { repo.pet() }.getOrNull())
        }
    }
    val data = loaded?.getOrNull()
    val failed = loaded?.isFailure == true
    val story = data?.first
    val pet = data?.second
    val slides = remember(story, pet) { story?.slides?.filter { it != Slide.Pet || pet != null }.orEmpty() }

    var index by rememberSaveable { mutableIntStateOf(0) }
    if (slides.isNotEmpty() && index > slides.lastIndex) index = slides.lastIndex
    // Past the last slide (the poster) the story closes.
    fun go(i: Int) { if (i in slides.indices) index = i else if (i > slides.lastIndex && slides.isNotEmpty()) state.pop() }
    val slide = slides.getOrNull(index) ?: if (failed) Slide.Quiet else Slide.Intro

    val colors = slideColors(slide)
    val c0 by animateColorAsState(colors[0], tween(600), label = "c0")
    val c1 by animateColorAsState(colors[1], tween(600), label = "c1")
    val c2 by animateColorAsState(colors[2], tween(600), label = "c2")
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()

    // Swipe down to close (while loading too): the story follows your finger, and springs back if you let go early.
    val drag = remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val closeAt = with(LocalDensity.current) { 140.dp.toPx() }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragEnd = {
                if (drag.floatValue > closeAt) state.pop()
                else scope.launch { animate(drag.floatValue, 0f, animationSpec = spring(stiffness = 400f)) { v, _ -> drag.floatValue = v } }
            },
            onDragCancel = { drag.floatValue = 0f },
            onVerticalDrag = { ch, dy -> ch.consume(); drag.floatValue = (drag.floatValue + dy).coerceAtLeast(0f) },
        )
    }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            val d = drag.floatValue
            translationY = d; val s = 1f - (d / size.height).coerceIn(0f, 1f) * 0.12f; scaleX = s; scaleY = s
            if (d > 0f) { clip = true; shape = RoundedCornerShape(28.dp) }
        }.drawBehind { drawRect(Brush.linearGradient(listOf(c0, c1, c2), Offset.Zero, Offset(size.width * 0.7f, size.height))) }) {
            Backdrop(motifFor(slide), calm, Modifier.fillMaxSize())
            // Tap zones sit behind the slide, so buttons on it still get their taps.
            if (story != null) Row(Modifier.fillMaxSize()) {
                YearTapZone(Modifier.weight(1f), "Previous slide") { go(index - 1) }
                YearTapZone(Modifier.weight(2f), if (index == slides.lastIndex) "Close" else "Next slide") { go(index + 1) }
            }
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                // Ticks at the top, like stories: done ones bright, the rest faint.
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (slides.isEmpty()) Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.3f)))
                    slides.indices.forEach { k ->
                        Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = if (k <= index) 0.95f else 0.3f)))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        FitText(story?.title() ?: "Your year in games", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        if (story != null) Text("${index + 1} of ${slides.size}", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                    }
                    if (story != null && story.years.size > 1) YearSwitch(story.year, story.years) { chosen = it; index = 0 }
                    com.emotionalleaves.gamelibrary.ui.IconTap("Close", onClick = { state.pop() }) { Icon(Icons.Rounded.Close, null, tint = Color.White) }
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 26.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                    when {
                        story == null -> if (failed) YearEnter(calm) { LoadFailed { attempt++ } }
                        slide == Slide.Poster -> key(story.year, slide) { PosterSlide(state, story, layer) { state.pop() } }
                        // Big numbers and long lines can outgrow a small screen (or large text): then the slide shrinks to fit.
                        else -> ScaleDownToFit { key(story.year, slide) { YearEnter(calm) { SlideBody(slide, story, pet) } } }
                    }
                }
                // The hint only shows on the first slide, but its line is always kept, so the slides don't shift down a little after it.
                if (story != null) FitText("Tap to go on · swipe down to close", Modifier.align(Alignment.CenterHorizontally).padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                    .graphicsLayer { alpha = if (index == 0) 1f else 0f }.then(if (index == 0) Modifier else Modifier.clearAndSetSemantics {}),
                    color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** "‹ 2026 ›": the years with history, one step at a time (an arrow only where there's a year to go to). */
@Composable
private fun YearSwitch(year: Int, years: List<Int>, pick: (Int) -> Unit) {
    val i = years.indexOf(year)
    Row(Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.16f)), verticalAlignment = Alignment.CenterVertically) {
        val prev = years.getOrNull(i - 1); val next = years.getOrNull(i + 1)
        com.emotionalleaves.gamelibrary.ui.IconTap(if (prev != null) "Show $prev" else "No earlier year", size = 36.dp, onClick = { prev?.let(pick) }) {
            Text("‹", color = Color.White.copy(alpha = if (prev != null) 1f else 0.3f), style = MaterialTheme.typography.titleMedium)
        }
        Text("$year", color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.semantics { contentDescription = "Showing $year" })
        com.emotionalleaves.gamelibrary.ui.IconTap(if (next != null) "Show $next" else "No later year", size = 36.dp, onClick = { next?.let(pick) }) {
            Text("›", color = Color.White.copy(alpha = if (next != null) 1f else 0.3f), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Loading went wrong: said gently, with a way to try again (and ✕ above to leave). */
@Composable
private fun LoadFailed(retry: () -> Unit) {
    Text("🧩", fontSize = 88.sp)
    YHeadline("Couldn't put your year together just now")
    YBody("Nothing's lost. Try again in a moment, or close this and come back whenever you like.")
    YPill("Try again", retry)
}

/** A frosted button on a slide. */
@Composable
private fun YPill(text: String, onClick: () -> Unit) {
    Text(text, color = Color.White, style = MaterialTheme.typography.titleSmall,
        textAlign = TextAlign.Center,
        modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.2f))
            .semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable(onClick).padding(horizontal = 24.dp, vertical = 13.dp))
}

@Composable
private fun ColumnScope.SlideBody(slide: Slide, s: YearStory.Story, pet: Repo.PetState?) {
    when (slide) {
        Slide.Intro -> IntroSlide(s)
        Slide.Hours -> HoursSlide(s)
        Slide.Played -> PlayedSlide(s)
        Slide.Goty -> GotySlide(s)
        Slide.Top -> TopSlide(s)
        Slide.Months -> MonthsSlide(s)
        Slide.Rhythm -> RhythmSlide(s)
        Slide.NewGames -> NewGamesSlide(s)
        Slide.Comeback -> ComebackSlide(s)
        Slide.Finished -> FinishedSlide(s)
        Slide.Achievements -> AchievementsSlide(s)
        Slide.Collection -> CollectionSlide(s)
        Slide.Pet -> pet?.let { PetYearSlide(s, it) }
        Slide.Quiet -> QuietSlide(s)
        Slide.Outro -> OutroSlide(s)
        Slide.Poster -> {}
    }
}

// ------------------------------------------------------------------ look and feel

/** Bold, warm gradients, one per kind of slide (dark at the top-left, so white text always reads). */
private fun slideColors(s: Slide): List<Color> = when (s) {
    Slide.Intro -> listOf(Color(0xFF1E1B4B), Color(0xFF6D28D9), Color(0xFFDB2777))
    Slide.Hours -> listOf(Color(0xFF4C1D95), Color(0xFF7C3AED), Color(0xFFEC4899))
    Slide.Played -> listOf(Color(0xFF134E4A), Color(0xFF0D9488), Color(0xFF6366F1))
    Slide.Goty -> listOf(Color(0xFF78350F), Color(0xFFD97706), Color(0xFFDB2777))
    Slide.Top -> listOf(Color(0xFF831843), Color(0xFFDB2777), Color(0xFFF59E0B))
    Slide.Months -> listOf(Color(0xFF0C4A6E), Color(0xFF0284C7), Color(0xFF8B5CF6))
    Slide.Rhythm -> listOf(Color(0xFF312E81), Color(0xFF4F46E5), Color(0xFF06B6D4))
    Slide.NewGames -> listOf(Color(0xFF065F46), Color(0xFF059669), Color(0xFF0EA5E9))
    Slide.Comeback -> listOf(Color(0xFF7C2D12), Color(0xFFEA580C), Color(0xFFDB2777))
    Slide.Finished -> listOf(Color(0xFF14532D), Color(0xFF16A34A), Color(0xFFEAB308))
    Slide.Achievements -> listOf(Color(0xFF7C2D12), Color(0xFFEA580C), Color(0xFFFBBF24))
    Slide.Collection -> listOf(Color(0xFF4A044E), Color(0xFFA21CAF), Color(0xFFF59E0B))
    Slide.Pet -> listOf(Color(0xFF065F46), Color(0xFF10B981), Color(0xFF38BDF8))
    Slide.Quiet -> listOf(Color(0xFF0B1033), Color(0xFF27237A), Color(0xFF4C3A9E))
    Slide.Outro -> listOf(Color(0xFF0F172A), Color(0xFF4338CA), Color(0xFFDB2777))
    Slide.Poster -> listOf(Color(0xFF1E1B4B), Color(0xFF581C87), Color(0xFF9D174D))
}

private enum class Motif { Orbs, Sparks, Rings, Stars, Waves, Snow }

private fun motifFor(s: Slide): Motif = when (s) {
    Slide.Intro, Slide.Quiet, Slide.Collection -> Motif.Stars
    Slide.Hours, Slide.NewGames, Slide.Finished -> Motif.Sparks
    Slide.Goty, Slide.Comeback, Slide.Achievements -> Motif.Rings
    Slide.Months, Slide.Top -> Motif.Waves
    Slide.Outro -> Motif.Snow
    Slide.Played, Slide.Rhythm, Slide.Pet, Slide.Poster -> Motif.Orbs
}

/**
 * Soft moving light behind each slide. One clock (about 30 updates a second, frame-clock based), read only while
 * drawing; brushes and positions are made once per size. Holds still in calm mode.
 */
@Composable
private fun Backdrop(motif: Motif, calm: Boolean, modifier: Modifier) {
    val clock = remember { mutableFloatStateOf(0f) }
    if (!calm) LaunchedEffect(Unit) {
        val t0 = withInfiniteAnimationFrameMillis { it }
        var last = -1000L
        while (true) withInfiniteAnimationFrameMillis { if (it - last >= 33) { last = it; clock.floatValue = (it - t0) / 1000f } }
    }
    Spacer(modifier.drawWithCache {
        val w = size.width; val h = size.height
        val orbR = size.minDimension * 0.42f
        val orb = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.13f), Color.Transparent), Offset.Zero, orbR)
        val ring = Stroke(1.5.dp.toPx())
        val dot = 1.6.dp.toPx()
        val waveBand = Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.08f), Color.Transparent), 0f, h * 0.18f)
        // Fixed scatter for stars, sparks and flakes (same every frame).
        val n = 44
        val sx = FloatArray(n) { ((it * 97) % 101) / 101f }
        val sy = FloatArray(n) { ((it * 53 + 17) % 89) / 89f }
        val sp = FloatArray(n) { 0.6f + ((it * 37) % 11) / 11f }
        onDrawBehind {
            val t = clock.floatValue
            when (motif) {
                Motif.Orbs -> for (i in 0 until 5) {
                    val x = w * (((i * 0.37f + 0.1f) % 1f) + 0.07f * sin(t * 0.25f + i))
                    val y = h * (((i * 0.61f + 0.15f) % 1f) + 0.05f * cos(t * 0.2f + i * 1.7f))
                    translate(x, y) { drawCircle(orb, orbR * (0.7f + 0.15f * (i % 3)), Offset.Zero) }
                }
                Motif.Sparks -> for (i in 0 until n) {
                    val y = 1f - ((t * 0.07f * sp[i] + sy[i]) % 1f)
                    drawCircle(Color.White.copy(alpha = 0.10f + 0.28f * sin(y * PI.toFloat())), dot * (1f + i % 3),
                        Offset(w * sx[i] + sin(y * 6f + i) * 12.dp.toPx(), h * y))
                }
                Motif.Rings -> {
                    val c = Offset(w / 2f, h * 0.42f)
                    for (i in 0 until 5) {
                        val k = ((t * 0.12f + i / 5f) % 1f)
                        drawCircle(Color.White.copy(alpha = 0.22f * (1f - k)), size.maxDimension * 0.75f * k, c, style = ring)
                    }
                    translate(c.x, c.y) { drawCircle(orb, orbR, Offset.Zero) }
                }
                Motif.Stars -> for (i in 0 until n) {
                    val tw = 0.5f + 0.5f * sin(t * (0.8f + sp[i]) + i * 1.3f)
                    drawCircle(Color.White.copy(alpha = 0.08f + 0.5f * tw * (i % 3 + 1) / 3f), dot * (0.6f + (i % 3) * 0.5f), Offset(w * sx[i], h * sy[i]))
                }
                Motif.Waves -> for (i in 0 until 4) {
                    val y = h * ((i * 0.27f + t * 0.03f) % 1.1f) - h * 0.09f
                    translate(0f, y) { drawRect(waveBand, size = Size(w, h * 0.18f)) }
                }
                Motif.Snow -> for (i in 0 until n) {
                    val y = (t * 0.035f * sp[i] + sy[i]) % 1f
                    drawCircle(Color.White.copy(alpha = 0.18f + 0.3f * ((i % 4) / 4f)), dot * (0.8f + (i % 4) * 0.4f),
                        Offset(w * sx[i] + sin(t * 0.6f + i) * 10.dp.toPx(), h * y))
                }
            }
        }
    })
}

@Composable
private fun YearTapZone(modifier: Modifier, label: String, onTap: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    Box(modifier.fillMaxHeight().semantics { contentDescription = label; onClick { tap(); true } }.pointerInput(Unit) { detectTapGestures(onTap = { tap() }) })
}

/** The entrance: a springy rise and scale (calm: a plain fade). */
@Composable
private fun YearEnter(calm: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { if (calm) a.animateTo(1f, tween(300)) else a.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = 170f)) }
    Column(Modifier.fillMaxWidth().graphicsLayer {
        val v = a.value
        alpha = v.coerceIn(0f, 1f)
        if (!calm) { val s = 0.84f + 0.16f * v; scaleX = s; scaleY = s; translationY = (1f - v) * 60.dp.toPx() }
    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

/** A number that counts up from zero. */
@Composable
private fun YearCount(target: Float, fontSize: Int = 96, delayMs: Int = 150, format: (Float) -> String = { "%,d".format(Math.round(it)) }) {
    val calm = LocalCalm.current
    val v = remember { Animatable(if (calm) target else 0f) }
    LaunchedEffect(target) { if (!calm) v.animateTo(target, tween(1300, delayMs, FastOutSlowInEasing)) }
    Text(format(v.value), color = Color.White, fontSize = fontSize.sp, lineHeight = (fontSize * 1.05f).sp, fontWeight = FontWeight.Black,
        style = MaterialTheme.typography.displayLarge, textAlign = TextAlign.Center, maxLines = 1)
}

@Composable private fun YKicker(t: String) = Text(t.uppercase(), color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.labelLarge,
    letterSpacing = 2.sp, textAlign = TextAlign.Center)
@Composable private fun YHeadline(t: String) = Text(t, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
@Composable private fun YBody(t: String) = Text(t, color = Color.White.copy(alpha = 0.86f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)

/** A frosted pill for small facts. */
@Composable
private fun YFact(emoji: String, text: String, modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(emoji, fontSize = 18.sp); Text(text, color = Color.White, style = MaterialTheme.typography.titleSmall)
    }
}

private fun pl(n: Int, one: String, many: String) = if (n == 1) one else many

/** Big year numerals with a soft gold shine. */
@Composable
private fun YearNumerals(year: Int, fontSize: Int) {
    Text("$year", fontSize = fontSize.sp, lineHeight = (fontSize * 1.02f).sp, fontWeight = FontWeight.Black, maxLines = 1,
        style = TextStyle(brush = Brush.linearGradient(listOf(Color.White, Color(0xFFFDE68A), Gold))), textAlign = TextAlign.Center)
}

// ------------------------------------------------------------------ slides

@Composable
private fun IntroSlide(s: YearStory.Story) {
    val calm = LocalCalm.current
    Box(contentAlignment = Alignment.Center) {
        if (!calm) LightRays(Color.White, Modifier.size(260.dp), intensity = 0.35f)
        Text("🎁", fontSize = 84.sp)
    }
    YKicker(if (s.partial) "Your year so far" else "Your year in games")
    YearNumerals(s.year, 104)
    YBody(s.introLine())
}

@Composable
private fun HoursSlide(s: YearStory.Story) {
    YKicker(s.hoursKicker())
    val hours = s.minutes >= 60
    val n = if (hours) s.minutes / 60f else s.minutes.toFloat()
    YearCount(n, format = { v -> if (hours && n < 10f) "%.1f".format(v) else "%,d".format(Math.round(v)) })
    Text(if (hours) "hours" else "minutes", color = Color.White, style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(4.dp))
    YHeadline(s.hoursLine())
    s.hoursSub()?.let { YBody(it) }
}

/** History too short for hours: what Steam says you played this year. */
@Composable
private fun PlayedSlide(s: YearStory.Story) {
    YKicker("This year you played")
    YearCount(s.played.size.toFloat())
    YHeadline(pl(s.played.size, "game", "different games"))
    CoverGrid(s.played.take(6))
    s.since?.let { YBody("Game Library has been keeping track since ${YearStory.monthName(it.month)}, so the hours will fill in from here.") }
}

@Composable
private fun CoverGrid(games: List<GameView>) {
    games.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            row.forEach { g -> Cover(g.appid, g.name, Modifier.weight(1f, fill = false).widthIn(max = 92.dp).aspectRatio(92f / 43f), wide = true, small = true, radius = 8.dp) }
        }
    }
}

@Composable
private fun GotySlide(s: YearStory.Story) {
    val (g, m) = s.goty ?: return
    YKicker("Your game of the year")
    val calm = LocalCalm.current
    val pop = remember { Animatable(if (calm) 1f else 0.6f) }
    LaunchedEffect(Unit) { if (!calm) pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 150f)) }
    Box(Modifier.fillMaxWidth().aspectRatio(1.25f).graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = (1f - pop.value) * -8f }
        .clip(RoundedCornerShape(28.dp)).border(2.dp, Gold.copy(alpha = 0.8f), RoundedCornerShape(28.dp))) {
        HeroArt(g, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.75f)))))
        Text("👑", fontSize = 34.sp, modifier = Modifier.align(Alignment.TopStart).padding(12.dp))
        GameLogo(g.appid, g.name, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp), maxHeight = 84.dp,
            textStyle = MaterialTheme.typography.headlineMedium, centered = true)
    }
    YearCount(if (m >= 60) m / 60f else m.toFloat(), fontSize = 60, delayMs = 400,
        format = { v -> (if (m in 60 until 600) "%.1f".format(v) else "%,d".format(Math.round(v))) + if (m >= 60) " h" else " min" })
    YBody(if (m >= 60) "with ${g.name}. What a year together." else "with ${g.name}. Short and sweet.")
}

@Composable
private fun TopSlide(s: YearStory.Story) {
    YKicker("Your top games")
    val calm = LocalCalm.current
    val max = (s.top.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
    s.top.forEachIndexed { i, (g, m) ->
        val a = remember { Animatable(if (calm) 1f else 0f) }
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(130L * i); a.animateTo(1f, tween(450)) }
        Row(Modifier.fillMaxWidth().graphicsLayer { alpha = a.value; translationX = (1f - a.value) * 160.dp.toPx() }.clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.22f)).drawBehind {
                // A soft bar behind each row, as long as its share of the year's play.
                drawRect(Color.White.copy(alpha = 0.10f), size = Size(size.width * (m.toFloat() / max) * a.value, size.height))
            }.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${i + 1}", color = if (i == 0) Gold else Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, modifier = Modifier.width(28.dp))
            Cover(g.appid, g.name, Modifier.size(80.dp, 37.dp), wide = true, small = true, radius = 6.dp)
            Column(Modifier.weight(1f)) {
                Text(g.name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Logic.fmtHours(m), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun MonthsSlide(s: YearStory.Story) {
    YKicker("Month by month")
    s.busiest?.let { (_, m) ->
        YearCount(if (m >= 60) m / 60f else m.toFloat(), fontSize = 72, format = { v -> "%,d".format(Math.round(v)) + if (m >= 60) " h" else " min" })
    }
    s.busiestLine()?.let { YHeadline(it) }
    val today = LocalDate.now()
    // Months before the history starts, or still to come, are drawn faint (never as "nothing").
    val faint = (1..12).map { mo -> (s.since != null && mo < s.since.monthValue) || (today.year == s.year && mo > today.monthValue) }
    MonthBars(s.months, faint, s.busiest?.first?.value?.minus(1), Modifier.fillMaxWidth().height(150.dp))
    if (s.since != null) YBody("Your history starts in ${YearStory.monthName(s.since.month)}, when you started using Game Library.")
}

/** Twelve bars, January to December, growing in one after another; the busiest one in gold. */
@Composable
private fun MonthBars(months: List<Int>, faint: List<Boolean>, best: Int?, modifier: Modifier) {
    val calm = LocalCalm.current
    val grow = remember { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(Unit) { if (!calm) grow.animateTo(1f, tween(1300, 250, FastOutSlowInEasing)) }
    val max = (months.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val slot = size.width / 12f
            val bw = slot * 0.62f
            val r = CornerRadius(bw / 2.5f)
            months.forEachIndexed { i, m ->
                val g = ((grow.value * 1.8f) - i * 0.07f).coerceIn(0f, 1f)
                val h = if (m == 0) 4.dp.toPx() else (size.height * m / max).coerceAtLeast(6.dp.toPx()) * g
                val x = slot * i + (slot - bw) / 2
                val c = when { i == best -> GoldFill; faint[i] -> Color.White.copy(alpha = 0.18f); m == 0 -> Color.White.copy(alpha = 0.28f); else -> Color.White.copy(alpha = 0.9f) }
                drawRoundRect(c, Offset(x, size.height - h), Size(bw, h), r)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D").forEach {
                Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RhythmSlide(s: YearStory.Story) {
    YKicker("Your rhythm")
    Text(s.timeOfDay?.emoji ?: "📅", fontSize = 88.sp)
    YHeadline(s.rhythmLine())
    s.weekday?.let { fav ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            java.time.DayOfWeek.entries.forEach { d ->
                val on = d == fav
                Box(Modifier.weight(1f, fill = false).widthIn(max = 34.dp).aspectRatio(1f).clip(CircleShape).background(if (on) Gold else Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Text(d.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), color = if (on) Color.Black else Color.White,
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    YBody("From the ${s.sessions} sessions you started in the app.")
    s.moodLift?.let { l ->
        if (l >= 0.5) YFact("😊", "You tended to feel better after playing")
        else if (l > -0.5) YFact("🌿", "Playing kept you steady")
    }
}

@Composable
private fun NewGamesSlide(s: YearStory.Story) {
    YKicker("New adventures")
    YearCount(s.newGames.size.toFloat())
    YHeadline(pl(s.newGames.size, "game you played for the first time", "games you played for the first time"))
    CoverFan(s.newGames.take(3))
    YBody(if (s.newGames.size == 1) "Starting something new takes courage. You did it." else "Every first time is a little discovery.")
}

/** Up to three wide covers fanning out. */
@Composable
private fun CoverFan(games: List<GameView>) {
    val calm = LocalCalm.current
    val open = remember { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(Unit) { if (!calm) open.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 140f)) }
    val ks = when (games.size) { 1 -> listOf(0); 2 -> listOf(-1, 1); else -> listOf(-1, 1, 0) }
    // Drawn back to front: the middle (first) game on top.
    val order = when (games.size) { 1 -> listOf(0); 2 -> listOf(1, 0); else -> listOf(1, 2, 0) }
    Box(Modifier.fillMaxWidth().height(130.dp), contentAlignment = Alignment.Center) {
        order.forEach { gi ->
            val k = ks[order.indexOf(gi)]
            val g = games[gi]
            Box(Modifier.size(170.dp, 80.dp).graphicsLayer {
                rotationZ = k * 9f * open.value; translationX = k * 62.dp.toPx() * open.value; translationY = if (k == 0) 0f else 14.dp.toPx() * open.value
            }.clip(RoundedCornerShape(12.dp)).border(2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(12.dp))) {
                Cover(g.appid, g.name, Modifier.fillMaxSize(), wide = true, radius = 12.dp)
            }
        }
    }
}

@Composable
private fun ComebackSlide(s: YearStory.Story) {
    val c = s.comeback ?: return
    YKicker("Welcome back")
    Text("🔁", fontSize = 64.sp)
    Box(Modifier.fillMaxWidth().aspectRatio(460f / 215f).clip(RoundedCornerShape(22.dp)).border(2.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(22.dp))) {
        Cover(c.game.appid, c.game.name, Modifier.fillMaxSize(), wide = true, radius = 22.dp)
    }
    // A short name stays on one line ("Portal" / "2" looks broken).
    YHeadline("You came back to ${c.game.name.let { if (it.length <= 18) it.replace(' ', ' ') else it }}")
    val away = c.awayDays?.let { d -> if (d >= 60) "after more than ${d / 30} months away" else "after a long break" } ?: "after a long break"
    YBody("$away. Old favourites are always waiting for you.")
    if (c.minutes >= 60) YFact("⏱️", "${Logic.fmtHours(c.minutes)} together this year")
}

@Composable
private fun FinishedSlide(s: YearStory.Story) {
    YKicker("Credits rolled")
    Text("🏁", fontSize = 80.sp)
    YearCount(s.finished.size.toFloat(), fontSize = 80)
    YHeadline(pl(s.finished.size, "game finished", "games finished"))
    CoverGrid(s.finished.take(6))
    YBody("Every ending is worth celebrating.")
}

@Composable
private fun AchievementsSlide(s: YearStory.Story) {
    YKicker("Achievements")
    val calm = LocalCalm.current
    val spin = remember { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(Unit) { if (!calm) spin.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 120f)) }
    Box(contentAlignment = Alignment.Center) {
        if (!calm) LightRays(Gold, Modifier.size(220.dp), intensity = 0.7f)
        Text("🏅", fontSize = 96.sp, modifier = Modifier.graphicsLayer { scaleX = spin.value; scaleY = spin.value; rotationZ = (1f - spin.value) * 180f })
    }
    YearCount(s.achievements.toFloat(), fontSize = 80, delayMs = 300)
    YHeadline(pl(s.achievements, "achievement unlocked", "achievements unlocked"))
    s.rarest?.let { (g, a) -> YBody("Your rarest: ${a.name} in ${g.name}, which ${Trophies.pctLabel(a.pct)} have.") }
}

@Composable
private fun CollectionSlide(s: YearStory.Story) {
    YKicker("Your collection grew")
    if (s.trophies.isNotEmpty()) {
        Text(s.trophies.take(8).joinToString(" ") { it.emoji }, fontSize = 40.sp, textAlign = TextAlign.Center, lineHeight = 52.sp)
        YHeadline("${s.trophies.size} ${pl(s.trophies.size, "trophy", "trophies")} for your shelf")
    } else Text("🃏", fontSize = 80.sp)
    val facts = listOfNotNull(
        ("🃏" to "${s.newCards} new ${pl(s.newCards, "card", "cards")}").takeIf { s.newCards > 0 },
        ("✨" to "${s.newFoils} shiny ${pl(s.newFoils, "foil", "foils")}").takeIf { s.newFoils > 0 },
        ("📦" to "${s.packs} ${pl(s.packs, "pack", "packs")} opened").takeIf { s.packs > 0 },
        ("🌟" to "${s.stars.size} season ${pl(s.stars.size, "star", "stars")}").takeIf { s.stars.isNotEmpty() },
        ("⚔️" to "${s.champions.size} Showdown ${pl(s.champions.size, "champion", "champions")}").takeIf { s.champions.isNotEmpty() },
    )
    facts.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { (e, t) -> YFact(e, t) } }
    }
    s.champions.firstOrNull()?.let { YBody("Latest champion: ${it.name}") }
}

@Composable
private fun PetYearSlide(s: YearStory.Story, pet: Repo.PetState) {
    YKicker("Your companion")
    PetCreature(pet.stage, pet.hue, pet.mood, pet.level, Modifier.size(210.dp), hat = pet.hat, form = pet.form)
    YHeadline(pet.name)
    s.petLine()?.let { YBody(it) }
    if (s.levelsGained > 0) YFact("⬆️", "Level ${s.levelStart.level} → ${s.levelEnd.level}")
}

@Composable
private fun QuietSlide(s: YearStory.Story) {
    if (s.fresh) {
        // The year has barely begun: nothing to look back on yet, and that's not "quiet".
        Text("🌱", fontSize = 110.sp)
        YHeadline("Your year's just getting started")
        YBody("Nothing to look back on yet, and that's perfect. Whatever you play next will show up here.")
        return
    }
    Text("🌙", fontSize = 110.sp)
    YHeadline("A quieter year in games")
    YBody("And that's completely okay. Rest, life and everything else count too. Your library will be right here, whenever you feel like it.")
}

@Composable
private fun OutroSlide(s: YearStory.Story) {
    YKicker(if (s.partial) "So far, so good" else "That was")
    YearNumerals(s.year, 96)
    YHeadline(if (s.quiet) "Thank you for being here" else "Thank you for playing")
    YBody(s.outroLine())
    Spacer(Modifier.height(6.dp))
    YFact("🖼️", "Next: your year on one page")
}

// ------------------------------------------------------------------ the poster

@Composable
private fun PosterSlide(state: AppState, s: YearStory.Story, layer: androidx.compose.ui.graphics.layer.GraphicsLayer, done: () -> Unit) {
    val name = remember { state.repo.persona }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FitBox(POSTER_W, POSTER_H, Modifier.weight(1f).fillMaxWidth()) { Poster(s, name, layer) }
        YPill("📤  Share your year") { shareYear(state, layer, s.year) }
        Text("Done", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).semantics { role = androidx.compose.ui.semantics.Role.Button }
                .pressable(done).padding(horizontal = 28.dp, vertical = 14.dp))
    }
}

private val POSTER_W = 360.dp
private val POSTER_H = 640.dp

/**
 * Lays [content] out at a fixed design size and shrinks it evenly to whatever room there is (never grows it), so the
 * poster looks the same on every phone and the shared picture is always the same shape.
 */
@Composable
private fun FitBox(w: Dp, h: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { ms, c ->
        val dw = w.roundToPx(); val dh = h.roundToPx()
        val p = ms.first().measure(Constraints.fixed(dw, dh))
        val k = minOf(1f, c.maxWidth.toFloat() / dw, if (c.hasBoundedHeight) c.maxHeight.toFloat() / dh else 1f)
        val ow = (dw * k).roundToInt().coerceIn(c.minWidth, c.maxWidth)
        val oh = (dh * k).roundToInt().coerceIn(c.minHeight, if (c.hasBoundedHeight) c.maxHeight else Int.MAX_VALUE)
        layout(ow, oh) { p.placeWithLayer((ow - dw) / 2, (oh - dh) / 2) { scaleX = k; scaleY = k } }
    }
}

/** The tall summary card, like a poster: this exact picture is what gets shared. Drawn at a fixed text size. */
@Composable
private fun Poster(s: YearStory.Story, name: String, layer: androidx.compose.ui.graphics.layer.GraphicsLayer) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, 1f)) {
        val shape = RoundedCornerShape(30.dp)
        Box(Modifier.fillMaxSize().recordInto(layer).clip(shape).drawWithCache {
            val bg = Brush.linearGradient(listOf(Color(0xFF1E1B4B), Color(0xFF6D28D9), Color(0xFFDB2777)), Offset.Zero, Offset(size.width, size.height))
            val glowR = size.width * 0.7f
            val glow = Brush.radialGradient(listOf(GoldFill.copy(alpha = 0.35f), Color.Transparent), Offset(size.width * 0.85f, size.height * 0.12f), glowR)
            val glow2 = Brush.radialGradient(listOf(Color(0xFF22D3EE).copy(alpha = 0.25f), Color.Transparent), Offset(0f, size.height * 0.95f), glowR)
            val stars = List(26) { Offset(size.width * (((it * 97) % 101) / 101f), size.height * (((it * 53 + 17) % 89) / 89f)) }
            val r = 1.4.dp.toPx()
            onDrawBehind {
                drawRect(bg); drawRect(glow); drawRect(glow2)
                stars.forEachIndexed { i, o -> drawCircle(Color.White.copy(alpha = 0.15f + 0.1f * (i % 4)), r * (1 + i % 2), o) }
            }
        }.border(1.dp, Color.White.copy(alpha = 0.35f), shape).padding(24.dp)) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FitText(if (name.isNotBlank()) "${name.uppercase()}'S YEAR IN GAMES" else "MY YEAR IN GAMES", color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp))
                Text("${s.year}", fontSize = 84.sp, lineHeight = 84.sp, fontWeight = FontWeight.Black, maxLines = 1,
                    style = TextStyle(brush = Brush.linearGradient(listOf(Color.White, Color(0xFFFDE68A), Gold))))
                if (s.minutes > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val hours = s.minutes >= 60
                    Text(if (hours) "%,d".format(s.minutes / 60) else "${s.minutes}", color = Color.White, fontSize = 46.sp, lineHeight = 46.sp, fontWeight = FontWeight.Black, maxLines = 1,
                        modifier = Modifier.alignByBaseline())
                    Text(if (hours) "hours played" else "minutes played", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleMedium, maxLines = 1,
                        modifier = Modifier.alignByBaseline())
                } else Text(if (s.fresh) "🌱 Just getting started" else if (s.quiet) "🌙 A restful year" else "🎮 A year of play", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                // The top three, as portrait covers.
                val three = (s.top.map { it.first } + s.played).distinctBy { it.appid }.take(3)
                if (three.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                    three.forEachIndexed { i, g ->
                        Column(Modifier.width(96.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box {
                                Cover(g.appid, g.name, Modifier.fillMaxWidth().aspectRatio(2f / 3f), radius = 10.dp)
                                Box(Modifier.padding(5.dp).size(22.dp).clip(CircleShape).background(if (i == 0) Gold else Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                                    Text("${i + 1}", color = if (i == 0) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                                }
                            }
                            Text(g.name, color = Color.White, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                YearStory.posterStats(s).chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (v, k) ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(v, color = Color.White, fontSize = 24.sp, lineHeight = 26.sp, fontWeight = FontWeight.Black, maxLines = 1)
                                Text(k, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                s.goty?.let { (g, _) -> Text("👑 Game of the year: ${g.name}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Game Library ✨", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(if (s.partial) "so far" else "${s.year} wrapped", color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
                }
            }
        }
    }
}

/** Shares the poster through Android's share sheet. The picture is taken first, before anything can release the layer. */
private fun shareYear(state: AppState, layer: androidx.compose.ui.graphics.layer.GraphicsLayer, year: Int) {
    state.scope.launch {
        val bmp: android.graphics.Bitmap? = runCatching { layer.toImageBitmap().asAndroidBitmap() }.getOrNull()
        val uri: android.net.Uri? = bmp?.let { b ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val dir = java.io.File(state.context.cacheDir, "share").apply { mkdirs() }
                    val f = java.io.File(dir, "my-$year-in-games.png")
                    f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    androidx.core.content.FileProvider.getUriForFile(state.context, state.context.packageName + ".files", f)
                }.getOrNull()
            }
        }
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).putExtra(android.content.Intent.EXTRA_TEXT, "My $year in games ✨")
        if (uri != null) send.setType("image/png").putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        else send.setType("text/plain")
        state.launchingExternal()
        state.context.startActivity(android.content.Intent.createChooser(send, "Share your year").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
