package com.example.petalquest

import com.petalquest.core.ui.PetalCard

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.petalquest.core.ui.*
import com.petalquest.core.data.PendingOperation
import org.json.JSONObject

/** Explicit DEBUG intent only. Uses real presentation primitives; never contacts the family service. */
@Composable
internal fun TeenDesignPreview() {
    if(!BuildConfig.DEBUG) return
    var page by remember { mutableStateOf("Today") }
    var selectedQuest by remember { mutableStateOf<JSONObject?>(null) }
    var showApproved by remember { mutableStateOf(false) }
    var reminderDialog by remember { mutableStateOf(false) }
    val context=LocalContext.current
    val scroll=rememberScrollState()
    androidx.activity.compose.BackHandler(enabled=page!="Today") { page="Today" }
    LaunchedEffect(page) { scroll.scrollTo(0) }
    val tasks=remember {
        listOf(
            JSONObject().put("id","preview-approved").put("title_snapshot","Afternoon Check 1").put("title","Afternoon Check 1").put("points_snapshot",12).put("status","approved").put("due_at","2026-11-12T15:30:00-06:00"),
            JSONObject().put("id","preview-main").put("title_snapshot","Afternoon Check 2").put("title","Afternoon Check 2").put("points_snapshot",12).put("status","open").put("due_at","2026-11-12T17:30:00-06:00"),
            JSONObject().put("id","preview-optional").put("title_snapshot","Read for ten minutes").put("title","Read for ten minutes").put("points_snapshot",3).put("status","returned").put("review_note","Tell me which chapter you read.").put("returned_at","2026-11-12T17:35:00-06:00")
        )
    }
    val titles=mapOf("Today" to "Your adventure","Quests" to "Your quests","Reminders" to "Your reminders","Settings" to "Your settings","School" to "School pendings","History" to "Your progress","Rewards" to "Your reward chest")
    Column(Modifier.fillMaxSize().petalAmbient().windowInsetsPadding(WindowInsets.safeDrawing)) {
        PetalScreenHeader(titles[page] ?: "Your adventure",eyebrow="VISUAL REVIEW · FICTIONAL DATA",trailing={
            if(page=="Today") FilledTonalIconButton(onClick={page="Settings"},shape=MaterialTheme.shapes.medium,modifier=Modifier.size(48.dp)) { Icon(painterResource(com.petalquest.core.ui.R.drawable.pq_gear),contentDescription="Settings",modifier=Modifier.size(24.dp)) }
            else if(page=="Settings") TextButton(onClick={page="Today"}) { Text("Done") }
        })
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal=24.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
            when(page) {
                "Today" -> {
                    TeenTodayProgressCard(TodayProgress(45,30,30,75,10,1,true,false),savedView=false)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) { Text("Today's quests",style=MaterialTheme.typography.titleMedium);TextButton(onClick={page="Quests"}) { Text("View all") } }
                    tasks.filter { it.optString("status") in listOf("open","returned") }.forEach { task -> TeenQuestCard(task,emptyList(),emptyList(),emptyList(),false) { selectedQuest=task } }
                    PetalCoinBalance("Available coins",99) { page="Rewards" }
                    TeenTodayResultCard("Good day",90,"90",0)
                    PetalActionButton("School pendings",{page="School"})
                    PetalActionButton("History Review",{page="History"})
                }
                "Quests" -> {
                    PetalCard(onClick={showApproved=true},modifier=Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth().padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) { Text("Today's scored quests",style=MaterialTheme.typography.titleLarge);Text("1/3",style=MaterialTheme.typography.displaySmall) } }
                    TeenQuestHeading("Main Quests",TeenQuestSectionKind.Main)
                    tasks.filterNot { isOptionalTask(it) }.forEach { task -> TeenQuestCard(task,emptyList(),emptyList(),emptyList(),false) { selectedQuest=task } }
                    PetalActionButton("High School Quests",{page="School"})
                    TeenQuestHeading("Secondary Quests",TeenQuestSectionKind.Secondary)
                    tasks.filter { isOptionalTask(it) }.forEach { task -> TeenQuestCard(task,emptyList(),emptyList(),emptyList(),false) { selectedQuest=task } }
                    TeenQuestHeading("Special Achievements",TeenQuestSectionKind.Achievement)
                    listOf("Student III" to 100,"Warrior Girl" to 200,"Girl Machine" to 300).forEach { (title,xp) -> PetalSectionCard(title=title) { Text("$xp XP");PetalActionButton("Request achievement",{}) } }
                }
                "Settings" -> {
                    PetalSectionCard(title="Appearance & accessibility") { AppearanceSettings();CompanionMotionSettings() }
                    PetalSectionCard(title="Private notifications") { Text("Family updates use discreet previews. Health details stay out of routine notifications.") }
                    PetalActionButton("Manage personal reminders",{page="Reminders"})
                    PetalActionButton("Cycle controls settings",{context.startActivity(android.content.Intent(context,com.example.petalquest.health.PrivateCycleActivity::class.java).putExtra("petal_cycle_controls",true))})
                    PetalSectionCard(title="Keep everything up to date") { PetalActionButton("Refresh",{}) }
                }
                "Reminders" -> {
                    PetalSectionCard(title="Your Reminders") { PetalActionButton("Add a reminder",{reminderDialog=true}) }
                    PetalSectionCard(title="High School Reminders") { PetalActionButton("Add a High School Reminder",{page="School"}) }
                }
                "School" -> { PetalActionButton("Add a High School Reminder",{reminderDialog=true});PetalSectionCard(title="Bring the permission slip") { PetalStatusBadge("Pending · next school break",PetalStatusTone.Pending) } }
                "History" -> tasks.forEach { task -> TeenQuestCard(task,emptyList(),emptyList(),emptyList(),false) { selectedQuest=task } }
                "Rewards" -> {
                val fictionalRewards=JSONObject().put("privileges",org.json.JSONArray(listOf("Whatsapp +15m","Camera + Gallery","Walkman","Anbernic","Pokemon Go","Chess.com","Pokemon TCG","Stumble Guys","Meowdoku","Youtube Music","Youtube","TV 30mins","Google Chrome","Google Photos").mapIndexed { index,title -> JSONObject().put("key","preview-$index").put("title",title).put("position",index).put("active",index%3!=0) })).put("skincare_active",false)
                TeenRewardsContent(fictionalRewards,remaining=3)
                FrozenCoinsOverlay(CoinFreeze(true,4)) { _ -> PetalSectionCard(title="AVAILABLE TO SPEND") { Text("500 coins",style=MaterialTheme.typography.displayLarge);PetalCoinRankArt(500,Modifier.size(132.dp)) } }
                listOf(Triple("Choose movie night",450L,true),Triple("Parent outing",1200L,false)).forEach { (title,price,affordable) ->
                    FrozenCoinsOverlay(CoinFreeze(true,4)) { _ -> PetalCard(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=if(affordable) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) { Text(title,style=MaterialTheme.typography.titleMedium);Text("$price coins · "+if(affordable) "Affordable" else "700 more coins to go");Text("Requests are free; Parent approval charges the saved price.") }
                    }
                }
                }
                }
            }
        }
        PetalNavigationBar(teenNavigationItems(),if(page in listOf("School","History")) "Quests" else page) { target ->
            if(target=="Cycle") context.startActivity(android.content.Intent(context,com.example.petalquest.health.PrivateCycleActivity::class.java))
            else page=target
        }
    }
    if(showApproved) AlertDialog(onDismissRequest={showApproved=false},title={Text("Approved quests")},text={Column(Modifier.verticalScroll(rememberScrollState())) { TeenQuestCard(tasks.first(),emptyList(),emptyList(),emptyList(),false) { selectedQuest=tasks.first() } }},confirmButton={TextButton(onClick={showApproved=false}) { Text("Done") }})
    selectedQuest?.let { task -> AlertDialog(onDismissRequest={selectedQuest=null},title={Text(taskDisplayCopy(task).title)},text={Column(Modifier.verticalScroll(rememberScrollState())) { TeenQuestCard(task,emptyList(),emptyList(),emptyList(),false) {} }},confirmButton={TextButton(onClick={selectedQuest=null}) { Text("Close") }}) }
    if(reminderDialog) AlertDialog(onDismissRequest={reminderDialog=false},title={Text("Preview reminder")},text={Text("Fictional data for visual review.")},confirmButton={TextButton(onClick={reminderDialog=false}) { Text("Close") }})
}

