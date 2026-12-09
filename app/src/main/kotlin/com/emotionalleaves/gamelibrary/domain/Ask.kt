package com.emotionalleaves.gamelibrary.domain

/**
 * 💬 Ask: say what you're in the mood for, in your own words, and get one game (plus two alternates).
 *
 * Everything here is offline and pure: [parse] turns "something cozy for 30 minutes on the sofa, not horror" into a
 * [Query] (time, energy, setup, novelty, genres you want and don't, games it should feel like); [chips] explains the
 * query back as small removable pieces; [answer] ranks the library for it, reusing the app's own ideas of cozy and
 * short ([Logic]), play setups ([Setup]), game lengths and how you usually feel after a game, and says in one line why
 * the pick fits ([why]). The same query on the same day gives the same answer; "Another" ([answer]'s turn) walks
 * through the best few without showing the same game twice in a row.
 */
object Ask {
    enum class Energy { GENTLE, CHILL, HYPE, FOCUSED }
    enum class Novelty { NEW, CONTINUE, FINISH, KNOWN, REVISIT }

    /** A genre or kind of game you can ask for (or not): the words that mean it, and the store tags and groups that are it. */
    class Topic(
        val id: String, val label: String, words: String, val tags: Set<String>, val groups: Map<String, Double> = emptyMap(),
        val roots: Set<String> = emptySet(), val notLabel: String = "not $label", val say: String = label,
    ) {
        val regex = Regex("\\b(?:$words)\\b")
    }

