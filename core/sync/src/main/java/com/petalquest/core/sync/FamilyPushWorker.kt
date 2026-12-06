package com.petalquest.core.sync

import android.content.Context
import androidx.work.*


import java.util.concurrent.TimeUnit

/** FCM callback does no network IO; persisted work survives process death and temporary outages. */
class FamilyPushWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
 override suspend fun doWork():Result {
  val data=FamilyPushRetryPolicy.keys.mapNotNull { key->inputData.getString(key)?.let { key to it } }.toMap()
  if(runAttemptCount>=8 || FamilyPushRetryPolicy.metadata(data,System.currentTimeMillis()/1000)==null) return Result.success()
  val runtime=FamilySync.get() ?: return Result.retry()
  val session=runtime.currentSession() ?: return Result.success()

  if(!FamilyPushRetryPolicy.eligible(data,session.userId,session.generation,inputData.getString("generation") ?: "",runAttemptCount,System.currentTimeMillis()/1000) || session.endpointId!=inputData.getString("endpoint")) return Result.success()
  return when(executePushDelivery { FamilyPushNotifications.receive(applicationContext,data,session.generation) }) {
   PushDeliveryOutcome.COMPLETE -> Result.success()
   PushDeliveryOutcome.RETRY -> Result.retry()
  }
 }
 companion object {
  fun enqueue(context:Context,data:Map<String,String>) {
   val runtime=FamilySync.get() ?: return
   val session=runtime.currentSession() ?: return
   val safe=FamilyPushRetryPolicy.metadata(data,System.currentTimeMillis()/1000) ?: return
   if(safe["recipient_user_id"]!=session.userId || runtime.deliveryBlocked()) return
   val input=Data.Builder().putAll(safe).putString("generation",session.generation).putString("endpoint",session.endpointId).build()
   val builder=OneTimeWorkRequestBuilder<FamilyPushWorker>().setInputData(input).addTag("family-push")
    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())

    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS)
   if(android.os.Build.VERSION.SDK_INT>=31) builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
   val request=builder.build()
   WorkManager.getInstance(context).enqueueUniqueWork("family-push-${session.generation}-${safe["event_id"]}",ExistingWorkPolicy.KEEP,request)
  }
 }
}
