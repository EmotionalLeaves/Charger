package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.domain.CaseShelves
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.LocalTilt
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Palette
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.launch
import kotlin.math.cos

// ------------------------------------------------------------------ cases: your games as boxes on shelves
//
// Performance notes (big libraries): a resting box never animates. Its 3D turn is a fixed graphicsLayer, its gloss,
// shading and shadow are built once per size (drawWithCache), and the shelves are lazy both ways, so only what's on
// screen exists. Only the one box you pull out moves (and follows the phone's tilt), and its animated values are read
// inside layer/draw lambdas, never during composition.

/** How far a resting box is turned (degrees): enough to see its spine. */
private const val REST_ANGLE = 22f
/** A pulled-out box still turns a touch, so it reads as a box even when the phone is still. */
private const val FACING = 7f
private val FACING_ANGLE = { FACING }
private val FACE_W = 84.dp
private val FACE_H = 126.dp
/** The box's depth (its spine), and the room kept on the left of the face for the spine to show in. */
private val DEPTH = 24.dp
private val SPINE_ROOM = 10.dp
/** The pulled-out box is the same box, this much bigger. */
private const val BIG = 2.25f
/** Perspective strength (smaller = stronger), per dp of face width. */
private const val CAMERA_PER_DP = 0.075f

private val SHELF_H = 184.dp
private val PLANK_TOP = 9.dp
private val PLANK_FRONT = 24.dp
/** How far behind the front edge the boxes stand. */
private val STAND_IN = 5.dp

private val STICKER = mapOf("Playing" to Color(0xFF22D3EE), "Finished" to GoldFill, "Dropped" to Color(0xFF94A3B8), "Not for me" to Color(0xFF64748B))
private val BRASS = Brush.verticalGradient(listOf(Color(0xFFF6E3A1), Color(0xFFD9B060), Color(0xFFAE8134)))
private val NO_TILT = { 0f }

@Composable
fun CasesView(state: AppState, games: List<GameView>) {
    val db = state.repo.db
    val calm = LocalCalm.current
    var mode by remember { mutableStateOf(db.str("cases_group", "genre").let { if (it in CaseShelves.MODES) it else "genre" }) }
    var glass by remember { mutableStateOf(db.str("cases_shelf", "wood") == "glass") }
    val shelves = remember(games, mode) { CaseShelves.shelves(games, mode) }

    // The pulled-out box: which game, where it came from (to fly out of / back into its slot) and how far out it is.
    var open by remember { mutableStateOf<GameView?>(null) }
    val openId = remember { mutableIntStateOf(0) }
    val from = remember { arrayOf(Rect.Zero) }
    val root = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val prog = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val onOpen: (GameView, LayoutCoordinates) -> Unit = remember(calm) {
        { g, c ->
            if (open == null) {
                from[0] = root[0]?.takeIf { it.isAttached && c.isAttached }?.localBoundingBoxOf(c, false) ?: Rect.Zero
                open = g; openId.intValue = g.appid; closing = false
                scope.launch { prog.snapTo(0f); prog.animateTo(1f, if (calm) tween(220) else spring(dampingRatio = 0.72f, stiffness = 230f)) }
            }
        }
    }
    fun close() {
        if (open == null || closing) return
        closing = true
        scope.launch {
            prog.animateTo(0f, if (calm) tween(180) else spring(dampingRatio = 1f, stiffness = 420f))
            open = null; openId.intValue = 0; closing = false
        }
    }
    fun leave(to: Screen) {
        scope.launch { prog.snapTo(0f) }
        open = null; openId.intValue = 0; closing = false
        state.push(to)
    }
    androidx.activity.compose.BackHandler(enabled = open != null) { close() }

    Box(Modifier.fillMaxSize().onPlaced { root[0] = it }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
            item(key = "controls") {
                Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.padding(horizontal = 16.dp).fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CaseShelves.MODES.forEach { (k, v) -> Chip(v, mode == k) { mode = k; db.set("cases_group", k) } }
                        Chip(if (glass) "🧊 Glass" else "🟤 Wood", false, LocalPalette.current.accent2) { glass = !glass; db.set("cases_shelf", if (glass) "glass" else "wood") }
                    }
                    Text("${games.size} boxes on ${shelves.size} shelves · tap one to take it out", color = Muted, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 18.dp))
                }
            }
            item(key = "crown") { CabinetTrim(glass, top = true) }
            items(shelves, key = { it.key }) { s -> CaseShelf(state, s, glass, openId, onOpen) }
            item(key = "plinth") { CabinetTrim(glass, top = false) }
        }
        val g = open
        if (g != null) PulledOut(state, g, prog, from[0], root, calm, onClose = ::close, onPlay = { leave(Screen.Play(null, g.appid)) },
            onOpenGame = { leave(Screen.Game(g.appid)) })
    }
}

