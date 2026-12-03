package com.emotionalleaves.gamelibrary.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder
import java.text.Normalizer

/**
 * Instant Gaming (instant-gaming.com) sells Steam keys, often for less than Steam. This reads its search page and
 * picks the one listing that is really the same Steam game, so a buying decision can show a second price quietly.
 * Pure (no network, no database), so it is tested with search pages saved from the real site.
 */
object InstantGaming {
    const val HOST = "www.instant-gaming.com"
    /** Steam prices in the app are from the US store, so Instant Gaming is asked for US dollars too. */
    const val CURRENCY = "USD"

    /** One listing from the search page. [amount] is in [Page.currency] (null when the page didn't say); 0 = no price. */
    @androidx.compose.runtime.Immutable
    data class Hit(
        val prodId: Int, val name: String, val platform: String, val region: String, val countries: List<String>,
        val inStock: Boolean, val amount: Double, val priceText: String, val isDlc: Boolean, val isPrepaid: Boolean,
        val preorder: Boolean, val seoName: String, val updatedAt: Long,
    )

    /** A search page: its listings, the currency prices are shown in ("USD", "EUR"…) and the visitor's country, when the page says. */
    data class Page(val hits: List<Hit>, val currency: String?, val country: String?)

    sealed interface Parsed {
        data class Ok(val page: Page) : Parsed
        /** Cloudflare's "are you a robot" page instead of results: couldn't check, try again later. */
        data object Blocked : Parsed
        /** Something else we can't read (the site changed, a half download…). */
        data object Unreadable : Parsed
    }

    /** Where the results start: `window.searchResults = {"hits":[…], …};` */
    private val MARKER = Regex("window\\.searchResults\\s*=\\s*\\{")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Reads a search page. Never throws. */
    fun parse(html: String, httpCode: Int = 200): Parsed {
        val page = runCatching { page(html) }.getOrNull()
        if (page != null) return Parsed.Ok(page)
        return if (isChallenge(html, httpCode)) Parsed.Blocked else Parsed.Unreadable
    }

    /**
     * True for Cloudflare's challenge or block pages. Normal pages also load a Cloudflare script, so this is only asked
     * when there are no results in the page.
     */
    fun isChallenge(html: String, httpCode: Int = 200): Boolean {
        val head = html.take(20_000)
        val markers = listOf("Attention Required! | Cloudflare", "<title>Just a moment", "cf-chl", "cf_chl_opt", "cf-error-details",
            "challenge-platform", "Checking your browser", "cf-browser-verification")
        return markers.any { head.contains(it, ignoreCase = true) } || httpCode == 403 || httpCode == 429 || httpCode == 503
    }

    private fun page(html: String): Page? {
        val start = MARKER.find(html)?.let { it.range.last } ?: return null
        val end = objectEnd(html, start) ?: return null
        val root = json.parseToJsonElement(html.substring(start, end + 1)) as? JsonObject ?: return null
        val hits = (root["hits"] as? JsonArray ?: return null).mapNotNull { hit(it) }
        val user = userBlock(html)
        return Page(hits, user?.let { Regex("label:\\s*\"([A-Z]{3})\"").find(it)?.groupValues?.get(1) },
            user?.let { Regex("countryCode:\\s*\"([A-Za-z]{2})\"").find(it)?.groupValues?.get(1)?.uppercase() })
    }

    /** The `window.user = {…}` script block (currency and country), if the page has one. */
    private fun userBlock(html: String): String? {
        val start = Regex("window\\.user\\s*=\\s*\\{").find(html)?.range?.last ?: return null
        return html.substring(start, (objectEnd(html, start) ?: return null) + 1)
    }

