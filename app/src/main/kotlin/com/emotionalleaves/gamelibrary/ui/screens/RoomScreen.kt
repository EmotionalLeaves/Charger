package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.TextMain
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import coil3.request.allowHardware
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.RoomStore
import com.emotionalleaves.gamelibrary.domain.Pet
import com.emotionalleaves.gamelibrary.domain.Room
import com.emotionalleaves.gamelibrary.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/** What the companion is up to in its room. */
internal enum class RoomAct { Idle, Wander, Sit, Play, Sleep, Window, Arcade }

/**
 * The companion's room: a hand-drawn scene where it wanders, naps, plays the console and watches the sky (which
 * follows the real time of day). Tap it for a pat, tap things for a little reaction, and Decorate to move decor
 * you've unlocked around. Everything you change saves straight away.
 */
@Composable
fun RoomScreen(state: AppState) = com.emotionalleaves.gamelibrary.ui.ForceDark { RoomScreenBody(state) }

/** Dark by design: stays dark in the light mode too (see ForceDark). */
@Composable
private fun RoomScreenBody(state: AppState) {
    val repo = state.repo
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val store = remember(repo) { RoomStore(repo) }
    // Writes run one at a time, in the order you made them, so a quick reload never sees an older room.
    val io = remember { Dispatchers.IO.limitedParallelism(1) }
    val version by repo.version.collectAsState()
    val view by rememberIO(version, null as RoomStore.View?) { store.view() }
    val pet by rememberIO(version, null as Repo.PetState?) { repo.pet() }
    var decorating by remember { mutableStateOf(false) }
    var slot by remember { mutableStateOf(Room.Slot.Left) }
    // Local copies so a change shows instantly; the database catches up off the main thread.
    var layout by remember(view) { mutableStateOf(view?.layout ?: emptyMap()) }
    var wall by remember(view) { mutableIntStateOf(view?.wall ?: 0) }
    var floor by remember(view) { mutableIntStateOf(view?.floor ?: 0) }
    var lamp by remember(view) { mutableStateOf(view?.lampOn ?: true) }
    var said by remember { mutableStateOf<String?>(null) }
    var saidKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(saidKey) { if (said != null) { kotlinx.coroutines.delay(3200); said = null } }
    fun say(s: String) { said = s; saidKey++ }
    // The TV glows with the art colour of the game you played last (when its picture loads).
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var art by remember { mutableStateOf<Color?>(null) }
    val recentAppid = view?.recentAppid ?: 0
    LaunchedEffect(recentAppid) {
        if (recentAppid == 0) return@LaunchedEffect
        art = withContext(Dispatchers.IO) {
            runCatching {
                val req = coil3.request.ImageRequest.Builder(ctx).data(com.emotionalleaves.gamelibrary.data.SteamUrls.header(recentAppid))
                    .allowHardware(false).build()
                (coil3.SingletonImageLoader.get(ctx).execute(req) as? coil3.request.SuccessResult)?.image?.let { artColor(it) }
            }.getOrNull()
        }
    }
    androidx.activity.compose.BackHandler(enabled = decorating) { decorating = false }
    // Closing Decorate refreshes the room (after any pending writes), which clears the "new" dot.
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(decorating) { if (decorating) opened = true else if (opened) withContext(io) { repo.bump() } }

    Box(Modifier.fillMaxSize().background(Color(0xFF15121F))) {
        val v = view; val pt = pet
        Column(Modifier.fillMaxSize()) {
            if (v != null && pt != null) {
                val shown = v.copy(layout = layout, wall = wall, floor = floor, lampOn = lamp, recentColor = art?.let { it.toArgb().toLong() and 0xFFFFFFFFL } ?: v.recentColor)
                RoomScene(shown, pt, Modifier.weight(1f).fillMaxWidth(), highlight = if (decorating) slot else null,
                    onSay = ::say,
                    onLamp = { on -> lamp = on; scope.launch(io) { store.setLamp(on) } },
                    onPat = {
                        scope.launch {
                            state.sfx.play("sparkle", 0.3f)
                            val r = withContext(Dispatchers.IO) { repo.patPet() }
                            say(listOf("Hehe ♥", "Again!", "*purr*", "That's the spot.", "♥♥♥", "Welcome home!").random())
                            state.reward(r)
                        }
                    })
            } else Spacer(Modifier.weight(1f))
            AnimatedVisibility(decorating && v != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                if (v != null) DecorateTray(v, layout, slot, wall, floor,
                    onSlot = { slot = it },
                    onPlace = { s, id ->
                        layout = Room.place(layout, s, id)
                        state.sfx.play("tick", 0.3f)
                        scope.launch(io) { store.place(s, id) }
                    },
                    onWall = { wall = it; scope.launch(io) { store.setWall(it) } },
                    onFloor = { floor = it; scope.launch(io) { store.setFloor(it) } },
                    onDone = { decorating = false })
            }
        }
        // Top bar, floating over the scene.
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (decorating) decorating = false else state.pop() },
                Modifier.padding(2.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.28f)).size(44.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = TextMain)
            }
            Box(Modifier.weight(1f)) {
                Text(pt?.let { "${it.name}'s room" } ?: "Companion's room", color = TextMain, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp, end = 8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.28f))
                        .padding(horizontal = 12.dp, vertical = 6.dp))
            }
            if (!decorating) Box(Modifier.padding(end = 8.dp)) {
                Text("🎨 Decorate", color = TextMain, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(p.accent.copy(alpha = 0.75f))
                        .pressable { decorating = true; scope.launch(io) { store.markSeen() } }.padding(horizontal = 14.dp, vertical = 10.dp))
                if (!v?.fresh.isNullOrEmpty()) Box(Modifier.align(Alignment.TopEnd).size(10.dp).clip(CircleShape).background(Gold))
            }
        }
        AnimatedVisibility(said != null, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp, start = 24.dp, end = 24.dp),
            enter = fadeIn() + slideInVertically { -it / 2 }, exit = fadeOut()) {
            Text(said ?: "", color = Color(0xFF2A2238), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFFFFF8EE).copy(alpha = 0.94f)).padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun DecorateTray(v: RoomStore.View, layout: Map<Room.Slot, String>, slot: Room.Slot, wall: Int, floor: Int,
                         onSlot: (Room.Slot) -> Unit, onPlace: (Room.Slot, String?) -> Unit, onWall: (Int) -> Unit, onFloor: (Int) -> Unit, onDone: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(p.surface)
        .navigationBarsPadding().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Decorate", color = TextMain, style = MaterialTheme.typography.titleMedium)
                Text("${v.owned.size} of ${Room.ITEMS.size} things unlocked · saves as you go", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onDone) { Text("Done", color = p.accent2) }
        }
        // Where: the room's spots.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Room.Slot.entries.forEach { s ->
                val sel = s == slot
                val inIt = layout[s]?.let { Room.BY_ID[it]?.emoji } ?: "＋"
                Text("$inIt  ${s.label}", color = if (sel) TextMain else Muted, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) p.accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.06f))
                        .pressable { onSlot(s) }.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
        // What: things that fit there. Yours first, then what's still to come (with how it unlocks).
        val items = remember(slot, v.owned) { Room.ITEMS.filter { it.kind == slot.kind }.sortedBy { if (it.id in v.owned) 0 else 1 } }
        // Same height for every tile, grown to fit the tallest (large text makes the lock hints longer).
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TrayTile("🚫", "Empty", null, selected = layout[slot] == null, open = true, fresh = false) { onPlace(slot, null) }
            items.forEach { item ->
                val open = item.id in v.owned
                val hint = if (open) null else Room.hint(item) + Room.progress(item.unlock, v.facts).let { (have, goal) ->
                    if (goal > 1 && have > 0) " ($have/$goal)" else "" }
                TrayTile(item.emoji, item.name, hint, selected = layout[slot] == item.id, open = open, fresh = item.id in v.fresh) { onPlace(slot, item.id) }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Walls", color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 44.dp))
            Room.WALLS.forEachIndexed { i, (_, top, bottom) ->
                Swatch(Brush.verticalGradient(listOf(Color(top), Color(bottom))), i == wall) { onWall(i) }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Floor", color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 44.dp))
            Room.FLOORS.forEachIndexed { i, (_, c) -> Swatch(Brush.verticalGradient(listOf(Color(c), lerp(Color(c), Color.Black, 0.25f))), i == floor) { onFloor(i) } }
        }
    }
}

@Composable
private fun TrayTile(emoji: String, name: String, hint: String?, selected: Boolean, open: Boolean, fresh: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxHeight()) {
        Column(Modifier.width(92.dp).heightIn(min = 112.dp).fillMaxHeight().clip(RoundedCornerShape(16.dp))
            .background(if (selected) p.accent.copy(alpha = 0.4f) else Color.White.copy(alpha = if (open) 0.07f else 0.03f))
            .then(if (selected) Modifier.border(1.5.dp, p.accent2, RoundedCornerShape(16.dp)) else Modifier)
            .then(if (open) Modifier.pressable(onClick) else Modifier).padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(emoji, fontSize = 28.sp, modifier = Modifier.padding(top = 4.dp).alpha(if (open) 1f else 0.35f))
            Text(name, color = if (open) TextMain else Muted, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            if (hint != null) Text("🔒 $hint", color = Muted, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, lineHeight = 12.sp,
                maxLines = 3, textAlign = TextAlign.Center)
        }
        if (fresh) Text("NEW", color = Color(0xFF2A2238), fontSize = 9.sp, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).clip(RoundedCornerShape(50)).background(Gold).padding(horizontal = 5.dp, vertical = 1.dp))
    }
}

@Composable
private fun Swatch(brush: Brush, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(32.dp).clip(CircleShape).background(brush)
        .then(if (selected) Modifier.border(2.5.dp, Color.White, CircleShape) else Modifier.border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape))
        .pressable(onClick), contentAlignment = Alignment.Center) {
        if (selected) Text("✓", color = Color(0xFF2A2238), style = MaterialTheme.typography.labelLarge)
    }
}

// ------------------------------------------------------------------------------------------------ the scene

/** Where things are, worked out once per size. Room units ([u]) keep the room's proportions on any screen. */
internal class RoomGeo(val w: Float, val h: Float) {
    val u = minOf(w, h * 0.62f)
    val cx = w / 2f
    val depth = maxOf(0.55f * u, 0.34f * h)
    val floorY = h - depth
    val winW = 0.38f * u
    val winB = floorY - 0.30f * u
    val winT = maxOf(winB - 0.6f * u, 0.1f * u)
    val winL = cx - winW / 2
    val winR = cx + winW / 2
    val wallMid = (winT + winB) / 2 - 0.03f * u
    val ceilY = maxOf(winT - 0.11f * u, 0.04f * u)
    val petS = 0.24f * u
    /** How much the open floor is stretched so a tall screen's floor isn't left empty. */
    private val k = (depth / (0.45f * u)).coerceAtLeast(1f)
    fun x(rx: Float) = cx + rx * u
    /** Furniture sits at the back (ry up to 0.08) at true scale; the open floor in front spreads out to fill the space. */
    fun y(ry: Float) = floorY + (if (ry <= 0.08f) ry * u else 0.08f * u + (ry - 0.08f) * u * k)

