package com.phonefuturist.labs

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.phonefuturist.labs.account.AuthLinks
import com.phonefuturist.labs.ui.PfApp
import com.phonefuturist.labs.ui.theme.PfTheme

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Android 12+ animates the logo; hold the splash long enough for the animation to finish.
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val shownAt = android.os.SystemClock.uptimeMillis()
            splash.setKeepOnScreenCondition { android.os.SystemClock.uptimeMillis() - shownAt < 900 }
        }
        enableEdgeToEdge()
        handleLink(intent)
        com.phonefuturist.labs.i18n.I18n.init(this)
        setContent {
            PfTheme {
                PfApp(windowSize = calculateWindowSizeClass(this))
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** phonefuturistlabs://auth?code=… from Google sign-in on the website. */
    private fun handleLink(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "phonefuturistlabs" && uri.host == "auth") {
            uri.getQueryParameter("code")?.takeIf { it.length in 10..4096 }?.let {
                AuthLinks.code.value = it
                AuthLinks.openAccount.value = true
            }
        }
    }
}
