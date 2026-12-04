package com.emotionalleaves.gamelibrary.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.emotionalleaves.gamelibrary.domain.Remind
import com.emotionalleaves.gamelibrary.notify.Reminders
import com.emotionalleaves.gamelibrary.ui.AppState
import com.emotionalleaves.gamelibrary.ui.Chip
import com.emotionalleaves.gamelibrary.ui.IconTap
import com.emotionalleaves.gamelibrary.ui.LocalPalette
import com.emotionalleaves.gamelibrary.ui.Muted
import com.emotionalleaves.gamelibrary.ui.Soft
import com.emotionalleaves.gamelibrary.ui.TextMain
import com.emotionalleaves.gamelibrary.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "🔔 Remind me gently": the plan-reminder switch and its tiny time picker. Shown on the Play plan and in Settings
 * (both read and write the same settings). Off unless you turn it on.
 */
@Composable
fun RemindToggle(state: AppState, startOpen: Boolean = false) {
    val repo = state.repo
    val ctx = state.context
    val p = LocalPalette.current
    // Read once off the main thread; until then the switch shows off and the times stay folded.
    var on by remember { mutableStateOf(false) }
    var times by remember { mutableStateOf<Remind.Times?>(null) }
    LaunchedEffect(Unit) {
        val (o, t) = withContext(Dispatchers.IO) { repo.db.bool(Reminders.ON) to Reminders.times(repo.db) }
        on = o; times = t
    }
    var open by remember { mutableStateOf(startOpen) }
    fun io(block: () -> Unit) { state.scope.launch(Dispatchers.IO) { runCatching(block) } }
    val confirm = "Okay. At most one a day, and never after 10 pm. 🌙"
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Without permission nothing could ever arrive, so don't pretend it's on.
        if (!granted) { on = false; io { Reminders.setOn(ctx, repo.db, false) }; state.toast("Notifications are off for Game Library, so reminders can't show. You can allow them in Android settings.") }
        else state.toast(confirm)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("🔔 Remind me gently", color = TextMain, style = MaterialTheme.typography.titleSmall)
                Text("One quiet nudge on a day you planned something, at its time. Never if you've played it already.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            Switch(on, { v ->
                on = v
                io { Reminders.setOn(ctx, repo.db, v) }
                val granted = android.os.Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                // Asked only when it's missing; the answer says "Okay" (or why it can't) once you've chosen.
                if (v && !granted) perm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                else if (v) state.toast(confirm)
            }, enabled = times != null, colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = Color.White),
                modifier = Modifier.semantics { contentDescription = "Remind me gently" })
        }
        val cur = times ?: return@Column
        if (on && !open) Text("⏰ " + listOf(cur.morning, cur.afternoon, cur.evening).joinToString(" · ") { Remind.label(it) } +
            " · any time ${Remind.label(cur.anyTime)}  ›", color = p.accent2, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).semantics { role = Role.Button; contentDescription = "Reminder times: morning ${Remind.label(cur.morning)}, afternoon ${Remind.label(cur.afternoon)}, evening ${Remind.label(cur.evening)}, any time ${Remind.label(cur.anyTime)}. Change" }
                .pressable { open = true }.heightIn(min = 44.dp).padding(vertical = 12.dp))
        if (on && open) {
            fun save(t: Remind.Times) { times = t; io { Reminders.saveTimes(repo.db, t); Reminders.kick(ctx) } }
            TimeRow("🌅 Morning", cur.morning) { save(cur.copy(morning = it)) }
            Row(Modifier.padding(start = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Weekends only", !cur.weekdayMornings) { save(cur.copy(weekdayMornings = false)) }
                Chip("Every day", cur.weekdayMornings) { save(cur.copy(weekdayMornings = true)) }
            }
            TimeRow("☀️ Afternoon", cur.afternoon) { save(cur.copy(afternoon = it)) }
            TimeRow("🌙 Evening", cur.evening) { save(cur.copy(evening = it)) }
            TimeRow("🎮 Any time", cur.anyTime) { save(cur.copy(anyTime = it)) }
            Text("Quiet from 10 pm to 8 am, and never while you're already in the app.", color = Muted,
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** One time of day with ‹ › to move it by half an hour. */
@Composable
private fun TimeRow(label: String, minutes: Int, onChange: (Int) -> Unit) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextMain, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconTap("$label earlier", onClick = { onChange(Remind.step(minutes, -1)) }) { Text("‹", color = p.accent2, style = MaterialTheme.typography.titleLarge) }
        Text(Remind.label(minutes), color = TextMain, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(76.dp))
        IconTap("$label later", onClick = { onChange(Remind.step(minutes, 1)) }) { Text("›", color = p.accent2, style = MaterialTheme.typography.titleLarge) }
    }
}
