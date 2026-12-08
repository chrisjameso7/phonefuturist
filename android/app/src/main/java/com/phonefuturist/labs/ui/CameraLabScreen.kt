package com.phonefuturist.labs.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Range
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.phonefuturist.labs.camera.CameraSpecs
import com.phonefuturist.labs.camera.ChartPhoto
import com.phonefuturist.labs.camera.SpeedResult
import com.phonefuturist.labs.camera.VideoAnalysis
import com.phonefuturist.labs.camera.VideoResult
import com.phonefuturist.labs.camera.await
import com.phonefuturist.labs.camera.median
import com.phonefuturist.labs.i18n.tr
import com.phonefuturist.labs.shared.SlantedEdge
import com.phonefuturist.labs.ui.theme.LocalPfExtras
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

private fun f0(v: Double) = String.format(Locale.US, "%.0f", v)
private fun f1(v: Double) = String.format(Locale.US, "%.1f", v)

// ---------------------------------------------------------------- hub

@Composable
fun CameraLabScreen(open: (Screen) -> Unit) {
    val tests = listOf(
        Triple("Camera specs", "Lenses, video modes, HDR, slow motion, zoom", Screen.CameraSpecs),
        Triple("Speed", "Start-up, focus, shutter lag, shot to shot", Screen.CameraSpeed),
        Triple("Video", "Real frame rate, dropped frames, bitrate", Screen.CameraVideo),
        Triple("Sharpness and noise", "MTF50 resolution from the PF chart", Screen.CameraSharpness),
        Triple("Camera X-ray", "How much your camera app processes photos", Screen.Camera),
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageHeader("Camera Lab") }
        item { Text("Measured with the camera as apps use it. Your camera app can process photos differently; Camera X-ray shows how.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        items(tests) { (title, text, screen) ->
            Panel(Modifier.clickable { open(screen) }, padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- specs

@Composable
fun CameraSpecsScreen() {
    val context = LocalContext.current
    val specs = remember { CameraSpecs.read(context) }
    val lenses = remember { com.phonefuturist.labs.device.DeviceReader(context).profile().cameras }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PageHeader("Camera specs") }
        item {
            Panel(padding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), spacing = 0.dp) {
                SectionLabel("Lenses", Modifier.padding(top = 12.dp, bottom = 4.dp))
                lenses.forEachIndexed { i, c ->
                    val mp = (c.megapixels as? com.phonefuturist.labs.shared.Reading.Available)?.value?.let { if (it >= 10) "${Math.round(it)} MP" else "${f1(it)} MP" }
                    InfoRow(c.role, listOfNotNull(mp, c.equivalentMm?.let { "$it mm" }, c.apertures.firstOrNull()?.let { "f/${f1(it.toDouble())}" }, if (c.ois) "OIS" else null).joinToString(" · "), divider = i > 0)
                }
            }
        }
        if (specs.cameras.isEmpty()) item { Text("Android didn't share any camera details.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(specs.cameras) { cam ->
            Panel(padding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), spacing = 0.dp) {
                SectionLabel(tr("{0} camera {1}", cam.facing, cam.id), Modifier.padding(top = 12.dp, bottom = 4.dp))
                InfoRow("Video", cam.videoModes.joinToString("\n").ifEmpty { "Not listed" }, divider = false)
                if (cam.slowMotion.isNotEmpty()) InfoRow("Slow motion", cam.slowMotion.joinToString("\n"))
                InfoRow("HDR video", cam.hdrVideo.joinToString(", ").ifEmpty { "None listed" })
                InfoRow("Stabilisation", cam.stabilisation.joinToString("\n").ifEmpty { "None listed" })
                cam.zoom?.let { InfoRow("Zoom", it) }
                InfoRow("Ultra HDR photos", if (cam.ultraHdrPhoto) "Yes" else "No")
                InfoRow("RAW photos", if (cam.raw) "Yes" else "No")
                InfoRow("Manual controls", if (cam.manualControls) "Yes" else "No")
                InfoRow("Closest focus", cam.closestFocusCm?.let { "$it cm" } ?: "Fixed focus")
                InfoRow("Flash", if (cam.flash) "Yes" else "No")
                InfoRow("Camera2 support", cam.hardwareLevel)
            }
        }
        item { Text("What Android lets apps use. The phone's own camera app may offer more.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
    }
}

// ---------------------------------------------------------------- shared camera plumbing

@Composable
private fun rememberCameraPermission(onGranted: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) onGranted() }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) onGranted()
        else launcher.launch(Manifest.permission.CAMERA)
    }
}

