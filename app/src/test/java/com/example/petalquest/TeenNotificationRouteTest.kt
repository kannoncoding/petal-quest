package com.example.petalquest

import org.junit.Assert.*
import org.junit.Test

class TeenNotificationRouteTest {
    private val today = "2026-10-25"
    @Test fun datedFamilyDestinationsKeepTheirDestination() {
        mapOf("today" to "Quests", "school" to "School",
            "rewards" to "Rewards", "routines" to "Reminders").forEach { (destination, page) ->
            assertEquals(TeenNotificationRoute(page), teenNotificationRoute(destination,"2026-10-24",today))
        }
    }
    @Test fun previousDayReviewKeepsTheQuestWeekWithoutSubmitting() {
        assertEquals(TeenNotificationRoute("Quests",questDate="2026-10-24"),teenNotificationRoute("review","2026-10-24",today))
        assertEquals(TeenNotificationRoute("Quests"),teenNotificationRoute("review",today,today))
        assertEquals(TeenNotificationRoute("Quests"),teenNotificationRoute("review","invalid",today))
        assertEquals(TeenNotificationRoute("Quests"),teenNotificationRoute("today","2026-10-24",today))
    }
    @Test fun onlyResultsSelectsHistoricalDate() {
        assertEquals(TeenNotificationRoute("History","2026-10-24"),teenNotificationRoute("results","2026-10-24",today))
        assertEquals(TeenNotificationRoute("History",today),teenNotificationRoute("results","2026-02-30",today))
    }
    @Test fun unknownAndPrivateDestinationsDoNotNavigate() {
        listOf("cycle","health","unknown").forEach { assertNull(teenNotificationRoute(it,today,today)) }
        assertNull(teenNotificationRoute(null,today,today))
    }
    @Test fun legacyLocalDateAndNewLocalSourceRoutesRemainDistinct() {
        assertEquals(TeenNotificationRoute("History",today),teenNotificationRoute(null,today,today,localReminder=true))
        assertNull(teenNotificationRoute(null,"bad-date",today,localReminder=true))
        assertEquals(TeenNotificationRoute("School"),teenNotificationRoute("school",today,today,localReminder=true))
        assertEquals(TeenNotificationRoute("Quests"),teenNotificationRoute("review",today,today,localReminder=true))
        assertEquals(TeenNotificationRoute("History","2026-10-24"),teenNotificationRoute("results","2026-10-24",today,localReminder=true))
    }
}
