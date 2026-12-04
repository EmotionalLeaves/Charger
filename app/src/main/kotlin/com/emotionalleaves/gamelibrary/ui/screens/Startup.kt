package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.data.ProgressStore
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Celebration
import com.emotionalleaves.gamelibrary.update.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** First thing on launch: show saved data instantly, then sync, sort, reward and check for updates quietly. */
suspend fun startupWork(state: AppState, app: GameLibraryApp) {
    val repo = state.repo
    repo.reload()
    withContext(Dispatchers.IO) {
        val r = repo.db
        val r0 = r.lng("reminder_last_open")
        r.set("reminder_last_open", ProgressStore.now())
        // Sale season's one morning heads-up, re-aimed in case the time zone or the known sales changed.
        com.emotionalleaves.gamelibrary.notify.SaleSeasonAlerts.schedule(app, repo)
        // Game news, once a day on Wi-Fi in the background (never a notification).
        com.emotionalleaves.gamelibrary.notify.NewsWorker.schedule(app)
        state.ignoredInvites = if (r.bool("invite_on")) Logic.ignoredReminders(r.lng("invite_since"), r0, ProgressStore.now(), r.int("invite_hour", 19), r.int("invite_minute", 0)) else 0
    }
    if (repo.db.bool("imported_v1") && !repo.db.bool("imported_v1_seen")) {
        repo.db.set("imported_v1_seen", true)
        state.celebrations += Celebration.Message("Welcome to the new Game Library ✨",
            "Rebuilt from scratch: faster, smoother, and now with collectible cards. Your XP, trophies, notes and moods came along. Here are 3 starter packs!")
    }
    // After an update: one calm "what's new" card (never on a fresh install).
    val seenVersion = repo.db.str("seen_version")
    // A showcase held back on an earlier launch (a session was running, or Low-energy was on): its "updated from".
    val held = repo.db.str(com.emotionalleaves.gamelibrary.domain.NewFeatures.KEY_SHOWCASE_PENDING)
    // Everything new since [from] (a few updates may have arrived at once).
    suspend fun changesSince(from: String) = withContext(Dispatchers.IO) {
        val log = runCatching { state.context.assets.open("changelog.md").bufferedReader().readText() }.getOrDefault("")
        com.emotionalleaves.gamelibrary.domain.Changelog.since(com.emotionalleaves.gamelibrary.domain.Changelog.parse(log), from)
    }
    if (seenVersion != com.emotionalleaves.gamelibrary.BuildConfig.VERSION_NAME) {
        if (seenVersion.isNotEmpty() || repo.db.bool("imported_v1_seen")) {
            val from = com.emotionalleaves.gamelibrary.domain.NewFeatures.showcaseFrom(seenVersion, com.emotionalleaves.gamelibrary.BuildConfig.VERSION_NAME, held) ?: seenVersion
            val fresh = changesSince(from)
            // ✨ New for you (features you haven't tried, to see and try) takes the changelog's place; it links to it.
            if (showcaseAfterUpdate(state, from, fresh)) { /* the showcase links to the changelog (or waits, with it, for a later launch) */ }
            else if (fresh.isNotEmpty()) state.celebrations += Celebration.WhatsNew(fresh)
            else {
                val notes = runCatching { state.context.assets.open("whatsnew.txt").bufferedReader().readLines() }.getOrDefault(emptyList())
                if (notes.size > 1 && notes[0] == com.emotionalleaves.gamelibrary.BuildConfig.VERSION_NAME)
                    state.celebrations += Celebration.Message("New in ${notes[0]} ✨", notes.drop(1).filter { it.isNotBlank() }.joinToString("\n\n"))
            }
        } else withContext(Dispatchers.IO) { showcaseBaseline(state) }
        repo.db.set("seen_version", com.emotionalleaves.gamelibrary.BuildConfig.VERSION_NAME)
    } else if (held.isNotEmpty()) {
        // seen_version was written when it was held, so only the held flag brings it back now.
        showcaseAfterUpdate(state, held, changesSince(held))
    }
    if (repo.hasAccount) {
        withContext(Dispatchers.IO) { repo.starterPacks() }
        state.reward(withContext(Dispatchers.IO) { repo.welcomeBonus() })
        journeyCatchUp(state)
        syncNow(state)
    }
    if (com.emotionalleaves.gamelibrary.data.AutoBackup.due(repo.db)) withContext(Dispatchers.IO) { com.emotionalleaves.gamelibrary.data.AutoBackup.write(app, repo.db) }
    checkUpdates(state, app)
}

