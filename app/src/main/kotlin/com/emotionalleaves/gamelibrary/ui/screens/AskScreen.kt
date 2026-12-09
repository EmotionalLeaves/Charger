package com.emotionalleaves.gamelibrary.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.domain.Ask
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.EmptyNote
import com.emotionalleaves.gamelibrary.ui.FitText
import com.emotionalleaves.gamelibrary.ui.IconTap
import com.emotionalleaves.gamelibrary.ui.LocalMotion
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.MotionLevel
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.OverArt
import com.emotionalleaves.gamelibrary.ui.Placeholder
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.coverSource
import com.emotionalleaves.gamelibrary.ui.openGame
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Settings key: the last few things you asked, newest first. */
private const val ASK_RECENT = "ask_recent"
private const val ASK_RECENT_MAX = 3

/** [Ask.answer]'s note for an empty library. */
private const val NOTHING_YET = "Nothing to pick from yet."

/** One answer, with what it was the answer to (so a slow one can't land on a newer question). */
private class AskResult(val asked: String, val query: Ask.Query, val answer: Ask.Answer)

/** The text after a leading "?" in Search everything (null: not an ask). */
fun askFromSearch(query: String): String? = query.trimStart().takeIf { it.startsWith("?") }?.removePrefix("?")?.trim()

