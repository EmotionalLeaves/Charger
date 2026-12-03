package com.emotionalleaves.gamelibrary.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * How much the app moves. [Full]: covers fly into the game page, screens glide, cards squish and settle.
 * [Reduced] (Calm visuals or Low-energy mode): plain cross-fades, nothing slides or bounces.
 * [Off] (the system's "Remove animations"): changes happen at once.
 */
enum class MotionLevel { Full, Reduced, Off }

val LocalMotion = staticCompositionLocalOf { MotionLevel.Full }

/** The small pure rules behind the motion system (kept here so they can be unit-tested). */
object Motion {
    /** Gentle, decelerating: quick to start, long soft landing (Material's "emphasized decelerate"). */
    val Settle = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    const val NAV_MS = 380
    const val FLIGHT_MS = 420
    /** List items that appear this long after a screen's first item still glide in; later ones (scrolled to) just appear. */
    const val ENTRANCE_WINDOW_MS = 650L

    fun level(calm: Boolean, lowEnergy: Boolean, animatorScale: Float): MotionLevel = when {
        animatorScale <= 0f || animatorScale.isNaN() -> MotionLevel.Off
        calm || lowEnergy -> MotionLevel.Reduced
        else -> MotionLevel.Full
    }

    enum class Dir { Forward, Back, None }

    /** Deeper in the stack is forward; shallower is back; the same depth (a shortcut replaced the stack) counts as forward. */
    fun direction(fromDepth: Int, toDepth: Int, same: Boolean = false): Dir = when {
        same -> Dir.None
        toDepth < fromDepth -> Dir.Back
        else -> Dir.Forward
    }

    /** Each newly shown list item waits a little longer than the one before it, up to a short cap. */
    fun staggerMs(order: Int): Long = order.coerceIn(0, 7) * 35L

    /** While a back gesture drags: the screen shrinks a little (to 90%), easing so the first bit of the drag shows most. */
    fun backScale(progress: Float): Float = 1f - 0.1f * easeOut(progress.coerceIn(0f, 1f))

    /** ...and drifts a little away from the edge being swiped from (fraction of the screen's width; it stays on screen). */
    fun backShift(progress: Float, fromLeft: Boolean): Float = (if (fromLeft) 1f else -1f) * 0.03f * easeOut(progress.coerceIn(0f, 1f))

    /** How rounded a flying cover is, from fully rounded when small to square at full width. */
    fun cornerFraction(width: Float, fullWidth: Float): Float {
        if (fullWidth <= 0f) return 1f
        return (1f - ((width / fullWidth) - 0.4f) / 0.6f).coerceIn(0f, 1f)
    }

    /** The tab pill stretches a little while it travels (up to 30% wider), and is its own size at rest. */
    fun stretch(position: Float, target: Int): Float = 1f + 0.3f * abs(position - target).coerceAtMost(1f)

    private fun easeOut(t: Float) = 1f - (1f - t) * (1f - t)
}

// ------------------------------------------------------------------ navigation context
/** The cover-flight layer over the whole navigation (see [FlightHost]). */
val LocalSharedHost = staticCompositionLocalOf<FlightHost?> { null }
/** The enter/exit scope of the screen being shown (one per screen in the back stack animation). */
val LocalNavScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }
/** Where the screen being shown sits (it rests at the navigation's top-left), so a cover can find its spot at rest. */
val LocalNavAnchor = staticCompositionLocalOf<NavAnchor?> { null }
/** How deep that screen sits: 0 for the tabs, 1 for the first screen pushed on top, and so on. */
val LocalNavDepth = staticCompositionLocalOf { 0 }
/** True when the screen was shown by going back to it (it doesn't replay its entrance then). */
val LocalNavReturn = staticCompositionLocalOf { false }
/** Which row or shelf a cover sits in, so the same game in two places flies from the one you tapped. */
val LocalCoverSlot = staticCompositionLocalOf { "" }

/** One screen's own top-left corner (it slides while it comes and goes; what's on it doesn't move against it). */
class NavAnchor { internal var coords: LayoutCoordinates? = null }

