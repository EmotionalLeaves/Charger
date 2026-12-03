package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.domain.Cards
import com.emotionalleaves.gamelibrary.domain.Duel
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LightRays
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.Haptics
import com.emotionalleaves.gamelibrary.ui.holoFoil
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DuelPhase { CHOOSE, RIVAL_THINKING, REVEAL, DONE }

/** Five quick rounds against a rival deck from your own library. You call the stat on rounds 1, 3 and 5. */
@Composable
fun DuelScreen(state: AppState, friend: com.emotionalleaves.gamelibrary.ui.Screen.DuelFriend? = null) {
    val repo = state.repo
    var game by remember { mutableIntStateOf(0) }   // bump to deal a new duel
    var mode by remember { mutableStateOf<String?>(if (friend != null) "friend" else null) }   // null = choosing, "quick", "boss" or "friend"
    val boss = remember { Duel.bossFor(java.time.LocalDate.now()) }
    // Counted the same way the deal is (cards for tools/demos don't play), and re-checked once games load.
    val gamesNow by repo.games.collectAsState()
    // first = finished dealing; reset on every new deal so a stale "not enough games" never flashes.
    val dealState by androidx.compose.runtime.produceState(false to (null as Pair<List<Duel.Fighter>, List<Duel.Fighter>>?), game, mode, gamesNow.isEmpty()) {
        value = false to null
        value = true to kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (mode == null) return@withContext null
        val (mine, lib) = repo.duelFighters()
        val d = Duel.deal(mine, lib) ?: return@withContext null
        when (mode) {
            "boss" -> Duel.bossDeck(boss, mine, lib, hand = d.first)?.let { d.first to it }
            // Their deck: shared games at their hours, the strongest ones they have.
            "friend" -> repo.friendFighters(friend!!.steamid).filter { f -> d.first.none { it.game.appid == f.game.appid } }
                .sortedByDescending { it.stats.values.sum() }.take(Duel.HAND * 2).shuffled().take(Duel.HAND).takeIf { it.size == Duel.HAND }?.let { d.first to it }
            else -> d
        }
    }
    }
    val dealt = dealState.second
    val ownedCount by rememberIO(gamesNow.size, -1) { if (gamesNow.isEmpty()) -1 else repo.duelFighters().first.size }
    val beaten by rememberIO(game to mode, false) { repo.bossBeaten() }
    androidx.activity.compose.BackHandler(enabled = mode != null && friend == null) { mode = null }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, when { friend != null -> "${feature("duel").emoji} vs ${friend.name}"; mode == "boss" -> "${boss.emoji} ${boss.name}"; else -> feature("duel").title },
            onBack = { if (mode != null && friend == null) mode = null else state.pop() })
        val d = dealt
        when {
            mode == null && ownedCount >= Duel.HAND -> Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
                    LightRays(Color(0xFFF87171), Modifier.fillMaxSize(), intensity = 0.5f)
                    Text(feature("duel").emoji, fontSize = 84.sp)
                }
                Glass(onClick = { mode = "quick"; game++ }) {
                    Text("🤺 Quick duel", style = MaterialTheme.typography.titleLarge, color = TextMain)
                    Text("Five rounds against a rival deck matched to your hand. Wins: +${Duel.REWARD_XP} XP and ✨ ${Duel.REWARD_SHARDS} shards (first ${Duel.DAILY_REWARDS} a day).", color = Muted)
                    PrimaryButton("Start a quick duel", Modifier.fillMaxWidth()) { mode = "quick"; game++ }
                }
                Glass(glow = Color(0xFFF87171), onClick = { mode = "boss"; game++ }) {
                    Text("Today's boss", color = Muted, style = MaterialTheme.typography.labelLarge)
                    Text("${boss.emoji} ${boss.name}  ${"★".repeat(boss.stars)}", style = MaterialTheme.typography.titleLarge, color = TextMain)
                    Text(boss.blurb, color = Muted)
                    Text(if (beaten) "Beaten today ✓ (you can still play for fun)" else "Beat it for a card pack 🃏. A new boss tomorrow.",
                        color = if (beaten) Color(0xFF4ADE80) else Gold, style = MaterialTheme.typography.labelLarge)
                    SoftButton("Challenge ${boss.name}", Modifier.fillMaxWidth()) { mode = "boss"; game++ }
                }
                Text("Tip: on your turns, look for the stat where your card is strongest. Playing your games powers up their cards.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            d == null && ownedCount in 0 until Duel.HAND -> Glass(Modifier.padding(16.dp)) {
                Text("You need ${Duel.HAND} cards to duel", style = MaterialTheme.typography.titleLarge, color = TextMain)
                Text("You have $ownedCount. Open a pack or two, then come back.", color = Muted)
                PrimaryButton("Open packs", Modifier.fillMaxWidth()) { state.push(com.emotionalleaves.gamelibrary.ui.Screen.Packs) }
            }
            d == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (!dealState.first || ownedCount < 0) "Shuffling…" else if (friend != null) "You and ${friend.name} need at least ${Duel.HAND * 2} games in common (not in your hand) for a duel."
                    else "Not enough games to build a rival deck yet. Sync your library and try again.", color = Muted,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
            }
            else -> androidx.compose.runtime.key(d) { DuelTable(state, d.first, d.second, if (mode == "boss") boss else null, friend?.name?.take(10)) { game++ } }
        }
    }
}

