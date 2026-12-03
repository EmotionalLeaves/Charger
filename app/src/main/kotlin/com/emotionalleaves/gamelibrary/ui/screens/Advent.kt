package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.domain.Advent
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.sin

/** Today teaser: only in December, and only while there's a door waiting. */
@Composable
fun AdventTeaser(state: AppState, waiting: Int) {
    Glass(glow = Color(0xFFF87171), padding = 14.dp, onClick = { state.push(Screen.Advent) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("🎄", fontSize = 34.sp)
            Column(Modifier.weight(1f)) {
                Text("Advent calendar", style = MaterialTheme.typography.titleMedium, color = TextMain)
                Text(if (waiting == 1) "Today's door is waiting." else "$waiting doors to open. Missed days wait for you.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun AdventScreen(state: AppState) = com.emotionalleaves.gamelibrary.ui.ForceDark { AdventScreenBody(state) }

/** Dark by design: stays dark in the light mode too (see ForceDark). */
@Composable
private fun AdventScreenBody(state: AppState) {
    val today = LocalDate.now()
    val version by state.repo.version.collectAsState()
    val opened by rememberIO(version, emptySet<Int>()) { state.repo.progress.adventOpened(today.year) }
    var justOpened by remember { mutableStateOf<Pair<Int, Advent.Gift>?>(null) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1E3A), Color(0xFF1B1036))))) {
        Snow(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize()) {
            ScreenBar(state, feature("advent").title)
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(if (Advent.season(today)) "A door a day until Christmas Eve. Missed one? It stays open for you until New Year's Eve."
                        else "Comes back every December.", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                items(Advent.LAYOUT) { day ->
                    Door(day, open = day in opened, unlocked = Advent.unlocked(day, today), isToday = today.dayOfMonth == day && Advent.season(today)) {
                        state.scope.launch {
                            val (g, r) = withContext(Dispatchers.IO) {
                                val pr = state.repo.progress
                                val before = pr.totalXp()
                                val g = pr.openAdvent(day) ?: return@withContext null
                                val gained = pr.totalXp() - before
                                g to pr.evaluate(state.repo.gameMap(), before).also { it.xp += gained }
                            } ?: return@launch
                            justOpened = day to g
                            state.sfx.play(if (g is Advent.Gift.Packs) "legendary" else "claim", 0.6f)
                            state.confetti.burst(if (g is Advent.Gift.Packs) 90 else 40)
                            state.reward(r)
                            state.repo.bump()
                        }
                    }
                }
                justOpened?.let { (d, g) ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Glass(glow = Gold) {
                            Text("Door $d: ${Advent.label(g)}", color = Gold, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Door(day: Int, open: Boolean, unlocked: Boolean, isToday: Boolean, onOpen: () -> Unit) {
    val swing by animateFloatAsState(if (open) -100f else 0f, tween(700, easing = FastOutSlowInEasing), label = "door")
    val gift = Advent.gift(day)
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().aspectRatio(0.8f).clip(shape)
        .background(Brush.radialGradient(listOf(Color(0xFFFDE68A).copy(alpha = 0.5f), Color(0xFF3B2A10))))
        .border(1.dp, Gold.copy(alpha = 0.4f), shape), contentAlignment = Alignment.Center) {
        // Behind the door: the gift (hidden from screen readers too, until the door opens).
        Column(if (open) Modifier else Modifier.clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(when (gift) { is Advent.Gift.Packs -> "🃏"; is Advent.Gift.Shards -> "✨"; is Advent.Gift.Xp -> "⭐" }, fontSize = 24.sp)
            Text(Advent.label(gift), color = Color.White, fontSize = 10.sp, textAlign = TextAlign.Center, lineHeight = 11.sp)
        }
        // The door swings open on its left hinge.
        Box(Modifier.fillMaxSize().graphicsLayer {
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f); rotationY = swing; cameraDistance = 10f * density
            alpha = if (swing < -95f) 0f else 1f
        }.clip(shape).background(Brush.linearGradient(
            if (day % 3 == 0) listOf(Color(0xFFB91C1C), Color(0xFF7F1D1D)) else if (day % 3 == 1) listOf(Color(0xFF15803D), Color(0xFF14532D)) else listOf(Color(0xFF1D4ED8), Color(0xFF1E3A8A))))
            // Today's door and any missed ones still waiting get a gold edge, so it's clear they can be opened.
            .border(if (unlocked && !open) 2.dp else 1.dp, if (isToday && !open) Gold else if (unlocked && !open) Gold.copy(alpha = 0.6f) else Color(0x55FFFFFF), shape)
            .semantics { stateDescription = when { open -> "opened"; unlocked -> "ready to open"; else -> "opens on December $day" } }
            .pressable { if (unlocked && !open) onOpen() },
            contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$day", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(if (unlocked) (if (isToday) "today" else "open me") else "🔒", color = Color.White.copy(alpha = 0.75f), fontSize = 10.sp)
            }
        }
    }
}

/** Gentle snowfall, drawn from a clock (no state per flake). Off in calm visuals. */
@Composable
private fun Snow(modifier: Modifier) {
    if (LocalCalm.current) return
    val t = rememberInfiniteTransition(label = "snow")
    val clock by t.animateFloat(0f, 1000f, infiniteRepeatable(tween(1_000_000, easing = LinearEasing)), label = "c")
    Canvas(modifier) {
        val time = clock
        for (i in 0 until 70) {
            val seed = (i * 7919 % 1000) / 1000f
            val speed = 0.02f + (i % 7) * 0.006f
            val y = ((seed + time * speed) % 1f) * size.height
            val x = ((i * 3571 % 1000) / 1000f) * size.width + sin(time * 0.6f + i) * 14f
            val r = 1.2f + (i % 4) * 0.9f
            drawCircle(Color.White.copy(alpha = 0.25f + (i % 5) * 0.1f), r * density, Offset(x, y))
        }
    }
}
