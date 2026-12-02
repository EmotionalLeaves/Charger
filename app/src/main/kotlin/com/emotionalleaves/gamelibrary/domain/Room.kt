package com.emotionalleaves.gamelibrary.domain

/**
 * The companion's room. Decor unlocks from things you already do (levels, trophies, Journey seasons, cards,
 * sessions, achievements), so there's nothing new to grind; once an item is yours it stays yours.
 * Items go into a few fixed slots; each slot takes one kind of thing (big furniture, wall decor, small floor
 * things, something hanging from the ceiling).
 */
object Room {
    enum class Kind { Big, Wall, Small, Top }

    enum class Slot(val id: String, val label: String, val kind: Kind) {
        Left("left", "Left side", Kind.Big),
        Right("right", "Right side", Kind.Big),
        WallLeft("wall_l", "Wall, left", Kind.Wall),
        WallRight("wall_r", "Wall, right", Kind.Wall),
        FloorLeft("floor_l", "By the window, left", Kind.Small),
        FloorRight("floor_r", "By the window, right", Kind.Small),
        Ceiling("ceiling", "Ceiling", Kind.Top),
    }

    /** What you've done so far, as far as the room cares. */
    data class Facts(
        val level: Int = 1, val trophies: Int = 0, val seasons: Int = 0, val cards: Int = 0,
        val sessions: Int = 0, val achievements: Int = 0, val finished: Int = 0, val month: Int = 1,
    )

    sealed interface Unlock {
        data object Start : Unlock
        data class Level(val n: Int) : Unlock
        data class Trophies(val n: Int) : Unlock
        data class Seasons(val n: Int) : Unlock
        data class Cards(val n: Int) : Unlock
        data class Sessions(val n: Int) : Unlock
        data class Achievements(val n: Int) : Unlock
        data class Finished(val n: Int) : Unlock
        /** Around in this month (and kept afterwards once you've had it). */
        data class Month(val m: Int) : Unlock
    }

    data class Item(val id: String, val name: String, val emoji: String, val kind: Kind, val unlock: Unlock)

    val ITEMS = listOf(
        Item("bed", "Cosy bed", "🛏️", Kind.Big, Unlock.Start),
        Item("console", "Console & TV", "🎮", Kind.Big, Unlock.Start),
        Item("beanbag", "Beanbag", "🛋️", Kind.Big, Unlock.Sessions(3)),
        Item("bookshelf", "Bookshelf", "📚", Kind.Big, Unlock.Level(7)),
        Item("arcade", "Arcade cabinet", "🕹️", Kind.Big, Unlock.Level(20)),
        Item("poster", "Game poster", "🖼️", Kind.Wall, Unlock.Start),
        Item("clock", "Wall clock", "🕰️", Kind.Wall, Unlock.Level(5)),
        Item("trophies", "Trophy shelf", "🏆", Kind.Wall, Unlock.Trophies(3)),
        Item("frame", "Achievement frame", "🏅", Kind.Wall, Unlock.Achievements(10)),
        Item("plant", "Potted plant", "🪴", Kind.Small, Unlock.Start),
        Item("lamp", "Floor lamp", "💡", Kind.Small, Unlock.Level(3)),
        Item("fishbowl", "Fish bowl", "🐠", Kind.Small, Unlock.Cards(10)),
        Item("record", "Record player", "🎶", Kind.Small, Unlock.Finished(1)),
        Item("tree", "Little tree", "🎄", Kind.Small, Unlock.Month(12)),
        Item("lights", "String lights", "✨", Kind.Top, Unlock.Level(10)),
        Item("moon", "Paper moon", "🌙", Kind.Top, Unlock.Seasons(1)),
    )
    val BY_ID = ITEMS.associateBy { it.id }

    /** (have, goal) towards an unlock. Month unlocks are 1/1 in their month and 0/1 otherwise. */
    fun progress(u: Unlock, f: Facts): Pair<Int, Int> = when (u) {
        Unlock.Start -> 1 to 1
        is Unlock.Level -> f.level to u.n
        is Unlock.Trophies -> f.trophies to u.n
        is Unlock.Seasons -> f.seasons to u.n
        is Unlock.Cards -> f.cards to u.n
        is Unlock.Sessions -> f.sessions to u.n
        is Unlock.Achievements -> f.achievements to u.n
        is Unlock.Finished -> f.finished to u.n
        is Unlock.Month -> (if (f.month == u.m) 1 else 0) to 1
    }

    fun unlocked(item: Item, f: Facts, owned: Set<String> = emptySet()): Boolean =
        item.id in owned || progress(item.unlock, f).let { it.first >= it.second }

