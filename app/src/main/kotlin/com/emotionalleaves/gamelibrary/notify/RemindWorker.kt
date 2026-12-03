package com.emotionalleaves.gamelibrary.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.emotionalleaves.gamelibrary.EXTRA_OPEN
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.MainActivity
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.PlanStore
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.Plan
import com.emotionalleaves.gamelibrary.domain.Remind
import com.emotionalleaves.gamelibrary.widget.EXTRA_PLAY_APPID
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** With [EXTRA_PLAY_APPID]: the session length to start the timer with (from a plan reminder's ▶ Play). */
const val EXTRA_PLAY_MINUTES = "play_minutes"

/**
 * Plan reminders (opt-in): one gentle notification for a planned game, at its time of day. All decisions are in
 * [Remind.decide]; this is the storage and Android side.
 *
 * Scheduling: a single one-off WorkManager job, always aimed at the *next moment something could be due* (a plan's
 * reminder time, the end of "you're already in the app", or a 6-hour safety-net look). Each run decides, maybe
 * notifies, and appends the next run after itself; leaving the app or changing a setting replaces it with a fresh
 * check. Why not a periodic worker: to land near 4:30 pm it would have to wake every 15–30 minutes all day (30+
 * wake-ups for one notification), while this wakes a few times a day. Why not exact alarms: they need an extra
 * permission and don't survive a reboot; WorkManager persists its jobs across reboots and app updates by itself.
 * WorkManager may run a job a little late in Doze; that's fine for a gentle nudge, and one that's very late (past
 * [Remind.WINDOW_S]) is simply dropped rather than sent at an odd hour.
 */
class RemindWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? GameLibraryApp ?: return Result.success()
        val repo = app.repo
        if (!repo.db.bool(Reminders.ON)) return Result.success()
        val now = Instant.now()
        var next = now.plusSeconds(3600)
        try {
            // Both the app's notifications and this channel must be allowed, or a reminder that can't show would count as sent.
            val nm = NotificationManagerCompat.from(applicationContext)
            val channelOk = nm.getNotificationChannel(Reminders.CHANNEL)?.importance != android.app.NotificationManager.IMPORTANCE_NONE
            // On the morning a big sale starts, its heads-up is the day's one nudge: plan reminders wait (nothing is recorded).
            val canShow = nm.areNotificationsEnabled() && channelOk && !SaleSeasonAlerts.pendingToday(applicationContext, repo, now, ZoneId.systemDefault())
            val d = runCatching { Reminders.check(repo, now, ZoneId.systemDefault(), send = canShow) }.getOrNull()
            d?.next?.let { next = it }
            d?.item?.let { runCatching { Reminders.post(applicationContext, repo, it) } }
        } finally {
            // Always queue the next look, so one hiccup never silences reminders until the app is next opened.
            Reminders.schedule(applicationContext, next, fromWorker = true)
        }
        return Result.success()
    }
}

object Reminders {
    const val ON = "remind_on"
    private const val SENT = "remind_sent"
    private const val DAY = "remind_day"
    private const val SEEN = "app_seen_at"
    private const val NAME = "plan-remind"
    const val CHANNEL = "plan_remind"
    const val ID = 2101
    private const val ACTION_LET_GO = "com.emotionalleaves.gamelibrary.REMIND_LET_GO"

    /** True while the app is on screen (same process as the worker), so a reminder never pops up over the app itself. */
    @Volatile var inApp = false

    fun times(db: Db) = Remind.Times(
        db.int("remind_morning", 10 * 60), db.int("remind_afternoon", 16 * 60 + 30), db.int("remind_evening", 19 * 60 + 30),
        db.int("remind_any", 18 * 60), db.bool("remind_weekday_mornings"),
    )

    fun saveTimes(db: Db, t: Remind.Times) {
        db.set("remind_morning", t.morning); db.set("remind_afternoon", t.afternoon); db.set("remind_evening", t.evening)
        db.set("remind_any", t.anyTime); db.set("remind_weekday_mornings", t.weekdayMornings)
    }

    /** Remembers that you were in the app just now. */
    fun seen(db: Db, at: Long = ProgressStore.now()) = db.set(SEEN, at)

    /**
     * Today's one nudge already went out: a plan reminder, the daily invitation, a sale alert or the sale-season
     * heads-up. Every notifier checks this, so it's never two in a day.
     */
    fun sentToday(db: Db, today: LocalDate = LocalDate.now()) = db.str(DAY) == today.toString()

    /** Another gentle nudge (the daily invitation, a sale alert, the sale heads-up) went out today, so nothing else follows it. */
    fun markNudged(db: Db, today: LocalDate = LocalDate.now()) = db.set(DAY, today.toString())

    /** You're in the app, or were very recently: no nudges needed. */
    fun here(db: Db, now: Long = ProgressStore.now()) = inApp || now - db.lng(SEEN) < Remind.RECENT_OPEN_S

