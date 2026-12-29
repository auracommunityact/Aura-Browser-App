# VEYRA Browser

**Explore Beyond Limits.**  
*A new vision of the digital world.*

Published by **Aura Community ACT**  
Package ID: `com.veyra.aurastudio` • Version: `1.0.3` (Build 4) • Platform: Android (API 26+)

---

## Overview

**VEYRA Browser** is a modern, privacy-conscious, dark-first Android web browser powered by **Mozilla GeckoView**, **Kotlin**, and **Jetpack Compose**. Every webpage is rendered directly through Mozilla's native Gecko engine (`GeckoRuntime`, `GeckoSession`, `GeckoView`), providing full modern web compatibility, reliable authentication and popup sessions, and local-first privacy controls.

## Documentation

- **[Product Documentation](DOCUMENTATION.md)** — Complete user-facing feature reference, navigation map, settings guide, and implementation status.
- **[Privacy Policy](PRIVACY_POLICY.md)** — Data collection, local storage, third-party services, permissions, and account deletion disclosures (draft pending publisher/legal review).
- **[Terms of Service](TERMS_OF_SERVICE.md)** — Usage rules, AI disclaimers, Premium subscription terms, and legal notices (draft pending publisher/legal review).

## Key Features

- **Mozilla GeckoView Engine (`135.0.20250216192613`)**: Real native web rendering with process-wide singleton `GeckoRuntime`, per-tab `GeckoSession`, `NavigationDelegate`, `ProgressDelegate`, `ContentDelegate`, `PromptDelegate`, and `PermissionDelegate`.
- **VEYRA Dark-First Visual System**: Built around Midnight Navy (`#071522`), Deep Blue (`#0A2238`), Electric Cyan (`#00CFFF`), and Ice White (`#EAFBFF`), paired with **Space Grotesk** headings and **Inter** body typography. Supports Dark, Light, System, and Private palettes plus customizable Accent Color presets.
- **Flexible Browsing Interface**: Top or bottom address bar layout, HTTPS/HTTP security indicators, loading progress indicator, Find in Page, Desktop Site mode, Share, file uploads via Android SAF, and Chrome Custom Tab handoff.
- **Tab Management & Private Browsing**: Multiple independent `GeckoSession` tabs with live thumbnails, tab restore, Close All, and isolated Private tabs (`usePrivateMode(true)`) that do not save local browsing history or new bookmarks.
- **Customizable Start Page**: Search bar with voice search, user-editable website shortcuts, recently visited pages, bookmarks strip, and live overview stats.
- **Local-First Library**: Room-backed Bookmarks (add, edit, delete, folders, search), Browsing History (search, timestamps, delete/clear), Recently Closed Tabs, and Download Manager (live progress, file size, open, share, cancel/delete).
- **Complete Privacy & Permission Controls**: Enhanced Tracking Protection, HTTPS-Only mode, cookie controls, two-level Android OS + per-origin website permissions (Camera, Microphone, Location, Notifications, Popups, JS), cache clearing, and diagnostics.

## Architecture

```
app/src/main/java/com/example/
├── MainActivity.kt               # Edge-to-edge host: Splash -> Onboarding -> Browser
├── browser/                      # GeckoRuntimeProvider, AuraGeckoSessionFactory, OAuth & diagnostics
├── designsystem/                 # Reusable VEYRA M3 components (VeyraTopBar, VeyraAddressBar, etc.)
├── navigation/                   # Type-safe screen destinations
├── tabs/                         # Multi-session TabManager & BrowserTab state
├── bookmarks/                    # Local-first Room BookmarkRepository
├── history/                      # Local-first Room HistoryRepository
├── downloads/                    # Android DownloadManager integration + live metrics
├── privacy/                      # ClearDataOptions & storage cleanup
├── permissions/                  # Two-level Android + per-origin website permissions
├── notifications/                # Android NotificationChannel & Notification Center
├── settings/                     # DataStore BrowserPreferencesRepository
├── database/                     # Room database, entities, DAOs & migrations
└── ui/                           # Splash, Onboarding, Home, Browser, Tabs, Library, Settings, Theme
```

## Build & Test Instructions

1. Ensure Android SDK (API 36) and JDK 11+ are configured.
2. Build debug APK:
   ```bash
   gradle :app:assembleDebug
   ```
3. Run unit & Robolectric tests:
   ```bash
   gradle :app:testDebugUnitTest
   ```
4. Build release APK (configure keystore environment variables `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`):
   ```bash
   gradle :app:assembleRelease
   ```

## Open-Source Acknowledgments

- **Mozilla GeckoView** — Mozilla Public License 2.0 (MPL-2.0)
- **AndroidX, Jetpack Compose, Room, DataStore & Kotlin** — Apache License 2.0
- **Coil** — Apache License 2.0
- **Space Grotesk & Inter Typefaces** — SIL Open Font License 1.1
