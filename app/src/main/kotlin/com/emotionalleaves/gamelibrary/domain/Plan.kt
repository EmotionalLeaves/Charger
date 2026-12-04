package com.emotionalleaves.gamelibrary.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * The Play plan: a gentle weekly planner. A little outside structure helps, but a plan must never turn into guilt:
 * nothing here ever counts what you *didn't* play. Past plans that weren't played simply stop being shown.
 * Pure logic only (week maths, the auto-planner, matching play to plans); storage is in data/PlanStore.
 */
object Plan {
    /** At most this many games on one day (more than that stops being gentle). */
    const val PER_DAY = 2
    val LENGTHS = listOf(5, 15, 30, 60)
    /** XP for playing something you planned (once per planned item). */
    const val KEPT_XP = 15
    /** How far back a plan is kept at all (for "this week" and the soft "move it?" offer). */
    const val KEEP_DAYS = 21L

    enum class Time(val key: String, val emoji: String, val label: String) {
        MORNING("morning", "🌅", "Morning"), AFTERNOON("afternoon", "☀️", "Afternoon"), EVENING("evening", "🌙", "Evening");
        companion object { fun of(key: String?): Time? = entries.firstOrNull { it.key == key } }
    }

    /** When each planned game was last played, per day (unix seconds). */
    // (typealias declared at file level below)
    /** [madeAt]: when the plan was made (unix seconds; 0 = before this was recorded). Only play after that counts. */
    /**
     * When a plan sits in a calendar: the time of day's usual start (morning 10:00, afternoon 15:00, evening 19:30;
     * "any time" also 19:30, the app's usual evening) and its length. Local date-time pair for the calendar insert.
     */
    fun calendarSlot(item: Item): Pair<java.time.LocalDateTime, java.time.LocalDateTime> {
        val start = when (Time.of(item.time)) {
            Time.MORNING -> java.time.LocalTime.of(10, 0)
            Time.AFTERNOON -> java.time.LocalTime.of(15, 0)
            else -> java.time.LocalTime.of(19, 30)
        }.atDate(item.date)
        return start to start.plusMinutes(item.minutes.coerceAtLeast(15).toLong())
    }

    data class Item(val date: LocalDate, val appid: Int, val minutes: Int = 30, val time: String? = null, val madeAt: Long = 0) {
        val key: String get() = "$date:$appid"
        /** Morning, afternoon, evening, then "any time". */
        val order: Int get() = Time.of(time)?.ordinal ?: 3
    }

    // ------------------------------------------------------------------ week maths
    fun weekStart(d: LocalDate): LocalDate = d.minusDays((d.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
    fun days(weekStart: LocalDate): List<LocalDate> = (0L..6L).map { weekStart.plusDays(it) }
    fun isWeekend(d: LocalDate) = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY

    fun dayLabel(d: LocalDate, today: LocalDate): String = when (d) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
    }
    /** For sentences: "today", "tomorrow", "yesterday" or the weekday's name. */
    fun dayPhrase(d: LocalDate, today: LocalDate): String = dayLabel(d, today).let { if (d.isAfter(today.minusDays(2)) && d.isBefore(today.plusDays(2))) it.lowercase() else it }
    fun shortDay(d: LocalDate): String = d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())

    /** A sensible default time of day: work-day evenings, weekend afternoons. */
    fun defaultTime(d: LocalDate): Time = if (isWeekend(d)) Time.AFTERNOON else Time.EVENING

    fun describe(i: Item): String = (Time.of(i.time)?.let { "${it.emoji} ${it.label} · " } ?: "") + "${i.minutes} min"

    // ------------------------------------------------------------------ editing (lists in, lists out)
    fun onDay(items: List<Item>, d: LocalDate): List<Item> = items.filter { it.date == d }.sortedBy { it.order }

    fun hasRoom(items: List<Item>, d: LocalDate, except: Item? = null) = items.count { it.date == d && it != except } < PER_DAY

