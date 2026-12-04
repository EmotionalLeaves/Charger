package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.OnGold
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.data.CloudParse
import com.emotionalleaves.gamelibrary.data.Rec
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.Cover
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.Green
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.PrimaryButton
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.holoFoil
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Small badges showing which cloud services stream a game. */
@Composable
fun CloudBadges(state: AppState, appid: Int, modifier: Modifier = Modifier) {
    val gfn = appid in state.gfn
    val boost = appid in state.boost
    if (!gfn && !boost) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (gfn) Badge("GFN", Color(0xFF76B900))
        if (boost) Badge("BOOST", Color(0xFF7C3AED))
    }
}

@Composable
private fun Badge(t: String, c: Color) = Text(t, color = Color.White, fontSize = 8.sp, style = MaterialTheme.typography.labelSmall,
    modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(c).padding(horizontal = 4.dp, vertical = 1.dp))

/** Row of chips to pick the cloud mode. */
@Composable
fun CloudModeChips(state: AppState, lead: (@Composable () -> Unit)? = null) {
    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        lead?.invoke()
        CloudParse.MODES.forEach { (k, v) ->
            Chip(if (k.isEmpty()) "☁️ $v" else v, state.cloudMode == k, if (k == "gfn") Color(0xFF76B900) else if (k == "boost") Color(0xFF7C3AED) else LocalPalette.current.accent) {
                state.setCloud(k)
                if (k.isNotEmpty() && state.cloudLoaded && state.gfn.isEmpty() && state.boost.isEmpty()) state.scope.launch {
                    state.toast("Checking which games stream on ${v}…"); state.repo.refreshCloud(force = true); state.reloadCloud()
                }
            }
        }
    }
}

