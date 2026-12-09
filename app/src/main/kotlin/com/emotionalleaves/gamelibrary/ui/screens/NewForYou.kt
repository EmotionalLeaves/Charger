package com.emotionalleaves.gamelibrary.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.BuildConfig
import com.emotionalleaves.gamelibrary.domain.Changelog
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.NewFeatures
import com.emotionalleaves.gamelibrary.domain.Setup
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Avatar
import com.emotionalleaves.gamelibrary.ui.Brightness
import com.emotionalleaves.gamelibrary.ui.Celebration
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.FitText
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.GoldFill
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LocalMotion
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.MotionLevel
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.Spotlight
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.readable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * ✨ New for you: after an update, one swipeable card per feature you haven't opened yet (at most six, most helpful
 * first), each with a small live preview drawn in the app's own style and one big "Try it" that goes straight there.
 * Discover features (Settings, Explore) replays it any time, starting from the list of everything with ✓ for what
 * you've tried. It replaces the changelog card after an update; the changelog is one tap away.
 */

/** The new features that aren't a place in [FEATURES]: their one name and emoji, and where "Try it" goes. */
private val EXTRAS: Map<String, Feature> = listOf(
    Feature("search", "🔎", "Search everything", "search find everything", inExplore = false) { it.push(Screen.Search()) },
    Feature("session", "⏱️", "Session mode", "session timer", inExplore = false) { s -> s.push(Screen.Play(null, bestGame(s)?.appid)) },
    Feature("gamepage", "🎬", "The new game page", "game page", inExplore = false) { s -> bestGame(s)?.let { s.push(Screen.Game(it.appid)) } ?: s.go(1) },
    Feature("light", "☀️", "Light mode", "light bright", inExplore = false) { s -> tryLight(s) },
    Feature("widgets", "📱", "Home-screen widgets", "widget home screen", inExplore = false) { s -> tryWidget(s) },
).associateBy { it.id }

/** "Try it" for widgets: ask the launcher to place today's pick on the home screen (Android 8+), or say where to find them. */
private fun tryWidget(state: AppState) {
    val ctx = state.context
    val mgr = android.appwidget.AppWidgetManager.getInstance(ctx)
    val pinned = runCatching {
        mgr.isRequestPinAppWidgetSupported &&
            mgr.requestPinAppWidget(android.content.ComponentName(ctx, com.emotionalleaves.gamelibrary.widget.PickWidgetReceiver::class.java), null, null)
    }.getOrDefault(false)
    state.toast(if (pinned) "📱 Your home screen will ask where to put it." else "📱 Long-press your home screen → Widgets → Game Library.")
}

/** A new feature's name, emoji and way in: from [FEATURES], or one of the few that live inside other screens. */
internal fun newFeature(id: String): Feature? = FEATURES.firstOrNull { it.id == id } ?: EXTRAS[id]

/** The game you're most likely to want: one you're playing, else the one you played last. */
private fun bestGame(state: AppState): GameView? {
    val games = state.repo.games.value
    return games.filter { it.status == "Playing" }.maxByOrNull { it.lastPlayed } ?: games.filter { it.lastPlayed > 0 }.maxByOrNull { it.lastPlayed } ?: games.firstOrNull()
}

/** "Try it" for light mode: it simply turns on, with Undo. */
private fun tryLight(state: AppState) {
    val before = state.brightness
    if (before == Brightness.LIGHT) { state.go(4); return }
    fun set(b: Brightness) { state.brightness = b; state.scope.launch(Dispatchers.IO) { state.repo.db.set(Brightness.SETTING, b.key) } }
    set(Brightness.LIGHT)
    state.toast("☀️ Light mode is on. Settings → Theme switches it back any time.") { set(before) }
}

/** "Try it": counts as found, and goes straight there (with a spotlight where the feature sits inside a screen). */
internal fun tryFeature(state: AppState, id: String) {
    state.discovery.open(id)
    if (id == "setup") Spotlight.requested = "today_setup"
    newFeature(id)?.open?.invoke(state)
}

/** Discover features: the showcase again, starting with everything new and ✓ for what you've tried. */
fun openDiscoverFeatures(state: AppState) {
    if (state.celebrations.any { it is Celebration.Showcase }) return
    val opened = state.discovery.opened
    val all = NewFeatures.unopened(emptySet(), BuildConfig.VERSION_NAME).map { it.id }.filter { newFeature(it) != null }
    state.celebrations += Celebration.Showcase(all.filter { it !in opened } + all.filter { it in opened }, replay = true)
}

