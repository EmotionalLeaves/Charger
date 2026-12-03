package com.emotionalleaves.gamelibrary.domain

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import kotlin.random.Random

/**
 * ✨ Smart collections: shelves that fill themselves from a few rules ("Games in Roguelikes and never played"), instead
 * of games being added one by one. Pure logic only: the rule model, how a rule reads as a sentence, the ready-made
 * templates, saving to JSON, and evaluation. Evaluation is one pass over the library per collection with every rule
 * prepared once (sets, no strings made per game), so 10 collections over 2,000 games take a few milliseconds.
 */
object SmartCollections {
    /** How the rules combine: every rule must match, or any one is enough. */
    enum class Match { ALL, ANY }

    /** What a rule looks at. [key] is what's saved (never change one). */
    enum class Kind(val key: String, val emoji: String, val label: String) {
        GENRE("genre", "🧬", "Genre"),
        TAG("tag", "🏷️", "Store tag"),
        STATUS("status", "📋", "Status"),
        PLAYTIME("hours", "⏱️", "Hours played"),
        PLAYED("played", "🕐", "Last played"),
        ADDED("added", "🆕", "Added to your library"),
        ACHIEVEMENTS("ach", "🏅", "Achievements"),
        SETUP("setup", "🛋️", "Play setup"),
        CLOUD("cloud", "☁️", "Cloud streaming"),
        UP_NEXT("upnext", "📌", "On Up next"),
        NOTES("notes", "📝", "Has your notes"),
        GOALS("goals", "🎯", "Has open goals");

        /** Rules of this kind take a number of days rather than choices. */
        val usesDays: Boolean get() = this == PLAYED || this == ADDED
        /** Rules of this kind are just yes/no. */
        val isFlag: Boolean get() = this == UP_NEXT || this == NOTES || this == GOALS
    }

    /**
     * One rule. [values]: the choices it accepts (any one is enough: "tagged Cozy or Relaxing"); [days]: for last
     * played / added; [not]: flips it ("not Finished or Dropped").
     */
    data class Cond(val kind: Kind, val values: List<String> = emptyList(), val days: Int = 0, val not: Boolean = false)

    /** How a smart collection is ordered. [key] is what's saved. */
    enum class Sort(val key: String, val label: String) {
        NAME("name", "Name"), RECENT("recent", "Recently played"), MOST("most", "Most played"), LEAST("least", "Least played"),
        ADDED("added", "Recently added"), DAILY("daily", "Shuffled daily"),
    }

    /** A smart collection. [limit] 0: no limit. [template]: the ready-made one it started from (so it isn't offered twice). */
    data class Smart(
        val id: String, val name: String, val emoji: String = "✨", val match: Match = Match.ALL, val conds: List<Cond> = emptyList(),
        val sort: Sort = Sort.NAME, val limit: Int = 0, val template: String? = null,
    ) {
        /** "🧩 Unfinished business". */
        val title: String get() = "$emoji $name"
    }

    /**
     * What evaluation needs beyond the games themselves, read once per pass. [achPct]: earned percentage per game that
     * has achievements (games without any, or never checked, are missing); [gfn]/[boost]: the cloud lists;
     * [withGoals]: games with a 🎯 goal not done yet; [oldestSeen]: when the library was first synced (games from that first sync aren't "added recently").
     */
    class Facts(
        val now: Long, val today: LocalDate = LocalDate.now(), val achPct: Map<Int, Int> = emptyMap(), val upNext: Set<Int> = emptySet(),
        val withNotes: Set<Int> = emptySet(), val withGoals: Set<Int> = emptySet(), val gfn: Set<Int> = emptySet(), val boost: Set<Int> = emptySet(), val oldestSeen: Long = 0,
    )

