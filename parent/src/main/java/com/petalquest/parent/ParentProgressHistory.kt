package com.petalquest.parent

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import org.json.JSONObject

internal data class ParentProgressMonthRange(val from: String, val to: String)
internal data class ParentProgressRecord(val date: LocalDate, val score: Int?, val published: Boolean, val archived: Boolean = false,val crying:Boolean=false)
internal data class ParentProgressDay(val date: LocalDate, val score: Int?, val hasRecord: Boolean, val archived: Boolean = false,val crying:Boolean=false, val completed:Int?=null) {
    val dateLabel: String get() = date.format(DateTimeFormatter.ofPattern("dd/MM"))
    val stage: Int? get() = score?.coerceIn(0, 100)?.div(10)
    val resultLabel: String get() = when {
        score != null -> "${if (archived) "Recorded" else "Day"} score $score / 100"
        hasRecord -> "Not finalized"
        else -> "No result"
    }
}

internal fun parentProgressMonthRange(today: LocalDate): ParentProgressMonthRange? =
    if (today.dayOfMonth == 1) null else ParentProgressMonthRange(today.withDayOfMonth(1).toString(), today.minusDays(1).toString())

/** Protected day score drives artwork; actual earnings remain separate. */
internal fun parentPortraitScore(actual: Int, protection: Int): Int =
    (actual.coerceIn(0,100) + protection.coerceIn(0,100)).coerceIn(0,100)

/** Published protected scores take precedence over sealed imports; pending previews never supply artwork. */
internal fun parentProgressDays(today: LocalDate, records: List<ParentProgressRecord>): List<ParentProgressDay> =
    (today.dayOfMonth - 1 downTo 1).map { day ->
        val date = today.withDayOfMonth(day)
        val matches = records.filter { it.date == date }
        val result = matches.firstOrNull { it.published && !it.archived && it.score != null }
            ?: matches.firstOrNull { it.published && it.archived && it.score != null }
        ParentProgressDay(date, result?.score?.coerceIn(0, 100), matches.isNotEmpty(), result?.archived ?: false,matches.filterNot { it.archived }.any { it.crying } || (result?.crying ?: false))
    }

internal fun parentProgressDays(today: LocalDate, dashboard: JSONObject): List<ParentProgressDay> {
    fun records(key: String, archived: Boolean): List<ParentProgressRecord> {
        val rows = dashboard.optJSONArray(key) ?: return emptyList()
        return (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val date = runCatching { LocalDate.parse(row.optString("local_date")) }.getOrNull() ?: return@mapNotNull null
            fun value(key: String) = if (row.has(key) && !row.isNull(key)) row.optString(key).toIntOrNull() else null
            val score = if (archived) value("recorded_score") else value("protected_score")
                ?: value("actual_score")?.let { parentPortraitScore(it,value("virtual_remaining") ?: 0) }
            ParentProgressRecord(date, score, archived || row.optString("status") in listOf("finalized", "sealed"), archived,com.petalquest.core.ui.failedAttitude(row))
        }
    }
    return parentProgressDays(today, records("day_summaries", false) + records("tracker_history", true)).map { it.copy(completed=com.petalquest.core.ui.mainQuestCount(dashboard,it.date.toString())) }
}
