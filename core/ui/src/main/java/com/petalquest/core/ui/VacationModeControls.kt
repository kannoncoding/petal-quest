package com.petalquest.core.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.petalquest.core.network.FamilyService
import java.time.LocalDate
import java.util.Locale
import org.json.*

@Composable
fun VacationModeControls(data:JSONObject,enabled:Boolean,service:FamilyService,token:suspend()->String,
 propose:(String,String,JSONObject)->Unit) {
 var start by remember { mutableStateOf("2026-11-28") }
 var end by remember { mutableStateOf("") }
 var schoolFrom by remember { mutableStateOf("") }
 var showRules by remember { mutableStateOf(false) }
 val policy=data.optJSONObject("vacation")
 val family=data.optString("family_id")
 val expected=policy?.optString("latest_version")?.takeUnless { it.isBlank() || it=="null" } ?: JSONObject.NULL
 val today=LocalDate.now(java.time.ZoneId.of("America/Costa_Rica"))
 val first=runCatching { LocalDate.parse(start) }.getOrNull()
 val last=runCatching { LocalDate.parse(end) }.getOrNull()
 val returnDate=runCatching { LocalDate.parse(schoolFrom) }.getOrNull()
 val dateError=when {
  first==null || !first.isAfter(today) -> "Choose a first vacation day after today."
  end.isNotBlank() && (last==null || last.isBefore(first)) -> "The last vacation day must be on or after the first vacation day."
  else -> null
 }
 Text("Vacation mode",style=MaterialTheme.typography.headlineSmall)
 PetalStatusBadge(if(policy?.optBoolean("active")==true) "Vacation mode is active" else "Starts November 28, 2026",PetalStatusTone.Success)
 Text("School reminders end after November 27. Daily maximum: 100 points. Passing score: 90.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
 TextButton(onClick={showRules = !showRules}) { Text(if(showRules) "Hide vacation rules" else "How vacation duties change") }
 if(showRules) PetalSectionCard("Vacation duties") {
 Text("Lunchbag + shower + room becomes shower + room. Homework/study is removed. Next-day preparation becomes room clean up.")
 Text("Removed points are shared proportionally among eligible remaining duties. Water plants, drink water, research, draw/dance, closet/shoes, declutter and Hikari Shop keep their points.")
 }
 PetalSectionCard {
  Text("Schedule a vacation",style=MaterialTheme.typography.titleMedium)
  VacationDateField(start,"First vacation day",enabled) { start=it }
  VacationDateField(end,"Last vacation day · optional",enabled) { end=it }
  if(end.isNotBlank()) TextButton(enabled=enabled,onClick={end=""}) { Text("Clear last vacation day") }
  Text("Schedule changes start after today. Existing day records retain their original rules.")
  dateError?.let { Text(it,color=MaterialTheme.colorScheme.error) }
  Button(enabled=enabled && dateError==null,onClick={
   propose("Schedule vacation from $start"+(if(end.isBlank()) " until a Parent ends it." else " through $end.")+" Existing records are preserved.","set_vacation_schedule",
    JSONObject().put("p_family_id",family).put("p_start_date",start).put("p_end_date",end.takeIf { it.isNotBlank() } ?: JSONObject.NULL).put("p_expected_version",expected))
  }) { Text("Save changes") }
 }
 Spacer(Modifier.height(12.dp))
 PetalSectionCard("Return to school duties") {
 VacationDateField(schoolFrom,"School duties resume",enabled) { schoolFrom=it }
 Text("Use this separate return date to end vacation mode. This restores the ordinary duty catalogue. A new school-term reminder calendar must be confirmed separately.")
 if(schoolFrom.isNotBlank() && (returnDate==null || !returnDate.isAfter(today))) Text("Choose a return date after today.",color=MaterialTheme.colorScheme.error)
 OutlinedButton(enabled=enabled && returnDate?.isAfter(today)==true,onClick={propose("Restore school duties from $schoolFrom. Existing records are preserved.","end_vacation_mode",JSONObject().put("p_family_id",family).put("p_effective_from",schoolFrom).put("p_expected_version",expected))}) { Text("Save changes") }
 }
 policy?.optJSONArray("schedule")?.let { rows -> if(rows.length()>0) {
  Text("Scheduled changes",style=MaterialTheme.typography.titleMedium)
  for(i in 0 until rows.length()) {
   val row=rows.getJSONObject(i)
   val changeId=row.optString("id").takeUnless { it.isBlank() || it=="null" }
   val effective=row.optString("effective_from")
   val future=runCatching { LocalDate.parse(effective).isAfter(today) }.getOrDefault(false)
   val mode=if(row.optBoolean("enabled")) "Vacation" else "School duties"
   val canCancel=enabled && future && changeId!=null
   val cancelChange={
    propose("Delete the $mode scheduled change effective $effective? Only this transition will be deleted. Other scheduled changes and existing day records stay unchanged.",
     "cancel_vacation_change",JSONObject().put("p_family_id",family).put("p_change_id",changeId).put("p_expected_version",expected))
   }
   PetalSectionCard(modifier=Modifier.fillMaxWidth().clickable(enabled=canCancel,onClickLabel="Delete scheduled change",onClick=cancelChange)) {
    Text("$effective · $mode",style=MaterialTheme.typography.titleMedium)
    if(future) TextButton(enabled=canCancel,onClick=cancelChange) { Text("Delete") }
    else Text("Already applied",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
   }
  }
 } }
}

@Composable
private fun VacationDateField(value:String,label:String,enabled:Boolean,onDateSelected:(String)->Unit) {
 val context=LocalContext.current
 Box(Modifier.fillMaxWidth()) {
  OutlinedTextField(value=value,onValueChange={},readOnly=true,enabled=enabled,
   label={Text(label)},placeholder={Text("Select a date")},
   modifier=Modifier.fillMaxWidth().clearAndSetSemantics {})
  Box(Modifier.matchParentSize()
   .semantics { contentDescription="$label: ${value.ifBlank { "Select a date" }}" }
   .clickable(enabled=enabled,onClickLabel="Choose date") {
    val initial=runCatching { LocalDate.parse(value) }.getOrElse { LocalDate.now(java.time.ZoneId.of("America/Costa_Rica")).plusDays(1) }
    DatePickerDialog(context,{_,year,month,day ->
     onDateSelected(String.format(Locale.ROOT,"%04d-%02d-%02d",year,month+1,day))
    },initial.year,initial.monthValue-1,initial.dayOfMonth).apply { window?.let { com.petalquest.core.ui.applyScreenCapture(it) } }.show()
   })
 }
}
