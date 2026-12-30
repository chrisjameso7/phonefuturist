package com.phonefuturist.labs.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phonefuturist.labs.account.AccountRepository
import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.pro.Pro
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

private enum class Choice { Theme, Glass }

/** Your account first, then grouped rows that show what each setting is now. */
@Composable
fun SettingsScreen(open: (Screen) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by AccountRepository.get(context).session.collectAsState()
    var cacheBytes by remember { mutableLongStateOf(-1L) }
    var cleared by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf<Choice?>(null) }
    LaunchedEffect(Unit) { cacheBytes = withContext(Dispatchers.IO) { AppCache.sizeBytes(context) } }
    val liquid = AppSettings.glassStyle == GlassStyle.Liquid && LiquidGlassAvailable
    val themes = listOf(ThemeMode.System to "Match my phone", ThemeMode.Dark to "Dark mode", ThemeMode.Light to "Light mode")

    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageHeader("Settings") }
        item { AccountRow(session?.email, session != null) { open(Screen.Account) } }

        item { SectionTitle("General") }
        item {
            SettingsGroup(buildList {
                if (Pro.forSale || Pro.active) add(row { SettingRow(Icons.Rounded.WorkspacePremium, "PF Labs Pro", if (Pro.active) "On" else null) { open(Screen.Pro) } })
                add(row { SettingRow(Icons.Rounded.Palette, "Appearance", themes.first { it.first == AppSettings.themeMode }.second) { choosing = Choice.Theme } })
                add(row { SettingRow(Icons.Rounded.BlurOn, "Glass effect", if (liquid) "Liquid Glass" else "Live blur") { choosing = Choice.Glass } })
                add(row { SettingRow(Icons.Rounded.Language, "Language", I18n.current.name) { open(Screen.Language) } })
                add(row { SettingRow(Icons.Rounded.Notifications, "Notifications", "Test progress and finished runs") { context.notificationSettings() } })
            })
        }

        item { SectionTitle("Results") }
        item {
            SettingsGroup(listOf(
                row { SettingSwitch(Icons.Rounded.CloudUpload, "Post results automatically", "Results go to the public leaderboard without your name. Turn this off to choose each time.", AppSettings.autoPost, AppSettings::changeAutoPost) },
                row {
                    SettingRow(
                        Icons.Rounded.CleaningServices, if (cleared) "Cleared" else "Clear cache", "Temporary files only. Your results and history stay.",
                        value = if (cacheBytes < 0) "…" else formatBytes(cacheBytes), arrow = false, enabled = cacheBytes > 0 && !cleared,
                    ) {
                        scope.launch {
                            withContext(Dispatchers.IO) { AppCache.clear(context) }
                            cacheBytes = withContext(Dispatchers.IO) { AppCache.sizeBytes(context) }
                            cleared = true
                        }
                    }
                },
            ))
        }

        item { SectionTitle("Help and about") }
        item {
            SettingsGroup(listOf(
                row { SettingRow(Icons.Rounded.Mail, "Send feedback") { context.feedback() } },
                row { SettingRow(Icons.Rounded.Star, "Rate on Google Play") { context.browse("https://play.google.com/store/apps/details?id=${context.packageName}") } },
                row { SettingRow(Icons.Rounded.Shield, "Privacy policy") { context.browse("https://phonefuturist.com/privacy/labs") } },
                row { SettingRow(Icons.Rounded.Description, "Licences") { open(Screen.Licences) } },
                row { SettingRow(Icons.Rounded.Info, "Version", value = AppUpdates.versionName(context), arrow = false, onClick = null) },
            ))
        }
        item {
            androidx.compose.material3.Text(
                "© 2026 PhoneFuturist. All rights reserved.\nA Lumiere publication.",
                Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    when (choosing) {
        Choice.Theme -> ChoiceSheet("Appearance", themes.map { Option(it.second) }, themes.indexOfFirst { it.first == AppSettings.themeMode }, onClose = { choosing = null }) { AppSettings.setTheme(themes[it].first) }
        Choice.Glass -> ChoiceSheet(
            "Glass effect",
            listOf(
                Option("Liquid Glass", if (LiquidGlassAvailable) "Bends and refracts what's behind it. Android 13 and newer." else "Needs Android 13", LiquidGlassAvailable),
                Option("Live blur", "A frosted blur that works on every phone."),
            ),
            if (liquid) 0 else 1, onClose = { choosing = null },
        ) { AppSettings.setGlass(if (it == 0) GlassStyle.Liquid else GlassStyle.Blur) }
        null -> Unit
    }
}

@Composable
private fun AccountRow(email: String?, signedIn: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().panelSurface().clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(if (signedIn) Color(0xFF128FFF) else MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            val initial = email?.firstOrNull()?.uppercase()
            if (signedIn && initial != null) androidx.compose.material3.Text(initial, style = MaterialTheme.typography.titleLarge, color = Color(0xFF0A0A0B))
            else Icon(Icons.Rounded.Person, null, tint = if (signedIn) Color(0xFF0A0A0B) else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f)) {
            if (signedIn) androidx.compose.material3.Text(email ?: "PF Labs", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else Text("Sign in", style = MaterialTheme.typography.titleMedium)
            Text(if (signedIn) "Account" else "Optional. Links the results you post to you.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Arrow()
    }
}

/** Rows in one panel; the hairline starts where the words do. */
@Composable
private fun SettingsGroup(rows: List<@Composable () -> Unit>) {
    Column(Modifier.fillMaxWidth().panelSurface()) {
        rows.forEachIndexed { i, r ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 64.dp), color = MaterialTheme.colorScheme.outline)
            r()
        }
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, detail: String? = null, value: String? = null, arrow: Boolean = true, enabled: Boolean = true, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RowWords(icon, title, detail, Modifier.weight(1f))
        if (value != null) androidx.compose.material3.Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        if (arrow) Arrow()
    }
}

/** On or off. The whole row is the switch. */
@Composable
private fun SettingSwitch(icon: ImageVector, title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RowWords(icon, title, detail, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun RowWords(icon: ImageVector, title: String, detail: String?, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Arrow() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)

private class Option(val name: String, val detail: String? = null, val enabled: Boolean = true)

/** A short list of choices that slides up from the bottom. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceSheet(title: String, options: List<Option>, selected: Int, onClose: () -> Unit, onPick: (Int) -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(title, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            options.forEachIndexed { i, o ->
                Row(
                    Modifier.fillMaxWidth().selectable(i == selected, enabled = o.enabled, role = Role.RadioButton) { onPick(i); onClose() }
                        .heightIn(min = 60.dp).padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(o.name, style = MaterialTheme.typography.bodyLarge, color = if (o.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (o.detail != null) Text(o.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    RadioButton(i == selected, onClick = null, enabled = o.enabled)
                }
            }
        }
    }
}

private fun Context.go(intent: Intent) = runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
private fun Context.browse(url: String) { go(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
private fun Context.notificationSettings() { go(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }

/** An email with the version and phone filled in, since every report needs them. Falls back to the website. */
private fun Context.feedback() {
    val about = Uri.encode("PF Labs ${AppUpdates.versionName(this)}, ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}")
    if (!go(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:contact@phonefuturist.com?subject=$about")))) browse("https://pflabs.phonefuturist.com/support")
}

private fun formatBytes(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
}
