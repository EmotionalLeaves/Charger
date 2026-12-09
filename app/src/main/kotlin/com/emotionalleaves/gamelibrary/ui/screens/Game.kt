package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.OnGold
import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.domain.Cards
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Celebration
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Dot
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.XpBar
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.emotionalleaves.gamelibrary.data.TARGET_XP
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A short queue: three is enough to choose from without it becoming another list to manage. */
const val UP_NEXT_MAX = 3

private val STATUS_NOTES = mapOf("Dropped" to "Totally fine. Not every game has to be finished.", "Not for me" to "Good to know. Fewer choices next time.")

@androidx.compose.runtime.Immutable
internal data class GameExtras(val ug: com.emotionalleaves.gamelibrary.data.Db.UserGame, val details: Repo.Details?, val lastNote: String?,
                               val dlc: List<Repo.Dlc>, val card: Repo.OwnedCard?, val sessions: Int)

/**
 * A game's page: a cinematic hub. Full-bleed art (with its muted trailer on Wi-Fi) that folds away as you scroll,
 * one big Play button, and four swipeable tabs (Overview, Achievements, News, Notes), all tinted with the game's
 * own colours. Everything is loaded off the main thread; the layout and parallax are read only while placing/drawing.
 */
@Composable
fun GameScreen(state: AppState, appid: Int) {
    val repo = state.repo
    val games by repo.games.collectAsState()
    val version by repo.version.collectAsState()
    val g = remember(games, appid) { games.firstOrNull { it.appid == appid } }
    var dlcTick by remember { mutableIntStateOf(0) }
    val ex by rememberIO(version to dlcTick, null as GameExtras?) {
        GameExtras(repo.db.userGame(appid), repo.details(appid),
            repo.db.one("SELECT note FROM sessions WHERE appid=? AND note IS NOT NULL ORDER BY started_at DESC LIMIT 1", appid) { it.getString(0) },
            repo.dlcFor(appid), repo.card(appid), repo.db.long("SELECT COUNT(*) FROM sessions WHERE appid=?", appid).toInt())
    }
    val ctl = remember(appid) { GameHubCtl() }
    var ach by remember(appid) { mutableStateOf<Repo.AchState?>(null) }
    // Steam couldn't be asked (offline, busy, or a private profile) and nothing was saved: said so, with a way to try again,
    // rather than "no achievements".
    var achFailed by remember(appid) { mutableStateOf(false) }
    // What's saved shows at once (the fresh check below can wait on the network, or behind a background check).
    LaunchedEffect(appid) { val saved = withContext(Dispatchers.IO) { runCatching { repo.savedAchievements(appid) }.getOrNull() }; if (ach == null && saved != null) ach = saved }
    // Fetched in the app's scope: leaving the page early can't swallow new achievements or a level-up.
    LaunchedEffect(appid, ctl.achRetry) { val retry = ctl.achRetry > 0; state.scope.launch {
        if (retry) { achFailed = false; if (ach?.total == 0) ach = null }
        val got = runCatching { repo.achievements(appid, force = retry) }.getOrNull()
        achFailed = got == null
        val a = got ?: Repo.AchState(0, 0, emptyList(), null)
        ach = a
        if (a.unlocked > 0) state.toast("🏅 ${a.unlocked} new achievement${if (a.unlocked > 1) "s" else ""} in ${g?.name ?: "this game"} since last time!")
        a.milestone?.let { m -> if (a.xp > 0) state.celebrations += Celebration.Message("$m% of achievements", "You've reached $m% in ${g?.name ?: "this game"}. Lovely.") }
        state.reward(a.rewards)
    } }
    val length by rememberIO(appid, 0) { repo.lengths()[appid] ?: 0 }
    val reviews by rememberIO(appid, null as com.emotionalleaves.gamelibrary.data.StoreHit?) { repo.storeHit(appid) }
    val media by androidx.compose.runtime.produceState(null as com.emotionalleaves.gamelibrary.data.Media?, appid) { value = repo.media(appid) }
    val target by rememberIO(ctl.achTick to appid, null as Repo.AchTarget?) { repo.target() }
    val inColls by rememberIO(Triple(version, ctl.collTick, appid), emptyList<String>()) { repo.collections().filter { appid in it.value }.keys.toList() + smartHolding(state, appid).map { "✨ ${it.name}" } }
    val autoplayOk = remember { trailerAutoplayOk(state.context, repo.db) }
    // Low-energy mode (and calm visuals) hold the art still and leave the trailer for when you ask for it.
    val lowEnergy = repo.db.bool("simple_mode")

    LaunchedEffect(appid) { if (repo.fillDlcNames(appid)) dlcTick++ }

    // Your notes live here (not in the Notes tab), so swiping between tabs or a late reload can't reset what you're typing,
    // and a change made just before leaving is still saved.
    var notes by remember(appid) { mutableStateOf<String?>(null) }
    var savedNotes by remember(appid) { mutableStateOf<String?>(null) }
    LaunchedEffect(ex != null) { val e = ex; if (notes == null && e != null) { notes = e.ug.notes; savedNotes = e.ug.notes } }
    LaunchedEffect(notes) {
        val t = notes ?: return@LaunchedEffect
        if (t == savedNotes) return@LaunchedEffect
        delay(600)
        withContext(Dispatchers.IO) { repo.db.updateUserGame(appid, notes = t) }
        savedNotes = t
    }
    androidx.compose.runtime.DisposableEffect(appid) {
        onDispose { val t = notes; if (t != null && savedNotes != null && t != savedNotes) state.scope.launch(Dispatchers.IO) { repo.db.updateUserGame(appid, notes = t) } }
    }

    if (g == null) { Column { ScreenBar(state, "Game")
        com.emotionalleaves.gamelibrary.ui.EmptyNote("🫥", "This game isn't in your library any more.", Modifier.padding(16.dp), "Back to your library") { state.pop() } }; return }
    val similar = similarCache(games, g)
    val data = GameHubData(g, ex, ach, target, length, reviews, media, inColls, similar,
        autoplay = (autoplayOk && !lowEnergy) || ctl.playTrailer, lowEnergy = lowEnergy, achFailed = achFailed && (ach?.total ?: 0) == 0)

    GameMood(state, g) { Box(Modifier.fillMaxSize()) {
        GameHub(state, ctl, data, notes ?: "", notesReady = notes != null, notesSaved = notes == savedNotes) { notes = it }
        // Dialogs and sheets sit over the whole page (and take the game's colours too).
        if (ctl.colls) CollectionsDialog(state, appid) { ctl.colls = false; ctl.collTick++ }
        if (ctl.invite) InviteDialog(state, g, null) { ctl.invite = false }
        if (ctl.artPreview) com.emotionalleaves.gamelibrary.ui.ArtThemePreview(state, g) { ctl.artPreview = false }
        ctl.priceFor?.let { h -> PriceSheet(state, h) { ctl.priceFor = null } }
        // The group picker too, so it shares the page's mood instead of flashing the app's own colours.
        if (ctl.picker) GroupPicker(g, ex?.ug?.groupOverride, { ctl.picker = false }) { choice ->
            ctl.picker = false
            state.scope.launch {
                val before = withContext(Dispatchers.IO) { repo.db.updateUserGame(appid, groupOverride = choice) }
                repo.reload()
                state.toast("Moved to ${choice ?: "its automatic group"}.") {
                    state.scope.launch { withContext(Dispatchers.IO) { repo.db.updateUserGame(appid, groupOverride = before.groupOverride) }; repo.reload() }
                }
            }
        }
    } }
}

