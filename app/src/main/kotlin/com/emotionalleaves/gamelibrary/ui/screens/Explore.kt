package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.ui.*

/**
 * Everything the app can do, on one calm page, grouped by what you're in the mood for. The app has grown a lot;
 * this is the map, so nothing good stays hidden (and nothing has to be remembered).
 */
val EXPLORE_GROUPS: List<Pair<String, List<String>>> = listOf(
    "🎮 Help me pick a game" to listOf("Spin the wheel", "Showdown", "Play plan", "Sort your backlog", "Games you might like", "Sale plan"),
    "🐾 Your companion" to listOf("Companion's room", "Star Catch"),
    "🃏 Collect & play" to listOf("Open packs", "Card duel", "Journey", "Advent calendar", "World map"),
    "📖 Look back" to listOf("Your week", "Your sky", "Trophy room", "Achievements", "Your DNA", "Journal", "Wrapped"),
    "👥 Elsewhere" to listOf("Friends", "Settings"),
)

@Composable
fun ExploreScreen(state: AppState) {
    val p = LocalPalette.current
    val byName = FEATURES.associateBy { it.name }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, "🧭 Explore")
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(span = { GridItemSpan(3) }) {
                Text("Everything in Game Library, in one place. Tip: Library search finds these too.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            EXPLORE_GROUPS.forEach { (title, names) ->
                item(span = { GridItemSpan(3) }, key = "h:$title") {
                    Text(title, color = TextMain, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
                }
                items(names.mapNotNull { byName[it] }, key = { "f:" + it.name }) { f ->
                    Column(Modifier.clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(p.cardHi, p.card)))
                        .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(18.dp)).pressable { f.open(state) }
                        .heightIn(min = 112.dp).padding(vertical = 12.dp, horizontal = 6.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                        Text(f.emoji, fontSize = 28.sp)
                        FitText(f.name, color = TextMain, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
            }
        }
    }
}
