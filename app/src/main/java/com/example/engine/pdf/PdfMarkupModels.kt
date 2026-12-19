package com.example.engine.pdf

/**
 * Annotation & structural editing models for MindSparQ Office Direct PDF Markup.
 * All coordinates are normalized in [0f..1f] relative to the page width & height so
 * annotations stay crisp across any zoom level and export cleanly to PDF page units.
 */
enum class PdfMarkupTool(val label: String) {
    NONE("Read"),
    DRAW("Draw"),
    HIGHLIGHT("Highlight"),
    UNDERLINE("Underline"),
    STRIKETHROUGH("Strike"),
    TEXT("Text"),
    NOTE("Note"),
    SIGNATURE("Sign"),
    SHAPE("Shape"),
    ERASER("Erase")
}

data class NormalizedPoint(val x: Float, val y: Float)

sealed interface PdfAnnotation {
    val id: String
    val colorArgb: Int

    data class Stroke(
        override val id: String,
        val tool: PdfMarkupTool,
        val points: List<NormalizedPoint>,
        override val colorArgb: Int,
        val strokeWidthRatio: Float,
        val alpha: Float = 1f
    ) : PdfAnnotation

    data class TextBox(
        override val id: String,
        val x: Float,
        val y: Float,
        val text: String,
        override val colorArgb: Int,
        val fontSizeSp: Float = 14f
    ) : PdfAnnotation

    data class StickyNote(
        override val id: String,
        val x: Float,
        val y: Float,
        val note: String,
        override val colorArgb: Int = 0xFFF59E0B.toInt()
    ) : PdfAnnotation

    data class ShapeRect(
        override val id: String,
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        override val colorArgb: Int,
        val strokeWidthRatio: Float = 0.005f
    ) : PdfAnnotation

    data class Signature(
        override val id: String,
        val x: Float,
        val y: Float,
        val widthRatio: Float = 0.34f,
        val heightRatio: Float = 0.12f,
        val strokes: List<List<NormalizedPoint>>,
        override val colorArgb: Int = 0xFF0F172A.toInt()
    ) : PdfAnnotation
}

/**
 * Immutable snapshot of editable PDF markup & page structure for reliable Undo / Redo.
 */
data class PdfEditSnapshot(
    val annotationsByPage: Map<Int, List<PdfAnnotation>> = emptyMap(),
    val pageRotations: Map<Int, Int> = emptyMap(),
    val deletedPages: Set<Int> = emptySet(),
    val insertedBlankAfterPages: Set<Int> = emptySet()
)

data class PdfEditSessionState(
    val isEditMode: Boolean = false,
    val activeTool: PdfMarkupTool = PdfMarkupTool.DRAW,
    val activeColorArgb: Int = 0xFF1D4ED8.toInt(),
    val current: PdfEditSnapshot = PdfEditSnapshot(),
    val undoStack: List<PdfEditSnapshot> = emptyList(),
    val redoStack: List<PdfEditSnapshot> = emptyList(),
    val isExporting: Boolean = false
) {
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val hasUnsavedChanges: Boolean
        get() = current.annotationsByPage.values.any { it.isNotEmpty() } ||
            current.pageRotations.values.any { it % 360 != 0 } ||
            current.deletedPages.isNotEmpty() ||
            current.insertedBlankAfterPages.isNotEmpty()

    fun annotationsForPage(pageIndex: Int): List<PdfAnnotation> =
        current.annotationsByPage[pageIndex].orEmpty()

    fun rotationForPage(pageIndex: Int): Int =
        current.pageRotations[pageIndex] ?: 0

    fun addAnnotation(pageIndex: Int, annotation: PdfAnnotation): PdfEditSessionState {
        val existing = current.annotationsByPage[pageIndex].orEmpty()
        val updated = current.copy(
            annotationsByPage = current.annotationsByPage + (pageIndex to (existing + annotation))
        )
        return pushSnapshot(updated)
    }

    fun removeAnnotation(pageIndex: Int, annotationId: String): PdfEditSessionState {
        val existing = current.annotationsByPage[pageIndex].orEmpty()
        if (existing.none { it.id == annotationId }) return this
        val updated = current.copy(
            annotationsByPage = current.annotationsByPage + (pageIndex to existing.filterNot { it.id == annotationId })
        )
        return pushSnapshot(updated)
    }

    fun eraseLastOnPage(pageIndex: Int): PdfEditSessionState {
        val existing = current.annotationsByPage[pageIndex].orEmpty()
        if (existing.isEmpty()) return this
        val updated = current.copy(
            annotationsByPage = current.annotationsByPage + (pageIndex to existing.dropLast(1))
        )
        return pushSnapshot(updated)
    }

    fun rotatePage90(pageIndex: Int): PdfEditSessionState {
        val nextDeg = ((current.pageRotations[pageIndex] ?: 0) + 90) % 360
        val updated = current.copy(
            pageRotations = current.pageRotations + (pageIndex to nextDeg)
        )
        return pushSnapshot(updated)
    }

    fun toggleDeletePage(pageIndex: Int, totalPages: Int): PdfEditSessionState {
        val alreadyDeleted = pageIndex in current.deletedPages
        if (!alreadyDeleted && (totalPages - current.deletedPages.size) <= 1) {
            // Never allow deleting the last remaining page of a PDF
            return this
        }
        val nextSet = if (alreadyDeleted) current.deletedPages - pageIndex else current.deletedPages + pageIndex
        return pushSnapshot(current.copy(deletedPages = nextSet))
    }

    fun toggleInsertBlankAfter(pageIndex: Int): PdfEditSessionState {
        val nextSet = if (pageIndex in current.insertedBlankAfterPages) {
            current.insertedBlankAfterPages - pageIndex
        } else {
            current.insertedBlankAfterPages + pageIndex
        }
        return pushSnapshot(current.copy(insertedBlankAfterPages = nextSet))
    }

    fun undo(): PdfEditSessionState {
        if (undoStack.isEmpty()) return this
        val previous = undoStack.last()
        return copy(
            current = previous,
            undoStack = undoStack.dropLast(1),
            redoStack = (redoStack + current).takeLast(30)
        )
    }

    fun redo(): PdfEditSessionState {
        if (redoStack.isEmpty()) return this
        val next = redoStack.last()
        return copy(
            current = next,
            undoStack = (undoStack + current).takeLast(30),
            redoStack = redoStack.dropLast(1)
        )
    }

    private fun pushSnapshot(next: PdfEditSnapshot): PdfEditSessionState =
        copy(
            current = next,
            undoStack = (undoStack + current).takeLast(30),
            redoStack = emptyList()
        )
}