// ------------------------------------------------------------------ a shelf
@Composable
private fun CaseShelf(state: AppState, s: CaseShelves.Shelf, glass: Boolean, openId: State<Int>, onOpen: (GameView, LayoutCoordinates) -> Unit) {
    val p = LocalPalette.current
    val boxTop = SHELF_H - PLANK_FRONT - PLANK_TOP + STAND_IN - FACE_H
    Box(Modifier.fillMaxWidth().height(SHELF_H).shelfCabinet(p, glass, s.key.hashCode())) {
        LazyRow(Modifier.fillMaxWidth().height(FACE_H).offset(y = boxTop), contentPadding = PaddingValues(start = 14.dp, end = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            items(s.games, key = { it.appid }) { g -> CaseBox(state, g, openId, onOpen) }
        }
        LabelPlate(s, glass, Modifier.align(Alignment.BottomStart).padding(start = 18.dp, bottom = (PLANK_FRONT - 18.dp) / 2))
    }
}

/** The cabinet behind and around a row of boxes: back wall with a warm light, the shelf plank, side posts. All cached. */
private fun Modifier.shelfCabinet(p: Palette, glass: Boolean, seed: Int): Modifier = this.drawWithCache {
    val w = size.width; val h = size.height
    val frontH = PLANK_FRONT.toPx(); val topH = PLANK_TOP.toPx()
    val plankTop = h - frontH - topH; val frontTop = h - frontH
    val post = 8.dp.toPx()
    val topShade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = if (glass) 0.22f else 0.55f), Color.Transparent), 0f, 26.dp.toPx())
    val back = if (glass) Brush.verticalGradient(listOf(p.card.copy(alpha = 0.16f), p.card.copy(alpha = 0.34f)), 0f, plankTop)
        else Brush.verticalGradient(listOf(Color(0xF0201309), Color(0xF22E1C0F)), 0f, plankTop)
    val glow = Brush.radialGradient(listOf((if (glass) p.accent2 else Color(0xFFFFC37A)).copy(alpha = if (glass) 0.13f else 0.16f), Color.Transparent),
        Offset(w * 0.5f, 0f), w * 0.62f)
    val top = if (glass) Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), p.accent2.copy(alpha = 0.22f)), plankTop, frontTop)
        else Brush.verticalGradient(listOf(Color(0xFF7A5232), Color(0xFFA06F43)), plankTop, frontTop)
    val front = if (glass) Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), p.accent.copy(alpha = 0.26f), p.accentDeep.copy(alpha = 0.34f)), frontTop, h)
        else Brush.verticalGradient(listOf(Color(0xFF7B4E2A), Color(0xFF5E3B1F), Color(0xFF452A15)), frontTop, h)
    val posts = Brush.horizontalGradient(listOf(Color(0xFF3A2313), Color(0xFF6B4527), Color(0xFF3A2313)), 0f, post)
    val postsR = Brush.horizontalGradient(listOf(Color(0xFF3A2313), Color(0xFF6B4527), Color(0xFF3A2313)), w - post, w)
    val postShade = Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), post, post + 14.dp.toPx())
    val postShadeR = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)), w - post - 14.dp.toPx(), w - post)
    val hair = 1.dp.toPx()
    // Wood grain: a few wandering lines along the plank, the same every time for this shelf.
    val grain = Path()
    val rnd = kotlin.random.Random(seed)
    if (!glass) for (band in 0 until 2) repeat(if (band == 0) 3 else 6) {
        val y0 = if (band == 0) plankTop + topH * (0.2f + 0.6f * rnd.nextFloat()) else frontTop + frontH * (0.12f + 0.8f * rnd.nextFloat())
        var x = -10f; var y = y0
        grain.moveTo(x, y)
        while (x < w) {
            val nx = x + w * (0.08f + 0.12f * rnd.nextFloat())
            val ny = y0 + (rnd.nextFloat() - 0.5f) * (if (band == 0) 1.2f else 2.6f) * hair
            grain.quadraticTo((x + nx) / 2, y + (rnd.nextFloat() - 0.5f) * 3f * hair, nx, ny)
            x = nx; y = ny
        }
    }
    val grainStroke = Stroke(0.8f * hair)
    val under = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent), h - 2 * hair, h + 8.dp.toPx())
    onDrawWithContent {
        drawRect(back, Offset.Zero, Size(w, plankTop))
        drawRect(glow, Offset.Zero, Size(w, plankTop))
        drawRect(topShade, Offset.Zero, Size(w, 26.dp.toPx()))
        drawRect(top, Offset(0f, plankTop), Size(w, topH))
        drawRect(front, Offset(0f, frontTop), Size(w, frontH))
        if (!glass) drawPath(grain, Color(0xFF2A170A).copy(alpha = 0.32f), style = grainStroke)
        // Light catching the plank's front edge, and its underside.
        drawRect(Color.White.copy(alpha = if (glass) 0.55f else 0.22f), Offset(0f, frontTop), Size(w, hair))
        drawRect(if (glass) p.accent2.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.4f), Offset(0f, h - hair), Size(w, hair))
        drawContent()
        if (!glass) {
            drawRect(postShade, Offset(post, 0f), Size(14.dp.toPx(), frontTop))
            drawRect(postShadeR, Offset(w - post - 14.dp.toPx(), 0f), Size(14.dp.toPx(), frontTop))
            drawRect(posts, Offset.Zero, Size(post, h))
            drawRect(postsR, Offset(w - post, 0f), Size(post, h))
        }
        drawRect(under, Offset(0f, h - 2 * hair), Size(w, 10.dp.toPx()))
    }
}

