package com.petalquest.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

enum class TeenQuestSectionKind { Main, Secondary, Achievement }

/** Decorative native artwork gives each quest section its own visual landmark. */
@Composable
fun TeenQuestHeading(
    title: String,
    kind: TeenQuestSectionKind,
    modifier: Modifier = Modifier,
) {
    val icon = when (kind) {
        TeenQuestSectionKind.Main -> R.drawable.pq_nav_sword
        TeenQuestSectionKind.Secondary -> R.drawable.pq_quest_stars
        TeenQuestSectionKind.Achievement -> R.drawable.pq_achievement_diamond
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(30.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
