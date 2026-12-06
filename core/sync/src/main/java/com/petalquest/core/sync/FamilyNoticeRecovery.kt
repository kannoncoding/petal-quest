package com.petalquest.core.sync

import android.util.AtomicFile
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import org.json.JSONObject

/** Polls recipient-scoped envelopes, never private delivery tables or business/health payloads. */
internal object FamilyNoticeRecovery {
 suspend fun recover(runtime:FamilySync) {
  if(!runtime.registration.optedIn()) return
  val (session,member)=runtime.authorize()
  // Start a fresh window per account session. Upgrading/enabling must not alert a seven-day backlog.
  val file=AtomicFile(File(runtime.context.noBackupFilesDir,"family-notice-recovery.json"))
  val key=listOf(session.generation,member.familyId,member.actorId).joinToString(":")
  val since=synchronized(this) {
   val state=if(file.baseFile.exists()) JSONObject(String(file.readFully(),Charsets.UTF_8)) else JSONObject()
   if(state.optString("binding")==key) state.getLong("since") else {
    val now=System.currentTimeMillis()/1000
    val stream=file.startWrite()
    try { stream.write(JSONObject().put("binding",key).put("since",now).toString().toByteArray(Charsets.UTF_8));file.finishWrite(stream) }
    catch(e:Exception) { file.failWrite(stream);throw e }
    now
   }
  }
  val result=runtime.service.rpc("list_family_notices",session.token,JSONObject().put("p_limit",100))
  if(!runtime.current(session) || runtime.currentMembership()!=member) return
  val notices=result.getJSONArray("notices")
  // Oldest first leaves the newest destination on the single grouped notification.
  for(index in notices.length()-1 downTo 0) {
   val row=notices.getJSONObject(index)
   val values=listOf("event_id","recipient_user_id","family_id","teen_id","local_date","destination","created_at","expires_at")
    .filter { !row.isNull(it) }.associateWith { row.getString(it) }
   val envelope=envelope(values,since) ?: continue
   FamilyPushNotifications.receive(runtime.context,envelope,session.generation)
  }
 }
 internal fun envelope(row:Map<String,String>,since:Long):Map<String,String>? {
  val created=epoch(row["created_at"]) ?: return null
  val expires=epoch(row["expires_at"]) ?: return null
  if(created<since) return null
  return row.filterKeys { it in FamilyPushRetryPolicy.keys }.toMutableMap().apply {
   put("kind","family_update");put("expires_at_epoch",expires.toString())
  }
 }
 private fun epoch(value:String?):Long? { return try {
  // Postgres emits fractional seconds and either Z or an explicit numeric offset.
  val normalized=value?.replace(Regex("\\.\\d+(?=Z|[+-]\\d{2}:?\\d{2}$)"),"") ?: return null
  val format=SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX",Locale.ROOT).apply { isLenient=false }
  val position=java.text.ParsePosition(0)
  format.parse(normalized,position)?.takeIf { position.index==normalized.length }?.time?.div(1000)
 } catch(_:Exception) { null } }
}
