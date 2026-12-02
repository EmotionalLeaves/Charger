package com.emotionalleaves.gamelibrary.domain

/** Sorts every game into one primary group from Steam's store tags, genres and categories. */
object Genres {
    const val ROOT_GAMES = "Games"
    const val ROOT_FREE = "Free-to-Play & Free Games"
    const val ROOT_DEMOS = "Demos, Trials & Prologues"
    const val ROOT_TOOLS = "Tools & Utilities"
    val ROOTS = listOf(ROOT_GAMES, ROOT_FREE, ROOT_DEMOS, ROOT_TOOLS)
    const val UNSORTED = "Still sorting"

    data class Group(val name: String, val color: Long, val keys: List<String>)

    val GROUPS = listOf(
        Group("Roguelikes & Roguelites", 0xFFFF6B9D, listOf("roguelike", "roguelite", "rogue-like", "rogue-lite", "action roguelike", "roguelike deckbuilder")),
        Group("Looter Shooters", 0xFFFFB020, listOf("looter shooter", "loot")),
        Group("Tactical & Military Shooters", 0xFF8FB339, listOf("tactical", "military", "realistic", "milsim", "war")),
        Group("Shooters", 0xFFFF7849, listOf("fps", "shooter", "extraction shooter", "sniper", "third-person shooter", "first-person", "arena shooter", "hero shooter", "bullet hell")),
        Group("Co-op/Heist & Party", 0xFFC084FC, listOf("heist", "party game", "party", "local co-op", "online co-op", "co-op", "social deduction")),
        Group("Factory & Automation", 0xFFF59E0B, listOf("automation", "factory", "logistics", "base building")),
        Group("City/Colony & Management", 0xFF60A5FA, listOf("city builder", "colony sim", "management", "god game", "building", "economy", "tycoon")),
        Group("Farming & Life Sims", 0xFF86EFAC, listOf("farming sim", "farming", "life sim", "cozy", "cute", "dating sim", "relaxing")),
        Group("Idle & Incremental", 0xFFFDE047, listOf("idler", "clicker", "incremental", "idle")),
        Group("Survival & Crafting", 0xFF4ADE80, listOf("survival", "crafting", "open world survival craft", "survival horror")),
        Group("Sandbox & Physics", 0xFF38BDF8, listOf("sandbox", "physics", "voxel", "destruction")),
        Group("Stealth", 0xFF94A3B8, listOf("stealth", "assassin")),
        Group("Strategy & Tower Defense", 0xFFFB923C, listOf("tower defense", "strategy", "rts", "turn-based strategy", "grand strategy", "4x", "card game", "deckbuilding", "wargame", "auto battler")),
        Group("RPGs", 0xFFA78BFA, listOf("rpg", "jrpg", "crpg", "action rpg", "party-based rpg", "souls-like", "mmorpg", "dungeon crawler")),
        Group("Story & Narrative", 0xFFF472B6, listOf("story rich", "visual novel", "narrative", "interactive fiction", "walking simulator", "choices matter", "point & click", "detective", "mystery")),
        Group("Puzzle & Platformers", 0xFF2DD4BF, listOf("puzzle", "logic", "platformer", "puzzle platformer", "2d platformer", "3d platformer", "metroidvania", "precision platformer")),
        Group("Simulation", 0xFF22D3EE, listOf("simulation", "driving", "racing", "flight", "sports", "space sim", "job simulator")),
        Group("Arcade & Casual", 0xFFFACC15, listOf("casual", "arcade", "rhythm", "match 3", "minigames", "hidden object", "beat 'em up", "fighting", "3d fighter", "2d fighter")),
        Group("Action-Adventure", 0xFFF87171, listOf("action-adventure", "adventure", "action", "hack and slash", "open world", "exploration", "horror")),
    )
    val GROUP_NAMES = GROUPS.map { it.name }

    /** Steam's own genres are few and curated, so one of them is worth about a top-3 tag. */
    private const val GENRE_WEIGHT = 1.8
    /** Broad groups would swallow the library; damping them lets a specific match win. */
    private val CATCH_ALL = mapOf("Action-Adventure" to 0.55, "Simulation" to 0.8, "Arcade & Casual" to 0.8)
    private const val TAG_DECAY = 0.78
    private const val MAX_TAGS = 12
    /** Niche tags say more than broad ones. */
    private val SPECIFIC = setOf(
        "looter shooter", "stealth", "roguelike", "roguelite", "action roguelike", "tower defense", "farming sim",
        "life sim", "colony sim", "city builder", "automation", "idler", "incremental", "heist",
        "open world survival craft", "souls-like", "visual novel", "precision platformer", "puzzle platformer",
        "extraction shooter", "assassin",
    )
    private const val SPECIFIC_BOOST = 1.5

    val COLORS: Map<String, Long> = GROUPS.associate { it.name to it.color } + mapOf(
        UNSORTED to 0xFF64748B, ROOT_GAMES to 0xFFA78BFA, ROOT_FREE to 0xFF34D399, ROOT_DEMOS to 0xFFFBBF24,
        ROOT_TOOLS to 0xFF60A5FA, "Aim Trainers" to 0xFFF87171, "Streaming & Desktop Apps" to 0xFF818CF8,
        "Utilities" to 0xFF94A3B8, "Demos & Prologues" to 0xFFFBBF24, "Test branches & servers" to 0xFF64748B,
    )

