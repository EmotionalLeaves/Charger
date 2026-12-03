package com.emotionalleaves.gamelibrary.notify

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SaleStore
import com.emotionalleaves.gamelibrary.domain.SaleSeason
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Sale season's one heads-up: on the morning a big Steam sale starts, if you've shortlisted something for it.
 * Never more than one per sale. Timing decisions are in [SaleSeason] (pure); this is the Android side.
 *
 * Scheduling, like plan reminders: a single one-off WorkManager job aimed at the next sale's morning (WorkManager keeps it
 * across reboots and updates), re-aimed whenever the shortlist or the setting changes and when the app starts. No
 * network: everything it needs is already on the phone.
 */
class SaleSeasonWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? GameLibraryApp ?: return Result.success()
        val repo = app.repo
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        try {
            runCatching { check(applicationContext, repo, now, zone) }
        } finally {
            // Always aim at the next sale, so one hiccup never silences the next heads-up.
            SaleSeasonAlerts.schedule(applicationContext, repo, fromWorker = true)
        }
        return Result.success()
    }

    private fun check(ctx: Context, repo: Repo, now: Instant, zone: ZoneId) {
        val store = SaleStore(repo.db)
        if (!store.notifyOn) return
        val sale = SaleSeason.current(now) ?: return
        val told = store.told()
        if (!SaleSeason.notifyDue(sale, now, zone, told)) return
        // At 9 am the app usually isn't running, so the in-memory library may be empty: read it from the database then.
        val owned = repo.games.value.ifEmpty { repo.loadGames() }.map { it.appid }.toSet() + repo.ownedApps()
        val count = store.ids().count { it !in owned }
        if (count == 0) return
        // Never over the app itself: you're already looking at the Today card or the plan, so count it as told.
        if (Reminders.inApp) { store.markTold(sale.id); return }
        if (!SaleSeasonAlerts.canShow(ctx)) return   // can't show: don't count it as sent
        store.markTold(sale.id)                       // before showing, so a crash can never make it come twice
        // It has priority on its day: it goes out even if another nudge came this morning, and it's the day's one nudge
        // (the invitation, plan reminders and sale alerts stay quiet until tomorrow).
        Reminders.markNudged(repo.db, now.atZone(zone).toLocalDate())
        val (title, text) = SaleSeason.morningCopy(sale, now, zone, count)
        Notifier.show(ctx, SaleSeasonAlerts.ID, Notifier.CHANNEL_SALES, title, text, open = "sale")
    }
}

object SaleSeasonAlerts {
    private const val NAME = "sale-season"
    const val ID = 3003

    /**
     * True on the day a sale starts while its heads-up is still to come (it's on, the shortlist has something you don't
     * own, and it hasn't gone out). Other nudges stay quiet then, so the heads-up is the day's one nudge.
     */
    fun pendingToday(ctx: Context, repo: Repo, now: Instant, zone: ZoneId): Boolean = runCatching {
        // A heads-up that can't be shown (blocked, or you're in the app) must not silence the rest of the day.
        if (Reminders.inApp || !canShow(ctx)) return@runCatching false
        val store = SaleStore(repo.db)
        if (!store.notifyOn) return@runCatching false
        val ids = store.ids()
        if (ids.isEmpty()) return@runCatching false
        val sale = SaleSeason.current(now) ?: return@runCatching false
        if (sale.id in store.told() || sale.start.atZone(zone).toLocalDate() != now.atZone(zone).toLocalDate()) return@runCatching false
        if (now >= SaleSeason.morningOf(sale, zone).plusSeconds((SaleSeason.LATEST_HOUR - SaleSeason.MORNING_HOUR) * 3600L)) return@runCatching false
        // Just the ids (this can run in an alarm receiver on a cold start): no need to load the whole library.
        val owned = repo.games.value.map { it.appid }.ifEmpty { repo.db.query("SELECT appid FROM games") { it.getInt(0) } }.toSet() + repo.ownedApps()
        ids.any { it !in owned }
    }.getOrDefault(false)

    /** Both the app's notifications and the sales channel must be allowed. */
    fun canShow(ctx: Context): Boolean {
        val nm = NotificationManagerCompat.from(ctx)
        val channelOk = nm.getNotificationChannel(Notifier.CHANNEL_SALES)?.importance != android.app.NotificationManager.IMPORTANCE_NONE
        return nm.areNotificationsEnabled() && channelOk
    }

    /**
     * Aims the one job at the next sale's morning, or cancels it when there's nothing to tell (turned off, an empty
     * shortlist, or no more known sales). Cheap: settings reads only. Call off the main thread.
     */
    fun schedule(ctx: Context, repo: Repo, fromWorker: Boolean = false) = runCatching {
        val store = SaleStore(repo.db)
        val wm = WorkManager.getInstance(ctx)
        val next = if (store.notifyOn && store.ids().isNotEmpty()) SaleSeason.nextCheck(Instant.now(), ZoneId.systemDefault(), store.told()) else null
        if (next == null) { if (!fromWorker) wm.cancelUniqueWork(NAME); return@runCatching }
        // From the worker, a heads-up that's due but couldn't go out (notifications blocked, everything bought) is looked
        // at again in an hour, not straight away, so it never spins.
        val at = if (fromWorker) maxOf(next, Instant.now().plusSeconds(3600)) else next
        val delay = maxOf(0L, at.toEpochMilli() - System.currentTimeMillis())
        val req = OneTimeWorkRequestBuilder<SaleSeasonWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        wm.enqueueUniqueWork(NAME, if (fromWorker) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, req)
    }
}
