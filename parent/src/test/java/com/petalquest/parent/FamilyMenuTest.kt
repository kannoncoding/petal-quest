package com.petalquest.parent

import org.junit.Assert.assertEquals
import org.junit.Test

class FamilyMenuTest {
    @Test fun rootHasOnlyTwoGroups() {
        assertEquals(listOf("Ajustes y configuración", "Family Info"), familyGroups.values.toList())
        assertEquals(familyGroups.keys, familyDestinations.keys)
    }

    @Test fun destinationsRemainInOrder() {
        assertEquals(listOf("Family Settings","Daily Duties & Rules","Vacation Schedule"),
            familyDestinations.getValue("Preferences").values.toList())
        assertEquals(listOf("Adventure Levels","Month to Date Stats","Health & Care"),
            familyDestinations.getValue("FamilyInfo").values.toList())
    }

    @Test fun eachDestinationReturnsToItsGroup() {
        for (name in listOf("Settings","Rules","Vacation")) assertEquals("Preferences",familyBack(name))
        for (name in listOf("Adventure","MonthStats","Health")) assertEquals("FamilyInfo",familyBack(name))
        for (name in familyGroups.keys) assertEquals("Access",familyBack(name))
        assertEquals("Settings",familyBack("Account"))
        assertEquals("Overview",familyBack("Access"))
        assertEquals("Overview",familyBack("Review"))
    }
}
