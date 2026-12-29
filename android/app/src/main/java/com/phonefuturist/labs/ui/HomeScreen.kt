package com.phonefuturist.labs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.material.icons.rounded.Settings
import com.phonefuturist.labs.i18n.I18n
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.phonefuturist.labs.bench.BenchDb
import com.phonefuturist.labs.device.BatteryMonitor
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.device.LiveReader
import com.phonefuturist.labs.device.LiveReading
import com.phonefuturist.labs.fingerprint.LabStore
import com.phonefuturist.labs.i18n.tr
import com.phonefuturist.labs.passport.Passport
import com.phonefuturist.labs.shared.CameraScoring
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import com.phonefuturist.labs.shared.Reading

data class Tool(val name: String, val sub: String, val screen: Screen? = null)

/** Camera Lab is the flagship: it leads Home, and its tests come first. */
val cameraTools = listOf(
    Tool("Camera score", "Speed and video in one number", Screen.CameraScore),
    Tool("Camera speed", "Start-up, focus, shutter lag, shot to shot", Screen.CameraSpeed),
    Tool("Video", "Real frame rate, dropped frames, bitrate", Screen.CameraVideo),
    Tool("Sharpness and noise", "Resolution from the PF chart", Screen.CameraSharpness),
    Tool("Camera X-ray", "How much your camera app processes photos", Screen.Camera),
    Tool("Camera specs", "Lenses, video modes, HDR, zoom", Screen.CameraSpecs),
)

val testTools = listOf(
    Tool("PF Volume", "Heavy GPU stress test", Screen.Volume),
    Tool("Throttling test", "How much speed it keeps when hot", Screen.Throttle),
    Tool("Thermal Intelligence", "When it slows and how fast it recovers", Screen.Thermal),
    Tool("Flight Recorder", "Clocks, heat and power through every run", Screen.Flight),
)

val phoneTools = listOf(
    Tool("Device Passport", "A health check you can keep or share", Screen.Passport),
    Tool("Silicon Fingerprint", "Is your phone normal for its model?", Screen.Fingerprint),
    Tool("Device inspector", "Chip, clocks, battery, sensors", Screen.Inspector),
    Tool("Battery and charging", "Watts, charging curve, drain", Screen.Battery),
    Tool("Display Laboratory", "Frame rate, grayscale, colour, uniformity", Screen.DisplayLab),
    Tool("Display tests", "Pixels, banding, motion", Screen.Display),
    Tool("Network", "Speed test, Wi-Fi and signal", Screen.Network),
    Tool("Chip compare", "Every flagship chip", Screen.Chips),
)

val tools = cameraTools + testTools + phoneTools

/** The last number each test gave on this phone. Tests without one offer "Measure" instead. */
@Composable
private fun rememberLastResults(): Map<Screen, String> {
    val context = LocalContext.current
    return remember {
        val camera = LabStore.camera(context)
        val score = camera?.let { CameraScoring.score(it.measured) }
        buildMap {
            score?.let { put(Screen.CameraScore, "%,d".format(it.overall)); put(Screen.CameraSpeed, "%,d".format(it.speed)) }
            camera?.let { put(Screen.CameraVideo, "${oneDecimal(it.measured.fpsX100 / 100.0)} fps") }
            LabStore.sharpness(context)?.let { put(Screen.CameraSharpness, "%,d lp/ph".format(it)) }
            LabStore.volume(context)?.let { put(Screen.Volume, "%,d".format(it.score)) }
            LabStore.throttle(context)?.let { put(Screen.Throttle, "${Math.round(it.stability * 100)}%") }
            Passport.history(context).maxOfOrNull { it.createdAt }?.let { put(Screen.Passport, shortDate(it)) }
            BatteryMonitor.read(context).level?.let { put(Screen.Battery, "$it%") }
        }
    }
}

private fun oneDecimal(v: Double) = String.format(Locale.US, "%.1f", v)
private fun shortDate(at: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at))

