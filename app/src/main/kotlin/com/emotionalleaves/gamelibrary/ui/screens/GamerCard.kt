package com.emotionalleaves.gamelibrary.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.loadYearStory
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.GamerCard
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Insights
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.ArtTheme
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.FitText
import com.emotionalleaves.gamelibrary.ui.GLARE_SRC
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.HOLO_SRC
import com.emotionalleaves.gamelibrary.ui.Jakarta
import com.emotionalleaves.gamelibrary.ui.LocalBasePalette
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.THEMES
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.recordInto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.sin

/*
 * 🪪 Your gamer card: a trading-card-meets-passport profile you can show off. The card is laid out at one design size
 * and scaled to fit, so it looks the same on every phone, in the editor's preview and in the shared picture.
 * Everything is read from the phone (no new network calls: covers and the avatar are the Steam pictures the app
 * already shows).
 */

/** Card proportions: the shared PNG is 1080 × 1500. */
private const val CARD_RATIO = 1080f / 1500f
private val DESIGN_W = 340.dp
private const val PNG_W = 1080
private const val PNG_H = 1500

@Immutable
internal data class CardData(
    val name: String, val avatar: String, val level: Gamify.Level, val settings: GamerCard.Settings,
    val numbers: GamerCard.Numbers, val vibe: GamerCard.Vibe, val pet: Repo.PetState?, val year: Int,
)

/** Reads everything the card shows. Off the main thread only. */
internal fun loadGamerCard(repo: Repo, today: LocalDate = LocalDate.now()): CardData {
    val db = repo.db
    val games = repo.games.value
    val zone = ZoneId.systemDefault()
    val story = runCatching { loadYearStory(repo, today.year, today, zone) }.getOrNull()
    val ach = repo.achSummary()
    val pool = games.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS }
    val dna = Dna.of(games, ach.perfect)
    val numbers = GamerCard.Numbers(
        year = today.year,
        minutesYear = story?.minutes ?: 0,
        finished = games.count { it.status == "Finished" },
        rarest = repo.rarestOwned(1).firstOrNull()?.let { GamerCard.Rare(it.game.name, it.ach.name, it.ach.pct) },
        trophies = repo.progress.earnedBadges().size,
        achievements = ach.got,
        perfect = ach.perfect,
        played = pool.count { it.playtime > 0 },
        owned = pool.size,
        playDays = story?.playDays ?: 0,
        sessions = db.long("SELECT COUNT(*) FROM sessions").toInt(),
        cards = db.long("SELECT COUNT(*) FROM cards").toInt(),
        topGenre = dna.axes.firstOrNull()?.first?.let { Insights.shortGroup(it) },
    )
    // When you usually play: this year's sessions first, else the hours your games were last played and sessions began.
    val time = story?.timeOfDay ?: run {
        fun hour(at: Long) = Instant.ofEpochSecond(at).atZone(zone).hour
        val hours = db.query("SELECT started_at FROM sessions ORDER BY started_at DESC LIMIT 200") { hour(it.getLong(0)) } +
            games.filter { it.lastPlayed > 0 }.sortedByDescending { it.lastPlayed }.take(60).map { hour(it.lastPlayed) }
        GamerCard.usualTime(hours)
    }
    val vibe = GamerCard.vibe(dna.tags.map { it.first }, time, dna.archetype.name.takeIf { pool.any { it.playtime > 0 } })
    val pet = if (db.bool("pet_hidden")) null else runCatching { repo.pet(today) }.getOrNull()
    return CardData(repo.persona, repo.avatar, repo.progress.level(), GamerCard.Settings.from(db.getJson(GamerCard.KEY)), numbers, vibe, pet, today.year)
}

// ------------------------------------------------------------------ the screen

