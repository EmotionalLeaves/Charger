package com.emotionalleaves.gamelibrary.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A friendly, key-free error. kind: offline, auth, notfound, other. */
class SteamError(message: String, val kind: String = "other", val code: Int = 0) : Exception(message)

data class OwnedGame(
    val appid: Int, val name: String, val playtimeForever: Int = 0, val playtime2Weeks: Int = 0,
    val lastPlayed: Long = 0, val hasStats: Boolean = false,
)

data class AppDetails(
    val appid: Int, val ok: Boolean, val type: String = "", val isFree: Boolean = false, val shortDescription: String = "",
    val headerImage: String = "", val genres: List<String> = emptyList(), val categories: List<String> = emptyList(),
    val dlc: List<Int> = emptyList(),
)

/** Screenshots (thumbnail, full) and trailers (name, thumbnail, HLS stream) from store appdetails. */
data class Media(val shots: List<Pair<String, String>>, val trailers: List<Triple<String, String, String>>)

data class StoreItem(val tags: List<String>, val type: String, val isFree: Boolean)

/** A Steam friend. state: 0 offline, 1 online, 2 busy, 3 away, 4 snooze, 5 looking to trade, 6 looking to play. */
data class Friend(val steamid: String, val name: String, val avatar: String, val state: Int, val gameId: Int?, val gameName: String?, val lastOff: Long) {
    val playing get() = gameId != null
    val online get() = state != 0 || playing
}

data class Achievement(val name: String, val achieved: Boolean, val icon: String, val at: Long, val desc: String = "", val pct: Float = -1f, val api: String = "")

