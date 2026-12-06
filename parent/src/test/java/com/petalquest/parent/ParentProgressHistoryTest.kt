package com.petalquest.parent

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ParentProgressHistoryTest {
    @Test fun failedAttitudeSurvivesHighScoreAndPendingRecordsWithoutInventingArchiveFailures() {
        val today=LocalDate.of(2026,11,4)
        val days=parentProgressDays(today,listOf(
            ParentProgressRecord(today.minusDays(1),100,true,crying=true),
            ParentProgressRecord(today.minusDays(2),null,false,crying=true),
            ParentProgressRecord(today.minusDays(3),0,true,archived=true)))
        assertTrue(days[0].crying)
        assertEquals(100,days[0].score)
        assertTrue(days[1].crying)
        assertFalse(days[2].crying)
    }
    @Test fun pendingLiveFailureOverridesArchivedArtWithoutPublishingPendingScore() {
        val today=LocalDate.of(2026,11,3)
        val date=today.minusDays(1)
        val pendingOnly=parentProgressDays(today,listOf(ParentProgressRecord(date,99,false,crying=true))).first()
        assertTrue(pendingOnly.crying)
        assertNull(pendingOnly.score)
        val withArchive=parentProgressDays(today,listOf(ParentProgressRecord(date,99,false,crying=true),ParentProgressRecord(date,90,true,archived=true))).first()
        assertTrue(withArchive.crying)
        assertEquals(90,withArchive.score)
        assertTrue(withArchive.archived)
    }
    @Test fun virtualProtectionContributesToArtWithoutCreatingEarnings() {
        assertEquals(100,parentPortraitScore(90,10))
        assertEquals(95,parentPortraitScore(75,20))
        assertEquals(100,parentPortraitScore(99,20))
        assertEquals(0,parentPortraitScore(-10,-10))
    }
    @Test fun monthBeginsWithNoPastDays() {
        val today = LocalDate.of(2026, 11, 1)
        assertNull(parentProgressMonthRange(today))
        assertTrue(parentProgressDays(today, emptyList()).isEmpty())
    }

    @Test fun coversOnlyCurrentMonthPastDaysNewestFirstIncludingLeapDay() {
        val today = LocalDate.of(2024, 2, 29)
        val range = parentProgressMonthRange(today)!!
        assertEquals("2024-02-01", range.from)
        assertEquals("2024-02-28", range.to)
        val days = parentProgressDays(today, emptyList())
        assertEquals(28, days.size)
        assertEquals("28/02", days.first().dateLabel)
        assertEquals("01/02", days.last().dateLabel)
        assertNull(days.first().stage)
        assertEquals("No result", days.first().resultLabel)
    }

    @Test fun unpublishedScoresDoNotInventGrowthAndPublishedActualWinsOverArchive() {
        val today = LocalDate.of(2026, 10, 4)
        val records = listOf(
            ParentProgressRecord(today.minusDays(1), 100, false),
            ParentProgressRecord(today.minusDays(2), 100, true, archived = true),
            ParentProgressRecord(today.minusDays(2), 85, true),
            ParentProgressRecord(today.minusDays(3), 96, true, archived = true),
        )
        val days = parentProgressDays(today, records)
        assertNull(days[0].score)
        assertNull(days[0].stage)
        assertEquals("Not finalized", days[0].resultLabel)
        assertEquals(85, days[1].score)
        assertEquals(8, days[1].stage)
        assertFalse(days[1].archived)
        assertTrue(days[2].archived)
        assertEquals(9, days[2].stage)
    }

    @Test fun scoreStagesClampAndNeverUseAnUnpublishedRecord() {
        val today = LocalDate.of(2026, 10, 5)
        val days = parentProgressDays(today, listOf(
            ParentProgressRecord(today.minusDays(1), 200, true),
            ParentProgressRecord(today.minusDays(2), -20, true),
            ParentProgressRecord(today.minusDays(3), 0, true),
            ParentProgressRecord(today.minusDays(4), null, true),
        ))
        assertEquals(listOf(10, 0, 0, null), days.map { it.stage })
        assertEquals(listOf(100, 0, 0, null), days.map { it.score })
    }
}
