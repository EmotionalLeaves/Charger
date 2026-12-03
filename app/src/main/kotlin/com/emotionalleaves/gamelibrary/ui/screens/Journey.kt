package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.JourneyStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.Journey
import com.emotionalleaves.gamelibrary.domain.Journey.Particle as P
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Celebration
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LightRays
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ------------------------------------------------------------------ keepsakes
/** Card backs that only come from the Journey: their level is never reached, so only owning one unlocks it. */
const val JOURNEY_ONLY = Int.MAX_VALUE

val JOURNEY_SKINS: List<CardSkin> = Journey.SEASONS.map { s ->
    CardSkin(s.back, s.backName, JOURNEY_ONLY, s.emoji, listOf(Color(s.colorA), lerp(Color(s.colorA), Color(s.colorB), 0.75f), Color(s.colorA)), s.colorB)
}

private fun Journey.Season.a() = Color(colorA)
private fun Journey.Season.b() = Color(colorB)

// ------------------------------------------------------------------ Today card
/** Today: where you are on this month's Journey, glowing when a reward is waiting. */
@Composable
fun JourneyCard(state: AppState, s: JourneyStore.State) {
    // [s] comes from Today's one snapshot (loaded with everything else), so the card never waits or jumps.
    val c = s.season.b()
    val ready = s.claimable.size
    Glass(glow = if (ready > 0) c else null, padding = 14.dp, onClick = { state.push(Screen.Journey) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(Brush.radialGradient(listOf(c.copy(alpha = 0.75f), s.season.a()))), contentAlignment = Alignment.Center) {
                Text(s.season.emoji, fontSize = 26.sp)
            }
            Column(Modifier.weight(1f)) {
                com.emotionalleaves.gamelibrary.ui.FitText(s.season.name, style = MaterialTheme.typography.titleMedium, color = TextMain, maxLines = 2)
                Text(
                    when {
                        ready > 0 -> "✨ $ready reward${if (ready > 1) "s" else ""} ready to claim"
                        s.finished -> "Season complete. Every reward is yours."
                        else -> "${s.needed - s.into} XP to the next reward"
                    },
                    color = if (ready > 0) Gold else Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            // No "0/10": a count only once a tier is reached, and then just what's done.
            if (s.tier > 0) Column(horizontalAlignment = Alignment.End) {
                // The season's colour as ink: deepened on a light page (pale ice blue on white was hard to read).
                Text("${s.tier} ✓", color = com.emotionalleaves.gamelibrary.ui.readable(c), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (s.tier == 1) "tier done" else "tiers done", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        SeasonBar((s.tier + if (s.needed > 0) s.into.toFloat() / s.needed else 0f) / Journey.TIERS, s.season, 6.dp)
    }
}

@Composable
private fun SeasonBar(frac: Float, s: Journey.Season, height: Dp, modifier: Modifier = Modifier) {
    val f = remember { Animatable(0f) }
    LaunchedEffect(frac) { f.animateTo(frac.coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing)) }
    val a = s.a(); val b = s.b()
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(Color.White.copy(alpha = 0.12f)).drawBehind {
        val w = size.width * f.value
        if (w > 0f) drawRoundRect(Brush.horizontalGradient(listOf(lerp(a, b, 0.5f), b, Color.White), 0f, size.width.coerceAtLeast(1f)),
            size = Size(w, size.height), cornerRadius = CornerRadius(size.height / 2))
    })
}

// ------------------------------------------------------------------ catching up after a season
/** On app start: any reward from a finished season you didn't claim is simply handed to you, with a kind note. */
suspend fun journeyCatchUp(state: AppState) {
    val (month, r) = withContext(Dispatchers.IO) { state.repo.journey.settlePast() } ?: return
    val s = Journey.season(month)
    state.celebrations += Celebration.Message("${s.emoji} ${s.name} wrapped up",
        "The rewards you reached in your past season were still waiting, so they're yours now. " +
            "A new season has begun: every bit of XP moves you along.")
    state.reward(r)
}

// ------------------------------------------------------------------ the screen
private val NODE = 60.dp
private val FINALE = 88.dp
private val STEP = 108.dp
private val TOP = 84.dp

private class Claimed(val tiers: List<Int>, val season: Journey.Season)

@Composable
fun JourneyScreen(state: AppState) = com.emotionalleaves.gamelibrary.ui.ForceDark { JourneyScreenBody(state) }

/** Dark by design: stays dark in the light mode too (see ForceDark). */
@Composable
private fun JourneyScreenBody(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val st by rememberIO(version, null as JourneyStore.State?) { repo.journey.state() }
    val pet by rememberIO(version, null as Repo.PetState?) { if (repo.db.bool("pet_hidden")) null else repo.pet() }
    val s0 = st
    val season = s0?.season ?: Journey.season(LocalDate.now())
    var shown by remember { mutableStateOf<Claimed?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun claim(tier: Int?) {
        if (busy) return
        busy = true
        state.scope.launch {
            val before = st?.claimable.orEmpty()
            val r = withContext(Dispatchers.IO) { if (tier == null) repo.journey.claimAll() else repo.journey.claim(tier) }
            busy = false
            repo.bump()   // always refresh, so a stale screen (e.g. just past midnight on the 1st) never keeps dead buttons
            if (r == null || r.isEmpty) return@launch
            val got = if (tier == null) before else listOf(tier)
            shown = Claimed(got, season)
            val big = Journey.TIERS in got || got.size >= 4
            state.sfx.play(if (big) "legendary" else "claim", 0.6f)
            state.confetti.burst(if (big) 120 else 50)
            state.reward(r)
        }
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(season.a(), lerp(season.a(), Color(0xFF0B0A1A), 0.55f), Color(0xFF0B0A1A))))) {
        // Soft seasonal light, top right and lower left.
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val g1 = Brush.radialGradient(listOf(season.b().copy(alpha = 0.32f), Color.Transparent), Offset(size.width * 0.9f, size.height * 0.08f), size.width * 0.95f)
            val g2 = Brush.radialGradient(listOf(season.b().copy(alpha = 0.16f), Color.Transparent), Offset(size.width * 0.05f, size.height * 0.75f), size.width * 0.9f)
            onDrawBehind { drawRect(g1); drawRect(g2) }
        })
        SeasonParticles(season, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize()) {
            ScreenBar(state, "${season.emoji} ${feature("journey").name}")
            if (s0 == null) return@Column
            JourneyHeader(s0) { claim(null) }
            Track(state, s0, pet, Modifier.weight(1f)) { claim(it) }
        }
        shown?.let { c -> ClaimOverlay(c) { shown = null } }
    }
}

