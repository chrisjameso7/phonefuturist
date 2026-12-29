package com.phonefuturist.labs.ui

import com.phonefuturist.labs.pro.Pro
import com.phonefuturist.labs.pro.ProFeature
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLSurfaceView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.phonefuturist.labs.bench.BenchRunner
import com.phonefuturist.labs.bench.PostState
import com.phonefuturist.labs.bench.ResultPoster
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.fingerprint.LabStore
import com.phonefuturist.labs.flight.FlightRecorder
import com.phonefuturist.labs.i18n.tr
import com.phonefuturist.labs.share.ShareScore
import com.phonefuturist.labs.share.ShareSpec
import com.phonefuturist.labs.shared.Reading
import com.phonefuturist.labs.ui.theme.LocalPfExtras
import com.phonefuturist.labs.volume.VolumeRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Stress levels: internal long side (null = the screen's own) and ray-march steps per pixel. */
private data class Level(val name: String, val longSide: Int?, val steps: Int) {
    val spec get() = tr("{0} · {1} steps", if (longSide == null) com.phonefuturist.labs.i18n.I18n.t("Native") else "${longSide}p", steps)
}
private val LEVELS = listOf(Level("Light", 720, 96), Level("Standard", 1080, 128), Level("Heavy", 1440, 256), Level("Extreme", null, 512))
private const val QUICK_SECONDS = 60
private const val STRESS_SECONDS = 1200

/** One run. [level] is null for the scored 60-second benchmark. perSecond = fps × passes. */
private data class VolumeRun(
    val seconds: Int, val level: String?, val passes: Int, val perSecond: List<Float>, val fps: List<Float>,
    val tempStart: Double?, val tempEnd: Double?, val thermalEnd: String?,
) {
    val label get() = if (level == null) "Benchmark · 60 s" else "Stress · $level"
    fun score() = (perSecond.sorted().let { it[it.size / 2] } * 10).toInt()
    fun avgFps() = fps.average().toFloat()
    fun lowFps() = fps.sorted()[(fps.size / 100).coerceAtLeast(0)]
    /** Average fps per window: 10 s windows for stress runs, 5 s for the benchmark. */
    fun windows(): List<Float> = fps.chunked(if (seconds > 120) 10 else 5).filter { it.isNotEmpty() }.map { it.average().toFloat() }
    /** Worst 10-second stretch as a share of the best one. */
    fun stability(): Float {
        val w = perSecond.chunked(10).filter { it.size == 10 }.map { it.average().toFloat() }
        return if (w.size < 2) 1f else w.min() / w.max()
    }
    /** Seconds in when the run first fell below 90% of its best stretch, or null. */
    fun throttledAt(): Int? {
        val w = windows(); if (w.size < 3) return null
        val peak = w.max()
        val size = if (seconds > 120) 10 else 5
        return w.indexOfFirst { it < 0.9f * peak }.takeIf { it >= 0 }?.let { it * size }
    }
}

private fun heroFile(context: android.content.Context) = File(context.filesDir, "volume/last.jpg")

private fun fmt1(v: Float) = String.format(Locale.US, "%.1f", v)
private fun clock(s: Int) = "%02d:%02d".format(s / 60, s % 60)

@Composable
fun VolumeScreen() {
    val context = LocalContext.current
    var stress by rememberSaveable { mutableStateOf(false) }
    var levelIndex by rememberSaveable { mutableIntStateOf(1) }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<VolumeRun?>(null) }
    androidx.activity.compose.BackHandler(enabled = result != null) { result = null }
    var resultAt by remember { mutableStateOf(0L) }
    var hero by remember { mutableStateOf<Bitmap?>(null) }
    var post by remember { mutableStateOf<PostState>(PostState.Idle) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (hero == null) hero = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(heroFile(context).path) }.getOrNull() }
    }

    if (running) {
        DisposableEffect(Unit) {
            val flight = FlightRecorder.start(context, "PF Volume")
            onDispose { flight.stop() }
        }
        VolumeRunner(
            seconds = if (stress) STRESS_SECONDS else QUICK_SECONDS,
            level = if (stress) LEVELS[levelIndex] else null,
            onFrame = { bmp ->
                hero = bmp
                scope.launch(Dispatchers.IO) { runCatching { heroFile(context).apply { parentFile?.mkdirs() }.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) } } }
            },
            onDone = {
                result = it; resultAt = System.currentTimeMillis()
                LabStore.saveVolume(context, LabStore.Volume(it.score(), it.stability().toDouble(), it.seconds, resultAt))
                post = PostState.Idle; running = false
                if (it.level != null) Pro.markTried(ProFeature.VolumeStress)
                if (it.level == null && com.phonefuturist.labs.settings.AppSettings.autoPost) {
                    val r = it; val at = resultAt
                    post = PostState.Posting
                    scope.launch {
                        val outcome = ResultPoster(context).postTest(
                            "volume", "pf-volume-2", at,
                            listOf("score" to r.score(), "stability" to Math.round(r.stability() * 100)),
                            complete = true, charging = BenchRunner(context).charging(),
                        )
                        post = PostState.Done(outcome)
                    }
                }
            },
            onCancel = { running = false },
        )
        return
    }

    // PF Volume has the whole window for its scene, so its page keeps to a readable column itself.
    val side = ((LocalWindowShape.current.width - 640.dp) / 2).coerceAtLeast(20.dp)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = side, end = side, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { PageHeader("PF Volume") }
        val r = result
        if (r != null) {
            item { VolumeResultHero(r, hero) }
            item { VolumeChart(r) }
            item {
                Panel(padding = PaddingValues(horizontal = 20.dp, vertical = 4.dp), spacing = 0.dp) {
                    InfoRow("Battery temperature", "${r.tempStart?.let { "%.1f".format(Locale.US, it) } ?: "?"} → ${r.tempEnd?.let { "%.1f".format(Locale.US, it) } ?: "?"} °C", divider = false)
                    if (r.level == null) InfoRow("PF Volume score", "%,d".format(r.score()))
                    InfoRow("Thermal status at the end", r.thermalEnd ?: "Not reported")
                }
            }
            // Only the 60-second benchmark goes on the board; stress runs measure something else.
            if (r.level == null) item {
                val charging = remember(r) { BenchRunner(context).charging() }
                PostResultCard(if (charging) "Charger plugged in. This run won't count." else null, post) {
                    post = PostState.Posting
                    scope.launch {
                        val outcome = ResultPoster(context).postTest(
                            "volume", "pf-volume-2", resultAt,
                            listOf("score" to r.score(), "stability" to Math.round(r.stability() * 100)),
                            complete = true, charging = charging,
                        )
                        post = PostState.Done(outcome)
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Run again", primary = false, modifier = Modifier.fillMaxWidth()) { result = null }
                    ShareButton { info ->
                        ShareSpec(
                            test = "PF Volume", device = info.displayName, chip = info.chip, system = "${info.modelId} · ${info.summary()}",
                            hero = if (r.level == null) ShareScore("PF Volume score", r.score()) else ShareScore("Average fps × 10", Math.round(r.avgFps() * 10)),
                            scores = listOf(
                                ShareScore("Stability %", Math.round(r.stability() * 100)),
                                ShareScore("1% low fps × 10", Math.round(r.lowFps() * 10)),
                            ),
                            footnote = r.label,
                            info = info,
                            run = listOf("Test" to r.label),
                        )
                    }
                }
            }
            return@LazyColumn
        }
        item { VolumeHero(hero, Modifier.fillMaxWidth().aspectRatio(1.32f)) { MonoCaps("Morph · shadows · reflections · particles", color = Color(0xFFC4CED5)) } }
        item { Segmented(listOf("Quick · 60 s", "Stress · 20 min"), if (stress) 1 else 0, { stress = it == 1 }) }
        if (stress) LEVELS.forEachIndexed { i, l ->
            item { OptionRow(l.name, l.spec, selected = i == levelIndex, onClick = { levelIndex = i }) }
        } else item {
            OptionRow("Benchmark", tr("{0} · calibrated", "720p"), selected = true, onClick = {})
        }
        if (stress && Pro.locked) item { ProNote(ProFeature.VolumeStress, "The 20-minute stress test is part of Pro.") }
        item {
            val warnings = remember { BenchRunner(context).warnings() }
            if (warnings.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                warnings.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        }
        item {
            PillButton(if (stress) "Start stress test" else "Start benchmark", Modifier.fillMaxWidth().padding(top = 4.dp)) { if (stress && !Pro.canUse(ProFeature.VolumeStress)) Pro.show() else running = true }
        }
    }
}

