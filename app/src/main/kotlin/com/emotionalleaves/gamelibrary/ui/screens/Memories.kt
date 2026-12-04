package com.emotionalleaves.gamelibrary.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Memories
import com.emotionalleaves.gamelibrary.domain.Memory
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.EmptyNote
import com.emotionalleaves.gamelibrary.ui.ForceDark
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.IconTap
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.LocalMotion
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.MotionLevel
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Placeholder
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import com.emotionalleaves.gamelibrary.ui.openGame
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

// ------------------------------------------------------------------ 📸 Memories: keep the moments, not just the minutes
// Pictures you add to a game live in the app's own storage (data/MemoryStore). Thumbnails are decoded by Coil at the
// size they're shown; every read and write happens off the main thread.

/** A memory's picture file (the store's folder is found by the first read, which is always off the main thread). */
private fun AppState.memoryFile(rel: String): File = repo.memories.file(rel)

/** This game's (or every game's) memories, newest first; null while they load. */
@Composable
private fun rememberMemories(state: AppState, appid: Int?): List<Memory>? {
    val version by state.repo.version.collectAsState()
    val list by rememberIO(version to appid, null as List<Memory>?) { state.repo.memories.all(appid) }
    return list
}

private val DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
private fun dayOf(at: Long): String = Instant.ofEpochSecond(at).atZone(ZoneId.systemDefault()).format(DATE)

/** A game's name from the library in memory (no database read). */
private fun AppState.gameName(appid: Int): String = repo.games.value.firstOrNull { it.appid == appid }?.name ?: "a game"

// ------------------------------------------------------------------ adding

/**
 * The Android photo picker (no storage permission: you choose exactly which pictures the app may read, once). Each
 * picked picture is copied in, small and upright; the app never keeps a link back to it. Returns "add to this game".
 * [ask]: afterwards, offer a caption and the moment's date (a quiet toast with Undo otherwise).
 */
