package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.spotlightTarget
import androidx.compose.foundation.layout.imePadding
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.CloudParse
import com.emotionalleaves.gamelibrary.data.Media
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.data.StoreHit
import com.emotionalleaves.gamelibrary.domain.ArtPalette
import com.emotionalleaves.gamelibrary.domain.Cards
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.ArtTheme
import com.emotionalleaves.gamelibrary.ui.Dot
import com.emotionalleaves.gamelibrary.ui.FitText
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.LocalTilt
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Palette
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.coverTarget
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What the hub shows, gathered by [GameScreen] (everything here was loaded off the main thread). */
@Immutable
internal data class GameHubData(
    val g: GameView, val ex: GameExtras?, val ach: Repo.AchState?, val target: Repo.AchTarget?, val length: Int, val reviews: StoreHit?,
    val media: Media?, val inColls: List<String>, val similar: List<GameView>, val autoplay: Boolean, val lowEnergy: Boolean,
    /** Steam couldn't be asked for achievements (offline, busy or a private profile) and none were saved. */
    val achFailed: Boolean = false,
)

/** The page's pop-ups and small counters, kept together so the tabs can open them. */
@Stable
internal class GameHubCtl {
    var picker by mutableStateOf(false)
    var colls by mutableStateOf(false)
    var invite by mutableStateOf(false)
    var artPreview by mutableStateOf(false)
    var priceFor by mutableStateOf<StoreHit?>(null)
    var playTrailer by mutableStateOf(false)
    var collTick by mutableIntStateOf(0)
    var achTick by mutableIntStateOf(0)
    /** Bumped by "Try again" when achievements couldn't be fetched. */
    var achRetry by mutableIntStateOf(0)
}

internal enum class HubTab(val label: String) { Overview("Overview"), Achievements("Achievements"), News("News"), Notes("Goals & notes") }

/**
 * How far the hero has folded away: 0 (open) to -[range] (folded under the top bar). Lists inside report their scrolls
 * here first (folding before they scroll) and last (unfolding once they're back at the top). Read only while placing
 * and drawing, so scrolling never recomposes the page.
 */
@Stable
internal class HubScroll {
    var offset by mutableFloatStateOf(0f)
    /** Set while measuring (not state: the header's height only changes with its content). */
    var range = 0f
    // Reads [offset] every time (even before the first measure), so derived states and layers always follow it.
    val progress: Float get() { val o = offset; return if (range <= 0f) 0f else (-o / range).coerceIn(0f, 1f) }

    fun consume(dy: Float): Float {
        val before = offset
        offset = (before + dy).coerceIn(-range, 0f)
        return offset - before
    }

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (available.y < 0f) Offset(0f, consume(available.y)) else Offset.Zero
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (available.y > 0f) Offset(0f, consume(available.y)) else Offset.Zero
    }
}

