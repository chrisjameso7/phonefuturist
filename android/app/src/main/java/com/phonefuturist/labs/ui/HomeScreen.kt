package com.phonefuturist.labs.ui

import com.phonefuturist.labs.pro.Pro
import com.phonefuturist.labs.pro.ProFeature
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Camera
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Thermostat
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

/** Camera Lab is the flagship: it leads Home, and its tests come first. */
val cameraTools = listOf(
    Tool("Camera score", "Speed and video in one number", Icons.Rounded.Speed, Screen.CameraScore),
    Tool("Camera speed", "Start-up, focus, shutter lag, shot to shot", Icons.Rounded.CameraAlt, Screen.CameraSpeed),
    Tool("Video", "Real frame rate, dropped frames, bitrate", Icons.Rounded.Videocam, Screen.CameraVideo),
    Tool("Sharpness and noise", "Resolution from the PF chart", Icons.Rounded.CenterFocusStrong, Screen.CameraSharpness),
    Tool("Camera X-ray", "How much your camera app processes photos", Icons.Rounded.Tune, Screen.Camera),
    Tool("Camera specs", "Lenses, video modes, HDR, zoom", Icons.Rounded.Camera, Screen.CameraSpecs),
)

val testTools = listOf(
    Tool("PF Volume", "Heavy GPU stress test", Icons.Rounded.Waves, Screen.Volume),
    Tool("Throttling test", "How much speed it keeps when hot", Icons.Rounded.Thermostat, Screen.Throttle),
    Tool("Thermal Intelligence", "When it slows and how fast it recovers", Icons.Rounded.DeviceThermostat, Screen.Thermal),
    Tool("Flight Recorder", "Clocks, heat and power through every run", Icons.Rounded.Timeline, Screen.Flight),
)

val phoneTools = listOf(
    Tool("Device Passport", "A health check you can keep or share", Icons.Rounded.VerifiedUser, Screen.Passport),
    Tool("Silicon Fingerprint", "Is your phone normal for its model?", Icons.Rounded.Fingerprint, Screen.Fingerprint),
    Tool("Device inspector", "Chip, clocks, battery, sensors", Icons.Rounded.Smartphone, Screen.Inspector),
    Tool("Battery and charging", "Watts, charging curve, drain", Icons.Rounded.BatteryChargingFull, Screen.Battery),
    Tool("Display Laboratory", "Frame rate, grayscale, colour, uniformity", Icons.Rounded.Monitor, Screen.DisplayLab),
    Tool("Display tests", "Pixels, banding, motion", Icons.Rounded.Monitor, Screen.Display),
    Tool("Network", "Speed test, Wi-Fi and signal", Icons.Rounded.NetworkCheck, Screen.Network),
    Tool("Chip compare", "Every flagship chip", Icons.Rounded.Memory, Screen.Chips),
)

/** Tools that are Pro as a whole. Others only have Pro parts inside. */
fun proFeature(s: Screen?): ProFeature? = when (s) {
    Screen.CameraSpeed -> ProFeature.CameraSpeed
    Screen.CameraVideo -> ProFeature.CameraVideo
    Screen.CameraSharpness -> ProFeature.CameraSharpness
    Screen.Camera -> ProFeature.CameraXray
    else -> null
}

val tools = cameraTools + testTools + phoneTools