/** "Games you might like": store games that match what you actually play. */
@Composable
fun DiscoverScreen(state: AppState) {
    val repo = state.repo
    val version by repo.version.collectAsState()
    val recs by rememberIO(version, null as List<Rec>?) { repo.recs() }
    val wish by rememberIO(version, emptyList<com.emotionalleaves.gamelibrary.data.StoreHit>()) { repo.wishlist() }
    LaunchedEffect(Unit) { if (repo.storeConnected) runCatching { repo.refreshWishlist() } }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (withContext(Dispatchers.IO) { repo.recs() }.isEmpty()) { loading = true; runCatching { repo.refreshRecs(force = true) }; loading = false }
    }
    var sort by remember { mutableStateOf("match") }
    var query by rememberSaveable { mutableStateOf("") }
    // Searching waits until you pause typing, then asks the store.
    // Results remember which query they're for, so old ones never show under new typing.
    val searched by androidx.compose.runtime.produceState("" to (null as List<Rec>?), query) {
        if (query.isBlank()) return@produceState
        kotlinx.coroutines.delay(500)
        value = query to withContext(Dispatchers.IO) { runCatching { repo.searchStore(query) }.getOrDefault(emptyList()) }.map { Rec(it, 0.0, emptyList()) }
    }
    val found = searched.second.takeIf { searched.first == query }
    val freebies by rememberIO(version, emptyList<com.emotionalleaves.gamelibrary.data.StoreHit>()) { repo.freeToKeep().orEmpty() }
    val friendFavs by androidx.compose.runtime.produceState(emptyList<Pair<com.emotionalleaves.gamelibrary.data.StoreHit, Int>>(), version) {
        value = runCatching { repo.friendFavorites() }.getOrDefault(emptyList())
    }
    val friendCounts by rememberIO(recs, emptyMap<Int, Int>()) { recs?.let { l -> repo.friendOwnCounts(l.map { it.hit.appid }) } ?: emptyMap() }
    val shown = recs?.filter { state.cloudMode.isEmpty() || state.cloudOk(it.hit.appid) }?.let { l ->
        when (sort) {
            "sale" -> l.filter { it.hit.discount > 0 }.sortedByDescending { it.hit.discount }
            "cheap" -> l.filter { it.hit.priceCents in 1..1000 || it.hit.priceText.contains("Free", true) }.sortedBy { it.hit.priceCents }
            "friends" -> l.filter { (friendCounts[it.hit.appid] ?: 0) > 0 }.sortedByDescending { friendCounts[it.hit.appid] ?: 0 }
            else -> l
        }
    }
    // Price history: a calm verdict per game, and a sheet with its price over time.
    var priceFor by remember { mutableStateOf<com.emotionalleaves.gamelibrary.data.StoreHit?>(null) }
    val verdicts by rememberIO(recs to wish, emptyMap<Int, com.emotionalleaves.gamelibrary.domain.Prices.Verdict>()) {
        runCatching { repo.priceVerdicts(wish + recs.orEmpty().map { it.hit }) }.getOrDefault(emptyMap())
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        ScreenBar(state, feature("discover").title)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchField(query, "Search the Steam store…") { query = it }
                    Text("Picked by what you play most. No ads, nothing sponsored.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    CloudModeChips(state)
                    if (freebies.isNotEmpty()) StoreRow(state, "🎁 Free to keep right now", freebies) { "100% off" }
                    if (friendFavs.isNotEmpty()) StoreRow(state, "👥 Popular with your friends", friendFavs.map { it.first }) { h ->
                        friendFavs.firstOrNull { it.first.appid == h.appid }?.second?.let { "$it friends" } ?: ""
                    }
                    if (wish.isNotEmpty()) { WishlistRow(state, wish, verdicts) { priceFor = it }; DealRadarLink(state) }
                    else {
                        // Without a wishlist there's still something to be told about: free-to-keep games.
                        var on by remember { mutableStateOf(repo.db.bool("sale_alerts")) }
                        val perm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
                        Chip(if (on) "🔔 Free game alerts on" else "🔕 Tell me when a game is free to keep", on) {
                            on = !on; val v = on
                            repo.db.set("sale_alerts", v)   // before scheduling, so the first check sees it
                            com.emotionalleaves.gamelibrary.notify.SaleWorker.schedule(state.context, v)
                            state.toast(if (v) "I'll tell you when a game is free to keep: one quiet note at most, on a day nothing else has nudged you. (Settings → Notifications has them all.)" else "Free game alerts off.")
                            if (v && android.os.Build.VERSION.SDK_INT >= 33) perm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                        if (!repo.storeConnected) Text("💜 Connect the Steam store in Settings to see your wishlist here ›", color = LocalPalette.current.accent2,
                            style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).pressable { state.go(4) }.padding(vertical = 10.dp))
                    }
                    Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf("match" to "✨ Best match", "sale" to "🏷️ On sale", "cheap" to "💸 Under $10") +
                            (if (friendCounts.isNotEmpty()) listOf("friends" to "👥 Friends have it") else emptyList())).forEach { (k, v) -> Chip(v, sort == k) { sort = k } }
                    }
                }
            }
            when {
                query.isNotBlank() -> when {
                    found == null -> items(2, key = { "ph$it" }) { com.emotionalleaves.gamelibrary.ui.Placeholder(300.dp) }
                    found!!.isEmpty() -> item { com.emotionalleaves.gamelibrary.ui.EmptyNote("🔍", "Nothing in the store matches \"$query\" (games you own are left out). Fewer words often help.",
                        action = "Clear search") { query = "" } }
                    else -> items(found!!, key = { "s${it.hit.appid}" }) { r -> RecCard(state, r, Modifier.animateItem(), lookUpLength = false, verdict = verdicts[r.hit.appid]) { priceFor = r.hit } }
                }
                loading || recs == null -> {
                    item(key = "looking") { Text("Looking through the Steam store for you…", color = Muted, style = MaterialTheme.typography.bodySmall) }
                    items(2, key = { "ph$it" }) { com.emotionalleaves.gamelibrary.ui.Placeholder(300.dp) }
                }
                shown.isNullOrEmpty() -> item {
                    // Filtered down to nothing: the way out is the filter, not a refresh.
                    if (state.cloudMode.isNotEmpty()) com.emotionalleaves.gamelibrary.ui.EmptyNote("☁️", "Nothing here streams on that service yet.", action = "Show all games") { state.setCloud("") }
                    else if (sort != "match") com.emotionalleaves.gamelibrary.ui.EmptyNote("🌿", "Nothing fits that filter right now. Prices change, so it may later.", action = "Show best matches") { sort = "match" }
                    else com.emotionalleaves.gamelibrary.ui.EmptyNote("🛒", "No suggestions yet. Play a little and check back, or look again now.", action = "Refresh") {
                        state.scope.launch { loading = true; runCatching { repo.refreshRecs(force = true) }; loading = false }
                    }
                }
                else -> {
                    items(shown, key = { it.hit.appid }) { r -> RecCard(state, r, Modifier.animateItem(), verdict = verdicts[r.hit.appid]) { priceFor = r.hit } }
                    item {
                        SoftButton("Find fresh suggestions", Modifier.fillMaxWidth()) {
                            state.scope.launch { loading = true; val n = runCatching { repo.refreshRecs(force = true) }.getOrDefault(0); loading = false; state.toast("$n suggestions.") }
                        }
                    }
                }
            }
        }
    }
    priceFor?.let { h -> PriceSheet(state, h) { priceFor = null } }
    }
}

