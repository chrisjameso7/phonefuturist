package com.phonefuturist.labs.camera

import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import com.google.common.util.concurrent.ListenableFuture
import com.phonefuturist.labs.shared.SlantedEdge
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Waits for a CameraX future without blocking a thread. */
suspend fun <T> ListenableFuture<T>.await(): T = suspendCancellableCoroutine { c ->
    addListener({ runCatching { get() }.fold({ c.resume(it) }, { c.resumeWithException(it) }) }, Runnable::run)
    c.invokeOnCancellation { cancel(false) }
}

fun median(xs: List<Double>): Double? = xs.sorted().let { if (it.isEmpty()) null else if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

/** Camera speed, in milliseconds (medians). */
data class SpeedResult(
    val startMs: Double?,
    val focusMs: Double?,
    val focusSucceeded: Int,
    val focusTries: Int,
    /** Tap to the sensor starting the exposure. Null where the phone doesn't report it. */
    val shutterLagMs: Double?,
    /** Tap to the finished photo, fastest capture mode. */
    val captureMs: Double?,
    /** Average time between photos taken back to back. */
    val shotToShotMs: Double?,
    /** Tap to the finished photo in quality mode. */
    val qualityCaptureMs: Double?,
)

/** What a recorded video file actually contains. */
data class VideoResult(
    val width: Int,
    val height: Int,
    val codec: String,
    val targetFps: Int,
    val frames: Int,
    val seconds: Double,
    val fps: Double,
    /** Frames missing, judged by gaps longer than 1.5 frame times. */
    val dropped: Int,
    /** 99th percentile of the time between frames, ms. */
    val p99FrameMs: Double,
    val mbps: Double,
    val hdr: Boolean,
    /** Time between each frame and the next, ms, in order. */
    val gapsMs: List<Double> = emptyList(),
)

object VideoAnalysis {
    fun analyze(file: File, targetFps: Int): VideoResult? = runCatching {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.path)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true } ?: return null
            val format = ex.getTrackFormat(track)
            ex.selectTrack(track)
            val times = ArrayList<Long>(targetFps * 12)
            var bytes = 0L
            while (true) {
                val t = ex.sampleTime
                if (t < 0) break
                times += t
                bytes += ex.sampleSize.coerceAtLeast(0)
                if (!ex.advance()) break
            }
            if (times.size < 10) return null
            times.sort()
            val seconds = (times.last() - times.first()) / 1e6
            val intervals = times.zipWithNext { a, b -> (b - a) / 1000.0 }
            val expected = 1000.0 / targetFps
            val dropped = intervals.sumOf { if (it > expected * 1.5) Math.round(it / expected).toInt() - 1 else 0 }
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            val transfer = if (format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) format.getInteger(MediaFormat.KEY_COLOR_TRANSFER) else 0
            VideoResult(
                width = format.getInteger(MediaFormat.KEY_WIDTH), height = format.getInteger(MediaFormat.KEY_HEIGHT),
                codec = when (mime) {
                    MediaFormat.MIMETYPE_VIDEO_HEVC -> "HEVC (H.265)"
                    MediaFormat.MIMETYPE_VIDEO_AVC -> "H.264"
                    MediaFormat.MIMETYPE_VIDEO_AV1 -> "AV1"
                    else -> mime.removePrefix("video/")
                },
                targetFps = targetFps, frames = times.size, seconds = seconds,
                fps = (times.size - 1) / seconds, dropped = dropped,
                p99FrameMs = intervals.sorted()[(intervals.size * 99 / 100).coerceAtMost(intervals.size - 1)],
                mbps = bytes * 8 / seconds / 1e6,
                hdr = transfer == MediaFormat.COLOR_TRANSFER_HLG || transfer == MediaFormat.COLOR_TRANSFER_ST2084,
                gapsMs = intervals,
            )
        } finally { ex.release() }
    }.getOrNull()
}

/** Feeds a photo to the slanted-edge analysis one row at a time, turned upright by [rotation]. */
object ChartPhoto {
    private val linear = FloatArray(256) { SlantedEdge.srgbToLinear(it) }

    fun analyze(bmp: Bitmap, rotation: Int): SlantedEdge.Chart {
        val w0 = bmp.width; val h0 = bmp.height
        val r = ((rotation % 360) + 360) % 360
        val w = if (r == 90 || r == 270) h0 else w0
        val h = if (r == 90 || r == 270) w0 else h0
        val buf = IntArray(maxOf(w0, h0))
        return SlantedEdge.analyzeChart(w, h) { y, out ->
            when (r) {
                0 -> bmp.getPixels(buf, 0, w0, 0, y, w0, 1)
                180 -> { bmp.getPixels(buf, 0, w0, 0, h0 - 1 - y, w0, 1); buf.reverse(0, w0) }
                90 -> { bmp.getPixels(buf, 0, 1, y, 0, 1, h0); buf.reverse(0, h0) }
                else -> bmp.getPixels(buf, 0, 1, w0 - 1 - y, 0, 1, h0)
            }
            for (x in 0 until w) {
                val p = buf[x]
                out[x] = 0.2126f * linear[(p shr 16) and 0xFF] + 0.7152f * linear[(p shr 8) and 0xFF] + 0.0722f * linear[p and 0xFF]
            }
        }
    }
}
