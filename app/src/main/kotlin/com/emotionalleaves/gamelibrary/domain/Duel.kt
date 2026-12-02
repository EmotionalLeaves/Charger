package com.emotionalleaves.gamelibrary.domain

import java.time.LocalDate
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Card Duel: a two-minute, Top Trumps-style game with your binder. Five rounds; on your turns you pick the stat,
 * on the rival's turns it picks. Higher number takes the round. The rival's deck comes from your own library,
 * matched to how rare your hand is, so a fresh binder never faces a wall of Legendaries.
 */
object Duel {
    enum class Stat(val label: String, val emoji: String, val hint: String) {
        POWER("Power", "⚡", "Grows with hours played"),
        RARITY("Rarity", "★", "Card rarity, plus a bonus if it's foil"),
        MASTERY("Mastery", "🏅", "Share of the game's achievements you have"),
        LUCK("Luck", "🍀", "Changes every week"),
    }

    data class Fighter(val game: GameView, val foil: Boolean, val stats: Map<Stat, Int>) {
        operator fun get(s: Stat) = stats[s] ?: 0
    }

    const val HAND = 5
    const val REWARD_XP = 30
    const val REWARD_SHARDS = 2
    /** Wins that pay out each day; after that it's just for fun (keeps it a treat, not a grind). */
    const val DAILY_REWARDS = 3

    /** All stats are 1–100 so they feel comparable. 300 hours is full Power. */
    fun fighter(g: GameView, foil: Boolean, achPct: Int?, week: LocalDate): Fighter {
        val r = Cards.rarity(g)
        val power = (sqrt(g.playtime.toDouble()) / sqrt(300.0 * 60) * 100).toInt().coerceIn(1, 100)
        val rarity = (r.stars * 18 + if (foil) 10 else 0).coerceIn(1, 100)
        val mastery = (achPct ?: 0).coerceIn(1, 100)
        val luck = (Math.floorMod((g.appid.toLong() * 2654435761L) xor week.toEpochDay() * 40503L, 100L) + 1).toInt()
        return Fighter(g, foil, mapOf(Stat.POWER to power, Stat.RARITY to rarity, Stat.MASTERY to mastery, Stat.LUCK to luck))
    }

    private fun strength(f: Fighter) = f.stats.values.sum()

    /** Your hand (from cards you own) and a rival hand of similar overall strength from the rest of your library. */
    fun deal(mine: List<Fighter>, library: List<Fighter>, rng: Random = Random.Default): Pair<List<Fighter>, List<Fighter>>? {
        if (mine.size < HAND) return null
        val hand = mine.shuffled(rng).take(HAND)
        val ids = hand.map { it.game.appid }.toSet()
        val others = library.filter { it.game.appid !in ids }.ifEmpty { return null }
        val target = hand.map(::strength).average()
        val near = others.sortedBy { kotlin.math.abs(strength(it) - target) }.take(maxOf(HAND * 4, 20)).shuffled(rng)
        val rival = (near + others.shuffled(rng)).distinctBy { it.game.appid }.take(HAND)
        return if (rival.size < HAND) null else hand to rival
    }

    /** The rival picks its best stat, but not always (it's a friendly rival). */
    fun rivalPick(f: Fighter, rng: Random = Random.Default): Stat =
        if (rng.nextFloat() < 0.75f) Stat.entries.maxBy { f[it] } else Stat.entries.random(rng)

    /** 1 = a wins, -1 = b wins, 0 = tie. */
    fun round(a: Fighter, b: Fighter, s: Stat): Int = a[s].compareTo(b[s]).coerceIn(-1, 1)

    // ------------------------------------------------------------------ daily boss
    data class Boss(val id: String, val name: String, val emoji: String, val blurb: String, val stars: Int)

    val BOSSES = listOf(
        Boss("hoarder", "The Hoarder", "🐉", "Your most-played games, all in one deck.", 3),
        Boss("collector", "The Collector", "💎", "Only Rare cards and up.", 3),
        Boss("stranger", "The Stranger", "👤", "Games you've never played. Easy, but sneaky Luck.", 1),
        Boss("gambler", "The Gambler", "🎲", "This week's luckiest cards.", 2),
        Boss("scholar", "The Scholar", "📚", "Games where you've earned the most achievements.", 2),
        Boss("twin", "The Twin", "🎭", "Your own best cards, mirrored. Good luck!", 3),
    )

    fun bossFor(day: LocalDate): Boss = BOSSES[Math.floorMod(day.toEpochDay(), BOSSES.size.toLong()).toInt()]

    /** The boss's five cards, chosen from your library by its rule (falls back to a normal rival deck if the rule finds too few). */
    fun bossDeck(boss: Boss, mine: List<Fighter>, library: List<Fighter>, rng: Random = Random.Default, hand: List<Fighter> = emptyList()): List<Fighter>? {
        // The boss never fields a game that's in your hand (except The Twin, whose whole point is mirroring you).
        val handIds = hand.map { it.game.appid }.toSet()
        val lib = library.filter { it.game.appid !in handIds }
        val pool = when (boss.id) {
            "hoarder" -> lib.sortedByDescending { it.game.playtime }.take(8)
            "collector" -> lib.filter { Cards.rarity(it.game) >= Cards.Rarity.RARE }.sortedByDescending { it[Stat.RARITY] }.take(10)
            "stranger" -> lib.filter { it.game.playtime == 0 }
            "gambler" -> lib.sortedByDescending { it[Stat.LUCK] }.take(8)
            "scholar" -> lib.sortedByDescending { it[Stat.MASTERY] }.take(8)
            "twin" -> mine.sortedByDescending { it.stats.values.sum() }.take(HAND)
            else -> emptyList()
        }
        return if (pool.size >= HAND) pool.shuffled(rng).take(HAND) else deal(mine, library, rng)?.second
    }

    /** Even rounds are yours to call (0, 2, 4), so you choose three of five. */
    fun yourTurn(round: Int) = round % 2 == 0
}
