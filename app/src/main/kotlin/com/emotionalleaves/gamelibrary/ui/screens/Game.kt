package com.emotionalleaves.gamelibrary.ui.screens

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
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

private data class GameExtras(val ug: com.emotionalleaves.gamelibrary.data.Db.UserGame, val details: Repo.Details?, val lastNote: String?,
                              val dlc: List<Repo.Dlc>, val card: Repo.OwnedCard?, val sessions: Int)

@OptIn(ExperimentalLayoutApi::class)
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
    var ach by remember(appid) { mutableStateOf<Repo.AchState?>(null) }
    // What's saved shows at once (the fresh check below can wait on the network, or behind a background check).
    LaunchedEffect(appid) { val saved = withContext(Dispatchers.IO) { runCatching { repo.savedAchievements(appid) }.getOrNull() }; if (ach == null && saved != null) ach = saved }
    // Fetched in the app's scope: leaving the page early can't swallow new achievements or a level-up.
    LaunchedEffect(appid) { state.scope.launch {
        val a = runCatching { repo.achievements(appid) }.getOrNull() ?: Repo.AchState(0, 0, emptyList(), null)
        ach = a
        if (a.unlocked > 0) state.toast("🏅 ${a.unlocked} new achievement${if (a.unlocked > 1) "s" else ""} in ${g?.name ?: "this game"} since last time!")
        a.milestone?.let { m -> if (a.xp > 0) state.celebrations += Celebration.Message("$m% of achievements", "You've reached $m% in ${g?.name ?: "this game"}. Lovely.") }
        state.reward(a.rewards)
    } }
    var artGlow by remember(appid) { mutableStateOf<Color?>(null) }
    var picker by remember { mutableStateOf(false) }
    val length by rememberIO(appid, 0) { repo.lengths()[appid] ?: 0 }
    val reviews by rememberIO(appid, null as com.emotionalleaves.gamelibrary.data.StoreHit?) { repo.storeHit(appid) }
    val media by androidx.compose.runtime.produceState(null as com.emotionalleaves.gamelibrary.data.Media?, appid) { value = repo.media(appid) }
    val autoplayOk = remember { trailerAutoplayOk(state.context) }
    var playTrailer by remember { mutableStateOf(false) }
    val autoplay = autoplayOk || playTrailer

    LaunchedEffect(appid) { if (repo.fillDlcNames(appid)) dlcTick++ }
    if (g == null) { Column { ScreenBar(state, "Game")
        com.emotionalleaves.gamelibrary.ui.EmptyNote("🫥", "This game isn't in your library any more.", Modifier.padding(16.dp), "Back to your library") { state.pop() } }; return }
    val p = LocalPalette.current
    val color = Color(Genres.color(g.group))
    val status = ex?.ug?.status ?: "Backlog"
    val pinned = g.appid in repo.db.intList("up_next")

    fun setStatus(s: String) = setGameStatus(state, g, s)

    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val similar = similarCache(games, g)
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(key = "header") {
            val tilt = com.emotionalleaves.gamelibrary.ui.LocalTilt.current
            // Cinematic scroll: the header drifts at half speed and dims as the page moves over it (read only in the layer).
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).graphicsLayer {
                if (list.firstVisibleItemIndex == 0) {
                    val off = list.firstVisibleItemScrollOffset.toFloat()
                    translationY = off * 0.5f
                    alpha = (1f - off / (size.height.coerceAtLeast(1f))).coerceIn(0f, 1f)
                }
            }.clipToBounds()) {
                // The art floats behind the page and drifts as you tilt the phone.
                KenBurns(Modifier.fillMaxSize().graphicsLayer {
                    translationX = -tilt.value.x * 26.dp.toPx(); translationY = -tilt.value.y * 16.dp.toPx(); scaleX = 1.12f; scaleY = 1.12f
                }) { m -> HeroArt(g, m) { artGlow = it } }
                media?.trailers?.firstOrNull()?.let { tr -> if (autoplay) TrailerLayer(tr.third, Modifier.fillMaxSize()) }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x660D0A22), Color.Transparent, p.bg.copy(alpha = 0.6f), p.bg))))
                // A wash of the game's own colours rising from the bottom of the art.
                val glowC by androidx.compose.animation.animateColorAsState((artGlow ?: Color.Transparent).copy(alpha = if (artGlow != null) 0.35f else 0f), androidx.compose.animation.core.tween(900), label = "wash")
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, glowC))))
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0x88000000)).pressable { state.pop() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = TextMain)
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(Modifier.weight(1f, fill = false).heightIn(min = 40.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x99000000))
                        .semantics { contentDescription = "Group: ${g.group}. Tap to move it" }.pressable { picker = true }.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Dot(color, 8.dp)
                        Text(g.group, color = TextMain, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text("✎", color = Muted)
                    }
                }
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp, vertical = 6.dp)) {
                    com.emotionalleaves.gamelibrary.ui.GameLogo(g.appid, g.name, Modifier.fillMaxWidth(), maxHeight = 96.dp, textStyle = MaterialTheme.typography.headlineLarge)
                    val r = Cards.rarity(g)
                    Text("${"★".repeat(r.stars)} ${r.label} card${if (ex?.card != null) " · in your binder" else ""}", color = Color(r.color), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        item(key = "main") {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ex?.lastNote?.let { n -> Glass(Modifier.fillMaxWidth(), padding = 14.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Text("📌"); Text("Last time: $n", color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f)) }
                } }
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Stat("Played", if (g.playtime > 0) Logic.fmtHours(g.playtime) else "Not yet", Modifier.weight(1f))
                    Stat("Last played", if (g.lastPlayed > 0) DateTimeFormatter.ofPattern(if (Instant.ofEpochSecond(g.lastPlayed).atZone(ZoneId.systemDefault()).year == java.time.LocalDate.now().year) "d MMM" else "MMM yyyy").format(Instant.ofEpochSecond(g.lastPlayed).atZone(ZoneId.systemDefault())) else "—", Modifier.weight(1f))
                    val a = ach
                    if (a != null && a.total > 0) AchRingStat(a.achieved, a.total, Modifier.weight(1f))
                    else if (g.recent > 0) Stat("2 weeks", Logic.fmtHours(g.recent), Modifier.weight(1f)) else Stat("Sessions", "${ex?.sessions ?: 0}", Modifier.weight(1f))
                }
                reviews?.takeIf { it.reviews > 0 }?.let { h ->
                    Text("👍 ${h.reviewPct}% positive across ${"%,d".format(h.reviews)} Steam reviews", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                Logic.feelHints[appid]?.takeIf { it >= 0.5f }?.let { Text("🙂 You usually feel better after playing this", color = Muted, style = MaterialTheme.typography.bodySmall) }
                if (length > 0) Text("⏱️ Most players spend about ${Logic.fmtHours(length)} in it" +
                    when { g.playtime <= 0 -> ""; g.playtime < length -> " · you're ${g.playtime * 100 / length}% of the way"
                        g.playtime < length * 2 -> " · you've gone past that"; else -> " · you've played ${"%.0f".format(g.playtime.toFloat() / length)}× that 💜" },
                    color = Muted, style = MaterialTheme.typography.bodySmall)
                PrimaryButton("Play for ${repo.db.int("session_minutes", DURATION_DEFAULT)} minutes", Modifier.fillMaxWidth(), Icons.Rounded.PlayArrow) { state.push(Screen.Play(null, appid)) }
                val onGfn = appid in state.gfn; val onBoost = appid in state.boost
                if (onGfn || onBoost) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (onGfn) SoftButton("☁️ GeForce NOW", Modifier.weight(1f)) { state.openUrl(com.emotionalleaves.gamelibrary.data.CloudParse.gfnPlayUrl(state.gfn[appid] ?: 0)) }
                    if (onBoost) SoftButton("☁️ Boosteroid", Modifier.weight(1f)) { state.openUrl(com.emotionalleaves.gamelibrary.data.CloudParse.BOOSTEROID_URL) }
                }
                var colls by remember { mutableStateOf(false) }
                if (colls) CollectionsDialog(state, appid) { colls = false }
                // Everything else in one calm row of round buttons, so Play stays the one big thing.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val w = Modifier.weight(1f)
                    ActionIcon(Icons.Rounded.SportsEsports, "Steam", w) { state.launchGame(appid) }
                    ActionIcon(Icons.Rounded.Storefront, "Store", w) { state.openUrl(SteamUrls.store(appid)) }
                    ActionIcon(null, "Collection", w, emoji = "📁") { colls = true }
                    ActionIcon(if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin, if (pinned) "Pinned" else "Up next", w, on = pinned) {
                        val lst = repo.db.intList("up_next").toMutableList()
                        if (appid in lst) { lst.remove(appid); state.toast("Unpinned from Up next.") } else { lst.add(0, appid); state.toast("Pinned to Up next. It'll be your pick on Today.") }
                        // Saved off the main thread; the bump afterwards refreshes the page (as before).
                        val keep = lst.take(UP_NEXT_MAX)
                        state.scope.launch(Dispatchers.IO) { repo.db.setInts("up_next", keep); repo.bump() }
                    }
                }
                var artPreview by remember { mutableStateOf(false) }
                var invite by remember { mutableStateOf(false) }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                    Text("🎨 Theme from this game", color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable { artPreview = true }.padding(horizontal = 10.dp, vertical = 14.dp))
                    Text("💌 Invite someone", color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable { invite = true }.padding(horizontal = 10.dp, vertical = 14.dp))
                }
                if (invite) InviteDialog(state, g, null) { invite = false }
                if (artPreview) com.emotionalleaves.gamelibrary.ui.ArtThemePreview(state, g) { artPreview = false }
            }
        }
        item(key = "status") {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Where is it for you?") { Text("Finished = +100 XP", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Logic.STATUSES.forEach { s -> Chip(s, s == status) { if (s != status) setStatus(s) } }
                }
                SectionTitle("How did it feel?")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Logic.MOOD_FACES.forEachIndexed { i, f ->
                        val on = ex?.ug?.feel == i + 1
                        Text(f, fontSize = 30.sp, modifier = Modifier.clip(CircleShape).background(if (on) p.accent.copy(alpha = 0.35f) else Color.Transparent)
                            .semantics { contentDescription = "Felt ${MOOD_WORDS[i]}"; selected = on }.pressable {
                                state.scope.launch {
                                    withContext(Dispatchers.IO) { repo.db.updateUserGame(appid, feel = if (on) null else i + 1, feelSet = true) }
                                    state.record("organize", appid, "feel:$appid", label = "Rated how a game felt")
                                }
                            }.padding(8.dp))
                    }
                }
            }
        }
        item(key = "card") {
            val card = ex?.card
            Glass(Modifier.padding(horizontal = 16.dp), padding = 12.dp, onClick = { state.go(2) }) {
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
        media?.shots?.takeIf { it.isNotEmpty() }?.let { shots -> item(key = "shots") {
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Screenshots", Modifier.padding(horizontal = 16.dp)) {
                    media?.trailers?.firstOrNull()?.let { tr -> if (!autoplay) Text("▶ Watch trailer", color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.pressable { playTrailer = true }) }
                }
                ScreenshotStrip(shots, Modifier.padding(horizontal = 16.dp))
            }
        } }
        item(key = "ach") { Achievements(ach, Modifier.padding(horizontal = 16.dp), state, appid) }
        item(key = "monthly") { MonthlyPlay(state, appid) }
        item(key = "story") { StorySoFar(state, g) }
        item(key = "news") { GameNews(state, appid, Modifier.padding(horizontal = 16.dp)) }
        // Keyed sections: one that appears late (screenshots, DLC) no longer shifts the ones below onto another's state
        // (it used to rebuild them, and could reset the notes you were typing).
        item(key = "notes") { Notes(state, appid, ex?.ug?.notes, Modifier.padding(horizontal = 16.dp)) }
        ex?.details?.description?.takeIf { it.isNotBlank() }?.let { d -> item(key = "desc") { Text(d, color = Muted, modifier = Modifier.padding(horizontal = 16.dp)) } }
        if (similar.isNotEmpty()) item(key = "similar") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("More ${g.group} in your library", Modifier.padding(horizontal = 16.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(similar, key = { it.appid }) { CoverTile(state, it, 100.dp) }
                }
            }
        }
        ex?.dlc?.takeIf { it.isNotEmpty() }?.let { dlc -> item(key = "dlc") { DlcSection(state, dlc, Modifier.padding(horizontal = 16.dp)) } }
        item(key = "friends") { FriendsWhoOwn(state, appid) }
        item(key = "store") { SimilarOnStore(state, appid) }
    }
    if (picker) GroupPicker(g, { picker = false }) { choice ->
        picker = false
        state.scope.launch {
            val before = withContext(Dispatchers.IO) { repo.db.updateUserGame(appid, groupOverride = choice) }
            repo.reload()
            state.toast("Moved to ${choice ?: "its automatic group"}.") {
                state.scope.launch { withContext(Dispatchers.IO) { repo.db.updateUserGame(appid, groupOverride = before.groupOverride) }; repo.reload() }
            }
        }
    }
}

