package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.SoftButton
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.MapLayout
import com.emotionalleaves.gamelibrary.domain.Setup
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Avatar
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Dot
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.coverSource
import com.emotionalleaves.gamelibrary.ui.motionItem
import com.emotionalleaves.gamelibrary.ui.openGame
import com.emotionalleaves.gamelibrary.ui.holoFoil
import kotlinx.coroutines.launch

private val STATUS_DOT = mapOf("Playing" to Color(0xFF22D3EE), "Finished" to GoldFill, "Dropped" to Color(0xFF94A3B8), "Not for me" to Color(0xFF64748B))

/** A cover with its name underneath, the building block of every grid and shelf. */
@Composable
fun CoverTile(state: AppState, g: GameView, width: Dp = 112.dp, modifier: Modifier = Modifier) {
    // Tap opens the game; long-press for quick actions (play, pin, collections, status), shown by the app (not this tile,
    // which may move or vanish while the menu is open).
    // Its cover flies into the game's page (from this shelf's copy, when the game is on several).
    val slot = com.emotionalleaves.gamelibrary.ui.LocalCoverSlot.current
    Column(modifier.width(width).pressable(onLongClick = { state.quickGame = g }) { state.openGame(g.appid, slot) }, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box {
            Cover(g.appid, g.name, Modifier.fillMaxWidth().aspectRatio(2f / 3f).coverSource(g.appid, 14.dp, slot).clip(RoundedCornerShape(14.dp)), radius = 14.dp)
            STATUS_DOT[g.status]?.let { c -> Box(Modifier.padding(6.dp).align(Alignment.TopEnd)) { Dot(c, 10.dp) } }
            val barLen = Logic.lengthHints[g.appid] ?: 0
            val hasBar = barLen > 0 && g.playtime > 0 && g.status != "Finished"
            CloudBadges(state, g.appid, Modifier.align(Alignment.BottomStart).padding(start = 5.dp, end = 5.dp, top = 5.dp, bottom = if (hasBar) 14.dp else 5.dp))
            if (g.playtime == 0) Text("NEW", color = Color(0xFF1A1033), fontSize = 9.sp, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF34D399)).padding(horizontal = 5.dp, vertical = 1.dp))
            // How far through a typical playthrough you are (when we know how long most players take).
            if (hasBar) {
                val f = (g.playtime.toFloat() / barLen).coerceIn(0.04f, 1f)
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x66000000))) {
                    Box(Modifier.fillMaxWidth(f).height(4.dp).background(if (f >= 1f) Gold else LocalPalette.current.accent2))
                }
            }
        }
        Text(g.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (g.playtime > 0) Logic.fmtHours(g.playtime) else "Not started", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
fun SearchField(query: String, placeholder: String, onChange: (String) -> Unit) {
    val p = LocalPalette.current
    OutlinedTextField(query, onChange, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(placeholder, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Muted) },
        trailingIcon = { if (query.isNotEmpty()) com.emotionalleaves.gamelibrary.ui.IconTap("Clear search", onClick = { onChange("") }) { Icon(Icons.Rounded.Close, null, tint = Muted) } },
        shape = RoundedCornerShape(28.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedContainerColor = p.card,
            unfocusedContainerColor = p.card, unfocusedBorderColor = p.line, focusedBorderColor = p.accent, cursorColor = p.accent2))
}