/**
 * 💬 Ask: tell it what you're in the mood for (typed, or said with the phone's own voice typing) and get one game,
 * with why it fits, a big Play, "Another", "Not this one" and two quiet alternates. What it understood shows as chips
 * you can tap away. Reading and ranking happen off the main thread; nothing leaves the phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskScreen(state: AppState, initial: String = "") {
    val repo = state.repo
    val p = LocalPalette.current
    val games by repo.games.collectAsState()
    val version by repo.version.collectAsState()
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    var asked by rememberSaveable { mutableStateOf(initial.trim()) }
    // Chips tapped away, one per line (a plain string survives the process being recreated).
    var removed by rememberSaveable { mutableStateOf("") }
    var turn by rememberSaveable { mutableIntStateOf(0) }
    var prefer by rememberSaveable { mutableStateOf<Int?>(null) }
    var shown by remember { mutableStateOf<Int?>(null) }
    var skip by remember { mutableStateOf(emptySet<Int>()) }
    val snoozed by rememberIO(version, emptySet<Int>()) { repo.snoozed() }
    var recent by remember { mutableStateOf(emptyList<String>()) }
    androidx.compose.runtime.LaunchedEffect(Unit) { recent = withContext(Dispatchers.IO) { repo.db.strList(ASK_RECENT) } }
    val sessionMinutes by rememberIO(Unit, 15) { repo.db.int("session_minutes", 15) }
    val pool = remember(games, state.cloudMode, state.gfn, state.boost) { state.cloudFilter(games) }
    // Every way of saying each game's name ("like Hades"), worked out once per library, off the main thread.
    val names = remember(games) { lazy { Ask.Names(games) } }
    val keyboard = LocalSoftwareKeyboardController.current
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    // "Ask something else" puts the cursor straight back in the box (with the keyboard up), ready to type.
    var refocus by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(refocus) { if (refocus > 0) { runCatching { focus.requestFocus() }; keyboard?.show() } }

    val result by produceState(null as AskResult?, asked, removed, turn, prefer, skip, snoozed, pool) {
        if (asked.isBlank()) { value = null; return@produceState }
        val text = asked; val prev = shown
        value = withContext(Dispatchers.Default) {
            var q = Ask.parse(text, names.value)
            removed.split('\n').filter { it.isNotEmpty() }.forEach { q = Ask.without(q, it) }
            AskResult(text, q, Ask.answer(pool, q, ProgressStore.now(), LocalDate.now().toEpochDay(), turn, prev, prefer, snoozed + skip))
        }
    }

    fun submit(text: String) {
        val t = text.trim()
        field = TextFieldValue(t, TextRange(t.length))
        keyboard?.hide()
        if (t.isEmpty()) return
        asked = t; removed = ""; turn = 0; prefer = null; shown = null
        recent = (listOf(t) + recent.filter { !it.equals(t, ignoreCase = true) }).take(ASK_RECENT_MAX)
        val keep = recent
        state.scope.launch(Dispatchers.IO) { repo.db.setStrs(ASK_RECENT, keep) }
    }

    // Voice: the phone's own speech recogniser (it asks for the microphone itself, so this app needs no permission).
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        state.externalPending = false
        res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { submit(it) }
    }
    val listen: () -> Unit = {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "What are you in the mood for?")
        try { state.launchingExternal(); speech.launch(i) }
        catch (e: ActivityNotFoundException) { state.externalPending = false; state.toast("This phone has no voice typing here. Your keyboard's mic works too.") }
        catch (e: SecurityException) { state.externalPending = false; state.toast("Voice typing isn't available right now. Typing works just as well.") }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenBar(state, "💬 Ask")
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = PAGE, end = PAGE, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item(key = "field") {
                OutlinedTextField(field, { field = it }, Modifier.fillMaxWidth().focusRequester(focus),
                    placeholder = { Text("Type or say it", color = Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        if (field.text.isNotBlank()) IconTap("Ask", onClick = { submit(field.text) }) { Icon(Icons.AutoMirrored.Rounded.Send, null, tint = p.accent2) }
                        else IconTap("Say it", onClick = listen) { Icon(Icons.Rounded.Mic, null, tint = p.accent2) }
                    },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit(field.text) }),
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedContainerColor = p.card,
                        unfocusedContainerColor = p.card, unfocusedBorderColor = p.line, focusedBorderColor = p.accent, cursorColor = p.accent2))
            }
            val r = result?.takeIf { it.asked == asked && asked.isNotBlank() }
            when {
                asked.isBlank() -> item(key = "hello") {
                    AskHello(recent, onExample = { submit(it) }, onMic = listen)
                }
                // The size of the pick card that's coming (art at 16:10 plus its words and buttons), so nothing jumps when it lands.
                r == null -> item(key = "loading") {
                    val w = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - PAGE * 2
                    Placeholder(w * 10f / 16f + 220.dp, radius = 28.dp)
                }
                else -> {
                    item(key = "chips") {
                        AskChips(Ask.chips(r.query)) { id -> removed = removed + id + "\n"; turn = 0; prefer = null }
                    }
                    val pick = r.answer.pick
                    if (pick == null) item(key = "none") {
                        // Only suggest tapping a chip away when there's a chip to tap (an empty library isn't fixed that way).
                        val hasChips = Ask.chips(r.query).isNotEmpty()
                        val note = r.answer.notes.firstOrNull() ?: "Nothing fits all of that."
                        EmptyNote("🤔", when {
                            note == NOTHING_YET -> "$note Once your library syncs, ask again."
                            hasChips -> "$note Try tapping a chip away."
                            else -> note
                        })
                    } else {
                        item(key = "pick") {
                            val motion = LocalMotion.current
                            AnimatedContent(pick, transitionSpec = {
                                (if (motion == MotionLevel.Off) EnterTransition.None togetherWith ExitTransition.None
                                else fadeIn(tween(260)) togetherWith fadeOut(tween(140))).using(null)
                            }, contentKey = { it.game.appid }, label = "ask-pick") { shownPick ->
                                AskPickCard(state, shownPick, r.query.minutes?.takeIf { it <= 240 } ?: sessionMinutes,
                                    onPlay = { state.push(Screen.Play(null, shownPick.game.appid, r.query.minutes?.takeIf { it <= 240 })) },
                                    onAnother = { shown = shownPick.game.appid; prefer = null; turn++ },
                                    onNotThis = {
                                        val g = shownPick.game
                                        skip = skip + g.appid; prefer = null
                                        state.scope.launch(Dispatchers.IO) { repo.snooze(g.appid) }
                                        state.toast("Okay, ${g.name} rests for a week.") { skip = skip - g.appid; state.scope.launch(Dispatchers.IO) { repo.unsnooze(g.appid) } }
                                    })
                            }
                        }
                        r.answer.notes.forEachIndexed { i, n -> item(key = "note$i") { Text(n, color = Muted, style = HomeType.meta) } }
                        if (r.answer.alternates.isNotEmpty()) {
                            item(key = "or") { HomeSection("Or maybe") }
                            r.answer.alternates.forEach { a ->
                                item(key = "alt:${a.game.appid}") { AskAlternate(state, a) {
                                    prefer = a.game.appid
                                    // The new pick is up at the top: go and show it (it used to change out of sight).
                                    state.scope.launch { list.animateScrollToItem(0) }
                                } }
                            }
                        }
                    }
                    item(key = "again") {
                        // The same quiet hairline pill as Today's "More for today", full width (it used to sit 8dp off the page's edge).
                        Box(Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
                            .border(1.dp, p.line.copy(alpha = if (p.light) 0.8f else 0.45f), RoundedCornerShape(24.dp))
                            .semantics(mergeDescendants = true) { role = Role.Button }
                            .pressable { asked = ""; field = TextFieldValue(""); refocus++ }, contentAlignment = Alignment.Center) {
                            Text("Ask something else", color = homeLink(p), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** The empty page: one friendly question, the examples to tap, and the mic. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskHello(recent: List<String>, onExample: (String) -> Unit, onMic: () -> Unit) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("What are you in the mood for?", style = HomeType.title, color = TextMain, modifier = Modifier.semantics { heading() })
            Text("Say it however you like: how long you've got, how you feel, where you're sitting, what you don't want. You'll get one game.",
                color = Muted, style = HomeType.body)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Ask.EXAMPLES.forEach { ex -> AskPill("“$ex”", "Ask: $ex") { onExample(ex) } }
        }
        if (recent.isNotEmpty()) {
            Text("You asked lately", color = Muted, style = HomeType.meta, modifier = Modifier.padding(top = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recent.forEach { r -> AskPill(r, "Ask again: $r", Icons.Rounded.History) { onExample(r) } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IconTap("Say it", Modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(p.accent, p.accent2)), CircleShape), size = 72.dp, onClick = onMic) {
                    Icon(Icons.Rounded.Mic, null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Text("Or just say it", color = Muted, style = HomeType.meta)
            }
        }
    }
}

/** A soft tappable pill (examples, recent asks). */
@Composable
private fun AskPill(text: String, description: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(p.card)
        .border(1.dp, p.line.copy(alpha = if (p.light) 0.8f else 0.5f), RoundedCornerShape(20.dp))
        .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = description }.pressable(onClick)
        .padding(start = if (icon != null) 10.dp else 14.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // Recent asks get a small clock-back icon (the "↺" glyph sat low and small next to the words).
        if (icon != null) Icon(icon, null, tint = Muted, modifier = Modifier.size(16.dp))
        Text(text, color = TextMain, style = MaterialTheme.typography.labelLarge)
    }
}

