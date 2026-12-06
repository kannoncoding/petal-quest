package com.petalquest.parent

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.petalquest.core.network.FamilyService
import com.petalquest.core.ui.PetalSectionCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

@Composable
internal fun ParentMonthStatsScreen(service: FamilyService, familyId: String, teenId: String, generation: String, token: suspend () -> String, refresh: Int, currentSession: () -> Boolean) {
 var result by remember(familyId,teenId,generation) { mutableStateOf<JSONObject?>(null) }
 var loading by remember { mutableStateOf(false) }
 var error by remember { mutableStateOf<String?>(null) }
 LaunchedEffect(familyId,teenId,generation,refresh) {
  result=null;error=null
  if(teenId.isBlank()) { error="Select a teen to view monthly statistics.";return@LaunchedEffect }
  loading=true
  try {
   val data=service.rpc("get_parent_month_stats",token(),JSONObject().put("p_family_id",familyId).put("p_teen_id",teenId))
   coroutineContext.ensureActive()
   check(currentSession() && data.optString("family_id")==familyId && data.optString("teen_id")==teenId)
   result=data
  } catch(cancel:CancellationException) { throw cancel } catch(_:Exception) { error="Monthly statistics are unavailable. Refresh to try again." } finally { loading=false }
 }
 if(loading) CircularProgressIndicator()
 error?.let { Text(it) }
 result?.let { data ->
  Text(data.optString("period_start")+" – "+data.optString("as_of_date"))
  PetalSectionCard(title="Average Today's Total Points") {
   Text(if(data.isNull("avg_score")) "No published days yet" else String.format(java.util.Locale.US,"%.1f / 100",data.optDouble("avg_score")))
   Text("Published days: "+data.optInt("published_days"))
  }
  PetalSectionCard(title="Failed attitude days") { Text(data.optInt("failed_attitude_days").toString()) }
  PetalSectionCard(title="Least completed optional duties") {
   val rows=data.optJSONArray("least_done_optional")
   if(!data.optBoolean("has_optional_data")) Text("No optional duty data this month.")
   else if(rows==null || rows.length()==0) Text("No eligible optional duties this month.")
   else for(i in 0 until minOf(3,rows.length())) { val row=rows.getJSONObject(i);Text(row.optString("title")+" · "+row.optInt("completed")+" / "+row.optInt("eligible")) }
  }
  listOf("most_requested_privileges" to "Most requested privileges","least_requested_privileges" to "Least requested privileges").forEach { (key,title) ->
   PetalSectionCard(title=title) {
    val rows=data.optJSONArray(key)
    if(!data.optBoolean("has_requests")) Text("No privilege requests this month.")
    else if(rows==null || rows.length()==0) Text("No entries available.")
    else for(i in 0 until rows.length()) { val row=rows.getJSONObject(i);Text(row.optString("title")+" · "+row.optInt("count")+" requests") }
   }
  }
 }
}
