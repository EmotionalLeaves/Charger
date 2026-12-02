package com.emotionalleaves.gamelibrary.domain

import java.security.MessageDigest
import java.time.LocalDate

/**
 * Weekly Bingo: a 3×3 card of small, optional play goals, new every Monday. The middle is a free space.
 * Every finished line (row, column, diagonal) gives a pack; a full card gives three more.
 * Goals are all things the app already notices (sessions, moods, spins, genres), so nothing needs typing in.
 */
object Bingo {
    data class Cell(val id: String, val emoji: String, val text: String, val goal: Int = 1)

    const val FREE = "free"
    const val LINE_XP = 60
    const val FULL_XP = 250
    /** Packs per finished line, and the extra for blacking out the whole card. */
    const val LINE_PACKS = 1
    const val FULL_PACKS = 3

    val POOL = listOf(
        Cell("s3", "🎮", "Play 3 sessions", 3),
        Cell("days3", "📅", "Play on 3 days", 3),
        Cell("new", "🧭", "Open a game you've never played"),
        Cell("cozy", "🍵", "Play something cozy"),
        Cell("known", "💜", "Revisit an old favourite"),
        Cell("short", "⏱️", "Do a 5-minute session"),
        Cell("spin", "🎡", "Spin the wheel"),
        Cell("pick", "⭐", "Play a pick of the day"),
        Cell("pack", "🃏", "Open a pack"),
        Cell("draw2", "🎴", "Flip the daily card twice", 2),
        Cell("mood2", "🙂", "Check in with a face twice", 2),
        Cell("sort2", "🗂️", "Sort 2 games", 2),
        Cell("genres3", "🎨", "Play 3 different genres", 3),
        Cell("duel", "⚔️", "Win a card duel"),
        Cell("ach", "🏅", "Earn a Steam achievement"),
        Cell("treasure2", "🎁", "Find 2 world treasures", 2),
    )

    private val SINCE = mapOf("duel" to LocalDate.of(2026, 12, 7), "ach" to LocalDate.of(2026, 12, 7), "treasure2" to LocalDate.of(2026, 12, 14))

    private fun seed(vararg parts: Any): java.math.BigInteger =
        java.math.BigInteger(1, MessageDigest.getInstance("SHA-256").digest(parts.joinToString("|").toByteArray()))

    fun weekStart(day: LocalDate): LocalDate = day.minusDays((day.dayOfWeek.value - 1).toLong())

    /** This week's card: 9 cells, the same all week. Two cells ask for genres you actually own (your biggest ones). */
    fun card(day: LocalDate, topGroups: List<String>, hasWorld: Boolean = true): List<Cell> {
        val ws = weekStart(day).toString()
        val genres = topGroups.take(6).sortedBy { seed(ws, "g", it) }.take(2).map { Cell("g:$it", "🗺️", "Play something $it") }
        // Squares added later join from the next new card, so this week's card never reshuffles after an update.
        val rest = POOL.filter { weekStart(day) >= (SINCE[it.id] ?: LocalDate.MIN) && (hasWorld || it.id != "treasure2") }.sortedBy { seed(ws, it.id) }.take(8 - genres.size)
        val eight = (genres + rest).sortedBy { seed(ws, "pos", it.id) }
        return eight.take(4) + Cell(FREE, "✨", "Free space") + eight.drop(4)
    }

    /** Rebuilds a saved square from its id (a genre square's id carries its genre). */
    fun cell(id: String): Cell = when {
        id == FREE -> Cell(FREE, "✨", "Free space")
        id.startsWith("g:") -> Cell(id, "🗺️", "Play something ${id.removePrefix("g:")}")
        else -> POOL.firstOrNull { it.id == id } ?: Cell(id, "❔", id)
    }

    fun have(c: Cell, f: Gamify.Facts): Int = when {
        c.id == FREE -> 1
        c.id.startsWith("g:") -> if (c.id.removePrefix("g:") in f.groups) 1 else 0
        else -> when (c.id) {
            "s3" -> f.sessions; "days3" -> f.playDays; "new" -> f.newGames; "cozy" -> f.cozySessions
            "known" -> f.knownSessions; "short" -> f.shortSessions; "spin" -> f.spins; "pick" -> f.pickSessions
            "pack" -> f.packs; "draw2" -> f.draws; "mood2" -> f.moodChecks; "sort2" -> f.organized; "genres3" -> f.genresPlayed; "duel" -> f.duelWins; "ach" -> f.achUnlocks; "treasure2" -> f.treasures
            else -> 0
        }
    }.coerceAtMost(c.goal)

    val LINES = listOf(
        listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
        listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
        listOf(0, 4, 8), listOf(2, 4, 6),
    )

    fun lines(done: List<Boolean>): List<Int> = LINES.indices.filter { i -> LINES[i].all { done.getOrElse(it) { false } } }

    /** How many cells away the nearest line is (0 = you have one). Used for a little "one more for Bingo!" nudge. */
    fun closest(done: List<Boolean>): Int = LINES.minOf { l -> l.count { !done.getOrElse(it) { false } } }
}
