package com.emotionalleaves.gamelibrary.ui

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.data.Rewards
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.domain.Gamify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Screens you can push on top of the tabs. */
sealed interface Screen {
    data class Game(val appid: Int) : Screen
    data class Group(val root: String?, val group: String?) : Screen
    /** [minutes]: a length to start with (e.g. from your Play plan); null = your usual session length. [go]: start the session at once (a widget's ▶ Play). */
    data class Play(val mood: String?, val appid: Int?, val minutes: Int? = null, val go: Boolean = false) : Screen
    data object Packs : Screen
    data object Binder : Screen
    data object Setup : Screen
    data object World : Screen
    data object StoreLogin : Screen
    data object Wrapped : Screen
    data object Triage : Screen
    data object Discover : Screen
    data object EasyWins : Screen
    data object Duel : Screen
    data class DuelFriend(val steamid: String, val name: String) : Screen
    data object Advent : Screen
    data object Journal : Screen
    data object Friends : Screen
    data object Dna : Screen
    data object Showdown : Screen
    data object Explore : Screen
    data object Sky : Screen
    data object Week : Screen
    data object StarCatch : Screen
    data object Room : Screen
    data object TrophyRoom : Screen
    data object Journey : Screen
    data object Plan : Screen
    data object SalePlan : Screen
    /** 📡 Your wishlist ranked by how good each price is right now. */
    data object DealRadar : Screen
    data object News : Screen
    data object Insights : Screen
    /** 🌤️ What lifts you: how play tends to leave you feeling, from your own check-ins. */
    data object Feel : Screen
    /** 🎯 Every game's goals. */
    data object Goals : Screen
    /** 📸 Every memory, by month ([appid]: start filtered to one game). */
    data class Memories(val appid: Int? = null) : Screen
    /** 📸 A memory full screen, swiping through [appid]'s memories (null: all of them), starting at [id]. */
    data class MemoryView(val appid: Int?, val id: Long) : Screen
    /** 🪪 Your gamer card and profile. */
    data object GamerCard : Screen
    /** ✨ Smart collections: yours and the ready-made ones. */
    data object SmartCollections : Screen
    /** One ✨ smart collection's games. */
    data class SmartCollection(val id: String) : Screen
    /** The ✨ rule editor ([id] null: a new smart collection). */
    data class SmartEdit(val id: String?) : Screen
    /** 🔎 Search everything, starting with [query] typed in. */
    data class Search(val query: String = "") : Screen
    /** 💬 Ask for one game in your own words, starting with [query] asked (blank: the empty page). */
    data class Ask(val query: String = "") : Screen
}

/** Something to celebrate, shown one after another. */
sealed interface Celebration {
    data class LevelUp(val level: Gamify.Level, val unlockedThemes: List<String>, val packs: Int, val unlockedSkins: List<String> = emptyList()) : Celebration
    data class Badge(val badge: Gamify.Badge) : Celebration
    /** [undo]: a quiet second button under "Nice!" (its label, and what it does), for a celebration that can be taken back. */
    data class Message(val title: String, val text: String, val undo: Pair<String, () -> Unit>? = null) : Celebration
    data class WhatsNew(val entries: List<com.emotionalleaves.gamelibrary.domain.Changelog.Entry>, val lately: Boolean = false) : Celebration
    /**
     * ✨ New for you: a full-screen card per feature ([ids], from NewFeatures). [replay]: opened from Discover features
     * (starts on the list of everything, ✓ for what you've tried). [changes]: the release notes behind "See everything that changed".
     */
    data class Showcase(val ids: List<String>, val replay: Boolean = false,
                        val changes: List<com.emotionalleaves.gamelibrary.domain.Changelog.Entry> = emptyList()) : Celebration
    /**
     * [found]: it just found its [form]. [grew] false: only that (a companion that was already grown before forms existed).
     */
    data class PetGrew(val name: String, val hue: Float, val stage: Int, val level: Int, val form: String = "classic", val found: Boolean = false,
                       val grew: Boolean = true) : Celebration
}

class Sfx(context: Context, scope: CoroutineScope? = null) {
    private val pool = SoundPool.Builder().setMaxStreams(6)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val ids = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private fun loadAll(context: Context) {
        listOf("tick" to R.raw.sfx_tick, "chime" to R.raw.sfx_chime, "claim" to R.raw.sfx_claim, "levelup" to R.raw.sfx_levelup,
            "flip" to R.raw.sfx_flip, "burst" to R.raw.sfx_burst, "legendary" to R.raw.sfx_legendary, "sparkle" to R.raw.sfx_sparkle,
        ).forEach { (name, res) -> ids[name] = pool.load(context, res, 1) }
    }
    init {
        // Opening the eight sound files used to happen on the main thread before the first frame; a sound asked for in
        // the first moment just doesn't play (as it didn't before, while SoundPool was still decoding it).
        if (scope != null) scope.launch(Dispatchers.IO) { runCatching { loadAll(context) } } else loadAll(context)
    }
    var enabled = true
    fun play(name: String, volume: Float = 0.6f) { if (enabled) ids[name]?.let { pool.play(it, volume, volume, 1, 0, 1f) } }
}

