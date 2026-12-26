package com.petalquest.parent

import com.petalquest.core.ui.petalAmbient
import com.petalquest.core.ui.petalArrival
import com.petalquest.core.ui.petalPress
import androidx.compose.ui.draw.clip

import com.petalquest.core.ui.PetalCard
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.petalquest.core.ui.*
import com.petalquest.core.ui.R as UiR
import com.petalquest.core.data.*
import com.petalquest.core.model.Membership
import com.petalquest.core.network.FamilyService
import com.petalquest.core.network.FamilyServiceRejected
import com.petalquest.core.ui.FamilyForegroundRefresh
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.json.*
import java.util.Calendar
import java.util.TimeZone
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
private fun JSONObject.rows(key: String): List<JSONObject> = optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: emptyList()
private fun JSONObject.words(key: String, fallback: String = "—") = optString(key).takeUnless { it.isBlank() || it=="null" } ?: fallback
internal fun publicationIssue(data: JSONObject, date: String): String? {
 val day=data.rows("day_summaries").firstOrNull { it.words("local_date")==date }
 val tasks=data.rows("tasks").filter { it.words("local_date")==date }.distinctBy { it.words("id") }
 val corrected=data.rows("occurrence_corrections").map { it.words("occurrence_id") }.toSet()
 return when {
  day==null || date>data.words("server_local_date",ParentDate.today().toString()) -> "Choose a saved day on or before today."
  day.words("status")!="pending" || data.rows("tracker_history").any { it.words("local_date")==date } ->
   "This day already has a result. Open History to see it."
  tasks.any { it.words("status") in setOf("pending","submitted","pending_review") && it.words("submission_id","").isNotBlank() && it.words("id") !in corrected } ->
   "Review the pending submissions before finalizing."
  tasks.sumOf { it.optInt("points_snapshot",0) }!=100 ->
   "The saved duty schedule for this day is incomplete. Its result cannot be finalized."
  day.optJSONObject("preview")==null -> "Refresh to load the score preview."
  else -> null
 }
}
internal fun publicationTasksetMatches(data: JSONObject, date: String, certified: JSONArray?): Boolean {
 if(certified==null) return false
 val fields=listOf("id","definition_id","rule_version_id","points_snapshot","title_snapshot")
 fun snapshot(row: JSONObject)=fields.map { field -> row.optString(field,"") }
 val actual=data.rows("tasks").filter { it.words("local_date")==date }
  .distinctBy { it.words("id") }.sortedBy { it.words("id") }.map(::snapshot)
 return actual==(0 until certified.length()).map { snapshot(certified.getJSONObject(it)) }
}
private data class ParentAction(val title: String, val rpc: String, val args: JSONObject, val warning: String? = null) {
 val identity get() = rpc + ":" + args.toString()
 fun savedRow() = JSONObject().put("title",title).put("rpc",rpc).put("args",args).put("warning",warning ?: JSONObject.NULL)
}
@Composable
fun ParentDashboard(member: Membership, session: Session, service: FamilyService, localData: LocalData, token: suspend () -> String,
 accountContent: @Composable () -> Unit) {
 val scope=rememberCoroutineScope()
 val context=LocalContext.current
 val repository=remember(session.generation) { localData.family(session.userId,session.endpointId) }
 // Scoped preferences keep unresolved action identities across process restarts without credentials.
 val receipts=remember(session.generation) { context.getSharedPreferences("parent-actions-"+session.generation,0) }
 var dashboard by remember { mutableStateOf(JSONObject()) }
 var monthHistoryRefresh by remember { mutableIntStateOf(0) }
 var teen by remember { mutableStateOf("") }
 var familyToday by remember { mutableStateOf(ParentDate.today().toString()) }
 var date by remember { mutableStateOf(familyToday) }
 var period by remember { mutableStateOf("Day") }
 var section by remember { mutableStateOf("Overview") }
 var dutyTab by remember { mutableStateOf("Daily duties") }
 var busy by remember { mutableStateOf(false) }
 var stale by remember { mutableStateOf(true) }
 var resumeRefreshPending by remember { mutableStateOf(false) }
 var message by remember { mutableStateOf("") }
 var selectedReviewId by remember { mutableStateOf<String?>(null) }
 var taskDecisionNote by remember { mutableStateOf("") }
 var decisionError by remember { mutableStateOf<String?>(null) }

 LaunchedEffect(section) { if(section=="Overview") { date=ParentDate.today().toString();period="Day" };if(section in listOf("Review","History","Adjust")) period="Day" }
 var cashAmount by remember { mutableStateOf("") }
 var cashRequest by remember { mutableStateOf<JSONObject?>(null) }
 var cashReason by remember { mutableStateOf("") }
 var confirmation by remember { mutableStateOf<List<ParentAction>?>(null) }
 var unresolved by remember { mutableStateOf<List<ParentAction>>(emptyList()) }
 var blockedActions by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
 var discardRejected by remember(session.generation) { mutableStateOf<Pair<ParentAction,String>?>(null) }
 fun savedActions(): List<ParentAction> {
  val saved=JSONArray(receipts.getString("unresolved-actions","[]"))
  return (0 until saved.length()).map { index ->
   val row=saved.getJSONObject(index)
   ParentAction(row.getString("title"),row.getString("rpc"),row.getJSONObject("args"),row.words("warning","").takeIf { it.isNotBlank() })
  }
 }
 fun updateSavedActions() {
  unresolved=savedActions()
  blockedActions=com.petalquest.core.sync.FamilySync.get()?.parentBlockedActions(session.generation).orEmpty()
 }
 fun rejectedId(action: ParentAction): String? = receipts.getString(action.identity,null)?.takeIf {
  com.petalquest.core.sync.isRejectedParentActionStatus(blockedActions["blocked:$it"] ?: 0)
 }
 val waitingForConfirmation=unresolved.filter { rejectedId(it)==null }
 fun checkFamilyDate() {
  val next=ParentDate.today().toString()
  if(next!=familyToday) {
   val previous=familyToday;familyToday=next
   if(section=="Overview" || date==previous) { date=next;selectedReviewId=null;taskDecisionNote="" }
   stale=true;resumeRefreshPending=true
  }
 }
 LaunchedEffect(session.generation) { while(true) { checkFamilyDate();delay(30_000L) } }

 LaunchedEffect(session.generation,member) {
  val activity=context as? MainActivity
  val intent=activity?.intent
  if(intent?.data?.scheme !in setOf("petalquest","petalquest-reminder")) return@LaunchedEffect
  val currentAccess=withContext(Dispatchers.IO) { runCatching {
   service.memberships(token(),session.userId).any { it.active && it.userId==member.userId && it.familyId==member.familyId && it.actorId==member.actorId && it.role=="parent" } && localData.sessionStore().read()?.generation==session.generation
  }.getOrDefault(false) }
  if(!currentAccess) return@LaunchedEffect
  val bridge=(activity?.application as? PetalApplication)?.reminders
  val reminderAllowed=withContext(Dispatchers.IO) { bridge?.ownershipFor(member)?.let { bridge.runtime.isCurrentOwnership(it,intent?.getStringExtra("reminder_owner")) }==true }
  val familyAllowed=intent?.getStringExtra("family_session")==session.generation && intent.getStringExtra("family_id")==member.familyId
  val target=if(reminderAllowed) intent?.getStringExtra("reminder_date") else if(familyAllowed) intent?.getStringExtra("family_date") else null
  if(target!=null && runCatching { ParentDate.parse(target) }.isSuccess) { date=target;period="Day" }
  if(familyAllowed) {
   intent?.getStringExtra("family_teen")?.let { if(runCatching { java.util.UUID.fromString(it) }.isSuccess) teen=it }
   section=when(intent?.getStringExtra("family_destination")) { "results"->"History";"school"->"School";"rewards"->"Rewards";"routines"->"Edit";"today"->"Overview";else->"Review" }
  }
 }
 LaunchedEffect(session.generation) { com.petalquest.core.sync.FamilySync.get()?.refreshes?.collect { stale=true;resumeRefreshPending=true } }
 LaunchedEffect(session.generation) { updateSavedActions() }
 val cacheKey="parent:"+member.familyId+":"+teen+":"+date+":"+period
 suspend fun reload() {
  stale=true
  withContext(Dispatchers.IO) {
   updateSavedActions()
  }
  val selected=ParentDate.parse(date)
  val from=when(period) { "Week" -> selected.minusDays((selected.sundayDay).toLong()); "Month" -> selected.withDayOfMonth(1); else -> selected }
  val to=when(period) { "Week" -> from.plusDays(6); "Month" -> from.plusMonths(1).minusDays(1); else -> from }
  val result=service.rpc("get_parent_dashboard",token(),JSONObject().put("p_family_id",member.familyId).put("p_teen_id",teen.takeIf { it.isNotBlank() } ?: JSONObject.NULL).put("p_from",from.toString()).put("p_to",to.toString()))
  check(result.optString("family_id")==member.familyId) { "Family selection changed. Refresh family access." }
  withContext(Dispatchers.IO) { repository.cacheRemoteSnapshot(FamilyRepository.CacheKind.REVIEWS,cacheKey,result.toString()) }
  dashboard=result; stale=false;monthHistoryRefresh++
  com.petalquest.core.sync.FamilySync.get()?.acceptRoutineSnapshot(member,JSONObject(result.toString()).put("_reminder_from",from.toString()).put("_reminder_to",to.toString()))
 }
 fun refresh() { if(busy) return; busy=true; scope.launch { try { reload();message="Updated from family service." } catch(e: CancellationException) { throw e } catch(e: Exception) { stale=true;message="Could not refresh. Saved information is read only. Try again when connected." } finally { busy=false } } }
 FamilyForegroundRefresh(onBackground={stale=true},onReturn={checkFamilyDate();stale=true;resumeRefreshPending=true})
 LaunchedEffect(resumeRefreshPending,busy) {
  if(resumeRefreshPending && !busy) { resumeRefreshPending=false;refresh() }
 }
 LaunchedEffect(cacheKey) {
  stale=true;dashboard=JSONObject();cashAmount="";cashRequest=null;cashReason="";confirmation=null;selectedReviewId=null;taskDecisionNote="";busy=true
  try {
   withContext(Dispatchers.IO) { repository.cached(FamilyRepository.CacheKind.REVIEWS,cacheKey)?.canonicalPayload }?.let { dashboard=JSONObject(it) }
   reload()
  } catch(e: CancellationException) { throw e } catch(e: Exception) { stale=true;message="Could not refresh. Saved information is read only. Check the date and connection." } finally { busy=false }
 }
 fun propose(title: String,rpc: String,args: JSONObject) { confirmation=listOf(ParentAction(title,rpc,args)) }
 fun parentLabel(user: String): String { val parents=dashboard.rows("memberships").filter { it.words("role")=="parent" };val index=parents.indexOfFirst { it.words("user_id")==user };return if(user==session.userId) "You" else if(index>=0) "Parent ${index+1}" else "Parent" }
 fun versionLabel(id: String): String { val row=dashboard.rows("rule_versions").firstOrNull { it.words("id")==id };return row?.let { "Rule effective "+formatParentTimestamp(it.words("effective_from",it.words("created_at","original schedule"))) } ?: "Original saved rule" }
 val selectedTeen=teen.ifBlank { dashboard.words("teen_id","") }
 var monthHistory by remember(session.generation,member.familyId,selectedTeen,familyToday.take(7)) { mutableStateOf<JSONObject?>(null) }
 var monthHistoryLoading by remember(session.generation,member.familyId,selectedTeen,familyToday.take(7)) { mutableStateOf(false) }
 var monthHistoryStale by remember(session.generation,member.familyId,selectedTeen,familyToday.take(7)) { mutableStateOf(true) }
 var monthHistoryError by remember(session.generation,member.familyId,selectedTeen,familyToday.take(7)) { mutableStateOf<String?>(null) }
 LaunchedEffect(session.generation,member.familyId,selectedTeen,familyToday,monthHistoryRefresh,section=="Overview") {
  if(section!="Overview" || selectedTeen.isBlank()) return@LaunchedEffect
  val range=parentProgressMonthRange(java.time.LocalDate.parse(familyToday))
  if(range==null) { monthHistory=JSONObject();monthHistoryStale=false;monthHistoryError=null;return@LaunchedEffect }
  val historyCacheKey="parent-month-history:${member.familyId}:$selectedTeen:${range.from}:${range.to}"
  monthHistoryLoading=true;monthHistoryStale=true;monthHistoryError=null
  try {
   val cached=withContext(Dispatchers.IO) { repository.cached(FamilyRepository.CacheKind.REVIEWS,historyCacheKey)?.canonicalPayload }
   cached?.let { value -> JSONObject(value).takeIf { it.words("family_id")==member.familyId && it.words("teen_id")==selectedTeen }?.let { monthHistory=it } }
   val result=service.rpc("get_parent_dashboard",token(),JSONObject().put("p_family_id",member.familyId).put("p_teen_id",selectedTeen).put("p_from",range.from).put("p_to",range.to))
   check(result.words("family_id")==member.familyId && result.words("teen_id")==selectedTeen) { "Family selection changed" }
   check(localData.sessionStore().read()?.generation==session.generation) { "Family account changed" }
   withContext(Dispatchers.IO) { repository.cacheRemoteSnapshot(FamilyRepository.CacheKind.REVIEWS,historyCacheKey,result.toString()) }
   monthHistory=result;monthHistoryStale=false
  } catch(cancel:CancellationException) { throw cancel }
  catch(_:Exception) { monthHistoryError="Could not load earlier results. Try Refresh when connected." }
  finally { monthHistoryLoading=false }
 }
 fun outcomeTitle(row: JSONObject): String { val catalogue=dashboard.optJSONObject("outcome_catalogue");val items=(catalogue?.rows("cash").orEmpty()+catalogue?.rows("privileges").orEmpty()+dashboard.rows("achievements"));return row.optJSONObject("catalogue_snapshot")?.words("title","")?.takeIf { it.isNotBlank() } ?: items.firstOrNull { it.words("id")==row.words("outcome_key") }?.words("title", "Family outcome") ?: "Family outcome" }
 val primarySection=when(section) { "Overview","History","Adjust" -> "Overview";"Rewards" -> "Rewards";"Review" -> "Review";"Edit","School" -> "Edit";else -> "Access" }
 val title=familyGroups[section] ?: when(section) { "Overview"->"Family overview";"Review"->"Review completion";"Edit"->"Reminders";"Rules"->"Daily duties & rules";"Access"->"Family";"Adventure"->"Adventure Levels";"Settings"->"Family Settings";"MonthStats"->"Month to Date Stats";"Account"->"Manage family connection";"Health"->"Health & care";"History"->"Results & history";"Rewards"->"Family rewards";"Adjust"->"Adjustments & reflection";"School"->"School checklist";"Vacation"->"Vacation schedule";else->"Family settings" }
 val summary=dashboard.rows("day_summaries").firstOrNull { it.words("local_date")==date }
 val preview=summary?.optJSONObject("preview")
 val actual=if(summary?.words("status")=="pending") preview?.optInt("actual_score",0) ?: 0 else summary?.optInt("actual_score",0) ?: 0
 val tasks=orderedTaskPresentation(dashboard.rows("tasks"))
 val todayTasks=tasks.filter { it.words("local_date")==date }.distinctBy { it.words("id") }
 fun correction(task: JSONObject)=dashboard.rows("occurrence_corrections").filter { it.words("occurrence_id")==task.words("id") }.maxByOrNull { it.words("created_at","")+it.words("id","") }
 val finalized=summary?.words("status") in setOf("finalized","sealed")
 val approvedGross=todayTasks.filter { (correction(it)?.words("outcome") ?: it.words("status"))=="approved" }.sumOf { it.optInt("points_snapshot").coerceAtLeast(0) }+(preview?.optInt("converted_points") ?: 0).coerceAtLeast(0)
 val pendingPoints=if(finalized) 0 else todayTasks.filter { correction(it)==null && it.words("status") in setOf("pending","submitted","pending_review") }.sumOf { it.optInt("points_snapshot").coerceAtLeast(0) }
 val deductions=(preview?.optInt("deduction_points") ?: 0).coerceAtLeast(0)
 val projectionAvailable=preview?.has("actual_score")==true && (approvedGross-deductions).coerceIn(0,100)==actual
 val projected=if(finalized || !projectionAvailable) actual else (approvedGross+pendingPoints-deductions).coerceIn(0,100)
 val awaiting=tasks.filter { task -> task.words("status") in setOf("pending","submitted","pending_review") && task.words("submission_id","").isNotBlank() && dashboard.rows("occurrence_corrections").none { it.words("occurrence_id")==task.words("id") } }
 val teenLabel=dashboard.rows("actors").firstOrNull { it.words("actor_id",it.words("id",""))==selectedTeen }?.let { it.words("display_name",it.words("name","Natalie")) } ?: "Natalie"
 androidx.activity.compose.BackHandler(enabled=section!="Overview") { section=familyBack(section) }
 Scaffold(modifier=Modifier.petalAmbient(),containerColor=Color.Transparent,bottomBar={ ParentRewardsNavigation(listOf(
  PetalNavItem("Overview","Home",UiR.drawable.pq_nav_home),PetalNavItem("Review","Review",UiR.drawable.pq_nav_check),
  PetalNavItem("Rewards","Rewards",UiR.drawable.pq_nav_gift),PetalNavItem("Edit","Reminders",UiR.drawable.pq_nav_bell),PetalNavItem("Access","Family",UiR.drawable.pq_nav_people)
 ),primarySection,{ if(it=="Review") period="Day";section=it }) }) { scaffoldPadding ->
 Column(Modifier.fillMaxSize().padding(scaffoldPadding).petalArrival(section)) {
  PetalScreenHeader(title=title,eyebrow=member.familyName.uppercase(Locale.US),subtitle=if(stale || resumeRefreshPending) "Saved information · reconnect to make decisions" else if(section in listOf("Overview","Review")) null else "$date · Up to date",trailing={ TextButton(enabled=!busy,onClick={refresh()}) { Text(if(busy) "Updating…" else "Refresh") } })
  val scrolls=com.petalquest.core.ui.rememberPetalScrolls(session.generation,member.familyId,selectedTeen)
  key(section) {
  if(section=="Account") {
   var accessExpanded by remember { mutableStateOf(false) }
   Column(Modifier.fillMaxWidth().heightIn(max=240.dp).verticalScroll(rememberScrollState()).padding(horizontal=24.dp)) {
    TextButton(onClick={accessExpanded=!accessExpanded}) { Text("Family and device access") }
    if(accessExpanded) {
  PetalSectionCard(title="Family and device access") {
  dashboard.rows("memberships").forEachIndexed { index,row ->
   Text("Member ${index+1} · ${row.words("role")} · ${if(row.optBoolean("active")) "Active" else "Revoked"}")
   if(row.words("user_id")!=session.userId && row.optBoolean("active")) OutlinedButton(enabled=!busy && !stale,onClick={propose("Revoke access for member ${index+1}","revoke_membership",JSONObject().put("p_family_id",member.familyId).put("p_user_id",row.getString("user_id")))}) { Text("Revoke family access") }
  }
  Text("Registered devices: ${dashboard.rows("devices").size}")
  dashboard.rows("devices").forEachIndexed { index,row -> Text("Device ${index+1} · last registered ${formatParentTimestamp(row.words("updated_at"))}") }
  OutlinedButton(enabled=!busy && !stale && selectedTeen.isNotBlank(),onClick={propose("Replace this teen's device pairing. Existing teen access will be revoked.","issue_teen_replacement",JSONObject().put("p_family_id",member.familyId).put("p_actor_id",selectedTeen))}) { Text("Replace teen device") }
  }
    }
   }
   Box(Modifier.weight(1f).fillMaxWidth()) { accountContent() }
  } else {
  Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scrolls(section)).padding(horizontal=24.dp).padding(top=12.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
 if(message.isNotBlank() && message!="Updated from family service.") Text(message,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
 if(section=="Overview") {
  ParentPushSetup(compact=true,hideConfirmed=true)
  PetalSectionCard {
   ParentIdentityHeader("Natalie")
   Text("Actual score $actual / 100 · "+(if(summary?.words("status")=="pending" || summary==null) "not finalized" else "${summary.words("earned_xp","0")} XP finalized"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
   ParentDailyProgress(projected,if(finalized && summary!=null && !summary.isNull("protected_score")) summary.optInt("protected_score") else parentPortraitScore(projected,preview?.optInt("virtual_remaining") ?: 0),com.petalquest.core.ui.failedAttitude(summary),mainQuestCount(dashboard,date,!finalized))
   if(!finalized) {
    Text("$pendingPoints duty points awaiting review",style=MaterialTheme.typography.bodySmall)
    Text(if(projectionAvailable) "Projected actual score: $projected / 100 if all pending duties are approved." else "Refresh to confirm the score inputs before showing a projection.",style=MaterialTheme.typography.bodySmall)
   }
   if((preview?.optInt("virtual_remaining") ?: 0)>0) Text("${preview?.optInt("virtual_remaining")} excused virtual points protect the day separately; they are not actual points or earnings.",style=MaterialTheme.typography.bodySmall)
  }
  ParentMetricsRow(awaiting.size,todayTasks.count { (correction(it)?.words("outcome") ?: it.words("status"))=="approved" },todayTasks.count { (correction(it)?.words("outcome") ?: it.words("status")) !in setOf("approved","submitted","pending","pending_review","excused") }) { period="Day";section="Review" }
  Text("Needs your attention",style=MaterialTheme.typography.titleSmall)
  if(awaiting.isEmpty()) PetalSectionCard { Text("You're all caught up",style=MaterialTheme.typography.titleSmall);Text("No task submissions are waiting for review.",style=MaterialTheme.typography.bodySmall) }
  awaiting.take(3).forEach { row -> ParentTaskCard(taskDisplayCopy(row).title,"${row.words("local_date")} · Submitted ${formatParentTimestamp(row.words("submitted_at"))}","Awaiting a parent review","${row.words("points_snapshot",row.words("points"))} score points",UiR.drawable.pq_learning,optional=isOptionalTask(row),requiresReview=true,description=taskDisplayCopy(row).description) { selectedReviewId=row.words("id");taskDecisionNote="";period="Day";section="Review" } }
  ParentPrimaryAction("Review pending tasks") { period="Day";section="Review" }
  val confirmedCoins=dashboard.takeIf {
   selectedTeen.isNotBlank() && it.words("family_id")==member.familyId && it.words("teen_id")==selectedTeen
  }?.optJSONObject("balance")?.words("available_coins","")?.toLongOrNull()
  PetalCoinBalance("${teenLabel}’s available coins",confirmedCoins) { section="Rewards" }
  ParentProgressHistoryCarousel(monthHistory?.let { parentProgressDays(java.time.LocalDate.parse(familyToday),it) }.orEmpty(),
   loading=monthHistoryLoading,stale=monthHistoryStale && monthHistory!=null,error=monthHistoryError) { target -> date=target;period="Day";section="History" }
  ParentPrimaryAction("Results & history") { period="Day";section="History" }
  ParentPrimaryAction("Adjustments & reflection") { section="Adjust" }
 }
 if(section=="Adjust") ParentSelectedDateCard(date,!busy && waitingForConfirmation.isEmpty()) { date=it;period="Day" }
 if(dashboard.rows("actors").count { it.words("role")=="teen" }>1) {
  dashboard.rows("actors").filter { it.words("role")=="teen" }.forEachIndexed { index,row ->
   FilterChip(selected=selectedTeen==row.words("actor_id",row.words("id","")),enabled=!busy && waitingForConfirmation.isEmpty(),onClick={teen=row.words("actor_id",row.words("id",""))},label={Text("Teen ${index+1}")})
  }
 }
 if(section=="Settings") {
  PetalSectionCard(title="Appearance") { AppearanceSettings();Text("Language: English",style=MaterialTheme.typography.bodySmall) }
  com.petalquest.core.ui.ScreenCaptureSettings()
  ParentPushSetup()
  PetalSectionCard(title="Reminders") { com.petalquest.core.reminders.Phase10ReminderPanel((context.applicationContext as PetalApplication).reminders,member) }
  PetalSectionCard(title="Family time") { Text("America/Costa_Rica");Text("Week starts Sunday at 00:00",style=MaterialTheme.typography.bodySmall) }
  ParentAppSizeControl()
  ParentPrimaryAction("Manage family connection") { section="Account" }
 }
 unresolved.forEach { action ->
  val id=rejectedId(action)
  PetalSectionCard(title=if(id!=null) "Saved decision rejected" else "Saved decision needs confirmation") {
   Text(action.title)
   if(id!=null) {
    OutlinedButton(enabled=!busy,onClick={discardRejected=action to id}) { Text("Discard rejected decision") }
   } else {
    TextButton(enabled=!busy && !stale,onClick={confirmation=listOf(action)}) { Text("Review and retry saved decision") }
   }
  }
 }
 val selectedTrackerDay=dashboard.rows("tracker_history").any { it.words("local_date")==date }
 val viewingSealedTrackerDay=selectedTrackerDay && (period=="Day" || section=="Adjust")
 val enabled=!busy && !stale && !resumeRefreshPending && selectedTeen.isNotBlank() && waitingForConfirmation.isEmpty() && !(section in listOf("Review","Adjust") && viewingSealedTrackerDay)
 if(section in listOf("Review","Adjust") && viewingSealedTrackerDay) {
  PetalSectionCard(title="Sealed tracker history") {
   Text("This imported day is read only. Its recorded score and task marks cannot be changed.")
   TextButton(onClick={section="History"}) { Text("View recorded history") }
  }
 }
 if(section=="Health") ParentHealthControls(service,member.familyId,selectedTeen,session.generation,token,!busy, { localData.sessionStore().read()?.generation==session.generation },monthHistoryRefresh)
 if(section=="Adventure") key(session.generation,member.familyId,selectedTeen) {
  ParentAdventureLevels(service,member.familyId,selectedTeen,teenLabel,token,monthHistoryRefresh,enabled) {
   localData.sessionStore().read()?.generation==session.generation
  }
 }
 if(section=="MonthStats") ParentMonthStatsScreen(service,member.familyId,selectedTeen,session.generation,token,monthHistoryRefresh) { localData.sessionStore().read()?.generation==session.generation }
 if(section=="School") PetalSectionCard { com.petalquest.core.ui.SchoolChecklistScreen(member,selectedTeen,session,service,token) }
 if(section=="Vacation") PetalSectionCard { com.petalquest.core.ui.VacationModeControls(dashboard,enabled,service,token,::propose) }
 if(section=="Review") {
  val pending=tasks.filter { task -> task.words("status") in setOf("pending","submitted","pending_review") && task.words("submission_id","").isNotBlank() && dashboard.rows("occurrence_corrections").none { it.words("occurrence_id")==task.words("id") } }
  fun review(row: JSONObject,outcome: String)=ParentAction("${outcome.replaceFirstChar { it.uppercase() }}: ${taskDisplayCopy(row).title} · ${row.words("local_date")}","review_submission_checked",JSONObject().put("p_expected_version",row.optInt("review_version")).put("p_submission_id",row.getString("submission_id")).put("p_outcome",outcome).put("p_review_note",""))
  fun resultFor(row: JSONObject)=dashboard.rows("day_summaries").firstOrNull { it.words("local_date")==row.words("local_date") }
  fun canCorrect(row: JSONObject,result: JSONObject?): Boolean {
   val deadline=row.words("effective_seal_at",result?.words("effective_seal_at","") ?: "")
   val beforeSeal=deadline.isBlank() || runCatching { java.time.OffsetDateTime.parse(deadline).toInstant().isAfter(java.time.Instant.now()) }.getOrDefault(false)
   return row.words("local_date")<=ParentDate.today().toString() && result?.words("status")!="sealed" && beforeSeal
  }
  fun excuse(row: JSONObject,result: JSONObject?)=ParentAction(
   "Excuse: ${taskDisplayCopy(row).title} · ${row.words("local_date")}",
   "correct_occurrence",
   JSONObject().put("p_occurrence_id",row.getString("id")).put("p_outcome","excused")
    .put("p_expected_revision",result?.optInt("edit_revision",result.optInt("revision",0)) ?: 0).put("p_reason","")
  )
  selectedReviewId?.let { id ->
   val row=pending.firstOrNull { it.words("id")==id }
   AlertDialog(onDismissRequest={selectedReviewId=null},title={Text(row?.let { taskDisplayCopy(it).title } ?: "Submission changed")},text={Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
    if(row==null) Text("This task is no longer awaiting review. Refresh to see its recorded decision.") else {
     TaskDescriptionList(taskDisplayCopy(row).description)
     Text("Original day: ${row.words("local_date")} · ${row.words("points_snapshot",row.words("points"))} points · due ${formatParentTimestamp(row.words("due_at","Not specified"))}")
     Text("Submitted ${formatParentTimestamp(row.words("submitted_at"))} · ${if(row.optBoolean("is_late")) "Late submission" else "Original submission recorded"}")
     Text(versionLabel(row.words("rule_version_id")))
     Text("Previous note: ${row.words("review_note","None")}")
     OutlinedTextField(taskDecisionNote,{taskDecisionNote=it.take(2000)},label={Text("Decision note (required for Return)")},modifier=Modifier.fillMaxWidth())
     val result=resultFor(row)
     ParentReviewButtons(enabled,excuseEnabled=canCorrect(row,result),returnEnabled=taskDecisionNote.isNotBlank()) { outcome,_ ->
      val action=if(outcome=="excused") excuse(row,result) else review(row,outcome).also { it.args.put("p_review_note",taskDecisionNote.trim()) }
      confirmation=listOf(action)
      selectedReviewId=null
     }
    }
   }},confirmButton={TextButton(onClick={selectedReviewId=null}) { Text("Close") }})
  }
  ParentSelectedDateCard(date,!busy && waitingForConfirmation.isEmpty()) { date=it;period="Day" }
  val selectedSummary=dashboard.rows("day_summaries").firstOrNull { it.words("local_date")==date }
  val publicationPreview=selectedSummary?.optJSONObject("preview")
  val publicationBlocker=if(period=="Day") publicationIssue(dashboard,date) else "Select a single day to finalize."
  val dayFinalized=selectedSummary?.words("status") in setOf("finalized","sealed") || dashboard.rows("tracker_history").any { it.words("local_date")==date }
  Button(enabled=enabled && !dayFinalized && publicationBlocker==null,onClick={propose("Publish result for $date. Unsubmitted duties contribute zero.\nService preview · actual ${publicationPreview?.words("actual_score")} · Today's Total Points ${publicationPreview?.words("protected_score")} · expected XP ${publicationPreview?.words("earned_xp")} · expected coins ${publicationPreview?.words("coins_earned")}.\nThe service checks the latest result before publication.","finalize_complete_day",JSONObject().put("p_teen_id",selectedTeen).put("p_local_date",date))}) { Text(if(dayFinalized) "Day Finalized!" else "Finalize this day") }
  if(!stale && !dayFinalized) publicationBlocker?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
  if(period=="Day" && selectedSummary?.words("status")=="pending" && publicationPreview!=null) {
   ParentPublicationMetrics(publicationPreview,dashboard,date)
  } else if(period=="Day") {
   DeductionMetric(dashboard,date,Modifier.fillMaxWidth())
  }
  // Stable partition preserves tracker ordering within each group.
  val pendingIds=pending.map { it.words("id") }.toSet()
  val reviewTasks=tasks.filter { it.words("id") in pendingIds } + tasks.filter { it.words("id") !in pendingIds }
  reviewTasks.forEach { row -> key(row.words("id")) {
   when {
    row.words("id") in pendingIds -> {
   PetalSectionCard(modifier=Modifier.clickable(enabled=enabled) { selectedReviewId=row.words("id");taskDecisionNote="" }) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.Top) {
     PetalStatusBadge("Awaiting parent review",PetalStatusTone.Pending)
     ParentReviewAttentionBadge()
    }
    if(isOptionalTask(row)) PetalOptionalBadge()
    Text(taskDisplayCopy(row).title,style=MaterialTheme.typography.titleMedium);TaskDescriptionList(taskDisplayCopy(row).description)
    Text("${row.words("local_date")} · ${row.words("points_snapshot",row.words("points"))} points",style=MaterialTheme.typography.bodySmall)
    val result=resultFor(row)
    ParentReviewButtons(enabled,excuseEnabled=canCorrect(row,result)) { outcome,_ ->
     confirmation=listOf(if(outcome=="excused") excuse(row,result) else review(row,outcome))
    }
   }
    }
    row.words("status")=="open" && row.words("submission_id","").isBlank() && correction(row)==null -> {
    val originalDay=row.words("local_date")
    val result=resultFor(row)
    val available=canCorrect(row,result)
    PetalSectionCard() {
     Text(taskDisplayCopy(row).title,style=MaterialTheme.typography.titleMedium);TaskDescriptionList(taskDisplayCopy(row).description)
     Text("$originalDay · ${row.words("points_snapshot",row.words("points"))} score points",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
     PetalStatusBadge(if(available) "Not submitted" else "Unavailable for decision",PetalStatusTone.Pending)
     if(isOptionalTask(row)) PetalOptionalBadge()
     ParentReviewButtons(enabled && available) { outcome,label ->
      if(outcome=="excused") {
       confirmation=listOf(excuse(row,result))
      } else if(outcome=="returned") {
       confirmation=listOf(ParentAction("Send reminder: ${taskDisplayCopy(row).title} · $originalDay","send_task_reminder",JSONObject().put("p_occurrence_id",row.getString("id")).put("p_reason",""),"Send $teenLabel a reminder with your reason. This task has not been submitted. Sending a reminder leaves its status and points unchanged."))
      } else {
      val revision=result?.let { it.optInt("edit_revision",it.optInt("revision",0)) } ?: 0
      val reason=if(outcome=="approved") "Parent approved without a Teen submission." else "Parent marked the unsubmitted task as failed."
      val warning=if(outcome=="approved") "$teenLabel did not submit this task for approval. Are you sure you want to confirm this task as approved?" else "$teenLabel did not submit this task. Confirm that this task failed? No completion credit will be awarded."
      confirmation=listOf(ParentAction("$label: ${taskDisplayCopy(row).title} · $originalDay","correct_occurrence",
       JSONObject().put("p_occurrence_id",row.getString("id")).put("p_outcome",outcome).put("p_expected_revision",revision).put("p_reason",reason),warning))
      }
     }
    }
    }
    else -> { ParentTaskCard(taskDisplayCopy(row).title,"${row.words("local_date")} · ${formatParentTimestamp(correction(row)?.words("created_at","") ?: row.words("reviewed_at",""))}",correction(row)?.words("outcome") ?: row.words("status"),"${row.words("points_snapshot",row.words("points"))} score points",UiR.drawable.pq_learning,optional=isOptionalTask(row),description=taskDisplayCopy(row).description,decisionNote=correction(row)?.words("reason","") ?: row.words("review_note","")) }
   }
  } }
  if(tasks.any { it.words("status") !in setOf("pending","submitted","pending_review","open") || correction(it)!=null }) {
   ParentPrimaryAction("Adjust a recorded decision") { section="Adjust" }
  }
  Text("Fixed deductions",style=MaterialTheme.typography.titleMedium)
  fixedDeductionLabels.forEach { (key,label) ->
   OutlinedButton(modifier=Modifier.fillMaxWidth(),colors=parentReviewDecisionColors(true),enabled=enabled && period=="Day",onClick={propose("Enter $label for $date", "enter_deduction",JSONObject().put("p_teen_id",selectedTeen).put("p_local_date",date).put("p_deduction_key",key).put("p_entry_id",UUID.randomUUID().toString()))}) { Text(label) }
  }
 }
 if(section=="Rewards") {
  var rewardsFreeze by remember(session.generation,member.familyId,selectedTeen) { mutableStateOf<com.petalquest.core.ui.CoinFreeze?>(null) }
  ParentRewardsScreen(member,session,selectedTeen,service,localData,token,monthHistoryRefresh,enabled,dashboard,onFreeze={rewardsFreeze=it}) { title,rpc,args -> propose(title,rpc,args) }

  Text("Reward requests",style=MaterialTheme.typography.titleMedium)
  dashboard.rows("reward_requests").filter { it.words("status") in setOf("requested","approved") }.forEach { row ->
   Text("${row.words("title_snapshot",row.words("title","Reward"))} · ${row.words("coin_cost",row.words("price_snapshot"))} coins · ${row.words("status")}")
   if(rewardsFreeze?.frozen==true && row.words("status")=="requested") Text("❄ Frozen")
   val choices=when(row.words("status")) { "requested" -> listOf("approved" to "Approve and debit", "cancelled" to "Decline request"); "approved" -> listOf("fulfilled" to "Mark fulfilled", "cancelled" to "Cancel and refund"); else -> emptyList() }
   choices.forEach { (outcome,label) -> OutlinedButton(enabled=enabled && (outcome!="approved" || rewardsFreeze!=null),onClick={propose("$label · ${row.words("title_snapshot",row.words("title","Reward"))}"+(if(outcome=="approved") " · ${row.words("price_snapshot")} coins"+freezeWarning(rewardsFreeze) else ""),if(outcome=="approved" && rewardsFreeze?.frozen==true) "approve_frozen_reward" else "review_reward_request",JSONObject().put("p_reward_request_id",row.getString("id")).put("p_outcome",outcome).put("p_note",""))}) { Text(label) } }
  }
  Text("Cash, achievement and privilege requests",style=MaterialTheme.typography.titleMedium)
  PetalSectionCard { Text("Cash guidance: ₡500 per point above 95") }
  dashboard.rows("extra_outcome_requests").filter { it.words("status")=="requested" }.forEach { row ->
   Text("${row.words("kind").replaceFirstChar { it.uppercase() }} · ${outcomeTitle(row)} · ${row.words("target_date")} · ${row.words("status")}")
   Text(row.words("reason","No reason supplied"))
   row.optJSONObject("catalogue_snapshot")?.let { snapshot -> Text(snapshot.words("description",""));if(row.words("kind")=="achievement") Text("Catalogue award: ${snapshot.words("xp",snapshot.words("XP"))} XP · confirmed once by a parent") }
   if(row.words("status")=="requested") Row { listOf("confirmed" to "Confirm", "declined" to "Decline").forEach { (outcome,label) -> TextButton(enabled=enabled,onClick={ if(outcome=="confirmed" && row.words("kind")=="cash") { cashRequest=row;cashAmount="";cashReason="" } else propose(label+" · "+outcomeTitle(row)+" · "+row.words("target_date"),"review_extra_outcome",JSONObject().put("p_outcome_request_id",row.getString("id")).put("p_outcome",outcome).put("p_note","")) }) { Text(label) } } }
  }
 }
 if(section=="Adjust") Column(verticalArrangement=Arrangement.spacedBy(16.dp)) { ParentAdjustments(dashboard,date,selectedTeen,enabled) { title,rpc,args -> propose(title,rpc,args) } }
 if(section=="History") {
  val tracker=dashboard.rows("tracker_history").firstOrNull { it.words("local_date")==date }
  val day=dashboard.rows("day_summaries").firstOrNull { it.words("local_date")==date }
  val pending=day?.words("status")=="pending"
  val result=if(pending) day?.optJSONObject("preview") else day
  val total=if(tracker!=null) tracker.historyField("recorded_score") else result?.historyField("protected_score")
  ParentSelectedDateCard(date,!busy && waitingForConfirmation.isEmpty(),historyDate(date),{
   total?.let { Text("Total Points of the Day: $it",style=MaterialTheme.typography.titleMedium) }
   when {
    tracker!=null -> total?.toIntOrNull()?.let { Text(trackerPerformanceLabel(it)) }
    pending -> Text("Not finalized · result awaiting publication")
    day!=null -> listOfNotNull(day.historyField("performance_icon"),day.historyField("performance_label"))
     .joinToString(" ").takeIf { it.isNotEmpty() }?.let { Text(it) }
   }
   (tracker ?: day)?.historyField("effective_seal_at")?.let(::historySeal)?.let { Text("Seals on $it") }
  }) { date=it;period="Day" }
  if(tracker!=null) {
   val ordered=tracker.rows("tasks").withIndex().sortedBy { it.value.optInt("order",it.index) }.map { it.value }
   val recorded=optionalTasksLast(ordered,historical=true)
   if(!tracker.optBoolean("task_details_available") || recorded.isEmpty()) Text("Task details unavailable for this imported score.")
   else recorded.forEach { task ->
    val completed=task.historyField("completed")?.toBooleanStrictOrNull()
    HistoryQuest(task.historyField("title"),task.historyField("points"),
     completed?.let { if(it) "Completed in tracker" else "Not completed / failed" },
     task.historyField("review_note"),if(completed==true) PetalStatusTone.Success else PetalStatusTone.Rejected)
   }
  } else tasks.filter { it.words("local_date")==date }.forEach { row ->
   val decision=correction(row)?.historyField("outcome") ?: row.historyField("status")
   HistoryQuest(historyValue(taskDisplayCopy(row).title),row.historyField("points_snapshot") ?: row.historyField("points"),
    decision,row.historyField("review_note"),petalStatusTone(decision.orEmpty()))
  }
   if(period=="Day" || dashboard.rows("deductions").isNotEmpty()) {
    Text("Deductions",style=MaterialTheme.typography.titleMedium)
    val dates=if(period=="Day") listOf(date) else dashboard.rows("deductions").map { it.words("local_date") }.distinct().sortedDescending()
    dates.forEach { day ->
     if(period!="Day") Text(day)
     DeductionDetails(dashboard,day)
    }
   }
  var audit by remember(date,selectedTeen) { mutableStateOf(false) }
  if(listOf("occurrence_corrections","bonus_activities","reflection_notes","review_history","wallet_events","parent_actions","day_appeals").any { dashboard.rows(it).isNotEmpty() }) {
   TextButton(onClick={audit=!audit}) { Text(if(audit) "Hide activity and decisions" else "Show activity and decisions") }
  }
  if(audit) {
   if(dashboard.rows("occurrence_corrections").isNotEmpty() || dashboard.rows("bonus_activities").isNotEmpty() || dashboard.rows("reflection_notes").isNotEmpty()) ParentHistoryHeading("Corrections and bonus history","Corrections record updated duty decisions. Bonus history records extra activities, and reflections preserve Parent notes for this day.")
   dashboard.rows("occurrence_corrections").forEach { row ->
    PetalSectionCard {
    val task=dashboard.rows("tasks").firstOrNull { it.words("id")==row.words("occurrence_id") }
    val decisionColor=petalStatusColor(petalStatusTone(row.words("outcome")))
    Text("${task?.words("local_date",date) ?: date} · ${task?.let { taskDisplayCopy(it,true).title } ?: "Duty"} · ${row.words("outcome")} · ${parentLabel(row.words("parent_user_id"))} · ${formatParentTimestamp(row.words("created_at"))}",color=decisionColor)
    Text(row.words("reason","No reason recorded"),color=decisionColor)
    }
   }
   dashboard.rows("bonus_activities").forEach { row -> PetalSectionCard { Text("${row.words("description")} · ${row.words("status")} · ${row.words("points_snapshot")} points") } }
   dashboard.rows("reflection_notes").forEach { row -> PetalSectionCard { Text("Parent reflection · ${row.words("local_date")}");Text(row.words("text","")) } }
   if(dashboard.rows("review_history").isNotEmpty()) ParentHistoryHeading("Review audit","The review audit records who reviewed each submission, when they reviewed it, and the saved decision and note.")
   dashboard.rows("review_history").forEach { row -> PetalSectionCard { Text("${parentLabel(row.words("parent_user_id"))} · ${formatParentTimestamp(row.words("created_at",row.words("reviewed_at")))} · ${row.words("outcome",row.words("status"))} · ${row.words("review_note",row.words("note","No note"))}",color=petalStatusColor(petalStatusTone(row.words("outcome",row.words("status"))))) } }

   if(dashboard.rows("wallet_events").isNotEmpty()) ParentHistoryHeading("Wallet history","Wallet history records changes to earned XP and coins.")
   dashboard.rows("wallet_events").forEach { row -> PetalSectionCard { Text("${formatParentTimestamp(row.words("local_date",row.words("created_at")))} · XP ${row.words("earned_xp_delta","0")} · coins ${row.words("coin_delta","0")}") } }
   if(dashboard.rows("parent_actions").isNotEmpty()) ParentHistoryHeading("Parent decisions","Parent decisions preserve the deciding Parent, time, outcome and note.")
   dashboard.rows("parent_actions").forEach { row -> PetalSectionCard { Text("${parentLabel(row.words("parent_user_id"))} · ${formatParentTimestamp(row.words("created_at"))} · ${row.words("outcome")} · ${row.words("note","No note")}") } }
   if(dashboard.rows("day_appeals").isNotEmpty()) ParentHistoryHeading("Result appeals","Result appeals preserve requests to reconsider a daily result and their current status.")
   dashboard.rows("day_appeals").forEach { row -> PetalSectionCard { Text("${row.words("local_date")} · ${row.words("status")} · ${row.words("reason")}") } }
  }
 }
 if(section=="Edit") {
  DatePickerField(date,{date=it},"Reminder date",enabled=!busy && waitingForConfirmation.isEmpty())
  ParentPrimaryAction("School-premises reminders") { section="School" }
  ParentPersonalReminders(member,session,selectedTeen,monthHistoryRefresh)
  com.petalquest.core.ui.ReminderReviewScreen(member,selectedTeen,session,service,token,date,dashboard.rows("assigned_routines"))
  PetalSectionCard(title="Extra reminders") { ParentRoutineEditor(dashboard,selectedTeen,enabled) { title,rpc,args -> propose(title,rpc,args.put("p_family_id",member.familyId)) } }
 }
 if(section=="Rules") {
  Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Daily duties","Edit rules").forEach { tab -> FilterChip(selected=dutyTab==tab,onClick={dutyTab=tab},label={Text(tab)}) } }
  if(dutyTab=="Daily duties") {
   tasks.forEach { row -> ParentTaskCard(taskDisplayCopy(row).title,"${row.words("local_date")} · Due ${formatParentTimestamp(row.words("due_at","Not specified"))}",row.words("status").replaceFirstChar { it.uppercase() },"${row.words("points_snapshot",row.words("points"))} score points",UiR.drawable.pq_learning,optional=isOptionalTask(row),description=taskDisplayCopy(row).description) }
   if(tasks.isEmpty()) Text("No duties loaded. Refresh to view the current schedule.")
   ParentPrimaryAction("Create or edit a duty") { dutyTab="Edit rules" }
  }
  if(dutyTab=="Edit rules") PetalSectionCard { ParentCatalogueEditor(dashboard,enabled) { title,rpc,args -> propose(title,rpc,args.put("p_family_id",member.familyId)) } }
 }
 FamilyMenu(section) { section=it }

 if(busy) CircularProgressIndicator()
  }
  }
  }
 }
 }
 cashRequest?.let { row ->
  AlertDialog(onDismissRequest={cashRequest=null},title={Text("Confirm cash request")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
   OutlinedTextField(cashAmount,{cashAmount=it.filter(Char::isDigit).take(9)},label={Text("Amount in whole colones")},singleLine=true)
   OutlinedTextField(cashReason,{cashReason=it.take(2000)},label={Text("Reason (required)")})
  }},confirmButton={TextButton(enabled=!busy && !stale && (cashAmount.toIntOrNull() ?: -1)>=0 && cashReason.isNotBlank(),onClick={
   propose("Confirm ₡$cashAmount · "+outcomeTitle(row)+" · "+row.words("target_date"),"confirm_cash_outcome",JSONObject().put("p_outcome_request_id",row.getString("id")).put("p_cash_amount",cashAmount.toInt()).put("p_note",cashReason.trim()));cashRequest=null
  }) { Text("Continue") }},dismissButton={TextButton(onClick={cashRequest=null}) { Text("Cancel") }})
 }
 confirmation?.let { actions ->
 val reminderAction=actions.size==1 && actions.first().rpc=="send_task_reminder"
 val excuseAction=actions.singleOrNull()?.let { it.rpc=="correct_occurrence" && it.args.optString("p_outcome")=="excused" }==true
 val rewardDecision=actions.singleOrNull()?.rpc in setOf("approve_frozen_reward","redeem_parent_reward","review_reward_request","review_extra_outcome","redeem_manual_reward")
 val noteKey=when { rewardDecision -> "p_note"; reminderAction || excuseAction -> "p_reason"; else -> "p_review_note" }
 val editableNote=actions.size==1 && (rewardDecision || excuseAction || actions.first().rpc in setOf("review_submission_checked","send_task_reminder")) && waitingForConfirmation.isEmpty()
 val requiresReturnReason=actions.any { it.rpc=="review_submission_checked" && it.args.optString("p_outcome")=="returned" }
 val reasonReady=actions.all { action ->
  when {
   action.rpc=="send_task_reminder" || excuseAction -> action.args.optString("p_reason").isNotBlank()
   action.rpc=="review_submission_checked" && action.args.optString("p_outcome")=="returned" -> action.args.optString("p_review_note").isNotBlank()
   else -> true
  }
 }
 val earlyUnlock=actions.singleOrNull()?.rpc=="unlock_phone_early"
 val confirmationTitle=when {
  earlyUnlock -> "Unlock phone early?"
  reminderAction -> "Send task reminder?"
  excuseAction -> "Excuse this quest?"
  actions.size==1 && actions.first().warning!=null -> {
   if(actions.first().args.optString("p_outcome")=="approved") "Approve unsubmitted task?" else "Fail unsubmitted task?"
  }
  else -> "Confirm family decision"
 }
 val noteLabel=when {
  reminderAction -> "Reminder reason (required)"
  excuseAction -> "Reason for Excuse (required)"
  requiresReturnReason -> "Reason for Return (required)"
  else -> "Decision note (optional)"
 }
 AlertDialog(onDismissRequest={if(!busy) confirmation=null},title={Text(confirmationTitle)},text={
  Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
   Text("${actions.size} action(s). Decisions are recorded by the service.")
   if(stale || resumeRefreshPending) Text("Close and refresh before confirming this decision.",color=MaterialTheme.colorScheme.error)
   actions.forEach { action ->
    action.warning?.let { Text(it,style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.secondary) }
    Text(action.title)
    if(excuseAction) Text("Excused points protect the daily result without earning XP or coins.")
    if(!editableNote && reminderAction) Text("Reminder reason: ${action.args.optString("p_reason")}",color=petalStatusColor(PetalStatusTone.Returned))
    if(!editableNote && excuseAction) Text("Reason: ${action.args.optString("p_reason")}")
    if(!editableNote && rewardDecision && action.args.optString("p_note").isNotBlank()) Text(action.args.optString("p_note"))
    if(!editableNote && action.args.has("p_review_note")) Text("Decision note: ${action.args.optString("p_review_note").ifBlank { "None" }}")
   }
   if(editableNote) OutlinedTextField(
    actions.first().args.optString(noteKey),
    { value -> confirmation=actions.map { it.copy(args=JSONObject(it.args.toString()).put(noteKey,value.take(if(reminderAction) 1000 else 2000))) } },
    label={Text(noteLabel)},enabled=!busy,modifier=Modifier.fillMaxWidth()
   )
  }
 },confirmButton={TextButton(enabled=!busy && !stale && !resumeRefreshPending && reasonReady,onClick={
  busy=true;scope.launch {
   var completed=0
   try {
    for(proposedAction in actions) {
     val action=if(excuseAction && editableNote) {
      proposedAction.copy(args=JSONObject(proposedAction.args.toString()).put("p_reason",proposedAction.args.optString("p_reason").trim()))
     } else proposedAction
     val identity=action.identity
     val savedId=receipts.getString(identity,null)
     val rejectedEarlier=savedId!=null && com.petalquest.core.sync.isRejectedParentActionStatus(receipts.getInt("blocked:$savedId",0))
     if(action.rpc=="finalize_complete_day" && (savedId==null || rejectedEarlier)) {
      val day=action.args.getString("p_local_date")
      val actor=action.args.getString("p_teen_id")
      val accessToken=token()
      val latest=service.rpc("get_parent_dashboard",accessToken,JSONObject()
       .put("p_family_id",member.familyId).put("p_teen_id",actor).put("p_from",day).put("p_to",day))
      check(latest.words("family_id")==member.familyId && latest.words("teen_id")==actor) { "Family access changed. Refresh and try again." }
      publicationIssue(latest,day)?.let { error(it) }
      val certified=service.certifiedTaskset(accessToken,member.familyId,actor,day)
      check(publicationTasksetMatches(latest,day,certified)) {
       "The saved duty schedule for this day is incomplete or inconsistent. Its result cannot be finalized."
      }
     }
     val operationId=withContext(Dispatchers.IO) {
      synchronized(receipts) {
       val id=receipts.getString(identity,null) ?: UUID.randomUUID().toString()
       val saved=savedActions()
       val next=if(saved.any { it.identity==identity }) saved else saved+action
       check(receipts.edit().putString(identity,id)
        .putString("unresolved-actions",JSONArray(next.map { it.savedRow() }).toString()).commit()) { "Could not save retry identity" }
       id
      }
     }
     updateSavedActions()
     val args=JSONObject(action.args.toString())
     val tracksReceipt=action.rpc !in setOf("revoke_membership","issue_teen_replacement")
     if(tracksReceipt) args.put("p_request_id",operationId)
     val result=try { service.rpc(action.rpc,token(),args) }
     catch(e:FamilyServiceRejected) {
      if(com.petalquest.core.sync.isRejectedParentActionStatus(e.statusCode)) synchronized(receipts) {
       if(receipts.getString(identity,null)==operationId) receipts.edit().putInt("blocked:"+operationId,e.statusCode).commit()
      }
      throw e
     }
     if(tracksReceipt) check(result.optString("request_id")==operationId) { "Response identity not confirmed. Saved decision retained." }
     withContext(Dispatchers.IO) {
      synchronized(receipts) {
       val remaining=savedActions().filterNot { it.identity==identity }
       check(receipts.edit().remove(identity).remove("blocked:"+operationId)
        .putString("unresolved-actions",JSONArray(remaining.map { it.savedRow() }).toString()).commit())
      }
     }
     completed++
     updateSavedActions()
     if(action.rpc=="issue_teen_replacement") message="Replacement code: "+result.words("code")+" · expires "+formatParentTimestamp(result.words("expires_at"))
    }
    if(message.startsWith("Replacement code:").not()) message="$completed action(s) confirmed by the service."
   } catch(e: CancellationException) { throw e } catch(e: Exception) {
    val rejected=e is FamilyServiceRejected && com.petalquest.core.sync.isRejectedParentActionStatus(e.statusCode)
    updateSavedActions()
    message=(if(completed>0) "$completed action(s) confirmed. " else "")+(e.message ?: "No further change confirmed.")+(if(rejected) " You can discard the rejected request and correct it." else " Refresh before trying again.")
    decisionError=message
   }
   finally { com.petalquest.core.sync.FamilySync.get()?.kick();confirmation=null;try { reload() } catch(e: Exception) { stale=true };busy=false }
  }
 }) { Text(if(earlyUnlock) "Unlock now" else if(reminderAction) "Send reminder" else if(actions.size==1 && actions[0].warning!=null) { if(actions[0].args.optString("p_outcome")=="approved") "Approve task" else "Fail task" } else "Confirm ${actions.size} action(s)") }},dismissButton={TextButton(enabled=!busy,onClick={confirmation=null}) { Text(if(earlyUnlock) "Cancel" else "Keep reviewing") }}) }
 if(confirmation==null) decisionError?.let { error -> AlertDialog(onDismissRequest={decisionError=null},title={Text("Decision not fully confirmed")},text={Text(error)},confirmButton={TextButton(onClick={decisionError=null}) { Text("OK") }}) }
 discardRejected?.let { (action,id) ->
  AlertDialog(onDismissRequest={discardRejected=null},title={Text("Discard this rejected decision?")},text={Text("${action.title}\n\nThis removes the saved retry from this phone. It does not change the family schedule or records.")},
   confirmButton={TextButton(enabled=!busy,onClick={
    discardRejected=null;busy=true;scope.launch {
     try {
      val removed=com.petalquest.core.sync.FamilySync.get()?.discardRejectedParentAction(session,action.rpc+":"+action.args.toString(),id)==true
      reload()
      message=if(removed) "Rejected decision discarded. You can enter a new decision." else "The saved decision changed. Review the latest information."
     } catch(e:CancellationException) { throw e } catch(_:Exception) { stale=true;message="Refresh to check the latest saved decisions." }
     finally { busy=false }
    }
   }) { Text("Discard") }},dismissButton={TextButton(onClick={discardRejected=null}) { Text("Keep decision") }})
 }
}
@Composable
internal fun ParentReviewButtons(
 enabled: Boolean,
 excuseEnabled: Boolean = true,
 returnEnabled: Boolean = true,
 onDecision: (String,String) -> Unit
) {
 val rows=listOf(
  listOf("approved" to "Approve","rejected" to "Fail"),
  listOf("returned" to "Return","excused" to "Excuse")
 )
 Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
  rows.forEach { actions ->
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
    actions.forEach { (outcome,label) ->
     val source=remember(outcome) { androidx.compose.foundation.interaction.MutableInteractionSource() }
     Button(
      interactionSource=source,
      colors=parentReviewOutcomeColors(outcome),
      enabled=enabled && (outcome!="excused" || excuseEnabled) && (outcome!="returned" || returnEnabled),
      modifier=Modifier.weight(1f).petalPress(source).heightIn(min=48.dp),shape=RoundedCornerShape(12.dp),
      contentPadding=PaddingValues(horizontal=12.dp,vertical=8.dp),
      onClick={onDecision(outcome,label)}
     ) { Text(label) }
    }
   }
  }
 }
}

