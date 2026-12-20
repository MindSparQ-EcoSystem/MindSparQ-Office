package com.example.core.document

import com.example.core.model.DocumentEngine
import com.example.core.model.DocumentFormat
import com.example.core.model.DocumentRoutingResult
import com.example.core.model.DocumentSource
import com.example.core.model.EngineCapability
import com.example.core.model.RouteDestination

class NativePdfEngineDescriptor : DocumentEngine {
    override val id: String = "android-pdf-suite"
    override val engineName: String = "MindSparQ PDF Suite (Render · Edit · OCR · Merge/Split)"
    override val supportedFormats: Set<DocumentFormat> = setOf(DocumentFormat.PDF)

    override fun capabilitiesFor(document: DocumentSource): Set<EngineCapability> =
        if (document.format == DocumentFormat.PDF) {
            setOf(
                EngineCapability.READ,
                EngineCapability.ANNOTATE,
                EngineCapability.EDIT,
                EngineCapability.OCR,
                EngineCapability.EXPORT
            )
        } else {
            setOf(EngineCapability.UNSUPPORTED)
        }
}

class UniversalDocumentEditorDescriptor : DocumentEngine {
    override val id: String = "mindsparq-doc-code-editor"
    override val engineName: String = "MindSparQ Universal Document & Data Editor"
    override val supportedFormats: Set<DocumentFormat> = setOf(
        DocumentFormat.DOCX,
        DocumentFormat.DOC,
        DocumentFormat.ODT,
        DocumentFormat.RTF,
        DocumentFormat.TXT,
        DocumentFormat.MARKDOWN,
        DocumentFormat.HTML,
        DocumentFormat.LOG,
        DocumentFormat.JSON,
        DocumentFormat.XML,
        DocumentFormat.YAML,
        DocumentFormat.SQL
    )

    override fun capabilitiesFor(document: DocumentSource): Set<EngineCapability> =
        if (document.format in supportedFormats) {
            setOf(EngineCapability.READ, EngineCapability.EDIT, EngineCapability.CONVERT, EngineCapability.EXPORT)
        } else {
            setOf(EngineCapability.UNSUPPORTED)
        }
}

class UniversalSpreadsheetEngineDescriptor : DocumentEngine {
    override val id: String = "mindsparq-sheet-engine"
    override val engineName: String = "MindSparQ Spreadsheet & Formula Engine"
    override val supportedFormats: Set<DocumentFormat> = setOf(
        DocumentFormat.XLSX,
        DocumentFormat.XLSM,
        DocumentFormat.XLS,
        DocumentFormat.ODS,
        DocumentFormat.CSV,
        DocumentFormat.TSV,
        DocumentFormat.SAV
    )

    override fun capabilitiesFor(document: DocumentSource): Set<EngineCapability> =
        if (document.format in supportedFormats) {
            setOf(EngineCapability.READ, EngineCapability.EDIT, EngineCapability.CONVERT, EngineCapability.EXPORT)
        } else {
            setOf(EngineCapability.UNSUPPORTED)
        }
}

class UniversalSlidesEngineDescriptor : DocumentEngine {
    override val id: String = "mindsparq-slides-engine"
    override val engineName: String = "MindSparQ Slide Deck & Presenter Engine"
    override val supportedFormats: Set<DocumentFormat> = setOf(
        DocumentFormat.PPTX,
        DocumentFormat.PPSX,
        DocumentFormat.PPT,
        DocumentFormat.ODP
    )

    override fun capabilitiesFor(document: DocumentSource): Set<EngineCapability> =
        if (document.format in supportedFormats) {
            setOf(EngineCapability.READ, EngineCapability.EDIT, EngineCapability.EXPORT)
        } else {
            setOf(EngineCapability.UNSUPPORTED)
        }
}

class NativeImageEngineDescriptor : DocumentEngine {
    override val id: String = "mindsparq-image-studio"
    override val engineName: String = "MindSparQ Image Studio & Vision OCR"
    override val supportedFormats: Set<DocumentFormat> = setOf(
        DocumentFormat.IMAGE_PNG,
        DocumentFormat.IMAGE_JPEG,
        DocumentFormat.IMAGE_WEBP,
        DocumentFormat.IMAGE_GIF,
        DocumentFormat.IMAGE_BMP
    )

    override fun capabilitiesFor(document: DocumentSource): Set<EngineCapability> =
        if (document.format in supportedFormats) {
            setOf(
                EngineCapability.READ,
                EngineCapability.EDIT,
                EngineCapability.OCR,
                EngineCapability.CONVERT,
                EngineCapability.EXPORT
            )
        } else {
            setOf(EngineCapability.UNSUPPORTED)
        }
}

class UniversalMediaEngineDescriptor : DocumentEngine {
    override val id: String = "mindsparq-media-player"
    override val engineName: String = "MindSparQ Media Preview Player"
    override val supportedFormats: Set<DocumentFormat> = setOf(
        DocumentFormat.AUDIO_MP3,
        DocumentFormat.AUDIO_WAV,
        DocumentFormat.AUDIO_M4A,
        DocumentFormat.VIDEO_MP4,
        DocumentFormat.VIDEO_WEBM
    )

