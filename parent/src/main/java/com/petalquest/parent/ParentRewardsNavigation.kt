package com.petalquest.parent

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.petalquest.core.ui.PetalNavItem

/** Keeps all five parent tab labels readable at narrow widths and larger text sizes. */
@Composable
internal fun ParentRewardsNavigation(
    items: List<PetalNavItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
) {
    val style = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val widths = items.map { item ->
        with(density) {
            measurer.measure(item.label, style = style, maxLines = 1, softWrap = false)
                .size.width.toDp()
        }.plus(16.dp).coerceAtLeast(48.dp)
    }
    val scroll = rememberScrollState()
    Surface(color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 4.dp, vertical = 8.dp),
        ) {
            val spacing = 2.dp
            val equalWidth = if (items.isEmpty()) 0.dp
                else (maxWidth - spacing * (items.size - 1)) / items.size
            val fits = widths.all { it <= equalWidth }
            Row(
                Modifier.fillMaxWidth().selectableGroup()
                    .then(if (fits) Modifier else Modifier.horizontalScroll(scroll)),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                items.forEachIndexed { index, item ->
                    val selected = selectedKey == item.key
                    Surface(
                        modifier = if (fits) Modifier.weight(1f) else Modifier.width(widths[index]),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Column(
                            Modifier.selectable(selected, role = Role.Tab, onClick = { onSelect(item.key) })
                                .heightIn(min = 64.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                        ) {
                            Icon(
                                painterResource(item.iconRes), contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                item.label, style = style, maxLines = 1, softWrap = false,
                                textAlign = TextAlign.Center,
                                color = if (selected) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