/** Screens that show something rather than test it. */
private val lookups = setOf(Screen.CameraSpecs, Screen.Inspector, Screen.Battery, Screen.Chips, Screen.Flight, Screen.Thermal, Screen.Fingerprint)

@Composable
fun HomeScreen(open: (Screen) -> Unit, onRunBench: () -> Unit, openBench: () -> Unit, large: Boolean) {
    val context = LocalContext.current
    val profile = remember { DeviceReader(context).profile() }
    val camera = remember { LabStore.camera(context) }
    val runs by remember { BenchDb.get(context).runs().all() }.collectAsState(initial = emptyList())
    val last = runs.firstOrNull()
    val before = last?.let { l -> runs.drop(1).firstOrNull { it.version == l.version } }
    val results = rememberLastResults()
    LazyColumn(
        Modifier.fillMaxSize().then(if (large) Modifier.widthIn(max = 720.dp) else Modifier),
        contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(rememberSystemInfo().displayName, style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    (profile.chip as? Reading.Available)?.value?.let {
                        androidx.compose.material3.Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = { open(Screen.Settings) }) {
                    Icon(Icons.Rounded.Settings, contentDescription = I18n.t("Settings"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(23.dp))
                }
                IconButton(onClick = { open(Screen.Account) }) {
                    Icon(Icons.Rounded.AccountCircle, contentDescription = I18n.t("Account"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(25.dp))
                }
            }
        }
        item { UpdateBanner() }
        item { Box(Modifier.entrance(0)) { LiveStrip(onOpen = { open(Screen.Inspector) }) } }
        item { SectionTitle("Camera", camera?.let { tr("Measured {0}", shortDate(it.at)) }) }
        item { Box(Modifier.entrance(1)) { CameraPanel(camera, results, open) } }
        item { SectionTitle("Performance", if (before != null) "Against your last run" else null) }
        item {
            Box(Modifier.entrance(2)) {
                RowsPanel(listOf(
                    row { BenchRow("Single-core", last?.singleCore, before?.singleCore, onRunBench, openBench) },
                    row { BenchRow("Multi-core", last?.multiCore, before?.multiCore, onRunBench, openBench) },
                    row { ToolRow(testTools[0], results, open, detail = false) },
                    row { ToolRow(testTools[1], results, open, detail = false) },
                ))
            }
        }
        item { SectionTitle("This phone") }
        item { Box(Modifier.entrance(3)) { RowsPanel(phoneTools.take(4).map { t -> row { ToolRow(t, results, open, detail = false) } }) } }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { delay(1200); Entrance.played = true }
}

private enum class Live(val label: String, val unit: String) { Clock("Processor", "GHz"), Temp("Battery", "°C"), Power("Power", "W"), Memory("Memory", "%") }

/** What the phone is doing this second. Tap a reading to draw its last minute. */
@Composable
private fun LiveStrip(onOpen: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var history by remember { mutableStateOf<List<LiveReading>>(emptyList()) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(lifecycle) {
        val reader = LiveReader(context.applicationContext)
        // Only while Home is on screen, so watching the phone doesn't tire it.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = withContext(Dispatchers.IO) { reader.read() }
                history = (history + now).takeLast(60)
                delay(1000)
            }
        }
    }
    fun value(r: LiveReading, l: Live): Double? = when (l) {
        Live.Clock -> r.ghz; Live.Temp -> r.tempC; Live.Power -> r.watts?.let { kotlin.math.abs(it) }; Live.Memory -> r.memoryPct?.toDouble()
    }
    val now = history.lastOrNull()
    val chosen = Live.entries.firstOrNull { it.name == picked } ?: Live.entries.firstOrNull { l -> now != null && value(now, l) != null } ?: Live.Clock
    Column(Modifier.fillMaxWidth().panelSurface()) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Live.entries.forEachIndexed { i, l ->
                if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 12.dp).background(MaterialTheme.colorScheme.outline))
                val v = now?.let { value(it, l) }
                Column(Modifier.weight(1f).clickable(enabled = v != null) { picked = l.name }.padding(start = 11.dp, top = 12.dp, bottom = 10.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Num(if (v == null) "–" else if (l == Live.Memory) "${v.toInt()}" else oneDecimal(v), Modifier.alignByBaseline(), size = 19)
                        if (v != null) Num(l.unit, Modifier.alignByBaseline().padding(start = 2.dp), size = 11, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(l.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (l == chosen && v != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val points = history.mapNotNull { value(it, chosen)?.toFloat() }
        if (points.size >= 2) {
            val lo = points.min(); val hi = points.max()
            // A steady reading should look steady, not zoomed in until it wobbles.
            val room = maxOf((hi - lo) * 0.15f, hi * 0.04f, 0.1f)
            Sparkline(
                points, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(44.dp)
                    .semantics { contentDescription = I18n.t(chosen.label) },
                min = lo - room, max = hi + room,
            )
        } else Box(Modifier.height(52.dp))
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("{0}, last 60 seconds", I18n.t(chosen.label)), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Inspector", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Camera leads: the score, then what it's made of. */
@Composable
private fun CameraPanel(camera: LabStore.Camera?, results: Map<Screen, String>, open: (Screen) -> Unit) {
    val score = remember(camera) { camera?.let { CameraScoring.score(it.measured) } }
    RowsPanel(listOf(
        row {
            Row(Modifier.fillMaxWidth().clickable { open(Screen.CameraScore) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (score == null) Column(Modifier.weight(1f)) {
                    Text("How good is this camera, really?", style = MaterialTheme.typography.titleMedium)
                    Text("Speed and video in one number, in about a minute.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Num("%,d".format(score.overall), Modifier.alignByBaseline(), size = 40)
                    Text("Camera score", Modifier.alignByBaseline(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                PillButton(if (score == null) "Measure" else "See score", Modifier.height(44.dp)) { open(Screen.CameraScore) }
            }
        },
        row { ReadoutRow("Speed", onClick = { open(Screen.CameraSpeed) }) { if (score != null) Num("%,d".format(score.speed)) else RowAction("Measure") } },
        row {
            ReadoutRow("Video", onClick = { open(Screen.CameraVideo) }) {
                if (camera == null) RowAction("Measure") else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Num(oneDecimal(camera.measured.fpsX100 / 100.0))
                    Text(tr("of {0} fps", camera.measured.targetFps), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
    ) + cameraTools.drop(3).map { t -> row { ToolRow(t, results, open, detail = false) } })
}

@Composable
private fun BenchRow(core: String, score: Int?, before: Int?, onRun: () -> Unit, onOpen: () -> Unit) =
    ReadoutRow("PF Bench", core, onClick = if (score == null) onRun else onOpen) {
        if (score == null) RowAction("Measure") else {
            Num("%,d".format(score))
            if (before != null) ChangeText(score, before, Modifier.width(46.dp))
        }
    }

/** One test: its name, and the last number it gave or a way to get one. */
@Composable
private fun ToolRow(t: Tool, results: Map<Screen, String>, open: (Screen) -> Unit, detail: Boolean) =
    ReadoutRow(t.name, if (detail) t.sub else null, onClick = { t.screen?.let(open) }) {
        val value = results[t.screen]
        if (value != null) Num(value) else RowAction(if (t.screen in lookups) "Open" else "Measure")
    }

@Composable
fun LabsScreen(open: (Screen) -> Unit) {
    val results = rememberLastResults()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageHeader("Tests") }
        listOf("Camera" to cameraTools, "Performance" to testTools, "This phone" to phoneTools).forEachIndexed { i, (title, tools) ->
            item { SectionTitle(title, if (i == 0) "Last result" else null) }
            item { RowsPanel(tools.map { t -> row { ToolRow(t, results, open, detail = true) } }) }
        }
    }
}

@Composable
fun ComingScreen(title: String, body: String) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageHeader(title)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}
