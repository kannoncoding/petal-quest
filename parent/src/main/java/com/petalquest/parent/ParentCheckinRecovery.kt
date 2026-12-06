package com.petalquest.parent

import com.petalquest.core.data.Session
import com.petalquest.core.network.FamilyService
import com.petalquest.core.sync.FamilySync
import org.json.JSONObject

/** Same display authorization and durable receipts as push; never opens the local vault. */
internal suspend fun recoverParentCheckins(sync:FamilySync,session:Session) {
 val context=sync.context
 if(!pushOptIn(context) || !notificationPermission(context)) return
 val notices=FamilyService(parentConfig()).rpc("list_parent_checkin_notices",session.token,
  JSONObject().put("p_installation_id",sync.registration.installationId())).getJSONArray("notices")
 for(index in 0 until notices.length()) {
  if(sync.currentSession()?.generation!=session.generation) return
  val row=notices.getJSONObject(index)
  val data=ParentCheckinRecoveryEnvelope.metadata(row.keys().asSequence().associateWith { row.getString(it) })
  context.deliverParentCheckin(data,session.generation)
 }
}

internal object ParentCheckinRecoveryEnvelope {
 private val keys=setOf("recipient_user_id","event_id","family_id","teen_id","installation_id","binding_id","local_date","expires_at_epoch")
 fun metadata(row:Map<String,String>)=row.filterKeys { it in keys }+
  mapOf("kind" to "parent_checkin","checkin_text" to ParentCheckinGate.TEXT)
}