fun resumeWork(state: AppState, app: GameLibraryApp) {
    com.emotionalleaves.gamelibrary.notify.Reminders.back(state.repo.db)
    state.scope.launch {
        if (state.repo.hasAccount) { syncNow(state); journeyCatchUp(state) }   // a season can end while the app sits in the background
        if (ProgressStore.now() - state.repo.db.lng("last_update_check") > 3600) checkUpdates(state, app)
    }
}

private var backgroundChain: kotlinx.coroutines.Job? = null

suspend fun syncNow(state: AppState, force: Boolean = false) {
    val repo = state.repo
    val res = repo.sync(force)
    if (res.ran) {
        state.reward(withContext(Dispatchers.IO) { repo.syncRewards(res) })
        val evolved = withContext(Dispatchers.IO) { repo.evolvedCards() }
        if (evolved.isNotEmpty()) {
            val (g, r) = evolved.maxBy { it.second.ordinal }
            state.celebrations += com.emotionalleaves.gamelibrary.ui.Celebration.Message("Card evolved! ${"★".repeat(r.stars)}",
                "Your ${g.name} card is now ${r.label}${if (evolved.size > 1) ", and ${evolved.size - 1} more grew too" else ""}. Playing makes cards rarer.")
            state.confetti.burst(60)
        }
        val names = repo.gameMap()
        val top = res.gains.filterValues { it >= 5 }.maxByOrNull { it.value }
        if (top != null) {
            val extra = res.gains.count { it.value >= 5 } - 1
            state.toast("Nice, you played ${names[top.key]?.name ?: "a game"}${if (extra > 0) " and $extra more" else ""} since last time.")
        }
    } else if (res.error?.kind == "auth") state.repo.bump()
    // Sorting and details run quietly after the library is on screen.
    com.emotionalleaves.gamelibrary.widget.PickWidget.refresh(state.context)
    com.emotionalleaves.gamelibrary.widget.TodayWidget.refresh(state.context)
    // Game news for the games you care about: its own quick check (each game at most daily; the app is open, so any network).
    state.scope.launch { runCatching { repo.refreshNews() } }
    // One background chain at a time: coming back to the app shouldn't stack another copy on top.
    if (backgroundChain?.isActive == true) return
    backgroundChain = state.scope.launch {
        withContext(Dispatchers.IO) { runCatching { repo.lengths(); repo.refreshFeelHints() } }   // lets "Short" moods use real game lengths
        repo.tagsPass()
        runCatching { repo.refreshCloud(); state.reloadCloud() }
        runCatching { repo.refreshRecs() }
        val (unlocked, achRewards) = runCatching { repo.achievementsPass() }.getOrDefault(emptyList<Triple<com.emotionalleaves.gamelibrary.domain.GameView, Int, Int>>() to null)
        if (unlocked.isNotEmpty()) {
            val n = unlocked.sumOf { it.second }
            val top = unlocked.maxBy { it.second }.first
            state.toast("🏅 $n new achievement${if (n > 1) "s" else ""}" + (if (unlocked.size == 1) " in ${top.name}" else " in ${top.name} and ${unlocked.size - 1} more") + ". +${unlocked.sumOf { it.third }} XP")
        }
        state.reward(achRewards)
        runCatching { repo.friendsLibraryPass() }; runCatching { repo.lengthPass() }; repo.detailsPass(); refreshStore(state)
        runCatching { repo.refreshWishlist() }
    }
}

suspend fun checkUpdates(state: AppState, app: GameLibraryApp) {
    val repo = state.repo
    repo.db.set("last_update_check", ProgressStore.now())
    if (!repo.db.bool("auto_update", true)) return
    val rel = app.updater.check() ?: return
    if (repo.db.bool("update_wifi_only", true) && !app.updater.onWifi()) return
    app.updater.download(rel)
    // Installing restarts the app, so it waits until you leave it (see installWhenAway), or you tap Install.
}

/** Called when the app goes to the background: install a ready update without interrupting you. */
fun installWhenAway(app: GameLibraryApp) {
    val ready = app.updater.state.value as? UpdateState.Ready ?: return
    if (app.repo.db.bool("auto_update", true) && app.updater.canInstall()) app.updater.install(ready.file)
}
