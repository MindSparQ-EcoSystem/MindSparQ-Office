package com.example.engine.pdf

import android.content.Context
import android.net.Uri
import com.example.core.model.DocumentItem
import com.example.core.storage.SafDocumentManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/**
 * Phase 2 Vector & Text-Preserving PDF Structural Operations Engine powered by Apache PDFBox-Android:
 * - Split / Extract Page Range (1-based inclusive) without rasterizing text or vector graphics
 * - Merge multiple PDFs atomically while preserving selectable text, fonts, and hyperlinks
 * - Unlock password-protected PDFs into a local working copy
 * - Extract searchable text directly from PDF pages
 * Original files are always opened read-only and preserved untouched.
 */
class PdfToolsEngine(
    private val context: Context,
    private val safManager: SafDocumentManager,
    private val pdfOps: PdfDocumentOperations = PdfBoxDocumentEngine(context)
) {
    suspend fun splitPdfRange(
        sourceDoc: DocumentItem,
        fromPageOneBased: Int,
        toPageOneBased: Int,
        password: String? = null
    ): Result<DocumentItem> = withContext(Dispatchers.IO) {
        runCatching {
            val base = sourceDoc.displayName.substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
                .ifBlank { "Document" }
            val startLabel = fromPageOneBased.coerceAtLeast(1)
            val endLabel = toPageOneBased.coerceAtLeast(startLabel)
            val fileName = "${base}_p${startLabel}-${endLabel}.pdf"

            writePdfAtomically(fileName, folderLabel = "MindSparQ PDF Tools") { tmpFile ->
                openReadOnlyStream(sourceDoc.uriString)?.use { input ->
                    pdfOps.splitRange(input, fromPageOneBased, toPageOneBased, tmpFile, password)
                } ?: throw IllegalStateException("Cannot open source PDF for splitting.")
            }
        }
    }

    suspend fun mergePdfs(
        sourceDocs: List<DocumentItem>,
        outputTitle: String = "Merged_Document"
    ): Result<DocumentItem> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceDocs.size >= 2) { "Select at least 2 PDF documents to merge." }
            val clean = outputTitle.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_").ifBlank { "Merged_PDF" }
            val fileName = "${clean}_${System.currentTimeMillis() % 10000}.pdf"

            writePdfAtomically(fileName, folderLabel = "MindSparQ PDF Tools") { tmpFile ->
                val streams = mutableListOf<InputStream>()
                try {
                    sourceDocs.forEach { doc ->
                        openReadOnlyStream(doc.uriString)?.let { streams.add(it) }
                    }
                    require(streams.size >= 2) { "At least 2 readable PDF documents are required to merge." }
                    pdfOps.mergeDocuments(streams, tmpFile)
                } finally {
                    streams.forEach { runCatching { it.close() } }
                }
            }
        }
    }

    suspend fun unlockPasswordPdf(
        sourceDoc: DocumentItem,
        password: String
    ): Result<DocumentItem> = withContext(Dispatchers.IO) {
        runCatching {
            val base = sourceDoc.displayName.substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
                .ifBlank { "Document" }
            val fileName = "${base}_unlocked.pdf"

            writePdfAtomically(fileName, folderLabel = "MindSparQ Unlocked PDFs") { tmpFile ->
                openReadOnlyStream(sourceDoc.uriString)?.use { input ->
                    pdfOps.unlockPasswordProtected(input, password, tmpFile)
                } ?: throw IllegalStateException("Cannot open password-protected PDF.")
            }
        }
    }

    suspend fun extractPdfText(
        sourceDoc: DocumentItem,
        password: String? = null,
        startPageOneBased: Int = 1,
        endPageOneBased: Int? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            openReadOnlyStream(sourceDoc.uriString)?.use { input ->
                pdfOps.extractText(input, password, startPageOneBased, endPageOneBased)
            } ?: throw IllegalStateException("Cannot open PDF for text extraction.")
        }
    }

    private suspend fun writePdfAtomically(
        fileName: String,
        folderLabel: String,
        writer: (File) -> Int
    ): DocumentItem {
        val target = File(safManager.localDocumentsDir, fileName)
        val tmp = File(safManager.localDocumentsDir, "$fileName.tmp")
        try {
            val pages = writer(tmp)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            val uri = Uri.fromFile(target)
            return safManager.inspectUri(uri, folderLabel = folderLabel, isAppLocal = true)
                ?.copy(pageCount = pages)
                ?: throw IllegalStateException("Unable to index exported PDF.")
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun openReadOnlyStream(uriString: String): InputStream? {
        val uri = Uri.parse(uriString)
        return safManager.openInputStream(uri)
    }
}