internal fun teenNavigationItems()=listOf(
    PetalNavItem("Today","Today",com.petalquest.core.ui.R.drawable.pq_nav_home),
    PetalNavItem("Quests","Quests",com.petalquest.core.ui.R.drawable.pq_nav_sword),
    PetalNavItem("Cycle","Cycle",com.petalquest.core.ui.R.drawable.pq_nav_cycle),
    PetalNavItem("Reminders","Reminders",com.petalquest.core.ui.R.drawable.pq_nav_bell),
    PetalNavItem("Rewards","Rewards",com.petalquest.core.ui.R.drawable.pq_nav_gift)
)

@Composable
internal fun TeenTodayResultCard(label:String,actualScore:Int?,earnedXp:String?,celebration:Int,imported:Boolean=false,portraitScore:Int?=actualScore,crying:Boolean=false,completed:Int?=null) {
    PetalCard(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            TeenScorePortraitHeader("YESTERDAY'S RESULT",label,portraitScore,crying,completed)
            Text(if(actualScore==null) "Your parent will publish confirmed daily results here." else if(imported) "Recorded score $actualScore / 100 · sealed tracker history" else "Actual score $actualScore / 100 · $earnedXp XP finalized",style=MaterialTheme.typography.bodySmall)
            if(actualScore!=null) Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.background)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(actualScore.coerceIn(0,100)/100f).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary))
            }
        }
    }
}

