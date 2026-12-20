package com.example.engine.pdf

import android.net.Uri
import com.example.core.model.DocumentFormat
import com.example.core.model.DocumentItem
import com.example.core.storage.SafDocumentManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Phase 2 Vector & Text-Preserving PDF Markup & Structural Export Engine powered by Apache PDFBox-Android.
 * Appends vector ink strokes, translucent highlights, selectable text boxes, native PDF sticky notes,
 * vector rectangles, handwritten vector signatures, native PDF page rotations, blank page insertions,
 * and page exclusions directly to a new atomic copy — preserving selectable text, vector graphics,
 * hyperlinks, and the original file untouched.
 */
class PdfMarkupEngine(
    @Suppress("unused") private val pdfEngine: AndroidPdfEngine,
    private val safManager: SafDocumentManager,
    private val pdfOps: PdfDocumentOperations = PdfBoxDocumentEngine()
) {
    suspend fun exportAnnotatedPdf(
        sourceDocument: DocumentItem,
        @Suppress("UNUSED_PARAMETER") totalPages: Int,
        snapshot: PdfEditSnapshot,
        outputFileName: String? = null,
        password: String? = null
    ): Result<DocumentItem> = withContext(Dispatchers.IO) {
        runCatching {
            val baseName = sourceDocument.displayName.substringBeforeLast('.')
            val rawName = outputFileName?.takeIf { it.isNotBlank() } ?: "${baseName}_edited.pdf"
            val safeName = if (rawName.lowercase().endsWith(".pdf")) rawName else "$rawName.pdf"
            val targetFile = uniqueFile(safManager.localDocumentsDir, safeName)
            val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")

            try {
                val sourceUri = Uri.parse(sourceDocument.uriString)
                val writtenPageCount = safManager.openInputStream(sourceUri)?.use { input ->
                    pdfOps.applyMarkupAndPageOps(input, snapshot, tempFile, password)
                } ?: throw IllegalStateException("Cannot open source PDF for markup export.")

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
                    signatureDetail = "Verified %PDF- · Vector-Preserving MindSparQ Markup"
                )
            } finally {
                if (tempFile.exists()) tempFile.delete()
            }
        }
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
