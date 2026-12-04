package com.emotionalleaves.gamelibrary.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.DealRadarData
import com.emotionalleaves.gamelibrary.data.DealStore
import com.emotionalleaves.gamelibrary.data.SaleClock
import com.emotionalleaves.gamelibrary.data.SaleStore
import com.emotionalleaves.gamelibrary.data.StoreHit
import com.emotionalleaves.gamelibrary.data.loadDealRadar
import com.emotionalleaves.gamelibrary.data.saleLive
import com.emotionalleaves.gamelibrary.domain.Deals
import com.emotionalleaves.gamelibrary.domain.Prices
import com.emotionalleaves.gamelibrary.domain.SaleSeason
import com.emotionalleaves.gamelibrary.notify.SaleSeasonAlerts
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.GoldFill
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.GreenFill
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.OnGold
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.Screen
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.Soft
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import com.emotionalleaves.gamelibrary.ui.pressable
import com.emotionalleaves.gamelibrary.ui.readable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * 📡 Deal radar: your wishlist ranked by how good each price is right now (Steam's price and discount, the lowest we've
 * seen, an Instant Gaming key price when one is already remembered, and your 🎯 target). Information only: no "buy"
 * buttons, no countdowns. During a big Steam sale it's also the Sale plan's "What's on sale from your wishlist".
 */

/** Rows that may look up their Instant Gaming price as they come on screen (the rest show only what's remembered). */
private const val IG_LOOKUPS = 8

@Composable
fun DealRadarScreen(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    var sort by rememberSaveable { mutableStateOf(Deals.Sort.BEST) }
    var tick by remember { mutableIntStateOf(0) }
    val data by rememberIO(Triple(version, tick, sort), null as DealRadarData?) { loadDealRadar(repo, sort) }
    // The same quiet refresh the store screens do (at most daily, only with the store sign-in).
    LaunchedEffect(Unit) { if (repo.storeConnected) runCatching { repo.refreshWishlist() } }
    val live = remember { saleLive() }
    var priceFor by remember { mutableStateOf<StoreHit?>(null) }
    val toggle = rememberShortlistToggle(state) { tick++ }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenBar(state, feature("deals").title)
            val d = data
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "head") { RadarHeader(state, live) }
                item(key = "sort") {
                    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Deals.Sort.entries.forEach { s -> Chip(s.label, sort == s) { sort = s } }
                    }
                }
                when {
                    d == null -> item(key = "loading") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { repeat(3) { com.emotionalleaves.gamelibrary.ui.Placeholder(96.dp, radius = 22.dp) } }
                    }
                    d.deals.isEmpty() -> item(key = "empty") { RadarEmpty(state, d.connected) }
                    else -> {
                        itemsIndexed(d.deals, key = { _, x -> x.appid }) { i, x ->
                            val hit = d.hits[x.appid] ?: return@itemsIndexed
                            DealRow(state, x, hit, x.appid in d.shortlist, fetchKey = i < IG_LOOKUPS, onOpen = { priceFor = hit },
                                onShortlist = { toggle(hit, d.tagsFor[x.appid].orEmpty()) }, modifier = Modifier.animateItem())
                        }
                        item(key = "alerts") { AlertsNote(state, d.alertsOn) { tick++ } }
                    }
                }
            }
        }
        priceFor?.let { h -> PriceSheet(state, h) { priceFor = null; tick++ } }
    }
}

@Composable
private fun RadarHeader(state: AppState, live: Boolean) {
    val p = LocalPalette.current
    Glass(Modifier.fillMaxWidth(), padding = 14.dp) {
        Text(if (live) "${SaleSeason.current(SaleClock.now())?.name ?: "The sale"} is on. Here's how your wishlist looks."
            else "Your wishlist, ranked by how good each price is right now.", color = TextMain, style = MaterialTheme.typography.titleSmall)
        Text("Steam's price, the lowest we've seen, a key price when we already know one, and the price you'd like to pay. Tap a game for its full story.",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        // Both ways: the Sale plan has this list too while a sale is on.
        Text(if (live) "🏷️ Your Sale plan shows this list too  ›" else "🏷️ Planning for the next sale? Your Sale plan  ›", color = p.accent2,
            style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).semantics { role = Role.Button }
                .pressable { state.push(Screen.SalePlan) }.padding(vertical = 10.dp))
    }
}

