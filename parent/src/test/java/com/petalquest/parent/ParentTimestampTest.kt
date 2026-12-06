package com.petalquest.parent

import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class ParentTimestampTest {
    @Test fun utcInstantCrossesToPreviousCostaRicaDay() {
        assertEquals("4-Nov-2026 8:00 PM", formatParentTimestamp("2026-11-05T02:00:00Z"))
    }

    @Test fun respectsExplicitOffsetAndFractionalSeconds() {
        assertEquals("4-Nov-2026 8:00 PM", formatParentTimestamp("2026-11-05T07:30:42.123456+05:30"))
        assertEquals("4-Nov-2026 12:00 AM", formatParentTimestamp("2026-11-04T00:00:00-06:00"))
    }

    @Test fun deviceLanguageAndTimezoneDoNotChangeFamilyTimestamp() {
        val locale = Locale.getDefault()
        val zone = TimeZone.getDefault()
        try {
            Locale.setDefault(Locale.JAPAN)
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
            assertEquals("4-Nov-2026 8:00 PM", formatParentTimestamp("2026-11-05T02:00:00+00:00"))
        } finally {
            Locale.setDefault(locale)
            TimeZone.setDefault(zone)
        }
    }

    @Test fun neverInventsTimeForCalendarDatesOrMalformedValues() {
        for (value in listOf("2026-11-04", "", "No date", "2026-11-04T20:00:00")) {
            assertEquals(value, formatParentTimestamp(value))
        }
    }
}
