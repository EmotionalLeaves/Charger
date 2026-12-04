package com.emotionalleaves.gamelibrary.widget

import android.content.Context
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
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.GoalStore
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.Rewards
import com.emotionalleaves.gamelibrary.domain.Goal
import com.emotionalleaves.gamelibrary.notify.PlaySessions
import com.emotionalleaves.gamelibrary.widget.Widgets.widgetFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "🎯 Next step": the one ★ Next up of the game you're playing (the session's, else today's pick, else the game you
 * played last), with a circle to tick it off right here (the same XP as in the app, once per goal ever), a quiet
 * "Undo" for ten minutes after, and ＋ to open that game's Goals & notes. In the widget look (Light, Dark, like my phone).
 */
class NextStepWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as? GameLibraryApp
        if (app == null) { provideContent { SetupCard(context, TodayWidget.SETUP, WidgetLook(WidgetLook.Mode.DARK)) }; return }
        suspend fun all() = load(app.repo) to withContext(Dispatchers.IO) { WidgetLook.of(app.repo.db) }
        val first = all()
        provideContent {
            val (c, look) = rememberWidgetData(first) { all() }
            NextStepContent(context, c, look)
        }
    }

    /**
     * What the widget shows: [game] ([appid]) and its next step [goal] (null: none yet, so ＋ invites one), the goal a
     * step belongs to ([partOf], with [stepOf] "Step 2 of 4"), and a tick made here a moment ago ([ticked]).
     * [setup] instead when there's no library yet.
     */
    data class Card(
        val setup: String? = null,
        val appid: Int = 0,
        val game: String = "",
        val goal: Goal? = null,
        val partOf: String? = null,
        val stepOf: String? = null,
        val ticked: NextStepPick.Ticked? = null,
    )

    companion object {
        val SMALL = DpSize(110.dp, 110.dp)
        val MEDIUM = DpSize(200.dp, 90.dp)
        val GOAL = ActionParameters.Key<Long>("goal")

        suspend fun load(repo: Repo, now: Long = ProgressStore.now()): Card = withContext(Dispatchers.IO) {
            runCatching {
                val games = runCatching { repo.games.value.ifEmpty { repo.loadGames() } }.getOrDefault(emptyList())
                if (games.isEmpty()) return@runCatching Card(setup = if (runCatching { repo.hasAccount }.getOrDefault(false)) TodayWidget.SYNC else TodayWidget.SETUP)
                val ticked = NextStepPick.Ticked.decode(repo.db.str(NextStepPick.TICKED))?.takeIf { it.fresh(now) }
                val session = runCatching { PlaySessions.open(repo.db, now)?.appid }.getOrNull()
                val pick = runCatching { PickWidget.todaysPick(repo, games)?.appid }.getOrNull()
                val choice = NextStepPick.choose(repo.goals.nextUps(), session, pick, games)
                val appid = choice?.appid ?: NextStepPick.addTarget(session, pick, games) ?: 0
                val name = games.firstOrNull { it.appid == appid }?.name ?: ""
                val goal = choice?.goal
                val all = if (goal?.parentId != null) repo.goals.forGame(appid) else emptyList()
                Card(appid = appid, game = name, goal = goal, partOf = goal?.let { NextStepPick.partOf(it, all) }, stepOf = goal?.let { NextStepPick.stepOf(it, all) }, ticked = ticked)
            }.getOrElse { Card(setup = TodayWidget.SETUP) }
        }

        /** Ticks [goalId] the way the app does (XP once per goal, the star moves on) and remembers it for "Undo". */
        fun tick(repo: Repo, goalId: Long, now: Long = ProgressStore.now()): GoalStore.Completion? {
            val g = repo.goals.get(goalId)?.takeIf { !it.done } ?: return null
            val games = repo.games.value.ifEmpty { repo.loadGames() }.associateBy { it.appid }
            val c = repo.goals.complete(goalId, games, now)
            if (c.finished.isEmpty()) return null
            repo.db.set(NextStepPick.TICKED, NextStepPick.Ticked(now, g.appid, c.rewards.xp, c.finished, c.starFrom, c.starTo, g.text).encode())
            repo.bump()
            return c
        }

        /** Takes the widget's last tick back (the XP stays, as in the app: it can't be earned twice anyway). */
        fun undo(repo: Repo, now: Long = ProgressStore.now()): Boolean {
            val t = NextStepPick.Ticked.decode(repo.db.str(NextStepPick.TICKED))?.takeIf { it.undoable(now) } ?: return false
            repo.goals.undo(GoalStore.Completion(Rewards(), t.finished, t.starFrom, t.starTo))
            repo.db.set(NextStepPick.TICKED, "")
            repo.bump()
            return true
        }
    }
}

/** The circle: ticks the goal off. */
class TickGoalAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext as? GameLibraryApp ?: return
        val id = parameters[NextStepWidget.GOAL] ?: return
        withContext(Dispatchers.IO) {
            runCatching { NextStepWidget.tick(app.repo, id) }
            // The session's shade shows the next step too.
            runCatching { PlaySessions.open(app.repo.db)?.let { PlaySessions.refresh(context, app.repo, it.id) } }
        }
        Widgets.refreshAll(context, now = true)
    }
}

