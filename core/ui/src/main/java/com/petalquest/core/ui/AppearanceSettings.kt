package com.petalquest.core.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
private fun appearancePreference(key: String, defaultValue: String): String {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("app-appearance", Context.MODE_PRIVATE) }
    var mode by remember(preferences, key, defaultValue) { mutableStateOf(preferences.getString(key, defaultValue) ?: defaultValue) }
    DisposableEffect(preferences, key, defaultValue) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, changedKey ->
            if (changedKey == key) mode = prefs.getString(key, defaultValue) ?: defaultValue
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return mode
}

@Composable
fun preferredDarkTheme(): Boolean = when (appearancePreference("theme", "system")) {
    "light" -> false
    "dark" -> true
    else -> isSystemInDarkTheme()
}

private val sharedPalettes = listOf(
    "ghost" to "Ghost",
    "midnight" to "Midnight Bloom",
    "watermelon" to "Watermelon",
    "pine" to "Obsidian Pine",
    "mango" to "Mango Tango",
    "digg" to "Digg",
    "electric" to "Electric Dream",
    "cherry" to "Cherry Cola",
    "sand" to "Sand",
    "volcanic" to "Volcanic",
    "glacier" to "Glacier",
    "nebula" to "Nebula",
    "crimson" to "Crimson",
    "sorbet" to "Sorbet",
)
private val parentPalettes = listOf("green" to "Green", "blue" to "Blue & Purple") + sharedPalettes
private val teenPalettes = listOf("original" to "Original") + sharedPalettes

private fun paletteKey(role: PetalRole) = if (role == PetalRole.Parent) "parent-palette" else "teen-palette"
private fun palettes(role: PetalRole) = if (role == PetalRole.Parent) parentPalettes else teenPalettes

@Composable
internal fun preferredPalette(role: PetalRole): String {
    val options = palettes(role)
    val fallback = options.first().first
    val id = appearancePreference(paletteKey(role), fallback)
    return if (options.any { it.first == id }) id else fallback
}

@Composable
fun AppearanceTheme(content: @Composable () -> Unit) {
    PetalTheme(role = PetalRole.Parent, content = content)
}

@Composable
fun AppearanceSettings() {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val selected = appearancePreference("theme", "system")
    val role = LocalPetalRole.current
    val selectedPalette = preferredPalette(role)
    val preferences = remember(context) { context.getSharedPreferences("app-appearance", Context.MODE_PRIVATE) }
    TextButton(onClick = { open = true }) { Text("Appearance") }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("Appearance") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Language: English")
            Column(Modifier.selectableGroup()) {
                listOf("light" to "Light", "dark" to "Dark", "system" to "Follow system").forEach { (mode, label) ->
                    AppearanceOption(label, selected == mode) {
                        preferences.edit().putString("theme", mode).apply()
                    }
                }
            }
            Text("Color palette", style = MaterialTheme.typography.titleSmall)
            Column(Modifier.selectableGroup()) {
                palettes(role).forEach { (id, label) ->
                    AppearanceOption(label, selectedPalette == id, id) {
                        preferences.edit().putString(paletteKey(role), id).apply()
                    }
                }
            }
        } }, confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } })
}

@Composable
private fun AppearanceOption(label: String, selected: Boolean, palette: String? = null, choose: () -> Unit) {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier = Modifier.fillMaxWidth().petalPress(source)
            .selectable(selected = selected, interactionSource = source, indication = null, role = Role.RadioButton, onClick = choose)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        if (palette != null) {
            val colors = paletteSwatch(palette)
            val brush = if (palette == "pine") Brush.linearGradient(colors) else Brush.horizontalGradient(colors)
            Box(Modifier.size(44.dp, 24.dp).background(brush, RoundedCornerShape(8.dp)))
        }
        Text(label, modifier = Modifier.weight(1f))
    }
}
