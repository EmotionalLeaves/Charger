package com.emotionalleaves.gamelibrary.domain

/**
 * "✨ New for you": the features added in recent updates, each with the version it arrived in and one line on why it
 * helps, plus the small rules for when to show them (the showcase after an update, and one gentle spotlight tip at a
 * time on redesigned screens). Pure, so it's unit-tested; the app's FEATURES list gives each id its name and emoji.
 */
object NewFeatures {
    data class Pitch(val id: String, val addedIn: String, val pitch: String)

    /** Most helpful first: the order the showcase uses. */
    val ALL: List<Pitch> = listOf(
        Pitch("deals", "2.87.0", "Your wishlist ranked by how good each price really is, and a quiet note when one reaches your price."),
        Pitch("memories", "2.85.0", "Keep the moments, not just the minutes: screenshots and photos on each game, and on this day."),
        Pitch("feel", "2.88.0", "See which games tend to lift your mood, from your own check-ins, and find comfort games for low days."),
        Pitch("widgets", "2.84.0", "Today's pick, your next step and a live session timer, right on your home screen."),
        Pitch("ask", "2.82.0", "Say what you're in the mood for, in your own words, and get one game that fits, with why."),
        Pitch("goals", "2.76.0", "Write down your next step in a game, so coming back never means starting from zero."),
        Pitch("session", "2.79.0", "A calm timer with your goal beside it, a place to jot thoughts, and one soft nudge when time's up."),
        Pitch("search", "2.70.0", "One box finds your games, notes, achievements, settings and every corner of the app."),
        Pitch("smart", "2.78.0", "Shelves that fill themselves: short games, cozy ones, the ones you nearly finished."),
        Pitch("setup", "2.68.0", "On the sofa, on your phone or with a friend? Today only picks games that fit."),
        Pitch("insights", "2.69.0", "See when and what you actually play, as calm charts. A mirror, never a scoreboard."),
        Pitch("gamepage", "2.71.0", "Every game's page is new: its art, one big Play, and tabs for goals, news and achievements."),
        Pitch("card", "2.81.0", "A trading-card profile of you as a player, to keep or to share."),
        Pitch("news", "2.66.0", "Big updates for the games you care about, in one quiet list. Never a notification."),
        Pitch("light", "2.73.0", "Prefer bright pages? Light and Black modes, or let the app follow your phone."),
        Pitch("year", "2.64.0", "Your year in games, told as a short story you can flip through."),
        Pitch("sale", "2.63.0", "A shortlist and a budget for the next Steam sale, so you only buy what you'll play."),
        Pitch("discover", "2.71.0", "Instant Gaming's price next to Steam's, shown only when it's really cheaper."),
    )

    private val BY_ID = ALL.associateBy { it.id }
    fun pitch(id: String): Pitch? = BY_ID[id]

    /** At most this many cards at once, so it never feels like homework. */
    const val MAX = 6

    // Settings keys.
    const val KEY_OPENED = "feat_opened"
    const val KEY_SHOWCASE = "feat_showcase_for"
    const val KEY_INFERRED = "feat_inferred"
    /** The version you updated from, for a showcase held back (a session was running, or Low-energy was on). */
    const val KEY_SHOWCASE_PENDING = "feat_showcase_pending"
    const val KEY_TIPS_SEEN = "tips_seen"
    const val KEY_TIPS_DAY = "tips_day"
    const val KEY_TIPS_TODAY = "tips_today"
    /** "No more tips" (and the screen tour's quiet default). */
    const val KEY_TIPS_OFF = "tips_off"

    /** Features that exist in [current] and that you haven't opened yet, most helpful first. */
    fun unopened(opened: Set<String>, current: String): List<Pitch> = ALL.filter { it.id !in opened && !Changelog.newer(it.addedIn, current) }

    /**
     * The cards for the showcase after an update: features you haven't opened, that arrived since the last showcase
     * (everything, the first time), most helpful first, at most [max].
     */
    fun forShowcase(opened: Set<String>, lastShowcase: String, current: String, max: Int = MAX): List<Pitch> =
        unopened(opened, current).filter { lastShowcase.isEmpty() || Changelog.newer(it.addedIn, lastShowcase) }.take(max)

