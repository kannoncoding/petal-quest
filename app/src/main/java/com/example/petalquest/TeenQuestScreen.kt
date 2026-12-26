package com.example.petalquest

import com.petalquest.core.ui.petalAmbient
import com.petalquest.core.ui.petalArrival
import com.petalquest.core.ui.PetalCard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.petalquest.core.data.*
import com.petalquest.core.model.Membership
import com.petalquest.core.network.FamilyService
import com.petalquest.core.ui.QueuedSubmissions
import com.petalquest.core.ui.FamilyForegroundRefresh
import com.petalquest.core.ui.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private fun JSONArray.rows() = (0 until length()).map { getJSONObject(it) }
private fun JSONObject.rows(key: String) = optJSONArray(key)?.rows().orEmpty()
private fun JSONObject.value(key: String, fallback: String = "—") = optString(key).takeUnless { it.isBlank() || it == "null" } ?: fallback
private fun JSONObject.previousResult(day: String): JSONObject? {
 rows("day_summaries").firstOrNull { it.value("local_date")==day && it.value("status") in listOf("finalized","sealed") }?.let { return it }
 val archived=rows("tracker_history").firstOrNull { it.value("local_date")==day && !it.isNull("recorded_score") } ?: return null
 return JSONObject(archived.toString()).put("actual_score",archived.getInt("recorded_score"))
  .put("performance_label","Imported tracker result").put("earned_xp",JSONObject.NULL)
}
private val familyZone = TimeZone.getTimeZone("America/Costa_Rica")
private fun dateText(calendar: Calendar) = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone=familyZone }.format(calendar.time)
private fun dueDate(value:String):java.util.Date? = runCatching {
 SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX",Locale.US).parse(value.replace(Regex("\\.\\d+"),""))
}.getOrNull()
private fun dueLabel(value:String):String = dueDate(value)?.let { SimpleDateFormat("h:mm a",Locale.US).apply { timeZone=familyZone }.format(it) } ?: ""