    val TOPICS: List<Topic> = listOf(
        // Order matters where words overlap: horror before survival ("survival horror"), cards before the Steam Deck.
        Topic("horror", "horror", "survival horror|horror|horrors|scary|spooky|creepy|terrifying|frightening|jump ?scares?|scares",
            setOf("Horror", "Psychological Horror", "Survival Horror", "Gore", "Lovecraftian", "Cosmic Horror"), say = "spooky"),
        Topic("shooter", "shooter", "shooters?|shooting|shoot em ups?|shmups?|fps|fpses|first person shooters?|guns?|gunplay|battle royales?",
            setOf("FPS", "Shooter", "Third-Person Shooter", "Looter Shooter", "Arena Shooter", "Hero Shooter", "Extraction Shooter", "Shoot 'Em Up",
                "Bullet Hell", "Battle Royale", "Twin Stick Shooter", "Tactical"),
            mapOf("Shooters" to 2.0, "Looter Shooters" to 2.0, "Tactical & Military Shooters" to 2.0), notLabel = "no shooters", say = "a shooter"),
        Topic("rpg", "RPG", "rpgs?|role playing|roleplaying|jrpgs?|crpgs?|arpgs?|action rpgs?|loot|looter",
            setOf("RPG", "Action RPG", "JRPG", "CRPG", "Party-Based RPG", "Dungeon Crawler", "MMORPG", "Loot", "Looter Shooter"),
            mapOf("RPGs" to 2.0, "Looter Shooters" to 1.0), notLabel = "no RPGs", say = "an RPG"),
        Topic("metroidvania", "metroidvania", "metroidvanias?|metroid|castlevania|search action", setOf("Metroidvania"), say = "a metroidvania"),
        Topic("farming", "farming", "farming|farm|farms|life sims?|life simulation|crops|harvest|harvesting",
            setOf("Farming Sim", "Life Sim", "Farming", "Agriculture"), mapOf("Farming & Life Sims" to 2.0)),
        Topic("cards", "cards", "cards?|card games?|deck ?build(?:er|ers|ing)?|deckbuilders?|deckbuilding|ccg|tcg|poker|solitaire",
            setOf("Card Game", "Deckbuilding", "Roguelike Deckbuilder", "Card Battler", "Trading Card Game", "Solitaire", "Poker"),
            notLabel = "no cards", say = "a card game"),
        Topic("puzzle", "puzzle", "puzzles?|puzzler|puzzlers|puzzle games?|logic|brain ?teasers?",
            setOf("Puzzle", "Puzzle Platformer", "Logic", "Hidden Object", "Match 3"), mapOf("Puzzle & Platformers" to 1.0),
            notLabel = "no puzzles", say = "a puzzle game"),
        Topic("platformer", "platformer", "platformers?|platforming|jump and run",
            setOf("Platformer", "2D Platformer", "3D Platformer", "Precision Platformer", "Puzzle Platformer"), mapOf("Puzzle & Platformers" to 1.0),
            notLabel = "no platformers", say = "a platformer"),
        Topic("story", "story", "story|stories|story rich|story driven|narrative|narrative driven|plot|visual novels?|choices matter|cinematic|walking sims?|walking simulators?|interactive fiction|lore",
            setOf("Story Rich", "Narrative", "Visual Novel", "Choices Matter", "Interactive Fiction", "Walking Simulator", "Multiple Endings",
                "Choose Your Own Adventure", "Cinematic", "Great Writing"), mapOf("Story & Narrative" to 2.0), say = "a good story"),
        Topic("roguelike", "roguelike", "rogue ?likes?|rogue ?lites?|roguelikes?|roguelites?|permadeath|one more run|bullet heaven|survivors like",
            setOf("Roguelike", "Roguelite", "Action Roguelike", "Roguelike Deckbuilder", "Traditional Roguelike", "Bullet Heaven", "Permadeath"),
            mapOf("Roguelikes & Roguelites" to 2.0), notLabel = "no roguelikes", say = "a roguelike"),
        Topic("strategy", "strategy", "strategy|rts|4x|tactics|tactical|turn based|grand strategy|wargames?|tower defen[cs]e|auto ?battlers?",
            setOf("Strategy", "RTS", "Turn-Based Strategy", "Grand Strategy", "4X", "Turn-Based Tactics", "Tactical", "Tower Defense", "Wargame",
                "Real Time Tactics", "Auto Battler", "Turn-Based Combat"), mapOf("Strategy & Tower Defense" to 2.0), say = "strategy"),
        Topic("racing", "racing", "racing|racer|racers|race|races|driving|drive|cars?|karts?|karting|rally|motorsports?|f1",
            setOf("Racing", "Driving", "Automobile Sim", "Offroad", "Motorbike"), notLabel = "no racing", say = "racing"),
        Topic("sports", "sports", "sports?|football|soccer|basketball|golf|tennis|hockey|baseball|skate|skateboarding|skating|fifa|nba|cycling|bowling|boxing|wrestling",
            setOf("Sports", "Football (Soccer)", "Football (American)", "Basketball", "Golf", "Tennis", "Hockey", "Baseball", "Skateboarding", "Skating",
                "Bowling", "Boxing", "Wrestling", "Cycling", "Mini Golf"), notLabel = "no sports", say = "sports"),
        Topic("survival", "survival", "survival|survive|surviving|crafting|craft|open world survival",
            setOf("Survival", "Crafting", "Open World Survival Craft"), mapOf("Survival & Crafting" to 2.0), say = "survival"),
        Topic("building", "building", "city builders?|city building|building|builder|builders|management|manage|managing|colony|colony sims?|tycoon|factory|factories|automation|logistics|base building",
            setOf("City Builder", "Colony Sim", "Automation", "Management", "Base Building", "Building", "Resource Management", "Economy"),
            mapOf("City/Colony & Management" to 2.0, "Factory & Automation" to 2.0), say = "building"),
        Topic("openworld", "open world", "open world|open worlds|exploration|explore|exploring|wander|wandering",
            setOf("Open World", "Exploration"), say = "a world to explore"),
        Topic("challenge", "hard", "hard|difficult|challenging|challenge|souls ?likes?|soulslike|punishing|brutal|tough|git gud",
            setOf("Souls-like", "Difficult", "Precision Platformer", "Bullet Hell"), notLabel = "nothing hard", say = "a real challenge"),
        Topic("fighting", "fighting", "fighting|fighter|fighters|fighting games?|beat em ups?|beat them up|brawlers?|street fighter|tekken",
            setOf("Fighting", "2D Fighter", "3D Fighter", "Beat 'em up", "Martial Arts"), notLabel = "no fighting", say = "a fighting game"),
        Topic("stealth", "stealth", "stealth|stealthy|sneaky|sneak|sneaking|assassins?", setOf("Stealth", "Assassin"), mapOf("Stealth" to 2.0)),
        Topic("sandbox", "sandbox", "sandbox|sandboxes|physics|creative mode|voxel", setOf("Sandbox", "Physics", "Voxel", "Destruction"),
            mapOf("Sandbox & Physics" to 2.0), say = "a sandbox"),
        Topic("music", "music", "rhythm|music|musical|dance|dancing", setOf("Rhythm", "Music", "Music-Based Procedural Generation"), say = "rhythm"),
        Topic("idle", "idle", "idle|idler|clicker|clickers|incremental|afk", setOf("Idler", "Clicker", "Incremental"), mapOf("Idle & Incremental" to 2.0),
            say = "an idle game"),
        Topic("scifi", "sci-fi", "space|sci ?fi|scifi|science fiction|spaceships?|aliens?|cyberpunk|futuristic|robots?|mechs?",
            setOf("Space", "Sci-fi", "Space Sim", "Cyberpunk", "Futuristic", "Aliens", "Robots", "Mechs"), say = "sci-fi"),
        Topic("fantasy", "fantasy", "fantasy|magic|magical|dragons?|medieval|wizards?|witches|elves|swords and sorcery",
            setOf("Fantasy", "Dark Fantasy", "Magic", "Medieval", "Dragons"), say = "fantasy"),
        Topic("anime", "anime", "anime|manga|waifus?", setOf("Anime"), notLabel = "no anime"),
        Topic("funny", "funny", "funny|comedy|silly|hilarious|laugh|laughs|goofy|dumb fun", setOf("Comedy", "Funny", "Memes", "Parody", "Dark Humor"),
            say = "silly fun"),
        Topic("mystery", "mystery", "mystery|mysteries|detective|detectives|investigation|investigating|whodunit|clues",
            setOf("Mystery", "Detective", "Investigation", "Crime"), say = "a mystery"),
        Topic("party", "party", "party|party games?|social deduction|games night|game night", setOf("Party Game", "Party", "Social Deduction"),
            mapOf("Co-op/Heist & Party" to 1.5), say = "a party game"),
        Topic("mmo", "MMO", "mmos?|mmorpgs?|online worlds?", setOf("MMORPG", "Massively Multiplayer"), notLabel = "no MMOs", say = "an MMO"),
        Topic("flight", "flying", "flight|flying|fly|planes?|pilot|piloting", setOf("Flight", "Space Sim"), say = "flying"),
        Topic("war", "war", "war|wars|military|ww2|wwii|world war|soldiers?", setOf("War", "Military", "World War II", "World War I"), say = "war"),
        Topic("zombies", "zombies", "zombies?|undead", setOf("Zombies"), notLabel = "no zombies", say = "zombies"),
        Topic("retro", "retro", "retro|pixel|pixel art|8 bit|16 bit|old school|oldschool", setOf("Pixel Graphics", "Retro", "Old School", "1990's", "1980's"),
            say = "retro"),
        Topic("action", "action", "action|combat|hack and slash|hack n slash|slashing", setOf("Action", "Hack and Slash", "Action-Adventure", "Character Action Game", "Beat 'em up"),
            mapOf("Action-Adventure" to 1.0), say = "action"),
        Topic("adventure", "adventure", "adventure|adventures|quests?|point and click|point n click", setOf("Adventure", "Action-Adventure", "Point & Click", "Exploration"),
            mapOf("Action-Adventure" to 1.0, "Story & Narrative" to 0.5), say = "an adventure"),
        Topic("sim", "sim", "sim|sims|simulation|simulations|simulator|simulators",
            setOf("Simulation", "Life Sim", "Driving", "Flight", "Space Sim", "Job Simulator", "Immersive Sim", "Farming Sim", "Automobile Sim"),
            mapOf("Simulation" to 2.0), say = "a sim"),
        Topic("free", "free to play", "free to play|f2p|free games?", setOf("Free to Play"), roots = setOf(Genres.ROOT_FREE), say = "free to play"),
    )
    private val TOPIC_BY_ID = TOPICS.associateBy { it.id }
    fun topic(id: String): Topic? = TOPIC_BY_ID[id]

