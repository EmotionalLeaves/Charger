package com.emotionalleaves.gamelibrary.ui.screens

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.delay

/**
 * Trailers autoplay (muted) only on Wi-Fi, outside calm mode and when "Play trailers automatically" is on (Settings),
 * so they never eat mobile data or battery unasked.
 */
fun trailerAutoplayOk(ctx: Context, db: com.emotionalleaves.gamelibrary.data.Db? = null): Boolean = runCatching {
    if (db != null && !db.bool(TRAILER_AUTOPLAY, true)) return@runCatching false
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
}.getOrDefault(false)

/** Settings: trailers play by themselves (on Wi-Fi) or only when you tap ▶ Trailer. */
const val TRAILER_AUTOPLAY = "trailer_autoplay"

private val TRAILER_AUDIO = androidx.media3.common.AudioAttributes.Builder().setUsage(androidx.media3.common.C.USAGE_MEDIA)
    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE).build()

/**
 * The art over a trailer. The video plays in its own surface underneath the app's window (see [TrailerLayer]), so the
 * art isn't under the video but over it: drawn with [alpha] (1: covers it, 0: the video shows), above the trailer in
 * the same box (`Modifier.zIndex(1f).graphicsLayer { alpha = curtain.alpha }`).
 */
@androidx.compose.runtime.Stable
class TrailerCurtain {
    var alpha by mutableFloatStateOf(1f)
        internal set
}

/** Ms of nothing moving (no scroll, fling or screen change) before a trailer starts. */
private const val QUIET_MS = 1200L
/** A trailer plays only while at least this much of its height is on screen. */
private const val VISIBLE_TO_PLAY = 0.6f

/**
 * A muted, looping trailer that fades in over the hero art. Tap the speaker to hear it. Pauses when you leave the app.
 *
 * With a [curtain] (Today's pick, a game's page) the video goes to a SurfaceView: the system composites its frames
 * straight onto the screen, so a playing trailer no longer makes the app redraw the whole window 30 times a second
 * (measured on the emulator, that was the biggest cost left on Today and the game page, while scrolling too). A
 * SurfaceView sits behind the window and shows through a hole the app leaves for it, so: what's drawn above it
 * (scrims, logo, buttons) still shows; it is cropped by whatever clips the hole (the hero's own bounds); and the fade
 * is the art over it fading out ([TrailerCurtain]). During a screen change the art covers it again (a surface can't
 * fade or fly with the cover). It starts once things have been still for a moment, and plays only while most of it
 * is on screen.
 *
 * Without a curtain (a trailer you tapped in a small card) it's drawn as a TextureView, fading in by itself.
 * [requested]: you tapped ▶ Trailer, so it plays even with calm visuals on.
 */
