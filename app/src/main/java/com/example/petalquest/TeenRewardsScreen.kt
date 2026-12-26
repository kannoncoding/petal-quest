package com.example.petalquest

import com.petalquest.core.ui.PetalCard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.petalquest.core.ui.*
import com.petalquest.core.data.LocalData
import com.petalquest.core.data.Session
import com.petalquest.core.model.Membership
import com.petalquest.core.network.FamilyService
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal fun rewardLong(value:Any?):Long? = value?.toString()?.toLongOrNull()?.takeIf { it>=0 }
internal fun rewardPrice(reward:JSONObject):Long? = rewardLong(reward.opt("coinCost")) ?: rewardLong(reward.opt("coin_cost"))
internal fun rewardAvailable(reward:JSONObject):Boolean {
 val status=listOf("sourceStatus","status").firstNotNullOfOrNull { key -> reward.optString(key).takeIf { it.isNotBlank() && it!="null" } }
 return reward.optBoolean("enabled",true) && status?.equals("Available",true)==true
}

private fun JSONObject.privilegeLabel():String {
 val key=optString("key")
 return timedPrivilegeLabel(key,currentPrivilegeTitle(key,optString("title")),optInt("repeatable_minutes"))
}

/** Counts completed tasks without predicting protected daily points or granting privileges */
internal fun privilegeQuestsRemaining(data:JSONObject?,today:String,stale:Boolean,queuedIds:Set<String>,includeOptional:Boolean=false):Int? {
 if(data==null || stale) return null
 fun rows(key:String)=data.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
 val todayTasks=rows("tasks").filter { it.optString("local_date")==today }
 if(todayTasks.isEmpty()) return null
 val corrections=rows("occurrence_corrections").groupBy { it.optString("occurrence_id") }.mapValues { (_,versions)->versions.maxByOrNull { it.optString("created_at")+it.optString("id") } }
 return remainingMainQuests(todayTasks.map { task ->
  val id=task.optString("id",task.optString("occurrence_id"))
  RemainingQuest(id,task.optString("local_date"),task.opt("points_snapshot")?.toString()?.toDoubleOrNull(),corrections[id]?.optString("outcome")?.takeIf { it.isNotBlank() && it!="null" } ?: task.optString("status"))
 },today,queuedIds,includeOptional)
}

@Composable
internal fun TeenRewardsScreen(member:Membership,session:Session,service:FamilyService,localData:LocalData,token:suspend ()->String,refreshToken:Int,remaining:Int?,onFreeze:(CoinFreeze?)->Unit={}) {
 var state by remember(session.generation,member.familyId,member.actorId) { mutableStateOf<JSONObject?>(null) }
 var loading by remember(session.generation,member.familyId,member.actorId) { mutableStateOf(false) }
 var error by remember(session.generation,member.familyId,member.actorId) { mutableStateOf<String?>(null) }
 var retry by remember(session.generation,member.familyId,member.actorId) { mutableIntStateOf(0) }
 LaunchedEffect(session.generation,member.familyId,member.actorId,refreshToken,retry) {
  loading=true;error=null
  try {
   val result=service.rpc("get_teen_rewards",token(),JSONObject())
   check(result.optString("family_id")==member.familyId && result.optString("teen_id")==member.actorId)
   val bound=localData.sessionStore().read()
   check(bound!=null && bound.generation==session.generation && bound.userId==session.userId && bound.endpointId==session.endpointId)
   state=result
  } catch(cancel:CancellationException) { throw cancel } catch(_:Exception) { error="Current privileges are unavailable. Retry when connected." } finally { loading=false }
 }
 LaunchedEffect(state,loading,error) { onFreeze(if(!loading && error==null) coinFreeze(state?.optJSONObject("coin_freeze")) else null) }
 TeenRewardsContent(state,loading,error,{retry++},remaining)
}

@Composable
internal fun TeenRewardsContent(state:JSONObject?,loading:Boolean=false,error:String?=null,onRetry:()->Unit={},remaining:Int?=null) {
 var popup by remember(state) { mutableStateOf<JSONObject?>(null) }
 Text(when(remaining) {
  null -> "Today's remaining quests are unavailable. Refresh to check."
  0 -> "All main quests are submitted or complete today. Wait for Parent review."
  1 -> "Complete 1 more main quest today to work toward privileges!"
  else -> "Complete $remaining more main quests today to work toward privileges!"
 },style=MaterialTheme.typography.titleMedium)
 Text("Current privileges",style=MaterialTheme.typography.titleLarge)
 Text("Tap a privilege to learn how to obtain it.",style=MaterialTheme.typography.bodySmall)
 if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
 if(error!=null) { Text(error,color=MaterialTheme.colorScheme.error);OutlinedButton(onClick=onRetry) { Text("Retry rewards") } }
 val current=state.takeIf { error==null }
 PhoneAccessCard(current?.optJSONObject("phone_access"), !loading, loading, onRetry)
 val privileges=current?.optJSONArray("privileges")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filterNot { currentPrivilegeTitle(it.optString("key"),it.optString("title"))=="Skin Care" }.sortedBy { it.optInt("position") } }.orEmpty()
 BoxWithConstraints(Modifier.fillMaxWidth()) {
  val columns=if(LocalDensity.current.fontScale>=1.5f) 1 else if(maxWidth>=400.dp) 3 else 2
  Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
   privileges.chunked(columns).forEach { row -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
    row.forEach { item -> PetalCard(onClick={ popup=item },modifier=Modifier.weight(1f).heightIn(min=88.dp),colors=CardDefaults.cardColors(containerColor=if(item.optBoolean("active")) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
     Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) { Text(item.privilegeLabel(),style=MaterialTheme.typography.titleSmall);Text(if(item.optBoolean("active")) "Active" else "Inactive",style=MaterialTheme.typography.labelMedium) }
    } }
    repeat(columns-row.size) { Spacer(Modifier.weight(1f)) }
   } }
  }
 }
 if(current!=null) {
  val skin=JSONObject().put("key","skin-care").put("title","Skin Care").put("active",current.optBoolean("skincare_active"))
  PetalCard(onClick={ popup=skin },modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=if(skin.optBoolean("active")) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
   Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) { Text("Skin Care",style=MaterialTheme.typography.titleMedium);Text(if(skin.optBoolean("active")) "Active" else "Inactive");Text("Qualifies at 91 points or above, with Parent confirmation.",style=MaterialTheme.typography.bodySmall) }
  }
 }
 popup?.let { item -> AlertDialog(onDismissRequest={popup=null},title={Text(item.privilegeLabel())},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
  Text(if(item.optBoolean("active")) "Currently active" else "Currently inactive")
  Text(when {
   item.optString("key")=="skin-care" -> "At 91 points or above, skin care qualifies with Parent confirmation."
   item.optInt("repeatable_minutes")>0 -> "At 90 points or above, a Parent can choose this timed session as your daily privilege, even if it is already active."
   else -> "At 90 points or above, a Parent can choose to restore this privilege if it is inactive."
  })
  item.optString("last_granted_for").takeUnless { it.isBlank() || it=="null" }?.let { date ->
   Text("Last session earned for $date.",style=MaterialTheme.typography.bodySmall)
  }
  Text("Complete your quests and wait for your Parent to confirm the final points and privileges.")
 }},confirmButton={TextButton(onClick={popup=null}) { Text("Close") }}) }
}
