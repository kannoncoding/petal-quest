package com.example.petalquest

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.petalquest.core.ui.PetalSectionCard
import com.petalquest.core.ui.PetalStatusBadge
import com.petalquest.core.ui.PetalStatusTone
import com.petalquest.core.ui.petalStatusColor
import com.petalquest.core.ui.petalStatusTone
import com.petalquest.core.ui.isOptionalTask
import com.petalquest.core.ui.TaskDescriptionList
import com.petalquest.core.ui.taskDisplayCopy
import com.petalquest.core.ui.PetalOptionalBadge
import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun JSONObject.historyValue(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }

private fun JSONObject.historyMetric(vararg keys: String): String {
    fun scalar(source: JSONObject, key: String): String? = when (source.opt(key)) {
        is Number, is String -> source.historyValue(key)
        else -> null
    }
    for (key in keys) scalar(this, key)?.let { return it }
    val preview = optJSONObject("preview")
    for (key in keys) preview?.let { scalar(it, key) }?.let { return it }
    val rules = optJSONObject("rule_snapshot")
    for (key in keys) rules?.let { scalar(it, key) }?.let { return it }
    return "—"
}

private fun historyTime(value: String?, date: Boolean): String? = value?.let(::teenTimestamp)?.takeIf { it.isNotBlank() }

/** Presentation only: values remain owned by the authoritative day result/preview. */
@Composable
internal fun TeenDaySummaryCards(day: JSONObject, completed: Int? = null) {
    val status = day.historyValue("status") ?: "pending"
    val published = status == "finalized" || status == "sealed"
    PetalStatusBadge(when (status) { "sealed" -> "Sealed result"; "finalized" -> "Published result"; else -> "Awaiting finalization" },
        if (published) PetalStatusTone.Success else PetalStatusTone.Pending)
    if (published) day.historyValue("performance_label")?.let { label ->
        Text(listOfNotNull(day.historyValue("performance_icon"), label).joinToString(" "), style = MaterialTheme.typography.titleMedium)
    }
    TeenGirlSprite(teenPortraitScore(day), Modifier.fillMaxWidth().height(200.dp),com.petalquest.core.ui.failedAttitude(day),completed)
    val metrics = listOf(
        "Actual score" to "${day.historyMetric("actual_score")} / 100",
        "Earned XP" to if (published) day.historyMetric("earned_xp") else "Not finalized",
        "Coins earned" to if (published) day.historyMetric("coins_earned", "earned_xp") else "Not finalized",
        "Approved bonus points before deductions" to day.historyMetric("converted_points", "converted_score"),
        "Deduction points" to day.historyMetric("deduction_points", "deductions"),
    )
    val columns = if (LocalDensity.current.fontScale >= 1.5f) 1 else 2
    metrics.chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { (label, value) ->
                PetalSectionCard(modifier = Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val highlight=when(label) {
                        "Deduction points" -> MaterialTheme.colorScheme.error
                        "Coins earned" -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Text(value, color=highlight,style = if (value.length > 12) MaterialTheme.typography.titleMedium else MaterialTheme.typography.displaySmall)
                }
            }
            if (row.size < columns) Spacer(Modifier.weight(1f))
        }
    }
    PetalSectionCard(title = if (status == "sealed") "Sealed on" else "Sealing deadline") {
        Text(historyTime(day.historyValue("effective_seal_at"), true) ?: "Available when the result is published",
            style = MaterialTheme.typography.titleSmall)
        Text("Costa Rica time", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun TeenHistoryTaskCard(task: JSONObject) {
    val status = task.historyValue("status") ?: "open"
    val statusText = when (status) {
        "approved" -> "Approved!"
        "excused" -> "Excused"
        "pending", "submitted", "pending_review" -> "Awaiting parent review"
        "returned" -> "Returned for changes"
        "rejected" -> "Not approved"
        "open" -> "Not submitted"
        else -> status.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
    val tone = petalStatusTone(status)
    PetalSectionCard {
        val copy = taskDisplayCopy(task, historical = true)
        Text(copy.title, style = MaterialTheme.typography.titleSmall)
        TaskDescriptionList(copy.description)
        if (isOptionalTask(task)) PetalOptionalBadge()
        val points = task.historyValue("points_snapshot") ?: task.historyValue("points")
        val due = historyTime(task.historyValue("due_at"), false)
        if (points != null || due != null) Text(listOfNotNull(points?.let { "$it score points" }, due?.let { "Due $it" }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = petalStatusColor(tone))
        PetalStatusBadge(statusText, tone)
        historyTime(task.historyValue("reviewed_at") ?: task.historyValue("approved_at") ?: task.historyValue("rejected_at") ?: task.historyValue("returned_at"), true)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = petalStatusColor(tone))
        }
        listOf("review_note", "review_notes", "decision_note").firstNotNullOfOrNull { task.historyValue(it) }?.let(::teenAuthoredNote)?.let {
            Text("Parent note", style = MaterialTheme.typography.labelMedium, color = petalStatusColor(tone))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = petalStatusColor(tone))
        }
    }
}

@Composable
internal fun TeenHistoryExplanation(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
