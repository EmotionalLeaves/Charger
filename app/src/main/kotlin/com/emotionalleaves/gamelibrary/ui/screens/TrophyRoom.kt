package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.Trophies
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LightRays
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.TIER_COLORS
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.recordInto
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ------------------------------------------------------------------ colours of the hall
private val HallTop = Color(0xFF120B16)
private val HallMid = Color(0xFF1B1220)
private val HallBottom = Color(0xFF0B0710)
private val Brass = Color(0xFFE9C97A)
private val BrassDeep = Color(0xFF8C6A26)
private val Engrave = Color(0xFF2B1D08)
private val Lamp = Color(0xFFFFE7B3)
private val Ivory = Color(0xFFF3E6C8)

/** The shelf a row of exhibits stands on. Each has its own wall, drawn once per size. */
private enum class Wall(val top: Color, val bottom: Color, val grain: Color, val ledgeTop: Color, val ledgeBottom: Color) {
    Velvet(Color(0xFF3E0F22), Color(0xFF240714), Color(0xFFFF8FB0), Color(0xFF6B4423), Color(0xFF3A2312)),
    Wood(Color(0xFF2E1D12), Color(0xFF1A0F08), Color(0xFF000000), Color(0xFFB8893F), Color(0xFF5E4118)),
    Marble(Color(0xFF14181F), Color(0xFF0B0E13), Color(0xFFFFFFFF), Color(0xFFD9D3C6), Color(0xFF8E887C)),
    Night(Color(0xFF0E1638), Color(0xFF070B1E), Color(0xFFFFFFFF), Color(0xFF6B4423), Color(0xFF3A2312)),
    Royal(Color(0xFF14204A), Color(0xFF0A1028), Color(0xFF9DB7FF), Color(0xFFB8893F), Color(0xFF5E4118)),
}

private val Serif = FontFamily.Serif

@Composable
fun TrophyRoomScreen(state: AppState) = com.emotionalleaves.gamelibrary.ui.ForceDark { TrophyRoomScreenBody(state) }

/** Dark by design: stays dark in the light mode too (see ForceDark). */
@Composable
private fun TrophyRoomScreenBody(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val hall by rememberIO(version, null as Trophies.Hall?) {
        val gm = repo.gameMap()
        val changed = HashMap<Int, Long>()
        repo.db.query("SELECT appid, status_changed FROM user_game WHERE status='Finished' AND status_changed IS NOT NULL") { it.getInt(0) to it.getLong(1) }
            .forEach { (a, t) -> changed[a] = t }
        Trophies.Hall(
            Trophies.slots(repo.progress.earnedBadges(), repo.progress.totals(gm)),
            Trophies.plaques(gm.values, changed),
            Trophies.gems(repo.rarestOwned(40).map { Trophies.Gem(it.game.appid, it.game.name, it.ach.name, it.ach.desc, it.ach.icon, it.ach.pct, it.ach.at) }),
            Trophies.stars(repo.journey.stamps()),
            Trophies.champions(repo.pastChampions(9), gm.mapValues { it.value.name }),
        )
    }
    val calm = LocalCalm.current
    var spot by remember { mutableStateOf<Trophies.Exhibit?>(null) }
    // One shared clock for every dust mote in the room, ~30 fps, read only while drawing. Paused under the spotlight.
    val clock = remember { mutableFloatStateOf(0f) }
    val paused = spot != null
    LaunchedEffect(calm, paused) {
        if (calm || paused) return@LaunchedEffect
        var last = -1000L
        val t0 = withInfiniteAnimationFrameMillis { it } - (clock.floatValue * 1000).toLong()
        while (true) withInfiniteAnimationFrameMillis { if (it - last >= 33) { last = it; clock.floatValue = (it - t0) / 1000f } }
    }
    val motes: State<Float>? = if (calm) null else clock
    val zone = remember { ZoneId.systemDefault() }
    val open: (Trophies.Exhibit) -> Unit = { spot = it; runCatching { state.sfx.play("sparkle", 0.35f) } }

    Box(Modifier.fillMaxSize().hallBackground()) {
        Column(Modifier.fillMaxSize()) {
            ScreenBar(state, "")
            val h = hall
            if (h == null) Box(Modifier.fillMaxSize())
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
                item(key = "hero") { HallHero(h) }

                // Wing I: the app's own trophies, on velvet.
                item(key = "w1") { WingTitle("I", "Trophies", "${h.earned} of ${h.slots.size} earned") }
                val rows = h.slots.chunked(3)
                rows.forEachIndexed { i, row ->
                    item(key = "b$i") {
                        ShelfRow(Wall.Velvet, 3, row, { it.earned }, i == 0, i == rows.lastIndex, motes) { s ->
                            BadgeCell(s, zone, Modifier.weight(1f)) { open(Trophies.exhibit(s, zone)) }
                        }
                    }
                }

                // Wing II: finished games, as golden plaques.
                item(key = "w2") { WingTitle("II", "Finished games", if (h.plaques.isEmpty()) "Every ending counts" else "${h.plaques.size} on the wall") }
                if (h.plaques.isEmpty()) item(key = "f-") { EmptyShelf(Wall.Wood, "🖼️", "Your first finished game will hang here, in gold.") }
                else {
                    val pr = h.plaques.chunked(2)
                    pr.forEachIndexed { i, row ->
                        item(key = "f$i") {
                            ShelfRow(Wall.Wood, 2, row, { true }, i == 0, i == pr.lastIndex, motes) { p ->
                                PlaqueCell(p, zone, Modifier.weight(1f)) { open(Trophies.exhibit(p, zone)) }
                            }
                        }
                    }
                }

                // Wing III: your rarest Steam achievements, under glass.
                item(key = "w3") { WingTitle("III", "Rare finds", "Your rarest Steam achievements") }
                if (h.gems.isEmpty()) item(key = "g-") { EmptyShelf(Wall.Marble, "💎", "Rare achievements are put on display once your games have synced.") }
                else {
                    val gr = h.gems.chunked(3)
                    gr.forEachIndexed { i, row ->
                        item(key = "g$i") {
                            ShelfRow(Wall.Marble, 3, row, { true }, i == 0, i == gr.lastIndex, motes, ledge = false) { g ->
                                GemCell(g, Modifier.weight(1f)) { open(Trophies.exhibit(g, zone)) }
                            }
                        }
                    }
                }

                // Wing IV: Journey season stars.
                item(key = "w4") { WingTitle("IV", "Season stars", if (h.stars.isEmpty()) "From the Journey" else "${h.stars.size} season${if (h.stars.size == 1) "" else "s"} completed") }
                if (h.stars.isEmpty()) item(key = "s-") { EmptyShelf(Wall.Night, "⭐", "Walk all 30 tiers of a Journey season and its star is hung up here.") }
                else {
                    val sr = h.stars.chunked(3)
                    sr.forEachIndexed { i, row ->
                        item(key = "s$i") {
                            ShelfRow(Wall.Night, 3, row, { true }, i == 0, i == sr.lastIndex, motes) { s ->
                                StarCell(s, Modifier.weight(1f)) { open(Trophies.exhibit(s)) }
                            }
                        }
                    }
                }

                // Wing V: the Showdown champions, a small hall of fame.
                item(key = "w5") { WingTitle("V", "Champions", "Showdown winners") }
                if (h.champions.isEmpty()) item(key = "c-") { EmptyShelf(Wall.Royal, "👑", "Crown a Showdown champion (Library → ⚔️) and they're honoured here.") }
                else {
                    val cr = h.champions.chunked(3)
                    cr.forEachIndexed { i, row ->
                        item(key = "c$i") {
                            ShelfRow(Wall.Royal, 3, row, { true }, i == 0, i == cr.lastIndex, motes) { c ->
                                ChampionCell(c, zone, Modifier.weight(1f)) { open(Trophies.exhibit(c, zone)) }
                            }
                        }
                    }
                }
                item(key = "end") {
                    Text("Everything here stays yours. Nothing is ever taken down.", color = Muted.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 26.dp))
                }
            }
        }
        spot?.let { e -> Spotlight(state, e, zone) { spot = null } }
    }
}