/** The fractal image (last frame captured) with a dark fade at the bottom for overlaid text. */
@Composable
private fun VolumeHero(image: Bitmap?, modifier: Modifier, overlay: @Composable () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF070708)),
    ) {
        if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0xB3070708)).padding(18.dp)) { overlay() }
    }
}

@Composable
private fun VolumeResultHero(r: VolumeRun, image: Bitmap?) {
    val info = rememberSystemInfo()
    val x = LocalPfExtras.current
    val stab = Math.round(r.stability() * 100)
    Panel(padding = PaddingValues(0.dp), spacing = 0.dp) {
        VolumeHero(image, Modifier.fillMaxWidth().aspectRatio(1.6f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                androidx.compose.material3.Text(
                    info.name, Modifier.weight(1f), maxLines = 1, color = Color.White,
                    style = MaterialTheme.typography.headlineLarge.merge(TextStyle(shadow = Shadow(Color(0xAA000000), blurRadius = 12f))),
                )
                MonoCaps(r.label, color = Color(0xFFC4CED5))
            }
        }
        StatStrip(
            listOf(
                Stat(fmt1(r.avgFps()), "Avg FPS"),
                Stat(fmt1(r.lowFps()), "1% low"),
                Stat("$stab%", "Stability", if (stab >= 85) x.good else if (stab >= 65) x.warn else x.bad),
            ),
        )
    }
}

