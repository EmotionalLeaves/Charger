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
import com.emotionalleaves.gamelibrary.EXTRA_OPEN
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.MainActivity
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.domain.PlaySession

/**
 * The Android side of session mode: the open session in the database, the ongoing "Play session" notification (a
 * chronometer counting down to the plan's end, then counting the time played), the two gentle care moments, and one
 * inexact alarm that wakes at the next moment anything changes ([PlaySession.nextWake]).
 *
 * Why an inexact alarm (setAndAllowWhileIdle, like the old session timer) and not an exact one: exact alarms need an
 * extra permission, and nothing here has to be to-the-second; the chronometer in the shade does the visible counting.
 * The alarm only flips the shade's chronometer, maybe sends one care moment, and plans the next look.
 *
 * All of it reads and writes the database: call it off the main thread (the receivers use goAsync and a thread).
 */
object PlaySessions {
    const val CHANNEL = "play_session"
    const val CHANNEL_CARE = "session_care"
    private const val ID_ONGOING = 1502
    private const val ID_CARE = 1503
    /** Setting: gentle care on (default) or off. */
    const val CARE_ON = "session_care"
    /** Setting: keep the screen on in the session view. */
    const val KEEP_ON = "session_keep_on"
    /** Setting: this session's care state, "sid|timeUpFor|stretched|snoozed". */
    private const val CARE_STATE = "session_care_state"

    const val ACTION_WAKE = "com.emotionalleaves.gamelibrary.SESSION_WAKE"
    const val ACTION_EXTEND = "com.emotionalleaves.gamelibrary.SESSION_EXTEND"
    const val ACTION_SNOOZE = "com.emotionalleaves.gamelibrary.SESSION_SNOOZE"
    const val EXTRA_SID = "sid"
    /** MainActivity shortcuts: back to the session, or straight to its check-in. */
    const val OPEN = "session"
    const val OPEN_DONE = "session_done"

    /** An open session. */
    data class Live(val id: Long, val appid: Int, val clock: PlaySession.Clock)

    private const val COLS = "id, appid, started_at, planned_min"
    private fun row(c: android.database.Cursor) = Live(c.getLong(0), c.getInt(1), PlaySession.Clock(c.getLong(2), c.getInt(3)))

    /** The newest session that's still open and live (in its plan, or not too long past it). */
    fun open(db: Db, now: Long = ProgressStore.now()): Live? = db.one(
        "SELECT $COLS FROM sessions WHERE ended_at IS NULL AND started_at > ? ORDER BY started_at DESC LIMIT 1",
        now - PlaySession.MAX_MIN * 60L - PlaySession.LIVE_AFTER_S, row = ::row,
    )?.takeIf { it.clock.live(now) }

    /** Session [id] while it's still open (null once ended or gone). */
    fun get(db: Db, id: Long): Live? = db.one("SELECT $COLS FROM sessions WHERE id=? AND ended_at IS NULL", id, row = ::row)

    fun care(db: Db, sid: Long): PlaySession.CareState {
        val on = db.bool(CARE_ON, true)
        val parts = db.str(CARE_STATE).split('|')
        if (parts.size != 4 || parts[0].toLongOrNull() != sid) return PlaySession.CareState(on = on)
        return PlaySession.CareState(on, snoozed = parts[3] == "1", timeUpFor = parts[1].toIntOrNull(), stretched = parts[2] == "1")
    }

    private fun saveCare(db: Db, sid: Long, st: PlaySession.CareState) =
        db.set(CARE_STATE, "$sid|${st.timeUpFor ?: ""}|${if (st.stretched) 1 else 0}|${if (st.snoozed) 1 else 0}")

