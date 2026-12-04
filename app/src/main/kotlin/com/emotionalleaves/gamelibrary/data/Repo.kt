package com.emotionalleaves.gamelibrary.data

import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import com.emotionalleaves.gamelibrary.domain.Cards
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.Prices
import com.emotionalleaves.gamelibrary.domain.Setup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import kotlin.random.Random

/** Everything the screens need, in one place. All database and network work happens off the main thread. */
/** Friends whose libraries are checked each day; one quick API call each. */
const val MAX_FRIEND_LIBRARIES = 80

/** Bonus XP for earning the achievement you set as your target. */
const val TARGET_XP = 75

/** How long bumps are gathered before screens refresh. */
const val BUMP_COALESCE_MS = 150L

/** How many game pages' store answers (reviews, similar games) are kept in memory while the app is open. */
const val REMEMBERED_PAGES = 120

/** A small thread-safe cache that forgets the least recently used entry beyond [max]. */
internal fun <K, V> lruMap(max: Int): MutableMap<K, V> = java.util.Collections.synchronizedMap(object : LinkedHashMap<K, V>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?) = size > max
})

/** Shards that trade for one card pack. */
const val SHARDS_PER_PACK = 10

class Repo(val db: Db, steamClient: SteamClient? = null) {
    /** Made on first use: reading the key opens the database, and launch shouldn't wait for that on the main thread. */
    val steam: SteamClient by lazy { steamClient ?: SteamClient(db.str("steam_key")) }
    val progress = ProgressStore(db)
    val journey = JourneyStore(db, progress)
    val plans = PlanStore(db, progress)
    val news = NewsStore(db)
    val goals = GoalStore(db, progress)
    /** 📸 Memories (pictures you added to your games, kept on this phone). */
    val memories = MemoryStore(db) { java.io.File(db.appContext.filesDir, MemoryStore.FOLDER) }
    /** ✨ Smart collections (shelves that fill themselves from rules). */
    val smart = SmartStore(this)

    private val _games = MutableStateFlow<List<GameView>>(emptyList())
    val games: StateFlow<List<GameView>> = _games.asStateFlow()
    private val _version = MutableStateFlow(0)
    /** Bumps whenever anything changes, so screens can recompute cheaply. */
    val version: StateFlow<Int> = _version.asStateFlow()
    private val _syncing = MutableStateFlow(false)
    private val syncGate = java.util.concurrent.atomic.AtomicBoolean(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    val persona get() = db.str("persona")
    val avatar get() = db.str("avatar")
    val steamid get() = db.str("steamid")
    val hasAccount get() = db.str("steam_key").isNotEmpty() && steamid.isNotEmpty()

    /** Tells screens something changed. Bursts (startup does a dozen in a row) are merged into one refresh a moment later,
     *  so lists aren't rebuilt over and over while you scroll. */
    fun bump() {
        if (!bumpPending.compareAndSet(false, true)) return
        bumpScope.launch { kotlinx.coroutines.delay(BUMP_COALESCE_MS); bumpPending.set(false); _version.value++ }
    }
    private val bumpPending = java.util.concurrent.atomic.AtomicBoolean(false)
    private val bumpScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Default)
    /** The library by appid. The same map is handed out until the library changes (so caches keyed on it, like trophy totals, hold). */
    fun gameMap(): Map<Int, GameView> {
        val l = _games.value
        gameMapCache?.let { (k, m) -> if (k === l) return m }
        return l.associateBy { it.appid }.also { gameMapCache = l to it }
    }
    @Volatile private var gameMapCache: Pair<List<GameView>, Map<Int, GameView>>? = null
    fun game(appid: Int) = _games.value.firstOrNull { it.appid == appid }

    // ------------------------------------------------------------------ load
    suspend fun reload() = withContext(Dispatchers.IO) { _games.value = loadGames(); bump() }

    /**
     * The library, read on the warm-up thread while the app starts (see GameLibraryApp), so Today usually has your pick
     * in its very first frame instead of a moment later. Never replaces a library that's already there.
     */
    fun preloadGames() {
        if (_games.value.isNotEmpty()) return
        val g = loadGames()
        _games.compareAndSet(emptyList(), g)
    }

    private fun jlist(s: String?): List<String> = s?.let { fastStrings(it) ?: runCatching { (Json.parseToJsonElement(it) as JsonArray).map { e -> e.jsonPrimitive.content } }.getOrNull() } ?: emptyList()

    /** What a game's group depends on, exactly as stored. Same inputs, same answer: no need to parse and classify again. */
    private data class ClassifyKey(val name: String, val ok: Int?, val dType: String?, val dFree: Int, val genres: String?, val categories: String?,
                                   val dTags: String?, val override: String?, val sTags: String?, val sType: String?, val sFree: Int?)
    private class Classified(val key: ClassifyKey, val root: String, val group: String, val tags: List<String>, val setup: Int)
    /** The library is reloaded after every sync, status change and pass; most games haven't changed in between. */
    private val classified = java.util.concurrent.ConcurrentHashMap<Int, Classified>()

    fun loadGames(): List<GameView> = db.query(
        "SELECT g.appid, g.name, g.playtime_forever, g.rtime_last_played, g.first_seen, g.playtime_2weeks, " +
            "d.ok, d.type, d.is_free, d.genres, d.categories, d.tags, u.status, u.group_override, t.tags, t.type, t.is_free " +
            "FROM games g LEFT JOIN appdetails d ON d.appid=g.appid LEFT JOIN user_game u ON u.appid=g.appid " +
            "LEFT JOIN store_tags t ON t.appid=g.appid",
    ) { c ->
        val appid = c.getInt(0)
        val name = c.getString(1)
        val key = ClassifyKey(name, if (c.isNull(6)) null else c.getInt(6), c.getStringOrNull(7), if (c.isNull(8)) 0 else c.getInt(8), c.getStringOrNull(9),
            c.getStringOrNull(10), c.getStringOrNull(11), c.getStringOrNull(13), c.getStringOrNull(14), c.getStringOrNull(15), if (c.isNull(16)) null else c.getInt(16))
        val cl = classified[appid]?.takeIf { it.key == key } ?: classify(key).also { classified[appid] = it }
        GameView(appid, name, c.getInt(2), c.getLong(3), cl.root, cl.group, c.getStringOrNull(12), c.getLong(4), c.getInt(5), cl.tags, cl.setup)
    }.let { gs ->
        // Sorted by lower-case name, each name lowered once (not twice per comparison). Stable, like sortedBy.
        val keys = arrayOfNulls<String>(gs.size).also { k -> gs.forEachIndexed { i, g -> k[i] = g.name.lowercase() } }
        gs.indices.sortedBy { keys[it] }.map { gs[it] }
    }

    private fun classify(k: ClassifyKey): Classified {
        val name = k.name
        val ok = k.ok?.let { it == 1 }
        val stags = jlist(k.sTags)
        val tags = stags.ifEmpty { jlist(k.dTags) }
        val appType = (if (ok == true) k.dType else null)?.takeIf { it.isNotEmpty() } ?: k.sType ?: ""
        val isFree = if (ok == true) k.dFree == 1 else (k.sFree != null && k.sFree == 1)
        val override = k.override
        // Parsed once here and shared: the group and the play setups (sofa, phone, together) both read them.
        val cats = if (ok == true) jlist(k.categories) else null
        val (root, group) = if (ok == null && stags.isEmpty() && override.isNullOrEmpty()) {
            val r = Genres.rootFor(name)
            r to when (r) { Genres.ROOT_TOOLS -> Genres.toolSubgroup(name); Genres.ROOT_DEMOS -> "Demos & Prologues"; else -> Genres.UNSORTED }
        } else Genres.classify(name, appType, isFree, jlist(k.genres), cats ?: jlist(k.categories), tags, override)
        // Store details not in (or the store had none): unknown, so a setup filter ranks the game last instead of hiding it.
        return Classified(k, root, group, tags, Setup.flags(cats))
    }

    // ------------------------------------------------------------------ sync
    data class SyncResult(val ran: Boolean, val count: Int = 0, val hidden: Boolean = false, val error: SteamError? = null,
                          val gains: Map<Int, Int> = emptyMap(), val discoveries: List<Int> = emptyList(), val comebacks: List<Int> = emptyList())

    fun storeOwned(raw: kotlinx.serialization.json.JsonElement, now: Long = ProgressStore.now()): SyncResult {
        if (SteamParse.ownedHidden(raw)) return SyncResult(true, hidden = true)
        val games = SteamParse.owned(raw)
        val prev = db.query("SELECT appid, playtime_forever, rtime_last_played FROM games") { it.getInt(0) to (it.getInt(1) to it.getLong(2)) }.toMap()
        val last = db.query("SELECT appid, playtime_forever FROM snapshots s WHERE taken_at = (SELECT MAX(taken_at) FROM snapshots WHERE appid = s.appid)") {
            it.getInt(0) to it.getInt(1)
        }.toMap()
        val changed = Logic.snapshotRows(games.associate { it.appid to it.playtimeForever }, last)
        db.tx {
            for (g in games) {
                db.exec(
                    "INSERT INTO games(appid,name,playtime_forever,playtime_2weeks,rtime_last_played,img_icon_url,has_stats,first_seen,last_seen) " +
                        "VALUES(?,?,?,?,?,?,?,?,?) ON CONFLICT(appid) DO UPDATE SET name=excluded.name, playtime_forever=excluded.playtime_forever, " +
                        "playtime_2weeks=excluded.playtime_2weeks, rtime_last_played=excluded.rtime_last_played, has_stats=excluded.has_stats, last_seen=excluded.last_seen",
                    g.appid, g.name, g.playtimeForever, g.playtime2Weeks, g.lastPlayed, "", if (g.hasStats) 1 else 0, now, now,
                )
            }
            for ((a, p) in changed) db.exec("INSERT INTO snapshots(appid,taken_at,playtime_forever) VALUES(?,?,?)", a, now, p)
        }
        db.set("last_sync", now)
        val gains = changed.filter { (a, p) -> a in last && p > last.getValue(a) }.associate { (a, p) -> a to p - last.getValue(a) }
        val disc = games.filter { it.appid in prev && prev.getValue(it.appid).first == 0 && it.playtimeForever > 0 }.map { it.appid }
        val back = games.filter {
            val p = prev[it.appid]
            p != null && p.first > 0 && it.playtimeForever > p.first && p.second > 0 && it.lastPlayed - p.second > COMEBACK_GAP
        }.map { it.appid }
        return SyncResult(true, games.size, gains = gains, discoveries = disc, comebacks = back)
    }

    suspend fun sync(force: Boolean = false): SyncResult = withContext(Dispatchers.IO) {
        if (!hasAccount) return@withContext SyncResult(false)
        if (!force && ProgressStore.now() - db.lng("last_sync") < SYNC_GAP) return@withContext SyncResult(false, _games.value.size)
        // One sync at a time (launch and resume both ask for one).
        if (!syncGate.compareAndSet(false, true)) return@withContext SyncResult(false, _games.value.size)
        _syncing.value = true
        try {
            steam.apiKey = db.str("steam_key")
            val raw = try { steam.ownedRaw(steamid) } catch (e: SteamError) {
                db.set("key_problem", e.kind == "auth")
                return@withContext SyncResult(false, _games.value.size, error = e)
            }
            db.set("key_problem", false)
            val res = storeOwned(raw)
            db.set("library_hidden", res.hidden)
            runCatching { steam.summary(steamid) }.getOrNull()?.let { (n, a) -> if (n.isNotEmpty()) { db.set("persona", n); db.set("avatar", a) } }
            _games.value = loadGames()
            res
        } finally { _syncing.value = false; syncGate.set(false); bump() }
    }

