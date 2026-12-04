package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.Deals
import com.emotionalleaves.gamelibrary.domain.InstantGaming
import com.emotionalleaves.gamelibrary.domain.Prices
import com.emotionalleaves.gamelibrary.domain.SaleSeason
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * 🎯 Price targets, all in the settings store (so they're in every backup without a new table):
 * - `price_targets`: `{"620": 1500, …}`, the price you'd like to hear about per wishlist game, in cents;
 * - `target_alerted`: `{"620": 1499, …}`, the price each met target was last told about at (see [Deals.check]).
 */
class DealStore(private val db: Db) {
    fun targets(): Map<Int, Int> = read(KEY)

    fun target(appid: Int): Int? = targets()[appid]

    /** Sets (or with null, removes) a target. A new target starts fresh: it can be told about again. */
    fun setTarget(appid: Int, cents: Int?) = synchronized(LOCK) {
        val next = targets().toMutableMap()
        if (cents == null || cents <= 0) next.remove(appid) else next[appid] = cents
        write(KEY, next)
        val told = told()
        if (appid in told) write(TOLD, told - appid)
    }

    fun told(): Map<Int, Int> = read(TOLD)

    fun saveTold(m: Map<Int, Int>) = synchronized(LOCK) { if (m != told()) write(TOLD, m) }

    private fun read(key: String): Map<Int, Int> = (db.getJson(key) as? JsonObject)?.mapNotNull { (k, v) ->
        val a = k.toIntOrNull() ?: return@mapNotNull null
        val c = runCatching { v.jsonPrimitive.intOrNull }.getOrNull() ?: return@mapNotNull null
        a to c
    }?.toMap() ?: emptyMap()

    private fun write(key: String, m: Map<Int, Int>) =
        if (m.isEmpty()) db.remove(key) else db.setJson(key, JsonObject(m.entries.sortedBy { it.key }.associate { it.key.toString() to JsonPrimitive(it.value) }))

    companion object {
        private val LOCK = Any()
        const val KEY = "price_targets"
        const val TOLD = "target_alerted"
    }
}

/** Everything the Deal radar shows, read in one pass off the main thread (no network). */
@androidx.compose.runtime.Immutable
data class DealRadarData(
    val deals: List<Deals.Deal>,
    val hits: Map<Int, StoreHit>,
    val shortlist: Set<Int>,
    val tagsFor: Map<Int, List<String>>,
    val connected: Boolean,
    val alertsOn: Boolean,
)

/** Every remembered price for these games, oldest first (one query per 400). */
internal fun priceHistories(db: Db, ids: List<Int>): Map<Int, List<Prices.Point>> {
    val out = HashMap<Int, ArrayList<Prices.Point>>()
    ids.distinct().chunked(400).forEach { chunk ->
        db.query("SELECT appid, at, price, discount FROM prices WHERE appid IN (${chunk.joinToString(",")}) ORDER BY appid, at") {
            out.getOrPut(it.getInt(0)) { ArrayList() } += Prices.Point(it.getLong(1), it.getInt(2), it.getInt(3))
        }
    }
    return out
}

/** The wishlist (games you don't own), with history, targets and remembered key prices, ranked by [sort]. */
fun loadDealRadar(repo: Repo, sort: Deals.Sort = Deals.Sort.BEST, now: Long = ProgressStore.now()): DealRadarData {
    val owned = repo.gameMap().keys + repo.ownedApps()
    val wish = repo.wishlist().filter { it.appid !in owned }.distinctBy { it.appid }
    val hist = priceHistories(repo.db, wish.filter { it.priceCents > 0 }.map { it.appid })
    val targets = DealStore(repo.db).targets()
    val ig = InstantGamingStore(repo.db)
    val keys = if (!ig.enabled) emptyMap() else wish.mapNotNull { h ->
        val r = ig.cached(h.appid)?.takeIf { it.status == InstantGaming.Status.FOUND }
        r?.offer?.takeIf { it.inStock }?.cents?.let { h.appid to it }
    }.toMap()
    // Only what was before today counts as history (today's price is the one being judged).
    val deals = wish.map { h ->
        Deals.deal(Deals.Input(h.appid, h.name, h.priceCents, h.discount, h.priceText, hist[h.appid].orEmpty().filter { it.at < now }, targets[h.appid], keys[h.appid]), now)
    }
    return DealRadarData(Deals.rank(deals, sort), wish.associateBy { it.appid }, SaleStore(repo.db).ids().toSet(),
        repo.recs().associate { it.hit.appid to it.because }, repo.storeConnected, repo.db.bool("sale_alerts"))
}

/** True while one of Steam's big sales is on. */
fun saleLive(now: java.time.Instant = SaleClock.now()): Boolean =
    SaleSeason.current(now)?.let { SaleSeason.phase(it, now) == SaleSeason.Phase.LIVE } ?: false

/** The clock the sale screens read (the screen tour sets it to show a sale that's on). */
object SaleClock {
    @Volatile internal var testNow: java.time.Instant? = null
    fun now(): java.time.Instant = testNow ?: java.time.Instant.now()
}
