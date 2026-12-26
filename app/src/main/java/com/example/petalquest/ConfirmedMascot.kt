package com.example.petalquest

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay

/** Celebration runs once for a newly observed server approval, never for local intent. */
@Composable
internal fun ConfirmedMascot(event: Int, showMotionControl: Boolean = true, modifier: Modifier = Modifier.size(96.dp)) {
 val context=LocalContext.current
 val lifecycle=(context as? ComponentActivity)?.lifecycle
 var resumed by remember { mutableStateOf(lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED)==true) }
 val preferences=remember(context) { context.getSharedPreferences("companion-motion",android.content.Context.MODE_PRIVATE) }
 var reduced by remember { mutableStateOf(preferences.getBoolean("reduced",false)) }
 DisposableEffect(preferences) { val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs,key -> if(key=="reduced") reduced=prefs.getBoolean(key,false) };preferences.registerOnSharedPreferenceChangeListener(listener);onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) } }
 var frame by remember { mutableIntStateOf(-1) }
 val frames=remember { intArrayOf(R.drawable.pq_dog_celebrate_00,R.drawable.pq_dog_celebrate_01,R.drawable.pq_dog_celebrate_02,R.drawable.pq_dog_celebrate_03,R.drawable.pq_dog_celebrate_04,R.drawable.pq_dog_celebrate_05,R.drawable.pq_dog_celebrate_06,R.drawable.pq_dog_celebrate_07) }
 DisposableEffect(lifecycle) {
  val observer=LifecycleEventObserver { _, change -> resumed=change==Lifecycle.Event.ON_RESUME; if(!resumed) frame=-1 }
  lifecycle?.addObserver(observer)
  onDispose { lifecycle?.removeObserver(observer) }
 }
 LaunchedEffect(event) {
  frame=-1
  if(event>0 && resumed && !reduced && Settings.Global.getFloat(context.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f)>0f) {
   for(i in frames.indices) {
    if(!resumed || reduced || Settings.Global.getFloat(context.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f)<=0f) break
    frame=i;delay(com.petalquest.core.ui.PetalMotion.CompanionFrame)
   }
   frame=-1
  }
 }
 Image(ImageBitmap.imageResource(if(frame in frames.indices) frames[frame] else R.drawable.pq_dog_static),"Petal Quest companion",modifier,filterQuality=FilterQuality.None)
 if(showMotionControl) CompanionMotionSettings()
}

@Composable
internal fun CompanionMotionSettings() {
 val context=LocalContext.current
 val preferences=remember(context) { context.getSharedPreferences("companion-motion",android.content.Context.MODE_PRIVATE) }
 var reduced by remember { mutableStateOf(preferences.getBoolean("reduced",false)) }
 Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { Switch(reduced,{reduced=it;preferences.edit().putBoolean("reduced",it).apply()});Text("Reduced motion") }
}