class AppState(val context: Context, val repo: Repo, val scope: CoroutineScope) {
    var tab by mutableStateOf(0)
    val stack = mutableStateListOf<Screen>()
    val celebrations = mutableStateListOf<Celebration>()
    var toast by mutableStateOf<Pair<String, (() -> Unit)?>?>(null)
    var goldToast by mutableStateOf<String?>(null)
    val confetti = ConfettiState()
    val sfx = Sfx(context, scope).also { it.enabled = repo.db.bool("sound", true) }
    var ignoredInvites by mutableStateOf(0)
    var lastPick: Set<Int> = emptySet()
    /** Cloud mode: "" (all games), "gfn", "boost" or "any". Filters the library, the wheel and today's pick. */
    var cloudMode by mutableStateOf(repo.db.str("cloud_mode"))
    /** Calm visuals: on when chosen in Settings, or automatically in battery saver / on low-memory phones. */
    var calm by mutableStateOf(repo.db.bool("calm_visuals") || runCatching {
        context.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode ||
            context.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice
    }.getOrDefault(false))
    // The cloud lists hold thousands of games: parsed off the main thread just after launch (they used to be parsed
    // before the first frame). Until then they're empty, which only matters with a cloud filter on (see cloudLoaded).
    var gfn by mutableStateOf<Map<Int, Long>>(emptyMap())
    var boost by mutableStateOf<Set<Int>>(emptySet())
    /** False for the first moment after launch, while the cloud lists are still being read. */
    var cloudLoaded by mutableStateOf(false)
        private set
    private var cloudGen = 0
    init {
        val gen = cloudGen
        scope.launch {
            val (g, b) = withContext(Dispatchers.IO) { repo.gfnIds() to repo.boosteroidIds() }
            // A refresh that finished first already put newer lists in place: keep those.
            if (cloudGen == gen) { gfn = g; boost = b; cloudLoaded = true }
        }
    }
    fun cloudOk(appid: Int) = repo.cloudOk(appid, cloudMode, gfn, boost)
    fun cloudFilter(games: List<com.emotionalleaves.gamelibrary.domain.GameView>) = if (cloudMode.isEmpty()) games else games.filter { cloudOk(it.appid) }
    /** The filter changes at once; saving it happens off the main thread. */
    fun setCloud(mode: String) { cloudMode = mode; scope.launch(Dispatchers.IO) { repo.db.set("cloud_mode", mode); repo.bump() } }
    /** "How are you playing?": "" (at the desk: everything), "sofa", "phone" or "together". Filters Today's pick and the library. */
    var playSetup by mutableStateOf(com.emotionalleaves.gamelibrary.domain.Setup.mode(repo.db.str("play_setup")).key)
    /** The games that suit the chosen setup, best first (no setup: the same list). */
    fun setupFilter(games: List<com.emotionalleaves.gamelibrary.domain.GameView>) = com.emotionalleaves.gamelibrary.domain.Setup.filter(games, playSetup)
    /** Changes at once, remembered off the main thread. */
    fun setSetup(key: String) { playSetup = key; scope.launch(Dispatchers.IO) { repo.db.set("play_setup", key) } }
    /** Re-reads the cloud lists after a refresh (parsed off the main thread: they're big). */
    suspend fun reloadCloud() {
        cloudGen++
        val (g, b) = withContext(Dispatchers.IO) { repo.gfnIds() to repo.boosteroidIds() }
        gfn = g; boost = b; cloudLoaded = true
    }
    /**
     * One of the app's own outside screens (photo picker, share sheet, voice typing, a file picker) is about to cover
     * it: that isn't leaving the app, so a ready update mustn't install then (it would close the app mid-pick, see
     * installWhenAway). Cleared when its result comes back and whenever the app is back on screen.
     */
    @Volatile var externalPending = false
    /** Call just before launching one of those outside screens (see [externalPending]). */
    fun launchingExternal() { externalPending = true }
    /** The game whose long-press menu is open (shown above everything). */
    var quickGame by mutableStateOf<com.emotionalleaves.gamelibrary.domain.GameView?>(null)
    var cardSkin by mutableStateOf(repo.db.str("card_back", "classic").ifEmpty { "classic" })
    var themeName by mutableStateOf(repo.db.str("theme", "Nebula").ifEmpty { "Nebula" })
    /** Dark, light, black (AMOLED) or like the phone: applies to every theme. */
    var brightness by mutableStateOf(Brightness.of(repo.db.str(Brightness.SETTING)))

    /** Your "Theme from a game" palette, read with the theme name at start-up so there's no flash of the default. */
    var artTheme by mutableStateOf(ArtTheme.load(repo.db))

    val palette get() = THEMES.firstOrNull { it.name == themeName }
        ?: artTheme?.takeIf { it.name == themeName }?.let { ArtTheme.palette(it) } ?: THEMES[0]