/** The cabinet's top board and its base, so the shelves read as one piece of furniture. */
@Composable
private fun CabinetTrim(glass: Boolean, top: Boolean) {
    val p = LocalPalette.current
    Spacer(Modifier.fillMaxWidth().height(if (top) 14.dp else 18.dp).drawWithCache {
        val w = size.width; val h = size.height; val hair = 1.dp.toPx()
        val board = if (glass) Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), p.accent.copy(alpha = 0.22f), p.accentDeep.copy(alpha = 0.3f)))
            else Brush.verticalGradient(listOf(Color(0xFF8A5A33), Color(0xFF63401F), Color(0xFF412713)))
        val drop = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Transparent), h, h + 10.dp.toPx())
        val r = CornerRadius(if (top) 6.dp.toPx() else 3.dp.toPx())
        onDrawBehind {
            drawRoundRect(board, cornerRadius = r)
            drawRect(Color.White.copy(alpha = if (glass) 0.55f else 0.25f), Offset(r.x, 0f), Size(w - 2 * r.x, hair))
            if (glass) drawRect(p.accent2.copy(alpha = 0.5f), Offset(0f, h - hair), Size(w, hair))
            if (!top) drawRect(drop, Offset(0f, h), Size(w, 10.dp.toPx()))
        }
    })
}

