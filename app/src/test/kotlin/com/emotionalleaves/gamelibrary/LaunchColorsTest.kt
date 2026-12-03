package com.emotionalleaves.gamelibrary

import android.graphics.drawable.ColorDrawable
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.emotionalleaves.gamelibrary.ui.Brightness
import com.emotionalleaves.gamelibrary.ui.Mode
import com.emotionalleaves.gamelibrary.ui.Shades
import com.emotionalleaves.gamelibrary.ui.THEMES
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The window has the page's colour before anything is composed (the first frame), so a light choice doesn't open on a
 * dark flash, and the dark ones stay as they were.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LaunchColorsTest {
    private fun windowColorFor(brightness: Brightness, theme: String = "Nebula"): Int {
        val app = ApplicationProvider.getApplicationContext<GameLibraryApp>()
        app.repo.db.set(Brightness.SETTING, brightness.key)
        app.repo.db.set("theme", theme)
        // Only created: nothing has been composed or drawn yet.
        val ctl = Robolectric.buildActivity(MainActivity::class.java).create()
        return try { (ctl.get().window.decorView.background as ColorDrawable).color } finally { runCatching { ctl.destroy() } }
    }

    @Test fun lightOpensLight() {
        assertEquals(Shades.of(THEMES[0], Mode.LIGHT).bg.toArgb(), windowColorFor(Brightness.LIGHT))
        val ocean = THEMES.first { it.name == "Ocean" }
        assertEquals("the chosen theme's own light page", Shades.of(ocean, Mode.LIGHT).bg.toArgb(), windowColorFor(Brightness.LIGHT, "Ocean"))
    }

    @Test fun darkAndBlackOpenAsBefore() {
        assertEquals(THEMES[0].bg.toArgb(), windowColorFor(Brightness.DARK))
        assertEquals(Shades.of(THEMES[0], Mode.AMOLED).bg.toArgb(), windowColorFor(Brightness.BLACK))
    }
}