// ------------------------------------------------------------------ the room

/** Dark gallery walls with a faint wainscot and a warm glow from the ceiling. Drawn once per size. */
private fun Modifier.hallBackground(): Modifier = this.drawWithCache {
    val wall = Brush.verticalGradient(listOf(HallTop, HallMid, HallBottom))
    val glow = Brush.radialGradient(listOf(Lamp.copy(alpha = 0.10f), Color.Transparent), Offset(size.width / 2, 0f), size.width * 0.9f)
    val panelW = size.width / 4f
    val line = Color.White.copy(alpha = 0.025f)
    onDrawBehind {
        drawRect(wall); drawRect(glow)
        for (i in 1 until 4) drawLine(line, Offset(panelW * i, 0f), Offset(panelW * i, size.height), 1.dp.toPx())
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HallHero(h: Trophies.Hall) {
    Box(Modifier.fillMaxWidth().heightIn(min = 210.dp).drawWithCache {
        val w = size.width; val hh = size.height
        val arch = Brush.radialGradient(listOf(Lamp.copy(alpha = 0.22f), Lamp.copy(alpha = 0.05f), Color.Transparent), Offset(w / 2, hh * 0.38f), w * 0.55f)
        val colW = w * 0.075f
        val shaft = Brush.horizontalGradient(listOf(Color(0xFF6E6658), Color(0xFFE9E2D2), Color(0xFFB7AE9C), Color(0xFF5B5448)))
        val flute = Color.Black.copy(alpha = 0.18f)
        val floor = Brush.verticalGradient(listOf(Color.Transparent, Brass.copy(alpha = 0.10f), Color.Transparent), hh * 0.92f, hh)
        onDrawBehind {
            drawRect(arch)
            for (x0 in listOf(w * 0.06f, w * 0.94f - colW)) {
                val top = hh * 0.10f; val bottom = hh * 0.94f
                drawRect(shaft, Offset(x0, top + 10.dp.toPx()), Size(colW, bottom - top - 18.dp.toPx()), alpha = 0.55f)
                for (k in 1..3) drawLine(flute, Offset(x0 + colW * k / 4f, top + 12.dp.toPx()), Offset(x0 + colW * k / 4f, bottom - 10.dp.toPx()), 1.dp.toPx())
                drawRect(shaft, Offset(x0 - 5.dp.toPx(), top), Size(colW + 10.dp.toPx(), 10.dp.toPx()), alpha = 0.7f)   // capital
                drawRect(shaft, Offset(x0 - 6.dp.toPx(), bottom - 8.dp.toPx()), Size(colW + 12.dp.toPx(), 8.dp.toPx()), alpha = 0.7f)   // base
            }
            drawRect(floor, Offset(0f, hh * 0.92f), Size(w, hh * 0.08f))
        }
    }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 56.dp)) {
            com.emotionalleaves.gamelibrary.ui.FitText("✦  WELCOME TO YOUR  ✦", color = Brass.copy(alpha = 0.8f), fontSize = 11.sp,
                style = androidx.compose.material3.LocalTextStyle.current.copy(letterSpacing = 3.sp), minScale = 0.6f)
            com.emotionalleaves.gamelibrary.ui.FitText("Trophy Room", color = Ivory, style = androidx.compose.material3.LocalTextStyle.current.merge(androidx.compose.ui.text.TextStyle(fontFamily = Serif, fontSize = 36.sp, fontWeight = FontWeight.SemiBold)))
            Text("Everything you've earned, lit up and on display.", color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            // Wraps onto two lines rather than running under the pillars (narrow phones, large text).
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Stat("${h.earned}", "trophies"); Stat("${h.plaques.size}", "finished"); Stat("${h.gems.size}", "rare finds"); Stat("${h.stars.size}", "stars")
            }
        }
    }
}