@Composable
fun LibraryScreen(state: AppState) {
    val allGames by state.repo.games.collectAsState()
    // Cloud mode shows only games that stream on the chosen service; a play setup (sofa, phone, together) only games that suit it.
    val games = remember(allGames, state.cloudMode, state.gfn, state.boost, state.playSetup) { state.setupFilter(state.cloudFilter(allGames)) }
    var query by rememberSaveable { mutableStateOf("") }
    // Searched off the main thread (big libraries made typing stutter), with each game's searchable text prepared once
    // per library (built on first search, off the main thread) instead of on every keystroke.
    val index = remember(games) { lazy { LibrarySearch(games) } }
    val searched by rememberIO(games to query, "" to emptyList<GameView>()) { query to (if (query.isBlank()) emptyList() else index.value.search(query, 120)) }
    val searchDone = searched.first == query
    val searchHits = if (searchDone) searched.second else emptyList()
    var view by rememberSaveable { mutableStateOf(state.repo.db.str("library_view", "shelf").ifEmpty { "shelf" }) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val hi = LocalPalette.current.cardHi
            val spin = Brush.linearGradient(listOf(LocalPalette.current.accent, LocalPalette.current.accent2))
            com.emotionalleaves.gamelibrary.ui.TitleWithControls({ m ->
                Column(m) {
                    com.emotionalleaves.gamelibrary.ui.FitText("Library", style = MaterialTheme.typography.headlineLarge, color = TextMain)
                    val filtered = state.cloudMode.isNotEmpty() || state.playSetup.isNotEmpty()
                    Text(if (!filtered) "${games.size} games · ${games.count { it.playtime > 0 }} played"
                        else "${games.size} of ${allGames.size}" + (if (state.cloudMode.isEmpty()) "" else " on ${com.emotionalleaves.gamelibrary.data.CloudParse.MODES[state.cloudMode]}") +
                            (if (state.playSetup.isEmpty()) "" else " · ${Setup.mode(state.playSetup).pill}"),
                        color = if (!filtered) Muted else LocalPalette.current.accent2, style = MaterialTheme.typography.bodySmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }, stackBelow = 370.dp) {
                // Each round button says what it opens (they're only pictures). One row with its own gaps, so when the
                // buttons move under the title on a narrow phone they still fit (spacers doubled the gaps there and
                // pushed the wheel off the edge). Light: a hairline ring, as pale circles on a pale page all but vanished.
                val ring = if (LocalPalette.current.light) Modifier.border(1.dp, LocalPalette.current.line.copy(alpha = 0.6f), CircleShape) else Modifier
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchEverythingButton(state, Modifier.background(hi, CircleShape).then(ring))
                    HeaderButton(feature("discover").name, "🛒", Modifier.background(hi, CircleShape).then(ring)) { state.push(Screen.Discover) }
                    HeaderButton(feature("world").name, "🗺️", Modifier.background(hi, CircleShape).then(ring)) { state.push(Screen.World) }
                    HeaderButton(feature("showdown").name, "⚔️", Modifier.background(hi, CircleShape).then(ring)) { state.push(Screen.Showdown) }
                    HeaderButton(feature("wheel").name, "🎲", Modifier.background(spin, CircleShape)) { state.push(Screen.Play(null, null)) }
                }
            }
            SearchField(query, "Go to a game… or a feature") { query = it }
            // Features match too, so everything in the app is one search away ("sky", "duel", "packs"…).
            val feats = remember(query) { if (query.isBlank()) emptyList() else FEATURES.filter { f -> f.matches(query) } }
            if (query.isNotBlank()) Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                feats.forEach { f -> Chip("${f.emoji} ${f.name} ›", true) { query = ""; f.open(state) } }
                Chip("🔎 Notes, achievements & more ›", false) { state.push(Screen.Search(query)) }
            }
            if (query.isBlank()) Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("shelf" to "Shelf", "cases" to "Cases", "map" to "Map", "all" to "Grid").forEach { (k, v) ->
                    Chip(v, view == k) { view = k; state.scope.launch(kotlinx.coroutines.Dispatchers.IO) { state.repo.db.set("library_view", k) } }
                }
            }
            CloudModeChips(state) { SetupFilterChip(state) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
            when {
                query.isNotBlank() -> if (searchDone) GameGrid(state, searchHits, "Nothing called \"$query\". Try fewer letters.", onEmpty = "Clear search" to { query = "" })
                    else GameGrid(state, searchHits, "Searching…", emptyEmoji = null)
                // A play setup that nothing suits (yet): one kind line, one way out.
                games.isEmpty() && state.playSetup.isNotEmpty() && allGames.isNotEmpty() && (state.cloudMode.isEmpty() || state.cloudLoaded) ->
                    com.emotionalleaves.gamelibrary.ui.EmptyNote(Setup.mode(state.playSetup).emoji, Setup.mode(state.playSetup).empty, Modifier.padding(16.dp), "Show everything") { state.setSetup("") }
                // The cloud lists are read just after launch; until then there's nothing to say yet.
                games.isEmpty() && state.cloudMode.isNotEmpty() -> if (state.cloudLoaded) com.emotionalleaves.gamelibrary.ui.EmptyNote("☁️",
                    "None of your games are on that service's list yet (lists refresh weekly).", Modifier.padding(16.dp), "Show all games") { state.setCloud("") }
                games.isEmpty() -> com.emotionalleaves.gamelibrary.ui.EmptyNote("🎮", "Your games will show up here after the first sync. Pull down on Today to sync now.",
                    Modifier.padding(16.dp), "Go to Today") { state.go(0) }
                view == "map" -> MapView(state, games)
                view == "cases" -> CasesView(state, games)
                view == "all" -> GameGrid(state, remember(games) { sortGamesFast(games, "name") }, "")
                else -> Shelf(state, games)
            }
        }
    }
}

/**
 * "How are you playing?" in the Library's filters: one chip showing the setup, a short menu to change it.
 * The same choice as Today's (one remembered setting).
 */
