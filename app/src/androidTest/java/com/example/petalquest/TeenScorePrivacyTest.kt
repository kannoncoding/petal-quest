package com.example.petalquest

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic results exercise the teen presentation without changing authoritative scores. */
@RunWith(AndroidJUnit4::class)
class TeenScorePrivacyTest {
    @get:Rule val compose = createComposeRule()

    @Test fun publishedHistoryKeepsEarningsAndHidesPrivateScoreBreakdown() {
        val day = JSONObject().put("status", "sealed").put("actual_score", 90)
            .put("virtual_remaining", 10).put("protected_score", 100)
            .put("earned_xp", 90).put("coins_earned", 90)
        compose.setContent { MaterialTheme { TeenDaySummaryCards(day) } }
        compose.onNodeWithText("Actual score").assertIsDisplayed()
        compose.onNodeWithText("90 / 100").assertIsDisplayed()
        compose.onNodeWithContentDescription("Warrior Princess on Holy Fire").assertIsDisplayed()
        compose.onNodeWithText("Earned XP").assertExists()
        compose.onNodeWithText("Coins earned").assertExists()
        compose.onNodeWithText("Virtual protection").assertDoesNotExist()
        compose.onNodeWithText("Protected score").assertDoesNotExist()
    }

    @Test fun todayProgressHidesProtectionWhileExcusedTasksKeepTheirStatus() {
        compose.setContent {
            MaterialTheme {
                Column {
                    TeenTodayProgressCard(TodayProgress(90, 0, 0, 90, 10, 0, true, false), false)
                    TeenHistoryTaskCard(JSONObject().put("title", "Morning duty").put("status", "excused"))
                }
            }
        }
        compose.onNodeWithText("100").assertIsDisplayed()
        compose.onNodeWithText("/ 100").assertIsDisplayed()
        compose.onNodeWithContentDescription("Warrior Princess on Holy Fire").assertIsDisplayed()
        compose.onNodeWithText("Excused").assertExists()
        compose.onNodeWithText("virtual", substring = true, ignoreCase = true).assertDoesNotExist()
        compose.onNodeWithText("protection", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test fun questCardsHideMissingDueAndGeneratedApprovalCopy() {
        val task=JSONObject().put("id","synthetic-approved").put("title","Synthetic approved quest")
            .put("points_snapshot",12).put("status","approved")
            .put("review_note","Parent approved without Teen submission")
            .put("decision_note","Thank you for putting everything away.")
        compose.setContent { MaterialTheme {
            TeenQuestCard(task,emptyList(),emptyList(),emptyList(),false) {}
        } }
        compose.onNodeWithText("Approved!").assertIsDisplayed()
        compose.onNodeWithText("time not specified",substring=true,ignoreCase=true).assertDoesNotExist()
        compose.onNodeWithText("due",substring=true,ignoreCase=true).assertDoesNotExist()
        compose.onNodeWithText("Parent approved without Teen submission").assertDoesNotExist()
        compose.onNodeWithText("Thank you for putting everything away.").assertIsDisplayed()
    }

    @Test fun returnedCorrectionShowsAuthoredReasonAndCostaRicaTimestamp() {
        val task=JSONObject().put("id","synthetic-returned").put("title","Synthetic returned quest")
            .put("points_snapshot",12).put("status","approved").put("submission_ready",true)
        val correction=JSONObject().put("id","synthetic-correction").put("occurrence_id","synthetic-returned")
            .put("outcome","returned").put("reason","Please finish the last question.")
            .put("created_at","2026-11-08T23:35:00Z")
        compose.setContent { MaterialTheme {
            TeenQuestCard(task,listOf(correction),emptyList(),emptyList(),false) {}
        } }
        compose.onNodeWithText("Returned for changes").assertIsDisplayed()
        compose.onNodeWithText("Please finish the last question.").assertIsDisplayed()
        compose.onNodeWithText("Sunday 8, November 2026 5:35 PM").assertIsDisplayed()
        compose.onNodeWithText("Review & resubmit").assertIsDisplayed()
        compose.onNodeWithText("Approved!").assertDoesNotExist()
    }
}
