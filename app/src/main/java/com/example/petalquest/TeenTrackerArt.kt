package com.example.petalquest

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource

/** Display-only mapping from MonthTracker!D22; daily XP doubling is not a stage input. */
internal fun trackerGirlStage(score: Int): Int = score.coerceIn(0, 100) / 10

private val girlArtwork = intArrayOf(
    R.drawable.pq_girl_idle,
    R.drawable.pq_girl_stage_01,
    R.drawable.pq_girl_stage_02,
    R.drawable.pq_girl_stage_03,
    R.drawable.pq_girl_stage_04,
    R.drawable.pq_girl_stage_05,
    R.drawable.pq_girl_stage_06,
    R.drawable.pq_girl_stage_07,
    R.drawable.pq_girl_stage_08,
    R.drawable.pq_girl_stage_09,
    R.drawable.pq_girl_stage_10,
)

@Composable
internal fun TeenGirlSprite(score: Int?, modifier: Modifier = Modifier, crying:Boolean=false) {
    if(crying) { com.petalquest.core.ui.CryingGirl(modifier);return }
    val stage = score?.let(::trackerGirlStage) ?: 0
    Image(painterResource(girlArtwork[stage]),
        contentDescription = when {
            score == null -> "Daily growth illustration · waiting for a result"
            stage == 0 -> "Looking up at the sky · daily growth stage 0 of 10"
            else -> "Daily growth stage $stage of 10"
        }, modifier = modifier, contentScale = ContentScale.Fit)
}