@Composable
fun GamerCardScreen(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val games by repo.games.collectAsState()
    val loaded by rememberIO(version to games.size, null as CardData?) { loadGamerCard(repo) }
    // Your choices live here while you edit (the card follows at once); each change is saved in the background.
    var settings by remember { mutableStateOf<GamerCard.Settings?>(null) }
    LaunchedEffect(loaded) { if (settings == null) loaded?.let { settings = it.settings } }
    var editing by rememberSaveable { mutableStateOf(false) }
    BackHandler(editing) { editing = false }
    val layer = rememberGraphicsLayer()
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, if (editing) "✏️ Edit your card" else feature("card").title, onBack = { if (editing) editing = false else state.pop() }) {
            if (!editing && settings != null) IconButton({ editing = true }) { Icon(Icons.Rounded.Edit, "Edit card", tint = TextMain) }
        }
        val d = loaded
        val s = settings
        if (d == null || s == null) {
            // Room for the card while it's read, so nothing jumps when it arrives.
            Box(Modifier.padding(horizontal = 24.dp, vertical = 8.dp).fillMaxWidth().aspectRatio(CARD_RATIO).clip(RoundedCornerShape(26.dp))
                .background(LocalPalette.current.card.copy(alpha = 0.6f)))
            return@Column
        }
        val top = remember(s.games, games) { GamerCard.topGames(games, s.games) }
        val save: (GamerCard.Settings) -> Unit = { n ->
            val clean = n.normalized()
            settings = clean
            state.scope.launch(Dispatchers.IO) { repo.db.setJson(GamerCard.KEY, clean.toJson()) }
        }
        if (editing) CardEditor(state, d, s, top, games, save) { editing = false }
        else CardProfile(state, d, s, top, layer, save) { editing = true }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardProfile(state: AppState, d: CardData, s: GamerCard.Settings, top: List<GameView>, layer: GraphicsLayer,
                        save: (GamerCard.Settings) -> Unit, onEdit: () -> Unit) {
    val p = LocalPalette.current
    val sig = signature(s)
    val shown = remember(s.stats, d.numbers) { GamerCard.shown(s.stats, d.numbers) }
    val graphics = LocalGraphicsContext.current
    val density = LocalDensity.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // The card, gently swinging into place the first time it's shown.
        val calm = LocalCalm.current
        val enter = remember { Animatable(if (calm) 1f else 0f) }
        LaunchedEffect(Unit) { enter.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
        GamerCardView(d, s, top, shown, sig,
            Modifier.padding(horizontal = 8.dp).fillMaxWidth().graphicsLayer {
                val e = enter.value
                alpha = 0.3f + 0.7f * e; rotationY = (1f - e) * -28f; scaleX = 0.92f + 0.08f * e; scaleY = scaleX
                cameraDistance = 14f * density.density
            },
            shareLayer = layer, live = true)
        // Style, right under the card: the quickest change there is.
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GamerCard.Style.entries.forEach { st -> StyleChip(st, st == s.style, sig, Modifier.weight(1f).fillMaxHeight()) { save(s.copy(style = st)) } }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Share", Modifier.weight(1f).fillMaxHeight(), icon = Icons.Rounded.Share) {
                shareGamerCard(state, layer, graphics, density, sig, profileText(d, s, top, shown))
            }
            SoftButton("Copy text", Modifier.weight(1f).fillMaxHeight()) {
                runCatching {
                    state.context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("Gamer card", profileText(d, s, top, shown)))
                }
                state.toast("📋 Copied your profile text")
            }
        }
        SoftButton("✏️ Edit card", Modifier.fillMaxWidth(), onClick = onEdit)

        Glass {
            Text("Your vibe", color = Muted, style = MaterialTheme.typography.labelLarge)
            Text(d.vibe.line, color = TextMain, style = MaterialTheme.typography.headlineSmall)
            d.vibe.why.forEach { Text("· $it", color = Muted, style = MaterialTheme.typography.bodySmall) }
            Text("See your DNA ›", color = p.accent2, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).pressable { state.push(Screen.Dna) }.padding(vertical = 4.dp))
        }
        Glass {
            SectionTitle("Everything on your profile")
            GamerCard.Stat.entries.forEach { st ->
                val v = GamerCard.show(st, d.numbers) ?: return@forEach
                val on = st.id in s.stats
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(st.emoji, fontSize = 18.sp)
                    Column(Modifier.weight(1f)) {
                        Text(st.title, color = TextMain, style = MaterialTheme.typography.bodyMedium)
                        v.detail?.let { Text(it, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    Text(v.value, color = if (on) Gold else TextMain, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
            }
            Text("Gold ones are on your card. Choose up to ${GamerCard.MAX_STATS} in the editor.", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        if (top.isNotEmpty()) Glass {
            SectionTitle("Your top three")
            top.forEach { g ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable { state.push(Screen.Game(g.appid)) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Cover(g.appid, g.name, Modifier.width(40.dp).aspectRatio(2f / 3f), radius = 6.dp)
                    Column(Modifier.weight(1f)) {
                        Text(g.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (g.playtime > 0) Logic.fmtHours(g.playtime) else "Not played yet", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

private fun profileText(d: CardData, s: GamerCard.Settings, top: List<GameView>, shown: List<GamerCard.Shown>) =
    GamerCard.profileText(d.name, d.level, d.vibe.line, s.motto, shown, top.map { it.name })

@Composable
private fun StyleChip(st: GamerCard.Style, selected: Boolean, sig: Color, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val look = remember(st, sig) { Look.of(st, sig) }
    Row(modifier.clip(RoundedCornerShape(20.dp)).background(if (selected) p.accent.copy(alpha = 0.3f) else p.card.copy(alpha = 0.8f))
        .border(1.dp, if (selected) p.accent else p.line.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
        .semantics { this.selected = selected; role = androidx.compose.ui.semantics.Role.Tab }
        .pressable(onClick).padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        Box(Modifier.size(18.dp).clip(CircleShape).background(look.bg).border(1.dp, look.ink.copy(alpha = 0.3f), CircleShape))
        FitText(st.label, color = if (selected) TextMain else Muted, style = MaterialTheme.typography.labelMedium, minScale = 0.6f)
    }
}

/** The signature colour: the one you chose, or your theme's accent. */
@Composable
private fun signature(s: GamerCard.Settings): Color = if (s.color != 0L) Color(s.color.toInt()) else LocalBasePalette.current.accent

// ------------------------------------------------------------------ the card

/** Each style's materials: background, ink, accent and the frame's foil. */
@Immutable
private class Look(
    val bg: Brush, val ink: Color, val muted: Color, val accent: Color, val seal: Color, val sealInk: Color,
    val frame: List<Color>, val glow: Color, val paper: Boolean, val stars: Boolean,
) {
    companion object {
        fun of(style: GamerCard.Style, sig: Color): Look = when (style) {
            GamerCard.Style.Holo -> Look(
                Brush.verticalGradient(listOf(lerp(sig, Color.Black, 0.35f), lerp(sig, Color(0xFF07060F), 0.78f), Color(0xFF07060F))),
                Color.White, Color.White.copy(alpha = 0.7f), lerp(sig, Color.White, 0.45f), Color(0xFFF6D57A), Color(0xFF3A2A06),
                listOf(Color(0xFFFFFFFF), lerp(sig, Color.White, 0.3f), Color(0xFF7CF7E4), Color(0xFFFFB3F0), Color(0xFFFFFFFF)), sig, paper = false, stars = false)
            GamerCard.Style.Midnight -> Look(
                Brush.verticalGradient(listOf(Color(0xFF0C1330), Color(0xFF070A18), Color(0xFF04050C))),
                Color(0xFFF6F1E4), Color(0xFFF6F1E4).copy(alpha = 0.62f), Color(0xFFE9C46A), Color(0xFFE9C46A), Color(0xFF2B1D04),
                listOf(Color(0xFFFBE7A6), Color(0xFFB8862F), Color(0xFFFFF4CF), Color(0xFF9A6B1E), Color(0xFFFBE7A6)), sig.copy(alpha = 0.55f), paper = false, stars = true)
            GamerCard.Style.Paper -> Look(
                Brush.verticalGradient(listOf(Color(0xFFF8F2E4), Color(0xFFF1E7D2), Color(0xFFE9DCC2))),
                Color(0xFF2A2118), Color(0xFF2A2118).copy(alpha = 0.62f), lerp(sig, Color(0xFF1C140C), 0.38f), lerp(sig, Color(0xFF1C140C), 0.2f), Color(0xFFFFFBF2),
                listOf(Color(0xFFCDBB95), Color(0xFFE8DCC0), Color(0xFFB9A57B)), sig.copy(alpha = 0.35f), paper = true, stars = false)
        }
    }
}

/**
 * The card itself. [live]: it shimmers with the phone's tilt (a preview in the editor does too). [shareLayer]: what's
 * drawn is also recorded there, ready to be saved as a picture.
 */
@Composable
private fun GamerCardView(d: CardData, s: GamerCard.Settings, top: List<GameView>, shown: List<GamerCard.Shown>, sig: Color,
                          modifier: Modifier, shareLayer: GraphicsLayer? = null, live: Boolean = true) {
    val look = remember(s.style, sig) { Look.of(s.style, sig) }
    val motion = rememberCardMotion(live, s.style == GamerCard.Style.Holo)
    val outer = LocalDensity.current
    BoxWithConstraints(modifier.aspectRatio(CARD_RATIO)
        .graphicsLayer {
            // The card leans a little with the phone, like holding a real one. Read here, so only the layer moves.
            val t = motion.tilt.value
            rotationY = t.x * 5f; rotationX = -t.y * 4f; cameraDistance = 16f * outer.density
        }
        .shadow(20.dp, RoundedCornerShape(26.dp), ambientColor = look.glow, spotColor = look.glow)
        .then(if (shareLayer != null) Modifier.recordInto(shareLayer) else Modifier)) {
        // Laid out at the design width and scaled to fit; text grows with large system text, but only so far (it's a picture).
        val k = maxWidth / DESIGN_W
        val inner = Density(outer.density * k, outer.fontScale.coerceIn(0.85f, 1.15f))
        CompositionLocalProvider(LocalDensity provides inner) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)).background(look.bg).cardSurface(look, sig, motion)
                .semantics(mergeDescendants = true) { contentDescription = "Gamer card: ${d.name.ifBlank { "Player" }}, level ${d.level.level}, ${d.vibe.line}" }) {
                CardFace(d, s, top, shown, look)
            }
        }
    }
}

@Composable
private fun CardFace(d: CardData, s: GamerCard.Settings, top: List<GameView>, shown: List<GamerCard.Shown>, look: Look) {
    val label = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Black, fontSize = 9.sp, letterSpacing = 2.2.sp)
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp)) {
        // Masthead.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("GAME LIBRARY", style = label, color = look.accent, maxLines = 1)
            Spacer(Modifier.weight(1f))
            Text("PLAYER CARD · ${d.year}", style = label, color = look.muted, maxLines = 1)
        }
        Spacer(Modifier.height(6.dp))
        // Your three games, fanned like a hand of cards, with the level seal in the corner.
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Fan(top, look, Modifier.fillMaxSize())
            LevelSeal(d.level.level, look, Modifier.align(Alignment.TopEnd).padding(top = 2.dp))
        }
        Spacer(Modifier.height(10.dp))
        // Who you are.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CardAvatar(d.avatar, d.name, d.level.frac, look)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                FitText(d.name.ifBlank { "Player" }, style = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Black, fontSize = 23.sp, lineHeight = 27.sp),
                    color = look.ink, minScale = 0.6f)
                FitText("Level\u00A0${d.level.level} · ${d.level.title}", color = look.accent, minScale = 0.75f,
                    style = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 15.sp))
                FitText(d.vibe.line, color = look.muted, minScale = 0.8f, maxLines = 2,
                    style = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Medium, fontStyle = FontStyle.Italic, fontSize = 12.sp, lineHeight = 15.sp))
            }
            d.pet?.let { pet ->
                PetCreature(pet.stage, pet.hue, pet.mood, pet.level, Modifier.size(54.dp), hat = pet.hat, form = pet.form)
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, look.ink.copy(alpha = 0.28f), Color.Transparent))))
        Spacer(Modifier.height(8.dp))
        // Your stats, two by two.
        shown.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { st -> StatCell(st, look, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (s.motto.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text("“${s.motto.trim()}”", color = look.ink, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
                style = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, fontSize = 13.sp, lineHeight = 17.sp))
        }
        Spacer(Modifier.height(8.dp))
        // The passport's machine-readable line.
        Text(GamerCard.machineLine(d.name, d.level.level, d.year), color = look.muted.copy(alpha = look.muted.alpha * 0.75f), maxLines = 1, softWrap = false,
            overflow = TextOverflow.Clip, style = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 8.5.sp, letterSpacing = 1.3.sp))
    }
}

