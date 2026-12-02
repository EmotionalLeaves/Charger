package com.emotionalleaves.gamelibrary.domain

import java.time.LocalDate
import java.time.YearMonth

/**
 * The Journey: a free, kind seasonal reward track. Each calendar month is a season with its own look, and the XP you
 * earn that month walks you along 30 tiers of rewards. Nothing is ever lost: reached tiers stay claimable all month,
 * and anything you didn't claim is handed to you after the month ends.
 */
object Journey {
    const val TIERS = 30

    /**
     * Journey points (= XP earned this month) per tier.
     *
     * A session started from the app is worth about 55 XP (start 20 + finish 30 + mood 5), a daily quest 30–60 more,
     * and pats, treasure and Bingo add a little. A relaxed player with three or four sessions a week and a quest or two
     * earns roughly 1,500–2,000 XP a month: tiers 15–20, which already includes the season's hat (tier 16). Someone
     * who plays most days (~100 XP a day) reaches all 30 tiers (3,000 XP) near the end of the month.
     */
    const val POINTS_PER_TIER = 100

    /** Tiers with something more than a pack. */
    const val BACK_TIER = 8
    const val HAT_TIER = 16

    /** What's drifting across the screen in this season. */
    enum class Particle { Snow, Sparkles, Hearts, Clover, Rain, Petals, Motes, Stars, Bubbles, Wisps, Leaves }

    /** One month's season. Colours are ARGB; [hat] and [back] are the season's keepsakes. */
    data class Season(
        val month: Int, val name: String, val emoji: String, val colorA: Long, val colorB: Long, val particle: Particle,
        val hat: String, val hatName: String, val hatEmoji: String, val back: String, val backName: String,
    )

    val SEASONS = listOf(
        Season(1, "Fresh Start", "🌱", 0xFF0F766E, 0xFF34D399, Particle.Sparkles, "j_sprout", "Little sprout", "🌱", "journey_01", "Fresh Start"),
        Season(2, "Heartglow", "💗", 0xFF9D174D, 0xFFF472B6, Particle.Hearts, "j_heart", "Heart clip", "💗", "journey_02", "Heartglow"),
        Season(3, "Lucky Clover", "🍀", 0xFF166534, 0xFF84CC16, Particle.Clover, "j_clover", "Clover top hat", "🍀", "journey_03", "Lucky Clover"),
        Season(4, "April Showers", "🌧️", 0xFF334155, 0xFF60A5FA, Particle.Rain, "j_rainhat", "Rain hat", "☔", "journey_04", "April Showers"),
        Season(5, "In Bloom", "🌷", 0xFF86198F, 0xFFF9A8D4, Particle.Petals, "j_bloom", "Flower crown", "🌷", "journey_05", "In Bloom"),
        Season(6, "Sunny Days", "☀️", 0xFFC2410C, 0xFFFDE047, Particle.Motes, "j_sunhat", "Sun hat", "👒", "journey_06", "Sunny Days"),
        Season(7, "Starry Nights", "🎆", 0xFF1E1B4B, 0xFF818CF8, Particle.Stars, "j_star", "Star clip", "⭐", "journey_07", "Starry Nights"),
        Season(8, "Ocean Breeze", "🌊", 0xFF0C4A6E, 0xFF2DD4BF, Particle.Bubbles, "j_sailor", "Sailor cap", "⚓", "journey_08", "Ocean Breeze"),
        Season(9, "Harvest Moon", "🌕", 0xFF312E81, 0xFFF59E0B, Particle.Motes, "j_moon", "Moon clip", "🌙", "journey_09", "Harvest Moon"),
        Season(10, "Cosy Spooky", "🎃", 0xFF3B0764, 0xFFF97316, Particle.Wisps, "j_witch", "Witch hat", "🧹", "journey_10", "Cosy Spooky"),
        Season(11, "Golden Leaves", "🍂", 0xFF7C2D12, 0xFFFBBF24, Particle.Leaves, "j_acorn", "Acorn cap", "🌰", "journey_11", "Golden Leaves"),
        Season(12, "Winter Journey", "❄️", 0xFF0B1E4B, 0xFF7DD3FC, Particle.Snow, "j_earmuffs", "Snug earmuffs", "🎧", "journey_12", "Winter Journey"),
    )

    /** The hat for finishing any season (once). */
    const val LAUREL = "j_laurel"

    /** Season hats, for the companion's wardrobe. They stay yours forever once claimed. */
    val HATS: List<Pet.Hat> = SEASONS.map { Pet.Hat(it.hat, it.hatName, it.hatEmoji, journey = true) } +
        Pet.Hat(LAUREL, "Golden laurel", "🏆", journey = true)

    fun season(date: LocalDate): Season = SEASONS[date.monthValue - 1]
    fun season(month: YearMonth): Season = SEASONS[month.monthValue - 1]

    /** Tiers reached with [points] (0 until the first 100). */
    fun tierFor(points: Int): Int = (points / POINTS_PER_TIER).coerceIn(0, TIERS)

    /** Points into the current tier, and how many that tier needs (0/0 once finished). */
    fun progress(points: Int): Pair<Int, Int> =
        if (tierFor(points) >= TIERS) 0 to 0 else (points.coerceAtLeast(0) % POINTS_PER_TIER) to POINTS_PER_TIER

    /** Days left in the season, counting today. */
    fun daysLeft(date: LocalDate): Int = date.lengthOfMonth() - date.dayOfMonth + 1

    sealed interface Reward {
        data class Packs(val n: Int) : Reward
        data class Shards(val n: Int) : Reward
        data class Hat(val id: String) : Reward
        data class CardBack(val id: String) : Reward
        /** Tier 30: a season star for your album, a bundle, and the golden laurel the first time. */
        data class Finale(val packs: Int, val shards: Int) : Reward
    }

    /** What tier [tier] gives in [s]. Mostly packs, shards now and then, the season's keepsakes, and a big finish. */
    fun reward(tier: Int, s: Season): Reward = when {
        tier >= TIERS -> Reward.Finale(packs = 3, shards = 20)
        tier == BACK_TIER -> Reward.CardBack(s.back)
        tier == HAT_TIER -> Reward.Hat(s.hat)
        tier % 5 == 0 -> Reward.Packs(if (tier == 25) 3 else 2)
        tier % 5 == 3 -> Reward.Shards(if (tier < 10) 5 else if (tier < 20) 8 else 10)
        else -> Reward.Packs(1)
    }

    fun label(r: Reward, s: Season): String = when (r) {
        is Reward.Packs -> if (r.n == 1) "A card pack" else "${r.n} card packs"
        is Reward.Shards -> "${r.n} shards"
        is Reward.Hat -> s.hatName
        is Reward.CardBack -> "${s.backName} card back"
        is Reward.Finale -> "Season star + ${r.packs} packs + ${r.shards} shards"
    }

    fun short(r: Reward, s: Season): String = when (r) {
        is Reward.Packs -> "×${r.n}"
        is Reward.Shards -> "${r.n}✨"
        is Reward.Hat -> "Hat"
        is Reward.CardBack -> "Back"
        is Reward.Finale -> "Star"
    }

    fun emoji(r: Reward, s: Season): String = when (r) {
        is Reward.Packs -> "🃏"
        is Reward.Shards -> "✨"
        is Reward.Hat -> s.hatEmoji
        is Reward.CardBack -> "🎴"
        is Reward.Finale -> "🌟"
    }
}
