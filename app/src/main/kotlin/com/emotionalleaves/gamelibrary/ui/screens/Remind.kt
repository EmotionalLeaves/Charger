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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

/**
 * "🔔 Remind me gently": the plan-reminder switch and its tiny time picker. Shown on the Play plan and in Settings
 * (both read and write the same settings). Off unless you turn it on.
 */
@Composable
fun RemindToggle(state: AppState, startOpen: Boolean = false) {
    val repo = state.repo
    val ctx = state.context
    val p = LocalPalette.current
    var on by remember { mutableStateOf(repo.db.bool(Reminders.ON)) }
    var times by remember { mutableStateOf(Reminders.times(repo.db)) }
    var open by remember { mutableStateOf(startOpen) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Without permission nothing could ever arrive, so don't pretend it's on.
        if (!granted) { on = false; Reminders.setOn(ctx, repo.db, false); state.toast("Notifications are off for Game Library, so reminders can't show. You can allow them in Android settings.") }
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
                if (v && android.os.Build.VERSION.SDK_INT >= 33) perm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                Reminders.setOn(ctx, repo.db, v)
                if (v && (android.os.Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED))
                    state.toast("Okay. At most one a day, and never after 10 pm. 🌙")
            }, colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = Color.White))
        }
        if (on && !open) Text("⏰ " + listOf(times.morning, times.afternoon, times.evening).joinToString(" · ") { Remind.label(it) } +
            " · any time ${Remind.label(times.anyTime)}  ›", color = p.accent2, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.pressable { open = true }.padding(vertical = 10.dp))
        if (on && open) {
            fun save(t: Remind.Times) { times = t; Reminders.saveTimes(repo.db, t); Reminders.kick(ctx) }
            TimeRow("🌅 Morning", times.morning) { save(times.copy(morning = it)) }
            Row(Modifier.padding(start = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Weekends only", !times.weekdayMornings) { save(times.copy(weekdayMornings = false)) }
                Chip("Every day", times.weekdayMornings) { save(times.copy(weekdayMornings = true)) }
            }
            TimeRow("☀️ Afternoon", times.afternoon) { save(times.copy(afternoon = it)) }
            TimeRow("🌙 Evening", times.evening) { save(times.copy(evening = it)) }
            TimeRow("🎮 Any time", times.anyTime) { save(times.copy(anyTime = it)) }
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
