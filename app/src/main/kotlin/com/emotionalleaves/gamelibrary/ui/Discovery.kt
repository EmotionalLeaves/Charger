package com.emotionalleaves.gamelibrary.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.domain.NewFeatures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Which of the new features you've opened ("seen/opened", for "✨ New for you" and Discover features). Every push goes
 * through [AppState.push], which tells this; the list is read and saved off the main thread.
 */
class Discovery(private val db: Db, private val scope: CoroutineScope) {
    /** Feature ids you've opened. Empty for a moment after launch, while it's read. */
    var opened by mutableStateOf<Set<String>>(emptySet())
        private set
    var loaded by mutableStateOf(false)
        private set

    init {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { db.strList(NewFeatures.KEY_OPENED).toSet() }
            val early = opened
            opened = saved + early
            loaded = true
            if (!saved.containsAll(early)) save()
        }
    }

    /** You opened feature [id] (an id from FEATURES or [NewFeatures.ALL]). */
    fun open(id: String) {
        if (id in opened || NewFeatures.pitch(id) == null) return
        opened = opened + id
        if (loaded) save()   // before loading, the merge above saves it
    }

    /** Adds what was worked out from your data (see [NewFeatures.inferOpened]); call off the main thread is fine. */
    fun addAll(ids: Set<String>) {
        if (ids.isEmpty() || opened.containsAll(ids)) return
        opened = opened + ids
        save()
    }

    /** A screen was opened: if it's one of the new features, it counts as found. */
    fun visited(s: Screen) { featureOf(s)?.let(::open) }

    private fun save() {
        val now = opened
        scope.launch(Dispatchers.IO) {
            val cur = db.strList(NewFeatures.KEY_OPENED).toSet()
            if (!cur.containsAll(now)) db.setStrs(NewFeatures.KEY_OPENED, (cur + now).sorted())
        }
    }

    companion object {
        /** The new feature a screen belongs to (null: not one of them). */
        fun featureOf(s: Screen): String? = when (s) {
            Screen.Goals -> "goals"
            is Screen.Memories, is Screen.MemoryView -> "memories"
            is Screen.Ask -> "ask"
            is Screen.Play -> if (s.appid != null) "session" else null
            is Screen.Search -> "search"
            Screen.SmartCollections, is Screen.SmartCollection, is Screen.SmartEdit -> "smart"
            Screen.Insights -> "insights"
            Screen.Feel -> "feel"
            is Screen.Game -> "gamepage"
            Screen.GamerCard -> "card"
            Screen.News -> "news"
            Screen.Wrapped -> "year"
            Screen.SalePlan -> "sale"
            Screen.DealRadar -> "deals"
            Screen.Discover -> "discover"
            else -> null
        }
    }
}

// ---------------------------------------------------------------------------------------------- spotlight

/**
 * The places a spotlight tip can point at, by id (see [NewFeatures.TIPS]), with where they are on screen right now.
 * One app, one window: a plain registry, like the cover flights.
 */
object Spotlight {
    internal class Target(val id: String) {
        /** Where it is (in the root's coordinates), clipped by anything around it; and its full size. */
        var bounds by mutableStateOf(Rect.Zero)
        var fullW = 0f
        var fullH = 0f
        /** Mostly on screen (not scrolled under an edge or clipped away). */
        val visible: Boolean get() {
            val b = bounds
            return b.width > 1f && b.height > 1f && b.width >= fullW * 0.9f && b.height >= fullH * 0.9f
        }
    }

    internal val targets = mutableStateMapOf<String, Target>()

    /** A tip asked for by "Try it" (shown when its target appears, even if seen before). */
    var requested by mutableStateOf<String?>(null)
}

/** Marks this as the place spotlight tip [id] points at (see [NewFeatures.TIPS]). Costs nothing when no tip shows. */
fun Modifier.spotlightTarget(id: String): Modifier = this then SpotlightElement(id)

private data class SpotlightElement(val id: String) : ModifierNodeElement<SpotlightNode>() {
    override fun create() = SpotlightNode(id)
    override fun update(node: SpotlightNode) { node.retarget(id) }
    override fun InspectorInfo.inspectableProperties() { name = "spotlightTarget"; properties["id"] = id }
}

private class SpotlightNode(private var id: String) : Modifier.Node(), GlobalPositionAwareModifierNode {
    private var target: Spotlight.Target? = null
    override fun onAttach() { target = Spotlight.Target(id).also { Spotlight.targets[id] = it } }
    override fun onDetach() { target?.let { t -> if (Spotlight.targets[t.id] === t) Spotlight.targets.remove(t.id) }; target = null }
    fun retarget(newId: String) { if (newId == id) return; onDetach(); id = newId; if (isAttached) onAttach() }
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val t = target ?: return
        if (!coordinates.isAttached) return
        t.fullW = coordinates.size.width.toFloat(); t.fullH = coordinates.size.height.toFloat()
        val b = coordinates.boundsInRoot()
        if (b != t.bounds) t.bounds = b
    }
}

