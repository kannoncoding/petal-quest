package com.petalquest.core.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Push carries a navigation hint; current server membership is checked before display. */
object FamilyPushNotifications {
 /** Serializes the final display with logout invalidation and notification cancellation. */
 fun withCurrentDeliveryLock(expectedGeneration:String,block:()->Unit) = synchronized(this) {
  val runtime=FamilySync.get() ?: return@synchronized
  if(runtime.deliveryBlocked() || runtime.currentSession()?.generation!=expectedGeneration) return@synchronized
  block()
 }
 internal fun clear(context:Context, invalidate:()->Unit) = synchronized(this) {
  invalidate()
  context.getSystemService(NotificationManager::class.java).cancelAll()
  context.getSharedPreferences("family-push-receipts",Context.MODE_PRIVATE).edit().clear().commit()
 }
 suspend fun receive(context: Context, data: Map<String,String>, expectedGeneration:String) = withContext(Dispatchers.IO) {

   val runtime=FamilySync.get() ?: return@withContext
   if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return@withContext
   if(runtime.currentSession()?.generation!=expectedGeneration) return@withContext
   val (session,member)=runtime.authorize()
   if(session.generation!=expectedGeneration) return@withContext
   val hint=FamilyNotificationGate.parse(data,session,member) ?: return@withContext
   if(!runtime.current(session)) return@withContext
   val key=session.generation+":"+hint.eventId
   val receipts=context.getSharedPreferences("family-push-receipts",Context.MODE_PRIVATE)
   if(receipts.contains(key)) return@withContext
   if(member.role=="parent") {
    val authorization=runtime.service.rpc(
     "authorize_parent_family_notice_display",session.token,JSONObject().put("p_event_id",hint.eventId)
    )
    if(!authorization.getBoolean("authorized")) return@withContext
   }
   val detail=try {
    runtime.service.rpc("family_notice_detail",session.token,JSONObject().put("p_event_id",hint.eventId))
   } catch(e:kotlinx.coroutines.CancellationException) { throw e }
   catch(_:Exception) { JSONObject() }
   val topic=detail.optString("topic")
   val text=familyMessage(topic,detail.optString("name"),detail.optString("outcome"),detail.optString("kind"),member.role=="parent")
   synchronized(this@FamilyPushNotifications) {
    if(FamilyNotificationGate.parse(data,session,member)==null) return@synchronized
    if(receipts.contains(key) || !runtime.current(session) || runtime.currentMembership()!=member || runtime.deliveryBlocked()) return@synchronized
    val manager=context.getSystemService(NotificationManager::class.java)
    // A burst updates one current family notice; every event still has its own receipt.
    val notificationTag="family-update:${member.familyId}:${member.role}"
    manager.activeNotifications.filter { it.id==2 && it.tag!=notificationTag }.forEach { manager.cancel(it.tag,it.id) }
    if(Build.VERSION.SDK_INT>=26) manager.createNotificationChannel(NotificationChannel("family_updates","Family updates",NotificationManager.IMPORTANCE_DEFAULT))
    val intent=context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return@synchronized
    intent.data=Uri.parse("petalquest://family/"+hint.eventId)
    intent.putExtra("family_id",hint.familyId).putExtra("family_teen",hint.teenId).putExtra("family_destination",noticeDestination(topic,hint.destination,member.role=="parent")).putExtra("family_date",hint.localDate).putExtra("family_session",session.generation)
    val open=PendingIntent.getActivity(context,0,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val now=System.currentTimeMillis()
    val alertKey="last-audible:$notificationTag"
    val lastAudible=if(receipts.contains(alertKey)) receipts.getLong(alertKey,0) else null
    val alertAllowed=FamilyPushAlertPolicy.shouldAlert(now,lastAudible)
    val notice=NotificationCompat.Builder(context,"family_updates").setSmallIcon(com.petalquest.core.sync.R.drawable.ic_notification_lotus)
     .setContentTitle(if(member.role=="parent") "Petal Quest Parent" else "Petal Quest").setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
     .setPublicVersion(NotificationCompat.Builder(context,"family_updates").setSmallIcon(com.petalquest.core.sync.R.drawable.ic_notification_lotus).setContentTitle("Petal Quest").setContentText("Family update").build())
     .setOnlyAlertOnce(!alertAllowed).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build()
    manager.notify(notificationTag,2,notice)
    val edit=receipts.edit()
    receipts.all.forEach { (k,v)-> if(v is Long && now-v>7L*24*60*60*1000) edit.remove(k) }
    if(alertAllowed) edit.putLong(alertKey,now)
    edit.putLong(key,now).apply()
    // A recovered duplicate is a no-op; only a newly displayed event invalidates screens.
    runtime.hint()
   }

 }
}
