package com.petalquest.parent

import org.junit.Assert.*
import org.junit.Test

class ParentCheckinRecoveryTest {
 @Test fun recoveryKeepsOnlyRoutingMetadataAndUsesApprovedFixedText() {
  val data=ParentCheckinRecoveryEnvelope.metadata(mapOf("event_id" to "event","token" to "secret",
   "score" to "10","journal" to "private","checkin_text" to "untrusted","kind" to "other"))
  assertEquals(mapOf("event_id" to "event","kind" to "parent_checkin","checkin_text" to ParentCheckinGate.TEXT),data)
 }
}
