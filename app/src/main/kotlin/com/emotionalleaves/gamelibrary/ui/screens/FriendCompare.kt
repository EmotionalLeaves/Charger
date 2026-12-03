package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable

/** Your friends (whose libraries are public), and side-by-side hours for the games you share. */
@Composable
fun FriendsScreen(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val friends by rememberIO(version, null as List<Repo.FriendRow>?) { repo.friendList() }
    var open by remember { mutableStateOf<Repo.FriendRow?>(null) }
    androidx.activity.compose.BackHandler(enabled = open != null) { open = null }
    val f = open
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, if (f == null) feature("friends").title else "You & ${f.name}", onBack = { if (open != null) open = null else state.pop() })
        if (f != null) { Compare(state, f); return@Column }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val list = friends
            when {
                list == null -> item { Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = Muted, strokeWidth = 2.dp)
                    Text("Looking up your friends…", color = Muted)
                } }
                list.isEmpty() -> item {
                    com.emotionalleaves.gamelibrary.ui.EmptyNote("👥", "Friends with public game libraries show up here (checked once a day). Needs Settings → Friends on, and your friends list visible on Steam.",
                        action = "Open Settings") { state.stack.clear(); state.tab = 4 }
                }
                else -> items(list, key = { it.steamid }) { r ->
                    Glass(padding = 12.dp, onClick = { open = r }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AsyncImage(r.avatar, r.name, Modifier.size(44.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                            Column(Modifier.weight(1f)) {
                                Text(r.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${r.shared} games in common", color = Muted, style = MaterialTheme.typography.labelSmall)
                            }
                            Text("›", color = Muted, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Compare(state: AppState, f: Repo.FriendRow) {
    val rows by rememberIO(f.steamid, null as List<Triple<GameView, Int, Int>>?) { state.repo.compareWith(f.steamid) }
    val p = LocalPalette.current
    val list = rows ?: return
    // Games they love that you own but haven't really tried: the best kind of recommendation.
    val tips = list.filter { it.third >= 600 && it.second < 60 }.sortedByDescending { it.third }.take(10)
    val you = list.sumOf { it.second }; val them = list.sumOf { it.third }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Glass {
                Text("${list.size} games in common", style = MaterialTheme.typography.titleLarge, color = TextMain)
                Text("In those: you ${Logic.fmtHours(you)} · ${f.name} ${Logic.fmtHours(them)}", color = Muted, style = MaterialTheme.typography.bodySmall)
                if (list.size >= 10) com.emotionalleaves.gamelibrary.ui.SoftButton("🤺 Card duel vs ${f.name}'s deck", Modifier.fillMaxWidth()) {
                    state.push(Screen.DuelFriend(f.steamid, f.name))
                }
            }
        }
        if (tips.isNotEmpty()) {
            item { SectionTitle("💜 ${f.name} loves these, and you own them") }
            items(tips, key = { "t${it.first.appid}" }) { (g, _, theirs) ->
                Glass(padding = 10.dp, onClick = { state.push(Screen.Game(g.appid)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Cover(g.appid, g.name, Modifier.width(80.dp).height(37.dp), wide = true, radius = 6.dp)
                        Column(Modifier.weight(1f)) {
                            Text(g.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${f.name}: ${Logic.fmtHours(theirs)} · you: ${if (g.playtime > 0) Logic.fmtHours(g.playtime) else "not yet"}", color = Gold, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        item { SectionTitle("Side by side") }
        items(list.take(60), key = { "c${it.first.appid}" }) { (g, mine, theirs) ->
            val max = maxOf(mine, theirs, 1).toFloat()
            Column(Modifier.fillMaxWidth().pressable { state.push(Screen.Game(g.appid)) }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(g.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Bar("You", mine, mine / max, p.accent2)
                Bar(f.name, theirs, theirs / max, Gold)
            }
        }
    }
}

@Composable
private fun Bar(who: String, minutes: Int, frac: Float, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(who, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(64.dp))
        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(TextMain.copy(alpha = 0.13f))) {
            Box(Modifier.fillMaxWidth(frac.coerceIn(0.01f, 1f)).height(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        }
        Text(if (minutes > 0) Logic.fmtHours(minutes) else "—", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(52.dp))
    }
}