    fun anchorX(s: Room.Slot) = x(when (s) {
        Room.Slot.Left -> -0.31f
        Room.Slot.Right -> 0.31f
        Room.Slot.WallLeft -> -0.375f
        Room.Slot.WallRight -> 0.375f
        Room.Slot.FloorLeft -> -0.105f
        Room.Slot.FloorRight -> 0.105f
        Room.Slot.Ceiling -> 0f
    })
    fun anchorY(s: Room.Slot) = when (s.kind) {
        Room.Kind.Big -> y(0.06f)
        Room.Kind.Small -> y(0.025f)
        Room.Kind.Wall -> wallMid
        Room.Kind.Top -> ceilY
    }

    /** The tappable area of a slot. */
    fun slotRect(s: Room.Slot): Rect {
        val ax = anchorX(s); val ay = anchorY(s)
        return when (s.kind) {
            Room.Kind.Big -> Rect(ax - 0.18f * u, ay - 0.52f * u, ax + 0.18f * u, ay + 0.01f * u)
            Room.Kind.Small -> Rect(ax - 0.075f * u, ay - 0.31f * u, ax + 0.075f * u, ay + 0.01f * u)
            Room.Kind.Wall -> Rect(ax - 0.11f * u, ay - 0.13f * u, ax + 0.11f * u, ay + 0.13f * u)
            Room.Kind.Top -> Rect(0f, ay - 0.03f * u, w, ay + 0.17f * u)
        }
    }
}

/** The companion's position and plans, in room units, updated by the frame loop (never allocated per frame). */
private class Mover {
    var started = false
    var rx = 0f; var ry = 0.3f
    var tx = 0f; var ty = 0.3f
    var act = RoomAct.Idle
    var until = 0f
    var moving = false
    var awake = -10f
    var fingerAt = -100f; var fx = 0f; var fy = 0f

    fun spot(a: RoomAct, layout: Map<Room.Slot, String>, rnd: Random): Pair<Float, Float> {
        fun side(id: String): Float? = layout.entries.firstOrNull { it.value == id }?.key?.let { if (it == Room.Slot.Left) -0.31f else 0.31f }
        return when (a) {
            RoomAct.Sleep -> side("bed")?.let { it + sign(it) * 0.05f to -0.07f } ?: (0f to 0.24f)
            RoomAct.Sit -> side("beanbag")?.let { it to -0.02f } ?: (rx to ry)
            RoomAct.Play -> side("console")?.let { it - sign(it) * 0.2f to 0.17f } ?: (rx to ry)
            RoomAct.Arcade -> side("arcade")?.let { it - sign(it) * 0.17f to 0.15f } ?: (rx to ry)
            RoomAct.Window -> 0f to 0.12f
            RoomAct.Wander -> (rnd.nextFloat() * 0.68f - 0.34f) to (0.2f + rnd.nextFloat() * 0.16f)
            RoomAct.Idle -> rx to ry
        }
    }

    fun go(a: RoomAct, t: Float, layout: Map<Room.Slot, String>, rnd: Random, stay: Float? = null, instant: Boolean = false) {
        act = a
        val (x, y) = spot(a, layout, rnd)
        tx = x; ty = y
        if (instant) { rx = x; ry = y }
        val travel = kotlin.math.hypot(tx - rx, ty - ry) / SPEED
        until = t + travel + (stay ?: when (a) {
            RoomAct.Idle -> 2f + rnd.nextFloat() * 2f
            RoomAct.Wander -> 1f + rnd.nextFloat() * 2f
            RoomAct.Sit -> 8f + rnd.nextFloat() * 6f
            RoomAct.Play -> 10f + rnd.nextFloat() * 8f
            RoomAct.Arcade -> 8f + rnd.nextFloat() * 4f
            RoomAct.Window -> 5f + rnd.nextFloat() * 3f
            RoomAct.Sleep -> 10f
        })
    }

    fun choose(t: Float, layout: Map<Room.Slot, String>, rnd: Random) {
        val r = rnd.nextFloat()
        val a = when {
            r < 0.24f && "console" in layout.values -> RoomAct.Play
            r < 0.40f && "beanbag" in layout.values -> RoomAct.Sit
            r < 0.50f && "arcade" in layout.values -> RoomAct.Arcade
            r < 0.62f && act != RoomAct.Window -> RoomAct.Window
            r < 0.72f -> RoomAct.Idle
            else -> RoomAct.Wander
        }
        go(a, t, layout, rnd)
    }

    fun update(t: Float, dt: Float, layout: Map<Room.Slot, String>, wantBed: Boolean, egg: Boolean, rnd: Random) {
        if (egg) { rx = 0f; ry = 0.27f; act = RoomAct.Idle; moving = false; return }
        if (wantBed && act != RoomAct.Sleep) go(RoomAct.Sleep, t, layout, rnd)
        val dx = tx - rx; val dy = ty - ry
        val d = kotlin.math.hypot(dx, dy)
        moving = d > 0.004f
        if (moving) { val k = minOf(1f, SPEED * dt / d); rx += dx * k; ry += dy * k }
        else if (t > until && !wantBed) choose(t, layout, rnd)
    }

    companion object { const val SPEED = 0.26f }
}

private fun nowHour(): Float = java.time.LocalTime.now().let { it.hour + it.minute / 60f }

/** Sky colours through the day (top, bottom), blended between a few key times. */
private val SKY_KEYS = floatArrayOf(0f, 5f, 6.5f, 9f, 17f, 19f, 20.5f, 24f)
private val SKY_TOP = longArrayOf(0xFF0E1433, 0xFF0E1433, 0xFF7D9BD6, 0xFF6EB6F0, 0xFF6EB6F0, 0xFF5B4A8F, 0xFF151A40, 0xFF0E1433)
private val SKY_BOTTOM = longArrayOf(0xFF27305E, 0xFF27305E, 0xFFF7C59F, 0xFFC4E6FA, 0xFFC4E6FA, 0xFFF59E72, 0xFF2E3466, 0xFF27305E)
private fun skyAt(hour: Float, cols: LongArray): Color {
    val h = ((hour % 24f) + 24f) % 24f
    for (i in 0 until SKY_KEYS.size - 1) if (h <= SKY_KEYS[i + 1]) {
        val k = (h - SKY_KEYS[i]) / (SKY_KEYS[i + 1] - SKY_KEYS[i])
        return lerp(Color(cols[i]), Color(cols[i + 1]), k)
    }
    return Color(cols.last())
}

private val BEANBAG = longArrayOf(0xFFE9845F, 0xFFE7A84B, 0xFF6C9BD2, 0xFFD8708F, 0xFF6FB58C, 0xFFE3A869)
private val BULBS = longArrayOf(0xFFFFE08A, 0xFFFF9EC4, 0xFF9EE6FF, 0xFFB8F5A0)
private val BOOKS_DEFAULT = listOf(0xFFE57373, 0xFF64B5F6, 0xFFFFD54F, 0xFF81C784, 0xFFBA68C8, 0xFFFF8A65)

/**
 * The room. One frame clock drives everything (~30 fps, ~10 with Calm visuals); the companion's plans live in a
 * plain object the loop updates, and everything size-dependent (paths, brushes) is built once in drawWithCache.
 * [hourOverride] and [start] pin the time and the companion's activity (for previews and tests).
 */
