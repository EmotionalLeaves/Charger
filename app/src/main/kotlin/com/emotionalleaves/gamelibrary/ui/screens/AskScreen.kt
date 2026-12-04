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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Mic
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
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = PAGE, end = PAGE, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item(key = "field") {
                OutlinedTextField(field, { field = it }, Modifier.fillMaxWidth(),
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
                r == null -> item(key = "loading") { Placeholder(360.dp, radius = 28.dp) }
                else -> {
                    item(key = "chips") {
                        AskChips(Ask.chips(r.query)) { id -> removed = removed + id + "\n"; turn = 0; prefer = null }
                    }
                    val pick = r.answer.pick
                    if (pick == null) item(key = "none") {
                        EmptyNote("🤔", r.answer.notes.firstOrNull()?.let { "$it Try tapping a chip away." } ?: "Nothing fits all of that. Try tapping a chip away.")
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
                        r.answer.notes.forEachIndexed { i, n -> item(key = "note$i") { Text(n, color = Muted, style = HomeType.meta, modifier = Modifier.padding(horizontal = 4.dp)) } }
                        if (r.answer.alternates.isNotEmpty()) {
                            item(key = "or") { HomeSection("Or maybe") }
                            r.answer.alternates.forEach { a ->
                                item(key = "alt:${a.game.appid}") { AskAlternate(state, a) { prefer = a.game.appid } }
                            }
                        }
                    }
                    item(key = "again") {
                        Text("Ask something else", color = p.accent2, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).semantics { role = Role.Button }
                                .pressable { asked = ""; field = TextFieldValue("") }.padding(horizontal = 8.dp, vertical = 12.dp))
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
                recent.forEach { r -> AskPill("↺ $r", "Ask again: $r") { onExample(r) } }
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
private fun AskPill(text: String, description: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(p.card)
        .border(1.dp, p.line.copy(alpha = if (p.light) 0.8f else 0.5f), RoundedCornerShape(20.dp))
        .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = description }.pressable(onClick)
        .padding(horizontal = 14.dp, vertical = 9.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, color = TextMain, style = MaterialTheme.typography.labelLarge)
    }
}

/** What it understood, as chips: tap one to take that part away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskChips(chips: List<Ask.Chip>, onRemove: (String) -> Unit) {
    val p = LocalPalette.current
    if (chips.isEmpty()) {
        Text("Nothing specific there, so here's a good all-rounder.", color = Muted, style = HomeType.meta, modifier = Modifier.padding(horizontal = 4.dp))
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        chips.forEach { c ->
            Row(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(p.accent.copy(alpha = if (p.light) 0.14f else 0.24f))
                .border(1.dp, p.accent.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "${c.label}. Tap to remove" }
                .pressable { onRemove(c.id) }.padding(start = 14.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(c.label, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1)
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
                        val bottom = Brush.verticalGradient(0.35f to Color.Transparent, 0.82f to stage.ground.copy(alpha = 0.8f), 1f to stage.ground)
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
                    Text(r.why, color = Color.White.copy(alpha = 0.86f), style = HomeType.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    PlayPill("Play", "$minutes min", "Play ${g.name} for $minutes minutes", Modifier.fillMaxWidth(), onPlay)
                    // Side by side, or stacked on a narrow phone with large text (instead of "Not this o…").
                    com.emotionalleaves.gamelibrary.ui.ButtonPair({ m -> AskQuiet("↻  Another", m, onAnother) }, { m -> AskQuiet("💤  Not this one", m, onNotThis) })
                }
            }
        }
    }
}

/** A quiet text button on the stage: 44dp tall, no fill until pressed. */
@Composable
private fun AskQuiet(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.06f)).semantics { role = Role.Button }
        .pressable(onClick).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        FitText(text, style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.88f), minScale = 0.7f)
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
        Text("›", color = Muted, fontSize = 22.sp)
    }
}