@Composable
private fun RecCard(state: AppState, r: Rec, modifier: Modifier, lookUpLength: Boolean = true,
                    verdict: com.emotionalleaves.gamelibrary.domain.Prices.Verdict? = null, onPrice: () -> Unit = {}) {
    val p = LocalPalette.current
    var trailer by remember { mutableStateOf(false) }
    Glass(modifier, padding = 0.dp) {
        Box(Modifier.fillMaxWidth().aspectRatio(460f / 215f).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).holoFoil(false)
            .pressable { trailer = !trailer }) {
            Cover(r.hit.appid, r.hit.name, Modifier.fillMaxSize(), wide = true, radius = 0.dp)
            if (trailer) {
                val media by androidx.compose.runtime.produceState(null as com.emotionalleaves.gamelibrary.data.Media?, r.hit.appid) { value = state.repo.media(r.hit.appid) }
                media?.trailers?.firstOrNull()?.let { TrailerLayer(it.third, Modifier.fillMaxSize()) }
            } else Text("▶", color = Color.White, fontSize = 30.sp, modifier = Modifier.align(Alignment.Center).semantics { contentDescription = "Play the trailer" }.clip(androidx.compose.foundation.shape.CircleShape)
                .background(Color(0x88000000)).padding(horizontal = 16.dp, vertical = 6.dp))
            // The art melts into the card below it (in every theme and mode, not into a fixed navy band).
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, p.card.copy(alpha = 0.85f)))))
            if (r.hit.discount > 0) Text("-${r.hit.discount}%", color = OnGold, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(8.dp)).background(Green).padding(horizontal = 8.dp, vertical = 2.dp))
            CloudBadges(state, r.hit.appid, Modifier.align(Alignment.TopStart).padding(10.dp))
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.hit.name, style = MaterialTheme.typography.titleMedium, color = TextMain, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(r.hit.priceText.ifEmpty { "—" }, color = if (r.hit.discount > 0) Green else Gold, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).semantics { contentDescription = "Price ${r.hit.priceText}. Tap for its price history" }
                        .pressable(onPrice).padding(horizontal = 6.dp, vertical = 8.dp))
            }
            if (verdict != null) PriceChip(verdict, onPrice)
            if (r.because.isNotEmpty()) Text("Because you love ${r.because.joinToString(" and ")}", color = p.accent2, style = MaterialTheme.typography.bodySmall)
            val owners by rememberIO(r.hit.appid, emptyList<com.emotionalleaves.gamelibrary.data.Repo.FriendOwner>()) { state.repo.friendsWhoOwn(r.hit.appid) }
            // Search results only show a length we already know (looking each one up would queue dozens of slow requests).
            val len by rememberIO(r.hit.appid, 0) { if (lookUpLength) state.repo.lengthFor(r.hit.appid) else state.repo.knownLength(r.hit.appid) }
            if (len > 0) Text("⏱️ About ${com.emotionalleaves.gamelibrary.domain.Logic.fmtHours(len)} for most players", color = Muted, style = MaterialTheme.typography.labelSmall)
            if (owners.isNotEmpty()) Text("👥 " + friendOwnersLine(owners), color = TextMain, style = MaterialTheme.typography.bodySmall)
            Text((if (r.hit.reviews > 0) "👍 ${r.hit.reviewPct}% of ${"%,d".format(r.hit.reviews)} reviews" else "No reviews yet") + if (r.hit.released.isNotEmpty()) " · ${r.hit.released}" else "",
                color = Muted, style = MaterialTheme.typography.labelSmall)
            com.emotionalleaves.gamelibrary.ui.ButtonPair({ m -> PrimaryButton("Store page", m) { state.openUrl(SteamUrls.store(r.hit.appid)) } },
                { m -> SoftButton("Not for me", m) { state.scope.launch(Dispatchers.IO) { repo(state).hideRec(r.hit.appid) }; state.toast("Hidden. You won't see it here again.") } },
                Modifier.padding(top = 4.dp))
        }
    }
}

