package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import com.emotionalleaves.gamelibrary.data.csv
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.emotionalleaves.gamelibrary.BuildConfig
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.data.Backup
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.SteamClient
import com.emotionalleaves.gamelibrary.data.SteamError
import com.emotionalleaves.gamelibrary.data.SteamParse
import com.emotionalleaves.gamelibrary.data.StoreParse
import com.emotionalleaves.gamelibrary.notify.Notifier
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.THEMES
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.update.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun SwitchRow(title: String, hint: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = TextMain, style = MaterialTheme.typography.titleSmall)
            if (hint.isNotEmpty()) Text(hint, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = Color.White))
    }
}

@Composable
fun SettingsScreen(state: AppState, app: GameLibraryApp) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val upd by app.updater.state.collectAsState()
    val p = LocalPalette.current
    val level by rememberIO(version, 1) { repo.progress.level().level }
    var tick by remember { mutableStateOf(0) }
    fun db() = repo.db.also { tick }
    val ctx = state.context
    val csvDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        state.externalPending = false
        uri ?: return@rememberLauncherForActivityResult
        state.scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(Backup.csv(repo).toByteArray()) } }.isSuccess }
            state.toast(if (ok) "Library saved as a spreadsheet." else "Couldn't save it there. Try another folder.")
        }
    }
    val exportDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        state.externalPending = false
        uri ?: return@rememberLauncherForActivityResult
        state.scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(Backup.export(repo.db).toByteArray()) } }.isSuccess }
            state.toast(if (ok) "Backup saved." else "Couldn't save the backup there. Try another folder.")
        }
    }
    // Restoring is the one big change here, so: ask first, keep a copy of how things were, and offer an undo.
    val importDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        state.externalPending = false
        uri ?: return@rememberLauncherForActivityResult
        state.scope.launch {
            val n = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().readText()
                    if (!Backup.isBackup(text)) null else {
                        val staged = Backup.stageBeforeRestore(ctx, repo.db)
                        val r = runCatching { Backup.import(repo.db, text) }.getOrNull()
                        if (r != null) Backup.commitBeforeRestore(ctx, staged) else staged.delete()
                        r
                    }
                }.getOrNull()
            }
            if (n == null) state.toast("That file isn't a Game Library backup. Nothing changed.")
            else { repo.reload(); tick++; state.toast("Restored $n things from your backup.") { undoRestore(state) { tick++ } } }
        }
    }
    var confirmRestore by remember { mutableStateOf(false) }
    var confirmUndo by remember { mutableStateOf(false) }
    if (confirmRestore) androidx.compose.material3.AlertDialog({ confirmRestore = false }, containerColor = p.surface,
        title = { Text("Restore from a backup?", color = TextMain) },
        text = { Text("What's in the file comes back on top of what's here now. A copy of how things are right now is saved first, so you can undo it.", color = Muted) },
        confirmButton = { androidx.compose.material3.TextButton({ confirmRestore = false; state.launchingExternal(); importDoc.launch(arrayOf("application/json", "text/*", "*/*")) }) { Text("Choose the file", color = p.accent2) } },
        dismissButton = { androidx.compose.material3.TextButton({ confirmRestore = false }) { Text("Not now", color = Muted) } })

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineLarge, color = TextMain)

        // Calm first: the things that make the app quieter, then every notification in one place.
        Glass {
            SectionTitle("🧘 Calm & Today")
            SwitchRow("🧘 $LOW_ENERGY", "Today shows just your pick. The 🧘 on Today flips it too.", db().bool("simple_mode")) { repo.db.set("simple_mode", it); repo.bump(); tick++ }
            SwitchRow("Calm visuals", "Fewer moving effects: smoother on older phones and easier on the battery. Turns on by itself in battery saver.",
                state.calm) { repo.db.set("calm_visuals", it); state.calm = it; tick++ }
            SwitchRow("▶ Play trailers automatically", "Muted, and only on Wi-Fi. Off: a game's trailer waits for you to tap ▶ Trailer on its page.",
                db().bool(TRAILER_AUTOPLAY, true)) { repo.db.set(TRAILER_AUTOPLAY, it); tick++ }
            var cardsOpen by remember { mutableStateOf(false) }
            SoftButton("🧩 Choose Today's cards", Modifier.fillMaxWidth()) { cardsOpen = true }
            if (cardsOpen) TodayCardsDialog(state) { cardsOpen = false }
            SwitchRow("Companion", "A little creature on Today that grows as you level up. Tap it for a pat; long-press to rename it.", !db().bool("pet_hidden")) { repo.db.set("pet_hidden", !it); repo.bump(); tick++ }
        }

        NotificationsCard(state)

        Glass {
            SectionTitle("🎮 Steam account")
            Text("${repo.persona.ifEmpty { "Connected" }} · ${repo.games.value.size} games", color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Sync now", Modifier.weight(1f)) { state.scope.launch { syncNow(state, force = true); state.toast("Synced with Steam.") } }
                SoftButton("Change", Modifier.weight(1f)) { state.push(Screen.Setup) }
            }
        }

        StoreCard(state)

        Glass {
            SectionTitle("🔑 Other prices")
            val ig = remember { com.emotionalleaves.gamelibrary.data.InstantGamingStore(repo.db) }
            SwitchRow("Show Instant Gaming prices", "A second price next to Steam's on your wishlist, price sheets and Sale plan. Instant Gaming sells Steam keys " +
                "you redeem in Steam. Only the game's name is sent, only while those screens are open.", ig.enabled.also { tick }) {
                state.scope.launch { withContext(Dispatchers.IO) { ig.enabled = it }; tick++ }
            }
        }

        Glass {
            SectionTitle("🎨 Theme")
            Text("New colours unlock as you level up. You're level $level." +
                if (state.artTheme == null) " Any game's page can lend the app its colours too (🎨 Theme from this game)." else "", color = Muted, style = MaterialTheme.typography.bodySmall)
            // Light or dark: one choice for every colour theme below.
            Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.emotionalleaves.gamelibrary.ui.Brightness.entries.forEach { b ->
                    Chip("${b.emoji} ${b.label}", state.brightness == b) {
                        if (state.brightness != b) { state.brightness = b; repo.db.set(com.emotionalleaves.gamelibrary.ui.Brightness.SETTING, b.key) }
                    }
                }
            }
            Text(when (state.brightness) {
                com.emotionalleaves.gamelibrary.ui.Brightness.DARK -> "Deep, glowing colours: the classic look."
                com.emotionalleaves.gamelibrary.ui.Brightness.LIGHT -> "Soft, bright pages. Stories, the night sky and mini-games stay dark."
                com.emotionalleaves.gamelibrary.ui.Brightness.BLACK -> "Pure black behind everything: easy on OLED screens and the battery."
                com.emotionalleaves.gamelibrary.ui.Brightness.SYSTEM -> "Light by day, dark at night: follows your phone's dark theme."
            }, color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val month = java.time.LocalDate.now().monthValue
                com.emotionalleaves.gamelibrary.ui.ArtThemeSwatch(state)
                THEMES.filter { it.month == 0 || it.month == month || state.themeName == it.name }.forEach { t ->
                    val open = level >= t.level
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable {
                        if (open) { if (state.themeName != t.name) { state.sfx.play("sparkle", 0.5f); state.confetti.burst(30) }; state.themeName = t.name; repo.db.set("theme", t.name) } else state.toast("${t.name} unlocks at level ${t.level}.")
                    }) {
                        Box(Modifier.size(54.dp).clip(CircleShape).background(Brush.linearGradient(listOf(t.accent, t.accent2)))
                            .border(3.dp, if (state.themeName == t.name) TextMain else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                            if (!open) Text("🔒", fontSize = 20.sp)
                        }
                        Text(t.name, color = if (open) TextMain else Muted, style = MaterialTheme.typography.labelSmall)
                        if (!open) Text("Lv ${t.level}", color = Muted, fontSize = 10.sp)
                        if (t.month != 0) Text("This month only", color = Gold, fontSize = 10.sp)
                    }
                }
            }
        }

        AppIconCard(state)

        Glass {
            SectionTitle("⏱️ Play")
            Text("Default session length", color = TextMain, style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DURATIONS.forEach { m -> Chip("$m min", db().int("session_minutes", DURATION_DEFAULT) == m) { repo.db.set("session_minutes", m); tick++ } }
            }
            SwitchRow("Sound effects", "Spin ticks, chimes and a level-up fanfare.", db().bool("sound", true)) { repo.db.set("sound", it); state.sfx.enabled = it; tick++ }
            SoftButton("✨ Discover features", Modifier.fillMaxWidth()) { openDiscoverFeatures(state) }
            SoftButton("📜 What's new lately", Modifier.fillMaxWidth()) {
                state.scope.launch {
                    val log = withContext(Dispatchers.IO) { runCatching { state.context.assets.open("changelog.md").bufferedReader().readText() }.getOrDefault("") }
                    val all = com.emotionalleaves.gamelibrary.domain.Changelog.parse(log).take(8)
                    if (all.isNotEmpty()) state.celebrations += com.emotionalleaves.gamelibrary.ui.Celebration.WhatsNew(all, lately = true)
                }
            }
            SwitchRow("Friends", "Who's playing now on Today, which friends own a game, and Popular with your friends in Discover. Needs your friends list to be visible on Steam. Turning it off forgets your friends' data.",
                db().bool("show_friends", true)) { on -> repo.db.set("show_friends", on); if (!on) state.scope.launch(kotlinx.coroutines.Dispatchers.IO) { repo.clearFriends() }; repo.bump(); tick++ }
        }

        QuickTileCard(state)

        Glass {
            SectionTitle("⬇️ Updates")
            Text("Game Library ${BuildConfig.VERSION_NAME}", color = Muted)
            SwitchRow("Automatic updates", "New versions download quietly and install when you leave the app.", db().bool("auto_update", true)) { repo.db.set("auto_update", it); tick++ }
            SwitchRow("Only on Wi-Fi", "", db().bool("update_wifi_only", true)) { repo.db.set("update_wifi_only", it); tick++ }
            val label = when (val u = upd) {
                is UpdateState.Downloading -> "Downloading ${u.release.version}… ${u.percent}%"
                is UpdateState.Ready -> "Install ${u.release.version} now"
                is UpdateState.Available -> "Get ${u.release.version}"
                else -> "Check for updates"
            }
            SoftButton(label, Modifier.fillMaxWidth()) {
                state.scope.launch {
                    when (val u = upd) {
                        is UpdateState.Ready -> if (app.updater.canInstall()) app.updater.install(u.file) else ctx.startActivity(app.updater.permissionIntent())
                        is UpdateState.Downloading -> {}
                        else -> {
                            val rel = app.updater.check()
                            if (rel == null) state.toast("You're on the newest version ✨") else { state.toast("Downloading ${rel.version}…"); app.updater.download(rel) }
                        }
                    }
                }
            }
            if (!app.updater.canInstall()) Text("One-time step for silent updates: allow Game Library to install apps ›", color = LocalPalette.current.accent2, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.pressable { ctx.startActivity(app.updater.permissionIntent()) }.padding(vertical = 8.dp))
        }

        Glass {
            SectionTitle("💾 Backup")
            Text("Save your statuses, notes, goals, feelings, moods, XP, trophies and cards to a file (no Steam key inside). " +
                "📸 Memories keep their captions and dates; photos stay on this phone.", color = Muted, style = MaterialTheme.typography.bodySmall)
            SwitchRow("Weekly backup to Downloads", "A copy in Downloads/Game Library, kept up to date once a week. It survives uninstalling.", db().bool("auto_backup", true)) {
                repo.db.set("auto_backup", it); tick++
                if (it) state.scope.launch { if (withContext(Dispatchers.IO) { com.emotionalleaves.gamelibrary.data.AutoBackup.write(ctx, repo.db) }) state.toast("Backed up to Downloads/Game Library.") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Save backup", Modifier.weight(1f)) { state.launchingExternal(); exportDoc.launch("game-library-backup.json") }
                SoftButton("Restore", Modifier.weight(1f)) { confirmRestore = true }
            }
            val canUndo by rememberIO(tick to version, false) { Backup.hasBeforeRestore(ctx) }
            if (canUndo) Text("↩️ Undo the last restore", color = p.accent2, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.pressable { confirmUndo = true }.padding(vertical = 8.dp))
            if (confirmUndo) androidx.compose.material3.AlertDialog({ confirmUndo = false }, containerColor = p.surface,
                title = { Text("Undo the last restore?", color = TextMain) },
                text = { Text("Everything goes back to just before you restored. Play, XP and cards logged since then go too.", color = Muted) },
                confirmButton = { androidx.compose.material3.TextButton({ confirmUndo = false; undoRestore(state) { tick++ } }) { Text("Undo restore", color = p.accent2) } },
                dismissButton = { androidx.compose.material3.TextButton({ confirmUndo = false }) { Text("Keep things as they are", color = Muted) } })
            SoftButton("📊 Export library as a spreadsheet (CSV)", Modifier.fillMaxWidth()) { state.launchingExternal(); csvDoc.launch("game-library.csv") }
        }

        Glass {
            SectionTitle("🛟 Something not working?")
            Text("Copies a short report (no Steam key inside) that you can paste to whoever helps you.", color = Muted, style = MaterialTheme.typography.bodySmall)
            SoftButton("Copy report", Modifier.fillMaxWidth()) {
                val report = buildString {
                    appendLine("Game Library ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}")
                    appendLine("games=${repo.games.value.size} sorted=${repo.games.value.count { it.group != com.emotionalleaves.gamelibrary.domain.Genres.UNSORTED }} xp=${repo.progress.totalXp()} packs=${repo.progress.packsAvailable()}")
                    appendLine("store=${repo.storeConnected} owned=${repo.ownedApps().size} update=${upd::class.simpleName}")
                    appendLine("last_error=${repo.db.str("last_error")}")
                }
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Game Library report", report))
                state.toast("Report copied.")
            }
        }

        Glass {
            SectionTitle("🔒 Privacy")
            Text("Everything stays on this phone. Your Steam key only goes to Steam, and the store sign-in only to the Steam store. Mood check-ins never leave the app.",
                color = Muted, style = MaterialTheme.typography.bodySmall)
            SwitchRow("Game lengths", "Asks SteamSpy (a public stats site) how long your games and suggested games usually take, by game id only. Off: no lengths, Short & sweet or Near the finish.",
                db().bool("game_lengths", true)) { repo.db.set("game_lengths", it); tick++ }
        }
        Spacer(Modifier.height(20.dp))
    }
}