@Composable
internal fun RoomScene(view: RoomStore.View, pet: Repo.PetState, modifier: Modifier = Modifier, hourOverride: Float? = null,
                       start: RoomAct? = null, highlight: Room.Slot? = null, onSay: (String) -> Unit = {}, onLamp: (Boolean) -> Unit = {},
                       onPat: (() -> Unit)? = null) {
    val calm = LocalCalm.current
    val clock = remember { mutableFloatStateOf(0f) }
    val hourState = remember { mutableFloatStateOf(hourOverride ?: nowHour()) }
    val rnd = remember { Random(System.nanoTime()) }
    // Starts where it makes sense right away (in bed at night), so the very first frame already looks lived in.
    val mover = remember {
        Mover().apply {
            val bed = Room.bedtime(hourOverride ?: nowHour()) || pet.mood == Pet.Mood.Sleepy
            go(start ?: if (bed) RoomAct.Sleep else RoomAct.Idle, 0f, view.layout, rnd, stay = if (start != null) 1e6f else 1.5f, instant = true)
            started = true
        }
    }
    val kicks = remember { FloatArray(Room.ITEMS.size) { -100f } }
    val hearts = remember { ArrayList<Heart>() }
    val bounce = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val viewNow by rememberUpdatedState(view)
    val petNow by rememberUpdatedState(pet)
    val sayNow by rememberUpdatedState(onSay)
    val lampNow by rememberUpdatedState(onLamp)
    val patNow by rememberUpdatedState(onPat)
    val geoRef = remember { arrayOfNulls<RoomGeo>(1) }
    // Stars, dust motes and twinkle phases, made once.
    val stars = remember { val r = Random(7); FloatArray(26 * 3) { r.nextFloat() } }
    val motes = remember { val r = Random(5); FloatArray(12 * 3) { r.nextFloat() } }

    fun wantBed() = Room.bedtime(hourState.floatValue) || petNow.mood == Pet.Mood.Sleepy
    LaunchedEffect(calm, hourOverride) {
        val step = if (calm) 100L else 33L
        var last = -1000L
        var prev = 0f
        val t0 = withInfiniteAnimationFrameMillis { it }
        while (true) withInfiniteAnimationFrameMillis { ms ->
            if (ms - last >= step) {
                last = ms
                val t = (ms - t0) / 1000f
                val dt = (t - prev).coerceIn(0f, 0.25f); prev = t
                val layout = viewNow.layout
                if (!mover.started) {
                    mover.started = true
                    when {
                        start != null -> mover.go(start, t, layout, rnd, stay = 1e6f, instant = true)
                        wantBed() -> mover.go(RoomAct.Sleep, t, layout, rnd, instant = true)
                        else -> mover.go(RoomAct.Idle, t, layout, rnd, stay = 1.5f, instant = true)
                    }
                }
                if (start == null) mover.update(t, dt, layout, wantBed(), petNow.stage == 0, rnd)
                for (i in hearts.indices.reversed()) if (t - hearts[i].born > 1.6f) hearts.removeAt(i)
                // The clock on the wall and the sky move with real time; checked about every ten seconds.
                if (hourOverride == null && (ms / 10_000L) != ((ms - step) / 10_000L)) {
                    val h = nowHour(); if (abs(h - hourState.floatValue) > 0.01f) hourState.floatValue = h
                }
                clock.floatValue = t
            }
        }
    }

    fun tap(pos: Offset) {
        val g = geoRef[0] ?: return
        val v = viewNow
        val t = clock.floatValue
        mover.fingerAt = t; mover.fx = pos.x; mover.fy = pos.y
        // The companion first.
        val px = g.x(mover.rx).coerceIn(g.petS / 2, g.w - g.petS / 2); val feet = g.y(mover.ry)
        if (pos.x in px - g.petS * 0.6f..px + g.petS * 0.6f && pos.y in feet - g.petS * 0.8f..feet + g.petS * 0.08f) {
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
            mover.awake = t
            if (hearts.size < 12) repeat(3) { hearts += Heart(t + it * 0.08f, (Math.random().toFloat() - 0.5f) * 0.7f, 0.7f + Math.random().toFloat() * 0.5f) }
            scope.launch { bounce.snapTo(1f); bounce.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = 260f)) }
            patNow?.invoke()
            return
        }
        val order = arrayOf(Room.Slot.FloorLeft, Room.Slot.FloorRight, Room.Slot.Left, Room.Slot.Right, Room.Slot.WallLeft, Room.Slot.WallRight, Room.Slot.Ceiling)
        for (s in order) {
            val id = v.layout[s] ?: continue
            if (!g.slotRect(s).contains(pos)) continue
            val idx = Room.ITEMS.indexOfFirst { it.id == id }
            if (idx >= 0) kicks[idx] = t
            val name = petNow.name
            val busy = petNow.stage == 0 || wantBed()
            when (id) {
                "lamp" -> { lampNow(!v.lampOn); sayNow(if (v.lampOn) "Lamp off. Cosy." else "Lamp on ✨") }
                "plant" -> sayNow("*rustle rustle* 🌿")
                "fishbowl" -> sayNow("Blub blub! 🐠")
                "poster" -> sayNow(v.topGame?.let { "Your most-played: $it" } ?: "A poster for your next favourite game")
                "trophies" -> sayNow("${v.facts.trophies} ${if (v.facts.trophies == 1) "trophy" else "trophies"} earned 🏆")
                "frame" -> sayNow("${v.facts.achievements} achievements earned with the app 🏅")
                "clock" -> sayNow("It's ${java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))}")
                "bookshelf" -> sayNow("${v.games} games in your library 📚")
                "record" -> sayNow("♪ la la la ♪")
                "tree" -> sayNow("Twinkle twinkle 🎄")
                "lights" -> sayNow("So sparkly ✨")
                "moon" -> sayNow("Journey seasons finished: ${v.facts.seasons} 🌙")
                "console" -> { sayNow(v.recentGame?.let { "Last played: $it 🎮" } ?: "Game time? 🎮"); if (!busy && start == null) mover.go(RoomAct.Play, t, v.layout, rnd) }
                "arcade" -> { sayNow(if (v.starBest > 0) "Star Catch best: ${v.starBest} ⭐" else "Insert coin! 🕹️"); if (!busy && start == null) mover.go(RoomAct.Arcade, t, v.layout, rnd) }
                "beanbag" -> { sayNow("Comfy!"); if (!busy && start == null) mover.go(RoomAct.Sit, t, v.layout, rnd) }
                "bed" -> { sayNow(if (busy) "Shh… $name is asleep 💤" else "A little nap? 😴"); if (!busy && start == null) mover.go(RoomAct.Sleep, t, v.layout, rnd, stay = 9f) }
            }
            return
        }
        if (pos.x in g.winL..g.winR && pos.y in g.winT..g.winB) {
            sayNow(when (Room.daypart(hourState.floatValue)) {
                Room.Daypart.Morning -> "Good morning! ☀️"
                Room.Daypart.Day -> "What a lovely day out there."
                Room.Daypart.Evening -> "Pretty sunset 🌇"
                Room.Daypart.Night -> "Look at all the stars ✨"
            })
        }
    }

    Spacer(modifier
        .pointerInput(Unit) { detectTapGestures { tap(it) } }
        // Follow your finger with its eyes, without taking the touch away from taps.
        .pointerInput(Unit) {
            awaitEachGesture {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val c = e.changes.firstOrNull() ?: break
                    mover.fingerAt = clock.floatValue; mover.fx = c.position.x; mover.fy = c.position.y
                    if (!c.pressed) break
                }
            }
        }
        .drawWithCache {
            val g = RoomGeo(size.width, size.height); geoRef[0] = g
            val u = g.u
            val hour = hourState.floatValue
            val dark = Room.darkness(hour)
            val warm = ((1f - abs(hour - 6.8f) / 1.6f).coerceAtLeast(0f) + (1f - abs(hour - 19f) / 1.8f).coerceAtLeast(0f)).coerceIn(0f, 1f)
            val (_, wTop, wBottom) = Room.WALLS[view.wall.coerceIn(0, Room.WALLS.lastIndex)]
            val wallBrush = Brush.verticalGradient(listOf(Color(wTop), Color(wBottom)), 0f, g.floorY)
            val floorCol = Color(Room.FLOORS[view.floor.coerceIn(0, Room.FLOORS.lastIndex)].second)
            val floorBrush = Brush.verticalGradient(listOf(lerp(floorCol, Color.Black, 0.18f), floorCol, lerp(floorCol, Color.White, 0.08f)), g.floorY, g.h)
            val skyBrush = Brush.verticalGradient(listOf(skyAt(hour, SKY_TOP), skyAt(hour, SKY_BOTTOM)), g.winT, g.winB)
            // Wallpaper: dots on even papers, soft stripes on odd ones.
            val pattern = Path().apply {
                val step = 0.075f * u
                var row = 0; var y = step / 2
                while (y < g.floorY) {
                    var x = if (row % 2 == 0) step / 2 else step
                    if (view.wall % 2 == 0) while (x < g.w) { addOval(Rect(Offset(x, y), 0.007f * u)); x += step }
                    row++; y += step
                }
                if (view.wall % 2 == 1) { var x = step / 2; while (x < g.w) { addRect(Rect(x, 0f, x + 0.022f * u, g.floorY)); x += step } }
            }
            // Floorboards that spread out towards you.
            val planks = Path().apply {
                val n = 7
                var prevY = g.floorY
                for (i in 1..n) {
                    val f = i / n.toFloat(); val y = g.floorY + g.depth * f * f * 0.9f + g.depth * f * 0.1f
                    moveTo(0f, y); lineTo(g.w, y)
                    val seam = 0.42f * u * (0.6f + f)
                    var x = ((i * 0.37f) % 1f) * seam
                    while (x < g.w) { moveTo(x, prevY); lineTo(x, y); x += seam }
                    prevY = y
                }
            }
            val hills = Path().apply {
                moveTo(g.winL, g.winB); lineTo(g.winL, g.winB - 0.1f * u)
                quadraticTo(g.winL + 0.12f * u, g.winB - 0.2f * u, g.cx, g.winB - 0.1f * u)
                quadraticTo(g.winR - 0.1f * u, g.winB - 0.17f * u, g.winR, g.winB - 0.12f * u)
                lineTo(g.winR, g.winB); close()
            }
            val hillsBack = Path().apply {
                moveTo(g.winL, g.winB); lineTo(g.winL, g.winB - 0.17f * u)
                quadraticTo(g.cx + 0.05f * u, g.winB - 0.32f * u, g.winR, g.winB - 0.16f * u)
                lineTo(g.winR, g.winB); close()
            }
            val curtainL = curtain(g, -1f); val curtainR = curtain(g, 1f)
            // A patch of light on the floor under the window (sun by day, moonlight at night), slanting with the hour.
            val skew = ((12f - hour) / 6f).coerceIn(-1f, 1f) * -0.16f * u
            val beam = Path().apply {
                moveTo(g.winL + 0.02f * u, g.floorY + 0.005f * u); lineTo(g.winR - 0.02f * u, g.floorY + 0.005f * u)
                lineTo(g.winR + skew + 0.07f * u, g.floorY + 0.36f * u); lineTo(g.winL + skew - 0.07f * u, g.floorY + 0.36f * u); close()
            }
            val beamBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0f)), g.floorY, g.floorY + 0.36f * u)
            val crescent = Path().apply {
                op(Path().apply { addOval(Rect(Offset.Zero, 0.05f * u)) }, Path().apply { addOval(Rect(Offset(0.022f * u, -0.012f * u), 0.045f * u)) }, PathOperation.Difference)
            }
            val warmGlow = Brush.radialGradient(listOf(Color(0xFFFFD58A).copy(alpha = 0.55f), Color(0xFFFFB45A).copy(alpha = 0.18f), Color.Transparent), Offset.Zero, 0.6f * u)
            val bulbGlow = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.5f), Color.Transparent), Offset.Zero, 0.045f * u)
            val tvCol = Color(view.recentColor)
            val tvGlow = Brush.radialGradient(listOf(tvCol.copy(alpha = 0.45f), tvCol.copy(alpha = 0.12f), Color.Transparent), Offset.Zero, 0.5f * u)
            val front = Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF120E1E).copy(alpha = 0.35f)), g.h - g.depth * 0.45f, g.h)
            val vignette = Brush.radialGradient(listOf(Color.Transparent, Color(0xFF070914).copy(alpha = 0.55f)), Offset(g.cx, g.h * 0.55f), maxOf(g.w, g.h) * 0.75f)
            val dash = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 6.dp.toPx())), cap = StrokeCap.Round)
            val rugA = Color.hsv(pet.hue, 0.38f, 0.78f); val rugB = Color.hsv(pet.hue, 0.22f, 0.92f)
            val beanCol = Color(BEANBAG[view.wall % BEANBAG.size])
            val books = view.books.ifEmpty { BOOKS_DEFAULT }

            onDrawBehind {
                val t = clock.floatValue
                val tt = if (calm) 0f else t    // ambient motion that stops under Calm visuals
                val layout = view.layout
                fun has(id: String) = layout.containsValue(id)
                fun kick(id: String): Float { val i = Room.ITEMS.indexOfFirst { it.id == id }; return if (i >= 0) t - kicks[i] else 100f }

                // ---- wall
                drawRect(wallBrush, Offset.Zero, Size(g.w, g.floorY))
                drawPath(pattern, Color.White.copy(alpha = 0.07f))
                drawRect(Color.Black.copy(alpha = 0.10f), Offset.Zero, Size(g.w, 0.025f * u))   // crown moulding shadow
                drawRect(Color.White.copy(alpha = 0.12f), Offset(0f, 0.025f * u), Size(g.w, 0.008f * u))

                // ---- window
                clipRect(g.winL, g.winT, g.winR, g.winB) {
                    drawRect(skyBrush, Offset(g.winL, g.winT), Size(g.winW, g.winB - g.winT))
                    if (dark > 0.05f) for (i in 0 until stars.size / 3) {
                        val tw = if (calm) 0.8f else 0.55f + 0.45f * sin(t * 1.7f + i * 2.1f)
                        drawCircle(Color.White.copy(alpha = dark * tw * (0.4f + 0.6f * stars[i * 3 + 2])), (0.6f + stars[i * 3 + 2] * 1.3f) * density,
                            Offset(g.winL + stars[i * 3] * g.winW, g.winT + stars[i * 3 + 1] * (g.winB - g.winT) * 0.75f))
                    }
                    // Sun by day, moon by night, arcing across the window.
                    val dayK = ((hour - 6f) / 13f)
                    if (dayK in 0f..1f) {
                        val sx = g.winL + g.winW * (0.1f + 0.8f * dayK); val sy = g.winB - 0.06f * u - sin(dayK * PI.toFloat()) * (g.winB - g.winT) * 0.62f
                        val sunCol = lerp(Color(0xFFFFF3B0), Color(0xFFFFA866), warm)
                        drawCircle(sunCol.copy(alpha = 0.25f), 0.085f * u, Offset(sx, sy))
                        drawCircle(sunCol, 0.05f * u, Offset(sx, sy))
                    }
                    if (dark > 0.3f) {
                        val nk = (((hour + 24f - 19f) % 24f) / 12f).coerceIn(0f, 1f)
                        val mx = g.winL + g.winW * (0.15f + 0.7f * nk); val my = g.winT + (g.winB - g.winT) * (0.42f - sin(nk * PI.toFloat()) * 0.25f)
                        drawCircle(Color(0xFFE6ECFF).copy(alpha = 0.18f * dark), 0.09f * u, Offset(mx, my))
                        translate(mx, my) { drawPath(crescent, Color(0xFFF4F1DE).copy(alpha = dark)) }
                    }
                    // Clouds drifting by in daylight.
                    if (dark < 0.9f) for (k in 0 until 2) {
                        val x = g.winL + (((tt * 0.012f + k * 0.55f) % 1.4f) - 0.2f) * g.winW
                        val y = g.winT + (g.winB - g.winT) * (0.25f + k * 0.22f)
                        val c = lerp(Color.White, Color(0xFFFFC8A8), warm).copy(alpha = 0.85f * (1f - dark))
                        val r = 0.032f * u
                        drawCircle(c, r, Offset(x, y)); drawCircle(c, r * 1.3f, Offset(x + r * 1.2f, y - r * 0.4f)); drawCircle(c, r, Offset(x + r * 2.4f, y))
                        drawRoundRect(c, Offset(x - r * 0.2f, y), Size(r * 2.8f, r), CornerRadius(r / 2))
                    }
                    drawPath(hillsBack, lerp(lerp(Color(0xFF7FB58A), Color(0xFF8A6A9A), warm), Color(0xFF1A2244), dark))
                    drawPath(hills, lerp(lerp(Color(0xFF5E9E6E), Color(0xFF6B4E7E), warm), Color(0xFF121833), dark))
                }
                val frame = Color(0xFFF6EFE4)
                drawRect(frame, Offset(g.winL - 0.018f * u, g.winT - 0.018f * u), Size(g.winW + 0.036f * u, g.winB - g.winT + 0.036f * u), style = Stroke(0.022f * u))
                drawLine(frame, Offset(g.cx, g.winT), Offset(g.cx, g.winB), 0.014f * u)
                drawLine(frame, Offset(g.winL, (g.winT + g.winB) / 2), Offset(g.winR, (g.winT + g.winB) / 2), 0.014f * u)
                drawLine(Color.White.copy(alpha = 0.25f), Offset(g.winL + 0.03f * u, g.winT + 0.1f * u), Offset(g.winL + 0.08f * u, g.winT + 0.03f * u), 0.008f * u, StrokeCap.Round)
                drawRoundRect(lerp(frame, Color.Black, 0.08f), Offset(g.winL - 0.045f * u, g.winB + 0.01f * u), Size(g.winW + 0.09f * u, 0.028f * u), CornerRadius(0.008f * u))
                // Curtain rod and curtains.
                val rodY = g.winT - 0.055f * u
                drawLine(Color(0xFF6B4A3A), Offset(g.winL - 0.11f * u, rodY), Offset(g.winR + 0.11f * u, rodY), 0.012f * u, StrokeCap.Round)
                for (sx in SIDES) drawCircle(Color(0xFF6B4A3A), 0.016f * u, Offset(g.cx + sx * (g.winW / 2 + 0.11f * u), rodY))
                val sway = sin(tt * 0.8f) * 0.004f * u
                translate(sway, 0f) { drawPath(curtainL, Color(0xFFF4E3CF)); drawPath(curtainL, Color(0xFFE2C9AE), style = Stroke(0.004f * u)) }
                translate(-sway, 0f) { drawPath(curtainR, Color(0xFFF4E3CF)); drawPath(curtainR, Color(0xFFE2C9AE), style = Stroke(0.004f * u)) }

                // ---- floor
                drawRect(floorBrush, Offset(0f, g.floorY), Size(g.w, g.depth))
                drawPath(planks, Color.Black.copy(alpha = 0.13f), style = Stroke(0.004f * u))
                drawRect(Color(0xFFF3EADF), Offset(0f, g.floorY - 0.03f * u), Size(g.w, 0.03f * u))   // skirting board
                drawRect(Color.Black.copy(alpha = 0.12f), Offset(0f, g.floorY), Size(g.w, 0.008f * u))
                drawPath(beam, beamBrush, alpha = (1f - dark) * (0.6f + 0.4f * (1f - warm)))
                if (dark > 0.4f) drawPath(beam, beamBrush, alpha = 0.35f * dark, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color(0xFFBFD0FF), androidx.compose.ui.graphics.BlendMode.Modulate))
                if (!calm && dark < 0.6f) for (i in 0 until motes.size / 3) {
                    val ph = (t * 0.03f * (0.5f + motes[i * 3 + 2]) + motes[i * 3]) % 1f
                    val mx = g.winL + skew * ph + motes[i * 3 + 1] * g.winW + sin(t * 0.6f + i) * 0.01f * u
                    val my = g.winB + ph * (g.floorY + 0.3f * u - g.winB)
                    drawCircle(Color.White.copy(alpha = 0.35f * (1f - dark) * sin(ph * PI.toFloat())), 0.004f * u + motes[i * 3 + 2] * 0.003f * u, Offset(mx, my))
                }
                // Rug in the companion's colour.
                val rugC = Offset(g.cx, g.y(0.25f))
                drawOval(Color.Black.copy(alpha = 0.12f), Offset(rugC.x - 0.4f * u, rugC.y - 0.09f * u), Size(0.8f * u, 0.2f * u))
                drawOval(rugA, Offset(rugC.x - 0.39f * u, rugC.y - 0.1f * u), Size(0.78f * u, 0.19f * u))
                drawOval(rugB, Offset(rugC.x - 0.32f * u, rugC.y - 0.077f * u), Size(0.64f * u, 0.144f * u), style = Stroke(0.012f * u))
                drawOval(rugB.copy(alpha = 0.6f), Offset(rugC.x - 0.22f * u, rugC.y - 0.05f * u), Size(0.44f * u, 0.09f * u), style = Stroke(0.008f * u))
                drawOval(rugB.copy(alpha = 0.35f), Offset(rugC.x - 0.1f * u, rugC.y - 0.022f * u), Size(0.2f * u, 0.044f * u))

                drawRect(front, Offset(0f, g.h - g.depth * 0.45f), Size(g.w, g.depth * 0.45f))

                // ---- wall decor and ceiling
                for (s in WALL_SLOTS) layout[s]?.let { id ->
                    val ax = g.anchorX(s); val ay = g.anchorY(s)
                    when (id) {
                        "poster" -> drawPoster(ax, ay, u, Color(view.topColor))
                        "clock" -> drawClock(ax, ay, u, hour)
                        "trophies" -> drawTrophies(ax, ay, u, view.facts.trophies, t, calm, kick("trophies"))
                        "frame" -> drawMedalFrame(ax, ay, u)
                    }
                }
                if (layout[Room.Slot.Ceiling] == "moon") drawMoonMobile(g, tt, crescent, kick("moon"))

                // ---- furniture (small things sit further back, so they go first)
                for (s in FLOOR_SLOTS) layout[s]?.let { id ->
                    val ax = g.anchorX(s); val ay = g.anchorY(s)
                    when (id) {
                        "plant" -> drawPlant(ax, ay, u, tt, kick("plant"))
                        "lamp" -> drawLamp(ax, ay, u, view.lampOn)
                        "fishbowl" -> drawFishbowl(ax, ay, u, t, calm, kick("fishbowl"))
                        "record" -> drawRecord(ax, ay, u, t, kick("record"))
                        "tree" -> drawTree(ax, ay, u, t, calm, kick("tree"))
                    }
                }
                val playing = mover.act == RoomAct.Play && !mover.moving
                val arcading = mover.act == RoomAct.Arcade && !mover.moving
                for (s in BIG_SLOTS) layout[s]?.let { id ->
                    val ax = g.anchorX(s); val ay = g.anchorY(s); val side = if (s == Room.Slot.Left) -1f else 1f
                    when (id) {
                        "bed" -> drawBed(ax, ay, u, side, rugA)
                        "console" -> drawConsole(ax, ay, u, t, tvCol, playing || kick("console") < 6f)
                        "beanbag" -> drawBeanbag(ax, ay, u, beanCol)
                        "bookshelf" -> drawBookshelf(ax, ay, u, books, t, kick("bookshelf"))
                        "arcade" -> drawArcade(ax, ay, u, t, arcading || kick("arcade") < 6f)
                    }
                }

                // ---- the companion
                val sleeping = mover.act == RoomAct.Sleep && !mover.moving
                val inBed = sleeping && BIG_SLOTS.any { layout[it] == "bed" }
                val s = g.petS * (if (inBed) 0.85f else 1f)    // curled up
                val px = g.x(mover.rx).coerceIn(s / 2, g.w - s / 2)
                val feet = g.y(mover.ry) - (if (mover.moving) abs(sin(t * 9f)) * 0.022f * u else 0f)
                if (pet.stage == 0) {
                    drawOval(Color.hsv(pet.hue, 0.25f, 0.95f), Offset(px - 0.12f * u, feet - 0.035f * u), Size(0.24f * u, 0.07f * u))
                    drawOval(Color.hsv(pet.hue, 0.35f, 0.8f), Offset(px - 0.12f * u, feet - 0.035f * u), Size(0.24f * u, 0.07f * u), style = Stroke(0.006f * u))
                }
                val recentFinger = t - mover.fingerAt < 2.5f
                val look = when {
                    recentFinger -> Offset(((mover.fx - px) / (g.w * 0.3f)).coerceIn(-1f, 1f), ((mover.fy - (feet - s * 0.4f)) / (g.h * 0.3f)).coerceIn(-1f, 1f))
                    mover.moving -> Offset(sign(mover.tx - mover.rx) * 0.8f, 0.1f)
                    playing || arcading -> Offset(-sign(mover.rx) * 0.9f, -0.3f)
                    mover.act == RoomAct.Window -> Offset(sin(tt * 0.4f) * 0.3f, -1f)
                    else -> Offset(sin(tt * 0.45f) * 0.5f, 0f)
                }
                val mood = when { sleeping -> Pet.Mood.Sleepy; pet.mood == Pet.Mood.Sleepy -> Pet.Mood.Content; else -> pet.mood }
                val left = px - s / 2; val top = feet - s * 0.88f
                inset(left, top, g.w - left - s, g.h - top - s) {
                    drawPet(pet.stage, pet.hue, mood, pet.level, t, look, bounce.value, mover.awake, hearts, pet.hat, pet.form)
                }
                if (playing && pet.stage > 0) {
                    // A little controller in its paws.
                    val cy = feet - s * 0.2f
                    drawRoundRect(Color(0xFF2E2B3A), Offset(px - s * 0.14f, cy - s * 0.045f), Size(s * 0.28f, s * 0.09f), CornerRadius(s * 0.045f))
                    drawCircle(Color(0xFFFF6B9A), s * 0.016f, Offset(px + s * 0.07f, cy))
                    drawCircle(Color(0xFF6BD3FF), s * 0.016f, Offset(px + s * 0.1f, cy - s * 0.015f))
                    drawRect(Color(0xFFDDDDE8), Offset(px - s * 0.1f, cy - s * 0.008f), Size(s * 0.05f, s * 0.016f))
                }
                if (sleeping) {
                    val bedSlot = BIG_SLOTS.firstOrNull { layout[it] == "bed" }
                    if (bedSlot != null) {
                        // Tucked in.
                        val ax = g.anchorX(bedSlot); val ay = g.anchorY(bedSlot); val side = if (bedSlot == Room.Slot.Left) -1f else 1f
                        val bw = 0.34f * u
                        val l = if (side < 0) ax - bw / 2 + 0.07f * u else ax - bw / 2 + 0.01f * u
                        val r = if (side < 0) ax + bw / 2 - 0.01f * u else ax + bw / 2 - 0.07f * u
                        val top2 = feet - s * 0.24f + sin(t * 1.2f) * 0.002f * u     // rises and falls as it breathes
                        val bottom2 = ay - 0.07f * u
                        drawRoundRect(rugA, Offset(l, top2), Size(r - l, bottom2 - top2), CornerRadius(0.025f * u))
                        drawLine(rugB, Offset(l + 0.012f * u, top2 + 0.01f * u), Offset(r - 0.012f * u, top2 + 0.01f * u), 0.009f * u, StrokeCap.Round)
                        for (k in 1..3) drawLine(rugB.copy(alpha = 0.5f), Offset(l + (r - l) * k / 4f, top2 + 0.022f * u), Offset(l + (r - l) * k / 4f, bottom2 - 0.005f * u), 0.004f * u)
                    }
                }

                // ---- light: evening warmth, the night, then everything that glows
                if (warm > 0.02f) drawRect(Color(0xFFFF9A5A).copy(alpha = 0.08f * warm), Offset.Zero, size)
                if (dark > 0.02f) drawRect(Color(0xFF0A0F2A).copy(alpha = 0.48f * dark), Offset.Zero, size)
                if (dark > 0.02f) drawRect(vignette, Offset.Zero, size, alpha = dark)
                for (s2 in FLOOR_SLOTS) if (layout[s2] == "lamp" && view.lampOn) {
                    val ax = g.anchorX(s2); val ay = g.anchorY(s2)
                    translate(ax, ay - 0.27f * u) { drawCircle(warmGlow, 0.6f * u, Offset.Zero, alpha = 0.25f + 0.75f * dark) }
                    drawOval(Color(0xFFFFD58A).copy(alpha = 0.12f + 0.12f * dark), Offset(ax - 0.16f * u, ay - 0.02f * u), Size(0.32f * u, 0.07f * u))
                    drawCircle(Color(0xFFFFF1C4), 0.018f * u, Offset(ax, ay - 0.255f * u))
                }
                for (s2 in BIG_SLOTS) {
                    val id = layout[s2] ?: continue
                    val ax = g.anchorX(s2); val ay = g.anchorY(s2)
                    if (id == "console" && (playing || kick("console") < 6f)) {
                        if (dark > 0.05f) translate(ax, ay - 0.19f * u) { drawCircle(tvGlow, 0.5f * u, Offset.Zero, alpha = dark) }
                        drawTvScreen(ax, ay, u, t, tvCol, dark * 0.6f)
                    }
                    if (id == "arcade" && dark > 0.05f) translate(ax, ay - 0.33f * u) { drawCircle(tvGlow, 0.35f * u, Offset.Zero, alpha = 0.7f * dark) }
                }
                for (s2 in FLOOR_SLOTS) if (layout[s2] == "tree" && dark > 0.05f) {
                    translate(g.anchorX(s2), g.anchorY(s2) - 0.12f * u) { drawCircle(bulbGlow, 0.045f * u, Offset.Zero, alpha = dark) }
                }
                if (layout[Room.Slot.Ceiling] == "lights") drawLights(g, t, calm, dark, kick("lights"), bulbGlow)

                // ---- decorating: show the spot you're choosing for
                highlight?.let { hs ->
                    val r = g.slotRect(hs)
                    val a = 0.55f + 0.35f * sin(t * 4f)
                    drawRoundRect(Color.White.copy(alpha = 0.10f * a), r.topLeft, r.size, CornerRadius(0.03f * u))
                    drawRoundRect(Color.White.copy(alpha = a), r.topLeft, r.size, CornerRadius(0.03f * u), style = dash)
                }
            }
        })
}

