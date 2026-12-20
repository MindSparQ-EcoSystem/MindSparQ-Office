package com.example.ui.screens

import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PresentToAll
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.model.DocumentFormat
import com.example.core.model.DocumentItem
import com.example.engine.office.ArchiveEntryInfo
import com.example.engine.office.SlideItemModel
import com.example.engine.office.SlideTextAlign
import com.example.engine.office.SlideVisualElement
import com.example.engine.office.SpreadsheetFormulaEngine
import com.example.engine.office.WorkbookModel
import com.example.engine.office.WorksheetModel
import com.example.ui.components.StatusPill
import com.example.ui.components.formatFileSize
import com.example.ui.interaction.SmartFilenameFormatter

/**
 * Interactive Multi-Sheet Spreadsheet & CSV Formula Editor
 * Supports live cell formulas (=SUM, =AVERAGE, =COUNT, =IF, =VLOOKUP, =MIN, =MAX, arithmetic),
 * Add Row/Col, Sort Column, Filter, Save CSV / Save XLSX copy (original preserved), and AI analysis.
 */
@Composable
fun SpreadsheetWorkspaceView(
    document: DocumentItem,
    initialWorkbook: WorkbookModel,
    onSaveCopyCsv: (DocumentItem, WorkbookModel) -> Unit,
    onSaveCopyXlsx: (DocumentItem, WorkbookModel) -> Unit,
    onAnalyzeWithAi: (DocumentItem, String) -> Unit,
    onShare: (DocumentItem) -> Unit,
    onBack: () -> Unit
) {
    var workbook by remember(document.id) { mutableStateOf(initialWorkbook) }
    var activeSheetIdx by remember(document.id) { mutableIntStateOf(0) }
    var selectedRow by remember { mutableIntStateOf(0) }
    var selectedCol by remember { mutableIntStateOf(0) }
    var filterText by remember { mutableStateOf("") }
    var showChartPreview by remember { mutableStateOf(false) }

    val sheet = workbook.sheets.getOrElse(activeSheetIdx) { workbook.sheets.first() }
    val rawCellVal = sheet.rows.getOrNull(selectedRow)?.getOrNull(selectedCol).orEmpty()
    val evaluatedVal = remember(sheet, selectedRow, selectedCol) {
        SpreadsheetFormulaEngine.evaluateCell(sheet, selectedRow, selectedCol)
    }
    var formulaDraft by remember(activeSheetIdx, selectedRow, selectedCol, rawCellVal) {
        mutableStateOf(rawCellVal)
    }

    fun updateSheet(transform: (WorksheetModel) -> WorksheetModel) {
        val updatedSheets = workbook.sheets.mapIndexed { idx, s ->
            if (idx == activeSheetIdx) transform(s) else s
        }
        workbook = workbook.copy(sheets = updatedSheets)
    }

    fun commitCell(newVal: String) {
        updateSheet { s ->
            val newRows = s.rows.mapIndexed { rIdx, row ->
                if (rIdx == selectedRow) {
                    row.mapIndexed { cIdx, old -> if (cIdx == selectedCol) newVal else old }
                } else row
            }
            s.copy(rows = newRows)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Compact Top Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("sheet_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = SmartFilenameFormatter.formatMiddleEllipsis(document.displayName, 26),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "${document.format.badge} · ${sheet.rowCount}×${sheet.colCount} · Formula Engine Active",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = { showChartPreview = !showChartPreview },
                    modifier = Modifier.testTag("sheet_chart_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.BarChart,
                        contentDescription = "Toggle Chart Preview",
                        tint = if (showChartPreview) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = { onAnalyzeWithAi(document, SpreadsheetFormulaEngine.serializeCsv(sheet)) }) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = "Analyze Sheet with AI")
                }
                IconButton(onClick = { onShare(document) }) {
                    Icon(Icons.Filled.Share, contentDescription = "Share")
                }
            }
        }

        // Quick Inline Bar Chart Preview (Phase C)
        if (showChartPreview) {
            val chartBars = remember(sheet) {
                val points = mutableListOf<Pair<String, Double>>()
                for (r in 1 until sheet.rows.size) {
                    val row = sheet.rows[r]
                    val label = row.firstOrNull()?.takeIf { it.isNotBlank() } ?: "Row ${r + 1}"
                    val numVal = row.drop(1).mapIndexedNotNull { idx, _ ->
                        SpreadsheetFormulaEngine.evaluateCell(sheet, r, idx + 1).toDoubleOrNull()
                    }.lastOrNull()
                    if (numVal != null && numVal.isFinite()) {
                        points.add(label.take(16) to numVal)
                    }
                    if (points.size >= 8) break
                }
                points
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("sheet_bar_chart_card"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Quick Chart Preview (${sheet.name})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (chartBars.isEmpty()) {
                        Text(
                            text = "Add numeric values in columns B+ to plot a live bar chart.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val maxAbs = chartBars.maxOf { kotlin.math.abs(it.second) }.coerceAtLeast(1.0)
                        chartBars.forEach { (label, value) ->
                            val frac = (kotlin.math.abs(value) / maxAbs).toFloat().coerceIn(0.05f, 1f)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    modifier = Modifier.width(86.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac)
                                            .height(14.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                                Text(
                                    text = "%.1f".format(value).removeSuffix(".0"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }

        // Formula Bar (fx)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(
                    text = "${SpreadsheetFormulaEngine.colIndexToLabel(selectedCol)}${selectedRow + 1}",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                OutlinedTextField(
                    value = formulaDraft,
                    onValueChange = { formulaDraft = it },
                    placeholder = { Text("Value or =SUM(B2:B6)", maxLines = 1) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_formula_input")
                )
                IconButton(
                    onClick = { commitCell(formulaDraft) },
                    modifier = Modifier.testTag("sheet_commit_cell_button")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = "Apply formula", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }

        // Toolbar Actions (Add Row, Add Col, Sort, Filter)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = false,
                    onClick = {
                        updateSheet { s -> s.copy(rows = s.rows + listOf(List(s.colCount) { "" })) }
                    },
                    label = { Text("+ Row") },
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
            item {
                FilterChip(
                    selected = false,
                    onClick = {
                        updateSheet { s -> s.copy(rows = s.rows.map { it + "" }) }
                    },
                    label = { Text("+ Col") },
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
            item {
                FilterChip(
                    selected = false,
                    onClick = {
                        updateSheet { s ->
                            if (s.rows.size <= 1) s
                            else {
                                val header = s.rows.first()
                                val sortedBody = s.rows.drop(1).sortedBy { row ->
                                    row.getOrNull(selectedCol).orEmpty().lowercase()
                                }
                                s.copy(rows = listOf(header) + sortedBody)
                            }
                        }
                    },
                    label = { Text("Sort ${SpreadsheetFormulaEngine.colIndexToLabel(selectedCol)}") },
                    leadingIcon = { Icon(Icons.Filled.SortByAlpha, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
            item {
                FilterChip(
                    selected = rawCellVal.startsWith("="),
                    onClick = {
                        val colLetter = SpreadsheetFormulaEngine.colIndexToLabel(selectedCol)
                        val endRow = (selectedRow).coerceAtLeast(1)
                        val sumFormula = "=SUM(${colLetter}1:${colLetter}$endRow)"
                        formulaDraft = sumFormula
                        commitCell(sumFormula)
                    },
                    label = { Text("AutoSum") }
                )
            }
        }

        if (rawCellVal.startsWith("=")) {
            Text(
                text = "Evaluated result: $evaluatedVal",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        // Scrollable Interactive Grid
        val hScroll = rememberScrollState()
        val visibleRows = remember(sheet.rows, filterText) {
            if (filterText.isBlank()) sheet.rows.mapIndexed { idx, row -> idx to row }
            else sheet.rows.mapIndexedNotNull { idx, row ->
                if (idx == 0 || row.any { it.contains(filterText, ignoreCase = true) }) idx to row else null
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 6.dp)
        ) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                // Column Header Row
                stickyHeader {
                    Row(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .horizontalScroll(hScroll)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .height(36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("#", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                        for (c in 0 until sheet.colCount) {
                            val isSelectedCol = c == selectedCol
                            Box(
                                modifier = Modifier
                                    .width(116.dp)
                                    .height(36.dp)
                                    .background(
                                        if (isSelectedCol) MaterialTheme.colorScheme.primaryContainer
                                        else Color.Transparent
                                    )
                                    .clickable { selectedCol = c },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = SpreadsheetFormulaEngine.colIndexToLabel(c),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelectedCol) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                }

                items(visibleRows, key = { it.first }) { (actualRowIdx, row) ->
                    Row(
                        modifier = Modifier
                            .horizontalScroll(hScroll)
                            .background(
                                if (actualRowIdx == 0) MaterialTheme.colorScheme.surfaceContainerLow
                                else MaterialTheme.colorScheme.surface
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .height(44.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${actualRowIdx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        row.forEachIndexed { cIdx, _ ->
                            val isSelected = actualRowIdx == selectedRow && cIdx == selectedCol
                            val displayValue = remember(sheet, actualRowIdx, cIdx) {
                                SpreadsheetFormulaEngine.evaluateCell(sheet, actualRowIdx, cIdx)
                            }
                            Surface(
                                modifier = Modifier
                                    .width(116.dp)
                                    .height(44.dp)
                                    .clickable {
                                        selectedRow = actualRowIdx
                                        selectedCol = cIdx
                                    },
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else Color.Transparent,
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 0.5.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = displayValue,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (actualRowIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Sheet Tabs + Safe Save Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (workbook.sheets.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(workbook.sheets) { idx, s ->
                            FilterChip(
                                selected = idx == activeSheetIdx,
                                onClick = {
                                    activeSheetIdx = idx
                                    selectedRow = 0
                                    selectedCol = 0
                                },
                                label = { Text(s.name) }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSaveCopyCsv(document, workbook) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sheet_save_csv_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save CSV", maxLines = 1)
                    }
                    Button(
                        onClick = { onSaveCopyXlsx(document, workbook) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sheet_save_xlsx_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save XLSX", maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * Interactive Presentation Slide Editor + Full-Screen Presenter Mode + Export Deck to PDF
 */
@Composable
fun SlidesWorkspaceView(
    document: DocumentItem,
    initialSlides: List<SlideItemModel>,
    onExportDeckPdf: (DocumentItem, List<SlideItemModel>) -> Unit,
    onSaveDeckPptx: (DocumentItem, List<SlideItemModel>) -> Unit = { _, _ -> },
    onAnalyzeWithAi: (DocumentItem, String) -> Unit,
    onShare: (DocumentItem) -> Unit,
    onBack: () -> Unit
) {
    var slides by remember(document.id) { mutableStateOf(initialSlides) }
    var currentIdx by remember(document.id) { mutableIntStateOf(0) }
    var isPresenterMode by remember { mutableStateOf(false) }
    var isEditMode by remember(document.id) { mutableStateOf(false) }

    val safeIdx = currentIdx.coerceIn(0, (slides.size - 1).coerceAtLeast(0))
    val activeSlide = slides.getOrElse(safeIdx) { SlideItemModel(1, "Slide 1", "") }

    fun updateActiveSlide(transform: (SlideItemModel) -> SlideItemModel) {
        slides = slides.mapIndexed { idx, s -> if (idx == safeIdx) transform(s) else s }
    }

    if (isPresenterMode) {
        // Distraction-Free Full-Screen WYSIWYG Presenter Mode
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0F1A))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Slide ${safeIdx + 1} / ${slides.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color(0xFF94A3B8)
                )
                OutlinedButton(onClick = { isPresenterMode = false }) {
                    Text("Exit Presenter", color = Color.White)
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                WysiwygSlideCanvas(
                    slide = activeSlide,
                    modifier = Modifier.fillMaxWidth()
                )
                if (activeSlide.speakerNotes.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF162033),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Speaker Notes", style = MaterialTheme.typography.labelMedium, color = Color(0xFF7CB2FF))
                            Spacer(Modifier.height(4.dp))
                            Text(activeSlide.speakerNotes, style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FilledTonalButton(
                    onClick = { if (safeIdx > 0) currentIdx = safeIdx - 1 },
                    enabled = safeIdx > 0
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous slide")
                    Text("Prev")
                }
                Button(
                    onClick = { if (safeIdx < slides.lastIndex) currentIdx = safeIdx + 1 },
                    enabled = safeIdx < slides.lastIndex
                ) {
                    Text("Next")
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next slide")
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Minimal Executive Top Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = SmartFilenameFormatter.formatMiddleEllipsis(document.displayName, 22),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "${document.format.badge} · Slide ${safeIdx + 1} / ${slides.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = { isEditMode = !isEditMode }) {
                    Icon(
                        imageVector = if (isEditMode) Icons.Filled.Check else Icons.Filled.Edit,
                        contentDescription = if (isEditMode) "Done Editing" else "Edit Slide Text",
                        tint = if (isEditMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = { onSaveDeckPptx(document, slides) },
                    modifier = Modifier.testTag("slides_save_pptx_button")
                ) {
                    Icon(Icons.Filled.Save, contentDescription = "Save PPTX Copy")
                }
                IconButton(onClick = { isPresenterMode = true }, modifier = Modifier.testTag("slides_presenter_button")) {
                    Icon(Icons.Filled.PresentToAll, contentDescription = "Presenter Mode")
                }
                IconButton(onClick = { onShare(document) }) {
                    Icon(Icons.Filled.Share, contentDescription = "Share")
                }
            }
        }

        // Main WYSIWYG Visual Slide Viewport (renders exact slide layout, backgrounds, images, tables & shapes)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 900.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WysiwygSlideCanvas(
                slide = activeSlide,
                modifier = Modifier.fillMaxWidth()
            )

            // Quick Prev / Next Navigation Bar right below the slide
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = { if (safeIdx > 0) currentIdx = safeIdx - 1 },
                    enabled = safeIdx > 0,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous slide")
                    Text("Prev")
                }
                Text(
                    text = "Slide ${safeIdx + 1} of ${slides.size}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = { if (safeIdx < slides.lastIndex) currentIdx = safeIdx + 1 },
                    enabled = safeIdx < slides.lastIndex,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Next")
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next slide")
                }
            }

            // Visual Slide Filmstrip Thumbnails
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                itemsIndexed(slides) { idx, slide ->
                    val isCurrent = idx == safeIdx
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(128.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = if (isCurrent) 2.dp else 1.dp,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { currentIdx = idx }
                            .padding(4.dp)
                    ) {
                        WysiwygSlideCanvas(
                            slide = slide,
                            modifier = Modifier.fillMaxWidth(),
                            isThumbnail = true
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "${idx + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                item {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .width(90.dp)
                            .height(82.dp)
                            .clickable {
                                val nextNum = slides.size + 1
                                slides = slides + SlideItemModel(nextNum, "Slide $nextNum", "")
                                currentIdx = slides.lastIndex
                                isEditMode = true
                            }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add Slide")
                            Text("Add", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // Speaker Notes Card (in View mode if notes exist)
            if (!isEditMode && activeSlide.speakerNotes.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Speaker Notes",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(activeSlide.speakerNotes, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // Edit Mode Controls (hidden by default so slides open cleanly as visual slides!)
            if (isEditMode) {
                OutlinedTextField(
                    value = activeSlide.title,
                    onValueChange = { newTitle ->
                        updateActiveSlide { it.copy(title = newTitle, visualElements = emptyList()) }
                    },
                    label = { Text("Slide Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = activeSlide.body,
                    onValueChange = { newBody ->
                        updateActiveSlide { it.copy(body = newBody, visualElements = emptyList()) }
                    },
                    label = { Text("Slide Content") },
                    minLines = 4,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = activeSlide.speakerNotes,
                    onValueChange = { notes -> updateActiveSlide { it.copy(speakerNotes = notes) } },
                    label = { Text("Speaker Notes") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                if (slides.size > 1) {
                    OutlinedButton(
                        onClick = {
                            slides = slides.filterIndexed { idx, _ -> idx != safeIdx }
                            currentIdx = (safeIdx - 1).coerceAtLeast(0)
                        }
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Remove Slide ${safeIdx + 1}")
                    }
                }
            }
        }

        // Bottom Export & AI Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val deckText = slides.joinToString("\n\n") { "Slide ${it.number}: ${it.title}\n${it.body}" }
                        onAnalyzeWithAi(document, deckText)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ask AI", maxLines = 1)
                }
                Button(
                    onClick = { onExportDeckPdf(document, slides) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("slides_export_pdf_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export PDF", maxLines = 1)
                }
            }
        }
    }
}

/**
 * True WYSIWYG PowerPoint Slide Canvas:
 * Renders the slide's actual aspect ratio, background color/image, and every positioned
 * shape, image, table, and formatted text run at its exact OOXML coordinates.
 */
@Composable
private fun WysiwygSlideCanvas(
    slide: SlideItemModel,
    modifier: Modifier = Modifier,
    isThumbnail: Boolean = false
) {
    val bgColor = parseSlideHexColor(slide.backgroundColorHex) ?: Color.White
    Surface(
        modifier = modifier.aspectRatio(slide.aspectRatio.coerceIn(1.2f, 2.2f)),
        shape = RoundedCornerShape(if (isThumbnail) 6.dp else 12.dp),
        color = bgColor,
        shadowElevation = if (isThumbnail) 1.dp else 4.dp,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val canvasW = maxWidth
            val canvasH = maxHeight
            // Scale PowerPoint points (based on 960pt widescreen canvas) proportionally to current viewport width
            val ptScale = (canvasW.value / 720f).coerceIn(0.14f, 1.8f)

            // 1. Slide Background Image (if present)
            slide.backgroundImageBytes?.let { bgBytes ->
                val bgBmp = remember(slide.number, bgBytes.size) {
                    runCatching { BitmapFactory.decodeByteArray(bgBytes, 0, bgBytes.size)?.asImageBitmap() }.getOrNull()
                }
                if (bgBmp != null) {
                    Image(
                        bitmap = bgBmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // 2. Render Exact Positioned Visual Elements (or clean proportional fallback for newly created slides)
            if (slide.visualElements.isNotEmpty()) {
                slide.visualElements.forEachIndexed { eIdx, el ->
                    val xDp = canvasW * el.leftFrac
                    val yDp = canvasH * el.topFrac
                    val wDp = canvasW * el.widthFrac
                    val hDp = canvasH * el.heightFrac

                    when (el) {
                        is SlideVisualElement.ImageBox -> {
                            val bmp = remember(slide.number, eIdx, el.imageBytes.size) {
                                runCatching { BitmapFactory.decodeByteArray(el.imageBytes, 0, el.imageBytes.size)?.asImageBitmap() }.getOrNull()
                            }
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "Slide visual image",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .offset(x = xDp, y = yDp)
                                        .width(wDp)
                                        .height(hDp)
                                )
                            }
                        }

                        is SlideVisualElement.TextShape -> {
                            val fillColor = parseSlideHexColor(el.fillColorHex)
                            val borderColor = parseSlideHexColor(el.borderColorHex)
                            val shapeRadius = if (el.isRounded) (8f * ptScale).dp else 2.dp
                            Box(
                                modifier = Modifier
                                    .offset(x = xDp, y = yDp)
                                    .width(wDp)
                                    .height(hDp)
                                    .clip(RoundedCornerShape(shapeRadius))
                                    .then(if (fillColor != null) Modifier.background(fillColor) else Modifier)
                                    .then(
                                        if (borderColor != null) Modifier.border(0.75.dp, borderColor, RoundedCornerShape(shapeRadius))
                                        else Modifier
                                    )
                                    .padding(horizontal = (6f * ptScale).dp, vertical = (3f * ptScale).dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy((2f * ptScale).dp)
                                ) {
                                    el.paragraphs.forEach { para ->
                                        val align = when (para.align) {
                                            SlideTextAlign.LEFT -> TextAlign.Start
                                            SlideTextAlign.CENTER -> TextAlign.Center
                                            SlideTextAlign.RIGHT -> TextAlign.End
                                            SlideTextAlign.JUSTIFY -> TextAlign.Justify
                                        }
                                        val scaledSp = (para.fontSizePt * ptScale).coerceIn(if (isThumbnail) 4f else 7.5f, 44f)
                                        val txtColor = parseSlideHexColor(para.colorHex) ?: Color(0xFF0F172A)
                                        Text(
                                            text = if (para.isBullet) "• ${para.text}" else para.text,
                                            color = txtColor,
                                            fontSize = scaledSp.sp,
                                            lineHeight = (scaledSp * 1.22f).sp,
                                            fontWeight = if (para.isBold) FontWeight.Bold else FontWeight.Normal,
                                            fontStyle = if (para.isItalic) FontStyle.Italic else FontStyle.Normal,
                                            textAlign = align,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }

                        is SlideVisualElement.TableBox -> {
                            val headerBg = parseSlideHexColor(el.headerBgHex) ?: Color(0xFF1E3A8A)
                            val cellSp = (11f * ptScale).coerceIn(if (isThumbnail) 3.5f else 6.5f, 16f)
                            Column(
                                modifier = Modifier
                                    .offset(x = xDp, y = yDp)
                                    .width(wDp)
                                    .height(hDp)
                                    .border(0.5.dp, Color(0xFFCBD5E1))
                            ) {
                                el.rows.forEachIndexed { rIdx, row ->
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .background(if (rIdx == 0) headerBg else if (rIdx % 2 == 1) Color.White else Color(0xFFF8FAFC))
                                    ) {
                                        row.forEach { cell ->
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxSize()
                                                    .border(0.35.dp, Color(0xFFCBD5E1))
                                                    .padding(horizontal = (3f * ptScale).dp, vertical = (1f * ptScale).dp),
                                                contentAlignment = Alignment.CenterStart
                                            ) {
                                                Text(
                                                    text = cell,
                                                    fontSize = cellSp.sp,
                                                    lineHeight = (cellSp * 1.15f).sp,
                                                    color = if (rIdx == 0) Color.White else Color(0xFF0F172A),
                                                    fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Clean visual fallback for newly added/edited slides without OOXML coordinates
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding((22f * ptScale).dp),
                    verticalArrangement = Arrangement.spacedBy((10f * ptScale).dp)
                ) {
                    Text(
                        text = slide.title.ifBlank { "Slide ${slide.number}" },
                        fontSize = (28f * ptScale).coerceIn(6f, 32f).sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (slide.body.isNotBlank()) {
                        Text(
                            text = slide.body,
                            fontSize = (16f * ptScale).coerceIn(4.5f, 20f).sp,
                            lineHeight = (22f * ptScale).coerceIn(6f, 26f).sp,
                            color = Color(0xFF334155),
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private fun parseSlideHexColor(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
}

/**
 * Zip-Slip-Safe Archive Browser & Extractor
 */
@Composable
fun ArchiveBrowserView(
    document: DocumentItem,
    entries: List<ArchiveEntryInfo>,
    onExtractAll: (DocumentItem) -> Unit,
    onShare: (DocumentItem) -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = SmartFilenameFormatter.formatMiddleEllipsis(document.displayName, 24),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "${entries.size} entry(s) · Zip-Slip Protected",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = { onShare(document) }) {
                    Icon(Icons.Filled.Share, contentDescription = "Share")
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(entries) { entry ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderZip,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (entry.isDirectory) "Folder" else formatFileSize(entry.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (document.format == DocumentFormat.ARCHIVE_ZIP) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Button(
                    onClick = { onExtractAll(document) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .testTag("archive_extract_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Unarchive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Extract Safely to Local Workspace")
                }
            }
        }
    }
}

/**
 * Native Media Preview Player (Audio MP3/WAV/M4A & Video MP4/WebM)
 */
@Composable
fun MediaPreviewView(
    document: DocumentItem,
    onTranscribeAudio: ((Uri) -> Unit)?,
    onShare: (DocumentItem) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isVideo = document.format == DocumentFormat.VIDEO_MP4 || document.format == DocumentFormat.VIDEO_WEBM
    var isPlaying by remember { mutableStateOf(false) }
    var mediaError by remember { mutableStateOf<String?>(null) }

    val audioPlayer = remember(document.uriString, isVideo) {
        if (!isVideo) {
            runCatching {
                MediaPlayer().apply {
                    setDataSource(context, Uri.parse(document.uriString))
                    prepare()
                    setOnCompletionListener { isPlaying = false }
                }
            }.onFailure { mediaError = it.localizedMessage }.getOrNull()
        } else null
    }

    DisposableEffect(audioPlayer) {
        onDispose {
            runCatching { audioPlayer?.stop(); audioPlayer?.release() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = SmartFilenameFormatter.formatMiddleEllipsis(document.displayName, 24),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "${document.format.displayName} · ${formatFileSize(document.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onShare(document) }) {
                    Icon(Icons.Filled.Share, contentDescription = "Share")
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isVideo) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoURI(Uri.parse(document.uriString))
                            setOnPreparedListener { mp ->
                                mp.isLooping = false
                                start()
                                isPlaying = true
                            }
                            setOnErrorListener { _, _, _ ->
                                mediaError = "Unable to play video codec on this device."
                                true
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .clip(RoundedCornerShape(18.dp))
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(document.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                        if (mediaError != null) {
                            Text(mediaError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        } else {
                            Button(
                                onClick = {
                                    audioPlayer?.let { p ->
                                        if (p.isPlaying) {
                                            p.pause()
                                            isPlaying = false
                                        } else {
                                            p.start()
                                            isPlaying = true
                                        }
                                    }
                                },
                                shape = CircleShape,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            if (onTranscribeAudio != null) {
                                FilledTonalButton(onClick = { onTranscribeAudio(Uri.parse(document.uriString)) }) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Transcribe Audio with AI")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
