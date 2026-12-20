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
    QUOTE("❝ Quote", 14f),
    CODE("</> Code", 13f)
}

enum class RichTextAlign { LEFT, CENTER, RIGHT, JUSTIFY }

/**
 * Character-range inline formatting span (`[start, end)` in [RichBlock.Paragraph.text]).
 * Enables MS-Word 1:1 word/phrase-level formatting (Bold, Italic, Underline, Strikethrough,
 * Subscript/Superscript, Text Color, Highlight) without affecting the rest of the paragraph.
 */
data class InlineSpan(
    val start: Int,
    val end: Int,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val isSubscript: Boolean = false,
    val isSuperscript: Boolean = false,
    val textColorHex: String? = null,
    val highlightColorHex: String? = null
) {
    fun hasAnyStyle(): Boolean =
        isBold || isItalic || isUnderline || isStrikethrough ||
            isSubscript || isSuperscript || textColorHex != null || highlightColorHex != null

    fun sameStyleAs(other: InlineSpan): Boolean =
        isBold == other.isBold &&
            isItalic == other.isItalic &&
            isUnderline == other.isUnderline &&
            isStrikethrough == other.isStrikethrough &&
            isSubscript == other.isSubscript &&
            isSuperscript == other.isSuperscript &&
            textColorHex == other.textColorHex &&
            highlightColorHex == other.highlightColorHex
}

/**
 * Pure-Kotlin range-splitting engine for [InlineSpan] lists.
 * Guarantees non-overlapping, sorted, merged spans across arbitrary user selections and text edits.
 */
object InlineSpanEngine {

    fun toggleStyle(
        spans: List<InlineSpan>,
        textLength: Int,
        selStart: Int,
        selEnd: Int,
        predicate: (InlineSpan) -> Boolean,
        mutator: (InlineSpan, Boolean) -> InlineSpan
    ): List<InlineSpan> {
        val a = selStart.coerceIn(0, textLength)
        val b = selEnd.coerceIn(0, textLength)
        if (a >= b) return spans

        val segments = partition(spans, textLength, listOf(a, b))
        val targetSegments = segments.filter { it.start >= a && it.end <= b }
        val enable = targetSegments.isEmpty() || !targetSegments.all(predicate)

        val updated = segments.map { seg ->
            if (seg.start >= a && seg.end <= b) mutator(seg, enable) else seg
        }
        return normalize(updated, textLength)
    }

    fun applyStyle(
        spans: List<InlineSpan>,
        textLength: Int,
        selStart: Int,
        selEnd: Int,
        mutator: (InlineSpan) -> InlineSpan
    ): List<InlineSpan> {
        val a = selStart.coerceIn(0, textLength)
        val b = selEnd.coerceIn(0, textLength)
        if (a >= b) return spans

        val segments = partition(spans, textLength, listOf(a, b))
        val updated = segments.map { seg ->
            if (seg.start >= a && seg.end <= b) mutator(seg) else seg
        }
        return normalize(updated, textLength)
    }

    fun clearRange(
        spans: List<InlineSpan>,
        textLength: Int,
        selStart: Int,
        selEnd: Int
    ): List<InlineSpan> = applyStyle(spans, textLength, selStart, selEnd) { seg ->
        InlineSpan(start = seg.start, end = seg.end)
    }

    fun isRangeStyled(
        spans: List<InlineSpan>,
        textLength: Int,
        selStart: Int,
        selEnd: Int,
        predicate: (InlineSpan) -> Boolean
    ): Boolean {
        val a = selStart.coerceIn(0, textLength)
        val b = selEnd.coerceIn(0, textLength)
        if (a >= b) return false
        val segments = partition(spans, textLength, listOf(a, b))
            .filter { it.start >= a && it.end <= b }
        return segments.isNotEmpty() && segments.all(predicate)
    }

    /**
     * Keeps inline spans anchored to their exact words when characters are inserted or deleted.
     */
    fun adjustForTextEdit(
        spans: List<InlineSpan>,
        oldText: String,
        newText: String
    ): List<InlineSpan> {
        if (spans.isEmpty() || oldText == newText) return spans
        if (newText.isEmpty()) return emptyList()

        var prefix = 0
        val minLen = minOf(oldText.length, newText.length)
        while (prefix < minLen && oldText[prefix] == newText[prefix]) {
            prefix++
        }
        var suffix = 0
        while (
            suffix < (minLen - prefix) &&
            oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]
        ) {
            suffix++
        }

