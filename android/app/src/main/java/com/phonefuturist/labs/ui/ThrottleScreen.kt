package com.phonefuturist.labs.ui

import com.phonefuturist.labs.bench.RECOVERY_REST_SEC

import androidx.compose.ui.Alignment

import androidx.compose.runtime.mutableStateOf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phonefuturist.labs.bench.BenchRunner
import com.phonefuturist.labs.bench.ThrottleSample
import com.phonefuturist.labs.bench.ThrottleState
import com.phonefuturist.labs.bench.ThrottleViewModel
import com.phonefuturist.labs.bench.summarize
import com.phonefuturist.labs.shared.Reading
import java.util.Locale

private val DURATIONS = listOf(3, 10, 20)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThrottleScreen() {
    val vm: ThrottleViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val view = LocalView.current
    val busy = state is ThrottleState.Running || state is ThrottleState.Recovering
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }
    val context = LocalContext.current
    val warnings = remember { BenchRunner(context).warnings() }
    var pick by rememberSaveable { mutableIntStateOf(1) }
    var recovery by rememberSaveable { mutableStateOf(true) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Throttling test", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text("Every core works flat out while PF Labs records how much speed your phone keeps as it heats up.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when (val s = state) {
            ThrottleState.Ready, is ThrottleState.Failed -> {
                if (s is ThrottleState.Failed) item { Text(s.message, color = MaterialTheme.colorScheme.error) }
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            warnings.forEach { Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                DURATIONS.forEachIndexed { i, m ->
                                    SegmentedButton(selected = pick == i, onClick = { pick = i }, shape = SegmentedButtonDefaults.itemShape(i, DURATIONS.size)) { Text("$m min") }
                                }
                            }
                            Text(
                                if (DURATIONS[pick] == 20) "20 minutes shows the full story: most phones settle into their real sustained speed after 10 to 15 minutes. This will be a Pro test; it's open to everyone during testing."
                                else "Your phone will get hot. Keep PF Labs open; the screen stays on.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Measure recovery", fontWeight = FontWeight.SemiBold)
                                    Text("Rests 2 minutes afterwards, then checks how much speed comes back.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                }
                                androidx.compose.material3.Switch(checked = recovery, onCheckedChange = { recovery = it })
                            }
                            Button(onClick = { vm.start(DURATIONS[pick], recovery) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Start ${DURATIONS[pick]}-minute test", fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
            }
            is ThrottleState.Running -> {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            val done = s.samples.size * 10
                            val total = s.minutes * 60
                            Text("${done / 60}:${"%02d".format(done % 60)} of ${s.minutes}:00", style = Mono.copy(fontSize = 22.sp))
                            LinearProgressIndicator(progress = { done / total.toFloat() }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
                            summarize(s.samples)?.let { Text("Now at ${pct(it.finalShare)} of its best", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                            OutlinedButton(onClick = vm::stop, modifier = Modifier.fillMaxWidth()) { Text("Stop") }
                        }
                    }
                }
                charts(s.samples)
            }
            is ThrottleState.Recovering -> {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Cooling down", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("${s.secondsLeft / 60}:${"%02d".format(s.secondsLeft % 60)}", style = Mono.copy(fontSize = 22.sp))
                            LinearProgressIndicator(progress = { 1f - s.secondsLeft / RECOVERY_REST_SEC.toFloat() }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
                            Text("Leave the phone alone. After the rest, a 10-second burst checks how much speed comes back.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = vm::stop, modifier = Modifier.fillMaxWidth()) { Text("Skip") }
                        }
                    }
                }
                charts(s.samples)
            }
            is ThrottleState.Done -> {
                val sum = summarize(s.samples)!!
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SectionLabel("Stability")
                            Text(pct(sum.stability), style = Mono.copy(fontSize = 40.sp))
                            Text(
                                when {
                                    sum.stability >= 0.9 -> "Holds its speed well under sustained load."
                                    sum.stability >= 0.75 -> "Slows down noticeably once it heats up."
                                    else -> "Throttles hard: expect long games and exports to run much slower than the first minute."
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column {
                            ReadingRow("Lowest vs best window", Reading.Available(sum.stability), { pct(it) }, divider = false)
                            ReadingRow("At the end", Reading.Available(sum.finalShare), { pct(it) })
                            ReadingRow("Starts slowing (below 90%)", Reading.Available(sum.throttleAtSec?.let { "after ${it / 60}:${"%02d".format(it % 60)}" } ?: "Never"))
                            ReadingRow("Battery temperature", Reading.Available("${s.samples.first().batteryC?.let { "%.0f".format(it) } ?: "?"} → ${s.samples.last().batteryC?.let { "%.0f".format(it) } ?: "?"} °C"))
                            ReadingRow("Thermal status at the end", Reading.Available(s.samples.last().thermal ?: "Not reported"))
                            ReadingRow("Length", Reading.Available("${s.samples.size * 10 / 60} min ${s.samples.size * 10 % 60} s"))
                            s.recovery?.let { r ->
                                ReadingRow("Speed after a 2-minute rest", Reading.Available(r.share), { pct(it) })
                                r.tempDropC?.let { ReadingRow("Battery cooled by", Reading.Available(it), { v -> String.format(java.util.Locale.US, "%.1f °C", v) }) }
                            }
                        }
                    }
                }
                charts(s.samples)
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = vm::reset, modifier = Modifier.weight(1f)) { Text("Done") }
                        Button(onClick = { vm.start(s.minutes) }, modifier = Modifier.weight(1f)) { Text("Run again") }
                    }
                }
            }
        }
    }
}

private fun pct(v: Double) = String.format(Locale.US, "%.0f%%", v * 100)

private fun androidx.compose.foundation.lazy.LazyListScope.charts(samples: List<ThrottleSample>) {
    if (samples.size < 2) return
    val peak = samples.maxOf { it.rate }.toFloat()
    item {
        Card(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Performance, % of best")
                LineChart(
                    listOf(Series("", samples.map { (it.rate / peak * 100).toFloat() }, MaterialTheme.colorScheme.primary)),
                    yMin = 0f, yMax = 100f, yLabel = { "${it.toInt()}%" },
                    describe = "Performance over time, ending at ${(samples.last().rate / peak * 100).toInt()} percent of best",
                )
            }
        }
    }
    val clusters = samples.first().clusterMhz.size
    val maxMhz = samples.flatMap { it.clusterMhz.filterNotNull() }.maxOrNull()?.toFloat()
    if (maxMhz != null) item {
        val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.error)
        Card(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("CPU clocks")
                LineChart(
                    (0 until clusters).map { c -> Series("Cluster ${c + 1}", samples.map { it.clusterMhz.getOrNull(c)?.toFloat() }, colors[c % colors.size]) },
                    yMin = 0f, yMax = maxMhz, yLabel = { "${it.toInt()} MHz" }, describe = "CPU clock speeds per cluster over time",
                )
            }
        }
    }
    val temps = samples.mapNotNull { it.batteryC }
    if (temps.isNotEmpty()) item {
        Card(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Battery temperature")
                LineChart(
                    listOf(Series("", samples.map { it.batteryC?.toFloat() }, MaterialTheme.colorScheme.error)),
                    yMin = (temps.min() - 2).toFloat(), yMax = (temps.max() + 2).toFloat(), yLabel = { "${it.toInt()} °C" },
                    describe = "Battery temperature over time, from ${temps.first().toInt()} to ${temps.last().toInt()} degrees",
                )
            }
        }
    }
}