    /** Famous games you might not own, as the store tags they stand for ("like Minecraft"). */
    private val FAMOUS: Map<String, Pair<String, List<String>>> = mapOf(
        "minecraft" to ("Minecraft" to listOf("Sandbox", "Survival", "Crafting", "Open World", "Building", "Voxel")),
        "zelda" to ("Zelda" to listOf("Open World", "Adventure", "Exploration", "Action-Adventure", "Puzzle", "Fantasy")),
        "breath of the wild" to ("Breath of the Wild" to listOf("Open World", "Adventure", "Exploration", "Action-Adventure", "Fantasy")),
        "animal crossing" to ("Animal Crossing" to listOf("Life Sim", "Cozy", "Relaxing", "Cute", "Wholesome", "Building")),
        "pokemon" to ("Pokémon" to listOf("Creature Collector", "RPG", "JRPG", "Turn-Based Combat", "Cute", "Adventure")),
        "mario" to ("Mario" to listOf("Platformer", "3D Platformer", "2D Platformer", "Family Friendly", "Colorful")),
        "mario kart" to ("Mario Kart" to listOf("Racing", "Party Game", "Local Multiplayer", "Arcade", "Family Friendly")),
        "fortnite" to ("Fortnite" to listOf("Battle Royale", "Shooter", "Third-Person Shooter", "Building", "PvP")),
        "call of duty" to ("Call of Duty" to listOf("FPS", "Shooter", "Military", "Action", "War")),
        "the sims" to ("The Sims" to listOf("Life Sim", "Simulation", "Building", "Sandbox", "Funny")),
        "tetris" to ("Tetris" to listOf("Puzzle", "Arcade", "Casual", "Score Attack")),
        "skyrim" to ("Skyrim" to listOf("Open World", "RPG", "Fantasy", "Exploration", "Action RPG")),
        "dark souls" to ("Dark Souls" to listOf("Souls-like", "Dark Fantasy", "Difficult", "Action RPG", "RPG")),
        "league of legends" to ("League of Legends" to listOf("MOBA", "PvP", "Strategy", "Competitive", "Multiplayer")),
        "among us" to ("Among Us" to listOf("Social Deduction", "Party Game", "Multiplayer", "Funny")),
    )

    // ------------------------------------------------------------------ the query
    /** A named game the answer should feel like: an owned game ([appid] > 0) or a famous one (its [tags]). */
    data class Like(val appid: Int, val name: String, val tags: List<String> = emptyList())

    data class Query(
        val minutes: Int? = null,
        val energy: Energy? = null,
        val cozy: Boolean = false,
        /** [Setup.SOFA], [Setup.PHONE] or [Setup.TOGETHER]; null: anywhere. */
        val setup: String? = null,
        /** Who you're playing with ("Sam", "a friend"), when said. */
        val who: String? = null,
        val novelty: Novelty? = null,
        val want: List<String> = emptyList(),
        val avoid: List<String> = emptyList(),
        val like: List<Like> = emptyList(),
    ) {
        val isEmpty: Boolean get() = this == Query()
        /** The same query always gives the same key (for "the same answer all day"). */
        val key: String get() = listOf(minutes, energy, cozy, setup, novelty, want.sorted(), avoid.sorted(), like.map { it.appid to it.name }).joinToString("|")
    }

    /** The owned games, by every way you might say their name; built once per library (off the main thread). */
    class Names(games: List<GameView>) {
        internal val entries: List<Pair<String, GameView>>
        init {
            val out = ArrayList<Pair<String, GameView>>(games.size * 3)
            for (g in games) {
                if (g.root == Genres.ROOT_TOOLS || g.root == Genres.ROOT_DEMOS) continue
                val vs = LinkedHashSet<String>()
                fun add(s: String) { val n = norm(s).replace("|", " ").replace(SPACES, " ").trim(); if (n.length >= 3) { vs += n; if (n.startsWith("the ") && n.length > 7) vs += n.removePrefix("the ") } }
                add(g.name)
                g.name.split(':', '–', '—').firstOrNull()?.let(::add)
                g.name.split(" - ").firstOrNull()?.let(::add)
                vs.toList().forEach { v -> TRAILING_NUMBER.find(v)?.let { m -> add(v.substring(0, m.range.first)) } }
                vs.forEach { out += it to g }
            }
            // Longest first: "hades ii" wins over "hades" when both fit.
            entries = out.sortedByDescending { it.first.length }
        }

        /** The owned game [text] starts with (its name, or the start of its name), if any. */
        fun find(text: String): Pair<String, GameView>? {
            val t = text.trim()
            val exact = entries.filter { (v, _) -> t == v || t.startsWith("$v ") }
            if (exact.isNotEmpty()) { val len = exact.first().first.length; return exact.filter { it.first.length == len }.maxBy { it.second.playtime } }
            // The start of a longer name ("like the witcher" → The Witcher 3): only for a phrase long enough to mean it.
            val words = t.split(' ').filter { it.isNotEmpty() }
            for (k in minOf(4, words.size) downTo 1) {
                val phrase = words.take(k).joinToString(" ")
                if (phrase.length < 5) continue
                val hits = entries.filter { (v, _) -> v.startsWith("$phrase ") }
                if (hits.isNotEmpty()) return phrase to hits.maxBy { it.second.playtime }.second
            }
            return null
        }
    }
    private val TRAILING_NUMBER = Regex(" (?:ii|iii|iv|v|vi|2|3|4|5|6|7)$")

    private val DECIMAL = Regex("(\\d)\\.(\\d)")
    private val BREAKING = Regex("[,.;:!?()\\[\\]\"/]+")
    private val OTHER = Regex("[^a-z0-9|\\u0001 ]+")
    private val SPACES = Regex(" +")

    /** Lower case, apostrophes dropped ("haven't" → "havent"), hyphens as spaces, punctuation as a "|" clause break. */
    internal fun norm(s: String): String = s.lowercase().replace("™", "").replace("®", "").replace("’", "").replace("'", "")
        .replace(DECIMAL, "$1\u0001$2").replace(BREAKING, " | ").replace(OTHER, " ").replace('\u0001', '.').replace(SPACES, " ").trim()

    private val NEGATORS = setOf("not", "no", "nothing", "without", "avoid", "hate", "dont", "never", "skip", "except", "less", "nor", "isnt", "arent", "none", "zero", "stop", "nope")
    /** Small words a "not" reaches across ("don't want anything too scary"); any other word ends its reach. */
    private val FILLER = setOf("want", "wanna", "to", "play", "playing", "a", "an", "any", "anything", "something", "too", "that", "very", "really", "more",
        "much", "of", "the", "some", "games", "game", "kind", "sort", "stuff", "so", "at", "all", "im", "i", "am", "feel", "in", "mood", "for", "super",
        "overly", "remotely", "with", "me", "do", "please", "thing", "things", "one", "ones", "today", "tonight", "now", "right", "either", "even")

    /** Whether the words just before [at] say "not" (reaching only across small words, never past another idea). */
    private fun negated(text: String, at: Int): Boolean {
        val before = text.substring(0, at).trim().split(' ').filter { it.isNotEmpty() }.takeLast(6).reversed()
        for ((i, w) in before.withIndex()) {
            if (w == "but" && before.getOrNull(i + 1) in setOf("anything", "everything", "all")) return true
            if (w in NEGATORS) return true
            if (w !in FILLER) return false
        }
        return false
    }