private val BAR = 56.dp

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun GameHub(state: AppState, ctl: GameHubCtl, d: GameHubData, notes: String, notesReady: Boolean, notesSaved: Boolean = true, onNotes: (String) -> Unit) {
    val g = d.g
    val p = LocalPalette.current
    val hub = remember(g.appid) { HubScroll() }
    val tabs = HubTab.entries
    val pager = rememberPagerState(initialPage = if (GoalNav.take(g.appid)) HubTab.Notes.ordinal else 0) { tabs.size }
    // Each tab keeps its own place.
    val lists = tabs.map { rememberLazyListState() }
    val scope = rememberCoroutineScope()
    val statusBars = WindowInsets.statusBars
    fun openTab(i: Int) {
        scope.launch {
            if (pager.currentPage == i) {
                // Tapping the tab you're on goes back to its top and unfolds the art.
                lists[i].animateScrollToItem(0)
                Animatable(hub.offset).animateTo(0f, tween(350)) { hub.offset = value }
            } else pager.animateScrollToPage(i)
        }
    }
    // Dragging the art itself folds it too, then carries on into the open tab's list.
    val headerDrag = rememberScrollableState { dy ->
        val used = hub.consume(dy)
        val rest = dy - used
        if (rest == 0f) used else used - lists[pager.currentPage].dispatchRawDelta(-rest)
    }

    Box(Modifier.fillMaxSize().drawWithCache {
        // The page's mood: its own dark backdrop with the game's colours glowing softly at the edges.
        // Anchored low, so the top (where the art melts into the page) is plain background with no seam.
        val glowA = Brush.radialGradient(listOf(p.accent.copy(alpha = 0.2f), Color.Transparent), Offset(0f, size.height), size.maxDimension * 0.6f)
        val glowB = Brush.radialGradient(listOf(p.accent2.copy(alpha = 0.12f), Color.Transparent), Offset(size.width, size.height * 0.85f), size.maxDimension * 0.5f)
        onDrawBehind { drawRect(p.bg); drawRect(glowA); drawRect(glowB) }
    }) {
        Layout(
            contents = listOf(
                { Column(Modifier.scrollable(headerDrag, Orientation.Vertical)) {
                    HubHero(state, ctl, d, hub)
                    HubActions(state, ctl, d) { openTab(HubTab.Notes.ordinal) }
                } },
                { Box(Modifier.spotlightTarget("game_tabs")) { HubTabs(pager, tabs, hub, ::openTab) } },
                {
                    HorizontalPager(pager, Modifier.fillMaxSize(), key = { it }) { page ->
                        when (tabs[page]) {
                            HubTab.Overview -> OverviewTab(state, ctl, d, lists[page], onGoals = { openTab(HubTab.Notes.ordinal) }, onTrailer = {
                                // Asked for from further down: the art unfolds so you can see it play.
                                ctl.playTrailer = true
                                scope.launch { lists[page].animateScrollToItem(0); Animatable(hub.offset).animateTo(0f, tween(350)) { hub.offset = value } }
                            }) { openTab(HubTab.Achievements.ordinal) }
                            HubTab.Achievements -> AchievementsTab(state, ctl, d, lists[page])
                            HubTab.News -> NewsTab(state, g, lists[page])
                            HubTab.Notes -> NotesTab(state, g, lists[page], notes, notesReady, onNotes, notesSaved) {
                                // Typing a note folds the art away, so the field sits above the keyboard.
                                scope.launch { Animatable(hub.offset).animateTo(-hub.range, tween(300)) { hub.offset = value } }
                            }
                        }
                    }
                },
            ),
            modifier = Modifier.fillMaxSize().imePadding().nestedScroll(hub.connection),
        ) { (hm, tm, pm), c ->
            val bar = statusBars.getTop(this) + BAR.roundToPx()
            val loose = c.copy(minHeight = 0, maxHeight = Constraints.Infinity)
            val header = hm.first().measure(loose)
            val tabsP = tm.first().measure(loose)
            val pagerH = (c.maxHeight - bar - tabsP.height).coerceAtLeast(0)
            val pagerP = pm.first().measure(c.copy(minHeight = pagerH, maxHeight = pagerH))
            hub.range = (header.height - bar).coerceAtLeast(0).toFloat()
            layout(c.maxWidth, c.maxHeight) {
                val off = hub.offset.coerceIn(-hub.range, 0f).roundToInt()
                header.placeRelative(0, off)
                tabsP.placeRelative(0, header.height + off)
                pagerP.placeRelative(0, header.height + off + tabsP.height)
            }
        }
        HubTopBar(state, g, hub)
    }
}

