package com.example

import com.example.engine.office.ParagraphBlockStyle
import com.example.engine.office.RichBlock
import com.example.engine.office.RichDocumentModel
import com.example.engine.office.RichDocxEngine
import com.example.engine.office.RichTextAlign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhaseBRichDocxTests {

    @Test
    fun richDocxEngine_roundTripsHeadingsFormattingColorsAlignmentAndTables() {
        val original = RichDocumentModel(
            title = "Annual Strategy",
            blocks = listOf(
                RichBlock.Paragraph(
                    text = "MindSparQ Annual Strategy 2026",
                    style = ParagraphBlockStyle.TITLE,
                    isBold = true,
                    alignment = RichTextAlign.CENTER,
                    textColorHex = "#1D4ED8"
                ),
                RichBlock.Paragraph(
                    text = "Executive Summary — नेपाली युनिकोड परीक्षण",
                    style = ParagraphBlockStyle.HEADING_1,
                    isBold = true,
                    isItalic = true,
                    isUnderline = true,
                    highlightColorHex = "#FEF08A"
                ),
                RichBlock.Table(
                    rows = listOf(
                        listOf("Region", "Revenue", "Growth"),
                        listOf("Butwal", "450000", "24%"),
                        listOf("Kathmandu", "920000", "31%")
                    )
                )
            )
        )

        val docxBytes = RichDocxEngine.buildDocxBytes(original)
        val parsed = RichDocxEngine.parseDocx(ByteArrayInputStream(docxBytes), "Annual Strategy")

        assertEquals(3, parsed.blocks.size)

        val p0 = parsed.blocks[0] as RichBlock.Paragraph
        assertEquals("MindSparQ Annual Strategy 2026", p0.text)
        assertEquals(ParagraphBlockStyle.TITLE, p0.style)
        assertEquals(RichTextAlign.CENTER, p0.alignment)
        assertEquals("#1D4ED8", p0.textColorHex)
        assertTrue(p0.isBold)

        val p1 = parsed.blocks[1] as RichBlock.Paragraph
        assertTrue(p1.text.contains("नेपाली युनिकोड परीक्षण"))
        assertEquals(ParagraphBlockStyle.HEADING_1, p1.style)
        assertTrue(p1.isItalic)
        assertTrue(p1.isUnderline)
        assertEquals("#FEF08A", p1.highlightColorHex)

        val tbl = parsed.blocks[2] as RichBlock.Table
        assertEquals(3, tbl.rows.size)
        assertEquals("Butwal", tbl.rows[1][0])
        assertEquals("31%", tbl.rows[2][2])
    }

    @Test
    fun richDocxEngine_parsesMarkdownNotesChecklistsAndQuotes() {
        val md = """
            # Meeting Notes
            ## Action Items
            - [x] Fix CSV & PPTX opening
            - [ ] Launch Rich Editor
            - Bullet point
            > Important executive quote
        """.trimIndent()

        val doc = RichDocxEngine.fromPlainOrMarkdown("Notes", md)
        assertEquals(6, doc.blocks.size)
        assertEquals(ParagraphBlockStyle.HEADING_1, (doc.blocks[0] as RichBlock.Paragraph).style)
        assertEquals(ParagraphBlockStyle.HEADING_2, (doc.blocks[1] as RichBlock.Paragraph).style)

        val doneCheck = doc.blocks[2] as RichBlock.Paragraph
        assertEquals(ParagraphBlockStyle.CHECKLIST, doneCheck.style)
        assertTrue(doneCheck.isChecked)

        val todoCheck = doc.blocks[3] as RichBlock.Paragraph
        assertEquals(ParagraphBlockStyle.CHECKLIST, todoCheck.style)
        assertFalse(todoCheck.isChecked)

        assertEquals(ParagraphBlockStyle.BULLET, (doc.blocks[4] as RichBlock.Paragraph).style)
        assertEquals(ParagraphBlockStyle.QUOTE, (doc.blocks[5] as RichBlock.Paragraph).style)
    }
}