    private class Builder(val text: String, val raw: String) {
        /** What's still unread: each matched phrase is blanked out so a shorter rule can't read it again. */
        val rest = StringBuilder(text)
        var q = Query()
        /** Set inside a rule to use up only part of its match (or, empty, none of it). */
        var only: IntRange? = null
        /** Every match of [re] still unread, in order: [f] gets each with whether it was said with a "not". */
        fun each(re: Regex, f: (MatchResult, Boolean) -> Unit) {
            for (m in re.findAll(rest.toString()).toList()) {
                only = null
                f(m, negated(text, m.range.first))
                for (i in (only ?: m.range)) if (i in rest.indices) rest.setCharAt(i, ' ')
            }
        }
        fun rule(pattern: String, f: (MatchResult, Boolean) -> Unit) = each(Regex("\\b(?:$pattern)\\b"), f)
    }

    /** Words after "like" that aren't a game ("I'd like something cozy", "feel like playing"). */
    private val NOT_A_GAME = setOf("something", "anything", "to", "it", "that", "this", "playing", "play", "i", "me", "games", "game", "more", "those",
        "these", "one", "some", "a", "an", "usual", "always", "normal", "before", "last", "yesterday", "what", "how", "when", "you", "maybe")

    private val WORD_NUMBERS = mapOf(
        "a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "ten" to 10, "fifteen" to 15,
        "twenty" to 20, "twenty five" to 25, "thirty" to 30, "forty" to 40, "forty five" to 45, "fifty" to 50, "sixty" to 60, "ninety" to 90,
        "couple" to 2, "couple of" to 2, "few" to 3,
    )
    private const val MIN = "minutes?|mins?|m"
    private const val HOUR = "hours?|hrs?|h"
    private val CAPITAL_WITH = Regex("\\bwith (?:my )?([A-Z][a-z]{1,15})\\b")
    private val NOT_NAMES = setOf("A", "An", "The", "My", "Some", "No", "Less", "More", "Friends", "Friend", "Controller", "Gamepad", "Keyboard", "Mouse",
        "Sound", "Music", "It", "Me", "Steam", "Low", "Lots", "Plenty", "Something", "Anything", "Nothing", "Co", "Coop", "Others", "Someone")

