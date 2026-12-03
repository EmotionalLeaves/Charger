package com.emotionalleaves.gamelibrary.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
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
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.Advent
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.widget.Widgets.widgetFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.random.Random

const val EXTRA_PLAY_APPID = "play_appid"

/**
 * "Today's pick", art first, like the app's Today stage: the game's art edge to edge under a soft scrim, its name (as
 * words, not a logo), one line on why, a bright ▶ Play that starts the session straight away, and ↻ for something
 * else (changed right here, no app needed). Small (2×2) is the art and Play; wide (4×2) adds the name and the why;
 * big (4×3) adds your next goal in it and the wheel.
 */
class PickWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as? GameLibraryApp
        if (app == null) { provideContent { PickContent(context, Card(setup = TodayWidget.SETUP), null, WidgetLook(WidgetLook.Mode.DARK)) }; return }
        suspend fun all(): Triple<Card, Bitmap?, WidgetLook> {
            val c = load(app.repo)
            val art = c.pick?.let { WidgetArt.load(context, it.appid) }
            return Triple(c, art, withContext(Dispatchers.IO) { WidgetLook.of(app.repo.db) })
        }
        val first = all()
        provideContent {
            val (c, art, look) = rememberWidgetData(first) { all() }
            PickContent(context, c, art, look)
        }
    }

    /** What the widget shows. [setup] is set (and the rest empty) when there's no pick to show yet. */
    data class Card(
        val setup: String? = null,
        val pick: GameView? = null,
        val reason: String = "",
        /** The session length ▶ Play starts with (today's plan's, or your usual). */
        val minutes: Int = 15,
        /** Today's plan's length, if this game is planned today (passed on to the session). */
        val planned: Int? = null,
        /** This game's ★ Next up, if it has one. */
        val goal: String? = null,
        val packs: Int = 0,
        val door: Boolean = false,
    )

    companion object {
        val SMALL = DpSize(110.dp, 110.dp)
        val MEDIUM = DpSize(250.dp, 110.dp)
        val LARGE = DpSize(250.dp, 180.dp)

        /** Same rule as Today: today's Play plan, then your pinned Up next, otherwise a pick that stays the same all day. */
        fun todaysPick(app: GameLibraryApp, games: List<GameView>): GameView? = todaysPick(app.repo, games)

        fun todaysPick(repo: Repo, games: List<GameView>): GameView? {
            val shown = repo.db.str("today_pick").split(':')
            if (shown.size == 2 && shown[0] == LocalDate.now().toString()) games.firstOrNull { it.appid == shown[1].toIntOrNull() }?.let { return it }
            // Your Play plan for today beats the usual pick.
            val resting = repo.snoozed()
            repo.plans.openToday().filter { it.appid !in resting }.firstNotNullOfOrNull { p -> games.firstOrNull { it.appid == p.appid } }?.let { return it }
            val sn = repo.snoozed()
            val pinned = repo.db.intList("up_next").mapNotNull { a -> games.firstOrNull { it.appid == a } }.filter { Logic.eligible(it) && it.appid !in sn }
            return pinned.firstOrNull() ?: Logic.pick(games, null, Random(LocalDate.now().toEpochDay()), sn)
        }

        /** Everything the widget shows, read off the main thread. Each part fails on its own; this never throws. */
        suspend fun load(repo: Repo, today: LocalDate = LocalDate.now()): Card = withContext(Dispatchers.IO) {
            runCatching {
                val games = runCatching { repo.games.value.ifEmpty { repo.loadGames() } }.getOrDefault(emptyList())
                if (games.isEmpty()) return@runCatching Card(setup = if (runCatching { repo.hasAccount }.getOrDefault(false)) TodayWidget.SYNC else TodayWidget.SETUP)
                val pick = todaysPick(repo, games) ?: return@runCatching Card(setup = NOTHING)
                val plan = runCatching { repo.plans.openToday(today).firstOrNull { it.appid == pick.appid } }.getOrNull()
                val note = runCatching {
                    repo.db.one("SELECT note FROM sessions WHERE appid=? AND note IS NOT NULL ORDER BY started_at DESC LIMIT 1", pick.appid) { it.getString(0) }
                }.getOrNull()
                Card(
                    pick = pick,
                    reason = WidgetPicks.reason(pick, plan, note),
                    minutes = plan?.minutes ?: runCatching { repo.db.int("session_minutes", 15) }.getOrDefault(15),
                    planned = plan?.minutes,
                    goal = runCatching { repo.goals.nextUp(pick.appid)?.text }.getOrNull(),
                    packs = runCatching { repo.progress.packsAvailable() }.getOrDefault(0),
                    door = runCatching {
                        Advent.season(today) && today.dayOfMonth <= Advent.DOORS && today.dayOfMonth !in repo.progress.adventOpened(today.year)
                    }.getOrDefault(false),
                )
            }.getOrElse { Card(setup = TodayWidget.SETUP) }
        }

        /**
         * ↻ on a widget: something else, right here. Moves the app's own "Something else" counter on as well (and
         * remembers what it chose for it), so Today in the app shows the same game. Returns the new pick, or null.
         */
        fun reroll(repo: Repo, today: LocalDate = LocalDate.now()): GameView? {
            val games = repo.games.value.ifEmpty { repo.loadGames() }
            val cur = todaysPick(repo, games)?.appid
            val shown = WidgetPicks.shown(repo.db.str(WidgetPicks.SHOWN), today)
            val n = repo.db.int("reroll", 0) + 1
            val next = WidgetPicks.next(games, cur, shown, repo.db.intList("up_next"), repo.snoozed(today), Random("$today|widget|$n".hashCode())) ?: return null
            repo.db.set("reroll", n)
            repo.db.set(WidgetPicks.REROLL, WidgetPicks.Reroll(today, n, next.appid).encode())
            repo.db.set(WidgetPicks.SHOWN, WidgetPicks.encodeShown(today, shown + listOfNotNull(cur) + next.appid))
            repo.db.set("today_pick", "$today:${next.appid}")
            repo.bump()
            return next
        }

        const val NOTHING = "Nothing to pick right now. Open Game Library to choose."

        suspend fun refresh(context: Context) { runCatching { PickWidget().updateAll(context) } }
    }
}

