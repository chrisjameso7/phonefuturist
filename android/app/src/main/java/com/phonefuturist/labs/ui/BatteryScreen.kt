package com.phonefuturist.labs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phonefuturist.labs.device.BatteryViewModel
import com.phonefuturist.labs.device.ratePerHour
import com.phonefuturist.labs.shared.Reading
import com.phonefuturist.labs.shared.Reason
import com.phonefuturist.labs.shared.Source
import java.util.Locale

private fun <T> opt(v: T?): Reading<T> = v?.let { Reading.Available(it, Source.Reported) } ?: Reading.Unavailable(Reason.HiddenByPhone)

@Composable
fun BatteryScreen() {
    val vm: BatteryViewModel = viewModel()
    val now by vm.now.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { vm.watch(); onDispose { vm.unwatch() } }
    val view = LocalView.current
    DisposableEffect(session != null && vm.recording) {
        view.keepScreenOn = session != null && vm.recording
        onDispose { view.keepScreenOn = false }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("Battery and charging", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionLabel(listOfNotNull(now.status, now.plug).joinToString(" · "))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("${now.level ?: "?"}%", style = Mono.copy(fontSize = 40.sp))
                        now.watts?.let { Text(String.format(Locale.US, "%+.1f W", it), style = Mono.copy(fontSize = 40.sp), color = if (it >= 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Text(
                        when {
                            now.watts == null -> "This phone hides its battery current, so PF Labs can't show watts. Percentage, voltage and temperature still work."
                            now.charging -> "Watts going into the battery right now."
                            else -> "Watts the phone is drawing from the battery right now."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column {
                    ReadingRow("Current", opt(now.currentMa), { "$it mA" }, divider = false)
                    ReadingRow("Voltage", opt(now.voltageMv), { String.format(Locale.US, "%.2f V", it / 1000.0) })
                    ReadingRow("Temperature", opt(now.temperatureC), { String.format(Locale.US, "%.1f °C", it) })
                    ReadingRow("Health (as Android reports it)", opt(now.health))
                    ReadingRow("Charge cycles", opt(now.cycles))
                    ReadingRow("Charge left", opt(now.chargeMah), { "$it mAh" })
                    ReadingRow("Capacity from charge counter", now.estimatedFullMah?.let { Reading.Available(it, Source.Estimated) } ?: Reading.Unavailable(Reason.HiddenByPhone), { "≈ $it mAh" })
                }
            }
        }
        item {
            Text("Readings come straight from the phone. The capacity figure is worked out from the charge counter, which many phones (including several Samsung models) report loosely, so treat it as a rough guide, not a health test. Samsung owners get a better reading in Samsung Members → Diagnostics → Battery status.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel(if (now.charging) "Charging curve" else "Drain test")
                    val s = session
                    if (s == null) {
                        Text(
                            if (now.charging) "Record watts and percentage every 5 seconds while it charges. Start low (under 30%) for the full curve."
                            else "Record how fast the battery drains while you use the phone normally. Give it at least 15 minutes.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                        )
                        Button(onClick = vm::record, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Start recording") }
                    } else {
                        val minutes = if (s.size > 1) (s.last().timeMs - s.first().timeMs) / 60000 else 0
                        if (rateHint(s)) Text("The percentage changes slowly; the charging speed appears after a few minutes.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        val rate = ratePerHour(s)
                        Text("$minutes min recorded" + (rate?.let { String.format(Locale.US, " · %+.0f%% an hour", it) } ?: ""), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (rate != null && s.last().level != null) {
                            val level = s.last().level!!
                            Text(
                                if (rate > 0) String.format(Locale.US, "About %.0f min to full at this rate.", (100 - level) / rate * 60)
                                else if (rate < 0) String.format(Locale.US, "About %.1f hours left at this rate.", level / -rate)
                                else "Level hasn't moved yet.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (s.size >= 2) {
                            val watts = s.map { it.watts?.toFloat() }
                            if (watts.any { it != null }) {
                                val wMax = watts.filterNotNull().maxOrNull() ?: 1f
                                val wMin = watts.filterNotNull().minOrNull() ?: 0f
                                LineChart(listOf(Series("Watts", watts, MaterialTheme.colorScheme.secondary)), yMin = minOf(0f, wMin), yMax = maxOf(1f, wMax),
                                    yLabel = { String.format(Locale.US, "%.0f W", it) }, describe = "Power over the session")
                            }
                            LineChart(listOf(Series("Battery %", s.map { it.level?.toFloat() }, MaterialTheme.colorScheme.primary)), yMin = 0f, yMax = 100f,
                                yLabel = { "${it.toInt()}%" }, describe = "Battery level over the session")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (vm.recording) OutlinedButton(onClick = vm::stopRecording, modifier = Modifier.weight(1f)) { Text("Stop") }
                            OutlinedButton(onClick = vm::clear, modifier = Modifier.weight(1f)) { Text("Clear") }
                        }
                    }
                }
            }
        }
    }
}

private fun rateHint(s: List<com.phonefuturist.labs.device.BatterySnapshot>) = s.size in 2..36 && ratePerHour(s) == null
