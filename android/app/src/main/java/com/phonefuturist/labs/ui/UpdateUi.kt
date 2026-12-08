package com.phonefuturist.labs.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.phonefuturist.labs.update.AppUpdates
import com.phonefuturist.labs.update.WhatsNew

/** "A new version is ready" card for Home, driven by Google Play in-app updates. */
@Composable
fun UpdateBanner() {
    val state by AppUpdates.state.collectAsState()
    AnimatedVisibility(visible = state != AppUpdates.State.None) {
        GlassHero(Modifier.fillMaxWidth()) {
            when (val s = state) {
                AppUpdates.State.Available -> {
                    Text("A new version of PF Labs is ready", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("It downloads in the background while you keep using the app.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        TextButton(onClick = AppUpdates::dismiss) { Text("Later") }
                        Button(onClick = AppUpdates::startDownload) { Text("Update") }
                    }
                }
                is AppUpdates.State.Downloading -> {
                    Text("Downloading the update…", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                }
                AppUpdates.State.Ready -> {
                    Text("Update downloaded", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Restart PF Labs to finish. It takes a few seconds.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(onClick = AppUpdates::restart) { Text("Restart") }
                    }
                }
                AppUpdates.State.None -> {}
            }
        }
    }
}

/** Shown once after an update: what changed. */
@Composable
fun WhatsNewDialog() {
    val context = LocalContext.current
    var show by remember { mutableStateOf(WhatsNew.shouldShow(context)) }
    if (!show) return
    val close = { WhatsNew.markSeen(context); show = false }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("What's new") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WhatsNew.items.forEach { item ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        androidx.compose.material3.Text("•", color = MaterialTheme.colorScheme.primary)
                        Text(item, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { Button(onClick = close) { Text("Got it") } },
    )
}
