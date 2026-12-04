package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GreenFill
import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.loadInsights
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Insights
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.FitText
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Palette
import com.emotionalleaves.gamelibrary.ui.Placeholder
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.Soft
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * "Insights": a living dashboard of how you play. A play calendar, a river of genres, how games come and go, when you
 * like to play and your top games, each drawn by hand, growing in the first time it's shown (still in calm mode), and
 * tappable for a closer look. The numbers are worked out by [Insights]; this file only draws them.
 */
@Composable
fun InsightsScreen(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val all by rememberIO(version, null as Map<Insights.Range, Insights.Dashboard>?) { loadInsights(repo) }
    var range by rememberSaveable { mutableStateOf(Insights.Range.Year) }
    var openDay by remember { mutableStateOf<LocalDate?>(null) }
    // Which charts have already grown in (so scrolling back to one, or a new sync, doesn't replay it).
    val shown = remember { HashSet<String>() }
    val d = all?.get(range)
    // Each genre keeps its colour when the range changes (the twelve months' order first).
    val p = LocalPalette.current
    val groupColors = remember(all, p) {
        val series = seriesColors(p)
        val out = LinkedHashMap<String, Color>()
        all?.let { m -> (m[Insights.Range.Year]!!.river.groups + m[Insights.Range.Quarter]!!.river.groups).forEach { g ->
            if (g != Insights.OTHER && g !in out) out[g] = series.getOrNull(out.size) ?: series[out.size % series.size.coerceAtLeast(1)]
        } }
        out
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenBar(state, feature("insights").title)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item("intro") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("A gentle look at how you've been playing. No scores, no streaks, just patterns ✨", color = Muted, style = MaterialTheme.typography.bodyMedium)
                        Segmented(Insights.Range.entries.map { it.label }, range.ordinal, Modifier.fillMaxWidth()) { range = Insights.Range.entries[it] }
                    }
                }
                if (d == null) {
                    item("p1") { Placeholder(150.dp) }
                    item("p2") { Placeholder(230.dp) }
                    item("p3") { Placeholder(300.dp) }
                } else {
                    if (d.tiles.isNotEmpty()) item("tiles") { HeadlineTiles(d.tiles) }
                    item("calendar") { CalendarCard(d, openDay, reveal(shown, "cal:${d.range}")) { openDay = it } }
                    item("river") { RiverCard(d.river, d.range, groupColors, reveal(shown, "river:${d.range}")) }
                    item("flow") { FlowCard(d.flow, reveal(shown, "flow:${d.range}")) }
                    item("clock") { ClockCard(d, reveal(shown, "clock:${d.range}")) }
                    item("top") { TopCard(state, d.top, shown) }
                    item("feel") {
                        // 🌤️ The feelings side of the same mirror lives on its own page.
                        val f = feature("feel")
                        Glass(Modifier.fillMaxWidth(), padding = 14.dp, onClick = { f.open(state) }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(f.emoji, fontSize = 26.sp)
                                Column(Modifier.weight(1f)) {
                                    Text(f.name, color = TextMain, style = MaterialTheme.typography.titleMedium)
                                    Text("Which games tend to leave you feeling better, from your own check-ins", color = Muted, style = MaterialTheme.typography.bodySmall)
                                }
                                Text("›", color = Muted, fontSize = 22.sp)
                            }
                        }
                    }
                    item("foot") {
                        Text("How this works: Steam shares your total playtime at each sync, and the difference is spread evenly over the time in " +
                            "between, so days and hours are a fair estimate. Sessions you time in the app are exact. Nothing here is a score 💜",
                            color = Soft, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 4.dp))
                    }
                }
            }
        }
        DaySheet(state, openDay?.let { day -> d?.day(day) }) { openDay = null }
    }
}

// ------------------------------------------------------------------ shared bits

/** 0 → 1 the first time a chart is shown (straight to 1 in calm mode, or when it has been shown before). */
@Composable
private fun reveal(shown: MutableSet<String>, key: String): Animatable<Float, androidx.compose.animation.core.AnimationVector1D> {
    val calm = LocalCalm.current
    val a = remember(key) { Animatable(if (calm || key in shown) 1f else 0f) }
    LaunchedEffect(key, calm) {
        if (calm) a.snapTo(1f) else if (a.value < 1f) a.animateTo(1f, tween(1200, easing = FastOutSlowInEasing))
        shown += key
    }
    return a
}

/** Up to five clearly different series colours from the theme (its accents first), so every theme's charts look its own. */
internal fun seriesColors(p: Palette): List<Color> {
    val cands = listOf(p.accent, p.accent2, GoldFill, Color(0xFFF472B6), GreenFill, Color(0xFF60A5FA), Color(0xFFFB923C), Color(0xFFA78BFA), Color(0xFF2DD4BF))
    fun hsv(c: Color) = FloatArray(3).also { android.graphics.Color.colorToHSV(c.toArgb(), it) }
    val out = ArrayList<Color>()
    for (c in cands) {
        val h = hsv(c)
        if (h[1] < 0.25f) continue   // near-white accents (Midnight Gold) read as "Other"
        if (out.none { o -> val oh = hsv(o)[0]; minOf(kotlin.math.abs(oh - h[0]), 360f - kotlin.math.abs(oh - h[0])) < 26f }) out += c
        if (out.size == 5) break
    }
    return out.map { chartInk(it, p) }
}

