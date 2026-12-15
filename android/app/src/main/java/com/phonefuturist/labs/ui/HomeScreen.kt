package com.phonefuturist.labs.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import com.phonefuturist.labs.i18n.I18n
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.shared.DeviceProfile
import com.phonefuturist.labs.shared.Reading

data class Tool(val name: String, val sub: String, val icon: ImageVector, val screen: Screen? = null)

val tools = listOf(
    Tool("Device Passport", "A health check you can keep, compare or share", Icons.Rounded.VerifiedUser, Screen.Passport),
    Tool("Silicon Fingerprint", "Your phone across eight dimensions, and is it normal?", Icons.Rounded.Fingerprint, Screen.Fingerprint),
    Tool("Thermal Intelligence", "When it slows, how far it falls, how fast it recovers", Icons.Rounded.DeviceThermostat, Screen.Thermal),
    Tool("Flight Recorder", "Clocks, heat and power through every run", Icons.Rounded.Timeline, Screen.Flight),
    Tool("PF Bench Full", "Real-world tests: physics, text, 12 MP photos", Icons.Rounded.Insights, Screen.Full),
    Tool("Device inspector", "Chip, clocks, battery, sensors", Icons.Rounded.Smartphone, Screen.Inspector),
    Tool("Throttling test", "How much speed it keeps when hot", Icons.Rounded.Thermostat, Screen.Throttle),
    Tool("Battery and charging", "Watts, charging curve, drain", Icons.Rounded.BatteryChargingFull, Screen.Battery),
    Tool("Camera Lab", "Specs, speed, video, sharpness, processing", Icons.Rounded.CameraAlt, Screen.CameraLab),
    Tool("PF Volume", "Fractal GPU stress test", Icons.Rounded.Waves, Screen.Volume),
    Tool("Display Laboratory", "Frame rate, grayscale, colour, uniformity", Icons.Rounded.Tune, Screen.DisplayLab),
    Tool("Display tests", "Pixels, uniformity, banding, motion", Icons.Rounded.Monitor, Screen.Display),
    Tool("Network", "Speed test, Wi-Fi and signal", Icons.Rounded.NetworkCheck, Screen.Network),
    Tool("Chip compare", "Every flagship chip", Icons.Rounded.Memory, Screen.Chips),
)

/** Planned labs, shown so testers know what's coming. Not tappable. */
val comingLater = emptyList<Tool>()

@Composable
fun HomeScreen(open: (Screen) -> Unit, onRunBench: () -> Unit, large: Boolean) {
    val context = LocalContext.current
    val profile = remember { DeviceReader(context).profile() }
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (large) 3 else 2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PF Labs", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                IconButton(onClick = { open(Screen.Settings) }) {
                    Icon(Icons.Rounded.Settings, contentDescription = I18n.t("Settings"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(26.dp))
                }
                IconButton(onClick = { open(Screen.Account) }) {
                    Icon(Icons.Rounded.AccountCircle, contentDescription = I18n.t("Account"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(30.dp))
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { UpdateBanner() }
        item(span = { GridItemSpan(maxLineSpan) }) { DeviceCard(profile, onInspect = { open(Screen.Inspector) }, onRunBench = onRunBench) }
        item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Labs") }
        items(tools) { t -> ToolTile(t, onClick = t.screen?.let { s -> { open(s) } }) }
        if (comingLater.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("In a later update") }
            items(comingLater) { t -> ToolTile(t, onClick = null) }
        }
    }
}

@Composable
fun DeviceCard(p: DeviceProfile, onInspect: () -> Unit, onRunBench: () -> Unit) {
    GlassHero(Modifier.fillMaxWidth().clickable(onClick = onInspect)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionLabel("This device")
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(rememberSystemInfo().displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                val chip = (p.chip as? Reading.Available)?.value
                Text(listOfNotNull(chip, p.android).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatChip("${p.display.refreshHz.maxOrNull()?.let { Math.round(it) } ?: "?"} Hz", "Display", Modifier.weight(1f))
                StatChip((p.ramGb as? Reading.Available)?.let { "${Math.round(it.value)} GB" } ?: "Hidden", "RAM", Modifier.weight(1f))
                StatChip((p.battery.levelPercent as? Reading.Available)?.let { "${it.value}%" } ?: "Hidden", "Battery", Modifier.weight(1f))
            }
            com.phonefuturist.labs.ui.liquid.PfLiquidButton(I18n.t("Run PF Bench"), onRunBench, Modifier.fillMaxWidth()) {
                Button(
                    onClick = onRunBench,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) { Text("Run PF Bench", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
fun ToolTile(t: Tool, onClick: (() -> Unit)?) {
    Card(Modifier.fillMaxWidth().height(140.dp), onClick = onClick) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            IconTile(t.icon)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(t.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                Text(if (onClick == null) "Coming later" else t.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
    }
}

@Composable
fun LabsScreen(open: (Screen) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            PageHeader("Labs")
        }
        items(tools) { t -> ToolTile(t, onClick = t.screen?.let { s -> { open(s) } }) }
    }
}

@Composable
fun ComingScreen(title: String, body: String) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageHeader(title)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}