    /**
     * Show the showcase now? Only after an update (never on a fresh install: [seenVersion] empty), once per version,
     * and only when it has something you haven't tried.
     */
    fun showcaseDue(seenVersion: String, current: String, lastShowcase: String, opened: Set<String>): Boolean =
        seenVersion.isNotEmpty() && seenVersion != current && lastShowcase != current && forShowcase(opened, lastShowcase, current).isNotEmpty()

    /**
     * The version a launch treats as "updated from" for the showcase: a held-back one ([pending], it covers everything
     * since) or else [seenVersion] when it isn't [current]. Null: not after an update, nothing held.
     */
    fun showcaseFrom(seenVersion: String, current: String, pending: String): String? = when {
        pending.isNotEmpty() && pending != current -> pending
        seenVersion.isNotEmpty() && seenVersion != current -> seenVersion
        else -> null
    }

    enum class ShowcaseNow { SHOW, HOLD, NONE }

    /**
     * What a launch does with the showcase: [ShowcaseNow.SHOW] it; [ShowcaseNow.HOLD] it for a later ordinary launch
     * (it would cover a running session, or Low-energy mode is on: no pop-ups); or [ShowcaseNow.NONE] (not due).
     */
    fun showcaseNow(from: String?, current: String, lastShowcase: String, opened: Set<String>, sessionOpen: Boolean, lowEnergy: Boolean): ShowcaseNow = when {
        from == null || !showcaseDue(from, current, lastShowcase, opened) -> ShowcaseNow.NONE
        sessionOpen || lowEnergy -> ShowcaseNow.HOLD
        else -> ShowcaseNow.SHOW
    }

    /**
     * For people who used a feature before it was tracked: what they've already made says they found it (a goal, a
     * smart collection, a gamer card…). [signals]: feature id to "there's something of yours in it".
     */
    fun inferOpened(signals: Map<String, Boolean>): Set<String> = signals.filterValues { it }.keys.filter { it in BY_ID }.toSet()

    // ------------------------------------------------------------------ spotlight tips

    /** One gentle tip on a redesigned screen. [feature]: the feature it belongs to (seeing it counts as finding it). */
    data class Tip(val id: String, val text: String, val feature: String? = null)

    /** In order of priority when several are on screen at once. */
    val TIPS: List<Tip> = listOf(
        Tip("today_play", "Today shows one pick, big. Play starts a calm session; “Something else” if it isn't the day."),
        Tip("today_setup", "Tell it how you're playing, and Today only picks games that fit.", "setup"),
        Tip("library_view", "Shelves, a wall of covers, cases or a map: switch how your library looks here."),
        Tip("library_filters", "Filter by how you're playing, or by what streams in the cloud."),
        Tip("game_tabs", "Swipe between Overview, Achievements, News and your goals & notes.", "gamepage"),
        Tip("session_jot", "Jot a thought mid-game: it's saved to this game's notes for next time.", "session"),
    )
    private val TIP_BY_ID = TIPS.associateBy { it.id }
    fun tip(id: String): Tip? = TIP_BY_ID[id]

    /** Never more than this many tips in a day. */
    const val TIPS_PER_DAY = 3

    /** Which tips you've seen, and how many today ([day]: the epoch day [today] counts). [off]: "No more tips". */
    data class TipBook(val seen: Set<String> = emptySet(), val day: Long = 0, val today: Int = 0, val off: Boolean = false) {
        fun shownOn(epochDay: Long): Int = if (day == epochDay) today else 0
        /** After showing [id] on [epochDay]. */
        fun after(id: String, epochDay: Long): TipBook = copy(seen = seen + id, day = epochDay, today = shownOn(epochDay) + 1)
    }

    /**
     * The tip to show now, if any: the first not-yet-seen tip among [onScreen] (in [TIPS] order). None in Low-energy
     * mode, after "No more tips", once one was shown on this visit to the screen, or once today's [TIPS_PER_DAY] are used.
     * [requested]: a tip asked for by "Try it", shown even if seen before or past today's count (not in Low-energy, not
     * after "No more tips").
     */
    fun pickTip(onScreen: Collection<String>, book: TipBook, epochDay: Long, lowEnergy: Boolean, shownThisVisit: Boolean, requested: String? = null): Tip? {
        if (lowEnergy || book.off) return null
        if (requested != null && requested in onScreen) return tip(requested)
        if (shownThisVisit || book.shownOn(epochDay) >= TIPS_PER_DAY) return null
        return TIPS.firstOrNull { it.id in onScreen && it.id !in book.seen }
    }
}
