package com.example.engine.office

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.core.model.DocumentFormat
import com.example.core.model.DocumentItem
import com.example.core.security.BoundedStreamReader
import com.example.core.storage.SafDocumentManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// --- 1. OOXML / ODF / RTF Document Engine ---

object DocxOdtRtfEngine {

    fun extractDocxText(input: InputStream): String {
        val docXml = readZipEntryText(input, "word/document.xml") ?: return ""
        return parseXmlParagraphs(docXml, paragraphTag = "p", textTag = "t", tableCellTag = "tc")
    }

    fun extractOdtText(input: InputStream): String {
        val contentXml = readZipEntryText(input, "content.xml") ?: return ""
        return parseXmlParagraphs(contentXml, paragraphTag = "p", textTag = null, tableCellTag = "table-cell")
    }

    fun extractRtfPlainText(rtf: String): String {
        val sb = StringBuilder()
        var i = 0
        var depth = 0
        var skipGroupDepth = Int.MAX_VALUE
        while (i < rtf.length) {
            val ch = rtf[i]
            when (ch) {
                '{' -> {
                    depth++
                    val lookahead = rtf.substring(i, minOf(rtf.length, i + 16))
                    if (lookahead.startsWith("{\\*") || lookahead.startsWith("{\\fonttbl") ||
                        lookahead.startsWith("{\\colortbl") || lookahead.startsWith("{\\stylesheet")
                    ) {
                        skipGroupDepth = minOf(skipGroupDepth, depth)
                    }
                    i++
                }
                '}' -> {
                    if (depth == skipGroupDepth) skipGroupDepth = Int.MAX_VALUE
                    depth--
                    i++
                }
                '\\' -> {
                    if (i + 1 >= rtf.length) break
                    val next = rtf[i + 1]
                    if (next == '\'' && i + 3 < rtf.length) {
                        val hex = rtf.substring(i + 2, i + 4)
                        val byteVal = hex.toIntOrNull(16)
                        if (byteVal != null && depth < skipGroupDepth) sb.append(byteVal.toChar())
                        i += 4
                    } else if (next == '\\' || next == '{' || next == '}') {
                        if (depth < skipGroupDepth) sb.append(next)
                        i += 2
                    } else {
                        var j = i + 1
                        while (j < rtf.length && rtf[j].isLetter()) j++
                        val word = rtf.substring(i + 1, j)
                        while (j < rtf.length && (rtf[j].isDigit() || rtf[j] == '-')) j++
                        if (j < rtf.length && rtf[j] == ' ') j++
                        if (depth < skipGroupDepth) {
                            if (word == "par" || word == "line") sb.append('\n')
                            else if (word == "tab") sb.append('\t')
                        }
                        i = j
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (depth < skipGroupDepth) sb.append(ch)
                    i++
                }
            }
        }
        return sb.toString().trim()
    }

    /**
     * Writes a standards-compliant OOXML (.docx) package preserving English & Nepali Devanagari Unicode.
     */
    fun buildDocxBytes(title: String, bodyText: String): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            writeZipText(
                zos,
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""
            )
            writeZipText(
                zos,
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""
            )
            val paragraphsXml = buildString {
                if (title.isNotBlank()) {
                    append("<w:p><w:r><w:rPr><w:b/><w:sz w:val=\"32\"/></w:rPr><w:t xml:space=\"preserve\">")
                    append(xmlEscape(title))
                    append("</w:t></w:r></w:p>\n")
                }
                bodyText.replace("\r\n", "\n").split("\n").forEach { line ->
                    val isHeading = line.startsWith("# ") || line.startsWith("## ")
                    val clean = line.removePrefix("## ").removePrefix("# ")
                    append("<w:p><w:r>")
                    if (isHeading) append("<w:rPr><w:b/><w:sz w:val=\"28\"/></w:rPr>")
                    append("<w:t xml:space=\"preserve\">")
                    append(xmlEscape(clean))
                    append("</w:t></w:r></w:p>\n")
                }
            }
            writeZipText(
                zos,
                "word/document.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $paragraphsXml
    <w:sectPr/>
  </w:body>
</w:document>"""
            )
        }
        return baos.toByteArray()
    }

    private fun parseXmlParagraphs(
        xml: String,
        paragraphTag: String,
        textTag: String?,
        tableCellTag: String
    ): String {
        val sb = StringBuilder()
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), "UTF-8")
        var inParagraph = false
        var inText = textTag == null
        var inCell = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name
                    if (name == paragraphTag || name == "h") inParagraph = true
                    if (name == tableCellTag) inCell = true
                    if (textTag != null && name == textTag) inText = true
                    if (name == "tab") sb.append('\t')
                    if (name == "br" || name == "line-break") sb.append('\n')
                }
                XmlPullParser.TEXT -> {
                    if (inParagraph && inText) sb.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name
                    if (textTag != null && name == textTag) inText = false
                    if (name == paragraphTag || name == "h") {
                        sb.append(if (inCell) "\t" else "\n")
                        inParagraph = false
                    }
                    if (name == tableCellTag) inCell = false
                    if (name == "tr" || name == "table-row") sb.append('\n')
                }
            }
            event = parser.next()
        }
        return sb.toString().replace(Regex("\n{3,}"), "\n\n").trim()
    }
}

// --- 2. Spreadsheet, CSV & Live Formula Evaluation Engine ---

data class WorksheetModel(
    val name: String,
    val rows: List<List<String>>
) {
    val rowCount: Int get() = rows.size
    val colCount: Int get() = rows.maxOfOrNull { it.size } ?: 0
}

data class WorkbookModel(
    val sheets: List<WorksheetModel>,
    val delimiter: Char = ','
)

object SpreadsheetFormulaEngine {

    fun detectDelimiter(sample: String): Char {
        val firstLine = sample.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val candidates = listOf(',', '\t', ';', '|')
        return candidates.maxByOrNull { delim -> firstLine.count { it == delim } }
            ?.takeIf { delim -> firstLine.count { it == delim } > 0 }
            ?: ','
    }

    fun parseCsv(rawText: String, forcedDelimiter: Char? = null): WorkbookModel {
        val text = rawText.removePrefix("\uFEFF")
        val delimiter = forcedDelimiter ?: detectDelimiter(text)
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                    cell.append('"')
                    i += 2
                }
                c == '"' -> {
                    inQuotes = !inQuotes
                    i++
                }
                !inQuotes && c == delimiter -> {
                    currentRow.add(cell.toString())
                    cell.clear()
                    i++
                }
                !inQuotes && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    currentRow.add(cell.toString())
                    cell.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                    i++
                }
                else -> {
                    cell.append(c)
                    i++
                }
            }
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            rows.add(currentRow.toList())
        }
        val maxCols = maxOf(4, rows.maxOfOrNull { it.size } ?: 4)
        val normalized = rows.map { row ->
            if (row.size < maxCols) row + List(maxCols - row.size) { "" } else row
        }.ifEmpty { List(8) { List(5) { "" } } }
        return WorkbookModel(listOf(WorksheetModel("Sheet1", normalized)), delimiter = delimiter)
    }

    fun serializeCsv(sheet: WorksheetModel, delimiter: Char = ','): String {
        return sheet.rows.joinToString("\n") { row ->
            row.joinToString(delimiter.toString()) { raw ->
                val needsQuotes = raw.contains(delimiter) || raw.contains('"') || raw.contains('\n')
                if (needsQuotes) "\"${raw.replace("\"", "\"\"")}\"" else raw
            }
        }
    }

    fun parseXlsx(input: InputStream): WorkbookModel {
        val entries = readAllZipEntries(input)
        val entriesLower = entries.entries.associate { it.key.lowercase() to it.value }
        val sharedStrings = entriesLower["xl/sharedstrings.xml"]?.let(::parseXlsxSharedStrings) ?: emptyList()
        val sheetNames = entriesLower["xl/workbook.xml"]?.let(::parseXlsxSheetNames) ?: emptyList()
        val sheetPaths = entries.keys
            .filter { Regex("^xl/worksheets/sheet\\d+\\.xml$", RegexOption.IGNORE_CASE).matches(it) }
            .sortedBy { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: Int.MAX_VALUE }

        val sheets = sheetPaths.mapIndexed { idx, path ->
            val xml = entries[path].orEmpty()
            val rows = parseXlsxWorksheet(xml, sharedStrings)
            val name = sheetNames.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: "Sheet${idx + 1}"
            WorksheetModel(name, rows)
        }.ifEmpty {
            listOf(WorksheetModel("Sheet1", List(8) { List(5) { "" } }))
        }
        return WorkbookModel(sheets)
    }

    private fun parseXlsxSheetNames(workbookXml: String): List<String> {
        val names = mutableListOf<String>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
            parser.setInput(ByteArrayInputStream(workbookXml.toByteArray(Charsets.UTF_8)), "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                    val name = parser.getAttributeValue(null, "name")
                    if (!name.isNullOrBlank()) names.add(name)
                }
                event = parser.next()
            }
        }
        return names
    }

    fun parseOds(input: InputStream): WorkbookModel {
        val contentXml = readZipEntryText(input, "content.xml")
            ?: return WorkbookModel(listOf(WorksheetModel("Sheet1", List(6) { List(4) { "" } })))
        val sheets = mutableListOf<WorksheetModel>()
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(ByteArrayInputStream(contentXml.toByteArray(Charsets.UTF_8)), "UTF-8")

        var sheetName = "Sheet1"
        var rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        var cellText = StringBuilder()
        var inCell = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "table" -> {
                        sheetName = parser.getAttributeValue(null, "name") ?: "Sheet${sheets.size + 1}"
                        rows = mutableListOf()
                    }
                    "table-row" -> currentRow = mutableListOf()
                    "table-cell" -> {
                        inCell = true
                        cellText = StringBuilder()
                    }
                }
                XmlPullParser.TEXT -> if (inCell) cellText.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name) {
                    "table-cell" -> {
                        if (inCell) currentRow.add(cellText.toString().trim())
                        inCell = false
                    }
                    "table-row" -> if (currentRow.any { it.isNotBlank() } && rows.size < 200) {
                        rows.add(currentRow.toList())
                    }
                    "table" -> {
                        val cols = maxOf(4, rows.maxOfOrNull { it.size } ?: 4)
                        val norm = rows.map { r -> if (r.size < cols) r + List(cols - r.size) { "" } else r }
                        sheets.add(WorksheetModel(sheetName, norm.ifEmpty { List(6) { List(cols) { "" } } }))
                    }
                }
            }
            event = parser.next()
        }
        return WorkbookModel(sheets.ifEmpty { listOf(WorksheetModel("Sheet1", List(6) { List(4) { "" } })) })
    }

    /**
     * Generates a valid OOXML (.xlsx) workbook preserving formulas and values.
     */
    fun buildXlsxBytes(workbook: WorkbookModel): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val sheetOverrides = workbook.sheets.indices.joinToString("\n") { i ->
                """  <Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
            }
            writeZipText(
                zos,
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
$sheetOverrides
</Types>"""
            )
            writeZipText(
                zos,
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            val sheetsXml = workbook.sheets.mapIndexed { idx, s ->
                """<sheet name="${xmlEscape(s.name)}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>"""
            }.joinToString("\n    ")
            writeZipText(
                zos,
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    $sheetsXml
  </sheets>
</workbook>"""
            )
            val wbRels = workbook.sheets.indices.joinToString("\n  ") { idx ->
                """<Relationship Id="rId${idx + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${idx + 1}.xml"/>"""
            }
            writeZipText(
                zos,
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  $wbRels
</Relationships>"""
            )

            workbook.sheets.forEachIndexed { sheetIdx, sheet ->
                val rowsXml = buildString {
                    sheet.rows.forEachIndexed { rIdx, row ->
                        append("<row r=\"${rIdx + 1}\">")
                        row.forEachIndexed { cIdx, raw ->
                            if (raw.isNotEmpty()) {
                                val ref = "${colIndexToLabel(cIdx)}${rIdx + 1}"
                                when {
                                    raw.startsWith("=") -> {
                                        val evaluated = evaluateCell(sheet, rIdx, cIdx)
                                        val num = evaluated.toDoubleOrNull()
                                        append("<c r=\"$ref\"><f>${xmlEscape(raw.drop(1))}</f>")
                                        if (num != null) append("<v>$num</v>")
                                        append("</c>")
                                    }
                                    raw.toDoubleOrNull() != null -> {
                                        append("<c r=\"$ref\"><v>$raw</v></c>")
                                    }
                                    else -> {
                                        append("<c r=\"$ref\" t=\"inlineStr\"><is><t>${xmlEscape(raw)}</t></is></c>")
                                    }
                                }
                            }
                        }
                        append("</row>\n")
                    }
                }
                writeZipText(
                    zos,
                    "xl/worksheets/sheet${sheetIdx + 1}.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>
    $rowsXml
  </sheetData>
</worksheet>"""
                )
            }
        }
        return baos.toByteArray()
    }

    /**
     * Real formula engine supporting cell references, ranges, arithmetic, and core Excel functions:
     * SUM, AVERAGE, COUNT, MIN, MAX, IF, VLOOKUP, INDEX, MATCH, ROUND, CONCAT.
     */
    fun evaluateCell(
        sheet: WorksheetModel,
        rowIndex: Int,
        colIndex: Int,
        visited: MutableSet<Pair<Int, Int>> = mutableSetOf()
    ): String {
        val raw = sheet.rows.getOrNull(rowIndex)?.getOrNull(colIndex)?.trim().orEmpty()
        if (!raw.startsWith("=")) return raw
        if (!visited.add(rowIndex to colIndex)) return "#CYCLE!"
        return try {
            val expr = raw.drop(1).trim()
            val result = evaluateExpression(expr, sheet, visited)
            formatFormulaValue(result)
        } catch (_: Exception) {
            "#ERR"
        } finally {
            visited.remove(rowIndex to colIndex)
        }
    }

    private fun evaluateExpression(
        expr: String,
        sheet: WorksheetModel,
        visited: MutableSet<Pair<Int, Int>>
    ): Any {
        val trimmed = expr.trim()
        // Quoted string literal
        if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length - 1)
        }

        // Function call e.g. SUM(B2:B6), IF(A1>10, "High", "Low")
        val fnMatch = Regex("^([A-Za-z_][A-Za-z0-9_]*)\\((.*)\\)$").matchEntire(trimmed)
        if (fnMatch != null) {
            val fnName = fnMatch.groupValues[1].uppercase(Locale.US)
            val args = splitTopLevelArgs(fnMatch.groupValues[2])
            return evaluateFunction(fnName, args, sheet, visited)
        }

        // Comparison operators for IF conditions
        val compOps = listOf(">=", "<=", "<>", "!=", "=", ">", "<")
        for (op in compOps) {
            val idx = findTopLevelOperator(trimmed, op)
            if (idx > 0) {
                val left = evaluateExpression(trimmed.substring(0, idx), sheet, visited)
                val right = evaluateExpression(trimmed.substring(idx + op.length), sheet, visited)
                val lNum = toDoubleOrNull(left)
                val rNum = toDoubleOrNull(right)
                return if (lNum != null && rNum != null) {
                    when (op) {
                        ">=" -> lNum >= rNum
                        "<=" -> lNum <= rNum
                        "<>", "!=" -> lNum != rNum
                        "=" -> lNum == rNum
                        ">" -> lNum > rNum
                        "<" -> lNum < rNum
                        else -> false
                    }
                } else {
                    val ls = left.toString()
                    val rs = right.toString()
                    when (op) {
                        "=" -> ls.equals(rs, ignoreCase = true)
                        "<>", "!=" -> !ls.equals(rs, ignoreCase = true)
                        else -> false
                    }
                }
            }
        }

        // Arithmetic (+, -, *, /)
        for (op in listOf("+", "-")) {
            val idx = findTopLevelOperatorLast(trimmed, op)
            if (idx > 0) {
                val left = toDoubleOrNull(evaluateExpression(trimmed.substring(0, idx), sheet, visited)) ?: 0.0
                val right = toDoubleOrNull(evaluateExpression(trimmed.substring(idx + 1), sheet, visited)) ?: 0.0
                return if (op == "+") left + right else left - right
            }
        }
        for (op in listOf("*", "/")) {
            val idx = findTopLevelOperatorLast(trimmed, op)
            if (idx > 0) {
                val left = toDoubleOrNull(evaluateExpression(trimmed.substring(0, idx), sheet, visited)) ?: 0.0
                val right = toDoubleOrNull(evaluateExpression(trimmed.substring(idx + 1), sheet, visited)) ?: 0.0
                return if (op == "*") left * right else if (right == 0.0) "#DIV/0!" else left / right
            }
        }

        // Single cell reference e.g. B2
        val cellRef = parseCellRef(trimmed)
        if (cellRef != null) {
            val value = evaluateCell(sheet, cellRef.first, cellRef.second, visited)
            return value.toDoubleOrNull() ?: value
        }

        return trimmed.toDoubleOrNull() ?: trimmed
    }

    private fun evaluateFunction(
        name: String,
        args: List<String>,
        sheet: WorksheetModel,
        visited: MutableSet<Pair<Int, Int>>
    ): Any {
        fun collectNumbers(argList: List<String>): List<Double> {
            val nums = mutableListOf<Double>()
            for (arg in argList) {
                val range = expandRange(arg.trim())
                if (range != null) {
                    range.forEach { (r, c) ->
                        evaluateCell(sheet, r, c, visited).toDoubleOrNull()?.let(nums::add)
                    }
                } else {
                    toDoubleOrNull(evaluateExpression(arg, sheet, visited))?.let(nums::add)
                }
            }
            return nums
        }

        fun collectValues(argList: List<String>): List<String> {
            val vals = mutableListOf<String>()
            for (arg in argList) {
                val range = expandRange(arg.trim())
                if (range != null) {
                    range.forEach { (r, c) -> vals.add(evaluateCell(sheet, r, c, visited)) }
                } else {
                    vals.add(formatFormulaValue(evaluateExpression(arg, sheet, visited)))
                }
            }
            return vals
        }

        fun matchesCriteria(cellValue: String, criteriaRaw: String): Boolean {
            val crit = criteriaRaw.trim()
            val numVal = cellValue.toDoubleOrNull()
            return when {
                crit.startsWith(">=") && numVal != null -> numVal >= (crit.drop(2).trim().toDoubleOrNull() ?: Double.MAX_VALUE)
                crit.startsWith("<=") && numVal != null -> numVal <= (crit.drop(2).trim().toDoubleOrNull() ?: -Double.MAX_VALUE)
                crit.startsWith("<>") -> !cellValue.equals(crit.drop(2).trim(), ignoreCase = true)
                crit.startsWith(">") && numVal != null -> numVal > (crit.drop(1).trim().toDoubleOrNull() ?: Double.MAX_VALUE)
                crit.startsWith("<") && numVal != null -> numVal < (crit.drop(1).trim().toDoubleOrNull() ?: -Double.MAX_VALUE)
                crit.startsWith("=") -> cellValue.equals(crit.drop(1).trim(), ignoreCase = true)
                else -> cellValue.equals(crit, ignoreCase = true)
            }
        }

        return when (name) {
            "SUM" -> collectNumbers(args).sum()
            "AVERAGE", "AVG" -> {
                val nums = collectNumbers(args)
                if (nums.isEmpty()) 0.0 else nums.average()
            }
            "MEDIAN" -> {
                val sorted = collectNumbers(args).sorted()
                when {
                    sorted.isEmpty() -> 0.0
                    sorted.size % 2 == 1 -> sorted[sorted.size / 2]
                    else -> (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
                }
            }
            "PRODUCT" -> {
                val nums = collectNumbers(args)
                if (nums.isEmpty()) 0.0 else nums.fold(1.0) { acc, v -> acc * v }
            }
            "COUNT" -> collectNumbers(args).size.toDouble()
            "COUNTA" -> collectValues(args).count { it.isNotBlank() }.toDouble()
            "COUNTBLANK" -> collectValues(args).count { it.isBlank() }.toDouble()
            "MIN" -> collectNumbers(args).minOrNull() ?: 0.0
            "MAX" -> collectNumbers(args).maxOrNull() ?: 0.0
            "ABS" -> kotlin.math.abs(toDoubleOrNull(evaluateExpression(args.getOrElse(0) { "0" }, sheet, visited)) ?: 0.0)
            "SQRT" -> {
                val v = toDoubleOrNull(evaluateExpression(args.getOrElse(0) { "0" }, sheet, visited)) ?: 0.0
                if (v < 0.0) "#NUM!" else kotlin.math.sqrt(v)
            }
            "POWER" -> {
                val b = toDoubleOrNull(evaluateExpression(args.getOrElse(0) { "0" }, sheet, visited)) ?: 0.0
                val e = toDoubleOrNull(evaluateExpression(args.getOrElse(1) { "1" }, sheet, visited)) ?: 1.0
                Math.pow(b, e)
            }
            "MOD" -> {
                val n = toDoubleOrNull(evaluateExpression(args.getOrElse(0) { "0" }, sheet, visited)) ?: 0.0
                val d = toDoubleOrNull(evaluateExpression(args.getOrElse(1) { "1" }, sheet, visited)) ?: 0.0
                if (d == 0.0) "#DIV/0!" else n % d
            }
            "INT" -> kotlin.math.floor(toDoubleOrNull(evaluateExpression(args.getOrElse(0) { "0" }, sheet, visited)) ?: 0.0)
            "ROUND" -> {
                val v = toDoubleOrNull(evaluateExpression(args.getOrElse(0) { "0" }, sheet, visited)) ?: 0.0
                val digits = (toDoubleOrNull(evaluateExpression(args.getOrElse(1) { "0" }, sheet, visited)) ?: 0.0).toInt()
                val factor = Math.pow(10.0, digits.toDouble())
                kotlin.math.round(v * factor) / factor
            }
            "ROUNDUP" -> {
                val v = toDoubleOrNull(evaluateExpression(args.getOrElse(0) { "0" }, sheet, visited)) ?: 0.0
                val digits = (toDoubleOrNull(evaluateExpression(args.getOrElse(1) { "0" }, sheet, visited)) ?: 0.0).toInt()
                val factor = Math.pow(10.0, digits.toDouble())
                if (v >= 0) kotlin.math.ceil(v * factor) / factor else kotlin.math.floor(v * factor) / factor
            }
            "ROUNDDOWN" -> {
                val v = toDoubleOrNull(evaluateExpression(args.getOrElse(0) { "0" }, sheet, visited)) ?: 0.0
                val digits = (toDoubleOrNull(evaluateExpression(args.getOrElse(1) { "0" }, sheet, visited)) ?: 0.0).toInt()
                val factor = Math.pow(10.0, digits.toDouble())
                if (v >= 0) kotlin.math.floor(v * factor) / factor else kotlin.math.ceil(v * factor) / factor
            }
            "IF" -> {
                val cond = evaluateExpression(args.getOrElse(0) { "false" }, sheet, visited)
                val truthy = when (cond) {
                    is Boolean -> cond
                    is Number -> cond.toDouble() != 0.0
                    else -> cond.toString().equals("true", ignoreCase = true)
                }
                val branch = if (truthy) args.getOrElse(1) { "" } else args.getOrElse(2) { "" }
                evaluateExpression(branch, sheet, visited)
            }
            "IFERROR" -> {
                val res = evaluateExpression(args.getOrElse(0) { "" }, sheet, visited)
                val s = formatFormulaValue(res)
                if (s.startsWith("#")) evaluateExpression(args.getOrElse(1) { "" }, sheet, visited) else res
            }
            "AND" -> args.all { arg ->
                val v = evaluateExpression(arg, sheet, visited)
                when (v) {
                    is Boolean -> v
                    is Number -> v.toDouble() != 0.0
                    else -> v.toString().equals("true", ignoreCase = true)
                }
            }
            "OR" -> args.any { arg ->
                val v = evaluateExpression(arg, sheet, visited)
                when (v) {
                    is Boolean -> v
                    is Number -> v.toDouble() != 0.0
                    else -> v.toString().equals("true", ignoreCase = true)
                }
            }
            "NOT" -> {
                val v = evaluateExpression(args.getOrElse(0) { "false" }, sheet, visited)
                val b = when (v) {
                    is Boolean -> v
                    is Number -> v.toDouble() != 0.0
                    else -> v.toString().equals("true", ignoreCase = true)
                }
                !b
            }
            "SUMIF" -> {
                if (args.size < 2) return "#VALUE!"
                val critRange = expandRange(args[0].trim()) ?: return "#REF!"
                val criteria = formatFormulaValue(evaluateExpression(args[1], sheet, visited))
                val sumRange = if (args.size >= 3) expandRange(args[2].trim()) ?: critRange else critRange
                var total = 0.0
                for (i in critRange.indices) {
                    val (cr, cc) = critRange[i]
                    if (matchesCriteria(evaluateCell(sheet, cr, cc, visited), criteria)) {
                        val target = sumRange.getOrNull(i) ?: continue
                        total += evaluateCell(sheet, target.first, target.second, visited).toDoubleOrNull() ?: 0.0
                    }
                }
                total
            }
            "COUNTIF" -> {
                if (args.size < 2) return "#VALUE!"
                val critRange = expandRange(args[0].trim()) ?: return "#REF!"
                val criteria = formatFormulaValue(evaluateExpression(args[1], sheet, visited))
                critRange.count { (r, c) -> matchesCriteria(evaluateCell(sheet, r, c, visited), criteria) }.toDouble()
            }
            "CONCAT", "CONCATENATE" -> args.joinToString("") { arg ->
                formatFormulaValue(evaluateExpression(arg, sheet, visited))
            }
            "UPPER" -> formatFormulaValue(evaluateExpression(args.getOrElse(0) { "" }, sheet, visited)).uppercase(Locale.ROOT)
            "LOWER" -> formatFormulaValue(evaluateExpression(args.getOrElse(0) { "" }, sheet, visited)).lowercase(Locale.ROOT)
            "TRIM" -> formatFormulaValue(evaluateExpression(args.getOrElse(0) { "" }, sheet, visited)).trim().replace(Regex("\\s+"), " ")
            "LEN" -> formatFormulaValue(evaluateExpression(args.getOrElse(0) { "" }, sheet, visited)).length.toDouble()
            "LEFT" -> {
                val s = formatFormulaValue(evaluateExpression(args.getOrElse(0) { "" }, sheet, visited))
                val n = (toDoubleOrNull(evaluateExpression(args.getOrElse(1) { "1" }, sheet, visited)) ?: 1.0).toInt().coerceAtLeast(0)
                s.take(n)
            }
            "RIGHT" -> {
                val s = formatFormulaValue(evaluateExpression(args.getOrElse(0) { "" }, sheet, visited))
                val n = (toDoubleOrNull(evaluateExpression(args.getOrElse(1) { "1" }, sheet, visited)) ?: 1.0).toInt().coerceAtLeast(0)
                s.takeLast(n)
            }
            "MID" -> {
                val s = formatFormulaValue(evaluateExpression(args.getOrElse(0) { "" }, sheet, visited))
                val start = ((toDoubleOrNull(evaluateExpression(args.getOrElse(1) { "1" }, sheet, visited)) ?: 1.0).toInt() - 1).coerceAtLeast(0)
                val len = (toDoubleOrNull(evaluateExpression(args.getOrElse(2) { "0" }, sheet, visited)) ?: 0.0).toInt().coerceAtLeast(0)
                if (start >= s.length) "" else s.substring(start, (start + len).coerceAtMost(s.length))
            }
            "PMT" -> {
                if (args.size < 3) return "#VALUE!"
                val rate = toDoubleOrNull(evaluateExpression(args[0], sheet, visited)) ?: 0.0
                val nper = toDoubleOrNull(evaluateExpression(args[1], sheet, visited)) ?: 0.0
                val pv = toDoubleOrNull(evaluateExpression(args[2], sheet, visited)) ?: 0.0
                if (nper == 0.0) "#DIV/0!"
                else if (rate == 0.0) -pv / nper
                else {
                    val pvif = Math.pow(1.0 + rate, nper)
                    -(pv * rate * pvif) / (pvif - 1.0)
                }
            }
            "TODAY" -> java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
            "NOW" -> java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(java.util.Date())
            "XLOOKUP" -> {
                if (args.size < 3) return "#N/A"
                val lookup = formatFormulaValue(evaluateExpression(args[0], sheet, visited))
                val lookupCells = expandRange(args[1].trim()) ?: return "#REF!"
                val returnCells = expandRange(args[2].trim()) ?: return "#REF!"
                val notFound = if (args.size >= 4) formatFormulaValue(evaluateExpression(args[3], sheet, visited)) else "#N/A"
                val idx = lookupCells.indexOfFirst { (r, c) -> evaluateCell(sheet, r, c, visited).equals(lookup, ignoreCase = true) }
                if (idx >= 0 && idx < returnCells.size) {
                    val (rr, rc) = returnCells[idx]
                    evaluateCell(sheet, rr, rc, visited)
                } else notFound
            }
            "VLOOKUP" -> {
                if (args.size < 3) return "#N/A"
                val lookup = formatFormulaValue(evaluateExpression(args[0], sheet, visited))
                val range = expandRangeRect(args[1].trim()) ?: return "#REF!"
                val colOffset = (toDoubleOrNull(evaluateExpression(args[2], sheet, visited))?.toInt() ?: 1) - 1
                val targetCol = range.second.first + colOffset
                for (r in range.first.first..range.first.second) {
                    val keyVal = evaluateCell(sheet, r, range.second.first, visited)
                    if (keyVal.equals(lookup, ignoreCase = true)) {
                        return evaluateCell(sheet, r, targetCol, visited)
                    }
                }
                "#N/A"
            }
            "INDEX" -> {
                if (args.size < 2) return "#REF!"
                val range = expandRangeRect(args[0].trim()) ?: return "#REF!"
                val rOffset = (toDoubleOrNull(evaluateExpression(args[1], sheet, visited))?.toInt() ?: 1) - 1
                val cOffset = if (args.size >= 3) {
                    (toDoubleOrNull(evaluateExpression(args[2], sheet, visited))?.toInt() ?: 1) - 1
                } else 0
                evaluateCell(sheet, range.first.first + rOffset, range.second.first + cOffset, visited)
            }
            "MATCH" -> {
                if (args.size < 2) return "#N/A"
                val lookup = formatFormulaValue(evaluateExpression(args[0], sheet, visited))
                val cells = expandRange(args[1].trim()) ?: return "#REF!"
                val idx = cells.indexOfFirst { (r, c) ->
                    evaluateCell(sheet, r, c, visited).equals(lookup, ignoreCase = true)
                }
                if (idx >= 0) (idx + 1).toDouble() else "#N/A"
            }
            else -> "#NAME?"
        }
    }

    fun colIndexToLabel(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.toString()
    }

    fun parseCellRef(ref: String): Pair<Int, Int>? {
        val m = Regex("^\\$?([A-Za-z]+)\\$?([0-9]+)$").matchEntire(ref.trim()) ?: return null
        val colStr = m.groupValues[1].uppercase(Locale.US)
        val rowNum = m.groupValues[2].toIntOrNull() ?: return null
        if (rowNum <= 0) return null
        var col = 0
        colStr.forEach { ch -> col = col * 26 + (ch - 'A' + 1) }
        return (rowNum - 1) to (col - 1)
    }

    private fun expandRangeRect(spec: String): Pair<Pair<Int, Int>, Pair<Int, Int>>? {
        val parts = spec.split(":")
        if (parts.size != 2) return null
        val start = parseCellRef(parts[0]) ?: return null
        val end = parseCellRef(parts[1]) ?: return null
        val rMin = minOf(start.first, end.first)
        val rMax = maxOf(start.first, end.first)
        val cMin = minOf(start.second, end.second)
        val cMax = maxOf(start.second, end.second)
        return (rMin to rMax) to (cMin to cMax)
    }

    private fun expandRange(spec: String): List<Pair<Int, Int>>? {
        val rect = expandRangeRect(spec) ?: return null
        val list = mutableListOf<Pair<Int, Int>>()
        for (r in rect.first.first..rect.first.second) {
            for (c in rect.second.first..rect.second.second) {
                list.add(r to c)
            }
        }
        return list
    }

    private fun splitTopLevelArgs(argStr: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var depth = 0
        var inQuote = false
        for (ch in argStr) {
            when {
                ch == '"' -> {
                    inQuote = !inQuote
                    cur.append(ch)
                }
                !inQuote && ch == '(' -> {
                    depth++
                    cur.append(ch)
                }
                !inQuote && ch == ')' -> {
                    depth--
                    cur.append(ch)
                }
                !inQuote && depth == 0 && ch == ',' -> {
                    out.add(cur.toString().trim())
                    cur.clear()
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString().trim())
        return out
    }

    private fun findTopLevelOperator(expr: String, op: String): Int {
        var depth = 0
        var inQuote = false
        for (i in 0..(expr.length - op.length)) {
            val ch = expr[i]
            if (ch == '"') inQuote = !inQuote
            else if (!inQuote && ch == '(') depth++
            else if (!inQuote && ch == ')') depth--
            else if (!inQuote && depth == 0 && expr.startsWith(op, i)) return i
        }
        return -1
    }

    private fun findTopLevelOperatorLast(expr: String, op: String): Int {
        var depth = 0
        var inQuote = false
        var last = -1
        for (i in 0..(expr.length - op.length)) {
            val ch = expr[i]
            if (ch == '"') inQuote = !inQuote
            else if (!inQuote && ch == '(') depth++
            else if (!inQuote && ch == ')') depth--
            else if (!inQuote && depth == 0 && expr.startsWith(op, i)) last = i
        }
        return last
    }

    private fun toDoubleOrNull(v: Any?): Double? = when (v) {
        is Number -> v.toDouble()
        is String -> v.trim().toDoubleOrNull()
        else -> null
    }

    private fun formatFormulaValue(v: Any): String = when (v) {
        is Boolean -> if (v) "TRUE" else "FALSE"
        is Double -> {
            if (v % 1.0 == 0.0 && kotlin.math.abs(v) < 1e12) v.toLong().toString()
            else String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
        }
        else -> v.toString()
    }

    private fun parseXlsxSharedStrings(xml: String): List<String> {
        val list = mutableListOf<String>()
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), "UTF-8")
        var inSi = false
        var inT = false
        val sb = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "si") { inSi = true; sb.clear() }
                    if (parser.name == "t" && inSi) inT = true
                }
                XmlPullParser.TEXT -> if (inT) sb.append(parser.text)
                XmlPullParser.END_TAG -> {
                    if (parser.name == "t") inT = false
                    if (parser.name == "si") { list.add(sb.toString()); inSi = false }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseXlsxWorksheet(xml: String, sharedStrings: List<String>): List<List<String>> {
        val grid = mutableMapOf<Pair<Int, Int>, String>()
        var maxR = 0
        var maxC = 0
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), "UTF-8")
        var currentRef: Pair<Int, Int>? = null
        var currentRowIndex = -1
        var nextColInRow = 0
        var cellType = ""
        var currentTag = ""
        var formulaBuf = StringBuilder()
        var valueBuf = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    if (currentTag == "row") {
                        val rowAttr = parser.getAttributeValue(null, "r")?.toIntOrNull()
                        currentRowIndex = if (rowAttr != null && rowAttr >= 1) rowAttr - 1 else currentRowIndex + 1
                        nextColInRow = 0
                    } else if (currentTag == "c") {
                        val parsedRef = parser.getAttributeValue(null, "r")?.let(::parseCellRef)
                        currentRef = parsedRef ?: (currentRowIndex.coerceAtLeast(0) to nextColInRow)
                        nextColInRow = currentRef.second + 1
                        cellType = parser.getAttributeValue(null, "t").orEmpty()
                        formulaBuf = StringBuilder()
                        valueBuf = StringBuilder()
                    }
                }
                XmlPullParser.TEXT -> {
                    when (currentTag) {
                        "f" -> formulaBuf.append(parser.text)
                        "v", "t" -> valueBuf.append(parser.text)
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "c" && currentRef != null) {
                        val value = when {
                            formulaBuf.isNotEmpty() -> "=${formulaBuf.toString().trim()}"
                            cellType == "s" -> {
                                val idx = valueBuf.toString().trim().toIntOrNull()
                                if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                            }
                            cellType == "b" -> if (valueBuf.toString().trim() == "1") "TRUE" else "FALSE"
                            else -> valueBuf.toString()
                        }
                        if (currentRef.first < 5_000 && currentRef.second < 100) {
                            grid[currentRef] = value
                            maxR = maxOf(maxR, currentRef.first)
                            maxC = maxOf(maxC, currentRef.second)
                        }
                        currentRef = null
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        val rowCount = maxOf(8, maxR + 1)
        val colCount = maxOf(5, maxC + 1)
        return List(rowCount) { r -> List(colCount) { c -> grid[r to c].orEmpty() } }
    }
}

// --- 3. Presentation Deck Engine (PPTX / ODP + Export Deck to PDF) ---

data class SlideItemModel(
    val number: Int,
    val title: String,
    val body: String,
    val speakerNotes: String = "",
    val embeddedImageBytes: ByteArray? = null,
    val aspectRatio: Float = 16f / 9f,
    val backgroundColorHex: String = "#FFFFFF",
    val backgroundImageBytes: ByteArray? = null,
    val visualElements: List<SlideVisualElement> = emptyList()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SlideItemModel) return false
        return number == other.number && title == other.title && body == other.body &&
            speakerNotes == other.speakerNotes &&
            aspectRatio == other.aspectRatio &&
            backgroundColorHex == other.backgroundColorHex &&
            visualElements == other.visualElements &&
            ((embeddedImageBytes == null && other.embeddedImageBytes == null) ||
                (embeddedImageBytes != null && other.embeddedImageBytes != null && embeddedImageBytes.contentEquals(other.embeddedImageBytes))) &&
            ((backgroundImageBytes == null && other.backgroundImageBytes == null) ||
                (backgroundImageBytes != null && other.backgroundImageBytes != null && backgroundImageBytes.contentEquals(other.backgroundImageBytes)))
    }
    override fun hashCode(): Int =
        listOf(number, title, body, speakerNotes, aspectRatio, backgroundColorHex, visualElements).hashCode() * 31 +
            (embeddedImageBytes?.contentHashCode() ?: 0)
}

object PresentationDeckEngine {

    fun parsePptx(input: InputStream): List<SlideItemModel> {
        val xmlEntries = mutableMapOf<String, String>()
        val relEntries = mutableMapOf<String, String>()
        val mediaByPath = mutableMapOf<String, ByteArray>()
        var totalMedia = 0L
        val maxMedia = 15 * 1024 * 1024L

        ZipInputStream(input).use { zis ->
            var count = 0
            while (true) {
                val entry = zis.nextEntry ?: break
                count++
                if (count > BoundedStreamReader.DEFAULT_MAX_ZIP_ENTRIES) break
                if (!BoundedStreamReader.isSafeZipEntryName(entry.name) || entry.isDirectory) continue
                val name = entry.name.trimStart('/')
                val lower = name.lowercase()
                when {
                    lower.endsWith(".xml") -> {
                        xmlEntries[name] = BoundedStreamReader.readBytesBounded(
                            zis, BoundedStreamReader.DEFAULT_MAX_XML_ENTRY_BYTES, name
                        ).toString(Charsets.UTF_8)
                    }
                    lower.endsWith(".rels") -> {
                        relEntries[lower] = BoundedStreamReader.readBytesBounded(
                            zis, 1024 * 1024, name
                        ).toString(Charsets.UTF_8)
                    }
                    lower.startsWith("ppt/media/") -> {
                        val rem = (maxMedia - totalMedia).coerceAtLeast(0L).toInt()
                        if (rem > 0) {
                            runCatching {
                                val bytes = BoundedStreamReader.readBytesBounded(zis, minOf(rem, 4 * 1024 * 1024), name)
                                totalMedia += bytes.size
                                mediaByPath[lower] = bytes
                            }
                        }
                    }
                }
            }
        }

        val entriesLower = xmlEntries.entries.associate { it.key.lowercase() to it.value }
        val (slideW, slideH) = PptxVisualSlideParser.parseSlideSize(entriesLower["ppt/presentation.xml"])
        val themeColors = PptxVisualSlideParser.parseThemeColors(
            entriesLower.entries.firstOrNull { it.key.startsWith("ppt/theme/theme") && it.key.endsWith(".xml") }?.value
        )
        val slideKeys = xmlEntries.keys
            .filter { Regex("^ppt/slides/slide\\d+\\.xml$", RegexOption.IGNORE_CASE).matches(it) }
            .sortedBy { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: 0 }

        return slideKeys.mapIndexed { idx, key ->
            val slideNum = idx + 1
            val rawNum = Regex("\\d+").find(key)?.value?.toIntOrNull() ?: slideNum
            val slideXml = xmlEntries[key].orEmpty()
            val relsKey = "ppt/slides/_rels/slide$rawNum.xml.rels"
            val notesKey = "ppt/notesslides/notesslide$rawNum.xml"
            val notes = entriesLower[notesKey]?.let { extractPptxParagraphs(it).joinToString("\n") }.orEmpty()

            val visual = PptxVisualSlideParser.parseVisualSlide(
                slideXml = slideXml,
                slideRelsXml = relEntries[relsKey],
                slideWidthEmu = slideW,
                slideHeightEmu = slideH,
                themeColors = themeColors,
                xmlEntriesLower = entriesLower,
                relEntriesLower = relEntries,
                mediaByPath = mediaByPath,
                slideNumber = slideNum
            )
            val firstImage = visual.elements.filterIsInstance<SlideVisualElement.ImageBox>().firstOrNull()?.imageBytes

            SlideItemModel(
                number = slideNum,
                title = visual.extractedTitle,
                body = visual.extractedBody,
                speakerNotes = notes,
                embeddedImageBytes = firstImage,
                aspectRatio = visual.aspectRatio,
                backgroundColorHex = visual.backgroundColorHex,
                backgroundImageBytes = visual.backgroundImageBytes,
                visualElements = visual.elements
            )
        }.ifEmpty {
            listOf(SlideItemModel(1, "Slide 1", "Tap Edit to add slide content and speaker notes."))
        }
    }

    /**
     * Builds a valid OOXML `.pptx` presentation archive preserving all slides, titles,
     * body paragraphs, and speaker notes.
     */
    fun buildPptxBytes(slides: List<SlideItemModel>): ByteArray {
        val safeSlides = slides.ifEmpty { listOf(SlideItemModel(1, "Slide 1", "")) }
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val slideOverrides = safeSlides.indices.joinToString("\n") { i ->
                """  <Override PartName="/ppt/slides/slide${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>"""
            }
            val notesOverrides = safeSlides.indices.joinToString("\n") { i ->
                """  <Override PartName="/ppt/notesSlides/notesSlide${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.notesSlide+xml"/>"""
            }
            writeZipText(
                zos,
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
$slideOverrides
$notesOverrides
</Types>"""
            )
            writeZipText(
                zos,
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>"""
            )
            val sldIdXml = safeSlides.indices.joinToString("") { i ->
                """<p:sldId id="${256 + i}" r:id="rId${i + 1}"/>"""
            }
            writeZipText(
                zos,
                "ppt/presentation.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:sldIdLst>$sldIdXml</p:sldIdLst>
  <p:sldSz cx="12192000" cy="6858000"/>
  <p:notesSz cx="6858000" cy="9144000"/>
</p:presentation>"""
            )
            val presRels = safeSlides.indices.joinToString("\n") { i ->
                """  <Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide${i + 1}.xml"/>"""
            }
            writeZipText(
                zos,
                "ppt/_rels/presentation.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
$presRels
</Relationships>"""
            )
            safeSlides.forEachIndexed { i, slide ->
                val num = i + 1
                val bodyParas = slide.body.split('\n').filter { it.isNotBlank() }.joinToString("") { line ->
                    """<a:p><a:r><a:rPr lang="en-US" sz="2000"/><a:t>${xmlEscape(line)}</a:t></a:r></a:p>"""
                }.ifEmpty { """<a:p><a:endParaRPr lang="en-US"/></a:p>""" }

                writeZipText(
                    zos,
                    "ppt/slides/slide$num.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld><p:spTree>
    <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
    <p:grpSpPr/>
    <p:sp>
      <p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
      <p:spPr><a:xfrm><a:off x="457200" y="365760"/><a:ext cx="11277600" cy="1143000"/></a:xfrm></p:spPr>
      <p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang="en-US" sz="3600" b="1"/><a:t>${xmlEscape(slide.title)}</a:t></a:r></a:p></p:txBody>
    </p:sp>
    <p:sp>
      <p:nvSpPr><p:cNvPr id="3" name="Body"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
      <p:spPr><a:xfrm><a:off x="457200" y="1700000"/><a:ext cx="11277600" cy="4600000"/></a:xfrm></p:spPr>
      <p:txBody><a:bodyPr/><a:lstStyle/>$bodyParas</p:txBody>
    </p:sp>
  </p:spTree></p:cSld>
</p:sld>"""
                )
                writeZipText(
                    zos,
                    "ppt/notesSlides/notesSlide$num.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:notes xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld><p:spTree>
    <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
    <p:grpSpPr/>
    <p:sp>
      <p:nvSpPr><p:cNvPr id="2" name="Notes"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
      <p:spPr/>
      <p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:t>${xmlEscape(slide.speakerNotes)}</a:t></a:r></a:p></p:txBody>
    </p:sp>
  </p:spTree></p:cSld>
</p:notes>"""
                )
            }
        }
        return baos.toByteArray()
    }

    private fun extractPptxParagraphs(xml: String): List<String> {
        if (xml.isBlank()) return emptyList()
        val result = mutableListOf<String>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
            parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), "UTF-8")
            var inP = false
            var inT = false
            val curPara = StringBuilder()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name == "p") { inP = true; curPara.clear() }
                        else if (parser.name == "t" && inP) inT = true
                        else if (parser.name == "br" && inP) curPara.append('\n')
                    }
                    XmlPullParser.TEXT -> if (inT) curPara.append(parser.text)
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "t") inT = false
                        else if (parser.name == "p" && inP) {
                            val trimmed = curPara.toString().trim()
                            if (trimmed.isNotEmpty()) result.add(trimmed)
                            inP = false
                        }
                    }
                }
                event = parser.next()
            }
        }
        return result
    }

    fun parseOdp(input: InputStream): List<SlideItemModel> {
        val contentXml = readZipEntryText(input, "content.xml")
            ?: return listOf(SlideItemModel(1, "Slide 1", ""))
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(ByteArrayInputStream(contentXml.toByteArray(Charsets.UTF_8)), "UTF-8")
        val slides = mutableListOf<SlideItemModel>()
        var inPage = false
        var pageTexts = mutableListOf<String>()
        val cur = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "page") { inPage = true; pageTexts = mutableListOf() }
                    if (parser.name == "p" && inPage) cur.clear()
                }
                XmlPullParser.TEXT -> if (inPage) cur.append(parser.text)
                XmlPullParser.END_TAG -> {
                    if (parser.name == "p" && inPage) {
                        val t = cur.toString().trim()
                        if (t.isNotEmpty()) pageTexts.add(t)
                        cur.clear()
                    }
                    if (parser.name == "page") {
                        val num = slides.size + 1
                        slides.add(
                            SlideItemModel(
                                number = num,
                                title = pageTexts.firstOrNull() ?: "Slide $num",
                                body = pageTexts.drop(1).joinToString("\n")
                            )
                        )
                        inPage = false
                    }
                }
            }
            event = parser.next()
        }
        return slides.ifEmpty { listOf(SlideItemModel(1, "Slide 1", "")) }
    }

    suspend fun exportDeckToPdf(
        safManager: SafDocumentManager,
        baseName: String,
        slides: List<SlideItemModel>
    ): Result<DocumentItem> = withContext(Dispatchers.IO) {
        runCatching {
            val pdfDoc = PdfDocument()
            val pageW = 842 // A4 Landscape 72dpi
            val pageH = 595
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 26f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 16f
            }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B")
                textSize = 11f
            }
            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1A56DB")
            }

            try {
                slides.forEachIndexed { idx, slide ->
                    val page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create())
                    val c = page.canvas
                    c.drawColor(Color.WHITE)
                    c.drawRect(0f, 0f, pageW.toFloat(), 10f, accentPaint)

                    val titleLayout = StaticLayout.Builder
                        .obtain(slide.title, 0, slide.title.length, titlePaint, pageW - 96)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .build()
                    c.save()
                    c.translate(48f, 44f)
                    titleLayout.draw(c)
                    c.restore()

                    val bodyStartY = 44f + titleLayout.height + 24f
                    val bodyLayout = StaticLayout.Builder
                        .obtain(slide.body, 0, slide.body.length, bodyPaint, pageW - 96)
                        .setLineSpacing(6f, 1.15f)
                        .build()
                    c.save()
                    c.translate(48f, bodyStartY)
                    bodyLayout.draw(c)
                    c.restore()

                    c.drawText("MindSparQ Office · Slide ${idx + 1} / ${slides.size}", 48f, pageH - 24f, footerPaint)
                    pdfDoc.finishPage(page)
                }

                val clean = baseName.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_").ifBlank { "Presentation" }
                val targetFile = File(safManager.localDocumentsDir, "${clean}_slides_${System.currentTimeMillis() % 10000}.pdf")
                val tmpFile = File(safManager.localDocumentsDir, "${targetFile.name}.tmp")
                FileOutputStream(tmpFile).use { pdfDoc.writeTo(it) }
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                val uri = Uri.fromFile(targetFile)
                safManager.inspectUri(uri, folderLabel = "MindSparQ Exports", isAppLocal = true)
                    ?.copy(pageCount = slides.size)
                    ?: throw IllegalStateException("Failed to index exported slides PDF.")
            } finally {
                pdfDoc.close()
            }
        }
    }

    private fun extractTextRunsFromXml(xml: String, tagName: String): List<String> {
        val out = mutableListOf<String>()
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), "UTF-8")
        var inParagraph = false
        var inText = false
        val para = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "p") { inParagraph = true; para.clear() }
                    if (parser.name == tagName && inParagraph) inText = true
                }
                XmlPullParser.TEXT -> if (inText) para.append(parser.text)
                XmlPullParser.END_TAG -> {
                    if (parser.name == tagName) inText = false
                    if (parser.name == "p") {
                        val line = para.toString().trim()
                        if (line.isNotEmpty()) out.add(line)
                        inParagraph = false
                    }
                }
            }
            event = parser.next()
        }
        return out
    }
}

// --- 4. Code, Data & SAP Export Validator / Formatter ---

object CodeDataValidator {

    fun validateAndFormat(format: DocumentFormat, content: String): Pair<Boolean, String> {
        val trimmed = content.trim()
        return when (format) {
            DocumentFormat.JSON -> runCatching {
                val formatted = when {
                    trimmed.startsWith("{") -> JSONObject(trimmed).toString(2)
                    trimmed.startsWith("[") -> JSONArray(trimmed).toString(2)
                    else -> throw IllegalArgumentException("JSON must begin with { or [")
                }
                true to formatted
            }.getOrElse { false to "Invalid JSON: ${it.localizedMessage}" }

            DocumentFormat.XML -> runCatching {
                val parser = XmlPullParserFactory.newInstance().newPullParser()
                parser.setInput(ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)), "UTF-8")
                var tagCount = 0
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG) tagCount++
                    event = parser.next()
                }
                val isSapIdoc = content.contains("IDOC", ignoreCase = true) || content.contains("EDI_DC40")
                val hint = if (isSapIdoc) "Valid SAP IDoc / XML ($tagCount elements)" else "Well-formed XML ($tagCount elements)"
                true to hint
            }.getOrElse { false to "Malformed XML: ${it.localizedMessage}" }

            DocumentFormat.SQL -> {
                val statements = trimmed.split(";").count { it.isNotBlank() }
                true to "SQL script parsed ($statements statement(s))"
            }

            else -> true to "${content.lines().size} lines · ${content.length} characters"
        }
    }
}

// --- 5. Zip-Slip-Safe Archive Browser & Extractor ---

data class ArchiveEntryInfo(
    val name: String,
    val sizeBytes: Long,
    val compressedBytes: Long,
    val isDirectory: Boolean
)

object ZipArchiveEngine {

    fun listEntries(input: InputStream, format: DocumentFormat): List<ArchiveEntryInfo> {
        if (format == DocumentFormat.ARCHIVE_GZ) {
            val previewSize = GZIPInputStream(input).use { gz ->
                val buf = ByteArray(8192)
                var total = 0L
                while (true) {
                    val r = gz.read(buf)
                    if (r <= 0) break
                    total += r
                }
                total
            }
            return listOf(ArchiveEntryInfo("decompressed_stream", previewSize, 0L, false))
        }

        val entries = mutableListOf<ArchiveEntryInfo>()
        ZipInputStream(input).use { zis ->
            while (entries.size < 300) {
                val entry = zis.nextEntry ?: break
                entries.add(
                    ArchiveEntryInfo(
                        name = entry.name,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        compressedBytes = entry.compressedSize.coerceAtLeast(0L),
                        isDirectory = entry.isDirectory
                    )
                )
            }
        }
        return entries
    }

    /**
     * Extracts ZIP entries into a dedicated workspace subfolder with strict Zip-Slip canonical path validation.
     */
    fun extractSafely(input: InputStream, destinationDir: File): List<File> {
        destinationDir.mkdirs()
        val destCanonical = destinationDir.canonicalPath + File.separator
        val extracted = mutableListOf<File>()
        var totalBytes = 0L
        val maxTotalBytes = 50L * 1024L * 1024L // 50MB zip-bomb guard

        ZipInputStream(input).use { zis ->
            while (extracted.size < 100) {
                val entry = zis.nextEntry ?: break
                if (entry.isDirectory) continue
                val targetFile = File(destinationDir, entry.name)
                val targetCanonical = targetFile.canonicalPath
                if (!targetCanonical.startsWith(destCanonical)) {
                    throw SecurityException("Blocked unsafe archive path traversal: ${entry.name}")
                }
                targetFile.parentFile?.mkdirs()
                FileOutputStream(targetFile).use { fos ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val read = zis.read(buf)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > maxTotalBytes) {
                            throw SecurityException("Archive exceeds safe 50 MB extraction limit.")
                        }
                        fos.write(buf, 0, read)
                    }
                }
                extracted.add(targetFile)
            }
        }
        return extracted
    }
}

// --- Shared ZIP & XML Helpers ---

private fun readZipEntryText(input: InputStream, targetPath: String): String? {
    return BoundedStreamReader.readZipEntryTextBounded(input, targetPath)
}

private fun readAllZipEntries(input: InputStream): Map<String, String> {
    return BoundedStreamReader.readAllZipXmlEntriesBounded(input)
}

private fun writeZipText(zos: ZipOutputStream, entryName: String, content: String) {
    zos.putNextEntry(ZipEntry(entryName))
    zos.write(content.toByteArray(Charsets.UTF_8))
    zos.closeEntry()
}

private fun xmlEscape(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&apos;")
