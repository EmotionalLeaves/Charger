package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.SmartCollections
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Cond
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Kind
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Match
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Smart
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.ButtonPair
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.EmptyNote
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.LocalCoverSlot
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * ✨ Smart collections: shelves that fill themselves from a few rules. Three screens: your smart collections and the
 * ready-made ones (add in one tap), one collection's games, and the rule editor ("Games [in Roguelikes] and
 * [never played]") with a live preview. Everything is worked out off the main thread (see SmartStore).
 */

/** The small "✨" mark that tells a smart collection from one you fill by hand. [compact]: just the sparkle (busy rows). */
@Composable
fun SmartBadge(modifier: Modifier = Modifier, compact: Boolean = false) {
    val p = LocalPalette.current
    Text(if (compact) "✨" else "✨ Smart", color = p.accent2, style = MaterialTheme.typography.labelSmall, maxLines = 1,
        modifier = modifier.semantics { contentDescription = "Smart collection" }.clip(RoundedCornerShape(8.dp)).background(p.accent2.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp))
}

/** Your smart collections and what's in each, from [games] (worked out off the main thread, shared with every screen). */
@Composable
internal fun rememberSmart(state: AppState, games: List<GameView>): Pair<List<Smart>, Map<String, List<GameView>>> {
    val version by state.repo.version.collectAsState()
    val r by rememberIO(listOf(games, version, state.gfn, state.boost), emptyList<Smart>() to emptyMap<String, List<GameView>>()) {
        state.repo.smart.results(games, state.gfn, state.boost).let { state.repo.smart.all() to it }
    }
    return r
}

