package com.petalquest.core.sync

import org.junit.Assert.*
import org.junit.Test

class FamilyNoticeRecoveryTest {
 private val row=mapOf("created_at" to "2026-11-02T12:00:00.123456+00:00",
  "expires_at" to "2026-11-03T12:00:00Z","event_id" to "event","destination" to "today",
  "recipient_user_id" to "recipient","family_id" to "family","private_payload" to "excluded")
 @Test fun mapsOnlyMinimalEnvelopeAndParsesPostgresTimestamp() {
  val result=FamilyNoticeRecovery.envelope(row,0)!!
  assertEquals("family_update",result["kind"])
  assertEquals("1793707200",result["expires_at_epoch"])
  assertFalse(result.containsKey("private_payload"))
  assertFalse(result.containsKey("created_at"))
 }
 @Test fun skipsPreEnrollmentBacklog() {
  assertNull(FamilyNoticeRecovery.envelope(row,Long.MAX_VALUE))
 }
 @Test fun malformedDatesNeverBecomeAlerts() {
  assertNull(FamilyNoticeRecovery.envelope(row+mapOf("expires_at" to "invalid"),0))
  assertNull(FamilyNoticeRecovery.envelope(row+mapOf("created_at" to "2026-11-02T12:00:00Ztrailing"),0))
 }
}
