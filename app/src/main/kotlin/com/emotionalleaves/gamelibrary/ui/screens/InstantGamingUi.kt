package com.emotionalleaves.gamelibrary.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.emotionalleaves.gamelibrary.data.InstantGamingStore
import com.emotionalleaves.gamelibrary.data.StoreHit
import com.emotionalleaves.gamelibrary.domain.InstantGaming
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where the Instant Gaming price shows, from quietest to fullest. */
enum class IgStyle {
    /** A plain line under a small card (the card itself opens the price sheet). */
    LINE,
    /** A small tappable label in a list row; shows only when there's a price or "out of stock". */
    CHIP,
    /** The price sheet: always a row (price, or a way to look), tappable, with the one-time explanation. */
    ROW,
}

/**
 * The Instant Gaming price for a store game, asked for while this is on screen (never in the background). Shows nothing
 * when it's turned off in Settings or the game is free. [fetch] false: only what's already remembered.
 */
@Composable
fun InstantGamingPrice(state: AppState, hit: StoreHit, style: IgStyle, modifier: Modifier = Modifier, fetch: Boolean = true) {
    val store = remember(state.repo) { InstantGamingStore(state.repo.db) }
    if (!store.enabled || hit.appid <= 0 || hit.priceText.contains("Free", ignoreCase = true)) return
    val result by produceState(null as InstantGaming.Result?, hit.appid, fetch) {
        value = withContext(Dispatchers.IO) { store.cached(hit.appid) }
        if (fetch) {
            val got = runCatching { store.lookup(hit.appid, hit.name) }
            got.getOrNull()?.let { value = it }
            // Something unexpected: show the look-up link rather than "Checking…" forever.
            if (got.isFailure && value == null) value = InstantGaming.Result(InstantGaming.Status.FAILED, null, System.currentTimeMillis() / 1000)
        }
    }
    val p = LocalPalette.current
    val r = result
    val line = InstantGaming.line(r, hit.priceCents)
    val url = r?.offer?.takeIf { r.status == InstantGaming.Status.FOUND }?.let { InstantGaming.productUrl(it) }
    fun open(u: String) { if (InstantGaming.safeUrl(u)) state.openUrl(u) }
    when (style) {
        IgStyle.LINE -> if (line != null) Text(line, color = if (r?.offer?.inStock == true) p.accent2 else Muted,
            style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = modifier)
        IgStyle.CHIP -> if (line != null && url != null) Text(line, color = if (r?.offer?.inStock == true) p.accent2 else Muted,
            style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = modifier.clip(RoundedCornerShape(8.dp)).background(p.accent2.copy(alpha = 0.10f))
                .semantics { role = Role.Button; contentDescription = "$line. Opens Instant Gaming in your browser" }
                .pressable { open(url) }.padding(horizontal = 7.dp, vertical = 3.dp))
        IgStyle.ROW -> Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val text = when {
                r == null -> "🔑 Checking Instant Gaming…"
                line != null -> "$line  ›"
                else -> "${InstantGaming.LOOK}  ›"
            }
            val target = url ?: InstantGaming.searchUrl(hit.name)
            // Light: a pale wash of the link colour (a see-through white card vanished on the white sheet).
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp))
                .background(if (p.light) p.accent2.copy(alpha = 0.08f) else p.card.copy(alpha = 0.55f))
                .border(1.dp, p.line.copy(alpha = if (p.light) 0.6f else 0.3f), RoundedCornerShape(12.dp))
                .then(if (r != null) Modifier.semantics { role = Role.Button; contentDescription = "$text. Opens Instant Gaming in your browser" }.pressable { open(target) } else Modifier)
                .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(text, color = if (r?.offer?.inStock == true) p.accent2 else Muted, style = MaterialTheme.typography.labelLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            var seen by remember { mutableStateOf(store.infoSeen) }
            if (!seen && r != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(InstantGaming.INFO, color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                // A real (if quiet) button: the theme's link colour, not the faint "soft" grey.
                Text("Okay", color = p.accent2, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).semantics { role = Role.Button }
                        .pressable { seen = true; store.infoSeen = true }.heightIn(min = 40.dp).padding(horizontal = 10.dp, vertical = 10.dp))
            }
        }
    }
}
