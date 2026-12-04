package com.emotionalleaves.gamelibrary.domain

import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt

/**
 * Session mode: the pure timing rules behind a play session (the full-screen view, the shade notification and the
 * gentle hyperfocus care). Times are epoch seconds. Nothing here touches Android or the database.
 *
 * Care is two soft moments at most per session, never a nag:
 * - [Care.TIME_UP] when the planned time ends ("Time's up for Hades: finish your moment, then stretch?"). Asking for
 *   more time (+15 min) is a new plan you chose, so its end gets one of these too.
 * - [Care.STRETCH] once, only if the session is still open well past the plan ([BEYOND_S]) and at least [LONG_S] in.
 * "I'm still happily playing" snoozes both for the rest of the session. A moment the phone slept through by more
 * than [STALE_S] is let go rather than sent late.
 */
object PlaySession {
    /** What "+15 min" adds. */
    const val EXTEND_MIN = 15
    /** The longest plan a session can grow to. */
    const val MAX_MIN = 8 * 60
    /** The stretch moment never comes sooner than this far into a session ("~2 hours")… */
    const val LONG_S = 2 * 3600L
    /** …nor sooner than this far past the plan ("well beyond plan"). */
    const val BEYOND_S = 45 * 60L
    /** A care moment more than this late is skipped (sent at an odd moment, it would only startle). */
    const val STALE_S = 20 * 60L
    /** A session left open this long past its plan is left behind: the view stops counting and the shade clears. */
    const val LIVE_AFTER_S = 4 * 3600L
    /** The dim "night" look: from 22:00 until 06:00 (minutes of the day). */
    const val NIGHT_FROM = 22 * 60
    const val NIGHT_TO = 6 * 60

    /** A session's clock: when it started and how many minutes are planned (+15 grows [minutes]). */
    @Immutable
    data class Clock(val startedAt: Long, val minutes: Int) {
        val endsAt: Long get() = startedAt + minutes * 60L
        fun left(now: Long): Long = (endsAt - now).coerceAtLeast(0)
        fun over(now: Long): Long = (now - endsAt).coerceAtLeast(0)
        fun elapsed(now: Long): Long = (now - startedAt).coerceAtLeast(0)
        fun overtime(now: Long): Boolean = now >= endsAt
        /** Still worth showing and counting (not a session someone forgot to end hours ago). */
        fun live(now: Long): Boolean = now < endsAt + LIVE_AFTER_S
        /** How much of the plan has passed, 0..1 (with [nowMs] in milliseconds, for a smooth ring). */
        fun progress(nowMs: Long): Float {
            val total = minutes * 60_000L
            if (total <= 0) return 1f
            return ((nowMs - startedAt * 1000L).toFloat() / total).coerceIn(0f, 1f)
        }
    }

    /**
     * The new plan after "+15 min": more time on top of the plan while it's still running; once it has ended, 15
     * minutes from now (so it never hands back time that's already gone). At most [MAX_MIN].
     */
    fun extend(c: Clock, now: Long, by: Int = EXTEND_MIN): Int {
        val base = if (c.overtime(now)) ((c.elapsed(now) + 59) / 60).toInt() else c.minutes
        return (base + by).coerceIn(1, MAX_MIN).coerceAtLeast(c.minutes)
    }

    enum class Care { TIME_UP, STRETCH }

    /**
     * Care for one session. [timeUpFor]: the plan (in minutes) the time's-up moment was already given for (a new plan
     * after +15 earns a fresh one); [stretched]: the stretch moment came; [snoozed]: "I'm still happily playing".
     */
    @Immutable
    data class CareState(val on: Boolean = true, val snoozed: Boolean = false, val timeUpFor: Int? = null, val stretched: Boolean = false)

    fun dueAt(care: Care, c: Clock): Long = when (care) {
        Care.TIME_UP -> c.endsAt
        Care.STRETCH -> maxOf(c.startedAt + LONG_S, c.endsAt + BEYOND_S)
    }

    /** Still to come (or due) for this session: care on, not snoozed, not given yet. */
    fun pending(care: Care, c: Clock, st: CareState): Boolean = st.on && !st.snoozed && when (care) {
        Care.TIME_UP -> st.timeUpFor != c.minutes
        Care.STRETCH -> !st.stretched
    }

    /** The one care notification to send at [now], or null. The later moment wins; one slept through is let go. */
    fun due(now: Long, c: Clock, st: CareState): Care? {
        if (!c.live(now)) return null
        return listOf(Care.STRETCH, Care.TIME_UP).firstOrNull { k ->
            val at = dueAt(k, c)
            pending(k, c, st) && now >= at && now - at <= STALE_S
        }
    }