    /** Play that happened outside the app still earns XP, packs and counts for quests. */
    fun syncRewards(res: SyncResult): Rewards {
        val day = LocalDate.now()
        val gm = gameMap()
        val total = Rewards(levelBefore = progress.level().level)
        fun merge(r: Rewards) { total.xp += r.xp; total.badges += r.badges; total.quests += r.quests; total.packs += r.packs; total.levelAfter = maxOf(total.levelAfter, r.levelAfter) }
        res.discoveries.forEach { merge(progress.record(gm, "discovery", it, "discovery:$it", label = "Discovered ${gm[it]?.name ?: "a game"}")) }
        res.comebacks.forEach { merge(progress.record(gm, "comeback", it, "comeback:$it:$day", label = "Back to ${gm[it]?.name ?: "a game"}")) }
        res.gains.keys.forEach { merge(progress.record(gm, "played", it, "played:$it:$day", label = "Played ${gm[it]?.name ?: "a game"}")) }
        total.levelAfter = maxOf(total.levelAfter, progress.level().level)
        return total
    }

    suspend fun tagsPass(): Int = withContext(Dispatchers.IO) {
        val now = ProgressStore.now()
        val todo = db.query("SELECT g.appid FROM games g LEFT JOIN store_tags t ON t.appid=g.appid WHERE t.appid IS NULL OR t.fetched_at < ? ORDER BY g.playtime_forever DESC", now - 30 * 86400) { it.getInt(0) }
        if (todo.isEmpty()) return@withContext 0
        val names = runCatching { steam.tagNames() }.getOrDefault(emptyMap())
        if (names.isEmpty()) return@withContext 0
        var done = 0
        for (chunk in todo.chunked(50)) {
            val items = runCatching { steam.storeItems(chunk, names) }.getOrNull() ?: break
            db.tx {
                for (a in chunk) {
                    val it = items[a] ?: StoreItem(emptyList(), "", false)
                    db.exec("INSERT INTO store_tags(appid,fetched_at,type,is_free,tags) VALUES(?,?,?,?,?) ON CONFLICT(appid) DO UPDATE SET " +
                        "fetched_at=excluded.fetched_at,type=excluded.type,is_free=excluded.is_free,tags=excluded.tags",
                        a, now, it.type, if (it.isFree) 1 else 0, JsonArray(it.tags.map { t -> JsonPrimitive(t) }).toString())
                }
            }
            done += chunk.size
        }
        _games.value = loadGames(); bump()
        done
    }

    /** Store details (descriptions, DLC), one game at a time, quietly. */
    suspend fun detailsPass() = withContext(Dispatchers.IO) {
        val todo = db.query("SELECT g.appid FROM games g LEFT JOIN appdetails d ON d.appid=g.appid WHERE d.appid IS NULL OR d.fetched_at < ? ORDER BY g.playtime_forever DESC",
            ProgressStore.now() - 30 * 86400) { it.getInt(0) }
        for (a in todo) {
            val d = try { steam.appDetails(a) } catch (e: SteamError) { if (e.kind == "offline") break; if ("slow" in (e.message ?: "")) kotlinx.coroutines.delay(60_000); continue }
            saveDetails(d)
        }
        if (todo.isNotEmpty()) { _games.value = loadGames(); bump() }
    }

    fun saveDetails(d: AppDetails) {
        fun arr(l: List<Any>) = JsonArray(l.map { JsonPrimitive(it.toString()) }).toString()
        db.exec("INSERT INTO appdetails(appid,fetched_at,ok,type,is_free,short_description,header_image,genres,categories,tags,dlc) VALUES(?,?,?,?,?,?,?,?,?,?,?) " +
            "ON CONFLICT(appid) DO UPDATE SET fetched_at=excluded.fetched_at,ok=excluded.ok,type=excluded.type,is_free=excluded.is_free," +
            "short_description=excluded.short_description,header_image=excluded.header_image,genres=excluded.genres,categories=excluded.categories,dlc=excluded.dlc",
            d.appid, ProgressStore.now(), if (d.ok) 1 else 0, d.type, if (d.isFree) 1 else 0, d.shortDescription, d.headerImage,
            arr(d.genres), arr(d.categories), "[]", JsonArray(d.dlc.map { JsonPrimitive(it) }).toString())
    }

    data class Details(val description: String, val dlc: List<Int>)

    fun details(appid: Int): Details? = db.one("SELECT short_description, dlc FROM appdetails WHERE appid=? AND ok=1", appid) {
        Details(it.getStringOrNull(0) ?: "", jlist(it.getStringOrNull(1)).mapNotNull { s -> s.toIntOrNull() })
    }

    fun dlcTotal(): Int = db.query("SELECT dlc FROM appdetails WHERE ok=1") { jlist(it.getStringOrNull(0)).size }.sum()

    // ------------------------------------------------------------------ achievements
    data class AchState(val achieved: Int, val total: Int, val items: List<Achievement>, val milestone: Int?, val unlocked: Int = 0, val xp: Int = 0,
                        val rewards: Rewards? = null, val newOnes: List<Achievement> = emptyList())

    private val achLock = kotlinx.coroutines.sync.Mutex()

    /**
     * What's saved for a game's achievements, read straight away (no network, no waiting behind a background check
     * that holds the lock), so its page can show them while [achievements] makes sure they're fresh. Null if never fetched.
     */
    fun savedAchievements(appid: Int): AchState? = db.one("SELECT achieved, total, detail FROM achievements WHERE appid=?", appid) {
        Triple(it.getInt(0), it.getInt(1), it.getStringOrNull(2) ?: "[]")
    }?.let { (got, total, detail) -> AchState(got, total, parseAchievements(detail), null) }

