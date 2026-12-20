package com.example

import com.example.core.brand.BrandConfig
import com.example.core.brand.DistributionUpdateManager
import com.example.core.brand.PaymentConfigStatus
import com.example.core.document.FormatDetector
import com.example.core.document.UniversalDocumentRouter
import com.example.core.model.DocumentFormat
import com.example.core.model.DocumentSource
import com.example.core.model.EngineCapability
import com.example.core.model.RouteDestination
import com.example.core.storage.SafDocumentManager
import com.example.engine.ai.OpenRouterCatalogFilter
import com.example.engine.office.DocxOdtRtfEngine
import com.example.engine.office.SpreadsheetFormulaEngine
import com.example.engine.pdf.NormalizedPoint
import com.example.engine.pdf.PdfAnnotation
import com.example.engine.pdf.PdfEditSessionState
import com.example.engine.pdf.PdfMarkupTool
import com.example.ui.interaction.SmartFilenameFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MindSparqCoreTests {

    private val router = UniversalDocumentRouter()

    @Test
    fun formatDetector_detectsPdfByMagicBytesEvenWithWrongExtension() {
        val pdfBytes = "%PDF-1.7\n1 0 obj\n".toByteArray(Charsets.US_ASCII)
        val result = FormatDetector.detect(
            headerBytes = pdfBytes,
            mimeType = "application/octet-stream",
            fileName = "renamed_file.bin"
        )
        assertEquals(DocumentFormat.PDF, result.format)
        assertTrue(result.signatureVerified)
    }

    @Test
    fun formatDetector_detectsDocxXlsxPptxFromZipStructure() {
        val docxBytes = buildMockZip("word/document.xml")
        val xlsxBytes = buildMockZip("xl/workbook.xml")
        val pptxBytes = buildMockZip("ppt/presentation.xml")

        assertEquals(
            DocumentFormat.DOCX,
            FormatDetector.detect(docxBytes, null, "unknown.zip").format
        )
        assertEquals(
            DocumentFormat.XLSX,
            FormatDetector.detect(xlsxBytes, null, "unknown.zip").format
        )
        assertEquals(
            DocumentFormat.PPTX,
            FormatDetector.detect(pptxBytes, null, "unknown.zip").format
        )
    }

    @Test
    fun formatDetector_detectsNepaliUtf8TextDocument() {
        val nepaliBytes = "माइन्डस्पार्क अफिस — स्थानीय-प्रथम कागजात व्यवस्थापन".toByteArray(Charsets.UTF_8)
        val result = FormatDetector.detect(
            headerBytes = nepaliBytes,
            mimeType = "text/markdown",
            fileName = "notes.md"
        )
        assertEquals(DocumentFormat.MARKDOWN, result.format)
        assertTrue(result.signatureVerified)
    }

    @Test
    fun universalRouter_routesAllUniversalEnginesHonestly() {
        val pdfRoute = router.route(sampleSource("pdf1", "Thesis.pdf", DocumentFormat.PDF))
        assertEquals(RouteDestination.NATIVE_PDF_READER, pdfRoute.destination)
        assertTrue(EngineCapability.READ in pdfRoute.capabilities)
        assertTrue(EngineCapability.EDIT in pdfRoute.capabilities)
        assertTrue(EngineCapability.OCR in pdfRoute.capabilities)

        val docxRoute = router.route(sampleSource("docx1", "Report.docx", DocumentFormat.DOCX))
        assertEquals(RouteDestination.NATIVE_TEXT_READER, docxRoute.destination)
        assertTrue(EngineCapability.EDIT in docxRoute.capabilities)

        val xlsxRoute = router.route(sampleSource("xlsx1", "Budget.xlsx", DocumentFormat.XLSX))
        assertEquals(RouteDestination.UNIVERSAL_SPREADSHEET_EDITOR, xlsxRoute.destination)
        assertTrue(EngineCapability.EDIT in xlsxRoute.capabilities)

        val csvRoute = router.route(sampleSource("csv1", "Sales.csv", DocumentFormat.CSV))
        assertEquals(RouteDestination.UNIVERSAL_SPREADSHEET_EDITOR, csvRoute.destination)
        assertTrue(EngineCapability.EDIT in csvRoute.capabilities)

        val pptxRoute = router.route(sampleSource("pptx1", "Pitch.pptx", DocumentFormat.PPTX))
        assertEquals(RouteDestination.UNIVERSAL_SLIDES_EDITOR, pptxRoute.destination)
        assertTrue(EngineCapability.EDIT in pptxRoute.capabilities)

        val zipRoute = router.route(sampleSource("zip1", "Bundle.zip", DocumentFormat.ARCHIVE_ZIP))
        assertEquals(RouteDestination.UNIVERSAL_ARCHIVE_BROWSER, zipRoute.destination)

        val legacyDocRoute = router.route(sampleSource("doc1", "Legacy.doc", DocumentFormat.DOC))
        assertEquals(RouteDestination.NATIVE_TEXT_READER, legacyDocRoute.destination)
        assertTrue(EngineCapability.READ in legacyDocRoute.capabilities)

        val epubRoute = router.route(sampleSource("epub1", "Book.epub", DocumentFormat.EPUB))
        assertEquals(RouteDestination.OFFICE_INSPECTOR_EXTERNAL, epubRoute.destination)
        assertFalse(EngineCapability.EDIT in epubRoute.capabilities)
    }

    @Test
    fun docxEngine_roundTripsEnglishAndNepaliUnicodeContent() {
        val body = "MindSparQ Office Quarterly Report\nनेपाली युनिकोड परीक्षण — बुटवल, रूपन्देही"
        val docxBytes = DocxOdtRtfEngine.buildDocxBytes("Quarterly Report", body)
        val extracted = DocxOdtRtfEngine.extractDocxText(ByteArrayInputStream(docxBytes))

        assertTrue(extracted.contains("MindSparQ Office Quarterly Report"))
        assertTrue(extracted.contains("नेपाली युनिकोड परीक्षण"))
    }

    @Test
    fun spreadsheetFormulaEngine_evaluatesFormulasAndRoundTripsXlsx() {
        val csv = """
            Item,Qty,Price,Total
            Pen,10,25,=B2*C2
            Book,4,150,=B3*C3
            Summary,=SUM(B2:B3),=AVERAGE(C2:C3),=SUM(D2:D3)
            Check,=MIN(B2:B3),=MAX(C2:C3),"=IF(D4>500,""High"",""Low"")"
            Count,=COUNT(B2:B3),"=VLOOKUP(""Book"",A2:C3,3,FALSE)","=INDEX(C2:C3,MATCH(""Pen"",A2:A3,0))"
        """.trimIndent()

        val wb = SpreadsheetFormulaEngine.parseCsv(csv)
        val sheet = wb.sheets.first()

        assertEquals("250", SpreadsheetFormulaEngine.evaluateCell(sheet, 1, 3))
        assertEquals("600", SpreadsheetFormulaEngine.evaluateCell(sheet, 2, 3))
        assertEquals("14", SpreadsheetFormulaEngine.evaluateCell(sheet, 3, 1))
        assertEquals("87.5", SpreadsheetFormulaEngine.evaluateCell(sheet, 3, 2))
        assertEquals("850", SpreadsheetFormulaEngine.evaluateCell(sheet, 3, 3))
        assertEquals("4", SpreadsheetFormulaEngine.evaluateCell(sheet, 4, 1))
        assertEquals("150", SpreadsheetFormulaEngine.evaluateCell(sheet, 4, 2))
        assertEquals("High", SpreadsheetFormulaEngine.evaluateCell(sheet, 4, 3))
        assertEquals("2", SpreadsheetFormulaEngine.evaluateCell(sheet, 5, 1))
        assertEquals("150", SpreadsheetFormulaEngine.evaluateCell(sheet, 5, 2))
        assertEquals("25", SpreadsheetFormulaEngine.evaluateCell(sheet, 5, 3))

        val xlsxBytes = SpreadsheetFormulaEngine.buildXlsxBytes(wb)
        val parsedXlsx = SpreadsheetFormulaEngine.parseXlsx(ByteArrayInputStream(xlsxBytes))
        assertEquals("Pen", parsedXlsx.sheets.first().rows[1][0])
        assertEquals("=SUM(D2:D3)", parsedXlsx.sheets.first().rows[3][3])
    }

    @Test
    fun openRouterCatalogFilter_identifiesFreeOssModelsAndDailyRefresh() {
        assertTrue(OpenRouterCatalogFilter.isFreeModel("deepseek/deepseek-r1:free", null, null))
        assertTrue(OpenRouterCatalogFilter.isFreeModel("qwen/qwen3-32b", "0", "0.0"))
        assertFalse(OpenRouterCatalogFilter.isFreeModel("openai/gpt-4o", "0.000005", "0.000015"))
        assertTrue(OpenRouterCatalogFilter.isOpenSourceFamily("meta-llama/llama-3.3-70b-instruct:free"))

        val now = 200_000_000L
        assertTrue(OpenRouterCatalogFilter.isDailyRefreshDue(0L, now))
        assertFalse(OpenRouterCatalogFilter.isDailyRefreshDue(now - 3_600_000L, now))
        assertTrue(OpenRouterCatalogFilter.isDailyRefreshDue(now - (25L * 60 * 60 * 1000), now))
        assertEquals("AIzaS••••••7890", OpenRouterCatalogFilter.maskApiKey("AIzaSyDummyKey1234567890"))
    }

    @Test
    fun smartFilenameFormatter_preservesExtensionWithMiddleEllipsis() {
        val longName = "MindSparQ_Annual_Financial_Audit_Report_2026_Final.pdf"
        val formatted = SmartFilenameFormatter.formatMiddleEllipsis(longName, maxChars = 24)
        assertTrue(formatted.length <= 24)
        assertTrue(formatted.endsWith(".pdf"))
        assertTrue(formatted.contains("…"))
    }

    @Test
    fun brandConfig_andUpdateChecksum_stayCompliantAndHonest() {
        val brand = BrandConfig.current
        assertEquals("MindSparQ Education and Technology", brand.organizationName)
        assertEquals("Samay Budhathoki Chhetri", brand.founderAndCeo)
        assertTrue(brand.channels.any { it.id == "website" && it.url.contains("mindsparqeducation.com.np") })
        assertTrue(brand.channels.any { it.id == "whatsapp" && it.url.contains("9779857058666") })
        assertTrue(brand.paymentMethods.all { it.status == PaymentConfigStatus.CONFIGURATION_PENDING })

        val sha = DistributionUpdateManager.computeSha256Hex("MindSparQ".toByteArray(Charsets.UTF_8))
        assertEquals(64, sha.length)
    }

    @Test
    fun pdfEditSessionState_handlesAnnotationsUndoRedoRotationAndDeleteProtection() {
        var session = PdfEditSessionState(isEditMode = true)
        val stroke = PdfAnnotation.Stroke(
            id = "s1",
            tool = PdfMarkupTool.DRAW,
            points = listOf(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.5f, 0.5f)),
            colorArgb = 0xFF1D4ED8.toInt(),
            strokeWidthRatio = 0.005f
        )

        session = session.addAnnotation(0, stroke)
        assertEquals(1, session.annotationsForPage(0).size)
        assertTrue(session.canUndo)

        session = session.rotatePage90(0)
        assertEquals(90, session.rotationForPage(0))

        session = session.toggleInsertBlankAfter(0)
        assertTrue(0 in session.current.insertedBlankAfterPages)

        // Single-page PDF must never delete its last remaining page
        val protectedSingle = session.toggleDeletePage(0, totalPages = 1)
        assertTrue(protectedSingle.current.deletedPages.isEmpty())

        // Multi-page PDF allows deleting page 1
        session = session.toggleDeletePage(1, totalPages = 3)
        assertTrue(1 in session.current.deletedPages)

        session = session.undo()
        assertFalse(1 in session.current.deletedPages)
        assertTrue(session.canRedo)

        session = session.redo()
        assertTrue(1 in session.current.deletedPages)
    }

    @Test
    fun stableIdForUri_isDeterministic() {
        val uri = "content://com.android.externalstorage.documents/document/primary%3AThesis.pdf"
        val first = SafDocumentManager.stableIdForUri(uri)
        val second = SafDocumentManager.stableIdForUri(uri)
        assertEquals(first, second)
        assertEquals(24, first.length)
    }

    private fun sampleSource(id: String, name: String, format: DocumentFormat) = DocumentSource(
        id = id,
        uriString = "content://doc/$id",
        displayName = name,
        mimeType = format.primaryMimeType,
        format = format,
        signatureVerified = true,
        signatureDetail = "Verified $format",
        sizeBytes = 2048
    )

    private fun buildMockZip(entryName: String): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry(entryName))
            zos.write("<xml/>".toByteArray())
            zos.closeEntry()
        }
        return baos.toByteArray()
    }
}
