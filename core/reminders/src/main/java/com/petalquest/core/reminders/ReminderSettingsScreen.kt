package com.petalquest.core.reminders

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.*
import java.util.UUID
import com.petalquest.core.ui.PetalSectionCard
import com.petalquest.core.ui.PetalActionButton

/** Host owns permission launcher and supplies an already authenticated ownership binding. */
@Composable
fun ReminderSettingsScreen(runtime: ReminderRuntime, ownership: ReminderOwnership,
    onRequestNotificationPermission: () -> Unit, modifier: Modifier = Modifier,
    onPersonalChanged: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var exact by remember { mutableStateOf(runtime.canScheduleExact()) }
    val exactAccess = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        exact = runtime.canScheduleExact()
        scope.launch { runtime.rebuild() }
    }
    var rows by remember(ownership) { mutableStateOf(emptyList<PersonalReminder>()) }
    var editingId by remember(ownership) { mutableStateOf<String?>(null) }
    var title by remember(ownership) { mutableStateOf("") }
    var time by remember(ownership) { mutableStateOf("") }
    var date by remember(ownership) { mutableStateOf("") }
    var zone by remember(ownership) { mutableStateOf(ReminderRuntime.FAMILY_ZONE) }
    var weekdays by remember(ownership) { mutableStateOf(emptySet<DayOfWeek>()) }
    var quietStart by remember(ownership) { mutableStateOf("") }
    var quietEnd by remember(ownership) { mutableStateOf("") }
    var snooze by remember(ownership) { mutableStateOf("") }
    var message by remember(ownership) { mutableStateOf("") }
    var editorOpen by remember(ownership) { mutableStateOf(false) }
    var mutationPending by remember(ownership) { mutableStateOf(false) }
    var preferencesOpen by remember(ownership) { mutableStateOf(false) }
    LaunchedEffect(ownership) {
        try {
            rows = runtime.personalReminders(ownership)
            val configuration = runtime.configuration(ownership)
            quietStart = configuration.quietHours?.start?.toString().orEmpty()
            quietEnd = configuration.quietHours?.end?.toString().orEmpty()
            snooze = configuration.snoozeMinutes?.toString().orEmpty()
        } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch (_: IllegalStateException) { rows = emptyList() }
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("YOUR ROUTINES / YOUR PACE", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Text("Make room for you", style = MaterialTheme.typography.displayMedium)
        PetalSectionCard("Notification settings") {
            Text("Android may delay delivery.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onRequestNotificationPermission) { Text("Check notification permission") }
            if (Build.VERSION.SDK_INT >= 31 && !exact) {
                Text("Allow alarms and reminders for delivery at the scheduled time.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    exactAccess.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:${context.packageName}")))
                }) { Text("Allow scheduled reminder times") }
            }
        }
        if (ownership.role == "teen") PetalActionButton(if(editorOpen) "Close reminder editor" else "+ Add reminder", {
            editingId = null; title = ""; time = ""; date = ""
            weekdays = emptySet(); zone = ReminderRuntime.FAMILY_ZONE
            editorOpen = !editorOpen
        }, enabled = !mutationPending)
        if(editorOpen) {
        Text(if(editingId == null) "New personal reminder" else "Edit reminder", style = MaterialTheme.typography.titleMedium)
        if (editingId == null && ownership.sharingAccount != null) {
            Text("Parents can see the title and schedule of new reminders.", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Reminder title") })
        OutlinedTextField(value = time, onValueChange = { time = it }, label = { Text("Time (HH:mm)") })
        OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("One-off date (YYYY-MM-DD), or choose weekdays") })
        DayOfWeek.values().toList().chunked(2).forEach { days ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                days.forEach { day ->
                    FilterChip(selected = day in weekdays,
                        onClick = { weekdays = if (day in weekdays) weekdays - day else weekdays + day },
                        label = { Text(day.name.take(3).lowercase().replaceFirstChar { it.uppercase() }) })
                }
            }
        }
        OutlinedTextField(value = zone, onValueChange = { zone = it }, label = { Text("Time zone (IANA name)") })
        Text("Family schedules use America/Costa_Rica. This time zone applies to your personal reminder.")
        Button(enabled = !mutationPending, onClick = {
            if (mutationPending) return@Button
            mutationPending = true
            scope.launch {
                try {
                    runtime.savePersonal(ownership, PersonalReminder(id = editingId ?: UUID.randomUUID().toString(), title = title.trim(), time = LocalTime.parse(time),
                        weekdays = weekdays, oneOffDate = date.takeIf { it.isNotBlank() }?.let(LocalDate::parse), zoneId = zone))
                    onPersonalChanged()
                    rows = runtime.personalReminders(ownership); editingId = null; title = ""; time = ""; date = ""
                    weekdays = emptySet(); zone = ReminderRuntime.FAMILY_ZONE; message = "Reminder saved."; editorOpen = false
                } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (_: Exception) { message = "Enter a title, valid time and zone, and either one date or selected weekdays." }
                finally { mutationPending = false }
            }
        }) { Text(if (editingId == null) "Create personal reminder" else "Save changes") }
        if (editingId != null) TextButton(enabled = !mutationPending, onClick = {
            editingId = null; title = ""; time = ""; date = ""; weekdays = emptySet(); zone = ReminderRuntime.FAMILY_ZONE; editorOpen = false
        }) { Text("Cancel editing") }
        }
        if(message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.primary)
        if(ownership.role == "teen" && rows.isEmpty()) PetalSectionCard("Your personal reminders") { Text("No personal reminders yet. Add a time that works for you.", style = MaterialTheme.typography.bodyMedium) }
        if (ownership.role == "teen") rows.forEach { row ->
            PetalSectionCard {
                Column(Modifier.padding(vertical = 8.dp)) {
                    Text(row.title, style = MaterialTheme.typography.titleSmall)
                    Text("${row.time} · ${row.oneOffDate ?: row.weekdays.joinToString()} · ${row.zoneId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(enabled = !mutationPending, onClick = {
                        editingId = row.id; title = row.title; time = row.time.toString()
                        date = row.oneOffDate?.toString().orEmpty(); weekdays = row.weekdays; zone = row.zoneId; editorOpen = true
                    }) { Text("Edit") }
                    com.petalquest.core.ui.DeleteReminderButton(row.id, row.title, !mutationPending) {
                        if (mutationPending) return@DeleteReminderButton
                        mutationPending = true
                        scope.launch {
                            try {
                                runtime.removePersonal(ownership, row.id)
                                onPersonalChanged()
                                rows = runtime.personalReminders(ownership)
                                if (editingId == row.id) {
                                    editingId = null; title = ""; time = ""; date = ""; weekdays = emptySet()
                                    editorOpen = false
                                }
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                message = "Could not remove the reminder."
                            } finally { mutationPending = false }
                        }
                    }
                }
            }
        }
        PetalSectionCard("Your delivery preferences") {
            Text("Quiet hours: ${quietStart.ifBlank { "off" }}–${quietEnd.ifBlank { "off" }} · Snooze: ${snooze.ifBlank { "off" }} minutes",style=MaterialTheme.typography.bodySmall)
            TextButton(onClick={preferencesOpen = !preferencesOpen}) { Text(if(preferencesOpen) "Close preferences" else "Edit quiet hours and snooze") }
        }
        if(preferencesOpen) {
        Text("Local delivery preferences", style = MaterialTheme.typography.titleMedium)
        Text("Leave both quiet fields blank to disable quiet hours. Quiet hours use Costa Rica time. Leave snooze blank to disable its action.")
        OutlinedTextField(quietStart, { quietStart = it }, label = { Text("Quiet start (HH:mm)") })
        OutlinedTextField(quietEnd, { quietEnd = it }, label = { Text("Quiet end (HH:mm)") })
        OutlinedTextField(snooze, { snooze = it }, label = { Text("Snooze minutes (1–120)") })
        Button(onClick = { scope.launch {
            try {
                val quiet = if (quietStart.isBlank() && quietEnd.isBlank()) null
                    else QuietHours(LocalTime.parse(quietStart), LocalTime.parse(quietEnd))
                runtime.configure(ownership, quiet, snooze.takeIf { it.isNotBlank() }?.toInt())
                message = "Local delivery preferences saved."; preferencesOpen = false
            } catch (_: Exception) { message = "Enter valid quiet times and snooze minutes, or leave them blank." }
        } }) { Text("Save delivery preferences") }
        }

    }
}
