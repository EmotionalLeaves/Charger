package com.emotionalleaves.gamelibrary.domain

import java.security.MessageDigest
import java.time.LocalDate

/**
 * Rewards that only ever go up: XP, levels, quests, trophies.
 * Nothing is taken away, no streaks, no "you missed". Every award has a unique ref so it's never counted twice.
 */
object Gamify {
    /** A 15-minute session (start + finish + check-in) is ~60 XP: the first level-up comes on day one. */
    val XP = mapOf(
        "session_start" to 20, "session_done" to 30, "mood" to 5, "played" to 10, "discovery" to 40,
        "finished" to 100, "organize" to 2, "milestone" to 25, "comeback" to 25, "lucky" to 25, "duel_win" to 30,
    )
    const val ORGANIZE_DAILY_CAP = 10
    /** Roughly one session in six gets a surprise bonus: rare enough to feel like luck. */
    const val LUCKY_CHANCE = 1.0 / 6

    val TITLES = listOf(
        1 to "Couch Rookie", 3 to "Weekend Wanderer", 5 to "Backlog Explorer", 8 to "Pixel Adventurer",
        12 to "Quest Seeker", 16 to "Genre Hopper", 20 to "Library Keeper", 25 to "Seasoned Player",
        32 to "Collection Curator", 40 to "Library Legend", 50 to "Grand Archivist",
    )

    /** Total XP needed to reach [level] (level 1 = 0). Gentle curve: 100, 230, 390, 580… */
    fun threshold(level: Int): Int {
        if (level <= 1) return 0
        val n = level - 1
        return 100 * n + 15 * n * (n - 1)
    }

    data class Level(val level: Int, val title: String, val xp: Int, val into: Int, val needed: Int) {
        val frac: Float get() = if (needed <= 0) 0f else (into.toFloat() / needed).coerceIn(0f, 1f)
    }

    fun levelFor(xp: Int): Level {
        var lvl = 1
        while (threshold(lvl + 1) <= xp) lvl++
        val base = threshold(lvl)
        val next = threshold(lvl + 1)
        val title = TITLES.lastOrNull { lvl >= it.first }?.second ?: TITLES[0].second
        return Level(lvl, title, xp, xp - base, next - base)
    }

    // ------------------------------------------------------------------ quests
    data class QuestDef(val id: String, val title: String, val hint: String, val xp: Int, val emoji: String)

    val DAILY_POOL = listOf(
        QuestDef("any_session", "Play for a few minutes", "Any session from the app counts", 40, "🎮"),
        QuestDef("mood", "Check in with a face", "Before or after a session", 15, "🙂"),
        QuestDef("cozy", "Play something cozy", "Pick the cozy mood, then play", 35, "🍵"),
        QuestDef("new", "Open a game you've never played", "Even five minutes counts", 50, "🧭"),
        QuestDef("known", "Revisit an old favourite", "Something you've played before", 35, "💜"),
        QuestDef("organize", "Sort one game", "Mark a status or how it felt", 15, "🗂️"),
        QuestDef("short5", "Try a 5-minute session", "Tiny steps are real steps", 30, "⏱️"),
        QuestDef("spin", "Spin the wheel", "Let it choose for you", 15, "🎡"),
        QuestDef("pick", "Play your pick of the day", "The big card on Today", 45, "⭐"),
        QuestDef("pack", "Open a card pack", "Packs come from playing", 20, "🃏"),
        QuestDef("draw", "Flip your daily card", "The free card on Today", 10, "🎴"),
        QuestDef("duel", "Win a card duel", "Cards tab → ⚔️ Duel", 35, "⚔️"),
        QuestDef("ach", "Earn a Steam achievement", "Any game; it's noticed when you come back", 40, "🏅"),
    )
    private val QUEST_SINCE = mapOf("duel" to LocalDate.of(2026, 12, 3), "ach" to LocalDate.of(2026, 12, 3))

    val WEEKLY_POOL = listOf(
        QuestDef("w_three_days", "Play on 3 different days", "This week, at your own pace", 120, "🌟"),
        QuestDef("w_two_genres", "Play 2 different genres", "Variety is fun", 100, "🎨"),
        QuestDef("w_discover", "Discover a new game", "Something you've never opened", 120, "🔭"),
    )

    private fun seed(vararg parts: Any): java.math.BigInteger =
        java.math.BigInteger(1, MessageDigest.getInstance("SHA-256").digest(parts.joinToString("|").toByteArray()))