    /** Achievements for a game (cached 6 h unless [force]). Newly earned ones and % milestones give XP here, once;
     *  with [evaluate] the level-ups and trophies that XP causes come back in [AchState.rewards] for the screen to show. */
    suspend fun achievements(appid: Int, force: Boolean = false, evaluate: Boolean = true): AchState? = withContext(Dispatchers.IO) { achLock.withLock {
        val cached = db.one("SELECT fetched_at, achieved, total, best_seen_pct, detail FROM achievements WHERE appid=?", appid) {
            listOf(it.getLong(0), it.getLong(1), it.getLong(2), it.getLong(3)) to (it.getStringOrNull(4) ?: "[]")
        }
        fun parseItems(s: String) = runCatching {
            (Json.parseToJsonElement(s) as JsonArray).map { e ->
                val o = e as kotlinx.serialization.json.JsonObject
                Achievement(o["name"]?.jsonPrimitive?.content ?: "", o["achieved"]?.jsonPrimitive?.content == "true",
                    o["icon"]?.jsonPrimitive?.content ?: "", o["at"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                    o["desc"]?.jsonPrimitive?.content ?: "", o["pct"]?.jsonPrimitive?.content?.toFloatOrNull() ?: -1f,
                    o["api"]?.jsonPrimitive?.content ?: "")
            }
        }.getOrDefault(emptyList())
        if (!force && cached != null && ProgressStore.now() - cached.first[0] < 6 * 3600) {
            return@withContext AchState(cached.first[1].toInt(), cached.first[2].toInt(), parseItems(cached.second), null)
        }
        val cachedState = cached?.let { AchState(it.first[1].toInt(), it.first[2].toInt(), parseItems(it.second), null) }
        val items = try { steam.achievements(steamid, appid) } catch (e: SteamError) { return@withLock cachedState }
        // A game that had achievements doesn't lose them: an empty answer is Steam having a moment.
        if (items.isEmpty() && (cachedState?.total ?: 0) > 0) return@withLock cachedState
        val got = items.count { it.achieved }
        val pct = if (items.isEmpty()) 0 else got * 100 / items.size
        val best = cached?.first?.get(3)?.toInt()
        val milestone = if (best == null) null else listOf(100, 75, 50, 25).firstOrNull { best < it && it <= pct }
        val detail = JsonArray(items.map {   // all of them: comparing against a partial list would invent "new" ones
            kotlinx.serialization.json.JsonObject(mapOf("name" to JsonPrimitive(it.name), "achieved" to JsonPrimitive(it.achieved),
                "icon" to JsonPrimitive(it.icon), "at" to JsonPrimitive(it.at), "desc" to JsonPrimitive(it.desc), "pct" to JsonPrimitive(it.pct),
                "api" to JsonPrimitive(it.api)))
        }).toString()
        db.exec("INSERT INTO achievements(appid,fetched_at,achieved,total,best_seen_pct,detail) VALUES(?,?,?,?,?,?) ON CONFLICT(appid) DO UPDATE SET " +
            "fetched_at=excluded.fetched_at, achieved=excluded.achieved, total=excluded.total, best_seen_pct=MAX(best_seen_pct, excluded.best_seen_pct), detail=excluded.detail",
            appid, ProgressStore.now(), got, items.size, pct, detail)
        // Achievements you earned in the game since we last looked (compared by name, not by count): they count here too.
        val name = gameMap()[appid]?.name ?: "a game"
        // Compared by Steam's own id. Older saved lists have no ids (or were cut at 300), so those just become the new baseline.
        val prev = cachedState?.items.orEmpty()
        val comparable = cachedState != null && cachedState.total > 0 && prev.size == cachedState.total && prev.all { it.api.isNotEmpty() }
        val hadBefore = prev.filter { it.achieved }.map { it.api }.toSet()
        val newOnes = if (!comparable) emptyList() else items.filter { it.achieved && it.api.isNotEmpty() && it.api !in hadBefore }
        val xpBefore = progress.totalXp()
        var xp = 0
        if (newOnes.isNotEmpty()) xp += progress.achievementsUnlocked(appid, newOnes.size, got, name)
        // Your target counts as soon as Steam says you have it (even if it wasn't spotted as "new"), so it can never get stuck.
        xp += checkTarget(appid, items.filter { it.achieved })
        if (milestone != null) {
            val m = progress.award("milestone", "milestone:$appid:$milestone", appid = appid, label = "$milestone% achievements in $name")
            if (m > 0) progress.log("milestone", appid)
            xp += m
        }
        val rewards = if (evaluate && xp > 0) progress.evaluate(gameMap(), xpBefore).also { it.xp += xp } else null
        AchState(got, items.size, items, milestone, newOnes.size, xp, rewards, newOnes.sortedByDescending { it.at })
    } }

    // ------------------------------------------------------------------ DLC you own (needs the store sign-in)
    val storeConnected get() = db.bool("store_connected")
    fun ownedApps(): Set<Int> = db.intList("store_owned").toSet()

    /** Refresh owned apps with the store cookie. Returns how many owned DLC the library has. */
    fun refreshStoreOwned(cookie: String): Int {
        val (apps, wish) = steam.storeUserdata(cookie)
        db.setInts("store_owned", apps)
        db.setInts("store_wishlist", wish)
        db.set("store_owned_at", ProgressStore.now())
        db.set("store_connected", true)
        return ownedDlcCount()
    }

    fun disconnectStore() {
        db.remove("store_owned"); db.remove("store_owned_at"); db.set("store_connected", false)
    }

    fun ownedDlcCount(): Int {
        val owned = ownedApps()
        if (owned.isEmpty()) return 0
        return db.query("SELECT dlc FROM appdetails WHERE ok=1") { jlist(it.getStringOrNull(0)) }.flatten().count { it.toIntOrNull() in owned }
    }

    data class Dlc(val appid: Int, val name: String?, val owned: Boolean?)

    /** Every owned DLC in the library as (parent game, dlc), for the binder's expansion row. */
    fun ownedDlc(): List<Pair<Int, Dlc>> {
        val owned = ownedApps()
        if (owned.isEmpty()) return emptyList()
        val names = db.query("SELECT appid, name FROM dlc_names") { it.getInt(0) to it.getString(1) }.toMap()
        return db.query("SELECT appid, dlc FROM appdetails WHERE ok=1") { it.getInt(0) to jlist(it.getStringOrNull(1)) }
            .flatMap { (parent, ids) -> ids.mapNotNull { it.toIntOrNull() }.filter { it in owned }.map { parent to Dlc(it, names[it], true) } }
    }

    /** DLC for a game: names come from the cache (filled lazily), owned is null when the store isn't connected. */
    fun dlcFor(appid: Int): List<Dlc> {
        val ids = details(appid)?.dlc ?: return emptyList()
        val owned = if (storeConnected) ownedApps() else null
        val names = if (ids.isEmpty()) emptyMap() else db.query("SELECT appid, name FROM dlc_names WHERE appid IN (${ids.joinToString(",")})") { it.getInt(0) to it.getString(1) }.toMap()
        return ids.map { Dlc(it, names[it], owned?.contains(it)) }.sortedWith(compareBy({ it.owned != true }, { it.name == null }))
    }

    /** Names for owned DLC (for the binder), a few at a time, gently. */
    suspend fun fillOwnedDlcNames(max: Int = 40) = withContext(Dispatchers.IO) {
        for ((parent, d) in ownedDlc().filter { it.second.name == null }.take(max)) {
            val n = try { steam.dlcName(d.appid) } catch (e: SteamError) { break } ?: continue
            db.exec("INSERT OR REPLACE INTO dlc_names(appid,parent,name) VALUES(?,?,?)", d.appid, parent, n)
        }
        bump()
    }

    /** Looks up up to [max] missing DLC names (store-rate-limited). Owned DLC first. */
    suspend fun fillDlcNames(appid: Int, max: Int = 12): Boolean = withContext(Dispatchers.IO) {
        val missing = dlcFor(appid).filter { it.name == null }.take(max)
        var any = false
        for (d in missing) {
            val n = try { steam.dlcName(d.appid) } catch (e: SteamError) { break } ?: continue
            db.exec("INSERT OR REPLACE INTO dlc_names(appid,parent,name) VALUES(?,?,?)", d.appid, appid, n)
            any = true
        }
        any
    }

    /** Quietly checks achievements for games you've played, a few per launch, so "almost 100%" games can surface. */
    /** Returns achievements newly earned in your games since the last check: (game, how many, XP given). */
    suspend fun achievementsPass(max: Int = 25): Pair<List<Triple<GameView, Int, Int>>, Rewards?> = withContext(Dispatchers.IO) {
        if (!hasAccount) return@withContext emptyList<Triple<GameView, Int, Int>>() to null
        // Weekly for everything, but games you've played since the last check are looked at again within the hour.
        val now = ProgressStore.now()
        val todo = db.query("SELECT g.appid FROM games g LEFT JOIN achievements a ON a.appid=g.appid WHERE g.has_stats=1 AND g.playtime_forever>=60 " +
            "AND (a.appid IS NULL OR a.fetched_at < ? OR (g.rtime_last_played > a.fetched_at AND a.fetched_at < ?)) ORDER BY g.rtime_last_played DESC LIMIT ?",
            now - 7 * 86400, now - 3600, max) { it.getInt(0) }
        val out = ArrayList<Triple<GameView, Int, Int>>()
        val gm = gameMap()
        var gained = 0
        for (a in todo) {
            val st = runCatching { achievements(a, evaluate = false) }.getOrNull() ?: break
            gained += st.xp
            if (st.unlocked > 0) gm[a]?.let { out += Triple(it, st.unlocked, st.xp) }
        }
        if (todo.isNotEmpty()) bump()
        // Measured from now, so a level-up already shown by another screen meanwhile isn't celebrated twice.
        out to (if (gained > 0) progress.evaluate(gameMap(), progress.totalXp() - gained).also { it.xp += gained } else null)
    }

    /** Minutes played per day, from the playtime Steam reports at each sync (so it includes play outside the app).
     *  A day is the day the sync noticed it, which is close enough when the app opens most days. */
    fun playCalendar(days: Int = 112, today: java.time.LocalDate = java.time.LocalDate.now()): Map<java.time.LocalDate, Int> {
        val zone = java.time.ZoneId.systemDefault()
        val start = Logic.dayStart(today.minusDays(days.toLong() - 1))
        val out = HashMap<java.time.LocalDate, Int>()
        var app = -1; var prev = 0
        db.query("SELECT appid, taken_at, playtime_forever FROM snapshots ORDER BY appid, taken_at") { Triple(it.getInt(0), it.getLong(1), it.getInt(2)) }
            .forEach { (a, at, p) ->
                if (a != app) { app = a; prev = p; return@forEach }   // the first snapshot is a baseline, not play
                val d = p - prev; prev = p
                if (d > 0 && at >= start) {
                    val day = java.time.Instant.ofEpochSecond(at).atZone(zone).toLocalDate()
                    out[day] = ((out[day] ?: 0) + d).coerceAtMost(24 * 60)
                }
            }
        return out
    }

    /** "On this day": the game you played most in the week around this date a year, six months or a month ago. */
    fun onThisDay(today: java.time.LocalDate = java.time.LocalDate.now()): Triple<String, GameView, Int>? {
        val gm = gameMap()
        for ((label, back) in listOf("A year ago" to today.minusYears(1), "Six months ago" to today.minusMonths(6), "A month ago" to today.minusMonths(1))) {
            val from = Logic.dayStart(back.minusDays(3)); val to = Logic.dayStart(back.plusDays(4))
            // Per game: minutes added between the last snapshot before the window and the last one inside it.
            val best = db.query("SELECT s.appid, MAX(s.playtime_forever) - COALESCE((SELECT MAX(p.playtime_forever) FROM snapshots p WHERE p.appid = s.appid AND p.taken_at < ?), MIN(s.playtime_forever)) AS gained " +
                "FROM snapshots s WHERE s.taken_at >= ? AND s.taken_at < ? GROUP BY s.appid ORDER BY gained DESC LIMIT 1", from, from, to) { it.getInt(0) to it.getInt(1) }.firstOrNull()
            if (best != null && best.second >= 30) gm[best.first]?.let { return Triple(label, it, best.second) }
        }
        return null
    }

    /** Minutes played in this game per month over the last [months] months (from Steam's playtime at each sync). */
    /** Moments in your history with a game, oldest first: when it arrived, first and biggest play, your session notes. */
    data class Moment(val at: Long, val emoji: String, val text: String)

    fun gameStory(appid: Int, firstSeen: Long): List<Moment> {
        val out = ArrayList<Moment>()
        // Games you owned before the app's first sync all share that date, which isn't really when they joined.
        val firstSync = db.long("SELECT COALESCE(MIN(first_seen),0) FROM games")
        if (firstSeen > 0 && firstSeen > firstSync + 86400) out += Moment(firstSeen, "📦", "Joined your library")
        var prev: Int? = null
        var firstPlay: Long? = null
        var bestGain = 0; var bestAt = 0L
        db.query("SELECT taken_at, playtime_forever FROM snapshots WHERE appid=? ORDER BY taken_at", appid) { it.getLong(0) to it.getInt(1) }.forEach { (at, p) ->
            val before = prev; prev = p
            if (before != null && p > before) {
                if (firstPlay == null && before == 0) firstPlay = at
                if (p - before > bestGain) { bestGain = p - before; bestAt = at }
            }
        }
        firstPlay?.let { out += Moment(it, "🎮", "First time you played it") }
        if (bestGain >= 60) out += Moment(bestAt, "🔥", "Your biggest stretch: ${com.emotionalleaves.gamelibrary.domain.Logic.fmtHours(bestGain)} between check-ins")
        db.query("SELECT started_at, note FROM sessions WHERE appid=? AND note IS NOT NULL ORDER BY started_at DESC LIMIT 4", appid) { it.getLong(0) to it.getString(1) }
            .forEach { (at, n) -> out += Moment(at, "📝", n) }
        return out.sortedBy { it.at }
    }

    fun gameMonthly(appid: Int, months: Int = 6, today: java.time.LocalDate = java.time.LocalDate.now()): List<Pair<java.time.YearMonth, Int>> {
        val zone = java.time.ZoneId.systemDefault()
        val out = HashMap<java.time.YearMonth, Int>()
        var prev: Int? = null
        db.query("SELECT taken_at, playtime_forever FROM snapshots WHERE appid=? ORDER BY taken_at", appid) { it.getLong(0) to it.getInt(1) }.forEach { (at, p) ->
            val before = prev; prev = p
            if (before != null && p > before) {
                val ym = java.time.YearMonth.from(java.time.Instant.ofEpochSecond(at).atZone(zone))
                out[ym] = (out[ym] ?: 0) + (p - before)
            }
        }
        val now = java.time.YearMonth.from(today)
        return (months - 1 downTo 0).map { now.minusMonths(it.toLong()).let { m -> m to (out[m] ?: 0) } }
    }

    // ------------------------------------------------------------------ how long games take
    @Volatile private var lengthCache: Map<Int, Int>? = null

    /** Learns which games tend to lift your mood (two or more before-and-after check-ins), for Today's pick. */
    fun refreshFeelHints() {
        Logic.feelHints = db.query("SELECT appid, AVG(mood_after - mood_before), COUNT(*) FROM sessions WHERE mood_before IS NOT NULL AND mood_after IS NOT NULL GROUP BY appid") {
            Triple(it.getInt(0), it.getFloat(1), it.getInt(2))
        }.filter { it.third >= 2 && it.second > 0f }.associate { it.first to it.second }
        // 🌤️ And the games that have reliably lifted you on low days (Today's "Feeling low" and Ask lean on them a little).
        Logic.comfortHints = com.emotionalleaves.gamelibrary.domain.Feel.comfort(feelChecks(db)).map { it.appid }.toSet()
    }

    /** Median minutes most players spend in each game (only games we know about). */
    fun lengths(): Map<Int, Int> = lengthCache ?: db.query("SELECT appid, median FROM game_length WHERE median > 0") { it.getInt(0) to it.getInt(1) }.toMap()
        .also { lengthCache = it; Logic.lengthHints = it }

    /** Remembered while the app is open: the last [REMEMBERED_PAGES] game pages' worth (not every page ever opened). */
    private val reviewCache = lruMap<Int, StoreHit>(REMEMBERED_PAGES)

    /** Steam review score (and price) for one game, from the public store API; remembered while the app is open. */
    fun storeHit(appid: Int): StoreHit? = reviewCache[appid] ?: runCatching { steam.storePrices(listOf(appid)).firstOrNull() }.getOrNull()?.also { reviewCache[appid] = it }

    @Volatile private var freeCache: Pair<Long, List<StoreHit>?>? = null

    /** Games that are 100% off right now (free to keep for a limited time), minus ones you own. Checked at most every
     *  6 hours (15 minutes after a failure). Null when the store couldn't be asked, so callers don't mistake "unknown" for "none". */
    fun freeToKeep(): List<StoreHit>? {
        val now = ProgressStore.now()
        val raw = freeCache?.takeIf { (at, l) -> now - at < (if (l == null) 900 else 6 * 3600) }?.second ?: run {
            val l = runCatching {
                val text = steam.publicText("https://store.steampowered.com/search/results/?maxprice=free&specials=1&category1=998&start=0&count=25&infinite=1&cc=us&l=english")
                if (!text.trimStart().startsWith("{")) null else RecsParse.searchJson(text).filter { it.discount >= 100 }.distinctBy { it.appid }
            }.getOrNull()
            freeCache = now to l
            l
        } ?: return null
        // Owned games from the database itself (the in-memory list can be empty when a background job wakes the app).
        val mine = db.query("SELECT appid FROM games") { it.getInt(0) }.toSet() + ownedApps()
        return raw.filter { it.appid !in mine }
    }

    /** Search the Steam store by name (games only), leaving out what you own. */
    fun searchStore(term: String): List<StoreHit> {
        val q = java.net.URLEncoder.encode(term.trim(), "UTF-8")
        if (q.isEmpty()) return emptyList()
        val mine = _games.value.map { it.appid }.toSet() + ownedApps()
        return RecsParse.searchJson(steam.publicText("https://store.steampowered.com/search/results/?term=$q&start=0&count=30&category1=998&infinite=1&cc=us&l=english"))
            .filter { it.appid !in mine }.distinctBy { it.appid }
    }

    fun knownLength(appid: Int): Int = db.one("SELECT median FROM game_length WHERE appid=?", appid) { it.getInt(0) } ?: 0

    /** How long one game usually takes (looked up on demand for store suggestions; remembered like the rest). 0 = unknown. */
    fun lengthFor(appid: Int): Int {
        db.one("SELECT median, fetched_at FROM game_length WHERE appid=?", appid) { it.getInt(0) to it.getLong(1) }?.let { (m, at) ->
            if (m > 0 || ProgressStore.now() - at < 30 * 86400) return m
        }
        if (!db.bool("game_lengths", true)) return 0
        val len = runCatching { steam.spyLength(appid) }.getOrElse { return 0 }
        db.exec("INSERT INTO game_length(appid, median, average, fetched_at) VALUES(?,?,?,?) ON CONFLICT(appid) DO UPDATE SET " +
            "median=CASE WHEN excluded.median>0 THEN excluded.median ELSE median END, fetched_at=excluded.fetched_at", appid, len?.first ?: 0, len?.second ?: 0, ProgressStore.now())
        return len?.first ?: 0
    }

    /** Quietly learns how long games usually take, a few dozen per launch, unplayed and recent games first. */
    suspend fun lengthPass(max: Int = 40) = withContext(Dispatchers.IO) {
        if (!db.bool("game_lengths", true)) return@withContext   // Settings → Game lengths (asks SteamSpy about your games)
        val now = ProgressStore.now()
        val todo = db.query("SELECT g.appid FROM games g LEFT JOIN game_length l ON l.appid=g.appid WHERE l.appid IS NULL OR l.fetched_at < ? " +
            "ORDER BY (g.playtime_forever = 0) DESC, g.rtime_last_played DESC LIMIT ?", now - 60 * 86400, max) { it.getInt(0) }
        var n = 0
        for (a in todo) {
            val len = try { steam.spyLength(a) } catch (e: SteamError) { if (e.kind == "offline") break; continue } catch (e: Exception) { continue }
            // A zero answer never wipes a length we already know.
            db.exec("INSERT INTO game_length(appid, median, average, fetched_at) VALUES(?,?,?,?) ON CONFLICT(appid) DO UPDATE SET " +
                "median=CASE WHEN excluded.median>0 THEN excluded.median ELSE median END, average=CASE WHEN excluded.average>0 THEN excluded.average ELSE average END, " +
                "fetched_at=excluded.fetched_at", a, len?.first ?: 0, len?.second ?: 0, now)
            n++
        }
        if (n > 0) { lengthCache = null; lengths(); bump() }   // republish the hints for Today's pick right away
    }

    // ------------------------------------------------------------------ card duel
    /** Your binder as duel fighters, and your whole library (for the rival's deck). */
    fun duelFighters(today: java.time.LocalDate = java.time.LocalDate.now()): Pair<List<com.emotionalleaves.gamelibrary.domain.Duel.Fighter>, List<com.emotionalleaves.gamelibrary.domain.Duel.Fighter>> {
        val D = com.emotionalleaves.gamelibrary.domain.Duel
        val week = com.emotionalleaves.gamelibrary.domain.Bingo.weekStart(today)
        val ach = db.query("SELECT appid, achieved, total FROM achievements WHERE total>0") { it.getInt(0) to it.getInt(1) * 100 / it.getInt(2) }.toMap()
        val pool = _games.value.filter { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS }
        val owned = cards()
        val mine = pool.filter { it.appid in owned }.map { D.fighter(it, owned[it.appid]?.foil == true, ach[it.appid], week) }
        return mine to pool.map { D.fighter(it, false, ach[it.appid], week) }
    }

    /** A friend's deck: the games you share, powered by *their* hours (achievements unknown, so Mastery is luck-free 1). */
    fun friendFighters(steamid: String, today: java.time.LocalDate = java.time.LocalDate.now()): List<com.emotionalleaves.gamelibrary.domain.Duel.Fighter> {
        val week = com.emotionalleaves.gamelibrary.domain.Bingo.weekStart(today)
        val gm = gameMap()
        return db.query("SELECT appid, minutes FROM friend_games WHERE steamid=?", steamid) { it.getInt(0) to it.getInt(1) }
            .mapNotNull { (a, m) -> gm[a]?.takeIf { it.root != Genres.ROOT_TOOLS && it.root != Genres.ROOT_DEMOS }?.copy(playtime = m, status = null) }
            .map { com.emotionalleaves.gamelibrary.domain.Duel.fighter(it, false, null, week) }
    }

    fun duelWinsToday(): Int = db.long("SELECT COUNT(*) FROM activity WHERE kind='duel_win' AND at>=?", Logic.dayStart(java.time.LocalDate.now())).toInt()

    /** A win's shards, for the first few wins each day. Returns true if this win paid out (the caller then records it for XP). */
    @Synchronized
    fun duelPayout(): Boolean {
        if (duelWinsToday() >= com.emotionalleaves.gamelibrary.domain.Duel.DAILY_REWARDS) return false
        db.addInt("shards_spent", -(com.emotionalleaves.gamelibrary.domain.Duel.REWARD_SHARDS))
        return true
    }

    fun bossBeaten(today: java.time.LocalDate = java.time.LocalDate.now()) = db.bool("packref:boss:$today")

    /** Beating today's boss gives a card pack, once a day. */
    fun beatBoss(today: java.time.LocalDate = java.time.LocalDate.now()): Boolean = progress.grantPacks(1, "boss:$today")

    // ------------------------------------------------------------------ your own collections
    /** Your named lists of games ("Couch co-op", "Rainy day"…), in the order you made them. */
    fun collections(): LinkedHashMap<String, List<Int>> {
        val out = LinkedHashMap<String, List<Int>>()
        (db.getJson("collections") as? JsonObject)?.forEach { (k, v) ->
            out[k] = runCatching { (v as JsonArray).mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() } }.getOrDefault(emptyList())
        }
        return out
    }

