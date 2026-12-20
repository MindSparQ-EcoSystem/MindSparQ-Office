package com.example.engine.office

import com.example.core.security.BoundedStreamReader
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin, bounded SPSS `.sav` (`$FL2` / `$FL3`) binary data file reader.
 * Parses the SPSS file header, Variable Dictionary (Record Type 2), and uncompressed/bytecode-compressed
 * data records (Record Type 999) into a multi-sheet [WorkbookModel] ("Data" + "Variables")
 * so `.sav` datasets open natively inside MindSparQ's Spreadsheet Engine.
 */
object SpssSavReader {

    private const val MAX_SAV_BYTES = 25 * 1024 * 1024 // 25 MB safety cap
    private const val MAX_PREVIEW_ROWS = 2_000

    private data class SavVariable(
        val name: String,
        val width: Int, // 0 = numeric (8-byte IEEE double), >0 = string width in bytes
        val label: String,
        val slots: Int // number of 8-byte slots occupied in each case
    )

    fun parseSav(input: InputStream): WorkbookModel {
        val bytes = BoundedStreamReader.readBytesBounded(input, MAX_SAV_BYTES, "SPSS SAV file")
        if (bytes.size < 176) {
            return WorkbookModel(
                listOf(WorksheetModel("SPSS Data", listOf(listOf("Invalid or truncated SPSS .sav file."))))
            )
        }

        val magic = String(bytes, 0, 4, Charsets.US_ASCII)
        if (magic != "\$FL2" && magic != "\$FL3") {
            return WorkbookModel(
                listOf(WorksheetModel("SPSS Data", listOf(listOf("Unrecognized .sav header: $magic"))))
            )
        }

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val prodName = String(bytes, 4, 60, Charsets.ISO_8859_1).trim()
        val compression = buf.getInt(72)
        val ncases = buf.getInt(80)
        val bias = buf.getDouble(84)

        val variables = mutableListOf<SavVariable>()
        var pos = 176
        var dataStartOffset = -1

        while (pos + 4 <= bytes.size) {
            val recType = buf.getInt(pos)
            pos += 4
            when (recType) {
                2 -> { // Variable Record
                    if (pos + 28 > bytes.size) break
                    val varType = buf.getInt(pos) // -1 = continuation slot, 0 = numeric, >0 = string
                    val hasVarLabel = buf.getInt(pos + 4)
                    val nMissing = buf.getInt(pos + 8)
                    val nameBytes = bytes.copyOfRange(pos + 20, pos + 28)
                    val varName = String(nameBytes, Charsets.ISO_8859_1).trim()
                    pos += 28

                    var label = ""
                    if (hasVarLabel == 1 && pos + 4 <= bytes.size) {
                        val labelLen = buf.getInt(pos).coerceIn(0, 4096)
                        pos += 4
                        val paddedLen = ((labelLen + 3) / 4) * 4
                        if (pos + paddedLen <= bytes.size) {
                            label = String(bytes, pos, labelLen, Charsets.UTF_8).trim()
                            pos += paddedLen
                        }
                    }

                    val missingCount = kotlin.math.abs(nMissing).coerceAtMost(3)
                    pos += missingCount * 8

                    if (varType >= 0) {
                        val slots = if (varType == 0) 1 else ((varType + 7) / 8).coerceAtLeast(1)
                        variables.add(SavVariable(varName.ifBlank { "VAR${variables.size + 1}" }, varType, label, slots))
                    }
                }
                3 -> { // Value Labels Record
                    if (pos + 4 > bytes.size) break
                    val count = buf.getInt(pos).coerceIn(0, 10_000)
                    pos += 4
                    repeat(count) {
                        if (pos + 9 > bytes.size) return@repeat
                        pos += 8 // value
                        val lblLen = bytes[pos].toInt() and 0xFF
                        pos += 1
                        val padded = ((lblLen + 1 + 7) / 8) * 8 - 1
                        pos += padded.coerceAtLeast(lblLen)
                    }
                }
                4 -> { // Value Label Variables Record
                    if (pos + 4 > bytes.size) break
                    val count = buf.getInt(pos).coerceIn(0, 50_000)
                    pos += 4 + count * 4
                }
                6 -> { // Document Record
                    if (pos + 4 > bytes.size) break
                    val nLines = buf.getInt(pos).coerceIn(0, 10_000)
                    pos += 4 + nLines * 80
                }
                7 -> { // Info / Extension Record
                    if (pos + 12 > bytes.size) break
                    val size = buf.getInt(pos + 4).coerceAtLeast(0)
                    val count = buf.getInt(pos + 8).coerceAtLeast(0)
                    pos += 12 + (size * count)
                }
                999 -> { // Dictionary termination — data starts after 4-byte filler
                    pos += 4
                    dataStartOffset = pos
                    break
                }
                else -> break
            }
        }

        // Sheet 1: Variables & Metadata
        val varRows = mutableListOf<List<String>>()
        varRows.add(listOf("Variable", "Type", "Width", "Label"))
        variables.forEach { v ->
            varRows.add(
                listOf(
                    v.name,
                    if (v.width == 0) "Numeric" else "String",
                    if (v.width == 0) "8" else v.width.toString(),
                    v.label
                )
            )
        }
        if (varRows.size == 1) {
            varRows.add(listOf("Product", prodName, "Cases", ncases.toString()))
        }

        // Sheet 2: Data Table Preview
        val dataRows = mutableListOf<List<String>>()
        if (variables.isNotEmpty()) {
            dataRows.add(variables.map { it.name })
            if (dataStartOffset in 0 until bytes.size) {
                val maxCases = if (ncases > 0) minOf(ncases, MAX_PREVIEW_ROWS) else MAX_PREVIEW_ROWS
                if (compression == 0) {
                    readUncompressedCases(bytes, buf, dataStartOffset, variables, maxCases, dataRows)
                } else if (compression == 1) {
                    readBytecodeCompressedCases(bytes, buf, dataStartOffset, bias, variables, maxCases, dataRows)
                }
            }
        }

        val sheets = mutableListOf<WorksheetModel>()
        if (dataRows.size > 1) {
            sheets.add(WorksheetModel("Data", dataRows))
            val statsRows = buildDescriptiveStatsSheet(variables, dataRows)
            if (statsRows.size > 1) {
                sheets.add(WorksheetModel("Summary Stats", statsRows))
            }
        }
        sheets.add(WorksheetModel("Variables", varRows))
        return WorkbookModel(sheets)
    }