/** Parsing is pure so it can be unit-tested with saved responses. */
object SteamParse {
    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString || it.intOrNull != null }?.content
    private fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.intOrNull ?: (this as? JsonPrimitive)?.content?.toIntOrNull()
    private fun JsonElement?.lng(): Long? = (this as? JsonPrimitive)?.longOrNull
    private fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull ?: (this as? JsonPrimitive)?.intOrNull?.let { it != 0 }

    fun parse(text: String): JsonElement = Json.parseToJsonElement(text)

    sealed interface Profile { data class Id(val id: String) : Profile; data class Vanity(val name: String) : Profile }

    fun parseProfileInput(text: String): Profile? {
        val t = text.trim().trimEnd('/')
        if (t.isEmpty()) return null
        Regex("steamcommunity\\.com/profiles/(\\d{17})").find(t)?.let { return Profile.Id(it.groupValues[1]) }
        Regex("steamcommunity\\.com/id/([^/?#]+)").find(t)?.let { return Profile.Vanity(it.groupValues[1]) }
        if (Regex("7656\\d{13}").matches(t)) return Profile.Id(t)
        if (Regex("[A-Za-z0-9_-]{2,32}").matches(t)) return Profile.Vanity(t)
        return null
    }

    fun resolveVanity(j: JsonElement): String? {
        val r = j.obj()?.get("response").obj() ?: return null
        return if (r["success"].int() == 1) r["steamid"].str() else null
    }

    fun ownedHidden(j: JsonElement): Boolean {
        val r = j.obj()?.get("response").obj() ?: return true
        return "games" !in r && (r["game_count"].int() ?: 0) == 0
    }

    fun owned(j: JsonElement): List<OwnedGame> = j.obj()?.get("response").obj()?.get("games").arr()?.mapNotNull { e ->
        val g = e.obj() ?: return@mapNotNull null
        val id = g["appid"].int() ?: return@mapNotNull null
        OwnedGame(
            id, g["name"].str() ?: "App $id", g["playtime_forever"].int() ?: 0, g["playtime_2weeks"].int() ?: 0,
            g["rtime_last_played"].lng() ?: 0, g["has_community_visible_stats"].bool() ?: false,
        )
    } ?: emptyList()

    fun playerSummary(j: JsonElement): Pair<String, String>? {
        val p = j.obj()?.get("response").obj()?.get("players").arr()?.firstOrNull().obj() ?: return null
        return (p["personaname"].str() ?: "") to (p["avatarfull"].str() ?: "")
    }

    /** SteamSpy appdetails → (median, average) minutes played; null when SteamSpy has no data (zeros). */
    fun spyLength(j: JsonElement): Pair<Int, Int>? {
        val o = j.obj() ?: return null
        val med = o["median_forever"].int() ?: 0
        val avg = o["average_forever"].int() ?: 0
        return if (med <= 0 && avg <= 0) null else med to avg
    }

    /** Steam ids from ISteamUser/GetFriendList (only real friends, not blocked or pending). */
    fun friendIds(j: JsonElement): List<String> =
        j.obj()?.get("friendslist").obj()?.get("friends").arr()?.mapNotNull { f ->
            val o = f.obj() ?: return@mapNotNull null
            o["steamid"].str()?.takeIf { (o["relationship"].str() ?: "friend") == "friend" }
        } ?: emptyList()

    /** Friend summaries from GetPlayerSummaries: who's online, and what they're playing (gameid + name) if their profile shows it. */
    fun friends(j: JsonElement): List<Friend> =
        j.obj()?.get("response").obj()?.get("players").arr()?.mapNotNull { e ->
            val o = e.obj() ?: return@mapNotNull null
            Friend(o["steamid"].str() ?: return@mapNotNull null, o["personaname"].str() ?: "Friend", o["avatarfull"].str() ?: o["avatarmedium"].str() ?: "",
                o["personastate"].int() ?: 0, o["gameid"].str()?.toIntOrNull(), o["gameextrainfo"].str(), o["lastlogoff"].lng() ?: 0L)
        } ?: emptyList()

    private fun stripHtml(s: String) = s.replace(Regex("<[^>]+>"), "").replace("&quot;", "\"").replace("&amp;", "&")
        .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").trim()

    fun appDetails(appid: Int, j: JsonElement): AppDetails {
        val e = j.obj()?.get(appid.toString()).obj()
        if (e?.get("success").bool() != true) return AppDetails(appid, false)
        val d = e?.get("data").obj() ?: return AppDetails(appid, false)
        return AppDetails(
            appid, true, d["type"].str() ?: "", d["is_free"].bool() ?: false, stripHtml(d["short_description"].str() ?: ""),
            d["header_image"].str() ?: "",
            d["genres"].arr()?.mapNotNull { it.obj()?.get("description").str() } ?: emptyList(),
            d["categories"].arr()?.mapNotNull { it.obj()?.get("description").str() } ?: emptyList(),
            d["dlc"].arr()?.mapNotNull { it.int() } ?: emptyList(),
        )
    }

    private val STORE_TYPE = mapOf(0 to "game", 1 to "demo", 4 to "dlc", 6 to "software", 7 to "video", 8 to "hardware", 11 to "music")

    fun media(appid: Int, j: JsonElement): Media {
        val d = j.obj()?.get(appid.toString()).obj()?.get("data").obj() ?: return Media(emptyList(), emptyList())
        val shots = d["screenshots"].arr()?.mapNotNull { s -> val o = s.obj(); val t = o?.get("path_thumbnail").str(); val f = o?.get("path_full").str(); if (t != null && f != null) t to f else null } ?: emptyList()
        val movies = d["movies"].arr()?.mapNotNull { m ->
            val o = m.obj() ?: return@mapNotNull null
            val hls = o["hls_h264"].str() ?: return@mapNotNull null
            Triple(o["name"].str() ?: "Trailer", o["thumbnail"].str() ?: "", hls)
        } ?: emptyList()
        return Media(shots, movies)
    }

    /** API name -> % of all players who have it. */
    fun globalPercents(j: JsonElement): Map<String, Float> = j.obj()?.get("achievementpercentages").obj()?.get("achievements").arr()?.mapNotNull { a ->
        val o = a.obj() ?: return@mapNotNull null
        val n = o["name"].str() ?: return@mapNotNull null
        val p = (o["percent"] as? JsonPrimitive)?.content?.toFloatOrNull() ?: return@mapNotNull null
        n to p
    }?.toMap() ?: emptyMap()

    fun tagList(j: JsonElement): Map<Int, String> = j.obj()?.get("response").obj()?.get("tags").arr()?.mapNotNull { t ->
        val o = t.obj() ?: return@mapNotNull null
        val id = o["tagid"].int() ?: return@mapNotNull null
        id to (o["name"].str()?.trim() ?: return@mapNotNull null)
    }?.toMap() ?: emptyMap()

    fun storeItems(j: JsonElement, names: Map<Int, String>): Map<Int, StoreItem> {
        val out = HashMap<Int, StoreItem>()
        j.obj()?.get("response").obj()?.get("store_items").arr()?.forEach { e ->
            val it = e.obj() ?: return@forEach
            val id = (it["appid"] ?: it["id"]).int() ?: return@forEach
            if ((it["success"].int() ?: 1) != 1) return@forEach
            val tags = it["tags"].arr()?.mapNotNull { t -> t.obj() }?.sortedByDescending { t -> t["weight"].int() ?: 0 }
                ?.mapNotNull { t -> names[t["tagid"].int() ?: -1] } ?: emptyList()
            out[id] = StoreItem(tags, STORE_TYPE[it["type"].int()] ?: "", it["is_free"].bool() ?: false)
        }
        return out
    }

    fun achievements(player: JsonElement, schema: JsonElement?): List<Achievement> {
        val names = HashMap<String, Pair<String, Pair<String, String>>>()
        val descs = HashMap<String, String>()
        schema?.obj()?.get("game").obj()?.get("availableGameStats").obj()?.get("achievements").arr()?.forEach { a ->
            val o = a.obj() ?: return@forEach
            val api = o["name"].str() ?: return@forEach
            names[api] = (o["displayName"].str() ?: api) to ((o["icon"].str() ?: "") to (o["icongray"].str() ?: ""))
            o["description"].str()?.let { descs[api] = it }
        }
        return player.obj()?.get("playerstats").obj()?.get("achievements").arr()?.mapNotNull { a ->
            val o = a.obj() ?: return@mapNotNull null
            val api = o["apiname"].str() ?: return@mapNotNull null
            val got = (o["achieved"].int() ?: 0) == 1
            val meta = names[api]
            Achievement(meta?.first ?: api, got, (if (got) meta?.second?.first else meta?.second?.second) ?: "", o["unlocktime"].lng() ?: 0, descs[api] ?: "", -1f, api)
        } ?: emptyList()
    }

    fun dlcName(appid: Int, j: JsonElement): String? =
        j.obj()?.get(appid.toString()).obj()?.takeIf { it["success"].bool() == true }?.get("data").obj()?.get("name").str()
}

