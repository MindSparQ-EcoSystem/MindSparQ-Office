# MindSparQ Office — Phase 0 Architecture Baseline

**Baseline Commit:** `efc1c9fd56be06ad7a60cfb07166e34fd85cf927` (`main`)  
**Audit Date:** 2026-12-20  
**Module Layout:** Single Gradle module (`:app`)  
**Tech Stack:** Kotlin 2.4.21 · AGP 9.1.1 · Jetpack Compose (BOM `2026.06.01`) · Material 3 · Room 2.7.0 · SAF · Firebase BOM `35.1.0`

---

## 1. Current Package & Component Inventory

All production code currently lives under `app/src/main/java/com/example/` (with `namespace = "com.example"` and `applicationId = "com.aistudio.mindsparqoffice.vkmxqr"`).

| Layer | Key Files | LOC (notable) | Current Responsibility |
|---|---|---|---|
| **Entry & ViewModel** | `MainActivity.kt`, `ui/MindSparqViewModel.kt` | 840 / 1,290 | Navigation host, intent handling (`VIEW`/`SEND`), centralized UI & editor state |
| **Core Auth** | `core/auth/GoogleAuthManager.kt` | 195 | Google Sign-In via Credential Manager + Firebase Auth; supports local-first guest mode |
| **Core Brand & Update** | `core/brand/BrandConfig.kt`, `DistributionUpdateManager.kt` | — | Organization metadata, SHA-256 update verification |
| **Core Database** | `core/database/MindSparqDatabase.kt`, `Daos.kt`, `Entities.kt` | 277+ | Unencrypted Room v1 DB (`mindsparq_office.db`, `exportSchema = false`) storing documents, reading progress, bookmarks, settings, AI history |
| **Core Document Routing** | `core/document/FormatDetector.kt`, `UniversalDocumentRouter.kt`, `core/model/DocumentModels.kt` | — | Magic-byte + ZIP structure format detection; routes files to native/custom engines |
| **Core Storage** | `core/storage/SafDocumentManager.kt`, `LocalPdfGenerator.kt` | 369+ | Android SAF file I/O, deterministic URI IDs, non-destructive copy saves |
| **AI Engine** | `engine/ai/MindSparqAiEngine.kt`, `AiProviderRegistry.kt`, `AiProviderModels.kt`, `AppCheckInitializer.kt`, `VoiceRecorderController.kt` | 739+ (`AiProviderRegistry`) | Firebase AI Logic (Gemini 4 Hydrogen/Carbon), direct Gemini REST, OpenRouter, Keystore vault, voice recording |
| **Office Engines** | `engine/office/UniversalOfficeEngines.kt` | 1,162 | Custom DOCX/ODT/RTF text extraction & reconstruction, basic XLSX/CSV/ODS formula grid, PPTX text/notes inspection & PDF export |
| **PDF Engines** | `engine/pdf/AndroidPdfEngine.kt`, `PdfMarkupEngine.kt`, `PdfMarkupModels.kt`, `PdfToolsEngine.kt` | 261 / 134 | `PdfRenderer`-based viewing, bitmap-rasterized markup/merge/split |
| **UI Screens** | `HomeScreen`, `FilesScreen`, `PdfReaderScreen`, `UniversalWorkspaceScreen`, `AiOfficeScreen`, `DocumentInspectorScreen`, `SettingsScreen`, `AboutSupportScreen` | — | Compose Material 3 screens + Apple-inspired minimal light/dark themes |

---

## 2. Document Engine Fidelity Baseline

| Format Family | Current Implementation | Preserved on Round-Trip | Known Fidelity Gaps (Phase 2 Target) |
|---|---|---|---|
| **Word (`DOCX`, `ODT`, `RTF`)** | `DocxOdtRtfEngine` extracts plain text and rebuilds minimal OOXML paragraphs (`buildDocxBytes`) | Plain text, UTF-8 / Nepali Devanagari characters | Drops styles, tables, embedded images, headers/footers, page layout, comments, track changes |
| **Spreadsheet (`XLSX`, `ODS`, `CSV`)** | `SpreadsheetFormulaEngine` parses limited grid & evaluates basic formulas (`SUM`, `AVERAGE`, `MIN`, `MAX`, `IF`, `COUNT`, `VLOOKUP`, `INDEX`/`MATCH`) | Basic cell values & supported formulas in small sheets | Hard parse caps (XLSX: 250 rows × 40 cols; ODS: 200 rows); drops cell styles, charts, conditional formatting, pivot tables, data validation |
| **Presentation (`PPTX`, `ODP`)** | `PresentationDeckEngine` extracts slide text & speaker notes; exports text-based PDF | Text content and speaker notes | No native slide layout, shapes, images, themes, animations, or PPTX round-trip editing |
| **PDF** | `AndroidPdfEngine` + `PdfMarkupEngine` + `PdfToolsEngine` | Visual appearance of rendered pages | Markup, merge, and split rasterize pages to bitmaps — loses selectable/searchable text, vector graphics, hyperlinks, forms, and cryptographic signatures |

---

## 3. Structural Debt & Modularization Targets

1. **Monolithic UI/State Coordination**: `MindSparqViewModel.kt` (1,290 LOC) and `MainActivity.kt` (840 LOC) combine navigation, storage, AI orchestration, and document-editor state.
2. **Monolithic Office Engine**: `UniversalOfficeEngines.kt` (1,162 LOC) bundles Word, Spreadsheet, Presentation, and ZIP helper logic in one file without per-engine interfaces or DI boundaries.
3. **Database Schema Migrations**: `MindSparqDatabase` currently sets `exportSchema = false` at version `1`; schema export and explicit migration tests must be enabled before Phase 1 database encryption/changes.
4. **No Dependency Injection Framework**: Manual construction makes engine swapping (e.g., commercial/hybrid Office SDK adapters) and isolated unit testing harder.

---

## 4. Target Incremental Modularization Path (Phase 1+)

Without breaking existing working flows, extract clean boundaries in this order:
1. **Phase 1**: Security & Storage interfaces (`SecretVault`, `BoundedStreamReader`, encrypted DB factory, backup policy) + Gradle CI & package identity decision.
2. **Phase 2**: Engine adapter interfaces (`WordDocumentEngine`, `SpreadsheetEngine`, `PresentationEngine`, `PdfDocumentEngine`) backed by verified commercial/native engines.
3. **Phase 3**: Provider-independent `AiGateway` with structured edit operations, diff preview, and rollback.
