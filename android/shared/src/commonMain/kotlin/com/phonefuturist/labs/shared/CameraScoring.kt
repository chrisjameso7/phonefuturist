package com.phonefuturist.labs.shared

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * PF Camera: how fast the main back camera is and how well it records, as one number.
 *
 * Speed compares five times (median ms) with fixed reference times; meeting all of them scores
 * 1,000 and halving them scores 2,000. Video is the square root of the pixels recorded per second
 * against steady 1080p at 30 fps, marked down when frames arrive unevenly. The score is the
 * geometric mean of the two. Photo quality is not part of it. The website repeats this sum when a
 * result is posted, so change both together, with a new version (src/lib/labs/app-tests.ts).
 */
object CameraScoring {
    const val VERSION = "pf-camera-1"

    /** Whole numbers only, so the app and the website compute the same score. */
    data class Measured(
        val startMs: Int,
        /** Null on a fixed-focus camera, which has nothing to focus. */
        val focusMs: Int?,
        val photoMs: Int,
        val burstMs: Int,
        val qualityMs: Int,
        val width: Int,
        val height: Int,
        val targetFps: Int,
        /** Recorded frames per second × 100. */
        val fpsX100: Int,
        /** 99th percentile time between frames, ms × 100. */
        val p99X100: Int,
    )

    data class Scores(val overall: Int, val speed: Int, val video: Int)

    fun speed(m: Measured): Int {
        val parts = listOfNotNull(
            Triple(600.0, m.startMs, 1.0),
            m.focusMs?.let { Triple(400.0, it, 1.0) },
            Triple(400.0, m.photoMs, 2.0),
            Triple(400.0, m.burstMs, 2.0),
            Triple(1000.0, m.qualityMs, 1.0),
        )
        val sum = parts.sumOf { (ref, ms, w) -> ln((ref / ms.coerceAtLeast(1)).coerceIn(0.1, 10.0)) * w }
        return (1000 * exp(sum / parts.sumOf { it.third })).roundToInt()
    }

    fun video(m: Measured): Int {
        val fps = min(m.fpsX100 / 100.0, m.targetFps.toDouble())
        val pixels = m.width.toDouble() * m.height * fps / (1920.0 * 1080 * 30)
        val steady = min(1.0, 1.1 * (1000.0 / m.targetFps) / (m.p99X100.coerceAtLeast(1) / 100.0))
        return (1000 * sqrt(pixels) * sqrt(steady)).roundToInt()
    }

    fun score(m: Measured): Scores {
        val s = speed(m); val v = video(m)
        return Scores(sqrt(s.toDouble() * v).roundToInt(), s, v)
    }

    /** What gets posted, in the order the website hashes it. */
    fun fields(m: Measured): List<Pair<String, Int?>> {
        val s = score(m)
        return listOf(
            "score" to s.overall, "speed" to s.speed, "video" to s.video,
            "start" to m.startMs, "focus" to m.focusMs, "photo" to m.photoMs, "burst" to m.burstMs, "quality" to m.qualityMs,
            "width" to m.width, "height" to m.height, "target" to m.targetFps, "fpsX100" to m.fpsX100, "p99X100" to m.p99X100,
        )
    }

    /** Scene brightness from the camera's own exposure (EV at ISO 100). A lit living room is about 6 to 7. */
    fun ev100(aperture: Float, exposureNs: Long, iso: Int): Double =
        (ln(aperture.toDouble() * aperture / (exposureNs / 1e9)) - ln(iso / 100.0)) / ln(2.0)

    /** Below this, exposure times rather than the phone decide the speed, so a run doesn't count. */
    const val MIN_EV = 5.0
}
