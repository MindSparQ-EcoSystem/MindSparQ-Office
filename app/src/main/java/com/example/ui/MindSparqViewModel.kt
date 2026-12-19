package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.auth.GoogleAuthManager
import com.example.core.auth.UserProfileState
import com.example.core.database.DocumentRepository
import com.example.core.database.MindSparqDatabase
import com.example.core.document.UniversalDocumentRouter
import com.example.core.model.AiInteraction
import com.example.core.model.AiPrivacyMode
import com.example.core.model.AppPreferences
import com.example.core.model.DocumentBookmark
import com.example.core.model.DocumentCategory
import com.example.core.model.DocumentFormat
import com.example.core.model.DocumentItem
import com.example.core.model.DocumentRoutingResult
import com.example.core.model.DocumentSource
import com.example.core.model.ReaderThemeMode
import com.example.core.model.RouteDestination
import com.example.core.model.SortOption
import com.example.core.model.ThemePreference
import com.example.core.storage.LocalPdfGenerator
import com.example.core.storage.SafDocumentManager
import com.example.engine.ai.AiProviderHubState
import com.example.engine.ai.AiProviderRegistry
import com.example.engine.ai.AiProviderType
import com.example.engine.ai.MindSparqAiEngine
import com.example.engine.ai.VoiceRecorderController
import com.example.engine.office.ArchiveEntryInfo
import com.example.engine.office.DocxOdtRtfEngine
import com.example.engine.office.PresentationDeckEngine
import com.example.engine.office.SlideItemModel
import com.example.engine.office.SpreadsheetFormulaEngine
import com.example.engine.office.WorkbookModel
import com.example.engine.office.ZipArchiveEngine
import com.example.engine.pdf.AndroidPdfEngine
import com.example.engine.pdf.PdfAnnotation
import com.example.engine.pdf.PdfEditSessionState
import com.example.engine.pdf.PdfErrorKind
import com.example.engine.pdf.PdfMarkupEngine
import com.example.engine.pdf.PdfMarkupTool
import com.example.engine.pdf.PdfOpenResult
import com.example.engine.pdf.PdfToolsEngine
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "MindSparqViewModel"
private const val EXTERNAL_SYSTEM_PROMPT =
    "You are MindSparQ Office AI — an expert document, PDF, academic (APA 7), spreadsheet formula, presentation, and bilingual (English & Nepali Devanagari नेपाली) assistant. Be concise, accurate, and cleanly structured."

sealed interface PdfReaderState {
    data object Idle : PdfReaderState
    data class Loading(val document: DocumentItem) : PdfReaderState
    data class Ready(
        val document: DocumentItem,
        val pageCount: Int,
        val aspectRatio: Float,
        val currentPage: Int,
        val zoomScale: Float,
        val readerTheme: ReaderThemeMode,
        val bookmarks: List<DocumentBookmark> = emptyList()
    ) : PdfReaderState
    data class Error(
        val document: DocumentItem,
        val kind: PdfErrorKind,
        val detail: String
    ) : PdfReaderState
}

sealed interface InspectorState {
    data object Idle : InspectorState
    data class Loading(val document: DocumentItem) : InspectorState
    data class TextReady(
        val document: DocumentItem,
        val routing: DocumentRoutingResult,
        val textContent: String
    ) : InspectorState
    data class SpreadsheetReady(
        val document: DocumentItem,
        val routing: DocumentRoutingResult,
        val workbook: WorkbookModel
    ) : InspectorState
    data class SlidesReady(
        val document: DocumentItem,
        val routing: DocumentRoutingResult,
        val slides: List<SlideItemModel>
    ) : InspectorState
    data class ImageReady(
        val document: DocumentItem,
        val routing: DocumentRoutingResult,
        val bitmap: Bitmap
    ) : InspectorState
    data class MediaReady(
        val document: DocumentItem,
        val routing: DocumentRoutingResult
    ) : InspectorState
    data class ArchiveReady(
        val document: DocumentItem,
        val routing: DocumentRoutingResult,
        val entries: List<ArchiveEntryInfo>
    ) : InspectorState
    data class OfficeMetadata(
        val document: DocumentItem,
        val routing: DocumentRoutingResult,
        val hasReadAccess: Boolean
    ) : InspectorState
    data class Error(
        val document: DocumentItem,
        val message: String
    ) : InspectorState
}

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val badge: String? = null,
    val isHighThinking: Boolean = false
)

sealed interface AiGenerationState {
    data object Idle : AiGenerationState
    data class Loading(val statusLabel: String) : AiGenerationState
    data class Streaming(val partialText: String, val isHighThinking: Boolean) : AiGenerationState
    data class Error(val message: String) : AiGenerationState
}

data class PendingConsentRequest(
    val summary: String,
    val onConfirm: () -> Unit
)

data class AiOfficeState(
    val messages: List<AiChatMessage> = emptyList(),
    val generationState: AiGenerationState = AiGenerationState.Idle,
    val useHighThinking: Boolean = false,
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val attachedDocName: String? = null,
    val attachedDocContext: String? = null
)

data class PageAiSheetState(
    val isOpen: Boolean = false,
    val pageIndex: Int = 0,
    val prompt: String = "",
    val generationState: AiGenerationState = AiGenerationState.Idle,
    val lastResult: String = "",
    val useHighThinking: Boolean = false
)

class MindSparqViewModel(application: Application) : AndroidViewModel(application) {

    private val db = MindSparqDatabase.getInstance(application)
    val repository = DocumentRepository(db)
    val safManager = SafDocumentManager(application)
    val pdfGenerator = LocalPdfGenerator(safManager)
    val documentRouter = UniversalDocumentRouter()
    val pdfEngine = AndroidPdfEngine(application)
    private val pdfMarkupEngine = PdfMarkupEngine(pdfEngine, safManager)
    private val pdfToolsEngine = PdfToolsEngine(application, safManager)
    private val aiEngine = MindSparqAiEngine()
    val aiProviderRegistry = AiProviderRegistry(application)
    val googleAuthManager = GoogleAuthManager()
    private val voiceRecorder = VoiceRecorderController(application)

    val userProfile: StateFlow<UserProfileState> = googleAuthManager.profile
    val aiProviderHub: StateFlow<AiProviderHubState> = aiProviderRegistry.state

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow(DocumentCategory.ALL)
    val selectedCategory: StateFlow<DocumentCategory> = _selectedCategory.asStateFlow()

    private val _sortOption = MutableStateFlow(SortOption.RECENT)
    val sortOption: StateFlow<SortOption> = _sortOption.asStateFlow()

