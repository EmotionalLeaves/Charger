package com.emotionalleaves.gamelibrary

import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import androidx.lifecycle.compose.LifecycleEventEffect
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.BackDrag
import com.emotionalleaves.gamelibrary.ui.LocalMotion
import com.emotionalleaves.gamelibrary.ui.LocalNavDepth
import com.emotionalleaves.gamelibrary.ui.LocalNavReturn
import com.emotionalleaves.gamelibrary.ui.LocalNavScope
import com.emotionalleaves.gamelibrary.ui.LocalSharedHost
import com.emotionalleaves.gamelibrary.ui.Motion
import com.emotionalleaves.gamelibrary.ui.MotionLevel
import com.emotionalleaves.gamelibrary.ui.FlightHost
import com.emotionalleaves.gamelibrary.ui.LocalNavAnchor
import com.emotionalleaves.gamelibrary.ui.NavAnchor
import com.emotionalleaves.gamelibrary.ui.flightLayer
import com.emotionalleaves.gamelibrary.ui.navAnchor
import com.emotionalleaves.gamelibrary.ui.AppTheme
import com.emotionalleaves.gamelibrary.ui.Aurora
import com.emotionalleaves.gamelibrary.ui.CelebrationHost
import com.emotionalleaves.gamelibrary.ui.Confetti
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.ToastHost
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.screens.BinderScreen
import com.emotionalleaves.gamelibrary.ui.screens.GameScreen
import com.emotionalleaves.gamelibrary.ui.screens.GroupScreen
import com.emotionalleaves.gamelibrary.ui.screens.LibraryScreen
import com.emotionalleaves.gamelibrary.ui.screens.PacksScreen
import com.emotionalleaves.gamelibrary.ui.screens.PlayScreen
import com.emotionalleaves.gamelibrary.ui.screens.ProgressScreen
import com.emotionalleaves.gamelibrary.ui.screens.SettingsScreen
import com.emotionalleaves.gamelibrary.ui.screens.SetupScreen
import com.emotionalleaves.gamelibrary.ui.screens.TodayScreen
import com.emotionalleaves.gamelibrary.ui.screens.WorldScreen
import com.emotionalleaves.gamelibrary.ui.screens.startupWork
import com.emotionalleaves.gamelibrary.ui.screens.resumeWork

const val EXTRA_OPEN = "open"

class MainActivity : ComponentActivity() {
    /** Set when the home-screen widget's Play button opened the app. */
    private val widgetPlay = androidx.compose.runtime.mutableIntStateOf(0)
    /** With [widgetPlay]: a session length to start with (a plan reminder's ▶ Play), or 0. */
    private val playMinutes = androidx.compose.runtime.mutableIntStateOf(0)
    /** With [widgetPlay]: a widget's ▶ Play, which starts the session straight away. */
    private var playStart = false

    private fun readPlay(i: android.content.Intent?) {
        widgetPlay.intValue = i?.getIntExtra(com.emotionalleaves.gamelibrary.widget.EXTRA_PLAY_APPID, 0) ?: 0
        playMinutes.intValue = i?.getIntExtra(com.emotionalleaves.gamelibrary.notify.EXTRA_PLAY_MINUTES, 0) ?: 0
        playStart = i?.getBooleanExtra(com.emotionalleaves.gamelibrary.widget.EXTRA_PLAY_START, false) ?: false
        if (playMinutes.intValue > 0) runCatching {
            com.emotionalleaves.gamelibrary.notify.Reminders.dismissFor(this, (application as GameLibraryApp).repo.db, widgetPlay.intValue)
        }
    }
    /** Set when a long-press app shortcut or a widget opened the app ("spin", "packs", "duel", "today", "ask", "advent", "journey", "plan"). */
    private val shortcut = androidx.compose.runtime.mutableStateOf<String?>(null)

    private fun publishShortcuts() = publishShortcuts(this)