/** Pins the game to Up next (or takes it off), saved off the main thread. */
internal fun toggleUpNext(state: AppState, appid: Int) {
    val repo = state.repo
    val lst = repo.db.intList("up_next").toMutableList()
    if (appid in lst) { lst.remove(appid); state.toast("Unpinned from Up next.") } else {
        lst.add(0, appid)
        // The queue stays short: say which game made room, so nothing quietly disappears.
        val off = lst.drop(UP_NEXT_MAX).mapNotNull { id -> repo.games.value.firstOrNull { it.appid == id }?.name }
        state.toast("Pinned to Up next. It'll be your pick on Today." + if (off.isNotEmpty()) " ${off.joinToString()} made room (Up next keeps $UP_NEXT_MAX)." else "")
    }
    // Saved off the main thread; the bump afterwards refreshes the page (as before).
    val keep = lst.take(UP_NEXT_MAX)
    state.scope.launch(Dispatchers.IO) { repo.db.setInts("up_next", keep); repo.bump() }
}

@Composable
internal fun Stat(k: String, v: String, modifier: Modifier) {
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(LocalPalette.current.card).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
        com.emotionalleaves.gamelibrary.ui.FitText(k, color = Muted, style = MaterialTheme.typography.labelSmall)
        com.emotionalleaves.gamelibrary.ui.FitText(v, color = TextMain, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun DlcSection(state: AppState, dlc: List<Repo.Dlc>, modifier: Modifier) {
    val connected = dlc.any { it.owned != null }
    val owned = dlc.count { it.owned == true }
    var all by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(if (connected) "DLC · you own $owned of ${dlc.size}" else "DLC · ${dlc.size}")
        if (!connected) Glass(padding = 12.dp, onClick = { state.go(4) }) {
            Text("See which DLC you own: connect the Steam store in Settings.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        if (connected && owned > 0) XpBar(owned.toFloat() / dlc.size)
        val shown = if (all) dlc else dlc.take(8)
        shown.forEach { d ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(LocalPalette.current.card)
                .semantics(mergeDescendants = true) { role = androidx.compose.ui.semantics.Role.Button }.pressable { state.openUrl(SteamUrls.store(d.appid)) }
                .padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.emotionalleaves.gamelibrary.ui.Cover(d.appid, d.name ?: "", Modifier.size(84.dp, 32.dp).alpha(if (d.owned == false) 0.5f else 1f), wide = true, small = true, radius = 6.dp)
                Text(d.name ?: "DLC ${d.appid}", color = if (d.owned == false) Muted else TextMain, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (d.owned == true) Text("✓ Owned", color = Green, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
        if (dlc.size > 8 && !all) Text("Show all ${dlc.size} ›", color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable { all = true }.padding(vertical = 12.dp, horizontal = 4.dp))
    }
}

@Composable
private fun GroupPicker(g: GameView, current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val p = LocalPalette.current
    Dialog(onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(p.surface).padding(16.dp).heightIn(max = 520.dp)) {
            Text("Move ${g.name} to…", style = MaterialTheme.typography.titleLarge, color = TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("Where it sits on your shelves. Automatic follows its store tags.", color = Muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            // Where it is now is ticked (and the list opens there), so the choice starts from what you have.
            val all = remember { (listOf<String?>(null) + Genres.GROUP_NAMES + Genres.ROOTS.drop(1)).distinct() }
            val at = all.indexOf(current).coerceAtLeast(0)
            LazyColumn(state = androidx.compose.foundation.lazy.rememberLazyListState((at - 2).coerceAtLeast(0))) {
                items(all, key = { it ?: "" }) { n ->
                    PickRow(n ?: if (current == null) "Automatic (${g.group})" else "Automatic", n?.let { Color(Genres.color(it)) }, n == current) { onPick(n) }
                }
            }
        }
    }
}

@Composable
private fun PickRow(label: String, color: Color?, on: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) p.accent.copy(alpha = 0.16f) else Color.Transparent)
        .semantics(mergeDescendants = true) { selected = on; role = androidx.compose.ui.semantics.Role.RadioButton }
        .pressable(onClick).heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (color != null) Dot(color) else Spacer(Modifier.width(10.dp))
        Text(label, color = TextMain, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (on) Text("✓", color = p.accent2, style = MaterialTheme.typography.titleMedium)
    }
}

/** A small bar chart of hours per month, once there's something to show. */
@Composable
internal fun MonthlyPlay(state: AppState, appid: Int) {
    val months by rememberIO(appid, emptyList<Pair<java.time.YearMonth, Int>>()) { state.repo.gameMonthly(appid) }
    if (months.none { it.second > 0 }) return
    val p = LocalPalette.current
    val max = months.maxOf { it.second }.coerceAtLeast(1)
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("📈 Your last 6 months")
        // A screen reader hears the months as one line ("Jul: none, Sep: 15 h…") instead of loose numbers and bars.
        val said = remember(months) { months.joinToString(", ") { (m, min) ->
            m.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()) + ": " + if (min > 0) Logic.fmtHours(min) else "none" } }
        Row(Modifier.fillMaxWidth().height(96.dp).clearAndSetSemantics { contentDescription = "Hours played per month. $said" },
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            months.forEach { (m, min) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    if (min > 0) Text(Logic.fmtHours(min), color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    Box(Modifier.fillMaxWidth().height((60f * min / max).coerceAtLeast(3f).dp).clip(RoundedCornerShape(6.dp))
                        .background(if (min > 0) Brush.verticalGradient(listOf(p.accent2, p.accent)) else Brush.verticalGradient(listOf(p.line, p.line))))
                    Text(m.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
internal fun FriendsWhoOwn(state: AppState, appid: Int) {
    val owners by rememberIO(appid, emptyList<com.emotionalleaves.gamelibrary.data.Repo.FriendOwner>()) { state.repo.friendsWhoOwn(appid) }
    if (owners.isEmpty()) return
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("👥 Friends who have it")
        Text(friendOwnersLine(owners), color = Muted, style = MaterialTheme.typography.bodySmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(owners.take(20)) { o ->
                Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    coil3.compose.AsyncImage(o.avatar, o.name, Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    Text(o.name, color = TextMain, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (o.minutes >= 60) "${o.minutes / 60} h" else if (o.minutes > 0) "${o.minutes} min" else "unplayed", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
internal fun SimilarOnStore(state: AppState, appid: Int) {
    val hits by androidx.compose.runtime.produceState(emptyList<com.emotionalleaves.gamelibrary.data.StoreHit>(), appid) { value = state.repo.similarOnStore(appid) }
    if (hits.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("🛒 More like this on Steam", Modifier.padding(horizontal = 16.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(hits, key = { it.appid }) { h ->
                Column(Modifier.width(160.dp).clip(RoundedCornerShape(10.dp)).semantics(mergeDescendants = true) { role = androidx.compose.ui.semantics.Role.Button }
                    .pressable { state.openUrl(SteamUrls.store(h.appid)) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box {
                        com.emotionalleaves.gamelibrary.ui.Cover(h.appid, h.name, Modifier.fillMaxWidth().aspectRatio(460f / 215f), wide = true, radius = 10.dp)
                        if (h.discount > 0) Text("-${h.discount}%", color = OnGold, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(6.dp)).background(Green).padding(horizontal = 6.dp, vertical = 1.dp))
                        CloudBadges(state, h.appid, Modifier.align(Alignment.BottomStart).padding(4.dp))
                    }
                    Text(h.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // Only what's known: no "— · 👍 0%" for a game without a price or reviews yet.
                    val facts = listOfNotNull(h.priceText.takeIf { it.isNotEmpty() }, h.reviewPct.takeIf { h.reviews > 0 }?.let { "👍 $it%" })
                    if (facts.isNotEmpty()) Text(facts.joinToString(" · "), color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}


/** The ✨ smart collections that hold [appid] right now (from the whole library). Reads the database: off the main thread. */
internal fun smartHolding(state: AppState, appid: Int): List<com.emotionalleaves.gamelibrary.domain.SmartCollections.Smart> {
    val smart = state.repo.smart
    if (smart.all().isEmpty()) return emptyList()
    val r = smart.results(state.repo.games.value, state.gfn, state.boost)
    return smart.all().filter { s -> r[s.id].orEmpty().any { it.appid == appid } }
}

/** Tick the collections this game belongs to, or start a new one. */
@Composable
internal fun CollectionsDialog(state: AppState, appid: Int, onClose: () -> Unit) {
    var tick by remember { mutableStateOf(0) }
    val colls by rememberIO(tick, LinkedHashMap<String, List<Int>>()) { state.repo.collections() }
    var name by remember { mutableStateOf("") }
    Dialog(onClose) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(LocalPalette.current.surface).verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Collections", style = MaterialTheme.typography.titleLarge, color = TextMain)
            if (colls.isEmpty()) Text("Make your own lists, like \"Couch co-op\" or \"Rainy day\". They show up as shelves in your Library.", color = Muted, style = MaterialTheme.typography.bodySmall)
            colls.forEach { (n, ids) ->
                val inIt = appid in ids
                // A real checkbox to a screen reader ("Rainy day, checked"), with a full-height row to tap.
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).semantics(mergeDescendants = true) {
                    role = androidx.compose.ui.semantics.Role.Checkbox
                    toggleableState = androidx.compose.ui.state.ToggleableState(inIt)
                }.pressable {
                    state.scope.launch { withContext(Dispatchers.IO) { state.repo.toggleInCollection(n, appid) }; tick++ }
                }.heightIn(min = 48.dp).padding(vertical = 4.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (inIt) "☑" else "☐", color = if (inIt) LocalPalette.current.accent2 else Muted, style = MaterialTheme.typography.titleMedium)
                    Text("  $n", color = TextMain, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${ids.size} game${if (ids.size == 1) "" else "s"}", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    com.emotionalleaves.gamelibrary.ui.IconTap("Delete the $n collection", onClick = {
                        state.scope.launch {
                            val ids = withContext(Dispatchers.IO) { state.repo.deleteCollection(n) }; tick++
                            state.toast("Deleted the $n collection (the games are untouched).") {
                                state.scope.launch { withContext(Dispatchers.IO) { state.repo.restoreCollection(n, ids) }; tick++ }
                            }
                        }
                    }) { Text("🗑") }
                }
            }
            // ✨ Smart ones fill themselves, so they're shown, not ticked; they're changed from their own page.
            val smartIn by rememberIO(tick, emptyList<com.emotionalleaves.gamelibrary.domain.SmartCollections.Smart>()) { smartHolding(state, appid) }
            smartIn.forEach { s ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable { onClose(); state.push(com.emotionalleaves.gamelibrary.ui.Screen.SmartCollection(s.id)) }
                    .padding(vertical = 8.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${s.emoji}  ${s.name}", color = TextMain, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    SmartBadge()
                }
            }
            Text("✨ Smart collections ›", color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).pressable { onClose(); state.push(com.emotionalleaves.gamelibrary.ui.Screen.SmartCollections) }
                    .padding(vertical = 10.dp, horizontal = 6.dp))
            fun create() {
                val n = name.trim().take(40)
                if (n.isEmpty()) return
                name = ""
                // Typed the name of one you already have: it's ticked rather than made twice.
                val existing = colls.keys.firstOrNull { it.equals(n, ignoreCase = true) }
                state.scope.launch {
                    withContext(Dispatchers.IO) { if (existing == null) state.repo.createCollection(n, appid) else if (appid !in colls[existing].orEmpty()) state.repo.toggleInCollection(existing, appid) }
                    tick++; state.toast("Added to ${existing ?: n}.")
                }
            }
            androidx.compose.material3.OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("New collection…") },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { create() }),
                shape = RoundedCornerShape(14.dp), colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain))
            com.emotionalleaves.gamelibrary.ui.ButtonPair({ m -> SoftButton("Done", m) { onClose() } }, { m ->
                PrimaryButton("Create & add", m, enabled = name.isNotBlank()) { create() }
            })
        }
    }
}


/** Changing a game's status, from its page or a long-press: Finished pays out (once) and celebrates; anything else can be undone. */
fun setGameStatus(state: AppState, g: GameView, s: String) {
    val repo = state.repo
    state.scope.launch {
        val before = withContext(Dispatchers.IO) { repo.db.updateUserGame(g.appid, status = s) }
        repo.reload()
        if (s == "Finished" && before.status != "Finished") {
            state.record("finished", g.appid, "finished:${g.appid}", label = "Finished ${g.name}")
            // Tapped it by mistake, or not quite done? One tap puts it back. The XP stays yours: XP only goes up.
            val undo = "Not yet? Undo" to {
                state.scope.launch {
                    withContext(Dispatchers.IO) {
                        repo.db.updateUserGame(g.appid, status = before.status)
                        // The "finished" log goes too, so badges, the journal and your year don't count it.
                        repo.db.exec("DELETE FROM activity WHERE id=(SELECT MAX(id) FROM activity WHERE kind='finished' AND appid=?)", g.appid)
                    }
                    repo.reload()
                    state.toast("Okay, ${g.name} isn't marked finished. The XP stays yours: XP only goes up.")
                }
                Unit
            }
            state.celebrations += Celebration.Message("You finished it! 🏁", "${g.name} is done. That's a really nice thing to have done. Its card just became Epic or better.", undo)
            state.sfx.play("legendary", 0.6f); com.emotionalleaves.gamelibrary.ui.Haptics.legendary(state.context); state.confetti.burst(140)
        } else {
            state.toast(STATUS_NOTES[s] ?: "Marked as $s.") { state.scope.launch { withContext(Dispatchers.IO) { repo.db.updateUserGame(g.appid, status = before.status) }; repo.reload() } }
            state.record("organize", g.appid, "organize:${g.appid}:$s", label = "Sorted your library")
        }
    }
}


/** The third stat tile when a game has achievements: a small ring that fills to your percentage. Tap for the Achievements tab. */
@Composable
internal fun AchRingStat(got: Int, total: Int, modifier: Modifier, onClick: (() -> Unit)? = null) {
    val p = LocalPalette.current
    val frac = got.toFloat() / total
    // Calm visuals: the ring is simply full to where you are, like the big one on the Achievements tab.
    val calm = com.emotionalleaves.gamelibrary.ui.LocalCalm.current
    val grow = remember { androidx.compose.animation.core.Animatable(if (calm) frac else 0f) }
    LaunchedEffect(frac) { if (calm) grow.snapTo(frac) else grow.animateTo(frac, androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(p.cardHi, p.card)))
        .border(1.dp, p.line.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
        .then(if (onClick != null) Modifier.semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable(onClick) else Modifier).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
            val sw = 3.dp.toPx()
            drawArc(p.text.copy(alpha = 0.12f), 0f, 360f, false, topLeft = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2),
                size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw), style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
            drawArc(if (frac >= 1f) GoldFill else p.accent2, -90f, 360f * grow.value, false, topLeft = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2),
                size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
                style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        com.emotionalleaves.gamelibrary.ui.FitText("Achievements", color = Muted, style = MaterialTheme.typography.labelSmall)
        com.emotionalleaves.gamelibrary.ui.FitText(if (frac >= 1f) "100% 🏆" else "${(frac * 100).toInt()}%", color = TextMain, style = MaterialTheme.typography.titleMedium)
    }
}

/** A little timeline of you and this game: when it arrived, when you first played, your biggest stretch, your notes. */
@Composable
internal fun StorySoFar(state: AppState, g: GameView) {
    val moments by rememberIO(g.appid to g.playtime, emptyList<Repo.Moment>()) { state.repo.gameStory(g.appid, g.firstSeen) }
    if (moments.size < 2) return
    val p = LocalPalette.current
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM yyyy") }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("🧭 Your story with it")
        Glass(padding = 14.dp) {
            moments.forEachIndexed { i, m ->
                Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // The thread down the left, with a bead per moment.
                    Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                        if (i < moments.lastIndex) Box(Modifier.padding(top = 26.dp).width(2.dp).fillMaxHeight().background(p.accent2.copy(alpha = 0.3f)))
                        Box(Modifier.size(28.dp).clip(CircleShape).background(p.cardHi), contentAlignment = Alignment.Center) { Text(m.emoji, fontSize = 14.sp) }
                    }
                    Column(Modifier.weight(1f).padding(bottom = if (i < moments.lastIndex) 12.dp else 0.dp)) {
                        Text(fmt.format(Instant.ofEpochSecond(m.at).atZone(ZoneId.systemDefault())), color = Muted, style = MaterialTheme.typography.labelSmall)
                        Text(m.text, color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}


/** "More in this genre", worked out once per library/game rather than on every recomposition. */
@Composable
internal fun similarCache(games: List<GameView>, g: GameView): List<GameView> = remember(games, g.appid, g.group) {
    games.filter { it.group == g.group && it.appid != g.appid && it.root == g.root }.sortedWith(compareBy({ it.playtime == 0 }, { -it.playtime })).take(10)
}
