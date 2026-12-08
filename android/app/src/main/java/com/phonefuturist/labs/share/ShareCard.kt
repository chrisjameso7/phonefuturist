package com.phonefuturist.labs.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import android.content.ContentValues
import android.graphics.Path
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.phonefuturist.labs.R
import com.phonefuturist.labs.i18n.I18n
import java.io.File
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

/**
 * A result card people can post anywhere, like Geekbench's: the phone, its chip, the scores and
 * where to run the test. Drawn with android.graphics so it looks the same on every phone, in
 * the app's language.
 */
data class ShareScore(val label: String, val value: Int)

data class ShareSpec(
    val test: String,            // "PF Bench", "PF Bench Full", "PF Volume"
    val device: String,
    val chip: String?,
    val system: String? = null,  // "SM-A065F · Android 14 · 8 cores · 4 GB RAM"
    val hero: ShareScore,
    val scores: List<ShareScore>,
    val footnote: String,        // version and conditions
    val timestamp: Long = System.currentTimeMillis(),
)

object ShareCard {
    private const val W = 1080
    private const val H = 1350
    private const val PAD = 84f
    private val bg = 0xFF0B1014.toInt()
    private val blue = 0xFF1E7BFF.toInt()
    private val cyan = 0xFF3FB8FF.toInt()
    private val text = 0xFFEEF3F6.toInt()
    private val muted = 0xFF8C9AA4.toInt()
    private val panel = 0x14FFFFFF

    fun render(context: Context, spec: ShareSpec): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(bg)
        // Soft light, like the app's glass cards.
        glow(c, W * 0.85f, H * 0.12f, 720f, blue, 0x66)
        glow(c, W * 0.05f, H * 0.62f, 620f, cyan, 0x33)

        val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        val nf = NumberFormat.getIntegerInstance()

        // Header: the app icon + wordmark, test name on the right.
        ContextCompat.getDrawable(context, R.mipmap.ic_launcher)?.let { icon ->
            val clip = Path().apply { addRoundRect(RectF(PAD, 84f, PAD + 72f, 156f), 20f, 20f, Path.Direction.CW) }
            c.save(); c.clipPath(clip)
            icon.setBounds(PAD.toInt(), 84, PAD.toInt() + 72, 156)
            icon.draw(c)
            c.restore()
        }
        val brand = paint(46f, text, bold)
        c.drawText("PF Labs", PAD + 92f, 136f, brand)
        val testPaint = paint(34f, cyan, bold).apply { textAlign = Paint.Align.RIGHT }
        c.drawText(spec.test, W - PAD, 134f, testPaint)

        // Device and chip.
        var y = 270f
        y = block(c, spec.device, paint(76f, text, bold), y, maxLines = 2) + 14f
        spec.chip?.let { y = block(c, it, paint(38f, muted, Typeface.DEFAULT), y, maxLines = 1) + 6f }
        spec.system?.let { y = block(c, it, paint(28f, muted, Typeface.DEFAULT), y, maxLines = 1) }

        // Hero score.
        y += 60f
        c.drawText(I18n.t(spec.hero.label).uppercase(), PAD, y, paint(30f, muted, bold).apply { letterSpacing = 0.12f })
        y += 170f
        val heroPaint = paint(190f, text, mono).apply {
            shader = LinearGradient(PAD, y - 160f, PAD + 700f, y, text, 0xFFA9C8F5.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawText(nf.format(spec.hero.value), PAD - 6f, y, heroPaint)

        // Other scores in a 2-column grid of glass tiles.
        y += 70f
        val tileW = (W - PAD * 2 - 24f) / 2
        val tileH = 150f
        val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = panel }
        spec.scores.take(4).forEachIndexed { i, s ->
            val x = PAD + (i % 2) * (tileW + 24f)
            val ty = y + (i / 2) * (tileH + 24f)
            c.drawRoundRect(RectF(x, ty, x + tileW, ty + tileH), 32f, 32f, tilePaint)
            c.drawText(nf.format(s.value), x + 34f, ty + 82f, paint(60f, text, mono))
            val label = TextUtils.ellipsize(I18n.t(s.label).uppercase(), paint(24f, muted, bold), tileW - 68f, TextUtils.TruncateAt.END)
            c.drawText(label, 0, label.length, x + 34f, ty + 122f, paint(24f, muted, bold).apply { letterSpacing = 0.1f })
        }

        // Footer.
        val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(spec.timestamp))
        val foot = paint(28f, muted, Typeface.DEFAULT)
        c.drawText("$date · ${spec.footnote}", PAD, H - 150f, foot)
        val divider = Paint().apply { color = 0x22FFFFFF }
        c.drawRect(PAD, H - 120f, W - PAD, H - 118f, divider)
        c.drawText(I18n.t("Run yours with PF Labs"), PAD, H - 62f, paint(32f, text, bold))
        c.drawText("phonefuturist.com/labs", W - PAD, H - 62f, paint(32f, cyan, bold).apply { textAlign = Paint.Align.RIGHT })
        return bmp
    }

    /** Opens the Android share sheet with the card and a line of text. */
    fun share(context: Context, spec: ShareSpec) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }  // keep only the latest card
        val file = File(dir, "pf-labs-${spec.timestamp}.png")
        val bmp = render(context, spec)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val message = I18n.tr("My {0} scored {1} in {2}. Test yours: {3}", spec.device, NumberFormat.getIntegerInstance().format(spec.hero.value), spec.test, "phonefuturist.com/labs")
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, message)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, I18n.t("Share result")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Saves the card to the gallery (Pictures/PF Labs). Returns false if the phone refused. */
    fun save(context: Context, spec: ShareSpec): Boolean = runCatching {
        val bmp = render(context, spec)
        val name = "PF Labs ${spec.test} ${spec.timestamp}.png"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PF Labs")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: return false
            values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            // Android 8 and 9: needs the storage permission, asked for by the Save button.
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "PF Labs").apply { mkdirs() }
            val file = File(dir, name)
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/png"), null)
        }
        bmp.recycle()
        true
    }.getOrDefault(false)

    private fun paint(size: Float, color: Int, face: Typeface) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size; this.color = color; typeface = face
    }

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Int) {
        val center = (color and 0x00FFFFFF) or (alpha shl 24)
        val p = Paint().apply { shader = RadialGradient(x, y, r, center, color and 0x00FFFFFF, Shader.TileMode.CLAMP) }
        c.drawCircle(x, y, r, p)
    }

    /** Draws wrapped text at [top]; returns the bottom. */
    private fun block(c: Canvas, s: String, p: TextPaint, top: Float, maxLines: Int): Float {
        val layout = StaticLayout.Builder.obtain(s, 0, s.length, p, (W - PAD * 2).toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false).build()
        c.save(); c.translate(PAD, top); layout.draw(c); c.restore()
        return top + layout.height
    }
}
