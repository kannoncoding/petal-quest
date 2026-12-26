package com.example.petalquest

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.petalquest.core.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PetalMotionTest {
    @get:Rule val rule = createComposeRule()

    @Test fun interruptProgressWithoutReplayingOnRefresh() {
        val target = mutableFloatStateOf(.2f)
        lateinit var progress: State<Float>
        rule.mainClock.autoAdvance = false
        rule.setContent { progress = petalProgress(target.floatValue) }
        rule.runOnIdle { assertEquals(.2f,progress.value, .001f); target.floatValue = 1f }
        rule.mainClock.advanceTimeBy(200)
        val partial = progress.value
        assertTrue(partial > .2f && partial < 1f)
        rule.runOnIdle { target.floatValue = 0f }
        rule.mainClock.advanceTimeBy(600)
        assertEquals(0f,progress.value,.001f)
    }

    @Test fun fiveTabsCanInterruptTheMovingLens() {
        val items = teenNavigationItems()
        var selected by mutableStateOf(items.first().key)
        rule.setContent {
            PetalTheme(darkTheme = true) { PetalNavigationBar(items, selected) { selected = it } }
        }
        rule.mainClock.autoAdvance = false
        for (i in listOf(1,4,2,3,0,4)) {
            rule.onNodeWithText(items[i].label).performClick()
            rule.mainClock.advanceTimeBy(64)
            rule.onNodeWithText(items[i].label).assertIsSelected()
            rule.onAllNodes(isSelected()).assertCountEquals(1)
        }
        rule.mainClock.advanceTimeBy(450)
        assertEquals(items[4].key, selected)
    }

    @Test fun largeTextAllPalettes() {
        val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ctx.getSharedPreferences("app-appearance", android.content.Context.MODE_PRIVATE)
        val previous = listOf("teen-palette","parent-palette").associateWith { prefs.getString(it,null) }
        var role by mutableStateOf(PetalRole.Teen)
        var dark by mutableStateOf(false)
        var palette by mutableStateOf("original")
        val tabs = teenNavigationItems()
        try {
            rule.setContent {
                val density = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 1.6f)) {
                    key(palette, role, dark) {
                        PetalTheme(role, dark) { PetalNavigationBar(tabs, "Rewards") {} }
                    }
                }
            }
            for (parent in listOf(false,true)) for (night in listOf(false,true)) {
                val defaults = if (parent) listOf("green","blue") else listOf("original")
                for (id in defaults + listOf("ghost","pine","midnight","watermelon","mango","digg","electric","cherry","sand","volcanic","glacier","nebula","crimson","sorbet")) {
                    rule.runOnIdle {
                        prefs.edit().putString(if(parent) "parent-palette" else "teen-palette",id).apply()
                        palette = id
                        role = if(parent) PetalRole.Parent else PetalRole.Teen
                        dark = night
                    }
                    rule.onNodeWithText("Rewards").assertIsSelected().assertIsDisplayed()
                }
            }
        } finally {
            previous.forEach { (key,value) -> prefs.edit().putString(key,value).apply() }
        }
    }

    @Test fun newPalettesApplyAndSurviveAppearanceReopen() {
        val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ctx.getSharedPreferences("app-appearance", android.content.Context.MODE_PRIVATE)
        val ids = mapOf("Digg" to "digg", "Electric Dream" to "electric", "Cherry Cola" to "cherry",
            "Sand" to "sand", "Volcanic" to "volcanic",
            "Glacier" to "glacier", "Nebula" to "nebula", "Crimson" to "crimson", "Sorbet" to "sorbet")
        val previous = listOf("teen-palette","parent-palette").associateWith { prefs.getString(it,null) }
        var role by mutableStateOf(PetalRole.Teen)
        var primary = androidx.compose.ui.graphics.Color.Unspecified
        try {
            rule.setContent {
                key(role) {
                    PetalTheme(role, darkTheme = false) {
                        primary = androidx.compose.material3.MaterialTheme.colorScheme.primary
                        AppearanceSettings()
                    }
                }
            }
            for (parent in listOf(false,true)) {
                val pref = if (parent) "parent-palette" else "teen-palette"
                rule.runOnIdle { role = if(parent) PetalRole.Parent else PetalRole.Teen }
                val colors = mutableSetOf<androidx.compose.ui.graphics.Color>()
                for ((name,id) in ids) {
                    rule.onNodeWithText("Appearance").performClick()
                    rule.onNodeWithText(name).performScrollTo().performClick()
                    rule.onNodeWithText("Done").performClick()
                    rule.runOnIdle {
                        assertEquals(id,prefs.getString(pref,null))
                        colors.add(primary)
                    }
                    rule.onNodeWithText("Appearance").performClick()
                    rule.onNodeWithText(name).performScrollTo().assertIsSelected()
                    rule.onNodeWithText("Done").performClick()
                }
                assertEquals(ids.size, colors.size)
            }
        } finally {
            previous.forEach { (key,value) -> prefs.edit().putString(key,value).apply() }
        }
    }

    @Test fun disabledCardDoesNotDispatch() {
        var count = 0
        rule.setContent {
            PetalTheme(darkTheme = false) {
                PetalCard(onClick = { count++ }, enabled = false) { androidx.compose.material3.Text("Queued") }
            }
        }
        rule.onNodeWithText("Queued").assertIsNotEnabled().performTouchInput { click() }
        rule.runOnIdle { assertEquals(0,count) }
    }
}
