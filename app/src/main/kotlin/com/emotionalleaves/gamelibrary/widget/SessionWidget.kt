package com.emotionalleaves.gamelibrary.widget

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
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
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.notify.PlaySessions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "⏱️ Session" on the home screen. While a session runs: the game's art, the time played ticking by (a real
 * Chronometer, counted by the launcher itself, so nothing here wakes up every second), the plan ("of 30 min · until
 * 16:45"), and +15 min / Done. Otherwise "Ready when you are" with today's pick and ▶ Play. The session itself
 * refreshes it when it starts, grows, passes its plan and ends (notify/PlaySessions).
 */
class SessionWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(PickWidget.SMALL, PickWidget.MEDIUM, PickWidget.LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as? GameLibraryApp
        if (app == null) { provideContent { SetupCard(context, TodayWidget.SETUP, WidgetLook(WidgetLook.Mode.DARK)) }; return }
        suspend fun all(): Triple<Card, Bitmap?, WidgetLook> {
            val c = load(app.repo)
            val art = (c.live?.appid ?: c.ready?.pick?.appid)?.let { WidgetArt.load(context, it) }
            return Triple(c, art, withContext(Dispatchers.IO) { WidgetLook.of(app.repo.db) })
        }
        val first = all()
        provideContent {
            val (c, art, look) = rememberWidgetData(first) { all() }
            SessionContent(context, c, art, look)
        }
    }

    /** A running session ([live], its [game] and next [goal]), or [ready]: today's pick, for when none is running. */
    data class Card(val live: PlaySessions.Live? = null, val game: String = "", val goal: String? = null, val ready: PickWidget.Card? = null)

    companion object {
        val SID = ActionParameters.Key<Long>("sid")

        suspend fun load(repo: Repo): Card = withContext(Dispatchers.IO) {
            val live = runCatching { PlaySessions.open(repo.db) }.getOrNull()
                ?: return@withContext Card(ready = PickWidget.load(repo))
            val name = repo.game(live.appid)?.name
                ?: runCatching { repo.db.one("SELECT name FROM games WHERE appid=?", live.appid) { it.getString(0) } }.getOrNull() ?: "your game"
            Card(live, name, runCatching { repo.goals.nextUp(live.appid)?.text }.getOrNull())
        }
    }
}

/** "+15 min" on the widget: the same as the session's own button (and the shade's). */
class ExtendSessionAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext as? GameLibraryApp ?: return
        val sid = parameters[SessionWidget.SID] ?: return
        withContext(Dispatchers.IO) { runCatching { PlaySessions.extend(context, app.repo, sid) } }
        Widgets.refreshAll(context, now = true)
    }
}

class SessionWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = SessionWidget()
}

@Composable
internal fun SessionContent(context: Context, c: SessionWidget.Card, art: Bitmap?, look: WidgetLook) {
    val live = c.live
    if (live == null) { ReadyContent(context, c.ready ?: PickWidget.Card(setup = TodayWidget.SETUP), art, look); return }
    val size = LocalSize.current
    val now = System.currentTimeMillis()
    val ends = runCatching { android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(live.clock.endsAt * 1000)) }.getOrDefault("")
    val line = SessionCard.line(now / 1000, live.clock, ends, short = true)
    val base = SessionCard.chronoBase(now, live.clock.startedAt, SystemClock.elapsedRealtime())
    val back = Widgets.deepLink(context, PlaySessions.OPEN)
    val done = Widgets.deepLink(context, PlaySessions.OPEN_DONE).putExtra(PlaySessions.EXTRA_SID, live.id)
    val extend = actionRunCallback<ExtendSessionAction>(actionParametersOf(SessionWidget.SID to live.id))
    ArtStage(context, art, c.game, back) {
        when {
            size.width >= PickWidget.MEDIUM.width -> {
                val large = size.height >= PickWidget.LARGE.height
                Column(GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(GlanceModifier.fillMaxWidth()) { ArtChip(if (large) "⏱️ Playing" else "⏱️ Playing ${c.game}") }
                    Spacer(GlanceModifier.defaultWeight())
                    if (large) {
                        Text(c.game, maxLines = 1, style = TextStyle(color = ColorProvider(Widgets.ON_ART), fontSize = 20.sp, fontWeight = FontWeight.Bold))
                        Text("${com.emotionalleaves.gamelibrary.domain.PlaySession.duration(live.clock.minutes)} planned", maxLines = 1, style = TextStyle(color = ColorProvider(Widgets.ON_ART_SOFT), fontSize = 12.sp))
                        c.goal?.let { g -> Text("🎯 This session: $g", maxLines = 1, style = TextStyle(color = ColorProvider(Widgets.ON_ART_ACCENT), fontSize = 13.sp)) }
                        Spacer(GlanceModifier.height(4.dp))
                    }
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        Column(GlanceModifier.defaultWeight()) {
                            Chrono(context, base, 32f)
                            Text(line, maxLines = 1, style = TextStyle(color = ColorProvider(Widgets.ON_ART_SOFT), fontSize = 12.sp))
                        }
                        Spacer(GlanceModifier.width(8.dp))
                        GlassButton("+15", 40, extend)
                        Spacer(GlanceModifier.width(8.dp))
                        DonePill(done, "✓ Done")
                    }
                }
            }
            // 2×2: the clock and two round buttons (the chip would crowd them out).
            else -> Column(GlanceModifier.fillMaxSize().padding(10.dp)) {
                Spacer(GlanceModifier.defaultWeight())
                Chrono(context, base, 26f)
                Spacer(GlanceModifier.height(6.dp))
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GlassButton("+15", 36, extend)
                    Spacer(GlanceModifier.defaultWeight())
                    DonePill(done, "✓", GlanceModifier.width(36.dp).height(36.dp))
                }
            }
        }
    }
}

