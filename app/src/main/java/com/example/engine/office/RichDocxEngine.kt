package com.example.engine.office

import com.example.core.security.BoundedStreamReader
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class ParagraphBlockStyle(val label: String, val defaultFontSp: Float) {
    TITLE("Title", 24f),
    HEADING_1("H1", 20f),
    HEADING_2("H2", 17f),
    HEADING_3("H3", 15f),
    BODY("Body", 14f),
    BULLET("• List", 14f),
    NUMBERED("1. List", 14f),
    CHECKLIST("☑ Check", 14f),
    QUOTE("❝ Quote", 14f)
}

enum class RichTextAlign { LEFT, CENTER, RIGHT, JUSTIFY }

sealed interface RichBlock {
    val id: String

    data class Paragraph(
        override val id: String = UUID.randomUUID().toString(),
        val text: String,
        val style: ParagraphBlockStyle = ParagraphBlockStyle.BODY,
        val isBold: Boolean = style in setOf(
            ParagraphBlockStyle.TITLE,
            ParagraphBlockStyle.HEADING_1,
            ParagraphBlockStyle.HEADING_2,
            ParagraphBlockStyle.HEADING_3
        ),
        val isItalic: Boolean = style == ParagraphBlockStyle.QUOTE,
        val isUnderline: Boolean = false,
        val isStrikethrough: Boolean = false,
        val fontSizeSp: Float = style.defaultFontSp,
        val textColorHex: String? = null,
        val highlightColorHex: String? = null,
        val alignment: RichTextAlign = RichTextAlign.LEFT,
        val isChecked: Boolean = false
    ) : RichBlock

    data class Table(
        override val id: String = UUID.randomUUID().toString(),
        val rows: List<List<String>>,
        val hasHeaderRow: Boolean = true
    ) : RichBlock

    data class ImageBlock(
        override val id: String = UUID.randomUUID().toString(),
        val name: String,
        val bytes: ByteArray,
        val caption: String = ""
    ) : RichBlock {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ImageBlock) return false
            return id == other.id && name == other.name && caption == other.caption && bytes.contentEquals(other.bytes)
        }
        override fun hashCode(): Int = id.hashCode() * 31 + bytes.contentHashCode()
    }
}

data class RichDocumentModel(
    val title: String,
    val blocks: List<RichBlock>
) {
    fun toPlainText(): String = buildString {
        blocks.forEachIndexed { idx, block ->
            if (idx > 0) append("\n")
            when (block) {
                is RichBlock.Paragraph -> {
                    val prefix = when (block.style) {
                        ParagraphBlockStyle.TITLE -> "# "
                        ParagraphBlockStyle.HEADING_1 -> "# "
                        ParagraphBlockStyle.HEADING_2 -> "## "
                        ParagraphBlockStyle.HEADING_3 -> "### "
                        ParagraphBlockStyle.BULLET -> "• "
                        ParagraphBlockStyle.NUMBERED -> "${idx + 1}. "
                        ParagraphBlockStyle.CHECKLIST -> if (block.isChecked) "[x] " else "[ ] "
                        ParagraphBlockStyle.QUOTE -> "> "
                        ParagraphBlockStyle.BODY -> ""
                    }
                    append(prefix).append(block.text)
                }
                is RichBlock.Table -> {
                    block.rows.forEach { row ->
                        append(row.joinToString(" | ")).append("\n")
                    }
                }
                is RichBlock.ImageBlock -> {
                    append("[Image: ${block.caption.ifBlank { block.name }}]")
                }
            }
        }
    }.trim()

    fun wordCount(): Int = toPlainText()
        .trim()
        .split(Regex("\\s+"))
        .count { it.isNotBlank() }

    fun charCount(): Int = toPlainText().length
}

/**
 * Phase B Rich DOCX & Notes Engine:
 * - Parses DOCX preserving headings, bold, italic, underline, strikethrough, font size,
 *   text color, highlight, alignment, bullet/numbered lists, tables (`<w:tbl>`), and embedded images (`word/media/`).
 * - Exports valid OOXML `.docx` preserving rich paragraph formatting and Word tables.
 * - Converts Markdown / Notes / plain text into structured [RichDocumentModel] blocks.
 */
object RichDocxEngine {