@Composable
private fun StatCell(st: GamerCard.Shown, look: Look, modifier: Modifier) {
    Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(2.5.dp).fillMaxHeight().clip(CircleShape).background(look.accent.copy(alpha = 0.8f)))
        Column {
            FitText(st.value, style = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Black, fontSize = 19.sp, lineHeight = 22.sp), color = look.ink, minScale = 0.55f)
            Text(st.label, color = look.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 12.sp))
            st.detail?.let {
                Text(it, color = look.muted.copy(alpha = look.muted.alpha * 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Medium, fontSize = 9.sp, lineHeight = 11.sp))
            }
        }
    }
}

/** Three covers fanned out: second and third behind, your number one in front. */
@Composable
private fun Fan(top: List<GameView>, look: Look, modifier: Modifier) {
    BoxWithConstraints(modifier.drawBehind {
        // A soft pool of the signature colour behind the hand.
        drawCircle(Brush.radialGradient(listOf(look.glow.copy(alpha = look.glow.alpha * 0.7f), Color.Transparent),
            center = Offset(size.width / 2, size.height * 0.55f), radius = size.width * 0.5f), size.width * 0.5f, Offset(size.width / 2, size.height * 0.55f))
    }, contentAlignment = Alignment.Center) {
        val h = minOf(maxHeight * 0.9f, maxWidth * 0.42f * 1.5f)
        val w = h * (2f / 3f)
        val slots = listOf(1 to -1f, 2 to 1f, 0 to 0f)   // (which game, which side): drawn back to front
        slots.forEach { (i, side) ->
            val g = top.getOrNull(i)
            val shape = RoundedCornerShape(10.dp)
            Box(Modifier.zIndex(if (side == 0f) 1f else 0f).size(w, h).graphicsLayer {
                translationX = side * w.toPx() * 0.62f; translationY = if (side == 0f) 0f else h.toPx() * 0.06f
                rotationZ = side * 11f
            }.shadow(if (side == 0f) 14.dp else 8.dp, shape).clip(shape).border(1.5.dp, look.ink.copy(alpha = if (look.paper) 0.25f else 0.35f), shape)) {
                if (g != null) Cover(g.appid, g.name, Modifier.fillMaxSize(), radius = 10.dp)
                else Box(Modifier.fillMaxSize().background(look.ink.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) { Text("?", color = look.muted, fontSize = 28.sp) }
            }
        }
    }
}

/** A round seal with your level: a gold coin, or an inked stamp on the paper card. */
@Composable
private fun LevelSeal(level: Int, look: Look, modifier: Modifier) {
    val stamp = look.paper
    Box(modifier.size(48.dp).graphicsLayer { rotationZ = if (stamp) -14f else 0f }.drawBehind {
        val r = size.minDimension / 2
        if (stamp) {
            drawCircle(look.seal.copy(alpha = 0.75f), r - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
            drawCircle(look.seal.copy(alpha = 0.55f), r - 5.dp.toPx(), style = Stroke(0.8.dp.toPx()))
        } else {
            drawCircle(Brush.linearGradient(listOf(Color(0xFFFFF1C1), look.seal, Color(0xFFB07F22)), Offset.Zero, Offset(size.width, size.height)), r)
            drawCircle(Color.White.copy(alpha = 0.55f), r - 3.dp.toPx(), style = Stroke(0.8.dp.toPx()))
        }
    }, contentAlignment = Alignment.Center) {
        val ink = if (stamp) look.seal.copy(alpha = 0.85f) else look.sealInk
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("LV", color = ink, style = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Black, fontSize = 7.sp, lineHeight = 8.sp, letterSpacing = 1.sp))
            Text("$level", color = ink, style = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Black, fontSize = 17.sp, lineHeight = 18.sp))
        }
    }
}

