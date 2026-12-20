package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.core.model.DocumentCategory
import com.example.core.model.DocumentFormat
import com.example.core.model.DocumentItem
import com.example.engine.office.CodeDataValidator
import com.example.engine.office.RichDocumentModel
import com.example.engine.office.SlideItemModel
import com.example.engine.office.WorkbookModel
import com.example.ui.InspectorState
import com.example.ui.components.FormatBadge
import com.example.ui.components.FullFilenameDialog
import com.example.ui.components.RichDocumentEditorView
import com.example.ui.components.StatusPill
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatShortDate
import com.example.ui.interaction.ReaderTtsController
import com.example.ui.interaction.SmartFilenameFormatter
import com.example.ui.interaction.SmartZoomPanState
import com.example.ui.interaction.SynchronizedChromeController
import com.example.ui.interaction.rememberSynchronizedChromeController
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocumentInspectorScreen(
    state: InspectorState,
    onSaveEditedDocument: (DocumentItem, String, Boolean) -> Unit,
    onSaveRichDocx: (DocumentItem, RichDocumentModel) -> Unit = { _, _ -> },
    onSaveSpreadsheetCsv: (DocumentItem, WorkbookModel) -> Unit,
    onSaveSpreadsheetXlsx: (DocumentItem, WorkbookModel) -> Unit,
    onExportSlidesToPdf: (DocumentItem, List<SlideItemModel>) -> Unit,
    onSaveSlidesPptx: (DocumentItem, List<SlideItemModel>) -> Unit = { _, _ -> },
    onExtractArchive: (DocumentItem) -> Unit,
    onTranscribeMediaUri: (Uri) -> Unit,
    onExportTextToPdf: (DocumentItem, String) -> Unit,
    onExportImageToPdf: (DocumentItem, Bitmap) -> Unit,
    onAnalyzeTextWithAi: (DocumentItem, String) -> Unit,
    onAnalyzeImageOcr: (DocumentItem, Bitmap) -> Unit,
    onOfflineOcrImage: (DocumentItem, Bitmap) -> Unit = { _, _ -> },
    onOpenExternal: (DocumentItem) -> Unit,
    onShare: (DocumentItem) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var isSpeaking by remember { mutableStateOf(false) }
    val ttsController = remember(context) {
        ReaderTtsController(context) { speaking -> isSpeaking = speaking }
    }
    DisposableEffect(ttsController) {
        onDispose { ttsController.shutdown() }
    }

    BackHandler {
        ttsController.stop()
        onBack()
    }

    var fullFilenameDoc by remember { mutableStateOf<DocumentItem?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        when (state) {
            InspectorState.Idle, is InspectorState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is InspectorState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(state.document.displayName, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(state.message, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onBack) { Text("Back") }
                }
            }

            is InspectorState.SpreadsheetReady -> {
                SpreadsheetWorkspaceView(
                    document = state.document,
                    initialWorkbook = state.workbook,
                    onSaveCopyCsv = onSaveSpreadsheetCsv,
                    onSaveCopyXlsx = onSaveSpreadsheetXlsx,
                    onAnalyzeWithAi = onAnalyzeTextWithAi,
                    onShare = onShare,
                    onBack = onBack
                )
            }

            is InspectorState.SlidesReady -> {
                SlidesWorkspaceView(
                    document = state.document,
                    initialSlides = state.slides,
                    onExportDeckPdf = onExportSlidesToPdf,
                    onSaveDeckPptx = onSaveSlidesPptx,
                    onAnalyzeWithAi = onAnalyzeTextWithAi,
                    onShare = onShare,
                    onBack = onBack
                )
            }

            is InspectorState.ArchiveReady -> {
                ArchiveBrowserView(
                    document = state.document,
                    entries = state.entries,
                    onExtractAll = onExtractArchive,
                    onShare = onShare,
                    onBack = onBack
                )
            }

            is InspectorState.MediaReady -> {
                MediaPreviewView(
                    document = state.document,
                    onTranscribeAudio = if (state.document.format.primaryMimeType.startsWith("audio/")) {
                        onTranscribeMediaUri
                    } else null,
                    onShare = onShare,
                    onBack = onBack
                )
            }

            is InspectorState.TextReady -> {
                if (state.richDocument != null) {
                    RichDocumentEditorView(
                        document = state.document,
                        initialRichDoc = state.richDocument,
                        rawMarkdown = if (state.document.format == DocumentFormat.MARKDOWN) state.textContent else null,
                        onSaveRichDocx = onSaveRichDocx,
                        onExportToPdf = onExportTextToPdf,
                        onAnalyzeWithAi = onAnalyzeTextWithAi,
                        onShare = onShare,
                        onBack = onBack
                    )
                } else {
                var editableText by remember(state.document.id) { mutableStateOf(state.textContent) }
                var undoStack by remember(state.document.id) { mutableStateOf(listOf<String>()) }
                var isEditMode by remember(state.document.id) { mutableStateOf(false) }
                var showHtmlPreview by remember(state.document.id) { mutableStateOf(state.document.format == DocumentFormat.HTML) }
                var showFindReplace by remember { mutableStateOf(false) }
                var findQuery by remember { mutableStateOf("") }
                var replaceText by remember { mutableStateOf("") }
                var validationBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

                val isCodeFormat = state.document.format.category == DocumentCategory.DATA ||
                    state.document.format == DocumentFormat.HTML
                val wordCount = editableText.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                val chrome = rememberSynchronizedChromeController(initialVisible = true)
                val scrollState = rememberScrollState()
                var fontScale by remember { mutableFloatStateOf(1.0f) }

                LaunchedEffect(isEditMode) {
                    if (isEditMode) chrome.show()
                }
                LaunchedEffect(scrollState, isEditMode) {
                    snapshotFlow { scrollState.isScrollInProgress }
                        .distinctUntilChanged()
                        .collect { scrolling ->
                            if (scrolling && !isEditMode) chrome.hideIfAllowed()
                        }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 840.dp)
                        .imePadding()
                        .pointerInput(isEditMode) {
                            if (!isEditMode) {
                                detectTapGestures(
                                    onTap = { chrome.toggle() },
                                    onDoubleTap = {
                                        fontScale = if (fontScale > 1.25f) 1.0f else 1.4f
                                    }
                                )
                            }
                        }
                        .pointerInput(isEditMode) {
                            if (!isEditMode) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent()
                                        if (event.changes.count { it.pressed } >= 2) {
                                            val zoom = event.calculateZoom()
                                            if (zoom != 1f) {
                                                fontScale = (fontScale * zoom).coerceIn(0.85f, 2.2f)
                                                event.changes.forEach { it.consume() }
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                        }
                ) {
                    if (isEditMode) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 86.dp, bottom = 92.dp, start = 14.dp, end = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Edit Utilities Bar: Undo, Find & Replace, Validate/Format (JSON/XML/SQL)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        if (undoStack.isNotEmpty()) {
                                            editableText = undoStack.last()
                                            undoStack = undoStack.dropLast(1)
                                        }
                                    },
                                    enabled = undoStack.isNotEmpty(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Undo")
                                }
                                FilledTonalButton(
                                    onClick = { showFindReplace = !showFindReplace },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Filled.FindReplace, contentDescription = "Find and Replace", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Find")
                                }
                                if (isCodeFormat) {
                                    FilledTonalButton(
                                        onClick = {
                                            val res = CodeDataValidator.validateAndFormat(state.document.format, editableText)
                                            if (res.first && state.document.format == DocumentFormat.JSON) {
                                                undoStack = (undoStack + editableText).takeLast(20)
                                                editableText = res.second
                                                validationBanner = true to "Valid JSON — pretty formatted."
                                            } else {
                                                validationBanner = res
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Validate")
                                    }
                                }
                            }

                            if (showFindReplace) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = findQuery,
                                            onValueChange = { findQuery = it },
                                            placeholder = { Text("Find") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = replaceText,
                                            onValueChange = { replaceText = it },
                                            placeholder = { Text("Replace") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = {
                                                if (findQuery.isNotEmpty()) {
                                                    undoStack = (undoStack + editableText).takeLast(20)
                                                    editableText = editableText.replace(findQuery, replaceText)
                                                }
                                            }
                                        ) { Text("All") }
                                    }
                                }
                            }

                            validationBanner?.let { (ok, msg) ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (ok) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (ok) MaterialTheme.colorScheme.onSecondaryContainer
                                        else MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = editableText,
                                onValueChange = { next ->
                                    if (undoStack.lastOrNull() != editableText && kotlin.math.abs(next.length - editableText.length) > 10) {
                                        undoStack = (undoStack + editableText).takeLast(20)
                                    }
                                    editableText = next
                                },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = if (isCodeFormat) FontFamily.Monospace else FontFamily.SansSerif
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .testTag("doc_editor_textfield")
                            )
                        }
                    } else if (state.document.format == DocumentFormat.HTML && showHtmlPreview) {
                        // Strictly sandboxed HTML Preview (JavaScript, file access & content access disabled)
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = false
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.domStorageEnabled = false
                                    settings.loadsImagesAutomatically = false
                                    loadDataWithBaseURL(null, editableText, "text/html", "utf-8", null)
                                }
                            },
                            update = { webView ->
                                webView.loadDataWithBaseURL(null, editableText, "text/html", "utf-8", null)
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 86.dp, bottom = 94.dp)
                        )
                    } else {
                        SelectionContainer {
                            Text(
                                text = editableText.ifBlank { "(Empty document)" },
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontFamily = if (isCodeFormat) FontFamily.Monospace else FontFamily.SansSerif,
                                    fontSize = (15.5f * fontScale).sp,
                                    lineHeight = (23.5f * fontScale).sp
                                ),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(start = 20.dp, end = 20.dp, top = 92.dp, bottom = 104.dp)
                            )
                        }
                    }

                    // Synchronized Auto-Hide Smart Header
                    AnimatedVisibility(
                        visible = chrome.isVisible || isEditMode,
                        enter = SynchronizedChromeController.headerEnter(),
                        exit = SynchronizedChromeController.headerExit(),
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        SmartFloatingInspectorHeader(
                            document = state.document,
                            subtitle = "${state.document.format.badge} · $wordCount words · ${if (isEditMode) "Editing Copy" else "${(fontScale * 100).toInt()}%"}",
                            onBack = {
                                ttsController.stop()
                                onBack()
                            },
                            onTitleTap = { fullFilenameDoc = state.document },
                            onShare = { onShare(state.document) }
                        )
                    }

                    // Synchronized Auto-Hide Bottom Bar (Edit/Save, Voice TTS, Ask AI, Export PDF)
                    AnimatedVisibility(
                        visible = chrome.isVisible || isEditMode,
                        enter = SynchronizedChromeController.footerEnter(),
                        exit = SynchronizedChromeController.footerExit(),
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            tonalElevation = 6.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isEditMode) {
                                    val saveAsDocx = state.document.format in setOf(
                                        DocumentFormat.DOCX, DocumentFormat.ODT, DocumentFormat.RTF
                                    )
                                    OutlinedButton(
                                        onClick = { isEditMode = false },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("Done")
                                    }
                                    Button(
                                        onClick = {
                                            onSaveEditedDocument(state.document, editableText, saveAsDocx)
                                            isEditMode = false
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("doc_save_copy_button"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (saveAsDocx) "Save DOCX Copy" else "Save Copy", maxLines = 1)
                                    }
                                    FilledTonalButton(
                                        onClick = { onExportTextToPdf(state.document, editableText) },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                } else {
                                    IconButton(
                                        onClick = { isEditMode = true },
                                        modifier = Modifier.testTag("doc_enter_edit_button")
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Edit document", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    if (state.document.format == DocumentFormat.HTML) {
                                        IconButton(
                                            onClick = { showHtmlPreview = !showHtmlPreview }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Language,
                                                contentDescription = if (showHtmlPreview) "View HTML Source" else "Sandboxed HTML Preview",
                                                tint = if (showHtmlPreview) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            if (isSpeaking) ttsController.stop()
                                            else ttsController.speak(editableText)
                                        },
                                        modifier = Modifier.testTag("inspector_tts_button")
                                    ) {
                                        Icon(
                                            imageVector = if (isSpeaking) Icons.Filled.StopCircle else Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = if (isSpeaking) "Stop Voice Reading" else "Voice Read Document",
                                            tint = if (isSpeaking) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Button(
                                        onClick = { onAnalyzeTextWithAi(state.document, editableText) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("inspector_analyze_ai_button"),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Ask AI", maxLines = 1)
                                    }
                                    FilledTonalButton(
                                        onClick = { onExportTextToPdf(state.document, editableText) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("inspector_export_pdf_button"),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("PDF", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }

            is InspectorState.ImageReady -> {
                val chrome = rememberSynchronizedChromeController(initialVisible = true)
                val zoomPan = remember(state.document.id) { SmartZoomPanState(initialScale = 1f) }
                var rotationDeg by remember(state.document.id) { mutableIntStateOf(0) }
                val activeBitmap = remember(state.bitmap, rotationDeg) {
                    if (rotationDeg == 0) state.bitmap
                    else {
                        val m = Matrix().apply { postRotate(rotationDeg.toFloat()) }
                        Bitmap.createBitmap(state.bitmap, 0, 0, state.bitmap.width, state.bitmap.height, m, true)
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 840.dp)
                ) {
                    val density = LocalDensity.current
                    val vw = with(density) { maxWidth.toPx() }
                    val vh = with(density) { maxHeight.toPx() }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = { chrome.toggle() },
                                    onDoubleTap = { tap -> zoomPan.toggleSmartDoubleTapZoom(tap, vw, vh) }
                                )
                            }
                            .pointerInput(vw, vh) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent()
                                        val count = event.changes.count { it.pressed }
                                        if (count >= 2) {
                                            val zoom = event.calculateZoom()
                                            val pan = event.calculatePan()
                                            val centroid = event.calculateCentroid(useCurrent = false)
                                            if (zoom != 1f || pan != Offset.Zero) {
                                                zoomPan.applyPinchAndPan(zoom, pan, centroid, vw, vh)
                                                event.changes.forEach { it.consume() }
                                            }
                                        } else if (count == 1 && zoomPan.isZoomed) {
                                            val pan = event.calculatePan()
                                            if (pan != Offset.Zero) {
                                                zoomPan.panBy(pan, vw, vh)
                                                event.changes.forEach { it.consume() }
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = activeBitmap.asImageBitmap(),
                            contentDescription = state.document.displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomPan.scale
                                    scaleY = zoomPan.scale
                                    translationX = zoomPan.offset.x
                                    translationY = zoomPan.offset.y
                                }
                        )
                    }

                    AnimatedVisibility(
                        visible = chrome.isVisible,
                        enter = SynchronizedChromeController.headerEnter(),
                        exit = SynchronizedChromeController.headerExit(),
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        SmartFloatingInspectorHeader(
                            document = state.document,
                            subtitle = "${activeBitmap.width}×${activeBitmap.height} · ${(zoomPan.scale * 100).toInt()}%",
                            onBack = onBack,
                            onTitleTap = { fullFilenameDoc = state.document },
                            onShare = { onShare(state.document) }
                        )
                    }

                    AnimatedVisibility(
                        visible = chrome.isVisible,
                        enter = SynchronizedChromeController.footerEnter(),
                        exit = SynchronizedChromeController.footerExit(),
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            tonalElevation = 6.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { rotationDeg = (rotationDeg + 90) % 360 },
                                    modifier = Modifier.testTag("image_rotate_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90°")
                                }
                                Button(
                                    onClick = { onOfflineOcrImage(state.document, activeBitmap) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Offline OCR", maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = { onAnalyzeImageOcr(state.document, activeBitmap) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("AI OCR", maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = { onExportImageToPdf(state.document, activeBitmap) },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            is InspectorState.OfficeMetadata -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .widthIn(max = 760.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    SmartFloatingInspectorHeader(
                        document = state.document,
                        subtitle = state.document.format.displayName,
                        onBack = onBack,
                        onTitleTap = { fullFilenameDoc = state.document },
                        onShare = { onShare(state.document) }
                    )
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    FormatBadge(format = state.document.format)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = state.document.displayName,
                                            style = MaterialTheme.typography.titleLarge,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = state.routing.engineName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                HorizontalDivider()

                                MetadataLine("Format", state.document.format.displayName)
                                MetadataLine("MIME Type", state.document.mimeType)
                                MetadataLine("Signature Check", state.document.signatureDetail.ifBlank { "Verified" })
                                MetadataLine("File Size", formatFileSize(state.document.sizeBytes))
                                MetadataLine("Last Modified", formatShortDate(state.document.lastModified))
                                MetadataLine("SAF Read Access", if (state.hasReadAccess) "Granted" else "Unavailable")

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    state.routing.capabilities.forEach { cap ->
                                        StatusPill(
                                            text = cap.name,
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Legacy Binary / External Format",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = state.routing.statusNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = { onOpenExternal(state.document) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("office_open_external_button"),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.action_open_external))
                            }
                            OutlinedButton(
                                onClick = { onShare(state.document) },
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_share))
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Original file preserved untouched on device storage.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    fullFilenameDoc?.let { doc ->
        FullFilenameDialog(
            document = doc,
            currentPage = 0,
            totalPages = doc.pageCount,
            onDismiss = { fullFilenameDoc = null }
        )
    }
}

@Composable
private fun SmartFloatingInspectorHeader(
    document: DocumentItem,
    subtitle: String,
    onBack: () -> Unit,
    onTitleTap: () -> Unit,
    onShare: () -> Unit
) {
    val compactTitle = remember(document.displayName) {
        SmartFilenameFormatter.formatMiddleEllipsis(document.displayName, maxChars = 28)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 4.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("inspector_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onTitleTap)
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                Text(compactTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Clip)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.action_share))
            }
        }
    }
}

@Composable
private fun MetadataLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
