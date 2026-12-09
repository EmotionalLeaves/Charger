package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.spotlightTarget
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ViewAgenda
import com.emotionalleaves.gamelibrary.ui.readable
import kotlin.math.roundToInt

private val STATUS_DOT = mapOf("Playing" to Color(0xFF22D3EE), "Finished" to GoldFill, "Dropped" to Color(0xFF94A3B8), "Not for me" to Color(0xFF64748B))

/** A poster with its name underneath (shelves, rows and other screens' game lists). */
@Composable
fun CoverTile(state: AppState, g: GameView, width: Dp = 112.dp, modifier: Modifier = Modifier) {
    PosterCard(state, g, if (g.playtime > 0) Logic.fmtHours(g.playtime) else "Not started", width, modifier)
}

/**
 * A game's 2:3 poster with what's worth knowing at a glance on it: its status, NEW, cloud badges, and how far through a
 * typical playthrough you are. A soft shadow lifts it off the page. Its cover flies into the game's page from here.
 */
@Composable
internal fun PosterArt(state: AppState, g: GameView, modifier: Modifier = Modifier, radius: Dp = 12.dp) {
    val slot = com.emotionalleaves.gamelibrary.ui.LocalCoverSlot.current
    val shape = RoundedCornerShape(radius)
    Box(modifier.aspectRatio(2f / 3f).coverSource(g.appid, radius, slot)
        .graphicsLayer { shadowElevation = 5.dp.toPx(); this.shape = shape; clip = true }) {
        Poster(g.appid, g.name, tintOf(g), Modifier.fillMaxSize(), radius)
        // A hairline of light along the top edge: the poster reads as a thing, not a hole in the page.
        Box(Modifier.fillMaxSize().drawWithCache {
            val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent), 0f, size.height * 0.25f)
            val r = androidx.compose.ui.geometry.CornerRadius(radius.toPx()); val w = 1.dp.toPx()
            onDrawBehind { drawRoundRect(rim, Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), r, style = Stroke(w)) }
        })
        STATUS_DOT[g.status]?.let { c -> Box(Modifier.padding(7.dp).align(Alignment.TopEnd).size(10.dp).clip(CircleShape).background(Color(0x99000000)).padding(1.5.dp).clip(CircleShape).background(c)) }
        val barLen = Logic.lengthHints[g.appid] ?: 0
        val hasBar = barLen > 0 && g.playtime > 0 && g.status != "Finished"
        CloudBadges(state, g.appid, Modifier.align(Alignment.BottomStart).padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = if (hasBar) 14.dp else 6.dp))
        if (g.playtime == 0) Text("New", color = Color(0xFF052E1C), style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF6EE7B7)).padding(horizontal = 6.dp, vertical = 1.dp))
        // How far through a typical playthrough you are (when we know how long most players take).
        if (hasBar) {
            val f = (g.playtime.toFloat() / barLen).coerceIn(0.04f, 1f)
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp).height(3.dp).clip(CircleShape).background(Color(0x80000000))) {
                Box(Modifier.fillMaxWidth(f).height(3.dp).background(if (f >= 1f) Gold else Color.White))
            }
        }
    }
}