/** Your Steam picture in a ring of this level's XP; a styled initial when there's no picture. */
@Composable
private fun CardAvatar(url: String, name: String, frac: Float, look: Look) {
    val ring = look.seal
    Box(Modifier.size(60.dp).drawBehind {
        val w = 2.5.dp.toPx()
        drawCircle(look.ink.copy(alpha = 0.16f), size.minDimension / 2 - w / 2, style = Stroke(w))
        drawArc(ring, -90f, 360f * frac.coerceIn(0.03f, 1f), false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
    }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(50.dp).clip(CircleShape).background(Brush.linearGradient(listOf(look.accent, lerp(look.accent, Color.Black, 0.45f)))),
            contentAlignment = Alignment.Center) {
            Text(name.trim().firstOrNull()?.uppercase() ?: "🎮", color = Color.White,
                style = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Black, fontSize = 22.sp))
            if (url.isNotEmpty()) coil3.compose.AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

// ------------------------------------------------------------------ foil and tilt

/** Tilt (x/y in -1..1) and a slow clock for the glitter, read only while drawing. */
@Stable
private class CardMotion(val tilt: State<Offset>, val time: FloatState)

/** How the card rests when nothing moves it (Calm visuals): a flattering, still angle. */
private val REST = Offset(0.22f, -0.12f)

/**
 * The phone's tilt, from the accelerometer at a low rate, only while the card is on screen and the app is open. No
 * sensor: a slow drift instead. Calm visuals: perfectly still. [glitter]: the clock keeps ticking (slowly) for sparkles.
 */
@Composable
private fun rememberCardMotion(live: Boolean, glitter: Boolean): CardMotion {
    val calm = LocalCalm.current || !live
    val ctx = LocalContext.current
    val tilt = remember { mutableStateOf(REST) }
    val time = remember { mutableFloatStateOf(0f) }
    var sensing by remember { mutableStateOf(false) }
    DisposableEffect(calm) {
        if (calm) { tilt.value = REST; sensing = false; return@DisposableEffect onDispose { } }
        val sm = ctx.getSystemService(android.content.Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sm == null || sensor == null) { sensing = false; return@DisposableEffect onDispose { } }
        sensing = true
        var base: Offset? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val raw = Offset((-e.values[0] / 9.81f).coerceIn(-1f, 1f), (e.values[1] / 9.81f).coerceIn(-1f, 1f))
                // Relative to how you first held the phone, drifting slowly towards your grip.
                val b = base ?: raw.also { base = it }
                val rel = Offset(((raw.x - b.x) * 2.4f).coerceIn(-1f, 1f), ((raw.y - b.y) * 2.4f).coerceIn(-1f, 1f)) + REST
                val old = tilt.value
                val next = Offset(old.x + (rel.x - old.x) * 0.3f, old.y + (rel.y - old.y) * 0.3f)
                if (kotlin.math.abs(next.x - old.x) > 0.008f || kotlin.math.abs(next.y - old.y) > 0.008f) tilt.value = next
                base = Offset(b.x + (raw.x - b.x) * 0.006f, b.y + (raw.y - b.y) * 0.006f)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        val owner = (ctx as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_START) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_STOP) sm.unregisterListener(listener)
        }
        // Adding the observer replays ON_START when the app is already open.
        if (owner != null) owner.addObserver(obs) else sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { owner?.removeObserver(obs); sm.unregisterListener(listener) }
    }
    LaunchedEffect(calm, sensing, glitter) {
        if (calm || (sensing && !glitter)) return@LaunchedEffect
        // ~20 updates a second is plenty for a slow shimmer; frame-clock based, so it pauses when nothing is drawn.
        var last = -1000L
        val t0 = withInfiniteAnimationFrameMillis { it }
        while (true) withInfiniteAnimationFrameMillis { now ->
            if (now - last >= 50) {
                last = now
                val t = (now - t0) / 1000f
                time.floatValue = t
                if (!sensing) tilt.value = Offset(sin(t * 0.33f) * 0.5f, cos(t * 0.26f) * 0.32f)
            }
        }
    }
    return remember { CardMotion(tilt, time) }
}

