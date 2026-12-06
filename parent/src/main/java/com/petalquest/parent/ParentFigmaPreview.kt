package com.petalquest.parent

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.petalquest.core.ui.*
import com.petalquest.core.ui.R as UiR

/** Debug intent only. Uses no sessions, repositories, health records or network. */
@Composable
internal fun ParentFigmaPreview() {
 var section by remember { mutableStateOf("Overview") }
 androidx.activity.compose.BackHandler(enabled=section!="Overview") { section="Overview" }
 var previewDecision by remember { mutableStateOf<String?>(null) }
 val previewToday=java.time.LocalDate.now(java.time.ZoneId.of("America/Costa_Rica"))
 var healthDay by remember { mutableStateOf(previewToday) }
 var healthMonth by remember { mutableStateOf(java.time.YearMonth.from(previewToday)) }
 var selectedDate by remember { mutableStateOf(ParentDate.today().toString()) }
 Scaffold(bottomBar={ ParentRewardsNavigation(listOf(
  PetalNavItem("Overview","Home",UiR.drawable.pq_nav_home),
  PetalNavItem("Review","Review",UiR.drawable.pq_nav_check),
  PetalNavItem("Rewards","Rewards",UiR.drawable.pq_nav_gift),
  PetalNavItem("Reminders","Reminders",UiR.drawable.pq_nav_quest),
  PetalNavItem("Family","Family",UiR.drawable.pq_nav_people)
 ),section,{section=it}) }) { insets ->
  Column(Modifier.fillMaxSize().padding(insets)) {
   PetalScreenHeader(title=when(section) { "Overview"->"Family overview";"Review"->"Review completion";"Reminders"->"Reminders";"Rewards"->"Rewards";"Health"->"Health & Care";"Settings"->"Family Settings";"Connection"->"Manage family connection";else->"Family" },eyebrow="FICTIONAL DESIGN PREVIEW",subtitle="No family account connected")
   Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=24.dp).padding(top=12.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
    if(section=="Overview") {
     PetalCoinBalance("Natalie’s available coins",99) { section="Rewards" }
     val previewToday=java.time.LocalDate.parse(ParentDate.today().toString())
     val previewDays=parentProgressDays(previewToday,(1 until previewToday.dayOfMonth).map { day ->
      ParentProgressRecord(previewToday.withDayOfMonth(day),listOf(0,48,75,85,90,96,100)[(day-1)%7],published=true,crying=day%3==0)
     })
     ParentProgressHistoryCarousel(previewDays) { selectedDate=it }
     PetalSectionCard {
      ParentIdentityHeader("Natalie")
      Text("Actual score 90 / 100 · 90 XP finalized",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
      ParentDailyProgress(90,crying=true)
     }
     ParentMetricsRow(2,2,1) { section="Review" }
     Text("Needs your attention",style=MaterialTheme.typography.titleSmall)
     val taskCopy=taskDisplayCopy(org.json.JSONObject().put("catalogue_key","duty-wd-003").put("title_snapshot","Homework / Study"))
     ParentTaskCard(taskCopy.title,"Natalie · Submitted at 4:12 PM","Awaiting a parent review","12 score points",UiR.drawable.pq_learning,requiresReview=true,description=taskCopy.description)
     ParentPrimaryAction("Review pending tasks") { section="Review" }
     ParentPrimaryAction("Results & history") {}
    } else if(section=="Review") {
     ParentSelectedDateCard(selectedDate,true) { selectedDate=it }
     Button(onClick={},enabled=false) { Text("Finalize this day") }
     ParentPublicationMetrics(org.json.JSONObject().put("actual_score",68).put("protected_score",90).put("virtual_remaining",22).put("earned_xp",68).put("coins_earned",6).put("deduction_points",5))
     val reviewCopy=taskDisplayCopy(org.json.JSONObject().put("catalogue_key","duty-wd-003").put("title_snapshot","Homework / Study"))
     PetalSectionCard(title=reviewCopy.title,gradient=PetalCardGradient.ParentReview) {
      TaskDescriptionList(reviewCopy.description)
      PetalStatusBadge("Awaiting parent review",PetalStatusTone.Pending)
      ParentReviewButtons(true) { _, label -> previewDecision=label }
     }
     ParentTaskCard("Prepare for tomorrow","Reviewed today at 6:10 PM","approved","11 score points",UiR.drawable.pq_routine,decisionNote="Ready for tomorrow.",gradient=PetalCardGradient.ParentReview)
     ParentTaskCard("Homework correction","Reviewed today at 6:20 PM","returned","12 score points",UiR.drawable.pq_learning,decisionNote="Please finish the last question.",gradient=PetalCardGradient.ParentReview)
     PetalSectionCard(title="Optional reading",gradient=PetalCardGradient.ParentReview) {
      PetalOptionalBadge()
      PetalStatusBadge("Not submitted",PetalStatusTone.Pending)
      Text("3 score points")
      ParentReviewButtons(false) { _, _ -> }
     }
     ParentTaskCard("Practice reading","Reviewed today at 6:15 PM","rejected","3 score points",UiR.drawable.pq_learning,optional=true,decisionNote="Not completed.",gradient=PetalCardGradient.ParentReview)
     previewDecision?.let { decision ->
      var reason by remember(decision) { mutableStateOf("") }
      val required=decision in setOf("Return","Excuse")
      AlertDialog(
       onDismissRequest={previewDecision=null},
       title={Text(if(decision=="Excuse") "Excuse this quest?" else "Confirm family decision")},
       text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("$decision · Homework / Study")
        if(decision=="Excuse") Text("Excused points protect the daily result without earning XP or coins.")
        OutlinedTextField(reason,{reason=it.take(2000)},label={Text(if(required) "Reason for $decision (required)" else "Decision note (optional)")})
       }},
       confirmButton={TextButton(enabled=!required || reason.isNotBlank(),onClick={previewDecision=null}) { Text("Confirm") }},
       dismissButton={TextButton(onClick={previewDecision=null}) { Text("Cancel") }}
      )
     }
    } else if(section=="Rewards") {
     val keys=listOf("whatsapp","camera_gallery","walkman","anbernic","pokemon_go","chess_com","pokemon_tcg","stumble_guys","meowdoku","youtube_music","youtube","tv_30mins","google_chrome","google_photos")
     val titles=listOf("Whatsapp +15m","Camera + Gallery","Walkman","Anbernic","Pokemon Go","Chess.com","Pokemon TCG","Stumble Guys","Meowdoku","Youtube Music","Youtube","TV 30mins","Google Chrome","Google Photos")
     val source=remember {
      org.json.JSONObject().put("coin_freeze",org.json.JSONObject().put("frozen",true).put("days_remaining",4)).put("state_version",0).put("skincare_active",false)
       .put("privileges",org.json.JSONArray(keys.mapIndexed { index,key -> org.json.JSONObject().put("key",key).put("title",titles[index]).put("active",false) }))
       .put("history",org.json.JSONArray()).put("applications",org.json.JSONArray())
       .put("day",org.json.JSONObject().put("local_date",java.time.LocalDate.parse(ParentDate.today().toString()).minusDays(1).toString())
        .put("revision",1).put("status","finalized").put("protected_score",97).put("actual_score",97).put("earned_xp",97)
        .put("double_xp",false).put("restore_allowance",1).put("loss_min",0).put("loss_max",0)
        .put("cash_colones",1000).put("skincare_eligible",true).put("application_state","available"))
     }
     val shop=org.json.JSONObject().put("balance",org.json.JSONObject().put("available_coins",500).put("earned_xp",1000))
      .put("reward_catalogue",org.json.JSONArray()
       .put(org.json.JSONObject().put("title","Fictional small reward").put("coinCost",100).put("sourceStatus","Available"))
       .put(org.json.JSONObject().put("title","Fictional larger reward").put("coinCost",750).put("sourceStatus","Available")))
     ParentRewardsContent(source,shop,false,null,true,{},"00000000-0000-0000-0000-000000000001","00000000-0000-0000-0000-000000000002") { _,_,_-> }
    } else if(section=="Reminders") {
     ParentTaskCard("School-premises reminders","Prepare school supplies","School checklist","No score points",UiR.drawable.pq_learning)
     ParentTaskCard("Extra reminders","Weekdays · 6:00 PM","Assigned routine","No score points",UiR.drawable.pq_routine)
     PetalActionButton("Create or edit extra reminders",{},Modifier.fillMaxWidth(),enabled=false)
    } else if(section=="Health") {
     val forecastHistory=listOf(110L,82L,54L,26L).map { offset -> com.petalquest.core.ui.CycleDates(previewToday.minusDays(offset),previewToday.minusDays(offset-4)) }
     val previewForecast=com.petalquest.core.ui.CycleForecast.calculate(forecastHistory,previewToday)
     com.petalquest.core.ui.TeenCycleForecastBanner(previewForecast)
     PetalSectionCard(title=healthMonth.month.getDisplayName(java.time.format.TextStyle.FULL,java.util.Locale.US)+" "+healthMonth.year) {
      Text("Fictional shared dates · preview only")
      Row { TextButton(onClick={healthMonth=healthMonth.minusMonths(1);healthDay=healthMonth.atDay(1)}) { Text("Previous month") };TextButton(onClick={healthMonth=healthMonth.plusMonths(1);healthDay=healthMonth.atDay(1)}) { Text("Next month") } }
     }
     val previewRanges=org.json.JSONArray().put(org.json.JSONObject().put("start_date",healthMonth.atDay(3).toString()).put("end_date",healthMonth.atDay(7).toString()))
     ParentPeriodCalendar(healthMonth,healthDay,previewRanges,previewToday,previewForecast) { healthDay=it }
     PetalSectionCard(title="Shared status · $healthDay") { Text(if(healthDay>previewToday) "Unavailable" else if(healthDay.dayOfMonth==5) "High pain levels" else "Regular status");Text("Fictional preview. Regular means no shared high pain alert for this date.") }
     ParentPrimaryAction("Back to Family") { section="Family" }
    } else if(section=="Settings") {
     ParentAppSizeControl()
     ParentPrimaryAction("Manage family connection") { section="Connection" }
     ParentPrimaryAction("Back to Family") { section="Family" }
    } else if(section=="Connection") {
     PetalSectionCard(title="Manage family connection") { Text("Fictional preview only · no family account connected") }
     ParentPrimaryAction("Back to Family Settings") { section="Settings" }
    } else {
     listOf("Family Settings","Month to Date Stats","Health & Care","Daily Duties & Rules","Vacation Schedule").forEach { label -> ParentPrimaryAction(label) { if(label=="Health & Care") section="Health" else if(label=="Family Settings") section="Settings" } }
     Image(painterResource(R.drawable.pq_family_portrait),"Family portrait",Modifier.fillMaxWidth().aspectRatio(1f),contentScale=ContentScale.Fit)
    }
   }
  }
 }
}
