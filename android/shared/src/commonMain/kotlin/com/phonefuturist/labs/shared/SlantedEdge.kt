package com.phonefuturist.labs.shared

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Camera sharpness from a slanted edge, the method of ISO 12233 (e-SFR), simplified.
 *
 * Each row of the region crosses the same edge at a slightly different sub-pixel position,
 * so projecting every pixel onto the distance from the fitted edge gives the edge profile at
 * a quarter of a pixel (the edge spread function). Its derivative is the line spread function,
 * and the Fourier transform of that is the MTF: how much contrast the camera keeps at each
 * level of detail. MTF50, where contrast falls to half, is the usual single sharpness figure.
 *
 * Tested against synthetic edges with a known blur (SlantedEdgeTest): within 1% of theory.
 */
object SlantedEdge {
    data class Result(
        /** Cycles (line pairs) per pixel where the MTF falls to 0.5. */
        val mtf50: Double,
        /** MTF at the Nyquist frequency (0.5 cycles/pixel). Above ~0.3 hints at aliasing. */
        val mtfNyquist: Double,
        /** Highest MTF below Nyquist; above 1.0 means the image was sharpened. */
        val mtfPeak: Double,
        val angleDeg: Double,
        /** Edge overshoot (bright halo) and undershoot (dark halo), in % of the edge's contrast. */
        val overshootPct: Double,
        val undershootPct: Double,
        /** Noise on the white side: standard deviation as % of the mean (linear light). */
        val noisePct: Double,
        /** Black level as a fraction of white, 0..1 (lower is more contrast). */
        val blackToWhite: Double,
        /** (cycles/pixel, MTF) up to Nyquist, for plotting. */
        val curve: List<Pair<Double, Double>>,
    )

    sealed interface Chart {
        data class Ok(val edge: Result, val lpPerPictureHeight: Int, val shortSide: Int) : Chart
        data class Failed(val reason: String) : Chart
    }