/** Back to just before the last restore (the copy saved when it started). */
internal fun undoRestore(state: AppState, after: () -> Unit = {}) {
    state.scope.launch {
        val ok = withContext(Dispatchers.IO) { runCatching { Backup.undoRestore(state.context, state.repo.db) }.getOrDefault(false) }
        if (ok) { state.repo.reload(); after(); state.toast("Undone. Everything is as it was before the restore.") }
        else state.toast("There's no restore to undo.")
    }
}

// ------------------------------------------------------------------ notifications, all in one place
/**
 * Every notification switch in one card. Discover and Sale plan keep their own in-place toggles; they write the same
 * settings. Whatever is on, at most one nudge comes a day (see Reminders.sentToday).
 */
@Composable
private fun NotificationsCard(state: AppState) {
    val repo = state.repo
    val ctx = state.context
    var tick by remember { mutableStateOf(0) }
    val version by repo.version.collectAsState()
    fun db() = repo.db.also { tick; version }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun ask() { if (android.os.Build.VERSION.SDK_INT >= 33) notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
    val store = remember { com.emotionalleaves.gamelibrary.data.SaleStore(repo.db) }
    Glass {
        SectionTitle("🔔 Notifications")
        Text("Each one is optional. Even with several on, at most one gentle nudge comes a day: the one that matters most.",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        val on = db().bool("invite_on")
        SwitchRow("Daily invitation", "A gentle nudge, once a day, at a time you choose.", on) { v ->
            repo.db.set("invite_on", v)
            if (v) {
                ask()
                repo.db.set("invite_since", com.emotionalleaves.gamelibrary.data.ProgressStore.now())
                Notifier.scheduleInvite(ctx, repo.db.int("invite_hour", 19), repo.db.int("invite_minute", 0))
            } else Notifier.cancelInvite(ctx)
            tick++
        }
        val careOn = db().bool(com.emotionalleaves.gamelibrary.notify.PlaySessions.CARE_ON, true)
        SwitchRow("🌿 Gentle check-ins while playing", "When your planned time ends, one soft \"finish your moment, then stretch?\". Only one more if you're still going long after.", careOn) { v ->
            repo.db.set(com.emotionalleaves.gamelibrary.notify.PlaySessions.CARE_ON, v)   // cached: the switch shows it at once
            state.scope.launch(Dispatchers.IO) { com.emotionalleaves.gamelibrary.notify.PlaySessions.setCare(ctx, repo, v) }
            tick++
        }
        // A time that suits you: an hour before you usually start playing (from your sessions).
        val usual by rememberIO(Unit, null as Int?) {
            repo.db.query("SELECT started_at FROM sessions ORDER BY started_at DESC LIMIT 60") { it.getLong(0) }
                .map { java.time.Instant.ofEpochSecond(it).atZone(java.time.ZoneId.systemDefault()).hour }
                .takeIf { it.size >= 5 }?.groupingBy { it }?.eachCount()?.maxByOrNull { it.value }?.key
        }
        if (on) usual?.let { u -> val h = (u - 1 + 24) % 24
            if (db().int("invite_hour", 19) != h) Text("⏰ You usually play around ${if (u % 12 == 0) 12 else u % 12} ${if (u < 12) "am" else "pm"}. Nudge at ${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "am" else "pm"}?",
                color = LocalPalette.current.accent2, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.pressable { repo.db.set("invite_hour", h); repo.db.set("invite_minute", 0); Notifier.scheduleInvite(ctx, h, 0); tick++; state.toast("Done: your nudge comes an hour before you usually play.") }.padding(vertical = 8.dp))
        }
        if (on) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(12, 17, 19, 21).forEach { h ->
                Chip(if (h < 12) "$h am" else if (h == 12) "12 pm" else "${h - 12} pm", db().int("invite_hour", 19) == h) {
                    repo.db.set("invite_hour", h); repo.db.set("invite_minute", 0); Notifier.scheduleInvite(ctx, h, 0); tick++
                }
            }
        }
        RemindToggle(state)
        SwitchRow("Wishlist sale alerts", "When something on your wishlist goes on sale or a game is free to keep, told together in one note. Also in Games you might like.",
            db().bool("sale_alerts")) { v ->
            repo.db.set("sale_alerts", v)   // before scheduling, so the first check sees it
            com.emotionalleaves.gamelibrary.notify.SaleWorker.schedule(ctx, v)
            if (v) ask()
            tick++
        }
        SwitchRow("Sale-season heads-up", "One note the morning a big Steam sale starts, if your Sale plan shortlist has something on it. On that day it's the only nudge.",
            store.notifyOn.also { tick; version }) { v ->
            state.scope.launch { withContext(Dispatchers.IO) { store.notifyOn = v; com.emotionalleaves.gamelibrary.notify.SaleSeasonAlerts.schedule(ctx, repo) }; tick++ }
            if (v) ask()
        }
    }
}

// ------------------------------------------------------------------ owned DLC via the Steam store
@Composable
private fun StoreCard(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val connected = remember(version) { repo.storeConnected }
    val dlc by rememberIO(version, 0) { repo.ownedDlcCount() }
    Glass(glow = if (connected) Green else null) {
        SectionTitle("🧩 DLC you own") { if (connected) Text("✓ Connected", color = Green, style = MaterialTheme.typography.labelLarge) }
        if (connected) {
            Text("$dlc owned DLC found across your games. They show on each game page and in your binder.", color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Refresh", Modifier.weight(1f)) { state.scope.launch { refreshStore(state, toast = true) } }
                SoftButton("Disconnect", Modifier.weight(1f)) {
                    CookieManager.getInstance().removeAllCookies(null); CookieManager.getInstance().flush()
                    repo.disconnectStore(); repo.bump(); state.toast("Disconnected. The store sign-in was removed from this phone.")
                }
            }
        } else {
            Text("Steam's API doesn't say which DLC you own. Sign in to the Steam store once (inside this app) and Game Library can read your owned DLC. " +
                "Your password goes only to Steam; the app keeps just the sign-in cookie on this phone.", color = Muted, style = MaterialTheme.typography.bodySmall)
            PrimaryButton("Connect Steam store", Modifier.fillMaxWidth()) { state.push(Screen.StoreLogin) }
        }
    }
}

private fun storeCookie(): String? = CookieManager.getInstance().getCookie("https://store.steampowered.com")

/** Re-reads owned apps with the saved store sign-in (quietly, at most once a day unless asked). */
suspend fun refreshStore(state: AppState, toast: Boolean = false) {
    val repo = state.repo
    if (!repo.storeConnected) return
    if (!toast && com.emotionalleaves.gamelibrary.data.ProgressStore.now() - repo.db.lng("store_owned_at") < 86400) return
    val cookie = storeCookie()
    if (!StoreParse.cookieOk(cookie)) { if (toast) state.toast("The store sign-in expired. Connect again in Settings."); return }
    try {
        val before = withContext(Dispatchers.IO) { repo.ownedDlcCount() }
        val n = withContext(Dispatchers.IO) { repo.refreshStoreOwned(cookie!!) }
        if (n > before && before > 0) withContext(Dispatchers.IO) { repo.progress.grantPacks(1, "dlc:${com.emotionalleaves.gamelibrary.data.ProgressStore.now() / 86400}") }
        repo.bump()
        if (toast) state.toast("Found $n owned DLC.")
        repo.fillOwnedDlcNames()
    } catch (e: SteamError) {
        if (e.kind == "auth") { repo.disconnectStore(); repo.bump() }
        if (toast) state.toast(if (e.kind == "auth") "The store sign-in expired. Connect again." else "Couldn't reach the Steam store right now.")
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StoreLoginScreen(state: AppState) {
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, "Sign in to the Steam store")
        Text("Sign in like you normally would (Steam Guard works). The page closes by itself when it's done.", color = Muted,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        Box(Modifier.weight(1f).fillMaxWidth().imePadding()) {
            AndroidView(factory = { c ->
                CookieManager.getInstance().setAcceptCookie(true)
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) {
                            val ck = storeCookie()
                            if (!done && StoreParse.cookieOk(ck) && url.startsWith("https://store.steampowered.com")) {
                                done = true; busy = true
                                CookieManager.getInstance().flush()
                                state.scope.launch {
                                    try {
                                        val n = withContext(Dispatchers.IO) { state.repo.refreshStoreOwned(ck!!) }
                                        withContext(Dispatchers.IO) { state.repo.progress.grantPacks(1, "store_connect") }
                                        state.repo.bump()
                                        state.goldToast = "Connected! Found $n owned DLC · +1 🃏 pack"
                                        state.confetti.burst(60); state.sfx.play("chime")
                                        state.pop()
                                        state.repo.fillOwnedDlcNames()
                                    } catch (e: SteamError) {
                                        done = false; busy = false
                                        state.toast("Signed in, but the store didn't answer yet. Try again in a moment.")
                                    }
                                }
                            }
                        }
                    }
                    loadUrl("https://store.steampowered.com/login/?redir=account%2F")
                }
            }, modifier = Modifier.fillMaxSize())
            if (busy) Box(Modifier.fillMaxSize().background(LocalPalette.current.bg.copy(alpha = 0.67f)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(color = Gold); Text("Reading your DLC…", color = TextMain) }
            }
        }
    }
}