    /** Reads what you typed or said into a [Query]. [names]: your library's names, for "like Hades". */
    fun parse(input: String, names: Names? = null): Query {
        val text = norm(input)
        val b = Builder(" $text ", input)
        if (text.isBlank()) return Query()

        // Games it should feel like: "like Hades", "similar to Stardew", "something like Minecraft".
        b.each(Regex("\\b(?:similar to|kind of like|sort of like|in the vein of|reminds me of|same vibe as|vibes? of|along the lines of|such as|like)\\s+([a-z0-9 .]+)")) { m, neg ->
            b.only = IntRange.EMPTY
            val group = m.groupValues[1]
            val after = group.trim().removePrefix("a ").removePrefix("an ").trim()
            if (after.substringBefore(' ') in NOT_A_GAME) return@each
            val owned = names?.find(after)
            val famous = FAMOUS.keys.sortedByDescending { it.length }.firstOrNull { after == it || after.startsWith("$it ") }
            val used = when {
                owned != null && (famous == null || owned.first.length >= famous.length) -> {
                    if (!neg) b.q = b.q.copy(like = (b.q.like + Like(owned.second.appid, owned.second.name)).distinctBy { it.appid })
                    owned.first.length
                }
                famous != null -> {
                    if (!neg) FAMOUS.getValue(famous).let { (n, t) -> b.q = b.q.copy(like = (b.q.like + Like(0, n, t)).distinctBy { it.name }) }
                    famous.length
                }
                else -> return@each   // not a game: the words are left for the rules below
            }
            // Only "like" and the game's name are used up (the rest of the sentence still counts).
            b.only = m.range.first until (m.groups[1]!!.range.first + group.indexOf(after) + used)
        }
        b.each(Regex("\\b([a-z0-9][a-z0-9 ]{2,40}?) like\\b")) { m, _ ->
            // "hades-like": the game's name just before "like".
            b.only = IntRange.EMPTY
            val words = m.groupValues[1].trim().split(' ').filter { it.isNotEmpty() }
            for (k in minOf(5, words.size) downTo 1) {
                val phrase = words.takeLast(k).joinToString(" ")
                val g = names?.entries?.firstOrNull { it.first == phrase }?.second ?: continue
                b.q = b.q.copy(like = (b.q.like + Like(g.appid, g.name)).distinctBy { it.appid })
                b.only = (m.range.last + 1 - " like".length - phrase.length)..m.range.last
                return@each
            }
        }

        // Time.
        fun time(min: Int) { if (b.q.minutes == null) b.q = b.q.copy(minutes = min.coerceIn(5, 600)) }
        b.rule("(\\d+) (?:to |or )?(\\d+) ?(?:$MIN)") { m, _ -> time(m.groupValues[2].toInt()) }
        b.rule("(\\d+(?:\\.\\d+)?) ?(?:$HOUR)") { m, _ -> time((m.groupValues[1].toDouble() * 60).toInt()) }
        b.rule("(\\d+) ?(?:$MIN)") { m, _ -> time(m.groupValues[1].toInt()) }
        b.rule("(?:an?|one) hour and an? half|an? hour and half|hour and a half|90 ?min") { _, _ -> time(90) }
        b.rule("half an? hour|half hour|half hr") { _, _ -> time(30) }
        b.rule("(?:a )?quarter of an hour|quarter hour") { _, _ -> time(15) }
        b.rule("(an?|one|two|three|four|five|six|couple of|couple|few) (?:$HOUR)") { m, _ -> time(60 * (WORD_NUMBERS[m.groupValues[1]] ?: 1)) }
        b.rule("(five|ten|fifteen|twenty five|twenty|thirty|forty five|forty|fifty|sixty|ninety) (?:$MIN)") { m, _ -> time(WORD_NUMBERS.getValue(m.groupValues[1])) }
        b.rule("(?:a )?(?:few|couple of|couple) (?:$MIN)") { _, _ -> time(15) }
        b.rule("all (?:evening|night|day|afternoon|weekend)|whole (?:evening|night|day|afternoon)|long sessions?|marathon|binge|hours to kill|lots of time|plenty of time|loads of time|no rush|sink (?:my teeth )?into|lose myself|something long|a long one|long game|big game|epic") { _, neg ->
            time(if (neg) 30 else 180)
        }
        b.rule("not (?:too |that |very )?long|nothing (?:too |that )?long|not much time|dont have (?:long|much time)|limited time|no time|quick|quickly|quickie|short|shortish|brief|bite sized|lunch break|coffee break|before (?:bed|work|dinner|school)") { _, _ -> time(20) }

        // Who you're with (before the sofa: "couch co-op" is co-op, not just the couch).
        fun together(who: String? = null) { b.q = b.q.copy(setup = Setup.TOGETHER, who = b.q.who ?: who) }
        b.rule("with (my |a |some |the )?(friends?|mates?|buddy|buddies|pals?|partner|boyfriend|girlfriend|bf|gf|wife|husband|kids?|son|daughter|brother|sister|siblings?|family|roommates?|flatmates?|someone|somebody|people|others|boys|girls|dad|mum|mom)") { m, neg ->
            if (!neg) together(((m.groupValues[1].trim().takeIf { it.isNotEmpty() }?.let { "$it " } ?: "") + m.groupValues[2]))
        }
        CAPITAL_WITH.findAll(b.raw).map { it.groupValues[1] }.firstOrNull { it !in NOT_NAMES }?.let { name ->
            b.rule("with (?:my )?${Regex.escape(name.lowercase())}") { _, neg -> if (!neg) together(name) }
        }
        b.rule("couch co ?op|split ?screen|local co ?op|local multiplayer|co ?op|cooperative|together|multiplayer|multi player|2 player|two player|2p") { _, neg -> if (!neg) together() }
        b.rule("solo|alone|single ?player|by myself|on my own") { _, _ -> }

        // Energy and mood. The tired-brain phrases first ("low energy" isn't "energy"; "don't want to think" isn't "think").
        fun energy(e: Energy, neg: Boolean) { if (!neg && b.q.energy == null) b.q = b.q.copy(energy = e) }
        b.rule("comfort (?:games?|food)") { _, _ -> b.q = b.q.copy(novelty = b.q.novelty ?: Novelty.KNOWN, energy = b.q.energy ?: Energy.GENTLE) }
        b.rule("low energy|no energy|not much energy|little energy|brain dead|braindead|brain fried|cant think|dont want to think|cant be bothered|feeling (?:down|low|meh|rough|blue)|(?:a bit|bit|so|im|i am|kinda|kind of|pretty) (?:down|low|meh|blue)|bad day|rough day|long day|hard day|tough day|worn out|burnt out|burned out|burnout|switch off|zone out|wind down|winding down|unwind") { _, neg -> energy(Energy.GENTLE, neg) }
        b.rule("chill|chilled|chilling|chillax|relax|relaxing|relaxed|calm|calming|peaceful|laid back|low key|lowkey|mellow|soothing|zen|quiet") { _, neg -> energy(Energy.CHILL, neg) }
        b.rule("cozy|cosy|comfy|wholesome|cute|warm|snug|hygge|heartwarming|feel ?good") { _, neg -> if (!neg) b.q = b.q.copy(cozy = true) }
        b.rule("tired|exhausted|sleepy|knackered|drained|wiped|sad|depressed|lonely|stressed|anxious|overwhelmed|sick|ill|poorly|headache|migraine|lazy|gentle|soft|easy|easygoing|simple|mindless|comfort|comforting|sleepy|cranky|grumpy") { _, neg -> energy(Energy.GENTLE, neg) }
        b.rule("hype|hyped|pumped|energetic|full of energy|lots of energy|energy|intense|adrenaline|exciting|excited|fast paced|fast|frantic|chaotic|chaos|crazy|wild|explosive|sweaty|competitive|action packed|blow off steam|let off steam|angry|frustrated|rage|thrilling") { _, neg -> energy(Energy.HYPE, neg) }
        b.rule("focused|focus|thinky|something to think about|make me think|brainy|thoughtful|deep|sharp|clever|smart|use my brain|concentrate|big brain") { _, neg -> energy(Energy.FOCUSED, neg) }

        // Genres and kinds of game: wanted, or (with a "not") avoided.
        for (t in TOPICS) b.each(t.regex) { _, neg ->
            b.q = if (neg) b.q.copy(avoid = (b.q.avoid + t.id).distinct(), want = b.q.want - t.id)
                else if (t.id in b.q.avoid) b.q else b.q.copy(want = (b.q.want + t.id).distinct())
        }

        // New, old, unfinished.
        fun novelty(n: Novelty) { if (b.q.novelty == null) b.q = b.q.copy(novelty = n) }
        b.rule("(?:havent|have not|not|never) (?:played|touched|tried|opened|launched) (?:it |them |that |in )?(?:in |for )(?:a while|ages|a long time|months|weeks|a bit|forever|years|so long)|been a while|revisit|rediscover|dusty|forgotten|neglected|go back to|return to") { _, _ -> novelty(Novelty.REVISIT) }
        b.rule("(?:havent|have not|never|not) (?:played|touched|tried|started|opened|launched)(?: yet)?|untouched|unplayed|not played yet|never tried|try something|something different|from (?:my )?backlog|backlog|unstarted|first time|new|fresh|discover|surprise me") { _, neg ->
            novelty(if (neg) Novelty.KNOWN else Novelty.NEW)
        }
        b.rule("continue|keep going|keep playing|carry on|resume|pick up where|pick (?:it )?back up|back into|currently playing|current|in the middle of|my save|where i left off|was playing|been playing") { _, neg -> if (!neg) novelty(Novelty.CONTINUE) }
        b.rule("finish|finishing|finally beat|beat (?:it|the game|a game|something)|complete|completing|wrap up|close to (?:done|the end|finishing)|nearly (?:done|finished)|almost (?:done|finished)|roll (?:the )?credits") { _, neg -> if (!neg) novelty(Novelty.FINISH) }
        b.rule("something i know|i know well|familiar|old favou?rites?|favou?rites?|replay|play again|classic|i love|known|reliable|my go ?to|go ?to game|tried and true") { _, neg -> novelty(if (neg) Novelty.NEW else Novelty.KNOWN) }

        // Where you're sitting.
        b.rule("sofa|couch|controller|gamepad|joypad|joystick|pad|tv|big screen|bed|steam deck|deck|handheld|lying down|lie down") { _, neg -> if (!neg && b.q.setup == null) b.q = b.q.copy(setup = Setup.SOFA) }
        b.rule("phone|mobile|on the go|steam link|touch ?screen|touch|tablet|on the bus|on the train|commute|commuting") { _, neg -> if (!neg && b.q.setup == null) b.q = b.q.copy(setup = Setup.PHONE) }
        return b.q
    }

    // ------------------------------------------------------------------ explaining it back
    /** One removable piece of the query, as shown ("⏱ 30 min"). [id] is what [without] takes away. */
    data class Chip(val id: String, val label: String)

    fun timeLabel(min: Int): String = when {
        min >= 180 -> "all evening"
        min >= 60 -> if (min % 60 == 0) "${min / 60} h" else "%.1f h".format(java.util.Locale.ROOT, min / 60.0)
        else -> "$min min"
    }

