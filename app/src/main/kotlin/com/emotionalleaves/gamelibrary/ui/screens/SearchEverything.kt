package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.coverSource
import com.emotionalleaves.gamelibrary.ui.openGame
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.SearchIndex
import com.emotionalleaves.gamelibrary.data.StoreHit
import com.emotionalleaves.gamelibrary.data.toggleUpNext
import com.emotionalleaves.gamelibrary.domain.Everything
import com.emotionalleaves.gamelibrary.domain.Everything.Doc
import com.emotionalleaves.gamelibrary.domain.Everything.Kind
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.EmptyNote
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.IconTap
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Placeholder
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings key for the last few searches, newest first. */
private const val RECENT_KEY = "search_recent"

/**
 * The one small 🔎 that opens "Search everything" (Library's header, Today's top). [query]: text to start with.
 */
@Composable
fun SearchEverythingButton(state: AppState, modifier: Modifier = Modifier, query: String = "") {
    IconTap("Search everything", modifier, onClick = { state.push(Screen.Search(query)) }) {
        Icon(Icons.Rounded.Search, null, tint = TextMain, modifier = Modifier.size(24.dp))
    }
}

/**
 * 🔎 Search everything: one field that finds anything in the app (games, features, settings, your notes, your play
 * journal, achievements, game news, collections, wishlist and suggestions), grouped by kind, best matches first, with
 * the matching words lit up. Games have Play, Up next and status right on the result.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchEverythingScreen(state: AppState, initial: String = "") {
    val repo = state.repo
    val p = LocalPalette.current
    val games by repo.games.collectAsState()
    val version by repo.version.collectAsState()
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val query = field.text
    fun setQuery(s: String) { field = TextFieldValue(s, TextRange(s.length)) }
    // Back clears what you typed first; a second back leaves.
    BackHandler(enabled = query.isNotEmpty()) { setQuery("") }

    // The app's features, as the index sees them (their names, words and old names).
    val features = remember {
        FEATURES.map { f -> Doc(Kind.FEATURE, f.name, "Open ${f.name}", "${f.words} ${f.oldNames.joinToString(" ")}", ref = f.id, image = f.emoji) }
    }
    // Built off the main thread, and rebuilt a moment after the data settles (a sync bumps the version many times);
    // until then the last index keeps answering, so results never blank out while you type. A bump that didn't touch
    // anything indexed (pinning, marking news seen) gets the same index back: nothing is rebuilt or searched again.
    var built by remember { mutableStateOf(SearchIndex.peek()) }
    LaunchedEffect(games, version) {
        if (built != null) delay(400)
        built = withContext(Dispatchers.IO) { SearchIndex.get(repo, games, features) }
    }
    val parsed = remember(query) { Everything.parse(query) }
    // Searched off the main thread on every change; the previous answer stays on screen until the new one is ready.
    val results by produceState(null as Pair<String, List<Everything.Group>>?, built, query) {
        val b = built ?: return@produceState
        value = withContext(Dispatchers.Default) { query to Everything.search(b.index, parsed) }
    }
    var recent by remember { mutableStateOf(repo.db.strList(RECENT_KEY)) }
    fun saveRecent(q: String = query) {
        val t = q.trim()
        if (t.isEmpty()) return
        recent = (listOf(t) + recent.filter { !it.equals(t, ignoreCase = true) }).take(Everything.RECENT_MAX)
        val keep = recent
        state.scope.launch(Dispatchers.IO) { repo.db.setStrs(RECENT_KEY, keep) }
    }
    var expanded by remember { mutableStateOf(emptySet<Kind>()) }
    LaunchedEffect(parsed.kind, query.isBlank()) { if (query.isBlank()) expanded = emptySet() }
    var sheet by remember { mutableStateOf<StoreHit?>(null) }
    var openCollection by remember { mutableStateOf<String?>(null) }
    val byId = remember(games) { games.associateBy { it.appid } }
    var pins by remember { mutableStateOf(repo.db.intList("up_next").toSet()) }
    LaunchedEffect(version) { pins = withContext(Dispatchers.IO) { repo.db.intList("up_next").toSet() } }

    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    // What tapping a result does: always the place it lives, so the search remembers what you found.
    val open: (Doc) -> Unit = { d ->
        saveRecent()
        when (d.kind) {
            Kind.GAME, Kind.NOTE, Kind.JOURNAL, Kind.ACH -> state.openGame(d.appid, "search:${d.key}")
            Kind.GOAL -> GoalNav.open(state, d.appid, "search:${d.key}")
            Kind.MEMORY -> d.ref.removePrefix("memory:").toLongOrNull()?.let { state.push(Screen.MemoryView(d.appid, it)) }
            Kind.FEATURE -> FEATURES.firstOrNull { it.id == d.ref }?.open?.invoke(state)
            Kind.SETTING -> openSetting(state, d.ref)
            Kind.NEWS -> {
                val (gid, url) = d.ref.split('\n', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                state.openUrl(url)
                state.scope.launch(Dispatchers.IO) { repo.news.markSeen(listOf(gid)); repo.bump() }
            }
            Kind.COLLECTION -> openCollection = if (openCollection == d.ref) null else d.ref
            Kind.STORE -> sheet = built?.store?.get(d.appid)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ state.pop() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = TextMain) }
                OutlinedTextField(field, { field = it }, Modifier.weight(1f).focusRequester(focus), singleLine = true,
                    placeholder = { Text("Search everything", color = Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Muted) },
                    trailingIcon = { if (query.isNotEmpty()) IconTap("Clear search", onClick = { setQuery(""); runCatching { focus.requestFocus() } }) { Icon(Icons.Rounded.Close, null, tint = Muted) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    // "?cozy for 20 minutes": a question for 💬 Ask, not a search.
                    keyboardActions = KeyboardActions(onSearch = { val a = askFromSearch(query); if (a != null) state.push(Screen.Ask(a)) else { saveRecent(); keyboard?.hide() } }),
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedContainerColor = p.card,
                        unfocusedContainerColor = p.card, unfocusedBorderColor = p.line, focusedBorderColor = p.accent, cursorColor = p.accent2))
            }
            val b = built
            val res = results?.takeIf { query.isNotBlank() }
            val list = rememberLazyListState()
            LaunchedEffect(parsed) { if (list.firstVisibleItemIndex > 0) list.scrollToItem(0) }
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val ask = askFromSearch(query)
                when {
                    ask != null -> item(key = "ask") { AskRoute(ask) { state.push(Screen.Ask(ask)) } }
                    query.isBlank() -> item(key = "start") {
                        StartPage(recent, b?.index, onPick = { setQuery(it); saveRecent(it) }, onOp = { setQuery("${it.op}: ") },
                            onClear = { recent = emptyList(); state.scope.launch(Dispatchers.IO) { repo.db.setStrs(RECENT_KEY, emptyList()) } })
                    }
                    b == null || res == null -> items(4, key = { "ph$it" }) { Placeholder(76.dp, radius = 18.dp) }
                    else -> {
                        val groups = res.second
                        // Narrow it to one kind (or back to everything): the same as typing "notes:" in front.
                        item(key = "kinds") {
                            Row(Modifier.fadingHScroll().padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Chip("All", parsed.kind == null) { setQuery(Everything.withKind(query, null)) }
                                groups.forEach { g -> if (parsed.kind == null || parsed.kind == g.kind) Chip("${g.kind.emoji} ${g.kind.title} ${g.total}", parsed.kind == g.kind) {
                                    setQuery(Everything.withKind(query, if (parsed.kind == g.kind) null else g.kind)) } }
                            }
                        }
                        if (groups.isEmpty()) item(key = "none") {
                            val k = parsed.kind
                            EmptyNote("🔍", if (k != null && parsed.words.isEmpty()) "No ${k.title.lowercase()} yet."
                                else "Nothing for “${Everything.withKind(query, null).trim()}”${if (k != null) " in ${k.title.lowercase()}" else ""}. Try fewer letters.",
                                action = if (k != null) "Search everything instead" else null, onAction = { setQuery(Everything.withKind(query, null)) })
                        }
                        groups.forEach { g ->
                            val all = parsed.kind != null || g.kind in expanded
                            val shown = if (all) g.hits else g.hits.take(if (g.kind == Kind.GAME) Everything.FIRST_SHOWN + 1 else Everything.FIRST_SHOWN)
                            item(key = "h:${g.kind}") { GroupHeader(g) }
                            items(shown, key = { "r:${it.doc.key}" }, contentType = { it.doc.kind }) { h ->
                                ResultRow(state, h.doc, parsed, byId[h.doc.appid], h.doc.appid in pins, open,
                                    onPin = { a ->
                                        val now = a !in pins
                                        pins = if (now) pins + a else pins - a
                                        saveRecent()
                                        state.scope.launch(Dispatchers.IO) { repo.toggleUpNext(a) }
                                        state.toast(if (now) "📌 On Up next. It'll be your pick on Today." else "Taken off Up next.")
                                    }, collectionOpen = openCollection == h.doc.ref && h.doc.kind == Kind.COLLECTION)
                            }
                            if (!all && g.total > shown.size) item(key = "more:${g.kind}") {
                                MoreLink("Show ${minOf(g.total, Everything.GROUP_MAX) - shown.size} more ${g.kind.title.lowercase()}") { expanded = expanded + g.kind }
                            } else if (all && g.total > g.hits.size) item(key = "cap:${g.kind}") {
                                Text("The best ${g.hits.size} of ${g.total}. Type a little more to narrow it down.", color = Muted, style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
                            }
                        }
                    }
                }
            }
        }
        sheet?.let { h -> PriceSheet(state, h) { sheet = null } }
    }
}

/** A search starting with "?" is a question for 💬 Ask: one row that asks it. */
@Composable
private fun AskRoute(ask: String, onAsk: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.accent.copy(alpha = if (p.light) 0.12f else 0.22f))
        .border(1.dp, p.accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
        .semantics(mergeDescendants = true) { role = androidx.compose.ui.semantics.Role.Button }.pressable(onAsk).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(feature("ask").emoji, fontSize = 26.sp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (ask.isBlank()) "Ask for a game" else "Ask: “$ask”", color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (ask.isBlank()) "Type what you're in the mood for after the ?" else "One game that fits, with why", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Text("›", color = Muted, fontSize = 22.sp)
    }
}