/** Steam store "userdata": what a logged-in account owns, including DLC the Web API never reports. */
object StoreParse {
    /** Wishlisted app ids from the same userdata document (newer format: objects with "appid"). */
    fun wishlist(text: String): List<Int> = runCatching {
        val o = Json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject ?: return emptyList()
        (o["rgWishlist"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { e ->
            (e as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull()
                ?: (e as? kotlinx.serialization.json.JsonObject)?.get("appid")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() }
        } ?: emptyList()
    }.getOrDefault(emptyList())

    /** null when the answer isn't a logged-in userdata document (logged out answers with empty lists). */
    fun ownedApps(text: String): List<Int>? = runCatching {
        val o = Json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject ?: return null
        val arr = o["rgOwnedApps"] as? kotlinx.serialization.json.JsonArray ?: return null
        arr.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() }
    }.getOrNull()

    /** Only Steam's own cookies are ever sent, and only to store.steampowered.com. */
    fun cookieOk(cookie: String?): Boolean = !cookie.isNullOrBlank() && "steamLoginSecure=" in cookie
}

object SteamUrls {
    private const val CDN = "https://shared.cloudflare.steamstatic.com/store_item_assets/steam/apps"
    fun cover(appid: Int) = "$CDN/$appid/library_600x900.jpg"
    fun header(appid: Int) = "$CDN/$appid/header.jpg"
    fun capsule(appid: Int) = "$CDN/$appid/capsule_184x69.jpg"
    fun hero(appid: Int) = "$CDN/$appid/library_hero.jpg"
    /** The game's transparent title logo (what Steam's library shows over the hero art). Not every game has one. */
    fun logo(appid: Int) = "https://shared.steamstatic.com/store_item_assets/steam/apps/$appid/logo.png"
    fun run(appid: Int) = "steam://rungameid/$appid"
    fun store(appid: Int) = "https://store.steampowered.com/app/$appid/"
}

/** The Steam key only ever goes to api.steampowered.com, and it never appears in an error message. */
class SteamClient(var apiKey: String, client: OkHttpClient? = null) {
    // Built on first use, not when the app starts: an OkHttp client sets up TLS (loads the system certificates), which
    // used to cost the main thread a noticeable moment before the first frame.
    private val http: OkHttpClient by lazy { client ?: defaultHttp }
    private var lastStore = 0L
    var storeGapMs = 1600L

