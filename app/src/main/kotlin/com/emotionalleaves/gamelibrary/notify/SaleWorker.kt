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
 * for prices) and sends at most one quiet notification about games that just went on sale.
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
        repo.db.setInts("sale_alerted", alerted.filter { a -> now.any { it.appid == a && it.discount > 0 } } + fresh.map { it.appid })
        if (fresh.isNotEmpty()) {
            val top = fresh.maxBy { it.discount }
            val more = if (fresh.size > 1) " and ${fresh.size - 1} more from your wishlist" else ""
            Notifier.show(applicationContext, 3001, Notifier.CHANNEL_SALES, "${top.name} is ${top.discount}% off",
                "${top.priceText} right now${if (repo.isLowestSeen(top)) ", the lowest we've seen" else ""}$more. Tap to see.")
        }
        // Free-to-keep games (100% off for a few days) are worth a heads-up too, once each.
        runCatching {
            val free = repo.freeToKeep() ?: return@runCatching   // couldn't check: change nothing, so nobody gets re-alerted
            val told = repo.db.intList("free_alerted").toSet()
            val news = free.filter { it.appid !in told }
            // Remember the last 200 alerted games (not just the currently-free ones), so a hiccup never re-alerts.
            repo.db.setInts("free_alerted", (news.map { it.appid } + told).distinct().take(200))
            if (news.isNotEmpty()) Notifier.show(applicationContext, 3002, Notifier.CHANNEL_SALES, "🎁 ${news.first().name} is free to keep",
                "100% off on Steam for a short time" + (if (news.size > 1) ", and ${news.size - 1} more" else "") + ". Tap to see.")
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "wishlist-sales"
        fun schedule(ctx: Context, on: Boolean) {
            val wm = WorkManager.getInstance(ctx)
            if (!on) { wm.cancelUniqueWork(NAME); return }
            val req = PeriodicWorkRequestBuilder<SaleWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