@Composable
internal fun ParentIdentityHeader(name: String) {
 if(androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.5f) {
  Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
   Text("Today's $name progress",style=MaterialTheme.typography.headlineMedium)
   Text("Daily growth",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
  }
 } else {
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
   Text("Today's $name progress",Modifier.weight(1f),style=MaterialTheme.typography.headlineMedium)
   Text("Daily growth",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
  }
 }
}
@Composable
internal fun ParentMetricsRow(awaiting: Int,approved: Int,remaining: Int,onClick: () -> Unit = {}) {
 if(androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.5f) {
  Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
   ParentMetric(awaiting.toString(),"To review",Modifier.clickable(onClick=onClick),tone=PetalStatusTone.Pending)
   ParentMetric(approved.toString(),"Approved",Modifier.clickable(onClick=onClick))
   ParentMetric(remaining.toString(),"Remaining",Modifier.clickable(onClick=onClick),tone=PetalStatusTone.Neutral)
  }
 } else {
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
   ParentMetric(awaiting.toString(),"To review",Modifier.weight(1f).clickable(onClick=onClick),PetalStatusTone.Pending)
   ParentMetric(approved.toString(),"Approved",Modifier.weight(1f).clickable(onClick=onClick))
   ParentMetric(remaining.toString(),"Remaining",Modifier.weight(1f).clickable(onClick=onClick),PetalStatusTone.Neutral)
  }
 }
}
@Composable
internal fun ParentMetric(value: String,label: String,modifier: Modifier=Modifier,tone: PetalStatusTone=PetalStatusTone.Success) {
 PetalSectionCard(modifier=modifier) {
  Text(value,style=MaterialTheme.typography.displaySmall,color=when(tone) { PetalStatusTone.Pending -> MaterialTheme.colorScheme.secondary;PetalStatusTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant;else -> MaterialTheme.colorScheme.primary })
  Text(label,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
 }
}
@Composable
internal fun ParentDailyProgress(actual: Int,portraitScore: Int = actual,crying:Boolean=false,completed:Int?=null) {
 com.petalquest.core.ui.GlassPortrait("TODAY'S SCORE",portraitScore,completed,crying)
 Box(Modifier.fillMaxWidth().height(24.dp),contentAlignment=Alignment.CenterStart) {
  com.petalquest.core.ui.PetalTrack(actual)
  Icon(painterResource(UiR.drawable.pq_spark),null,Modifier.align(Alignment.CenterEnd).padding(end=8.dp).size(24.dp),tint=MaterialTheme.colorScheme.onSurface)
 }
}
@Composable
internal fun ParentPrimaryAction(label: String,onClick: () -> Unit) {
 PetalActionButton(text=label,onClick=onClick,modifier=Modifier.fillMaxWidth())
}
@Composable
internal fun ParentTaskCard(title: String,metadata: String,status: String,points: String,icon: Int,optional: Boolean = false,decisionNote: String? = null,requiresReview: Boolean = false,description: List<String> = emptyList(),onClick: (() -> Unit)? = null) {
 PetalSectionCard(modifier=if(onClick!=null) Modifier.clickable(onClick=onClick) else Modifier) {
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.Top) {
   Icon(painterResource(icon),null,Modifier.size(24.dp),tint=MaterialTheme.colorScheme.onSurface)
   Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
    Text(title,style=MaterialTheme.typography.titleSmall)
    TaskDescriptionList(description)
    if(optional) PetalOptionalBadge()
    Text(metadata,style=MaterialTheme.typography.bodySmall,color=petalStatusColor(petalStatusTone(status)))
    Text(status,style=MaterialTheme.typography.bodySmall,color=petalStatusColor(petalStatusTone(status)))
    decisionNote?.takeIf { it.isNotBlank() }?.let { Text(it,style=MaterialTheme.typography.bodySmall,color=petalStatusColor(petalStatusTone(status))) }
    Text(points,style=MaterialTheme.typography.labelLarge,color=petalStatusColor(petalStatusTone(status)))
   }
   if(requiresReview) ParentReviewAttentionBadge()
  }
 }
}
@Composable
internal fun ParentReviewAttentionBadge() {
 val tint=petalStatusColor(PetalStatusTone.Returned)
 Box(Modifier.size(24.dp).background(tint.copy(alpha=0.16f),RoundedCornerShape(12.dp)).semantics { contentDescription="Submission awaiting parent approval" },contentAlignment=Alignment.Center) {
  Text("!",color=tint,style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.Bold)
 }
}
@Composable
internal fun parentReviewOutcomeColors(outcome: String): ButtonColors {
 if(usesCustomPalette()) {
  val dark = LocalPetalDarkTheme.current
  val (fill, label) = when(outcome) {
   "returned" -> petalStatusColor(PetalStatusTone.Returned) to if(dark) Color(0xFFECD2BA) else Color(0xFF673D16)
   "excused" -> MaterialTheme.colorScheme.tertiary to if(dark) Color(0xFFFFD4E3) else Color(0xFF6F2B4A)
   "rejected" -> petalStatusColor(PetalStatusTone.Rejected) to if(dark) Color(0xFFE8C9C7) else Color(0xFF69312F)
   else -> return ButtonDefaults.buttonColors(
    containerColor=if(dark) PetalPalette.Parent else Color(0xFF176147),
    contentColor=if(dark) PetalPalette.Background else Color.White
   )
  }
  return ButtonDefaults.buttonColors(containerColor=fill.copy(alpha=.18f),contentColor=label,
   disabledContainerColor=fill.copy(alpha=.10f),disabledContentColor=fill.copy(alpha=.65f))
 }
 val tint=when(outcome) {
  "returned" -> petalStatusColor(PetalStatusTone.Returned)
  "excused" -> MaterialTheme.colorScheme.tertiary
  else -> return parentReviewDecisionColors(outcome=="rejected")
 }
 val labelColor=if(outcome=="returned" && !LocalPetalDarkTheme.current) Color(0xFF824D1C) else tint
 return ButtonDefaults.buttonColors(containerColor=tint.copy(alpha=0.18f),contentColor=labelColor,disabledContainerColor=tint.copy(alpha=0.10f),disabledContentColor=tint.copy(alpha=0.65f))
}
@Composable
internal fun parentReviewDecisionColors(failed: Boolean): ButtonColors {
 if(!failed) return ButtonDefaults.buttonColors()
 val tint=petalStatusColor(PetalStatusTone.Rejected)
 return ButtonDefaults.buttonColors(containerColor=tint.copy(alpha=0.18f),contentColor=tint,disabledContainerColor=tint.copy(alpha=0.10f),disabledContentColor=tint.copy(alpha=0.65f))
}
@Composable
internal fun ParentReviewDateSelector(date: String,period: String,enabled: Boolean,onDate: (String)->Unit,onPeriod: (String)->Unit) {
 PetalSectionCard(title="Choose a ${period.lowercase()}") {
  ParentCalendar(date,period,enabled,onDate)
  Row { listOf("Day","Week","Month").forEach { label -> FilterChip(selected=period==label,enabled=enabled,onClick={onPeriod(label)},label={Text(label)},modifier=Modifier.padding(end=8.dp)) } }
 }
}
@Composable
private fun ParentCatalogueEditor(data: JSONObject,enabled: Boolean,propose: (String,String,JSONObject)->Unit) {
 var kind by remember { mutableStateOf("task") }
 var selected by remember { mutableStateOf<JSONObject?>(null) }
 var drafts by remember(data) { mutableStateOf<Map<String,JSONObject>>(emptyMap()) }
 var added by remember(data) { mutableStateOf<List<JSONObject>>(emptyList()) }
 var title by remember { mutableStateOf("") };var points by remember { mutableStateOf("") }
 var effective by remember { mutableStateOf("") };var due by remember { mutableStateOf("") };var weekdays by remember { mutableStateOf("") }
 var available by remember { mutableStateOf(true) };var error by remember { mutableStateOf("") }
 LaunchedEffect(data) { selected=null;title="";points="";due="";weekdays="";error="" }
 fun key(row: JSONObject)=row.words("catalogue_key",row.words("id"))
 fun payload(row: JSONObject): JSONObject = drafts[key(row)] ?: JSONObject().put("catalogue_key",key(row)).put("title",row.words("title")).put("points",row.optInt("points")).put("local_due_time",row.words("local_due_time","").takeIf { it.isNotBlank() } ?: JSONObject.NULL).put("weekdays",row.optJSONArray("weekdays") ?: JSONArray()).put("enabled",row.optBoolean("enabled",true))
 Text("Schedule a future catalogue version",style=MaterialTheme.typography.titleMedium)
 Text("Existing submissions and sealed history keep their original rules. Changes must start after today in Costa Rica.")
 Row { listOf("task","reward").forEach { value -> TextButton(onClick={kind=value;selected=null}) { Text(if(value=="task") "Duties and rules" else "Rewards") } } }
 val rows=if(kind=="reward") data.rows("reward_catalogue") else data.rows("task_definitions")+added
 if(kind=="task") OutlinedButton(enabled=enabled,onClick={ val row=JSONObject().put("catalogue_key","parent-duty-"+UUID.randomUUID().toString()).put("title","New duty").put("points",0).put("weekdays",JSONArray(listOf(0,1,2,3,4,5,6))).put("enabled",true);added=added+row;selected=row;title="New duty";points="0";due="";weekdays="0,1,2,3,4,5,6";available=true }) { Text("Add duty") }
 rows.forEach { row -> OutlinedButton(onClick={selected=row;val source=if(kind=="task") payload(row) else row;title=source.words("title");points=source.words(if(kind=="reward") "coinCost" else "points","");due=source.words("local_due_time","");weekdays=source.optJSONArray("weekdays")?.let { a -> (0 until a.length()).joinToString(",") { a.getInt(it).toString() } } ?: "";available=if(kind=="reward") row.words("sourceStatus")=="Available" else source.optBoolean("enabled",true)}) { Column { val source=drafts[key(row)] ?: row;Text((if(kind=="task") taskDisplayCopy(source).title else source.words("title","Reward"))+(if(drafts.containsKey(key(row))) " · edited" else ""));if(kind=="task") TaskDescriptionList(taskDisplayCopy(source).description) } } }
 DatePickerField(effective,{effective=it},"Effective date",enabled=enabled)
 selected?.let { row ->
  if(kind=="task") { Text(taskDisplayCopy(row).title);TaskDescriptionList(taskDisplayCopy(row).description) }
  OutlinedTextField(title,{title=it},label={Text("Title")})
  OutlinedTextField(points,{points=it},label={Text(if(kind=="reward") "Coin price" else "Duty points")})
  if(kind!="reward") { OutlinedTextField(due,{due=it},label={Text("Deadline HH:mm · leave empty if unspecified")});OutlinedTextField(weekdays,{weekdays=it},label={Text("Repeat days: Sunday 0 through Saturday 6, comma separated")}) }
  Row { Text(if(kind=="reward") "Available" else "Enabled"); Switch(available,{available=it}) }
  Button(enabled=enabled,onClick={
   try {
    require(title.isNotBlank());require((points.toIntOrNull() ?: -1)>=0)
    val edited=JSONObject().put("title",title.trim())
    if(kind=="reward") {
     require(ParentDate.parse(effective)>ParentDate.parse(data.words("server_local_date")))
     edited.put("coinCost",points.toInt()).put("sourceStatus",if(available) "Available" else "Unavailable").put("type",row.words("type","reward")).put("tier",row.words("tier",""))
     val prior=data.rows("catalogue_versions").maxByOrNull { it.words("created_at","")+it.words("id","") }
     propose("Save reward version effective $effective","save_catalogue_version",JSONObject().put("p_kind","reward").put("p_catalogue_key",key(row)).put("p_effective_from",effective).put("p_expected_version",prior?.words("id") ?: JSONObject.NULL).put("p_payload",edited))
    } else {
     require(due.isBlank() || Regex("([01][0-9]|2[0-3]):[0-5][0-9]").matches(due));val days=weekdays.split(',').map { it.trim().toInt() };require(days.isNotEmpty() && days.all { it in 0..6 })
     edited.put("catalogue_key",key(row)).put("points",points.toInt()).put("local_due_time",due.takeIf { it.isNotBlank() } ?: JSONObject.NULL).put("weekdays",JSONArray(days.distinct())).put("enabled",available)
     drafts=drafts+(key(row) to edited)
    }
    error=""
   } catch(e: Exception) { error="Check the title, amount, future date, deadline and repeat days." }
  }) { Text(if(kind=="reward") "Review future reward version" else "Apply to duty draft") }
 }
 if(kind=="task" && rows.isNotEmpty()) {
  val all=rows.map { payload(it) }
  val totals=(0..6).map { day -> all.filter { task -> task.optBoolean("enabled") && task.optJSONArray("weekdays")?.let { days -> (0 until days.length()).any { days.optInt(it)==day } }==true }.sumOf { it.optInt("points") } }
  Text("Draft daily totals",style=MaterialTheme.typography.titleSmall)
  Text(listOf("Sun","Mon","Tue","Wed","Thu","Fri","Sat").mapIndexed { i,label -> "$label ${totals[i]}" }.joinToString(" · "))
  Text("Each day must total 100 points. Apply each edited duty to the draft, then save the complete schedule together.")
  Button(enabled=enabled && drafts.isNotEmpty() && totals.all { it==100 },onClick={try {
   require(ParentDate.parse(effective)>ParentDate.parse(data.words("server_local_date")))
   val latest=data.rows("catalogue_versions").maxByOrNull { it.words("created_at","")+it.words("id","") }
   val preview=all.joinToString("\n") { task -> val days=task.optJSONArray("weekdays");val labels=listOf("Sun","Mon","Tue","Wed","Thu","Fri","Sat");val repeats=if(days==null) "" else (0 until days.length()).joinToString(", ") { labels[days.getInt(it)] };"${taskDisplayCopy(task).title} · ${task.optInt("points")} points · $repeats · due ${task.words("local_due_time","unspecified")} · ${if(task.optBoolean("enabled")) "enabled" else "archived"}" }
   propose("Save complete duty schedule effective $effective. All seven days total 100 points.\n$preview","save_task_catalogue",JSONObject().put("p_effective_from",effective).put("p_tasks",JSONArray(all)).put("p_expected_version",latest?.words("id") ?: JSONObject.NULL))
   error=""
  } catch(e: Exception) { error="Choose a future effective date." }}) { Text("Review complete future schedule") }
 }
 if(error.isNotBlank()) Text(error)
}
@Composable
private fun ParentAdjustments(data: JSONObject,date: String,teen: String,enabled: Boolean,propose: (String,String,JSONObject)->Unit) {
 var reason by remember(data) { mutableStateOf("") }
 var description by remember(data) { mutableStateOf("") }
 val savedNote=data.rows("reflection_notes").firstOrNull { it.words("local_date")==date }
 var reflection by remember(data,date) { mutableStateOf(savedNote?.words("text","") ?: "") }
 fun revision(day: String)=data.rows("day_summaries").firstOrNull { it.words("local_date")==day }?.let { it.optInt("edit_revision",it.optInt("revision",0)) } ?: 0
 fun originalDay(id: String)=data.rows("tasks").firstOrNull { it.words("id")==id }?.words("local_date",date) ?: date
 Text("Corrections and excused work",style=MaterialTheme.typography.titleMedium)
 Text("Use a reason for every correction. The service checks the current result revision and seal time. Excused points protect the result without earning XP or coins.")
 OutlinedTextField(reason,{reason=it.take(2000)},label={Text("Reason for this decision")})
 val ready=enabled && reason.isNotBlank()
 orderedTaskPresentation(data.rows("tasks")).forEach { row ->
  PetalSectionCard {
  val recorded=data.rows("occurrence_corrections").lastOrNull { it.words("occurrence_id")==row.words("id") }
  val decision=recorded?.words("outcome") ?: row.words("status")
  val decisionColor=petalStatusColor(petalStatusTone(decision))
  if(isOptionalTask(row)) PetalOptionalBadge()
  Text("${row.words("local_date")} · ${taskDisplayCopy(row).title} · $decision",style=MaterialTheme.typography.titleSmall,color=decisionColor)
  TaskDescriptionList(taskDisplayCopy(row,true).description)
  Text(formatParentTimestamp(recorded?.words("created_at","") ?: row.words("reviewed_at","")),style=MaterialTheme.typography.bodySmall,color=decisionColor)
  Text(recorded?.words("reason","") ?: row.words("review_note",""),style=MaterialTheme.typography.bodySmall,color=decisionColor)
  val args=JSONObject().put("p_occurrence_id",row.getString("id")).put("p_expected_revision",revision(row.words("local_date"))).put("p_reason",reason.trim())
  Row { listOf("approved" to "Credit", "rejected" to "Remove credit", "excused" to "Excuse").forEach { (outcome,label) -> TextButton(enabled=ready,onClick={propose("$label · ${taskDisplayCopy(row).title} · ${row.words("local_date")} · reason: $reason","correct_occurrence",JSONObject(args.toString()).put("p_outcome",outcome))}) { Text(label) } } }
 }
 }
 Text("Offer conversion bonus work",style=MaterialTheme.typography.titleMedium)
 Text("Bonus work can convert excused virtual points into actual points. It must be completed and approved before the original day seals. Conversion days do not receive the perfect-day doubling bonus.")
 OutlinedTextField(description,{description=it.take(2000)},label={Text("Bonus work to complete")})
 orderedTaskPresentation(data.rows("tasks")).filter { task -> data.rows("occurrence_corrections").lastOrNull { it.words("occurrence_id")==task.words("id") }?.words("outcome")=="excused" && data.rows("bonus_activities").none { it.words("occurrence_id")==task.words("id") } }.forEach { row ->
  PetalSectionCard {
  Text("${row.words("local_date")} · ${taskDisplayCopy(row).title}",style=MaterialTheme.typography.titleSmall)
  TaskDescriptionList(taskDisplayCopy(row).description)
  OutlinedButton(enabled=enabled && description.isNotBlank(),onClick={propose("Offer bonus for ${taskDisplayCopy(row).title} · ${row.words("local_date")} · $description","offer_bonus",JSONObject().put("p_occurrence_id",row.getString("id")).put("p_description",description.trim()).put("p_expected_revision",revision(row.words("local_date"))))}) { Text("Offer bonus · "+taskDisplayCopy(row).title) }
 }
 }
 data.rows("bonus_activities").forEach { row ->
  PetalSectionCard {
  val day=row.words("local_date",originalDay(row.words("occurrence_id")))
  Text("$day · ${row.words("description")} · ${row.words("points_snapshot")} points · ${row.words("status")}")
  if(row.words("status") in listOf("submitted","pending","offered","returned")) Row { listOf("approved" to "Approve", "returned" to "Return", "cancelled" to "Cancel").forEach { (outcome,label) -> TextButton(enabled=ready && (outcome=="cancelled" || row.words("status")=="submitted"),onClick={propose("$label bonus for $day · ${row.words("description")} · reason: $reason","review_bonus",JSONObject().put("p_bonus_id",row.getString("id")).put("p_outcome",outcome).put("p_expected_revision",revision(day)).put("p_reason",reason.trim()))}) { Text(label) } } }
 }
 }
 Text("Reverse a deduction",style=MaterialTheme.typography.titleMedium)
 data.rows("deductions").filter { entry -> data.rows("deduction_reversals").none { it.words("entry_id")==entry.words("id") } && !entry.optBoolean("reversed") && entry.isNull("reversed_at") }.forEach { row ->
  PetalSectionCard {
  Text("${row.words("local_date")} · ${row.words("points",row.words("magnitude"))} points",style=MaterialTheme.typography.titleSmall)
  OutlinedButton(enabled=ready,onClick={propose("Reverse ${row.words("points",row.words("magnitude"))}-point deduction · ${row.words("local_date")} · reason: $reason","reverse_deduction",JSONObject().put("p_entry_id",row.getString("id")).put("p_expected_revision",revision(row.words("local_date"))).put("p_reason",reason.trim()))}) { Text("Reverse deduction · ${row.words("local_date")} · ${row.words("points",row.words("magnitude"))} points") }
 }
 }
 Text("Resolve an appeal",style=MaterialTheme.typography.titleMedium)
 Text("Apply any justified correction above first. Resolving the appeal records your decision; it does not enter an arbitrary score.")
 data.rows("day_appeals").filter { it.words("status")=="requested" }.forEach { row ->
  PetalSectionCard {
  Text("${row.words("local_date")} · ${row.words("reason")}")
  Row { listOf("approved" to "Accept appeal", "rejected" to "Decline appeal").forEach { (outcome,label) -> TextButton(enabled=ready,onClick={propose("$label · ${row.words("local_date")} · reason: $reason","resolve_day_appeal",JSONObject().put("p_appeal_id",row.getString("id")).put("p_outcome",outcome).put("p_expected_revision",revision(row.words("local_date"))).put("p_reason",reason.trim()))}) { Text(label) } } }
 }
 }
 PetalSectionCard {
 Text("Parent reflection note · $date",style=MaterialTheme.typography.titleMedium)
 Text("The teen can read this note. Parents can edit it; it does not change points or private health information.")
 OutlinedTextField(reflection,{reflection=it.take(4000)},label={Text("Family reflection note")})
 Button(enabled=enabled,onClick={propose("Save shared reflection note for $date: $reflection","save_reflection_note",JSONObject().put("p_teen_id",teen).put("p_local_date",date).put("p_text",reflection.trim()).put("p_expected_version",savedNote?.optInt("version",0) ?: 0))}) { Text("Review reflection note") }
 }
}
internal class ParentDate private constructor(private val value: Calendar): Comparable<ParentDate> {
 val sundayDay: Int get()=value.get(Calendar.DAY_OF_WEEK)-1
 fun plusDays(days: Long)=copy().apply { value.add(Calendar.DAY_OF_MONTH,days.toInt()) }
 fun minusDays(days: Long)=plusDays(-days)
 fun plusMonths(months: Long)=copy().apply { value.add(Calendar.MONTH,months.toInt()) }
 fun withDayOfMonth(day: Int)=copy().apply { value.set(Calendar.DAY_OF_MONTH,day) }
 private fun copy()=ParentDate(value.clone() as Calendar)
 override fun compareTo(other: ParentDate)=value.timeInMillis.compareTo(other.value.timeInMillis)
 override fun toString()=format().format(value.time)
 companion object {
  private fun format()=SimpleDateFormat("yyyy-MM-dd",Locale.US).apply { timeZone=TimeZone.getTimeZone("America/Costa_Rica");isLenient=false }
  fun parse(text: String): ParentDate { require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(text));return ParentDate(Calendar.getInstance(TimeZone.getTimeZone("America/Costa_Rica")).apply { time=format().parse(text)!! }) }
  fun today()=parse(format().format(java.util.Date()))
 }
}

