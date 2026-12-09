package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.spotlightTarget
import com.emotionalleaves.gamelibrary.ui.OnGold
import com.emotionalleaves.gamelibrary.ui.GoldFill
import com.emotionalleaves.gamelibrary.ui.coverSource
import com.emotionalleaves.gamelibrary.ui.openGame
import com.emotionalleaves.gamelibrary.ui.motionItem
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import coil3.request.allowHardware
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import coil3.compose.SubcomposeAsyncImage
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.QuestState
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.Setup
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Dot
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LevelHeader
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.Shimmer
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.Soft
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.XpBar
import com.emotionalleaves.gamelibrary.ui.XpPill
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.holoFoil
import com.emotionalleaves.gamelibrary.update.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import androidx.compose.ui.graphics.drawscope.translate
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.LocalDate
import kotlin.random.Random

/** The data version, but only after it has stopped changing for a moment ([SETTLE_MS]), so bursts reload once. */
@Composable
fun rememberSettledVersion(repo: com.emotionalleaves.gamelibrary.data.Repo): Int {
    val live by repo.version.collectAsState()
    var settled by remember { mutableStateOf(live) }
    LaunchedEffect(live) { kotlinx.coroutines.delay(SETTLE_MS); settled = live }
    return settled
}

/** 300 ms: shorter than you'd notice, longer than the gaps between the bumps of one sync. */
const val SETTLE_MS = 300L

/** Runs [block] off the main thread whenever [key] changes. */
@Composable
fun <T> rememberIO(key: Any?, initial: T, block: () -> T): State<T> = produceState(initial, key) { value = withContext(Dispatchers.IO) { block() } }

@androidx.compose.runtime.Immutable
internal data class TodayData(
    val level: Gamify.Level, val quests: List<QuestState>, val canSwap: Boolean, val next: Triple<Gamify.Badge, Int, Int>?,
    val packs: Int, val running: RunningSession?, val followup: RunningSession?, val insight: String?, val recap: Triple<Int, Int, Int>?,
    val lastNotes: Map<Int, String>, val recentMood: Double?, val nearly: Triple<GameView, Int, Int>? = null,
    val rec: com.emotionalleaves.gamelibrary.data.Rec? = null,
)

/**
 * Everything Today's cards read from the database, loaded off the main thread in one go per settled version
 * (it used to be a dozen separate loads, each reading the same plan and activity again).
 */
@androidx.compose.runtime.Immutable
internal data class TodaySnapshot(
    val data: TodayData,
    val snoozed: Set<Int>,
    val planView: com.emotionalleaves.gamelibrary.data.PlanStore.View,
    val planOpen: List<com.emotionalleaves.gamelibrary.domain.Plan.Item>,
    val treasureWaiting: Boolean,
    val target: com.emotionalleaves.gamelibrary.data.Repo.AchTarget?,
    val adventWaiting: Int,
    val pet: com.emotionalleaves.gamelibrary.data.Repo.PetState?,
    val journey: com.emotionalleaves.gamelibrary.data.JourneyStore.State,
    val bingo: ProgressStore.BingoState?,
    val drawReady: Boolean,
)

data class RunningSession(val id: Long, val appid: Int, val startedAt: Long, val minutes: Int)

fun runningSession(state: AppState): RunningSession? = state.repo.db.one(
    "SELECT id, appid, started_at, planned_min FROM sessions WHERE ended_at IS NULL AND started_at + planned_min*60 > ? ORDER BY started_at DESC LIMIT 1",
    ProgressStore.now(),
) { RunningSession(it.getLong(0), it.getInt(1), it.getLong(2), it.getInt(3)) }

private fun followupSession(state: AppState): RunningSession? = state.repo.db.one(
    "SELECT id, appid, started_at, planned_min FROM sessions WHERE ended_at IS NULL AND started_at > ? AND started_at + planned_min*60 <= ? ORDER BY started_at DESC LIMIT 1",
    ProgressStore.now() - 12 * 3600, ProgressStore.now(),
) { RunningSession(it.getLong(0), it.getInt(1), it.getLong(2), it.getInt(3)) }

/** Reads Today in one pass (off the main thread). Shared reads (the plan, this week's activity, the library map) happen once. */
internal fun loadToday(state: AppState): TodaySnapshot {
    val repo = state.repo
    val gm = repo.gameMap()
    val today = LocalDate.now()
    val week = repo.progress.week(today)
    val planView = repo.plans.view(today = today)
    val planOpen = repo.plans.openToday(planView)
    val level = repo.progress.level()
    // Remembered for the next cold start, so the hero's level chip opens on your level instead of flashing "Level 1".
    if (repo.db.int(HERO_XP, -1) != level.xp) repo.db.set(HERO_XP, level.xp)
    runCatching { repo.refreshFeelHints() }   // a check-in since last time may have found a comfort game
    val data = TodayData(
        level, repo.progress.questStates(gm, today, week), repo.progress.canSwap(), repo.progress.nextBadge(gm),
        repo.progress.packsAvailable(), runningSession(state), followupSession(state),
        Logic.moodInsight(repo.db.query("SELECT mood_before, mood_after FROM sessions WHERE mood_before IS NOT NULL AND mood_after IS NOT NULL ORDER BY started_at DESC LIMIT 60") { it.getInt(0) to it.getInt(1) }),
        if (today.dayOfWeek.value == 1 && repo.db.str("recap_seen") != today.toString()) repo.progress.weekRecap() else null,
        // Each game's latest note (one row per game, not every session ever).
        repo.db.query("SELECT appid, note FROM sessions s WHERE note IS NOT NULL AND started_at = (SELECT MAX(started_at) FROM sessions WHERE appid = s.appid AND note IS NOT NULL)") { it.getInt(0) to it.getString(1) }.toMap(),
        repo.progress.recentMood(),
        repo.nearlyThere(1).firstOrNull(),
        // Something on your wishlist that's on sale beats everything; then a suggestion on sale; then the best suggestion.
        repo.wishlist().filter { it.discount > 0 }.maxByOrNull { it.discount }?.let { com.emotionalleaves.gamelibrary.data.Rec(it, 9.0, listOf("your wishlist")) } ?:
        repo.recs().filter { state.cloudMode.isEmpty() || state.cloudOk(it.hit.appid) }.let { l -> l.filter { it.hit.discount > 0 }.maxByOrNull { it.hit.discount } ?: l.firstOrNull() },
    )
    val advent = if (!com.emotionalleaves.gamelibrary.domain.Advent.season(today)) 0
        else repo.progress.adventOpened(today.year).let { o -> (1..minOf(today.dayOfMonth, com.emotionalleaves.gamelibrary.domain.Advent.DOORS)).count { it !in o } }
    return TodaySnapshot(
        data = data,
        snoozed = repo.snoozed(),
        planView = planView,
        planOpen = planOpen,
        treasureWaiting = gm.isNotEmpty() && !repo.treasureFound() && repo.db.long("SELECT COUNT(*) FROM world") > 0,
        target = repo.target(),
        adventWaiting = advent,
        pet = if (repo.db.bool("pet_hidden")) null else repo.pet(today, planOpen),
        journey = repo.journey.state(today),
        // Waits for the library, so a cold start never builds (and saves) a Bingo card without your genres.
        bingo = if (gm.isEmpty()) null else repo.progress.bingo(gm, today, week),
        drawReady = repo.dailyDrawReady(today),
    )
}

/** Settings key: your XP when Today last loaded (the level chip's first frame). */
private const val HERO_XP = "hero_xp"

