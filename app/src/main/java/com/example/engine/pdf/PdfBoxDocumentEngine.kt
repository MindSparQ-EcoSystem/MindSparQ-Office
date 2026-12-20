package com.example.engine.pdf

import android.content.Context
import android.graphics.Color
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

data class PdfMetadataSummary(
    val pageCount: Int,
    val isEncrypted: Boolean,
    val title: String,
    val author: String,
    val hasAcroForm: Boolean,
    val formFieldCount: Int
)

/**
 * Clean Phase 2 PDF engine adapter interface for lossless, vector- and text-preserving
 * PDF structural operations, annotations, password unlock, and text extraction.
 */
interface PdfDocumentOperations {
    fun splitRange(
        source: InputStream,
        fromPageOneBased: Int,
        toPageOneBased: Int,
        outputFile: File,
        password: String? = null
    ): Int

    fun mergeDocuments(
        sources: List<InputStream>,
        outputFile: File
    ): Int

    fun applyMarkupAndPageOps(
        source: InputStream,
        snapshot: PdfEditSnapshot,
        outputFile: File,
        password: String? = null
    ): Int

    fun unlockPasswordProtected(
        source: InputStream,
        password: String,
        outputFile: File
    ): Int

    fun extractText(
        source: InputStream,
        password: String? = null,
        startPageOneBased: Int = 1,
        endPageOneBased: Int? = null
    ): String

    fun inspectMetadata(
        source: InputStream,
        password: String? = null
    ): PdfMetadataSummary
}

class PdfInvalidPasswordException(message: String, cause: Throwable? = null) :
    SecurityException(message, cause)

/**
 * Real Apache PDFBox-Android implementation of [PdfDocumentOperations].
 * Preserves selectable/searchable text, vector graphics, embedded fonts, hyperlinks,
 * and native PDF page structure — never rasterizes pages to bitmaps.
 */
