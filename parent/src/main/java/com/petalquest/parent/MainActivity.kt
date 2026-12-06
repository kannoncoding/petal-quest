package com.petalquest.parent

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.petalquest.core.data.LocalData
import com.petalquest.core.model.ServiceConfig
import com.petalquest.core.ui.FamilyAccessScreen
import com.petalquest.core.ui.PetalRole
import com.petalquest.core.ui.PetalTheme
import com.petalquest.core.ui.preferredDarkTheme

class MainActivity : ComponentActivity() {
    private val localData by lazy { LocalData.getInstance(this) }
    private var visualPreview by mutableStateOf(false)
    private var brandPreview by mutableStateOf(false)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        visualPreview = BuildConfig.DEBUG && intent.getBooleanExtra("petal_visual_preview", false)
        brandPreview = BuildConfig.DEBUG && intent.getBooleanExtra("petal_brand_preview", false)
        if (visualPreview || brandPreview) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Registered before Compose so screen handlers take precedence away from Home.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { moveTaskToBack(true) }
        })
        visualPreview = BuildConfig.DEBUG && intent.getBooleanExtra("petal_visual_preview", false)
        brandPreview = BuildConfig.DEBUG && intent.getBooleanExtra("petal_brand_preview", false)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (visualPreview || brandPreview) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { it.remove() }
        }
        setContent {
            var showingBrand by rememberSaveable { mutableStateOf(true) }
            val preferredDark = preferredDarkTheme()
            val dark = showingBrand || brandPreview || preferredDark
            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                )
            }
            ParentAppSizing { PetalTheme(role = PetalRole.Parent) {
                if (brandPreview) {
                    ParentBrandLaunchScreen()
                } else if (visualPreview) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize().safeDrawingPadding()) { ParentFigmaPreview() }
                    }
                } else if (showingBrand) {
                    ParentBrandLaunchScreen(onComplete = { showingBrand = false })
                } else {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            FamilyAccessScreen(true,
                                ServiceConfig(BuildConfig.SERVICE_URL, BuildConfig.SERVICE_PUBLIC_KEY, BuildConfig.BUILD_TYPE),
                                localData, Modifier.fillMaxSize(),
                                parentContentWithAccount = { member, session, service, token, accountContent ->
                                    ParentDashboard(member, session, service, localData, token, accountContent)
                                }, formatTimestamp = ::formatParentTimestamp)
                        }
                    }
                }
            } }
        }
    }
}