/** ↻ "Something else" on a widget. */
class RerollPickAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext as? GameLibraryApp ?: return
        withContext(Dispatchers.IO) { runCatching { PickWidget.reroll(app.repo) } }
        Widgets.refreshAll(context, now = true)
    }
}

class PickWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = PickWidget()
}

// ------------------------------------------------------------------ the look (shared with the Session widget's "ready" state)

@Composable
internal fun PickContent(context: Context, c: PickWidget.Card, art: Bitmap?, look: WidgetLook) {
    val pick = c.pick
    if (pick == null) { SetupCard(context, c.setup ?: TodayWidget.SETUP, look); return }
    val size = LocalSize.current
    ArtStage(context, art, pick.name) {
        when {
            size.width >= PickWidget.LARGE.width && size.height >= PickWidget.LARGE.height -> PickLarge(context, c, pick, size.height >= 220.dp)
            size.width >= PickWidget.MEDIUM.width -> PickMedium(context, c, pick)
            else -> PickSmall(context, c, pick)
        }
    }
}

@Composable
private fun PickSmall(context: Context, c: PickWidget.Card, pick: GameView) {
    Column(GlanceModifier.fillMaxSize().padding(10.dp)) {
        Row(GlanceModifier.fillMaxWidth()) {
            Spacer(GlanceModifier.defaultWeight())
            RerollButton()
        }
        Spacer(GlanceModifier.defaultWeight())
        PlayPill(context, pick.appid, c.planned, "▶  Play", GlanceModifier.fillMaxWidth())
    }
}

@Composable
private fun PickMedium(context: Context, c: PickWidget.Card, pick: GameView) {
    Column(GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
        TopRow(context, c)
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(GlanceModifier.defaultWeight()) {
                Text(pick.name, maxLines = 1, style = TextStyle(color = ColorProvider(Widgets.ON_ART), fontSize = 18.sp, fontWeight = FontWeight.Bold))
                if (c.reason.isNotEmpty()) Text(c.reason, maxLines = 1, style = TextStyle(color = ColorProvider(Widgets.ON_ART_SOFT), fontSize = 12.sp))
            }
            Spacer(GlanceModifier.width(10.dp))
            PlayPill(context, pick.appid, c.planned, "▶  ${c.minutes} min")
        }
    }
}

@Composable
private fun PickLarge(context: Context, c: PickWidget.Card, pick: GameView, roomy: Boolean) {
    Column(GlanceModifier.fillMaxSize().padding(16.dp)) {
        TopRow(context, c)
        Spacer(GlanceModifier.defaultWeight())
        Text(pick.name, maxLines = if (roomy) 2 else 1, style = TextStyle(color = ColorProvider(Widgets.ON_ART), fontSize = 22.sp, fontWeight = FontWeight.Bold))
        if (c.reason.isNotEmpty()) {
            Spacer(GlanceModifier.height(2.dp))
            Text(c.reason, maxLines = if (roomy) 2 else 1, style = TextStyle(color = ColorProvider(Widgets.ON_ART_SOFT), fontSize = 13.sp))
        }
        c.goal?.let { g ->
            Spacer(GlanceModifier.height(4.dp))
            Text("🎯 Next: $g", maxLines = 1, style = TextStyle(color = ColorProvider(Widgets.ON_ART_ACCENT), fontSize = 13.sp, fontWeight = FontWeight.Medium))
        }
        Spacer(GlanceModifier.height(10.dp))
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PlayPill(context, pick.appid, c.planned, "▶  Play · ${c.minutes} min", GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(8.dp))
            // The wheel, for when none of it appeals.
            GlassButton("🎡", 40, Widgets.deepLink(context, "spin").let { actionStartActivity(it) })
        }
    }
}

