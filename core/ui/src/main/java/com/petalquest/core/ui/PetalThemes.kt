package com.petalquest.core.ui

import androidx.compose.ui.graphics.Color

internal data class ThemeColors(
    val background: Color,
    val surface: Color,
    val primary: Color,
    val onPrimary: Color,
    val container: Color,
    val card: Color,
    val gradient: List<Color>,
)

// PQ-007 stores opaque stops. These sRGB overlays reproduce them over the card base.
private fun palette(
    background: Color,
    surface: Color,
    primary: Color,
    onPrimary: Color,
    container: Color,
    start: Color,
    end: Color,
) = ThemeColors(background, surface, primary, onPrimary, container, background, listOf(start, end))

private val ghostDark = palette(
    Color(0xFF001625), Color(0xFF072635), Color(0xFF63E5FF), Color(0xFF001625), Color(0xFF0E3344),
    Color(0x80003851), Color(0x8000465D), // 00273B → 002E41
)
private val ghostLight = palette(
    Color(0xFFEEF4F7), Color(0xFFE1ECF0), Color(0xFF00597D), Color(0xFFFFFFFF), Color(0xFFCDDEE6),
    Color(0x809EC0CD), Color(0x80B6DAE5), // C6DAE2 → D2E7EE
)
private val midnightDark = palette(
    Color(0xFF0A0A1F), Color(0xFF1C162C), Color(0xFFFFA5D2), Color(0xFF0A0A1F), Color(0xFF2C2038),
    Color(0x80421C6F), Color(0x80642851), // 261347 → 371938
)
private val midnightLight = palette(
    Color(0xFFF6F1FB), Color(0xFFF0E6F8), Color(0xFF7B2CBF), Color(0xFFFFFFFF), Color(0xFFE5D6F2),
    Color(0x80CCAFE7), Color(0x80F2CBE3), // E1D0F1 → F4DEEF
)
private val watermelonDark = palette(
    Color(0xFF210D17), Color(0xFF321822), Color(0xFFFF9CAF), Color(0xFF210D17), Color(0xFF40212C),
    Color(0x80912D43), Color(0x80213B2D), // 591D2D → 212422
)
private val watermelonLight = palette(
    Color(0xFFFFF3F6), Color(0xFFFAE7EB), Color(0xFFA30F37), Color(0xFFFFFFFF), Color(0xFFF2D3DB),
    Color(0x80FFBBC6), Color(0x80C9D7CC), // FFD7DE → E4E5E1
)
private val pineDark = palette(
    Color(0xFF081916), Color(0xFF142822), Color(0xFFACDBBB), Color(0xFF081916), Color(0xFF1F342D),
    Color(0x804C6158), Color(0x80122F2A), // 2A3D37 → 0D2420
)
private val pineLight = palette(
    Color(0xFFF8F9F8), Color(0xFFECF0EF), Color(0xFF1E4D45), Color(0xFFFFFFFF), Color(0xFFD9E1DF),
    Color(0x80D4DFDA), Color(0x80C4D1CE), // E6ECE9 → DEE5E3
)
private val mangoDark = palette(
    Color(0xFF250E1A), Color(0xFF351C20), Color(0xFFFFCC68), Color(0xFF250E1A), Color(0xFF442925),
    Color(0x80935C24), Color(0x807B2C36), // 5C351F → 501D28
)
private val mangoLight = palette(
    Color(0xFFFFF9F1), Color(0xFFF9EDE8), Color(0xFF8E1F4A), Color(0xFFFFFFFF), Color(0xFFEFDBDA),
    Color(0x80FFDFAF), Color(0x80FBD3CF), // FFECD0 → FDE6E0
)

internal fun themeColors(id: String, dark: Boolean): ThemeColors? = when (id) {
    "ghost" -> if (dark) ghostDark else ghostLight
    "midnight" -> if (dark) midnightDark else midnightLight
    "watermelon" -> if (dark) watermelonDark else watermelonLight
    "pine" -> if (dark) pineDark else pineLight
    "mango" -> if (dark) mangoDark else mangoLight
    else -> null
}

internal fun paletteSwatch(id: String): List<Color> = when (id) {
    "ghost" -> listOf(Color(0xFF001625), Color(0xFF00597D), Color(0xFF0088AC), Color(0xFF00B7DA), Color(0xFFBDEBF3))
    "midnight" -> listOf(Color(0xFF0A0A1F), Color(0xFF2A1650), Color(0xFF7B2CBF), Color(0xFFE05297), Color(0xFFFFC2E0))
    "watermelon" -> listOf(Color(0xFFFFE3E3), Color(0xFFFF8FA3), Color(0xFFFF4D6D), Color(0xFF6FCF8B), Color(0xFF1F7A4C))
    "pine" -> listOf(Color(0xFFE8EFEA), Color(0xFF8FA89B), Color(0xFF1E4D45), Color(0xFF0B1F1C))
    "mango" -> listOf(Color(0xFFFFF1B8), Color(0xFFFFC24B), Color(0xFFFF8A3D), Color(0xFFF2555D), Color(0xFF8E1F4A))
    "green" -> listOf(PetalPalette.ParentTint, PetalPalette.Parent)
    "blue" -> listOf(Color(0xFF563F89), Color(0xFF234C77), Color(0xFFB0D5FF))
    "original" -> listOf(PetalPalette.TeenTint, PetalPalette.Teen)
    else -> listOf(PetalPalette.TeenTint, PetalPalette.Teen)
}