    /** sRGB 0..255 to linear light 0..1. */
    fun srgbToLinear(v: Int): Float {
        val c = v / 255.0
        return (if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)).toFloat()
    }

    /**
     * Analyses one near-vertical edge. [lum] is linear luminance, row-major, [w]×[h]. For each row
     * in [rows], pixels within [half] of center(row) are used.
     */
    fun analyze(lum: FloatArray, w: Int, h: Int, rows: IntRange, center: (Int) -> Double, half: Int = 40): Result? {
        // 1. Edge position per row: centroid of the absolute derivative.
        val rs = ArrayList<Double>(); val xs = ArrayList<Double>()
        for (r in rows) {
            if (r !in 0 until h) continue
            val c = center(r).roundToInt()
            val a = max(1, c - half); val b = min(w - 2, c + half)
            var sum = 0.0; var wsum = 0.0
            for (x in a..b) {
                val d = abs(lum[r * w + x + 1] - lum[r * w + x - 1]) / 2.0
                sum += d * x; wsum += d
            }
            if (wsum > 0) { rs += r.toDouble(); xs += sum / wsum }
        }
        if (rs.size < 20) return null
        // 2. Straight-line fit x = slope·row + intercept.
        val n = rs.size
        val mr = rs.average(); val mx = xs.average()
        var sxy = 0.0; var sxx = 0.0
        for (i in 0 until n) { sxy += (rs[i] - mr) * (xs[i] - mx); sxx += (rs[i] - mr) * (rs[i] - mr) }
        if (sxx == 0.0) return null
        val slope = sxy / sxx
        val intercept = mx - slope * mr

        // 3. Edge spread function at 4× oversampling.
        val bins = 4 * 2 * half
        val esfSum = DoubleArray(bins); val esfCount = IntArray(bins)
        var whiteSum = 0.0; var whiteSq = 0.0; var whiteN = 0
        for (r in rows) {
            if (r !in 0 until h) continue
            val xc = slope * r + intercept
            val a = max(0, xc.toInt() - half); val b = min(w, xc.toInt() + half)
            for (x in a until b) {
                val d = x - xc
                val k = floor((d + half) * 4).toInt()
                if (k in 0 until bins) { esfSum[k] += lum[r * w + x]; esfCount[k]++ }
            }
        }
        val esf = DoubleArray(bins)
        val filled = (0 until bins).filter { esfCount[it] > 0 }
        if (filled.size < bins / 2) return null
        for (k in 0 until bins) {
            esf[k] = if (esfCount[k] > 0) esfSum[k] / esfCount[k] else {
                val lo = filled.lastOrNull { it < k }; val hi = filled.firstOrNull { it > k }
                when {
                    lo == null -> esfSum[hi!!] / esfCount[hi]
                    hi == null -> esfSum[lo] / esfCount[lo]
                    else -> {
                        val vl = esfSum[lo] / esfCount[lo]; val vh = esfSum[hi] / esfCount[hi]
                        vl + (vh - vl) * (k - lo) / (hi - lo)
                    }
                }
            }
        }
        // Which side is bright.
        val leftMean = esf.take(bins / 8).average(); val rightMean = esf.takeLast(bins / 8).average()
        val white = max(leftMean, rightMean); val black = min(leftMean, rightMean)
        if (white <= 0 || white - black < 0.05) return null
        val brightRight = rightMean > leftMean
        // Noise on the bright side, at least 12 px from the edge.
        for (r in rows) {
            if (r !in 0 until h) continue
            val xc = slope * r + intercept
            val a = max(0, xc.toInt() - half); val b = min(w, xc.toInt() + half)
            for (x in a until b) {
                val d = x - xc
                if ((brightRight && d > 12) || (!brightRight && d < -12)) {
                    val v = lum[r * w + x].toDouble(); whiteSum += v; whiteSq += v * v; whiteN++
                }
            }
        }
        val wMean = if (whiteN > 0) whiteSum / whiteN else white
        val noise = if (whiteN > 1) sqrt(max(0.0, whiteSq / whiteN - wMean * wMean)) / wMean * 100 else 0.0
        val overshoot = max(0.0, (esf.max() - white) / (white - black) * 100)
        val undershoot = max(0.0, (black - esf.min()) / (white - black) * 100)

        // 4. Line spread function with a Hamming window centred on its peak.
        val lsf = DoubleArray(bins)
        for (k in 1 until bins - 1) lsf[k] = (esf[k + 1] - esf[k - 1]) / 2
        if (lsf.sum() < 0) for (k in lsf.indices) lsf[k] = -lsf[k]
        val peak = lsf.indices.maxBy { lsf[it] }
        for (k in lsf.indices) {
            val dk = k - peak
            lsf[k] *= if (abs(dk) > bins / 2) 0.0 else 0.54 + 0.46 * cos(PI * dk / (bins / 2.0))
        }

        // 5. MTF: DFT magnitude, normalised, with the frequency corrected for the edge angle and
        //    the response divided by the derivative's own (sinc) response.
        val cosA = 1 / sqrt(1 + slope * slope)
        val half2 = bins / 2
        val mag = DoubleArray(half2 + 1)
        for (f in 0..half2) {
            var re = 0.0; var im = 0.0
            for (k in 0 until bins) {
                val ang = -2 * PI * f * k / bins
                re += lsf[k] * cos(ang); im += lsf[k] * sin(ang)
            }
            mag[f] = sqrt(re * re + im * im)
        }
        if (mag[0] <= 0) return null
        val curve = ArrayList<Pair<Double, Double>>()
        for (f in 0..half2) {
            val freq = f * 4.0 / bins / cosA
            val x = PI * freq * 2 / 4
            val dc = if (freq > 0) max(0.1, sin(x) / x) else 1.0
            curve += freq to mag[f] / mag[0] / dc
        }
        fun at(freq: Double): Double {
            val i = curve.indexOfFirst { it.first >= freq }
            if (i <= 0) return curve.first().second
            val (f0, m0) = curve[i - 1]; val (f1, m1) = curve[i]
            return m0 + (m1 - m0) * (freq - f0) / (f1 - f0)
        }
        val below = curve.indexOfFirst { it.second < 0.5 }
        if (below <= 0) return null
        val (f0, m0) = curve[below - 1]; val (f1, m1) = curve[below]
        val mtf50 = f0 + (0.5 - m0) * (f1 - f0) / (m1 - m0)
        val upToNyquist = curve.filter { it.first <= 0.5 }
        return Result(
            mtf50 = mtf50, mtfNyquist = at(0.5), mtfPeak = upToNyquist.maxOf { it.second },
            angleDeg = atan(slope) * 180 / PI, overshootPct = overshoot, undershootPct = undershoot,
            noisePct = noise, blackToWhite = black / white, curve = upToNyquist,
        )
    }

    /** Fills [out] (length = image width) with linear luminance for row [y]. */
    fun interface Rows { fun row(y: Int, out: FloatArray) }

    /** For a whole image already in memory. */
    fun analyzeChart(lum: FloatArray, w: Int, h: Int): Chart =
        analyzeChart(w, h) { y, out -> lum.copyInto(out, 0, y * w, y * w + w) }

    /**
     * Finds the PF Labs chart's black square near the middle of the photo and analyses its right
     * edge. Rows are read one at a time, so a 50 MP photo never needs a full float copy.
     */
    fun analyzeChart(w: Int, h: Int, rows: Rows): Chart {
        // Work on a small copy to find the square.
        val s = max(1, max(w, h) / 900)
        val sw = w / s; val sh = h / s
        val small = FloatArray(sw * sh)
        val line = FloatArray(w)
        for (y in 0 until sh) {
            for (dy in 0 until s) {
                rows.row(y * s + dy, line)
                for (x in 0 until sw) { var acc = 0f; for (dx in 0 until s) acc += line[x * s + dx]; small[y * sw + x] += acc }
            }
            for (x in 0 until sw) small[y * sw + x] /= (s * s).toFloat()
        }
        val sorted = small.copyOf().also { it.sort() }
        val p5 = sorted[sorted.size / 20]; val p95 = sorted[sorted.size * 19 / 20]
        if (p95 - p5 < 0.1f) return Chart.Failed("Not enough contrast. Light the chart evenly and fill the frame with it.")
        val thr = (p5 + p95) / 2
        // Dark pixel nearest the centre.
        val cx = sw / 2; val cy = sh / 2
        var seed = -1
        search@ for (rad in 0 until min(sw, sh) / 4) {
            for (dy in -rad..rad) for (dx in -rad..rad) {
                if (max(abs(dx), abs(dy)) != rad) continue
                val x = cx + dx; val y = cy + dy
                if (x in 0 until sw && y in 0 until sh && small[y * sw + x] < thr) { seed = y * sw + x; break@search }
            }
        }
        if (seed < 0) return Chart.Failed("No black square in the middle of the photo. Centre the chart.")
        // Flood fill the dark square.
        val seen = BooleanArray(sw * sh)
        val stack = IntArray(sw * sh); var sp = 0
        stack[sp++] = seed; seen[seed] = true
        val rightmost = IntArray(sh) { -1 }
        var top = sh; var bottom = -1; var left = sw; var count = 0
        while (sp > 0) {
            val p = stack[--sp]; val x = p % sw; val y = p / sw
            count++
            if (x > rightmost[y]) rightmost[y] = x
            if (y < top) top = y; if (y > bottom) bottom = y; if (x < left) left = x
            for ((nx, ny) in arrayOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1)) {
                if (nx !in 0 until sw || ny !in 0 until sh) continue
                val q = ny * sw + nx
                if (!seen[q] && small[q] < thr) { seen[q] = true; stack[sp++] = q }
            }
        }
        val height = bottom - top
        val area = sw.toLong() * sh
        if (height < sh / 8 || count > area * 6 / 10) return Chart.Failed("The black square is too small or fills the frame. Move closer or further so it takes about a third of the photo.")
        if (left <= 1 || top <= 1 || bottom >= sh - 2 || rightmost.max() >= sw - 2) return Chart.Failed("The black square touches the edge of the photo. Step back a little.")
        // Right edge from the middle half of the square's rows.
        val r0 = top + height / 4; val r1 = bottom - height / 4
        val ys = (r0..r1).filter { rightmost[it] >= 0 }
        val my = ys.average(); val mx = ys.map { rightmost[it] + 0.5 }.average()
        var sxy = 0.0; var syy = 0.0
        for (y in ys) { sxy += (y - my) * (rightmost[y] + 0.5 - mx); syy += (y - my) * (y - my) }
        val slopeSmall = if (syy > 0) sxy / syy else 0.0
        val half = max(24, min(64, 40 * s))
        val fullRows = (r0 * s)..(r1 * s)
        val edgeX = { row: Int -> (mx + slopeSmall * (row.toDouble() / s - my)) * s }
        // Copy just the strip around the edge at full resolution.
        val x0 = max(0, (minOf(edgeX(fullRows.first), edgeX(fullRows.last)) - half - 8).toInt())
        val x1 = min(w, (maxOf(edgeX(fullRows.first), edgeX(fullRows.last)) + half + 8).toInt())
        val cw = x1 - x0; val ch = fullRows.last - fullRows.first + 1
        val crop = FloatArray(cw * ch)
        for (i in 0 until ch) { rows.row(fullRows.first + i, line); line.copyInto(crop, i * cw, x0, x1) }
        val result = analyze(crop, cw, ch, 0 until ch, { r -> edgeX(r + fullRows.first) - x0 }, half)
            ?: return Chart.Failed("Couldn't measure the edge. Hold steady and make sure the chart is in focus.")
        if (abs(result.angleDeg) < 1.5 || abs(result.angleDeg) > 15) return Chart.Failed("The chart is too straight or too tilted. Keep the phone level with the chart.")
        val shortSide = min(w, h)
        return Chart.Ok(result, (result.mtf50 * shortSide).roundToInt(), shortSide)
    }
}