@Composable
internal fun SetupFilterChip(state: AppState) {
    var open by remember { mutableStateOf(false) }
    val m = Setup.mode(state.playSetup)
    Box {
        Chip(if (m.key.isEmpty()) "🎮 Any setup ▾" else "${m.pill} ▾", m.key.isNotEmpty()) { open = true }
        androidx.compose.material3.DropdownMenu(open, { open = false }, containerColor = LocalPalette.current.surface) {
            Text("How are you playing?", color = Muted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            Setup.MODES.forEach { s ->
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Column {
                            Text("${s.emoji} ${s.label}", color = if (s.key == m.key) LocalPalette.current.accent2 else TextMain)
                            if (s.key == Setup.PHONE) Text(s.hint, color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    onClick = { open = false; state.setSetup(s.key) })
            }
        }
    }
}

@Composable
fun GameGrid(state: AppState, games: List<GameView>, empty: String, emptyEmoji: String? = "🔍", onEmpty: Pair<String, () -> Unit>? = null,
             header: (@Composable () -> Unit)? = null) {
    val entrance = com.emotionalleaves.gamelibrary.ui.rememberEntrance()
    LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
        // Nothing to show: a friendly card (or just a quiet line while it's still looking).
        if (games.isEmpty() && empty.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            if (emptyEmoji == null) Text(empty, color = Muted, modifier = Modifier.padding(vertical = 20.dp))
            else com.emotionalleaves.gamelibrary.ui.EmptyNote(emptyEmoji, empty, Modifier.padding(top = 4.dp), onEmpty?.first, onEmpty?.second)
        }
        items(games, key = { it.appid }) { g -> CoverTile(state, g, Dp.Unspecified, motionItem(entrance, g.appid).fillMaxWidth()) }
    }
}

// ------------------------------------------------------------------ shelf
@Composable
private fun Shelf(state: AppState, games: List<GameView>) {
    val version0 by state.repo.version.collectAsState()
    val pinned by rememberIO(version0 to games, emptyList<GameView>()) { state.repo.db.intList("up_next").mapNotNull { a -> games.firstOrNull { it.appid == a } } }
    val playing = remember(games) { games.filter { it.status == "Playing" || (it.recent > 0 && it.status == null) }.sortedByDescending { it.lastPlayed }.take(12) }
    // Shuffled the same way all day, so the row doesn't reshuffle every time the library refreshes.
    val fresh = remember(games) { games.filter { it.playtime == 0 && Logic.eligible(it) }.shuffled(kotlin.random.Random(java.time.LocalDate.now().toEpochDay())).take(12) }
    val tree by rememberIO(games, emptyList<Pair<String, List<Pair<String, List<GameView>>>>>()) {
        MapLayout.tree(games).map { (root, groups) -> root to groups.map { (g, items) -> g to items.sortedWith(compareBy({ -it.playtime }, { it.name })) } }
    }
    val byId = remember(games) { games.associateBy { it.appid } }
    val version by state.repo.version.collectAsState()
    val nearly by rememberIO(version, emptyList<Triple<GameView, Int, Int>>()) { state.repo.nearlyThere() }
    val collections by rememberIO(version, LinkedHashMap<String, List<Int>>()) { state.repo.collections() }
    // ✨ Smart collections, filled from their rules (off the main thread, from the games shown here).
    val (smart, smartGames) = rememberSmart(state, games)
    // Games that arrived in the last 30 days (bought, gifted, claimed free). Not shown on the very first sync, when everything is "new".
    val newlyAdded = remember(games) {
        val now = com.emotionalleaves.gamelibrary.data.ProgressStore.now()
        val oldest = games.minOfOrNull { it.firstSeen } ?: now
        games.filter { it.firstSeen > oldest + 86400 && now - it.firstSeen < 30 * 86400 && Logic.eligible(it) }.sortedByDescending { it.firstSeen }.take(20)
    }
    // Games most people finish in an evening or two, that you haven't spent that long on yet.
    val shortOnes by rememberIO(version to games.size, emptyList<GameView>()) {
        val len = state.repo.lengths()
        games.filter { Logic.eligible(it) && (len[it.appid] ?: 0) in 1..Logic.SHORT_MINUTES && it.playtime < (len[it.appid] ?: 0) }
            .sortedBy { len[it.appid] }.take(20)
    }
    val closeOnes by rememberIO(version to games.size, emptyList<GameView>()) {
        val len = state.repo.lengths()
        games.filter { g -> val l = len[g.appid] ?: 0; Logic.eligible(g) && g.status != "Finished" && l >= 120 && g.playtime in (l * 7 / 10) until l }
            .sortedByDescending { it.playtime * 100 / (len[it.appid] ?: 1) }.take(20)
    }
    // Every item has a stable key (shelves that load a moment later, like Up next, don't shift the others onto the wrong
    // composition and scroll position) and a content type, so rows recycle into rows and headers into headers.
    val entrance = com.emotionalleaves.gamelibrary.ui.rememberEntrance()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (playing.isNotEmpty()) item(key = "playing", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "playing"), state, "▶ Continue", null, playing) }
        if (pinned.isNotEmpty()) item(key = "pinned", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "pinned"), state, "📌 Up next", null, pinned) }
        if (newlyAdded.isNotEmpty()) item(key = "new", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "new"), state, "🆕 New in your library", null, newlyAdded) }
        // Your own collections, in the order you made them.
        collections.forEach { (name, ids) ->
            val list = ids.mapNotNull { byId[it] }
            if (list.isNotEmpty()) item(key = "coll:$name", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "coll:$name"), state, "📁 $name", null, list, spin = "coll:$name") }
        }
        smart.forEach { sc ->
            val list = smartGames[sc.id].orEmpty()
            if (list.isNotEmpty()) item(key = "smart:${sc.id}", contentType = SHELF_ROW) {
                ShelfRow(motionItem(entrance, "smart:${sc.id}"), state, sc.title, Screen.SmartCollection(sc.id), list.take(20), list.size, spin = "smart:${sc.id}", smart = true)
            }
        }
        item(key = "smartEntry", contentType = "smartEntry") {
            Row(motionItem(entrance, "smartEntry").fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(14.dp))
                .semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable { state.push(Screen.SmartCollections) }
                .heightIn(min = 44.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(feature("smart").title, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(if (smart.isEmpty()) "Shelves that fill themselves" else "${smart.size} · add or change", color = Muted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("›", color = Muted, style = MaterialTheme.typography.titleLarge)
            }
        }
        if (nearly.isNotEmpty()) item(key = "nearly", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "nearly"), state, "🏅 Almost 100% achievements", null, nearly.map { it.first }) }
        if (fresh.isNotEmpty()) item(key = "triage", contentType = "triage") {
            Glass(motionItem(entrance, "triage").padding(horizontal = 16.dp), padding = 14.dp, onClick = { state.push(Screen.Triage) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("🃏", fontSize = 26.sp)
                    Column(Modifier.weight(1f)) {
                        Text("Sort your backlog by swiping", style = MaterialTheme.typography.titleSmall, color = TextMain)
                        Text("10 quick cards: want it, not for me, or later.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (fresh.isNotEmpty()) item(key = "fresh", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "fresh"), state, "✨ Never tried · +40 XP each", null, fresh) }
        if (closeOnes.isNotEmpty()) item(key = "close", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "close"), state, "🏁 Near the finish · 70%+ of a typical playthrough", null, closeOnes) }
        if (shortOnes.isNotEmpty()) item(key = "short", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "short"), state, "⏱️ Short & sweet · under 5 h for most players", null, shortOnes) }
        tree.forEach { (root, groups) ->
            item(key = "root:$root", contentType = "root") {
                Row(motionItem(entrance, "root:$root").padding(horizontal = 16.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dot(Color(Genres.color(root)), 12.dp)
                    Text(root, style = MaterialTheme.typography.titleLarge, color = TextMain, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${groups.sumOf { it.second.size }}", color = Muted, maxLines = 1)
                }
            }
            groups.forEach { (group, items) ->
                item(key = "g:$root:$group", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "g:$root:$group"), state, group, Screen.Group(root, group), items.take(20), items.size, Color(Genres.color(group))) }
            }
        }
    }
}