@Composable
private fun RadarEmpty(state: AppState, connected: Boolean) {
    if (!connected) Glass(Modifier.fillMaxWidth(), padding = 16.dp) {
        Text("📡", fontSize = 30.sp)
        Text("Your Steam wishlist shows up here once the Steam store is connected. You sign in to Steam itself, inside this app; " +
            "your password goes only to Steam.", color = Muted, style = MaterialTheme.typography.bodyMedium)
        PrimaryButton("Connect Steam store", Modifier.fillMaxWidth()) { state.push(Screen.StoreLogin) }
    } else com.emotionalleaves.gamelibrary.ui.EmptyNote("📡", "Nothing on your wishlist to look at yet (it refreshes about once a day). Games you wishlist on Steam show up here.")
}

/** The one switch for wishlist notes (sales, 🎯 targets and free games share it). */
@Composable
private fun AlertsNote(state: AppState, on: Boolean, changed: () -> Unit) {
    val perm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip(if (on) "🔔 Wishlist notes on" else "🔕 Wishlist notes off", on) {
            setSaleAlerts(state, !on) { perm.launch(it) }; changed()
        }
        Text(if (on) "When a game reaches your 🎯 price or goes on sale, it's in one quiet note, never more than one nudge a day. The same drop is never told twice."
            else "Prices show here either way. Turn notes on to hear when a game reaches your 🎯 price.", color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

/** Turns the wishlist note on or off (the setting first, so the first check sees it). */
internal fun setSaleAlerts(state: AppState, on: Boolean, askPermission: (String) -> Unit) {
    state.scope.launch {
        withContext(Dispatchers.IO) { state.repo.db.set("sale_alerts", on) }
        com.emotionalleaves.gamelibrary.notify.SaleWorker.schedule(state.context, on)
        if (on && android.os.Build.VERSION.SDK_INT >= 33) askPermission(android.Manifest.permission.POST_NOTIFICATIONS)
        state.toast(if (on) "Wishlist notes on: sales and your 🎯 prices, together in one quiet note at most." else "Wishlist notes off.")
    }
}

/** One tap on or off the Sale plan's shortlist (off the main thread), then [done]. */
@Composable
internal fun rememberShortlistToggle(state: AppState, done: () -> Unit): (StoreHit, List<String>) -> Unit = remember(state) {
    { hit: StoreHit, tags: List<String> ->
        state.scope.launch {
            val t = withContext(Dispatchers.IO) {
                SaleStore(state.repo.db).toggle(hit, tags).also { SaleSeasonAlerts.schedule(state.context, state.repo) }
            }
            done()
            if (t.full) state.toast("Your shortlist holds ${SaleSeason.MAX_SHORTLIST}. Take one off to add another; a short list keeps choosing easy.")
            else if (t.added) state.toast("On your Sale plan's shortlist.")
        }
    }
}

private fun chipColor(k: Deals.Kind, accent: Color, soft: Color) = when (k) {
    Deals.Kind.TARGET -> accent
    Deals.Kind.LOWEST -> GoldFill
    Deals.Kind.GOOD -> GreenFill
    Deals.Kind.WAIT -> soft
}

/** "Target met 🎯", "Lowest we've seen", "Good deal" or "Wait — it's been cheaper": small and quiet. */
@Composable
fun DealChip(c: Deals.Chip) {
    val p = LocalPalette.current
    val col = readable(chipColor(c.kind, p.accent2, Muted))
    Text(c.text, color = col, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(col.copy(alpha = 0.14f)).padding(horizontal = 7.dp, vertical = 2.dp))
}

@Composable
private fun DealRow(state: AppState, d: Deals.Deal, hit: StoreHit, shortlisted: Boolean, fetchKey: Boolean, onOpen: () -> Unit,
                    onShortlist: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Glass(modifier.fillMaxWidth(), padding = 12.dp, onClick = onOpen) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DealCover(hit, Modifier.fillMaxWidth(0.3f).widthIn(max = 110.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(d.name, color = TextMain, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(d.priceText.ifEmpty { if (d.cents > 0) Prices.money(d.cents) else "Price not known yet" }, color = if (d.discount > 0) Green else Gold,
                        style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    // Beside the price when there's room; a narrow phone with large text gives it a second line.
                    if (d.lowest != null && d.lowest < d.cents) Text("lowest ${Prices.money(d.lowest)}", color = Muted, style = MaterialTheme.typography.labelMedium,
                        maxLines = 2, modifier = Modifier.weight(1f, fill = false))
                }
                d.chip?.let { DealChip(it) }
                Deals.targetLine(d)?.let { Text(it, color = if (d.targetMet) readable(p.accent2) else Muted, style = MaterialTheme.typography.labelMedium, maxLines = 2) }
                InstantGamingPrice(state, hit, IgStyle.CHIP, fetch = fetchKey)
                Text(if (shortlisted) "✓ Shortlisted" else "＋ Shortlist", color = if (shortlisted) Green else p.accent2,
                    style = MaterialTheme.typography.labelMedium, maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(12.dp)).background((if (shortlisted) Green else p.accent2).copy(alpha = 0.12f))
                        .semantics { role = Role.Button; stateDescription = if (shortlisted) "On your sale shortlist" else "Not on your sale shortlist" }
                        .pressable(onShortlist).heightIn(min = 40.dp).padding(horizontal = 12.dp, vertical = 11.dp))
            }
        }
    }
}

@Composable
private fun DealCover(h: StoreHit, modifier: Modifier) {
    Box(modifier) {
        Cover(h.appid, h.name, Modifier.fillMaxWidth().aspectRatio(460f / 215f), wide = true, small = true, radius = 8.dp)
        if (h.discount > 0) Text("-${h.discount}%", color = OnGold, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).clip(RoundedCornerShape(6.dp)).background(Green).padding(horizontal = 5.dp, vertical = 1.dp))
    }
}

