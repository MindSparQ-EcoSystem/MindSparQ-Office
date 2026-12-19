package com.example.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val formatName: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val lastOpenedAt: Long,
    val isFavorite: Boolean = false,
    val pageCount: Int = 0,
    val isAppLocal: Boolean = false,
    val folderLabel: String = "Device",
    val signatureDetail: String = ""
)

@Entity(
    tableName = "reading_progress",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ReadingProgressEntity(
    @PrimaryKey val documentId: String,
    val currentPage: Int,
    val totalPages: Int,
    val zoomScale: Float,
    val updatedAt: Long
)

@Entity(
    tableName = "bookmarks",
    indices = [Index("documentId")],
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: String,
    val pageNumber: Int,
    val title: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "app_settings")
data class AppSettingEntity(
    @PrimaryKey val key: String,
    val value: String
)

@Entity(tableName = "ai_history")
data class AiHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: String?,
    val documentName: String?,
    val mode: String,
    val prompt: String,
    val response: String,
    val usedHighThinking: Boolean,
    val createdAt: Long = System.currentTimeMillis()
)