/** No session running: "Ready when you are", over today's pick, with ▶ Play. */
@Composable
private fun ReadyContent(context: Context, ready: PickWidget.Card, art: Bitmap?, look: WidgetLook) {
    val pick = ready.pick
    if (pick == null) { SetupCard(context, ready.setup ?: TodayWidget.SETUP, look); return }
    val size = LocalSize.current
    ArtStage(context, art, pick.name) {
        if (size.width >= PickWidget.MEDIUM.width) Column(GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            ArtChip("⏱️ Ready when you are")
            Spacer(GlanceModifier.defaultWeight())
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(GlanceModifier.defaultWeight()) {
                    Text(pick.name, maxLines = if (size.height >= PickWidget.LARGE.height) 2 else 1,
                        style = TextStyle(color = ColorProvider(Widgets.ON_ART), fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    Text("A ${ready.minutes}-minute session, no pressure", maxLines = 1, style = TextStyle(color = ColorProvider(Widgets.ON_ART_SOFT), fontSize = 12.sp))
                }
                Spacer(GlanceModifier.width(10.dp))
                PlayPill(context, pick.appid, ready.planned, "▶  Play")
            }
        } else Column(GlanceModifier.fillMaxSize().padding(10.dp)) {
            ArtChip("⏱️ Ready")
            Spacer(GlanceModifier.defaultWeight())
            Text(pick.name, maxLines = 1, style = TextStyle(color = ColorProvider(Widgets.ON_ART), fontSize = 13.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.height(6.dp))
            PlayPill(context, pick.appid, ready.planned, "▶  Play", GlanceModifier.fillMaxWidth())
        }
    }
}

/** The time played, counted by a real Chronometer (the launcher ticks it; Glance can't redraw every second). */
@Composable
private fun Chrono(context: Context, base: Long, sp: Float) {
    val rv = RemoteViews(context.packageName, R.layout.widget_chrono).apply {
        setChronometer(R.id.widget_chrono, base, null, true)
        setTextViewTextSize(R.id.widget_chrono, TypedValue.COMPLEX_UNIT_SP, sp)
    }
    // A fixed height: left to itself the embedded view takes all the room it's given.
    AndroidRemoteViews(rv, GlanceModifier.height((sp * 1.3f).dp))
}

/** "Done": straight to the session's check-in, like the shade's Done. */
@Composable
private fun DonePill(intent: android.content.Intent, label: String, size: GlanceModifier = GlanceModifier.height(40.dp).padding(horizontal = 14.dp)) {
    Box(size.background(ImageProvider(R.drawable.widget_play_pill)).clickable(actionStartActivity(intent)), contentAlignment = Alignment.Center) {
        Text(label, maxLines = 1, style = TextStyle(color = ColorProvider(Widgets.PILL_INK), fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
    }
}