/**
 * Shows one spotlight tip at a time over the app: the page dims, a soft rounded window stays clear around the real
 * thing, with one line and "Got it" (or "No more tips"). At most one per visit to a screen and [NewFeatures.TIPS_PER_DAY]
 * a day; none in Low-energy mode, under a pop-up, or while a screen is changing or the thing is still moving.
 */
@Composable
fun SpotlightHost(state: AppState) {
    val db = state.repo.db
    val ambient = LocalAmbient.current
    val motion = LocalMotion.current
    var book by remember { mutableStateOf<NewFeatures.TipBook?>(null) }
    // Settings can change under it (Low-energy, "No more tips" or tips back on, a restore): read again off the main thread.
    val flags by remember {
        state.repo.version.map { db.bool("simple_mode") to db.bool(NewFeatures.KEY_TIPS_OFF) }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }.collectAsState(null)
    val lowEnergy = flags?.first ?: true
    val tipsOff = flags?.second
    // A dialog or date picker (its own window) has the focus: that's a pop-up too, and a tip would fire unseen under it.
    val window = LocalWindowInfo.current
    LaunchedEffect(tipsOff) {
        if (tipsOff == null) return@LaunchedEffect
        book = withContext(Dispatchers.IO) {
            NewFeatures.TipBook(db.strList(NewFeatures.KEY_TIPS_SEEN).toSet(), db.lng(NewFeatures.KEY_TIPS_DAY), db.int(NewFeatures.KEY_TIPS_TODAY), db.bool(NewFeatures.KEY_TIPS_OFF))
        }
    }

    // Changing your light setting or how you're playing counts as finding those features.
    LaunchedEffect(Unit) { snapshotFlow { state.brightness }.drop(1).collectLatest { state.discovery.open("light") } }
    LaunchedEffect(Unit) { snapshotFlow { state.playSetup }.drop(1).collectLatest { if (it.isNotEmpty()) state.discovery.open("setup") } }

    // One visit: this screen on this tab, until you go somewhere else.
    val visit = Triple(state.stack.size, state.stack.lastOrNull(), if (state.stack.isEmpty()) state.tab else -1)
    var shownIn by remember { mutableStateOf<Any?>(null) }
    var showing by remember { mutableStateOf<String?>(null) }
    // A showcase or other pop-up counts as this visit's moment: no tip right after it on the same screen.
    LaunchedEffect(visit) { snapshotFlow { state.celebrations.isNotEmpty() }.collect { if (it) shownIn = visit } }

    LaunchedEffect(visit, book == null, lowEnergy, tipsOff) {
        showing = null
        val b0 = book ?: return@LaunchedEffect
        if (lowEnergy || b0.off) return@LaunchedEffect
        snapshotFlow {
            val b = book
            if (b == null || showing != null || state.celebrations.isNotEmpty() || state.quickGame != null || ambient?.holding == true || !window.isWindowFocused) null
            else {
                val on = Spotlight.targets.values.filter { it.visible && !heldNow(it.id) }
                val tip = NewFeatures.pickTip(on.map { it.id }, b, java.time.LocalDate.now().toEpochDay(), lowEnergy, shownIn == visit, Spotlight.requested)
                tip?.let { t -> t.id to Spotlight.targets[t.id]?.bounds }
            }
        }.distinctUntilChanged().collectLatest { c ->
            if (c == null) return@collectLatest
            // Waits until it has stayed put a moment (scrolling, loading and screen changes all move it, and restart this).
            kotlinx.coroutines.delay(450)
            // Still settling (a fling, the page's own scroll): look again in a moment.
            while (ambient?.busy() == true) kotlinx.coroutines.delay(250)
            val id = c.first
            // Covered or held meanwhile (a dialog opened, the session started): not shown, so not counted either.
            if (!window.isWindowFocused || heldNow(id)) return@collectLatest
            val today = java.time.LocalDate.now().toEpochDay()
            val b = (book ?: return@collectLatest).after(id, today)
            book = b; shownIn = visit; showing = id
            if (Spotlight.requested == id) Spotlight.requested = null
            NewFeatures.tip(id)?.feature?.let { state.discovery.open(it) }
            launch(Dispatchers.IO) {
                db.setStrs(NewFeatures.KEY_TIPS_SEEN, b.seen.sorted()); db.set(NewFeatures.KEY_TIPS_DAY, b.day); db.set(NewFeatures.KEY_TIPS_TODAY, b.today)
            }
        }
    }

    val id = showing ?: return
    val target = Spotlight.targets[id]
    val tip = NewFeatures.tip(id)
    if (target == null || tip == null || !target.visible || state.celebrations.isNotEmpty() || !window.isWindowFocused || heldNow(id)) return
    SpotlightOverlay(target, tip.text, animate = motion == MotionLevel.Full, onGotIt = { showing = null }, onNoMore = {
        showing = null
        book = book?.copy(off = true)
        state.scope.launch(Dispatchers.IO) { db.set(NewFeatures.KEY_TIPS_OFF, true); state.repo.bump() }
        state.toast("Okay, no more tips. Settings → ✨ Discover features shows everything that's new.")
    })
}