@Composable
internal fun rememberMemoryAdder(state: AppState, ask: Boolean = true, onAdded: (List<Memory>) -> Unit = {}): (Int) -> Unit {
    var target by rememberSaveable { mutableStateOf<Int?>(null) }
    var pending by remember { mutableStateOf<List<Memory>?>(null) }
    val resolver = state.context.contentResolver
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(Memories.PICK_MAX)) { uris ->
        state.externalPending = false
        val appid = target ?: return@rememberLauncherForActivityResult
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        state.scope.launch {
            val added = withContext(Dispatchers.IO) {
                state.repo.memories.emptyTrash()
                uris.mapNotNull { u -> runCatching { state.repo.memories.add(appid, { resolver.openInputStream(u) }) }.getOrNull() }
            }
            state.repo.bump()
            if (added.isEmpty()) { state.toast("Couldn't read that picture. Another one might work."); return@launch }
            onAdded(added)
            val skipped = uris.size - added.size
            if (ask) pending = added
            else state.toast("📸 Saved to ${state.gameName(appid)}'s memories" + if (skipped > 0) " ($skipped couldn't be read)" else "") {
                state.scope.launch(Dispatchers.IO) { added.forEach { state.repo.memories.delete(it.id) }; state.repo.bump() }
            }
        }
    }
    pending?.let { list -> AddedDialog(state, list) { pending = null } }
    return remember(picker) { { appid: Int -> target = appid; state.launchingExternal(); picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
}

/** Just added: a caption (one line, optional) and, for one picture, when the moment was. Dismissing keeps them as they are. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddedDialog(state: AppState, added: List<Memory>, onDone: () -> Unit) {
    val p = LocalPalette.current
    var caption by remember { mutableStateOf("") }
    val zone = ZoneId.systemDefault()
    var takenAt by remember { mutableStateOf(added.first().takenAt) }
    var picking by remember { mutableStateOf(false) }
    fun save() {
        val c = caption; val at = takenAt; val one = added.size == 1
        state.scope.launch(Dispatchers.IO) {
            if (c.isNotBlank()) added.forEach { state.repo.memories.setCaption(it.id, c) }
            if (one && at != added.first().takenAt) state.repo.memories.setTakenAt(added.first().id, at)
            state.repo.bump()
        }
        onDone()
    }
    AlertDialog({ onDone() }, containerColor = p.surface,
        title = { Text(if (added.size == 1) "📸 Saved to ${state.gameName(added.first().appid)}" else "📸 ${added.size} saved to ${state.gameName(added.first().appid)}",
            color = TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(added, key = { it.id }) { m -> MemoryImage(state, m, Modifier.height(72.dp).aspectRatio(m.ratio).clip(RoundedCornerShape(10.dp))) }
                }
                OutlinedTextField(caption, { caption = it.replace('\n', ' ').take(Memories.CAPTION_MAX) }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("A caption, if you like", color = Muted, maxLines = 1) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
                    shape = RoundedCornerShape(14.dp), colors = memoryFieldColors())
                if (added.size == 1) Text("📅 ${dayOf(takenAt)}  ·  change", color = p.accent2, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).semantics { role = Role.Button }.pressable { picking = true }.padding(vertical = 8.dp))
                Text("It stays on this phone, and only leaves it if you share it.", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(::save) { Text("Done", color = p.accent2) } },
        dismissButton = { TextButton({
            state.scope.launch(Dispatchers.IO) { added.forEach { state.repo.memories.delete(it.id) }; state.repo.bump() }
            onDone()
        }) { Text("Don't keep", color = Muted) } })
    if (picking) {
        val local = Instant.ofEpochSecond(takenAt).atZone(zone)
        val today = LocalDate.now(zone)
        val dp = rememberDatePickerState(initialSelectedDateMillis = local.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(today)
                override fun isSelectableYear(year: Int) = year <= today.year
            })
        DatePickerDialog({ picking = false }, confirmButton = {
            TextButton({
                dp.selectedDateMillis?.let { ms ->
                    val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                    takenAt = LocalDateTime.of(d, local.toLocalTime()).atZone(zone).toEpochSecond()
                }
                picking = false
            }) { Text("OK", color = p.accent2) }
        }, dismissButton = { TextButton({ picking = false }) { Text("Cancel", color = Muted) } }) { DatePicker(dp) }
    }
}

@Composable
private fun memoryFieldColors() = LocalPalette.current.let { p ->
    OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedContainerColor = p.card, unfocusedContainerColor = p.card,
        focusedBorderColor = p.accent, unfocusedBorderColor = p.line.copy(alpha = 0.6f), cursorColor = p.accent2)
}

/** Choose the game first (the gallery's "Add" with no game chosen): the games you're playing lead, then the rest. */
@Composable
private fun GameChooser(state: AppState, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var q by remember { mutableStateOf("") }
    val games = remember(state.repo.games.value) {
        state.repo.games.value.sortedWith(compareByDescending<GameView> { it.status == "Playing" }.thenByDescending { it.lastPlayed }.thenBy { it.name.lowercase() })
    }
    val shown = remember(games, q) { val t = q.trim().lowercase(); (if (t.isEmpty()) games else games.filter { t in it.name.lowercase() }).take(60) }
    AlertDialog(onDismiss, containerColor = p.surface,
        title = { Text("📸 Which game is it from?", color = TextMain) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Find a game", color = Muted, maxLines = 1) },
                    shape = RoundedCornerShape(14.dp), colors = memoryFieldColors())
                LazyColumn(Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (shown.isEmpty()) item(key = "none") {
                        Text(if (q.isBlank()) "Your games will show here once your library syncs." else "No games match “${q.trim()}”.",
                            color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp))
                    }
                    items(shown, key = { it.appid }) { g ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).pressable { onPick(g.appid) }.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            com.emotionalleaves.gamelibrary.ui.Cover(g.appid, g.name, Modifier.width(64.dp).height(30.dp), wide = true, small = true, radius = 6.dp)
                            Text(g.name, color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Cancel", color = Muted) } })
}

// ------------------------------------------------------------------ pictures

/** A memory's thumbnail, cropped to [modifier]'s shape, decoded at the size it's shown. */
@Composable
internal fun MemoryImage(state: AppState, m: Memory, modifier: Modifier = Modifier, full: Boolean = false) {
    val f = remember(m.thumb, m.file, full) { state.memoryFile(if (full) m.file else m.thumb) }
    // A picture whose file has gone (cleared storage, a half-restored backup) shows a soft placeholder, not a blank hole.
    var missing by remember(f) { mutableStateOf(false) }
    Box(if (full) modifier else modifier.background(LocalPalette.current.cardHi), contentAlignment = Alignment.Center) {
        AsyncImage(f, m.caption.ifEmpty { "A memory from ${dayOf(m.takenAt)}" }, Modifier.matchParentSize(),
            contentScale = if (full) ContentScale.Fit else ContentScale.Crop,
            onState = { missing = it is coil3.compose.AsyncImagePainter.State.Error })
        if (missing) {
            if (full) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(32.dp)) {
                Text("📸", fontSize = 40.sp)
                Text("This picture isn't on this phone any more.", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                Text("Its caption and date are still here.", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            } else Text("📸", fontSize = 20.sp, modifier = Modifier.graphicsLayer { alpha = 0.5f })
        }
    }
}

/** The first tile of a strip: add a picture. */
@Composable
private fun AddTile(height: Dp, wide: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.height(height).then(if (wide) Modifier.width(height * 1.6f) else Modifier.width(height * 0.8f)).clip(RoundedCornerShape(12.dp))
        .background(p.accent.copy(alpha = if (p.light) 0.08f else 0.14f)).border(1.dp, p.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
        .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "Add a photo" }.pressable(onClick).padding(8.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("＋", color = p.accent2, fontSize = 24.sp)
        if (wide) Text("Add a photo", color = TextMain, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ------------------------------------------------------------------ the game page's strip

/** 📸 On the game's Goals & notes tab: its memories in a row (newest first), with "＋" to add one. */
@Composable
internal fun MemoriesStrip(state: AppState, appid: Int, inset: Dp = 16.dp) {
    val list = rememberMemories(state, appid)
    val add = rememberMemoryAdder(state)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("📸 Memories", Modifier.padding(horizontal = inset)) {
            if (!list.isNullOrEmpty()) Text("See all ›", color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).semantics { role = Role.Button }.pressable { state.push(Screen.Memories(appid)) }
                    .padding(horizontal = 6.dp, vertical = 10.dp))
        }
        when {
            list == null -> Placeholder(STRIP, Modifier.padding(horizontal = inset), radius = 12.dp)
            else -> LazyRow(contentPadding = PaddingValues(horizontal = inset), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "add") { AddTile(STRIP, wide = list.isEmpty()) { add(appid) } }
                items(list, key = { it.id }) { m ->
                    MemoryImage(state, m, Modifier.height(STRIP).aspectRatio(m.ratio.coerceIn(0.6f, 1.8f)).clip(RoundedCornerShape(12.dp))
                        .pressable { state.push(Screen.MemoryView(appid, m.id)) })
                }
            }
        }
        if (list != null && list.isEmpty()) Text("A screenshot sent from your PC, a photo of the TV, anything. Keep the moments, not just the minutes.",
            color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = inset))
    }
}

private val STRIP = 104.dp

// ------------------------------------------------------------------ the session check-in

/** "Add a photo of this moment": one tap opens the picker; what you add is saved to the game straight away (with Undo). */
@Composable
internal fun MemoryCheckIn(state: AppState, appid: Int, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var added by remember(appid) { mutableStateOf<List<Memory>>(emptyList()) }
    val add = rememberMemoryAdder(state, ask = false) { added = added + it }
    val shape = RoundedCornerShape(14.dp)
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(Color.White.copy(alpha = 0.06f)).border(1.dp, p.line.copy(alpha = 0.5f), shape)
        .semantics(mergeDescendants = true) { role = Role.Button }.pressable { add(appid) }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (added.isEmpty()) {
            Text("📸", fontSize = 20.sp)
            Text("Add a photo of this moment", color = TextMain, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        } else {
            added.takeLast(3).forEach { m -> MemoryImage(state, m, Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))) }
            Text("Saved to its memories ✓", color = TextMain, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 2)
            Text("＋", color = p.accent2, fontSize = 20.sp)
        }
    }
}

// ------------------------------------------------------------------ the play journal

/** A day's memories beside its sessions in the play journal. */
@Composable
internal fun JournalMemories(state: AppState, list: List<Memory>) {
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.id }) { m ->
            MemoryImage(state, m, Modifier.height(72.dp).aspectRatio(m.ratio.coerceIn(0.6f, 1.8f)).clip(RoundedCornerShape(10.dp))
                .pressable { state.push(Screen.MemoryView(null, m.id)) })
        }
    }
}

