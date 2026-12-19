package com.petalquest.parent

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.petalquest.core.ui.PetalSectionCard
import com.petalquest.core.ui.PetalStatusTone
import com.petalquest.core.ui.petalStatusColor
import org.json.JSONObject
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

internal fun historyValue(value: String?) = value?.trim()?.takeUnless {
    it.isEmpty() || it.equals("none", true) || it.equals("null", true)
}

internal fun JSONObject.historyField(key: String) = historyValue(optString(key))

internal fun historyDate(date: String): String {
    val day = LocalDate.parse(date)
    val spanish = Locale.forLanguageTag("es-CR")
    val weekday = day.dayOfWeek.getDisplayName(TextStyle.FULL, spanish).replaceFirstChar { it.uppercase() }
    val month = day.month.getDisplayName(TextStyle.FULL, spanish).replaceFirstChar { it.uppercase() }
    return "$weekday ${day.dayOfMonth} de $month ${day.year}"
}

internal fun historySeal(value: String): String? = runCatching {
    val day = if (value.length == 10) LocalDate.parse(value)
        else OffsetDateTime.parse(value).atZoneSameInstant(ZoneId.of("America/Costa_Rica")).toLocalDate()
    day.format(DateTimeFormatter.ofPattern("EEEE d, MMMM yyyy", Locale.ENGLISH))
}.getOrNull()

@Composable
internal fun HistoryQuest(title: String?, points: String?, status: String?, note: String?, tone: PetalStatusTone) {
    if (title == null && points == null && status == null && note == null) return
    PetalSectionCard(title = title) {
        if (points != null || status != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                points?.let { Text("$it points", Modifier.weight(1f)) }
                status?.let {
                    Text(it.replace('_', ' ').replaceFirstChar { c -> c.uppercase() }, color = petalStatusColor(tone))
                }
            }
        }
        note?.let { Text("Review note · $it", style = MaterialTheme.typography.bodySmall) }
    }
}