/** What Settings rows open: their own screen where there is one, else Settings with a note of where to look. */
private fun openSetting(state: AppState, id: String) {
    val row = Everything.SETTINGS.firstOrNull { it.id == id }
    when (id) {
        "account" -> state.push(Screen.Setup)
        "whatsnew" -> state.scope.launch {
            val log = withContext(Dispatchers.IO) { runCatching { state.context.assets.open("changelog.md").bufferedReader().readText() }.getOrDefault("") }
            val all = com.emotionalleaves.gamelibrary.domain.Changelog.parse(log).take(8)
            if (all.isNotEmpty()) state.celebrations += com.emotionalleaves.gamelibrary.ui.Celebration.WhatsNew(all, lately = true)
        }
        else -> { state.go(4); if (row != null) state.toast("In Settings: look for ${row.section}.") }
    }
}

/** Settings that are a plain on/off switch, flipped right on the result: (is it on now, flip it). */
private fun settingSwitch(state: AppState, id: String): Pair<Boolean, (Boolean) -> Unit>? {
    val db = state.repo.db
    return when (id) {
        "simple_mode" -> db.bool("simple_mode") to { on -> db.set("simple_mode", on); state.repo.bump() }
        "calm_visuals" -> state.calm to { on -> db.set("calm_visuals", on); state.calm = on }
        "sound" -> db.bool("sound", true) to { on -> db.set("sound", on); state.sfx.enabled = on }
        "pet" -> !db.bool("pet_hidden") to { on -> db.set("pet_hidden", !on); state.repo.bump() }
        else -> null
    }
}

