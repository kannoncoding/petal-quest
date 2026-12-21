package com.petalquest.core.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.petalquest.core.network.FamilyService
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

fun cycleTitle(iso:String):String {
    val date=LocalDate.parse(iso)
    val locale=Locale.forLanguageTag("es")
    val weekday=date.dayOfWeek.getDisplayName(TextStyle.FULL,locale).replaceFirstChar { it.uppercase() }
    val month=date.month.getDisplayName(TextStyle.FULL,locale).replaceFirstChar { it.uppercase() }
    return "$weekday ${date.dayOfMonth} de $month, ${date.year}"
}

@Composable fun CycleRecordCard(start:String,end:String?,paused:Boolean=false,open:()->Unit) {
    PetalCard(onClick=open,modifier=Modifier.fillMaxWidth(),enabled=!paused) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(cycleTitle(start),style=MaterialTheme.typography.titleMedium)
            Text(when { paused -> "Paused";end==null -> "Ongoing";else -> "End · ${cycleTitle(end)}" })
        }
    }
}

@Composable private fun EditDate(label:String,date:LocalDate,change:(LocalDate)->Unit) {
    val context=LocalContext.current
    FilledTonalButton(modifier=Modifier.fillMaxWidth(),onClick={
        DatePickerDialog(context,{_,y,m,d->change(LocalDate.of(y,m+1,d))},date.year,date.monthValue-1,date.dayOfMonth).show()
    }) { Text("$label · ${cycleTitle(date.toString())}") }
}

@Composable internal fun ParentCycleHistory(service:FamilyService,family:String,teen:String,token:suspend ()->String,
    refresh:Int,external:Int,active:()->Boolean,reload:()->Unit) {
    var expanded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var records by remember(refresh,external) { mutableStateOf<List<JSONObject>?>(null) }
    var selected by remember(refresh,external) { mutableStateOf<JSONObject?>(null) }
    val scope=rememberCoroutineScope()
    fun args()=JSONObject().put("p_family_id",family).put("p_teen_id",teen)
    LaunchedEffect(refresh,external) {
        try {
            val rows=service.rpc("parent_cycle_records",token(),args()).getJSONArray("records")
            if(active()) records=List(rows.length()) { rows.getJSONObject(it) }
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { if(active()) message="Cycle history unavailable. Refresh shared status." }
    }
    if(records?.any { it.optBoolean("pending") }==true) Text("Estimate pending · waiting for Teen sync")
    FilledTonalButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()) { Text(if(expanded) "Close Cycle History" else "Cycle History") }
    if(!expanded) return
    if(message.isNotEmpty()) Text(message)
    if(records?.isEmpty()==true) Text("No shared cycles")
    records?.forEach { row ->
        CycleRecordCard(row.getString("start_date"),if(row.isNull("end_date")) null else row.getString("end_date")) {
            if(!busy) selected=row
        }
    }
    val row=selected ?: return
    val today=LocalDate.now(ZoneId.of("America/Costa_Rica"))
    var start by remember(row) { mutableStateOf(LocalDate.parse(row.getString("start_date"))) }
    var ongoing by remember(row) { mutableStateOf(row.isNull("end_date")) }
    var end by remember(row) { mutableStateOf(if(ongoing) today else LocalDate.parse(row.getString("end_date"))) }
    val through=if(ongoing) today else end
    val valid=start<=through && through<=today && records.orEmpty().none { other ->
        other!==row && other.getString("start_date")<=through.toString() &&
            (other.isNull("end_date") || other.getString("end_date")>=start.toString())
    }
    AlertDialog(onDismissRequest={if(!busy) selected=null},title={Text(cycleTitle(start.toString()))},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            EditDate("Period start date",start) { start=it }
            Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(ongoing,{ongoing=it})
                Text("Ongoing")
            }
            if(!ongoing) EditDate("Period end date",end) { end=it }
            if(!valid) Text("Check date order, future dates and overlapping cycles.")
        }
    },dismissButton={TextButton(enabled=!busy,onClick={selected=null}) { Text("Cancel") }},
    confirmButton={Button(enabled=valid && !busy,onClick={
        busy=true
        val request=args().put("p_record_id",row.getString("record_id")).put("p_version",row.getString("version"))
            .put("p_start",start.toString()).put("p_end",if(ongoing) JSONObject.NULL else end.toString())
        scope.launch {
            try {
                val auth=token()
                if(!active()) return@launch
                val response=service.rpc("edit_shared_cycle",auth,request)
                message=when(response.getString("status")) {
                    "saved" -> "Shared dates saved."
                    "paused" -> "Review the paused period on the Teen phone first."
                    else -> "This cycle changed. Review the refreshed dates before editing again."
                }
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { message="Save unconfirmed. Refresh and check shared dates." }
            finally { busy=false;selected=null;if(active()) reload() }
        }
    }) { Text("Save changes") }})
}