    companion object {
        /** Long-press shortcuts. Also called after the app icon changes, so they move to the new launcher entry. */
        fun publishShortcuts(ctx: android.content.Context) {
            if (android.os.Build.VERSION.SDK_INT < 25) return
            runCatching {
                val sm = ctx.getSystemService(android.content.pm.ShortcutManager::class.java) ?: return
                fun sc(id: String, label: String, icon: Int) = android.content.pm.ShortcutInfo.Builder(ctx, id).setShortLabel(label)
                    .setIcon(android.graphics.drawable.Icon.createWithResource(ctx, icon))
                    .setIntent(android.content.Intent(ctx, MainActivity::class.java).setAction(android.content.Intent.ACTION_VIEW).putExtra(EXTRA_OPEN, id)).build()
                sm.dynamicShortcuts = listOf(
                    // Ask second: launchers that show only a few still show it.
                    sc("today", "Today's pick", R.drawable.sc_today), sc("ask", "Ask", R.drawable.sc_ask), sc("search", "Search", R.drawable.sc_search),
                    sc("spin", "Spin the wheel", R.drawable.sc_spin),
                    sc("showdown", "Showdown", R.drawable.sc_duel), sc("packs", com.emotionalleaves.gamelibrary.ui.screens.feature("packs").name, R.drawable.sc_packs),
                ).take(sm.maxShortcutCountPerActivity.coerceAtLeast(4))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        android.os.Trace.beginSection("GL.activity.onCreate")
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as GameLibraryApp
        if (savedInstanceState == null) {
            // Debug and benchmark builds only (a no-op in release): `--ez gl_demo true` fills in a demo library for measuring.
            com.emotionalleaves.gamelibrary.demo.DemoSeed.handle(this, intent)
            readPlay(intent)
            shortcut.value = intent?.getStringExtra(EXTRA_OPEN)
        }
        // A system call that needn't hold up the first frame.
        kotlin.concurrent.thread(name = "gl-shortcuts") { publishShortcuts() }
        // The page's own colour (saved theme and light setting) from the first frame on: no dark flash in light mode.
        android.os.Trace.beginSection("GL.paintWindow")
        paintWindow(app.repo.db)
        android.os.Trace.endSection()
        setContent {
            val scope = rememberCoroutineScope()
            val state = remember { android.os.Trace.beginSection("GL.AppState"); AppState(this, app.repo, scope).also { android.os.Trace.endSection() } }
            val play = widgetPlay.intValue
            LaunchedEffect(play) {
                if (play != 0) { state.go(state.tab); state.push(Screen.Play(null, play, playMinutes.intValue.takeIf { it > 0 }, go = playStart)); widgetPlay.intValue = 0; playMinutes.intValue = 0; playStart = false }
            }
            val sc = shortcut.value
            LaunchedEffect(sc) {
                if (sc == null) return@LaunchedEffect
                state.go(0)
                when (sc) {
                    "spin" -> state.push(Screen.Play(null, null))
                    "packs" -> state.push(Screen.Packs)
                    "duel" -> state.push(Screen.Duel)
                    "showdown" -> state.push(Screen.Showdown)
                    "starcatch" -> state.push(Screen.StarCatch)
                    "advent" -> state.push(Screen.Advent)
                    "journey" -> state.push(Screen.Journey)
                    "plan" -> state.push(Screen.Plan)
                    "sale" -> state.push(Screen.SalePlan)
                    // From the wishlist note: the Deal radar.
                    "deals" -> state.push(Screen.DealRadar)
                    "search" -> state.push(Screen.Search())
                    "ask" -> state.push(Screen.Ask())
                    // From the Next step widget: every game's goals, or one game's Goals & notes ("goals:<appid>").
                    "goals" -> state.push(Screen.Goals)
                    // From the session's notification: back to it, or straight to its check-in ("Done").
                    com.emotionalleaves.gamelibrary.notify.PlaySessions.OPEN -> state.push(Screen.Play(null, null))
                    com.emotionalleaves.gamelibrary.notify.PlaySessions.OPEN_DONE -> {
                        com.emotionalleaves.gamelibrary.ui.screens.SessionNav.requestDone(); state.push(Screen.Play(null, null))
                    }
                    else -> if (sc.startsWith("goals:")) sc.removePrefix("goals:").toIntOrNull()?.let { com.emotionalleaves.gamelibrary.ui.screens.GoalNav.open(state, it, "widget") }
                }
                shortcut.value = null
            }
            App(state, app)
        }
        if (com.emotionalleaves.gamelibrary.ui.PerfKnobs.off("winbg")) window.decorView.post { window.setBackgroundDrawable(null) }
        android.os.Trace.endSection()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        readPlay(intent)
        shortcut.value = intent.getStringExtra(EXTRA_OPEN)
    }
}

/**
 * Puts the colour of the page the app opens on (the saved theme in the saved light setting, as [AppTheme] works it
 * out) on the window, before anything is composed. The theme's window colour (dark, or light on Android 12+ when
 * the system knows the app is light) covers the moment before this.
 */
private fun ComponentActivity.paintWindow(db: com.emotionalleaves.gamelibrary.data.Db) = runCatching {
    val b = com.emotionalleaves.gamelibrary.ui.Brightness.of(db.str(com.emotionalleaves.gamelibrary.ui.Brightness.SETTING))
    val name = db.str("theme", "Nebula").ifEmpty { "Nebula" }
    val themes = com.emotionalleaves.gamelibrary.ui.THEMES
    val base = themes.firstOrNull { it.name == name }
        ?: com.emotionalleaves.gamelibrary.ui.ArtTheme.load(db)?.takeIf { it.name == name }?.let { com.emotionalleaves.gamelibrary.ui.ArtTheme.palette(it) }
        ?: themes[0]
    val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    val bg = com.emotionalleaves.gamelibrary.ui.Shades.of(base, b.resolve(night)).bg
    window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg.toArgb()))
}

