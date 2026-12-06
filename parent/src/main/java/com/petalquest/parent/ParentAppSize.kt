package com.petalquest.parent

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

private enum class AppSize(val label: String, val scale: Float) {
    Compact("Compact", 0.85f),
    Standard("Standard", 1f),
    Large("Large", 1.15f)
}

@Composable
private fun sizePreferences() =
    LocalContext.current.getSharedPreferences("parent-app-size", Context.MODE_PRIVATE)

@Composable
private fun selectedSize(prefs: SharedPreferences): AppSize {
    fun read() = AppSize.entries.firstOrNull { it.name == prefs.getString("size", null) }
        ?: AppSize.Standard
    var selected by remember(prefs) { mutableStateOf(read()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "size") selected = read()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return selected
}

@Composable
internal fun ParentAppSizing(content: @Composable () -> Unit) {
    val size = selectedSize(sizePreferences())
    val system = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(system.density * size.scale, system.fontScale)) {
        content()
    }
}

@Composable
internal fun ParentAppSizeControl() {
    val prefs = sizePreferences()
    val selected = selectedSize(prefs)
    var open by remember { mutableStateOf(false) }
    ParentPrimaryAction("App size · ${selected.label}") { open = true }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("App size") },
            text = {
                Column {
                    AppSize.entries.forEach { size ->
                        TextButton(onClick = {
                            prefs.edit().putString("size", size.name).apply()
                        }) { Text(if (size == selected) "${size.label} · selected" else size.label) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } }
        )
    }
}