@androidx.annotation.RequiresApi(33)
private class FoilShaders {
    val holo = android.graphics.RuntimeShader(HOLO_SRC)
    val glare = android.graphics.RuntimeShader(GLARE_SRC)
}

private val foilShaders: Any? by lazy { if (Build.VERSION.SDK_INT >= 33) runCatching { FoilShaders() }.getOrNull() else null }

private val RAINBOW = listOf(Color(0x00FFFFFF), Color(0x55FF6BD5), Color(0x5570E1FF), Color(0x55FFF27A), Color(0x557CFFB2), Color(0x55B79CFF), Color(0x00FFFFFF))

/**
 * The card's surface over its content: paper grain or stars, the foil (rainbow on Holo, a gold sheen on Midnight, a soft
 * light on Paper) that follows the tilt, and the printed frame. Motion is only read while drawing.
 */
private fun Modifier.cardSurface(look: Look, sig: Color, motion: CardMotion): Modifier = this.drawWithCache {
    val w = size.width; val h = size.height
    val radius = 26.dp.toPx()
    // Grain or stars: fixed dots, worked out once per size.
    val rnd = kotlin.random.Random(7)
    val dots = if (look.paper || look.stars) List(if (look.paper) 900 else 110) { Offset(rnd.nextFloat() * w, rnd.nextFloat() * h) to rnd.nextFloat() } else emptyList()
    val dotColor = if (look.paper) Color(0xFF5B4A30) else Color.White
    val glowTop = Brush.radialGradient(listOf(look.glow.copy(alpha = look.glow.alpha * 0.55f), Color.Transparent), Offset(w * 0.5f, h * 0.22f), w * 0.8f)
    val frame = Brush.linearGradient(look.frame, Offset.Zero, Offset(w, h))
    val inset = 7.dp.toPx()
    val holoCalm = Brush.verticalGradient(0.5f to Color.Transparent, 0.68f to Color(0x9907060F), 1f to Color(0xB307060F), startY = 0f, endY = h)
    onDrawWithContent {
        drawRect(glowTop)
        dots.forEach { (o, r) ->
            if (look.paper) drawCircle(dotColor.copy(alpha = 0.05f + r * 0.06f), 0.45.dp.toPx() + r * 0.5.dp.toPx(), o)
            else drawCircle(dotColor.copy(alpha = 0.15f + r * 0.45f), 0.4.dp.toPx() + r * 0.7.dp.toPx(), o)
        }
        val t = motion.tilt.value
        val hw = drawContext.canvas.nativeCanvas.isHardwareAccelerated
        val sh = if (hw && Build.VERSION.SDK_INT >= 33) foilShaders as? FoilShaders else null
        val c = (0.5f + t.x * 0.9f) * w   // where the light band crosses the card
        // Under the content: the card's material shimmers, while names and numbers stay crisp on top of it.
        when {
            !look.paper && !look.stars -> {   // Holo: rainbow foil with glitter
                if (sh != null && Build.VERSION.SDK_INT >= 33) {
                    sh.holo.setFloatUniform("size", w, h)
                    sh.holo.setFloatUniform("tilt", t.x, t.y)
                    sh.holo.setFloatUniform("time", motion.time.floatValue)
                    sh.holo.setFloatUniform("strength", 0.75f)
                    drawRect(ShaderBrush(sh.holo), blendMode = BlendMode.Plus)
                } else {
                    val x = (t.x * 0.6f + 0.2f) * w
                    drawRect(Brush.linearGradient(RAINBOW, Offset(x - w, -h * 0.2f), Offset(x + w * 0.6f, h)), blendMode = BlendMode.Screen)
                }
                // The foil is brightest in the art window and calmer behind your name and stats, so they read at a glance.
                drawRect(holoCalm)
            }
            look.stars -> {   // Midnight: a gold sheen sweeping across the night
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color(0x33E9C46A), Color(0x40FFF6D8), Color(0x33E9C46A), Color.Transparent),
                    Offset(c - w * 0.55f, h * (0.1f + t.y * 0.3f)), Offset(c + w * 0.55f, h * (0.9f - t.y * 0.3f))), blendMode = BlendMode.Screen)
            }
            else -> {   // Paper: a faint security-foil tint, like a passport page
                drawRect(Brush.linearGradient(RAINBOW.map { it.copy(alpha = it.alpha * 0.3f) }, Offset(c - w, 0f), Offset(c + w, h)), blendMode = BlendMode.Multiply)
            }
        }
        drawContent()
        // Over everything: a soft gloss that follows the light, as on a laminated card.
        if (sh != null && Build.VERSION.SDK_INT >= 33) {
            sh.glare.setFloatUniform("size", w, h); sh.glare.setFloatUniform("tilt", t.x, t.y)
            drawRect(ShaderBrush(sh.glare), blendMode = BlendMode.Plus, alpha = if (look.paper) 0.6f else 1f)
        } else {
            drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = if (look.paper) 0.16f else 0.12f), Color.Transparent),
                Offset(w * (0.5f - t.x * 0.6f), h * (0.3f - t.y * 0.6f)), w * 0.7f))
        }
        drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = if (look.paper) 0.22f else 0.07f), Color.Transparent),
            Offset(c - w * 0.4f, 0f), Offset(c + w * 0.4f, h)))
        // The printed frame: a hairline inside the edge, and the foil edge itself.
        drawRoundRect(look.ink.copy(alpha = if (look.paper) 0.22f else 0.18f), Offset(inset, inset), Size(w - inset * 2, h - inset * 2),
            CornerRadius(radius - inset), style = Stroke(0.8.dp.toPx()))
        drawRoundRect(frame, Offset.Zero, size, CornerRadius(radius), style = Stroke(2.5.dp.toPx()), alpha = if (look.paper) 0.9f else 0.75f)
    }
}

