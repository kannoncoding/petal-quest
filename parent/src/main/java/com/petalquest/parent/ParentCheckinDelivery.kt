package com.petalquest.parent

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.util.AtomicFile
import androidx.core.app.NotificationCompat
import android.content.Context

import com.petalquest.core.data.LocalData
import com.petalquest.core.data.Session
import com.petalquest.core.network.FamilyService
import org.json.JSONObject
import kotlinx.coroutines.*
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.util.UUID

internal suspend fun Context.deliverParentCheckin(data:Map<String,String>,expectedGeneration:String) {

   if (data["kind"] != "parent_checkin" || !pushOptIn(this) || !notificationPermission(this)) return
   val envelope=ParentCheckinGate.parse(data,System.currentTimeMillis()/1000) ?: return
   val recipient=envelope.recipient
   val event=envelope.event
   val body=ParentCheckinGate.TEXT
   val config=parentConfig()
   if(!config.available) return
   val store=LocalData.getInstance(this).sessionStore()
   val initial=store.read() ?: return
   if(initial.generation!=expectedGeneration || initial.userId!=recipient || initial.endpointId!=config.url) return
   val service=FamilyService(config)
   val checked=withContext(Dispatchers.IO) {
    var session=initial
    if(session.expiresAtEpochSeconds<=System.currentTimeMillis()/1000+60) {
     val fresh=service.refresh(session.refreshToken)
     if(!store.refreshIfCurrent(session,Session(fresh.userId,config.url,fresh.accessToken,fresh.refreshToken,fresh.expiresAtEpochSeconds))) return@withContext null
     session=store.read() ?: return@withContext null
    }
    val member=service.memberships(session.token,session.userId).singleOrNull { envelope.matchesParent(it.userId,it.familyId,it.role,it.active) } ?: return@withContext null
    val permission=service.rpc("authorize_parent_checkin_display",session.token,JSONObject().put("p_delivery_id",event)
     .put("p_family_id",envelope.family).put("p_teen_id",envelope.teen).put("p_installation_id",envelope.installation).put("p_binding_id",envelope.binding))
    if(!permission.optBoolean("authorized")) return@withContext null
    session to member
   } ?: return
   val session=checked.first
   if(session.generation!=initial.generation || session.userId!=recipient) return
   val key = MessageDigest.getInstance("SHA-256").digest((config.url + "|" + recipient + "|" + event).toByteArray()).joinToString("") { "%02x".format(it) }
   com.petalquest.core.sync.FamilyPushNotifications.withCurrentDeliveryLock(expectedGeneration) {
   synchronized(receiptLock) {
    val receipts = AtomicFile(File(noBackupFilesDir, "parent_push_receipts.json"))
    val known = if (receipts.baseFile.exists() || File(receipts.baseFile.path + ".bak").exists()) JSONArray(String(receipts.readFully(), Charsets.UTF_8)) else JSONArray()
    if ((0 until known.length()).any { known.getString(it) == key }) return@synchronized
    val current = store.read() ?: return@synchronized
    if (current.userId != recipient || current.endpointId != config.url || current.generation != session.generation) return@synchronized
    if(!pushOptIn(this) || !notificationPermission(this) || ParentCheckinGate.parse(data,System.currentTimeMillis()/1000)==null) return@synchronized
    val runtime=com.petalquest.core.sync.FamilySync.get()
    if(runtime?.currentMembership()?.let { it.userId!=recipient || it.familyId!=envelope.family || it.role!="parent" || !it.active }==true) return@synchronized
    val manager = getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(CHANNEL, "Parent check-ins", NotificationManager.IMPORTANCE_DEFAULT).apply { lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE })
    val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val notification = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(com.petalquest.core.sync.R.drawable.ic_notification_lotus)
     .setContentTitle("Petal Quest").setContentText(body).setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
     .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
    manager.notify(key, 1, notification)
    val retained = JSONArray()
    for (index in 0 until known.length()) retained.put(known.getString(index))
    retained.put(key)
    val output = receipts.startWrite()
    try { output.write(retained.toString().toByteArray()); receipts.finishWrite(output) }
    catch (e: Exception) { receipts.failWrite(output); throw e }

   }

   }
}
private val receiptLock=Any()
private const val CHANNEL="parent_checkins"
