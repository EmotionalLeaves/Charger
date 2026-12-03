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
 * Game news, checked once a day in the background so it's ready when you open the app. Only on Wi-Fi (or another
 * unmetered network) and never on low battery; with the app open it's checked on any network instead (see syncNow).
 * It never notifies: news waits quietly on the News screen (and, for a big update, one card under "More for today").
 */
class NewsWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as GameLibraryApp).repo
        if (!repo.hasAccount) return Result.success()
        runCatching {
            if (repo.games.value.isEmpty()) repo.reload()
            repo.refreshNews()
        }
        return Result.success()   // failures are fine: tomorrow's check (or opening the app) catches up
    }

    companion object {
        private const val NAME = "game-news"

        fun schedule(ctx: Context) = runCatching {
            val req = PeriodicWorkRequestBuilder<NewsWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build()).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