    private fun get(url: String, params: Map<String, String>, withKey: Boolean): JsonElement {
        val base = url.toHttpUrl()
        if (withKey && base.host != API_HOST) throw SteamError("refusing to send key")
        val u = base.newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
            if (withKey) addQueryParameter("key", apiKey)
        }.build()
        val resp = try {
            http.newCall(Request.Builder().url(u).header("User-Agent", "GameLibrary/2").build()).execute()
        } catch (e: IOException) {
            throw SteamError("Couldn't reach Steam", "offline")
        }
        resp.use { r ->
            if (r.code == 401 || r.code == 403) throw SteamError("Steam didn't accept the API key", "auth", r.code)
            if (r.code == 429) throw SteamError("Steam asked us to slow down", "other", 429)
            if (r.code >= 400) throw SteamError("Steam answered ${r.code}", if (r.code == 404) "notfound" else "other", r.code)
            // The download itself can fail halfway on mobile data: that's "offline", not a crash.
            val body = try { r.body?.string() } catch (e: IOException) { throw SteamError("Couldn't reach Steam", "offline") } ?: throw SteamError("Empty answer from Steam")
            return runCatching { SteamParse.parse(body) }.getOrElse { throw SteamError("Steam sent something unexpected") }
        }
    }

    private fun api(path: String, vararg params: Pair<String, String>) = get("https://$API_HOST/$path", params.toMap(), true)

    private val cookieHttp by lazy { http.newBuilder().followRedirects(false).followSslRedirects(false).build() }

    @Synchronized
    private fun storeWait() {
        val gap = System.currentTimeMillis() - lastStore
        if (gap < storeGapMs) Thread.sleep(storeGapMs - gap)
        lastStore = System.currentTimeMillis()
    }

    fun resolve(text: String): String = when (val p = SteamParse.parseProfileInput(text)) {
        null -> throw SteamError("That doesn't look like a profile link or name", "notfound")
        is SteamParse.Profile.Id -> p.id
        is SteamParse.Profile.Vanity -> SteamParse.resolveVanity(api("ISteamUser/ResolveVanityURL/v1/", "vanityurl" to p.name))
            ?: throw SteamError("Couldn't find that Steam profile", "notfound")
    }

    /** Your friends' ids, or null when your friends list is private (Steam answers 401 for that, which isn't a key problem). */
    fun friendIds(steamid: String): List<String>? = try {
        SteamParse.friendIds(api("ISteamUser/GetFriendList/v1/", "steamid" to steamid, "relationship" to "friend"))
    } catch (e: SteamError) { if (e.code == 401) null else throw e }   // 401 = private friends list; 403 = a real key problem

    /** Summaries for up to 100 people per call. */
    fun friendSummaries(ids: List<String>): List<Friend> = ids.chunked(100).flatMap {
        SteamParse.friends(api("ISteamUser/GetPlayerSummaries/v2/", "steamids" to it.joinToString(",")))
    }

