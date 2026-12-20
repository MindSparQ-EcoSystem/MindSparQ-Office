# MindSparQ Office — Dependency, Font & Licensing Inventory (Phase 0)

**Baseline Commit:** `efc1c9fd56be06ad7a60cfb07166e34fd85cf927`  
**Audit Date:** 2026-12-20

> **Repository License Status:** No root `LICENSE` file is currently present in this repository. Even though the GitHub repository is public, an explicit license (proprietary or open-source) must be decided and committed before external distribution or contributions.

---

## 1. Active Runtime Dependencies (`app/build.gradle.kts`)

| Dependency | Version / BOM | License (Upstream Standard) | Commercial Use Notes |
|---|---|---|---|
| AndroidX Compose BOM (`ui`, `graphics`, `material3`, `material-icons-*`, `tooling-preview`) | `2026.06.01` | Apache-2.0 | Attribution notice required in app |
| AndroidX Core KTX | `1.18.0` | Apache-2.0 | Attribution notice required |
| AndroidX Activity Compose | `1.10.1` | Apache-2.0 | Attribution notice required |
| AndroidX Lifecycle (`runtime-ktx`, `runtime-compose`, `viewmodel-compose`) | `2.8.7` | Apache-2.0 | Attribution notice required |
| AndroidX Navigation Compose | `2.8.9` | Apache-2.0 | Attribution notice required |
| AndroidX Room (`runtime`, `ktx`, `compiler` via KSP) | `2.7.0` | Apache-2.0 | Attribution notice required |
| AndroidX Credentials & Play Services Auth | `1.5.0` | Apache-2.0 | Attribution notice required |
| Google Identity (`googleid`) | `1.1.1` | Apache-2.0 | Attribution notice required |
| Firebase BOM (`firebase-ai`, `firebase-auth`, `firebase-appcheck-recaptcha`, `firebase-appcheck-debug`) | `35.1.0` | Apache-2.0 (SDK) + Firebase Terms of Service | Production App Check & Google Play Services compliance required |
| Coil Compose (`io.coil-kt:coil-compose`) | `2.7.0` | Apache-2.0 | Attribution notice required |
| OkHttp (`com.squareup.okhttp3:okhttp`) | `4.10.0` | Apache-2.0 | Attribution notice required |
| Kotlinx Coroutines (`core`, `android`) | `1.10.2` | Apache-2.0 | Attribution notice required |
| SQLCipher for Android (`net.zetetic:sqlcipher-android`) | `4.6.1` | BSD-style (Zetetic) | Include copyright & BSD license notice in Third-Party Notices |
| AndroidX SQLite KTX (`androidx.sqlite:sqlite-ktx`) | `2.5.0` | Apache-2.0 | Attribution notice required |
| Apache PDFBox-Android (`com.tom-roush:pdfbox-android`) | `2.0.27.0` | Apache-2.0 | Attribution notice required |

## 2. Build Plugins (`gradle/libs.versions.toml`)

| Plugin | Version | License |
|---|---|---|
| Android Gradle Plugin (`com.android.application`) | `9.1.1` | Apache-2.0 |
| Kotlin Compose Compiler (`org.jetbrains.kotlin.plugin.compose`) | `2.4.21` | Apache-2.0 |
| Google DevTools KSP (`com.google.devtools.ksp`) | `2.3.14` | Apache-2.0 |
| Google Services (`com.google.gms.google-services`) | `4.5.0` | Apache-2.0 |
| Secrets Gradle Plugin (`com.google.android.libraries.mapsplatform.secrets-gradle-plugin`) | `2.0.1` | Apache-2.0 |

## 3. Test-Only Dependencies (Not Distributed in Release APK/AAB)

| Dependency | Version | License |
|---|---|---|
| JUnit 4 | `4.13.2` | EPL-1.0 |
| AndroidX Test (`core`, `junit`, `runner`, `espresso-core`) | `1.6.1` / `1.3.0` / `1.6.2` / `3.7.0` | Apache-2.0 |
| Robolectric | `4.16.1` | MIT |
| Kotlinx Coroutines Test | `1.10.2` | Apache-2.0 |

## 4. Bundled Font Inventory (`app/src/main/res/font/`)

| Font File | Size | Upstream Family & License | Attribution Requirement |
|---|---|---|---|
| `inter.ttf` | 66 KB | Inter — SIL Open Font License 1.1 (OFL-1.1) | Include OFL-1.1 copyright & license text in Third-Party Notices |
| `jetbrains_mono.ttf` | 57 KB | JetBrains Mono — SIL Open Font License 1.1 (OFL-1.1) | Include OFL-1.1 copyright & license text in Third-Party Notices |
| `plus_jakarta_sans.ttf` | 29 KB | Plus Jakarta Sans — SIL Open Font License 1.1 (OFL-1.1) | Include OFL-1.1 copyright & license text in Third-Party Notices |

> **Note:** Devanagari / Nepali rendering currently relies on Android system fonts (`Noto Sans Devanagari`). Verify offline rendering across OEM Android builds during device QA.

## 5. Phase 2 Commercial Office Engine Licensing Gate

Before integrating any external Word/Excel/PowerPoint/PDF engine in Phase 2, written verification is required for:
1. **Distribution rights** (Google Play Store + direct APK).
2. **Offline Android execution** (no mandatory cloud server dependency for local-first editing).
3. **Copyleft / source-code obligations** (e.g., AGPLv3/MPLv2/LGPLv3 implications for ONLYOFFICE / Collabora / PDFBox-Android vs. commercial OEM SDK licenses).
4. **Unit economics** (per-MAU / per-seat / flat SDK license cost vs. planned Nepal & Global pricing tiers).