        val editStart = prefix
        val oldEditEnd = oldText.length - suffix
        val delta = newText.length - oldText.length

        val adjusted = spans.mapNotNull { span ->
            val newStart = when {
                span.start <= editStart -> span.start
                span.start >= oldEditEnd -> span.start + delta
                else -> editStart
            }.coerceIn(0, newText.length)

            val newEnd = when {
                span.end < editStart -> span.end
                span.end >= oldEditEnd -> span.end + delta
                else -> editStart
            }.coerceIn(0, newText.length)

            if (newStart < newEnd) span.copy(start = newStart, end = newEnd) else null
        }
        return normalize(adjusted, newText.length)
    }

    /**
     * Partitions `[0, textLength)` into contiguous non-overlapping segments covering every character.
     */
    fun partition(
        spans: List<InlineSpan>,
        textLength: Int,
        extraCutPoints: List<Int> = emptyList()
    ): List<InlineSpan> {
        if (textLength <= 0) return emptyList()
        val cuts = sortedSetOf(0, textLength)
        extraCutPoints.forEach { cuts.add(it.coerceIn(0, textLength)) }
        spans.forEach { s ->
            val st = s.start.coerceIn(0, textLength)
            val en = s.end.coerceIn(0, textLength)
            if (st < en) {
                cuts.add(st)
                cuts.add(en)
            }
        }
        val points = cuts.toList()
        val result = ArrayList<InlineSpan>(points.size)
        for (i in 0 until points.size - 1) {
            val s = points[i]
            val e = points[i + 1]
            if (s >= e) continue
            val covering = spans.lastOrNull { it.start <= s && it.end >= e }
            result.add(
                covering?.copy(start = s, end = e) ?: InlineSpan(start = s, end = e)
            )
        }
        return result
    }

    fun normalize(spans: List<InlineSpan>, textLength: Int): List<InlineSpan> {
        val cleaned = spans
            .mapNotNull { s ->
                val st = s.start.coerceIn(0, textLength)
                val en = s.end.coerceIn(0, textLength)
                if (st < en && s.hasAnyStyle()) s.copy(start = st, end = en) else null
            }
            .sortedWith(compareBy<InlineSpan> { it.start }.thenBy { it.end })
        if (cleaned.isEmpty()) return emptyList()

        val merged = mutableListOf<InlineSpan>()
        for (span in cleaned) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.end == span.start && prev.sameStyleAs(span)) {
                merged[merged.lastIndex] = prev.copy(end = span.end)
            } else {
                merged.add(span)
            }
        }
        return merged
    }
}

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
        val fontFamilyName: String? = if (style == ParagraphBlockStyle.CODE) "Monospace" else null,
        val textColorHex: String? = null,
        val highlightColorHex: String? = null,
        val alignment: RichTextAlign = RichTextAlign.LEFT,
        val isChecked: Boolean = false,
        val spans: List<InlineSpan> = emptyList()
    ) : RichBlock

    data class Divider(
        override val id: String = UUID.randomUUID().toString()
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
                        ParagraphBlockStyle.CODE -> "```\n"
                        ParagraphBlockStyle.BODY -> ""
                    }
                    append(prefix).append(block.text)
                    if (block.style == ParagraphBlockStyle.CODE) append("\n```")
                }
                is RichBlock.Divider -> append("---")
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
        var i = 0
        var activeAlign = RichTextAlign.LEFT
        while (i < lines.size) {
            val rawLine = lines[i]
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // Track HTML alignment containers (<div align="center">, <center>, <p align="right">)
            val lower = trimmed.lowercase()
            if (lower == "<center>" || lower.matches(Regex("^<(?:div|p)\\s+align=[\"']center[\"']>$"))) {
                activeAlign = RichTextAlign.CENTER
                i++
                continue
            }
            if (lower.matches(Regex("^<(?:div|p)\\s+align=[\"']right[\"']>$"))) {
                activeAlign = RichTextAlign.RIGHT
                i++
                continue
            }
            if (lower in setOf("</center>", "</div>", "</p>")) {
                activeAlign = RichTextAlign.LEFT
                i++
                continue
            }

            // Single-line aligned HTML tags: <center>Text</center> or <p align="center">Text</p>
            val inlineCenter = Regex("^<(?:center|(?:div|p)\\s+align=[\"']center[\"'])>(.*)</(?:center|div|p)>$", RegexOption.IGNORE_CASE).find(trimmed)
            if (inlineCenter != null) {
                val inner = inlineCenter.groupValues[1].trim()
                blocks.add(parseMarkdownParagraphLine(inner, RichTextAlign.CENTER))
                i++
                continue
            }
            val inlineRight = Regex("^<(?:div|p)\\s+align=[\"']right[\"']>(.*)</(?:div|p)>$", RegexOption.IGNORE_CASE).find(trimmed)
            if (inlineRight != null) {
                val inner = inlineRight.groupValues[1].trim()
                blocks.add(parseMarkdownParagraphLine(inner, RichTextAlign.RIGHT))
                i++
                continue
            }

            // Fenced code blocks ```
            if (trimmed.startsWith("```")) {
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++ // consume closing ```
                blocks.add(
                    RichBlock.Paragraph(
                        text = codeLines.joinToString("\n"),
                        style = ParagraphBlockStyle.CODE,
                        fontFamilyName = "Monospace"
                    )
                )
                continue
            }

            // Horizontal rules --- / *** / ___
            if (trimmed.matches(Regex("^([-*_])\\1{2,}$"))) {
                blocks.add(RichBlock.Divider())
                i++
                continue
            }

            // Markdown Tables (| A | B | followed by |---|---|)
            if (trimmed.startsWith("|") && trimmed.endsWith("|") && i + 1 < lines.size &&
                lines[i + 1].trim().matches(Regex("^\\|?[\\s:\\-|]+\\|?$")) && lines[i + 1].contains("-")
            ) {
                val tableRows = mutableListOf<List<String>>()
                fun splitMdRow(rowStr: String): List<String> = rowStr
                    .trim()
                    .removePrefix("|")
                    .removeSuffix("|")
                    .split('|')
                    .map { it.trim() }
                tableRows.add(splitMdRow(trimmed))
                i += 2 // skip header + separator
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    tableRows.add(splitMdRow(lines[i]))
                    i++
                }
                val cols = tableRows.maxOf { it.size }.coerceAtLeast(1)
                val normalized = tableRows.map { r -> if (r.size < cols) r + List(cols - r.size) { "" } else r }
                blocks.add(RichBlock.Table(rows = normalized))
                continue
            }

            blocks.add(parseMarkdownParagraphLine(rawLine, activeAlign))
            i++
        }
        return RichDocumentModel(
            title = title,
            blocks = blocks.ifEmpty { listOf(RichBlock.Paragraph(text = "")) }
        )
    }

    private fun parseMarkdownParagraphLine(rawLine: String, align: RichTextAlign): RichBlock.Paragraph {
        val trimmed = rawLine.trim()
        return when {
            trimmed.startsWith("### ") -> RichBlock.Paragraph(
                text = trimmed.removePrefix("### "),
                style = ParagraphBlockStyle.HEADING_3,
                alignment = align
            )
            trimmed.startsWith("## ") -> RichBlock.Paragraph(
                text = trimmed.removePrefix("## "),
                style = ParagraphBlockStyle.HEADING_2,
                alignment = align
            )
            trimmed.startsWith("# ") -> RichBlock.Paragraph(
                text = trimmed.removePrefix("# "),
                style = ParagraphBlockStyle.HEADING_1,
                alignment = align
            )
            trimmed.startsWith("- [x] ", ignoreCase = true) || trimmed.startsWith("[x] ", ignoreCase = true) -> RichBlock.Paragraph(
                text = trimmed.substringAfter("] ").trim(),
                style = ParagraphBlockStyle.CHECKLIST,
                isChecked = true,
                alignment = align
            )
            trimmed.startsWith("- [ ] ") || trimmed.startsWith("[ ] ") -> RichBlock.Paragraph(
                text = trimmed.substringAfter("] ").trim(),
                style = ParagraphBlockStyle.CHECKLIST,
                isChecked = false,
                alignment = align
            )
            trimmed.startsWith("- ") || trimmed.startsWith("• ") || trimmed.startsWith("* ") -> RichBlock.Paragraph(
                text = trimmed.drop(2).trim(),
                style = ParagraphBlockStyle.BULLET,
                alignment = align
            )
            Regex("^\\d+\\.\\s+.*").matches(trimmed) -> RichBlock.Paragraph(
                text = trimmed.replaceFirst(Regex("^\\d+\\.\\s+"), ""),
                style = ParagraphBlockStyle.NUMBERED,
                alignment = align
            )
            trimmed.startsWith("> ") -> RichBlock.Paragraph(
                text = trimmed.removePrefix("> ").trim(),
                style = ParagraphBlockStyle.QUOTE,
                alignment = align
            )
            else -> RichBlock.Paragraph(text = rawLine.trimEnd(), alignment = align)
        }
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
                        val halfPts = (block.fontSizeSp * 2f).toInt().coerceIn(16, 96)

                        fun appendRun(
                            runText: String,
                            bold: Boolean,
                            italic: Boolean,
                            underline: Boolean,
                            strike: Boolean,
                            subscript: Boolean,
                            superscript: Boolean,
                            colorHex: String?,
                            hlHex: String?
                        ) {
                            if (runText.isEmpty()) return
                            append("<w:r><w:rPr>")
                            block.fontFamilyName?.takeIf { it.isNotBlank() }?.let { font ->
                                val escaped = escapeXml(font)
                                append("""<w:rFonts w:ascii="$escaped" w:hAnsi="$escaped"/>""")
                            }
                            if (bold) append("<w:b/>")
                            if (italic) append("<w:i/>")
                            if (underline) append("""<w:u w:val="single"/>""")
                            if (strike) append("<w:strike/>")
                            if (superscript) append("""<w:vertAlign w:val="superscript"/>""")
                            else if (subscript) append("""<w:vertAlign w:val="subscript"/>""")
                            append("""<w:sz w:val="$halfPts"/><w:szCs w:val="$halfPts"/>""")
                            colorHex?.removePrefix("#")?.takeIf { it.length == 6 }?.let { hex ->
                                append("""<w:color w:val="$hex"/>""")
                            }
                            hlHex?.let { hl ->
                                val wordHl = mapHexToWordHighlight(hl)
                                if (wordHl != null) append("""<w:highlight w:val="$wordHl"/>""")
                            }
                            append("</w:rPr>")
                            append("""<w:t xml:space="preserve">${escapeXml(runText)}</w:t>""")
                            append("</w:r>")
                        }

                        if (prefix.isNotEmpty()) {
                            appendRun(
                                runText = prefix,
                                bold = block.isBold,
                                italic = block.isItalic,
                                underline = false,
                                strike = false,
                                subscript = false,
                                superscript = false,
                                colorHex = block.textColorHex,
                                hlHex = null
                            )
                        }

                        if (block.spans.isEmpty() || block.text.isEmpty()) {
                            appendRun(
                                runText = block.text,
                                bold = block.isBold,
                                italic = block.isItalic,
                                underline = block.isUnderline,
                                strike = block.isStrikethrough,
                                subscript = false,
                                superscript = false,
                                colorHex = block.textColorHex,
                                hlHex = block.highlightColorHex
                            )
                        } else {
                            val segments = InlineSpanEngine.partition(block.spans, block.text.length)
                            segments.forEach { seg ->
                                appendRun(
                                    runText = block.text.substring(seg.start, seg.end),
                                    bold = block.isBold || seg.isBold,
                                    italic = block.isItalic || seg.isItalic,
                                    underline = block.isUnderline || seg.isUnderline,
                                    strike = block.isStrikethrough || seg.isStrikethrough,
                                    subscript = seg.isSubscript,
                                    superscript = seg.isSuperscript,
                                    colorHex = seg.textColorHex ?: block.textColorHex,
                                    hlHex = seg.highlightColorHex ?: block.highlightColorHex
                                )
                            }
                        }
                        append("</w:p>")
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

                    is RichBlock.Divider -> {
                        append("""<w:p><w:pPr><w:pBdr><w:bottom w:val="single" w:sz="6" w:space="1" w:color="CBD5E1"/></w:pBdr></w:pPr></w:p>""")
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
        var fontSizeSp: Float? = null
        var fontFamilyName: String? = null
        val paraSpans = mutableListOf<InlineSpan>()

        // Per-run `<w:r>` state so mixed formatting inside a single sentence is preserved 1:1
        var inRun = false
        var runStartOffset = 0
        var runBold = false
        var runItalic = false
        var runUnderline = false
        var runStrike = false
        var runSubscript = false
        var runSuperscript = false
        var runColorHex: String? = null
        var runHighlightHex: String? = null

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
                            paraSpans.clear()
                            paraStyle = ParagraphBlockStyle.BODY
                            paraAlign = RichTextAlign.LEFT
                            fontSizeSp = null
                            fontFamilyName = null
                            pendingImages.clear()
                        }
                        "r" -> if (inPara && !inTable) {
                            inRun = true
                            runStartOffset = paraText.length
                            runBold = false
                            runItalic = false
                            runUnderline = false
                            runStrike = false
                            runSubscript = false
                            runSuperscript = false
                            runColorHex = null
                            runHighlightHex = null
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
                        "b" -> if (inRun && parser.getAttributeValue(null, "val") != "0") runBold = true
                        "i" -> if (inRun && parser.getAttributeValue(null, "val") != "0") runItalic = true
                        "u" -> if (inRun && parser.getAttributeValue(null, "val") != "none") runUnderline = true
                        "strike" -> if (inRun && parser.getAttributeValue(null, "val") != "0") runStrike = true
                        "vertAlign" -> if (inRun) {
                            when (parser.getAttributeValue(null, "val").orEmpty().lowercase()) {
                                "subscript" -> runSubscript = true
                                "superscript" -> runSuperscript = true
                            }
                        }
                        "rFonts" -> if (inPara && fontFamilyName == null) {
                            val f = parser.getAttributeValue(null, "ascii")
                                ?: parser.getAttributeValue(null, "hAnsi")
                                ?: parser.getAttributeValue(null, "cs")
                            if (!f.isNullOrBlank()) fontFamilyName = f
                        }
                        "sz" -> if (inPara) {
                            val halfPts = parser.getAttributeValue(null, "val")?.toFloatOrNull()
                            if (halfPts != null && halfPts > 0f) fontSizeSp = (halfPts / 2f).coerceIn(10f, 36f)
                        }
                        "color" -> if (inRun) {
                            val c = parser.getAttributeValue(null, "val").orEmpty()
                            if (c.length == 6 && c.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                                runColorHex = "#$c"
                            }
                        }
                        "highlight" -> if (inRun) {
                            runHighlightHex = mapWordHighlightToHex(parser.getAttributeValue(null, "val").orEmpty())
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
                        "r" -> if (inRun) {
                            val runEndOffset = paraText.length
                            if (runEndOffset > runStartOffset) {
                                val span = InlineSpan(
                                    start = runStartOffset,
                                    end = runEndOffset,
                                    isBold = runBold,
                                    isItalic = runItalic,
                                    isUnderline = runUnderline,
                                    isStrikethrough = runStrike,
                                    isSubscript = runSubscript,
                                    isSuperscript = runSuperscript,
                                    textColorHex = runColorHex,
                                    highlightColorHex = runHighlightHex
                                )
                                if (span.hasAnyStyle()) paraSpans.add(span)
                            }
                            inRun = false
                        }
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
                                val normalizedSpans = InlineSpanEngine.normalize(paraSpans, text.length)
                                val singleFullSpan = normalizedSpans.singleOrNull()?.takeIf {
                                    it.start == 0 && it.end == text.length && !it.isSubscript && !it.isSuperscript
                                }
                                blocks.add(
                                    RichBlock.Paragraph(
                                        text = text,
                                        style = paraStyle,
                                        isBold = (singleFullSpan?.isBold == true) || paraStyle in setOf(
                                            ParagraphBlockStyle.TITLE,
                                            ParagraphBlockStyle.HEADING_1,
                                            ParagraphBlockStyle.HEADING_2
                                        ),
                                        isItalic = (singleFullSpan?.isItalic == true) || paraStyle == ParagraphBlockStyle.QUOTE,
                                        isUnderline = singleFullSpan?.isUnderline == true,
                                        isStrikethrough = singleFullSpan?.isStrikethrough == true,
                                        fontSizeSp = resolvedSize,
                                        fontFamilyName = fontFamilyName,
                                        textColorHex = singleFullSpan?.textColorHex,
                                        highlightColorHex = singleFullSpan?.highlightColorHex,
                                        alignment = paraAlign,
                                        spans = if (singleFullSpan != null) emptyList() else normalizedSpans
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
