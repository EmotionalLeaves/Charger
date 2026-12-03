package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.Advent
import com.emotionalleaves.gamelibrary.domain.Bingo
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What just happened, for the UI to celebrate. */
data class Rewards(
    var xp: Int = 0,
    val quests: MutableList<Gamify.QuestDef> = mutableListOf(),
    val badges: MutableList<Gamify.Badge> = mutableListOf(),
    var levelBefore: Int = 1,
    var levelAfter: Int = 1,
    var packs: Int = 0,
    var note: String = "",
    var questReady: Boolean = false,
) {
    val leveledUp get() = levelAfter > levelBefore
    val isEmpty get() = xp == 0 && badges.isEmpty() && packs == 0 && !questReady && note.isEmpty()
}

data class QuestState(val quest: Gamify.QuestDef, val done: Boolean, val have: Int, val goal: Int, val weekly: Boolean,
                      val claimed: Boolean, val ref: String)

/** Database side of the reward system: XP ledger, activity log, quests, trophies, packs. */
class ProgressStore(private val db: Db, private val zone: ZoneId = ZoneId.systemDefault()) {

    /**
     * The XP total is asked for by many cards at once after every change, so it's kept for a moment. Awards update it
     * straight away; anything else that writes XP (a backup restore) is picked up within [XP_TTL_MS].
     */
    @Volatile private var xpCache: Pair<Long, Int>? = null
    fun totalXp(): Int {
        val now = System.currentTimeMillis()
        xpCache?.let { (at, v) -> if (now - at < XP_TTL_MS) return v }
        return db.long("SELECT COALESCE(SUM(amount),0) FROM xp_events").toInt().also { xpCache = now to it }
    }
    fun level(): Gamify.Level = Gamify.levelFor(totalXp())

    /** Add XP once per ref. Returns the XP actually added. */
    fun award(kind: String, ref: String, amount: Int? = null, appid: Int? = null, label: String = "", at: Long = now()): Int {
        var amt = amount ?: Gamify.XP[kind] ?: 0
        if (amt <= 0) return 0
        if (kind == "organize") {
            val day0 = Logic.dayStart(Instant.ofEpochSecond(at).atZone(zone).toLocalDate(), zone)
            val today = db.long("SELECT COALESCE(SUM(amount),0) FROM xp_events WHERE kind='organize' AND at>=?", day0).toInt()
            amt = minOf(amt, Gamify.ORGANIZE_DAILY_CAP - today)
            if (amt <= 0) return 0
        }
        if (db.long("SELECT COUNT(*) FROM xp_events WHERE ref=?", ref) > 0) return 0
        db.insert("INSERT INTO xp_events(kind, ref, amount, appid, label, at) VALUES(?,?,?,?,?,?)", kind, ref, amt, appid, label, at)
        xpCache = null
        return amt
    }

    fun log(kind: String, appid: Int? = null, meta: Map<String, Int> = emptyMap(), at: Long = now()) {
        val m = JsonObject(meta.mapValues { JsonPrimitive(it.value) }).toString()
        db.insert("INSERT INTO activity(kind, appid, at, meta) VALUES(?,?,?,?)", kind, appid, at, m)
    }

    private fun dayBounds(d: LocalDate) = Logic.dayStart(d, zone).let { it to it + 86400 }

    /** The activity log between [start] and [end], one read (so a day's and a week's facts can share it). */
    private fun activity(start: Long, end: Long): List<Quad<String, Int?, Long, String?>> =
        db.query("SELECT kind, appid, at, meta FROM activity WHERE at>=? AND at<?", start, end) {
            Quad(it.getString(0), if (it.isNull(1)) null else it.getInt(1), it.getLong(2), it.getStringOrNull(3))
        }

    fun facts(games: Map<Int, GameView>, start: Long, end: Long): Gamify.Facts = factsOf(games, activity(start, end))