private val WALL_SLOTS = arrayOf(Room.Slot.WallLeft, Room.Slot.WallRight)
private val FLOOR_SLOTS = arrayOf(Room.Slot.FloorLeft, Room.Slot.FloorRight)
private val BIG_SLOTS = arrayOf(Room.Slot.Left, Room.Slot.Right)

/** A curtain gathered with a tie at the side of the window ([side] -1 left, 1 right). */
private fun curtain(g: RoomGeo, side: Float): Path {
    val u = g.u
    val edge = if (side < 0) g.winL else g.winR        // the window edge it hangs by
    val outer = edge + side * 0.065f * u
    val inner = edge - side * 0.06f * u
    val top = g.winT - 0.055f * u
    val tie = g.winT + (g.winB - g.winT) * 0.58f
    val bottom = g.winB + 0.07f * u
    return Path().apply {
        moveTo(outer, top); lineTo(inner, top)
        quadraticTo(inner - side * 0.005f * u, tie - 0.12f * u, edge + side * 0.035f * u, tie)
        quadraticTo(edge + side * 0.01f * u, bottom - 0.04f * u, edge - side * 0.01f * u, bottom)
        lineTo(outer + side * 0.01f * u, bottom)
        quadraticTo(outer - side * 0.01f * u, tie, outer, top)
        close()
    }
}

