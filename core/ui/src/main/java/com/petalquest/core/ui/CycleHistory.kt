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
        DatePickerDialog(context,{_,y,m,d->change(LocalDate.of(y,m+1,d))},date.year,date.monthValue-1,date.dayOfMonth).apply { window?.let { com.petalquest.core.ui.applyScreenCapture(it) } }.show()
    }) { Text("$label · ${cycleTitle(date.toString())}") }
}

@Composable internal fun ParentCycleHistory(service:FamilyService,family:String,teen:String,token:suspend ()->String,
    refresh:Int,external:Int,active:()->Boolean,reload:()->Unit) {
    var expanded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var records by remember { mutableStateOf<List<JSONObject>?>(null) }
    var selected by remember { mutableStateOf<JSONObject?>(null) }
    val scope=rememberCoroutineScope()
    fun args()=JSONObject().put("p_family_id",family).put("p_teen_id",teen)
    var receipt by remember { mutableStateOf<String?>(null) }
    receipt?.let { summary ->
        AlertDialog(onDismissRequest={receipt=null},title={Text("Cycle dates saved")},
            text={Text(summary)},confirmButton={TextButton(onClick={receipt=null}) { Text("OK") }})
    }
    LaunchedEffect(refresh,external) {
        try {
            val rows=service.rpc("parent_cycle_records",token(),args()).getJSONArray("records")
            if(active()) { records=List(rows.length()) { rows.getJSONObject(it) };message="" }
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { if(active()) { records=null;message="Cycle history unavailable. Refresh shared status." } }
    }
    if(records?.any { it.optBoolean("pending") }==true) Text("Estimate pending · waiting for Teen sync")
    FilledTonalButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()) { Text(if(expanded) "Close Cycle History" else "Cycle History") }
    Button(onClick={
        expanded=true
        selected=JSONObject().put("record_id",java.util.UUID.randomUUID().toString())
            .put("start_date",LocalDate.now(ZoneId.of("America/Costa_Rica")).toString())
    },enabled=!busy && records!=null,modifier=Modifier.fillMaxWidth()) { Text("Create new cycle") }
    if(!expanded && message.isEmpty()) return
    if(message.isNotEmpty()) Text(message)
    if(records?.isEmpty()==true) Text("No shared cycles")
    records?.forEach { row ->
        CycleRecordCard(row.getString("start_date"),if(row.isNull("end_date")) null else row.getString("end_date")) {
            if(!busy) selected=row
        }
    }
    val row=selected ?: return
    val creating=!row.has("version")
    val today=LocalDate.now(ZoneId.of("America/Costa_Rica"))
    var start by remember(row) { mutableStateOf(LocalDate.parse(row.getString("start_date"))) }
    var ongoing by remember(row) { mutableStateOf(row.isNull("end_date")) }
    var end by remember(row) { mutableStateOf(if(ongoing) today else LocalDate.parse(row.getString("end_date"))) }
    var error by remember(row) { mutableStateOf("") }
    var stale by remember(row) { mutableStateOf(false) }
    val through=if(ongoing) today else end
    val valid=records!=null && start<=through && through<=today && records.orEmpty().none { other ->
        other.getString("version")!=row.optString("version") && other.getString("start_date")<=through.toString() &&
            (other.isNull("end_date") || other.getString("end_date")>=start.toString())
    }
    AlertDialog(onDismissRequest={if(!busy) selected=null},title={Text(if(creating) "Create new cycle" else cycleTitle(start.toString()))},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(error.isNotEmpty()) Text(error,color=MaterialTheme.colorScheme.error)
            if(!busy && !stale) {
            EditDate(if(creating) "Starting date" else "Period start date",start) { start=it }
            Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(ongoing,{ongoing=it})
                Text("Ongoing · uncheck to set the end date")
            }
            if(!ongoing) EditDate(if(creating) "End date" else "Period end date",end) { end=it }
            if(!valid) Text("Check date order, future dates and overlapping cycles.")
            }
        }
    },dismissButton={TextButton(enabled=!busy,onClick={selected=null}) { Text("Cancel") }},
    confirmButton={Button(enabled=valid && !busy && !stale,onClick={
        error=""
        busy=true
        val request=args().put("p_record_id",row.getString("record_id")).apply { if(!creating) put("p_version",row.getString("version")) }
            .put("p_start",start.toString()).put("p_end",if(ongoing) JSONObject.NULL else end.toString())
        scope.launch {
            try {
                val auth=token()
                if(!active()) return@launch
                val response=service.rpc(if(creating) "create_shared_cycle" else "edit_shared_cycle",auth,request)
                if(!active()) return@launch
                when(response.getString("status")) {
                    "saved" -> {
                        val rows=service.rpc("parent_cycle_records",auth,args()).getJSONArray("records")
                        if(!active()) return@launch
                        val fresh=List(rows.length()) { rows.getJSONObject(it) }
                        val verified=fresh.any {
                            it.getString("record_id")==row.getString("record_id") &&
                            it.getString("start_date")==start.toString() &&
                            (if(ongoing) it.isNull("end_date") else it.optString("end_date")==end.toString())
                        }
                        records=fresh
                        if(verified) {
                            selected=null
                            receipt=cycleTitle(start.toString())+"\n"+(if(ongoing) "Ongoing" else "End · "+cycleTitle(end.toString()))
                        } else {
                            stale=true
                            error="The shared dates differ. Close and review the latest dates."
                        }
                        reload()
                    }
                    "not_ready" -> error="Open Cycle on the updated Teen phone with date sharing enabled. Let it sync, then try again."
                    "multiple_devices" -> error="Multiple Teen devices share dates. Check the active family connections before creating a cycle."
                    "invalid_dates" -> error="Check the start and end dates. Future dates are unavailable."
                    "overlap" -> { error="These dates overlap a shared cycle. Choose different dates.";reload() }
                    "paused" -> error=if(ongoing) "Tracking is paused. Uncheck Ongoing and choose the end date." else "The service blocked this change because tracking is paused. Check the server update."
                    else -> {
                        stale=true
                        error="This cycle changed. Close and review the refreshed dates."
                        reload()
                    }
                }
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { error="Could not verify the shared dates. Check your connection, then refresh Cycle History." }
            finally { busy=false }
        }
    }) { Text(if(busy) "Saving…" else if(creating) "Save" else "Save changes") }})
}