    /** Adds [item]; the same game on the same day is updated rather than doubled. Unchanged when the day is full. */
    fun add(items: List<Item>, item: Item): List<Item> {
        val same = items.firstOrNull { it.date == item.date && it.appid == item.appid }
        if (same != null) return items.map { if (it === same) item else it }
        if (!hasRoom(items, item.date)) return items
        return items + item
    }

    fun remove(items: List<Item>, item: Item): List<Item> = items.filterNot { it.date == item.date && it.appid == item.appid }

    /** Moves [item] to [to] (keeping its length and time). Unchanged if that day is full or already has the game. */
    fun move(items: List<Item>, item: Item, to: LocalDate): List<Item> {
        if (to == item.date) return items
        if (items.any { it.date == to && it.appid == item.appid } || !hasRoom(items, to)) return items
        return items.map { if (it.date == item.date && it.appid == item.appid) it.copy(date = to) else it }
    }

    /** Plans older than [KEEP_DAYS] are forgotten. */
    fun prune(items: List<Item>, today: LocalDate): List<Item> = items.filter { !it.date.isBefore(today.minusDays(KEEP_DAYS)) }

    /** The first day from [from] (up to two weeks on) that has room, or null. */
    fun nextFreeDay(items: List<Item>, from: LocalDate, appid: Int? = null): LocalDate? =
        (0L..13L).map { from.plusDays(it) }.firstOrNull { d -> hasRoom(items, d) && (appid == null || items.none { it.date == d && it.appid == appid }) }

