package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.domain.News
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.EmptyNote
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Opens a post in the browser and remembers it as seen (off the main thread). */
private fun openPost(state: AppState, item: News.Item) {
    state.openUrl(item.url)
    state.scope.launch(Dispatchers.IO) { state.repo.news.markSeen(listOf(item.gid)); state.repo.bump() }
}

/** A small label: "Big update" in gold, "Event" in green. */
@Composable
private fun KindPill(kind: News.Kind) {
    if (kind == News.Kind.OTHER) return
    val c = if (kind == News.Kind.BIG) Gold else Green
    Text(kind.label, color = c, style = MaterialTheme.typography.labelSmall, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(c.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp))
}

// ------------------------------------------------------------------ the News screen

/**
 * Calm updates from the developers of the games you care about: at most one per game, a handful in all, from the last
 * month. Nothing to keep up with: "Mark all as seen" just takes the little dots (and the Today card) away.
 */
@Composable
fun NewsScreen(state: AppState) {
    val repo = state.repo
    val games by repo.games.collectAsState()
    val version by repo.version.collectAsState()
    val list by rememberIO(games to version, null as List<News.Surfaced>?) { repo.news.surfaced(games, repo.plans) }
    // Seen at once when tapped; saved off the main thread.
    var seenNow by remember { mutableStateOf(emptySet<String>()) }
    // A quiet check while you're here (each game at most once a day, so usually nothing to do).
    LaunchedEffect(Unit) { state.scope.launch { runCatching { repo.refreshNews() } } }
    val now = remember { ProgressStore.now() }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("news").title)
        val l = list
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "intro") {
                Text("From the developers of games you're playing, planning or taking a break from. Only the last month, one post per game.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            when {
                // While it reads: card-sized placeholders, so the list doesn't jump in.
                l == null -> items(3, key = { "ph$it" }) { com.emotionalleaves.gamelibrary.ui.Placeholder(132.dp) }
                l.isEmpty() -> item(key = "empty") {
                    EmptyNote("📰", "No news from your games lately. When a developer posts an update or an event, it'll be here.")
                }
                else -> {
                    val unseen = l.filter { !it.seen && it.item.gid !in seenNow }
                    item(key = "markall") {
                        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterEnd) {
                            if (unseen.isNotEmpty()) TextButton({
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                seenNow = seenNow + unseen.map { it.item.gid }
                                state.scope.launch(Dispatchers.IO) { repo.news.markSeen(unseen.map { it.item.gid }); repo.bump() }
                            }) { Text("Mark all as seen", color = LocalPalette.current.accent2) }
                            else Text("All caught up ✓", color = Muted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp))
                        }
                    }
                    items(l, key = { it.item.gid }) { s -> NewsRow(state, s, s.seen || s.item.gid in seenNow, now) { seenNow = seenNow + s.item.gid } }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun NewsRow(state: AppState, s: News.Surfaced, seen: Boolean, now: Long, onSeen: () -> Unit) {
    // Read as one button ("Hades, new, Big update, 2 days ago, Patch 1.0.38…") rather than six loose pieces.
    Glass(Modifier.semantics(mergeDescendants = true) { role = androidx.compose.ui.semantics.Role.Button }, padding = 12.dp, onClick = { onSeen(); openPost(state, s.item) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // A narrow phone gives the name and date more of the row.
            Cover(s.game.appid, s.game.name, Modifier.fillMaxWidth(0.32f).widthIn(max = 112.dp).aspectRatio(112f / 42f), wide = true, small = true, radius = 8.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s.game.name, color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                    if (!seen) Box(Modifier.size(7.dp).clip(CircleShape).background(LocalPalette.current.accent2).semantics { contentDescription = "New" })
                }
                // The date wraps under the pill rather than being cut ("3 d…") when there isn't room.
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    KindPill(s.item.kind)
                    Text(News.ago(s.item.at, now), color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
        Text(s.item.title, color = if (seen) TextMain.copy(alpha = 0.85f) else TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (s.item.preview.isNotEmpty()) Text(s.item.preview, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (s.comeBack) Text("🌱 A good time to come back: it changed since you last played.", color = Green, style = MaterialTheme.typography.labelMedium)
    }
}

// ------------------------------------------------------------------ the game page's quiet section

/**
 * The latest few developer posts for one game, folded to a single line until tapped. Shows what's saved at once, then
 * checks again if it's a day old. Nothing at all when the game has no posts.
 */
@Composable
fun GameNews(state: AppState, appid: Int, modifier: Modifier = Modifier, expanded: Boolean = false, empty: (@Composable () -> Unit)? = null) {
    val repo = state.repo
    val saved by rememberIO(appid, null as List<News.Item>?) { repo.news.forGame(appid) }
    var fresh by remember(appid) { mutableStateOf<List<News.Item>?>(null) }
    var checked by remember(appid) { mutableStateOf(false) }
    LaunchedEffect(appid) { fresh = runCatching { repo.newsFor(appid) }.getOrNull(); checked = true }
    val items = fresh ?: saved
    if (items.isNullOrEmpty()) {
        // [empty]: what a page of its own shows instead (a calm note once checked, a still placeholder until then).
        if (empty != null) { if (checked || saved != null) empty() else com.emotionalleaves.gamelibrary.ui.Placeholder(96.dp, modifier) }
        return
    }
    var open by rememberSaveable(appid) { mutableStateOf(false) }
    val now = remember { ProgressStore.now() }
    val p = LocalPalette.current
    // Expanded (the game page's News tab): every saved post, open from the start.
    if (expanded) { Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) { items.forEach { item -> NewsPostCard(state, item, now) } }; return }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).pressable { open = !open }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                SectionTitle("📰 News")
                if (!open) Text("Latest: ${items[0].title} · ${News.ago(items[0].at, now)}", color = Muted, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, if (open) "Hide news" else "Show news", tint = p.accent2)
        }
        if (open) items.take(News.PER_GAME).forEach { item -> NewsPostCard(state, item, now) }
    }
}

/** One developer post: its kind, how long ago, the title and a short preview. Tap to read it. */
@Composable
private fun NewsPostCard(state: AppState, item: News.Item, now: Long) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.card)
        .semantics(mergeDescendants = true) { role = androidx.compose.ui.semantics.Role.Button }.pressable { openPost(state, item) }.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KindPill(item.kind)
            Text(News.ago(item.at, now), color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.weight(1f))
            // Where a tap goes: the full post, on Steam.
            Text("Read ↗", color = p.accent2, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
        Text(item.title, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (item.preview.isNotEmpty()) Text(item.preview, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

// ------------------------------------------------------------------ Today's card (under "More for today")

/** A big update for a game you're playing, or a good time to come back to one you'd paused. Tap for the News screen. */
@Composable
internal fun NewsTodayCard(state: AppState, s: News.Surfaced) {
    // Tapping it counts as seeing it, so the card is done once you've looked.
    Glass(padding = 12.dp, onClick = {
        state.scope.launch(kotlinx.coroutines.Dispatchers.IO) { state.repo.news.markSeen(listOf(s.item.gid)); state.repo.bump() }
        state.push(Screen.News)
    }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(s.game.appid, s.game.name, Modifier.size(80.dp, 30.dp), wide = true, small = true, radius = 8.dp)
            Column(Modifier.weight(1f)) {
                Text("${feature("news").emoji} ${News.headline(s)}", color = Gold, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(News.subline(s), color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

