package com.emotionalleaves.gamelibrary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.emotionalleaves.gamelibrary.domain.Pet
import com.emotionalleaves.gamelibrary.ui.screens.PetCreature
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the companion at every stage and mood (a crash test; with -Pgl.screens it also saves a contact sheet). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class PetGallery {
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun gallery() {
        rule.setContent {
            Column(Modifier.background(Color(0xFF15121F))) {
                Pet.HATS.drop(1).chunked(6).forEachIndexed { r, row ->
                    Row { row.forEachIndexed { j, h -> val i = r * 6 + j; PetCreature(2 + i % 3, Pet.HUES[i % Pet.HUES.size], Pet.Mood.Content, 20, Modifier.size(68.dp), hat = h.id) } }
                }
                Pet.Mood.entries.forEachIndexed { mi, mood ->
                    Row {
                        Pet.STAGE_LEVELS.forEachIndexed { i, lvl ->
                            PetCreature(i, Pet.HUES[(i + mi) % Pet.HUES.size], mood, if (i == 0) 2 else lvl, Modifier.size(80.dp))
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        val dir = System.getProperty("gl.screens") ?: return
        val v = rule.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(v.width, v.height * 3 / 5, android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(bmp)) }
        File(dir).mkdirs()
        File(dir, "pet_gallery.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun widgetRender() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        Pet.Mood.entries.forEach { m ->
            val bmp = com.emotionalleaves.gamelibrary.widget.PetWidget.render(ctx,
                com.emotionalleaves.gamelibrary.data.Repo.PetState("Pip", Pet.HUES[1], 9, 2, m, false, "hi"))
            org.junit.Assert.assertTrue(bmp.width > 0)
            // Something was actually drawn in the middle.
            org.junit.Assert.assertTrue(android.graphics.Color.alpha(bmp.getPixel(bmp.width / 2, (bmp.height * 0.7f).toInt())) > 0)
            System.getProperty("gl.screens")?.let { d -> File(d, "pet_widget_${m.name}.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        }
    }
}
