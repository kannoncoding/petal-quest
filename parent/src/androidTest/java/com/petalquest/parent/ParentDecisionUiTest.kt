package com.petalquest.parent

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ParentDecisionUiTest {
    @Test fun lowEarnedScoreCanPublishOnlyWithCompleteDutiesAndPendingDay() {
        val date = "2026-11-04"
        val summary = JSONObject().put("local_date", date).put("status", "pending")
            .put("preview", JSONObject().put("actual_score", 15))
        val task = JSONObject().put("id", "fixture").put("local_date", date).put("points_snapshot", 100)
        val dashboard = JSONObject().put("server_local_date", "2026-11-05")
            .put("day_summaries", JSONArray().put(summary)).put("tasks", JSONArray().put(task))
        assertNull(publicationIssue(dashboard, date))
        val manifest = JSONArray().put(JSONObject(task.toString()))
        assertTrue(publicationTasksetMatches(dashboard, date, manifest))
        assertFalse(publicationTasksetMatches(dashboard, date, null))
        manifest.getJSONObject(0).put("title_snapshot", "Different saved duty")
        assertFalse(publicationTasksetMatches(dashboard, date, manifest))
        task.put("points_snapshot", 15)
        assertTrue(publicationIssue(dashboard, date)?.contains("incomplete") == true)
        task.put("points_snapshot", 100)
        summary.put("status", "finalized")
        assertTrue(publicationIssue(dashboard, date)?.contains("already") == true)
    }
}
