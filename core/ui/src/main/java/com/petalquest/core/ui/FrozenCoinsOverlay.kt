package com.petalquest.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.clearAndSetSemantics
import org.json.JSONObject

/** Unknown state blocks spending until an authoritative refresh; eligibility stays on the server. */
data class CoinFreeze(val frozen:Boolean,val daysRemaining:Int)
fun coinFreeze(source:JSONObject?):CoinFreeze? {
 if(source==null || source.opt("frozen") !is Boolean) return null
 val days=source.opt("days_remaining")?.toString()?.toIntOrNull() ?: return null
 if(days !in 0..7) return null
 return CoinFreeze(source.getBoolean("frozen"),days)
}
fun hasFailedAttitude(count:Int)=count>0
fun failedAttitude(day:JSONObject?):Boolean = hasFailedAttitude(day?.optInt("failed_attitude_count",day.optJSONObject("preview")?.optInt("failed_attitude_count") ?: 0) ?: 0)
fun currentPrivilegeTitle(key:String,title:String):String = if(key in setOf("skin-care","skin_care","skincare","make_up_stylist") || title.equals("Make Up stylist",true) || title.equals("Skin care",true)) "Skin Care" else title

@Composable
fun CryingGirl(modifier:Modifier=Modifier) {
 Image(painterResource(R.drawable.natalie_07_crying),"Crying · failed attitude check",modifier,contentScale=ContentScale.Fit)
}

@Composable
fun FrozenCoinsOverlay(freeze:CoinFreeze?,modifier:Modifier=Modifier,content:@Composable (spendable:Boolean)->Unit) {
 var info by remember(freeze) { mutableStateOf(false) }
 val blocked=freeze?.frozen!=false
 Box(modifier) {
  Box(if(blocked) Modifier.clearAndSetSemantics {} else Modifier) { content(!blocked) }
  if(blocked) {
   Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.94f)).clickable(onClickLabel=if(freeze==null) "Coin spending status unavailable" else "Why coins are frozen") { info=true })
   Column(Modifier.align(Alignment.Center).fillMaxWidth().heightIn(min=120.dp).padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterVertically)) {
    Icon(painterResource(R.drawable.pq_frozen_lock),"Frozen coin lock",Modifier.size(36.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
    Text(if(freeze==null) "Coin spending unavailable" else "Coins frozen",style=MaterialTheme.typography.titleMedium)
    Text(if(freeze==null) "Refresh to check spending status" else "Tap for unlock progress",style=MaterialTheme.typography.bodySmall)
   }
  }
 }
 if(info) AlertDialog(onDismissRequest={info=false},title={Text(if(freeze==null) "Coin spending unavailable" else "Coins frozen")},text={Text(if(freeze==null) "Refresh when connected to check coin spending status." else "Only ${freeze.daysRemaining} more days with good attitude to unlock")},confirmButton={TextButton(onClick={info=false}) { Text("Close") }})
}