@Composable
private fun Stat(v: String, k: String) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(v, color = Gold, fontFamily = Serif, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    Text(k, color = Muted, fontSize = 10.sp, letterSpacing = 0.5.sp)
}

/** "WING II · Finished games", engraved, between two brass rules. */
@Composable
private fun WingTitle(numeral: String, title: String, sub: String) {
    Column(Modifier.fillMaxWidth().padding(top = 30.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 24.dp)) {
            BrassRule(Modifier.weight(1f), leftToRight = true)
            Text("WING $numeral", color = Brass.copy(alpha = 0.85f), fontSize = 10.sp, letterSpacing = 3.sp, modifier = Modifier.padding(horizontal = 12.dp))
            BrassRule(Modifier.weight(1f), leftToRight = false)
        }
        Text(title, color = Ivory, fontFamily = Serif, fontSize = 24.sp, fontWeight = FontWeight.Medium)
        Text(sub, color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun BrassRule(modifier: Modifier, leftToRight: Boolean) = Spacer(modifier.height(1.dp).background(
    Brush.horizontalGradient(if (leftToRight) listOf(Color.Transparent, Brass.copy(alpha = 0.7f)) else listOf(Brass.copy(alpha = 0.7f), Color.Transparent))))

private val LEDGE = 12.dp

/** A shelf of up to [cols] things; a row that isn't full is centred, like it would be in a real case. */
@Composable
private fun <T> ShelfRow(wall: Wall, cols: Int, row: List<T>, lit: (T) -> Boolean, first: Boolean, last: Boolean, motes: State<Float>?, ledge: Boolean = true,
                         cell: @Composable RowScope.(T) -> Unit) {
    val pad = (cols - row.size) / 2f
    Shelf(wall, cols, row.map(lit), first, last, motes, ledge, pad) {
        if (pad > 0f) Spacer(Modifier.weight(pad))
        row.forEach { cell(it) }
        if (pad > 0f) Spacer(Modifier.weight(pad))
    }
}

/**
 * One row of a display case: the wall's texture, a lamp and a cone of light over each lit spot, a pool of light on the
 * shelf, and the shelf itself. All of that is cached per size; only the dust motes (their own layer) move.
 */
@Composable
private fun Shelf(wall: Wall, cols: Int, lit: List<Boolean>, first: Boolean, last: Boolean, motes: State<Float>?, ledge: Boolean = true, offset: Float = 0f,
                  content: @Composable RowScope.() -> Unit) {
    val r = 22.dp
    val shape = RoundedCornerShape(if (first) r else 0.dp, if (first) r else 0.dp, if (last) r else 0.dp, if (last) r else 0.dp)
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(shape).drawWithCache {
        val w = size.width; val h = size.height
        val rnd = kotlin.random.Random(wall.ordinal * 31 + cols + (h / 7).toInt())
        val base = Brush.verticalGradient(listOf(wall.top, wall.bottom))
        val vignette = Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)), Offset(w / 2, h / 2), w * 0.75f)
        val ledgeH = if (ledge) LEDGE.toPx() else 0f
        val shelfY = h - ledgeH
        // Texture: velvet pile, wood grain, marble veins or a few far-off stars.
        val texture = Path()
        val dots = FloatArray(if (wall == Wall.Night || wall == Wall.Royal) 3 * 26 else 0) { i -> when (i % 3) { 0 -> rnd.nextFloat() * w; 1 -> rnd.nextFloat() * shelfY; else -> 0.4f + rnd.nextFloat() * 1.1f } }
        when (wall) {
            Wall.Velvet, Wall.Royal -> repeat(70) { val x = rnd.nextFloat() * w; texture.moveTo(x, 0f); texture.lineTo(x + rnd.nextFloat() * 6f - 3f, shelfY) }
            Wall.Wood -> repeat(16) { k ->
                val y0 = shelfY * (k + rnd.nextFloat()) / 16f
                texture.moveTo(0f, y0)
                var x = 0f
                while (x < w) { val nx = x + w / 4f; texture.cubicTo(x + w / 12f, y0 + rnd.nextFloat() * 10f - 5f, nx - w / 12f, y0 + rnd.nextFloat() * 10f - 5f, nx, y0 + rnd.nextFloat() * 4f - 2f); x = nx }
            }
            Wall.Marble -> repeat(7) {
                var x = rnd.nextFloat() * w; var y = 0f
                texture.moveTo(x, y)
                while (y < shelfY) { x += rnd.nextFloat() * 40f - 20f; y += 14f + rnd.nextFloat() * 22f; texture.lineTo(x, y) }
            }
            Wall.Night -> {}
        }
        val texAlpha = when (wall) { Wall.Velvet -> 0.05f; Wall.Royal -> 0.05f; Wall.Wood -> 0.22f; Wall.Marble -> 0.07f; Wall.Night -> 0f }
        val texStroke = Stroke(if (wall == Wall.Wood) 1.2f else 1f)
        // Light: a cone from a small lamp at the top of each lit spot, and a warm pool on the shelf below it.
        val cellW = w / cols
        val cones = Path(); val dimCones = Path()
        for (i in 0 until cols) {
            if (i >= lit.size) continue
            val cx = cellW * (offset + i + 0.5f)
            val p = if (lit[i]) cones else dimCones
            p.moveTo(cx - 7.dp.toPx(), 0f); p.lineTo(cx + 7.dp.toPx(), 0f); p.lineTo(cx + cellW * 0.46f, shelfY); p.lineTo(cx - cellW * 0.46f, shelfY); p.close()
        }
        val coneBrush = Brush.verticalGradient(listOf(Lamp.copy(alpha = 0.20f), Lamp.copy(alpha = 0.06f), Lamp.copy(alpha = 0.015f)), 0f, shelfY)
        val dimBrush = Brush.verticalGradient(listOf(Lamp.copy(alpha = 0.06f), Color.Transparent), 0f, shelfY)
        val pool = Brush.radialGradient(listOf(Lamp.copy(alpha = 0.30f), Color.Transparent), Offset.Zero, cellW * 0.42f)
        val ledgeBrush = Brush.verticalGradient(listOf(wall.ledgeTop, wall.ledgeBottom), shelfY, h)
        val lampBrush = Brush.radialGradient(listOf(Color.White, Lamp, Lamp.copy(alpha = 0f)), Offset.Zero, 9.dp.toPx())
        onDrawBehind {
            drawRect(base)
            if (texAlpha > 0f) drawPath(texture, wall.grain.copy(alpha = texAlpha), style = texStroke)
            for (k in dots.indices step 3) drawCircle(Color.White, dots[k + 2].dp.toPx() / 2f, Offset(dots[k], dots[k + 1]), alpha = 0.25f + 0.4f * (dots[k + 2] - 0.4f))
            drawRect(vignette)
            drawPath(dimCones, dimBrush)
            drawPath(cones, coneBrush)
            for (i in 0 until cols) {
                if (i >= lit.size) continue
                val cx = cellW * (offset + i + 0.5f)
                if (lit[i]) {
                    translate(cx, shelfY - 4.dp.toPx()) { scale(1f, 0.22f, Offset.Zero) { drawCircle(pool, cellW * 0.42f, Offset.Zero) } }
                    translate(cx, 0f) { drawCircle(lampBrush, 9.dp.toPx(), Offset.Zero) }
                }
                drawRoundRect(BrassDeep, Offset(cx - 9.dp.toPx(), -3.dp.toPx()), Size(18.dp.toPx(), 6.dp.toPx()), CornerRadius(3.dp.toPx()))   // lamp fitting
            }
            if (ledge) {
                drawRect(ledgeBrush, Offset(0f, shelfY), Size(w, ledgeH))
                drawLine(Color.White.copy(alpha = 0.35f), Offset(0f, shelfY + 0.5f), Offset(w, shelfY + 0.5f), 1.dp.toPx())
            }
            if (first) drawLine(Brass.copy(alpha = 0.5f), Offset(0f, 1f), Offset(w, 1f), 2f)
        }
    }) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = (if (ledge) LEDGE else 0.dp) + 8.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.Bottom, content = content)
        if (motes != null) Spacer(Modifier.matchParentSize().graphicsLayer().drawBehind { drawMotes(motes.value, cols, lit, if (ledge) LEDGE.toPx() else 0f, offset) })
    }
}

