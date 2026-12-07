package com.phonefuturist.labs.ui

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
import androidx.compose.material3.Text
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
            outcome.onSuccess { (s, r) -> stock = s; result = r; step = XrayStep.Result }
                .onFailure { message = it.message; step = XrayStep.Failed }
        }
    }

    if (step == XrayStep.Clean) {
        CleanCapture(
            onCaptured = { bmp, z -> clean = bmp; zoom = z; message = null; step = XrayStep.Stock },
            fail = { message = it; step = XrayStep.Intro },
        )
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Camera X-ray", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text("Beta · How much your camera app changes a photo: sharpening, noise reduction, tone mapping and colour. Photos stay on your phone.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        message?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        when (step) {
            XrayStep.Intro, XrayStep.Failed -> item {
                Card(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(
                            "1. Rest your phone on a table or against something solid, pointed at a detailed, well-lit scene: text, fabric, leaves or brickwork.",
                            "2. PF Labs takes a clean shot with as much processing switched off as your phone allows.",
                            "3. Choose a zoom: 1× tests the main camera; 0.5× and 2× or more test the ultra-wide and telephoto when your phone lets apps use them.",
                            "4. Your normal camera app opens. Take the same shot without moving the phone, at the same zoom.",
                            "5. PF Labs compares the two.",
                        ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        Button(
                            onClick = {
                                message = null
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) step = XrayStep.Clean
                                else permission.launch(Manifest.permission.CAMERA)
                            },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) { Text("Start", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            XrayStep.Stock -> item {
                Card(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Clean shot taken.", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Now your camera app opens. Keep the phone where it is, set it to ${zoomLabel(zoom)} and take the same photo.", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = {
                            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", stockFile)
                            stockCamera.launch(uri)
                        }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Open camera app") }
                        OutlinedButton(onClick = { step = XrayStep.Clean }, modifier = Modifier.fillMaxWidth()) { Text("Retake clean shot") }
                    }
                }
            }
            XrayStep.Analysing -> item {
                Card(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.height(24.dp)); Text("Comparing the two photos…")
                    }
                }
            }
            XrayStep.Result -> {
                val r = result!!
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionLabel("Processing · estimate")
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("${r.overall}", style = Mono.copy(fontSize = 40.sp))
                                Text(
                                    when {
                                        r.overall < 20 -> "Close to natural"
                                        r.overall < 45 -> "Moderately processed"
                                        r.overall < 70 -> "Heavily processed"
                                        else -> "Very heavily processed"
                                    },
                                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                )
                            }
                            LinearProgressIndicator(progress = { r.overall / 100f }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
                        }
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column {
                            r.categories.forEachIndexed { i, c ->
                                ReadingRow(c.name, Reading.Available(c.score), { "$it / 100" }, divider = i > 0)
                                Text(c.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            ReadingRow("Invented detail", Reading.Available("Needs the PF test chart (coming)"))
                        }
                    }
                }
                val a = clean; val b = stock
                if (a != null && b != null) item {
                    val (ca, cb) = remember(a, b) { XrayAnalysis.centreCrops(a, b) }
                    Card(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionLabel("Centre close-up")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Clean" to ca, "Camera app" to cb).forEach { (label, bmp) ->
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Image(bmp.asImageBitmap(), contentDescription = "$label close-up", contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)))
                                        Text(label, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    Text("Beta. Scores compare whole-image statistics of the two photos, so moving the phone, a different zoom or a changing scene skews them. Some phones never fully switch processing off, and makers can treat the clean shot differently too. Clean ${r.cleanSize} · camera app ${r.stockSize}.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item { Button(onClick = { result = null; step = XrayStep.Intro }, modifier = Modifier.fillMaxWidth()) { Text("Test again") } }
            }
            XrayStep.Clean -> Unit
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

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .then(Modifier), horizontalAlignment = Alignment.CenterHorizontally) {
            Card(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Clean shot", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Rest the phone so it can't move, point it at a detailed scene, pick a zoom, then tap.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // Zoom steps the phone allows apps to use. On many phones these switch to the ultra-wide or telephoto lens.
                    val steps = listOf(range.start, 1f, 2f, 3f, 5f, 10f).filter { it >= range.start && it <= range.endInclusive }.distinct()
                    if (steps.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        steps.forEach { z ->
                            androidx.compose.material3.FilterChip(
                                selected = zoom == z,
                                onClick = { zoom = z; camera?.cameraControl?.setZoomRatio(z) },
                                label = { Text(zoomLabel(z)) },
                            )
                        }
                    } else Text("This phone only lets apps use the main camera at 1×.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), onClick = {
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
                    }) { Text(if (busy) "Capturing…" else "Take clean shot") }
                }
            }
        }
    }
}

private fun zoomLabel(z: Float): String =
    if (z == z.toInt().toFloat()) "${z.toInt()}×" else String.format(java.util.Locale.US, "%.1f×", z)
