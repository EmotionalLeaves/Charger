package com.emotionalleaves.gamelibrary.widget

import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Goal
import com.emotionalleaves.gamelibrary.domain.Goals
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.Plan
import com.emotionalleaves.gamelibrary.domain.PlaySession
import java.time.LocalDate
import kotlin.random.Random

/*
 * The pure choices behind the home-screen widgets: what each one shows. Nothing here touches Android or the database
 * (the widgets read the data, then ask these), so every rule is unit-tested in WidgetDataTest.
 */

/** Today's pick on the home screen, and its "↻ something else". */
object WidgetPicks {
    /** Setting: the last ↻ on a widget, "day|reroll|appid" (see [Reroll]). */
    const val REROLL = "widget_reroll"
    /** Setting: every game a widget's ↻ has shown today, "day|a,b,c" (so ↻ walks through new games, not back and forth). */
    const val SHOWN = "widget_shown"

    /**
     * A ↻ on a widget: on [day] it moved the app's own "Something else" counter to [reroll] and chose [appid]. The app's
     * Today shows the same game for that counter, so the widget and the app agree; "Something else" in the app moves on.
     */
    data class Reroll(val day: LocalDate, val reroll: Int, val appid: Int) {
        fun encode() = "$day|$reroll|$appid"

        companion object {
            fun decode(s: String): Reroll? {
                val p = s.split('|')
                if (p.size != 3) return null
                val d = runCatching { LocalDate.parse(p[0]) }.getOrNull() ?: return null
                return Reroll(d, p[1].toIntOrNull() ?: return null, p[2].toIntOrNull() ?: return null)
            }
        }
    }

    /** The game Today should show at [reroll] on [day] because a widget's ↻ chose it (only with no mood picked). */
    fun fromWidget(saved: String, day: LocalDate, reroll: Int, mood: String?): Int? {
        if (mood != null) return null
        val r = Reroll.decode(saved) ?: return null
        return r.appid.takeIf { r.day == day && r.reroll == reroll }
    }

    /** The games ↻ has already shown on [day], from [SHOWN]. */
    fun shown(saved: String, day: LocalDate): List<Int> {
        val p = saved.split('|')
        if (p.size != 2 || p[0] != day.toString()) return emptyList()
        return p[1].split(',').mapNotNull { it.toIntOrNull() }
    }

    fun encodeShown(day: LocalDate, appids: List<Int>) = "$day|" + appids.distinct().takeLast(40).joinToString(",")

    /**
     * What ↻ brings next, never the game on screen: your pinned Up next (in order) first, then a weighted pick from
     * the games not yet shown today; once everything has had its turn the round starts again. Snoozed games rest.
     */
    fun next(games: List<GameView>, current: Int?, shown: List<Int>, pinned: List<Int>, snoozed: Set<Int>, rng: Random): GameView? {
        val pool = games.filter { Logic.eligible(it) && it.appid !in snoozed }
        if (pool.isEmpty()) return null
        val seen = shown.toSet() + listOfNotNull(current)
        pinned.firstOrNull { it !in seen }?.let { a -> pool.firstOrNull { it.appid == a } }?.let { return it }
        val fresh = pool.filter { it.appid !in seen }
        val from = fresh.ifEmpty { pool.filter { it.appid != current } }
        if (from.isEmpty()) return null
        return Logic.pick(from, null, rng)
    }

    /** The one line under the title: why this game (today's plan, your last note, or the usual reasons). */
    fun reason(g: GameView, plan: Plan.Item?, lastNote: String?): String =
        plan?.let { "📅 Planned for today · " + Plan.describe(it) } ?: Logic.pickReason(g, null, lastNote)
}

/** "🎯 Next step": whose ★ Next up to show, and the little "ticked" moment after a tick (with its undo). */
object NextStepPick {
    /** Setting: the last tick on the widget (see [Ticked]). */
    const val TICKED = "widget_goal_ticked"
    /** How long "✓ Ticked · Undo" shows on the widget. */
    const val UNDO_S = 10 * 60L
    /** How long its Undo still works (the widget may only redraw a while later). */
    const val UNDO_MAX_S = 6 * 3600L

    /** Why this game: the session you're in, today's pick, a game you're playing, or the one you played last. */
    enum class Why { SESSION, PICK, PLAYING, RECENT }

    /** The widget's game ([appid], with [goal] its next step, or null when it has none yet). */
    data class Choice(val appid: Int, val goal: Goal?, val why: Why)

    /**
     * Whose next step: in a session, that game's (even with none yet: then the widget offers to add one, never another
     * game's goal). Otherwise today's pick if it has one, then the games you're playing, then any game with a next
     * step, the most recently played first. Null when no game has a next step at all.
     */
    fun choose(nextUps: Map<Int, Goal>, sessionAppid: Int?, pickAppid: Int?, games: List<GameView>): Choice? {
        if (sessionAppid != null) return Choice(sessionAppid, nextUps[sessionAppid], Why.SESSION)
        if (pickAppid != null) nextUps[pickAppid]?.let { return Choice(pickAppid, it, Why.PICK) }
        val gm = games.associateBy { it.appid }
        val order = compareByDescending<Map.Entry<Int, Goal>> { gm[it.key]?.lastPlayed ?: 0L }.thenByDescending { it.value.createdAt }.thenBy { it.key }
        val withGoals = nextUps.entries.filter { it.key in gm || gm.isEmpty() }
        withGoals.filter { gm[it.key]?.status == "Playing" }.sortedWith(order).firstOrNull()?.let { return Choice(it.key, it.value, Why.PLAYING) }
        return withGoals.sortedWith(order).firstOrNull()?.let { Choice(it.key, it.value, Why.RECENT) }
    }

