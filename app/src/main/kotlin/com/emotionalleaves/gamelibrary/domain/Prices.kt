package com.emotionalleaves.gamelibrary.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * Price history for store games the app already looks at (wishlist and suggestions), and a calm read of it:
 * is this a good time to buy, or does it usually get cheaper? Pure, so it's easy to test. Prices are in cents (US store).
 */
object Prices {
    /** One remembered price: when we saw it, what it cost and how much off it was. */
    @androidx.compose.runtime.Immutable
    data class Point(val at: Long, val cents: Int, val discount: Int)

    /** History older than this is forgotten. */
    const val KEEP_SECONDS = 730L * 86400
    /** A price that hasn't changed is written down again at most this often. */
    const val SAME_PRICE_EVERY = 7L * 86400   // an unchanged price is noted weekly (keeps the history light)
    /** Less watching than this and we don't say anything about the price. */
    const val MIN_WATCH_SECONDS = 14L * 86400

    /** True when a new observation should become a point: the price or discount changed, or a day has passed. */
    fun shouldRecord(last: Point?, cents: Int, discount: Int, now: Long): Boolean =
        cents > 0 && (last == null || last.cents != cents || last.discount != discount || now - last.at >= SAME_PRICE_EVERY)

    /** One stretch of time a game was on sale, with the best price in it. [end] is when we saw it end (null: still on). */
    data class Sale(val start: Long, val end: Long?, val lowest: Int, val discount: Int)

    data class Stats(
        val since: Long,
        val lowest: Int,
        val lowestAt: Long,
        /** The usual full price (the highest undiscounted price seen, or worked out from a discount). */
        val regular: Int,
        val sales: List<Sale>,
        /** Middle of the sale prices seen (one per sale), null without sales. */
        val typicalSale: Int?,
        val typicalDiscount: Int?,
        /** Roughly how many sales a year, null until we've watched for a couple of months. */
        val salesPerYear: Double?,
        /** Days since the last sale ended; null when it's on sale now or never was. */
        val lastSaleDaysAgo: Int?,
        val watchedDays: Int,
    )

    fun stats(history: List<Point>, now: Long): Stats? {
        val pts = history.filter { it.cents > 0 }.sortedBy { it.at }
        if (pts.isEmpty()) return null
        val low = pts.minOf { it.cents }
        val lowAt = pts.last { it.cents == low }.at
        val full = pts.filter { it.discount <= 0 }.maxOfOrNull { it.cents }
            ?: pts.maxOf { p -> if (p.discount in 1..99) Math.round(p.cents * 100.0 / (100 - p.discount)).toInt() else p.cents }
        val sales = ArrayList<Sale>()
        var cur: Sale? = null
        for (p in pts) {
            if (p.discount > 0) {
                cur = cur?.copy(lowest = minOf(cur.lowest, p.cents), discount = maxOf(cur.discount, p.discount)) ?: Sale(p.at, null, p.cents, p.discount)
            } else if (cur != null) { sales += cur.copy(end = p.at); cur = null }
        }
        cur?.let { sales += it }
        val ended = sales.filter { it.end != null }
        val watched = ((now - pts.first().at) / 86400).toInt().coerceAtLeast(0)
        return Stats(
            since = pts.first().at, lowest = low, lowestAt = lowAt, regular = maxOf(full, low), sales = sales,
            typicalSale = median(sales.map { it.lowest }), typicalDiscount = median(sales.map { it.discount }),
            salesPerYear = if (watched >= 60) sales.size * 365.0 / watched else null,
            lastSaleDaysAgo = if (pts.last().discount > 0) null else ended.lastOrNull()?.end?.let { ((now - it) / 86400).toInt().coerceAtLeast(0) },
            watchedDays = watched,
        )
    }

    private fun median(xs: List<Int>): Int? = xs.sorted().takeIf { it.isNotEmpty() }?.let { s -> if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2 }

    enum class Kind { LOWEST, GOOD, WAIT }

    /** A gentle opinion: [chip] is short for cards, [text] is the full sentence. */
    @androidx.compose.runtime.Immutable
    data class Verdict(val kind: Kind, val chip: String, val text: String)

