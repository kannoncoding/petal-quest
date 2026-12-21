package com.petalquest.core.sync

import org.junit.Test
import org.junit.Assert.*

class FamilyMessageTest {
 @Test fun eventCopy() {
    fun text(topic:String,kind:String="")=familyMessage(topic,"Alex","",kind,true)
    assertEquals("Alex submitted a task. Please review it.",text("submission.pending"))
    assertTrue(text("submission.resubmitted").contains("resubmitted"))
    for(kind in listOf("achievement","privilege")) assertTrue(text("extra_outcome.requested",kind).contains(kind))
    assertNotEquals(text("school.item_saved"),text("personal_reminder.created"))
    assertTrue(familyMessage("reward.requested","null","","",true).startsWith("Your teen"))
    for(outcome in listOf("approved","returned")) assertTrue(familyMessage("submission.reviewed","",outcome,"",false).contains(outcome))
    assertEquals("rewards",noticeDestination("extra_outcome.requested","review",true))
    assertEquals("routines",noticeDestination("school.item_saved","school",true))
    assertEquals("results",noticeDestination("day.finalized","results",false))
    assertFalse(text("unknown","secret").contains("secret"))
 }
}