// ------------------------------------------------------------------ the start page (nothing typed yet)
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StartPage(recent: List<String>, index: Everything.Index?, onPick: (String) -> Unit, onOp: (Kind) -> Unit, onClear: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Games, your notes, achievements, news, settings… all in one place.", color = Muted, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        if (recent.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recent", style = MaterialTheme.typography.titleMedium, color = TextMain, modifier = Modifier.weight(1f).semantics { heading() })
                Text("Clear", color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).semantics { role = Role.Button; contentDescription = "Clear recent searches" }
                        .pressable(onClear).padding(horizontal = 10.dp, vertical = 12.dp))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recent.forEach { r -> Chip("🕘 $r", false) { onPick(r) } }
            }
        }
        val ideas = index?.suggestions.orEmpty().ifEmpty { listOf("cozy", "co-op") }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Try", style = MaterialTheme.typography.titleMedium, color = TextMain, modifier = Modifier.semantics { heading() })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ideas.forEach { s -> Chip(s, false) { onPick(s) } }
                // "?" asks for a pick in your own words (💬 Ask) instead of searching.
                Chip("💬 ? something cozy for 30 min", false) { onPick("? something cozy for 30 min") }
            }
        }
        // Each kind on its own: "notes:" lists every note, "notes: boss" only those about bosses.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Only look in…", style = MaterialTheme.typography.titleMedium, color = TextMain, modifier = Modifier.semantics { heading() })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Kind.entries.filter { it != Kind.GAME && it != Kind.FEATURE && (index == null || index.count(it) > 0) }.forEach { k ->
                    Chip("${k.emoji} ${k.title}", false) { onOp(k) }
                }
            }
            Text("Tip: type “notes:”, “ach:” or “news:” before a word to look only there, or start with “?” to ask for a pick.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ------------------------------------------------------------------ results
@Composable
private fun GroupHeader(g: Everything.Group) {
    val close = g.hits.first().rank >= Everything.FUZZY_RANK
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp).semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(g.kind.emoji, fontSize = 18.sp)
        Text(g.kind.title, style = MaterialTheme.typography.titleMedium, color = TextMain, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (close) "${g.total} · close matches" else "${g.total}", color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun MoreLink(text: String, onClick: () -> Unit) {
    Text("$text  ›", color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).semantics { role = Role.Button }.pressable(onClick).heightIn(min = 44.dp)
            .padding(horizontal = 6.dp, vertical = 12.dp))
}

/** [text] with the parts that match the search lit up. */
@Composable
private fun Lit(text: String, q: Everything.Query, style: TextStyle, color: Color, maxLines: Int, modifier: Modifier = Modifier) {
    val accent = LocalPalette.current.accent2
    // On a white card a faint wash disappears: the light mode gets a firmer one (the ink is already deepened to read).
    val wash = if (LocalPalette.current.light) 0.2f else 0.16f
    val shown = remember(text, q, accent) {
        val ranges = Everything.highlight(text, q)
        if (ranges.isEmpty()) AnnotatedString(text) else buildAnnotatedString {
            append(text)
            val lit = SpanStyle(color = accent, fontWeight = FontWeight.Bold, background = accent.copy(alpha = wash))
            ranges.forEach { r -> addStyle(lit, r.first, (r.last + 1).coerceAtMost(text.length)) }
        }
    }
    Text(shown, color = color, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
private fun ResultRow(state: AppState, d: Doc, q: Everything.Query, game: GameView?, pinned: Boolean, open: (Doc) -> Unit, onPin: (Int) -> Unit,
                     collectionOpen: Boolean) {
    val p = LocalPalette.current
    Glass(padding = 10.dp, onClick = { open(d) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Thumb(d, game?.name ?: d.title)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                when (d.kind) {
                    Kind.NOTE, Kind.JOURNAL -> {
                        val ex = remember(d.title, q) { Everything.excerpt(d.title, q) }
                        Lit("“$ex”", q, MaterialTheme.typography.bodyMedium, TextMain, 3)
                    }
                    else -> Lit(d.title, q, MaterialTheme.typography.titleSmall, TextMain, 2)
                }
                if (d.detail.isNotBlank()) {
                    val ex = remember(d.detail, q) { Everything.excerpt(d.detail, q, 90) }
                    Lit(ex, q, MaterialTheme.typography.bodySmall, Muted, 2)
                }
                if (d.sub.isNotBlank()) Text(d.sub, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (d.kind == Kind.SETTING) settingSwitch(state, d.ref)?.let { (on0, flip) ->
                var on by remember(d.ref) { mutableStateOf(on0) }
                Switch(on, { v -> on = v; state.scope.launch(Dispatchers.IO) { flip(v) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = Color.White))
            }
            if (d.kind == Kind.FEATURE || (d.kind == Kind.SETTING && settingSwitch(state, d.ref) == null)) Text("›", color = Muted, fontSize = 22.sp)
        }
        if (d.kind == Kind.GAME && game != null) GameActions(state, game, pinned, onPin)
        if (d.kind == Kind.COLLECTION && collectionOpen) CollectionPeek(state, d.ref)
    }
}

/** The picture at the start of a result: the game's cover, an achievement's icon, or a feature's emoji. */
@Composable
private fun Thumb(d: Doc, name: String) {
    val p = LocalPalette.current
    val w: Dp = 44.dp
    when {
        d.kind == Kind.FEATURE || d.kind == Kind.SETTING || d.kind == Kind.COLLECTION ->
            Box(Modifier.size(w).clip(CircleShape).background(Brush.linearGradient(listOf(p.cardHi, p.card))).border(1.dp, p.line.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center) {
                Text(if (d.kind == Kind.COLLECTION) d.image.ifEmpty { "📁" } else d.image, fontSize = 22.sp)
            }
        d.kind == Kind.MEMORY && d.image.isNotBlank() -> Box(Modifier.size(w).clip(RoundedCornerShape(10.dp)).background(p.cardHi)) {
            coil3.compose.AsyncImage(java.io.File(d.image), d.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        d.kind == Kind.ACH && d.image.isNotBlank() -> Box(Modifier.size(w).clip(RoundedCornerShape(10.dp)).background(p.cardHi)) {
            coil3.compose.AsyncImage(d.image, d.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        d.appid > 0 -> Cover(d.appid, name, Modifier.size(w, w * 1.5f).coverSource(d.appid, 8.dp, "search:${d.key}"), radius = 8.dp)
        else -> Box(Modifier.size(w).clip(CircleShape).background(p.cardHi), contentAlignment = Alignment.Center) { Text(d.kind.emoji, fontSize = 20.sp) }
    }
}

/** Play, Up next and status, right on a game's result (the same actions as its long-press menu). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameActions(state: AppState, g: GameView, pinned: Boolean, onPin: (Int) -> Unit) {
    val p = LocalPalette.current
    var menu by remember { mutableStateOf(false) }
    FlowRow(Modifier.fillMaxWidth().padding(start = 56.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pill("▶ Play", Brush.horizontalGradient(listOf(p.accent, p.accentDeep)), Color.White) { state.push(Screen.Play(null, g.appid)) }
        Pill(if (pinned) "📌 On Up next" else "📌 Up next", Brush.linearGradient(listOf(p.cardHi, p.cardHi)), if (pinned) p.accent2 else TextMain) { onPin(g.appid) }
        Box {
            Pill("${g.status ?: "Backlog"} ▾", Brush.linearGradient(listOf(p.cardHi, p.cardHi)), TextMain, "Status: ${g.status ?: "Backlog"}. Change it") { menu = true }
            DropdownMenu(menu, { menu = false }, containerColor = p.surface) {
                Logic.STATUSES.forEach { s ->
                    DropdownMenuItem(text = { Text(if (s == (g.status ?: "Backlog")) "✓ $s" else s, color = TextMain) }, onClick = {
                        menu = false
                        if (s != (g.status ?: "Backlog")) setGameStatus(state, g, s)
                    })
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, bg: Brush, fg: Color, description: String? = null, onClick: () -> Unit) {
    Text(text, color = fg, style = MaterialTheme.typography.labelMedium, maxLines = 1,
        modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(bg)
            .semantics { role = Role.Button; if (description != null) contentDescription = description }.pressable(onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp))
}

/** A collection's games, opened in place under its result, with a spin of just those. */
@Composable
private fun CollectionPeek(state: AppState, name: String) {
    val games by state.repo.games.collectAsState()
    // A ✨ smart collection's ref is "smart:<id>": its games are worked out from its rules.
    val smartId = name.removePrefix(com.emotionalleaves.gamelibrary.data.SearchIndex.SMART_REF).takeIf { it != name }
    val list by rememberIO(name to games, emptyList<GameView>()) {
        if (smartId != null) state.repo.smart.results(games, state.gfn, state.boost)[smartId].orEmpty()
        else { val byId = games.associateBy { it.appid }; state.repo.collections()[name].orEmpty().mapNotNull { byId[it] } }
    }
    if (list.isEmpty()) { Text(if (smartId != null) "Nothing matches its rules right now." else "Nothing in it yet. Long-press any game → Add to a collection.", color = Muted, style = MaterialTheme.typography.bodySmall); return }
    androidx.compose.runtime.CompositionLocalProvider(com.emotionalleaves.gamelibrary.ui.LocalCoverSlot provides "collection:$name") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list.take(20), key = { it.appid }) { g -> CoverTile(state, g, 84.dp) }
        }
    }
    if (list.size >= 2) Row {
        Spacer(Modifier.width(0.dp))
        Chip("🎡 Spin this collection", true) { state.push(Screen.Play(if (smartId != null) "smart:$smartId" else "coll:$name", null)) }
        if (smartId != null) { Spacer(Modifier.width(8.dp)); Chip("✨ Open ›", false) { state.push(Screen.SmartCollection(smartId)) } }
    }
}
