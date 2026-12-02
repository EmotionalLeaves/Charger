package com.emotionalleaves.gamelibrary.domain

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * The pure side of the "Today board" home-screen widget: the week strip, the quest summary and the kind words.
 * Nothing here ever says "missed" or counts a streak: past plans that didn't happen simply aren't shown.
 */
object TodayBoard {
    enum class Mark { None, Planned, Played }

    /** One day of the week strip. [planned] counts what's still shown for that day (kept plans, or anything from today on). */
    data class Day(val date: LocalDate, val letter: String, val mark: Mark, val today: Boolean, val planned: Int)

    /**
     * Monday to Sunday of the week starting [weekStart]: ✓ when a plan that day was kept, a ring when something is
     * planned for today or later, and nothing for past days whose plans didn't happen (no guilt).
     */
    fun strip(items: List<Plan.Item>, weekStart: LocalDate, today: LocalDate, played: Played, locale: Locale = Locale.getDefault()): List<Day> =
        Plan.days(weekStart).map { d ->
            val onDay = items.filter { it.date == d }
            val kept = onDay.count { Plan.isKept(it, played) }
            val mark = when {
                kept > 0 -> Mark.Played
                onDay.isNotEmpty() && !d.isBefore(today) -> Mark.Planned
                else -> Mark.None
            }
            val shown = if (d.isBefore(today)) kept else onDay.size
            Day(d, d.dayOfWeek.getDisplayName(TextStyle.NARROW, locale), mark, d == today, shown)
        }

    /** How many of [n] bar segments to fill for [frac]: something visible as soon as there's any progress, full only at 100 %. */
    fun segments(frac: Float, n: Int = 10): Int = when {
        frac.isNaN() || frac <= 0f -> 0
        frac >= 1f -> n
        else -> (frac * n).toInt().coerceIn(1, n - 1)
    }

    /** Today's quests at a glance. [next] is the first one not done yet. */
    data class Quests(val done: Int, val total: Int, val next: Gamify.QuestDef?) {
        val line: String get() = when {
            total == 0 -> "No quests today. Play whatever you like."
            done >= total -> "All $total quests done today ✨"
            next != null -> "$done/$total quests · next: ${next.emoji} ${next.title}"
            else -> "$done/$total quests done"
        }
    }

    /** Daily quests only (the weekly one has all week). [daily] is (quest, done) in display order. */
    fun quests(daily: List<Pair<Gamify.QuestDef, Boolean>>): Quests =
        Quests(daily.count { it.second }, daily.size, daily.firstOrNull { !it.second }?.first)

    /**
     * One gentle line for the bottom of the board. The week's own (kind) line wins; otherwise something that fits the
     * time of day. Never mentions what didn't happen.
     */
    fun cheer(weekLine: String?, quests: Quests?, hour: Int): String = when {
        weekLine != null -> weekLine
        quests != null && quests.total > 0 && quests.done >= quests.total -> "That's everything for today. Rest is good too 💜"
        quests != null && quests.done > 0 -> "Nice start today. Anything more is a bonus."
        hour < 12 -> "Good morning! Even five minutes later counts."
        hour < 18 -> "No pressure today: a few minutes is plenty."
        else -> "A cosy few minutes tonight? Only if you feel like it."
    }
}
