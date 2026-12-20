package com.example.core.document

import com.example.core.model.DocumentFormat
import com.example.core.security.BoundedStreamReader
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

data class FormatDetectionResult(
    val format: DocumentFormat,
    val signatureVerified: Boolean,
    val signatureDetail: String
)

/**
 * Universal File Identification Engine:
 * Inspects binary magic bytes, ZIP OOXML/ODF/EPUB structure, MIME type, and extension
 * in strict priority order so files are never trusted solely by extension.
 */
object FormatDetector {

    private val PDF_MAGIC = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D) // %PDF-
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)       // PK..
    private val GZIP_MAGIC = byteArrayOf(0x1F, 0x8B.toByte())
    private val OLE2_MAGIC = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte()
    )
    private val PNG_MAGIC = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )
    private val JPEG_MAGIC = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
    private val GIF_MAGIC = byteArrayOf(0x47, 0x49, 0x46, 0x38)       // GIF8
    private val BMP_MAGIC = byteArrayOf(0x42, 0x4D)                   // BM
    private val RIFF_MAGIC = byteArrayOf(0x52, 0x49, 0x46, 0x46)      // RIFF
    private val WEBP_MAGIC = byteArrayOf(0x57, 0x45, 0x42, 0x50)      // WEBP
    private val WAVE_MAGIC = byteArrayOf(0x57, 0x41, 0x56, 0x45)      // WAVE
    private val ID3_MAGIC = byteArrayOf(0x49, 0x44, 0x33)             // ID3 (MP3)
    private val FTYP_MAGIC = byteArrayOf(0x66, 0x74, 0x79, 0x70)      // ftyp (MP4/M4A)
    private val WEBM_MAGIC = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
    private val RTF_MAGIC = "{\\rtf".toByteArray(Charsets.US_ASCII)
    private val SAV_MAGIC_V2 = "\$FL2".toByteArray(Charsets.US_ASCII)
    private val SAV_MAGIC_V3 = "\$FL3".toByteArray(Charsets.US_ASCII)

    fun detect(
        headerBytes: ByteArray?,
        mimeType: String?,
        fileName: String?
    ): FormatDetectionResult {
        val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        val normalizedMime = mimeType?.lowercase()?.trim().orEmpty()

        // 1. Binary signature inspection (highest authority)
        if (headerBytes != null && headerBytes.isNotEmpty()) {
            if (startsWith(headerBytes, PDF_MAGIC)) {
                return FormatDetectionResult(DocumentFormat.PDF, true, "Verified %PDF- binary header")
            }
            if (startsWith(headerBytes, PNG_MAGIC)) {
                return FormatDetectionResult(DocumentFormat.IMAGE_PNG, true, "Verified PNG binary signature")
            }
            if (startsWith(headerBytes, JPEG_MAGIC)) {
                return FormatDetectionResult(DocumentFormat.IMAGE_JPEG, true, "Verified JPEG SOI signature")
            }
            if (startsWith(headerBytes, GIF_MAGIC)) {
                return FormatDetectionResult(DocumentFormat.IMAGE_GIF, true, "Verified GIF8 header")
            }
            if (startsWith(headerBytes, BMP_MAGIC) && ext == "bmp") {
                return FormatDetectionResult(DocumentFormat.IMAGE_BMP, true, "Verified BMP bitmap header")
            }
            if (headerBytes.size >= 12 && startsWith(headerBytes, RIFF_MAGIC)) {
                if (matchesAt(headerBytes, 8, WEBP_MAGIC)) {
                    return FormatDetectionResult(DocumentFormat.IMAGE_WEBP, true, "Verified RIFF/WEBP image")
                }
                if (matchesAt(headerBytes, 8, WAVE_MAGIC)) {
                    return FormatDetectionResult(DocumentFormat.AUDIO_WAV, true, "Verified RIFF/WAVE audio")
                }
            }
            if (startsWith(headerBytes, ID3_MAGIC)) {
                return FormatDetectionResult(DocumentFormat.AUDIO_MP3, true, "Verified MP3 ID3 audio header")
            }
            if (headerBytes.size >= 12 && matchesAt(headerBytes, 4, FTYP_MAGIC)) {
                val brand = String(headerBytes, 8, 4, Charsets.US_ASCII).lowercase()
                val isAudio = brand.startsWith("m4a") || normalizedMime.startsWith("audio/") || ext == "m4a"
                return FormatDetectionResult(
                    format = if (isAudio) DocumentFormat.AUDIO_M4A else DocumentFormat.VIDEO_MP4,
                    signatureVerified = true,
                    signatureDetail = "Verified ISO BMFF ($brand) media container"
                )
            }
            if (startsWith(headerBytes, WEBM_MAGIC)) {
                return FormatDetectionResult(DocumentFormat.VIDEO_WEBM, true, "Verified EBML/WebM container")
            }
            if (startsWith(headerBytes, GZIP_MAGIC)) {
                return FormatDetectionResult(DocumentFormat.ARCHIVE_GZ, true, "Verified GZIP archive header")
            }
            if (startsWith(headerBytes, RTF_MAGIC)) {
                return FormatDetectionResult(DocumentFormat.RTF, true, "Verified RTF {\\rtf header")
            }
            if (startsWith(headerBytes, SAV_MAGIC_V2) || startsWith(headerBytes, SAV_MAGIC_V3)) {
                return FormatDetectionResult(DocumentFormat.SAV, true, "Verified SPSS \$FL2/\$FL3 data file")
            }
            if (startsWith(headerBytes, ZIP_MAGIC)) {
                val zipDetected = inspectZipContainer(headerBytes, ext)
                if (zipDetected != null) return zipDetected
                val zipHint = detectFromMimeOrExtension(normalizedMime, ext)
                if (zipHint.isOfficeFormat || zipHint == DocumentFormat.EPUB) {
                    return FormatDetectionResult(zipHint, true, "Verified PK/ZIP Office container")
                }
                return FormatDetectionResult(DocumentFormat.ARCHIVE_ZIP, true, "Verified PK/ZIP archive")
            }
            if (startsWith(headerBytes, OLE2_MAGIC)) {
                val oleFormat = when {
                    normalizedMime.contains("msword") || ext == "doc" -> DocumentFormat.DOC
                    normalizedMime.contains("ms-excel") || ext == "xls" -> DocumentFormat.XLS
                    normalizedMime.contains("ms-powerpoint") || ext == "ppt" -> DocumentFormat.PPT
                    else -> DocumentFormat.DOC
                }
                return FormatDetectionResult(oleFormat, true, "Verified OLE2 Compound Document")
            }
        }

        // 2. Textual & structured content heuristics + MIME/Extension
        val fallback = detectFromMimeOrExtension(normalizedMime, ext)
        val isPlainTextVerified = headerBytes != null && isLikelyUtf8Text(headerBytes)

        if (isPlainTextVerified && headerBytes != null) {
            val preview = String(headerBytes, 0, minOf(headerBytes.size, 512), Charsets.UTF_8).trimStart()
            if (fallback == DocumentFormat.UNKNOWN) {
                return when {
                    preview.startsWith("{") || preview.startsWith("[") ->
                        FormatDetectionResult(DocumentFormat.JSON, true, "Verified UTF-8 JSON structure")
                    preview.startsWith("<?xml") || preview.startsWith("<") && preview.contains("</") ->
                        FormatDetectionResult(DocumentFormat.XML, true, "Verified UTF-8 XML document")
                    else ->
                        FormatDetectionResult(DocumentFormat.TXT, true, "Verified UTF-8 text stream")
                }
            }
        }

        val textFormats = setOf(
            DocumentFormat.TXT, DocumentFormat.MARKDOWN, DocumentFormat.CSV, DocumentFormat.TSV,
            DocumentFormat.HTML, DocumentFormat.JSON, DocumentFormat.XML, DocumentFormat.YAML,
            DocumentFormat.SQL, DocumentFormat.LOG, DocumentFormat.RTF
        )
        val detail = when {
            fallback in textFormats && isPlainTextVerified -> "Verified UTF-8 ${fallback.badge} document"
            normalizedMime.isNotBlank() && normalizedMime != "application/octet-stream" ->
                "Detected via MIME ($normalizedMime)"
            ext.isNotBlank() -> "Detected via .$ext extension"
            else -> "Unrecognized binary signature"
        }

        return FormatDetectionResult(
            format = fallback,
            signatureVerified = isPlainTextVerified && fallback in textFormats,
            signatureDetail = detail
        )
    }

    private fun inspectZipContainer(bytes: ByteArray, ext: String): FormatDetectionResult? {
        return try {
            val zis = ZipInputStream(ByteArrayInputStream(bytes))
            var foundFormat: DocumentFormat? = null
            var detail = ""
            var entriesChecked = 0
            while (entriesChecked < 120) {
                val entry = zis.nextEntry ?: break
                entriesChecked++
                val name = entry.name.trimStart('/').lowercase()
                when {
                    name.startsWith("word/") -> {
                        foundFormat = DocumentFormat.DOCX
                        detail = "Verified OOXML Word archive (word/)"
                        break
                    }
                    name.startsWith("xl/") -> {
                        foundFormat = if (ext == "xlsm") DocumentFormat.XLSM else DocumentFormat.XLSX
                        detail = "Verified OOXML Excel archive (xl/)"
                        break
                    }
                    name.startsWith("ppt/") -> {
                        foundFormat = if (ext == "ppsx") DocumentFormat.PPSX else DocumentFormat.PPTX
                        detail = "Verified OOXML PowerPoint archive (ppt/)"
                        break
                    }
                    name == "mimetype" -> {
                        val content = BoundedStreamReader.readBytesBounded(
                            zis,
                            maxBytes = 1024,
                            label = "ZIP mimetype entry"
                        ).toString(Charsets.UTF_8).trim()
                        when {
                            content.contains("opendocument.text") -> {
                                foundFormat = DocumentFormat.ODT
                                detail = "Verified ODF Text container"
                                break
                            }
                            content.contains("opendocument.spreadsheet") -> {
                                foundFormat = DocumentFormat.ODS
                                detail = "Verified ODF Spreadsheet container"
                                break
                            }
                            content.contains("opendocument.presentation") -> {
                                foundFormat = DocumentFormat.ODP
                                detail = "Verified ODF Presentation container"
                                break
                            }
                            content.contains("epub+zip") -> {
                                foundFormat = DocumentFormat.EPUB
                                detail = "Verified EPUB container"
                                break
                            }
                        }
                    }
                }
            }
            zis.close()
            foundFormat?.let { FormatDetectionResult(it, true, detail) }
        } catch (_: Exception) {
            null
        }
    }

    fun detectFromMimeOrExtension(mimeType: String, ext: String): DocumentFormat {
        // Explicit extension checks first for formats whose Android MIME types frequently collide
        // (e.g., Samsung/Android often reports .csv as application/vnd.ms-excel).
        return when {
            ext == "pdf" || mimeType == "application/pdf" -> DocumentFormat.PDF
            ext == "csv" || mimeType == "text/csv" || mimeType == "text/comma-separated-values" ||
                mimeType == "text/x-comma-separated-values" || mimeType == "application/csv" -> DocumentFormat.CSV
            ext == "tsv" || mimeType == "text/tab-separated-values" -> DocumentFormat.TSV
            ext == "sav" || ext == "zsav" -> DocumentFormat.SAV
            ext in setOf("docx", "docm", "dotx") || mimeType.contains("wordprocessingml") -> DocumentFormat.DOCX
            ext == "doc" || mimeType == "application/msword" -> DocumentFormat.DOC
            ext == "odt" || mimeType.contains("opendocument.text") -> DocumentFormat.ODT
            ext == "rtf" || mimeType.contains("rtf") -> DocumentFormat.RTF
            ext == "epub" || mimeType == "application/epub+zip" -> DocumentFormat.EPUB
            ext == "xlsm" -> DocumentFormat.XLSM
            ext in setOf("xlsx", "xltx") || mimeType.contains("spreadsheetml") -> DocumentFormat.XLSX
            ext == "xls" || mimeType == "application/vnd.ms-excel" -> DocumentFormat.XLS
            ext in setOf("ods", "fods") || mimeType.contains("opendocument.spreadsheet") -> DocumentFormat.ODS
            ext == "ppsx" -> DocumentFormat.PPSX
            ext in setOf("pptx", "pptm") || mimeType.contains("presentationml") -> DocumentFormat.PPTX
            ext in setOf("ppt", "pps") || mimeType == "application/vnd.ms-powerpoint" -> DocumentFormat.PPT
            ext == "odp" || mimeType.contains("opendocument.presentation") -> DocumentFormat.ODP
            mimeType == "text/markdown" || ext in setOf("md", "markdown") -> DocumentFormat.MARKDOWN
            mimeType == "text/html" || ext in setOf("html", "htm") -> DocumentFormat.HTML
            mimeType == "application/json" || ext in setOf("json", "jsonl") -> DocumentFormat.JSON
            mimeType.contains("xml") || ext in setOf("xml", "idoc") -> DocumentFormat.XML
            ext in setOf("yaml", "yml") -> DocumentFormat.YAML
            ext == "sql" -> DocumentFormat.SQL
            ext == "log" -> DocumentFormat.LOG
            mimeType == "text/plain" || ext in setOf("txt", "ini", "cfg", "properties") -> DocumentFormat.TXT
            mimeType == "image/png" || ext == "png" -> DocumentFormat.IMAGE_PNG
            mimeType == "image/jpeg" || ext in setOf("jpg", "jpeg") -> DocumentFormat.IMAGE_JPEG
            mimeType == "image/webp" || ext == "webp" -> DocumentFormat.IMAGE_WEBP
            mimeType == "image/gif" || ext == "gif" -> DocumentFormat.IMAGE_GIF
            mimeType == "image/bmp" || ext == "bmp" -> DocumentFormat.IMAGE_BMP
            mimeType == "audio/mpeg" || ext == "mp3" -> DocumentFormat.AUDIO_MP3
            mimeType == "audio/wav" || mimeType == "audio/x-wav" || ext == "wav" -> DocumentFormat.AUDIO_WAV
            mimeType == "audio/mp4" || ext in setOf("m4a", "aac", "ogg", "flac") -> DocumentFormat.AUDIO_M4A
            mimeType == "video/mp4" || ext in setOf("mp4", "mov", "mkv") -> DocumentFormat.VIDEO_MP4
            mimeType == "video/webm" || ext == "webm" -> DocumentFormat.VIDEO_WEBM
            mimeType == "application/zip" || ext == "zip" -> DocumentFormat.ARCHIVE_ZIP
            mimeType == "application/gzip" || ext in setOf("gz", "tgz") -> DocumentFormat.ARCHIVE_GZ
            else -> DocumentFormat.UNKNOWN
        }
    }

    private fun startsWith(data: ByteArray, prefix: ByteArray): Boolean = matchesAt(data, 0, prefix)

    private fun matchesAt(data: ByteArray, offset: Int, pattern: ByteArray): Boolean {
        if (data.size < offset + pattern.size) return false
        for (i in pattern.indices) {
            if (data[offset + i] != pattern[i]) return false
        }
        return true
    }

    private fun isLikelyUtf8Text(bytes: ByteArray): Boolean {
        val sampleSize = minOf(bytes.size, 512)
        if (sampleSize == 0) return false
        var controlCount = 0
        for (i in 0 until sampleSize) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return false
            if (b < 0x09 || (b in 0x0E..0x1F)) controlCount++
        }
        return controlCount.toFloat() / sampleSize < 0.05f
    }
}
