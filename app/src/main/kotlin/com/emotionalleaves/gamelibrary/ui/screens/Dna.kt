package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.foundation.layout.fillMaxHeight
import com.emotionalleaves.gamelibrary.ui.recordInto
import androidx.compose.ui.text.drawText
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LightRays
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.TextMain
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Who you are as a player, worked out from your library and hours. Pure, so it's easy to test. */
object Dna {
    data class Archetype(val emoji: String, val name: String, val text: String)
    data class Profile(val axes: List<Pair<String, Float>>, val tags: List<Pair<String, Float>>, val archetype: Archetype,
                       val hours: Int, val playedShare: Int, val avgHours: Float, val top: GameView?)

    fun of(games: List<GameView>, perfectGames: Int): Profile {
        val pool = games.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS }
        val total = pool.sumOf { it.playtime }.coerceAtLeast(1)
        val byGroup = pool.filter { it.group != Genres.UNSORTED }.groupBy { it.group }.mapValues { (_, v) -> v.sumOf { it.playtime } }
        val axesRaw = byGroup.entries.sortedByDescending { it.value }.take(6)
        val maxG = axesRaw.maxOfOrNull { it.value }?.coerceAtLeast(1) ?: 1
        // Square-rooted so one huge genre doesn't flatten the rest of the shape.
        val axes = axesRaw.map { it.key to kotlin.math.sqrt(it.value.toFloat() / maxG) }
        val tagW = HashMap<String, Float>()
        pool.filter { it.playtime > 0 }.forEach { g -> g.tags.take(6).forEachIndexed { i, t -> tagW[t] = (tagW[t] ?: 0f) + g.playtime * (1f - i * 0.12f) } }
        val tagsTop = tagW.entries.sortedByDescending { it.value }.take(18)
        val tmax = tagsTop.firstOrNull()?.value ?: 1f
        val played = pool.count { it.playtime > 0 }
        val top = pool.maxByOrNull { it.playtime }?.takeIf { it.playtime > 0 }
        val groupsPlayed = byGroup.count { it.value >= 120 }
        val arch = when {
            top != null && top.playtime >= total * 0.3 -> Archetype("🐋", "Deep Diver", "You find a world you love and live in it. ${top.name} alone is ${top.playtime * 100 / total}% of your hours.")
            perfectGames >= 3 -> Archetype("🏆", "Completionist", "When you're in, you're all in: $perfectGames games at 100% achievements.")
            groupsPlayed >= 8 -> Archetype("🦋", "Genre Hopper", "You've spent real time in $groupsPlayed different kinds of game. Variety is your thing.")
            pool.isNotEmpty() && played * 100 / pool.size >= 50 -> Archetype("🧭", "Explorer", "You've tried ${played * 100 / pool.size}% of your library. Curious by nature.")
            else -> Archetype("🌙", "Cozy Wanderer", "You play at your own pace, picking up what fits the mood. That's a lovely way to play.")
        }
        return Profile(axes, tagsTop.map { it.key to it.value / tmax }, arch, total / 60, if (pool.isEmpty()) 0 else played * 100 / pool.size,
            if (played == 0) 0f else total / 60f / played, top)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DnaScreen(state: AppState) {
    val repo = state.repo
    val games by repo.games.collectAsState()
    // Wait for the achievement count so the archetype doesn't flip a moment after the screen opens.
    val perfect by rememberIO(Unit, null as Int?) { repo.achSummary().perfect }
    val dna = remember(games, perfect) { Dna.of(games, perfect ?: 0) }
    val p = LocalPalette.current
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("dna").title)
        val shot = androidx.compose.ui.graphics.rememberGraphicsLayer()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
          // Everything in this block becomes the shareable picture.
          Column(Modifier.recordInto(shot).background(p.bg).padding(4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // The archetype, front and centre.
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(p.accentDeep, p.card, p.accent2.copy(alpha = 0.5f)))),
                contentAlignment = Alignment.Center) {
                LightRays(p.accent2, Modifier.matchParentSizeSafe(), intensity = 0.4f)
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (perfect == null) Box(Modifier.height(170.dp)) else {
                    Text(dna.archetype.emoji, fontSize = 54.sp)
                    Text("You're a", color = Muted, style = MaterialTheme.typography.labelLarge)
                    Text(dna.archetype.name, color = TextMain, style = MaterialTheme.typography.headlineMedium)
                    Text(dna.archetype.text, color = Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            // Equal heights, even when one label wraps (large text, small phone).
            Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("${dna.hours} h", "played", Modifier.weight(1f).fillMaxHeight()); Tile("${dna.playedShare}%", "of library tried", Modifier.weight(1f).fillMaxHeight())
                Tile("%.1f h".format(dna.avgHours), "per game played", Modifier.weight(1f).fillMaxHeight())
            }
            if (dna.axes.size >= 3) Glass {
                SectionTitle("Your genre shape")
                Radar(dna.axes, { grow.value }, p.accent2, Modifier.fillMaxWidth().aspectRatio(1.1f))
            }
          }
            com.emotionalleaves.gamelibrary.ui.SoftButton("📤 Share my gaming DNA", Modifier.fillMaxWidth()) { shareCard(state, shot) }
            if (dna.tags.isNotEmpty()) Glass {
                SectionTitle("What you love")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    dna.tags.forEachIndexed { i, (t, w) ->
                        Text(t, fontSize = (12 + 14 * w).sp, color = androidx.compose.ui.graphics.lerp(Muted, if (i % 2 == 0) p.accent2 else Gold, w),
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(TextMain.copy(alpha = 0.08f)).padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                }
            }
            dna.top?.let { g -> Glass {
                Text("Your most-played", color = Muted, style = MaterialTheme.typography.labelLarge)
                Text(g.name, color = TextMain, style = MaterialTheme.typography.titleLarge)
                Text(Logic.fmtHours(g.playtime) + " · " + g.group, color = Muted, style = MaterialTheme.typography.bodySmall)
            } }
        }
    }
}

