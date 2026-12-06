package com.example.petalquest.ui.theme

import androidx.compose.runtime.Composable
import com.petalquest.core.ui.PetalRole
import com.petalquest.core.ui.PetalTheme
import com.petalquest.core.ui.preferredDarkTheme

@Composable
fun PetalQuestTheme(
    darkTheme: Boolean = preferredDarkTheme(),
    // Retained for callers; the approved brand palette is independent of wallpaper colors.
    @Suppress("UNUSED_PARAMETER") dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) = PetalTheme(role = PetalRole.Teen, darkTheme = darkTheme, content = content)
