package com.phonefuturist.labs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.shared.Reading
import com.phonefuturist.labs.shared.Reason
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun InspectorScreen(large: Boolean) {
    val context = LocalContext.current
    val reader = remember { DeviceReader(context) }
    val p = remember { reader.profile() }
    val caps = remember { reader.capabilities() }
    var clocks by remember { mutableStateOf(reader.currentMhz()) }
    var battery by remember { mutableStateOf(p.battery) }
    var thermal by remember { mutableStateOf(reader.thermalStatus()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            clocks = reader.currentMhz(); battery = reader.battery(); thermal = reader.thermalStatus()
        }
    }
    fun f1(d: Double) = String.format(Locale.US, "%.1f", d)

    val left: LazyListScope.() -> Unit = {
        item { Header("${p.maker} ${p.model}", "${p.modelCode} · ${p.android} · ${p.formFactor.name}") }
        item {
            Group("Chip") {
                ReadingRow("Chip", p.chip, divider = false)
                p.clusters.forEachIndexed { i, c -> ReadingRow("Cluster ${i + 1} · ${c.cores} cores", c.maxMhz, { "$it MHz max" }) }
                ReadingRow("GPU API", p.vulkan)
            }
        }
        item {
            Group("Live CPU clocks") {
                if (clocks.all { it == null }) {
                    ReadingRow("All cores", Reading.Unavailable(Reason.HiddenByPhone), divider = false)
                } else clocks.forEachIndexed { i, mhz ->
                    ReadingRow("Core $i", mhz?.let { Reading.Available(it) } ?: Reading.Unavailable(Reason.HiddenByPhone), { "$it MHz" }, divider = i > 0)
                }
            }
        }
        item {
            Group("Memory and storage") {
                ReadingRow("RAM", p.ramGb, { "${f1(it)} GB" }, divider = false)
                ReadingRow("Storage", p.storageGb, { "${Math.round(it)} GB" })
            }
        }
    }
    val right: LazyListScope.() -> Unit = {
        item {
            Group("Display") {
                ReadingRow("Resolution", Reading.Available("${p.display.widthPx} × ${p.display.heightPx}"), divider = false)
                ReadingRow("Refresh rates", Reading.Available(p.display.refreshHz.joinToString(", ") { "${Math.round(it)}" } + " Hz"))
                ReadingRow("Density", Reading.Available("${p.display.densityDpi} dpi"))
                ReadingRow("HDR", p.display.hdr, { it.joinToString(", ") })
            }
        }
        item {
            Group("Battery") {
                ReadingRow("Level", battery.levelPercent, { "$it%" }, divider = false)
                ReadingRow("Temperature", battery.temperatureC, { "${f1(it)} °C" })
                ReadingRow("Voltage", battery.voltageMv, { "$it mV" })
                ReadingRow("Current", battery.currentMa, { "$it mA" })
                ReadingRow("Health", battery.health)
                ReadingRow("Design capacity", battery.capacityMah)
                ReadingRow("Thermal status", thermal)
            }
        }
        item {
            Group("Cameras") {
                if (p.cameras.isEmpty()) ReadingRow("Cameras", Reading.Unavailable(Reason.HiddenByPhone), divider = false)
                p.cameras.forEachIndexed { i, c ->
                    // 49.9 MP sensors are sold as 50 MP; round to whole megapixels above 10.
                    val mp = (c.megapixels as? Reading.Available)?.value?.let { if (it >= 10) "${Math.round(it)} MP" else "${f1(it)} MP" }
                    val focal = c.equivalentMm?.let { "$it mm" }
                    val ap = c.apertures.firstOrNull()?.let { "f/${f1(it.toDouble())}" }
                    ReadingRow(c.role, Reading.Available(listOfNotNull(mp, c.sensorFormat, focal, ap, if (c.ois) "OIS" else null).joinToString(" · ").ifEmpty { "Listed" }), divider = i > 0)
                }
                Text(
                    "Lenses Android shares with apps. Focal lengths are 35 mm equivalents. Some phones hide extra lenses.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        item {
            Group("What this phone lets PF Labs measure") {
                caps.all.entries.forEachIndexed { i, (cap, state) ->
                    ReadingRow(cap.label, state, { "Yes" }, divider = i > 0)
                }
            }
        }
        item {
            Group("Sensors · ${p.sensors.size}") {
                p.sensors.forEachIndexed { i, s -> ReadingRow(s, Reading.Available("✓"), divider = i > 0) }
            }
        }
    }

    val pad = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)
    if (large) {
        // Two panes, split down the middle so nothing sits on a book-style hinge.
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            LazyColumn(Modifier.weight(1f), contentPadding = pad, verticalArrangement = Arrangement.spacedBy(16.dp), content = left)
            LazyColumn(Modifier.weight(1f), contentPadding = pad, verticalArrangement = Arrangement.spacedBy(16.dp), content = right)
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad, verticalArrangement = Arrangement.spacedBy(16.dp)) { left(); right() }
    }
}

@Composable
private fun Header(title: String, sub: String) {
    Column {
        PageHeader("Inspector")
        androidx.compose.material3.Text(title, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleMedium)
        androidx.compose.material3.Text(sub, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title, Modifier.padding(start = 4.dp))
        Panel(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 2.dp), spacing = 0.dp) { content() }
    }
}
