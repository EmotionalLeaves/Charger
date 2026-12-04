package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.GoldFill
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.PlanStore
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Logic
import com.emotionalleaves.gamelibrary.domain.Plan
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LocalCalm
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.Soft
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.random.Random

/** Pays any kept-plan XP that's due (off the main thread), whenever something changes. */
@Composable
private fun ClaimKeptPlans(state: AppState) {
    // Settled: a burst of changes checks once, not once per change.
    val version = rememberSettledVersion(state.repo)
    LaunchedEffect(version) {
        val r = withContext(Dispatchers.IO) { state.repo.plans.claimKept(state.repo.gameMap()) }
        if (!r.isEmpty) state.reward(r)
    }
}

/** The Play plan: a gentle week planner. Plans are ideas, never debts; ones that don't happen quietly slide off. */
@Composable
fun PlanScreen(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val games by repo.games.collectAsState()
    val today = LocalDate.now()   // not remembered: stays right past midnight
    var weekOffset by rememberSaveable { mutableStateOf(0) }
    val weekStart = Plan.weekStart(today).plusWeeks(weekOffset.toLong())
    val view by rememberIO(version to weekOffset, null as PlanStore.View?) { repo.plans.view(weekStart, today) }
    val slipped by rememberIO(version, null as Plan.Item?) { repo.plans.slipped(today) }
    var adding by remember { mutableStateOf<LocalDate?>(null) }
    var editing by remember { mutableStateOf<Plan.Item?>(null) }
    var planning by remember { mutableStateOf(false) }
    val gm = remember(games) { games.associateBy { it.appid } }
    val p = LocalPalette.current
    ClaimKeptPlans(state)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenBar(state, feature("plan").title)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item("head") { WeekHeader(view, weekOffset, today) { weekOffset = it } }
                item("remind") { Glass(padding = 12.dp) { RemindToggle(state) } }
                val sl = slipped
                if (weekOffset == 0 && sl != null && gm[sl.appid] != null) item("slip") { SlipCard(state, sl, gm.getValue(sl.appid), today) }
                val v = view
                if (v != null) {
                    val shown = Plan.visible(v.items, today, v.played)
                    items(Plan.days(weekStart), key = { it.toString() }) { d ->
                        DayRow(d, today, Plan.onDay(shown, d), gm, v::kept, onAdd = { adding = d }, onOpen = { editing = it })
                    }
                    item("auto") {
                        val left = Plan.days(weekStart).count { d -> !d.isBefore(today) && v.items.none { it.date == d } }
                        Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (left > 0) PrimaryButton(if (planning) "Planning…" else "✨ Plan my week for me", Modifier.fillMaxWidth(), enabled = !planning) {
                                // One at a time: a quick second tap found the days already filled and answered "Nothing to suggest yet".
                                if (planning) return@PrimaryButton
                                planning = true
                                state.scope.launch {
                                    val added = try {
                                        withContext(Dispatchers.IO) { repo.plans.autoPlan(weekStart, state.cloudFilter(repo.games.value), repo.snoozed(), today).also { repo.bump() } }
                                    } finally { planning = false }
                                    if (added.isEmpty()) state.toast("Nothing to suggest yet. Once your library syncs, I can plan for you.")
                                    else {
                                        state.sfx.play("chime", 0.4f)
                                        state.toast("Planned ${added.size} gentle session${if (added.size == 1) "" else "s"}. Change anything you like.") {
                                            state.scope.launch(Dispatchers.IO) { repo.plans.undo(added); repo.bump() }
                                        }
                                    }
                                }
                            }
                            Text(
                                if (left > 0) "Fills a few evenings and the weekend, with rest days in between. Tap any plan to change it."
                                else "Tap a plan to change its length, time or day.",
                                color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                            )
                            Text("Plans are just ideas. If one doesn't happen, it simply slides off. 🌿", color = Muted, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        adding?.let { d ->
            PickSheet(state, d, today, view?.items.orEmpty(), onClose = { adding = null })
        }
        editing?.let { it -> gm[it.appid]?.let { g -> EditSheet(state, it, g, today, view, onClose = { editing = null }) } }
    }
}

// ------------------------------------------------------------------ header with the soft progress ring

@Composable
private fun WeekHeader(v: PlanStore.View?, weekOffset: Int, today: LocalDate, onWeek: (Int) -> Unit) {
    val p = LocalPalette.current
    val w = v?.week ?: Plan.Week(0, 0)
    val start = Plan.weekStart(today).plusWeeks(weekOffset.toLong())
    val fmt = DateTimeFormatter.ofPattern("d MMM")
    Glass(glow = p.accent.copy(alpha = 0.6f), padding = 16.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("This week", weekOffset == 0) { onWeek(0) }
            Chip("Next week", weekOffset == 1) { onWeek(1) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SoftRing(w.frac, 84.dp) {
                if (w.total == 0) Text("🌱", fontSize = 28.sp)
                // A week that hasn't started can't have anything played yet: it shows what's lined up, not "0/3 played".
                else if (weekOffset > 0) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${w.total}", color = TextMain, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("planned", color = Muted, style = MaterialTheme.typography.labelSmall, lineHeight = 10.sp)
                }
                else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${w.kept}/${w.total}", color = TextMain, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("played", color = Muted, style = MaterialTheme.typography.labelSmall, lineHeight = 10.sp)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${start.format(fmt)} – ${start.plusDays(6).format(fmt)}", style = MaterialTheme.typography.titleLarge, color = TextMain)
                Text(if (w.total == 0) "Nothing planned yet" else "${w.total} session${if (w.total == 1) "" else "s"} planned", color = Muted, style = MaterialTheme.typography.labelMedium)
                Text(
                    v?.line?.takeIf { weekOffset == 0 } ?: when {
                        w.total == 0 && weekOffset == 0 -> "A little structure, no pressure. Pop a game on a day or two."
                        w.total == 0 -> "Plan ahead, or don't. Both are fine."
                        w.kept == w.total -> "All played. Lovely week. 🎯"
                        else -> "${w.total - w.kept} to look forward to"
                    },
                    color = if (v?.line != null && weekOffset == 0) Gold else Muted, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** A soft ring that fills as planned games get played (it never shows what didn't happen). */
@Composable
fun SoftRing(frac: Float, size: Dp, content: @Composable BoxScope.() -> Unit) {
    val p = LocalPalette.current
    val calm = LocalCalm.current
    val f = remember { Animatable(if (calm) frac else 0f) }
    LaunchedEffect(frac, calm) { if (calm) f.snapTo(frac) else f.animateTo(frac.coerceIn(0f, 1f), tween(1000, easing = FastOutSlowInEasing)) }
    Box(Modifier.size(size).drawBehind {
        val sw = 7.dp.toPx()
        val tl = Offset(sw / 2, sw / 2); val sz = Size(this.size.width - sw, this.size.height - sw)
        drawCircle(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.28f), Color.Transparent)), radius = this.size.minDimension / 2)
        drawArc(p.text.copy(alpha = 0.12f), 0f, 360f, false, topLeft = tl, size = sz, style = Stroke(sw))
        val v = f.value
        if (v > 0f) drawArc(Brush.sweepGradient(listOf(p.accent2, GoldFill, p.accent2)), -90f, 360f * v, false, topLeft = tl, size = sz, style = Stroke(sw, cap = StrokeCap.Round))
    }, contentAlignment = Alignment.Center, content = content)
}

// ------------------------------------------------------------------ the soft "move it?" offer

@Composable
private fun SlipCard(state: AppState, item: Plan.Item, g: GameView, today: LocalDate) {
    val repo = state.repo
    Glass(padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(g.appid, g.name, Modifier.size(84.dp, 39.dp), wide = true, small = true, radius = 8.dp)
            Column(Modifier.weight(1f)) {
                Text("🌿 ${g.name} is still around", color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Planned for ${Plan.dayPhrase(item.date, today)}. Want to move it to another day?", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("Move it", Modifier.weight(1f)) {
                state.scope.launch {
                    val to = withContext(Dispatchers.IO) { repo.plans.reschedule(item, today).also { repo.bump() } }
                    state.toast(if (to != null) "Moved to ${Plan.dayPhrase(to, today)}." else "The next two weeks are full. That's a lot of fun planned!")
                }
            }
            SoftButton("Let it go", Modifier.weight(1f)) {
                state.scope.launch(Dispatchers.IO) { repo.plans.letGo(item); repo.bump() }
                state.toast("Let go. Plans are only ideas 🌿")
            }
        }
    }
}

// ------------------------------------------------------------------ one day

@Composable
private fun DayRow(d: LocalDate, today: LocalDate, items: List<Plan.Item>, gm: Map<Int, GameView>, kept: (Plan.Item) -> Boolean,
                   onAdd: () -> Unit, onOpen: (Plan.Item) -> Unit) {
    val p = LocalPalette.current
    val isToday = d == today
    val past = d.isBefore(today)
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().graphicsLayer { alpha = if (past) 0.62f else 1f }.clip(shape)
            .background(if (isToday) Brush.horizontalGradient(listOf(p.accent.copy(alpha = 0.30f), p.card.copy(alpha = 0.75f))) else Brush.horizontalGradient(listOf(p.card.copy(alpha = 0.62f), p.card.copy(alpha = 0.62f))))
            .border(if (isToday) 1.5.dp else 1.dp, if (isToday) p.accent2.copy(alpha = 0.9f) else p.line.copy(alpha = 0.35f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Plan.shortDay(d).uppercase(), color = if (isToday) p.accent2 else if (Plan.isWeekend(d)) Gold.copy(alpha = 0.85f) else Muted,
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text("${d.dayOfMonth}", color = TextMain, style = MaterialTheme.typography.titleLarge, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal)
            if (isToday) Box(Modifier.padding(top = 2.dp).size(5.dp).clip(CircleShape).background(p.accent2))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { i -> gm[i.appid]?.let { g -> PlanEntry(i, g, kept(i)) { onOpen(i) } } }
            when {
                past && items.isEmpty() -> Text("🌙  A quiet day", color = Soft, style = MaterialTheme.typography.bodySmall)
                !past && items.size < Plan.PER_DAY -> AddSlot(compact = items.isNotEmpty(), label = if (isToday && items.isEmpty()) "Add something for today" else null,
                    day = Plan.dayPhrase(d, today), onClick = onAdd)
            }
        }
    }
}

@Composable
private fun PlanEntry(i: Plan.Item, g: GameView, kept: Boolean, onClick: () -> Unit) {
    val time = Plan.Time.of(i.time)
    // A smaller picture on a narrow phone or with large text, so the game's name still has room.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    val small = maxWidth < 250.dp
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onLongClick = onClick, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box {
            Cover(g.appid, g.name, if (small) Modifier.size(64.dp, 30.dp) else Modifier.size(92.dp, 43.dp), wide = true, small = true, radius = 9.dp)
            if (time != null) Box(Modifier.align(Alignment.BottomStart).offset((-4).dp, 4.dp).size(22.dp).clip(CircleShape).background(Color(0xE61A1433)),
                contentAlignment = Alignment.Center) { Text(time.emoji, fontSize = 11.sp) }
        }
        Column(Modifier.weight(1f)) {
            Text(g.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            com.emotionalleaves.gamelibrary.ui.FitText((time?.let { "${it.label} · " } ?: "Any time · ") + "${i.minutes} min", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        if (kept) Box(Modifier.size(26.dp).clip(CircleShape).background(Green.copy(alpha = 0.9f)).semantics { contentDescription = "Played" }, contentAlignment = Alignment.Center) {
            Text("✓", color = Color(0xFF0B2A1E), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
    }
}

@Composable
private fun AddSlot(compact: Boolean, label: String?, day: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    if (compact) {
        // A second game is optional: just a small quiet pill, not another big empty box (with a full-size touch area around it).
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).semantics(mergeDescendants = true) {
                role = androidx.compose.ui.semantics.Role.Button; contentDescription = "Add another game to $day"
            }.pressable(onClick), contentAlignment = Alignment.Center) {
                Text("+ another", color = Muted, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(p.text.copy(alpha = 0.05f)).padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
        return
    }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).semantics(mergeDescendants = true) {
            role = androidx.compose.ui.semantics.Role.Button; contentDescription = "Add a game to $day"
        }.drawBehind {
            drawRoundRect(p.line.copy(alpha = 0.7f), cornerRadius = CornerRadius(10.dp.toPx()),
                style = Stroke(1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))))
        }.pressable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("+  ${label ?: "Add a game"}", color = Muted, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

// ------------------------------------------------------------------ sheets

/** A text link in a sheet: a full-height touch target that reads as a button, with a soft rounded press. */
private fun Modifier.sheetLink(): Modifier = this.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
    .semantics { role = androidx.compose.ui.semantics.Role.Button }

@Composable
private fun Sheet(onClose: () -> Unit, tall: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    BackHandler { onClose() }
    Box(Modifier.fillMaxSize().background(Color(0xA6000000)).clickable(remember { MutableInteractionSource() }, null) { onClose() }) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(if (tall) Modifier.fillMaxHeight(0.88f) else Modifier)
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(p.surface)
                .border(1.dp, p.line.copy(alpha = 0.5f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .clickable(remember { MutableInteractionSource() }, null) {}
                .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(Soft.copy(alpha = 0.6f)))
            content()
        }
    }
}

@Composable
private fun LengthAndTime(minutes: Int, time: String?, onMinutes: (Int) -> Unit, onTime: (String?) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Plan.LENGTHS.forEach { m -> Chip("$m min", minutes == m) { onMinutes(m) } }
    }
    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Plan.Time.entries.forEach { t -> Chip("${t.emoji} ${t.label}", time == t.key, p.accent2) { onTime(if (time == t.key) null else t.key) } }
    }
}

private data class Suggestion(val tag: String, val game: GameView)

/** Adding a game to a day: suggestions first (Up next, playing, a few ideas, recent), or search everything. */
@Composable
private fun PickSheet(state: AppState, d: LocalDate, today: LocalDate, items: List<Plan.Item>, onClose: () -> Unit) {
    val repo = state.repo
    val games by repo.games.collectAsState()
    var minutes by remember(d) { mutableStateOf(30) }
    var time by remember(d) { mutableStateOf<String?>(Plan.defaultTime(d).key) }
    var query by remember { mutableStateOf("") }
    val already = items.filter { it.date == d }.map { it.appid }.toSet()
    val sugg by rememberIO(games, emptyList<Suggestion>()) {
        val pool = state.cloudFilter(games)
        val byId = pool.associateBy { it.appid }
        val sn = repo.snoozed()
        val out = LinkedHashMap<Int, Suggestion>()
        repo.db.intList("up_next").mapNotNull { byId[it] }.forEach { out.putIfAbsent(it.appid, Suggestion("📌 Up next", it)) }
        pool.filter { it.status == "Playing" }.sortedByDescending { it.lastPlayed }.take(4).forEach { out.putIfAbsent(it.appid, Suggestion("🎮 Playing", it)) }
        val rng = Random(today.toEpochDay())
        listOf("short" to "⚡ Short and sweet", "cozy" to "☕ Cozy", "new" to "✨ New to you", null to "🎲 An idea").forEach { (m, label) ->
            Logic.pick(pool.filter { it.appid !in sn }, m, rng, out.keys)?.let { out.putIfAbsent(it.appid, Suggestion(label, it)) }
        }
        pool.filter { it.lastPlayed > 0 }.sortedByDescending { it.lastPlayed }.take(6).forEach { out.putIfAbsent(it.appid, Suggestion("🕒 Recently played", it)) }
        out.values.toList()
    }
    val results = remember(query, games) { if (query.isBlank()) emptyList() else Logic.search(state.cloudFilter(games), query, 30) }
    val p = LocalPalette.current
    Sheet(onClose, tall = true) {
        Text("Add to ${Plan.dayPhrase(d, today)}",
            style = MaterialTheme.typography.titleLarge, color = TextMain)
        LengthAndTime(minutes, time, { minutes = it }, { time = it })
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search your games", color = Soft) },
            shape = RoundedCornerShape(16.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedBorderColor = p.accent2,
                unfocusedBorderColor = p.line.copy(alpha = 0.6f), cursorColor = p.accent2),
        )
        val list = if (query.isBlank()) sugg else results.map { Suggestion("", it) }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (query.isNotBlank() && list.isEmpty()) item(key = "none") { Text("No games match “${query.trim()}”.", color = Muted, modifier = Modifier.padding(8.dp)) }
            var lastTag = ""
            list.forEach { s ->
                if (s.tag.isNotEmpty() && s.tag != lastTag) { val t = s.tag; item("h:$t") { Text(t, color = Muted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp)) } }
                lastTag = s.tag
                item("g:${s.game.appid}") {
                    val g = s.game
                    val on = g.appid in already
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable {
                        if (on) { onClose(); state.toast("${g.name} is already planned for ${Plan.dayPhrase(d, today)} ✓"); return@pressable }
                        state.scope.launch {
                            val ok = withContext(Dispatchers.IO) { repo.plans.add(Plan.Item(d, g.appid, minutes, time)).also { repo.bump() } }
                            state.sfx.play("tick", 0.4f)
                            state.toast(if (ok) "${g.name} is planned for ${Plan.dayPhrase(d, today)} 🗓️" else "That day is full. Two is plenty!")
                        }
                        onClose()
                    }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Cover(g.appid, g.name, Modifier.size(84.dp, 39.dp), wide = true, small = true, radius = 8.dp)
                        Column(Modifier.weight(1f)) {
                            Text(g.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (g.playtime == 0) "Not started yet" else "${Logic.fmtHours(g.playtime)} played", color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                        Box(Modifier.size(32.dp).clip(CircleShape).background(if (on) Green.copy(alpha = 0.85f) else p.accent.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                            Text(if (on) "✓" else "+", color = TextMain, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/** Change a plan: length, time of day, another day, or take it off. */
@Composable
private fun EditSheet(state: AppState, item: Plan.Item, g: GameView, today: LocalDate, view: PlanStore.View?, onClose: () -> Unit) {
    val repo = state.repo
    var minutes by remember(item) { mutableStateOf(item.minutes) }
    var time by remember(item) { mutableStateOf(item.time) }
    val kept = view?.kept(item) == true
    fun save(m: Int, t: String?) { minutes = m; time = t; state.scope.launch(Dispatchers.IO) { repo.plans.update(item, m, t); repo.bump() } }
    Sheet(onClose, tall = false) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(g.appid, g.name, Modifier.size(120.dp, 56.dp), wide = true, radius = 10.dp)
            Column(Modifier.weight(1f)) {
                Text(g.name, color = TextMain, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (kept) "✓ Played. Nice one." else Plan.dayLabel(item.date, today), color = if (kept) Green else Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        // A plan you've already played (or one from a past day) is done: no length or time left to change.
        if (!kept && !item.date.isBefore(today)) LengthAndTime(minutes, time, { save(it, time) }, { save(minutes, it) })
        val items = view?.items.orEmpty()
        val days = (0L..13L).map { today.plusDays(it) }.filter { it != item.date && Plan.hasRoom(items, it) && items.none { x -> x.date == it && x.appid == item.appid } }
        if (days.isNotEmpty() && !kept) {
            Text("Move to", color = Muted, style = MaterialTheme.typography.labelLarge)
            Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                days.forEach { d ->
                    Chip(if (d == today) "Today" else if (d == today.plusDays(1)) "Tomorrow" else "${Plan.shortDay(d)} ${d.dayOfMonth}", false) {
                        state.scope.launch(Dispatchers.IO) { repo.plans.move(item, d); repo.bump() }
                        state.toast("Moved to ${Plan.dayPhrase(d, today)}.")
                        onClose()
                    }
                }
            }
        }
        var invite by remember { mutableStateOf(false) }
        if (invite) InviteDialog(state, g, Plan.dayPhrase(item.date, today).replaceFirstChar { it.uppercase() } + " · " + Plan.describe(item)) { invite = false }
        val upcoming = !kept && !item.date.isBefore(today)
        if (upcoming) Text("💌 Invite someone to play with you", color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.sheetLink().pressable { invite = true }.padding(horizontal = 4.dp, vertical = 12.dp))
        // Into your phone's calendar app (no permission: the calendar app shows the event to confirm).
        if (upcoming) Text("📅 Add to my calendar", color = LocalPalette.current.accent2, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.sheetLink().pressable {
                val (from, to) = Plan.calendarSlot(item)
                val zone = java.time.ZoneId.systemDefault()
                val intent = android.content.Intent(android.content.Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI)
                    .putExtra(android.provider.CalendarContract.Events.TITLE, "🎮 ${g.name}")
                    .putExtra(android.provider.CalendarContract.Events.DESCRIPTION, "${Plan.describe(item)} · planned in Game Library")
                    .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, from.atZone(zone).toInstant().toEpochMilli())
                    .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, to.atZone(zone).toInstant().toEpochMilli())
                state.launchingExternal()
                runCatching { state.context.startActivity(intent) }.onFailure { state.externalPending = false; state.toast("No calendar app found on this phone.") }
            }.padding(horizontal = 4.dp, vertical = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (item.date == today && !kept) PrimaryButton("Play now", Modifier.weight(1f)) { onClose(); state.push(Screen.Play(null, g.appid, item.minutes)) }
            SoftButton("Take it off", Modifier.weight(1f)) {
                state.scope.launch(Dispatchers.IO) { repo.plans.remove(item); repo.bump() }
                state.toast("Taken off the plan.") { state.scope.launch(Dispatchers.IO) { repo.plans.add(item); repo.bump() } }
                onClose()
            }
        }
    }
}

// ------------------------------------------------------------------ the Today card

/** Compact Today card: today's plan (or the next one), a little week strip, or a gentle "Plan your week?". */
@Composable
fun PlanCard(state: AppState, view: PlanStore.View) {
    // [view] comes from Today's snapshot, which reads the plan once for this card, the pick and the companion.
    val games by state.repo.games.collectAsState()
    ClaimKeptPlans(state)
    val p = LocalPalette.current
    val gm = remember(games) { games.associateBy { it.appid } }
    val todayItem = (view.openToday.firstOrNull() ?: view.todayItems.firstOrNull())?.takeIf { gm[it.appid] != null }
    val next = view.next?.takeIf { gm[it.appid] != null }
    val w = view.week
    Glass(padding = 14.dp, glow = if (todayItem != null && !view.kept(todayItem)) p.accent2.copy(alpha = 0.55f) else null, onClick = { state.push(Screen.Plan) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val shown = todayItem ?: next
            if (shown != null) Box {
                Cover(shown.appid, gm.getValue(shown.appid).name, Modifier.size(92.dp, 43.dp), wide = true, small = true, radius = 9.dp)
                if (view.kept(shown)) Box(Modifier.align(Alignment.TopEnd).offset(5.dp, (-5).dp).size(20.dp).clip(CircleShape).background(Green), contentAlignment = Alignment.Center) {
                    Text("✓", color = Color(0xFF0B2A1E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            } else Box(Modifier.size(48.dp).clip(CircleShape).background(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.7f), p.card))), contentAlignment = Alignment.Center) {
                Text("🗓️", fontSize = 24.sp)
            }
            Column(Modifier.weight(1f)) {
                when {
                    todayItem != null -> {
                        Text(if (view.kept(todayItem)) "📅 Planned for today ✓" else "📅 Planned for today", color = Gold, style = MaterialTheme.typography.labelLarge)
                        Text(gm.getValue(todayItem.appid).name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Plan.describe(todayItem), color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    next != null -> {
                        Text("🗓️ Next on your plan", color = Gold, style = MaterialTheme.typography.labelLarge)
                        Text(gm.getValue(next.appid).name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${Plan.dayLabel(next.date, view.today)} · ${Plan.describe(next)}", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    else -> {
                        Text("Plan your week?", color = TextMain, style = MaterialTheme.typography.titleMedium)
                        Text("A few gentle sessions. Easy to change, no pressure.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            // Only what you kept, never "0/3".
            if (w.kept > 0) SoftRing(w.frac, 44.dp) { Text("${w.kept} ✓", color = TextMain, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }
        }
        if (view.items.isNotEmpty()) WeekStrip(view)
        view.line?.let { Text(it, color = Gold, style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
private fun WeekStrip(view: PlanStore.View) {
    val p = LocalPalette.current
    val shown = Plan.visible(view.items, view.today, view.played)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Plan.days(view.weekStart).forEach { d ->
            val on = Plan.onDay(shown, d)
            val done = on.isNotEmpty() && on.all { view.kept(it) }
            val isToday = d == view.today
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(Plan.shortDay(d).take(1), color = if (isToday) p.accent2 else Soft, style = MaterialTheme.typography.labelSmall, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal)
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(when {
                        done -> Green.copy(alpha = 0.85f)
                        on.isNotEmpty() -> p.accent.copy(alpha = 0.55f)
                        else -> p.text.copy(alpha = 0.06f)
                    }).border(if (isToday) 1.5.dp else 0.dp, if (isToday) p.accent2 else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) Text("✓", color = Color(0xFF0B2A1E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    else if (on.size > 1) Text("${on.size}", color = TextMain, fontSize = 10.sp)
                }
            }
        }
    }
}
