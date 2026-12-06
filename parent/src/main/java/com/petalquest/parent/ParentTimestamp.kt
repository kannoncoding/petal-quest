package com.petalquest.parent

import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val parentTimestampFormat = DateTimeFormatter.ofPattern("d-MMM-yyyy h:mm a", Locale.ENGLISH)
    .withZone(ZoneId.of("America/Costa_Rica"))

/** Format offset-bearing service timestamps only; date-only values retain their calendar meaning. */
internal fun formatParentTimestamp(value: String): String = runCatching {
    parentTimestampFormat.format(OffsetDateTime.parse(value.trim()).toInstant())
}.getOrDefault(value)