@Composable
internal fun TeenTaskSummary(title:String,due:String,status:String,points:String,iconRes:Int=com.petalquest.core.ui.R.drawable.pq_learning,optional:Boolean=false,description:List<String> = emptyList(),action:(@Composable ()->Unit)?=null) {
    PetalSectionCard {
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.Top) {
            Image(painterResource(iconRes),null,Modifier.size(24.dp),colorFilter=androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(title,style=MaterialTheme.typography.titleSmall)
                TaskDescriptionList(description)
                if(due.isNotBlank()) Text(due,style=MaterialTheme.typography.bodySmall,color=petalStatusColor(petalStatusTone(status)))
                if (optional) PetalOptionalBadge()
                Text(status,color=petalStatusColor(petalStatusTone(status)),style=MaterialTheme.typography.bodySmall)
                Text("$points score points",color=petalStatusColor(petalStatusTone(status)),style=MaterialTheme.typography.labelLarge)
            }
        }
        action?.invoke()
    }
}

/** Provisional actual-score presentation; never calculates or grants earned XP or coins. */
internal data class TodayProgress(
    val approved:Int,
    val pendingContribution:Int,
    val pendingRawPoints:Int,
    val projected:Int,
    val virtualProtection:Int,
    val localCompletions:Int,
    val projectionAvailable:Boolean,
    val finalized:Boolean,
    val portraitScore:Int=(projected+virtualProtection).coerceIn(0,100),
    val crying:Boolean=false, val completed:Int?=null
)

internal fun todayProgress(data:JSONObject,pending:List<PendingOperation>,today:String):TodayProgress? {
    fun rows(key:String)=data.optJSONArray(key)?.let { array -> (0 until array.length()).mapNotNull { array.optJSONObject(it) } }.orEmpty()
    fun taskId(task:JSONObject)=task.optString("id").takeIf { it.isNotBlank() && it!="null" } ?: task.optString("occurrence_id")
    val tasks=rows("tasks").filter { it.optString("local_date")==today }.distinctBy(::taskId)
    val corrections=rows("occurrence_corrections").groupBy { it.optString("occurrence_id") }.mapValues { (_, versions) ->
        versions.maxByOrNull { it.optString("created_at","")+it.optString("id","") }!!
    }
    fun status(task:JSONObject)=corrections[taskId(task)]?.optString("outcome")?.takeIf { it.isNotBlank() && it!="null" } ?: task.optString("status","open")
    val day=rows("day_summaries").firstOrNull { it.optString("local_date")==today } ?: return null
    val preview=day.optJSONObject("preview") ?: return null
    if(!preview.has("actual_score") || preview.isNull("actual_score")) return null
    val approved=preview.optInt("actual_score").coerceIn(0,100)
    val finalized=day.optString("status") in setOf("finalized","sealed")
    val approvedGross=tasks.filter { status(it)=="approved" }.sumOf { it.optInt("points_snapshot").coerceAtLeast(0) } + preview.optInt("converted_points").coerceAtLeast(0)
    val deductions=preview.optInt("deduction_points").coerceAtLeast(0)
    val pendingStatuses=setOf("pending","submitted","pending_review")
    val localIds=pending.asSequence().filter { it.kind=="QUEST_SUBMIT" && !it.status.startsWith("needs_review") }
        .mapNotNull { runCatching { JSONObject(it.canonicalPayload).optString("occurrence_id").takeIf(String::isNotBlank) }.getOrNull() }.toSet()
    val awaiting=tasks.filter { task -> status(task) in pendingStatuses ||
        (status(task) in setOf("open","returned") && task.optBoolean("submission_ready",true) && taskId(task) in localIds) }
        .distinctBy(::taskId)
    val pendingGross=if(finalized) 0 else awaiting.sumOf { it.optInt("points_snapshot").coerceAtLeast(0) }
    val consistent=(approvedGross-deductions).coerceIn(0,100)==approved
    val projected=if(finalized || !consistent) approved else (approvedGross+pendingGross-deductions).coerceIn(0,100)
    return TodayProgress(approved,(projected-approved).coerceAtLeast(0),pendingGross,projected,
        preview.optInt("virtual_remaining").coerceAtLeast(0),
        if(finalized) 0 else awaiting.count { taskId(it) in localIds && status(it) !in pendingStatuses },consistent,finalized,
        if(finalized) teenPortraitScore(day) ?: approved else (projected+preview.optInt("virtual_remaining").coerceIn(0,100)).coerceIn(0,100),failedAttitude(day),com.petalquest.core.ui.mainQuestCount(data,today,!finalized,localIds))
}

