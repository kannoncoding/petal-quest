package com.petalquest.core.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.petalquest.core.sync.FamilyDeviceRegistration
import com.petalquest.core.sync.FamilySync
import kotlinx.coroutines.*

/** Host supplies Firebase enrollment; permission/first opt-in always follow an explicit tap. */
@Composable
fun NotificationEnrollmentCard(compact: Boolean, modifier: Modifier = Modifier, hideConfirmed: Boolean = false, showStatus: Boolean = true,
    enroll: suspend (force: Boolean) -> Unit) {
    val context=LocalContext.current
    val runtime=FamilySync.get() ?: return
    val registration=runtime.registration
    val revision by registration.updates.collectAsState()
    val session=runtime.currentSession()
    val membership=runtime.currentMembership()
    val scope=rememberCoroutineScope()
    var status by remember(session?.generation,membership) { mutableStateOf(FamilyDeviceRegistration.Status.NEEDS_CONFIRMATION) }
    var busy by remember(session?.generation,membership) { mutableStateOf(false) }
    var error by remember(session?.generation,membership) { mutableStateOf<String?>(null) }
    var permissionAsked by remember { mutableStateOf(false) }
    suspend fun refreshStatus() { status=withContext(Dispatchers.IO) { registration.status() } }
    fun connect(force: Boolean) {
        if(busy) return
        val generation=session?.generation ?: return
        busy=true;error=null
        scope.launch {
            try {
                enroll(force)
                check(runtime.currentSession()?.generation==generation) { "Family account changed." }
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { if(runtime.currentSession()?.generation==generation) error="Could not confirm notifications. Refresh family access and retry when online." }
            finally { refreshStatus();busy=false }
        }
    }
    val settings=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        scope.launch { refreshStatus();if(registration.optedIn() && status!=FamilyDeviceRegistration.Status.BLOCKED && status!=FamilyDeviceRegistration.Status.CONFIRMED) connect(false) }
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if(allowed) connect(true) else { error="Notifications are blocked. Enable them in this app's phone settings.";scope.launch { refreshStatus() } }
    }
    LaunchedEffect(revision,session?.generation,membership) {
        refreshStatus()
        if(registration.optedIn() && status!=FamilyDeviceRegistration.Status.BLOCKED && status!=FamilyDeviceRegistration.Status.CONFIRMED) connect(false)
    }
    DisposableEffect(context,session?.generation,membership) {
        val lifecycle=(context as? ComponentActivity)?.lifecycle
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_RESUME) scope.launch {
                refreshStatus()
                if(registration.optedIn() && status!=FamilyDeviceRegistration.Status.BLOCKED && status!=FamilyDeviceRegistration.Status.CONFIRMED) connect(false)
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    if(compact && status==FamilyDeviceRegistration.Status.CONFIRMED) {
        if(!hideConfirmed && showStatus) Text("Notifications enabled for this family",style=MaterialTheme.typography.bodySmall,modifier=modifier)
        return
    }
    PetalSectionCard(title="Family notifications",modifier=modifier) {
        Text(when(status) {
            FamilyDeviceRegistration.Status.CONFIRMED -> "Notifications confirmed for this family on this phone."
            FamilyDeviceRegistration.Status.BLOCKED -> "Notifications are blocked in this app's phone settings."
            else -> "Enable notifications for this family on this phone to receive task and review updates."
        },style=MaterialTheme.typography.bodySmall)
        error?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
        Button(enabled=!busy && session!=null && membership!=null,onClick={
            val denied=Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
            if(denied && !permissionAsked) { permissionAsked=true;permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
            else if(status==FamilyDeviceRegistration.Status.BLOCKED || denied) {
                settings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:${context.packageName}")))
            } else connect(true)
        }) { Text(if(busy) "Connecting…" else if(status==FamilyDeviceRegistration.Status.BLOCKED) "Open notification settings" else if(status==FamilyDeviceRegistration.Status.CONFIRMED) "Retry notification connection" else "Enable notifications") }
    }
}
