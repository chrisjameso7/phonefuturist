package com.phonefuturist.labs.shared

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertTrue

class SlantedEdgeTest {
    // erf, Abramowitz & Stegun 7.1.26 (error below 1.5e-7).
    private fun erf(x: Double): Double {
        val t = 1 / (1 + 0.3275911 * abs(x))
        val y = 1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-x * x)
        return if (x >= 0) y else -y
    }

    /** A dark/bright boundary under Gaussian blur [sigma], averaged over each pixel (8×8 sub-samples). */
    private fun render(w: Int, h: Int, inside: (Double, Double) -> Double, sigma: Double, black: Double = 0.05, white: Double = 0.9): FloatArray {
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var acc = 0.0
            for (j in 0 until 8) for (i in 0 until 8) {
                val d = inside(x + (i + 0.5) / 8, y + (j + 0.5) / 8)  // signed distance, positive = bright side
                acc += black + (white - black) * 0.5 * (1 + erf(d / (sigma * sqrt(2.0))))
            }
            out[y * w + x] = (acc / 64).toFloat()
        }
        return out
    }

    /** Where Gaussian × pixel-aperture MTF crosses 0.5. */
    private fun expectedMtf50(sigma: Double): Double {
        fun m(f: Double) = exp(-2 * PI * PI * sigma * sigma * f * f) * sin(PI * f) / (PI * f)
        var lo = 1e-4; var hi = 0.6
        repeat(60) { val mid = (lo + hi) / 2; if (m(mid) > 0.5) lo = mid else hi = mid }
        return (lo + hi) / 2
    }

    @Test
    fun matchesTheoryForKnownBlur() {
        val w = 200; val h = 160; val t = tan(5 * PI / 180)
        for (sigma in listOf(0.8, 1.0, 1.5, 2.0)) {
            // Dark left, bright right; edge x = 100 + t·(y − 80). Signed distance along the normal.
            val img = render(w, h, { x, y -> (x - (100 + t * (y - 80))) * cos(5 * PI / 180) }, sigma)
            val r = SlantedEdge.analyze(img, w, h, 30..130, { row -> 100 + t * (row - 80) })!!
            val want = expectedMtf50(sigma)
            val err = abs(r.mtf50 - want) / want
            assertTrue(err < 0.03, "sigma $sigma: mtf50 ${r.mtf50} vs $want")
            assertTrue(abs(r.angleDeg - 5) < 0.3, "angle ${r.angleDeg}")
            assertTrue(r.overshootPct < 1, "no sharpening, overshoot ${r.overshootPct}")
            assertTrue(r.mtfPeak < 1.05, "no sharpening, peak ${r.mtfPeak}")
        }
    }

    @Test
    fun findsTheChartSquareAndReportsLinePairs() {
        val w = 1200; val h = 900; val a = 5 * PI / 180
        val cx = 600.0; val cy = 450.0; val side = 360.0
        // Bright page with a dark square rotated by 5°: signed distance to the square's boundary.
        val img = render(w, h, { x, y ->
            val dx = x - cx; val dy = y - cy
            val u = dx * cos(a) + dy * sin(a); val v = -dx * sin(a) + dy * cos(a)
            maxOf(abs(u), abs(v)) - side / 2
        }, 1.5)
        val out = SlantedEdge.analyzeChart(img, w, h)
        assertTrue(out is SlantedEdge.Chart.Ok, "chart not found: $out")
        val want = expectedMtf50(1.5)
        val ok = out as SlantedEdge.Chart.Ok
        val got = ok.edge.mtf50
        assertTrue(abs(got - want) / want < 0.05, "mtf50 $got vs $want")
        assertTrue(abs(ok.lpPerPictureHeight - want * 900) < 0.05 * want * 900, "lp/ph ${ok.lpPerPictureHeight}")
    }

    @Test
    fun sharpeningShowsAsOvershoot() {
        val w = 200; val h = 160; val t = tan(5 * PI / 180)
        val base = render(w, h, { x, y -> (x - (100 + t * (y - 80))) * cos(5 * PI / 180) }, 1.5)
        // Unsharp mask as phones do it: base + 1.5 × (base − 7-pixel box blur), about a 13% halo.
        val sharp = base.copyOf()
        for (y in 0 until h) for (x in 3 until w - 3) {
            val i = y * w + x
            var blur = 0f
            for (k in -3..3) blur += base[i + k]
            sharp[i] = base[i] + 1.5f * (base[i] - blur / 7)
        }
        val r = SlantedEdge.analyze(sharp, w, h, 30..130, { row -> 100 + t * (row - 80) })!!
        assertTrue(r.overshootPct > 3, "overshoot ${r.overshootPct}")
        assertTrue(r.mtf50 > expectedMtf50(1.5), "sharpened MTF50 ${r.mtf50} should beat ${expectedMtf50(1.5)}")
    }

    @Test
    fun blankPhotoFailsCleanly() {
        val img = FloatArray(400 * 300) { 0.5f }
        assertTrue(SlantedEdge.analyzeChart(img, 400, 300) is SlantedEdge.Chart.Failed)
        assertTrue(ln(2.0) > 0)
    }
}
