package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.InstantGaming
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Instant Gaming prices for store games, asked for only while a screen that shows them is open (never in the
 * background), at most two at a time, and remembered per game for a day in the settings store (`ig_cache`).
 *
 * Privacy: the request carries the game's name and nothing else. No cookies (none are sent or kept), never the Steam key
 * or the Steam store sign-in, and only ever to www.instant-gaming.com (a redirect anywhere else is refused).
 * Turned off in Settings ("Show Instant Gaming prices"), nothing is asked at all.
 */
class InstantGamingStore(private val db: Db, client: OkHttpClient? = null) {
    private val http: OkHttpClient by lazy {
        (client ?: SteamClient.defaultHttp).newBuilder()
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false)       // a redirect is never followed: nothing reaches another site
            .followSslRedirects(false)
            .callTimeout(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->      // checked before connecting, too
                if (chain.request().url.host != InstantGaming.HOST) throw IOException("refusing to leave Instant Gaming")
                chain.proceed(chain.request())
            }
            .addNetworkInterceptor { chain ->
                if (chain.request().url.host != InstantGaming.HOST) throw IOException("refusing to leave Instant Gaming")
                chain.proceed(chain.request())
            }.build()
    }

    var enabled: Boolean
        get() = db.bool(ON, true)
        set(v) { db.set(ON, v); if (!v) db.remove(CACHE) }

    /** The one-time "what is Instant Gaming" line has been read and put away. */
    var infoSeen: Boolean
        get() = db.bool(INFO_SEEN)
        set(v) = db.set(INFO_SEEN, v)

    /** What we last found for this game, however old (the screen shows it while a fresh look happens). */
    fun cached(appid: Int): InstantGaming.Result? = (db.getJson(CACHE) as? JsonObject)?.get(appid.toString())?.let { decode(it) }

    /**
     * The answer for one game: the remembered one while it's fresh, else a new look. Null when the feature is off.
     * Callers on screens only; never call this from a worker.
     */
    suspend fun lookup(appid: Int, steamName: String, now: Long = ProgressStore.now()): InstantGaming.Result? = withContext(Dispatchers.IO) {
        if (!enabled || appid <= 0 || steamName.isBlank()) return@withContext null
        cached(appid)?.takeIf { InstantGaming.fresh(it, now) }?.let { return@withContext it }
        // One look per game at a time, however many cards ask for it.
        val mine = CompletableDeferred<InstantGaming.Result?>()
        val running = synchronized(inflight) { inflight[appid] ?: run { inflight[appid] = mine; null } }
        if (running != null) return@withContext running.await()
        try {
            val r = gate.withPermit {
                cached(appid)?.takeIf { InstantGaming.fresh(it, now) } ?: fetch(appid, steamName, now)
            }
            mine.complete(r); r
        } catch (e: Throwable) {
            mine.complete(null); throw e
        } finally {
            synchronized(inflight) { inflight.remove(appid) }
        }
    }

    private fun fetch(appid: Int, steamName: String, now: Long): InstantGaming.Result? {
        if (!enabled) return null
        // Just turned away by Cloudflare: don't knock again for a while (every card would otherwise try).
        if (System.currentTimeMillis() < blockedUntil) return InstantGaming.Result(InstantGaming.Status.BLOCKED, null, now)
        politeWait()
        val parsed = try {
            http.newCall(request(steamName)).execute().use { r ->
                if (r.isRedirect) InstantGaming.Parsed.Unreadable
                else InstantGaming.parse(r.body?.string() ?: "", r.code)
            }
        } catch (e: IOException) {
            // Offline or a refused redirect: nothing remembered, so it's tried again next time the screen opens.
            return InstantGaming.Result(InstantGaming.Status.FAILED, null, now)
        }
        if (parsed == InstantGaming.Parsed.Blocked) blockedUntil = System.currentTimeMillis() + BLOCK_PAUSE_MS
        val result = InstantGaming.result(parsed, steamName, isDlc(appid), now)
        save(appid, result)
        return result
    }

    /** The search request: the name, US dollars, a phone browser's user agent, nothing else. */
    internal fun request(steamName: String): Request {
        val url = HttpUrl.Builder().scheme("https").host(InstantGaming.HOST).addPathSegments("en/search/")
            .addQueryParameter("q", InstantGaming.searchTerm(steamName)).addQueryParameter("currency", InstantGaming.CURRENCY).build()
        return Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
    }

    /** Whether a Steam app is DLC, when the library already knows (owned DLC names, store details); null otherwise. */
    private fun isDlc(appid: Int): Boolean? = runCatching {
        if (db.long("SELECT COUNT(*) FROM dlc_names WHERE appid=?", appid) > 0) return@runCatching true
        val type = db.one("SELECT type FROM appdetails WHERE appid=? AND ok=1", appid) { it.getString(0) }
            ?: db.one("SELECT type FROM store_tags WHERE appid=?", appid) { it.getString(0) }
        type?.takeIf { it.isNotBlank() }?.let { it.equals("dlc", true) }
    }.getOrNull()

    /** Remembers an answer (also how tests and the screen tour seed one). */
    internal fun save(appid: Int, r: InstantGaming.Result) = synchronized(LOCK) {
        val old = (db.getJson(CACHE) as? JsonObject).orEmpty()
        // Keeps the newest answers only (a week at most, and a bounded number), so the settings row stays small.
        val kept = (old + (appid.toString() to encode(r))).entries
            .mapNotNull { (k, v) -> decode(v)?.let { k to (v to it.checkedAt) } }
            .filter { r.checkedAt - it.second.second < KEEP_SECONDS }
            .sortedByDescending { it.second.second }.take(MAX_ENTRIES)
            .associate { it.first to it.second.first }
        db.setJson(CACHE, JsonObject(kept))
    }

    private fun encode(r: InstantGaming.Result): JsonObject {
        val m = linkedMapOf<String, kotlinx.serialization.json.JsonElement>("s" to JsonPrimitive(r.status.name), "t" to JsonPrimitive(r.checkedAt))
        r.offer?.let { o ->
            m["id"] = JsonPrimitive(o.prodId); m["n"] = JsonPrimitive(o.name); m["seo"] = JsonPrimitive(o.seoName)
            o.cents?.let { m["c"] = JsonPrimitive(it) }; m["p"] = JsonPrimitive(o.priceText)
            o.currency?.let { m["cur"] = JsonPrimitive(it) }; m["st"] = JsonPrimitive(o.inStock)
        }
        return JsonObject(m)
    }

    private fun decode(e: kotlinx.serialization.json.JsonElement): InstantGaming.Result? = runCatching {
        val o = e as JsonObject
        fun s(k: String) = o[k]?.jsonPrimitive?.content
        val status = InstantGaming.Status.valueOf(s("s")!!)
        val at = o["t"]!!.jsonPrimitive.longOrNull!!
        val offer = if (status == InstantGaming.Status.FOUND) InstantGaming.Offer(o["id"]!!.jsonPrimitive.intOrNull!!, s("n") ?: "", s("seo") ?: "",
            o["c"]?.jsonPrimitive?.intOrNull, s("p") ?: "", s("cur"), o["st"]?.jsonPrimitive?.booleanOrNull ?: false) else null
        InstantGaming.Result(status, offer, at)
    }.getOrNull()

    companion object {
        const val ON = "ig_on"
        const val CACHE = "ig_cache"
        const val INFO_SEEN = "ig_info_seen"
        const val MAX_ENTRIES = 150
        const val KEEP_SECONDS = 7L * 86400
        const val BLOCK_PAUSE_MS = 30L * 60 * 1000
        /** A phone browser (the site answers plain clients with a challenge more often). */
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val GAP_MS = 400L

        private val LOCK = Any()
        /** At most two pages at a time, for the whole app. */
        private val gate = Semaphore(2)
        private val inflight = HashMap<Int, CompletableDeferred<InstantGaming.Result?>>()
        @Volatile private var blockedUntil = 0L
        private var lastAt = 0L

        /** Spaces requests a little, so opening a screen doesn't fire a burst. */
        private fun politeWait() {
            val wait = synchronized(LOCK) {
                val nowMs = System.currentTimeMillis()
                val at = maxOf(nowMs, lastAt + GAP_MS); lastAt = at; at - nowMs
            }
            if (wait > 0) Thread.sleep(wait)
        }

        /** For tests: forget the pause after a Cloudflare page. */
        internal fun resetForTests() { blockedUntil = 0L; synchronized(inflight) { inflight.clear() } }
    }
}