/** The memories from [days] by the day they're from (for the play journal: only the days it shows). */
internal fun memoriesByDay(state: AppState, days: Set<LocalDate>): Map<LocalDate, List<Memory>> =
    state.repo.memories.onDays(days, ZoneId.systemDefault())

// ------------------------------------------------------------------ Today

/** "📸 A year ago today": a memory from this date, behind More for today. */
@Composable
internal fun MemoryTodayCard(state: AppState, pick: Memories.Pick) {
    val m = pick.memory
    val name = remember(m.appid, state.repo.games.value) { state.gameName(m.appid) }
    Glass(padding = 12.dp, onClick = { state.push(Screen.MemoryView(null, m.id)) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MemoryImage(state, m, Modifier.width(84.dp).height(64.dp).clip(RoundedCornerShape(10.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("📸 ${pick.label}", color = Gold, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(m.caption.ifEmpty { "A moment in $name" }, color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("$name · ${dayOf(m.takenAt)}", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ------------------------------------------------------------------ the gallery

/** 📸 Memories: every picture by month, as a masonry wall, filtered by game if you like. */
@Composable
fun MemoriesScreen(state: AppState, appid: Int? = null) {
    val p = LocalPalette.current
    var filter by rememberSaveable { mutableStateOf(appid) }
    val all = rememberMemories(state, null)
    val add = rememberMemoryAdder(state)
    var choosing by remember { mutableStateOf(false) }
    val onAdd = { filter?.let(add) ?: run { choosing = true } }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { runCatching { state.repo.memories.emptyTrash() } } }
    val games = remember(all, state.repo.games.value) {
        val names = state.repo.games.value.associate { it.appid to it.name }
        all.orEmpty().groupingBy { it.appid }.eachCount().entries.sortedByDescending { it.value }.map { it.key to (names[it.key] ?: "A game") }
    }
    val shown = remember(all, filter) { all?.let { l -> if (filter == null) l else l.filter { it.appid == filter } } }
    val months = remember(shown) { Memories.byMonth(shown.orEmpty(), ZoneId.systemDefault()) }
    val cols = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360) 2 else 3
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("memories").title) {
            IconTap("Add a memory", onClick = onAdd) { Text("＋", color = p.accent2, fontSize = 24.sp) }
        }
        if (games.size > 1 || (filter != null && games.isNotEmpty())) Row(Modifier.fillMaxWidth().fadingHScroll().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("All", filter == null) { filter = null }
            games.forEach { (a, n) -> Chip(n, filter == a) { filter = if (filter == a) null else a } }
        }
        when {
            shown == null -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Placeholder(160.dp, radius = 14.dp); Placeholder(120.dp, radius = 14.dp) }
            shown.isEmpty() -> Box(Modifier.fillMaxWidth().padding(16.dp)) {
                EmptyNote("📸", if (filter == null) "Keep the moments, not just the minutes. Add a screenshot sent from your PC, or a photo of the TV, to any game."
                    else "No memories of ${state.gameName(filter!!)} yet. A screenshot or a photo of the TV is perfect.",
                    action = if (filter == null && all.isNullOrEmpty()) "Add your first memory" else "Add a memory", onAction = onAdd)
            }
            else -> LazyVerticalStaggeredGrid(StaggeredGridCells.Fixed(cols), Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalItemSpacing = 8.dp) {
                months.forEach { (month, list) ->
                    item(key = "m:$month", span = StaggeredGridItemSpan.FullLine, contentType = "month") {
                        // One heading for TalkBack ("December 2026, 12 memories") instead of a month and a bare number.
                        val title = Memories.monthTitle(month)
                        Row(Modifier.padding(top = 10.dp, bottom = 2.dp).clearAndSetSemantics {
                            heading(); contentDescription = "$title, ${list.size} ${if (list.size == 1) "memory" else "memories"}"
                        }, verticalAlignment = Alignment.Bottom) {
                            Text(title, color = TextMain, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text("${list.size}", color = Muted, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    items(list, key = { it.id }, contentType = { "memory" }) { m -> GalleryTile(state, m, filter) }
                }
            }
        }
    }
    if (choosing) GameChooser(state, onPick = { choosing = false; filter = it; add(it) }, onDismiss = { choosing = false })
}

@Composable
private fun GalleryTile(state: AppState, m: Memory, filter: Int?) {
    Box(Modifier.fillMaxWidth().aspectRatio(m.ratio).clip(RoundedCornerShape(12.dp)).pressable { state.push(Screen.MemoryView(filter, m.id)) }) {
        MemoryImage(state, m, Modifier.fillMaxSize())
        if (m.caption.isNotBlank()) Text(m.caption, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().drawWithCache {
                val scrim = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))
                onDrawBehind { drawRect(scrim) }
            }.padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 6.dp))
    }
}

// ------------------------------------------------------------------ the viewer

/** 📸 Full screen: pinch or double-tap to zoom, swipe between memories, a caption to write, share, delete (with Undo). */
@Composable
fun MemoryViewer(state: AppState, appid: Int?, startId: Long) = ForceDark {
    val list = rememberMemories(state, appid)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val l = list ?: return@Box
        if (l.isEmpty()) { LaunchedEffect(Unit) { state.pop() }; return@Box }
        val start = remember { l.indexOfFirst { it.id == startId }.coerceAtLeast(0) }
        ViewerPager(state, l, start)
    }
}

@Composable
private fun ViewerPager(state: AppState, list: List<Memory>, start: Int) {
    val p = LocalPalette.current
    val pager = rememberPagerState(start) { list.size }
    var zoomed by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    var editing by remember { mutableStateOf(false) }
    val calm = LocalCalm.current || LocalMotion.current != MotionLevel.Full
    val chromeAlpha = animateFloatAsState(if (chrome || editing) 1f else 0f, if (calm) tween(0) else tween(200), label = "chrome")
    val cur = list.getOrNull(pager.currentPage.coerceIn(0, list.lastIndex)) ?: return
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { list[it].id }, userScrollEnabled = !zoomed, beyondViewportPageCount = 1) { i ->
            ZoomImage(state, list[i], calm, onZoomed = { if (i == pager.currentPage) zoomed = it }, onTap = { chrome = !chrome })
        }
        // Top: back, where you are, share, delete.
        Row(Modifier.fillMaxWidth().graphicsLayer { alpha = chromeAlpha.value }.drawWithCache {
            val scrim = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent))
            onDrawBehind { drawRect(scrim) }
        }.statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap("Back", onClick = { state.pop() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(state.gameName(cur.appid), color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).pressable { state.openGame(cur.appid, "memory") })
                Text("${pager.currentPage + 1} of ${list.size}", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
            }
            IconTap("Share this memory", onClick = { shareMemory(state, cur) }) { Icon(Icons.Rounded.Share, null, tint = Color.White) }
            IconTap("Delete this memory", onClick = {
                state.scope.launch {
                    val gone = withContext(Dispatchers.IO) { state.repo.memories.delete(cur.id) } ?: return@launch
                    state.repo.bump()
                    state.toast("🗑️ Memory deleted") { state.scope.launch(Dispatchers.IO) { state.repo.memories.restore(gone); state.repo.bump() } }
                }
            }) { Icon(Icons.Rounded.DeleteOutline, null, tint = Color.White) }
        }
        // Bottom: the caption (tap to write one) and when it was.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer { alpha = chromeAlpha.value }.drawWithCache {
            val scrim = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))
            onDrawBehind { drawRect(scrim) }
        }.navigationBarsPadding().imePadding().padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (editing) CaptionField(cur) { text ->
                editing = false
                state.scope.launch(Dispatchers.IO) { state.repo.memories.setCaption(cur.id, text); state.repo.bump() }
            } else Text(cur.caption.ifEmpty { "Add a caption…" }, color = if (cur.caption.isEmpty()) Color.White.copy(alpha = 0.6f) else Color.White,
                style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).semantics { role = Role.Button }.pressable { if (chrome) editing = true else chrome = true }
                    .padding(vertical = 6.dp))
            Text(dayOf(cur.takenAt), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
        }
        if (!editing && list.size > 1 && chrome) Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 4.dp).graphicsLayer { alpha = chromeAlpha.value },
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            // A few soft dots (not one per memory when there are many).
            val n = minOf(list.size, 7)
            val at = if (list.size <= 7) pager.currentPage else (pager.currentPage * (n - 1) / (list.size - 1).coerceAtLeast(1))
            repeat(n) { k -> Box(Modifier.size(if (k == at) 7.dp else 5.dp).clip(CircleShape).background(if (k == at) p.accent2 else Color.White.copy(alpha = 0.4f))) }
        }
    }
    LaunchedEffect(pager.currentPage) { editing = false; zoomed = false }
}

