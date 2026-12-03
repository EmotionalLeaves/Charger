package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.SmartCollections
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Kind
import com.emotionalleaves.gamelibrary.domain.SmartCollections.Smart
import java.time.LocalDate

/**
 * ✨ Smart collections: saved as one setting ([KEY], JSON), so backups and restores carry them like every other setting,
 * and the search index notices when they change. What's in each one is worked out off the main thread and remembered
 * until the library, anything else in the app ([Repo.version]), the rules, the cloud lists or the day changes, so
 * shelves, search and the wheel all share one evaluation.
 */
class SmartStore(private val repo: Repo) {
    private val db get() = repo.db

    /** Your smart collections, in the order you made them. Cheap: the setting is cached and parsed once per value. */
    fun all(): List<Smart> {
        val el = db.getJson(KEY)
        parsed?.let { (k, v) -> if (k === el) return v }
        return SmartCollections.fromJson(el).also { parsed = el to it }
    }
    @Volatile private var parsed: Pair<Any?, List<Smart>>? = null

    fun get(id: String): Smart? = all().firstOrNull { it.id == id }

    private fun write(list: List<Smart>) { db.setJson(KEY, SmartCollections.toJson(list)); repo.bump() }

    /** Saves [s] (replacing the one with its id, or adding it at the end). Returns it as saved. */
    @Synchronized
    fun save(s: Smart): Smart {
        val clean = s.copy(name = s.name.trim().take(40).ifEmpty { "Smart collection" })
        val list = all().toMutableList()
        val i = list.indexOfFirst { it.id == clean.id }
        if (i >= 0) list[i] = clean else list += clean
        write(list)
        return clean
    }

    /** Adds a ready-made one (once: tapping it again returns the one you already have). */
    @Synchronized
    fun addTemplate(key: String): Smart? {
        all().firstOrNull { it.template == key }?.let { return it }
        val t = SmartCollections.template(key)?.smart ?: return null
        val ids = all().map { it.id }
        return save(t.copy(id = if (t.id in ids) SmartCollections.newId(ids) else t.id))
    }

    /** Deletes one and returns where it was and what it was, so the toast can offer Undo. */
    @Synchronized
    fun delete(id: String): Pair<Int, Smart>? {
        val list = all().toMutableList()
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return null
        val gone = list.removeAt(i)
        write(list)
        return i to gone
    }

    @Synchronized
    fun restore(at: Int, s: Smart) {
        val list = all().filter { it.id != s.id }.toMutableList()
        list.add(at.coerceIn(0, list.size), s)
        write(list)
    }

    fun newId(): String = SmartCollections.newId(all().map { it.id })

    /** Reads only what the rules in [list] need (achievements, notes, goals, Up next, cloud lists). Off the main thread. */
    fun facts(list: List<Smart>, gfn: Map<Int, Long>? = null, boost: Set<Int>? = null, today: LocalDate = LocalDate.now()): SmartCollections.Facts {
        val needs = SmartCollections.needs(list)
        return SmartCollections.Facts(
            now = ProgressStore.now(), today = today,
            achPct = if (Kind.ACHIEVEMENTS in needs) db.query("SELECT appid, achieved, total FROM achievements WHERE total > 0") {
                it.getInt(0) to it.getInt(1) * 100 / it.getInt(2) }.toMap() else emptyMap(),
            upNext = if (Kind.UP_NEXT in needs) db.intList("up_next").toHashSet() else emptySet(),
            withNotes = if (Kind.NOTES in needs) db.query("SELECT appid FROM user_game WHERE notes IS NOT NULL AND TRIM(notes) != ''") { it.getInt(0) }.toHashSet() else emptySet(),
            withGoals = if (Kind.GOALS in needs) db.query("SELECT DISTINCT appid FROM goals WHERE done_at IS NULL") { it.getInt(0) }.toHashSet() else emptySet(),
            gfn = if (Kind.CLOUD in needs) (gfn ?: repo.gfnIds()).keys else emptySet(),
            boost = if (Kind.CLOUD in needs) boost ?: repo.boosteroidIds() else emptySet(),
            oldestSeen = repo.games.value.minOfOrNull { it.firstSeen } ?: 0,
        )
    }

    /** One evaluation, and what it was made from (compared by identity: the same lists are handed out until they change). */
    private class Key(val games: List<GameView>, val defs: List<Smart>, val version: Int, val day: Long, val gfn: Any?, val boost: Any?) {
        override fun equals(other: Any?) = other is Key && other.games === games && other.defs === defs && other.version == version &&
            other.day == day && other.gfn === gfn && other.boost === boost
        override fun hashCode() = System.identityHashCode(games) * 31 + version
    }
    private val cache = lruMap<Key, Map<String, List<GameView>>>(4)
    @Volatile private var last: Map<String, List<GameView>> = emptyMap()

    /**
     * What's in every smart collection, from [games] (the library as the caller shows it: cloud mode and play setup
     * already applied). [gfn]/[boost]: the cloud lists the screens already hold (read from the database when null and a
     * rule needs them). Call off the main thread; cached, so asking again for the same library is instant.
     */
    fun results(games: List<GameView>, gfn: Map<Int, Long>? = null, boost: Set<Int>? = null, today: LocalDate = LocalDate.now()): Map<String, List<GameView>> {
        val defs = all()
        val key = Key(games, defs, repo.version.value, today.toEpochDay(), gfn, boost)
        cache[key]?.let { return it.also { last = it } }
        val out = SmartCollections.evaluateAll(defs, games, facts(defs, gfn, boost, today))
        cache[key] = out
        last = out
        evaluations++
        return out
    }

    /** The games in one collection, from the last evaluation (memory only, never the database), or null. */
    fun peek(id: String): List<Int>? = last[id]?.map { it.appid }

    /** Evaluations actually run (tests: a second ask for the same library is a cache hit). */
    @Volatile var evaluations = 0
        private set

    companion object {
        const val KEY = "smart_collections"
    }
}
