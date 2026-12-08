package com.phonefuturist.labs.ui

import kotlinx.coroutines.launch

import com.phonefuturist.labs.share.ShareScore
import com.phonefuturist.labs.share.ShareSpec

import android.opengl.GLSurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.shared.Reading
import com.phonefuturist.labs.volume.VolumeRenderer
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

private data class VolumeMode(val label: String, val seconds: Int)
private val MODES = listOf(VolumeMode("Benchmark · 1 min", 60), VolumeMode("Stress · 10 min", 600), VolumeMode("Stress · 20 min", 1200))

/** Per-second throughput: frames per second × passes per frame. */
private data class VolumeRun(val seconds: Int, val passes: Int, val perSecond: List<Float>, val fps: List<Float>, val tempStart: Double?, val tempEnd: Double?, val thermalEnd: String?)

private fun VolumeRun.score() = (perSecond.sorted().let { it[it.size / 2] } * 10).toInt()
/** Worst 10-second stretch as a share of the best one. */
private fun VolumeRun.stability(): Float {
    val windows = perSecond.chunked(10).filter { it.size == 10 }.map { it.average().toFloat() }
    if (windows.size < 2) return 1f
    return windows.min() / windows.max()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VolumeScreen() {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<VolumeRun?>(null) }
    var resultAt by remember { mutableStateOf(0L) }
    var post by remember { mutableStateOf<com.phonefuturist.labs.bench.PostState>(com.phonefuturist.labs.bench.PostState.Idle) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val context = LocalContext.current

    if (running) {
        // Flight Recorder runs for the whole PF Volume session.
        androidx.compose.runtime.DisposableEffect(Unit) {
            val flight = com.phonefuturist.labs.flight.FlightRecorder.start(context, "PF Volume")
            onDispose { flight.stop() }
        }
        VolumeRunner(MODES[mode].seconds, onDone = { result = it; resultAt = System.currentTimeMillis(); com.phonefuturist.labs.fingerprint.LabStore.saveVolume(context, com.phonefuturist.labs.fingerprint.LabStore.Volume(it.score(), it.stability().toDouble(), it.seconds, resultAt)); post = com.phonefuturist.labs.bench.PostState.Idle; running = false }, onCancel = { running = false })
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("PF Volume", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text("A ray-marched 3D fractal that pushes the GPU as hard as it can go. Same work on every phone, so scores compare.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        result?.let { r ->
            // Only the 1-minute benchmark goes on the board; stress runs measure something else.
            if (r.seconds == 60) item {
                val charging = remember(r) { com.phonefuturist.labs.bench.BenchRunner(context).charging() }
                PostResultCard(
                    if (charging) "The charger is plugged in. Runs on a charger don't count on the leaderboard." else null, post,
                ) {
                    post = com.phonefuturist.labs.bench.PostState.Posting
                    scope.launch {
                        val outcome = com.phonefuturist.labs.bench.ResultPoster(context).postTest(
                            "volume", "pf-volume-1", resultAt,
                            listOf("score" to r.score(), "stability" to Math.round(r.stability() * 100)),
                            complete = true, charging = charging,
                        )
                        post = com.phonefuturist.labs.bench.PostState.Done(outcome)
                    }
                }
            }
            item {
                ShareButton { info ->
                    ShareSpec(
                        test = "PF Volume", device = info.displayName, chip = info.chip, system = "${info.modelId} · ${info.summary()}",
                        hero = ShareScore("PF Volume score", r.score()),
                        scores = listOf(
                            ShareScore("Stability %", Math.round(r.stability() * 100)),
                            ShareScore("Median fps", Math.round(r.fps.sorted()[r.fps.size / 2])),
                        ),
                        footnote = "${r.seconds / 60} min",
                    )
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionLabel("PF Volume score")
                        Text("%,d".format(r.score()), style = Mono.copy(fontSize = 40.sp))
                        Text("Passes per frame: ${r.passes} · ${String.format(Locale.US, "%.1f", r.fps.sorted()[r.fps.size / 2])} fps median",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        ReadingRow("Stability (worst 10 s vs best)", Reading.Available(r.stability()), { String.format(Locale.US, "%.0f%%", it * 100) }, divider = false)
                        ReadingRow("1% low fps", Reading.Available(r.fps.sorted()[(r.fps.size / 100).coerceAtLeast(0)]), { String.format(Locale.US, "%.1f", it) })
                        ReadingRow("Battery temperature", Reading.Available("${r.tempStart?.let { "%.0f".format(it) } ?: "?"} → ${r.tempEnd?.let { "%.0f".format(it) } ?: "?"} °C"))
                        ReadingRow("Thermal status at the end", Reading.Available(r.thermalEnd ?: "Not reported"))
                    }
                }
            }
            if (r.perSecond.size >= 2) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel("Throughput over time")
                        val max = r.perSecond.max()
                        LineChart(listOf(Series("", r.perSecond.map { it / max * 100 }, MaterialTheme.colorScheme.primary)), yMin = 0f, yMax = 100f,
                            yLabel = { "${it.toInt()}%" }, describe = "GPU throughput over the run as a share of its best")
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    remember { com.phonefuturist.labs.bench.BenchRunner(context).warnings() }.forEach {
                        Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        MODES.forEachIndexed { i, m ->
                            SegmentedButton(selected = mode == i, onClick = { mode = i }, shape = SegmentedButtonDefaults.itemShape(i, MODES.size)) {
                                Text(m.label.substringAfter("· "), maxLines = 1)
                            }
                        }
                    }
                    Text(
                        if (mode == 0) "One minute for a score you can compare." else "A long run shows how much GPU speed your phone keeps once it's hot. It will get warm.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = { running = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text(if (result == null) "Start ${MODES[mode].label.lowercase()}" else "Run again", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun VolumeRunner(seconds: Int, onDone: (VolumeRun) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val reader = remember { DeviceReader(context) }
    val frames = remember { AtomicInteger(0) }
    val renderer = remember { VolumeRenderer { frames.incrementAndGet() } }
    var fpsNow by remember { mutableFloatStateOf(0f) }
    var elapsed by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf("Calibrating") }
    var glView by remember { mutableStateOf<GLSurfaceView?>(null) }
    val perSecond = remember { mutableListOf<Float>() }
    val fpsList = remember { mutableListOf<Float>() }
    var tempStart by remember { mutableStateOf<Double?>(null) }
    fun finish() = onDone(VolumeRun(seconds, renderer.passes, perSecond.toList(), fpsList.toList(), tempStart,
        (reader.battery().temperatureC as? Reading.Available)?.value, (reader.thermalStatus() as? Reading.Available)?.value))

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false; glView?.onPause() }
    }

    LaunchedEffect(Unit) {
        tempStart = (reader.battery().temperatureC as? Reading.Available)?.value
        // Calibrate: double the passes per frame until the phone runs below 45 fps, so fast GPUs aren't capped by the display.
        delay(1500)
        while (true) {
            frames.set(0); delay(1500)
            val fps = frames.get() / 1.5f
            fpsNow = fps
            if (fps > 45f && renderer.passes < 64) renderer.passes *= 2 else break
        }
        phase = "Running"
        var last = System.nanoTime()
        frames.set(0)
        while (perSecond.size < seconds) {
            delay(1000)
            val now = System.nanoTime()
            val fps = frames.getAndSet(0) / ((now - last) / 1e9f)
            last = now
            fpsNow = fps
            fpsList += fps
            perSecond += fps * renderer.passes
            elapsed = perSecond.size
        }
        finish()
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(3)
                    setRenderer(renderer)
                    val m = ctx.resources.displayMetrics
                    val long = VolumeRenderer.INTERNAL_LONG_SIDE
                    val short = (long * minOf(m.widthPixels, m.heightPixels) / maxOf(m.widthPixels, m.heightPixels).toFloat()).toInt()
                    if (m.widthPixels < m.heightPixels) holder.setFixedSize(short, long) else holder.setFixedSize(long, short)
                    glView = this
                }
            },
        )
        Column(
            Modifier.align(Alignment.TopStart).padding(16.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xCC0E1316)).padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(if (phase == "Running") "${elapsed / 60}:${"%02d".format(elapsed % 60)} / ${seconds / 60}:${"%02d".format(seconds % 60)}" else "Calibrating…", color = Color(0xFFC4CED5), fontSize = 13.sp)
            Text(String.format(Locale.US, "%.1f fps", fpsNow), color = Color.White, style = Mono.copy(fontSize = 28.sp))
            Text("Passes per frame: ${renderer.passes}", color = Color(0xFF8C9AA4), fontSize = 12.sp)
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(32.dp)) {
            // Stopping early keeps the result if at least 10 seconds were measured.
            OutlinedButton(onClick = { if (perSecond.size >= 10) finish() else onCancel() }) {
                Text("Stop", color = Color.White)
            }
        }
    }
}
