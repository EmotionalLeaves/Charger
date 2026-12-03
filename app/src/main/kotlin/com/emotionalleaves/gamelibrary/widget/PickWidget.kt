package com.emotionalleaves.gamelibrary.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.MainActivity
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.random.Random

const val EXTRA_PLAY_APPID = "play_appid"

/** Home-screen widget: today's pick with its art, one tap to start a session. */
class PickWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as GameLibraryApp
        val (pick, packs, minutes) = withContext(Dispatchers.IO) {
            val games = app.repo.games.value.ifEmpty { app.repo.loadGames() }
            Triple(todaysPick(app, games), app.repo.progress.packsAvailable(), app.repo.db.int("session_minutes", 15))
        }
        val door = withContext(Dispatchers.IO) {
            val t = LocalDate.now()
            com.emotionalleaves.gamelibrary.domain.Advent.season(t) && t.dayOfMonth <= com.emotionalleaves.gamelibrary.domain.Advent.DOORS &&
                t.dayOfMonth !in app.repo.progress.adventOpened(t.year)
        }
        val art = pick?.let { loadArt(context, it.appid) }
        val look = withContext(Dispatchers.IO) { WidgetLook.of(app.repo.db) }
        provideContent { Content(context, pick, art, packs, minutes, door, look) }
    }

    private suspend fun loadArt(context: Context, appid: Int): Bitmap? = runCatching {
        val req = ImageRequest.Builder(context).data(SteamUrls.header(appid)).allowHardware(false).size(600, 280).build()
        (SingletonImageLoader.get(context).execute(req) as? SuccessResult)?.image?.toBitmap()
    }.getOrNull()

    @androidx.compose.runtime.Composable
    private fun Content(context: Context, pick: GameView?, art: Bitmap?, packs: Int, minutes: Int, door: Boolean, look: WidgetLook) {
        val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val play = Intent(open).putExtra(EXTRA_PLAY_APPID, pick?.appid ?: 0)
        // The card's own colour shows only where there's no art; the words sit on the dark scrim (over art), so they stay light.
        Box(GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(look.bg).clickable(actionStartActivity(open))) {
            if (art != null) Image(ImageProvider(art), contentDescription = pick?.name, modifier = GlanceModifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_scrim))) {}
            Column(GlanceModifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.Bottom) {
                Row(GlanceModifier.fillMaxWidth()) {
                    Text("🎮 Today's pick", style = TextStyle(color = ColorProvider(Color(0xFFB4ADD6)), fontSize = 12.sp), modifier = GlanceModifier.defaultWeight())
                    if (door) Text("🎄  ", style = TextStyle(fontSize = 12.sp), modifier = GlanceModifier.clickable(actionStartActivity(Intent(open).putExtra(com.emotionalleaves.gamelibrary.EXTRA_OPEN, "advent"))))
                    if (packs > 0) Text("🃏 $packs", style = TextStyle(color = ColorProvider(Color(0xFFFBBF24)), fontSize = 12.sp, fontWeight = FontWeight.Bold))
                }
                Spacer(GlanceModifier.height(2.dp))
                Text(pick?.name ?: "Open Game Library to sync your games", maxLines = 2,
                    style = TextStyle(color = ColorProvider(Color.White), fontSize = 18.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.height(8.dp))
                if (pick != null) Row {
                    Box(GlanceModifier.background(ImageProvider(R.drawable.widget_button)).padding(horizontal = 16.dp, vertical = 8.dp).clickable(actionStartActivity(play))) {
                        Text("▶ Play $minutes min", style = TextStyle(color = ColorProvider(Color.White), fontSize = 14.sp, fontWeight = FontWeight.Bold))
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    // Not feeling the pick? Let the wheel choose.
                    Box(GlanceModifier.background(ImageProvider(R.drawable.widget_button)).padding(horizontal = 12.dp, vertical = 8.dp)
                        .clickable(actionStartActivity(Intent(open).putExtra(com.emotionalleaves.gamelibrary.EXTRA_OPEN, "spin")))) {
                        Text("🎡", style = TextStyle(fontSize = 14.sp))
                    }
                }
            }
        }
    }

    companion object {
        /** Same rule as Today: today's Play plan, then your pinned Up next, otherwise a pick that stays the same all day. */
        fun todaysPick(app: GameLibraryApp, games: List<GameView>): GameView? = todaysPick(app.repo, games)

        fun todaysPick(repo: com.emotionalleaves.gamelibrary.data.Repo, games: List<GameView>): GameView? {
            val shown = repo.db.str("today_pick").split(':')
            if (shown.size == 2 && shown[0] == LocalDate.now().toString()) games.firstOrNull { it.appid == shown[1].toIntOrNull() }?.let { return it }
            // Your Play plan for today beats the usual pick.
            val resting = repo.snoozed()
            repo.plans.openToday().filter { it.appid !in resting }.firstNotNullOfOrNull { p -> games.firstOrNull { it.appid == p.appid } }?.let { return it }
            val sn = repo.snoozed()
            val pinned = repo.db.intList("up_next").mapNotNull { a -> games.firstOrNull { it.appid == a } }.filter { Logic.eligible(it) && it.appid !in sn }
            return pinned.firstOrNull() ?: Logic.pick(games, null, Random(LocalDate.now().toEpochDay()), sn)
        }

        suspend fun refresh(context: Context) { runCatching { PickWidget().updateAll(context) } }
    }
}

class PickWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = PickWidget()
}