/**
 * A tip that waits for now: the session's "jot" tip while the session itself is on screen (a running session isn't
 * dimmed, and a tap on the dim, which means "Got it", mustn't swallow one meant for "I'm done").
 */
private fun heldNow(id: String): Boolean = id == "session_jot" && com.emotionalleaves.gamelibrary.ui.screens.SessionNav.visible

/** The window around a target: [pad] bigger all round, kept [edge] inside the screen (a full-width bar stays framed). */
private fun spotRect(b: Rect, size: androidx.compose.ui.geometry.Size, pad: Float, edge: Float): Rect {
    val r = b.inflate(pad)
    return Rect(maxOf(r.left, edge), maxOf(r.top, edge), minOf(r.right, size.width - edge), minOf(r.bottom, size.height - edge))
}

@Composable
private fun SpotlightOverlay(target: Spotlight.Target, text: String, animate: Boolean, onGotIt: () -> Unit, onNoMore: () -> Unit) {
    val p = LocalPalette.current
    val fade = remember(target) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(target) { if (animate) fade.animateTo(1f, tween(280)) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val scrim = if (p.light) Color(0xFF15112F).copy(alpha = 0.55f) else Color(0xFF05030F).copy(alpha = 0.72f)
    val ring = p.accent2
    val insets = WindowInsets.systemBars
    Layout(
        content = {
            Column(
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }.clip(RoundedCornerShape(20.dp)).background(p.cardHi)
                    .border(1.dp, ring.copy(alpha = 0.55f), RoundedCornerShape(20.dp)).padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(text, color = TextMain, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp, androidx.compose.ui.Alignment.End), modifier = Modifier.align(androidx.compose.ui.Alignment.End)) {
                    androidx.compose.material3.TextButton(onNoMore, Modifier.heightIn(min = 48.dp)) { Text("No more tips", color = Muted, style = MaterialTheme.typography.labelLarge) }
                    androidx.compose.material3.TextButton(onGotIt, Modifier.heightIn(min = 48.dp)) { Text("Got it", color = readable(p.accent2), style = MaterialTheme.typography.labelLarge) }
                }
            }
        },
        modifier = Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .graphicsLayer { alpha = fade.value }
            .drawBehind {
                // The dim with a rounded window cut out of it (one even-odd path: no layer, nothing cleared).
                val r = spotRect(target.bounds.translate(-origin), size, 8.dp.toPx(), 4.dp.toPx())
                val corner = CornerRadius(minOf(20.dp.toPx(), r.height / 2))
                val hole = androidx.compose.ui.graphics.Path().apply {
                    fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(r, corner))
                }
                drawPath(hole, scrim)
                drawRoundRect(ring.copy(alpha = 0.85f), r.topLeft, r.size, corner, style = Stroke(2.dp.toPx()))
            }
            // The page underneath waits: a tap anywhere on the dim is "Got it".
            .pointerInput(Unit) { detectTapGestures { onGotIt() } },
    ) { ms, c ->
        val margin = 16.dp.roundToPx()
        val gap = 14.dp.roundToPx()
        val maxW = minOf(c.maxWidth - margin * 2, 380.dp.roundToPx()).coerceAtLeast(0)
        val card = ms[0].measure(androidx.compose.ui.unit.Constraints(maxWidth = maxW))
        layout(c.maxWidth, c.maxHeight) {
            val r = spotRect(target.bounds.translate(-origin), androidx.compose.ui.geometry.Size(c.maxWidth.toFloat(), c.maxHeight.toFloat()), 8.dp.toPx(), 4.dp.toPx())
            val top = insets.getTop(this@Layout) + margin
            val bottom = c.maxHeight - insets.getBottom(this@Layout) - margin
            val below = r.bottom.toInt() + gap
            val y = if (below + card.height <= bottom) below else (r.top.toInt() - gap - card.height).coerceAtLeast(top)
            val x = (r.center.x.toInt() - card.width / 2).coerceIn(margin, (c.maxWidth - margin - card.width).coerceAtLeast(margin))
            card.place(x, y.coerceAtMost((bottom - card.height).coerceAtLeast(top)))
        }
    }
}