    /** The game "＋" adds a goal to when there's no next step anywhere: the session's, today's pick, or the last played. */
    fun addTarget(sessionAppid: Int?, pickAppid: Int?, games: List<GameView>): Int? =
        sessionAppid ?: pickAppid ?: games.filter { it.lastPlayed > 0 }.maxByOrNull { it.lastPlayed }?.appid

    /** The small line over a step: the goal it belongs to ("Part of: Beat the game"); null for a goal. */
    fun partOf(goal: Goal, all: List<Goal>): String? = goal.parentId?.let { p -> all.firstOrNull { it.id == p }?.text }

    /** "Step 2 of 4" for a step (counting the done ones), null for a goal. */
    fun stepOf(goal: Goal, all: List<Goal>): String? {
        val p = goal.parentId ?: return null
        val steps = Goals.trees(all).firstOrNull { it.goal.id == p }?.steps ?: return null
        val doneFirst = steps.filter { it.done } + steps.filter { !it.done }
        val i = doneFirst.indexOfFirst { it.id == goal.id }
        return if (i < 0) null else "Step ${i + 1} of ${steps.size}"
    }

    /** A tick made on the widget: what it was, the XP, and what [com.emotionalleaves.gamelibrary.data.GoalStore.undo] needs. */
    data class Ticked(val at: Long, val appid: Int, val xp: Int, val finished: List<Long>, val starFrom: Long?, val starTo: Long?, val text: String) {
        fun encode() = listOf(at, appid, xp, finished.joinToString(","), starFrom ?: "", starTo ?: "", text.replace('\n', ' ')).joinToString("|")

        /** Still worth showing at [now]. */
        fun fresh(now: Long) = now - at in 0..UNDO_S

        /** Its Undo still works at [now]. */
        fun undoable(now: Long) = now - at in 0..UNDO_MAX_S

        companion object {
            fun decode(s: String): Ticked? {
                val p = s.split('|', limit = 7)
                if (p.size != 7) return null
                return runCatching {
                    Ticked(p[0].toLong(), p[1].toInt(), p[2].toInt(), p[3].split(',').filter { it.isNotBlank() }.map { it.toLong() },
                        p[4].toLongOrNull(), p[5].toLongOrNull(), p[6])
                }.getOrNull()?.takeIf { it.finished.isNotEmpty() }
            }
        }
    }

    /** "✓ Ticked ‘Beat the Hydra’ · +10 XP". */
    fun tickedLine(t: Ticked): String = "✓ " + short(t.text, 28) + if (t.xp > 0) " · +${t.xp} XP" else ""

    internal fun short(t: String, max: Int) = if (t.length <= max) t else t.take(max - 1).trimEnd() + "…"
}

/** "⏱️ Session": what the session widget says while a session runs. */
object SessionCard {
    /**
     * The quiet line under the clock: "of 30 min · until 16:45", then "30 min done ✓" once the plan is over. [short]
     * (beside the buttons): just "until 16:45" / "30 min done ✓".
     */
    fun line(now: Long, c: PlaySession.Clock, endsAt: String, short: Boolean = false): String = when {
        !c.overtime(now) -> if (short) "until $endsAt" else "of ${PlaySession.duration(c.minutes)} · until $endsAt"
        short -> "${PlaySession.duration(c.minutes)} done ✓"
        else -> "${PlaySession.duration(c.minutes)} done ✓ · Done when you're ready"
    }

    /** The Chronometer's base (in [elapsedRealtimeMs]'s clock) so it shows the time played since [startedAt] (epoch seconds). */
    fun chronoBase(nowEpochMs: Long, startedAt: Long, elapsedRealtimeMs: Long): Long =
        elapsedRealtimeMs - (nowEpochMs - startedAt * 1000L).coerceAtLeast(0)
}

/** Art for widgets: the crop that turns a wide (or any) picture into the widget's one shared bitmap. */
object WidgetArtCrop {
    /** The widgets' art bitmap: 4:3 (cropped again by each size), and never more than 600 px wide. */
    const val W = 600
    const val H = 450

    /** The centred part of a [w]×[h] picture with the aspect of [tw]×[th]: left, top, right, bottom. */
    fun centre(w: Int, h: Int, tw: Int = W, th: Int = H): IntArray {
        if (w <= 0 || h <= 0) return intArrayOf(0, 0, 0, 0)
        return if (w.toLong() * th > h.toLong() * tw) {
            val cw = (h.toLong() * tw / th).toInt().coerceIn(1, w)
            val l = (w - cw) / 2
            intArrayOf(l, 0, l + cw, h)
        } else {
            val ch = (w.toLong() * th / tw).toInt().coerceIn(1, h)
            val t = (h - ch) / 2
            intArrayOf(0, t, w, t + ch)
        }
    }

    /** The output size for a crop of [cw]×[ch]: at most [W]×[H], never upscaled. */
    fun outSize(cw: Int, ch: Int): Pair<Int, Int> {
        if (cw <= W && ch <= H) return cw.coerceAtLeast(1) to ch.coerceAtLeast(1)
        val s = minOf(W.toFloat() / cw, H.toFloat() / ch)
        return (cw * s).toInt().coerceAtLeast(1) to (ch * s).toInt().coerceAtLeast(1)
    }
}
