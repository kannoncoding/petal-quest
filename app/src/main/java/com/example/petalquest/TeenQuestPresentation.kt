package com.example.petalquest

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.petalquest.core.data.PendingOperation
import com.petalquest.core.ui.*
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun JSONObject.teenValue(key:String)=optString(key).takeUnless { it.isBlank() || it=="null" }
internal fun teenTaskId(task:JSONObject)=task.teenValue("id") ?: task.optString("occurrence_id")
internal fun teenTaskCorrection(task:JSONObject,corrections:List<JSONObject>)=corrections.filter { it.optString("occurrence_id")==teenTaskId(task) }.maxByOrNull { it.optString("created_at","")+it.optString("id","") }
internal fun teenEffectiveStatus(current:String?,correction:String?)=correction?.takeIf { it.isNotBlank() && it!="null" } ?: current?.takeIf { it.isNotBlank() && it!="null" } ?: "open"
internal fun teenTaskStatus(task:JSONObject,corrections:List<JSONObject>)=teenEffectiveStatus(task.teenValue("status"),teenTaskCorrection(task,corrections)?.teenValue("outcome"))
internal fun teenTaskQueued(task:JSONObject,pending:List<PendingOperation>)=pending.any {
 it.kind=="QUEST_SUBMIT" && runCatching { JSONObject(it.canonicalPayload).optString("occurrence_id")==teenTaskId(task) }.getOrDefault(false)
}
internal fun teenActionable(status:String,submissionReady:Boolean,queued:Boolean)=status in listOf("open","returned") && submissionReady && !queued
internal fun teenTaskActionable(task:JSONObject,corrections:List<JSONObject>,pending:List<PendingOperation>)=
 teenActionable(teenTaskStatus(task,corrections),task.optBoolean("submission_ready",true),teenTaskQueued(task,pending))

private val teenZone=ZoneId.of("America/Costa_Rica")
internal fun teenTimestamp(value:String):String {
 val text=value.trim()
 val instant=runCatching { Instant.parse(text) }.getOrNull()
  ?: runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
  ?: runCatching { LocalDateTime.parse(text).atZone(teenZone).toInstant() }.getOrNull()
 if(instant!=null) return DateTimeFormatter.ofPattern("EEEE d, MMMM yyyy h:mm a",Locale.US).withZone(teenZone).format(instant)
 return runCatching { LocalDate.parse(text).format(DateTimeFormatter.ofPattern("EEEE d, MMMM yyyy",Locale.US)) }.getOrDefault("")
}
internal fun teenDueSuffix(value:String)=teenTimestamp(value).takeIf { it.isNotBlank() }?.let { " · due $it" } ?: ""
internal fun teenApprovalLabel(correction:JSONObject?)=correction?.teenValue("created_at")?.let(::teenTimestamp)?.takeIf { it.isNotBlank() }?.let { "Parent Approved at $it" } ?: "Approved!"
internal fun teenAuthoredNote(note:String?):String?=note?.trim()?.takeUnless {
 it.isBlank() || it=="null" || it.equals("Parent approved",true) || it.equals("Approved by parent",true) ||
 it.startsWith("Parent approved without Teen",true) || it.startsWith("Parent approved without a Teen",true) ||
 it.startsWith("Approved by a parent. Earnings are confirmed",true)
}

/** The displayed total contains protection once; segments never exceed that total. */
internal fun teenProgressSegments(progress:TodayProgress):Pair<Int,Int> {
 val total=progress.portraitScore.coerceIn(0,100)
 val confirmed=if(progress.finalized) total else (progress.approved+progress.virtualProtection.coerceAtLeast(0)).coerceIn(0,total)
 return confirmed to (total-confirmed).coerceAtLeast(0)
}

@Composable
internal fun TeenQuestCard(task:JSONObject,corrections:List<JSONObject>,reminders:List<JSONObject>,pending:List<PendingOperation>,busy:Boolean,gradient:Boolean=false,onOpen:()->Unit) {
 val status=teenTaskStatus(task,corrections)
 val correction=teenTaskCorrection(task,corrections)
 val queued=teenTaskQueued(task,pending)
 val tone=if(queued) PetalStatusTone.Pending else petalStatusTone(status)
 val tint=petalStatusColor(tone)
 Card(onClick=onOpen,enabled=!busy,modifier=Modifier.fillMaxWidth()) {
  val cardGradient=PetalCardGradient.TeenQuests.takeIf { gradient && !busy }
  Column(Modifier.fillMaxWidth().petalCardGradient(cardGradient).padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
   val copy=taskDisplayCopy(task)
   Text(copy.title,style=MaterialTheme.typography.titleMedium)
   TaskDescriptionList(copy.description)
   if(isOptionalTask(task)) PetalOptionalBadge()
   Text("${task.optString("points_snapshot")} points"+teenDueSuffix(task.optString("due_at")),color=tint)
   val statusLabel=when {
    queued -> "Pending send · saved locally"
    status=="approved" -> teenApprovalLabel(correction)
    status in listOf("pending","submitted","pending_review") -> "Awaiting parent review"
    status=="excused" -> "Excused by a parent"
    status=="open" -> "Ready to complete"
    status=="returned" -> "Returned for changes"
    else -> status.replace('_',' ')
   }
   Text(statusLabel,color=tint)
   if(status!="approved") (correction?.teenValue("created_at") ?: listOf("reviewed_at","approved_at","rejected_at","returned_at").firstNotNullOfOrNull { task.teenValue(it) })?.let(::teenTimestamp)?.takeIf { it.isNotBlank() }?.let { Text(it,style=MaterialTheme.typography.bodySmall,color=tint) }
   TaskReminderCards(reminders,teenTaskId(task))
   correction?.teenValue("reason")?.let(::teenAuthoredNote)?.let { Text(it,color=tint) }
   listOf("review_note","review_notes","decision_note").mapNotNull { teenAuthoredNote(task.teenValue(it)) }.distinct().forEach { Text(it,color=tint) }
   if(status in listOf("open","returned")) Button(shape=MaterialTheme.shapes.medium,enabled=!busy && !queued && task.optBoolean("submission_ready",true),onClick=onOpen) { Text(if(status=="returned") "Review & resubmit" else "Open quest") }
  }
 }
}
