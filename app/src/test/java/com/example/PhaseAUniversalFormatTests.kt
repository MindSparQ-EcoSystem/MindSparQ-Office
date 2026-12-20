package com.example

import com.example.core.document.FormatDetector
import com.example.core.document.UniversalDocumentRouter
import com.example.core.model.DocumentFormat
import com.example.core.model.DocumentSource
import com.example.core.model.RouteDestination
import com.example.engine.office.LegacyOle2OfficeReader
import com.example.engine.office.PresentationDeckEngine
import com.example.engine.office.SpreadsheetFormulaEngine
import com.example.engine.office.SpssSavReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhaseAUniversalFormatTests {

    private val router = UniversalDocumentRouter()

    @Test
    fun formatDetector_detectsCsvEvenWhenAndroidReportsMsExcelMime() {
        val csvWithBom = "\uFEFFName,Sales\nButwal,4500\nKathmandu,9200".toByteArray(Charsets.UTF_8)
        val detected = FormatDetector.detect(
            headerBytes = csvWithBom,
            mimeType = "application/vnd.ms-excel",
            fileName = "monthly_sales.csv"
        )
        assertEquals(DocumentFormat.CSV, detected.format)

        val wb = SpreadsheetFormulaEngine.parseCsv(String(csvWithBom, Charsets.UTF_8))
        assertEquals("Name", wb.sheets.first().rows[0][0])
        assertEquals("Butwal", wb.sheets.first().rows[1][0])
        assertEquals("9200", wb.sheets.first().rows[2][1])
    }

    @Test
    fun pptxParser_handlesLargeDeckExceeding120EntriesAndGroupsParagraphs() {
        val entries = linkedMapOf<String, ByteArray>()
        // Simulate 140 media/layout entries (exceeding old 120-entry limit)
        for (i in 1..140) {
            entries["ppt/media/image$i.png"] = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        }
        entries["ppt/slides/slide1.xml"] = """
            <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                   xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
              <p:cSld><p:spTree><p:sp><p:txBody>
                <a:p><a:r><a:t>MindSparQ </a:t></a:r><a:r><a:t>Executive Deck</a:t></a:r></a:p>
                <a:p><a:r><a:t>Point 1: Offline-First</a:t></a:r></a:p>
              </p:txBody></p:sp></p:spTree></p:cSld>
            </p:sld>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val zipBytes = buildZipBytes(entries)
        val slides = PresentationDeckEngine.parsePptx(ByteArrayInputStream(zipBytes))
        assertEquals(1, slides.size)
        assertEquals("MindSparQ Executive Deck", slides[0].title)
        assertTrue(slides[0].body.contains("Point 1: Offline-First"))
    }

    @Test
    fun xlsxParser_readsRealSheetNamesAndHandlesOmittedCellRef() {
        val entries = linkedMapOf(
            "xl/workbook.xml" to """
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheets>
                    <sheet name="Revenue 2026" sheetId="1"/>
                    <sheet name="Expenses" sheetId="2"/>
                  </sheets>
                </workbook>
            """.trimIndent().toByteArray(Charsets.UTF_8),
            "xl/worksheets/sheet1.xml" to """
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1"><c t="inlineStr"><is><t>Quarter</t></is></c><c t="inlineStr"><is><t>Amount</t></is></c></row>
                    <row r="2"><c t="inlineStr"><is><t>Q1</t></is></c><c><v>12500</v></c></row>
                  </sheetData>
                </worksheet>
            """.trimIndent().toByteArray(Charsets.UTF_8),
            "xl/worksheets/sheet2.xml" to """
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1"><c r="A1" t="b"><v>1</v></c></row>
                  </sheetData>
                </worksheet>
            """.trimIndent().toByteArray(Charsets.UTF_8)
        )

        val wb = SpreadsheetFormulaEngine.parseXlsx(ByteArrayInputStream(buildZipBytes(entries)))
        assertEquals(2, wb.sheets.size)
        assertEquals("Revenue 2026", wb.sheets[0].name)
        assertEquals("Expenses", wb.sheets[1].name)
        assertEquals("Quarter", wb.sheets[0].rows[0][0])
        assertEquals("12500", wb.sheets[0].rows[1][1])
        assertEquals("TRUE", wb.sheets[1].rows[0][0])
    }

    @Test
    fun spssSav_isDetectedRoutedAndParsedIntoWorkbook() {
        val savBytes = buildMinimalSavFile()
        val detected = FormatDetector.detect(savBytes, "application/octet-stream", "survey.sav")
        assertEquals(DocumentFormat.SAV, detected.format)
        assertTrue(detected.signatureVerified)

        val route = router.route(
            DocumentSource("s1", "content://s1", "survey.sav", "application/octet-stream", DocumentFormat.SAV, true, "", savBytes.size.toLong())
        )
        assertEquals(RouteDestination.UNIVERSAL_SPREADSHEET_EDITOR, route.destination)

        val wb = SpssSavReader.parseSav(ByteArrayInputStream(savBytes))
        assertTrue(wb.sheets.any { it.name == "Data" })
        val dataSheet = wb.sheets.first { it.name == "Data" }
        assertEquals("AGE", dataSheet.rows[0][0])
        assertEquals("28", dataSheet.rows[1][0])
    }

    @Test
    fun legacyOfficeFormats_routeInAppAndPptAtomsParse() {
        val xlsRoute = router.route(DocumentSource("x1", "content://x1", "old.xls", "application/vnd.ms-excel", DocumentFormat.XLS, true, "", 512))
        val pptRoute = router.route(DocumentSource("p1", "content://p1", "old.ppt", "application/vnd.ms-powerpoint", DocumentFormat.PPT, true, "", 512))
        assertEquals(RouteDestination.UNIVERSAL_SPREADSHEET_EDITOR, xlsRoute.destination)
        assertEquals(RouteDestination.UNIVERSAL_SLIDES_EDITOR, pptRoute.destination)

        // Synthetic PPT TextCharsAtom (0x0FA0) payload
        val textBytes = "Legacy Slide Title".toByteArray(Charsets.UTF_16LE)
        val atom = ByteBuffer.allocate(8 + textBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(0) // recVer = 0
            .putShort(0x0FA0.toShort())
            .putInt(textBytes.size)
            .put(textBytes)
            .array()
        val slides = LegacyOle2OfficeReader.parsePpt(ByteArrayInputStream(atom))
        assertEquals(1, slides.size)
        assertEquals("Legacy Slide Title", slides[0].title)
    }

    private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun buildMinimalSavFile(): ByteArray {
        val baos = ByteArrayOutputStream()
        // 176-byte SPSS header
        val header = ByteBuffer.allocate(176).order(ByteOrder.LITTLE_ENDIAN)
        header.put("\$FL2".toByteArray(Charsets.US_ASCII))
        header.put("MindSparQ Test SPSS File".padEnd(60, ' ').toByteArray(Charsets.ISO_8859_1))
        header.putInt(64, 2) // layout_code
        header.putInt(68, 1) // nominal_case_size
        header.putInt(72, 0) // uncompressed
        header.putInt(80, 1) // ncases = 1
        header.putDouble(84, 100.0) // bias
        baos.write(header.array())

        // Variable Record (recType = 2): numeric variable "AGE"
        val varRec = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        varRec.putInt(2) // recType
        varRec.putInt(0) // type = numeric
        varRec.putInt(0) // has_var_label = 0
        varRec.putInt(0) // n_missing = 0
        varRec.putInt(0) // print
        varRec.putInt(0) // write
        varRec.put("AGE     ".toByteArray(Charsets.ISO_8859_1))
        baos.write(varRec.array())

        // Dictionary termination (recType = 999 + filler 0)
        val term = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(999).putInt(0)
        baos.write(term.array())

        // 1 uncompressed case: AGE = 28.0
        val caseBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putDouble(28.0)
        baos.write(caseBuf.array())
        return baos.toByteArray()
    }
}