/** One poster in the cover wall: the art is the tile (tap to open, long-press for quick actions). */
@Composable
private fun WallTile(state: AppState, g: GameView, modifier: Modifier) {
    val slot = com.emotionalleaves.gamelibrary.ui.LocalCoverSlot.current
    PosterArt(state, g, modifier.pressable(onLongClick = { state.quickGame = g }) { state.openGame(g.appid, slot) })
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

/** The Library's views, in the order the View menu lists them (key, name). */
private val LIBRARY_VIEWS = listOf("shelf" to "Shelves", "all" to "Grid", "cases" to "Cases", "map" to "Map")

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
    val onView = remember(state) { { k: String -> view = k; state.scope.launch(kotlinx.coroutines.Dispatchers.IO) { state.repo.db.set("library_view", k) }; Unit } }
    // The big title folds away as the shelves or the wall scroll; search and filters stay, stuck to the top.
    // (The map pans and zooms on its own, so there the title just stays.)
    val fold = remember { HubScroll() }
    val folds = query.isNotBlank() || view != "map"
    LaunchedEffect(view, folds) { if (fold.offset != 0f) Animatable(fold.offset).animateTo(0f, tween(250)) { fold.offset = value } }
    androidx.compose.ui.layout.Layout(
        contents = listOf(
            { LibraryTitle(state, games.size, allGames.size, games.count { it.playtime > 0 }) },
            { LibraryBar(state, fold, query, { query = it }, view, onView) },
            {
                Box(Modifier.fillMaxSize()) {
                    when {
                        query.isNotBlank() -> if (searchDone) GameGrid(state, searchHits, "Nothing called \"$query\". Try fewer letters.", onEmpty = "Clear search" to { query = "" })
                            else GameGrid(state, searchHits, "Searching…", emptyEmoji = null)
                        // A play setup that nothing suits (yet): one kind line, one way out.
                        games.isEmpty() && state.playSetup.isNotEmpty() && allGames.isNotEmpty() && (state.cloudMode.isEmpty() || state.cloudLoaded) ->
                            com.emotionalleaves.gamelibrary.ui.EmptyNote(Setup.mode(state.playSetup).emoji, Setup.mode(state.playSetup).empty, Modifier.padding(PAGE), "Show everything") { state.setSetup("") }
                        // The cloud lists are read just after launch; until then there's nothing to say yet.
                        games.isEmpty() && state.cloudMode.isNotEmpty() -> if (state.cloudLoaded) com.emotionalleaves.gamelibrary.ui.EmptyNote("☁️",
                            "None of your games are on that service's list yet (lists refresh weekly).", Modifier.padding(PAGE), "Show all games") { state.setCloud("") }
                        games.isEmpty() -> com.emotionalleaves.gamelibrary.ui.EmptyNote("🎮", "Your games will show up here after the first sync. Pull down on Today to sync now.",
                            Modifier.padding(PAGE), "Go to Today") { state.go(0) }
                        view == "map" -> MapView(state, games)
                        view == "cases" -> CasesView(state, games)
                        view == "all" -> GameGrid(state, remember(games) { sortGamesFast(games, "name") }, "")
                        else -> Shelf(state, games)
                    }
                }
            },
        ),
        modifier = Modifier.fillMaxSize().clipToBounds().then(if (folds) Modifier.nestedScroll(fold.connection) else Modifier),
    ) { (hm, bm, cm), c ->
        val loose = c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)
        val header = hm.first().measure(loose)
        val bar = bm.first().measure(loose)
        fold.range = if (folds) header.height.toFloat() else 0f
        // Sized for the folded header (a list's last rows come into view as the title folds away), so scrolling never re-measures it.
        val h = (c.maxHeight - bar.height - (if (folds) 0 else header.height)).coerceAtLeast(0)
        val content = cm.first().measure(c.copy(minHeight = h, maxHeight = h))
        layout(c.maxWidth, c.maxHeight) {
            val off = fold.offset.coerceIn(-fold.range, 0f).roundToInt()
            header.placeRelative(0, off)
            content.placeRelative(0, header.height + off + bar.height)
            bar.placeRelative(0, header.height + off)
        }
    }
}

/** "Library", how many games (or what's filtered), and the few places one tap from here. Folds away as you scroll. */
@Composable
private fun LibraryTitle(state: AppState, shown: Int, all: Int, played: Int) {
    val p = LocalPalette.current
    val ring = if (p.light) Modifier.border(1.dp, p.line.copy(alpha = 0.6f), CircleShape) else Modifier
    com.emotionalleaves.gamelibrary.ui.TitleWithControls({ m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            com.emotionalleaves.gamelibrary.ui.FitText("Library", style = HomeType.display, color = TextMain)
            val filtered = state.cloudMode.isNotEmpty() || state.playSetup.isNotEmpty()
            Text(if (!filtered) "$all games, $played played" else "$shown of $all games" + (if (state.cloudMode.isEmpty()) "" else " on ${com.emotionalleaves.gamelibrary.data.CloudParse.MODES[state.cloudMode]}") +
                (if (state.playSetup.isEmpty()) "" else ", ${Setup.mode(state.playSetup).label.lowercase()}"),
                color = if (!filtered) Muted else readable(p.accent2), style = HomeType.meta, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }, Modifier.padding(start = PAGE, end = 12.dp, top = 14.dp, bottom = 2.dp), stackBelow = 340.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchEverythingButton(state, Modifier.background(p.cardHi, CircleShape).then(ring))
            HeaderButton("Ask for a game", feature("ask").emoji, Modifier.background(p.cardHi, CircleShape).then(ring)) { state.push(Screen.Ask()) }
            HeaderButton(feature("wheel").name, "🎲", Modifier.background(Brush.linearGradient(listOf(p.accent, p.accent2)), CircleShape)) { state.push(Screen.Play(null, null)) }
            PlacesMenu(state, Modifier.background(p.cardHi, CircleShape).then(ring))
        }
    }
}