    private const val MAX_MEDIA_BYTES = 15 * 1024 * 1024 // 15 MB aggregate embedded media cap

    fun parseDocx(input: InputStream, fallbackTitle: String = "Document"): RichDocumentModel {
        var documentXml = ""
        var relsXml = ""
        val mediaByTarget = mutableMapOf<String, ByteArray>()
        var totalMedia = 0L

        ZipInputStream(input).use { zis ->
            var count = 0
            while (true) {
                val entry = zis.nextEntry ?: break
                count++
                if (count > BoundedStreamReader.DEFAULT_MAX_ZIP_ENTRIES) break
                if (!BoundedStreamReader.isSafeZipEntryName(entry.name)) continue
                val name = entry.name.trimStart('/')
                when {
                    name.equals("word/document.xml", ignoreCase = true) -> {
                        documentXml = BoundedStreamReader.readBytesBounded(
                            zis, BoundedStreamReader.DEFAULT_MAX_XML_ENTRY_BYTES, name
                        ).toString(Charsets.UTF_8)
                    }
                    name.equals("word/_rels/document.xml.rels", ignoreCase = true) -> {
                        relsXml = BoundedStreamReader.readBytesBounded(
                            zis, 1024 * 1024, name
                        ).toString(Charsets.UTF_8)
                    }
                    name.startsWith("word/media/", ignoreCase = true) && !entry.isDirectory -> {
                        val remaining = (MAX_MEDIA_BYTES - totalMedia).coerceAtLeast(0L).toInt()
                        if (remaining > 0) {
                            runCatching {
                                val bytes = BoundedStreamReader.readBytesBounded(zis, minOf(remaining, 4 * 1024 * 1024), name)
                                totalMedia += bytes.size
                                mediaByTarget[name.removePrefix("word/").lowercase()] = bytes
                            }
                        }
                    }
                }
            }
        }

        if (documentXml.isBlank()) {
            return RichDocumentModel(
                title = fallbackTitle,
                blocks = listOf(RichBlock.Paragraph(text = "", style = ParagraphBlockStyle.BODY))
            )
        }

        val relMap = parseRelsMap(relsXml)
        val blocks = parseDocumentXml(documentXml, relMap, mediaByTarget)
        val title = blocks.filterIsInstance<RichBlock.Paragraph>()
            .firstOrNull { it.text.isNotBlank() }?.text?.take(80) ?: fallbackTitle
        return RichDocumentModel(
            title = title,
            blocks = blocks.ifEmpty { listOf(RichBlock.Paragraph(text = "")) }
        )
    }

