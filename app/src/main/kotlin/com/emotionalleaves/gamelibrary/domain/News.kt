package com.emotionalleaves.gamelibrary.domain

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Game news: calm updates from the developers of the games you care about (Steam's public news feed, no key).
 * Only the developers' own posts, at most one per game and a handful in all, never older than a month: news is a nice
 * extra, not another inbox. Pure logic only; storage and fetching are in data/NewsStore and Repo.refreshNews.
 */
object News {
    /** Only posts from the last this-many days are surfaced (the game page still shows the latest few). */
    const val RECENT_DAYS = 30L
    /** At most this many surfaced items in all. */
    const val MAX_SURFACED = 5
    /** At most this many games are checked for news. */
    const val MAX_GAMES = 25
    /** Each game is checked at most once a day. */
    const val REFRESH_SECONDS = 86_400L
    /** Posts asked for per game (the developer's feed only). */
    const val FETCH_COUNT = 6
    /** Characters of each post Steam sends back (enough for a two-sentence preview). */
    const val FETCH_CHARS = 600
    /** The game page shows this many of the latest posts. */
    const val PER_GAME = 3
    /** Remembered "seen" posts (oldest forgotten first). */
    const val SEEN_MAX = 300
    const val OFFICIAL_FEED = "steam_community_announcements"

    enum class Kind(val key: String, val label: String) {
        BIG("big", "Big update"), EVENT("event", "Event"), OTHER("other", "Other");
        companion object { fun of(key: String?): Kind = entries.firstOrNull { it.key == key } ?: OTHER }
    }

    /** One developer post. [at]: unix seconds. [preview]: one or two plain sentences. */
    @Immutable
    data class Item(val gid: String, val appid: Int, val title: String, val url: String, val at: Long, val kind: Kind, val preview: String)

    /** A post worth showing, with its game. [comeBack]: a big update since you last played a game you'd paused. */
    @Immutable
    data class Surfaced(val item: Item, val game: GameView, val comeBack: Boolean, val seen: Boolean)

    // ------------------------------------------------------------------ parsing

    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString || it.intOrNull != null || it.longOrNull != null }?.content
    private fun JsonElement?.lng(): Long? = (this as? JsonPrimitive)?.let { it.longOrNull ?: it.content.toLongOrNull() }

    /**
     * The developer's own posts for [appid] from a GetNewsForApp answer, newest first. Press articles, other feeds and
     * posts that belong to a related app (Steam mixes in a sequel's news) are left out, as are posts without a title or
     * a web link.
     */
    fun parse(j: JsonElement?, appid: Int): List<Item> {
        // An answer without a news list isn't "no news": it must not wipe what's saved (callers treat it as a failed try).
        val list = ((j as? JsonObject)?.get("appnews") as? JsonObject)?.get("newsitems") as? JsonArray ?: throw IllegalStateException("no news list")
        return list.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val official = o["feed_type"].lng() == 1L || o["feedname"].str() == OFFICIAL_FEED
            if (!official) return@mapNotNull null
            if (o["appid"].lng()?.toInt() != appid) return@mapNotNull null
            val gid = o["gid"].str()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = cleanText(o["title"].str() ?: "").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val url = o["url"].str()?.trim()?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            val tags = (o["tags"] as? JsonArray)?.mapNotNull { it.str() } ?: emptyList()
            Item(gid, appid, title.take(160), url, o["date"].lng() ?: 0L, classify(title, tags), preview(o["contents"].str() ?: ""))
        }.distinctBy { it.gid }.sortedByDescending { it.at }
    }

    // ------------------------------------------------------------------ what kind of post

    private val SMALL_FIX = Regex("\\b(hot\\s?fix(es)?|bug\\s?fix(es)?|small fix(es)?)\\b", RegexOption.IGNORE_CASE)
    /** Newsletters and dev diaries talk about updates without being one ("Community Update #36"). */
    /** Sales and countdowns: discounts on games you own, or deadlines. Not news worth a nudge. */
    private val SALEY = Regex("\\b(sale|sales|discount|free weekend|last chance|limited[- ]time|ends (soon|today|tomorrow|sunday|monday|tonight))\\b|\\d+\\s?% off", RegexOption.IGNORE_CASE)
    private val NEWSLETTER = Regex("\\b(community update|newsletter|dev(eloper)? (diary|blog|update)|roadmap|weekly update|monthly update|q&a)\\b", RegexOption.IGNORE_CASE)
    private val BIG_WORDS = Regex("\\b(update|updates|patch|version|dlc|expansion|season|content|release|released)\\b", RegexOption.IGNORE_CASE)
    private val VERSION = Regex("(^|[^\\w.])v?\\d+\\.\\d+(\\.\\d+)*\\b", RegexOption.IGNORE_CASE)
    private val EVENT_WORDS = Regex("\\b(event|events|festival|anniversary|concert|live ?stream|stream|showcase|celebrat\\w*|tournament|contest|competition|" +
        "giveaway|holiday|halloween|christmas|birthday|community day)\\b", RegexOption.IGNORE_CASE)

    /**
     * "Big update": Steam's patch-notes tag, or a title about an update, patch, version, DLC, expansion, season, content
     * or release. A quick hotfix stays "Other" (it's not news to come back for). "Event": anniversaries, festivals,
     * streams and the like.
     */
    fun classify(title: String, tags: List<String> = emptyList()): Kind {
        if (SMALL_FIX.containsMatchIn(title) || NEWSLETTER.containsMatchIn(title) || SALEY.containsMatchIn(title)) return Kind.OTHER
        if ("patchnotes" in tags || BIG_WORDS.containsMatchIn(title) || VERSION.containsMatchIn(title)) return Kind.BIG
        if (EVENT_WORDS.containsMatchIn(title)) return Kind.EVENT
        return Kind.OTHER
    }

    // ------------------------------------------------------------------ a short plain-text preview

    private val ENTITIES = mapOf("&quot;" to "\"", "&amp;" to "&", "&#39;" to "'", "&apos;" to "'", "&lt;" to "<", "&gt;" to ">", "&nbsp;" to " ")

    /** Steam's post markup (HTML, BBCode, image placeholders, bare links) as plain text on one line. */
    fun cleanText(raw: String): String {
        var s = raw
        s = s.replace(Regex("\\[(img|previewyoutube|video)[^\\]]*][\\s\\S]*?\\[/\\1]", RegexOption.IGNORE_CASE), " ")
        s = s.replace(Regex("\\[(img|previewyoutube|video)[^\\]]*]", RegexOption.IGNORE_CASE), " ")
        s = s.replace(Regex("\\{STEAM_CLAN_(LOC_)?IMAGE}\\S*"), " ")
        s = s.replace(Regex("\\[url=[^\\]]*]([\\s\\S]*?)\\[/url]", RegexOption.IGNORE_CASE), "$1")
        s = s.replace(Regex("\\[/?(h\\d|p|list|olist|table|tr|td|th|quote|code|hr|br)[^\\]]*]", RegexOption.IGNORE_CASE), " ")
        s = s.replace(Regex("\\[/?[a-z*][a-z0-9*]*(=[^\\]]*)?]", RegexOption.IGNORE_CASE), "")
        s = s.replace(Regex("<(br|p|div|li|h\\d)[^>]*>", RegexOption.IGNORE_CASE), " ")
        s = s.replace(Regex("<[^>]+>"), "")
        ENTITIES.forEach { (k, v) -> s = s.replace(k, v, ignoreCase = true) }
        s = s.replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { runCatching { String(Character.toChars(it)) }.getOrNull() } ?: " " }
        s = s.replace(Regex("https?://\\S+"), " ")
        s = s.replace('\u00a0', ' ')
        // Line breaks lost on Steam's side glue sentences together ("ready!In the meantime", "everyone,Today").
        s = s.replace(Regex("([a-z][.!?,])(?=[A-Z])"), "$1 ")
        s = s.replace(Regex("(^|\\s)[*•\\-]+(?=\\s)"), " ")
        return s.replace(Regex("\\s+"), " ").trim()
    }

    private val GREETING = Regex("^(hi|hello|hey|greetings|howdy|dear)\\b[^.!?,:]{0,30}[,!.:]\\s*", RegexOption.IGNORE_CASE)

    /** The first one or two sentences of a post (no greeting, at most about [max] characters). */
    fun preview(raw: String, max: Int = 220): String {
        var s = cleanText(raw)
        repeat(2) { s = s.replace(GREETING, "") }
        s = s.removePrefix("Update:").trim()
        if (s.isEmpty()) return ""
        val ends = Regex("[.!?]+(?=\\s|$)").findAll(s).map { it.range.last + 1 }.toList()
        val two = when {
            ends.isEmpty() -> null
            ends[0] >= 70 || ends.size == 1 -> ends[0]
            ends[1] <= max -> ends[1]
            else -> ends[0]
        }
        if (two != null && two <= max) return s.substring(0, two).trim()
        if (s.length <= max) return s
        val cut = s.substring(0, max).let { c -> c.substring(0, c.lastIndexOf(' ').takeIf { it > max / 2 } ?: c.length) }
        return cut.trimEnd(',', ';', ':', ' ', '-') + "…"
    }

    // ------------------------------------------------------------------ which games, which posts

    private const val DAY = 86_400L

    /** Never news for tools, demos, or games you said aren't for you. */
    private fun wanted(g: GameView) = g.root != Genres.ROOT_TOOLS && g.root != Genres.ROOT_DEMOS && g.status != "Not for me"

    /**
     * A game you've stepped away from: one you marked Dropped, or one you played for a while (an hour or more) and
     * haven't touched for a month, unless it's Finished.
     */
    fun paused(g: GameView, now: Long): Boolean = g.status == "Dropped" ||
        (g.status != "Finished" && g.status != "Not for me" && g.playtime >= 60 && g.lastPlayed > 0 && now - g.lastPlayed > RECENT_DAYS * DAY)

    /**
     * The games whose news is worth checking, most cared-about first: what you're Playing, then Up next and planned,
     * then what you played in the last month, then the ones you paused (most recently left first). At most [cap].
     */
    fun gamesToWatch(games: List<GameView>, planned: List<Int>, now: Long, cap: Int = MAX_GAMES): List<GameView> {
        val byId = games.associateBy { it.appid }
        val pool = games.filter(::wanted)
        val out = LinkedHashMap<Int, GameView>()
        fun add(g: GameView?) { if (g != null && wanted(g) && out.size < cap) out.putIfAbsent(g.appid, g) }
        pool.filter { it.status == "Playing" }.sortedByDescending { it.lastPlayed }.forEach(::add)
        planned.forEach { add(byId[it]) }
        pool.filter { it.lastPlayed > 0 && now - it.lastPlayed <= RECENT_DAYS * DAY }.sortedByDescending { it.lastPlayed }.forEach(::add)
        pool.filter { paused(it, now) }.sortedByDescending { it.lastPlayed }.forEach(::add)
        return out.values.toList()
    }

    /** Which of [watch] are due a check: never checked, or not for a day. */
    fun due(watch: List<GameView>, fetchedAt: Map<Int, Long>, now: Long): List<Int> =
        watch.map { it.appid }.filter { a -> now - (fetchedAt[a] ?: 0L) >= REFRESH_SECONDS }

    /** A big update since you last played a game you'd paused. */
    // Not for a game you Dropped on purpose: its news is still listed, but nothing invites you back.
    fun comeBack(item: Item, g: GameView, now: Long): Boolean =
        item.kind == Kind.BIG && g.status != "Dropped" && paused(g, now) && g.lastPlayed > 0 && item.at > g.lastPlayed

    /**
     * The posts worth surfacing, newest first: big updates and events from the last month, for the games you watch,
     * at most one per game (a big update beats an event, then the newest) and [max] in all.
     */
    fun surface(items: List<Item>, watch: List<GameView>, seen: Set<String>, now: Long, max: Int = MAX_SURFACED): List<Surfaced> {
        val byId = watch.associateBy { it.appid }
        return items.asSequence()
            .filter { it.kind != Kind.OTHER && it.at > now - RECENT_DAYS * DAY && it.at <= now + DAY && it.appid in byId }
            .groupBy { it.appid }
            .mapNotNull { (_, l) -> l.sortedWith(compareBy<Item> { if (it.kind == Kind.BIG) 0 else 1 }.thenByDescending { it.at }).firstOrNull() }
            .sortedByDescending { it.at }
            .take(max)
            .map { i -> val g = byId.getValue(i.appid); Surfaced(i, g, comeBack(i, g, now), i.gid in seen) }
    }

    /**
     * The one post worth a Today card, or null: an unseen big update for a game you're Playing, or a "good time to come
     * back" to a game you'd paused. Newest first.
     */
    fun todayPick(surfaced: List<Surfaced>): Surfaced? = surfaced.filter { !it.seen && it.item.kind == Kind.BIG && (it.game.status == "Playing" || it.comeBack) }
        .maxByOrNull { it.item.at }

    /** Calm words for a surfaced post. */
    fun headline(s: Surfaced): String = when {
        s.comeBack -> "A good time to come back to ${s.game.name}"
        s.item.kind == Kind.BIG -> "${s.game.name} has a big update"
        else -> "Something's happening in ${s.game.name}"
    }

    fun subline(s: Surfaced): String = if (s.comeBack) "It had a big update since you last played. No rush: it'll keep." else s.item.title

    /** "Today", "Yesterday", "3 days ago", "2 weeks ago", or a date. */
    fun ago(at: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val d = java.time.Instant.ofEpochSecond(at).atZone(zone).toLocalDate()
        val today = java.time.Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        val days = java.time.temporal.ChronoUnit.DAYS.between(d, today)
        return when {
            days <= 0 -> "Today"
            days == 1L -> "Yesterday"
            days < 14 -> "$days days ago"
            days < 35 -> "${days / 7} weeks ago"
            d.year == today.year -> java.time.format.DateTimeFormatter.ofPattern("d MMM").format(d)
            else -> java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy").format(d)
        }
    }
}