@Composable
private fun ShelfRow(modifier: Modifier, state: AppState, title: String, more: Screen?, games: List<GameView>, total: Int = games.size, color: Color? = null,
                     spin: String? = null, smart: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 32.dp).then(if (more != null) Modifier.pressable { state.push(more) } else Modifier),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (color != null) Dot(color)
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextMain, modifier = Modifier.weight(1f, fill = !smart), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (smart) SmartBadge(compact = true)
            }
            if (more != null) Text("$total  ›", color = Muted, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            // Let the wheel choose from just this shelf.
            if (spin != null && games.size >= 2) Text("🎡 Spin", color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).semantics { role = androidx.compose.ui.semantics.Role.Button }
                    .pressable { state.push(Screen.Play(spin, null)) }.padding(horizontal = 8.dp, vertical = 10.dp))
        }
        androidx.compose.runtime.CompositionLocalProvider(com.emotionalleaves.gamelibrary.ui.LocalCoverSlot provides "shelf:$title") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(games, key = { it.appid }) { g -> CoverTile(state, g, 108.dp) }
            }
        }
    }
}

// ------------------------------------------------------------------ map
@Composable
private fun MapView(state: AppState, games: List<GameView>) {
    val p = LocalPalette.current
    var expanded by remember { mutableStateOf(state.repo.db.strList("map_expanded").toSet()) }
    val layout = remember(games, expanded) { MapLayout.layout(games, expanded) }
    val density = LocalDensity.current
    val flowT = androidx.compose.animation.core.rememberInfiniteTransition(label = "flow")
    val flow by flowT.animateFloat(0f, 100_000f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(100_000_000, easing = androidx.compose.animation.core.LinearEasing)), label = "f")
    val edgePaths = remember(layout, density) {
        val d = density.density
        layout.edges.mapNotNull { e ->
            val a = layout.byId[e.a] ?: return@mapNotNull null
            val b = layout.byId[e.b] ?: return@mapNotNull null
            val path = Path()
            (if (e.drop) MapLayout.drop(a, b) else MapLayout.elbow(a, b)).forEach { op ->
                when (op) {
                    is MapLayout.Op.M -> path.moveTo(op.x * d, op.y * d)
                    is MapLayout.Op.L -> path.lineTo(op.x * d, op.y * d)
                    is MapLayout.Op.Q -> path.quadraticTo(op.cx * d, op.cy * d, op.x * d, op.y * d)
                    is MapLayout.Op.C -> path.cubicTo(op.x1 * d, op.y1 * d, op.x2 * d, op.y2 * d, op.x * d, op.y * d)
                }
            }
            // Everything per line is built once: its measured path, its gradient, and (for the first lines only) a spark brush.
            val pm = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
            EdgeDraw(path, pm, pm.length, Brush.horizontalGradient(listOf(Color(e.colorA).copy(alpha = 0.75f), Color(e.colorB).copy(alpha = 0.75f)),
                startX = a.x * d, endX = (b.x + 1) * d), Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color(e.colorB).copy(alpha = 0.5f), Color.Transparent), Offset.Zero, 1f))
        }
    }
    val scale = remember { Animatable(1f) }
    val pan = remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    fun toggle(id: String) {
        expanded = if (id in expanded) expanded - id else expanded + id
        val keep = expanded.toList()
        state.scope.launch(kotlinx.coroutines.Dispatchers.IO) { state.repo.db.setStrs("map_expanded", keep) }
    }
    BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(0.dp))) {
        val fit = MapLayout.fitScale(layout.width, maxWidth.value)
        // The map starts a little below the top so the hint pill never sits on the first node.
        val home = with(density) { Offset(0f, 36.dp.toPx()) }
        // Opens fitted to the screen width every time (the camera never starts somewhere odd).
        LaunchedEffect(Unit) { scale.snapTo(fit); pan.value = home }
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectTransformGestures { centroid, panBy, zoom, _ ->
                    val old = scale.value
                    val new = (old * zoom).coerceIn(0.25f, 2.2f)
                    scope.launch { scale.snapTo(new) }
                    // Zoom around the fingers, not the corner.
                    pan.value = (pan.value - centroid) * (new / old) + centroid + panBy
                }
            }.pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { scope.launch { scale.animateTo(if (scale.value < fit * 1.4f) fit * 1.8f else fit, tween(300)) }; pan.value = home })
            },
        ) {
            Box(
                Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(layout.width.dp, layout.height.dp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0f); scaleX = scale.value; scaleY = scale.value
                        translationX = pan.value.x; translationY = pan.value.y
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val d = density.density
                    val stroke = Stroke(2.5f * d)
                    edgePaths.forEachIndexed { i, ed ->
                        drawPath(ed.path, ed.line, style = stroke)
                        // Little sparks of light flow along the main branches (not every game's twig: that was costly).
                        if (ed.len > 0f && i < MAX_SPARK_EDGES) for (k in 0 until 2) {
                            val pos = ed.pm.getPosition((flow * 90f * d + k * ed.len / 2f) % ed.len)
                            translate(pos.x, pos.y) { scale(6f * d, Offset.Zero) { drawCircle(ed.spark, 1f, Offset.Zero) } }
                        }
                    }
                }
                layout.nodes.forEach { n -> MapNode(state, n, n.id in expanded) { toggle(n.id) } }
            }
            Row(Modifier.align(Alignment.BottomEnd).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (expanded.isNotEmpty()) MapButton(Icons.Rounded.UnfoldLess, "Fold every genre") { expanded = emptySet(); state.scope.launch(kotlinx.coroutines.Dispatchers.IO) { state.repo.db.setStrs("map_expanded", emptyList()) } }
                MapButton(Icons.Rounded.ZoomOutMap, "Fit the map to the screen") { scope.launch { scale.animateTo(fit, tween(300)) }; pan.value = home }
            }
            Text("Tap a genre to open it · pinch to zoom", color = Muted, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp).clip(RoundedCornerShape(10.dp)).background(p.surface.copy(alpha = 0.8f)).padding(horizontal = 8.dp, vertical = 4.dp))
        }
    }
}

