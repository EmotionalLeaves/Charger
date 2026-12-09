package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.TextMain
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.ui.*

/**
 * Everything the app can do, on one calm page, grouped by what you're in the mood for. The app has grown a lot;
 * this is the map, so nothing good stays hidden (and nothing has to be remembered).
 */
/** Explore's "look back" group; Progress shows the same tiles. */
const val LOOK_BACK = "📖 Look back"

val EXPLORE_GROUPS: List<Pair<String, List<String>>> = listOf(
    "🎮 Help me pick a game" to listOf("ask", "wheel", "showdown", "plan", "goals", "triage", "smart", "discover", "sale", "deals"),
    "🐾 Your companion" to listOf("room", "starcatch"),
    "🃏 Collect & play" to listOf("packs", "duel", "journey", "advent", "world"),
    LOOK_BACK to listOf("card", "memories", "insights", "feel", "week", "sky", "trophies", "achievements", "dna", "journal", "year"),
    "👥 With friends" to listOf("friends"),
    "🗞️ From your games" to listOf("news"),
)

/** The features of one Explore group, in order. */
fun exploreGroup(title: String): List<Feature> = EXPLORE_GROUPS.first { it.first == title }.second.map { feature(it) }

@Composable
fun ExploreScreen(state: AppState) {
    val p = LocalPalette.current
    // Two roomier columns on a narrow phone with large text (three squeezed names like "Showdown" down to a different size from the rest).
    val cols = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / androidx.compose.ui.platform.LocalDensity.current.fontScale < 260f) 2 else 3
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, "🧭 Explore")
        LazyVerticalGrid(GridCells.Fixed(cols), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Everything in Game Library, in one place. Tip: Library search finds these too.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "discover-features") { DiscoverFeaturesRow(state) }
            EXPLORE_GROUPS.forEach { (title, names) ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "h:$title") {
                    Text(title, color = TextMain, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp).semantics { heading() })
                }
                items(names.map { feature(it) }, key = { "f:" + it.id }) { f ->
                    Column(Modifier.clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(p.cardHi, p.card)))
                        // Light: the theme's hairline (a 6% ink edge left white tiles floating on the pale page).
                        .border(1.dp, if (p.light) p.line.copy(alpha = 0.55f) else TextMain.copy(alpha = 0.06f), RoundedCornerShape(18.dp))
                        .semantics(mergeDescendants = true) { role = androidx.compose.ui.semantics.Role.Button }.pressable { f.open(state) }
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