@OptIn(UnstableApi::class)
@Composable
fun TrailerLayer(url: String, modifier: Modifier = Modifier, curtain: TrailerCurtain? = null, requested: Boolean = false) {
    val ctx = LocalContext.current
    // Calm visuals never start one by themselves, but a trailer you asked for (▶ Trailer) still plays.
    if ((LocalCalm.current && !requested) || com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("ambient") || com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("video")) return
    // The measurement switch "surface" puts back the way it was before (TextureView, a fixed start delay).
    val surface = curtain != null && !onEmulator && !com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("surface")
    var ready by remember(url) { mutableStateOf(false) }
    var muted by remember { mutableStateOf(true) }
    var aspect by remember(url) { mutableFloatStateOf(0f) }
    // Where it is (read every few hundred ms below, never per frame).
    val coords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    fun visible(): Float {
        val c = coords[0]?.takeIf { it.isAttached } ?: return 0f
        val h = c.size.height.takeIf { it > 0 } ?: return 0f
        return (c.boundsInWindow().height / h).coerceIn(0f, 1f)
    }
    // The player is made a moment after the screen appears (building it while the screen is laid out caused a hitch).
    // Scrolled away and back (Today's pick leaves the list, a game page folds its art), the same player comes back from
    // TrailerPool: building one and letting one go both run on the main thread and showed up as the longest frames.
    var player by remember(url) { mutableStateOf<ExoPlayer?>(null) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val ambient = com.emotionalleaves.gamelibrary.ui.LocalAmbient.current
    val listener = remember(url) { object : Player.Listener {
        override fun onRenderedFirstFrame() { ready = true }
        override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) aspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
        }
    } }
    LaunchedEffect(url) {
        val parked = TrailerPool.peek(url)
        if (surface) {
            // Not while you scroll or right after a screen change (starting one costs the main thread a little), and
            // not while it's mostly off screen.
            var quietSince = System.nanoTime()
            while (true) {
                delay(100)
                val now = System.nanoTime()
                if (ambient?.busy(now) == true || visible() < VISIBLE_TO_PLAY) quietSince = now
                else if (now - quietSince >= QUIET_MS * 1_000_000L) break
            }
        } else if (!parked) delay(900)
        val taken = TrailerPool.take(url)
        // If you left the app during that pause, it starts paused (and plays when you're back).
        val started = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        player = (taken ?: ExoPlayer.Builder(ctx).build().apply {
            // Steam's streams go up to 1080p (and some 60 fps): far more than a card shows. Decoding, uploading and
            // drawing every frame of that cost the most of anything on Today in the emulator measurements. Capped to
            // what the card needs; smaller still on phones with little memory (see TrailerQuality).
            val q = TrailerQuality.of(ctx)
            if (!com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("fixes")) trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setMaxVideoSize(q.maxWidth, q.maxHeight).setMaxVideoFrameRate(30).build()
            // No audio focus while muted, so a silent trailer never pauses your music or podcast.
            setAudioAttributes(TRAILER_AUDIO, false)
            setMediaItem(MediaItem.fromUri(url)); repeatMode = Player.REPEAT_MODE_ALL; volume = 0f
            prepare()
        }).apply {
            if (taken != null) prepare()
            addListener(listener)
            if (videoSize.width > 0 && videoSize.height > 0) listener.onVideoSizeChanged(videoSize)
            volume = 0f; setAudioAttributes(TRAILER_AUDIO, false)
            playWhenReady = started
        }
    }
    DisposableEffect(url) { onDispose { player?.let { it.removeListener(listener); TrailerPool.park(url, it) }; player = null } }
    // A screen change is starting: this trailer is about to be covered (and usually let go). Stopped now, its decoder is
    // already released by the time the view goes, so letting it go doesn't hold up the main thread mid-transition.
    val holding = ambient?.holding == true
    if (surface) LaunchedEffect(holding) { if (holding) player?.stop() }
    // Plays while the app is open and most of it is on screen; lighter phones also hold it still while you scroll.
    // Scrolled (almost) away it stops (same reason as above), and starts again once it's back and things are still.
    val holdWhileScrolling = TrailerQuality.of(ctx).pauseWhileScrolling
    LaunchedEffect(player) {
        val pl = player ?: return@LaunchedEffect
        var quietSince = System.nanoTime()
        while (true) {
            delay(200)
            val now = System.nanoTime()
            val started = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            val busy = ambient?.busy(now) == true
            val vis = if (surface) visible() else 1f
            if (busy || vis < VISIBLE_TO_PLAY) quietSince = now
            if (surface) {
                if (ambient?.holding == true || vis < 0.25f) { if (pl.playbackState != Player.STATE_IDLE) pl.stop(); continue }
                if (pl.playbackState == Player.STATE_IDLE) { if (started && now - quietSince >= QUIET_MS * 1_000_000L) pl.prepare() else continue }
            }
            val want = started && !(holdWhileScrolling && busy) && vis >= VISIBLE_TO_PLAY
            if (pl.playWhenReady != want) pl.playWhenReady = want
        }
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { player?.pause() }
    val pl = player
    if (curtain != null) {
        // The art over the video: away once its first frame is up, back (at once) for a screen change or a cover flight.
        val hidden = !ready || (surface && holding)
        LaunchedEffect(hidden) {
            if (hidden) curtain.alpha = 1f
            else androidx.compose.animation.core.animate(curtain.alpha, 0f, animationSpec = tween(700)) { v, _ -> curtain.alpha = v }
        }
        DisposableEffect(curtain) { onDispose { curtain.alpha = 1f } }
    }
    val alpha by androidx.compose.animation.core.animateFloatAsState(if (ready || curtain != null) 1f else 0f, tween(900), label = "trailer")
    Box(modifier.onGloballyPositioned { coords[0] = it }) {
        if (pl != null && surface) {
            // Cropped to fill: the view is made as big as the video needs to cover the box (centred); the hole it shows
            // through is cut to the hero's bounds, so the overflow never shows.
            AndroidView(factory = { c ->
                android.view.SurfaceView(c).also { sv ->
                    sv.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    sv.setZOrderMediaOverlay(false); sv.setZOrderOnTop(false)
                }
            }, update = { sv -> pl.setVideoSurfaceView(sv) }, onRelease = { sv -> pl.clearVideoSurfaceView(sv) },
                modifier = Modifier.layout { m, c ->
                    val w = if (c.hasBoundedWidth) c.maxWidth else c.minWidth
                    val h = if (c.hasBoundedHeight) c.maxHeight else c.minHeight
                    var cw = w; var ch = h
                    val a = aspect
                    if (a > 0f && w > 0 && h > 0) {
                        if (a > w.toFloat() / h) cw = (h * a).roundToInt() else ch = (w / a).roundToInt()
                    }
                    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(cw.coerceAtLeast(1), ch.coerceAtLeast(1)))
                    layout(w, h) { p.place((w - cw) / 2, (h - ch) / 2) }
                })
        } else if (!surface) {
            // A TextureView always exists (so frames have somewhere to go) and fades in once the first one is drawn.
            AndroidView(factory = { c ->
                android.view.TextureView(c).also { tv ->
                    tv.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
            }, update = { tv -> pl?.setVideoTextureView(tv) }, modifier = Modifier.fillMaxSize().graphicsLayer {
                this.alpha = alpha
                // Crop-to-fill: scale the 16:9 video up to cover the box.
                val vs = pl?.videoSize ?: return@graphicsLayer
                if (vs.width > 0 && vs.height > 0 && size.width > 0 && size.height > 0) {
                    val videoAspect = vs.width.toFloat() / vs.height; val boxAspect = size.width / size.height
                    if (videoAspect > boxAspect) { scaleX = videoAspect / boxAspect } else { scaleY = boxAspect / videoAspect }
                }
            })
        }
        if (ready) Box(Modifier.align(Alignment.BottomEnd).padding(12.dp).size(40.dp).clip(CircleShape).background(Color(0x99000000))
            .pressable { muted = !muted; pl?.volume = if (muted) 0f else 1f; pl?.setAudioAttributes(TRAILER_AUDIO, !muted) }, contentAlignment = Alignment.Center) {
            Text(if (muted) "🔇" else "🔊", fontSize = 18.sp)
        }
    }
}

