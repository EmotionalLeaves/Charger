package com.emotionalleaves.gamelibrary.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File

/**
 * SQLite storage. The schema is the same one the first (Python) version of the app used, so its database
 * file is imported as-is on first launch: XP, trophies, notes, moods and settings all carry over.
 * Migrations are forward-only; never edit an old one.
 */
class Db(context: Context, name: String? = DB_NAME) : SQLiteOpenHelper(context, name, null, MIGRATIONS.size) {
    /** The app's context (for files that live beside the database, like 📸 Memories' pictures). */
    val appContext: Context = context.applicationContext ?: context

    override fun onConfigure(db: SQLiteDatabase) {
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) = runMigrations(db, 0)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = runMigrations(db, oldVersion)

    private fun runMigrations(db: SQLiteDatabase, from: Int) {
        for (i in from until MIGRATIONS.size) {
            MIGRATIONS[i].split(';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { db.execSQL(it) }
        }
    }

    val w: SQLiteDatabase get() = writableDatabase

    // ------------------------------------------------------------------ query helpers
    fun <T> query(sql: String, vararg args: Any?, row: (Cursor) -> T): List<T> =
        w.rawQuery(sql, args.map { it?.toString() }.toTypedArray()).use { c ->
            val out = ArrayList<T>(c.count)
            while (c.moveToNext()) out += row(c)
            out
        }

    fun <T> one(sql: String, vararg args: Any?, row: (Cursor) -> T): T? = query(sql, *args, row = row).firstOrNull()

    fun long(sql: String, vararg args: Any?): Long = one(sql, *args) { if (it.isNull(0)) 0L else it.getLong(0) } ?: 0L

    fun exec(sql: String, vararg args: Any?) { w.execSQL(sql, args.map { it }.toTypedArray()); noteWrite(sql) }

    fun insert(sql: String, vararg args: Any?): Long {
        noteWrite(sql)
        val st = w.compileStatement(sql)
        args.forEachIndexed { i, a ->
            when (a) {
                null -> st.bindNull(i + 1)
                is Int -> st.bindLong(i + 1, a.toLong())
                is Long -> st.bindLong(i + 1, a)
                is Boolean -> st.bindLong(i + 1, if (a) 1 else 0)
                is Double -> st.bindDouble(i + 1, a)
                else -> st.bindString(i + 1, a.toString())
            }
        }
        return st.executeInsert()
    }

    // ------------------------------------------------------------------ what "Search everything" indexes
    /**
     * Moves on every write to something the search index holds (the library, your notes and statuses, the play
     * journal, achievements, news, collections (smart ones too), the wishlist and suggestions), and on nothing else: pinning a game,
     * marking news seen or any other setting leaves it alone, so the index isn't rebuilt for them.
     */
    val indexStamp: Int get() = indexWrites.get()
    private val indexWrites = java.util.concurrent.atomic.AtomicInteger()
    private fun noteWrite(sql: String) {
        val m = WRITE_TARGET.find(sql) ?: return
        if (m.groupValues[1].lowercase() in INDEXED_TABLES) indexWrites.incrementAndGet()
    }
    private fun noteSetting(key: String) { if (key in INDEXED_SETTINGS) indexWrites.incrementAndGet() }

    inline fun tx(block: () -> Unit) {
        w.beginTransaction()
        var ok = false
        try { block(); w.setTransactionSuccessful(); ok = true } finally {
            w.endTransaction()
            if (!ok) clearSettingsCache()   // a rolled-back write mustn't linger in the cache
        }
    }

    // ------------------------------------------------------------------ settings (JSON values, like the old app)
    // Settings are read constantly by the UI (often on the main thread), so they're cached in memory after the first read.
    private val settingsCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val NONE = "\u0000none"
    fun clearSettingsCache() { snapshotLongKeys = null; settingsCache.clear() }

    /**
     * After [prewarm]: the keys whose values were too long to read then. Any other key not in the cache isn't in the
     * database at all, so reading it needs no query (at launch such a query waited behind the warm-up thread's work on
     * the one connection: up to 170 ms on the main thread before the first frame, measured on the emulator).
     */
    @Volatile private var snapshotLongKeys: Set<String>? = null

    fun getJson(key: String): JsonElement? {
        val raw = settingsCache.getOrPut(key) {
            val long = snapshotLongKeys
            if (long != null && key !in long) NONE else one("SELECT value FROM settings WHERE key=?", key) { it.getStringOrNull(0) } ?: NONE
        }
            .takeIf { it != NONE } ?: return null
        // Parsed once per value, not on every read (screens read settings constantly while building).
        val cached = parsedCache[key]
        if (cached != null && cached.first === raw) return cached.second
        val el = runCatching { Json.parseToJsonElement(raw) }.getOrElse { JsonPrimitive(raw) }.takeIf { it !is JsonNull }
        if (el != null) parsedCache[key] = raw to el
        return el
    }
    private val parsedCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, JsonElement>>()

    /**
     * Settings writes often run off the main thread now, so two quick taps can race. Readers see the newest value at
     * once (cache first), and whichever write finishes last makes sure the newest value is what's stored. No locks:
     * a lock here could deadlock against a transaction on another thread.
     */
    fun setJson(key: String, value: JsonElement) {
        val v = value.toString()
        val seq = settingsSeq.incrementAndGet()
        settingsLatest[key] = seq
        settingsCache[key] = v
        noteSetting(key)
        fun write(text: String) = w.insertWithOnConflict("settings", null, ContentValues().apply { put("key", key); put("value", text) }, SQLiteDatabase.CONFLICT_REPLACE)
        if (write(v) == -1L) { snapshotLongKeys = null; if (settingsLatest[key] == seq) settingsCache.remove(key); return }
        // A newer write for this key started meanwhile; if it finished first, ours just overwrote it — put the newest back.
        if (settingsLatest[key] != seq) settingsCache[key]?.let { write(it) }
    }
    private val settingsSeq = java.util.concurrent.atomic.AtomicLong()
    private val settingsLatest = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun str(key: String, default: String = ""): String = getJson(key)?.let { (it as? JsonPrimitive)?.content } ?: default
    fun int(key: String, default: Int = 0): Int = getJson(key)?.let { (it as? JsonPrimitive)?.intOrNull ?: (it as? JsonPrimitive)?.doubleOrNull?.toInt() } ?: default
    fun lng(key: String, default: Long = 0L): Long = getJson(key)?.let { (it as? JsonPrimitive)?.longOrNull ?: (it as? JsonPrimitive)?.doubleOrNull?.toLong() } ?: default
    fun bool(key: String, default: Boolean = false): Boolean = getJson(key)?.let { (it as? JsonPrimitive)?.booleanOrNull } ?: default
    fun intList(key: String): List<Int> = getJson(key)?.let { el ->
        runCatching { (el as kotlinx.serialization.json.JsonArray).mapNotNull { it.jsonPrimitive.intOrNull } }.getOrNull()
    } ?: emptyList()
    fun strList(key: String): List<String> = getJson(key)?.let { el ->
        runCatching { (el as kotlinx.serialization.json.JsonArray).map { it.jsonPrimitive.content } }.getOrNull()
    } ?: emptyList()

    fun set(key: String, value: String?) = setJson(key, if (value == null) JsonNull else JsonPrimitive(value))
    fun set(key: String, value: Int) = setJson(key, JsonPrimitive(value))

    /** Read-modify-write of an int setting as one step, so two features changing it at once can't overwrite each other. */
    fun addInt(key: String, delta: Int) = synchronized(intLock) { set(key, int(key) + delta) }
    private val intLock = Any()
    fun set(key: String, value: Long) = setJson(key, JsonPrimitive(value))
    fun set(key: String, value: Boolean) = setJson(key, JsonPrimitive(value))
    fun setInts(key: String, value: List<Int>) = setJson(key, kotlinx.serialization.json.JsonArray(value.map { JsonPrimitive(it) }))
    fun setStrs(key: String, value: List<String>) = setJson(key, kotlinx.serialization.json.JsonArray(value.map { JsonPrimitive(it) }))
    fun remove(key: String) {
        settingsLatest[key] = settingsSeq.incrementAndGet()
        w.execSQL("DELETE FROM settings WHERE key=?", arrayOf(key)); settingsCache.remove(key); noteSetting(key)
    }

    /**
     * Opens the database (running any migrations) and reads every small setting in one query, so the first screen
     * finds them in memory. Run off the main thread at launch, while the activity is still being set up.
     * A key written or removed meanwhile is left alone (the write already put the newest value in the cache).
     */
    fun prewarm() {
        val rows = query("SELECT key, value FROM settings WHERE length(value) <= $PREWARM_MAX_CHARS OR value IS NULL") { it.getString(0) to it.getStringOrNull(1) }
        for ((k, v) in rows) settingsCache.compute(k) { _, cur -> cur ?: if (settingsLatest.containsKey(k)) null else (v ?: NONE) }
        snapshotLongKeys = query("SELECT key FROM settings WHERE length(value) > $PREWARM_MAX_CHARS") { it.getString(0) }.toHashSet()
    }

    // ------------------------------------------------------------------ per-game user state
    data class UserGame(val appid: Int, val status: String?, val notes: String, val feel: Int?, val groupOverride: String?)

    fun userGame(appid: Int): UserGame = one("SELECT status, notes, feel, group_override FROM user_game WHERE appid=?", appid) {
        UserGame(appid, it.getStringOrNull(0), it.getStringOrNull(1) ?: "", if (it.isNull(2)) null else it.getInt(2), it.getStringOrNull(3))
    } ?: UserGame(appid, null, "", null, null)

    /** Returns the previous state, for undo. */
    fun updateUserGame(appid: Int, status: String? = KEEP, notes: String? = KEEP, feel: Int? = null, feelSet: Boolean = false,
                       groupOverride: String? = KEEP): UserGame {
        val before = userGame(appid)
        val s = if (status === KEEP) before.status else status
        val n = if (notes === KEEP) before.notes else notes
        val f = if (feelSet) feel else before.feel
        val g = if (groupOverride === KEEP) before.groupOverride else groupOverride
        val changed = if (status !== KEEP) System.currentTimeMillis() / 1000 else null
        exec(
            "INSERT INTO user_game(appid,status,notes,feel,group_override,status_changed) VALUES(?,?,?,?,?,?) " +
                "ON CONFLICT(appid) DO UPDATE SET status=excluded.status, notes=excluded.notes, feel=excluded.feel, " +
                "group_override=excluded.group_override, status_changed=COALESCE(excluded.status_changed, status_changed)",
            appid, s, n, f, g, changed,
        )
        return before
    }

    companion object {
        const val DB_NAME = "gamelibrary.db"
        /** Settings longer than this (cloud lists, suggestions) are read when first needed, not at launch. */
        const val PREWARM_MAX_CHARS = 2048
        @Suppress("StringShouldBeRawString") val KEEP: String = String(charArrayOf('\u0000'))

        /** The table a write statement changes ("INSERT OR REPLACE INTO news(...)" → news). */
        private val WRITE_TARGET = Regex("^\\s*(?:INSERT(?:\\s+OR\\s+\\w+)?\\s+INTO|REPLACE\\s+INTO|UPDATE(?:\\s+OR\\s+\\w+)?|DELETE\\s+FROM)\\s+(\\w+)",
            RegexOption.IGNORE_CASE)
        /** Tables behind the search index (settings: only a restore writes those with SQL, and it may change anything). */
        private val INDEXED_TABLES = setOf("games", "user_game", "sessions", "achievements", "news", "settings", "goals", "memories")
        /** Settings behind the search index. */
        private val INDEXED_SETTINGS = setOf("collections", SmartStore.KEY, "wishlist_items", "recs")

        val MIGRATIONS = listOf(
            // 1: first schema (identical to the Python app's)
            """
            CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT);
            CREATE TABLE IF NOT EXISTS games (appid INTEGER PRIMARY KEY, name TEXT NOT NULL, playtime_forever INTEGER NOT NULL DEFAULT 0,
                playtime_2weeks INTEGER NOT NULL DEFAULT 0, rtime_last_played INTEGER NOT NULL DEFAULT 0, img_icon_url TEXT,
                has_stats INTEGER NOT NULL DEFAULT 0, first_seen INTEGER NOT NULL, last_seen INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS appdetails (appid INTEGER PRIMARY KEY, fetched_at INTEGER NOT NULL, ok INTEGER NOT NULL DEFAULT 0,
                type TEXT, is_free INTEGER NOT NULL DEFAULT 0, short_description TEXT, header_image TEXT, genres TEXT, categories TEXT,
                tags TEXT, dlc TEXT);
            CREATE TABLE IF NOT EXISTS user_game (appid INTEGER PRIMARY KEY, status TEXT, notes TEXT, feel INTEGER, group_override TEXT,
                status_changed INTEGER);
            CREATE TABLE IF NOT EXISTS snapshots (id INTEGER PRIMARY KEY AUTOINCREMENT, appid INTEGER NOT NULL, taken_at INTEGER NOT NULL,
                playtime_forever INTEGER NOT NULL);
            CREATE INDEX IF NOT EXISTS idx_snap_app ON snapshots(appid, taken_at);
            CREATE TABLE IF NOT EXISTS sessions (id INTEGER PRIMARY KEY AUTOINCREMENT, appid INTEGER NOT NULL, started_at INTEGER NOT NULL,
                planned_min INTEGER NOT NULL DEFAULT 15, mood_before INTEGER, mood_after INTEGER, ended_at INTEGER);
            CREATE TABLE IF NOT EXISTS achievements (appid INTEGER PRIMARY KEY, fetched_at INTEGER NOT NULL, achieved INTEGER NOT NULL,
                total INTEGER NOT NULL, best_seen_pct INTEGER NOT NULL DEFAULT 0, detail TEXT);
            CREATE TABLE IF NOT EXISTS dlc_names (appid INTEGER PRIMARY KEY, parent INTEGER NOT NULL, name TEXT NOT NULL)
            """,
            // 2: official Steam store tags
            """
            CREATE TABLE IF NOT EXISTS store_tags (appid INTEGER PRIMARY KEY, fetched_at INTEGER NOT NULL, type TEXT,
                is_free INTEGER NOT NULL DEFAULT 0, tags TEXT)
            """,
            // 3: rewards
            """
            CREATE TABLE IF NOT EXISTS xp_events (id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, ref TEXT NOT NULL UNIQUE,
                amount INTEGER NOT NULL, appid INTEGER, label TEXT, at INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS activity (id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, appid INTEGER, at INTEGER NOT NULL,
                meta TEXT);
            CREATE INDEX IF NOT EXISTS idx_activity ON activity(kind, at);
            CREATE TABLE IF NOT EXISTS badges (id TEXT PRIMARY KEY, earned_at INTEGER NOT NULL)
            """,
            // 4: "where I left off" note per session
            "ALTER TABLE sessions ADD COLUMN note TEXT",
            // 5: card collection (native app)
            """
            CREATE TABLE IF NOT EXISTS cards (appid INTEGER PRIMARY KEY, copies INTEGER NOT NULL DEFAULT 1, foil INTEGER NOT NULL DEFAULT 0,
                first_at INTEGER NOT NULL, last_at INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS pack_log (id INTEGER PRIMARY KEY AUTOINCREMENT, opened_at INTEGER NOT NULL, cards TEXT NOT NULL)
            """,
            // 6: world map fog of war (regions explored)
            "CREATE TABLE IF NOT EXISTS world (region TEXT PRIMARY KEY, revealed_at INTEGER NOT NULL)",
            // 7: which games your Steam friends own (refreshed daily; never backed up, it's re-fetchable)
            """
            CREATE TABLE IF NOT EXISTS friends (steamid TEXT PRIMARY KEY, name TEXT NOT NULL, avatar TEXT NOT NULL, synced_at INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS friend_games (steamid TEXT NOT NULL, appid INTEGER NOT NULL, minutes INTEGER NOT NULL, PRIMARY KEY(steamid, appid));
            CREATE INDEX IF NOT EXISTS friend_games_app ON friend_games(appid)
            """,
            // 8: how long games usually take (SteamSpy median playtime of people who played), refreshed every couple of months
            "CREATE TABLE IF NOT EXISTS game_length (appid INTEGER PRIMARY KEY, median INTEGER NOT NULL, average INTEGER NOT NULL, fetched_at INTEGER NOT NULL)",
            // 9: indexes for frequent questions (activity by time, sessions by game and time)
            """
            CREATE INDEX IF NOT EXISTS activity_at ON activity(at);
            CREATE INDEX IF NOT EXISTS sessions_app_time ON sessions(appid, started_at)
            """,
            // 10: XP by kind and time (quests, Journey months, week recaps) and sessions by time (Today, moods)
            """
            CREATE INDEX IF NOT EXISTS xp_events_kind ON xp_events(kind);
            CREATE INDEX IF NOT EXISTS xp_events_at ON xp_events(at);
            CREATE INDEX IF NOT EXISTS sessions_started ON sessions(started_at);
            CREATE INDEX IF NOT EXISTS sessions_ended ON sessions(ended_at, started_at)
            """,
            // 11: price history for wishlist games and suggestions (a point when the price changes, at most daily otherwise)
            """
            CREATE TABLE IF NOT EXISTS prices (appid INTEGER NOT NULL, at INTEGER NOT NULL, price INTEGER NOT NULL, discount INTEGER NOT NULL DEFAULT 0);
            CREATE INDEX IF NOT EXISTS prices_app_at ON prices(appid, at)
            """,
            // 12: prune old prices by time without scanning the table
            "CREATE INDEX IF NOT EXISTS prices_at ON prices(at)",
            // 13: playtime history by time across all games (Today's "on this day" looks at three past weeks every visit), and
            // per game in time order; both carry the playtime, so the history is read from the index alone (measured ~10x faster)
            """
            CREATE INDEX IF NOT EXISTS snapshots_at ON snapshots(taken_at, appid, playtime_forever);
            CREATE INDEX IF NOT EXISTS snapshots_app_play ON snapshots(appid, taken_at, playtime_forever)
            """,
            // 14: game news (the developers' own Steam posts) and when each game was last checked. Re-fetchable, so never
            // backed up; a game's posts are replaced on each check.
            """
            CREATE TABLE IF NOT EXISTS news (gid TEXT PRIMARY KEY, appid INTEGER NOT NULL, at INTEGER NOT NULL, title TEXT NOT NULL,
                url TEXT NOT NULL, kind TEXT NOT NULL, preview TEXT NOT NULL);
            CREATE INDEX IF NOT EXISTS news_app_at ON news(appid, at);
            CREATE INDEX IF NOT EXISTS news_at ON news(at);
            CREATE TABLE IF NOT EXISTS news_checked (appid INTEGER PRIMARY KEY, checked_at INTEGER NOT NULL)
            """,
            // 15: 🎯 Goals, your own quest log per game (steps have a parent_id; one open goal per game can be "next").
            // AUTOINCREMENT: an id is never reused, so a new goal can't collide with the XP ref of a deleted one.
            """
            CREATE TABLE IF NOT EXISTS goals (id INTEGER PRIMARY KEY AUTOINCREMENT, appid INTEGER NOT NULL, parent_id INTEGER, text TEXT NOT NULL,
                pos INTEGER NOT NULL DEFAULT 0, done_at INTEGER, next INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL);
            CREATE INDEX IF NOT EXISTS goals_app ON goals(appid, parent_id, pos)
            """,
            // 16: 📸 Memories, pictures you added to a game (the files live in filesDir/memories; a row holds where, the
            // caption and the moment). AUTOINCREMENT: an id is never reused, so Undo can put a memory back as it was.
            """
            CREATE TABLE IF NOT EXISTS memories (id INTEGER PRIMARY KEY AUTOINCREMENT, appid INTEGER NOT NULL, file TEXT NOT NULL, thumb TEXT NOT NULL,
                caption TEXT, taken_at INTEGER NOT NULL, added_at INTEGER NOT NULL, w INTEGER NOT NULL DEFAULT 0, h INTEGER NOT NULL DEFAULT 0);
            CREATE INDEX IF NOT EXISTS memories_app ON memories(appid, taken_at);
            CREATE INDEX IF NOT EXISTS memories_at ON memories(taken_at)
            """,
        )

        /**
         * First launch of the native app: if the old Python app left its database behind, adopt it.
         * Flet kept it in a folder under the app's files dir; we search there and copy it into place.
         */
        fun importLegacy(context: Context): Boolean {
            val target = context.getDatabasePath(DB_NAME)
            if (target.exists()) return false
            val old = findLegacy(context.filesDir) ?: findLegacy(context.dataDir) ?: return false
            return runCatching {
                // Opening and closing folds any write-ahead log back into the main file.
                SQLiteDatabase.openDatabase(old.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.rawQuery("PRAGMA wal_checkpoint(FULL)", null).close() }
                target.parentFile?.mkdirs()
                old.copyTo(target, overwrite = false)
                true
            }.getOrDefault(false)
        }

        private fun findLegacy(dir: File?, depth: Int = 0): File? {
            if (dir == null || depth > 6 || !dir.isDirectory) return null
            val files = dir.listFiles() ?: return null
            files.firstOrNull { it.isFile && it.name == DB_NAME && !it.path.contains("/databases/") }?.let { return it }
            for (f in files) if (f.isDirectory && f.name != "databases") findLegacy(f, depth + 1)?.let { return it }
            return null
        }
    }
}

fun Cursor.getStringOrNull(i: Int): String? = if (isNull(i)) null else getString(i)
