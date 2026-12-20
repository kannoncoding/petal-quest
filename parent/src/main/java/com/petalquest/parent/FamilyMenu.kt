package com.petalquest.parent

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.petalquest.core.ui.PetalCard
import com.petalquest.core.ui.R as UiR

internal val familyGroups = linkedMapOf(
    "Preferences" to "Ajustes y configuración",
    "FamilyInfo" to "Family Info",
)

internal val familyDestinations = mapOf(
    "Preferences" to linkedMapOf(
        "Settings" to "Family Settings",
        "Rules" to "Daily Duties & Rules",
        "Vacation" to "Vacation Schedule",
    ),
    "FamilyInfo" to linkedMapOf(
        "Adventure" to "Adventure Levels",
        "MonthStats" to "Month to Date Stats",
        "Health" to "Health & Care",
    ),
)

internal fun familyBack(section: String): String = when (section) {
    "Account" -> "Settings"
    in familyGroups -> "Access"
    else -> familyDestinations.entries.firstOrNull { section in it.value }?.key ?: "Overview"
}

@Composable
internal fun FamilyMenu(section: String, navigate: (String) -> Unit) {
    val entries = if (section == "Access") familyGroups else familyDestinations[section] ?: return
    entries.forEach { (target, label) ->
        PetalCard(onClick = { navigate(target) }, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (section == "Access") {
                    val icon = if (target == "Preferences") UiR.drawable.pq_gear else UiR.drawable.pq_nav_people
                    Icon(painterResource(icon), null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    if (section == "Access") {
        Image(painterResource(R.drawable.pq_family_portrait), "Family portrait",
            Modifier.fillMaxWidth().aspectRatio(1f), contentScale = ContentScale.Fit)
    }
}
