package com.emotionalleaves.gamelibrary.domain

import java.time.LocalDate

/**
 * A little companion who grows with your level and perks up when you play. It never gets sad, sick or
 * hungry: the worst it does is doze off, and one game (or a pat) wakes it again. Nothing to keep up with.
 */
object Pet {
    enum class Mood { Happy, Content, Sleepy }

    /** Stage names, in order. Hatching happens at level 3 so the egg is around for the first day or two. */
    val STAGES = listOf("Egg", "Sprout", "Fluff", "Wingling", "Starling")

    /** Level needed to reach each stage (same index as [STAGES]). */
    val STAGE_LEVELS = listOf(1, 3, 8, 16, 25)

    fun stage(level: Int): Int = STAGE_LEVELS.indexOfLast { level >= it }.coerceAtLeast(0)

    /** Levels until the next stage, or null at the last one. */
    fun toNextStage(level: Int): Int? = STAGE_LEVELS.getOrNull(stage(level) + 1)?.let { it - level }

    /**
     * Played today → happy. Within the last three days → content. Longer → sleepy (never worse).
     * A pat today lifts a sleepy pet to content, so it always responds to you.
     */
    fun mood(today: LocalDate, lastPlayed: LocalDate?, pettedToday: Boolean): Mood {
        val days = lastPlayed?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today) } ?: Long.MAX_VALUE
        return when {
            days <= 0 -> Mood.Happy
            days <= 3 || pettedToday -> Mood.Content
            else -> Mood.Sleepy
        }
    }

    /** Six soft hues to choose from (HSV hue degrees). */
    val HUES = listOf(275f, 200f, 160f, 35f, 340f, 50f)

    val NAMES = listOf("Pip", "Mochi", "Bean", "Nori", "Pixel", "Tofu", "Biscuit", "Sprocket", "Luma", "Dumpling")

    const val PET_XP = 3

    /** Something to wear. Most unlock with your level; the festive ones are around in their month. */
    data class Hat(val id: String, val name: String, val emoji: String, val level: Int = 1, val month: Int = 0, val journey: Boolean = false)

    val HATS = listOf(
        Hat("none", "Nothing", "🚫"),
        Hat("flower", "Flower", "🌸", level = 3),
        Hat("party", "Party hat", "🥳", level = 5),
        Hat("headphones", "Headphones", "🎧", level = 8),
        Hat("beanie", "Beanie", "🧶", level = 10),
        Hat("wizard", "Wizard hat", "🧙", level = 14),
        Hat("santa", "Santa hat", "🎅", month = 12),
    ) + Journey.HATS

    /** [owned]: hats earned on the Journey, which stay unlocked forever (Journey hats unlock no other way). */
    fun hatUnlocked(h: Hat, level: Int, today: LocalDate, owned: Set<String> = emptySet()): Boolean =
        h.id in owned || (!h.journey && if (h.month != 0) today.monthValue == h.month else level >= h.level)

    /** The hat it's wearing, or "none" if the saved one isn't available (yet or any more). */
    fun wearing(saved: String, level: Int, today: LocalDate, owned: Set<String> = emptySet()): String =
        HATS.firstOrNull { it.id == saved }?.takeIf { hatUnlocked(it, level, today, owned) }?.id ?: "none"

    /** A line for the speech bubble. [seed] keeps it steady through a day. */
    fun line(mood: Mood, stage: Int, seed: Int): String {
        if (stage == 0) return listOf(
            "*wobble wobble*", "Something is stirring in there…", "It's warm. Keep playing and it'll hatch.",
        )[Math.floorMod(seed, 3)]
        val pool = when (mood) {
            Mood.Happy -> listOf("We played today! ✨", "That was fun. Same time tomorrow?", "I'm buzzing!", "Best day.", "Your library is lucky to have you.")
            Mood.Content -> listOf("Ready when you are.", "What are we playing next?", "Just vibing.", "Spin the wheel? 🎡", "Hi there 👋")
            Mood.Sleepy -> listOf("Zzz… a short game would wake me up.", "*snore* … five minutes counts!", "Zzz… dreaming of pixels…")
        }
        return pool[Math.floorMod(seed, pool.size)]
    }
}