/** The full-bleed art: slow Ken Burns drift (still in calm / low-energy), the muted trailer on Wi-Fi, logo and facts. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HubHero(state: AppState, ctl: GameHubCtl, d: GameHubData, hub: HubScroll) {
    val g = d.g
    val p = LocalPalette.current
    val tilt = LocalTilt.current
    val calm = LocalCalm.current
    // The trailer is let go once the art has folded away (no point playing what you can't see).
    val folded by remember(hub) { derivedStateOf { hub.progress >= 0.999f } }
    // The cover you tapped flies into this spot and becomes the art (and flies back when you leave).
    Box(Modifier.fillMaxWidth().aspectRatio(4f / 3.1f).coverTarget(g.appid).clipToBounds()) {
        // The art drifts at half speed as the page folds over it, and against your phone's tilt.
        Box(Modifier.fillMaxSize().graphicsLayer {
            translationY = -hub.offset * 0.5f - tilt.value.y * 14.dp.toPx()
            translationX = -tilt.value.x * 22.dp.toPx()
            scaleX = 1.1f; scaleY = 1.1f
        }) {
            // The art goes over the trailer (which plays underneath the window, see TrailerLayer) and fades away to show it.
            val curtain = remember(g.appid) { TrailerCurtain() }
            KenBurns(Modifier.fillMaxSize().zIndex(1f).graphicsLayer { alpha = curtain.alpha }, still = d.autoplay || d.lowEnergy) { m -> HeroArt(g, m) }
            d.media?.trailers?.firstOrNull()?.let { tr -> if (d.autoplay && !folded) androidx.compose.runtime.key(g.appid) { TrailerLayer(tr.third, Modifier.fillMaxSize(), curtain, requested = ctl.playTrailer) } }
        }
        // Scrims: dark at the top for the status bar and back button, melting into the page at the bottom,
        // with a wash of the game's own colours rising from below.
        Box(Modifier.fillMaxSize().drawWithCache {
            val top = Brush.verticalGradient(0f to Color(0x99000000), 0.28f to Color.Transparent)
            val bottom = Brush.verticalGradient(0.45f to Color.Transparent, 0.8f to p.bg.copy(alpha = 0.72f), 1f to p.bg)
            val wash = Brush.radialGradient(listOf(p.accent.copy(alpha = 0.38f), Color.Transparent), Offset(size.width * 0.15f, size.height * 1.05f), size.width * 0.9f)
            val wash2 = Brush.radialGradient(listOf(p.accent2.copy(alpha = 0.22f), Color.Transparent), Offset(size.width * 0.95f, size.height * 0.95f), size.width * 0.7f)
            // The washes go under the bottom fade, so the art ends in exactly the page's colour.
            onDrawBehind { drawRect(wash); drawRect(wash2); drawRect(bottom); drawRect(top) }
        })
        // Group chip (tap to move it), top right, clear of the back button.
        Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 8.dp, end = 10.dp, start = 72.dp)
            .heightIn(min = 40.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x8C000000))
            .pressable { ctl.picker = true }.clearAndSetSemantics { contentDescription = "Group: ${g.group}. Tap to move it"; role = Role.Button }.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Dot(Color(Genres.color(g.group)), 8.dp)
            Text(g.group, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Text("✎", color = Color.White.copy(alpha = 0.7f))
        }
        // Logo and a few facts, fading and lifting a little as the art folds.
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 4.dp).graphicsLayer {
            val k = hub.progress
            alpha = (1f - k * 1.6f).coerceIn(0f, 1f); translationY = -hub.offset * 0.25f
        }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            com.emotionalleaves.gamelibrary.ui.GameLogo(g.appid, g.name, Modifier.fillMaxWidth(), maxHeight = 92.dp, textStyle = MaterialTheme.typography.headlineLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val r = Cards.rarity(g)
                HeroPill("${"★".repeat(r.stars)} ${r.label}${if (d.ex?.card != null) " · in your binder" else ""}", Color(r.color))
                HeroPill(if (g.playtime > 0) "${Logic.fmtHours(g.playtime)} ${if (g.root == Genres.ROOT_TOOLS) "used" else "played"}"
                    else if (g.root == Genres.ROOT_TOOLS) "Not opened yet" else "Not played yet", Color.White)
                // Demos and tools say what they are, so the page doesn't treat them like any other game.
                if (g.root == Genres.ROOT_DEMOS) HeroPill("🎟️ Demo", Color.White) else if (g.root == Genres.ROOT_TOOLS) HeroPill("🧰 Tool", Color.White)
                d.reviews?.takeIf { it.reviews > 0 }?.let { HeroPill("👍 ${it.reviewPct}%", Color.White) }
                // Not on Wi-Fi, low-energy or calm visuals: the trailer waits for a tap.
                d.media?.trailers?.firstOrNull()?.let { if (trailerWaits(ctl, d, calm)) HeroPill("▶ Trailer", p.accent2) { ctl.playTrailer = true } }
            }
        }
    }
}

/** The trailer isn't playing by itself (no Wi-Fi, low-energy or calm visuals) and hasn't been asked for yet: ▶ Trailer is offered. */
internal fun trailerWaits(ctl: GameHubCtl, d: GameHubData, calm: Boolean) = !ctl.playTrailer && (!d.autoplay || calm)