    // ------------------------------------------------------------------ choices (what the editor offers)
    val PLAYTIME_OPTIONS = listOf("never" to "never played", "lt2" to "under 2 h", "2to10" to "2–10 h", "2to20" to "2–20 h", "gt10" to "over 10 h")
    val ACH_OPTIONS = listOf("none" to "none earned yet", "some" to "some earned", "80" to "80% or more", "almost" to "80–99%", "all" to "every one")
    val SETUP_OPTIONS = listOf(Setup.SOFA to "on the sofa", Setup.PHONE to "on your phone", Setup.TOGETHER to "with someone")
    val CLOUD_OPTIONS = listOf("gfn" to "GeForce NOW", "boost" to "Boosteroid", "any" to "either cloud service")
    const val NO_STATUS = "none"
    val STATUS_OPTIONS = Logic.STATUSES.map { it to it } + (NO_STATUS to "no status yet")
    val DAY_OPTIONS = listOf(7, 14, 30, 60, 90, 180, 365)
    val LIMIT_OPTIONS = listOf(0, 10, 20, 50)
    val EMOJIS = listOf("✨", "⏱️", "🧩", "🍵", "🛋️", "👥", "🆕", "🏅", "🎮", "🌙", "☔", "🔥", "🌱", "🗡️", "🚀", "🧠", "🎲", "💤", "🏁", "❤️", "🎧", "🌸", "👻", "🏰")

    private fun label(opts: List<Pair<String, String>>, v: String) = opts.firstOrNull { it.first == v }?.second ?: v

    /** "Cozy, Relaxing or Puzzle". */
    private fun orList(items: List<String>): String = when (items.size) {
        0 -> "…"
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + " or " + items.last()
    }

    /** "in the last [days]": week, 2 weeks, month, 2 months… */
    fun days(n: Int) = when (n) { 7 -> "week"; 14 -> "2 weeks"; 30 -> "month"; 60 -> "2 months"; 90 -> "3 months"; 180 -> "6 months"; 365 -> "year"; else -> "$n days" }
    /** "over [ago] ago": a week, 2 weeks, a month… */
    private fun ago(n: Int) = if (n == 7 || n == 30 || n == 365) "a " + days(n) else days(n)

    /** How one rule reads after "Games…": "tagged Cozy or Relaxing", "not played in the last 2 months". */
    fun phrase(c: Cond): String {
        val v = c.values
        val no = if (c.not) "not " else ""
        return when (c.kind) {
            Kind.GENRE -> "${no}in ${orList(v)}"
            Kind.TAG -> "${no}tagged ${orList(v)}"
            Kind.STATUS -> if (v == listOf(NO_STATUS)) (if (c.not) "with a status" else "with no status yet")
                else "${if (c.not) "not " else "marked "}${orList(v.map { label(STATUS_OPTIONS, it) })}"
            Kind.PLAYTIME -> when {
                v == listOf("never") -> if (c.not) "played before" else "never played"
                else -> "${if (c.not) "not " else ""}played ${orList(v.map { label(PLAYTIME_OPTIONS, it) })}"
            }
            Kind.PLAYED -> "${no}played in the last ${days(c.days)}"
            Kind.ADDED -> if (c.not) "added over ${ago(c.days)} ago" else "added in the last ${days(c.days)}"
            Kind.ACHIEVEMENTS -> "${if (c.not) "without" else "with"} ${orList(v.map { achWords(it) })}"
            Kind.SETUP -> "${no}good ${orList(v.map { label(SETUP_OPTIONS, it) })}"
            Kind.CLOUD -> "${no}on ${orList(v.map { label(CLOUD_OPTIONS, it) })}"
            Kind.UP_NEXT -> "${no}on Up next"
            Kind.NOTES -> if (c.not) "without your notes" else "with your notes"
            Kind.GOALS -> if (c.not) "without open goals" else "with open goals"
        }
    }

    private fun achWords(v: String) = when (v) {
        "none" -> "no achievements yet"; "some" -> "some achievements"; "80" -> "80%+ achievements"; "almost" -> "80–99% achievements"
        "all" -> "every achievement"; else -> v
    }