/** "🎮 Today's pick" on a dark chip, the little extras (an Advent door, card packs), and ↻. */
@Composable
private fun TopRow(context: Context, c: PickWidget.Card) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ArtChip("🎮 Today's pick")
        Spacer(GlanceModifier.defaultWeight())
        if (c.door) { GlassButton("🎄", 32, actionStartActivity(Widgets.deepLink(context, "advent"))); Spacer(GlanceModifier.width(6.dp)) }
        if (c.packs > 0) { ArtChip("🃏 ${c.packs}", gold = true, action = actionStartActivity(Widgets.deepLink(context, "packs"))); Spacer(GlanceModifier.width(6.dp)) }
        RerollButton()
    }
}

@Composable
private fun RerollButton() = GlassButton("↻", 32, actionRunCallback<RerollPickAction>())

// ------------------------------------------------------------------ shared art pieces

/**
 * The art stage: dark ground, the game's art edge to edge (or a soft glow when it has none), a scrim that keeps the
 * words readable on any picture, then [content]. Tapping anywhere opens the app.
 */
@Composable
internal fun ArtStage(context: Context, art: Bitmap?, name: String?, tap: android.content.Intent = Widgets.open(context), content: @Composable () -> Unit) {
    Box(GlanceModifier.fillMaxSize().widgetFrame().background(Widgets.STAGE).clickable(actionStartActivity(tap))) {
        if (art != null) Image(ImageProvider(art), contentDescription = name, modifier = GlanceModifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Image(ImageProvider(R.drawable.widget_stage_glow), contentDescription = null, modifier = GlanceModifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Image(ImageProvider(R.drawable.widget_art_scrim), contentDescription = null, modifier = GlanceModifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        content()
    }
}

/** The bright pill: white with ink words, like the app's Play button. Starts the session straight away. */
@Composable
internal fun PlayPill(context: Context, appid: Int, planned: Int?, label: String, modifier: GlanceModifier = GlanceModifier) {
    Box(modifier.height(40.dp).background(ImageProvider(R.drawable.widget_play_pill)).padding(horizontal = 16.dp)
        .clickable(actionStartActivity(Widgets.play(context, appid, planned))), contentAlignment = Alignment.Center) {
        Text(label, maxLines = 1, style = TextStyle(color = ColorProvider(Widgets.PILL_INK), fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
    }
}

/** A round smoked-glass button on the art. */
@Composable
internal fun GlassButton(label: String, dp: Int, action: androidx.glance.action.Action) {
    Box(GlanceModifier.size(dp.dp).background(ImageProvider(R.drawable.widget_glass)).clickable(action), contentAlignment = Alignment.Center) {
        Text(label, style = TextStyle(color = ColorProvider(Widgets.ON_ART), fontSize = (dp * 0.45f).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
    }
}

/** A small label on a dark chip (words on art never sit on the bare picture). */
@Composable
internal fun ArtChip(text: String, gold: Boolean = false, action: androidx.glance.action.Action? = null) {
    val m = GlanceModifier.background(ImageProvider(R.drawable.widget_glass_chip)).padding(horizontal = 9.dp, vertical = 4.dp)
    Box(if (action != null) m.clickable(action) else m) {
        Text(text, maxLines = 1, style = TextStyle(color = ColorProvider(if (gold) androidx.compose.ui.graphics.Color(0xFFFBBF24) else Widgets.ON_ART_SOFT),
            fontSize = 11.sp, fontWeight = FontWeight.Medium))
    }
}

/** Nothing to show yet: one kind line on the card, in the widget look (Light, Dark or like your phone). */
@Composable
internal fun SetupCard(context: Context, text: String, look: WidgetLook) {
    Column(GlanceModifier.fillMaxSize().widgetFrame().background(look.boardBg).padding(14.dp).clickable(actionStartActivity(Widgets.open(context))),
        verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🎮 Game Library", style = TextStyle(color = look.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold))
        Spacer(GlanceModifier.height(6.dp))
        Text(text, maxLines = 3, style = TextStyle(color = look.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
    }
}
