package com.example.petalquest

import org.junit.Assert.*
import org.junit.Test

class TeenLevelTest {
    @Test fun dismissalSurvivesRefreshRotationAndCycleButNotBackground() {
        val visits = LevelVisits()
        visits.start()
        assertTrue(visits.pending("teen"))
        visits.dismiss("teen")
        assertFalse(visits.pending("teen"))
        assertTrue(visits.pending("sibling"))
        visits.stop(rotating = true)
        visits.start()
        assertFalse(visits.pending("teen"))
        visits.start() // Cycle starts before Home stops.
        visits.stop(rotating = false)
        visits.start()
        visits.stop(rotating = false)
        assertFalse(visits.pending("teen"))
        visits.stop(rotating = false)
        visits.start()
        assertTrue(visits.pending("teen"))
        assertEquals(2, visits.visit)
    }

    @Test fun earnedBadgesRemainAvailableAfterLevelLossAndWhileBenefitsArePending() {
        val badge = LevelPrize(5, 10, "Bloom", null, true)
        val level = TeenLevel(4, 5, "Scout", badge, emptyList(), listOf(
            badge, badge.copy(level = 10, benefit = "Movie", delivered = false), badge.copy(level = 3, badge = null)
        ))
        assertEquals(badge, level.equipped(5))
        assertEquals("Movie", level.equipped(10)?.benefit)
        assertNull(level.equipped(3))
        assertNull(level.equipped(50))
        assertNull(level.equipped(0))
    }

    @Test fun questsContributeEquallyAndOverachievementCannotFillOtherQuests() {
        val level = TeenLevel(2, 2, "Scout", LevelPrize(3, 10, null, null, false),
            listOf(LevelQuest("A", 8, 2), LevelQuest("B", 1, 2)), emptyList())
        assertEquals(0.75f, level.progress, 0.001f)
        assertEquals(0f, level.copy(quests = emptyList()).progress, 0f)
        assertEquals(1f, level.copy(next = null, quests = emptyList()).progress, 0f)
    }
}