    fun summary(steamid: String) = SteamParse.playerSummary(api("ISteamUser/GetPlayerSummaries/v2/", "steamids" to steamid))
    /** A friend's games (ids and minutes only). Private libraries come back empty. */
    fun friendOwned(steamid: String): List<Pair<Int, Int>> =
        api("IPlayerService/GetOwnedGames/v1/", "steamid" to steamid, "include_played_free_games" to "1", "format" to "json")
            .let { SteamParse.owned(it) }.map { it.appid to it.playtimeForever }

    fun ownedRaw(steamid: String) = api("IPlayerService/GetOwnedGames/v1/", "steamid" to steamid, "include_appinfo" to "1",
        "include_played_free_games" to "1", "format" to "json")

    fun achievements(steamid: String, appid: Int): List<Achievement> {
        val player = runCatching { api("ISteamUserStats/GetPlayerAchievements/v1/", "steamid" to steamid, "appid" to "$appid", "l" to "english") }
            // 400/404 means the game has no achievements. Anything else (rate limit, Steam down) is an error, never "zero".
            .getOrElse { e -> if (e is SteamError && (e.code == 400 || e.code == 404)) return emptyList() else throw e }
        // Without the schema, names fall back to internal ids, so a hiccup here is an error rather than a half answer.
        val schema = try { api("ISteamUserStats/GetSchemaForGame/v2/", "appid" to "$appid", "l" to "english") }
            catch (e: SteamError) { if (e.code == 400 || e.code == 404) null else throw e }
        val list = SteamParse.achievements(player, schema)
        // How rare each one is (public stats, no key needed).
        val pct = runCatching { SteamParse.globalPercents(get("https://$API_HOST/ISteamUserStats/GetGlobalAchievementPercentagesForApp/v2/", mapOf("gameid" to "$appid"), false)) }.getOrDefault(emptyMap())
        return if (pct.isEmpty()) list else list.map { it.copy(pct = pct[it.api] ?: -1f) }
    }

    fun appDetails(appid: Int): AppDetails {
        storeWait()
        return SteamParse.appDetails(appid, get("https://store.steampowered.com/api/appdetails", mapOf("appids" to "$appid", "l" to "english"), false))
    }

    fun media(appid: Int): Media {
        storeWait()
        return SteamParse.media(appid, get("https://store.steampowered.com/api/appdetails", mapOf("appids" to "$appid", "l" to "english"), false))
    }

    fun dlcName(appid: Int): String? {
        storeWait()
        return SteamParse.dlcName(appid, get("https://store.steampowered.com/api/appdetails", mapOf("appids" to "$appid", "filters" to "basic"), false))
    }

    /** Owned apps from the store, using the login cookie from the in-app Steam sign-in. */
    /** Owned apps plus wishlist from the store userdata. */
    fun storeUserdata(cookie: String): Pair<List<Int>, List<Int>> {
        val req = Request.Builder().url("https://store.steampowered.com/dynamicstore/userdata/?t=${System.currentTimeMillis()}")
            .header("Cookie", cookie).header("User-Agent", "Mozilla/5.0 (Linux; Android 14) GameLibrary/2").build()
        check(req.url.host == STORE_HOST)
        // Never follows redirects: the sign-in cookie must only ever reach store.steampowered.com.
        val text = try { cookieHttp.newCall(req).execute().use {
            if (it.isRedirect) throw SteamError("Signed out of the Steam store", "auth")
            if (it.code >= 400) throw SteamError("Steam store answered ${it.code}"); it.body?.string() ?: "" } }
        catch (e: IOException) { throw SteamError("Couldn't reach Steam", "offline") }
        val apps = StoreParse.ownedApps(text) ?: throw SteamError("Steam store sent something unexpected")
        if (apps.isEmpty()) throw SteamError("Signed out of the Steam store", "auth")
        return apps to StoreParse.wishlist(text)
    }

