package com.emotionalleaves.gamelibrary.widget

import androidx.compose.ui.graphics.Color
import androidx.glance.ImageProvider
import androidx.glance.unit.ColorProvider
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.ui.Brightness
import com.emotionalleaves.gamelibrary.ui.Shades

/** The look of the widget being drawn (see [WidgetLook]). */
internal val LocalWidgetLook = androidx.compose.runtime.staticCompositionLocalOf { WidgetLook(WidgetLook.Mode.DARK) }

/**
 * The home-screen widgets' colours, in the app's light setting (Settings → Theme): Dark and Black keep the widgets as
 * they've always been, Light gives them a light card with ink text, and "Like my phone" lets the launcher switch them
 * with the phone (day and night versions of every colour and background, so they flip without waiting for an update).
 * What sits on game art (the pick's picture, under its dark scrim) stays light text on dark in every mode, like in the app.
 */
internal class WidgetLook(val mode: Mode) {
    enum class Mode { DARK, LIGHT, SYSTEM }

    /** A colour: [dark] as it always was, [light] for the light card. */
    fun color(dark: Color, light: Color): ColorProvider = when (mode) {
        Mode.DARK -> ColorProvider(dark)
        Mode.LIGHT -> ColorProvider(light)
        Mode.SYSTEM -> androidx.glance.color.ColorProvider(day = light, night = dark)
    }

    /** A background drawable: [dark] as it always was, [light], or [auto] (a resource that's [light] by day, [dark] at night). */
    fun drawable(dark: Int, light: Int, auto: Int): ImageProvider = ImageProvider(when (mode) { Mode.DARK -> dark; Mode.LIGHT -> light; Mode.SYSTEM -> auto })

    /** The card itself (where it's a plain colour). */
    val bg get() = color(DARK_BG, LIGHT_BG)
    /** Main text on the card. */
    val text get() = color(Color.White, INK)
    /** Quieter text on the card. */
    val muted get() = color(DARK_MUTED, LIGHT_MUTED)
    /** Gold numbers (packs, bingo lines). */
    val gold get() = color(Color(0xFFFBBF24), Color(0xFF92400E))
    /** Something just done (a ticked goal). */
    val good get() = color(GOOD_DARK, GOOD_LIGHT)
    /** A square that's still to do (bingo), and the text on it. */
    val cell get() = color(Color(0xFF241D4F), Color(0xFFE6DEFA))

    val boardBg get() = drawable(R.drawable.widget_board_bg, R.drawable.widget_board_bg_light, R.drawable.widget_board_bg_auto)
    val panel get() = drawable(R.drawable.widget_panel, R.drawable.widget_panel_light, R.drawable.widget_panel_auto)
    val dayToday get() = drawable(R.drawable.widget_day_today, R.drawable.widget_day_today_light, R.drawable.widget_day_today_auto)
    val dotEmpty get() = drawable(R.drawable.widget_dot_empty, R.drawable.widget_dot_empty_light, R.drawable.widget_dot_empty_auto)
    val dotPlanned get() = drawable(R.drawable.widget_dot_planned, R.drawable.widget_dot_planned_light, R.drawable.widget_dot_planned_auto)
    val segTrack get() = drawable(R.drawable.widget_seg_track, R.drawable.widget_seg_track_light, R.drawable.widget_seg_track_auto)

    /** The companion's name in its own colour, readable on the card. */
    fun petTint(hue: Float): ColorProvider = color(petDark(hue), petLight(hue))

    companion object {
        val DARK_BG = Color(0xFF15112F)
        val DARK_MUTED = Color(0xFFB4ADD6)
        /** The light card: the default theme's light page (the same as the app's window in light mode). */
        val LIGHT_BG = Color(0xFFF3EEFC)
        /** Where the light board's gradient ends (widget_board_bg_light). */
        val LIGHT_CARD_END = Color(0xFFE7DDFB)
        val INK = Color(0xFF1E1636)
        val LIGHT_MUTED = Color(0xFF5B5270)
        val GOOD_DARK = Color(0xFF6EE7B7)
        val GOOD_LIGHT = Color(0xFF065F46)

        /** The companion's colour on the dark card (as it always was). */
        fun petDark(hue: Float) = Color.hsv(hue, 0.42f, 0.96f)
        /** ...and on the light one: the same hue, deepened until it reads. */
        fun petLight(hue: Float) = Shades.readable(Color.hsv(hue, 0.55f, 0.7f), listOf(LIGHT_BG, LIGHT_CARD_END), Shades.MIN_TEXT)

        fun of(brightness: Brightness): WidgetLook = WidgetLook(when (brightness) {
            Brightness.LIGHT -> Mode.LIGHT
            Brightness.SYSTEM -> Mode.SYSTEM
            Brightness.DARK, Brightness.BLACK -> Mode.DARK
        })

        /** The look for the saved setting (a broken read keeps the widgets dark, as they always were). */
        fun of(db: Db): WidgetLook = of(runCatching { Brightness.of(db.str(Brightness.SETTING)) }.getOrDefault(Brightness.DARK))
    }
}
