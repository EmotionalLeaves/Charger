package com.emotionalleaves.gamelibrary.domain

import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * 📸 One memory: a picture you added to a game (a screenshot sent from your PC, a photo of the TV, anything), kept in
 * the app's own storage. [file] and [thumb] are paths under the memories folder ("<appid>/<uuid>.jpg"); [takenAt] is
 * the moment it shows (the photo's own date, or when you added it); [w]×[h] the saved picture's size, so a grid can
 * keep its place before the picture arrives.
 */
@Immutable
data class Memory(val id: Long, val appid: Int, val file: String, val thumb: String, val caption: String, val takenAt: Long, val addedAt: Long,
                  val w: Int = 0, val h: Int = 0) {
    /** Width over height (a calm 4:3 when unknown). */
    val ratio: Float get() = if (w > 0 && h > 0) (w.toFloat() / h).coerceIn(0.4f, 2.5f) else 4f / 3f
}

/** 📸 Memories: the pure rules (picture sizes, captions, dates, "on this day", months). The table is data/MemoryStore. */
object Memories {
    /** The longest edge a saved picture keeps. */
    const val MAX_EDGE = 2048
    /** The longest edge of its thumbnail. */
    const val THUMB_EDGE = 400
    /** JPEG quality for both. */
    const val QUALITY = 85
    /** A caption is one short line. */
    const val CAPTION_MAX = 140
    /** At most this many pictures picked at once. */
    const val PICK_MAX = 20

    /** One line, spaces tidied, at most [CAPTION_MAX] characters ("" for none). */
    fun cleanCaption(text: String): String = text.replace(Regex("\\s+"), " ").trim().take(CAPTION_MAX).trim()

    /** The size a [w]×[h] picture becomes so its long edge is at most [max]. Never larger than it was; 0×0 when unknown. */
    fun fit(w: Int, h: Int, max: Int): Pair<Int, Int> {
        if (w <= 0 || h <= 0 || max <= 0) return 0 to 0
        val long = maxOf(w, h)
        if (long <= max) return w to h
        val s = max.toDouble() / long
        return if (w >= h) max to (h * s).roundToInt().coerceAtLeast(1) else (w * s).roundToInt().coerceAtLeast(1) to max
    }

    /**
     * The decoder's sample size: the biggest power of two that still leaves the long edge at least [max] (so the
     * final step only ever shrinks, and a 12-megapixel photo never has to be held in memory whole).
     */
    fun sampleSize(w: Int, h: Int, max: Int): Int {
        val long = maxOf(w, h)
        if (long <= 0 || max <= 0) return 1
        var s = 1
        while (long / (s * 2) >= max) s *= 2
        return s
    }

    /** How far an EXIF orientation (1–8) turns the picture, clockwise. */
    fun rotation(orientation: Int): Int = when (orientation) { 3, 4 -> 180; 5, 6 -> 90; 7, 8 -> 270; else -> 0 }

    /** True when an EXIF orientation also mirrors the picture. */
    fun mirrored(orientation: Int): Boolean = orientation == 2 || orientation == 4 || orientation == 5 || orientation == 7

    /** The size of a [w]×[h] picture once its EXIF [orientation] is applied (a quarter turn swaps them). */
    fun oriented(w: Int, h: Int, orientation: Int): Pair<Int, Int> = if (rotation(orientation) % 180 == 90) h to w else w to h

    private val EXIF_TIME = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    /**
     * The moment an EXIF date ("2024:03:05 14:22:01", the camera's local time) stands for, in epoch seconds. Null when
     * it's missing, blank, all zeros, before 1990 or in the future (a phone with its clock wrong).
     */
    fun exifTime(text: String?, zone: ZoneId, now: Long): Long? {
        val t = text?.trim()?.takeIf { it.length >= 19 } ?: return null
        val at = runCatching { LocalDateTime.parse(t.take(19), EXIF_TIME).atZone(zone).toEpochSecond() }.getOrNull() ?: return null
        if (at < 631152000L || at > now + 86400) return null   // 1990-01-01
        return at
    }

    /** A memory to show on Today, and how long ago it was ("A year ago today"). */
    @Immutable
    data class Pick(val memory: Memory, val label: String)

    /**
     * "On this day": a memory from this date in an earlier month or year. Years ago come before months ago (the
     * longest ago of those first); several from the same day take turns, one per day. On the last day of a short
     * month, the days it doesn't have count too (so the 31st is remembered on the 30th). Null when there's none.
     */
    fun onThisDay(all: List<Memory>, today: LocalDate, zone: ZoneId): Pick? {
        val lastDay = today.dayOfMonth == today.lengthOfMonth()
        val found = all.mapNotNull { m ->
            val d = Instant.ofEpochSecond(m.takenAt).atZone(zone).toLocalDate()
            if (!d.isBefore(today)) return@mapNotNull null
            if (d.dayOfMonth != today.dayOfMonth && !(lastDay && d.dayOfMonth > today.dayOfMonth)) return@mapNotNull null
            val months = (today.year - d.year) * 12 + (today.monthValue - d.monthValue)
            if (months < 1) null else m to months
        }
        if (found.isEmpty()) return null
        val pool = found.filter { it.second % 12 == 0 }.ifEmpty { found }
        val longest = pool.maxOf { it.second }
        val same = pool.filter { it.second == longest }.sortedBy { it.first.id }
        val (m, n) = same[Math.floorMod(today.toEpochDay(), same.size.toLong()).toInt()]
        return Pick(m, ago(n))
    }

    /** "A year ago today", "3 years ago today", "A month ago today", "5 months ago today". */
    fun ago(months: Int): String = when {
        months % 12 == 0 && months >= 12 -> if (months == 12) "A year ago today" else "${months / 12} years ago today"
        months == 1 -> "A month ago today"
        else -> "$months months ago today"
    }

    /** Memories by the month they're from, newest month first and newest first within it. */
    fun byMonth(all: List<Memory>, zone: ZoneId): List<Pair<YearMonth, List<Memory>>> =
        all.sortedWith(NEWEST).groupBy { YearMonth.from(Instant.ofEpochSecond(it.takenAt).atZone(zone)) }.toList()

    private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy")
    /** "March 2025". */
    fun monthTitle(m: YearMonth): String = m.format(MONTH)

    /** Newest moment first (then the one added last), the order every strip, grid and viewer uses. */
    val NEWEST: Comparator<Memory> = compareByDescending<Memory> { it.takenAt }.thenByDescending { it.id }
}
