package com.petalquest.core.ui

import java.util.Locale

data class TaskDisplayCopy(val title: String, val description: List<String> = emptyList())

private fun normalizedTaskTitle(title: String) = title.lowercase(Locale.ROOT)
    .replace(Regex("[^\\p{L}\\p{N}]+"), "")

/** Presentation only. A known key never replaces a parent's custom snapshot title. */
fun taskDisplayCopy(catalogueKey: String, sourceTitle: String): TaskDisplayCopy {
    val source = normalizedTaskTitle(sourceTitle)
    fun matches(keys: Set<String>, vararg titles: String) =
        (catalogueKey.isBlank() || catalogueKey in keys) && titles.any { normalizedTaskTitle(it) == source }
    fun keys(number: String) = setOf("duty-wd-$number", "duty-we-$number")
    return when {
        matches(keys("001"), "1st Attitude Check", "Morning Attitude Check") -> TaskDisplayCopy("Morning Attitude Check")
        matches(setOf("duty-we-002"), "Room + Laundry @11AM", "Morning Check 1") ->
            TaskDisplayCopy("Morning Check 1", listOf("Room clean up", "Laundry"))
        matches(setOf("duty-we-003"), "Shower +No Mess @1PM", "Morning Check 2") ->
            TaskDisplayCopy("Morning Check 2", listOf("Shower", "Room Organization"))
        matches(setOf("duty-we-004"), "Check HS + Other Pendings / Study @2PM") ||
            catalogueKey == "duty-we-004" && source == normalizedTaskTitle("Afternoon Check 1") ->
            TaskDisplayCopy("Afternoon Check 1", listOf("Check High School Pendings", "Study", "Check Church Pendings"))
        matches(setOf("duty-wd-002"), "Lunchbag + Shower + Room @4PM") ||
            catalogueKey == "duty-wd-002" && source == normalizedTaskTitle("Afternoon Check 1") ->
            TaskDisplayCopy("Afternoon Check 1", listOf("Clean up lunchbag", "Take a shower", "Clean up room", "Brush teeth", "Clean and Use Mouth Piece"))
        matches(setOf("duty-wd-002"), "Shower + Room @4PM", "Shower + Room") ->
            TaskDisplayCopy("Afternoon Check 1", listOf("Take a shower", "Clean up room", "Brush teeth", "Clean and Use Mouth Piece"))
        matches(setOf("duty-wd-003"), "Homework/Study + HighSchool Pendings + BagPack preparation + review @5:30PM", "Homework/Study + HighSchool Pendings + Backpack preparation + review @5:30PM", "Afternoon Check 2") ->
            TaskDisplayCopy("Afternoon Check 2", listOf("Study", "Homework", "Check High School pendings", "Prepare & Review Bagpack"))
        matches(setOf("duty-wd-004", "duty-we-005"), "2nd Attitude Check + mouth piece check", "2nd Attitude Check + mouth piece check @5PM", "Afternoon Attitude Check") ->
            TaskDisplayCopy("Afternoon Attitude Check")
        matches(setOf("duty-wd-005"), "Next Day Prepare + Room clean up @6PM", "Evening Check 1") ->
            TaskDisplayCopy("Evening Check 1", listOf("Prepare clothes for next day", "Room Organization check", "Charge your devices"))
        matches(setOf("duty-wd-005"), "Room clean up @6PM", "Room clean up") ->
            TaskDisplayCopy("Evening Check 1", listOf("Room Organization check", "Charge your devices"))
        matches(keys("006"), "House Help + meditation/reading", "Evening Check 2") ->
            TaskDisplayCopy("Evening Check 2", listOf("House help", "Reading and Meditation"))
        matches(keys("014"), "Final Attitude Check", "Night Attitude check") -> TaskDisplayCopy("Night Attitude check")
        else -> TaskDisplayCopy(sourceTitle)
    }
}
