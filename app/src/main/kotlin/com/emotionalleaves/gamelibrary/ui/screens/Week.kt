package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.WeekStory
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.FitText
import com.emotionalleaves.gamelibrary.ui.ScaleDownToFit
import com.emotionalleaves.gamelibrary.ui.GameLogo
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.recordInto
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How long each slide stays before moving on by itself (not in calm mode). */
internal const val WEEK_SLIDE_MS = 5000f

private enum class WeekSlide { Hours, Top, Sessions, Cards, Xp, Ach, Pet, Next }

/** Bold, warm gradients, one per kind of slide. */
private fun slideColors(s: WeekSlide, quiet: Boolean): List<Color> = when (s) {
    WeekSlide.Hours -> if (quiet) listOf(Color(0xFF0B1033), Color(0xFF27237A), Color(0xFF4C3A9E)) else listOf(Color(0xFF4C1D95), Color(0xFF7C3AED), Color(0xFFDB2777))
    WeekSlide.Top -> listOf(Color(0xFF831843), Color(0xFFDB2777), Color(0xFFF59E0B))
    WeekSlide.Sessions -> listOf(Color(0xFF0F766E), Color(0xFF0EA5E9), Color(0xFF6366F1))
    WeekSlide.Cards -> listOf(Color(0xFFB45309), Color(0xFFF59E0B), Color(0xFFEC4899))
    WeekSlide.Xp -> listOf(Color(0xFF312E81), Color(0xFF8B5CF6), Color(0xFF22D3EE))
    WeekSlide.Ach -> listOf(Color(0xFF7C2D12), Color(0xFFEA580C), Color(0xFFFBBF24))
    WeekSlide.Pet -> listOf(Color(0xFF065F46), Color(0xFF10B981), Color(0xFF38BDF8))
    WeekSlide.Next -> listOf(Color(0xFF1E1B4B), Color(0xFF6D28D9), Color(0xFFEC4899))
}

private fun slidesFor(w: WeekStory): List<WeekSlide> = buildList {
    add(WeekSlide.Hours)
    if (w.top != null) add(WeekSlide.Top)
    if (w.sessions > 0 || w.moodChecks > 0) add(WeekSlide.Sessions)
    if (w.packs > 0 || w.draws > 0 || w.newCards > 0) add(WeekSlide.Cards)
    if (w.xp > 0) add(WeekSlide.Xp)
    if (w.achievements > 0) add(WeekSlide.Ach)
    add(WeekSlide.Pet)
    add(WeekSlide.Next)
}

private fun weekRange(w: WeekStory): String {
    val f = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    val last = w.start.plusDays(6)
    val r = if (w.start.month == last.month) "${w.start.format(f)} – ${last.dayOfMonth}" else "${w.start.format(f)} – ${last.format(f)}"
    return r.replace(' ', '\u00A0')   // a date range never breaks across lines ("Nov 30 –" / "Dec 6")
}

/**
 * "Your week": a full-screen, tap-through story of the past week. Tap right for the next slide, left to go back,
 * hold to pause. Every number is framed kindly; a quiet week is a restful one.
 */
@Composable
fun WeekScreen(state: AppState) = com.emotionalleaves.gamelibrary.ui.ForceDark { WeekScreenBody(state) }

