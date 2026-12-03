package com.emotionalleaves.gamelibrary.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.domain.ArtPalette
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** "Theme from a game": the app takes on the colours of one of your games' art. */
object ArtTheme {
    const val KEY = "art_theme"
    private const val SIDE = 48
    /** Each game's colours, read from its art once (kept for the last few hundred games opened, not every one). */
    private val cache: MutableMap<Int, ArtPalette.Colors> = java.util.Collections.synchronizedMap(object : LinkedHashMap<Int, ArtPalette.Colors>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ArtPalette.Colors>?) = size > 300
    })

    fun nameFor(game: String) = "From ${game.take(40)}"
    fun load(db: Db): ArtPalette.Saved? = ArtPalette.Saved.decode(db.str(KEY))
    fun cached(appid: Int): ArtPalette.Colors? = cache[appid]

    fun palette(name: String, c: ArtPalette.Colors) = Palette(name, 0, Color(c.accent), Color(c.accentDeep), Color(c.accent2),
        Color(c.bg), Color(c.surface), Color(c.card), Color(c.cardHi), Color(c.line))
    fun palette(s: ArtPalette.Saved) = palette(s.name, s.colors)

    /** Colours from the game's genre, for when its art isn't available (offline, or not loaded yet). */
    fun fallback(g: GameView): ArtPalette.Colors = ArtPalette.derive(IntArray(0), Genres.color(g.group).toInt())

    /** Reads the game's hero and header art (small copies) and builds a palette from them. Null if neither loads. */
    suspend fun extract(context: Context, appid: Int): ArtPalette.Colors? {
        cache[appid]?.let { return it }
        val parts = withTimeoutOrNull(9000) {
            coroutineScope {
                val hero = async { pixels(context, SteamUrls.hero(appid)) }
                val header = async { pixels(context, SteamUrls.header(appid)) }
                listOfNotNull(hero.await(), header.await())
            }
        }
        if (parts.isNullOrEmpty()) return null
        return withContext(Dispatchers.Default) { ArtPalette.derive(parts.reduce { a, b -> a + b }) }.also { cache[appid] = it }
    }

    private suspend fun pixels(context: Context, url: String): IntArray? = runCatching {
        val req = ImageRequest.Builder(context).data(url).allowHardware(false).size(160, 160).build()
        val img = (SingletonImageLoader.get(context).execute(req) as? SuccessResult)?.image ?: return null
        withContext(Dispatchers.Default) {
            val bmp = img.toBitmap()
            val small = android.graphics.Bitmap.createScaledBitmap(bmp, SIDE, SIDE, true)
            val out = IntArray(SIDE * SIDE)
            small.getPixels(out, 0, SIDE, 0, 0, SIDE, SIDE)
            if (small !== bmp) small.recycle()
            out
        }
    }.getOrNull()

    fun apply(state: AppState, appid: Int, game: String, c: ArtPalette.Colors) {
        val saved = ArtPalette.Saved(appid, nameFor(game), c)
        state.repo.db.set(KEY, saved.encode())
        state.artTheme = saved
        state.themeName = saved.name; state.repo.db.set("theme", saved.name)
        state.sfx.play("sparkle", 0.5f); state.confetti.burst(40)
        state.toast("🎨 Now in $game's colours. Switch back any time in Settings.")
    }

    fun forget(state: AppState) {
        val was = state.artTheme ?: return
        if (state.themeName == was.name) { state.themeName = THEMES[0].name; state.repo.db.set("theme", THEMES[0].name) }
        state.repo.db.remove(KEY); state.artTheme = null
        state.toast("Removed the ${was.name.removePrefix("From ")} theme. Any game page can make a new one.") {
            state.repo.db.set(KEY, was.encode()); state.artTheme = was
        }
    }
}