@Composable
private fun DuelTable(state: AppState, hand: List<Duel.Fighter>, rival: List<Duel.Fighter>, boss: Duel.Boss?, rivalName: String? = null, onAgain: () -> Unit) {
    val p = LocalPalette.current
    var round by remember { mutableIntStateOf(0) }
    var me by remember { mutableIntStateOf(0) }
    var them by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(if (Duel.yourTurn(0)) DuelPhase.CHOOSE else DuelPhase.RIVAL_THINKING) }
    var stat by remember { mutableStateOf<Duel.Stat?>(null) }
    var outcome by remember { mutableIntStateOf(0) }
    var paid by remember { mutableStateOf<Boolean?>(null) }
    val results = remember { mutableListOf<Int>() }
    val shake = remember { Animatable(0f) }
    // Each round the two new cards are dealt in from off-table.
    val deal = remember { Animatable(0f) }
    LaunchedEffect(round) { deal.snapTo(0f); state.sfx.play("flip", 0.4f); deal.animateTo(1f, spring(0.7f, Spring.StiffnessMediumLow)) }
    val mine = hand[round.coerceAtMost(Duel.HAND - 1)]
    val theirs = rival[round.coerceAtMost(Duel.HAND - 1)]

    fun reveal(s: Duel.Stat) {
        if (phase != DuelPhase.CHOOSE && phase != DuelPhase.RIVAL_THINKING) return   // a double tap can't score twice
        stat = s; outcome = Duel.round(mine, theirs, s); phase = DuelPhase.REVEAL
        results += outcome
        if (outcome > 0) me++ else if (outcome < 0) them++
    }

    // The rival takes its turns by itself, after a little "thinking".
    LaunchedEffect(round, phase) {
        if (phase == DuelPhase.RIVAL_THINKING) { delay(1100); state.sfx.play("tick", 0.5f); reveal(Duel.rivalPick(theirs)); return@LaunchedEffect }
        if (phase == DuelPhase.REVEAL) {
            state.sfx.play("flip", 0.6f)
            delay(450)
            when {
                outcome > 0 -> { state.sfx.play("claim", 0.6f); Haptics.burst(state.context) }
                outcome < 0 -> { shake.animateTo(1f, tween(60)); shake.animateTo(-1f, tween(80)); shake.animateTo(0f, spring(Spring.DampingRatioMediumBouncy)) }
            }
        }
    }

    fun next() {
        if (phase != DuelPhase.REVEAL) return
        if (round + 1 >= Duel.HAND) {
            phase = DuelPhase.DONE
            if (me > them) state.scope.launch {
                val ok = withContext(Dispatchers.IO) { state.repo.duelPayout() }
                paid = ok
                if (boss != null && withContext(Dispatchers.IO) { state.repo.beatBoss() }) {
                    state.celebrations += com.emotionalleaves.gamelibrary.ui.Celebration.Message("${boss.name} defeated! ${boss.emoji}", "+1 🃏 card pack. A new boss arrives tomorrow.")
                    state.repo.bump()
                }
                if (ok) state.record("duel_win", label = "Won a card duel") else withContext(Dispatchers.IO) { state.repo.progress.log("duel_win") }
                state.sfx.play("legendary", 0.6f); state.confetti.burst(90)
            } else paid = false
            return
        }
        round++; stat = null; outcome = 0
        phase = if (Duel.yourTurn(round)) DuelPhase.CHOOSE else DuelPhase.RIVAL_THINKING
    }

    // Short screens get a smaller face-down rival card; if it still doesn't fit (large text), the table scrolls. The minimum
    // height keeps the button at the bottom when there's room, exactly as before.
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val kH = (maxHeight / 700.dp).coerceIn(0.66f, 1f)
    val tableH = maxHeight
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = tableH).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Score and round dots
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("You $me", color = TextMain, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0 until Duel.HAND) {
                    val r = results.getOrNull(i)
                    Box(Modifier.size(12.dp).clip(CircleShape).background(when {
                        r == null -> if (i == round && phase != DuelPhase.DONE) p.accent2 else TextMain.copy(alpha = 0.2f)
                        r > 0 -> Color(0xFF4ADE80); r < 0 -> Color(0xFFF87171); else -> Muted
                    }))
                }
            }
            Text("$them ${boss?.emoji ?: rivalName ?: "Rival"}", color = TextMain, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (phase == DuelPhase.DONE) {
            DuelResult(state, me, them, paid, onAgain)
            return@Column
        }
        // Rival card: face down until the stat is called.
        Box(Modifier.graphicsLayer { translationX = shake.value * 18f; translationY = (1f - deal.value) * -500f; rotationZ = (1f - deal.value) * 12f },
            contentAlignment = Alignment.Center) {
            val flip by animateFloatAsState(if (phase == DuelPhase.REVEAL) 180f else 0f, tween(520, easing = FastOutSlowInEasing), label = "rf")
            Box(Modifier.graphicsLayer { rotationY = flip; cameraDistance = 14f * density }) {
                if (flip <= 90f) Box(contentAlignment = Alignment.Center) {
                    CardBack(132.dp * kH, Color(Cards.rarity(theirs.game).color), CARD_SKINS[0])
                    if (phase == DuelPhase.RIVAL_THINKING) Text("Rival is choosing…", color = Color.White, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xAA000000)).padding(horizontal = 10.dp, vertical = 4.dp))
                } else Box(Modifier.graphicsLayer { rotationY = 180f }) {
                    DuelCard(theirs, 168.dp, highlight = stat, win = outcome < 0, lose = outcome > 0, onStat = null)
                }
            }
        }
        Text(when (phase) {
            DuelPhase.CHOOSE -> "Your call: pick the stat you think beats theirs"
            DuelPhase.RIVAL_THINKING -> "Rival's call"
            else -> "${stat?.emoji} ${stat?.label}: " + when { outcome > 0 -> "you take it! 🎉"; outcome < 0 -> "rival takes it"; else -> "a tie" }
        }, color = if (phase == DuelPhase.REVEAL && outcome > 0) Gold else Muted, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        // Your card, with the stats as buttons on your turn.
        Box(Modifier.graphicsLayer { translationY = (1f - deal.value) * 700f; rotationZ = (1f - deal.value) * -10f }, contentAlignment = Alignment.Center) {
            if (phase == DuelPhase.REVEAL && outcome > 0) LightRays(Gold, Modifier.size(300.dp), intensity = 0.6f)
            DuelCard(mine, 220.dp, highlight = stat, win = outcome > 0 && phase == DuelPhase.REVEAL, lose = outcome < 0 && phase == DuelPhase.REVEAL,
                onStat = if (phase == DuelPhase.CHOOSE) { s -> reveal(s) } else null)
        }
        Spacer(Modifier.weight(1f))
        if (phase == DuelPhase.REVEAL) PrimaryButton(if (round + 1 >= Duel.HAND) "See result" else "Next round", Modifier.fillMaxWidth().padding(bottom = 16.dp)) { next() }
    }
    }
}

