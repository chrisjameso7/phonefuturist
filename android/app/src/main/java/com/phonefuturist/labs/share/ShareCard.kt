package com.phonefuturist.labs.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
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
 * A result sheet people can post anywhere, laid out like a Geekbench result page: the scores up
 * top, then the phone's system, CPU and memory details and how the run went, in plain rows.
 * Drawn with android.graphics in the app's fonts so it looks the same on every phone.
 */
data class ShareScore(val label: String, val value: Int)

data class ShareSpec(
    val test: String,            // "PF Bench", "PF Bench Full", "PF Volume"
    val device: String,
    val chip: String?,
    val system: String? = null,  // kept for the share text; the sheet uses [info]
    val hero: ShareScore,
    val scores: List<ShareScore>,
    val footnote: String,        // version
    val timestamp: Long = System.currentTimeMillis(),
    /** Up to two scores shown big under the hero, like Geekbench's single- and multi-core. */
    val headline: List<ShareScore> = emptyList(),
    val info: com.phonefuturist.labs.device.SystemInfo? = null,
    /** How the run went: date, duration, temperature, charger. */
    val run: List<Pair<String, String>> = emptyList(),
)

object ShareCard {
    private const val W = 1080
    private const val PAD = 56f
    private val page = 0xFFFFFFFF.toInt()
    private val band = 0xFFF1F3F6.toInt()
    private val rule = 0xFFDCE0E5.toInt()
    private val ink = 0xFF14171C.toInt()
    private val muted = 0xFF5F6B76.toInt()
    private val blue = 0xFF075BCF.toInt()

    private class Fonts(private val context: Context) {
        private fun f(id: Int, fallback: Int) = runCatching { ResourcesCompat.getFont(context, id) }.getOrNull() ?: Typeface.create(Typeface.DEFAULT, fallback)
        val regular = f(R.font.inter_regular, Typeface.NORMAL)
        val medium = f(R.font.inter_medium, Typeface.NORMAL)
        val semibold = f(R.font.inter_semibold, Typeface.BOLD)
        val bold = f(R.font.inter_bold, Typeface.BOLD)
        val mono = runCatching { ResourcesCompat.getFont(context, R.font.plex_mono_regular) }.getOrNull() ?: Typeface.MONOSPACE
    }

    private sealed interface Item {
        data class Title(val text: String) : Item
        data class Big(val score: ShareScore, val size: Float) : Item
        data class Line(val text: String) : Item
        data class Section(val title: String) : Item
        data class Row(val label: String, val value: String) : Item
    }