@Composable
private fun HeroPill(text: String, color: Color, onClick: (() -> Unit)? = null) {
    // The facts sit where the art has melted into the page: smoky glass on a dark page, frosted white on a light one
    // (smoke over a pale page turned grey, with gold and white text on it hard to read).
    val p = LocalPalette.current
    val ink = if (!p.light) color else if (color == Color.White) TextMain else com.emotionalleaves.gamelibrary.ui.readable(color)
    Text(text, color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (p.light) p.card.copy(alpha = 0.88f) else Color(0x73000000))
            .border(1.dp, if (p.light) p.line.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.semantics { role = Role.Button }.pressable(onClick).heightIn(min = 32.dp) else Modifier)
            .padding(horizontal = 9.dp, vertical = 5.dp))
}

/** The one obvious next step, then everything else in a calm sideways row. */
@Composable
private fun HubActions(state: AppState, ctl: GameHubCtl, d: GameHubData, onGoals: () -> Unit) {
    val appid = d.g.appid
    val pinned = appid in state.repo.db.intList("up_next")
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // A tool isn't "played" and a demo is a try: the one big button says what it'll actually be.
        val verb = when (d.g.root) { Genres.ROOT_TOOLS -> "Open"; Genres.ROOT_DEMOS -> "Try"; else -> "Play" }
        PrimaryButton("$verb for ${state.repo.db.int("session_minutes", DURATION_DEFAULT)} minutes", Modifier.fillMaxWidth().padding(horizontal = 16.dp), Icons.Rounded.PlayArrow) {
            state.push(Screen.Play(null, appid))
        }
        NextStepLine(state, appid, Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(top = 0.dp), onGoals)
        Row(Modifier.fillMaxWidth().fadingHScroll().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HubAction("Open in Steam", Icons.Rounded.SportsEsports) { state.launchGame(appid) }
            if (appid in state.gfn) HubAction("GeForce NOW", emoji = "☁️") { state.openUrl(CloudParse.gfnPlayUrl(state.gfn[appid] ?: 0)) }
            if (appid in state.boost) HubAction("Boosteroid", emoji = "☁️") { state.openUrl(CloudParse.BOOSTEROID_URL) }
            HubAction(if (pinned) "Pinned" else "Up next", if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin, on = pinned,
                state = if (pinned) "Pinned to Up next" else "Not pinned") {
                // Pinning is a small decision made: a firmer tick than an ordinary tap.
                if (!pinned) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                toggleUpNext(state, appid)
            }
            HubAction(if (d.inColls.isEmpty()) "Collection" else "In ${d.inColls.size} collection${if (d.inColls.size > 1) "s" else ""}", emoji = "📁", on = d.inColls.isNotEmpty()) { ctl.colls = true }
            HubAction("Store", Icons.Rounded.Storefront) { state.openUrl(SteamUrls.store(appid)) }
            HubAction("Theme from this game", emoji = "🎨") { ctl.artPreview = true }
            HubAction("Invite someone", emoji = "💌") { ctl.invite = true }
        }
    }
}

