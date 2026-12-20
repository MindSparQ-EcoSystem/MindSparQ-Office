package com.example.core.model

enum class DocumentCategory(val label: String) {
    ALL("All"),
    PDF("PDF"),
    WORD("Word"),
    SHEETS("Sheets"),
    SLIDES("Slides"),
    NOTES("Notes"),
    DATA("Code & Data"),
    IMAGES("Images"),
    MEDIA("Media"),
    ARCHIVES("Archives")
}

enum class DocumentFormat(
    val displayName: String,
    val badge: String,
    val primaryMimeType: String,
    val category: DocumentCategory,
    val isOfficeFormat: Boolean = false
) {
    PDF("PDF Document", "PDF", "application/pdf", DocumentCategory.PDF),
    DOCX("Word Document", "DOCX", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", DocumentCategory.WORD, true),
    DOC("Word 97-2003", "DOC", "application/msword", DocumentCategory.WORD, true),
    ODT("OpenDocument Text", "ODT", "application/vnd.oasis.opendocument.text", DocumentCategory.WORD, true),
    RTF("Rich Text Document", "RTF", "application/rtf", DocumentCategory.WORD, true),
    EPUB("EPUB Book", "EPUB", "application/epub+zip", DocumentCategory.WORD),
    XLSX("Excel Spreadsheet", "XLSX", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", DocumentCategory.SHEETS, true),
    XLSM("Excel Macro Sheet", "XLSM", "application/vnd.ms-excel.sheet.macroEnabled.12", DocumentCategory.SHEETS, true),
    XLS("Excel 97-2003", "XLS", "application/vnd.ms-excel", DocumentCategory.SHEETS, true),
    ODS("OpenDocument Sheet", "ODS", "application/vnd.oasis.opendocument.spreadsheet", DocumentCategory.SHEETS, true),
    CSV("CSV Table", "CSV", "text/csv", DocumentCategory.SHEETS),
    TSV("TSV Table", "TSV", "text/tab-separated-values", DocumentCategory.SHEETS),
    SAV("SPSS Data File", "SAV", "application/octet-stream", DocumentCategory.SHEETS),
    PPTX("PowerPoint Deck", "PPTX", "application/vnd.openxmlformats-officedocument.presentationml.presentation", DocumentCategory.SLIDES, true),
    PPSX("PowerPoint Show", "PPSX", "application/vnd.openxmlformats-officedocument.presentationml.slideshow", DocumentCategory.SLIDES, true),
    PPT("PowerPoint 97-2003", "PPT", "application/vnd.ms-powerpoint", DocumentCategory.SLIDES, true),
    ODP("OpenDocument Slides", "ODP", "application/vnd.oasis.opendocument.presentation", DocumentCategory.SLIDES, true),
    TXT("Plain Text", "TXT", "text/plain", DocumentCategory.NOTES),
    MARKDOWN("Markdown Note", "MD", "text/markdown", DocumentCategory.NOTES),
    HTML("HTML Document", "HTML", "text/html", DocumentCategory.NOTES),
    LOG("Log File", "LOG", "text/plain", DocumentCategory.NOTES),
    JSON("JSON Data", "JSON", "application/json", DocumentCategory.DATA),
    XML("XML / SAP IDoc", "XML", "application/xml", DocumentCategory.DATA),
    YAML("YAML Config", "YAML", "application/x-yaml", DocumentCategory.DATA),
    SQL("SQL Script", "SQL", "application/sql", DocumentCategory.DATA),
    IMAGE_PNG("PNG Image", "PNG", "image/png", DocumentCategory.IMAGES),
    IMAGE_JPEG("JPEG Image", "JPG", "image/jpeg", DocumentCategory.IMAGES),
    IMAGE_WEBP("WebP Image", "WEBP", "image/webp", DocumentCategory.IMAGES),
    IMAGE_GIF("GIF Image", "GIF", "image/gif", DocumentCategory.IMAGES),
    IMAGE_BMP("BMP Image", "BMP", "image/bmp", DocumentCategory.IMAGES),
    AUDIO_MP3("MP3 Audio", "MP3", "audio/mpeg", DocumentCategory.MEDIA),
    AUDIO_WAV("WAV Audio", "WAV", "audio/wav", DocumentCategory.MEDIA),
    AUDIO_M4A("M4A Audio", "M4A", "audio/mp4", DocumentCategory.MEDIA),
    VIDEO_MP4("MP4 Video", "MP4", "video/mp4", DocumentCategory.MEDIA),
    VIDEO_WEBM("WebM Video", "WEBM", "video/webm", DocumentCategory.MEDIA),
    ARCHIVE_ZIP("ZIP Archive", "ZIP", "application/zip", DocumentCategory.ARCHIVES),
    ARCHIVE_GZ("GZIP Archive", "GZ", "application/gzip", DocumentCategory.ARCHIVES),
    UNKNOWN("Document", "FILE", "application/octet-stream", DocumentCategory.ALL);

    companion object {
        fun fromNameSafe(raw: String): DocumentFormat =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class EngineCapability {
    READ,
    ANNOTATE,
    EDIT,
    EXPORT,
    CONVERT,
    OCR,
    UNSUPPORTED
}

enum class OpenMode {
    VIEW,
    ANNOTATE,
    EDIT
}

data class DocumentSource(
    val id: String,
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val format: DocumentFormat,
    val signatureVerified: Boolean,
    val signatureDetail: String,
    val sizeBytes: Long
)

interface DocumentEngine {
    val id: String
    val engineName: String
    val supportedFormats: Set<DocumentFormat>

    fun capabilitiesFor(document: DocumentSource): Set<EngineCapability>
}

enum class RouteDestination {
    NATIVE_PDF_READER,
    NATIVE_TEXT_READER,
    UNIVERSAL_SPREADSHEET_EDITOR,
    UNIVERSAL_SLIDES_EDITOR,
    NATIVE_IMAGE_VIEWER,
    UNIVERSAL_MEDIA_PLAYER,
    UNIVERSAL_ARCHIVE_BROWSER,
    OFFICE_INSPECTOR_EXTERNAL
}

data class DocumentRoutingResult(
    val engineId: String,
    val engineName: String,
    val destination: RouteDestination,
    val capabilities: Set<EngineCapability>,
    val statusNote: String
)

data class DocumentItem(
    val id: String,
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val format: DocumentFormat,
    val sizeBytes: Long,
    val lastModified: Long,
    val lastOpenedAt: Long,
    val isFavorite: Boolean,
    val pageCount: Int,
    val isAppLocal: Boolean,
    val folderLabel: String,
    val signatureDetail: String,
    val lastReadPage: Int = 0
)

data class ReadingProgress(
    val documentId: String,
    val currentPage: Int,
    val totalPages: Int,
    val zoomScale: Float,
    val updatedAt: Long
)

data class DocumentBookmark(
    val id: Long = 0,
    val documentId: String,
    val pageNumber: Int,
    val title: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class AiInteraction(
    val id: Long = 0,
    val documentId: String?,
    val documentName: String?,
    val mode: String,
    val prompt: String,
    val response: String,
    val usedHighThinking: Boolean,
    val createdAt: Long = System.currentTimeMillis()
)

enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class ReaderThemeMode(val label: String) {
    LIGHT("Paper"),
    SEPIA("Sepia"),
    DARK("Night")
}

enum class AiPrivacyMode(val label: String, val description: String) {
    ASK_BEFORE_UPLOAD(
        "Ask Before Upload",
        "Confirm before sending any prompt, PDF page, or audio clip to Cloud AI."
    ),
    SEAMLESS_CLOUD(
        "Seamless Cloud AI",
        "Process explicit AI requests immediately without extra confirmation dialogs."
    ),
    LOCAL_ONLY(
        "Local-Only Mode",
        "Pause all Cloud AI network calls. Keep 100% of operations strictly offline."
    )
}

enum class SortOption(val label: String) {
    RECENT("Recently Opened"),
    NAME_ASC("Name (A-Z)"),
    MODIFIED_DESC("Date Modified"),
    SIZE_DESC("Largest First"),
    TYPE("Format Type")
}

data class AppPreferences(
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val readerThemeMode: ReaderThemeMode = ReaderThemeMode.LIGHT,
    val aiPrivacyMode: AiPrivacyMode = AiPrivacyMode.ASK_BEFORE_UPLOAD,
    val highThinkingDefault: Boolean = false
)
