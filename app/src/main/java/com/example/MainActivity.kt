package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.model.DocumentFormat
import com.example.core.model.DocumentItem
import com.example.core.model.RouteDestination
import com.example.core.model.ThemePreference
import com.example.core.security.BiometricLockManager
import com.example.engine.ai.configureAppCheck
import com.example.engine.office.OfficeTemplateKind
import com.example.ui.MindSparqViewModel
import com.example.ui.components.AiConsentDialog
import com.example.ui.components.CreatePdfDialog
import com.example.ui.components.MindSparqBottomNavBar
import com.example.ui.components.MindSparqNavItem
import com.example.ui.components.RenameDocumentDialog
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatShortDate
import com.example.ui.screens.AboutSupportScreen
import com.example.ui.screens.AiOfficeScreen
import com.example.ui.screens.DocumentInspectorScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PdfReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MindSparqTheme

private const val ROUTE_HOME = "home"
private const val ROUTE_FILES = "files"
private const val ROUTE_AI = "ai_office"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_PDF_READER = "pdf_reader"
private const val ROUTE_INSPECTOR = "document_inspector"
private const val ROUTE_ABOUT_SUPPORT = "about_support"

private val TOP_DESTINATIONS = listOf(
    MindSparqNavItem(ROUTE_HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    MindSparqNavItem(ROUTE_FILES, "Files", Icons.Filled.Folder, Icons.Outlined.Folder),
    MindSparqNavItem(ROUTE_AI, "AI Office", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    MindSparqNavItem(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
)

class MainActivity : FragmentActivity() {

    private val incomingExternalUriState = mutableStateOf<Uri?>(null)
    private lateinit var biometricLockManager: BiometricLockManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Mandatory Firebase App Check configuration with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)
        biometricLockManager = BiometricLockManager(this)

        enableEdgeToEdge()

        extractExternalUri(intent)?.let { incomingExternalUriState.value = it }

        setContent {
            val vm: MindSparqViewModel = viewModel()
            val prefs by vm.preferences.collectAsStateWithLifecycle()
            var biometricEnabled by remember { mutableStateOf(biometricLockManager.isLockEnabled()) }
            var isUnlocked by remember { mutableStateOf(!biometricLockManager.isLockEnabled()) }
            var lockError by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(biometricEnabled, isUnlocked) {
                if (biometricEnabled && !isUnlocked) {
                    if (biometricLockManager.canAuthenticate()) {
                        biometricLockManager.promptUnlock(
                            activity = this@MainActivity,
                            onSuccess = {
                                lockError = null
                                isUnlocked = true
                            },
                            onError = { msg -> lockError = msg }
                        )
                    } else {
                        isUnlocked = true
                    }
                }
            }

            val darkTheme = when (prefs.themePreference) {
                ThemePreference.SYSTEM -> isSystemInDarkTheme()
                ThemePreference.LIGHT -> false
                ThemePreference.DARK -> true
            }

            MindSparqTheme(darkTheme = darkTheme) {
                if (biometricEnabled && !isUnlocked) {
                    androidx.compose.material3.Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(Modifier.height(16.dp))
                            Text("MindSparQ Office Locked", style = MaterialTheme.typography.headlineSmall)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = lockError ?: "Authenticate with biometrics or device PIN to access your encrypted workspace.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(20.dp))
                            Button(onClick = {
                                biometricLockManager.promptUnlock(
                                    activity = this@MainActivity,
                                    onSuccess = {
                                        lockError = null
                                        isUnlocked = true
                                    },
                                    onError = { msg -> lockError = msg }
                                )
                            }) {
                                Text("Unlock Now")
                            }
                        }
                    }
                } else {
                    MindSparqOfficeApp(
                        viewModel = vm,
                        initialExternalUri = incomingExternalUriState.value,
                        onConsumeExternalUri = { incomingExternalUriState.value = null },
                        biometricLockEnabled = biometricEnabled,
                        onToggleBiometricLock = { enabled ->
                            if (enabled && !biometricLockManager.canAuthenticate()) {
                                vm.showMessage("Set up a screen lock or biometric on your device first.")
                            } else {
                                biometricLockManager.setLockEnabled(enabled)
                                biometricEnabled = enabled
                                isUnlocked = true
                                vm.showMessage(
                                    if (enabled) "Biometric App Lock enabled." else "Biometric App Lock disabled."
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractExternalUri(intent)?.let { incomingExternalUriState.value = it }
    }

    private fun extractExternalUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MindSparqOfficeApp(
    viewModel: MindSparqViewModel,
    initialExternalUri: Uri?,
    onConsumeExternalUri: () -> Unit,
    biometricLockEnabled: Boolean = false,
    onToggleBiometricLock: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HOME

    val allDocuments by viewModel.allDocuments.collectAsStateWithLifecycle()
    val filteredDocuments by viewModel.filteredDocuments.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val isGridView by viewModel.isGridView.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val aiProviderHub by viewModel.aiProviderHub.collectAsStateWithLifecycle()
    val pdfReaderState by viewModel.pdfReaderState.collectAsStateWithLifecycle()
    val pdfEditState by viewModel.pdfEditState.collectAsStateWithLifecycle()
    val pageAiState by viewModel.pageAiState.collectAsStateWithLifecycle()
    val inspectorState by viewModel.inspectorState.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val aiHistory by viewModel.aiHistory.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val pendingConsent by viewModel.pendingConsent.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    var showCreatePdfDialog by remember { mutableStateOf(false) }
    var showQuickCreateSheet by remember { mutableStateOf(false) }
    var createPdfInitialTitle by remember { mutableStateOf("") }
    var createPdfInitialBody by remember { mutableStateOf("") }
    var overflowDoc by remember { mutableStateOf<DocumentItem?>(null) }
    var renamingDoc by remember { mutableStateOf<DocumentItem?>(null) }
    var splittingPdfDoc by remember { mutableStateOf<DocumentItem?>(null) }
    var mergingBasePdfDoc by remember { mutableStateOf<DocumentItem?>(null) }

    fun navigateTopTab(route: String) {
        if (currentRoute != route) {
            navController.navigate(route) {
                popUpTo(ROUTE_HOME) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    fun navigateToRouteDestination(dest: RouteDestination) {
        when (dest) {
            RouteDestination.NATIVE_PDF_READER -> navController.navigate(ROUTE_PDF_READER)
            RouteDestination.NATIVE_TEXT_READER,
            RouteDestination.UNIVERSAL_SPREADSHEET_EDITOR,
            RouteDestination.UNIVERSAL_SLIDES_EDITOR,
            RouteDestination.NATIVE_IMAGE_VIEWER,
            RouteDestination.UNIVERSAL_MEDIA_PLAYER,
            RouteDestination.UNIVERSAL_ARCHIVE_BROWSER,
            RouteDestination.OFFICE_INSPECTOR_EXTERNAL -> navController.navigate(ROUTE_INSPECTOR)
        }
    }

    // SAF Universal Document Picker
    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importAndOpenUri(uri) { dest -> navigateToRouteDestination(dest) }
        }
    }

    // SAF Folder Picker
    val openFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.importFolder(treeUri)
        }
    }

    // SAF Audio File Picker for Gemini Audio Transcription
    val openAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.transcribePickedAudioUri(uri)
        }
    }

    // Handle external ACTION_VIEW / ACTION_SEND universal file intents
    LaunchedEffect(initialExternalUri) {
        if (initialExternalUri != null) {
            viewModel.importAndOpenUri(initialExternalUri) { dest ->
                navigateToRouteDestination(dest)
            }
            onConsumeExternalUri()
        }
    }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearSnackbar()
        }
    }

    fun launchShare(doc: DocumentItem) {
        runCatching {
            val intent = viewModel.safManager.buildShareIntent(doc)
            context.startActivity(Intent.createChooser(intent, "Share ${doc.displayName}"))
        }.onFailure {
            viewModel.showMessage("No compatible share handler available.")
        }
    }

    fun launchExternalOpen(doc: DocumentItem) {
        runCatching {
            val intent = viewModel.safManager.buildOpenWithIntent(doc)
            context.startActivity(Intent.createChooser(intent, "Open ${doc.displayName} with"))
        }.onFailure {
            viewModel.showMessage("No external app installed for ${doc.format.displayName}.")
        }
    }

    val isTopLevel = currentRoute in setOf(ROUTE_HOME, ROUTE_FILES, ROUTE_AI, ROUTE_SETTINGS)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (isTopLevel && !useNavRail) {
                    MindSparqBottomNavBar(
                        items = TOP_DESTINATIONS,
                        currentRoute = currentRoute,
                        onSelectRoute = ::navigateTopTab,
                        onQuickCreateClick = { showQuickCreateSheet = true }
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isTopLevel) innerPadding else PaddingValues(0.dp))
            ) {
                if (isTopLevel && useNavRail) {
                    NavigationRail(modifier = Modifier.statusBarsPadding()) {
                        Spacer(Modifier.height(12.dp))
                        TOP_DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_HOME,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_HOME) {
                        HomeScreen(
                            documents = filteredDocuments,
                            allDocuments = allDocuments,
                            searchQuery = searchQuery,
                            selectedCategory = selectedCategory,
                            onSearchChange = viewModel::updateSearchQuery,
                            onCategorySelect = viewModel::selectCategory,
                            onOpenFilePicker = { openDocumentLauncher.launch(arrayOf("*/*")) },
                            onOpenFolderPicker = { openFolderLauncher.launch(null) },
                            onOpenCreatePdf = {
                                createPdfInitialTitle = ""
                                createPdfInitialBody = ""
                                showCreatePdfDialog = true
                            },
                            onOpenAiOffice = { navigateTopTab(ROUTE_AI) },
                            onOpenVoiceTranscribe = { navigateTopTab(ROUTE_AI) },
                            onDocumentClick = { doc ->
                                viewModel.openDocument(doc) { dest -> navigateToRouteDestination(dest) }
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onMoreClick = { overflowDoc = it }
                        )
                    }

                    composable(ROUTE_FILES) {
                        FilesScreen(
                            documents = filteredDocuments,
                            searchQuery = searchQuery,
                            selectedCategory = selectedCategory,
                            sortOption = sortOption,
                            isGridView = isGridView,
                            onSearchChange = viewModel::updateSearchQuery,
                            onCategorySelect = viewModel::selectCategory,
                            onSortSelect = viewModel::selectSortOption,
                            onToggleGridView = viewModel::toggleGridView,
                            onOpenFilePicker = { openDocumentLauncher.launch(arrayOf("*/*")) },
                            onOpenFolderPicker = { openFolderLauncher.launch(null) },
                            onCreatePdf = {
                                createPdfInitialTitle = ""
                                createPdfInitialBody = ""
                                showCreatePdfDialog = true
                            },
                            onDocumentClick = { doc ->
                                viewModel.openDocument(doc) { dest -> navigateToRouteDestination(dest) }
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onMoreClick = { overflowDoc = it }
                        )
                    }

                    composable(ROUTE_AI) {
                        AiOfficeScreen(
                            state = aiState,
                            providerHub = aiProviderHub,
                            privacyMode = preferences.aiPrivacyMode,
                            history = aiHistory,
                            onToggleHighThinking = viewModel::toggleAiHighThinking,
                            onSelectProvider = viewModel::selectAiProvider,
                            onSelectModel = viewModel::selectAiModel,
                            onRefreshModelsNow = viewModel::refreshAllAiCatalogsNow,
                            onSendPrompt = viewModel::sendAiPrompt,
                            onStartRecording = viewModel::startVoiceRecording,
                            onStopAndTranscribe = viewModel::stopVoiceRecordingAndTranscribe,
                            onCancelRecording = viewModel::cancelVoiceRecording,
                            onPickAudioFile = { openAudioLauncher.launch(arrayOf("audio/*")) },
                            onClearAttachedDoc = viewModel::clearAttachedDocumentFromAi,
                            onExportResponseToPdf = { title, body ->
                                createPdfInitialTitle = title
                                createPdfInitialBody = body
                                showCreatePdfDialog = true
                            },
                            onClearChat = viewModel::clearAiConversation,
                            onShowMessage = viewModel::showMessage,
                            onApproveAiEdit = viewModel::approveAiDocumentEdit,
                            onRejectAiEdit = viewModel::rejectAiDocumentEdit,
                            onRollbackAiEdit = viewModel::rollbackLastAiDocumentEdit
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            preferences = preferences,
                            userProfile = userProfile,
                            aiProviderHub = aiProviderHub,
                            indexedDocCount = allDocuments.size,
                            cacheSizeKb = viewModel.pdfEngine.bitmapCache.approximateSizeKb(),
                            onSignInGoogle = { viewModel.signInWithGoogle(context) },
                            onSignOutGoogle = { viewModel.signOutGoogle(context) },
                            onSelectAiProvider = viewModel::selectAiProvider,
                            onSelectAiModel = viewModel::selectAiModel,
                            onValidateGeminiKey = viewModel::validateAndSaveGeminiApiKey,
                            onClearGeminiKey = viewModel::clearGeminiApiKey,
                            onValidateOpenRouterKey = viewModel::validateAndSaveOpenRouterApiKey,
                            onClearOpenRouterKey = viewModel::clearOpenRouterApiKey,
                            onToggleOpenRouterFreeOnly = viewModel::setOpenRouterFreeOnly,
                            onToggleAutoDailyUpdate = viewModel::setAutoDailyModelUpdate,
                            onRefreshModelsNow = viewModel::refreshAllAiCatalogsNow,
                            onOpenAboutSupport = { navController.navigate(ROUTE_ABOUT_SUPPORT) },
                            onSelectTheme = viewModel::setThemePreference,
                            onSelectReaderTheme = viewModel::setDefaultReaderTheme,
                            onSelectAiPrivacy = viewModel::setAiPrivacyMode,
                            onToggleHighThinkingDefault = viewModel::setHighThinkingDefault,
                            onClearRenderCache = viewModel::clearPdfRenderCache,
                            onClearAiHistory = viewModel::clearSavedAiHistory,
                            biometricLockEnabled = biometricLockEnabled,
                            onToggleBiometricLock = onToggleBiometricLock
                        )
                    }

                    composable(ROUTE_ABOUT_SUPPORT) {
                        AboutSupportScreen(
                            onBack = { navController.popBackStack() },
                            onShowMessage = viewModel::showMessage
                        )
                    }

                    composable(ROUTE_PDF_READER) {
                        PdfReaderScreen(
                            state = pdfReaderState,
                            editState = pdfEditState,
                            pageAiState = pageAiState,
                            onRenderPage = viewModel::renderPdfPage,
                            onPageChanged = viewModel::onPdfPageChanged,
                            onZoomChange = viewModel::updatePdfZoom,
                            onReaderThemeChange = viewModel::setPdfReaderTheme,
                            onAddBookmark = viewModel::addPdfBookmark,
                            onDeleteBookmark = viewModel::deletePdfBookmark,
                            onSetEditMode = viewModel::setPdfEditMode,
                            onSelectMarkupTool = viewModel::selectPdfMarkupTool,
                            onSelectMarkupColor = viewModel::selectPdfMarkupColor,
                            onAddAnnotation = viewModel::addPdfAnnotation,
                            onEraseLastOnPage = viewModel::eraseLastAnnotationOnPage,
                            onRotatePage = viewModel::rotatePdfPage90,
                            onToggleInsertBlankAfter = viewModel::toggleInsertBlankPageAfter,
                            onToggleDeletePage = viewModel::toggleDeletePdfPage,
                            onUndoEdit = viewModel::undoPdfEdit,
                            onRedoEdit = viewModel::redoPdfEdit,
                            onExportAnnotatedPdf = { viewModel.exportAnnotatedPdf() },
                            onOpenPageAi = viewModel::openPageAiSheet,
                            onClosePageAi = viewModel::closePageAiSheet,
                            onTogglePageAiThinking = viewModel::togglePageAiHighThinking,
                            onRunPageAi = viewModel::analyzeActivePdfPage,
                            onShare = ::launchShare,
                            onOpenExternal = ::launchExternalOpen,
                            onRepickFile = { openDocumentLauncher.launch(arrayOf("application/pdf")) },
                            onUnlockPasswordPdf = viewModel::unlockPasswordProtectedPdf,
                            onBack = {
                                viewModel.closePdfReader()
                                navController.popBackStack()
                            }
                        )
                    }

                    composable(ROUTE_INSPECTOR) {
                        DocumentInspectorScreen(
                            state = inspectorState,
                            onSaveEditedDocument = viewModel::saveEditedDocumentCopy,
                            onSaveRichDocx = viewModel::saveRichDocumentCopy,
                            onSaveSpreadsheetCsv = viewModel::saveSpreadsheetCopyCsv,
                            onSaveSpreadsheetXlsx = viewModel::saveSpreadsheetCopyXlsx,
                            onExportSlidesToPdf = { doc, slides ->
                                viewModel.exportSlidesDeckToPdf(doc, slides) { newPdf ->
                                    viewModel.openDocument(newPdf) { dest ->
                                        navController.popBackStack()
                                        navigateToRouteDestination(dest)
                                    }
                                }
                            },
                            onSaveSlidesPptx = viewModel::saveSlidesDeckPptx,
                            onExtractArchive = viewModel::extractArchiveToWorkspace,
                            onTranscribeMediaUri = { uri ->
                                viewModel.transcribePickedAudioUri(uri)
                                navController.popBackStack()
                                navController.navigate(ROUTE_AI) {
                                    popUpTo(ROUTE_HOME) { saveState = true }
                                    launchSingleTop = true
                                }
                            },
                            onExportTextToPdf = { doc, text ->
                                val baseTitle = doc.displayName.substringBeforeLast('.')
                                viewModel.createNewTextPdf("${baseTitle}.pdf", baseTitle, text) { newPdf ->
                                    viewModel.openDocument(newPdf) { dest ->
                                        navController.popBackStack()
                                        navigateToRouteDestination(dest)
                                    }
                                }
                            },
                            onExportImageToPdf = { doc, bmp ->
                                viewModel.convertImageToPdf(doc, bmp) { newPdf ->
                                    viewModel.openDocument(newPdf) { dest ->
                                        navController.popBackStack()
                                        navigateToRouteDestination(dest)
                                    }
                                }
                            },
                            onAnalyzeTextWithAi = { doc, text ->
                                viewModel.attachDocumentTextToAi(doc.displayName, text)
                                navController.popBackStack()
                                navController.navigate(ROUTE_AI) {
                                    popUpTo(ROUTE_HOME) { saveState = true }
                                    launchSingleTop = true
                                }
                            },
                            onAnalyzeImageOcr = { doc, bmp ->
                                viewModel.analyzeImageOcr(doc, bmp) {
                                    navController.popBackStack()
                                    navController.navigate(ROUTE_AI) {
                                        popUpTo(ROUTE_HOME) { saveState = true }
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onOfflineOcrImage = { doc, bmp ->
                                viewModel.runOfflineOcrToNote(doc, bmp) { ocrNoteDoc ->
                                    viewModel.openDocument(ocrNoteDoc) { dest ->
                                        navController.popBackStack()
                                        navigateToRouteDestination(dest)
                                    }
                                }
                            },
                            onOpenExternal = ::launchExternalOpen,
                            onShare = ::launchShare,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    // Quick-Create Studio Bottom Sheet (from Executive Center '+' Button)
    if (showQuickCreateSheet) {
        ModalBottomSheet(onDismissRequest = { showQuickCreateSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Text(
                        text = "Quick Create Studio",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Create a new offline-first document or import from storage",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                ListItem(
                    headlineContent = { Text("Rich Word Document (.docx)") },
                    supportingContent = { Text("Headings, bold/italic, colors, tables, checklists & PDF export") },
                    leadingContent = { Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable {
                        showQuickCreateSheet = false
                        viewModel.createQuickWordDocument { doc ->
                            viewModel.openDocument(doc) { dest -> navigateToRouteDestination(dest) }
                        }
                    }
                )
                ListItem(
                    headlineContent = { Text("Quick Rich Note (.md)") },
                    supportingContent = { Text("Interactive checklists, headings & Nepali/English notes") },
                    leadingContent = { Icon(Icons.Filled.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary) },
                    modifier = Modifier.clickable {
                        showQuickCreateSheet = false
                        viewModel.createQuickRichNote { doc ->
                            viewModel.openDocument(doc) { dest -> navigateToRouteDestination(dest) }
                        }
                    }
                )
                ListItem(
                    headlineContent = { Text("Spreadsheet Workbook (.xlsx)") },
                    supportingContent = { Text("Live formulas, multi-sheet grid, charts & XLSX/CSV export") },
                    leadingContent = { Icon(Icons.Filled.TableChart, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                    modifier = Modifier.clickable {
                        showQuickCreateSheet = false
                        viewModel.createQuickSpreadsheet { doc ->
                            viewModel.openDocument(doc) { dest -> navigateToRouteDestination(dest) }
                        }
                    }
                )
                ListItem(
                    headlineContent = { Text("Presentation Deck (.pptx)") },
                    supportingContent = { Text("16:9 visual canvas, themes, speaker notes & PPTX/PDF export") },
                    leadingContent = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable {
                        showQuickCreateSheet = false
                        viewModel.createQuickPresentation { doc ->
                            viewModel.openDocument(doc) { dest -> navigateToRouteDestination(dest) }
                        }
                    }
                )
                ListItem(
                    headlineContent = { Text("PDF Document (.pdf)") },
                    supportingContent = { Text("Generate a clean multi-page local PDF") },
                    leadingContent = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable {
                        showQuickCreateSheet = false
                        createPdfInitialTitle = ""
                        createPdfInitialBody = ""
                        showCreatePdfDialog = true
                    }
                )
                ListItem(
                    headlineContent = { Text("Import Any File from Device") },
                    supportingContent = { Text("PDF, DOCX, DOC, XLSX, XLS, CSV, SAV, PPTX, PPT, Images") },
                    leadingContent = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showQuickCreateSheet = false
                        openDocumentLauncher.launch(arrayOf("*/*"))
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                Text(
                    text = "Templates Studio (Offline Ready)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                OfficeTemplateKind.entries.forEach { template ->
                    ListItem(
                        headlineContent = { Text(template.title) },
                        supportingContent = { Text(template.subtitle) },
                        leadingContent = {
                            Icon(
                                imageVector = if (template.fileExtension == "xlsx") Icons.Filled.TableChart else Icons.Filled.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        },
                        modifier = Modifier.clickable {
                            showQuickCreateSheet = false
                            viewModel.createFromTemplate(template) { doc ->
                                viewModel.openDocument(doc) { dest -> navigateToRouteDestination(dest) }
                            }
                        }
                    )
                }
            }
        }
    }

    // Document Overflow Bottom Sheet
    overflowDoc?.let { doc ->
        val pdfLibrary = allDocuments.filter { it.format == DocumentFormat.PDF }
        ModalBottomSheet(onDismissRequest = { overflowDoc = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(doc.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${doc.format.displayName} · ${formatFileSize(doc.sizeBytes)} · ${formatShortDate(doc.lastModified)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (doc.signatureDetail.isNotBlank()) {
                        Text(
                            text = doc.signatureDetail,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                ListItem(
                    headlineContent = { Text(if (doc.isFavorite) "Remove from Favorites" else "Pin to Favorites") },
                    leadingContent = {
                        Icon(
                            imageVector = if (doc.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = null
                        )
                    },
                    modifier = Modifier.clickable {
                        viewModel.toggleFavorite(doc)
                        overflowDoc = null
                    }
                )
                if (doc.format == DocumentFormat.PDF) {
                    ListItem(
                        headlineContent = { Text("Split PDF Pages") },
                        supportingContent = { Text("Extract a page range into a new PDF copy") },
                        leadingContent = { Icon(Icons.Filled.CallSplit, contentDescription = null) },
                        modifier = Modifier
                            .clickable {
                                splittingPdfDoc = doc
                                overflowDoc = null
                            }
                            .testTag("overflow_split_pdf")
                    )
                    if (pdfLibrary.size >= 2) {
                        ListItem(
                            headlineContent = { Text("Merge with Another PDF") },
                            supportingContent = { Text("Combine multiple PDFs into one local file") },
                            leadingContent = { Icon(Icons.Filled.MergeType, contentDescription = null) },
                            modifier = Modifier
                                .clickable {
                                    mergingBasePdfDoc = doc
                                    overflowDoc = null
                                }
                                .testTag("overflow_merge_pdf")
                        )
                    }
                }
                ListItem(
                    headlineContent = { Text("Open With External App") },
                    leadingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                    modifier = Modifier.clickable {
                        launchExternalOpen(doc)
                        overflowDoc = null
                    }
                )
                ListItem(
                    headlineContent = { Text("Share Document") },
                    leadingContent = { Icon(Icons.Filled.Share, contentDescription = null) },
                    modifier = Modifier.clickable {
                        launchShare(doc)
                        overflowDoc = null
                    }
                )
                ListItem(
                    headlineContent = { Text("Rename") },
                    leadingContent = { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null) },
                    modifier = Modifier.clickable {
                        renamingDoc = doc
                        overflowDoc = null
                    }
                )
                ListItem(
                    headlineContent = {
                        Text(
                            text = if (doc.isAppLocal) "Delete Local File" else "Remove from Library",
                            color = MaterialTheme.colorScheme.error
                        )
                    },
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                    },
                    modifier = Modifier.clickable {
                        viewModel.removeDocument(doc, deleteLocalFile = doc.isAppLocal)
                        overflowDoc = null
                    }
                )
            }
        }
    }

    // Split PDF Page Range Dialog
    splittingPdfDoc?.let { pdfDoc ->
        val maxPages = pdfDoc.pageCount.coerceAtLeast(1)
        var fromInput by remember(pdfDoc.id) { mutableStateOf("1") }
        var toInput by remember(pdfDoc.id) { mutableStateOf(maxPages.toString()) }

        AlertDialog(
            onDismissRequest = { splittingPdfDoc = null },
            title = { Text("Split PDF Pages") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Extract a page range from '${pdfDoc.displayName}' into a new local PDF copy. Original file stays untouched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = fromInput,
                            onValueChange = { fromInput = it.filter(Char::isDigit) },
                            label = { Text("From page") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("split_from_input")
                        )
                        OutlinedTextField(
                            value = toInput,
                            onValueChange = { toInput = it.filter(Char::isDigit) },
                            label = { Text("To page") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("split_to_input")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val from = (fromInput.toIntOrNull() ?: 1).coerceAtLeast(1)
                        val to = (toInput.toIntOrNull() ?: from).coerceAtLeast(from)
                        splittingPdfDoc = null
                        viewModel.splitPdfDocument(pdfDoc, from, to) { splitDoc ->
                            viewModel.openDocument(splitDoc) { dest -> navigateToRouteDestination(dest) }
                        }
                    },
                    modifier = Modifier.testTag("split_confirm_button")
                ) {
                    Text("Extract Copy")
                }
            },
            dismissButton = {
                TextButton(onClick = { splittingPdfDoc = null }) { Text("Cancel") }
            }
        )
    }

    // Merge PDFs Dialog
    mergingBasePdfDoc?.let { basePdf ->
        val candidates = remember(allDocuments, basePdf.id) {
            allDocuments.filter { it.format == DocumentFormat.PDF }
        }
        val selectedIds = remember(basePdf.id) { mutableStateListOf(basePdf.id) }
        var mergedTitle by remember(basePdf.id) {
            mutableStateOf("${basePdf.displayName.substringBeforeLast('.')}_merged")
        }

        AlertDialog(
            onDismissRequest = { mergingBasePdfDoc = null },
            title = { Text("Merge PDFs") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = mergedTitle,
                        onValueChange = { mergedTitle = it },
                        label = { Text("Output filename") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Select 2 or more PDFs to merge in order:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    candidates.take(8).forEach { candidate ->
                        val checked = candidate.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedIds.remove(candidate.id)
                                    else selectedIds.add(candidate.id)
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    if (isChecked) {
                                        if (candidate.id !in selectedIds) selectedIds.add(candidate.id)
                                    } else {
                                        selectedIds.remove(candidate.id)
                                    }
                                }
                            )
                            Text(
                                text = candidate.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedIds.size >= 2,
                    onClick = {
                        val docsToMerge = selectedIds.mapNotNull { id -> candidates.firstOrNull { it.id == id } }
                        mergingBasePdfDoc = null
                        viewModel.mergePdfDocuments(docsToMerge, mergedTitle.ifBlank { "merged" }) { merged ->
                            viewModel.openDocument(merged) { dest -> navigateToRouteDestination(dest) }
                        }
                    },
                    modifier = Modifier.testTag("merge_confirm_button")
                ) {
                    Text("Merge (${selectedIds.size})")
                }
            },
            dismissButton = {
                TextButton(onClick = { mergingBasePdfDoc = null }) { Text("Cancel") }
            }
        )
    }

    // Create Real Local PDF Dialog
    if (showCreatePdfDialog) {
        CreatePdfDialog(
            initialTitle = createPdfInitialTitle,
            initialBody = createPdfInitialBody,
            onDismiss = { showCreatePdfDialog = false },
            onCreate = { fileName, title, body ->
                showCreatePdfDialog = false
                viewModel.createNewTextPdf(fileName, title, body) { created ->
                    viewModel.openDocument(created) { dest -> navigateToRouteDestination(dest) }
                }
            }
        )
    }

    // Rename Dialog
    renamingDoc?.let { doc ->
        RenameDocumentDialog(
            currentName = doc.displayName,
            onDismiss = { renamingDoc = null },
            onConfirm = { newName ->
                renamingDoc = null
                viewModel.renameDocument(doc, newName)
            }
        )
    }

    // Local-First AI Privacy Consent Dialog
    pendingConsent?.let { consent ->
        AiConsentDialog(
            summary = consent.summary,
            onConfirm = viewModel::confirmConsent,
            onDismiss = viewModel::dismissConsent
        )
    }
}