    fun fromPlainOrMarkdown(title: String, rawText: String): RichDocumentModel {
        val lines = rawText.replace("\r\n", "\n").split('\n')
        val blocks = mutableListOf<RichBlock>()
        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            when {
                trimmed.startsWith("### ") -> blocks.add(
                    RichBlock.Paragraph(text = trimmed.removePrefix("### "), style = ParagraphBlockStyle.HEADING_3)
                )
                trimmed.startsWith("## ") -> blocks.add(
                    RichBlock.Paragraph(text = trimmed.removePrefix("## "), style = ParagraphBlockStyle.HEADING_2)
                )
                trimmed.startsWith("# ") -> blocks.add(
                    RichBlock.Paragraph(text = trimmed.removePrefix("# "), style = ParagraphBlockStyle.HEADING_1)
                )
                trimmed.startsWith("- [x] ", ignoreCase = true) || trimmed.startsWith("[x] ", ignoreCase = true) -> blocks.add(
                    RichBlock.Paragraph(
                        text = trimmed.substringAfter("] ").trim(),
                        style = ParagraphBlockStyle.CHECKLIST,
                        isChecked = true
                    )
                )
                trimmed.startsWith("- [ ] ") || trimmed.startsWith("[ ] ") -> blocks.add(
                    RichBlock.Paragraph(
                        text = trimmed.substringAfter("] ").trim(),
                        style = ParagraphBlockStyle.CHECKLIST,
                        isChecked = false
                    )
                )
                trimmed.startsWith("- ") || trimmed.startsWith("• ") || trimmed.startsWith("* ") -> blocks.add(
                    RichBlock.Paragraph(text = trimmed.drop(2).trim(), style = ParagraphBlockStyle.BULLET)
                )
                Regex("^\\d+\\.\\s+.*").matches(trimmed) -> blocks.add(
                    RichBlock.Paragraph(text = trimmed.replaceFirst(Regex("^\\d+\\.\\s+"), ""), style = ParagraphBlockStyle.NUMBERED)
                )
                trimmed.startsWith("> ") -> blocks.add(
                    RichBlock.Paragraph(text = trimmed.removePrefix("> ").trim(), style = ParagraphBlockStyle.QUOTE)
                )
                else -> blocks.add(RichBlock.Paragraph(text = rawLine))
            }
        }
        return RichDocumentModel(
            title = title,
            blocks = blocks.ifEmpty { listOf(RichBlock.Paragraph(text = "")) }
        )
    }

    /**
     * Builds a formatted OOXML `.docx` preserving headings, bold, italic, underline, strikethrough,
     * font sizes, text colors, highlight colors, alignment, lists, and Word `<w:tbl>` tables.
     */
    fun buildDocxBytes(doc: RichDocumentModel): ByteArray {
        val bodyXml = buildString {
            doc.blocks.forEachIndexed { idx, block ->
                when (block) {
                    is RichBlock.Paragraph -> {
                        append("<w:p><w:pPr>")
                        val styleId = when (block.style) {
                            ParagraphBlockStyle.TITLE -> "Title"
                            ParagraphBlockStyle.HEADING_1 -> "Heading1"
                            ParagraphBlockStyle.HEADING_2 -> "Heading2"
                            ParagraphBlockStyle.HEADING_3 -> "Heading3"
                            else -> null
                        }
                        if (styleId != null) append("""<w:pStyle w:val="$styleId"/>""")
                        val jc = when (block.alignment) {
                            RichTextAlign.LEFT -> "left"
                            RichTextAlign.CENTER -> "center"
                            RichTextAlign.RIGHT -> "right"
                            RichTextAlign.JUSTIFY -> "both"
                        }
                        append("""<w:jc w:val="$jc"/>""")
                        append("</w:pPr>")

                        val prefix = when (block.style) {
                            ParagraphBlockStyle.BULLET -> "• "
                            ParagraphBlockStyle.NUMBERED -> "${idx + 1}. "
                            ParagraphBlockStyle.CHECKLIST -> if (block.isChecked) "☑ " else "☐ "
                            ParagraphBlockStyle.QUOTE -> "❝ "
                            else -> ""
                        }
                        val fullText = prefix + block.text
                        val halfPts = (block.fontSizeSp * 2f).toInt().coerceIn(16, 96)

                        append("<w:r><w:rPr>")
                        if (block.isBold) append("<w:b/>")
                        if (block.isItalic) append("<w:i/>")
                        if (block.isUnderline) append("""<w:u w:val="single"/>""")
                        if (block.isStrikethrough) append("<w:strike/>")
                        append("""<w:sz w:val="$halfPts"/><w:szCs w:val="$halfPts"/>""")
                        block.textColorHex?.removePrefix("#")?.takeIf { it.length == 6 }?.let { hex ->
                            append("""<w:color w:val="$hex"/>""")
                        }
                        block.highlightColorHex?.let { hl ->
                            val wordHl = mapHexToWordHighlight(hl)
                            if (wordHl != null) append("""<w:highlight w:val="$wordHl"/>""")
                        }
                        append("</w:rPr>")
                        append("""<w:t xml:space="preserve">${escapeXml(fullText)}</w:t>""")
                        append("</w:r></w:p>")
                    }

                    is RichBlock.Table -> {
                        append("<w:tbl><w:tblPr><w:tblBorders>")
                        listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { side ->
                            append("""<w:$side w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>""")
                        }
                        append("</w:tblBorders></w:tblPr>")
                        block.rows.forEachIndexed { rIdx, row ->
                            append("<w:tr>")
                            row.forEach { cell ->
                                append("<w:tc><w:p><w:r>")
                                if (rIdx == 0 && block.hasHeaderRow) {
                                    append("<w:rPr><w:b/></w:rPr>")
                                }
                                append("""<w:t xml:space="preserve">${escapeXml(cell)}</w:t>""")
                                append("</w:r></w:p></w:tc>")
                            }
                            append("</w:tr>")
                        }
                        append("</w:tbl>")
                    }

                    is RichBlock.ImageBlock -> {
                        val cap = "[Image: ${block.caption.ifBlank { block.name }}]"
                        append("""<w:p><w:r><w:rPr><w:i/></w:rPr><w:t xml:space="preserve">${escapeXml(cap)}</w:t></w:r></w:p>""")
                    }
                }
            }
        }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            writeEntry(
                zos,
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""
            )
            writeEntry(
                zos,
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""
            )
            writeEntry(
                zos,
                "word/document.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>$bodyXml</w:body>
</w:document>"""
            )
        }
        return baos.toByteArray()
    }

    private fun parseRelsMap(relsXml: String): Map<String, String> {
        if (relsXml.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
            parser.setInput(ByteArrayInputStream(relsXml.toByteArray(Charsets.UTF_8)), "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                    val id = parser.getAttributeValue(null, "Id")
                    val target = parser.getAttributeValue(null, "Target")
                    if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                        map[id] = target.trimStart('/').removePrefix("word/").lowercase()
                    }
                }
                event = parser.next()
            }
        }
        return map
    }

    private fun parseDocumentXml(
        xml: String,
        relMap: Map<String, String>,
        mediaByTarget: Map<String, ByteArray>
    ): List<RichBlock> {
        val blocks = mutableListOf<RichBlock>()
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), "UTF-8")

        var inTable = false
        val tableRows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        var inCell = false
        val cellText = StringBuilder()

        var inPara = false
        val paraText = StringBuilder()
        var paraStyle = ParagraphBlockStyle.BODY
        var paraAlign = RichTextAlign.LEFT
        var hasBold = false
        var hasItalic = false
        var hasUnderline = false
        var hasStrike = false
        var fontSizeSp: Float? = null
        var textColorHex: String? = null
        var highlightHex: String? = null
        var inT = false
        val pendingImages = mutableListOf<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "tbl" -> {
                            inTable = true
                            tableRows.clear()
                        }
                        "tr" -> if (inTable) currentRow = mutableListOf()
                        "tc" -> if (inTable) { inCell = true; cellText.clear() }
                        "p" -> if (!inTable) {
                            inPara = true
                            paraText.clear()
                            paraStyle = ParagraphBlockStyle.BODY
                            paraAlign = RichTextAlign.LEFT
                            hasBold = false
                            hasItalic = false
                            hasUnderline = false
                            hasStrike = false
                            fontSizeSp = null
                            textColorHex = null
                            highlightHex = null
                            pendingImages.clear()
                        }
                        "pStyle" -> if (inPara) {
                            val v = parser.getAttributeValue(null, "val").orEmpty().lowercase()
                            paraStyle = when {
                                v.contains("title") -> ParagraphBlockStyle.TITLE
                                v.contains("heading1") || v == "1" -> ParagraphBlockStyle.HEADING_1
                                v.contains("heading2") || v == "2" -> ParagraphBlockStyle.HEADING_2
                                v.contains("heading3") || v == "3" -> ParagraphBlockStyle.HEADING_3
                                v.contains("quote") -> ParagraphBlockStyle.QUOTE
                                v.contains("list") -> ParagraphBlockStyle.BULLET
                                else -> paraStyle
                            }
                        }
                        "numPr" -> if (inPara && paraStyle == ParagraphBlockStyle.BODY) {
                            paraStyle = ParagraphBlockStyle.BULLET
                        }
                        "jc" -> if (inPara) {
                            paraAlign = when (parser.getAttributeValue(null, "val").orEmpty().lowercase()) {
                                "center" -> RichTextAlign.CENTER
                                "right" -> RichTextAlign.RIGHT
                                "both", "distribute" -> RichTextAlign.JUSTIFY
                                else -> RichTextAlign.LEFT
                            }
                        }
                        "b" -> if (inPara && parser.getAttributeValue(null, "val") != "0") hasBold = true
                        "i" -> if (inPara && parser.getAttributeValue(null, "val") != "0") hasItalic = true
                        "u" -> if (inPara && parser.getAttributeValue(null, "val") != "none") hasUnderline = true
                        "strike" -> if (inPara && parser.getAttributeValue(null, "val") != "0") hasStrike = true
                        "sz" -> if (inPara) {
                            val halfPts = parser.getAttributeValue(null, "val")?.toFloatOrNull()
                            if (halfPts != null && halfPts > 0f) fontSizeSp = (halfPts / 2f).coerceIn(10f, 36f)
                        }
                        "color" -> if (inPara) {
                            val c = parser.getAttributeValue(null, "val").orEmpty()
                            if (c.length == 6 && c.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                                textColorHex = "#$c"
                            }
                        }
                        "highlight" -> if (inPara) {
                            highlightHex = mapWordHighlightToHex(parser.getAttributeValue(null, "val").orEmpty())
                        }
                        "blip" -> if (inPara) {
                            for (a in 0 until parser.attributeCount) {
                                if (parser.getAttributeName(a) == "embed") {
                                    val rId = parser.getAttributeValue(a)
                                    if (!rId.isNullOrBlank()) pendingImages.add(rId)
                                }
                            }
                        }
                        "t" -> if (inPara || inCell) inT = true
                        "tab" -> {
                            if (inCell) cellText.append("  ")
                            else if (inPara) paraText.append("    ")
                        }
                        "br" -> {
                            if (inCell) cellText.append("\n")
                            else if (inPara) paraText.append("\n")
                        }
                    }
                }
                XmlPullParser.TEXT -> if (inT) {
                    if (inCell) cellText.append(parser.text)
                    else if (inPara) paraText.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> inT = false
                        "tc" -> if (inCell) {
                            currentRow.add(cellText.toString().trim())
                            inCell = false
                        }
                        "tr" -> if (inTable && currentRow.isNotEmpty()) {
                            tableRows.add(currentRow.toList())
                        }
                        "tbl" -> if (inTable) {
                            if (tableRows.isNotEmpty()) {
                                val cols = tableRows.maxOf { it.size }.coerceAtLeast(1)
                                val normalized = tableRows.map { r ->
                                    if (r.size < cols) r + List(cols - r.size) { "" } else r
                                }
                                blocks.add(RichBlock.Table(rows = normalized))
                            }
                            inTable = false
                        }
                        "p" -> if (inPara && !inTable) {
                            val text = paraText.toString().trimEnd()
                            if (text.isNotBlank()) {
                                val resolvedSize = fontSizeSp ?: paraStyle.defaultFontSp
                                blocks.add(
                                    RichBlock.Paragraph(
                                        text = text,
                                        style = paraStyle,
                                        isBold = hasBold || paraStyle in setOf(
                                            ParagraphBlockStyle.TITLE,
                                            ParagraphBlockStyle.HEADING_1,
                                            ParagraphBlockStyle.HEADING_2
                                        ),
                                        isItalic = hasItalic || paraStyle == ParagraphBlockStyle.QUOTE,
                                        isUnderline = hasUnderline,
                                        isStrikethrough = hasStrike,
                                        fontSizeSp = resolvedSize,
                                        textColorHex = textColorHex,
                                        highlightColorHex = highlightHex,
                                        alignment = paraAlign
                                    )
                                )
                            }
                            pendingImages.forEach { rId ->
                                val target = relMap[rId]
                                val bytes = target?.let { mediaByTarget[it] }
                                if (bytes != null && bytes.isNotEmpty()) {
                                    blocks.add(
                                        RichBlock.ImageBlock(
                                            name = target.substringAfterLast('/'),
                                            bytes = bytes
                                        )
                                    )
                                }
                            }
                            inPara = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return blocks
    }

    private fun mapWordHighlightToHex(wordName: String): String? = when (wordName.lowercase()) {
        "yellow" -> "#FEF08A"
        "green" -> "#BBF7D0"
        "cyan" -> "#BAE6FD"
        "magenta", "pink" -> "#FBCFE8"
        "red" -> "#FECACA"
        else -> null
    }

    private fun mapHexToWordHighlight(hex: String): String? = when (hex.uppercase()) {
        "#FEF08A" -> "yellow"
        "#BBF7D0" -> "green"
        "#BAE6FD" -> "cyan"
        "#FBCFE8" -> "magenta"
        "#FECACA" -> "red"
        else -> "yellow"
    }

    private fun writeEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
