package com.emotionalleaves.gamelibrary.notify

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.data.DealStore
import com.emotionalleaves.gamelibrary.domain.Deals
import com.emotionalleaves.gamelibrary.domain.Prices
import java.util.concurrent.TimeUnit

/**
 * Optional wishlist sale alerts: twice a day, checks prices of your wishlist (public store data, no sign-in needed
 * for prices), your 🎯 price targets and free-to-keep games, and sends at most one quiet notification about all of them together.
 *
 * It shares the one-nudge-a-day limit with the daily invitation and plan reminders: if another nudge already came
 * today (or the sale-season heads-up is due today), it waits, and the news is still fresh for the next check.
 */
class SaleWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as GameLibraryApp).repo
        if (!repo.db.bool("sale_alerts")) return Result.success()
        runCatching { repo.refreshWishlist(force = true) }
        val now = repo.wishlist()
        val alerted = repo.db.intList("sale_alerted").toSet()
        // A sale you haven't been told about yet (ended sales are forgotten below, so the next one alerts again).
        val fresh = now.filter { it.discount > 0 && it.appid !in alerted }
        // Forget games whose sale ended, so the next sale can alert again.
        val stillOn = alerted.filter { a -> now.any { it.appid == a && it.discount > 0 } }
        repo.db.setInts("sale_alerted", stillOn)
        // Free-to-keep games (100% off for a few days) are worth a heads-up too, once each.
        val free = runCatching { repo.freeToKeep() }.getOrNull()   // null: couldn't check, so nobody gets re-alerted
        val told = repo.db.intList("free_alerted").toSet()
        val news = free.orEmpty().filter { it.appid !in told }
        // 🎯 Price targets: a game named once per drop (see Deals.check); targets that were met then left are forgotten.
        val deals = DealStore(repo.db)
        val targets = deals.targets()
        val check = Deals.check(now.filter { it.priceCents > 0 }.associate { it.appid to it.priceCents }, targets, deals.told())
        deals.saveTold(check.keep)
        val met = now.filter { it.appid in check.news }.distinctBy { it.appid }
        // A game that reached your price is named for that, not again as a sale.
        val sales = fresh.filter { it.appid !in check.news }
        if (fresh.isEmpty() && news.isEmpty() && met.isEmpty()) return Result.success()
        // One nudge a day: something else already spoke today, or the sale heads-up has this day. Try again next time.
        val zone = java.time.ZoneId.systemDefault()
        if (Reminders.sentToday(repo.db) || Reminders.here(repo.db) || SaleSeasonAlerts.pendingToday(applicationContext, repo, java.time.Instant.now(), zone) || !SaleSeasonAlerts.canShow(applicationContext))
            return Result.success()
        val top = sales.maxByOrNull { it.discount }
        val (title, text) = alertCopy(top?.let { Sale(it.name, it.discount, it.priceText, repo.isLowestSeen(it)) }, sales.size, news.map { it.name },
            met.map { Met(it.name, it.priceText.ifEmpty { Prices.money(it.priceCents) }, Prices.money(targets.getValue(it.appid))) })
        // Remembered before showing, so a crash can never make it come twice.
        repo.db.setInts("sale_alerted", stillOn + fresh.map { it.appid })
        if (met.isNotEmpty()) deals.saveTold(check.told)
        // Remember the last 200 alerted free games (not just the currently-free ones), so a hiccup never re-alerts.
        if (news.isNotEmpty()) repo.db.setInts("free_alerted", (news.map { it.appid } + told).distinct().take(200))
        Reminders.markNudged(repo.db)
        // Wishlist news opens the Deal radar; free games alone open the app as it was.
        Notifier.show(applicationContext, ID, Notifier.CHANNEL_SALES, title, text, open = if (sales.isNotEmpty() || met.isNotEmpty()) OPEN else null)
        return Result.success()
    }

    companion object {
        private const val NAME = "wishlist-sales"
        /** The one sale notification (wishlist sales and free games share it). */
        const val ID = 3001

        /** The best wishlist sale to name. */
        data class Sale(val name: String, val discount: Int, val price: String, val lowest: Boolean)

        /** A wishlist game that reached the price you set: its name, today's price and your target (both as text). */
        data class Met(val name: String, val price: String, val target: String)

        /** Where tapping the note goes (MainActivity's shortcut for the Deal radar). */
        const val OPEN = "deals"

        /**
         * Title and text for the one note: [top] is the biggest new wishlist sale ([sales] new ones in all), [free] the
         * names of new free-to-keep games, [met] the wishlist games that just reached your 🎯 price (they lead the note).
         * Calm, and never "hurry".
         */
        fun alertCopy(top: Sale?, sales: Int, free: List<String>, met: List<Met> = emptyList()): Pair<String, String> {
            val freeLine = when (free.size) { 0 -> ""; 1 -> "${free[0]} is free to keep"; else -> "${free[0]} and ${free.size - 1} more are free to keep" }
            // A price you asked about leads: it's the news you chose to hear.
            if (met.isNotEmpty()) {
                val m = met[0]
                val others = when (met.size) { 1 -> ""; 2 -> " ${met[1].name} reached your price too."; else -> " ${met.size - 1} more reached your price too." }
                val sale = top?.let { " On sale too: ${it.name}, ${it.discount}% off" + (if (sales > 1) ", and ${sales - 1} more from your wishlist." else ".") } ?: ""
                return "🎯 ${m.name} is ${m.price}" to
                    "Under the ${m.target} you set.$others$sale" + (if (freeLine.isNotEmpty()) " $freeLine." else "") + " Tap to see."
            }
            if (top == null) return "🎁 $freeLine" to "100% off on Steam for a short time. Tap to see."
            val more = if (sales > 1) " and ${sales - 1} more from your wishlist" else ""
            val title = "${top.name} is ${top.discount}% off"
            val text = "${top.price} right now${if (top.lowest) ", the lowest we've seen" else ""}$more." +
                (if (freeLine.isNotEmpty()) " Also: $freeLine." else "") + " Tap to see."
            return title to text
        }

        fun schedule(ctx: Context, on: Boolean) {
            val wm = WorkManager.getInstance(ctx)
            if (!on) { wm.cancelUniqueWork(NAME); return }
            val req = PeriodicWorkRequestBuilder<SaleWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