// ------------------------------------------------------------------------------------------------ furniture

private val INK = Color(0xFF2A2238)
private val WOOD = Color(0xFF8A5A3C)
private val WOOD_DARK = Color(0xFF6B4430)

private fun DrawScope.drawBed(bx: Float, by: Float, u: Float, side: Float, quilt: Color) {
    val w = 0.34f * u
    val l = bx - w / 2
    // Legs and frame
    for (k in SIDES) drawRect(WOOD_DARK, Offset(bx + k * (w / 2 - 0.03f * u) - 0.01f * u, by - 0.03f * u), Size(0.02f * u, 0.03f * u))
    drawRoundRect(WOOD, Offset(l, by - 0.075f * u), Size(w, 0.05f * u), CornerRadius(0.01f * u))
    // Headboard on the wall side, footboard on the other
    val hx = if (side < 0) l - 0.005f * u else l + w - 0.04f * u
    drawRoundRect(WOOD, Offset(hx, by - 0.24f * u), Size(0.045f * u, 0.22f * u), CornerRadius(0.02f * u, 0.02f * u))
    drawRoundRect(WOOD_DARK, Offset(hx + 0.008f * u, by - 0.22f * u), Size(0.029f * u, 0.12f * u), CornerRadius(0.01f * u))
    val fx = if (side < 0) l + w - 0.03f * u else l - 0.005f * u
    drawRoundRect(WOOD, Offset(fx, by - 0.14f * u), Size(0.035f * u, 0.12f * u), CornerRadius(0.015f * u))
    // Mattress, pillow, blanket
    drawRoundRect(Color(0xFFF3EBDD), Offset(l + 0.02f * u, by - 0.12f * u), Size(w - 0.04f * u, 0.05f * u), CornerRadius(0.02f * u))
    val pxp = if (side < 0) l + 0.045f * u else l + w - 0.135f * u
    drawRoundRect(Color.White, Offset(pxp, by - 0.145f * u), Size(0.09f * u, 0.04f * u), CornerRadius(0.02f * u))
    drawRoundRect(Color.Black.copy(alpha = 0.06f), Offset(pxp, by - 0.12f * u), Size(0.09f * u, 0.015f * u), CornerRadius(0.01f * u))
    val bl = if (side < 0) l + 0.14f * u else l + 0.02f * u
    val bw = w - 0.16f * u
    drawRoundRect(quilt, Offset(bl, by - 0.115f * u), Size(bw, 0.065f * u), CornerRadius(0.015f * u))
    drawLine(lerp(quilt, Color.White, 0.4f), Offset(bl + 0.01f * u, by - 0.105f * u), Offset(bl + bw - 0.01f * u, by - 0.105f * u), 0.008f * u, StrokeCap.Round)
    for (k in 1..3) drawLine(lerp(quilt, Color.White, 0.25f), Offset(bl + bw * k / 4f, by - 0.098f * u), Offset(bl + bw * k / 4f, by - 0.055f * u), 0.004f * u)
}