@Composable
private fun JourneyHeader(s: JourneyStore.State, onClaimAll: () -> Unit) {
    val c = s.season.b()
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).shadow(20.dp, RoundedCornerShape(24.dp), ambientColor = c, spotColor = c)
        .clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(listOf(Color(0xFF15122B).copy(alpha = 0.86f), Color(0xFF0D0B1E).copy(alpha = 0.92f))))
        .border(1.dp, c.copy(alpha = 0.45f), RoundedCornerShape(24.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(Brush.radialGradient(listOf(c, s.season.a()))).border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center) { Text(s.season.emoji, fontSize = 30.sp) }
            Column(Modifier.weight(1f)) {
                com.emotionalleaves.gamelibrary.ui.FitText(s.season.name, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = TextMain, maxLines = 2)
                Text("${s.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} season · ${s.daysLeft} day${if (s.daysLeft == 1) "" else "s"} left",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${s.tier}", color = TextMain, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("/${Journey.TIERS}", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 5.dp))
                }
                Text("TIER", color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            }
        }
        SeasonBar(if (s.finished) 1f else s.into.toFloat() / s.needed, s.season, 10.dp)
        Text(if (s.finished) "Season complete ✨ What a journey." else "${s.into} / ${s.needed} XP to tier ${s.tier + 1} · any XP counts: play, quests, pats",
            color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (s.claimable.isNotEmpty()) PrimaryButton(if (s.claimable.size == 1) "Claim your reward" else "Claim all ${s.claimable.size} rewards",
            Modifier.fillMaxWidth(), onClick = onClaimAll)
    }
}