    // ------------------------------------------------------------------ played vs planned
    /**
     * Which games were played on which day: any play activity (a session started, a sync that saw playtime, a discovery…)
     * plus Steam playtime rising between two snapshots. [events] are (appid, unix time).
     */
    fun playedDays(events: List<Pair<Int, Long>>, snaps: List<Logic.Snap>, from: LocalDate, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Played {
        val out = HashMap<LocalDate, HashMap<Int, Long>>()
        fun put(appid: Int, at: Long) {
            val d = Instant.ofEpochSecond(at).atZone(zone).toLocalDate()
            if (!d.isBefore(from) && !d.isAfter(to)) out.getOrPut(d) { HashMap() }.merge(appid, at) { a, b -> maxOf(a, b) }
        }
        events.forEach { (a, at) -> put(a, at) }
        val prev = HashMap<Int, Logic.Snap>()
        for (s in snaps.sortedWith(compareBy({ it.appid }, { it.at }))) {
            // A rise only says "played today" if the snapshot before it is recent; after a long gap (e.g. you played on
            // Saturday and the app synced on Monday) Steam's own last-played time decides the day instead.
            prev[s.appid]?.let { p -> if (s.playtime > p.playtime && s.at - p.at <= SNAP_WINDOW) put(s.appid, s.at) }
            prev[s.appid] = s
        }
        return out
    }

    /** Kept = played on its day, after the plan was made (planning something you'd already played doesn't count). */
    fun isKept(i: Item, played: Played) = (played[i.date]?.get(i.appid) ?: -1L) >= i.madeAt

    /** 18 h: a playtime rise between snapshots closer than this is credited to the later one's day. */
    const val SNAP_WINDOW = 18 * 3600L

    /** Today's plans that are still open, in time-of-day order (these become Today's pick). */
    fun openToday(items: List<Item>, today: LocalDate, played: Played): List<Item> =
        onDay(items, today).filterNot { isKept(it, played) }

    /**
     * Recent plans that didn't happen (yesterday back to [days] ago), newest first. Only ever used for a soft
     * "want to move it?" offer; never shown as missed.
     */
    fun slipped(items: List<Item>, today: LocalDate, played: Played, days: Long = 3): List<Item> =
        items.filter { it.date.isBefore(today) && !it.date.isBefore(today.minusDays(days)) && !isKept(it, played) }
            .sortedWith(compareByDescending<Item> { it.date }.thenBy { it.order })

    /** What a week view shows: past days only keep what you played; today and later show everything. */
    fun visible(items: List<Item>, today: LocalDate, played: Played): List<Item> =
        items.filter { !it.date.isBefore(today) || isKept(it, played) }

    data class Week(val kept: Int, val total: Int) {
        /** Share of this week's (still relevant) plans already played: unplayed past plans don't count against you. */
        val frac: Float get() = if (total == 0) 0f else kept.toFloat() / total
    }

    fun week(items: List<Item>, weekStart: LocalDate, today: LocalDate, played: Played): Week {
        val inWeek = visible(items.filter { !it.date.isBefore(weekStart) && it.date.isBefore(weekStart.plusDays(7)) }, today, played)
        return Week(inWeek.count { isKept(it, played) }, inWeek.size)
    }

    /** A friendly one-liner about the week; never mentions what didn't happen. */
    fun weekLine(items: List<Item>, weekStart: LocalDate, today: LocalDate, played: Played): String? {
        val w = items.filter { !it.date.isBefore(weekStart) && it.date.isBefore(weekStart.plusDays(7)) }
        val kept = w.count { isKept(it, played) }
        val dueSoFar = w.count { !it.date.isAfter(today) }
        return when {
            kept == 0 -> null
            kept >= dueSoFar -> "Planned $kept, played $kept 🎯"
            else -> "$kept planned session${if (kept == 1) "" else "s"} played this week ✨"
        }
    }

    // ------------------------------------------------------------------ the auto-planner
    /** Work-day evenings to fill (with rest days between) plus both weekend days. */
    private val PLAN_DAYS = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    /**
     * "Plan my week for me": fills the empty days (from [today] on, if the week has started) with a gentle mix.
     * Work days get an evening session on alternate days (rest days matter); weekends get a longer afternoon.
     * Today is always offered if it's empty. Up next pins and games you're playing come first, then short or
     * cozy ideas on weekday evenings and something new on the weekend. Snoozed games are never planned.
     * Returns the new items only (the caller adds them).
     */
    fun autoPlan(items: List<Item>, weekStart: LocalDate, today: LocalDate, games: List<GameView>, upNext: List<Int>,
                 snoozed: Set<Int>, rng: Random = Random(weekStart.toEpochDay())): List<Item> {
        val pool = games.filter { it.appid !in snoozed && (Logic.eligible(it) || it.status == "Playing") }
        if (pool.isEmpty()) return emptyList()
        val byId = pool.associateBy { it.appid }
        val main = (upNext.mapNotNull { byId[it] } + pool.filter { it.status == "Playing" }.sortedByDescending { it.lastPlayed } +
            pool.filter { it.recent > 0 }.sortedByDescending { it.recent }).distinctBy { it.appid }.take(2)
        val targets = days(weekStart).filter { d -> !d.isBefore(today) && items.none { it.date == d } && (d == today || d.dayOfWeek in PLAN_DAYS) }
        val used = HashMap<Int, Int>()
        val out = ArrayList<Item>()
        var mainTurn = 0
        for ((k, d) in targets.withIndex()) {
            val weekend = isWeekend(d)
            // Alternate: the game you're into, then something lighter or new, so the week has a little variety.
            val wantMain = main.isNotEmpty() && k % 2 == 0
            val g = if (wantMain) main[mainTurn++ % main.size]
            else {
                val mood = when { weekend && d.dayOfWeek == DayOfWeek.SATURDAY -> "new"; weekend -> "cozy"; else -> "short" }
                val avoid = used.keys + main.map { it.appid }
                Logic.pick(pool, mood, rng, avoid)?.takeIf { (used[it.appid] ?: 0) < 2 }
                    ?: main.firstOrNull() ?: Logic.pick(pool, null, rng, avoid)
            } ?: continue
            used[g.appid] = (used[g.appid] ?: 0) + 1
            val minutes = when {
                weekend -> if (wantMain) 60 else 30
                Logic.isShort(g) && !wantMain -> 15
                else -> 30
            }
            out += Item(d, g.appid, minutes, defaultTime(d).key)
        }
        return out
    }
}

typealias Played = Map<LocalDate, Map<Int, Long>>