/**
 * A colour for chart marks (bands, bars, dots): unchanged on dark pages; in the light mode deepened (same hue) until it
 * stands out from the white cards at 3:1, so bright gold, mint or peach don't fade into the page.
 */
internal fun chartInk(c: Color, p: Palette): Color =
    // Gold starts from a deeper amber (darkening bright gold itself turns it olive), as the light theme's own gold does.
    if (p.light) com.emotionalleaves.gamelibrary.ui.Shades.readable(if (c == GoldFill) Color(0xFFD97706) else c, listOf(p.card, p.bg),
        com.emotionalleaves.gamelibrary.ui.Shades.MIN_SOFT) else c

/** A pill of options, the chosen one lit with the theme's accent. */
@Composable
internal fun Segmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val p = LocalPalette.current
    val calm = LocalCalm.current
    // All the labels share one size: on a narrow phone with large text they step down together (each fitting on its
    // own left "This year" smaller than "All time" beside it).
    val style = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val natural = remember(options, style, measurer) { options.map { measurer.measure(it, style, maxLines = 1).size.width.toFloat() } }
    BoxWithConstraints(modifier) {
    val density = LocalDensity.current
    val room = with(density) { (maxWidth - 8.dp - 4.dp * (options.size - 1)).toPx() / options.size.coerceAtLeast(1) - 12.dp.toPx() }
    val scale = (natural.filter { it > 0f }.minOfOrNull { room / it } ?: 1f).coerceIn(0.7f, 1f)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.card.copy(alpha = 0.8f)).border(1.dp, p.line.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            val bg by animateColorAsState(if (on) p.accent.copy(alpha = 0.55f) else Color.Transparent, tween(if (calm) 0 else 250), label = "seg")
            Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp)).background(bg)
                .then(if (on) Modifier.border(1.dp, p.accent, RoundedCornerShape(12.dp)) else Modifier)
                .semantics { this.selected = on; role = Role.Tab }.pressable { onSelect(i) }.padding(horizontal = 6.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center) {
                Text(o, color = if (on) TextMain else Muted, style = style, fontSize = style.fontSize * scale, textAlign = TextAlign.Center, maxLines = 1,
                    softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    }
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) =
    Text(text, color = TextMain.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall, minLines = 2, modifier = modifier.fillMaxWidth())

@Composable
private fun Legend(color: Color, label: String, onClick: (() -> Unit)? = null, dim: Boolean = false) {
    Row(Modifier.clip(RoundedCornerShape(10.dp)).then(if (onClick != null) Modifier.pressable(onClick) else Modifier).padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color.copy(alpha = if (dim) 0.3f else 1f)))
        Text(label, color = if (dim) Soft else Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

private fun shortMonth(d: LocalDate) = d.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())

// ------------------------------------------------------------------ headline tiles

