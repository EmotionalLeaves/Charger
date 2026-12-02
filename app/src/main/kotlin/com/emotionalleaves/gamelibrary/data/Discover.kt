package com.emotionalleaves.gamelibrary.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.ln
import kotlin.math.log10

// ------------------------------------------------------------------ cloud gaming services
/** Which of your games stream on GeForce NOW / Boosteroid. Matched by Steam app id. */
object CloudParse {
    private val STEAM_APP = Regex("store\\.steampowered\\.com/app/(\\d+)")
    private val DS_APPID = Regex("data-ds-appid=\"(\\d+)\"")

    /**
     * NVIDIA's public supported-games list (static.nvidiagrid.net). Returns Steam app id -> GeForce NOW game id,
     * for games that are available right now (maintenance counts as available: it comes back).
     */
    fun geforceNow(text: String): Map<Int, Long> = runCatching {
        (Json.parseToJsonElement(text) as JsonArray).mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val url = o["steamUrl"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val status = o["status"]?.jsonPrimitive?.content ?: "AVAILABLE"
            if (status == "REMOVED") return@mapNotNull null
            val appid = STEAM_APP.find(url)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
            appid to (o["id"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L)
        }.toMap()
    }.getOrDefault(emptyMap())

    /** A Steam curator page (ajaxgetfilteredrecommendations): app ids it lists, plus the total count for paging. */
    fun curator(text: String): Pair<List<Int>, Int> = runCatching {
        val o = Json.parseToJsonElement(text) as JsonObject
        val html = o["results_html"]?.jsonPrimitive?.content ?: ""
        val total = o["total_count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
        DS_APPID.findAll(html).map { it.groupValues[1].toInt() }.distinct().toList() to total
    }.getOrDefault(emptyList<Int>() to 0)

    /** Steam curator that tracks Boosteroid's library (games officially listed, not install-only). */
    const val BOOSTEROID_CURATOR = 45507051
    const val GFN_LIST = "https://static.nvidiagrid.net/supported-public-game-list/locales/gfnpc-en-US.json"
    fun gfnPlayUrl(gfnId: Long) = if (gfnId > 0) "https://play.geforcenow.com/mall/#/deeplink?game-id=$gfnId" else "https://play.geforcenow.com/"
    const val BOOSTEROID_URL = "https://cloud.boosteroid.com/"

    val MODES = linkedMapOf("" to "All games", "gfn" to "GeForce NOW", "boost" to "Boosteroid", "any" to "Any cloud")
}

// ------------------------------------------------------------------ "games you might like"
@androidx.compose.runtime.Immutable
data class StoreHit(
    val appid: Int, val name: String, val tagIds: List<Int>, val reviewPct: Int, val reviews: Int,
    val priceCents: Int, val discount: Int, val priceText: String, val released: String,
)

@androidx.compose.runtime.Immutable
data class Rec(val hit: StoreHit, val score: Double, val because: List<String>)

object RecsParse {
    /** IStoreBrowseService/GetItems with purchase options + reviews: name, price, discount and rating per app. */
    fun storeItemsDetailed(text: String): List<StoreHit> = runCatching {
        val items = ((Json.parseToJsonElement(text) as JsonObject)["response"] as? JsonObject)?.get("store_items") as? JsonArray ?: return emptyList()
        items.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val appid = o["appid"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@mapNotNull null
            val name = o["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val best = o["best_purchase_option"] as? JsonObject
            val rev = ((o["reviews"] as? JsonObject)?.get("summary_filtered") as? JsonObject)
            val free = (o["is_free"]?.jsonPrimitive?.content == "true")
            StoreHit(appid, name, (o["tagids"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.content.toIntOrNull() } ?: emptyList(),
                rev?.get("percent_positive")?.jsonPrimitive?.content?.toIntOrNull() ?: 0, rev?.get("review_count")?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                best?.get("final_price_in_cents")?.jsonPrimitive?.content?.toIntOrNull() ?: 0, best?.get("discount_pct")?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                best?.get("formatted_final_price")?.jsonPrimitive?.content ?: if (free) "Free" else "", "")
        }
    }.getOrDefault(emptyList())

    private val ROW_SPLIT = "<a href=\"https://store.steampowered.com/app/"
    private val APPID = Regex("data-ds-appid=\"(\\d+)\"")
    private val TAGIDS = Regex("data-ds-tagids=\"\\[([\\d,]*)\\]\"")
    private val TITLE = Regex("<span class=\"title\">([^<]+)</span>")
    private val REVIEW = Regex("(\\d+)% of the ([\\d,]+) user reviews")
    private val PRICE_FINAL = Regex("data-price-final=\"(\\d+)\"")
    private val DISCOUNT = Regex("data-discount=\"(\\d+)\"")
    private val FINAL_TEXT = Regex("discount_final_price[^>]*>([^<]+)<")
    private val RELEASED = Regex("search_released[^>]*>\\s*([^<]*?)\\s*<")

    /** Steam store search results (infinite=1 JSON's results_html). Bundles and rows without an app id are skipped. */
    fun search(html: String): List<StoreHit> = html.split(ROW_SPLIT).drop(1).mapNotNull { row ->
        val appid = APPID.find(row)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
        val name = TITLE.find(row)?.groupValues?.get(1)?.let(::unescape) ?: return@mapNotNull null
        val review = REVIEW.find(row)
        StoreHit(
            appid, name,
            TAGIDS.find(row)?.groupValues?.get(1)?.split(',')?.mapNotNull { it.toIntOrNull() } ?: emptyList(),
            review?.groupValues?.get(1)?.toIntOrNull() ?: 0, review?.groupValues?.get(2)?.replace(",", "")?.toIntOrNull() ?: 0,
            PRICE_FINAL.find(row)?.groupValues?.get(1)?.toIntOrNull() ?: 0, DISCOUNT.find(row)?.groupValues?.get(1)?.toIntOrNull() ?: 0,
            FINAL_TEXT.find(row)?.groupValues?.get(1)?.trim()?.let(::unescape) ?: "", RELEASED.find(row)?.groupValues?.get(1)?.trim() ?: "",
        )
    }

    fun searchJson(text: String): List<StoreHit> = runCatching {
        search((Json.parseToJsonElement(text) as JsonObject)["results_html"]?.jsonPrimitive?.content ?: "")
    }.getOrDefault(emptyList())

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
}

/** Your taste, from what you actually play: tags weighted by hours, nudged by how games felt and what you dropped. */
object Taste {
    /** Tags that describe almost everything and say little about taste. */
    val GENERIC = setOf(
        "Singleplayer", "Multiplayer", "Indie", "Action", "Adventure", "Casual", "2D", "3D", "Great Soundtrack", "Atmospheric",
        "Free to Play", "Early Access", "Controller", "Full controller support", "Steam Achievements", "Online Co-Op", "Co-op",
        "PvP", "PvE", "Third Person", "First-Person", "Fantasy", "Colorful", "Cute", "Funny", "Family Friendly", "Simulation",
        "Strategy", "RPG", "Exploration", "Story Rich", "Realistic", "Stylized", "Masterpiece", "Classic", "Difficult",
        "Replay Value", "Multiple Endings", "Sandbox", "Open World", "Female Protagonist", "Violent", "Gore", "Sci-fi", "Shooter",
    )

    data class Owned(val tags: List<String>, val minutes: Int, val feel: Int?, val status: String?)

    fun weights(games: List<Owned>): Map<String, Double> {
        val w = HashMap<String, Double>()
        for (g in games) {
            var gw = ln(1.0 + g.minutes / 60.0)
            if (g.feel != null) gw *= 0.6 + g.feel * 0.2          // 😞 0.8x … 😄 1.6x
            if (g.status == "Finished") gw *= 1.3
            if (g.status == "Not for me" || g.status == "Dropped") gw = -0.7 * maxOf(gw, 0.7)
            if (gw == 0.0) continue
            g.tags.take(10).forEachIndexed { i, t -> w[t] = (w[t] ?: 0.0) + gw * (1.0 - i * 0.07) }
        }
        return w
    }

    /** The tags to search with: your strongest specific ones. */
    fun topTags(w: Map<String, Double>, n: Int = 5): List<String> =
        w.entries.filter { it.key !in GENERIC && it.value > 0 }.sortedByDescending { it.value }.take(n).map { it.key }

    /**
     * Ranks store results for you. Affinity (how much a game's tags overlap your taste) matters most; reviews break
     * ties and keep obscure, poorly rated games out. Owned and hidden games never show.
     */
    fun rank(hits: List<StoreHit>, w: Map<String, Double>, tagNames: Map<Int, String>, owned: Set<Int>, hidden: Set<Int>, limit: Int = 30): List<Rec> {
        val maxW = w.values.maxOrNull()?.takeIf { it > 0 } ?: return emptyList()
        return hits.asSequence().distinctBy { it.appid }
            .filter { it.appid !in owned && it.appid !in hidden && it.reviews >= 300 && it.reviewPct >= 75 }
            .map { h ->
                val names = h.tagIds.mapNotNull { tagNames[it] }
                val parts = names.mapIndexed { i, t -> t to (w[t] ?: 0.0) / maxW * (1.0 - i * 0.08) }
                val affinity = parts.sumOf { it.second }.coerceAtLeast(-2.0)
                val quality = h.reviewPct / 100.0 * (log10(h.reviews.toDouble()) / 5.0).coerceAtMost(1.2)
                Rec(h, affinity + quality * 0.8, parts.filter { it.first !in GENERIC && it.second > 0.15 }.sortedByDescending { it.second }.take(2).map { it.first })
            }
            .filter { it.score > 0.6 && it.because.isNotEmpty() }
            .sortedByDescending { it.score }.take(limit).toList()
    }
}
