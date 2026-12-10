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
import com.phonefuturist.labs.update.AppUpdates
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    private val updateFlow = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }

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
        AppUpdates.attach(this, updateFlow)
        val crash = com.phonefuturist.labs.crash.CrashReports.pending(this)
        setContent {
            val mode = com.phonefuturist.labs.settings.AppSettings.themeMode
            PfTheme(dark = when (mode) {
                com.phonefuturist.labs.settings.ThemeMode.Dark -> true
                com.phonefuturist.labs.settings.ThemeMode.Light -> false
                com.phonefuturist.labs.settings.ThemeMode.System -> androidx.compose.foundation.isSystemInDarkTheme()
            }) {
                var report by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(crash) }
                val r = report
                if (r != null) com.phonefuturist.labs.crash.CrashScreen(r, onDone = { report = null })
                else PfApp(windowSize = calculateWindowSizeClass(this))
            }
        }
    }

    /** Language changes (from the app or Android settings) no longer restart the activity: redraw in place. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.phonefuturist.labs.i18n.I18n.init(this)
    }

    override fun onResume() {
        super.onResume()
        AppUpdates.check()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** phonefuturistlabs://auth?code=… from Google sign-in in the browser or the sign-up confirmation email. */
    private fun handleLink(intent: Intent?) {
        if (intent != null && applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
            intent.getStringExtra("pf.screen")?.let { AuthLinks.openScreen.value = it }
        val uri = intent?.data ?: return
        if (uri.scheme == "phonefuturistlabs" && uri.host == "auth") {
            uri.getQueryParameter("code")?.takeIf { it.length in 10..4096 }?.let { AuthLinks.code.value = it }
            AuthLinks.openAccount.value = true
        }
    }
}
