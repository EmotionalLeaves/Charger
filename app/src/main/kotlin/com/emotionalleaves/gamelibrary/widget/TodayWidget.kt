package com.emotionalleaves.gamelibrary.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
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
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.emotionalleaves.gamelibrary.EXTRA_OPEN
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.MainActivity
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.JourneyStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Journey
import com.emotionalleaves.gamelibrary.domain.Plan
import com.emotionalleaves.gamelibrary.domain.TodayBoard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

/**
 * "Today board": one glance at your day. Small (2×2) is today's pick and a Play button; medium (4×2) adds the week's
 * Play plan, the Journey and your level; large (4×4) adds the companion, today's quests and a kind word.
 */
class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as? GameLibraryApp
        if (app == null) { provideContent { Content(context, Board(setup = SETUP), WidgetLook(WidgetLook.Mode.DARK)) }; return }
        val v0 = app.repo.version.value
        val first = load(context, app.repo)
        val look = withContext(Dispatchers.IO) { WidgetLook.of(app.repo.db) }
        provideContent {
            // Reload whenever the app's data changes (a pat, a claim, a sync…), while this widget session is alive.
            val v by app.repo.version.collectAsState()
            val data by produceState(first, v) { if (v != v0) value = load(context, app.repo) }
            Content(context, data, look)
        }
    }

    /** Everything the board shows. [setup] is set (and the rest empty) when there's nothing to show yet. */
    data class Board(
        val setup: String? = null,
        val pick: GameView? = null,
        val minutes: Int = 15,
        val strip: List<TodayBoard.Day> = emptyList(),
        val weekLine: String? = null,
        val journey: JourneyStore.State? = null,
        val level: Gamify.Level? = null,
        val quests: TodayBoard.Quests? = null,
        val pet: Repo.PetState? = null,
        val petBitmap: Bitmap? = null,
        val cheer: String = "",
    )

    @Composable
    private fun Content(context: Context, b: Board, look: WidgetLook) {
        val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val size = LocalSize.current
        androidx.compose.runtime.CompositionLocalProvider(LocalWidgetLook provides look) {
            Box(GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(look.boardBg)
                .clickable(actionStartActivity(open)).padding(12.dp)) {
                when {
                    b.setup != null -> Setup(b.setup)
                    size.width >= LARGE.width && size.height >= LARGE.height -> Large(open, b)
                    size.width >= MEDIUM.width -> Medium(open, b)
                    else -> Small(open, b)
                }
            }
        }
    }

    // ------------------------------------------------------------------ layouts
    @Composable
    private fun Setup(text: String) {
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🎮 Game Library", style = TextStyle(color = LocalWidgetLook.current.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.height(6.dp))
            Text(text, maxLines = 3, style = TextStyle(color = LocalWidgetLook.current.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
        }
    }

    @Composable
    private fun Small(open: Intent, b: Board) {
        Column(GlanceModifier.fillMaxSize()) {
            Text("🎮 Today", style = TextStyle(color = LocalWidgetLook.current.muted, fontSize = 11.sp))
            Spacer(GlanceModifier.height(2.dp))
            Text(b.pick?.name ?: NO_PICK, maxLines = 3, modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = LocalWidgetLook.current.text, fontSize = 15.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.height(4.dp))
            PlayButton(open, b, "▶ Play")
        }
    }

    @Composable
    private fun Medium(open: Intent, b: Board) {
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("🎮 " + (b.pick?.name ?: NO_PICK), maxLines = 1, modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = LocalWidgetLook.current.text, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.width(8.dp))
                PlayButton(open, b, "▶ ${b.minutes} min")
            }
            Spacer(GlanceModifier.height(6.dp))
            Strip(open, b.strip, dot = 14)
            Spacer(GlanceModifier.height(6.dp))
            Bars(open, b, chipLong = false)
        }
    }

    @Composable
    private fun Large(open: Intent, b: Board) {
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (b.petBitmap != null) {
                    Image(ImageProvider(b.petBitmap), b.pet?.name ?: "Companion", GlanceModifier.size(64.dp).clickable(actionRunCallback<PatPetAction>()))
                    Spacer(GlanceModifier.width(8.dp))
                }
                Column(GlanceModifier.defaultWeight()) {
                    Text("🎮 Today's pick", style = TextStyle(color = LocalWidgetLook.current.muted, fontSize = 11.sp))
                    Text(b.pick?.name ?: NO_PICK, maxLines = 2, style = TextStyle(color = LocalWidgetLook.current.text, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                    Spacer(GlanceModifier.height(4.dp))
                    PlayButton(open, b, "▶ Play ${b.minutes} min")
                }
            }
            Spacer(GlanceModifier.height(8.dp))
            Column(GlanceModifier.fillMaxWidth().background(LocalWidgetLook.current.panel).padding(horizontal = 8.dp, vertical = 6.dp)
                .clickable(actionStartActivity(deepLink(open, "plan")))) {
                Row(GlanceModifier.fillMaxWidth()) {
                    Text("📅 This week", style = TextStyle(color = LocalWidgetLook.current.text, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                    Spacer(GlanceModifier.width(6.dp))
                    Text(b.weekLine ?: "Tap to plan", maxLines = 1, modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(color = LocalWidgetLook.current.muted, fontSize = 11.sp, textAlign = TextAlign.End))
                }
                Spacer(GlanceModifier.height(4.dp))
                Strip(open, b.strip, dot = 16, clickable = false)
            }
            Spacer(GlanceModifier.height(8.dp))
            Bars(open, b, chipLong = true)
            Spacer(GlanceModifier.height(8.dp))
            if (b.quests != null) Row(GlanceModifier.fillMaxWidth().background(LocalWidgetLook.current.panel).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("📜", style = TextStyle(fontSize = 14.sp))
                Spacer(GlanceModifier.width(6.dp))
                Text(b.quests.line, maxLines = 2, style = TextStyle(color = LocalWidgetLook.current.text, fontSize = 12.sp))
            }
            Spacer(GlanceModifier.defaultWeight())
            Text(b.cheer, maxLines = 2, style = TextStyle(color = LocalWidgetLook.current.muted, fontSize = 12.sp))
        }
    }

    // ------------------------------------------------------------------ pieces
    @Composable
    private fun PlayButton(open: Intent, b: Board, label: String) {
        val pick = b.pick
        // Nothing to pick? The wheel is one tap away instead.
        val (text, intent) = if (pick != null) label to Intent(open).putExtra(EXTRA_PLAY_APPID, pick.appid) else "🎡 Spin" to deepLink(open, "spin")
        Box(GlanceModifier.background(ImageProvider(R.drawable.widget_button)).padding(horizontal = 14.dp, vertical = 7.dp).clickable(actionStartActivity(intent))) {
            Text(text, maxLines = 1, style = TextStyle(color = ColorProvider(Color.White), fontSize = 13.sp, fontWeight = FontWeight.Bold))
        }
    }

    /** Mon–Sun: ✓ for a kept plan, a ring for one still to come, today highlighted. Opens the Play plan. */
    @Composable
    private fun Strip(open: Intent, days: List<TodayBoard.Day>, dot: Int, clickable: Boolean = true) {
        val look = LocalWidgetLook.current
        val m = GlanceModifier.fillMaxWidth()
        Row(if (clickable) m.clickable(actionStartActivity(deepLink(open, "plan"))) else m) {
            for (d in days.take(7)) {
                Column(GlanceModifier.defaultWeight().padding(vertical = 2.dp).let { if (d.today) it.background(look.dayToday) else it },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.letter, style = TextStyle(color = if (d.today) look.text else look.muted, fontSize = 10.sp,
                        fontWeight = if (d.today) FontWeight.Bold else FontWeight.Normal))
                    Spacer(GlanceModifier.height(2.dp))
                    val bg = when (d.mark) {
                        TodayBoard.Mark.Played -> ImageProvider(R.drawable.widget_dot_played)
                        TodayBoard.Mark.Planned -> look.dotPlanned
                        TodayBoard.Mark.None -> look.dotEmpty
                    }
                    Box(GlanceModifier.size(dot.dp).background(bg), contentAlignment = Alignment.Center) {
                        if (d.mark == TodayBoard.Mark.Played) Text("✓", style = TextStyle(color = ColorProvider(Color.White), fontSize = (dot * 0.6f).sp, fontWeight = FontWeight.Bold))
                    }
                }
            }
        }
    }

    /** Journey tier (with a claim chip) and level, side by side. */
    @Composable
    private fun Bars(open: Intent, b: Board, chipLong: Boolean) {
        Row(GlanceModifier.fillMaxWidth()) {
            val j = b.journey
            Column(GlanceModifier.defaultWeight().clickable(actionStartActivity(deepLink(open, "journey")))) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (j == null) "🗺️ Journey" else "${j.season.emoji} ${if (chipLong) "Tier " else ""}${j.tier}/${Journey.TIERS}", maxLines = 1,
                        modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = LocalWidgetLook.current.text, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                    val n = j?.claimable?.size ?: 0
                    if (n > 0) Box(GlanceModifier.background(ImageProvider(R.drawable.widget_chip)).padding(horizontal = 6.dp, vertical = 1.dp)) {
                        Text(if (chipLong) "🎁 $n to claim" else "🎁 $n", maxLines = 1, style = TextStyle(color = ColorProvider(Color(0xFF2A1405)), fontSize = 10.sp, fontWeight = FontWeight.Bold))
                    }
                }
                Spacer(GlanceModifier.height(3.dp))
                SegBar(when { j == null -> 0f; j.finished -> 1f; else -> j.into.toFloat() / j.needed.coerceAtLeast(1) }, R.drawable.widget_seg_journey)
            }
            Spacer(GlanceModifier.width(12.dp))
            val l = b.level
            Column(GlanceModifier.defaultWeight()) {
                Text(if (l == null) "⭐ Level" else "⭐ Lv ${l.level}" + if (chipLong) " · ${l.title}" else "", maxLines = 1,
                    style = TextStyle(color = LocalWidgetLook.current.text, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.height(3.dp))
                SegBar(l?.frac ?: 0f, R.drawable.widget_seg_xp)
            }
        }
    }

    /** A 10-segment bar (Glance has no weighted widths, and drawables keep the rounded ends on every Android version). */
    @Composable
    private fun SegBar(frac: Float, on: Int) {
        val filled = TodayBoard.segments(frac)
        val track = LocalWidgetLook.current.segTrack
        Row(GlanceModifier.fillMaxWidth().height(6.dp)) {
            for (i in 0 until 10) Box(GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 1.dp)) {
                Box(GlanceModifier.fillMaxSize().background(if (i < filled) ImageProvider(on) else track)) {}
            }
        }
    }

    private fun deepLink(open: Intent, where: String) = Intent(open).putExtra(EXTRA_OPEN, where)

    companion object {
        val SMALL = DpSize(110.dp, 110.dp)
        val MEDIUM = DpSize(250.dp, 110.dp)
        val LARGE = DpSize(250.dp, 260.dp)
        const val SETUP = "Open Game Library to set up"
        const val SYNC = "Open Game Library to sync your games"
        private const val NO_PICK = "Nothing picked yet"

        suspend fun refresh(context: Context) { runCatching { TodayWidget().updateAll(context) } }

        /**
         * Reads everything the board needs, off the main thread. Each part fails on its own (and just goes missing);
         * the board never throws. A fresh install (no games yet) gets the friendly set-up state.
         */
        suspend fun load(context: Context, repo: Repo, today: LocalDate = LocalDate.now(), withPet: Boolean = true): Board = withContext(Dispatchers.IO) {
            runCatching {
                val games = runCatching { repo.games.value.ifEmpty { repo.loadGames() } }.getOrDefault(emptyList())
                if (games.isEmpty()) return@runCatching Board(setup = if (runCatching { repo.hasAccount }.getOrDefault(false)) SYNC else SETUP)
                val gm = games.associateBy { it.appid }
                val ws = Plan.weekStart(today)
                val view = runCatching { repo.plans.view(ws, today) }.getOrNull()
                val strip = TodayBoard.strip(view?.items ?: emptyList(), ws, today, view?.played ?: emptyMap())
                val quests = runCatching { TodayBoard.quests(repo.progress.questStates(gm, today).filter { !it.weekly }.map { it.quest to it.done }) }.getOrNull()
                val weekLine = runCatching { view?.line }.getOrNull()
                val pet = if (withPet) runCatching { repo.pet(today) }.getOrNull() else null
                Board(
                    pick = runCatching { PickWidget.todaysPick(repo, games) }.getOrNull(),
                    minutes = runCatching { repo.db.int("session_minutes", 15) }.getOrDefault(15),
                    strip = strip,
                    weekLine = weekLine,
                    journey = runCatching { repo.journey.state(today) }.getOrNull(),
                    level = runCatching { repo.progress.level() }.getOrNull(),
                    quests = quests,
                    pet = pet,
                    petBitmap = pet?.let { runCatching { PetWidget.render(context, it) }.getOrNull() },
                    cheer = TodayBoard.cheer(weekLine, quests, LocalTime.now().hour),
                )
            }.getOrElse { Board(setup = SETUP) }
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TodayWidget()
}
