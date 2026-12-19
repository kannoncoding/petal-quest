package com.petalquest.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject

@Composable
fun PhoneAccessCard(access: JSONObject?, enabled: Boolean = true, change: ((Boolean, Long) -> Unit)? = null) {
    if (access == null || !access.has("locked") || !access.has("version")) return
    val locked = access.getBoolean("locked")
    val version = access.getLong("version")
    val remaining = access.optInt("days_remaining", 7).coerceIn(0, 7)
    var info by remember(access) { mutableStateOf(false) }
    val title = if (locked) "Phone Locked" else "Phone Unlocked"
    PetalCard(onClick = {
        if (change != null && (!locked || remaining == 0)) change(!locked, version)
        else info = true
    }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(if (locked) "🔒" else "🔓", style = MaterialTheme.typography.headlineSmall)
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (locked) Text(if (remaining == 0) "Ready to unlock" else "${7 - remaining} / 7 good attitude days")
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
