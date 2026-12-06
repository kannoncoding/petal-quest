package com.petalquest.core.ui

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CycleForecastTest {
    private val base = LocalDate.of(2026,1,1)
    private fun rows(vararg offsets: Long) = offsets.map { CycleDates(base.plusDays(it),base.plusDays(it+4)) }
    @Test fun calendarHighlightsExpectedPeriodNotTheUncertaintyEnvelope() {
        val result=CycleForecastResult(CycleForecastStatus.ESTIMATED,6,
            LocalDate.of(2026,12,4),LocalDate.of(2026,11,24),LocalDate.of(2026,12,14),LocalDate.of(2026,12,21))
        assertEquals(LocalDate.of(2026,12,11),result.expectedPeriodEnd)
        val marked=(0L..27L).map { LocalDate.of(2026,11,24).plusDays(it) }.filter(result::contains)
        assertEquals((0L..7L).map { LocalDate.of(2026,12,4).plusDays(it) },marked)
    }
    @Test fun unknownDurationHighlightsOnlyTheExpectedStart() {
        val result=CycleForecastResult(CycleForecastStatus.ESTIMATED,1,base,base.minusDays(7),base.plusDays(7))
        assertTrue(result.contains(base))
        assertFalse(result.contains(base.minusDays(1)))
        assertFalse(result.contains(base.plusDays(1)))
    }
    @Test fun expiredEstimateDoesNotHighlightAPredictedPeriod() {
        val result=CycleForecastResult(CycleForecastStatus.WINDOW_PASSED,3,base,base.minusDays(3),base.plusDays(3),base.plusDays(9))
        assertFalse(result.contains(base))
        assertFalse(result.contains(base.plusDays(6)))
    }
    @Test fun preservingTheExistingFormulaKeepsItsCentralAndEndDates() {
        val intervals=listOf(30L,28L,32L,29L,31L,30L,28L,31L)
        val starts=intervals.runningFold(LocalDate.of(2026,3,1)) { day,length -> day.plusDays(length) }
        val history=starts.map { CycleDates(it,it.plusDays(7)) }
        val latest=starts.last()
        val result=CycleForecast.calculate(history,latest.plusDays(8))
        assertEquals(latest.plusDays(31),result.center)
        assertEquals(latest.plusDays(38),result.expectedPeriodEnd)
    }
    @Test fun limitedHistoryWidensWithoutRollingForward() {
        val result=CycleForecast.calculate(rows(0,28),base.plusDays(80))
        assertEquals(CycleForecastStatus.WINDOW_PASSED,result.status)
        assertEquals(base.plusDays(49),result.windowStart)
        assertEquals(base.plusDays(63),result.windowEnd)
        assertEquals(base.plusDays(67),result.projectedEnd)
    }
    @Test fun halfUpMedianAndRecentWindow() {
        val result=CycleForecast.calculate(rows(0,28,57),base.plusDays(62))
        assertEquals(base.plusDays(86),result.center)
        assertEquals(2,result.intervalCount)
    }
    @Test fun duplicatesDoNotInventIntervals() {
        val history=rows(0,28)+CycleDates(base.plusDays(28))
        assertEquals(1,CycleForecast.calculate(history,base.plusDays(33)).intervalCount)
    }
    @Test fun contradictionsAndOverlapSuppressDates() {
        assertNull(CycleForecast.calculate(rows(0,28)+CycleDates(base,base.plusDays(5)),base.plusDays(33)).center)
        assertNull(CycleForecast.calculate(listOf(CycleDates(base,base.plusDays(30)),CycleDates(base.plusDays(28))),base.plusDays(33)).center)
    }
    @Test fun gapsAndVariabilityAreNotSplit() {
        assertEquals(CycleForecastStatus.UNRELIABLE,CycleForecast.calculate(rows(0,100),base.plusDays(105)).status)
        assertEquals(CycleForecastStatus.UNRELIABLE,CycleForecast.calculate(rows(0,20,65),base.plusDays(70)).status)
    }
    @Test fun futureDatesInvalidAndLongOngoingSuppressed() {
        assertEquals(CycleForecastStatus.INVALID_HISTORY,CycleForecast.calculate(rows(0,28),base.plusDays(29)).status)
        assertEquals(CycleForecastStatus.UNRELIABLE,CycleForecast.calculate(rows(0)+CycleDates(base.plusDays(28)),base.plusDays(43)).status)
    }
    @Test fun unusualDurationDoesNotProjectBleeding() {
        val result=CycleForecast.calculate(listOf(CycleDates(base,base.plusDays(11)),CycleDates(base.plusDays(28))),base.plusDays(30))
        assertNotNull(result.windowEnd);assertNull(result.projectedEnd)
    }
    @Test fun olderConflictOutsideSharedBoundDoesNotChangeResult() {
        val recent=(1L..13L).map { CycleDates(base.plusDays(it*28),base.plusDays(it*28+4)) }
        val conflict=listOf(CycleDates(base,base.plusDays(4)),CycleDates(base,base.plusDays(5)))
        assertEquals(CycleForecast.calculate(recent,base.plusDays(370)),CycleForecast.calculate(conflict+recent,base.plusDays(370)))
    }
    @Test fun aNewRecordedStartRecalculatesRatherThanAdvancingAnOldWindow() {
        val today=base.plusDays(65)
        val original=rows(0,28)
        val old=CycleForecast.calculate(original,today)
        assertEquals(CycleForecastStatus.WINDOW_PASSED,old.status)
        assertEquals(base.plusDays(56),old.center)
        val updated=CycleForecast.calculate(original+CycleDates(base.plusDays(60)),today)
        assertEquals(CycleForecastStatus.ESTIMATED,updated.status)
        assertEquals(base.plusDays(90),updated.center)
        assertEquals(2,updated.intervalCount)
        assertEquals(old,CycleForecast.calculate(original,today))
    }
    @Test fun popupDatesUseCentralStartTypicalDurationAndActualWeekday() {
        val result=CycleForecastResult(CycleForecastStatus.ESTIMATED,3,
            LocalDate.of(2026,12,4),LocalDate.of(2026,12,1),LocalDate.of(2026,12,7),LocalDate.of(2026,12,11))
        assertEquals(CycleEstimateDates("2026 December, Friday 4", "2026 December, Tuesday 8"),cycleEstimateDates(result))
    }
    @Test fun popupDoesNotInventAnUnknownEndDate() {
        val result=CycleForecastResult(CycleForecastStatus.ESTIMATED,1,base,base,base.plusDays(14))
        assertEquals("End date unavailable",cycleEstimateDates(result).end)
    }
    @Test fun popupKeepsLoadingUnavailableAndInsufficientHistoryFreeOfDates() {
        assertEquals(CycleEstimateDates("Loading estimate…","Loading estimate…"),cycleEstimateDates(null,"Loading estimate…"))
        assertEquals(CycleEstimateDates("Estimate unavailable","Estimate unavailable"),cycleEstimateDates(null))
        assertEquals(CycleEstimateDates("Not enough history","Estimate unavailable"),cycleEstimateDates(CycleForecastResult(CycleForecastStatus.INSUFFICIENT_HISTORY)))
    }
    @Test fun popupNeverLabelsAPassedWindowAsTheNextDate() {
        val result=CycleForecast.calculate(rows(0,28),base.plusDays(80))
        assertNotNull(result.center)
        assertEquals(CycleEstimateDates("Estimate window passed","Estimate window passed"),cycleEstimateDates(result))
    }
}
