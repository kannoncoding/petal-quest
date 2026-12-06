package com.petalquest.parent

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp

private val progressGirlArtwork = intArrayOf(
    R.drawable.pq_girl_idle, R.drawable.pq_girl_stage_01, R.drawable.pq_girl_stage_02,
    R.drawable.pq_girl_stage_03, R.drawable.pq_girl_stage_04, R.drawable.pq_girl_stage_05,
    R.drawable.pq_girl_stage_06, R.drawable.pq_girl_stage_07, R.drawable.pq_girl_stage_08,
    R.drawable.pq_girl_stage_09, R.drawable.pq_girl_stage_10,
)

@Composable
internal fun ParentProgressHistoryCarousel(
    days: List<ParentProgressDay>,
    loading: Boolean = false,
    stale: Boolean = false,
    error: String? = null,
    onSelectDate: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("This month’s progress", style = MaterialTheme.typography.titleMedium)
        when {
            loading && days.isEmpty() -> Text("Loading daily results…", style = MaterialTheme.typography.bodyMedium)
            error != null && days.isEmpty() -> Text(error, style = MaterialTheme.typography.bodyMedium)
            days.isEmpty() -> Text("Past days will appear here after the first day of the month.", style = MaterialTheme.typography.bodyMedium)
            else -> {
                Text("Most recent first · swipe for earlier days", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (error != null) Text(error, style = MaterialTheme.typography.bodySmall)
                else if (stale) Text("Saved results · refresh when connected to check for updates.", style = MaterialTheme.typography.bodySmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(days, key = { it.date.toString() }) { day ->
                        Box(Modifier.width(156.dp).height(220.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable(onClickLabel = "Open results for ${day.date}") { onSelectDate(day.date.toString()) }
                            .semantics(mergeDescendants = true) { contentDescription = "${day.date}, ${day.resultLabel}. Open results and history." }) {
                            val stage = day.stage
                            if(day.crying) {
                                com.petalquest.core.ui.CryingGirl(Modifier.fillMaxSize().padding(8.dp))
                            } else if (stage != null) {
                                Image(painterResource(progressGirlArtwork[stage]), contentDescription = null,
                                    modifier = Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
                            } else {
                                Text(day.resultLabel, Modifier.align(Alignment.Center).padding(16.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                            Text(day.dateLabel, Modifier.align(Alignment.BottomEnd).padding(8.dp)
                                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}