    fun channels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannels(channelList())
    }

    @androidx.annotation.RequiresApi(26)
    internal fun channelList(): List<NotificationChannel> = listOf(
        NotificationChannel(CHANNEL, "Play session", NotificationManager.IMPORTANCE_LOW).apply {
            description = "A quiet timer in the shade while you play"; setShowBadge(false)
        },
        NotificationChannel(CHANNEL_CARE, "Gentle check-ins", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Time's up, and one water-and-stretch moment on long sessions"; setShowBadge(false)
        },
    )

    // ------------------------------------------------------------------ what the app calls

    /** A session just started (or its plan changed): the shade shows it, and the alarm aims at the next moment. */
    fun refresh(ctx: Context, repo: Repo, sid: Long, now: Long = ProgressStore.now()) {
        val live = get(repo.db, sid)?.takeIf { it.clock.live(now) } ?: return end(ctx, sid)
        showOngoing(ctx, repo, live, now)
        schedule(ctx, PlaySession.nextWake(now, live.clock, care(repo.db, sid)))
        com.emotionalleaves.gamelibrary.widget.Widgets.refreshAll(ctx)
    }

    /** "+15 min" (from the view or the shade). Returns the new plan in minutes, or null if the session is over. */
    fun extend(ctx: Context, repo: Repo, sid: Long, now: Long = ProgressStore.now()): Int? {
        val live = get(repo.db, sid) ?: return null
        val m = PlaySession.extend(live.clock, now)
        repo.db.exec("UPDATE sessions SET planned_min=? WHERE id=?", m, sid)
        runCatching { NotificationManagerCompat.from(ctx).cancel(ID_CARE) }
        refresh(ctx, repo, sid, now)
        repo.bump()
        return m
    }

    /** "I'm still happily playing": no more care moments this session. */
    fun snooze(ctx: Context, repo: Repo, sid: Long) {
        saveCare(repo.db, sid, care(repo.db, sid).copy(snoozed = true))
        runCatching { NotificationManagerCompat.from(ctx).cancel(ID_CARE) }
        refresh(ctx, repo, sid)
        repo.bump()
    }

    /** Care switched on or off (Settings or the session view). */
    fun setCare(ctx: Context, repo: Repo, on: Boolean) {
        repo.db.set(CARE_ON, on)
        if (!on) runCatching { NotificationManagerCompat.from(ctx).cancel(ID_CARE) }
        open(repo.db)?.let { refresh(ctx, repo, it.id) }
        repo.bump()
    }

    /** The session ended (or was left behind): the shade and the alarm go quiet. */
    fun end(ctx: Context, sid: Long? = null) {
        // The session widget goes back to "Ready when you are".
        com.emotionalleaves.gamelibrary.widget.Widgets.refreshAll(ctx)
        // Ending an old, forgotten session must not silence the one running now.
        if (sid != null) { val now = runCatching { open((ctx.applicationContext as com.emotionalleaves.gamelibrary.GameLibraryApp).repo.db) }.getOrNull(); if (now != null && now.id != sid) return }
        runCatching { ctx.getSystemService(AlarmManager::class.java).cancel(wakeIntent(ctx)) }
        runCatching { NotificationManagerCompat.from(ctx).cancel(ID_ONGOING); NotificationManagerCompat.from(ctx).cancel(ID_CARE) }
        // Anything left from the old session timer, too.
        runCatching { Notifier.cancelTimer(ctx) }
    }

    /** After a reboot or an update: an open session gets its shade and alarm back. */
    fun rearm(ctx: Context, repo: Repo) { open(repo.db)?.let { refresh(ctx, repo, it.id) } }

    // ------------------------------------------------------------------ the alarm

    /** The alarm went off: flip the shade, maybe one care moment, plan the next look. */
    internal fun wake(ctx: Context, repo: Repo, now: Long = ProgressStore.now()) {
        val live = open(repo.db, now) ?: return end(ctx)
        var st = care(repo.db, live.id)
        PlaySession.due(now, live.clock, st)?.let { k ->
            st = PlaySession.given(k, live.clock, st)
            saveCare(repo.db, live.id, st)
            // Looking at the session already? Its own card says it; a notification over it would only startle. "Looking"
            // means the session view is showing *and* the app is in front: it stays composed while you're off in your game,
            // which is exactly when the time's-up note is needed.
            val looking = com.emotionalleaves.gamelibrary.ui.screens.SessionNav.visible && Reminders.inApp
            if (!looking) postCare(ctx, repo, live, k, now)
            repo.bump()
        }
        showOngoing(ctx, repo, live, now)
        schedule(ctx, PlaySession.nextWake(now, live.clock, st))
        // The plan just ended (or a care moment came): the session widget's line moves on too.
        com.emotionalleaves.gamelibrary.widget.Widgets.refreshAll(ctx)
    }

    private fun wakeIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(ctx, ID_ONGOING,
        Intent(ctx, PlaySessionReceiver::class.java).setAction(ACTION_WAKE), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun schedule(ctx: Context, at: Long?) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        if (at == null) { am.cancel(wakeIntent(ctx)); return }
        // Inexact alarms can land up to ~75% of their lead late, so look again at least every 10 minutes: a moment is never missed.
        val soon = minOf(at, System.currentTimeMillis() / 1000 + 10 * 60)
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, soon * 1000, wakeIntent(ctx)) }
    }

    // ------------------------------------------------------------------ notifications

    private fun gameName(repo: Repo, appid: Int) =
        runCatching { repo.db.one("SELECT name FROM games WHERE appid=?", appid) { it.getString(0) } }.getOrNull() ?: "your game"

    private fun activity(ctx: Context, req: Int, open: String, sid: Long? = null): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(EXTRA_OPEN, open)
        if (sid != null) i.putExtra(EXTRA_SID, sid)
        return PendingIntent.getActivity(ctx, req, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun broadcast(ctx: Context, req: Int, action: String, sid: Long): PendingIntent = PendingIntent.getBroadcast(ctx, req,
        Intent(ctx, PlaySessionReceiver::class.java).setAction(action).putExtra(EXTRA_SID, sid), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun canShow(ctx: Context) = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    private fun showOngoing(ctx: Context, repo: Repo, live: Live, now: Long) {
        if (!canShow(ctx)) return
        channels(ctx)
        val goal = runCatching { repo.goals.nextUp(live.appid)?.text }.getOrNull()
        val s = PlaySession.shade(now, live.clock, gameName(repo, live.appid), goal)
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_tile_play)
            .setContentTitle(s.title).setContentText(s.text)
            .setWhen(s.whenMs).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(s.countDown)
            .setOngoing(true).setSilent(true).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(activity(ctx, ID_ONGOING, OPEN))
            .addAction(0, "+${PlaySession.EXTEND_MIN} min", broadcast(ctx, ID_ONGOING + 10, ACTION_EXTEND, live.id))
            .addAction(0, "I'm done", activity(ctx, ID_ONGOING + 11, OPEN_DONE, live.id))
            // Never left behind in the shade: gone by itself once the session is no longer live.
            .setTimeoutAfter(maxOf(60_000L, (live.clock.endsAt + PlaySession.LIVE_AFTER_S - now) * 1000))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(ID_ONGOING, n) }
    }

    private fun postCare(ctx: Context, repo: Repo, live: Live, care: PlaySession.Care, now: Long) {
        if (!canShow(ctx)) return
        channels(ctx)
        val c = PlaySession.careCopy(care, gameName(repo, live.appid), now, live.clock)
        val n = NotificationCompat.Builder(ctx, CHANNEL_CARE).setSmallIcon(R.drawable.ic_tile_play)
            .setContentTitle(c.title).setContentText(c.text).setAutoCancel(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(activity(ctx, ID_CARE, OPEN))
            // Short enough that the shade never cuts it to "I'M STILL HAPPILY PLA…".
            .addAction(0, "Still playing 🙂", broadcast(ctx, ID_CARE + 10, ACTION_SNOOZE, live.id))
            .addAction(0, "I'm done", activity(ctx, ID_CARE + 11, OPEN_DONE, live.id))
            .setTimeoutAfter(30 * 60_000L)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(ID_CARE, n) }
    }
}

/** The session's alarm and the shade's buttons (+15 min, I'm still happily playing). Database work happens on a thread. */
class PlaySessionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repo = (context.applicationContext as? GameLibraryApp)?.repo ?: return
        val action = intent.action ?: return
        val sid = intent.getLongExtra(PlaySessions.EXTRA_SID, -1L)
        val pending = goAsync()
        Thread {
            try {
                when (action) {
                    PlaySessions.ACTION_WAKE -> PlaySessions.wake(context, repo)
                    PlaySessions.ACTION_EXTEND -> if (sid > 0) PlaySessions.extend(context, repo, sid)
                    PlaySessions.ACTION_SNOOZE -> if (sid > 0) PlaySessions.snooze(context, repo, sid)
                }
            } catch (_: Exception) {
            } finally { pending.finish() }
        }.start()
    }
}
