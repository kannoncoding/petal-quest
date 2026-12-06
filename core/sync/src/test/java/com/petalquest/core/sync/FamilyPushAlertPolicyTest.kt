package com.petalquest.core.sync

import org.junit.Assert.*
import org.junit.Test

class FamilyPushAlertPolicyTest {
 @Test fun distinctEventsWithinBurstStayQuiet() {
  assertFalse(FamilyPushAlertPolicy.shouldAlert(100_000,100_000))
  assertFalse(FamilyPushAlertPolicy.shouldAlert(159_999,100_000))
 }
 @Test fun laterDistinctEventsMayAlertOnTheExistingCard() {
  assertTrue(FamilyPushAlertPolicy.shouldAlert(160_000,100_000))
  assertTrue(FamilyPushAlertPolicy.shouldAlert(200_000,100_000))
 }
 @Test fun firstEventAndClockRollbackDoNotSuppressAlertsIndefinitely() {
  assertTrue(FamilyPushAlertPolicy.shouldAlert(100_000,null))
  assertTrue(FamilyPushAlertPolicy.shouldAlert(90_000,100_000))
  // After that permitted alert stores the adjusted clock, its following burst is quiet.
  assertFalse(FamilyPushAlertPolicy.shouldAlert(90_001,90_000))
 }
}