@Composable
private fun PreviewCard(view: PreviewView, ratio: Float = 3f / 4f, overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}) {
    Box(Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(20.dp)).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))) {
        AndroidView(factory = { view.apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }, modifier = Modifier.fillMaxSize())
        overlay()
    }
}

private suspend fun awaitStreaming(view: PreviewView, timeoutMs: Long = 8000): Boolean {
    val until = SystemClock.elapsedRealtime() + timeoutMs
    while (SystemClock.elapsedRealtime() < until) {
        if (view.previewStreamState.value == PreviewView.StreamState.STREAMING) return true
        delay(5)
    }
    return false
}

/** Takes one photo; returns (tap → exposure start or null, tap → image ready) in ms, or -1 if it failed or took over 15 s. */
private suspend fun timedShot(capture: ImageCapture, context: android.content.Context, keep: ((ImageProxy) -> Unit)? = null): Pair<Double?, Double> =
    kotlinx.coroutines.withTimeoutOrNull(15_000) { shot(capture, context, keep) } ?: (null to -1.0)

private suspend fun shot(capture: ImageCapture, context: android.content.Context, keep: ((ImageProxy) -> Unit)?): Pair<Double?, Double> =
    suspendCancellableCoroutine { c ->
        val t0 = SystemClock.elapsedRealtimeNanos()
        var started: Double? = null
        capture.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureStarted() { started = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6 }
            override fun onCaptureSuccess(image: ImageProxy) {
                val done = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
                if (keep != null) keep(image) else image.close()
                if (c.isActive) c.resume(started to done)
            }
            override fun onError(exception: ImageCaptureException) { if (c.isActive) c.resume(null to -1.0) }
        })
    }

// ---------------------------------------------------------------- speed