/** Dark by design: stays dark in the light mode too (see ForceDark). */
@Composable
private fun WeekScreenBody(state: AppState) {
    val repo = state.repo
    val calm = LocalCalm.current
    val version by repo.version.collectAsState()
    val weeks by rememberIO(version, null as Pair<WeekStory, WeekStory>?) {
        val today = LocalDate.now()
        WeekStory.of(repo, WeekStory.lastCompleted(today)) to WeekStory.of(repo, WeekStory.monday(today))
    }
    val both = weeks ?: run { Box(Modifier.fillMaxSize().background(Brush.linearGradient(slideColors(WeekSlide.Hours, false)))); return }
    // Last week by default; if it was empty but this week isn't, start with this one.
    var showCurrent by rememberSaveable { mutableStateOf<Boolean?>(null) }
    // Decide the default once, so a sync arriving mid-story can't switch weeks under you.
    LaunchedEffect(Unit) { if (showCurrent == null) showCurrent = both.first.quiet && !both.second.quiet }
    val current = showCurrent ?: (both.first.quiet && !both.second.quiet)
    val w = if (current) both.second else both.first
    val pet by rememberIO(version, null as com.emotionalleaves.gamelibrary.data.Repo.PetState?) { if (repo.db.bool("pet_hidden")) null else runCatching { repo.pet() }.getOrNull() }
    val slides = remember(w, pet) { slidesFor(w).filter { it != WeekSlide.Pet || pet != null } }

    var index by rememberSaveable(current) { mutableIntStateOf(0) }
    if (index > slides.lastIndex) index = slides.lastIndex
    val fill = remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    fun go(i: Int) { if (i < 0) { fill.floatValue = 0f; return }; if (i > slides.lastIndex) return; fill.floatValue = 0f; index = i }
    // The bar fills over a few seconds, then the next slide comes. Paused while a finger is down; never in calm mode.
    LaunchedEffect(index, held, calm, slides.size) {
        if (calm || held) return@LaunchedEffect
        var last = -1L
        while (fill.floatValue < 1f) withInfiniteAnimationFrameMillis { t ->
            if (last >= 0) fill.floatValue = (fill.floatValue + (t - last) / WEEK_SLIDE_MS).coerceAtMost(1f)
            last = t
        }
        if (index < slides.lastIndex) go(index + 1)
    }

    val slide = slides[index]
    val colors = slideColors(slide, w.quiet)
    val c0 by animateColorAsState(colors[0], tween(500), label = "c0")
    val c1 by animateColorAsState(colors[1], tween(500), label = "c1")
    val c2 by animateColorAsState(colors[2], tween(500), label = "c2")
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()

    Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.linearGradient(listOf(c0, c1, c2), Offset.Zero, Offset(size.width * 0.6f, size.height))) }) {
        Drift(Modifier.fillMaxSize(), calm)
        // Tap zones sit behind the slide, so buttons on it still get their taps.
        Row(Modifier.fillMaxSize()) {
            TapZone(Modifier.weight(1f), "Previous slide", { held = it }) { go(index - 1) }
            TapZone(Modifier.weight(2f), "Next slide", { held = it }) { go(index + 1) }
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Segmented bars, like stories.
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                slides.indices.forEach { k ->
                    Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.3f)).drawBehind {
                        val f = when { k < index -> 1f; k > index -> 0f; calm -> 1f; else -> fill.floatValue }
                        drawRect(Color.White, size = Size(size.width * f, size.height))
                    })
                }
            }
            // On a narrow phone (or with large text) the week switch gets its own line, so the title isn't squeezed to "Your …".
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val roomy = maxWidth / androidx.compose.ui.platform.LocalDensity.current.fontScale >= 360.dp
                Column {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            FitText("Your week", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            FitText(if (w.current) "So far · ${weekRange(w)}" else weekRange(w), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall, maxLines = 2)
                        }
                        if (roomy) WhichWeek(current) { if (it != current) { fill.floatValue = 0f; showCurrent = it } }
                        com.emotionalleaves.gamelibrary.ui.IconTap("Back", onClick = { state.pop() }) {
                            Icon(Icons.Rounded.Close, null, tint = Color.White)
                        }
                    }
                    if (!roomy) Box(Modifier.padding(start = 16.dp, top = 2.dp)) { WhichWeek(current) { if (it != current) { fill.floatValue = 0f; showCurrent = it } } }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 26.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                // Big numbers and long lines can outgrow a small screen (or large text): then the slide shrinks to fit.
                ScaleDownToFit { key(current, slide) {
                    Enter(calm) {
                        when (slide) {
                            WeekSlide.Hours -> HoursSlide(w)
                            WeekSlide.Top -> TopSlide(w)
                            WeekSlide.Sessions -> SessionsSlide(w)
                            WeekSlide.Cards -> CardsSlide(w)
                            WeekSlide.Xp -> XpSlide(w)
                            WeekSlide.Ach -> AchSlide(w)
                            WeekSlide.Pet -> PetSlide(w, pet!!)
                            WeekSlide.Next -> NextSlide(state, w, layer)
                        }
                    }
                } }
            }
            if (slide != WeekSlide.Next && index == 0) Text(if (calm) "Tap to go on" else "Tap to go on · hold to pause", color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 14.dp))
        }
    }
}