/**
 * After an update (from [seenVersion]): queues the showcase if there are new features you haven't opened (true), so
 * the changelog card isn't shown on top of it. People who used features before this was tracked are credited from
 * what they've made. While a play session is running (a cold start from its notification or widget) or in Low-energy
 * mode it's held instead (also true: nothing else pops up), and shown on a later ordinary launch (see [startupWork]).
 */
internal suspend fun showcaseAfterUpdate(state: AppState, seenVersion: String, changes: List<Changelog.Entry>): Boolean {
    val db = state.repo.db
    val current = BuildConfig.VERSION_NAME
    val (last, inferred) = withContext(Dispatchers.IO) {
        val found = if (db.bool(NewFeatures.KEY_INFERRED)) emptySet() else runCatching {
            NewFeatures.inferOpened(mapOf(
                "goals" to state.repo.goals.all().isNotEmpty(),
                "memories" to (state.repo.memories.count() > 0),
                "smart" to (db.getJson(com.emotionalleaves.gamelibrary.data.SmartStore.KEY) != null),
                "card" to (db.getJson(com.emotionalleaves.gamelibrary.domain.GamerCard.KEY) != null),
                "sale" to (db.getJson(com.emotionalleaves.gamelibrary.data.SaleStore.KEY) != null),
                "deals" to (db.getJson(com.emotionalleaves.gamelibrary.data.DealStore.KEY) != null),
                "news" to db.strList(com.emotionalleaves.gamelibrary.data.NewsStore.SEEN).isNotEmpty(),
                "search" to db.strList("search_recent").isNotEmpty(),
                "light" to (db.str(Brightness.SETTING).let { it.isNotEmpty() && it != Brightness.DARK.key }),
                "setup" to db.str("play_setup").isNotEmpty(),
                "widgets" to runCatching {
                    val mgr = android.appwidget.AppWidgetManager.getInstance(state.context)
                    mgr.installedProviders.filter { it.provider.packageName == state.context.packageName }.any { mgr.getAppWidgetIds(it.provider).isNotEmpty() }
                }.getOrDefault(false),
            ))
        }.getOrDefault(emptySet())
        db.set(NewFeatures.KEY_INFERRED, true)
        val stored = db.strList(NewFeatures.KEY_OPENED).toSet()
        db.str(NewFeatures.KEY_SHOWCASE) to (found + stored)
    }
    state.discovery.addAll(inferred)
    val opened = inferred + state.discovery.opened
    val (sessionOpen, lowEnergy) = withContext(Dispatchers.IO) {
        (runCatching { com.emotionalleaves.gamelibrary.notify.PlaySessions.open(db) }.getOrNull() != null) to db.bool("simple_mode")
    }
    val from = seenVersion.ifEmpty { "0" }
    when (NewFeatures.showcaseNow(from, current, last, opened, sessionOpen, lowEnergy)) {
        NewFeatures.ShowcaseNow.NONE -> { withContext(Dispatchers.IO) { db.remove(NewFeatures.KEY_SHOWCASE_PENDING) }; return false }
        NewFeatures.ShowcaseNow.HOLD -> { withContext(Dispatchers.IO) { db.set(NewFeatures.KEY_SHOWCASE_PENDING, from) }; return true }
        NewFeatures.ShowcaseNow.SHOW -> {}
    }
    val ids = NewFeatures.forShowcase(opened, last, current).map { it.id }.filter { newFeature(it) != null }
    if (ids.isEmpty()) { withContext(Dispatchers.IO) { db.remove(NewFeatures.KEY_SHOWCASE_PENDING) }; return false }
    withContext(Dispatchers.IO) { db.set(NewFeatures.KEY_SHOWCASE, current); db.remove(NewFeatures.KEY_SHOWCASE_PENDING) }
    state.celebrations += Celebration.Showcase(ids, changes = changes)
    return true
}

/** A fresh install starts with everything already here: only features from later updates get a showcase. */
internal fun showcaseBaseline(state: AppState) {
    val db = state.repo.db
    if (db.str(NewFeatures.KEY_SHOWCASE).isEmpty()) db.set(NewFeatures.KEY_SHOWCASE, BuildConfig.VERSION_NAME)
}