    fun color(group: String): Long = COLORS[group] ?: 0xFF94A3B8

    private val TOOL_GENRES = setOf(
        "utilities", "software training", "video production", "animation & modeling", "design & illustration",
        "audio production", "web publishing", "photo editing", "game development", "education", "accounting",
    )
    private val DEMO_RE = Regex("\\b(demo|prologue|playtest|trial|test server|public test|beta)\\b", RegexOption.IGNORE_CASE)
    private val TESTBRANCH_RE = Regex(
        "(\\bexperimental$|staging branch|public test(ing)?\\b|\\btest server|dedicated server|\\bsdk\\b|\\bbenchmark\\b|\\bsoundtrack\\b|- testing$|\\bplaytest\\b)",
        RegexOption.IGNORE_CASE,
    )
    private val AIM_RE = Regex("aim ?lab|kovaak|aimbeast|aim hero|aim trainer|3d aim", RegexOption.IGNORE_CASE)
    private val STREAM_RE = Regex("wallpaper engine|\\bobs\\b|streamlabs|voicemod|soundpad|lossless scaling|vtube", RegexOption.IGNORE_CASE)

    fun rootFor(name: String, appType: String = "", isFree: Boolean = false, genres: List<String> = emptyList(), tags: List<String> = emptyList()): String {
        val gl = genres.map { it.lowercase() }.toSet()
        val tl = tags.map { it.lowercase() }
        if (appType == "demo" || appType == "advertising" || DEMO_RE.containsMatchIn(name)) return ROOT_DEMOS
        if (TESTBRANCH_RE.containsMatchIn(name)) return ROOT_TOOLS
        if (appType in setOf("tool", "application", "software") || gl.any { it in TOOL_GENRES } || AIM_RE.containsMatchIn(name) ||
            STREAM_RE.containsMatchIn(name) || tl.take(2).any { it == "utilities" || it == "software" }
        ) return ROOT_TOOLS
        if (isFree || "free to play" in gl || "free to play" in tl) return ROOT_FREE
        return ROOT_GAMES
    }

    fun toolSubgroup(name: String, tags: List<String> = emptyList()): String {
        val tl = tags.joinToString(" ").lowercase()
        return when {
            TESTBRANCH_RE.containsMatchIn(name) -> "Test branches & servers"
            AIM_RE.containsMatchIn(name) || ("aim" in tl && "trainer" in tl) -> "Aim Trainers"
            STREAM_RE.containsMatchIn(name) || "streaming" in tl -> "Streaming & Desktop Apps"
            else -> "Utilities"
        }
    }

    fun groupFor(genres: List<String> = emptyList(), categories: List<String> = emptyList(), tags: List<String> = emptyList()): String {
        val weighted = ArrayList<Pair<String, Double>>()
        tags.take(MAX_TAGS).forEachIndexed { i, t -> weighted += t.lowercase().trim() to 3.0 * Math.pow(TAG_DECAY, i.toDouble()) }
        genres.forEach { weighted += it.lowercase() to GENRE_WEIGHT }
        categories.forEach { c ->
            val cl = c.lowercase()
            if ("co-op" in cl || ("multi-player" in cl && "pvp" !in cl)) weighted += "co-op" to 0.3
        }
        val scores = LinkedHashMap<String, Double>()
        for ((w0, weight) in weighted) {
            val word = if (w0 == "assassins") "assassin" else w0
            for (g in GROUPS) {
                val idx = g.keys.indexOf(word)
                if (idx >= 0) {
                    var bonus = 1.0 + 0.3 * (g.keys.size - idx) / g.keys.size
                    if (word in SPECIFIC) bonus *= SPECIFIC_BOOST
                    scores[g.name] = (scores[g.name] ?: 0.0) + weight * bonus
                }
            }
        }
        if (scores.isEmpty()) return UNSORTED
        for ((g, f) in CATCH_ALL) scores[g]?.let { scores[g] = it * f }
        return scores.entries.maxWith(compareBy<Map.Entry<String, Double>> { it.value }.thenBy { -GROUP_NAMES.indexOf(it.key) }).key
    }

    /** (root, group). A user override wins for the group. */
    fun classify(
        name: String, appType: String = "", isFree: Boolean = false, genres: List<String> = emptyList(),
        categories: List<String> = emptyList(), tags: List<String> = emptyList(), override: String? = null,
    ): Pair<String, String> {
        val root = rootFor(name, appType, isFree, genres, tags)
        if (!override.isNullOrEmpty()) {
            if (override in GROUP_NAMES) return (if (root == ROOT_FREE) root else ROOT_GAMES) to override
            if (override in ROOTS) return override to groupFor(genres, categories, tags)
        }
        return when (root) {
            ROOT_TOOLS -> root to toolSubgroup(name, tags)
            ROOT_DEMOS -> root to "Demos & Prologues"
            else -> root to groupFor(genres, categories, tags)
        }
    }
}