    private fun items(spec: ShareSpec): List<Item> {
        val nf = NumberFormat.getIntegerInstance()
        val out = mutableListOf<Item>()
        out += Item.Title(I18n.t("${spec.test} Result"))
        // One headline score sits as large as the hero (single- and multi-core); two step down.
        out += Item.Big(spec.hero, 124f)
        spec.headline.take(2).forEach { out += Item.Big(it, if (spec.headline.size == 1) 124f else 96f) }
        out += Item.Line(I18n.t("${spec.test} ${spec.footnote} for Android ${spec.info?.abi ?: ""}").trim())

        val shown = (listOf(spec.hero) + spec.headline).map { it.label }.toSet()
        val rest = spec.scores.filter { it.label !in shown }
        if (rest.isNotEmpty()) {
            out += Item.Section(I18n.t("Scores"))
            rest.forEach { out += Item.Row(I18n.t(it.label), nf.format(it.value)) }
        }
        val info = spec.info
        if (info != null) {
            out += Item.Section(I18n.t("System information"))
            info.systemRows().filter { it.first != "Governor" }.forEach { (k, v) -> out += Item.Row(I18n.t(k), v) }
            out += Item.Section(I18n.t("CPU information"))
            info.cpuRows().filter { it.first != "Instruction sets" }.forEach { (k, v) -> out += Item.Row(I18n.t(k), v) }
            info.memoryRows().takeIf { it.isNotEmpty() }?.let { rows ->
                out += Item.Section(I18n.t("Memory"))
                rows.forEach { (k, v) -> out += Item.Row(I18n.t(k), v) }
            }
        } else spec.chip?.let {
            out += Item.Section(I18n.t("System information"))
            out += Item.Row(I18n.t("Model"), spec.device)
            out += Item.Row(I18n.t("Name"), it)
        }
        out += Item.Section(I18n.t("Run details"))
        out += Item.Row(I18n.t("Date"), DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(spec.timestamp)))
        spec.run.forEach { (k, v) -> out += Item.Row(I18n.t(k), I18n.t(v)) }
        return out
    }

    private const val LABEL_W = 0.36f

    private fun rowLayouts(row: Item.Row, f: Fonts): Pair<StaticLayout, StaticLayout> {
        val inner = W - PAD * 2
        val lw = (inner * LABEL_W).toInt() - 16
        val vw = (inner * (1 - LABEL_W)).toInt()
        val l = layout(row.label, paint(30f, muted, f.medium), lw, 2)
        val v = layout(row.value, paint(30f, ink, f.regular), vw, 3)
        return l to v
    }

    private fun height(item: Item, f: Fonts): Float = when (item) {
        is Item.Title -> 128f
        is Item.Big -> item.size + 92f
        is Item.Line -> 104f
        is Item.Section -> 112f
        is Item.Row -> rowLayouts(item, f).let { (l, v) -> maxOf(l.height, v.height) + 44f }
    }

    fun render(context: Context, spec: ShareSpec): Bitmap {
        val f = Fonts(context)
        val list = items(spec)
        val header = 132f
        val footer = 150f
        val total = (header + 24f + list.sumOf { height(it, f).toDouble() }.toFloat() + 24f + footer).toInt()
        val bmp = Bitmap.createBitmap(W, total, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(page)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)

        // Header: brand bar.
        fill.color = blue; c.drawRect(0f, 0f, W.toFloat(), header, fill)
        ContextCompat.getDrawable(context, R.mipmap.ic_launcher)?.let { icon ->
            val top = ((header - 64f) / 2).toInt()
            val clip = Path().apply { addRoundRect(RectF(PAD, top.toFloat(), PAD + 64f, top + 64f), 16f, 16f, Path.Direction.CW) }
            c.save(); c.clipPath(clip); icon.setBounds(PAD.toInt(), top, PAD.toInt() + 64, top + 64); icon.draw(c); c.restore()
        }
        c.drawText("PF Labs", PAD + 84f, header / 2 + 15f, paint(42f, page, f.bold))
        c.drawText("phonefuturist.com/labs", W - PAD, header / 2 + 11f, paint(30f, 0xFFD6E6FF.toInt(), f.medium).apply { textAlign = Paint.Align.RIGHT })

        var y = header + 24f
        var stripe = false
        for (item in list) {
            val h = height(item, f)
            when (item) {
                is Item.Title -> {
                    fill.color = band; c.drawRect(0f, y, W.toFloat(), y + h - 24f, fill)
                    c.drawText(TextUtils.ellipsize(item.text, paint(44f, ink, f.semibold), W - PAD * 2, TextUtils.TruncateAt.END).toString(), PAD, y + 68f, paint(44f, ink, f.semibold))
                }
                is Item.Big -> {
                    val nf = NumberFormat.getIntegerInstance()
                    c.drawText(nf.format(item.score.value), W / 2f, y + item.size, paint(item.size, ink, f.bold).apply { textAlign = Paint.Align.CENTER; letterSpacing = -0.01f })
                    c.drawText(I18n.t(item.score.label), W / 2f, y + item.size + 52f, paint(32f, muted, f.medium).apply { textAlign = Paint.Align.CENTER })
                }
                is Item.Line -> {
                    fill.color = rule; c.drawRect(0f, y + 10f, W.toFloat(), y + 12f, fill)
                    c.drawText(TextUtils.ellipsize(item.text, paint(30f, ink, f.regular), W - PAD * 2, TextUtils.TruncateAt.END).toString(), PAD, y + 66f, paint(30f, ink, f.regular))
                    c.drawRect(0f, y + h - 2f, W.toFloat(), y + h, fill)
                }
                is Item.Section -> {
                    c.drawText(item.title, PAD, y + 76f, paint(42f, ink, f.bold))
                    stripe = false
                }
                is Item.Row -> {
                    fill.color = if (stripe) band else page; c.drawRect(0f, y, W.toFloat(), y + h, fill)
                    fill.color = rule; c.drawRect(0f, y + h - 1.5f, W.toFloat(), y + h, fill)
                    val (l, v) = rowLayouts(item, f)
                    c.save(); c.translate(PAD, y + 22f); l.draw(c); c.restore()
                    c.save(); c.translate(PAD + (W - PAD * 2) * LABEL_W, y + 22f); v.draw(c); c.restore()
                    stripe = !stripe
                }
            }
            y += h
        }

        // Footer.
        fill.color = rule; c.drawRect(0f, total - footer, W.toFloat(), total - footer + 2f, fill)
        c.drawText(I18n.t("Run yours with PF Labs"), PAD, total - footer + 70f, paint(32f, ink, f.semibold))
        c.drawText(I18n.t("The same tests on every Android phone"), PAD, total - footer + 112f, paint(26f, muted, f.regular))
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

    private fun layout(s: String, p: TextPaint, width: Int, maxLines: Int): StaticLayout =
        StaticLayout.Builder.obtain(s, 0, s.length, p, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false).setLineSpacing(4f, 1f).build()
}
