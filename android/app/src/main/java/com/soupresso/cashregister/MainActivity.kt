package com.soupresso.cashregister

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.soupresso.cashregister.data.api.ApiClient
import com.soupresso.cashregister.ui.theme.SoupressoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Dark icons on the light top-bar background
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
            .isAppearanceLightStatusBars = true
        ApiClient.init(this)
        setContent {
            SoupressoTheme {
                SoupressoApp()
            }
        }
    }
}