    fun chips(q: Query): List<Chip> = buildList {
        q.minutes?.let { add(Chip("time", "⏱ ${timeLabel(it)}")) }
        when (q.setup) {
            Setup.SOFA -> add(Chip("setup", "🛋 sofa"))
            Setup.PHONE -> add(Chip("setup", "📱 phone"))
            Setup.TOGETHER -> add(Chip("setup", if (q.who != null) "👥 with ${q.who}" else "👥 together"))
        }
        q.energy?.let { add(Chip("energy", when (it) { Energy.GENTLE -> "🌙 gentle"; Energy.CHILL -> "🍃 chill"; Energy.HYPE -> "⚡ high energy"; Energy.FOCUSED -> "🧠 focused" })) }
        if (q.cozy) add(Chip("cozy", "☕ cozy"))   // an emoji like its neighbours (time, place, energy all have one)
        q.novelty?.let { add(Chip("novelty", when (it) {
            Novelty.NEW -> "✨ new to you"; Novelty.CONTINUE -> "↩ keep going"; Novelty.FINISH -> "🏁 one to finish"
            Novelty.KNOWN -> "💛 an old friend"; Novelty.REVISIT -> "🔁 not played in a while"
        })) }
        q.want.forEach { id -> topic(id)?.let { add(Chip("want:$id", it.label)) } }
        q.like.forEach { add(Chip("like:${it.appid}:${it.name}", "like ${it.name}")) }
        q.avoid.forEach { id -> topic(id)?.let { add(Chip("avoid:$id", it.notLabel)) } }
    }

    /** "⏱ 30 min · 🛋 sofa · cozy · not horror". */
    fun explain(q: Query): String = chips(q).joinToString(" · ") { it.label }

    /** The query without one of its [chips]. */
    fun without(q: Query, id: String): Query = when {
        id == "time" -> q.copy(minutes = null)
        id == "setup" -> q.copy(setup = null, who = null)
        id == "energy" -> q.copy(energy = null)
        id == "cozy" -> q.copy(cozy = false)
        id == "novelty" -> q.copy(novelty = null)
        id.startsWith("want:") -> q.copy(want = q.want - id.removePrefix("want:"))
        id.startsWith("avoid:") -> q.copy(avoid = q.avoid - id.removePrefix("avoid:"))
        id.startsWith("like:") -> q.copy(like = q.like.filterNot { "like:${it.appid}:${it.name}" == id })
        else -> q
    }

    // ------------------------------------------------------------------ ranking
    private val HARSH = setOf("Horror", "Psychological Horror", "Survival Horror", "Gore", "Violent", "Difficult", "Souls-like", "PvP", "Competitive",
        "Precision Platformer", "Bullet Hell")
    private val HYPE_TAGS = setOf("Action", "Fast-Paced", "FPS", "Shooter", "Action Roguelike", "Bullet Hell", "Bullet Heaven", "Hack and Slash", "Arcade",
        "PvP", "Racing", "Fighting", "Beat 'em up", "Battle Royale", "Hero Shooter", "Character Action Game", "Arena Shooter", "Twin Stick Shooter", "Score Attack")
    private val CALM_TAGS = setOf("Relaxing", "Walking Simulator", "Visual Novel", "Idler", "Farming Sim", "Life Sim", "Cozy", "Wholesome", "Casual")
    private val FOCUS_TAGS = setOf("Strategy", "Puzzle", "Turn-Based Strategy", "Turn-Based Tactics", "Tactical", "Grand Strategy", "4X", "Automation",
        "Card Game", "Deckbuilding", "Logic", "Souls-like", "Difficult", "Programming", "Management", "Roguelike Deckbuilder", "Turn-Based Combat")
    private val CHILL_TAGS = setOf("Relaxing", "Casual", "Exploration", "Cozy", "Wholesome", "Atmospheric", "Beautiful", "Nature")
    private val LONG_TAGS = setOf("Open World", "Open World Survival Craft", "MMORPG", "Massively Multiplayer", "Story Rich", "Grand Strategy", "4X",
        "Colony Sim", "City Builder", "Automation", "RPG", "JRPG", "CRPG")
    /** Tags too common to say much about how alike two games are. */
    private val GENERIC = setOf("Singleplayer", "Indie", "Action", "Adventure", "Great Soundtrack", "Atmospheric", "2D", "3D", "Pixel Graphics", "Multiplayer",
        "Casual", "Colorful", "Fantasy", "Female Protagonist", "Early Access", "Free to Play", "Story Rich", "Third Person", "First-Person", "Funny",
        "Cute", "Stylized", "Beautiful", "Retro", "Simulation", "Strategy", "Exploration", "Replay Value", "Controller", "Family Friendly")

    /** How strongly [g] is a [t]: 0 (not at all) up to about 4. */
    fun topicScore(g: GameView, t: Topic): Double {
        var s = t.groups[g.group] ?: 0.0
        if (g.root in t.roots) s += 2.5
        val idx = g.tags.asSequence().take(12).indexOfFirst { it in t.tags }
        if (idx >= 0) s += 3.0 * (1 - 0.07 * idx)
        return s
    }

    /** Whether [g] is a [t] at all (any of its top tags, its group or its root). */
    fun isTopic(g: GameView, t: Topic): Boolean = (t.groups[g.group] ?: 0.0) >= 1.5 || g.root in t.roots || g.tags.asSequence().take(12).any { it in t.tags }

    private fun weightedTags(tags: List<String>): Map<String, Double> = tags.take(12).withIndex()
        .associate { (i, t) -> t to (1.0 - 0.06 * i) * (if (t in GENERIC) 0.3 else 1.0) }

    /** How alike two games' tags are, 0..1. */
    fun similarity(g: GameView, tags: List<String>, group: String? = null): Double {
        val a = weightedTags(tags)
        if (a.isEmpty()) return 0.0
        val mine = g.tags.take(12).toSet()
        val shared = a.entries.sumOf { (t, w) -> if (t in mine) w else 0.0 }
        return (shared / a.values.sum() + (if (group != null && group == g.group) 0.25 else 0.0)).coerceAtMost(1.0)
    }

    class Ranked(val game: GameView, val score: Double, val why: String)

    /** The pick, two alternates, and anything that had to give (e.g. nothing matched "metroidvania" exactly). */
    class Answer(val pick: Ranked?, val alternates: List<Ranked>, val notes: List<String>, val considered: Int)

    /** How many of the best are taken in turn by "Another" (beyond that, the matches get weak). */
    const val WINDOW = 6
    private const val DAY = 86400L

    private fun daysSince(g: GameView, now: Long) = if (g.lastPlayed <= 0) Int.MAX_VALUE else ((now - g.lastPlayed) / DAY).toInt()