/**
 * The Android emulator: with a video on a SurfaceView, scrolling hung the whole emulator in the frame-timing lab (4 runs of
 * 5, with its host decoder and with the software one; "invalid color buffer" in its graphics layer). Phones aren't
 * affected; on the emulator trailers stay on a TextureView so the lab keeps working.
 */
private val onEmulator: Boolean = android.os.Build.HARDWARE.let { it == "ranchu" || it == "goldfish" }

/**
 * How much trailer a phone gets: up to 720p normally; 480p, and still while you scroll, on phones with under 3 GB of
 * memory (phones Android itself calls low-memory never autoplay: they're in calm visuals).
 */
internal class TrailerQuality(val maxWidth: Int, val maxHeight: Int, val pauseWhileScrolling: Boolean) {
    companion object {
        @Volatile private var cached: TrailerQuality? = null
        fun of(ctx: Context): TrailerQuality = cached ?: run {
            val mem = runCatching { android.app.ActivityManager.MemoryInfo().also { ctx.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it) }.totalMem }.getOrDefault(Long.MAX_VALUE)
            val light = mem < 3L * 1024 * 1024 * 1024 || com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("fulltrailer")
            (if (light) TrailerQuality(854, 480, true) else TrailerQuality(1280, 720, false)).also { cached = it }
        }
    }
}

