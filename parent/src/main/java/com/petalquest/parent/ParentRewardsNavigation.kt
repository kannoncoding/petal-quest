package com.petalquest.parent

import androidx.compose.runtime.Composable
import com.petalquest.core.ui.PetalNavItem
import com.petalquest.core.ui.PetalNavigationBar

@Composable
internal fun ParentRewardsNavigation(
    items: List<PetalNavItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
) = PetalNavigationBar(items, selectedKey, onSelect)
