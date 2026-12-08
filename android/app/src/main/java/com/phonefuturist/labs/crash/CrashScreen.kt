package com.phonefuturist.labs.crash

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.ui.Text
import kotlinx.coroutines.launch

/** Shown on the launch after a crash, before the rest of the app loads. */
@Composable
fun CrashScreen(report: CrashReports.Report, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Text("PF Labs closed unexpectedly", style = MaterialTheme.typography.headlineSmall)
        Text("Send the error report so we can fix it. It holds the error, app version and phone model.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (failed) Text("Couldn't send. Check your connection.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        Button(
            enabled = !sending,
            onClick = {
                sending = true; failed = false
                scope.launch {
                    if (CrashReports.send(context, report)) { CrashReports.markSeen(context); onDone() } else { failed = true; sending = false }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (sending) "Sending…" else "Send report") }
        OutlinedButton(onClick = { CrashReports.markSeen(context); onDone() }, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
        TextButton(onClick = { details = !details }) { Text(if (details) "Hide details" else "Show details") }
        if (details) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                androidx.compose.material3.Text(
                    report.trace.take(6000),
                    fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp,
                    modifier = Modifier.padding(12.dp).horizontalScroll(rememberScrollState()),
                )
            }
        }
    }
}
