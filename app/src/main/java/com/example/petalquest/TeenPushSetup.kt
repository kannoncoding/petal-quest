package com.example.petalquest

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.google.firebase.messaging.FirebaseMessaging
import com.petalquest.core.sync.FamilySync
import com.petalquest.core.ui.NotificationEnrollmentCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Composable
fun TeenPushSetup(compact: Boolean = false, showStatus: Boolean = true) {
 val context=LocalContext.current
 NotificationEnrollmentCard(compact=compact,showStatus=showStatus) { force ->
  val runtime=FamilySync.get() ?: error("Family notifications unavailable")
  val session=runtime.currentSession() ?: error("Sign in to enable notifications")
  val family=runtime.currentMembership()?.familyId ?: error("Refresh family access")
  if(force) withContext(Dispatchers.IO) { File(context.noBackupFilesDir,"family_push_enabled").writeText("enabled") }
  check(runtime.registration.optedIn())
  FirebaseMessaging.getInstance().isAutoInitEnabled=true
  val token=suspendCancellableCoroutine<String> { continuation ->
   FirebaseMessaging.getInstance().token.addOnSuccessListener { if(continuation.isActive) continuation.resume(it) }
    .addOnFailureListener { if(continuation.isActive) continuation.resumeWithException(it) }
  }
  runtime.registration.registerToken(token,force=force,expectedGeneration=session.generation,expectedFamilyId=family)
  runtime.kick()
 }
}
