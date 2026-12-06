package com.petalquest.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private fun JSONObject.trackerText(key: String): String? =
    if (isNull(key) || !has(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }

private fun trackerDate(value: String): String = runCatching {
    val zone=TimeZone.getTimeZone("UTC")
    val parsed=SimpleDateFormat("yyyy-MM-dd",Locale.US).apply { timeZone=zone;isLenient=false }.parse(value) ?: return value
    SimpleDateFormat("EEEE, MMMM d, yyyy",Locale.ENGLISH).apply { timeZone=zone }.format(parsed)
}.getOrDefault(value)

/** Sealed imported source records only. No decisions, appeals or earnings are inferred. */
@Composable
fun TrackerHistoryCards(days: List<JSONObject>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        days.forEachIndexed { dayIndex, day ->
            val date = day.trackerText("local_date") ?: "Date unavailable"
            val source = day.trackerText("source_label") ?: "Imported tracker"
            var expanded by rememberSaveable(date, day.trackerText("score_source"), dayIndex) { mutableStateOf(false) }
            val sourceTasks = day.optJSONArray("tasks")
            val sourceOrderedTasks = if (sourceTasks == null) emptyList() else (0 until sourceTasks.length())
                .mapNotNull { sourceTasks.optJSONObject(it) }
                .withIndex().sortedBy { it.value.optInt("order", it.index) }.map { it.value }
            val tasks = optionalTasksLast(sourceOrderedTasks, historical = true)
            val detailsAvailable = day.optBoolean("task_details_available", false) && tasks.isNotEmpty()

            PetalSectionCard {
                Column(Modifier.fillMaxWidth().semantics {
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }.clickable(role = Role.Button, onClickLabel = if (expanded) "Hide tracker details" else "Show tracker details") {
                    expanded = !expanded
                }.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PetalStatusBadge("Sealed · imported tracker", PetalStatusTone.Neutral)
                    Text(trackerDate(date), style = MaterialTheme.typography.titleMedium)
                    Text(source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Recorded score", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(day.trackerText("recorded_score") ?: "Not recorded", style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.primary)
                    if(day.has("recorded_score") && !day.isNull("recorded_score")) {
                        val score=day.optInt("recorded_score")
                        Text(when {
                            score==100 -> "🌟 Exceptional Day"
                            score>=96 -> "💎 Amazing Day"
                            score>=91 -> "🏆 Excellent Day"
                            score==90 -> "✅ Passed Day — Good Day"
                            score>=85 -> "⚠️ Almost Passed"
                            score>=75 -> "🟠 Needs Improvement"
                            score>=60 -> "🔴 Poor Day"
                            else -> "⛔ Bad Day"
                        },style=MaterialTheme.typography.labelMedium)
                    }
                    Text(if (expanded) "Hide details" else "View details", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                }

                if (expanded) {
                    if (!detailsAvailable) {
                        Text("Task details unavailable for this imported score.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        tasks.forEach { task ->
                            // Keep the source title, points and order; these are not today's catalogue.
                            PetalSectionCard {
                                Text(task.trackerText("title") ?: "Task title not recorded", style = MaterialTheme.typography.titleSmall)
                                if (isOptionalTask(task, historical = true)) PetalOptionalBadge()
                                task.trackerText("points")?.let {
                                    Text("$it points", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                val completed = if (task.has("completed") && !task.isNull("completed")) task.optBoolean("completed") else null
                                PetalStatusBadge(when (completed) {
                                    true -> "Completed in tracker"
                                    false -> "Not completed / failed"
                                    null -> "Completion not recorded"
                                }, when (completed) { true -> PetalStatusTone.Success; false -> PetalStatusTone.Rejected; null -> PetalStatusTone.Neutral })
                            }
                        }
                    }
                    Text("Historical tracker record · read only. Imported scores do not add XP or coins.",
                        style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

