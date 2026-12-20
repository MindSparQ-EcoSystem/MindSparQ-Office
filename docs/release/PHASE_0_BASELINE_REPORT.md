# MindSparQ Office — Phase 0 Technical Audit & Build Baseline Report

**Baseline Commit:** `efc1c9fd56be06ad7a60cfb07166e34fd85cf927` (`main`)  
**Verification Date:** 2026-12-20  
**Environment:** Linux x86_64 · OpenJDK 21.0.13.1 · Android SDK Platform 37.0 (rev 2) · Gradle 9.3.1 (via restored wrapper)

---

## 1. Phase 0 Execution Summary

| Deliverable | Status | Evidence / Artifact |
|---|---|---|
| **0.1 Freeze & Verify Baseline** | Complete | Baseline commit `efc1c9f` verified on `main` |
| **0.2 Static Source Audit** | Complete | Architecture, security, AI, storage & engine findings documented |
| **0.3 Build & Test Baseline** | Complete | `./gradlew testDebugUnitTest lintDebug assembleDebug` → **BUILD SUCCESSFUL** |
| **0.4 Clean-Checkout Blockers Fixed** | Complete | Restored Gradle 9.3.1 wrapper; fixed `GoogleAuthManager.kt` compile failure when `google-services.json` is absent; added ephemeral `debug.keystore` generation in CI |
| **0.5 Security & Hygiene Baseline** | Complete | Secret scan clean (0 committed secrets); `.gitignore` hardened; threat model documented in `docs/security/THREAT_MODEL_AND_AUDIT.md` |
| **0.6 Licensing & Documentation Baseline** | Complete | `README.md`, `docs/architecture/BASELINE.md`, `docs/licensing/DEPENDENCY_AND_FONT_LICENSES.md`, `.github/workflows/android-ci.yml` created |
| **Device Instrumentation (`connectedDebugAndroidTest`)** | Pending Device | Requires a physical Android device or emulator with USB debugging enabled |

---

## 2. Dynamic Build, Test & Lint Verification

### Command Executed
```bash
./gradlew testDebugUnitTest lintDebug assembleDebug --no-daemon
```

### Verified Results
- **Build Status:** `BUILD SUCCESSFUL`
- **Debug APK Output:** `app/build/outputs/apk/debug/app-debug.apk` (**26 MB**)
- **Unit & Robolectric Tests:** **13 / 13 PASSED** (`0` failed, `0` skipped, `0` errors)
  - `com.example.ExampleUnitTest`: 1 / 1 passed
  - `com.example.ExampleRobolectricTest`: 1 / 1 passed
  - `com.example.MindSparqCoreTests`: 11 / 11 passed
    - `formatDetector_detectsPdfByMagicBytesEvenWithWrongExtension`
    - `formatDetector_detectsDocxXlsxPptxFromZipStructure`
    - `formatDetector_detectsNepaliUtf8TextDocument`
    - `universalRouter_routesAllUniversalEnginesHonestly`
    - `docxEngine_roundTripsEnglishAndNepaliUnicodeContent`
    - `spreadsheetFormulaEngine_evaluatesFormulasAndRoundTripsXlsx`
    - `openRouterCatalogFilter_identifiesFreeOssModelsAndDailyRefresh`
    - `smartFilenameFormatter_preservesExtensionWithMiddleEllipsis`
    - `brandConfig_andUpdateChecksum_stayCompliantAndHonest`
    - `pdfEditSessionState_handlesAnnotationsUndoRedoRotationAndDeleteProtection`
    - `stableIdForUri_isDeterministic`
- **Android Lint (`lintDebug`):** **0 Errors**, **136 Warnings**
  - Notable warnings: `UseKtx` (55), `UnusedResources` (36), `GradleDependency` (23), `NewerVersionAvailable` (9), `IconLauncherShape` (5), `AndroidGradlePluginVersion` (2), `DiscouragedApi` (2 — intentional `getIdentifier` fallback in `AppCheckInitializer.kt` & `GoogleAuthManager.kt`), `CredentialManagerMisuse` (1 — `GoogleAuthManager.kt:130` missing explicit `NoCredentialException` handling), `ApplySharedPref` (1 — intentional sync `commit()` in `AppCheckInitializer.kt:38`), `RedundantLabel` (1), `IconLocation` (1).
- **Kotlin Compiler Warnings:** 11 warnings (10 deprecated Material icon / `LocalClipboardManager` APIs + 1 always-true condition at `FormatDetector.kt:119`).
- **Build Environment Note:** Gradle reported JVM Metaspace nearing the configured `512 MiB` limit in `gradle.properties` during combined test + lint + APK assembly; consider increasing `-XX:MaxMetaspaceSize` in Phase 1.

---

## 3. Clean-Checkout Blockers Discovered & Resolved in Phase 0

1. **Missing Gradle Wrapper (`DEV-001`):** `gradlew`, `gradlew.bat`, and `gradle/wrapper/gradle-wrapper.jar` were absent. Restored via Gradle wrapper pinned to `9.3.1` matching `gradle/wrapper/gradle-wrapper.properties`.
2. **Missing `debug.keystore` on Fresh Checkout:** `app/build.gradle.kts` binds `debugConfig` to `${rootDir}/debug.keystore` (which is gitignored and required by AI Studio signing integration). Documented local generation via `keytool` and added ephemeral `debug.keystore` generation in `.github/workflows/android-ci.yml` without modifying `signingConfigs`.
3. **Compile-Time Crash Without `google-services.json`:** `GoogleAuthManager.kt:104` referenced `R.string.default_web_client_id` directly, breaking compilation when `google-services.json` is absent. Updated to dynamic `resources.getIdentifier("default_web_client_id", "string", context.packageName)` (matching `AppCheckInitializer.kt`), preserving full runtime behavior when `google-services.json` is present while enabling clean-checkout & CI builds.

---

## 4. Remaining Open Items Before Production / Phase 1 Entry

### Must Be Decided by Project Owner
1. **Production Application Identity (`REL-001`):** Confirm final `applicationId` and `namespace` (currently `com.aistudio.mindsparqoffice.vkmxqr` / `com.example`) and whether AI Studio `signingConfigs` compatibility must remain on `main` or live in a dedicated build flavor.
2. **Repository License:** Decide and add a root `LICENSE` file (proprietary vs. open-source).
3. **GitHub Branch Protection:** Enable branch protection on `main` requiring `Android CI / Build, Unit Tests & Lint` to pass on pull requests.

### Phase 1 Implementation Scope (Next Approved Phase)
1. **SEC-001:** Remove Base64 `fb:` fallback in `AiProviderRegistry.kt`; fail closed on Android Keystore errors; migrate/purge legacy `fb:` entries.
2. **SEC-002:** Encrypt `MindSparqDatabase` (SQLCipher + Keystore-wrapped passphrase), enable `exportSchema = true`, and add automated v1 migration tests.
3. **SEC-003:** Configure explicit exclusions in `backup_rules.xml` and `data_extraction_rules.xml` for credentials, databases, and caches.
4. **SEC-004:** Replace all 5 unbounded `readBytes()` call sites with a centralized `BoundedStreamReader` (entry limits, aggregate byte limits, compression ratio checks, XXE protection, timeouts) + unit tests with malicious/oversized fixtures.
5. **AI-003 / AI-004 / AI-005 & Auth Polish:** Move direct Gemini API key to `x-goog-api-key` header, update fallback model catalog, make AI consent provider-specific, and handle `NoCredentialException` in `GoogleAuthManager.kt`.
