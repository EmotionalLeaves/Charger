package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GreenFill
import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.draggable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.data.StoreHit
import com.emotionalleaves.gamelibrary.domain.Prices
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Soft
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable

private fun verdictColor(k: Prices.Kind, accent: Color) = when (k) {
    Prices.Kind.LOWEST -> GoldFill
    Prices.Kind.GOOD -> GreenFill
    Prices.Kind.WAIT -> accent
}

/** Small, quiet label for a card: "✨ Lowest we've seen", "👍 A good price" or "⏳ Has been cheaper". */
@Composable
fun PriceChip(v: Prices.Verdict, onClick: (() -> Unit)? = null) {
    val c = com.emotionalleaves.gamelibrary.ui.readable(verdictColor(v.kind, LocalPalette.current.accent2))
    Text(v.chip, color = c, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(c.copy(alpha = 0.14f))
            .then(if (onClick != null) Modifier.pressable(onClick) else Modifier).padding(horizontal = 7.dp, vertical = 2.dp))
}

/** A game's price over time and a calm read of it. Shown over the Discover screen. */
@Composable
fun PriceSheet(state: AppState, hit: StoreHit, onClose: () -> Unit) {
    val p = LocalPalette.current
    val calm = LocalCalm.current
    BackHandler { onClose() }
    val history by rememberIO(hit.appid, null as List<Prices.Point>?) { state.repo.priceHistory(hit.appid) }
    val now = remember(hit.appid) { ProgressStore.now() }
    val shown = remember { MutableTransitionState(calm).apply { targetState = true } }
    // The handle works: pull the sheet down to put it away (it springs back if you don't pull far).
    var pull by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val dragState = androidx.compose.foundation.gestures.rememberDraggableState { d -> pull = (pull + d).coerceAtLeast(0f) }
    val away = with(androidx.compose.ui.platform.LocalDensity.current) { 110.dp.toPx() }
    Box(Modifier.fillMaxSize().background(p.scrim).clickable(remember { MutableInteractionSource() }, null) { onClose() }) {
        AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter),
            enter = if (calm) EnterTransition.None else slideInVertically { it / 3 } + fadeIn()) {
            Column(
                Modifier.fillMaxWidth()
                    .graphicsLayer { translationY = pull }
                    .draggable(dragState, androidx.compose.foundation.gestures.Orientation.Vertical, onDragStopped = { v ->
                        if (pull > away || v > 2500f) onClose()
                        else androidx.compose.animation.core.animate(pull, 0f, animationSpec = androidx.compose.animation.core.spring(stiffness = 600f)) { x, _ -> pull = x }
                    })
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(p.surface)
                    .border(1.dp, p.line.copy(alpha = 0.5f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    // Scrolls when it can't fit (a narrow phone with large text and the 🎯 editor open).
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(Soft.copy(alpha = 0.6f)))
                val free = hit.priceText.contains("Free", ignoreCase = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // A long name gets two lines rather than being cut to "Warhammer 40,000: Da…".
                    Text(hit.name, style = MaterialTheme.typography.titleLarge, color = TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(when {
                        hit.priceText.isEmpty() -> "No price"
                        free -> "Free"
                        else -> hit.priceText + if (hit.discount > 0) "  -${hit.discount}%" else ""
                    }, color = when { hit.priceText.isEmpty() -> Muted; hit.discount > 0 || free -> Green; else -> Gold },
                        style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
                val h = history
                when {
                    // Nothing to watch: free games don't go on sale.
                    free -> Text("It's free to play, so there's no price to keep an eye on. Enjoy!", color = Muted, style = MaterialTheme.typography.bodyMedium)
                    // Still reading: a quiet block about the size of the chart, so the sheet doesn't jump when it lands.
                    h == null -> com.emotionalleaves.gamelibrary.ui.Placeholder(150.dp, radius = 16.dp)
                    h.isEmpty() -> Text("No price history yet. I note prices down whenever your wishlist and suggestions refresh, so check back in a while.",
                        color = Muted, style = MaterialTheme.typography.bodyMedium)
                    else -> PriceDetails(h, hit, now)
                }
                PriceTarget(state, hit, h)
                InstantGamingPrice(state, hit, IgStyle.ROW)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Store page", Modifier.weight(1f)) { state.openUrl(SteamUrls.store(hit.appid)) }
                    SoftButton("Close", Modifier.weight(1f)) { onClose() }
                }
            }
        }
    }
}

@Composable
private fun PriceDetails(h: List<Prices.Point>, hit: StoreHit, now: Long) {
    val p = LocalPalette.current
    val stats = remember(h, now) { Prices.stats(h, now) } ?: return
    val verdict = remember(h, hit, now) { Prices.verdict(h, hit.priceCents, hit.discount, now) }
    if (verdict != null) Text(verdict.text, color = com.emotionalleaves.gamelibrary.ui.readable(verdictColor(verdict.kind, p.accent2)), style = MaterialTheme.typography.titleSmall)
    else Text(if (stats.watchedDays < 14) "Still getting to know this price. I'll have something to say after a couple of weeks of watching."
        else "Nothing special about this price right now.", color = Muted, style = MaterialTheme.typography.bodyMedium)
    PriceChart(h, now, Modifier.fillMaxWidth().height(110.dp)
        .semantics { contentDescription = "Price over time, lowest ${Prices.money(stats.lowest)}" })
    // One line of text (it wraps as a sentence on a narrow phone or with large text, instead of squeezing the second half).
    val gold = Gold; val muted = Muted
    Text(androidx.compose.ui.text.buildAnnotatedString {
        pushStyle(androidx.compose.ui.text.SpanStyle(color = gold)); append("Lowest ${Prices.money(stats.lowest)}"); pop()
        if (stats.regular > stats.lowest) { pushStyle(androidx.compose.ui.text.SpanStyle(color = muted)); append("  ·  usually ${Prices.money(stats.regular)}"); pop() }
    }, style = MaterialTheme.typography.labelMedium)
    Text(Prices.watchingLine(stats, now) + ". " + Prices.summary(stats), color = Muted, style = MaterialTheme.typography.bodySmall)
}

/** Step line of the price (each price holds until the next), soft fill, and a dashed line at the lowest. Built once per size. */
@Composable
private fun PriceChart(h: List<Prices.Point>, now: Long, modifier: Modifier) {
    val p = LocalPalette.current
    val line = p.accent2
    // The "lowest" guide: bright gold vanished on the white sheet, so the light mode deepens it.
    val low = chartInk(GoldFill, p)
    val steps = remember(h, now) { Prices.steps(h, now) }
    Spacer(modifier.drawWithCache {
        val pad = 8.dp.toPx()
        val w = size.width; val ht = size.height - 2 * pad
        fun at(x: Float, y: Float) = Offset(x * w, pad + (1f - y) * ht)
        val path = Path()
        steps.forEachIndexed { i, (x, y) -> val o = at(x, y); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
        val fill = Path().apply { addPath(path); lineTo(w, size.height); lineTo(0f, size.height); close() }
        val brush = Brush.verticalGradient(listOf(line.copy(alpha = 0.26f), Color.Transparent))
        val lowY = at(0f, steps.minOfOrNull { it.second } ?: 0f).y
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
        val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val end = steps.lastOrNull()?.let { at(it.first, it.second) }
        val dot = 3.5.dp.toPx(); val hair = 1.dp.toPx()
        onDrawBehind {
            if (steps.isEmpty()) return@onDrawBehind
            drawPath(fill, brush)
            drawLine(low.copy(alpha = 0.75f), Offset(0f, lowY), Offset(w, lowY), hair, pathEffect = dash)
            drawPath(path, line, style = stroke)
            end?.let { drawCircle(line, dot, Offset(minOf(it.x, w - dot), it.y)) }
        }
    })
}
