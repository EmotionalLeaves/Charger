package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import android.os.Build
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.emotionalleaves.gamelibrary.data.Achievement
import com.emotionalleaves.gamelibrary.data.TARGET_XP
import com.emotionalleaves.gamelibrary.domain.Cards
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.EmptyNote
import com.emotionalleaves.gamelibrary.ui.FitText
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Placeholder
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.XpBar
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Each tab is its own list, with room at the bottom for the navigation bar. */
@Composable
private fun TabList(list: LazyListState, top: androidx.compose.ui.unit.Dp = 14.dp, gap: androidx.compose.ui.unit.Dp = 18.dp, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = top, bottom = 40.dp + nav),
        verticalArrangement = Arrangement.spacedBy(gap), content = content)
}

private val H = Modifier.padding(horizontal = 16.dp)

// ------------------------------------------------------------------ Overview

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OverviewTab(state: AppState, ctl: GameHubCtl, d: GameHubData, list: LazyListState, onGoals: () -> Unit = {}, onTrailer: () -> Unit = {},
                         onAchievements: () -> Unit) {
    val g = d.g
    val ex = d.ex
    val p = LocalPalette.current
    // Keyed sections: one that appears late (screenshots, DLC) never shifts the ones below onto another's state.
    TabList(list, top = 0.dp) {
        // Always there (empty until loaded): a card arriving above the first one would otherwise appear scrolled out of view.
        item(key = "lastnote") { ex?.lastNote?.let { n ->
            Glass(H.padding(top = 14.dp).fillMaxWidth(), glow = p.accent, padding = 14.dp, color = p.accent.copy(alpha = 0.14f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("📌", fontSize = 18.sp)
                    Column(Modifier.weight(1f)) {
                        Text("WHERE YOU LEFT OFF", color = p.accent2, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.2.sp)
                        Text(n, color = TextMain, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } }
        // With no "where you left off" card above, its empty slot already brings the list's gap: no extra padding on top of it.
        item(key = "goals") { GoalsPeek(state, g.appid, H, onGoals) }
        item(key = "stats") {
            Column(H, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("⏳", "Played", if (g.playtime > 0) Logic.fmtHours(g.playtime) else "Not yet", Modifier.weight(1f))
                    StatTile("📅", "Last played", if (g.lastPlayed > 0) lastPlayedText(g.lastPlayed) else "—", Modifier.weight(1f))
                    val a = d.ach
                    if (a != null && a.total > 0) AchRingStat(a.achieved, a.total, Modifier.weight(1f), onAchievements)
                    else if (g.recent > 0) StatTile("🔥", "2 weeks", Logic.fmtHours(g.recent), Modifier.weight(1f))
                    else StatTile("🎮", "Sessions", (ex?.sessions ?: 0).let { if (it == 0) "None yet" else "$it" }, Modifier.weight(1f))
                }
                if (d.length > 0) LengthBar(g, d.length)
                Logic.feelHints[g.appid]?.takeIf { it >= 0.5f }?.let { Text("🙂 You usually feel better after playing this", color = Muted, style = MaterialTheme.typography.bodySmall) }
            }
        }
        item(key = "status") { StatusSection(state, g, ex) }
        item(key = "story") { StorySoFar(state, g) }
        item(key = "collections") { CollectionsCard(ctl, d.inColls) }
        d.reviews?.let { h -> item(key = "price") { PriceCard(ctl, h) } }
        item(key = "card") {
            val card = ex?.card
            Glass(H, padding = 12.dp, onClick = { state.go(2) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.alpha(if (card == null) 0.45f else 1f)) { GameCard(g, foil = card?.foil == true, copies = card?.copies ?: 0, width = 96.dp) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (card == null) "Not in your binder yet" else "In your binder", style = MaterialTheme.typography.titleSmall, color = TextMain)
                        Text(when {
                            card == null -> "Finish a session with it to earn its card, or find it in a pack."
                            card.foil -> "✨ Foil · ${card.copies} cop${if (card.copies == 1) "y" else "ies"} · ⚡${Cards.power(g)} power"
                            else -> "${card.copies} of ${Cards.COPIES_FOR_FOIL} copies for foil · ⚡${Cards.power(g)} power"
                        }, color = Muted, style = MaterialTheme.typography.bodySmall)
                        Text("Its rarity grows as you play.", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        item(key = "monthly") { MonthlyPlay(state, g.appid) }
        d.media?.shots?.takeIf { it.isNotEmpty() }?.let { shots -> item(key = "shots") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Screenshots", H) {
                    d.media.trailers.firstOrNull()?.let { if (trailerWaits(ctl, d, LocalCalm.current)) Text("▶ Watch trailer", color = p.accent2, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).semantics { role = Role.Button }.pressable(onTrailer)
                            .heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 8.dp)) }
                }
                ScreenshotStrip(shots, H)
            }
        } }
        ex?.details?.description?.takeIf { it.isNotBlank() }?.let { desc -> item(key = "desc") {
            Column(H, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionTitle("About")
                Text(desc, color = Muted, style = MaterialTheme.typography.bodyMedium)
            }
        } }
        if (d.similar.isNotEmpty()) item(key = "similar") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("More ${g.group} in your library", H)
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(d.similar, key = { it.appid }) { androidx.compose.runtime.CompositionLocalProvider(com.emotionalleaves.gamelibrary.ui.LocalCoverSlot provides "similar") { CoverTile(state, it, 100.dp) } }
                }
            }
        }
        ex?.dlc?.takeIf { it.isNotEmpty() }?.let { dlc -> item(key = "dlc") { DlcSection(state, dlc, H) } }
        item(key = "friends") { FriendsWhoOwn(state, g.appid) }
        item(key = "store") { SimilarOnStore(state, g.appid) }
    }
}

