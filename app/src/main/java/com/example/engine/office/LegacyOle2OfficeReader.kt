package com.example.engine.office

import com.example.core.security.BoundedStreamReader
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin, bounded OLE2 Compound File Binary (MS-CFB) reader for legacy
 * Microsoft Office 97-2003 documents:
 * - `.doc` (Word 97-2003): extracts clean UTF-16LE / CP1252 paragraphs from OLE2 stream
 * - `.xls` (Excel 97-2003 BIFF8): parses Workbook/Book stream (BOUNDSHEET, SST, LABELSST, NUMBER, RK, LABEL)
 * - `.ppt` (PowerPoint 97-2003): parses PowerPoint Document stream (TextCharsAtom 0x0FA0, TextBytesAtom 0x0FA8)
 */
object LegacyOle2OfficeReader {

    private const val MAX_OLE2_BYTES = 25 * 1024 * 1024 // 25 MB safety cap
    private val OLE2_SIG = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte()
    )

    fun extractDocText(input: InputStream): String {
        val bytes = BoundedStreamReader.readBytesBounded(input, MAX_OLE2_BYTES, "DOC file")
        if (bytes.size < 512) return ""
        val streams = readOle2Streams(bytes)
        val wordBytes = streams["WordDocument"] ?: bytes
        val text = extractReadableOfficeText(wordBytes)
        return text.ifBlank {
            "Legacy Word 97-2003 (.doc) file opened.\n" +
                "Tip: Save a copy as .docx for full modern editing."
        }
    }

    fun parseXls(input: InputStream): WorkbookModel {
        val bytes = BoundedStreamReader.readBytesBounded(input, MAX_OLE2_BYTES, "XLS file")
        val streams = readOle2Streams(bytes)
        val wbBytes = streams["Workbook"] ?: streams["Book"]
        if (wbBytes != null && wbBytes.size >= 8) {
            val parsed = parseBiff8Workbook(wbBytes)
            if (parsed.sheets.isNotEmpty()) return parsed
        }
        // Fallback: surface readable strings if BIFF stream was non-standard/encrypted
        val fallbackLines = extractReadableOfficeText(wbBytes ?: bytes)
            .lines()
            .filter { it.isNotBlank() }
            .take(200)
            .map { listOf(it) }
            .ifEmpty { listOf(listOf("Legacy Excel (.xls) opened — no readable unencrypted cells found.")) }
        return WorkbookModel(listOf(WorksheetModel("Sheet1", normalizeGrid(fallbackLines))))
    }

    fun parsePpt(input: InputStream): List<SlideItemModel> {
        val bytes = BoundedStreamReader.readBytesBounded(input, MAX_OLE2_BYTES, "PPT file")
        val streams = readOle2Streams(bytes)
        val pptBytes = streams["PowerPoint Document"] ?: bytes
        val slides = parsePptAtoms(pptBytes)
        if (slides.isNotEmpty()) return slides

        val fallbackText = extractReadableOfficeText(pptBytes)
        return if (fallbackText.isNotBlank()) {
            listOf(SlideItemModel(1, "Slide 1", fallbackText))
        } else {
            listOf(SlideItemModel(1, "Slide 1", "Legacy PowerPoint (.ppt) opened."))
        }
    }

    // --- Minimal MS-CFB (OLE2) Directory & Stream Extractor ---

    private fun readOle2Streams(data: ByteArray): Map<String, ByteArray> {
        if (data.size < 512) return emptyMap()
        for (i in OLE2_SIG.indices) {
            if (data[i] != OLE2_SIG[i]) return emptyMap()
        }
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val sectorShift = buf.getShort(30).toInt() and 0xFFFF
        val sectorSize = if (sectorShift in 9..12) 1 shl sectorShift else 512
        val firstDirSector = buf.getInt(48)

        // Build FAT from DIFAT entries in header (109 entries starting at offset 76)
        val fat = mutableListOf<Int>()
        for (i in 0 until 109) {
            val fatSector = buf.getInt(76 + i * 4)
            if (fatSector < 0) break
            val offset = (fatSector + 1) * sectorSize
            if (offset + sectorSize > data.size) break
            val entriesPerSector = sectorSize / 4
            for (j in 0 until entriesPerSector) {
                fat.add(buf.getInt(offset + j * 4))
            }
        }
        if (fat.isEmpty()) return emptyMap()

        fun readChain(startSector: Int, maxLen: Int): ByteArray {
            if (startSector < 0) return ByteArray(0)
            val out = java.io.ByteArrayOutputStream()
            var sec = startSector
            val visited = HashSet<Int>()
            while (sec >= 0 && sec < fat.size && visited.add(sec) && out.size() < maxLen) {
                val offset = (sec + 1) * sectorSize
                if (offset < 0 || offset >= data.size) break
                val len = minOf(sectorSize, data.size - offset, maxLen - out.size())
                if (len <= 0) break
                out.write(data, offset, len)
                sec = fat[sec]
            }
            return out.toByteArray()
        }

        val dirBytes = readChain(firstDirSector, 2 * 1024 * 1024)
        if (dirBytes.size < 128) return emptyMap()

        val result = mutableMapOf<String, ByteArray>()
        val dirBuf = ByteBuffer.wrap(dirBytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 0
        while (pos + 128 <= dirBytes.size) {
            val nameLen = (dirBuf.getShort(pos + 64).toInt() and 0xFFFF).coerceAtMost(64)
            val objType = dirBytes[pos + 66].toInt() and 0xFF
            if (objType == 2 && nameLen >= 2) { // Stream object
                val nameChars = ByteArray(nameLen - 2)
                System.arraycopy(dirBytes, pos, nameChars, 0, nameChars.size)
                val name = String(nameChars, Charsets.UTF_16LE)
                val startSec = dirBuf.getInt(pos + 116)
                val streamSize = dirBuf.getInt(pos + 120).coerceIn(0, MAX_OLE2_BYTES)
                if (streamSize >= 4096 && startSec >= 0) {
                    val streamData = readChain(startSec, streamSize)
                    result[name] = streamData
                }
            }
            pos += 128
        }
        return result
    }

    // --- BIFF8 (.xls) Parser ---

    private fun parseBiff8Workbook(wb: ByteArray): WorkbookModel {
        val buf = ByteBuffer.wrap(wb).order(ByteOrder.LITTLE_ENDIAN)
        val sheetNames = mutableListOf<String>()
        val sheetOffsets = mutableListOf<Int>()
        val sst = mutableListOf<String>()

        var pos = 0
        while (pos + 4 <= wb.size) {
            val recId = buf.getShort(pos).toInt() and 0xFFFF
            val recLen = buf.getShort(pos + 2).toInt() and 0xFFFF
            val recStart = pos + 4
            if (recStart + recLen > wb.size) break

            when (recId) {
                0x0085 -> { // BOUNDSHEET
                    if (recLen >= 8) {
                        val bofOffset = buf.getInt(recStart)
                        val nameLen = wb[recStart + 6].toInt() and 0xFF
                        val flags = wb[recStart + 7].toInt() and 0xFF
                        val isUtf16 = (flags and 0x01) != 0
                        val byteLen = if (isUtf16) nameLen * 2 else nameLen
                        if (recStart + 8 + byteLen <= wb.size) {
                            val name = if (isUtf16) {
                                String(wb, recStart + 8, byteLen, Charsets.UTF_16LE)
                            } else {
                                String(wb, recStart + 8, byteLen, Charsets.ISO_8859_1)
                            }
                            sheetNames.add(name.ifBlank { "Sheet${sheetNames.size + 1}" })
                            sheetOffsets.add(bofOffset)
                        }
                    }
                }
                0x00FC -> { // SST (Shared String Table)
                    parseBiff8Sst(wb, recStart, recLen, sst)
                }
            }
            pos = recStart + recLen
        }

        val worksheets = mutableListOf<WorksheetModel>()
        for (i in sheetOffsets.indices) {
            val start = sheetOffsets[i]
            val end = if (i + 1 < sheetOffsets.size) sheetOffsets[i + 1] else wb.size
            if (start < 0 || start >= wb.size) continue
            val grid = parseBiff8Sheet(wb, start, end.coerceAtMost(wb.size), sst)
            worksheets.add(WorksheetModel(sheetNames.getOrElse(i) { "Sheet${i + 1}" }, grid))
        }
        return WorkbookModel(worksheets)
    }

    private fun parseBiff8Sst(wb: ByteArray, start: Int, len: Int, out: MutableList<String>) {
        if (len < 8) return
        val buf = ByteBuffer.wrap(wb).order(ByteOrder.LITTLE_ENDIAN)
        val uniqueCount = buf.getInt(start + 4).coerceIn(0, 50_000)
        var p = start + 8
        val end = start + len
        repeat(uniqueCount) {
            if (p + 3 > end) return
            val charCount = buf.getShort(p).toInt() and 0xFFFF
            val flags = wb[p + 2].toInt() and 0xFF
            p += 3
            val isUtf16 = (flags and 0x01) != 0
            val hasExt = (flags and 0x04) != 0
            val hasRich = (flags and 0x08) != 0
            var richRuns = 0
            var extSize = 0
            if (hasRich) {
                if (p + 2 > end) return
                richRuns = buf.getShort(p).toInt() and 0xFFFF
                p += 2
            }
            if (hasExt) {
                if (p + 4 > end) return
                extSize = buf.getInt(p)
                p += 4
            }
            val byteLen = if (isUtf16) charCount * 2 else charCount
            if (p + byteLen > end) return
            val str = if (isUtf16) {
                String(wb, p, byteLen, Charsets.UTF_16LE)
            } else {
                String(wb, p, byteLen, Charsets.ISO_8859_1)
            }
            out.add(str)
            p += byteLen + (richRuns * 4) + extSize
        }
    }

    private fun parseBiff8Sheet(
        wb: ByteArray,
        start: Int,
        end: Int,
        sst: List<String>
    ): List<List<String>> {
        val buf = ByteBuffer.wrap(wb).order(ByteOrder.LITTLE_ENDIAN)
        val cells = mutableMapOf<Pair<Int, Int>, String>()
        var maxR = 0
        var maxC = 0
        var pos = start
        while (pos + 4 <= end) {
            val recId = buf.getShort(pos).toInt() and 0xFFFF
            val recLen = buf.getShort(pos + 2).toInt() and 0xFFFF
            val recStart = pos + 4
            if (recStart + recLen > end) break

            when (recId) {
                0x000A -> break // EOF
                0x00FD -> { // LABELSST
                    if (recLen >= 10) {
                        val r = buf.getShort(recStart).toInt() and 0xFFFF
                        val c = buf.getShort(recStart + 2).toInt() and 0xFFFF
                        val idx = buf.getInt(recStart + 6)
                        if (r < 5_000 && c < 100 && idx in sst.indices) {
                            cells[r to c] = sst[idx]
                            maxR = maxOf(maxR, r)
                            maxC = maxOf(maxC, c)
                        }
                    }
                }
                0x0203 -> { // NUMBER
                    if (recLen >= 14) {
                        val r = buf.getShort(recStart).toInt() and 0xFFFF
                        val c = buf.getShort(recStart + 2).toInt() and 0xFFFF
                        val v = buf.getDouble(recStart + 6)
                        if (r < 5_000 && c < 100) {
                            cells[r to c] = formatNum(v)
                            maxR = maxOf(maxR, r)
                            maxC = maxOf(maxC, c)
                        }
                    }
                }
                0x027E -> { // RK
                    if (recLen >= 10) {
                        val r = buf.getShort(recStart).toInt() and 0xFFFF
                        val c = buf.getShort(recStart + 2).toInt() and 0xFFFF
                        val rk = buf.getInt(recStart + 6)
                        if (r < 5_000 && c < 100) {
                            cells[r to c] = formatNum(decodeRk(rk))
                            maxR = maxOf(maxR, r)
                            maxC = maxOf(maxC, c)
                        }
                    }
                }
                0x00BD -> { // MULRK
                    if (recLen >= 6) {
                        val r = buf.getShort(recStart).toInt() and 0xFFFF
                        val firstCol = buf.getShort(recStart + 2).toInt() and 0xFFFF
                        val count = (recLen - 6) / 6
                        for (k in 0 until count) {
                            val c = firstCol + k
                            val rk = buf.getInt(recStart + 4 + k * 6 + 2)
                            if (r < 5_000 && c < 100) {
                                cells[r to c] = formatNum(decodeRk(rk))
                                maxR = maxOf(maxR, r)
                                maxC = maxOf(maxC, c)
                            }
                        }
                    }
                }
            }
            pos = recStart + recLen
        }
        val rows = maxOf(8, maxR + 1)
        val cols = maxOf(5, maxC + 1)
        return List(rows) { r -> List(cols) { c -> cells[r to c].orEmpty() } }
    }

    private fun decodeRk(rk: Int): Double {
        val isInt = (rk and 0x02) != 0
        val div100 = (rk and 0x01) != 0
        val raw = if (isInt) {
            (rk shr 2).toDouble()
        } else {
            val bits = ((rk and -4).toLong() shl 32)
            java.lang.Double.longBitsToDouble(bits)
        }
        return if (div100) raw / 100.0 else raw
    }

    private fun formatNum(v: Double): String {
        if (!v.isFinite()) return ""
        val longVal = v.toLong()
        return if (v == longVal.toDouble()) longVal.toString() else "%.4f".format(v).trimEnd('0').trimEnd('.')
    }

    // --- PowerPoint (.ppt) Binary Record Atom Extractor ---

    private fun parsePptAtoms(data: ByteArray): List<SlideItemModel> {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val slideTexts = mutableListOf<String>()
        var pos = 0
        while (pos + 8 <= data.size) {
            val recVerInstance = buf.getShort(pos).toInt() and 0xFFFF
            val recVer = recVerInstance and 0x000F
            val recType = buf.getShort(pos + 2).toInt() and 0xFFFF
            val recLen = buf.getInt(pos + 4)

            if (recLen < 0 || recLen > data.size) {
                pos += 1
                continue
            }

            if (recVer == 0x0F) {
                // Container record — descend into its children
                pos += 8
                continue
            }

            val payloadStart = pos + 8
            val payloadEnd = (payloadStart + recLen).coerceAtMost(data.size)
            val actualLen = payloadEnd - payloadStart

            when (recType) {
                0x0FA0 -> { // TextCharsAtom (UTF-16LE)
                    if (actualLen >= 2) {
                        val txt = String(data, payloadStart, actualLen - (actualLen % 2), Charsets.UTF_16LE)
                            .replace('\r', '\n')
                            .trim()
                        if (txt.isNotBlank()) slideTexts.add(txt)
                    }
                }
                0x0FA8 -> { // TextBytesAtom (ISO-8859-1 / CP1252)
                    if (actualLen >= 1) {
                        val txt = String(data, payloadStart, actualLen, Charsets.ISO_8859_1)
                            .replace('\r', '\n')
                            .trim()
                        if (txt.isNotBlank()) slideTexts.add(txt)
                    }
                }
            }
            pos = payloadEnd
        }

        if (slideTexts.isEmpty()) return emptyList()
        // Group extracted text blocks into logical slides (title + body pairs)
        val slides = mutableListOf<SlideItemModel>()
        var i = 0
        var slideNum = 1
        while (i < slideTexts.size) {
            val title = slideTexts[i].lines().firstOrNull()?.take(120) ?: "Slide $slideNum"
            val body = if (i + 1 < slideTexts.size && slideTexts[i].length < 100) {
                i++
                slideTexts[i]
            } else {
                slideTexts[i].lines().drop(1).joinToString("\n")
            }
            slides.add(SlideItemModel(slideNum++, title, body))
            i++
        }
        return slides
    }

    // --- Clean Printable Run Extractor (for .doc / fallback) ---

    private fun extractReadableOfficeText(bytes: ByteArray): String {
        // Prefer UTF-16LE runs (supports both English & Nepali Devanagari U+0900..U+097F)
        val utf16Runs = mutableListOf<String>()
        val cur = StringBuilder()
        var i = 0
        while (i + 1 < bytes.size) {
            val ch = ((bytes[i].toInt() and 0xFF) or ((bytes[i + 1].toInt() and 0xFF) shl 8)).toChar()
            val isPrintable = ch == '\n' || ch == '\r' || ch == '\t' ||
                ch.code in 0x20..0x7E || ch.code in 0x0900..0x097F || ch.code in 0x00A0..0x024F
            if (isPrintable) {
                cur.append(if (ch == '\r') '\n' else ch)
            } else {
                if (cur.length >= 6) {
                    val cleaned = cur.toString().trim()
                    if (cleaned.count { it.isLetterOrDigit() } >= 4) utf16Runs.add(cleaned)
                }
                cur.clear()
            }
            i += 2
        }
        if (cur.length >= 6) {
            val cleaned = cur.toString().trim()
            if (cleaned.count { it.isLetterOrDigit() } >= 4) utf16Runs.add(cleaned)
        }
        if (utf16Runs.isNotEmpty()) {
            return utf16Runs.distinct().take(500).joinToString("\n\n")
        }

        // Fallback to ASCII/CP1252 runs
        val asciiRuns = mutableListOf<String>()
        val ascii = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c == 10 || c == 13 || c == 9 || c in 32..126) {
                ascii.append(if (c == 13) '\n' else c.toChar())
            } else {
                if (ascii.length >= 8) {
                    val cleaned = ascii.toString().trim()
                    if (cleaned.count { it.isLetterOrDigit() } >= 5) asciiRuns.add(cleaned)
                }
                ascii.clear()
            }
        }
        return asciiRuns.distinct().take(500).joinToString("\n\n")
    }

    private fun normalizeGrid(rows: List<List<String>>): List<List<String>> {
        val cols = maxOf(4, rows.maxOfOrNull { it.size } ?: 4)
        return rows.map { r -> if (r.size < cols) r + List(cols - r.size) { "" } else r }
    }
}
