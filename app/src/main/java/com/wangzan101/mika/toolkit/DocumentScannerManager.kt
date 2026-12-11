package com.wangzan101.mika.toolkit

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.phone.a11y.PhoneOcr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cam-to-Notes & PDF Scanner: runs on-device ML Kit [PhoneOcr] on photos/gallery scans and exports
 * clean formatted A4 PDFs directly to `Download/MikaScans/` or saves notes directly to Obsidian.
 */
class DocumentScannerManager(private val app: MikaApp) {
    suspend fun ocrImageUri(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val raw = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: return@withContext ""
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@withContext ""
        val lines = runCatching { PhoneOcr.read(bmp.copy(Bitmap.Config.ARGB_8888, false)) }.getOrDefault(emptyList())
        if (!bmp.isRecycled) bmp.recycle()
        lines.joinToString("\n") { it.text }
    }

    suspend fun exportTextToPdf(
        context: Context,
        title: String,
        body: String,
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = title.trim().ifEmpty {
                "Scan_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}"
            }.replace(Regex("""[\\/:*?"<>|]+"""), "_")
            val fileName = if (cleanTitle.endsWith(".pdf", true)) cleanTitle else "$cleanTitle.pdf"

            val doc = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val margin = 44f
            val contentWidth = (pageWidth - (margin * 2)).toInt()

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 18f
                isFakeBoldText = true
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 11.5f
            }

            val fullText = body.trim().ifEmpty { "(Empty scan)" }
            val layout = StaticLayout.Builder.obtain(fullText, 0, fullText.length, bodyPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2.5f, 1.15f)
                .build()

            var pageIndex = 1
            var lineCursor = 0
            while (lineCursor < layout.lineCount) {
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex).create()
                val page = doc.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                var yOffset = margin
                if (pageIndex == 1) {
                    canvas.drawText(cleanTitle, margin, yOffset + 16f, titlePaint)
                    yOffset += 36f
                }

                val availHeight = pageHeight - yOffset - margin
                val topPixel = layout.getLineTop(lineCursor)
                var endLine = lineCursor
                while (endLine < layout.lineCount && (layout.getLineBottom(endLine) - topPixel) <= availHeight) {
                    endLine++
                }
                if (endLine == lineCursor) endLine++ // ensure forward progress on giant lines

                canvas.save()
                canvas.translate(margin, yOffset - topPixel)
                canvas.clipRect(0f, topPixel.toFloat(), contentWidth.toFloat(), layout.getLineBottom(endLine - 1).toFloat())
                layout.draw(canvas)
                canvas.restore()

                doc.finishPage(page)
                lineCursor = endLine
                pageIndex++
            }

            val relativeDir = "${Environment.DIRECTORY_DOWNLOADS}/MikaScans"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, relativeDir)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val cr = context.contentResolver
            val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Cannot create PDF file in Downloads")
            try {
                cr.openOutputStream(uri)?.use { out -> doc.writeTo(out) }
                cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } finally {
                doc.close()
            }
            fileName to "/storage/emulated/0/$relativeDir/$fileName"
        }
    }

    suspend fun saveToObsidian(title: String, body: String): Result<String> {
        val text = if (title.isBlank()) body else "### $title\n\n$body"
        return app.obsidian.quickCapture(text, tag = "Scan")
    }
}
