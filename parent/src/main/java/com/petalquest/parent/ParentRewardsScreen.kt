package com.petalquest.parent

import com.petalquest.core.ui.PetalCard

import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.petalquest.core.data.LocalData
import com.petalquest.core.data.Session
import com.petalquest.core.model.Membership
import com.petalquest.core.network.FamilyService
import com.petalquest.core.ui.*
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.rewardRows(key:String):List<JSONObject> = optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
private fun JSONObject.rewardText(key:String,fallback:String="—") = optString(key).takeUnless { it.isBlank() || it=="null" } ?: fallback
private fun JSONObject.privilegeLabel()=timedPrivilegeLabel(rewardText("key"),rewardText("title"),optInt("repeatable_minutes"))

/** Rewards has its own read lifecycle: an unavailable rewards RPC cannot invalidate the dashboard. */
@Composable
internal fun ParentRewardsScreen(member:Membership,session:Session,teen:String,service:FamilyService,localData:LocalData,
 token:suspend ()->String,refreshToken:Int,enabled:Boolean,dashboard:JSONObject,onFreeze:(CoinFreeze?)->Unit={},propose:(String,String,JSONObject)->Unit) {
 var state by remember(session.generation,member.familyId,teen) { mutableStateOf<JSONObject?>(null) }
 var loading by remember(session.generation,member.familyId,teen) { mutableStateOf(false) }
 var error by remember(session.generation,member.familyId,teen) { mutableStateOf<String?>(null) }
 var retry by remember(session.generation,member.familyId,teen) { mutableIntStateOf(0) }
 LaunchedEffect(session.generation,member.familyId,teen,refreshToken,retry) {
  if(teen.isBlank()) return@LaunchedEffect
  loading=true;error=null
  try {
   val result=service.rpc("get_parent_rewards",token(),JSONObject().put("p_family_id",member.familyId).put("p_teen_id",teen))
   check(result.optString("family_id")==member.familyId && result.optString("teen_id")==teen)
   val bound=localData.sessionStore().read()
   check(bound!=null && bound.generation==session.generation && bound.userId==session.userId && bound.endpointId==session.endpointId)
   state=result
  } catch(cancel:CancellationException) { throw cancel } catch(_:Exception) { error="Rewards could not be refreshed. Try again when connected." } finally { loading=false }
 }
 LaunchedEffect(state,loading,error) { onFreeze(if(!loading && error==null) coinFreeze(state?.optJSONObject("coin_freeze")) else null) }
 key(session.generation) { ParentRewardsContent(state,dashboard,loading,error,enabled,{retry++},member.familyId,teen,propose) }
}