    /**
     * Decides for [now]. With [send], a chosen plan is recorded as reminded about (before it's shown, so a crash can
     * never make it come twice); without it (notifications blocked) nothing is recorded.
     */
    fun check(repo: Repo, now: Instant, zone: ZoneId, send: Boolean = true): Remind.Decision {
        val db = repo.db
        val today = now.atZone(zone).toLocalDate()
        val items = repo.plans.items()
        val played = repo.plans.played(today, today, items)
        val seen = maxOf(db.lng(SEEN), db.lng("reminder_last_open"), if (inApp) now.epochSecond else 0L)
        val st = Remind.State(
            sent = db.strList(SENT).toSet(), lastDay = db.str(DAY).takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            lastSeen = seen, snoozed = repo.snoozed(today), letGo = db.strList(PlanStore.LET_GO).toSet(),
        )
        val d = Remind.decide(now, zone, items, played, st, times(db))
        if (d.item == null || !send) return d.copy(item = null)
        db.setStrs(SENT, (db.strList(SENT) + d.item.key).distinct().takeLast(40))
        db.set(DAY, today.toString())
        return d
    }

    fun post(ctx: Context, repo: Repo, item: Plan.Item) {
        val name = runCatching { repo.db.one("SELECT name FROM games WHERE appid=?", item.appid) { it.getString(0) } }.getOrNull() ?: "Your planned game"
        val pet = repo.db.str("pet_name").takeIf { it.isNotEmpty() && !repo.db.bool("pet_hidden") }
        val c = Remind.copy(item, name, pet)
        repo.db.set(LAST_APPID, item.appid)
        if (Build.VERSION.SDK_INT >= 26) ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Plan reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val base = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val open = PendingIntent.getActivity(ctx, ID, Intent(base).putExtra(EXTRA_OPEN, "plan"), flags)
        val play = PendingIntent.getActivity(ctx, ID + 1, Intent(base).putExtra(EXTRA_PLAY_APPID, item.appid).putExtra(EXTRA_PLAY_MINUTES, item.minutes), flags)
        val letGo = PendingIntent.getBroadcast(ctx, ID + 2, Intent(ctx, RemindActionReceiver::class.java).setAction(ACTION_LET_GO)
            .putExtra("date", item.date.toString()).putExtra("appid", item.appid), flags)
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.mipmap.ic_launcher).setContentTitle(c.title).setContentText(c.text)
            .setAutoCancel(true).setContentIntent(open).setOnlyAlertOnce(true)
            .addAction(0, "▶ Play", play).addAction(0, "Not today", letGo)
            // Gone by itself when quiet hours start: a reminder about tonight shouldn't greet you tomorrow.
            .setTimeoutAfter(maxOf(60_000L, java.time.Duration.between(Instant.now(), item.date.atTime(Remind.QUIET_FROM / 60, 0).atZone(ZoneId.systemDefault()).toInstant()).toMillis()))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(ID, n) }
    }

    fun dismiss(ctx: Context) = runCatching { NotificationManagerCompat.from(ctx).cancel(ID) }

    /** Only clears today's reminder if it was about [appid] (the Play tile or a widget shouldn't clear a different one). */
    fun dismissFor(ctx: Context, db: Db, appid: Int) { if (db.int(LAST_APPID, -1) == appid) dismiss(ctx) }
    const val LAST_APPID = "remind_last_appid"

    /** Plans the next check at [at]. From the worker itself it queues after the running job; otherwise it replaces any. */
    fun schedule(ctx: Context, at: Instant, fromWorker: Boolean = false) = runCatching {
        val delay = maxOf(0L, at.toEpochMilli() - System.currentTimeMillis())
        val req = OneTimeWorkRequestBuilder<RemindWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(NAME, if (fromWorker) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, req)
    }

    /** Look again now (it reschedules itself from there): after turning reminders on, changing times, or leaving the app. */
    fun kick(ctx: Context) {
        val repo = (ctx.applicationContext as? GameLibraryApp)?.repo ?: return
        if (repo.db.bool(ON)) schedule(ctx, Instant.now())
    }

    fun setOn(ctx: Context, db: Db, on: Boolean) {
        db.set(ON, on)
        if (on) schedule(ctx, Instant.now()) else runCatching { WorkManager.getInstance(ctx).cancelUniqueWork(NAME); dismiss(ctx) }
    }

    /** The app went to the background: you were just here, and the plan may have changed. */
    fun left(app: GameLibraryApp) {
        inApp = false
        seen(app.repo.db)
        kick(app)
    }

    /** The app came to the front: no reminder while you're here. */
    fun back(db: Db) {
        inApp = true
        seen(db)
    }
}

/** "Not today": the reminder goes away and the plan is let go of (so the soft "move it?" offer won't ask about it either). */
class RemindActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.dismiss(context)
        val repo = (context.applicationContext as? GameLibraryApp)?.repo ?: return
        val date = intent.getStringExtra("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        val appid = intent.getIntExtra("appid", 0).takeIf { it != 0 } ?: return
        val pending = goAsync()
        Thread {
            try { repo.plans.letGo(Plan.Item(date, appid)); repo.bump() } catch (_: Exception) {} finally { pending.finish() }
        }.start()
    }
}
