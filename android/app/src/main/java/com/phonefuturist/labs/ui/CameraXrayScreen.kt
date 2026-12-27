package com.phonefuturist.labs.ui

import com.phonefuturist.labs.pro.Pro
import com.phonefuturist.labs.pro.ProFeature
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.camera2.CaptureRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.Color
import com.phonefuturist.labs.i18n.tr
import com.phonefuturist.labs.ui.theme.LocalPfExtras
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.phonefuturist.labs.camera.XrayAnalysis
import com.phonefuturist.labs.camera.XrayResult
import com.phonefuturist.labs.shared.Reading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class XrayStep { Intro, Clean, Stock, Analysing, Result, Failed }

@Composable
fun CameraXrayScreen() {
    val context = LocalContext.current
    var step by remember { mutableStateOf(XrayStep.Intro) }
    var clean by remember { mutableStateOf<Bitmap?>(null) }
    var stock by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<XrayResult?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var zoom by remember { mutableStateOf(1f) }
    val stockFile = remember { File(context.cacheDir, "xray").apply { mkdirs() }.resolve("stock.jpg") }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) step = XrayStep.Clean else message = "PF Labs needs the camera to take the clean reference shot."
    }
    val stockCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) step = XrayStep.Analysing else message = "No photo came back from your camera app. Try again."
    }

    LaunchedEffect(step) {
        if (step == XrayStep.Analysing) {
            val c = clean
            val outcome = withContext(Dispatchers.Default) {
                runCatching {
                    val s = XrayAnalysis.loadUpright(stockFile) ?: error("Couldn't read the camera app's photo")
                    s to XrayAnalysis.analyse(c!!, s)
                }
            }
            outcome.onSuccess { (s, r) -> stock = s; result = r; step = XrayStep.Result; Pro.markTried(ProFeature.CameraXray) }
                .onFailure { message = it.message; step = XrayStep.Failed }
        }
    }

    val shell: @Composable (String?, @Composable () -> Unit) -> Unit = { stepLabel, content ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { PageHeader("Camera X-ray", step = stepLabel) }
            message?.let { item { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) } }
            item { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { content() } }
        }
    }

    when (step) {
        XrayStep.Clean -> shell("Step 1 of 3") {
            CleanCapture(
                onCaptured = { bmp, z -> clean = bmp; zoom = z; message = null; step = XrayStep.Stock },
                fail = { message = it; step = XrayStep.Intro },
            )
        }
        XrayStep.Intro, XrayStep.Failed -> shell(null) {
            Panel(spacing = 0.dp) {
                listOf(
                    "Clean shot" to "PF Labs shoots with processing off.",
                    "Camera app" to "Your camera app takes the same shot.",
                    "Compare" to "What the camera app added or removed.",
                ).forEachIndexed { i, (t, d) ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Text("0${i + 1}", style = Mono.copy(fontSize = 15.sp), color = MaterialTheme.colorScheme.secondary)
                        Column(Modifier.weight(1f)) {
                            Text(t, style = MaterialTheme.typography.titleMedium)
                            Text(d, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Text("Rest the phone on something solid, facing a detailed, well-lit scene.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PillButton("Start", Modifier.fillMaxWidth()) {
                message = null
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) step = XrayStep.Clean
                else permission.launch(Manifest.permission.CAMERA)
            }
        }
        XrayStep.Stock -> shell("Step 2 of 3") {
            clean?.let { c ->
                Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(24.dp)).border(2.dp, LocalPfExtras.current.good, RoundedCornerShape(24.dp))) {
                    Image(c.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    MonoCaps("Clean shot saved", Modifier.align(Alignment.BottomStart).padding(14.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xB30E1316)).padding(horizontal = 8.dp, vertical = 4.dp), color = LocalPfExtras.current.good)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Same shot, camera app", style = MaterialTheme.typography.titleLarge)
                Text(tr("Keep the phone where it is. Set the camera app to {0} and take the photo.", zoomLabel(zoom)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PillButton("Open camera app", Modifier.fillMaxWidth()) {
                val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", stockFile)
                stockCamera.launch(uri)
            }
            PillButton("Retake clean shot", Modifier.fillMaxWidth(), primary = false) { step = XrayStep.Clean }
        }
        XrayStep.Analysing -> shell("Step 3 of 3") {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Text("Comparing the two photos…", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        XrayStep.Result -> shell(null) {
            val r = result!!
            val info = rememberSystemInfo()
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            r.overall < 20 -> "Close to natural"
                            r.overall < 45 -> "Moderately processed"
                            r.overall < 70 -> "Heavily processed"
                            else -> "Very heavily processed"
                        },
                        Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                    )
                    androidx.compose.material3.Text("${r.overall}", style = Mono.copy(fontSize = 30.sp))
                }
                GradientGauge(r.overall)
                Row {
                    Text("Natural", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Heavily processed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(tr("{0} · {1} · camera app vs clean shot", info.name, zoomLabel(zoom)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val a = clean; val b = stock
            if (a != null && b != null) {
                val (ca, cb) = remember(a, b) { XrayAnalysis.centreCrops(a, b) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("Clean shot" to ca, "Camera app" to cb).forEach { (label, bmp) ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Image(bmp.asImageBitmap(), contentDescription = label, contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp)))
                            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 4.dp)) {
                r.categories.forEach { c ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(c.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        Meter(c.score / 100f)
                    }
                }
            }
            Text(tr("Beta. Clean {0} · camera app {1}.", r.cleanSize, r.stockSize), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PillButton("Test again", Modifier.fillMaxWidth(), primary = false) { result = null; step = XrayStep.Intro }
        }
    }
}

/** PF Labs' own camera: back main camera with noise reduction, edge enhancement and scene processing switched off. */
@androidx.annotation.OptIn(markerClass = [ExperimentalCamera2Interop::class])
@Composable
private fun CleanCapture(onCaptured: (Bitmap, Float) -> Unit, fail: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var busy by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    var zoom by remember { mutableStateOf(1f) }
    var range by remember { mutableStateOf(1f..1f) }
    val capture = remember {
        val builder = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
        Camera2Interop.Extender(builder).apply {
            setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_OFF)
            setCaptureRequestOption(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
            setCaptureRequestOption(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_DISABLED)
            setCaptureRequestOption(CaptureRequest.HOT_PIXEL_MODE, CaptureRequest.HOT_PIXEL_MODE_OFF)
        }
        builder.build()
    }
    val previewView = remember { PreviewView(context) }
    DisposableEffect(Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                provider.unbindAll()
                val cam = provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                camera = cam
                cam.cameraInfo.zoomState.value?.let { range = it.minZoomRatio..it.maxZoomRatio }
            }.onFailure { fail("Couldn't open the camera: ${it.message}") }
        }, ContextCompat.getMainExecutor(context))
        onDispose { runCatching { future.get().unbindAll() } }
    }

    // Steadiness from the gyroscope, light from the light sensor; shown as checks, not enforced.
    var spin by remember { mutableStateOf<Float?>(null) }
    var lux by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(Unit) {
        val sm = context.getSystemService(android.hardware.SensorManager::class.java)
        val listener = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                when (e.sensor.type) {
                    android.hardware.Sensor.TYPE_GYROSCOPE -> {
                        val deg = Math.toDegrees(kotlin.math.sqrt((e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]).toDouble())).toFloat()
                        spin = (spin ?: deg) * 0.8f + deg * 0.2f
                    }
                    android.hardware.Sensor.TYPE_LIGHT -> lux = e.values[0]
                }
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
        }
        sm?.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE)?.let { sm.registerListener(listener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
        sm?.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT)?.let { sm.registerListener(listener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
        onDispose { sm?.unregisterListener(listener) }
    }
    val steady = spin?.let { it < 1.0f }
    val bright = lux?.let { it >= 150f }
    val ready = steady != false && bright != false
    val good = LocalPfExtras.current.good

    Panel(padding = PaddingValues(14.dp), spacing = 10.dp) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(18.dp))
                .border(2.dp, if (ready) good else MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp)),
        ) { AndroidView(factory = { previewView.apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }, modifier = Modifier.fillMaxSize()) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (ready) "Ready" else "Hold still", Modifier.weight(1f), color = if (ready) good else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            MonoCaps("NR off · Edge off", size = 11)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Clean shot", style = MaterialTheme.typography.titleLarge)
        Text("Processing off. Hold still, then take the shot.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Panel(padding = PaddingValues(horizontal = 18.dp, vertical = 8.dp), spacing = 0.dp) {
        CheckRow("Phone steady", spin?.let { String.format(java.util.Locale.US, "%.1f°/s", it) }, steady == true)
        CheckRow("Enough light", lux?.let { "${it.toInt()} lux" }, bright == true)
        CheckRow("Lens", zoomLabel(zoom), true)
    }
    // Zoom steps the phone allows apps to use. On many phones these switch to the ultra-wide or telephoto lens.
    val steps = listOf(range.start, 1f, 2f, 3f, 5f, 10f).filter { it >= range.start && it <= range.endInclusive }.distinct()
    if (steps.size > 1) Segmented(steps.map { zoomLabel(it) }, steps.indexOf(zoom).coerceAtLeast(0), { i -> zoom = steps[i]; camera?.cameraControl?.setZoomRatio(steps[i]) })
    PillButton(if (busy) "Capturing…" else "Take clean shot", Modifier.fillMaxWidth(), enabled = !busy) {
        busy = true
        capture.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val bmp = runCatching { XrayAnalysis.rotate(image.toBitmap(), image.imageInfo.rotationDegrees.toFloat()) }.getOrNull()
                image.close()
                busy = false
                if (bmp != null) onCaptured(bmp, zoom) else fail("Couldn't read the clean shot.")
            }
            override fun onError(exception: ImageCaptureException) { busy = false; fail("The clean shot failed: ${exception.message}") }
        })
    }
}

private fun zoomLabel(z: Float): String =
    if (z == z.toInt().toFloat()) "${z.toInt()}×" else String.format(java.util.Locale.US, "%.1f×", z)
