package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.core.model.AiInteraction
import com.example.core.model.AiPrivacyMode
import com.example.core.model.AppPreferences
import com.example.core.model.DocumentBookmark
import com.example.core.model.DocumentFormat
import com.example.core.model.DocumentItem
import com.example.core.model.ReaderThemeMode
import com.example.core.model.ReadingProgress
import com.example.core.model.ThemePreference
import com.example.core.security.DatabasePassphraseManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        DocumentEntity::class,
        ReadingProgressEntity::class,
        BookmarkEntity::class,
        AppSettingEntity::class,
        AiHistoryEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class MindSparqDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun readingProgressDao(): ReadingProgressDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun appSettingDao(): AppSettingDao
    abstract fun aiHistoryDao(): AiHistoryDao

    companion object {
        const val DATABASE_NAME = "mindsparq_office.db"

        @Volatile
        private var INSTANCE: MindSparqDatabase? = null

        fun getInstance(context: Context): MindSparqDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildEncryptedDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildEncryptedDatabase(appContext: Context): MindSparqDatabase {
            System.loadLibrary("sqlcipher")
            val passphraseManager = DatabasePassphraseManager(appContext)
            val passphrase = passphraseManager.getOrCreatePassphrase()
            val dbFile = appContext.getDatabasePath(DATABASE_NAME)
            passphraseManager.migratePlaintextDatabaseIfNeeded(dbFile, passphrase)
            val factory = SupportOpenHelperFactory(passphrase)
            return Room.databaseBuilder(
                appContext,
                MindSparqDatabase::class.java,
                DATABASE_NAME
            )
                .openHelperFactory(factory)
                .build()
        }
    }
}

class DocumentRepository(private val db: MindSparqDatabase) {

    private val documentDao = db.documentDao()
    private val progressDao = db.readingProgressDao()
    private val bookmarkDao = db.bookmarkDao()
    private val settingDao = db.appSettingDao()
    private val aiHistoryDao = db.aiHistoryDao()

    val allDocuments: Flow<List<DocumentItem>> =
        documentDao.observeAllDocuments().map { rows ->
            rows.map { row ->
                DocumentItem(
                    id = row.id,
                    uriString = row.uriString,
                    displayName = row.displayName,
                    mimeType = row.mimeType,
                    format = DocumentFormat.fromNameSafe(row.formatName),
                    sizeBytes = row.sizeBytes,
                    lastModified = row.lastModified,
                    lastOpenedAt = row.lastOpenedAt,
                    isFavorite = row.isFavorite,
                    pageCount = row.pageCount,
                    isAppLocal = row.isAppLocal,
                    folderLabel = row.folderLabel,
                    signatureDetail = row.signatureDetail,
                    lastReadPage = row.lastReadPage ?: 0
                )
            }
        }