/** The same object back while the value is equal, so cards given it can skip (a reload makes equal but new lists). */
@Composable
private fun <T> same(v: T): T = remember(v) { v }

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(state: AppState) {
    val repo = state.repo
    val games by repo.games.collectAsState()
    // "Fully drawn" (the system's launch timing) is when your library, and so the pick, is on screen.
    androidx.activity.compose.ReportDrawnWhen { games.isNotEmpty() }
    // Today's many cards reload from a settled version: a burst of changes (e.g. a sync) reloads them once, not ten times.
    val version = rememberSettledVersion(repo)
    var mood by rememberSaveable { mutableStateOf(repo.db.str("last_mood").ifEmpty { null }) }
    var reroll by remember { mutableStateOf(repo.db.int("reroll", 0)) }
    // ↻ on a home-screen widget moves the same counter (and Today then shows what the widget chose).
    var widgetTurn by remember { mutableStateOf("") }
    LaunchedEffect(version) {
        val (r, w) = withContext(Dispatchers.IO) { repo.db.int("reroll", 0) to repo.db.str(com.emotionalleaves.gamelibrary.widget.WidgetPicks.REROLL) }
        widgetTurn = w
        if (r != reroll) reroll = r
    }
    // Flips at once when tapped; saved off the main thread, and re-read whenever the data changes.
    var simple by remember { mutableStateOf(repo.db.bool("simple_mode")) }
    LaunchedEffect(version) { simple = repo.db.bool("simple_mode") }
    val firstLevel = remember { Gamify.levelFor(repo.db.int(HERO_XP, 0).coerceAtLeast(0)) }
    val snap by rememberIO(version to (state.cloudMode.isEmpty() || state.cloudLoaded), null as TodaySnapshot?) { loadToday(state) }
    val d = snap?.data
    val snoozedNow = same(snap?.snoozed ?: emptySet())
    // Today's Play plan beats the normal pick (settings are cached, so the first frame already knows; what was played is checked off-thread).
    val planCached = remember { repo.plans.openTodayCached() }
    val planOpenAll = snap?.planOpen ?: planCached
    // A snoozed game rests, even if it was planned.
    val planOpen = same(planOpenAll.filter { it.appid !in snoozedNow })
    // "Another" steps past today's plans; where it started is remembered for the day, so coming back doesn't undo it.
    val rerollBase = remember(reroll) {
        val k = "plan_reroll_base:${LocalDate.now()}"
        repo.db.int(k, -1).takeIf { it >= 0 && it <= reroll } ?: reroll.also { b -> state.scope.launch(Dispatchers.IO) { repo.db.set(k, b) } }
    }
    // "How are you playing?" narrows the pick like the cloud filter does (sofa, phone, with someone; the desk is everything).
    val setup = state.playSetup
    val pick = remember(games, mood, reroll, d?.recentMood, state.cloudMode, state.gfn, state.boost, setup, snoozedNow, planOpen, widgetTurn) {
        // Today's plan and Up next pins are your own choices: the setup filter never hides them (only the cloud filter, as before).
        todaysPick(state, Setup.pickPool(state.cloudFilter(games), setup), mood, reroll, d?.recentMood, planOpen.map { it.appid }, reroll - rerollBase,
            chosen = state.cloudFilter(games), widgetTurn = widgetTurn)
    }
    // Nothing suits the setup (but there's something to play without it): a kind line instead of the pick.
    val anyToPlay = remember(games) { games.any(Logic::eligible) }
    val setupEmpty = setup.isNotEmpty() && pick == null && anyToPlay
    var setupOpen by rememberSaveable { mutableStateOf(false) }
    val onSetup = remember(state) { { k: String -> setupOpen = false; state.setSetup(k); if (k == Setup.PHONE) state.toast("📱 " + Setup.mode(k).hint) } }
    val onSetupOpen = remember { { setupOpen = !setupOpen } }
    // The home-screen widget shows the same pick.
    LaunchedEffect(pick?.appid) { pick?.let { withContext(Dispatchers.IO) { repo.db.set("today_pick", "${LocalDate.now()}:${it.appid}"); repo.db.set("pick:${LocalDate.now()}", it.appid)
        // Every game that was the pick today counts, so playing it (and the pick then moving on) never un-does the quest.
        repo.db.setInts("picks:${LocalDate.now()}", (repo.db.intList("picks:${LocalDate.now()}") + it.appid).distinct().takeLast(20)) } } }
    val app = state.context.applicationContext as GameLibraryApp
    // Only "ready" matters here; download progress ticks would otherwise rebuild Today a hundred times.
    val upd by remember(app) { app.updater.state.map { it as? UpdateState.Ready }.distinctUntilChanged() }.collectAsState(null)

    val rediscover = remember(games, setup) { Logic.rediscovery(Setup.filter(games, setup), ProgressStore.now()) }   // not reshuffled on every rebuild
    val friendsPlaying = rememberFriendsPlaying(state)
    val memory by rememberIO(LocalDate.now(), null as Triple<String, GameView, Int>?) { repo.onThisDay() }
    val photo by rememberIO(LocalDate.now() to version, null as com.emotionalleaves.gamelibrary.domain.Memories.Pick?) { repo.memories.onThisDay() }
    // Sale season: a one-line countdown from two weeks before a big Steam sale until it ends (settings reads only).
    val saleCard by rememberIO(version to LocalDate.now(), null as com.emotionalleaves.gamelibrary.data.SaleCard?) { com.emotionalleaves.gamelibrary.data.saleCard(repo) }
    val target = snap?.target
    // No target yet? Offer the easiest achievement you're missing as one.
    // Heavy (reads every game's achievements), so only redone when the library or the target changes, not on every bump.
    val targetIdea by rememberIO(games to (target == null), null as com.emotionalleaves.gamelibrary.data.Repo.EasyWin?) {
        if (repo.target() != null) null else repo.easyWins(minPct = 40f, perGame = 1).firstOrNull { Logic.eligible(it.game) || it.game.status == "Playing" }
    }
    // Game news: a card only for an unseen big update to a game you're playing, or a good time to come back to one.
    val newsPick by rememberIO(version to games, null as com.emotionalleaves.gamelibrary.domain.News.Surfaced?) { repo.news.todayPick(games, repo.plans) }
    var moreOpen by rememberSaveable { mutableStateOf(false) }
    var littleOpen by rememberSaveable { mutableStateOf(false) }
    val keptLittle = remember { HashSet<String>() }
    // Cards you've chosen to hide (Settings → Today's cards, or a long-press on the card) simply don't appear (a cached setting, cheap to read).
    var hiddenCards by remember { mutableStateOf(repo.db.strList("today_hidden").toSet()) }
    LaunchedEffect(version) { hiddenCards = repo.db.strList("today_hidden").toSet() }
    val keyProblem = remember(version) { repo.db.bool("key_problem") }
    val libraryHidden = remember(version) { repo.db.bool("library_hidden") }
    val reason = remember(pick, planOpen, mood, d?.lastNotes) {
        pick?.let { pk -> planOpen.firstOrNull { it.appid == pk.appid }?.let { "📅 Planned for today · " + com.emotionalleaves.gamelibrary.domain.Plan.describe(it) }
            ?: Logic.pickReason(pk, mood, d?.lastNotes?.get(pk.appid)) }
    }
    val sugg = remember(rediscover, pick?.appid) { rediscover.filter { it.second.appid != pick?.appid }.take(2) }
    val quests = same(d?.quests.orEmpty())
    val onSimple = remember(state) {
        { now: Boolean ->
            simple = !now
            state.scope.launch(Dispatchers.IO) { repo.db.set("simple_mode", !now); repo.bump() }
            if (!now) state.toast("🧘 $LOW_ENERGY: just your pick. Tap 🧘 again to see everything.")
        }
    }
    val onAnother = remember(state) { { reroll++; val r = reroll; state.scope.launch(Dispatchers.IO) { repo.db.set("reroll", r) }; Unit } }
    val onMood = remember(state) { { k: String -> mood = if (mood == k) null else k; val m = mood ?: ""; state.scope.launch(Dispatchers.IO) { repo.db.set("last_mood", m) }; Unit } }
    val onLittle = remember { { littleOpen = !littleOpen } }
    // Long-press any optional card → "Hide this card" (the same list as Settings → Choose Today's cards), with an undo.
    val onHide = remember(state) {
        { key: String ->
            val group = todayCardGroup(key)
            hiddenCards = hiddenCards + group
            // Written straight away (a cached setting), so a reload in between can't bring the card back for a moment.
            repo.db.setStrs("today_hidden", (repo.db.strList("today_hidden") + group).distinct()); repo.bump()
            state.toast("Hidden. Bring it back any time in Settings → Choose Today's cards.") {
                hiddenCards = hiddenCards - group.toSet()
                state.scope.launch(Dispatchers.IO) { repo.db.setStrs("today_hidden", repo.db.strList("today_hidden") - group.toSet()); repo.bump() }
            }
        }
    }

    // "Up next": what you've pinned and what you're in the middle of, as a row of posters under the pick (not the pick itself).
    val upNext by rememberIO(Triple(games, version, pick?.appid to state.cloudMode), emptyList<Pair<GameView, String>>()) {
        val pool = state.cloudFilter(games)
        val byId = pool.associateBy { it.appid }
        val sn = repo.snoozed()
        val out = LinkedHashMap<Int, Pair<GameView, String>>()
        repo.db.intList("up_next").forEach { a -> byId[a]?.takeIf { a !in sn }?.let { out.putIfAbsent(a, it to "📌 Pinned") } }
        pool.filter { it.status == "Playing" || (it.recent > 0 && it.status == null) }.sortedByDescending { it.lastPlayed }
            .forEach { out.putIfAbsent(it.appid, it to (if (it.playtime > 0) Logic.fmtHours(it.playtime) + " played" else "Playing")) }
        pick?.appid?.let { out.remove(it) }
        out.values.take(UP_NEXT_ROW)
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val motionOff = com.emotionalleaves.gamelibrary.ui.LocalMotion.current == com.emotionalleaves.gamelibrary.ui.MotionLevel.Off
    // Opening "More for today" at the very bottom of the screen used to add the cards out of sight: the page now eases
    // up just enough for the first of them to show (and stays put if there's already room).
    val uiScope = androidx.compose.runtime.rememberCoroutineScope()   // has the frame clock the scroll animation needs
    val onMore = remember(listState, density, motionOff) {
        {
            moreOpen = !moreOpen
            if (moreOpen) uiScope.launch {
                androidx.compose.runtime.withFrameNanos { }
                val info = listState.layoutInfo
                val row = info.visibleItemsInfo.firstOrNull { it.key == "more" } ?: return@launch
                val room = info.viewportEndOffset - (row.offset + row.size)
                val want = with(density) { 180.dp.toPx() }
                if (room < want) { val by = want - room; if (motionOff) listState.scrollBy(by) else listState.animateScrollBy(by, tween(420, easing = FastOutSlowInEasing)) }
            }
            Unit
        }
    }

    // Stable keys (cards arriving, like a recap or a finished session, mustn't rebuild the hero and its trailer),
    // and each card is its own small composable with plain values, so a reload that changes one card leaves the rest alone.
    var moreCount = 0
    var little = emptyList<String>()
    var nestedLittle = emptySet<String>()
    val keys = buildList {
        fun item(key: String) { if (key !in hiddenCards) add(key) }
        // The pick comes first, edge to edge: your level, search and Low-energy ride along on top of its art.
        item("hero")
        if (upd != null) item("update")
        if (keyProblem) item("key")
        if (libraryHidden) item("hidden")
        if (d?.followup != null) item("followup")
        if (d?.recap != null) item("recap")
        if (!simple) item("greet")
        if (state.cloudMode.isNotEmpty()) item("cloud")
        if (setup.isNotEmpty()) item("setup")
        item("moods")
        // One compact row; once a setup is chosen it folds into the pill above (which opens it again in place). Not in Low-energy mode.
        if (!simple && setup.isEmpty()) item("playhow")
        if (!simple && upNext.isNotEmpty()) item("upnext")
        val s = snap
        if (!simple && s != null && d != null) {
            val today = LocalDate.now()
            // The little things waiting to be collected, folded into one card (a door, a draw, packs, a claim…).
            val questReady = quests.any { it.done && !it.claimed }
            little = buildList {
                // A thing shown during this visit stays put after you collect it (the draw's reveal, a claimed quest).
                fun l(key: String, on: Boolean) { if ((on || key in keptLittle) && key !in hiddenCards) { add(key); keptLittle += key } }
                l("advent", s.adventWaiting > 0); l("draw", s.drawReady); l("packs", d.packs > 0)
                l("quests", questReady); l("journey", s.journey.claimable.isNotEmpty()); l("x:treasure", s.treasureWaiting)
            }
            // Up front: at most three cards, in this order. Everything else waits behind "More for today".
            val front = mutableListOf<String>()
            val extras = mutableListOf<String>()   // named keys: a card coming or going doesn't reshuffle the rest
            fun front(key: String) { if (key in hiddenCards) return; if (front.size < MAX_UP_FRONT) front += key else extras += key }
            fun extra(key: String) { if (key !in hiddenCards) extras += key }
            val plannedToday = s.planView.openToday.isNotEmpty() || s.planView.todayItems.isNotEmpty()
            if (plannedToday) front("plan")
            if (target != null) front("target")
            if (saleCard != null) front("sale")
            else if (com.emotionalleaves.gamelibrary.domain.YearStory.teaserVisible(today)) front("x:wrapped")
            val littleShown = little.isNotEmpty() && "little" !in hiddenCards
            if (littleShown) { front("little"); if (littleOpen) { if ("little" in front) { front.addAll(little); nestedLittle = little.toSet() } else extras.addAll(little) } }
            if (front.isNotEmpty()) { add("h:today"); addAll(front) }
            // The rest, quietly behind "More for today".
            if (!plannedToday) extra("plan")
            if (saleCard != null && com.emotionalleaves.gamelibrary.domain.YearStory.teaserVisible(today)) extra("x:wrapped")
            if (!littleShown) little.forEach { extra(it) }   // the folding card is hidden: its things still live in More
            if ("journey" !in little) extra("journey")
            if (s.pet != null) extra("pet")
            if ("quests" !in little) extra("quests")
            if (s.bingo != null) extra("bingo")
            if (friendsPlaying.isNotEmpty()) extra("friends")
            if (newsPick != null) extra("x:news")
            if (targetIdea != null) extra("x:targetidea")
            if (photo != null) extra("x:photo")
            if (memory != null) extra("x:memory")
            if (games.size >= 4) extra("x:showdown")
            if (d.next != null) extra("x:trophy")
            if (d.rec != null) extra("x:rec")
            if (d.nearly != null) extra("x:nearly")
            if (sugg.isNotEmpty()) { extra("x:sugg_title"); extra("x:sugg") }
            if (d.insight != null) extra("x:insight")
            if (extras.isNotEmpty()) {
                item("more")
                if (moreOpen) addAll(extras)
                moreCount = extras.count { it != "x:sugg_title" && !(littleShown && it in little) }
            }
        }
        if (simple) item("simple")
    }
    var pulled by remember { mutableStateOf(false) }
    // The whole page takes on the colours of the pick's art (like the game's own page), and changes with it.
    TodayMood(state, pick?.takeIf { !setupEmpty }) {
    val page = LocalPalette.current
    // Pull down to sync with Steam right now.
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = pulled, onRefresh = {
        pulled = true
        state.scope.launch {
            // The spinner always lets go (an error mid-sync used to leave it spinning), and a pull that couldn't reach
            // Steam says so kindly instead of silently doing nothing.
            val busy = repo.syncing.value   // a sync already under way: this pull just waits for it, nothing to report
            val before = withContext(Dispatchers.IO) { repo.db.lng("last_sync") }
            try { syncNow(state, force = true) } finally { pulled = false }
            val (after, explained) = withContext(Dispatchers.IO) { repo.db.lng("last_sync") to (repo.db.bool("library_hidden") || repo.db.bool("key_problem")) }
            // A hidden library or a stale key has its own card on Today already.
            if (!busy && !explained && after == before) state.toast(if (repo.hasAccount) "Couldn't reach Steam just now. Everything here is still saved." else "Connect Steam in Settings to sync your library.")
        }
    }, modifier = Modifier.fillMaxSize().moodBackdrop(page)) {
        // Cards glide up one after another when Today first appears (not when scrolled to, or coming back from a game),
        // and slide smoothly into place when one is hidden or arrives.
        val entrance = com.emotionalleaves.gamelibrary.ui.rememberEntrance()
        // Every card on the page in one quiet style (solid, a hairline, no glow shadows).
        androidx.compose.runtime.CompositionLocalProvider(com.emotionalleaves.gamelibrary.ui.LocalQuietCards provides true) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(keys.size, key = { keys[it] }, contentType = { keys[it] }) { i ->
                val key = keys[i]
                // The hero and the poster row run edge to edge; everything else keeps the page's margin.
                val edge = key == "hero" || key == "upnext" || key == "moods" || key == "playhow"
                // What the gift card opens sits a step in under it, so it reads as the card's contents, not more cards.
                val inset = if (key in nestedLittle) Modifier.padding(start = PAGE + 14.dp, end = PAGE) else Modifier.padding(horizontal = PAGE)
                Box(motionItem(entrance, key).then(if (edge) Modifier else inset)) {
                    HideableCard(key, onHide) {
                    when (key) {
                        "hero" -> TodayHero(state, pick, reason, mood, d?.level ?: firstLevel, d?.running, simple, setupEmpty, setup,
                            onSimple, onAnother, onSetup, listState, libraryEmpty = games.isEmpty())
                        "update" -> upd?.let { UpdateBanner(state, app, it) }
                        "key" -> KeyProblemCard(state)
                        "hidden" -> LibraryHiddenCard(state)
                        "followup" -> d?.followup?.let { FollowupCard(state, it) }
                        "recap" -> d?.recap?.let { RecapCard(state, it) }
                        "greet" -> Greeting(repo.persona, LocalDate.now(), java.time.LocalTime.now().hour)
                        "cloud" -> CloudPill(state, state.cloudMode)
                        // Opens in Low-energy mode too: the pill's ▾ promised it, and a tap there used to do nothing.
                        "setup" -> if (setupOpen) SetupChips(setup, onSetup) else SetupPill(setup, onSetupOpen, onSetup)
                        "moods" -> MoodChips(mood, onMood)
                        "playhow" -> SetupChips(setup, onSetup, PAGE)
                        "upnext" -> UpNextRow(state, upNext)
                        "h:today" -> HomeSection("For today")
                        "little" -> LittleThingsCard(littleLabels(little, snap?.adventWaiting ?: 0, d?.packs ?: 0), littleOpen, onLittle)
                        "pet" -> snap?.pet?.let { PetCard(state, it) }
                        "journey" -> snap?.journey?.let { JourneyCard(state, it) }
                        "plan" -> snap?.planView?.let { PlanCard(state, it) }
                        "sale" -> saleCard?.let { SaleTodayCard(state, it) }
                        "friends" -> FriendsNowCard(state, friendsPlaying)
                        "x:news" -> newsPick?.let { NewsTodayCard(state, it) }
                        "target" -> target?.let { TargetCard(state, it) }
                        "advent" -> AdventTeaser(state, snap?.adventWaiting ?: 0)
                        "draw" -> DailyDrawCard(state, snap?.drawReady == true)
                        "packs" -> PackTeaser(state, d?.packs ?: 0)
                        "quests" -> QuestsCard(state, quests, d?.canSwap == true)
                        "bingo" -> snap?.bingo?.let { BingoCard(state, it) }
                        "x:targetidea" -> targetIdea?.let { TargetIdeaCard(state, it) }
                        "x:photo" -> photo?.let { MemoryTodayCard(state, it) }
                        "x:memory" -> memory?.let { (label, g, mins) -> MemoryCard(state, label, g, mins) }
                        "x:treasure" -> TreasureCard(state)
                        "x:wrapped" -> WrappedTeaser(state)
                        "x:showdown" -> ShowdownTeaser(state)
                        "x:trophy" -> d?.next?.let { NextTrophy(state, it) }
                        "x:rec" -> d?.rec?.let { RecCard(state, it) }
                        "x:nearly" -> d?.nearly?.let { (g, got, total) -> NearlyCard(state, g, got, total) }
                        "x:sugg_title" -> HomeSection("Maybe these?")
                        "x:sugg" -> SuggestionRow(state, sugg)
                        "x:insight" -> d?.insight?.let { InsightCard(it) }
                        "more" -> MoreToggle(moreOpen, moreCount, onMore)
                        "simple" -> Column { ShowEverything(onSimple) }
                    }
                    }
                }
            }
        }
        }
    }
    }
}