/** The little plate on the front of each shelf. */
@Composable
private fun LabelPlate(s: CaseShelves.Shelf, glass: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(4.dp)
    Row(modifier.height(18.dp).widthIn(max = 260.dp).clip(shape)
        .then(if (glass) Modifier.background(Color.White.copy(alpha = 0.14f)).border(1.dp, p.accent2.copy(alpha = 0.55f), shape)
            else Modifier.background(BRASS).border(1.dp, Color(0xFF7A5420), shape))
        .padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        val ink = if (glass) TextMain else Color(0xFF3A2408)
        Box(Modifier.size(6.dp).clip(CircleShape).background(Color(s.color)).border(0.5.dp, ink.copy(alpha = 0.5f), CircleShape))
        Text(s.title, color = ink, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f, fill = false))
        Text("${s.games.size}", color = ink.copy(alpha = 0.7f), fontSize = 10.sp, style = MaterialTheme.typography.labelSmall)
    }
}

// ------------------------------------------------------------------ a box
@Composable
private fun CaseBox(state: AppState, g: GameView, openId: State<Int>, onOpen: (GameView, LayoutCoordinates) -> Unit) {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(Modifier.size(SPINE_ROOM + FACE_W, FACE_H)
        .onPlaced { coords[0] = it }
        // Hidden on the shelf while it's pulled out (read only in the layer: opening doesn't recompose the shelf).
        .graphicsLayer { alpha = if (openId.value == g.appid) 0f else 1f }
        .restingShadow()
        .semantics { contentDescription = "${g.name} case" }
        .pressable(onLongClick = { state.quickGame = g }) { coords[0]?.let { onOpen(g, it) } }) {
        CaseModel(g, 1f, angle = REST, pitch = NO_TILT)
    }
}

private val REST = { REST_ANGLE }

/** The soft shadow a resting box casts on the shelf and the back wall. */
private fun Modifier.restingShadow(): Modifier = this.drawWithCache {
    val room = SPINE_ROOM.toPx(); val fw = FACE_W.toPx() * cos(Math.toRadians(REST_ANGLE.toDouble())).toFloat()
    val base = size.height
    val floor = Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.18f), Color.Transparent), Offset(room + fw * 0.5f, base), fw * 0.62f)
    val wall = Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.32f), Color.Transparent), room + fw - 4.dp.toPx(), room + fw + 12.dp.toPx())
    val wallTop = 10.dp.toPx()
    onDrawBehind {
        drawRect(wall, Offset(room + fw - 4.dp.toPx(), wallTop), Size(16.dp.toPx(), base - wallTop))
        scale(1f, 0.16f, Offset(room + fw * 0.5f, base)) { drawCircle(floor, fw * 0.62f, Offset(room + fw * 0.5f, base)) }
    }
}

/**
 * A game box in 3D: the art on the front, the spine (coloured by genre) turned back on the left. Both are layers turned
 * about the same edge, so they meet at the corner whatever the angle. [angle] and [pitch] are read only in the layers.
 * [tilt] (the pulled-out box only) makes the gloss follow the phone.
 */