// ------------------------------------------------------------------ first-run setup
private const val KEY_STEPS = "1. Tap “Get my key” and sign in to Steam.\n2. Domain name: type anything, for example localhost.\n" +
    "3. Tick the agreement and tap Register.\n4. Long-press the Key, copy it, and paste it below."
private const val PROFILE_STEPS = "In the Steam app: tap your picture → your profile → ⋯ or Share → Copy link.\nOr type your custom profile name."

@Composable
fun SetupScreen(state: AppState, app: GameLibraryApp) {
    val repo = state.repo
    val editing = repo.hasAccount
    var key by remember { mutableStateOf(if (editing) repo.db.str("steam_key") else "") }
    var profile by remember { mutableStateOf(repo.db.str("profile_input")) }
    var msg by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val p = LocalPalette.current
    val fieldColors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedContainerColor = p.card,
        unfocusedContainerColor = p.card, focusedBorderColor = p.accent, unfocusedBorderColor = p.line)

    fun go() {
        msg = ""; privacy = false
        val k = key.trim(); val pr = profile.trim()
        if (k.isEmpty() || pr.isEmpty()) { msg = "Both boxes are needed. Take your time."; return }
        busy = true
        state.scope.launch {
            val client = SteamClient(k)
            try {
                val (steamid, raw, summary) = withContext(Dispatchers.IO) {
                    val id = client.resolve(pr)
                    Triple(id, client.ownedRaw(id), client.summary(id))
                }
                if (SteamParse.ownedHidden(raw)) { privacy = true; busy = false; return@launch }
                withContext(Dispatchers.IO) {
                    repo.db.set("steam_key", k); repo.steam.apiKey = k
                    if (repo.steamid.isNotEmpty() && repo.steamid != steamid) repo.clearFriends()
                    repo.db.set("steamid", steamid); repo.db.set("profile_input", pr)
                    repo.db.set("persona", summary?.first ?: ""); repo.db.set("avatar", summary?.second ?: "")
                    repo.storeOwned(raw)
                }
                repo.reload()
                state.go(0)
                state.toast("Found ${repo.games.value.size} games. Sorting them onto shelves now.")
                withContext(Dispatchers.IO) { repo.starterPacks() }
                state.reward(withContext(Dispatchers.IO) { repo.welcomeBonus() })
                state.scope.launch { repo.tagsPass(); repo.detailsPass() }
            } catch (e: SteamError) {
                msg = when (e.kind) {
                    "auth" -> "Steam didn't accept that key. Check it's copied fully."
                    "offline" -> "Couldn't reach Steam. Check your connection and try again."
                    "notfound" -> "Couldn't find that profile. Try pasting the full profile link."
                    else -> e.message ?: "Something went wrong. Try again."
                }
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).imePadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (editing) ScreenBar(state, "🎮 Steam account")
        else {
            Text("🎮", fontSize = 56.sp)
            Text("Let's find your games", style = MaterialTheme.typography.headlineLarge, color = TextMain)
        }
        Text("Two things from Steam, once. They stay on this phone and only ever go to Steam.", color = Muted)
        Glass {
            SectionTitle("1 · Your Steam API key")
            Text(KEY_STEPS, color = Muted, style = MaterialTheme.typography.bodySmall)
            SoftButton("Get my key", Modifier.fillMaxWidth(), Icons.Rounded.OpenInNew) { state.openUrl("https://steamcommunity.com/dev/apikey") }
            OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("Steam Web API key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                shape = RoundedCornerShape(14.dp), colors = fieldColors)
        }
        Glass {
            SectionTitle("2 · Your Steam profile")
            Text(PROFILE_STEPS, color = Muted, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(profile, { profile = it }, Modifier.fillMaxWidth(), label = { Text("Profile link or custom name") }, singleLine = true,
                shape = RoundedCornerShape(14.dp), colors = fieldColors)
        }
        if (privacy) Glass(glow = Gold) { SectionTitle("One quick setting"); Text(PRIVACY_STEPS, color = Muted) }
        if (msg.isNotEmpty()) Text(msg, color = Gold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(if (busy) "Looking…" else "Continue", Modifier.weight(1f), enabled = !busy) { go() }
            if (busy) CircularProgressIndicator(Modifier.size(28.dp), color = p.accent2)
        }
    }
}


@Composable
private fun TodayCardsDialog(state: AppState, onDismiss: () -> Unit) {
    val repo = state.repo
    val p = LocalPalette.current
    var hidden by remember { mutableStateOf(repo.db.strList("today_hidden").toSet()) }
    androidx.compose.material3.AlertDialog(onDismiss, containerColor = p.surface,
        title = { Text("Today's cards", color = TextMain) },
        text = {
            Column(Modifier.sizeIn(maxHeight = 460.dp).verticalScroll(rememberScrollState())) {
                Text("Turn off anything you don't want to see. Your pick for today always stays. Tip: long-press a card on Today to hide it.", color = Muted, style = MaterialTheme.typography.bodySmall)
                TODAY_CARDS.forEach { (label, keys) ->
                    val on = keys.none { it in hidden }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).pressable {
                        hidden = if (on) hidden + keys else hidden - keys.toSet()
                        repo.db.setStrs("today_hidden", hidden.toList()); repo.bump()
                    }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = TextMain, modifier = Modifier.weight(1f))
                        Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = Color.White))
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onDismiss) { Text("Done", color = p.accent2) } })
}