    /**
     * Computes APA-ready Descriptive Statistics (Valid N, Missing, Mean, SD, Min, Max)
     * for every numeric SPSS variable in the dataset.
     */
    private fun buildDescriptiveStatsSheet(
        variables: List<SavVariable>,
        dataRows: List<List<String>>
    ): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        rows.add(listOf("Variable", "Label", "Valid N", "Missing", "Mean", "SD", "Min", "Max"))
        val totalCases = (dataRows.size - 1).coerceAtLeast(0)
        if (totalCases == 0) return rows

        variables.forEachIndexed { colIdx, variable ->
            if (variable.width != 0) return@forEachIndexed // Numeric variables only
            val values = ArrayList<Double>(totalCases)
            var missing = 0
            for (r in 1 until dataRows.size) {
                val cell = dataRows[r].getOrNull(colIdx)?.trim().orEmpty()
                val num = cell.toDoubleOrNull()
                if (num != null && num.isFinite()) values.add(num) else missing++
            }
            if (values.isEmpty()) {
                rows.add(listOf(variable.name, variable.label, "0", missing.toString(), "-", "-", "-", "-"))
            } else {
                val n = values.size
                val mean = values.sum() / n
                val variance = if (n > 1) values.sumOf { (it - mean) * (it - mean) } / (n - 1) else 0.0
                val sd = kotlin.math.sqrt(variance)
                val minVal = values.min()
                val maxVal = values.max()
                rows.add(
                    listOf(
                        variable.name,
                        variable.label,
                        n.toString(),
                        missing.toString(),
                        formatDouble(mean),
                        formatDouble(sd),
                        formatDouble(minVal),
                        formatDouble(maxVal)
                    )
                )
            }
        }
        return rows
    }

    private fun readUncompressedCases(
        bytes: ByteArray,
        buf: ByteBuffer,
        startOffset: Int,
        variables: List<SavVariable>,
        maxCases: Int,
        outRows: MutableList<List<String>>
    ) {
        var pos = startOffset
        repeat(maxCases) {
            val row = mutableListOf<String>()
            for (v in variables) {
                val byteLen = v.slots * 8
                if (pos + byteLen > bytes.size) return
                if (v.width == 0) {
                    val d = buf.getDouble(pos)
                    row.add(formatDouble(d))
                } else {
                    row.add(String(bytes, pos, v.width.coerceAtMost(byteLen), Charsets.UTF_8).trimEnd())
                }
                pos += byteLen
            }
            outRows.add(row)
        }
    }

    private fun readBytecodeCompressedCases(
        bytes: ByteArray,
        buf: ByteBuffer,
        startOffset: Int,
        bias: Double,
        variables: List<SavVariable>,
        maxCases: Int,
        outRows: MutableList<List<String>>
    ) {
        var pos = startOffset
        val cmdBlock = ByteArray(8)
        var cmdIdx = 8

        fun nextCmd(): Int {
            if (cmdIdx >= 8) {
                if (pos + 8 > bytes.size) return 252 // EOF
                System.arraycopy(bytes, pos, cmdBlock, 0, 8)
                pos += 8
                cmdIdx = 0
            }
            return cmdBlock[cmdIdx++].toInt() and 0xFF
        }

        repeat(maxCases) {
            val row = mutableListOf<String>()
            for (v in variables) {
                if (v.width == 0) {
                    val code = nextCmd()
                    when (code) {
                        0 -> row.add("")
                        252 -> return // EOF
                        253 -> {
                            if (pos + 8 > bytes.size) return
                            row.add(formatDouble(buf.getDouble(pos)))
                            pos += 8
                        }
                        254 -> row.add("")
                        255 -> row.add("") // SYSMIS
                        else -> row.add(formatDouble(code.toDouble() - bias))
                    }
                } else {
                    val sb = StringBuilder()
                    repeat(v.slots) {
                        when (val code = nextCmd()) {
                            0, 254 -> sb.append("        ")
                            252 -> return
                            253 -> {
                                if (pos + 8 > bytes.size) return
                                sb.append(String(bytes, pos, 8, Charsets.UTF_8))
                                pos += 8
                            }
                            else -> Unit
                        }
                    }
                    row.add(sb.toString().take(v.width).trimEnd())
                }
            }
            outRows.add(row)
        }
    }

    private fun formatDouble(v: Double): String {
        if (!v.isFinite() || v <= -1.0E307) return "" // SPSS SYSMIS sentinel
        val l = v.toLong()
        return if (v == l.toDouble()) l.toString() else "%.4f".format(v).trimEnd('0').trimEnd('.')
    }
}