@Composable
private fun CaseModel(g: GameView, k: Float, angle: () -> Float, pitch: () -> Float, tilt: State<Offset>? = null) {
    val faceW = FACE_W * k; val faceH = FACE_H * k; val depth = DEPTH * k; val room = SPINE_ROOM * k
    val genre = Color(Genres.color(g.group))
    val sticker = STICKER[g.status ?: if (g.recent > 0) "Playing" else ""]
    val cam = CAMERA_PER_DP * faceW.value
    Box(Modifier.size(room + faceW, faceH)) {
        Box(Modifier.offset(x = room - depth).size(depth, faceH).graphicsLayer {
            transformOrigin = TransformOrigin(1f, 0.5f); rotationY = angle() - 90f; rotationX = pitch(); cameraDistance = cam * density
        }.drawWithCache {
            val body = Brush.horizontalGradient(listOf(lerp(genre, Color.Black, 0.68f), lerp(genre, Color.Black, 0.36f), lerp(genre, Color.Black, 0.5f)))
            val band = lerp(genre, Color.White, 0.15f)
            val hair = 1.dp.toPx() * k
            onDrawBehind {
                drawRect(body)
                // A coloured band near the top and bottom of the spine, like a series stripe.
                drawRect(band.copy(alpha = 0.85f), Offset(0f, size.height * 0.07f), Size(size.width, 3f * hair))
                drawRect(band.copy(alpha = 0.6f), Offset(0f, size.height * 0.9f), Size(size.width, 2f * hair))
                drawRect(Color.White.copy(alpha = 0.18f), Offset(size.width - hair, 0f), Size(hair, size.height))
            }
        })
        Box(Modifier.offset(x = room).size(faceW, faceH).graphicsLayer {
            transformOrigin = TransformOrigin(0f, 0.5f); rotationY = angle(); rotationX = pitch(); cameraDistance = cam * density
            shape = RoundedCornerShape(3.dp * k); clip = true
        }.caseGloss(angle, tilt, sticker, k)) {
            CaseArt(g, k, genre)
        }
    }
}

/** Plastic-box finish over the art: hinge shading, a glossy sweep, a thin rim and the status sticker. */
private fun Modifier.caseGloss(angle: () -> Float, tilt: State<Offset>?, sticker: Color?, k: Float): Modifier = this.drawWithCache {
    val w = size.width; val h = size.height
    val hinge = Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.42f), 0.05f to Color.Black.copy(alpha = 0.12f), 0.14f to Color.Transparent, startX = 0f, endX = w)
    val gloss = Brush.linearGradient(0f to Color.White.copy(alpha = 0.30f), 0.3f to Color.White.copy(alpha = 0.07f), 0.42f to Color.Transparent,
        0.78f to Color.Transparent, 0.9f to Color.White.copy(alpha = 0.08f), 1f to Color.Transparent, start = Offset(0f, 0f), end = Offset(w, h))
    val bottom = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.28f)), h * 0.78f, h)
    val rim = Stroke(1.dp.toPx())
    val corner = CornerRadius(3.dp.toPx() * k)
    val r = 4.5.dp.toPx() * k
    val sc = Offset(w - r - 5.dp.toPx() * k, r + 5.dp.toPx() * k)
    onDrawWithContent {
        drawContent()
        drawRect(hinge)
        drawRect(bottom)
        if (tilt == null) drawRect(gloss)
        else {
            // The light slides across as the box turns to face you, then follows the phone's tilt.
            val tv = tilt.value
            val dx = (angle() / REST_ANGLE) * w * 0.55f + tv.x * w * 0.35f
            val dy = tv.y * h * 0.2f
            translate(dx, dy) { drawRect(gloss, Offset(-dx, -dy), size) }
        }
        drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = corner, style = rim)
        drawRect(Color.White.copy(alpha = 0.35f), Offset(0f, 0f), Size(w, rim.width))
        if (sticker != null) {
            drawCircle(Color.Black.copy(alpha = 0.35f), r * 1.25f, sc + Offset(0f, r * 0.2f))
            drawCircle(sticker, r, sc)
            drawCircle(Color.White.copy(alpha = 0.55f), r * 0.4f, sc - Offset(r * 0.3f, r * 0.3f))
        }
    }
}

/** Box art: the tall Steam library capsule (falls back to the wide header), over a printed-looking placeholder. */
@Composable
private fun CaseArt(g: GameView, k: Float, genre: Color) {
    val urls = remember(g.appid) { listOf(SteamUrls.cover(g.appid), SteamUrls.header(g.appid)) }
    var idx by remember(g.appid) { mutableIntStateOf(0) }
    var failed by remember(g.appid) { mutableStateOf(false) }
    var loaded by remember(g.appid) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        if (!loaded) CasePlaceholder(g, k, genre)
        if (!failed) coil3.compose.AsyncImage(
            model = urls[idx], contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            onSuccess = { loaded = true },
            onError = { if (idx < urls.lastIndex) idx++ else failed = true },
        )
    }
}

