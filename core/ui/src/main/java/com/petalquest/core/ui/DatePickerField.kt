package com.petalquest.core.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Display a date for people while keeping the service's yyyy-MM-dd value. */
@Composable
fun DatePickerField(value: String, onValueChange: (String) -> Unit, label: String, enabled: Boolean = true) {
    val context = LocalContext.current
    val zone = TimeZone.getTimeZone("America/Costa_Rica")
    val canonical = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone; isLenient = false }
    val display = SimpleDateFormat("dd/MM/yyyy", Locale.US).apply { timeZone = zone }
    val parsed = runCatching { canonical.parse(value) }.getOrNull()
    Box {
        OutlinedTextField(
            value = parsed?.let(display::format) ?: value,
            onValueChange = {},
            label = { Text(label) },
            readOnly = true,
            enabled = enabled,
            modifier = Modifier.clearAndSetSemantics {}
        )
        Box(Modifier.matchParentSize().semantics { contentDescription = "$label: ${parsed?.let(display::format) ?: value.ifBlank { "Select a date" }}" }
            .clickable(enabled = enabled, onClickLabel = "Choose date") {
            val selected = Calendar.getInstance(zone).apply { if (parsed != null) time = parsed }
            DatePickerDialog(context, { _, year, month, day ->
                onValueChange(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day))
            }, selected.get(Calendar.YEAR), selected.get(Calendar.MONTH), selected.get(Calendar.DAY_OF_MONTH)).apply { window?.let { com.petalquest.core.ui.applyScreenCapture(it) } }.show()
        })
    }
}