/** The places that used to be a row of picture buttons, in one small menu: Discover, your world, Showdown, smart collections. */
@Composable
private fun PlacesMenu(state: AppState, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box {
        com.emotionalleaves.gamelibrary.ui.IconTap("More places", modifier, onClick = { open = true }) { Icon(Icons.Rounded.MoreHoriz, null, tint = TextMain) }
        androidx.compose.material3.DropdownMenu(open, { open = false }, containerColor = LocalPalette.current.surface) {
            listOf("discover", "world", "showdown", "smart").forEach { id ->
                val f = feature(id)
                androidx.compose.material3.DropdownMenuItem(text = { Text("${f.emoji}  ${f.name}", color = TextMain) }, onClick = { open = false; f.open(state) })
            }
        }
    }
}

/**
 * The bar that stays: search, the View menu and Filters, with any filter that's on shown as a pill you can clear. It
 * gains a backing once the title has folded away under it (read only while drawing).
 */
@Composable
private fun LibraryBar(state: AppState, fold: HubScroll, query: String, onQuery: (String) -> Unit, view: String, onView: (String) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().drawBehind {
        val k = fold.progress
        if (k > 0f) {
            drawRect(p.bg.copy(alpha = 0.96f * k))
            drawRect(p.line.copy(alpha = 0.5f * k), Offset(0f, size.height - 1.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
        }
    }.padding(horizontal = PAGE, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchPill(query, "Search", onQuery, Modifier.weight(1f))
            if (query.isBlank()) Box(Modifier.spotlightTarget("library_view")) { ViewMenu(view, onView) }
            Box(Modifier.spotlightTarget("library_filters")) { FiltersMenu(state) }
        }
        // Features match too, so everything in the app is one search away ("sky", "duel", "packs"…).
        val feats = remember(query) { if (query.isBlank()) emptyList() else FEATURES.filter { f -> f.matches(query) } }
        if (query.isNotBlank()) Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            feats.forEach { f -> Chip("${f.emoji} ${f.name} ›", true) { onQuery(""); f.open(state) } }
            Chip("🔎 Notes, achievements & more ›", false) { state.push(Screen.Search(query)) }
        }
        val cloud = state.cloudMode
        val setup = state.playSetup
        if (cloud.isNotEmpty() || setup.isNotEmpty()) Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (cloud.isNotEmpty()) FilterPill("☁️ ${com.emotionalleaves.gamelibrary.data.CloudParse.MODES[cloud]}") { state.setCloud("") }
            if (setup.isNotEmpty()) FilterPill(Setup.mode(setup).pill) { state.setSetup("") }
        }
    }
}

/** The search field as a slim pill (48dp), in the page's card colour. */
@Composable
private fun SearchPill(query: String, placeholder: String, onChange: (String) -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    androidx.compose.foundation.text.BasicTextField(query, onChange, modifier.heightIn(min = 48.dp), singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextMain), cursorBrush = androidx.compose.ui.graphics.SolidColor(p.accent2),
        decorationBox = { inner ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(p.card)
                .border(1.dp, p.line.copy(alpha = if (p.light) 0.8f else 0.5f), RoundedCornerShape(24.dp)).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Search, null, tint = Muted, modifier = Modifier.size(20.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(placeholder, color = Muted, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                if (query.isNotEmpty()) com.emotionalleaves.gamelibrary.ui.IconTap("Clear search", size = 40.dp, onClick = { onChange("") }) { Icon(Icons.Rounded.Close, null, tint = Muted) }
            }
        })
}

/** A round 48dp button in the bar, with a small dot when it's changed something. */
@Composable
private fun BarButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    com.emotionalleaves.gamelibrary.ui.IconTap(label, Modifier.background(if (on) p.accent.copy(alpha = 0.28f) else p.card, CircleShape)
        .border(1.dp, if (on) p.accent else p.line.copy(alpha = if (p.light) 0.8f else 0.5f), CircleShape), onClick = onClick) {
        Icon(icon, null, tint = TextMain, modifier = Modifier.size(22.dp))
    }
}