@Composable
private fun TapZone(modifier: Modifier, label: String, onHold: (Boolean) -> Unit, onTap: () -> Unit) {
    // The gesture lives across slides and weeks, so it must always call the latest lambdas.
    val tap by androidx.compose.runtime.rememberUpdatedState(onTap)
    val hold by androidx.compose.runtime.rememberUpdatedState(onHold)
    Box(modifier.fillMaxHeight().semantics { contentDescription = label; onClick { tap(); true } }.pointerInput(Unit) {
        detectTapGestures(
            onPress = { hold(true); try { tryAwaitRelease() } finally { hold(false) } },
            onLongPress = { },   // holding just pauses; letting go doesn't skip
            onTap = { tap() },
        )
    })
}

@Composable
private fun WhichWeek(current: Boolean, onPick: (Boolean) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.25f)).padding(3.dp)) {
        listOf(false to "Last week", true to "This week").forEach { (v, label) ->
            Text(label, color = if (v == current) Color.Black else Color.White, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.clip(RoundedCornerShape(15.dp)).background(if (v == current) Color.White else Color.Transparent)
                    .pressable { onPick(v) }.padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

/** The punchy entrance: a springy rise and scale (calm: a plain fade). */
@Composable
private fun Enter(calm: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { if (calm) a.animateTo(1f, tween(300)) else a.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 180f)) }
    Column(Modifier.fillMaxWidth().graphicsLayer {
        val v = a.value
        alpha = v.coerceIn(0f, 1f)
        if (!calm) { val s = 0.82f + 0.18f * v; scaleX = s; scaleY = s; translationY = (1f - v) * 60.dp.toPx() }
    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

/** A number that counts up from zero. */
@Composable
private fun CountUp(target: Float, fontSize: Int = 96, delayMs: Int = 150, format: (Float) -> String = { "%,d".format(it.toInt()) }) {
    val calm = LocalCalm.current
    val v = remember { Animatable(if (calm) target else 0f) }
    LaunchedEffect(target) { if (!calm) v.animateTo(target, tween(1300, delayMs, FastOutSlowInEasing)) }
    Text(format(v.value), color = Color.White, fontSize = fontSize.sp, lineHeight = (fontSize * 1.05f).sp, fontWeight = FontWeight.Black,
        style = MaterialTheme.typography.displayLarge, textAlign = TextAlign.Center)
}

@Composable private fun Kicker(t: String) = Text(t.uppercase(), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge,
    letterSpacing = 2.sp, textAlign = TextAlign.Center)
@Composable private fun Headline(t: String) = Text(t, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
@Composable private fun Body(t: String) = Text(t, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)

/** A frosted pill for small facts. */
@Composable
private fun Fact(emoji: String, text: String) {
    Row(Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(emoji, fontSize = 18.sp); Text(text, color = Color.White, style = MaterialTheme.typography.titleSmall)
    }
}

private fun hoursNumber(min: Int): Pair<Float, String> = if (min >= 60) min / 60f to "hours played" else min.toFloat() to "minutes played"
private fun fmtNum(isHours: Boolean, target: Float): (Float) -> String = { v -> if (isHours && target < 10f) "%.1f".format(v) else "%,d".format(Math.round(v)) }

@Composable
private fun HoursSlide(w: WeekStory) {
    if (w.minutes == 0) {
        Text("🌙", fontSize = 110.sp)
        Kicker(if (w.current) "This week so far" else "Last week")
        Headline(w.hoursLine())
        Body(w.hoursSub())
        return
    }
    Kicker(if (w.current) "This week so far" else "Last week you played")
    val (n, unit) = hoursNumber(w.minutes)
    CountUp(n, format = fmtNum(w.minutes >= 60, n))
    Text(unit, color = Color.White, style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(4.dp))
    DayBars(w.days, Modifier.fillMaxWidth().height(120.dp))
    Spacer(Modifier.height(4.dp))
    Headline(w.hoursLine())
    Body(w.hoursSub())
}

/** Seven little bars, Monday to Sunday, growing in one after another. */
@Composable
private fun DayBars(days: List<Int>, modifier: Modifier) {
    val calm = LocalCalm.current
    val grow = remember { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(Unit) { if (!calm) grow.animateTo(1f, tween(1100, 250, FastOutSlowInEasing)) }
    val max = (days.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val slot = size.width / 7f
            val bw = slot * 0.56f
            val r = CornerRadius(bw / 2.5f)
            days.forEachIndexed { i, m ->
                // Each bar starts a little after the one before it.
                val g = ((grow.value * 1.6f) - i * 0.1f).coerceIn(0f, 1f)
                val h = if (m == 0) 4.dp.toPx() else (size.height * m / max).coerceAtLeast(6.dp.toPx()) * g
                val x = slot * i + (slot - bw) / 2
                drawRoundRect(Color.White.copy(alpha = if (m == 0) 0.25f else 0.9f), Offset(x, size.height - h), Size(bw, h), r)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TopSlide(w: WeekStory) {
    val (g, m) = w.top ?: return
    Kicker("Your game of the week")
    val calm = LocalCalm.current
    val pop = remember { Animatable(if (calm) 1f else 0.6f) }
    LaunchedEffect(Unit) { if (!calm) pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 160f)) }
    Box(Modifier.fillMaxWidth().aspectRatio(1.25f).graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = (1f - pop.value) * -8f }
        .clip(RoundedCornerShape(28.dp)).border(2.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(28.dp))) {
        HeroArt(g, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.75f)))))
        GameLogo(g.appid, g.name, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp), maxHeight = 84.dp,
            textStyle = MaterialTheme.typography.headlineMedium, centered = true)
    }
    Spacer(Modifier.height(2.dp))
    val (n, unit) = hoursNumber(m)
    CountUp(n, fontSize = 64, delayMs = 400, format = { v -> fmtNum(m >= 60, n)(v) + if (m >= 60) " h" else " min" })
    Body(if (unit == "hours played") "with ${g.name} ${if (w.current) "so far this week" else "last week"}." else "with ${g.name}. Short and sweet.")
    val others = w.games.drop(1).take(3)
    if (others.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Also:", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
        others.forEach { (o, _) -> Cover(o.appid, o.name, Modifier.size(64.dp, 30.dp), wide = true, small = true, radius = 6.dp) }
    }
}

@Composable
private fun SessionsSlide(w: WeekStory) {
    Kicker("In the app")
    if (w.sessions > 0) {
        CountUp(w.sessions.toFloat())
        Headline(if (w.sessions == 1) "session started" else "sessions started")
        Body(if (w.sessionGames > 1) "Across ${w.sessionGames} different games. Starting is the hardest part, and you did it." else "Starting is the hardest part, and you did it.")
    } else {
        Text("💭", fontSize = 96.sp)
        Headline("You checked in with yourself")
    }
    if (w.moodChecks > 0) Fact("💭", "${w.moodChecks} mood check-in${if (w.moodChecks == 1) "" else "s"}")
    w.moodLift?.let { l ->
        Body(when {
            l >= 0.5 -> "You tended to feel better after playing ${Logic.MOOD_FACES[3]}"
            l > -0.5 -> "Playing kept you steady. Noticing how you feel is a skill."
            else -> "Some sessions were hard going. Thanks for being honest with yourself 💜"
        })
    }
}

@Composable
private fun CardsSlide(w: WeekStory) {
    Kicker("Your collection")
    CardFan()
    if (w.packs > 0) {
        CountUp(w.packs.toFloat(), fontSize = 80)
        Headline(if (w.packs == 1) "pack opened" else "packs opened")
    } else Headline("Cards found their way to you")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (w.cardsPulled > 0) Fact("🃏", "${w.cardsPulled} pulled")
        if (w.newCards > 0) Fact("✨", "${w.newCards} new")
        if (w.draws > 0) Fact("🌅", "${w.draws} draw${if (w.draws == 1) "" else "s"}")
    }
}