    private val _isGridView = MutableStateFlow(false)
    val isGridView: StateFlow<Boolean> = _isGridView.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _pendingConsent = MutableStateFlow<PendingConsentRequest?>(null)
    val pendingConsent: StateFlow<PendingConsentRequest?> = _pendingConsent.asStateFlow()

    val allDocuments: StateFlow<List<DocumentItem>> = repository.allDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<AppPreferences> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppPreferences())

    val aiHistory: StateFlow<List<AiInteraction>> = repository.aiHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredDocuments: StateFlow<List<DocumentItem>> = combine(
        allDocuments,
        searchQuery,
        selectedCategory,
        sortOption
    ) { docs, query, category, sort ->
        val q = query.trim().lowercase()
        val filtered = docs.filter { doc ->
            val matchesCategory = category == DocumentCategory.ALL || doc.format.category == category
            val matchesQuery = q.isEmpty() ||
                doc.displayName.lowercase().contains(q) ||
                doc.format.badge.lowercase().contains(q) ||
                doc.folderLabel.lowercase().contains(q)
            matchesCategory && matchesQuery
        }
        when (sort) {
            SortOption.RECENT -> filtered.sortedByDescending { maxOf(it.lastOpenedAt, it.lastModified) }
            SortOption.NAME_ASC -> filtered.sortedBy { it.displayName.lowercase() }
            SortOption.MODIFIED_DESC -> filtered.sortedByDescending { it.lastModified }
            SortOption.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            SortOption.TYPE -> filtered.sortedBy { it.format.badge }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _pdfReaderState = MutableStateFlow<PdfReaderState>(PdfReaderState.Idle)
    val pdfReaderState: StateFlow<PdfReaderState> = _pdfReaderState.asStateFlow()

    private val _pdfEditState = MutableStateFlow(PdfEditSessionState())
    val pdfEditState: StateFlow<PdfEditSessionState> = _pdfEditState.asStateFlow()

    private val _inspectorState = MutableStateFlow<InspectorState>(InspectorState.Idle)
    val inspectorState: StateFlow<InspectorState> = _inspectorState.asStateFlow()

    private val _aiState = MutableStateFlow(AiOfficeState())
    val aiState: StateFlow<AiOfficeState> = _aiState.asStateFlow()

    private val _pageAiState = MutableStateFlow(PageAiSheetState())
    val pageAiState: StateFlow<PageAiSheetState> = _pageAiState.asStateFlow()

    private val chatHistory = mutableListOf<Content>()
    private var bookmarksJob: Job? = null
    private var progressSaveJob: Job? = null
    private var recordingTimerJob: Job? = null
    private var aiInferenceJob: Job? = null

    init {
        seedStarterDocumentsIfNeeded()
        viewModelScope.launch {
            // Everyday Auto-Update for AI model catalogs (runs automatically when >24h stale)
            aiProviderRegistry.syncAllCatalogsIfDue(force = false)
        }
        viewModelScope.launch {
            preferences.collect { prefs ->
                _aiState.update { state ->
                    if (state.messages.isEmpty()) state.copy(useHighThinking = prefs.highThinkingDefault)
                    else state
                }
            }
        }
    }

    private fun seedStarterDocumentsIfNeeded() {
        viewModelScope.launch {
            if (repository.documentCount() == 0) {
                val seeded = pdfGenerator.seedStarterWorkspaceIfEmpty()
                seeded.forEach { repository.upsertDocument(it) }
            }
        }
    }

    // --- Google Sign-In Profile Actions ---

    fun signInWithGoogle(context: Context) {
        googleAuthManager.signInWithGoogle(
            context = context,
            scope = viewModelScope,
            onSuccess = { profile -> showMessage("Signed in as ${profile.displayName}") },
            onError = { err -> showMessage(err) }
        )
    }

    fun signOutGoogle(context: Context) {
        googleAuthManager.signOut(
            context = context,
            scope = viewModelScope,
            onComplete = { showMessage("Signed out. Local-first documents remain safely on device.") }
        )
    }

    // --- AI Provider Vault & Live Daily Update Actions ---

    fun selectAiProvider(provider: AiProviderType) {
        aiProviderRegistry.selectProvider(provider)
        showMessage("Switched AI provider to ${provider.label}")
    }

    fun selectAiModel(provider: AiProviderType, modelId: String) {
        aiProviderRegistry.selectModel(provider, modelId)
        showMessage("Active AI model: $modelId")
    }

    fun setOpenRouterFreeOnly(freeOnly: Boolean) {
        aiProviderRegistry.setOpenRouterFreeOnly(freeOnly)
    }

    fun setAutoDailyModelUpdate(enabled: Boolean) {
        aiProviderRegistry.setAutoDailyUpdate(enabled)
    }

    fun validateAndSaveGeminiApiKey(rawKey: String) {
        viewModelScope.launch {
            aiProviderRegistry.validateAndSaveGeminiKey(rawKey)
                .onSuccess { count -> showMessage("Gemini API key verified · $count latest models ready!") }
                .onFailure { err -> showMessage(err.localizedMessage ?: "Gemini API key validation failed.") }
        }
    }

    fun validateAndSaveOpenRouterApiKey(rawKey: String) {
        viewModelScope.launch {
            aiProviderRegistry.validateAndSaveOpenRouterKey(rawKey)
                .onSuccess { freeCount -> showMessage("OpenRouter verified · $freeCount free open-source models ready!") }
                .onFailure { err -> showMessage(err.localizedMessage ?: "OpenRouter API key validation failed.") }
        }
    }

    fun clearGeminiApiKey() {
        aiProviderRegistry.clearGeminiKey()
        showMessage("Removed custom Gemini API key.")
    }

    fun clearOpenRouterApiKey() {
        aiProviderRegistry.clearOpenRouterKey()
        showMessage("Removed OpenRouter API key.")
    }

    fun refreshAllAiCatalogsNow() {
        viewModelScope.launch {
            aiProviderRegistry.syncAllCatalogsIfDue(force = true)
                .onSuccess { msg -> showMessage(msg) }
                .onFailure { err -> showMessage(err.localizedMessage ?: "Model catalog refresh failed.") }
        }
    }

    // --- Library Filter & UI Helpers ---

    fun updateSearchQuery(query: String) { _searchQuery.value = query }
    fun selectCategory(category: DocumentCategory) { _selectedCategory.value = category }
    fun selectSortOption(option: SortOption) { _sortOption.value = option }
    fun toggleGridView() { _isGridView.value = !_isGridView.value }
    fun clearSnackbar() { _snackbarMessage.value = null }
    fun showMessage(msg: String) { _snackbarMessage.value = msg }
    fun dismissConsent() { _pendingConsent.value = null }

    fun confirmConsent() {
        val req = _pendingConsent.value
        _pendingConsent.value = null
        req?.onConfirm?.invoke()
    }

    // --- SAF Document & Folder Operations ---

    fun importAndOpenUri(uri: Uri, onRouteReady: (RouteDestination) -> Unit) {
        viewModelScope.launch {
            safManager.takePersistablePermission(uri)
            val existing = repository.getDocumentByUri(uri.toString())
            val inspected = safManager.inspectUri(uri)
            if (inspected == null) {
                showMessage("Unable to read selected document.")
                return@launch
            }
            val merged = if (existing != null) {
                inspected.copy(id = existing.id, isFavorite = existing.isFavorite, pageCount = existing.pageCount)
            } else {
                inspected
            }
            repository.upsertDocument(merged)
            openDocument(merged, onRouteReady)
        }
    }

    fun importFolder(treeUri: Uri) {
        viewModelScope.launch {
            val docs = safManager.listFolderDocuments(treeUri)
            if (docs.isEmpty()) {
                showMessage("No readable documents found in selected folder.")
                return@launch
            }
            docs.forEach { doc ->
                if (repository.getDocumentByUri(doc.uriString) == null) repository.upsertDocument(doc)
            }
            showMessage("Imported ${docs.size} document(s) into local library.")
        }
    }

    fun createNewTextPdf(fileName: String, title: String, body: String, onCreated: (DocumentItem) -> Unit) {
        viewModelScope.launch {
            pdfGenerator.createTextPdf(fileName = fileName, title = title, bodyText = body)
                .onSuccess { doc ->
                    repository.upsertDocument(doc)
                    showMessage("Created ${doc.displayName}")
                    onCreated(doc)
                }
                .onFailure { err -> showMessage(err.localizedMessage ?: "Failed to create PDF.") }
        }
    }

    fun convertImageToPdf(document: DocumentItem, bitmap: Bitmap, onCreated: (DocumentItem) -> Unit) {
        viewModelScope.launch {
            val baseName = document.displayName.substringBeforeLast('.')
            pdfGenerator.createImagePdf("${baseName}_export.pdf", bitmap)
                .onSuccess { pdfDoc ->
                    repository.upsertDocument(pdfDoc)
                    showMessage("Exported ${pdfDoc.displayName}")
                    onCreated(pdfDoc)
                }
                .onFailure { err -> showMessage(err.localizedMessage ?: "Failed to convert image to PDF.") }
        }
    }

    fun splitPdfDocument(doc: DocumentItem, fromPage: Int, toPage: Int, onCreated: (DocumentItem) -> Unit = {}) {
        viewModelScope.launch {
            pdfToolsEngine.splitPdfRange(doc, fromPage, toPage)
                .onSuccess { splitDoc ->
                    repository.upsertDocument(splitDoc)
                    showMessage("Extracted pages $fromPage–$toPage into ${splitDoc.displayName}")
                    onCreated(splitDoc)
                }
                .onFailure { err -> showMessage(err.localizedMessage ?: "PDF split failed.") }
        }
    }

    fun mergePdfDocuments(docs: List<DocumentItem>, title: String, onCreated: (DocumentItem) -> Unit = {}) {
        viewModelScope.launch {
            pdfToolsEngine.mergePdfs(docs, title)
                .onSuccess { merged ->
                    repository.upsertDocument(merged)
                    showMessage("Merged ${docs.size} PDFs into ${merged.displayName}")
                    onCreated(merged)
                }
                .onFailure { err -> showMessage(err.localizedMessage ?: "PDF merge failed.") }
        }
    }

    fun toggleFavorite(doc: DocumentItem) {
        viewModelScope.launch { repository.toggleFavorite(doc.id, doc.isFavorite) }
    }

    fun renameDocument(doc: DocumentItem, newName: String) {
        viewModelScope.launch {
            safManager.renameDocument(doc, newName)
                .onSuccess { (updatedName, updatedUri) ->
                    repository.updateNameAndUri(doc.id, updatedName, updatedUri)
                    showMessage("Renamed to $updatedName")
                }
                .onFailure { err -> showMessage(err.localizedMessage ?: "Rename not supported for this storage provider.") }
        }
    }

    fun removeDocument(doc: DocumentItem, deleteLocalFile: Boolean = false) {
        viewModelScope.launch {
            if (deleteLocalFile && doc.isAppLocal) safManager.deleteLocalFileIfOwned(doc)
            repository.removeDocument(doc.id)
            showMessage("Removed ${doc.displayName} from library")
        }
    }

    // --- Universal Document Router ---

    fun openDocument(doc: DocumentItem, onNavigate: (RouteDestination) -> Unit) {
        viewModelScope.launch {
            repository.markOpened(doc.id)
            val source = DocumentSource(
                id = doc.id,
                uriString = doc.uriString,
                displayName = doc.displayName,
                mimeType = doc.mimeType,
                format = doc.format,
                signatureVerified = doc.signatureDetail.startsWith("Verified"),
                signatureDetail = doc.signatureDetail,
                sizeBytes = doc.sizeBytes
            )
            val routing = documentRouter.route(source)
            when (routing.destination) {
                RouteDestination.NATIVE_PDF_READER -> {
                    openPdfDocument(doc)
                    onNavigate(RouteDestination.NATIVE_PDF_READER)
                }
                RouteDestination.NATIVE_TEXT_READER -> {
                    openEditableDocument(doc, routing)
                    onNavigate(RouteDestination.NATIVE_TEXT_READER)
                }
                RouteDestination.UNIVERSAL_SPREADSHEET_EDITOR -> {
                    openSpreadsheetDocument(doc, routing)
                    onNavigate(RouteDestination.UNIVERSAL_SPREADSHEET_EDITOR)
                }
                RouteDestination.UNIVERSAL_SLIDES_EDITOR -> {
                    openSlidesDocument(doc, routing)
                    onNavigate(RouteDestination.UNIVERSAL_SLIDES_EDITOR)
                }
                RouteDestination.NATIVE_IMAGE_VIEWER -> {
                    openImageDocument(doc, routing)
                    onNavigate(RouteDestination.NATIVE_IMAGE_VIEWER)
                }
                RouteDestination.UNIVERSAL_MEDIA_PLAYER -> {
                    _inspectorState.value = InspectorState.MediaReady(doc, routing)
                    onNavigate(RouteDestination.UNIVERSAL_MEDIA_PLAYER)
                }
                RouteDestination.UNIVERSAL_ARCHIVE_BROWSER -> {
                    openArchiveDocument(doc, routing)
                    onNavigate(RouteDestination.UNIVERSAL_ARCHIVE_BROWSER)
                }
                RouteDestination.OFFICE_INSPECTOR_EXTERNAL -> {
                    openOfficeInspector(doc, routing)
                    onNavigate(RouteDestination.OFFICE_INSPECTOR_EXTERNAL)
                }
            }
        }
    }

    // --- Real PDF Reader & Direct Markup Editor ---

    private fun openPdfDocument(doc: DocumentItem) {
        _pdfReaderState.value = PdfReaderState.Loading(doc)
        _pdfEditState.value = PdfEditSessionState()
        _pageAiState.value = PageAiSheetState()
        bookmarksJob?.cancel()

        viewModelScope.launch {
            val savedProgress = repository.getReadingProgress(doc.id)
            when (val result = pdfEngine.open(doc.uriString)) {
                is PdfOpenResult.Success -> {
                    repository.updatePageCount(doc.id, result.pageCount)
                    val restoredPage = (savedProgress?.currentPage ?: 0)
                        .coerceIn(0, (result.pageCount - 1).coerceAtLeast(0))
                    val restoredZoom = (savedProgress?.zoomScale ?: 1f).coerceIn(1f, 3.5f)
                    val defaultReaderTheme = preferences.value.readerThemeMode

                    _pdfReaderState.value = PdfReaderState.Ready(
                        document = doc.copy(pageCount = result.pageCount),
                        pageCount = result.pageCount,
                        aspectRatio = result.pageAspectRatio,
                        currentPage = restoredPage,
                        zoomScale = restoredZoom,
                        readerTheme = defaultReaderTheme
                    )

                    bookmarksJob = viewModelScope.launch {
                        repository.observeBookmarks(doc.id).collect { bookmarks ->
                            _pdfReaderState.update { state ->
                                if (state is PdfReaderState.Ready) state.copy(bookmarks = bookmarks)
                                else state
                            }
                        }
                    }
                }
                is PdfOpenResult.Error -> {
                    _pdfReaderState.value = PdfReaderState.Error(doc, result.kind, result.detail)
                }
            }
        }
    }

    suspend fun renderPdfPage(pageIndex: Int, widthPx: Int, isThumbnail: Boolean = false): Bitmap? =
        pdfEngine.renderPage(pageIndex, widthPx, isThumbnail)

    fun onPdfPageChanged(pageIndex: Int) {
        val current = _pdfReaderState.value as? PdfReaderState.Ready ?: return
        val clamped = pageIndex.coerceIn(0, (current.pageCount - 1).coerceAtLeast(0))
        if (clamped == current.currentPage) return
        _pdfReaderState.value = current.copy(currentPage = clamped)
        scheduleReadingProgressSave(current.document.id, clamped, current.pageCount, current.zoomScale)
    }

    fun updatePdfZoom(newZoom: Float) {
        val current = _pdfReaderState.value as? PdfReaderState.Ready ?: return
        val clamped = newZoom.coerceIn(1f, 3.5f)
        _pdfReaderState.value = current.copy(zoomScale = clamped)
        scheduleReadingProgressSave(current.document.id, current.currentPage, current.pageCount, clamped)
    }

    fun setPdfReaderTheme(theme: ReaderThemeMode) {
        _pdfReaderState.update { state ->
            if (state is PdfReaderState.Ready) state.copy(readerTheme = theme) else state
        }
    }

    fun addPdfBookmark(title: String) {
        val current = _pdfReaderState.value as? PdfReaderState.Ready ?: return
        viewModelScope.launch {
            val label = title.trim().ifBlank { "Page ${current.currentPage + 1}" }
            repository.addBookmark(current.document.id, current.currentPage, label)
            showMessage("Bookmarked page ${current.currentPage + 1}")
        }
    }

    fun deletePdfBookmark(bookmarkId: Long) {
        viewModelScope.launch { repository.deleteBookmark(bookmarkId) }
    }

    fun setPdfEditMode(enabled: Boolean) {
        _pdfEditState.update { it.copy(isEditMode = enabled) }
    }

    fun selectPdfMarkupTool(tool: PdfMarkupTool) {
        _pdfEditState.update { it.copy(activeTool = tool) }
    }

    fun selectPdfMarkupColor(colorArgb: Int) {
        _pdfEditState.update { it.copy(activeColorArgb = colorArgb) }
    }

    fun addPdfAnnotation(pageIndex: Int, annotation: PdfAnnotation) {
        _pdfEditState.update { it.addAnnotation(pageIndex, annotation) }
    }

    fun eraseLastAnnotationOnPage(pageIndex: Int) {
        _pdfEditState.update { it.eraseLastOnPage(pageIndex) }
    }

    fun rotatePdfPage90(pageIndex: Int) {
        _pdfEditState.update { it.rotatePage90(pageIndex) }
        showMessage("Rotated page ${pageIndex + 1} by 90°")
    }

    fun toggleInsertBlankPageAfter(pageIndex: Int) {
        _pdfEditState.update { it.toggleInsertBlankAfter(pageIndex) }
    }

    fun toggleDeletePdfPage(pageIndex: Int) {
        val totalPages = (_pdfReaderState.value as? PdfReaderState.Ready)?.pageCount ?: 1
        _pdfEditState.update { it.toggleDeletePage(pageIndex, totalPages) }
    }

    fun undoPdfEdit() { _pdfEditState.update { it.undo() } }
    fun redoPdfEdit() { _pdfEditState.update { it.redo() } }

    fun exportAnnotatedPdf(onSaved: (DocumentItem) -> Unit = {}) {
        val current = _pdfReaderState.value as? PdfReaderState.Ready ?: return
        val snapshot = _pdfEditState.value.current
        viewModelScope.launch {
            _pdfEditState.update { it.copy(isExporting = true) }
            pdfMarkupEngine.exportAnnotatedPdf(current.document, current.pageCount, snapshot)
                .onSuccess { savedDoc ->
                    repository.upsertDocument(savedDoc)
                    _pdfEditState.update { it.copy(isExporting = false, isEditMode = false) }
                    showMessage("Saved ${savedDoc.displayName} (original preserved)")
                    onSaved(savedDoc)
                }
                .onFailure { err ->
                    _pdfEditState.update { it.copy(isExporting = false) }
                    showMessage(err.localizedMessage ?: "Failed to export annotated PDF.")
                }
        }
    }

    fun closePdfReader() {
        bookmarksJob?.cancel()
        val current = _pdfReaderState.value as? PdfReaderState.Ready
        if (current != null) {
            viewModelScope.launch {
                repository.saveReadingProgress(
                    current.document.id,
                    current.currentPage,
                    current.pageCount,
                    current.zoomScale
                )
            }
        }
        viewModelScope.launch { pdfEngine.close() }
        _pdfEditState.value = PdfEditSessionState()
        _pdfReaderState.value = PdfReaderState.Idle
    }

    private fun scheduleReadingProgressSave(docId: String, page: Int, totalPages: Int, zoom: Float) {
        progressSaveJob?.cancel()
        progressSaveJob = viewModelScope.launch {
            delay(350L)
            repository.saveReadingProgress(docId, page, totalPages, zoom)
        }
    }

    // --- Universal Office, Spreadsheet, Slides, Archive & Media Openers / Savers ---

    private fun openEditableDocument(doc: DocumentItem, routing: DocumentRoutingResult) {
        _inspectorState.value = InspectorState.Loading(doc)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    when (doc.format) {
                        DocumentFormat.DOCX -> safManager.openReadableStream(doc.uriString)?.use {
                            DocxOdtRtfEngine.extractDocxText(it)
                        } ?: throw IllegalStateException("Cannot open DOCX stream.")

                        DocumentFormat.ODT -> safManager.openReadableStream(doc.uriString)?.use {
                            DocxOdtRtfEngine.extractOdtText(it)
                        } ?: throw IllegalStateException("Cannot open ODT stream.")

                        DocumentFormat.RTF -> {
                            val raw = safManager.readTextContent(doc.uriString).getOrThrow()
                            DocxOdtRtfEngine.extractRtfPlainText(raw)
                        }

                        else -> safManager.readTextContent(doc.uriString).getOrThrow()
                    }
                }
            }
            result
                .onSuccess { text -> _inspectorState.value = InspectorState.TextReady(doc, routing, text) }
                .onFailure { err ->
                    _inspectorState.value = InspectorState.Error(doc, err.localizedMessage ?: "Unable to read document.")
                }
        }
    }

    fun saveEditedDocumentCopy(doc: DocumentItem, updatedText: String, saveAsDocx: Boolean) {
        viewModelScope.launch {
            val base = doc.displayName.substringBeforeLast('.')
            val suffix = System.currentTimeMillis() % 10000
            val (fileName, bytes) = if (saveAsDocx) {
                "${base}_edited_$suffix.docx" to DocxOdtRtfEngine.buildDocxBytes(base, updatedText)
            } else {
                val ext = doc.displayName.substringAfterLast('.', "txt").ifBlank { "txt" }
                "${base}_edited_$suffix.$ext" to updatedText.toByteArray(Charsets.UTF_8)
            }
            safManager.saveLocalBytes(fileName, bytes, folderLabel = "MindSparQ Edits")
                .onSuccess { saved ->
                    repository.upsertDocument(saved)
                    showMessage("Saved ${saved.displayName} (original preserved)")
                }
                .onFailure { err -> showMessage(err.localizedMessage ?: "Failed to save edited copy.") }
        }
    }

    private fun openSpreadsheetDocument(doc: DocumentItem, routing: DocumentRoutingResult) {
        _inspectorState.value = InspectorState.Loading(doc)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    when (doc.format) {
                        DocumentFormat.XLSX, DocumentFormat.XLSM -> safManager.openReadableStream(doc.uriString)?.use {
                            SpreadsheetFormulaEngine.parseXlsx(it)
                        } ?: throw IllegalStateException("Cannot read XLSX stream.")

                        DocumentFormat.ODS -> safManager.openReadableStream(doc.uriString)?.use {
                            SpreadsheetFormulaEngine.parseOds(it)
                        } ?: throw IllegalStateException("Cannot read ODS stream.")

                        DocumentFormat.TSV -> {
                            val raw = safManager.readTextContent(doc.uriString).getOrThrow()
                            SpreadsheetFormulaEngine.parseCsv(raw, forcedDelimiter = '\t')
                        }

                        else -> {
                            val raw = safManager.readTextContent(doc.uriString).getOrThrow()
                            SpreadsheetFormulaEngine.parseCsv(raw)
                        }
                    }
                }
            }
            result
                .onSuccess { wb -> _inspectorState.value = InspectorState.SpreadsheetReady(doc, routing, wb) }
                .onFailure { err ->
                    _inspectorState.value = InspectorState.Error(doc, err.localizedMessage ?: "Unable to parse spreadsheet.")
                }
        }
    }

    fun saveSpreadsheetCopyCsv(doc: DocumentItem, workbook: WorkbookModel) {
        viewModelScope.launch {
            val sheet = workbook.sheets.firstOrNull() ?: return@launch
            val csvText = SpreadsheetFormulaEngine.serializeCsv(sheet, workbook.delimiter)
            val base = doc.displayName.substringBeforeLast('.')
            val name = "${base}_edited_${System.currentTimeMillis() % 10000}.csv"
            safManager.saveLocalBytes(name, csvText.toByteArray(Charsets.UTF_8), "MindSparQ Sheets")
                .onSuccess { saved ->
                    repository.upsertDocument(saved)
                    showMessage("Saved ${saved.displayName} (original preserved)")
                }
                .onFailure { err -> showMessage(err.localizedMessage ?: "Failed to save CSV.") }
        }
    }

    fun saveSpreadsheetCopyXlsx(doc: DocumentItem, workbook: WorkbookModel) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { SpreadsheetFormulaEngine.buildXlsxBytes(workbook) }
            val base = doc.displayName.substringBeforeLast('.')
            val name = "${base}_edited_${System.currentTimeMillis() % 10000}.xlsx"
            safManager.saveLocalBytes(name, bytes, "MindSparQ Sheets")
                .onSuccess { saved ->
                    repository.upsertDocument(saved)
                    showMessage("Saved ${saved.displayName} (original preserved)")
                }
                .onFailure { err -> showMessage(err.localizedMessage ?: "Failed to save XLSX.") }
        }
    }

    private fun openSlidesDocument(doc: DocumentItem, routing: DocumentRoutingResult) {
        _inspectorState.value = InspectorState.Loading(doc)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    when (doc.format) {
                        DocumentFormat.ODP -> safManager.openReadableStream(doc.uriString)?.use {
                            PresentationDeckEngine.parseOdp(it)
                        } ?: throw IllegalStateException("Cannot read ODP deck.")

                        else -> safManager.openReadableStream(doc.uriString)?.use {
                            PresentationDeckEngine.parsePptx(it)
                        } ?: throw IllegalStateException("Cannot read PPTX deck.")
                    }
                }
            }
            result
                .onSuccess { slides -> _inspectorState.value = InspectorState.SlidesReady(doc, routing, slides) }
                .onFailure { err ->
                    _inspectorState.value = InspectorState.Error(doc, err.localizedMessage ?: "Unable to parse slides.")
                }
        }
    }

    fun exportSlidesDeckToPdf(doc: DocumentItem, slides: List<SlideItemModel>, onCreated: (DocumentItem) -> Unit) {
        viewModelScope.launch {
            val base = doc.displayName.substringBeforeLast('.')
            PresentationDeckEngine.exportDeckToPdf(safManager, base, slides)
                .onSuccess { pdf ->
                    repository.upsertDocument(pdf)
                    showMessage("Exported slides deck to ${pdf.displayName}")
                    onCreated(pdf)
                }
                .onFailure { err -> showMessage(err.localizedMessage ?: "Failed to export slides PDF.") }
        }
    }

    private fun openArchiveDocument(doc: DocumentItem, routing: DocumentRoutingResult) {
        _inspectorState.value = InspectorState.Loading(doc)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    safManager.openReadableStream(doc.uriString)?.use {
                        ZipArchiveEngine.listEntries(it, doc.format)
                    } ?: throw IllegalStateException("Cannot read archive stream.")
                }
            }
            result
                .onSuccess { entries -> _inspectorState.value = InspectorState.ArchiveReady(doc, routing, entries) }
                .onFailure { err ->
                    _inspectorState.value = InspectorState.Error(doc, err.localizedMessage ?: "Unable to inspect archive.")
                }
        }
    }

    fun extractArchiveToWorkspace(doc: DocumentItem) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val folderName = doc.displayName.substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
                    val dest = File(safManager.localDocumentsDir, "extracted_$folderName")
                    val files = safManager.openReadableStream(doc.uriString)?.use {
                        ZipArchiveEngine.extractSafely(it, dest)
                    } ?: throw IllegalStateException("Cannot read archive.")
                    files.mapNotNull { file ->
                        safManager.inspectUri(Uri.fromFile(file), folderLabel = folderName, isAppLocal = true)
                    }
                }
            }
            result
                .onSuccess { extractedDocs ->
                    extractedDocs.forEach { repository.upsertDocument(it) }
                    showMessage("Safely extracted ${extractedDocs.size} file(s) into local library.")
                }
                .onFailure { err -> showMessage(err.localizedMessage ?: "Archive extraction failed.") }
        }
    }

    private fun openImageDocument(doc: DocumentItem, routing: DocumentRoutingResult) {
        _inspectorState.value = InspectorState.Loading(doc)
        viewModelScope.launch {
            safManager.loadBitmapBounded(doc.uriString)
                .onSuccess { bitmap -> _inspectorState.value = InspectorState.ImageReady(doc, routing, bitmap) }
                .onFailure { err ->
                    _inspectorState.value = InspectorState.Error(doc, err.localizedMessage ?: "Unable to decode image.")
                }
        }
    }

    private fun openOfficeInspector(doc: DocumentItem, routing: DocumentRoutingResult) {
        val readable = safManager.hasReadAccess(doc.uriString)
        _inspectorState.value = InspectorState.OfficeMetadata(doc, routing, readable)
    }

    // --- PDF Page AI Vision / OCR Sheet ---

    fun openPageAiSheet(pageIndex: Int) {
        _pageAiState.update {
            it.copy(
                isOpen = true,
                pageIndex = pageIndex,
                generationState = AiGenerationState.Idle,
                useHighThinking = preferences.value.highThinkingDefault
            )
        }
    }

    fun closePageAiSheet() { _pageAiState.update { it.copy(isOpen = false) } }
    fun togglePageAiHighThinking() { _pageAiState.update { it.copy(useHighThinking = !it.useHighThinking) } }

    fun analyzeActivePdfPage(promptText: String) {
        val reader = _pdfReaderState.value as? PdfReaderState.Ready ?: return
        val pageIndex = _pageAiState.value.pageIndex
        val highThinking = _pageAiState.value.useHighThinking
        val hub = aiProviderHub.value

        guardAiPrivacy("Send Page ${pageIndex + 1} of '${reader.document.displayName}' for Vision OCR / AI analysis") {
            aiInferenceJob?.cancel()
            aiInferenceJob = viewModelScope.launch {
                _pageAiState.update {
                    it.copy(
                        prompt = promptText,
                        generationState = AiGenerationState.Loading(
                            if (highThinking) "Deep thinking on Page ${pageIndex + 1}…"
                            else "Analyzing & OCR Page ${pageIndex + 1}…"
                        )
                    )
                }
                try {
                    val bitmap = pdfEngine.renderPage(pageIndex, 1080, isThumbnail = false)
                        ?: throw IllegalStateException("Could not render page bitmap for AI vision.")
                    val buffer = StringBuilder()
                    val stream = if (hub.activeProvider == AiProviderType.GEMINI_API && hub.hasGeminiKey) {
                        aiProviderRegistry.streamExternalVisionPrompt(
                            AiProviderType.GEMINI_API, hub.activeModelId, bitmap, promptText, EXTERNAL_SYSTEM_PROMPT
                        )
                    } else {
                        aiEngine.streamPdfPageAnalysis(bitmap, promptText, highThinking)
                    }

                    stream.collect { delta ->
                        buffer.append(delta)
                        _pageAiState.update {
                            it.copy(
                                generationState = AiGenerationState.Streaming(buffer.toString(), highThinking),
                                lastResult = buffer.toString()
                            )
                        }
                    }
                    val finalText = buffer.toString().trim()
                    if (finalText.isBlank()) {
                        _pageAiState.update { it.copy(generationState = AiGenerationState.Error("Model returned an empty response.")) }
                    } else {
                        _pageAiState.update { it.copy(generationState = AiGenerationState.Idle, lastResult = finalText) }
                        repository.recordAiInteraction(
                            AiInteraction(
                                documentId = reader.document.id,
                                documentName = "${reader.document.displayName} (p.${pageIndex + 1})",
                                mode = "PDF Vision / OCR",
                                prompt = promptText,
                                response = finalText,
                                usedHighThinking = highThinking
                            )
                        )
                    }
                } catch (e: TimeoutCancellationException) {
                    _pageAiState.update { it.copy(generationState = AiGenerationState.Error("Analysis timed out. Please try again.")) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "PDF page AI analysis failed", e)
                    _pageAiState.update {
                        it.copy(generationState = AiGenerationState.Error(e.localizedMessage ?: "AI analysis failed."))
                    }
                }
            }
        }
    }

    // --- AI Office Chat (Built-in Firebase AI Logic + Custom Gemini Key + OpenRouter Free OSS) ---

    fun toggleAiHighThinking() { _aiState.update { it.copy(useHighThinking = !it.useHighThinking) } }

    fun attachDocumentTextToAi(docName: String, contentText: String) {
        _aiState.update {
            it.copy(attachedDocName = docName, attachedDocContext = contentText.take(12_000))
        }
    }

    fun clearAttachedDocumentFromAi() {
        _aiState.update { it.copy(attachedDocName = null, attachedDocContext = null) }
    }

    fun sendAiPrompt(userPrompt: String, modeLabel: String = "Assistant") {
        val trimmed = userPrompt.trim()
        if (trimmed.isEmpty()) return
        val stateSnapshot = _aiState.value
        val highThinking = stateSnapshot.useHighThinking
        val docName = stateSnapshot.attachedDocName
        val docContext = stateSnapshot.attachedDocContext
        val hub = aiProviderHub.value

        val consentSummary = buildString {
            append("Send your prompt")
            if (docName != null) append(" along with excerpt from '$docName'")
            append(" via ${hub.activeProvider.label} (${hub.activeModelDisplayName}).")
        }

        guardAiPrivacy(consentSummary) {
            aiInferenceJob?.cancel()
            aiInferenceJob = viewModelScope.launch {
                val fullPrompt = if (!docContext.isNullOrBlank()) {
                    "Document '$docName' content:\n\"\"\"\n$docContext\n\"\"\"\n\nRequest: $trimmed"
                } else trimmed

                val userMsg = AiChatMessage("u_${System.currentTimeMillis()}", true, trimmed, docName)
                _aiState.update {
                    it.copy(
                        messages = it.messages + userMsg,
                        generationState = AiGenerationState.Loading(
                            when (hub.activeProvider) {
                                AiProviderType.FIREBASE_AI_LOGIC ->
                                    if (highThinking) "Deep thinking (Gemini 4 Carbon)…" else "Generating response…"
                                AiProviderType.GEMINI_API -> "Calling ${hub.activeModelDisplayName}…"
                                AiProviderType.OPENROUTER_API -> "Calling OpenRouter (${hub.activeModelDisplayName})…"
                            }
                        )
                    )
                }

                try {
                    val buffer = StringBuilder()
                    val responseStream = when (hub.activeProvider) {
                        AiProviderType.FIREBASE_AI_LOGIC -> aiEngine.streamTextPrompt(
                            prompt = fullPrompt,
                            useHighThinking = highThinking,
                            history = chatHistory.toList()
                        )
                        AiProviderType.GEMINI_API, AiProviderType.OPENROUTER_API -> {
                            val promptWithThinking = if (highThinking) {
                                "Think step-by-step carefully before answering.\n\n$fullPrompt"
                            } else fullPrompt
                            aiProviderRegistry.streamExternalPrompt(
                                provider = hub.activeProvider,
                                modelId = hub.activeModelId,
                                prompt = promptWithThinking,
                                systemInstruction = EXTERNAL_SYSTEM_PROMPT
                            )
                        }
                    }

                    responseStream.collect { delta ->
                        buffer.append(delta)
                        _aiState.update {
                            it.copy(generationState = AiGenerationState.Streaming(buffer.toString(), highThinking))
                        }
                    }

                    val reply = buffer.toString().trim()
                    if (reply.isBlank()) {
                        _aiState.update { it.copy(generationState = AiGenerationState.Error("Model returned an empty response.")) }
                    } else {
                        chatHistory.add(content("user") { text(fullPrompt) })
                        chatHistory.add(content("model") { text(reply) })
                        val badge = when (hub.activeProvider) {
                            AiProviderType.FIREBASE_AI_LOGIC -> if (highThinking) "Deep Thinking" else modeLabel
                            AiProviderType.GEMINI_API -> hub.activeModelDisplayName
                            AiProviderType.OPENROUTER_API -> "OpenRouter · ${hub.activeModelId.substringAfterLast('/')}"
                        }
                        val botMsg = AiChatMessage("a_${System.currentTimeMillis()}", false, reply, badge, highThinking)
                        _aiState.update { it.copy(messages = it.messages + botMsg, generationState = AiGenerationState.Idle) }
                        repository.recordAiInteraction(
                            AiInteraction(
                                documentId = null,
                                documentName = docName,
                                mode = badge,
                                prompt = trimmed,
                                response = reply,
                                usedHighThinking = highThinking
                            )
                        )
                    }
                } catch (e: TimeoutCancellationException) {
                    _aiState.update { it.copy(generationState = AiGenerationState.Error("Request timed out. Please try again.")) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "AI chat failed", e)
                    _aiState.update { it.copy(generationState = AiGenerationState.Error(e.localizedMessage ?: "AI request failed.")) }
                }
            }
        }
    }

    fun startVoiceRecording() {
        voiceRecorder.startRecording()
            .onSuccess {
                _aiState.update { it.copy(isRecording = true, recordingSeconds = 0) }
                recordingTimerJob?.cancel()
                recordingTimerJob = viewModelScope.launch {
                    while (true) {
                        delay(1000L)
                        _aiState.update { it.copy(recordingSeconds = it.recordingSeconds + 1) }
                    }
                }
            }
            .onFailure { err -> showMessage(err.localizedMessage ?: "Could not access microphone.") }
    }

    fun stopVoiceRecordingAndTranscribe() {
        recordingTimerJob?.cancel()
        val duration = _aiState.value.recordingSeconds
        _aiState.update { it.copy(isRecording = false, recordingSeconds = 0) }

        voiceRecorder.stopAndReadBytes()
            .onSuccess { audioBytes -> transcribeAudioBytes(audioBytes, "audio/mp4", "Voice Note (${duration}s)") }
            .onFailure { err -> showMessage(err.localizedMessage ?: "No audio captured.") }
    }

    fun cancelVoiceRecording() {
        recordingTimerJob?.cancel()
        voiceRecorder.stopAndDiscard()
        _aiState.update { it.copy(isRecording = false, recordingSeconds = 0) }
    }

    fun transcribePickedAudioUri(uri: Uri) {
        viewModelScope.launch {
            safManager.readAudioBytes(uri)
                .onSuccess { (bytes, mime) -> transcribeAudioBytes(bytes, mime, "Imported Audio File") }
                .onFailure { err -> showMessage(err.localizedMessage ?: "Unable to read audio file.") }
        }
    }

    private fun transcribeAudioBytes(audioBytes: ByteArray, mimeType: String, label: String) {
        val highThinking = _aiState.value.useHighThinking
        guardAiPrivacy("Transcribe '$label' (${audioBytes.size / 1024} KB) using Gemini AI") {
            aiInferenceJob?.cancel()
            aiInferenceJob = viewModelScope.launch {
                val instruction = """
                    Accurately transcribe this audio recording verbatim.
                    - If the speaker speaks Nepali, transcribe accurately in Nepali Devanagari script (नेपाली).
                    - If English or mixed Nepali-English is spoken, preserve both accurately.
                    - After the verbatim transcript, add a brief "Key Action Points" bullet list.
                """.trimIndent()

                val userMsg = AiChatMessage("u_aud_${System.currentTimeMillis()}", true, "Transcribe & structure: $label", "Audio")
                _aiState.update {
                    it.copy(
                        messages = it.messages + userMsg,
                        generationState = AiGenerationState.Loading("Transcribing audio with Gemini…")
                    )
                }

                try {
                    val buffer = StringBuilder()
                    aiEngine.streamAudioTranscription(audioBytes, mimeType, instruction, highThinking).collect { delta ->
                        buffer.append(delta)
                        _aiState.update { it.copy(generationState = AiGenerationState.Streaming(buffer.toString(), highThinking)) }
                    }
                    val transcript = buffer.toString().trim()
                    if (transcript.isBlank()) {
                        _aiState.update { it.copy(generationState = AiGenerationState.Error("No speech detected in audio.")) }
                    } else {
                        val botMsg = AiChatMessage("a_aud_${System.currentTimeMillis()}", false, transcript, "Transcript", highThinking)
                        _aiState.update { it.copy(messages = it.messages + botMsg, generationState = AiGenerationState.Idle) }
                        repository.recordAiInteraction(
                            AiInteraction(
                                documentId = null,
                                documentName = label,
                                mode = "Audio Transcription",
                                prompt = "Transcribe $label",
                                response = transcript,
                                usedHighThinking = highThinking
                            )
                        )
                    }
                } catch (e: TimeoutCancellationException) {
                    _aiState.update { it.copy(generationState = AiGenerationState.Error("Transcription timed out.")) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _aiState.update { it.copy(generationState = AiGenerationState.Error(e.localizedMessage ?: "Audio transcription failed.")) }
                }
            }
        }
    }

    fun analyzeImageOcr(document: DocumentItem, bitmap: Bitmap, onNavigateToAi: () -> Unit) {
        guardAiPrivacy("Extract text (EN / नेपाली OCR) from '${document.displayName}' using Gemini Vision") {
            onNavigateToAi()
            aiInferenceJob?.cancel()
            aiInferenceJob = viewModelScope.launch {
                val highThinking = _aiState.value.useHighThinking
                val userMsg = AiChatMessage("u_img_${System.currentTimeMillis()}", true, "Extract text (OCR) & summarize image: ${document.displayName}", "Vision OCR")
                _aiState.update {
                    it.copy(
                        messages = it.messages + userMsg,
                        generationState = AiGenerationState.Loading("Extracting text via Vision OCR…")
                    )
                }
                try {
                    val prompt = "Extract all readable text accurately (preserving English and Nepali Devanagari Unicode), then provide a 3-bullet summary."
                    val buffer = StringBuilder()
                    aiEngine.streamPdfPageAnalysis(bitmap, prompt, highThinking).collect { delta ->
                        buffer.append(delta)
                        _aiState.update { it.copy(generationState = AiGenerationState.Streaming(buffer.toString(), highThinking)) }
                    }
                    val result = buffer.toString().trim()
                    if (result.isNotBlank()) {
                        _aiState.update {
                            it.copy(
                                messages = it.messages + AiChatMessage("a_img_${System.currentTimeMillis()}", false, result, "Vision OCR", highThinking),
                                generationState = AiGenerationState.Idle
                            )
                        }
                        repository.recordAiInteraction(
                            AiInteraction(
                                documentId = document.id,
                                documentName = document.displayName,
                                mode = "Vision OCR",
                                prompt = prompt,
                                response = result,
                                usedHighThinking = highThinking
                            )
                        )
                    } else {
                        _aiState.update { it.copy(generationState = AiGenerationState.Error("No text could be extracted.")) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _aiState.update { it.copy(generationState = AiGenerationState.Error(e.localizedMessage ?: "Vision OCR failed.")) }
                }
            }
        }
    }

    fun clearAiConversation() {
        aiInferenceJob?.cancel()
        chatHistory.clear()
        _aiState.update { it.copy(messages = emptyList(), generationState = AiGenerationState.Idle) }
    }

    private fun guardAiPrivacy(summary: String, action: () -> Unit) {
        when (preferences.value.aiPrivacyMode) {
            AiPrivacyMode.LOCAL_ONLY -> showMessage("Local-Only Privacy Mode is active. Switch AI Privacy Mode in Settings.")
            AiPrivacyMode.SEAMLESS_CLOUD -> action()
            AiPrivacyMode.ASK_BEFORE_UPLOAD -> _pendingConsent.value = PendingConsentRequest(summary, action)
        }
    }

    // --- Settings ---

    fun setThemePreference(pref: ThemePreference) { viewModelScope.launch { repository.saveThemePreference(pref) } }
    fun setDefaultReaderTheme(mode: ReaderThemeMode) { viewModelScope.launch { repository.saveReaderThemeMode(mode) } }
    fun setAiPrivacyMode(mode: AiPrivacyMode) { viewModelScope.launch { repository.saveAiPrivacyMode(mode) } }
    fun setHighThinkingDefault(enabled: Boolean) { viewModelScope.launch { repository.saveHighThinkingDefault(enabled) } }

    fun clearPdfRenderCache() {
        pdfEngine.clearCache()
        showMessage("PDF bitmap render cache cleared.")
    }

    fun clearSavedAiHistory() {
        viewModelScope.launch {
            repository.clearAiHistory()
            showMessage("AI interaction history cleared.")
        }
    }

    override fun onCleared() {
        super.onCleared()
        googleAuthManager.dispose()
        voiceRecorder.stopAndDiscard()
        viewModelScope.launch { pdfEngine.close() }
    }
}