    /** [st] after [care] was given (or deliberately skipped because you were looking at the session already). */
    fun given(care: Care, c: Clock, st: CareState): CareState = when (care) {
        Care.TIME_UP -> st.copy(timeUpFor = c.minutes)
        // The stretch moment covers time's up too: it never comes after it.
        Care.STRETCH -> st.copy(stretched = true, timeUpFor = c.minutes)
    }

    /** The gentle card the session view shows at [now] (none before the plan ends, when snoozed, or with care off). */
    fun showing(now: Long, c: Clock, st: CareState): Care? {
        if (!st.on || st.snoozed || !c.overtime(now) || !c.live(now)) return null
        return if (now >= dueAt(Care.STRETCH, c)) Care.STRETCH else Care.TIME_UP
    }

    /**
     * When the session's alarm should look next: the plan's end (the shade's countdown turns into time played, and
     * maybe time's up), the stretch moment, and the end of [Clock.live] (to tidy the shade). Null once nothing's left.
     */
    fun nextWake(now: Long, c: Clock, st: CareState): Long? = listOfNotNull(
        c.endsAt,
        dueAt(Care.STRETCH, c).takeIf { pending(Care.STRETCH, c, st) },
        c.endsAt + LIVE_AFTER_S,
    ).filter { it > now }.minOrNull()

    /** The dim night look, for [minuteOfDay] (0..1439). */
    fun night(minuteOfDay: Int): Boolean = minuteOfDay >= NIGHT_FROM || minuteOfDay < NIGHT_TO

    /** What the ongoing shade notification says, and how its chronometer runs ([whenMs]: target or start, in ms). */
    @Immutable
    data class Shade(val title: String, val text: String, val whenMs: Long, val countDown: Boolean)

    fun shade(now: Long, c: Clock, game: String, goal: String?): Shade =
        if (!c.overtime(now)) Shade("Playing $game", goal?.let { "This session: $it" } ?: "Enjoy it. Put the phone down; the time is kept here.", c.endsAt * 1000, true)
        else Shade("$game · ${duration(c.minutes)} done ✓", "Time played so far. Tap I'm done whenever you're ready.", c.startedAt * 1000, false)

    @Immutable
    data class Copy(val title: String, val text: String)

    fun careCopy(care: Care, game: String, now: Long, c: Clock): Copy = when (care) {
        Care.TIME_UP -> Copy("Time's up for $game", "Finish your moment, then stretch?")
        Care.STRETCH -> Copy("You've been at it ${aboutHours(c.elapsed(now))}", "Water and a stretch?")
    }

    /** "~2 hours", "~2½ hours" (to the nearest half hour, never under 2: the stretch moment only comes on long sessions). */
    fun aboutHours(s: Long): String {
        val halves = (s / 1800.0).roundToInt().coerceAtLeast(4)
        val h = halves / 2
        return if (halves % 2 == 0) "~$h hour${if (h == 1) "" else "s"}" else "~$h½ hours"
    }

    /** "04:59", or "1:02:03" from an hour up. */
    fun clock(s: Long): String {
        val t = s.coerceAtLeast(0)
        return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t % 3600 / 60, t % 60) else "%02d:%02d".format(t / 60, t % 60)
    }

    /** "45 min", "1 h", "1 h 20 min". */
    fun duration(min: Int): String = when {
        min < 60 -> "$min min"
        min % 60 == 0 -> "${min / 60} h"
        else -> "${min / 60} h ${min % 60} min"
    }

    /** Minutes played, rounded, at least 1 (a session ended at once still counts as a moment). */
    fun played(c: Clock, endedAt: Long): Int = ((endedAt - c.startedAt + 30) / 60).toInt().coerceAtLeast(1)

    /** The little summary: "45 min of Hades · ticked ‘Beat the Hydra’ · +60 XP". */
    fun summary(minutes: Int, game: String, ticked: List<String>, xp: Int): String = buildList {
        add("${duration(minutes)} of $game")
        ticked.take(2).forEach { add("ticked ‘${short(it)}’") }
        if (ticked.size > 2) add("+${ticked.size - 2} more ticked")
        if (xp > 0) add("+$xp XP")
    }.joinToString(" · ")

    private fun short(t: String, max: Int = 34) = if (t.length <= max) t else t.take(max - 1).trimEnd() + "…"
}
