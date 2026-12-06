package com.petalquest.core.sync

/** Persist only navigation metadata, never arbitrary push fields or private content. */
internal object FamilyPushRetryPolicy {
 val keys=setOf("kind","recipient_user_id","family_id","expires_at_epoch","destination","event_id","teen_id","local_date")
 fun metadata(data:Map<String,String>,now:Long):Map<String,String>? {
  if(data["kind"]!="family_update" || data["expires_at_epoch"]?.toLongOrNull()?.let { it>now }!=true) return null
  val safe=data.filterKeys { it in keys }
  if(safe.values.any { it.length>128 } || listOf("recipient_user_id","family_id","event_id","destination").any { safe[it].isNullOrBlank() }) return null
  return safe
 }
 fun eligible(data:Map<String,String>,user:String,generation:String,expectedGeneration:String,attempt:Int,now:Long)=
  generation==expectedGeneration && data["recipient_user_id"]==user && attempt<8 && metadata(data,now)!=null
}
