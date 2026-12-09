package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.emotionalleaves.gamelibrary.domain.Goal
import com.emotionalleaves.gamelibrary.domain.GoalTree
import com.emotionalleaves.gamelibrary.domain.Goals
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.EmptyNote
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.IconTap
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Placeholder
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.openGame
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * 🎯 Goals: your own little quest log per game. The pieces here are used by the game page (a section at the top of
 * "Goals & notes", a peek on Overview, "Next: …" under Play), Today's pick ("Your next step: …"), the end-of-session
 * check-in ("Anything to remember for next time?") and the Goals screen. Everything is read and written off the main
 * thread; the rules live in domain/Goals and data/GoalStore.
 */

/** Opening a game page straight on its goals (the Goals screen, a goal found by search). */
internal object GoalNav {
    @Volatile private var pending: Int? = null
    fun open(state: AppState, appid: Int, slot: String = "goals") { pending = appid; state.openGame(appid, slot) }
    /** True once for the game page that was asked to open on its goals. */
    fun take(appid: Int): Boolean = (pending == appid).also { if (it) pending = null }
}

/** The shared things a goal can do, each saved off the main thread and then celebrated or offered back. */
private object GoalDo {
    fun complete(state: AppState, g: Goal, after: () -> Unit) {
        state.scope.launch {
            val c = withContext(Dispatchers.IO) { state.repo.goals.complete(g.id, state.repo.gameMap()) }
            after()
            if (c.finished.isEmpty()) return@launch
            // A little XP the first time, said once; ticking it again later is just a tick.
            if (c.rewards.xp > 0) c.rewards.note = "🎯 ${if (g.isStep) "Step" else "Goal"} done"
            state.reward(c.rewards)
            state.repo.bump()
        }
    }

    fun reopen(state: AppState, g: Goal, after: () -> Unit) = io(state, after) { state.repo.goals.reopen(g.id) }

    fun star(state: AppState, g: Goal, on: Boolean, after: () -> Unit) {
        io(state, after) { state.repo.goals.setNext(g.appid, if (on) g.id else null) }
        if (on) state.toast("★ Next up: ${g.text}")
    }

    fun delete(state: AppState, g: Goal, after: () -> Unit) {
        state.scope.launch {
            val gone = withContext(Dispatchers.IO) { state.repo.goals.delete(g.id) }
            after(); state.repo.bump()
            if (gone.isNotEmpty()) state.toast(if (gone.size > 1) "Goal and its steps deleted." else if (g.isStep) "Step deleted." else "Goal deleted.") {
                io(state, after) { state.repo.goals.restore(gone) }
            }
        }
    }

    fun io(state: AppState, after: () -> Unit, block: () -> Unit) {
        state.scope.launch { withContext(Dispatchers.IO) { block() }; after(); state.repo.bump() }
    }
}

/** One game's goals, read off the main thread and re-read after every change (and whenever the app's data changes). */
private class GameGoals(val all: List<Goal>?, val reload: () -> Unit)

@Composable
private fun rememberGoals(state: AppState, appid: Int): GameGoals {
    val version by state.repo.version.collectAsState()
    var tick by remember(appid) { mutableIntStateOf(0) }
    val all by rememberIO(Triple(version, tick, appid), null as List<Goal>?) { state.repo.goals.forGame(appid) }
    return GameGoals(all) { tick++ }
}

// ------------------------------------------------------------------ the game page: section at the top of "Goals & notes"

