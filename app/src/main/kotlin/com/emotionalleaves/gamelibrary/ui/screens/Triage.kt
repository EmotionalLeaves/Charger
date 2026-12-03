package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import com.emotionalleaves.gamelibrary.ui.GreenFill
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Ten cards per round, so sorting never turns into a chore. */
const val TRIAGE_ROUND = 10

/** Unplayed games you haven't sorted yet, the ones you've owned longest first. */
fun triagePool(games: List<GameView>, skipped: Set<Int>): List<GameView> = games
    .filter { Logic.eligible(it) && it.playtime == 0 && it.status == null && it.appid !in skipped }
    .sortedBy { it.firstSeen }

/**
 * Swipe your unplayed games like cards: right = "I want to play this" (goes to Up next), left = "not for me",
 * up = "maybe later". Each choice counts as sorting (XP, capped daily) and can be undone.
 */
@Composable
fun TriageScreen(state: AppState) {
    val repo = state.repo
    val skipped = remember { repo.db.intList("triage_skipped").toMutableSet() }
    val decided = remember { mutableSetOf<Int>() }
    var busy by remember { mutableStateOf(false) }
    val deck = remember { mutableStateListOf<GameView>().apply { addAll(triagePool(repo.games.value, skipped).take(TRIAGE_ROUND)) } }
    var want by remember { mutableIntStateOf(0) }
    var nope by remember { mutableIntStateOf(0) }
    var later by remember { mutableIntStateOf(0) }
    var last by remember { mutableStateOf<Pair<GameView, String>?>(null) }
    val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val p = LocalPalette.current

    fun decide(choice: String) {
        if (busy || offset.isRunning) return   // a second tap mid-swipe would decide the same card twice and skip the next
        busy = true
        val g = deck.firstOrNull() ?: return
        decided += g.appid
        scope.launch {
            val target = when (choice) { "want" -> Offset(1400f, 0f); "nope" -> Offset(-1400f, 0f); else -> Offset(0f, -1800f) }
            state.sfx.play("flip", 0.5f)
            offset.animateTo(target, tween(220))
            deck.removeAt(0); offset.snapTo(Offset.Zero); busy = false
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            last = g to choice
            withContext(Dispatchers.IO) {
                when (choice) {
                    "want" -> { want++; val l = repo.db.intList("up_next"); if (g.appid !in l && l.size < UP_NEXT_MAX) repo.db.setInts("up_next", l + g.appid) }   // never pushes out your own pins
                    "nope" -> { nope++; repo.db.updateUserGame(g.appid, status = "Not for me") }
                    else -> { later++; skipped += g.appid; repo.db.setInts("triage_skipped", skipped.toList()) }
                }
            }
            if (choice != "later") state.record("organize", g.appid, "triage:${g.appid}", label = "Sorted your library")
        }
    }

    fun undo() {
        val (g, choice) = last ?: return
        last = null
        scope.launch {
            withContext(Dispatchers.IO) {
                when (choice) {
                    "want" -> { want--; repo.db.setInts("up_next", repo.db.intList("up_next") - g.appid) }
                    "nope" -> { nope--; repo.db.updateUserGame(g.appid, status = null) }
                    else -> { later--; skipped -= g.appid; repo.db.setInts("triage_skipped", skipped.toList()) }
                }
            }
            deck.add(0, g); repo.reload()
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("triage").title)
        Text("Right: want to play · Left: not for me · Up: maybe later", color = Muted, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp))
        Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            val top = deck.firstOrNull()
            if (top == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("✨", fontSize = 56.sp)
                    Text("Round done!", style = MaterialTheme.typography.headlineMedium, color = TextMain)
                    Text("$want to play · $nope not for you · $later for later", color = Muted, textAlign = TextAlign.Center)
                    Text("Your choices make Pick-for-me smarter.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    // Leave out everything decided this session and everything already in Up next.
                    val seen = skipped + decided + repo.db.intList("up_next")
                    val more = triagePool(repo.games.value, seen).isNotEmpty()
                    if (more) PrimaryButton("Another round") { deck.addAll(triagePool(repo.games.value, seen).take(TRIAGE_ROUND)) }
                    else PrimaryButton("Done") { state.pop() }
                }
            } else {
                val o0 = offset.value
                // The light behind the deck takes the colour of where you're about to throw the card.
                val glow = when { o0.x > 80 -> Green; o0.x < -80 -> Color(0xFF94A3B8); o0.y < -100 -> Gold; else -> p.accent }
                com.emotionalleaves.gamelibrary.ui.LightRays(glow, Modifier.size(460.dp), intensity = 0.4f + (kotlin.math.abs(o0.x) + kotlin.math.abs(o0.y)) / 600f)
                deck.getOrNull(1)?.let { Box(Modifier.graphicsLayer { scaleX = 0.92f; scaleY = 0.92f; alpha = 0.6f }) { GameCard(it, width = 250.dp) } }
                val o = offset.value
                Box(
                    Modifier.graphicsLayer { translationX = o.x; translationY = o.y; rotationZ = o.x / 40f }
                        .pointerInput(top.appid) {
                            detectDragGestures(
                                onDragEnd = {
                                    val v = offset.value
                                    when {
                                        v.x > 260 -> decide("want")
                                        v.x < -260 -> decide("nope")
                                        v.y < -300 -> decide("later")
                                        else -> scope.launch { offset.animateTo(Offset.Zero, spring()) }
                                    }
                                },
                            ) { ch, d -> ch.consume(); scope.launch { offset.snapTo(offset.value + d) } }
                        },
                ) {
                    GameCard(top, width = 250.dp)
                    val label = when { o.x > 80 -> "WANT" to GreenFill; o.x < -80 -> "NOPE" to Color(0xFF94A3B8); o.y < -100 -> "LATER" to GoldFill; else -> null }
                    label?.let { (t, c) ->
                        Text(t, color = c, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.align(Alignment.Center)
                            .clip(RoundedCornerShape(10.dp)).background(Color(0xCC0D0A22)).padding(horizontal = 14.dp, vertical = 6.dp))
                    }
                }
            }
        }
        if (deck.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(bottom = 28.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            RoundAction("👎", "Not for me", Color(0xFF475569)) { decide("nope") }
            RoundAction("⏭️", "Later", p.cardHi) { decide("later") }
            RoundAction("💜", "Want", p.accent) { decide("want") }
        }
        if (last != null) Text("↶ Undo last", color = p.accent2, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp).clip(RoundedCornerShape(20.dp)).pressable { undo() }.padding(horizontal = 16.dp, vertical = 12.dp))
    }
}

@Composable
private fun RoundAction(emoji: String, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        com.emotionalleaves.gamelibrary.ui.IconTap(label, Modifier.background(color, CircleShape), size = 64.dp, onClick = onClick) { Text(emoji, fontSize = 28.sp) }
        Text(label, color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}