    /**
     * What to say about buying at [cents] (with [discount]% off) given what we've seen before. Null when we haven't
     * watched long enough, it's free, or there's nothing useful to say.
     */
    fun verdict(history: List<Point>, cents: Int, discount: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): Verdict? {
        if (cents <= 0) return null
        val before = history.filter { it.cents > 0 && it.at < now }.sortedBy { it.at }
        if (before.isEmpty() || now - before.first().at < MIN_WATCH_SECONDS) return null
        val s = stats(before + Point(now, cents, discount), now) ?: return null
        val prevLow = before.minOf { it.cents }
        val everHigher = before.any { it.cents > cents }
        if (cents <= prevLow && (discount > 0 || everHigher)) return Verdict(Kind.LOWEST, "✨ Lowest we've seen", "Lowest price we've seen ✨")
        if (discount > 0 && (cents <= prevLow * 11 / 10 || (s.typicalSale != null && cents <= s.typicalSale && s.sales.size > 1)))
            return Verdict(Kind.GOOD, "👍 A good price", "A good price (it's been this low before)")
        // The most recent past sale that was meaningfully cheaper than today.
        val cheaper = s.sales.filter { it.end != null && it.lowest <= cents * 9 / 10 }.lastOrNull() ?: return null
        val month = monthName(cheaper.start, now, zone)
        return Verdict(Kind.WAIT, "⏳ Has been cheaper", "It's been cheaper: ${money(cheaper.lowest)} in $month")
    }

    /** "On sale about 4 times a year, usually around 50% off. Last on sale 23 days ago." (only the parts we know). */
    fun summary(s: Stats): String {
        val parts = ArrayList<String>()
        if (s.sales.isEmpty()) parts += if (s.watchedDays >= 30) "Not on sale since we started watching." else "No sales seen yet."
        else {
            val often = s.salesPerYear?.let { y -> when {
                y >= 1.5 -> "On sale about ${Math.round(y)} times a year"
                y >= 0.75 -> "On sale about once a year"
                else -> "Rarely on sale"
            } } ?: "Seen on sale ${times(s.sales.size)}"
            parts += often + (s.typicalDiscount?.let { ", usually around $it% off" } ?: "") + "."
        }
        s.lastSaleDaysAgo?.let { parts += if (it == 0) "Last sale ended today." else "Last on sale ${days(it)} ago." }
        return parts.joinToString(" ")
    }

    private fun times(n: Int) = when (n) { 1 -> "once"; 2 -> "twice"; else -> "$n times" }
    private fun days(n: Int) = if (n == 1) "1 day" else "$n days"

    fun money(cents: Int): String = "$" + "%d.%02d".format(cents / 100, cents % 100)

    /** "March", or "March 2025" when it's more than about ten months back. */
    fun monthName(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val d = Instant.ofEpochSecond(at).atZone(zone)
        val m = d.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        return if (now - at > 300L * 86400) "$m ${d.year}" else m
    }

    /** "Watching since March" / "Watching for 9 days". */
    fun watchingLine(s: Stats, now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        if (s.watchedDays < 45) "Watching for ${days(s.watchedDays.coerceAtLeast(1))}" else "Watching since ${monthName(s.since, now, zone)}"

    /**
     * Step-chart corners for drawing: each price holds until the next one, and the last runs to [now].
     * x is 0..1 across the watched time, y is 0..1 from the lowest to the highest price (0 at the bottom).
     */
    fun steps(history: List<Point>, now: Long): List<Pair<Float, Float>> {
        val pts = history.filter { it.cents > 0 }.sortedBy { it.at }
        if (pts.isEmpty()) return emptyList()
        val t0 = pts.first().at; val span = (maxOf(now, pts.last().at) - t0).coerceAtLeast(1).toFloat()
        val lo = pts.minOf { it.cents }; val hi = pts.maxOf { it.cents }
        fun y(c: Int) = if (hi == lo) 0.5f else (c - lo).toFloat() / (hi - lo)
        val out = ArrayList<Pair<Float, Float>>(pts.size * 2 + 1)
        pts.forEachIndexed { i, p ->
            val x = (p.at - t0) / span
            if (i > 0) out += x to y(pts[i - 1].cents)
            out += x to y(p.cents)
        }
        out += 1f to y(pts.last().cents)
        return out
    }
}
