package com.petalquest.core.ui

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class CycleDates(val start: LocalDate, val end: LocalDate? = null)
enum class CycleForecastStatus { INSUFFICIENT_HISTORY, INVALID_HISTORY, UNRELIABLE, ESTIMATED, WINDOW_PASSED }
data class CycleForecastResult(
    val status: CycleForecastStatus,
    val intervalCount: Int = 0,
    val center: LocalDate? = null,
    val windowStart: LocalDate? = null,
    val windowEnd: LocalDate? = null,
    val projectedEnd: LocalDate? = null
) {
    /** Expected bleeding span; uncertainty bounds remain separate from calendar highlights. */
    val expectedPeriodEnd: LocalDate?
        get() = if(center != null && windowEnd != null && projectedEnd != null)
            center.plusDays(ChronoUnit.DAYS.between(windowEnd,projectedEnd)) else null

    fun contains(date: LocalDate): Boolean = status == CycleForecastStatus.ESTIMATED && center != null &&
        date >= center && date <= (expectedPeriodEnd ?: center)
}

/** Date-only product heuristic, not a validated clinical algorithm. No age or confidence score.
 * Guards (15..90 day intervals, range <=20, ongoing <15 days), padding (2 days),
 * and minimum margins (7 for <3 intervals, otherwise 3) are conservative product choices.
 * Validation retains the latest 13 distinct starts (matching shared history); intervals use the latest 7.
 * Gaps remain intact; elapsed windows never advance without a new recorded start.
 */
object CycleForecast {
    fun calculate(history: List<CycleDates>, today: LocalDate): CycleForecastResult {
        fun unavailable(status: CycleForecastStatus) = CycleForecastResult(status)
        val retainedStarts = history.map { it.start }.distinct().sortedDescending().take(13).toSet()
        val retained = history.filter { it.start in retainedStarts }
        if (retained.any { it.start > today || (it.end != null && (it.end > today || it.end < it.start)) })
            return unavailable(CycleForecastStatus.INVALID_HISTORY)
        val groups = retained.groupBy { it.start }
        if (groups.values.any { rows -> rows.mapNotNull { it.end }.distinct().size > 1 }) return unavailable(CycleForecastStatus.UNRELIABLE)
        val periods = groups.map { (start, rows) -> CycleDates(start, rows.mapNotNull { it.end }.firstOrNull()) }.sortedBy { it.start }
        if (periods.zipWithNext().any { (a,b) -> (a.end ?: today) >= b.start }) return unavailable(CycleForecastStatus.UNRELIABLE)
        if (periods.size < 2) return unavailable(CycleForecastStatus.INSUFFICIENT_HISTORY)
        val recent = periods.takeLast(7)
        val latest = recent.last()
        if (latest.end == null && ChronoUnit.DAYS.between(latest.start,today) >= 15) return unavailable(CycleForecastStatus.UNRELIABLE)
        val intervals = recent.zipWithNext { a,b -> ChronoUnit.DAYS.between(a.start,b.start).toInt() }
        if (intervals.any { it !in 15..90 } || intervals.max() - intervals.min() > 20) return unavailable(CycleForecastStatus.UNRELIABLE)
        val median = median(intervals)
        val margin = if (intervals.size < 3) 7 else 3
        val low = minOf(intervals.min() - 2, median - margin).coerceAtLeast(1)
        val high = maxOf(intervals.max() + 2, median + margin)
        val start = latest.start.plusDays(low.toLong())
        val end = latest.start.plusDays(high.toLong())
        val durations = recent.mapNotNull { p -> p.end?.let { (ChronoUnit.DAYS.between(p.start,it)+1).toInt() } }
        val duration = if (durations.isEmpty() || durations.any { it !in 1..10 }) null else median(durations)
        return CycleForecastResult(if(today > end) CycleForecastStatus.WINDOW_PASSED else CycleForecastStatus.ESTIMATED,
            intervals.size, latest.start.plusDays(median.toLong()),start,end,duration?.let { end.plusDays(it.toLong()-1) })
    }
    private fun median(values: List<Int>): Int {
        val sorted = values.sorted(); val mid = sorted.size/2
        return if (sorted.size%2 == 1) sorted[mid] else (sorted[mid-1]+sorted[mid]+1)/2
    }
}
