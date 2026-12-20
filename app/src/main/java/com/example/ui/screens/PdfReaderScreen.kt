package com.example.ui.screens

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.DocumentBookmark
import com.example.core.model.DocumentItem
import com.example.core.model.ReaderThemeMode
import com.example.engine.pdf.NormalizedPoint
import com.example.engine.pdf.PdfAnnotation
import com.example.engine.pdf.PdfEditSessionState
import com.example.engine.pdf.PdfErrorKind
import com.example.engine.pdf.PdfMarkupTool
import com.example.ui.AiGenerationState
import com.example.ui.PageAiSheetState
import com.example.ui.PdfReaderState
import com.example.ui.components.AddMarkupTextDialog
import com.example.ui.components.FullFilenameDialog
import com.example.ui.components.PdfAnnotationOverlay
import com.example.ui.components.PdfDirectEditToolbar
import com.example.ui.components.PdfLongPressActionsContent
import com.example.ui.components.SignaturePadDialog
import com.example.ui.interaction.ReadingLayoutMode
import com.example.ui.interaction.SmartFilenameFormatter
import com.example.ui.interaction.SmartZoomPanState
import com.example.ui.interaction.SynchronizedChromeController
import com.example.ui.interaction.ZoomPreset
import com.example.ui.interaction.rememberSynchronizedChromeController
import com.example.ui.theme.DeepThinkRose
import com.example.ui.theme.SepiaPaper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    state: PdfReaderState,
    editState: PdfEditSessionState,
    pageAiState: PageAiSheetState,
    onRenderPage: suspend (pageIndex: Int, widthPx: Int, isThumbnail: Boolean) -> Bitmap?,
    onPageChanged: (Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onReaderThemeChange: (ReaderThemeMode) -> Unit,
    onAddBookmark: (String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onSetEditMode: (Boolean) -> Unit,
    onSelectMarkupTool: (PdfMarkupTool) -> Unit,
    onSelectMarkupColor: (Int) -> Unit,
    onAddAnnotation: (Int, PdfAnnotation) -> Unit,
    onEraseLastOnPage: (Int) -> Unit,
    onRotatePage: (Int) -> Unit,
    onToggleInsertBlankAfter: (Int) -> Unit,
    onToggleDeletePage: (Int) -> Unit,
    onUndoEdit: () -> Unit,
    onRedoEdit: () -> Unit,
    onExportAnnotatedPdf: () -> Unit,
    onOpenPageAi: (Int) -> Unit,
    onClosePageAi: () -> Unit,
    onTogglePageAiThinking: () -> Unit,
    onRunPageAi: (String) -> Unit,
    onShare: (DocumentItem) -> Unit,
    onOpenExternal: (DocumentItem) -> Unit,
    onRepickFile: () -> Unit,
    onUnlockPasswordPdf: (DocumentItem, String) -> Unit = { _, _ -> },
    onBack: () -> Unit
) {
    BackHandler {
        if (editState.isEditMode) {
            onSetEditMode(false)
        } else {
            onBack()
        }
    }

    when (state) {
        PdfReaderState.Idle -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        is PdfReaderState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "Opening ${SmartFilenameFormatter.formatMiddleEllipsis(state.document.displayName, 32)}…",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }

        is PdfReaderState.Error -> {
            PdfErrorView(
                document = state.document,
                kind = state.kind,
                detail = state.detail,
                onUnlockPassword = { password -> onUnlockPasswordPdf(state.document, password) },
                onOpenExternal = { onOpenExternal(state.document) },
                onRepickFile = onRepickFile,
                onBack = onBack
            )
        }

        is PdfReaderState.Ready -> {
            val chrome = rememberSynchronizedChromeController(initialVisible = true)
            val zoomPan = remember(state.document.id) { SmartZoomPanState(initialScale = state.zoomScale) }
            var settledRenderZoom by remember(state.document.id) { mutableFloatStateOf(state.zoomScale) }
            var layoutMode by remember { mutableStateOf(ReadingLayoutMode.CONTINUOUS) }

            var showThumbnailsSheet by remember { mutableStateOf(false) }
            var showBookmarksSheet by remember { mutableStateOf(false) }
            var showMoreSheet by remember { mutableStateOf(false) }
            var showJumpDialog by remember { mutableStateOf(false) }
            var showAddBookmarkDialog by remember { mutableStateOf(false) }
            var showFullFilenameDialog by remember { mutableStateOf(false) }
            var longPressPageIndex by remember { mutableStateOf<Int?>(null) }

            // Interactive markup placement dialogs
            var pendingTextTarget by remember { mutableStateOf<Pair<Int, NormalizedPoint>?>(null) }
            var pendingNoteTarget by remember { mutableStateOf<Pair<Int, NormalizedPoint>?>(null) }
            var pendingSignatureTarget by remember { mutableStateOf<Pair<Int, NormalizedPoint>?>(null) }

            val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentPage)
            val scope = rememberCoroutineScope()

            // Suspend auto-hide whenever editing, zoomed-in modal/dialog is active, or AI sheet is open
            chrome.isAutoHideSuspended = editState.isEditMode ||
                showThumbnailsSheet ||
                showBookmarksSheet ||
                showMoreSheet ||
                showJumpDialog ||
                showAddBookmarkDialog ||
                showFullFilenameDialog ||
                longPressPageIndex != null ||
                pageAiState.isOpen ||
                pendingTextTarget != null ||
                pendingNoteTarget != null ||
                pendingSignatureTarget != null

            // Keep chrome visible when entering edit mode
            LaunchedEffect(editState.isEditMode) {
                if (editState.isEditMode) chrome.show()
            }

            // Debounce high-resolution PDF bitmap re-render until pinch gesture settles
            LaunchedEffect(zoomPan.scale) {
                delay(220L)
                settledRenderZoom = zoomPan.scale
                onZoomChange(zoomPan.scale)
            }

            // Synchronized Auto-Hide on continuous document scroll + persistent page tracking
            LaunchedEffect(listState) {
                snapshotFlow { listState.isScrollInProgress }
                    .distinctUntilChanged()
                    .collect { scrolling ->
                        if (scrolling) {
                            chrome.hideIfAllowed()
                        }
                    }
            }
            LaunchedEffect(listState) {
                snapshotFlow { listState.firstVisibleItemIndex }
                    .distinctUntilChanged()
                    .collect { index -> onPageChanged(index) }
            }

            val canvasBg = when (state.readerTheme) {
                ReaderThemeMode.LIGHT -> Color(0xFFE9EEF5)
                ReaderThemeMode.SEPIA -> Color(0xFFE6DAC2)
                ReaderThemeMode.DARK -> Color(0xFF0A0F1A)
            }

            val pageColorFilter = remember(state.readerTheme) {
                when (state.readerTheme) {
                    ReaderThemeMode.LIGHT -> null
                    ReaderThemeMode.SEPIA -> ColorFilter.colorMatrix(
                        ColorMatrix(
                            floatArrayOf(
                                0.96f, 0f, 0f, 0f, 0f,
                                0f, 0.92f, 0f, 0f, 0f,
                                0f, 0f, 0.80f, 0f, 0f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                    ReaderThemeMode.DARK -> ColorFilter.colorMatrix(
                        ColorMatrix(
                            floatArrayOf(
                                -0.92f, 0f, 0f, 0f, 238f,
                                0f, -0.92f, 0f, 0f, 240f,
                                0f, 0f, -0.92f, 0f, 246f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
            }

            val compactTitle = remember(state.document.displayName) {
                SmartFilenameFormatter.formatMiddleEllipsis(state.document.displayName, maxChars = 28)
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(canvasBg)
            ) {
                val density = LocalDensity.current
                val viewportWidthPx = with(density) { maxWidth.toPx() }
                val viewportHeightPx = with(density) { maxHeight.toPx() }
                val targetWidthPx = with(density) {
                    (maxWidth.toPx() * settledRenderZoom).toInt().coerceIn(540, 1800)
                }

                // Shared Smart Gesture Surface (Two-finger Pinch Zoom + Focal Pan + Single/Double Tap + Long Press)
                val gestureModifier = if (!editState.isEditMode) {
                    Modifier
                        .pointerInput(state.document.id, state.currentPage) {
                            detectTapGestures(
                                onTap = { chrome.toggle() },
                                onDoubleTap = { tapOffset ->
                                    if (!chrome.isVisible && !zoomPan.isZoomed) {
                                        chrome.show()
                                    } else {
                                        zoomPan.toggleSmartDoubleTapZoom(
                                            tapOffset = tapOffset,
                                            viewportWidth = viewportWidthPx,
                                            viewportHeight = viewportHeightPx
                                        )
                                    }
                                },
                                onLongPress = {
                                    longPressPageIndex = state.currentPage
                                }
                            )
                        }
                        .pointerInput(viewportWidthPx, viewportHeightPx) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount >= 2) {
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val centroid = event.calculateCentroid(useCurrent = false)
                                        if (zoom != 1f || pan != androidx.compose.ui.geometry.Offset.Zero) {
                                            zoomPan.applyPinchAndPan(
                                                zoomFactor = zoom,
                                                panDelta = pan,
                                                centroid = centroid,
                                                viewportWidth = viewportWidthPx,
                                                viewportHeight = viewportHeightPx
                                            )
                                            event.changes.forEach { it.consume() }
                                        }
                                    } else if (pressedCount == 1 && zoomPan.isZoomed) {
                                        val pan = event.calculatePan()
                                        if (pan != androidx.compose.ui.geometry.Offset.Zero) {
                                            zoomPan.panBy(pan, viewportWidthPx, viewportHeightPx)
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                } else {
                    Modifier
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(gestureModifier)
                ) {
                    val transformModifier = Modifier.graphicsLayer {
                        scaleX = zoomPan.scale
                        scaleY = zoomPan.scale
                        translationX = zoomPan.offset.x
                        translationY = zoomPan.offset.y
                    }

                    if (layoutMode == ReadingLayoutMode.CONTINUOUS) {
                        LazyColumn(
                            state = listState,
                            userScrollEnabled = !editState.isEditMode && !zoomPan.isZoomed,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(transformModifier),
                            contentPadding = PaddingValues(
                                top = 74.dp,
                                bottom = if (editState.isEditMode) 190.dp else 96.dp,
                                start = 10.dp,
                                end = 10.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                count = state.pageCount,
                                key = { idx -> "${state.document.id}_page_$idx" }
                            ) { pageIndex ->
                                PdfEditablePageCard(
                                    pageIndex = pageIndex,
                                    aspectRatio = state.aspectRatio,
                                    targetWidthPx = targetWidthPx,
                                    colorFilter = pageColorFilter,
                                    readerTheme = state.readerTheme,
                                    editState = editState,
                                    onRenderPage = onRenderPage,
                                    onAddStroke = { onAddAnnotation(pageIndex, it) },
                                    onAddShape = { onAddAnnotation(pageIndex, it) },
                                    onRequestTextAt = { pt -> pendingTextTarget = pageIndex to pt },
                                    onRequestNoteAt = { pt -> pendingNoteTarget = pageIndex to pt },
                                    onRequestSignatureAt = { pt -> pendingSignatureTarget = pageIndex to pt },
                                    onEraseLast = { onEraseLastOnPage(pageIndex) }
                                )
                            }
                        }
                    } else {
                        // Single-Page Focused Reading Mode
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    top = 74.dp,
                                    bottom = if (editState.isEditMode) 190.dp else 96.dp,
                                    start = 12.dp,
                                    end = 12.dp
                                )
                                .then(transformModifier),
                            contentAlignment = Alignment.Center
                        ) {
                            PdfEditablePageCard(
                                pageIndex = state.currentPage,
                                aspectRatio = state.aspectRatio,
                                targetWidthPx = targetWidthPx,
                                colorFilter = pageColorFilter,
                                readerTheme = state.readerTheme,
                                editState = editState,
                                onRenderPage = onRenderPage,
                                onAddStroke = { onAddAnnotation(state.currentPage, it) },
                                onAddShape = { onAddAnnotation(state.currentPage, it) },
                                onRequestTextAt = { pt -> pendingTextTarget = state.currentPage to pt },
                                onRequestNoteAt = { pt -> pendingNoteTarget = state.currentPage to pt },
                                onRequestSignatureAt = { pt -> pendingSignatureTarget = state.currentPage to pt },
                                onEraseLast = { onEraseLastOnPage(state.currentPage) }
                            )
                        }
                    }

                    // Minimal Floating Page Indicator when Chrome is Hidden (Distraction-Free Reading)
                    AnimatedVisibility(
                        visible = !chrome.isVisible && !editState.isEditMode,
                        enter = SynchronizedChromeController.footerEnter(),
                        exit = SynchronizedChromeController.footerExit(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(14.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.clickable { chrome.show() }
                        ) {
                            Text(
                                text = "${state.currentPage + 1} / ${state.pageCount}",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // MODULE 1 + 2: Compact Smart Header (Synchronized Slide + Fade Auto-Hide)
                    AnimatedVisibility(
                        visible = chrome.isVisible,
                        enter = SynchronizedChromeController.headerEnter(),
                        exit = SynchronizedChromeController.headerExit(),
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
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
                                IconButton(
                                    onClick = {
                                        if (editState.isEditMode) onSetEditMode(false) else onBack()
                                    },
                                    modifier = Modifier.testTag("pdf_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.cd_back)
                                    )
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { showFullFilenameDialog = true }
                                        .padding(horizontal = 4.dp, vertical = 4.dp)
                                        .testTag("pdf_smart_header_filename")
                                ) {
                                    Text(
                                        text = compactTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip
                                    )
                                    val statusSuffix = when {
                                        editState.isEditMode && editState.hasUnsavedChanges -> "Markup edited · Unsaved"
                                        editState.isEditMode -> "Direct Markup Mode"
                                        else -> "Page ${state.currentPage + 1}/${state.pageCount} · ${(zoomPan.scale * 100).toInt()}%"
                                    }
                                    Text(
                                        text = statusSuffix,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (editState.hasUnsavedChanges) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }

                                if (layoutMode == ReadingLayoutMode.SINGLE_PAGE && !editState.isEditMode) {
                                    IconButton(
                                        onClick = { onPageChanged(state.currentPage - 1) },
                                        enabled = state.currentPage > 0
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
                                    }
                                    IconButton(
                                        onClick = { onPageChanged(state.currentPage + 1) },
                                        enabled = state.currentPage < state.pageCount - 1
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page")
                                    }
                                }

                                IconButton(
                                    onClick = { showMoreSheet = true },
                                    modifier = Modifier.testTag("pdf_more_menu_button")
                                ) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Viewer options")
                                }
                            }
                        }
                    }

                    // MODULE 2 + 4: Compact Bottom Toolbar OR Direct PDF Edit Toolbar (Synchronized Visibility)
                    AnimatedVisibility(
                        visible = chrome.isVisible,
                        enter = SynchronizedChromeController.footerEnter(),
                        exit = SynchronizedChromeController.footerExit(),
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        if (editState.isEditMode) {
                            PdfDirectEditToolbar(
                                editState = editState,
                                currentPage = state.currentPage,
                                totalPages = state.pageCount,
                                onSelectTool = onSelectMarkupTool,
                                onSelectColor = onSelectMarkupColor,
                                onUndo = onUndoEdit,
                                onRedo = onRedoEdit,
                                onRotatePage = { onRotatePage(state.currentPage) },
                                onToggleInsertBlank = { onToggleInsertBlankAfter(state.currentPage) },
                                onToggleDeletePage = { onToggleDeletePage(state.currentPage) },
                                onSaveAsPdf = onExportAnnotatedPdf,
                                onDoneEditing = { onSetEditMode(false) }
                            )
                        } else {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                tonalElevation = 6.dp,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CompactBottomAction(
                                        icon = Icons.Filled.Edit,
                                        label = "Edit",
                                        highlighted = editState.hasUnsavedChanges,
                                        onClick = { onSetEditMode(true) },
                                        testTag = "pdf_direct_edit_button"
                                    )
                                    CompactBottomAction(
                                        icon = Icons.Filled.GridView,
                                        label = "Pages",
                                        onClick = { showThumbnailsSheet = true },
                                        testTag = "pdf_thumbnails_button"
                                    )
                                    val isBookmarked = state.bookmarks.any { it.pageNumber == state.currentPage }
                                    CompactBottomAction(
                                        icon = if (isBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                        label = "Bookmark",
                                        highlighted = isBookmarked,
                                        onClick = { showBookmarksSheet = true },
                                        testTag = "pdf_bookmarks_list_button"
                                    )
                                    CompactBottomAction(
                                        icon = Icons.Filled.AutoAwesome,
                                        label = "Ask AI",
                                        highlighted = true,
                                        onClick = { onOpenPageAi(state.currentPage) },
                                        testTag = "pdf_ask_ai_button"
                                    )
                                    CompactBottomAction(
                                        icon = Icons.Filled.Share,
                                        label = "Share",
                                        onClick = { onShare(state.document) },
                                        testTag = "pdf_share_button"
                                    )
                                }
                            }
                        }
                    }
                }

                // Viewer Options & Zoom/Reading Mode Sheet ("More")
                if (showMoreSheet) {
                    ModalBottomSheet(onDismissRequest = { showMoreSheet = false }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text("Reading & Zoom Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

                            Text("Zoom Level", style = MaterialTheme.typography.labelLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(ZoomPreset.entries.size) { i ->
                                    val preset = ZoomPreset.entries[i]
                                    FilterChip(
                                        selected = kotlin.math.abs(zoomPan.scale - preset.scale) < 0.08f,
                                        onClick = {
                                            zoomPan.setZoomPreset(preset.scale, viewportWidthPx, viewportHeightPx)
                                        },
                                        label = { Text(preset.label) }
                                    )
                                }
                            }

                            Text("Reading Theme", style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ReaderThemeMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = state.readerTheme == mode,
                                        onClick = { onReaderThemeChange(mode) },
                                        label = { Text(mode.label) }
                                    )
                                }
                            }

                            Text("Page Layout", style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ReadingLayoutMode.entries.forEach { lm ->
                                    FilterChip(
                                        selected = layoutMode == lm,
                                        onClick = { layoutMode = lm },
                                        label = { Text(lm.label) }
                                    )
                                }
                            }

                            HorizontalDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        showMoreSheet = false
                                        showJumpDialog = true
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Jump to Page")
                                }
                                OutlinedButton(
                                    onClick = {
                                        showMoreSheet = false
                                        onRotatePage(state.currentPage)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Rotate 90°")
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    showMoreSheet = false
                                    onOpenExternal(state.document)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open With External App")
                            }

                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }

                // Long-Press Contextual Quick Actions Sheet
                longPressPageIndex?.let { lpIndex ->
                    ModalBottomSheet(onDismissRequest = { longPressPageIndex = null }) {
                        PdfLongPressActionsContent(
                            pageIndex = lpIndex,
                            onEnterEditMode = {
                                longPressPageIndex = null
                                onSetEditMode(true)
                            },
                            onAddNote = {
                                longPressPageIndex = null
                                onSetEditMode(true)
                                onSelectMarkupTool(PdfMarkupTool.NOTE)
                                pendingNoteTarget = lpIndex to NormalizedPoint(0.22f, 0.28f)
                            },
                            onAskAiSummarize = {
                                longPressPageIndex = null
                                onOpenPageAi(lpIndex)
                                onRunPageAi("Explain and summarize the key concepts on Page ${lpIndex + 1} concisely.")
                            },
                            onAskAiTranslateNepali = {
                                longPressPageIndex = null
                                onOpenPageAi(lpIndex)
                                onRunPageAi("Translate the content on Page ${lpIndex + 1} cleanly into natural Nepali Devanagari (नेपाली).")
                            },
                            onRotatePage = {
                                longPressPageIndex = null
                                onRotatePage(lpIndex)
                            },
                            onBookmarkPage = {
                                longPressPageIndex = null
                                showAddBookmarkDialog = true
                            },
                            onShare = {
                                longPressPageIndex = null
                                onShare(state.document)
                            }
                        )
                    }
                }

                // Full Filename Details Dialog (triggered by tapping compact header title)
                if (showFullFilenameDialog) {
                    FullFilenameDialog(
                        document = state.document,
                        currentPage = state.currentPage,
                        totalPages = state.pageCount,
                        onDismiss = { showFullFilenameDialog = false }
                    )
                }

                // Add Text Overlay Dialog
                pendingTextTarget?.let { (pg, pt) ->
                    AddMarkupTextDialog(
                        title = "Add Text on Page ${pg + 1}",
                        placeholder = "Type text in English or नेपाली…",
                        confirmLabel = "Add Text",
                        onDismiss = { pendingTextTarget = null },
                        onConfirm = { text ->
                            pendingTextTarget = null
                            onAddAnnotation(
                                pg,
                                PdfAnnotation.TextBox(
                                    id = "txt_${System.currentTimeMillis()}",
                                    x = pt.x,
                                    y = pt.y,
                                    text = text,
                                    colorArgb = editState.activeColorArgb
                                )
                            )
                        }
                    )
                }

                // Add Sticky Note Dialog
                pendingNoteTarget?.let { (pg, pt) ->
                    AddMarkupTextDialog(
                        title = "Add Sticky Note (Page ${pg + 1})",
                        placeholder = "Write comment or study note…",
                        confirmLabel = "Pin Note",
                        onDismiss = { pendingNoteTarget = null },
                        onConfirm = { note ->
                            pendingNoteTarget = null
                            onAddAnnotation(
                                pg,
                                PdfAnnotation.StickyNote(
                                    id = "note_${System.currentTimeMillis()}",
                                    x = pt.x,
                                    y = pt.y,
                                    note = note
                                )
                            )
                        }
                    )
                }

                // Signature Pad Dialog
                pendingSignatureTarget?.let { (pg, pt) ->
                    SignaturePadDialog(
                        onDismiss = { pendingSignatureTarget = null },
                        onConfirmSignature = { strokes ->
                            pendingSignatureTarget = null
                            onAddAnnotation(
                                pg,
                                PdfAnnotation.Signature(
                                    id = "sig_${System.currentTimeMillis()}",
                                    x = pt.x.coerceIn(0.05f, 0.62f),
                                    y = pt.y.coerceIn(0.05f, 0.82f),
                                    strokes = strokes,
                                    colorArgb = editState.activeColorArgb
                                )
                            )
                        }
                    )
                }

                // Thumbnails Bottom Sheet
                if (showThumbnailsSheet) {
                    ModalBottomSheet(onDismissRequest = { showThumbnailsSheet = false }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(420.dp)
                        ) {
                            Text(
                                text = "Page Thumbnails (${state.pageCount})",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 96.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                items(state.pageCount) { idx ->
                                    PdfThumbnailCell(
                                        pageIndex = idx,
                                        isSelected = idx == state.currentPage,
                                        isExcluded = idx in editState.current.deletedPages,
                                        onRenderThumb = { onRenderPage(idx, 180, true) },
                                        onClick = {
                                            showThumbnailsSheet = false
                                            onPageChanged(idx)
                                            if (layoutMode == ReadingLayoutMode.CONTINUOUS) {
                                                scope.launch { listState.scrollToItem(idx) }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Bookmarks Sheet
                if (showBookmarksSheet) {
                    ModalBottomSheet(onDismissRequest = { showBookmarksSheet = false }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Bookmarks", style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = {
                                    showBookmarksSheet = false
                                    showAddBookmarkDialog = true
                                }) {
                                    Text("+ Bookmark Page ${state.currentPage + 1}")
                                }
                            }
                            if (state.bookmarks.isEmpty()) {
                                Text(
                                    text = "No bookmarks saved for this document yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 16.dp)
                                )
                            } else {
                                state.bookmarks.forEach { bm: DocumentBookmark ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .clickable {
                                                    showBookmarksSheet = false
                                                    onPageChanged(bm.pageNumber)
                                                    if (layoutMode == ReadingLayoutMode.CONTINUOUS) {
                                                        scope.launch { listState.scrollToItem(bm.pageNumber) }
                                                    }
                                                }
                                                .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(bm.title, style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    text = "Page ${bm.pageNumber + 1}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                                Icon(
                                                    imageVector = Icons.Filled.Delete,
                                                    contentDescription = "Delete bookmark"
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(20.dp))
                        }
                    }
                }

                // Jump To Page Dialog
                if (showJumpDialog) {
                    var pageInput by remember { mutableStateOf("${state.currentPage + 1}") }
                    AlertDialog(
                        onDismissRequest = { showJumpDialog = false },
                        title = { Text(stringResource(R.string.pdf_jump_to_page)) },
                        text = {
                            OutlinedTextField(
                                value = pageInput,
                                onValueChange = { pageInput = it.filter(Char::isDigit) },
                                label = { Text("Page (1–${state.pageCount})") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        confirmButton = {
                            Button(onClick = {
                                val target = (pageInput.toIntOrNull() ?: 1)
                                    .coerceIn(1, state.pageCount) - 1
                                showJumpDialog = false
                                onPageChanged(target)
                                if (layoutMode == ReadingLayoutMode.CONTINUOUS) {
                                    scope.launch { listState.scrollToItem(target) }
                                }
                            }) {
                                Text("Go")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showJumpDialog = false }) { Text("Cancel") }
                        }
                    )
                }

                // Add Bookmark Dialog
                if (showAddBookmarkDialog) {
                    var label by remember { mutableStateOf("Page ${state.currentPage + 1} Note") }
                    AlertDialog(
                        onDismissRequest = { showAddBookmarkDialog = false },
                        title = { Text("Add Bookmark (Page ${state.currentPage + 1})") },
                        text = {
                            OutlinedTextField(
                                value = label,
                                onValueChange = { label = it },
                                label = { Text("Bookmark title") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        confirmButton = {
                            Button(onClick = {
                                showAddBookmarkDialog = false
                                onAddBookmark(label)
                            }) {
                                Text("Save")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showAddBookmarkDialog = false }) { Text("Cancel") }
                        }
                    )
                }

                // Inline Gemini Vision PDF Page AI Sheet
                if (pageAiState.isOpen) {
                    ModalBottomSheet(onDismissRequest = onClosePageAi) {
                        PdfPageAiSheetContent(
                            pageAiState = pageAiState,
                            onToggleHighThinking = onTogglePageAiThinking,
                            onSubmit = onRunPageAi
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactBottomAction(
    icon: ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(21.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

@Composable
private fun PdfEditablePageCard(
    pageIndex: Int,
    aspectRatio: Float,
    targetWidthPx: Int,
    colorFilter: ColorFilter?,
    readerTheme: ReaderThemeMode,
    editState: PdfEditSessionState,
    onRenderPage: suspend (Int, Int, Boolean) -> Bitmap?,
    onAddStroke: (PdfAnnotation.Stroke) -> Unit,
    onAddShape: (PdfAnnotation.ShapeRect) -> Unit,
    onRequestTextAt: (NormalizedPoint) -> Unit,
    onRequestNoteAt: (NormalizedPoint) -> Unit,
    onRequestSignatureAt: (NormalizedPoint) -> Unit,
    onEraseLast: () -> Unit
) {
    var bitmap by remember(pageIndex, targetWidthPx) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pageIndex, targetWidthPx) {
        bitmap = onRenderPage(pageIndex, targetWidthPx, false)
    }

    val placeholderColor = when (readerTheme) {
        ReaderThemeMode.LIGHT -> Color.White
        ReaderThemeMode.SEPIA -> SepiaPaper
        ReaderThemeMode.DARK -> Color(0xFF162033)
    }

    val rotationDeg = editState.rotationForPage(pageIndex)
    val isDeleted = pageIndex in editState.current.deletedPages
    val hasBlankAfter = pageIndex in editState.current.insertedBlankAfterPages

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .graphicsLayer {
                    rotationZ = rotationDeg.toFloat()
                    alpha = if (isDeleted) 0.42f else 1f
                },
            shape = RoundedCornerShape(10.dp),
            color = placeholderColor,
            shadowElevation = 2.dp
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val currentBmp = bitmap
                if (currentBmp != null && !currentBmp.isRecycled) {
                    Image(
                        bitmap = currentBmp.asImageBitmap(),
                        contentDescription = "PDF page ${pageIndex + 1}",
                        contentScale = ContentScale.Fit,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Rendering page ${pageIndex + 1}…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Real Interactive Markup & Annotation Overlay
                PdfAnnotationOverlay(
                    annotations = editState.annotationsForPage(pageIndex),
                    isEditMode = editState.isEditMode,
                    activeTool = editState.activeTool,
                    activeColorArgb = editState.activeColorArgb,
                    onAddStroke = onAddStroke,
                    onAddShape = onAddShape,
                    onRequestTextAt = onRequestTextAt,
                    onRequestNoteAt = onRequestNoteAt,
                    onRequestSignatureAt = onRequestSignatureAt,
                    onEraseLast = onEraseLast
                )

                if (isDeleted) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = "Excluded from Export",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        if (hasBlankAfter) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Text(
                    text = "+ Blank page queued after Page ${pageIndex + 1} on Save PDF",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun PdfThumbnailCell(
    pageIndex: Int,
    isSelected: Boolean,
    isExcluded: Boolean,
    onRenderThumb: suspend () -> Bitmap?,
    onClick: () -> Unit
) {
    var bmp by remember(pageIndex) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pageIndex) { bmp = onRenderThumb() }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = when {
                isExcluded -> MaterialTheme.colorScheme.error
                isSelected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                val rendered = bmp
                if (rendered != null && !rendered.isRecycled) {
                    Image(
                        bitmap = rendered.asImageBitmap(),
                        contentDescription = "Thumbnail page ${pageIndex + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }
            Text(
                text = if (isExcluded) "${pageIndex + 1} (Skip)" else "${pageIndex + 1}",
                style = MaterialTheme.typography.labelSmall,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}

@Composable
private fun PdfPageAiSheetContent(
    pageAiState: PageAiSheetState,
    onToggleHighThinking: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var question by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .navigationBarsPadding()
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Ask Gemini · Page ${pageAiState.pageIndex + 1}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = if (pageAiState.useHighThinking) "Gemini 4 Carbon · High Thinking" else "Gemini 4 Hydrogen · Vision",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (pageAiState.useHighThinking) DeepThinkRose else MaterialTheme.colorScheme.primary
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Psychology,
                    contentDescription = null,
                    tint = if (pageAiState.useHighThinking) DeepThinkRose else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Switch(
                    checked = pageAiState.useHighThinking,
                    onCheckedChange = { onToggleHighThinking() }
                )
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val presets = listOf(
                "Summarize Page" to "Summarize the key points on this PDF page concisely with bullet points.",
                "Translate → नेपाली" to "Translate the text on this PDF page cleanly into natural Nepali Devanagari (नेपाली).",
                "Extract Text (OCR)" to "Extract all visible text from this page accurately, preserving structure and any Nepali or English script.",
                "Deep Critique" to "Provide a critical analysis, potential questions, and key takeaways from this page."
            )
            items(presets.size) { i ->
                val (label, prompt) = presets[i]
                SuggestionChip(
                    onClick = { onSubmit(prompt) },
                    label = { Text(label) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                placeholder = { Text("Ask anything about Page ${pageAiState.pageIndex + 1}…") },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
            IconButton(
                onClick = {
                    if (question.isNotBlank()) {
                        onSubmit(question.trim())
                        question = ""
                    }
                },
                enabled = question.isNotBlank() && pageAiState.generationState !is AiGenerationState.Loading
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.cd_send_prompt),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        HorizontalDivider()

        val displayText = when (val gen = pageAiState.generationState) {
            is AiGenerationState.Streaming -> gen.partialText
            is AiGenerationState.Loading -> null
            is AiGenerationState.Error -> null
            AiGenerationState.Idle -> pageAiState.lastResult.ifBlank { null }
        }

        when (val gen = pageAiState.generationState) {
            is AiGenerationState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(gen.statusLabel, style = MaterialTheme.typography.bodyMedium)
                }
            }
            is AiGenerationState.Error -> {
                Text(
                    text = gen.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            else -> Unit
        }

        if (displayText != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .padding(14.dp)
                        .verticalScroll(rememberScrollState())
                )
            }
        }
    }
}

@Composable
private fun PdfErrorView(
    document: DocumentItem,
    kind: PdfErrorKind,
    detail: String,
    onUnlockPassword: (String) -> Unit,
    onOpenExternal: () -> Unit,
    onRepickFile: () -> Unit,
    onBack: () -> Unit
) {
    var passwordInput by remember(document.id) { mutableStateOf("") }
    val (icon, title, body) = when (kind) {
        PdfErrorKind.PASSWORD_PROTECTED -> Triple(
            Icons.Filled.Lock,
            stringResource(R.string.pdf_error_password_title),
            stringResource(R.string.pdf_error_password_body)
        )
        PdfErrorKind.PERMISSION_REVOKED -> Triple(
            Icons.Filled.Warning,
            stringResource(R.string.pdf_error_permission_title),
            stringResource(R.string.pdf_error_permission_body)
        )
        PdfErrorKind.CORRUPT_OR_INVALID, PdfErrorKind.RENDERER_FAILURE -> Triple(
            Icons.Filled.BrokenImage,
            stringResource(R.string.pdf_error_corrupt_title),
            stringResource(R.string.pdf_error_corrupt_body)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(44.dp)
                )
                Text(title, style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = document.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (detail.isNotBlank()) {
                    Text(
                        text = "Detail: $detail",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (kind == PdfErrorKind.PASSWORD_PROTECTED) {
                    androidx.compose.material3.OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("PDF Password") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdf_password_input")
                    )
                    Button(
                        onClick = { onUnlockPassword(passwordInput) },
                        enabled = passwordInput.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdf_unlock_button")
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Unlock PDF")
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Back")
                    }
                    if (kind == PdfErrorKind.PERMISSION_REVOKED) {
                        Button(
                            onClick = onRepickFile,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Re-pick")
                        }
                    } else {
                        Button(
                            onClick = onOpenExternal,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open With")
                        }
                    }
                }
            }
        }
    }
}
