package com.phonefuturist.labs.bench

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream

/**
 * Document test, part of real work: what a reader or office app does with a long article. Lays the
 * text out on A4 pages (line breaking, hyphenation, justification) in the bundled Inter font,
 * draws every page at 150 dpi, and exports the document as a PDF. Pages are checked for ink so
 * a broken renderer can't post a fast time.
 */
object DocumentTest {
    private const val PAGE_W = 1240   // A4 at 150 dpi
    private const val PAGE_H = 1754
    private const val MARGIN = 120
    const val MAX_PAGES = 14

    /** One document. Returns ms, or -1 when a page came out blank or the PDF is empty. */
    fun run(title: String, body: String, regular: Typeface, bold: Typeface): Double {
        val t0 = System.nanoTime()
        val width = PAGE_W - 2 * MARGIN
        val bodyPaint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { typeface = regular; textSize = 31f; color = Color.rgb(20, 24, 28) }
        val headPaint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { typeface = bold; textSize = 64f; color = Color.BLACK }
        val head = StaticLayout.Builder.obtain(title, 0, title.length, headPaint, width).build()
        val layout = StaticLayout.Builder.obtain(body, 0, body.length, bodyPaint, width)
            .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL)
            .setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
            .setLineSpacing(0f, 1.25f)
            .build()

        // Paginate by whole lines.
        val usable = PAGE_H - 2 * MARGIN
        val pages = mutableListOf<IntRange>()
        var line = 0
        var firstTop = head.height + 48
        while (line < layout.lineCount && pages.size < MAX_PAGES) {
            val startTop = layout.getLineTop(line)
            var end = line
            while (end < layout.lineCount && layout.getLineBottom(end) - startTop <= usable - (if (pages.isEmpty()) firstTop else 0)) end++
            if (end == line) end = line + 1
            pages += line until end
            line = end
        }

        fun drawPage(canvas: Canvas, index: Int) {
            canvas.drawColor(Color.WHITE)
            canvas.save()
            canvas.translate(MARGIN.toFloat(), MARGIN.toFloat())
            var offset = 0f
            if (index == 0) { head.draw(canvas); offset = firstTop.toFloat() }
            val range = pages[index]
            val top = layout.getLineTop(range.first).toFloat()
            canvas.translate(0f, offset - top)
            canvas.clipRect(0f, top, width.toFloat(), layout.getLineBottom(range.last).toFloat())
            layout.draw(canvas)
            canvas.restore()
        }

        val bmp = Bitmap.createBitmap(PAGE_W, PAGE_H, Bitmap.Config.ARGB_8888)
        val row = IntArray(PAGE_W)
        try {
            val canvas = Canvas(bmp)
            for (i in pages.indices) {
                drawPage(canvas, i)
                // Ink check on every 16th row.
                var ink = 0
                var y = MARGIN
                while (y < PAGE_H - MARGIN) {
                    bmp.getPixels(row, 0, PAGE_W, 0, y, PAGE_W, 1)
                    for (px in row) if ((px and 0xFF) < 128) ink++
                    y += 16
                }
                if (ink < 200) return -1.0
            }
        } finally { bmp.recycle() }

        val pdf = PdfDocument()
        val out = ByteArrayOutputStream(1 shl 20)
        try {
            val scale = 595f / PAGE_W
            for (i in pages.indices) {
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
                page.canvas.scale(scale, scale)
                drawPage(page.canvas, i)
                pdf.finishPage(page)
            }
            pdf.writeTo(out)
        } finally { pdf.close() }
        if (out.size() < 10_000) return -1.0
        return (System.nanoTime() - t0) / 1e6
    }

    /** Text for debug builds without the data pack: generated, same length as an article page. */
    fun fallbackText(seed: Int): Pair<String, String> {
        val words = "the phone chip battery display camera signal network memory storage design screen light power test speed heat clock core frame software update market price review result engineer silicon".split(" ")
        var r = seed * 7919 + 13
        val sb = StringBuilder()
        repeat(9000) { i ->
            r = r * 1103515245 + 12345
            sb.append(words[(r ushr 8) % words.size])
            sb.append(if (i % 17 == 16) ". " else if (i % 220 == 219) ".\n\n" else " ")
        }
        return "Document $seed" to sb.toString()
    }
}
