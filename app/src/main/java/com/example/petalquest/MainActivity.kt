package com.example.petalquest

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.example.petalquest.ui.theme.PetalQuestTheme

class MainActivity : ComponentActivity() {
    private val localData by lazy { com.petalquest.core.data.LocalData.getInstance(this) }
    private var navigationIntentVersion by androidx.compose.runtime.mutableIntStateOf(0)
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        com.petalquest.core.ui.applyScreenCapture(window,BuildConfig.DEBUG && intent?.getBooleanExtra("petal_design_preview",false)==true)
        navigationIntentVersion++
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.petalquest.core.ui.applyScreenCapture(window,BuildConfig.DEBUG && intent?.getBooleanExtra("petal_design_preview",false)==true)
        // Registered before Compose so screen handlers take precedence away from Home.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { moveTaskToBack(true) }
        })
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    if (!(BuildConfig.DEBUG && intent?.getBooleanExtra("petal_design_preview", false) == true)) {
                        try { com.example.petalquest.health.TeenHealthSync.getInstance(this@MainActivity).poll() } catch (_: Exception) { /* No enrollment or health logging on startup. */ }
                    }
                    delay(30_000L)
                }
            }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(16, 21, 32)),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(16, 21, 32))
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Reveal the activity's full-size branding as soon as its first frame is ready.
            splashScreen.setOnExitAnimationListener { it.remove() }
        }
        setContent {
            PetalQuestTheme {
                var showingBrand by rememberSaveable { mutableStateOf(true) }
                androidx.compose.runtime.key(navigationIntentVersion) {
                LaunchedEffect(showingBrand) {
                    if (!showingBrand) this@MainActivity.enableEdgeToEdge()
                }
                if (showingBrand) {
                    BrandLaunchScreen(onComplete = { showingBrand = false })
                } else if(BuildConfig.DEBUG && intent?.getBooleanExtra("petal_design_preview",false)==true) {
                    androidx.compose.material3.Surface(Modifier.fillMaxSize(),color=androidx.compose.material3.MaterialTheme.colorScheme.background) { TeenDesignPreview() }
                } else {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    var showPreviews by remember { mutableStateOf(false) }
                    if (!showPreviews || !BuildConfig.DEBUG) {
                        com.petalquest.core.ui.FamilyAccessScreen(false, com.petalquest.core.model.ServiceConfig(BuildConfig.SERVICE_URL, BuildConfig.SERVICE_PUBLIC_KEY, BuildConfig.BUILD_TYPE), localData,
                            modifier = Modifier.padding(innerPadding),
                            teenContentWithAccount = { member, session, service, token, accountContent ->
                                TeenQuestScreen(member, session, service, token, localData, accountContent = accountContent,
                                    developerContent = {
                                        if (BuildConfig.DEBUG) OutlinedButton(onClick = { showPreviews = true }) { Text("Developer previews") }
                                    })
                            })
                    } else {
                        var showAssets by remember { mutableStateOf(false) }
                        if (showAssets) {
                            Phase5AssetPreview(lifecycle = this@MainActivity.lifecycle, onBack = { showAssets = false }, modifier = Modifier.padding(innerPadding))
                        } else {
                            Column(modifier = Modifier.padding(innerPadding)) {
                                OutlinedButton(onClick = { startActivity(android.content.Intent(this@MainActivity, com.example.petalquest.health.PrivateCycleActivity::class.java)) }) { Text("Private cycle log") }
                                OutlinedButton(onClick = { showPreviews = false }) { Text("Return to Petal Quest") }
                                OutlinedButton(onClick = { showAssets = true }) { Text("Phase 5 asset visual review") }
                                Phase2SetupScreen(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                }
            }
            }
        }
    }
}

@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Text(
        text = "Hello $name!",
        modifier = modifier
    )
}

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    PetalQuestTheme {
        Greeting("Android")
    }
}