@Composable
private fun HubAction(label: String, icon: ImageVector? = null, emoji: String? = null, on: Boolean = false, state: String? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(16.dp)
    // 48dp tall like every other touch target here; the emoji is decoration, so a screen reader hears just the label.
    Row(Modifier.heightIn(min = 48.dp).clip(shape).background(if (on) p.accent.copy(alpha = 0.32f) else p.card.copy(alpha = 0.85f))
        .border(1.dp, if (on) p.accent.copy(alpha = 0.8f) else p.line.copy(alpha = 0.45f), shape)
        .semantics(mergeDescendants = true) { role = Role.Button; if (state != null) stateDescription = state }
        .pressable(onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (icon != null) Icon(icon, null, tint = if (on) TextMain else p.accent2, modifier = Modifier.size(19.dp))
        else if (emoji != null) Text(emoji, fontSize = 16.sp, modifier = Modifier.clearAndSetSemantics {})
        Text(label, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/**
 * Sticky tabs: a pill slides under the current one as you swipe (its position is read only while drawing).
 * Each tab is as wide as its label needs; on a narrow phone or with large text all four labels shrink together
 * (never one tiny "Achievements" next to a big "News").
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HubTabs(pager: PagerState, tabs: List<HubTab>, hub: HubScroll, onTab: (Int) -> Unit) {
    val p = LocalPalette.current
    val xs = remember { FloatArray(tabs.size) }
    val ws = remember { FloatArray(tabs.size) }
    val style = MaterialTheme.typography.labelLarge
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val natural = remember(style, measurer) { tabs.map { measurer.measure(it.label, style, maxLines = 1).size.width.toFloat() } }
    // Sits on the page while the art is open; gains a backing once it's stuck under the top bar.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().drawBehind { drawRect(p.bg.copy(alpha = 0.94f * hub.progress)) }
        .padding(horizontal = 12.dp, vertical = 6.dp)) {
        val pad = with(androidx.compose.ui.platform.LocalDensity.current) { 20.dp.toPx() }
        val room = constraints.maxWidth - with(androidx.compose.ui.platform.LocalDensity.current) { 4.dp.toPx() }
        val scale = (room / (natural.sum() + pad * tabs.size)).coerceIn(0.66f, 1f)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.card.copy(alpha = 0.85f))
            .border(1.dp, p.line.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            .drawWithCache {
                val brush = Brush.horizontalGradient(listOf(p.accent, p.accentDeep))
                val inset = 4.dp.toPx()
                onDrawBehind {
                    val pos = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, tabs.lastIndex.toFloat())
                    val i = pos.toInt().coerceAtMost(tabs.lastIndex); val j = (i + 1).coerceAtMost(tabs.lastIndex); val f = pos - i
                    val x = xs[i] + (xs[j] - xs[i]) * f; val w = ws[i] + (ws[j] - ws[i]) * f
                    if (w > 0f) drawRoundRect(brush, Offset(x + inset, inset), Size(w - inset * 2, size.height - inset * 2), CornerRadius(size.height / 2))
                }
            }.padding(2.dp)) {
            tabs.forEachIndexed { i, t ->
                val on = pager.currentPage == i
                Box(Modifier.weight(natural[i] + pad).heightIn(min = 44.dp).onPlaced { c -> xs[i] = c.positionInParent().x; ws[i] = c.size.width.toFloat() }
                    .clip(RoundedCornerShape(20.dp)).semantics { role = Role.Tab; selected = on }.pressable { onTab(i) },
                    contentAlignment = Alignment.Center) {
                    Text(t.label, color = if (on) Color.White else Muted, style = style, fontSize = style.fontSize * scale, maxLines = 1, softWrap = false,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Back is always there; the game's name, a strip of its art and a small Play appear once the hero has folded away. */
@Composable
private fun HubTopBar(state: AppState, g: GameView, hub: HubScroll) {
    val p = LocalPalette.current
    val showArt by remember(hub) { derivedStateOf { hub.progress > 0.02f } }
    val showPlay by remember(hub) { derivedStateOf { hub.progress > 0.7f } }
    Box(Modifier.fillMaxWidth()) {
        // Solid well before the buttons slide under it (half-folded, "Play for 15 minutes" showed through the bar's name).
        if (showArt) Box(Modifier.matchParentSize().graphicsLayer { alpha = (hub.progress * 1.6f).coerceAtMost(1f) }.clipToBounds()) {
            HeroArt(g, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.3f; scaleY = 1.3f })
            Box(Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.verticalGradient(listOf(p.bg.copy(alpha = 0.55f), p.bg.copy(alpha = 0.9f))))
                drawRect(Brush.horizontalGradient(listOf(p.accent.copy(alpha = 0.25f), Color.Transparent)))
                drawRect(p.line.copy(alpha = 0.5f), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
            })
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(BAR).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // Over the art: a smoky disc with a white arrow. In the light look, once the bar has folded light, the disc melts
            // away and the arrow turns ink (a dark blob on a pale bar looked heavy). Faded while drawing only.
            val light = p.light
            Box(Modifier.size(48.dp).clip(CircleShape).drawBehind {
                val k = if (light) (hub.progress * 1.6f).coerceAtMost(1f) else 0f
                drawRect(Color.Black.copy(alpha = 0.5f * (1f - k)))
            }.semantics { role = Role.Button }.pressable { state.pop() }, contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White,
                    modifier = if (light) Modifier.graphicsLayer { alpha = 1f - (hub.progress * 1.6f).coerceAtMost(1f) } else Modifier)
                if (light) Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = TextMain,
                    modifier = Modifier.graphicsLayer { alpha = (hub.progress * 1.6f).coerceAtMost(1f) })
            }
            Spacer(Modifier.width(10.dp))
            FitText(g.name, Modifier.weight(1f).graphicsLayer { alpha = ((hub.progress - 0.45f) * 2.2f).coerceIn(0f, 1f) },
                style = MaterialTheme.typography.titleLarge, color = TextMain, minScale = 0.8f)
            if (showPlay) Row(Modifier.padding(start = 8.dp).heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp))
                .background(Brush.horizontalGradient(listOf(p.accent, p.accentDeep))).semantics { role = Role.Button; contentDescription = "Play ${g.name}" }
                .pressable { state.push(Screen.Play(null, g.appid)) }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text("Play", color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * The page takes on the colours of the game's art: at once from its genre (or straight from the art if it's been read
 * before), then easing into the art's own palette once that's been read. Accents follow the art fully; backgrounds lean
 * part of the way, so the page still feels like your app. Dialogs opened here share the mood.
 */
@Composable
internal fun GameMood(state: AppState, g: GameView, content: @Composable () -> Unit) {
    val base = LocalPalette.current
    val calm = LocalCalm.current
    val start = remember(g.appid) { ArtTheme.cached(g.appid) ?: ArtTheme.fallback(g) }
    var from by remember(g.appid) { mutableStateOf(start) }
    var to by remember(g.appid) { mutableStateOf(start) }
    val k = remember(g.appid) { Animatable(1f) }
    LaunchedEffect(g.appid) {
        if (ArtTheme.cached(g.appid) != null) return@LaunchedEffect
        val art = ArtTheme.extract(state.context, g.appid) ?: return@LaunchedEffect
        // One quiet switch once the page has landed (blending recomposed the whole page every frame, right over the cover's flight).
        if (!calm) kotlinx.coroutines.delay(450)
        from = to; to = art; k.snapTo(1f)
    }
    val kv = k.value
    val mood = remember(base, from, to, kv) { moodPalette(base, from, to, kv) }
    val scheme = MaterialTheme.colorScheme.copy(primary = mood.accent, secondary = mood.accent2, background = mood.bg, surface = mood.surface,
        surfaceVariant = mood.card, outline = mood.line, surfaceContainer = mood.surface, surfaceContainerHigh = mood.card, surfaceContainerHighest = mood.cardHi)
    CompositionLocalProvider(LocalPalette provides mood) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, content = content)
    }
}

internal fun moodPalette(base: Palette, from: ArtPalette.Colors, to: ArtPalette.Colors, k: Float): Palette {
    fun c(a: Int, b: Int) = lerp(Color(a), Color(b), k)
    // The art's colours are made for the dark look: turned into the current mode (light, black) the same way as any theme.
    val art = com.emotionalleaves.gamelibrary.ui.Shades.of(Palette(base.name, base.level,
        c(from.accent, to.accent), c(from.accentDeep, to.accentDeep), c(from.accent2, to.accent2), c(from.bg, to.bg),
        c(from.surface, to.surface), c(from.card, to.card), c(from.cardHi, to.cardHi), c(from.line, to.line)), base.mode)
    val bgLean = 0.6f
    return art.copy(
        month = base.month,
        bg = lerp(base.bg, art.bg, bgLean), surface = lerp(base.surface, art.surface, bgLean),
        card = lerp(base.card, art.card, bgLean), cardHi = lerp(base.cardHi, art.cardHi, bgLean),
        line = lerp(base.line, art.line, bgLean),
    )
}
