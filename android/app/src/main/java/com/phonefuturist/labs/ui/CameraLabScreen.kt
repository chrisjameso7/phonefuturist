package com.phonefuturist.labs.ui

import com.phonefuturist.labs.pro.Pro
import com.phonefuturist.labs.pro.ProFeature
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.Quality
import androidx.camera.video.Recorder
import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.phonefuturist.labs.camera.CameraSpecs
import com.phonefuturist.labs.camera.ChartPhoto
import com.phonefuturist.labs.camera.CameraTests
import com.phonefuturist.labs.camera.SpeedResult
import com.phonefuturist.labs.camera.VideoResult
import com.phonefuturist.labs.camera.await
import com.phonefuturist.labs.i18n.tr
import com.phonefuturist.labs.shared.SlantedEdge
import com.phonefuturist.labs.ui.theme.LocalPfExtras
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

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
        item { CameraScoreCard { open(Screen.CameraScore) } }
        items(tests) { (title, text, screen) ->
            Panel(Modifier.clickable { open(screen) }, padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    proFeature(screen)?.let { Pro.tag(it) }?.let { Tag(it) }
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
internal fun rememberCameraPermission(onGranted: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) onGranted() }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) onGranted()
        else launcher.launch(Manifest.permission.CAMERA)
    }
}

/** The live camera picture. Never taller than about half the window, so the button under it stays in view. */
@Composable
internal fun PreviewCard(view: PreviewView, ratio: Float = 1f, overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}) {
    val tallest = LocalWindowShape.current.height * 0.55f
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        PreviewFrame(view, Modifier.widthIn(max = tallest * ratio).fillMaxWidth().aspectRatio(ratio), overlay)
    }
}

@Composable
private fun PreviewFrame(view: PreviewView, modifier: Modifier, overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(modifier.clip(RoundedCornerShape(20.dp)).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))) {
        AndroidView(factory = {
            // The same view moves when the phone is folded, so it has to leave its old place first.
            (view.parent as? android.view.ViewGroup)?.removeView(view)
            view.apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
        }, modifier = Modifier.fillMaxSize())
        overlay()
    }
}

/**
 * A camera test: title, live picture, then [content]. On a phone standing half open, the picture fills
 * the top half and everything else sits below the fold, so the phone is its own tripod.
 */
@Composable
internal fun CameraPage(
    title: String, view: PreviewView, preview: Boolean = true,
    list: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {},
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val shape = LocalWindowShape.current
    val above = preview && shape.tabletop
    val fold = shape.fold
    Column(Modifier.fillMaxSize()) {
        if (above && fold != null) {
            val bar = with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(this).toDp() }
            PreviewFrame(view, Modifier.fillMaxWidth().height((fold.start - bar).coerceAtLeast(120.dp)).padding(horizontal = 12.dp, vertical = 8.dp), overlay)
            androidx.compose.foundation.layout.Spacer(Modifier.height(fold.end - fold.start))
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { PageHeader(title) }
            if (preview && !above) item { PreviewCard(view, overlay = overlay) }
            content()
        }
    }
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
                result = CameraTests.speed(context, lifecycle, view) { stage = it }
                Pro.markTried(ProFeature.CameraSpeed)
            }.onFailure { error = tr("The camera test stopped: {0}", it.message ?: it.javaClass.simpleName) }
            stage = null
        }
    }
    val start = rememberCameraPermission(run)

    CameraPage("Camera speed", view) {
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
            runCatching {
                result = CameraTests.video(context, lifecycle, view, quality, fps) { seconds = it }
                Pro.markTried(ProFeature.CameraVideo)
            }.onFailure { error = tr("The video test stopped: {0}", it.message ?: it.javaClass.simpleName) }
            seconds = null
        }
    }

    CameraPage("Video test", view, overlay = {
        seconds?.let { s -> MonoCaps(tr("Recording · {0} s", s), Modifier.align(Alignment.TopStart).padding(14.dp), color = Color(0xFFFF6B6B)) }
    }) {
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

    CameraPage("Sharpness and noise", view, overlay = {
        // Guide: the square should sit inside this frame.
        Box(Modifier.align(Alignment.Center).fillMaxHeight(0.45f).aspectRatio(1f, matchHeightConstraintsFirst = true).border(2.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.dp)))
    }) {
        item {
            PillButton(if (busy) "Measuring…" else if (capture == null) "Allow camera" else "Measure", Modifier.fillMaxWidth(), enabled = !busy) {
                val ic = capture
                if (ic == null) { ask(); return@PillButton }
                busy = true; result = null
                scope.launch {
                    var bmp: android.graphics.Bitmap? = null; var rot = 0
                    CameraTests.shot(ic, context) { img -> rot = img.imageInfo.rotationDegrees; bmp = runCatching { img.toBitmap() }.getOrNull(); img.close() }
                    val b = bmp
                    result = if (b == null) SlantedEdge.Chart.Failed(com.phonefuturist.labs.i18n.I18n.t("The photo couldn't be read. Try again."))
                    else withContext(Dispatchers.Default) { runCatching { ChartPhoto.analyze(b, rot) }.getOrElse { SlantedEdge.Chart.Failed(com.phonefuturist.labs.i18n.I18n.t("The photo was too large to analyse.")) } }
                    b?.recycle()
                    (result as? SlantedEdge.Chart.Ok)?.let { com.phonefuturist.labs.fingerprint.LabStore.saveSharpness(context, it.lpPerPictureHeight); Pro.markTried(ProFeature.CameraSharpness) }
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