/** The winding path: tier 1 at the top, the season star at the bottom, your companion standing where you are. */
@Composable
private fun Track(state: AppState, s: JourneyStore.State, pet: Repo.PetState?, modifier: Modifier, onClaim: (Int) -> Unit) {
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val calm = LocalCalm.current
    // Calm visuals: steady values, so nothing keeps the screen redrawing.
    val still = remember { androidx.compose.runtime.mutableFloatStateOf(0.5f) }
    val inf = if (calm) null else rememberInfiniteTransition(label = "journey")
    val pulse: androidx.compose.runtime.State<Float> = inf?.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "pulse") ?: still
    val glowAnim: androidx.compose.runtime.State<Float> = inf?.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow") ?: still
    val pathLen = (TOP + STEP * (Journey.TIERS - 1) + 200.dp)
    // Bring where you are into view (just above the middle), once the screen is laid out.
    LaunchedEffect(s.tier, scroll.viewportSize) {
        if (scroll.viewportSize == 0) return@LaunchedEffect
        val target = with(density) { (TOP + STEP * (s.tier - 1).coerceAtLeast(0)).toPx() } - scroll.viewportSize * 0.42f
        scroll.scrollTo(target.toInt().coerceIn(0, scroll.maxValue.coerceAtLeast(0)))
    }
    BoxWithConstraints(modifier.fillMaxWidth().verticalScroll(scroll)) {
        val w = maxWidth
        val amp = (w / 2 - 64.dp).coerceAtLeast(40.dp)
        // The last stretch eases into the middle, so the season star sits centre stage.
        fun xOf(i: Int): Dp = w / 2 + amp * sin(i * 0.78f + 0.4f) * (if (i >= Journey.TIERS - 1) 0f else if (i == Journey.TIERS - 2) 0.5f else 1f)
        fun yOf(i: Int): Dp = TOP + STEP * i + (if (i >= Journey.TIERS - 1) 30.dp else 0.dp)
        Box(Modifier.fillMaxWidth().height(pathLen + 140.dp)) {
            // The road, built once per size; walked part bright, the rest a soft dotted trail.
            val a = s.season.a(); val b = s.season.b()
            val reached = s.tier + if (s.needed > 0) s.into.toFloat() / s.needed else 0f
            Spacer(Modifier.fillMaxSize().drawWithCache {
                val pts = (0 until Journey.TIERS).map { Offset(xOf(it).toPx(), yOf(it).toPx()) }
                val start = Offset(w.toPx() / 2, 18.dp.toPx())
                val all = listOf(start) + pts
                val road = Path().apply {
                    moveTo(all[0].x, all[0].y)
                    for (k in 1 until all.size) {
                        val p0 = all[k - 1]; val p1 = all[k]
                        val my = (p0.y + p1.y) / 2
                        cubicTo(p0.x, my, p1.x, my, p1.x, p1.y)
                    }
                }
                // Length to each node, so the walked part can stop partway to the next one.
                val m = PathMeasure()
                val lens = FloatArray(all.size)
                val tmp = Path()
                for (k in 1 until all.size) {
                    tmp.reset(); tmp.moveTo(all[0].x, all[0].y)
                    for (j in 1..k) { val p0 = all[j - 1]; val p1 = all[j]; val my = (p0.y + p1.y) / 2; tmp.cubicTo(p0.x, my, p1.x, my, p1.x, p1.y) }
                    m.setPath(tmp, false); lens[k] = m.length
                }
                val whole = lens.last()
                val idx = reached.toInt().coerceIn(0, all.size - 1)
                val walkedLen = if (idx >= all.size - 1) whole else lens[idx] + (lens[idx + 1] - lens[idx]) * (reached - idx)
                m.setPath(road, false)
                val walked = Path().also { m.getSegment(0f, walkedLen, it, true) }
                val ahead = Path().also { m.getSegment(walkedLen, whole, it, true) }
                val wide = 14.dp.toPx(); val thin = 5.dp.toPx()
                val dots = PathEffect.dashPathEffect(floatArrayOf(2f, 16.dp.toPx()), 0f)
                onDrawBehind {
                    drawPath(road, Color.Black.copy(alpha = 0.25f), style = Stroke(wide + 6.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(road, Color.White.copy(alpha = 0.07f), style = Stroke(wide, cap = StrokeCap.Round))
                    drawPath(ahead, Color.White.copy(alpha = 0.35f), style = Stroke(thin, cap = StrokeCap.Round, pathEffect = dots))
                    drawPath(walked, b.copy(alpha = 0.35f), style = Stroke(wide + 8.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(walked, Brush.verticalGradient(listOf(Color.White, b, lerp(b, GoldFill, 0.5f))), style = Stroke(thin + 2.dp.toPx(), cap = StrokeCap.Round))
                }
            })
            // Start flag.
            Text("START", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                modifier = Modifier.offset(w / 2 + 14.dp, 8.dp))
            for (i in 0 until Journey.TIERS) {
                val tier = i + 1
                val big = tier == Journey.TIERS
                val sz = if (big) FINALE else NODE
                val x = xOf(i); val y = yOf(i)
                val reward = Journey.reward(tier, s.season)
                val got = tier in s.claimed
                val ready = tier <= s.tier && !got
                Box(Modifier.offset(x - sz / 2, y - sz / 2).size(sz)) {
                    TierNode(tier, reward, s.season, got, ready, big, calm, { pulse.value }, { glowAnim.value }) {
                        when {
                            ready -> onClaim(tier)
                            got -> state.toast("Tier $tier: ${Journey.label(reward, s.season)} (claimed)")
                            else -> state.toast("Tier $tier: ${Journey.label(reward, s.season)}. ${(tier * Journey.POINTS_PER_TIER - s.points).coerceAtLeast(0)} XP to go.")
                        }
                    }
                }
                // What it gives, under the node.
                Text(if (ready) "CLAIM" else if (big) "Season star" else Journey.label(reward, s.season),
                    color = if (ready) Color(0xFF1A1033) else if (got) Muted else TextMain.copy(alpha = if (tier <= s.tier) 1f else 0.6f),
                    fontSize = if (ready) 11.sp else 10.sp, fontWeight = if (ready || big) FontWeight.Bold else FontWeight.Normal,
                    letterSpacing = if (ready) 1.5.sp else 0.sp, textAlign = TextAlign.Center, maxLines = 1,
                    modifier = Modifier.width(120.dp).offset(x - 60.dp, y + sz / 2 + 4.dp).wrapContentWidth()
                        .clip(RoundedCornerShape(10.dp)).background(if (ready) Gold else Color(0xFF0D0B1E).copy(alpha = 0.7f))
                        .padding(horizontal = if (ready) 10.dp else 7.dp, vertical = 2.dp))
            }
            // You are here: your companion beside your tier (or by the start flag before tier 1).
            val here = (s.tier - 1).coerceAtLeast(-1)
            val hx = if (here < 0) w / 2 else xOf(here)
            val hy = if (here < 0) 18.dp else yOf(here)
            val side = if (hx > w / 2) -1 else 1
            val px = hx + (if (here < 0) 46.dp else 70.dp) * side - 34.dp
            Box(Modifier.offset(px, hy - 52.dp).size(68.dp)) {
                if (pet != null) PetCreature(pet.stage, pet.hue, pet.mood, pet.level, Modifier.fillMaxSize(), hat = pet.hat, bounceKey = s.claimed.size, form = pet.form)
                else Text("🚩", fontSize = 34.sp, modifier = Modifier.align(Alignment.Center))
            }
            Text("you", color = Color.White.copy(alpha = 0.75f), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.width(68.dp).offset(px, hy + 14.dp).wrapContentWidth())
            // A kind word at the bottom, and the seasons you've completed.
            Column(Modifier.offset(0.dp, pathLen - 10.dp).fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Reached rewards wait for you all month. Anything you don't claim is added for you when the season ends.",
                    color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                val stamps = s.stamps.mapNotNull { runCatching { Journey.season(java.time.YearMonth.parse(it)).emoji }.getOrNull() }
                if (stamps.isNotEmpty()) Text("Seasons completed  ${stamps.joinToString(" ")}", color = Gold, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun BoxScope.TierNode(tier: Int, reward: Journey.Reward, s: Journey.Season, got: Boolean, ready: Boolean, big: Boolean, calm: Boolean,
                     pulse: () -> Float, glow: () -> Float, onTap: () -> Unit) {
    val a = s.a(); val b = s.b()
    val reached = got || ready
    // Pulse ring behind a reward waiting to be claimed (and a steady halo for the season star).
    if (ready) Box(Modifier.fillMaxSize().graphicsLayer {
        val p = if (calm) 0.35f else pulse()
        scaleX = 1f + p * 0.55f; scaleY = scaleX; alpha = (1f - p) * 0.9f
    }.border(3.dp, Gold, CircleShape))
    if (big) LightRays(if (reached) Gold else b, Modifier.requiredSize(220.dp).align(Alignment.Center), rays = 12, intensity = if (reached) 0.7f else 0.3f)
    Box(Modifier.fillMaxSize()
        .graphicsLayer { if (ready && !calm) { val g = glow(); scaleX = 1f + g * 0.06f; scaleY = scaleX } }
        .then(if (reached) Modifier.shadow(if (ready) 16.dp else 8.dp, CircleShape, ambientColor = if (ready) Gold else b, spotColor = if (ready) Gold else b) else Modifier)
        .clip(CircleShape)
        .background(when {
            big && reached -> Brush.radialGradient(listOf(Color(0xFFFFF3C4), GoldFill, Color(0xFFB45309)))
            big -> Brush.radialGradient(listOf(lerp(b, Color.Black, 0.35f), lerp(a, Color.Black, 0.5f)))
            reached -> Brush.radialGradient(listOf(lerp(b, Color.White, 0.25f), b, a))
            else -> Brush.radialGradient(listOf(Color.White.copy(alpha = 0.10f), Color(0xFF15122B).copy(alpha = 0.85f)))
        })
        .border(if (ready || big) 2.5.dp else 1.5.dp, when { ready -> Gold; big -> Gold.copy(alpha = if (reached) 1f else 0.5f); reached -> Color.White.copy(alpha = 0.7f); else -> Color.White.copy(alpha = 0.18f) }, CircleShape)
        .pressable(onTap), contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer { alpha = if (reached || big) 1f else 0.55f }, contentAlignment = Alignment.Center) {
            when (reward) {
                is Journey.Reward.CardBack -> JOURNEY_SKINS.firstOrNull { it.id == reward.id }?.let { CardBack(26.dp, b, it) }
                is Journey.Reward.Hat -> Box(Modifier.size(52.dp)) { HatPreview(reward.id) }
                else -> Text(Journey.emoji(reward, s), fontSize = if (big) 38.sp else 24.sp)
            }
        }
        if (got) Box(Modifier.align(Alignment.BottomEnd).padding(end = if (big) 8.dp else 2.dp, bottom = if (big) 8.dp else 2.dp).size(18.dp).clip(CircleShape)
            .background(Color(0xFF22C55E)).border(1.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Text("✓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
    // Tier number, top-left.
    Box(Modifier.align(Alignment.TopStart).offset((-4).dp, (-4).dp).size(22.dp).clip(CircleShape)
        .background(if (reached) Color.White else Color(0xFF2A2540)).border(1.dp, if (reached) b else Color.White.copy(alpha = 0.2f), CircleShape),
        contentAlignment = Alignment.Center) {
        Text("$tier", color = if (reached) a else Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

/** A hat on its own (no creature), for reward previews. */
@Composable
private fun HatPreview(id: String) {
    Canvas(Modifier.fillMaxSize()) {
        val bw = size.width * 0.62f; val bh = bw * 0.8f
        drawJourneyHat(id, size.width / 2, size.height * 0.64f, bw, bh, 0f)
    }
}

/** Big moment: rays, the reward(s) popping in, and a kind line. Tap anywhere (or "Lovely") to carry on. */
@Composable
private fun ClaimOverlay(c: Claimed, onDone: () -> Unit) {
    val pop = remember { Animatable(0.4f) }
    LaunchedEffect(c) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 300f)) }
    val s = c.season
    val finale = Journey.TIERS in c.tiers
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pressable(onDone), contentAlignment = Alignment.Center) {
        LightRays(if (finale) Gold else s.b(), Modifier.size(620.dp), intensity = 0.8f)
        Column(Modifier.padding(28.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = ((pop.value - 0.4f) / 0.6f).coerceIn(0f, 1f) }
            .widthIn(max = 360.dp).clip(RoundedCornerShape(28.dp)).background(Brush.verticalGradient(listOf(lerp(s.a(), Color(0xFF15122B), 0.3f), Color(0xFF15122B))))
            .border(1.5.dp, (if (finale) Gold else s.b()).copy(alpha = 0.8f), RoundedCornerShape(28.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (finale) "🌟" else if (c.tiers.size == 1) Journey.emoji(Journey.reward(c.tiers[0], s), s) else s.emoji, fontSize = 64.sp)
            Text(when {
                finale -> "${s.name} complete!"
                c.tiers.size == 1 -> "Tier ${c.tiers[0]} reward"
                else -> "${c.tiers.size} rewards claimed"
            }, style = MaterialTheme.typography.headlineSmall, color = TextMain, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
            val rs = c.tiers.map { Journey.reward(it, s) }
            val packs = rs.sumOf { when (it) { is Journey.Reward.Packs -> it.n; is Journey.Reward.Finale -> it.packs; else -> 0 } }
            val shards = rs.sumOf { when (it) { is Journey.Reward.Shards -> it.n; is Journey.Reward.Finale -> it.shards; else -> 0 } }
            val lines = buildList {
                if (packs > 0) add("🃏  " + if (packs == 1) "A card pack" else "$packs card packs")
                if (shards > 0) add("✨  $shards shards")
                rs.filterIsInstance<Journey.Reward.CardBack>().forEach { add("🎴  ${s.backName} card back") }
                rs.filterIsInstance<Journey.Reward.Hat>().forEach { add("${s.hatEmoji}  ${s.hatName} for your companion") }
                if (finale) add("🌟  A ${s.name} star for your album")
            }
            lines.forEach { Text(it, color = if (it.startsWith("🃏") || it.startsWith("✨")) TextMain else Gold, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center) }
            if (c.tiers.any { Journey.reward(it, s) is Journey.Reward.Hat || it == Journey.TIERS })
                Text("New hats are in your companion's wardrobe (long-press it on Today).", color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            Text("Lovely", color = s.b(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.clip(RoundedCornerShape(20.dp))
                .background(s.b().copy(alpha = 0.18f)).pressable(onDone).padding(horizontal = 22.dp, vertical = 8.dp))
        }
    }
}

// ------------------------------------------------------------------ particles
/** Gentle seasonal weather, drawn from one clock (nothing stored per particle). Off in calm visuals. */
@Composable
private fun SeasonParticles(s: Journey.Season, modifier: Modifier) {
    if (LocalCalm.current) return
    val t = rememberInfiniteTransition(label = "season")
    val clock = t.animateFloat(0f, 1000f, infiniteRepeatable(tween(1_000_000, easing = LinearEasing)), label = "c")
    val tint = lerp(s.b(), Color.White, 0.45f)
    Canvas(modifier) {
        val time = clock.value
        val n = when (s.particle) { P.Snow -> 70; P.Rain -> 50; P.Sparkles, P.Stars -> 46; else -> 34 }
        for (i in 0 until n) {
            val seed = (i * 7919 % 1000) / 1000f
            val sx = (i * 3571 % 1000) / 1000f
            val sz = 1f + (i % 4) * 0.5f
            val alpha = 0.25f + (i % 5) * 0.1f
            when (s.particle) {
                P.Snow -> {
                    val y = ((seed + time * (0.02f + (i % 7) * 0.006f)) % 1f) * size.height
                    val x = sx * size.width + sin(time * 0.6f + i) * 14f
                    drawCircle(Color.White.copy(alpha = alpha), (1.2f + (i % 4) * 0.9f) * density, Offset(x, y))
                }
                P.Rain -> {
                    val y = ((seed + time * (0.12f + (i % 5) * 0.02f)) % 1f) * (size.height + 40f) - 20f
                    val x = sx * size.width - y * 0.12f
                    drawLine(tint.copy(alpha = alpha * 0.6f), Offset(x, y), Offset(x - 3f * density, y + 14f * density), 1.2f * density, StrokeCap.Round)
                }
                P.Sparkles, P.Stars -> {
                    val tw = 0.5f + 0.5f * sin(time * (0.8f + (i % 5) * 0.3f) + i * 1.7f)
                    val c = Offset(sx * size.width, seed * size.height)
                    val r = (2f + (i % 3) * 1.5f) * density * (0.6f + tw * 0.6f)
                    val col = (if (s.particle == P.Stars && i % 4 == 0) GoldFill else tint).copy(alpha = 0.15f + tw * 0.6f)
                    drawLine(col, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.2f * density, StrokeCap.Round)
                    drawLine(col, Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.2f * density, StrokeCap.Round)
                    drawCircle(col, r * 0.3f, c)
                }
                P.Hearts, P.Bubbles, P.Motes, P.Wisps -> {
                    // These rise.
                    val y = size.height - ((seed + time * (0.012f + (i % 6) * 0.004f)) % 1f) * (size.height + 40f) + 20f
                    val x = sx * size.width + sin(time * 0.5f + i * 2f) * 18f * density
                    when (s.particle) {
                        P.Hearts -> heart(Offset(x, y), (5f + (i % 3) * 2.5f) * density, tint.copy(alpha = alpha * 0.8f))
                        P.Bubbles -> drawCircle(tint.copy(alpha = alpha), (3f + (i % 4) * 2f) * density, Offset(x, y), style = Stroke(1.2f * density))
                        else -> {
                            val c = if (s.particle == P.Wisps && i % 3 == 0) Color(0xFFA3E635) else tint
                            drawCircle(c.copy(alpha = alpha * 0.25f), 7f * sz * density, Offset(x, y))
                            drawCircle(c.copy(alpha = alpha + 0.2f), 1.6f * sz * density, Offset(x, y))
                        }
                    }
                }
                P.Petals, P.Leaves, P.Clover -> {
                    // These fall and tumble.
                    val y = ((seed + time * (0.015f + (i % 6) * 0.004f)) % 1f) * (size.height + 40f) - 20f
                    val x = sx * size.width + sin(time * 0.7f + i) * 26f * density
                    val ang = time * (30f + (i % 5) * 18f) + i * 40f
                    val col = when (s.particle) {
                        P.Leaves -> listOf(Color(0xFFF59E0B), Color(0xFFEA580C), Color(0xFFB45309), Color(0xFFFDE047))[i % 4]
                        P.Clover -> listOf(Color(0xFF4ADE80), Color(0xFF22C55E), Color(0xFFA3E635))[i % 3]
                        else -> listOf(Color(0xFFFBCFE8), Color(0xFFF9A8D4), Color.White)[i % 3]
                    }.copy(alpha = alpha + 0.2f)
                    val r = (4f + (i % 3) * 2f) * density
                    rotate(ang, Offset(x, y)) {
                        if (s.particle == P.Clover) for (k in 0 until 3) {
                            val aa = k * 2.0944f
                            drawCircle(col, r * 0.5f, Offset(x + cos(aa) * r * 0.5f, y + sin(aa) * r * 0.5f))
                        } else drawOval(col, Offset(x - r, y - r * 0.45f), Size(r * 2, r * 0.9f))
                    }
                }
            }
        }
    }
}


private fun DrawScope.heart(c: Offset, r: Float, col: Color) {
    val p = scratch().apply {
        reset()
        moveTo(c.x, c.y + r * 0.9f)
        cubicTo(c.x - r * 1.3f, c.y + r * 0.1f, c.x - r * 0.9f, c.y - r * 0.9f, c.x, c.y - r * 0.35f)
        cubicTo(c.x + r * 0.9f, c.y - r * 0.9f, c.x + r * 1.3f, c.y + r * 0.1f, c.x, c.y + r * 0.9f)
        close()
    }
    drawPath(p, col)
}

private fun DrawScope.star(c: Offset, r: Float, col: Color, spin: Float = 0f) {
    val p = scratch().apply {
        reset()
        for (k in 0 until 10) {
            val rad = if (k % 2 == 0) r else r * 0.45f
            val a = (-PI / 2 + k * PI / 5).toFloat() + spin
            if (k == 0) moveTo(c.x + cos(a) * rad, c.y + sin(a) * rad) else lineTo(c.x + cos(a) * rad, c.y + sin(a) * rad)
        }
        close()
    }
    drawPath(p, col)
}

// ------------------------------------------------------------------ season hats
/** Journey hats, drawn on the companion; (cx, top) is the top-centre of its body. Called from the pet's hat drawing. */
internal fun DrawScope.drawJourneyHat(hat: String, cx: Float, top: Float, bw: Float, bh: Float, t: Float) {
    when (hat) {
        "j_sprout" -> {
            val stem = Offset(cx, top - bh * 0.2f)
            drawLine(Color(0xFF15803D), Offset(cx, top + bh * 0.02f), stem, bw * 0.035f, StrokeCap.Round)
            val sway = sin(t * 2f) * 6f
            rotate(-35f + sway, stem) { drawOval(Color(0xFF4ADE80), Offset(stem.x - bw * 0.2f, stem.y - bh * 0.06f), Size(bw * 0.2f, bh * 0.12f)) }
            rotate(35f + sway, stem) { drawOval(Color(0xFF22C55E), Offset(stem.x, stem.y - bh * 0.06f), Size(bw * 0.2f, bh * 0.12f)) }
        }
        "j_heart" -> {
            val c = Offset(cx + bw * 0.24f, top + bh * 0.04f)
            heart(c, bw * 0.12f * (1f + 0.06f * sin(t * 4f)), Color(0xFFF43F5E))
            drawCircle(Color.White.copy(alpha = 0.6f), bw * 0.025f, Offset(c.x - bw * 0.05f, c.y - bw * 0.03f))
        }
        "j_clover" -> {
            drawRoundRect(Color(0xFF166534), Offset(cx - bw * 0.32f, top - bh * 0.02f), Size(bw * 0.64f, bh * 0.09f), CornerRadius(bh * 0.05f))
            drawRoundRect(Color(0xFF15803D), Offset(cx - bw * 0.19f, top - bh * 0.4f), Size(bw * 0.38f, bh * 0.4f), CornerRadius(bh * 0.04f))
            drawRect(Color(0xFFFDE047), Offset(cx - bw * 0.19f, top - bh * 0.1f), Size(bw * 0.38f, bh * 0.06f))
            val c = Offset(cx + bw * 0.08f, top - bh * 0.25f)
            for (k in 0 until 3) { val a = k * 2.0944f - 1.57f; drawCircle(Color(0xFF86EFAC), bw * 0.045f, Offset(c.x + cos(a) * bw * 0.045f, c.y + sin(a) * bw * 0.045f)) }
        }
        "j_rainhat" -> {
            drawArc(Color(0xFFFACC15), 180f, 180f, true, Offset(cx - bw * 0.3f, top - bh * 0.3f), Size(bw * 0.6f, bh * 0.56f))
            val brim = scratch().apply { reset(); moveTo(cx - bw * 0.46f, top + bh * 0.06f); quadraticTo(cx, top - bh * 0.06f, cx + bw * 0.5f, top + bh * 0.12f)
                lineTo(cx + bw * 0.42f, top + bh * 0.02f); quadraticTo(cx, top - bh * 0.1f, cx - bw * 0.38f, top - bh * 0.02f); close() }
            drawPath(brim, Color(0xFFEAB308))
            drawCircle(Color(0xFF7DD3FC), bw * 0.03f, Offset(cx + bw * 0.38f, top + bh * 0.2f + ((t * 0.6f) % 1f) * bh * 0.2f))
        }
        "j_bloom" -> {
            val cols = listOf(Color(0xFFF472B6), Color(0xFFFDE047), Color(0xFFC084FC), Color(0xFFFB7185), Color(0xFF93C5FD))
            for (k in 0 until 5) {
                val a = PI.toFloat() * (1.1f + k * 0.2f)
                val c = Offset(cx + cos(a) * bw * 0.32f, top + bh * 0.08f + sin(a) * bh * 0.16f)
                drawCircle(Color(0xFF22C55E), bw * 0.06f, Offset(c.x, c.y + bw * 0.03f))
                drawCircle(cols[k], bw * 0.065f, c); drawCircle(Color.White.copy(alpha = 0.7f), bw * 0.02f, c)
            }
        }
        "j_sunhat" -> {
            drawOval(Color(0xFFFDE68A), Offset(cx - bw * 0.5f, top - bh * 0.06f), Size(bw * 1.0f, bh * 0.18f))
            drawArc(Color(0xFFFCD34D), 180f, 180f, true, Offset(cx - bw * 0.25f, top - bh * 0.28f), Size(bw * 0.5f, bh * 0.5f))
            drawRect(Color(0xFFF472B6), Offset(cx - bw * 0.25f, top - bh * 0.06f), Size(bw * 0.5f, bh * 0.05f))
            drawCircle(Color(0xFFF9A8D4), bw * 0.05f, Offset(cx + bw * 0.2f, top - bh * 0.05f))
        }
        "j_star" -> {
            val c = Offset(cx - bw * 0.22f, top + bh * 0.0f)
            star(c, bw * 0.13f, Color(0xFFFDE047), sin(t * 1.5f) * 0.15f)
            drawCircle(Color.White.copy(alpha = 0.5f + 0.5f * sin(t * 3f).coerceAtLeast(0f)), bw * 0.02f, Offset(c.x + bw * 0.12f, c.y - bw * 0.12f))
        }
        "j_sailor" -> {
            drawArc(Color.White, 180f, 180f, true, Offset(cx - bw * 0.27f, top - bh * 0.22f), Size(bw * 0.54f, bh * 0.4f))
            drawRoundRect(Color(0xFF1E3A8A), Offset(cx - bw * 0.3f, top - bh * 0.04f), Size(bw * 0.6f, bh * 0.1f), CornerRadius(bh * 0.05f))
            drawCircle(Color(0xFF1E3A8A), bw * 0.035f, Offset(cx, top - bh * 0.13f))
        }
        "j_moon" -> {
            val c = Offset(cx + bw * 0.22f, top - bh * 0.02f); val r = bw * 0.12f
            // A crescent built from two arcs into the shared scratch path (no new paths or boolean ops each frame).
            val p = scratch().apply { reset()
                arcTo(androidx.compose.ui.geometry.Rect(c, r), 60f, 240f, true)
                arcTo(androidx.compose.ui.geometry.Rect(Offset(c.x + r * 0.45f, c.y - r * 0.25f), r * 0.85f), 230f, -200f, false); close() }
            drawPath(p, Color(0xFFFDE68A))
            drawCircle(Color.White.copy(alpha = 0.4f + 0.4f * sin(t * 2.5f).coerceAtLeast(0f)), bw * 0.02f, Offset(c.x + r * 1.2f, c.y + r * 0.6f))
        }
        "j_witch" -> {
            drawOval(Color(0xFF3B0764), Offset(cx - bw * 0.4f, top - bh * 0.03f), Size(bw * 0.8f, bh * 0.13f))
            val p = scratch().apply { reset(); moveTo(cx - bw * 0.22f, top + bh * 0.02f); quadraticTo(cx - bw * 0.05f, top - bh * 0.35f, cx - bw * 0.02f, top - bh * 0.58f)
                quadraticTo(cx + bw * 0.12f, top - bh * 0.5f, cx + bw * 0.26f, top - bh * 0.5f + sin(t * 2f) * bh * 0.03f)
                quadraticTo(cx + bw * 0.08f, top - bh * 0.4f, cx + bw * 0.22f, top + bh * 0.02f); close() }
            drawPath(p, Color(0xFF6B21A8))
            drawRect(Color(0xFFF97316), Offset(cx - bw * 0.2f, top - bh * 0.1f), Size(bw * 0.41f, bh * 0.07f))
            drawRoundRect(Color(0xFFFDE047), Offset(cx - bw * 0.04f, top - bh * 0.11f), Size(bw * 0.08f, bh * 0.09f), CornerRadius(bw * 0.01f), style = Stroke(bw * 0.015f))
        }
        "j_acorn" -> {
            drawArc(Color(0xFF92400E), 180f, 180f, true, Offset(cx - bw * 0.32f, top - bh * 0.26f), Size(bw * 0.64f, bh * 0.46f))
            for (k in -2..2) drawCircle(Color(0xFF78350F), bw * 0.03f, Offset(cx + k * bw * 0.1f, top - bh * 0.08f))
            drawLine(Color(0xFF78350F), Offset(cx, top - bh * 0.26f), Offset(cx + bw * 0.06f, top - bh * 0.38f), bw * 0.04f, StrokeCap.Round)
        }
        "j_earmuffs" -> {
            drawArc(Color(0xFFE2E8F0), 195f, 150f, false, Offset(cx - bw * 0.48f, top - bh * 0.14f), Size(bw * 0.96f, bh * 0.7f),
                style = Stroke(bw * 0.05f, cap = StrokeCap.Round))
            for (side in SIDES) {
                val c = Offset(cx + side * bw * 0.47f, top + bh * 0.22f)
                drawCircle(Color(0xFF38BDF8), bw * 0.13f, c)
                for (k in 0 until 6) { val a = k * 1.047f + t * 0.3f; drawCircle(Color.White, bw * 0.05f, Offset(c.x + cos(a) * bw * 0.1f, c.y + sin(a) * bw * 0.1f)) }
                drawCircle(Color.White, bw * 0.07f, c)
            }
        }
        "j_laurel" -> {
            for (side in SIDES) for (k in 0 until 5) {
                val a = PI.toFloat() * (1.5f + side * (0.12f + k * 0.11f))
                val c = Offset(cx + cos(a) * bw * 0.34f, top + bh * 0.1f + sin(a) * bh * 0.22f)
                rotate((a * 180f / PI.toFloat()) + 90f, c) { drawOval(if (k % 2 == 0) GoldFill else Color(0xFFF59E0B), Offset(c.x - bw * 0.07f, c.y - bw * 0.03f), Size(bw * 0.14f, bw * 0.06f)) }
            }
            star(Offset(cx, top - bh * 0.14f), bw * 0.07f, Color(0xFFFFF7CC), sin(t) * 0.2f)
        }
    }
}
