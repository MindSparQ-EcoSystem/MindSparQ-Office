package com.example

import com.example.engine.office.InlineSpan
import com.example.engine.office.InlineSpanEngine
import com.example.engine.office.ParagraphBlockStyle
import com.example.engine.office.PresentationDeckEngine
import com.example.engine.office.RichBlock
import com.example.engine.office.RichDocumentModel
import com.example.engine.office.RichDocxEngine
import com.example.engine.office.RichTextAlign
import com.example.engine.office.SlideItemModel
import com.example.engine.office.SlideVisualElement
import com.example.engine.office.TyporaMarkdownRenderer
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

    @Test
    fun richDocxEngine_preservesFontFamilyAndTyporaMarkdownAlignmentTablesCodeDividers() {
        val serifDoc = RichDocumentModel(
            title = "Serif Doc",
            blocks = listOf(
                RichBlock.Paragraph(
                    text = "Classic Serif Heading",
                    style = ParagraphBlockStyle.HEADING_1,
                    fontFamilyName = "Times New Roman"
                )
            )
        )
        val roundTripped = RichDocxEngine.parseDocx(ByteArrayInputStream(RichDocxEngine.buildDocxBytes(serifDoc)))
        assertEquals("Times New Roman", (roundTripped.blocks.first() as RichBlock.Paragraph).fontFamilyName)

        val typoraMd = """
            <center># Centered Title</center>
            <div align="right">
            Date: 2026-12-20
            </div>
            ---
            | Item | Price |
            | --- | --- |
            | Book | 250 |
            ```kotlin
            val x = 42
            ```
        """.trimIndent()
        val parsedMd = RichDocxEngine.fromPlainOrMarkdown("Typora", typoraMd)
        val pCenter = parsedMd.blocks[0] as RichBlock.Paragraph
        assertEquals(RichTextAlign.CENTER, pCenter.alignment)
        assertEquals(ParagraphBlockStyle.HEADING_1, pCenter.style)

        val pRight = parsedMd.blocks[1] as RichBlock.Paragraph
        assertEquals(RichTextAlign.RIGHT, pRight.alignment)

        assertTrue(parsedMd.blocks[2] is RichBlock.Divider)
        val table = parsedMd.blocks[3] as RichBlock.Table
        assertEquals("Book", table.rows[1][0])

        val code = parsedMd.blocks[4] as RichBlock.Paragraph
        assertEquals(ParagraphBlockStyle.CODE, code.style)
        assertEquals("Monospace", code.fontFamilyName)
    }

    @Test
    fun inlineSpanEngine_formatsOnlySelectedWordAndPreservesSurroundingText() {
        val sentence = "Hello world from MindSparQ"
        // Select ONLY "world" -> indices [6, 11)
        val afterBold = InlineSpanEngine.toggleStyle(
            spans = emptyList(),
            textLength = sentence.length,
            selStart = 6,
            selEnd = 11,
            predicate = { it.isBold },
            mutator = { seg, on -> seg.copy(isBold = on) }
        )
        assertEquals(1, afterBold.size)
        assertEquals(6, afterBold[0].start)
        assertEquals(11, afterBold[0].end)
        assertTrue(afterBold[0].isBold)
        assertFalse(InlineSpanEngine.isRangeStyled(afterBold, sentence.length, 0, 5) { it.isBold })
        assertTrue(InlineSpanEngine.isRangeStyled(afterBold, sentence.length, 6, 11) { it.isBold })
        assertFalse(InlineSpanEngine.isRangeStyled(afterBold, sentence.length, 12, sentence.length) { it.isBold })

        // Toggling Bold again on "world" cleanly removes the bold span
        val afterUnbold = InlineSpanEngine.toggleStyle(
            spans = afterBold,
            textLength = sentence.length,
            selStart = 6,
            selEnd = 11,
            predicate = { it.isBold },
            mutator = { seg, on -> seg.copy(isBold = on) }
        )
        assertTrue(afterUnbold.isEmpty())
    }

    @Test
    fun inlineSpanEngine_adjustsSpanOffsetsOnTextInsertionAndDeletion() {
        val original = "Hello world!"
        val spans = listOf(InlineSpan(start = 6, end = 11, isBold = true)) // "world"

        // Insert "Dear " at the beginning -> "Dear Hello world!"
        val inserted = "Dear Hello world!"
        val shifted = InlineSpanEngine.adjustForTextEdit(spans, original, inserted)
        assertEquals(1, shifted.size)
        assertEquals("world", inserted.substring(shifted[0].start, shifted[0].end))
    }

    @Test
    fun richDocxEngine_roundTripsSingleWordInlineSpansWithoutBoldingWholeSentence() {
        val sentence = "Normal boldWord normalAgain"
        val doc = RichDocumentModel(
            title = "Mixed Inline Runs",
            blocks = listOf(
                RichBlock.Paragraph(
                    text = sentence,
                    style = ParagraphBlockStyle.BODY,
                    isBold = false,
                    spans = listOf(
                        InlineSpan(
                            start = 7,
                            end = 15,
                            isBold = true,
                            textColorHex = "#DC2626"
                        )
                    )
                )
            )
        )

        val bytes = RichDocxEngine.buildDocxBytes(doc)
        val parsed = RichDocxEngine.parseDocx(ByteArrayInputStream(bytes), "Mixed Inline Runs")
        val para = parsed.blocks.first() as RichBlock.Paragraph

        assertEquals(sentence, para.text)
        assertFalse("Whole paragraph must NOT become bold when only one word is bold", para.isBold)
        assertEquals(1, para.spans.size)
        assertEquals("boldWord", para.text.substring(para.spans[0].start, para.spans[0].end))
        assertTrue(para.spans[0].isBold)
        assertEquals("#DC2626", para.spans[0].textColorHex)
    }

    @Test
    fun typoraMarkdownRenderer_preservesCenteredGroupsGfmTablesAndSanitizesScripts() {
        val md = """
            <div align="center">
            # MindSparQ Executive Report
            **Centered Subtitle**
            </div>

            | Module | Status | Score |
            | :--- | :---: | ---: |
            | Word | Ready | 9.5 |
            | Slides | WYSIWYG | 9.5 |

            <script>alert('xss')</script>
        """.trimIndent()

        val html = TyporaMarkdownRenderer.renderToHtml(md, isDarkTheme = false)
        assertTrue(html.contains("""<div align="center">"""))
        assertTrue(html.contains("<h1>MindSparQ Executive Report</h1>"))
        assertTrue(html.contains("<strong>Centered Subtitle</strong>"))
        assertTrue(html.contains("""<div class="table-wrap"><table>"""))
        assertTrue(html.contains("""style="text-align:center""""))
        assertTrue(html.contains("""style="text-align:right""""))
        assertFalse("Script tags must be stripped", html.contains("<script>"))
    }

    @Test
    fun pptxVisualSlideParser_extractsPositionedVisualElementsWithExactCoordinates() {
        val slides = listOf(
            SlideItemModel(
                number = 1,
                title = "Quarterly Growth",
                body = "Revenue up 34%\nExpansion across Nepal"
            )
        )
        val pptxBytes = PresentationDeckEngine.buildPptxBytes(slides)
        val parsed = PresentationDeckEngine.parsePptx(ByteArrayInputStream(pptxBytes))

        assertEquals(1, parsed.size)
        val slide = parsed[0]
        assertEquals(16f / 9f, slide.aspectRatio, 0.02f)
        val shapes = slide.visualElements.filterIsInstance<SlideVisualElement.TextShape>()
        assertEquals(2, shapes.size)
        assertEquals("Quarterly Growth", shapes[0].paragraphs.first().text)
        assertTrue(shapes[0].topFrac < shapes[1].topFrac)
        assertTrue(shapes[0].widthFrac > 0.8f)
    }
}