@Composable
private fun VolumeChart(r: VolumeRun) {
    val w = r.windows()
    if (w.size < 2) return
    val long = r.seconds > 120
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (long) tr("FPS over {0} minutes", r.seconds / 60) else tr("FPS over {0} seconds", r.seconds), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(tr("Peak {0}", fmt1(w.max())), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Sparkline(w, Modifier.fillMaxWidth().height(130.dp).padding(vertical = 8.dp), dashedAt = w.max(), min = 0f, max = w.max() * 1.15f)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Row {
            val end = if (long) tr("{0} min", r.seconds / 60) else tr("{0} s", r.seconds)
            Text(if (long) "0 min" else "0 s", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            val t = r.throttledAt()
            Text(
                when {
                    t == null -> "Held its speed"
                    long -> tr("Throttled from minute {0}", t / 60)
                    else -> tr("Throttled from {0} s", t)
                },
                Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Text(end, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun VolumeRunner(seconds: Int, level: Level?, onFrame: (Bitmap) -> Unit, onDone: (VolumeRun) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val reader = remember { DeviceReader(context) }
    val frames = remember { AtomicInteger(0) }
    val renderer = remember { VolumeRenderer(level?.steps ?: VolumeRenderer.BENCHMARK_STEPS) { frames.incrementAndGet() } }
    var fpsNow by remember { mutableFloatStateOf(0f) }
    var elapsed by remember { mutableIntStateOf(0) }
    var calibrating by remember { mutableStateOf(true) }
    var glView by remember { mutableStateOf<GLSurfaceView?>(null) }
    var cpuGhz by remember { mutableStateOf<Float?>(null) }
    var tempNow by remember { mutableStateOf<Double?>(null) }
    val perSecond = remember { mutableListOf<Float>() }
    val fpsList = remember { mutableStateListOf<Float>() }
    var tempStart by remember { mutableStateOf<Double?>(null) }
    fun finish() = onDone(VolumeRun(seconds, level?.name, renderer.passes, perSecond.toList(), fpsList.toList(), tempStart,
        (reader.battery().temperatureC as? Reading.Available)?.value, (reader.thermalStatus() as? Reading.Available)?.value))

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false; glView?.onPause() }
    }

    LaunchedEffect(Unit) {
        tempStart = (reader.battery().temperatureC as? Reading.Available)?.value
        tempNow = tempStart
        delay(1500)
        if (level == null) {
            // Benchmark: double the passes per frame until the phone runs below 45 fps, so fast GPUs aren't capped by the display.
            while (true) {
                frames.set(0); delay(1500)
                val fps = frames.get() / 1.5f
                fpsNow = fps
                if (fps > 45f && renderer.passes < 64) renderer.passes *= 2 else break
            }
        }
        calibrating = false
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
            if (elapsed == 5) renderer.capture = onFrame
            cpuGhz = reader.currentMhz().filterNotNull().maxOrNull()?.let { it / 1000f }
            if (elapsed % 5 == 0) tempNow = (reader.battery().temperatureC as? Reading.Available)?.value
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
                    val screenLong = maxOf(m.widthPixels, m.heightPixels)
                    var long = level?.let { it.longSide ?: screenLong } ?: VolumeRenderer.INTERNAL_LONG_SIDE
                    var short = (long * minOf(m.widthPixels, m.heightPixels) / screenLong.toFloat()).toInt()
                    // Open foldables and tablets are squarer, which would mean more pixels to draw than a phone. The
                    // benchmark keeps the pixel count of a 20:9 phone, so a foldable scores the same open or shut.
                    if (level == null && screenLong < 1.6f * minOf(m.widthPixels, m.heightPixels)) {
                        val scale = kotlin.math.sqrt(long * (long * 9 / 20f) / (long.toFloat() * short))
                        long = (long * scale).toInt(); short = (short * scale).toInt()
                    }
                    if (m.widthPixels < m.heightPixels) holder.setFixedSize(short, long) else holder.setFixedSize(long, short)
                    glView = this
                }
            },
        )
        val label = if (level == null) "Benchmark · 60 s" else "Stress · ${level.name}"
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(20.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MonoCaps(label, color = Color(0xFF8FC4FF), size = 13)
                androidx.compose.material3.Text(
                    if (calibrating) I18n_t("Calibrating…") else "${clock(elapsed)} / ${clock(seconds)}",
                    color = Color.White, style = Mono.copy(fontSize = 24.sp),
                )
            }
            // Stopping early keeps the result if at least 10 seconds were measured.
            CircleButton(Icons.Rounded.Stop, I18n_t("Stop"), onClick = { if (perSecond.size >= 10) finish() else onCancel() },
                size = 64.dp, iconSize = 22.dp, filled = Color(0x990E1316))
        }
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).widthIn(max = 560.dp).fillMaxWidth()
                .clip(RoundedCornerShape(28.dp)).background(Color(0xD90E1316))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(28.dp))
                .padding(horizontal = 22.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val list = fpsList.toList()
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("Now", color = Color(0xFF8C9AA4), style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.Bottom) {
                        androidx.compose.material3.Text(fmt1(fpsNow), color = Color.White, style = Mono.copy(fontSize = 48.sp, lineHeight = 52.sp))
                        Spacer(Modifier.width(8.dp))
                        androidx.compose.material3.Text("FPS", Modifier.padding(bottom = 8.dp), color = Color(0xFF8C9AA4), style = Mono.copy(fontSize = 15.sp))
                    }
                }
                if (list.size >= 3) {
                    val stable = run {
                        val w = list.chunked(10).filter { it.size == 10 }.map { it.average().toFloat() }
                        if (w.size < 2) null else Math.round(w.min() / w.max() * 100)
                    }
                    val x = LocalPfExtras.current
                    listOf(
                        Triple("Peak", fmt1(list.max()), Color.White),
                        Triple("1% low", fmt1(list.sorted()[(list.size / 100)]), Color.White),
                        Triple("Stable", stable?.let { "$it%" } ?: "–", stable?.let { if (it >= 85) x.good else if (it >= 65) x.warn else x.bad } ?: Color.White),
                    ).forEach { (l, v, c) ->
                        Column(Modifier.padding(start = 14.dp, bottom = 6.dp), horizontalAlignment = Alignment.End) {
                            Text(l, color = Color(0xFF8C9AA4), style = MaterialTheme.typography.bodySmall)
                            androidx.compose.material3.Text(v, color = c, style = Mono.copy(fontSize = 18.sp))
                        }
                    }
                }
            }
            Sparkline(list.takeLast(240), Modifier.fillMaxWidth().height(56.dp), color = Color(0xFF4FB3FF), min = 0f, max = (list.maxOrNull() ?: 1f) * 1.15f)
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Row {
                Text(
                    tr("Battery {0} → {1} °C", tempStart?.let { "%.1f".format(Locale.US, it) } ?: "?", tempNow?.let { "%.1f".format(Locale.US, it) } ?: "?"),
                    Modifier.weight(1f), color = Color(0xFFB4BEC6), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                )
                Text(
                    listOfNotNull(cpuGhz?.let { tr("CPU {0} GHz", fmt1(it)) }, if (level == null) tr("{0}× passes", renderer.passes) else null).joinToString(" · "),
                    color = Color(0xFFB4BEC6), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                )
            }
        }
    }
}

private fun I18n_t(s: String) = com.phonefuturist.labs.i18n.I18n.t(s)