@Composable
fun CameraSpeedScreen() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val view = remember { PreviewView(context) }
    var stage by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<SpeedResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) { onDispose { runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() } } }

    val run: () -> Unit = {
        scope.launch {
            error = null; result = null
            runCatching {
                val provider = ProcessCameraProvider.getInstance(context).await()
                fun bind(mode: Int): ImageCapture {
                    val capture = ImageCapture.Builder().setCaptureMode(mode).build()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                    return capture
                }
                // 1. Start-up: three cold opens, median.
                stage = "Opening the camera"
                val starts = mutableListOf<Double>()
                var fast: ImageCapture? = null
                repeat(3) {
                    provider.unbindAll(); delay(600)
                    val t0 = SystemClock.elapsedRealtimeNanos()
                    fast = bind(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    if (awaitStreaming(view)) starts += (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
                }
                val capture = fast!!
                delay(800)
                // 2. Focus: centre tap-to-focus, five times.
                stage = "Focusing"
                val cam = provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA)
                val point = SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(0.5f, 0.5f)
                val focus = mutableListOf<Double>(); var focusOk = 0
                repeat(5) {
                    cam.cameraControl.cancelFocusAndMetering().await(); delay(400)
                    val t0 = SystemClock.elapsedRealtimeNanos()
                    val r = runCatching { cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF).disableAutoCancel().build()).await() }.getOrNull()
                    val ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
                    if (r?.isFocusSuccessful == true) { focusOk++; focus += ms }
                }
                cam.cameraControl.cancelFocusAndMetering()
                // 3. Shutter lag, fastest mode, five photos with pauses.
                stage = "Shutter lag"
                val lag = mutableListOf<Double>(); val total = mutableListOf<Double>()
                repeat(5) {
                    delay(700)
                    val (started, done) = timedShot(capture, context)
                    if (done > 0) { total += done; started?.let { lag += it } }
                }
                // 4. Back to back: five photos, each taken as soon as the last is ready.
                stage = "Shot to shot"
                delay(700)
                val t0 = SystemClock.elapsedRealtimeNanos(); var shots = 0
                repeat(5) { if (timedShot(capture, context).second > 0) shots++ }
                val burst = if (shots == 5) (SystemClock.elapsedRealtimeNanos() - t0) / 1e6 / 5 else null
                // 5. Quality mode.
                stage = "Quality mode"
                val quality = bind(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                awaitStreaming(view); delay(1000)
                val q = mutableListOf<Double>()
                repeat(3) { delay(700); timedShot(quality, context).second.takeIf { it > 0 }?.let { q += it } }
                result = SpeedResult(median(starts), median(focus), focusOk, 5, median(lag), median(total), burst, median(q))
            }.onFailure { error = tr("The camera test stopped: {0}", it.message ?: it.javaClass.simpleName) }
            stage = null
        }
    }
    val start = rememberCameraPermission(run)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PageHeader("Camera speed") }
        item { PreviewCard(view) }
        item {
            PillButton(stage?.let { tr("{0}…", com.phonefuturist.labs.i18n.I18n.t(it)) } ?: if (result == null) "Run speed test" else "Run again", Modifier.fillMaxWidth(), enabled = stage == null) { start() }
        }
        item { Text("Point at something with detail, a metre or two away, in good light. Hold still.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        result?.let { r ->
            item {
                Panel(padding = PaddingValues(0.dp), spacing = 0.dp) {
                    StatStrip(listOf(
                        Stat(r.startMs?.let { f0(it) } ?: "–", "ms to start"),
                        Stat(r.focusMs?.let { f0(it) } ?: "–", "ms to focus"),
                        Stat((r.shutterLagMs ?: r.captureMs)?.let { f0(it) } ?: "–", if (r.shutterLagMs != null) "ms shutter lag" else "ms to photo"),
                    ), valueSize = 26)
                }
            }
            item {
                Panel(padding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), spacing = 0.dp) {
                    InfoRow("Camera start-up", r.startMs?.let { "${f0(it)} ms" } ?: "Not measured", divider = false)
                    InfoRow("Focus", r.focusMs?.let { tr("{0} ms · {1} of {2} locked", f0(it), r.focusSucceeded, r.focusTries) } ?: tr("{0} of {1} locked", r.focusSucceeded, r.focusTries))
                    InfoRow("Shutter lag", r.shutterLagMs?.let { "${f0(it)} ms" } ?: "Not reported by this phone")
                    InfoRow("Tap to photo, fast mode", r.captureMs?.let { "${f0(it)} ms" } ?: "–")
                    InfoRow("Shot to shot", r.shotToShotMs?.let { tr("{0} ms · {1} photos a second", f0(it), f1(1000 / it)) } ?: "–")
                    InfoRow("Tap to photo, quality mode", r.qualityCaptureMs?.let { "${f0(it)} ms" } ?: "–")
                }
            }
        }
    }
}

// ---------------------------------------------------------------- video

