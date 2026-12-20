# MindSparQ Office

> **One App. All Documents. Intelligent Productivity.**

MindSparQ Office is a local-first, privacy-focused native Android productivity application built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room**, and **Android Storage Access Framework (SAF)**, designed to unify PDF, Word, Spreadsheet, Presentation, and multi-provider AI workflows inside a single workspace.

---

## Current Engineering Status

- **Phase 0 (Technical Audit & Build Baseline):** Active — establishing reproducible builds, automated CI, security threat modeling, dependency/font licensing inventory, and document fidelity baselines.
- **Phase 1 (Security & Foundation):** Planned next — Keystore fail-closed API vault (`SEC-001`), encrypted Room DB (`SEC-002`), hardened Android backup rules (`SEC-003`), bounded ZIP/XML/audio stream parsing (`SEC-004`), and production identity/release hardening (`REL-001`).

See [`docs/release/PHASE_0_BASELINE_REPORT.md`](docs/release/PHASE_0_BASELINE_REPORT.md) for verified build, test, lint, and readiness metrics.

---

## Key Capabilities (Current Baseline)

- **Local-First Document Workspace**: Opens and manages local files via Android SAF with deterministic document IDs, reading progress, bookmarks, and non-destructive copy saves.
- **Universal Format Detection & Routing**: Magic-byte + ZIP structure verification for PDF, DOCX/ODT/RTF, XLSX/ODS/CSV, PPTX/ODP, Markdown, HTML, JSON, XML, images, audio, video, and ZIP archives.
- **PDF Viewing & Tools**: Native `PdfRenderer` viewer with markup annotations, rotation, blank page insertion, delete protection, merge, and split. *(Note: current markup/merge/split rasterize pages; vector/text-preserving PDF editing is scheduled for Phase 2.)*
- **Multi-Provider AI Foundation**: Supports Firebase AI Logic (Gemini 4 Hydrogen/Carbon via App Check), user-owned Gemini API keys, and OpenRouter models, plus voice recording and English/Nepali prompt support.
- **Optional Google Sign-In**: Jetpack Credential Manager + Firebase Auth while preserving full offline/guest local-first usability.

---

## Project Structure

```text
MindSparQ-Office/
├── app/                         # Main Android application module
│   └── src/
│       ├── main/java/com/example/
│       │   ├── core/            # Auth, brand, Room DB, format detection, SAF storage
│       │   ├── engine/          # AI providers, custom Office engines, PDF engines
│       │   └── ui/              # Compose screens, components, theme, ViewModel
│       ├── test/                # JUnit + Robolectric unit tests
│       └── androidTest/         # Android instrumentation tests
├── docs/
│   ├── architecture/            # Architecture baseline & modularization roadmap
│   ├── security/                # Threat model & security findings register
│   ├── licensing/               # Dependency, font & commercial engine licensing
│   └── release/                 # Phase 0 baseline & release readiness reports
└── .github/workflows/           # GitHub Actions Android CI
```

---

## Building & Testing Locally

### Prerequisites
- **JDK 21** (`JAVA_HOME` configured)
- **Android SDK** with `compileSdk = 37` (or matching SDK platform configured in `app/build.gradle.kts`)
- Local `.env` (optional; see `.env.example`)

### Standard Commands

```bash
# Clean build
./gradlew clean

# Run unit & Robolectric tests
./gradlew testDebugUnitTest

# Run Android Lint
./gradlew lintDebug

# Build debug APK
./gradlew assembleDebug

# Run all baseline checks
./gradlew clean testDebugUnitTest lintDebug assembleDebug

# Run instrumentation tests (requires connected device or emulator)
./gradlew connectedDebugAndroidTest
```

---

## Documentation

- [Architecture Baseline](docs/architecture/BASELINE.md)
- [Security Threat Model & Audit](docs/security/THREAT_MODEL_AND_AUDIT.md)
- [Dependency & Font Licensing](docs/licensing/DEPENDENCY_AND_FONT_LICENSES.md)
- [Phase 0 Baseline Report](docs/release/PHASE_0_BASELINE_REPORT.md)

---

## Security & Privacy

Never commit signing keystores (`*.jks`, `*.keystore`, `*.p12`, `*.pfx`), `.env` files, App Check debug tokens, or API keys. See [Security Threat Model & Audit](docs/security/THREAT_MODEL_AND_AUDIT.md) for active P0/P1 remediation tracking.