@Composable
fun HomeScreen(open: (Screen) -> Unit, onRunBench: () -> Unit) {
    val context = LocalContext.current
    val profile = remember { DeviceReader(context).profile() }
    val specs = remember { com.phonefuturist.labs.camera.CameraSpecs.read(context) }
    val last by remember { com.phonefuturist.labs.bench.BenchDb.get(context).runs().all() }.collectAsState(initial = emptyList())
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val chip = (profile.chip as? Reading.Available)?.value
                    MonoCaps(listOfNotNull(rememberSystemInfo().displayName, chip).joinToString(" · "))
                    Text("PF Labs", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = { open(Screen.Settings) }) {
                    Icon(Icons.Rounded.Settings, contentDescription = I18n.t("Settings"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                }
                IconButton(onClick = { open(Screen.Account) }) {
                    Icon(Icons.Rounded.AccountCircle, contentDescription = I18n.t("Account"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(28.dp))
                }
            }
        }
        item { UpdateBanner() }
        item { Box(Modifier.entrance(0)) { CameraHero(specs, onLab = { open(Screen.CameraLab) }, onScore = { open(Screen.CameraScore) }) } }
        item { Box(Modifier.entrance(1)) { BenchStrip(last.firstOrNull(), onRunBench) } }
        item { Box(Modifier.entrance(2)) { Group("Camera Lab", cameraTools.filter { it.screen != Screen.CameraScore }, open) } }
        item { Box(Modifier.entrance(3)) { Group("Tests", testTools, open) } }
        item { Box(Modifier.entrance(4)) { Group("Your phone", phoneTools, open) } }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(1200); Entrance.played = true }
}

/** The lead: what this phone's cameras can do, and the way into Camera Lab. */
@Composable
private fun CameraHero(specs: com.phonefuturist.labs.camera.CameraSpecs, onLab: () -> Unit, onScore: () -> Unit) {
    val back = specs.cameras.filter { it.facing == "Back" }
    val main = back.firstOrNull()
    val bestVideo = main?.videoModes?.firstOrNull()
    val slow = main?.slowMotion?.firstOrNull()
    val context = LocalContext.current
    val score = remember { com.phonefuturist.labs.fingerprint.LabStore.camera(context)?.let { com.phonefuturist.labs.shared.CameraScoring.score(it.measured) } }
    GlassHero(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable(onClick = onLab)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MonoCaps("Camera Lab", Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (score == null) Text("How good is this camera, really?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        else Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("%,d".format(score.overall), style = Mono.copy(fontSize = 44.sp))
            Text("Camera score", Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 6.dp)) {
            listOf(
                (bestVideo?.replace(" · ", "")?.replace(" fps", "") ?: "–") to "Best video",
                "${back.size}" to (if (back.size == 1) "Back camera" else "Back cameras"),
                (slow?.substringAfter("· ")?.replace(" fps", " fps")?.trim() ?: "None") to "Slow motion",
            ).forEachIndexed { i, (v, l) ->
                if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline))
                Column(Modifier.weight(1f).padding(start = if (i > 0) 14.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(v, style = Mono.copy(fontSize = 20.sp), maxLines = 1)
                    Text(I18n.t(l), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        PillButton(if (score == null) "Get your camera score" else "See your camera score", Modifier.fillMaxWidth(), onClick = onScore)
    }
}

/** Last PF Bench result, compact, with a way to run it again. */
@Composable
private fun BenchStrip(last: com.phonefuturist.labs.bench.BenchRun?, onRun: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onRun).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MonoCaps("PF Bench")
            Text(
                if (last == null) "Not run yet" else "%,d · %,d".format(last.singleCore, last.multiCore),
                style = Mono.copy(fontSize = 18.sp),
            )
            if (last != null) Text("Single-core · multi-core", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(if (last == null) "Run" else "Run again", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Group(title: String, items: List<Tool>, open: (Screen) -> Unit) {
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title, Modifier.padding(start = 4.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
            items.forEachIndexed { i, t ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 66.dp), color = MaterialTheme.colorScheme.outline)
                ToolRow(t) { t.screen?.let(open) }
            }
        }
    }
}

@Composable
fun ToolRow(t: Tool, onClick: () -> Unit) {
    val shown = t.screen != null && t.screen == LocalOpenPage.current
    Row(
        Modifier.fillMaxWidth().background(if (shown) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconTile(t.icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(t.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(t.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        proFeature(t.screen)?.let { Pro.tag(it) }?.let { Tag(it) }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
    }
}

@Composable
fun LabsScreen(open: (Screen) -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { PageHeader("Labs") }
        item { Group("Camera Lab", cameraTools, open) }
        item { Group("Tests", testTools, open) }
        item { Group("Your phone", phoneTools, open) }
    }
}

@Composable
fun ComingScreen(title: String, body: String) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageHeader(title)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}
