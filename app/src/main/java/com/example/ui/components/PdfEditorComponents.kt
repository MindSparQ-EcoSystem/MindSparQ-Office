package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.model.DocumentItem
import com.example.engine.pdf.NormalizedPoint
import com.example.engine.pdf.PdfAnnotation
import com.example.engine.pdf.PdfEditSessionState
import com.example.engine.pdf.PdfMarkupTool

val MARKUP_COLOR_PALETTE = listOf(
    0xFF0F172A.toInt() to "Ink Slate",
    0xFF1D4ED8.toInt() to "Sapphire",
    0xFFDC2626.toInt() to "Crimson",
    0xFF059669.toInt() to "Emerald",
    0xFFFACC15.toInt() to "Highlight Yellow"
)

/**
 * Real-time interactive annotation canvas layered cleanly atop a rendered PDF page.
 * Renders saved markup at any zoom level and captures live strokes/shapes/placements in Edit Mode.
 */
@Composable
fun PdfAnnotationOverlay(
    annotations: List<PdfAnnotation>,
    isEditMode: Boolean,
    activeTool: PdfMarkupTool,
    activeColorArgb: Int,
    onAddStroke: (PdfAnnotation.Stroke) -> Unit,
    onAddShape: (PdfAnnotation.ShapeRect) -> Unit,
    onRequestTextAt: (NormalizedPoint) -> Unit,
    onRequestNoteAt: (NormalizedPoint) -> Unit,
    onRequestSignatureAt: (NormalizedPoint) -> Unit,
    onEraseLast: () -> Unit,
    modifier: Modifier = Modifier
) {
    var livePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var liveRectStart by remember { mutableStateOf<NormalizedPoint?>(null) }
    var liveRectEnd by remember { mutableStateOf<NormalizedPoint?>(null) }

    val dragModifier = if (isEditMode && activeTool in setOf(
            PdfMarkupTool.DRAW,
            PdfMarkupTool.HIGHLIGHT,
            PdfMarkupTool.UNDERLINE,
            PdfMarkupTool.STRIKETHROUGH,
            PdfMarkupTool.SHAPE
        )
    ) {
        Modifier.pointerInput(activeTool, activeColorArgb) {
            detectDragGestures(
                onDragStart = { start ->
                    val norm = NormalizedPoint(
                        (start.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                        (start.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    )
                    if (activeTool == PdfMarkupTool.SHAPE) {
                        liveRectStart = norm
                        liveRectEnd = norm
                    } else {
                        livePoints = listOf(norm)
                    }
                },
                onDrag = { change, _ ->
                    change.consume()
                    val pos = change.position
                    val norm = NormalizedPoint(
                        (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                        (pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    )
                    when (activeTool) {
                        PdfMarkupTool.SHAPE -> liveRectEnd = norm
                        PdfMarkupTool.UNDERLINE, PdfMarkupTool.STRIKETHROUGH -> {
                            val first = livePoints.firstOrNull() ?: norm
                            livePoints = listOf(first, NormalizedPoint(norm.x, first.y))
                        }
                        else -> livePoints = livePoints + norm
                    }
                },
                onDragEnd = {
                    if (activeTool == PdfMarkupTool.SHAPE) {
                        val s = liveRectStart
                        val e = liveRectEnd
                        if (s != null && e != null) {
                            onAddShape(
                                PdfAnnotation.ShapeRect(
                                    id = "shape_${System.currentTimeMillis()}",
                                    startX = s.x,
                                    startY = s.y,
                                    endX = e.x,
                                    endY = e.y,
                                    colorArgb = activeColorArgb
                                )
                            )
                        }
                        liveRectStart = null
                        liveRectEnd = null
                    } else if (livePoints.size >= 2) {
                        val (strokeRatio, alpha) = when (activeTool) {
                            PdfMarkupTool.HIGHLIGHT -> 0.028f to 0.36f
                            PdfMarkupTool.UNDERLINE -> 0.005f to 0.95f
                            PdfMarkupTool.STRIKETHROUGH -> 0.005f to 0.90f
                            else -> 0.006f to 1f
                        }
                        onAddStroke(
                            PdfAnnotation.Stroke(
                                id = "stroke_${System.currentTimeMillis()}",
                                tool = activeTool,
                                points = livePoints,
                                colorArgb = activeColorArgb,
                                strokeWidthRatio = strokeRatio,
                                alpha = alpha
                            )
                        )
                        livePoints = emptyList()
                    } else {
                        livePoints = emptyList()
                    }
                },
                onDragCancel = {
                    livePoints = emptyList()
                    liveRectStart = null
                    liveRectEnd = null
                }
            )
        }
    } else {
        Modifier
    }

    val tapPlacementModifier = if (isEditMode && activeTool in setOf(
            PdfMarkupTool.TEXT,
            PdfMarkupTool.NOTE,
            PdfMarkupTool.SIGNATURE,
            PdfMarkupTool.ERASER
        )
    ) {
        Modifier.pointerInput(activeTool) {
            detectTapGestures { tap ->
                val norm = NormalizedPoint(
                    (tap.x / size.width.coerceAtLeast(1)).coerceIn(0.04f, 0.85f),
                    (tap.y / size.height.coerceAtLeast(1)).coerceIn(0.04f, 0.88f)
                )
                when (activeTool) {
                    PdfMarkupTool.TEXT -> onRequestTextAt(norm)
                    PdfMarkupTool.NOTE -> onRequestNoteAt(norm)
                    PdfMarkupTool.SIGNATURE -> onRequestSignatureAt(norm)
                    PdfMarkupTool.ERASER -> onEraseLast()
                    else -> Unit
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(dragModifier)
            .then(tapPlacementModifier)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Draw persisted annotations
            annotations.forEach { ann ->
                when (ann) {
                    is PdfAnnotation.Stroke -> {
                        if (ann.points.size >= 2) {
                            val path = Path().apply {
                                moveTo(ann.points.first().x * w, ann.points.first().y * h)
                                for (i in 1 until ann.points.size) {
                                    lineTo(ann.points[i].x * w, ann.points[i].y * h)
                                }
                            }
                            drawPath(
                                path = path,
                                color = Color(ann.colorArgb).copy(alpha = ann.alpha),
                                style = Stroke(
                                    width = (ann.strokeWidthRatio * w).coerceAtLeast(3f),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }

                    is PdfAnnotation.ShapeRect -> {
                        val left = minOf(ann.startX, ann.endX) * w
                        val top = minOf(ann.startY, ann.endY) * h
                        val right = maxOf(ann.startX, ann.endX) * w
                        val bottom = maxOf(ann.startY, ann.endY) * h
                        drawRoundRect(
                            color = Color(ann.colorArgb),
                            topLeft = Offset(left, top),
                            size = Size((right - left).coerceAtLeast(4f), (bottom - top).coerceAtLeast(4f)),
                            cornerRadius = CornerRadius(6f, 6f),
                            style = Stroke(width = (ann.strokeWidthRatio * w).coerceAtLeast(3f))
                        )
                    }

                    is PdfAnnotation.Signature -> {
                        val ox = ann.x * w
                        val oy = ann.y * h
                        val bw = ann.widthRatio * w
                        val bh = ann.heightRatio * h
                        ann.strokes.forEach { stroke ->
                            if (stroke.size >= 2) {
                                val path = Path().apply {
                                    moveTo(ox + stroke.first().x * bw, oy + stroke.first().y * bh)
                                    for (i in 1 until stroke.size) {
                                        lineTo(ox + stroke[i].x * bw, oy + stroke[i].y * bh)
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = Color(ann.colorArgb),
                                    style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }

                    is PdfAnnotation.TextBox, is PdfAnnotation.StickyNote -> Unit
                }
            }

            // Draw live in-progress stroke
            if (livePoints.size >= 2) {
                val path = Path().apply {
                    moveTo(livePoints.first().x * w, livePoints.first().y * h)
                    for (i in 1 until livePoints.size) {
                        lineTo(livePoints[i].x * w, livePoints[i].y * h)
                    }
                }
                val (ratio, alpha) = if (activeTool == PdfMarkupTool.HIGHLIGHT) 0.028f to 0.36f else 0.006f to 1f
                drawPath(
                    path = path,
                    color = Color(activeColorArgb).copy(alpha = alpha),
                    style = Stroke(
                        width = (ratio * w).coerceAtLeast(3f),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            // Draw live in-progress shape
            val rs = liveRectStart
            val re = liveRectEnd
            if (rs != null && re != null) {
                val left = minOf(rs.x, re.x) * w
                val top = minOf(rs.y, re.y) * h
                val right = maxOf(rs.x, re.x) * w
                val bottom = maxOf(rs.y, re.y) * h
                drawRoundRect(
                    color = Color(activeColorArgb),
                    topLeft = Offset(left, top),
                    size = Size((right - left).coerceAtLeast(4f), (bottom - top).coerceAtLeast(4f)),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = 4f)
                )
            }
        }

        // Overlay composable TextBox and StickyNote annotations cleanly with Nepali/English typography
        annotations.forEachIndexed { idx, ann ->
            when (ann) {
                is PdfAnnotation.TextBox -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = (ann.x * 260f).dp.coerceIn(8.dp, 220.dp),
                                top = (ann.y * 360f).dp.coerceIn(8.dp, 320.dp)
                            )
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color.White.copy(alpha = 0.88f),
                            border = BorderStroke(1.dp, Color(ann.colorArgb).copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = ann.text,
                                color = Color(ann.colorArgb),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                is PdfAnnotation.StickyNote -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = (ann.x * 250f).dp.coerceIn(8.dp, 210.dp),
                                top = (ann.y * 350f).dp.coerceIn(8.dp, 310.dp)
                            )
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFFEF3C7),
                            border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                            shadowElevation = 2.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.StickyNote2,
                                    contentDescription = null,
                                    tint = Color(0xFFB45309),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "#${idx + 1} ${ann.note}",
                                    color = Color(0xFF78350F),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }

                else -> Unit
            }
        }
    }
}

/**
 * Compact Direct PDF Editing Toolbar docked cleanly at the bottom of the PDF viewer.
 */
@Composable
fun PdfDirectEditToolbar(
    editState: PdfEditSessionState,
    currentPage: Int,
    totalPages: Int,
    onSelectTool: (PdfMarkupTool) -> Unit,
    onSelectColor: (Int) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onRotatePage: () -> Unit,
    onToggleInsertBlank: () -> Unit,
    onToggleDeletePage: () -> Unit,
    onSaveAsPdf: () -> Unit,
    onDoneEditing: () -> Unit,
    modifier: Modifier = Modifier
) {
    val toolItems = listOf(
        Triple(PdfMarkupTool.DRAW, Icons.Filled.Draw, "Draw"),
        Triple(PdfMarkupTool.HIGHLIGHT, Icons.Filled.BorderColor, "Highlight"),
        Triple(PdfMarkupTool.UNDERLINE, Icons.Filled.FormatUnderlined, "Underline"),
        Triple(PdfMarkupTool.STRIKETHROUGH, Icons.Filled.FormatStrikethrough, "Strike"),
        Triple(PdfMarkupTool.TEXT, Icons.Filled.TextFields, "Text"),
        Triple(PdfMarkupTool.NOTE, Icons.Filled.StickyNote2, "Note"),
        Triple(PdfMarkupTool.SIGNATURE, Icons.Filled.Edit, "Sign"),
        Triple(PdfMarkupTool.SHAPE, Icons.Filled.CropSquare, "Shape"),
        Triple(PdfMarkupTool.ERASER, Icons.Filled.AutoFixNormal, "Erase")
    )

    val isCurrentDeleted = currentPage in editState.current.deletedPages
    val hasBlankAfter = currentPage in editState.current.insertedBlankAfterPages

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
        tonalElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top edit action strip: Undo, Redo, Rotate, Insert Blank, Delete Page, Save As, Done
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onUndo,
                        enabled = editState.canUndo,
                        modifier = Modifier.testTag("pdf_edit_undo")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                    IconButton(
                        onClick = onRedo,
                        enabled = editState.canRedo,
                        modifier = Modifier.testTag("pdf_edit_redo")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                    }
                    IconButton(
                        onClick = onRotatePage,
                        modifier = Modifier.testTag("pdf_edit_rotate")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate Page 90°")
                    }
                    IconButton(
                        onClick = onToggleInsertBlank,
                        modifier = Modifier.testTag("pdf_edit_insert_blank")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddBox,
                            contentDescription = "Insert Blank Page After",
                            tint = if (hasBlankAfter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onToggleDeletePage,
                        enabled = totalPages > 1 || isCurrentDeleted,
                        modifier = Modifier.testTag("pdf_edit_delete_page")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = if (isCurrentDeleted) "Restore Page" else "Mark Page Excluded",
                            tint = if (isCurrentDeleted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onSaveAsPdf,
                        enabled = !editState.isExporting,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("pdf_edit_save_as_button")
                    ) {
                        if (editState.isExporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Filled.SaveAs, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("Save PDF", style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(
                        onClick = onDoneEditing,
                        modifier = Modifier.testTag("pdf_edit_done_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = "Done Editing")
                    }
                }
            }

            // Tool selector strip
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(toolItems) { (tool, icon, label) ->
                    FilterChip(
                        selected = editState.activeTool == tool,
                        onClick = { onSelectTool(tool) },
                        leadingIcon = {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.testTag("pdf_tool_${tool.name.lowercase()}")
                    )
                }
            }

            // Ink & highlight color swatches + honest hint
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    MARKUP_COLOR_PALETTE.forEach { (argb, name) ->
                        val selected = editState.activeColorArgb == argb
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = CircleShape
                                )
                                .clickable { onSelectColor(argb) }
                                .testTag("pdf_color_${name.lowercase().replace(' ', '_')}")
                        )
                    }
                }
                Text(
                    text = when (editState.activeTool) {
                        PdfMarkupTool.TEXT -> "Tap page to add text"
                        PdfMarkupTool.NOTE -> "Tap page to pin note"
                        PdfMarkupTool.SIGNATURE -> "Tap page to sign"
                        PdfMarkupTool.ERASER -> "Tap page to erase last"
                        else -> "Markup layer · Original preserved"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onConfirmSignature: (List<List<NormalizedPoint>>) -> Unit
) {
    val strokes = remember { mutableStateListOf<List<NormalizedPoint>>() }
    var activeStroke by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Electronic Signature") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Draw your signature below. It will be placed cleanly onto the active PDF page.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        activeStroke = listOf(
                                            NormalizedPoint(
                                                (start.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                                (start.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            )
                                        )
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        activeStroke = activeStroke + NormalizedPoint(
                                            (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                            (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        )
                                    },
                                    onDragEnd = {
                                        if (activeStroke.size >= 2) {
                                            strokes.add(activeStroke)
                                        }
                                        activeStroke = emptyList()
                                    }
                                )
                            }
                    ) {
                        val allStrokes = strokes + listOf(activeStroke)
                        allStrokes.forEach { pts ->
                            if (pts.size >= 2) {
                                val path = Path().apply {
                                    moveTo(pts.first().x * size.width, pts.first().y * size.height)
                                    for (i in 1 until pts.size) {
                                        lineTo(pts[i].x * size.width, pts[i].y * size.height)
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = Color(0xFF0F172A),
                                    style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmSignature(strokes.toList()) },
                enabled = strokes.isNotEmpty()
            ) {
                Text("Place Signature")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { strokes.clear() }) { Text("Clear") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun AddMarkupTextDialog(
    title: String,
    placeholder: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                placeholder = { Text(placeholder) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(value.trim()) },
                enabled = value.isNotBlank()
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun FullFilenameDialog(
    document: DocumentItem,
    currentPage: Int,
    totalPages: Int,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Document Details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = document.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                HorizontalDivider()
                Text(
                    text = "Format: ${document.format.displayName} (${document.mimeType})",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Size: ${formatFileSize(document.sizeBytes)} · Modified: ${formatShortDate(document.lastModified)}",
                    style = MaterialTheme.typography.bodySmall
                )
                if (totalPages > 0) {
                    Text(
                        text = "Position: Page ${currentPage + 1} of $totalPages",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (document.signatureDetail.isNotBlank()) {
                    Text(
                        text = document.signatureDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun PdfLongPressActionsContent(
    pageIndex: Int,
    onEnterEditMode: () -> Unit,
    onAddNote: () -> Unit,
    onAskAiSummarize: () -> Unit,
    onAskAiTranslateNepali: () -> Unit,
    onRotatePage: () -> Unit,
    onBookmarkPage: () -> Unit,
    onShare: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 20.dp)
    ) {
        Text(
            text = "Page ${pageIndex + 1} Quick Actions",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
        )
        HorizontalDivider(modifier = Modifier.padding(bottom = 4.dp))
        QuickActionRow(Icons.Filled.Edit, "Direct Edit & Markup Page", onEnterEditMode)
        QuickActionRow(Icons.Filled.NoteAdd, "Add Sticky Note on Page ${pageIndex + 1}", onAddNote)
        QuickActionRow(Icons.Filled.AutoAwesome, "Explain & Summarize with Gemini AI", onAskAiSummarize)
        QuickActionRow(Icons.Filled.Translate, "Translate Page to नेपाली (Nepali)", onAskAiTranslateNepali)
        QuickActionRow(Icons.AutoMirrored.Filled.RotateRight, "Rotate Page 90°", onRotatePage)
        QuickActionRow(Icons.Filled.BookmarkAdd, "Bookmark Page ${pageIndex + 1}", onBookmarkPage)
        QuickActionRow(Icons.Filled.Share, "Share Document", onShare)
    }
}

@Composable
private fun QuickActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick)
    )
}