    override fun capabilitiesFor(document: DocumentSource): Set<EngineCapability> =
        if (document.format in supportedFormats) {
            setOf(EngineCapability.READ)
        } else {
            setOf(EngineCapability.UNSUPPORTED)
        }
}

class UniversalArchiveEngineDescriptor : DocumentEngine {
    override val id: String = "mindsparq-archive-browser"
    override val engineName: String = "MindSparQ Safe Archive Browser"
    override val supportedFormats: Set<DocumentFormat> = setOf(
        DocumentFormat.ARCHIVE_ZIP,
        DocumentFormat.ARCHIVE_GZ
    )

    override fun capabilitiesFor(document: DocumentSource): Set<EngineCapability> =
        if (document.format in supportedFormats) {
            setOf(EngineCapability.READ, EngineCapability.EXPORT)
        } else {
            setOf(EngineCapability.UNSUPPORTED)
        }
}

class LegacyOfficeExternalDescriptor : DocumentEngine {
    override val id: String = "legacy-office-inspector"
    override val engineName: String = "Legacy Binary Inspector (Safe Handoff)"
    override val supportedFormats: Set<DocumentFormat> = setOf(
        DocumentFormat.EPUB
    )

    override fun capabilitiesFor(document: DocumentSource): Set<EngineCapability> =
        if (document.format in supportedFormats) {
            setOf(EngineCapability.EXPORT)
        } else {
            setOf(EngineCapability.UNSUPPORTED)
        }
}

/**
 * Universal Document Router — maps every verified file signature to its real in-app
 * editing or inspection engine while preserving original files read-only.
 */
class UniversalDocumentRouter(
    private val engines: List<DocumentEngine> = listOf(
        NativePdfEngineDescriptor(),
        UniversalDocumentEditorDescriptor(),
        UniversalSpreadsheetEngineDescriptor(),
        UniversalSlidesEngineDescriptor(),
        NativeImageEngineDescriptor(),
        UniversalMediaEngineDescriptor(),
        UniversalArchiveEngineDescriptor(),
        LegacyOfficeExternalDescriptor()
    )
) {
    fun route(source: DocumentSource): DocumentRoutingResult {
        val matched = engines.firstOrNull { source.format in it.supportedFormats }
            ?: return DocumentRoutingResult(
                engineId = "external-handoff",
                engineName = "External System Handler",
                destination = RouteDestination.OFFICE_INSPECTOR_EXTERNAL,
                capabilities = setOf(EngineCapability.UNSUPPORTED),
                statusNote = "Unrecognized binary format. Inspect metadata or open with a compatible installed app."
            )

        val caps = matched.capabilitiesFor(source)
        val destination = when (matched.id) {
            "android-pdf-suite" -> RouteDestination.NATIVE_PDF_READER
            "mindsparq-doc-code-editor" -> RouteDestination.NATIVE_TEXT_READER
            "mindsparq-sheet-engine" -> RouteDestination.UNIVERSAL_SPREADSHEET_EDITOR
            "mindsparq-slides-engine" -> RouteDestination.UNIVERSAL_SLIDES_EDITOR
            "mindsparq-image-studio" -> RouteDestination.NATIVE_IMAGE_VIEWER
            "mindsparq-media-player" -> RouteDestination.UNIVERSAL_MEDIA_PLAYER
            "mindsparq-archive-browser" -> RouteDestination.UNIVERSAL_ARCHIVE_BROWSER
            else -> RouteDestination.OFFICE_INSPECTOR_EXTERNAL
        }

        val note = when (destination) {
            RouteDestination.NATIVE_PDF_READER ->
                "Native PDF rendering, direct markup editing, page ops, OCR, merge/split, and atomic export."
            RouteDestination.NATIVE_TEXT_READER ->
                "In-app DOCX/ODT/RTF/Markdown/Code editor with Find & Replace, validation, Save Copy, and PDF export."
            RouteDestination.UNIVERSAL_SPREADSHEET_EDITOR ->
                "Interactive multi-sheet grid with live formula evaluation (SUM, AVERAGE, IF, VLOOKUP), sort/filter, and CSV/XLSX export."
            RouteDestination.UNIVERSAL_SLIDES_EDITOR ->
                "Interactive PPTX/ODP slide editor with speaker notes, Presenter Mode, and PDF deck export."
            RouteDestination.NATIVE_IMAGE_VIEWER ->
                "Pinch-zoom image viewer with rotate/filter editing, Vision OCR (EN & नेपाली), and PDF conversion."
            RouteDestination.UNIVERSAL_MEDIA_PLAYER ->
                "Native audio/video playback preview and metadata inspection."
            RouteDestination.UNIVERSAL_ARCHIVE_BROWSER ->
                "Inspect archive entries and safely extract files with Zip-Slip path protection."
            RouteDestination.OFFICE_INSPECTOR_EXTERNAL ->
                "Legacy OLE2/binary format verified. Open in a compatible external app while preserving the original file untouched."
        }

        return DocumentRoutingResult(
            engineId = matched.id,
            engineName = matched.engineName,
            destination = destination,
            capabilities = caps,
            statusNote = note
        )
    }
}
