package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.pdf.NormalizedPoint
import com.example.engine.pdf.PdfAnnotation
import com.example.engine.pdf.PdfBoxDocumentEngine
import com.example.engine.pdf.PdfEditSnapshot
import com.example.engine.pdf.PdfInvalidPasswordException
import com.example.engine.pdf.PdfMarkupTool
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2PdfFidelityTests {

    private fun engine(): PdfBoxDocumentEngine {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return PdfBoxDocumentEngine(context)
    }

    @Test
    fun pdfMarkup_preservesSelectableTextAddsNativeAnnotationsAndAppliesPageOps() {
        val pdfEngine = engine()
        val sourceBytes = buildSamplePdf(
            pages = listOf(
                "MindSparQ Page One Selectable Text",
                "MindSparQ Page Two Delete Me",
                "MindSparQ Page Three Final Summary"
            ),
            title = "Quarterly Audit",
            author = "MindSparQ"
        )

        val snapshot = PdfEditSnapshot(
            annotationsByPage = mapOf(
                0 to listOf(
                    PdfAnnotation.Stroke(
                        id = "hl1",
                        tool = PdfMarkupTool.HIGHLIGHT,
                        points = listOf(NormalizedPoint(0.1f, 0.2f), NormalizedPoint(0.6f, 0.2f)),
                        colorArgb = 0xFFFACC15.toInt(),
                        strokeWidthRatio = 0.02f,
                        alpha = 0.35f
                    ),
                    PdfAnnotation.TextBox(
                        id = "tb1",
                        x = 0.1f,
                        y = 0.5f,
                        text = "Approved by Reviewer",
                        colorArgb = 0xFF1D4ED8.toInt(),
                        fontSizeSp = 12f
                    ),
                    PdfAnnotation.StickyNote(
                        id = "sn1",
                        x = 0.7f,
                        y = 0.3f,
                        note = "Verify Q4 numbers"
                    ),
                    PdfAnnotation.ShapeRect(
                        id = "rect1",
                        startX = 0.1f,
                        startY = 0.6f,
                        endX = 0.4f,
                        endY = 0.75f,
                        colorArgb = 0xFFDC2626.toInt()
                    ),
                    PdfAnnotation.Signature(
                        id = "sig1",
                        x = 0.5f,
                        y = 0.8f,
                        strokes = listOf(
                            listOf(NormalizedPoint(0f, 0.5f), NormalizedPoint(0.5f, 0.1f), NormalizedPoint(1f, 0.8f))
                        )
                    )
                )
            ),
            pageRotations = mapOf(2 to 90),
            deletedPages = setOf(1),
            insertedBlankAfterPages = setOf(0)
        )

        val outFile = File.createTempFile("markup_out", ".pdf")
        try {
            val writtenPages = pdfEngine.applyMarkupAndPageOps(
                source = ByteArrayInputStream(sourceBytes),
                snapshot = snapshot,
                outputFile = outFile
            )
            // Original 3 pages - 1 deleted + 1 inserted blank = 3 pages
            assertEquals(3, writtenPages)

            // Verify original text + newly added TextBox text remain 100% searchable (NOT rasterized)
            val extracted = pdfEngine.extractText(outFile.inputStream())
            assertTrue("Original page 1 text must stay searchable. Actual: [$extracted]", extracted.contains("MindSparQ Page One Selectable Text"))
            assertTrue("Added TextBox annotation must be searchable", extracted.contains("Approved by Reviewer"))
            assertFalse("Deleted page 2 text must be absent", extracted.contains("Delete Me"))
            // Page 3 was rotated 90 degrees so PDFTextStripper may break lines; verify its tokens are preserved
            val collapsed = extracted.replace(Regex("\\s+"), "")
            assertTrue("Rotated page 3 text must stay searchable", collapsed.contains("FinalSummary"))

            // Verify native PDF rotation & sticky note annotation preserved in PDF object tree
            PDDocument.load(outFile).use { doc ->
                assertEquals(3, doc.numberOfPages)
                assertEquals(0, doc.getPage(0).rotation)
                assertEquals(90, doc.getPage(2).rotation)
                assertEquals(1, doc.getPage(0).annotations.size)
                assertEquals("Verify Q4 numbers", doc.getPage(0).annotations[0].contents)
                assertEquals("Quarterly Audit", doc.documentInformation.title)
            }
        } finally {
            outFile.delete()
        }
    }

    @Test
    fun pdfSplit_preservesSelectableTextAndExactRange() {
        val pdfEngine = engine()
        val sourceBytes = buildSamplePdf(
            pages = listOf("Alpha One", "Beta Two", "Gamma Three", "Delta Four")
        )

        val outFile = File.createTempFile("split_out", ".pdf")
        try {
            val count = pdfEngine.splitRange(
                source = ByteArrayInputStream(sourceBytes),
                fromPageOneBased = 2,
                toPageOneBased = 3,
                outputFile = outFile
            )
            assertEquals(2, count)

            val text = pdfEngine.extractText(outFile.inputStream())
            assertFalse(text.contains("Alpha One"))
            assertTrue(text.contains("Beta Two"))
            assertTrue(text.contains("Gamma Three"))
            assertFalse(text.contains("Delta Four"))
        } finally {
            outFile.delete()
        }
    }

    @Test
    fun pdfMerge_preservesSelectableTextFromAllSources() {
        val pdfEngine = engine()
        val docA = buildSamplePdf(listOf("First Doc Page 1", "First Doc Page 2"))
        val docB = buildSamplePdf(listOf("Second Doc Page 1", "Second Doc Page 2"))

        val outFile = File.createTempFile("merge_out", ".pdf")
        try {
            val count = pdfEngine.mergeDocuments(
                sources = listOf(ByteArrayInputStream(docA), ByteArrayInputStream(docB)),
                outputFile = outFile
            )
            assertEquals(4, count)

            val text = pdfEngine.extractText(outFile.inputStream())
            assertTrue(text.contains("First Doc Page 1"))
            assertTrue(text.contains("First Doc Page 2"))
            assertTrue(text.contains("Second Doc Page 1"))
            assertTrue(text.contains("Second Doc Page 2"))
        } finally {
            outFile.delete()
        }
    }

    @Test
    fun pdfPasswordUnlock_rejectsWrongPasswordAndUnlocksWithCorrectPassword() {
        val pdfEngine = engine()
        val encryptedBytes = buildSamplePdf(
            pages = listOf("Confidential Financial Report 2026"),
            userPassword = "secret-user-pass",
            ownerPassword = "secret-owner-pass"
        )

        val badOut = File.createTempFile("bad_unlock", ".pdf")
        val goodOut = File.createTempFile("good_unlock", ".pdf")
        try {
            try {
                pdfEngine.unlockPasswordProtected(
                    source = ByteArrayInputStream(encryptedBytes),
                    password = "wrong-password",
                    outputFile = badOut
                )
                fail("Expected PdfInvalidPasswordException for wrong password")
            } catch (_: PdfInvalidPasswordException) {
                // Expected
            }

            val unlockedPages = pdfEngine.unlockPasswordProtected(
                source = ByteArrayInputStream(encryptedBytes),
                password = "secret-user-pass",
                outputFile = goodOut
            )
            assertEquals(1, unlockedPages)

            val meta = pdfEngine.inspectMetadata(goodOut.inputStream())
            assertFalse("Unlocked PDF must no longer be encrypted", meta.isEncrypted)
            assertEquals(1, meta.pageCount)

            val text = pdfEngine.extractText(goodOut.inputStream())
            assertTrue(text.contains("Confidential Financial Report 2026"))
        } finally {
            badOut.delete()
            goodOut.delete()
        }
    }

    private fun buildSamplePdf(
        pages: List<String>,
        title: String = "Sample",
        author: String = "Test",
        userPassword: String? = null,
        ownerPassword: String? = null
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        PDDocument().use { doc ->
            doc.documentInformation.title = title
            doc.documentInformation.author = author
            pages.forEach { content ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 14f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText(content)
                    cs.endText()
                }
            }
            if (userPassword != null && ownerPassword != null) {
                val policy = StandardProtectionPolicy(ownerPassword, userPassword, AccessPermission()).apply {
                    encryptionKeyLength = 128
                }
                doc.protect(policy)
            }
            doc.save(baos)
        }
        return baos.toByteArray()
    }
}