    /** The whole rule as one sentence: "Games in Roguelikes and never played". */
    fun sentence(s: Smart): String =
        if (s.conds.isEmpty()) "Every game in your library"
        else "Games " + s.conds.joinToString(if (s.match == Match.ALL) " and " else " or ") { phrase(it) }

    // ------------------------------------------------------------------ evaluation
    private const val DAY_S = 86400L

    /** One prepared test per rule: its sets and ranges made once, not once per game. */
    private fun compile(c: Cond, f: Facts): (GameView) -> Boolean {
        val vs = c.values
        val test: (GameView) -> Boolean = when (c.kind) {
            Kind.GENRE -> { val set = vs.toHashSet(); { g -> g.group in set || g.root in set } }
            Kind.TAG -> {
                // A handful of choices against a game's tags, compared without case and without making new strings.
                val want = vs.toTypedArray()
                ({ g -> g.tags.any { t -> want.any { w -> t.equals(w, ignoreCase = true) } } })
            }
            Kind.STATUS -> {
                val set = vs.toHashSet()
                // A game with no status shows as Backlog everywhere in the app, so "Backlog" includes it.
                val nullOk = NO_STATUS in set || "Backlog" in set
                ({ g -> if (g.status == null) nullOk else g.status in set })
            }
            Kind.PLAYTIME -> {
                val ranges = vs.mapNotNull { v ->
                    when (v) { "never" -> 0..0; "lt2" -> 0 until 120; "2to10" -> 120..600; "2to20" -> 120..1200; "gt10" -> 601..Int.MAX_VALUE; else -> null }
                }
                ({ g -> ranges.any { g.playtime in it } })
            }
            Kind.PLAYED -> { val since = f.now - c.days * DAY_S; { g -> g.lastPlayed > 0 && g.lastPlayed >= since } }
            Kind.ADDED -> {
                val since = f.now - c.days * DAY_S
                // Everything arrives on the first sync; only games that came after it count as added.
                val first = f.oldestSeen + DAY_S
                ({ g -> g.firstSeen > first && g.firstSeen >= since })
            }
            Kind.ACHIEVEMENTS -> {
                val tests = vs.mapNotNull { v ->
                    when (v) {
                        "none" -> { p: Int -> p == 0 }; "some" -> { p: Int -> p in 1..79 }; "80" -> { p: Int -> p >= 80 }
                        "almost" -> { p: Int -> p in 80..99 }; "all" -> { p: Int -> p >= 100 }; else -> null
                    }
                }
                ({ g -> f.achPct[g.appid]?.let { p -> tests.any { it(p) } } ?: false })
            }
            Kind.SETUP -> { { g -> vs.any { m -> Setup.fit(g.setup, m).let { it == Setup.Fit.Full || it == Setup.Fit.Partial } } } }
            Kind.CLOUD -> {
                val gfn = "gfn" in vs || "any" in vs; val boost = "boost" in vs || "any" in vs
                ({ g -> (gfn && g.appid in f.gfn) || (boost && g.appid in f.boost) })
            }
            Kind.UP_NEXT -> { g -> g.appid in f.upNext }
            Kind.NOTES -> { g -> g.appid in f.withNotes }
            Kind.GOALS -> { g -> g.appid in f.withGoals }
        }
        return if (c.not) { g -> !test(g) } else test
    }

    /** Rules that can't match anything yet (a genre with nothing chosen): left out rather than emptying the shelf. */
    private fun usable(c: Cond) = c.kind.isFlag || (if (c.kind.usesDays) c.days > 0 else c.values.isNotEmpty())