private fun repo(state: AppState) = state.repo

@Composable
private fun StoreRow(state: AppState, title: String, hits: List<com.emotionalleaves.gamelibrary.data.StoreHit>, extra: (com.emotionalleaves.gamelibrary.data.StoreHit) -> String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            hits.forEach { h ->
                Column(Modifier.width(150.dp).pressable { state.openUrl(SteamUrls.store(h.appid)) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box {
                        Cover(h.appid, h.name, Modifier.fillMaxWidth().aspectRatio(460f / 215f), wide = true, radius = 10.dp)
                        if (h.discount > 0) Text("-${h.discount}%", color = OnGold, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(6.dp)).background(Green).padding(horizontal = 6.dp, vertical = 1.dp))
                        CloudBadges(state, h.appid, Modifier.align(Alignment.BottomStart).padding(4.dp))
                    }
                    Text(h.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOf(h.priceText.ifEmpty { "—" }, extra(h)).filter { it.isNotEmpty() }.joinToString(" · "),
                        color = if (h.discount > 0) Green else Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Wishlist cards that look up their Instant Gaming price as the row opens (the rest wait for their price sheet). */
private const val IG_ROW_LOOKUPS = 10

@Composable
private fun WishlistRow(state: AppState, wish: List<com.emotionalleaves.gamelibrary.data.StoreHit>,
                        verdicts: Map<Int, com.emotionalleaves.gamelibrary.domain.Prices.Verdict>, onOpen: (com.emotionalleaves.gamelibrary.data.StoreHit) -> Unit) {
    val sales = wish.count { it.discount > 0 }
    // Games without enough price history yet can still be the lowest seen by the older one-number memory.
    val lowest by rememberIO(wish to verdicts, emptySet<Int>()) { wish.take(30).filter { it.appid !in verdicts && state.repo.isLowestSeen(it) }.map { it.appid }.toSet() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        var on by remember { mutableStateOf(state.repo.db.bool("sale_alerts")) }
        val perm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
        com.emotionalleaves.gamelibrary.ui.TitleWithControls({ m ->
            Text(if (sales > 0) "💜 Your wishlist · $sales on sale now" else "💜 Your wishlist", style = MaterialTheme.typography.titleMedium, color = TextMain, modifier = m)
        }, stackBelow = 360.dp) {
            Chip(if (on) "🔔 Sale alerts on" else "🔕 Sale alerts", on) {
                on = !on; state.repo.db.set("sale_alerts", on)
                com.emotionalleaves.gamelibrary.notify.SaleWorker.schedule(state.context, on)
                if (on && android.os.Build.VERSION.SDK_INT >= 33) perm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                state.toast(if (on) "I'll tell you when something on your wishlist goes on sale, or a game is free to keep, together in one quiet note. Never more than one nudge a day." else "Sale alerts off.")
            }
        }
        Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            wish.take(30).forEachIndexed { i, h ->
                Column(Modifier.width(150.dp).pressable { onOpen(h) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box {
                        Cover(h.appid, h.name, Modifier.fillMaxWidth().aspectRatio(460f / 215f), wide = true, radius = 10.dp)
                        if (h.discount > 0) Text("-${h.discount}%", color = OnGold, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(6.dp)).background(Green).padding(horizontal = 6.dp, vertical = 1.dp))
                        CloudBadges(state, h.appid, Modifier.align(Alignment.BottomStart).padding(4.dp))
                    }
                    Text(h.name, color = TextMain, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(h.priceText.ifEmpty { "—" }, color = if (h.discount > 0) Green else Muted, style = MaterialTheme.typography.labelMedium)
                    val v = verdicts[h.appid]
                    if (v != null) PriceChip(v)
                    else if (h.appid in lowest) Text("✨ Lowest we've seen", color = Gold, style = MaterialTheme.typography.labelSmall)
                    // Only the first few look it up; the rest show what's remembered (their price sheet looks).
                    InstantGamingPrice(state, h, IgStyle.LINE, fetch = i < IG_ROW_LOOKUPS)
                }
            }
        }
    }
}
