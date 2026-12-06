package com.example.petalquest

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.petalquest.core.ui.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic presentation records only; no family data or network access. */
@RunWith(AndroidJUnit4::class)
class TaskPresentationTest {
    private fun task(id: String, points: Any? = null, date: String = "2026-10-25", key: String = "") =
        JSONObject().put("id", id).put("title_snapshot", id).put("local_date", date)
            .put("catalogue_key", key).apply { if (points != null) put("points_snapshot", points) }

    @Test fun optionalBoundaryRequiresAnExplicitSnapshot() {
        listOf(0, 1, 2, 4).forEach { assertTrue(isOptionalTask(task("optional", it))) }
        listOf(5, 12, -1).forEach { assertFalse(isOptionalTask(task("required", it))) }
        assertFalse(isOptionalTask(task("missing").put("points", 2)))
        assertFalse(isOptionalTask(task("null").put("points_snapshot", JSONObject.NULL)))
        assertFalse(isOptionalTask(task("invalid", "unknown")))
    }

    @Test fun eachDayKeepsTrackerOrderThenOptionalTasksWithoutChangingSnapshots() {
        val rows = listOf(task("optional-first", 2), task("final", 10, key="duty-wd-014"),
            task("required-a", 5), task("optional-second", 1), task("required-b", 8),
            task("next-day", 0, date="2026-10-26"))
        val before = rows.map { it.toString() }
        assertEquals(listOf("required-a", "required-b", "final", "optional-first", "optional-second", "next-day"),
            orderedTaskPresentation(rows).map { it.getString("id") })
        assertEquals(before, rows.map { it.toString() })
    }

    @Test fun legacyTitleAndCatalogueKeyHaveTheSameFinalAttitudePosition() {
        val legacy = task("final", 10).put("title_snapshot", "Final attitude check")
        assertEquals(listOf("required", "final", "extra"),
            orderedTaskPresentation(listOf(task("extra", 1), legacy, task("required", 5))).map { it.getString("id") })
    }

    @Test fun importedRecordsUseOriginalPointsAndStableSourceOrder() {
        val source = listOf(task("extra-a").put("points", 2), task("required-a").put("points", 5),
            task("extra-b").put("points", 0), task("required-b").put("points", 10))
        assertEquals(listOf("required-a", "required-b", "extra-a", "extra-b"),
            optionalTasksLast(source, historical=true).map { it.getString("id") })
    }

    @Test fun outcomeTonesStayDistinct() {
        assertEquals(PetalStatusTone.Success, petalStatusTone("approved"))
        assertEquals(PetalStatusTone.Success, petalStatusTone("confirmed"))
        assertEquals(PetalStatusTone.Rejected, petalStatusTone("failed"))
        assertEquals(PetalStatusTone.Rejected, petalStatusTone("rejected"))
        assertEquals(PetalStatusTone.Returned, petalStatusTone("returned"))
    }
}
