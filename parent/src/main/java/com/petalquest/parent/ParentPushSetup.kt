package com.petalquest.parent

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.firebase.messaging.FirebaseMessaging
import com.petalquest.core.data.LocalData
import com.petalquest.core.data.Session
import com.petalquest.core.model.ServiceConfig
import com.petalquest.core.network.FamilyService
import com.petalquest.core.ui.PetalSectionCard
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal fun parentConfig() = ServiceConfig(BuildConfig.SERVICE_URL, BuildConfig.SERVICE_PUBLIC_KEY, BuildConfig.BUILD_TYPE)
internal fun pushOptIn(context: Context) = File(context.noBackupFilesDir, "parent_push_enabled").isFile
internal fun notificationPermission(context: Context) = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/** Tokens remain in RAM; the service owns token persistence. SessionStore protects account switches. */
internal suspend fun registerParentPush(context: Context, suppliedToken: String? = null, forceFamilyRegistration: Boolean = true): Boolean = withContext(Dispatchers.IO) {
 val config = parentConfig()
 check(config.available && pushOptIn(context) && notificationPermission(context))
 val data = LocalData.getInstance(context)
 val initial = data.sessionStore().read() ?: error("Sign in to enable parent notifications.")
 check(initial.endpointId == config.url)
 val service = FamilyService(config)
 var session = initial
 if (session.expiresAtEpochSeconds <= System.currentTimeMillis()/1000 + 60) {
  val fresh = service.refresh(session.refreshToken)
  val replacement = Session(fresh.userId, config.url, fresh.accessToken, fresh.refreshToken, fresh.expiresAtEpochSeconds)
  check(data.sessionStore().refreshIfCurrent(session, replacement))
  session = data.sessionStore().read() ?: error("Sign in again.")
 }
 val memberships = service.memberships(session.token, session.userId).filter { it.active && it.role == "parent" && it.userId == session.userId }
 check(memberships.size == 1) { "An active parent family membership is required." }
 val token = suppliedToken ?: suspendCancellableCoroutine<String> { continuation ->
  FirebaseMessaging.getInstance().token.addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
   .addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
 }
 val active = data.sessionStore().read()
 check(active != null && active.userId == session.userId && active.endpointId == session.endpointId && active.generation == session.generation)
 val runtime=com.petalquest.core.sync.FamilySync.get() ?: error("Family notifications are unavailable.")
 val registration=runtime.registration
 registration.registerToken(token,force=forceFamilyRegistration,expectedGeneration=session.generation,expectedFamilyId=memberships.single().familyId)
 val confirmed=data.sessionStore().read()
 check(confirmed!=null && confirmed.userId==session.userId && confirmed.endpointId==session.endpointId && confirmed.generation==session.generation)
 check(runtime.currentMembership()?.familyId==memberships.single().familyId)
 // Family task/review enrollment must not depend on the separate health transport.
 val healthConnected=try {
  service.rpc("register_device", confirmed.token, JSONObject().put("p_family_id", memberships.single().familyId).put("p_push_token", token))
  true
 } catch(e:CancellationException) { throw e } catch(_:Exception) { false }
 val current=data.sessionStore().read()
 check(current!=null && current.userId==session.userId && current.endpointId==session.endpointId && current.generation==session.generation)
 check(runtime.currentMembership()?.familyId==memberships.single().familyId)
 context.getSharedPreferences("parent-notification-status",Context.MODE_PRIVATE).edit()
  .putBoolean("healthFailed:${session.generation}:${memberships.single().familyId}",!healthConnected).commit()
 healthConnected
}

@Composable
fun ParentPushSetup(modifier: Modifier = Modifier, compact: Boolean = false, hideConfirmed: Boolean = false) {
 val context=LocalContext.current
 val runtime=com.petalquest.core.sync.FamilySync.get()
 val generation=runtime?.currentSession()?.generation
 val family=runtime?.currentMembership()?.familyId
 val statusPrefs=remember(context) { context.getSharedPreferences("parent-notification-status",Context.MODE_PRIVATE) }
 var healthFailed by remember(generation,family) { mutableStateOf(statusPrefs.getBoolean("healthFailed:$generation:$family",false)) }
 DisposableEffect(statusPrefs,generation,family) {
  val key="healthFailed:$generation:$family"
  val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs,changed ->
   if(changed==key) healthFailed=prefs.getBoolean(key,false)
  }
  statusPrefs.registerOnSharedPreferenceChangeListener(listener)
  onDispose { statusPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
 }
 Column(modifier=modifier,verticalArrangement=Arrangement.spacedBy(8.dp)) {
 if(healthFailed) Text("Task/review notifications are connected. Health check-ins need retry: use notification settings.",style=MaterialTheme.typography.bodySmall)
 com.petalquest.core.ui.NotificationEnrollmentCard(compact=compact && !healthFailed,hideConfirmed=hideConfirmed && !healthFailed) { force ->
  if(force) withContext(Dispatchers.IO) { File(context.noBackupFilesDir,"parent_push_enabled").writeText("enabled") }
  check(pushOptIn(context))
  FirebaseMessaging.getInstance().isAutoInitEnabled=true
  val healthConnected=registerParentPush(context,forceFamilyRegistration=force)
  if(runtime?.currentSession()?.generation==generation && runtime?.currentMembership()?.familyId==family) healthFailed=!healthConnected
 }
 }
}
