package com.example.petalquest

import org.json.JSONObject

/** Sprite input only. Earnings and the actual/pending progress bar use their own inputs. */
internal fun teenPortraitScore(day: JSONObject): Int? {
    fun score(source: JSONObject?, key: String): Int? {
        val value = source?.opt(key) ?: return null
        val number = when (value) {
            is Number -> value.toDouble()
            is String -> value.toDoubleOrNull()
            else -> null
        } ?: return null
        return number.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)?.toInt()
    }
    val preview = day.optJSONObject("preview")
    score(day, "protected_score")?.let { return it }
    score(preview, "protected_score")?.let { return it }
    val actual = score(day, "actual_score") ?: score(preview, "actual_score") ?: return null
    val protection = score(day, "virtual_remaining") ?: score(preview, "virtual_remaining") ?: 0
    return (actual + protection).coerceIn(0, 100)
}