@Composable
fun CameraVideoScreen() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val view = remember { PreviewView(context) }
    var qualities by remember { mutableStateOf<List<Quality>>(emptyList()) }
    var fpsOptions by remember { mutableStateOf(listOf(30)) }
    var pickQ by remember { mutableStateOf(0) }
    var pickF by remember { mutableStateOf(0) }
    var seconds by remember { mutableStateOf<Int?>(null) }
    var result by remember { mutableStateOf<VideoResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var bound by remember { mutableStateOf(false) }

    DisposableEffect(Unit) { onDispose { runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() } } }

    val prepare: () -> Unit = {
        scope.launch {
            runCatching {
                val provider = ProcessCameraProvider.getInstance(context).await()
                provider.unbindAll()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                val cam = provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                val caps = Recorder.getVideoCapabilities(cam.cameraInfo)
                qualities = caps.getSupportedQualities(androidx.camera.core.DynamicRange.SDR)
                    .filter { it == Quality.UHD || it == Quality.FHD || it == Quality.HD }
                val ranges = cam.cameraInfo.supportedFrameRateRanges
                fpsOptions = listOfNotNull(30, if (ranges.any { it.upper >= 60 && it.lower >= 60 }) 60 else null)
                bound = true
            }.onFailure { error = tr("Couldn't open the camera: {0}", it.message ?: "") }
        }
    }
    val ask = rememberCameraPermission(prepare)
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) prepare()
    }

    val record: () -> Unit = {
        scope.launch {
            error = null; result = null
            val quality = qualities.getOrNull(pickQ) ?: Quality.FHD
            val fps = fpsOptions.getOrElse(pickF) { 30 }
            val file = File(context.cacheDir, "pf-video-test.mp4").apply { delete() }
            runCatching {
                val provider = ProcessCameraProvider.getInstance(context).await()
                val recorder = Recorder.Builder().setQualitySelector(QualitySelector.from(quality)).build()
                val video = VideoCapture.Builder(recorder).setTargetFrameRate(Range(fps, fps)).build()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                provider.unbindAll()
                provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, video)
                awaitStreaming(view); delay(800)
                val finished = kotlinx.coroutines.CompletableDeferred<VideoRecordEvent.Finalize>()
                val rec = video.output.prepareRecording(context, FileOutputOptions.Builder(file).build())
                    .start(ContextCompat.getMainExecutor(context)) { e -> if (e is VideoRecordEvent.Finalize) finished.complete(e) }
                for (s in 10 downTo 1) { seconds = s; delay(1000) }
                rec.stop()
                val fin = finished.await()
                seconds = null
                if (fin.hasError() && fin.error != VideoRecordEvent.Finalize.ERROR_NONE) error("recording error ${fin.error}")
                result = withContext(Dispatchers.IO) { VideoAnalysis.analyze(file, fps) } ?: error("the video couldn't be read")
            }.onFailure { error = tr("The video test stopped: {0}", it.message ?: it.javaClass.simpleName) }
            seconds = null
            file.delete()
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PageHeader("Video test") }
        item {
            PreviewCard(view) {
                seconds?.let { s ->
                    MonoCaps(tr("Recording · {0} s", s), Modifier.align(Alignment.TopStart).padding(14.dp), color = Color(0xFFFF6B6B))
                }
            }
        }
        item { Text("Records 10 seconds without sound, checks the file, then deletes it. Hold still or pan slowly.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        if (qualities.isNotEmpty()) item {
            Segmented(qualities.map { when (it) { Quality.UHD -> "4K"; Quality.FHD -> "1080p"; else -> "720p" } }, pickQ, { pickQ = it }, height = 52.dp)
        }
        if (fpsOptions.size > 1) item { Segmented(fpsOptions.map { "$it fps" }, pickF, { pickF = it }, height = 52.dp) }
        item {
            PillButton(seconds?.let { tr("Recording… {0}", it) } ?: if (!bound) "Allow camera" else if (result == null) "Record 10 seconds" else "Record again",
                Modifier.fillMaxWidth(), enabled = seconds == null) { if (!bound) ask() else record() }
        }
        error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        result?.let { r ->
            item {
                val x = LocalPfExtras.current
                Panel(padding = PaddingValues(0.dp), spacing = 0.dp) {
                    StatStrip(listOf(
                        Stat(f1(r.fps), "fps recorded", if (r.fps >= r.targetFps * 0.97) x.good else x.warn),
                        Stat("${r.dropped}", "dropped", if (r.dropped == 0) x.good else if (r.dropped <= r.targetFps / 10) x.warn else x.bad),
                        Stat(f0(r.mbps), "Mbps"),
                    ), valueSize = 26)
                }
            }
            item {
                Panel(padding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), spacing = 0.dp) {
                    InfoRow("Resolution", "${r.width} × ${r.height}", divider = false)
                    InfoRow("Codec", r.codec + if (r.hdr) " · HDR" else "")
                    InfoRow("Frames", tr("{0} in {1} s", r.frames, f1(r.seconds)))
                    InfoRow("Target", "${r.targetFps} fps")
                    InfoRow("Slowest 1% of frames", tr("{0} ms (ideal {1} ms)", f1(r.p99FrameMs), f1(1000.0 / r.targetFps)))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- sharpness

@Composable
fun CameraSharpnessScreen() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val view = remember { PreviewView(context) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<SlantedEdge.Chart?>(null) }

    DisposableEffect(Unit) { onDispose { runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() } } }
    val bind: () -> Unit = {
        scope.launch {
            runCatching {
                val provider = ProcessCameraProvider.getInstance(context).await()
                val ic = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                provider.unbindAll()
                provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, ic)
                capture = ic
            }.onFailure { result = SlantedEdge.Chart.Failed(tr("Couldn't open the camera: {0}", it.message ?: "")) }
        }
    }
    val ask = rememberCameraPermission(bind)
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) bind()
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PageHeader("Sharpness and noise") }
        item {
            PreviewCard(view) {
                // Guide: the square should sit inside this frame.
                Box(Modifier.align(Alignment.Center).fillMaxWidth(0.45f).aspectRatio(1f).border(2.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.dp)))
            }
        }
        item {
            PillButton(if (busy) "Measuring…" else if (capture == null) "Allow camera" else "Measure", Modifier.fillMaxWidth(), enabled = !busy) {
                val ic = capture
                if (ic == null) { ask(); return@PillButton }
                busy = true; result = null
                scope.launch {
                    var bmp: android.graphics.Bitmap? = null; var rot = 0
                    timedShot(ic, context) { img -> rot = img.imageInfo.rotationDegrees; bmp = runCatching { img.toBitmap() }.getOrNull(); img.close() }
                    val b = bmp
                    result = if (b == null) SlantedEdge.Chart.Failed(com.phonefuturist.labs.i18n.I18n.t("The photo couldn't be read. Try again."))
                    else withContext(Dispatchers.Default) { runCatching { ChartPhoto.analyze(b, rot) }.getOrElse { SlantedEdge.Chart.Failed(com.phonefuturist.labs.i18n.I18n.t("The photo was too large to analyse.")) } }
                    b?.recycle()
                    busy = false
                }
            }
        }
        item {
            Panel(spacing = 6.dp) {
                Text("How to measure", style = MaterialTheme.typography.titleMedium)
                Text("1. Open phonefuturist.com/labs/chart on a laptop at full brightness, or print it.", style = MaterialTheme.typography.bodyMedium)
                Text("2. Fit the black square inside the white frame, phone level and square on.", style = MaterialTheme.typography.bodyMedium)
                Text("3. Hold still in good, even light and tap Measure.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        when (val r = result) {
            is SlantedEdge.Chart.Failed -> item { Text(r.reason, color = MaterialTheme.colorScheme.error) }
            is SlantedEdge.Chart.Ok -> {
                val e = r.edge
                item {
                    val x = LocalPfExtras.current
                    Panel(padding = PaddingValues(0.dp), spacing = 0.dp) {
                        StatStrip(listOf(
                            Stat("${r.lpPerPictureHeight}", "lp/ph MTF50"),
                            Stat("${f0(e.overshootPct)}%", "halo", if (e.overshootPct < 5) x.good else if (e.overshootPct < 15) x.warn else x.bad),
                            Stat("${f1(e.noisePct)}%", "noise", if (e.noisePct < 1.5) x.good else if (e.noisePct < 3) x.warn else x.bad),
                        ), valueSize = 26)
                    }
                }
                item {
                    Panel {
                        Row { Text("Contrast kept by detail", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium) }
                        Sparkline(e.curve.map { it.second.toFloat() }, Modifier.fillMaxWidth().height(110.dp), dashedAt = 0.5f, min = 0f, max = maxOf(1.1f, e.mtfPeak.toFloat() * 1.05f))
                        Row {
                            Text("Coarse", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            Text("Finest the sensor resolves", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item {
                    Panel(padding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), spacing = 0.dp) {
                        InfoRow("MTF50", tr("{0} line pairs per picture height", r.lpPerPictureHeight), divider = false)
                        InfoRow("Sharpening", when { e.mtfPeak > 1.1 || e.overshootPct > 15 -> "Strong"; e.mtfPeak > 1.02 || e.overshootPct > 5 -> "Moderate"; else -> "Light or none" })
                        InfoRow("Bright halo / dark halo", "${f0(e.overshootPct)}% / ${f0(e.undershootPct)}%")
                        InfoRow("Detail at the pixel limit", tr("{0}% contrast", f0(e.mtfNyquist * 100)))
                        InfoRow("Noise on white", "${f1(e.noisePct)}%")
                        InfoRow("Photo", tr("{0} px short side · edge at {1}°", r.shortSide, f1(e.angleDeg)))
                    }
                }
                item { Text("Compare phones with the same chart, distance and light. Laptop screens limit the finest detail; a print measures higher.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            }
            null -> {}
        }
    }
}