/** Explore's way into Discover features: how many new things you haven't tried, one tap to see them. */
@Composable
internal fun DiscoverFeaturesRow(state: AppState) {
    val p = LocalPalette.current
    val all = remember { NewFeatures.unopened(emptySet(), BuildConfig.VERSION_NAME).filter { newFeature(it.id) != null } }
    val left = all.count { it.id !in state.discovery.opened }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
        .background(Brush.horizontalGradient(listOf(p.accent.copy(alpha = if (p.light) 0.16f else 0.3f), p.accent2.copy(alpha = if (p.light) 0.10f else 0.16f))))
        .border(1.dp, p.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
        .semantics(mergeDescendants = true) { role = androidx.compose.ui.semantics.Role.Button }.pressable { openDiscoverFeatures(state) }
        .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("✨", fontSize = 26.sp)
        Column(Modifier.weight(1f)) {
            Text("Discover features", color = TextMain, style = MaterialTheme.typography.titleSmall)
            Text(if (left > 0) "$left new thing${if (left > 1) "s" else ""} you haven't tried yet" else "You've tried everything new ✓",
                color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Text("›", color = TextMain, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun NewForYou(state: AppState, c: Celebration.Showcase) {
    val p = LocalPalette.current
    val full = LocalMotion.current == MotionLevel.Full
    val scope = rememberCoroutineScope()
    val list = if (c.replay) 1 else 0
    val pager = rememberPagerState { c.ids.size + list }
    val opened = state.discovery.opened
    fun close() { state.celebrations.remove(c) }
    fun seeChanges() {
        close()
        if (c.changes.isNotEmpty()) state.celebrations += Celebration.WhatsNew(c.changes)
        else state.scope.launch {
            val log = withContext(Dispatchers.IO) { runCatching { state.context.assets.open("changelog.md").bufferedReader().readText() }.getOrDefault("") }
            val all = Changelog.parse(log).take(8)
            if (all.isNotEmpty()) state.celebrations += Celebration.WhatsNew(all, lately = true)
        }
    }
    BackHandler { close() }
    val enter = remember(c) { Animatable(if (full) 0f else 1f) }
    LaunchedEffect(c) { if (full) enter.animateTo(1f, tween(420, easing = com.emotionalleaves.gamelibrary.ui.Motion.Settle)) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value }.drawWithCache {
        val a = Brush.radialGradient(listOf(p.accent.copy(alpha = if (p.light) 0.14f else 0.28f), Color.Transparent), Offset(size.width * 0.15f, size.height * 0.1f), size.maxDimension * 0.7f)
        val b = Brush.radialGradient(listOf(p.accent2.copy(alpha = if (p.light) 0.12f else 0.18f), Color.Transparent), Offset(size.width, size.height * 0.85f), size.maxDimension * 0.6f)
        onDrawBehind { drawRect(p.bg); drawRect(a); drawRect(b) }
    }.pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().systemBarsPadding().graphicsLayer { translationY = (1f - enter.value) * 32.dp.toPx() }) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (c.replay) "✨ Discover features" else "✨ New for you", color = TextMain, style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f).semantics { heading() }, maxLines = 2)
                TextButton(::close, Modifier.heightIn(min = 48.dp)) { Text(if (c.replay) "Close" else "Later", color = Muted, style = MaterialTheme.typography.labelLarge) }
            }
            val fresh = c.ids.count { it !in opened }
            Text(when {
                c.replay -> "Everything from recent updates. ✓ marks what you've tried."
                fresh == 1 -> "One thing from recent updates you haven't tried yet."
                else -> "${c.ids.size} things from recent updates you haven't tried yet. Swipe through; try one if you like."
            }, color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(14.dp))
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = 12.dp,
                key = { if (it < list) "list" else c.ids[it - list] }) { page ->
                val pageFx = Modifier.graphicsLayer {
                    if (full) {
                        val off = kotlin.math.abs((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                        val k = 1f - off * 0.06f
                        scaleX = k; scaleY = k; alpha = 1f - off * 0.35f
                    }
                }
                if (page < list) OverviewPage(state, c.ids, opened, pageFx, onPick = { i -> scope.launch { if (full) pager.animateScrollToPage(i + list) else pager.scrollToPage(i + list) } },
                    onChanges = ::seeChanges)
                else {
                    val id = c.ids[page - list]
                    FeatureCard(state, id, id in opened, live = full && pager.settledPage == page, modifier = pageFx) { close(); tryFeature(state, id) }
                }
            }
            Dots(pager, Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp))
            TextButton(::seeChanges, Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 12.dp).heightIn(min = 48.dp).padding(bottom = 4.dp)) {
                FitText("📜 See everything that changed", color = Muted, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, minScale = 0.6f)
            }
        }
    }
}