/**
 * Android 12+: tells the system how the app is lit (light, dark, or like the phone), which it uses for the launch
 * screen it draws before the app starts. The app handles the change itself (uiMode in the manifest): nothing restarts.
 */
internal fun tellSystemNightMode(ctx: android.content.Context, b: com.emotionalleaves.gamelibrary.ui.Brightness) {
    if (android.os.Build.VERSION.SDK_INT < 31) return
    val mode = when (b) {
        com.emotionalleaves.gamelibrary.ui.Brightness.LIGHT -> android.app.UiModeManager.MODE_NIGHT_NO
        com.emotionalleaves.gamelibrary.ui.Brightness.SYSTEM -> android.app.UiModeManager.MODE_NIGHT_AUTO
        else -> android.app.UiModeManager.MODE_NIGHT_YES
    }
    runCatching { ctx.getSystemService(android.app.UiModeManager::class.java)?.setApplicationNightMode(mode) }
}

/**
 * How much things should move: the system's "Remove animations" (read again whenever you come back to the app),
 * Calm visuals and Low-energy mode (read off the main thread when settings change).
 */
@Composable
private fun rememberMotionLevel(state: AppState): MotionLevel {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var scale by remember { mutableFloatStateOf(com.emotionalleaves.gamelibrary.ui.animatorScale(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scale = com.emotionalleaves.gamelibrary.ui.animatorScale(ctx) }
    val initial = remember { state.repo.db.bool("simple_mode") }
    val lowEnergy by remember {
        state.repo.version.map { state.repo.db.bool("simple_mode") }.distinctUntilChanged().flowOn(kotlinx.coroutines.Dispatchers.IO)
    }.collectAsState(initial)
    return Motion.level(state.calm, lowEnergy, scale)
}

@Composable
fun App(state: AppState, app: GameLibraryApp) {
    LaunchedEffect(Unit) { startupWork(state, app) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.externalPending = false; resumeWork(state, app) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        // (The widgets refresh themselves when the app is left, see Widgets.install.)
        // Our own picker / share sheet / voice typing covering the app isn't leaving it: no install mid-pick.
        if (!state.externalPending) com.emotionalleaves.gamelibrary.ui.screens.installWhenAway(app)
        // A new app icon is applied once you've left (switching it while open can close the app); also repairs a bad state.
        state.scope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.emotionalleaves.gamelibrary.ui.AppIcons.applyPendingOrRepair(app, state.repo.db) } }
        com.emotionalleaves.gamelibrary.notify.Reminders.left(app)
    }
    val motionLevel = rememberMotionLevel(state)
    // One clock for all the idle decoration, held still while you scroll or change screens (see AmbientClock).
    val ambient = remember { com.emotionalleaves.gamelibrary.ui.AmbientClock() }
    // Android 12+: the system learns the light setting, so the next launch screen (drawn before the app runs) matches.
    LaunchedEffect(state.brightness) { val b = state.brightness; kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { tellSystemNightMode(app, b) } }
    AppTheme(state.palette, state.calm, state.brightness, systemBars = true) {
    androidx.compose.runtime.CompositionLocalProvider(com.emotionalleaves.gamelibrary.ui.screens.LocalCardSkin provides
        (com.emotionalleaves.gamelibrary.ui.screens.CARD_SKINS.firstOrNull { it.id == state.cardSkin } ?: com.emotionalleaves.gamelibrary.ui.screens.CARD_SKINS[0]),
        LocalMotion provides motionLevel, com.emotionalleaves.gamelibrary.ui.LocalAmbient provides ambient) {
        com.emotionalleaves.gamelibrary.ui.AmbientTicker(ambient)
        val motion = motionLevel
        val back = remember { BackDrag() }
        val backScope = rememberCoroutineScope()
        // Back: on Android 14+ the screen shrinks a little under your thumb as you drag (and settles back if you let go
        // early); letting go goes back with the same glide as opening it, in reverse.
        PredictiveBackHandler(enabled = state.stack.isNotEmpty() || state.tab != 0) { events ->
            val top = state.stack.lastOrNull()
            if (top == null || motion != MotionLevel.Full) {
                events.collect { }
                if (!state.pop()) state.tab = 0
                return@PredictiveBackHandler
            }
            val entry = NavEntry(top, state.stack.size)
            try {
                events.collect { e ->
                    back.screen = entry; back.fromLeft = e.swipeEdge == androidx.activity.BackEventCompat.EDGE_LEFT
                    back.progress.snapTo(e.progress)
                }
                // It leaves from where your thumb left it; the drag is forgotten once it's gone (below).
                if (!state.pop()) state.tab = 0
            } catch (c: kotlinx.coroutines.CancellationException) {
                backScope.launch { back.progress.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 500f)); if (back.progress.value == 0f) back.screen = null }
                throw c
            }
        }
        Box(Modifier.fillMaxSize().nestedScroll(ambient.scrollWatcher)) {
            // The background pauses on screens that cover it and under pop-ups (no point animating what you can't see).
            // Today paints its own page (in its pick's colours), so the background rests while it's showing.
            com.emotionalleaves.gamelibrary.ui.Nebula(animate = state.celebrations.isEmpty() && state.quickGame == null && !(state.stack.isEmpty() && state.tab == 0) &&
                state.stack.lastOrNull().let { it !is Screen.World && it !is Screen.Wrapped && it !is Screen.Packs && it !is Screen.Advent &&
                    it !is Screen.Sky && it !is Screen.StarCatch && it !is Screen.Room && it !is Screen.TrophyRoom && it !is Screen.Week && it !is Screen.Journey && it !is Screen.Game && it !is Screen.Play },
                // A game's page paints its own opaque backdrop: once it has landed, the background isn't drawn under it at all.
                covered = state.stack.lastOrNull() is Screen.Game && !ambient.holding)
            val top = state.stack.lastOrNull()
            val needsSetup = !state.repo.hasAccount && top != Screen.Setup
            val entry = NavEntry(if (needsSetup) Screen.Setup else top, state.stack.size)
            val nav = remember { NavMemory() }
            remember(entry) { nav.step(entry) }
            // Each place keeps its own remembered state (search text, scroll position) while it's on the stack, so coming
            // back finds it as you left it (and a cover has somewhere to fly back to). Places popped off are forgotten.
            val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
            val savedKeys = remember { HashMap<String, Int>() }
            remember(entry) {
                savedKeys.entries.removeAll { (k, d) -> (d > entry.depth).also { gone -> if (gone) saved.removeState(k) } }
            }
            val view = androidx.compose.ui.platform.LocalView.current
            // Everything that moves between screens; a game's cover flies from where you tapped it into its page. The flight
            // is drawn on a layer above the screens (no shared-transition layout: that measured every screen twice on every
            // frame, the whole time, scrolling included).
            val flight = remember(view) { FlightHost(view, backScope) }
            Box(Modifier.fillMaxSize().flightLayer(flight)) {
                CompositionLocalProvider(LocalSharedHost provides flight) {
                    AnimatedContent(targetState = entry, transitionSpec = { navTransition(initialState, targetState, motion) }, label = "nav") { e ->
                        val returning = remember { nav.lastDir == Motion.Dir.Back }
                        com.emotionalleaves.gamelibrary.ui.AmbientHoldWhile(ambient, transition.currentState != transition.targetState)
                        DisposableEffect(e) { onDispose { if (back.screen == e) { back.screen = null; backScope.launch { back.progress.snapTo(0f) } } } }
                        val anchor = remember { NavAnchor() }
                        CompositionLocalProvider(LocalNavScope provides this, LocalNavDepth provides e.depth, LocalNavReturn provides returning, LocalNavAnchor provides anchor) {
                            val key = "${e.depth}:${e.screen}"
                            savedKeys[key] = e.depth
                            Box(Modifier.fillMaxSize().navAnchor(anchor).graphicsLayer { back.apply(this, e) }) { saved.SaveableStateProvider(key) { NavScreen(state, app, e.screen) } }
                        }
                    }
                }
            }
            Confetti(state.confetti)
            state.quickGame?.let { g -> com.emotionalleaves.gamelibrary.ui.screens.QuickActions(state, g) { state.quickGame = null } }
            com.emotionalleaves.gamelibrary.ui.SpotlightHost(state)
            ToastHost(state)
            CelebrationHost(state)
        }
    }
    }
}