class PdfBoxDocumentEngine(
    private val appContext: Context? = null
) : PdfDocumentOperations {

    init {
        ensureInitialized(appContext)
    }

    override fun splitRange(
        source: InputStream,
        fromPageOneBased: Int,
        toPageOneBased: Int,
        outputFile: File,
        password: String?
    ): Int {
        loadDocument(source, password).use { srcDoc ->
            val total = srcDoc.numberOfPages
            require(total > 0) { "Source PDF has zero pages." }
            val startIdx = (fromPageOneBased - 1).coerceIn(0, total - 1)
            val endIdx = (toPageOneBased - 1).coerceIn(startIdx, total - 1)

            PDDocument().use { outDoc ->
                outDoc.isAllSecurityToBeRemoved = true
                for (i in startIdx..endIdx) {
                    outDoc.importPage(srcDoc.getPage(i))
                }
                outDoc.save(outputFile)
                return outDoc.numberOfPages
            }
        }
    }

    override fun mergeDocuments(
        sources: List<InputStream>,
        outputFile: File
    ): Int {
        require(sources.size >= 2) { "Select at least 2 PDF documents to merge." }
        val merger = PDFMergerUtility()
        merger.destinationFileName = outputFile.absolutePath
        sources.forEach { merger.addSource(it) }
        merger.mergeDocuments(null)

        PDDocument.load(outputFile).use { merged ->
            require(merged.numberOfPages > 0) { "Merged PDF contains zero pages." }
            return merged.numberOfPages
        }
    }

    override fun applyMarkupAndPageOps(
        source: InputStream,
        snapshot: PdfEditSnapshot,
        outputFile: File,
        password: String?
    ): Int {
        loadDocument(source, password).use { doc ->
            val originalTotal = doc.numberOfPages
            require(originalTotal > 0) { "Source PDF has zero pages." }
            doc.isAllSecurityToBeRemoved = true

            // Build the final ordered list of pages in-memory from the loaded PDDocument
            // so original /Contents streams, fonts, XObjects, links, and outlines stay intact.
            val survivingIndices = (0 until originalTotal).filter { it !in snapshot.deletedPages }
            require(survivingIndices.isNotEmpty()) { "No pages remained to export." }

            // Collect page object references BEFORE inserting/removing any pages so indices never shift
            val pagesToRemove = snapshot.deletedPages
                .filter { it in 0 until originalTotal }
                .map { doc.getPage(it) }
            val blankInsertionAnchors = survivingIndices
                .filter { it in snapshot.insertedBlankAfterPages }
                .map { doc.getPage(it) }

            // 1. Apply rotations and vector annotations to surviving pages before structural edits
            for (pageIndex in survivingIndices) {
                val page = doc.getPage(pageIndex)
                val deltaRotation = ((snapshot.pageRotations[pageIndex] ?: 0) % 360 + 360) % 360
                if (deltaRotation != 0) {
                    page.rotation = (page.rotation + deltaRotation) % 360
                }
                val annotations = snapshot.annotationsByPage[pageIndex].orEmpty()
                if (annotations.isNotEmpty()) {
                    appendVectorAnnotations(doc, page, annotations)
                }
            }

            // 2. Insert blank pages after their exact surviving anchor page objects
            for (anchorPage in blankInsertionAnchors) {
                val refBox = anchorPage.mediaBox ?: PDRectangle.A4
                val blankPage = PDPage(PDRectangle(refBox.width, refBox.height))
                doc.pages.insertAfter(blankPage, anchorPage)
            }

            // 3. Remove the exact deleted page objects
            pagesToRemove.forEach { doc.removePage(it) }

            require(doc.numberOfPages > 0) { "No pages remained to export." }
            doc.save(outputFile)
            return doc.numberOfPages
        }
    }

    override fun unlockPasswordProtected(
        source: InputStream,
        password: String,
        outputFile: File
    ): Int {
        loadDocument(source, password).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            doc.save(outputFile)
            return doc.numberOfPages
        }
    }

    override fun extractText(
        source: InputStream,
        password: String?,
        startPageOneBased: Int,
        endPageOneBased: Int?
    ): String {
        loadDocument(source, password).use { doc ->
            val stripper = PDFTextStripper().apply {
                startPage = startPageOneBased.coerceAtLeast(1)
                if (endPageOneBased != null) {
                    endPage = endPageOneBased.coerceAtMost(doc.numberOfPages)
                }
            }
            return stripper.getText(doc).orEmpty().trim()
        }
    }

    override fun inspectMetadata(
        source: InputStream,
        password: String?
    ): PdfMetadataSummary {
        loadDocument(source, password).use { doc ->
            val info = doc.documentInformation
            val acroForm = doc.documentCatalog?.acroForm
            val fieldCount = acroForm?.fields?.size ?: 0
            return PdfMetadataSummary(
                pageCount = doc.numberOfPages,
                isEncrypted = doc.isEncrypted,
                title = info?.title.orEmpty(),
                author = info?.author.orEmpty(),
                hasAcroForm = acroForm != null,
                formFieldCount = fieldCount
            )
        }
    }

    private fun loadDocument(source: InputStream, password: String?): PDDocument {
        return try {
            if (password != null) {
                PDDocument.load(source, password)
            } else {
                PDDocument.load(source)
            }
        } catch (e: InvalidPasswordException) {
            throw PdfInvalidPasswordException("PDF is password-protected or password is incorrect.", e)
        }
    }

    /**
     * Appends native PDF vector paths, translucent highlights, selectable text boxes,
     * and standard PDF sticky-note annotations directly onto the page content stream
     * without touching or rasterizing underlying page text or vector graphics.
     */
    private fun appendVectorAnnotations(
        document: PDDocument,
        page: PDPage,
        annotations: List<PdfAnnotation>
    ) {
        val box = page.cropBox ?: page.mediaBox ?: PDRectangle.A4
        val originX = box.lowerLeftX
        val originY = box.lowerLeftY
        val pageW = box.width
        val pageH = box.height

        fun toPdfX(normX: Float): Float = originX + (normX.coerceIn(0f, 1f) * pageW)
        // Android/Compose Y goes top-down [0..1]; PDF Y goes bottom-up [0..pageH]
        fun toPdfY(normY: Float): Float = originY + ((1f - normY.coerceIn(0f, 1f)) * pageH)

        PDPageContentStream(
            document,
            page,
            PDPageContentStream.AppendMode.APPEND,
            true,
            true
        ).use { cs ->
            annotations.forEach { ann ->
                val r = Color.red(ann.colorArgb) / 255f
                val g = Color.green(ann.colorArgb) / 255f
                val b = Color.blue(ann.colorArgb) / 255f

                when (ann) {
                    is PdfAnnotation.Stroke -> {
                        if (ann.points.size >= 2) {
                            cs.saveGraphicsState()
                            val gs = PDExtendedGraphicsState().apply {
                                strokingAlphaConstant = ann.alpha.coerceIn(0.1f, 1f)
                            }
                            cs.setGraphicsStateParameters(gs)
                            cs.setStrokingColor(r, g, b)
                            cs.setLineCapStyle(1) // Round cap
                            cs.setLineJoinStyle(1) // Round join
                            cs.setLineWidth((ann.strokeWidthRatio * pageW).coerceAtLeast(1.2f))

                            val first = ann.points.first()
                            cs.moveTo(toPdfX(first.x), toPdfY(first.y))
                            for (i in 1 until ann.points.size) {
                                val pt = ann.points[i]
                                cs.lineTo(toPdfX(pt.x), toPdfY(pt.y))
                            }
                            cs.stroke()
                            cs.restoreGraphicsState()
                        }
                    }

                    is PdfAnnotation.ShapeRect -> {
                        cs.saveGraphicsState()
                        cs.setStrokingColor(r, g, b)
                        cs.setLineWidth((ann.strokeWidthRatio * pageW).coerceAtLeast(1.5f))
                        val x1 = toPdfX(minOf(ann.startX, ann.endX))
                        val x2 = toPdfX(maxOf(ann.startX, ann.endX))
                        val yTop = toPdfY(minOf(ann.startY, ann.endY))
                        val yBottom = toPdfY(maxOf(ann.startY, ann.endY))
                        cs.addRect(x1, yBottom, (x2 - x1).coerceAtLeast(1f), (yTop - yBottom).coerceAtLeast(1f))
                        cs.stroke()
                        cs.restoreGraphicsState()
                    }

                    is PdfAnnotation.Signature -> {
                        cs.saveGraphicsState()
                        cs.setStrokingColor(r, g, b)
                        cs.setLineCapStyle(1)
                        cs.setLineJoinStyle(1)
                        cs.setLineWidth(2.0f)
                        val sigOriginX = toPdfX(ann.x)
                        val sigTopY = toPdfY(ann.y)
                        val sigW = ann.widthRatio * pageW
                        val sigH = ann.heightRatio * pageH
                        ann.strokes.forEach { stroke ->
                            if (stroke.size >= 2) {
                                cs.moveTo(
                                    sigOriginX + stroke.first().x * sigW,
                                    sigTopY - stroke.first().y * sigH
                                )
                                for (i in 1 until stroke.size) {
                                    cs.lineTo(
                                        sigOriginX + stroke[i].x * sigW,
                                        sigTopY - stroke[i].y * sigH
                                    )
                                }
                                cs.stroke()
                            }
                        }
                        cs.restoreGraphicsState()
                    }

                    is PdfAnnotation.TextBox -> {
                        val sanitizedLines = ann.text
                            .split('\n')
                            .map { sanitizeWinAnsi(it) }
                            .filter { it.isNotEmpty() }
                        if (sanitizedLines.isNotEmpty()) {
                            cs.saveGraphicsState()
                            cs.setNonStrokingColor(r, g, b)
                            val fontSize = ann.fontSizeSp.coerceIn(7f, 48f)
                            cs.beginText()
                            cs.setFont(PDType1Font.HELVETICA, fontSize)
                            cs.setLeading(fontSize * 1.25f)
                            cs.newLineAtOffset(toPdfX(ann.x), toPdfY(ann.y) - fontSize)
                            sanitizedLines.forEachIndexed { lineIdx, line ->
                                if (lineIdx > 0) cs.newLine()
                                cs.showText(line)
                            }
                            cs.endText()
                            cs.restoreGraphicsState()
                        }
                    }

                    is PdfAnnotation.StickyNote -> {
                        val noteX = toPdfX(ann.x)
                        val noteY = toPdfY(ann.y)
                        val pdfNote = PDAnnotationText().apply {
                            name = PDAnnotationText.NAME_COMMENT
                            contents = ann.note
                            titlePopup = "MindSparQ Note"
                            rectangle = PDRectangle(noteX, (noteY - 22f).coerceAtLeast(originY), 22f, 22f)
                        }
                        page.annotations.add(pdfNote)
                    }
                }
            }
        }
    }

    /**
     * Standard PDF Type1 Helvetica supports WinAnsi characters (0x20..0xFF).
     * Filters unsupported control chars cleanly so PDPageContentStream never throws on control bytes.
     */
    private fun sanitizeWinAnsi(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when {
                ch.code in 0x20..0x7E -> sb.append(ch)
                ch.code in 0xA0..0xFF -> sb.append(ch)
                ch == '\t' -> sb.append("    ")
                else -> sb.append('?')
            }
        }
        return sb.toString()
    }

    companion object {
        private val initialized = AtomicBoolean(false)

        fun ensureInitialized(context: Context?) {
            if (context != null && initialized.compareAndSet(false, true)) {
                runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
            }
        }
    }
}