@Composable
private fun Stat(k: String, v: String, modifier: Modifier) {
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(LocalPalette.current.card).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
        com.emotionalleaves.gamelibrary.ui.FitText(k, color = Muted, style = MaterialTheme.typography.labelSmall)
        com.emotionalleaves.gamelibrary.ui.FitText(v, color = TextMain, style = MaterialTheme.typography.titleMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Achievements(ach: Repo.AchState?, modifier: Modifier, state: AppState, appid: Int) {
    var tick by remember { mutableStateOf(0) }
    val target by rememberIO(tick to appid, null as Repo.AchTarget?) { state.repo.target() }
    fun isT(a: com.emotionalleaves.gamelibrary.data.Achievement) = target?.let { it.appid == appid && it.api == a.api } == true
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Achievements")
        when {
            // Roughly the height of what's coming, so the page doesn't jump when it arrives.
            ach == null -> { com.emotionalleaves.gamelibrary.ui.Placeholder(14.dp, radius = 7.dp); com.emotionalleaves.gamelibrary.ui.Placeholder(46.dp, Modifier.fillMaxWidth(0.7f), radius = 10.dp) }
            ach.total == 0 -> Text("No achievements to show for this one. Just play it your way.", color = Muted, style = MaterialTheme.typography.bodyMedium)
            else -> {
                val pct = ach.achieved.toFloat() / ach.total
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    XpBar(pct, Modifier.weight(1f)); Text("${(pct * 100).toInt()}%", color = TextMain, style = MaterialTheme.typography.titleMedium)
                }
                Text("${ach.achieved} of ${ach.total} unlocked", color = Muted, style = MaterialTheme.typography.bodySmall)
                // Recently unlocked first, then a few still to get (dimmed). Worked out once per list, not on every tap.
                val got = remember(ach.items) { ach.items.filter { it.achieved }.sortedByDescending { it.at }.take(10) }
                val todo = remember(ach.items) { ach.items.filter { !it.achieved }.take(5) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (got + todo).filter { it.icon.isNotEmpty() }.forEach { a ->
                        AsyncImage(a.icon, a.name, Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).alpha(if (a.achieved) 1f else 0.35f), contentScale = ContentScale.Crop)
                    }
                }
                // The easiest ones you haven't got yet: most players have them, so they're a good next step.
                val easiest = remember(ach.items) { ach.items.filter { !it.achieved && it.pct >= 0f }.sortedByDescending { it.pct }.take(3) }
                if (easiest.isNotEmpty()) {
                    Text("Easiest next", color = TextMain, style = MaterialTheme.typography.titleSmall)
                    easiest.forEach { a -> AchRow(a, state, appid, isT(a)) { tick++ } }
                    Text("Tap one to make it your 🎯 target.", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                var all by remember { mutableStateOf(false) }
                Text("See all ${ach.total} ›", color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable { all = true }.padding(vertical = 12.dp, horizontal = 4.dp))
                if (all) Dialog({ all = false }) {
                    Column(Modifier.clip(RoundedCornerShape(24.dp)).background(LocalPalette.current.surface).padding(16.dp).heightIn(max = 600.dp)) {
                        Text("Achievements · ${ach.achieved}/${ach.total}", style = MaterialTheme.typography.titleLarge, color = TextMain)
                        Spacer(Modifier.height(8.dp))
                        val sorted = remember(ach.items) { ach.items.sortedWith(compareBy({ !it.achieved }, { -it.at }, { -it.pct })) }
                        // Takes what's left, so "Done" always stays on screen.
                        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(sorted) { a -> AchRow(a, state, appid, isT(a)) { tick++ } }
                        }
                        Spacer(Modifier.height(8.dp))
                        SoftButton("Done", Modifier.fillMaxWidth()) { all = false }
                    }
                }
            }
        }
    }
}