    /** Three quests a day, the same all day, different tomorrow. "any_session" is always one. */
    fun dailyQuests(day: LocalDate, n: Int = 3, skip: Collection<String> = emptyList()): List<QuestDef> {
        // Quests added later only join from the day after they shipped, so today's three never change under you.
        val rest = DAILY_POOL.filter { it.id != "any_session" && it.id !in skip && day >= (QUEST_SINCE[it.id] ?: LocalDate.MIN) }
            .sortedBy { seed(day.toString(), it.id) }
        return listOf(DAILY_POOL[0]) + rest.take(n - 1)
    }

    fun weeklyQuest(day: LocalDate): QuestDef {
        val ws = day.minusDays((day.dayOfWeek.value - 1).toLong())
        return WEEKLY_POOL[seed(ws.toString()).mod(java.math.BigInteger.valueOf(WEEKLY_POOL.size.toLong())).toInt()]
    }

    data class Facts(
        var sessions: Int = 0, var shortSessions: Int = 0, var moodChecks: Int = 0, var cozySessions: Int = 0,
        var knownSessions: Int = 0, var newGames: Int = 0, var organized: Int = 0, var spins: Int = 0,
        var playDays: Int = 0, var genresPlayed: Int = 0, var pickSessions: Int = 0, var packs: Int = 0, var draws: Int = 0,
        val groups: MutableSet<String> = mutableSetOf(),
        var duelWins: Int = 0, var achUnlocks: Int = 0, var treasures: Int = 0,
    )

    fun questDone(q: QuestDef, f: Facts): Boolean = when (q.id) {
        "any_session" -> f.sessions >= 1
        "mood" -> f.moodChecks >= 1
        "cozy" -> f.cozySessions >= 1
        "new", "w_discover" -> f.newGames >= 1
        "known" -> f.knownSessions >= 1
        "organize" -> f.organized >= 1
        "short5" -> f.shortSessions >= 1
        "spin" -> f.spins >= 1
        "pick" -> f.pickSessions >= 1
        "pack" -> f.packs >= 1
        "draw" -> f.draws >= 1
        "duel" -> f.duelWins >= 1
        "ach" -> f.achUnlocks >= 1
        "w_three_days" -> f.playDays >= 3
        "w_two_genres" -> f.genresPlayed >= 2
        else -> false
    }

    fun questProgress(q: QuestDef, f: Facts): Pair<Int, Int> = when (q.id) {
        "w_three_days" -> minOf(f.playDays, 3) to 3
        "w_two_genres" -> minOf(f.genresPlayed, 2) to 2
        else -> (if (questDone(q, f)) 1 else 0) to 1
    }

    // ------------------------------------------------------------------ trophies
    data class Badge(val id: String, val name: String, val desc: String, val emoji: String, val xp: Int, val color: Long) {
        val tier: String get() = if (id.startsWith("level") || xp >= 250) "Gold" else if (xp >= 120) "Silver" else "Bronze"
    }