/** Until (or unless) the art arrives: a printed box in the genre's colours with the title on it. */
@Composable
private fun CasePlaceholder(g: GameView, k: Float, genre: Color) {
    // Printed on a box of fixed size, so it doesn't grow with the system text size (it would break words apart).
    val fs = 1f / androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    Box(Modifier.fillMaxSize().drawWithCache {
        val bg = Brush.linearGradient(listOf(lerp(Color(0xFF16112E), genre, 0.62f), lerp(Color(0xFF0E0B1F), genre, 0.22f)), Offset(0f, 0f), Offset(size.width * 0.6f, size.height))
        val glow = Brush.radialGradient(listOf(lerp(genre, Color.White, 0.35f).copy(alpha = 0.45f), Color.Transparent), Offset(size.width * 0.5f, size.height * 0.42f), size.width * 0.75f)
        val bandH = size.height * 0.11f
        val hair = 1.dp.toPx() * k
        onDrawBehind {
            drawRect(bg)
            drawRect(glow)
            drawRect(Color.Black.copy(alpha = 0.45f), Offset.Zero, Size(size.width, bandH))
            drawRect(genre.copy(alpha = 0.9f), Offset(0f, bandH), Size(size.width, 1.5f * hair))
            drawRect(Color.Black.copy(alpha = 0.35f), Offset(0f, size.height - bandH * 0.7f), Size(size.width, bandH * 0.7f))
        }
    }) {
        Text(g.group.substringBefore(" & ").substringBefore("/").uppercase(), color = Color.White.copy(alpha = 0.75f), fontSize = (5.5f * k * fs).sp, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Clip, letterSpacing = (0.6f * k * fs).sp, modifier = Modifier.align(Alignment.TopCenter).padding(top = 3.dp * k, start = 6.dp * k, end = 6.dp * k))
        Text(g.name, color = Color.White, fontSize = (11.5f * k * fs).sp, lineHeight = (13f * k * fs).sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
            maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 7.dp * k))
    }
}