@Composable
private fun CaptionField(m: Memory, onSave: (String) -> Unit) {
    val p = LocalPalette.current
    var text by remember(m.id) { mutableStateOf(m.caption) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(m.id) { runCatching { focus.requestFocus() } }
    OutlinedTextField(text, { text = it.replace('\n', ' ').take(Memories.CAPTION_MAX) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
        placeholder = { Text("What was happening?", color = Color.White.copy(alpha = 0.6f), maxLines = 1) },
        trailingIcon = { Text("Save", color = p.accent2, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).semantics { role = Role.Button; contentDescription = "Save caption" }.pressable { onSave(text) }
                .padding(horizontal = 12.dp, vertical = 10.dp)) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onSave(text) }),
        shape = RoundedCornerShape(14.dp), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White,
            focusedContainerColor = Color.Black.copy(alpha = 0.5f), unfocusedContainerColor = Color.Black.copy(alpha = 0.5f), focusedBorderColor = p.accent,
            unfocusedBorderColor = Color.White.copy(alpha = 0.3f), cursorColor = p.accent2))
}

/**
 * The picture, fitted to the screen. Pinch to zoom (up to 5×), drag to look around while zoomed, double-tap to zoom
 * in on a spot (or back out). One finger at 1× is left to the pager, so swiping still moves between memories.
 * The zoom is only read while drawing, so it never recomposes anything.
 */
