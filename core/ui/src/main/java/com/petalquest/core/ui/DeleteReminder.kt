package com.petalquest.core.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*

internal fun canDeleteReminder(role:String, kind:String, changePending:Boolean) = when(kind) {
    "school" -> role=="parent" || (role=="teen" && !changePending)
    "routine" -> role=="parent"
    else -> false
}

@Composable
fun DeleteReminderButton(identity:String, title:String, enabled:Boolean, request:Boolean=false,
                         label:String=if(request) "Request removal" else "Delete",
                         onConfirm:()->Unit) {
    var open by remember(identity,title,request) { mutableStateOf(false) }
    TextButton(enabled=enabled,onClick={open=true}) { Text(label) }
    if(open) AlertDialog(
        onDismissRequest={open=false},
        title={Text(if(request) "Request removal?" else "Delete reminder?")},
        text={Text(if(request) "$title\nThe reminder stays active until a Parent approves." else title)},
        confirmButton={TextButton(enabled=enabled,onClick={
            if(open && enabled) { open=false;onConfirm() }
        }) { Text("OK") }},
        dismissButton={TextButton(onClick={open=false}) { Text("Cancel") }}
    )
}
