package com.petalquest.core.sync

import com.petalquest.core.network.FamilyServiceRejected
import kotlinx.coroutines.CancellationException

/** Shared by both push workers: temporary delivery failures must remain retryable. */
enum class PushDeliveryOutcome { COMPLETE, RETRY }

suspend fun executePushDelivery(deliver:suspend ()->Unit):PushDeliveryOutcome = try {
 deliver()
 PushDeliveryOutcome.COMPLETE
} catch(e:CancellationException) { throw e }
catch(_:FamilyAccessDenied) { PushDeliveryOutcome.COMPLETE }
catch(e:FamilyServiceRejected) {
 if(e.statusCode in 400..499 && e.statusCode !in setOf(401,408,429)) PushDeliveryOutcome.COMPLETE else PushDeliveryOutcome.RETRY
} catch(_:Exception) { PushDeliveryOutcome.RETRY }