private fun lastPlayedText(at: Long): String {
    val z = Instant.ofEpochSecond(at).atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern(if (z.year == java.time.LocalDate.now().year) "d MMM" else "MMM yyyy").format(z)
}

/** A stat tile with a small emoji badge, in the game's colours. */
@Composable
private fun StatTile(emoji: String, k: String, v: String, modifier: Modifier) {
    val p = LocalPalette.current
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(p.cardHi, p.card)))
        .border(1.dp, p.line.copy(alpha = 0.4f), RoundedCornerShape(18.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(emoji, fontSize = 16.sp)
        FitText(k, color = Muted, style = MaterialTheme.typography.labelSmall)
        FitText(v, color = TextMain, style = MaterialTheme.typography.titleMedium)
    }
}

/** "Most players spend about 28 h": a slim bar of how far you are, said kindly whatever the answer. */
@Composable
private fun LengthBar(g: GameView, length: Int) {
    val frac = if (g.playtime <= 0) 0f else (g.playtime.toFloat() / length).coerceAtMost(1f)
    Glass(Modifier.fillMaxWidth(), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("⏱️", fontSize = 15.sp)
            Text("Most players spend about ${Logic.fmtHours(length)}", color = TextMain, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        }
        XpBar(frac, Modifier.fillMaxWidth(), height = 8.dp)
        Text(when {
            g.playtime <= 0 -> "Whenever you're ready. There's no clock on it."
            g.playtime < length -> "You're ${g.playtime * 100 / length}% of the way there"
            g.playtime < length * 2 -> "You've gone past that"
            else -> "You've played ${"%.0f".format(g.playtime.toFloat() / length)}× that 💜"
        }, color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusSection(state: AppState, g: GameView, ex: GameExtras?) {
    val p = LocalPalette.current
    val status = ex?.ug?.status ?: "Backlog"
    Column(H, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Where is it for you?") { Text("Finished = +100 XP", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Logic.STATUSES.forEach { s -> Chip(s, s == status) { if (s != status) setGameStatus(state, g, s) } }
        }
        SectionTitle("How did it feel?")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Logic.MOOD_FACES.forEachIndexed { i, f ->
                val on = ex?.ug?.feel == i + 1
                Text(f, fontSize = 30.sp, modifier = Modifier.clip(CircleShape).background(if (on) p.accent.copy(alpha = 0.35f) else Color.Transparent)
                    .then(if (on) Modifier.border(1.5.dp, p.accent, CircleShape) else Modifier)
                    .semantics { contentDescription = "Felt ${MOOD_WORDS[i]}"; selected = on }.pressable {
                        state.scope.launch {
                            withContext(Dispatchers.IO) { state.repo.db.updateUserGame(g.appid, feel = if (on) null else i + 1, feelSet = true) }
                            state.record("organize", g.appid, "feel:${g.appid}", label = "Rated how a game felt")
                        }
                    }.padding(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollectionsCard(ctl: GameHubCtl, inColls: List<String>) {
    val p = LocalPalette.current
    Glass(H.fillMaxWidth(), padding = 14.dp, onClick = { ctl.colls = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("📁  Collections", color = TextMain, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(if (inColls.isEmpty()) "Add ›" else "Edit ›", color = p.accent2, style = MaterialTheme.typography.labelLarge)
        }
        if (inColls.isEmpty()) Text("Not in any yet. Lists like \"Couch co-op\" or \"Rainy day\" become shelves in your Library.", color = Muted, style = MaterialTheme.typography.bodySmall)
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            inColls.forEach { n ->
                Text(n, color = TextMain, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(p.accent.copy(alpha = 0.22f)).border(1.dp, p.accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp))
            }
        }
    }
}

/** What Steam says about it today: reviews and price, and its price over time. */
@Composable
private fun PriceCard(ctl: GameHubCtl, h: com.emotionalleaves.gamelibrary.data.StoreHit) {
    val p = LocalPalette.current
    val free = h.priceText.contains("Free", ignoreCase = true)
    Glass(H.fillMaxWidth(), padding = 14.dp, onClick = { ctl.priceFor = h }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("🏷️  On Steam", color = TextMain, style = MaterialTheme.typography.titleSmall)
                if (h.reviews > 0) Text("👍 ${h.reviewPct}% positive across ${"%,d".format(h.reviews)} reviews", color = Muted, style = MaterialTheme.typography.bodySmall)
                else Text("Not enough reviews yet to say", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                // No price from the store (not sold, or not in your region): said in words rather than a lone dash.
                if (h.priceText.isEmpty()) Text("No price", color = Muted, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                else Text(if (free) "Free" else h.priceText, color = if (h.discount > 0 || free) Green else TextMain,
                    style = MaterialTheme.typography.titleMedium, maxLines = 1)
                if (h.discount > 0) Text("-${h.discount}% now", color = Green, style = MaterialTheme.typography.labelSmall)
            }
        }
        // A free game has no price to follow: the card opens its store page instead.
        Text(if (free) "Free to play · more ›" else "Price history ›", color = p.accent2, style = MaterialTheme.typography.labelLarge)
    }
}

// ------------------------------------------------------------------ Achievements

@Immutable
private data class AchLists(val next: List<Achievement>, val got: List<Achievement>, val rarest: Achievement?)

@Composable
internal fun AchievementsTab(state: AppState, ctl: GameHubCtl, d: GameHubData, list: LazyListState) {
    val ach = d.ach
    val appid = d.g.appid
    // Sorted once per list: what most players have first (a good next step), then the ones nobody knows the odds of.
    val lists = remember(ach?.items) {
        val items = ach?.items.orEmpty()
        AchLists(items.filter { !it.achieved }.sortedWith(compareByDescending<Achievement> { it.pct >= 0f }.thenByDescending { it.pct }),
            items.filter { it.achieved }.sortedByDescending { it.at },
            items.filter { it.achieved && it.pct >= 0f }.minByOrNull { it.pct })
    }
    var allNext by rememberSaveable(appid) { mutableStateOf(false) }
    var allGot by rememberSaveable(appid) { mutableStateOf(false) }
    fun isT(a: Achievement) = d.target?.let { it.appid == appid && it.api == a.api } == true
    TabList(list, gap = 10.dp) {
        when {
            ach == null -> item(key = "ach_loading") { Column(H, verticalArrangement = Arrangement.spacedBy(10.dp)) { Placeholder(150.dp); Placeholder(64.dp); Placeholder(64.dp) } }
            ach.total == 0 && d.achFailed -> item(key = "ach_failed") {
                EmptyNote("📡", "Steam didn't send achievements just now. If your Steam profile keeps game details private, they stay hidden here too.",
                    H, "Try again") { ctl.achRetry++ }
            }
            ach.total == 0 -> item(key = "ach_none") { EmptyNote("🎈", "No achievements to show for this one. Just play it your way.", H) }
            else -> {
                item(key = "ach_head") { AchHeader(ach.achieved, ach.total, lists.rarest, d.target?.takeIf { it.appid == appid }) }
                if (lists.next.isNotEmpty()) {
                    item(key = "next_title") {
                        Column(H.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SectionTitle("Easiest next")
                            Text("Most players have the first ones. Tap one to make it your 🎯 target.", color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    val shown = if (allNext) lists.next else lists.next.take(6)
                    // Keyed by Steam's own id (stable when the list grows or reorders); only id-less ones fall back to their place.
                    itemsIndexed(shown, key = { i, a -> if (a.api.isNotEmpty()) "n:${a.api}" else "n:${a.name}:$i" }) { _, a ->
                        AchRow(a, H, state, appid, isT(a)) { ctl.achTick++ }
                    }
                    if (lists.next.size > 6 && !allNext) item(key = "next_more") { MoreLink("Show all ${lists.next.size} still to get ›") { allNext = true } }
                }
                if (lists.got.isNotEmpty()) {
                    item(key = "got_title") { SectionTitle("Unlocked · ${lists.got.size}", H.padding(top = 12.dp)) }
                    val shown = if (allGot) lists.got else lists.got.take(5)
                    itemsIndexed(shown, key = { i, a -> if (a.api.isNotEmpty()) "g:${a.api}" else "g:${a.name}:$i" }) { _, a -> AchRow(a, H) }
                    if (lists.got.size > 5 && !allGot) item(key = "got_more") { MoreLink("Show all ${lists.got.size} unlocked ›") { allGot = true } }
                }
            }
        }
    }
}

@Composable
private fun MoreLink(text: String, onClick: () -> Unit) {
    Text(text, color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge,
        // Its text lines up with the cards' edge above it (the tap area still reaches past the words).
        modifier = H.clip(RoundedCornerShape(12.dp)).semantics { role = Role.Button }.pressable(onClick).heightIn(min = 48.dp).wrapContentHeight())
}

/** The big ring: how much of the game you've collected, your rarest one and your current target. */
@Composable
private fun AchHeader(got: Int, total: Int, rarest: Achievement?, target: com.emotionalleaves.gamelibrary.data.Repo.AchTarget?) {
    val p = LocalPalette.current
    val frac = got.toFloat() / total
    val calm = LocalCalm.current
    val grow = remember { androidx.compose.animation.core.Animatable(if (calm) frac else 0f) }
    LaunchedEffect(frac) { grow.animateTo(frac, androidx.compose.animation.core.tween(1200, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    Glass(H.fillMaxWidth(), glow = if (frac >= 1f) Gold else p.accent, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(104.dp).drawWithCache {
                val sw = 10.dp.toPx()
                val tl = Offset(sw / 2, sw / 2); val sz = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
                val ring = Brush.sweepGradient(listOf(p.accent2, p.accent, p.accent2))
                val track = Stroke(sw); val arc = Stroke(sw, cap = StrokeCap.Round)
                onDrawBehind {
                    drawArc(p.text.copy(alpha = 0.1f), 0f, 360f, false, tl, sz, style = track)
                    drawArc(if (frac >= 1f) Brush.sweepGradient(listOf(GoldFill, Color(0xFFFDE68A), GoldFill)) else ring, -90f, 360f * grow.value, false, tl, sz, style = arc)
                }
            }, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (frac >= 1f) "🏆" else "${(frac * 100).toInt()}%", color = TextMain, style = MaterialTheme.typography.headlineSmall)
                    Text("$got / $total", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(when {
                    frac >= 1f -> "Every single one. Wow."
                    got == 0 -> "Nothing yet, and that's fine."
                    frac >= 0.5f -> "More than halfway there"
                    else -> "$got collected so far"
                }, color = TextMain, style = MaterialTheme.typography.titleSmall)
                rarest?.let { Text("💎 Your rarest: ${it.name} (${if (it.pct < 10f) "%.1f".format(it.pct) else it.pct.toInt()}% of players)", color = Gold,
                    style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                target?.let { Text("🎯 Target: ${it.name} (+$TARGET_XP XP)", color = p.accent2, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/**
 * One achievement. Tap one you haven't got to make it your target (shown on Today, with a bonus when you earn it).
 * Hidden ones (Steam gives no description until you have them) are softly blurred: the first tap peeks.
 */
@Composable
private fun AchRow(a: Achievement, modifier: Modifier, state: AppState? = null, appid: Int = 0, isTarget: Boolean = false, onTarget: () -> Unit = {}) {
    val p = LocalPalette.current
    val hidden = !a.achieved && a.desc.isBlank()
    var peek by remember(a.api, a.name) { mutableStateOf(false) }
    val veiled = hidden && !peek
    val canTarget = state != null && !a.achieved && a.api.isNotEmpty()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(if (isTarget) Gold.copy(alpha = 0.14f) else p.card.copy(alpha = if (a.achieved) 0.85f else 0.55f))
        .border(1.dp, if (isTarget) Gold.copy(alpha = 0.7f) else p.line.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
        .then(if (veiled) Modifier.semantics { contentDescription = "Hidden achievement. Tap to peek"; role = Role.Button }.pressable { peek = true }
        else if (canTarget) Modifier.semantics(mergeDescendants = true) {
            role = Role.Button
            stateDescription = if (isTarget) "Your target. Tap to clear it" else "Tap to make it your target"
        }.pressable {
            state!!.scope.launch {
                val on = withContext(Dispatchers.IO) { state.repo.toggleTarget(appid, a) }; onTarget()
                // A firmer tick when it becomes your target: it's a small promise to yourself.
                if (on) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                state.toast(if (on) "🎯 Target set: ${a.name}. It's on Today, with +$TARGET_XP XP and a pack when you get it." else "Target cleared. No pressure.")
            }
        } else Modifier.semantics(mergeDescendants = true) {}).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val soft = if (veiled) Modifier.blur(8.dp) else Modifier
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(p.cardHi)) {
            if (a.icon.isNotEmpty()) AsyncImage(a.icon, a.name, Modifier.fillMaxSize().then(soft).alpha(if (a.achieved) 1f else 0.55f), contentScale = ContentScale.Crop)
            else Text(if (a.achieved) "🏅" else if (veiled) "❔" else "🔒", fontSize = 20.sp, modifier = Modifier.align(Alignment.Center))
        }
        Column(Modifier.weight(1f)) {
            // Where blur isn't available (older Android), the words are simply kept back until you peek.
            val blurOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            Text(if (veiled && !blurOk) "Hidden achievement" else a.name, color = if (a.achieved) TextMain else TextMain.copy(alpha = 0.85f),
                style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = soft)
            val sub = when {
                veiled -> "Hidden · tap to peek"
                a.desc.isNotEmpty() -> a.desc
                else -> ""
            }
            if (sub.isNotEmpty()) Text(sub, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (isTarget) Text("🎯", fontSize = 18.sp)
        if (a.pct >= 0f) Column(horizontalAlignment = Alignment.End) {
            Text(if (a.pct < 5f) "💎 ${"%.1f".format(a.pct)}%" else "${a.pct.toInt()}%", color = if (a.pct < 5f) Gold else TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text("of players", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

// ------------------------------------------------------------------ News

@Composable
internal fun NewsTab(state: AppState, g: GameView, list: LazyListState) {
    TabList(list) {
        item(key = "news_title") {
            Column(H, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionTitle("📰 From the developers")
                Text("Updates, events and the odd peek behind the scenes. Tap one to read it.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        item(key = "news") {
            GameNews(state, g.appid, H, expanded = true) {
                EmptyNote("🌙", "Nothing posted for ${g.name} lately. It'll show here when there is.", H)
            }
        }
        item(key = "news_all") { MoreLink("All your games' news ›") { state.push(Screen.News) } }
    }
}

// ------------------------------------------------------------------ Notes

@Immutable
private data class SessionRow(val id: Long, val at: Long, val minutes: Int?, val before: Int?, val after: Int?, val note: String?)

@Composable
internal fun NotesTab(state: AppState, g: GameView, list: LazyListState, notes: String, ready: Boolean, onNotes: (String) -> Unit, saved: Boolean = true,
                      onFocus: () -> Unit = {}) {
    val p = LocalPalette.current
    val version by state.repo.version.collectAsState()
    val sessions by rememberIO(version to g.appid, null as List<SessionRow>?) {
        // ended_at is when you checked in afterwards, which can be much later, so the time shown is capped at the planned length.
        state.repo.db.query("SELECT id, started_at, ended_at, planned_min, mood_before, mood_after, note FROM sessions WHERE appid=? ORDER BY started_at DESC LIMIT 60", g.appid) {
            SessionRow(it.getLong(0), it.getLong(1),
                if (it.isNull(2)) null else ((it.getLong(2) - it.getLong(1)) / 60).toInt().coerceIn(1, it.getInt(3).coerceAtLeast(1)),
                if (it.isNull(4)) null else it.getInt(4), if (it.isNull(5)) null else it.getInt(5), it.getString(6))
        }
    }
    TabList(list, gap = 10.dp) {
        item(key = "goals") { GoalsSection(state, g.appid, H) }
        item(key = "memories") { MemoriesStrip(state, g.appid) }
        // The field is always the same item (and its text lives above the tabs), so nothing arriving later can reset it.
        item(key = "notes") {
            var edited by remember(g.appid) { mutableStateOf(false) }
            Column(H.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Notes for future you")
                if (!ready) Placeholder(110.dp, radius = 16.dp)
                else OutlinedTextField(notes, { edited = true; onNotes(it) }, Modifier.fillMaxWidth().heightIn(min = 110.dp)
                    .onFocusChanged { if (it.isFocused) onFocus() },
                    placeholder = { Text("Where you are, what to try next, a code to remember…", color = Muted) },
                    shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain,
                        focusedContainerColor = p.card, unfocusedContainerColor = p.card, focusedBorderColor = p.accent, unfocusedBorderColor = p.line.copy(alpha = 0.6f),
                        cursorColor = p.accent2))
                // Once you've typed, it says when it's safely kept (a quiet reassurance, no button to remember).
                Text(when { !edited -> "Saved as you type."; !saved -> "Saving…"; else -> "Saved ✓" },
                    color = if (edited && saved) p.accent2 else Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        val s = sessions
        val moods = s.orEmpty().filter { it.after != null }.take(12).reversed()
        if (moods.size >= 2) item(key = "mood") { Box(Modifier.padding(top = 8.dp)) { MoodHistory(moods) } }
        item(key = "journal_title") { SectionTitle("📓 Your sessions", H.padding(top = 12.dp)) }
        when {
            s == null -> item(key = "journal_loading") { Placeholder(72.dp, H) }
            s.isEmpty() -> item(key = "journal_empty") {
                EmptyNote("📓", "Sessions you play through the app land here, with how they felt and where you left off.", H, "Start one now") {
                    state.push(Screen.Play(null, g.appid))
                }
            }
            else -> items(s, key = { "s:${it.id}" }) { e -> SessionCard(e) }
        }
    }
}

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM")

@Composable
private fun SessionCard(e: SessionRow) {
    val p = LocalPalette.current
    // The accent bar is as tall as what's written (a session without a note no longer has a bar poking out below it).
    Row(H.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(16.dp)).background(p.card.copy(alpha = 0.8f)).border(1.dp, p.line.copy(alpha = 0.35f), RoundedCornerShape(16.dp)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Brush.verticalGradient(listOf(p.accent2, p.accent))))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(DAY.format(Instant.ofEpochSecond(e.at).atZone(ZoneId.systemDefault())), color = TextMain, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                e.minutes?.let { Text("$it min", color = Muted, style = MaterialTheme.typography.labelMedium) }
                if (e.before != null || e.after != null) Text("${e.before?.let { Logic.MOOD_FACES[(it - 1).coerceIn(0, 4)] } ?: "·"} → ${e.after?.let { Logic.MOOD_FACES[(it - 1).coerceIn(0, 4)] } ?: "·"}", fontSize = 14.sp)
            }
            e.note?.takeIf { it.isNotBlank() }?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** How sessions felt afterwards (bright line) against before (faint), oldest to newest. Said gently, whatever it shows. */
@Composable
private fun MoodHistory(moods: List<SessionRow>) {
    val p = LocalPalette.current
    val pairs = moods.filter { it.before != null && it.after != null }
    val lift = if (pairs.isEmpty()) null else pairs.map { it.after!! - it.before!! }.average()
    Glass(H.fillMaxWidth(), padding = 14.dp) {
        Text("How it's felt lately", color = TextMain, style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.height(76.dp), verticalArrangement = Arrangement.SpaceBetween) { Text(Logic.MOOD_FACES[4], fontSize = 13.sp); Text(Logic.MOOD_FACES[0], fontSize = 13.sp) }
            Spacer(Modifier.weight(1f).height(76.dp).drawWithCache {
                val n = moods.size
                fun pt(i: Int, v: Int) = Offset(if (n == 1) size.width / 2 else size.width * i / (n - 1), size.height - (v - 1) / 4f * size.height * 0.84f - size.height * 0.08f)
                val after = Path().apply { moods.forEachIndexed { i, m -> val o = pt(i, m.after!!); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                val beforePts = moods.mapIndexedNotNull { i, m -> m.before?.let { pt(i, it) } }
                val line = Brush.horizontalGradient(listOf(p.accent, p.accent2))
                val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                onDrawBehind {
                    for (k in 0..4) { val y = size.height - k / 4f * size.height * 0.84f - size.height * 0.08f; drawLine(p.text.copy(alpha = 0.06f), Offset(0f, y), Offset(size.width, y)) }
                    beforePts.forEach { drawCircle(p.textMuted.copy(alpha = 0.35f), 3.dp.toPx(), it) }
                    drawPath(after, line, style = stroke)
                    moods.forEachIndexed { i, m -> drawCircle(p.accent2, 4.dp.toPx(), pt(i, m.after!!)) }
                }
            })
        }
        Text(when {
            lift == null -> "Each dot is how a session felt afterwards."
            lift >= 0.5 -> "You usually come away feeling a bit better. Nice."
            lift > -0.5 -> "Pretty steady, before and after."
            else -> "Some sessions have felt heavier. Totally okay to pick something lighter."
        }, color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}
