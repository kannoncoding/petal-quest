package com.petalquest.core.sync

import android.util.AtomicFile
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Token and installation state live under no_backup, never in family snapshots. */
class FamilyDeviceRegistration internal constructor(private val runtime: FamilySync) {
 private val mutex=Mutex()
 private val changes=MutableStateFlow(0)
 val updates=changes.asStateFlow()
 enum class Status { NOT_ENABLED, BLOCKED, NEEDS_CONFIRMATION, CONFIRMED }
 fun status(): Status = try { currentStatus() } catch(_:Exception) { Status.NEEDS_CONFIRMATION }
 private fun currentStatus(): Status {
  if(!notificationsAllowed()) return if(optedIn()) Status.BLOCKED else Status.NOT_ENABLED
  val session=runtime.currentSession() ?: return Status.NEEDS_CONFIRMATION
  val member=runtime.currentMembership() ?: return Status.NEEDS_CONFIRMATION
  if(!member.active || member.userId!=session.userId || member.role!=runtime.role) return Status.NEEDS_CONFIRMATION
  val state=read(); val token=state.optString("token")
  val now=System.currentTimeMillis(); val confirmed=state.optLong("confirmedAt",0)
  return if(token.isNotBlank() && state.optString("bound")==binding(session.generation,session.userId,session.endpointId,member.familyId,member.actorId,token)
   && now>=confirmed && now-confirmed<24L*60*60*1000) Status.CONFIRMED else Status.NEEDS_CONFIRMATION
 }
 fun optedIn()=File(runtime.context.noBackupFilesDir,"family_push_enabled").exists() ||
  (runtime.role=="parent" && File(runtime.context.noBackupFilesDir,"parent_push_enabled").exists())
 private fun binding(generation:String,user:String,endpoint:String,family:String,actor:String,token:String)=
  listOf(generation,user,endpoint,family,actor,runtime.role,token).joinToString(":")
 private fun notificationsAllowed(): Boolean {
  if(android.os.Build.VERSION.SDK_INT>=33 && runtime.context.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED) return false
  val manager=androidx.core.app.NotificationManagerCompat.from(runtime.context)
  if(!manager.areNotificationsEnabled()) return false
  if(android.os.Build.VERSION.SDK_INT>=26 && runtime.context.getSystemService(android.app.NotificationManager::class.java)
    .getNotificationChannel("family_updates")?.importance==android.app.NotificationManager.IMPORTANCE_NONE) return false
  return optedIn()
 }
 private val file=AtomicFile(File(runtime.context.noBackupFilesDir,"family-device.json"))
 /** Own installation handle only; tokens and binding secrets remain private. */
 fun installationId():String = read().getString("installation")
 private fun read(): JSONObject = synchronized(this) { if(file.baseFile.exists()) JSONObject(String(file.readFully(),Charsets.UTF_8)) else JSONObject().put("installation",UUID.randomUUID().toString()).also { save(it) } }
 private fun save(state: JSONObject) { val stream=file.startWrite(); try { stream.write(state.toString().toByteArray(Charsets.UTF_8)); file.finishWrite(stream) } catch(e: Exception) { file.failWrite(stream); throw e } }
 fun updateToken(token: String) { require(token.isNotBlank()); runtime.scope.launch { try { registerToken(token) } catch(_: Exception) { }; runtime.kick() } }
 /** Explicit enable waits for the family-registration receipt, not just Firebase token retrieval. */
 suspend fun registerToken(token:String, force:Boolean=true, expectedGeneration:String?=null, expectedFamilyId:String?=null) = withContext(Dispatchers.IO) { mutex.withLock {
  require(token.isNotBlank())
  check(expectedGeneration==null || runtime.currentSession()?.generation==expectedGeneration) { "Family account changed." }
  synchronized(this@FamilyDeviceRegistration) {
   val state=read()
   if(state.optString("token")!=token) { state.put("token",token).remove("bound");save(state) }
  }
  check(notificationsAllowed()) { "Notifications are disabled on this device." }
  reconcileLocked(force = force, expectedGeneration=expectedGeneration, expectedFamilyId=expectedFamilyId)
 } }
 internal suspend fun reconcile() = mutex.withLock {
  if(!notificationsAllowed()) return@withLock
  reconcileLocked()
 }
 private suspend fun reconcileLocked(force: Boolean = false, expectedGeneration:String?=null, expectedFamilyId:String?=null) {
  val (session,member)=runtime.authorize()
  check((expectedGeneration==null || session.generation==expectedGeneration) &&
   (expectedFamilyId==null || member.familyId==expectedFamilyId)) { "Family account changed." }
  val state=read(); val token=state.optString("token"); if(token.isBlank()) return
  val binding=binding(session.generation,session.userId,session.endpointId,member.familyId,member.actorId,token)
  val now=System.currentTimeMillis()
  val confirmedAt=state.optLong("confirmedAt",0)
  if(!force && state.optString("bound")==binding && now>=confirmedAt && now-confirmedAt<24L*60*60*1000) return
  // Replaying an old idempotency receipt cannot repair a revoked/missing registration.
  // Server enrollment is preserved for the same active account and token.
  val requestId=UUID.randomUUID().toString()
  check(runtime.current(session))
  val result=runtime.service.rpc("register_family_device",session.token,JSONObject().put("p_installation_id",state.getString("installation")).put("p_token",token).put("p_app",runtime.role).put("p_request_id",requestId))
  check(runtime.current(session)); check(result.optString("request_id")==requestId && result.optString("status")=="registered")
  synchronized(this) { val latest=read(); if(latest.optString("token")==token && runtime.current(session)) { latest.put("bound",binding).put("confirmedAt",now); save(latest) } }
  changes.value++
 }
 internal suspend fun unregister() = mutex.withLock {
  try {
   val s=runtime.local.sessionStore().read() ?: return@withLock
   val active=runtime.token(s); val state=read(); val id=UUID.randomUUID().toString()
   check(runtime.current(s))
   runtime.service.rpc("unregister_family_device",active.token,JSONObject().put("p_installation_id",state.getString("installation")).put("p_request_id",id))
  } finally { synchronized(this) { val state=read(); state.remove("bound"); save(state) }; changes.value++ }
 }
}
