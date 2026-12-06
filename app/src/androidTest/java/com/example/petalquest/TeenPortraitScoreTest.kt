package com.example.petalquest

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TeenPortraitScoreTest {
    @Test fun publishedAndPreviewProtectedScoresTakePrecedenceOverActualEarnings() {
        val day = JSONObject().put("actual_score", 75).put("virtual_remaining", 10)
            .put("protected_score", 96).put("earned_xp", 0)
        assertEquals(96, teenPortraitScore(day))
        assertEquals(96, teenPortraitScore(JSONObject().put("preview", day)))
        assertEquals(0, day.getInt("earned_xp"))
        assertEquals(75, day.getInt("actual_score"))
    }

    @Test fun absentOrInvalidProtectedScoreFallsBackWithoutInventingAnActualScore() {
        val day = JSONObject().put("actual_score", 90).put("virtual_remaining", 20)
            .put("protected_score", "unknown")
        assertEquals(100, teenPortraitScore(day))
        assertEquals(90, teenPortraitScore(JSONObject().put("actual_score", 90)))
        assertNull(teenPortraitScore(JSONObject().put("virtual_remaining", 20)))
        assertEquals(0, teenPortraitScore(JSONObject().put("actual_score", -1).put("virtual_remaining", -2)))
    }

    @Test fun protectedSpriteDoesNotChangeActualOrPendingProgress() {
        val date = "2026-11-02"
        val preview = JSONObject().put("actual_score", 75).put("protected_score", 95)
            .put("virtual_remaining", 20)
        val data = JSONObject()
            .put("day_summaries", JSONArray().put(JSONObject().put("local_date", date).put("preview", preview)))
            .put("tasks", JSONArray()
                .put(JSONObject().put("id", "approved").put("local_date", date).put("status", "approved").put("points_snapshot", 75))
                .put(JSONObject().put("id", "pending").put("local_date", date).put("status", "pending").put("points_snapshot", 10)))
        val progress = requireNotNull(todayProgress(data, emptyList(), date))
        assertEquals(100, progress.portraitScore)
        assertEquals(75, progress.approved)
        assertEquals(10, progress.pendingContribution)
        assertEquals(85, progress.projected)
    }
}
