package com.petalquest.parent

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.petalquest.core.network.FamilyService
import com.petalquest.core.ui.PetalSectionCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.json.JSONObject

private fun JSONObject.items(name: String) = optJSONArray(name)?.let { array ->
    (0 until array.length()).mapNotNull { array.optJSONObject(it) }
}.orEmpty()

private fun JSONObject.optionalText(name: String) =
    optString(name).takeUnless { it.isBlank() || it == "null" }

internal fun pendingAdventureBenefit(reward: JSONObject): String? =
    reward.optionalText("benefit")?.takeIf {
        reward.optInt("level") > 0 && reward.optBoolean("delivered", true) == false
    }

internal fun adventureChange(before: Int, after: Int): String {
    val delta = after - before
    return when {
        delta == 0 -> "Stayed at level $after"
        delta > 0 -> "Level $before → $after (+$delta)"
        else -> "Level $before → $after ($delta)"
    }
}

@Composable
internal fun ParentAdventureLevels(
    service: FamilyService, familyId: String, teenId: String, teenName: String,
    token: suspend () -> String, refresh: Int, enabled: Boolean, currentSession: () -> Boolean
) {
    if (teenId.isBlank()) {
        Text("Select a teen to view Adventure Levels.")
        return
    }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    fun args() = JSONObject().put("p_family_id", familyId).put("p_teen_id", teenId)

    notice?.let { Text(it) }
    key(refresh, revision) {
        var result by remember { mutableStateOf<JSONObject?>(null) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            try {
                val data = service.rpc("get_adventure_levels", token(), args())
                coroutineContext.ensureActive()
                check(currentSession() && data.optString("family_id") == familyId &&
                    data.optString("teen_id") == teenId && !data.isNull("level"))
                result = data
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                failed = true
            }
        }
        if (failed) Text("Adventure Levels are unavailable. Refresh to try again.")
        else if (result == null) CircularProgressIndicator()
        result?.let { data ->
            AdventureProgress(data, teenName)
            AdventurePrizes(data, teenName, enabled && !saving) { level ->
                if (!saving) {
                    saving = true
                    notice = null
                    scope.launch {
                        try {
                            val access = token()
                            check(currentSession())
                            val response = service.rpc("deliver_adventure_benefit", access, args().put("p_level", level))
                            check(currentSession() && response.optBoolean("delivered"))
                            notice = "Level $level benefit marked as delivered."
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            notice = "Could not verify delivery. Check the updated status before trying again."
                        } finally {
                            revision++
                            saving = false
                        }
                    }
                }
            }
            val history = data.items("history").sortedByDescending { it.optString("date") }
            var limit by remember { mutableIntStateOf(10) }
            PetalSectionCard(title = "Level history") {
                if (history.isEmpty()) Text("No finalized days yet.")
                history.take(limit).forEach { day ->
                    Text(day.optString("date") + " · " + adventureChange(day.optInt("before"), day.optInt("after")),
                        style = MaterialTheme.typography.titleSmall)
                    Text("Score ${day.optInt("score")} · Failed ${day.optInt("failed")}")
                }
                if (history.size > limit) TextButton(onClick = { limit += 10 }) { Text("Show older days") }
            }
        }
    }
}

@Composable
private fun AdventureProgress(data: JSONObject, teenName: String) {
    PetalSectionCard(title = teenName) {
        Text("Level ${data.optInt("level")} · ${data.optString("rank")}", style = MaterialTheme.typography.headlineSmall)
        Text("Highest level reached · ${data.optInt("best")}")
        data.optionalText("started_on")?.let { Text("Started $it") }
        Text("Only finalized days count. First-time rewards are credited after the day is sealed.")
    }
    if (data.isNull("next_level")) {
        PetalSectionCard(title = "Maximum level reached") { Text("Keep completing quests to maintain this level.") }
    } else {
        PetalSectionCard(title = "Progress to level ${data.optInt("next_level")}") {
            data.items("quests").forEach { quest ->
                val current = quest.optInt("current")
                val target = quest.optInt("target")
                Text("${quest.optString("label")} · $current / $target")
                if (target > 0) {
                    val progress = com.petalquest.core.ui.petalProgress(current.toFloat() / target)
                    LinearProgressIndicator(progress = { progress.value }, modifier = Modifier.fillMaxWidth())
                }
            }
            if (data.optInt("next_level") <= data.optInt("best")) {
                Text("Returning to a level does not earn its rewards again.")
            } else {
                Text("First-time reward · ${data.optInt("next_coins")} coins")
                data.optionalText("next_badge")?.let { Text("Badge · $it") }
                data.optionalText("next_benefit")?.let { Text("Family benefit · $it") }
            }
        }
    }
}

@Composable
private fun AdventurePrizes(data: JSONObject, teenName: String, enabled: Boolean, deliver: (Int) -> Unit) {
    var selected by remember { mutableStateOf<JSONObject?>(null) }
    val prizes = data.items("rewards").sortedByDescending { it.optInt("level") }
    PetalSectionCard(title = "Earned rewards") {
        if (prizes.isEmpty()) Text("No rewards credited yet.")
        prizes.forEach { prize ->
            Text("Level ${prize.optInt("level")} · ${prize.optInt("coins")} coins", style = MaterialTheme.typography.titleMedium)
            prize.optionalText("badge")?.let { Text("Badge · $it") }
            prize.optionalText("benefit")?.let {
                Text("Family benefit · $it")
                if (prize.optBoolean("delivered")) Text("Delivered")
                else if (pendingAdventureBenefit(prize) != null) {
                    OutlinedButton(enabled = enabled, onClick = { selected = prize }) { Text("Mark as delivered") }
                }
            }
        }
    }
    selected?.let { prize ->
        val level = prize.optInt("level")
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("Confirm level $level delivery?") },
            text = { Text("Has $teenName received “${pendingAdventureBenefit(prize)}”? Confirm only after providing this benefit.") },
            confirmButton = {
                TextButton(enabled = enabled, onClick = { selected = null; deliver(level) }) { Text("Confirm delivery") }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Cancel") } }
        )
    }
}