@Composable
private fun HeadlineTiles(tiles: List<Insights.Tile>) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t ->
                    Glass(Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) {}, padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(34.dp).clip(CircleShape).background(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.45f), p.accent.copy(alpha = 0.08f)))),
                                contentAlignment = Alignment.Center) { Text(t.emoji, fontSize = 17.sp) }
                            FitText(t.value, Modifier.weight(1f), color = Gold, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        }
                        Text(t.label, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// ------------------------------------------------------------------ 1. play calendar

private val CELL_GAP = 2.5.dp
private val MIN_PITCH = 11.dp

@Composable
private fun levelColors(): List<Color> {
    val p = LocalPalette.current
    return listOf(p.text.copy(alpha = 0.07f), p.accent.copy(alpha = 0.38f), p.accent.copy(alpha = 0.7f), lerp(p.accent, p.accent2, 0.55f), p.accent2)
}

@Composable
private fun CalendarCard(d: Insights.Dashboard, selected: LocalDate?, grow: Animatable<Float, *>, onDay: (LocalDate) -> Unit) {
    val cal = d.calendar
    Glass {
        SectionTitle("🗓️ Play calendar", Modifier.semantics { heading() })
        Text(if (cal.total == 0) "Your days of play will glow here as they happen." else
            "About ${Logic.fmtHours(cal.total)} over ${Insights.pl(cal.playDays, "day", "days")}. Tap a day to see what you played.",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        PlayCalendar(cal, selected, { grow.value }, onDay, Modifier.semantics { contentDescription = Insights.describeCalendar(cal, d.range) })
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Less", color = Soft, style = MaterialTheme.typography.labelSmall)
            levelColors().forEach { c -> Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)).background(c)) }
            Text("More", color = Soft, style = MaterialTheme.typography.labelSmall)
        }
        cal.historyStart?.takeIf { it.isAfter(cal.start) }?.let { h ->
            Text("📍 Your history starts on ${h.format(DateTimeFormatter.ofPattern(if (h.year == cal.today.year) "MMMM d" else "MMMM d, yyyy", Locale.getDefault()))}. Days before that are blank, not empty.",
                color = Soft, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun PlayCalendar(cal: Insights.Calendar, selected: LocalDate?, grow: () -> Float, onDay: (LocalDate) -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    val colors = levelColors()
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(color = Soft)
    val density = LocalDensity.current
    val cols = (cal.days + 6) / 7
    // Day names down the side stay put while a long year scrolls.
    val dayNames = remember { listOf(0, 2, 4).map { java.time.DayOfWeek.of(it + 1).getDisplayName(TextStyle.SHORT, Locale.getDefault()) } }
    val gutter = with(density) { dayNames.maxOf { measurer.measure(it, label).size.width }.toDp() + 6.dp }
    val top = with(density) { measurer.measure("Mg", label).size.height.toDp() + 6.dp }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val avail = maxWidth - gutter
        // Whole weeks in view (no half-cut column at the edge); a long year scrolls, opening on today.
        val pitch = (if (avail / cols >= MIN_PITCH) avail / cols else avail / maxOf(1, (avail / MIN_PITCH).toInt())).coerceAtMost(26.dp)
        val gridW = pitch * cols
        val gridH = top + pitch * 7
        val scroll = rememberScrollState()
        LaunchedEffect(scroll.maxValue) { if (scroll.maxValue > 0) scroll.scrollTo(scroll.maxValue) }   // today in view
        Row {
            Spacer(Modifier.width(gutter).height(gridH).drawWithCache {
                val names = dayNames.map { measurer.measure(it, label) }
                val pitchPx = pitch.toPx(); val topPx = top.toPx()
                onDrawBehind {
                    names.forEachIndexed { k, l -> drawText(l, topLeft = Offset(0f, topPx + (k * 2) * pitchPx + (pitchPx - CELL_GAP.toPx() - l.size.height) / 2)) }
                }
            })
            Box(Modifier.weight(1f).horizontalScroll(scroll)) {
                Spacer(Modifier.width(gridW).height(gridH)
                    .pointerInput(cal, pitch) {
                        detectTapGestures { o ->
                            val pp = pitch.toPx(); val tp = top.toPx()
                            val c = (o.x / pp).toInt(); val r = ((o.y - tp) / pp).toInt().coerceIn(0, 6)
                            val k = c * 7 + r
                            if (o.y >= tp - pp / 2 && k in 0 until cal.days) onDay(cal.start.plusDays(k.toLong()))
                        }
                    }
                    .drawWithCache {
                        val pitchPx = pitch.toPx(); val topPx = top.toPx(); val gap = CELL_GAP.toPx(); val cell = pitchPx - gap
                        val corner = CornerRadius(cell * 0.28f)
                        // Month names over the week each month starts in, skipped where they'd crowd.
                        val months = ArrayList<Pair<Float, TextLayoutResult>>()
                        var lastRight = -1e9f
                        val gridWPx = cols * pitchPx
                        for (k in 0 until cal.days) {
                            val day = cal.start.plusDays(k.toLong())
                            if (day.dayOfMonth != 1 && k != 0) continue
                            if (k == 0 && day.dayOfMonth > 21) continue   // the last days of a month: its name would sit over the next one
                            val l = measurer.measure(shortMonth(day), label)
                            val x = minOf((k / 7) * pitchPx, gridWPx - l.size.width)
                            if (x >= lastRight + 4f) { months += x to l; lastRight = x + l.size.width }
                        }
                        val ring = Stroke(1.5.dp.toPx())
                        val todayRing = chartInk(GoldFill, p)
                        onDrawBehind {
                            val g = grow()
                            months.forEach { (x, l) -> drawText(l, topLeft = Offset(x, 0f)) }
                            for (k in 0 until cal.days) {
                                val c = k / 7; val r = k % 7
                                val day = cal.start.plusDays(k.toLong())
                                // Columns sweep in from the left, each one popping up a little.
                                val t = (g * 1.6f - c.toFloat() / cols * 0.6f).coerceIn(0f, 1f)
                                if (t <= 0f) continue
                                val s = 0.55f + 0.45f * t
                                val x = c * pitchPx + cell * (1 - s) / 2; val y = topPx + r * pitchPx + cell * (1 - s) / 2
                                val m = cal.minutes[k]
                                val col = when {
                                    !cal.tracked(day) -> p.text.copy(alpha = 0.03f)
                                    else -> colors[cal.level(m)]
                                }
                                drawRoundRect(col.copy(alpha = col.alpha * t), Offset(x, y), Size(cell * s, cell * s), corner)
                                if (day == cal.today) drawRoundRect(todayRing.copy(alpha = 0.9f * t), Offset(x, y), Size(cell * s, cell * s), corner, style = ring)
                                if (day == selected) drawRoundRect(p.text, Offset(x - 1f, y - 1f), Size(cell * s + 2f, cell * s + 2f), corner, style = ring)
                            }
                        }
                    })
            }
        }
    }
}

// ------------------------------------------------------------------ the day sheet

@Composable
private fun DaySheet(state: AppState, day: Insights.Day?, onClose: () -> Unit) {
    val p = LocalPalette.current
    val calm = LocalCalm.current
    var last by remember { mutableStateOf(day) }
    if (day != null) last = day
    androidx.activity.compose.BackHandler(enabled = day != null, onBack = onClose)
    AnimatedVisibility(day != null, enter = if (calm) EnterTransition.None else fadeIn(tween(200)), exit = if (calm) ExitTransition.None else fadeOut(tween(200))) {
        Box(Modifier.fillMaxSize().background(p.scrim).pointerInput(Unit) { detectTapGestures { onClose() } }
            .semantics { contentDescription = "Close the day" })
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(day != null, enter = if (calm) EnterTransition.None else slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it } + fadeIn(),
            exit = if (calm) ExitTransition.None else slideOutVertically(tween(220)) { it } + fadeOut()) {
            val dd = last ?: return@AnimatedVisibility
            val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Column(Modifier.fillMaxWidth().widthIn(max = 560.dp).heightIn(max = 560.dp).clip(shape)
                .background(Brush.verticalGradient(listOf(p.cardHi, p.surface))).border(1.dp, p.line.copy(alpha = 0.6f), shape)
                .pointerInput(Unit) { detectTapGestures { } }   // taps on the sheet don't close it
                .navigationBarsPadding().padding(20.dp, 10.dp, 20.dp, 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(Soft.copy(alpha = 0.5f)))
                Text(dd.date.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())), color = TextMain, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() })
                val sub = when {
                    !dd.tracked -> "📍 Before Game Library started keeping your history, so there's nothing to show here (which isn't the same as nothing played)."
                    dd.minutes == 0 && dd.sessions == 0 && dd.achievements == 0 -> "🌙 A rest day. Rest is part of play too."
                    dd.minutes == 0 -> "No Steam playtime landed on this day."
                    else -> "About ${Logic.fmtHours(dd.minutes)} of play"
                }
                Text(sub, color = if (dd.minutes > 0) Gold else Muted, style = MaterialTheme.typography.titleSmall)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val most = dd.games.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
                    dd.games.forEach { (g, m) ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TextMain.copy(alpha = 0.05f))
                            .semantics(mergeDescendants = true) { role = Role.Button }
                            .pressable { onClose(); state.push(Screen.Game(g.appid)) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Cover(g.appid, g.name, Modifier.size(76.dp, 36.dp), wide = true, small = true, radius = 8.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(g.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Box(Modifier.fillMaxWidth(m.toFloat() / most).height(5.dp).clip(CircleShape).background(Brush.horizontalGradient(listOf(p.accent, p.accent2))))
                            }
                            Text("~${Insights.duration(m)}", color = Muted, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (dd.sessions > 0) Text("⏱️ ${Insights.pl(dd.sessions, "session", "sessions")} timed in the app" +
                        (if (dd.sessionMinutes > 0) " (${Insights.duration(dd.sessionMinutes)})" else ""), color = TextMain, style = MaterialTheme.typography.bodyMedium)
                    if (dd.achievements > 0) Text("🏅 ${Insights.pl(dd.achievements, "achievement", "achievements")} earned", color = TextMain, style = MaterialTheme.typography.bodyMedium)
                    if (dd.games.isNotEmpty()) Text("Steam's playtime is spread evenly between syncs, so a day's share is a good guess, not a stopwatch.",
                        color = Soft, style = MaterialTheme.typography.labelSmall)
                }
                SoftButton("Close", Modifier.fillMaxWidth(), onClick = onClose)
            }
        }
    }
}

