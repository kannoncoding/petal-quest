package com.petalquest.core.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import org.json.JSONObject

private val artwork = intArrayOf(
    R.drawable.natalie_00_standby, R.drawable.natalie_level_01, R.drawable.natalie_level_02,
    R.drawable.natalie_level_03, R.drawable.natalie_level_04, R.drawable.natalie_level_05,
    R.drawable.natalie_level_06, R.drawable.natalie_08_holy_fire, R.drawable.natalie_07_crying
)

internal fun natalieStage(score: Int?, completed: Int?, crying: Boolean): Int = when {
    crying -> 8
    (score ?: 0) > 90 -> 7
    completed != null -> completed.coerceIn(0,6)
    else -> ((score ?: 0).coerceIn(0,90) + 14) / 15
}

fun mainQuestCount(data: JSONObject, date: String, projected: Boolean = false, queued: Set<String> = emptySet()): Int? {
    fun rows(source: JSONObject, key: String) = source.optJSONArray(key)?.let { a ->
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }.orEmpty()
    fun id(task: JSONObject) = task.optString("id").takeUnless { it.isBlank() || it=="null" }
        ?: task.optString("occurrence_id")
    val tasks = rows(data,"tasks").filter { it.optString("local_date")==date }
    if (tasks.isEmpty()) {
        val archive = rows(data,"tracker_history").firstOrNull { it.optString("local_date")==date } ?: return null
        return rows(archive,"tasks").takeIf { it.isNotEmpty() }?.count {
            !isOptionalTask(it,true) && it.optBoolean("completed")
        }
    }
    val latest = rows(data,"occurrence_corrections").sortedBy { it.optString("created_at")+it.optString("id") }
        .associateBy { it.optString("occurrence_id") }
    return tasks.distinctBy { id(it).ifBlank { it.toString() } }.count { task ->
        val status = latest[id(task)]?.optString("outcome") ?: task.optString("status","open")
        !isOptionalTask(task) && (status in setOf("approved","excused") ||
            projected && (status in setOf("pending","submitted","pending_review") ||
                status in setOf("open","returned") && id(task) in queued && task.optBoolean("submission_ready",true)))
    }
}

@Composable
fun NatalieSprite(score: Int?, completed: Int?, crying: Boolean, modifier: Modifier, inset: Int = 0, floral: Boolean = true) {
    val stage = natalieStage(score,completed,crying)
    val description = when(stage) {
        0 -> "Getting ready"
        7 -> "Warrior Princess on Holy Fire"
        8 -> "Crying · failed attitude check"
        else -> "Warrior level $stage of 6"
    }
    Box(modifier.clip(RoundedCornerShape(if (inset == 12) 32.dp else 24.dp))) {
        if (floral) Image(painterResource(R.drawable.pq_floral), null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alpha = .30f, colorFilter = floralFilter)
        Image(painterResource(artwork[stage]), description, Modifier.fillMaxSize().padding(inset.dp),
            contentScale = ContentScale.Fit)
    }
}

internal val floralFilter = ColorFilter.colorMatrix(ColorMatrix().apply {
    setToSaturation(.85f)
    for (row in 0..2) for (col in 0..2) this[row,col] = this[row,col] * .78f
})
