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
 * queries (one per kind, never one per game), and cached until the library or [Repo.version] changes, so opening search
 * again is instant and typing only ever scans prepared strings.
 */
object SearchIndex {
    /** The index, plus the store items behind wishlist/suggestion results (for their price sheet). */
    class Built(val index: Everything.Index, val store: Map<Int, StoreHit>)

    private class Key(val games: List<GameView>, val version: Int, val extra: Int)
    /** Soft: a big index (thousands of achievements) is let go when the phone needs the memory, and simply rebuilt. */
    @Volatile private var cache: java.lang.ref.SoftReference<Pair<Key, Built>>? = null

    /**
     * The index for this library and [version], from the cache when nothing changed. [extra]: docs only the screens know
     * (the app's features). Reads the database: call off the main thread.
     */
    fun get(repo: Repo, games: List<GameView>, version: Int, extra: List<Doc> = emptyList()): Built {
        cache?.get()?.let { (k, b) -> if (k.games === games && k.version == version && k.extra == extra.size) return b }
        return build(repo, games, extra).also { cache = java.lang.ref.SoftReference(Key(games, version, extra.size) to it) }
    }

    /** The last index built, whatever it was built from: shown at once while a fresh one is made. */
    fun peek(): Built? = cache?.get()?.second

    /** Forgets the cached index (tests). */
    fun clear() { cache = null }

    private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy")
    private fun day(at: Long) = Instant.ofEpochSecond(at).atZone(ZoneId.systemDefault()).format(DAY)

    fun build(repo: Repo, games: List<GameView>, extra: List<Doc> = emptyList()): Built {
        val db = repo.db
        val byId = games.associateBy { it.appid }
        val docs = ArrayList<Doc>(games.size * 2 + 256)
        docs += extra
        val tagCounts = HashMap<String, Int>()

        // Games: the name first, then its genre, tags and status (so "cozy", "co-op" or "playing" find games too).
        for (g in games) {
            val tags = g.tags.take(12)
            for (t in tags.take(8)) tagCounts[t] = (tagCounts[t] ?: 0) + 1
            val sub = listOfNotNull(g.status?.takeIf { it != "Backlog" }, if (g.playtime > 0) Logic.fmtHours(g.playtime) else "Not started", g.group.takeIf { it.isNotBlank() })
                .joinToString(" · ")
            docs += Doc(Kind.GAME, g.name, sub, "${g.group} ${tags.joinToString(" ")} ${g.status.orEmpty()}", g.appid, g.playtime.toLong(), g.appid.toString())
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

        // Achievements, earned or not (names and descriptions), from what's saved: no network.
        runCatching {
            db.query("SELECT appid, detail FROM achievements WHERE detail IS NOT NULL AND detail != '[]'") { it.getInt(0) to it.getString(1) }
        }.getOrDefault(emptyList()).forEach { (a, detail) ->
            val g = byId[a] ?: return@forEach
            val arr = runCatching { Json.parseToJsonElement(detail) as JsonArray }.getOrNull() ?: return@forEach
            arr.forEachIndexed { i, e ->
                val o = e as? JsonObject ?: return@forEachIndexed
                fun s(k: String) = (o[k] as? JsonPrimitive)?.content.orEmpty()
                val name = s("name").ifBlank { return@forEachIndexed }
                val got = s("achieved") == "true"
                val at = s("at").toLongOrNull() ?: 0L
                val pct = s("pct").toFloatOrNull() ?: -1f
                val sub = when {
                    got && at > 0 -> "${g.name} · ✓ earned ${day(at)}"
                    got -> "${g.name} · ✓ earned"
                    pct >= 0f -> "${g.name} · ${if (pct < 1f) "under 1" else pct.toInt().toString()}% of players have it"
                    else -> g.name
                }
                // Earned ones first (newest first), then the ones most players have (the easiest to get next).
                val weight = if (got) 4_000_000_000L + at else (pct * 1000).toLong()
                // Not searchable by the game's name: "hades" would otherwise list every Hades achievement under the game itself.
                docs += Doc(Kind.ACH, name, sub, "", a, weight, "ach:$a:$i", s("icon"), s("desc"))
            }
        }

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
        return Built(Everything.Index(docs, ideas), store)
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
