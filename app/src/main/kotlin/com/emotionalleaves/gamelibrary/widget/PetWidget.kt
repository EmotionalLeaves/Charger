package com.emotionalleaves.gamelibrary.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.MainActivity
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.Pet
import com.emotionalleaves.gamelibrary.ui.screens.drawPet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

/** Your companion on the home screen. Tap it for a pat (the day's XP counts); tap the words to open the app. */
class PetWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as GameLibraryApp
        suspend fun load(): Pair<Repo.PetState?, Bitmap?> = withContext(Dispatchers.IO) {
            val pet = runCatching { app.repo.pet() }.getOrNull()
            pet to pet?.let { runCatching { render(context, it) }.getOrNull() }
        }
        val first = load()
        provideContent {
            // Reload whenever the app's data changes (e.g. right after a pat), while this widget session is alive.
            val v by app.repo.version.collectAsState()
            val data by androidx.compose.runtime.produceState(first, v) { value = load() }
            Content(context, data.first, data.second)
        }
    }

    @androidx.compose.runtime.Composable
    private fun Content(context: Context, pet: Repo.PetState?, bmp: Bitmap?) {
        val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val tint = pet?.let { Color.hsv(it.hue, 0.42f, 0.96f) } ?: Color(0xFFB4ADD6)
        Row(GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(Color(0xFF15112F)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (bmp != null) Image(ImageProvider(bmp), pet?.name ?: "Companion", GlanceModifier.size(96.dp).clickable(actionRunCallback<PatPetAction>()))
            Spacer(GlanceModifier.width(8.dp))
            Column(GlanceModifier.defaultWeight().clickable(actionStartActivity(open))) {
                if (pet == null) Text("Open Game Library to meet your companion.", style = TextStyle(color = ColorProvider(Color(0xFFB4ADD6)), fontSize = 12.sp))
                else {
                    Text("${pet.name} · ${Pet.STAGES[pet.stage]}", style = TextStyle(color = ColorProvider(tint), fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    Spacer(GlanceModifier.height(4.dp))
                    Text(pet.line, style = TextStyle(color = ColorProvider(Color.White), fontSize = 13.sp), maxLines = 2)
                    Spacer(GlanceModifier.height(4.dp))
                    Text(if (pet.pettedToday) "♥ Patted today" else "Tap ${pet.name} for a pat", style = TextStyle(color = ColorProvider(Color(0xFFB4ADD6)), fontSize = 11.sp), maxLines = 1)
                }
            }
        }
    }

    companion object {
        suspend fun refresh(context: Context) { runCatching { PetWidget().updateAll(context) } }

        /** Draws the creature into a bitmap with the same code the app uses. */
        fun render(context: Context, pet: Repo.PetState): Bitmap {
            val d = context.resources.displayMetrics.density
            val px = (96 * d).toInt().coerceIn(96, 420)
            val img = ImageBitmap(px, px)
            CanvasDrawScope().draw(Density(d), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(img), Size(px.toFloat(), px.toFloat())) {
                // A moment when the eyes are open and nothing is mid-hop.
                drawPet(pet.stage, pet.hue, pet.mood, pet.level, t = 1.0f, hat = pet.hat, form = pet.form)
            }
            return img.asAndroidBitmap()
        }
    }
}

class PatPetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext as GameLibraryApp
        withContext(Dispatchers.IO) { runCatching { app.repo.patPet() } }
        PetWidget.refresh(context)
        TodayWidget.refresh(context)
    }
}

class PetWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = PetWidget()
}