// ------------------------------------------------------------------ pulled out
@Composable
private fun PulledOut(state: AppState, g: GameView, prog: Animatable<Float, *>, from: Rect, root: Array<LayoutCoordinates?>, calm: Boolean,
                      onClose: () -> Unit, onPlay: () -> Unit, onOpenGame: () -> Unit) {
    val tilt = LocalTilt.current
    val target = remember { arrayOf(Rect.Zero) }
    val p = LocalPalette.current
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    // As big as fits above the info card (smaller phones get a smaller box). Large text makes the card taller.
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    val k = minOf(BIG, (maxHeight - 290.dp * fontScale) / FACE_H, (maxWidth - 64.dp) / (SPINE_ROOM + FACE_W)).coerceAtLeast(if (fontScale > 1f) 0.8f else 1.1f)
    val bigW = (SPINE_ROOM + FACE_W) * k
    Box(Modifier.fillMaxSize()
        .drawBehind { drawRect(Color.Black, alpha = 0.72f * prog.value.coerceIn(0f, 1f)) }
        .pointerInput(Unit) { detectTapGestures { onClose() } }) {
        // Scrolls only if it still doesn't fit (small screens with large text), starting at the bottom so Play and
        // Open are on screen.
        Column(Modifier.align(Alignment.Center).verticalScroll(androidx.compose.foundation.rememberScrollState(), reverseScrolling = true).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.offset(x = -SPINE_ROOM * k / 2).size(bigW, FACE_H * k)
                .onPlaced { c -> root[0]?.takeIf { it.isAttached }?.let { r -> target[0] = r.localBoundingBoxOf(c, false) } }
                .graphicsLayer {
                    val t = prog.value
                    if (calm) {
                        alpha = t.coerceIn(0f, 1f); val s = 0.96f + 0.04f * t; scaleX = s; scaleY = s
                    } else {
                        // Flies out of its slot on the shelf (and back in when you let go).
                        val tr = target[0]; val fr = from
                        if (fr != Rect.Zero && tr != Rect.Zero) {
                            val inv = 1f - t
                            translationX = (fr.center.x - tr.center.x) * inv
                            translationY = (fr.center.y - tr.center.y) * inv
                            val s = (fr.width / tr.width) * inv + t
                            scaleX = s; scaleY = s
                        } else { alpha = t.coerceIn(0f, 1f) }
                    }
                }
                .floatShadow(prog)
                .pointerInput(Unit) { detectTapGestures { } }
                .semantics { contentDescription = "${g.name}, taken out" }) {
                CaseModel(g, k,
                    angle = if (calm) FACING_ANGLE else { { FACING + (REST_ANGLE - FACING) * (1f - prog.value) + tilt.value.x * 14f * prog.value.coerceIn(0f, 1f) } },
                    pitch = if (calm) NO_TILT else { { -tilt.value.y * 9f * prog.value.coerceIn(0f, 1f) } },
                    tilt = if (calm) null else tilt)
            }
            Spacer(Modifier.height(22.dp))
            Glass(Modifier.fillMaxWidth().widthIn(max = 420.dp)
                .graphicsLayer {
                    val t = ((prog.value - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    alpha = t; translationY = (1f - t) * 26.dp.toPx()
                }
                .pointerInput(Unit) { detectTapGestures { } }, glow = Color(Genres.color(g.group)).copy(alpha = 0.6f),
                // Light: solid, so the dimmed shelf behind doesn't turn the card grey.
                color = if (p.light) p.card else null) {
                Text(g.name, style = MaterialTheme.typography.titleLarge, color = TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val status = CaseShelves.statusOf(g)
                val meta = buildList {
                    add(if (g.playtime > 0) "${Logic.fmtHours(g.playtime)} played" else "Not started yet")
                    add(status)
                    if (g.lastPlayed > 0) add(lastPlayedText(g.lastPlayed))
                }.joinToString(" · ")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(Genres.color(g.group))))
                    Text(g.group, color = p.accent2, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(meta, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Play", Modifier.weight(1f), Icons.Rounded.PlayArrow, onClick = onPlay)
                    SoftButton("Open", Modifier.weight(1f), onClick = onOpenGame)
                }
            }
            Spacer(Modifier.height(10.dp))
            // Written on the dimmed shelf, which is dark in every mode.
            Text("Tap outside to put it back", color = if (p.light) Color.White.copy(alpha = 0.8f) else Muted.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.graphicsLayer { alpha = ((prog.value - 0.5f) / 0.5f).coerceIn(0f, 1f) })
        }
    }
    }
}

/** A soft shadow under the box you're holding, darker the further out it is (the brush is built once). */
private fun Modifier.floatShadow(prog: Animatable<Float, *>): Modifier = this.drawWithCache {
    val c = Offset(size.width * 0.52f, size.height + 18.dp.toPx())
    val r = size.width * 0.55f
    val b = Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent), c, r)
    onDrawBehind { scale(1f, 0.14f, c) { drawCircle(b, r, c, alpha = prog.value.coerceIn(0f, 1f)) } }
}

private fun lastPlayedText(at: Long): String {
    val days = ((System.currentTimeMillis() / 1000 - at) / 86_400L).coerceAtLeast(0)
    return when {
        days < 1 -> "played today"
        days < 2 -> "played yesterday"
        days < 31 -> "played $days days ago"
        days < 365 -> "played ${days / 30} month${if (days / 30 == 1L) "" else "s"} ago"
        else -> "played ${days / 365} year${if (days / 365 == 1L) "" else "s"} ago"
    }
}

