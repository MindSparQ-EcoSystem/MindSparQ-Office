package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class DocumentWithProgressRow(
    val id: String,
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val formatName: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val lastOpenedAt: Long,
    val isFavorite: Boolean,
    val pageCount: Int,
    val isAppLocal: Boolean,
    val folderLabel: String,
    val signatureDetail: String,
    val lastReadPage: Int?
)

@Dao
interface DocumentDao {
    @Query(
        """
        SELECT d.*, rp.currentPage AS lastReadPage
        FROM documents d
        LEFT JOIN reading_progress rp ON d.id = rp.documentId
        ORDER BY d.lastOpenedAt DESC, d.lastModified DESC
        """
    )
    fun observeAllDocuments(): Flow<List<DocumentWithProgressRow>>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DocumentEntity?

    @Query("SELECT * FROM documents WHERE uriString = :uriString LIMIT 1")
    suspend fun getByUri(uriString: String): DocumentEntity?

    @Query("SELECT COUNT(*) FROM documents")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(document: DocumentEntity)

    @Query("UPDATE documents SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("UPDATE documents SET lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun updateLastOpened(id: String, timestamp: Long)

    @Query("UPDATE documents SET pageCount = :pageCount WHERE id = :id")
    suspend fun updatePageCount(id: String, pageCount: Int)

    @Query("UPDATE documents SET displayName = :newName, uriString = :newUri WHERE id = :id")
    suspend fun updateNameAndUri(id: String, newName: String, newUri: String)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ReadingProgressDao {
    @Query("SELECT * FROM reading_progress WHERE documentId = :documentId LIMIT 1")
    suspend fun getProgress(documentId: String): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress WHERE documentId = :documentId LIMIT 1")
    fun observeProgress(documentId: String): Flow<ReadingProgressEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: ReadingProgressEntity)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE documentId = :documentId ORDER BY pageNumber ASC, createdAt DESC")
    fun observeForDocument(documentId: String): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface AppSettingDao {
    @Query("SELECT * FROM app_settings")
    fun observeAll(): Flow<List<AppSettingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(setting: AppSettingEntity)
}

@Dao
interface AiHistoryDao {
    @Query("SELECT * FROM ai_history ORDER BY createdAt DESC LIMIT 50")
    fun observeHistory(): Flow<List<AiHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: AiHistoryEntity): Long

    @Query("DELETE FROM ai_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM ai_history")
    suspend fun clearAll()
}
