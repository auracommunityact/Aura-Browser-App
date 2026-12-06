# Changelog

All notable changes to **VEYRA Browser** (`com.veyra.aurastudio`), published by **Aura Community ACT**, are documented in this file.

## [1.0.0] - Initial Release

### Brand & Design System
- Established official **VEYRA Browser** identity (`com.veyra.aurastudio`, tagline *"Explore Beyond Limits."*).
- Created dark-first Material 3 visual system anchored on Midnight Navy (`#071522`), Deep Blue (`#0A2238`), Electric Cyan (`#00CFFF`), and Ice White (`#EAFBFF`), plus Ice Light, System, Private Mode, and 4 customizable Accent Color presets.
- Integrated bundled **Space Grotesk** (headings) and **Inter** (body) typography.
- Built custom adaptive and legacy launcher icons featuring the VEYRA geometric emblem.
- Created reusable VEYRA Design System components (`VeyraTopBar`, `VeyraAddressBar`, `VeyraSearchBar`, `VeyraBottomNavigation`, `VeyraTabCard`, `VeyraBookmarkCard`, `VeyraHistoryItem`, `VeyraDownloadCard`, `VeyraSettingsItem`, `VeyraPrimaryButton`, `VeyraIconButton`, `VeyraLoadingIndicator`, `VeyraEmptyState`, `VeyraErrorState`).

### Browser Engine (Mozilla GeckoView)
- Integrated **Mozilla GeckoView `135.0.20250216192613`** with singleton `GeckoRuntime` and per-tab `GeckoSession`.
- Implemented `NavigationDelegate`, `ProgressDelegate`, `ContentDelegate`, `PromptDelegate`, and `PermissionDelegate` with live popup windows, JS prompts, file uploads, downloads, HTTPS-Only mode, Enhanced Tracking Protection, page zoom scaling, and autoplay controls.

### Screens & Features
- **Splash Screen**: Subtle cyan animation over Midnight Navy canvas with smooth handoff.
- **Onboarding**: 4-step introduction covering GeckoView browsing, clean UI, privacy controls, and transparent permissions.
- **Home Screen**: Search/URL omnibox with voice search, customizable shortcuts (add/remove), recently visited sites, bookmarks strip, live browsing overview, and bottom navigation.
- **Browser Screen**: Real GeckoView viewport with configurable top/bottom address bar layout, HTTPS indicator, Find in Page, Desktop Site toggle, Share, Custom Tab handoff, and site permissions sheet.
- **Tab Switcher & Private Browsing**: Independent standard and private tab collections with live previews, restore closed tabs, and honest private mode disclosures.
- **Library**: Bookmarks (add/edit/delete/folders/search), History (search/timestamps/clear), Downloads (real progress, size, open, share, cancel/delete), and Closed Tabs.
- **Complete Settings**: General, Appearance, Privacy & Security, Browsing, Advanced (cache clear, diagnostics, GeckoView engine info), and About (version, publisher, open-source notices, privacy policy, terms, contact).