    /** This week's activity (Monday to Monday), read once and shared by the quests and Bingo. */
    class Week internal constructor(val start: LocalDate, internal val from: Long, internal val to: Long, internal val rows: List<Quad<String, Int?, Long, String?>>) {
        internal fun between(s: Long, e: Long) = rows.filter { it.c >= s && it.c < e }
    }

    /** Reads this week's activity once; also covers [today] in full (a day can be longer than 24 h at a clock change). */
    fun week(today: LocalDate = LocalDate.now(zone)): Week {
        val ws = Bingo.weekStart(today)
        val (s, e) = dayBounds(today)
        val from = minOf(Logic.dayStart(ws, zone), s); val to = maxOf(Logic.dayStart(ws.plusDays(7), zone), e)
        return Week(ws, from, to, activity(from, to))
    }

    private fun factsOf(games: Map<Int, GameView>, rows: List<Quad<String, Int?, Long, String?>>): Gamify.Facts {
        val f = Gamify.Facts()
        // The pick of the day for the day each session happened (so weekly counts work too).
        val picks = HashMap<LocalDate, Set<Int>>()
        fun picksOn(at: Long) = Instant.ofEpochSecond(at).atZone(zone).toLocalDate().let { d ->
            picks.getOrPut(d) { db.intList("picks:$d").toSet() + db.int("pick:$d", -1) }
        }
        val days = HashSet<LocalDate>()
        val groups = HashSet<String>()
        rows.forEach { (kind, appid, at, meta) ->
            val g = appid?.let { games[it] }
            when (kind) {
                "session_start" -> {
                    f.sessions++
                    if (minutesOf(meta) == 5) f.shortSessions++
                    if (g != null && Logic.isCozy(g)) f.cozySessions++
                    if (g != null && g.playtime >= 120) f.knownSessions++
                    if (appid != null && appid in picksOn(at)) f.pickSessions++
                }
                "mood" -> f.moodChecks++
                "discovery" -> f.newGames++
                "organize" -> f.organized++
                "spin" -> f.spins++
                "pack" -> f.packs++
                "daily_draw" -> f.draws++
                "duel_win" -> f.duelWins++
                "treasure" -> f.treasures++
                "ach_unlock" -> f.achUnlocks += metaInt(meta, "n") ?: 1
            }
            if (kind in PLAY_KINDS) {
                days += Instant.ofEpochSecond(at).atZone(zone).toLocalDate()
                g?.let { groups += it.group }
            }
        }
        f.playDays = days.size
        f.genresPlayed = groups.size
        f.groups += groups
        return f
    }

    /**
     * Lifetime totals read every activity row (and parse their JSON), and Today, trophies and every reward ask for them.
     * So they're kept until something they count changes: a cheap fingerprint of the tables (newest row and row count)
     * and the library are compared first. Callers get a copy, so changing one can't change the cache.
     */
    @Volatile private var totalsCache: Triple<Any, Map<Int, GameView>, Gamify.Totals>? = null

    private fun totalsKey(): List<Long> = db.query(
        "SELECT (SELECT COALESCE(MAX(id),0) FROM activity), (SELECT COUNT(*) FROM activity), (SELECT COALESCE(MAX(id),0) FROM xp_events), " +
            "(SELECT COUNT(*) FROM xp_events), (SELECT COUNT(*) FROM cards), (SELECT COALESCE(SUM(foil),0) FROM cards)",
    ) { c -> (0 until 6).map { c.getLong(it) } }.firstOrNull().orEmpty() + totalXp().toLong()

    fun totals(games: Map<Int, GameView>): Gamify.Totals {
        val key = totalsKey()
        totalsCache?.let { (k, g, t) -> if (k == key && g === games) return t.copy() }
        return readTotals(games).also { totalsCache = Triple(key, games, it.copy()) }
    }

