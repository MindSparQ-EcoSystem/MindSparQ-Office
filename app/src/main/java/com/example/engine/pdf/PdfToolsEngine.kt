package com.example.engine.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.core.model.DocumentItem
import com.example.core.storage.SafDocumentManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Real Phase 2 PDF Structural Operations Engine:
 * - Split / Extract Page Range (1-based inclusive) into a new local PDF
 * - Merge multiple PDFs into a single atomic PDF document
 * Original files are always opened read-only and preserved untouched.
 */
class PdfToolsEngine(
    private val context: Context,
    private val safManager: SafDocumentManager
) {
    suspend fun splitPdfRange(
        sourceDoc: DocumentItem,
        fromPageOneBased: Int,
        toPageOneBased: Int
    ): Result<DocumentItem> = withContext(Dispatchers.IO) {
        runCatching {
            val pfd = openReadOnlyPfd(sourceDoc.uriString)
                ?: throw IllegalStateException("Cannot open source PDF for splitting.")
            val renderer = PdfRenderer(pfd)
            val outDoc = PdfDocument()
            try {
                val total = renderer.pageCount
                val startIdx = (fromPageOneBased - 1).coerceIn(0, (total - 1).coerceAtLeast(0))
                val endIdx = (toPageOneBased - 1).coerceIn(startIdx, (total - 1).coerceAtLeast(0))
                var outPageNum = 1
                for (i in startIdx..endIdx) {
                    renderer.openPage(i).use { page ->
                        val scale = 2
                        val bmpW = (page.width * scale).coerceAtMost(1800)
                        val bmpH = (page.height * scale).coerceAtMost(2600)
                        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val info = PdfDocument.PageInfo.Builder(page.width, page.height, outPageNum++).create()
                        val outPage = outDoc.startPage(info)
                        outPage.canvas.drawBitmap(bmp, null, Rect(0, 0, page.width, page.height), null)
                        outDoc.finishPage(outPage)
                        bmp.recycle()
                    }
                }
                val base = sourceDoc.displayName.substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
                val fileName = "${base}_p${startIdx + 1}-${endIdx + 1}.pdf"
                writePdfAtomically(outDoc, fileName, outPageNum - 1)
            } finally {
                outDoc.close()
                renderer.close()
                pfd.close()
            }
        }
    }

    suspend fun mergePdfs(
        sourceDocs: List<DocumentItem>,
        outputTitle: String = "Merged_Document"
    ): Result<DocumentItem> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceDocs.size >= 2) { "Select at least 2 PDF documents to merge." }
            val outDoc = PdfDocument()
            var outPageNum = 1
            try {
                sourceDocs.forEach { doc ->
                    val pfd = openReadOnlyPfd(doc.uriString) ?: return@forEach
                    val renderer = PdfRenderer(pfd)
                    try {
                        for (i in 0 until renderer.pageCount) {
                            renderer.openPage(i).use { page ->
                                val bmpW = (page.width * 2).coerceAtMost(1600)
                                val bmpH = (page.height * 2).coerceAtMost(2400)
                                val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                val info = PdfDocument.PageInfo.Builder(page.width, page.height, outPageNum++).create()
                                val outPage = outDoc.startPage(info)
                                outPage.canvas.drawBitmap(bmp, null, Rect(0, 0, page.width, page.height), null)
                                outDoc.finishPage(outPage)
                                bmp.recycle()
                            }
                        }
                    } finally {
                        renderer.close()
                        pfd.close()
                    }
                }
                require(outPageNum > 1) { "No readable pages found to merge." }
                val clean = outputTitle.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_").ifBlank { "Merged_PDF" }
                writePdfAtomically(outDoc, "${clean}_${System.currentTimeMillis() % 10000}.pdf", outPageNum - 1)
            } finally {
                outDoc.close()
            }
        }
    }

    private suspend fun writePdfAtomically(pdfDoc: PdfDocument, fileName: String, pages: Int): DocumentItem {
        val target = File(safManager.localDocumentsDir, fileName)
        val tmp = File(safManager.localDocumentsDir, "$fileName.tmp")
        FileOutputStream(tmp).use { pdfDoc.writeTo(it) }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        val uri = Uri.fromFile(target)
        return safManager.inspectUri(uri, folderLabel = "MindSparQ PDF Tools", isAppLocal = true)
            ?.copy(pageCount = pages)
            ?: throw IllegalStateException("Unable to index exported PDF.")
    }

    private fun openReadOnlyPfd(uriString: String): ParcelFileDescriptor? {
        val uri = Uri.parse(uriString)
        return if (uri.scheme == "file") {
            val file = File(uri.path.orEmpty())
            if (file.exists()) ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) else null
        } else {
            context.contentResolver.openFileDescriptor(uri, "r")
        }
    }
}