@Composable
private fun Tabs(state: AppState, app: GameLibraryApp) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            // Switching tabs stays a simple cross-fade (none with animations off).
            val motion = LocalMotion.current
            AnimatedContent(state.tab, transitionSpec = {
                if (motion == MotionLevel.Off) EnterTransition.None togetherWith ExitTransition.None else fadeIn(tween(220)) togetherWith fadeOut(tween(150))
            }, label = "tab") { t ->
                com.emotionalleaves.gamelibrary.ui.LocalAmbient.current?.let { com.emotionalleaves.gamelibrary.ui.AmbientHoldWhile(it, transition.currentState != transition.targetState) }
                // Today runs its pick's art up under the status bar; the other tabs start below it.
                if (t == 0) TodayScreen(state)
                else Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    when (t) {
                        1 -> LibraryScreen(state)
                        2 -> BinderScreen(state, asTab = true)
                        3 -> ProgressScreen(state)
                        else -> SettingsScreen(state, app)
                    }
                }
            }
        }
        NavBar(state)
    }
}

@Composable
private fun NavBar(state: AppState) {
    val p = LocalPalette.current
    val items = listOf(
        Icons.Rounded.WbSunny to "Today", Icons.Rounded.GridView to "Library", Icons.Rounded.Style to "Cards",
        Icons.Rounded.EmojiEvents to "Progress", Icons.Rounded.Tune to "Settings",
    )
    val version by state.repo.version.collectAsState()
    val packs by com.emotionalleaves.gamelibrary.ui.screens.rememberIO(version, 0) { state.repo.progress.packsAvailable() }
    // A glowing pill glides under the selected tab, stretching a little as it travels (it just moves, in calm motion).
    val motion = LocalMotion.current
    val pos = androidx.compose.animation.core.animateFloatAsState(state.tab.toFloat(),
        if (motion == MotionLevel.Full) androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = 420f) else androidx.compose.animation.core.snap(), label = "tab")
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(p.surface.copy(alpha = 0.75f), p.surface.copy(alpha = 0.97f))))
            .navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        val w = maxWidth / items.size
        // Position read during layout only, so the slide doesn't recompose the bar every frame.
        val wPx = with(androidx.compose.ui.platform.LocalDensity.current) { w.toPx() }; val pillPx = with(androidx.compose.ui.platform.LocalDensity.current) { 64.dp.toPx() }
        val yPx = with(androidx.compose.ui.platform.LocalDensity.current) { 2.dp.roundToPx() }
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset((wPx * pos.value + (wPx - pillPx) / 2).toInt(), yPx) }.size(64.dp, 32.dp)
            .graphicsLayer { scaleX = Motion.stretch(pos.value, state.tab) }
            .shadow(14.dp, RoundedCornerShape(16.dp), ambientColor = p.accent, spotColor = p.accent).clip(RoundedCornerShape(16.dp))
            .background(Brush.horizontalGradient(if (p.light) listOf(p.accent, p.accentDeep)   // solid on a light bar, so the white icon reads
                else listOf(p.accent.copy(alpha = 0.55f), p.accent2.copy(alpha = 0.45f)))))
        Row(Modifier.fillMaxWidth()) {
            items.forEachIndexed { i, (icon, label) ->
                NavItem(icon, label, state.tab == i, badge = if (i == 2 && packs > 0) packs else 0, modifier = Modifier.weight(1f)) { state.tab = i }
            }
        }
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean, badge: Int = 0, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bounce = remember { androidx.compose.animation.core.Animatable(1f) }
    val full = LocalMotion.current == MotionLevel.Full
    // A soft pop when a tab is chosen (none in calm motion).
    LaunchedEffect(selected) {
        if (selected && full) { bounce.snapTo(0.84f); bounce.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 420f)) }
    }
    Column(modifier.clip(RoundedCornerShape(16.dp)).pressable(onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
            Icon(icon, label, tint = if (selected) Color.White else Muted, modifier = Modifier.size(24.dp).graphicsLayer { scaleX = bounce.value; scaleY = bounce.value })
            if (badge > 0) Text("$badge", color = com.emotionalleaves.gamelibrary.ui.OnGold, fontSize = 10.sp, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-4).dp).clip(CircleShape).background(com.emotionalleaves.gamelibrary.ui.Gold).padding(horizontal = 5.dp))
        }
        Spacer(Modifier.height(2.dp))
        // Shrinks a little on narrow phones with large text instead of running into the next tab's label.
        com.emotionalleaves.gamelibrary.ui.FitText(label, style = MaterialTheme.typography.labelSmall, color = if (selected) com.emotionalleaves.gamelibrary.ui.TextMain else Muted, minScale = 0.6f)
    }
}