    /** The games in [s], in its order. Tools (Wallpaper Engine and the like) only appear when a rule asks for a genre. */
    fun evaluate(s: Smart, games: List<GameView>, f: Facts): List<GameView> {
        val conds = s.conds.filter(::usable)
        val tests = conds.map { compile(it, f) }
        val toolsOk = conds.any { it.kind == Kind.GENRE && !it.not }
        val all = s.match == Match.ALL
        val out = ArrayList<GameView>()
        for (g in games) {
            if (!toolsOk && g.root == Genres.ROOT_TOOLS) continue
            val ok = tests.isEmpty() || (if (all) tests.all { it(g) } else tests.any { it(g) })
            if (ok) out += g
        }
        val sorted = sort(out, s.sort, f.today, s.id)
        return if (s.limit > 0 && sorted.size > s.limit) sorted.subList(0, s.limit).toList() else sorted
    }

    /** Every collection in [list], by id, in one go. */
    fun evaluateAll(list: List<Smart>, games: List<GameView>, f: Facts): LinkedHashMap<String, List<GameView>> =
        LinkedHashMap<String, List<GameView>>().also { m -> for (s in list) m[s.id] = evaluate(s, games, f) }

    /** Which facts the rules in [list] need (so nothing else is read). */
    fun needs(list: List<Smart>): Set<Kind> = list.flatMapTo(HashSet()) { s -> s.conds.map { it.kind } }

    private fun sort(games: List<GameView>, sort: Sort, today: LocalDate, id: String): List<GameView> {
        if (games.size < 2) return games
        val lower = HashMap<Int, String>(games.size * 2).also { m -> games.forEach { m[it.appid] = it.name.lowercase() } }
        val byName = Comparator<GameView> { a, b -> lower.getValue(a.appid).compareTo(lower.getValue(b.appid)) }
        return when (sort) {
            Sort.NAME -> games.sortedWith(byName)
            Sort.RECENT -> games.sortedWith(compareByDescending<GameView> { it.lastPlayed }.then(byName))
            Sort.MOST -> games.sortedWith(compareByDescending<GameView> { it.playtime }.then(byName))
            Sort.LEAST -> games.sortedWith(compareBy<GameView> { it.playtime }.then(byName))
            Sort.ADDED -> games.sortedWith(compareByDescending<GameView> { it.firstSeen }.then(byName))
            // The same order all day (so the shelf doesn't reshuffle on every refresh), a new one tomorrow.
            Sort.DAILY -> games.sortedWith(byName).shuffled(Random(today.toEpochDay() * 31 + id.hashCode()))
        }
    }

    // ------------------------------------------------------------------ ready-made
    class Template(val key: String, val blurb: String, val smart: Smart)

    private val NOT_DONE = Cond(Kind.STATUS, listOf("Finished", "Dropped", "Not for me"), not = true)

    val TEMPLATES = listOf(
        Template("short", "Quick to start, quick to finish: little or no time in, tagged short, casual or arcade.",
            Smart("short", "Short & sweet", "⏱️", Match.ALL, listOf(Cond(Kind.PLAYTIME, listOf("lt2")),
                Cond(Kind.TAG, listOf("Short", "Casual", "Arcade")), NOT_DONE), Sort.DAILY, template = "short")),
        Template("unfinished", "Games you got into (2–20 h) but haven't touched in two months.",
            Smart("unfinished", "Unfinished business", "🧩", Match.ALL, listOf(Cond(Kind.PLAYTIME, listOf("2to20")),
                Cond(Kind.PLAYED, days = 60, not = true), NOT_DONE), Sort.RECENT, template = "unfinished")),
        Template("cozy", "Soft, gentle games: cozy, relaxing, farming and puzzles.",
            Smart("cozy", "Cozy corner", "🍵", Match.ALL, listOf(Cond(Kind.TAG, listOf("Cozy", "Relaxing", "Farming Sim", "Puzzle", "Wholesome")),
                Cond(Kind.STATUS, listOf("Dropped", "Not for me"), not = true)), Sort.DAILY, template = "cozy")),
        Template("sofa", "Games that work with a controller on the sofa.",
            Smart("sofa", "Sofa night", "🛋️", Match.ALL, listOf(Cond(Kind.SETUP, listOf(Setup.SOFA)), NOT_DONE), Sort.RECENT, template = "sofa")),
        Template("together", "Couch co-op, online co-op and Remote Play Together.",
            Smart("together", "Play together", "👥", Match.ALL, listOf(Cond(Kind.SETUP, listOf(Setup.TOGETHER)),
                Cond(Kind.STATUS, listOf("Not for me"), not = true)), Sort.MOST, template = "together")),
        Template("fresh", "Arrived in the last month and not started yet.",
            Smart("fresh", "Fresh arrivals", "🆕", Match.ALL, listOf(Cond(Kind.ADDED, days = 30), Cond(Kind.PLAYTIME, listOf("never"))),
                Sort.ADDED, template = "fresh")),
        Template("almost", "80% or more of the achievements, not all of them yet.",
            Smart("almost", "Almost there", "🏅", Match.ALL, listOf(Cond(Kind.ACHIEVEMENTS, listOf("almost"))), Sort.MOST, template = "almost")),
    )