    /** Which new features you've opened (every push below tells it). */
    val discovery = Discovery(repo.db, scope)

    fun push(s: Screen) = push(s, null)
    /** [origin]: the cover that opened it (see [openGame]); every push goes through here, so the flights stay in step. */
    internal fun push(s: Screen, origin: CoverOrigin?) {
        if (stack.lastOrNull() == s) return
        discovery.visited(s)
        CoverFlight.entering(stack.size + 1, origin)
        stack += s
    }
    // The page being left keeps its entry (its hero flies back to the cover); anything deeper is forgotten.
    fun pop(): Boolean = if (stack.isNotEmpty()) { CoverFlight.trimAbove(stack.size); stack.removeAt(stack.lastIndex); true } else false
    /** Back to the tabs (on [tab]), nothing on top. No flight: none of the covers were tapped to get here. */
    fun go(tab: Int) { stack.clear(); CoverFlight.trimAbove(0); this.tab = tab }

    fun toast(msg: String, undo: (() -> Unit)? = null) { toast = msg to undo }

    /** Celebrate in order of size: level-up, then trophies, then a small XP pop. */
    fun reward(r: Rewards?) {
        if (r == null || r.isEmpty) return
        scope.launch {
            val news = withContext(Dispatchers.IO) { repo.takeTargetNews() } ?: return@launch
            celebrations += Celebration.Message("🎯 Target hit!", "You earned ${news.first} in ${news.second}. +${com.emotionalleaves.gamelibrary.data.TARGET_XP} XP and a card pack.")
            sfx.play("legendary", 0.6f); confetti.burst(100)
        }
        if (r.leveledUp) {
            val unlocked = THEMES.filter { it.month == 0 && r.levelBefore < it.level && it.level <= r.levelAfter }.map { it.name }
            val skins = com.emotionalleaves.gamelibrary.ui.screens.CARD_SKINS.filter { r.levelBefore < it.level && it.level <= r.levelAfter }.map { it.name }
            celebrations += Celebration.LevelUp(repo.progress.level(), unlocked, r.packs, skins)
            sfx.play("levelup"); confetti.burst(90)
            val P = com.emotionalleaves.gamelibrary.domain.Pet
            if (P.stage(r.levelBefore) < P.stage(r.levelAfter) && !repo.db.bool("pet_hidden") && repo.db.str("pet_name").isNotEmpty()) {
                // Reaching a Fluff is when it finds its form; this celebration announces it, so Today needn't.
                val stageAfter = P.stage(r.levelAfter)
                val hadForm = repo.db.str("pet_form").isNotEmpty()
                val form = repo.petForm(stageAfter, announce = false)
                val pending = repo.takePetFormNews()
                celebrations += Celebration.PetGrew(repo.db.str("pet_name"), P.HUES[repo.db.int("pet_hue", 0).coerceIn(0, P.HUES.lastIndex)], stageAfter, r.levelAfter,
                    form, found = (!hadForm && repo.db.str("pet_form").isNotEmpty()) || pending)
            }
        }
        r.badges.forEach { celebrations += Celebration.Badge(it) }
        if (!r.leveledUp && r.badges.isNotEmpty()) { sfx.play("chime"); confetti.burst(50) }
        val bits = buildList {
            if (r.note.isNotEmpty()) add(r.note)
            if (r.xp > 0) add("+${r.xp} XP")
            if (r.packs > 0) add("+${r.packs} 🃏 pack${if (r.packs > 1) "s" else ""}")
            if (r.quests.isNotEmpty()) add("Quest: ${r.quests.first().title}")
            if (r.questReady) add("🎁 Quest ready to claim on Today")
        }
        if (bits.isNotEmpty()) { goldToast = bits.joinToString("  ·  "); if (!r.leveledUp && r.badges.isEmpty()) sfx.play(if (r.quests.isNotEmpty()) "claim" else "chime", 0.45f) }
        repo.bump()
    }

    /** Run a reward-producing action off the main thread, then celebrate. */
    fun record(kind: String, appid: Int? = null, ref: String? = null, meta: Map<String, Int> = emptyMap(), label: String = "", bonus: Pair<String, Int>? = null) {
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                val gm = repo.gameMap()
                // Each check reads this week's activity once (it used to read it twice, for the day and the week).
                val ready = repo.progress.readyQuestRefs(gm)
                val res = repo.progress.record(gm, kind, appid, ref, meta, label)
                res.questReady = (repo.progress.readyQuestRefs(gm) - ready).isNotEmpty()
                if (bonus != null) { res.xp += bonus.second; res.note = bonus.first }
                res
            }
            reward(r)
        }
    }

    fun openUrl(url: String): Boolean = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    }.getOrDefault(false)

    /** Opens the game in Steam if the Steam app handles it, else the store page. */
    fun launchGame(appid: Int) {
        if (!openUrl(SteamUrls.run(appid))) {
            openUrl(SteamUrls.store(appid))
            toast("Opened the store page (the Steam app couldn't start it here).")
        }
    }
}