    /** Index of the brace that closes the object opened at [start], skipping strings. */
    private fun objectEnd(s: String, start: Int): Int? {
        var depth = 0; var inStr = false; var esc = false; var quote = '"'
        for (i in start until s.length) {
            val c = s[i]
            if (inStr) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == quote) inStr = false
                continue
            }
            when (c) {
                '"', '\'' -> { inStr = true; quote = c }
                '{', '[' -> depth++
                '}', ']' -> { depth--; if (depth == 0) return i }
            }
        }
        return null
    }

    private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.content
    private fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }
    private fun JsonElement?.flag(): Boolean = (this as? JsonPrimitive)?.let { p -> p.intOrNull?.let { it != 0 } ?: (p.content == "true") } ?: false

    private fun hit(e: JsonElement): Hit? {
        val o = e as? JsonObject ?: return null
        val id = o["prod_id"].num()?.toInt() ?: return null
        val name = o["name"].text()?.let(::unescape)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val countries = (o["country_whitelist"] as? JsonArray)?.mapNotNull { it.text()?.trim() } ?: emptyList()
        // price_converted is in the visitor's currency; without it (a euro visitor) the plain price is the euro one.
        val amount = o["price_converted"].num() ?: o["price"].num() ?: 0.0
        return Hit(id, name, o["platform"].text() ?: o["type"].text() ?: "", o["region"].text() ?: "", countries,
            o["has_stock"].flag(), amount, unescape(o["price_formatted"].text() ?: "").trim(), o["is_dlc"].flag(), o["is_prepaid"].flag(),
            o["preorder"].flag(), o["seo_name"].text() ?: "", (o["updated_at"] as? JsonPrimitive)?.longOrNull ?: 0L)
    }

    private fun unescape(s: String) = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&#039;", "'").replace("&lt;", "<").replace("&gt;", ">")

    // ------------------------------------------------------------------ matching

    private val ROMAN = mapOf("ii" to "2", "iii" to "3", "iv" to "4", "v" to "5", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9",
        "x" to "10", "xi" to "11", "xii" to "12", "xiii" to "13", "xiv" to "14", "xv" to "15", "xvi" to "16")
    /** Words that don't make a different product: a plain "Standard Edition" is the same game. */
    private val SAME_PRODUCT_TAIL = listOf(listOf("standard", "edition"), listOf("standard"), listOf("base", "game"), listOf("pc"), listOf("steam"))

    /** A title folded for comparing: case, accents, ™®©, punctuation and roman numerals don't matter. "DARK SOULS™ III" → "dark souls 3". */
    fun normalize(name: String): String {
        var s = Normalizer.normalize(name, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
        s = s.replace(Regex("[™®©]"), " ").replace("&", " and ").replace(Regex("['’`´]"), "")
            .replace("game of the year", "goty").replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        var toks = s.trim().split(' ').filter { it.isNotEmpty() }.map { ROMAN[it] ?: it }
        if (toks.size > 1 && toks.first() == "the") toks = toks.drop(1)
        var changed = true
        while (changed && toks.size > 1) {
            changed = false
            for (tail in SAME_PRODUCT_TAIL) if (toks.size > tail.size && toks.takeLast(tail.size) == tail) { toks = toks.dropLast(tail.size); changed = true; break }
        }
        return toks.joinToString(" ")
    }

    /** What to type into Instant Gaming's search for a Steam name (symbols like ™ confuse it). */
    fun searchTerm(steamName: String): String =
        steamName.replace(Regex("[™®©]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Can someone in [country] (two letters, e.g. "US") redeem this key? */
    fun usableIn(h: Hit, country: String): Boolean {
        val c = country.uppercase()
        if (h.countries.isNotEmpty()) return h.countries.any { it.equals("worldwide", true) || it.equals(c, true) }
        val r = h.region.lowercase()
        if (r.isBlank() || "worldwide" in r || "global" in r) return true
        if (c == "US" && Regex("\\b(us|usa|united states|north america|americas)\\b").containsMatchIn(r)) return true
        if (c == "CA" && Regex("\\b(ca|canada|north america|americas)\\b").containsMatchIn(r)) return true
        return Regex("\\b${Regex.escape(c.lowercase())}\\b").containsMatchIn(r)
    }

    /**
     * The listing that is the same Steam item, or null. Only Steam keys, never gift cards, DLC only when the Steam item is
     * DLC ([steamIsDlc] null = not known: then the name decides), usable from [country], and the same title (so "Hades"
     * never matches "Hades II", and a Deluxe Edition is a different product). In stock first, then the cheapest; an
     * out-of-stock listing comes back only when there's nothing in stock, so it can be shown as such.
     */
    fun match(hits: List<Hit>, steamName: String, steamIsDlc: Boolean?, country: String = "US"): Hit? {
        val want = normalize(steamName).takeIf { it.isNotEmpty() } ?: return null
        val ok = hits.filter { h ->
            h.platform.equals("Steam", true) && !h.isPrepaid && (steamIsDlc != false || !h.isDlc) &&
                usableIn(h, country) && normalize(h.name) == want
        }
        // A Steam DLC prefers a DLC listing of the same name (a soundtrack and its game can share one).
        val pool = if (steamIsDlc == true && ok.any { it.isDlc }) ok.filter { it.isDlc } else if (steamIsDlc == null && ok.any { !it.isDlc }) ok.filter { !it.isDlc } else ok
        val buyable = pool.filter { it.inStock && it.amount > 0 }
        return buyable.minByOrNull { it.amount } ?: pool.firstOrNull()
    }

    // ------------------------------------------------------------------ what we keep and show

    enum class Status { FOUND, NOT_FOUND, BLOCKED, FAILED }

    /** The listing we matched, as kept in the cache. [cents] is only set when the price is in US dollars. */
    @androidx.compose.runtime.Immutable
    data class Offer(val prodId: Int, val name: String, val seoName: String, val cents: Int?, val priceText: String,
                     val currency: String?, val inStock: Boolean)

    /** One lookup's outcome for a game, with when it was made (epoch seconds). */
    @androidx.compose.runtime.Immutable
    data class Result(val status: Status, val offer: Offer?, val checkedAt: Long)

    fun offer(h: Hit, currency: String?): Offer {
        val usd = currency == CURRENCY
        val cents = if (usd && h.amount > 0) Math.round(h.amount * 100).toInt() else null
        val text = if (cents != null) Prices.money(cents) else h.priceText.takeIf { h.amount > 0 } ?: ""
        return Offer(h.prodId, h.name, h.seoName, cents, text, currency, h.inStock && h.amount > 0)
    }

    /** The whole step from a fetched page to what is kept. */
    fun result(parsed: Parsed, steamName: String, steamIsDlc: Boolean?, now: Long): Result = when (parsed) {
        Parsed.Blocked -> Result(Status.BLOCKED, null, now)
        Parsed.Unreadable -> Result(Status.FAILED, null, now)
        is Parsed.Ok -> match(parsed.page.hits, steamName, steamIsDlc, parsed.page.country ?: "US")
            ?.let { Result(Status.FOUND, offer(it, parsed.page.currency), now) } ?: Result(Status.NOT_FOUND, null, now)
    }

    /** How long an answer is trusted: a day for a real answer, a few hours after a block or a failure. */
    fun fresh(r: Result, now: Long): Boolean = now - r.checkedAt < when (r.status) {
        Status.FOUND, Status.NOT_FOUND -> 24 * 3600L
        Status.BLOCKED, Status.FAILED -> 3 * 3600L
    }

    /** Savings against Steam's price, in cents and percent; null when it can't be compared (not dollars, unknown or free). */
    data class Compare(val diffCents: Int, val pct: Int)

    fun compare(o: Offer, steamCents: Int): Compare? {
        val ig = o.cents ?: return null
        if (!o.inStock || steamCents <= 0 || ig <= 0) return null
        val diff = steamCents - ig
        return Compare(diff, Math.round(diff * 100.0 / steamCents).toInt())
    }

    /**
     * The quiet line: "🔑 Instant Gaming: $17.57 · saves $4.42". Out of stock says so. A small difference (under a dime
     * or 1%) reads as "about the same". Null when there is nothing to show (not found, couldn't check): screens that want
     * a way to look anyway use [LOOK].
     */
    fun line(r: Result?, steamCents: Int): String? {
        val o = r?.offer?.takeIf { r.status == Status.FOUND } ?: return null
        if (!o.inStock || o.priceText.isEmpty()) return "🔑 Instant Gaming: out of stock"
        val c = compare(o, steamCents)
        val tail = when {
            c == null -> ""
            c.diffCents.let { kotlin.math.abs(it) < 10 || kotlin.math.abs(it) * 100 < steamCents } -> " · about the same as Steam"
            c.diffCents > 0 -> " · saves ${Prices.money(c.diffCents)}"
            else -> " · Steam is cheaper"
        }
        return "🔑 Instant Gaming: ${o.priceText}$tail"
    }

    const val LOOK = "🔑 Look on Instant Gaming"
    const val INFO = "Instant Gaming sells Steam keys you redeem in Steam. Prices change often, so check the page before you buy."

    fun productUrl(o: Offer): String = "https://$HOST/en/${o.prodId}-buy-${o.seoName}/"

    fun searchUrl(steamName: String): String =
        "https://$HOST/en/search/?q=" + URLEncoder.encode(searchTerm(steamName), "UTF-8") + "&currency=$CURRENCY"

    /** Only plain web links to Instant Gaming itself are ever opened. */
    fun safeUrl(url: String): Boolean = runCatching {
        val u = java.net.URI(url)
        (u.scheme == "https" || u.scheme == "http") && u.host == HOST
    }.getOrDefault(false)
}
