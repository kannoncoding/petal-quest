package com.example.petalquest

import android.content.Context
import com.petalquest.core.ui.PetalMotion
import androidx.compose.ui.graphics.graphicsLayer
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.petalquest.core.model.Membership
import com.petalquest.core.ui.NatalieSprite
import com.petalquest.core.ui.PetalSectionCard
import org.json.JSONObject

internal fun JSONObject.teenLevel(member: Membership): TeenLevel {
    check(getString("family_id") == member.familyId && getString("teen_id") == member.actorId)
    fun JSONObject.optional(key: String) = optString(key).takeUnless { it.isBlank() || it == "null" }
    fun rows(key: String) = getJSONArray(key).let { array -> List(array.length()) { array.getJSONObject(it) } }
    return TeenLevel(
        getInt("level"), getInt("best"), getString("rank"),
        if (isNull("next_level")) null else LevelPrize(
            getInt("next_level"), getInt("next_coins"), optional("next_badge"), optional("next_benefit"), false
        ),
        rows("quests").map { LevelQuest(it.getString("label"), it.getInt("current"), it.getInt("target")) },
        rows("rewards").map {
            LevelPrize(it.getInt("level"), it.getInt("coins"), it.optional("badge"), it.optional("benefit"), it.getBoolean("delivered"))
        }.sortedByDescending { it.level }
    )
}

internal class LevelPanelState(val owner: String, val visits: LevelVisits) {
    var data by mutableStateOf<TeenLevel?>(null)
    var failed by mutableStateOf(false)
    var loadedVisit by mutableIntStateOf(0)
}

@Composable
internal fun TeenLevelPanel(state: LevelPanelState, home: Boolean, retry: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = (context as? ComponentActivity)?.lifecycle ?: return
    var resumed by remember { mutableStateOf(false) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> resumed = event == Lifecycle.Event.ON_RESUME }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val visit = state.visits.visit
    var automatic by remember(visit) { mutableStateOf(state.visits.pending(state.owner)) }
    var manual by remember(visit) { mutableStateOf(false) }
    var collection by remember(visit) { mutableStateOf(false) }
    val data = state.data
    val prefs = remember { context.getSharedPreferences("hero-badges", Context.MODE_PRIVATE) }
    var selected by remember(state.owner) { mutableIntStateOf(prefs.getInt(state.owner, 0)) }
    val equipped = data?.equipped(selected)
    if (home) PetalSectionCard(title = "ADVENTURE LEVEL") {
        if (data != null) {
            HeroSummary(data, equipped)
            OutlinedButton(onClick = { manual = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Level Quests & rewards")
            }
        } else if (!state.failed) Text("Checking your level…")
        if (state.failed) {
            Text("Couldn’t refresh your level. Connect to check your progress.")
            TextButton(onClick = retry) { Text("Retry") }
        }
    }
    if (!resumed || data == null || !(manual || (automatic && state.loadedVisit == visit))) return
    fun close() {
        state.visits.dismiss(state.owner)
        automatic = false
        manual = false
        collection = false
    }
    var milestone by remember(state.owner, data.level) { mutableStateOf(false) }
    LaunchedEffect(state.owner, data.best, data.level, state.failed, state.loadedVisit) {
        if (state.failed || state.loadedVisit != visit) return@LaunchedEffect
        val key = "best-seen/" + state.owner
        val seen = prefs.getInt(key, -1)
        if (data.best > seen) {
            prefs.edit().putInt(key, data.best).apply()
            milestone = isNewPeak(seen, data.best, data.level)
        }
    }
    AlertDialog(
        onDismissRequest = { if (collection) collection = false else close() },
        text = {
            key(collection) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (milestone && !collection) {
                        val reveal = remember { androidx.compose.animation.core.Animatable(0f) }
                        LaunchedEffect(Unit) {
                            reveal.animateTo(1f, androidx.compose.animation.core.tween(PetalMotion.Level))
                        }
                        Text("✦  New best · Level ${data.level}", Modifier.fillMaxWidth().graphicsLayer {
                            alpha = .75f + reveal.value * .25f
                        }, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    HeroSummary(data, equipped)
                    if (state.failed) Text("Last known level · refresh from Home")
                    if (collection) {
                        Text("Level rewards", style = MaterialTheme.typography.titleLarge)
                        Text("Rewards arrive once when a day is sealed. Your badge choice stays on this phone.")
                        if (data.prizes.isEmpty()) Text("Your first reward will appear here.")
                        data.prizes.forEach { prize ->
                            HorizontalDivider()
                            Text("Level ${prize.level} · ${prize.description}", style = MaterialTheme.typography.titleSmall)
                            if (!prize.delivered && prize.benefit != null) Text("Benefit pending delivery")
                            if (prize.badge != null) {
                                OutlinedButton(onClick = {
                                    selected = if (prize == equipped) 0 else prize.level
                                    prefs.edit().putInt(state.owner, selected).apply()
                                }) {
                                    Text("${prize.symbol} " + if (prize == equipped) "Remove ${prize.badge}" else "Equip ${prize.badge}")
                                }
                            }
                        }
                    } else {
                        data.next?.let { next ->
                            Text("Next Level · ${next.level}", style = MaterialTheme.typography.titleLarge)
                            if (data.prizes.any { it.level == next.level }) Text("Reward already earned")
                            else if (next.description.isNotEmpty()) Text(next.description)
                            Text("Level Quests", style = MaterialTheme.typography.titleMedium)
                            data.quests.forEach {
                                Text((if (it.current >= it.target) "✓  " else "") + "${it.label} · ${it.current}/${it.target}")
                                val progressState = com.petalquest.core.ui.petalProgress(it.fraction)
                                LinearProgressIndicator(progress = { progressState.value }, modifier = Modifier.fillMaxWidth())
                            }
                            Text("Only finalized days count.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = { milestone = false; collection = !collection }) {
            Text(if (collection) "Level Quests" else "Rewards & badges")
        } },
        confirmButton = { Button(onClick = ::close) { Text("Continue Adventure") } }
    )
}

@Composable
private fun HeroSummary(data: TeenLevel, equipped: LevelPrize?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box {
            NatalieSprite(null, ((data.level + 8) / 9).coerceIn(0, 6), false, Modifier.size(84.dp))
            if (equipped != null) Text(equipped.symbol, Modifier.align(Alignment.BottomEnd), style = MaterialTheme.typography.headlineMedium)
        }
        Column(Modifier.weight(1f)) {
            Text("Level ${data.level}", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Text(data.rank, style = MaterialTheme.typography.titleMedium)
            Text("Best · ${data.best}", style = MaterialTheme.typography.bodySmall)
            equipped?.badge?.let { Text(it) }
        }
    }
    Text(data.next?.let { "Level ${it.level} quests · ${(data.progress * 100).toInt()}%" } ?: "Top level reached!")
    val progressState = com.petalquest.core.ui.petalProgress(data.progress)
    LinearProgressIndicator(progress = { progressState.value }, modifier = Modifier.fillMaxWidth())
}
