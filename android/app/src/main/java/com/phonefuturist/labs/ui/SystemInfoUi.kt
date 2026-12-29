package com.phonefuturist.labs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.device.SystemInfo
import com.phonefuturist.labs.shared.Reading

/** This phone's system details, read once per screen. */
@Composable
fun rememberSystemInfo(): SystemInfo {
    val context = LocalContext.current
    return remember {
        val chip = (DeviceReader(context).profile().chip as? Reading.Available)?.value
        SystemInfo.read(context, chip)
    }
}

/** Geekbench-style system, CPU and memory sections for a result page. */
@Composable
fun SystemInfoSections(info: SystemInfo) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InfoGroup("System information", info.systemRows())
        InfoGroup("CPU information", info.cpuRows())
        info.memoryRows().takeIf { it.isNotEmpty() }?.let { InfoGroup("Memory information", it) }
    }
}

@Composable
fun InfoGroup(title: String, rows: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title, Modifier.padding(start = 4.dp))
        Panel(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 2.dp), spacing = 0.dp) {
            Column {
                rows.forEachIndexed { i, (label, value) ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    if (value.length > 32) {
                        // Long values (instruction sets, kernels) wrap under the label.
                        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            androidx.compose.material3.Text(value, style = Mono.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurface)
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            Text(value, Modifier.weight(1.2f), style = Mono.copy(fontSize = 15.sp), textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }
}
