package com.emotionalleaves.gamelibrary

import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.lifecycle.compose.LifecycleEventEffect
import com.emotionalleaves.gamelibrary.ui.AppState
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

    private fun readPlay(i: android.content.Intent?) {
        widgetPlay.intValue = i?.getIntExtra(com.emotionalleaves.gamelibrary.widget.EXTRA_PLAY_APPID, 0) ?: 0
        playMinutes.intValue = i?.getIntExtra(com.emotionalleaves.gamelibrary.notify.EXTRA_PLAY_MINUTES, 0) ?: 0
        if (playMinutes.intValue > 0) runCatching {
            com.emotionalleaves.gamelibrary.notify.Reminders.dismissFor(this, (application as GameLibraryApp).repo.db, widgetPlay.intValue)
        }
    }
    /** Set when a long-press app shortcut or a widget opened the app ("spin", "packs", "duel", "today", "advent", "journey", "plan"). */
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
                    sc("today", "Today's pick", R.drawable.sc_today), sc("search", "Search", R.drawable.sc_search), sc("spin", "Spin the wheel", R.drawable.sc_spin),
                    sc("showdown", "Showdown", R.drawable.sc_duel), sc("packs", com.emotionalleaves.gamelibrary.ui.screens.feature("packs").name, R.drawable.sc_packs),
                ).take(sm.maxShortcutCountPerActivity.coerceAtLeast(4))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as GameLibraryApp
        if (savedInstanceState == null) {
            readPlay(intent)
            shortcut.value = intent?.getStringExtra(EXTRA_OPEN)
        }
        // A system call that needn't hold up the first frame.
        kotlin.concurrent.thread(name = "gl-shortcuts") { publishShortcuts() }
        setContent {
            val scope = rememberCoroutineScope()
            val state = remember { AppState(this, app.repo, scope) }
            val play = widgetPlay.intValue
            LaunchedEffect(play) {
                if (play != 0) { state.stack.clear(); state.push(Screen.Play(null, play, playMinutes.intValue.takeIf { it > 0 })); widgetPlay.intValue = 0; playMinutes.intValue = 0 }
            }
            val sc = shortcut.value
            LaunchedEffect(sc) {
                if (sc == null) return@LaunchedEffect
                state.stack.clear(); state.tab = 0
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
                    "search" -> state.push(Screen.Search())
                }
                shortcut.value = null
            }
            App(state, app)
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        readPlay(intent)
        shortcut.value = intent.getStringExtra(EXTRA_OPEN)
    }
}