    private fun saveCollections(c: Map<String, List<Int>>) {
        db.setJson("collections", JsonObject(c.mapValues { (_, v) -> JsonArray(v.map { JsonPrimitive(it) }) }))
        bump()
    }

    @Synchronized
    fun toggleInCollection(name: String, appid: Int): Boolean {
        val c = collections()
        val now = c[name].orEmpty()
        val added = appid !in now
        c[name] = if (added) listOf(appid) + now else now - appid
        saveCollections(c)
        return added
    }

    @Synchronized
    fun createCollection(name: String, firstGame: Int?): Boolean {
        val n = name.trim().take(40)
        if (n.isEmpty()) return false
        val c = collections()
        if (n in c) { if (firstGame != null && firstGame !in c.getValue(n)) c[n] = listOf(firstGame) + c.getValue(n) } else c[n] = listOfNotNull(firstGame)
        saveCollections(c)
        return true
    }

    /** Deletes a collection and returns its games, so the toast can offer Undo. */
    @Synchronized
    fun deleteCollection(name: String): List<Int> { val c = collections(); val gone = c.remove(name).orEmpty(); saveCollections(c); return gone }

    @Synchronized
    fun restoreCollection(name: String, ids: List<Int>) { val c = collections(); c[name] = ids; saveCollections(c) }

    // ------------------------------------------------------------------ snoozed picks
    /** Games you've asked to rest for a while: never Today's pick until the date passes. */
    fun snoozed(today: java.time.LocalDate = java.time.LocalDate.now()): Set<Int> =
        (db.getJson("snoozed") as? JsonObject)?.mapNotNull { (k, v) -> k.toIntOrNull()?.takeIf { ((v as? JsonPrimitive)?.content?.toLongOrNull() ?: 0) > today.toEpochDay() } }?.toSet() ?: emptySet()

    @Synchronized
    fun snooze(appid: Int, days: Int = 7, today: java.time.LocalDate = java.time.LocalDate.now()) {
        val keep = (db.getJson("snoozed") as? JsonObject).orEmpty().filter { (_, v) -> ((v as? JsonPrimitive)?.content?.toLongOrNull() ?: 0) > today.toEpochDay() }
        db.setJson("snoozed", JsonObject(keep + ("$appid" to JsonPrimitive(today.toEpochDay() + days))))
        bump()
    }

    @Synchronized
    fun unsnooze(appid: Int) {
        db.setJson("snoozed", JsonObject((db.getJson("snoozed") as? JsonObject).orEmpty() - "$appid")); bump()
    }

    // ------------------------------------------------------------------ world treasure
    fun treasureFound(today: java.time.LocalDate = java.time.LocalDate.now()) = db.bool("treasure:$today")

    /** Today's treasure on the world map: usually XP, sometimes shards, now and then a pack. Once a day. Returns a label and the rewards. */
    @Synchronized
    fun claimTreasure(today: java.time.LocalDate = java.time.LocalDate.now()): Pair<String, Rewards>? {
        if (treasureFound(today)) return null
        db.set("treasure:$today", true)
        val before = progress.totalXp()
        val roll = Math.floorMod(today.toEpochDay() * 2654435761L, 100L)
        val label = when {
            roll < 10 -> { progress.grantPacks(1, "treasure:$today"); "a card pack 🃏" }
            roll < 40 -> { db.addInt("shards_spent", -(2)); "✨ 2 shards" }
            else -> { progress.award("treasure", "treasure:$today", 25, label = "World treasure"); "+25 XP" }
        }
        progress.log("treasure")
        bump()
        val gained = progress.totalXp() - before
        return label to progress.evaluate(gameMap(), before).also { it.xp += gained }
    }

    /** Star Catch with your companion: the first round of the day earns a little XP (more stars, a bit more, capped). */
    @Synchronized
    fun starCatchDone(caught: Int, today: java.time.LocalDate = java.time.LocalDate.now()): Rewards? {
        if (caught > db.int("starcatch_best", 0)) db.set("starcatch_best", caught)
        if (caught <= 0) return null
        val before = progress.totalXp()
        val xp = progress.award("starcatch", "starcatch:$today", (3 + caught / 4).coerceAtMost(12), label = "Star Catch")
        bump()
        if (xp <= 0) return null
        return progress.evaluate(gameMap(), before).also { it.xp += xp }
    }

    // ------------------------------------------------------------------ showdown
    /** Recent Showdown winners, newest first (each game once). */
    fun pastChampions(limit: Int = 6): List<Pair<Int, Long>> =
        db.query("SELECT appid, MAX(at) FROM activity WHERE kind='showdown' AND appid IS NOT NULL GROUP BY appid ORDER BY MAX(at) DESC LIMIT ?", limit) { it.getInt(0) to it.getLong(1) }

