package com.example.engine.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

private const val TAG = "AndroidPdfEngine"

sealed interface PdfOpenResult {
    data class Success(val pageCount: Int, val pageAspectRatio: Float) : PdfOpenResult
    data class Error(val kind: PdfErrorKind, val detail: String) : PdfOpenResult
}

enum class PdfErrorKind {
    PASSWORD_PROTECTED,
    PERMISSION_REVOKED,
    CORRUPT_OR_INVALID,
    RENDERER_FAILURE
}

/**
 * Bounded LRU bitmap cache sized safely to <= 1/8 of JVM max heap (capped at 24 MB)
 * so 100+ page PDFs never cause OutOfMemoryError.
 */
class BoundedPdfBitmapCache(
    maxBytes: Int = computeSafeCacheBytes()
) {
    private val cache = object : LruCache<String, Bitmap>(maxBytes.coerceAtLeast(2 * 1024 * 1024)) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    fun get(key: String): Bitmap? = cache.get(key)?.takeIf { !it.isRecycled }

    fun put(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            cache.put(key, bitmap)
        }
    }

    fun clear() {
        cache.evictAll()
    }

    fun approximateSizeKb(): Int = cache.size() / 1024

    companion object {
        fun computeSafeCacheBytes(): Int {
            val maxHeap = Runtime.getRuntime().maxMemory().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            return (maxHeap / 8).coerceIn(4 * 1024 * 1024, 24 * 1024 * 1024)
        }
    }
}

/**
 * Real Android PdfRenderer wrapper with Mutex serialization (PdfRenderer allows only one open Page
 * at a time), bounded LRU caching, lazy page & thumbnail rendering, and explicit error classification.
 */
class AndroidPdfEngine(
    private val context: Context,
    val bitmapCache: BoundedPdfBitmapCache = BoundedPdfBitmapCache()
) {
    private val renderMutex = Mutex()
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var pdfRenderer: PdfRenderer? = null
    private var activeUri: String? = null

    suspend fun open(uriString: String): PdfOpenResult = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            closeInternal()
            try {
                val uri = Uri.parse(uriString)
                val pfd = if (uri.scheme == "file") {
                    val file = File(uri.path.orEmpty())
                    if (!file.exists()) {
                        return@withLock PdfOpenResult.Error(
                            PdfErrorKind.PERMISSION_REVOKED,
                            "Local file no longer exists on disk."
                        )
                    }
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                } else {
                    context.contentResolver.openFileDescriptor(uri, "r")
                        ?: return@withLock PdfOpenResult.Error(
                            PdfErrorKind.PERMISSION_REVOKED,
                            "Storage provider returned null descriptor."
                        )
                }

                val renderer = try {
                    PdfRenderer(pfd)
                } catch (sec: SecurityException) {
                    runCatching { pfd.close() }
                    Log.w(TAG, "Encrypted or password-protected PDF detected: $uriString", sec)
                    return@withLock PdfOpenResult.Error(
                        PdfErrorKind.PASSWORD_PROTECTED,
                        sec.localizedMessage ?: "PDF requires a password."
                    )
                } catch (io: IOException) {
                    runCatching { pfd.close() }
                    Log.e(TAG, "Invalid or corrupt PDF: $uriString", io)
                    return@withLock PdfOpenResult.Error(
                        PdfErrorKind.CORRUPT_OR_INVALID,
                        io.localizedMessage ?: "Corrupt or unsupported PDF structure."
                    )
                }

                val count = renderer.pageCount
                if (count <= 0) {
                    renderer.close()
                    pfd.close()
                    return@withLock PdfOpenResult.Error(
                        PdfErrorKind.CORRUPT_OR_INVALID,
                        "PDF contains zero pages."
                    )
                }

                var aspectRatio = 0.707f // Standard A4 ratio fallback
                renderer.openPage(0).use { firstPage ->
                    if (firstPage.height > 0) {
                        aspectRatio = (firstPage.width.toFloat() / firstPage.height.toFloat())
                            .coerceIn(0.45f, 2.0f)
                    }
                }

                fileDescriptor = pfd
                pdfRenderer = renderer
                activeUri = uriString
                PdfOpenResult.Success(pageCount = count, pageAspectRatio = aspectRatio)
            } catch (fnf: FileNotFoundException) {
                Log.w(TAG, "PDF not found or access revoked", fnf)
                PdfOpenResult.Error(
                    PdfErrorKind.PERMISSION_REVOKED,
                    fnf.localizedMessage ?: "Permission revoked or file moved."
                )
            } catch (sec: SecurityException) {
                Log.w(TAG, "URI permission revoked", sec)
                PdfOpenResult.Error(
                    PdfErrorKind.PERMISSION_REVOKED,
                    sec.localizedMessage ?: "Read permission is no longer granted."
                )
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected PDF open failure", e)
                PdfOpenResult.Error(
                    PdfErrorKind.RENDERER_FAILURE,
                    e.localizedMessage ?: "Failed to open PDF renderer."
                )
            }
        }
    }

    /**
     * Lazily renders a single page at the requested width (bounded to prevent huge allocations)
     * and stores it in the bounded LRU bitmap cache.
     */
    suspend fun renderPage(
        pageIndex: Int,
        targetWidthPx: Int,
        isThumbnail: Boolean = false
    ): Bitmap? = withContext(Dispatchers.IO) {
        val clampedWidth = if (isThumbnail) {
            targetWidthPx.coerceIn(120, 260)
        } else {
            targetWidthPx.coerceIn(480, 1800)
        }
        val bucketWidth = (clampedWidth / 64) * 64
        val cacheKey = "${activeUri.orEmpty()}#$pageIndex#${if (isThumbnail) "thumb" else "page"}#$bucketWidth"

        bitmapCache.get(cacheKey)?.let { return@withContext it }

        renderMutex.withLock {
            bitmapCache.get(cacheKey)?.let { return@withLock it }
            val renderer = pdfRenderer ?: return@withLock null
            if (pageIndex !in 0 until renderer.pageCount) return@withLock null

            try {
                renderer.openPage(pageIndex).use { page ->
                    val ratio = if (page.width > 0) {
                        page.height.toFloat() / page.width.toFloat()
                    } else {
                        1.414f
                    }
                    val width = bucketWidth.coerceAtLeast(120)
                    val height = (width * ratio).toInt().coerceIn(120, 2800)
                    val config = if (isThumbnail) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                    val bitmap = Bitmap.createBitmap(width, height, config)
                    // Fill crisp paper-white background before rendering PDF page
                    Canvas(bitmap).drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmapCache.put(cacheKey, bitmap)
                    bitmap
                }
            } catch (oom: OutOfMemoryError) {
                Log.e(TAG, "OOM while rendering page $pageIndex; evicting cache", oom)
                bitmapCache.clear()
                null
            } catch (e: Exception) {
                Log.e(TAG, "Error rendering PDF page $pageIndex", e)
                null
            }
        }
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            closeInternal()
        }
    }

    fun clearCache() {
        bitmapCache.clear()
    }

    private fun closeInternal() {
        runCatching { pdfRenderer?.close() }
        runCatching { fileDescriptor?.close() }
        pdfRenderer = null
        fileDescriptor = null
        activeUri = null
    }
}
