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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

    /** Every form at Fluff, Wingling and Starling, then with hats and sleepy, at about the size Today and Journey show it. */
    @Test fun forms() {
        val hats = listOf("party", "wizard", "beanie", "headphones", "santa", "flower")
        rule.setContent {
            Column(Modifier.background(Color(0xFF15121F))) {
                Pet.FORMS.forEachIndexed { fi, f ->
                    Row {
                        for (st in 2..4) PetCreature(st, Pet.HUES[fi % Pet.HUES.size], Pet.Mood.Content, Pet.STAGE_LEVELS[st], Modifier.size(64.dp), form = f.id)
                        PetCreature(2, Pet.HUES[(fi + 2) % Pet.HUES.size], Pet.Mood.Content, 9, Modifier.size(64.dp), form = f.id, hat = hats[fi % hats.size])
                        PetCreature(3, Pet.HUES[(fi + 4) % Pet.HUES.size], Pet.Mood.Sleepy, 20, Modifier.size(64.dp), form = f.id, hat = hats[(fi + 3) % hats.size])
                        PetCreature(2, Pet.HUES[(fi + 1) % Pet.HUES.size], Pet.Mood.Happy, 9, Modifier.size(64.dp), form = f.id)
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        val dir = System.getProperty("gl.screens") ?: return
        val v = rule.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(v.width, minOf(v.height, (Pet.FORMS.size * 64 + 8) * 2), android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(bmp)) }
        File(dir).mkdirs()
        File(dir, "pet_forms.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The wardrobe's Form row: a few looks earned, the rest still to discover. */
    @Test fun formPicker() {
        var picked = "mage"
        rule.setContent {
            Column(Modifier.background(Color(0xFF221D33)).size(400.dp, 260.dp)) {
                com.emotionalleaves.gamelibrary.ui.screens.FormPicker(setOf(Pet.CLASSIC, "mage", "scrapper", "snug"), picked) { picked = it }
            }
        }
        rule.onNodeWithText("Snug").performClick()
        org.junit.Assert.assertEquals("snug", picked)
        rule.onNodeWithText("Ace").performClick()
        org.junit.Assert.assertEquals("locked looks can't be picked", "snug", picked)
        val dir = System.getProperty("gl.screens") ?: return
        val v = rule.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(v.width, v.height / 3, android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(bmp)) }
        File(dir).mkdirs()
        File(dir, "pet_form_picker.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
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

    /** The Today board widget's data loading and companion bitmap: a fresh install, then a library with a plan. */
    @Test fun todayBoardWidgetLoads() = kotlinx.coroutines.runBlocking {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val W = com.emotionalleaves.gamelibrary.widget.TodayWidget
        val repo = com.emotionalleaves.gamelibrary.data.Repo(com.emotionalleaves.gamelibrary.data.Db(ctx, null))
        // Fresh install, no account: the friendly set-up state and nothing else.
        val fresh = W.load(ctx, repo)
        org.junit.Assert.assertEquals(W.SETUP, fresh.setup)
        org.junit.Assert.assertNull(fresh.pick)

        repo.storeOwned(com.emotionalleaves.gamelibrary.data.SteamParse.parse(fixture("owned_games.json")))
        repo.reload()
        val today = java.time.LocalDate.now()
        val appid = repo.games.value.first().appid
        repo.plans.add(com.emotionalleaves.gamelibrary.domain.Plan.Item(today, appid))
        val b = W.load(ctx, repo, today)
        org.junit.Assert.assertNull(b.setup)
        org.junit.Assert.assertEquals("today's plan is today's pick", appid, b.pick?.appid)
        org.junit.Assert.assertEquals(7, b.strip.size)
        val t = b.strip.single { it.today }
        org.junit.Assert.assertEquals(today, t.date)
        org.junit.Assert.assertNotEquals(com.emotionalleaves.gamelibrary.domain.TodayBoard.Mark.None, t.mark)
        org.junit.Assert.assertNotNull(b.journey); org.junit.Assert.assertNotNull(b.level); org.junit.Assert.assertNotNull(b.quests)
        org.junit.Assert.assertTrue(b.cheer.isNotBlank())
        val bmp = b.petBitmap!!
        // RemoteViews carry bitmaps across processes: keep the companion well under 1 MB.
        org.junit.Assert.assertTrue(bmp.byteCount in 1 until 1_000_000)
        org.junit.Assert.assertTrue(android.graphics.Color.alpha(bmp.getPixel(bmp.width / 2, (bmp.height * 0.7f).toInt())) > 0)
        // Without the companion (and the same repo again) still fine.
        org.junit.Assert.assertNull(W.load(ctx, repo, today, withPet = false).petBitmap)
    }
}
