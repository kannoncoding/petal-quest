package com.petalquest.core.ui

import org.json.JSONObject
import java.util.Locale

/** Snapshot copy is used for live and historical rows alike; current policy is irrelevant. */
fun taskDisplayCopy(task: JSONObject, historical: Boolean = false): TaskDisplayCopy =
    taskDisplayCopy(task.taskOrderValue("catalogue_key"),
        task.taskOrderValue("title_snapshot").ifEmpty { task.taskOrderValue("title") }.ifEmpty { "Duty" })

/** Display order only. Saved occurrences, scores and catalogue versions are unchanged. */
fun orderedTaskPresentation(tasks: List<JSONObject>): List<JSONObject> =
    tasks.withIndex().sortedWith(
        compareBy<IndexedValue<JSONObject>>(
            { it.value.taskOrderValue("local_date") },
            { if (isOptionalTask(it.value)) 1 else 0 },
            { trackerTaskPosition(it.value) },
            { it.index }
        )
    ).map { it.value }

private fun JSONObject.taskOrderValue(key: String): String =
    optString(key, "").takeUnless { it == "null" }.orEmpty().trim()

private fun trackerTaskPosition(task: JSONObject): Int {
    val key = task.taskOrderValue("catalogue_key")
    if (Regex("^duty-(?:wd|we)-\\d{3}$").matches(key)) {
        val position = Regex("^duty-(?:wd|we)-(\\d{3})$").matchEntire(key)
            ?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return when (position) {
            in 1..13 -> position
            14 -> 15 // Final attitude stays after any additional family duties.
            else -> 14
        }
    }

    // Legacy occurrences may predate catalogue_key in the response. Match only
    // recognized duty titles; an unrelated new task retains its input order.
    val title = task.taskOrderValue("title_snapshot").ifEmpty { task.taskOrderValue("title") }
        .lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), "")
    return when (title) {
        "1stattitudecheck" -> 1
        "lunchbagshowerroom4pm", "showerroom", "showerroom4pm" -> 2
        "roomlaundry11am" -> 2
        "homeworkstudyhighschoolpendingsbagpackpreparationreview530pm" -> 3
        "showernomess1pm" -> 3
        "2ndattitudecheckmouthpiececheck" -> 4
        "checkhsotherpendingsstudy2pm" -> 4
        "nextdayprepareroomcleanup6pm", "roomcleanup", "roomcleanup6pm" -> 5
        "2ndattitudecheckmouthpiececheck5pm" -> 5
        "househelpmeditationreading" -> 6
        "waterplants" -> 7
        "drink3glassesofwaterhouse" -> 8
        "researchwritebyhand" -> 9
        "drawcreatedance" -> 10
        "cleanupclosetshoes" -> 11
        "decluttergiveawayitems" -> 12
        "hikarishop" -> 13
        "finalattitudecheck" -> 15
        else -> 14
    }
}

/** Explicit snapshot weights only; missing values never imply Optional. */
fun isOptionalTask(task: JSONObject, historical: Boolean = false): Boolean {
    val key = if (historical) "points" else "points_snapshot"
    if (!task.has(key) || task.isNull(key)) return false
    val points = task.opt(key)?.toString()?.toDoubleOrNull() ?: return false
    return points.isFinite() && points >= 0.0 && points < 5.0
}

/** Stable presentation partition; source values are never changed. */
fun optionalTasksLast(tasks: List<JSONObject>, historical: Boolean = false): List<JSONObject> =
    tasks.filterNot { isOptionalTask(it, historical) } + tasks.filter { isOptionalTask(it, historical) }