@Composable
internal fun ParentRewardsContent(state:JSONObject?,dashboard:JSONObject,loading:Boolean,error:String?,enabled:Boolean,onRetry:()->Unit,
 familyId:String,teen:String,propose:(String,String,JSONObject)->Unit) {
 var popup by remember(state,familyId,teen) { mutableStateOf<JSONObject?>(null) }
 var reason by remember(popup,familyId,teen) { mutableStateOf("") }
 var info by remember(familyId,teen) { mutableStateOf(false) }
 var restore by remember(state,familyId,teen) { mutableStateOf<String?>(null) }
 var losses by remember(state,familyId,teen) { mutableStateOf<Set<String>>(emptySet()) }
 val current=state
 val privileges=current?.rewardRows("privileges").orEmpty().filterNot { currentPrivilegeTitle(it.rewardText("key"),it.rewardText("title"))=="Skin Care" }
 val freeze=if(error==null && !loading && enabled) coinFreeze(current?.optJSONObject("coin_freeze")) else null
 val day=current?.optJSONObject("day")
 fun privilegeTitle(key:String)=if(key=="skin-care") "Skin Care" else privileges.firstOrNull { it.rewardText("key")==key }?.privilegeLabel() ?: key
 fun grantTitle(key:String,minutes:Int)=timedPrivilegeLabel(key,privileges.firstOrNull { it.rewardText("key")==key }?.rewardText("title") ?: key,minutes)
 val canAct=enabled && !loading && error==null && current!=null
 Text("Current privileges",style=MaterialTheme.typography.titleLarge)
 PhoneAccessCard(current?.optJSONObject("phone_access").takeIf { error == null },canAct,loading,onRetry) { lock, version, days ->
  val early=!lock && days>0
  propose(if(early) earlyUnlockMessage(days) else if(lock) "Lock phone privilege" else "Unlock phone privilege",if(early) "unlock_phone_early" else "set_phone_access",
   JSONObject().put("p_family_id",familyId).put("p_teen_id",teen).apply { if(early) put("p_expected_days",days) }.put("p_active",!lock).put("p_expected_version",version))
 }
 Text("Tap to recover or lose a privilege.",style=MaterialTheme.typography.bodySmall)
 if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
 error?.let { Text(it,color=MaterialTheme.colorScheme.error);OutlinedButton(onClick=onRetry,modifier=Modifier.fillMaxWidth()) { Text("Retry rewards") } }
 BoxWithConstraints(Modifier.fillMaxWidth()) {
  val columns=if(LocalDensity.current.fontScale>=1.5f) 1 else if(maxWidth>=400.dp) 3 else 2
  Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
   privileges.chunked(columns).forEach { row ->
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
     row.forEach { privilege ->
      val active=privilege.optBoolean("active")
      val scheme=MaterialTheme.colorScheme
      val dark=scheme.background.luminance()<0.5f
      val neutral=if(dark) Color(0xff202528) else Color(0xffd9dcdd)
      val base=if(active) scheme.primaryContainer else lerp(scheme.surfaceVariant,neutral,0.82f)
      val foreground=if(active) scheme.onPrimaryContainer else if(dark) Color(0xffdee3e6) else Color(0xff32383a)
      PetalCard(onClick={ popup=privilege },modifier=Modifier.weight(1f).heightIn(min=88.dp),colors=CardDefaults.cardColors(containerColor=base,contentColor=foreground)) {
       val surface=if(active) Modifier else Modifier.fillMaxWidth().heightIn(min=88.dp).background(
        Brush.linearGradient(listOf(lerp(base,Color.White,0.05f),base,lerp(base,Color.Black,0.09f))))
       Column(surface.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Text(privilege.privilegeLabel(),style=MaterialTheme.typography.titleSmall)
        Text(if(privilege.optBoolean("active",false)) "Active" else "Inactive",style=MaterialTheme.typography.labelMedium)
       }
      }
     }
     repeat(columns-row.size) { Spacer(Modifier.weight(1f)) }
    }
   }
  }
 }
 if(current!=null) PetalCard(Modifier.fillMaxWidth().clickable { popup=JSONObject().put("key","skin-care").put("title","Skin Care").put("active",current.optBoolean("skincare_active",false)) }) { Column(Modifier.padding(16.dp)) { Text("Skin Care",style=MaterialTheme.typography.titleMedium); Text(if(current.optBoolean("skincare_active",false)) "Active" else "Inactive");Text("Unlocks cumulatively at 91 points or above. Counts as a privilege when losing privileges.",style=MaterialTheme.typography.bodySmall) } }
 PetalCard(Modifier.fillMaxWidth().clickable { info=true }) { Column(Modifier.padding(16.dp)) { Text("Privileges info",style=MaterialTheme.typography.titleMedium);Text("View points table",style=MaterialTheme.typography.bodySmall) } }
 if(day!=null && current!=null) PetalSectionCard(title="Yesterday's recommendation") {
  Text(day.rewardText("local_date"),style=MaterialTheme.typography.titleSmall)
  Text("Yesterday's Total Points: ${day.rewardText("protected_score")} / 100",style=MaterialTheme.typography.headlineSmall)
  Text("Actual points: ${day.rewardText("actual_score")} · XP: ${day.rewardText("earned_xp")}")
  if(day.optBoolean("double_xp")) Text("Double XP day")
  val application=day.rewardText("application_state")
  val lossMin=day.optInt("loss_min");val lossMax=day.optInt("loss_max")
  val restoreAllowed=day.optInt("restore_allowance")>0;val loseAll=day.optInt("protected_score",100)<60
  when(application) {
   "pending" -> Text("Finalize yesterday's result before confirming rewards.")
   "applied" -> {
    val saved=day.optJSONObject("application")
    val lost=saved?.optJSONArray("loss_keys")?.length() ?: 0
    val recovered=if(saved?.rewardText("restore_key","").isNullOrBlank()) 0 else 1
    val granted=saved?.optInt("grant_minutes") ?: 0
    Text(when {
     granted>0 && saved!=null -> "Granted: ${grantTitle(saved.rewardText("restore_key"),granted)}"
     lost>0 -> "$lost privileges lost"
     recovered>0 -> "1 privilege recovered"
     else -> "Current privileges kept"
    })
    Text("Confirmed by a parent",style=MaterialTheme.typography.bodySmall)
   }
   "needs_review" -> Text("The published result changed after confirmation. Review its saved history before making another decision.")
   "available" -> {
    val candidates=privileges.filter { !it.optBoolean("active",false) || it.optInt("repeatable_minutes")>0 }
    Text(when { loseAll -> "Lose all ${lossMax} active privileges, including skin care when active.";lossMax>0 -> "Choose $lossMin${if(lossMax!=lossMin) "–$lossMax" else ""} active privilege(s) to lose.";restoreAllowed -> "Choose one privilege to restore or one timed session to grant.";else -> "Keep current privileges." })
    if(restoreAllowed) candidates.forEach { item ->
     Row(Modifier.fillMaxWidth()) { RadioButton(selected=restore==item.rewardText("key"),onClick={restore=item.rewardText("key")},enabled=canAct);Text(item.privilegeLabel(),Modifier.padding(top=12.dp)) }
    }
    if(lossMax>0 && !loseAll) {
     val lossCandidates=privileges.filter { it.optBoolean("active",false) } + if(current.optBoolean("skincare_active",false)) listOf(JSONObject().put("key","skin-care").put("title","Skin Care")) else emptyList()
     lossCandidates.forEach { item -> val key=item.rewardText("key");Row(Modifier.fillMaxWidth()) { Checkbox(checked=key in losses,onCheckedChange={ checked -> losses=if(checked) losses+key else losses-key },enabled=canAct);Text(item.privilegeLabel(),Modifier.padding(top=12.dp)) } }
    }
    if(day.optBoolean("skincare_eligible")) Text("Skin Care qualifies and will be activated with this confirmation.")
    if(day.optInt("cash_colones")>0) Text("Cash reward: ₡${day.optInt("cash_colones")}. Recorded as eligible; this does not transfer money.")
    val activeKeys=privileges.filter { it.optBoolean("active",false) }.map { it.rewardText("key") } + if(current.optBoolean("skincare_active",false)) listOf("skin-care") else emptyList()
    val chosenLosses=if(loseAll) activeKeys else losses.toList()
    val restoreReady=!restoreAllowed || candidates.any { it.rewardText("key")==restore }
    val lossReady=lossMax==0 || loseAll || chosenLosses.size in minOf(lossMin,activeKeys.size)..minOf(lossMax,activeKeys.size)
    Button(enabled=canAct && restoreReady && lossReady,onClick={
     val selected=candidates.firstOrNull { it.rewardText("key")==restore }
     val choice=when {
      selected==null -> "no privilege earned"
      selected.optInt("repeatable_minutes")>0 -> "grant ${selected.privilegeLabel()}"
      else -> "restore ${selected.privilegeLabel()}"
     }
     propose("Confirm rewards for ${day.rewardText("local_date")}: ${day.rewardText("protected_score")} points · $choice · lose ${chosenLosses.joinToString { privilegeTitle(it) }.ifBlank { "none" }} · skin care ${if(day.optBoolean("skincare_eligible")) "qualifies" else "unchanged"} · cash ₡${day.optInt("cash_colones")}","apply_parent_daily_rewards",JSONObject().put("p_family_id",familyId).put("p_teen_id",teen).put("p_source_date",day.getString("local_date")).put("p_expected_version",current.getInt("state_version")).put("p_expected_revision",day.getInt("revision")).put("p_restore_key",restore ?: JSONObject.NULL).put("p_loss_keys",JSONArray(chosenLosses)))
    },modifier=Modifier.fillMaxWidth()) { Text("Confirm yesterday's rewards",maxLines=2) }
   }
   else -> Text("No confirmed recommendation is available.")
  }
 }
 val coins=dashboard.optJSONObject("balance")?.optLong("available_coins") ?: 0L
 PetalSectionCard(title="Wallet") { Text("$coins available coins",style=MaterialTheme.typography.headlineSmall);Text("Earned XP: ${dashboard.optJSONObject("balance")?.rewardText("earned_xp","0") ?: "0"}");Text("Requests cost nothing. Parent approval charges the saved price once.",style=MaterialTheme.typography.bodySmall) }
 Text("Coin rewards",style=MaterialTheme.typography.titleMedium)
 dashboard.rewardRows("reward_catalogue").forEach { reward ->
  val price=reward.optLong("coinCost",reward.optLong("coin_cost",0L));val available=reward.optBoolean("enabled",true) && reward.rewardText("sourceStatus","Available")=="Available" && price>0;val affordable=available && coins>=price
  PetalCard(onClick={
   propose("Redeem ${reward.rewardText("title")} · $price coins"+freezeWarning(freeze),"redeem_parent_reward",
    JSONObject().put("p_family_id",familyId).put("p_teen_id",teen).put("p_amount",price).put("p_expected_balance",coins)
     .put("p_reward_key",reward.getString("id")).put("p_confirm_frozen",freeze?.frozen==true).put("p_note",""))
  },enabled=canAct && affordable && freeze!=null && reward.has("id"),modifier=Modifier.fillMaxWidth()) {
   Column(Modifier.fillMaxWidth().iceTexture(freeze).padding(16.dp)) {
    FrozenTag(freeze)
    Text(reward.rewardText("title"),style=MaterialTheme.typography.titleMedium)
    Text("${if(price>0) "$price coins" else "Price unavailable"} · ${if(!available) "Unavailable" else if(affordable) "Redeem" else "Save more coins"}")
   }
  }
 }
 if(current!=null) {
  var expanded by remember(familyId,teen) { mutableStateOf(false) }
  var redeemOpen by remember(familyId,teen) { mutableStateOf(false) }
  val balance=dashboard.takeIf { it.optString("family_id")==familyId && it.optString("teen_id")==teen }?.optJSONObject("balance")?.optString("available_coins")?.toLongOrNull()
  val ready=current.has("manual_rewards")
  val spendable=canAct && ready && freeze!=null && balance!=null && balance>0
  PetalCard(onClick={redeemOpen=true},enabled=spendable,modifier=Modifier.fillMaxWidth()) {
   Column(Modifier.fillMaxWidth().iceTexture(freeze).padding(16.dp)) {
    FrozenTag(freeze)
    Text("Manual reward",style=MaterialTheme.typography.titleMedium)
    Text(when { !ready -> "Waiting for service update"
     balance==null -> "Balance unavailable"; else -> "$balance coins available" })
   }
  }
  if(redeemOpen) {
   var input by remember(balance) { mutableStateOf("") }
   val amount=input.toIntOrNull()?.takeIf { it>0 && balance!=null && it<=balance }
   AlertDialog(onDismissRequest={redeemOpen=false},title={Text("Manual reward")},text={
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
     Text("Available coins · ${balance ?: "—"}")
     OutlinedTextField(input,{if(it.length<=10 && it.all { digit -> digit in '0'..'9' }) input=it},
      label={Text("Coins to redeem")},singleLine=true,isError=input.isNotEmpty() && amount==null,
      keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Number))
     if(amount!=null && balance!=null) Text("Balance after redemption · ${balance-amount} coins")
     else if(input.isNotEmpty()) Text("Enter a positive amount within the available balance.")
    }
   },confirmButton={TextButton(enabled=spendable && amount!=null,onClick={
    if(amount!=null && balance!=null && spendable) {
     redeemOpen=false
     propose("Redeem $amount coins · $balance → ${balance-amount} coins"+freezeWarning(freeze),"redeem_parent_reward",
      JSONObject().put("p_family_id",familyId).put("p_teen_id",teen).put("p_reward_key",JSONObject.NULL).put("p_confirm_frozen",freeze?.frozen==true).put("p_amount",amount).put("p_expected_balance",balance).put("p_note",""))
    }
   }) { Text("Review") }},dismissButton={TextButton(onClick={redeemOpen=false}) { Text("Cancel") }})
  }
  PetalCard(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth().semantics {
   stateDescription=if(expanded) "Expanded" else "Collapsed"
  }) {
   Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.SpaceBetween) {
    Text("Reward history",style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
    Text(if(expanded) "⌃" else "⌄")
   }
  }
  if(expanded) {
  val finished=dashboard.rewardRows("reward_requests").filter { it.optString("status") !in setOf("requested","approved") }
  val resolved=dashboard.rewardRows("extra_outcome_requests").filter { it.optString("status")!="requested" }
  finished.forEach { row ->
   PetalSectionCard {
    Text(row.rewardText("title_snapshot",row.rewardText("title","Reward")),style=MaterialTheme.typography.titleSmall)
    Text("${row.rewardText("coin_cost",row.rewardText("price_snapshot"))} coins · ${row.rewardText("status")}")
   }
  }
  resolved.forEach { row ->
   PetalSectionCard {
    Text(row.optJSONObject("catalogue_snapshot")?.rewardText("title",row.rewardText("kind")) ?: row.rewardText("kind"),style=MaterialTheme.typography.titleSmall)
    Text("${row.rewardText("target_date")} · ${row.rewardText("status")}")
    row.rewardText("reason","").takeIf { it.isNotBlank() }?.let { Text(it) }
   }
  }
  current.rewardRows("manual_rewards").forEach { item ->
   PetalSectionCard {
    Text("${item.rewardText("title","Manual reward")} · −${item.optInt("amount")} coins",style=MaterialTheme.typography.titleSmall)
    Text(item.optString("date"))
    item.optString("note").takeIf { it.isNotBlank() }?.let { Text(it) }
   }
  }
  if(finished.isEmpty() && resolved.isEmpty() && current.rewardRows("history").isEmpty() && current.rewardRows("manual_rewards").isEmpty() && current.rewardRows("applications").none { it.optInt("cash_colones")>0 }) Text("No rewards recorded yet.",style=MaterialTheme.typography.bodySmall)
  current.rewardRows("history").take(14).forEach { row ->
   val before=row.optJSONObject("before_state");val after=row.optJSONObject("after_state")
   fun activeKeys(value:JSONObject?):Set<String> { val values=value?.optJSONArray("active_keys") ?: JSONArray();return (0 until values.length()).map { values.optString(it) }.toSet() + if(value?.optBoolean("skincare_active")==true) setOf("skin-care") else emptySet() }
   val grantKey=row.rewardText("grant_key","")
   val gained=activeKeys(after)-activeKeys(before)-grantKey;val lost=activeKeys(before)-activeKeys(after)
   PetalSectionCard {
    Text(row.rewardText("local_date",row.rewardText("created_at").take(10)),style=MaterialTheme.typography.titleSmall)
    if(grantKey.isNotEmpty()) Text("Granted: ${grantTitle(grantKey,row.optInt("grant_minutes"))}")
    if(gained.isNotEmpty()) Text("Recovered: ${gained.joinToString { privilegeTitle(it) }}")
    if(lost.isNotEmpty()) Text("Lost: ${lost.joinToString { privilegeTitle(it) }}")
    if(grantKey.isEmpty() && gained.isEmpty() && lost.isEmpty()) Text("Current privileges kept")
    Text(row.rewardText("reason","Confirmed daily recommendation"),style=MaterialTheme.typography.bodySmall)
   }
  }
  val cash=current.rewardRows("applications").filter { it.optInt("cash_colones")>0 }
  if(cash.isNotEmpty()) PetalSectionCard(title="Confirmed cash rewards") { cash.take(14).forEach { row -> Text("${row.rewardText("local_date")} · ₡${row.optInt("cash_colones")}") };Text("Recorded rewards; no money is transferred by the app.",style=MaterialTheme.typography.bodySmall) }
 }
 }
 popup?.let { item ->
  val active=item.optBoolean("active",false)
  AlertDialog(onDismissRequest={popup=null},title={Text(item.privilegeLabel())},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
   Text(if(active) "Active privilege" else "Inactive privilege")
   Text("Parent adjustment",style=MaterialTheme.typography.titleSmall)
   OutlinedTextField(reason,{reason=it.take(1000)},label={Text("Reason (required)")},enabled=canAct,modifier=Modifier.fillMaxWidth())
   Text(if(item.optInt("repeatable_minutes")>0) "Grant a timed session when confirming yesterday's recommendation." else "Yesterday's recommendation is confirmed separately.",style=MaterialTheme.typography.bodySmall)
  }},confirmButton={TextButton(enabled=canAct && reason.isNotBlank(),onClick={
   propose("${if(active) "Lose" else "Recover"} ${item.rewardText("title")} · ${reason.trim()}","set_parent_privilege",JSONObject().put("p_family_id",familyId).put("p_teen_id",teen).put("p_privilege_key",item.getString("key")).put("p_active",!active).put("p_expected_version",current!!.getInt("state_version")).put("p_reason",reason.trim()));popup=null
  }) { Text(if(active) "Lose privilege" else "Recover privilege") }},dismissButton={TextButton(onClick={popup=null}) { Text("Cancel") }})
 }
 if(info) AlertDialog(onDismissRequest={info=false},title={Text("Privileges info")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
  listOf("100" to "₡2,500 + skin care + one privilege","96–99" to "₡500 per point above 95 + skin care + one privilege","91–95" to "Skin Care + one privilege","90" to "One privilege","85–89" to "Keep current privileges","75–84" to "Lose one privilege","60–74" to "Lose two or three privileges","0–59" to "Lose all privileges, including skin care").forEach { (score,outcome) -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) { Text(score,Modifier.width(56.dp),style=MaterialTheme.typography.labelLarge);Text(outcome,Modifier.weight(1f)) } }
  Text("A passing day earns one choice. Restore an inactive privilege or grant one timed session, even when that privilege is already active.")
  Text("Use Yesterday's Total Points, including virtual points. Outcomes are cumulative. Double XP requires 100 actual points with no prior virtual conversion. The service records earned XP; confirming rewards does not award it again.")
 }},confirmButton={TextButton(onClick={info=false}) { Text("Close") }})
}