/**
 * Your goals for [appid]: the open ones in your order (drag the handle to reorder, tap the circle to tick, tap the
 * words for edit / steps / ★ next up / delete), a field to add one, a few gentle ideas from achievements you haven't
 * got, and the finished ones folded under "Done (n)".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GoalsSection(state: AppState, appid: Int, modifier: Modifier = Modifier) {
    val gg = rememberGoals(state, appid)
    val all = gg.all
    var showDone by remember(appid) { mutableStateOf(false) }
    var editing by remember(appid) { mutableStateOf<Long?>(null) }
    var stepFor by remember(appid) { mutableStateOf<Long?>(null) }
    val locked by rememberIO(appid, emptyList<Triple<String, String, Float>>()) {
        state.repo.savedAchievements(appid)?.items.orEmpty().filter { !it.achieved }.map { Triple(it.name, it.desc, it.pct) }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("🎯 Goals")
        if (all == null) { Placeholder(64.dp, radius = 16.dp); return@Column }
        val open = remember(all) { Goals.open(all) }
        val done = remember(all) { Goals.done(all) }
        val next = remember(all) { Goals.nextUp(all)?.id }
        if (open.isEmpty()) Text(if (done.isEmpty()) "What do you want to do next time? A boss, a secret, a weapon to try. Small is good."
            else "All done here. Add another whenever something comes to mind.", color = Muted, style = MaterialTheme.typography.bodySmall)
        ReorderColumn(open, key = { it.goal.id }, spacing = 8.dp, onMove = { l -> GoalDo.io(state, gg.reload) { state.repo.goals.reorder(l.map { it.goal.id }) } }) { t, handle ->
            GoalBlock(state, t, next, all, handle, editing, stepFor, onEdit = { editing = it }, onStep = { stepFor = it }, reload = gg.reload)
        }
        AddField("Add a goal…", "Add goal") { text -> GoalDo.io(state, gg.reload) { state.repo.goals.add(appid, text, next = open.isEmpty()) } }
        // A few ideas from achievements most players have (never added unless you tap one).
        val ideas = remember(locked, all) { if (open.size >= 3) emptyList() else Goals.ideas(locked, all) }
        if (ideas.isNotEmpty()) {
            Text("Ideas from its achievements", color = Muted, style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ideas.forEach { i -> Chip(i.label, false) {
                    GoalDo.io(state, gg.reload) { state.repo.goals.add(appid, i.text, next = open.isEmpty()) }
                    state.toast("🎯 Added: ${i.text}")
                } }
            }
        }
        if (done.isNotEmpty()) {
            Text("Done (${done.size}) ${if (showDone) "▾" else "▸"}", color = Muted, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).semantics { role = Role.Button; stateDescription = if (showDone) "Shown" else "Folded" }
                    .pressable { showDone = !showDone }.heightIn(min = 44.dp).padding(horizontal = 4.dp, vertical = 12.dp))
            if (showDone) done.forEach { t -> key(t.goal.id) {
                GoalRow(state, t.goal, false, Goals.stepsLine(t), null, editing == t.goal.id, onEdit = { editing = it }, canStep = false, onStep = {}, reload = gg.reload)
            } }
        }
    }
}

/** A goal with its steps (and the field for a new step, when asked for). Steps reorder among themselves. */
@Composable
private fun GoalBlock(state: AppState, t: GoalTree, next: Long?, all: List<Goal>, handle: Modifier, editing: Long?, stepFor: Long?,
                      onEdit: (Long?) -> Unit, onStep: (Long?) -> Unit, reload: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.card.copy(alpha = 0.85f))
        .border(1.dp, if (next == t.goal.id) p.accent2.copy(alpha = 0.7f) else p.line.copy(alpha = 0.4f), RoundedCornerShape(16.dp)).padding(vertical = 4.dp)) {
        GoalRow(state, t.goal, next == t.goal.id, Goals.stepsLine(t), handle, editing == t.goal.id, onEdit, Goals.canAddStep(all, t.goal), { onStep(t.goal.id) }, reload)
        val open = t.openSteps
        if (t.steps.isNotEmpty() || stepFor == t.goal.id) Column(Modifier.padding(start = 26.dp)) {
            ReorderColumn(open, key = { it.id }, spacing = 0.dp, onMove = { l -> GoalDo.io(state, reload) { state.repo.goals.reorder(l.map { it.id }) } }) { s, h ->
                GoalRow(state, s, next == s.id, null, h, editing == s.id, onEdit, false, {}, reload)
            }
            t.steps.filter { it.done }.forEach { s -> key(s.id) { GoalRow(state, s, false, null, null, editing == s.id, onEdit, false, {}, reload) } }
            if (stepFor == t.goal.id) AddField("Add a step…", "Add step", Modifier.padding(end = 10.dp, top = 4.dp, bottom = 4.dp), focus = true, onDone = { onStep(null) }) { text ->
                GoalDo.io(state, reload) { state.repo.goals.add(t.goal.appid, text, parentId = t.goal.id) }
                if (!Goals.canAddStep(all + t.goal.copy(id = -1, parentId = t.goal.id), t.goal)) onStep(null)
            }
        }
    }
}

