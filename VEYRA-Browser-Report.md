# VEYRA Browser — Technical Audit Report & Pre-AdMob Readiness Assessment

**Audit Date:** 2026-12-24  
**Audit Type:** Strictly Read-Only Static & Non-Destructive Test Audit  
**Product:** VEYRA Browser (`com.veyra.aurastudio`)  
**Publisher:** Aura Community ACT  
**Report Path:** `VEYRA-Browser-Report.md` (project root, alongside `README.md`)

> **Important Audit Disclosure (Repository State):** During this read-only audit, **no existing source files, Gradle files, manifests, resources, or backend files were modified**. However, static inspection confirmed that an **unverified Google AdMob Native Test Ads draft** (using Google's official test App ID and test Native Ad Unit ID under `TEST_MODE = true`) is **already present on disk** from the immediately preceding engineering turn (`com/example/ads/*`, `DiscoverNativeAdCard.kt`, `AndroidManifest.xml`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `VeyraApplication.kt`, `HomeScreen.kt`, `res/values/ids.xml`, `res/values/strings.xml`, `app/proguard-rules.pro`). Because the build proxy timed out (`504`/`429`), that draft has **not yet passed a Gradle compilation or runtime test** and is explicitly marked **Not Verified** throughout this report.

---

## Table of Contents

- [Audit Methodology & Limitations](#audit-methodology--limitations)
- [1. Project Overview](#1-project-overview)
- [2. Technology Stack](#2-technology-stack)
- [3. Complete Application Architecture](#3-complete-application-architecture)
- [4. Complete Feature Inventory](#4-complete-feature-inventory)
- [5. UI/UX Audit](#5-uiux-audit)
- [6. AdMob Readiness Audit](#6-admob-readiness-audit)
- [7. Firebase and Backend Audit](#7-firebase-and-backend-audit)
- [8. Security and Privacy Audit](#8-security-and-privacy-audit)
- [9. Performance and Stability](#9-performance-and-stability)
- [10. Build and Testing Audit](#10-build-and-testing-audit)
- [11. Known Issues and Technical Debt](#11-known-issues-and-technical-debt)
- [12. Recommended AdMob Integration Plan](#12-recommended-admob-integration-plan)
- [13. Final Audit Summary](#13-final-audit-summary)

---

## Audit Methodology & Limitations

- **Method:** Direct read-only file inspection across Android Kotlin source (`275` main `.kt` files), JVM/Robolectric test suites (`54` `.kt` files), Gradle/Manifest/XML configs, Firebase rules (`firestore.rules`), GitHub Actions workflows (`.github/workflows/*`), CMake/C++ JNI (`app/src/main/cpp/CMakeLists.txt`), and Cloudflare Worker backends (`12` `.js`/`.mjs` files), plus read-only Node.js backend unit test execution (`node --test`).
- **Secret Protection:** No API keys, OAuth secrets, passwords, signing credentials, or tokens are printed anywhere in this report. Secret-pattern checks printed only file paths and line indicators.
- **Verified Facts vs. Assumptions:** Every version, route, permission, dependency, and status below is cited from an inspected file. No live network mutations, Firebase deploys, Play Console checks, or Android emulator runs were performed.
- **Environment Limitations:** No ADB or Android Emulator is available in this runtime. Android Gradle compilation (`compile_applet` and `./gradlew :app:compileDebugKotlin`) could not complete due to platform gateway timeouts (`504 Gateway Time-out` / `429 RESOURCE_EXHAUSTED`).

---

## 1. Project Overview

| Attribute | Verified Value | Evidence Source |
|---|---|---|
| **Application Name** | `VEYRA` | `metadata.json`, `app/src/main/res/values/strings.xml`, `settings.gradle.kts` |
| **Application ID** | `com.veyra.aurastudio` | `app/build.gradle.kts:15` |
| **Namespace** | `com.example` | `app/build.gradle.kts:10` |
| **Version Name** | `1.0.0` | `app/build.gradle.kts:19` |
| **Version Code** | `1` | `app/build.gradle.kts:18` |
| **Publisher / Developer** | Aura Community ACT | `app/src/main/res/values/strings.xml:5`, `PRIVACY.md:4`, `README.md:6` |
| **Tagline** | *"Explore Beyond Limits."* | `app/src/main/res/values/strings.xml:3`, `README.md:3` |
| **Supported Android Versions** | `minSdk = 26` (Android 8.0) through `targetSdk = 36`, `compileSdk = 36.1` | `app/build.gradle.kts:11,16-17` |
| **Primary ABI** | `arm64-v8a` only | `app/build.gradle.kts:46` |
| **Project Purpose** | Privacy-conscious Android web browser powered by Mozilla GeckoView, extended with local-first Discover news & weather, Private DNS/ad blocking, Ghost Mode, AES-256-GCM Private Storage & Password Vault, local Gemma 4 / `llama.cpp` AI assistant, VEYRA Search + Webmaster/Developer ecosystem, Razorpay-backed Premium, and Super Admin controls. | `metadata.json`, `app/src/main/java/com/example/*`, `backend/*` |
| **Target Audience** | Privacy-minded Android users, indie webmasters/developers integrating VEYRA Search, and power users seeking local-first AI and secure vault tooling. | Inferred from implemented features & docs (`PRIVACY.md`, `DeveloperCenterDocsContent.kt`) |
| **Repository Scale** | `275` main `.kt` files, `54` test `.kt` files, `12` backend `.js`/`.mjs` files, `4` GitHub Actions workflows, `3` Room databases | Verified via filesystem inspection |
| **Current Project Status** | Feature-rich v1.0.0 codebase with PC Mode hidden behind feature flag (`PC_MODE_ENABLED = false`), backend Node tests passing (`63/63`), documentation (`README.md`, `PRIVACY.md`, `CHANGELOG.md`) significantly outdated relative to code, and an unverified AdMob Native Test Ads draft present on disk awaiting a clean Gradle build. | `FeatureFlags.kt:19`, Section 10 |

---

## 2. Technology Stack

| Layer | Technology / Library | Verified Version | Source |
|---|---|---|---|
| **Languages** | Kotlin, C++17 (JNI), JavaScript (ESM Cloudflare Workers), XML | Kotlin `2.4.21` | `gradle/libs.versions.toml:11`, `app/src/main/cpp/CMakeLists.txt:100` |
| **Android SDK** | `compileSdk` / `targetSdk` / `minSdk` | `36.1` / `36` / `26` | `app/build.gradle.kts:11,16-17` |
| **JVM Target** | `sourceCompatibility` / `targetCompatibility` | Java `11` (CI uses JDK `21`) | `app/build.gradle.kts:94-95`, `.github/workflows/build-release-apk.yml:32` |
| **Build System** | Gradle Wrapper / AGP / KSP | `9.3.1` / `9.1.1` / `2.3.14` | `gradle/wrapper/gradle-wrapper.properties:3`, `gradle/libs.versions.toml:2,13` |
| **UI Framework** | Jetpack Compose BOM (`material3`, `icons-core`, `icons-extended`, `ui`, `graphics`) | `2024.09.00` | `gradle/libs.versions.toml:12` |
| **Activity / Lifecycle** | `activity-compose`, `lifecycle-runtime-ktx/compose`, `lifecycle-viewmodel-compose` | `1.10.1` / `2.8.7` | `gradle/libs.versions.toml:7-10` |
| **Architecture** | MVVM (`ViewModel` + `StateFlow` / Compose state) + Repository pattern; custom state-driven navigation via `AuraDestination` sealed interface (no `navigation-compose` enabled; commented out in `app/build.gradle.kts:152`) | — | `AuraDestination.kt`, `MainActivity.kt` |
| **Dependency Injection** | Manual construction / singleton providers (`GeckoRuntimeProvider`, `AuraDatabase.getInstance`, `VeyraAIManager`); no Hilt/Dagger | — | `VeyraApplication.kt`, `MainActivity.kt` |
| **Concurrency** | `kotlinx-coroutines-android`, `kotlinx-coroutines-core` | `1.10.2` | `gradle/libs.versions.toml:24-25` |
| **Browser Engine** | `org.mozilla.geckoview:geckoview` | `153.0.20260810162159` | `gradle/libs.versions.toml:44` |
| **WebView / Custom Tabs** | `androidx.browser` (OAuth Custom Tab fallback) + legacy `PrivacyManager` WebView guard + GMA SDK internal WebView | `1.8.0` | `gradle/libs.versions.toml:43`, `PrivacyManager.kt` |
| **Local Persistence** | `androidx.room` (`runtime`, `ktx`, `compiler`) + `datastore-preferences` + `net.zetetic:sqlcipher-android` + `androidx.sqlite` | Room `2.7.0`, DataStore `1.1.7`, SQLCipher `4.13.0`, SQLite `2.5.0` | `gradle/libs.versions.toml:15-17,36,50-51` |
| **Networking & Parsing** | `okhttp`, `retrofit`, `jsoup` | `4.10.0` / `2.12.0` / `1.18.3` | `gradle/libs.versions.toml:22,33,52` |
| **Image Loading** | `io.coil-kt:coil-compose` | `2.7.0` | `gradle/libs.versions.toml:21` |
| **Background Work** | `androidx.work:work-runtime-ktx` | `2.10.0` | `gradle/libs.versions.toml:48` |
| **Security & Auth** | `firebase-bom` (`firebase-auth`, `firebase-firestore` enabled; `firebase-ai` & `appcheck-*` commented out), `androidx.credentials`, `credentials-play-services-auth`, `googleid`, `play-services-fido`, `androidx.biometric` | Firebase BOM `35.1.0`, Credentials `1.5.0`, GoogleID `1.1.1`, FIDO `21.3.0`, Biometric `1.1.0` | `gradle/libs.versions.toml:38,41-42,45-46` |
| **Location / Ads** | `play-services-location`, `play-services-ads` *(added in unverified draft)* | `21.3.0`, `25.6.0` | `gradle/libs.versions.toml:27,53` |
| **Payments** | `razorpay-checkout` (declared in TOML, **commented out** in `app/build.gradle.kts:171`; server-created Payment Links/Subscriptions used over HTTPS) | `1.6.41` (unused in APK) | `gradle/libs.versions.toml:49`, `app/build.gradle.kts:171` |
| **Native AI Runtime** | NDK `28.2.13676358`, CMake `3.22.1`, `ggml-org/llama.cpp` fetched via `FetchContent` at pinned SHA `04eb4c44...` (`veyra_llama_jni` + `veyra_mtmd`) | Commit `04eb4c44...` | `app/build.gradle.kts:12,104`, `app/src/main/cpp/CMakeLists.txt:7` |
| **Cloud Backend** | Cloudflare Workers (3 workers), Cloudflare D1 (`veyra-admin-db`), Cloudflare KV (`SUBSCRIPTIONS_KV`), Firebase Auth & Firestore REST | `wrangler@4` in CI; compat dates `2025-01-01` / `2024-12-01` | `backend/*`, `.github/workflows/deploy-veyra-*.yml` |
| **Gradle Plugins** | `secrets-gradle-plugin`, `google-services` | `2.0.1` / `4.5.0` | `gradle/libs.versions.toml:39-40` |
| **Testing Stack** | `junit`, `robolectric`, `kotlinx-coroutines-test`, `okhttp-mockwebserver`, `androidx.compose.ui:ui-test-junit4`, `espresso-core` | JUnit `4.13.2`, Robolectric `4.16.1`, Espresso `3.7.0` | `gradle/libs.versions.toml:4-6,18,37,117` |

*(Note: `README.md` still cites outdated GeckoView `135.0.20250216192613` and API 24+. The actual Gradle files use GeckoView `153.0.20260810162159` and `minSdk = 26`.)*

---

## 3. Complete Application Architecture

### 3.1 Directory Structure (Verified)

```text
/
├── .github/workflows/             # 4 workflows: build-release-apk + 3 Worker deploy pipelines
├── app/
│   ├── build.gradle.kts           # Single :app module config, signingConfigs, deps
│   ├── google-services.json       # Firebase config (values omitted from report)
│   ├── proguard-rules.pro         # Keep rules (FIDO, Credentials, GeckoView, llama, SQLCipher, GMA)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/extensions/veyra_adblock/  # Built-in request-blocking WebExtension
│       │   ├── cpp/               # CMakeLists.txt + veyra_llama_jni.cpp
│       │   ├── res/               # strings.xml, ids.xml, themes.xml, backup/extraction XML
│       │   └── java/com/example/  # 275 Kotlin files across 31 packages + 3 root files
│       └── test/java/com/example/ # 54 JVM/Robolectric test files
├── backend/
│   ├── veyra-admin-api/           # Standalone D1-backed Super Admin Worker (src/index.js: 2510 lines)
│   ├── veyra-webmaster-worker.js  # Search, Webmaster, Crawler, Override Worker (3637 lines)
│   ├── cloudflare-worker-verification-reference.js # Razorpay Payments Worker (2097 lines)
│   ├── developer-gateway.js       # Developer API key & gateway module (995 lines)
│   ├── account-admin-gateway.js   # Account roles & admin gateway module (720 lines)
│   └── *.test.mjs                 # 7 Node.js test suites (63 tests total)
├── gradle/libs.versions.toml      # Centralized Version Catalog
├── firestore.rules                # Zero-trust Firestore rules (325 lines)
├── firebase.json                  # Named Firestore database binding + emulator port
├── PRIVACY.md / README.md / CHANGELOG.md  # Project docs (outdated vs v1.0.0 code)
└── wrangler.toml                  # Root Wrangler config for veyra-webmaster-api
```

### 3.2 Architecture Diagram

```mermaid
flowchart TB
    App["VeyraApplication\n(VeyraAIManager + async VeyraAdMobManager*)"]
    Act["MainActivity (singleTop, edge-to-edge)\nHosts VeyraBrowserApp & AuraDestination router"]

    App --> Act

    subgraph UI["Jetpack Compose UI Layer (ui/ + veyrasearch/ui/)"]
        Home["HomeScreen\n(Search, AI/Incognito/Weather, Discover + Native Ad draft*)"]
        Browser["BrowserScreen & Tabs\n(GeckoView viewport)"]
        VSearch["VeyraSearchShell\n(Search, Webmaster, Dev Center, Profile)"]
        VaultUI["Ghost, Private Storage,\nSaved Passwords, AdBlock"]
        AdminUI["AdminControlCenter & Premium"]
        PC["PC Mode / Ubuntu Shell\n(Hidden: PC_MODE_ENABLED=false)"]
    end

    Act --> Home & Browser & VSearch & VaultUI & AdminUI & PC

    subgraph Core["Engine, AI & Storage Layer"]
        Gecko["GeckoRuntimeProvider\n(GeckoView 153 + TRR DoH + veyra_adblock ext)"]
        Room1["AuraDatabase (Room v4)\nHistory, Bookmarks, Downloads, Perms, Notifs"]
        Room2["VeyraAiChatDatabase (Room v2 + SQLCipher)"]
        Room3["HomepageDatabase (Room)\nDiscover RSS & Weather cache"]
        Crypto["PrivateStorageCryptoEngine\n(Android Keystore AES-256-GCM)"]
        Llama["VeyraLlamaNative (C++17 / llama.cpp JNI)"]
    end

    Browser --> Gecko
    Home --> Room3
    Act --> Room1
    VaultUI --> Crypto
    Act --> Room2 --> Llama

    subgraph Cloud["Cloudflare Workers & External Services"]
        FA["Firebase Auth & Firestore\n(Credential Manager Google Sign-In)"]
        WMA["veyra-webmaster-api\n(Search, Crawler, Webmaster, Dev API)"]
        PAY["veyra-payments-api\n(Razorpay Links/Subs + KV)"]
        ADM["veyra-admin-api\n(D1 ADMIN_DB + Service Bindings)"]
        EXT["Direct HTTPS Feeds\n(Open-Meteo, RSS/Atom, AdGuard DoH)"]
    end

    AdminUI --> ADM
    ADM -->|WEBMASTER_SERVICE| WMA
    ADM -->|PAYMENTS_SERVICE| PAY
    AdminUI & VSearch --> PAY
    VSearch & Home --> FA
    VSearch --> WMA
    Home --> EXT
    Gecko --> EXT
```

*\*Note: AdMob native ad draft is present on disk but not yet build-verified.*

### 3.3 Key Entry Points, Services & Components
- **Application class:** `app/src/main/java/com/example/VeyraApplication.kt` (initializes `VeyraAIManager` and invokes `VeyraAdMobManager.initializeAsync(this)`).
- **Activities:** `.MainActivity` (`singleTop`, browser intent filters, OAuth `veyrabrowser://oauth/callback`) and `.webapp.WebAppActivity` (standalone PWA host sharing `GeckoRuntime`).
- **Services & Receivers:** `.downloads.VeyraDownloadService` (`foregroundServiceType="dataSync"`), `.downloads.DownloadActionReceiver` (`BOOT_COMPLETED`), `.downloads.ApkInstallResultReceiver`, `.shortcuts.ShortcutPinResultReceiver`, `.ghost.GhostBootCleanupReceiver` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`).
- **Content Providers:** `androidx.core.content.FileProvider` (`${applicationId}.fileprovider`, non-exported) and `.privatestorage.VeyraPrivateDocumentsProvider` (`MANAGE_DOCUMENTS`, exported for Android Files/SAF).
- **Workers:** `GhostSessionCleanupWorker.kt` (`ghost/`), `DiscoverRefreshWorker.kt` (`homepage/discover/`).
- **Navigation:** Sealed interface `AuraDestination` (`21` destinations) + `AuraRoutes` string constants in `app/src/main/java/com/example/navigation/AuraDestination.kt` using custom state switching in `MainActivity.kt` (not `navigation-compose`).

---

## 4. Complete Feature Inventory

**Status Legend:** `Implemented` | `Partially Implemented` | `UI Only` | `Planned` | `Broken` | `Not Verified` | `Not Found`

| # | Feature | Screen / Route | Primary Source Files | Status | Backend / API Dependency | Evidence & Limitations |
|---|---|---|---|---|---|---|
| 1 | **Home Screen** | `AuraDestination.Home` (`home`) | `ui/home/HomeScreen.kt` | **Implemented** | Local Room + Open-Meteo + RSS | 4-section Homepage V2 (branding, omnibox + 3-control row, Weather, Discover). Draft native ad hook added in prior turn is separately tracked (#24). |
| 2 | **News & Discover Feed** | Embedded in `Home` | `homepage/discover/*`, `ui/home/DiscoverFeedComponents.kt`, `homepage/data/*` | **Implemented** | Direct public RSS/Atom feeds (no VEYRA backend) | On-device ranker, English/Hindi categories, Save, 6-action menu, pagination, offline badge, `DiscoverRefreshWorker`. |
| 3 | **Live Weather Card** | Embedded in `Home` | `homepage/weather/*` (`OpenMeteoApiService.kt`, `VeyraLocationProvider.kt`) | **Implemented** | Open-Meteo Forecast/Geocoding + Reverse Geocoding API | Approximate location first (`ACCESS_COARSE_LOCATION`), manual city picker, offline cache. |
| 4 | **VEYRA Search** | `AuraDestination.VeyraSearch` (`veyra_search`) | `veyrasearch/*`, `backend/veyra-webmaster-worker.js` | **Implemented** | `veyra-webmaster-api` + Firestore `indexed_pages` | Search tabs, autocomplete suggestions, ranked results, index stats. Live index size depends on deployed crawler. |
| 5 | **Web Browsing & Tabs** | `Browser`, `Tabs` | `browser/*`, `tabs/*`, `ui/browser/*`, `ui/tabs/*` | **Implemented** | Mozilla GeckoView `153.0.20260810162159` | Singleton `GeckoRuntime`, multi-session tabs, OAuth/popup support, WebAuthn/FIDO2 delegate, Custom Tab fallback. |
| 6 | **Bookmarks, History & Closed Tabs** | `Library` (`library`) | `bookmarks/*`, `history/*`, `database/AuraDatabase.kt`, `ui/library/*` | **Implemented** | Local Room v4 (`aura_browser.db`) | CRUD, search, folders, timestamps, restore closed tabs. Firestore sync rules exist in `firestore.rules`. |
| 7 | **Download Manager & APK Installer** | `Library(DOWNLOADS)` + `VeyraDownloadService` | `downloads/*` (10 files), `ui/downloads/*` | **Implemented** | Foreground `dataSync` service + Android `PackageInstaller` | Pause/resume/retry/cancel, range tracking, APK install flow (`REQUEST_INSTALL_PACKAGES`). |
| 8 | **Incognito / Private Mode** | Toggle on `Home`/`Tabs`/`Browser` | `privacy/IncognitoSessionPrivacy.kt` | **Implemented** | Local isolated GeckoView private session | Zero history/search/preview/autofill persistence, forced dark UI, `FLAG_SECURE` + `setRecentsScreenshotEnabled(false)`. |
| 9 | **Ghost Mode & Biometric Lock** | `GhostControlCenter` (`ghost_control_center`) | `ghost/*` (5 files), `ui/ghost/*` | **Implemented** | Android `BiometricPrompt` + `WorkManager` + `BOOT_COMPLETED` | Ephemeral vault, panic wipe, self-destruct timers, isolated session cleanup worker. |
| 10 | **Private DNS & Built-in Ad Blocker** | `PrivateDnsAdBlocker` (`private_dns_ad_blocker`) | `adblock/*`, `assets/extensions/veyra_adblock/background.js` | **Implemented** | GeckoView TRR DoH (`AdGuard`/`Mullvad`/`Control D`/`Quad9`/`Cloudflare`) | Default `AUTOMATIC` (AdGuard DoH + bundled blocklist). **Scoped strictly to GeckoView**, not OS or native AdMob SDK. |
| 11 | **Private Encrypted Storage** | `PrivateStorage` (`private_storage`) | `privatestorage/*` (4 files), `ui/privatestorage/*` | **Implemented** | Android Keystore AES-256-GCM + SAF `DocumentsProvider` | Permanent encrypted vault (`VPS1` envelope), independent of Ghost Panic. Integrated with Android Files app. |
| 12 | **Saved Passwords Vault** | `SavedPasswords` (`saved_passwords`) | `passwords/*`, `ui/passwords/*` | **Implemented** | Android Keystore AES-256-GCM (`veyra_passwords_vault/passwords.enc`) | Encrypted at rest, byte-array zeroing after decrypt, biometric lock gating. Vault path not listed in `backup_rules.xml`. |
| 13 | **Reading Mode** | Overlay / `Browser` | `reader/*`, `ui/browser/*` | **Implemented** | Local DOM/Jsoup parsing | Clean distraction-free reading surface. |
| 14 | **PWA / WebApp Host & Shortcuts** | `.webapp.WebAppActivity` | `webapp/*`, `shortcuts/*` | **Implemented** | Shared `GeckoRuntime` + Android pinned shortcuts | Standalone launch mode with confirmation receiver. |
| 15 | **Webmaster Tools** | `VeyraSearch` → Webmaster tab | `veyrasearch/ui/webmaster/*`, `backend/veyra-webmaster-worker.js` | **Implemented** | `veyra-webmaster-api` + Firestore | GSC-style console, HTML/Meta/DNS TXT verification, sitemaps, crawl jobs, URL removal requests. |
| 16 | **Developer Center & API Playground** | `VeyraSearch` → Dev Center | `veyrasearch/ui/devcenter/*`, `backend/developer-gateway.js` | **Implemented** | `veyra-webmaster-api` (`developer_api_*`) | Docs, live OkHttp API Playground sending keys via headers only over `SafeHttpClient`, rate-limit header display. |
| 17 | **Profile & Authentication** | `Login`, `Signup`, `ForgotPassword`, `AccountProfile` | `auth/*` (7 files), `ui/auth/*` | **Implemented** | Firebase Auth + Jetpack Credential Manager Google Sign-In | Silent auto-login for returning users, avatar storage, device account registry. |
| 18 | **Settings, Permissions & Notifications** | `Settings`, `WebsitePermissions`, `NotificationCenter`, `NotificationSettings` | `settings/*`, `permissions/*`, `notifications/*`, `ui/settings/*` | **Implemented** | DataStore + Room v4 + Android runtime permissions | Hierarchical settings with search, two-level OS + per-origin permissions, notification inbox & channels. |
| 19 | **Admin Control Center** | `AdminControlCenter` (`admin_control_center`) | `admin/*` (4 files), `ui/admin/*`, `backend/veyra-admin-api/` | **Implemented** | `veyra-admin-api` (D1 `ADMIN_DB`) + `WEBMASTER_SERVICE` / `PAYMENTS_SERVICE` bindings | Server-verified Google ID token auth → short-lived session token, RBAC, dashboard health, webmaster override, audit logs. Live email alignment discrepancy noted in Section 7. |
| 20 | **Offline AI Assistant & Local Models** | `AiAssistant` (`ai_assistant`) | `ai/assistant/*`, `ai/runtime/*`, `ai/data/*`, `ai/nativebridge/*`, `app/src/main/cpp/*` | **Partially Implemented** | Local `llama.cpp` JNI + SQLCipher Room v2 (`veyra_ai_chat.db`) | Complete Kotlin + C++17 architecture fetching `llama.cpp` at build time (`FetchContent`). Real on-device inference and model download UX are **not runtime-verified** in this environment. |
| 21 | **AI Download Center** | `AiDownloadCenter` (`ai_download_center`) | `ai/download/*` (5 files) | **Partially Implemented** | External model release repository (HTTPS) | Download manager, storage checks, and integrity verification implemented; live model availability/SHA verification not runtime-tested. |
| 22 | **Premium & Subscriptions** | `Premium` (`premium`) | `premium/*` (6 files), `ui/premium/*`, `backend/cloudflare-worker-verification-reference.js` | **Partially Implemented** | `veyra-payments-api` + Razorpay + Cloudflare KV | Zero-trust server-verified entitlement (`isPremiumUnlocked()`). `razorpay-checkout` SDK is commented out (uses hosted Payment Links/Subscriptions). `PremiumFeature` enum does not yet list "Ad-Free". Live worker deployment status needs confirmation. |
| 23 | **PC Mode / Ubuntu Desktop Shell** | Toggle (hidden) | `ui/pcmode/*` (23 files), `FeatureFlags.kt` | **Planned** *(Feature-Flagged)* | Local GeckoView desktop bridge + `PcModeStore` | Full codebase exists (Ubuntu chrome, virtual touchpad, keyboard, cursor engine), intentionally **hidden behind `PC_MODE_ENABLED = false`** for v1.0.0. |
| 24 | **Google AdMob Native Test Ads** | Embedded in `Home` Discover feed | `ads/*` (3 files), `ui/home/DiscoverNativeAdCard.kt`, `HomeScreen.kt` | **Not Verified** | Google Mobile Ads SDK `25.6.0` (test IDs only) | Draft exists on disk (`TEST_MODE = true`). **Build timed out (`504`/`429`), never compiled or tested on device.** No UMP consent SDK present. |

*(Explicit check: All 24 inspected capabilities are accounted for. No `UI Only` or `Broken` features were identified by static inspection.)*

---

## 5. UI/UX Audit

- **Home Screen Layout (`ui/home/HomeScreen.kt`):** Clean 4-section vertical `LazyColumn` (`home_v2_feed_list`) capped at `contentMaxWidth = 760.dp`, horizontal padding `10.dp` (compact) / `20.dp` (wide >= `600.dp`), `verticalArrangement = Arrangement.spacedBy(14.dp)`. Sections: Hanging VEYRA wordmark → Search pill + `AI Helper | Incognito | Weather` row → Discover header & filter chips (`For you`, `Saved`, categories) → Editorial news cards.
- **News Feed Card Structure (`ui/home/DiscoverFeedComponents.kt`):** Sharp editorial corners (`RoundedCornerShape(0.dp)`), `surfaceContainerLow` fill, `0.75.dp` `outlineVariant` border, top full-width `16:9` Coil `SubcomposeAsyncImage` (with gradient category fallback), 3-line SemiBold `18.sp` headline, 2-line `14.sp` summary, `22.dp` publisher icon/monogram, publisher name, relative timestamp, bookmark toggle, and 6-action overflow menu.
- **Navigation & Bottom Tabs:** Bottom bar adapts seamlessly via VEYRA Home/Tabs/Browser/Search chrome; Incognito replaces the feed with `IncognitoNewTabContent`. Wide screens (`>= 600.dp`) widen padding and cap feed width (`760.dp`).
- **Theme Support (`ui/theme/Theme.kt`):** Full Dark, Light, System (dynamic color on Android 12+), and dedicated forced-dark Private palette, plus 4 accent presets (`ELECTRIC_CYAN`, `SKY_AZURE`, `MINT_TEAL`, `NEON_VIOLET`).
- **Loading / Empty / Error States:** Discover includes shimmer `DiscoverSkeletonCard`, `DiscoverEmptyOrErrorCard` (with action buttons), offline badge, and pagination button (`More stories`).
- **Accessibility:** Consistent `testTag` attributes (`home_v2_feed_list`, `discover_article_card_*`, `discover_filter_*`), content descriptions on icons, and Material `IconButton` touch targets. `DiscoverNativeAdCard` uses `48.dp` min-height CTA button.
- **Ad Placement Suitability:** **High suitability.** The uniform `16:9` editorial `LazyColumn` card cadence supports in-feed native ads naturally between news stories (e.g., every 4 articles) without redesigning Home, provided ads carry clear `"Ad"` / `"Sponsored"` labels, `AdChoicesView`, zero placement next to the omnibox/navigation chrome, and exclusion from Incognito, Offline, and Saved tabs.

---

## 6. AdMob Readiness Audit

*(Reflecting exact on-disk state, including the unverified test-ads draft created prior to this audit.)*

- **Currently Active Ad State:** **Test Ads Draft Present (`TEST_MODE = true`), Unverified.** Zero live ad unit IDs exist anywhere in the codebase (`PRODUCTION_NATIVE_AD_UNIT_ID = ""`).
- **No other ad formats present:** No banner, interstitial, rewarded, or app-open ad implementations exist.

### AdMob Readiness Checklist

| Checklist Item | Status | Evidence & Details |
|---|---|---|
| `INTERNET` & `ACCESS_NETWORK_STATE` | **Ready** | `AndroidManifest.xml:6-7` |
| `com.google.android.gms.permission.AD_ID` | **Ready** *(draft)* | `AndroidManifest.xml:27` |
| `play-services-ads` Dependency | **Not Verified** | `25.6.0` added in `gradle/libs.versions.toml:53` & `app/build.gradle.kts:181`; Gradle resolution/build timed out (`504`). |
| `com.google.android.gms.ads.APPLICATION_ID` | **Ready** *(test ID)* | Official test ID in `AndroidManifest.xml:57` (must be replaced with real ID via `manifestPlaceholders` before Play release). |
| Async SDK Initialization | **Not Verified** | `VeyraAdMobManager.initializeAsync(this)` called in `VeyraApplication.kt:19` on `Dispatchers.IO`; `OPTIMIZE_INITIALIZATION` / `OPTIMIZE_AD_LOADING` flags set. Runtime behavior untested. |
| Native Ad Classes & `NativeAdView` | **Not Verified** | `AdMobConfig.kt`, `VeyraAdMobManager.kt`, `DiscoverNativeAdController.kt`, `DiscoverNativeAdCard.kt` exist on disk; unbuilt. |
| Home Feed Interleaving & Deduplication | **Not Verified** | `HomeScreen.kt` interleaves 1 ad per 4 items, skips Incognito/Offline/Saved, filters out `Failed` slots to avoid empty `14.dp` gaps. Unbuilt. |
| Lifecycle & Memory Cleanup | **Needs Work** | `DiscoverNativeAdController` destroys `NativeAd` on `DisposableEffect` dispose, slot pruning, and cache eviction (`MAX_CACHED_NATIVE_ADS = 8`). Needs runtime LeakCanary/memory check alongside GeckoView + `llama.cpp`. |
| **UMP Consent SDK (GDPR / CCPA)** | **Missing** | `user-messaging-platform` is **not present** anywhere in the repo. Required before production EEA/UK/CA ad serving. |
| **Privacy Policy & Play Data Safety** | **Needs Work** | `PRIVACY.md` does **not** mention AdMob, `AD_ID`, or advertising data. Must update `PRIVACY.md`, hosted Privacy Policy URL, `app-ads.txt`, and Play Data Safety. |
| **Premium Ad-Free Gating** | **Missing** | `HomeScreen.kt` does **not** currently gate native ads by `premiumEntitlement.isPremiumUnlocked()`, and `PremiumFeature` enum does not yet list an Ad-Free benefit. |
| **Release Signing & Play AAB (`bundleRelease`)** | **Needs Work** | CI only runs `:app:assembleRelease` (APK), falls back to `debug.keystore.base64` if `KEYSTORE_BASE64` is unset, and `versionCode` is static (`1`). |
| **Target SDK 36 Compatibility** | **Not Verified** | `compileSdk = 36.1`, `targetSdk = 36`, edge-to-edge enabled. In-feed native ads avoid bottom-bar overlap, but runtime testing on API 36 has not occurred. |
| **First-Launch Prompt Sequencing** | **Needs Work** | `MainActivity.kt` chains Default Browser Role + `POST_NOTIFICATIONS` + silent Google Sign-In. Future UMP consent form must be queued *after* those finish. |

---

## 7. Firebase and Backend Audit

| Component | Configuration / Endpoint | Security & Code Review |
|---|---|---|
| **Firebase Project** | `app/google-services.json` (package `com.veyra.aurastudio`, Web OAuth `client_type: 3`, project ID referenced in `wrangler.toml` as `gen-lang-client-0843144820`; API key omitted) | Verified presence & structure in `.github/workflows/build-release-apk.yml:45-83`. `googleServices.missing.passthrough=true` enabled in `gradle.properties:28`. |
| **Firestore Rules** | `firestore.rules` (325 lines), DB ID `ai-studio-android-aurabrow-b7d83bda-7e73-4aac-9987-647730580bf6` (`firebase.json:4`) | Strong zero-trust rules: default deny-all, strict owner UID checks, field whitelists, SHA-256 hash validation, and `allow read, write: if false` on server-only collections (`developer_*`, `veyra_accounts`, `veyra_services`, `admin_audit_logs`) and `create/update/delete: if false` on crawler/verification outputs. |
| **Firebase Auth** | `auth/FirebaseAuthRepository.kt` + Credential Manager | Uses `GetSignInWithGoogleOption` / silent sign-in. No anonymous auth relied on for admin/payments. |
| **`veyra-admin-api`** | `backend/veyra-admin-api/src/index.js` (`2,510` lines), `wrangler.toml`, D1 `ADMIN_DB` (`veyra-admin-db`) | Uses `[[services]]` bindings (`WEBMASTER_SERVICE`, `PAYMENTS_SERVICE`) to avoid Cloudflare Error `1042` same-account fetch blocks. **Repo file `backend/veyra-admin-api/wrangler.toml:25` still contains placeholder `<replace-with-d1-database-id>`** (CI resolves/creates UUID at deploy time). `SUPER_ADMIN_EMAIL = "auracommunityact@gmail.com"`. |
| **`veyra-webmaster-api`** | `backend/veyra-webmaster-worker.js` (`3,637` lines), `backend/wrangler.toml`, cron `*/5 * * * *` | SSRF guards (RFC1918/loopback/link-local/DNS rebinding), XXE/DOCTYPE-safe XML sitemap parser, `robots.txt` precedence, hashed verification tokens. **Config discrepancy:** `backend/wrangler.toml:9` sets `ADMIN_EMAILS = "support@auracommunityact.me"` (differs from `veyra-admin-api`'s `SUPER_ADMIN_EMAIL = "auracommunityact@gmail.com"`). |
| **`veyra-payments-api`** | `backend/cloudflare-worker-verification-reference.js` (`2,097` lines), `backend/wrangler.payments.example.toml`, KV `SUBSCRIPTIONS_KV` | Zero Razorpay secrets in Android app; all API/webhook secrets strictly in Cloudflare Worker Secrets (`deploy-veyra-payments.yml` rejects committed `rzp_live_`/`rzp_test_` literals). Uses Firebase ID token verification. |
| **Developer & Account Gateways** | `backend/developer-gateway.js` (`995` lines), `backend/account-admin-gateway.js` (`720` lines) | API keys hashed server-side; Playground client enforces HTTPS (`SafeHttpClient`) and header-only auth. |
| **Client Error Handling** | `AdminApiService.kt`, `DeveloperPlaygroundClient.kt`, `VeyraPaymentsApiClient.kt` | Strict HTTP `401`/`403` handling, no client-supplied role spoofing, no token logging. |
| **Live Backend Health** | Not executed during this read-only audit | `/health` handlers verified via Node tests (`63/63` passed). Live deployment parity across all 3 Cloudflare Workers requires manual check in Cloudflare dashboard. |

---

## 8. Security and Privacy Audit

*(No secret values are reproduced below.)*

| Finding | Severity | Status / Evidence | Notes & Recommendation |
|---|---|---|---|
| **Outdated `PRIVACY.md` omits connected services & AdMob** | **High** | `PRIVACY.md` (lines 1–52) | Still describes v1.0.0 as strictly local-first with zero server features. Does not disclose Firebase Auth, Razorpay, Open-Meteo, RSS Discover, Webmaster/Admin APIs, or AdMob/`AD_ID`. Update before Play release. |
| **Admin email allowlist mismatch across Workers** | **Medium** | `backend/veyra-admin-api/wrangler.toml:6` vs `backend/wrangler.toml:9` | `SUPER_ADMIN_EMAIL` is `auracommunityact@gmail.com` while `ADMIN_EMAILS` is `support@auracommunityact.me`. Confirm intended RBAC alignment across workers. |
| **Missing UMP consent flow while `AD_ID` is declared** | **High** *(if released live)* | `AndroidManifest.xml:27`, no UMP SDK | Acceptable for local `TEST_MODE = true` testing only. Production release requires GDPR/CCPA consent (UMP) and Play Data Safety updates. |
| **`android:usesCleartextTraffic="true"`** | **Medium** | `AndroidManifest.xml:54` | Needed for general HTTP browsing & captive-portal checks (`connectivitycheck.gstatic.com`, `neverssl.com`). Consider adding `network_security_config.xml` to restrict cleartext strictly outside VEYRA API hosts. |
| **Saved Passwords vault omitted from backup exclusions** | **Low** | `backup_rules.xml`, `data_extraction_rules.xml` vs `SavedPasswordsRepository.kt:27` | `veyra_passwords_vault` and `veyra_passwords_meta_prefs.xml` are not excluded from cloud backup/device transfer. Ciphertext is Android Keystore AES-256-GCM bound (unreadable on another device anyway), so add exclusions for clean restore behavior. |
| **Exported `VeyraPrivateDocumentsProvider` & `WebAppActivity`** | **Informational** | `AndroidManifest.xml:137,155` | Properly constrained: `DocumentsProvider` requires `android.permission.MANAGE_DOCUMENTS`; `MainActivity` and `WebAppActivity` must be exported for launcher/browser/PWA intents. |
| **`REQUEST_INSTALL_PACKAGES` permission** | **Medium** *(Play Review)* | `AndroidManifest.xml:13` | Required for user-initiated APK downloads; strictly reviewed by Google Play Policy and requires clear declaration/justification. |
| **Release APK workflow fallback to debug keystore** | **Medium** | `.github/workflows/build-release-apk.yml:133-143` | Falls back to `debug.keystore.base64` if `KEYSTORE_BASE64` secret is missing. Acceptable for sideload test APKs, **unsafe for Play Store** — create a separate strict AAB workflow. |
| **Hardcoded credentials scan** | **Informational** | Repo-wide grep (excluding keystores) | **0 hardcoded secrets found.** Only hits for `BEGIN PRIVATE KEY` were PEM parser stripping in `veyra-webmaster-worker.js:796` and an ephemeral test key in `veyra-webmaster-worker.test.mjs:770`. |
| **Legacy WebView security settings** | **Informational** | `PrivacyManager.kt:49-124` | `allowFileAccess=false`, `allowContentAccess=false`, `allowFileAccessFromFileURLs=false`, `allowUniversalAccessFromFileURLs=false`, `safeBrowsingEnabled=true`. Hardened correctly. |
| **Sensitive data logging check** | **Informational** | `grep` on `Log.*` calls | Checked matches in `FirebaseIdTokenProvider.kt`, `FirebaseAuthRepository.kt`, `AdminViewModel.kt`, `AdminApiService.kt`, `DeveloperPlaygroundClient.kt`: none log raw ID tokens, passwords, session tokens, or API keys. |
| **Data deletion & local encryption** | **Informational** | `DeleteBrowsingDataSheet.kt`, `PrivateStorageCryptoEngine.kt`, `VeyraAiChatDatabase.kt`, `AuthViewModel.kt` | Clear browsing data sheet, Ghost Panic wipe, Android Keystore AES-256-GCM vaults, SQLCipher AI chat DB, and account deletion string/UI exist. |
| **Zero-trust Firestore & Payment security** | **Informational** | `firestore.rules`, `.env.example`, `deploy-veyra-payments.yml` | Strong rules; zero Razorpay secrets in Android APK or `BuildConfig`. |

---

## 9. Performance and Stability

*(Static analysis only — **no runtime profiling, LeakCanary, Macrobenchmark, or device tests were executed**.)*

- **Memory Footprint & Native Pressure:** Combining **Mozilla GeckoView `153`**, **local `llama.cpp` / Gemma 4 JNI**, and **Google Mobile Ads SDK** (which starts Chromium Android `WebView` internally) creates notable RAM pressure on mid-range `arm64-v8a` phones. Calling `VeyraAdMobManager.initializeAsync` off the main thread helps cold start, but native ad caching should remain bounded (`MAX_CACHED_NATIVE_ADS = 8`) and ideally release cached ads under `onTrimMemory(TRIM_MEMORY_RUNNING_LOW)`.
- **Main-Thread Safety:** Network calls inspected in `AdminApiService.kt`, `DeveloperPlaygroundClient.kt`, `VeyraAdMobManager.kt`, and `OpenMeteoApiService.kt` use `Dispatchers.IO` / Retrofit `suspend`. Room queries use coroutines/Flow.
- **Compose Recomposition & Lists:** `HomeScreen.kt` uses stable keys (`entry.stableKey`), `contentType` tagging, `remember`, and `derivedStateOf` for pagination. Note: `HomeScreen.kt` currently checks `nativeAdController?.stateFor(entry.slotKey)` inside the `LazyColumn` scope during `visibleFeedEntries.filter { ... }`; because `mutableStateMapOf` is snapshot-backed, any slot state update re-runs the filter lambda (cheap for typical 20–40 items, still worth monitoring on large feeds).
- **WebView / GeckoView & Ad Lifecycle:** `DiscoverNativeAdController` uses `WeakReference<Context>` for the `Activity`, destroys replaced/pruned/evicted `NativeAd` objects on the main thread, and handles late callbacks after `releaseAll()`. In `DiscoverNativeAdCard.kt`, `boundNativeAd === nativeAd` prevents redundant `setNativeAd()` re-binds during theme updates.
- **Image Loading & Pagination:** Coil (`2.7.0`) handles disk/memory caching + crossfade for Discover images; auto-pagination triggers at `totalItems - 3`.
- **Crash-Prone Paths / Error Handling:** `VeyraAdMobManager` and `DiscoverNativeAdController` wrap SDK initialization and `AdLoader` execution in `try/catch (Throwable)` with structured error logging so missing Play Services or ad failures gracefully hide the slot instead of crashing `MainActivity`.
- **Build-Time Dependency Risk:** `app/src/main/cpp/CMakeLists.txt` downloads `llama.cpp` from GitHub via `FetchContent` during native builds; CI/offline environments without GitHub archive access or caching can hit slow builds or timeouts.

---

## 10. Build and Testing Audit

| Check / Command | Result | Details |
|---|---|---|
| **Backend Node.js Unit Tests** (`node --test backend/veyra-admin-api/test/admin-worker.test.mjs backend/veyra-webmaster-worker.test.mjs backend/veyra-webmaster-override.test.mjs backend/account-admin-gateway.test.mjs backend/developer-gateway.test.mjs backend/cloudflare-worker-payment-links.test.mjs backend/cloudflare-worker-subscriptions.test.mjs`) | **PASSED (`63 / 63`)** | `0` failed, `0` skipped, duration `4697ms`. Covers Admin D1/RBAC/Service Bindings, Webmaster override, SSRF/DNS rebinding, XXE sitemap parsing, crawler pipeline, Developer Gateway, and Razorpay links/subscriptions. |
| **Android Build (`compile_applet`, attempt 1)** | **FAILED (Timeout)** | `504 Gateway Time-out` from platform build proxy (no Kotlin/Gradle compiler errors returned). |
| **Gradle Kotlin Compile (`./gradlew :app:compileDebugKotlin --no-daemon --max-workers=2`)** | **FAILED (Timeout)** | `DEADLINE_EXCEEDED` / HTTP `504` from container `exec-stream` proxy. |
| **Container Process Check (`ps -ef`)** | **FAILED (Rate Limit)** | HTTP `429 RESOURCE_EXHAUSTED` during container load. |
| **Android Build (`compile_applet`, attempt 2)** | **FAILED (Timeout)** | `504 Gateway Time-out` from platform build proxy. |
| **Android Unit / Robolectric Tests (`:app:testDebugUnitTest`)** | **Not Executed** | Blocked by build container timeouts; `54` test files exist under `app/src/test/java/com/example/`. |
| **Android Lint (`:app:lintDebug`)** | **Not Executed** | Blocked by build container timeouts; CI skips `lintVitalRelease` (`build-release-apk.yml:163-165`). |
| **Release Build / AAB (`:app:bundleRelease`)** | **Not Executed / Missing Workflow** | Repo CI only executes `:app:assembleRelease` (APK). No AAB workflow exists. |
| **Runtime / Device / Emulator Tests** | **Not Executed** | No Android Emulator or ADB available in this environment. |

**Bottom Line:** Backend Node.js tests are **verified passing (`63/63`)**. Android compilation (`play-services-ads:25.6.0` + new `ads/` draft) is **NOT verified** because of environment `504`/`429` timeouts.

---

## 11. Known Issues and Technical Debt

### Critical / High Priority
1. **Unverified Android Build with AdMob Draft:** Gradle compilation timed out (`504`/`429`) before verifying `play-services-ads:25.6.0` resolution, manifest merging, and Kotlin compilation.
2. **Missing UMP Consent Flow (`user-messaging-platform`):** Mandatory before serving live ads in EEA/UK/CA.
3. **Outdated `PRIVACY.md` & Missing `app-ads.txt`:** `PRIVACY.md` must disclose Firebase Auth, Razorpay, Open-Meteo, RSS Discover, Webmaster/Admin APIs, and AdMob/`AD_ID`.
4. **No Play Store AAB Workflow / Static `versionCode = 1`:** `build-release-apk.yml` only builds APK and can fall back to `debug.keystore.base64`.

### Medium Priority
5. **Ad Blocker vs. Native Ads UX Conflict:** `PrivateDnsMode.AUTOMATIC` (AdGuard DoH + `doubleclick.net`/`googlesyndication.com` blocklist) is ON by default inside GeckoView. Users expecting zero ads may be surprised unless disclosure clearly distinguishes *website browsing protection* from *app UI ads*.
6. **Premium Ad-Free Gating Missing:** `HomeScreen.kt` does not yet pass `premiumEntitlement` from `MainActivity.kt:1429` to suppress ads for paid subscribers, and `PremiumFeature` enum lacks an Ad-Free entry.
7. **Admin Email Discrepancy:** `backend/veyra-admin-api/wrangler.toml` (`auracommunityact@gmail.com`) vs `backend/wrangler.toml` (`support@auracommunityact.me`).
8. **Placeholder D1 ID in Git:** `backend/veyra-admin-api/wrangler.toml:25` uses `<replace-with-d1-database-id>` (relies on CI resolution/secret).
9. **Backup Rules Omission:** `veyra_passwords_vault` and `veyra_passwords_meta_prefs.xml` are not listed in `backup_rules.xml` / `data_extraction_rules.xml`.
10. **First-Launch Dialog Sequencing:** Future UMP consent form must wait until Default Browser Role, `POST_NOTIFICATIONS`, and onboarding dialogs complete.
11. **`isMinifyEnabled = false` & Skipped `lintVitalRelease`:** Release builds skip R8 shrinking and vital lint checks.
12. **`FetchContent` Network Dependency in CMake:** `CMakeLists.txt` downloads `llama.cpp` dynamically if not cached locally.

### Low Priority / Documentation Debt
13. **Severely Outdated Docs:** `README.md` and `CHANGELOG.md` still cite GeckoView `135.0.20250216192613`, API 24+, and old Start Page shortcuts.
14. **Unused `razorpay-checkout` Catalog Entry & `HomeScreen` `itemsIndexed` Import:** Minor cleanup items.
15. **`arm64-v8a`-Only ABI Filter:** Prevents installing on x86_64 emulators without ARM translation.
16. **Large Single-File Components:** `MainActivity.kt` (`2,312` lines), `HomeScreen.kt` (`1,505`+ lines), `veyra-webmaster-worker.js` (`3,637` lines), `backend/veyra-admin-api/src/index.js` (`2,510` lines) raise maintenance complexity.

---

## 12. Recommended AdMob Integration Plan

*(For safe production completion — **no changes were made during this audit**.)*

1. **Architecture:** Keep the centralized `com.example.ads` package (`AdMobConfig`, `VeyraAdMobManager`, `DiscoverNativeAdController`) + `DiscoverNativeAdCard` (`AndroidView` wrapping official `NativeAdView`, `MediaView`, `AdChoicesView`). Keep `TEST_MODE = true` until production sign-off.
2. **Files Requiring Final Production Updates:**
   - `gradle/libs.versions.toml` & `app/build.gradle.kts`: Add `com.google.android.ump:user-messaging-platform` alongside `play-services-ads:25.6.0`; move AdMob App ID into `manifestPlaceholders["admobAppId"]` (test ID in `debug`, secret/env-injected production ID in `release`).
   - `app/src/main/AndroidManifest.xml`: Reference `${admobAppId}` in `com.google.android.gms.ads.APPLICATION_ID`.
   - `app/src/main/java/com/example/MainActivity.kt`: Pass `premiumEntitlement` into `HomeScreen(...)`, trigger UMP consent check cleanly *after* onboarding/OS prompts finish, and forward `onTrimMemory` to release cached ads under RAM pressure.
   - `app/src/main/java/com/example/premium/PremiumModels.kt`: Add `AD_FREE_EXPERIENCE` to `PremiumFeature` if Premium unlocks ad-free browsing.
   - `app/src/main/java/com/example/ui/home/HomeScreen.kt`: Gate `shouldIncludeNativeAds` with `!premiumEntitlement.isPremiumUnlocked() && !isPrivate && !ghostSession.isActive && !isPcModeSession && canRequestAds`.
   - `app/src/main/java/com/example/ui/settings/`: Add a conditional "Ad Privacy Settings" item (visible only when UMP reports `isPrivacyOptionsRequired == true`).
3. **Test vs. Production Configuration:** Enforce via `BuildConfig.DEBUG` / `manifestPlaceholders` so debug builds *always* request test ads and live ads fail closed if production IDs are blank. Never click live ads during QA.
4. **Conflict Mitigation:** Clearly disclose in Private DNS settings that the built-in blocker shields *web browsing inside GeckoView tabs*. Collapse zero-fill slots completely (already done via pre-filtering `Failed` entries so zero `14.dp` gap remains).
5. **Lifecycle & Memory Cleanup:** Destroy `NativeAd` instances on `DisposableEffect` disposal, filter changes (`pruneUnusedSlots`), `MAX_CACHED_NATIVE_ADS` eviction, and low-memory trims. Keep `PrivacyManager.isLegacyWebViewInitialized` untouched so Chromium singleton cleanup does not disrupt AdMob.
6. **Consent & Policy:** Publish updated `PRIVACY.md` + web Privacy Policy, host `app-ads.txt` on the verified developer domain, declare `AD_ID` & advertising diagnostics in Play Console Data Safety, and complete `REQUEST_INSTALL_PACKAGES` justification.

---

## 13. Final Audit Summary

### Feature Counts (Calculated Directly from Section 4 — 24 Total)

| Status Category | Exact Count | Features |
|---|---|---|
| **Implemented** | **19** | Home Screen, News & Discover, Live Weather, VEYRA Search, Web Browsing & Tabs, Bookmarks/History/Closed Tabs, Download Manager & APK Installer, Incognito Mode, Ghost Mode, Private DNS & Ad Blocker, Private Encrypted Storage, Saved Passwords Vault, Reading Mode, PWA/WebApp Host & Shortcuts, Webmaster Tools, Developer Center & API Playground, Profile & Auth, Settings/Permissions/Notifications, Admin Control Center |
| **Partially Implemented** | **3** | Offline AI Assistant & Local Models, AI Download Center, Premium & Subscriptions |
| **UI Only** | **0** | None |
| **Planned (Feature-Flagged)** | **1** | PC Mode / Ubuntu Desktop Shell (`PC_MODE_ENABLED = false`) |
| **Broken** | **0** | None verified broken in static code |
| **Not Verified** | **1** | Google AdMob Native Test Ads draft (unbuilt due to `504`/`429` timeouts) |
| **Total Inspected** | **24** | — |

### Overall Assessment
- **Project Health:** **Strong architecture & security posture** (zero-trust Firestore rules, AES-256-GCM vaults, SQLCipher AI DB, zero hardcoded secrets, `63/63` backend Node tests passing), paired with significant **documentation drift** and a **large single-module surface**.
- **Build Status:** **Backend Node tests PASSED (`63/63`). Android Gradle build UNVERIFIED** (blocked by platform `504 Gateway Time-out` / `429 RESOURCE_EXHAUSTED` — not a confirmed compiler error).
- **Security Concerns:** No critical secret leaks found. Primary gaps are outdated `PRIVACY.md`, missing UMP consent flow prior to live ads, admin email mismatch across two Workers, `usesCleartextTraffic="true"` scope, and backup-rule omission for `veyra_passwords_vault`.
- **AdMob Readiness Assessment:** **Architecturally Ready for Native Test Ads, NOT Yet Production-Ready.** Home Discover's `LazyColumn` fits native ads cleanly without redesign, and the `TEST_MODE = true` draft already exists on disk — but it cannot be declared ready until a clean Gradle build + `arm64-v8a` runtime test pass, UMP consent is added, Premium ad-free gating is wired, and Play Store policies/AAB workflow are finalized.

### Top 10 Recommended Next Actions
1. Run `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest` in a healthy build environment (or GitHub Actions) to verify the existing AdMob Native Test Ads draft compiles and passes tests.
2. Test native test ads visually on an `arm64-v8a` device/emulator (Light, Dark, Incognito exclusion, zero-fill collapse, scrolling deduplication).
3. Wire `premiumEntitlement.isPremiumUnlocked()` into `HomeScreen.kt` (and decide whether to add `AD_FREE_EXPERIENCE` to `PremiumFeature`).
4. Add Google **UMP SDK (`user-messaging-platform`)**, sequenced after Default Browser Role / `POST_NOTIFICATIONS` / onboarding prompts, plus a Settings "Ad Privacy Options" button.
5. Switch `APPLICATION_ID` to `manifestPlaceholders` (test ID in `debug`, secret/env-injected real ID in `release`).
6. Update `PRIVACY.md`, hosted Privacy Policy, Play Data Safety form, and publish `app-ads.txt`.
7. Align `ADMIN_EMAILS` in `backend/wrangler.toml` with `SUPER_ADMIN_EMAIL` in `backend/veyra-admin-api/wrangler.toml` and verify live `/health` responses across all 3 Workers.
8. Add a dedicated Play Store `:app:bundleRelease` (AAB) GitHub Actions workflow using the real upload keystore (no debug fallback) and increment `versionCode`/`versionName`.
9. Add `veyra_passwords_vault` and `veyra_passwords_meta_prefs.xml` to `backup_rules.xml` and `data_extraction_rules.xml`, and add a scoped `network_security_config.xml`.
10. Refresh `README.md` and `CHANGELOG.md` to accurately reflect `minSdk 26`, GeckoView `153`, Homepage V2, and current modules.