/** Calendar cells select a local Costa Rica day; the requested range stays Sunday-based. */
@Composable
internal fun ParentCalendar(date: String,period: String,enabled: Boolean,onSelect: (String)->Unit) {
 var month by remember { mutableStateOf(ParentDate.parse(date).withDayOfMonth(1)) }
 LaunchedEffect(date) { month=ParentDate.parse(date).withDayOfMonth(1) }
 val selected=ParentDate.parse(date)
 val from=when(period) { "Week"->selected.minusDays(selected.sundayDay.toLong());"Month"->selected.withDayOfMonth(1);else->selected }
 val to=when(period) { "Week"->from.plusDays(6);"Month"->from.plusMonths(1).minusDays(1);else->from }
 if(period=="Month") {
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
   TextButton(enabled=enabled,onClick={month=month.plusMonths(-12)}) { Text("Previous year") }
   Text(month.toString().take(4),style=MaterialTheme.typography.titleMedium)
   TextButton(enabled=enabled,onClick={month=month.plusMonths(12)}) { Text("Next year") }
  }
  val labels=java.text.DateFormatSymbols(Locale.US).shortMonths
  repeat(4) { row ->
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
    repeat(3) { column ->
     val index=row*3+column
     val value=month.toString().take(4)+"-"+(index+1).toString().padStart(2,'0')+"-01"
     FilterChip(selected=value.take(7)==date.take(7),enabled=enabled,onClick={onSelect(value)},label={Text(labels[index])},modifier=Modifier.weight(1f).heightIn(min=48.dp))
    }
   }
  }
  Text("Selected month: $from – $to",style=MaterialTheme.typography.bodySmall)
  TextButton(enabled=enabled,onClick={onSelect(ParentDate.today().toString())}) { Text("This month") }
  return
 }
 Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
  TextButton(enabled=enabled,onClick={month=month.plusMonths(-1)}) { Text("Previous") }
  Text(month.toString().take(7),style=MaterialTheme.typography.titleSmall)
  TextButton(enabled=enabled,onClick={month=month.plusMonths(1)}) { Text("Next") }
 }
 Row(Modifier.fillMaxWidth()) { listOf("S","M","T","W","T","F","S").forEach { Text(it,Modifier.weight(1f),textAlign=androidx.compose.ui.text.style.TextAlign.Center) } }
 val first=month.minusDays(month.sundayDay.toLong())
 repeat(6) { week ->
  Row(Modifier.fillMaxWidth()) {
   repeat(7) { weekday ->
    val day=first.plusDays((week*7+weekday).toLong())
    val highlighted=day>=from && day<=to
    Surface(modifier=Modifier.weight(1f),shape=RoundedCornerShape(10.dp),color=if(highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
     TextButton(enabled=enabled,onClick={onSelect(day.toString())},contentPadding=PaddingValues(0.dp),modifier=Modifier.heightIn(min=48.dp)) {
      Text(day.toString().takeLast(2).toInt().toString(),fontWeight=if(day.toString()==date) FontWeight.Bold else FontWeight.Normal,color=if(day.toString().take(7)==month.toString().take(7)) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
     }
    }
   }
  }
 }
 Text(if(period=="Day") "Selected day: $date" else "Selected ${period.lowercase()}: $from – $to",style=MaterialTheme.typography.bodySmall)
 TextButton(enabled=enabled,onClick={onSelect(ParentDate.today().toString())}) { Text("Today") }
}

@Composable
internal fun ParentPublicationMetrics(publicationPreview: JSONObject,dashboard:JSONObject,date:String) {
   listOf(
    Triple("Actual points",publicationPreview.words("actual_score"),MaterialTheme.colorScheme.primary),
    Triple("Today's Total Points",publicationPreview.words("protected_score"),MaterialTheme.colorScheme.primary),
    Triple("Remaining virtual",publicationPreview.words("virtual_remaining"),MaterialTheme.colorScheme.secondary),
    Triple("Expected XP",publicationPreview.words("earned_xp"),MaterialTheme.colorScheme.primary),
    Triple("Expected coins",publicationPreview.words("coins_earned"),MaterialTheme.colorScheme.primary),
    Triple("Deductions",publicationPreview.words("deduction_points","0"),MaterialTheme.colorScheme.error)
   ).chunked(2).forEach { metrics ->
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
     metrics.forEach { (label,value,tint) ->
      if(label=="Deductions") DeductionMetric(dashboard,date,Modifier.weight(1f),value)
      else PetalCard(modifier=Modifier.weight(1f),colors=CardDefaults.cardColors(containerColor=tint.copy(alpha=0.12f))) {
       Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text(label,style=MaterialTheme.typography.labelMedium,color=tint)
        Text(value,style=MaterialTheme.typography.headlineSmall,color=tint)
       }
      }
     }
    }
   }

}