private fun viewIcon(k: String) = when (k) {
    "all" -> Icons.Rounded.GridView; "cases" -> Icons.Rounded.Inventory2; "map" -> Icons.Rounded.AccountTree; else -> Icons.Rounded.ViewAgenda
}

/** One control for how the Library is laid out: shelves, the cover wall, cases or the map. */
@Composable
private fun ViewMenu(view: String, onView: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = LIBRARY_VIEWS.firstOrNull { it.first == view }?.second ?: "Shelves"
    Box {
        BarButton("View: $name", viewIcon(view), false) { open = true }
        androidx.compose.material3.DropdownMenu(open, { open = false }, containerColor = LocalPalette.current.surface) {
            LIBRARY_VIEWS.forEach { (k, v) ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(v, color = if (k == view) readable(LocalPalette.current.accent2) else TextMain) },
                    leadingIcon = { Icon(viewIcon(k), null, tint = if (k == view) readable(LocalPalette.current.accent2) else Muted) },
                    onClick = { open = false; onView(k) })
            }
        }
    }
}

/** Filters: which cloud service streams it, and how you're playing (the same choice as Today's). */
@Composable
private fun FiltersMenu(state: AppState) {
    var open by remember { mutableStateOf(false) }
    val p = LocalPalette.current
    Box {
        BarButton("Filters", Icons.Rounded.FilterList, state.cloudMode.isNotEmpty() || state.playSetup.isNotEmpty()) { open = true }
        androidx.compose.material3.DropdownMenu(open, { open = false }, containerColor = p.surface) {
            Text("Streams on", color = Muted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            com.emotionalleaves.gamelibrary.data.CloudParse.MODES.forEach { (k, v) ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(if (k.isEmpty()) "☁️ $v" else v, color = if (state.cloudMode == k) readable(p.accent2) else TextMain) }, onClick = {
                    open = false
                    state.setCloud(k)
                    if (k.isNotEmpty() && state.cloudLoaded && state.gfn.isEmpty() && state.boost.isEmpty()) state.scope.launch {
                        state.toast("Checking which games stream on ${v}…"); state.repo.refreshCloud(force = true); state.reloadCloud()
                    }
                })
            }
            androidx.compose.material3.HorizontalDivider(color = p.line.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))
            Text("How are you playing?", color = Muted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            Setup.MODES.forEach { s ->
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Column {
                            Text("${s.emoji} ${s.label}", color = if (s.key == state.playSetup) readable(p.accent2) else TextMain)
                            if (s.key == Setup.PHONE) Text(s.hint, color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    onClick = { open = false; state.setSetup(s.key) })
            }
        }
    }
}

/** A filter that's on, as a pill: tap to clear it. */
@Composable
private fun FilterPill(text: String, onClear: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(18.dp)).background(p.accent.copy(alpha = 0.22f)).border(1.dp, p.accent.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
        .semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable(onClear).padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text, color = TextMain, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        Icon(Icons.Rounded.Close, "Clear", tint = Muted, modifier = Modifier.size(16.dp))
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

/** The cover wall: big posters, three or more across, edge to edge in the page's margins. */
@Composable
fun GameGrid(state: AppState, games: List<GameView>, empty: String, emptyEmoji: String? = "🔍", onEmpty: Pair<String, () -> Unit>? = null,
             header: (@Composable () -> Unit)? = null) {
    val entrance = com.emotionalleaves.gamelibrary.ui.rememberEntrance()
    LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = PAGE - 4.dp, end = PAGE - 4.dp, top = 6.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") { header() }
        // Nothing to show: a friendly card (or just a quiet line while it's still looking).
        if (games.isEmpty() && empty.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
            if (emptyEmoji == null) Text(empty, color = Muted, modifier = Modifier.padding(vertical = 20.dp))
            else com.emotionalleaves.gamelibrary.ui.EmptyNote(emptyEmoji, empty, Modifier.padding(top = 4.dp), onEmpty?.first, onEmpty?.second)
        }
        items(games, key = { it.appid }, contentType = { "poster" }) { g -> WallTile(state, g, motionItem(entrance, g.appid).fillMaxWidth()) }
    }
}