/** Dust drifting through the light. No allocations: every mote is worked out from its index and the time. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMotes(t: Float, cols: Int, lit: List<Boolean>, ledge: Float, offset: Float) {
    val cellW = size.width / cols
    val h = size.height - ledge
    val rad = 1.1.dp.toPx()
    for (i in 0 until cols) {
        if (i >= lit.size || !lit[i]) continue
        val cx = cellW * (offset + i + 0.5f)
        for (k in 0 until 7) {
            val seed = i * 7.31f + k * 2.17f
            val speed = 0.025f + (k % 3) * 0.012f
            val f = ((seed * 0.618f + t * speed) % 1f)
            val y = h * f
            val spread = 7.dp.toPx() + (cellW * 0.42f) * f
            val x = cx + sin(t * 0.35f + seed * 1.7f) * spread * 0.75f
            val a = 0.55f * sin(PI.toFloat() * f) * (0.55f + 0.45f * sin(t * 1.3f + seed * 3.1f))
            if (a > 0.02f) drawCircle(Lamp, rad * (0.7f + (k % 3) * 0.35f), Offset(x, y), alpha = a)
        }
    }
}

@Composable
private fun EmptyShelf(wall: Wall, emoji: String, text: String) {
    Shelf(wall, 1, listOf(false), first = true, last = true, motes = null) {
        Column(Modifier.weight(1f).padding(vertical = 14.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(emoji, fontSize = 30.sp, modifier = Modifier.graphicsLayer { alpha = 0.35f })
            Text(text, color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

private fun Modifier.exhibit(name: String, onClick: () -> Unit): Modifier = this.semantics { contentDescription = "$name exhibit" }.pressable(onClick)

// ------------------------------------------------------------------ wing I: medals

@Composable
private fun BadgeCell(s: Trophies.Slot, zone: ZoneId, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.exhibit(s.badge.name, onClick).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MedalArt(s.badge, s.earned, 66.dp, if (s.earned) 1f else s.have.toFloat() / s.goal.coerceAtLeast(1))
        Spacer(Modifier.height(6.dp))
        if (s.earned) {
            Nameplate(s.badge.name)
            Text(Trophies.shortDay(s.earnedAt!!, zone), color = Brass.copy(alpha = 0.75f), fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
        } else {
            com.emotionalleaves.gamelibrary.ui.FitText(s.badge.name, color = Muted.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium, minScale = 0.8f)
            Text(Trophies.hint(s), color = Muted.copy(alpha = 0.75f), fontSize = 10.sp, lineHeight = 12.sp, textAlign = TextAlign.Center, maxLines = 3, minLines = 3,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A little brass nameplate with the name engraved into it. */
