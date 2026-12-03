package com.emotionalleaves.gamelibrary.domain

/**
 * "How are you playing?": which of your games suit where you are right now (at the desk, on the sofa with a controller,
 * on your phone, with someone). Read only from the store categories Steam already gave us (appdetails); nothing new is
 * fetched. A game whose details haven't arrived yet is "unknown", never "no": it's ranked after the known matches
 * instead of hidden.
 */
object Setup {
    /** How well a game fits a setup. */
    enum class Fit { Full, Partial, Unknown, No }

    class Mode(val key: String, val emoji: String, val label: String, val short: String, val hint: String, val empty: String) {
        /** "🛋️ Sofa": the quiet pill and chip text. */
        val pill: String get() = "$emoji $short"
    }

    const val DESK = ""
    const val SOFA = "sofa"
    const val PHONE = "phone"
    const val TOGETHER = "together"

    val MODES = listOf(
        Mode(DESK, "🖥️", "At my desk", "Desk", "Every game.", ""),
        Mode(SOFA, "🛋️", "Sofa + controller", "Sofa", "Games with full controller support first, then ones with partial support.",
            "No sofa games found yet."),
        // Honest about how it works: Steam Link streams from your own PC, so a game needs touch support or a controller.
        Mode(PHONE, "📱", "On my phone", "Phone",
            "Streams from your PC with Steam Link. Games made for phones work with touch; the rest need a controller paired to your phone.",
            "No phone-friendly games found yet."),
        Mode(TOGETHER, "👥", "With someone", "Together", "Couch co-op, online co-op or Remote Play Together.",
            "No games to play with someone found yet."),
    )
    private val BY_KEY = MODES.associateBy { it.key }

    /** The setup for a saved key (an old or unknown key means the desk: no filter). */
    fun mode(key: String?): Mode = BY_KEY[key ?: DESK] ?: MODES[0]

    // ------------------------------------------------------------------ flags
    // One small int per game (worked out once per game in the library's classify cache), so filtering never re-reads JSON.
    /** No flags at all: the store details haven't arrived (or the store didn't have them). */
    const val UNKNOWN = 0
    /** The store details are in: everything not flagged below is a real "no". */
    const val KNOWN = 1
    private const val SOFA_FULL = 1 shl 1
    private const val SOFA_PART = 1 shl 2
    private const val PHONE_FULL = 1 shl 3
    private const val PHONE_PART = 1 shl 4
    private const val WITH_FULL = 1 shl 5
    private const val WITH_PART = 1 shl 6

    // Steam's own spellings (checked against store.steampowered.com/api/appdetails), matched without case: Steam writes
    // "Full controller support" but "Partial Controller Support".
    private val SOFA_FULL_CATS = setOf("full controller support")
    private val SOFA_PART_CATS = setOf("partial controller support")
    private val PHONE_FULL_CATS = setOf("remote play on phone", "touch only option")
    private val WITH_FULL_CATS = setOf("co-op", "online co-op", "lan co-op", "shared/split screen co-op", "shared/split screen",
        "shared/split screen pvp", "remote play together")
    private val WITH_PART_CATS = setOf("multi-player", "pvp", "online pvp", "lan pvp", "cross-platform multiplayer", "mmo")

    /** The setup flags for a game's store categories; null means the details aren't known yet. */
    fun flags(categories: List<String>?): Int {
        if (categories == null) return UNKNOWN
        var f = KNOWN
        for (c in categories) {
            val k = c.trim().lowercase()
            if (k in SOFA_FULL_CATS) f = f or SOFA_FULL
            if (k in SOFA_PART_CATS) f = f or SOFA_PART
            if (k in PHONE_FULL_CATS) f = f or PHONE_FULL
            if (k in WITH_FULL_CATS) f = f or WITH_FULL
            if (k in WITH_PART_CATS) f = f or WITH_PART
        }
        // On a phone, a game with full controller support works too, once a controller is paired with the phone.
        if (f and SOFA_FULL != 0) f = f or PHONE_PART
        return f
    }

    /** How well a game with these [flags] fits the setup [mode]. */
    fun fit(flags: Int, mode: String): Fit {
        if (mode == DESK || mode !in BY_KEY) return Fit.Full
        if (flags and KNOWN == 0) return Fit.Unknown
        val (full, part) = when (mode) {
            SOFA -> SOFA_FULL to SOFA_PART
            PHONE -> PHONE_FULL to PHONE_PART
            else -> WITH_FULL to WITH_PART
        }
        return when {
            flags and full != 0 -> Fit.Full
            flags and part != 0 -> Fit.Partial
            else -> Fit.No
        }
    }

    /** How well a game with these store [categories] (null: not known yet) fits the setup [mode]. */
    fun matches(categories: List<String>?, mode: String): Fit = fit(flags(categories), mode)

    /**
     * The games that suit [mode], best first: full matches, then partial ones, then games we don't know about yet.
     * The order within each tier is kept. No setup: the same list back.
     */
    fun filter(games: List<GameView>, mode: String): List<GameView> {
        if (mode == DESK || mode !in BY_KEY) return games
        val full = ArrayList<GameView>(); val part = ArrayList<GameView>(); val unk = ArrayList<GameView>()
        for (g in games) when (fit(g.setup, mode)) {
            Fit.Full -> full += g; Fit.Partial -> part += g; Fit.Unknown -> unk += g; Fit.No -> {}
        }
        return if (part.isEmpty() && unk.isEmpty()) full else ArrayList<GameView>(full.size + part.size + unk.size).apply { addAll(full); addAll(part); addAll(unk) }
    }

    /** With at least this many full matches to choose from, Today's pick doesn't reach for partial ones. */
    const val ENOUGH_FULL = 3

    /**
     * What Today's pick chooses from: the full matches when there are a few to play; otherwise full and partial; and
     * only when nothing known fits, the games whose details haven't loaded yet. Empty: nothing fits (say so kindly).
     */
    fun pickPool(games: List<GameView>, mode: String): List<GameView> {
        if (mode == DESK || mode !in BY_KEY) return games
        val full = ArrayList<GameView>(); val part = ArrayList<GameView>(); val unk = ArrayList<GameView>()
        for (g in games) when (fit(g.setup, mode)) {
            Fit.Full -> full += g; Fit.Partial -> part += g; Fit.Unknown -> unk += g; Fit.No -> {}
        }
        val fullOk = full.count(Logic::eligible)
        if (fullOk >= ENOUGH_FULL) return full
        if (fullOk + part.count(Logic::eligible) > 0) return full + part
        return unk
    }
}
