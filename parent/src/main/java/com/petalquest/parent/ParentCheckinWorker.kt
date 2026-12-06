package com.petalquest.parent

import android.content.Context
import androidx.work.*
import com.petalquest.core.sync.executePushDelivery
import com.petalquest.core.sync.PushDeliveryOutcome
import java.util.concurrent.TimeUnit

class ParentCheckinWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
 override suspend fun doWork():Result {
  val data=keys.mapNotNull { key->inputData.getString(key)?.let { key to it } }.toMap()+("checkin_text" to ParentCheckinGate.TEXT)
  if(runAttemptCount>=8 || ParentCheckinGate.parse(data,System.currentTimeMillis()/1000)==null) return Result.success()
  val generation=inputData.getString("generation") ?: return Result.success()
  return when(executePushDelivery { applicationContext.deliverParentCheckin(data,generation) }) {
   PushDeliveryOutcome.COMPLETE -> Result.success()
   PushDeliveryOutcome.RETRY -> Result.retry()
  }
 }
 companion object {
  private val keys=setOf("kind","recipient_user_id","event_id","family_id","teen_id","installation_id","binding_id","local_date","expires_at_epoch")
  fun enqueue(context:Context,data:Map<String,String>) {
   if(!pushOptIn(context) || !notificationPermission(context)) return
   val envelope=ParentCheckinGate.parse(data,System.currentTimeMillis()/1000) ?: return
   val session=com.petalquest.core.data.LocalData.getInstance(context).sessionStore().read() ?: return
   if(session.userId!=envelope.recipient || session.endpointId!=parentConfig().url) return
   val input=Data.Builder().putAll(data.filterKeys { it in keys }).putString("generation",session.generation).build()
   val builder=OneTimeWorkRequestBuilder<ParentCheckinWorker>().setInputData(input).addTag("parent-checkin-push")
    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())

    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS)
   if(android.os.Build.VERSION.SDK_INT>=31) builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
   val request=builder.build()
   WorkManager.getInstance(context).enqueueUniqueWork("parent-checkin-${session.generation}-${envelope.event}",ExistingWorkPolicy.KEEP,request)
  }
 }
}
