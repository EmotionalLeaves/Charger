package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.TextMain
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private data class Entry(val id: Long, val appid: Int, val name: String, val at: Long, val minutes: Int?, val before: Int?, val after: Int?, val note: String?)

/** Every session you've played through the app, newest first: when, how long, how it felt, and where you left off. */
@Composable
fun JournalScreen(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val entries by rememberIO(version, null as List<Entry>?) {
        // ended_at is when you checked in afterwards, which can be much later, so the time shown is capped at the planned length.
        repo.db.query("SELECT s.id, s.appid, COALESCE(g.name, 'A game'), s.started_at, s.ended_at, s.mood_before, s.mood_after, s.note, s.planned_min FROM sessions s " +
            "LEFT JOIN games g ON g.appid = s.appid ORDER BY s.started_at DESC LIMIT 200") {
            Entry(it.getLong(0), it.getInt(1), it.getString(2), it.getLong(3),
                if (it.isNull(4)) null else ((it.getLong(4) - it.getLong(3)) / 60).toInt().coerceIn(1, it.getInt(8).coerceAtLeast(1)),
                if (it.isNull(5)) null else it.getInt(5), if (it.isNull(6)) null else it.getInt(6), it.getString(7))
        }
    }
    val zone = ZoneId.systemDefault()
    // The session that's running right now, if any (so its row says "playing now").
    val liveId by rememberIO(version, null as Long?) { com.emotionalleaves.gamelibrary.notify.PlaySessions.open(repo.db)?.id }
    // 📸 Memories beside the day they're from: only the days shown are looked up.
    val photos by rememberIO(version to entries, emptyMap<java.time.LocalDate, List<com.emotionalleaves.gamelibrary.domain.Memory>>()) {
        val days = entries.orEmpty().mapTo(HashSet()) { Instant.ofEpochSecond(it.at).atZone(zone).toLocalDate() }
        memoriesByDay(state, days)
    }
    val dayFmt = DateTimeFormatter.ofPattern("EEEE d MMMM")
    val today = java.time.LocalDate.now(zone)
    val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("journal").title)
        val list = entries
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                // Placeholder rows the size of real ones, so the list doesn't jump when it arrives.
                list == null -> items(3, key = { "ph$it" }) { Glass(padding = 10.dp) { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.emotionalleaves.gamelibrary.ui.Shimmer(Modifier.width(72.dp).height(34.dp).clip(RoundedCornerShape(6.dp)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.emotionalleaves.gamelibrary.ui.Shimmer(Modifier.fillMaxWidth(0.6f).height(12.dp).clip(RoundedCornerShape(4.dp)))
                        com.emotionalleaves.gamelibrary.ui.Shimmer(Modifier.fillMaxWidth(0.3f).height(10.dp).clip(RoundedCornerShape(4.dp)))
                    }
                } } }
                list.isEmpty() -> item(key = "empty") {
                    com.emotionalleaves.gamelibrary.ui.EmptyNote("📔", "Sessions you play from the app show up here, with how they felt and where you left off.",
                        action = "🎡 Play something now") { state.push(Screen.Play(null, null)) }
                }
                else -> {
                    var lastDay = ""
                    list.forEach { e ->
                        val day = Instant.ofEpochSecond(e.at).atZone(zone).format(dayFmt)
                        if (day != lastDay) {
                            val date = Instant.ofEpochSecond(e.at).atZone(zone).toLocalDate()
                            // "Today" and "Yesterday" read quicker than a full date; older days keep theirs.
                            val title = when (date) { today -> "Today"; today.minusDays(1) -> "Yesterday"; else -> day }
                            lastDay = day; item(key = "d:$day:${e.id}") { Text(title, color = TextMain, style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp).semantics { heading() }) }
                            photos[Instant.ofEpochSecond(e.at).atZone(zone).toLocalDate()]?.let { ph -> item(key = "m:$day:${e.id}") { JournalMemories(state, ph) } }
                        }
                        item(key = "s:${e.id}") {
                            Glass(padding = 10.dp, onClick = { state.push(Screen.Game(e.appid)) }) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Cover(e.appid, e.name, Modifier.width(72.dp).height(34.dp), wide = true, radius = 6.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(e.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        // A session that's still open isn't "unfinished": it's running now, or simply wasn't checked in.
                                        Text(Instant.ofEpochSecond(e.at).atZone(zone).format(timeFmt) + (e.minutes?.let { " · ${Logic.fmtHours(it)}" }
                                            ?: if (e.id == liveId) " · playing now" else " · no check-in"),
                                            color = Muted, style = MaterialTheme.typography.labelSmall)
                                    }
                                    val faces = listOfNotNull(e.before, e.after).map { Logic.MOOD_FACES.getOrElse(it - 1) { "" } }
                                    // Said in words for TalkBack: "Felt low before, good after".
                                    val said = listOfNotNull(e.before?.let { "${MOOD_WORDS.getOrElse(it - 1) { "" }} before" }, e.after?.let { "${MOOD_WORDS.getOrElse(it - 1) { "" }} after" })
                                    if (faces.isNotEmpty()) Text(faces.joinToString(" → "), fontSize = 18.sp, color = Muted,
                                        modifier = Modifier.semantics { contentDescription = "Felt " + said.joinToString(", ") })
                                }
                                e.note?.takeIf { it.isNotBlank() }?.let { Text("📌 $it", color = Muted, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                }
            }
        }
    }
}