    val preferences: Flow<AppPreferences> = settingDao.observeAll().map { entries ->
        val map = entries.associate { it.key to it.value }
        AppPreferences(
            themePreference = map[KEY_THEME]?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() }
                ?: ThemePreference.SYSTEM,
            readerThemeMode = map[KEY_READER_THEME]?.let { runCatching { ReaderThemeMode.valueOf(it) }.getOrNull() }
                ?: ReaderThemeMode.LIGHT,
            aiPrivacyMode = map[KEY_AI_PRIVACY]?.let { runCatching { AiPrivacyMode.valueOf(it) }.getOrNull() }
                ?: AiPrivacyMode.ASK_BEFORE_UPLOAD,
            highThinkingDefault = map[KEY_HIGH_THINKING]?.toBooleanStrictOrNull() ?: false
        )
    }

    val aiHistory: Flow<List<AiInteraction>> = aiHistoryDao.observeHistory().map { list ->
        list.map {
            AiInteraction(
                id = it.id,
                documentId = it.documentId,
                documentName = it.documentName,
                mode = it.mode,
                prompt = it.prompt,
                response = it.response,
                usedHighThinking = it.usedHighThinking,
                createdAt = it.createdAt
            )
        }
    }

    suspend fun documentCount(): Int = documentDao.count()

    suspend fun getDocumentById(id: String): DocumentItem? {
        val entity = documentDao.getById(id) ?: return null
        val progress = progressDao.getProgress(id)
        return DocumentItem(
            id = entity.id,
            uriString = entity.uriString,
            displayName = entity.displayName,
            mimeType = entity.mimeType,
            format = DocumentFormat.fromNameSafe(entity.formatName),
            sizeBytes = entity.sizeBytes,
            lastModified = entity.lastModified,
            lastOpenedAt = entity.lastOpenedAt,
            isFavorite = entity.isFavorite,
            pageCount = entity.pageCount,
            isAppLocal = entity.isAppLocal,
            folderLabel = entity.folderLabel,
            signatureDetail = entity.signatureDetail,
            lastReadPage = progress?.currentPage ?: 0
        )
    }

    suspend fun getDocumentByUri(uriString: String): DocumentEntity? =
        documentDao.getByUri(uriString)

    suspend fun upsertDocument(item: DocumentItem) {
        documentDao.upsert(
            DocumentEntity(
                id = item.id,
                uriString = item.uriString,
                displayName = item.displayName,
                mimeType = item.mimeType,
                formatName = item.format.name,
                sizeBytes = item.sizeBytes,
                lastModified = item.lastModified,
                lastOpenedAt = item.lastOpenedAt,
                isFavorite = item.isFavorite,
                pageCount = item.pageCount,
                isAppLocal = item.isAppLocal,
                folderLabel = item.folderLabel,
                signatureDetail = item.signatureDetail
            )
        )
    }

    suspend fun markOpened(id: String) {
        documentDao.updateLastOpened(id, System.currentTimeMillis())
    }

    suspend fun toggleFavorite(id: String, currentValue: Boolean) {
        documentDao.setFavorite(id, !currentValue)
    }

    suspend fun updatePageCount(id: String, pageCount: Int) {
        documentDao.updatePageCount(id, pageCount)
    }

    suspend fun updateNameAndUri(id: String, newName: String, newUri: String) {
        documentDao.updateNameAndUri(id, newName, newUri)
    }

    suspend fun removeDocument(id: String) {
        documentDao.deleteById(id)
    }

    suspend fun getReadingProgress(documentId: String): ReadingProgress? {
        val entity = progressDao.getProgress(documentId) ?: return null
        return ReadingProgress(
            documentId = entity.documentId,
            currentPage = entity.currentPage,
            totalPages = entity.totalPages,
            zoomScale = entity.zoomScale,
            updatedAt = entity.updatedAt
        )
    }

    suspend fun saveReadingProgress(
        documentId: String,
        currentPage: Int,
        totalPages: Int,
        zoomScale: Float
    ) {
        progressDao.upsert(
            ReadingProgressEntity(
                documentId = documentId,
                currentPage = currentPage,
                totalPages = totalPages,
                zoomScale = zoomScale,
                updatedAt = System.currentTimeMillis()
            )
        )
        if (totalPages > 0) {
            documentDao.updatePageCount(documentId, totalPages)
        }
    }

    fun observeBookmarks(documentId: String): Flow<List<DocumentBookmark>> =
        bookmarkDao.observeForDocument(documentId).map { list ->
            list.map {
                DocumentBookmark(
                    id = it.id,
                    documentId = it.documentId,
                    pageNumber = it.pageNumber,
                    title = it.title,
                    note = it.note,
                    createdAt = it.createdAt
                )
            }
        }

    suspend fun addBookmark(documentId: String, pageNumber: Int, title: String, note: String = "") {
        bookmarkDao.insert(
            BookmarkEntity(
                documentId = documentId,
                pageNumber = pageNumber,
                title = title,
                note = note
            )
        )
    }

    suspend fun deleteBookmark(id: Long) {
        bookmarkDao.deleteById(id)
    }

    suspend fun saveThemePreference(theme: ThemePreference) {
        settingDao.put(AppSettingEntity(KEY_THEME, theme.name))
    }

    suspend fun saveReaderThemeMode(mode: ReaderThemeMode) {
        settingDao.put(AppSettingEntity(KEY_READER_THEME, mode.name))
    }

    suspend fun saveAiPrivacyMode(mode: AiPrivacyMode) {
        settingDao.put(AppSettingEntity(KEY_AI_PRIVACY, mode.name))
    }

    suspend fun saveHighThinkingDefault(enabled: Boolean) {
        settingDao.put(AppSettingEntity(KEY_HIGH_THINKING, enabled.toString()))
    }

    suspend fun recordAiInteraction(entry: AiInteraction) {
        aiHistoryDao.insert(
            AiHistoryEntity(
                documentId = entry.documentId,
                documentName = entry.documentName,
                mode = entry.mode,
                prompt = entry.prompt,
                response = entry.response,
                usedHighThinking = entry.usedHighThinking,
                createdAt = entry.createdAt
            )
        )
    }

    suspend fun clearAiHistory() {
        aiHistoryDao.clearAll()
    }

    companion object {
        private const val KEY_THEME = "theme_preference"
        private const val KEY_READER_THEME = "reader_theme_mode"
        private const val KEY_AI_PRIVACY = "ai_privacy_mode"
        private const val KEY_HIGH_THINKING = "high_thinking_default"
    }
}
