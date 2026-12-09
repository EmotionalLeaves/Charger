package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.loadFeel
import com.emotionalleaves.gamelibrary.domain.Feel
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.EmptyNote
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Placeholder
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.Soft
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.readable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Settings key: the "only your own check-ins, not advice" note was read. */
const val FEEL_NOTE_SEEN = "feel_note_seen"

/**
 * 🌤️ What lifts you: a few plain sentences about how play tends to leave you feeling, a calm before → after chart per
 * game, and comfort games for low days (tap one to play it). Everything comes from the faces you pick before and after
 * a session, worked out by [Feel]; nothing here is a score or a streak, and nothing tells you what to do.
 */
@Composable
fun FeelScreen(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val report by rememberIO(version, null as Feel.Report?) { loadFeel(repo) }
    var noteSeen by remember { mutableStateOf(repo.db.bool(FEEL_NOTE_SEEN)) }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("feel").title)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item("intro") {
                Text("How play tends to leave you feeling, from the faces you pick before and after a session. No scores, no streaks, just a gentle mirror.",
                    color = Muted, style = MaterialTheme.typography.bodyMedium)
            }
            if (!noteSeen) item("note") {
                Glass(Modifier.fillMaxWidth(), padding = 14.dp) {
                    Text("🌱 This only reflects your own check-ins. It isn't advice, and every day is different.", color = TextMain,
                        style = MaterialTheme.typography.bodyMedium)
                    SoftButton("Okay", Modifier.fillMaxWidth()) {
                        noteSeen = true
                        state.scope.launch(Dispatchers.IO) { repo.db.set(FEEL_NOTE_SEEN, true) }
                    }
                }
            }
            val r = report
            when {
                r == null -> { item("p1") { Placeholder(150.dp) }; item("p2") { Placeholder(220.dp) } }
                !r.enough -> item("empty") {
                    EmptyNote("🌤️", "A few more check-ins and patterns will show up here.\n\nWhen you start or finish a session, pick a face for how " +
                        "you feel, whenever you like. Over time, this page notices what tends to lift you.")
                }
                else -> {
                    item("lines") { Lines(r.lines) }
                    if (r.games.isNotEmpty()) item("chart") { ChartCard(r.games) }
                    item("comfort_title") {
                        Text("Comfort games for low days", color = TextMain, style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 6.dp).semantics { heading() })
                    }
                    if (r.comfort.isEmpty()) item("comfort_empty") {
                        Text("When you check in on a low day, the games that help will gather here.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    } else items(r.comfort.take(5), key = { "c:${it.appid}" }) { g -> ComfortRow(g) { state.push(Screen.Play("low", g.appid)) } }
                }
            }
            item("foot") {
                Text("Only your own check-ins, kept on this phone. Moods have lots of causes, and a game is just one of them 💜",
                    color = Soft, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun Lines(lines: List<Feel.Line>) {
    Glass(Modifier.fillMaxWidth(), padding = 16.dp) {
        lines.forEach { l ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Text(l.emoji, fontSize = 18.sp)
                Text(l.text, color = TextMain, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** The games with the most check-ins (up to six), each as before ○ → ● after on a 😞…😄 line. */
@Composable
private fun ChartCard(games: List<Feel.GameFeel>) {
    val rows = remember(games) { games.sortedByDescending { it.stat.n }.take(6).sortedByDescending { it.stat.lift } }
    val calm = LocalCalm.current
    // The after dots slide out from the before dots once, when the chart first appears (still in calm visuals).
    val grow = remember { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(calm) { if (calm) grow.snapTo(1f) else grow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    Glass(Modifier.fillMaxWidth(), padding = 16.dp) {
        Text("Before → after, on average", color = TextMain, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Row(Modifier.fillMaxWidth()) {
            Text("${Logic.MOOD_FACES[0]} lower", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            Text("brighter ${Logic.MOOD_FACES[4]}", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        rows.forEach { g -> DotRow(g, grow) }
        Text("○ how you felt before   ● after", color = Soft, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun DotRow(g: Feel.GameFeel, grow: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>) {
    val p = LocalPalette.current
    val track = p.line
    val beforeC = Muted
    val up = g.stat.after > g.stat.before
    val afterC = if (up) readable(p.accent2) else Muted
    val desc = "${g.name}: about %.1f before and %.1f after, out of 5. Better %d of %d times.".format(g.stat.before, g.stat.after, g.stat.better, g.stat.n)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = desc }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(g.name, color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (g.stat.better > 0) "${g.stat.better} of ${g.stat.n} better" else "${g.stat.n} check-ins", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 8.dp))
        }
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            val r = 6.dp.toPx()
            val left = r + 1.dp.toPx(); val right = size.width - r - 1.dp.toPx()
            fun x(v: Double) = left + ((v - 1.0) / 4.0).toFloat().coerceIn(0f, 1f) * (right - left)
            val cy = size.height / 2
            drawLine(track.copy(alpha = 0.6f), Offset(left, cy), Offset(right, cy), 2.dp.toPx(), StrokeCap.Round)
            for (i in 1..5) drawCircle(track, 2.dp.toPx(), Offset(x(i.toDouble()), cy))
            val xb = x(g.stat.before)
            val xa = xb + (x(g.stat.after) - xb) * grow.value
            drawLine(afterC.copy(alpha = 0.55f), Offset(xb, cy), Offset(xa, cy), 3.dp.toPx(), StrokeCap.Round)
            drawCircle(p.card, r, Offset(xb, cy))
            drawCircle(beforeC, r - 1.dp.toPx(), Offset(xb, cy), style = Stroke(2.dp.toPx()))
            drawCircle(afterC, r, Offset(xa, cy))
        }
    }
}

@Composable
private fun ComfortRow(g: Feel.GameFeel, onPlay: () -> Unit) {
    val p = LocalPalette.current
    Glass(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "Play ${g.name}. ${Feel.comfortLine(g)}" },
        padding = 12.dp, onClick = onPlay) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(g.appid, g.name, Modifier.width(44.dp).height(60.dp), radius = 8.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(g.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(Feel.comfortLine(g), color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            Text("▶", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(CircleShape).background(p.accent).padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}
