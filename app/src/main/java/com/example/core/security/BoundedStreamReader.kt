package com.example.core.security

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class StreamLimitExceededException(message: String) : SecurityException(message)

/**
 * SEC-004: Centralized bounded stream & ZIP/XML reader protecting against
 * OOM exhaustion, ZIP bombs, path traversal, and XML external entity (XXE) attacks.
 */
object BoundedStreamReader {

    const val DEFAULT_MAX_ZIP_ENTRIES = 2_000
    const val DEFAULT_MAX_XML_ENTRY_BYTES = 10 * 1024 * 1024 // 10 MB per XML entry
    const val DEFAULT_MAX_ZIP_AGGREGATE_BYTES = 50 * 1024 * 1024 // 50 MB aggregate decompressed
    const val DEFAULT_MAX_AUDIO_BYTES = 12 * 1024 * 1024 // 12 MB inline audio cap
    const val DEFAULT_MAX_COMPRESSION_RATIO = 100.0
    private const val COMPRESSION_RATIO_CHECK_THRESHOLD = 64 * 1024 // 64 KB
    private const val BUFFER_SIZE = 8 * 1024

    /**
     * Reads up to [maxBytes] from [input] in fixed chunks without loading unbounded data into memory.
     * Throws [StreamLimitExceededException] as soon as the stream exceeds [maxBytes].
     */
    fun readBytesBounded(
        input: InputStream,
        maxBytes: Int,
        label: String = "Stream"
    ): ByteArray {
        require(maxBytes >= 0) { "maxBytes must be non-negative" }
        val baos = ByteArrayOutputStream(minOf(maxBytes, BUFFER_SIZE).coerceAtLeast(256))
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes.toLong()) {
                throw StreamLimitExceededException(
                    "$label exceeds maximum safe size limit of $maxBytes bytes."
                )
            }
            baos.write(buffer, 0, read)
        }
        return baos.toByteArray()
    }

    /**
     * Reads a local [File] with an upfront size check followed by a bounded stream read.
     */
    fun readFileBytesBounded(
        file: File,
        maxBytes: Int,
        label: String = file.name
    ): ByteArray {
        if (file.length() > maxBytes.toLong()) {
            throw StreamLimitExceededException(
                "$label exceeds maximum safe size limit of $maxBytes bytes."
            )
        }
        return file.inputStream().use { input ->
            readBytesBounded(input, maxBytes, label)
        }
    }

    /**
     * Validates a ZIP entry name against path traversal (`..`, absolute paths, NUL bytes).
     */
    fun isSafeZipEntryName(name: String): Boolean {
        if (name.isBlank() || name.contains('\u0000')) return false
        if (name.startsWith("/") || name.startsWith("\\")) return false
        val normalized = name.replace('\\', '/')
        return normalized.split('/').none { it == ".." }
    }

    /**
     * Checks declared and actual expansion ratio to detect ZIP bombs.
     */
    private fun checkCompressionRatio(
        entry: ZipEntry,
        actualUncompressedBytes: Long,
        maxCompressionRatio: Double
    ) {
        if (actualUncompressedBytes < COMPRESSION_RATIO_CHECK_THRESHOLD) return
        val compressed = entry.compressedSize
        if (compressed > 0L) {
            val ratio = actualUncompressedBytes.toDouble() / compressed.toDouble()
            if (ratio > maxCompressionRatio) {
                throw StreamLimitExceededException(
                    "ZIP entry '${entry.name}' exceeded safe compression ratio (${ratio.toInt()}:1)."
                )
            }
        }
    }

    /**
     * Safely reads a single target UTF-8 text entry from a ZIP stream with entry count,
     * uncompressed byte limit, and compression-ratio enforcement.
     */
    fun readZipEntryTextBounded(
        input: InputStream,
        targetPath: String,
        maxEntryBytes: Int = DEFAULT_MAX_XML_ENTRY_BYTES,
        maxEntries: Int = DEFAULT_MAX_ZIP_ENTRIES,
        maxCompressionRatio: Double = DEFAULT_MAX_COMPRESSION_RATIO
    ): String? {
        ZipInputStream(input).use { zis ->
            var scanned = 0
            while (true) {
                val entry = zis.nextEntry ?: break
                scanned++
                if (scanned > maxEntries) {
                    throw StreamLimitExceededException(
                        "ZIP archive exceeded maximum safe entry limit ($maxEntries)."
                    )
                }
                if (!isSafeZipEntryName(entry.name)) {
                    throw StreamLimitExceededException("Unsafe ZIP entry path: ${entry.name}")
                }
                val normalizedName = entry.name.trimStart('/')
                if (normalizedName.equals(targetPath.trimStart('/'), ignoreCase = true)) {
                    if (entry.size > maxEntryBytes.toLong()) {
                        throw StreamLimitExceededException(
                            "ZIP entry '${entry.name}' exceeds safe limit of $maxEntryBytes bytes."
                        )
                    }
                    val bytes = readBytesBounded(zis, maxEntryBytes, "ZIP entry '${entry.name}'")
                    checkCompressionRatio(entry, bytes.size.toLong(), maxCompressionRatio)
                    return bytes.toString(Charsets.UTF_8)
                }
            }
        }
        return null
    }

    /**
     * Safely reads all `.xml` entries from a ZIP stream while enforcing per-entry limits,
     * aggregate expanded size limits, entry count limits, path safety, and compression ratio checks.
     */
    fun readAllZipXmlEntriesBounded(
        input: InputStream,
        maxEntries: Int = DEFAULT_MAX_ZIP_ENTRIES,
        maxEntryBytes: Int = DEFAULT_MAX_XML_ENTRY_BYTES,
        maxTotalBytes: Int = DEFAULT_MAX_ZIP_AGGREGATE_BYTES,
        maxCompressionRatio: Double = DEFAULT_MAX_COMPRESSION_RATIO
    ): Map<String, String> {
        val map = mutableMapOf<String, String>()
        var aggregateBytes = 0L
        ZipInputStream(input).use { zis ->
            var count = 0
            while (true) {
                val entry = zis.nextEntry ?: break
                count++
                if (count > maxEntries) {
                    throw StreamLimitExceededException(
                        "ZIP archive exceeded maximum safe entry count ($maxEntries)."
                    )
                }
                if (!isSafeZipEntryName(entry.name)) {
                    throw StreamLimitExceededException("Unsafe ZIP entry path: ${entry.name}")
                }
                val normalizedName = entry.name.trimStart('/')
                if (!entry.isDirectory && normalizedName.endsWith(".xml", ignoreCase = true)) {
                    val remainingTotal = (maxTotalBytes.toLong() - aggregateBytes)
                        .coerceAtLeast(0L)
                        .coerceAtMost(maxEntryBytes.toLong())
                        .toInt()
                    val bytes = readBytesBounded(
                        zis,
                        remainingTotal,
                        "ZIP XML entry '$normalizedName'"
                    )
                    checkCompressionRatio(entry, bytes.size.toLong(), maxCompressionRatio)
                    aggregateBytes += bytes.size.toLong()
                    if (aggregateBytes > maxTotalBytes.toLong()) {
                        throw StreamLimitExceededException(
                            "ZIP archive exceeded safe aggregate XML size limit ($maxTotalBytes bytes)."
                        )
                    }
                    map[normalizedName] = bytes.toString(Charsets.UTF_8)
                }
            }
        }
        return map
    }

    /**
     * Returns a hardened [DocumentBuilderFactory] with XXE and DOCTYPE declarations disabled.
     */
    fun newSafeDocumentBuilderFactory(): DocumentBuilderFactory {
        return DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isXIncludeAware = false
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
    }
}