@Composable
private fun Dots(pager: PagerState, modifier: Modifier) {
    val p = LocalPalette.current
    val n = pager.pageCount
    if (n < 2) return
    Row(modifier.semantics { contentDescription = "Card ${pager.currentPage + 1} of $n" }, horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        repeat(n) { i ->
            val on = pager.currentPage == i
            Box(Modifier.height(6.dp).width(if (on) 18.dp else 6.dp).clip(CircleShape).background(if (on) p.accent2 else TextMain.copy(alpha = 0.22f)))
        }
    }
}

private val CARD = RoundedCornerShape(28.dp)

@Composable
private fun cardLook(): Modifier {
    val p = LocalPalette.current
    return Modifier.clip(CARD).background(Brush.verticalGradient(listOf(p.cardHi, p.card)))
        .border(1.dp, if (p.light) p.line.copy(alpha = 0.7f) else p.accent.copy(alpha = 0.35f), CARD)
}

@Composable
private fun FeatureCard(state: AppState, id: String, tried: Boolean, live: Boolean, modifier: Modifier, onTry: () -> Unit) {
    val f = newFeature(id) ?: return
    val pitch = NewFeatures.pitch(id)
    Column(modifier.fillMaxSize().then(cardLook())) {
        // Tall phones give the preview more room; everything sits in the middle, and scrolls when there isn't enough.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val previewH = (maxHeight * 0.48f).coerceIn(176.dp, 300.dp)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            Preview(state, id, live, previewH)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(f.emoji, fontSize = 28.sp)
                Text(f.name, color = TextMain, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).semantics { heading() })
            }
            pitch?.let { Text(it.pitch, color = Muted, style = MaterialTheme.typography.bodyLarge) }
            if (tried) Text("✓ You've tried this", color = Green, style = MaterialTheme.typography.labelLarge)
        }
        }
        PrimaryButton(if (tried) "Open it" else "Try it", Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 18.dp), onClick = onTry)
    }
}