    /** The champion goes to the front of Up next; the first showdown of a day earns a little XP. */
    @Synchronized
    fun showdownWon(appid: Int, today: java.time.LocalDate = java.time.LocalDate.now()): Rewards? {
        val lst = db.intList("up_next").toMutableList()
        lst.remove(appid); lst.add(0, appid)
        db.setInts("up_next", lst.take(com.emotionalleaves.gamelibrary.ui.screens.UP_NEXT_MAX))
        db.set("showdown", null)
        progress.log("showdown", appid)
        val before = progress.totalXp()
        val xp = progress.award("showdown", "showdown:$today", com.emotionalleaves.gamelibrary.domain.Bracket.XP, appid = appid, label = "Showdown champion")
        bump()
        if (xp <= 0) return null
        return progress.evaluate(gameMap(), before).also { it.xp += xp }
    }

    // ------------------------------------------------------------------ companion
    @androidx.compose.runtime.Immutable
    data class PetState(val name: String, val hue: Float, val level: Int, val stage: Int, val mood: com.emotionalleaves.gamelibrary.domain.Pet.Mood,
                        val pettedToday: Boolean, val line: String, val hat: String = "none", val ownedHats: Set<String> = emptySet(),
                        val form: String = com.emotionalleaves.gamelibrary.domain.Pet.CLASSIC,
                        val earnedForms: Set<String> = setOf(com.emotionalleaves.gamelibrary.domain.Pet.CLASSIC))

    /** [openToday]: today's open plans, when the caller already has them (saves reading the plan again). */
    fun pet(today: java.time.LocalDate = java.time.LocalDate.now(), openToday: List<com.emotionalleaves.gamelibrary.domain.Plan.Item>? = null): PetState {
        val P = com.emotionalleaves.gamelibrary.domain.Pet
        // First look: give it a name and colour that stay put.
        if (db.str("pet_name").isEmpty()) {
            db.set("pet_name", P.NAMES.random())
            db.set("pet_hue", P.HUES.indices.random())
        }
        // Playing on Steam counts too, not just sessions started from the app.
        val last = maxOf(db.long("SELECT COALESCE(MAX(started_at),0) FROM sessions"), db.long("SELECT COALESCE(MAX(rtime_last_played),0) FROM games")).takeIf { it > 0 }
            ?.let { java.time.Instant.ofEpochSecond(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }
        val petted = db.str("pet_pat") == today.toString()
        val lvl = progress.level().level
        val stage = P.stage(lvl)
        val mood = P.mood(today, last, petted)
        // Looking forward to today's plan, if there is one (only for today, and only before it's been played).
        val planned = if (stage == 0 || today != java.time.LocalDate.now()) null
            else runCatching { (openToday ?: plans.openToday(today)).firstOrNull() }.getOrNull()?.let { p -> games.value.firstOrNull { it.appid == p.appid } }
        val line = planned?.let { g -> listOf("We're playing ${g.name} today! 🎮", "${g.name} today? I can't wait.", "Saving the comfy spot for ${g.name}.")[Math.floorMod(today.toEpochDay().toInt(), 3)] }
            ?: P.line(mood, stage, (today.toEpochDay() * 31 + mood.ordinal).toInt())
        val form = petForm(stage)
        val hats = journey.ownedHats()
        return PetState(db.str("pet_name"), P.HUES[db.int("pet_hue", 0).coerceIn(0, P.HUES.lastIndex)], lvl, stage, mood, petted,
            line, P.wearing(db.str("pet_hat"), lvl, today, hats), hats,
            form, P.earnedForms(games.value, form))
    }

    /**
     * Its form, decided once when it first reaches a Fluff (from what you play most) and kept from then on.
     * Before that, or while the library is still loading, it's Classic and nothing is saved. A form decided here
     * (rather than in a level-up) is announced once on Today: see [takePetFormNews].
     */
    @Synchronized
    fun petForm(stage: Int, announce: Boolean = true): String {
        val P = com.emotionalleaves.gamelibrary.domain.Pet
        val saved = db.str("pet_form")
        if (saved.isNotEmpty()) return P.form(saved).id
        val gs = games.value
        if (stage < P.FORM_STAGE || gs.isEmpty()) return P.CLASSIC
        val f = P.formFor(gs)
        db.set("pet_form", f)
        if (announce) db.set("pet_form_news", true)
        return f
    }

    /** True once after a form was found outside a level-up (e.g. a companion that was already grown before forms existed). */
    @Synchronized
    fun takePetFormNews(): Boolean {
        if (!db.bool("pet_form_news")) return false
        db.set("pet_form_news", false)
        return true
    }

    /** One pat a day earns a little XP; any pat after that is just for fun (null). */
    @Synchronized
    fun patPet(today: java.time.LocalDate = java.time.LocalDate.now()): Rewards? {
        if (db.str("pet_pat") == today.toString()) return null
        db.set("pet_pat", today.toString())
        val before = progress.totalXp()
        val xp = progress.award("pet", "pet:$today", com.emotionalleaves.gamelibrary.domain.Pet.PET_XP, label = "Gave ${db.str("pet_name")} a pat")
        bump()
        if (xp <= 0) return null
        return progress.evaluate(gameMap(), before).also { it.xp += xp; it.note = "${db.str("pet_name")} loved that" }
    }

    fun renamePet(name: String, hue: Int, hat: String, form: String? = null) {
        db.set("pet_hat", hat)
        form?.let { f -> com.emotionalleaves.gamelibrary.domain.Pet.FORMS.firstOrNull { it.id == f }?.let { db.set("pet_form", it.id) } }
        name.trim().take(16).takeIf { it.isNotEmpty() }?.let { db.set("pet_name", it) }   // blank keeps the old name
        db.set("pet_hue", hue)
        bump()
    }

    // ------------------------------------------------------------------ achievement target
    data class AchTarget(val appid: Int, val api: String, val name: String, val icon: String, val desc: String, val pct: Float)

    fun target(): AchTarget? = (db.getJson("ach_target") as? JsonObject)?.let { o ->
        fun s(k: String) = (o[k] as? JsonPrimitive)?.content ?: ""
        AchTarget(s("appid").toIntOrNull() ?: return null, s("api").ifEmpty { return null }, s("name"), s("icon"), s("desc"), s("pct").toFloatOrNull() ?: -1f)
    }

    /** One achievement at a time to aim for. Setting the one that's already set clears it. Returns true if it's now the target. */
    fun clearTarget() { db.remove("ach_target"); bump() }

    /** Sets a target only if there isn't one already (a double tap must never clear it). */
    @Synchronized
    fun setTargetIfNone(appid: Int, a: Achievement): Boolean = if (target() == null) toggleTarget(appid, a) else false

    fun toggleTarget(appid: Int, a: Achievement): Boolean {
        if (target()?.let { it.appid == appid && it.api == a.api } == true) { db.remove("ach_target"); bump(); return false }
        db.setJson("ach_target", JsonObject(mapOf("appid" to JsonPrimitive(appid), "api" to JsonPrimitive(a.api), "name" to JsonPrimitive(a.name),
            "icon" to JsonPrimitive(a.icon), "desc" to JsonPrimitive(a.desc), "pct" to JsonPrimitive(a.pct))))
        bump(); return true
    }

    /** Hitting your target: a bonus and a pack, once. The message is picked up by whichever screen is showing. */
    private fun checkTarget(appid: Int, newOnes: List<Achievement>): Int {
        val t = target() ?: return 0
        if (t.appid != appid || newOnes.none { it.api == t.api }) return 0
        db.remove("ach_target")
        val xp = progress.award("ach_target", "target:$appid:${t.api}", TARGET_XP, appid, label = "Target hit: ${t.name}")
        progress.grantPacks(1, "target:$appid:${t.api}")
        db.set("target_done_msg", "${t.name}|${gameMap()[appid]?.name ?: "your game"}")
        return xp
    }

    /** The "you hit your target" news, once. */
    fun takeTargetNews(): Pair<String, String>? = db.str("target_done_msg").takeIf { it.isNotEmpty() }?.let {
        db.remove("target_done_msg"); it.substringBefore('|') to it.substringAfter('|')
    }

    @androidx.compose.runtime.Immutable
    data class EasyWin(val game: GameView, val ach: Achievement)
    data class AchSummary(val got: Int, val total: Int, val games: Int, val perfect: Int)

    /** Achievements you don't have yet that lots of players do: the easiest wins first, at most [perGame] per game. */
    fun easyWins(minPct: Float = 20f, perGame: Int = 4): List<EasyWin> {
        val gm = gameMap()
        return db.query("SELECT appid, detail FROM achievements WHERE achieved < total") { it.getInt(0) to (it.getStringOrNull(1) ?: "[]") }
            .flatMap { (a, detail) ->
                val g = gm[a] ?: return@flatMap emptyList()
                parseAchievements(detail).filter { !it.achieved && it.pct >= minPct }.sortedByDescending { it.pct }.take(perGame).map { EasyWin(g, it) }
            }.sortedByDescending { it.ach.pct }
    }

    /** Achievements you earned most recently, across the library. */
    fun recentlyEarned(limit: Int = 12): List<EasyWin> {
        val gm = gameMap()
        return db.query("SELECT appid, detail FROM achievements WHERE achieved > 0") { it.getInt(0) to (it.getStringOrNull(1) ?: "[]") }
            .flatMap { (a, detail) -> val g = gm[a] ?: return@flatMap emptyList(); parseAchievements(detail).filter { it.achieved && it.at > 0 }.map { EasyWin(g, it) } }
            .sortedByDescending { it.ach.at }.take(limit)
    }

    /**
     * Every achievement you unlocked between [from] and [to] (Steam's unlock times), with its game's appid. One pass, and
     * only games that could have one: a list last fetched before [from] can't hold a later unlock, so it isn't parsed.
     */
    fun achievementsEarned(from: Long, to: Long): List<Pair<Int, Achievement>> =
        db.query("SELECT appid, detail FROM achievements WHERE achieved > 0 AND fetched_at >= ? AND detail IS NOT NULL AND detail != '[]'", from) {
            it.getInt(0) to it.getString(1)
        }
            .flatMap { (a, detail) -> parseAchievements(detail).filter { it.achieved && it.at in from until to }.map { a to it } }

    /** Your rarest achievements across the library (fewest players have them). */
    fun rarestOwned(limit: Int = 12): List<EasyWin> {
        val gm = gameMap()
        return db.query("SELECT appid, detail FROM achievements WHERE achieved > 0") { it.getInt(0) to (it.getStringOrNull(1) ?: "[]") }
            .flatMap { (a, detail) -> val g = gm[a] ?: return@flatMap emptyList(); parseAchievements(detail).filter { it.achieved && it.pct >= 0f }.map { EasyWin(g, it) } }
            .sortedBy { it.ach.pct }.take(limit)
    }

    fun achSummary(): AchSummary = db.one("SELECT COALESCE(SUM(achieved),0), COALESCE(SUM(total),0), COUNT(*), SUM(CASE WHEN achieved=total AND total>0 THEN 1 ELSE 0 END) FROM achievements WHERE total>0") {
        AchSummary(it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3))
    } ?: AchSummary(0, 0, 0, 0)

