package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.OnGold
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.SaleCard
import com.emotionalleaves.gamelibrary.data.SaleItem
import com.emotionalleaves.gamelibrary.data.SalePlanData
import com.emotionalleaves.gamelibrary.data.SaleStore
import com.emotionalleaves.gamelibrary.data.StoreHit
import com.emotionalleaves.gamelibrary.data.loadSalePlan
import com.emotionalleaves.gamelibrary.domain.SaleSeason
import com.emotionalleaves.gamelibrary.notify.SaleSeasonAlerts
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.Soft
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

/** Budget presets, in cents (0 = no budget). "Other…" takes any amount. */
private val BUDGETS = listOf(0, 2000, 4000, 6000)

/**
 * Sale season: a calm plan for Steam's big seasonal sales. A countdown, a small shortlist you build from your wishlist
 * (and suggestions), an optional budget that just adds things up, and each game's price verdict from price history.
 * Everything is read off the main thread; nothing here talks to the network except the usual daily wishlist refresh.
 */
@Composable
fun SalePlanScreen(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    val data by rememberIO(version to tick, null as SalePlanData?) { loadSalePlan(repo) }
    // Same quiet refresh the store screen does (at most daily, only with the store sign-in).
    LaunchedEffect(Unit) { if (repo.storeConnected) runCatching { repo.refreshWishlist() } }
    val now = remember { com.emotionalleaves.gamelibrary.data.SaleClock.now() }
    val zone = remember { ZoneId.systemDefault() }
    val sale = remember(now) { SaleSeason.current(now) }
    // While the sale is on, the wishlist section is the 📡 Deal radar's "what's on sale" list.
    val live = sale != null && SaleSeason.phase(sale, now) == SaleSeason.Phase.LIVE
    val radar by rememberIO(Triple(version, tick, live), null as com.emotionalleaves.gamelibrary.data.DealRadarData?) {
        if (live) com.emotionalleaves.gamelibrary.data.loadDealRadar(repo) else null
    }
    var priceFor by remember { mutableStateOf<StoreHit?>(null) }
    var showSuggestions by remember { mutableStateOf(false) }
    var budgetDialog by remember { mutableStateOf(false) }
    val perm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }

    fun toggle(hit: StoreHit, tags: List<String>) {
        state.scope.launch {
            val t = withContext(Dispatchers.IO) {
                SaleStore(repo.db).toggle(hit, tags).also { SaleSeasonAlerts.schedule(state.context, repo) }
            }
            tick++
            if (t.full) state.toast("Your shortlist holds ${SaleSeason.MAX_SHORTLIST}. Take one off to add another; a short list keeps choosing easy.")
        }
    }
    fun setBudget(cents: Int) {
        state.scope.launch { withContext(Dispatchers.IO) { SaleStore(repo.db).budgetCents = cents }; tick++ }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenBar(state, feature("sale").title)
            val d = data
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "head") { SaleHeader(sale, now, zone) }
                if (d == null) {
                    // Shaped like what's coming (the budget card, then a row or two), so nothing jumps.
                    item(key = "loading") { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { com.emotionalleaves.gamelibrary.ui.Placeholder(190.dp); com.emotionalleaves.gamelibrary.ui.Placeholder(72.dp, radius = 16.dp) } }
                    return@LazyColumn
                }
                item(key = "budget") {
                    BudgetCard(d, onPick = { setBudget(it) }, onOther = { budgetDialog = true }, onNotify = { on ->
                        state.scope.launch {
                            withContext(Dispatchers.IO) { SaleStore(repo.db).notifyOn = on; SaleSeasonAlerts.schedule(state.context, repo) }
                            tick++
                            if (on && android.os.Build.VERSION.SDK_INT >= 33) perm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            state.toast(if (on) "One heads-up the morning it starts, only if your shortlist has something on it." else "No heads-up for sales.")
                        }
                    })
                }
                item(key = "list_title") {
                    SectionTitle(if (d.items.isEmpty()) "Your shortlist" else "Your shortlist · ${d.items.size} of ${SaleSeason.MAX_SHORTLIST}")
                }
                if (d.items.isEmpty()) item(key = "list_empty") {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalPalette.current.card.copy(alpha = 0.6f))
                        .border(1.dp, LocalPalette.current.line.copy(alpha = 0.35f), RoundedCornerShape(16.dp)).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("🛍️", fontSize = 22.sp)
                        Text("Nothing on it yet. Tap \"+ Add\" on a game below. A few is plenty.", color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    }
                }
                items(d.items, key = { "s${it.hit.appid}" }) { s ->
                    ShortlistRow(s, onPrice = { priceFor = s.hit }, onRemove = { toggle(s.hit, emptyList()) }) { InstantGamingPrice(state, s.hit, IgStyle.CHIP) }
                }
                val picked = d.items.map { it.hit.appid }.toSet()
                val r = radar
                if (live && r != null && d.wishlist.isNotEmpty()) saleRadarItems(state, r, picked, onPrice = { priceFor = it }) { h -> toggle(h, d.tagsFor[h.appid].orEmpty()) }
                else {
                    item(key = "wish_title") { SectionTitle("💜 From your wishlist", Modifier.padding(top = 8.dp)) }
                    if (d.wishlist.isEmpty()) item(key = "wish_empty") { WishlistEmpty(state) }
                    else item(key = "radar_link") { DealRadarLink(state) }
                    items(d.wishlist, key = { "w${it.appid}" }) { h ->
                        PickRow(h, h.appid in picked, onPrice = { priceFor = h }) { toggle(h, d.tagsFor[h.appid].orEmpty()) }
                    }
                }
                if (d.suggestions.isNotEmpty()) {
                    item(key = "sugg_toggle") {
                        Chip(if (showSuggestions) "Hide suggestions" else "✨ Add from suggestions too", showSuggestions) { showSuggestions = !showSuggestions }
                    }
                    if (showSuggestions) items(d.suggestions, key = { "r${it.hit.appid}" }) { r ->
                        PickRow(r.hit, r.hit.appid in picked, onPrice = { priceFor = r.hit }) { toggle(r.hit, r.because) }
                    }
                }
            }
        }
        priceFor?.let { h -> PriceSheet(state, h) { priceFor = null } }
        if (budgetDialog) BudgetDialog(data?.budgetCents ?: 0, onDismiss = { budgetDialog = false }) { setBudget(it); budgetDialog = false }
    }
}

