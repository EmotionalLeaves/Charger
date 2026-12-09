package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.domain.ArtPalette
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.ArtTheme
import com.emotionalleaves.gamelibrary.ui.Jakarta
import com.emotionalleaves.gamelibrary.ui.LocalBasePalette
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Mode

/*
 * The home screens' shared kit (Today and the Library): one type scale, one spacing rhythm, the poster and landscape
 * art with placeholders worth looking at, and the colour mood a game's art gives the page.
 */

/** The page's side margin on the home screens. */
internal val PAGE = 20.dp

/**
 * One type scale for the home screens (Plus Jakarta throughout): a tight, heavy display size for the one big line on
 * each screen, a title, a section heading and two quiet sizes. Sentence case everywhere; weight does the work.
 */
internal object HomeType {
    val display = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Black, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.6).sp)
    val title = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = (-0.3).sp)
    val section = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 23.sp, letterSpacing = (-0.2).sp)
    val body = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp)
    val meta = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.1.sp)
    val button = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp)
}

/**
 * The colour of a text link on the home screens ("Library", "More for today", "Ask something else"): the page's second
 * accent, pulled toward the text colour in Light mode, where a pale art accent on a pale page read at about 3:1.
 */
internal fun homeLink(p: com.emotionalleaves.gamelibrary.ui.Palette): Color = if (p.light) lerp(p.accent2, p.text, 0.45f) else p.accent2

/** A game's genre colour, the base of its placeholder art. */
internal fun tintOf(g: GameView): Color = Color(Genres.color(g.group))

/**
 * A placeholder poster that looks made on purpose: the genre's colour falling into night, the game's initial large and
 * faint in the corner, and its name set in the display face. Drawn once per size (text laid out in the draw cache).
 */
@Composable
internal fun PosterPlaceholder(name: String, tint: Color, modifier: Modifier = Modifier, big: Boolean = false, showTitle: Boolean = true) {
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val titleStyle = if (big) HomeType.title.copy(color = Color.White) else HomeType.meta.copy(color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, lineHeight = 16.sp)
    val initialStyle = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Black, color = Color.White.copy(alpha = 0.10f))
    Box(modifier.then(if (showTitle) Modifier.semantics { this.text = androidx.compose.ui.text.AnnotatedString(name) } else Modifier).drawWithCache {
        val top = lerp(tint, Color.Black, 0.25f); val low = lerp(tint, Color(0xFF07060F), 0.86f)
        val ground = Brush.linearGradient(listOf(top, low), Offset(0f, 0f), Offset(size.width * 0.6f, size.height))
        val shine = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), Offset(size.width * 0.15f, 0f), size.maxDimension * 0.7f)
        val pad = (if (big) 16.dp else 10.dp).toPx()
        val w = (size.width - pad * 2).toInt().coerceAtLeast(1)
        // The name: as large as it can be on up to four lines without splitting a word.
        var k = 1f
        var title = measurer.measure(name, titleStyle, overflow = TextOverflow.Ellipsis, maxLines = 4, constraints = Constraints(maxWidth = w))
        fun word(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’'
        fun split(t: androidx.compose.ui.text.TextLayoutResult) = (1 until t.lineCount).any { i -> val at = t.getLineStart(i); at in 1..name.lastIndex && word(name[at - 1]) && word(name[at]) }
        fun broken(t: androidx.compose.ui.text.TextLayoutResult) = t.hasVisualOverflow || split(t)
        // A tiny poster (Ask's alternates, 48dp wide) may shrink further; if a word still won't fit whole, the name is
        // left off and the big initial carries it, never "Starde / w / Valley".
        val floor = if (big) 0.62f else 0.4f
        while (k > floor && broken(title)) {
            k -= 0.08f
            title = measurer.measure(name, titleStyle.copy(fontSize = titleStyle.fontSize * k, lineHeight = titleStyle.lineHeight * k), overflow = TextOverflow.Ellipsis,
                maxLines = 4, constraints = Constraints(maxWidth = w))
        }
        val drawTitle = showTitle && (big || !split(title))
        val letter = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•"
        val initial = measurer.measure(letter, initialStyle.copy(fontSize = (size.height * 0.62f).toSp(), lineHeight = (size.height * 0.62f).toSp()))
        onDrawBehind {
            drawRect(ground); drawRect(shine)
            drawText(initial, topLeft = Offset(size.width - initial.size.width * 0.78f, -initial.size.height * 0.08f))
            // Small posters keep the bottom edge clear for their badges and progress bar.
            if (drawTitle) drawText(title, topLeft = Offset(pad, size.height - pad - (if (big) 0f else 16.dp.toPx()) - title.size.height))
        }
    })
}

/**
 * A game's 2:3 poster (Steam's library capsule) at the size it's shown. Until it loads, or if Steam has none, the
 * placeholder poster; a game with only a wide header gets that as a band across the top of its placeholder.
 */
@Composable
internal fun Poster(appid: Int, name: String, tint: Color, modifier: Modifier = Modifier, radius: Dp = 14.dp) {
    // 0: the portrait art; 1: the wide header over the placeholder; 2: just the placeholder.
    var step by remember(appid) { mutableIntStateOf(0) }
    var loaded by remember(appid) { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(radius))) {
        if (!(loaded && step == 0)) PosterPlaceholder(name, tint, Modifier.fillMaxSize())
        when (step) {
            0 -> coil3.compose.AsyncImage(SteamUrls.cover(appid), name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                onSuccess = { loaded = true }, onError = { step = 1 })
            1 -> coil3.compose.AsyncImage(SteamUrls.header(appid), null, Modifier.fillMaxWidth().fillMaxHeight(0.47f).align(Alignment.TopCenter)
                .drawWithCache { val fade = Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000))); onDrawWithContent { drawContent(); drawRect(fade) } },
                contentScale = ContentScale.Crop, onError = { step = 2 })
        }
    }
}