/** Discover features' first page: everything new, ✓ for what you've tried; tap one to see its card. */
@Composable
private fun OverviewPage(state: AppState, ids: List<String>, opened: Set<String>, modifier: Modifier, onPick: (Int) -> Unit, onChanges: () -> Unit) {
    val p = LocalPalette.current
    val db = state.repo.db
    val tipsOff = rememberIO(state.repo.version.value, false) { db.bool(NewFeatures.KEY_TIPS_OFF) }.value
    Column(modifier.fillMaxSize().then(cardLook()).verticalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
        val tried = ids.count { it in opened }
        Text("You've tried $tried of ${ids.size}", color = Muted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
        ids.forEachIndexed { i, id ->
            val f = newFeature(id) ?: return@forEachIndexed
            val done = id in opened
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics(mergeDescendants = true) { role = androidx.compose.ui.semantics.Role.Button }
                .pressable { onPick(i) }.padding(horizontal = 18.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(f.emoji, fontSize = 22.sp)
                Column(Modifier.weight(1f)) {
                    Text(f.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    NewFeatures.pitch(id)?.let { Text("Added in ${it.addedIn}", color = Muted, style = MaterialTheme.typography.labelSmall) }
                }
                if (done) Text("✓", color = Green, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { contentDescription = "Tried" })
                else Text("New", color = com.emotionalleaves.gamelibrary.ui.OnGold, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Gold).padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
        if (tipsOff) TextButton({
            state.scope.launch(Dispatchers.IO) { db.set(NewFeatures.KEY_TIPS_OFF, false); db.setStrs(NewFeatures.KEY_TIPS_SEEN, emptyList()); state.repo.bump() }
            state.toast("💡 Tips are back: one small one now and then on new screens.")
        }, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) { Text("💡 Show tips on new screens again", color = readable(p.accent2), style = MaterialTheme.typography.labelLarge) }
        Spacer(Modifier.height(4.dp))
    }
}

// ---------------------------------------------------------------------------------------------- previews

/** A slow 0..1..0 wave for a preview's one small motion (none in Calm visuals or Low-energy: then it rests at [still]). */
@Composable
private fun wave(live: Boolean, ms: Int = 2600, still: Float = 1f): State<Float> {
    if (!live) return remember { androidx.compose.runtime.mutableFloatStateOf(still) }
    return rememberInfiniteTransition(label = "preview").animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Reverse), label = "w")
}

@Composable
private fun Preview(state: AppState, id: String, live: Boolean, height: androidx.compose.ui.unit.Dp) {
    val p = LocalPalette.current
    val games = remember(state.repo.games.value) {
        val all = state.repo.games.value
        (all.sortedByDescending { it.playtime }.take(8)).ifEmpty { all.take(8) }
    }
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(20.dp))
        .background(Brush.verticalGradient(listOf(p.surface, p.bg))).border(1.dp, p.line.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
        .drawWithCache {
            val glow = Brush.radialGradient(listOf(p.accent.copy(alpha = if (p.light) 0.10f else 0.22f), Color.Transparent), Offset(size.width * 0.85f, 0f), size.maxDimension * 0.8f)
            onDrawBehind { drawRect(glow) }
        }
        .semantics { contentDescription = "Preview" }.padding(14.dp), contentAlignment = Alignment.Center) {
        val name = { i: Int -> games.getOrNull(i)?.name ?: listOf("Hollow Knight", "Stardew Valley", "Hades", "Celeste")[i % 4] }
        when (id) {
            "ask" -> AskPreview(remember(games) { val calm = setOf("Cozy", "Relaxing", "Farming Sim", "Life Sim", "Casual")
                state.repo.games.value.firstOrNull { g -> g.tags.any { it in calm } } ?: games.firstOrNull() }, live)
            "goals" -> GoalsPreview(name(0), live)
            "memories" -> MemoriesPreview(games, wave(live, 3200, 0.5f))
            "session" -> SessionPreview(name(0), live)
            "search" -> SearchPreview(name(0), name(1), live)
            "smart" -> SmartPreview(games, live)
            "setup" -> SetupPreview(games)
            "insights" -> InsightsPreview(live)
            "feel" -> FeelPreview(name(1), name(0), wave(live, 3400, 1f))
            "gamepage" -> GamePagePreview(games.firstOrNull(), name(0))
            "card" -> CardPreview(state, games, live)
            "news" -> NewsPreview(name(0), name(1))
            "light" -> LightPreview()
            "widgets" -> WidgetsPreview(games.firstOrNull(), name(0))
            "year" -> YearPreview(games, live)
            "sale" -> SalePreview(live)
            "deals" -> DealsPreview()
            "discover" -> PricePreview()
            else -> Text(newFeature(id)?.emoji ?: "✨", fontSize = 56.sp, modifier = Modifier.align(Alignment.Center))
        }
    }
}

@Composable
private fun Label(text: String, color: Color = Muted) = Text(text, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun AskPreview(g: GameView?, live: Boolean) {
    val p = LocalPalette.current
    val blink = wave(live, 600)
    val caret = p.accent2
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // What you said, as a bubble, with what it understood as chips under it.
        Row(Modifier.align(Alignment.End).clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)).background(p.accent.copy(alpha = if (p.light) 0.18f else 0.35f))
            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("something cozy for 30 minutes", color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false))
            Box(Modifier.padding(start = 2.dp).width(2.dp).height(16.dp).graphicsLayer { alpha = if (blink.value > 0.5f) 1f else 0.15f }.background(caret))
        }
        Label("⏱ 30 min  ·  cozy", readable(p.accent2))
        if (g != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Cover(g.appid, g.name, Modifier.width(36.dp).height(50.dp), radius = 6.dp)
            Column(Modifier.weight(1f)) {
                Text(g.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Label("Cozy, and easy to stop in half an hour")
            }
            Text("▶", color = Color.White, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(CircleShape).background(p.accent).padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun GoalsPreview(game: String, live: Boolean) {
    val p = LocalPalette.current
    val t = wave(live, 1800)
    val green = Green
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("🎯 $game", readable(p.accent2))
        Text("Your next step: find the key behind the waterfall", color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        listOf("Talk to the old map maker" to true, "Try the new weapon" to false).forEach { (g, done) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(20.dp).drawBehind {
                    drawCircle(green.copy(alpha = 0.6f), size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                    if (done) drawCircle(green, (size.minDimension / 2 - 4.dp.toPx()) * (0.75f + 0.25f * t.value))
                })
                Text(g, color = if (done) Muted else TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (done) TextDecoration.LineThrough else null)
            }
        }
    }
}

@Composable
private fun SessionPreview(game: String, live: Boolean) {
    val p = LocalPalette.current
    val t = wave(live, 6000, 0.5f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val ring = minOf(maxHeight, maxWidth * 0.46f)
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(ring), contentAlignment = Alignment.Center) {
            val a = p.accent; val b = p.accent2; val track = p.line
            Canvas(Modifier.fillMaxSize()) {
                val w = 8.dp.toPx()
                drawCircle(track.copy(alpha = 0.6f), size.minDimension / 2 - w / 2, style = Stroke(w))
                drawArc(Brush.sweepGradient(listOf(a, b, a)), -90f, 360f * (0.58f + 0.08f * t.value), false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w),
                    style = Stroke(w, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("18:24", color = TextMain, style = MaterialTheme.typography.titleLarge)
                Text("left", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label(game, readable(p.accent2))
            Text("This session: beat the next boss", color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Label("✏️ Jot something")
            Label("🌿 Gentle check-ins")
        }
    }
    }
}

@Composable
private fun SearchPreview(a: String, b: String, live: Boolean) {
    val p = LocalPalette.current
    val blink = wave(live, 600)
    val caret = p.accent2
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(19.dp)).background(p.card).border(1.dp, p.line.copy(alpha = 0.6f), RoundedCornerShape(19.dp))
            .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🔎", fontSize = 14.sp)
            Text("boss", color = TextMain, style = MaterialTheme.typography.bodyMedium)
            Box(Modifier.width(2.dp).height(18.dp).graphicsLayer { alpha = if (blink.value > 0.5f) 1f else 0.15f }.background(caret))
        }
        Label("🎮  $a")
        Label("📝  Notes · “stuck on the boss in $b…”")
        Label("🏅  Achievements · Boss slayer")
    }
}

@Composable
private fun SmartPreview(games: List<GameView>, live: Boolean) {
    val t = wave(live, 7000, 0.5f)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("⏱️ Short & sweet" to 0, "🛋️ Cozy evenings" to 3).forEach { (title, from) ->
            Label(title, TextMain)
            Row(Modifier.graphicsLayer { translationX = (t.value - 0.5f) * (if (from == 0) 10f else -10f) * density }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(5) { i ->
                    val g = games.getOrNull((from + i) % games.size.coerceAtLeast(1))
                    if (g != null) Cover(g.appid, g.name, Modifier.width(36.dp).height(50.dp), radius = 6.dp)
                    else Box(Modifier.width(36.dp).height(50.dp).clip(RoundedCornerShape(6.dp)).background(LocalPalette.current.cardHi))
                }
            }
        }
    }
}

