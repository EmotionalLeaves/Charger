package com.emotionalleaves.gamelibrary.domain

/**
 * "Showdown": eight games, seven quick this-or-that taps, one winner. Choosing between two things is much
 * easier than choosing from a whole library, so this is a gentle way to land on what to play.
 *
 * [rounds] holds the entrants of each round: rounds[0] has 8 appids, rounds[1] the 4 winners so far, and so on.
 */
data class Bracket(val rounds: List<List<Int>>) {
    val size get() = rounds.first().size

    /** The pair being decided now, or null when there's a champion. */
    val match: Pair<Int, Int>?
        get() {
            val r = rounds.last()
            val prev = if (rounds.size >= 2) rounds[rounds.size - 2] else null
            // The last round is still being filled while it's short of half the previous one.
            if (prev != null && r.size < prev.size / 2) return prev[r.size * 2] to prev[r.size * 2 + 1]
            if (r.size == 1) return null
            return r[0] to r[1]
        }

    /** Only once every match is decided (a round of one that's still being filled is not a champion). */
    val champion: Int? get() = if (match == null) rounds.last().singleOrNull() else null

    /** 0-based round number of the current match (0 = quarter-finals for 8 entrants). */
    val round: Int get() {
        val r = rounds.last(); val prev = if (rounds.size >= 2) rounds[rounds.size - 2] else null
        return if (prev != null && r.size < prev.size / 2) rounds.size - 2 else rounds.size - 1
    }

    /** How many picks have been made, and how many it takes in total. */
    val picksMade: Int get() = rounds.drop(1).sumOf { it.size }
    val picksTotal: Int get() = size - 1

    fun pick(winner: Int): Bracket {
        val m = match ?: return this
        require(winner == m.first || winner == m.second)
        val r = rounds.last(); val prev = if (rounds.size >= 2) rounds[rounds.size - 2] else null
        return if (prev != null && r.size < prev.size / 2) Bracket(rounds.dropLast(1) + listOf(r + winner))
        else Bracket(rounds + listOf(listOf(winner)))
    }

    fun encode(): String = rounds.joinToString(";") { it.joinToString(",") }

    companion object {
        const val SIZE = 8
        const val XP = 15

        fun decode(s: String): Bracket? = runCatching {
            val r = s.split(";").map { part -> part.split(",").map { it.toInt() } }
            Bracket(r).takeIf { r.first().size >= 2 && r.first().size and (r.first().size - 1) == 0 }
        }.getOrNull()

        /**
         * Up to eight contenders: anything pinned to Up next and games you're playing first, then unplayed and
         * barely-played games, spread across different genres so the match-ups feel different.
         * Returns null when there aren't at least four games to play with.
         */
        fun seed(games: List<GameView>, upNext: List<Int>, snoozed: Set<Int>, random: kotlin.random.Random = kotlin.random.Random): Bracket? {
            val pool = games.filter { Logic.eligible(it) && it.appid !in snoozed && it.status != "Finished" }
            val byId = pool.associateBy { it.appid }
            val chosen = LinkedHashSet<Int>()
            upNext.filter { it in byId }.take(3).forEach { chosen += it }
            pool.filter { it.status == "Playing" }.shuffled(random).take(2).forEach { chosen += it.appid }
            val rest = pool.filter { it.appid !in chosen && it.playtime < 120 }.shuffled(random)
            val groupsUsed = chosen.mapNotNull { byId[it]?.group }.toMutableSet()
            // First pass: one per new genre group; second pass: fill up.
            rest.forEach { g -> if (chosen.size < SIZE && g.group !in groupsUsed) { chosen += g.appid; groupsUsed += g.group } }
            rest.forEach { g -> if (chosen.size < SIZE) chosen += g.appid }
            if (chosen.size < SIZE) pool.shuffled(random).forEach { if (chosen.size < SIZE) chosen += it.appid }
            val n = when { chosen.size >= 8 -> 8; chosen.size >= 4 -> 4; else -> return null }
            return Bracket(listOf(chosen.take(n).shuffled(random)))
        }

        fun roundName(round: Int, size: Int): String = when (size shr round) {
            2 -> "Final"; 4 -> "Semi-finals"; 8 -> "Quarter-finals"; else -> "Round ${round + 1}"
        }
    }
}
