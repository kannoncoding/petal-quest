package com.example.petalquest

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.petalquest.core.ui.ScreenCaptureSettings
import com.petalquest.core.ui.applyScreenCapture
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ScreenCaptureTest {
    @get:Rule val rule=createAndroidComposeRule<ComponentActivity>()

    @Test fun permissionRequiresConfirmationAndCanBeRevoked() {
        val activity=rule.activity
        val prefs=activity.getSharedPreferences("screen_capture",0)
        val original=prefs.getBoolean("allowed",false)
        fun verify(allowed:Boolean)=rule.runOnIdle {
            assertEquals(allowed,prefs.getBoolean("allowed",false))
            assertEquals(!allowed,activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        }
        try {
            prefs.edit().putBoolean("allowed",false).commit()
            rule.runOnUiThread { applyScreenCapture(activity.window) }
            rule.setContent { ScreenCaptureSettings() }
            val toggle=rule.onNodeWithContentDescription("Allow screenshots and recording")
            verify(false)
            toggle.performClick()
            rule.onNodeWithText("Cancel").performClick()
            verify(false)
            toggle.performClick()
            rule.onNodeWithText("Allow").performClick()
            verify(true)
            rule.runOnIdle { applyScreenCapture(activity.window) }
            verify(true)
            toggle.performClick()
            verify(false)
        } finally {
            prefs.edit().putBoolean("allowed",original).commit()
        }
    }
}