/** Family-only server facts. Local intent never supplies scores or balances. */
@Composable
internal fun TeenQuestScreen(member: Membership, session: Session, service: FamilyService, token: suspend () -> String, localData: LocalData,
 accountContent: @Composable () -> Unit, developerContent: @Composable () -> Unit) {
 val scope=rememberCoroutineScope()
 val repository=remember(member.familyId,session.userId,session.endpointId,session.generation) { localData.family(session.userId,session.endpointId) }
 val submissions=remember(repository,service) { QueuedSubmissions(repository,service) }
 var snapshot by remember { mutableStateOf<JSONObject?>(null) }
 var taskReminderWarning by remember { mutableStateOf("") }
 var previousDayResult by remember { mutableStateOf<JSONObject?>(null) }
 var previousDayResultStale by remember { mutableStateOf(true) }
 var previousDayFailedAttitude by remember(session.generation,member.familyId,member.actorId) { mutableStateOf(false) }
 var pending by remember { mutableStateOf(emptyList<PendingOperation>()) }
 var busy by remember { mutableStateOf(false) }
 var refreshing by remember { mutableStateOf(false) }
 var rewardFreeze by remember(session.generation,member.familyId,member.actorId) { mutableStateOf<CoinFreeze?>(null) }
 var remindersRefresh by remember { mutableIntStateOf(0) }
 var rewardsRefresh by remember(session.generation,member.familyId,member.actorId) { mutableIntStateOf(0) }
 val actionLock=remember { Mutex() }
 var message by remember { mutableStateOf("") }
 var stale by remember { mutableStateOf(false) }
 var resumeRefreshPending by remember { mutableStateOf(false) }
 var materializePending by remember { mutableStateOf(true) }
 LaunchedEffect(session.generation) { com.petalquest.core.sync.FamilySync.get()?.refreshes?.collect { resumeRefreshPending=true } }
 val screenContext=androidx.compose.ui.platform.LocalContext.current
 var page by remember { mutableStateOf((screenContext as? MainActivity)?.intent?.getStringExtra("teen_ui_page")?.takeIf { it in listOf("Today","Quests","Reminders","Rewards") } ?: "Today") }
 androidx.activity.compose.BackHandler(enabled=page!="Today") { page="Today" }
 val scrolls=com.petalquest.core.ui.rememberPetalScrolls(session.generation,member.familyId,member.actorId)
 val contentScroll=scrolls(page)
 LaunchedEffect(page) { if(page=="Today") resumeRefreshPending=true }
 var range by remember { mutableStateOf("Week") }
 var familyToday by remember { mutableStateOf(dateText(Calendar.getInstance(familyZone))) }
 var anchor by remember { mutableStateOf(familyToday) }
 var selectedDay by remember { mutableStateOf("") }
 var schoolCreate by remember { mutableStateOf(false) }
 var weekly by remember { mutableStateOf(false) }
 var celebration by remember { mutableStateOf(0) }
 var outcomeDate by remember { mutableStateOf(dateText(Calendar.getInstance(familyZone))) }
 var outcomeReason by remember { mutableStateOf("") }
 var appealReason by remember { mutableStateOf("") }
 var achievementRequest by remember { mutableStateOf<JSONObject?>(null) }
 var questRequest by remember { mutableStateOf<JSONObject?>(null) }
 fun checkFamilyDate() {
  val next=dateText(Calendar.getInstance(familyZone))
  if(next!=familyToday) {
   val previous=familyToday;familyToday=next
   if(page in listOf("Today","Quests") || anchor==previous) anchor=next
   questRequest=null;previousDayResult=null;previousDayResultStale=true;previousDayFailedAttitude=false
   stale=true;resumeRefreshPending=true
  }
 }
 LaunchedEffect(session.generation) { while(true) { checkFamilyDate();delay(30_000L) } }
 val achievementsAnchor=remember { BringIntoViewRequester() }
 val notificationContext=androidx.compose.ui.platform.LocalContext.current
 LaunchedEffect(session.generation,member) {
  val activity=notificationContext as? MainActivity
  val intent=activity?.intent
  if(intent?.data?.scheme !in setOf("petalquest","petalquest-reminder")) return@LaunchedEffect
  val currentAccess=withContext(Dispatchers.IO) { runCatching {
   service.memberships(token(),session.userId).any { it.active && it.userId==member.userId && it.familyId==member.familyId && it.actorId==member.actorId && it.role=="teen" } && localData.sessionStore().read()?.generation==session.generation
  }.getOrDefault(false) }
  if(!currentAccess) return@LaunchedEffect
  val bridge=(activity?.application as? PetalApplication)?.reminders
  val reminderAllowed=withContext(Dispatchers.IO) {
   bridge?.ownershipFor(member)?.let { bridge.runtime.isCurrentOwnership(it,intent?.getStringExtra("reminder_owner")) } == true
  }
  val familyAllowed=intent?.getStringExtra("family_session")==session.generation && intent.getStringExtra("family_id")==member.familyId
  if(!reminderAllowed && !familyAllowed) return@LaunchedEffect
  val route=teenNotificationRoute(
   destination=if(reminderAllowed) intent?.getStringExtra("reminder_destination") else intent?.getStringExtra("family_destination"),
   localDate=if(reminderAllowed) intent?.getStringExtra("reminder_date") else intent?.getStringExtra("family_date"),
   today=dateText(Calendar.getInstance(familyZone)),localReminder=reminderAllowed
  ) ?: return@LaunchedEffect
  page=route.page
  if(route.historyDate!=null) { anchor=route.historyDate;selectedDay=route.historyDate;range="Day" }
  else if(route.page=="Quests") { anchor=route.questDate ?: dateText(Calendar.getInstance(familyZone));range="Week";weekly=route.questDate!=null }
  resumeRefreshPending=true
 }
 fun bounds(): Pair<String,String> {
  val cal=Calendar.getInstance(familyZone).apply { time=SimpleDateFormat("yyyy-MM-dd",Locale.US).apply { timeZone=familyZone }.parse(anchor)!! }
  when(range) { "Week" -> cal.add(Calendar.DATE,-(cal.get(Calendar.DAY_OF_WEEK)-Calendar.SUNDAY)); "Month" -> cal.set(Calendar.DAY_OF_MONTH,1) }
  val from=dateText(cal)
  when(range) { "Week" -> cal.add(Calendar.DATE,6); "Month" -> cal.set(Calendar.DAY_OF_MONTH,cal.getActualMaximum(Calendar.DAY_OF_MONTH)) }
  return from to dateText(cal)
 }
 val levelPanel=remember(session.generation,member.familyId,member.actorId) {
  LevelPanelState("${session.endpointId}:${session.userId}:${member.familyId}:${member.actorId}",
   (screenContext.applicationContext as? PetalApplication)?.levelVisits ?: LevelVisits())
 }
 suspend fun refreshLevel() {
  val visit=levelPanel.visits.visit
  try {
   val args=JSONObject().put("p_family_id",member.familyId).put("p_teen_id",member.actorId)
   levelPanel.data=service.rpc("get_adventure_levels",token(),args).teenLevel(member)
   levelPanel.failed=false
   levelPanel.loadedVisit=visit
  } catch(cancel:CancellationException) { throw cancel }
  catch(_:Exception) { levelPanel.failed=true }
 }
 suspend fun load() {
  // A sealed level reward may change the balance returned by the dashboard.
  refreshLevel()
  val (from,to)=bounds()
  val remote=service.rpc("get_teen_dashboard",token(),JSONObject().put("p_from",from).put("p_to",to))
  check(remote.value("family_id")==member.familyId && remote.value("teen_id")==member.actorId) { "Family access changed. Reconnect to your family." }
  try {
   val reminders=service.rpc("list_task_reminders",token(),JSONObject().put("p_family_id",member.familyId).put("p_teen_id",member.actorId).put("p_from",from).put("p_to",to))
   check(reminders.value("family_id")==member.familyId && reminders.value("teen_id")==member.actorId) { "Family access changed." }
   val rows=reminders.rows("task_reminders")
   check(rows.all { it.value("family_id")==member.familyId && it.value("teen_id")==member.actorId }) { "Family access changed." }
   remote.put("task_reminders",JSONArray(rows))
   taskReminderWarning=""
  } catch(e:CancellationException) { throw e }
  catch(_:Exception) { taskReminderWarning="Parent reminders could not be refreshed. Refresh to check again." }
  if(page=="Today") {
   val yesterday=Calendar.getInstance(familyZone).apply { add(Calendar.DATE,-1) }.let(::dateText)
   val cacheKey=member.familyId+":"+member.actorId+":previous-result:"+yesterday
   try {
    val resultSource=if(yesterday>=from && yesterday<=to) remote else service.rpc("get_teen_dashboard",token(),JSONObject().put("p_from",yesterday).put("p_to",yesterday))
    check(resultSource.value("family_id")==member.familyId && resultSource.value("teen_id")==member.actorId) { "Family access changed." }
    previousDayFailedAttitude=failedAttitude(resultSource.rows("day_summaries").firstOrNull { it.value("local_date")==yesterday })
    previousDayResult=resultSource.previousResult(yesterday)?.let { JSONObject(it.toString()).put("main_completed",com.petalquest.core.ui.mainQuestCount(resultSource,yesterday)) }
    previousDayResultStale=false
    withContext(Dispatchers.IO) { repository.cacheRemoteSnapshot(FamilyRepository.CacheKind.QUESTS,cacheKey,JSONObject().put("result",previousDayResult ?: JSONObject.NULL).put("failed_attitude",previousDayFailedAttitude).toString()) }
   } catch(e:CancellationException) { throw e }
   catch(_:Exception) {
    previousDayResultStale=true
    previousDayFailedAttitude=false
    val savedPrevious=withContext(Dispatchers.IO) { repository.cached(FamilyRepository.CacheKind.QUESTS,cacheKey)?.let { JSONObject(it.canonicalPayload) } }
    previousDayResult=savedPrevious?.optJSONObject("result")
    previousDayFailedAttitude=savedPrevious?.optBoolean("failed_attitude",false) ?: false
   }
  }
  var newlyApproved=false
  withContext(Dispatchers.IO) {
   remote.rows("tasks").forEach { task ->
    val marker=member.familyId+":approval:"+task.value("id")
    val previous=repository.cached(FamilyRepository.CacheKind.REVIEWS,marker)?.let { JSONObject(it.canonicalPayload) }
    if(previous!=null && previous.value("status")!="approved" && task.value("status")=="approved") newlyApproved=true
    repository.cacheRemoteSnapshot(FamilyRepository.CacheKind.REVIEWS,marker,JSONObject().put("status",task.value("status")).toString())
   }
  }
  if(newlyApproved) celebration++
  snapshot=remote;stale=false;rewardsRefresh++
  com.petalquest.core.sync.FamilySync.get()?.acceptRoutineSnapshot(member,remote)
  withContext(Dispatchers.IO) { repository.cacheRemoteSnapshot(FamilyRepository.CacheKind.QUESTS,member.familyId+":"+from+":"+to,remote.toString()); pending=repository.pending() }
 }
 // A confirmed read must never schedule another sync: sync signals request reads themselves.
 fun action(syncAfter:Boolean=false,refreshOnly:Boolean=false,block:suspend () -> Unit) {
  if(busy || refreshOnly && refreshing) return
  if(refreshOnly) refreshing=true else busy=true
  scope.launch {
   try { actionLock.withLock { message="";block() } }
   catch(e:CancellationException) { throw e }
   catch(e:Exception) { stale=true;message=e.message ?: "No change confirmed. Retry when connected." }
   finally {
    try { pending=withContext(Dispatchers.IO) { repository.pending() } }
    catch(e:CancellationException) { throw e }
    catch(_:Exception) { stale=true }
    finally {
     // Queue recovery belongs to mutations, including an interrupted send.
     if(syncAfter) com.petalquest.core.sync.FamilySync.get()?.kick()
     if(refreshOnly) refreshing=false else busy=false
    }
   }
  }
 }
 FamilyForegroundRefresh(onBackground={stale=true},onReturn={checkFamilyDate();stale=true;resumeRefreshPending=true;rewardsRefresh++})
 LaunchedEffect(resumeRefreshPending,busy,refreshing) {
  if(resumeRefreshPending && !busy && !refreshing) {
   resumeRefreshPending=false
   action(refreshOnly=true) {
    if(materializePending) {
     materializePending=false
     try { service.rpc("materialize_teen_tasks",token(),JSONObject()) }
     catch(e:CancellationException) { throw e } catch(e:Exception) { materializePending=true;refreshLevel();throw e }
    }
    load()
   }
  }
 }
 suspend fun dispatch(op:PendingOperation) {
  if(op.status.startsWith("needs_review")) withContext(Dispatchers.IO) { repository.reviewForExplicitRetry(op.requestId) }
  if(op.kind==FamilyRepository.OperationKind.QUEST_SUBMIT.name) { submissions.retry(op,token());return }
  val payload=JSONObject(op.canonicalPayload)
  if(op.kind==FamilyRepository.OperationKind.BONUS_SUBMIT.name) {
   withContext(Dispatchers.IO) { repository.markDispatched(op.requestId) }
   val result=service.rpc("submit_bonus",token(),JSONObject().put("p_bonus_id",payload.getString("bonus_id")).put("p_request_id",op.requestId))
   check(result.value("request_id")==op.requestId) { "Bonus response not reconciled. Completion remains pending send." }
   withContext(Dispatchers.IO) { repository.acknowledgeServerResult(op.requestId) };return
  }
  if(op.kind==FamilyRepository.OperationKind.DAY_APPEAL_REQUEST.name) {
   withContext(Dispatchers.IO) { repository.markDispatched(op.requestId) }
   val result=service.rpc("request_day_appeal",token(),JSONObject().put("p_request_id",op.requestId).put("p_local_date",payload.getString("local_date")).put("p_reason",payload.getString("reason")))
   check(result.value("request_id")==op.requestId) { "Appeal response not reconciled. Request remains pending send." }
   withContext(Dispatchers.IO) { repository.acknowledgeServerResult(op.requestId) }
   return
  }
  if(op.kind==FamilyRepository.OperationKind.EXTRA_OUTCOME_REQUEST.name) {
   withContext(Dispatchers.IO) { repository.markDispatched(op.requestId) }
   val args=JSONObject().put("p_request_id",op.requestId)
   listOf("kind","outcome_key","target_date","reason").forEach { args.put("p_"+it,payload.getString(it)) }
   val result=service.rpc("request_extra_outcome",token(),args)
   check(result.value("request_id")==op.requestId) { "Response not reconciled. Request remains pending send." }
   withContext(Dispatchers.IO) { repository.acknowledgeServerResult(op.requestId) }
   return
  }
  val cancel=op.kind==FamilyRepository.OperationKind.REWARD_CANCEL.name
  check(cancel || op.kind==FamilyRepository.OperationKind.REWARD_REQUEST.name)
  withContext(Dispatchers.IO) { repository.markDispatched(op.requestId) }
  val result=service.rpc(if(cancel) "cancel_reward_request" else "request_reward",token(),JSONObject().put("p_request_id",op.requestId).put(if(cancel) "p_reward_request_id" else "p_reward_key",payload.getString(if(cancel) "reward_request_id" else "reward_id")))
  check(result.value("request_id")==op.requestId) { "Response not reconciled. Request remains pending send." }
  withContext(Dispatchers.IO) { repository.acknowledgeServerResult(op.requestId) }
 }
 LaunchedEffect(anchor,range) {
  materializePending=true
  try { actionLock.withLock {
   val (from,to)=bounds()
   val yesterday=Calendar.getInstance(familyZone).apply { add(Calendar.DATE,-1) }.let(::dateText)
   previousDayFailedAttitude=false
   val savedPrevious=withContext(Dispatchers.IO) { repository.cached(FamilyRepository.CacheKind.QUESTS,member.familyId+":"+member.actorId+":previous-result:"+yesterday)?.let { JSONObject(it.canonicalPayload) } }
   previousDayResult=savedPrevious?.optJSONObject("result");previousDayResultStale=true
   previousDayFailedAttitude=savedPrevious?.optBoolean("failed_attitude",false) ?: false
   snapshot=withContext(Dispatchers.IO) { pending=repository.pending(); repository.cached(FamilyRepository.CacheKind.QUESTS,member.familyId+":"+from+":"+to)?.let { JSONObject(it.canonicalPayload) } }; stale=snapshot!=null
  }
  } catch(cancel:CancellationException) { throw cancel } catch(_:Exception) { stale=true;message="Saved quests could not be loaded. Connecting to refresh; queued work is kept." }
  resumeRefreshPending=true
 }
 val titles=mapOf("Today" to "Your adventure", "Quests" to "Your quests", "School" to "School pendings", "Rewards" to "Your reward chest", "History" to "Your progress", "Settings" to "Your settings", "Reminders" to "Your reminders")
 val context=androidx.compose.ui.platform.LocalContext.current
 fun openCycle(controls:Boolean=false) { context.startActivity(android.content.Intent(context,com.example.petalquest.health.PrivateCycleActivity::class.java).putExtra("petal_cycle_controls",controls)) }
 Column(Modifier.fillMaxSize().petalAmbient()) {
  PetalScreenHeader(title=titles[page] ?: "Your adventure",eyebrow=when(page) { "Rewards" -> "SMALL WINS ADD UP"; "Settings" -> "PRIVATE, CALM AND IN YOUR CONTROL"; else -> if(stale) "SAVED ON THIS PHONE" else "ONE STEP AT A TIME" },trailing={
   if(page=="Today") FilledTonalIconButton(onClick={page="Settings"},shape=MaterialTheme.shapes.medium,modifier=Modifier.size(48.dp)) { Icon(painterResource(com.petalquest.core.ui.R.drawable.pq_gear),contentDescription="Settings",modifier=Modifier.size(24.dp)) }
   else if(page=="Settings") TextButton(onClick={page="Today"}) { Text("Done") }
  })
  Column(Modifier.weight(1f).fillMaxWidth().petalArrival(page).verticalScroll(contentScroll).padding(horizontal=24.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
  Box(Modifier.fillMaxWidth().height(4.dp)) { if(busy || refreshing) LinearProgressIndicator(Modifier.fillMaxWidth()) }
  if(stale || resumeRefreshPending) Text("Saved view · refresh to check for updates",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  if(message.isNotBlank()) PetalSectionCard { Text(message) }
  if(page=="Today") snapshot?.let { TeenTodayProgressCard(todayProgress(it,pending,familyToday),savedView=stale || resumeRefreshPending) }
  key(levelPanel) {
   TeenLevelPanel(levelPanel,page=="Today") { resumeRefreshPending=true }
  }
  if(page=="Today") {
   val confirmedCoins=snapshot?.optJSONObject("balance")?.value("available_coins","")?.toLongOrNull()
   PetalCoinBalance("Available coins",confirmedCoins) { page="Rewards" }
  }
  if(page=="Rewards") {
   val queuedQuestIds=pending.filter { it.kind=="QUEST_SUBMIT" && !it.status.startsWith("needs_review") }.mapNotNull { runCatching { JSONObject(it.canonicalPayload).getString("occurrence_id") }.getOrNull() }.toSet()
   TeenRewardsScreen(member,session,service,localData,token,rewardsRefresh,privilegeQuestsRemaining(snapshot,familyToday,stale || resumeRefreshPending,queuedQuestIds)) { rewardFreeze=it }
  }
  if(page=="Rewards") snapshot?.optJSONObject("balance")?.let { balance ->
   FrozenCoinsOverlay(if(stale || resumeRefreshPending) null else rewardFreeze) { _ ->
   PetalSectionCard(title=if(page=="Rewards") "AVAILABLE TO SPEND" else "YOUR GARDEN") {
   val confirmedCoins=balance.value("available_coins","").toLongOrNull()
   if(androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.3f) {
    Text("${balance.value("available_coins")} coins",style=MaterialTheme.typography.headlineMedium,color=MaterialTheme.colorScheme.primary)
    confirmedCoins?.let { PetalCoinRankArt(it,Modifier.fillMaxWidth().height(160.dp)) }
   } else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
    Text("${balance.value("available_coins")} coins",style=MaterialTheme.typography.headlineMedium,color=MaterialTheme.colorScheme.primary,modifier=Modifier.weight(1f))
    confirmedCoins?.let { PetalCoinRankArt(it,Modifier.size(120.dp)) }
   }
   Text("${balance.value("earned_xp")} lifetime earned XP",style=MaterialTheme.typography.bodySmall)
   Text("Coin rank: ${confirmedCoins?.let(::trackerCoinRank) ?: "Awaiting confirmed balance"}",style=MaterialTheme.typography.titleSmall)
   Text("Requests are free. Coins are charged once when a parent approves. Spending can change your coin rank; earned XP history stays.")
   if(balance.optLong("available_coins")<0) Text("Your coin balance has debt from a corrected result. New earnings repay it. Reward approvals pause until the debt is repaid.")
   }
  }
  }
  if(pending.isNotEmpty() && page !in listOf("Settings","Reminders")) {
   PetalSectionCard {
   Text("Pending send · ${pending.size}",style=MaterialTheme.typography.titleMedium)
   Text("Saved on this device. These requests have no confirmed review or earnings yet.")
   pending.forEach { op ->
    val payload=JSONObject(op.canonicalPayload)
    val subject=when(op.kind) {
     "QUEST_SUBMIT" -> snapshot?.rows("tasks")?.firstOrNull { it.value("id")==payload.value("occurrence_id") }?.let { taskDisplayCopy(it).title } ?: "Task completion"
     "EXTRA_OUTCOME_REQUEST" -> "${payload.value("kind")} · ${payload.value("target_date")}"
     "REWARD_CANCEL" -> "Reward cancellation"
     "BONUS_SUBMIT" -> "Bonus completion"
     "DAY_APPEAL_REQUEST" -> "Result appeal · ${payload.value("local_date")}"
     else -> "Reward request"
    }
    Text(subject)
    if(op.status.startsWith("needs_review")) Text("Service rejected this request. Refresh and review it before retrying.")
    OutlinedButton(shape=MaterialTheme.shapes.medium,enabled=!busy,onClick={action(syncAfter=true) { dispatch(op);load() }}) { Text("Retry this request") }
   }
   }
  }
  val data=snapshot
  if(page=="Settings") {
   Image(painterResource(com.petalquest.core.ui.R.drawable.pq_privacy),null,Modifier.size(24.dp),colorFilter=androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant))
   PetalSectionCard(title="Appearance & accessibility") { AppearanceSettings(); Text("English · large text follows your phone settings."); CompanionMotionSettings() }
   com.petalquest.core.ui.ScreenCaptureSettings()
   PetalSectionCard(title="Private notifications") { Text("Family updates use discreet previews. Health details stay out of routine notifications.");TeenPushSetup() }
   PetalSectionCard(title="Family time") { Text("America/Costa_Rica");Text("Week starts Sunday at 00:00") }
   Button(shape=MaterialTheme.shapes.medium,onClick={page="Reminders"},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("Manage personal reminders") }
   PetalSectionCard(title="Family access") { Box(Modifier.fillMaxWidth().height(440.dp)) { accountContent() } }
   Button(shape=MaterialTheme.shapes.medium,onClick={openCycle(true)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("Cycle controls settings") }
   PetalSectionCard(title="Keep everything up to date") {
    Button(enabled=!busy && !refreshing,onClick={remindersRefresh++;action(refreshOnly=true) { load() }},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(if(refreshing) "Refreshing…" else "Refresh") }
   }
   developerContent()
  } else if(page=="Reminders") {
   PetalSectionCard(title="Your Reminders") { (context.applicationContext as? PetalApplication)?.let { com.petalquest.core.reminders.Phase10ReminderPanel(it.reminders,member,buttonLabel="Add a reminder") } }
   com.petalquest.core.ui.ReminderReviewScreen(member,member.actorId,session,service,token,familyToday,snapshot?.rows("assigned_routines").orEmpty(),compactTeen=true,externalRefreshToken=remindersRefresh)
   PetalSectionCard(title="High School Reminders") { Button(onClick={schoolCreate=true;page="School"},modifier=Modifier.fillMaxWidth()) { Text("Add a High School Reminder") } }

  } else if(data==null) Text("Connect to load your tasks and confirmed rewards.")
  else when(page) {
   "Today" -> {
    if(taskReminderWarning.isNotBlank()) Text(taskReminderWarning,color=petalStatusColor(PetalStatusTone.Returned))
    val today=familyToday

    val result=previousDayResult
    TeenPushSetup(compact=true,showStatus=false)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) { Text("Today's quests",style=MaterialTheme.typography.titleMedium);TextButton(onClick={page="Quests";weekly=false;range="Week";anchor=today}) { Text("View all") } }
    val todayTasks=data.rows("tasks").filter { it.value("local_date")==today }
    trackerOrderedTasks(todayTasks).filter { teenTaskActionable(it,data.rows("occurrence_corrections"),pending) }.take(2).forEach { task ->
     val copy=taskDisplayCopy(task)
     val title=copy.title
     TeenTaskSummary(title,dueLabel(task.value("due_at")).takeIf { it.isNotBlank() }?.let { "Due $it" } ?: "",teenTaskStatus(task,data.rows("occurrence_corrections")).replace('_',' '),task.value("points_snapshot"),optional=isOptionalTask(task),description=copy.description,iconRes=if(title.contains("study",true) || title.contains("homework",true)) com.petalquest.core.ui.R.drawable.pq_learning else com.petalquest.core.ui.R.drawable.pq_routine) { TaskReminderCards(data.rows("task_reminders"),task.value("id",task.value("occurrence_id")));TextButton(onClick={questRequest=task}) { Text("Open quest") } }
    }
    if(todayTasks.isEmpty()) Text("Your quests will appear here once your family schedule is ready.")
    TeenTodayResultCard(result?.value("performance_label") ?: "A new day awaits",result?.optInt("actual_score"),result?.value("earned_xp"),celebration,imported=result?.value("origin")=="tracker_archive",portraitScore=result?.let(::teenPortraitScore),crying=previousDayFailedAttitude || failedAttitude(result),completed=result?.optInt("main_completed",-1)?.takeIf { it>=0 })
    if(previousDayResultStale) Text("Yesterday's result is a saved view. Refresh when connected to check for updates.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)

    Button(shape=MaterialTheme.shapes.medium,onClick={schoolCreate=false;page="School"},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("School pendings") }
    Button(shape=MaterialTheme.shapes.medium,onClick={page="History";range="Day";anchor=today;selectedDay=today},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("History Review") }
   }
   "School" -> com.petalquest.core.ui.SchoolChecklistScreen(member,member.actorId,session,service,token,compactTeen=true,externalRefreshToken=remindersRefresh,initialCreate=schoolCreate)
   "Quests" -> {
    if(taskReminderWarning.isNotBlank()) Text(taskReminderWarning,color=petalStatusColor(PetalStatusTone.Returned))
    val today=familyToday
    val questDate=if(weekly) anchor else today
    val tasks=trackerOrderedTasks(data.rows("tasks").filter { it.value("local_date")==questDate })
    val approved=tasks.filter { teenTaskStatus(it,data.rows("occurrence_corrections"))=="approved" }
    var showApproved by remember { mutableStateOf(false) }
    PetalCard(onClick={showApproved=true},modifier=Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) { Text(if(questDate==today) "Today's scored quests" else "Scored quests · $questDate",style=MaterialTheme.typography.titleLarge);Text("${approved.size}/${tasks.size}",style=MaterialTheme.typography.displaySmall) } }
    if(showApproved) AlertDialog(onDismissRequest={showApproved=false},title={Text("Approved quests")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
     if(approved.isEmpty()) Text("No approved quests yet.")
     approved.forEach { task -> TeenQuestCard(task,data.rows("occurrence_corrections"),data.rows("task_reminders"),pending,busy) { questRequest=task } }
    }},confirmButton={TextButton(onClick={showApproved=false}) { Text("Done") }})
    TeenQuestHeading("Main Quests",TeenQuestSectionKind.Main)
    tasks.filter { !isOptionalTask(it) }.forEach { task -> TeenQuestCard(task,data.rows("occurrence_corrections"),data.rows("task_reminders"),pending,busy) { questRequest=task } }
    Button(onClick={schoolCreate=false;page="School"},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("High School Quests") }
    TeenQuestHeading("Secondary Quests",TeenQuestSectionKind.Secondary)
    tasks.filter { isOptionalTask(it) }.forEach { task -> TeenQuestCard(task,data.rows("occurrence_corrections"),data.rows("task_reminders"),pending,busy) { questRequest=task } }
    data.rows("reflection_notes").filter { it.value("local_date")==questDate }.forEach { reflection -> Text(reflection.value("text","")) }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(achievementsAnchor),verticalArrangement=Arrangement.spacedBy(12.dp)) {
     TeenQuestHeading("Special Achievements",TeenQuestSectionKind.Achievement)
     data.rows("achievements").forEach { achievement ->
      val queued=pending.any { it.kind=="EXTRA_OUTCOME_REQUEST" && JSONObject(it.canonicalPayload).value("outcome_key")==achievement.value("id") }
      PetalCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
       Text(achievement.value("title"),style=MaterialTheme.typography.titleMedium)
       Text("${achievement.value("xp")} XP",style=MaterialTheme.typography.labelLarge)
       achievement.value("sourceCondition","").takeIf { it.isNotBlank() }?.let { Text(it,style=MaterialTheme.typography.bodyMedium) }
       OutlinedButton(shape=MaterialTheme.shapes.medium,enabled=!busy && !queued,onClick={outcomeDate=today;outcomeReason="";achievementRequest=achievement}) { Text(if(queued) "Request saved · pending send" else "Request achievement") }
       data.rows("extra_outcome_requests").filter { it.value("outcome_key")==achievement.value("id") }.takeLast(2).forEach { request -> Text("${request.value("target_date")} · ${request.value("status").replace('_',' ')}",style=MaterialTheme.typography.bodySmall) }
      } }
     }
     if(data.rows("achievements").isEmpty()) Text("No special achievements available yet.")
    }
    achievementRequest?.let { achievement ->
     AlertDialog(onDismissRequest={if(!busy) achievementRequest=null},title={Text(achievement.value("title"))},text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
      Text("A parent reviews this request before any award is granted.")
      OutlinedTextField(outcomeDate,{outcomeDate=it},label={Text("Achievement date · YYYY-MM-DD")},singleLine=true)
      OutlinedTextField(outcomeReason,{outcomeReason=it.take(1000)},label={Text("Tell your parent about it · optional")})
     }},confirmButton={TextButton(enabled=!busy && runCatching { java.time.LocalDate.parse(outcomeDate) }.isSuccess,onClick={action(syncAfter=true) {
      val op=withContext(Dispatchers.IO) { repository.enqueue(FamilyRepository.OperationKind.EXTRA_OUTCOME_REQUEST,JSONObject().put("kind","achievement").put("outcome_key",achievement.value("id")).put("target_date",outcomeDate).put("reason",outcomeReason.trim()).toString()) }
      achievementRequest=null;dispatch(op);load()
     }}) { Text("Send request") }},dismissButton={TextButton(enabled=!busy,onClick={achievementRequest=null}) { Text("Cancel") }})
    }
   }
   "Rewards" -> {
    var rewardSection by remember { mutableStateOf("Shop") }
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Shop","Requests","Cash & privileges").forEach { section -> FilterChip(selected=rewardSection==section,onClick={rewardSection=section},label={Text(section)},modifier=Modifier.heightIn(min=48.dp)) } }
    if(rewardSection=="Shop") {
    Text("Choose your next reward",style=MaterialTheme.typography.titleMedium)
    data.rows("reward_catalogue").forEach { reward ->
     val id=reward.value("id");val queued=pending.any { it.kind=="REWARD_REQUEST" && JSONObject(it.canonicalPayload).value("reward_id")==id }
     val price=rewardPrice(reward)
     val coins=rewardLong(data.optJSONObject("balance")?.opt("available_coins"))
     val available=rewardAvailable(reward)
     val affordable=!stale && available && price!=null && coins!=null && coins>=price
     FrozenCoinsOverlay(if(stale || resumeRefreshPending) null else rewardFreeze) { spendable ->
     PetalCard(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=if(affordable) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) { Column(Modifier.padding(14.dp)) {
      val rewardTitle=reward.value("title")
      if(rewardTitle.contains("movie",true)) Image(painterResource(com.petalquest.core.ui.R.drawable.pq_movie),null,Modifier.size(24.dp),colorFilter=androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant))
      else if(rewardTitle.contains("outing",true) || rewardTitle.contains("adventure",true)) Image(painterResource(com.petalquest.core.ui.R.drawable.pq_adventure),null,Modifier.size(24.dp),colorFilter=androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant))
      Text(reward.value("title"),style=MaterialTheme.typography.titleMedium)
      Text("${reward.value("coinCost",reward.value("coin_cost"))} coins · ${reward.value("type")} · ${reward.value("tier")}")
      Text(when { !available -> "Unavailable"; stale || price==null || coins==null -> "Refresh to check affordability"; affordable -> "Affordable"; else -> "${price-coins} more coins to go" })
      Button(shape=MaterialTheme.shapes.medium,enabled=spendable && !busy && !queued && available,onClick={action(syncAfter=true) {
       val op=withContext(Dispatchers.IO) { repository.enqueue(FamilyRepository.OperationKind.REWARD_REQUEST,JSONObject().put("reward_id",id).toString()) };dispatch(op);load()
      }}) { Text(if(queued) "Pending send" else "Request reward · free") }
     } }
    }
    }
    }
    if(rewardSection=="Requests") {
    Text("Your reward requests",style=MaterialTheme.typography.titleLarge)
    data.rows("reward_requests").forEach { request ->
     Text("${request.value("title_snapshot",request.value("reward_key"))} · ${request.value("status")} · saved price ${request.value("coin_cost_snapshot",request.value("price_snapshot"))}")
     if(request.value("status") in listOf("requested","pending")) OutlinedButton(shape=MaterialTheme.shapes.medium,enabled=!busy,onClick={action(syncAfter=true) {
      val id=request.getString("id")
      val op=withContext(Dispatchers.IO) { repository.pending().firstOrNull { it.kind=="REWARD_CANCEL" && JSONObject(it.canonicalPayload).value("reward_request_id")==id } ?: repository.enqueue(FamilyRepository.OperationKind.REWARD_CANCEL,JSONObject().put("reward_request_id",id).toString()) };dispatch(op);load()
     }}) { Text("Cancel request · free before approval") }
    }
    if(data.rows("reward_requests").isEmpty()) Text("No reward requests yet. Choose something in the shop when you're ready.")
    }
    if(rewardSection=="Cash & privileges") {
    Text("Cash & privileges",style=MaterialTheme.typography.titleLarge)
    Text("Ask a parent to confirm cash or a privilege. Special achievements are at the bottom of Quests. A request does not grant coins, cash or access.")
    Text("A parent confirms eligibility and any cash amount. Your daily result remains separate.")
    OutlinedTextField(outcomeDate,{outcomeDate=it},label={Text("Request date · YYYY-MM-DD")},singleLine=true)
    OutlinedTextField(outcomeReason,{outcomeReason=it.take(1000)},label={Text("Reason for parent review · optional")})
    val outcomes=data.optJSONObject("outcome_catalogue")?.rows("cash").orEmpty().map { "cash" to it } +
     data.optJSONObject("outcome_catalogue")?.rows("privileges").orEmpty().map { "privilege" to JSONObject(it.toString()).apply { when (optString("id")) { "privilege-001" -> put("title","WhatsApp +15 min"); "privilege-003" -> put("title","TV 30 min"); "privilege-009" -> put("title","YouTube Music 30 min"); "privilege-010" -> put("title","YouTube 15 min") } } }
    outcomes.forEach { (kind,item) ->
     val id=item.value("id")
     val queued=pending.any { it.kind=="EXTRA_OUTCOME_REQUEST" && JSONObject(it.canonicalPayload).let { payload -> payload.value("outcome_key")==id && payload.value("target_date")==outcomeDate } }
     PetalCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
      Text(item.value("title"),style=MaterialTheme.typography.titleMedium)
      if(kind=="achievement") Text("${item.value("xp")} XP · ${item.value("sourceCondition")}") else Text(item.value("description"))
      Button(shape=MaterialTheme.shapes.medium,enabled=!busy && !queued && outcomeDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")),onClick={action(syncAfter=true) {
       val op=withContext(Dispatchers.IO) { repository.enqueue(FamilyRepository.OperationKind.EXTRA_OUTCOME_REQUEST,JSONObject().put("kind",kind).put("outcome_key",id).put("target_date",outcomeDate).put("reason",outcomeReason.trim()).toString()) }
       dispatch(op);load()
      }}) { Text(if(queued) "Pending send" else "Request parent confirmation") }
     } }
    }
    Text("Your confirmation requests",style=MaterialTheme.typography.titleMedium)
    data.rows("extra_outcome_requests").filter { it.value("kind")!="achievement" }.forEach { request ->
     val title=outcomes.firstOrNull { it.second.value("id")==request.value("outcome_key") }?.second?.value("title") ?: request.value("kind")
     Text("$title · ${request.value("target_date")} · ${request.value("status")}\n${request.value("reason","")}")
    }
    }

   }
   else -> {
    Text("Performance history",style=MaterialTheme.typography.titleLarge)
    Row { listOf("Day","Week","Month").forEach { unit -> TextButton(enabled=!busy,onClick={range=unit;selectedDay=""}) { Text(if(range==unit) "• $unit" else unit) } } }
    Row {
     TextButton(enabled=!busy,onClick={ val cal=Calendar.getInstance(familyZone).apply { time=SimpleDateFormat("yyyy-MM-dd",Locale.US).apply { timeZone=familyZone }.parse(anchor)!! };cal.add(if(range=="Month") Calendar.MONTH else Calendar.DATE,if(range=="Week") -7 else -1);anchor=dateText(cal);selectedDay="" }) { Text("Previous") }
     TextButton(enabled=!busy,onClick={anchor=dateText(Calendar.getInstance(familyZone));selectedDay=""}) { Text("Today") }
     TextButton(enabled=!busy,onClick={ val cal=Calendar.getInstance(familyZone).apply { time=SimpleDateFormat("yyyy-MM-dd",Locale.US).apply { timeZone=familyZone }.parse(anchor)!! };cal.add(if(range=="Month") Calendar.MONTH else Calendar.DATE,if(range=="Week") 7 else 1);anchor=dateText(cal);selectedDay="" }) { Text("Next") }
    }
    Text("${bounds().first} — ${bounds().second}")
    val days=data.rows("day_summaries")
    val trackerDays=data.rows("tracker_history")
    if(trackerDays.isNotEmpty()) {
     Text("Imported tracker history",style=MaterialTheme.typography.titleMedium)
     TrackerHistoryCards(trackerDays)
    }
    if(days.isEmpty() && trackerDays.isEmpty()) Text("No confirmed results in this period. Missing days are not bad days.")
    days.forEach { day ->
     val status=day.value("status","pending")
     OutlinedButton(shape=MaterialTheme.shapes.medium,onClick={selectedDay=day.value("local_date")}) { Text("${day.value("local_date")} · ${if(status=="pending") "Pending result" else day.value("performance_icon")+" "+day.value("performance_label")} · $status") }
     if(selectedDay==day.value("local_date")) {
      TeenDaySummaryCards(day,com.petalquest.core.ui.mainQuestCount(data,day.value("local_date")))
      day.rows("conversion_history").forEach { conversion -> PetalSectionCard(title="Approved bonus points") { Text("${conversion.value("points")} points",style=MaterialTheme.typography.titleMedium);Text(conversion.value("created_at"),style=MaterialTheme.typography.bodySmall) } }
      Text("Tasks for this day",style=MaterialTheme.typography.titleMedium)
      trackerOrderedTasks(data.rows("tasks").filter { it.value("local_date")==selectedDay }).forEach { task -> TeenQuestCard(task,data.rows("occurrence_corrections"),data.rows("task_reminders"),pending,busy) { questRequest=task } }
      data.rows("reflection_notes").filter { it.value("local_date")==selectedDay }.forEach { reflection -> PetalSectionCard(title="Parent reflection") { Text(reflection.value("text","")) } }
      val dayTaskIds=data.rows("tasks").filter { it.value("local_date")==selectedDay }.map { it.value("id") }.toSet()
      data.rows("occurrence_corrections").filter { it.value("occurrence_id") in dayTaskIds }.forEach { correction -> PetalSectionCard(title="Parent correction") { PetalStatusBadge(correction.value("outcome").replace('_',' '),petalStatusTone(correction.value("outcome")));Text(correction.value("reason",""),color=petalStatusColor(petalStatusTone(correction.value("outcome"))));Text(correction.value("created_at"),style=MaterialTheme.typography.bodySmall,color=petalStatusColor(petalStatusTone(correction.value("outcome")))) } }
      data.rows("bonus_activities").filter { it.value("occurrence_id") in dayTaskIds }.forEach { bonus -> PetalSectionCard(title="Bonus work") { Text(bonus.value("description"),style=MaterialTheme.typography.titleSmall);PetalStatusBadge(bonus.value("status"),petalStatusTone(bonus.value("status")));Text("${bonus.value("points_snapshot")} points") } }
      val submissionsForDay=data.rows("tasks").filter { it.value("local_date")==selectedDay }.map { it.value("submission_id") }.toSet()
      data.rows("review_history").filter { it.value("submission_id") in submissionsForDay }.forEach { review ->
       PetalSectionCard(title="Parent review") { PetalStatusBadge(review.value("outcome").replace('_',' '),petalStatusTone(review.value("outcome")));Text(review.value("review_note","No note"),color=petalStatusColor(petalStatusTone(review.value("outcome"))));Text(review.value("reviewed_at"),style=MaterialTheme.typography.bodySmall,color=petalStatusColor(petalStatusTone(review.value("outcome")))) }
      }
      (data.rows("deductions")+day.rows("deductions")).filter { it.value("local_date",selectedDay)==selectedDay }.distinctBy { it.value("id",it.toString()) }.forEach { deduction -> PetalSectionCard(title="Deduction") { Text(deduction.value("title",deduction.value("deduction_key")),style=MaterialTheme.typography.titleSmall);Text("${deduction.value("points")} points",color=MaterialTheme.colorScheme.error);Text(deduction.value("created_at"),style=MaterialTheme.typography.bodySmall) } }
      val appeals=data.rows("day_appeals").filter { it.value("local_date")==selectedDay }
      appeals.forEach { appeal -> PetalSectionCard(title="Result appeal") { PetalStatusBadge(appeal.value("status"),petalStatusTone(appeal.value("status")));Text(appeal.value("reason"));Text("Deadline: ${appeal.value("effective_seal_at")}",style=MaterialTheme.typography.bodySmall) } }
      val queued=pending.any { it.kind=="DAY_APPEAL_REQUEST" && JSONObject(it.canonicalPayload).value("local_date")==selectedDay }
      if(status=="finalized" && appeals.isEmpty()) {
       OutlinedTextField(appealReason,{appealReason=it.take(1000)},label={Text("Why should this result be reviewed?")})
       Button(shape=MaterialTheme.shapes.medium,enabled=!busy && !queued && appealReason.isNotBlank(),onClick={action(syncAfter=true) {
        val op=withContext(Dispatchers.IO) { repository.enqueue(FamilyRepository.OperationKind.DAY_APPEAL_REQUEST,JSONObject().put("local_date",selectedDay).put("reason",appealReason.trim()).toString()) }
        dispatch(op);appealReason="";load()
       }}) { Text(if(queued) "Appeal pending send" else "Ask parent to review result") }
      }
      HorizontalDivider()
      Text("How to read this result",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
      TeenHistoryExplanation("Below 85 actual points earns zero XP and coins. Published results show your confirmed earnings.")
      TeenHistoryExplanation("Deductions reduce points before XP is calculated.")
      TeenHistoryExplanation("Appeals must reach the service before sealing. Unresolved appeals expire when the day seals. Asking for review does not change XP or coins.")
     }
    }
   }
  }
  Spacer(Modifier.height(12.dp))
  }
  PetalNavigationBar(items=teenNavigationItems(),selectedKey=if(page in listOf("School","History")) "Quests" else page,onSelect={ next ->
   if(next=="Cycle") openCycle() else { page=next;if(next in listOf("Today","Quests")) { weekly=false;range="Week";anchor=dateText(Calendar.getInstance(familyZone)) } }
  })
 }
 questRequest?.let { requested ->
  val id=requested.value("id",requested.value("occurrence_id"))
  val current=snapshot?.rows("tasks")?.firstOrNull { it.value("id",it.value("occurrence_id"))==id }
  val queued=pending.any { it.kind=="QUEST_SUBMIT" && JSONObject(it.canonicalPayload).value("occurrence_id")==id }
  val correction=current?.let { teenTaskCorrection(it,snapshot?.rows("occurrence_corrections").orEmpty()) }
  val currentStatus=correction?.value("outcome") ?: current?.value("status","open")
  val canSubmit=current!=null && currentStatus in listOf("open","returned") && current.optBoolean("submission_ready",true) && !queued
  AlertDialog(onDismissRequest={if(!busy) questRequest=null},title={Text(taskDisplayCopy(requested).title)},text={Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
   TaskDescriptionList(taskDisplayCopy(requested).description)
   if(isOptionalTask(requested)) PetalOptionalBadge()
   TaskReminderCards(snapshot?.rows("task_reminders").orEmpty(),id)
   Text("${requested.value("points_snapshot")} points"+teenDueSuffix(requested.value("due_at")),color=petalStatusColor(petalStatusTone(currentStatus)))
   Text(when {
    queued -> "Already saved on this phone. Use Pending send to retry."
    currentStatus=="approved" -> teenApprovalLabel(correction)
    currentStatus in listOf("pending","submitted","pending_review") -> "Submitted and awaiting parent review."
    currentStatus=="rejected" -> "This submission was rejected. Ask a parent if the decision needs correcting."
    currentStatus=="excused" -> "Excused by a parent. No submission is needed."
    !canSubmit -> "This quest is not available for submission. Refresh to check the latest result."
    else -> "Finished this quest? Send it for parent review. If you’re offline, your submission stays saved on this phone until it can be sent."
   },color=petalStatusColor(if(queued) PetalStatusTone.Pending else petalStatusTone(currentStatus)))
   if(currentStatus!="approved") {
    val reviewed=correction?.value("created_at","") ?: listOf("reviewed_at","rejected_at","returned_at").firstNotNullOfOrNull { field -> (current ?: requested).value(field,"").takeIf { it.isNotBlank() } }
    reviewed?.let(::teenTimestamp)?.takeIf { it.isNotBlank() }?.let { Text(it,style=MaterialTheme.typography.bodySmall,color=petalStatusColor(petalStatusTone(currentStatus))) }
   }
   listOf("review_note","review_notes","decision_note").mapNotNull { field -> teenAuthoredNote(requested.value(field,"")) }.distinct().forEach { Text(it,color=petalStatusColor(petalStatusTone(currentStatus))) }
   correction?.value("reason","")?.let(::teenAuthoredNote)?.let { Text(it,color=petalStatusColor(petalStatusTone(currentStatus))) }
  }},confirmButton={TextButton(enabled=!busy && canSubmit,onClick={action(syncAfter=true) {
   val op=submissions.enqueue(id);questRequest=null;pending=withContext(Dispatchers.IO) { repository.pending() };dispatch(op);load()
  }}) { Text(if(currentStatus=="returned") "Resubmit for review" else "Submit for review") }},dismissButton={TextButton(enabled=!busy,onClick={questRequest=null}) { Text(if(canSubmit) "Cancel" else "Close") }})
 }
}

@Composable
internal fun TaskReminderCards(reminders:List<JSONObject>,occurrenceId:String) {
 val tint=petalStatusColor(PetalStatusTone.Returned)
 reminders.filter { it.value("occurrence_id")==occurrenceId }.forEach { reminder ->
  PetalCard(shape=MaterialTheme.shapes.medium,colors=CardDefaults.cardColors(containerColor=tint.copy(alpha=0.12f)),modifier=Modifier.fillMaxWidth()) {
   Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
    Text("Parent reminder",color=tint,style=MaterialTheme.typography.labelLarge)
    Text(reminder.value("reason",""),color=tint)
    Text(teenTimestamp(reminder.value("created_at")),color=tint,style=MaterialTheme.typography.bodySmall)
   }
  }
 }
}
