package com.petalquest.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.json.JSONObject

internal data class PhoneState(val locked: Boolean, val version: Long, val remaining: Int) {
    val canChange get() = !locked || remaining == 0
}

internal fun phoneState(data: JSONObject?): PhoneState? {
    val locked = data?.opt("locked") as? Boolean ?: return null
    val version = data.opt("version")?.toString()?.toLongOrNull() ?: return null
    val remaining = data.opt("days_remaining")?.toString()?.toIntOrNull() ?: return null
    if (version < 0 || remaining !in 0..7 || (!locked && remaining != 0)) return null
    return PhoneState(locked, version, remaining)
}

@Composable
fun PhoneAccessCard(access: JSONObject?, enabled: Boolean, loading: Boolean, retry: () -> Unit,
                    change: ((Boolean, Long, Int) -> Unit)? = null) {
    val state = phoneState(access)
    if (state == null) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.heightIn(min = 112.dp).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(if (loading) "Checking phone access…" else "Phone status unavailable",
                    style = MaterialTheme.typography.titleMedium)
                if (!loading) Button(onClick = retry) { Text("Retry phone status") }
            }
        }
        return
    }
    val (locked, version, remaining) = state
    var info by remember(state) { mutableStateOf(false) }
    val title = if (locked) "Phone Locked" else "Phone Unlocked"
    val colors = if (locked) listOf(Color(0xFF532639), Color(0xFF903D44))
        else listOf(Color(0xFF133D44), Color(0xFF196347))
    val accent = if (locked) Color(0xFFFFC6C3) else Color(0xFFA3F5CB)
    Surface(color = Color.Transparent, contentColor = Color.White,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(colors))
            .clickable(enabled = enabled && !loading, onClickLabel =
                if (change == null) "View phone status"
                else if (locked) "Confirm unlocking phone privilege" else "Confirm locking phone privilege") {
                if (change != null) change(!locked, version,remaining)
                else info = true
            }) {
        Column(Modifier.fillMaxWidth().heightIn(min = 132.dp).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (change != null) Switch(checked = !locked, onCheckedChange = null,
                    enabled = enabled && !loading,
                    colors = SwitchDefaults.colors(checkedTrackColor = accent, checkedThumbColor = colors.first(),
                        uncheckedTrackColor = accent, uncheckedThumbColor = colors.first(),
                        disabledUncheckedTrackColor = accent, disabledUncheckedThumbColor = colors.first()))
                else Text(if (locked) "🔒" else "🔓", style = MaterialTheme.typography.headlineMedium)
            }
            if (locked) {
                Text(if (remaining == 0) "Ready to unlock" else "${7 - remaining} / 7 good attitude days")
                val streak = petalProgress((7 - remaining) / 7f)
                LinearProgressIndicator(progress = { streak.value }, modifier = Modifier.fillMaxWidth(),
                    color = accent, trackColor = Color.White.copy(alpha = .2f))
            }
        }
    }
    if (info) AlertDialog(onDismissRequest = { info = false }, title = { Text(title) },
        text = { Text(when {
            !locked -> "Your phone privilege is active."
            remaining == 0 -> "A parent can unlock this privilege."
            remaining == 1 -> "1 more day with good attitude to unlock."
            else -> "$remaining more days with good attitude to unlock."
        }) }, confirmButton = { TextButton(onClick = { info = false }) { Text("OK") } })
}
