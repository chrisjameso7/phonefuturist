package com.phonefuturist.labs.camera

import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Range
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.phonefuturist.labs.shared.CameraScoring
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/** The camera measurements, shared by the Speed and Video tests and the camera score. Call on the main thread. */
object CameraTests {
    private suspend fun awaitStreaming(view: PreviewView, timeoutMs: Long = 8000): Boolean {
        val until = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < until) {
            if (view.previewStreamState.value == PreviewView.StreamState.STREAMING) return true
            delay(5)
        }
        return false
    }

    /** Takes one photo; returns (tap → exposure start or null, tap → image ready) in ms, or -1 if it failed or took over 15 s. */
    suspend fun shot(capture: ImageCapture, context: Context, keep: ((ImageProxy) -> Unit)? = null): Pair<Double?, Double> =
        withTimeoutOrNull(15_000) {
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
        } ?: (null to -1.0)

    /** How many times each part is repeated; the camera score uses more than the quick test. */
    class Repeats(val starts: Int, val focus: Int, val photos: Int, val burst: Int, val quality: Int) {
        companion object {
            val Quick = Repeats(3, 5, 5, 5, 3)
            val Score = Repeats(5, 7, 7, 10, 5)
        }
    }

    /** Reads scene brightness from the exposure the camera chose for its preview. */
    @androidx.annotation.OptIn(markerClass = [ExperimentalCamera2Interop::class])
    private fun watchLight(builder: Preview.Builder, onEv: (Double) -> Unit) {
        Camera2Interop.Extender(builder).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                val time = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return
                val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return
                if (time <= 0 || iso <= 0) return
                val boost = result.get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST) ?: 100
                onEv(CameraScoring.ev100(result.get(CaptureResult.LENS_APERTURE)?.takeIf { it > 0f } ?: 1.8f, time, iso * boost / 100))
            }
        })
    }

    suspend fun speed(
        context: Context, lifecycle: LifecycleOwner, view: PreviewView,
        repeats: Repeats = Repeats.Quick, onEv: (Double) -> Unit = {}, onStage: (String) -> Unit,
    ): SpeedResult {
        val provider = ProcessCameraProvider.getInstance(context).await()
        fun bind(mode: Int): ImageCapture {
            val capture = ImageCapture.Builder().setCaptureMode(mode).build()
            val builder = Preview.Builder().also { b -> watchLight(b, onEv) }
            val preview = builder.build().also { it.setSurfaceProvider(view.surfaceProvider) }
            provider.unbindAll()
            provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
            return capture
        }
        // 1. Start-up: cold opens, median.
        onStage("Opening the camera")
        val starts = mutableListOf<Double>()
        var fast: ImageCapture? = null
        repeat(repeats.starts) {
            provider.unbindAll(); delay(600)
            val t0 = SystemClock.elapsedRealtimeNanos()
            fast = bind(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            if (awaitStreaming(view)) starts += (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
        }
        val capture = fast!!
        delay(800)
        // 2. Focus: centre tap-to-focus.
        onStage("Focusing")
        val cam = provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA)
        val point = SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(0.5f, 0.5f)
        val focus = mutableListOf<Double>(); var focusOk = 0
        repeat(repeats.focus) {
            cam.cameraControl.cancelFocusAndMetering().await(); delay(400)
            val t0 = SystemClock.elapsedRealtimeNanos()
            val r = quietly { cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF).disableAutoCancel().build()).await() }
            val ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
            if (r?.isFocusSuccessful == true) { focusOk++; focus += ms }
        }
        cam.cameraControl.cancelFocusAndMetering()
        // 3. Shutter lag, fastest mode, with pauses.
        onStage("Shutter lag")
        val lag = mutableListOf<Double>(); val total = mutableListOf<Double>()
        repeat(repeats.photos) {
            delay(700)
            val (started, done) = shot(capture, context)
            if (done > 0) { total += done; started?.let { lag += it } }
        }
        // 4. Back to back, each taken as soon as the last is ready.
        onStage("Shot to shot")
        delay(700)
        val t0 = SystemClock.elapsedRealtimeNanos(); var shots = 0
        repeat(repeats.burst) { if (shot(capture, context).second > 0) shots++ }
        val burst = if (shots == repeats.burst) (SystemClock.elapsedRealtimeNanos() - t0) / 1e6 / shots else null
        // 5. Quality mode.
        onStage("Quality mode")
        val quality = bind(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        awaitStreaming(view); delay(1000)
        val q = mutableListOf<Double>()
        repeat(repeats.quality) { delay(700); shot(quality, context).second.takeIf { it > 0 }?.let { q += it } }
        return SpeedResult(median(starts), median(focus), focusOk, repeats.focus, median(lag), median(total), burst, median(q))
    }

    /** Records 10 seconds without sound, reads what the file really holds, then deletes it. */
    suspend fun video(context: Context, lifecycle: LifecycleOwner, view: PreviewView, quality: Quality, fps: Int, onSecond: (Int?) -> Unit): VideoResult {
        val file = File(context.cacheDir, "pf-video-test.mp4").apply { delete() }
        try {
            val provider = ProcessCameraProvider.getInstance(context).await()
            val recorder = Recorder.Builder().setQualitySelector(QualitySelector.from(quality)).build()
            val video = VideoCapture.Builder(recorder).setTargetFrameRate(Range(fps, fps)).build()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
            provider.unbindAll()
            provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, video)
            awaitStreaming(view); delay(800)
            val finished = CompletableDeferred<VideoRecordEvent.Finalize>()
            val rec = video.output.prepareRecording(context, FileOutputOptions.Builder(file).build())
                .start(ContextCompat.getMainExecutor(context)) { e -> if (e is VideoRecordEvent.Finalize) finished.complete(e) }
            try { for (s in 10 downTo 1) { onSecond(s); delay(1000) } } finally { rec.stop(); onSecond(null) }
            val fin = finished.await()
            if (fin.hasError() && fin.error != VideoRecordEvent.Finalize.ERROR_NONE) error("recording error ${fin.error}")
            return withContext(Dispatchers.IO) { VideoAnalysis.analyze(file, fps) } ?: error("the video couldn't be read")
        } finally { file.delete() }
    }

    /** The modes worth recording for the score, most pixels per second first. */
    @androidx.annotation.OptIn(markerClass = [ExperimentalCamera2Interop::class])
    private suspend fun videoModes(context: Context, lifecycle: LifecycleOwner): List<Pair<Quality, Int>> {
        val provider = ProcessCameraProvider.getInstance(context).await()
        val info = provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA).cameraInfo
        val map = quietly { Camera2CameraInfo.from(info).getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) }
        val sizes = mapOf(Quality.UHD to android.util.Size(3840, 2160), Quality.FHD to android.util.Size(1920, 1080), Quality.HD to android.util.Size(1280, 720))
        val supported = Recorder.getVideoCapabilities(info).getSupportedQualities(androidx.camera.core.DynamicRange.SDR)
        val sixty = info.supportedFrameRateRanges.any { it.lower >= 60 && it.upper >= 60 }
        return sizes.keys.filter { it in supported }.flatMap { q ->
            val ns = quietly { map?.getOutputMinFrameDuration(MediaRecorder::class.java, sizes[q]) } ?: 0L
            listOfNotNull(if (sixty && ns in 1..17_500_000) q to 60 else null, q to 30)
        }.sortedByDescending { (q, fps) -> sizes[q]!!.let { it.width.toLong() * it.height } * fps }
    }

    /**
     * One camera score run, about a minute: the speed test with more repeats, then a recording at the
     * best mode the phone offers. If 60 fps turns out not to be real, it records again at 30 and keeps
     * whichever scores higher, so a phone isn't punished for a mode it only claims.
     */
    suspend fun score(context: Context, lifecycle: LifecycleOwner, view: PreviewView, fixedFocus: Boolean, onStage: (String) -> Unit, onSecond: (Int?) -> Unit): Run {
        val evs = ArrayDeque<Double>()
        val s = speed(context, lifecycle, view, Repeats.Score, onEv = { synchronized(evs) { evs += it; if (evs.size > 400) evs.removeFirst() } }, onStage = onStage)
        val ev = median(synchronized(evs) { evs.toList() })
        fun ms(v: Double?, what: String) = v?.let { Math.round(it).toInt().coerceAtLeast(1) } ?: error(what)
        val base = CameraScoring.Measured(
            startMs = ms(s.startMs, "the camera didn't open"), focusMs = if (fixedFocus) null else s.focusMs?.let { Math.round(it).toInt().coerceAtLeast(1) },
            photoMs = ms(s.captureMs, "no photo was taken"), burstMs = ms(s.shotToShotMs, "a photo failed"), qualityMs = ms(s.qualityCaptureMs, "no photo was taken"),
            width = 0, height = 0, targetFps = 30, fpsX100 = 0, p99X100 = 0,
        )
        onStage("Recording video")
        fun measured(v: VideoResult) = base.copy(
            width = maxOf(v.width, v.height), height = minOf(v.width, v.height), targetFps = v.targetFps,
            fpsX100 = Math.round(v.fps * 100).toInt(), p99X100 = Math.round(v.p99FrameMs * 100).toInt().coerceAtLeast(1),
        )
        val modes = videoModes(context, lifecycle)
        var best: Pair<CameraScoring.Measured, VideoResult>? = null
        var failure: Throwable? = null
        for ((quality, fps) in modes) {
            val v = try { video(context, lifecycle, view, quality, fps, onSecond) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { failure = e; continue }
            val m = measured(v)
            if (best == null || CameraScoring.video(m) > CameraScoring.video(best.first)) best = m to v
            if (v.fps >= fps * 0.9) break
            if (fps == 30) break
        }
        val (m, v) = best ?: throw (failure ?: IllegalStateException("no video mode worked"))
        val problem = when {
            ev != null && ev < CameraScoring.MIN_EV -> "It was too dark. Try again in brighter light."
            !fixedFocus && s.focusSucceeded * 2 < s.focusTries -> "The camera couldn't focus often enough. Point at something with detail, a metre or two away."
            else -> null
        }
        return Run(m, ev, problem, v.codec)
    }

    /** [problem] says why a run doesn't count, or is null when it does. */
    class Run(val measured: CameraScoring.Measured, val ev: Double?, val problem: String?, val codec: String)

    /** Null instead of an error, but never swallows cancellation. */
    private inline fun <T> quietly(block: () -> T): T? = try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
}
