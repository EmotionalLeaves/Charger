package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.spotlightTarget
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.domain.Gamify
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.Setup
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Avatar
import com.emotionalleaves.gamelibrary.ui.FitText
import com.emotionalleaves.gamelibrary.ui.GoldFill
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.LocalCoverSlot
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.LocalTilt
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.OverArt
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.coverSource
import com.emotionalleaves.gamelibrary.ui.openGame
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** How tall the art is for its width (the game page's proportions, so the cover's flight lands on the same shape). */
private const val ART_RATIO = 0.8f

/** How far the logo and Play reach up into the art's fade. */
private val ART_OVERLAP = 96.dp

/**
 * Today's pick, edge to edge: the game's art (its trailer on Wi-Fi) on a dark stage in its own colours, its logo, why
 * it was picked, one big Play, and two quiet ways out ("Something else", "Not this week"). Your level, Low-energy and
 * search ride along at the top. The stage stays dark in every mode, like the art it's made of.
 */
@Composable
internal fun TodayHero(
    state: AppState, pick: GameView?, reason: String?, mood: String?, level: Gamify.Level, running: RunningSession?, simple: Boolean,
    setupEmpty: Boolean, setup: String, onSimple: (Boolean) -> Unit, onAnother: () -> Unit, onSetup: (String) -> Unit, list: LazyListState,
    libraryEmpty: Boolean = true,
) {
    val stage = LocalStage.current
    val shape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().clip(shape).background(stage.ground)) {
        val artH = maxWidth * ART_RATIO
        val g = pick?.takeIf { !setupEmpty }
        if (g != null) StageArt(state, g, simple, list, Modifier.fillMaxWidth().height(artH))
        else StageGlow(Modifier.fillMaxWidth().height(artH))
        // The second colour glows up from the bottom corner over the art's fade too, so there's no seam where the art ends.
        Box(Modifier.matchParentSize().drawWithCache {
            val wash = Brush.radialGradient(listOf(stage.glow2.copy(alpha = 0.2f), Color.Transparent), Offset(size.width, size.height), size.width * 0.9f)
            onDrawBehind { drawRect(wash) }
        })
        OverArt {
            StageLayout(artH - ART_OVERLAP, {
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StageTopBar(state, level, simple, onSimple)
                    running?.let { RunningPill(state, it) }
                }
            }) {
                Column(Modifier.fillMaxWidth().padding(start = PAGE, end = PAGE, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when {
                        setupEmpty -> SetupEmptyStage(setup, onSetup)
                        g == null && libraryEmpty -> StageWaiting(state)
                        g == null -> StageResting(state)
                        // "Something else" fades the old pick's words into the new one's (a reload of the same game doesn't).
                        else -> {
                            val motionOff = com.emotionalleaves.gamelibrary.ui.LocalMotion.current == com.emotionalleaves.gamelibrary.ui.MotionLevel.Off
                            androidx.compose.animation.AnimatedContent(g to reason.orEmpty(), contentKey = { it.first.appid }, label = "pick",
                                transitionSpec = {
                                    (if (motionOff) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                                    else androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(280, delayMillis = 60)) togetherWith
                                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140))).using(null)
                                }) { (shown, why) ->
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { PickOnStage(state, shown, why, mood, onAnother) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Places [top] at the top and [bottom] at [bottomAt] (or just under [top], if that's lower). */
@Composable
private fun StageLayout(bottomAt: Dp, top: @Composable () -> Unit, bottom: @Composable () -> Unit) {
    Layout(contents = listOf(top, bottom)) { (t, b), c ->
        val loose = c.copy(minHeight = 0)
        val tp = t.first().measure(loose)
        val bp = b.first().measure(loose)
        val y = maxOf(bottomAt.roundToPx(), tp.height + 8.dp.roundToPx())
        layout(c.maxWidth, y + bp.height) { tp.place(0, 0); bp.place(0, y) }
    }
}

/** The art: drifting slowly (still in calm and Low-energy), against your phone's tilt and at half speed as the page scrolls. */
@Composable
private fun StageArt(state: AppState, g: GameView, simple: Boolean, list: LazyListState, modifier: Modifier) {
    val stage = LocalStage.current
    val tilt = LocalTilt.current
    val calm = LocalCalm.current
    val autoplay = remember { trailerAutoplayOk(state.context, state.repo.db) } && !simple
    // The cover flies from here into the game's page; a tap anywhere on the art opens it.
    Box(modifier.coverSource(g.appid, 0.dp, "today-hero").clipToBounds()
        .semantics { contentDescription = "Open ${g.name}"; role = Role.Button }
        .clickable(interactionSource = null, indication = null) { state.openGame(g.appid, "today-hero") }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            val off = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 0f
            translationY = off * 0.45f - tilt.value.y * 12.dp.toPx()
            translationX = -tilt.value.x * 18.dp.toPx()
            scaleX = 1.1f; scaleY = 1.1f
        }) {
            // The art goes over the trailer (which plays underneath the window, see TrailerLayer) and fades away to show it.
            val curtain = remember(g.appid) { TrailerCurtain() }
            KenBurns(Modifier.fillMaxSize().zIndex(1f).graphicsLayer { alpha = curtain.alpha }, still = autoplay || simple || calm) { m -> Landscape(g.appid, g.name, tintOf(g), m, showName = false) }
            if (autoplay) {
                val media by produceState(null as com.emotionalleaves.gamelibrary.data.Media?, g.appid) { value = null; value = state.repo.media(g.appid) }
                // Keyed by game, so a new pick gets a fresh player (and never the last pick's trailer).
                media?.trailers?.firstOrNull()?.let { androidx.compose.runtime.key(g.appid) { TrailerLayer(it.third, Modifier.fillMaxSize(), curtain) } }
            }
        }
        // Dark at the top for the status bar and the buttons; melting into the stage at the bottom, with the art's colour rising.
        Box(Modifier.fillMaxSize().drawWithCache {
            val top = Brush.verticalGradient(0f to Color(0x99000000), 0.3f to Color.Transparent)
            val bottom = Brush.verticalGradient(0.4f to Color.Transparent, 0.78f to stage.ground.copy(alpha = 0.78f), 1f to stage.ground)
            val wash = Brush.radialGradient(listOf(stage.glow.copy(alpha = 0.34f), Color.Transparent), Offset(size.width * 0.1f, size.height), size.width * 0.85f)
            onDrawBehind { drawRect(wash); drawRect(bottom); drawRect(top) }
        })
    }
}

/** No art (still syncing, or nothing suits the setup): the stage's own colours, softly lit. */
@Composable
private fun StageGlow(modifier: Modifier) {
    val stage = LocalStage.current
    Box(modifier.drawWithCache {
        val a = Brush.radialGradient(listOf(stage.glow.copy(alpha = 0.45f), Color.Transparent), Offset(size.width * 0.2f, size.height * 0.35f), size.width * 0.9f)
        val b = Brush.radialGradient(listOf(stage.glow2.copy(alpha = 0.3f), Color.Transparent), Offset(size.width * 0.95f, size.height * 0.1f), size.width * 0.7f)
        onDrawBehind { drawRect(a); drawRect(b) }
    })
}

@Composable
private fun StageTopBar(state: AppState, level: Gamify.Level, simple: Boolean, onSimple: (Boolean) -> Unit) {
    val stage = LocalStage.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // The chip takes what room it needs; the two buttons keep theirs at the end.
        Box(Modifier.weight(1f)) { LevelChip(state, level, Modifier) }
        SmokeButton(LOW_ENERGY, Modifier.semantics { selected = simple }, selected = simple, onClick = { onSimple(simple) }) {
            Icon(Icons.Rounded.SelfImprovement, null, tint = if (simple) stage.ground else Color.White, modifier = Modifier.size(22.dp))
        }
        // A white line icon like its two neighbours (the colourful 💬 emoji stood out from them).
        SmokeButton("Ask for a game", onClick = { state.push(Screen.Ask()) }) {
            Icon(Icons.Rounded.ChatBubbleOutline, null, tint = Color.White, modifier = Modifier.size(21.dp))
        }
        SmokeButton("Search everything", onClick = { state.push(Screen.Search("")) }) {
            Icon(Icons.Rounded.Search, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

/** Your level, slim: avatar in a thin gold ring of this level's XP, "Level 7", and a hairline bar. Opens Progress (long-press: your gamer card). */
@Composable
private fun LevelChip(state: AppState, level: Gamify.Level, modifier: Modifier) {
    Row(modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(24.dp)).background(Color(0x66000000))
        .semantics(mergeDescendants = true) { contentDescription = "Level ${level.level}, ${level.into} of ${level.needed} XP. Open Progress"; role = Role.Button }
        .pressable(onLongClick = { state.push(Screen.GamerCard) }) { state.tab = 3 }.padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val f = level.frac.coerceIn(0.02f, 1f)
        Box(Modifier.size(38.dp).drawBehind {
            val w = 2.5.dp.toPx()
            drawCircle(Color.White.copy(alpha = 0.18f), size.minDimension / 2 - w / 2, style = Stroke(w))
            drawArc(GoldFill, -90f, 360f * f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
        }, contentAlignment = Alignment.Center) { Avatar(state.repo.avatar, 30.dp) }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Level ${level.level}", color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Box(Modifier.width(64.dp).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxWidth(f).height(3.dp).background(GoldFill))
            }
        }
    }
}

/** The pick itself: genre, logo, why, Play, and the two quiet ways out. */
@Composable
private fun PickOnStage(state: AppState, g: GameView, reason: String, mood: String?, onAnother: () -> Unit) {
    // A planned game starts with the length you planned for it.
    val planned = state.repo.plans.openTodayCached().firstOrNull { it.appid == g.appid }?.minutes
    val minutes = planned ?: state.repo.db.int("session_minutes", 15)
    val pinned = g.appid in state.repo.db.intList("up_next")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(tintOf(g)))
        Text(if (pinned) "${g.group}  ·  Up next" else g.group, color = Color.White.copy(alpha = 0.82f), style = HomeType.meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    com.emotionalleaves.gamelibrary.ui.GameLogo(g.appid, g.name, Modifier.fillMaxWidth(), maxHeight = 92.dp, textStyle = HomeType.display)
    // Balanced lines, so the why never leaves one word ("most") alone on the second line.
    if (reason.isNotEmpty()) Text(reason, color = Color.White.copy(alpha = 0.78f), style = HomeType.body.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
        maxLines = 2, overflow = TextOverflow.Ellipsis)
    // Your next step in this game (Goals), if you've set one: in the art's own bright accent, which reads on the stage in every mode.
    val p = LocalPalette.current
    CompositionLocalProvider(LocalPalette provides p.copy(accent2 = LocalStage.current.glow2)) {
        PickNextStep(state, g.appid, Modifier.padding(end = 0.dp).offset(x = (-14).dp))
    }
    Spacer(Modifier.height(2.dp))
    Row(Modifier.spotlightTarget("today_play"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlayPill("Play", "$minutes min", "Play ${g.name} for $minutes minutes", Modifier.weight(1f)) { state.push(Screen.Play(mood, g.appid, planned)) }
        SmokeButton("Spin the wheel", diameter = 56.dp, onClick = { state.push(Screen.Play(mood, null)) }) { Text("🎡", fontSize = 24.sp) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietAction("Something else", Icons.Rounded.Refresh, Modifier.weight(1f), description = "Something else instead of ${g.name}", onClick = onAnother)
        // Not feeling it? Snooze it for a week, no guilt: it just won't be picked.
        QuietAction("Not this week", Icons.Rounded.Bedtime, Modifier.weight(1f), description = "Not this week: let ${g.name} rest for a week") {
            state.scope.launch(Dispatchers.IO) { state.repo.snooze(g.appid) }
            state.toast("Okay, ${g.name} rests for a week.") { state.scope.launch(Dispatchers.IO) { state.repo.unsnooze(g.appid) } }
        }
    }
}

/** The one big button: bright on the dark stage, ink in the stage's own colour. */
@Composable
internal fun PlayPill(label: String, detail: String?, description: String, modifier: Modifier = Modifier,
                      icon: androidx.compose.ui.graphics.vector.ImageVector? = Icons.Rounded.PlayArrow, onClick: () -> Unit) {
    val stage = LocalStage.current
    val ink = lerp(stage.ground, Color.Black, 0.35f)
    Row(modifier.height(56.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFFF8F7FC))
        .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = description }.pressable(onClick).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        // A ▶ only where it plays: "Show everything" and "Open your library" go somewhere instead.
        if (icon != null) { Icon(icon, null, tint = ink, modifier = Modifier.size(28.dp)); Spacer(Modifier.width(4.dp)) }
        FitText(label, style = HomeType.button, color = ink, minScale = 0.7f)
        if (detail != null) { Spacer(Modifier.width(8.dp)); FitText(detail, style = HomeType.meta.copy(fontSize = 14.sp), color = ink.copy(alpha = 0.6f), minScale = 0.7f) }
    }
}

/**
 * A quiet text button on the stage: 44dp tall, no fill until pressed, with a small line icon in the same white (the
 * old "↻" glyph and "💤" emoji came out at two different sizes and colours).
 */
@Composable
internal fun QuietAction(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, fill: Boolean = false,
                         description: String? = null, onClick: () -> Unit) {
    val ink = Color.White.copy(alpha = 0.88f)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp))
        .then(if (fill) Modifier.background(Color.White.copy(alpha = 0.06f)) else Modifier)
        .semantics(mergeDescendants = true) { role = Role.Button; if (description != null) contentDescription = description }.pressable(onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center) {
        // On a narrow phone with large text the words keep the room ("Something el…" otherwise); the icon steps aside.
        val roomy = maxWidth / LocalDensity.current.fontScale >= 140.dp
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (roomy) { Icon(icon, null, tint = ink, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
            FitText(text, style = MaterialTheme.typography.labelLarge, color = ink, minScale = 0.7f)
        }
    }
}

/** Nothing in the library suits this setup (yet): one kind line, one way out, in the pick's place. */
@Composable
private fun SetupEmptyStage(setup: String, onSetup: (String) -> Unit) {
    val m = Setup.mode(setup)
    Text(m.emoji, fontSize = 40.sp)
    Text(m.empty, color = Color.White, style = HomeType.body)
    PlayPill("Show everything", null, "Show everything", Modifier.fillMaxWidth(), icon = null) { onSetup(Setup.DESK) }
}

/** No games yet: says whether they're on their way (a sync is running) or how to bring them in (offline, or a first run). */
@Composable
private fun StageWaiting(state: AppState) {
    val syncing by state.repo.syncing.collectAsState()
    Text("🎮", fontSize = 40.sp)
    Text(if (syncing) "Fetching your games from Steam. Your pick shows up here in a moment."
        else "Once your library syncs, your pick shows up here. Pull down to sync now.",
        color = Color.White.copy(alpha = 0.82f), style = HomeType.body)
    Spacer(Modifier.height(24.dp))
}

/** Games, but none to pick (all finished, resting or snoozed): a kind line and one way on, not "once your library syncs". */
@Composable
private fun StageResting(state: AppState) {
    Text("🌙", fontSize = 40.sp)
    Text("Everything is finished or resting for now. That's allowed. Your whole library is a tap away.",
        color = Color.White.copy(alpha = 0.82f), style = HomeType.body)
    PlayPill("Open your library", null, "Open your library", Modifier.fillMaxWidth(), icon = null) { state.tab = 1 }
}

/** "Evening, Jade": the page's one big line under the pick, and the date. */
@Composable
internal fun Greeting(name: String, day: LocalDate = LocalDate.now(), hour: Int = LocalTime.now().hour) {
    // Read again whenever Today rebuilds (the day and hour are passed in), so a phone left open overnight isn't stuck on yesterday.
    val line = greetingLine(name, hour)
    val date = remember(day) { day.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM")) }
    Column(Modifier.padding(top = 6.dp).semantics(mergeDescendants = true) { heading() }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        FitText(line, style = HomeType.display, color = TextMain, maxLines = 2, minScale = 0.7f)
        Text(date, color = Muted, style = HomeType.meta)
    }
}

/** "Evening, Jade"; without a name, "Good evening" (and, after midnight, a softer "Hello, night owl" instead of "Good late night"). */
internal fun greetingLine(name: String, hour: Int): String {
    val part = when (hour) { in 5..11 -> "Morning"; in 12..16 -> "Afternoon"; in 17..23 -> "Evening"; else -> null }
    return when {
        name.isNotBlank() -> "${part ?: "Late night"}, ${name.trim()}"
        part == null -> "Hello, night owl"
        else -> "Good ${part.lowercase()}"
    }
}

/** A section heading on the home screens: the display face at section size, nothing above it. */
@Composable
internal fun HomeSection(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = HomeType.section, color = TextMain, modifier = Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (action != null && onAction != null) Text(action, color = homeLink(LocalPalette.current), style = MaterialTheme.typography.labelLarge, maxLines = 1,
            modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp)).semantics { role = Role.Button }.pressable(onAction)
                .wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 8.dp))
    }
}

/** What you've pinned and what you're in the middle of: a row of posters. */
@Composable
internal fun UpNextRow(state: AppState, list: List<Pair<GameView, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HomeSection("Up next", Modifier.padding(horizontal = PAGE), "Library") { state.tab = 1 }
        CompositionLocalProvider(LocalCoverSlot provides "today-upnext") {
            // Flings settle with a poster at the page's edge, never half a poster cut off.
            val row = androidx.compose.foundation.lazy.rememberLazyListState()
            LazyRow(state = row, contentPadding = PaddingValues(horizontal = PAGE), horizontalArrangement = Arrangement.spacedBy(12.dp),
                flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(row)) {
                items(list, key = { it.first.appid }, contentType = { "poster" }) { (g, label) -> PosterCard(state, g, label, 112.dp) }
            }
        }
    }
}

/**
 * A poster with its name and one line under it (shelves and rows). Tap opens the game (its poster flies into the page);
 * long-press for quick actions.
 */
@Composable
internal fun PosterCard(state: AppState, g: GameView, meta: String?, width: Dp, modifier: Modifier = Modifier) {
    val slot = LocalCoverSlot.current
    Column(modifier.width(width).pressable(onLongClick = { state.quickGame = g }) { state.openGame(g.appid, slot) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PosterArt(state, g, Modifier.fillMaxWidth())
        Column {
            Text(g.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (meta != null) Text(meta, color = Muted, style = HomeType.meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
