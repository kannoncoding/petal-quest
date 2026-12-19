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
        Variant("mango", false, 0xFFFFECD0, 0xFFFDE6E0),
        Variant("mango", true, 0xFF5C351F, 0xFF501D28),
    )

    @Test fun paletteSwatchesMatchSelectorOrder() {
        val expected = mapOf(
            "ghost" to "001625 00597D 0088AC 00B7DA BDEBF3",
            "midnight" to "0A0A1F 2A1650 7B2CBF E05297 FFC2E0",
            "watermelon" to "FFE3E3 FF8FA3 FF4D6D 6FCF8B 1F7A4C",
            "pine" to "E8EFEA 8FA89B 1E4D45 0B1F1C",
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