// ---------------------------------------------------------------------------------------------- inside the Sale plan

/**
 * While a big sale is on, the Sale plan's wishlist section is the radar: the wishlist games on sale, best deal first,
 * each one tap from the shortlist, and a way into the whole radar.
 */
internal fun LazyListScope.saleRadarItems(state: AppState, d: DealRadarData, picked: Set<Int>, onPrice: (StoreHit) -> Unit, onToggle: (StoreHit) -> Unit) {
    val onSale = d.deals.filter { it.discount > 0 && it.cents > 0 }
    item(key = "radar_title") {
        SectionTitle("📡 What's on sale from your wishlist", Modifier.padding(top = 8.dp))
    }
    if (onSale.isEmpty()) item(key = "radar_none") {
        Text("Nothing from your wishlist is on sale right now. Prices can change during the sale; the radar keeps watching.",
            color = Muted, style = MaterialTheme.typography.bodySmall)
    }
    itemsIndexed(onSale.take(12), key = { _, x -> "radar${x.appid}" }) { i, x ->
        val hit = d.hits[x.appid] ?: return@itemsIndexed
        DealRow(state, x, hit, x.appid in picked, fetchKey = i < IG_LOOKUPS, onOpen = { onPrice(hit) }, onShortlist = { onToggle(hit) })
    }
    item(key = "radar_link") {
        DealRadarLink(state, if (onSale.size > 12) "See all ${onSale.size} on the Deal radar" else "The whole wishlist on the Deal radar")
    }
}

/** A quiet way into the radar (Discover, the Sale plan). */
@Composable
fun DealRadarLink(state: AppState, text: String = "Deal radar: your wishlist, best deals first", modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.accent2.copy(alpha = if (p.light) 0.08f else 0.12f))
        .border(1.dp, p.accent2.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
        .semantics(mergeDescendants = true) { role = Role.Button }.pressable { state.push(Screen.DealRadar) }
        .heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("📡", fontSize = 18.sp)
        Text(text, color = readable(p.accent2), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("›", color = readable(p.accent2), style = MaterialTheme.typography.titleMedium)
    }
}

// ---------------------------------------------------------------------------------------------- 🎯 on the price sheet

/**
 * "🎯 Tell me under $X" on a wishlist game's price sheet: suggestions (the lowest we've seen, 25% off, a round number)
 * and a slider in 25-cent steps. Shown only for games on your wishlist (the twice-daily check looks at those).
 */
