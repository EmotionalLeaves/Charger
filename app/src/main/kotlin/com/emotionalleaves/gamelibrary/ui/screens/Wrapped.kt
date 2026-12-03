package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.recordInto
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.Cards
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable

/** Everything a "Wrapped" story needs, computed once. Pure, so it's unit-tested. */
data class WrappedData(
    val hours: Int, val games: Int, val played: Int, val top: List<GameView>, val topGenre: Pair<String, Int>?,
    val genres: Int, val waiting: Int, val cards: Int, val foils: Int, val level: Int, val trophies: Int, val sessions: Int,
) {
    companion object {
        fun from(games: List<GameView>, cards: Map<Int, Repo.OwnedCard>, level: Int, trophies: Int, sessions: Int): WrappedData {
            val pool = games.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS }
            val byGenre = pool.filter { it.group != Genres.UNSORTED }.groupBy { it.group }.mapValues { (_, v) -> v.sumOf { it.playtime } }
            return WrappedData(
                pool.sumOf { it.playtime } / 60, pool.size, pool.count { it.playtime > 0 }, pool.sortedByDescending { it.playtime }.filter { it.playtime > 0 }.take(5),
                byGenre.maxByOrNull { it.value }?.let { it.key to it.value / 60 }, byGenre.count { it.value > 0 }, pool.count { it.playtime == 0 },
                cards.size, cards.values.count { it.foil }, level, trophies, sessions,
            )
        }

        /** A friendly comparison for a big number of hours. */
        fun hoursLine(h: Int): String = when {
            h >= 24 * 30 -> "That's over ${h / 24 / 30} month${if (h / 24 / 30 == 1) "" else "s"} of play, day and night."
            h >= 48 -> "That's ${h / 24} whole days of adventures."
            h > 0 -> "Every one of them counts."
            else -> "Your adventures start now."
        }
    }
}

private data class YearExtras(val busiest: Pair<java.time.YearMonth, Int>?, val achievements: Int, val rarest: Repo.EasyWin?, val duels: Int, val bingo: Int)

private val SLIDE_COLORS = listOf(
    listOf(Color(0xFF6D28D9), Color(0xFFDB2777)), listOf(Color(0xFF0EA5E9), Color(0xFF6D28D9)), listOf(Color(0xFFF59E0B), Color(0xFFDB2777)),
    listOf(Color(0xFF10B981), Color(0xFF0EA5E9)), listOf(Color(0xFF8B5CF6), Color(0xFF22D3EE)), listOf(Color(0xFFEC4899), Color(0xFFF59E0B)),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WrappedScreen(state: AppState) {
    val repo = state.repo
    val d by rememberIO(Unit, null as WrappedData?) {
        WrappedData.from(repo.games.value, repo.cards(), repo.progress.level().level, repo.progress.earnedBadges().size,
            repo.db.long("SELECT COUNT(*) FROM sessions").toInt())
    }
    // This year in the app: busiest month (from Steam playtime), achievements earned, duels and Bingo.
    val year by rememberIO(Unit, null as YearExtras?) {
        val y = java.time.LocalDate.now().year
        val start = com.emotionalleaves.gamelibrary.domain.Logic.dayStart(java.time.LocalDate.of(y, 1, 1))
        val months = repo.playCalendar(days = java.time.LocalDate.now().dayOfYear).entries.groupBy { java.time.YearMonth.from(it.key) }
            .mapValues { (_, v) -> v.sumOf { it.value } }
        fun count(kind: String) = repo.db.long("SELECT COUNT(*) FROM activity WHERE kind=? AND at>=?", kind, start).toInt()
        val ach = repo.db.query("SELECT meta FROM activity WHERE kind='ach_unlock' AND at>=?", start) {
            Regex("\"n\":(\\d+)").find(it.getString(0) ?: "")?.groupValues?.get(1)?.toIntOrNull() ?: 1
        }.sum()
        YearExtras(months.maxByOrNull { it.value }?.let { it.key to it.value / 60 }, ach, repo.rarestOwned(1).firstOrNull(), count("duel_win"), count("bingo"))
    }
    val data = d ?: return
    if (year == null) return   // wait for both, so slides don't appear mid-swipe
    val slides = buildList<@Composable () -> Unit> {
        add { Slide("Your library", data.hours, "hours played", WrappedData.hoursLine(data.hours)) }
        add { Slide("Across", data.played, "games you've tried", "out of ${data.games} you own.") }
        if (data.top.isNotEmpty()) add { TopGames(data.top) }
        data.topGenre?.let { (g, h) -> add { Slide("Your genre", h, "hours of $g", "You've explored ${data.genres} genres in total.") } }
        add { Slide("Still waiting for you", data.waiting, "games never played", "Every one is a little discovery (+40 XP and a pack).") }
        add { Slide("Your collection", data.cards, "cards collected", "${data.foils} shiny foils · level ${data.level} · ${data.trophies} trophies.") }
        year?.let { y ->
            y.busiest?.takeIf { it.second > 0 }?.let { (m, h) ->
                add { Slide("Your busiest month", h, "hours in ${m.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())}", "That's when you played the most this year.") }
            }
            if (y.achievements > 0) add {
                Slide("Achievements", y.achievements, "earned while using the app", y.rarest?.let { "Your rarest ever: ${it.ach.name} in ${it.game.name}, which only ${"%.1f".format(it.ach.pct)}% of players have." } ?: "Every one counted.")
            }
            if (y.duels + y.bingo > 0) add { Slide("Just for fun", y.duels, "card duels won", "and ${y.bingo} Bingo line${if (y.bingo == 1) "" else "s"} finished.") }
        }
    }
    val pager = rememberPagerState { slides.size }
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize().recordInto(layer)) { i ->
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(SLIDE_COLORS[i % SLIDE_COLORS.size])).statusBarsPadding().navigationBarsPadding().padding(28.dp),
                contentAlignment = Alignment.Center) {
                RisingSparks(Modifier.fillMaxSize())
                if (pager.currentPage == i) com.emotionalleaves.gamelibrary.ui.ScaleDownToFit(Modifier.padding(top = 40.dp, bottom = 36.dp)) { slides[i]() }
            }
        }
        Row(Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(slides.size) { k ->
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = if (k <= pager.currentPage) 0.95f else 0.3f)))
            }
            com.emotionalleaves.gamelibrary.ui.IconTap("Back", onClick = { state.pop() }) { Icon(Icons.Rounded.Close, null, tint = Color.White) }
        }
        if (pager.currentPage < slides.size - 1) Text("Swipe →", color = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp))
        else Text("📤 Share this", color = Color.White, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp).clip(RoundedCornerShape(24.dp))
                .background(Color.Black.copy(alpha = 0.3f)).pressable { shareCard(state, layer) }.padding(horizontal = 22.dp, vertical = 10.dp))
    }
}

