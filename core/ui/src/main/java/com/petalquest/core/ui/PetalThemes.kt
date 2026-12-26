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

private val diggLight = palette(
    Color(0xFFFFF6F4), Color(0xFFFFFBFA), Color(0xFF840814), Color(0xFFFFFFFF), Color(0xFFFFDAD4),
    Color(0x80FFA4A0), Color(0x80FFE8DF),
)
private val diggDark = palette(
    Color(0xFF240309), Color(0xFF38080F), Color(0xFFFFB0A9), Color(0xFF360003), Color(0xFF581822),
    Color(0x80980416), Color(0x80B45353),
)
private val electricLight = palette(
    Color(0xFFF3FAFF), Color(0xFFFAFCFF), Color(0xFF36329E), Color(0xFFFFFFFF), Color(0xFFDEDFFF),
    Color(0x8076F6EA), Color(0x80E3A6FF),
)
private val electricDark = palette(
    Color(0xFF090F30), Color(0xFF111B41), Color(0xFF51F5E1), Color(0xFF071335), Color(0xFF222668),
    Color(0x80006392), Color(0x80832383),
)
private val cherryLight = palette(
    Color(0xFFFFEDEB), Color(0xFFFFF9F7), Color(0xFF780F1A), Color(0xFFFFFFFF), Color(0xFFF8CFCD),
    Color(0x80F68F88), Color(0x80E3B4BE),
)
private val cherryDark = palette(
    Color(0xFF20070D), Color(0xFF300C14), Color(0xFFFFACA4), Color(0xFF2A0A0D), Color(0xFF501322),
    Color(0x80B2202C), Color(0x805B122A),
)
private val sandLight = palette(
    Color(0xFFF6EFE3), Color(0xFFFFFBF3), Color(0xFF2F5D62), Color(0xFFFFFFFF), Color(0xFFEFDAC3),
    Color(0x80EFB579), Color(0x80B3D5CF),
)
private val sandDark = palette(
    Color(0xFF241B12), Color(0xFF33261F), Color(0xFFFFC38A), Color(0xFF241B12), Color(0xFF483628),
    Color(0x80965128), Color(0x802F5D62),
)
private val volcanicLight = palette(
    Color(0xFFFFF6E7), Color(0xFFFFFFF7), Color(0xFF8D1E08), Color(0xFFFFFFFF), Color(0xFFFFD5B1),
    Color(0x80FF9D69), Color(0x80FFD583),
)
private val volcanicDark = palette(
    Color(0xFF0D0D0D), Color(0xFF201313), Color(0xFFFFB347), Color(0xFF0D0D0D), Color(0xFF50180E),
    Color(0x80A10E0E), Color(0x80CE5412),
)

private val glacierLight = palette(
    Color(0xFFE8F0F6), Color(0xFFF8FBFD), Color(0xFF1E6FA8), Color(0xFFFFFFFF), Color(0xFFC4DFEF),
    Color(0x8071B7E4), Color(0x80F6C1BB),
)
private val glacierDark = palette(
    Color(0xFF0F1E2B), Color(0xFF162F43), Color(0xFF96D7FF), Color(0xFF0F1E2B), Color(0xFF194467),
    Color(0x801E6FA8), Color(0x8090444F),
)
private val nebulaLight = palette(
    Color(0xFFF4EFFF), Color(0xFFFCFBFF), Color(0xFF5332AB), Color(0xFFFFFFFF), Color(0xFFDED3FF),
    Color(0x80B396FA), Color(0x8080EDD5),
)
private val nebulaDark = palette(
    Color(0xFF0E0A1F), Color(0xFF191233), Color(0xFFB997FF), Color(0xFF0E0A1F), Color(0xFF36215F),
    Color(0x80713DDE), Color(0x80106E69),
)
private val crimsonLight = palette(
    Color(0xFFFBECEE), Color(0xFFFFF9F6), Color(0xFFAB1029), Color(0xFFFFFFFF), Color(0xFFF8D2D7),
    Color(0x80FA8798), Color(0x80F2D7B6),
)
private val crimsonDark = palette(
    Color(0xFF160709), Color(0xFF251012), Color(0xFFFF8D98), Color(0xFF160709), Color(0xFF561422),
    Color(0x80B9122B), Color(0x80885037),
)
private val sorbetLight = palette(
    Color(0xFFFFF1EA), Color(0xFFFFFBF8), Color(0xFFA61748), Color(0xFFFFFFFF), Color(0xFFFCD4E4),
    Color(0x80FF8DA8), Color(0x80B89CFF),
)
private val sorbetDark = palette(
    Color(0xFF2B1420), Color(0xFF391D36), Color(0xFFFF98BA), Color(0xFF2B1420), Color(0xFF602645),
    Color(0x80B92D61), Color(0x80673DD7),
)