    private fun jitter(seed: String, appid: Int): Double {
        var h = 1125899906842597L
        for (c in seed) h = 31 * h + c.code
        h = 31 * h + appid
        h = h xor (h ushr 33); h *= -0x61c8864680b583ebL; h = h xor (h ushr 29)
        return ((h ushr 11) % 10_000) / 10_000.0
    }

    private fun likeTags(q: Query, byId: Map<Int, GameView>): List<Pair<List<String>, String?>> =
        q.like.map { l -> byId[l.appid]?.let { it.tags to it.group } ?: (l.tags to null) }.filter { it.first.isNotEmpty() }

    /** How well [g] fits [q] (higher is better). Deterministic. */
    fun score(g: GameView, q: Query, now: Long, likes: List<Pair<List<String>, String?>> = emptyList()): Double {
        val top = g.tags.take(10)
        val topSet = top.toSet()
        val feel = (Logic.feelHints[g.appid] ?: 0f).coerceIn(0f, 1f).toDouble()
        var s = 1.0 + (if (g.status == "Playing") 1.0 else 0.0) + (if (g.playtime in 1..599) 0.5 else 0.0) + feel
        val cozy = Logic.isCozy(g)
        val short = Logic.isShort(g)
        val len = Logic.lengthHints[g.appid] ?: 0
        q.minutes?.let { m ->
            if (m <= 45) { if (short) s += 2.5; if (topSet.any { it in LONG_TAGS } || len >= Logic.LONG_MINUTES) s -= 1.5 }
            if (m >= 120) { if (topSet.any { it in LONG_TAGS } || len >= Logic.LONG_MINUTES) s += 1.5; if (g.group == "Idle & Incremental" || g.group == "Arcade & Casual") s -= 0.5 }
            // Short enough to see the credits in the time you have.
            if (len in 1..(m * 6 / 5) && g.playtime < len / 2) s += 1.5
        }
        when (q.energy) {
            Energy.GENTLE -> { if (cozy) s += 2.0; if (short) s += 0.5; if (g.playtime >= 120) s += 1.0; if (top.take(8).any { it in HARSH }) s -= 3.0; s += feel
                if (g.appid in Logic.comfortHints) s += 1.5 }   // 🌤️ it has lifted you on low days before
            Energy.CHILL -> { if (cozy) s += 2.0; s += minOf(2, topSet.count { it in CHILL_TAGS }) * 0.6; if (top.take(8).any { it in HARSH }) s -= 2.0 }
            Energy.HYPE -> { s += minOf(3.0, topSet.count { it in HYPE_TAGS } * 1.2); if (topSet.count { it in CALM_TAGS } >= 2) s -= 1.5 }
            Energy.FOCUSED -> { s += minOf(3.0, topSet.count { it in FOCUS_TAGS } * 1.2); if ("Idler" in topSet || "Casual" in top.take(3)) s -= 1.0 }
            null -> {}
        }
        if (q.cozy) s += if (cozy) 3.0 else if (top.take(8).any { it in HARSH }) -3.0 else 0.0
        q.setup?.let { mode ->
            s += when (Setup.fit(g.setup, mode)) { Setup.Fit.Full -> 2.5; Setup.Fit.Partial -> 1.0; Setup.Fit.Unknown -> 0.0; Setup.Fit.No -> -5.0 }
        }
        for (id in q.want) topic(id)?.let { s += 1.3 * topicScore(g, it) }
        for ((tags, group) in likes) s += 6.0 * similarity(g, tags, group)
        val days = daysSince(g, now)
        when (q.novelty) {
            Novelty.NEW -> s += if (g.playtime == 0) 3.0 else if (g.playtime < 30) 2.0 else if (g.playtime >= 120) -3.0 else 0.0
            Novelty.CONTINUE -> { if (g.recent > 0) s += 3.0; if (g.status == "Playing") s += 2.0; if (days <= 14) s += 1.5; if (g.playtime == 0) s -= 3.0 }
            Novelty.FINISH -> {
                if (len > 0 && g.playtime > 0) { val pct = g.playtime.toDouble() / len; if (pct >= 0.4) s += 3.0 * minOf(pct, 1.0) }
                if (g.status == "Playing") s += 1.5; if (g.playtime >= 300) s += 0.5
            }
            Novelty.KNOWN -> { s += if (g.playtime >= 600) 2.5 else if (g.playtime >= 120) 1.5 else -2.5; s += feel }
            Novelty.REVISIT -> { if (days >= 60 && g.playtime > 0) s += 2.5 else if (days >= 30 && g.playtime > 0) s += 1.5; if (g.playtime >= 600) s += 1.0 }
            null -> {}
        }
        return s
    }