// ------------------------------------------------------------------ shelf
/** How a shelf presents itself: an ordinary row, one of your collections, or one the app gathers for you. */
internal enum class ShelfKind { Plain, Collection, Smart }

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
    val (mine, mineGames) = rememberSmart(state, games)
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
    val colls = remember(collections, byId) { collections.mapNotNull { (name, ids) -> ids.mapNotNull { byId[it] }.takeIf { it.isNotEmpty() }?.let { name to it } } }
    // Every item has a stable key (shelves that load a moment later, like Up next, don't shift the others onto the wrong
    // composition and scroll position) and a content type, so rows recycle into rows and headers into headers.
    val entrance = com.emotionalleaves.gamelibrary.ui.rememberEntrance()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
        if (playing.isNotEmpty()) item(key = "playing", contentType = "carousel") { ContinueCarousel(motionItem(entrance, "playing"), state, playing) }
        if (pinned.isNotEmpty()) item(key = "pinned", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "pinned"), state, "Up next", null, pinned) }
        if (newlyAdded.isNotEmpty()) item(key = "new", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "new"), state, "New in your library", null, newlyAdded) }
        // Your own collections, in the order you made them: each on its own panel, with a spin of just its games.
        if (colls.isNotEmpty()) item(key = "h:colls", contentType = "section") { ShelfSection(motionItem(entrance, "h:colls"), "Your collections", null) }
        colls.forEach { (name, list) ->
            item(key = "coll:$name", contentType = SHELF_PANEL) { ShelfRow(motionItem(entrance, "coll:$name"), state, name, null, list, spin = "coll:$name", kind = ShelfKind.Collection) }
        }
        // ✨ Your smart collections: shelves that fill themselves, each saying what it holds; then the way to make more.
        val mineShown = mine.mapNotNull { sc -> mineGames[sc.id]?.takeIf { it.isNotEmpty() }?.let { sc to it } }
        item(key = "h:mine", contentType = "section") { ShelfSection(motionItem(entrance, "h:mine"), "Smart collections", null) }
        mineShown.forEach { (sc, list) ->
            item(key = "smart:${sc.id}", contentType = SHELF_ROW) {
                ShelfRow(motionItem(entrance, "smart:${sc.id}"), state, sc.title, Screen.SmartCollection(sc.id), list.take(20), list.size, spin = "smart:${sc.id}",
                    subtitle = com.emotionalleaves.gamelibrary.domain.SmartCollections.sentence(sc), kind = ShelfKind.Smart, smartBadge = true)
            }
        }
        item(key = "smartEntry", contentType = "smartEntry") {
            Row(motionItem(entrance, "smartEntry").fillMaxWidth().padding(horizontal = PAGE).clip(RoundedCornerShape(14.dp))
                .semantics { role = androidx.compose.ui.semantics.Role.Button }.pressable { state.push(Screen.SmartCollections) }
                .heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (mine.isEmpty()) "${feature("smart").emoji} Make a shelf that fills itself" else "${feature("smart").emoji} Add or change smart collections",
                    color = readable(LocalPalette.current.accent2), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("›", color = Muted, style = MaterialTheme.typography.titleLarge)
            }
        }
        // Shelves the app gathers for you: each says why its games are there.
        val smart = listOfNotNull(
            ("nearly" to Triple("Almost 100%", "Achievements nearly all collected", nearly.map { it.first })).takeIf { nearly.isNotEmpty() },
            ("close" to Triple("Near the finish", "70% or more of a typical playthrough", closeOnes)).takeIf { closeOnes.isNotEmpty() },
            ("short" to Triple("Short and sweet", "Under 5 hours for most players", shortOnes)).takeIf { shortOnes.isNotEmpty() },
            ("fresh" to Triple("Never tried", "+40 XP for each first go", fresh)).takeIf { fresh.isNotEmpty() },
        )
        if (smart.isNotEmpty() || fresh.isNotEmpty()) item(key = "h:smart", contentType = "section") { ShelfSection(motionItem(entrance, "h:smart"), "Picked for you", null) }
        if (fresh.isNotEmpty()) item(key = "triage", contentType = "triage") {
            Glass(motionItem(entrance, "triage").padding(horizontal = PAGE), padding = 14.dp, onClick = { state.push(Screen.Triage) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("🃏", fontSize = 26.sp)
                    Column(Modifier.weight(1f)) {
                        Text("Sort your backlog by swiping", style = MaterialTheme.typography.titleSmall, color = TextMain)
                        Text("10 quick cards: want it, not for me, or later.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        smart.forEach { (k, v) ->
            item(key = k, contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, k), state, v.first, null, v.third, subtitle = v.second, kind = ShelfKind.Smart) }
        }
        tree.forEach { (root, groups) ->
            item(key = "root:$root", contentType = "section") {
                ShelfSection(motionItem(entrance, "root:$root"), root, "${groups.sumOf { it.second.size }}", Color(Genres.color(root)))
            }
            groups.forEach { (group, items) ->
                item(key = "g:$root:$group", contentType = SHELF_ROW) { ShelfRow(motionItem(entrance, "g:$root:$group"), state, group, Screen.Group(root, group), items.take(20), items.size, Color(Genres.color(group))) }
            }
        }
    }
}

