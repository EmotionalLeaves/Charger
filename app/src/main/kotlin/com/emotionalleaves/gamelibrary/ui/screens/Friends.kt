package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil3.compose.AsyncImage
import com.emotionalleaves.gamelibrary.data.Friend
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.LocalPalette

/** Friends who are in a game right now, from your Steam friends list. Hidden when nobody's playing or the list is private. */
@Composable
fun rememberFriendsPlaying(state: AppState): List<Friend> {
    val repo = state.repo
    var friends by remember { mutableStateOf<List<Friend>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val on = repo.hasAccount && repo.db.bool("show_friends", true)
    LaunchedEffect(tick, on) { friends = if (!on) null else runCatching { repo.friends() }.getOrNull() ?: friends }
    // The same list until the friends list itself changes, so Today's card can skip rebuilding.
    val f = friends
    return remember(f) { f.orEmpty().filter { it.playing } }
}

@Composable
fun FriendsNowCard(state: AppState, playing: List<Friend>) {
    val games by state.repo.games.collectAsState()
    val owned = remember(games) { games.associateBy { it.appid } }
    val p = LocalPalette.current
    Glass(padding = 14.dp) {
        Text("👥 Friends playing now", style = MaterialTheme.typography.titleMedium, color = TextMain)
        val together = playing.filter { it.gameId in owned }
        Text(
            if (together.isNotEmpty()) "${together.first().name} is in ${together.first().gameName ?: "a game"}, and you have it too. A good night to join in?"
            else "See what your friends are into tonight.",
            color = Muted, style = MaterialTheme.typography.bodySmall,
        )
        Row(Modifier.fadingHScroll().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            playing.take(12).forEach { f ->
                val mine = f.gameId != null && f.gameId in owned
                Column(
                    Modifier.width(92.dp).clip(RoundedCornerShape(14.dp)).background(TextMain.copy(alpha = 0.13f))
                        .pressable {
                            val id = f.gameId ?: return@pressable
                            if (mine) state.push(Screen.Game(id)) else state.openUrl("https://store.steampowered.com/app/$id/")
                        }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        AsyncImage(f.avatar, f.name, Modifier.size(52.dp).clip(CircleShape).border(2.dp, Color(0xFF4ADE80), CircleShape), contentScale = ContentScale.Crop)
                        if (mine) Box(Modifier.align(Alignment.BottomEnd).size(18.dp).clip(CircleShape).background(p.accent2), contentAlignment = Alignment.Center) {
                            Text("✓", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text(f.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    Text(f.gameName ?: "In a game", color = if (mine) p.accent2 else Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** "Ari has played 120 h. Bo and 3 more own it too." */
fun friendOwnersLine(owners: List<com.emotionalleaves.gamelibrary.data.Repo.FriendOwner>): String {
    if (owners.isEmpty()) return ""
    val top = owners.first()
    val rest = owners.drop(1)
    val first = if (top.minutes >= 120) "${top.name} has played ${top.minutes / 60} h" else "${top.name} has it"
    return when (rest.size) {
        0 -> "$first."
        1 -> "$first, and ${rest[0].name} too."
        else -> "$first. ${rest[0].name} and ${rest.size - 1} more friend${if (rest.size > 2) "s" else ""} own it too."
    }
}