    val BADGES = listOf(
        Badge("first_steps", "First Steps", "Finish your first session", "👣", 50, 0xFFA78BFA),
        Badge("explorer", "Explorer", "Discover 5 games you'd never played", "🧭", 150, 0xFF22D3EE),
        Badge("cartographer", "Cartographer", "Discover 15 new games", "🗺️", 300, 0xFF38BDF8),
        Badge("finisher", "Finisher", "Mark a game as Finished", "🏁", 120, 0xFFFBBF24),
        Badge("completionist", "Completionist", "Finish 5 games", "🏆", 300, 0xFFF59E0B),
        Badge("genre_hopper", "Genre Hopper", "Play games from 5 genres", "🎨", 150, 0xFFF472B6),
        Badge("cozy_soul", "Cozy Soul", "5 cozy sessions", "🍵", 120, 0xFF86EFAC),
        Badge("heart_check", "Heart Check", "10 mood check-ins", "💗", 100, 0xFFFB7185),
        Badge("comeback", "Comeback", "Return to a game after 60+ days", "🔁", 100, 0xFFC084FC),
        Badge("tiny_steps", "Tiny Steps", "Do three 5-minute sessions", "🐾", 80, 0xFFFDE047),
        Badge("quester", "Quester", "Complete 10 quests", "📜", 150, 0xFFA3E635),
        Badge("librarian", "Librarian", "Sort 20 games", "📚", 100, 0xFF60A5FA),
        Badge("wheel", "Wheel of Fun", "Spin the wheel 10 times", "🎡", 80, 0xFFE879F9),
        Badge("level5", "Rising Star", "Reach level 5", "⭐", 0, 0xFFFACC15),
        Badge("level10", "Shining Star", "Reach level 10", "🌟", 0, 0xFFFBBF24),
        Badge("collector", "Collector", "Discover 30 new games", "💎", 500, 0xFF67E8F9),
        Badge("quest_master", "Quest Master", "Complete 40 quests", "👑", 400, 0xFFFDE047),
        Badge("level20", "Superstar", "Reach level 20", "🌠", 0, 0xFFF0ABFC),
        Badge("pack_rat", "Pack Rat", "Open 10 card packs", "🃏", 150, 0xFF818CF8),
        Badge("holo_hunter", "Holo Hunter", "Pull a Legendary card", "✨", 250, 0xFFFDE68A),
        Badge("binder", "Full Binder Page", "Collect 25 different cards", "📒", 200, 0xFF5EEAD4),
        Badge("crafter", "Crafter", "Craft a card with shards", "🔨", 80, 0xFFFCA5A5),
        Badge("set_collector", "Set Collector", "Complete a genre set", "📚", 150, 0xFF93C5FD),
        Badge("set_master", "Set Master", "Complete 5 genre sets", "🏛️", 300, 0xFFFDBA74),
        Badge("daily_drawer", "Card a Day", "Flip 7 daily draws (any days, no streak)", "🎴", 120, 0xFFD8B4FE),
        Badge("shiny", "Shiny Collection", "Own 3 foil cards", "💫", 150, 0xFFF9A8D4),
        Badge("bingo", "Bingo!", "Finish a line on your weekly Bingo card", "🎯", 80, 0xFFFB7185),
        Badge("blackout", "Blackout", "Fill a whole weekly Bingo card", "🏆", 300, 0xFFFACC15),
        Badge("duelist", "Duelist", "Win 5 card duels", "⚔️", 120, 0xFFF87171),
        Badge("champion", "Champion", "Win 25 card duels", "👑", 300, 0xFFFDE047),
        Badge("achiever", "Achiever", "Earn 10 Steam achievements while using the app", "🏅", 150, 0xFF60A5FA),
        Badge("trophy_case", "Trophy Case", "Earn 50 Steam achievements while using the app", "🗄️", 300, 0xFF818CF8),
    )
    val BADGE_BY_ID = BADGES.associateBy { it.id }

    data class Totals(
        var sessionsDone: Int = 0, var discoveries: Int = 0, var finished: Int = 0, var genresPlayed: Int = 0,
        var cozySessions: Int = 0, var moodChecks: Int = 0, var comebacks: Int = 0, var shortSessions: Int = 0,
        var quests: Int = 0, var organized: Int = 0, var spins: Int = 0, var level: Int = 1,
        var packs: Int = 0, var legendaries: Int = 0, var uniqueCards: Int = 0,
        var crafted: Int = 0, var setsDone: Int = 0, var dailyDraws: Int = 0, var foils: Int = 0,
        var bingoLines: Int = 0, var bingoFull: Int = 0, var duelWins: Int = 0, var achUnlocks: Int = 0,
    )

    fun badgeProgress(b: Badge, t: Totals): Pair<Int, Int> {
        val (have, goal) = when (b.id) {
            "first_steps" -> t.sessionsDone to 1
            "explorer" -> t.discoveries to 5
            "cartographer" -> t.discoveries to 15
            "finisher" -> t.finished to 1
            "completionist" -> t.finished to 5
            "genre_hopper" -> t.genresPlayed to 5
            "cozy_soul" -> t.cozySessions to 5
            "heart_check" -> t.moodChecks to 10
            "comeback" -> t.comebacks to 1
            "tiny_steps" -> t.shortSessions to 3
            "quester" -> t.quests to 10
            "librarian" -> t.organized to 20
            "wheel" -> t.spins to 10
            "level5" -> t.level to 5
            "level10" -> t.level to 10
            "collector" -> t.discoveries to 30
            "quest_master" -> t.quests to 40
            "level20" -> t.level to 20
            "pack_rat" -> t.packs to 10
            "holo_hunter" -> t.legendaries to 1
            "binder" -> t.uniqueCards to 25
            "crafter" -> t.crafted to 1
            "set_collector" -> t.setsDone to 1
            "set_master" -> t.setsDone to 5
            "daily_drawer" -> t.dailyDraws to 7
            "shiny" -> t.foils to 3
            "bingo" -> t.bingoLines to 1
            "blackout" -> t.bingoFull to 1
            "duelist" -> t.duelWins to 5
            "champion" -> t.duelWins to 25
            "achiever" -> t.achUnlocks to 10
            "trophy_case" -> t.achUnlocks to 50
            else -> 0 to 1
        }
        return minOf(have, goal) to goal
    }

    fun badgeEarned(b: Badge, t: Totals): Boolean = badgeProgress(b, t).let { it.first >= it.second }
}