// ------------------------------------------------------------------ yours + ready-made
@Composable
fun SmartCollectionsScreen(state: AppState) {
    val games by state.repo.games.collectAsState()
    val (mine, inEach) = rememberSmart(state, games)
    var busy by remember { mutableStateOf(false) }
    // How many games each ready-made one would hold right now, so you can see it's worth a tap.
    val templateCounts by rememberIO(games to state.gfn, emptyMap<String, Int>()) {
        val all = SmartCollections.TEMPLATES.map { it.smart }
        val f = state.repo.smart.facts(all, state.gfn, state.boost)
        all.associate { it.template.orEmpty() to SmartCollections.evaluate(it, games, f).size }
    }
    val added = remember(mine) { mine.mapNotNull { it.template }.toSet() }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("smart").title)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "intro") {
                Text("Shelves that fill themselves from a few rules. They sit in your Library with the others, and the wheel can spin them.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            if (mine.isNotEmpty()) item(key = "h:mine") { Text("Yours", color = TextMain, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp)) }
            items(mine, key = { "s:" + it.id }) { s ->
                SmartRow(s.emoji, s.name, SmartCollections.sentence(s), inEach[s.id]?.size, null) { state.push(Screen.SmartCollection(s.id)) }
            }
            item(key = "new") { PrimaryButton("＋ Make your own", Modifier.fillMaxWidth().padding(top = 4.dp)) { state.push(Screen.SmartEdit(null)) } }
            item(key = "h:ready") {
                Column(Modifier.padding(top = 10.dp)) {
                    Text("Ready-made", color = TextMain, style = MaterialTheme.typography.titleMedium)
                    Text("One tap adds it. You can change its rules after.", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
            items(SmartCollections.TEMPLATES, key = { "t:" + it.key }) { t ->
                val has = t.key in added
                SmartRow(t.smart.emoji, t.smart.name, t.blurb, templateCounts[t.key], if (has) "✓ Added" else "＋ Add") {
                    if (has) { mine.firstOrNull { it.template == t.key }?.let { state.push(Screen.SmartCollection(it.id)) }; return@SmartRow }
                    if (busy) return@SmartRow
                    busy = true
                    state.scope.launch {
                        val s = withContext(Dispatchers.IO) { state.repo.smart.addTemplate(t.key) }
                        busy = false
                        if (s != null) state.toast("${s.title} is on your Library shelf now.")
                    }
                }
            }
        }
    }
}

/** One smart collection (or ready-made one) as a row: emoji, name, what it holds, a count, and an optional action. */
@Composable
private fun SmartRow(emoji: String, name: String, line: String, count: Int?, action: String?, onClick: () -> Unit) {
    val p = LocalPalette.current
    Glass(Modifier.fillMaxWidth(), padding = 12.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(p.cardHi), contentAlignment = Alignment.Center) { Text(emoji, fontSize = 22.sp) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(line, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (count != null) Text("$count game${if (count == 1) "" else "s"} right now", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            Text(action ?: "›", color = if (action != null) p.accent2 else Muted, style = if (action != null) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleLarge,
                maxLines = 1)
        }
    }
}

// ------------------------------------------------------------------ one collection
@Composable
fun SmartCollectionScreen(state: AppState, id: String) {
    val games by state.repo.games.collectAsState()
    val (mine, inEach) = rememberSmart(state, games)
    val s = mine.firstOrNull { it.id == id }
    val list = inEach[id].orEmpty()
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, s?.title ?: "✨ Smart collection") {
            if (s != null) com.emotionalleaves.gamelibrary.ui.IconTap("Edit the rules", onClick = { state.push(Screen.SmartEdit(id)) }) { Text("✏️", fontSize = 20.sp) }
        }
        if (s == null) {
            // Still loading, or it was just deleted.
            if (mine.isNotEmpty() || inEach.isNotEmpty()) EmptyNote("✨", "This smart collection isn't there any more.", Modifier.padding(16.dp), "Back") { state.pop() }
            return@Column
        }
        CompositionProvide("smart:$id") {
            GameGrid(state, list, "Nothing matches these rules right now. They fill in by themselves as your library changes.", emptyEmoji = "✨",
                onEmpty = "Change the rules" to { state.push(Screen.SmartEdit(id)) }) {
                Glass(Modifier.fillMaxWidth(), padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${list.size} game${if (list.size == 1) "" else "s"}", color = TextMain, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        SmartBadge()
                    }
                    Text(SmartCollections.sentence(s) + ". Order: " + s.sort.label.lowercase() + (if (s.limit > 0) ", at most ${s.limit}." else "."), color = Muted, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (list.size >= 2) Chip("🎡 Spin these", true) { state.push(Screen.Play("smart:$id", null)) }
                        Chip("✏️ Edit rules", false) { state.push(Screen.SmartEdit(id)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompositionProvide(slot: String, content: @Composable () -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(LocalCoverSlot provides slot, content = content)

// ------------------------------------------------------------------ the editor
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartEditScreen(state: AppState, id: String?) {
    val p = LocalPalette.current
    val games by state.repo.games.collectAsState()
    // The saved one (read off the main thread), then your changes on top of it.
    val saved by rememberIO(id, null as Smart?) { id?.let { state.repo.smart.get(it) } }
    var draft by remember(id) { mutableStateOf(if (id == null) Smart("", "", "✨") else null as Smart?) }
    androidx.compose.runtime.LaunchedEffect(saved) { if (draft == null) draft = saved }
    var editing by remember { mutableStateOf<Int?>(null) }   // which rule's sheet is open (-1: a new one)
    val d = draft
    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenBar(state, if (id == null) "✨ New smart collection" else "✨ Change the rules")
        if (d == null) return@Column
        // What it would hold, as you edit: worked out off the main thread from the whole library.
        val preview by rememberIO(d to games, null as List<GameView>?) {
            SmartCollections.evaluate(d, games, state.repo.smart.facts(listOf(d), state.gfn, state.boost))
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "name") {
                Glass(Modifier.fillMaxWidth(), padding = 14.dp) {
                    OutlinedTextField(d.name, { draft = d.copy(name = it.take(40)) }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text("Name it, like \"Rainy Sunday\"", color = Muted) }, shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedBorderColor = p.accent,
                            unfocusedBorderColor = p.line, cursorColor = p.accent2))
                    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmartCollections.EMOJIS.forEach { e ->
                            val on = d.emoji == e
                            Box(Modifier.size(44.dp).clip(CircleShape).background(if (on) p.accent.copy(alpha = 0.35f) else p.cardHi)
                                .border(if (on) 1.5.dp else 0.dp, if (on) p.accent else p.cardHi, CircleShape)
                                .semantics { role = Role.RadioButton; selected = on; contentDescription = "Emoji $e" }.pressable { draft = d.copy(emoji = e) },
                                contentAlignment = Alignment.Center) { Text(e, fontSize = 20.sp) }
                        }
                    }
                }
            }
            item(key = "rules") {
                Glass(Modifier.fillMaxWidth(), padding = 14.dp) {
                    Text("Which games?", color = TextMain, style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Word("Games")
                        if (d.conds.isEmpty()) Word("(every one, for now)")
                        d.conds.forEachIndexed { i, c ->
                            if (i > 0) Word(if (d.match == Match.ALL) "and" else "or")
                            RulePill(SmartCollections.phrase(c)) { editing = i }
                        }
                        RulePill("＋ add a rule", add = true) { editing = -1 }
                    }
                    if (d.conds.size >= 2) Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Every rule matches", d.match == Match.ALL) { draft = d.copy(match = Match.ALL) }
                        Chip("Any rule is enough", d.match == Match.ANY) { draft = d.copy(match = Match.ANY) }
                    }
                }
            }
            item(key = "order") {
                Glass(Modifier.fillMaxWidth(), padding = 14.dp) {
                    Text("In what order?", color = TextMain, style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmartCollections.Sort.entries.forEach { so -> Chip(so.label, d.sort == so) { draft = d.copy(sort = so) } }
                    }
                    Text("How many?", color = TextMain, style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmartCollections.LIMIT_OPTIONS.forEach { n -> Chip(if (n == 0) "All of them" else "Top $n", d.limit == n) { draft = d.copy(limit = n) } }
                    }
                }
            }
            item(key = "preview") {
                Glass(Modifier.fillMaxWidth(), padding = 14.dp) {
                    val n = preview?.size
                    Text(when (n) { null -> "Looking…"; 0 -> "No games match right now"; 1 -> "1 game matches"; else -> "$n games match" },
                        color = TextMain, style = MaterialTheme.typography.titleSmall)
                    val shown = preview.orEmpty()
                    if (shown.isNotEmpty()) CompositionProvide("smartedit") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(shown.take(15), key = { it.appid }) { g -> Cover(g.appid, g.name, Modifier.size(56.dp, 84.dp), radius = 8.dp) }
                        }
                    }
                    else if (n == 0) Text("That's fine: it fills in by itself when a game starts to match.", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        // The one obvious next step, always in reach.
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ButtonPair({ m ->
                if (id != null) SoftButton("Delete", m) {
                    state.scope.launch {
                        val gone = withContext(Dispatchers.IO) { state.repo.smart.delete(id) } ?: return@launch
                        state.pop(); if (state.stack.lastOrNull() == Screen.SmartCollection(id)) state.pop()
                        state.toast("Deleted ${gone.second.title} (your games are untouched).") {
                            state.scope.launch(Dispatchers.IO) { state.repo.smart.restore(gone.first, gone.second) }
                        }
                    }
                } else SoftButton("Cancel", m) { state.pop() }
            }, { m ->
                PrimaryButton("Save", m) {
                    val toSave = d.copy(name = d.name.trim().ifEmpty { d.conds.firstOrNull()?.let { SmartCollections.phrase(it).replaceFirstChar { c -> c.uppercase() } } ?: "Smart collection" })
                    state.scope.launch {
                        val s = withContext(Dispatchers.IO) { state.repo.smart.save(if (toSave.id.isEmpty()) toSave.copy(id = state.repo.smart.newId()) else toSave) }
                        state.pop()
                        if (id == null) { state.push(Screen.SmartCollection(s.id)); state.toast("${s.title} is on your Library shelf now.") }
                    }
                }
            })
        }
    }
    val e = editing
    if (e != null && d != null) {
        val libGenres = remember(games) { (games.groupingBy { it.group }.eachCount() + games.groupingBy { it.root }.eachCount()).entries.sortedByDescending { it.value }.map { it.key }.filter { it.isNotBlank() } }
        val libTags = remember(games) { games.flatMap { it.tags.take(12) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
        RuleDialog(d.conds.getOrNull(e), libGenres, libTags, onRemove = if (e >= 0) ({ draft = d.copy(conds = d.conds.filterIndexed { i, _ -> i != e }); editing = null }) else null,
            onClose = { editing = null }) { c ->
            draft = d.copy(conds = if (e >= 0) d.conds.mapIndexed { i, old -> if (i == e) c else old } else d.conds + c)
            editing = null
        }
    }
}

@Composable
private fun Word(t: String) = Text(t, color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 9.dp))

/** A rule in the sentence: tap to change it. */
@Composable
private fun RulePill(text: String, add: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(text, color = if (add) p.accent2 else TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp))
            .background(if (add) p.card.copy(alpha = 0.6f) else p.accent.copy(alpha = 0.22f))
            .border(1.dp, if (add) p.line else p.accent.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .semantics { role = Role.Button }.pressable(onClick).padding(horizontal = 12.dp, vertical = 10.dp))
}

/** Pick what a rule looks at, then its choices. [start] null: a new rule. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleDialog(start: Cond?, genres: List<String>, tags: List<String>, onRemove: (() -> Unit)?, onClose: () -> Unit, onDone: (Cond) -> Unit) {
    val p = LocalPalette.current
    var c by remember { mutableStateOf(start) }
    var tagQuery by remember { mutableStateOf("") }
    // Its own width (not the platform's dialog width): a sheet whose rows wrap can't make the window measure itself twice over.
    Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 24.dp).widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.surface)
            .verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val cur = c
            if (cur == null) {
                Text("Add a rule", color = TextMain, style = MaterialTheme.typography.titleLarge)
                Text("What should it look at?", color = Muted, style = MaterialTheme.typography.bodySmall)
                Kind.entries.forEach { k ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).semantics { role = Role.Button }
                        .pressable { c = Cond(k, defaultValues(k), if (k.usesDays) 30 else 0) }.padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(k.emoji, fontSize = 20.sp)
                        Text(k.label, color = TextMain, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text("›", color = Muted)
                    }
                }
                SoftButton("Cancel", Modifier.fillMaxWidth()) { onClose() }
                return@Column
            }
            Text("${cur.kind.emoji} ${cur.kind.label}", color = TextMain, style = MaterialTheme.typography.titleLarge)
            Text("Games " + SmartCollections.phrase(cur), color = p.accent2, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (cur.kind.usesDays) "Within" else "Is", !cur.not) { c = cur.copy(not = false) }
                Chip(if (cur.kind.usesDays) "Not within" else "Is not", cur.not) { c = cur.copy(not = true) }
            }
            fun toggle(v: String) { c = cur.copy(values = if (v in cur.values) cur.values - v else cur.values + v) }
            @Composable fun choices(opts: List<Pair<String, String>>) = FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                opts.forEach { (k, label) -> Chip(label, k in cur.values) { toggle(k) } }
            }
            when (cur.kind) {
                Kind.GENRE -> choices(genres.take(30).map { it to it })
                Kind.TAG -> {
                    OutlinedTextField(tagQuery, { tagQuery = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Find a tag…", color = Muted) },
                        shape = RoundedCornerShape(14.dp), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain,
                            focusedBorderColor = p.accent, unfocusedBorderColor = p.line, cursorColor = p.accent2))
                    val q = tagQuery.trim().lowercase()
                    val shown = (cur.values + tags.filter { q.isEmpty() || it.lowercase().contains(q) }).distinct().take(if (q.isEmpty()) 30 else 40)
                    choices(shown.map { it to it })
                    if (shown.isEmpty() && q.isNotEmpty()) Chip("Use \"${tagQuery.trim()}\"", false) { toggle(tagQuery.trim()) }
                }
                Kind.STATUS -> choices(SmartCollections.STATUS_OPTIONS)
                Kind.PLAYTIME -> choices(SmartCollections.PLAYTIME_OPTIONS)
                Kind.ACHIEVEMENTS -> {
                    choices(SmartCollections.ACH_OPTIONS)
                    Text("Only games whose achievements have been checked count.", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                Kind.SETUP -> choices(SmartCollections.SETUP_OPTIONS)
                Kind.CLOUD -> choices(SmartCollections.CLOUD_OPTIONS)
                Kind.PLAYED, Kind.ADDED -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmartCollections.DAY_OPTIONS.forEach { n -> Chip("Last " + SmartCollections.days(n), cur.days == n) { c = cur.copy(days = n) } }
                }
                Kind.UP_NEXT, Kind.NOTES, Kind.GOALS -> {}
            }
            val ok = cur.kind.isFlag || (if (cur.kind.usesDays) cur.days > 0 else cur.values.isNotEmpty())
            ButtonPair({ m ->
                if (onRemove != null) SoftButton("Remove rule", m) { onRemove() } else SoftButton("Back", m) { c = null }
            }, { m -> PrimaryButton("Done", m, enabled = ok) { onDone(cur) } })
        }
    }
}

/** A sensible first choice for a new rule, so it does something straight away. */
private fun defaultValues(k: Kind): List<String> = when (k) {
    Kind.PLAYTIME -> listOf("never")
    Kind.ACHIEVEMENTS -> listOf("almost")
    Kind.SETUP -> listOf(com.emotionalleaves.gamelibrary.domain.Setup.SOFA)
    Kind.CLOUD -> listOf("any")
    else -> emptyList()
}
