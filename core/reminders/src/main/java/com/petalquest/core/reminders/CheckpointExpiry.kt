package com.petalquest.core.reminders

import java.time.LocalDate
import java.time.ZoneId

/** A Parent checkup belongs to its original Costa Rica date, including older stored rows. */
internal object CheckpointExpiry {
    fun atEndOfDay(routeDate: String, existingExpiry: Long = Long.MAX_VALUE): Long = minOf(existingExpiry,
        LocalDate.parse(routeDate).plusDays(1).atStartOfDay(ZoneId.of(ReminderRuntime.FAMILY_ZONE)).toInstant().toEpochMilli())
    fun snoozeUntil(now: Long, minutes: Int, expiry: Long): Long? =
        (now + minutes * 60_000L).takeIf { it < expiry }
}