@Composable
private fun ParentHistoryHeading(title:String,explanation:String) {
 var showExplanation by remember { mutableStateOf(false) }
 PetalCard(Modifier.fillMaxWidth().heightIn(min=56.dp).clickable(onClickLabel="About $title") { showExplanation=true }) {
  Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
   Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
   Text("ⓘ",style=MaterialTheme.typography.titleMedium)
  }
 }
 if(showExplanation) AlertDialog(onDismissRequest={showExplanation=false},title={Text(title)},
  text={Text(explanation)},confirmButton={TextButton(onClick={showExplanation=false}) { Text("Got it") }})
}

private val fixedDeductionLabels=listOf("dirty-lunchbag" to "Dirty lunchbag · 5", "torn-clothes" to "Torn clothes · 20", "instructions" to "Instructions not followed · 6", "shower-items" to "Shower items forgotten · 4", "messy-items" to "Messy items · 5")
private val deductionNames=fixedDeductionLabels.associate { it.first to it.second.substringBefore(" ·") }
internal data class DeductionLine(val name:String,val points:Int,val reversed:Boolean,val at:java.time.Instant?) {
 val time:String get()=at?.let { java.time.format.DateTimeFormatter.ofPattern("h:mm a",java.util.Locale.US)
  .withZone(java.time.ZoneId.of("America/Costa_Rica")).format(it) } ?: "Time unavailable"
}
internal fun deductionLines(data:JSONObject,date:String):List<DeductionLine> {
 val reversed=data.rows("deduction_reversals").map { it.optString("entry_id") }.toSet()
 return data.rows("deductions").filter { it.optString("local_date")==date }.map { row ->
  val key=row.words("deduction_key")
  DeductionLine(deductionNames[key] ?: key.replace('-',' '),row.optInt("points",row.optInt("magnitude")),
   row.optString("id") in reversed || row.optBoolean("reversed") || !row.isNull("reversed_at"),
   runCatching { java.time.OffsetDateTime.parse(row.getString("created_at")).toInstant() }.getOrNull())
 }.sortedByDescending { it.at }
}
@Composable private fun DeductionDetails(data:JSONObject,date:String) {
 val lines=deductionLines(data,date)
 if(lines.isEmpty()) Text("No deductions for this day.")
 lines.forEach { line ->
  PetalSectionCard {
   Text(line.name,style=MaterialTheme.typography.titleMedium)
   Text("${line.time} · −${line.points} pts"+if(line.reversed) " · Reversed" else "",
    color=if(line.reversed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
  }
 }
}
@Composable private fun DeductionMetric(data:JSONObject,date:String,modifier:Modifier,preview:String?=null) {
 var open by remember(date) { mutableStateOf(false) }
 val total=preview ?: deductionLines(data,date).filterNot { it.reversed }.sumOf { it.points }.toString()
 val tint=MaterialTheme.colorScheme.error
 PetalCard(onClick={open=true},modifier=modifier,colors=CardDefaults.cardColors(containerColor=tint.copy(alpha=.12f))) {
  Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
   Text("Deductions",style=MaterialTheme.typography.labelMedium,color=tint)
   Text("$total ›",style=MaterialTheme.typography.headlineSmall,color=tint)
  }
 }
 if(open) AlertDialog(onDismissRequest={open=false},title={Text("Deductions · $total pts")},
  text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
   Text(date)
   DeductionDetails(data,date)
  }},confirmButton={TextButton(onClick={open=false}) { Text("Close") }})
}
