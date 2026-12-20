package com.example.core.storage

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.FileProvider
import com.example.core.document.FormatDetector
import com.example.core.model.DocumentItem
import com.example.core.security.BoundedStreamReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

private const val TAG = "SafDocumentManager"

class SafDocumentManager(private val context: Context) {

    val localDocumentsDir: File
        get() = File(context.filesDir, "documents").apply { mkdirs() }

    /**
     * Persists read (and optionally write) SAF permissions when the provider supports it.
     */
    fun takePersistablePermission(uri: Uri) {
        val resolver = context.contentResolver
        try {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            try {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {
                Log.w(TAG, "Provider did not grant persistable permission for $uri", e)
            }
        }
    }

    /**
     * Inspects any content:// or file:// URI via ContentResolver metadata + magic-byte header read.
     */
    suspend fun inspectUri(
        uri: Uri,
        folderLabel: String = "Device",
        isAppLocal: Boolean = false
    ): DocumentItem? = withContext(Dispatchers.IO) {
        try {
            var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Untitled"
            var sizeBytes = 0L
            var lastModified = System.currentTimeMillis()
            val resolverMime = context.contentResolver.getType(uri)

            if (uri.scheme == "file") {
                val file = File(uri.path.orEmpty())
                if (!file.exists()) return@withContext null
                displayName = file.name
                sizeBytes = file.length()
                lastModified = file.lastModified()
            } else {
                context.contentResolver.query(
                    uri,
                    arrayOf(
                        OpenableColumns.DISPLAY_NAME,
                        OpenableColumns.SIZE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            displayName = cursor.getString(nameIdx)
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                        val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                        if (modIdx >= 0 && !cursor.isNull(modIdx)) {
                            val mod = cursor.getLong(modIdx)
                            if (mod > 0) lastModified = mod
                        }
                    }
                }
            }

            // Read up to 4096 bytes for reliable magic-byte & ZIP OOXML/ODF inspection
            val headerBytes = readHeaderBytes(uri, 4096)
            val detection = FormatDetector.detect(
                headerBytes = headerBytes,
                mimeType = resolverMime,
                fileName = displayName
            )

            DocumentItem(
                id = stableIdForUri(uri.toString()),
                uriString = uri.toString(),
                displayName = displayName,
                mimeType = resolverMime ?: detection.format.primaryMimeType,
                format = detection.format,
                sizeBytes = sizeBytes,
                lastModified = lastModified,
                lastOpenedAt = System.currentTimeMillis(),
                isFavorite = false,
                pageCount = 0,
                isAppLocal = isAppLocal,
                folderLabel = folderLabel,
                signatureDetail = detection.signatureDetail
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to inspect URI: $uri", e)
            null
        }
    }

    /**
     * Lists documents inside a user-picked SAF folder tree URI without requiring broad storage permissions.
     */
    suspend fun listFolderDocuments(treeUri: Uri): List<DocumentItem> = withContext(Dispatchers.IO) {
        takePersistablePermission(treeUri)
        val results = mutableListOf<DocumentItem>()
        try {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val folderName = treeDocId.substringAfterLast('/').substringAfterLast(':').ifBlank { "Imported Folder" }
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)

            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )

            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                var count = 0
                while (cursor.moveToNext() && count < 100) {
                    val mime = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx) else ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else "Document"
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else System.currentTimeMillis()

                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val header = readHeaderBytes(docUri, 2048)
                    val detection = FormatDetector.detect(header, mime, name)

                    results.add(
                        DocumentItem(
                            id = stableIdForUri(docUri.toString()),
                            uriString = docUri.toString(),
                            displayName = name,
                            mimeType = mime.ifBlank { detection.format.primaryMimeType },
                            format = detection.format,
                            sizeBytes = size,
                            lastModified = modified,
                            lastOpenedAt = 0L,
                            isFavorite = false,
                            pageCount = 0,
                            isAppLocal = false,
                            folderLabel = folderName,
                            signatureDetail = detection.signatureDetail
                        )
                    )
                    count++
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to browse SAF folder $treeUri", e)
        }
        results
    }