@Composable
fun PriceTarget(state: AppState, hit: StoreHit, history: List<Prices.Point>?) {
    val p = LocalPalette.current
    var tick by remember { mutableIntStateOf(0) }
    val info by rememberIO(hit.appid to tick, null as Pair<Boolean, Int?>?) {
        state.repo.wishlist().any { it.appid == hit.appid } to DealStore(state.repo.db).target(hit.appid)
    }
    val (onWishlist, target) = info ?: return
    if (!onWishlist || hit.priceText.contains("Free", ignoreCase = true)) return
    val stats = remember(history) { history?.let { Prices.stats(it, com.emotionalleaves.gamelibrary.data.ProgressStore.now()) } }
    val regular = stats?.regular?.takeIf { stats.lowest < it }
    var editing by remember(hit.appid) { mutableStateOf(false) }
    fun save(cents: Int?) {
        state.scope.launch {
            withContext(Dispatchers.IO) { DealStore(state.repo.db).setTarget(hit.appid, cents) }
            editing = false; tick++
            state.toast(when {
                cents == null -> "Target removed."
                Deals.targetMet(cents, hit.priceCents) -> "🎯 It's already at or under ${Prices.money(cents)}. The Deal radar marks it."
                state.repo.db.bool("sale_alerts") -> "🎯 One quiet note when it's ${Prices.money(cents)} or less."
                else -> "🎯 Saved. The Deal radar marks it when it gets there."
            })
        }
    }
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(if (p.light) p.accent.copy(alpha = 0.06f) else p.card.copy(alpha = 0.55f))
        .border(1.dp, p.line.copy(alpha = if (p.light) 0.6f else 0.3f), shape), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val line = when {
            target == null -> "🎯 Tell me under a price…"
            Deals.targetMet(target, hit.priceCents) -> "🎯 Under your ${Prices.money(target)} right now"
            else -> "🎯 Telling you under ${Prices.money(target)}"
        }
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { role = Role.Button }.pressable { editing = !editing }
            .heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(line, color = if (target != null) readable(p.accent2) else TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (editing) "Hide" else if (target == null) "Set  ›" else "Change  ›", color = Muted, style = MaterialTheme.typography.labelMedium)
        }
        if (editing) TargetEditor(hit, stats?.lowest, regular, target, onSave = { save(it) }, onRemove = if (target != null) ({ save(null) }) else null)
    }
}

@Composable
private fun TargetEditor(hit: StoreHit, lowest: Int?, regular: Int?, target: Int?, onSave: (Int) -> Unit, onRemove: (() -> Unit)?) {
    val p = LocalPalette.current
    val presets = remember(hit.priceCents, lowest, regular) { Deals.presets(hit.priceCents, lowest, regular) }
    val max = remember(hit.priceCents, regular, target) { Deals.sliderMax(hit.priceCents, regular, target) }
    var cents by remember(hit.appid) { mutableIntStateOf(Deals.startAt(hit.priceCents, lowest, regular, target).coerceIn(100, max)) }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (presets.isNotEmpty()) Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { pr -> Chip(pr.label, cents == pr.cents) { cents = pr.cents } }
        }
        Text("Tell me under ${Prices.money(cents)}", color = TextMain, style = MaterialTheme.typography.titleMedium)
        Slider(cents.toFloat(), { v -> cents = Deals.snap(v.toInt()).coerceIn(100, max) }, valueRange = 100f..max.toFloat(),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Your price" },
            colors = SliderDefaults.colors(thumbColor = p.accent2, activeTrackColor = p.accent2, inactiveTrackColor = p.line.copy(alpha = 0.6f)))
        val note = when {
            Deals.targetMet(cents, hit.priceCents) -> "It's at or under that today."
            lowest != null && cents < lowest -> "Lower than we've ever seen it, so it may be a long wait. That's fine too."
            else -> "Prices are Steam's (US store). Checked twice a day while wishlist notes are on."
        }
        Text(note, color = Muted, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Save", Modifier.weight(1f)) { onSave(cents) }
            if (onRemove != null) SoftButton("Remove", Modifier.weight(1f)) { onRemove() }
        }
    }
}

// ---------------------------------------------------------------------------------------------- ✨ New for you

/** The showcase card's preview: two radar rows and a met target, drawn still. */
@Composable
internal fun DealsPreview() {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("📡 Your wishlist, best deals first", color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        listOf(Triple("The one you keep looking at", "$14.99", Deals.TARGET_MET), Triple("A short cozy one", "$7.49", Deals.LOWEST),
            Triple("That big RPG", "$39.99", Deals.WAIT)).forEach { (n, price, chip) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.card.copy(alpha = 0.6f))
                .border(1.dp, p.line.copy(alpha = 0.35f), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(n, color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    DealChip(chip)
                }
                Text(price, color = if (chip.kind == Deals.Kind.WAIT) Soft else Green, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}