/** A heading between groups of shelves: the display face, a count, and the genre's colour when it has one. */
@Composable
private fun ShelfSection(modifier: Modifier, title: String, count: String?, color: Color? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = PAGE).padding(top = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (color != null) Box(Modifier.padding(bottom = 7.dp).size(width = 14.dp, height = 4.dp).clip(CircleShape).background(color))
        Text(title, style = HomeType.title, color = TextMain, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (count != null) Text(count, color = Muted, style = HomeType.meta, maxLines = 1, modifier = Modifier.padding(bottom = 3.dp))
    }
}

/** "Continue playing": big landscape art for the games you're in the middle of, with Play right on it. */
@Composable
private fun ContinueCarousel(modifier: Modifier, state: AppState, games: List<GameView>) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Continue playing", style = HomeType.section, color = TextMain, modifier = Modifier.padding(horizontal = PAGE))
        val w = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp * 0.8f).coerceIn(240.dp, 360.dp)
        androidx.compose.runtime.CompositionLocalProvider(com.emotionalleaves.gamelibrary.ui.LocalCoverSlot provides "shelf:continue") {
            LazyRow(contentPadding = PaddingValues(horizontal = PAGE), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(games, key = { it.appid }, contentType = { "landscape" }) { g -> ContinueCard(state, g, w) }
            }
        }
    }
}

@Composable
private fun ContinueCard(state: AppState, g: GameView, width: Dp) {
    val shape = RoundedCornerShape(20.dp)
    Box(Modifier.width(width).aspectRatio(16f / 9f).coverSource(g.appid, 20.dp, "shelf:continue")
        .graphicsLayer { shadowElevation = 8.dp.toPx(); this.shape = shape; clip = true }
        .pressable(onLongClick = { state.quickGame = g }) { state.openGame(g.appid, "shelf:continue") }) {
        Landscape(g.appid, g.name, tintOf(g), Modifier.fillMaxSize(), showName = false)
        Box(Modifier.fillMaxSize().drawWithCache {
            val fade = Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color(0xD9000000))
            onDrawBehind { drawRect(fade) }
        })
        com.emotionalleaves.gamelibrary.ui.OverArt {
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 14.dp, end = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(g.name, style = HomeType.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (g.playtime > 0) "${Logic.fmtHours(g.playtime)} played" else "Just started", style = HomeType.meta, color = Color.White.copy(alpha = 0.75f), maxLines = 1)
                }
                com.emotionalleaves.gamelibrary.ui.IconTap("Play ${g.name}", Modifier.background(Color(0xFFF8F7FC), CircleShape), size = 44.dp, onClick = { state.push(Screen.Play(null, g.appid)) }) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color(0xFF14121C), modifier = Modifier.size(24.dp))
                }
            }
            // How far through a typical playthrough (when known): a hairline along the bottom edge.
            val len = Logic.lengthHints[g.appid] ?: 0
            if (len > 0 && g.playtime > 0) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth((g.playtime.toFloat() / len).coerceIn(0.03f, 1f)).height(3.dp)
                .background(LocalPalette.current.accent2))
        }
    }
}

