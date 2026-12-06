package com.example.petalquest

import com.petalquest.core.ui.TaskDisplayCopy
import com.petalquest.core.ui.taskDisplayCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskCopyTest {
    @Test fun recognizedWeekdayCopyHasExactOrderedBullets() {
        assertEquals(TaskDisplayCopy("Afternoon Check 1", listOf("Clean up lunchbag", "Take a shower", "Clean up room", "Brush teeth", "Clean and Use Mouth Piece")),
            taskDisplayCopy("duty-wd-002", "🎒 Lunchbag + Shower + Room @4PM"))
        assertEquals(listOf("Study", "Homework", "Check High School pendings", "Prepare & Review Bagpack"),
            taskDisplayCopy("duty-wd-003", "📚 Homework/Study + HighSchool Pendings + BagPack preparation + review @5:30PM").description)
        assertEquals("Afternoon Check 2", taskDisplayCopy("duty-wd-003", "Homework/Study + HighSchool Pendings + Backpack preparation + review @5:30PM").title)
    }

    @Test fun customOrMismatchedKeysKeepSourceCopy() {
        listOf("My family shower routine", "Lunchbag + Shower + Room @4PM plus laundry").forEach { title ->
            assertEquals(TaskDisplayCopy(title), taskDisplayCopy("duty-wd-002", title))
        }
        assertEquals(TaskDisplayCopy("Final Attitude Check"), taskDisplayCopy("custom-task", "Final Attitude Check"))
        assertEquals(TaskDisplayCopy("Lunchbag + Shower + Room @4PM"), taskDisplayCopy("duty-we-002", "Lunchbag + Shower + Room @4PM"))
    }

    @Test fun keylessLegacyCopyRequiresWholeNormalizedRecognizedName() {
        assertEquals("Morning Attitude Check", taskDisplayCopy("", "⚠️ 1st Attitude Check").title)
        assertEquals(TaskDisplayCopy("1st Attitude Check with Dad"), taskDisplayCopy("", "1st Attitude Check with Dad"))
        assertEquals(TaskDisplayCopy("Afternoon Check 1"), taskDisplayCopy("", "Afternoon Check 1"))
        assertEquals(listOf("Check High School Pendings", "Study", "Check Church Pendings"),
            taskDisplayCopy("", "📚 Check HS + Other Pendings / Study @2PM").description)
    }

    @Test fun vacationSnapshotOmitsSchoolPreparationWithoutCurrentPolicy() {
        val shower = taskDisplayCopy("duty-wd-002", "Shower + Room @4PM")
        assertEquals("Afternoon Check 1", shower.title)
        assertFalse(shower.description.contains("Clean up lunchbag"))
        assertTrue(taskDisplayCopy("duty-wd-002", "Lunchbag + Shower + Room @4PM").description.contains("Clean up lunchbag"))
        assertEquals(listOf("Room Organization check", "Charge your devices"),
            taskDisplayCopy("duty-wd-005", "Room clean up @6PM").description)
    }

    @Test fun weekendChecksHaveDistinctCopyAndOptionalTasksKeepTheirSource() {
        assertEquals(TaskDisplayCopy("Morning Check 1", listOf("Room clean up", "Laundry")),
            taskDisplayCopy("duty-we-002", "➡️ Room + Laundry @11AM"))
        assertEquals(TaskDisplayCopy("Morning Check 2", listOf("Shower", "Room Organization")),
            taskDisplayCopy("duty-we-003", "🚿 Shower +No Mess @1PM"))
        val weekendAfternoon = TaskDisplayCopy("Afternoon Check 1", listOf("Check High School Pendings", "Study", "Check Church Pendings"))
        assertEquals(weekendAfternoon, taskDisplayCopy("duty-we-004", "📚 Check HS + Other Pendings / Study @2PM"))
        assertEquals(weekendAfternoon, taskDisplayCopy("duty-we-004", "Afternoon Check 1"))
        assertTrue(taskDisplayCopy("duty-wd-002", "Afternoon Check 1").description.contains("Clean up lunchbag"))
        listOf("duty-wd-007" to "🌱 Water plants",
            "duty-we-013" to "📚 Hikari Shop").forEach { (key, title) ->
            assertEquals(TaskDisplayCopy(title), taskDisplayCopy(key, title))
        }
        assertEquals(TaskDisplayCopy("Afternoon Attitude Check"), taskDisplayCopy("duty-we-005", "⚠️ 2nd Attitude Check + mouth piece check @5PM"))
        assertEquals(TaskDisplayCopy("Night Attitude check"), taskDisplayCopy("duty-we-014", "🙂 Final Attitude Check"))
        assertEquals(listOf("House help", "Reading and Meditation"), taskDisplayCopy("duty-we-006", "✨ House Help + meditation/reading").description)
    }
}