@Composable
fun App(state: AppState, app: GameLibraryApp) {
    LaunchedEffect(Unit) { startupWork(state, app) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeWork(state, app) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        state.scope.launch { com.emotionalleaves.gamelibrary.widget.PickWidget.refresh(app); com.emotionalleaves.gamelibrary.widget.BingoWidget.refresh(app); com.emotionalleaves.gamelibrary.widget.PetWidget.refresh(app); com.emotionalleaves.gamelibrary.widget.TodayWidget.refresh(app) }
        com.emotionalleaves.gamelibrary.ui.screens.installWhenAway(app)
        // A new app icon is applied once you've left (switching it while open can close the app); also repairs a bad state.
        state.scope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.emotionalleaves.gamelibrary.ui.AppIcons.applyPendingOrRepair(app, state.repo.db) } }
        com.emotionalleaves.gamelibrary.notify.Reminders.left(app)
    }
    AppTheme(state.palette, state.calm, state.brightness, systemBars = true) {
    androidx.compose.runtime.CompositionLocalProvider(com.emotionalleaves.gamelibrary.ui.screens.LocalCardSkin provides
        (com.emotionalleaves.gamelibrary.ui.screens.CARD_SKINS.firstOrNull { it.id == state.cardSkin } ?: com.emotionalleaves.gamelibrary.ui.screens.CARD_SKINS[0])) {
        BackHandler(enabled = state.stack.isNotEmpty() || state.tab != 0) { if (!state.pop()) state.tab = 0 }
        Box(Modifier.fillMaxSize()) {
            // The background pauses on screens that cover it and under pop-ups (no point animating what you can't see).
            com.emotionalleaves.gamelibrary.ui.Nebula(animate = state.celebrations.isEmpty() && state.quickGame == null &&
                state.stack.lastOrNull().let { it !is Screen.World && it !is Screen.Wrapped && it !is Screen.Packs && it !is Screen.Advent &&
                    it !is Screen.Sky && it !is Screen.StarCatch && it !is Screen.Room && it !is Screen.TrophyRoom && it !is Screen.Week && it !is Screen.Journey && it !is Screen.Game })
            val top = state.stack.lastOrNull()
            val needsSetup = !state.repo.hasAccount && top != Screen.Setup
            AnimatedContent(
                targetState = if (needsSetup) Screen.Setup else top,
                transitionSpec = {
                    // Forward: the new screen zooms up from slightly behind. Back: the old one sinks away.
                    if (targetState != null && (initialState == null || state.stack.size > 0))
                        (androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 420f), 0.9f) + slideInHorizontally(tween(320)) { it / 5 } + fadeIn(tween(220))) togetherWith
                            (androidx.compose.animation.scaleOut(tween(260), 0.96f) + fadeOut(tween(200)))
                    else (androidx.compose.animation.scaleIn(tween(260), 1.04f) + fadeIn(tween(220))) togetherWith
                        (androidx.compose.animation.scaleOut(tween(260), 0.88f) + slideOutHorizontally(tween(280)) { it / 4 } + fadeOut(tween(220)))
                },
                label = "nav",
            ) { screen ->
                when (screen) {
                    null -> Tabs(state, app)
                    is Screen.Game -> GameScreen(state, screen.appid)
                    is Screen.Group -> GroupScreen(state, screen.root, screen.group)
                    is Screen.Play -> PlayScreen(state, screen.mood, screen.appid, screen.minutes)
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
                    Screen.News -> com.emotionalleaves.gamelibrary.ui.screens.NewsScreen(state)
                    Screen.Insights -> com.emotionalleaves.gamelibrary.ui.screens.InsightsScreen(state)
                    is Screen.Search -> com.emotionalleaves.gamelibrary.ui.screens.SearchEverythingScreen(state, screen.query)
                    Screen.StarCatch -> com.emotionalleaves.gamelibrary.ui.screens.StarCatchScreen(state)
                    Screen.Room -> com.emotionalleaves.gamelibrary.ui.screens.RoomScreen(state)
                    Screen.TrophyRoom -> com.emotionalleaves.gamelibrary.ui.screens.TrophyRoomScreen(state)
                    Screen.Wrapped -> com.emotionalleaves.gamelibrary.ui.screens.WrappedScreen(state)
                    Screen.StoreLogin -> com.emotionalleaves.gamelibrary.ui.screens.StoreLoginScreen(state)
                }
            }
            Confetti(state.confetti)
            state.quickGame?.let { g -> com.emotionalleaves.gamelibrary.ui.screens.QuickActions(state, g) { state.quickGame = null } }
            ToastHost(state)
            CelebrationHost(state)
        }
    }
    }
}

@Composable
private fun Tabs(state: AppState, app: GameLibraryApp) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).statusBarsPadding()) {
            AnimatedContent(state.tab, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) }, label = "tab") { t ->
                when (t) {
                    0 -> TodayScreen(state)
                    1 -> LibraryScreen(state)
                    2 -> BinderScreen(state, asTab = true)
                    3 -> ProgressScreen(state)
                    else -> SettingsScreen(state, app)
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
    // A glowing pill slides under the selected tab.
    val pos = androidx.compose.animation.core.animateFloatAsState(state.tab.toFloat(),
        androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 380f), label = "tab")
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(p.surface.copy(alpha = 0.75f), p.surface.copy(alpha = 0.97f))))
            .navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        val w = maxWidth / items.size
        // Position read during layout only, so the slide doesn't recompose the bar every frame.
        val wPx = with(androidx.compose.ui.platform.LocalDensity.current) { w.toPx() }; val pillPx = with(androidx.compose.ui.platform.LocalDensity.current) { 64.dp.toPx() }
        val yPx = with(androidx.compose.ui.platform.LocalDensity.current) { 2.dp.roundToPx() }
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset((wPx * pos.value + (wPx - pillPx) / 2).toInt(), yPx) }.size(64.dp, 32.dp)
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
    LaunchedEffect(selected) {
        if (selected) { bounce.snapTo(0.7f); bounce.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 500f)) }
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