/**
 * One goal or step: the tick circle, its words (tap for what you can do with it), and the drag handle. The one that's
 * next up says so above its words.
 */
@Composable
private fun GoalRow(state: AppState, g: Goal, isNext: Boolean, sub: String?, handle: Modifier?, editing: Boolean, onEdit: (Long?) -> Unit,
                    canStep: Boolean, onStep: () -> Unit, reload: () -> Unit) {
    val p = LocalPalette.current
    var menu by remember(g.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 4.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Tick(state, g, if (g.isStep) 22.dp else 26.dp, reload)
        if (editing) {
            EditField(g.text, Modifier.weight(1f).padding(vertical = 4.dp)) { t ->
                onEdit(null)
                if (t != null && t != g.text) GoalDo.io(state, reload) { state.repo.goals.edit(g.id, t) }
            }
        } else Box(Modifier.weight(1f)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).semantics { role = Role.Button }.pressable { menu = true }
                .padding(horizontal = 6.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (isNext) Text("★ NEXT UP", color = p.accent2, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
                Text(g.text, color = if (g.done) Muted else TextMain, style = if (g.isStep) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                    textDecoration = if (g.done) TextDecoration.LineThrough else null)
                if (sub != null) Text(sub, color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            DropdownMenu(menu, { menu = false }, containerColor = p.surface) {
                if (!g.done) DropdownMenuItem(text = { Text(if (isNext) "★ Next up (tap to unstar)" else "★ Make it next up", color = TextMain) },
                    onClick = { menu = false; GoalDo.star(state, g, !isNext, reload) })
                DropdownMenuItem(text = { Text("✎ Edit", color = TextMain) }, onClick = { menu = false; onEdit(g.id) })
                if (canStep && !g.done) DropdownMenuItem(text = { Text("＋ Add a step", color = TextMain) }, onClick = { menu = false; onStep() })
                DropdownMenuItem(text = { Text("Delete", color = TextMain) }, onClick = { menu = false; GoalDo.delete(state, g, reload) })
            }
        }
        if (handle != null) Box(handle.size(40.dp, 48.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.DragIndicator, null, tint = Muted.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * The tick for [g]: tapping an open one draws its check first, then saves it (so you see it land before the goal
 * folds away into Done); tapping a done one opens it again.
 */
@Composable
private fun Tick(state: AppState, g: Goal, size: Dp, reload: () -> Unit) {
    var ticking by remember(g.id) { mutableStateOf(false) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    CheckCircle(g.done || ticking, size, g.text, onLanded = { if (ticking && !g.done) GoalDo.complete(state, g, reload) }) {
        // A firm tap in the hand as the check draws in; reopening one is a lighter, plain tap.
        if (g.done) GoalDo.reopen(state, g, reload)
        else if (!ticking) { ticking = true; state.sfx.play("tick", 0.4f); haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) }
    }
}

/** The tick: a ring that fills and draws its check when done (a quick, quiet stroke; still in calm visuals). */
@Composable
private fun CheckCircle(done: Boolean, size: Dp, label: String, onLanded: () -> Unit = {}, onClick: () -> Unit) {
    val p = LocalPalette.current
    val calm = LocalCalm.current
    val k = remember { Animatable(if (done) 1f else 0f) }
    val landed by rememberUpdatedState(onLanded)
    LaunchedEffect(done) {
        val to = if (done) 1f else 0f
        if (calm || !done) k.snapTo(to) else k.animateTo(to, tween(420, easing = FastOutSlowInEasing))
        if (done) landed()
    }
    val ring = p.textMuted
    val fill = com.emotionalleaves.gamelibrary.ui.GreenFill
    Box(Modifier.size(44.dp).clip(CircleShape).semantics { role = Role.Checkbox; contentDescription = label; stateDescription = if (done) "Done" else "Not done" }
        .pressable(onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val v = k.value
            val r = this.size.minDimension / 2
            // The ring fills in as it's ticked, with a small, soft pop.
            val pop = if (v in 0.01f..0.99f) 1f + 0.12f * kotlin.math.sin(v * Math.PI.toFloat()) else 1f
            drawCircle(ring.copy(alpha = 0.55f * (1f - v)), r - 1.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            if (v > 0f) drawCircle(fill.copy(alpha = v.coerceIn(0f, 1f)), r * pop)
            val a = Offset(this.size.width * 0.27f, this.size.height * 0.53f); val b = Offset(this.size.width * 0.44f, this.size.height * 0.7f)
            val c = Offset(this.size.width * 0.75f, this.size.height * 0.33f)
            val c1 = (v / 0.45f).coerceIn(0f, 1f); val c2 = ((v - 0.45f) / 0.55f).coerceIn(0f, 1f)
            val col = Color(0xFF06281C); val w = 2.4.dp.toPx()
            if (c1 > 0f) drawLine(col, a, a + (b - a) * c1, w, cap = StrokeCap.Round)
            if (c2 > 0f) drawLine(col, b, b + (c - b) * c2, w, cap = StrokeCap.Round)
        }
    }
}

/** A one-line field that adds what you type (Enter or the + button), then empties itself for the next one. */
@Composable
private fun AddField(hint: String, action: String, modifier: Modifier = Modifier, focus: Boolean = false, onDone: (() -> Unit)? = null, onAdd: (String) -> Unit) {
    val p = LocalPalette.current
    var text by remember { mutableStateOf("") }
    val fr = remember { androidx.compose.ui.focus.FocusRequester() }
    if (focus) LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    fun add() { val t = Goals.clean(text); if (t != null) { onAdd(t); text = "" } else onDone?.invoke() }
    OutlinedTextField(text, { text = it.take(Goals.MAX_TEXT) }, modifier.fillMaxWidth().focusRequesterIf(fr, focus), singleLine = true,
        placeholder = { Text(hint, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = { IconTap(action, onClick = { add() }) { Icon(Icons.Rounded.Add, null, tint = if (text.isBlank()) Muted else p.accent2) } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
        shape = RoundedCornerShape(14.dp), colors = fieldColors())
}

@Composable
private fun EditField(start: String, modifier: Modifier, onDone: (String?) -> Unit) {
    var text by remember { mutableStateOf(start) }
    val fr = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    OutlinedTextField(text, { text = it.take(Goals.MAX_TEXT) }, modifier.focusRequesterIf(fr, true), singleLine = true,
        trailingIcon = { IconTap("Save", onClick = { onDone(Goals.clean(text)) }) { Text("✓", color = LocalPalette.current.accent2, fontSize = 18.sp) } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone(Goals.clean(text)) }),
        shape = RoundedCornerShape(12.dp), colors = fieldColors())
}

private fun Modifier.focusRequesterIf(fr: androidx.compose.ui.focus.FocusRequester, on: Boolean) =
    if (on) this.focusRequester(fr) else this

@Composable
private fun fieldColors() = LocalPalette.current.let { p ->
    OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedContainerColor = p.card, unfocusedContainerColor = p.card,
        focusedBorderColor = p.accent, unfocusedBorderColor = p.line.copy(alpha = 0.6f), cursorColor = p.accent2)
}

/**
 * A column whose items you can drag by their handle to a new place. Only the dragged item's offset changes while you
 * drag (read in its layer, so nothing recomposes per frame); the order changes as it passes a neighbour's middle, and
 * [onMove] gets the new order when you let go. The handle also offers "Move up" / "Move down" to accessibility services.
 */
@Composable
private fun <T> ReorderColumn(items: List<T>, key: (T) -> Any, spacing: Dp, onMove: (List<T>) -> Unit,
                              content: @Composable (T, Modifier) -> Unit) {
    // While dragging, the order being dragged; otherwise the data as it is.
    var order by remember { mutableStateOf(items) }
    var dragging by remember { mutableStateOf<Any?>(null) }
    val offset = remember { mutableFloatStateOf(0f) }
    val heights = remember { HashMap<Any, Int>() }
    val latest by rememberUpdatedState(items)
    val move by rememberUpdatedState(onMove)
    val gap = with(LocalDensity.current) { spacing.toPx() }
    val shown = if (dragging != null) order else items
    fun commit(l: List<T>) { order = l; if (l.map(key) != latest.map(key)) move(l) }
    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
        shown.forEach { item -> key(key(item)) {
            val k = key(item)
            val handle = Modifier
                .semantics {
                    contentDescription = "Drag to reorder"
                    customActions = listOf(
                        CustomAccessibilityAction("Move up") { val l = latest; val i = l.indexOfFirst { key(it) == k }; if (i > 0) { commit(Goals.move(l, i, i - 1)); true } else false },
                        CustomAccessibilityAction("Move down") { val l = latest; val i = l.indexOfFirst { key(it) == k }; if (i in 0 until l.lastIndex) { commit(Goals.move(l, i, i + 1)); true } else false },
                    )
                }
                .pointerInput(k) {
                    detectDragGestures(
                        onDragStart = { order = latest; dragging = k; offset.floatValue = 0f },
                        onDragEnd = { commit(order); dragging = null; offset.floatValue = 0f },
                        onDragCancel = { dragging = null; offset.floatValue = 0f },
                    ) { change, amount ->
                        change.consume()
                        offset.floatValue += amount.y
                        val i = order.indexOfFirst { key(it) == k }
                        val o = offset.floatValue
                        if (o > 0f && i in 0 until order.lastIndex) {
                            val h = (heights[key(order[i + 1])] ?: 0) + gap
                            if (o > h / 2f) { order = Goals.move(order, i, i + 1); offset.floatValue -= h }
                        } else if (o < 0f && i > 0) {
                            val h = (heights[key(order[i - 1])] ?: 0) + gap
                            if (-o > h / 2f) { order = Goals.move(order, i, i - 1); offset.floatValue += h }
                        }
                    }
                }
            Box(Modifier.zIndex(if (dragging == k) 1f else 0f).onSizeChanged { heights[k] = it.height }.graphicsLayer {
                if (dragging == k) { translationY = offset.floatValue; scaleX = 1.02f; scaleY = 1.02f; shadowElevation = 12.dp.toPx(); shape = RoundedCornerShape(16.dp); clip = false }
            }) { content(item, handle) }
        } }
    }
}

// ------------------------------------------------------------------ small views elsewhere

/** Under Play on the game page: "Next: Find the 3rd key" (tap: the game's goals). Nothing when there's no goal. */
@Composable
internal fun NextStepLine(state: AppState, appid: Int, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val gg = rememberGoals(state, appid)
    val next = remember(gg.all) { gg.all?.let { Goals.nextUp(it) } } ?: return
    val p = LocalPalette.current
    Row(modifier.clip(RoundedCornerShape(14.dp)).clearAndSetSemantics { role = Role.Button; contentDescription = "Next step: ${next.text}. Open goals" }.pressable(onOpen)
        .heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("🎯", fontSize = 16.sp)
        Text(buildString { append("Next: "); append(next.text) }, color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("›", color = p.accent2, fontSize = 20.sp)
    }
}

/** Today's pick card: "Your next step: …" when the picked game has one. */
@Composable
internal fun PickNextStep(state: AppState, appid: Int, modifier: Modifier = Modifier) {
    val gg = rememberGoals(state, appid)
    val next = remember(gg.all) { gg.all?.let { Goals.nextUp(it) } } ?: return
    Text("🎯 Your next step: ${next.text}", color = LocalPalette.current.accent2, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
        overflow = TextOverflow.Ellipsis, modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .semantics { role = Role.Button; contentDescription = "Your next step: ${next.text}. Open goals" }.pressable { GoalNav.open(state, appid, "today-hero") }
            .heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 10.dp))
}

/**
 * Overview's goal card: your next step with its tick right there (and a way to all of them), or, with none yet, a
 * field to jot one down.
 */
@Composable
internal fun GoalsPeek(state: AppState, appid: Int, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val gg = rememberGoals(state, appid)
    val all = gg.all ?: return
    val next = remember(all) { Goals.nextUp(all) }
    val p = LocalPalette.current
    Glass(modifier.fillMaxWidth(), padding = 12.dp) {
        if (next == null) {
            Text("🎯 Anything you want to do next time?", color = TextMain, style = MaterialTheme.typography.titleSmall)
            AddField("A boss, a secret, a weapon to try…", "Add goal") { t -> GoalDo.io(state, gg.reload) { state.repo.goals.add(appid, t, next = true) } }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tick(state, next, 26.dp, gg.reload)
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text("🎯 YOUR NEXT STEP", color = p.accent2, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.2.sp)
                    Text(next.text, color = TextMain, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Text("All goals ›", color = p.accent2, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).semantics { role = Role.Button; contentDescription = "All goals" }.pressable(onOpen)
                    .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 14.dp))
        }
    }
}

/**
 * The end-of-session check-in: "Anything to remember for next time?" One tap keeps it as this game's next step. Typed
 * but not tapped? It's kept anyway when you leave (with Undo), so a thought is never lost.
 */
@Composable
internal fun GoalCheckIn(state: AppState, appid: Int, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var text by remember(appid) { mutableStateOf("") }
    var saved by remember(appid) { mutableStateOf<String?>(null) }
    fun keep(t: String, quietly: Boolean) {
        val c = Goals.clean(t) ?: return
        state.scope.launch {
            val g = withContext(Dispatchers.IO) { state.repo.goals.add(appid, c, next = true) } ?: return@launch
            state.repo.bump()
            if (quietly) state.toast("🎯 Kept for next time: $c") { state.scope.launch(Dispatchers.IO) { state.repo.goals.delete(g.id); state.repo.bump() } }
        }
    }
    val latest by rememberUpdatedState(text to saved)
    DisposableEffect(appid) { onDispose { val (t, s) = latest; if (s == null && t.isNotBlank()) keep(t, quietly = true) } }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val s = saved
        // Quoted, so a goal that ends in "?" or "." doesn't get a second full stop.
        if (s != null) Text("🎯 Kept for next time: “$s” (on the game's page and on Today)", color = Green, style = MaterialTheme.typography.bodySmall)
        else {
            Text("🎯 Anything to remember for next time?", color = TextMain, style = MaterialTheme.typography.labelLarge)
            OutlinedTextField(text, { text = it.take(Goals.MAX_TEXT) }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("e.g. Find the 3rd key", color = Muted, maxLines = 1) },
                trailingIcon = { if (text.isNotBlank()) Text("Keep", color = p.accent2, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).semantics { role = Role.Button; contentDescription = "Keep it as a goal" }
                        .pressable { Goals.clean(text)?.let { saved = it; keep(it, quietly = false) } }.padding(horizontal = 12.dp, vertical = 10.dp)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { Goals.clean(text)?.let { saved = it; keep(it, quietly = false) } }),
                shape = RoundedCornerShape(14.dp), colors = fieldColors())
        }
    }
}

// ------------------------------------------------------------------ the Goals screen

@androidx.compose.runtime.Immutable
private data class GoalsOverview(val games: List<Pair<com.emotionalleaves.gamelibrary.domain.GameView, List<Goal>>>, val recent: List<Pair<String, Goal>>)

/** 🎯 Goals: every game with something still to do, its next step first (tick it right here), and what you've finished lately. */
@Composable
fun GoalsScreen(state: AppState) {
    val version by state.repo.version.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    val data by rememberIO(version to tick, null as GoalsOverview?) {
        val gm = state.repo.gameMap()
        val by = state.repo.goals.all().groupBy { it.appid }
        val games = by.mapNotNull { (a, l) -> gm[a]?.takeIf { Goals.open(l).isNotEmpty() }?.let { it to l } }
            .sortedWith(compareByDescending<Pair<com.emotionalleaves.gamelibrary.domain.GameView, List<Goal>>> { Goals.starred(it.second) }
                .thenByDescending { (_, l) -> l.maxOf { maxOf(it.createdAt, it.doneAt ?: 0L) } })
        val recent = by.values.flatten().filter { it.done }.sortedByDescending { it.doneAt }.take(5).mapNotNull { g -> gm[g.appid]?.let { it.name to g } }
        GoalsOverview(games, recent)
    }
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("goals").title)
        val d = data
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "intro") { Text("Your own next steps, game by game, so you always know what you were doing. Tap a game for all its goals.",
                color = Muted, style = MaterialTheme.typography.bodySmall) }
            when {
                d == null -> items(3, key = { "ph$it" }) { Placeholder(96.dp, radius = 22.dp) }
                d.games.isEmpty() -> item(key = "empty") {
                    EmptyNote("🎯", "No goals yet. On any game's page, jot down what you want to do next time: a boss, a secret, a weapon to try.",
                        action = "Open your library") { state.go(1) }
                }
                else -> items(d.games, key = { "g:${it.first.appid}" }) { (g, l) -> GameGoalsCard(state, g, l) { tick++ } }
            }
            if (d != null && d.recent.isNotEmpty()) {
                item(key = "recent_title") { SectionTitle("✓ Done lately", Modifier.padding(top = 8.dp)) }
                items(d.recent, key = { "d:${it.second.id}" }) { (name, g) ->
                    // Tap: that game's goals (to undo a tick, or add the next one).
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).semantics(mergeDescendants = true) { role = Role.Button }
                        .pressable { GoalNav.open(state, g.appid, "goals") }.heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("✓", color = Green, style = MaterialTheme.typography.titleMedium)
                        Column(Modifier.weight(1f)) {
                            Text(g.text, color = TextMain, style = MaterialTheme.typography.bodyMedium)
                            Text(name, color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameGoalsCard(state: AppState, g: com.emotionalleaves.gamelibrary.domain.GameView, all: List<Goal>, reload: () -> Unit) {
    val p = LocalPalette.current
    val next = remember(all) { Goals.nextUp(all) }
    val others = remember(all) { Goals.order(all).filter { it.id != next?.id && !it.isStep }.take(2) }
    Glass(padding = 12.dp, onClick = { GoalNav.open(state, g.appid, "goals") }) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(g.appid, g.name, Modifier.size(52.dp, 78.dp), radius = 8.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(g.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (next != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("★ NEXT UP", color = p.accent2, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
                        Text(next.text, color = TextMain, style = MaterialTheme.typography.bodyMedium)
                    }
                    Tick(state, next, 24.dp, reload)
                }
                others.forEach { o -> Text("· ${o.text}", color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}