@Composable
private fun Nameplate(text: String) {
    com.emotionalleaves.gamelibrary.ui.FitText(text, color = Engrave, fontSize = 11.sp, minScale = 0.8f,
        style = androidx.compose.material3.LocalTextStyle.current.copy(fontWeight = FontWeight.SemiBold, fontFamily = Serif),
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Brush.verticalGradient(listOf(Color(0xFFF6DE9C), Brass, BrassDeep)))
            .border(0.5.dp, Color(0x66FFFFFF), RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
}

/**
 * A medal that looks like an object: a ribbon behind, a domed face lit from the top left, a metal rim in its tier's
 * colour, and a shadow on the velvet. Locked ones are just a faint silhouette with a thin ring of how close you are.
 */
@Composable
private fun MedalArt(b: Gamify.Badge, earned: Boolean, size: Dp, frac: Float = 1f) {
    val c = Color(b.color)
    val tier = TIER_COLORS.getValue(b.tier)
    Box(Modifier.width(size).height(size * 1.32f).drawWithCache {
        val w = this.size.width; val h = this.size.height
        val r = w / 2f
        val center = Offset(w / 2f, h - r - 2.dp.toPx())
        val ribbonL = Path().apply { moveTo(w * 0.16f, 0f); lineTo(w * 0.42f, 0f); lineTo(w * 0.62f, center.y - r * 0.4f); lineTo(w * 0.36f, center.y - r * 0.4f); close() }
        val ribbonR = Path().apply { moveTo(w * 0.84f, 0f); lineTo(w * 0.58f, 0f); lineTo(w * 0.38f, center.y - r * 0.4f); lineTo(w * 0.64f, center.y - r * 0.4f); close() }
        val ribbonDark = lerp(c, Color.Black, 0.45f)
        val ribbonBrush = Brush.verticalGradient(listOf(ribbonDark, lerp(c, Color.Black, 0.15f)), 0f, center.y)
        val face = Brush.radialGradient(listOf(lerp(c, Color.White, 0.55f), c, lerp(c, Color.Black, 0.5f)), center + Offset(-r * 0.35f, -r * 0.4f), r * 1.5f)
        val rim = Brush.sweepGradient(listOf(lerp(tier, Color.White, 0.6f), lerp(tier, Color.Black, 0.4f), tier, lerp(tier, Color.White, 0.6f), lerp(tier, Color.Black, 0.4f), lerp(tier, Color.White, 0.6f)), center)
        val shadow = Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent), Offset.Zero, r)
        val rimW = r * 0.16f
        val ghost = Color(0xFF2A1D33)
        onDrawBehind {
            translate(center.x, center.y + r * 0.95f) { scale(1f, 0.25f, Offset.Zero) { drawCircle(shadow, r, Offset.Zero) } }
            if (earned) {
                drawPath(ribbonL, ribbonBrush); drawPath(ribbonR, ribbonBrush)
                drawLine(tier.copy(alpha = 0.7f), Offset(w * 0.29f, 0f), Offset(w * 0.49f, center.y - r * 0.4f), 2.dp.toPx())
                drawLine(tier.copy(alpha = 0.7f), Offset(w * 0.71f, 0f), Offset(w * 0.51f, center.y - r * 0.4f), 2.dp.toPx())
                drawCircle(face, r - rimW / 2, center)
                drawCircle(rim, r - rimW / 2, center, style = Stroke(rimW))
                drawCircle(Color.White.copy(alpha = 0.22f), r * 0.7f, center, style = Stroke(1.dp.toPx()))
                drawArc(Color.White.copy(alpha = 0.45f), 200f, 70f, false, center - Offset(r * 0.72f, r * 0.72f), Size(r * 1.44f, r * 1.44f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            } else {
                drawCircle(ghost.copy(alpha = 0.75f), r - rimW / 2, center)
                drawCircle(Color.White.copy(alpha = 0.07f), r - rimW / 2, center, style = Stroke(rimW * 0.5f))
                if (frac > 0f) drawArc(c.copy(alpha = 0.75f), -90f, 360f * frac.coerceIn(0f, 1f), false, center - Offset(r - rimW / 2, r - rimW / 2),
                    Size((r - rimW / 2) * 2, (r - rimW / 2) * 2), style = Stroke(2.5f.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }, contentAlignment = Alignment.BottomCenter) {
        val emoji = Modifier.padding(bottom = 2.dp).size(size)
        Box(emoji, contentAlignment = Alignment.Center) {
            if (earned) Text(b.emoji, fontSize = (size.value * 0.42f).sp)
            else Text(b.emoji, fontSize = (size.value * 0.42f).sp, modifier = Modifier.silhouette(Color(0xFF5A4A6E), 0.7f))
        }
    }
}

/** Paints whatever is drawn here in one flat colour: an emoji becomes its own shadow. */
private fun Modifier.silhouette(color: Color, alpha: Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; this.alpha = alpha }
    .drawWithContent { drawContent(); drawRect(color, blendMode = BlendMode.SrcIn) }

// ------------------------------------------------------------------ wing II: plaques

@Composable
private fun PlaqueCell(p: Trophies.Plaque, zone: ZoneId, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.exhibit(p.name, onClick).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PlaqueArt(p.appid, p.name, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Nameplate(p.name)
        Text(p.finishedAt?.let { "Finished ${Trophies.shortDay(it, zone)}" } ?: "Finished", color = Brass.copy(alpha = 0.75f), fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
    }
}

/** The game's capsule art in a bevelled gold frame, behind a pane of glass. */
@Composable
private fun PlaqueArt(appid: Int, name: String, modifier: Modifier) {
    Box(modifier.aspectRatio(460f / 215f * 0.94f).drawWithCache {
        val outer = Brush.linearGradient(listOf(Color(0xFFFFF1C1), Color(0xFFE2B24A), Color(0xFF8C6A26), Color(0xFFF3CF72), Color(0xFF7A5A1E)), Offset.Zero, Offset(size.width, size.height))
        val inner = Brush.linearGradient(listOf(Color(0xFF7A5A1E), Color(0xFFF6DE9C)), Offset.Zero, Offset(size.width, size.height))
        val cr = CornerRadius(4.dp.toPx())
        val f = 7.dp.toPx()
        val shadow = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), size.height, size.height + 10.dp.toPx())
        onDrawBehind {
            drawRect(shadow, Offset(4.dp.toPx(), size.height), Size(size.width - 8.dp.toPx(), 10.dp.toPx()))
            drawRoundRect(outer, cornerRadius = cr)
            drawRoundRect(inner, Offset(f - 2.dp.toPx(), f - 2.dp.toPx()), Size(size.width - 2 * f + 4.dp.toPx(), size.height - 2 * f + 4.dp.toPx()), cr)
        }
    }.padding(7.dp)) {
        Cover(appid, name, Modifier.fillMaxSize(), wide = true, radius = 2.dp)
        Spacer(Modifier.matchParentSize().drawWithCache {
            val glass = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent, Color.Transparent, Color.White.copy(alpha = 0.06f)), Offset.Zero, Offset(size.width, size.height))
            onDrawBehind { drawRect(glass) }
        })
    }
}

// ------------------------------------------------------------------ wing III: gems

@Composable
private fun GemCell(g: Trophies.Gem, modifier: Modifier, onClick: () -> Unit) {
    val r = Trophies.rarity(g.pct)
    Column(modifier.exhibit(g.name, onClick).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        GemCase(g.icon, g.name, Color(r.color), 84.dp)
        Plinth(Modifier.width(96.dp).height(20.dp))
        Spacer(Modifier.height(6.dp))
        Text(g.name, color = Ivory, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = Serif)
        Text(Trophies.pctLabel(g.pct), color = Color(r.color), fontSize = 10.sp, maxLines = 1)
        Text(r.label.uppercase(), color = Color(r.color).copy(alpha = 0.6f), fontSize = 8.sp, letterSpacing = 2.sp)
    }
}

/** A glass display case: a faceted gem-cut backing in the rarity's colour, the icon on it, and reflections on the glass. */
@Composable
private fun GemCase(icon: String, name: String, color: Color, size: Dp) {
    Box(Modifier.size(size).drawWithCache {
        val w = this.size.width; val h = this.size.height
        val c = Offset(w / 2, h / 2)
        val glow = Brush.radialGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0.08f), Color.Transparent), c, w * 0.6f)
        val gem = Path(); val facets = Path()
        val gr = w * 0.40f
        for (i in 0 until 8) {
            val a = (PI / 8 + i * PI / 4).toFloat()
            val pt = Offset(c.x + cos(a) * gr, c.y + sin(a) * gr)
            if (i == 0) gem.moveTo(pt.x, pt.y) else gem.lineTo(pt.x, pt.y)
            facets.moveTo(c.x + cos(a) * gr * 0.62f, c.y + sin(a) * gr * 0.62f); facets.lineTo(pt.x, pt.y)
        }
        gem.close()
        val gemBrush = Brush.linearGradient(listOf(lerp(color, Color.White, 0.4f), color, lerp(color, Color.Black, 0.55f)), Offset(c.x - gr, c.y - gr), Offset(c.x + gr, c.y + gr))
        val glassFill = Color.White.copy(alpha = 0.04f)
        val capBrush = Brush.verticalGradient(listOf(Brass, BrassDeep), 0f, 4.dp.toPx())
        val cr = CornerRadius(6.dp.toPx())
        onDrawBehind {
            drawRect(glow)
            drawPath(gem, gemBrush, alpha = 0.85f)
            drawPath(facets, Color.White.copy(alpha = 0.25f), style = Stroke(1f))
            drawPath(gem, Color.White.copy(alpha = 0.35f), style = Stroke(1.dp.toPx()))
            drawRoundRect(glassFill, cornerRadius = cr)
            drawRoundRect(Color.White.copy(alpha = 0.28f), cornerRadius = cr, style = Stroke(1.dp.toPx()))
            drawRect(capBrush, Offset.Zero, Size(w, 4.dp.toPx()))
        }
    }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(size * 0.46f).clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Text("🏅", fontSize = (size.value * 0.22f).sp)
            if (icon.isNotBlank()) coil3.compose.AsyncImage(icon, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.matchParentSize().drawWithCache {
            val w = this.size.width; val h = this.size.height
            val streak = Path().apply { moveTo(w * 0.08f, h * 0.62f); lineTo(w * 0.46f, h * 0.06f); lineTo(w * 0.60f, h * 0.06f); lineTo(w * 0.22f, h * 0.62f); close() }
            val streakBrush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.20f), Color.Transparent), Offset(w * 0.1f, h * 0.05f), Offset(w * 0.5f, h * 0.65f))
            onDrawBehind { drawPath(streak, streakBrush) }
        })
    }
}