private fun DrawScope.drawTvScreen(bx: Float, by: Float, u: Float, t: Float, col: Color, alpha: Float = 1f) {
    val l = bx - 0.115f * u; val top = by - 0.27f * u; val w = 0.23f * u; val h = 0.14f * u
    clipRect(l, top, l + w, top + h) {
        drawRect(lerp(col, Color(0xFF0B0B18), 0.55f), Offset(l, top), Size(w, h), alpha = alpha)
        // Soft moving blobs and a little hopping hero: a gentle, made-up game.
        for (k in 0 until 3) {
            val x = l + w * (0.5f + 0.4f * sin(t * (0.6f + k * 0.25f) + k * 2f))
            val y = top + h * (0.5f + 0.3f * cos(t * (0.5f + k * 0.2f) + k))
            drawCircle(lerp(col, Color.White, 0.2f * k).copy(alpha = 0.55f * alpha), h * (0.28f - k * 0.05f), Offset(x, y))
        }
        drawRect(Color.Black.copy(alpha = 0.25f * alpha), Offset(l, top + h * 0.78f), Size(w, h * 0.22f))
        val hx = l + w * (0.15f + ((t * 0.18f) % 0.7f)); val hy = top + h * 0.78f - abs(sin(t * 4f)) * h * 0.25f
        drawRoundRect(Color.White.copy(alpha = 0.9f * alpha), Offset(hx, hy - h * 0.12f), Size(h * 0.1f, h * 0.12f), CornerRadius(h * 0.02f))
        for (k in 0 until 5) drawLine(Color.White.copy(alpha = 0.05f * alpha), Offset(l, top + h * k / 5f), Offset(l + w, top + h * k / 5f), 1f)
    }
}

private fun DrawScope.drawConsole(bx: Float, by: Float, u: Float, t: Float, col: Color, on: Boolean) {
    // Low cabinet
    drawRoundRect(WOOD_DARK, Offset(bx - 0.16f * u, by - 0.095f * u), Size(0.32f * u, 0.085f * u), CornerRadius(0.012f * u))
    drawRoundRect(WOOD, Offset(bx - 0.15f * u, by - 0.085f * u), Size(0.14f * u, 0.065f * u), CornerRadius(0.008f * u))
    drawRoundRect(WOOD, Offset(bx + 0.01f * u, by - 0.085f * u), Size(0.14f * u, 0.065f * u), CornerRadius(0.008f * u))
    for (k in SIDES) drawCircle(Color(0xFFE8C88A), 0.006f * u, Offset(bx + k * 0.025f * u, by - 0.052f * u))
    for (k in SIDES) drawRect(WOOD_DARK, Offset(bx + k * 0.13f * u - 0.008f * u, by - 0.012f * u), Size(0.016f * u, 0.012f * u))
    // Console on the cabinet, with a blinking light
    drawRoundRect(Color(0xFFEDEAF5), Offset(bx + 0.06f * u, by - 0.12f * u), Size(0.08f * u, 0.025f * u), CornerRadius(0.006f * u))
    drawCircle(if (on || (t % 2f) < 1.6f) Color(0xFF6CF0A0) else Color(0xFF3B8A5E), 0.005f * u, Offset(bx + 0.125f * u, by - 0.107f * u))
    // TV on a small stand
    drawRect(Color(0xFF2B2935), Offset(bx - 0.02f * u, by - 0.125f * u), Size(0.04f * u, 0.03f * u))
    drawRoundRect(Color(0xFF2B2935), Offset(bx - 0.06f * u, by - 0.105f * u), Size(0.12f * u, 0.012f * u), CornerRadius(0.006f * u))
    drawRoundRect(Color(0xFF22212B), Offset(bx - 0.13f * u, by - 0.285f * u), Size(0.26f * u, 0.17f * u), CornerRadius(0.014f * u))
    if (on) drawTvScreen(bx, by, u, t, col)
    else {
        drawRect(Color(0xFF34323F), Offset(bx - 0.115f * u, by - 0.27f * u), Size(0.23f * u, 0.14f * u))
        drawLine(Color.White.copy(alpha = 0.08f), Offset(bx - 0.09f * u, by - 0.15f * u), Offset(bx - 0.02f * u, by - 0.26f * u), 0.02f * u)
    }
}

private fun DrawScope.drawBeanbag(bx: Float, by: Float, u: Float, col: Color) {
    val dark = lerp(col, Color.Black, 0.25f); val light = lerp(col, Color.White, 0.3f)
    drawOval(Color.Black.copy(alpha = 0.15f), Offset(bx - 0.17f * u, by - 0.025f * u), Size(0.34f * u, 0.04f * u))
    drawOval(lerp(col, Color.Black, 0.12f), Offset(bx - 0.12f * u, by - 0.23f * u), Size(0.24f * u, 0.17f * u))   // the back
    drawOval(dark, Offset(bx - 0.16f * u, by - 0.12f * u), Size(0.32f * u, 0.13f * u))
    drawOval(col, Offset(bx - 0.15f * u, by - 0.13f * u), Size(0.3f * u, 0.12f * u))
    drawOval(col, Offset(bx - 0.105f * u, by - 0.215f * u), Size(0.21f * u, 0.13f * u))
    drawOval(dark.copy(alpha = 0.5f), Offset(bx - 0.08f * u, by - 0.09f * u), Size(0.16f * u, 0.04f * u))   // the dip you sit in
    drawOval(light.copy(alpha = 0.6f), Offset(bx - 0.06f * u, by - 0.19f * u), Size(0.07f * u, 0.035f * u))
    drawArc(dark.copy(alpha = 0.6f), 200f, 140f, false, Offset(bx - 0.13f * u, by - 0.16f * u), Size(0.26f * u, 0.1f * u), style = Stroke(0.004f * u))
}

private fun DrawScope.drawBookshelf(bx: Float, by: Float, u: Float, books: List<Long>, t: Float, kick: Float) {
    val w = 0.27f * u; val h = 0.46f * u; val l = bx - w / 2; val top = by - h
    drawRoundRect(WOOD_DARK, Offset(l, top), Size(w, h), CornerRadius(0.012f * u))
    drawRect(Color(0xFF4E3224), Offset(l + 0.015f * u, top + 0.015f * u), Size(w - 0.03f * u, h - 0.04f * u))
    val shelves = 3
    val sh = (h - 0.04f * u) / shelves
    for (r in 0 until shelves) {
        val base = top + 0.015f * u + sh * (r + 1)
        var x = l + 0.02f * u
        var i = r * 7
        while (x < l + w - 0.05f * u) {
            val bw = (0.018f + ((i * 37) % 5) * 0.003f) * u
            val bh = sh * (0.62f + ((i * 53) % 4) * 0.07f)
            val c = Color(books[i % books.size])
            val tilt = if (r == 1 && i % 7 == 3) -12f + (if (kick < 1.5f) sin(kick * 18f) * 10f * (1.5f - kick) else 0f) else 0f
            rotate(tilt, Offset(x + bw, base)) {
                drawRoundRect(c, Offset(x, base - bh), Size(bw, bh), CornerRadius(0.003f * u))
                drawLine(Color.White.copy(alpha = 0.35f), Offset(x + bw * 0.25f, base - bh * 0.8f), Offset(x + bw * 0.75f, base - bh * 0.8f), 0.003f * u)
            }
            x += bw + 0.003f * u + (if (tilt != 0f) 0.012f * u else 0f)
            i++
        }
        drawRect(WOOD, Offset(l + 0.01f * u, base), Size(w - 0.02f * u, 0.012f * u))
    }
    // A little cactus on top
    drawRoundRect(Color(0xFFD9825B), Offset(bx + 0.05f * u, top - 0.035f * u), Size(0.05f * u, 0.035f * u), CornerRadius(0.006f * u))
    drawRoundRect(Color(0xFF6FAF6B), Offset(bx + 0.062f * u, top - 0.085f * u), Size(0.026f * u, 0.055f * u), CornerRadius(0.013f * u))
    drawCircle(Color(0xFFFF8FB1), 0.007f * u, Offset(bx + 0.075f * u, top - 0.087f * u))
}

private fun DrawScope.drawArcade(bx: Float, by: Float, u: Float, t: Float, on: Boolean) {
    val w = 0.2f * u; val h = 0.5f * u; val l = bx - w / 2; val top = by - h
    val body = Color(0xFF5B3FA0); val edge = Color(0xFFFF6FB5)
    drawRoundRect(body, Offset(l, top), Size(w, h), CornerRadius(0.015f * u))
    drawRoundRect(edge, Offset(l, top), Size(w, h), CornerRadius(0.015f * u), style = Stroke(0.006f * u))
    // Marquee
    drawRoundRect(Color(0xFFFFD36B), Offset(l + 0.015f * u, top + 0.015f * u), Size(w - 0.03f * u, 0.05f * u), CornerRadius(0.008f * u))
    for (k in 0 until 4) drawCircle(edge, 0.008f * u, Offset(l + w * (0.25f + k * 0.17f), top + 0.04f * u))
    // Screen
    val sl = l + 0.025f * u; val st = top + 0.09f * u; val sw = w - 0.05f * u; val sh = 0.15f * u
    drawRect(Color(0xFF0E0B22), Offset(sl, st), Size(sw, sh))
    if (on || (t % 6f) < 4f) {
        for (k in 0 until 3) for (j in 0 until 2) {
            val x = sl + sw * (0.2f + k * 0.28f) + sin(t * 1.5f) * sw * 0.08f; val y = st + sh * (0.2f + j * 0.22f)
            drawRect(Color(0xFF7CF5C8), Offset(x, y), Size(sw * 0.1f, sh * 0.1f))
        }
        drawRect(Color(0xFFFFE08A), Offset(sl + sw * (0.45f + 0.3f * sin(t * 2f)), st + sh * 0.8f), Size(sw * 0.12f, sh * 0.08f))
    }
    // Controls
    drawRoundRect(lerp(body, Color.Black, 0.25f), Offset(l - 0.01f * u, st + sh + 0.02f * u), Size(w + 0.02f * u, 0.05f * u), CornerRadius(0.01f * u))
    drawLine(Color(0xFF222222), Offset(l + 0.05f * u, st + sh + 0.035f * u), Offset(l + 0.05f * u, st + sh + 0.012f * u), 0.006f * u)
    drawCircle(Color(0xFFFF5470), 0.012f * u, Offset(l + 0.05f * u, st + sh + 0.012f * u))
    drawCircle(Color(0xFF5AC8FA), 0.009f * u, Offset(l + 0.12f * u, st + sh + 0.04f * u))
    drawCircle(Color(0xFFFFD36B), 0.009f * u, Offset(l + 0.15f * u, st + sh + 0.04f * u))
    drawRect(lerp(body, Color.Black, 0.3f), Offset(l + 0.07f * u, by - 0.1f * u), Size(0.06f * u, 0.04f * u))
}

