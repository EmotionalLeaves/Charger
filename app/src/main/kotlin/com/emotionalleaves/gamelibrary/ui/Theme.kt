package com.emotionalleaves.gamelibrary.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.R

@Immutable
data class Palette(
    val name: String, val level: Int, val accent: Color, val accentDeep: Color, val accent2: Color,
    val bg: Color, val surface: Color, val card: Color, val cardHi: Color, val line: Color,
    /** Seasonal themes can be picked only in this month (1–12); once picked they stay. 0 = any time. */
    val month: Int = 0,
    /** Dark (as written above), light or black: see [Shades]. */
    val mode: Mode = Mode.DARK,
    val text: Color = DarkInk.text,
    val textMuted: Color = DarkInk.muted,
    val textSoft: Color = DarkInk.soft,
    val gold: Color = DarkInk.gold,
    val green: Color = DarkInk.green,
    /** Ink on gold (and green) badges. */
    val onGold: Color = DarkInk.onGold,
    /** Dims the app behind pop-ups. */
    val scrim: Color = Color(0xB3000000),
) {
    val light: Boolean get() = mode == Mode.LIGHT
}

/*
 * Text and highlight colours follow the theme's mode (dark, light or black). They read the current palette, so they
 * work anywhere in a composable; in a draw lambda or plain function, read them into a val first.
 */
val TextMain: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.text
val Muted: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.textMuted
val Soft: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.textSoft
val Gold: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.gold
val Green: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.green
/** Text on a [Gold] or [Green] badge. */
val OnGold: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.onGold
/** True in the light mode: for the few places that draw differently on a light page. */
val IsLight: Boolean @Composable @ReadOnlyComposable get() = LocalPalette.current.light

/** Colour themes unlock as you level up. */
val THEMES = listOf(
    Palette("Nebula", 1, Color(0xFF8B5CF6), Color(0xFF6D28D9), Color(0xFF22D3EE), Color(0xFF0D0A22), Color(0xFF15112F), Color(0xFF1E1844), Color(0xFF2A2160), Color(0xFF3A2F7A)),
    Palette("Ocean", 3, Color(0xFF0EA5E9), Color(0xFF0369A1), Color(0xFF2DD4BF), Color(0xFF06131F), Color(0xFF0B1D2E), Color(0xFF10263B), Color(0xFF16344F), Color(0xFF1F4A6E)),
    Palette("Sakura", 6, Color(0xFFEC4899), Color(0xFFBE185D), Color(0xFFFDA4AF), Color(0xFF1A0B16), Color(0xFF241020), Color(0xFF2E1529), Color(0xFF3D1C37), Color(0xFF5C2A52)),
    Palette("Ember", 10, Color(0xFFF97316), Color(0xFFC2410C), Color(0xFFFACC15), Color(0xFF160C06), Color(0xFF20120A), Color(0xFF2A180E), Color(0xFF3A2213), Color(0xFF5A3519)),
    Palette("Aurora", 15, Color(0xFF10B981), Color(0xFF047857), Color(0xFFA78BFA), Color(0xFF04140F), Color(0xFF081D16), Color(0xFF0C271E), Color(0xFF123629), Color(0xFF1D5440)),
    Palette("Midnight Gold", 20, Color(0xFFEAB308), Color(0xFFA16207), Color(0xFFF5F5F4), Color(0xFF0A0906), Color(0xFF14110B), Color(0xFF1C1810), Color(0xFF2A2416), Color(0xFF453B22)),
    Palette("Frost ❄️", 1, Color(0xFF60A5FA), Color(0xFF1D4ED8), Color(0xFFE0F2FE), Color(0xFF06101F), Color(0xFF0B1A30), Color(0xFF102341), Color(0xFF173158), Color(0xFF24497F), month = 12),
    Palette("Holo", 25, Color(0xFFE879F9), Color(0xFF7C3AED), Color(0xFF5EEAD4), Color(0xFF0B0B1E), Color(0xFF121230), Color(0xFF1A1A40), Color(0xFF252557), Color(0xFF39397A)),
)

val LocalPalette = staticCompositionLocalOf { THEMES[0] }

val Jakarta = FontFamily(
    Font(R.font.jakarta_medium, FontWeight.Normal),
    Font(R.font.jakarta_medium, FontWeight.Medium),
    Font(R.font.jakarta_bold, FontWeight.SemiBold),
    Font(R.font.jakarta_bold, FontWeight.Bold),
    Font(R.font.jakarta_black, FontWeight.ExtraBold),
    Font(R.font.jakarta_black, FontWeight.Black),
)

private fun t(size: Int, w: FontWeight, line: Int = (size * 1.3).toInt()) = TextStyle(fontFamily = Jakarta, fontWeight = w, fontSize = size.sp, lineHeight = line.sp)

val AppType = Typography(
    displayLarge = t(44, FontWeight.Black), headlineLarge = t(28, FontWeight.Black), headlineMedium = t(24, FontWeight.Black),
    headlineSmall = t(20, FontWeight.ExtraBold), titleLarge = t(18, FontWeight.Bold), titleMedium = t(16, FontWeight.Bold),
    titleSmall = t(14, FontWeight.Bold), bodyLarge = t(16, FontWeight.Medium), bodyMedium = t(14, FontWeight.Medium),
    bodySmall = t(12, FontWeight.Medium), labelLarge = t(15, FontWeight.Bold), labelMedium = t(13, FontWeight.Bold), labelSmall = t(11, FontWeight.Bold),
)

/** The light setting the app was given (Settings → Theme), before "Like my phone" is worked out. */
val LocalBrightness = staticCompositionLocalOf { Brightness.DARK }