/** Marks the screen's own box (see [NavAnchor]). */
fun Modifier.navAnchor(anchor: NavAnchor): Modifier = this.onPlaced { anchor.coords = it }

/** Where a game page was opened from: [appid]'s cover in [slot], on the screen at depth [from]. */
data class CoverOrigin(val appid: Int, val slot: String, val from: Int)

/**
 * Which cover opened the game page at each depth, so going back lands on the same one. UI-only, never saved.
 * Kept in step with the back stack by [AppState.push], [AppState.pop] and [AppState.go]: a screen pushed any other way
 * than [openGame] (even a game page) clears its depth, so a stale entry can never make a page's hero fly from nowhere.
 */
object CoverFlight {
    val byDepth = mutableStateMapOf<Int, CoverOrigin>()
    fun record(appid: Int, slot: String, fromDepth: Int) { byDepth[fromDepth + 1] = CoverOrigin(appid, slot, fromDepth) }
    /** A screen is about to be shown at [depth]: what opened it ([origin], or nothing), and nothing deeper. */
    fun entering(depth: Int, origin: CoverOrigin?) {
        trimAbove(depth)
        if (origin != null) byDepth[depth] = origin else byDepth.remove(depth)
    }
    /** Forgets every depth deeper than [depth] (the screen at [depth] itself is kept: going back from it still lands on its cover). */
    fun trimAbove(depth: Int) { if (byDepth.keys.any { it > depth }) byDepth.keys.removeAll { it > depth } }
    /** The source cover at [depth] takes part when it's the one that opened the page above it. */
    fun isSource(appid: Int, slot: String, depth: Int): Boolean = byDepth[depth + 1].let { it != null && it.appid == appid && it.slot == slot }
    /** The page's hero takes part when a cover opened it. */
    fun isTarget(appid: Int, depth: Int): Boolean = byDepth[depth]?.appid == appid
}

/** Opens a game's page, remembering which cover was tapped so its art can fly into the page (and back). */
fun AppState.openGame(appid: Int, slot: String = "") = push(Screen.Game(appid), CoverOrigin(appid, slot, stack.size))

/**
 * The cover side of the flight. Only the cover that was tapped takes part (only it gets the flight modifier), only
 * while its screen is actually coming or going, only in full motion, and only inside the navigation (never in a
 * dialog's own window). Anything missing: nothing changes, and the screen simply glides as usual.
 */
@Composable
fun Modifier.coverSource(appid: Int, radius: Dp = 12.dp, slot: String = LocalCoverSlot.current): Modifier {
    val host = LocalSharedHost.current ?: return this
    val vis = LocalNavScope.current ?: return this
    if (LocalMotion.current != MotionLevel.Full || LocalView.current !== host.view) return this
    val depth = LocalNavDepth.current
    val anchor = LocalNavAnchor.current
    val t = vis.transition
    val active by remember(appid, slot, depth, t) {
        derivedStateOf { CoverFlight.isSource(appid, slot, depth) && (t.currentState != t.targetState || host.flying == appid) }
    }
    if (!active) return this
    return this then FlightPartElement(host, vis, anchor, appid, radius)
}

/** The game page's side of the flight: its hero, when a cover opened it. */
@Composable
fun Modifier.coverTarget(appid: Int): Modifier {
    val host = LocalSharedHost.current ?: return this
    val vis = LocalNavScope.current ?: return this
    if (LocalMotion.current != MotionLevel.Full || LocalView.current !== host.view) return this
    val depth = LocalNavDepth.current
    val anchor = LocalNavAnchor.current
    val t = vis.transition
    val active by remember(appid, depth, t) {
        derivedStateOf { CoverFlight.isTarget(appid, depth) && (t.currentState != t.targetState || host.flying == appid) }
    }
    if (!active) return this
    return this then FlightPartElement(host, vis, anchor, appid, 14.dp)
}

