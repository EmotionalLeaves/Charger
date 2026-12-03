package com.emotionalleaves.gamelibrary.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.MainActivity
import com.emotionalleaves.gamelibrary.R
import java.util.Calendar

/** Session-timer and (optional) daily invitation notifications. Wording is an invitation, never a nag. */
object Notifier {
    private const val CHANNEL_TIMER = "timer"
    private const val CHANNEL_INVITE = "invite"
    private const val ID_TIMER = 1501
    private const val CHANNEL_RUNNING = "running"
    const val CHANNEL_SALES = "sales"
    private const val ID_INVITE = 2001
    const val EXTRA_KIND = "kind"

    fun channels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_TIMER, "Session timer", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_INVITE, "Daily invitation", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_SALES, "Wishlist sales", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(Reminders.CHANNEL, "Plan reminders", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_RUNNING, "Session countdown", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
    }

    private fun pending(ctx: Context, kind: String, req: Int): PendingIntent =
        PendingIntent.getBroadcast(ctx, req, Intent(ctx, AlarmReceiver::class.java).putExtra(EXTRA_KIND, kind),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun scheduleTimer(ctx: Context, atMillis: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending(ctx, "timer", ID_TIMER))
    }

    /** A quiet countdown in the notification shade while you play; the "time's up" one replaces it. */
    fun showCountdown(ctx: Context, game: String, endMillis: Long) {
        val open = PendingIntent.getActivity(ctx, ID_TIMER, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL_RUNNING).setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Playing $game").setContentText("Come back when the timer ends for your XP and a pack ✨")
            .setWhen(endMillis).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setOngoing(false).setSilent(true).setContentIntent(open).setTimeoutAfter(endMillis - System.currentTimeMillis()).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(ID_TIMER, n) }
    }

    fun cancelTimer(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx, "timer", ID_TIMER))
        NotificationManagerCompat.from(ctx).cancel(ID_TIMER)
    }

    fun scheduleInvite(ctx: Context, hour: Int, minute: Int) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending(ctx, "invite", ID_INVITE))
    }

    fun cancelInvite(ctx: Context) = ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx, "invite", ID_INVITE))

    /** [open]: where tapping it should go (a MainActivity shortcut name, like "sale"); null opens the app as it was. */
    /** Only a shown invitation counts as the day's nudge: a blocked one mustn't hold back anything else. */
    private fun inviteCanShow(ctx: Context): Boolean {
        val nm = androidx.core.app.NotificationManagerCompat.from(ctx)
        return nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL_INVITE)?.importance != android.app.NotificationManager.IMPORTANCE_NONE
    }

    fun show(ctx: Context, id: Int, channel: String, title: String, text: String, open: String? = null) {
        val intent = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (open != null) intent.putExtra(com.emotionalleaves.gamelibrary.EXTRA_OPEN, open)
        val tap = PendingIntent.getActivity(ctx, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, channel).setSmallIcon(R.mipmap.ic_launcher).setContentTitle(title).setContentText(text)
            .setAutoCancel(true).setContentIntent(tap).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }

    /** The daily invitation names something real: today's advent door or the pick itself (waiting packs stay quiet: the Cards tab counts them). */
    internal fun inviteText(repo: com.emotionalleaves.gamelibrary.data.Repo, today: java.time.LocalDate = java.time.LocalDate.now()): Pair<String, String> {
        val pick = repo.db.str("today_pick").split(':').takeIf { it.size == 2 && it[0] == today.toString() }?.get(1)?.toIntOrNull()
            ?.let { a -> repo.db.one("SELECT name FROM games WHERE appid=?", a) { it.getString(0) } }
        val pickLine = pick?.let { "Your pick today is $it." } ?: "Your pick of the day is waiting."
        return when {
            com.emotionalleaves.gamelibrary.domain.Advent.unlocked(today.dayOfMonth, today) && today.dayOfMonth !in repo.progress.adventOpened(today.year) ->
                "🎄 Door ${today.dayOfMonth} is waiting" to "Open today's advent door. $pickLine"
            pick != null -> "Fancy a little $pick?" to "No pressure. A short session earns a card pack."
            else -> "Fancy a little game?" to "No pressure. Your pick of the day is waiting, with a pack to earn."
        }
    }

    internal fun fire(ctx: Context, kind: String) {
        when (kind) {
            "timer" -> show(ctx, ID_TIMER, CHANNEL_TIMER, "Time's up ✨", "Nice! Open Game Library to collect your XP and a card pack.")
            "invite" -> {
                val repo = (ctx.applicationContext as GameLibraryApp).repo
                val (title, text) = runCatching { inviteText(repo) }.getOrDefault("Fancy a little game?" to "No pressure. Your pick of the day is waiting, with a pack to earn.")
                // A plan reminder already came today: one gentle nudge a day is plenty.
                // Skipped while you're in the app (or were just now); once shown, it counts as today's one nudge.
                // And if a plan reminder is coming for today's plan, let that more personal one speak instead.
                val planWillSpeak = repo.db.bool(Reminders.ON) && runCatching { repo.plans.openToday().isNotEmpty() }.getOrDefault(false)
                // The sale-season heads-up has its morning to itself too.
                fun saleDay() = SaleSeasonAlerts.pendingToday(ctx, repo, java.time.Instant.now(), java.time.ZoneId.systemDefault())
                if (!Reminders.sentToday(repo.db) && !Reminders.here(repo.db) && !planWillSpeak && inviteCanShow(ctx) && !saleDay()) { show(ctx, ID_INVITE, CHANNEL_INVITE, title, text); Reminders.markNudged(repo.db) }
                if (repo.db.bool("invite_on")) scheduleInvite(ctx, repo.db.int("invite_hour", 19), repo.db.int("invite_minute", 0))
            }
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifier.fire(context, intent.getStringExtra(Notifier.EXTRA_KIND) ?: return)
    }
}

/** Alarms don't survive a reboot or an app update; put the daily invitation back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repo = (context.applicationContext as GameLibraryApp).repo
        if (repo.db.bool("invite_on")) Notifier.scheduleInvite(context, repo.db.int("invite_hour", 19), repo.db.int("invite_minute", 0))
    }
}