@Composable
private fun ZoomImage(state: AppState, m: Memory, calm: Boolean, onZoomed: (Boolean) -> Unit, onTap: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().pointerInput(m.id) {
        fun clamp(o: Offset, s: Float): Offset {
            val mx = size.width * (s - 1f) / 2f; val my = size.height * (s - 1f) / 2f
            return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
        }
        detectTapGestures(onTap = { onTap() }, onDoubleTap = { at ->
            val to = if (scale > 1.05f) 1f else 2.5f
            val center = Offset(size.width / 2f, size.height / 2f)
            val target = if (to == 1f) Offset.Zero else clamp((center - at) * (to - 1f), to)
            val from = scale; val fromO = offset
            onZoomed(to > 1f)
            if (calm) { scale = to; offset = target }
            else scope.launch { animate(0f, 1f, animationSpec = tween(220)) { t, _ -> scale = from + (to - from) * t; offset = fromO + (target - fromO) * t } }
        })
    }.pointerInput(m.id) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
                val ev = awaitPointerEvent()
                val fingers = ev.changes.count { it.pressed }
                if (fingers > 1 || scale > 1.01f) {
                    val s = (scale * ev.calculateZoom()).coerceIn(1f, 5f)
                    val mx = size.width * (s - 1f) / 2f; val my = size.height * (s - 1f) / 2f
                    val o = if (s <= 1.01f) Offset.Zero else (offset + ev.calculatePan()).let { Offset(it.x.coerceIn(-mx, mx), it.y.coerceIn(-my, my)) }
                    scale = s; offset = o
                    onZoomed(s > 1.01f)
                    ev.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (ev.changes.any { it.pressed })
        }
    }, contentAlignment = Alignment.Center) {
        MemoryImage(state, m, Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }, full = true)
    }
}