/**
 * A cover flying between two screens: the tapped cover and the game page's hero (or the other way, going back). While
 * it flies both are drawn here, above the screens, instead of in place: in the box between where the leaving one was
 * and where the arriving one rests, cropped to fill it, with corners that melt as it grows, the leaving one fading out
 * and the arriving one fading in. Nothing about it needs a second layout pass: the screens are laid out once per frame
 * as usual (a shared-transition layout would measure everything twice, all the time, to know where things will end
 * up), and while nothing flies this costs nothing at all.
 */
@Stable
class FlightHost(val view: android.view.View, private val scope: CoroutineScope) {
    internal var coords: LayoutCoordinates? = null
    private val partsList = ArrayList<FlightPartNode>()
    private val time = Animatable(0f)
    private var flight by mutableStateOf<Flight?>(null)
    /** The game whose cover is in the air (0: none). */
    val flying: Int get() = flight?.appid ?: 0
    /** Covers taking part right now (tests). */
    internal val parts get() = partsList.toList()

    private class Flight(val appid: Int, val from: FlightPartNode, val to: FlightPartNode, val resume: Rect?) {
        var start: Rect? = null
        var last: Rect? = null
    }

    internal fun isFlying(part: FlightPartNode): Boolean = flight.let { it != null && (it.from === part || it.to === part) }

    internal fun join(part: FlightPartNode) { partsList += part; check() }

    internal fun leave(part: FlightPartNode) {
        partsList -= part
        val f = flight ?: return
        // The arriving side is gone (its screen was left, or it scrolled away): nothing left to land.
        if (f.to === part) flight = null
    }

    /** Starts a flight when a leaving cover and an arriving one for the same game are both there (or turns one around). */
    internal fun check() {
        val to = partsList.firstOrNull { it.arriving }
        val from = to?.let { a -> partsList.firstOrNull { it !== a && it.appid == a.appid && !it.arriving } } ?: return
        val now = flight
        if (now != null && now.from === from && now.to === to) return
        // Turned around mid-air (back pressed while it flew): it carries on from where it is.
        val f = Flight(to.appid, from, to, now?.takeIf { it.appid == to.appid }?.last)
        flight = f
        scope.launch {
            time.snapTo(0f)
            try { time.animateTo(1f, tween(Motion.FLIGHT_MS, easing = LinearEasing)) } finally { if (flight === f) flight = null }
        }
    }

    /** Draws the flight (if any) above the screens. Read while drawing only: it never recomposes or re-lays out anything. */
    fun draw(scope: DrawScope) {
        val f = flight ?: return
        val host = coords?.takeIf { it.isAttached } ?: return
        val rest = f.to.restBounds() ?: return
        val start = f.start ?: (f.resume ?: f.from.boundsIn(host) ?: return).also { f.start = it }
        val p = time.value
        val b = lerp(start, rest, Motion.Settle.transform(p))
        f.last = b
        val ms = p * Motion.FLIGHT_MS
        val full = view.width.toFloat()
        // Like fading out over 280 ms, and in over 300 ms after 60 ms (the standard easing of a fade).
        val out = 1f - FastOutSlowInEasing.transform((ms / (Motion.FLIGHT_MS - 140)).coerceIn(0f, 1f))
        val into = FastOutSlowInEasing.transform(((ms - 60f) / (Motion.FLIGHT_MS - 120)).coerceIn(0f, 1f))
        if (f.from.isAttached) f.from.drawIn(scope, b, out, full)
        f.to.drawIn(scope, b, into, full)
    }
}

/** The navigation's flight layer: where the flying cover is drawn (above the screens), and what it measures against. */
fun Modifier.flightLayer(host: FlightHost): Modifier = this.onPlaced { host.coords = it }.drawWithContent { drawContent(); host.draw(this) }

private data class FlightPartElement(val host: FlightHost, val vis: AnimatedVisibilityScope, val anchor: NavAnchor?, val appid: Int, val radius: Dp) :
    ModifierNodeElement<FlightPartNode>() {
    override fun create() = FlightPartNode(host, vis, anchor, appid, radius)
    override fun update(node: FlightPartNode) {
        val moved = node.host !== host || node.vis !== vis || node.appid != appid
        if (moved && node.isAttached) node.host.leave(node)
        node.host = host; node.vis = vis; node.anchor = anchor; node.appid = appid; node.radius = radius
        if (moved && node.isAttached) host.join(node)
    }
}

