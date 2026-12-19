package com.example.engine.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.core.model.DocumentFormat
import com.example.core.model.DocumentItem
import com.example.core.storage.SafDocumentManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Real PDF markup & structural export engine powered by Android PdfRenderer + PdfDocument.
 * Composites freehand ink, highlights, underlines, strikethroughs, Nepali/English text overlays,
 * sticky note markers, shapes, handwritten signatures, page rotations, blank page insertions,
 * and page exclusions into a brand-new atomic PDF file — preserving the original file untouched.
 */
class PdfMarkupEngine(
    private val pdfEngine: AndroidPdfEngine,
    private val safManager: SafDocumentManager
) {
    suspend fun exportAnnotatedPdf(
        sourceDocument: DocumentItem,
        totalPages: Int,
        snapshot: PdfEditSnapshot,
        outputFileName: String? = null
    ): Result<DocumentItem> = withContext(Dispatchers.IO) {
        runCatching {
            val baseName = sourceDocument.displayName.substringBeforeLast('.')
            val rawName = outputFileName?.takeIf { it.isNotBlank() } ?: "${baseName}_edited.pdf"
            val safeName = if (rawName.lowercase().endsWith(".pdf")) rawName else "$rawName.pdf"
            val targetFile = uniqueFile(safManager.localDocumentsDir, safeName)
            val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")

            val outDoc = PdfDocument()
            var writtenPageCount = 0
            try {
                for (pageIndex in 0 until totalPages) {
                    if (pageIndex in snapshot.deletedPages) continue

                    val rendered = pdfEngine.renderPage(
                        pageIndex = pageIndex,
                        targetWidthPx = 1190, // Crisp ~144 DPI A4 output while memory-safe
                        isThumbnail = false
                    ) ?: continue

                    val rotation = ((snapshot.pageRotations[pageIndex] ?: 0) % 360 + 360) % 360
                    val rotatedBitmap = if (rotation != 0) rotateBitmap(rendered, rotation) else rendered

                    val pageW = 595
                    val pageH = ((pageW.toFloat() * rotatedBitmap.height) / rotatedBitmap.width.coerceAtLeast(1))
                        .toInt()
                        .coerceIn(420, 1100)

                    writtenPageCount++
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, writtenPageCount).create()
                    val page = outDoc.startPage(pageInfo)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    canvas.drawBitmap(rotatedBitmap, null, Rect(0, 0, pageW, pageH), null)

                    // Composite all annotations belonging to this page
                    val annotations = snapshot.annotationsByPage[pageIndex].orEmpty()
                    drawAnnotationsOnCanvas(canvas, pageW.toFloat(), pageH.toFloat(), annotations)

                    outDoc.finishPage(page)
                    if (rotatedBitmap !== rendered) {
                        rotatedBitmap.recycle()
                    }

                    if (pageIndex in snapshot.insertedBlankAfterPages) {
                        writtenPageCount++
                        val blankInfo = PdfDocument.PageInfo.Builder(595, 842, writtenPageCount).create()
                        val blankPage = outDoc.startPage(blankInfo)
                        blankPage.canvas.drawColor(Color.WHITE)
                        outDoc.finishPage(blankPage)
                    }
                }

                if (writtenPageCount == 0) {
                    throw IllegalStateException("No pages remained to export.")
                }

                // Atomic write: temp -> target
                FileOutputStream(tempFile).use { outDoc.writeTo(it) }
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                val uri = Uri.fromFile(targetFile)
                DocumentItem(
                    id = SafDocumentManager.stableIdForUri(uri.toString()),
                    uriString = uri.toString(),
                    displayName = targetFile.name,
                    mimeType = "application/pdf",
                    format = DocumentFormat.PDF,
                    sizeBytes = targetFile.length(),
                    lastModified = targetFile.lastModified(),
                    lastOpenedAt = System.currentTimeMillis(),
                    isFavorite = false,
                    pageCount = writtenPageCount,
                    isAppLocal = true,
                    folderLabel = "MindSparQ Edited",
                    signatureDetail = "Verified %PDF- · Exported with MindSparQ Markup"
                )
            } finally {
                outDoc.close()
                if (tempFile.exists()) tempFile.delete()
            }
        }
    }

    private fun drawAnnotationsOnCanvas(
        canvas: Canvas,
        width: Float,
        height: Float,
        annotations: List<PdfAnnotation>
    ) {
        annotations.forEachIndexed { idx, ann ->
            when (ann) {
                is PdfAnnotation.Stroke -> {
                    if (ann.points.size >= 2) {
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = ann.colorArgb
                            alpha = (ann.alpha * 255f).toInt().coerceIn(25, 255)
                            style = Paint.Style.STROKE
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                            strokeWidth = (ann.strokeWidthRatio * width).coerceAtLeast(1.5f)
                        }
                        val path = Path()
                        val first = ann.points.first()
                        path.moveTo(first.x * width, first.y * height)
                        for (i in 1 until ann.points.size) {
                            val pt = ann.points[i]
                            path.lineTo(pt.x * width, pt.y * height)
                        }
                        canvas.drawPath(path, paint)
                    }
                }

                is PdfAnnotation.TextBox -> {
                    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ann.colorArgb
                        textSize = ann.fontSizeSp
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                    }
                    val maxW = ((1f - ann.x).coerceAtLeast(0.25f) * width).toInt().coerceAtLeast(120)
                    val layout = StaticLayout.Builder
                        .obtain(ann.text, 0, ann.text.length, tp, maxW)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .build()
                    canvas.save()
                    canvas.translate(ann.x * width, ann.y * height)
                    layout.draw(canvas)
                    canvas.restore()
                }

                is PdfAnnotation.StickyNote -> {
                    val cx = ann.x * width
                    val cy = ann.y * height
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#FEF3C7")
                        style = Paint.Style.FILL
                    }
                    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ann.colorArgb
                        style = Paint.Style.STROKE
                        strokeWidth = 1.5f
                    }
                    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#78350F")
                        textSize = 9.5f
                    }
                    val boxW = 140f.coerceAtMost(width - cx - 12f).coerceAtLeast(90f)
                    val layout = StaticLayout.Builder
                        .obtain("Note ${idx + 1}: ${ann.note}", 0, "Note ${idx + 1}: ${ann.note}".length, tp, (boxW - 12f).toInt())
                        .build()
                    val rect = RectF(cx, cy, cx + boxW, cy + layout.height + 12f)
                    canvas.drawRoundRect(rect, 6f, 6f, bgPaint)
                    canvas.drawRoundRect(rect, 6f, 6f, borderPaint)
                    canvas.save()
                    canvas.translate(cx + 6f, cy + 6f)
                    layout.draw(canvas)
                    canvas.restore()
                }

                is PdfAnnotation.ShapeRect -> {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ann.colorArgb
                        style = Paint.Style.STROKE
                        strokeWidth = (ann.strokeWidthRatio * width).coerceAtLeast(1.8f)
                    }
                    val rect = RectF(
                        minOf(ann.startX, ann.endX) * width,
                        minOf(ann.startY, ann.endY) * height,
                        maxOf(ann.startX, ann.endX) * width,
                        maxOf(ann.startY, ann.endY) * height
                    )
                    canvas.drawRoundRect(rect, 4f, 4f, paint)
                }

                is PdfAnnotation.Signature -> {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ann.colorArgb
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                        strokeWidth = 2.2f
                    }
                    val originX = ann.x * width
                    val originY = ann.y * height
                    val boxW = ann.widthRatio * width
                    val boxH = ann.heightRatio * height
                    ann.strokes.forEach { stroke ->
                        if (stroke.size >= 2) {
                            val path = Path()
                            path.moveTo(originX + stroke.first().x * boxW, originY + stroke.first().y * boxH)
                            for (i in 1 until stroke.size) {
                                path.lineTo(originX + stroke[i].x * boxW, originY + stroke[i].y * boxH)
                            }
                            canvas.drawPath(path, paint)
                        }
                    }
                }
            }
        }
    }

    private fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "pdf")
        var idx = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$idx.$ext")
            idx++
        }
        return candidate
    }
}
