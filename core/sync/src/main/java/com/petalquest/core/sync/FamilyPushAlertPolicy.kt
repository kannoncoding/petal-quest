package com.petalquest.core.sync

/** Quiet a burst without suppressing later distinct updates on the same visible card. */
internal object FamilyPushAlertPolicy {
 const val BURST_WINDOW_MILLIS=60_000L
 fun shouldAlert(nowMillis:Long,lastAudibleMillis:Long?):Boolean =
  lastAudibleMillis==null || nowMillis<lastAudibleMillis || nowMillis-lastAudibleMillis>=BURST_WINDOW_MILLIS
}
