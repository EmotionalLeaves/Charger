package com.emotionalleaves.gamelibrary.domain

import java.time.LocalDate
import java.time.Month

/**
 * A December advent calendar: 24 doors, one more unlocks each day. Missed days stay openable until the end of
 * December, so there's nothing to keep up with. Some doors hold packs, some shards, the rest XP.
 */
object Advent {
    const val DOORS = 24

    sealed interface Gift {
        data class Xp(val amount: Int) : Gift
        data class Packs(val n: Int) : Gift
        data class Shards(val n: Int) : Gift
    }

    fun gift(day: Int): Gift = when {
        day == 24 -> Gift.Packs(3)
        day % 6 == 0 -> Gift.Packs(1)
        day % 5 == 0 -> Gift.Shards(3)
        else -> Gift.Xp(20 + day * 2)
    }

    fun label(g: Gift) = when (g) {
        is Gift.Xp -> "+${g.amount} XP"
        is Gift.Packs -> if (g.n == 1) "A card pack 🃏" else "${g.n} card packs 🃏"
        is Gift.Shards -> "✨ ${g.n} shards"
    }

    /** Shown from Dec 1 to Dec 31 (the last week is for catching up). */
    fun season(today: LocalDate) = today.month == Month.DECEMBER

    fun unlocked(day: Int, today: LocalDate) = season(today) && day in 1..DOORS && today.dayOfMonth >= day

    /** Door positions on the calendar, shuffled once (the same every year) so it feels like a real one. */
    val LAYOUT: List<Int> = listOf(13, 2, 21, 7, 18, 10, 4, 24, 15, 1, 9, 20, 6, 23, 12, 3, 17, 8, 22, 14, 5, 19, 11, 16)
}