/** Three cards fanning out. */
@Composable
private fun CardFan() {
    val calm = LocalCalm.current
    val open = remember { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(Unit) { if (!calm) open.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 140f)) }
    Box(Modifier.size(200.dp, 150.dp), contentAlignment = Alignment.Center) {
        listOf(-1, 1, 0).forEach { k ->
            Box(Modifier.size(84.dp, 120.dp).graphicsLayer {
                rotationZ = k * 16f * open.value; translationX = k * 46.dp.toPx() * open.value; translationY = if (k == 0) 0f else 10.dp.toPx() * open.value
            }.clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(
                if (k == 0) listOf(Color(0xFFFDE68A), Color(0xFFF59E0B), Color(0xFFEC4899)) else listOf(Color(0xFFFFFFFF), Color(0xFFE9D5FF)),
            )).border(2.dp, Color.White, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Text(if (k == 0) "★" else "🎮", fontSize = 30.sp, color = if (k == 0) Color.White else Color(0xFF7C3AED))
            }
        }
    }
}

@Composable
private fun XpSlide(w: WeekStory) {
    Kicker("Experience")
    CountUp(w.xp.toFloat(), format = { "+%,d".format(it.toInt()) })
    Headline("XP earned")
    val lv = w.levelAfter
    // The bar fills from where you started the week (from empty if you levelled up).
    val calm = LocalCalm.current
    val from = if (w.levelsGained > 0) 0f else w.levelBefore.frac
    val bar = remember { Animatable(if (calm) lv.frac else from) }
    LaunchedEffect(Unit) { if (!calm) bar.animateTo(lv.frac, tween(1200, 500, FastOutSlowInEasing)) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = 0.22f)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Level ${lv.level}", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(lv.title, color = Gold, style = MaterialTheme.typography.titleSmall)
        }
        Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = 0.2f)).drawBehind {
            drawRoundRect(Brush.horizontalGradient(listOf(GoldFill, Color.White)), size = Size(size.width * bar.value, size.height), cornerRadius = CornerRadius(size.height / 2))
        })
        Text("${lv.into} / ${lv.needed} XP to level ${lv.level + 1}", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
    }
    if (w.levelsGained > 0) Fact("⬆️", if (w.levelsGained == 1) "You levelled up!" else "Up ${w.levelsGained} levels!")
    else Body("XP only ever goes up. Nothing resets.")
}