@Composable
private fun ShelfRow(modifier: Modifier, state: AppState, title: String, more: Screen?, games: List<GameView>, total: Int = games.size, color: Color? = null,
                     spin: String? = null, subtitle: String? = null, kind: ShelfKind = ShelfKind.Plain, smartBadge: Boolean = false) {
    val p = LocalPalette.current
    // A collection sits on a panel of its own, so your own shelves read as yours at a glance.
    val panel = if (kind == ShelfKind.Collection) Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(24.dp)).background(p.card.copy(alpha = if (p.light) 0.9f else 0.72f))
        .border(1.dp, p.line.copy(alpha = 0.45f), RoundedCornerShape(24.dp)).padding(vertical = 14.dp) else Modifier
    val inset = if (kind == ShelfKind.Collection) PAGE - 12.dp else PAGE
    Column(modifier.then(panel), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = inset).heightIn(min = 32.dp).then(if (more != null) Modifier.pressable { state.push(more) } else Modifier),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when (kind) {
                ShelfKind.Collection -> Text("📁", fontSize = 18.sp)
                ShelfKind.Smart -> Box(Modifier.size(8.dp).clip(CircleShape).background(readable(p.accent2)))
                ShelfKind.Plain -> if (color != null) Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            }
            Column(Modifier.weight(1f)) {
                // A ✨ smart collection (yours, filled by its rules) says so beside its name.
                if (kind == ShelfKind.Smart && smartBadge) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, style = HomeType.section, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    SmartBadge(compact = true)
                } else Text(title, style = HomeType.section, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = HomeType.meta, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                else if (kind == ShelfKind.Collection) Text("${games.size} game${if (games.size == 1) "" else "s"}", style = HomeType.meta, color = Muted, maxLines = 1)
            }
            if (more != null) Text("$total  ›", color = Muted, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            // Let the wheel choose from just this shelf.
            if (spin != null && games.size >= 2) Text("🎡 Spin", color = readable(p.accent2), style = MaterialTheme.typography.labelLarge, maxLines = 1,
                modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp)).background(p.accent2.copy(alpha = 0.12f)).semantics { role = androidx.compose.ui.semantics.Role.Button }
                    .pressable { state.push(Screen.Play(spin, null)) }.padding(horizontal = 10.dp).wrapContentSize(Alignment.Center))
        }
        androidx.compose.runtime.CompositionLocalProvider(com.emotionalleaves.gamelibrary.ui.LocalCoverSlot provides "shelf:$title") {
            LazyRow(contentPadding = PaddingValues(horizontal = inset), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(games, key = { it.appid }, contentType = { "poster" }) { g -> CoverTile(state, g, 112.dp) }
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
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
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
            // Where it stands, at a glance, before you choose.
            Text(listOfNotNull(if (g.playtime > 0) "${Logic.fmtHours(g.playtime)} played" else "Not played yet", g.status ?: "Backlog").joinToString(" · "),
                color = Muted, style = MaterialTheme.typography.bodySmall)
            PrimaryButton("▶ Play now", Modifier.fillMaxWidth()) { onClose(); state.push(Screen.Play(null, g.appid)) }
            // The same pin as the game page (and the same honest toast when the short queue makes room).
            SoftButton(if (pinned) "Unpin from Up next" else "📌 Pin to Up next", Modifier.fillMaxWidth()) { toggleUpNext(state, g.appid); onClose() }
            SoftButton("📁 Add to a collection", Modifier.fillMaxWidth()) { colls = true }
            // All four fit (wrapping on a narrow phone or with large text) rather than "Not for me" hiding off the edge.
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    Feature("ask", "💬", "Ask", "ask mood voice speak talk tell chat recommend suggestion suggest what should i play help me pick decide") { it.push(Screen.Ask()) },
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
    Feature("deals", "📡", "Deal radar", "deal deals radar price prices target cheaper cheapest lowest discount wishlist alert under keys") { it.push(Screen.DealRadar) },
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
    Feature("feel", "🌤️", "What lifts you", "feel feelings feeling mood moods lift lifts better happy sad low down comfort check-in check-ins faces " +
        "wellbeing cheer cheer up") { it.push(Screen.Feel) },
    Feature("goals", "🎯", "Goals", "goals goal quest log todo to-do checklist next step steps remember objectives") { it.push(Screen.Goals) },
    Feature("memories", "📸", "Memories", "memories memory photos photo pictures picture screenshots screenshot gallery album moments camera tv " +
        "scrapbook keepsakes look back") { it.push(Screen.Memories()) },
    Feature("card", "🪪", "Your gamer card", "gamer card profile passport id player motto avatar share show off trading", oldNames = listOf("Profile card")) { it.push(Screen.GamerCard) },
)

private val FEATURE_BY_ID = FEATURES.associateBy { it.id }

/** The feature with this [id] (see [FEATURES]). */
fun feature(id: String): Feature = FEATURE_BY_ID.getValue(id)


private const val SHELF_ROW = "row"
private const val SHELF_PANEL = "panel"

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