/** "Undo" after a tick. */
class UndoGoalAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext as? GameLibraryApp ?: return
        withContext(Dispatchers.IO) {
            runCatching { NextStepWidget.undo(app.repo) }
            runCatching { PlaySessions.open(app.repo.db)?.let { PlaySessions.refresh(context, app.repo, it.id) } }
        }
        Widgets.refreshAll(context, now = true)
    }
}

class NextStepWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = NextStepWidget()
}

@Composable
internal fun NextStepContent(context: Context, c: NextStepWidget.Card, look: WidgetLook) {
    if (c.setup != null) { SetupCard(context, c.setup, look); return }
    val goals = Widgets.deepLink(context, if (c.appid != 0) "goals:${c.appid}" else "goals")
    val narrow = LocalSize.current.width < NextStepWidget.MEDIUM.width
    val goal = c.goal
    val tick = goal?.let { actionRunCallback<TickGoalAction>(actionParametersOf(NextStepWidget.GOAL to it.id)) }
    Column(GlanceModifier.fillMaxSize().widgetFrame().background(look.boardBg).padding(horizontal = 12.dp, vertical = 10.dp)
        .clickable(actionStartActivity(goals))) {
        // The top line: what this is (or, for a moment after a tick, what you ticked and Undo), and ＋.
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (narrow && tick != null) { CheckRing(28, tick); Spacer(GlanceModifier.width(4.dp)) }
            val t = c.ticked
            if (t != null && !narrow) {
                Text(NextStepPick.tickedLine(t), maxLines = 1, modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = look.good, fontSize = 12.sp, fontWeight = FontWeight.Medium))
                UndoLink(look)
            } else Text(if (narrow || c.game.isEmpty()) "🎯" + (if (narrow && tick != null) "" else " Next step") else "🎯 Next step · ${c.game}", maxLines = 1,
                modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = look.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.width(6.dp))
            Box(GlanceModifier.size(28.dp).background(look.panel).clickable(actionStartActivity(goals)), contentAlignment = Alignment.Center) {
                Text("＋", style = TextStyle(color = look.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
            }
        }
        Spacer(GlanceModifier.height(4.dp))
        if (goal == null || tick == null) {
            Text(if (c.ticked != null) "All done here ✨" else "No next step yet", maxLines = 1,
                style = TextStyle(color = look.text, fontSize = 15.sp, fontWeight = FontWeight.Bold))
            val t = c.ticked
            // 2×2 has no room for the tick on the top line: its Undo goes here, so ticking the last step can still be taken back.
            if (narrow && t != null) Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("✓ +${t.xp} XP", maxLines = 1, modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = look.good, fontSize = 11.sp, fontWeight = FontWeight.Medium))
                UndoLink(look)
            }
            Text(if (c.game.isNotEmpty()) "Tap ＋ to add one for ${c.game}" else "Tap ＋ to add one", maxLines = if (narrow && t != null) 1 else 2,
                style = TextStyle(color = look.muted, fontSize = 12.sp))
            return@Column
        }
        if (narrow) {
            // 2×2: the circle sits up top; the goal gets the room, and the game (or the tick and Undo) goes underneath.
            Text(goal.text, maxLines = 3, modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = look.text, fontSize = 13.sp, fontWeight = FontWeight.Bold))
            val t = c.ticked
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (t != null) {
                    Text("✓ +${t.xp} XP", maxLines = 1, modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = look.good, fontSize = 11.sp, fontWeight = FontWeight.Medium))
                    UndoLink(look)
                } else Text(c.game, maxLines = 1, style = TextStyle(color = look.muted, fontSize = 11.sp))
            }
        } else Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            CheckRing(34, tick)
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                // With the tick on the top line, the game's name moves down here.
                val part = listOfNotNull(c.game.takeIf { c.ticked != null && it.isNotEmpty() }, c.stepOf, c.partOf).joinToString(" · ")
                if (part.isNotEmpty()) Text(part, maxLines = 1, style = TextStyle(color = look.muted, fontSize = 11.sp))
                Text(goal.text, maxLines = 2, style = TextStyle(color = look.text, fontSize = 15.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
private fun UndoLink(look: WidgetLook) {
    Text("Undo", modifier = GlanceModifier.padding(horizontal = 4.dp, vertical = 2.dp).clickable(actionRunCallback<UndoGoalAction>()),
        style = TextStyle(color = look.text, fontSize = 12.sp, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline))
}

/** The empty circle you tap to tick a goal (a ring that reads on the light and the dark card). */
@Composable
private fun CheckRing(dp: Int, tick: androidx.glance.action.Action) {
    // A little bigger touch target than the ring itself.
    Box(GlanceModifier.size((dp + 4).dp).clickable(tick), contentAlignment = Alignment.Center) {
        Box(GlanceModifier.size(dp.dp).background(ImageProvider(R.drawable.widget_check_ring))) {}
    }
}