/** One screen of the back stack (null: the tabs). */
@Composable
private fun NavScreen(state: AppState, app: GameLibraryApp, screen: Screen?) {
    when (screen) {
        null -> Tabs(state, app)
        is Screen.Game -> GameScreen(state, screen.appid)
        is Screen.Group -> GroupScreen(state, screen.root, screen.group)
        is Screen.Play -> PlayScreen(state, screen.mood, screen.appid, screen.minutes, screen.go)
        Screen.Packs -> PacksScreen(state)
        Screen.Binder -> BinderScreen(state)
        Screen.Setup -> SetupScreen(state, app)
        Screen.World -> WorldScreen(state)
        Screen.Discover -> com.emotionalleaves.gamelibrary.ui.screens.DiscoverScreen(state)
        Screen.Triage -> com.emotionalleaves.gamelibrary.ui.screens.TriageScreen(state)
        Screen.EasyWins -> com.emotionalleaves.gamelibrary.ui.screens.EasyWinsScreen(state)
        Screen.Duel -> com.emotionalleaves.gamelibrary.ui.screens.DuelScreen(state)
        is Screen.DuelFriend -> com.emotionalleaves.gamelibrary.ui.screens.DuelScreen(state, screen)
        Screen.Advent -> com.emotionalleaves.gamelibrary.ui.screens.AdventScreen(state)
        Screen.Journal -> com.emotionalleaves.gamelibrary.ui.screens.JournalScreen(state)
        Screen.Friends -> com.emotionalleaves.gamelibrary.ui.screens.FriendsScreen(state)
        Screen.Dna -> com.emotionalleaves.gamelibrary.ui.screens.DnaScreen(state)
        Screen.Showdown -> com.emotionalleaves.gamelibrary.ui.screens.ShowdownScreen(state)
        Screen.Explore -> com.emotionalleaves.gamelibrary.ui.screens.ExploreScreen(state)
        Screen.Sky -> com.emotionalleaves.gamelibrary.ui.screens.SkyScreen(state)
        Screen.Week -> com.emotionalleaves.gamelibrary.ui.screens.WeekScreen(state)
        Screen.Journey -> com.emotionalleaves.gamelibrary.ui.screens.JourneyScreen(state)
        Screen.Plan -> com.emotionalleaves.gamelibrary.ui.screens.PlanScreen(state)
        Screen.SalePlan -> com.emotionalleaves.gamelibrary.ui.screens.SalePlanScreen(state)
        Screen.DealRadar -> com.emotionalleaves.gamelibrary.ui.screens.DealRadarScreen(state)
        Screen.News -> com.emotionalleaves.gamelibrary.ui.screens.NewsScreen(state)
        Screen.Insights -> com.emotionalleaves.gamelibrary.ui.screens.InsightsScreen(state)
        Screen.Feel -> com.emotionalleaves.gamelibrary.ui.screens.FeelScreen(state)
        Screen.Goals -> com.emotionalleaves.gamelibrary.ui.screens.GoalsScreen(state)
        is Screen.Memories -> com.emotionalleaves.gamelibrary.ui.screens.MemoriesScreen(state, screen.appid)
        is Screen.MemoryView -> com.emotionalleaves.gamelibrary.ui.screens.MemoryViewer(state, screen.appid, screen.id)
        Screen.GamerCard -> com.emotionalleaves.gamelibrary.ui.screens.GamerCardScreen(state)
        is Screen.Search -> com.emotionalleaves.gamelibrary.ui.screens.SearchEverythingScreen(state, screen.query)
        is Screen.Ask -> com.emotionalleaves.gamelibrary.ui.screens.AskScreen(state, screen.query)
        Screen.SmartCollections -> com.emotionalleaves.gamelibrary.ui.screens.SmartCollectionsScreen(state)
        is Screen.SmartCollection -> com.emotionalleaves.gamelibrary.ui.screens.SmartCollectionScreen(state, screen.id)
        is Screen.SmartEdit -> com.emotionalleaves.gamelibrary.ui.screens.SmartEditScreen(state, screen.id)
        Screen.StarCatch -> com.emotionalleaves.gamelibrary.ui.screens.StarCatchScreen(state)
        Screen.Room -> com.emotionalleaves.gamelibrary.ui.screens.RoomScreen(state)
        Screen.TrophyRoom -> com.emotionalleaves.gamelibrary.ui.screens.TrophyRoomScreen(state)
        Screen.Wrapped -> com.emotionalleaves.gamelibrary.ui.screens.WrappedScreen(state)
        Screen.StoreLogin -> com.emotionalleaves.gamelibrary.ui.screens.StoreLoginScreen(state)
    }
}