@Composable
private fun MapButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    com.emotionalleaves.gamelibrary.ui.IconTap(label, Modifier.shadow(10.dp, CircleShape).background(p.cardHi, CircleShape), onClick = onClick) {
        Icon(icon, null, tint = TextMain)
    }
}

/** One of the Library header's round picture buttons: 48dp, with a name for screen readers. */
@Composable
private fun HeaderButton(label: String, emoji: String, modifier: Modifier, onClick: () -> Unit) {
    com.emotionalleaves.gamelibrary.ui.IconTap(label, modifier, onClick = onClick) { Text(emoji, fontSize = 22.sp) }
}

@Composable
private fun MapNode(state: AppState, n: MapLayout.Node, open: Boolean, onToggle: () -> Unit) {
    val p = LocalPalette.current
    val c = Color(n.color)
    val m = Modifier.offset(n.x.dp, n.y.dp).requiredSize(n.w.dp, n.h.dp)
    when (n.kind) {
        "root" -> Box(m.shadow(16.dp, CircleShape, ambientColor = c, spotColor = c).clip(CircleShape).background(p.card).border(2.dp, c, CircleShape), contentAlignment = Alignment.Center) {
            if (state.repo.avatar.isNotEmpty()) Avatar(state.repo.avatar, 58.dp) else Text("🎮", fontSize = 28.sp)
        }
        "branch" -> Row(m.shadow(10.dp, RoundedCornerShape(16.dp), ambientColor = c, spotColor = c).clip(RoundedCornerShape(16.dp)).background(p.card)
            .border(1.5.dp, c, RoundedCornerShape(16.dp)).pressable { state.push(Screen.Group(n.root, null)) }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(n.label.substringBefore(" &").substringBefore(","), color = TextMain, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${n.count}", color = com.emotionalleaves.gamelibrary.ui.readable(c), style = MaterialTheme.typography.labelLarge)
        }
        "group" -> Row(m.shadow(if (open) 16.dp else 6.dp, RoundedCornerShape(28.dp), ambientColor = c, spotColor = c).clip(RoundedCornerShape(28.dp))
            .background(Brush.horizontalGradient(listOf(c.copy(alpha = if (open) 0.45f else 0.25f), p.card))).border(1.5.dp, c.copy(alpha = 0.8f), RoundedCornerShape(28.dp))
            .pressable(onToggle).padding(start = 6.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(62.dp).height(42.dp)) {
                n.appids.take(3).forEachIndexed { i, a -> Cover(a, "", Modifier.offset((i * 12).dp, 0.dp).size(28.dp, 42.dp).border(1.dp, p.bg, RoundedCornerShape(6.dp)), radius = 6.dp) }
            }
            Column(Modifier.weight(1f)) {
                Text(n.label, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${n.count} game${if (n.count == 1) "" else "s"}", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            Text(if (open) "−" else "+", color = com.emotionalleaves.gamelibrary.ui.readable(c), fontSize = 22.sp)
        }
        else -> Row(m.clip(RoundedCornerShape(12.dp)).background(p.card).border(1.dp, c.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .pressable { state.openGame(n.appid, "map") }.padding(start = 4.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Cover(n.appid, n.label, Modifier.size(64.dp, 30.dp).coverSource(n.appid, 6.dp, "map"), wide = true, small = true, radius = 6.dp)
            Text(n.label, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ------------------------------------------------------------------ group list
@Composable
fun GroupScreen(state: AppState, root: String?, group: String?) {
    val games by state.repo.games.collectAsState()
    var sort by rememberSaveable { mutableStateOf(state.repo.db.str("list_sort", "playtime").ifEmpty { "playtime" }) }
    var show by rememberSaveable { mutableStateOf("all") }
    val base = remember(games, root, group) { games.filter { (root == null || it.root == root) && (group == null || it.group == group) } }
    val list = remember(base, sort, show) { sortGamesFast(MapLayout.filterGames(base, show), sort) }
    val color = Color(Genres.color(group ?: root ?: ""))
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, group ?: root ?: "All games")
        GameGrid(state, list, "Nothing matches. Try a different filter.") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Glass(glow = color, padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${base.size} games", style = MaterialTheme.typography.titleLarge, color = TextMain)
                            val played = base.count { it.playtime > 0 }
                            Text("$played tried · ${Logic.fmtHours(base.sumOf { it.playtime })} total", color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        val pool = base.filter(Logic::eligible)
                        if (pool.isNotEmpty()) Box(Modifier.clip(RoundedCornerShape(20.dp)).background(color.copy(alpha = 0.3f)).pressable {
                            Logic.pick(pool, null)?.let { state.push(Screen.Play(null, it.appid)) }
                        }.heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text("🎲 Pick one", color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
                Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MapLayout.SORTS.forEach { (k, v) -> Chip(v, sort == k) { sort = k; state.scope.launch(kotlinx.coroutines.Dispatchers.IO) { state.repo.db.set("list_sort", k) } } }
                }
                Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MapLayout.FILTERS.forEach { (k, v) -> Chip(v, show == k, color) { show = k } }
                }
                Text("${list.size} shown", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}


/** Long-press menu for a game tile. */
@Composable
internal fun QuickActions(state: AppState, g: GameView, onClose: () -> Unit) {
    val repo = state.repo
    var colls by remember { mutableStateOf(false) }
    if (colls) { CollectionsDialog(state, g.appid) { colls = false; onClose() }; return }
    val pinned by rememberIO(g.appid, false) { g.appid in repo.db.intList("up_next") }
    androidx.compose.ui.window.Dialog(onClose) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(LocalPalette.current.surface).verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(g.name, style = MaterialTheme.typography.titleLarge, color = TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis)
            PrimaryButton("▶ Play now", Modifier.fillMaxWidth()) { onClose(); state.push(Screen.Play(null, g.appid)) }
            SoftButton(if (pinned) "Unpin from Up next" else "📌 Pin to Up next", Modifier.fillMaxWidth()) {
                state.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val lst = repo.db.intList("up_next").toMutableList()
                    if (g.appid in lst) lst.remove(g.appid) else lst.add(0, g.appid)
                    repo.db.setInts("up_next", lst.take(UP_NEXT_MAX)); repo.bump()
                }
                state.toast(if (pinned) "Unpinned." else "Pinned. It'll be your pick on Today."); onClose()
            }
            SoftButton("📁 Add to a collection", Modifier.fillMaxWidth()) { colls = true }
            Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Playing", "Finished", "Dropped", "Not for me").forEach { st ->
                    Chip(st, g.status == st) { setGameStatus(state, g, if (g.status == st) "Backlog" else st); onClose() }
                }
            }
        }
    }
}


private class EdgeDraw(val path: Path, val pm: androidx.compose.ui.graphics.PathMeasure, val len: Float, val line: Brush, val spark: Brush)

/** Only this many map branches carry moving sparks. */
private const val MAX_SPARK_EDGES = 40


/**
 * One place in the app, with its one name and emoji. Screen titles, Explore, Progress tiles and Library search all read
 * from [FEATURES], so a feature is never called two different things. [id] is stable (used by [EXPLORE_GROUPS]);
 * [oldNames] are what it used to be called, still found by search. [inExplore] false: a tab (it has its own button).
 */
class Feature(
    val id: String, emoji: String, val name: String, val words: String, val oldNames: List<String> = emptyList(),
    val inExplore: Boolean = true, private val emojiNow: (() -> String)? = null, val open: (AppState) -> Unit,
) {
    private val fixed = emoji
    /** The emoji (Journey's changes with the season). */
    val emoji: String get() = emojiNow?.invoke() ?: fixed
    /** "🎡 Spin the wheel": how screen titles show it. */
    val title: String get() = "$emoji $name"
    fun matches(q: String): Boolean {
        val t = q.trim().lowercase()
        if (t.length < 2) return false
        return name.lowercase().contains(t) || words.split(' ').any { it.startsWith(t) } || oldNames.any { it.lowercase().contains(t) }
    }
}

/** The one name for the Today mode that shows just your pick (it used to be "Simple" in one place and "Low-energy" in another). */
const val LOW_ENERGY = "Low-energy mode"

val FEATURES = listOf(
    Feature("sky", "✨", "Your sky", "stars constellations sky space") { it.push(Screen.Sky) },
    Feature("showdown", "⚔️", "Showdown", "showdown bracket choose decide versus tournament") { it.push(Screen.Showdown) },
    Feature("starcatch", "🌟", "Star Catch", "star catch minigame game companion pet") { it.push(Screen.StarCatch) },
    Feature("wheel", "🎡", "Spin the wheel", "wheel spin random roulette") { it.push(Screen.Play(null, null)) },
    Feature("dna", "🧬", "Your DNA", "dna profile personality archetype", oldNames = listOf("Your gaming DNA")) { it.push(Screen.Dna) },
    Feature("journey", "❄️", "Journey", "journey season pass track rewards tiers",
        emojiNow = { com.emotionalleaves.gamelibrary.domain.Journey.season(java.time.LocalDate.now()).emoji }) { it.push(Screen.Journey) },
    Feature("week", "🌙", "Your week", "week recap story weekly summary") { it.push(Screen.Week) },
    Feature("year", "🎞️", "Your year", "year review stats story games", oldNames = listOf("Wrapped", "Your year in games")) { it.push(Screen.Wrapped) },
    Feature("journal", "📔", "Play journal", "journal diary notes history", oldNames = listOf("Journal")) { it.push(Screen.Journal) },
    Feature("achievements", "🏅", "Steam achievements", "achievements easy wins completion 100% steam", oldNames = listOf("Achievements")) { it.push(Screen.EasyWins) },
    Feature("friends", "👥", "Friends", "friends compare social") { it.push(Screen.Friends) },
    Feature("world", "🗺️", "Your world", "world map treasure islands", oldNames = listOf("World map")) { it.push(Screen.World) },
    Feature("discover", "🛒", "Games you might like", "store shop discover buy sale wishlist free keys", oldNames = listOf("Instant Gaming")) { it.push(Screen.Discover) },
    Feature("sale", "🏷️", "Sale plan", "sale season steam winter spring summer shortlist budget wishlist deals") { it.push(Screen.SalePlan) },
    Feature("packs", "🃏", "Card packs", "packs cards open rip", oldNames = listOf("Open packs")) { it.push(Screen.Packs) },
    Feature("duel", "🤺", "Card duel", "duel battle boss cards fight") { it.push(Screen.Duel) },
    Feature("plan", "🗓️", "Play plan", "plan planner schedule week calendar") { it.push(Screen.Plan) },
    Feature("advent", "🎄", "Advent calendar", "advent christmas december calendar doors") { it.push(Screen.Advent) },
    Feature("triage", "👆", "Sort your backlog", "sort swipe triage backlog tinder") { it.push(Screen.Triage) },
    Feature("room", "🏠", "Companion's room", "room home house decorate pet companion") { it.push(Screen.Room) },
    Feature("settings", "⚙️", "Settings", "settings options theme key sound widget notifications calm low energy simple", inExplore = false) { it.go(4) },
    Feature("trophies", "🏛️", "Trophy room", "trophy trophies room museum badges hall") { it.push(Screen.TrophyRoom) },
    Feature("news", "📰", "Game news", "news updates patch patches dlc expansion events developers announcements") { it.push(Screen.News) },
    // A filter rather than a place (it lives on Today and in the Library's filters), so not listed in Explore.
    Feature("setup", "🛋️", "How are you playing?", "controller gamepad couch sofa tv co-op coop multiplayer together split screen local friends " +
        "phone mobile touch steam link remote play setup", oldNames = listOf("Play setup"), inExplore = false) { it.go(0) },
    // 🪄, not ✨: every feature has its own emoji and ✨ is Your sky's (the ✨ mark stays on the smart collections themselves).
    Feature("smart", "🪄", "Smart collections", "smart collections collection shelves shelf rules automatic auto filter lists playlists folders " +
        "templates cozy short sofa unfinished", oldNames = listOf("Smart shelves")) { it.push(Screen.SmartCollections) },
    Feature("insights", "📊", "Insights", "insights stats statistics charts dashboard calendar heatmap hours genres trends") { it.push(Screen.Insights) },
    Feature("goals", "🎯", "Goals", "goals goal quest log todo to-do checklist next step steps remember objectives") { it.push(Screen.Goals) },
)

private val FEATURE_BY_ID = FEATURES.associateBy { it.id }

/** The feature with this [id] (see [FEATURES]). */
fun feature(id: String): Feature = FEATURE_BY_ID.getValue(id)


private const val SHELF_ROW = "row"

/**
 * The same order as [MapLayout.sortGames], with each game's lower-case name worked out once instead of twice per
 * comparison (sorting "All games" by name or playtime allocated tens of thousands of strings on the main thread).
 */
internal fun sortGamesFast(games: List<GameView>, key: String): List<GameView> {
    val lower = Array(games.size) { games[it].name.lowercase() }
    val primary: ((GameView) -> Long)? = when (key) {
        "playtime" -> { g -> -g.playtime.toLong() }
        "last" -> { g -> -g.lastPlayed }
        "added" -> { g -> -g.firstSeen }
        "length" -> { g -> (Logic.lengthHints[g.appid]?.takeIf { l -> l > 0 } ?: Int.MAX_VALUE).toLong() }
        else -> null
    }
    val first = if (primary == null) null else LongArray(games.size) { primary(games[it]) }
    val order = games.indices.sortedWith { a, b ->
        val c = if (first == null) 0 else first[a].compareTo(first[b])
        if (c != 0) c else lower[a].compareTo(lower[b])
    }
    return order.map { games[it] }
}

/**
 * Library search: the same matching and order as [Logic.search], but each game's normalised name and searchable text
 * are prepared once per library rather than for every game on every keystroke.
 */
internal class LibrarySearch(private val games: List<GameView>) {
    private val names = Array(games.size) { norm(games[it].name) }
    private val hays = Array(games.size) { i -> val g = games[i]; "${names[i]} ${norm(g.group)} ${norm(g.tags.take(12).joinToString(" "))}" }
    private val lower by lazy { Array(games.size) { games[it].name.lowercase() } }

    fun search(query: String, limit: Int = 60): List<GameView> {
        val words = norm(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val hits = ArrayList<Int>()
        val rank = IntArray(games.size)
        for (i in games.indices) {
            val hay = hays[i]
            if (!words.all { it in hay }) continue
            val name = names[i]
            rank[i] = if (name.startsWith(words[0])) 0 else if (words.all { it in name }) 1 else 2
            hits += i
        }
        val lw = lower
        return hits.sortedWith { a, b ->
            var c = rank[a].compareTo(rank[b])
            if (c == 0) c = (-games[a].playtime).compareTo(-games[b].playtime)
            if (c == 0) c = lw[a].compareTo(lw[b])
            c
        }.take(limit).map { games[it] }
    }

    private companion object {
        // Kept identical to Logic's private normalisation, so results match it exactly (a test checks this).
        private val NON_WORD = Regex("[^a-z0-9' ]+")
        fun norm(t: String) = t.lowercase().replace("™", "").replace("®", "").replace("’", "'").replace(NON_WORD, " ")
    }
}
