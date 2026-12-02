package com.emotionalleaves.gamelibrary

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

class MainActivity : ComponentActivity() {
    /** Set when the home-screen widget's Play button opened the app. */
    private val widgetPlay = androidx.compose.runtime.mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as GameLibraryApp
        if (savedInstanceState == null) widgetPlay.intValue = intent?.getIntExtra(com.emotionalleaves.gamelibrary.widget.EXTRA_PLAY_APPID, 0) ?: 0
        setContent {
            val scope = rememberCoroutineScope()
            val state = remember { AppState(this, app.repo, scope) }
            val play = widgetPlay.intValue
            LaunchedEffect(play) {
                if (play != 0) { state.stack.clear(); state.push(Screen.Play(null, play)); widgetPlay.intValue = 0 }
            }
            App(state, app)
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        widgetPlay.intValue = intent.getIntExtra(com.emotionalleaves.gamelibrary.widget.EXTRA_PLAY_APPID, 0)
    }
}

@Composable
fun App(state: AppState, app: GameLibraryApp) {
    LaunchedEffect(Unit) { startupWork(state, app) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeWork(state, app) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        state.scope.launch { com.emotionalleaves.gamelibrary.widget.PickWidget.refresh(app) }
        com.emotionalleaves.gamelibrary.ui.screens.installWhenAway(app)
    }
    AppTheme(state.palette) {
        BackHandler(enabled = state.stack.isNotEmpty() || state.tab != 0) { if (!state.pop()) state.tab = 0 }
        Box(Modifier.fillMaxSize()) {
            com.emotionalleaves.gamelibrary.ui.Nebula()
            val top = state.stack.lastOrNull()
            val needsSetup = !state.repo.hasAccount && top != Screen.Setup
            AnimatedContent(
                targetState = if (needsSetup) Screen.Setup else top,
                transitionSpec = {
                    if (targetState != null && (initialState == null || state.stack.size > 0)) (slideInHorizontally(tween(320)) { it / 3 } + fadeIn(tween(260))) togetherWith fadeOut(tween(180))
                    else fadeIn(tween(220)) togetherWith (slideOutHorizontally(tween(280)) { it / 3 } + fadeOut(tween(200)))
                },
                label = "nav",
            ) { screen ->
                when (screen) {
                    null -> Tabs(state, app)
                    is Screen.Game -> GameScreen(state, screen.appid)
                    is Screen.Group -> GroupScreen(state, screen.root, screen.group)
                    is Screen.Play -> PlayScreen(state, screen.mood, screen.appid)
                    Screen.Packs -> PacksScreen(state)
                    Screen.Binder -> BinderScreen(state)
                    Screen.Setup -> SetupScreen(state, app)
                    Screen.World -> WorldScreen(state)
                    Screen.Triage -> com.emotionalleaves.gamelibrary.ui.screens.TriageScreen(state)
                    Screen.Wrapped -> com.emotionalleaves.gamelibrary.ui.screens.WrappedScreen(state)
                    Screen.StoreLogin -> com.emotionalleaves.gamelibrary.ui.screens.StoreLoginScreen(state)
                }
            }
            Confetti(state.confetti)
            ToastHost(state)
            CelebrationHost(state)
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
    Row(
        Modifier.fillMaxWidth().background(p.surface.copy(alpha = 0.92f)).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceAround,
    ) {
        items.forEachIndexed { i, (icon, label) -> NavItem(icon, label, state.tab == i) { state.tab = i } }
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.clip(RoundedCornerShape(16.dp)).pressable(onClick).padding(horizontal = 6.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.clip(RoundedCornerShape(16.dp)).background(if (selected) p.accent.copy(alpha = 0.3f) else Color.Transparent)
                .padding(horizontal = 16.dp, vertical = 5.dp),
        ) { Icon(icon, label, tint = if (selected) Color.White else Muted, modifier = Modifier.size(24.dp)) }
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) Color.White else Muted)
    }
}
