package com.petalquest.core.sync

import org.junit.Assert.*
import org.junit.Test

class FamilyPushRetryPolicyTest {
 private val hint=mapOf("kind" to "family_update","recipient_user_id" to "user","family_id" to "family","event_id" to "event","destination" to "today","expires_at_epoch" to "200")
 @Test fun persistsOnlyAllowlistedSmallMetadata() {
  val safe=FamilyPushRetryPolicy.metadata(hint+mapOf("journal" to "private","token" to "secret"),100)!!
  assertFalse(safe.containsKey("journal"));assertFalse(safe.containsKey("token"))
  assertNull(FamilyPushRetryPolicy.metadata(hint+("family_id" to "x".repeat(129)),100))
 }
 @Test fun retryCannotCrossRecipientSessionExpiryOrAttemptBound() {
  assertTrue(FamilyPushRetryPolicy.eligible(hint,"user","g","g",7,199))
  assertFalse(FamilyPushRetryPolicy.eligible(hint,"other","g","g",0,100))
  assertFalse(FamilyPushRetryPolicy.eligible(hint,"user","new","old",0,100))
  assertFalse(FamilyPushRetryPolicy.eligible(hint,"user","g","g",8,100))
  assertFalse(FamilyPushRetryPolicy.eligible(hint,"user","g","g",0,200))
 }
}