    /** A friendly line for a locked item. */
    fun hint(item: Item): String = when (val u = item.unlock) {
        Unlock.Start -> "Comes with the room"
        is Unlock.Level -> "Unlocks at level ${u.n}"
        is Unlock.Trophies -> "Earn ${u.n} trophies"
        is Unlock.Seasons -> if (u.n == 1) "Finish a Journey season" else "Finish ${u.n} Journey seasons"
        is Unlock.Cards -> "Collect ${u.n} different cards"
        is Unlock.Sessions -> "Play ${u.n} sessions from the app"
        is Unlock.Achievements -> "Earn ${u.n} Steam achievements"
        is Unlock.Finished -> if (u.n == 1) "Finish a game" else "Finish ${u.n} games"
        is Unlock.Month -> "Visits in ${java.time.Month.of(u.m).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)}"
    }

    /** Everything you'd own right now, given what was already kept. */
    fun owned(f: Facts, kept: Set<String>): Set<String> = ITEMS.filter { unlocked(it, f, kept) }.map { it.id }.toSet()

    val DEFAULT_LAYOUT: Map<Slot, String> = mapOf(Slot.Left to "bed", Slot.Right to "console", Slot.WallLeft to "poster", Slot.FloorLeft to "plant")

    /** Saved as "slot=item" strings; "slot=" is a slot you emptied on purpose. */
    /** "slot=id"; "slot=-" = emptied on purpose; "slot=" = simply free. */
    fun encode(layout: Map<Slot, String>): List<String> = Slot.entries.map { "${it.id}=${layout[it]?.ifEmpty { "-" } ?: ""}" }

    fun decode(saved: List<String>): Map<Slot, String>? {
        if (saved.isEmpty()) return null
        return saved.mapNotNull { s ->
            val slot = Slot.entries.firstOrNull { it.id == s.substringBefore('=') } ?: return@mapNotNull null
            // "slot=-" means you emptied it on purpose: kept as "", so new things don't move in there.
            when (val v = s.substringAfter('=', "")) { "" -> return@mapNotNull null; "-" -> slot to ""; else -> slot to v }
        }.toMap()
    }

    /** What actually shows: only items you own, in a slot of their kind, each at most once. Null saved = the starter room. */
    fun resolve(saved: Map<Slot, String>?, owned: Set<String>): Map<Slot, String> {
        val used = HashSet<String>()
        return (saved ?: DEFAULT_LAYOUT).entries.sortedBy { it.key.ordinal }.mapNotNull { (slot, id) ->
            val item = BY_ID[id] ?: return@mapNotNull null
            if (item.kind != slot.kind || id !in owned || !used.add(id)) null else slot to id
        }.toMap()
    }

    /** Puts [id] in [slot] (moving it from wherever it was), or empties the slot when [id] is null. Wrong kind: unchanged. */
    fun place(layout: Map<Slot, String>, slot: Slot, id: String?): Map<Slot, String> {
        if (id == null) return layout + (slot to "")   // emptied on purpose
        val item = BY_ID[id] ?: return layout
        if (item.kind != slot.kind) return layout
        return layout.filterValues { it != id } + (slot to id)
    }

    /** New things move in by themselves when there's an empty spot for them, so the room fills up without any chores. */
    fun autoPlace(layout: Map<Slot, String>, newItems: List<String>): Map<Slot, String> {
        var out = layout
        for (id in newItems) {
            val item = BY_ID[id] ?: continue
            if (id in out.values) continue
            val free = Slot.entries.firstOrNull { it.kind == item.kind && it !in out } ?: continue
            out = out + (free to id)
        }
        return out
    }

    enum class Daypart { Morning, Day, Evening, Night }

    fun daypart(hour: Float): Daypart = when {
        hour < 5f -> Daypart.Night
        hour < 10f -> Daypart.Morning
        hour < 17f -> Daypart.Day
        hour < 20.5f -> Daypart.Evening
        else -> Daypart.Night
    }

    /** 0 by day, 1 at night, easing through dawn (5–7) and dusk (18–20.5). */
    fun darkness(hour: Float): Float = when {
        hour < 5f -> 1f
        hour < 7f -> 1f - (hour - 5f) / 2f
        hour < 18f -> 0f
        hour < 20.5f -> (hour - 18f) / 2.5f
        else -> 1f
    }

    /** Late enough that the companion goes to bed by itself. */
    fun bedtime(hour: Float): Boolean = hour >= 22.5f || hour < 6.5f

    /** Wallpapers: (name, top, bottom). */
    val WALLS = listOf(
        Triple("Lavender", 0xFF9A88CC, 0xFF7563AE),
        Triple("Mint", 0xFF86C4AE, 0xFF5F9F8B),
        Triple("Peach", 0xFFEAB295, 0xFFC98A6E),
        Triple("Butter", 0xFFE8D498, 0xFFC7AF6E),
        Triple("Rose", 0xFFDE9AB2, 0xFFB9728D),
        Triple("Midnight", 0xFF525A8E, 0xFF363C68),
    )

    /** Floors: (name, colour). */
    val FLOORS = listOf(
        "Oak" to 0xFFB58055, "Walnut" to 0xFF7D5238, "Birch" to 0xFFD8BB8F, "Slate" to 0xFF5F677C, "Moss" to 0xFF708F62,
    )
}