@Composable
private fun Notes(state: AppState, appid: Int, initial: String?, modifier: Modifier) {
    if (initial == null) return
    var text by remember(appid) { mutableStateOf(initial) }
    LaunchedEffect(text) {
        if (text == initial) return@LaunchedEffect
        delay(600)
        withContext(Dispatchers.IO) { state.repo.db.updateUserGame(appid, notes = text) }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Notes")
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 90.dp), placeholder = { Text("Notes for future you", color = Muted) },
            shape = RoundedCornerShape(16.dp), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain,
                focusedContainerColor = LocalPalette.current.card, unfocusedContainerColor = LocalPalette.current.card))
    }
}

@Composable
private fun DlcSection(state: AppState, dlc: List<Repo.Dlc>, modifier: Modifier) {
    val connected = dlc.any { it.owned != null }
    val owned = dlc.count { it.owned == true }
    var all by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(if (connected) "DLC · you own $owned of ${dlc.size}" else "DLC (${dlc.size})")
        if (!connected) Glass(padding = 12.dp, onClick = { state.go(4) }) {
            Text("See which DLC you own: connect the Steam store in Settings.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        if (connected && owned > 0) XpBar(owned.toFloat() / dlc.size)
        val shown = if (all) dlc else dlc.take(8)
        shown.forEach { d ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(LocalPalette.current.card).pressable { state.openUrl(SteamUrls.store(d.appid)) }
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
private fun GroupPicker(g: GameView, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val p = LocalPalette.current
    Dialog(onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(p.surface).padding(16.dp).heightIn(max = 520.dp)) {
            Text("Move ${g.name} to…", style = MaterialTheme.typography.titleLarge, color = TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            LazyColumn {
                item { PickRow("Automatic", null) { onPick(null) } }
                items(Genres.GROUP_NAMES) { n -> PickRow(n, Color(Genres.color(n))) { onPick(n) } }
                items(Genres.ROOTS.drop(1)) { r -> PickRow(r, Color(Genres.color(r))) { onPick(r) } }
            }
        }
    }
}

@Composable
private fun PickRow(label: String, color: Color?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onClick).padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (color != null) Dot(color) else Spacer(Modifier.width(10.dp))
        Text(label, color = TextMain)
    }
}

@Composable
private fun AchRow(a: com.emotionalleaves.gamelibrary.data.Achievement, state: AppState? = null, appid: Int = 0, isTarget: Boolean = false, onTarget: () -> Unit = {}) {
    // Tap one you haven't got to make it your target (shown on Today, with a bonus when you earn it).
    Row(Modifier.then(if (state != null && !a.achieved && a.api.isNotEmpty()) Modifier.pressable {
        state.scope.launch {
            val on = withContext(Dispatchers.IO) { state.repo.toggleTarget(appid, a) }; onTarget()
            state.toast(if (on) "🎯 Target set: ${a.name}. It's on Today, with +$TARGET_XP XP and a pack when you get it." else "Target cleared.")
        }
    } else Modifier).then(if (isTarget) Modifier.clip(RoundedCornerShape(10.dp)).background(Gold.copy(alpha = 0.14f)) else Modifier).padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AsyncImage(a.icon, a.name, Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).alpha(if (a.achieved) 1f else 0.5f), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f)) {
            Text(a.name, color = if (a.achieved) TextMain else Muted, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (a.desc.isNotEmpty()) Text(a.desc, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (isTarget) Text("🎯", fontSize = 18.sp)
        if (a.pct >= 0f) Text(if (a.pct < 5f) "💎 ${"%.1f".format(a.pct)}%" else "${a.pct.toInt()}%", color = if (a.pct < 5f) Gold else Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/** A small bar chart of hours per month, once there's something to show. */
@Composable
private fun MonthlyPlay(state: AppState, appid: Int) {
    val months by rememberIO(appid, emptyList<Pair<java.time.YearMonth, Int>>()) { state.repo.gameMonthly(appid) }
    if (months.none { it.second > 0 }) return
    val p = LocalPalette.current
    val max = months.maxOf { it.second }.coerceAtLeast(1)
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("📈 Your last 6 months")
        Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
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
private fun FriendsWhoOwn(state: AppState, appid: Int) {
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
private fun SimilarOnStore(state: AppState, appid: Int) {
    val hits by androidx.compose.runtime.produceState(emptyList<com.emotionalleaves.gamelibrary.data.StoreHit>(), appid) { value = state.repo.similarOnStore(appid) }
    if (hits.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("🛒 More like this on Steam", Modifier.padding(horizontal = 16.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(hits, key = { it.appid }) { h ->
                Column(Modifier.width(160.dp).pressable { state.openUrl(SteamUrls.store(h.appid)) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box {
                        com.emotionalleaves.gamelibrary.ui.Cover(h.appid, h.name, Modifier.fillMaxWidth().aspectRatio(460f / 215f), wide = true, radius = 10.dp)
                        if (h.discount > 0) Text("-${h.discount}%", color = Color(0xFF1A1033), style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(6.dp)).background(Green).padding(horizontal = 6.dp, vertical = 1.dp))
                        CloudBadges(state, h.appid, Modifier.align(Alignment.BottomStart).padding(4.dp))
                    }
                    Text(h.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${h.priceText.ifEmpty { "—" }} · 👍 ${h.reviewPct}%", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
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
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable {
                    state.scope.launch { withContext(Dispatchers.IO) { state.repo.toggleInCollection(n, appid) }; tick++ }
                }.padding(vertical = 8.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (inIt) "☑" else "☐", color = if (inIt) LocalPalette.current.accent2 else Muted, style = MaterialTheme.typography.titleMedium)
                    Text("  $n", color = TextMain, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${ids.size}", color = Muted, style = MaterialTheme.typography.labelSmall)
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
            androidx.compose.material3.OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("New collection…") },
                shape = RoundedCornerShape(14.dp), colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain))
            com.emotionalleaves.gamelibrary.ui.ButtonPair({ m -> SoftButton("Done", m) { onClose() } }, { m ->
                PrimaryButton("Create & add", m, enabled = name.isNotBlank()) {
                    val n = name.trim().take(40); name = ""
                    state.scope.launch { withContext(Dispatchers.IO) { state.repo.createCollection(n, appid) }; tick++; state.toast("Added to $n.") }
                }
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


@Composable
private fun ActionIcon(icon: androidx.compose.ui.graphics.vector.ImageVector?, label: String, modifier: Modifier = Modifier, on: Boolean = false, emoji: String? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(16.dp)).semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable(onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(if (on) p.accent.copy(alpha = 0.45f) else p.cardHi), contentAlignment = Alignment.Center) {
            if (icon != null) Icon(icon, null, tint = if (on) TextMain else p.accent2, modifier = Modifier.size(24.dp)) else Text(emoji ?: "", fontSize = 22.sp)
        }
        com.emotionalleaves.gamelibrary.ui.FitText(label, color = if (on) TextMain else Muted, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** The third stat tile when a game has achievements: a small ring that fills to your percentage. */
@Composable
private fun AchRingStat(got: Int, total: Int, modifier: Modifier) {
    val p = LocalPalette.current
    val frac = got.toFloat() / total
    val grow = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(frac) { grow.animateTo(frac, androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    Row(modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(p.card).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.foundation.Canvas(Modifier.size(30.dp)) {
            val sw = 4.dp.toPx()
            drawArc(Color.White.copy(alpha = 0.12f), 0f, 360f, false, topLeft = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2),
                size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw), style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
            drawArc(if (frac >= 1f) Gold else p.accent2, -90f, 360f * grow.value, false, topLeft = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2),
                size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
                style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        Column {
            com.emotionalleaves.gamelibrary.ui.FitText("Achievements", color = Muted, style = MaterialTheme.typography.labelSmall)
            com.emotionalleaves.gamelibrary.ui.FitText(if (frac >= 1f) "100% 🏆" else "${(frac * 100).toInt()}%", color = TextMain, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** A little timeline of you and this game: when it arrived, when you first played, your biggest stretch, your notes. */
@Composable
private fun StorySoFar(state: AppState, g: GameView) {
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
private fun similarCache(games: List<GameView>, g: GameView): List<GameView> = remember(games, g.appid, g.group) {
    games.filter { it.group == g.group && it.appid != g.appid && it.root == g.root }.sortedWith(compareBy({ it.playtime == 0 }, { -it.playtime })).take(10)
}
