package com.example

import com.example.engine.office.PresentationDeckEngine
import com.example.engine.office.SlideItemModel
import com.example.engine.office.SpreadsheetFormulaEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhaseCAndDTests {

    @Test
    fun phaseC_spreadsheetEngine_evaluatesExpanded35PlusFormulas() {
        val csv = """
            Region,Sales,Status,FormulaCheck
            East,100,OK,"=SUMIF(A2:A5,""East"",B2:B5)"
            West,250,OK,"=COUNTIF(C2:C5,""OK"")"
            East,300,HOLD,"=MEDIAN(B2:B5)"
            North,150,OK,"=XLOOKUP(""North"",A2:A5,B2:B5,""None"")"
            Check1,=ABS(-42),=SQRT(81),"=POWER(2,5)"
            Check2,"=IFERROR(10/0,""Safe"")","=AND(1,1)","=OR(0,1)"
            Check3,"=UPPER(""nepal"")","=LEFT(""MindSparQ"",4)","=LEN(""Office"")"
        """.trimIndent()

        val sheet = SpreadsheetFormulaEngine.parseCsv(csv).sheets.first()

        assertEquals("400", SpreadsheetFormulaEngine.evaluateCell(sheet, 1, 3)) // SUMIF East
        assertEquals("3", SpreadsheetFormulaEngine.evaluateCell(sheet, 2, 3))   // COUNTIF OK
        assertEquals("200", SpreadsheetFormulaEngine.evaluateCell(sheet, 3, 3)) // MEDIAN(100,150,250,300)
        assertEquals("150", SpreadsheetFormulaEngine.evaluateCell(sheet, 4, 3)) // XLOOKUP North
        assertEquals("42", SpreadsheetFormulaEngine.evaluateCell(sheet, 5, 1))  // ABS
        assertEquals("9", SpreadsheetFormulaEngine.evaluateCell(sheet, 5, 2))   // SQRT
        assertEquals("32", SpreadsheetFormulaEngine.evaluateCell(sheet, 5, 3))  // POWER
        assertEquals("Safe", SpreadsheetFormulaEngine.evaluateCell(sheet, 6, 1)) // IFERROR
        assertEquals("TRUE", SpreadsheetFormulaEngine.evaluateCell(sheet, 6, 2)) // AND
        assertEquals("TRUE", SpreadsheetFormulaEngine.evaluateCell(sheet, 6, 3)) // OR
        assertEquals("NEPAL", SpreadsheetFormulaEngine.evaluateCell(sheet, 7, 1)) // UPPER
        assertEquals("Mind", SpreadsheetFormulaEngine.evaluateCell(sheet, 7, 2))  // LEFT
        assertEquals("6", SpreadsheetFormulaEngine.evaluateCell(sheet, 7, 3))     // LEN
    }

    @Test
    fun phaseD_presentationEngine_roundTripsPptxSlidesAndSpeakerNotes() {
        val slides = listOf(
            SlideItemModel(1, "MindSparQ 2026 Vision", "Offline-First AI Office\nनेपाली र English समर्थन", "Open with Nepal market story."),
            SlideItemModel(2, "Revenue Model", "Freemium + Pro Copilot\nEnterprise Licensing", "Explain unit economics.")
        )

        val pptxBytes = PresentationDeckEngine.buildPptxBytes(slides)
        val parsed = PresentationDeckEngine.parsePptx(ByteArrayInputStream(pptxBytes))

        assertEquals(2, parsed.size)
        assertEquals("MindSparQ 2026 Vision", parsed[0].title)
        assertTrue(parsed[0].body.contains("नेपाली र English समर्थन"))
        assertEquals("Open with Nepal market story.", parsed[0].speakerNotes)
        assertEquals("Revenue Model", parsed[1].title)
        assertEquals("Explain unit economics.", parsed[1].speakerNotes)
    }

    @Test
    fun phaseF_templatesStudio_generatesValidWordAndBudgetTemplates() {
        val apaDoc = com.example.engine.office.TemplateStudioCatalog.buildWordTemplate(
            com.example.engine.office.OfficeTemplateKind.APA7_PAPER
        )
        val apaBytes = com.example.engine.office.RichDocxEngine.buildDocxBytes(apaDoc)
        val parsedApa = com.example.engine.office.RichDocxEngine.parseDocx(ByteArrayInputStream(apaBytes))
        assertTrue(parsedApa.toPlainText().contains("Abstract"))

        val nepaliDoc = com.example.engine.office.TemplateStudioCatalog.buildWordTemplate(
            com.example.engine.office.OfficeTemplateKind.NEPALI_APPLICATION
        )
        val nepaliBytes = com.example.engine.office.RichDocxEngine.buildDocxBytes(nepaliDoc)
        val parsedNepali = com.example.engine.office.RichDocxEngine.parseDocx(ByteArrayInputStream(nepaliBytes))
        assertTrue(parsedNepali.toPlainText().contains("निवेदन"))

        val budgetSheet = com.example.engine.office.TemplateStudioCatalog.buildBusinessBudgetWorkbook().sheets.first()
        assertEquals("110000", SpreadsheetFormulaEngine.evaluateCell(budgetSheet, 5, 2)) // Total Planned
        assertEquals("107500", SpreadsheetFormulaEngine.evaluateCell(budgetSheet, 5, 3)) // Total Actual
        assertEquals("36500", SpreadsheetFormulaEngine.evaluateCell(budgetSheet, 6, 3))  // SUMIF Engineering
    }
}