internal fun themeColors(id: String, dark: Boolean): ThemeColors? = when (id) {
    "ghost" -> if (dark) ghostDark else ghostLight
    "midnight" -> if (dark) midnightDark else midnightLight
    "watermelon" -> if (dark) watermelonDark else watermelonLight
    "pine" -> if (dark) pineDark else pineLight
    "mango" -> if (dark) mangoDark else mangoLight
    "digg" -> if (dark) diggDark else diggLight
    "electric" -> if (dark) electricDark else electricLight
    "cherry" -> if (dark) cherryDark else cherryLight
    "sand" -> if (dark) sandDark else sandLight
    "volcanic" -> if (dark) volcanicDark else volcanicLight
    "glacier" -> if (dark) glacierDark else glacierLight
    "nebula" -> if (dark) nebulaDark else nebulaLight
    "crimson" -> if (dark) crimsonDark else crimsonLight
    "sorbet" -> if (dark) sorbetDark else sorbetLight
    else -> null
}

internal fun paletteSwatch(id: String): List<Color> = when (id) {
    "ghost" -> listOf(Color(0xFF001625), Color(0xFF00597D), Color(0xFF0088AC), Color(0xFF00B7DA), Color(0xFFBDEBF3))
    "midnight" -> listOf(Color(0xFF0A0A1F), Color(0xFF2A1650), Color(0xFF7B2CBF), Color(0xFFE05297), Color(0xFFFFC2E0))
    "watermelon" -> listOf(Color(0xFFFFE3E3), Color(0xFFFF8FA3), Color(0xFFFF4D6D), Color(0xFF6FCF8B), Color(0xFF1F7A4C))
    "pine" -> listOf(Color(0xFFE8EFEA), Color(0xFF8FA89B), Color(0xFF1E4D45), Color(0xFF0B1F1C))
    "mango" -> listOf(Color(0xFFFFF1B8), Color(0xFFFFC24B), Color(0xFFFF8A3D), Color(0xFFF2555D), Color(0xFF8E1F4A))
    "digg" -> listOf(Color(0xFF360003), Color(0xFF8C0009), Color(0xFFBA4646), Color(0xFFE77670), Color(0xFFF6B3AD))
    "electric" -> listOf(Color(0xFF00F5D4), Color(0xFF00BBF9), Color(0xFF4361EE), Color(0xFF9B5DE5), Color(0xFFF15BB5))
    "cherry" -> listOf(Color(0xFFFFE4E1), Color(0xFFF38B82), Color(0xFFC0262E), Color(0xFF6E0F1A), Color(0xFF2A0A0D))
    "sand" -> listOf(Color(0xFFF6EFE3), Color(0xFFFFFBF3), Color(0xFFB5652D), Color(0xFF2F5D62), Color(0xFF241B12))
    "volcanic" -> listOf(Color(0xFF0D0D0D), Color(0xFF3B0A0D), Color(0xFFA10E0E), Color(0xFFFF4D1C), Color(0xFFFFB347))
    "glacier" -> listOf(Color(0xFFE8F0F6), Color(0xFFF8FBFD), Color(0xFF1E6FA8), Color(0xFFE2554F), Color(0xFF0F1E2B))
    "nebula" -> listOf(Color(0xFF0E0A1F), Color(0xFF191233), Color(0xFF8B5CF6), Color(0xFF3EE6C1), Color(0xFFEFEAFF))
    "crimson" -> listOf(Color(0xFF160709), Color(0xFF251012), Color(0xFFE8263C), Color(0xFFF2D7B6), Color(0xFFFBECEE))
    "sorbet" -> listOf(Color(0xFFFFF1EA), Color(0xFFFFFBF8), Color(0xFFE23E68), Color(0xFF7C5CFF), Color(0xFF2B1420))
    "green" -> listOf(PetalPalette.ParentTint, PetalPalette.Parent)
    "blue" -> listOf(Color(0xFF563F89), Color(0xFF234C77), Color(0xFFB0D5FF))
    "original" -> listOf(PetalPalette.TeenTint, PetalPalette.Teen)
    else -> listOf(PetalPalette.TeenTint, PetalPalette.Teen)
}
