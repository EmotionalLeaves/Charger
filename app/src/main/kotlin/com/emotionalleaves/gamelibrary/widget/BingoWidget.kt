package com.emotionalleaves.gamelibrary.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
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
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.MainActivity
import com.emotionalleaves.gamelibrary.data.ProgressStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** This week's Bingo card on the home screen: ticks fill in as you play. Tapping opens the app. */
class BingoWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as GameLibraryApp
        val b = withContext(Dispatchers.IO) {
            val gm = app.repo.games.value.ifEmpty { app.repo.loadGames() }.associateBy { it.appid }
            runCatching { app.repo.progress.bingo(gm) }.getOrNull()
        }
        val look = withContext(Dispatchers.IO) { WidgetLook.of(app.repo.db) }
        provideContent { Content(context, b, look) }
    }

    @androidx.compose.runtime.Composable
    private fun Content(context: Context, b: ProgressStore.BingoState?, look: WidgetLook) {
        val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        Column(GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(look.bg).padding(10.dp).clickable(actionStartActivity(open))) {
            Row(GlanceModifier.fillMaxWidth()) {
                Text("🎯 Weekly Bingo", style = TextStyle(color = look.text, fontSize = 13.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.defaultWeight())
                if (b != null) Text("${b.lines.size}/8", style = TextStyle(color = look.gold, fontSize = 13.sp, fontWeight = FontWeight.Bold))
            }
            Spacer(GlanceModifier.height(6.dp))
            if (b == null) Text("Open Game Library to start this week's card.", style = TextStyle(color = look.muted, fontSize = 12.sp))
            else {
                val done = b.done
                for (row in 0..2) {
                    Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        for (col in 0..2) {
                            val i = row * 3 + col
                            val c = b.cells[i]
                            Box(GlanceModifier.defaultWeight().fillMaxSize().padding(2.dp)) {
                                Box(GlanceModifier.fillMaxSize().cornerRadius(10.dp).background(if (done[i]) ColorProvider(Color(0xFF7C3AED)) else look.cell),
                                    contentAlignment = Alignment.Center) {
                                    Text(if (done[i] && c.id != "free") "✓" else c.emoji, style = TextStyle(fontSize = 18.sp, textAlign = TextAlign.Center,
                                        color = ColorProvider(Color.White)))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        suspend fun refresh(context: Context) { runCatching { BingoWidget().updateAll(context) } }
    }
}

class BingoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = BingoWidget()
}