/**
 * A game's wide art (the library hero, else the store header) for landscape cards. Placeholder: the same poster
 * treatment, laid wide.
 */
@Composable
internal fun Landscape(appid: Int, name: String, tint: Color, modifier: Modifier = Modifier, showName: Boolean = true) {
    var step by remember(appid) { mutableIntStateOf(0) }
    var loaded by remember(appid) { mutableStateOf(false) }
    Box(modifier) {
        if (!loaded) PosterPlaceholder(name, tint, Modifier.fillMaxSize(), big = true, showTitle = showName)
        if (step < 2) coil3.compose.AsyncImage(if (step == 0) SteamUrls.hero(appid) else SteamUrls.header(appid), name, Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop, onSuccess = { loaded = true }, onError = { step++ })
    }
}

/** The dark "stage" Today's pick stands on: the art's own night colour (kept dark in every mode, like the art). */
@Immutable
internal data class Stage(val ground: Color, val glow: Color, val glow2: Color)

internal val LocalStage = staticCompositionLocalOf { Stage(Color(0xFF0D0A22), Color(0xFF8B5CF6), Color(0xFF22D3EE)) }

/**
 * The page takes on the colours of [g]'s art (like the game's own page): at once from its genre, or straight from the
 * art if it's been read before, then the art's palette once read (one quiet switch, never a per-frame blend). No game:
 * the theme as it is. The structure is the same either way, so the page underneath never rebuilds from scratch.
 */
@Composable
internal fun TodayMood(state: AppState, g: GameView?, content: @Composable () -> Unit) {
    val base = LocalPalette.current
    val dark = LocalBasePalette.current
    val appid = g?.appid ?: 0
    var art by remember(appid) { mutableStateOf(g?.let { ArtTheme.cached(it.appid) ?: ArtTheme.fallback(it) }) }
    LaunchedEffect(appid) {
        if (g == null || ArtTheme.cached(appid) != null) return@LaunchedEffect
        ArtTheme.extract(state.context, appid)?.let { art = it }
    }
    val a = art
    val mood = remember(base, a) { if (a == null) base else moodPalette(base, a, a, 1f) }
    val stage = remember(base.mode, a, dark) { stageOf(a, dark, base.mode) }
    val scheme = MaterialTheme.colorScheme.copy(primary = mood.accent, secondary = mood.accent2, background = mood.bg, surface = mood.surface,
        surfaceVariant = mood.card, outline = mood.line, surfaceContainer = mood.surface, surfaceContainerHigh = mood.card, surfaceContainerHighest = mood.cardHi)
    CompositionLocalProvider(LocalPalette provides mood, LocalStage provides stage) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, content = content)
    }
}

private fun stageOf(a: ArtPalette.Colors?, dark: com.emotionalleaves.gamelibrary.ui.Palette, mode: Mode): Stage {
    val bg = a?.let { Color(it.bg) } ?: dark.bg
    val deep = a?.let { Color(it.accentDeep) } ?: dark.accentDeep
    val accent = a?.let { Color(it.accent) } ?: dark.accent
    val accent2 = a?.let { Color(it.accent2) } ?: dark.accent2
    val ground = lerp(bg, deep, 0.10f).let { if (mode == Mode.AMOLED) lerp(Color.Black, it, 0.7f) else it }
    return Stage(ground, accent, accent2)
}

/** The page behind Today: the mood's own background, with the art's colours glowing softly (none on pure black). */
internal fun Modifier.moodBackdrop(p: com.emotionalleaves.gamelibrary.ui.Palette): Modifier = this.drawWithCache {
    val k = when (p.mode) { Mode.LIGHT -> 0.10f; Mode.AMOLED -> 0f; Mode.DARK -> 0.20f }
    val a = Brush.radialGradient(listOf(p.accent.copy(alpha = k), Color.Transparent), Offset(size.width * 0.15f, size.height * 0.55f), size.maxDimension * 0.7f)
    val b = Brush.radialGradient(listOf(p.accent2.copy(alpha = k * 0.6f), Color.Transparent), Offset(size.width, size.height * 0.95f), size.maxDimension * 0.55f)
    onDrawBehind { drawRect(p.bg); if (k > 0f) { drawRect(a); drawRect(b) } }
}

/** A round, smoky button for over art: 44dp to see, 48dp to touch. */
@Composable
internal fun SmokeButton(label: String, modifier: Modifier = Modifier, selected: Boolean = false, diameter: Dp = 48.dp, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    com.emotionalleaves.gamelibrary.ui.IconTap(label, modifier, size = diameter, onClick = onClick) {
        Box(Modifier.padding(2.dp).fillMaxSize().clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (selected) Color.White.copy(alpha = 0.92f) else Color(0x66000000))
            .drawWithCache {
                val w = 1.dp.toPx()
                onDrawWithContent { drawContent(); drawCircle(Color.White.copy(alpha = if (selected) 0f else 0.16f), size.minDimension / 2 - w / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(w)) }
            }, contentAlignment = Alignment.Center, content = content)
    }
}