/** Shares one memory's picture (a copy, through the app's file provider) with its caption. */
private fun shareMemory(state: AppState, m: Memory) {
    state.scope.launch {
        val f = withContext(Dispatchers.IO) { runCatching { state.repo.memories.shareCopy(m, state.context.cacheDir) }.getOrNull() }
        if (f == null) { state.toast("That picture isn't on this phone any more."); return@launch }
        val uri = runCatching { androidx.core.content.FileProvider.getUriForFile(state.context, state.context.packageName + ".files", f) }.getOrNull()
            ?: return@launch
        val send = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (m.caption.isNotBlank()) send.putExtra(Intent.EXTRA_TEXT, m.caption)
        state.launchingExternal()
        runCatching { state.context.startActivity(Intent.createChooser(send, "Share this memory").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

// ------------------------------------------------------------------ New for you

/** The showcase's picture: three little prints of your own games, gently settling. */
@Composable
internal fun MemoriesPreview(games: List<GameView>, wave: androidx.compose.runtime.State<Float>) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val shots = (games.take(3).map { it.appid to it.name } + listOf(413150 to "Stardew Valley", 1145360 to "Hades", 367520 to "Hollow Knight")).take(3)
        listOf(-9f, 4f, -2f).forEachIndexed { i, tilt ->
            val (a, n) = shots[i]
            Column(Modifier.graphicsLayer {
                rotationZ = tilt * (0.7f + 0.3f * wave.value); translationX = (i - 1) * 64.dp.toPx(); translationY = (if (i == 1) -6 else 8).dp.toPx()
            }.clip(RoundedCornerShape(6.dp)).background(if (p.light) Color.White else Color(0xFFF4F1EA)).padding(6.dp).padding(bottom = 14.dp)) {
                com.emotionalleaves.gamelibrary.ui.Cover(a, n, Modifier.width(112.dp).height(64.dp), wide = true, radius = 3.dp)
            }
        }
        Text("📸 A year ago today", color = Gold, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter))
    }
}