    fun template(key: String): Template? = TEMPLATES.firstOrNull { it.key == key }

    // ------------------------------------------------------------------ saving
    fun toJson(list: List<Smart>): JsonArray = JsonArray(list.map { s ->
        JsonObject(buildMap {
            put("id", JsonPrimitive(s.id)); put("name", JsonPrimitive(s.name)); put("emoji", JsonPrimitive(s.emoji))
            put("match", JsonPrimitive(s.match.name.lowercase())); put("sort", JsonPrimitive(s.sort.key)); put("limit", JsonPrimitive(s.limit))
            s.template?.let { put("template", JsonPrimitive(it)) }
            put("rules", JsonArray(s.conds.map { c ->
                JsonObject(buildMap {
                    put("kind", JsonPrimitive(c.kind.key))
                    if (c.values.isNotEmpty()) put("values", JsonArray(c.values.map { JsonPrimitive(it) }))
                    if (c.days > 0) put("days", JsonPrimitive(c.days))
                    if (c.not) put("not", JsonPrimitive(true))
                })
            }))
        })
    })

    private val KIND_BY_KEY = Kind.entries.associateBy { it.key }
    private val SORT_BY_KEY = Sort.entries.associateBy { it.key }

    /** Reads what [toJson] wrote. Anything unreadable is skipped (a rule of a kind this version doesn't know is left out). */
    fun fromJson(el: JsonElement?): List<Smart> = (el as? JsonArray)?.mapNotNull { e ->
        runCatching {
            val o = e as JsonObject
            fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
            val id = str("id")?.takeIf { it.isNotBlank() } ?: return@runCatching null
            val conds = (o["rules"] as? JsonArray).orEmpty().mapNotNull { r ->
                val ro = r as? JsonObject ?: return@mapNotNull null
                val kind = KIND_BY_KEY[(ro["kind"] as? JsonPrimitive)?.content] ?: return@mapNotNull null
                Cond(kind, (ro["values"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content },
                    (ro["days"] as? JsonPrimitive)?.intOrNull ?: 0, (ro["not"] as? JsonPrimitive)?.booleanOrNull ?: false)
            }
            Smart(id, str("name")?.takeIf { it.isNotBlank() } ?: "Smart collection", str("emoji")?.takeIf { it.isNotBlank() } ?: "✨",
                if (str("match") == "any") Match.ANY else Match.ALL, conds, SORT_BY_KEY[str("sort")] ?: Sort.NAME,
                ((o["limit"] as? JsonPrimitive)?.intOrNull ?: 0).coerceAtLeast(0), str("template"))
        }.getOrNull()
    }.orEmpty()

    /** A new id that isn't taken by [taken]. */
    fun newId(taken: Collection<String>, seed: Long = System.nanoTime()): String {
        var n = seed
        while (true) { val id = "s" + java.lang.Long.toString(n and 0xFFFFFFFFFL, 36); if (id !in taken) return id; n += 7919 }
    }
}
