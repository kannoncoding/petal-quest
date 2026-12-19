package com.example.petalquest

import android.app.Application
import com.petalquest.core.data.LocalData
import com.petalquest.core.model.ServiceConfig
import com.petalquest.core.sync.FamilySync

class PetalApplication : Application() {
 lateinit var reminders: com.petalquest.core.reminders.FamilyReminderBridge
  private set
 internal val levelVisits = LevelVisits()
 override fun onCreate() {
  super.onCreate()
  registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
   override fun onActivityStarted(activity: android.app.Activity) = levelVisits.start()
   override fun onActivityStopped(activity: android.app.Activity) = levelVisits.stop(activity.isChangingConfigurations)
   override fun onActivityCreated(activity: android.app.Activity, state: android.os.Bundle?) {}
   override fun onActivityResumed(activity: android.app.Activity) {}
   override fun onActivityPaused(activity: android.app.Activity) {}
   override fun onActivityDestroyed(activity: android.app.Activity) {}
   override fun onActivitySaveInstanceState(activity: android.app.Activity, state: android.os.Bundle) {}
  })
  val local=LocalData.getInstance(this)
  val sync=FamilySync.install(this, ServiceConfig(BuildConfig.SERVICE_URL, BuildConfig.SERVICE_PUBLIC_KEY, BuildConfig.BUILD_TYPE), local, "teen")
  reminders=com.petalquest.core.reminders.FamilyReminderBridge.install(sync,local)
 }
}