private fun Modifier.matchParentSizeSafe(): Modifier = this.then(Modifier.fillMaxWidth().aspectRatio(1.6f))

@Composable
private fun Tile(v: String, k: String, modifier: Modifier) = Glass(modifier, padding = 12.dp) {
    com.emotionalleaves.gamelibrary.ui.FitText(v, color = Gold, style = MaterialTheme.typography.titleLarge); Text(k, color = Muted, style = MaterialTheme.typography.labelSmall)
}

/** A spider chart of where your hours go, drawing itself outward. */
@Composable
private fun Radar(axes: List<Pair<String, Float>>, growOf: () -> Float, color: Color, modifier: Modifier) {
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = TextMain)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    // White points vanish on a white card: the light mode rings them in the line's colour.
    val light = com.emotionalleaves.gamelibrary.ui.IsLight
    Canvas(modifier) {
        val grow = growOf()   // read while drawing, so the growth animation only redraws this canvas
        val c = Offset(size.width / 2, size.height / 2)
        val r = minOf(size.width, size.height) * 0.34f
        val n = axes.size
        fun pt(i: Int, k: Float): Offset { val a = -PI / 2 + 2 * PI * i / n; return Offset(c.x + (cos(a) * r * k).toFloat(), c.y + (sin(a) * r * k).toFloat()) }
        for (ring in 1..4) {
            val path = Path(); for (i in 0 until n) { val q = pt(i, ring / 4f); if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }; path.close()
            drawPath(path, labelStyle.color.copy(alpha = 0.08f), style = Stroke(1.dp.toPx()))
        }
        for (i in 0 until n) drawLine(labelStyle.color.copy(alpha = 0.08f), c, pt(i, 1f), 1.dp.toPx())
        val shape = Path()
        axes.forEachIndexed { i, (_, v) -> val q = pt(i, (0.12f + 0.88f * v) * grow); if (i == 0) shape.moveTo(q.x, q.y) else shape.lineTo(q.x, q.y) }
        shape.close()
        drawPath(shape, Brush.radialGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0.15f)), c, r))
        drawPath(shape, color, style = Stroke(2.5f.dp.toPx()))
        axes.forEachIndexed { i, (name, v) ->
            val at = pt(i, (0.12f + 0.88f * v) * grow)
            if (light) drawCircle(color, 4.5f.dp.toPx(), at)
            drawCircle(Color.White, (if (light) 2.2f else 3.5f).dp.toPx(), at)
            val layout = measurer.measure(name.substringBefore(" &").let { if (it.length > 16) it.take(15) + "…" else it }, labelStyle)
            val q = pt(i, 1.22f)
            drawText(layout, topLeft = Offset(q.x - layout.size.width / 2f, q.y - layout.size.height / 2f))
        }
    }
}
