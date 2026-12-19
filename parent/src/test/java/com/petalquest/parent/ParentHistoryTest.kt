package com.petalquest.parent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParentHistoryTest {
    @Test fun selectedDateInSpanish() {
        assertEquals("Jueves 17 de Diciembre 2026", historyDate("2026-12-17"))
    }

    @Test fun sealUsesRecordedInstantOrCalendarDate() {
        assertEquals("Saturday 19, December 2026", historySeal("2026-12-20T05:59:59Z"))
        assertEquals("Sunday 20, December 2026", historySeal("2026-12-20T06:00:00Z"))
        assertEquals("Saturday 19, December 2026", historySeal("2026-12-19"))
        assertNull(historySeal("invalid"))
    }

    @Test fun omitsPlaceholdersAndPreservesZeroAndMultilineNotes() {
        listOf(null, "", "  ", " None ", "NONE", "null").forEach { assertNull(historyValue(it)) }
        assertEquals("0", historyValue("0"))
        val note = "Check the lunchbag.\n".repeat(100).trim()
        assertEquals(note, historyValue(note))
    }
}
