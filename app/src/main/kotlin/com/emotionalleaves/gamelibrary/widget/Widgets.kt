package com.emotionalleaves.gamelibrary.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import coil3.transform.Transformation
import com.emotionalleaves.gamelibrary.EXTRA_OPEN
import com.emotionalleaves.gamelibrary.GameLibraryApp
import com.emotionalleaves.gamelibrary.MainActivity
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.data.SteamUrls
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** With [EXTRA_PLAY_APPID]: start the session straight away (a widget's ▶ Play), instead of showing the pick first. */
const val EXTRA_PLAY_START = "play_start"

/**
 * All the home-screen widgets, kept fresh from one place. [refreshAll] is called whenever the app's data changes (every
 * repo bump, see [install]) and by the session, the widgets' own buttons and the app's start-up. Bursts are
 * debounced into one update; while the app itself is on screen the update waits until you leave (nobody can see the
 * home screen then), so a busy session in the app costs the widgets nothing. No widget polls.
 *
 * A widget whose Glance session is still running (it was just updated or tapped) doesn't run provideGlance again on
 * an update: those reload from [tick] instead (see [rememberWidgetData]).
 */
object Widgets {
    /** How long a burst of changes has to settle before the widgets update. */
    const val DEBOUNCE_MS = 1500L

    private val _tick = MutableStateFlow(0)
    /** Goes up on every refresh: running widget sessions reload their data when it moves. */
    val tick: StateFlow<Int> = _tick.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pending: Job? = null
    private var pendingNow = false
    /** A refresh was held back while the app was on screen. */
    @Volatile private var dirty = false

    /** Every widget, for [updateNow]. */
    private fun all(): List<GlanceAppWidget> = listOf(PickWidget(), TodayWidget(), NextStepWidget(), SessionWidget(), BingoWidget(), PetWidget())

    /**
     * Refreshes every placed widget soon (after [DEBOUNCE_MS] of quiet), or held until the app is left if it's on
     * screen. [now]: at once and even with the app open (a widget's own button, or the app just being left).
     * Safe from any thread; never throws.
     */
    fun refreshAll(ctx: Context, now: Boolean = false) {
        val app = ctx.applicationContext ?: ctx
        synchronized(this) {
            // A waiting "now" stays "now": a later ordinary change can't push it back or hold it.
            val urgent = now || (pendingNow && pending?.isActive == true)
            pending?.cancel()
            pendingNow = urgent
            pending = scope.launch {
                if (!urgent) {
                    delay(DEBOUNCE_MS)
                    if (appOnScreen()) { dirty = true; return@launch }
                }
                dirty = false
                updateNow(app)
            }
        }
    }

    /** Updates every placed widget right now (from a coroutine). */
    suspend fun updateNow(ctx: Context) {
        _tick.value++
        for (w in all()) runCatching { w.updateAll(ctx) }
    }

    /** A change was held back while the app was on screen, or one is still on its way. */
    private fun hasWaiting(): Boolean = synchronized(this) { dirty || pending?.isActive == true }

    private fun appOnScreen(): Boolean =
        runCatching { ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }.getOrDefault(false)

    /**
     * Called once from [GameLibraryApp.onCreate] (main thread): every repo bump refreshes the widgets (debounced), and
     * leaving the app refreshes them at once if a change was held back (or is still waiting), so the home screen is up
     * to date the moment you see it. Nothing changed: nothing to redraw.
     */
    fun install(app: GameLibraryApp) {
        runCatching {
            ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, e ->
                if (e == Lifecycle.Event.ON_STOP && hasWaiting()) refreshAll(app, now = true)
            })
        }
        scope.launch { runCatching { app.repo.version.drop(1).collect { refreshAll(app) } } }
    }

    // ------------------------------------------------------------------ shared pieces

    /** Opens the app (on top of where it was). */
    fun open(ctx: Context): Intent = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    /** Opens the app at [where] (a shortcut name, see MainActivity). */
    fun deepLink(ctx: Context, where: String): Intent = open(ctx).putExtra(EXTRA_OPEN, where)

    /** ▶ Play [appid]: straight into the session (for [minutes] if given, e.g. today's plan; else your usual length). */
    fun play(ctx: Context, appid: Int, minutes: Int? = null): Intent = open(ctx).putExtra(EXTRA_PLAY_APPID, appid).putExtra(EXTRA_PLAY_START, true)
        .apply { if (minutes != null && minutes > 0) putExtra(com.emotionalleaves.gamelibrary.notify.EXTRA_PLAY_MINUTES, minutes) }

    /** The widget's own background: marked as such for the launcher, with Android 12+'s system corner radius. */
    fun GlanceModifier.widgetFrame(): GlanceModifier = appWidgetBackground().cornerRadius(R.dimen.widget_radius)

    val ON_ART = Color.White
    /** Quieter text on art (under the scrim). */
    val ON_ART_SOFT = Color(0xD9FFFFFF)
    /** The dark stage behind the art (and in its place when a game has none), like the app's Today stage. */
    val STAGE = Color(0xFF0D0A22)
    /** The ink on the bright Play pill. */
    val PILL_INK = Color(0xFF1E1636)
    /** The "next step" accent on art: a light lavender that reads on the scrim. */
    val ON_ART_ACCENT = Color(0xFFD8CCFF)
}

