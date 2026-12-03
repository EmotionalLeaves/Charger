package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.Prices
import com.emotionalleaves.gamelibrary.domain.SaleSeason
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Database side of Sale season, all in the settings store (no tables):
 * - `sale_shortlist`: the games you'd like to look at in the sale, as `[{"a":620,"n":"Portal 2","t":"Puzzle|Co-op","c":999,"d":0,"p":"$9.99"}, …]`.
 *   Name, tags and last-known price are kept with each, so a game stays on the list even if it leaves your
 *   suggestions; the live price comes from the wishlist or suggestions whenever they have it.
 * - `sale_budget`: an optional budget in cents (0 = none);
 * - `sale_season_notify`: the one morning heads-up (on unless turned off);
 * - `sale_season_told`: sales the heads-up already went out for (never twice).
 */
class SaleStore(private val db: Db) {
    @androidx.compose.runtime.Immutable
    data class Entry(val appid: Int, val name: String, val tags: List<String>, val cents: Int, val discount: Int, val priceText: String) {
        fun hit() = StoreHit(appid, name, emptyList(), 0, 0, cents, discount, priceText, "")
    }

    fun entries(): List<Entry> = (db.getJson(KEY) as? JsonArray)?.mapNotNull { el ->
        runCatching {
            val o = el as JsonObject
            fun s(k: String) = o[k]?.jsonPrimitive?.content ?: ""
            Entry(o["a"]!!.jsonPrimitive.intOrNull!!, s("n"), s("t").split('|').filter { it.isNotBlank() },
                o["c"]?.jsonPrimitive?.intOrNull ?: 0, o["d"]?.jsonPrimitive?.intOrNull ?: 0, s("p"))
        }.getOrNull()
    }?.distinctBy { it.appid } ?: emptyList()

    fun ids(): List<Int> = entries().map { it.appid }

    private fun save(list: List<Entry>) = db.setJson(KEY, JsonArray(list.map { e ->
        JsonObject(mapOf("a" to JsonPrimitive(e.appid), "n" to JsonPrimitive(e.name), "t" to JsonPrimitive(e.tags.joinToString("|")),
            "c" to JsonPrimitive(e.cents), "d" to JsonPrimitive(e.discount), "p" to JsonPrimitive(e.priceText)))
    }))

    /** Adds the game or takes it off. A full list stays as it is (see [SaleSeason.MAX_SHORTLIST]). */
    // Each caller makes its own SaleStore, so lock on something they all share.
    fun toggle(hit: StoreHit, tags: List<String>): SaleSeason.Toggled = synchronized(LOCK) {
        val before = entries()
        val t = SaleSeason.toggle(before.map { it.appid }, hit.appid)
        if (!t.full) save(if (t.added) before + Entry(hit.appid, hit.name, tags, hit.priceCents, hit.discount, hit.priceText) else before.filter { it.appid != hit.appid })
        t
    }

    fun clear() = db.remove(KEY)

    var budgetCents: Int
        get() = db.int(BUDGET, 0).coerceAtLeast(0)
        set(v) = db.set(BUDGET, v.coerceAtLeast(0))

    var notifyOn: Boolean
        get() = db.bool(NOTIFY, true)
        set(v) = db.set(NOTIFY, v)

    fun told(): Set<String> = db.strList(TOLD).toSet()
    fun markTold(id: String) = db.setStrs(TOLD, (db.strList(TOLD) + id).distinct().takeLast(12))

    companion object {
        private val LOCK = Any()
        const val KEY = "sale_shortlist"
        const val BUDGET = "sale_budget"
        const val NOTIFY = "sale_season_notify"
        const val TOLD = "sale_season_told"
    }
}

/** One game on the shortlist as the plan shows it: today's price, its verdict, and a gentle "before you buy" line. */
@androidx.compose.runtime.Immutable
data class SaleItem(val hit: StoreHit, val owned: Boolean, val verdict: Prices.Verdict?, val beforeYouBuy: String?)

/** Everything the Sale plan reads, in one pass off the main thread. */
@androidx.compose.runtime.Immutable
data class SalePlanData(
    val items: List<SaleItem>,
    /** Wishlist games you don't own yet. */
    val wishlist: List<StoreHit>,
    /** Suggestions that aren't on the wishlist (their tags give the "before you buy" line something to go on). */
    val suggestions: List<Rec>,
    /** Tags we know for a wishlist game (from suggestions; the wishlist itself doesn't carry tags). */
    val tagsFor: Map<Int, List<String>>,
    val budgetCents: Int,
    val budgetLine: String?,
    val notifyOn: Boolean,
)

/** Builds the plan from the shortlist, the cached wishlist and suggestions, and price history. No network. */
fun loadSalePlan(repo: Repo): SalePlanData {
    val store = SaleStore(repo.db)
    val entries = store.entries()
    val wish = repo.wishlist()
    val recs = repo.recs()
    val wishBy = wish.associateBy { it.appid }
    val recBy = recs.associateBy { it.hit.appid }
    val owned = repo.gameMap().keys + repo.ownedApps()
    // Freshest price we have: the wishlist, then suggestions, then what it cost when it was added.
    val hits = entries.map { e -> wishBy[e.appid] ?: recBy[e.appid]?.hit ?: e.hit() }
    val verdicts = runCatching { repo.priceVerdicts(hits) }.getOrDefault(emptyMap())
    val library = repo.games.value
    val items = entries.zip(hits).map { (e, h) ->
        val tags = e.tags.ifEmpty { recBy[e.appid]?.because.orEmpty() }
        val mine = e.appid in owned
        SaleItem(h.copy(name = h.name.ifEmpty { e.name }), mine, if (mine) null else verdicts[e.appid],
            if (mine) null else SaleSeason.beforeYouBuy(tags, library, Taste.GENERIC))
    }
    val budget = store.budgetCents
    val line = SaleSeason.budgetLine(items.filter { !it.owned }.map { it.hit.priceCents.takeIf { c -> c > 0 || it.hit.priceText.contains("Free", true) } }, budget)
    return SalePlanData(items, wish.filter { it.appid !in owned }, recs.filter { it.hit.appid !in owned && it.hit.appid !in wishBy }.take(12),
        recs.associate { it.hit.appid to it.because }, budget, line, store.notifyOn)
}

/** For Today's small card: the countdown line, or null when there's no sale in the next two weeks. */
@androidx.compose.runtime.Immutable
data class SaleCard(val line: String, val shortlisted: Int)

fun saleCard(repo: Repo, now: java.time.Instant = java.time.Instant.now(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): SaleCard? {
    val s = SaleSeason.current(now) ?: return null
    if (!SaleSeason.showCard(s, now, zone)) return null
    return SaleCard(SaleSeason.countdown(s, now, zone), SaleStore(repo.db).ids().size)
}