    private fun readTotals(games: Map<Int, GameView>): Gamify.Totals {
        val t = Gamify.Totals()
        db.query("SELECT kind, COUNT(*) FROM activity GROUP BY kind") { it.getString(0) to it.getInt(1) }.forEach { (k, n) ->
            when (k) {
                "session_done" -> t.sessionsDone = n
                "discovery" -> t.discoveries = n
                "finished" -> t.finished = n
                "mood" -> t.moodChecks = n
                "comeback" -> t.comebacks = n
                "organize" -> t.organized = n
                "spin" -> t.spins = n
                "pack" -> t.packs = n
                "craft" -> t.crafted = n
                "set" -> t.setsDone = n
                "daily_draw" -> t.dailyDraws = n
                "bingo" -> t.bingoLines = n
                "bingo_full" -> t.bingoFull = n
                "duel_win" -> t.duelWins = n
            }
        }
        val groups = HashSet<String>()
        db.query("SELECT kind, appid, meta FROM activity WHERE kind IN ('session_start','played','discovery','comeback')") {
            Triple(it.getString(0), if (it.isNull(1)) null else it.getInt(1), it.getStringOrNull(2))
        }.forEach { (kind, appid, meta) ->
            val g = appid?.let { games[it] }
            g?.let { groups += it.group }
            if (kind == "session_start") {
                if (g != null && Logic.isCozy(g)) t.cozySessions++
                if (minutesOf(meta) == 5) t.shortSessions++
            }
        }
        t.genresPlayed = groups.size
        t.achUnlocks = db.query("SELECT meta FROM activity WHERE kind='ach_unlock'") { metaInt(it.getStringOrNull(0), "n") ?: 1 }.sum()
        t.quests = db.long("SELECT COUNT(*) FROM xp_events WHERE kind='quest'").toInt()
        t.level = level().level
        t.uniqueCards = db.long("SELECT COUNT(*) FROM cards").toInt()
        t.legendaries = db.long("SELECT COUNT(*) FROM activity WHERE kind='legendary'").toInt()
        t.foils = db.long("SELECT COUNT(*) FROM cards WHERE foil=1").toInt()
        return t
    }

    fun questStates(games: Map<Int, GameView>, today: LocalDate = LocalDate.now(zone), week: Week? = null): List<QuestState> {
        val (s, e) = dayBounds(today)
        // One read of the activity log for both today's and this week's quests.
        val wk = week?.takeIf { it.from <= s && it.to >= e && it.start == Bingo.weekStart(today) } ?: week(today)
        val fd = factsOf(games, wk.between(s, e))
        val claimed = db.query("SELECT ref FROM xp_events WHERE kind='quest'") { it.getString(0) }.toHashSet()
        val out = ArrayList<QuestState>()
        for (q in Gamify.dailyQuests(today, skip = db.strList("quest_skip:$today"))) {
            val (have, goal) = Gamify.questProgress(q, fd)
            val ref = "quest:$today:${q.id}"
            out += QuestState(q, Gamify.questDone(q, fd), have, goal, false, ref in claimed, ref)
        }
        val ws = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val wf = factsOf(games, wk.between(Logic.dayStart(ws, zone), Logic.dayStart(ws.plusDays(7), zone)))
        val wq = Gamify.weeklyQuest(today)
        val (have, goal) = Gamify.questProgress(wq, wf)
        val ref = "quest:$ws:${wq.id}"
        out += QuestState(wq, Gamify.questDone(wq, wf), have, goal, true, ref in claimed, ref)
        return out
    }

    @androidx.compose.runtime.Immutable
    data class BingoState(val week: LocalDate, val cells: List<Bingo.Cell>, val have: List<Int>, val lines: List<Int>, val claimed: Set<Int>, val full: Boolean) {
        val done get() = cells.indices.map { have[it] >= cells[it].goal }
    }