/**
 * Data that reloads while the widget's session is alive, whenever [Widgets.tick] moves ([first] is what
 * provideGlance already read). Reads happen in [load], off the main thread.
 */
@Composable
internal fun <T> rememberWidgetData(first: T, load: suspend () -> T): T {
    val t0 = androidx.compose.runtime.remember { Widgets.tick.value }
    val t by Widgets.tick.collectAsState()
    val v by produceState(first, t) { if (t != t0) value = withContext(Dispatchers.IO) { load() } }
    return v
}

/**
 * Game art for widgets, always a small software bitmap: the game's wide library art (no logo on it), cropped to 4:3
 * and at most 600×450 (so a widget's RemoteViews stay well under a megabyte), falling back to the store header.
 * Coil keeps it in its memory and disk caches. Null (never a crash) when there's no art or no network.
 */
object WidgetArt {
    private object Crop : Transformation() {
        override val cacheKey = "widget-crop-${WidgetArtCrop.W}x${WidgetArtCrop.H}"
        override suspend fun transform(input: Bitmap, size: coil3.size.Size): Bitmap {
            val r = WidgetArtCrop.centre(input.width, input.height)
            val (w, h) = WidgetArtCrop.outSize(r[2] - r[0], r[3] - r[1])
            // Opaque art: RGB_565 halves the bytes that travel to the launcher.
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
            Canvas(out).drawBitmap(input, Rect(r[0], r[1], r[2], r[3]), Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
            return out
        }
    }

    private fun request(ctx: Context, url: String) = ImageRequest.Builder(ctx).data(url).allowHardware(false)
        // Decoded only big enough to fill 600×450 (the hero art is 1920 wide), then cropped by [Crop].
        .size(WidgetArtCrop.W, WidgetArtCrop.H).scale(Scale.FILL).precision(Precision.INEXACT)
        .transformations(Crop).build()

    /** Games found today to have no library art (a failed fetch is never cached, so it would be asked for on every refresh). */
    private val noHero = NoHeroMemory()

    suspend fun load(ctx: Context, appid: Int): Bitmap? = withContext(Dispatchers.IO) {
        val db = (ctx.applicationContext as? GameLibraryApp)?.repo?.db
        val today = java.time.LocalDate.now().toEpochDay()
        val store = { db?.let { it.lng(NoHeroMemory.DAY, -1L) to it.intList(NoHeroMemory.IDS) } ?: (-1L to emptyList<Int>()) }
        val skipHero = runCatching { noHero.has(appid, today, store) }.getOrDefault(false)
        if (!skipHero) {
            val (bmp, missing) = fetch(ctx, SteamUrls.hero(appid))
            if (bmp != null) return@withContext bmp
            // The server said it isn't there: straight to the header from now on (today).
            if (missing) runCatching { noHero.add(appid, today, store) { day, ids -> db?.run { set(NoHeroMemory.DAY, day); setInts(NoHeroMemory.IDS, ids) } } }
        }
        fetch(ctx, SteamUrls.header(appid)).first
    }

    /** The picture (or null), and whether the server answered that it isn't there (a 4xx, not a network failure). */
    private suspend fun fetch(ctx: Context, url: String): Pair<Bitmap?, Boolean> {
        val res = runCatching { SingletonImageLoader.get(ctx).execute(request(ctx, url)) }.getOrNull()
        val bmp = runCatching { (res as? SuccessResult)?.image?.toBitmap() }.getOrNull()?.takeIf { it.width > 0 && it.height > 0 }
        val code = ((res as? coil3.request.ErrorResult)?.throwable as? coil3.network.HttpException)?.response?.code
        return bmp to (code != null && code in 400..499)
    }
}

/**
 * The games with no library art (hero), remembered for the day: in memory, and through [has]/[add]'s settings
 * (day + ids) across a process restart. A new day starts empty, so art that turns up later is found again.
 */
internal class NoHeroMemory {
    private val ids = HashSet<Int>()
    private var day = Long.MIN_VALUE

    private fun load(today: Long, stored: () -> Pair<Long, List<Int>>) {
        if (day == today) return
        ids.clear(); day = today
        val (d, list) = stored()
        if (d == today) ids += list
    }

    @Synchronized fun has(appid: Int, today: Long, stored: () -> Pair<Long, List<Int>>): Boolean { load(today, stored); return appid in ids }

    @Synchronized fun add(appid: Int, today: Long, stored: () -> Pair<Long, List<Int>>, save: (Long, List<Int>) -> Unit) {
        load(today, stored)
        if (ids.add(appid)) save(today, ids.sorted())
    }

    companion object {
        const val DAY = "widget_no_hero_day"
        const val IDS = "widget_no_hero"
    }
}