/** What it understood, as chips: tap one to take that part away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskChips(chips: List<Ask.Chip>, onRemove: (String) -> Unit) {
    val p = LocalPalette.current
    if (chips.isEmpty()) {
        Text("Nothing specific there, so here's a good all-rounder.", color = Muted, style = HomeType.meta)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        chips.forEach { c ->
            // What you said no to looks different from what you asked for: plain card and hairline, not the accent.
            val no = c.id.startsWith("avoid:")
            Row(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp))
                .background(if (no) p.card else p.accent.copy(alpha = if (p.light) 0.14f else 0.24f))
                .border(1.dp, if (no) p.line.copy(alpha = if (p.light) 0.8f else 0.5f) else p.accent.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "${c.label}. Tap to remove" }
                .pressable { onRemove(c.id) }.padding(start = 14.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(c.label, color = if (no) Muted else TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                Text("✕", color = Muted, fontSize = 12.sp)
            }
        }
    }
}

/**
 * The pick: its art on a dark stage in its own colours (like Today's), its logo, why it fits in one line, a big Play,
 * and two quiet ways on ("Another", "Not this one"). Tapping the art opens the game.
 */
@Composable
private fun AskPickCard(state: AppState, r: Ask.Ranked, minutes: Int, onPlay: () -> Unit, onAnother: () -> Unit, onNotThis: () -> Unit) {
    val g = r.game
    TodayMood(state, g) {
        val stage = LocalStage.current
        OverArt {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(stage.ground)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).coverSource(g.appid, 0.dp, "ask")
                    .semantics { contentDescription = "Open ${g.name}"; role = Role.Button }
                    .clickable(interactionSource = null, indication = null) { state.openGame(g.appid, "ask") }) {
                    Landscape(g.appid, g.name, tintOf(g), Modifier.fillMaxSize(), showName = false)
                    Box(Modifier.fillMaxSize().drawWithCache {
                        // Darkens from a little higher, so the genre line over bright art (Portal's white lab) stays readable.
                        val bottom = Brush.verticalGradient(0.25f to Color.Transparent, 0.62f to stage.ground.copy(alpha = 0.55f), 0.82f to stage.ground.copy(alpha = 0.86f), 1f to stage.ground)
                        val wash = Brush.radialGradient(listOf(stage.glow.copy(alpha = 0.3f), Color.Transparent), Offset(size.width * 0.1f, size.height), size.width * 0.8f)
                        onDrawBehind { drawRect(wash); drawRect(bottom) }
                    })
                    Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(tintOf(g)))
                            Text(g.group + (if (g.playtime > 0) "  ·  ${Logic.fmtHours(g.playtime)} played" else ""), color = Color.White.copy(alpha = 0.82f),
                                style = HomeType.meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        com.emotionalleaves.gamelibrary.ui.GameLogo(g.appid, g.name, Modifier.fillMaxWidth(), maxHeight = 76.dp, textStyle = HomeType.display.copy(fontSize = 28.sp, lineHeight = 32.sp))
                    }
                }
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(r.why, color = Color.White.copy(alpha = 0.86f), style = HomeType.body.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    PlayPill("Play", "$minutes min", "Play ${g.name} for $minutes minutes", Modifier.fillMaxWidth(), onClick = onPlay)
                    // Side by side, or stacked on a narrow phone with large text (instead of "Not this o…").
                    com.emotionalleaves.gamelibrary.ui.ButtonPair({ m -> QuietAction("Another", Icons.Rounded.Refresh, m, fill = true, description = "Another instead of ${g.name}", onClick = onAnother) },
                        { m -> QuietAction("Not this one", Icons.Rounded.Bedtime, m, fill = true, description = "Not this one: let ${g.name} rest for a week", onClick = onNotThis) })
                }
            }
        }
    }
}


/** A small alternate: its poster, name and why. Tap: make it the pick (long-press: quick actions). */
@Composable
private fun AskAlternate(state: AppState, a: Ask.Ranked, onPick: () -> Unit) {
    val p = LocalPalette.current
    val g: GameView = a.game
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.card)
        .border(1.dp, p.line.copy(alpha = if (p.light) 0.7f else 0.35f), RoundedCornerShape(18.dp))
        .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "${g.name}. ${a.why}. Tap to pick this one instead" }
        .pressable(onLongClick = { state.quickGame = g }, onClick = onPick)
        .padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Poster(g.appid, g.name, tintOf(g), Modifier.size(48.dp, 72.dp), radius = 10.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(g.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(a.why, color = Muted, style = HomeType.meta, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Muted, modifier = Modifier.size(22.dp))
    }
}
