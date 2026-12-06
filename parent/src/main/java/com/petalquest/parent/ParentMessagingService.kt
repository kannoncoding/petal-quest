package com.petalquest.parent

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.*
class ParentMessagingService : FirebaseMessagingService() {
 override fun onNewToken(token: String) {
  com.petalquest.core.sync.FamilySync.get()?.registration?.updateToken(token)
  // Rebind rotated tokens only for the explicitly opted-in, current parent session.
  CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
   try { registerParentPush(applicationContext, token) } catch (_: Exception) { /* Foreground retry; no token logging. */ }
  }
 }
 override fun onMessageReceived(message: RemoteMessage) {
  if(message.notification==null && message.data["kind"]=="family_update") {
   com.petalquest.core.sync.FamilyPushWorker.enqueue(this,message.data); return
  }
  if(message.notification==null) ParentCheckinWorker.enqueue(this,message.data)
 }
}