// ------------------------------------------------------------------ share

/**
 * Saves the card as a crisp 1080 × 1500 PNG (redrawn at that size from the recording, not stretched) on a backdrop of
 * its signature colour, and opens Android's share sheet. Nothing is uploaded by the app.
 */
private fun shareGamerCard(state: AppState, layer: GraphicsLayer, graphics: androidx.compose.ui.graphics.GraphicsContext, density: Density,
                           sig: Color, text: String) {
    state.scope.launch {
        // Drawn now, while the card is still on screen (the recording goes away with it).
        val bmp: android.graphics.Bitmap? = runCatching {
            val src = layer.size
            if (src.width <= 0 || src.height <= 0) return@runCatching null
            val big = graphics.createGraphicsLayer()
            try {
                big.record(density, LayoutDirection.Ltr, IntSize(PNG_W, PNG_H)) {
                    drawRect(Brush.verticalGradient(listOf(lerp(sig, Color(0xFF07060F), 0.7f), Color(0xFF07060F))))
                    drawCircle(Brush.radialGradient(listOf(sig.copy(alpha = 0.5f), Color.Transparent), Offset(PNG_W / 2f, PNG_H * 0.45f), PNG_W * 0.8f),
                        PNG_W * 0.8f, Offset(PNG_W / 2f, PNG_H * 0.45f))
                    val k = minOf(PNG_W * 0.88f / src.width, PNG_H * 0.88f / src.height)
                    translate((PNG_W - src.width * k) / 2f, (PNG_H - src.height * k) / 2f) {
                        scale(k, k, pivot = Offset.Zero) { drawLayer(layer) }
                    }
                }
                big.toImageBitmap().asAndroidBitmap()
            } finally { graphics.releaseGraphicsLayer(big) }
        }.getOrNull()
        val uri: android.net.Uri? = bmp?.let { b ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val dir = java.io.File(state.context.cacheDir, "share").apply { mkdirs() }
                    val f = java.io.File(dir, "gamer-card.png")
                    f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    androidx.core.content.FileProvider.getUriForFile(state.context, state.context.packageName + ".files", f)
                }.getOrNull()
            }
        }
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).putExtra(android.content.Intent.EXTRA_TEXT, text)
        if (uri != null) send.setType("image/png").putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        else send.setType("text/plain")
        state.context.startActivity(android.content.Intent.createChooser(send, "Share your gamer card").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

// ------------------------------------------------------------------ editor

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardEditor(state: AppState, d: CardData, s: GamerCard.Settings, top: List<GameView>, games: List<GameView>,
                       save: (GamerCard.Settings) -> Unit, onDone: () -> Unit) {
    val p = LocalPalette.current
    val sig = signature(s)
    val shown = remember(s.stats, d.numbers) { GamerCard.shown(s.stats, d.numbers) }
    var picking by remember { mutableStateOf<Int?>(null) }
    var artBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // A live preview: every change shows at once.
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GamerCardView(d, s, top, shown, sig, Modifier.fillMaxWidth(0.62f))
        }
        Glass {
            SectionTitle("Card style")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GamerCard.Style.entries.forEach { st ->
                    val look = remember(st, sig) { Look.of(st, sig) }
                    val on = st == s.style
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (on) p.accent.copy(alpha = 0.25f) else Color.Transparent)
                        .border(1.5.dp, if (on) p.accent else p.line.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .semantics { selected = on }.pressable { save(s.copy(style = st)) }.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.fillMaxWidth(0.7f).aspectRatio(CARD_RATIO).clip(RoundedCornerShape(6.dp)).background(look.bg)
                            .border(1.5.dp, Brush.linearGradient(look.frame), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                            Text(st.emoji, fontSize = 16.sp)
                        }
                        FitText(st.label, color = if (on) TextMain else Muted, style = MaterialTheme.typography.labelMedium, minScale = 0.7f)
                    }
                }
            }
        }
        Glass {
            SectionTitle("Signature colour")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Swatch(LocalBasePalette.current.accent, "Your theme", s.color == 0L, locked = false) { save(s.copy(color = 0L, colorFrom = "")) }
                THEMES.forEach { t ->
                    val locked = t.month == 0 && d.level.level < t.level
                    val argb = t.accent.toArgb().toLong() and 0xFFFFFFFFL
                    Swatch(t.accent, t.name, s.colorFrom == "theme:${t.name}", locked) {
                        if (locked) state.toast("🔒 ${t.name} unlocks at level ${t.level}")
                        else save(s.copy(color = argb, colorFrom = "theme:${t.name}"))
                    }
                }
            }
            top.firstOrNull()?.let { fav ->
                val on = s.colorFrom == "art:${fav.appid}"
                Row(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.accent.copy(alpha = 0.25f) else TextMain.copy(alpha = 0.06f))
                    .pressable {
                        if (artBusy) return@pressable
                        artBusy = true
                        scope.launch {
                            val c = ArtTheme.cached(fav.appid) ?: ArtTheme.extract(state.context, fav.appid) ?: ArtTheme.fallback(fav)
                            artBusy = false
                            save(s.copy(color = c.accent.toLong() and 0xFFFFFFFFL, colorFrom = "art:${fav.appid}"))
                        }
                    }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Cover(fav.appid, fav.name, Modifier.width(26.dp).aspectRatio(2f / 3f), radius = 4.dp)
                    Text(if (artBusy) "Reading ${fav.name}'s art…" else "🎨 From ${fav.name}'s art", color = TextMain, style = MaterialTheme.typography.labelLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
            }
        }
        Glass {
            SectionTitle("Your three games") {
                if (s.games.isNotEmpty()) Text("Most played", color = p.accent2, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).pressable { save(s.copy(games = emptyList())) }.padding(6.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(GamerCard.GAMES) { i ->
                    val g = top.getOrNull(i)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).pressable { picking = i }.semantics(mergeDescendants = true) {
                        contentDescription = "Game ${i + 1}: ${g?.name ?: "empty"}. Change"
                    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (g != null) Cover(g.appid, g.name, Modifier.fillMaxWidth().aspectRatio(2f / 3f), radius = 10.dp)
                        else Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(TextMain.copy(alpha = 0.06f)))
                        Text(if (i == 0) "№1 · front" else "№${i + 1}", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
            Text("Tap one to choose another game.", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        Glass {
            SectionTitle("Stats on the card") { Text("${s.stats.size}/${GamerCard.MAX_STATS}", color = Gold, style = MaterialTheme.typography.labelLarge) }
            GamerCard.Stat.entries.forEach { st ->
                val on = st.id in s.stats
                val v = GamerCard.show(st, d.numbers)
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                    .semantics(mergeDescendants = true) { selected = on }
                    .pressable {
                        val next = GamerCard.toggleStat(s.stats, st.id)
                        if (next == s.stats && !on) state.toast("Up to ${GamerCard.MAX_STATS} stats: untick one first")
                        else save(s.copy(stats = next))
                    }.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) p.accent else Color.Transparent)
                        .border(1.5.dp, if (on) p.accent else p.line, CircleShape), contentAlignment = Alignment.Center) {
                        if (on) Text("✓", color = Color.White, fontSize = 12.sp)
                    }
                    Text("${st.emoji} ${st.title}", color = TextMain, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(v?.value ?: "—", color = Muted, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        Glass {
            SectionTitle("Motto")
            OutlinedTextField(s.motto, { save(s.copy(motto = GamerCard.cleanMotto(it))) }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("A few words for your card", color = Muted) },
                supportingText = { Text("${s.motto.codePointCount(0, s.motto.length)}/${GamerCard.MOTTO_MAX}", color = Muted) },
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain))
        }
        PrimaryButton("Done", Modifier.fillMaxWidth(), onClick = onDone)
    }
    picking?.let { slot ->
        GamePicker(games, top.getOrNull(slot)?.appid, onDismiss = { picking = null }) { appid ->
            picking = null
            val ids = top.map { it.appid }.toMutableList()
            while (ids.size <= slot) ids += 0
            val was = ids.indexOf(appid)
            if (was >= 0) { ids[was] = ids[slot] } // already on the card: the two swap places
            ids[slot] = appid
            save(s.copy(games = ids.filter { it != 0 }))
        }
    }
}

@Composable
private fun Swatch(c: Color, name: String, selected: Boolean, locked: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(CircleShape).background(Brush.linearGradient(listOf(lerp(c, Color.White, 0.25f), c, lerp(c, Color.Black, 0.3f))))
        .then(if (selected) Modifier.border(3.dp, TextMain, CircleShape) else Modifier.border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape))
        .semantics { contentDescription = name + if (locked) ", locked" else ""; this.selected = selected }
        .pressable(onClick), contentAlignment = Alignment.Center) {
        when {
            locked -> Text("🔒", fontSize = 13.sp)
            selected -> Text("✓", color = Color.White, fontSize = 15.sp)
        }
    }
}

/** Choose a game for one of the three spots: your played games first, with a search box. */
@Composable
private fun GamePicker(games: List<GameView>, current: Int?, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val p = LocalPalette.current
    var q by remember { mutableStateOf("") }
    val sorted = remember(games) {
        games.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS }.sortedWith(compareBy({ -it.playtime }, { it.name }))
    }
    val list = remember(sorted, q) { if (q.isBlank()) sorted.take(150) else sorted.filter { it.name.contains(q.trim(), ignoreCase = true) }.take(150) }
    AlertDialog(onDismiss, containerColor = p.surface,
        title = { Text("Choose a game", color = TextMain) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search your library", color = Muted) },
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(list, key = { it.appid }) { g ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (g.appid == current) p.accent.copy(alpha = 0.2f) else Color.Transparent)
                            .pressable { onPick(g.appid) }.padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Cover(g.appid, g.name, Modifier.width(30.dp).aspectRatio(2f / 3f), radius = 4.dp)
                            Column(Modifier.weight(1f)) {
                                Text(g.name, color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (g.playtime > 0) Logic.fmtHours(g.playtime) else "Not played yet", color = Muted, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Cancel", color = Muted) } })
}
