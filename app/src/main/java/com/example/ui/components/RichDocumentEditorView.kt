package com.example.ui.components

import android.graphics.BitmapFactory
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatClear
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Subscript
import androidx.compose.material.icons.filled.Superscript
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.model.DocumentItem
import com.example.engine.office.InlineSpan
import com.example.engine.office.InlineSpanEngine
import com.example.engine.office.ParagraphBlockStyle
import com.example.engine.office.RichBlock
import com.example.engine.office.RichDocumentModel
import com.example.engine.office.RichTextAlign
import com.example.engine.office.TyporaMarkdownRenderer
import com.example.ui.interaction.ReaderTtsController
import com.example.ui.interaction.SmartFilenameFormatter
import kotlinx.coroutines.launch

/**
 * Executive Rich Text Word & Typora-Grade Markdown/Notes Editor:
 * - Minimal uncluttered top header with overflow `⋮` dropdown menu (Save DOCX, Export PDF, Share, Insert)
 * - Always-accessible MS-Word–style left-to-right scrollable icon formatting toolbar
 * - Exact DOCX font-family preservation & Typora-grade Markdown inline/alignment/table/code rendering
 * - Integrated In-Editor AI Writing Tools Sheet (Synonyms, Antonyms, Rewrite, Grammar, Translate, APA 7, Summarize)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RichDocumentEditorView(
    document: DocumentItem,
    initialRichDoc: RichDocumentModel,
    rawMarkdown: String? = null,
    onSaveRichDocx: (DocumentItem, RichDocumentModel) -> Unit,
    onExportToPdf: (DocumentItem, String) -> Unit,
    onAnalyzeWithAi: (DocumentItem, String) -> Unit,
    onShare: (DocumentItem) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isSpeaking by remember { mutableStateOf(false) }
    val ttsController = remember(context) {
        ReaderTtsController(context) { speaking -> isSpeaking = speaking }
    }
    DisposableEffect(ttsController) {
        onDispose { ttsController.shutdown() }
    }

    var docModel by remember(document.id) { mutableStateOf(initialRichDoc) }
    var undoStack by remember(document.id) { mutableStateOf<List<RichDocumentModel>>(emptyList()) }
    var redoStack by remember(document.id) { mutableStateOf<List<RichDocumentModel>>(emptyList()) }
    var isEditMode by remember(document.id) { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showAiToolsSheet by remember { mutableStateOf(false) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showFindReplace by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var selectionByBlockId by remember(document.id) { mutableStateOf<Map<String, TextRange>>(emptyMap()) }
    var selectedBlockId by remember(document.id) {
        mutableStateOf(
            initialRichDoc.blocks.filterIsInstance<RichBlock.Paragraph>().firstOrNull()?.id
                ?: initialRichDoc.blocks.firstOrNull()?.id
        )
    }

    fun applyChange(next: RichDocumentModel) {
        undoStack = (undoStack + docModel).takeLast(30)
        redoStack = emptyList()
        docModel = next
    }

    // Always resolve an active paragraph target so MS-Word formatting icons are never hidden
    val activeParagraph: RichBlock.Paragraph? =
        (docModel.blocks.firstOrNull { it.id == selectedBlockId } as? RichBlock.Paragraph)
            ?: docModel.blocks.filterIsInstance<RichBlock.Paragraph>().firstOrNull()

    val activeSelection: TextRange = activeParagraph?.let { p ->
        val raw = selectionByBlockId[p.id] ?: TextRange.Zero
        TextRange(raw.start.coerceIn(0, p.text.length), raw.end.coerceIn(0, p.text.length))
    } ?: TextRange.Zero

    val hasActiveTextSelection = !activeSelection.collapsed && activeParagraph != null

    fun updateActiveParagraph(transform: (RichBlock.Paragraph) -> RichBlock.Paragraph) {
        val targetId = activeParagraph?.id ?: return
        selectedBlockId = targetId
        val updated = docModel.blocks.map { block ->
            if (block.id == targetId && block is RichBlock.Paragraph) transform(block) else block
        }
        applyChange(docModel.copy(blocks = updated))
    }

    /**
     * Promotes paragraph-level inline flags into full-range [InlineSpan]s when the user formats
     * a sub-range (e.g. unbolding one word inside an already-bold paragraph), so 1:1 range edits work cleanly.
     */
    fun materializeParagraphSpansIfNeeded(p: RichBlock.Paragraph): RichBlock.Paragraph {
        val hasParaInline = p.isBold || p.isItalic || p.isUnderline || p.isStrikethrough ||
            p.textColorHex != null || p.highlightColorHex != null
        if (!hasParaInline || p.text.isEmpty()) return p
        val baseSpan = InlineSpan(
            start = 0,
            end = p.text.length,
            isBold = p.isBold,
            isItalic = p.isItalic,
            isUnderline = p.isUnderline,
            isStrikethrough = p.isStrikethrough,
            textColorHex = p.textColorHex,
            highlightColorHex = p.highlightColorHex
        )
        val merged = InlineSpanEngine.partition(p.spans, p.text.length).map { seg ->
            seg.copy(
                isBold = seg.isBold || baseSpan.isBold,
                isItalic = seg.isItalic || baseSpan.isItalic,
                isUnderline = seg.isUnderline || baseSpan.isUnderline,
                isStrikethrough = seg.isStrikethrough || baseSpan.isStrikethrough,
                textColorHex = seg.textColorHex ?: baseSpan.textColorHex,
                highlightColorHex = seg.highlightColorHex ?: baseSpan.highlightColorHex
            )
        }
        return p.copy(
            isBold = false,
            isItalic = false,
            isUnderline = false,
            isStrikethrough = false,
            textColorHex = null,
            highlightColorHex = null,
            spans = InlineSpanEngine.normalize(merged, p.text.length)
        )
    }

    fun toggleInlineOrParagraph(
        spanPredicate: (InlineSpan) -> Boolean,
        spanMutator: (InlineSpan, Boolean) -> InlineSpan,
        paraFallback: (RichBlock.Paragraph) -> RichBlock.Paragraph
    ) {
        updateActiveParagraph { p ->
            val sel = selectionByBlockId[p.id] ?: TextRange.Zero
            val a = sel.min.coerceIn(0, p.text.length)
            val b = sel.max.coerceIn(0, p.text.length)
            if (a < b) {
                val base = materializeParagraphSpansIfNeeded(p)
                val nextSpans = InlineSpanEngine.toggleStyle(
                    spans = base.spans,
                    textLength = base.text.length,
                    selStart = a,
                    selEnd = b,
                    predicate = spanPredicate,
                    mutator = spanMutator
                )
                base.copy(spans = nextSpans)
            } else {
                paraFallback(p)
            }
        }
    }

    fun isToolbarFlagActive(
        paraFlag: Boolean,
        spanPredicate: (InlineSpan) -> Boolean
    ): Boolean {
        val p = activeParagraph ?: return false
        if (!hasActiveTextSelection) return paraFlag
        val base = materializeParagraphSpansIfNeeded(p)
        return InlineSpanEngine.isRangeStyled(
            spans = base.spans,
            textLength = base.text.length,
            selStart = activeSelection.min,
            selEnd = activeSelection.max,
            predicate = spanPredicate
        )
    }

    fun updateParagraphById(blockId: String, transform: (RichBlock.Paragraph) -> RichBlock.Paragraph) {
        val updated = docModel.blocks.map { block ->
            if (block.id == blockId && block is RichBlock.Paragraph) transform(block) else block
        }
        applyChange(docModel.copy(blocks = updated))
    }

    fun updateTableCell(tableId: String, rowIdx: Int, colIdx: Int, newValue: String) {
        val updated = docModel.blocks.map { block ->
            if (block.id == tableId && block is RichBlock.Table) {
                val nextRows = block.rows.mapIndexed { r, row ->
                    if (r == rowIdx) row.mapIndexed { c, cell -> if (c == colIdx) newValue else cell } else row
                }
                block.copy(rows = nextRows)
            } else block
        }
        applyChange(docModel.copy(blocks = updated))
    }

    fun insertNewBlock(block: RichBlock) {
        val insertIdx = docModel.blocks.indexOfFirst { it.id == selectedBlockId }
            .let { if (it >= 0) it + 1 else docModel.blocks.size }
        val mutable = docModel.blocks.toMutableList()
        mutable.add(insertIdx, block)
        applyChange(docModel.copy(blocks = mutable))
        selectedBlockId = block.id
    }

    val colorCycle = listOf<String?>(null, "#1D4ED8", "#DC2626", "#15803D", "#B45309", "#7C3AED")
    val highlightCycle = listOf<String?>(null, "#FEF08A", "#BBF7D0", "#BAE6FD", "#FBCFE8")
    val fontCycle = listOf<String?>(null, "Serif", "Monospace")
    val headingCycle = listOf(
        ParagraphBlockStyle.BODY,
        ParagraphBlockStyle.HEADING_1,
        ParagraphBlockStyle.HEADING_2,
        ParagraphBlockStyle.HEADING_3,
        ParagraphBlockStyle.TITLE
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // 1. Clean, Minimal Executive Top Header + Overflow Dropdown (`⋮`)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = SmartFilenameFormatter.formatMiddleEllipsis(document.displayName, 30),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${document.format.badge} · ${docModel.wordCount()} words · ${if (isEditMode) "Editing" else "Reading"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                // Edit / Done toggle
                IconButton(
                    onClick = { isEditMode = !isEditMode },
                    modifier = Modifier.testTag("rich_toggle_edit_mode")
                ) {
                    Icon(
                        imageVector = if (isEditMode) Icons.Filled.Check else Icons.Filled.Edit,
                        contentDescription = if (isEditMode) "Done Editing" else "Edit Document",
                        tint = if (isEditMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                // Direct AI Writing Tools Sheet trigger
                IconButton(
                    onClick = { showAiToolsSheet = true },
                    modifier = Modifier.testTag("rich_ai_tools_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = "AI Writing Tools",
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                }
                // Minimal Overflow Dropdown (`⋮`)
                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.testTag("rich_overflow_menu_button")
                    ) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More document actions")
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Save Formatted DOCX") },
                            leadingIcon = { Icon(Icons.Filled.Save, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                onSaveRichDocx(document, docModel)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Export as PDF") },
                            leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                onExportToPdf(document, docModel.toPlainText())
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share Document") },
                            leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                onShare(document)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Table of Contents / Outline") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Toc, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                showTocSheet = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (showFindReplace) "Hide Find & Replace" else "Find & Replace") },
                            leadingIcon = { Icon(Icons.Filled.FindReplace, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                showFindReplace = !showFindReplace
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isSpeaking) "Stop Read Aloud" else "Read Aloud (TTS)") },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isSpeaking) Icons.Filled.StopCircle else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                if (isSpeaking) ttsController.stop() else ttsController.speak(docModel.toPlainText())
                            }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Insert Table (3×3)") },
                            leadingIcon = { Icon(Icons.Filled.TableChart, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                isEditMode = true
                                insertNewBlock(
                                    RichBlock.Table(
                                        rows = listOf(
                                            listOf("Column 1", "Column 2", "Column 3"),
                                            listOf("", "", ""),
                                            listOf("", "", "")
                                        )
                                    )
                                )
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Insert Checklist") },
                            leadingIcon = { Icon(Icons.Filled.CheckBox, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                isEditMode = true
                                insertNewBlock(RichBlock.Paragraph(text = "New task", style = ParagraphBlockStyle.CHECKLIST))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Insert Divider") },
                            leadingIcon = { Icon(Icons.Filled.HorizontalRule, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                isEditMode = true
                                insertNewBlock(RichBlock.Divider())
                            }
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Optional Find & Replace Bar (Word MVP)
        AnimatedVisibility(visible = showFindReplace) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = findQuery,
                        onValueChange = { findQuery = it },
                        placeholder = { Text("Find", style = MaterialTheme.typography.bodySmall) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = replaceQuery,
                        onValueChange = { replaceQuery = it },
                        placeholder = { Text("Replace", style = MaterialTheme.typography.bodySmall) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        enabled = findQuery.isNotEmpty(),
                        onClick = {
                            val updated = docModel.blocks.map { blk ->
                                if (blk is RichBlock.Paragraph && blk.text.contains(findQuery, ignoreCase = true)) {
                                    val replaced = blk.text.replace(findQuery, replaceQuery, ignoreCase = true)
                                    blk.copy(
                                        text = replaced,
                                        spans = InlineSpanEngine.adjustForTextEdit(blk.spans, blk.text, replaced)
                                    )
                                } else blk
                            }
                            applyChange(docModel.copy(blocks = updated))
                        }
                    ) { Text("Replace All") }
                    IconButton(onClick = { showFindReplace = false }) {
                        Icon(Icons.Filled.Close, contentDescription = "Close Find & Replace")
                    }
                }
            }
        }

        // 2. Document Page Canvas (Typora-Exact Live View for Markdown + Live Rich Editing)
        val isDarkSurface = MaterialTheme.colorScheme.background.red < 0.25f
        val useTyporaLiveView = rawMarkdown != null && !isEditMode && undoStack.isEmpty()

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            if (useTyporaLiveView) {
                val typoraHtml = remember(rawMarkdown, isDarkSurface) {
                    TyporaMarkdownRenderer.renderToHtml(rawMarkdown!!, isDarkTheme = isDarkSurface)
                }
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.domStorageEnabled = false
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            loadDataWithBaseURL(null, typoraHtml, "text/html", "utf-8", null)
                        }
                    },
                    update = { webView ->
                        webView.loadDataWithBaseURL(null, typoraHtml, "text/html", "utf-8", null)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
            Surface(
                modifier = Modifier
                    .widthIn(max = 780.dp)
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                shadowElevation = 2.dp,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            ) {
                SelectionContainer {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(docModel.blocks, key = { _, b -> b.id }) { idx, block ->
                            val isSelected = isEditMode && block.id == selectedBlockId
                            when (block) {
                                is RichBlock.Paragraph -> {
                                    val blockSel = selectionByBlockId[block.id] ?: TextRange(block.text.length)
                                    RichParagraphBlockRow(
                                        block = block,
                                        index = idx,
                                        isEditMode = isEditMode,
                                        isSelected = isSelected,
                                        selection = blockSel,
                                        onSelect = { selectedBlockId = block.id },
                                        onSelectionChange = { nextSel ->
                                            selectedBlockId = block.id
                                            selectionByBlockId = selectionByBlockId + (block.id to nextSel)
                                        },
                                        onTextChange = { newText, nextSel ->
                                            selectionByBlockId = selectionByBlockId + (block.id to nextSel)
                                            updateParagraphById(block.id) { cur ->
                                                cur.copy(
                                                    text = newText,
                                                    spans = InlineSpanEngine.adjustForTextEdit(cur.spans, cur.text, newText)
                                                )
                                            }
                                        },
                                        onToggleCheck = {
                                            updateParagraphById(block.id) { it.copy(isChecked = !it.isChecked) }
                                        }
                                    )
                                }

                                is RichBlock.Table -> {
                                    RichTableBlockCard(
                                        table = block,
                                        isEditMode = isEditMode,
                                        isSelected = isSelected,
                                        onSelect = { selectedBlockId = block.id },
                                        onCellChange = { r, c, value -> updateTableCell(block.id, r, c, value) }
                                    )
                                }

                                is RichBlock.Divider -> {
                                    HorizontalDivider(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }

                                is RichBlock.ImageBlock -> {
                                    RichImageBlockCard(imageBlock = block)
                                }
                            }
                        }
                    }
                }
            }
            }
        }

        // 3. MS-Word–Style Left-to-Right Scrollable Icon Formatting Toolbar (Always Complete in Edit Mode)
        AnimatedVisibility(visible = isEditMode) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rich_formatting_toolbar"),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 4.dp,
                shadowElevation = 8.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Undo / Redo
                        ToolbarIconBtn(
                            icon = Icons.AutoMirrored.Filled.Undo,
                            contentDesc = "Undo",
                            enabled = undoStack.isNotEmpty()
                        ) {
                            val prev = undoStack.lastOrNull() ?: return@ToolbarIconBtn
                            redoStack = (redoStack + docModel).takeLast(30)
                            undoStack = undoStack.dropLast(1)
                            docModel = prev
                        }
                        ToolbarIconBtn(
                            icon = Icons.AutoMirrored.Filled.Redo,
                            contentDesc = "Redo",
                            enabled = redoStack.isNotEmpty()
                        ) {
                            val next = redoStack.lastOrNull() ?: return@ToolbarIconBtn
                            undoStack = (undoStack + docModel).takeLast(30)
                            redoStack = redoStack.dropLast(1)
                            docModel = next
                        }

                        // Inline Formatting: Bold, Italic, Underline, Strikethrough (1:1 selection-range aware!)
                        ToolbarIconBtn(
                            icon = Icons.Filled.FormatBold,
                            contentDesc = "Bold",
                            active = isToolbarFlagActive(activeParagraph?.isBold == true) { it.isBold }
                        ) {
                            toggleInlineOrParagraph(
                                spanPredicate = { it.isBold },
                                spanMutator = { seg, on -> seg.copy(isBold = on) },
                                paraFallback = { it.copy(isBold = !it.isBold) }
                            )
                        }

                        ToolbarIconBtn(
                            icon = Icons.Filled.FormatItalic,
                            contentDesc = "Italic",
                            active = isToolbarFlagActive(activeParagraph?.isItalic == true) { it.isItalic }
                        ) {
                            toggleInlineOrParagraph(
                                spanPredicate = { it.isItalic },
                                spanMutator = { seg, on -> seg.copy(isItalic = on) },
                                paraFallback = { it.copy(isItalic = !it.isItalic) }
                            )
                        }

                        ToolbarIconBtn(
                            icon = Icons.Filled.FormatUnderlined,
                            contentDesc = "Underline",
                            active = isToolbarFlagActive(activeParagraph?.isUnderline == true) { it.isUnderline }
                        ) {
                            toggleInlineOrParagraph(
                                spanPredicate = { it.isUnderline },
                                spanMutator = { seg, on -> seg.copy(isUnderline = on) },
                                paraFallback = { it.copy(isUnderline = !it.isUnderline) }
                            )
                        }

                        ToolbarIconBtn(
                            icon = Icons.Filled.FormatStrikethrough,
                            contentDesc = "Strikethrough",
                            active = isToolbarFlagActive(activeParagraph?.isStrikethrough == true) { it.isStrikethrough }
                        ) {
                            toggleInlineOrParagraph(
                                spanPredicate = { it.isStrikethrough },
                                spanMutator = { seg, on -> seg.copy(isStrikethrough = on) },
                                paraFallback = { it.copy(isStrikethrough = !it.isStrikethrough) }
                            )
                        }

                        // Subscript / Superscript (Word MVP — works on selected characters)
                        ToolbarIconBtn(
                            icon = Icons.Filled.Subscript,
                            contentDesc = "Subscript",
                            active = isToolbarFlagActive(false) { it.isSubscript }
                        ) {
                            toggleInlineOrParagraph(
                                spanPredicate = { it.isSubscript },
                                spanMutator = { seg, on -> seg.copy(isSubscript = on, isSuperscript = if (on) false else seg.isSuperscript) },
                                paraFallback = { p ->
                                    if (p.text.isEmpty()) p
                                    else p.copy(
                                        spans = InlineSpanEngine.toggleStyle(
                                            p.spans, p.text.length, 0, p.text.length,
                                            { it.isSubscript },
                                            { seg, on -> seg.copy(isSubscript = on, isSuperscript = if (on) false else seg.isSuperscript) }
                                        )
                                    )
                                }
                            )
                        }

                        ToolbarIconBtn(
                            icon = Icons.Filled.Superscript,
                            contentDesc = "Superscript",
                            active = isToolbarFlagActive(false) { it.isSuperscript }
                        ) {
                            toggleInlineOrParagraph(
                                spanPredicate = { it.isSuperscript },
                                spanMutator = { seg, on -> seg.copy(isSuperscript = on, isSubscript = if (on) false else seg.isSubscript) },
                                paraFallback = { p ->
                                    if (p.text.isEmpty()) p
                                    else p.copy(
                                        spans = InlineSpanEngine.toggleStyle(
                                            p.spans, p.text.length, 0, p.text.length,
                                            { it.isSuperscript },
                                            { seg, on -> seg.copy(isSuperscript = on, isSubscript = if (on) false else seg.isSubscript) }
                                        )
                                    )
                                }
                            )
                        }

                        // Change Case (Aa) — cycles selected word/phrase or paragraph: UPPER -> lower -> Title Case
                        ToolbarIconBtn(
                            icon = Icons.Filled.TextFields,
                            contentDesc = "Change Case"
                        ) {
                            updateActiveParagraph { p ->
                                val sel = selectionByBlockId[p.id] ?: TextRange.Zero
                                val a = sel.min.coerceIn(0, p.text.length)
                                val b = sel.max.coerceIn(0, p.text.length)
                                fun cycleCase(s: String): String = when {
                                    s == s.uppercase() && s != s.lowercase() -> s.lowercase()
                                    s == s.lowercase() -> s.split(" ").joinToString(" ") { w ->
                                        w.replaceFirstChar { ch -> ch.titlecase() }
                                    }
                                    else -> s.uppercase()
                                }
                                if (a < b) {
                                    val sub = p.text.substring(a, b)
                                    p.copy(text = p.text.substring(0, a) + cycleCase(sub) + p.text.substring(b))
                                } else {
                                    p.copy(text = cycleCase(p.text))
                                }
                            }
                        }

                        // Clear Formatting — clears inline spans on selection, or resets paragraph formatting
                        ToolbarIconBtn(
                            icon = Icons.Filled.FormatClear,
                            contentDesc = "Clear Formatting"
                        ) {
                            updateActiveParagraph { p ->
                                val sel = selectionByBlockId[p.id] ?: TextRange.Zero
                                val a = sel.min.coerceIn(0, p.text.length)
                                val b = sel.max.coerceIn(0, p.text.length)
                                if (a < b) {
                                    val base = materializeParagraphSpansIfNeeded(p)
                                    base.copy(spans = InlineSpanEngine.clearRange(base.spans, base.text.length, a, b))
                                } else {
                                    p.copy(
                                        style = ParagraphBlockStyle.BODY,
                                        isBold = false,
                                        isItalic = false,
                                        isUnderline = false,
                                        isStrikethrough = false,
                                        fontSizeSp = ParagraphBlockStyle.BODY.defaultFontSp,
                                        fontFamilyName = null,
                                        textColorHex = null,
                                        highlightColorHex = null,
                                        spans = emptyList()
                                    )
                                }
                            }
                        }

                        // Headings Cycle (Body -> H1 -> H2 -> H3 -> Title)
                        ToolbarIconBtn(
                            icon = Icons.Filled.Title,
                            contentDesc = "Heading Style",
                            active = activeParagraph?.style in setOf(
                                ParagraphBlockStyle.TITLE,
                                ParagraphBlockStyle.HEADING_1,
                                ParagraphBlockStyle.HEADING_2,
                                ParagraphBlockStyle.HEADING_3
                            )
                        ) {
                            updateActiveParagraph { p ->
                                val idx = headingCycle.indexOf(p.style)
                                val nextStyle = headingCycle[(idx + 1) % headingCycle.size]
                                p.copy(
                                    style = nextStyle,
                                    fontSizeSp = nextStyle.defaultFontSp,
                                    isBold = nextStyle != ParagraphBlockStyle.BODY
                                )
                            }
                        }

                        // Font Size Decrease / Increase
                        ToolbarIconBtn(
                            icon = Icons.Filled.TextDecrease,
                            contentDesc = "Decrease Font Size"
                        ) { updateActiveParagraph { it.copy(fontSizeSp = (it.fontSizeSp - 2f).coerceAtLeast(10f)) } }

                        ToolbarIconBtn(
                            icon = Icons.Filled.TextIncrease,
                            contentDesc = "Increase Font Size"
                        ) { updateActiveParagraph { it.copy(fontSizeSp = (it.fontSizeSp + 2f).coerceAtMost(34f)) } }

                        // Font Family Cycle (Sans -> Serif -> Monospace)
                        ToolbarIconBtn(
                            icon = Icons.Filled.FontDownload,
                            contentDesc = "Switch Font Family",
                            active = activeParagraph?.fontFamilyName != null
                        ) {
                            updateActiveParagraph { p ->
                                val curIdx = fontCycle.indexOf(p.fontFamilyName).coerceAtLeast(0)
                                p.copy(fontFamilyName = fontCycle[(curIdx + 1) % fontCycle.size])
                            }
                        }

                        // Text Color & Highlight Color (selection-range aware!)
                        ToolbarIconBtn(
                            icon = Icons.Filled.FormatColorText,
                            contentDesc = "Text Color",
                            active = activeParagraph?.textColorHex != null ||
                                (hasActiveTextSelection && isToolbarFlagActive(false) { it.textColorHex != null }),
                            tintOverride = parseHexColorOrNull(activeParagraph?.textColorHex)
                        ) {
                            updateActiveParagraph { p ->
                                val sel = selectionByBlockId[p.id] ?: TextRange.Zero
                                val a = sel.min.coerceIn(0, p.text.length)
                                val b = sel.max.coerceIn(0, p.text.length)
                                if (a < b) {
                                    val base = materializeParagraphSpansIfNeeded(p)
                                    val currentHex = InlineSpanEngine.partition(base.spans, base.text.length, listOf(a, b))
                                        .firstOrNull { it.start >= a && it.end <= b }?.textColorHex
                                    val nextHex = colorCycle[(colorCycle.indexOf(currentHex).coerceAtLeast(0) + 1) % colorCycle.size]
                                    base.copy(
                                        spans = InlineSpanEngine.applyStyle(base.spans, base.text.length, a, b) {
                                            it.copy(textColorHex = nextHex)
                                        }
                                    )
                                } else {
                                    val curIdx = colorCycle.indexOf(p.textColorHex).coerceAtLeast(0)
                                    p.copy(textColorHex = colorCycle[(curIdx + 1) % colorCycle.size])
                                }
                            }
                        }

                        ToolbarIconBtn(
                            icon = Icons.Filled.BorderColor,
                            contentDesc = "Highlight Text",
                            active = activeParagraph?.highlightColorHex != null ||
                                (hasActiveTextSelection && isToolbarFlagActive(false) { it.highlightColorHex != null })
                        ) {
                            updateActiveParagraph { p ->
                                val sel = selectionByBlockId[p.id] ?: TextRange.Zero
                                val a = sel.min.coerceIn(0, p.text.length)
                                val b = sel.max.coerceIn(0, p.text.length)
                                if (a < b) {
                                    val base = materializeParagraphSpansIfNeeded(p)
                                    val currentHl = InlineSpanEngine.partition(base.spans, base.text.length, listOf(a, b))
                                        .firstOrNull { it.start >= a && it.end <= b }?.highlightColorHex
                                    val nextHl = highlightCycle[(highlightCycle.indexOf(currentHl).coerceAtLeast(0) + 1) % highlightCycle.size]
                                    base.copy(
                                        spans = InlineSpanEngine.applyStyle(base.spans, base.text.length, a, b) {
                                            it.copy(highlightColorHex = nextHl)
                                        }
                                    )
                                } else {
                                    val curIdx = highlightCycle.indexOf(p.highlightColorHex).coerceAtLeast(0)
                                    p.copy(highlightColorHex = highlightCycle[(curIdx + 1) % highlightCycle.size])
                                }
                            }
                        }

                        // Alignment: Left, Center, Right, Justify
                        ToolbarIconBtn(
                            icon = Icons.AutoMirrored.Filled.FormatAlignLeft,
                            contentDesc = "Align Left",
                            active = activeParagraph?.alignment == RichTextAlign.LEFT
                        ) { updateActiveParagraph { it.copy(alignment = RichTextAlign.LEFT) } }

                        ToolbarIconBtn(
                            icon = Icons.Filled.FormatAlignCenter,
                            contentDesc = "Align Center",
                            active = activeParagraph?.alignment == RichTextAlign.CENTER
                        ) { updateActiveParagraph { it.copy(alignment = RichTextAlign.CENTER) } }

                        ToolbarIconBtn(
                            icon = Icons.AutoMirrored.Filled.FormatAlignRight,
                            contentDesc = "Align Right",
                            active = activeParagraph?.alignment == RichTextAlign.RIGHT
                        ) { updateActiveParagraph { it.copy(alignment = RichTextAlign.RIGHT) } }

                        ToolbarIconBtn(
                            icon = Icons.Filled.FormatAlignJustify,
                            contentDesc = "Justify",
                            active = activeParagraph?.alignment == RichTextAlign.JUSTIFY
                        ) { updateActiveParagraph { it.copy(alignment = RichTextAlign.JUSTIFY) } }

                        // Lists, Checklist, Quote, Code Block
                        ToolbarIconBtn(
                            icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                            contentDesc = "Bullet List",
                            active = activeParagraph?.style == ParagraphBlockStyle.BULLET
                        ) {
                            updateActiveParagraph {
                                it.copy(style = if (it.style == ParagraphBlockStyle.BULLET) ParagraphBlockStyle.BODY else ParagraphBlockStyle.BULLET)
                            }
                        }

                        ToolbarIconBtn(
                            icon = Icons.Filled.FormatListNumbered,
                            contentDesc = "Numbered List",
                            active = activeParagraph?.style == ParagraphBlockStyle.NUMBERED
                        ) {
                            updateActiveParagraph {
                                it.copy(style = if (it.style == ParagraphBlockStyle.NUMBERED) ParagraphBlockStyle.BODY else ParagraphBlockStyle.NUMBERED)
                            }
                        }

                        ToolbarIconBtn(
                            icon = Icons.Filled.CheckBox,
                            contentDesc = "Checklist",
                            active = activeParagraph?.style == ParagraphBlockStyle.CHECKLIST
                        ) {
                            updateActiveParagraph {
                                it.copy(style = if (it.style == ParagraphBlockStyle.CHECKLIST) ParagraphBlockStyle.BODY else ParagraphBlockStyle.CHECKLIST)
                            }
                        }

                        ToolbarIconBtn(
                            icon = Icons.Filled.FormatQuote,
                            contentDesc = "Quote",
                            active = activeParagraph?.style == ParagraphBlockStyle.QUOTE
                        ) {
                            updateActiveParagraph {
                                val next = if (it.style == ParagraphBlockStyle.QUOTE) ParagraphBlockStyle.BODY else ParagraphBlockStyle.QUOTE
                                it.copy(style = next, isItalic = next == ParagraphBlockStyle.QUOTE)
                            }
                        }

                        ToolbarIconBtn(
                            icon = Icons.Filled.Code,
                            contentDesc = "Code Block",
                            active = activeParagraph?.style == ParagraphBlockStyle.CODE
                        ) {
                            updateActiveParagraph {
                                val next = if (it.style == ParagraphBlockStyle.CODE) ParagraphBlockStyle.BODY else ParagraphBlockStyle.CODE
                                it.copy(style = next, fontFamilyName = if (next == ParagraphBlockStyle.CODE) "Monospace" else null)
                            }
                        }

                        // Insert Paragraph, Table, Divider
                        ToolbarIconBtn(icon = Icons.Filled.Add, contentDesc = "Add Paragraph") {
                            insertNewBlock(RichBlock.Paragraph(text = ""))
                        }
                        ToolbarIconBtn(icon = Icons.Filled.TableChart, contentDesc = "Insert Table") {
                            insertNewBlock(
                                RichBlock.Table(
                                    rows = listOf(
                                        listOf("Header 1", "Header 2", "Header 3"),
                                        listOf("", "", ""),
                                        listOf("", "", "")
                                    )
                                )
                            )
                        }
                        ToolbarIconBtn(icon = Icons.Filled.HorizontalRule, contentDesc = "Insert Divider") {
                            insertNewBlock(RichBlock.Divider())
                        }

                        // AI Writing Tools right in the toolbar
                        ToolbarIconBtn(
                            icon = Icons.Filled.AutoAwesome,
                            contentDesc = "AI Writing Tools",
                            tintOverride = MaterialTheme.colorScheme.tertiary
                        ) { showAiToolsSheet = true }

                        // Delete active block
                        ToolbarIconBtn(
                            icon = Icons.Filled.DeleteOutline,
                            contentDesc = "Delete Block",
                            enabled = docModel.blocks.size > 1,
                            tintOverride = MaterialTheme.colorScheme.error
                        ) {
                            val targetId = selectedBlockId ?: return@ToolbarIconBtn
                            val nextBlocks = docModel.blocks.filterNot { it.id == targetId }
                            if (nextBlocks.isNotEmpty()) {
                                applyChange(docModel.copy(blocks = nextBlocks))
                                selectedBlockId = nextBlocks.first().id
                            }
                        }
                    }
                }
            }
        }
    }

    // 4. In-Editor AI Writing Tools Sheet (targets exact selected word/phrase first, then active paragraph)
    if (showAiToolsSheet) {
        val selectedWordSnippet = activeParagraph?.let { p ->
            val a = activeSelection.min.coerceIn(0, p.text.length)
            val b = activeSelection.max.coerceIn(0, p.text.length)
            if (a < b) p.text.substring(a, b).trim() else null
        }?.takeIf { it.isNotBlank() }
        val targetSnippet = selectedWordSnippet
            ?: activeParagraph?.text?.takeIf { it.isNotBlank() }
            ?: docModel.toPlainText().take(2000)
        ModalBottomSheet(onDismissRequest = { showAiToolsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Text("MindSparQ AI Writing Tools", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (selectedWordSnippet != null) {
                            "Selected text: \"${selectedWordSnippet.take(60)}\""
                        } else {
                            "Applies to active paragraph or document — safe preview & rollback"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                val aiActions = listOf(
                    Triple("Synonyms & Antonyms", "Suggest rich synonyms, antonyms & stronger vocabulary", "Provide 5 precise synonyms, 5 antonyms, and 2 stronger executive alternatives for key terms in this text:\n\n$targetSnippet"),
                    Triple("Fix Grammar & Polish", "Correct grammar, spelling & tone with diff preview", "Fix all grammar, punctuation, and clarity issues in this text:\n\n$targetSnippet"),
                    Triple("Rewrite Professionally", "Elevate into crisp executive / academic prose", "Rewrite the following text in clear, executive professional English:\n\n$targetSnippet"),
                    Triple("Expand & Elaborate", "Add depth, supporting points & clarity", "Expand and elaborate on the following text with clear supporting details:\n\n$targetSnippet"),
                    Triple("Make Concise / Shorten", "Tighten into clear, punchy summary sentences", "Shorten and tighten the following text without losing key meaning:\n\n$targetSnippet"),
                    Triple("Translate English ↔ नेपाली", "High-fidelity bilingual Nepali Devanagari translation", "Translate the following text accurately between English and Nepali Devanagari (नेपाली):\n\n$targetSnippet"),
                    Triple("Format in APA 7 Style", "Academic tone, headings & citation structure", "Reformat and polish the following text according to APA 7 academic writing guidelines:\n\n$targetSnippet"),
                    Triple("Summarize Full Document", "Executive bullet-point takeaways", "Summarize the full document into crisp executive takeaways:\n\n${docModel.toPlainText().take(4000)}")
                )
                aiActions.forEach { (title, subtitle, payload) ->
                    ListItem(
                        headlineContent = { Text(title, fontWeight = FontWeight.Medium) },
                        supportingContent = { Text(subtitle) },
                        leadingContent = {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        },
                        modifier = Modifier.clickable {
                            showAiToolsSheet = false
                            onAnalyzeWithAi(document, payload)
                        }
                    )
                }
            }
        }
    }

    // 5. Table of Contents / Outline Navigation Sheet (Word MVP)
    if (showTocSheet) {
        val headings = docModel.blocks.mapIndexedNotNull { idx, blk ->
            if (blk is RichBlock.Paragraph && blk.style in setOf(
                    ParagraphBlockStyle.TITLE,
                    ParagraphBlockStyle.HEADING_1,
                    ParagraphBlockStyle.HEADING_2,
                    ParagraphBlockStyle.HEADING_3
                ) && blk.text.isNotBlank()
            ) Triple(idx, blk.style, blk.text) else null
        }
        ModalBottomSheet(onDismissRequest = { showTocSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Text("Document Outline", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${headings.size} headings · Tap any section to jump",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                if (headings.isEmpty()) {
                    Text(
                        text = "No headings found yet. Use the Title / H1–H3 button in Edit mode to structure sections.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                    )
                } else {
                    headings.forEach { (blockIdx, hStyle, hText) ->
                        val indentDp = when (hStyle) {
                            ParagraphBlockStyle.TITLE, ParagraphBlockStyle.HEADING_1 -> 0.dp
                            ParagraphBlockStyle.HEADING_2 -> 16.dp
                            else -> 32.dp
                        }
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = hText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (hStyle in setOf(ParagraphBlockStyle.TITLE, ParagraphBlockStyle.HEADING_1)) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.padding(start = indentDp)
                                )
                            },
                            supportingContent = {
                                Text(hStyle.label, modifier = Modifier.padding(start = indentDp))
                            },
                            modifier = Modifier.clickable {
                                showTocSheet = false
                                scope.launch { listState.animateScrollToItem(blockIdx) }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolbarIconBtn(
    icon: ImageVector,
    contentDesc: String,
    active: Boolean = false,
    enabled: Boolean = true,
    tintOverride: Color? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = when {
                    !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.32f)
                    tintOverride != null -> tintOverride
                    active -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun RichParagraphBlockRow(
    block: RichBlock.Paragraph,
    index: Int,
    isEditMode: Boolean,
    isSelected: Boolean,
    selection: TextRange,
    onSelect: () -> Unit,
    onSelectionChange: (TextRange) -> Unit,
    onTextChange: (String, TextRange) -> Unit,
    onToggleCheck: () -> Unit
) {
    val textColor = parseHexColorOrNull(block.textColorHex) ?: MaterialTheme.colorScheme.onSurface
    val highlightBg = parseHexColorOrNull(block.highlightColorHex)
    val fontFamily = resolveFontFamily(block.fontFamilyName, block.style)
    val decoration = when {
        block.isUnderline && block.isStrikethrough -> TextDecoration.combine(
            listOf(TextDecoration.Underline, TextDecoration.LineThrough)
        )
        block.isUnderline -> TextDecoration.Underline
        block.isStrikethrough || (block.style == ParagraphBlockStyle.CHECKLIST && block.isChecked) ->
            TextDecoration.LineThrough
        else -> TextDecoration.None
    }
    val textAlign = when (block.alignment) {
        RichTextAlign.LEFT -> TextAlign.Start
        RichTextAlign.CENTER -> TextAlign.Center
        RichTextAlign.RIGHT -> TextAlign.End
        RichTextAlign.JUSTIFY -> TextAlign.Justify
    }
    val style = TextStyle(
        color = if (highlightBg != null) Color(0xFF0F172A) else textColor,
        fontSize = block.fontSizeSp.sp,
        lineHeight = (block.fontSizeSp * 1.45f).sp,
        fontFamily = fontFamily,
        fontWeight = if (block.isBold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (block.isItalic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = decoration,
        textAlign = textAlign
    )

    val isCodeBlock = block.style == ParagraphBlockStyle.CODE
    val containerMod = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .then(
            when {
                isCodeBlock -> Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
                highlightBg != null -> Modifier.background(highlightBg)
                else -> Modifier
            }
        )
        .then(
            if (isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
            else Modifier
        )
        .clickable(enabled = isEditMode) { onSelect() }
        .padding(horizontal = if (isCodeBlock) 12.dp else 6.dp, vertical = if (isCodeBlock) 10.dp else 4.dp)

    Row(
        modifier = containerMod,
        verticalAlignment = Alignment.Top
    ) {
        when (block.style) {
            ParagraphBlockStyle.BULLET -> {
                Text("•  ", style = style.copy(fontWeight = FontWeight.Bold, textAlign = TextAlign.Start))
            }
            ParagraphBlockStyle.NUMBERED -> {
                Text("${index + 1}. ", style = style.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Start))
            }
            ParagraphBlockStyle.CHECKLIST -> {
                Icon(
                    imageVector = if (block.isChecked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                    contentDescription = "Toggle checklist item",
                    tint = if (block.isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { onToggleCheck() }
                        .padding(end = 4.dp)
                )
            }
            ParagraphBlockStyle.QUOTE -> {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(24.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                )
                Spacer(Modifier.width(10.dp))
            }
            else -> Unit
        }

        if (isEditMode) {
            val safeSel = TextRange(
                selection.start.coerceIn(0, block.text.length),
                selection.end.coerceIn(0, block.text.length)
            )
            val tfv = TextFieldValue(text = block.text, selection = safeSel)
            val visualTransformation = remember(block.spans, block.fontSizeSp) {
                InlineSpansVisualTransformation(block.spans, block.fontSizeSp)
            }
            BasicTextField(
                value = tfv,
                onValueChange = { next ->
                    if (next.text != block.text) {
                        onTextChange(next.text, next.selection)
                    } else if (next.selection != safeSel) {
                        onSelectionChange(next.selection)
                    }
                },
                textStyle = style,
                visualTransformation = visualTransformation,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { if (it.isFocused) onSelect() }
            )
        } else {
            val renderedText = remember(block.text, block.spans, block.fontSizeSp, isCodeBlock) {
                when {
                    isCodeBlock -> AnnotatedString(block.text)
                    block.spans.isNotEmpty() -> buildInlineSpannedString(block.text, block.spans, block.fontSizeSp)
                    else -> parseInlineMarkdown(block.text)
                }
            }
            Text(
                text = if (renderedText.isEmpty()) AnnotatedString(" ") else renderedText,
                style = style,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private class InlineSpansVisualTransformation(
    private val spans: List<InlineSpan>,
    private val baseFontSizeSp: Float
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (spans.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val styled = buildInlineSpannedString(text.text, spans, baseFontSizeSp)
        return TransformedText(styled, OffsetMapping.Identity)
    }
}

internal fun buildInlineSpannedString(
    raw: String,
    spans: List<InlineSpan>,
    baseFontSizeSp: Float = 14f
): AnnotatedString = buildAnnotatedString {
    append(raw)
    spans.forEach { span ->
        val s = span.start.coerceIn(0, raw.length)
        val e = span.end.coerceIn(0, raw.length)
        if (s < e) {
            val dec = when {
                span.isUnderline && span.isStrikethrough ->
                    TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                span.isUnderline -> TextDecoration.Underline
                span.isStrikethrough -> TextDecoration.LineThrough
                else -> null
            }
            val hlColor = parseHexColorOrNull(span.highlightColorHex)
            val txtColor = parseHexColorOrNull(span.textColorHex)
                ?: if (hlColor != null) Color(0xFF0F172A) else Color.Unspecified
            addStyle(
                style = SpanStyle(
                    fontWeight = if (span.isBold) FontWeight.Bold else null,
                    fontStyle = if (span.isItalic) FontStyle.Italic else null,
                    textDecoration = dec,
                    color = txtColor,
                    background = hlColor ?: Color.Unspecified,
                    fontSize = if (span.isSubscript || span.isSuperscript) (baseFontSizeSp * 0.72f).sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                    baselineShift = when {
                        span.isSuperscript -> BaselineShift.Superscript
                        span.isSubscript -> BaselineShift.Subscript
                        else -> null
                    }
                ),
                start = s,
                end = e
            )
        }
    }
}

/**
 * Typora-grade inline Markdown renderer for Page View:
 * Renders `**bold**`, `*italic*`, `~~strikethrough~~`, `<u>underline</u>`, and `` `inline code` ``.
 */
internal fun parseInlineMarkdown(raw: String): AnnotatedString = buildAnnotatedString {
    val tokenRegex = Regex("""(\*\*(.+?)\*\*|~~(.+?)~~|`([^`]+)`|<u>(.+?)</u>|\*(.+?)\*)""")
    var lastIndex = 0
    for (match in tokenRegex.findAll(raw)) {
        if (match.range.first > lastIndex) {
            append(raw.substring(lastIndex, match.range.first))
        }
        when {
            match.groups[2] != null -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(match.groups[2]!!.value)
                pop()
            }
            match.groups[3] != null -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                append(match.groups[3]!!.value)
                pop()
            }
            match.groups[4] != null -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = Color(0x2264748B)
                    )
                )
                append(" ${match.groups[4]!!.value} ")
                pop()
            }
            match.groups[5] != null -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.Underline))
                append(match.groups[5]!!.value)
                pop()
            }
            match.groups[6] != null -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(match.groups[6]!!.value)
                pop()
            }
        }
        lastIndex = match.range.last + 1
    }
    if (lastIndex < raw.length) {
        append(raw.substring(lastIndex))
    }
}

private fun resolveFontFamily(fontFamilyName: String?, style: ParagraphBlockStyle): FontFamily {
    if (style == ParagraphBlockStyle.CODE) return FontFamily.Monospace
    val lower = fontFamilyName?.lowercase().orEmpty()
    return when {
        lower.contains("mono") || lower.contains("courier") || lower.contains("consolas") || lower.contains("code") ->
            FontFamily.Monospace
        lower.contains("serif") && !lower.contains("sans") ||
            lower.contains("times") || lower.contains("georgia") || lower.contains("cambria") || lower.contains("garamond") ->
            FontFamily.Serif
        else -> FontFamily.SansSerif
    }
}

@Composable
private fun RichTableBlockCard(
    table: RichBlock.Table,
    isEditMode: Boolean,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onCellChange: (Int, Int, String) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isEditMode) { onSelect() },
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            val colCount = table.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
            val colWidth = if (colCount <= 3) 140.dp else 132.dp
            table.rows.forEachIndexed { rIdx, row ->
                val isHeader = rIdx == 0 && table.hasHeaderRow
                Row(
                    modifier = Modifier
                        .background(
                            if (isHeader) MaterialTheme.colorScheme.surfaceContainerHighest
                            else Color.Transparent
                        )
                ) {
                    for (cIdx in 0 until colCount) {
                        val cell = row.getOrElse(cIdx) { "" }
                        Box(
                            modifier = Modifier
                                .width(colWidth)
                                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                .padding(8.dp)
                        ) {
                            if (isEditMode) {
                                BasicTextField(
                                    value = cell,
                                    onValueChange = { onCellChange(rIdx, cIdx, it) },
                                    textStyle = TextStyle(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { if (it.isFocused) onSelect() }
                                )
                            } else {
                                Text(
                                    text = parseInlineMarkdown(cell),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RichImageBlockCard(imageBlock: RichBlock.ImageBlock) {
    val bitmap = remember(imageBlock.id) {
        runCatching {
            BitmapFactory.decodeByteArray(imageBlock.bytes, 0, imageBlock.bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = imageBlock.caption.ifBlank { imageBlock.name },
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            )
            if (imageBlock.caption.isNotBlank()) {
                Text(
                    text = imageBlock.caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun parseHexColorOrNull(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
}