@Composable
private fun SaleHeader(sale: SaleSeason.Sale?, now: Instant, zone: ZoneId) {
    val p = LocalPalette.current
    Glass(Modifier.fillMaxWidth(), glow = if (sale != null && SaleSeason.phase(sale, now) == SaleSeason.Phase.LIVE) Green else null) {
        if (sale == null) {
            Text("No sale dates yet", style = MaterialTheme.typography.titleLarge, color = TextMain)
            Text("The next Steam sale dates will show up here after an app update. Your shortlist keeps until then.", color = Muted,
                style = MaterialTheme.typography.bodySmall)
            return@Glass
        }
        Text(SaleSeason.countdown(sale, now, zone), style = MaterialTheme.typography.titleLarge, color = TextMain)
        Text("${SaleSeason.span(sale, zone)} · times are in your clock", color = p.accent2, style = MaterialTheme.typography.labelMedium)
        Text("Pick a few games you'd like to look at. Prices show what we've seen before, so you can tell a good deal from a usual one.",
            color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun BudgetCard(d: SalePlanData, onPick: (Int) -> Unit, onOther: () -> Unit, onNotify: (Boolean) -> Unit) {
    Glass(Modifier.fillMaxWidth(), padding = 14.dp) {
        Text("Budget (optional)", color = TextMain, style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BUDGETS.forEach { c -> Chip(if (c == 0) "None" else SaleSeason.dollars(c), d.budgetCents == c) { onPick(c) } }
            val custom = d.budgetCents > 0 && d.budgetCents !in BUDGETS
            Chip(if (custom) SaleSeason.dollars(d.budgetCents) else "Other…", custom) { onOther() }
        }
        d.budgetLine?.let { Text(it, color = Gold, style = MaterialTheme.typography.titleSmall) }
        Chip(if (d.notifyOn) "🔔 A heads-up the morning it starts" else "🔕 No heads-up", d.notifyOn) { onNotify(!d.notifyOn) }
    }
}

@Composable
private fun ShortlistRow(it: SaleItem, onPrice: () -> Unit, onRemove: () -> Unit, keyPrice: @Composable () -> Unit = {}) {
    Glass(Modifier.fillMaxWidth(), padding = 12.dp, onClick = onPrice) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // A narrow phone gives the name more of the row.
            CoverWithDiscount(it.hit, Modifier.fillMaxWidth(0.28f).widthIn(max = 96.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(it.hit.name, color = if (it.owned) Muted else TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (it.owned) Text("✓ In your library now", color = Green, style = MaterialTheme.typography.labelMedium)
                else Text(it.hit.priceText.ifEmpty { "Price not known yet" }, color = if (it.hit.discount > 0) Green else Gold, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                it.verdict?.let { v -> PriceChip(v, onPrice) }
                if (!it.owned) keyPrice()
            }
            com.emotionalleaves.gamelibrary.ui.IconTap("Take ${it.hit.name} off your shortlist", onClick = onRemove) { Text("✕", color = Soft, fontSize = 18.sp) }
        }
        it.beforeYouBuy?.let { Text(it + ".", color = Muted, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun PickRow(h: StoreHit, picked: Boolean, onPrice: () -> Unit, onToggle: () -> Unit) {
    val p = LocalPalette.current
    // The same hairline edge as the other rows of the app (without it, white rows ran together on the light page).
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.card.copy(alpha = 0.6f)).border(1.dp, p.line.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
        .semantics(mergeDescendants = true) { stateDescription = if (picked) "On your shortlist" else "Not on your shortlist" }.pressable(onToggle).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CoverWithDiscount(h, Modifier.fillMaxWidth(0.24f).widthIn(max = 80.dp))
        Column(Modifier.weight(1f)) {
            // Two lines: beside the cover and "+ Add" on a narrow phone one line left only "DAVE T…".
            Text(h.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(h.priceText.ifEmpty { "—" }, color = if (h.discount > 0) Green else Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).pressable(onPrice).padding(vertical = 4.dp))
        }
        Text(if (picked) "✓ Added" else "+ Add", color = if (picked) Green else p.accent2, style = MaterialTheme.typography.labelLarge, maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background((if (picked) Green else p.accent2).copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 8.dp))
    }
}

@Composable
private fun CoverWithDiscount(h: StoreHit, modifier: Modifier) {
    Box(modifier) {
        Cover(h.appid, h.name, Modifier.fillMaxWidth().aspectRatio(460f / 215f), wide = true, small = true, radius = 8.dp)
        if (h.discount > 0) Text("-${h.discount}%", color = OnGold, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).clip(RoundedCornerShape(6.dp)).background(Green).padding(horizontal = 5.dp, vertical = 1.dp))
    }
}

/** No wishlist to pick from: say why, kindly, and offer the store sign-in the app already has. */
@Composable
private fun WishlistEmpty(state: AppState) {
    Glass(Modifier.fillMaxWidth(), padding = 14.dp) {
        if (!state.repo.storeConnected) {
            Text("Your Steam wishlist can show up here once the Steam store is connected. You sign in to Steam itself, inside this app; " +
                "your password goes only to Steam.", color = Muted, style = MaterialTheme.typography.bodySmall)
            PrimaryButton("Connect Steam store", Modifier.fillMaxWidth()) { state.push(Screen.StoreLogin) }
            Text("You can also add games from suggestions below.", color = Muted, style = MaterialTheme.typography.labelSmall)
        } else Text("Your wishlist looks empty here (it refreshes about once a day). Games you wishlist on Steam will show up, " +
            "and you can add from suggestions meanwhile.", color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun BudgetDialog(current: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val p = LocalPalette.current
    var text by remember { mutableStateOf(if (current > 0) (current / 100).toString() else "") }
    androidx.compose.material3.AlertDialog(onDismiss, containerColor = p.surface,
        title = { Text("Your budget", color = TextMain) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("In dollars. It only adds things up for you; there's no right amount.", color = Muted, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(text, { t -> text = t.filter { it.isDigit() }.take(5) }, Modifier.fillMaxWidth(), singleLine = true,
                    prefix = { Text("$", color = Muted) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedBorderColor = p.accent2,
                        unfocusedBorderColor = p.line.copy(alpha = 0.6f), cursorColor = p.accent2))
            }
        },
        confirmButton = { TextButton({ onSave((text.toIntOrNull() ?: 0) * 100) }) { Text("Save", color = p.accent2) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = Muted) } })
}

/** Today's small card: one line of countdown and a way into the plan. Shown from two weeks before a sale until it ends. */
@Composable
fun SaleTodayCard(state: AppState, c: SaleCard) {
    Glass(Modifier.fillMaxWidth(), padding = 14.dp, onClick = { state.push(Screen.SalePlan) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("🏷️", fontSize = 22.sp)
            Column(Modifier.weight(1f)) {
                // Three lines before it ever cuts off: on a narrow phone with large text "starts in 14 d…" lost the point.
                Text(c.line, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (c.shortlisted > 0) Text("${c.shortlisted} on your shortlist", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            SoftButton("Plan", Modifier.widthIn(min = 72.dp)) { state.push(Screen.SalePlan) }
        }
    }
}