/**
 * The app's colours: [target] (a dark palette) drawn in the chosen [brightness]. [mode] forces one (e.g. dark for the
 * story screens). [systemBars] makes the status and navigation bar icons follow it (the one theme at the root).
 */
@Composable
fun AppTheme(target: Palette, calm: Boolean = false, brightness: Brightness = LocalBrightness.current, mode: Mode? = null,
             systemBars: Boolean = false, content: @Composable () -> Unit) {
    val m = mode ?: brightness.resolve(androidx.compose.foundation.isSystemInDarkTheme())
    val shaded = Shades.of(target, m)
    // Switching themes (or light and dark) morphs every colour smoothly instead of snapping.
    @Composable fun a(c: Color) = androidx.compose.animation.animateColorAsState(c, androidx.compose.animation.core.tween(700), label = "theme").value
    val p = shaded.copy(accent = a(shaded.accent), accentDeep = a(shaded.accentDeep), accent2 = a(shaded.accent2), bg = a(shaded.bg),
        surface = a(shaded.surface), card = a(shaded.card), cardHi = a(shaded.cardHi), line = a(shaded.line),
        text = a(shaded.text), textMuted = a(shaded.textMuted), textSoft = a(shaded.textSoft), gold = a(shaded.gold), green = a(shaded.green),
        onGold = a(shaded.onGold), scrim = a(shaded.scrim))
    val scheme = if (shaded.light) lightColorScheme(
        primary = p.accent, onPrimary = Color.White, secondary = p.accent2, background = p.bg, onBackground = p.text, surface = p.surface,
        surfaceVariant = p.card, onSurface = p.text, onSurfaceVariant = p.textMuted, outline = p.line,
        surfaceContainer = p.surface, surfaceContainerHigh = p.card, surfaceContainerHighest = p.cardHi, scrim = p.scrim,
    ) else darkColorScheme(
        primary = p.accent, onPrimary = Color.White, secondary = p.accent2, background = p.bg, onBackground = p.text, surface = p.surface,
        surfaceVariant = p.card, onSurface = p.text, onSurfaceVariant = p.textMuted, outline = p.line,
        surfaceContainer = p.surface, surfaceContainerHigh = p.card, surfaceContainerHighest = p.cardHi,
    )
    if (systemBars) SystemBars(dark = !shaded.light, bg = p.bg)
    androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides p, LocalBasePalette provides target, LocalBrightness provides brightness,
        LocalTilt provides rememberTilt(!calm), LocalCalm provides calm) {
        MaterialTheme(colorScheme = scheme, typography = AppType, content = content)
    }
}

/** The dark palette the current one was made from (what [ForceDark] goes back to). */
val LocalBasePalette = staticCompositionLocalOf { THEMES[0] }

/** How many [ForceDark] screens are showing: while any is, the bar icons stay light. */
private val forcedDark = androidx.compose.runtime.mutableIntStateOf(0)

/** Light icons on a dark app, dark icons on a light one (and light again under any [ForceDark] screen). */
@Composable
private fun SystemBars(dark: Boolean, bg: Color) {
    val view = androidx.compose.ui.platform.LocalView.current
    if (view.isInEditMode) return
    val forced = forcedDark.intValue > 0
    androidx.compose.runtime.SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val lightIcons = dark || forced
        androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !lightIcons
            isAppearanceLightNavigationBars = !lightIcons
        }
        // What shows for a moment while the app starts or a screen is drawn.
        window.decorView.setBackgroundColor(bg.toArgb())
    }
}

/**
 * For screens that are dark by design (the story slides, the night sky, the companion's room, mini-games…): in the
 * light mode they keep the dark version of the theme, on a still nebula of their own. Dark and black modes: unchanged.
 */
@Composable
fun ForceDark(content: @Composable () -> Unit) {
    if (!LocalPalette.current.light) { content(); return }
    androidx.compose.runtime.DisposableEffect(Unit) {
        forcedDark.intValue++
        onDispose { forcedDark.intValue-- }
    }
    AppTheme(LocalBasePalette.current, LocalCalm.current, mode = Mode.DARK) {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
            Nebula(animate = false)
            content()
        }
    }
}

fun groupColor(c: Long) = Color(c)

/** Gold and green for drawing (rings, glows, charts, confetti): the bright ones in every mode. Text uses [Gold] and [Green]. */
val GoldFill = DarkInk.gold
val GreenFill = DarkInk.green

/**
 * For text drawn over game art, trailers or a dark scrim: light text in every mode (the art doesn't turn light, so
 * neither does what's written on it). Accents and surfaces stay as they are.
 */
@Composable
fun OverArt(content: @Composable () -> Unit) {
    val p = LocalPalette.current
    if (!p.light) { content(); return }
    // Placeholders and chips inside (a cover still loading on a card) take the dark theme's surfaces too.
    val dark = LocalBasePalette.current
    androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides p.copy(text = DarkInk.text, textMuted = DarkInk.muted,
        textSoft = DarkInk.soft, gold = DarkInk.gold, green = DarkInk.green, onGold = DarkInk.onGold,
        surface = dark.surface, card = dark.card, cardHi = dark.cardHi, line = dark.line), content = content)
}

/** [c] for text on the page or a card: in the light mode deepened (same hue) until it reads at 4.5:1; unchanged otherwise. */
@Composable
@ReadOnlyComposable
fun readable(c: Color): Color {
    val p = LocalPalette.current
    return if (p.light) Shades.readable(c, listOf(p.card, p.bg), Shades.MIN_TEXT) else c
}