/** How many posters the "Up next" row shows. */
private const val UP_NEXT_ROW = 10

// ------------------------------------------------------------------ Today's small cards
// Each is its own composable taking plain values, so Compose can skip the ones whose values didn't change.

@Composable
private fun KeyProblemCard(state: AppState) {
    Glass {
        Text("Steam needs a fresh key", style = MaterialTheme.typography.titleLarge, color = TextMain)
        Text("Your Steam API key stopped working. Your games and progress are safe here. Paste a new one and you're back.", color = Muted)
        // The one thing to do here, so it's the bright button.
        PrimaryButton("Update key", Modifier.fillMaxWidth()) { state.push(Screen.Setup) }
    }
}

@Composable
private fun LibraryHiddenCard(state: AppState) {
    var checking by remember { mutableStateOf(false) }
    Glass {
        Text("Steam is hiding your games", style = MaterialTheme.typography.titleLarge, color = TextMain); Text(PRIVACY_STEPS, color = Muted)
        // One obvious next step once the setting's changed, without hunting for pull-to-refresh.
        SoftButton(if (checking) "Checking…" else "I've changed it, check again", Modifier.fillMaxWidth()) {
            if (checking) return@SoftButton
            checking = true
            state.scope.launch { try { syncNow(state, force = true) } finally { checking = false } }
        }
    }
}

