package com.emotionalleaves.gamelibrary.ui.screens

import com.emotionalleaves.gamelibrary.ui.TextMain
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.emotionalleaves.gamelibrary.data.SteamUrls
import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.ui.*
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.launch

/**
 * "Want to play together?" — a pretty little invitation card for a game (and, from a plan, its day and time) that you
 * can send to a friend through any app. Nothing is uploaded by Game Library; Android's share sheet does the sending.
 */
@Composable
fun InviteDialog(state: AppState, g: GameView, whenText: String?, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val c = Color(Genres.color(g.group))
    val line = whenText?.let { "$it · want to join? 🎮" } ?: "Want to play together sometime? 🎮"
    AlertDialog(onDismiss, containerColor = p.surface,
        title = { Text("💌 Invite someone", color = TextMain) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // The card itself: this exact picture is what gets shared.
                Column(Modifier.fillMaxWidth().recordInto(layer).clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(p.accentDeep, p.card, c.copy(alpha = 0.6f)))).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Cover(g.appid, g.name, Modifier.fillMaxWidth().aspectRatio(460f / 215f), wide = true, radius = 14.dp)
                    GameLogo(g.appid, g.name, Modifier.fillMaxWidth(), maxHeight = 56.dp, textStyle = MaterialTheme.typography.titleLarge)
                    Text(line, color = TextMain, style = MaterialTheme.typography.titleMedium)
                    Text("Sent with Game Library ✨", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                Text("Sends a picture plus the game's Steam link, through whichever app you pick.", color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Start)
            }
        },
        confirmButton = {
            TextButton({
                // A little "sent off" tick as the invitation leaves.
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                shareInvite(state, layer, g, line, onDismiss)
            }) { Text("Share", color = p.accent2) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Not now", color = Muted) } })
}

private fun shareInvite(state: AppState, layer: androidx.compose.ui.graphics.layer.GraphicsLayer, g: GameView, line: String, onDone: () -> Unit) {
    state.scope.launch {
        // Take the picture before the dialog closes: closing releases the layer.
        val bmp: android.graphics.Bitmap? = runCatching { layer.toImageBitmap().asAndroidBitmap() }.getOrNull()
        onDone()
        val uri: android.net.Uri? = bmp?.let { b ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val dir = java.io.File(state.context.cacheDir, "share").apply { mkdirs() }
                    val f = java.io.File(dir, "invite.png")
                    f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    androidx.core.content.FileProvider.getUriForFile(state.context, state.context.packageName + ".files", f)
                }.getOrNull()
            }
        }
        val text = "${g.name}: $line\n${SteamUrls.store(g.appid)}"
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).putExtra(android.content.Intent.EXTRA_TEXT, text)
        if (uri != null) send.setType("image/png").putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        else send.setType("text/plain")
        state.launchingExternal()
        state.context.startActivity(android.content.Intent.createChooser(send, "Invite someone to play").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
