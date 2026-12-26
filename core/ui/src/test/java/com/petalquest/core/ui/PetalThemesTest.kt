package com.petalquest.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PetalThemesTest {
    private data class Variant(val id: String, val dark: Boolean, val start: Long, val end: Long) {
        fun colors() = requireNotNull(themeColors(id, dark)) { "Missing $id dark=$dark" }
    }

    // PQ-007 Figma card endpoints after compositing, in opaque sRGB.
    private val variants = listOf(
        Variant("ghost", false, 0xFFC6DAE2, 0xFFD2E7EE),
        Variant("ghost", true, 0xFF00273B, 0xFF002E41),
        Variant("midnight", false, 0xFFE1D0F1, 0xFFF4DEEF),
        Variant("midnight", true, 0xFF261347, 0xFF371938),
        Variant("watermelon", false, 0xFFFFD7DE, 0xFFE4E5E1),
        Variant("watermelon", true, 0xFF591D2D, 0xFF212422),
        Variant("pine", false, 0xFFE6ECE9, 0xFFDEE5E3),
        Variant("pine", true, 0xFF2A3D37, 0xFF0D2420),
        Variant("digg", false, 0xFFFFCDCA, 0xFFFFEFE9),
        Variant("digg", true, 0xFF5E0410, 0xFF6C2B2E),
        Variant("electric", false, 0xFFB4F8F4, 0xFFEBD0FF),
        Variant("electric", true, 0xFF043961, 0xFF46195A),
        Variant("cherry", false, 0xFFFABEB9, 0xFFF1D0D4),
        Variant("cherry", true, 0xFF69141D, 0xFF3E0D1C),
        Variant("sand", false, 0xFFF2D2AE, 0xFFD4E2D9),
        Variant("sand", true, 0xFF5D361D, 0xFF2A3C3A),
        Variant("glacier", false, 0xFFACD3ED, 0xFFEFD8D8),
        Variant("glacier", true, 0xFF17476A, 0xFF50313D),
        Variant("nebula", false, 0xFFD3C2FC, 0xFFBAEEEA),
        Variant("nebula", true, 0xFF40247F, 0xFF0F3C44),
        Variant("crimson", false, 0xFFFAB9C3, 0xFFF6E1D2),
        Variant("crimson", true, 0xFF680D1A, 0xFF4F2C20),
        Variant("sorbet", false, 0xFFFFBFC9, 0xFFDBC6F5),
        Variant("sorbet", true, 0xFF722141, 0xFF49297C),
        Variant("volcanic", false, 0xFFFFC9A8, 0xFFFFE5B5),
        Variant("volcanic", true, 0xFF570E0E, 0xFF6E3110),
        Variant("mango", false, 0xFFFFECD0, 0xFFFDE6E0),
        Variant("mango", true, 0xFF5C351F, 0xFF501D28),
    )

    @Test fun paletteSwatchesMatchSelectorOrder() {
        val expected = mapOf(
            "ghost" to "001625 00597D 0088AC 00B7DA BDEBF3",
            "midnight" to "0A0A1F 2A1650 7B2CBF E05297 FFC2E0",
            "watermelon" to "FFE3E3 FF8FA3 FF4D6D 6FCF8B 1F7A4C",
            "pine" to "E8EFEA 8FA89B 1E4D45 0B1F1C",
            "digg" to "360003 8C0009 BA4646 E77670 F6B3AD",
            "electric" to "00F5D4 00BBF9 4361EE 9B5DE5 F15BB5",
            "cherry" to "FFE4E1 F38B82 C0262E 6E0F1A 2A0A0D",
            "sand" to "F6EFE3 FFFBF3 B5652D 2F5D62 241B12",
            "glacier" to "E8F0F6 F8FBFD 1E6FA8 E2554F 0F1E2B",
            "nebula" to "0E0A1F 191233 8B5CF6 3EE6C1 EFEAFF",
            "crimson" to "160709 251012 E8263C F2D7B6 FBECEE",
            "sorbet" to "FFF1EA FFFBF8 E23E68 7C5CFF 2B1420",
            "volcanic" to "0D0D0D 3B0A0D A10E0E FF4D1C FFB347",
            "mango" to "FFF1B8 FFC24B FF8A3D F2555D 8E1F4A",
        )
        for ((id, stops) in expected) {
            assertEquals(id, stops.split(" ").map { Color("FF$it".toLong(16)) }, paletteSwatch(id))
        }
    }

    @Test fun primaryTextHasNormalTextContrast() {
        for (variant in variants) {
            val colors = variant.colors()
            val text = colors.onPrimary.compositeOver(colors.primary).luminance()
            val background = colors.primary.luminance()
            val ratio = (maxOf(text, background) + .05f) / (minOf(text, background) + .05f)
            assertTrue("$variant onPrimary contrast $ratio", ratio >= 4.5f)
        }
    }

    @Test fun cardGradientsMatchFigmaAfterCompositing() {
        for (variant in variants) {
            val colors = variant.colors()
            val actual = colors.gradient.map { it.compositeOver(colors.card) }
            assertEquals(variant.toString(), listOf(Color(variant.start), Color(variant.end)), actual)
        }
    }

    @Test fun legacyAndUnknownIdsKeepDefaultSchemeHandling() {
        for (id in listOf("original", "green", "blue", "unknown")) {
            assertNull(id, themeColors(id, false))
            assertNull(id, themeColors(id, true))
        }
    }
}
