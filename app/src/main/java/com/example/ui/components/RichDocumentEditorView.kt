package com.example.ui.components

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.DocumentItem
import com.example.engine.office.ParagraphBlockStyle
import com.example.engine.office.RichBlock
import com.example.engine.office.RichDocumentModel
import com.example.engine.office.RichTextAlign
import com.example.ui.interaction.SmartFilenameFormatter

/**
 * Phase B Professional Rich Text Word & Notes Editor:
 * Supports Headings (Title, H1-H3), Bold, Italic, Underline, Strikethrough, Font Size,
 * Text & Highlight Colors, Alignment, Bullets/Numbered Lists, Interactive Checklists,
 * Editable Tables, Inline Embedded Images, Full Undo/Redo, Formatted DOCX Save, and PDF Export.
 */
@Composable
fun RichDocumentEditorView(
    document: DocumentItem,
    initialRichDoc: RichDocumentModel,
    onSaveRichDocx: (DocumentItem, RichDocumentModel) -> Unit,
    onExportToPdf: (DocumentItem, String) -> Unit,
    onAnalyzeWithAi: (DocumentItem, String) -> Unit,
    onShare: (DocumentItem) -> Unit,
    onBack: () -> Unit
) {
    var docModel by remember(document.id) { mutableStateOf(initialRichDoc) }
    var undoStack by remember(document.id) { mutableStateOf<List<RichDocumentModel>>(emptyList()) }
    var redoStack by remember(document.id) { mutableStateOf<List<RichDocumentModel>>(emptyList()) }
    var isEditMode by remember(document.id) { mutableStateOf(false) }
    var selectedBlockId by remember(document.id) {
        mutableStateOf(initialRichDoc.blocks.firstOrNull()?.id)
    }

    fun applyChange(next: RichDocumentModel) {
        undoStack = (undoStack + docModel).takeLast(30)
        redoStack = emptyList()
        docModel = next
    }

    fun updateParagraph(blockId: String, transform: (RichBlock.Paragraph) -> RichBlock.Paragraph) {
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

    val selectedParagraph = docModel.blocks.firstOrNull { it.id == selectedBlockId } as? RichBlock.Paragraph

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // 1. Top Executive Header Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = SmartFilenameFormatter.formatMiddleEllipsis(document.displayName, 26),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${docModel.wordCount()} words · ${docModel.blocks.size} blocks · ${if (isEditMode) "Editing" else "Page View"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { isEditMode = !isEditMode },
                    modifier = Modifier.testTag("rich_toggle_edit_mode")
                ) {
                    Icon(
                        imageVector = if (isEditMode) Icons.Filled.Visibility else Icons.Filled.Edit,
                        contentDescription = if (isEditMode) "Switch to Page View" else "Edit Document",
                        tint = if (isEditMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = { onSaveRichDocx(document, docModel) },
                    modifier = Modifier.testTag("rich_save_docx_button")
                ) {
                    Icon(Icons.Filled.Save, contentDescription = "Save formatted DOCX copy")
                }
                IconButton(onClick = { onExportToPdf(document, docModel.toPlainText()) }) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = "Export PDF")
                }
                IconButton(onClick = { onAnalyzeWithAi(document, docModel.toPlainText()) }) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = "Ask AI Copilot", tint = MaterialTheme.colorScheme.tertiary)
                }
                IconButton(onClick = { onShare(document) }) {
                    Icon(Icons.Filled.Share, contentDescription = "Share")
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 2. Document Page Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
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
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(docModel.blocks, key = { _, b -> b.id }) { idx, block ->
                            val isSelected = isEditMode && block.id == selectedBlockId
                            when (block) {
                                is RichBlock.Paragraph -> {
                                    RichParagraphBlockRow(
                                        block = block,
                                        index = idx,
                                        isEditMode = isEditMode,
                                        isSelected = isSelected,
                                        onSelect = { selectedBlockId = block.id },
                                        onTextChange = { newText ->
                                            updateParagraph(block.id) { it.copy(text = newText) }
                                        },
                                        onToggleCheck = {
                                            updateParagraph(block.id) { it.copy(isChecked = !it.isChecked) }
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

                                is RichBlock.ImageBlock -> {
                                    RichImageBlockCard(imageBlock = block)
                                }
                            }
                        }

                        if (isEditMode) {
                            item(key = "add_block_footer") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    TextButton(onClick = {
                                        val newP = RichBlock.Paragraph(text = "")
                                        applyChange(docModel.copy(blocks = docModel.blocks + newP))
                                        selectedBlockId = newP.id
                                    }) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Paragraph")
                                    }
                                    TextButton(onClick = {
                                        val newCheck = RichBlock.Paragraph(text = "New task", style = ParagraphBlockStyle.CHECKLIST)
                                        applyChange(docModel.copy(blocks = docModel.blocks + newCheck))
                                        selectedBlockId = newCheck.id
                                    }) {
                                        Icon(Icons.Filled.CheckBox, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Checklist")
                                    }
                                    TextButton(onClick = {
                                        val newTable = RichBlock.Table(
                                            rows = listOf(
                                                listOf("Header 1", "Header 2", "Header 3"),
                                                listOf("Cell 1", "Cell 2", "Cell 3"),
                                                listOf("Cell 4", "Cell 5", "Cell 6")
                                            )
                                        )
                                        applyChange(docModel.copy(blocks = docModel.blocks + newTable))
                                        selectedBlockId = newTable.id
                                    }) {
                                        Icon(Icons.Filled.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Table")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Executive Rich Formatting Toolbar (visible in Edit Mode)
        AnimatedVisibility(visible = isEditMode) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rich_formatting_toolbar"),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    // Row A: Undo/Redo + Inline B/I/U/S + Font Size + Alignment + Delete Block
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val prev = undoStack.lastOrNull() ?: return@IconButton
                                redoStack = (redoStack + docModel).takeLast(30)
                                undoStack = undoStack.dropLast(1)
                                docModel = prev
                            },
                            enabled = undoStack.isNotEmpty()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                        }
                        IconButton(
                            onClick = {
                                val next = redoStack.lastOrNull() ?: return@IconButton
                                undoStack = (undoStack + docModel).takeLast(30)
                                redoStack = redoStack.dropLast(1)
                                docModel = next
                            },
                            enabled = redoStack.isNotEmpty()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                        }

                        if (selectedParagraph != null) {
                            FormatToggleChip("B", selectedParagraph.isBold, FontWeight.ExtraBold) {
                                updateParagraph(selectedParagraph.id) { it.copy(isBold = !it.isBold) }
                            }
                            FormatToggleChip("I", selectedParagraph.isItalic, FontWeight.Medium, isItalic = true) {
                                updateParagraph(selectedParagraph.id) { it.copy(isItalic = !it.isItalic) }
                            }
                            FormatToggleChip("U", selectedParagraph.isUnderline, FontWeight.Medium, underline = true) {
                                updateParagraph(selectedParagraph.id) { it.copy(isUnderline = !it.isUnderline) }
                            }
                            FormatToggleChip("S", selectedParagraph.isStrikethrough, FontWeight.Medium, strike = true) {
                                updateParagraph(selectedParagraph.id) { it.copy(isStrikethrough = !it.isStrikethrough) }
                            }
                            FormatToggleChip("A-", false, FontWeight.SemiBold) {
                                updateParagraph(selectedParagraph.id) {
                                    it.copy(fontSizeSp = (it.fontSizeSp - 2f).coerceAtLeast(10f))
                                }
                            }
                            FormatToggleChip("A+", false, FontWeight.SemiBold) {
                                updateParagraph(selectedParagraph.id) {
                                    it.copy(fontSizeSp = (it.fontSizeSp + 2f).coerceAtMost(32f))
                                }
                            }
                            IconButton(onClick = {
                                updateParagraph(selectedParagraph.id) { it.copy(alignment = RichTextAlign.LEFT) }
                            }) {
                                Icon(
                                    Icons.AutoMirrored.Filled.FormatAlignLeft,
                                    contentDescription = "Align Left",
                                    tint = if (selectedParagraph.alignment == RichTextAlign.LEFT) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                updateParagraph(selectedParagraph.id) { it.copy(alignment = RichTextAlign.CENTER) }
                            }) {
                                Icon(
                                    Icons.Filled.FormatAlignCenter,
                                    contentDescription = "Align Center",
                                    tint = if (selectedParagraph.alignment == RichTextAlign.CENTER) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                updateParagraph(selectedParagraph.id) { it.copy(alignment = RichTextAlign.RIGHT) }
                            }) {
                                Icon(
                                    Icons.AutoMirrored.Filled.FormatAlignRight,
                                    contentDescription = "Align Right",
                                    tint = if (selectedParagraph.alignment == RichTextAlign.RIGHT) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Text & Highlight Color Quick Swatches
                            val textSwatches = listOf(null to Color(0xFF0F172A), "#1D4ED8" to Color(0xFF1D4ED8), "#DC2626" to Color(0xFFDC2626), "#15803D" to Color(0xFF15803D))
                            textSwatches.forEach { (hex, color) ->
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .border(
                                            width = if (selectedParagraph.textColorHex == hex) 2.dp else 1.dp,
                                            color = if (selectedParagraph.textColorHex == hex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            updateParagraph(selectedParagraph.id) { it.copy(textColorHex = hex) }
                                        }
                                )
                            }
                            // Highlight toggle (Yellow)
                            val hlOn = selectedParagraph.highlightColorHex != null
                            FormatToggleChip("HL", hlOn, FontWeight.Bold) {
                                updateParagraph(selectedParagraph.id) {
                                    it.copy(highlightColorHex = if (hlOn) null else "#FEF08A")
                                }
                            }
                        }

                        if (selectedBlockId != null && docModel.blocks.size > 1) {
                            IconButton(onClick = {
                                val nextBlocks = docModel.blocks.filterNot { it.id == selectedBlockId }
                                applyChange(docModel.copy(blocks = nextBlocks))
                                selectedBlockId = nextBlocks.firstOrNull()?.id
                            }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete block", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    // Row B: Paragraph Styles (Title / H1 / H2 / H3 / Body / Bullet / Numbered / Checklist / Quote)
                    if (selectedParagraph != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ParagraphBlockStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = selectedParagraph.style == style,
                                    onClick = {
                                        updateParagraph(selectedParagraph.id) {
                                            it.copy(
                                                style = style,
                                                fontSizeSp = style.defaultFontSp,
                                                isBold = style in setOf(
                                                    ParagraphBlockStyle.TITLE,
                                                    ParagraphBlockStyle.HEADING_1,
                                                    ParagraphBlockStyle.HEADING_2,
                                                    ParagraphBlockStyle.HEADING_3
                                                ),
                                                isItalic = style == ParagraphBlockStyle.QUOTE
                                            )
                                        }
                                    },
                                    label = { Text(style.label, style = MaterialTheme.typography.labelSmall) }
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
private fun FormatToggleChip(
    label: String,
    active: Boolean,
    weight: FontWeight,
    isItalic: Boolean = false,
    underline: Boolean = false,
    strike: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            fontWeight = weight,
            fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = when {
                underline -> TextDecoration.Underline
                strike -> TextDecoration.LineThrough
                else -> TextDecoration.None
            },
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun RichParagraphBlockRow(
    block: RichBlock.Paragraph,
    index: Int,
    isEditMode: Boolean,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onTextChange: (String) -> Unit,
    onToggleCheck: () -> Unit
) {
    val textColor = parseHexColorOrNull(block.textColorHex) ?: MaterialTheme.colorScheme.onSurface
    val highlightBg = parseHexColorOrNull(block.highlightColorHex)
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
        lineHeight = (block.fontSizeSp * 1.42f).sp,
        fontWeight = if (block.isBold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (block.isItalic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = decoration,
        textAlign = textAlign
    )

    val containerMod = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .then(if (highlightBg != null) Modifier.background(highlightBg) else Modifier)
        .then(
            if (isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
            else Modifier
        )
        .clickable(enabled = isEditMode) { onSelect() }
        .padding(horizontal = 6.dp, vertical = 4.dp)

    Row(
        modifier = containerMod,
        verticalAlignment = Alignment.Top
    ) {
        when (block.style) {
            ParagraphBlockStyle.BULLET -> {
                Text("•  ", style = style.copy(fontWeight = FontWeight.Bold))
            }
            ParagraphBlockStyle.NUMBERED -> {
                Text("${index + 1}. ", style = style.copy(fontWeight = FontWeight.SemiBold))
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
            BasicTextField(
                value = block.text,
                onValueChange = {
                    onSelect()
                    onTextChange(it)
                },
                textStyle = style,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.weight(1f)
            )
        } else {
            Text(
                text = block.text.ifEmpty { " " },
                style = style,
                modifier = Modifier.weight(1f)
            )
        }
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
        Column(modifier = Modifier.fillMaxWidth()) {
            table.rows.forEachIndexed { rIdx, row ->
                val isHeader = rIdx == 0 && table.hasHeaderRow
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isHeader) MaterialTheme.colorScheme.surfaceContainerHighest
                            else Color.Transparent
                        )
                ) {
                    row.forEachIndexed { cIdx, cell ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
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
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Text(
                                    text = cell,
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