@Composable
private fun AchSlide(w: WeekStory) {
    Kicker("Achievements")
    val calm = LocalCalm.current
    val spin = remember { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(Unit) { if (!calm) spin.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 120f)) }
    Box(contentAlignment = Alignment.Center) {
        if (!calm) com.emotionalleaves.gamelibrary.ui.LightRays(Gold, Modifier.size(220.dp), intensity = 0.7f)
        Text("🏅", fontSize = 96.sp, modifier = Modifier.graphicsLayer { scaleX = spin.value; scaleY = spin.value; rotationZ = (1f - spin.value) * 180f })
    }
    CountUp(w.achievements.toFloat(), fontSize = 80, delayMs = 300)
    Headline(if (w.achievements == 1) "achievement unlocked" else "achievements unlocked")
    w.achTop?.let { Body("Most of them in ${it.name}.") }
}

@Composable
private fun PetSlide(w: WeekStory, pet: Repo.PetState) {
    Kicker("Your companion")
    PetCreature(pet.stage, pet.hue, pet.mood, pet.level, Modifier.size(220.dp), hat = pet.hat, form = pet.form)
    Headline(pet.name)
    Body(w.petLine(pet.name))
}

@Composable
private fun NextSlide(state: AppState, w: WeekStory, layer: androidx.compose.ui.graphics.layer.GraphicsLayer) {
    Kicker(if (w.current) "So far, so good" else "That was your week")
    // The bit that gets shared: a tidy summary card.
    Column(Modifier.fillMaxWidth().recordInto(layer).clip(RoundedCornerShape(26.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF312E81), Color(0xFF7C3AED), Color(0xFFDB2777))))
        .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(26.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("My week${if (w.current) " so far" else ""} · ${weekRange(w)}", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        // Hours first, then the best of the rest (no zeros on a card you might share).
        fun pl(n: Int, one: String, many: String) = if (n == 1) one else many
        val stats = (listOf((if (w.minutes > 0) Logic.fmtHours(w.minutes) else "🌙") to (if (w.minutes > 0) "played" else "a restful week")) + listOfNotNull(
            ("${w.sessions}" to pl(w.sessions, "session", "sessions")).takeIf { w.sessions > 0 },
            ("+${w.xp}" to "XP").takeIf { w.xp > 0 },
            ("${w.achievements}" to pl(w.achievements, "achievement", "achievements")).takeIf { w.achievements > 0 },
            ("${w.playDays}" to pl(w.playDays, "day played", "days played")).takeIf { w.playDays > 1 },
            ("${w.games.size}" to pl(w.games.size, "game", "games")).takeIf { w.games.size > 1 },
            ("${w.packs}" to pl(w.packs, "pack opened", "packs opened")).takeIf { w.packs > 0 },
        )).take(4)
        stats.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (v, k) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.14f)).padding(12.dp)) {
                        Text(v, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, maxLines = 1)
                        FitText(k, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium, maxLines = 2)
                    }
                }
            }
        }
        w.top?.let { (g, _) -> Text("⭐ Game of the week: ${g.name}", color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Text("Game Library", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
    }
    val g = w.next
    if (g != null) {
        Spacer(Modifier.height(2.dp))
        Kicker("Next week")
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.22f)).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(g.appid, g.name, Modifier.size(96.dp, 45.dp), wide = true, small = true, radius = 8.dp)
            Column(Modifier.weight(1f)) {
                Text(g.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(w.nextWhy, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
        }
        PrimaryButton("▶  Play 15 min", Modifier.fillMaxWidth()) { state.push(Screen.Play(null, g.appid)) }
    }
    Text("📤  Share your week", color = Color.White, style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.18f)).pressable { shareCard(state, layer) }
            .padding(horizontal = 22.dp, vertical = 12.dp))
}

/** Soft glowing orbs drifting behind the slides (still in calm mode). */
@Composable
private fun Drift(modifier: Modifier, calm: Boolean) {
    val clock = remember { mutableFloatStateOf(0f) }
    if (!calm) LaunchedEffect(Unit) {
        val t0 = withInfiniteAnimationFrameMillis { it }
        var last = -1000L
        while (true) withInfiniteAnimationFrameMillis { if (it - last >= 33) { last = it; clock.floatValue = (it - t0) / 1000f } }
    }
    Canvas(modifier) {
        val t = clock.floatValue
        for (i in 0 until 6) {
            val sx = ((i * 0.37f + 0.1f) % 1f)
            val sy = ((i * 0.61f + 0.15f) % 1f)
            val x = size.width * (sx + 0.06f * kotlin.math.sin(t * 0.25f + i))
            val y = size.height * (sy + 0.05f * kotlin.math.cos(t * 0.2f + i * 1.7f))
            val r = size.minDimension * (0.22f + 0.08f * (i % 3))
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.12f), Color.Transparent), Offset(x, y), r), r, Offset(x, y))
        }
    }
}

