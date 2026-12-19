package com.example.petalquest

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.petalquest.core.ui.NatalieSprite

@Composable
internal fun TeenGirlSprite(score: Int?, modifier: Modifier = Modifier, crying: Boolean = false, completed: Int? = null) {
    NatalieSprite(score, completed, crying, modifier)
}
