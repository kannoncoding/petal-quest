package com.petalquest.core.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

@Composable
private fun appearanceMode(): String {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("app-appearance", Context.MODE_PRIVATE) }
    var mode by remember(preferences) { mutableStateOf(preferences.getString("theme", "system") ?: "system") }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "theme") mode = prefs.getString("theme", "system") ?: "system"
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return mode
}

@Composable
fun preferredDarkTheme(): Boolean = when (appearanceMode()) {
    "light" -> false
    "dark" -> true
    else -> isSystemInDarkTheme()
}

@Composable
fun AppearanceTheme(content: @Composable () -> Unit) {
    PetalTheme(role = PetalRole.Parent, content = content)
}

@Composable
fun AppearanceSettings() {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val selected = appearanceMode()
    TextButton(onClick = { open = true }) { Text("Appearance") }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("Appearance") },
        text = { Column {
            Text("Language: English")
            listOf("light" to "Light", "dark" to "Dark", "system" to "Follow system").forEach { (mode, label) ->
                TextButton(onClick = {
                    context.getSharedPreferences("app-appearance", Context.MODE_PRIVATE).edit().putString("theme", mode).apply()
                }) { Text(if (selected == mode) "$label · selected" else label) }
            }
        } }, confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } })
}
