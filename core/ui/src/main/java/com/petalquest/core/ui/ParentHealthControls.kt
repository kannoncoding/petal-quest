package com.petalquest.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.ensureActive
import java.time.LocalDate
import java.time.YearMonth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.petalquest.core.network.FamilyService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID
import org.json.JSONObject

/** Parent access is server-authorized. This module has no private vault dependency. */
@Composable
fun ParentHealthControls(service: FamilyService, familyId: String, teenId: String, generation: String, token: suspend () -> String, enabled: Boolean, currentSession: () -> Boolean, refreshToken: Int) {
    val scope = rememberCoroutineScope()
    val familyZone = remember { java.time.ZoneId.of("America/Costa_Rica") }
    var month by remember(familyId,teenId,generation) { mutableStateOf(YearMonth.now(familyZone)) }
    var day by remember(familyId,teenId,generation) { mutableStateOf(LocalDate.now(familyZone)) }
    var picker by remember { mutableStateOf(false) }
    var pickedYear by remember { mutableStateOf(month.year.toString()) }
    var pickedMonth by remember { mutableIntStateOf(month.monthValue) }
    var refresh by remember { mutableIntStateOf(0) }
    var data by remember(familyId,teenId,generation,month) { mutableStateOf<JSONObject?>(null) }
    var forecast by remember(familyId,teenId,generation,refresh,refreshToken,enabled) { mutableStateOf<CycleForecastResult?>(null) }
    var forecastStatus by remember(familyId,teenId,generation,refresh,refreshToken,enabled) { mutableStateOf("Loading estimate…") }
    var installations by remember(familyId,teenId,generation,month) { mutableStateOf(emptyList<FamilyService.HealthInstallation>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var selected by remember(familyId,teenId,generation) { mutableStateOf<FamilyService.HealthInstallation?>(null) }
    var typed by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    val requestIds = rememberSaveable(familyId,teenId,generation) { HashMap<String,String>() }
    val requested = remember(familyId,teenId,generation) { mutableStateMapOf<String,Boolean>() }
    LaunchedEffect(familyId,teenId,generation,month,refresh,refreshToken,enabled) {
        data=null;installations=emptyList();selected=null;message=""
        if(!enabled) { busy=false;return@LaunchedEffect }
        if(teenId.isBlank()) { message="Select a teen to view shared health status.";return@LaunchedEffect }
        busy=true
        try {
            val result=service.rpc("get_parent_health_month",token(),JSONObject().put("p_family_id",familyId).put("p_teen_id",teenId).put("p_month_start",month.atDay(1).toString()))
            coroutineContext.ensureActive()
            check(currentSession() && result.optString("family_id")==familyId && result.optString("teen_id")==teenId && result.optString("period_start")==month.atDay(1).toString())
            val items=result.optJSONArray("installations")
            installations=if(items==null) emptyList() else (0 until items.length()).map { val item=items.getJSONObject(it);FamilyService.HealthInstallation(item.getString("installation_id"),item.getString("enrollment_generation"),item.optString("latest_wipe_status").takeUnless { it=="null" || it.isBlank() }) }
            installations.filter { it.wipeStatus=="expired" }.forEach { requestIds.remove(it.installationId+":"+it.enrollmentGeneration) }
            data=result

        } catch(cancel:CancellationException) { throw cancel } catch(_:Exception) { message="Shared health status is unavailable. Refresh to try again." } finally { busy=false }
    }
    LaunchedEffect(familyId,teenId,generation,refresh,refreshToken,enabled) {
        forecast=null
        forecastStatus="Estimate unavailable"
        if (!enabled || teenId.isBlank() || !currentSession()) return@LaunchedEffect
        forecastStatus="Loading estimate…"
        try {
            val source=service.rpc("get_parent_cycle_estimate",token(),JSONObject().put("p_family_id",familyId).put("p_teen_id",teenId))
            coroutineContext.ensureActive()
            check(currentSession())
            val published = readParentCycleEstimate(source,familyId,teenId,LocalDate.now(familyZone))
            coroutineContext.ensureActive()
            if (currentSession()) { forecast=published.forecast;forecastStatus=published.availability }
        } catch(cancel:CancellationException) { throw cancel }
        catch(_:Exception) { forecast=null;forecastStatus="Estimate unavailable · Refresh to try again" }
    }
    val visibleForecast=if(enabled && currentSession()) forecast else null
    TeenCycleForecastBanner(visibleForecast,if(enabled && currentSession()) forecastStatus else "Estimate unavailable")
    val highPain=data?.optJSONArray("high_pain_dates")?.let { dates -> (0 until dates.length()).map { dates.optString(it) }.toSet() }.orEmpty()
    val periods=data?.optJSONArray("period_ranges")
    val asOf=data?.optString("as_of_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val available=data?.optBoolean("shared_status_available")==true
    PetalCard(modifier=Modifier.fillMaxWidth()) {
        TextButton(modifier=Modifier.fillMaxWidth(),contentPadding=PaddingValues(0.dp),
            onClick={pickedYear=month.year.toString();pickedMonth=month.monthValue;picker=true}) {
            Text(month.month.getDisplayName(java.time.format.TextStyle.FULL,java.util.Locale.US)+" "+month.year,
                style=MaterialTheme.typography.titleMedium)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(modifier=Modifier.weight(1f),contentPadding=PaddingValues(2.dp),onClick={month=month.minusMonths(1);day=month.atDay(1)}) { Text("Previous month") }
            TextButton(modifier=Modifier.weight(1f),contentPadding=PaddingValues(2.dp),onClick={month=month.plusMonths(1);day=month.atDay(1)}) { Text("Next month") }
        }
    }
    ParentPeriodCalendar(month,day,if(enabled && currentSession()) periods else null,LocalDate.now(familyZone),visibleForecast) { day=it }
    PetalSectionCard(title="Shared status · $day") {
        Text(when { busy || !available || asOf==null -> "Unavailable";day>asOf -> "Unavailable";day.toString() in highPain -> "High pain levels";else -> "Regular status" })
        TextButton(onClick={help=true}) { Text("About shared status") }
    }
    if(help) AlertDialog(onDismissRequest={help=false},title={Text("About shared status")},text={Text("Regular status means no high pain alert was shared for this date. It does not describe a normal medical record. Private notes and numerical pain scores stay on the Teen device.")},confirmButton={TextButton(onClick={help=false}) { Text("Close") }})
    if(picker) AlertDialog(onDismissRequest={picker=false},title={Text("Choose month and year")},text={Column {
        OutlinedTextField(pickedYear,{pickedYear=it.filter(Char::isDigit).take(4)},label={Text("Year (1900–2100)")},singleLine=true)
        Row { TextButton(onClick={pickedMonth=if(pickedMonth==1) 12 else pickedMonth-1}) { Text("Previous") };Text(java.time.Month.of(pickedMonth).name);TextButton(onClick={pickedMonth=if(pickedMonth==12) 1 else pickedMonth+1}) { Text("Next") } }
    }},confirmButton={TextButton(enabled=(pickedYear.toIntOrNull() ?: 0) in 1900..2100,onClick={month=YearMonth.of(pickedYear.toInt(),pickedMonth);day=if(month==YearMonth.now(familyZone)) LocalDate.now(familyZone) else month.atDay(1);picker=false}) { Text("Select") }},dismissButton={TextButton(onClick={picker=false}) { Text("Cancel") }})
    if(busy) CircularProgressIndicator()
    if(message.isNotBlank()) Text(message)
    OutlinedButton(enabled=enabled && !busy,onClick={refresh++}) { Text("Refresh shared status") }
    if(teenId.isNotBlank() && currentSession()) key(familyId,teenId,generation) {
        ParentCycleHistory(service,familyId,teenId,token,refresh,refreshToken,currentSession) { refresh++ }
    }
    TextButton(onClick={expanded=!expanded}) { Text("Health device controls") }
    if(expanded) PetalSectionCard {
        Text("Remote deletion permanently removes the selected Teen device's health log when it reconnects.")
        installations.forEach { installation ->
            Text("Teen device "+installation.installationId.replace("-", "").takeLast(6).uppercase())
            Text(when(installation.wipeStatus) { "done"->"Deletion completed";"expired"->"Deletion expired";"claimed"->"Deletion accepted by device";"requested"->"Deletion requested; device must reconnect";else->if(requested[installation.installationId]==true) "Deletion requested; refresh for status" else "No current deletion request" })
            OutlinedButton(enabled=enabled && !busy && currentSession(),onClick={selected=installation;typed=""}) { Text(if(requestIds.containsKey(installation.installationId+":"+installation.enrollmentGeneration)) "Retry device deletion request" else "Delete this device’s health log remotely") }
        }
        if(installations.isEmpty()) Text("No scoped health devices available.")
    }
    selected?.let { installation ->
        val installationId = installation.installationId
        val requestKey = installationId + ":" + installation.enrollmentGeneration
        AlertDialog(onDismissRequest = { if (!busy) { selected = null; typed = "" } },
            title = { Text("Permanently delete Teen device " + installationId.replace("-", "").takeLast(6).uppercase() + " health log?") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("All private health records on this Teen device and its shared period date ranges are queued for irreversible deletion. The device must reconnect before the request expires (30 days). This cannot be undone. Existing exported backups are not deleted. Type DELETE to confirm.")
                OutlinedTextField(typed, { typed = it }, label = { Text("Type DELETE") }, singleLine = true, enabled = !busy)
            } },
            confirmButton = { TextButton(enabled = enabled && !busy && currentSession() && typed == "DELETE", onClick = {
                val requestId = requestIds.getOrPut(requestKey) { UUID.randomUUID().toString() }
                busy = true; typed = ""; selected = null
                scope.launch {
                    try {
                        check(currentSession())
                        service.requestHealthWipe(token(), installationId, installation.enrollmentGeneration, requestId)
                        requested[installationId] = true
                        message = "Deletion request accepted. The Teen device must reconnect before the request expires (30 days). Refresh for status."
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { message = "Deletion was not confirmed. Retry uses the same request identifier; refresh status before assuming it failed." }
                    finally { busy = false }
                }
            }) { Text("Request permanent deletion") } },
            dismissButton = { TextButton(enabled = !busy, onClick = { selected = null; typed = "" }) { Text("Cancel") } })
    }
}

/** Shared date presentation only; receives no journal records or numerical pain scores. */
@Composable
fun ParentPeriodCalendar(month: YearMonth, selectedDay: LocalDate, periodRanges: org.json.JSONArray?, today: LocalDate, forecast: CycleForecastResult? = null, onDay: (LocalDate) -> Unit) {
    PetalSectionCard {
        Row(Modifier.fillMaxWidth()) {
            listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach { weekday ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(weekday, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        val offset=month.atDay(1).dayOfWeek.value%7
        for(week in 0 until (offset+month.lengthOfMonth()+6)/7) Row(Modifier.fillMaxWidth()) {
            for(column in 0..6) {
                val number=week*7+column-offset+1
                if(number !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f).height(44.dp))
                else {
                    val date=month.atDay(number)
                    val period=periodRanges?.let { rows -> (0 until rows.length()).any { i -> val row=rows.getJSONObject(i);date.toString()>=row.optString("start_date") && date.toString()<=row.optString("end_date") } }==true
                    val border=if(date==selectedDay || date==today) MaterialTheme.colorScheme.primary else Color.Transparent
                    Box(Modifier.weight(1f).height(44.dp).background(if(period) MaterialTheme.colorScheme.errorContainer else if(forecast?.contains(date)==true) MaterialTheme.colorScheme.primary.copy(alpha=.10f) else Color.Transparent).border(if(date==selectedDay) 2.dp else 1.dp,border).clickable { onDay(date) },contentAlignment=Alignment.Center) { Text(number.toString() + (if(!period && forecast?.contains(date)==true) "◦" else ""),color=if(period) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface) }
                }
            }
        }
    }
}
