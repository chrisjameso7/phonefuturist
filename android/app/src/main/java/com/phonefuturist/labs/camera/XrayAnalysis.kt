package com.phonefuturist.labs.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Camera X-ray, beta: compares the clean shot PF Labs takes with processing switched off as far as the
 * phone allows against the stock camera app's photo of the same scene. Every category is a ratio of
 * whole-image statistics, so the two photos don't need pixel-perfect alignment. All results are estimates.
 */
data class XrayCategory(val name: String, val score: Int, val detail: String)

data class XrayResult(val overall: Int, val categories: List<XrayCategory>, val cleanSize: String, val stockSize: String)

/** Statistics of one photo, measured on its luminance at a fixed working size. */
private data class Stats(val sharpness: Double, val noise: Double, val p5: Double, val p95: Double, val localContrast: Double, val saturation: Double)

object XrayAnalysis {
    private const val WORK_WIDTH = 800

    /** Loads a photo file at a manageable size, upright, using its EXIF orientation. */
    fun loadUpright(file: File, maxSide: Int = 2048): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val rotation = when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        return rotate(bmp, rotation)
    }

    fun rotate(bmp: Bitmap, degrees: Float): Bitmap =
        if (degrees == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees) }, true)

    /** Both photos cropped to the same aspect ratio around the centre, then scaled to the working width. */
    private fun normalise(a: Bitmap, b: Bitmap): Pair<Bitmap, Bitmap> {
        val aspect = min(a.width.toDouble() / a.height, b.width.toDouble() / b.height)
        fun crop(x: Bitmap): Bitmap {
            val w = min(x.width, (x.height * aspect).roundToInt())
            val h = min(x.height, (w / aspect).roundToInt())
            val c = Bitmap.createBitmap(x, (x.width - w) / 2, (x.height - h) / 2, w, h)
            return Bitmap.createScaledBitmap(c, WORK_WIDTH, (WORK_WIDTH / aspect).roundToInt(), true)
        }
        return crop(a) to crop(b)
    }

    /** The same centre region of both photos, for a side-by-side close-up. */
    fun centreCrops(clean: Bitmap, stock: Bitmap, share: Float = 0.25f): Pair<Bitmap, Bitmap> {
        fun c(x: Bitmap): Bitmap {
            val w = (x.width * share).roundToInt(); val h = w
            return Bitmap.createBitmap(x, (x.width - w) / 2, (x.height - h) / 2, w, h)
        }
        return c(clean) to c(stock)
    }

    private fun stats(bmp: Bitmap): Stats {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        val lum = DoubleArray(w * h)
        var satSum = 0.0
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16 and 0xFF) / 255.0; val g = (c shr 8 and 0xFF) / 255.0; val b = (c and 0xFF) / 255.0
            lum[i] = 0.2126 * r + 0.7152 * g + 0.0722 * b
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            satSum += if (mx > 0) (mx - mn) / mx else 0.0
        }
        // Laplacian energy (detail and sharpening) and Immerkær noise in flat areas.
        var lapSum = 0.0
        val flatLap = ArrayList<Double>()
        var lcSum = 0.0; var lcN = 0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val lap = 4 * lum[i] - lum[i - 1] - lum[i + 1] - lum[i - w] - lum[i + w]
            lapSum += abs(lap)
            val gx = lum[i + 1] - lum[i - 1]; val gy = lum[i + w] - lum[i - w]
            if (sqrt(gx * gx + gy * gy) < 0.02) flatLap += abs(lap)
            if (x % 8 == 0 && y % 8 == 0 && x + 8 < w && y + 8 < h) {
                var mn = 1.0; var mx = 0.0
                for (dy in 0 until 8) for (dx in 0 until 8) { val v = lum[(y + dy) * w + x + dx]; if (v < mn) mn = v; if (v > mx) mx = v }
                lcSum += mx - mn; lcN++
            }
        }
        val sorted = lum.copyOf().also { it.sort() }
        flatLap.sort()
        return Stats(
            sharpness = lapSum / ((w - 2) * (h - 2)),
            noise = if (flatLap.isEmpty()) 0.0 else flatLap[flatLap.size / 2],
            p5 = sorted[(sorted.size * 0.05).toInt()],
            p95 = sorted[(sorted.size * 0.95).toInt()],
            localContrast = if (lcN == 0) 0.0 else lcSum / lcN,
            saturation = satSum / px.size,
        )
    }

    private fun log2(x: Double) = ln(x) / ln(2.0)
    private fun clamp(v: Double) = v.coerceIn(0.0, 100.0).roundToInt()
    private fun pct(r: Double) = "${if (r >= 1) "+" else ""}${((r - 1) * 100).roundToInt()}%"

    fun analyse(clean: Bitmap, stock: Bitmap): XrayResult {
        val (a, b) = normalise(clean, stock)
        val c = stats(a); val s = stats(b)
        val eps = 1e-6
        val rSharp = (s.sharpness + eps) / (c.sharpness + eps)
        val rNoise = (s.noise + eps) / (c.noise + eps)
        val rLocal = (s.localContrast + eps) / (c.localContrast + eps)
        val rSat = (s.saturation + eps) / (c.saturation + eps)
        val shadowLift = s.p5 - c.p5
        val highlightPull = c.p95 - s.p95

        val categories = listOf(
            XrayCategory("Sharpening", clamp(log2(rSharp) * 80), "Fine edge energy ${pct(rSharp)} vs the clean shot"),
            XrayCategory("Noise reduction", clamp(-log2(rNoise) * 60), "Grain in flat areas ${pct(rNoise)}"),
            XrayCategory("Tone mapping", clamp(abs(log2(rLocal)) * 90 + max(0.0, shadowLift) * 250 + max(0.0, highlightPull) * 250),
                "Local contrast ${pct(rLocal)}; shadows ${if (shadowLift >= 0) "lifted" else "deepened"} ${abs(shadowLift * 100).roundToInt()} points"),
            XrayCategory("Colour push", clamp(log2(rSat) * 120), "Saturation ${pct(rSat)}"),
        )
        return XrayResult(
            overall = categories.map { it.score }.average().roundToInt(),
            categories = categories,
            cleanSize = "${clean.width} × ${clean.height}",
            stockSize = "${stock.width} × ${stock.height}",
        )
    }
}
