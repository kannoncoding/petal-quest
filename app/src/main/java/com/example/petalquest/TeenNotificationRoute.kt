package com.example.petalquest

import java.time.LocalDate

/** Callers must validate the current family session or reminder ownership before rendering */
internal data class TeenNotificationRoute(val page: String, val historyDate: String? = null,
    val questDate: String? = null)

internal fun teenNotificationRoute(destination: String?, localDate: String?, today: String,
    localReminder: Boolean = false): TeenNotificationRoute? {
    val validDate = localDate?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess }
    val page = when(destination) {
        "today", "review" -> "Quests"
        "results" -> "History"
        "school" -> "School"
        "rewards" -> "Rewards"
        "routines", "reminders" -> "Reminders"
        // Older local alarms supplied only an authenticated owner and date
        null -> if(localReminder && validDate != null) "History" else return null
        else -> return null
    }
    return TeenNotificationRoute(page, if(page == "History") validDate ?: today else null,
        if(destination == "review" && validDate != null && validDate != today) validDate else null)
}