    fun bingo(games: Map<Int, GameView>, today: LocalDate = LocalDate.now(zone), week: Week? = null): BingoState {
        val ws = Bingo.weekStart(today)
        // The card is fixed once made, so a library re-sort mid-week can't move squares (or lines you've claimed).
        val saved = db.strList("bingo_card:$ws")
        val cells = if (saved.size == 9) saved.map { Bingo.cell(it) } else {
            val top = games.values.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS && it.group != Genres.UNSORTED && it.group.isNotBlank() && it.group != "Other" }
                .groupingBy { it.group }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
            Bingo.card(today, top, db.long("SELECT COUNT(*) FROM world") > 0).also { if (games.isNotEmpty() && top.isNotEmpty()) db.setStrs("bingo_card:$ws", it.map { c -> c.id }) }
        }
        val ws0 = Logic.dayStart(ws, zone); val ws1 = Logic.dayStart(ws.plusDays(7), zone)
        val f = week?.takeIf { it.start == ws && it.from <= ws0 && it.to >= ws1 }?.let { factsOf(games, it.between(ws0, ws1)) } ?: facts(games, ws0, ws1)
        val have = cells.map { Bingo.have(it, f) }
        val done = cells.indices.map { have[it] >= cells[it].goal }
        val claimed = Bingo.LINES.indices.filter { db.bool("packref:bingo:$ws:$it") }.toSet()
        return BingoState(ws, cells, have, Bingo.lines(done), claimed, done.all { it })
    }

    /** Claims every finished line (and a full card) that hasn't paid out yet. */
    @Synchronized
    fun claimBingo(games: Map<Int, GameView>): Rewards {
        val before = totalXp()
        val b = bingo(games)
        var xp = 0; var packs = 0
        for (l in b.lines) if (grantPacks(Bingo.LINE_PACKS, "bingo:${b.week}:$l")) {
            packs += Bingo.LINE_PACKS; xp += award("bingo", "bingo:${b.week}:$l", Bingo.LINE_XP, label = "Bingo line"); log("bingo")
        }
        if (b.full && grantPacks(Bingo.FULL_PACKS, "bingo:${b.week}:full")) {
            packs += Bingo.FULL_PACKS; xp += award("bingo", "bingo:${b.week}:full", Bingo.FULL_XP, label = "Full Bingo card"); log("bingo_full")
        }
        val r = evaluate(games, before + xp)
        r.xp += xp; r.packs += packs
        r.levelBefore = Gamify.levelFor(before).level
        r.levelAfter = level().level
        return r
    }

    /** New achievements earned in a game: 10 XP each (up to 10 at a time), logged for quests, Bingo and trophies. */
    fun achievementsUnlocked(appid: Int, n: Int, nowAchieved: Int, name: String): Int {
        val xp = award("ach_unlock", "ach:$appid:$nowAchieved", 10 * minOf(n, 10), appid, label = "$n new achievement${if (n > 1) "s" else ""} in $name")
        if (xp > 0) log("ach_unlock", appid, mapOf("n" to n))   // counted once, even if two checks race
        return xp
    }

    fun adventOpened(year: Int): Set<Int> = (1..Advent.DOORS).filter { db.bool("advent:$year:$it") }.toSet()

    /** Opens a door (once). Returns the gift, or null if it's locked or already open. Shards are handed out by the caller's repo. */
    @Synchronized
    fun openAdvent(day: Int, today: LocalDate = LocalDate.now(zone)): Advent.Gift? {
        val key = "advent:${today.year}:$day"
        if (!Advent.unlocked(day, today) || db.bool(key)) return null
        db.set(key, true)
        val g = Advent.gift(day)
        when (g) {
            is Advent.Gift.Xp -> award("advent", key, g.amount, label = "Advent door $day")
            is Advent.Gift.Packs -> grantPacks(g.n, key)
            is Advent.Gift.Shards -> db.addInt("shards_spent", -(g.n))
        }
        log("advent")
        return g
    }

    fun readyQuestRefs(games: Map<Int, GameView>) = questStates(games).filter { it.done && !it.claimed }.map { it.ref }.toSet()

    fun canSwap(today: LocalDate = LocalDate.now(zone)) = db.strList("quest_skip:$today").isEmpty()

    fun swapQuest(id: String, today: LocalDate = LocalDate.now(zone)): Boolean {
        if (!canSwap(today) || id == "any_session") return false
        db.setStrs("quest_skip:$today", listOf(id))
        return true
    }

    /** Award quests? No: you tap to claim them (that's the fun part). Badges are automatic. */
    fun evaluate(games: Map<Int, GameView>, xpBefore: Int? = null): Rewards {
        val r = Rewards(levelBefore = Gamify.levelFor(xpBefore ?: totalXp()).level)
        // Up to three passes (a new trophy can unlock another); stop as soon as nothing new appears.
        for (pass in 0 until 3) {
            val t = totals(games)
            val have = earnedBadges().keys
            val new = Gamify.BADGES.filter { it.id !in have && Gamify.badgeEarned(it, t) }
            if (new.isEmpty()) break
            for (b in new) {
                db.exec("INSERT OR IGNORE INTO badges(id, earned_at) VALUES(?,?)", b.id, now())
                r.xp += award("badge", "badge:${b.id}", b.xp, label = b.name)
                r.badges += b
                grantPacks(1, "badge:${b.id}")
                r.packs += 1
            }
        }
        r.levelAfter = level().level
        if (r.leveledUp) {
            for (l in (r.levelBefore + 1)..r.levelAfter) if (grantPacks(1, "level:$l")) r.packs += 1
        }
        return r
    }

    fun claim(games: Map<Int, GameView>, st: QuestState): Rewards {
        val before = totalXp()
        if (!st.done) return Rewards(levelBefore = Gamify.levelFor(before).level, levelAfter = Gamify.levelFor(before).level)
        val got = award("quest", st.ref, st.quest.xp, label = "Quest: ${st.quest.title}")
        val r = evaluate(games, before + got)
        if (got > 0) r.quests += st.quest
        r.xp += got
        r.levelBefore = Gamify.levelFor(before).level
        r.levelAfter = level().level
        return r
    }

    /** Log an activity, give its XP, then check badges. */
    fun record(games: Map<Int, GameView>, kind: String, appid: Int? = null, ref: String? = null, meta: Map<String, Int> = emptyMap(),
               label: String = "", xpKind: String? = null): Rewards {
        val before = totalXp()
        log(kind, appid, meta)
        val got = if (xpKind != null || kind in Gamify.XP) award(xpKind ?: kind, ref ?: "$kind:$appid:${System.nanoTime()}", appid = appid, label = label) else 0
        // Card packs: every finished session and every new discovery earns one.
        val packs = when (kind) {
            "session_done" -> if (grantPacks(1, "pack:${ref ?: System.nanoTime()}")) 1 else 0
            "discovery" -> if (grantPacks(1, "pack:disc:$appid")) 1 else 0
            else -> 0
        }
        val r = evaluate(games, before)
        r.xp += got
        r.packs += packs
        r.levelBefore = Gamify.levelFor(before).level
        r.levelAfter = level().level
        return r
    }

    fun earnedBadges(): Map<String, Long> = db.query("SELECT id, earned_at FROM badges") { it.getString(0) to it.getLong(1) }.toMap()

    fun nextBadge(games: Map<Int, GameView>): Triple<Gamify.Badge, Int, Int>? {
        val t = totals(games)
        val have = earnedBadges().keys
        return Gamify.BADGES.filter { it.id !in have }.map { b -> Gamify.badgeProgress(b, t).let { Triple(b, it.first, it.second) } }
            .maxByOrNull { it.second.toDouble() / it.third }
    }

    // ------------------------------------------------------------------ card packs
    fun packsAvailable(): Int = db.int("packs_available", 0)

    /** Each grant has a unique ref, so the same reward can't give two packs. */
    /** Adds packs under the same lock as granting and opening them. */
    @Synchronized
    fun addPacks(n: Int) { db.set("packs_available", packsAvailable() + n) }

    @Synchronized
    fun grantPacks(n: Int, ref: String): Boolean {
        val key = "packref:$ref"
        if (db.bool(key)) return false
        db.set(key, true)
        db.set("packs_available", packsAvailable() + n)
        return true
    }

    @Synchronized
    fun usePack(): Boolean {
        val n = packsAvailable()
        if (n <= 0) return false
        db.set("packs_available", n - 1)
        return true
    }

    fun recentXp(limit: Int = 6): List<Pair<String, Int>> = db.query(
        "SELECT label, kind, amount FROM xp_events ORDER BY at DESC, id DESC LIMIT ?", limit,
    ) { (it.getStringOrNull(0)?.takeIf { s -> s.isNotBlank() } ?: KIND_LABEL[it.getString(1)] ?: it.getString(1)) to it.getInt(2) }

    fun weekRecap(today: LocalDate = LocalDate.now(zone)): Triple<Int, Int, Int>? {
        val ws = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val start = Logic.dayStart(ws.minusDays(7), zone)
        val end = Logic.dayStart(ws, zone)
        val xp = db.long("SELECT COALESCE(SUM(amount),0) FROM xp_events WHERE at>=? AND at<?", start, end).toInt()
        if (xp == 0) return null
        val sessions = db.long("SELECT COUNT(*) FROM activity WHERE kind='session_start' AND at>=? AND at<?", start, end).toInt()
        val games = db.long("SELECT COUNT(DISTINCT appid) FROM activity WHERE kind IN ('session_start','played','discovery') AND at>=? AND at<?", start, end).toInt()
        return Triple(xp, sessions, games)
    }

    fun recentMood(n: Int = 3): Double? {
        val v = db.query("SELECT COALESCE(mood_after, mood_before) FROM sessions WHERE COALESCE(mood_after, mood_before) IS NOT NULL ORDER BY started_at DESC LIMIT ?", n) { it.getInt(0) }
        return if (v.size >= 2) v.average() else null
    }

    companion object {
        /** 2 s: long enough to share one total between all of Today's cards, short enough that nothing looks stale. */
        const val XP_TTL_MS = 2000L
        val PLAY_KINDS = setOf("session_start", "played", "discovery", "comeback")
        val KIND_LABEL = mapOf(
            "session_start" to "Started a session", "session_done" to "Finished a session", "mood" to "Mood check-in",
            "played" to "Played a game", "discovery" to "New discovery", "finished" to "Finished a game",
            "organize" to "Sorted your library", "milestone" to "Achievement milestone", "comeback" to "Comeback",
            "quest" to "Quest complete", "badge" to "New trophy", "welcome" to "Welcome bonus", "lucky" to "Lucky bonus",
            "plan_kept" to "Kept a plan", "goal" to "Finished a goal",
        )
        fun now() = System.currentTimeMillis() / 1000
        private fun metaInt(meta: String?, key: String): Int? = meta?.let {
            runCatching { (Json.parseToJsonElement(it) as JsonObject)[key]?.let { m -> (m as JsonPrimitive).intOrNull } }.getOrNull()
        }

        private fun minutesOf(meta: String?): Int? = meta?.let {
            runCatching { (Json.parseToJsonElement(it) as JsonObject)["minutes"]?.let { m -> (m as JsonPrimitive).intOrNull } }.getOrNull()
        }

        fun genreDiscovery(games: List<GameView>): List<Triple<String, Int, Int>> = games
            .filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS && it.group != Genres.UNSORTED }
            .groupBy { it.group }.map { (k, v) -> Triple(k, v.count { it.playtime > 0 }, v.size) }
            .sortedWith(compareBy({ -it.third }, { it.first }))

        fun libraryExplored(games: List<GameView>): Pair<Int, Int> {
            val pool = games.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS }
            return pool.count { it.playtime > 0 } to pool.size
        }
    }
}

data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
