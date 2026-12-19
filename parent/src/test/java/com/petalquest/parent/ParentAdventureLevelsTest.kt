package com.petalquest.parent

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParentAdventureLevelsTest {
    @Test fun onlyOutstandingBenefitsCanBeConfirmed() {
        val reward = JSONObject().put("level", 3).put("benefit", "Movie night")
        assertNull(pendingAdventureBenefit(reward))
        reward.put("delivered", false)
        assertEquals("Movie night", pendingAdventureBenefit(reward))
        assertNull(pendingAdventureBenefit(reward.put("delivered", true)))
        assertNull(pendingAdventureBenefit(reward.put("delivered", false).put("benefit", JSONObject.NULL)))
        assertNull(pendingAdventureBenefit(reward.put("benefit", " ")))
        assertNull(pendingAdventureBenefit(reward.put("benefit", "Movie night").put("level", 0)))
    }

    @Test fun historyShowsDirectionAndMagnitude() {
        assertEquals("Level 1 → 3 (+2)", adventureChange(1, 3))
        assertEquals("Level 3 → 2 (-1)", adventureChange(3, 2))
        assertEquals("Stayed at level 2", adventureChange(2, 2))
    }
}
