package com.petalquest.core.reminders

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class CheckpointExpiryTest {
    private fun at(value:String)=Instant.parse(value).toEpochMilli()
    @Test fun olderCheckpointWithoutStoredExpiryEndsAtOriginalCostaRicaMidnight() {
        val expiry=CheckpointExpiry.atEndOfDay("2026-10-25")
        assertEquals(at("2026-10-26T06:00:00Z"),expiry)
        assertTrue(expiry<=at("2026-10-26T06:00:00Z"))
        assertTrue(expiry<at("2026-10-26T06:15:00Z"))
    }
    @Test fun existingEarlierExpiryIsPreservedAndLaterExpiryCannotExtendTheDay() {
        assertEquals(at("2026-10-26T05:30:00Z"),CheckpointExpiry.atEndOfDay("2026-10-25",at("2026-10-26T05:30:00Z")))
        assertEquals(at("2026-10-26T06:00:00Z"),CheckpointExpiry.atEndOfDay("2026-10-25",at("2026-10-27T06:00:00Z")))
    }
    @Test fun snoozeWithinOriginalDayIsAllowedButMidnightAndBeyondAreRefused() {
        val expiry=CheckpointExpiry.atEndOfDay("2026-10-25")
        assertEquals(at("2026-10-26T05:59:00Z"),CheckpointExpiry.snoozeUntil(at("2026-10-26T05:49:00Z"),10,expiry))
        assertNull(CheckpointExpiry.snoozeUntil(at("2026-10-26T05:50:00Z"),10,expiry))
        assertNull(CheckpointExpiry.snoozeUntil(at("2026-10-26T05:55:00Z"),10,expiry))
    }
}