    private fun parseAchievements(s: String): List<Achievement> = runCatching {
        (Json.parseToJsonElement(s) as JsonArray).map { e ->
            val o = e as kotlinx.serialization.json.JsonObject
            Achievement(o["name"]?.jsonPrimitive?.content ?: "", o["achieved"]?.jsonPrimitive?.content == "true",
                o["icon"]?.jsonPrimitive?.content ?: "", o["at"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                o["desc"]?.jsonPrimitive?.content ?: "", o["pct"]?.jsonPrimitive?.content?.toFloatOrNull() ?: -1f,
                    o["api"]?.jsonPrimitive?.content ?: "")
        }
    }.getOrDefault(emptyList())

    /** Games where you're close to every achievement: worth a short session. */
    fun nearlyThere(limit: Int = 10): List<Triple<GameView, Int, Int>> {
        val gm = gameMap()
        return db.query("SELECT appid, achieved, total FROM achievements WHERE total >= 5 AND achieved < total") { Triple(it.getInt(0), it.getInt(1), it.getInt(2)) }
            .mapNotNull { (a, got, total) -> gm[a]?.let { Triple(it, got, total) } }
            .filter { (g, got, total) -> Logic.eligible(g) || g.status == "Finished" }
            .filter { (_, got, total) -> got * 100 / total >= 60 && total - got <= maxOf(3, total / 5) }
            .sortedBy { (_, got, total) -> total - got }
            .take(limit)
    }

    // ------------------------------------------------------------------ cloud gaming (GeForce NOW, Boosteroid)
    fun gfnIds(): Map<Int, Long> = (db.getJson("cloud_gfn") as? JsonObject)?.mapNotNull { (k, v) ->
        k.toIntOrNull()?.let { it to ((v as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L) } }?.toMap() ?: emptyMap()
    fun boosteroidIds(): Set<Int> = db.intList("cloud_boost").toSet()

    /** Weekly refresh of which games stream on each service. Keeps the old lists if a service can't be reached. */
    suspend fun refreshCloud(force: Boolean = false) = withContext(Dispatchers.IO) {
        if (!force && ProgressStore.now() - db.lng("cloud_at") < 7 * 86400 && db.getJson("cloud_gfn") != null) return@withContext
        runCatching {
            val gfn = CloudParse.geforceNow(steam.publicText(CloudParse.GFN_LIST, store = false))
            if (gfn.size > 100) db.setJson("cloud_gfn", JsonObject(gfn.map { (k, v) -> k.toString() to JsonPrimitive(v) }.toMap()))
        }
        runCatching {
            val all = LinkedHashSet<Int>()
            var start = 0; var total = Int.MAX_VALUE
            while (start < total && start < 3000) {
                val (ids, t) = CloudParse.curator(steam.publicText("https://store.steampowered.com/curator/${CloudParse.BOOSTEROID_CURATOR}/ajaxgetfilteredrecommendations/?query=&start=$start&count=100"))
                if (ids.isEmpty()) break
                all += ids; total = t; start += 100
            }
            if (all.size > 100) db.setInts("cloud_boost", all.toList())
        }
        db.set("cloud_at", ProgressStore.now())
        bump()
    }

    /** Whether a game streams on the chosen service ("" = no filter, "any" = either). */
    fun cloudOk(appid: Int, mode: String, gfn: Map<Int, Long> = gfnIds(), boost: Set<Int> = boosteroidIds()): Boolean = when (mode) {
        "gfn" -> appid in gfn
        "boost" -> appid in boost
        "any" -> appid in gfn || appid in boost
        else -> true
    }

    // ------------------------------------------------------------------ screenshots and trailers (memory cache)
    private val mediaCache = object : LinkedHashMap<Int, Media>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, Media>?) = size > 40 }
    suspend fun media(appid: Int): Media? = withContext(Dispatchers.IO) {
        synchronized(mediaCache) { mediaCache[appid] }?.let { return@withContext it }
        val m = runCatching { steam.media(appid) }.getOrNull() ?: return@withContext null
        synchronized(mediaCache) { mediaCache[appid] = m }
        m
    }

    // ------------------------------------------------------------------ wishlist (needs the store sign-in)
    fun wishlist(): List<StoreHit> = runCatching {
        (db.getJson("wishlist_items") as? JsonArray)?.map { e ->
            val o = e as JsonObject
            fun s(k: String) = o[k]?.jsonPrimitive?.content ?: ""
            fun i(k: String) = s(k).toIntOrNull() ?: 0
            StoreHit(i("appid"), s("name"), emptyList(), i("pct"), i("reviews"), i("cents"), i("discount"), s("price"), "")
        } ?: emptyList()
    }.getOrDefault(emptyList())

    /** Prices for your wishlist, at most daily. Sales first. */
    suspend fun refreshWishlist(force: Boolean = false) = withContext(Dispatchers.IO) {
        val ids = db.intList("store_wishlist")
        if (ids.isEmpty()) return@withContext
        if (!force && ProgressStore.now() - db.lng("wishlist_at") < 86400 && db.getJson("wishlist_items") != null) return@withContext
        val items = ids.take(300).chunked(50).flatMap { runCatching { steam.storePrices(it) }.getOrDefault(emptyList()) }
            .sortedWith(compareByDescending<StoreHit> { it.discount }.thenBy { it.name })
        if (items.isEmpty()) return@withContext
        notePrices(items)
        db.setJson("wishlist_items", JsonArray(items.map { h -> JsonObject(mapOf("appid" to JsonPrimitive(h.appid), "name" to JsonPrimitive(h.name),
            "pct" to JsonPrimitive(h.reviewPct), "reviews" to JsonPrimitive(h.reviews), "cents" to JsonPrimitive(h.priceCents),
            "discount" to JsonPrimitive(h.discount), "price" to JsonPrimitive(h.priceText))) }))
        db.set("wishlist_at", ProgressStore.now())
        bump()
    }

    private val newsGate = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Checks the developers' news for the games you care about (see [com.emotionalleaves.gamelibrary.domain.News.gamesToWatch]):
     * each game at most once a day, four at a time, and quietly: a game that can't be checked is simply tried later.
     * Public data only (no key, no cookie). Returns how many games were checked; 0 when another check is already running.
     */
    suspend fun refreshNews(now: Long = ProgressStore.now()): Int = withContext(Dispatchers.IO) {
        if (!newsGate.compareAndSet(false, true)) return@withContext 0
        try {
            val gs = _games.value.ifEmpty { return@withContext 0 }
            val due = com.emotionalleaves.gamelibrary.domain.News.due(news.watch(gs, plans, now), news.checkedAt(), now)
            if (due.isEmpty()) return@withContext 0
            val gate = kotlinx.coroutines.sync.Semaphore(4)
            val offline = java.util.concurrent.atomic.AtomicBoolean(false)
            val done = java.util.concurrent.atomic.AtomicInteger()
            kotlinx.coroutines.coroutineScope {
                due.forEach { a ->
                    launch {
                        gate.acquire()
                        try {
                            if (offline.get()) return@launch   // no network: the rest wait for next time
                            val items = try { steam.news(a) } catch (e: SteamError) {
                                if (e.kind == "offline") offline.set(true) else runCatching { news.noteTried(a, now) }
                                return@launch
                            } catch (e: Exception) { runCatching { news.noteTried(a, now) }; return@launch }
                            news.save(a, items, now); done.incrementAndGet()
                        } finally { gate.release() }
                    }
                }
            }
            if (done.get() > 0) { runCatching { news.prune(now) }; bump() }
            done.get()
        } finally { newsGate.set(false) }
    }

    /** One game's news for its page: what's saved, checked again if it's a day old (the app is open, so any network is fine). */
    suspend fun newsFor(appid: Int, now: Long = ProgressStore.now()): List<com.emotionalleaves.gamelibrary.domain.News.Item> = withContext(Dispatchers.IO) {
        if (now - news.checkedAt(appid) >= com.emotionalleaves.gamelibrary.domain.News.REFRESH_SECONDS) {
            runCatching { steam.news(appid) }.onSuccess { news.save(appid, it, now) }.onFailure { if ((it as? SteamError)?.kind != "offline") runCatching { news.noteTried(appid, now) } }
        }
        news.forGame(appid)
    }

    /** Remembers the lowest price seen for each game, and since when we've been watching it. */
    private fun notePrices(items: List<StoreHit>) {
        val now = ProgressStore.now()
        val old = (db.getJson("price_low") as? JsonObject).orEmpty()
        val next = HashMap<String, kotlinx.serialization.json.JsonElement>(old)
        for (h in items) if (h.priceCents > 0) {
            val parts = (old["${h.appid}"] as? JsonPrimitive)?.content?.split(':')
            val low = parts?.getOrNull(0)?.toIntOrNull(); val since = parts?.getOrNull(1)?.toLongOrNull() ?: now
            next["${h.appid}"] = JsonPrimitive("${minOf(low ?: h.priceCents, h.priceCents)}:$since")
        }
        db.setJson("price_low", JsonObject(next))
        recordPrices(items, now)
    }

    /** True when this is the cheapest we've seen it after watching for at least two weeks. */
    fun isLowestSeen(h: StoreHit, now: Long = ProgressStore.now()): Boolean {
        if (h.priceCents <= 0 || h.discount <= 0) return false
        // The old one-number memory ("price_low") and the price history together: whichever has watched longer counts.
        val parts = ((db.getJson("price_low") as? JsonObject)?.get("${h.appid}") as? JsonPrimitive)?.content?.split(':')
        // One small aggregate row, not the whole history.
        val (hLow, hSince) = db.one("SELECT MIN(price), MIN(at) FROM prices WHERE appid=?", h.appid) {
            (if (it.isNull(0)) null else it.getInt(0)) to (if (it.isNull(1)) null else it.getLong(1)) } ?: (null to null)
        val low = listOfNotNull(parts?.getOrNull(0)?.toIntOrNull(), hLow).minOrNull() ?: return false
        val since = listOfNotNull(parts?.getOrNull(1)?.toLongOrNull(), hSince).minOrNull() ?: return false
        return now - since >= 14 * 86400 && h.priceCents <= low
    }

    // ------------------------------------------------------------------ price history (wishlist and suggestions)
    /** Writes down prices we've just fetched: a point when one changed, otherwise at most once a day. Forgets points older than ~2 years. */
    fun recordPrices(items: List<StoreHit>, now: Long = ProgressStore.now()) {
        val seen = items.filter { it.priceCents > 0 }.distinctBy { it.appid }
        if (seen.isEmpty()) return
        val last = HashMap<Int, Prices.Point>()
        seen.map { it.appid }.chunked(400).forEach { ids ->
            // SQLite takes the other columns from the row with the newest time.
            db.query("SELECT appid, MAX(at), price, discount FROM prices WHERE appid IN (${ids.joinToString(",")}) GROUP BY appid") {
                last[it.getInt(0)] = Prices.Point(it.getLong(1), it.getInt(2), it.getInt(3))
            }
        }
        val pruneDue = now - db.lng("prices_pruned_at") >= 86400
        db.tx {
            for (h in seen) if (Prices.shouldRecord(last[h.appid], h.priceCents, h.discount, now))
                db.exec("INSERT INTO prices(appid, at, price, discount) VALUES(?,?,?,?)", h.appid, now, h.priceCents, h.discount)
            if (pruneDue) db.exec("DELETE FROM prices WHERE at < ?", now - Prices.KEEP_SECONDS)
        }
        if (pruneDue) db.set("prices_pruned_at", now)
    }

    /** Every remembered price for one game, oldest first. */
    fun priceHistory(appid: Int): List<Prices.Point> =
        db.query("SELECT at, price, discount FROM prices WHERE appid=? ORDER BY at", appid) { Prices.Point(it.getLong(0), it.getInt(1), it.getInt(2)) }