/** A live preview of the app in a game's colours, with a mini Today card, buttons, an XP bar and chips. */
@Composable
fun ArtThemePreview(state: AppState, g: GameView, onClose: () -> Unit) {
    val fallback = remember(g.appid) { ArtTheme.fallback(g) }
    var colors by remember(g.appid) { mutableStateOf(ArtTheme.cached(g.appid)) }
    var settled by remember(g.appid) { mutableStateOf(colors != null) }
    LaunchedEffect(g.appid) {
        if (colors == null) {
            // Show your current colours for a moment, then morph into the art's (or the genre's, if the art won't come).
            launch { delay(700); settled = true }
            ArtTheme.extract(state.context, g.appid)?.let { colors = it }
            settled = true
        }
    }
    val shown = colors ?: fallback
    val target = if (settled) ArtTheme.palette(ArtTheme.nameFor(g.name), shown) else state.palette
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        AppTheme(target, calm = state.calm, brightness = state.brightness) {
            val p = LocalPalette.current
            val shape = RoundedCornerShape(28.dp)
            Column(
                Modifier.fillMaxWidth().padding(14.dp).clip(shape).background(p.bg)
                    .drawBehind {
                        drawRect(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.32f), Color.Transparent), Offset(0f, 0f), size.maxDimension * 0.7f))
                        drawRect(Brush.radialGradient(listOf(p.accent2.copy(alpha = 0.2f), Color.Transparent), Offset(size.width, size.height), size.maxDimension * 0.6f))
                    }
                    .border(1.dp, p.line.copy(alpha = 0.7f), shape)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // The preview scrolls when the screen is short (or the text large); the two buttons always stay in view.
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("🎨 ${g.name}'s colours", style = MaterialTheme.typography.titleLarge, color = TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(when {
                    colors != null -> "Pulled from its Steam art, with text kept easy to read."
                    settled -> "Its art hasn't loaded yet, so these come from its genre. Try again online for the real thing."
                    else -> "Reading the colours in its art…"
                }, color = Muted, style = MaterialTheme.typography.bodySmall)
                // The palette itself, as a strip of paint chips.
                Row(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(11.dp)).border(1.dp, p.line.copy(alpha = 0.6f), RoundedCornerShape(11.dp))) {
                    listOf(p.accent2, p.accent, p.accentDeep, p.line, p.cardHi, p.card, p.bg).forEach { c -> Box(Modifier.weight(1f).fillMaxSize().background(c)) }
                }
                // A tiny Today card.
                Glass(glow = p.accent, padding = 0.dp) {
                    Box(Modifier.fillMaxWidth().aspectRatio(460f / 215f).background(Brush.linearGradient(listOf(p.accentDeep, p.cardHi)))) {
                        coil3.compose.AsyncImage(SteamUrls.header(g.appid), g.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, p.card.copy(alpha = 0.9f)))))
                    }
                    Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("TODAY'S PICK", color = p.accent2, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.5.sp)
                        Text(g.name, color = TextMain, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Half an hour would be lovely tonight.", color = Muted, style = MaterialTheme.typography.bodySmall)
                        PrimaryButton("Play for 30 minutes", Modifier.fillMaxWidth(), Icons.Rounded.PlayArrow) { }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Level 7", color = TextMain, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.weight(1f))
                    Text("620 / 1,000 XP", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                XpBar(0.62f, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Playing", true) { }
                    Chip("Backlog", false) { }
                    Chip("Cozy", true, p.accent2) { }
                }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Not now", Modifier.weight(1f)) { onClose() }
                    PrimaryButton("Use this theme", Modifier.weight(1.4f)) { ArtTheme.apply(state, g.appid, g.name, shown); onClose() }
                }
            }
        }
    }
}

/** Your game theme in Settings' theme row: its capsule art in a ring of its colours. Long-press to remove it. */
@Composable
fun ArtThemeSwatch(state: AppState) {
    val s = state.artTheme ?: return
    val on = state.themeName == s.name
    val a = Color(s.colors.accent); val b = Color(s.colors.accent2)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp).pressable(onLongClick = { ArtTheme.forget(state) }) {
        if (!on) { state.sfx.play("sparkle", 0.5f); state.confetti.burst(30) }
        state.themeName = s.name; state.repo.db.set("theme", s.name)
    }) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(Brush.sweepGradient(listOf(a, b, Color(s.colors.accentDeep), a)))
            .border(3.dp, if (on) TextMain else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
            coil3.compose.AsyncImage(SteamUrls.capsule(s.appid), s.name, Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(listOf(a, Color(s.colors.accentDeep)))), contentScale = ContentScale.Crop)
        }
        Text(s.name.removePrefix("From "), color = TextMain, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Your game", color = b, fontSize = 10.sp)
    }
}
