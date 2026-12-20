package com.petalquest.core.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.petalquest.core.data.LocalData
import com.petalquest.core.data.Session
import com.petalquest.core.model.Membership
import com.petalquest.core.network.FamilyService
import com.petalquest.core.network.FamilyServiceRejected
import com.petalquest.core.sync.FamilySync
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.json.*
import java.util.UUID

/** Completion review for non-scoring school and extra reminders. */
@Composable
fun ReminderReviewScreen(member:Membership,teenId:String,session:Session,service:FamilyService,token:suspend()->String,date:String,routines:List<JSONObject>,compactTeen:Boolean=false,externalRefreshToken:Int=0) {
 val context=LocalContext.current
 val prefs=remember(session.generation,member.familyId,teenId) { context.getSharedPreferences("reminder-reviews-${session.generation}-${member.familyId}-$teenId",Context.MODE_PRIVATE) }
 val deletes=remember(session.generation) { context.getSharedPreferences("reminder-deletes-${session.generation}",Context.MODE_PRIVATE) }
 var removalNotice by remember(deletes,teenId,date) { mutableStateOf(false) }
 var queued by remember(deletes) { mutableStateOf(deletes.getString("pending",null)) }
 var routinesForDate by remember(teenId,date) { mutableStateOf<List<JSONObject>?>(null) }
 var requested by remember(teenId) { mutableStateOf(emptySet<String>()) }
 val scope=rememberCoroutineScope()
 val actionLock=remember { Mutex() }
 var refreshing by remember { mutableStateOf(false) }
 var refreshPending by remember { mutableStateOf(false) }
 val scopeKey="${session.generation}:${member.familyId}:$teenId:$date"
 val activeScope by rememberUpdatedState(scopeKey)
 val today=SimpleDateFormat("yyyy-MM-dd",Locale.US).apply {timeZone=TimeZone.getTimeZone("America/Costa_Rica")}.format(Date())
 var schoolActive by remember(scopeKey) { mutableStateOf(false) }
 var reviews by remember(scopeKey) { mutableStateOf<List<JSONObject>>(emptyList()) }
 var schools by remember(scopeKey) { mutableStateOf<List<JSONObject>>(emptyList()) }
 var busy by remember(scopeKey) { mutableStateOf(false) }
 var stale by remember(scopeKey) { mutableStateOf(true) }
 var message by remember(scopeKey) { mutableStateOf("") }
 var pending by remember(prefs) { mutableStateOf(prefs.getString("pending",null)) }
 var decision by remember(scopeKey) { mutableStateOf<JSONObject?>(null) }
 var note by remember(scopeKey) { mutableStateOf("") }
 fun rows(data:JSONObject,key:String)=data.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
 suspend fun guard() {
  check(activeScope==scopeKey) { "Reminder selection changed. Refresh before continuing." }
  check(LocalData.getInstance(context).sessionStore().read()?.generation==session.generation) { "Family account changed. Reconnect before continuing." }
  check(service.memberships(token(),session.userId).any { it.active && it.userId==member.userId && it.familyId==member.familyId && it.actorId==member.actorId && it.role==member.role }) { "Family access changed. Refresh your connection." }
 }
 suspend fun load() {
  guard()
  val result=service.rpc("list_reminder_reviews",token(),JSONObject().put("p_family_id",member.familyId).put("p_teen_id",teenId).put("p_from",date).put("p_to",date))
  val school=service.rpc("list_school_items",token(),JSONObject().put("p_family_id",member.familyId).put("p_teen_id",teenId))
  guard()
  check(listOf(result,school).all { it.optString("family_id")==member.familyId && it.optString("teen_id")==teenId }) { "Family selection changed." }
  // Release rejected removals only after fetching the current records
  val rejected=withContext(Dispatchers.IO) {
   synchronized(deletes) {
    if(deletes.getBoolean("blocked",false)) {
     val saved=deletes.getString("pending",null)?.let { JSONObject(it) }
     saved!=null && saved.optString("p_family_id")==member.familyId &&
      saved.optString("p_teen_id")==teenId && deletes.edit().remove("pending").remove("blocked").commit()
    } else false
   }
  }
  if(rejected) removalNotice=true
  queued=deletes.getString("pending",null)
  routinesForDate=if(result.has("routines")) rows(result,"routines") else null
  requested=rows(school,"changes").filter { it.optString("status")=="pending" }.map { it.getString("item_id") }.toSet()
  FamilySync.get()?.acceptSchoolSnapshot(member,school)
  schoolActive=school.optBoolean("school_active");reviews=rows(result,"reviews");schools=rows(school,"items").filter { !it.optBoolean("removed") };stale=false
 }
 fun run(syncAfter:Boolean=false,refreshOnly:Boolean=false,block:suspend()->Unit) { if(busy || refreshOnly && refreshing)return;if(refreshOnly)refreshing=true else busy=true;scope.launch { try { actionLock.withLock { block();message="" } } catch(e:CancellationException){throw e} catch(e:Exception){stale=true;message=e.message ?: "Could not confirm. Refresh or retry."} finally {if(refreshOnly)refreshing=false else busy=false;if(syncAfter)FamilySync.get()?.kick()} } }
 suspend fun send(args:JSONObject) {
  guard()
  check(args.getString("p_family_id")==member.familyId && args.getString("p_teen_id")==teenId)
  val saved=args.toString()
  check(prefs.getString("pending",null).let { it==null || it==saved }) { "Resolve the saved request first." }
  withContext(Dispatchers.IO){check(prefs.edit().putString("pending",saved).commit())};pending=saved
  try {
   val answer=service.rpc("reminder_review_action",token(),args)
   guard();check(answer.optString("request_id")==args.getString("p_request_id"))
   withContext(Dispatchers.IO){check(prefs.edit().remove("pending").remove("blocked").commit())};pending=null;load()
  } catch(e:FamilyServiceRejected) { if(e.statusCode in 400..499 && e.statusCode !in setOf(401,408,429))prefs.edit().putBoolean("blocked",true).commit();throw e }
 }
 LaunchedEffect(scopeKey,externalRefreshToken) { if(teenId.isNotBlank())refreshPending=true }
 LaunchedEffect(scopeKey) { FamilySync.get()?.refreshes?.collect { refreshPending=true } }
 FamilyForegroundRefresh(onBackground={stale=true},onReturn={refreshPending=true},manageSyncLifecycle=false)
 LaunchedEffect(refreshPending,busy,refreshing) {
  if(refreshPending && !busy && !refreshing && teenId.isNotBlank()) { refreshPending=false;run(refreshOnly=true) {load()} }
 }
 if(!compactTeen) Text("Reminder completion",style=MaterialTheme.typography.titleMedium)
 if(!compactTeen && member.role!="parent") Text("School and extra reminders earn no XP or coins. Completed reminders await Parent review.",style=MaterialTheme.typography.bodyMedium)
 Box(Modifier.fillMaxWidth().height(4.dp)) { if(busy || refreshing)LinearProgressIndicator(Modifier.fillMaxWidth()) }
 if(message.isNotBlank())Text(message)
 if(!compactTeen) TextButton(enabled=!busy && !refreshing,onClick={run(refreshOnly=true) {load()}}){Text("Refresh reminder completion")}
 if(pending!=null)PetalSectionCard {
  Text("A saved reminder decision needs confirmation.")
  TextButton(enabled=!busy,onClick={run(syncAfter=true) {send(JSONObject(pending!!))}}){Text("Retry saved decision")}
  if(prefs.getBoolean("blocked",false))TextButton(enabled=!busy,onClick={prefs.edit().remove("pending").remove("blocked").apply();pending=null}){Text("Dismiss rejected request")}
 }
 if(removalNotice) PetalSectionCard {
  Text("Removal was not confirmed. The list is up to date. Select the reminder again if it still appears.")
  TextButton(onClick={removalNotice=false}) { Text("Dismiss") }
 }
 if(queued!=null) PetalSectionCard {
  if(deletes.getBoolean("blocked",false)) {
   Text("Removal was rejected. Refresh and check the reminder.")
   TextButton(onClick={deletes.edit().clear().apply();queued=null;refreshPending=true}) { Text("Dismiss rejected request") }
  } else {
   Text("Removal saved. Waiting for the server to confirm.")
   TextButton(enabled=!busy,onClick={run(syncAfter=true) { checkNotNull(FamilySync.get()).sendPendingRemoval(session);load() }}) { Text("Retry removal") }
  }
 }
 val items=schools.map { JSONObject(it.toString()).put("kind","school").put("item_id",it.getString("id")).put("local_date",date) }+(routinesForDate ?: routines).filter {it.optString("local_date")==date}.map { JSONObject(it.toString()).put("kind","routine").put("item_id",it.getString("id")) }
 val combined=(items+reviews.filter { review -> review.optString("kind")=="routine" && items.none { it.optString("kind")==review.optString("kind") && it.optString("item_id")==review.optString("item_id") } }).filterNot { item ->
  val removal=queued?.let { JSONObject(it) }
  member.role=="parent" && removal!=null && !deletes.getBoolean("blocked",false) &&
   removal.optString("p_family_id")==member.familyId && removal.optString("p_teen_id")==teenId &&
   removal.optString("p_item_id")==item.optString("item_id") &&
   (item.optString("kind")=="school" || removal.optString("p_local_date")==date)
 }
 if(combined.isEmpty() && !stale)Text("No school or extra reminders for this day.")
 combined.forEach { item ->
  val review=reviews.firstOrNull {it.optString("kind")==item.optString("kind") && it.optString("item_id")==item.optString("item_id") && it.optString("local_date")==date}
  val status=review?.optString("status") ?: if(item.optString("kind")=="school" && item.optBoolean("completed")) "completed" else "pending"
  val tone=if(status=="excused")PetalStatusTone.Success else petalStatusTone(status)
  val enabled=!busy && !stale && pending==null && queued==null
  fun choose(action:String) { note="";decision=JSONObject().put("p_family_id",member.familyId).put("p_teen_id",teenId).put("p_kind",item.getString("kind")).put("p_item_id",item.getString("item_id")).put("p_local_date",date).put("p_expected_version",review?.optInt("version") ?: 0).put("p_action",action).put("p_request_id",UUID.randomUUID().toString()) }
  PetalSectionCard {
   Text(item.optString("title","Reminder"),style=MaterialTheme.typography.titleSmall)
   Text("${if(item.optString("kind")=="school") "At school" else "Extra reminder"} · $date",style=MaterialTheme.typography.bodySmall)
   PetalStatusBadge(status.replaceFirstChar {it.uppercase()},tone)
   review?.optString("note")?.takeIf {it.isNotBlank()}?.let {Text(it,color=petalStatusColor(petalStatusTone(status)))}
   val kind=item.getString("kind")
   val id=item.getString("item_id")
   if(canDeleteReminder(member.role,kind,id in requested)) {
    val title=item.getString("title")+if(kind=="routine") " · $date (this day only)" else ""
    DeleteReminderButton("$scopeKey:$kind:$id",title,enabled,member.role=="teen") {
     val args=JSONObject().put("p_family_id",member.familyId).put("p_teen_id",teenId)
      .put("p_item_id",id).put("p_request_id",UUID.randomUUID().toString())
     if(kind=="school") args.put("p_action","remove").put("p_title",JSONObject.NULL)
      .put("p_expected_version",item.getInt("version")).put("p_change_id",JSONObject.NULL)
     else args.put("p_action","delete").put("p_kind","routine").put("p_local_date",date)
      .put("p_expected_version",review?.getInt("version") ?: 0).put("p_note",JSONObject.NULL)
     run(syncAfter=true) {
      guard()
      val saved=args.toString()
      withContext(Dispatchers.IO) { synchronized(deletes) {
       check(!deletes.contains("pending") && deletes.edit().putString("pending",saved).commit())
      } }
      removalNotice=false
      queued=saved
      checkNotNull(FamilySync.get()).sendPendingRemoval(session)
      load()
     }
    }
   }
   if(member.role=="teen" && status in listOf("pending","returned"))Button(enabled=enabled && date==today && (item.optString("kind")!="school" || schoolActive),onClick={choose("submit")}){Text("Submit completed reminder")}
   if(member.role=="parent" && status=="submitted")Column {
    listOf("approved" to "Approve","returned" to "Return","excused" to "Excuse","rejected" to "Reject").forEach {(action,label)->TextButton(enabled=enabled,onClick={choose(action)}){Text(label)}}
   }
  }
 }
 decision?.let { args -> AlertDialog(onDismissRequest={decision=null},title={Text(if(args.optString("p_action")=="submit")"Confirm completion" else "Confirm reminder decision")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
  Text("${args.optString("p_action").replaceFirstChar {it.uppercase()}} · $date. This does not change XP or coins.")
  OutlinedTextField(note,{note=it.take(1000)},label={Text(if(member.role=="parent")"Review note" else "Completion note (optional)")})
 }},confirmButton={TextButton(enabled=!busy && !stale && pending==null && (member.role!="parent" || note.isNotBlank()),onClick={decision=null;run(syncAfter=true) {check(args.optString("p_local_date")==date);send(JSONObject(args.toString()).put("p_note",note.trim().takeIf {it.isNotBlank()} ?: JSONObject.NULL))}}){Text("Confirm")}},dismissButton={TextButton(onClick={decision=null}){Text("Cancel")}}) }
}
