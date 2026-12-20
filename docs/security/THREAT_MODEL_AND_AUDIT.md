# MindSparQ Office — Security Threat Model & Phase 0 Audit

**Baseline Commit:** `efc1c9fd56be06ad7a60cfb07166e34fd85cf927`  
**Audit Date:** 2026-12-20  
**Target Standard:** OWASP MASVS (Mobile Application Security Verification Standard)

---

## 1. Secret Scan Baseline (Phase 0)

A repository-wide pattern scan (`git grep`) over all tracked non-test files found:
- **No committed API keys, private keys, or signing keystores** in tracked source files.
- `app/src/main/res/values/firebase_applet_config.xml` contains a public client reCAPTCHA site key (`recaptcha_site_key`), which is expected for client-side App Check initialization and is not a server secret.
- `.gitignore` has been hardened in Phase 0 to explicitly ignore `*.jks`, `*.keystore`, `*.p12`, `*.pfx`, `.env.*` (except `.env.example`), `*appcheck*debug*token*`, and `google-services.json`.

---

## 2. Critical Security Findings Register (P0 — Block Public Beta)

### SEC-001: Plaintext/Base64 Fallback for API Key Storage
- **Location:** `app/src/main/java/com/example/engine/ai/AiProviderRegistry.kt:650-661`
- **Issue:** When Android Keystore AES-256-GCM encryption throws an exception, `encryptSecret()` falls back to `"fb:" + Base64.encodeToString(...)`, which is trivially reversible.
- **Phase 1 Remediation:** Fail closed on Keystore failure for all writes; never write `fb:` or plaintext credentials; migrate and purge any legacy `fb:` entries; handle Keystore key invalidation gracefully.

### SEC-002: Unencrypted Local Room Database
- **Location:** `app/src/main/java/com/example/core/database/MindSparqDatabase.kt:41-49`
- **Issue:** `mindsparq_office.db` stores AI prompts/responses, document titles, SAF URIs, bookmarks, and reading history in plaintext SQLite.
- **Phase 1 Remediation:** Integrate SQLCipher (or equivalent vetted encrypted SQLite driver) with an Android Keystore-protected passphrase, enable Room schema export (`exportSchema = true`), and verify migration from unencrypted v1 DB without data loss.

### SEC-003: Unconfigured Android Auto Backup & Data Extraction Rules
- **Location:** `app/src/main/AndroidManifest.xml:10-12`, `app/src/main/res/xml/backup_rules.xml`, `app/src/main/res/xml/data_extraction_rules.xml`
- **Issue:** `android:allowBackup="true"` is enabled while both XML rule files remain empty sample templates. Sensitive databases and `mindsparq_ai_provider_vault` SharedPreferences can be backed up, and Keystore-wrapped ciphertext fails to decrypt on restore to a new device.
- **Phase 1 Remediation:** Explicitly exclude `mindsparq_ai_provider_vault.xml`, `mindsparq_office.db*`, and sensitive caches in both `backup_rules.xml` and `data_extraction_rules.xml` (cloud backup & device transfer), and test restore behavior.

### SEC-004: Unbounded ZIP/XML & Media Stream Reads (DoS / OOM / ZIP Bomb Risk)
- **Verified Unbounded `readBytes()` Call Sites:**
  - `app/src/main/java/com/example/core/document/FormatDetector.kt:180` — `zis.readBytes()`
  - `app/src/main/java/com/example/core/storage/SafDocumentManager.kt:231` — `input.readBytes()` (audio import reads full stream into memory before checking the 12 MB cap)
  - `app/src/main/java/com/example/engine/ai/VoiceRecorderController.kt:58` — `file.readBytes()`
  - `app/src/main/java/com/example/engine/office/UniversalOfficeEngines.kt:1129` — `zis.readBytes()`
  - `app/src/main/java/com/example/engine/office/UniversalOfficeEngines.kt:1144` — `zis.readBytes()` (unbounded aggregate expanded size)
- **Phase 1 Remediation:** Introduce a shared `BoundedStreamReader` enforcing per-entry byte caps, aggregate expanded byte caps, compression-ratio limits, entry count limits, XML external entity (XXE) hardening, and processing timeouts.

### REL-001: Release Configuration & Production Identity
- **Location:** `app/build.gradle.kts:12-57`
- **Issue:** `namespace = "com.example"`, `applicationId = "com.aistudio.mindsparqoffice.vkmxqr"`, and `isMinifyEnabled = false` on `release`.
- **Constraint:** `app/build.gradle.kts` explicitly notes that `signingConfigs` (`release` and `debugConfig`) are required for AI Studio build/install integration.
- **Phase 1 Decision Required:** Confirm final production `applicationId` / `namespace` and Play App Signing strategy while keeping AI Studio signing compatibility intact, and enable R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) with verified ProGuard rules for release builds.

---

## 3. High-Priority Security & AI Privacy Findings (P1)

| ID | Area | Finding | Planned Fix |
|---|---|---|---|
| **AI-004** | Direct Gemini REST | API key transmitted via `?key=` URL query parameter | Switch to `x-goog-api-key` HTTP header |
| **AI-005** | Consent Disclosure | Consent text references Firebase AI Logic even when user selects OpenRouter or direct Gemini API | Display active provider and data destination before upload |
| **AI-003** | Fallback Model Catalog | Static fallback in `AiProviderModels.kt` lists legacy Gemini 2.5/2.0 models | Update offline fallback catalog to supported models |
| **APP-001** | Firebase App Check | Release uses `RecaptchaAppCheckProviderFactory`; not yet runtime-verified with release signing cert | Verify App Check attestation on signed release build before launch |
| **STO-002/003** | SAF & Share Intents | Incoming `ACTION_SEND` URIs may expire; canonical filename/path sanitization needed | Copy/persist incoming shared content safely and enforce canonical path checks |
