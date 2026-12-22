package com.petalquest.core.ui

import android.app.Activity
import android.content.Context
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

private fun Context.capturePreferences() =
    applicationContext.getSharedPreferences("screen_capture", Context.MODE_PRIVATE)

fun applyScreenCapture(window:Window, preview:Boolean=false) {
    val enabled=preview || window.context.capturePreferences().getBoolean("allowed",false)
    if(enabled) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
}

@Composable fun ScreenCaptureSettings() {
    val view=LocalView.current
    val activity=generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }
        .filterIsInstance<Activity>().firstOrNull() ?: return
    val prefs=remember(activity) { activity.capturePreferences() }
    var allowed by remember(prefs) { mutableStateOf(prefs.getBoolean("allowed",false)) }
    var confirming by remember { mutableStateOf(false) }
    fun setAllowed(value:Boolean) {
        prefs.edit().putBoolean("allowed",value).apply()
        allowed=value
        applyScreenCapture(activity.window)
        confirming=false
    }
    PetalSectionCard(title="Privacy") {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Allow screenshots and recording",Modifier.weight(1f))
            Switch(checked=allowed,onCheckedChange={ if(it) confirming=true else setAllowed(false) },
                modifier=Modifier.semantics { contentDescription="Allow screenshots and recording" })
        }
    }
    if(confirming) AlertDialog(onDismissRequest={confirming=false},
        title={Text("Allow screen capture?")},
        text={Text("Screenshots and recordings can include private information, including cycle dates. This applies only to this app on this device.")},
        confirmButton={TextButton(onClick={setAllowed(true)}) { Text("Allow") }},
        dismissButton={TextButton(onClick={confirming=false}) { Text("Cancel") }})
}