    suspend fun readTextContent(uriString: String, maxBytes: Int = 256 * 1024): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(uriString)
                val stream = openInputStream(uri)
                    ?: throw IllegalStateException("Cannot open document stream.")
                stream.use { input ->
                    val buffer = ByteArray(maxBytes)
                    val read = input.read(buffer)
                    if (read <= 0) "" else String(buffer, 0, read, Charsets.UTF_8)
                }
            }
        }

    suspend fun loadBitmapBounded(uriString: String, maxDimension: Int = 1600): Result<Bitmap> =
        withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(uriString)
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
                    ?: throw IllegalStateException("Cannot read image stream.")

                var sampleSize = 1
                while (boundsOpts.outWidth / sampleSize > maxDimension ||
                    boundsOpts.outHeight / sampleSize > maxDimension
                ) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
                    ?: throw IllegalStateException("Unable to decode image.")
            }
        }

    suspend fun readAudioBytes(
        uri: Uri,
        maxBytes: Int = BoundedStreamReader.DEFAULT_MAX_AUDIO_BYTES
    ): Result<Pair<ByteArray, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val mime = context.contentResolver.getType(uri) ?: "audio/mp4"
                val bytes = openInputStream(uri)?.use { input ->
                    BoundedStreamReader.readBytesBounded(input, maxBytes, "Audio file")
                } ?: throw IllegalStateException("Could not open audio file.")
                bytes to mime
            }
        }

    /**
     * Renames an app-local file or attempts SAF DocumentsContract.renameDocument where permitted.
     */
    suspend fun renameDocument(item: DocumentItem, newDisplayName: String): Result<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanName = newDisplayName.trim()
                require(cleanName.isNotEmpty()) { "Filename cannot be empty." }
                require(!cleanName.contains('/') && !cleanName.contains('\\') && !cleanName.contains("..")) {
                    "Filename contains invalid path characters."
                }

                val uri = Uri.parse(item.uriString)
                if (item.isAppLocal && uri.scheme == "file") {
                    val oldFile = File(uri.path.orEmpty())
                    val parentCanonical = oldFile.parentFile?.canonicalFile
                        ?: throw IllegalStateException("Invalid local parent directory.")
                    val targetFile = File(parentCanonical, cleanName)
                    require(targetFile.canonicalFile.parentFile == parentCanonical) {
                        "Invalid target filename path."
                    }
                    if (!oldFile.renameTo(targetFile)) {
                        throw IllegalStateException("Unable to rename local file.")
                    }
                    targetFile.name to Uri.fromFile(targetFile).toString()
                } else {
                    val renamedUri = DocumentsContract.renameDocument(
                        context.contentResolver,
                        uri,
                        cleanName
                    ) ?: throw IllegalStateException("Storage provider does not permit renaming.")
                    cleanName to renamedUri.toString()
                }
            }
        }

    suspend fun deleteLocalFileIfOwned(item: DocumentItem): Boolean = withContext(Dispatchers.IO) {
        if (!item.isAppLocal) return@withContext false
        val uri = Uri.parse(item.uriString)
        if (uri.scheme == "file") {
            val file = File(uri.path.orEmpty())
            file.exists() && file.delete()
        } else {
            false
        }
    }

    fun buildShareIntent(item: DocumentItem): Intent {
        val shareUri = resolveShareableUri(item)
        return Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank { item.format.primaryMimeType }
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_SUBJECT, item.displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildOpenWithIntent(item: DocumentItem): Intent {
        val openUri = resolveShareableUri(item)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(openUri, item.mimeType.ifBlank { item.format.primaryMimeType })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun resolveShareableUri(item: DocumentItem): Uri {
        val uri = Uri.parse(item.uriString)
        return if (uri.scheme == "file") {
            val file = File(uri.path.orEmpty())
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else {
            uri
        }
    }

    fun hasReadAccess(uriString: String): Boolean {
        val uri = Uri.parse(uriString)
        return if (uri.scheme == "file") {
            File(uri.path.orEmpty()).canRead()
        } else {
            try {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            } catch (_: Exception) {
                false
            }
        }
    }

    fun openReadableStream(uriString: String) = openInputStream(Uri.parse(uriString))

    suspend fun saveLocalBytes(
        fileName: String,
        bytes: ByteArray,
        folderLabel: String = "MindSparQ Edits"
    ): Result<DocumentItem> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = fileName.trim().replace(Regex("[^a-zA-Z0-9._\\- \\u0900-\\u097F]"), "_")
                .ifBlank { "MindSparQ_File_${System.currentTimeMillis()}.txt" }
            val target = File(localDocumentsDir, safeName)
            val tmp = File(localDocumentsDir, "$safeName.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            val uri = Uri.fromFile(target)
            inspectUri(uri, folderLabel = folderLabel, isAppLocal = true)
                ?: throw IllegalStateException("Saved file could not be indexed.")
        }
    }

    fun openInputStream(uri: Uri) =
        if (uri.scheme == "file") {
            File(uri.path.orEmpty()).takeIf { it.exists() }?.inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
        }

    private fun readHeaderBytes(uri: Uri, maxBytes: Int): ByteArray? {
        return try {
            openInputStream(uri)?.use { stream ->
                val buffer = ByteArray(maxBytes)
                val read = stream.read(buffer)
                if (read > 0) buffer.copyOf(read) else ByteArray(0)
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        fun stableIdForUri(uriString: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(uriString.toByteArray())
            return digest.take(12).joinToString("") { "%02x".format(it) }
        }
    }
}
