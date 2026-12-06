package com.petalquest.core.ui

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ParentCycleEstimateTest {
    private val today = LocalDate.parse("2026-12-06")
    private fun response() = JSONObject("""{"family_id":"family","teen_id":"teen","as_of_date":"2026-12-06","status":"available","estimate":{"status":"ESTIMATED","expected_start":"2026-12-04","expected_end":"2026-12-11","calculated_on":"2026-12-06","valid_through":"2026-12-08","algorithm_version":"date-history-v1"}}""")
    private fun read(source: JSONObject) = readParentCycleEstimate(source,"family","teen",today)

    @Test fun exactPublishedDatesSurviveAfterExpectedStart() {
        val result = read(response()).forecast!!
        assertEquals(LocalDate.parse("2026-12-04"), result.center)
        assertEquals(LocalDate.parse("2026-12-11"), result.expectedPeriodEnd)
        assertTrue(result.contains(LocalDate.parse("2026-12-11")))
        assertFalse(result.contains(LocalDate.parse("2026-12-12")))
        assertEquals("2026 December, Friday 4", cycleEstimateDates(result).start)
        assertEquals("2026 December, Friday 11", cycleEstimateDates(result).end)
    }

    @Test fun unknownEndHighlightsOnlyPublishedStart() {
        val source=response(); source.getJSONObject("estimate").put("expected_end",JSONObject.NULL)
        val result=read(source).forecast!!
        assertNull(result.expectedPeriodEnd)
        assertTrue(result.contains(LocalDate.parse("2026-12-04")))
        assertFalse(result.contains(LocalDate.parse("2026-12-05")))
    }

    @Test fun unavailableStatesNeverProduceCalendarDates() {
        for(status in listOf("waiting_for_teen","conflict","expired","unavailable")) {
            val result=read(response().put("status",status).put("estimate",JSONObject.NULL))
            assertNull(result.forecast)
            if(status=="waiting_for_teen") assertEquals("Open Cycle on the Teen phone to sync estimate",result.availability)
        }
    }

    @Test fun negativePublicationPreservesStatusWithoutDates() {
        val source=response()
        source.getJSONObject("estimate").put("status","INSUFFICIENT_HISTORY").put("expected_start",JSONObject.NULL).put("expected_end",JSONObject.NULL).put("valid_through",JSONObject.NULL)
        assertEquals(CycleForecastStatus.INSUFFICIENT_HISTORY,read(source).forecast!!.status)
    }

    @Test fun staleWrongIdentityAndMalformedPublicationsAreRejected() {
        val cases=listOf(
            response().put("family_id","other"), response().put("teen_id","other"),
            response().put("as_of_date","2026-12-05"), response().put("status","guessed"),
            response().also { it.getJSONObject("estimate").put("valid_through","2026-12-05") },
            response().also { it.getJSONObject("estimate").put("algorithm_version","unknown") },
            response().also { it.getJSONObject("estimate").put("expected_end","2026-12-03") },
            response().also { it.getJSONObject("estimate").put("status","UNRELIABLE") }
        )
        cases.forEach { source ->
            try { read(source);fail("Invalid publication accepted") } catch(_:IllegalStateException) {} catch(_:IllegalArgumentException) {}
        }
    }
}