// ------------------------------------------------------------------ 2. genre river

private class RiverGeo(val xs: FloatArray, val upper: Array<FloatArray>, val lower: Array<FloatArray>, val mid: Float)

/** A streamgraph: the bands stacked around a centre line, so the river swells where you played more. */
private fun riverGeo(r: Insights.River, w: Float, h: Float, pad: Float): RiverGeo {
    val n = r.buckets.size
    val xs = FloatArray(n) { pad + (w - 2 * pad) * it / (n - 1).coerceAtLeast(1) }
    val max = (0 until n).maxOfOrNull { r.bucketTotal(it) }?.coerceAtLeast(1) ?: 1
    val scale = h * 0.94f / max
    val mid = h / 2
    val upper = Array(r.groups.size) { FloatArray(n) }; val lower = Array(r.groups.size) { FloatArray(n) }
    for (i in 0 until n) {
        var y = mid - r.bucketTotal(i) * scale / 2
        for (k in r.groups.indices) { upper[k][i] = y; y += r.minutes[k][i] * scale; lower[k][i] = y }
    }
    return RiverGeo(xs, upper, lower, mid)
}

/** Smooth curves with flat tangents at each point: never overshooting, so bands never cross. */
private fun Path.smooth(xs: FloatArray, ys: FloatArray, reverse: Boolean) {
    val idx = if (reverse) xs.indices.reversed() else xs.indices
    var px = 0f; var py = 0f; var first = true
    for (i in idx) {
        if (first) { if (reverse) lineTo(xs[i], ys[i]) else moveTo(xs[i], ys[i]); first = false }
        else { val cx = (px + xs[i]) / 2; cubicTo(cx, py, cx, ys[i], xs[i], ys[i]) }
        px = xs[i]; py = ys[i]
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RiverCard(river: Insights.River, range: Insights.Range, groupColors: Map<String, Color>, grow: Animatable<Float, *>) {
    val p = LocalPalette.current
    fun colorOf(k: Int) = groupColors[river.groups[k]] ?: p.textSoft
    var sel by remember(river) { mutableStateOf<Int?>(null) }
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(color = Soft)
    Glass {
        SectionTitle("🌊 Genre river", Modifier.semantics { heading() })
        if (river.total == 0) {
            Text("As you play, your favourite kinds of games will flow through here, ${if (river.weekly) "week" else "month"} by ${if (river.weekly) "week" else "month"}.",
                color = Muted, style = MaterialTheme.typography.bodySmall)
            return@Glass
        }
        val span = "the last ${range.label}"
        val caption = sel?.let { k ->
            val peak = river.peak(k)?.let { b -> river.buckets[b] }
            "${river.groups[k]}: ${Logic.fmtHours(river.groupTotal(k))} over $span" +
                (peak?.let { if (river.weekly) ", most in the week of ${it.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))}" else ", most in ${Insights.monthName(YearMonth.from(it))}" } ?: "") + "."
        } ?: "How your hours flowed between kinds of games, ${if (river.weekly) "week" else "month"} by ${if (river.weekly) "week" else "month"}. Tap a band to follow it."
        Caption(caption)
        Spacer(Modifier.fillMaxWidth().height(190.dp)
            .semantics { contentDescription = Insights.describeRiver(river) }
            .pointerInput(river) {
                detectTapGestures { o ->
                    val labelH = measurer.measure("Mg", label).size.height + 6f
                    val g = riverGeo(river, size.width.toFloat(), size.height - labelH, 8.dp.toPx())
                    val n = g.xs.size
                    var i = 0; while (i < n - 2 && o.x > g.xs[i + 1]) i++
                    val t = ((o.x - g.xs[i]) / (g.xs[i + 1] - g.xs[i])).coerceIn(0f, 1f)
                    val hit = river.groups.indices.firstOrNull { k ->
                        val up = g.upper[k][i] + (g.upper[k][i + 1] - g.upper[k][i]) * t
                        val lo = g.lower[k][i] + (g.lower[k][i + 1] - g.lower[k][i]) * t
                        o.y in (up - 4f)..(lo + 4f) && lo - up > 0.5f
                    }
                    sel = if (hit == null || hit == sel) null else hit
                }
            }
            .drawWithCache {
                val labels = measurer.measure("Mg", label)
                val labelH = labels.size.height + 6f
                val plotH = size.height - labelH
                val g = riverGeo(river, size.width, plotH, 8.dp.toPx())
                val paths = river.groups.indices.map { k -> Path().apply { smooth(g.xs, g.upper[k], false); smooth(g.xs, g.lower[k], true); close() } }
                val fills = river.groups.indices.map { k -> val c = colorOf(k); Brush.verticalGradient(listOf(c, lerp(c, p.bg, 0.25f)), 0f, plotH) }
                // Bucket names along the bottom, skipped where they'd crowd (weeks: only where a month begins).
                val ticks = ArrayList<Pair<Float, TextLayoutResult>>()
                var lastRight = -1e9f
                river.buckets.forEachIndexed { i, b ->
                    // Weeks: the month that begins in that week (and the first week's own month).
                    val text = if (river.weekly) (0L..6L).map { b.plusDays(it) }.firstOrNull { it.dayOfMonth == 1 }?.let(::shortMonth) ?: (if (i == 0) shortMonth(b) else null)
                        else shortMonth(b)
                    if (text != null) {
                        val l = measurer.measure(text, label)
                        val x = (g.xs[i] - l.size.width / 2f).coerceIn(0f, size.width - l.size.width)
                        if (x >= lastRight + 6f) { ticks += x to l; lastRight = x + l.size.width }
                    }
                }
                val outline = Stroke(1.5.dp.toPx())
                onDrawBehind {
                    val s = grow.value
                    drawLine(p.text.copy(alpha = 0.08f), Offset(0f, g.mid), Offset(size.width, g.mid), 1.dp.toPx())
                    scale(1f, s.coerceAtLeast(0.001f), pivot = Offset(size.width / 2, g.mid)) {
                        paths.forEachIndexed { k, path ->
                            val a = if (sel == null || sel == k) 1f else 0.2f
                            drawPath(path, fills[k], alpha = a * 0.92f)
                            if (sel == k) drawPath(path, p.text.copy(alpha = 0.8f), style = outline)
                        }
                    }
                    ticks.forEach { (x, l) -> drawText(l, topLeft = Offset(x, plotH + 6f)) }
                }
            })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            river.groups.indices.forEach { k ->
                Legend(colorOf(k), "${Insights.shortGroup(river.groups[k])} · ${Logic.fmtHours(river.groupTotal(k))}", { sel = if (sel == k) null else k },
                    dim = sel != null && sel != k)
            }
        }
    }
}

// ------------------------------------------------------------------ 3. backlog flow

@Composable
private fun FlowCard(flow: Insights.Flow, grow: Animatable<Float, *>) {
    val p = LocalPalette.current
    val colors = listOf(p.accent2, p.accent, Gold)
    var sel by remember(flow) { mutableStateOf<Int?>(null) }
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(color = Soft)
    val valueStyle = MaterialTheme.typography.labelSmall.copy(color = TextMain)
    Glass {
        SectionTitle("🎁 Comings & goings", Modifier.semantics { heading() })
        Text(flow.line(), color = TextMain, style = MaterialTheme.typography.bodyMedium)
        val n = flow.months.size
        val caption = sel?.let { flow.months[it] }?.let { m ->
            val bits = listOfNotNull(
                Insights.pl(m.added, "new arrival", "new arrivals").takeIf { m.added > 0 },
                "${m.started} started".takeIf { m.started > 0 },
                "${m.finished} finished".takeIf { m.finished > 0 },
            )
            "${Insights.monthName(m.month)}: " + (if (bits.isEmpty()) "a calm month." else bits.joinToString(", ") + ".")
        } ?: "New games in, games started and games finished, month by month. Tap a month for its numbers."
        Caption(caption)
        val max = flow.months.maxOfOrNull { maxOf(it.added, it.started, it.finished) }?.coerceAtLeast(4) ?: 4   // a single game isn't a skyscraper
        Spacer(Modifier.fillMaxWidth().height(160.dp)
            .semantics { contentDescription = Insights.describeFlow(flow) }
            .pointerInput(flow) { detectTapGestures { o -> val i = (o.x / (size.width.toFloat() / n)).toInt().coerceIn(0, n - 1); sel = if (sel == i) null else i } }
            .drawWithCache {
                val lh = measurer.measure("Mg", label).size.height + 6f
                val top = measurer.measure("9", valueStyle).size.height + 4f
                val plotH = size.height - lh - top
                val gw = size.width / n
                val bw = minOf(gw * 0.24f, 16.dp.toPx()); val gap = minOf(3.dp.toPx(), gw * 0.04f)
                val names = flow.months.map { m ->
                    val full = m.month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                    measurer.measure(if (n > 6 && gw < measurer.measure(full, label).size.width + 4) m.month.month.getDisplayName(TextStyle.NARROW, Locale.getDefault()) else full, label)
                }
                val values = if (n <= 6) flow.months.map { m -> listOf(m.added, m.started, m.finished).map { measurer.measure("$it", valueStyle) } } else null
                val base = top + plotH
                onDrawBehind {
                    val g = grow.value
                    sel?.let { drawRoundRect(p.text.copy(alpha = 0.06f), Offset(it * gw + 2f, 0f), Size(gw - 4f, size.height), CornerRadius(8.dp.toPx())) }
                    drawLine(p.text.copy(alpha = 0.12f), Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
                    flow.months.forEachIndexed { i, m ->
                        val t = (g * 1.5f - i.toFloat() / n * 0.5f).coerceIn(0f, 1f)
                        val vs = listOf(m.added, m.started, m.finished)
                        val x0 = i * gw + (gw - (3 * bw + 2 * gap)) / 2
                        vs.forEachIndexed { k, v ->
                            val x = x0 + k * (bw + gap)
                            val a = if (sel == null || sel == i) 1f else 0.35f
                            if (v == 0) return@forEachIndexed
                            val h = plotH * v / max * t
                            clipRect(x, 0f, x + bw, base) {
                                drawRoundRect(Brush.verticalGradient(listOf(colors[k], colors[k].copy(alpha = 0.55f)), base - h, base), Offset(x, base - h), Size(bw, h + bw),
                                    CornerRadius(bw / 2), alpha = a)
                            }
                            values?.get(i)?.get(k)?.let { l -> if (t > 0.9f) drawText(l, topLeft = Offset(x + bw / 2 - l.size.width / 2f, base - h - l.size.height - 2f), alpha = a) }
                        }
                        val l = names[i]
                        drawText(l, topLeft = Offset(i * gw + (gw - l.size.width) / 2, base + 6f))
                    }
                }
            })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Legend(colors[0], "Arrived"); Legend(colors[1], "Started"); Legend(colors[2], "Finished")
        }
    }
}

// ------------------------------------------------------------------ 4. when you play

/** The sky's colour at each hour: deep night, peach dawn, gold noon, pink dusk. */
private fun hourColor(h: Int, p: Palette): Color {
    val stops = listOf(0f to lerp(p.accentDeep, p.accent, 0.4f), 6f to Color(0xFFFDBA74), 12f to GoldFill, 18f to Color(0xFFF472B6), 24f to lerp(p.accentDeep, p.accent, 0.4f))
    val x = h + 0.5f
    val k = stops.indexOfLast { it.first <= x }.coerceIn(0, stops.size - 2)
    val (a, ca) = stops[k]; val (b, cb) = stops[k + 1]
    return lerp(ca, cb, (x - a) / (b - a))
}

@Composable
private fun ClockCard(d: Insights.Dashboard, grow: Animatable<Float, *>) {
    val p = LocalPalette.current
    Glass {
        SectionTitle("🕰️ When you play", Modifier.semantics { heading() })
        val clock = d.clock
        if (clock == null) {
            Text("Start a few sessions with the app's timer and this clock fills in with the times you like to play." +
                (if (d.sessions > 0) " ${d.sessions} of ${Insights.CLOCK_MIN_SESSIONS} so far 🌱" else ""), color = Muted, style = MaterialTheme.typography.bodySmall)
            return@Glass
        }
        var sel by remember(clock) { mutableStateOf<Int?>(null) }
        val caption = sel?.let { h ->
            val m = clock.hours[h]
            "${Insights.hourLabel(h)} to ${Insights.hourLabel((h + 1) % 24)}: " + (if (m > 0) "about ${Insights.duration(m)} of timed play." else "no timed play yet.")
        } ?: (clock.line() + " From ${Insights.pl(clock.sessions, "timed session", "timed sessions")}.")
        Caption(caption)
        val measurer = rememberTextMeasurer()
        val label = MaterialTheme.typography.labelSmall.copy(color = Soft)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1.2f), contentAlignment = Alignment.Center) {
                Spacer(Modifier.fillMaxSize()
                    .semantics { contentDescription = Insights.describeClock(clock) }
                    .pointerInput(clock) {
                        detectTapGestures { o ->
                            val c = Offset(size.width / 2f, size.height / 2f)
                            if (hypot(o.x - c.x, o.y - c.y) < size.width * 0.12f) { sel = null; return@detectTapGestures }
                            var a = Math.toDegrees(atan2((o.y - c.y).toDouble(), (o.x - c.x).toDouble())) + 90.0
                            if (a < 0) a += 360.0
                            val h = (a / 15).toInt().coerceIn(0, 23)
                            sel = if (sel == h) null else h
                        }
                    }
                    .drawWithCache {
                        val names = listOf(0, 6, 12, 18).map { measurer.measure(Insights.hourLabel(it), label) }
                        // Room beside the dial for "6 am" and "6 pm", above and below it for "midnight" and "noon".
                        val lw = maxOf(names[1].size.width, names[3].size.width).toFloat(); val lh = maxOf(names[0].size.height, names[2].size.height).toFloat()
                        val c = Offset(size.width / 2, size.height / 2)
                        val outer = minOf(size.width / 2 - lw - 8f, size.height / 2 - lh - 6f)
                        val inner = outer * 0.42f
                        val max = clock.hours.maxOrNull()?.coerceAtLeast(1) ?: 1
                        val cols = (0 until 24).map { chartInk(hourColor(it, p), p) }
                        val gapDeg = 1.8f
                        onDrawBehind {
                            val g = grow.value
                            drawCircle(p.bg.copy(alpha = 0.55f), inner - 3f, c)
                            drawCircle(p.accent.copy(alpha = 0.35f), inner - 3f, c, style = Stroke(1.dp.toPx()))
                            for (h in 0 until 24) {
                                val t = (g * 1.6f - h / 24f * 0.6f).coerceIn(0f, 1f)
                                val v = clock.hours[h]
                                val start = -90f + h * 15f + gapDeg / 2; val sweep = 15f - gapDeg
                                drawPath(Path().apply { arcTo(Rect(c, outer), start, sweep, true); arcTo(Rect(c, inner), start + sweep, -sweep, false); close() },
                                    p.text.copy(alpha = if (h % 6 == 0) 0.07f else 0.035f))
                                if (v == 0) continue
                                val r = inner + (outer - inner) * (0.1f + 0.9f * v / max) * t
                                if (r <= inner + 0.5f) continue
                                val path = Path().apply {
                                    arcTo(Rect(c, r), start, sweep, true)
                                    arcTo(Rect(c, inner), start + sweep, -sweep, false)
                                    close()
                                }
                                val a = if (sel == null || sel == h) 1f else 0.3f
                                val col = cols[h]
                                drawPath(path, Brush.radialGradient(listOf(col.copy(alpha = 0.35f), col), c, r.coerceAtLeast(1f)), alpha = a)
                                if (sel == h) drawPath(path, p.text, style = Stroke(1.5.dp.toPx()))
                            }
                            // Midnight at the top, noon at the bottom.
                            drawText(names[0], topLeft = Offset(c.x - names[0].size.width / 2f, c.y - outer - names[0].size.height - 3f))
                            drawText(names[1], topLeft = Offset(c.x + outer + 5f, c.y - names[1].size.height / 2f))
                            drawText(names[2], topLeft = Offset(c.x - names[2].size.width / 2f, c.y + outer + 3f))
                            drawText(names[3], topLeft = Offset(c.x - outer - 5f - names[3].size.width, c.y - names[3].size.height / 2f))
                        }
                    })
                clock.timeOfDay?.let { t ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t.emoji, fontSize = 22.sp)
                        FitText(t.short.replaceFirstChar { it.uppercase() }, Modifier.widthIn(max = 76.dp), color = TextMain, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 1)
                    }
                }
            }
        }
        WeekdayStrip(clock, grow)
    }
}