    /** A calm price verdict for each of these games that has enough history (one query for all of them). */
    fun priceVerdicts(hits: List<StoreHit>, now: Long = ProgressStore.now()): Map<Int, Prices.Verdict> {
        val ids = hits.filter { it.priceCents > 0 }.map { it.appid }.distinct()
        if (ids.isEmpty()) return emptyMap()
        val hist = HashMap<Int, ArrayList<Prices.Point>>()
        ids.chunked(400).forEach { chunk ->
            db.query("SELECT appid, at, price, discount FROM prices WHERE appid IN (${chunk.joinToString(",")}) ORDER BY appid, at") {
                hist.getOrPut(it.getInt(0)) { ArrayList() } += Prices.Point(it.getLong(1), it.getInt(2), it.getInt(3))
            }
        }
        return hits.mapNotNull { h -> hist[h.appid]?.let { Prices.verdict(it, h.priceCents, h.discount, now) }?.let { h.appid to it } }.toMap()
    }

    // ------------------------------------------------------------------ games you might like
    /** Cached recommendations (refreshed weekly or on demand). */
    fun recs(): List<Rec> = runCatching {
        (db.getJson("recs") as? JsonArray)?.map { e ->
            val o = e as JsonObject
            fun s(k: String) = o[k]?.jsonPrimitive?.content ?: ""
            fun i(k: String) = s(k).toIntOrNull() ?: 0
            Rec(StoreHit(i("appid"), s("name"), s("tags").split(',').mapNotNull { it.toIntOrNull() }, i("pct"), i("reviews"), i("cents"), i("discount"), s("price"), s("released")),
                s("score").toDoubleOrNull() ?: 0.0, s("because").split('|').filter { it.isNotBlank() })
        } ?: emptyList()
    }.getOrDefault(emptyList())

    @Volatile private var friendsCache: Pair<Long, List<com.emotionalleaves.gamelibrary.data.Friend>?>? = null

