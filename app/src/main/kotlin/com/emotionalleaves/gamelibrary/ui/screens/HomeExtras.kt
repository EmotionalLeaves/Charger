package com.emotionalleaves.gamelibrary.ui.screens

import android.app.StatusBarManager
import android.graphics.drawable.Icon
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emotionalleaves.gamelibrary.R
import com.emotionalleaves.gamelibrary.tile.TilePick
import com.emotionalleaves.gamelibrary.ui.AppIcons
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Glass
import com.emotionalleaves.gamelibrary.ui.Gold
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.SectionTitle
import com.emotionalleaves.gamelibrary.ui.SoftButton
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.fadingHScroll
import com.emotionalleaves.gamelibrary.ui.pressable

/** Settings: pick the home-screen icon. */
@Composable
fun AppIconCard(state: AppState) {
    val ctx = state.context
    var current by remember { mutableStateOf(AppIcons.current(ctx)) }
    Glass {
        SectionTitle("🖼️ App icon")
        Text("How Game Library looks on your home screen.", color = Muted, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fadingHScroll(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppIcons.offered(java.time.LocalDate.now().monthValue, current).forEach { c ->
                val on = c == current
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable {
                    if (on) return@pressable
                    if (AppIcons.apply(ctx, c)) {
                        current = c
                        state.sfx.play("sparkle", 0.5f)
                        state.toast("${c.label} it is! Your home screen may take a moment to update. On some phones the icon leaves the home screen: find Game Library in your app list to put it back.")
                    } else state.toast("This phone didn't let us change the icon.")
                }) {
                    IconPreview(c.icon, on)
                    Text(c.label, color = if (on) TextMain else Muted, style = MaterialTheme.typography.labelSmall)
                    if (c.months.isNotEmpty()) Text("Seasonal", color = Gold, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun IconPreview(res: Int, selected: Boolean) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val px = with(LocalDensity.current) { 54.dp.roundToPx() }
    val bmp = remember(res, px) { AppIcons.preview(ctx, res, px)?.asImageBitmap() }
    Box(Modifier.size(54.dp).clip(CircleShape).background(LocalPalette.current.cardHi)
        .border(3.dp, if (selected) Color.White else Color.Transparent, CircleShape)) {
        if (bmp != null) Image(bmp, contentDescription = null, modifier = Modifier.fillMaxSize())
    }
}

/** Settings: how to put the "Play a game" tile in Quick Settings (and, on Android 13+, a button that asks for you). */
@Composable
fun QuickTileCard(state: AppState) {
    val ctx = state.context
    Glass {
        SectionTitle("⚡ Quick Settings tile")
        Text("Start today's game straight from your notification shade, wherever you are. ${TilePick.HOW_TO}",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        if (Build.VERSION.SDK_INT >= 33) SoftButton("Add ‘Play a game’ tile", Modifier.fillMaxWidth()) {
            runCatching {
                ctx.getSystemService(StatusBarManager::class.java).requestAddTileService(
                    TilePick.component(ctx), ctx.getString(R.string.tile_play_label), Icon.createWithResource(ctx, R.drawable.ic_tile_play),
                    ctx.mainExecutor,
                ) { code -> state.toast(TilePick.addResultMessage(code)) }
            }.onFailure { state.toast(TilePick.addResultMessage(-1)) }
        }
    }
}
