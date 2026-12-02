package com.emotionalleaves.gamelibrary.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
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
)

val Gold = Color(0xFFFBBF24)
val Green = Color(0xFF34D399)
val TextMain = Color(0xFFFFFFFF)
val Muted = Color(0xFFB4ADD6)
val Soft = Color(0xFF7D76A6)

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

@Composable
fun AppTheme(target: Palette, calm: Boolean = false, content: @Composable () -> Unit) {
    // Switching themes morphs every colour smoothly instead of snapping.
    @Composable fun a(c: Color) = androidx.compose.animation.animateColorAsState(c, androidx.compose.animation.core.tween(700), label = "theme").value
    val p = target.copy(accent = a(target.accent), accentDeep = a(target.accentDeep), accent2 = a(target.accent2), bg = a(target.bg),
        surface = a(target.surface), card = a(target.card), cardHi = a(target.cardHi), line = a(target.line))
    val scheme = darkColorScheme(
        primary = p.accent, onPrimary = Color.White, secondary = p.accent2, background = p.bg, surface = p.surface,
        surfaceVariant = p.card, onSurface = TextMain, onSurfaceVariant = Muted, outline = p.line,
        surfaceContainer = p.surface, surfaceContainerHigh = p.card, surfaceContainerHighest = p.cardHi,
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides p, LocalTilt provides rememberTilt(!calm), LocalCalm provides calm) {
        MaterialTheme(colorScheme = scheme, typography = AppType, content = content)
    }
}

fun groupColor(c: Long) = Color(c)