    /** Prices, discounts and ratings for up to 50 apps at a time (US store). */
    fun storePrices(appids: List<Int>): List<StoreHit> {
        val q = "{\"ids\":[${appids.joinToString(",") { "{\"appid\":$it}" }}],\"context\":{\"language\":\"english\",\"country_code\":\"US\"}," +
            "\"data_request\":{\"include_all_purchase_options\":true,\"include_reviews\":true}}"
        val u = "https://$API_HOST/IStoreBrowseService/GetItems/v1/".toHttpUrl().newBuilder().addQueryParameter("input_json", q).build()
        return RecsParse.storeItemsDetailed(publicText(u.toString(), store = false))
    }

    fun storeOwned(cookie: String): List<Int> {
        val req = Request.Builder().url("https://store.steampowered.com/dynamicstore/userdata/?t=${System.currentTimeMillis()}")
            .header("Cookie", cookie).header("User-Agent", "Mozilla/5.0 (Linux; Android 14) GameLibrary/2").build()
        check(req.url.host == STORE_HOST)
        // Never follows redirects: the sign-in cookie must only ever reach store.steampowered.com.
        val text = try { cookieHttp.newCall(req).execute().use {
            if (it.isRedirect) throw SteamError("Signed out of the Steam store", "auth")
            if (it.code >= 400) throw SteamError("Steam store answered ${it.code}"); it.body?.string() ?: "" } }
        catch (e: IOException) { throw SteamError("Couldn't reach Steam", "offline") }
        val apps = StoreParse.ownedApps(text) ?: throw SteamError("Steam store sent something unexpected")
        if (apps.isEmpty()) throw SteamError("Signed out of the Steam store", "auth")
        return apps
    }

    /** Plain GET of a public page/JSON (no key, no cookies), store-rate-limited. */
    fun publicText(url: String, store: Boolean = true): String {
        if (store) storeWait()
        val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Linux; Android 14) GameLibrary/2").build()
        return try { http.newCall(req).execute().use { if (it.code >= 400) throw SteamError("Answered ${it.code}"); it.body?.string() ?: "" } }
        catch (e: IOException) { throw SteamError("Couldn't reach the store", "offline") }
    }

    private var lastSpy = 0L

    /** Typical playtime from SteamSpy (public, no key): (median, average) minutes among people who played, or null if unknown. */
    @Synchronized
    fun spyLength(appid: Int): Pair<Int, Int>? {
        val gap = System.currentTimeMillis() - lastSpy
        if (gap < 1100) Thread.sleep(1100 - gap)   // SteamSpy asks for at most one request a second
        lastSpy = System.currentTimeMillis()
        return SteamParse.spyLength(SteamParse.parse(publicText("https://steamspy.com/api.php?request=appdetails&appid=$appid", store = false)))
    }

    /**
     * The developer's latest posts for a game (Steam's public news feed). Never sends the API key or any cookie:
     * this endpoint is public. Steam trims each post to [maxLength] characters.
     */
    fun news(appid: Int, count: Int = com.emotionalleaves.gamelibrary.domain.News.FETCH_COUNT,
             maxLength: Int = com.emotionalleaves.gamelibrary.domain.News.FETCH_CHARS): List<com.emotionalleaves.gamelibrary.domain.News.Item> =
        com.emotionalleaves.gamelibrary.domain.News.parse(get("https://$API_HOST/ISteamNews/GetNewsForApp/v2/", mapOf("appid" to "$appid", "count" to "$count",
            "maxlength" to "$maxLength", "format" to "json", "feeds" to com.emotionalleaves.gamelibrary.domain.News.OFFICIAL_FEED), false), appid)

    fun tagNames(): Map<Int, String> = SteamParse.tagList(get("https://$API_HOST/IStoreService/GetTagList/v1/", mapOf("language" to "english"), false))

    fun storeItems(appids: List<Int>, names: Map<Int, String>): Map<Int, StoreItem> {
        val q = "{\"ids\":[${appids.joinToString(",") { "{\"appid\":$it}" }}],\"context\":{\"language\":\"english\",\"country_code\":\"US\"}," +
            "\"data_request\":{\"include_tag_count\":20}}"
        return SteamParse.storeItems(get("https://$API_HOST/IStoreBrowseService/GetItems/v1/", mapOf("input_json" to q), false), names)
    }

    companion object {
        const val API_HOST = "api.steampowered.com"
        const val STORE_HOST = "store.steampowered.com"
        val defaultHttp: OkHttpClient by lazy { OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build() }
    }
}