@Composable
private fun WeekdayStrip(clock: Insights.Clock, grow: Animatable<Float, *>) {
    val p = LocalPalette.current
    val fav = clock.favouriteDay
    val max = clock.weekdays.maxOrNull()?.coerceAtLeast(1) ?: 1
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
        contentDescription = "Sessions by day: " + (0 until 7).joinToString(", ") { "${Insights.dayName(java.time.DayOfWeek.of(it + 1))} ${clock.weekdays[it]}" }
    }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0 until 7) {
            val dow = java.time.DayOfWeek.of(i + 1)
            val on = dow == fav
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Spacer(Modifier.fillMaxWidth().height(40.dp).drawWithCache {
                    val col = if (on) chartInk(GoldFill, p) else p.accent
                    onDrawBehind {
                        val h = size.height * (0.08f + 0.92f * clock.weekdays[i] / max) * grow.value
                        val w = minOf(size.width * 0.6f, 18.dp.toPx())
                        drawRoundRect(p.text.copy(alpha = 0.05f), Offset((size.width - w) / 2, 0f), Size(w, size.height), CornerRadius(w / 2))
                        drawRoundRect(Brush.verticalGradient(listOf(col, col.copy(alpha = 0.5f))), Offset((size.width - w) / 2, size.height - h), Size(w, h), CornerRadius(w / 2),
                            alpha = if (clock.weekdays[i] == 0) 0.3f else 1f)
                    }
                })
                Text(dow.getDisplayName(TextStyle.NARROW, Locale.getDefault()), color = if (on) Gold else Soft, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

// ------------------------------------------------------------------ 5. top games

@Composable
private fun TopCard(state: AppState, top: Map<Insights.TopSpan, List<Pair<GameView, Int>>>, shown: MutableSet<String>) {
    val p = LocalPalette.current
    var span by rememberSaveable { mutableStateOf(Insights.TopSpan.Month) }
    // Start where there's something to show (a quiet month opens on this year).
    LaunchedEffect(Unit) { if (top[span].isNullOrEmpty()) Insights.TopSpan.entries.firstOrNull { !top[it].isNullOrEmpty() }?.let { span = it } }
    val list = top[span].orEmpty()
    val grow = reveal(shown, "top:$span")
    Glass {
        SectionTitle("🏆 Top games", Modifier.semantics { heading() })
        Segmented(Insights.TopSpan.entries.map { it.label }, span.ordinal, Modifier.fillMaxWidth()) { span = Insights.TopSpan.entries[it] }
        if (list.isEmpty()) {
            Text(if (span == Insights.TopSpan.Month) "Nothing in the last 30 days, and that's okay. Your games will keep 🌙" else "Your most-played games will line up here.",
                color = Muted, style = MaterialTheme.typography.bodySmall)
            return@Glass
        }
        val most = list.first().second.coerceAtLeast(1)
        Column(Modifier.semantics(mergeDescendants = false) {
            contentDescription = "Top games, ${span.label}: " + list.joinToString("; ") { "${it.first.name} ${Logic.fmtHours(it.second)}" }
        }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            list.forEachIndexed { i, (g, m) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).semantics(mergeDescendants = true) { role = Role.Button }
                    .pressable { state.push(Screen.Game(g.appid)) }.padding(start = 0.dp, top = 2.dp, end = 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${i + 1}", color = if (i == 0) Gold else Soft, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(18.dp), textAlign = TextAlign.Center)
                    Cover(g.appid, g.name, Modifier.size(64.dp, 30.dp), wide = true, small = true, radius = 7.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(g.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Spacer(Modifier.weight(1f).height(7.dp).drawWithCache {
                            val bg = p.text.copy(alpha = 0.06f)
                            val gold = chartInk(GoldFill, p)
                            val fill = Brush.horizontalGradient(if (i == 0) listOf(gold.copy(alpha = 0.7f), gold) else listOf(p.accent, p.accent2))
                            onDrawBehind {
                                val t = (grow.value * 1.4f - i * 0.08f).coerceIn(0f, 1f)
                                drawRoundRect(bg, cornerRadius = CornerRadius(size.height / 2))
                                val w = size.width * (m.toFloat() / most).coerceIn(0.03f, 1f) * t
                                if (w > 0f) drawRoundRect(fill, size = Size(w, size.height), cornerRadius = CornerRadius(size.height / 2))
                            }
                        })
                        Text(Logic.fmtHours(m), color = if (i == 0) Gold else Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
