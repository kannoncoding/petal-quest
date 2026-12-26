package com.petalquest.parent

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.petalquest.core.ui.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ParentMotionTest {
    @get:Rule val rule = createComposeRule()

    @Test fun reviewMaintainsDecisionBoundaries() {
        val calls = mutableListOf<String>()
        var enabled by mutableStateOf(true)
        rule.setContent {
            PetalTheme(PetalRole.Parent, true) {
                ParentReviewButtons(enabled, excuseEnabled = false) { outcome, _ -> calls.add(outcome) }
            }
        }
        rule.onNodeWithText("Excuse").assertIsNotEnabled()
        for (action in listOf("Approve", "Fail", "Return")) rule.onNodeWithText(action).performClick()
        rule.runOnIdle { enabled = false }
        rule.onNodeWithText("Approve").assertIsNotEnabled().performTouchInput { click() }
        rule.runOnIdle { assertEquals(listOf("approved","rejected","returned"), calls) }
    }

    @Test fun previewNavigationRetainsExactlyOneSelection() {
        rule.setContent { PetalTheme(PetalRole.Parent, false) { ParentFigmaPreview() } }
        for (label in listOf("Review","Rewards","Reminders","Family","Home")) {
            rule.onNode(hasText(label) and hasClickAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected)).performClick()
            rule.onAllNodes(isSelected() and hasText(label)).assertCountEquals(1)
        }
    }
}
