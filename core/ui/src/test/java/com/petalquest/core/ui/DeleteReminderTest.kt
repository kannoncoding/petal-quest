package com.petalquest.core.ui

import org.junit.Assert.*
import org.junit.Test

class DeleteReminderTest {
    @Test fun onlyParentCanDeleteAnAssignedOccurrence() {
        assertTrue(canDeleteReminder("parent","routine",false))
        assertFalse(canDeleteReminder("teen","routine",false))
        assertFalse(canDeleteReminder("observer","routine",false))
    }

    @Test fun schoolChangeRequiresApprovalAndCannotBeRequestedTwice() {
        assertTrue(canDeleteReminder("teen","school",false))
        assertFalse(canDeleteReminder("teen","school",true))
        assertTrue(canDeleteReminder("parent","school",true))
        assertFalse(canDeleteReminder("observer","school",false))
        assertFalse(canDeleteReminder("parent","personal",false))
    }
}