@Composable
private fun SetupPreview(games: List<GameView>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Label("How are you playing?")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Setup.MODES.take(3).forEach { m -> Chip(m.pill, m.key == Setup.SOFA) { } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            games.take(3).forEach { g -> Cover(g.appid, g.name, Modifier.width(30.dp).height(42.dp), radius = 5.dp) }
            Label("  fit the sofa today")
        }
    }
}

@Composable
private fun InsightsPreview(live: Boolean) {
    val p = LocalPalette.current
    val grow = remember { Animatable(if (live) 0f else 1f) }
    LaunchedEffect(live) { if (live) grow.animateTo(1f, tween(900, easing = com.emotionalleaves.gamelibrary.ui.Motion.Settle)) else grow.snapTo(1f) }
    val a = p.accent; val b = p.accent2; val empty = p.line
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("📊 When you play")
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val cols = 14; val rows = 7
            val gap = 3.dp.toPx()
            val cell = minOf((size.width * 0.62f - gap * (cols - 1)) / cols, (size.height - gap * (rows - 1)) / rows)
            val top = (size.height - rows * cell - (rows - 1) * gap) / 2
            for (x in 0 until cols) for (y in 0 until rows) {
                val v = ((x * 7 + y * 13 + x * y) % 10) / 10f
                drawRoundRect(if (v < 0.35f) empty.copy(alpha = 0.5f) else a.copy(alpha = (0.25f + v * 0.75f) * grow.value.coerceAtLeast(0.2f)),
                    Offset(x * (cell + gap), top + y * (cell + gap)), Size(cell, cell), CornerRadius(2.dp.toPx()))
            }
            val left = size.width * 0.68f
            val bars = listOf(0.4f, 0.75f, 0.55f, 1f, 0.3f)
            val bw = (size.width - left - gap * 4) / 5
            bars.forEachIndexed { i, h ->
                val hh = size.height * h * grow.value
                drawRoundRect(b, Offset(left + i * (bw + gap), size.height - hh), Size(bw, hh), CornerRadius(3.dp.toPx()))
            }
        }
    }
}

