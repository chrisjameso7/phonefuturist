package com.phonefuturist.labs.ui

import com.phonefuturist.labs.pro.Pro
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.phonefuturist.labs.bench.BenchRunner
import com.phonefuturist.labs.bench.PostState
import com.phonefuturist.labs.bench.ResultPoster
import com.phonefuturist.labs.camera.CameraSpecs
import com.phonefuturist.labs.camera.CameraTests
import com.phonefuturist.labs.fingerprint.LabStore
import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.i18n.tr
import com.phonefuturist.labs.settings.AppSettings
import com.phonefuturist.labs.share.ShareScore
import com.phonefuturist.labs.share.ShareSpec
import com.phonefuturist.labs.shared.CameraScoring
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

private fun ms(v: Int) = "%,d ms".format(v)
private fun oneDecimal(v: Double) = String.format(Locale.US, "%.1f", v)

private fun videoMode(m: CameraScoring.Measured) =
    listOf(if (m.height == 2160) "4K" else "${m.height}p", "${m.targetFps} fps").joinToString(" · ")

/** Top of the Camera Lab: the score, or the way to get one. */
@Composable
fun CameraScoreCard(onOpen: () -> Unit) {
    val context = LocalContext.current
    val scores = remember { LabStore.camera(context)?.let { CameraScoring.score(it.measured) } }
    GlassHero(Modifier.fillMaxWidth()) {
        MonoCaps("Camera score")
        if (scores != null) {
            Text("%,d".format(scores.overall), style = Mono.copy(fontSize = 48.sp))
            Text(tr("Speed {0} · Video {1}", "%,d".format(scores.speed), "%,d".format(scores.video)), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else Text("Speed and video in one number, in about a minute.", style = MaterialTheme.typography.titleMedium)
        PillButton(if (scores == null) "Get your camera score" else "See your camera score", Modifier.fillMaxWidth(), onClick = onOpen)
    }
}

@Composable
fun CameraScoreScreen(open: (Screen) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val window = LocalView.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val view = remember { PreviewView(context) }
    var stage by remember { mutableStateOf<String?>(null) }
    var seconds by remember { mutableStateOf<Int?>(null) }
    var result by remember { mutableStateOf(LabStore.camera(context)) }
    var problem by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showPreview by remember { mutableStateOf(result == null) }
    var post by remember {
        mutableStateOf<PostState>(result?.let { ResultPoster.saved(context, "camera:${it.at}") }?.let { PostState.Done(it) } ?: PostState.Idle)
    }

    DisposableEffect(Unit) {
        onDispose {
            window.keepScreenOn = false
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
        }
    }

    suspend fun send(r: LabStore.Camera) {
        post = PostState.Posting
        post = PostState.Done(
            ResultPoster(context).postTest("camera", CameraScoring.VERSION, r.at, CameraScoring.fields(r.measured), complete = true, charging = BenchRunner(context).charging()),
        )
    }

    val run: () -> Unit = {
        scope.launch {
            error = null; problem = null; result = null; post = PostState.Idle; showPreview = true
            stage = "Opening the camera"
            window.keepScreenOn = true
            list.scrollToItem(0)
            try {
                val main = CameraSpecs.read(context).cameras.firstOrNull { it.facing == "Back" }
                val r = CameraTests.score(context, lifecycle, view, fixedFocus = main != null && main.closestFocusCm == null, onStage = { stage = it }, onSecond = { seconds = it })
                val saved = LabStore.Camera(r.measured, r.ev, r.codec, System.currentTimeMillis())
                result = saved; problem = r.problem; showPreview = false
                ProcessCameraProvider.getInstance(context).get().unbindAll()
                if (r.problem == null) {
                    LabStore.saveCamera(context, saved); LabStore.addCameraHistory(context, saved)
                    if (AppSettings.autoPost) launch { send(saved) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = tr("The camera test stopped: {0}", e.message ?: e.javaClass.simpleName)
            } finally {
                stage = null; seconds = null; window.keepScreenOn = false
            }
        }
    }
    val start = rememberCameraPermission(run)
    val running = stage != null

    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { PageHeader("Camera score") }
        if (showPreview) {
            item {
                PreviewCard(view) {
                    seconds?.let { MonoCaps(tr("Recording · {0} s", it), Modifier.align(Alignment.TopStart).padding(14.dp), color = Color(0xFFFF6B6B)) }
                }
            }
            item {
                PillButton(stage?.let { tr("{0}…", I18n.t(it)) } ?: "Start", Modifier.fillMaxWidth(), enabled = !running) { start() }
            }
            item {
                Text(
                    if (running) "Hold still and stay on this screen." else "Point at something with detail, a metre or two away, in good light. Hold still for about a minute.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
            error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        }
        result?.let { r -> cameraResult(r, problem, post, context, open, onPost = { scope.launch { send(r) } }, onAgain = start) }
        if (result == null && !running) item {
            Text(
                "The score covers speed and video only. It doesn't say which phone takes better photos.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.cameraResult(
    r: LabStore.Camera, problem: String?, post: PostState, context: android.content.Context,
    open: (Screen) -> Unit, onPost: () -> Unit, onAgain: () -> Unit,
) {
    val m = r.measured
    val s = CameraScoring.score(m)
    item {
        val info = rememberSystemInfo()
        Panel(padding = PaddingValues(0.dp), spacing = 0.dp) {
            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 20.dp)) {
                MonoCaps(info.name)
                Text("%,d".format(s.overall), style = Mono.copy(fontSize = 64.sp))
            }
            StatStrip(listOf(Stat("%,d".format(s.speed), "Speed"), Stat("%,d".format(s.video), "Video")), valueSize = 26)
        }
    }
    problem?.let { item { Text(I18n.t(it) + " " + I18n.t("This run doesn't count."), color = MaterialTheme.colorScheme.error) } }
    if (Pro.locked) item { ProTeaser("See what makes up your score: start-up, focus, shutter lag, frame rate and dropped frames.") }
    else {
        item {
            Panel(padding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), spacing = 0.dp) {
                SectionLabel("Speed", Modifier.padding(top = 12.dp, bottom = 4.dp))
                InfoRow("Camera start-up", ms(m.startMs), divider = false)
                InfoRow("Focus", m.focusMs?.let { ms(it) } ?: if (problem == null) "Fixed focus" else "Not measured")
                InfoRow("Tap to photo, fast mode", ms(m.photoMs))
                InfoRow("Shot to shot", ms(m.burstMs))
                InfoRow("Tap to photo, quality mode", ms(m.qualityMs))
            }
        }
        item {
            Panel(padding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), spacing = 0.dp) {
                SectionLabel("Video", Modifier.padding(top = 12.dp, bottom = 4.dp))
                InfoRow("Best mode recorded", videoMode(m), divider = false)
                InfoRow("Real frame rate", "${oneDecimal(m.fpsX100 / 100.0)} fps")
                InfoRow("Slowest 1% of frames", tr("{0} ms (ideal {1} ms)", oneDecimal(m.p99X100 / 100.0), oneDecimal(1000.0 / m.targetFps)))
                InfoRow("Codec", r.codec)
            }
        }
        item { CameraHistory() }
    }
    item {
        val sharpness = remember { LabStore.sharpness(context) }
        Panel(Modifier.clickable { open(Screen.CameraSharpness) }, padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (sharpness == null) I18n.t("Sharpness") else tr("Sharpness: {0} line pairs", "%,d".format(sharpness)), style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (sharpness == null) "Not part of the score. Measure it with the PF chart." else "Not part of the score. From your last PF chart test.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (problem == null) item {
        val charging = remember(r) { BenchRunner(context).charging() }
        PostResultCard(if (charging) "Charger plugged in. This run won't count." else null, post, onPost)
    }
    item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Run again", primary = false, modifier = Modifier.fillMaxWidth()) { onAgain() }
            if (problem == null) ShareButton { info ->
                ShareSpec(
                    test = "PF Camera", device = info.displayName, chip = info.chip, system = "${info.modelId} · ${info.summary()}",
                    hero = ShareScore("Camera score", s.overall),
                    headline = listOf(ShareScore("Speed", s.speed), ShareScore("Video", s.video)),
                    scores = if (Pro.locked) emptyList() else listOfNotNull(
                        ShareScore("Camera start-up, ms", m.startMs), m.focusMs?.let { ShareScore("Focus, ms", it) }, ShareScore("Tap to photo, ms", m.photoMs),
                        ShareScore("Shot to shot, ms", m.burstMs), ShareScore("Quality photo, ms", m.qualityMs),
                    ),
                    footnote = CameraScoring.VERSION, timestamp = r.at, info = info,
                    run = listOf("Video" to videoMode(m), "Codec" to r.codec),
                )
            }
        }
    }
    item {
        Text(
            "The score covers speed and video only. It doesn't say which phone takes better photos.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Camera scores over time, and what changed since the run before. */
@Composable
private fun CameraHistory() {
    val context = LocalContext.current
    val runs = remember { LabStore.cameraHistory(context) }
    if (runs.size >= 2) HistoryChart(
        listOf("Overall" to runs.map { it.overall }, "Speed" to runs.map { it.speed }, "Video" to runs.map { it.video }),
    )
}