@Composable
internal fun TeenTodayProgressCard(progress:TodayProgress?,savedView:Boolean) {
    PetalCard(modifier=Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.medium,colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        TeenScorePortraitHeader(if(progress?.finalized==true) "TODAY'S PUBLISHED RESULT" else "TODAY'S PROGRESS",progress?.let { "Today's score: ${it.portraitScore}/100" },progress?.portraitScore,progress?.crying==true,progress?.completed)
        if(progress==null) {
            Text("Connect once to load today's confirmed score inputs.")
        } else {
            val (confirmedSegment,pendingSegment)=teenProgressSegments(progress)
            Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.background)) {
                if(confirmedSegment>0) Box(Modifier.fillMaxHeight().fillMaxWidth(confirmedSegment/100f).background(MaterialTheme.colorScheme.primary))
                if(pendingSegment>0) Box(Modifier.fillMaxHeight().fillMaxWidth(pendingSegment.toFloat()/(100-confirmedSegment).coerceAtLeast(1)).background(MaterialTheme.colorScheme.secondary))
            }
            Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) { Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary,RoundedCornerShape(2.dp)));Text("Confirmed",style=MaterialTheme.typography.bodySmall) }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) { Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.secondary,RoundedCornerShape(2.dp)));Text("Awaiting review",style=MaterialTheme.typography.bodySmall) }
            }
            if(progress.finalized) Text("Your parent has published today's result. Review the full result in History.",style=MaterialTheme.typography.bodySmall)
            else {
                Text("${progress.pendingRawPoints} duty points awaiting review",style=MaterialTheme.typography.bodyMedium)
                if(!progress.projectionAvailable) Text("Refresh to check the latest deductions and score before showing a projection.",style=MaterialTheme.typography.bodySmall)
                if(progress.localCompletions>0) Text("Includes ${progress.localCompletions} completion(s) saved on this phone and waiting to send.",style=MaterialTheme.typography.bodySmall)
            }
            if(savedView) Text("Based on saved results; pending changes may not yet be on the server.",style=MaterialTheme.typography.bodySmall)
        }
        }
    }
}

@Composable
private fun TeenScorePortraitHeader(eyebrow:String,title:String?,score:Int?,crying:Boolean=false,completed:Int?=null) {
    if (score != null) {
        GlassPortrait(eyebrow,score,completed,crying,title?.takeUnless { it.startsWith("Today's score") })
        return
    }
    val fontScale=LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if(fontScale>=1.3f || maxWidth<480.dp) {
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(eyebrow,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                title?.let { Text(it,style=MaterialTheme.typography.titleMedium) }
                TeenGirlSprite(score,Modifier.fillMaxWidth().height(280.dp),crying,completed)
            }
        } else {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(eyebrow,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                    title?.let { Text(it,style=MaterialTheme.typography.titleMedium) }
                }
                TeenGirlSprite(score,Modifier.width(190.dp).height(285.dp),crying,completed)
            }
        }
    }
}