@Composable
private fun Slide(kicker: String, number: Int, unit: String, line: String) {
    val count = remember { Animatable(0f) }
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(500)); count.animateTo(number.toFloat(), tween(1400, easing = FastOutSlowInEasing)) }
    Column(Modifier.graphicsLayer { alpha = rise.value; translationY = (1f - rise.value) * 80f }, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(kicker.uppercase(), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
        Text("%,d".format(count.value.toInt()), color = Color.White, fontSize = 86.sp, style = MaterialTheme.typography.displayLarge)
        Text(unit, color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(line, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun TopGames(top: List<GameView>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("YOUR TOP GAMES", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
        top.forEachIndexed { i, g ->
            val a = remember { Animatable(0f) }
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(150L * i); a.animateTo(1f, tween(450)) }
            Row(Modifier.fillMaxWidth().graphicsLayer { alpha = a.value; translationX = (1f - a.value) * 200f }.clip(RoundedCornerShape(16.dp))
                .background(Color.Black.copy(alpha = 0.22f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${i + 1}", color = if (i == 0) Gold else Color.White, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.width(30.dp))
                com.emotionalleaves.gamelibrary.ui.Cover(g.appid, g.name, Modifier.size(80.dp, 37.dp), wide = true, small = true, radius = 6.dp)
                Column(Modifier.weight(1f)) {
                    Text(g.name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${Logic.fmtHours(g.playtime)} · ${Cards.rarity(g).label} card", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Soft sparks drifting upward behind each Wrapped slide. */
@Composable
private fun RisingSparks(modifier: Modifier) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "sparks")
    val k by t.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(9000, easing = androidx.compose.animation.core.LinearEasing)), label = "k")
    androidx.compose.foundation.Canvas(modifier) {
        for (i in 0 until 40) {
            val sx = ((i * 97) % 101) / 101f
            val speed = 0.6f + ((i * 37) % 11) / 11f
            val y = 1f - ((k * speed + i / 40f) % 1f)
            val r = (1.5f + (i % 4)) * density
            drawCircle(Color.White.copy(alpha = 0.12f + 0.25f * kotlin.math.sin(y * 3.14f)), r,
                androidx.compose.ui.geometry.Offset(size.width * sx + kotlin.math.sin(y * 6f + i) * 12f * density, size.height * y))
        }
    }
}