internal fun freezeWarning(state:CoinFreeze?):String {
 if(state?.frozen!=true) return ""
 val days=state.daysRemaining
 return "\nRewards are frozen due to attitude. $days more ${if(days==1) "day" else "days"} of good attitude needed. Continue with this redemption?"
}

@Composable private fun FrozenTag(state:CoinFreeze?) {
 if(state?.frozen==true) Surface(shape=MaterialTheme.shapes.small,color=androidx.compose.ui.graphics.Color(0xffcff1ff),contentColor=androidx.compose.ui.graphics.Color(0xff103953)) {
  Text("❄ Frozen",Modifier.padding(horizontal=10.dp,vertical=4.dp),style=MaterialTheme.typography.labelLarge)
 }
}

private fun Modifier.iceTexture(state:CoinFreeze?):Modifier {
 if(state?.frozen!=true) return this
 val ice=androidx.compose.ui.graphics.Color(0xff86daff)
 return background(androidx.compose.ui.graphics.Brush.linearGradient(
  0f to ice.copy(alpha=.18f),.24f to ice.copy(alpha=.06f),
  .25f to ice.copy(alpha=.15f),.66f to ice.copy(alpha=.03f),1f to ice.copy(alpha=.2f)))
}

internal fun earlyUnlockMessage(days:Int):String {
 require(days in 1..7)
 return "$days more ${if(days==1) "day of good attitude is" else "days of good attitude are"} needed to reach 7 consecutive days. Unlock the phone now?"
}