@Composable
private fun CloudPill(state: AppState, mode: String) {
    val p = LocalPalette.current
    Row(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(14.dp)).background(p.accent2.copy(alpha = 0.18f))
        .semantics(mergeDescendants = true) {
            role = androidx.compose.ui.semantics.Role.Button
            contentDescription = "Only games on ${com.emotionalleaves.gamelibrary.data.CloudParse.MODES[mode]}. Tap to show all games"
        }.pressable { state.setCloud("") }.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("☁️ Only games on ${com.emotionalleaves.gamelibrary.data.CloudParse.MODES[mode]}", color = TextMain, style = MaterialTheme.typography.labelLarge,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Text("Show all ✕", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** The chosen play setup, quietly, near the pick: tap it to change, "Show all" to clear. */
@Composable
private fun SetupPill(setup: String, onOpen: () -> Unit, onSetup: (String) -> Unit) {
    val p = LocalPalette.current
    val m = Setup.mode(setup)
    Row(Modifier.spotlightTarget("today_setup").heightIn(min = 40.dp).clip(RoundedCornerShape(14.dp)).background(p.accent.copy(alpha = 0.16f)),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).heightIn(min = 40.dp).semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable(onOpen)
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.Center) {
            Text("${m.pill} ▾", color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Honest about phones: Steam Link streams from your PC, so it takes touch support or a paired controller.
            if (setup == Setup.PHONE) Text("Touch-friendly games first, then ones that need a controller.", color = Muted,
                style = MaterialTheme.typography.labelSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Text("Show all ✕", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1,
            modifier = Modifier.heightIn(min = 40.dp).semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable { onSetup(Setup.DESK) }
                .wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 12.dp))
    }
}

/** "How are you playing?": one compact row of setups, with a small label over it (so the chips get the whole width). */
@Composable
private fun SetupChips(setup: String, onSetup: (String) -> Unit, inset: androidx.compose.ui.unit.Dp = 0.dp) {
    Column(Modifier.spotlightTarget("today_setup"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("How are you playing?", color = Muted, style = HomeType.meta, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = inset))
        Row(Modifier.fadingHScroll().padding(horizontal = inset), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Setup.MODES.forEach { m -> Chip(m.pill, setup == m.key) { onSetup(m.key) } }
        }
    }
}

/** Nothing in the library suits this setup (yet): one kind line, one way out. */
@Composable
private fun SetupEmptyNote(setup: String, onSetup: (String) -> Unit) {
    val m = Setup.mode(setup)
    com.emotionalleaves.gamelibrary.ui.EmptyNote(m.emoji, m.empty, action = "Show everything") { onSetup(Setup.DESK) }
}

@Composable
private fun MoodChips(mood: String?, onMood: (String) -> Unit) {
    // The same small label as "How are you playing?", so "I already know" reads as a mood, not a stray button.
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("In the mood for", color = Muted, style = HomeType.meta, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = PAGE))
        Row(Modifier.fadingHScroll().padding(horizontal = PAGE), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Logic.MOODS.forEach { (k, label) -> Chip(label, mood == k) { onMood(k) } }
        }
    }
}

@Composable
private fun TargetIdeaCard(state: AppState, w: com.emotionalleaves.gamelibrary.data.Repo.EasyWin) {
    Glass(padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            coil3.compose.AsyncImage(w.ach.icon, w.ach.name, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Column(Modifier.weight(1f)) {
                Text("🎯 A target idea", color = Gold, style = MaterialTheme.typography.labelLarge)
                Text("${w.ach.name} in ${w.game.name}", color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text("${playersHave(w.ach.pct).replaceFirstChar { it.uppercase() }} · +${com.emotionalleaves.gamelibrary.data.TARGET_XP} XP and a pack", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        SoftButton("Make it my target", Modifier.fillMaxWidth()) {
            state.scope.launch { if (withContext(Dispatchers.IO) { state.repo.setTargetIfNone(w.game.appid, w.ach) }) state.toast("🎯 Target set. It's at the top of Today now.") }
        }
    }
}

@Composable
private fun MemoryCard(state: AppState, label: String, g: GameView, mins: Int) {
    Glass(padding = 12.dp, onClick = { state.openGame(g.appid, "memory") }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            com.emotionalleaves.gamelibrary.ui.Cover(g.appid, g.name, Modifier.width(92.dp).height(43.dp).coverSource(g.appid, 8.dp, "memory"), wide = true, radius = 8.dp)
            Column(Modifier.weight(1f)) {
                Text("📅 $label this week", color = Gold, style = MaterialTheme.typography.labelLarge)
                Text("You were playing ${g.name} (${Logic.fmtHours(mins)}).", color = TextMain, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TreasureCard(state: AppState) {
    Glass(padding = 14.dp, onClick = { state.push(Screen.World) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(feature("world").emoji, fontSize = 28.sp)
            Column(Modifier.weight(1f)) {
                Text("A treasure is in ${feature("world").name.lowercase()}", style = MaterialTheme.typography.titleSmall, color = TextMain)
                Text("It's on a different land each day. Tap to go and find it.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun WrappedTeaser(state: AppState) {
    Glass(glow = Color(0xFFF472B6), padding = 14.dp, onClick = { state.push(Screen.Wrapped) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(feature("year").emoji, fontSize = 30.sp)
            Column(Modifier.weight(1f)) {
                Text("${feature("year").name}: ${com.emotionalleaves.gamelibrary.domain.YearStory.storyYear(LocalDate.now())} in games", style = MaterialTheme.typography.titleMedium, color = TextMain)
                Text("Your game of the year, top games and busiest month, in a few taps.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ShowdownTeaser(state: AppState) {
    Glass(padding = 12.dp, onClick = { state.push(Screen.Showdown) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(feature("showdown").emoji, fontSize = 26.sp)
            Column(Modifier.weight(1f)) {
                Text("Can't decide? ${feature("showdown").name}", style = MaterialTheme.typography.titleSmall, color = TextMain)
                Text("Eight games, this-or-that, one champion. Seven taps.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun RecCard(state: AppState, r: com.emotionalleaves.gamelibrary.data.Rec) {
    Glass(padding = 0.dp, onClick = { state.push(Screen.Discover) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(r.hit.appid, r.hit.name, Modifier.size(120.dp, 56.dp), wide = true, radius = 0.dp)
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text((if (r.hit.discount > 0) "🏷️ -${r.hit.discount}% · " else "🛒 You might like ") + r.hit.name, style = MaterialTheme.typography.titleSmall, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (r.because == listOf("your wishlist")) "On your wishlist · ${r.hit.priceText} now" else "Because you love ${r.because.joinToString(" and ")} · see more", color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun NearlyCard(state: AppState, g: GameView, got: Int, total: Int) {
    Glass(padding = 12.dp, onClick = { state.push(Screen.Game(g.appid)) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("🏅", fontSize = 26.sp)
            Column(Modifier.weight(1f)) {
                Text("${total - got} achievement${if (total - got == 1) "" else "s"} from 100%", style = MaterialTheme.typography.titleSmall, color = TextMain)
                Text("${g.name} · $got of $total", color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SuggestionRow(state: AppState, sugg: List<Pair<String, GameView>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { sugg.forEach { (k, g) -> Suggestion(state, k, g, Modifier.weight(1f)) } }
}

@Composable
private fun InsightCard(text: String) {
    Glass(padding = 14.dp) { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text("🌱", fontSize = 22.sp); Text(text, color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f)) } }
}

@Composable
private fun MoreToggle(open: Boolean, count: Int, onToggle: () -> Unit) {
    val p = LocalPalette.current
    // A quiet, full-width hairline pill: everything else is here, never in the way.
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).border(1.dp, p.line.copy(alpha = if (p.light) 0.8f else 0.45f), RoundedCornerShape(24.dp))
        .semantics(mergeDescendants = true) {
            role = androidx.compose.ui.semantics.Role.Button
            // "More for today, 11 more cards, folded" rather than a bare "(11)".
            contentDescription = if (open) "Show less" else "More for today, $count more card${if (count == 1) "" else "s"}"
            stateDescription = if (open) "Open" else "Folded"
        }.pressable(onToggle).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(if (open) "Show less" else "More for today ($count)", color = homeLink(p), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        FoldChevron(open, homeLink(p), 20.dp)
    }
}

@Composable
private fun ShowEverything(onSimple: (Boolean) -> Unit) {
    val p = LocalPalette.current
    // Says why the page is so quiet (the toast that explained it is long gone by the next visit).
    Text("🧘 $LOW_ENERGY is on: just your pick, nothing else asking for attention.", color = Muted, style = HomeType.meta,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp))
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).border(1.dp, p.line.copy(alpha = if (p.light) 0.8f else 0.45f), RoundedCornerShape(24.dp))
        .semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable { onSimple(true) }, contentAlignment = Alignment.Center) {
        Text("Show everything", color = homeLink(p), style = MaterialTheme.typography.labelLarge)
    }
}

/** At most this many cards under the moods; the rest wait behind "More for today" (it's easy to feel buried). */
const val MAX_UP_FRONT = 3

/** The one line under counters on Today: any single thing is enough. */
const val ANY_ONE = "Any one is plenty."

/**
 * Today's optional cards, as Settings → Choose Today's cards lists them (label to the keys it hides). Everything that
 * isn't your pick can be hidden, here or with a long-press on the card itself (both write "today_hidden").
 */
internal val TODAY_CARDS: List<Pair<String, List<String>>> get() = listOf(
    "🎁 Little things waiting" to listOf("little"),
    "🗓️ Play plan" to listOf("plan"), "🏹 Achievement target" to listOf("target", "x:targetidea"), "🏷️ Sale season" to listOf("sale"),
    "${feature("year").emoji} ${feature("year").name} (December)" to listOf("x:wrapped"),
    "🎴 Daily draw" to listOf("draw"), "${feature("packs").emoji} Card packs waiting" to listOf("packs"), "📜 Quests" to listOf("quests"),
    "🎯 Weekly Bingo" to listOf("bingo"), "${feature("advent").emoji} Advent calendar" to listOf("advent"),
    "${feature("journey").emoji} Journey" to listOf("journey"), "${feature("world").emoji} Treasure on your map" to listOf("x:treasure"),
    "🐾 Companion" to listOf("pet"), "👥 Friends playing now" to listOf("friends"), "📸 A memory from this day" to listOf("x:photo"), "📅 On this day" to listOf("x:memory"),
    "${feature("news").emoji} ${feature("news").name}" to listOf("x:news"),
    "🏆 Next trophy" to listOf("x:trophy"), "🏅 Nearly there" to listOf("x:nearly"),
    "${feature("showdown").emoji} Showdown prompt" to listOf("x:showdown"), "🛒 Games you might like" to listOf("x:rec"),
    "🌱 Mood insight" to listOf("x:insight"), "📌 Up next row" to listOf("upnext"), "${feature("setup").emoji} ${feature("setup").name}" to listOf("playhow"), "✨ Maybe these?" to listOf("x:sugg", "x:sugg_title"),
)

/** Everything one long-press hides along with [key] (a section title goes with its row). */
internal fun todayCardGroup(key: String): List<String> = TODAY_CARDS.firstOrNull { key in it.second }?.second ?: listOf(key)

/** Cards with their own long-press (the companion: rename and looks) keep it; they're hidden from Settings instead. */
private val HIDEABLE_BY_HOLD: Set<String> by lazy { TODAY_CARDS.flatMap { it.second }.toSet() - "pet" - "x:sugg_title" - "upnext" }

/**
 * Lets a Today card be hidden with a long-press ("Hide this card"). Taps still reach the card: the hold is watched
 * before the card sees the touch, and only a real long-press (no scrolling) opens the little menu.
 */
@Composable
private fun HideableCard(key: String, onHide: (String) -> Unit, content: @Composable () -> Unit) {
    if (key !in HIDEABLE_BY_HOLD) { content(); return }
    var menu by remember { mutableStateOf(false) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(Modifier.pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var held = true
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == down.id }
                    if (c == null || !c.pressed || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) { held = false; break }
                }
            }
            if (ended == null && held) {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                menu = true
                // The rest of this touch belongs to the long-press, so the card's own tap doesn't fire too.
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    ev.changes.forEach { it.consume() }
                    if (ev.changes.none { it.pressed }) break
                }
            }
        }
    }) {
        content()
        androidx.compose.material3.DropdownMenu(menu, { menu = false }, containerColor = LocalPalette.current.surface) {
            androidx.compose.material3.DropdownMenuItem(text = { Text("🙈 Hide this card", color = TextMain) }, onClick = { menu = false; onHide(key) })
        }
    }
}

/** Short names for what's inside the "little things" card, in its order. */
internal fun littleLabels(keys: List<String>, advent: Int, packs: Int): List<String> = keys.map { k ->
    when (k) {
        "advent" -> if (advent == 1) "an advent door" else "$advent advent doors"
        "draw" -> "a daily draw"
        "packs" -> if (packs == 1) "a card pack" else "$packs card packs"
        "quests" -> "a quest to claim"
        "journey" -> "a Journey reward"
        "x:treasure" -> "a treasure"
        else -> k
    }
}

/** "🎁 3 little things waiting": the small collectables folded into one calm card that opens in place. */
@Composable
private fun LittleThingsCard(labels: List<String>, open: Boolean, onToggle: () -> Unit) {
    val p = LocalPalette.current
    val n = labels.size
    // Read as one button that says whether it's open ("4 card packs" inside a card titled "4 little things" didn't add up,
    // so the title counts kinds of thing in words and the line underneath gives the numbers).
    Glass(Modifier.semantics(mergeDescendants = true) {
        role = androidx.compose.ui.semantics.Role.Button
        stateDescription = if (open) "Open" else "Folded"
    }, padding = 14.dp, onClick = onToggle) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("🎁", fontSize = 26.sp)
            Column(Modifier.weight(1f)) {
                Text(if (n == 1) "A little thing waiting" else "A few little things waiting", style = MaterialTheme.typography.titleSmall, color = TextMain)
                // Three lines, so large text on a narrow phone still shows everything that's waiting ("4 card packs · a…").
                Text(labels.joinToString(" · ").replaceFirstChar { it.uppercase() } + ". Whenever you like.", color = Muted,
                    style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            FoldChevron(open, homeLink(p), 22.dp)
        }
    }
}

/** A chevron that turns over (rather than swapping) when something folds open or shut; still when motion is off. */
@Composable
private fun FoldChevron(open: Boolean, tint: Color, size: androidx.compose.ui.unit.Dp) {
    val off = com.emotionalleaves.gamelibrary.ui.LocalMotion.current == com.emotionalleaves.gamelibrary.ui.MotionLevel.Off
    val turn = androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, tween(if (off) 0 else 260, easing = FastOutSlowInEasing), label = "fold")
    Icon(Icons.Rounded.KeyboardArrowDown, null, tint = tint, modifier = Modifier.size(size).graphicsLayer { rotationZ = turn.value })
}

/** Cards rise and fade in one after another the first time they appear. */
const val PRIVACY_STEPS = "Steam can't see your games yet. That's a privacy setting:\n1. Steam app → tap your picture → Profile → Edit profile.\n" +
    "2. Open Privacy settings.\n3. Set \"Game details\" to Public.\n4. Come back here and pull to refresh."

private fun todaysPick(state: AppState, games: List<GameView>, mood: String?, reroll: Int, recentMood: Double?,
                       planned: List<Int> = emptyList(), planTurn: Int = 0, chosen: List<GameView> = games, widgetTurn: String = ""): GameView? {
    // A widget's ↻ chose this one for this turn: the same game here.
    com.emotionalleaves.gamelibrary.widget.WidgetPicks.fromWidget(widgetTurn, LocalDate.now(), reroll, mood)
        ?.let { a -> chosen.firstOrNull { it.appid == a } }?.let { return it }
    // Planned for today comes first; "Another" steps through today's plans, then on to the usual picks.
    val plan = if (mood == null) planned.mapNotNull { a -> chosen.firstOrNull { it.appid == a } } else emptyList()
    if (plan.isNotEmpty() && planTurn % (plan.size + 1) < plan.size) return plan[planTurn % (plan.size + 1)]
    val sn = state.repo.snoozed()
    val pinned = state.repo.db.intList("up_next").mapNotNull { a -> chosen.firstOrNull { it.appid == a } }.filter { Logic.eligible(it) && it.appid !in sn }
    if (pinned.isNotEmpty() && mood == null && reroll % (pinned.size + 1) < pinned.size) return pinned[reroll % (pinned.size + 1)]
    val effective = mood ?: if (recentMood != null && recentMood <= 2.3) "low" else null
    return Logic.pick(games, effective, Random("${LocalDate.now()}|$mood|$reroll".hashCode()), state.lastPick + sn)
}

@Composable
fun KenBurns(modifier: Modifier = Modifier, still: Boolean = false, content: @Composable (Modifier) -> Unit) {
    if (still || com.emotionalleaves.gamelibrary.ui.LocalCalm.current || com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("ambient")) { content(modifier.graphicsLayer { scaleX = 1.05f; scaleY = 1.05f }); return }
    // 1 → 1.1 and back over 24 s, on the shared ambient clock (in step with the other idle motion, still while you scroll).
    val ambient = com.emotionalleaves.gamelibrary.ui.rememberAmbient()
    content(modifier.graphicsLayer {
        val ph = (ambient.seconds.floatValue / 12f) % 2f
        val s = 1f + 0.1f * (if (ph <= 1f) ph else 2f - ph)
        scaleX = s; scaleY = s
    })
}

/** The wide "library hero" art Steam has for most games, falling back to the store header. */
@Composable
fun HeroArt(g: GameView, modifier: Modifier, onColor: ((Color) -> Unit)? = null) {
    var fallback by remember(g.appid) { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val url = if (fallback) SteamUrls.header(g.appid) else SteamUrls.hero(g.appid)
    // Software bitmap only when we want its colour (hardware bitmaps can't be read back).
    val req = remember(url, onColor != null) { coil3.request.ImageRequest.Builder(ctx).data(url).apply { if (onColor != null) allowHardware(false) }.build() }
    SubcomposeAsyncImage(
        model = req, contentDescription = g.name,
        contentScale = ContentScale.Crop, modifier = modifier,
        loading = { Shimmer() }, error = { if (!fallback) LaunchedEffect(Unit) { fallback = true } else Box(Modifier.fillMaxSize().background(LocalPalette.current.cardHi)) },
        onSuccess = { st -> if (onColor != null) runCatching { artColor(st.result.image) }.getOrNull()?.let(onColor) },
    )
}

/** The art's main colour, brightened a little so it works as a glow: averaged over a tiny copy of the picture. */
internal fun artColor(img: coil3.Image): Color? {
    val bmp = (img as? coil3.BitmapImage)?.bitmap ?: return null
    val small = android.graphics.Bitmap.createScaledBitmap(bmp, 8, 8, true)
    var r = 0f; var g = 0f; var b = 0f; var n = 0f
    for (x in 0 until 8) for (y in 0 until 8) {
        val c = small.getPixel(x, y)
        val cr = ((c shr 16) and 255) / 255f; val cg = ((c shr 8) and 255) / 255f; val cb = (c and 255) / 255f
        // Favour colourful pixels over greys, so the glow has character.
        val w = 0.2f + (maxOf(cr, cg, cb) - minOf(cr, cg, cb))
        r += cr * w; g += cg * w; b += cb * w; n += w
    }
    if (small !== bmp) small.recycle()
    if (n == 0f) return null
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((r / n * 255).toInt(), (g / n * 255).toInt(), (b / n * 255).toInt(), hsv)
    hsv[1] = (hsv[1] * 1.4f).coerceIn(0.35f, 0.9f); hsv[2] = hsv[2].coerceIn(0.75f, 1f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** Waiting card packs, said once and quietly (it used to shimmer forever; the Cards tab's badge also counts them). */
@Composable
private fun PackTeaser(state: AppState, n: Int) {
    Glass(padding = 14.dp, onClick = { state.push(Screen.Packs) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(feature("packs").emoji, fontSize = 28.sp)
            Column(Modifier.weight(1f)) {
                Text(if (n == 1) "A card pack is waiting" else "$n card packs are waiting", style = MaterialTheme.typography.titleSmall, color = TextMain)
                Text("Open one whenever you like.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun QuestsCard(state: AppState, quests: List<QuestState>, canSwap: Boolean) {
    val daily = quests.filter { !it.weekly }
    val weekly = quests.firstOrNull { it.weekly }
    Glass {
        // No "0/3" staring back: a count only once something's done, and then just what you did.
        val done = daily.count { it.done }
        SectionTitle("Today's quests") { if (done > 0) Text("$done done ✓", color = Green, style = MaterialTheme.typography.labelLarge) }
        daily.forEach { QuestRow(state, it, canSwap) }
        weekly?.let {
            Box(Modifier.fillMaxWidth().height(1.dp).background(LocalPalette.current.line.copy(alpha = 0.4f)))
            Text("This week", color = Muted, style = MaterialTheme.typography.labelSmall)
            QuestRow(state, it, false)
        }
        Text(ANY_ONE + " New ones every day." + if (canSwap) " Swap one ⇄ per day." else "", color = Soft,
            style = MaterialTheme.typography.bodySmall.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading))
    }
}

@Composable
private fun QuestRow(state: AppState, st: QuestState, canSwap: Boolean) {
    val p = LocalPalette.current
    val ready = st.done && !st.claimed
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val check = remember(st.ref, st.done) { androidx.compose.animation.core.Animatable(if (st.done) 0f else 1f) }
        LaunchedEffect(st.ref, st.done) { if (st.done) check.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
        Box(Modifier.size(38.dp).clip(CircleShape).background(if (st.done) Green else p.text.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            if (!st.done) Text(st.quest.emoji, fontSize = 17.sp, color = TextMain)
            else androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
                // The tick draws itself.
                val k = check.value
                val a = Offset(size.width * 0.1f, size.height * 0.55f); val b = Offset(size.width * 0.4f, size.height * 0.85f); val c = Offset(size.width * 0.92f, size.height * 0.18f)
                val c1 = (k / 0.4f).coerceIn(0f, 1f); val c2 = ((k - 0.4f) / 0.6f).coerceIn(0f, 1f)
                val col = Color(0xFF06281C); val w = 3.2.dp.toPx()
                drawLine(col, a, a + (b - a) * c1, w, cap = StrokeCap.Round)
                if (c2 > 0f) drawLine(col, b, b + (c - b) * c2, w, cap = StrokeCap.Round)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(st.quest.title, style = MaterialTheme.typography.titleSmall, color = if (st.claimed) Muted else TextMain,
                textDecoration = if (st.claimed) TextDecoration.LineThrough else null, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (st.goal > 1 && !st.done) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                XpBar(st.have.toFloat() / st.goal, Modifier.weight(1f), 6.dp); Text("${st.have}/${st.goal}", color = Muted, style = MaterialTheme.typography.labelSmall)
            } else Text(if (st.claimed) "Collected!" else if (ready) "Done! Tap to claim" else st.quest.hint, color = if (ready) Gold else Muted, style = MaterialTheme.typography.bodySmall)
        }
        val swapOk = canSwap && !st.done && !st.weekly && st.quest.id != "any_session"
        val swap = @Composable {
            com.emotionalleaves.gamelibrary.ui.IconTap("Swap \"${st.quest.title}\" for another quest", size = 44.dp, onClick = {
                state.scope.launch { withContext(Dispatchers.IO) { state.repo.progress.swapQuest(st.quest.id) }; state.repo.bump(); state.toast("Swapped. Here's a different one.") }
            }) { Icon(Icons.Rounded.SwapHoriz, null, tint = Soft) }
        }
        // On a narrow phone (or with large text) the swap button sits under the XP, so the quest's name keeps its room.
        val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / androidx.compose.ui.platform.LocalDensity.current.fontScale < 360f
        if (swapOk && !narrow) swap()
        if (ready) {
            val pop = remember { androidx.compose.animation.core.Animatable(0f) }
            // Claimed once, whatever the thumb does: a second tap during the sparks used to claim (and celebrate) twice.
            var claiming by remember(st.ref) { mutableStateOf(false) }
            val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
            // A gentle pulse says "ready"; calm visuals hold it still.
            val calm = com.emotionalleaves.gamelibrary.ui.LocalCalm.current
            // Read only while drawing, so the pulse never recomposes the row.
            val sState = if (calm) null else rememberInfiniteTransition(label = "claim").animateFloat(1f, 1.07f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "s")
            Text("Claim +${st.quest.xp}", style = MaterialTheme.typography.labelMedium, color = OnGold,
                modifier = Modifier.drawBehind {
                    // A burst of golden sparks when you claim.
                    val k = pop.value
                    if (k > 0f && k < 1f) for (i in 0 until 14) {
                        val ang = i / 14f * 6.283f
                        val dist = size.width * (0.4f + 1.1f * k)
                        drawCircle(GoldFill.copy(alpha = 1f - k), (4f * (1f - k) + 1f).dp.toPx(), center + Offset(kotlin.math.cos(ang) * dist, kotlin.math.sin(ang) * dist * 0.7f))
                    }
                }.graphicsLayer { val s = sState?.value ?: 1f; scaleX = s + pop.value * 0.3f; scaleY = s + pop.value * 0.3f }.shadow(10.dp, RoundedCornerShape(14.dp), ambientColor = Gold, spotColor = Gold)
                    .clip(RoundedCornerShape(14.dp)).background(Gold).semantics { contentDescription = "Claim ${st.quest.xp} XP for ${st.quest.title}" }.pressable {
                        if (claiming) return@pressable
                        claiming = true
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        state.scope.launch {
                            state.sfx.play("sparkle", 0.6f)
                            pop.animateTo(1f, tween(450))
                            val r = withContext(Dispatchers.IO) { state.repo.progress.claim(state.repo.gameMap(), st) }
                            state.confetti.burst(40); state.reward(r)
                        }
                    }.padding(horizontal = 12.dp, vertical = 8.dp))
        } else if (swapOk && narrow) Column(horizontalAlignment = Alignment.CenterHorizontally) { XpPill(st.quest.xp, st.claimed); swap() }
        else XpPill(st.quest.xp, st.claimed)
    }
}

@Composable
private fun NextTrophy(state: AppState, nb: Triple<Gamify.Badge, Int, Int>) {
    Glass(padding = 14.dp, onClick = { state.tab = 3 }) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(nb.first.emoji, fontSize = 28.sp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Next trophy: ${nb.first.name}", style = MaterialTheme.typography.titleSmall, color = TextMain)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    XpBar(nb.second.toFloat() / nb.third, Modifier.weight(1f), 6.dp); Text("${nb.second}/${nb.third}", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                Text(nb.first.desc, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun Suggestion(state: AppState, kind: String, g: GameView, modifier: Modifier) {
    val label = when (kind) { "continue" -> "Pick up again"; "revisit" -> "${Logic.fmtHours(g.playtime)} played · revisit?"; else -> "Waiting quietly" }
    Glass(modifier, padding = 10.dp, onClick = { state.openGame(g.appid, "sugg") }) {
        Cover(g.appid, g.name, Modifier.fillMaxWidth().aspectRatio(460f / 215f).coverSource(g.appid, 12.dp, "sugg"), wide = true)
        Text(g.name, style = MaterialTheme.typography.titleSmall, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun RunningPill(state: AppState, r: RunningSession) {
    val p = LocalPalette.current
    val g = state.repo.game(r.appid)
    val end = r.startedAt + r.minutes * 60
    // Counts down while you look at it (it used to say "12 min left" until something else changed the page): one
    // update at each minute boundary, nothing in between.
    val left by produceState(((end - ProgressStore.now() + 59) / 60).coerceAtLeast(0), end) {
        while (true) {
            val secs = end - ProgressStore.now()
            value = ((secs + 59) / 60).coerceAtLeast(0)
            if (secs <= 0) break
            delay(((secs % 60).takeIf { it > 0 } ?: 60) * 1000L)
        }
    }
    Row(
        Modifier.fillMaxWidth().shadow(12.dp, RoundedCornerShape(18.dp), ambientColor = p.accent2, spotColor = p.accent2).clip(RoundedCornerShape(18.dp))
            .background(p.cardHi).border(1.5.dp, p.accent2, RoundedCornerShape(18.dp)).pressable { state.push(Screen.Play(null, r.appid)) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("⏱️", fontSize = 20.sp)
        Text("${g?.name ?: "Session"} · " + (if (left > 0) "$left min left" else "time's up, no rush"), color = TextMain, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Back to session", color = p.accent2, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun FollowupCard(state: AppState, r: RunningSession) {
    val g = state.repo.game(r.appid)
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // One answer per session: a quick double tap used to send two check-ins (and two bursts of confetti).
    var chosen by remember(r.id) { mutableStateOf<Int?>(null) }
    fun finish(mood: Int?) {
        if (chosen != null) return
        chosen = mood ?: 0
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        state.scope.launch {
            withContext(Dispatchers.IO) {
                state.repo.db.exec("UPDATE sessions SET mood_after=?, ended_at=? WHERE id=?", mood, ProgressStore.now(), r.id)
                com.emotionalleaves.gamelibrary.notify.PlaySessions.end(state.context, r.id)
                if (mood != null) { state.repo.progress.log("mood", r.appid); state.repo.progress.award("mood", "mood:${r.id}:after", appid = r.appid, label = "Mood check-in") }
            }
            state.confetti.burst(60)
            state.record("session_done", r.appid, "session:${r.id}:done", label = "Played ${g?.name ?: "a game"}")
        }
    }
    Glass(glow = Gold, color = LocalPalette.current.cardHi) {
        Text("Session complete${g?.let { ": ${it.name}" } ?: ""} ✨", style = MaterialTheme.typography.titleLarge, color = TextMain,
            modifier = Modifier.semantics { heading() })
        // The body size every other Today card uses (it was a size larger than its own title's neighbours).
        Text("Tap how you feel to collect your XP and card pack. Or just collect.", color = Muted, style = MaterialTheme.typography.bodyMedium)
        // Five equal places, so all five faces fit on a narrow phone or with large text.
        Row(Modifier.fillMaxWidth()) {
            Logic.MOOD_FACES.forEachIndexed { i, f ->
                // The face you tapped lights up and the others step back while it's saved.
                val picked = chosen == i + 1
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(if (picked) Gold.copy(alpha = 0.22f) else Color.Transparent)
                    .graphicsLayer { alpha = if (chosen != null && !picked) 0.35f else 1f }
                    .semantics { contentDescription = "Felt ${MOOD_WORDS[i]}"; role = androidx.compose.ui.semantics.Role.Button; selected = picked }
                    .pressable { finish(i + 1) }, contentAlignment = Alignment.Center) {
                    Text(f, fontSize = 28.sp, maxLines = 1, softWrap = false)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            XpPill(Gamify.XP.getValue("session_done")); Spacer(Modifier.width(6.dp))
            Text("+🃏", color = TextMain, modifier = Modifier.semantics { contentDescription = "and a card pack" })
            Spacer(Modifier.weight(1f)); TextButton({ finish(null) }, enabled = chosen == null) { Text("Collect", color = Gold) }
        }
        GoalCheckIn(state, r.appid)
    }
}

@Composable
private fun RecapCard(state: AppState, rc: Triple<Int, Int, Int>) {
    Glass(glow = Gold, onClick = { state.push(Screen.Week) }) {
        SectionTitle("Last week ✨") { TextButton({ state.scope.launch(Dispatchers.IO) { state.repo.db.set("recap_seen", LocalDate.now().toString()); state.repo.bump() } }) { Text("Close", color = Muted) } }
        Row {
            listOf("XP earned" to rc.first, "sessions" to rc.second, "games" to rc.third).forEach { (k, v) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$v", style = MaterialTheme.typography.headlineMedium, color = Gold); Text(k, color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        // From Steam too (so it counts play outside the app), plus the fun stuff.
        val more by rememberIO(Unit, null as List<Pair<String, String>>?) {
            val repo = state.repo
            val thisMon = LocalDate.now().minusDays((LocalDate.now().dayOfWeek.value - 1).toLong())
            val lastMon = thisMon.minusWeeks(1)
            val minutes = repo.playCalendar(days = 15).filterKeys { !it.isBefore(lastMon) && it.isBefore(thisMon) }.values.sum()
            val s = com.emotionalleaves.gamelibrary.domain.Logic.dayStart(lastMon); val e = com.emotionalleaves.gamelibrary.domain.Logic.dayStart(thisMon)
            fun n(kind: String) = repo.db.long("SELECT COUNT(*) FROM activity WHERE kind=? AND at>=? AND at<?", kind, s, e).toInt()
            listOfNotNull(
                ("⏱️" to com.emotionalleaves.gamelibrary.domain.Logic.fmtHours(minutes)).takeIf { minutes > 0 },
                ("🎯" to "${n("bingo")} Bingo lines").takeIf { n("bingo") > 0 },
                repo.db.query("SELECT meta FROM activity WHERE kind='ach_unlock' AND at>=? AND at<?", s, e) {
                    Regex("\"n\":(\\d+)").find(it.getString(0) ?: "")?.groupValues?.get(1)?.toIntOrNull() ?: 1
                }.sum().takeIf { it > 0 }?.let { "🏅" to "$it achievement${if (it == 1) "" else "s"}" },
                ("🤺" to "${n("duel_win")} duels won").takeIf { n("duel_win") > 0 },
            )
        }
        more?.takeIf { it.isNotEmpty() }?.let { m ->
            Text(m.joinToString("  ·  ") { "${it.first} ${it.second}" }, color = TextMain, style = MaterialTheme.typography.bodySmall)
        }
        Text("Every bit of that counted. Here's to this week.", color = Muted, style = MaterialTheme.typography.bodySmall)
        Text("▶ Watch your week", color = Gold, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun UpdateBanner(state: AppState, app: GameLibraryApp, ready: UpdateState.Ready) {
    Glass(color = LocalPalette.current.cardHi) {
        Text("Version ${ready.release.version} is ready", style = MaterialTheme.typography.titleMedium, color = TextMain)
        if (ready.release.note.isNotEmpty()) Text(ready.release.note, color = Muted, style = MaterialTheme.typography.bodySmall)
        com.emotionalleaves.gamelibrary.ui.ButtonPair({ m ->
            PrimaryButton("Install now", m) {
                if (app.updater.canInstall()) app.updater.install(ready.file) else { state.toast("One-time step: allow installs for Game Library, then tap Install again."); state.context.startActivity(app.updater.permissionIntent()) }
            }
        }, { m -> SoftButton("Later", m) { app.updater.dismiss() } }, firstWeight = 2f)
        Text("Or just leave the app: it installs by itself and your data stays.", color = Soft, style = MaterialTheme.typography.bodySmall)
    }
}


/** The achievement you chose to aim for, with a way straight into the game. */
@Composable
private fun TargetCard(state: AppState, t: com.emotionalleaves.gamelibrary.data.Repo.AchTarget) {
    val all by state.repo.games.collectAsState()
    val g = remember(t.appid, all) { all.firstOrNull { it.appid == t.appid } }
    Glass(glow = Gold, padding = 14.dp, onClick = { state.push(Screen.Game(t.appid)) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            coil3.compose.AsyncImage(t.icon, t.name, Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Column(Modifier.weight(1f)) {
                Text("🎯 Your target", color = Gold, style = MaterialTheme.typography.labelLarge)
                Text(t.name, color = TextMain, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (t.desc.isNotEmpty()) Text(t.desc, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text("${g?.name ?: "Your game"}" + (if (t.pct >= 0f) " · ${playersHave(t.pct)}" else "") + " · +${com.emotionalleaves.gamelibrary.data.TARGET_XP} XP and a pack",
                    color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        val clear: @Composable (Modifier) -> Unit = { m -> SoftButton("Clear", m) { state.scope.launch(Dispatchers.IO) { state.repo.clearTarget() } } }
        if (g != null) com.emotionalleaves.gamelibrary.ui.ButtonPair({ m -> PrimaryButton("Go for it", m) { state.push(Screen.Play(null, t.appid)) } }, clear, firstWeight = 2f)
        else clear(Modifier.fillMaxWidth())
    }
}

/** "42% of players have it"; a rare one says "under 1% of players have it" rather than "0%" (lower case: it follows a "·"). */
internal fun playersHave(pct: Float): String = when {
    pct < 1f -> "under 1% of players have it"
    pct >= 99.5f -> "nearly every player has it"
    else -> "${kotlin.math.round(pct).toInt()}% of players have it"
}

/** What each of the five mood faces means, for screen readers (same order as [Logic.MOOD_FACES]). */
internal val MOOD_WORDS = listOf("awful", "low", "okay", "good", "great")
