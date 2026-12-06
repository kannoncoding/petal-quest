package com.petalquest.parent

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.petalquest.core.data.Session
import com.petalquest.core.model.Membership
import com.petalquest.core.sync.FamilySync
import com.petalquest.core.ui.PetalSectionCard
import kotlinx.coroutines.CancellationException
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun ParentPersonalReminders(member: Membership, session: Session, teenId: String, refresh: Int) {
    if (teenId.isBlank()) return
    var rows by remember(member, session.generation, teenId) { mutableStateOf<List<Pair<String, String>>?>(null) }
    var error by remember(member, session.generation, teenId) { mutableStateOf(false) }
    LaunchedEffect(member, session.generation, teenId, refresh) {
        error = false
        try {
            val result = checkNotNull(FamilySync.get()).listPersonalReminderShares(session, member, teenId)
            check(result.getString("family_id") == member.familyId && result.getString("teen_id") == teenId)
            val reminders = result.getJSONArray("reminders")
            rows = List(reminders.length()) { index ->
                val reminder = reminders.getJSONObject(index)
                val day = if (reminder.isNull("local_date")) {
                    val weekdays = reminder.getJSONArray("weekdays")
                    List(weekdays.length()) { DayOfWeek.of(weekdays.getInt(it)) }.sorted()
                        .joinToString { it.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) }
                } else reminder.getString("local_date")
                val time = LocalTime.parse(reminder.getString("local_time"))
                reminder.getString("title") to "$day · $time · ${reminder.getString("time_zone")}"
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            rows = null
            error = true
        }
    }
    PetalSectionCard("Teen’s personal reminders") {
        val reminders = rows
        when {
            error -> Text("Could not load personal reminders. Refresh to try again.")
            reminders == null -> Text("Loading personal reminders…")
            reminders.isEmpty() -> Text("No shared personal reminders yet.")
            else -> reminders.forEachIndexed { index, (title, schedule) ->
                if (index > 0) HorizontalDivider()
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(schedule, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
