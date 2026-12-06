package com.petalquest.core.ui

import org.json.JSONObject
import java.time.LocalDate

/** Presentation adapter only: the Parent never derives dates from history. */
internal data class ParentCycleEstimate(val forecast: CycleForecastResult?, val availability: String)

internal fun readParentCycleEstimate(source: JSONObject, familyId: String, teenId: String, today: LocalDate): ParentCycleEstimate {
    check(source.getString("family_id") == familyId && source.getString("teen_id") == teenId)
    val asOf = LocalDate.parse(source.getString("as_of_date"))
    check(asOf == today)
    val status = source.getString("status")
    check(status in setOf("available", "waiting_for_teen", "conflict", "expired", "unavailable"))
    check(source.has("estimate"))
    if (status != "available") {
        check(source.isNull("estimate"))
        return ParentCycleEstimate(null, if (status == "waiting_for_teen") "Open Cycle on the Teen phone to sync estimate" else "Estimate unavailable")
    }
    val estimate = source.getJSONObject("estimate")
    check(estimate.getString("algorithm_version") == "date-history-v1")
    val calculatedOn = LocalDate.parse(estimate.getString("calculated_on"))
    check(calculatedOn <= asOf)
    val forecastStatus = CycleForecastStatus.valueOf(estimate.getString("status"))
    listOf("expected_start", "expected_end", "valid_through").forEach { check(estimate.has(it)) }
    if (forecastStatus != CycleForecastStatus.ESTIMATED) {
        check(estimate.isNull("expected_start") && estimate.isNull("expected_end") && estimate.isNull("valid_through"))
        return ParentCycleEstimate(CycleForecastResult(forecastStatus), "Estimate unavailable")
    }
    val start = LocalDate.parse(estimate.getString("expected_start"))
    val end = if (estimate.isNull("expected_end")) null else LocalDate.parse(estimate.getString("expected_end"))
    val validThrough = LocalDate.parse(estimate.getString("valid_through"))
    check(validThrough >= asOf && validThrough >= calculatedOn && (end == null || end >= start))
    return ParentCycleEstimate(CycleForecastResult(forecastStatus, center=start, windowStart=start, windowEnd=start, projectedEnd=end), "Estimate unavailable")
}
