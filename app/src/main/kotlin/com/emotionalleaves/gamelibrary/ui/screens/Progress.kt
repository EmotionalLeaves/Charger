package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.emotionalleaves.gamelibrary.ui.recordInto
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Avatar
import com.emotionalleaves.gamelibrary.ui.FitText
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LevelRing
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Medal
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.XpBar
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.holoFoil
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private data class ProgressData(
    val level: Gamify.Level, val totalXp: Int, val earned: Map<String, Long>, val totals: Gamify.Totals,
    val days: List<Pair<LocalDate, Int>>, val moods: List<Int>, val recent: List<Pair<String, Int>>, val sessions: Int,
    val cards: Int, val statusCounts: Map<String, Int>, val insight: String?,
)

@Composable
fun ProgressScreen(state: AppState) {
    val repo = state.repo
    val games by repo.games.collectAsState()
    val version by repo.version.collectAsState()
    val d by rememberIO(version, null as ProgressData?) {
        val gm = repo.gameMap()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val start = Logic.dayStart(today.minusDays(13), zone)
        val perDay = HashMap<LocalDate, Int>()
        repo.db.query("SELECT at, amount FROM xp_events WHERE at>=?", start) { it.getLong(0) to it.getInt(1) }.forEach { (at, amt) ->
            val day = Instant.ofEpochSecond(at).atZone(zone).toLocalDate(); perDay[day] = (perDay[day] ?: 0) + amt
        }
        ProgressData(
            repo.progress.level(), repo.progress.totalXp(), repo.progress.earnedBadges(), repo.progress.totals(gm),
            (13 downTo 0).map { today.minusDays(it.toLong()).let { dd -> dd to (perDay[dd] ?: 0) } },
            repo.db.query("SELECT COALESCE(mood_after, mood_before) FROM sessions WHERE COALESCE(mood_after, mood_before) IS NOT NULL ORDER BY started_at DESC LIMIT 20") { it.getInt(0) }.reversed(),
            repo.progress.recentXp(5), repo.db.long("SELECT COUNT(*) FROM sessions").toInt(), repo.db.long("SELECT COUNT(*) FROM cards").toInt(),
            games.groupingBy { it.status ?: "Backlog" }.eachCount(),
            Logic.moodInsight(repo.db.query("SELECT mood_before, mood_after FROM sessions WHERE mood_before IS NOT NULL AND mood_after IS NOT NULL ORDER BY started_at DESC LIMIT 60") { it.getInt(0) to it.getInt(1) }),
        )
    }
    var badge by remember { mutableStateOf<Gamify.Badge?>(null) }
    val data = d ?: return
    val p = LocalPalette.current
    LazyVerticalGrid(GridCells.Adaptive(76.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        fun full(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }
        full { Text("Progress", style = MaterialTheme.typography.headlineLarge, color = TextMain) }
        full { ProfileCard(state, data) }
        full {
            // The title opens the Trophy room, where all of these are on display.
            Row(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).pressable { state.push(Screen.TrophyRoom) }, verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Trophies", Modifier.weight(1f))
                Text("${data.earned.size}/${Gamify.BADGES.size}  🏛️ ›", color = Gold, style = MaterialTheme.typography.titleMedium)
            }
        }
        val sorted = Gamify.BADGES.sortedWith(compareBy({ it.id !in data.earned }, { -(data.earned[it.id] ?: 0) }))
        items(sorted, key = { it.id }) { b ->
            Column(Modifier.pressable { badge = b }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {   // fixed size, so names line up with or without a ring
                    Medal(b, b.id in data.earned, 58, shine = false)   // the grid stays still; the detail view shines
                    // Unearned trophies show how close you are with a thin ring.
                    if (b.id !in data.earned) {
                        val (have, goal) = Gamify.badgeProgress(b, data.totals)
                        val frac = have.toFloat() / goal.coerceAtLeast(1)
                        if (frac > 0f) Canvas(Modifier.size(64.dp)) {
                            drawArc(Color(b.color), -90f, 360f * frac, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                        }
                    }
                }
                Text(b.name, color = if (b.id in data.earned) TextMain else Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2,
                    textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
            }
        }
        full { Explored(state, games) }
        full { DaysChart(data.days) }
        full { PlayCalendar(state) }
        full { GenreDiscovery(games) }
        if (data.moods.size >= 2) full {
            Glass {
                SectionTitle("Mood check-ins")
                MoodLine(data.moods)
                Text(data.insight ?: "Just a picture of how sessions felt. No right or wrong.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        full {
            Glass {
                SectionTitle("Your shelves")
                Logic.STATUSES.forEach { s ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).pressable { state.push(Screen.Group(null, null)) }.padding(vertical = 4.dp)) {
                        Text(s, color = TextMain, modifier = Modifier.weight(1f)); Text("${data.statusCounts[s] ?: 0}", color = Muted)
                    }
                }
            }
        }
        if (data.recent.isNotEmpty()) full {
            Glass {
                SectionTitle("Recent rewards")
                data.recent.forEach { (label, xp) -> Row { Text(label, color = TextMain, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis); Text("+$xp", color = Gold) } }
            }
        }
    }
    badge?.let { b -> BadgeDialog(b, data.earned[b.id], data.totals) { badge = null } }
}

/** Shares a picture of [layer] (the profile card) through Android's share sheet. Nothing is uploaded by the app. */
internal fun shareCard(state: AppState, layer: androidx.compose.ui.graphics.layer.GraphicsLayer) {
    state.scope.launch {
        val bmp = runCatching { layer.toImageBitmap().asAndroidBitmap() }.getOrNull() ?: return@launch
        val uri = withContext(Dispatchers.IO) {
            val dir = java.io.File(state.context.cacheDir, "share").apply { mkdirs() }
            val f = java.io.File(dir, "game-library-card.png")
            f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            androidx.core.content.FileProvider.getUriForFile(state.context, state.context.packageName + ".files", f)
        }
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/png").putExtra(android.content.Intent.EXTRA_STREAM, uri)
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        state.context.startActivity(android.content.Intent.createChooser(send, "Share your Game Library card").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
private fun ProfileCard(state: AppState, d: ProgressData) {
    val p = LocalPalette.current
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(Modifier.fillMaxWidth().recordInto(layer)
        .clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(p.accentDeep, p.card, p.accent2.copy(alpha = 0.5f)))).holoFoil(d.level.level >= 10).padding(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LevelRing(d.level.into.toFloat() / d.level.needed.coerceAtLeast(1), 84.dp) {
                    if (state.repo.avatar.isNotEmpty()) Avatar(state.repo.avatar, 70.dp) else Text("🎮", fontSize = 34.sp)
                }
                Column(Modifier.weight(1f)) {
                    Text(state.repo.persona.ifEmpty { "Player" }, style = MaterialTheme.typography.headlineSmall, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    FitText("Level\u00A0${d.level.level} · ${d.level.title}", color = Gold, style = MaterialTheme.typography.titleSmall, maxLines = 2)   // two lines at most, never a word split
                    Text("${d.level.into} / ${d.level.needed} XP to next level", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
            XpBar(d.level.into.toFloat() / d.level.needed.coerceAtLeast(1))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Big("${d.totalXp}", "XP total"); Big("${d.sessions}", if (d.sessions == 1) "session" else "sessions"); Big("${d.cards}", "cards"); Big("${d.earned.size}", if (d.earned.size == 1) "trophy" else "trophies")
            }
            Text("XP only ever goes up. Nothing resets.", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
    // Everything else about your progress, as a tidy grid of tiles (no squashed labels).
    val tiles = buildList<Triple<String, String, () -> Unit>> {
        add(Triple("🧭", "Explore all") { state.push(Screen.Explore) })
        add(Triple("🧬", "Your DNA") { state.push(Screen.Dna) })
        add(Triple("🎁", "Wrapped") { state.push(Screen.Wrapped) })
        add(Triple("✨", "Your sky") { state.push(Screen.Sky) })
        add(Triple("📅", "Your week") { state.push(Screen.Week) })
        add(Triple(com.emotionalleaves.gamelibrary.domain.Journey.season(LocalDate.now()).emoji, "Journey") { state.push(Screen.Journey) })
        add(Triple("🗓️", "Play plan") { state.push(Screen.Plan) })
        add(Triple("🏅", "Achievements") { state.push(Screen.EasyWins) })
        add(Triple("🏛️", "Trophy room") { state.push(Screen.TrophyRoom) })
        add(Triple("📔", "Journal") { state.push(Screen.Journal) })
        if (state.repo.db.bool("show_friends", true)) add(Triple("👥", "Friends") { state.push(Screen.Friends) })
        add(Triple("📤", "Share card") { shareCard(state, layer) })
    }
    tiles.chunked(3).forEach { row ->
        // Tiles in a row share one height, so a label that wraps (large text) doesn't make a ragged grid.
        Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { (e, label, go) -> ActionTile(e, label, Modifier.weight(1f).fillMaxHeight(), go) }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Big(v: String, k: String) = Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(v, style = MaterialTheme.typography.titleLarge, color = TextMain); Text(k, color = Muted, style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun Explored(state: AppState, games: List<com.emotionalleaves.gamelibrary.domain.GameView>) {
    val (tried, total) = ProgressStore.libraryExplored(games)
    val p = LocalPalette.current
    Glass(onClick = { state.push(Screen.World) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val frac = if (total == 0) 0f else tried.toFloat() / total
            Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = 10.dp.toPx()
                    drawArc(Color.White.copy(alpha = 0.1f), 0f, 360f, false, style = Stroke(sw), topLeft = Offset(sw / 2, sw / 2), size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw))
                    drawArc(Brush.sweepGradient(listOf(p.accent2, p.accent, p.accent2)), -90f, 360f * frac, false, style = Stroke(sw, cap = StrokeCap.Round),
                        topLeft = Offset(sw / 2, sw / 2), size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw))
                }
                Text("${(frac * 100).toInt()}%", color = TextMain, style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f)) {
                SectionTitle("Library explored")
                Text("$tried of $total games played at least once. ${total - tried} still to discover.", color = Muted, style = MaterialTheme.typography.bodySmall)
                Text("Open the world map ›", color = p.accent2, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** 16 weeks of play as a heatmap, like a contributions graph, but nothing to keep up: gaps are fine. */
@Composable
private fun PlayCalendar(state: AppState) {
    val version by state.repo.version.collectAsState()
    val cal by rememberIO(version, null as Map<LocalDate, Int>?) { state.repo.playCalendar() }
    val p = LocalPalette.current
    val today = LocalDate.now()
    val weeks = 16
    // Columns are weeks (Monday first), the last column is this week.
    val firstMonday = today.minusDays((today.dayOfWeek.value - 1).toLong()).minusWeeks((weeks - 1).toLong())
    val m = cal?.filterKeys { !it.isBefore(firstMonday) } ?: return   // totals cover exactly the days drawn
    val total = m.values.sum()
    val best = m.maxByOrNull { it.value }
    val activeDays = m.count { it.value > 0 }
    fun level(min: Int) = when { min <= 0 -> 0; min < 30 -> 1; min < 60 -> 2; min < 120 -> 3; else -> 4 }
    val shades = listOf(Color(0x14FFFFFF), p.accent.copy(alpha = 0.35f), p.accent.copy(alpha = 0.6f), p.accent2.copy(alpha = 0.8f), Gold)
    Glass {
        SectionTitle("Play calendar") { Text(Logic.fmtHours(total), color = Gold, style = MaterialTheme.typography.labelLarge) }
        if (total == 0) { Text("Fills in from Steam as you play (in or out of the app).", color = Muted); return@Glass }
        // One tap handler for the whole grid (instead of 112 separate ones): the cell is worked out from where you tapped.
        Row(Modifier.fillMaxWidth().pointerInput(m) {
            detectTapGestures { pos ->
                val w = (pos.x / size.width * weeks).toInt().coerceIn(0, weeks - 1)
                val d = (pos.y / size.height * 7).toInt().coerceIn(0, 6)
                val day = firstMonday.plusWeeks(w.toLong()).plusDays(d.toLong())
                if (!day.isAfter(today)) state.toast("${day.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM"))}: " +
                    ((m[day] ?: 0).let { if (it > 0) Logic.fmtHours(it) else "no play, and that's fine" }))
            }
        }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (w in 0 until weeks) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (d in 0 until 7) {
                        val day = firstMonday.plusWeeks(w.toLong()).plusDays(d.toLong())
                        val min = m[day] ?: 0
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(3.dp))
                            .background(if (day.isAfter(today)) Color.Transparent else shades[level(min)])
                            .then(if (day == today) Modifier.border(1.dp, TextMain, RoundedCornerShape(3.dp)) else Modifier))
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("$activeDays days with play" + (best?.let { " · best: ${it.key.format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))}, ${Logic.fmtHours(it.value)}" } ?: ""),
                color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            shades.forEach { Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(it)) }
        }
    }
}

@Composable
private fun DaysChart(days: List<Pair<LocalDate, Int>>) {
    val p = LocalPalette.current
    val max = days.maxOf { it.second }.coerceAtLeast(1)
    Glass {
        SectionTitle("Last two weeks") { Text("${days.sumOf { it.second }} XP", color = Gold, style = MaterialTheme.typography.labelLarge) }
        if (days.all { it.second == 0 }) Text("This fills in by itself as you play. Nothing to do here.", color = Muted)
        else Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
            days.forEach { (day, xp) ->
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height((80f * xp / max).coerceAtLeast(3f).dp).clip(RoundedCornerShape(6.dp))
                        .background(if (xp > 0) Brush.verticalGradient(listOf(p.accent2, p.accent)) else Brush.verticalGradient(listOf(p.line, p.line))))
                    Spacer(Modifier.height(4.dp))
                    Text(day.dayOfWeek.name.take(1), color = if (day == LocalDate.now()) TextMain else Muted, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun GenreDiscovery(games: List<com.emotionalleaves.gamelibrary.domain.GameView>) {
    val rows = ProgressStore.genreDiscovery(games).take(10)
    if (rows.isEmpty()) return
    Glass {
        SectionTitle("Genres discovered") { Text("${rows.count { it.second > 0 }}/${rows.size}", color = Gold, style = MaterialTheme.typography.labelLarge) }
        rows.forEach { (g, tried, total) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row { Text(g, color = TextMain, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$tried/$total", color = Muted, style = MaterialTheme.typography.labelMedium) }
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.08f))) {
                    Box(Modifier.fillMaxWidth(tried.toFloat() / total).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(Color(Genres.color(g))))
                }
            }
        }
    }
}

@Composable
private fun MoodLine(moods: List<Int>) {
    val p = LocalPalette.current
    Canvas(Modifier.fillMaxWidth().height(80.dp)) {
        val stepX = size.width / (moods.size - 1)
        fun y(m: Int) = size.height - (m - 1) / 4f * (size.height - 12f) - 6f
        val path = Path().apply { moods.forEachIndexed { i, m -> if (i == 0) moveTo(0f, y(m)) else lineTo(i * stepX, y(m)) } }
        drawPath(path, Brush.horizontalGradient(listOf(p.accent, p.accent2)), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        moods.forEachIndexed { i, m -> drawCircle(Gold, 3.5.dp.toPx(), Offset(i * stepX, y(m))) }
    }
}

@Composable
private fun BadgeDialog(b: Gamify.Badge, earnedAt: Long?, totals: Gamify.Totals, onClose: () -> Unit) {
    val p = LocalPalette.current
    val (have, goal) = Gamify.badgeProgress(b, totals)
    Dialog(onClose) {
        Column(Modifier.clip(RoundedCornerShape(26.dp)).background(p.surface).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Medal(b, earnedAt != null, 110)
            Text(b.name, style = MaterialTheme.typography.headlineSmall, color = TextMain)
            Text("${b.tier} trophy", color = com.emotionalleaves.gamelibrary.ui.TIER_COLORS.getValue(b.tier), style = MaterialTheme.typography.labelLarge)
            Text(b.desc, color = Muted, textAlign = TextAlign.Center)
            if (earnedAt != null) Text("Earned ${java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy").format(Instant.ofEpochSecond(earnedAt).atZone(ZoneId.systemDefault()))}", color = Gold)
            else { XpBar(have.toFloat() / goal.coerceAtLeast(1), Modifier.width(220.dp)); Text("$have / $goal", color = Muted) }
            if (b.xp > 0) Text("+${b.xp} XP · +1 🃏 pack", color = TextMain, style = MaterialTheme.typography.labelLarge)
            SoftButton("Close", Modifier.fillMaxWidth(), onClick = onClose)
        }
    }
}

@Composable
private fun ActionTile(emoji: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(p.cardHi, p.card)))
        .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(18.dp)).pressable(onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        Text(emoji, fontSize = 26.sp)
        FitText(label, Modifier.padding(horizontal = 4.dp), color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 2, textAlign = TextAlign.Center)
    }
}
