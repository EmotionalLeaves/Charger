package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.domain.Bingo
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Celebration
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.Soft
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** This week's Bingo card. Finished lines pay out by themselves (with a little party) the moment you see them. */
@Composable
fun BingoCard(state: AppState, st: ProgressStore.BingoState) {
    // [st] comes from Today's snapshot (which waits for the library, so a cold start never builds a card without your genres).
    val repo = state.repo
    val p = LocalPalette.current
    val done = st.done
    val unclaimed = st.lines.filter { it !in st.claimed }
    LaunchedEffect(st.week, unclaimed.size, st.full) {
        if (unclaimed.isEmpty() && !(st.full && !repo.db.bool("packref:bingo:${st.week}:full"))) return@LaunchedEffect
        kotlinx.coroutines.delay(500)
        val r = withContext(Dispatchers.IO) { repo.progress.claimBingo(repo.gameMap()) }
        if (r.packs > 0) {
            state.sfx.play("legendary", 0.6f); state.confetti.burst(if (st.full) 140 else 70)
            state.celebrations += Celebration.Message(if (st.full) "FULL CARD! 🎉" else "BINGO! 🎯",
                if (st.full) "You blacked out the whole card this week. +${r.packs} 🃏 packs." else "A line on your weekly card. +${r.packs} 🃏")
            state.reward(r.also { it.packs = 0 })
            repo.bump()
        }
    }
    // Lines draw themselves across the card when they're new on screen.
    val drawn = remember(st.week) { Animatable(0f) }
    LaunchedEffect(st.lines.size) { drawn.snapTo(0f); drawn.animateTo(1f, tween(700)) }
    // Folded by default to keep Today calm: a tiny preview of the card, tap to open it.
    var open by remember { mutableStateOf(repo.db.bool("bingo_open")) }
    Glass(padding = 14.dp) {
        Row(Modifier.fillMaxWidth().semantics { stateDescription = if (open) "Open" else "Folded" }.pressable { open = !open; state.scope.launch(Dispatchers.IO) { repo.db.set("bingo_open", open) } },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!open) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (r in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (c in 0..2) Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(if (done[r * 3 + c]) Gold else TextMain.copy(alpha = 0.2f)))
                }
            }
            // The count sits under the title, so the title never gets squeezed onto three lines (narrow phone, large text).
            Column(Modifier.weight(1f)) {
                com.emotionalleaves.gamelibrary.ui.FitText("🎯 Weekly Bingo", style = MaterialTheme.typography.titleMedium, color = TextMain, minScale = 0.85f)
                // No "0/8" to stare at: nothing until a line is done, then just what's done.
                val n = st.lines.size
                Text(if (n == 0) "Any one line is plenty." else "$n line${if (n == 1) "" else "s"} done ✓ · $ANY_ONE", color = if (n == 0) Muted else com.emotionalleaves.gamelibrary.ui.Green,
                    style = MaterialTheme.typography.bodySmall)
            }
            androidx.compose.material3.Icon(if (open) androidx.compose.material.icons.Icons.Rounded.KeyboardArrowUp else androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown, null, tint = Muted, modifier = Modifier.size(20.dp))
        }
        if (open) Box(Modifier.fillMaxWidth().aspectRatio(1.35f)) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in 0..2) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (col in 0..2) {
                        val i = row * 3 + col
                        val c = st.cells[i]
                        val ok = done[i]
                        val pop = remember(st.week, i) { Animatable(if (ok) 1f else 0.9f) }
                        LaunchedEffect(ok) { if (ok) pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy)) }
                        Box(
                            Modifier.weight(1f).fillMaxSize().graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (ok) Brush.linearGradient(listOf(p.accent.copy(alpha = 0.75f), p.accent2.copy(alpha = 0.55f)))
                                    else Brush.linearGradient(listOf(TextMain.copy(alpha = 0.09f), TextMain.copy(alpha = 0.05f))))
                                .border(1.dp, if (ok) Gold.copy(alpha = 0.7f) else TextMain.copy(alpha = 0.13f), RoundedCornerShape(12.dp))
                                .pressable {
                                    state.toast(if (c.id == Bingo.FREE) "Free space, on the house ✨"
                                        else "${c.emoji} ${c.text}" + if (ok) " ✓" else if (c.goal > 1) " (${st.have[i]}/${c.goal})" else "")
                                }
                                .padding(4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            // A square's words shrink to fit it with large text, rather than being cut off at the bottom.
                            com.emotionalleaves.gamelibrary.ui.ScaleDownToFit { Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (ok && c.id != Bingo.FREE) "✓" else c.emoji, fontSize = 20.sp, color = if (ok) Color.White else TextMain)
                                Text(c.text, color = if (ok) Color.White else Muted, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                                    maxLines = 2, lineHeight = 12.sp, fontSize = 10.sp)
                                if (!ok && c.goal > 1 && st.have[i] > 0) Text("${st.have[i]}/${c.goal}", color = Gold, fontSize = 10.sp, lineHeight = 11.sp)
                            } }
                        }
                    }
                }
            }
            // Gold strike-through for every finished line.
            Canvas(Modifier.fillMaxSize()) {
                val cw = size.width / 3f; val ch = size.height / 3f
                fun ctr(i: Int) = Offset((i % 3 + 0.5f) * cw, (i / 3 + 0.5f) * ch)
                st.lines.forEach { l ->
                    val (a, _, z) = Bingo.LINES[l]
                    val s = ctr(a); val e = ctr(z)
                    val k = drawn.value
                    drawLine(GoldFill.copy(alpha = 0.85f), s, Offset(s.x + (e.x - s.x) * k, s.y + (e.y - s.y) * k), 5.dp.toPx(), StrokeCap.Round)
                }
            }
        }
        if (!open) return@Glass
        val need = Bingo.closest(done)
        Text(
            when {
                st.full -> "Full card! See you Monday for a new one."
                need == 1 && st.lines.isEmpty() -> "One more square for Bingo!"
                st.lines.isNotEmpty() -> "Each line is a pack. Fill the whole card for 3 more."
                else -> "A new card every Monday. Each line is a pack. Tap a square to see it."
            },
            color = Muted, style = MaterialTheme.typography.bodySmall,
        )
    }
}