/**
 * Trailer players that just left the screen, kept (stopped, so they hold no decoder) for a little while so coming
 * back to them doesn't build a new one. At most two; a player not taken back within [KEEP_MS] is let go when the main thread is next idle (letting
 * one go blocks it briefly, so never in the middle of a scroll).
 */
internal object TrailerPool {
    private const val KEEP_MS = 20_000L
    private const val MAX = 2
    private val parked = LinkedHashMap<String, ExoPlayer>()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val expiry = HashMap<String, Runnable>()

    /** Whether a player for [url] is waiting here (it stays until [take]n). */
    fun peek(url: String): Boolean = !com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("fixes") && url in parked

    fun take(url: String): ExoPlayer? {
        if (com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("fixes")) return null
        expiry.remove(url)?.let(handler::removeCallbacks)
        return parked.remove(url)
    }

    fun park(url: String, p: ExoPlayer) {
        if (com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("fixes")) { p.release(); return }   // measuring the old way
        // Stopped (not released): its decoder goes back to the system at once, without the wait release() makes the
        // main thread do; the player itself is kept, so coming back only has to prepare it again.
        // Stopped first: with its decoder gone, detaching the picture is instant (the other way round, the player has to
        // put a stand-in surface in place while the main thread waits).
        if (com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("surface")) { p.pause(); p.clearVideoSurface(); p.stop() }   // measuring the old way
        else { p.pause(); p.stop(); p.clearVideoSurface() }
        parked.remove(url)?.takeIf { it !== p }?.let(::releaseWhenIdle)
        parked[url] = p
        while (parked.size > MAX) { val (u, old) = parked.entries.first(); parked.remove(u); expiry.remove(u)?.let(handler::removeCallbacks); releaseWhenIdle(old) }
        val r = Runnable { expiry.remove(url); parked.remove(url)?.let(::releaseWhenIdle) }
        expiry.put(url, r)?.let(handler::removeCallbacks)
        handler.postDelayed(r, KEEP_MS)
    }

    private fun releaseWhenIdle(p: ExoPlayer) {
        android.os.Looper.myQueue().addIdleHandler { p.release(); false }
    }
}

/** Swipeable screenshots; tap one to see it full screen with pinch-to-zoom. */
@Composable
fun ScreenshotStrip(shots: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf<Int?>(null) }
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        shots.forEachIndexed { i, (thumb, _) ->
            AsyncImage(thumb, "Screenshot ${i + 1}", contentScale = ContentScale.Crop,
                modifier = Modifier.height(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(com.emotionalleaves.gamelibrary.ui.LocalPalette.current.cardHi).pressable { open = i })
        }
    }
    open?.let { start ->
        Dialog({ open = null }, DialogProperties(usePlatformDefaultWidth = false)) {
            val pager = rememberPagerState(start) { shots.size }
            // While a picture is zoomed in, a drag moves around it rather than flipping to the next one.
            var zoomed by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxSize().background(Color(0xF0000000))) {
                HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed) { i ->
                    var scale by remember { mutableFloatStateOf(1f) }
                    var pan by remember { mutableStateOf(Offset.Zero) }
                    // Leaving a page puts it back to its normal size (so swiping back never lands on a zoomed corner).
                    LaunchedEffect(pager.currentPage) { if (pager.currentPage != i) { scale = 1f; pan = Offset.Zero } }
                    Box(Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTransformGestures { _, p, z, _ -> scale = (scale * z).coerceIn(1f, 4f); pan = if (scale > 1f) pan + p else Offset.Zero; zoomed = scale > 1f }
                    }.pointerInput(Unit) {
                        // Double-tap: a closer look, and again to come back out.
                        detectTapGestures(onDoubleTap = {
                            scale = if (scale > 1f) 1f else 2.5f; pan = Offset.Zero; zoomed = scale > 1f
                        })
                    }, contentAlignment = Alignment.Center) {
                        AsyncImage(shots[i].second, "Screenshot ${i + 1}", contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y })
                    }
                }
                com.emotionalleaves.gamelibrary.ui.IconTap("Close", Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp), onClick = { open = null }) {
                    Text("✕", color = Color.White, fontSize = 22.sp)
                }
                Text("${pager.currentPage + 1} / ${shots.size}", color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp))
            }
        }
    }
}
