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

/** Trailers autoplay (muted) only on Wi-Fi and outside calm mode, so they never eat mobile data or battery unasked. */
fun trailerAutoplayOk(ctx: Context): Boolean = runCatching {
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
}.getOrDefault(false)

private val TRAILER_AUDIO = androidx.media3.common.AudioAttributes.Builder().setUsage(androidx.media3.common.C.USAGE_MEDIA)
    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE).build()

/** A muted, looping trailer that fades in over the hero art. Tap the speaker to hear it. Pauses when you leave the app. */
@OptIn(UnstableApi::class)
@Composable
fun TrailerLayer(url: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    if (LocalCalm.current || com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("ambient") || com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("video")) return
    var ready by remember(url) { mutableStateOf(false) }
    var muted by remember { mutableStateOf(true) }
    // The player is made a moment after the screen appears (building it while the screen is laid out caused a hitch).
    // Scrolled away and back (Today's pick leaves the list, a game page folds its art), the same player comes back from
    // TrailerPool: building one and letting one go both run on the main thread and showed up as the longest frames.
    var player by remember(url) { mutableStateOf<ExoPlayer?>(null) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val firstFrame = remember(url) { object : Player.Listener { override fun onRenderedFirstFrame() { ready = true } } }
    LaunchedEffect(url) {
        val parked = TrailerPool.take(url)
        if (parked == null) delay(900)
        // If you left the app during that pause, it starts paused (and plays when you're back).
        val started = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        player = (parked ?: ExoPlayer.Builder(ctx).build().apply {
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
            if (parked != null) prepare()
            addListener(firstFrame)
            volume = 0f; setAudioAttributes(TRAILER_AUDIO, false)
            playWhenReady = started
        }
    }
    DisposableEffect(url) { onDispose { player?.let { it.removeListener(firstFrame); TrailerPool.park(url, it) }; player = null } }
    // Lighter phones: the trailer holds still while you scroll (and carries on when you stop).
    val ambient = com.emotionalleaves.gamelibrary.ui.LocalAmbient.current
    if (ambient != null && (TrailerQuality.of(ctx).pauseWhileScrolling)) LaunchedEffect(player) {
        val pl = player ?: return@LaunchedEffect
        var held = false
        while (true) {
            delay(120)
            val busy = ambient.busy()
            if (busy && !held && pl.playWhenReady) { pl.pause(); held = true }
            else if (!busy && held) { if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) pl.play(); held = false }
        }
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { player?.pause() }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_START) { player?.play() }
    val pl = player
    val alpha by androidx.compose.animation.core.animateFloatAsState(if (ready) 1f else 0f, tween(900), label = "trailer")
    Box(modifier) {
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
        if (ready) Box(Modifier.align(Alignment.BottomEnd).padding(12.dp).size(40.dp).clip(CircleShape).background(Color(0x99000000))
            .pressable { muted = !muted; pl?.volume = if (muted) 0f else 1f; pl?.setAudioAttributes(TRAILER_AUDIO, !muted) }, contentAlignment = Alignment.Center) {
            Text(if (muted) "🔇" else "🔊", fontSize = 18.sp)
        }
    }
}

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

    fun take(url: String): ExoPlayer? {
        if (com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("fixes")) return null
        expiry.remove(url)?.let(handler::removeCallbacks)
        return parked.remove(url)
    }

    fun park(url: String, p: ExoPlayer) {
        if (com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("fixes")) { p.release(); return }   // measuring the old way
        // Stopped (not released): its decoder goes back to the system at once, without the wait release() makes the
        // main thread do; the player itself is kept, so coming back only has to prepare it again.
        p.pause(); p.clearVideoSurface(); p.stop()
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
            Box(Modifier.fillMaxSize().background(Color(0xF0000000))) {
                HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                    var scale by remember { mutableFloatStateOf(1f) }
                    var pan by remember { mutableStateOf(Offset.Zero) }
                    Box(Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTransformGestures { _, p, z, _ -> scale = (scale * z).coerceIn(1f, 4f); pan = if (scale > 1f) pan + p else Offset.Zero }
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
