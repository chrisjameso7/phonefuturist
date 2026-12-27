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
        com.phonefuturist.labs.pro.Pro.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** phonefuturistlabs://auth?code=… from Google sign-in in the browser or the sign-up confirmation email. */
    private fun handleLink(intent: Intent?) {
        // From the live progress notification: back to the running test.
        intent?.getStringExtra("pf.live")?.takeIf { it == "Bench" }?.let { AuthLinks.openScreen.value = it }
        if (intent != null && applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
        {
            // Debug builds only: shows the app as it looks once Pro is on sale ("new") and the free tries are used ("tried").
            intent.getStringExtra("pf.pro")?.let { com.phonefuturist.labs.pro.Pro.previewLocked(allTried = it == "tried") }
            intent.getStringExtra("pf.screen")?.let { AuthLinks.openScreen.value = it }
            // Debug builds only: draw a sample share card to a file so CI can show it.
            if (intent.getBooleanExtra("pf.sharecard", false)) Thread { renderSampleCard() }.start()
        }
        val uri = intent?.data ?: return
        if (uri.scheme == "phonefuturistlabs" && uri.host == "auth") {
            uri.getQueryParameter("code")?.takeIf { it.length in 10..4096 }?.let { AuthLinks.code.value = it }
            AuthLinks.openAccount.value = true
        }
    }

    private fun renderSampleCard() = runCatching {
        val chip = (com.phonefuturist.labs.device.DeviceReader(this).profile().chip as? com.phonefuturist.labs.shared.Reading.Available)?.value
        val info = com.phonefuturist.labs.device.SystemInfo.read(this, chip)
        val spec = com.phonefuturist.labs.share.ShareSpec(
            test = "PF Bench", device = info.displayName, chip = info.chip,
            hero = com.phonefuturist.labs.share.ShareScore("Single-core", 1347),
            headline = listOf(com.phonefuturist.labs.share.ShareScore("Multi-core", 6766)),
            scores = listOf(com.phonefuturist.labs.share.ShareScore("Overall", 3399), com.phonefuturist.labs.share.ShareScore("GPU", 7779), com.phonefuturist.labs.share.ShareScore("Memory", 1883), com.phonefuturist.labs.share.ShareScore("Storage", 30)),
            footnote = "pf-bench-native-4", info = info,
            run = listOf("Duration" to "58 s", "Threads" to "8", "Memory bandwidth" to String.format(java.util.Locale.US, "%.1f GB/s", 12.4), "Battery temperature" to "31.2 °C → 36.8 °C", "Charger" to "Not plugged in"),
        )
        val bmp = com.phonefuturist.labs.share.ShareCard.render(this, spec)
        java.io.File(getExternalFilesDir(null), "sharecard.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
