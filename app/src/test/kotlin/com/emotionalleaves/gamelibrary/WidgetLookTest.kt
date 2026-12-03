package com.emotionalleaves.gamelibrary

import androidx.compose.ui.graphics.Color
import com.emotionalleaves.gamelibrary.ui.Brightness
import com.emotionalleaves.gamelibrary.ui.Shades
import com.emotionalleaves.gamelibrary.widget.WidgetLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The widgets follow the app's light setting, and every colour of the light card reads (WCAG 4.5:1 for text). */
class WidgetLookTest {
    @Test fun followsTheSetting() {
        assertEquals(WidgetLook.Mode.DARK, WidgetLook.of(Brightness.DARK).mode)
        assertEquals(WidgetLook.Mode.DARK, WidgetLook.of(Brightness.BLACK).mode)
        assertEquals(WidgetLook.Mode.LIGHT, WidgetLook.of(Brightness.LIGHT).mode)
        assertEquals(WidgetLook.Mode.SYSTEM, WidgetLook.of(Brightness.SYSTEM).mode)
    }

    @Test fun theLightCardReads() {
        val grounds = listOf(WidgetLook.LIGHT_BG, WidgetLook.LIGHT_CARD_END, Color.White /* panels */, Color(0xFFE4D9FC) /* today */)
        for (g in grounds) {
            assertTrue("ink on $g", Shades.contrast(WidgetLook.INK, g) >= 7.0)
            assertTrue("muted on $g", Shades.contrast(WidgetLook.LIGHT_MUTED, g) >= Shades.MIN_TEXT)
        }
        assertTrue("gold", Shades.contrast(Color(0xFF92400E), WidgetLook.LIGHT_BG) >= Shades.MIN_TEXT)
        assertTrue("ink on a bingo square", Shades.contrast(WidgetLook.INK, Color(0xFFE6DEFA)) >= 7.0)
        for (h in 0 until 360 step 15) {
            val c = WidgetLook.petLight(h.toFloat())
            assertTrue("companion hue $h", Shades.contrast(c, WidgetLook.LIGHT_BG) >= Shades.MIN_TEXT && Shades.contrast(c, WidgetLook.LIGHT_CARD_END) >= Shades.MIN_TEXT)
        }
    }

    @Test fun theDarkCardIsUnchanged() {
        assertEquals(Color(0xFF15112F), WidgetLook.DARK_BG)
        assertEquals(Color(0xFFB4ADD6), WidgetLook.DARK_MUTED)
        assertEquals(Color.hsv(200f, 0.42f, 0.96f), WidgetLook.petDark(200f))
    }
}