    /**
     * The answer to [q] from [games]: one pick and two alternates, best first. [turn] counts "Another" taps (the pick
     * walks through the best [WINDOW]); [previous] is never the pick again straight after; [prefer] (a tapped
     * alternate) becomes the pick; [skip] (snoozed, "not this one") is left out. Same day + same query: same answer.
     */
    fun answer(
        games: List<GameView>, q: Query, now: Long, day: Long = now / DAY, turn: Int = 0, previous: Int? = null, prefer: Int? = null,
        skip: Set<Int> = emptySet(),
    ): Answer {
        val notes = ArrayList<String>()
        val byId = HashMap<Int, GameView>(games.size * 2).apply { games.forEach { put(it.appid, it) } }
        val likedIds = q.like.map { it.appid }.filter { it > 0 }.toSet()
        var pool = games.filter { Logic.eligible(it) && it.appid !in skip && it.appid !in likedIds }
        if (pool.isEmpty()) return Answer(null, emptyList(), listOf("Nothing to pick from yet."), 0)
        // What you said no to is never picked.
        val avoid = q.avoid.mapNotNull(::topic)
        if (avoid.isNotEmpty()) {
            pool = pool.filter { g -> avoid.none { isTopic(g, it) } }
            if (pool.isEmpty()) return Answer(null, emptyList(), listOf("Everything left is something you said no to."), 0)
        }
        q.setup?.let { mode ->
            val fits = pool.filter { Setup.fit(it.setup, mode) != Setup.Fit.No }
            if (fits.isEmpty()) notes += "Nothing here is known to suit ${Setup.mode(mode).short.lowercase()} play, so that's left out."
            else pool = fits
        }
        // Cozy means cozy (when anything cozy fits); a gentle or chill mood leaves out the harsh ones (when it can).
        if (q.cozy) {
            val cozy = pool.filter(Logic::isCozy)
            if (cozy.isEmpty()) notes += "Nothing cozy fits all of that, so here's the gentlest." else pool = cozy
        }
        if (q.energy == Energy.GENTLE || q.energy == Energy.CHILL) pool.filter { g -> g.tags.take(8).none { it in HARSH } }.takeIf { it.isNotEmpty() }?.let { pool = it }
        val want = q.want.mapNotNull(::topic)
        if (want.isNotEmpty()) {
            val hits = pool.filter { g -> want.any { isTopic(g, it) } }
            if (hits.isEmpty()) notes += "Nothing matched “${want.joinToString(", ") { it.label }}”, so here's the closest."
            else pool = hits
        }
        val likes = likeTags(q, byId)
        if (likes.isNotEmpty() && want.isEmpty()) {
            val alike = pool.filter { g -> likes.any { (t, gr) -> similarity(g, t, gr) >= 0.2 } }
            if (alike.isNotEmpty()) pool = alike
        }
        q.novelty?.let { n ->
            val f: (GameView) -> Boolean = when (n) {
                Novelty.NEW -> { g -> g.playtime < 60 }
                Novelty.CONTINUE, Novelty.FINISH -> { g -> g.playtime > 0 }
                Novelty.KNOWN -> { g -> g.playtime >= 120 }
                Novelty.REVISIT -> { g -> g.playtime >= 60 && daysSince(g, now) >= 30 }
            }
            val kept = pool.filter(f)
            if (kept.isEmpty()) notes += when (n) {
                Novelty.NEW -> "You've tried everything that fits, so here's the best of those."
                Novelty.KNOWN, Novelty.REVISIT -> "Nothing you know well fits, so here's something fresh."
                else -> "Nothing you've started fits, so here's something new."
            } else pool = kept
        }
        val seed = "$day|${q.key}"
        val ranked = pool.map { g -> g to score(g, q, now, likes) + jitter(seed, g.appid) * 1.5 }
            .sortedWith(compareByDescending<Pair<GameView, Double>> { it.second }.thenBy { it.first.appid })
        val k = minOf(ranked.size, WINDOW)
        val preferred = prefer?.let { p -> ranked.indexOfFirst { it.first.appid == p } }?.takeIf { it >= 0 }
        var idx = preferred ?: (turn.coerceAtLeast(0) % k)
        if (preferred == null && k > 1 && ranked[idx].first.appid == previous) idx = (idx + 1) % k
        // Alternates: the next best after the pick, wrapping round (so they move along with "Another" too).
        val alts = (1 until ranked.size).asSequence().map { (idx + it) % ranked.size }.take(2).map { ranked[it] }.toList()
        fun toRanked(p: Pair<GameView, Double>) = Ranked(p.first, p.second, why(p.first, q, now, byId))
        return Answer(toRanked(ranked[idx]), alts.map(::toRanked), notes, ranked.size)
    }

    // ------------------------------------------------------------------ why it fits
    /** "3 weeks", "2 months", "over a year" (from six weeks on, in months: "8 weeks" is hard to picture). */
    fun ago(days: Int): String = when {
        days >= 365 -> "over a year"
        days >= 45 -> "${((days + 15) / 30).coerceAtLeast(2)} months"
        days >= 14 -> "${days / 7} weeks"
        else -> "a week"
    }

    /** One line on why [g] fits [q]: "Cozy, short sessions, and you haven't touched it in 3 weeks". */
    fun why(g: GameView, q: Query, now: Long, byId: Map<Int, GameView> = emptyMap()): String {
        val parts = ArrayList<String>()
        val top = g.tags.take(10).toSet()
        val cozy = Logic.isCozy(g)
        val len = Logic.lengthHints[g.appid] ?: 0
        val harsh = g.tags.take(8).any { it in HARSH }
        when {
            q.cozy && cozy -> parts += "cozy"
            q.energy == Energy.GENTLE && cozy -> parts += "gentle and cozy"
            q.energy == Energy.GENTLE && !harsh -> parts += "easy-going"
            q.energy == Energy.CHILL && (cozy || top.any { it in CHILL_TAGS }) -> parts += "laid-back"
            q.energy == Energy.HYPE && top.any { it in HYPE_TAGS } -> parts += "fast and lively"
            q.energy == Energy.FOCUSED && top.any { it in FOCUS_TAGS } -> parts += "something to think about"
        }
        q.want.mapNotNull(::topic).firstOrNull { isTopic(g, it) }?.let { parts += it.say }
        q.like.firstOrNull { l -> similarity(g, byId[l.appid]?.tags ?: l.tags, byId[l.appid]?.group) >= 0.2 }?.let { parts += "a lot like ${it.name}" }
        q.minutes?.let { m ->
            when {
                len in 1..(m * 6 / 5) && g.playtime < len / 2 -> parts += "short enough to finish in one go"
                m <= 45 && Logic.isShort(g) -> parts += "short sessions"
                m >= 120 && (top.any { it in LONG_TAGS } || len >= Logic.LONG_MINUTES) -> parts += "one to sink into"
            }
        }
        q.setup?.let { mode ->
            if (Setup.fit(g.setup, mode) == Setup.Fit.Full) parts += when (mode) {
                Setup.SOFA -> "great with a controller"
                Setup.PHONE -> "works on your phone"
                else -> if (q.who != null) "made for playing with ${q.who}" else "made for playing together"
            }
        }
        val days = daysSince(g, now)
        val history = when {
            q.novelty == Novelty.FINISH && len > 0 && g.playtime in 1 until len -> "you're ${g.playtime * 100 / len}% through"
            q.energy == Energy.GENTLE && g.appid in Logic.comfortHints -> "it's often lifted you before"
            g.playtime == 0 -> "you haven't touched it yet"
            g.recent > 0 && q.novelty != Novelty.REVISIT -> "you've been playing it lately"
            days in 7 until Int.MAX_VALUE -> "you haven't touched it in ${ago(days)}"
            q.novelty == Novelty.KNOWN && g.playtime >= 600 -> "an old favourite (${Logic.fmtHours(g.playtime)})"
            (Logic.feelHints[g.appid] ?: 0f) >= 0.5f -> "you usually feel better after it"
            else -> null
        }
        val picked = parts.take(if (history != null) 2 else 3) + listOfNotNull(history)
        if (picked.isEmpty()) return Logic.pickReason(g, null)
        val line = when (picked.size) {
            1 -> picked[0]
            2 -> "${picked[0]} and ${picked[1]}"
            else -> picked.dropLast(1).joinToString(", ") + ", and " + picked.last()
        }
        return line.replaceFirstChar { it.uppercase() }
    }

    /** Tappable examples on the empty page. */
    val EXAMPLES = listOf(
        "something cozy for 30 minutes", "a story game on the sofa", "quick roguelike run",
        "something new I haven't touched", "co-op with a friend tonight", "I'm tired",
    )
}
