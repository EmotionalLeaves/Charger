package com.emotionalleaves.gamelibrary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.RoomStore
import com.emotionalleaves.gamelibrary.domain.Pet
import com.emotionalleaves.gamelibrary.domain.Room
import com.emotionalleaves.gamelibrary.ui.screens.RoomAct
import com.emotionalleaves.gamelibrary.ui.screens.RoomScene
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the companion's room through the day with different decor (a crash test; with -Pgl.screens it saves a contact sheet). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class RoomGallery {
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun view(layout: Map<Room.Slot, String>, wall: Int, floor: Int) = RoomStore.View(
        layout = layout, owned = Room.ITEMS.map { it.id }.toSet(), fresh = emptySet(), wall = wall, floor = floor, lampOn = true,
        facts = Room.Facts(level = 22, trophies = 4, seasons = 1, cards = 12, sessions = 9, achievements = 14, finished = 2, month = 12),
        topGame = "Stardew Valley", topColor = 0xFF86EFAC, recentGame = "Hades", recentColor = 0xFFF87171, games = 25, starBest = 31)

    private fun pet(stage: Int, hue: Int, mood: Pet.Mood = Pet.Mood.Happy, hat: String = "none") =
        Repo.PetState("Pip", Pet.HUES[hue], Pet.STAGE_LEVELS[stage], stage, mood, false, "hi", hat)

    @Test fun gallery() {
        val S = Room.Slot.entries
        val all = mapOf(S[0] to "bed", S[1] to "console", S[2] to "poster", S[3] to "clock", S[4] to "plant", S[5] to "lamp", S[6] to "lights")
        val cosy = mapOf(S[0] to "bookshelf", S[1] to "beanbag", S[2] to "trophies", S[3] to "frame", S[4] to "fishbowl", S[5] to "tree", S[6] to "moon")
        val play = mapOf(S[0] to "arcade", S[1] to "console", S[2] to "clock", S[3] to "poster", S[4] to "record", S[5] to "plant")
        rule.setContent {
            Column(Modifier.background(Color(0xFF15121F))) {
                Row {
                    RoomScene(view(all, 0, 0), pet(2, 0), Modifier.size(205.dp, 445.dp), hourOverride = 8.5f, start = RoomAct.Play)
                    RoomScene(view(cosy, 2, 1), pet(3, 3, hat = "beanie"), Modifier.size(205.dp, 445.dp), hourOverride = 13f, start = RoomAct.Sit)
                }
                Row {
                    RoomScene(view(play, 1, 2), pet(4, 1), Modifier.size(205.dp, 445.dp), hourOverride = 19.2f, start = RoomAct.Arcade)
                    RoomScene(view(all, 5, 3), pet(1, 4, Pet.Mood.Sleepy), Modifier.size(205.dp, 445.dp), hourOverride = 23.5f, start = RoomAct.Sleep)
                }
            }
        }
        rule.mainClock.advanceTimeBy(800)
        val dir = System.getProperty("gl.screens") ?: return
        val v = rule.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(bmp)) }
        File(dir).mkdirs()
        File(dir, "room_gallery.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