/** A small block of pale veined marble. */
@Composable
private fun Plinth(modifier: Modifier) {
    Spacer(modifier.drawWithCache {
        val w = size.width; val h = size.height
        val top = h * 0.28f
        val face = Brush.verticalGradient(listOf(Color(0xFFEDE7DA), Color(0xFFBEB6A6)), top, h)
        val cap = Brush.horizontalGradient(listOf(Color(0xFFCFC8B9), Color(0xFFFFFBF1), Color(0xFFCFC8B9)))
        val rnd = kotlin.random.Random(11)
        val veins = Path().apply { repeat(3) { var x = rnd.nextFloat() * w; var y = top; moveTo(x, y); while (y < h) { x += rnd.nextFloat() * 14f - 7f; y += 4f + rnd.nextFloat() * 4f; lineTo(x, y) } } }
        onDrawBehind {
            drawRect(face, Offset(w * 0.06f, top), Size(w * 0.88f, h - top))
            drawPath(veins, Color(0xFF7D7668).copy(alpha = 0.35f), style = Stroke(1f))
            drawRect(cap, Offset.Zero, Size(w, top))
            drawLine(Color.Black.copy(alpha = 0.25f), Offset(w * 0.06f, top), Offset(w * 0.94f, top), 1f)
        }
    })
}

