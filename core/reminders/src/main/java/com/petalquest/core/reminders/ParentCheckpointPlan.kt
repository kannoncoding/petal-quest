package com.petalquest.core.reminders

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** Approved daily Parent times; authenticated snapshot resolution supplies recipients and suppression. */
data class ParentCheckpointSlot(val key: String, val title: String, val time: LocalTime)

data class ParentCheckpointPlan(
    val enabled: Boolean = false,
    val recipientUserIds: Set<String> = emptySet(),
    val weekdays: Set<DayOfWeek> = emptySet(),
    val suppressionPolicy: String? = null,
    val scheduleVersion: Int = 2
) {
    companion object {
        const val HOME_CHECKUP = "Check if Natalie has something pending to complete or to review"
        val slots = listOf(
            ParentCheckpointSlot("morning", "Morning check-in", LocalTime.of(7, 30)),
            ParentCheckpointSlot("afternoon", HOME_CHECKUP, LocalTime.of(17, 0)),
            ParentCheckpointSlot("finalize", "Review and finalize the day", LocalTime.of(21, 15))
        )
    }
}

/** Host resolves confirmed suppression against authoritative state; no task changes happen here. */
data class ConfirmedParentCheckpoint(val slotKey: String, val localDate: LocalDate, val suppress: Boolean)
