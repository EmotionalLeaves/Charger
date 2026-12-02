package com.emotionalleaves.gamelibrary.domain

/**
 * How the "Cases" view puts your game boxes on shelves. Pure (no Android), so it's tested and can run anywhere.
 * Every game lands on exactly one shelf; empty shelves are left out.
 */
object CaseShelves {
    data class Shelf(val key: String, val title: String, val color: Long, val games: List<GameView>)

    /** The ways to sort the shelves, in chip order: key to label. */
    val MODES = linkedMapOf("genre" to "Genre", "status" to "Status", "recent" to "Recently played")

    private const val DAY = 86_400L

    fun shelves(games: List<GameView>, mode: String, now: Long = System.currentTimeMillis() / 1000): List<Shelf> = when (mode) {
        "status" -> byStatus(games)
        "recent" -> byRecent(games, now)
        else -> byGenre(games)
    }

    /** Most played first, then by name, so the boxes you know best sit at the front of each shelf. */
    private val MOST_PLAYED = compareBy<GameView>({ -it.playtime }, { it.name.lowercase() })

    /** One shelf per genre group, fullest first. Demos and tools get their own shelves at the very bottom. */
    fun byGenre(games: List<GameView>): List<Shelf> {
        val (extras, main) = games.partition { it.root == Genres.ROOT_DEMOS || it.root == Genres.ROOT_TOOLS }
        val shelves = main.groupBy { it.group }.entries
            .sortedWith(compareBy({ it.key == Genres.UNSORTED }, { -it.value.size }, { it.key }))
            .map { (group, list) -> Shelf("genre:$group", group, Genres.color(group), list.sortedWith(MOST_PLAYED)) }
        val tail = listOf(Genres.ROOT_DEMOS to "Demos & prologues", Genres.ROOT_TOOLS to "Tools & utilities").mapNotNull { (root, title) ->
            extras.filter { it.root == root }.takeIf { it.isNotEmpty() }?.let { Shelf("root:$root", title, 0xFF94A3B8, it.sortedWith(MOST_PLAYED)) }
        }
        return shelves + tail
    }

    /** Which status shelf a game stands on. Games you never set a status for count as playing if you played them lately. */
    fun statusOf(g: GameView): String = when {
        g.status == "Playing" || (g.status == null && g.recent > 0) -> "Playing"
        g.status == "Finished" -> "Finished"
        g.status == "Dropped" -> "Dropped"
        g.status == "Not for me" -> "Not for me"
        g.status == "Backlog" -> "Backlog"
        g.playtime > 0 -> "Started"
        else -> "Never played"
    }

    private val STATUS_SHELVES = listOf(
        Triple("Playing", "▶ Playing", 0xFF22D3EE),
        Triple("Backlog", "📌 Backlog", 0xFFA78BFA),
        Triple("Started", "🎮 Started, not finished", 0xFF60A5FA),
        Triple("Never played", "✨ Never played", 0xFF34D399),
        Triple("Finished", "🏆 Finished", 0xFFFBBF24),
        Triple("Dropped", "💤 Dropped", 0xFF94A3B8),
        Triple("Not for me", "🙅 Not for me", 0xFF64748B),
    )

    fun byStatus(games: List<GameView>): List<Shelf> {
        val by = games.groupBy { statusOf(it) }
        return STATUS_SHELVES.mapNotNull { (k, title, color) ->
            val list = by[k] ?: return@mapNotNull null
            // What you're in the middle of is sorted by when you last played it; the rest by how much.
            val sorted = if (k == "Playing" || k == "Finished") list.sortedWith(compareBy({ -it.lastPlayed }, { it.name.lowercase() })) else list.sortedWith(MOST_PLAYED)
            Shelf("status:$k", title, color, sorted)
        }
    }

    /** The recency shelf for a last-played time (unix seconds; 0 = never). */
    fun recencyOf(lastPlayed: Long, playtime: Int, now: Long): String {
        if (lastPlayed <= 0) return if (playtime > 0) "Longer ago" else "Never played"
        val age = now - lastPlayed
        return when {
            age < 7 * DAY -> "This week"
            age < 31 * DAY -> "This month"
            age < 365 * DAY -> "This year"
            else -> "Longer ago"
        }
    }

    private val RECENT_SHELVES = listOf(
        Triple("This week", "🔥 This week", 0xFFF472B6),
        Triple("This month", "🗓️ This month", 0xFFA78BFA),
        Triple("This year", "📅 This year", 0xFF60A5FA),
        Triple("Longer ago", "🕰️ Longer ago", 0xFF94A3B8),
        Triple("Never played", "✨ Never played", 0xFF34D399),
    )

    fun byRecent(games: List<GameView>, now: Long): List<Shelf> {
        val by = games.groupBy { recencyOf(it.lastPlayed, it.playtime, now) }
        return RECENT_SHELVES.mapNotNull { (k, title, color) ->
            val list = by[k] ?: return@mapNotNull null
            val sorted = if (k == "Never played") list.sortedBy { it.name.lowercase() } else list.sortedWith(compareBy({ -it.lastPlayed }, { -it.playtime }, { it.name.lowercase() }))
            Shelf("recent:$k", title, color, sorted)
        }
    }
}