/** A place in the back stack: the screen on top (null: the tabs) and how deep it is. */
private data class NavEntry(val screen: Screen?, val depth: Int)

/** Remembers the last place shown, to tell going forward from going back. */
private class NavMemory {
    var last: NavEntry? = null
    var lastDir = Motion.Dir.None
    fun step(e: NavEntry) {
        val l = last
        lastDir = if (l == null) Motion.Dir.None else Motion.direction(l.depth, e.depth, l == e)
        last = e
    }
}

private val NavEase = tween<androidx.compose.ui.unit.IntOffset>(Motion.NAV_MS, easing = Motion.Settle)

/**
 * Opening a screen: it glides in a little from the right as it fades up, while the one behind drifts left and fades.
 * Going back is exactly the reverse. Calm visuals / Low-energy: a plain cross-fade. Animations off: none.
 */
private fun navTransition(from: NavEntry, to: NavEntry, motion: MotionLevel): ContentTransform {
    if (motion == MotionLevel.Off) return EnterTransition.None togetherWith ExitTransition.None
    if (motion == MotionLevel.Reduced || from.screen == Screen.Setup || to.screen == Screen.Setup)
        return fadeIn(tween(220)) togetherWith fadeOut(tween(160))
    val fadeUp = fadeIn(tween(Motion.NAV_MS - 80, delayMillis = 40, easing = Motion.Settle))
    val fadeAway = fadeOut(tween(Motion.NAV_MS - 160))
    return if (Motion.direction(from.depth, to.depth) == Motion.Dir.Back)
        ((slideInHorizontally(NavEase) { -it / 14 } + fadeUp) togetherWith (slideOutHorizontally(NavEase) { it / 7 } + fadeAway)).apply { targetContentZIndex = -1f }
    else (slideInHorizontally(NavEase) { it / 7 } + fadeUp) togetherWith (slideOutHorizontally(NavEase) { -it / 14 } + fadeAway)
}
