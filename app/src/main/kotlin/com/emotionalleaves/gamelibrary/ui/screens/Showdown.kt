package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.domain.Bracket
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Showdown: eight of your games face off two at a time. Tap the one you'd rather play; seven taps later there's a
 * champion, and it goes straight to the top of Up next. Leave halfway and it waits for you; undo any pick.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShowdownScreen(state: AppState) {
    val repo = state.repo
    val p = LocalPalette.current
    val games by repo.games.collectAsState()
    val byId = remember(games) { games.associateBy { it.appid } }
    var history by remember { mutableStateOf<List<Bracket>>(emptyList()) }
    var empty by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val b = withContext(Dispatchers.IO) {
            Bracket.decode(repo.db.str("showdown"))?.takeIf { br -> br.rounds.first().all { it in byId } }
                ?: Bracket.seed(repo.games.value, repo.db.intList("up_next"), repo.snoozed())
        }
        if (b == null) empty = true else history = listOf(b)
    }
    val bracket = history.lastOrNull()
    // Remember progress so leaving halfway doesn't lose it.
    LaunchedEffect(bracket) { bracket?.takeIf { it.champion == null }?.let { b -> withContext(Dispatchers.IO) { repo.db.set("showdown", b.encode()) } } }
    var crowned by remember { mutableStateOf(false) }
    LaunchedEffect(bracket?.champion) {
        val c = bracket?.champion ?: return@LaunchedEffect
        if (crowned) return@LaunchedEffect
        crowned = true
        state.sfx.play("legendary", 0.6f); state.confetti.burst(110)
        com.emotionalleaves.gamelibrary.ui.Haptics.burst(state.context)   // the crowning lands in the hand too
        val r = withContext(Dispatchers.IO) { repo.showdownWon(c) }
        state.reward(r)
    }
    fun restart() {
        state.scope.launch {
            val b = withContext(Dispatchers.IO) { repo.db.set("showdown", null); Bracket.seed(repo.games.value, repo.db.intList("up_next"), repo.snoozed()) }
            crowned = false
            if (b != null) history = listOf(b)
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("showdown").title)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when {
                empty -> com.emotionalleaves.gamelibrary.ui.EmptyNote("⚔️", "Showdown needs at least four games to play with. Sync your library first, then come back.")
                bracket == null -> Box(Modifier.height(300.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = p.accent2, strokeWidth = 3.dp) }
                bracket.champion != null -> Champion(state, byId[bracket.champion!!], onAgain = ::restart)
                else -> {
                    val m = bracket.match!!
                    Text(Bracket.roundName(bracket.round, bracket.size).uppercase(), color = p.accent2, style = MaterialTheme.typography.labelLarge, letterSpacing = 2.sp)
                    Text("Which would you rather play?", style = MaterialTheme.typography.headlineSmall, color = TextMain, textAlign = TextAlign.Center)
                    val a = byId[m.first]; val b = byId[m.second]
                    // Ignore a pick that lands after an undo or a new draw changed the bracket underneath it.
                    if (a != null && b != null) VersusRow(a, b) { winner -> if (history.lastOrNull() == bracket) history = history + bracket.pick(winner.appid) }
                    // Wraps onto a second line on a narrow phone or with large text, instead of squeezing the buttons.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                            Text("Pick ${bracket.picksMade + 1} of ${bracket.picksTotal}", color = Muted, style = MaterialTheme.typography.labelLarge)
                        }
                        if (history.size > 1) TextButton({ history = history.dropLast(1) }) { Text("↶ Undo", color = p.accent2, style = MaterialTheme.typography.labelLarge) }
                        TextButton(::restart) { Text("🔀 New eight", color = Muted, style = MaterialTheme.typography.labelLarge) }
                    }
                }
            }
            bracket?.let { BracketTree(it, byId) }
            // Hall of champions: earlier winners, and whether you've played them since.
            val past by rememberIO(bracket?.champion, emptyList<Pair<Int, Long>>()) { repo.pastChampions() }
            val shown = past.mapNotNull { (id, at) -> byId[id]?.let { it to at } }.filter { it.first.appid != bracket?.champion }
            if (shown.isNotEmpty()) Glass(padding = 12.dp) {
                Text("🏆 Hall of champions", style = MaterialTheme.typography.titleSmall, color = TextMain)
                shown.forEach { (g, at) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).pressable { state.push(Screen.Game(g.appid)) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Cover(g.appid, g.name, Modifier.size(64.dp, 30.dp), wide = true, small = true, radius = 6.dp)
                        Text(g.name, color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(if (g.lastPlayed > at) "played ✓" else "waiting", color = if (g.lastPlayed > at) Green else Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/** The two contenders. The one you tap leaps forward; the other bows out. */
@Composable
private fun VersusRow(a: GameView, b: GameView, onPick: (GameView) -> Unit) {
    val scope = rememberCoroutineScope()
    val enter = remember(a.appid, b.appid) { Animatable(0f) }
    val left = remember(a.appid, b.appid) { Animatable(0f) }    // -1 lost … 0 … 1 won
    val right = remember(a.appid, b.appid) { Animatable(0f) }
    var busy by remember(a.appid, b.appid) { mutableStateOf(false) }
    LaunchedEffect(a.appid, b.appid) { enter.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 220f)) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun choose(win: GameView, isLeft: Boolean) {
        if (busy) return
        busy = true
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        scope.launch {
            launch { (if (isLeft) left else right).animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f)) }
            launch { (if (isLeft) right else left).animateTo(-1f, tween(380, easing = FastOutSlowInEasing)) }
            delay(520)
            onPick(win)
        }
    }
    // Two cards side by side on any phone: on a narrow one they shrink a little rather than run off the edge.
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val card = ((maxWidth - 16.dp) / 2 - 8.dp).coerceIn(110.dp, 150.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Contender(a, -1f, enter, left, card) { choose(a, true) }
            Contender(b, 1f, enter, right, card) { choose(b, false) }
        }
        // The VS badge in the middle, with a little spark.
        Box(Modifier.size(56.dp).graphicsLayer { val e = enter.value; scaleX = e; scaleY = e; rotationZ = (1f - e) * 180f }
            .clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xFFFFE08A), GoldFill, Color(0xFFD97706))))
            .border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape), contentAlignment = Alignment.Center) {
            Text("VS", color = Color(0xFF3B2300), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Contender(g: GameView, side: Float, enter: Animatable<Float, *>, state: Animatable<Float, *>, card: androidx.compose.ui.unit.Dp, onTap: () -> Unit) {
    val sub = when {
        g.status == "Playing" -> "You're playing this"
        g.playtime == 0 -> "Never played"
        else -> "${com.emotionalleaves.gamelibrary.domain.Logic.fmtHours(g.playtime)} so far"
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.width(card + 8.dp).semantics(mergeDescendants = true) {
            role = androidx.compose.ui.semantics.Role.Button; contentDescription = "Pick ${g.name}. $sub"
        }.graphicsLayer {
            val e = enter.value; val s = state.value
            translationX = (1f - e) * side * 400f + (if (s < 0) -s * side * 60f else 0f)
            translationY = if (s < 0) -s * 120f else -s * 16f
            val sc = 1f + (if (s > 0) s * 0.08f else s * 0.25f)
            scaleX = sc; scaleY = sc
            rotationZ = (1f - e) * side * 20f + (if (s < 0) -s * side * 25f else 0f)
            alpha = if (s < 0) 1f + s else 1f
        }.pressable(onTap)) {
        GameCard(g, width = card)
        Text(sub, color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** The whole bracket at a glance: art thumbnails, winners lit up, the path to the trophy. */
@Composable
private fun BracketTree(b: Bracket, byId: Map<Int, GameView>) {
    val p = LocalPalette.current
    val cols = generateSequence(b.size) { if (it > 1) it / 2 else null }.toList()   // 8,4,2,1
    val current = b.match
    Glass(padding = 12.dp) {
        Text("The bracket", style = MaterialTheme.typography.titleSmall, color = TextMain)
        val slotH = 30.dp; val gap = 6.dp
        val totalH = slotH * b.size + gap * (b.size - 1)
        Box(Modifier.fillMaxWidth().height(totalH)) {
            // Connector lines.
            Canvas(Modifier.matchParentSize()) {
                val colW = size.width / cols.size
                val sh = slotH.toPx(); val g = gap.toPx()
                fun centerY(col: Int, i: Int): Float { val span = 1 shl col; val top = i * span * (sh + g); return top + (span * (sh + g) - g) / 2 }
                for (c in 0 until cols.size - 1) for (i in 0 until cols[c]) {
                    val x1 = c * colW + colW * 0.86f; val x2 = (c + 1) * colW + colW * 0.04f
                    val y1 = centerY(c, i); val y2 = centerY(c + 1, i / 2)
                    val from = b.rounds.getOrNull(c)?.getOrNull(i)
                    val lit = from != null && b.rounds.getOrNull(c + 1)?.getOrNull(i / 2) == from
                    val col = if (lit) GoldFill.copy(alpha = 0.9f) else p.text.copy(alpha = 0.12f)
                    val mx = (x1 + x2) / 2
                    drawLine(col, Offset(x1, y1), Offset(mx, y1), 2.dp.toPx())
                    drawLine(col, Offset(mx, y1), Offset(mx, y2), 2.dp.toPx())
                    drawLine(col, Offset(mx, y2), Offset(x2, y2), 2.dp.toPx())
                }
            }
            Row(Modifier.matchParentSize()) {
                cols.forEachIndexed { c, n ->
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        for (i in 0 until n) {
                            val span = 1 shl c
                            val id = b.rounds.getOrNull(c)?.getOrNull(i)
                            val inMatch = current != null && id != null && (id == current.first || id == current.second) && c == b.round
                            val out = id != null && c < b.rounds.size - 1 && b.rounds[c + 1].size > i / 2 && b.rounds[c + 1][i / 2] != id
                            val top = (slotH + gap) * (i * span) + ((slotH + gap) * span - gap - slotH) / 2
                            Box(Modifier.padding(top = top).fillMaxWidth(0.82f).height(slotH).clip(RoundedCornerShape(8.dp))
                                .background(p.text.copy(alpha = 0.06f))
                                .then(if (inMatch) Modifier.border(2.dp, p.accent2, RoundedCornerShape(8.dp)) else if (c == cols.lastIndex && id != null) Modifier.border(2.dp, Gold, RoundedCornerShape(8.dp)) else Modifier)
                                .graphicsLayer { alpha = if (out) 0.35f else 1f }) {
                                val g = id?.let { byId[it] }
                                if (g != null) Cover(g.appid, g.name, Modifier.fillMaxSize(), wide = true, small = true, radius = 8.dp)
                                else if (c == cols.lastIndex) Text("🏆", Modifier.align(Alignment.Center))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Champion(state: AppState, g: GameView?, onAgain: () -> Unit) {
    val p = LocalPalette.current
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 160f)) }
    Text("YOUR CHAMPION", color = Gold, style = MaterialTheme.typography.labelLarge, letterSpacing = 3.sp)
    Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
        LightRays(Gold, Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha; alpha = pop.value.coerceIn(0f, 1f); scaleX = 1.5f; scaleY = 1.5f }, intensity = 0.9f)
        if (g != null) Box(Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = (1f - pop.value) * 30f }) { GameCard(g, width = 170.dp, foil = true) }
    }
    if (g != null) {
        Text(g.name, style = MaterialTheme.typography.headlineSmall, color = TextMain, textAlign = TextAlign.Center)
        Text("📌 Pinned to the top of Up next — it's your pick on Today.", color = Muted, textAlign = TextAlign.Center)
        // The button promises 15 minutes, so that's the plan it starts (not whatever length was chosen last time).
        PrimaryButton("Play it now · 15 min", Modifier.fillMaxWidth()) { state.pop(); state.push(Screen.Play(null, g.appid, 15)) }
    }
    TextButton(onAgain) { Text("Another showdown", color = p.accent2) }
}