/** 🌤️ One plain sentence and two before ○ → ● after lines (the after dots drift gently out and back). */
@Composable
private fun FeelPreview(a: String, b: String, t: State<Float>) {
    val p = LocalPalette.current
    val track = p.line; val soft = Muted; val lift = readable(p.accent2); val card = p.card
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("🌤️ $a usually leaves you feeling better — 5 of 6 times", color = TextMain, style = MaterialTheme.typography.bodyMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        listOf(Triple(a, 2.2f, 4.1f), Triple(b, 2.8f, 3.6f)).forEach { (n, before, after) ->
            Label(n)
            Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                val r = 5.dp.toPx(); val left = r; val right = size.width - r; val cy = size.height / 2
                fun x(v: Float) = left + (v - 1f) / 4f * (right - left)
                drawLine(track.copy(alpha = 0.6f), Offset(left, cy), Offset(right, cy), 2.dp.toPx(), StrokeCap.Round)
                val xb = x(before); val xa = xb + (x(after) - xb) * (0.75f + 0.25f * t.value)
                drawLine(lift.copy(alpha = 0.55f), Offset(xb, cy), Offset(xa, cy), 3.dp.toPx(), StrokeCap.Round)
                drawCircle(card, r, Offset(xb, cy)); drawCircle(soft, r - 1.dp.toPx(), Offset(xb, cy), style = Stroke(2.dp.toPx()))
                drawCircle(lift, r, Offset(xa, cy))
            }
        }
        Label("🛋️ Comfort games for low days")
    }
}

@Composable
private fun GamePagePreview(g: GameView?, name: String) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(12.dp))) {
            if (g != null) Cover(g.appid, g.name, Modifier.fillMaxSize(), wide = true, radius = 12.dp)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0D0A22)))))
            Row(Modifier.align(Alignment.BottomStart).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text("▶ Play", color = Color(0xFF1A1033), style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White).padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.card).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Overview", "Achievements", "News", "Goals").forEachIndexed { i, t ->
                FitText(t, color = if (i == 0) TextMain else Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (i == 0) p.accent.copy(alpha = 0.3f) else Color.Transparent).padding(vertical = 5.dp),
                    textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun CardPreview(state: AppState, games: List<GameView>, live: Boolean) {
    val p = LocalPalette.current
    val t = wave(live, 3200, 0.3f)
    val level by rememberIO(Unit, 0) { state.repo.progress.level().level }
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxHeight().aspectRatio(0.7f).clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(p.accentDeep, p.accent, p.accent2)))
            .drawBehind {
                // The foil: a soft band of light that drifts across (still in Calm visuals).
                val x = size.width * (-0.3f + 1.6f * t.value)
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent), Offset(x - 40f, 0f), Offset(x + 40f, size.height)))
            }.padding(10.dp)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Avatar(state.repo.avatar, 30.dp)
                Text(state.repo.persona.ifEmpty { "You" }, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Cozy evening explorer", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, maxLines = 2)
            }
            Box(Modifier.align(Alignment.BottomEnd).size(26.dp).clip(CircleShape).background(GoldFill), contentAlignment = Alignment.Center) {
                Text(if (level > 0) "$level" else "★", color = Color(0xFF1A1033), style = MaterialTheme.typography.labelMedium)
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            games.take(3).forEachIndexed { i, g ->
                Cover(g.appid, g.name, Modifier.width(44.dp).height(62.dp).graphicsLayer { rotationZ = (i - 1) * 12f; translationX = (i - 1) * 26.dp.toPx() }, radius = 6.dp)
            }
        }
    }
}