// ------------------------------------------------------------------ wing IV: stars

@Composable
private fun StarCell(s: Trophies.Star, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.exhibit(s.season.name, onClick).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        StarArt(s.season.emoji, Color(s.season.colorB), 78.dp)
        Spacer(Modifier.height(6.dp))
        Nameplate(s.season.name)
        Text(Trophies.month(s.month), color = Brass.copy(alpha = 0.75f), fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun StarArt(emoji: String, tint: Color, size: Dp) {
    Box(Modifier.size(size).drawWithCache {
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val ro = this.size.minDimension * 0.46f; val ri = ro * 0.48f
        val star = Path()
        for (i in 0 until 10) {
            val a = (-PI / 2 + i * PI / 5).toFloat(); val rr = if (i % 2 == 0) ro else ri
            if (i == 0) star.moveTo(c.x + cos(a) * rr, c.y + sin(a) * rr) else star.lineTo(c.x + cos(a) * rr, c.y + sin(a) * rr)
        }
        star.close()
        val glow = Brush.radialGradient(listOf(tint.copy(alpha = 0.45f), Color.Transparent), c, ro * 1.3f)
        val fill = Brush.radialGradient(listOf(Color(0xFFFFF4CC), GoldFill, Color(0xFFB45309)), c - Offset(ro * 0.25f, ro * 0.3f), ro * 1.3f)
        onDrawBehind {
            drawCircle(glow, ro * 1.3f, c)
            drawPath(star, fill)
            drawPath(star, Color.White.copy(alpha = 0.6f), style = Stroke(1.2f.dp.toPx(), join = StrokeJoin.Round))
        }
    }, contentAlignment = Alignment.Center) { Text(emoji, fontSize = (size.value * 0.26f).sp) }
}

// ------------------------------------------------------------------ wing V: champions

@Composable
private fun ChampionCell(c: Trophies.Champion, zone: ZoneId, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.exhibit(c.name, onClick).padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ChampionArt(c.appid, c.name, 58.dp)
        Spacer(Modifier.height(6.dp))
        Text(c.name, color = Ivory, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = Serif)
        Text(Trophies.shortDay(c.at, zone), color = Brass.copy(alpha = 0.75f), fontSize = 10.sp)
    }
}

@Composable
private fun ChampionArt(appid: Int, name: String, width: Dp) {
    Box(contentAlignment = Alignment.TopCenter) {
        Box(Modifier.padding(top = width * 0.22f).width(width).height(width * 1.5f).clip(RoundedCornerShape(6.dp))
            .border(2.dp, Brush.linearGradient(listOf(Color(0xFFFFF1C1), GoldFill, BrassDeep)), RoundedCornerShape(6.dp))) {
            Cover(appid, name, Modifier.fillMaxSize(), radius = 6.dp)
        }
        Text("👑", fontSize = (width.value * 0.34f).sp)
    }
}

// ------------------------------------------------------------------ the spotlight

/** One exhibit, taken off the shelf: it turns gently in a beam of light, with everything about it and a way to share. */
@Composable
private fun Spotlight(state: AppState, e: Trophies.Exhibit, zone: ZoneId, onClose: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onClose)
    val calm = LocalCalm.current
    val color = Color(e.color)
    val enter = remember(e.key) { Animatable(0f) }
    val turn = remember(e.key) { Animatable(if (calm) 0f else -160f) }
    LaunchedEffect(e.key) {
        launch { enter.animateTo(1f, tween(if (calm) 250 else 380)) }
        if (!calm) turn.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 45f))
    }
    // After the turn-in it keeps swaying a little, like it's hanging in the light.
    val sway = if (calm) 0f else rememberInfiniteTransition(label = "sway").animateFloat(-1f, 1f, infiniteRepeatable(tween(3600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sway").value
    val layer = rememberGraphicsLayer()
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value }.background(Color(0xEE07040C)).pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.Center) {
        // Scrolls on a short phone or with large text, so the buttons never fall off the bottom.
        Column(Modifier.widthIn(max = 468.dp).verticalScroll(rememberScrollState()).systemBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp).pointerInput(Unit) { detectTapGestures { } },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Everything in this card becomes the picture you share.
            Column(Modifier.fillMaxWidth().recordInto(layer).clip(RoundedCornerShape(28.dp)).background(Brush.verticalGradient(listOf(HallMid, HallBottom)))
                .border(1.dp, Brass.copy(alpha = 0.35f), RoundedCornerShape(28.dp)).padding(bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)), contentAlignment = Alignment.Center) {
                    if (calm) Spacer(Modifier.size(260.dp).background(Brush.radialGradient(listOf(color.copy(alpha = 0.45f), Color.Transparent))))
                    else LightRays(if (e.earned) color else Muted, Modifier.requiredSize(460.dp), intensity = if (e.earned) 0.8f else 0.35f)
                    // A cone of light from above, and the pool it makes.
                    Spacer(Modifier.fillMaxSize().drawWithCache {
                        val cone = Path().apply { moveTo(size.width / 2 - 14.dp.toPx(), 0f); lineTo(size.width / 2 + 14.dp.toPx(), 0f); lineTo(size.width * 0.82f, size.height); lineTo(size.width * 0.18f, size.height); close() }
                        val b = Brush.verticalGradient(listOf(Lamp.copy(alpha = 0.22f), Lamp.copy(alpha = 0.03f)))
                        onDrawBehind { drawPath(cone, b) }
                    })
                    Box(Modifier.graphicsLayer {
                        rotationY = turn.value + sway * 12f * enter.value
                        cameraDistance = 14f * density
                        val s = 0.85f + 0.15f * enter.value; scaleX = s; scaleY = s
                    }, contentAlignment = Alignment.Center) { BigArt(e) }
                }
                Text(e.kicker.uppercase(), color = if (e.earned) color else Muted, fontSize = 11.sp, letterSpacing = 3.sp)
                Text(e.title, color = Ivory, fontFamily = Serif, fontSize = 26.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp))
                e.lines.forEachIndexed { i, l ->
                    Text(l, color = if (i == 0) TextMain.copy(alpha = 0.9f) else Muted, style = if (i == 0) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 22.dp))
                }
                Text("GAME LIBRARY · TROPHY ROOM", color = Brass.copy(alpha = 0.5f), fontSize = 9.sp, letterSpacing = 2.sp, modifier = Modifier.padding(top = 8.dp))
            }
            if (e.earned) PrimaryButton("📤 Share", Modifier.fillMaxWidth()) { shareCard(state, layer) }
            val close: @Composable (Modifier) -> Unit = { m -> SoftButton("Close", m, onClick = onClose) }
            val a = e.appid
            if (a != null) com.emotionalleaves.gamelibrary.ui.ButtonPair({ m -> SoftButton("Open game", m) { onClose(); state.push(Screen.Game(a)) } }, close)
            else close(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun BigArt(e: Trophies.Exhibit) {
    when (e.kind) {
        Trophies.Kind.Trophy -> Gamify.BADGES.firstOrNull { "b:${it.id}" == e.key }?.let { MedalArt(it, e.earned, 140.dp) }
        Trophies.Kind.Finished -> PlaqueArt(e.appid ?: 0, e.title, Modifier.width(250.dp))
        Trophies.Kind.Gem -> Column(horizontalAlignment = Alignment.CenterHorizontally) { GemCase(e.icon, e.title, Color(e.color), 150.dp); Plinth(Modifier.width(170.dp).height(30.dp)) }
        Trophies.Kind.Star -> StarArt(e.emoji, Color(e.color), 170.dp)
        Trophies.Kind.Champion -> ChampionArt(e.appid ?: 0, e.title, 110.dp)
    }
}
