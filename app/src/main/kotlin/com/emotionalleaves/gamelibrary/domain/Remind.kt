package com.emotionalleaves.gamelibrary.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Plan reminders: at most one gentle notification a day, for a game you planned, around the time of day you planned it.
 * Opt-in and rare on purpose. An outside nudge helps an ADHD brain remember the thing it *wanted* to do, but it must
 * never become a nag: no reminder for something already played, let go of or snoozed; none while you're already in the
 * app; nothing between 22:00 and 08:00; never the same plan twice; and never a second one on the same day.
 * Pure logic only (the worker that asks this is notify/RemindWorker).
 */
object Remind {
    /** Quiet hours, in minutes of the day: nothing from 22:00 until 08:00. */
    const val QUIET_FROM = 22 * 60
    const val QUIET_UNTIL = 8 * 60
    /** Opened the app this recently: you're already here, so no reminder (it's tried again later, if still sensible). */
    const val RECENT_OPEN_S = 2 * 3600L
    /** A reminder only makes sense for a while after its time; later than this it would just feel like "you missed it". */
    const val WINDOW_S = 3 * 3600L
    /** Even with nothing due, look again at least this often (a safety net; checks are a cheap read). */
    const val MAX_WAIT_S = 6 * 3600L
    /** Never wake sooner than this (no tight loops). */
    const val MIN_WAIT_S = 60L
    /** How far ahead the next check looks for plans. */
    private const val LOOKAHEAD_DAYS = 7L

    /** Times the picker offers: 08:00 to 21:30 in half hours (quiet hours are never offered). */
    val CHOICES: List<Int> = (QUIET_UNTIL until QUIET_FROM step 30).toList()

    /**
     * Reminder times, in minutes of the day. Defaults suit someone whose work day ends at 3:30 pm: afternoon plans
     * a little after getting home, evening ones after dinner, and morning ones only on weekends (on a work day
     * you're at work at 10).
     */
    data class Times(
        val morning: Int = 10 * 60, val afternoon: Int = 16 * 60 + 30, val evening: Int = 19 * 60 + 30,
        val anyTime: Int = 18 * 60, val weekdayMornings: Boolean = false,
    ) {
        fun of(time: String?): Int = when (Plan.Time.of(time)) {
            Plan.Time.MORNING -> morning
            Plan.Time.AFTERNOON -> afternoon
            Plan.Time.EVENING -> evening
            null -> anyTime
        }
    }

    /** "4:30 pm", "10 am". */
    fun label(minutes: Int): String {
        val h = minutes / 60; val m = minutes % 60
        val h12 = if (h % 12 == 0) 12 else h % 12
        return (if (m == 0) "$h12" else "$h12:${m.toString().padStart(2, '0')}") + if (h < 12) " am" else " pm"
    }

    /** The next / previous picker choice (stays inside 08:00 to 21:30). */
    fun step(minutes: Int, by: Int): Int {
        val i = CHOICES.indexOfFirst { it >= minutes }.let { if (it < 0) CHOICES.lastIndex else it }
        return CHOICES[(i + by).coerceIn(0, CHOICES.lastIndex)]
    }

    /** When [item] would be reminded about, or null when it never is (weekday mornings by default, or quiet hours). */
    fun dueAt(item: Plan.Item, times: Times, zone: ZoneId): ZonedDateTime? {
        if (Plan.Time.of(item.time) == Plan.Time.MORNING && !times.weekdayMornings && !Plan.isWeekend(item.date)) return null
        val m = times.of(item.time).coerceAtLeast(QUIET_UNTIL)
        if (m >= QUIET_FROM) return null
        // atZone moves a time that doesn't exist (a DST jump) forward, so it still lands on the right day.
        return item.date.atTime(m / 60, m % 60).atZone(zone)
    }

    fun isQuiet(t: ZonedDateTime): Boolean = (t.hour * 60 + t.minute).let { it >= QUIET_FROM || it < QUIET_UNTIL }

    /** The end of quiet hours that follows (or contains) [t]. */
    private fun quietEnd(t: ZonedDateTime): ZonedDateTime {
        val day = if (t.hour * 60 + t.minute >= QUIET_FROM) t.toLocalDate().plusDays(1) else t.toLocalDate()
        return day.atTime(QUIET_UNTIL / 60, QUIET_UNTIL % 60).atZone(t.zone)
    }