private fun DrawScope.drawPoster(cx: Float, cy: Float, u: Float, col: Color) {
    val w = 0.17f * u; val h = 0.22f * u; val l = cx - w / 2; val top = cy - h / 2
    drawRect(Color.Black.copy(alpha = 0.12f), Offset(l + 0.006f * u, top + 0.008f * u), Size(w, h))
    drawRect(Color(0xFFFBF5EA), Offset(l, top), Size(w, h))
    val il = l + 0.012f * u; val it = top + 0.012f * u; val iw = w - 0.024f * u; val ih = h * 0.68f
    drawRect(lerp(col, Color.White, 0.25f), Offset(il, it), Size(iw, ih))
    drawCircle(Color(0xFFFFF1B8), iw * 0.16f, Offset(il + iw * 0.7f, it + ih * 0.3f))
    val m = scratch().apply { reset(); moveTo(il, it + ih); lineTo(il + iw * 0.35f, it + ih * 0.45f); lineTo(il + iw * 0.6f, it + ih * 0.75f)
        lineTo(il + iw * 0.78f, it + ih * 0.55f); lineTo(il + iw, it + ih * 0.8f); lineTo(il + iw, it + ih); close() }
    drawPath(m, lerp(col, Color.Black, 0.35f))
    drawRoundRect(lerp(col, Color.Black, 0.2f), Offset(il, it + ih + 0.015f * u), Size(iw * 0.8f, 0.016f * u), CornerRadius(0.008f * u))
    drawRoundRect(Color.Black.copy(alpha = 0.18f), Offset(il, it + ih + 0.04f * u), Size(iw * 0.5f, 0.01f * u), CornerRadius(0.005f * u))
    // Washi tape
    rotate(-20f, Offset(l + 0.01f * u, top)) { drawRect(Color(0xFFFFB3C7).copy(alpha = 0.85f), Offset(l - 0.015f * u, top - 0.008f * u), Size(0.05f * u, 0.016f * u)) }
    rotate(20f, Offset(l + w - 0.01f * u, top)) { drawRect(Color(0xFFB3E5FF).copy(alpha = 0.85f), Offset(l + w - 0.035f * u, top - 0.008f * u), Size(0.05f * u, 0.016f * u)) }
}

private fun DrawScope.drawClock(cx: Float, cy: Float, u: Float, hour: Float) {
    val r = 0.075f * u
    val c = Offset(cx, cy)
    drawCircle(Color.Black.copy(alpha = 0.12f), r * 1.12f, c + Offset(0.005f * u, 0.007f * u))
    drawCircle(WOOD, r * 1.12f, c)
    drawCircle(Color(0xFFFBF5EA), r, c)
    for (k in 0 until 12) {
        val a = k * PI.toFloat() / 6
        val len = if (k % 3 == 0) 0.16f else 0.08f
        drawLine(INK.copy(alpha = 0.7f), c + Offset(sin(a), -cos(a)) * (r * (0.88f - len)), c + Offset(sin(a), -cos(a)) * (r * 0.88f), 0.006f * u, StrokeCap.Round)
    }
    val ha = ((hour % 12f) / 12f) * 2 * PI.toFloat()
    val ma = ((hour * 60f) % 60f) / 60f * 2 * PI.toFloat()
    drawLine(INK, c, c + Offset(sin(ha), -cos(ha)) * (r * 0.5f), 0.012f * u, StrokeCap.Round)
    drawLine(INK, c, c + Offset(sin(ma), -cos(ma)) * (r * 0.75f), 0.008f * u, StrokeCap.Round)
    drawCircle(Color(0xFFFF6B9A), 0.01f * u, c)
}

private fun DrawScope.drawTrophies(cx: Float, cy: Float, u: Float, n: Int, t: Float, calm: Boolean, kick: Float) {
    val w = 0.2f * u
    val base = cy + 0.04f * u
    drawRect(Color.Black.copy(alpha = 0.12f), Offset(cx - w / 2, base + 0.016f * u), Size(w, 0.008f * u))
    drawRect(WOOD, Offset(cx - w / 2, base), Size(w, 0.018f * u))
    for (k in SIDES) drawRect(WOOD_DARK, Offset(cx + k * w * 0.35f - 0.006f * u, base + 0.018f * u), Size(0.012f * u, 0.03f * u))
    val cups = n.coerceIn(1, 4)
    val cols = R_COLS
    for (k in 0 until cups) {
        val x = cx - w / 2 + w * (k + 0.5f) / cups
        val big = if (k == cups / 2) 1.25f else 1f
        val hop = if (kick < 1f) abs(sin(kick * 10f + k)) * 0.015f * u * (1f - kick) else 0f
        val c = Color(cols[k % 3])
        val s = 0.03f * u * big
        val bottom = base - hop
        drawRect(lerp(c, Color.Black, 0.2f), Offset(x - s * 0.6f, bottom - s * 0.3f), Size(s * 1.2f, s * 0.3f))
        drawRect(c, Offset(x - s * 0.12f, bottom - s * 0.8f), Size(s * 0.24f, s * 0.55f))
        drawArc(c, 0f, 180f, true, Offset(x - s * 0.7f, bottom - s * 2.1f), Size(s * 1.4f, s * 1.5f))
        drawRect(c, Offset(x - s * 0.7f, bottom - s * 1.6f), Size(s * 1.4f, s * 0.25f))
        drawArc(c, 90f, 180f, false, Offset(x - s * 1.05f, bottom - s * 1.55f), Size(s * 0.6f, s * 0.6f), style = Stroke(s * 0.15f))
        drawArc(c, -90f, 180f, false, Offset(x + s * 0.45f, bottom - s * 1.55f), Size(s * 0.6f, s * 0.6f), style = Stroke(s * 0.15f))
        drawLine(Color.White.copy(alpha = 0.6f), Offset(x - s * 0.35f, bottom - s * 1.45f), Offset(x - s * 0.3f, bottom - s * 1.0f), s * 0.12f, StrokeCap.Round)
        if (!calm && ((t * 0.5f + k * 0.37f) % 1f) < 0.12f) drawCircle(Color.White.copy(alpha = 0.9f), s * 0.18f, Offset(x + s * 0.3f, bottom - s * 1.5f))
    }
}

private fun DrawScope.drawMedalFrame(cx: Float, cy: Float, u: Float) {
    val w = 0.16f * u; val h = 0.19f * u; val l = cx - w / 2; val top = cy - h / 2
    drawRect(Color.Black.copy(alpha = 0.12f), Offset(l + 0.006f * u, top + 0.008f * u), Size(w, h))
    drawRect(Color(0xFF3B2A4F), Offset(l, top), Size(w, h))
    drawRect(Color(0xFFF7EEDD), Offset(l + 0.016f * u, top + 0.016f * u), Size(w - 0.032f * u, h - 0.032f * u))
    val m = scratch().apply { reset(); moveTo(cx - 0.035f * u, top + 0.03f * u); lineTo(cx, cy + 0.01f * u); lineTo(cx + 0.035f * u, top + 0.03f * u)
        lineTo(cx + 0.015f * u, top + 0.03f * u); lineTo(cx, cy - 0.02f * u); lineTo(cx - 0.015f * u, top + 0.03f * u); close() }
    drawPath(m, Color(0xFF5AA0E8))
    drawCircle(Color(0xFFE8A93C), 0.035f * u, Offset(cx, cy + 0.03f * u))
    drawCircle(Color(0xFFFFCF5A), 0.027f * u, Offset(cx, cy + 0.03f * u))
    drawStarShape(Offset(cx, cy + 0.03f * u), 0.016f * u, Color(0xFFFFF4C2))
}

private fun DrawScope.drawStarShape(c: Offset, r: Float, color: Color) {
    val path = scratch().apply { reset() }
    for (i in 0 until 10) {
        val a = i * PI.toFloat() / 5 - PI.toFloat() / 2
        val rr = if (i % 2 == 0) r else r * 0.45f
        if (i == 0) path.moveTo(c.x + cos(a) * rr, c.y + sin(a) * rr) else path.lineTo(c.x + cos(a) * rr, c.y + sin(a) * rr)
    }
    path.close(); drawPath(path, color)
}

private fun DrawScope.drawPlant(bx: Float, by: Float, u: Float, t: Float, kick: Float) {
    val wig = sin(t * 1.3f) * 2.5f + (if (kick < 2f) sin(kick * 14f) * 14f * (2f - kick) / 2f else 0f)
    val base = Offset(bx, by - 0.07f * u)
    val greens = R_GREENS
    for (k in 0 until 7) {
        val ang = -70f + k * 23f + wig * (0.6f + 0.1f * k)
        rotate(ang, base) {
            val len = (0.13f + 0.03f * ((k * 3) % 4)) * u
            drawOval(Color(greens[k % 4]), Offset(base.x - 0.022f * u, base.y - len), Size(0.044f * u, len))
            drawLine(Color.White.copy(alpha = 0.18f), Offset(base.x, base.y - len * 0.15f), Offset(base.x, base.y - len * 0.9f), 0.003f * u)
        }
    }
    // Terracotta pot
    val pot = scratch().apply { reset(); moveTo(bx - 0.05f * u, by - 0.075f * u); lineTo(bx + 0.05f * u, by - 0.075f * u)
        lineTo(bx + 0.037f * u, by); lineTo(bx - 0.037f * u, by); close() }
    drawPath(pot, Color(0xFFD9825B))
    drawRoundRect(Color(0xFFC46E4A), Offset(bx - 0.056f * u, by - 0.085f * u), Size(0.112f * u, 0.022f * u), CornerRadius(0.005f * u))
    drawLine(Color.White.copy(alpha = 0.2f), Offset(bx - 0.03f * u, by - 0.055f * u), Offset(bx - 0.025f * u, by - 0.01f * u), 0.005f * u, StrokeCap.Round)
}

private fun DrawScope.drawLamp(bx: Float, by: Float, u: Float, on: Boolean) {
    drawOval(Color(0xFF3A3346), Offset(bx - 0.04f * u, by - 0.015f * u), Size(0.08f * u, 0.02f * u))
    drawLine(Color(0xFF3A3346), Offset(bx, by - 0.01f * u), Offset(bx, by - 0.25f * u), 0.008f * u)
    val shade = scratch().apply { reset(); moveTo(bx - 0.035f * u, by - 0.33f * u); lineTo(bx + 0.035f * u, by - 0.33f * u)
        lineTo(bx + 0.06f * u, by - 0.255f * u); lineTo(bx - 0.06f * u, by - 0.255f * u); close() }
    drawPath(shade, if (on) Color(0xFFFFE6B0) else Color(0xFFE9D9C2))
    drawLine(Color(0xFFD4B98E), Offset(bx - 0.06f * u, by - 0.255f * u), Offset(bx + 0.06f * u, by - 0.255f * u), 0.006f * u)
    if (on) {
        val cone = scratch().apply { reset(); moveTo(bx - 0.055f * u, by - 0.255f * u); lineTo(bx + 0.055f * u, by - 0.255f * u)
            lineTo(bx + 0.14f * u, by); lineTo(bx - 0.14f * u, by); close() }
        drawPath(cone, Color(0xFFFFE6A0).copy(alpha = 0.12f))
    }
}

