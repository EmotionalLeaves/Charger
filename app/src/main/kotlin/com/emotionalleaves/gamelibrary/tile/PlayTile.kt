package com.emotionalleaves.gamelibrary.tile

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.MainActivity
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.notify.EXTRA_PLAY_MINUTES
import com.emotionalleaves.gamelibrary.ui.screens.DURATION_DEFAULT
import com.emotionalleaves.gamelibrary.widget.EXTRA_PLAY_APPID
import com.emotionalleaves.gamelibrary.widget.PickWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the tile offers: today's pick (same rule as Today and the widget) and how long to play it. */
data class TilePick(val appid: Int, val name: String, val minutes: Int) {
    companion object {
        /** Reads the database: call off the main thread. Null when there's no account or no games yet. */
        fun load(repo: Repo): TilePick? = runCatching { loadOrNull(repo) }.getOrNull()

        private fun loadOrNull(repo: Repo): TilePick? {
            if (!repo.hasAccount) return null
            val games = repo.games.value.ifEmpty { repo.loadGames() }
            if (games.isEmpty()) return null
            val pick = PickWidget.todaysPick(repo, games) ?: return null
            // A Play plan for this game today brings its own length; otherwise your usual session.
            val planned = repo.plans.openToday().firstOrNull { it.appid == pick.appid }?.minutes
            return TilePick(pick.appid, pick.name, planned?.takeIf { it > 0 } ?: repo.db.int("session_minutes", DURATION_DEFAULT))
        }

        /** "Hollow Knight · 15 min" (long names shortened so the minutes still show in the shade), or a gentle fallback. */
        fun subtitle(pick: TilePick?, maxName: Int = 22): String {
            if (pick == null) return "Open Game Library"
            val name = pick.name.trim().ifEmpty { "Today's pick" }
            val short = if (name.length <= maxName) name else name.take(maxName - 1).trimEnd() + "…"
            return "$short · ${pick.minutes} min"
        }

        /** Opens the app; with a pick, straight into its session. */
        fun intent(context: Context, pick: TilePick?): Intent {
            val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (pick != null) i.putExtra(EXTRA_PLAY_APPID, pick.appid).putExtra(EXTRA_PLAY_MINUTES, pick.minutes)
            return i
        }

        /** Words for the result of asking the system to add the tile (Android 13+). */
        fun addResultMessage(code: Int): String = when (code) {
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Added! Swipe down to find ▶ Play a game."
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "It's already in your Quick Settings."
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> "No problem: you can add it any time."
            else -> "Your phone didn't let us add it. You can add it by hand: $HOW_TO"
        }

        const val HOW_TO = "Swipe down twice → edit (✎) → drag ‘Play a game’ up."

        fun component(context: Context) = ComponentName(context, PlayTileService::class.java)
    }
}

/** Quick Settings tile: one tap from anywhere to today's game. Lowering the step to starting is the whole point. */
class PlayTileService : TileService() {
    private var scope: CoroutineScope? = null
    /** Last pick shown, so a tap doesn't have to wait for the database. */
    private var shown: TilePick? = null
    private var loaded = false

    private fun repo(): Repo? = (applicationContext as? GameLibraryApp)?.let { app -> runCatching { app.repo }.getOrNull() }

    override fun onStartListening() {
        super.onStartListening()
        scope?.cancel()
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }
        loaded = false   // the pick may have changed since last time (a new day, a finished game): never open a stale one
        render() // Label and icon straight away; the pick follows.
        s.launch {
            val pick = withContext(Dispatchers.IO) { repo()?.let { TilePick.load(it) } }
            shown = pick; loaded = true
            render()
        }
    }

    override fun onStopListening() {
        scope?.cancel(); scope = null
        super.onStopListening()
    }

    private fun render() {
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_play_label)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_play)
        // Active looks inviting; there's nothing to toggle, a tap just opens the game.
        tile.state = if (shown != null || !loaded) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = if (loaded) TilePick.subtitle(shown) else null
        tile.contentDescription = if (shown != null) "Play a game: ${TilePick.subtitle(shown)}" else getString(R.string.tile_play_label)
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (loaded) { open(shown); return }
        // Tapped before the pick arrived: fetch it, then go (on the service's own scope, so closing the shade can't cancel it).
        life.launch { open(withContext(Dispatchers.IO) { repo()?.let { TilePick.load(it) } }) }
    }

    /** Lives as long as the service (not just while the shade is open). */
    private val life = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onDestroy() {
        life.cancel(); scope?.cancel()
        super.onDestroy()
    }

    private fun open(pick: TilePick?) {
        val go = {
            val intent = TilePick.intent(this, pick)
            runCatching {
                if (Build.VERSION.SDK_INT >= 34) {
                    startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                } else {
                    @Suppress("DEPRECATION") startActivityAndCollapse(intent)
                }
            }.onFailure { runCatching { startActivity(intent) } } // Some phones refuse the collapse call: still open the app.
        }
        // From the lock screen: unlock first, then open.
        if (isLocked) unlockAndRun { go() } else go()
    }
}