@Composable
private fun NewsPreview(a: String, b: String) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(Triple("BIG UPDATE", a, "A free update with new things to find"), Triple("EVENT", b, "An anniversary weekend, this Saturday")).forEach { (k, g, t) ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(k, color = com.emotionalleaves.gamelibrary.ui.OnGold, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (k == "EVENT") p.accent2 else Gold).padding(horizontal = 6.dp, vertical = 2.dp))
                Column(Modifier.weight(1f)) {
                    Label(g, readable(p.accent2))
                    Text(t, color = TextMain, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun LightPreview() {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(Triple("🌙 Dark", Color(0xFF0D0A22), Color(0xFF1E1844)), Triple("☀️ Light", Color(0xFFF6F4FB), Color.White), Triple("⚫ Black", Color.Black, Color(0xFF15131F)))
            .forEach { (label, bg, card) ->
                val ink = if (bg.red > 0.5f) Color(0xFF1A1033) else Color.White
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(bg).border(1.dp, ink.copy(alpha = 0.15f), RoundedCornerShape(12.dp)).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FitText(label, color = ink, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    repeat(3) { i -> Box(Modifier.fillMaxWidth(if (i == 2) 0.6f else 1f).height(18.dp).clip(RoundedCornerShape(6.dp)).background(card)) }
                }
            }
    }
}

@Composable
private fun WidgetsPreview(game: GameView?, name: String) {
    val p = LocalPalette.current
    // A little home screen: the pick widget (art-coloured), and the next-step widget beside it.
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1.4f).fillMaxHeight().clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.9f), p.accent2.copy(alpha = 0.7f), Color(0xFF120E2A)))).padding(10.dp)) {
            Column(Modifier.align(Alignment.BottomStart), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FitText(game?.name ?: name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Box(Modifier.clip(CircleShape).background(Color.White).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("▶ Play", color = Color(0xFF120E2A), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.surface).border(1.dp, p.line.copy(alpha = 0.5f), RoundedCornerShape(18.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Label("🎯 Next step")
                Text("☐ Find the 3rd key", color = TextMain, style = MaterialTheme.typography.labelMedium, maxLines = 2)
            }
            Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.surface).border(1.dp, p.line.copy(alpha = 0.5f), RoundedCornerShape(18.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Label("⏱️ Session")
                Text("24:10", color = TextMain, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun YearPreview(games: List<GameView>, live: Boolean) {
    val p = LocalPalette.current
    val hours = remember(games) { games.sumOf { it.playtime } / 60 }
    val t = wave(live, 2400, 1f)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label("🎞️ Your year in games")
        Text(if (hours > 0) "$hours hours" else "Your story", color = TextMain, style = MaterialTheme.typography.headlineMedium)
        Label("…and the game that surprised you most", Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(6) { i -> Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (i < 2) p.accent2 else TextMain.copy(alpha = 0.2f))
                .graphicsLayer { alpha = if (i == 1) 0.5f + 0.5f * t.value else 1f }) }
        }
    }
}

@Composable
private fun SalePreview(live: Boolean) {
    val p = LocalPalette.current
    val grow = remember { Animatable(if (live) 0f else 0.62f) }
    LaunchedEffect(live) { if (live) grow.animateTo(0.62f, tween(900)) else grow.snapTo(0.62f) }
    val a = p.accent; val track = p.line
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("🏷️ Your shortlist for the next sale")
        listOf("The one you keep looking at" to "−40%", "A short cozy one" to "−60%").forEach { (n, d) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(n, color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(d, color = Green, style = MaterialTheme.typography.labelLarge)
            }
        }
        Label("Budget: $25 · $15.50 planned")
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).drawBehind {
            drawRect(track.copy(alpha = 0.6f)); drawRect(a, size = Size(size.width * grow.value, size.height))
        })
    }
}

@Composable
private fun PricePreview() {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Steam", color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text("$14.99", color = Muted, style = MaterialTheme.typography.titleMedium, textDecoration = TextDecoration.LineThrough)
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Green.copy(alpha = 0.14f)).border(1.dp, Green.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Instant Gaming", color = TextMain, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text("$9.04", color = Green, style = MaterialTheme.typography.titleMedium)
        }
        Label("Only shown when it's really cheaper. Steam stays one tap away.", readable(p.accent2))
    }
}