private fun DrawScope.drawFishbowl(bx: Float, by: Float, u: Float, t: Float, calm: Boolean, kick: Float) {
    // Little stool
    drawRoundRect(WOOD, Offset(bx - 0.05f * u, by - 0.085f * u), Size(0.1f * u, 0.015f * u), CornerRadius(0.006f * u))
    for (k in SIDES) drawLine(WOOD_DARK, Offset(bx + k * 0.035f * u, by - 0.072f * u), Offset(bx + k * 0.045f * u, by), 0.008f * u)
    val r = 0.055f * u
    val c = Offset(bx, by - 0.085f * u - r * 0.9f)
    drawCircle(Color(0xFFDDF3FF).copy(alpha = 0.35f), r, c)
    clipRect(c.x - r, c.y - r * 0.45f, c.x + r, c.y + r) { drawCircle(Color(0xFF5DB7E8).copy(alpha = 0.6f), r, c) }
    drawOval(Color(0xFF9CD8F5).copy(alpha = 0.8f), Offset(c.x - r * 0.88f, c.y - r * 0.53f), Size(r * 1.76f, r * 0.18f))
    // Pebbles
    for (k in 0 until 5) drawCircle(Color(R_BOWL[k % 3]), r * 0.11f, Offset(c.x - r * 0.5f + k * r * 0.25f, c.y + r * 0.78f))
    // The fish, swimming back and forth (and darting when you tap)
    val speed = if (kick < 2f) 3f else 0.9f
    val ph = t * speed
    val fx = c.x + sin(ph) * r * 0.45f
    val dir = if (cos(ph) >= 0f) 1f else -1f
    val fy = c.y + r * 0.15f + sin(t * 1.7f) * r * 0.08f
    drawOval(Color(0xFFFF8A3D), Offset(fx - r * 0.2f, fy - r * 0.12f), Size(r * 0.4f, r * 0.24f))
    val tail = scratch().apply { reset(); moveTo(fx - dir * r * 0.15f, fy); lineTo(fx - dir * r * 0.34f, fy - r * 0.12f); lineTo(fx - dir * r * 0.34f, fy + r * 0.12f); close() }
    drawPath(tail, Color(0xFFFFA866))
    drawCircle(INK, r * 0.035f, Offset(fx + dir * r * 0.1f, fy - r * 0.02f))
    // Bubbles
    val n = if (kick < 2.5f) 6 else if (calm) 0 else 2
    for (k in 0 until n) {
        val p = if (kick < 2.5f) ((kick * 0.6f + k * 0.13f) % 1f) else ((t * 0.25f + k * 0.5f) % 1f)
        drawCircle(Color.White.copy(alpha = 0.7f * (1f - p)), r * (0.06f + 0.02f * (k % 2)), Offset(c.x + r * (0.2f - 0.08f * k) + sin(p * 8f + k) * r * 0.06f, c.y + r * 0.6f - p * r * 1.1f))
    }
    drawArc(Color.White.copy(alpha = 0.55f), 200f, 60f, false, Offset(c.x - r * 0.8f, c.y - r * 0.8f), Size(r * 1.6f, r * 1.6f), style = Stroke(r * 0.08f, cap = StrokeCap.Round))
    drawCircle(Color.White.copy(alpha = 0.5f), r, c, style = Stroke(0.004f * u))
}

private fun DrawScope.drawRecord(bx: Float, by: Float, u: Float, t: Float, kick: Float) {
    drawRoundRect(WOOD, Offset(bx - 0.065f * u, by - 0.1f * u), Size(0.13f * u, 0.1f * u), CornerRadius(0.008f * u))
    for (k in 0 until 3) drawRect(Color(R_BOOKS[k]), Offset(bx - 0.05f * u + k * 0.016f * u, by - 0.085f * u), Size(0.012f * u, 0.07f * u))
    drawRoundRect(Color(0xFF3A3346), Offset(bx - 0.07f * u, by - 0.125f * u), Size(0.14f * u, 0.028f * u), CornerRadius(0.006f * u))
    val c = Offset(bx - 0.01f * u, by - 0.13f * u)
    drawOval(Color(0xFF1C1A24), Offset(c.x - 0.05f * u, c.y - 0.014f * u), Size(0.1f * u, 0.028f * u))
    drawOval(Color(0xFFFF8FB1), Offset(c.x - 0.014f * u, c.y - 0.005f * u), Size(0.028f * u, 0.01f * u))
    val a = t * 4f
    drawLine(Color.White.copy(alpha = 0.25f), Offset(c.x + cos(a) * 0.02f * u, c.y + sin(a) * 0.006f * u), Offset(c.x + cos(a) * 0.045f * u, c.y + sin(a) * 0.012f * u), 0.003f * u)
    drawLine(Color(0xFFD6DCE6), Offset(bx + 0.058f * u, by - 0.135f * u), Offset(bx + 0.02f * u, by - 0.13f * u), 0.005f * u, StrokeCap.Round)
    if (kick < 3f) for (k in 0 until 3) {
        val p = ((kick / 3f) + k * 0.25f).coerceAtMost(1f)
        val x = bx + (k - 1) * 0.04f * u + sin(p * 6f + k) * 0.02f * u; val y = by - 0.15f * u - p * 0.15f * u
        val col = Color(0xFFFFF1C4).copy(alpha = 1f - p)
        drawCircle(col, 0.009f * u, Offset(x, y)); drawLine(col, Offset(x + 0.008f * u, y), Offset(x + 0.008f * u, y - 0.03f * u), 0.003f * u)
    }
}

private fun DrawScope.drawTree(bx: Float, by: Float, u: Float, t: Float, calm: Boolean, kick: Float) {
    drawRoundRect(Color(0xFFC84B4B), Offset(bx - 0.035f * u, by - 0.05f * u), Size(0.07f * u, 0.05f * u), CornerRadius(0.006f * u))
    drawRect(Color(0xFF6B4430), Offset(bx - 0.008f * u, by - 0.07f * u), Size(0.016f * u, 0.02f * u))
    for (k in 0 until 3) {
        val w = (0.16f - k * 0.04f) * u; val bottom = by - 0.065f * u - k * 0.05f * u
        val tri = scratch().apply { reset(); moveTo(bx - w / 2, bottom); lineTo(bx + w / 2, bottom); lineTo(bx, bottom - 0.09f * u); close() }
        drawPath(tri, Color(R_TREE[k]))
    }
    val orn = R_ORN
    for (k in 0 until 7) {
        val x = bx + (((k * 37) % 11) / 11f - 0.5f) * (0.1f - (k % 3) * 0.02f) * u
        val y = by - 0.08f * u - (k % 3) * 0.05f * u - (k * 7 % 3) * 0.005f * u
        val tw = if (calm && kick > 2f) 1f else 0.6f + 0.4f * sin(t * (if (kick < 2f) 10f else 2f) + k)
        drawCircle(Color(orn[k % 4]).copy(alpha = tw), 0.008f * u, Offset(x, y))
    }
    drawStarShape(Offset(bx, by - 0.225f * u), 0.018f * u, Color(0xFFFFE08A))
}

private fun DrawScope.drawLights(g: RoomGeo, t: Float, calm: Boolean, dark: Float, kick: Float, glow: Brush) {
    val u = g.u
    val n = 16
    val y0 = g.ceilY
    val sag = 0.07f * u
    // Two swags of wire, with bulbs hanging off them.
    var px = 0f; var py = y0
    for (i in 0..n) {
        val f = i / n.toFloat()
        val local = (f * 2f) % 1f
        val x = f * g.w
        val y = y0 + sin(local * PI.toFloat()) * sag
        if (i > 0) drawLine(Color(0xFF3A3346), Offset(px, py), Offset(x, y), 0.004f * u)
        px = x; py = y
        if (i == 0 || i == n) continue
        val tw = when {
            kick < 2f -> 0.5f + 0.5f * sin(kick * 12f + i)
            calm -> 1f
            else -> 0.75f + 0.25f * sin(t * 2.2f + i * 1.3f)
        }
        val c = Color(BULBS[i % BULBS.size])
        if (dark > 0.05f) translate(x, y + 0.02f * u) { drawCircle(glow, 0.045f * u, Offset.Zero, alpha = dark * tw) }
        drawRect(Color(0xFF3A3346), Offset(x - 0.005f * u, y), Size(0.01f * u, 0.008f * u))
        drawOval(c.copy(alpha = 0.55f + 0.45f * tw), Offset(x - 0.009f * u, y + 0.006f * u), Size(0.018f * u, 0.026f * u))
    }
}

private fun DrawScope.drawMoonMobile(g: RoomGeo, t: Float, crescent: Path, kick: Float) {
    val u = g.u
    val swing = if (kick < 3f) sin(kick * 5f) * 12f * (3f - kick) / 3f else 0f
    val hangs = R_HANGS
    val lens = R_LENS
    for (k in hangs.indices) {
        val top = Offset(g.x(hangs[k]), 0.03f * u)
        val bottom = Offset(top.x, g.ceilY + lens[k] * u)
        rotate(sin(t * 0.7f + k) * 4f + swing, top) {
            drawLine(Color.White.copy(alpha = 0.5f), top, bottom, 0.003f * u)
            if (k == 0) translate(bottom.x, bottom.y + 0.045f * u) { drawPath(crescent, Color(0xFFFFE08A)) }
            else drawStarShape(Offset(bottom.x, bottom.y + 0.025f * u), (0.022f + 0.008f * (k % 2)) * u, Color(if (k % 2 == 0) 0xFFFFE08A else 0xFFFFF4C2))
        }
    }
}

// Colour and size tables, allocated once instead of every frame.
private val R_COLS = longArrayOf(0xFFFFC94A, 0xFFD6DCE6, 0xFFE0975B)
private val R_GREENS = longArrayOf(0xFF4E9A5E, 0xFF5FB06C, 0xFF3F8650, 0xFF6CC07A)
private val R_BOWL = longArrayOf(0xFFF6C3D0, 0xFFC3E8C9, 0xFFFFE3A3)
private val R_BOOKS = longArrayOf(0xFFE57373, 0xFF64B5F6, 0xFFFFD54F)
private val R_TREE = longArrayOf(0xFF2F7A4A, 0xFF3B8E57, 0xFF48A465)
private val R_ORN = longArrayOf(0xFFFF6B9A, 0xFFFFD36B, 0xFF6BD3FF, 0xFFFFFFFF)
private val R_HANGS = floatArrayOf(-0.33f, -0.22f, 0.24f, 0.34f)
private val R_LENS = floatArrayOf(0.12f, 0.06f, 0.09f, 0.05f)