    /** Your Steam friends, those in a game first, then online, then everyone else. null when your friends list is private.
     *  Cached for 3 minutes so flipping between tabs doesn't hammer Steam. */
    suspend fun friends(force: Boolean = false): List<com.emotionalleaves.gamelibrary.data.Friend>? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        friendsCache?.let { (at, list) -> if (!force && now - at < 180_000) return@withContext list }
        val ids = steam.friendIds(steamid)
        val list = ids?.let { if (it.isEmpty()) emptyList() else steam.friendSummaries(it) }
            ?.sortedWith(compareByDescending<com.emotionalleaves.gamelibrary.data.Friend> { it.playing }.thenByDescending { it.online }.thenBy { it.name.lowercase() })
        friendsCache = now to list
        list
    }

    /** Once a day: which games each friend owns, so game pages and suggestions can say "3 friends have this". */
    suspend fun friendsLibraryPass(force: Boolean = false) = withContext(Dispatchers.IO) {
        if (!hasAccount || !db.bool("show_friends", true)) return@withContext
        if (!force && ProgressStore.now() - db.lng("friends_lib_at") < 86400) return@withContext
        val list = friends(force = true) ?: return@withContext
        val now = ProgressStore.now()
        // Oldest-synced first, so everyone gets refreshed over a few days even with lots of friends.
        val synced = db.query("SELECT steamid, synced_at FROM friends") { it.getString(0) to it.getLong(1) }.toMap()
        for (f in list.sortedBy { synced[it.steamid] ?: 0L }.take(MAX_FRIEND_LIBRARIES)) {
            val games = try { steam.friendOwned(f.steamid) } catch (e: SteamError) { if (e.kind == "offline") return@withContext; continue }
            db.tx {
                db.exec("INSERT OR REPLACE INTO friends(steamid, name, avatar, synced_at) VALUES(?,?,?,?)", f.steamid, f.name, f.avatar, now)
                db.exec("DELETE FROM friend_games WHERE steamid=?", f.steamid)
                games.forEach { (a, m) -> db.exec("INSERT OR REPLACE INTO friend_games(steamid, appid, minutes) VALUES(?,?,?)", f.steamid, a, m) }
            }
            kotlinx.coroutines.delay(400)
        }
        // Forget people who aren't friends any more.
        val keep = list.map { it.steamid }.toSet()
        db.query("SELECT steamid FROM friends") { it.getString(0) }.filter { it !in keep }.forEach {
            db.exec("DELETE FROM friend_games WHERE steamid=?", it); db.exec("DELETE FROM friends WHERE steamid=?", it)
        }
        db.set("friends_lib_at", now)
        bump()
    }

    data class FriendRow(val steamid: String, val name: String, val avatar: String, val shared: Int)

    /** Friends whose libraries we know, with how many games you share, most shared first. */
    fun friendList(): List<FriendRow> {
        if (!friendsOn) return emptyList()
        val mine = _games.value.map { it.appid }.toSet()
        val owned = db.query("SELECT steamid, appid FROM friend_games") { it.getString(0) to it.getInt(1) }.groupBy({ it.first }, { it.second })
        return db.query("SELECT steamid, name, avatar FROM friends") { Triple(it.getString(0), it.getString(1), it.getString(2)) }
            .map { (id, n, a) -> FriendRow(id, n, a, owned[id].orEmpty().count { it in mine }) }
            .filter { owned[it.steamid].orEmpty().isNotEmpty() }
            .sortedByDescending { it.shared }
    }

    /** Games you both own: (game, your minutes, their minutes). */
    fun compareWith(steamid: String): List<Triple<GameView, Int, Int>> {
        val gm = gameMap()
        return db.query("SELECT appid, minutes FROM friend_games WHERE steamid=?", steamid) { it.getInt(0) to it.getInt(1) }
            .mapNotNull { (a, m) -> gm[a]?.let { Triple(it, it.playtime, m) } }
            .sortedByDescending { it.second + it.third }
    }

    data class FriendOwner(val name: String, val avatar: String, val minutes: Int)

    /** Friends who own this game, most-played first. */
    private val friendsOn get() = db.bool("show_friends", true)

    /** Forget everything about friends (turned off in Settings, or a different Steam account). */
    fun clearFriends() {
        db.tx { db.exec("DELETE FROM friend_games"); db.exec("DELETE FROM friends") }
        db.remove("friends_lib_at"); friendsCache = null; friendFavCache = null
        bump()
    }

    fun friendsWhoOwn(appid: Int): List<FriendOwner> = if (!friendsOn) emptyList() else
        db.query("SELECT f.name, f.avatar, g.minutes FROM friend_games g JOIN friends f ON f.steamid=g.steamid WHERE g.appid=? ORDER BY g.minutes DESC", appid) {
            FriendOwner(it.getString(0), it.getString(1), it.getInt(2))
        }

    /** How many friends own each game (for store suggestions). */
    fun friendOwnCounts(appids: Collection<Int>): Map<Int, Int> {
        if (appids.isEmpty() || !friendsOn) return emptyMap()
        return db.query("SELECT appid, COUNT(*) FROM friend_games WHERE appid IN (${appids.joinToString(",")}) GROUP BY appid") { it.getInt(0) to it.getInt(1) }.toMap()
    }

    @Volatile private var friendFavCache: Pair<String, List<Pair<StoreHit, Int>>>? = null

    /** Games at least two friends own that you don't, most-shared first, with store prices. Cached for the day's friends pass. */
    suspend fun friendFavorites(): List<Pair<StoreHit, Int>> = withContext(Dispatchers.IO) {
        if (!friendsOn) return@withContext emptyList()
        val stamp = "${db.lng("friends_lib_at")}:${_games.value.size}:${ownedApps().size}"
        friendFavCache?.let { (at, l) -> if (at == stamp) return@withContext l }
        val mine = _games.value.map { it.appid }.toSet() + ownedApps() + db.intList("recs_hidden")
        val counts = db.query("SELECT appid, COUNT(*) c, SUM(minutes) m FROM friend_games GROUP BY appid HAVING c >= 2 ORDER BY c DESC, m DESC LIMIT 120") {
            it.getInt(0) to it.getInt(1)
        }.filter { it.first !in mine }.take(40)
        if (counts.isEmpty()) return@withContext emptyList()
        // Only real, buyable games (prices also filter out tools, servers and delisted apps).
        val hits = counts.map { it.first }.chunked(50).flatMap { runCatching { steam.storePrices(it) }.getOrDefault(emptyList()) }.associateBy { it.appid }
        val out = counts.mapNotNull { (a, c) -> hits[a]?.takeIf { it.name.isNotBlank() && it.reviews >= 50 }?.let { it to c } }.take(20)
        if (hits.isNotEmpty()) friendFavCache = stamp to out   // a failed price lookup isn't remembered for the day
        out
    }

    fun hideRec(appid: Int) { db.setInts("recs_hidden", (db.intList("recs_hidden") + appid).distinct()); db.setJson("recs", JsonArray(recsJson(recs().filter { it.hit.appid != appid }))); bump() }

    private fun recsJson(list: List<Rec>) = list.map { r ->
        JsonObject(mapOf("appid" to JsonPrimitive(r.hit.appid), "name" to JsonPrimitive(r.hit.name), "tags" to JsonPrimitive(r.hit.tagIds.joinToString(",")),
            "pct" to JsonPrimitive(r.hit.reviewPct), "reviews" to JsonPrimitive(r.hit.reviews), "cents" to JsonPrimitive(r.hit.priceCents),
            "discount" to JsonPrimitive(r.hit.discount), "price" to JsonPrimitive(r.hit.priceText), "released" to JsonPrimitive(r.hit.released),
            "score" to JsonPrimitive(r.score), "because" to JsonPrimitive(r.because.joinToString("|"))))
    }

    /** Builds "games you might like" from your top tags via Steam store search. Returns how many it found. */
    suspend fun refreshRecs(force: Boolean = false): Int = withContext(Dispatchers.IO) {
        if (!force && ProgressStore.now() - db.lng("recs_at") < 5 * 86400 && recs().isNotEmpty()) return@withContext recs().size
        val names = runCatching { steam.tagNames() }.getOrDefault(emptyMap())
        if (names.isEmpty()) return@withContext recs().size
        val byName = names.entries.associate { it.value to it.key }
        val owned = db.query("SELECT g.appid, t.tags, g.playtime_forever, u.feel, u.status FROM games g LEFT JOIN store_tags t ON t.appid=g.appid LEFT JOIN user_game u ON u.appid=g.appid") {
            Triple(it.getInt(0), Taste.Owned(jlist(it.getStringOrNull(1)), it.getInt(2), if (it.isNull(3)) null else it.getInt(3), it.getStringOrNull(4)), Unit)
        }
        val w = Taste.weights(owned.map { it.second })
        val top = Taste.topTags(w, 5)
        val hits = ArrayList<StoreHit>()
        for (t in top) {
            val id = byName[t] ?: continue
            runCatching { hits += RecsParse.searchJson(steam.publicText("https://store.steampowered.com/search/results/?query&start=0&count=60&tags=$id&category1=998&infinite=1&cc=us&l=english")) }
        }
        // Pairs of your top tags find games that fit you on more than one axis.
        for ((a, b) in top.zipWithNext().take(2)) {
            val ia = byName[a] ?: continue; val ib = byName[b] ?: continue
            runCatching { hits += RecsParse.searchJson(steam.publicText("https://store.steampowered.com/search/results/?query&start=0&count=60&tags=$ia,$ib&category1=998&infinite=1&cc=us&l=english")) }
        }
        val ranked = Taste.rank(hits, w, names, owned.map { it.first }.toSet() + ownedApps(), db.intList("recs_hidden").toSet(), limit = 45)
        if (ranked.isNotEmpty()) { db.setJson("recs", JsonArray(recsJson(ranked))); db.set("recs_at", ProgressStore.now()); runCatching {
            // Wishlist games get their price from the wishlist (which may be a different edition): one source per game.
            val wished = runCatching { db.intList("store_wishlist").toSet() }.getOrDefault(emptySet())
            recordPrices(ranked.map { it.hit }.filter { it.appid !in wished }) } }
        bump()
        ranked.size
    }

    /** Store games that share this game's most specific tags, well reviewed and not owned. Cached per game for the session. */
    private val similarCache = lruMap<Int, List<StoreHit>>(REMEMBERED_PAGES)
    private var tagNameCache: Map<Int, String>? = null
    suspend fun similarOnStore(appid: Int): List<StoreHit> = withContext(Dispatchers.IO) {
        similarCache[appid]?.let { return@withContext it }
        val tags = game(appid)?.tags?.filter { it !in Taste.GENERIC }?.take(2) ?: return@withContext emptyList()
        if (tags.isEmpty()) return@withContext emptyList()
        val names = tagNameCache ?: runCatching { steam.tagNames() }.getOrDefault(emptyMap()).also { if (it.isNotEmpty()) tagNameCache = it }
        val ids = tags.mapNotNull { t -> names.entries.firstOrNull { it.value == t }?.key }
        if (ids.isEmpty()) return@withContext emptyList()
        val owned = gameMap().keys + ownedApps()
        val hits = runCatching { RecsParse.searchJson(steam.publicText("https://store.steampowered.com/search/results/?query&start=0&count=40&tags=${ids.joinToString(",")}&category1=998&infinite=1&cc=us&l=english")) }
            .getOrDefault(emptyList())
            .filter { it.appid !in owned && it.reviews >= 200 && it.reviewPct >= 75 }
            .sortedByDescending { it.reviewPct * kotlin.math.log10(it.reviews.toDouble()) }.take(10)
        similarCache[appid] = hits
        hits
    }

    // ------------------------------------------------------------------ cards
    data class OwnedCard(val appid: Int, val copies: Int, val foil: Boolean, val firstAt: Long)

    fun cards(): Map<Int, OwnedCard> = db.query("SELECT appid, copies, foil, first_at FROM cards") {
        OwnedCard(it.getInt(0), it.getInt(1), it.getInt(2) == 1, it.getLong(3))
    }.associateBy { it.appid }

    /** One game's card (a game page needs just this, not the whole binder). */
    fun card(appid: Int): OwnedCard? = db.one("SELECT appid, copies, foil, first_at FROM cards WHERE appid=?", appid) {
        OwnedCard(it.getInt(0), it.getInt(1), it.getInt(2) == 1, it.getLong(3))
    }

    /** Opens a pack if you have one. Returns the pulls plus which of them are new to your binder. */
    // Card-granting actions are synchronized: a double tap can't spend one pack twice or craft the same card twice.
    @Synchronized
    fun openPack(rng: Random = Random.Default): Pair<List<Cards.Pull>, Set<Int>>? {
        val pulls = Cards.openPack(_games.value, rng)
        if (pulls.isEmpty()) return null            // empty library: keep the pack for later
        if (!progress.usePack()) return null
        val owned = cards()
        val now = ProgressStore.now()
        val fresh = HashSet<Int>()
        db.tx {
            for (p in pulls) {
                val have = owned[p.game.appid]
                if (have == null && p.game.appid !in fresh) fresh += p.game.appid
                db.exec("INSERT INTO cards(appid, copies, foil, first_at, last_at) VALUES(?,1,?,?,?) ON CONFLICT(appid) DO UPDATE SET " +
                    "copies = copies + 1, foil = MAX(foil, excluded.foil, CASE WHEN copies + 1 >= ${Cards.COPIES_FOR_FOIL} THEN 1 ELSE 0 END), last_at = excluded.last_at",
                    p.game.appid, if (p.foil) 1 else 0, now, now)
            }
            db.insert("INSERT INTO pack_log(opened_at, cards) VALUES(?,?)", now, pulls.joinToString(",") { "${it.game.appid}" })
        }
        pulls.filter { it.rarity == Cards.Rarity.LEGENDARY }.forEach { _ -> progress.log("legendary") }
        bump()
        return pulls to fresh
    }

    /**
     * Cards in your binder grow rarer as you play. Returns the ones that went up a tier since last time
     * (first call just remembers where everything is).
     */
    fun evolvedCards(): List<Pair<GameView, Cards.Rarity>> {
        val owned = cards().keys
        val gm = gameMap()
        val seen = (db.getJson("rarity_seen") as? JsonObject)?.mapValues { (it.value as? JsonPrimitive)?.content?.toIntOrNull() ?: 0 }
        val now = owned.mapNotNull { a -> gm[a]?.let { a.toString() to Cards.rarity(it).ordinal } }.toMap()
        db.setJson("rarity_seen", JsonObject(now.mapValues { JsonPrimitive(it.value) }))
        if (seen == null) return emptyList()
        return now.filter { (a, r) -> seen[a] != null && r > seen.getValue(a) }.map { (a, r) -> gm.getValue(a.toInt()) to Cards.Rarity.entries[r] }
    }

    /** Every copy beyond the first is a shard, minus what you've spent crafting. */
    fun shards(): Int = (db.long("SELECT COALESCE(SUM(copies - 1), 0) FROM cards").toInt() - db.int("shards_spent")).coerceAtLeast(0)

    /** Spare shards can buy a fresh pack when there's nothing you want to craft. */
    @Synchronized
    fun tradeShardsForPack(): Boolean {
        if (shards() < SHARDS_PER_PACK) return false
        db.tx {   // both or neither
            db.addInt("shards_spent", SHARDS_PER_PACK)
            progress.addPacks(1)
        }
        bump(); return true
    }

    /** Crafts a card you don't have yet. Returns false if you can't afford it or already own it. */
    @Synchronized
    fun craft(appid: Int): Boolean {
        val g = game(appid) ?: return false
        if (appid in cards()) return false
        val cost = Cards.craftCost(Cards.rarity(g))
        if (shards() < cost) return false
        val now = ProgressStore.now()
        db.tx {
            db.addInt("shards_spent", cost)
            db.exec("INSERT OR IGNORE INTO cards(appid, copies, foil, first_at, last_at) VALUES(?,1,0,?,?)", appid, now, now)
        }
        progress.log("craft", appid)
        bump()
        return true
    }

    /** Pays out (once) for every genre set you've completed. Returns the newly completed sets. */
    @Synchronized
    fun claimSets(): List<String> {
        val done = Cards.sets(_games.value, cards().keys).filter { it.complete }.map { it.group }
        return done.filter { progress.grantPacks(Cards.SET_PACKS, "set:$it") }.onEach { progress.log("set") }.also { if (it.isNotEmpty()) bump() }
    }

    /** A finished session earns a copy of that game's card (once per session). Returns true if it was new to the binder. */
    @Synchronized
    fun sessionCard(appid: Int, sid: Long): Boolean? {
        if (db.str("session_card:$sid").isNotEmpty()) return null
        val isNew = appid !in cards()
        val now = ProgressStore.now()
        db.tx {
            db.set("session_card:$sid", "1")
            db.exec("INSERT INTO cards(appid, copies, foil, first_at, last_at) VALUES(?,1,0,?,?) ON CONFLICT(appid) DO UPDATE SET " +
                "copies = copies + 1, foil = MAX(foil, CASE WHEN copies + 1 >= ${Cards.COPIES_FOR_FOIL} THEN 1 ELSE 0 END), last_at = excluded.last_at", appid, now, now)
        }
        bump()
        return isNew
    }

    fun dailyDrawReady(today: java.time.LocalDate = java.time.LocalDate.now()): Boolean =
        db.str("daily_draw") != today.toString() && _games.value.isNotEmpty()

    /** Today's free card. Returns the pull and whether it's new to your binder, or null if already drawn today. */
    @Synchronized
    fun dailyDraw(today: java.time.LocalDate = java.time.LocalDate.now(), rng: Random = Random.Default): Pair<Cards.Pull, Boolean>? {
        if (!dailyDrawReady(today)) return null
        val p = Cards.dailyDraw(_games.value, rng) ?: return null
        val isNew = p.game.appid !in cards()
        val now = ProgressStore.now()
        db.tx {
            db.set("daily_draw", today.toString())
            db.exec("INSERT INTO cards(appid, copies, foil, first_at, last_at) VALUES(?,1,?,?,?) ON CONFLICT(appid) DO UPDATE SET " +
                "copies = copies + 1, foil = MAX(foil, excluded.foil, CASE WHEN copies + 1 >= ${Cards.COPIES_FOR_FOIL} THEN 1 ELSE 0 END), last_at = excluded.last_at",
                p.game.appid, if (p.foil) 1 else 0, now, now)
        }
        if (p.rarity == Cards.Rarity.LEGENDARY) progress.log("legendary")
        progress.log("daily_draw")
        bump()
        return p to isNew
    }

    // ------------------------------------------------------------------ welcome
    /** One-time XP for games already played before installing, so day one feels like progress. */
    fun welcomeBonus(): Rewards? {
        val played = _games.value.count { it.playtime > 0 }
        if (played == 0 || db.long("SELECT COUNT(*) FROM xp_events WHERE ref='welcome:v1'") > 0) return null
        val before = progress.level().level
        val amount = minOf(WELCOME_MAX_XP, played * WELCOME_XP_PER_GAME)
        progress.award("welcome", "welcome:v1", amount, label = "Welcome bonus: $played games already played")
        val r = progress.evaluate(gameMap())
        r.xp += amount
        r.levelBefore = before
        return r
    }

    /** New in the native app: three starter packs for everyone, once. */
    fun starterPacks(): Int = if (progress.grantPacks(3, "starter:v2")) 3 else 0

    companion object {
        const val SYNC_GAP = 30 * 60L
        const val COMEBACK_GAP = 60 * 86400L
        const val WELCOME_XP_PER_GAME = 10
        const val WELCOME_MAX_XP = 1500
    }
}

/**
 * A JSON array of strings (how tags, genres and categories are stored) read without building a JSON tree: loading the
 * library reads thousands of them. Anything that isn't a plain array of strings returns null, and the caller falls back
 * to the full JSON parser, so the answer is always the same as before.
 */
internal fun fastStrings(s: String): List<String>? {
    var i = 0
    val n = s.length
    fun ws() { while (i < n && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++ }
    ws()
    if (i >= n || s[i] != '[') return null
    i++; ws()
    val out = ArrayList<String>()
    if (i < n && s[i] == ']') { i++; ws(); return if (i == n) out else null }
    val sb = StringBuilder()
    while (true) {
        if (i >= n || s[i] != '"') return null
        i++
        sb.setLength(0)
        while (true) {
            if (i >= n) return null
            val ch = s[i++]
            when {
                ch == '"' -> break
                ch < ' ' -> return null
                ch == '\\' -> {
                    if (i >= n) return null
                    when (s[i++]) {
                        '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                        'u' -> {
                            if (i + 4 > n) return null
                            var code = 0
                            repeat(4) { val h = s[i++]; val d = when (h) { in '0'..'9' -> h - '0'; in 'a'..'f' -> h - 'a' + 10; in 'A'..'F' -> h - 'A' + 10; else -> return null }; code = code * 16 + d }
                            sb.append(code.toChar())
                        }
                        else -> return null
                    }
                }
                else -> sb.append(ch)
            }
        }
        out += sb.toString()
        ws()
        if (i >= n) return null
        when (s[i++]) {
            ',' -> ws()
            ']' -> { ws(); return if (i == n) out else null }
            else -> return null
        }
    }
}
