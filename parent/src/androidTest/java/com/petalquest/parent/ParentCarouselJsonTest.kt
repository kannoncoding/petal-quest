package com.petalquest.parent

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real Android JSON parsing; synthetic records only, without accounts or network calls. */
@RunWith(AndroidJUnit4::class)
class ParentCarouselJsonTest {
    @Test fun protectedScoreAndVirtualFallbackDrivePortraitWithoutUsingEarnings() {
        val data=JSONObject().put("day_summaries",JSONArray()
            .put(JSONObject().put("local_date","2026-10-03").put("status","sealed").put("actual_score",90).put("virtual_remaining",10).put("protected_score",100).put("earned_xp",90))
            .put(JSONObject().put("local_date","2026-10-02").put("status","finalized").put("actual_score",75).put("virtual_remaining",20).put("earned_xp",0)))
        val days=parentProgressDays(LocalDate.of(2026,10,4),data)
        assertEquals(listOf(100,95),days.take(2).map { it.score })
        assertEquals(listOf(10,9),days.take(2).map { it.stage })
        assertEquals(90,data.getJSONArray("day_summaries").getJSONObject(0).getInt("earned_xp"))
    }
    @Test fun publishedActualWinsOverArchiveAndNeverUsesEarnedXp() {
        val data=JSONObject().put("day_summaries",JSONArray().put(JSONObject()
            .put("local_date","2026-10-03").put("status","finalized")
            .put("actual_score",90).put("earned_xp",200)))
            .put("tracker_history",JSONArray().put(JSONObject()
                .put("local_date","2026-10-03").put("recorded_score",100)))
        val days=parentProgressDays(LocalDate.of(2026,10,4),data)
        assertEquals("03/10",days.first().dateLabel)
        assertEquals(90,days.first().score)
        assertEquals(9,days.first().stage)
        assertFalse(days.first().archived)
    }

    @Test fun pendingPreviewAndMissingDaysDoNotInventSprites() {
        val data=JSONObject().put("day_summaries",JSONArray().put(JSONObject()
            .put("local_date","2026-10-03").put("status","pending")
            .put("actual_score",100).put("preview",JSONObject().put("actual_score",100))))
        val days=parentProgressDays(LocalDate.of(2026,10,4),data)
        assertNull(days[0].stage)
        assertEquals("Not finalized",days[0].resultLabel)
        assertNull(days[1].stage)
        assertEquals("No result",days[1].resultLabel)
    }

    @Test fun sealedImportUsesRecordedScoreAndExcludesTodayAndPreviousMonth() {
        val rows=JSONArray().put(JSONObject().put("local_date","2026-10-02").put("recorded_score",0))
            .put(JSONObject().put("local_date","2026-10-03").put("recorded_score",100))
            .put(JSONObject().put("local_date","2026-09-30").put("recorded_score",90))
        val days=parentProgressDays(LocalDate.of(2026,10,3),JSONObject().put("tracker_history",rows))
        assertEquals(2,days.size)
        assertEquals(0,days.first().stage)
        assertTrue(days.first().archived)
        assertEquals("01/10",days.last().dateLabel)
    }
}
