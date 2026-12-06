package com.petalquest.core.sync

import com.petalquest.core.network.FamilyServiceRejected
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class PushDeliveryExecutorTest {
 @Test fun successfulDeliveryCompletesAfterExecutingCallback() = runBlocking {
  var delivered=false
  assertEquals(PushDeliveryOutcome.COMPLETE,executePushDelivery { delivered=true })
  assertTrue(delivered)
 }
 @Test fun temporaryNetworkFailureRequestsRetryInsteadOfDroppingDelivery() = runBlocking {
  assertEquals(PushDeliveryOutcome.RETRY,executePushDelivery { throw IOException("offline") })
 }
 @Test fun revokedMembershipAndPermanentServerDenialsCompleteWithoutRetry() = runBlocking {
  assertEquals(PushDeliveryOutcome.COMPLETE,executePushDelivery { throw FamilyAccessDenied() })
  for(status in listOf(400,403,404)) assertEquals("HTTP $status",PushDeliveryOutcome.COMPLETE,
   executePushDelivery { throw FamilyServiceRejected(status,"denied") })
 }
 @Test fun expiredAccessTokenTimeoutRateLimitAndServerOutageRemainRetryable() = runBlocking {
  for(status in listOf(401,408,429,500,503)) assertEquals("HTTP $status",PushDeliveryOutcome.RETRY,
   executePushDelivery { throw FamilyServiceRejected(status,"temporarily unavailable") })
 }
 @Test fun cancellationPropagatesTheOriginalFailure() = runBlocking {
  val cancelled=CancellationException("work cancelled")
  try {
   executePushDelivery { throw cancelled }
   fail("Cancellation must propagate to WorkManager")
  } catch(actual:CancellationException) { assertSame(cancelled,actual) }
 }
}