@Composable
private fun DuelCard(f: Duel.Fighter, width: Dp, highlight: Duel.Stat?, win: Boolean, lose: Boolean, onStat: ((Duel.Stat) -> Unit)?) {    com.emotionalleaves.gamelibrary.ui.OverArt {   // a dark card: light text in every mode

    val r = Cards.rarity(f.game)
    val rc = Color(r.color)
    val shape = RoundedCornerShape(width * 0.07f)
    val lift by animateFloatAsState(if (win) 1.04f else if (lose) 0.96f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "lift")
    Column(
        Modifier.width(width).graphicsLayer { scaleX = lift; scaleY = lift; alpha = if (lose) 0.75f else 1f }
            .shadow(if (win) 26.dp else 12.dp, shape, ambientColor = if (win) Gold else rc, spotColor = if (win) Gold else rc).clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF1E1844), Color(0xFF0D0A22), rc.copy(alpha = 0.45f))))
            .border(if (win) 3.dp else 2.dp, if (win) Gold else rc, shape),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(460f / 215f).holoFoil(f.foil || r == Cards.Rarity.LEGENDARY)) {
            Cover(f.game.appid, f.game.name, Modifier.fillMaxSize(), wide = true, radius = 0.dp)
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(f.game.name, color = TextMain, style = if (width > 180.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${"★".repeat(r.stars)} ${r.label}${if (f.foil) " · Foil" else ""}", color = rc, style = MaterialTheme.typography.labelSmall)
            Duel.Stat.entries.forEach { s ->
                val on = s == highlight
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(when { on -> Gold.copy(alpha = 0.28f); onStat != null -> Color(0x22FFFFFF); else -> Color.Transparent })
                        .then(if (onStat != null) Modifier.pressable { onStat(s) } else Modifier)
                        .padding(horizontal = 8.dp, vertical = if (onStat != null) 7.dp else 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val compact = width < 200.dp
                    // Shrinks a little rather than cutting the stat's name (large text, small cards).
                    com.emotionalleaves.gamelibrary.ui.FitText("${s.emoji} ${s.label}", Modifier.weight(1f).padding(end = 6.dp), color = if (on) Gold else Muted,
                        style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge, minScale = 0.8f)
                    Box(Modifier.width(width * if (compact) 0.14f else 0.28f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x22FFFFFF))) {
                        Box(Modifier.fillMaxWidth(f[s] / 100f).height(5.dp).background(if (on) Gold else rc))
                    }
                    Text("${f[s]}", color = if (on) Gold else TextMain, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End,
                        modifier = Modifier.width(34.dp))
                }
            }
        }
    }
    }
}

@Composable
private fun DuelResult(state: AppState, me: Int, them: Int, paid: Boolean?, onAgain: () -> Unit) {
    val won = me > them
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) }
    Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
        if (won) LightRays(Gold, Modifier.fillMaxSize(), intensity = 0.8f)
        Column(Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (won) "🏆" else if (me == them) "🤝" else "🛡️", fontSize = 64.sp)
            Text(if (won) "You win $me–$them!" else if (me == them) "A draw, $me–$them" else "Rival wins $them–$me",
                style = MaterialTheme.typography.headlineMedium, color = TextMain, fontWeight = FontWeight.Bold)
        }
    }
    Glass {
        Text(when {
            won && paid == true -> "+${Duel.REWARD_XP} XP and ✨ ${Duel.REWARD_SHARDS} shards for crafting."
            won && paid == false -> "Today's prize wins are used up (${Duel.DAILY_REWARDS} a day), but it still counts for quests and trophies."
            won -> "Counting your win…"
            else -> "No prize this time, and nothing lost. Playing your games powers up their cards."
        }, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        com.emotionalleaves.gamelibrary.ui.ButtonPair({ m -> SoftButton("Back", m) { state.pop() } }, { m -> PrimaryButton("Duel again", m) { onAgain() } })
    }
}
