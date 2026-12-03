package com.emotionalleaves.gamelibrary.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Sale season: a calm companion for Steam's big seasonal sales. Pure logic (dates, wording, the shortlist rules, the
 * "before you buy" line and when the one morning notification is due); storage is in data/SaleStore, screens in
 * ui/screens/SalePlan.kt.
 *
 * Nothing here ever pushes you to buy: the countdown is information, the shortlist is small on purpose, and the
 * budget line only adds things up.
 */
object SaleSeason {
    /** Steam announces its sales in Pacific time; every big sale starts and ends at 10:00 there. */
    val STEAM_ZONE: ZoneId = ZoneId.of("America/Los_Angeles")

    @androidx.compose.runtime.Immutable
    data class Sale(val id: String, val name: String, val start: Instant, val end: Instant)

    private fun pacific(y: Int, m: Int, d: Int): Instant = LocalDateTime.of(y, m, d, 10, 0).atZone(STEAM_ZONE).toInstant()

    /**
     * The official dates, from the Steamworks "Upcoming events" page (partner.steamgames.com/doc/marketing/upcoming_events),
     * as published in December 2026. All start and end at 10:00 America/Los_Angeles. When the list runs out, everything
     * sale-season simply hides until the app gets newer dates.
     */
    val SALES: List<Sale> = listOf(
        Sale("winter-2026", "Winter Sale", pacific(2026, 12, 17), pacific(2027, 1, 4)),
        Sale("spring-2027", "Spring Sale", pacific(2027, 3, 18), pacific(2027, 3, 25)),
        Sale("summer-2027", "Summer Sale", pacific(2027, 6, 24), pacific(2027, 7, 8)),
    )

    enum class Phase { BEFORE, LIVE, AFTER }

    /** The sale that's on now, or else the next one. Null when the list has run out. */
    fun current(now: Instant, sales: List<Sale> = SALES): Sale? = sales.sortedBy { it.start }.firstOrNull { now < it.end }

    fun phase(s: Sale, now: Instant): Phase = when {
        now < s.start -> Phase.BEFORE
        now < s.end -> Phase.LIVE
        else -> Phase.AFTER
    }

    /** Today shows a small card from this many days before a sale until it ends. */
    const val CARD_DAYS = 14L

    /** True from [CARD_DAYS] (calendar days, your time) before the start until the end. */
    fun showCard(s: Sale, now: Instant, zone: ZoneId = ZoneId.systemDefault()): Boolean = when (phase(s, now)) {
        Phase.LIVE -> true
        Phase.AFTER -> false
        Phase.BEFORE -> daysBetween(now, s.start, zone) <= CARD_DAYS
    }

    /** Calendar days from [a] to [b] in [zone] (0 = the same day, 1 = tomorrow). */
    fun daysBetween(a: Instant, b: Instant, zone: ZoneId): Long =
        ChronoUnit.DAYS.between(a.atZone(zone).toLocalDate(), b.atZone(zone).toLocalDate())

    /** "7 pm", "12 pm", "11:30 pm" (your time). */
    fun clock(t: ZonedDateTime): String {
        val h = t.hour % 12
        return (if (h == 0) "12" else "$h") + (if (t.minute != 0) ":%02d".format(t.minute) else "") + if (t.hour < 12) " am" else " pm"
    }

    /** "December 17" (or "January 4, 2028" when it's not this year or next). */
    fun dateText(d: LocalDate, today: LocalDate): String {
        val m = d.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        return if (d.year - today.year in 0..1) "$m ${d.dayOfMonth}" else "$m ${d.dayOfMonth}, ${d.year}"
    }

    /**
     * One friendly line: "Winter Sale starts in 15 days", "Winter Sale starts tomorrow at 7 pm", "Winter Sale: 6 days left",
     * "Winter Sale: ends today at 12 pm". Far-off sales get a date instead of a big number ("Spring Sale starts March 18").
     */
    fun countdown(s: Sale, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
        val today = now.atZone(zone).toLocalDate()
        return when (phase(s, now)) {
            Phase.BEFORE -> {
                val start = s.start.atZone(zone)
                when (val d = daysBetween(now, s.start, zone)) {
                    0L -> "${s.name} starts today at ${clock(start)}"
                    1L -> "${s.name} starts tomorrow at ${clock(start)}"
                    in 2L..30L -> "${s.name} starts in $d days"
                    else -> "${s.name} starts ${dateText(start.toLocalDate(), today)}"
                }
            }
            Phase.LIVE -> {
                val end = s.end.atZone(zone)
                when (val d = daysBetween(now, s.end, zone)) {
                    0L -> "${s.name}: ends today at ${clock(end)}"
                    1L -> "${s.name}: ends tomorrow at ${clock(end)}"
                    else -> "${s.name}: $d days left"
                }
            }
            Phase.AFTER -> "${s.name} has ended"
        }
    }

    /** "Dec 17 – Jan 4" in your time, for the plan's header. */
    fun span(s: Sale, zone: ZoneId = ZoneId.systemDefault()): String {
        fun f(t: Instant) = t.atZone(zone).let { "${it.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${it.dayOfMonth}" }
        return "${f(s.start)} – ${f(s.end)}"
    }

    // ------------------------------------------------------------------ the shortlist
    /** Small on purpose: a short list is easier to choose from (and to stay within a budget). */
    const val MAX_SHORTLIST = 10