    /**
     * What's already happened. [sent]: plan keys already reminded about. [lastDay]: the day the last reminder went out.
     * [lastSeen]: when the app was last open (unix seconds). [snoozed]: games resting for now. [letGo]: plans you let go.
     */
    data class State(
        val sent: Set<String> = emptySet(), val lastDay: LocalDate? = null, val lastSeen: Long = 0,
        val snoozed: Set<Int> = emptySet(), val letGo: Set<String> = emptySet(),
    )

    /** [item]: remind about this now (or nothing). [next]: when to look again. */
    data class Decision(val item: Plan.Item?, val next: Instant)

    /**
     * Which plan (if any) to remind about at [now], and when to check next. [played] must cover today (anything
     * already played today is never reminded about).
     */
    fun decide(now: Instant, zone: ZoneId, items: List<Plan.Item>, played: Played, st: State, times: Times = Times()): Decision {
        val nowZ = now.atZone(zone)
        val today = nowZ.toLocalDate()
        val nowS = now.epochSecond
        fun wanted(i: Plan.Item) = i.key !in st.sent && i.key !in st.letGo && i.appid !in st.snoozed
        val sentToday = st.lastDay == today
        val wakeups = ArrayList<Instant>()
        var pick: Plan.Item? = null

        if (!sentToday) {
            val todays = Plan.openToday(items, today, played).filter(::wanted)
                .mapNotNull { i -> dueAt(i, times, zone)?.let { i to it.toInstant() } }
            val quietStart = today.atTime(QUIET_FROM / 60, QUIET_FROM % 60).atZone(zone).toInstant()
            val hereUntil = st.lastSeen + RECENT_OPEN_S
            for ((i, due) in todays) {
                val end = minOf(due.plusSeconds(WINDOW_S), quietStart)
                when {
                    due.isAfter(now) -> wakeups += due   // later today
                    !now.isBefore(end) -> {}               // its moment has passed: let it be
                    nowS < hereUntil -> if (hereUntil < end.epochSecond) wakeups += Instant.ofEpochSecond(hereUntil)   // you're here already
                    pick == null && !isQuiet(nowZ) -> pick = i
                }
            }
        }
        // Coming days (today's slot is used once a reminder has gone out, or will be by this one).
        (1..LOOKAHEAD_DAYS).asSequence().mapNotNull { d ->
            Plan.onDay(items, today.plusDays(d)).filter(::wanted).mapNotNull { dueAt(it, times, zone)?.toInstant() }.minOrNull()
        }.firstOrNull()?.let { wakeups += it }
        if (pick != null) wakeups.removeAll { it.atZone(zone).toLocalDate() == today }   // one a day: nothing more today

        var next = wakeups.filter { it.isAfter(now) }.minOrNull() ?: now.plusSeconds(MAX_WAIT_S)
        if (next.epochSecond - nowS > MAX_WAIT_S) next = now.plusSeconds(MAX_WAIT_S)
        // A safety-net check that would land in quiet hours waits for the morning instead (no 3 am wake-ups).
        next.atZone(zone).let { if (isQuiet(it)) next = quietEnd(it).toInstant() }
        if (next.epochSecond - nowS < MIN_WAIT_S) next = now.plusSeconds(MIN_WAIT_S)
        return Decision(pick, next)
    }

    data class Copy(val title: String, val text: String)

    /**
     * The words: warm, optional, never about what you "should" do. [pet] (the companion's name, if shown) appears
     * now and then, not every time.
     */
    fun copy(item: Plan.Item, game: String, pet: String?): Copy {
        val title = when (Plan.Time.of(item.time)) {
            Plan.Time.MORNING -> "🌅 A little $game this morning?"
            Plan.Time.AFTERNOON -> "☀️ $game this afternoon?"
            Plan.Time.EVENING -> "🌙 $game tonight?"
            null -> "🎮 $game today?"
        }
        val seed = Math.floorMod(item.date.toEpochDay() * 31 + item.appid, 3L).toInt()
        val base = when (seed) {
            0 -> "${item.minutes} min, whenever you like."
            1 -> "${item.minutes} min if you feel like it. No pressure either way."
            else -> "Just ${item.minutes} min, or none at all. Both are fine."
        }
        val petLine = pet?.takeIf { it.isNotBlank() && Math.floorMod(item.date.toEpochDay() + item.appid, 3L) == 0L }
            ?.let { " $it is saving you the comfy spot." } ?: ""
        return Copy(title, base + petLine)
    }
}
