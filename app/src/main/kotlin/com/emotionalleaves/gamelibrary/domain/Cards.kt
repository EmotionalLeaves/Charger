package com.emotionalleaves.gamelibrary.domain

import kotlin.random.Random

/**
 * Every game you own is a collectible card. Rarity comes from how much it means to you (hours played,
 * finishing it), so your favourites are your rarest cards. Packs are earned by playing.
 */
object Cards {
    enum class Rarity(val label: String, val color: Long, val weight: Double, val stars: Int) {
        COMMON("Common", 0xFF94A3B8, 60.0, 1),
        UNCOMMON("Uncommon", 0xFF34D399, 25.0, 2),
        RARE("Rare", 0xFF38BDF8, 10.0, 3),
        EPIC("Epic", 0xFFC084FC, 4.0, 4),
        LEGENDARY("Legendary", 0xFFFBBF24, 1.0, 5),
    }

    fun rarity(g: GameView): Rarity = when {
        g.playtime >= 150 * 60 || (g.status == "Finished" && g.playtime >= 40 * 60) -> Rarity.LEGENDARY
        g.playtime >= 50 * 60 || g.status == "Finished" -> Rarity.EPIC
        g.playtime >= 10 * 60 -> Rarity.RARE
        g.playtime >= 2 * 60 -> Rarity.UNCOMMON
        else -> Rarity.COMMON
    }

    /** Card "power" for fun: grows with hours, never shrinks. */
    fun power(g: GameView): Int = (10 + Math.sqrt(g.playtime.toDouble()) * 6).toInt().coerceAtMost(999)

    const val PACK_SIZE = 5
    /** Chance any single pull is a shiny foil version. */
    const val FOIL_CHANCE = 0.06
    /** Three copies of a card make it foil for good. */
    const val COPIES_FOR_FOIL = 3

    data class Pull(val game: GameView, val rarity: Rarity, val foil: Boolean)

    /**
     * Five cards from your library. Rarer cards are rarer pulls, and every pack has at least one Rare or better
     * (if you own any), so every pack has a moment.
     */
    /** Spare copies turn into shards; shards craft a card you're missing. Rarer cards cost more. */
    fun craftCost(r: Rarity): Int = when (r) { Rarity.COMMON -> 3; Rarity.UNCOMMON -> 5; Rarity.RARE -> 8; Rarity.EPIC -> 12; Rarity.LEGENDARY -> 20 }

    /** A set is one genre's games. Completing it (every card collected) pays out once. */
    data class SetProgress(val group: String, val have: Int, val total: Int, val games: List<GameView>) {
        val complete get() = total >= SET_MIN && have >= total
    }
    /** Single-game genres would complete instantly, so a set needs at least two cards. */
    const val SET_MIN = 2
    const val SET_PACKS = 2

    fun sets(games: List<GameView>, owned: Set<Int>): List<SetProgress> = games
        .filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS && it.group != Genres.UNSORTED }
        .groupBy { it.group }
        .map { (g, items) -> SetProgress(g, items.count { it.appid in owned }, items.size, items.sortedWith(compareBy({ it.appid !in owned }, { -it.playtime }))) }
        .filter { it.total >= SET_MIN }
        // Closest to done first: that's the motivating one.
        .sortedWith(compareBy({ it.complete }, { -(it.have.toFloat() / it.total) }, { it.total - it.have }))

    /** One free card a day: a normal weighted pull. No streak, nothing lost if you skip a day. */
    fun dailyDraw(games: List<GameView>, rng: Random = Random.Default): Pull? {
        val pool = games.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS }.ifEmpty { games }
        if (pool.isEmpty()) return null
        val byRarity = pool.groupBy(::rarity)
        val tiers = Rarity.entries.filter { !byRarity[it].isNullOrEmpty() }
        var r = rng.nextDouble() * tiers.sumOf { it.weight }
        var tier = tiers.last()
        for (t in tiers) { r -= t.weight; if (r <= 0) { tier = t; break } }
        return Pull(byRarity.getValue(tier).random(rng), tier, rng.nextDouble() < FOIL_CHANCE)
    }

    fun openPack(games: List<GameView>, rng: Random = Random.Default): List<Pull> {
        val pool = games.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS }.ifEmpty { games }
        if (pool.isEmpty()) return emptyList()
        val byRarity = pool.groupBy(::rarity)
        val used = HashSet<Int>()
        fun draw(minRarity: Rarity = Rarity.COMMON): Pull {
            // No game twice in one pack while there are enough games to go round.
            fun left(t: Rarity) = byRarity[t].orEmpty().filter { it.appid !in used }.ifEmpty { if (used.size >= pool.size) byRarity[t].orEmpty() else emptyList() }
            val tiers = Rarity.entries.filter { it >= minRarity && left(it).isNotEmpty() }
                .ifEmpty { Rarity.entries.filter { left(it).isNotEmpty() } }
            var r = rng.nextDouble() * tiers.sumOf { it.weight }
            var tier = tiers.last()
            for (t in tiers) { r -= t.weight; if (r <= 0) { tier = t; break } }
            val g = left(tier).random(rng)
            used += g.appid
            return Pull(g, tier, rng.nextDouble() < FOIL_CHANCE)
        }
        // The guaranteed Rare is drawn first so the other four can't use up the rare games.
        val best = draw(Rarity.RARE)
        val pulls = MutableList(PACK_SIZE - 1) { draw() }
        pulls += best
        return pulls.sortedBy { it.rarity.ordinal }   // best card last, for the big reveal
    }
}
