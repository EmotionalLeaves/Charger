package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable

/** Achievements most players already have but you don't: little, reachable goals across your whole library. */
@Composable
fun EasyWinsScreen(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val wins by rememberIO(version, null as List<Repo.EasyWin>?) { repo.easyWins() }
    val sum by rememberIO(version, null as Repo.AchSummary?) { repo.achSummary() }
    var band by remember { mutableStateOf(50) }
    val rare by rememberIO(version, emptyList<Repo.EasyWin>()) { repo.rarestOwned() }
    val recent by rememberIO(version, emptyList<Repo.EasyWin>()) { repo.recentlyEarned() }
    val p = LocalPalette.current
    // Start on the narrowest band that actually has something in it.
    androidx.compose.runtime.LaunchedEffect(wins) { wins?.let { w -> band = listOf(50, 30, 20).firstOrNull { b -> w.any { it.ach.pct >= b } } ?: 50 } }
    val shown = wins.orEmpty().filter { it.ach.pct >= band }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("achievements").title)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Glass(padding = 14.dp) {
                    val s = sum
                    if (s == null || s.total == 0) Text("Achievements show up here once your games have synced (games you've played an hour or more).", color = Muted)
                    else {
                        Text("${s.got} of ${s.total} achievements", style = MaterialTheme.typography.titleLarge, color = TextMain)
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(TextMain.copy(alpha = 0.13f))) {
                            Box(Modifier.fillMaxWidth(s.got.toFloat() / s.total).height(8.dp).clip(RoundedCornerShape(4.dp))
                                .background(Brush.horizontalGradient(listOf(p.accent, Gold))))
                        }
                        Text("Across ${s.games} game${if (s.games == 1) "" else "s"}" + if (s.perfect > 0) " · ${s.perfect} at 100% 🏆" else "", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (recent.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("🕒 Recently earned", style = MaterialTheme.typography.titleMedium, color = TextMain)
                    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        recent.forEach { w ->
                            Column(Modifier.width(92.dp).pressable { state.push(Screen.Game(w.game.appid)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                AchIcon(w.ach.icon, w.ach.name, 52.dp)
                                Text(w.ach.name, color = TextMain, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(java.time.Instant.ofEpochSecond(w.ach.at).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("d MMM")),
                                    color = Muted, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
            if (rare.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("💎 Your rarest", style = MaterialTheme.typography.titleMedium, color = TextMain)
                    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rare.forEach { w ->
                            Column(Modifier.width(92.dp).pressable { state.push(Screen.Game(w.game.appid)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(Brush.radialGradient(listOf(Gold.copy(alpha = 0.5f), Color.Transparent))),
                                    contentAlignment = Alignment.Center) {
                                    AchIcon(w.ach.icon, w.ach.name, 52.dp)
                                }
                                Text(w.ach.name, color = TextMain, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (w.ach.pct < 1f) "${"%.1f".format(w.ach.pct)}%" else "${w.ach.pct.toInt()}%", color = Gold, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Text("Only that share of players has each of these.", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("🎯 Easy ones to go for", style = MaterialTheme.typography.titleMedium, color = TextMain)
                    Text("Ones lots of players already have. A good pick when you want a small, clear goal.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(50 to "🟢 Most players", 30 to "🟡 Many", 20 to "🟠 Some").forEach { (k, v) -> Chip(v, band == k) { band = k } }
                    }
                }
            }
            when {
                wins == null -> item { Glass { Text("Gathering your achievements…", color = Muted) } }
                (sum?.total ?: 0) == 0 -> {}   // nothing synced yet: the card at the top already says so
                shown.isEmpty() -> item { com.emotionalleaves.gamelibrary.ui.EmptyNote(if (wins!!.isEmpty()) "🏆" else "🔭", if (wins!!.isEmpty()) "Nothing easy left. You're thorough!" else "None at this level. Try a wider band above.") }
                else -> items(shown) { w -> WinRow(state, w) }
            }
        }
    }
}

@Composable
private fun WinRow(state: AppState, w: Repo.EasyWin) {
    Glass(padding = 10.dp, onClick = { state.push(Screen.Game(w.game.appid)) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box {
                AchIcon(w.ach.icon, w.ach.name, 48.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(w.ach.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (w.ach.desc.isNotEmpty()) Text(w.ach.desc, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Cover(w.game.appid, w.game.name, Modifier.width(46.dp).height(21.dp), wide = true, radius = 4.dp)
                    Text(w.game.name, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${w.ach.pct.toInt()}%", color = if (w.ach.pct >= 50) Color(0xFF4ADE80) else Gold, style = MaterialTheme.typography.titleMedium)
                Text("of players", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** An achievement's icon on a soft tile with a medal behind it, so a missing or still-loading icon isn't an empty hole. */
@Composable
private fun AchIcon(url: String, name: String, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(LocalPalette.current.cardHi), contentAlignment = Alignment.Center) {
        Text("🏅", fontSize = (size.value * 0.42f).sp, modifier = Modifier.graphicsLayer { alpha = 0.45f })
        if (url.isNotBlank()) AsyncImage(url, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