    /** Result of tapping a game: the new list, and whether it was full (so nothing was added). */
    data class Toggled(val list: List<Int>, val added: Boolean, val full: Boolean)

    /** Adds [appid] (at the end) or takes it off. A full list stays as it is. */
    fun toggle(list: List<Int>, appid: Int, max: Int = MAX_SHORTLIST): Toggled = when {
        appid in list -> Toggled(list - appid, added = false, full = false)
        list.size >= max -> Toggled(list, added = false, full = true)
        else -> Toggled(list + appid, added = true, full = false)
    }

    /** "$40" for whole dollars, otherwise "$23.47". */
    fun dollars(cents: Int): String = if (cents % 100 == 0) "$${cents / 100}" else "$" + "%d.%02d".format(cents / 100, cents % 100)

    /**
     * The calm running total for the shortlist. [prices] are today's prices in cents (null: not known yet, 0: free).
     * "$23.47 of your $40", "$52 so far, your budget is $40", or without a budget "$23.47 at today's prices".
     * Null when there's nothing to add up.
     */
    fun budgetLine(prices: List<Int?>, budgetCents: Int): String? {
        val known = prices.filterNotNull()
        if (known.isEmpty()) return null
        val total = known.sum()
        val unknown = prices.size - known.size
        val base = when {
            budgetCents <= 0 -> "${dollars(total)} at today's prices"
            total <= budgetCents -> "${dollars(total)} of your ${dollars(budgetCents)}"
            else -> "${dollars(total)} so far, your budget is ${dollars(budgetCents)}"
        }
        return base + when (unknown) { 0 -> ""; 1 -> " (1 price not known yet)"; else -> " ($unknown prices not known yet)" }
    }

    // ------------------------------------------------------------------ before you buy
    /**
     * A gentle, true line about games you already have that are like this one: "You also have 3 unplayed puzzle games,
     * if you'd like something now". Information, never guilt. Looks at the wished game's first few specific tags and
     * picks the one most of your unplayed games share. Null when there's nothing kind and true to say.
     */
    fun beforeYouBuy(tags: List<String>, library: List<GameView>, ignore: Set<String> = emptySet()): String? {
        val specific = tags.filter { it.isNotBlank() && it !in ignore }.distinct().take(5)
        if (specific.isEmpty()) return null
        val unplayed = library.filter { it.playtime == 0 && Logic.eligible(it) }
        if (unplayed.isEmpty()) return null
        val best = specific.map { t -> t to unplayed.count { g -> g.tags.take(10).any { it.equals(t, ignoreCase = true) } } }
            .maxByOrNull { it.second }?.takeIf { it.second > 0 } ?: return null
        val (tag, n) = best
        val what = tagWords(tag)
        return if (n == 1) "You also have an unplayed $what game, if you'd like something now"
        else "You also have $n unplayed $what games, if you'd like something now"
    }

    /** "Puzzle" → "puzzle", "Action Roguelike" → "action roguelike", but "FPS" and "JRPG" stay as they are. */
    fun tagWords(tag: String): String = tag.split(' ').joinToString(" ") { w ->
        if (w.count { it.isUpperCase() } >= 2) w else w.lowercase()
    }

    // ------------------------------------------------------------------ the one morning notification
    /** The heads-up goes out from this time (your clock) on the day the sale starts… */
    const val MORNING_HOUR = 9
    /** …and not after this hour that day (a very late worker just stays quiet). */
    const val LATEST_HOUR = 20

    /** 9 am (your time) on the day the sale starts. */
    fun morningOf(s: Sale, zone: ZoneId): Instant = s.start.atZone(zone).toLocalDate().atTime(MORNING_HOUR, 0).atZone(zone).toInstant()

    private fun latestOf(s: Sale, zone: ZoneId): Instant =
        minOf(s.start.atZone(zone).toLocalDate().atTime(LATEST_HOUR, 0).atZone(zone).toInstant(), s.end)

    /** True when the heads-up for [s] is due right now and hasn't gone out ([told] holds the sales already told about). */
    fun notifyDue(s: Sale, now: Instant, zone: ZoneId, told: Set<String>): Boolean =
        s.id !in told && now >= morningOf(s, zone) && now < latestOf(s, zone)

    /** When to look next: the next morning that's still to come (or now, if one is due). Null when the list has run out. */
    fun nextCheck(now: Instant, zone: ZoneId, told: Set<String>, sales: List<Sale> = SALES): Instant? =
        sales.filter { it.id !in told && now < latestOf(it, zone) }.minOfOrNull { maxOf(morningOf(it, zone), now) }

    /** Title and text for the morning heads-up. [count] is how many games are on your shortlist. */
    fun morningCopy(s: Sale, now: Instant, zone: ZoneId, count: Int): Pair<String, String> {
        val until = "runs until ${dateText(s.end.atZone(zone).toLocalDate(), now.atZone(zone).toLocalDate())}."
        val list = if (count == 1) "Your shortlisted game" else "Your shortlist of $count"
        return if (phase(s, now) == Phase.BEFORE) "🏷️ The ${s.name} starts today at ${clock(s.start.atZone(zone))}" to "$list is ready. No rush, it $until"
        else "🏷️ The ${s.name} is on" to "$list is ready whenever you are. It $until"
    }
}
