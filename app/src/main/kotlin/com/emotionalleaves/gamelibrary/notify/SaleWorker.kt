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
import java.util.concurrent.TimeUnit

/**
 * Optional wishlist sale alerts: twice a day, checks prices of your wishlist (public store data, no sign-in needed
 * for prices) and free-to-keep games, and sends at most one quiet notification about both together.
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
        if (fresh.isEmpty() && news.isEmpty()) return Result.success()
        // One nudge a day: something else already spoke today, or the sale heads-up has this day. Try again next time.
        val zone = java.time.ZoneId.systemDefault()
        if (Reminders.sentToday(repo.db) || Reminders.here(repo.db) || SaleSeasonAlerts.pendingToday(applicationContext, repo, java.time.Instant.now(), zone) || !SaleSeasonAlerts.canShow(applicationContext))
            return Result.success()
        val top = fresh.maxByOrNull { it.discount }
        val (title, text) = alertCopy(top?.let { Sale(it.name, it.discount, it.priceText, repo.isLowestSeen(it)) }, fresh.size, news.map { it.name })
        // Remembered before showing, so a crash can never make it come twice.
        repo.db.setInts("sale_alerted", stillOn + fresh.map { it.appid })
        // Remember the last 200 alerted free games (not just the currently-free ones), so a hiccup never re-alerts.
        if (news.isNotEmpty()) repo.db.setInts("free_alerted", (news.map { it.appid } + told).distinct().take(200))
        Reminders.markNudged(repo.db)
        Notifier.show(applicationContext, ID, Notifier.CHANNEL_SALES, title, text)
        return Result.success()
    }

    companion object {
        private const val NAME = "wishlist-sales"
        /** The one sale notification (wishlist sales and free games share it). */
        const val ID = 3001

        /** The best wishlist sale to name. */
        data class Sale(val name: String, val discount: Int, val price: String, val lowest: Boolean)

        /**
         * Title and text for the one note: [top] is the biggest new wishlist sale ([sales] new ones in all), [free] the
         * names of new free-to-keep games. Calm, and never "hurry".
         */
        fun alertCopy(top: Sale?, sales: Int, free: List<String>): Pair<String, String> {
            val freeLine = when (free.size) { 0 -> ""; 1 -> "${free[0]} is free to keep"; else -> "${free[0]} and ${free.size - 1} more are free to keep" }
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