internal class FlightPartNode(var host: FlightHost, var vis: AnimatedVisibilityScope, var anchor: NavAnchor?, var appid: Int, var radius: Dp) :
    Modifier.Node(), DrawModifierNode, LayoutAwareModifierNode {
    private var layer: GraphicsLayer? = null
    private var coords: LayoutCoordinates? = null
    private var size = IntSize.Zero

    /** On the screen that's coming (not the one leaving). */
    val arriving: Boolean get() = vis.transition.targetState == EnterExitState.Visible

    override fun onAttach() {
        layer = requireGraphicsContext().createGraphicsLayer()
        host.join(this)
        // Back pressed mid-flight turns the screens around: the flight follows.
        coroutineScope.launch { snapshotFlow { vis.transition.targetState }.collect { host.check() } }
    }

    override fun onDetach() {
        host.leave(this)
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null; coords = null
    }

    override fun onPlaced(coordinates: LayoutCoordinates) { coords = coordinates }
    override fun onRemeasured(size: IntSize) { this.size = size }

    /** Where it is now, in [host]'s space. */
    fun boundsIn(host: LayoutCoordinates): Rect? = coords?.takeIf { it.isAttached }?.let { host.localBoundingBoxOf(it, clipBounds = false) }

    /** Where it is on its own screen, which rests at the navigation's top-left: where it lands. */
    fun restBounds(): Rect? {
        val c = coords?.takeIf { it.isAttached } ?: return null
        val a = anchor?.coords?.takeIf { it.isAttached } ?: return host.coords?.takeIf { it.isAttached }?.localBoundingBoxOf(c, clipBounds = false)
        return a.localBoundingBoxOf(c, clipBounds = false)
    }

    override fun ContentDrawScope.draw() {
        val l = layer
        // In the air: kept for the flight layer to draw (and not drawn here).
        if (l != null && host.isFlying(this@FlightPartNode)) l.record { this@draw.drawContent() } else drawContent()
    }

    /** Draws what it showed into [b], cropped to fill it (centred), corners melting as it grows to [fullWidth]. */
    fun drawIn(scope: DrawScope, b: Rect, alpha: Float, fullWidth: Float) {
        val l = layer ?: return
        if (alpha <= 0f || size.width <= 0 || size.height <= 0 || b.isEmpty) return
        val s = maxOf(b.width / size.width, b.height / size.height)
        val w = size.width * s; val h = size.height * s
        with(scope) {
            val r = radius.toPx() * Motion.cornerFraction(b.width, fullWidth)
            clipPath(Path().apply { addRoundRect(RoundRect(b, CornerRadius(r))) }) {
                translate(b.left + (b.width - w) / 2f, b.top + (b.height - h) / 2f) {
                    scale(s, s, pivot = Offset.Zero) { l.alpha = alpha; drawLayer(l) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ predictive back
/** The back gesture in progress: which screen it's pulling away, and how far (read only while drawing). */
@Stable
class BackDrag {
    var screen by mutableStateOf<Any?>(null)
    var fromLeft by mutableStateOf(true)
    val progress = Animatable(0f)

    /** Shrinks and shifts [entry]'s screen while it's being dragged back (and keeps it there as it leaves). */
    fun apply(scope: GraphicsLayerScope, entry: Any) {
        if (screen != entry) return
        val p = progress.value
        if (p <= 0f) return
        with(scope) {
            val s = Motion.backScale(p)
            scaleX = s; scaleY = s
            translationX = Motion.backShift(p, fromLeft) * size.width
            transformOrigin = TransformOrigin.Center
            shape = androidx.compose.foundation.shape.RoundedCornerShape((28f * (p * 3f).coerceAtMost(1f)).dp)
            clip = true
        }
    }
}

// ------------------------------------------------------------------ list entrances
/**
 * A screen's list gliding into place once: the items on screen when it first appears fade up one after another;
 * anything shown later (scrolled to, loaded much later) just appears. Nothing moves in reduced motion, or when you
 * come back to a screen.
 */
@Stable
class Entrance internal constructor(internal val enabled: Boolean) {
    internal var open = enabled
    internal var order = 0
    internal val seen = HashSet<Any>()
    internal val started = CompletableDeferred<Unit>()
}

@Composable
fun rememberEntrance(): Entrance {
    val full = LocalMotion.current == MotionLevel.Full
    val returning = LocalNavReturn.current
    val vis = LocalNavScope.current
    // Only while it's being gone back to: a tab opened later on the same screen still glides in.
    val e = remember { Entrance(full && !(returning && vis != null && vis.transition.currentState != vis.transition.targetState)) }
    LaunchedEffect(e) {
        if (!e.enabled) return@LaunchedEffect
        e.started.await(); delay(Motion.ENTRANCE_WINDOW_MS); e.open = false
    }
    return e
}

/** Fades this item up into place the first time it's shown (see [Entrance]). Drawn with a layer: never recomposes. */
fun Modifier.enterOnce(entrance: Entrance, key: Any): Modifier = if (!entrance.enabled) this else this then EnterOnceElement(entrance, key)

private data class EnterOnceElement(val entrance: Entrance, val key: Any) : ModifierNodeElement<EnterOnceNode>() {
    override fun create() = EnterOnceNode(entrance, key)
    override fun update(node: EnterOnceNode) = node.retarget(entrance, key)
}

private class EnterOnceNode(private var entrance: Entrance, private var key: Any) : Modifier.Node(), LayoutModifierNode {
    private var anim: Animatable<Float, AnimationVector1D>? = null
    private var rise = 0f
    private val layer: GraphicsLayerScope.() -> Unit = {
        val v = anim?.value ?: 1f
        alpha = v; translationY = (1f - v) * rise
    }

    override fun onAttach() = start()

    fun retarget(e: Entrance, k: Any) {
        if (e === entrance && k == key) return
        entrance = e; key = k
        start()
    }

    private fun start() {
        if (!isAttached) return
        val e = entrance
        if (!e.open || !e.seen.add(key)) return
        e.started.complete(Unit)
        val a = Animatable(0f)
        anim = a
        invalidatePlacement()
        val wait = Motion.staggerMs(e.order++)
        coroutineScope.launch {
            try {
                if (wait > 0) delay(wait)
                a.animateTo(1f, tween(420, easing = Motion.Settle))
            } finally {
                if (anim === a) { anim = null; if (isAttached) invalidatePlacement() }
            }
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val p = measurable.measure(constraints)
        rise = 18.dp.toPx()
        return layout(p.width, p.height) { if (anim != null) p.placeWithLayer(0, 0, layerBlock = layer) else p.place(0, 0) }
    }
}

/** A list item that glides in once and slides smoothly when the list reorders (no motion when reduced). */
@Composable
fun LazyItemScope.motionItem(entrance: Entrance, key: Any): Modifier {
    val full = LocalMotion.current == MotionLevel.Full
    return Modifier.animateItem(fadeInSpec = if (full) ItemFade else null, placementSpec = if (full) ItemPlace else null, fadeOutSpec = if (full) ItemFade else null)
        .enterOnce(entrance, key)
}

@Composable
fun LazyGridItemScope.motionItem(entrance: Entrance, key: Any): Modifier {
    val full = LocalMotion.current == MotionLevel.Full
    return Modifier.animateItem(fadeInSpec = if (full) ItemFade else null, placementSpec = if (full) ItemPlace else null, fadeOutSpec = if (full) ItemFade else null)
        .enterOnce(entrance, key)
}

private val ItemFade: FiniteAnimationSpec<Float> = tween(240)
private val ItemPlace: FiniteAnimationSpec<IntOffset> = spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = IntOffset(1, 1))

/** The system "Remove animations" switch (0 = off), read fresh each time the app comes to the front. */
fun animatorScale(ctx: android.content.Context): Float = runCatching {
    android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
}.getOrDefault(1f)
