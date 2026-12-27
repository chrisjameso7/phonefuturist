package com.phonefuturist.labs.ui

import com.phonefuturist.labs.pro.Pro
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.settings.AppCache
import com.phonefuturist.labs.settings.AppSettings
import com.phonefuturist.labs.settings.GlassStyle
import com.phonefuturist.labs.settings.ThemeMode
import com.phonefuturist.labs.ui.liquid.LiquidGlassAvailable
import com.phonefuturist.labs.update.AppUpdates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Appearance, glass effect, language, cache and app info in one place. */
@Composable
fun SettingsScreen(open: (Screen) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheBytes by remember { mutableLongStateOf(-1L) }
    var cleared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { cacheBytes = withContext(Dispatchers.IO) { AppCache.sizeBytes(context) } }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { PageHeader("Settings") }

        if (Pro.forSale || Pro.active) item { OptionRow("PF Labs Pro", if (Pro.active) I18n.t("On") else "›", false, onClick = { open(Screen.Pro) }) }

        item { SectionLabel("Appearance", Modifier.padding(start = 4.dp, top = 8.dp)) }
        val modes = listOf(ThemeMode.System to "Match my phone", ThemeMode.Dark to "Dark mode", ThemeMode.Light to "Light mode")
        modes.forEach { (mode, label) ->
            item { OptionRow(I18n.t(label), "", AppSettings.themeMode == mode, onClick = { AppSettings.setTheme(mode) }) }
        }

        item { SectionLabel("Glass effect", Modifier.padding(start = 4.dp, top = 12.dp)) }
        item {
            OptionRow(
                "Liquid Glass",
                if (LiquidGlassAvailable) "" else I18n.t("Needs Android 13"),
                AppSettings.glassStyle == GlassStyle.Liquid && LiquidGlassAvailable,
                onClick = { if (LiquidGlassAvailable) AppSettings.setGlass(GlassStyle.Liquid) },
            )
        }
        item { OptionRow(I18n.t("Live blur"), "", AppSettings.glassStyle == GlassStyle.Blur || !LiquidGlassAvailable, onClick = { AppSettings.setGlass(GlassStyle.Blur) }) }
        item {
            Text(
                if (AppSettings.glassStyle == GlassStyle.Liquid && LiquidGlassAvailable) "Bends and refracts what's behind it. Android 13 and newer."
                else "A frosted blur that works on every phone.",
                Modifier.padding(start = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }

        item { SectionLabel("Results", Modifier.padding(start = 4.dp, top = 12.dp)) }
        item { OptionRow(I18n.t("Post results automatically"), "", AppSettings.autoPost, onClick = { AppSettings.changeAutoPost(!AppSettings.autoPost) }) }
        item {
            Text(
                "Results go to the public leaderboard without your name. Turn this off to choose each time.",
                Modifier.padding(start = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }

        item { SectionLabel("Language", Modifier.padding(start = 4.dp, top = 12.dp)) }
        item { OptionRow(I18n.current.name, "›", false, onClick = { open(Screen.Language) }) }

        item { SectionLabel("Storage", Modifier.padding(start = 4.dp, top = 12.dp)) }
        item {
            Panel {
                InfoRow(I18n.t("Cache"), if (cacheBytes < 0) "…" else formatBytes(cacheBytes), divider = false)
                Text("Temporary files only. Your results and history stay.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                PillButton(if (cleared) I18n.t("Cleared") else I18n.t("Clear cache"), primary = false, enabled = cacheBytes > 0 && !cleared) {
                    scope.launch {
                        withContext(Dispatchers.IO) { AppCache.clear(context) }
                        cacheBytes = withContext(Dispatchers.IO) { AppCache.sizeBytes(context) }
                        cleared = true
                    }
                }
            }
        }

        item { SectionLabel("About", Modifier.padding(start = 4.dp, top = 12.dp)) }
        item { Panel { InfoRow("PF Labs", AppUpdates.versionName(context), divider = false) } }
        item { OptionRow(I18n.t("Licences"), "›", false, onClick = { open(Screen.Licences) }) }
    }
}

private fun formatBytes(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
}
