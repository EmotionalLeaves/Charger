package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.Everything
import com.emotionalleaves.gamelibrary.domain.Everything.Doc
import com.emotionalleaves.gamelibrary.domain.Everything.Kind
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The "Search everything" index: every game, note, journal entry, achievement, news post, collection, wishlist item,
 * suggestion and setting as one list of [Doc]s, with their text folded once. Built off the main thread from a few
 * queries (one per kind, never one per game), and cached until the library or something it indexes changes
 * ([Db.indexStamp]: pinning a game or marking news seen doesn't count), so opening search again is instant and typing
 * only ever scans prepared strings. A rebuild reuses what didn't change: games that are the same, and each game's
 * achievements until they're fetched again (parsing those is most of the work).
 */
object SearchIndex {
    /** The index, plus the store items behind wishlist/suggestion results (for their price sheet). */
    class Built(val index: Everything.Index, val store: Map<Int, StoreHit>) {
        /** Reused by the next build (kept with the index, so the phone can let both go together). */
        internal var games: Map<Int, Pair<GameView, Doc>> = emptyMap()
        internal var achievements: Map<Int, AchDocs> = emptyMap()
    }

    /** One game's achievements as docs, for the saved answer [stamp] and the game's [name] (it's in their sub line). */
    internal class AchDocs(val stamp: AchStamp, val name: String, val docs: List<Doc>)
    /** When a game's achievements were saved, and how many (earned and in all): a new answer changes it. */
    internal data class AchStamp(val fetchedAt: Long, val achieved: Int, val total: Int)

    private class Key(val games: List<GameView>, val stamp: Int, val extra: Int)
    /** Soft: a big index (thousands of achievements) is let go when the phone needs the memory, and simply rebuilt. */
    @Volatile private var cache: java.lang.ref.SoftReference<Pair<Key, Built>>? = null

    /** Achievement docs parsed so far by [build] in this process (tests: a rebuild only parses what changed). */
    @Volatile var parsedAchievementGames = 0
        private set

    /**
     * The index for this library, from the cache when nothing it holds changed. [extra]: docs only the screens know
     * (the app's features). Reads the database: call off the main thread.
     */
    fun get(repo: Repo, games: List<GameView>, extra: List<Doc> = emptyList()): Built {
        // Read first: a write while this builds moves it again, and the next call builds once more.
        val stamp = repo.db.indexStamp
        val last = cache?.get()
        if (last != null) {
            val (k, b) = last
            if (k.stamp == stamp && k.extra == extra.size && (k.games === games || k.games == games)) return b
        }
        return build(repo, games, extra, last?.second).also { cache = java.lang.ref.SoftReference(Key(games, stamp, extra.size) to it) }
    }

    /** The last index built, whatever it was built from: shown at once while a fresh one is made. */
    fun peek(): Built? = cache?.get()?.second

    /** [Doc.ref] of a smart collection's result: this, then its id. */
    const val SMART_REF = "smart:"

    /** Forgets the cached index (tests). */
    fun clear() { cache = null }

    private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy")
    private fun day(at: Long) = Instant.ofEpochSecond(at).atZone(ZoneId.systemDefault()).format(DAY)

    /** Builds the index; [prev]: an earlier build whose unchanged parts are reused. */
    fun build(repo: Repo, games: List<GameView>, extra: List<Doc> = emptyList(), prev: Built? = null): Built {
        val db = repo.db
        val byId = games.associateBy { it.appid }
        val docs = ArrayList<Doc>(games.size * 2 + 256)
        docs += extra
        val tagCounts = HashMap<String, Int>()

        // Games: the name first, then its genre, tags and status (so "cozy", "co-op" or "playing" find games too).
        val prevGames = prev?.games.orEmpty()
        val gameDocs = HashMap<Int, Pair<GameView, Doc>>(games.size * 2)
        for (g in games) {
            val tags = g.tags.take(12)
            for (t in tags.take(8)) tagCounts[t] = (tagCounts[t] ?: 0) + 1
            val doc = prevGames[g.appid]?.takeIf { it.first == g }?.second ?: run {
                val sub = listOfNotNull(g.status?.takeIf { it != "Backlog" }, if (g.playtime > 0) Logic.fmtHours(g.playtime) else "Not started", g.group.takeIf { it.isNotBlank() })
                    .joinToString(" · ")
                Doc(Kind.GAME, g.name, sub, "${g.group} ${tags.joinToString(" ")} ${g.status.orEmpty()}", g.appid, g.playtime.toLong(), g.appid.toString())
            }
            gameDocs[g.appid] = g to doc
            docs += doc
        }

        // Settings rows (a fixed list).
        for (s in Everything.SETTINGS) docs += Doc(Kind.SETTING, s.title, "Settings · ${s.section}", "${s.words} ${s.section}", ref = s.id, image = s.emoji)

        // Your notes on games.
        val noteTexts = ArrayList<String>()
        runCatching {
            db.query("SELECT appid, notes FROM user_game WHERE notes IS NOT NULL AND TRIM(notes) != ''") { it.getInt(0) to it.getString(1) }
        }.getOrDefault(emptyList()).forEach { (a, n) ->
            val g = byId[a] ?: return@forEach
            noteTexts += n
            docs += Doc(Kind.NOTE, n, "Your note on ${g.name}", g.name, a, g.lastPlayed, "note:$a")
        }

        // 🎯 Goals: open ones first (the starred next step above all), then finished ones.
        runCatching { repo.goals.all() }.getOrDefault(emptyList()).groupBy { it.appid }.forEach { (a, l) ->
            val g = byId[a] ?: return@forEach
            val next = com.emotionalleaves.gamelibrary.domain.Goals.nextUp(l)?.id
            val parents = l.associateBy { it.id }
            for (x in l) {
                val where = x.parentId?.let { parents[it]?.text }?.let { "step of “$it”" }
                val sub = listOfNotNull(g.name, if (x.done) "✓ done" else if (x.id == next) "★ next up" else null, where).joinToString(" · ")
                docs += Doc(Kind.GOAL, x.text, sub, g.name, a, if (x.done) x.doneAt ?: 0L else if (x.id == next) 4_000_000_000L else 3_000_000_000L - x.pos, "goal:${x.id}")
            }
        }

        // 📸 Memories you gave a caption (the picture is the result's thumbnail).
        runCatching { repo.memories.all() }.getOrDefault(emptyList()).forEach { m ->
            if (m.caption.isBlank()) return@forEach
            val g = byId[m.appid] ?: return@forEach
            docs += Doc(Kind.MEMORY, m.caption, "${g.name} · ${day(m.takenAt)}", g.name, m.appid, m.takenAt, "memory:${m.id}",
                image = repo.memories.file(m.thumb).path)
        }

        // Play journal: sessions where you wrote where you left off.
        runCatching {
            db.query("SELECT id, appid, started_at, note FROM sessions WHERE note IS NOT NULL AND TRIM(note) != '' ORDER BY started_at DESC LIMIT 5000") {
                Triple(it.getLong(0), it.getInt(1), it.getLong(2)) to it.getString(3)
            }
        }.getOrDefault(emptyList()).forEach { (t, note) ->
            val (id, a, at) = t
            val name = byId[a]?.name ?: "A game"
            noteTexts += note
            docs += Doc(Kind.JOURNAL, note, "$name · ${day(at)}", name, a, at, "session:$id")
        }

        // Achievements, earned or not (names and descriptions), from what's saved: no network. Each game's list is parsed
        // again only when it was fetched again (or the game was renamed); the rest come from the last build.
        val prevAch = prev?.achievements.orEmpty()
        val achDocs = HashMap<Int, AchDocs>()
        // Only small columns here: the lists themselves are read just for the games that need parsing.
        val stamps = runCatching {
            db.query("SELECT appid, fetched_at, achieved, total FROM achievements WHERE detail IS NOT NULL") {
                it.getInt(0) to AchStamp(it.getLong(1), it.getInt(2), it.getInt(3)) }
        }.getOrDefault(emptyList())
        val stampOf = stamps.toMap()
        val todo = ArrayList<Int>()
        for ((a, st) in stamps) {
            val g = byId[a] ?: continue
            val p = prevAch[a]
            if (p != null && p.stamp == st && p.name == g.name) achDocs[a] = p else todo += a
        }
        if (todo.isNotEmpty()) {
            val want = todo.toHashSet()
            val rows = runCatching {
                if (todo.size > 200) db.query("SELECT appid, detail FROM achievements WHERE detail IS NOT NULL AND detail != '[]'") {
                    it.getInt(0) to it.getString(1) }.filter { it.first in want }
                else todo.chunked(200).flatMap { part ->
                    db.query("SELECT appid, detail FROM achievements WHERE detail IS NOT NULL AND detail != '[]' AND appid IN (${part.joinToString(",")})") {
                        it.getInt(0) to it.getString(1) }
                }
            }.getOrDefault(emptyList())
            for ((a, detail) in rows) {
                val g = byId[a] ?: continue
                val st = stampOf[a] ?: continue
                achDocs[a] = AchDocs(st, g.name, achievementDocs(a, g.name, detail))
                parsedAchievementGames++
            }
            // Lists that are empty ('[]') hold nothing to find: remembered as such, so they aren't read again.
            for (a in todo) if (a !in achDocs) achDocs[a] = AchDocs(stampOf.getValue(a), byId.getValue(a).name, emptyList())
        }
        for ((a, _) in stamps) achDocs[a]?.let { docs += it.docs }

        // Game news: the developers' posts that are saved (the last few per game).
        val news = runCatching { repo.news.since(0) }.getOrDefault(emptyList())
        for (n in news) {
            val name = byId[n.appid]?.name ?: continue
            docs += Doc(Kind.NEWS, n.title, "$name · ${n.kind.label} · ${day(n.at)}", n.kind.label, n.appid, n.at, "${n.gid}\n${n.url}", detail = n.preview)
        }

        // Your collections.
        runCatching { repo.collections() }.getOrDefault(LinkedHashMap()).entries.forEachIndexed { i, (name, ids) ->
            val inLib = ids.filter { it in byId }
            docs += Doc(Kind.COLLECTION, name, "${inLib.size} game${if (inLib.size == 1) "" else "s"}", "collection", inLib.firstOrNull() ?: 0, -i.toLong(), name)
        }
        // ✨ Smart collections (they fill themselves): found by name, and by "smart". [Doc.ref] "smart:<id>", [Doc.image] its emoji.
        runCatching {
            val smart = repo.smart.all()
            val inEach = if (smart.isEmpty()) emptyMap() else repo.smart.results(games)
            smart.forEachIndexed { i, s ->
                val n = inEach[s.id].orEmpty()
                docs += Doc(Kind.COLLECTION, s.name, "✨ Smart collection · ${n.size} game${if (n.size == 1) "" else "s"}", "collection smart ${s.emoji}",
                    n.firstOrNull()?.appid ?: 0, -(1000L + i), SMART_REF + s.id, image = s.emoji)
            }
        }

        // Wishlist (when the store is connected) and suggested games.
        val store = HashMap<Int, StoreHit>()
        runCatching { repo.wishlist() }.getOrDefault(emptyList()).forEach { h ->
            if (h.appid in store || h.name.isBlank()) return@forEach
            store[h.appid] = h
            val price = listOfNotNull(h.priceText.takeIf { it.isNotBlank() }, if (h.discount > 0) "−${h.discount}%" else null).joinToString(" ")
            docs += Doc(Kind.STORE, h.name, listOf("On your wishlist", price).filter { it.isNotBlank() }.joinToString(" · "), "wishlist", h.appid,
                2_000_000L + h.discount, h.appid.toString())
        }
        runCatching { repo.recs() }.getOrDefault(emptyList()).forEach { r ->
            val h = r.hit
            if (h.appid in store || h.appid in byId || h.name.isBlank()) return@forEach
            store[h.appid] = h
            val because = r.because.take(2).joinToString(", ")
            docs += Doc(Kind.STORE, h.name, if (because.isEmpty()) "Suggested for you" else "Suggested · you like $because", "suggested ${r.because.joinToString(" ")}",
                h.appid, (r.score * 1000).toLong(), h.appid.toString())
        }

        val ideas = Everything.suggestions(tagCounts, noteTexts, news.any { it.appid in byId })
        return Built(Everything.Index(docs, ideas), store).also { it.games = gameDocs; it.achievements = achDocs }
    }

    /** One game's saved achievement list ([detail], JSON) as docs. */
    private fun achievementDocs(a: Int, gameName: String, detail: String): List<Doc> {
        val arr = runCatching { Json.parseToJsonElement(detail) as JsonArray }.getOrNull() ?: return emptyList()
        val out = ArrayList<Doc>(arr.size)
        arr.forEachIndexed { i, e ->
            val o = e as? JsonObject ?: return@forEachIndexed
            fun s(k: String) = (o[k] as? JsonPrimitive)?.content.orEmpty()
            val name = s("name").ifBlank { return@forEachIndexed }
            val got = s("achieved") == "true"
            val at = s("at").toLongOrNull() ?: 0L
            val pct = s("pct").toFloatOrNull() ?: -1f
            val sub = when {
                got && at > 0 -> "$gameName · ✓ earned ${day(at)}"
                got -> "$gameName · ✓ earned"
                pct >= 0f -> "$gameName · ${if (pct < 1f) "under 1" else pct.toInt().toString()}% of players have it"
                else -> gameName
            }
            // Earned ones first (newest first), then the ones most players have (the easiest to get next).
            val weight = if (got) 4_000_000_000L + at else (pct * 1000).toLong()
            // Not searchable by the game's name: "hades" would otherwise list every Hades achievement under the game itself.
            out += Doc(Kind.ACH, name, sub, "", a, weight, "ach:$a:$i", s("icon"), s("desc"))
        }
        return out
    }
}

/**
 * Pins a game to the front of Up next, or unpins it (at most [com.emotionalleaves.gamelibrary.ui.screens.UP_NEXT_MAX],
 * the same rule as the long-press menu and Showdown). Returns true when it's now pinned. Off the main thread.
 */
@Synchronized
fun Repo.toggleUpNext(appid: Int): Boolean {
    val lst = db.intList("up_next").toMutableList()
    val pinned = appid !in lst
    if (pinned) lst.add(0, appid) else lst.remove(appid)
    db.setInts("up_next", lst.take(com.emotionalleaves.gamelibrary.ui.screens.UP_NEXT_MAX))
    bump()
    return pinned
}
