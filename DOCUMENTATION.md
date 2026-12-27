# VEYRA Browser Documentation

> Official public product, feature, navigation, and user guide for **VEYRA Browser**, published by **AURA COMMUNITY ACT**.  
> This documentation reflects the verified features and behavior of the **Android v1.0.1** public release (`versionCode 2`).

---

## 1. About VEYRA

| Attribute | Value |
|---|---|
| **Official Application Name** | VEYRA (VEYRA Browser) |
| **Publisher** | AURA COMMUNITY ACT |
| **Application Version** | 1.0.1 (build 2) |
| **Supported Platform** | Android (Android 8.0 / API 26 and newer; `arm64-v8a` devices) |
| **Rendering Engine** | Mozilla GeckoView (native Gecko engine) |
| **Official Website** | https://veyra.auracommunityact.me/ |
| **Official Account Deletion Page** | https://veyra.auracommunityact.me/delete-account/ |
| **Official Tagline** | *Explore Beyond Limits.* |
| **Brand Vision** | *A new vision of the digital world.* |

**Purpose & Overview:**  
VEYRA Browser is a privacy-conscious, dark-first Android web browser powered by Mozilla GeckoView. It combines everyday web browsing, multi-tab management, local-first bookmarks and history, configurable privacy and security controls, a background download manager, an independent search & webmaster workspace (**VEYRA Search**), optional **VEYRA Premium** protections, and an on-device **AI Helper** powered by a downloadable offline language model.

**Account Requirement:**  
No account is required for standard web browsing, tabs, bookmarks, history, downloads, Private (Incognito) Mode, or on-device AI Helper. Signing in is optional and unlocks account-linked features such as **VEYRA Search Webmaster Tools** and **VEYRA Premium** subscriptions.

---

## 2. Application Overview

VEYRA Browser is organized around four primary user hubs plus a full Settings hierarchy:

1. **Home (New Tab Page):** Address/search bar with voice search, customizable quick shortcuts, bookmarks strip, optional live weather widget, entry points to **AI Helper** and **VEYRA Search**, and a scrollable **Discover** news feed (with clearly labeled sponsored/native ad slots when enabled in standard, non-private mode).
2. **Browser View:** Live Mozilla GeckoView webpage viewport, security/site-info indicator, top/navigation toolbar, Find in Page, Reading Mode, page sharing, shortcut/PWA pinning, contextual AI actions (summarize, explain, translate, ask about page), and per-site permission prompts.
3. **Tab Switcher & Library:**
   - **Tabs:** Open standard and isolated Private/Ghost tabs, switch between tabs, or close tabs.
   - **Library:** Unified workspace with four sections — **History**, **Bookmarks**, **Downloads**, and **Closed Tabs**.
4. **VEYRA Search Hub:** Dedicated 4-tab experience (**Home**, **Search**, **Webmaster**, **Profile**) for independent web/image/news search, website verification/sitemap management, and local profile preferences.
5. **Settings:** Five top-level categories — **Account**, **Basics**, **Privacy & Security**, **Appearance & UX**, and **Advanced** — with a live settings search bar.

---

## 3. Complete Feature Directory

### Standard Browsing & Navigation

#### Address Bar & Unified Search
- **What it does:** Lets users enter website URLs or search queries directly from Home or Browser View, with autocomplete suggestions, recent searches, and copied-link detection.
- **How it works:** Detects whether input is a URL or search query; upgrades HTTP URLs to HTTPS when **Always Use Secure Connections** is enabled.
- **Location:** Home → Search Bar; Browser → Top Address Bar.
- **How to use:** Tap the search/address bar, type a URL or query (or tap the microphone icon for voice search), and submit.
- **Available settings:** Default search engine (`Settings → Basics → Search → Search Engine`), HTTPS-First (`Settings → Privacy & Security → Browsing Data & Protection → Always Use Secure Connections`).
- **Limitations:** Voice search relies on Android's installed speech recognition service.
- **Status:** **IMPLEMENTED**

#### Voice Search (Browser)
- **What it does:** Converts spoken words into a browser or VEYRA Search query using Android's system speech recognition dialog.
- **Location:** Home → Search Bar (microphone icon); Browser → Search Overlay (microphone icon); VEYRA Search → Search Bar (microphone icon).
- **How to use:** Tap the microphone icon, speak a query, and review or submit the transcribed search.
- **Limitations:** Requires a speech recognition provider installed on the Android device. Not available inside the AI Helper chat composer.
- **Status:** **IMPLEMENTED**

#### Search Engine Selection
- **What it does:** Selects the default search provider used by the address bar.
- **Supported engines:** **VEYRA Search**, **Google** (default), **Bing**, **DuckDuckGo**, **Yahoo**, **Brave Search**, **Yandex**, and **Custom Search Engine** (user-supplied HTTPS template).
- **Location:** `Settings → Basics → Search → Search Engine`.
- **How to use:** Open Settings → Basics → Search Engine → choose a provider (or enter a custom search URL template containing `%s` or a query parameter).
- **Limitations:** Invalid custom templates safely fall back to Google.
- **Status:** **IMPLEMENTED**

#### Tab Management & Closed Tabs
- **What it does:** Opens, switches, previews, restores, and closes multiple independent web sessions (standard and private).
- **Location:** Browser / Home → Tabs button; `Library → Closed Tabs`.
- **How to use:** Tap the Tabs icon to view open tabs, tap `+` for a new tab, switch between standard and Private tabs, or tap `Library → Closed Tabs` to restore recently closed standard tabs.
- **Available settings:** `Open External Links in New Tab`, `On Startup` (`Open New Tab Page`, `Open Custom Homepage`, `Restore Last Session`).
- **Limitations:** Private tabs are not saved to Closed Tabs or restored after closing.
- **Status:** **IMPLEMENTED**

#### Bookmarks
- **What it does:** Saves favorite webpages locally with titles, URLs, and folders.
- **Location:** Browser Menu / Address Bar → Bookmark; `Library → Bookmarks`; optional Home strip.
- **How to use:** Tap the bookmark icon on any open page to save or remove it; manage, search, edit, or organize bookmarks in `Library → Bookmarks`.
- **Available settings:** `Show Bookmarks on New Tab Page` (`Settings → Appearance & UX → Homepage Customization`).
- **Limitations:** Bookmarks are stored **locally on the device only**; cloud sync across devices is not currently active.
- **Status:** **IMPLEMENTED**

#### Browsing History
- **What it does:** Records visited standard-mode pages locally with titles, URLs, visit counts, and timestamps.
- **Location:** `Library → History`.
- **How to use:** Open Library → History to search past visits, reopen a page, or clear entries. You can also clear history via `Settings → Privacy & Security → Browsing Data & Protection → Delete Browsing Data` or `VEYRA Search → Profile → Clear History`.
- **Limitations:** Stored locally only; Private/Incognito and Ghost Mode visits are never recorded.
- **Status:** **IMPLEMENTED**

#### Download Manager & APK Installer
- **What it does:** Downloads files in the background with pause, resume, retry, progress notifications, search, and optional user-confirmed APK/APKS/XAPK installation via Android's official PackageInstaller.
- **Location:** `Library → Downloads`; `VEYRA Search → Profile → Downloads`; `Settings → Advanced → Downloads`.
- **How to use:**
  1. Tap a download link in any webpage.
  2. Monitor progress in notifications or `Library → Downloads`.
  3. Tap a completed file to open, share, inspect details, or remove it.
  4. For downloaded Android app packages, Android requires enabling "Allow from this source" and confirming installation via the system installer dialog.
- **Available settings:** Download Location (`Downloads / VEYRA`, `App-Scoped Downloads`, or custom folder via Android Storage Access Framework), `Ask Where to Save Files`. Additional preferences exist for simultaneous download limits, Wi-Fi-only / mobile data, auto-retry, battery-saver pause, large-file prompt, and notifications.
- **Limitations:** Installing APKs from websites carries inherent security risks and always requires explicit Android OS confirmation.
- **Status:** **IMPLEMENTED**

#### Find in Page, Share, Reading Mode & Shortcuts / Web Apps
- **What it does:**
  - **Find in Page:** Searches text inside the active webpage.
  - **Share:** Shares the current URL through the Android share sheet.
  - **Reading Mode:** Extracts article text into a clean, readable layout with customizable reading appearance.
  - **Home Screen Shortcuts & Web Apps (PWA):** Pins a page shortcut to the Android home screen or launches compatible web apps in a standalone window.
- **Location:** Browser → More Options Menu.
- **Limitations:** Standalone shortcut pinning depends on launcher support. Reading Mode works best on text-heavy article pages.
- **Status:** **IMPLEMENTED**

#### Desktop Site Mode
- **What it does:** Requests desktop webpage layouts instead of mobile layouts.
- **Location:** Browser Menu → Desktop Site (per-page toggle); `Settings → Appearance & UX → Website Display → Desktop Site by Default`.
- **Limitations:** Individual websites control how they respond to desktop layout requests.
- **Status:** **IMPLEMENTED**

#### PC Mode (Ubuntu Desktop Shell)
- **What it does:** An alternate landscape desktop-style shell with a virtual trackpad and cursor scaling controls.
- **Location:** Currently hidden in public release v1.0.1.
- **Limitations:** Disabled behind a release flag in v1.0.1 while refinement continues. Not visible to users in this release.
- **Status:** **PARTIALLY IMPLEMENTED** *(Hidden in v1.0.1)*

#### Discover News Feed & Live Weather
- **What it does:** Displays curated news headlines from public RSS feeds (interleaved with clearly labeled **Ad** / **Sponsored** cards when non-private native ads are active) and an optional local weather card on the Home screen.
- **Location:** Home screen.
- **How to use:** Scroll down on Home to browse Discover stories. Grant Approximate (or optional Precise) Location permission—or pick a city manually—to view local weather.
- **Limitations:** Requires internet access. Live weather uses third-party weather/geocoding services when enabled. Native ads are hidden in Private/Ghost sessions.
- **Status:** **IMPLEMENTED**

---

### Authentication & Account

#### Google Sign-In
- **Purpose:** Signs users in using Android Credential Manager and their Google account without entering a password inside VEYRA.
- **Location:** `Settings → Account → Account → Sign in / Profile → Continue with Google`.
- **How to use:**
  1. Open **Settings** (from Home, Browser Menu, or VEYRA Search → Profile).
  2. Tap **Account**.
  3. Tap **Sign in / Profile**.
  4. Select **Continue with Google**.
  5. Choose a Google account from the Android prompt and complete verification.
- **Limitations:** Requires an active internet connection and a Google account configured on the device.
- **Status:** **IMPLEMENTED**

#### Email & Password Authentication
- **Purpose:** Allows creating an account, signing in, and requesting password-reset emails using email and password.
- **Location:** `Settings → Account → Account → Sign in / Profile` (with links to **Create Account** and **Forgot password?**).
- **How to use:** Choose Email & Password login, tap **Create Account** to register (Full Name, Email, Password), or tap **Forgot password?** to request a reset link.
- **Limitations:** Requires an internet connection. Password reset messages use generic wording so account existence is not exposed.
- **Status:** **IMPLEMENTED**

#### Logout & Profile Management
- **Location:** `Settings → Account → Account → Sign in / Profile` (when signed in).
- **How to use:** Displays your name, email address, sign-in provider, profile photo (or local avatar chosen in `VEYRA Search → Profile`), Premium status, **Log Out** button (with confirmation dialog), and **Delete Account** button.
- **Limitations:** Logging out clears your active session while keeping local bookmarks, downloads, history, and settings on the device. Custom profile photos picked in `VEYRA Search → Profile` stay on this device only (not synced to the cloud).
- **Status:** **IMPLEMENTED**

#### Delete Account (Official Website Redirect)
- **Purpose:** Guides signed-in users to the official VEYRA account deletion page to verify their Google account and submit a deletion request.
- **Location:** `Settings → Account → Account → Sign in / Profile → Delete Account`.
- **How to use:**
  1. Open **Settings → Account → Account → Sign in / Profile**.
  2. Tap **Delete Account**.
  3. Read the confirmation dialog and tap **Continue** (or **Cancel**).
  4. You are redirected to `https://veyra.auracommunityact.me/delete-account/`.
- **Limitations:** The app never passes user IDs or tokens in the redirect URL and does not delete accounts silently in-app. Final account deletion processing depends on the live deletion webpage operated by AURA COMMUNITY ACT (requires publisher verification of end-to-end backend cleanup).
- **Status:** **PARTIALLY IMPLEMENTED** *(App redirect fully implemented; server-side deletion workflow must be confirmed by publisher)*

---

### Privacy, Security & Vault Features

#### Private (Incognito) Mode
- **What it does:** Opens isolated dark-themed GeckoView sessions that do not save browsing history, recent searches, autofill entries, tab previews, or new bookmarks, and isolate/clear private cookies and permissions when closed.
- **Location:** Tabs switcher; Browser Menu; `Settings → Privacy & Security → Private Browsing → Private (Incognito) Mode`.
- **Limitations:** Your ISP, network administrator, and the websites you visit can still see your traffic. Private mode does not provide anonymity or replace a VPN.
- **Status:** **IMPLEMENTED**

#### Enhanced Tracking Protection, Safe Browsing, HTTPS-First & Do Not Track
- **What they do:**
  - **Enhanced Tracking Protection:** Blocks known cross-site trackers and isolates third-party cookies via Mozilla GeckoView.
  - **Safe Browsing:** Warns against phishing, malware, unwanted, and harmful websites (`Enhanced`, `Standard`, or `No protection`).
  - **Always Use Secure Connections (HTTPS-First):** Upgrades `http://` links to `https://` and warns before loading unencrypted connections.
  - **Send a Do Not Track Request:** Sends the standard DNT HTTP header (websites may ignore it).
- **Location:** `Settings → Privacy & Security → Browsing Data & Protection` and `Tracking Protection`.
- **Limitations:** No browser setting can guarantee complete safety or anonymity on the internet. Websites can choose whether to honor Do Not Track requests.
- **Status:** **IMPLEMENTED**

#### Website Permissions & Site Settings
- **What it does:** Manages per-origin permissions (Camera, Microphone, Location, Notifications, Pop-ups, JavaScript, Ads, Sound, Cookies, Desktop override, Zoom) separately from Android OS runtime permissions.
- **Location:** Browser Address Bar → Site Info icon (quick sheet); `Settings → Advanced → Website Controls → Site Settings`.
- **How to use:** Tap the site-info icon on any page for quick site rules, or open Site Settings to manage global defaults, exceptions, and clear site cookies/data.
- **Status:** **IMPLEMENTED**

#### Saved Passwords Vault & Passkeys / Autofill
- **What it does:**
  - **Saved Passwords Vault:** Stores manually saved website logins encrypted at rest on the device (Android Keystore AES-256-GCM), optionally gated by BiometricPrompt / PIN. Copies passwords with a 30-second clipboard auto-clear notice.
  - **Passkeys, WebAuthn & Autofill:** Bridges browser passkey requests with Android's Credential Manager and links out to Android Autofill/Passkey settings.
- **Location:** `Settings → Basics → Passwords & Autofill`.
- **Limitations:** Vault entries are stored on-device only and are not cloud-synced.
- **Status:** **IMPLEMENTED**

#### Biometric Locks
- **What it does:** Optionally requires fingerprint/face authentication or a VEYRA PIN before resuming Private/Ghost sessions or opening Saved Passwords / Private Storage.
- **Location:** `Settings → Privacy & Security → Private Browsing → Biometric Lock for Private Browsing`; `Settings → Privacy & Security → Secure Storage → Biometric Lock for Saved Passwords`.
- **Status:** **IMPLEMENTED**

#### VEYRA Ghost Mode Control Center *(Premium)*
- **What it does:** Enhanced private browsing suite with Ghost Shield tracker blocking, self-destruct session timer, isolated multi-identity sessions (separate cookie containers), Ghost Panic quick-wipe, background auto-lock, and optional screenshot blocking (`FLAG_SECURE`).
- **Location:** `Settings → Privacy & Security → Ghost Security → VEYRA Ghost Mode Control Center`.
- **Limitations:** Requires active **VEYRA Premium** entitlement. Does not hide your IP address from websites or your ISP.
- **Status:** **IMPLEMENTED** *(Premium-gated)*

#### VEYRA Private Storage *(Premium)*
- **What it does:** Permanent AES-256 encrypted on-device file vault integrated with Android's Files / Documents app via a protected DocumentsProvider, locked behind biometrics or PIN.
- **Location:** `Settings → Privacy & Security → Secure Storage → VEYRA Private Storage`.
- **Limitations:** Requires active **VEYRA Premium** entitlement. Files remain strictly on-device.
- **Status:** **IMPLEMENTED** *(Premium-gated)*

#### VEYRA Private DNS & Built-in Ad Blocker *(Premium)*
- **What it does:** Applies encrypted DNS-over-HTTPS (DoH) inside VEYRA Browser (presets such as AdGuard DNS, Mullvad, Control D, Quad9, Cloudflare Security, or NextDNS/custom HTTPS DoH URL), domain blocklist filtering, site allowlists, and real-time block counters.
- **Location:** `Settings → Privacy & Security → Tracking Protection → VEYRA Private DNS`; Browser Menu → `Private DNS & Ad Blocker`.
- **Limitations:** Requires active **VEYRA Premium** entitlement. Operates strictly inside VEYRA Browser and does **not** alter Android system-wide Private DNS settings.
- **Status:** **IMPLEMENTED** *(Premium-gated)*

---

### AI Features

#### AI Helper (Offline On-Device Assistant) & AI Download Center
- **What it does:** Provides a private, locally executed AI chat assistant powered by a downloadable **Gemma 4 E2B** model package (`.gguf` + optional vision projector) running on-device on `arm64-v8a` hardware. Supports:
  - Freeform chat & Q&A
  - Summarize current webpage
  - Explain selected text
  - Translate selected text
  - Ask AI Helper about the active page
  - Optional web search grounding (sends the search query to DuckDuckGo HTML search and reads fetched pages locally)
- **Supported Input Types:**
  - **Text prompts** (chat & webpage context)
  - **Local text/code documents** (`.txt`, `.md`, `.json`, `.csv`, `.kt`, `.py`, `.html` via Android SAF)
  - **Photos** (up to 4 JPEG, PNG, or WEBP images via Android Photo Picker — requires the optional visual projector addon)
  - **Videos** (MP4, MOV, or WebM up to 250 MB — extracts key frames & timestamps privately on-device for visual analysis via the visual projector addon)
  - **Audio / Voice input in AI Helper:** **NOT supported** in v1.0.1.
- **Chat Storage:** Stored locally in an encrypted on-device vault (SQLCipher), never synced to cloud servers or backed up to cloud backups.
- **Location:**
  - Home → **AI Helper** entry
  - Browser Menu → **AI Helper**, **Summarize page**, **Explain selected text**, **Translate selected text**, **Ask AI Helper about this page**
  - `Settings → Advanced → AI Services → AI Helper Download Center`
  - `Settings → Advanced → AI Services → Local AI Runtime (Phase 1 Diagnostic)`
- **How to use:**
  1. Open `Settings → Advanced → AI Services → AI Helper Download Center`.
  2. Download, verify, and install the offline Gemma 4 E2B model package (and optional vision projector for photo/video frame analysis).
  3. Open **AI Helper** from Home or the Browser Menu to start chatting offline.
- **Limitations:** Requires significant free storage and RAM on compatible `arm64-v8a` devices. AI responses can be inaccurate and should be verified independently. Photo/video analysis requires installing the optional visual projector file. When web search is used, search queries leave the device.
- **Status:** **IMPLEMENTED** *(Offline inference requires downloading the model package; photo/video analysis requires the optional visual projector addon)*

---

### VEYRA Search & Webmaster Workspace

#### VEYRA Search Hub
- **What it does:** Dedicated independent search experience with **Home**, **Search** (`Web`, `Images`, `News` tabs), **Webmaster** (register domains, verify ownership, manage sitemaps, request crawls, inspect URLs, submit removal requests), and **Profile** (Favourites, Downloads, Language, Location, Display, Feed Preference, Subscription, Clear Cache, Clear History).
- **Location:** Home → **VEYRA Search** entry.
- **Limitations:** Webmaster tools require signing in. Live search/Webmaster operations depend on remote VEYRA Search service availability.
- **Status:** **IMPLEMENTED** *(Webmaster requires sign-in and live service connectivity)*

---

### Notifications, Appearance & Utilities

#### Notification Center & Website Notifications
- **What it does:** Displays download alerts and per-site notification alerts with channel, sound, vibration, and lock-screen visibility controls.
- **Location:** `Settings → Advanced → Notifications → Notifications`.
- **Status:** **IMPLEMENTED**

#### Theme, Accent Color, Wallpaper & Accessibility
- **What it does:** Controls Dark / Light / System Default theme, Pro Accent Colors (`Veyra Blue`, `Sky Azure`, `Mint Teal`, `Neon Violet`), Homepage Backgrounds (`Midnight Navy`, `Deep Horizon`, `Clean Minimal`), Text Scaling (`50%`–`200%`), Force Enable Zoom, and Toolbar Shortcut (`Home`, `New tab`, `Share`, `Voice search`, `Desktop / PC mode`, `Bookmark`).
- **Location:** `Settings → Appearance & UX`.
- **Limitations:** Custom **Accent Color** and **Homepage Background** options are gated behind **VEYRA Premium**.
- **Status:** **IMPLEMENTED** *(Accent colors & wallpapers are Premium-gated)*

#### Diagnostics & Legal Screen
- **What it does:** Displays app version, package ID, GeckoView engine version, recent redacted browser diagnostic events, and inline summary notices for Privacy Policy, Terms & Conditions, Open-Source Notices, and Contact & Support.
- **Location:** `Settings → Advanced → Diagnostics & Legal`.
- **Limitations:** Currently displays short **inline summaries** rather than full hosted webpage links to the Privacy Policy and Terms of Service.
- **Status:** **PARTIALLY IMPLEMENTED**

---

## 4. Complete UI Navigation Map

```text
Launch → Splash → Onboarding (first launch) → Home
Home → Address/Search Bar → Url Search Overlay → Browser
Home → Voice Search (Android speech dialog) → Browser
Home → AI Helper → AI Download Center (if model missing)
Home → VEYRA Search → [Home | Search | Webmaster | Profile]
  └─ VEYRA Search → Profile → [Favourites | Downloads | Language | Location | Display | Feed Preference | Subscription | Clear Cache | Clear History | Settings]
Home → Discover Feed Article → Browser
Home → Weather Card → Location Permission / Manual City Selection
Home / Browser → Tabs → Standard Tabs | Private / Ghost Tabs
Home / Browser → Library → [History | Bookmarks | Downloads | Closed Tabs]
Browser → Site Info Icon → Quick Site Settings Sheet → Website Permissions (Full)
Browser → More Menu → [New Tab | Private Tab | Bookmarks | History | Downloads | Find in Page | Desktop Site | Reading Mode | Share | Shortcut / Install App | Private DNS & Ad Blocker | AI Helper | Summarize / Explain / Translate / Ask Page | Settings]
Settings
  ├── Account
  │    ├── Account → Sign in / Profile → Login | Create Account | Forgot Password | Profile (Log Out / Delete Account → Official Website)
  │    └── Account → VEYRA Premium
  ├── Basics
  │    ├── Search → Search Engine
  │    ├── Passwords & Autofill → Save Passwords | Autofill Forms & Logins | Manage Saved Entries & Passkeys | Saved Passwords Vault
  │    ├── Homepage & Startup → Homepage | Homepage Address | Show Home Button | On Startup
  │    └── Tab Behaviour → Open External Links in New Tab
  ├── Privacy & Security
  │    ├── Browsing Data & Protection → Delete Browsing Data | Safe Browsing | Always Use Secure Connections | Send a Do Not Track Request
  │    ├── Tracking Protection → VEYRA Private DNS | Enhanced Tracking Protection
  │    ├── Private Browsing → Private (Incognito) Mode | End Incognito Session (when active) | Biometric Lock for Private Browsing
  │    ├── Ghost Security → VEYRA Ghost Mode Control Center
  │    └── Secure Storage → VEYRA Private Storage | Biometric Lock for Saved Passwords | AI Chat Storage: Local Only
  ├── Appearance & UX
  │    ├── Theme & Colors → Theme | Accent Color (Premium)
  │    ├── Text & Display → Text Scaling | Force Enable Zoom
  │    ├── Toolbar & Navigation → Toolbar Shortcut
  │    ├── Website Display → Desktop Site by Default
  │    └── Homepage Customization → Homepage Background (Premium) | Show Shortcuts on New Tab Page | Show Bookmarks on New Tab Page
  └── Advanced
       ├── Website Controls → Site Settings (Website Permissions)
       ├── Downloads → Download Location | Ask Where to Save Files
       ├── Language & Translation → Languages | Offer to Translate Pages
       ├── Notifications → Notifications (Notification Center & Settings)
       ├── Browser & Application → Allow Media Autoplay | About VEYRA
       ├── Diagnostics & Legal → Diagnostics & Legal
       ├── AI Services → AI Helper Download Center | Local AI Runtime (Phase 1 Diagnostic)
       └── Reset → Reset All Settings to Default
```

*Note:* Official HTTPS links targeting `https://veyra.auracommunityact.me/` are configured for Android Verified App Links (opening directly inside VEYRA once domain verification is published and confirmed by Android).

---

## 5. Authentication System

- **Google Sign-In:** Uses Android Credential Manager to authenticate with Google accounts on the device. Available at `Settings → Account → Account → Sign in / Profile`.
- **Email & Password:** Supports account registration (Full Name, Email, Password), login, and password-reset email requests.
- **Guest Browsing:** Standard browsing, bookmarks, history, downloads, Private Mode, and offline AI Helper work fully without an account.
- **Profile Management & Logout:** Signed-in users see their name, email, provider badge, photo (or device-local custom avatar), Premium status, **Log Out**, and **Delete Account**. Logging out clears the active authentication session immediately without removing local browsing data.
- **Failure Handling:** Offline states, cancelled prompts, missing device accounts, invalid credentials, and expired sessions show user-friendly error messages and preserve guest browsing access.
- **Account Deletion:** Tapping **Delete Account** displays a confirmation dialog and redirects to `https://veyra.auracommunityact.me/delete-account/` without passing user IDs or tokens in the URL.

---

## 6. Browser Features Summary

| Feature | Key Detail |
|---|---|
| **Address Bar & Search** | Unified URL/search bar with suggestions, recent searches, copied-link shortcut, and HTTPS-First upgrade |
| **Search Engines** | VEYRA Search, Google, Bing, DuckDuckGo, Yahoo, Brave Search, Yandex, Custom |
| **Tabs** | Independent GeckoView sessions, standard & private tabs, Closed Tabs restore |
| **Bookmarks** | Local-only folders, add/edit/delete/search, optional Home strip |
| **History** | Local-only visit log with search, timestamps, visit count, delete/clear |
| **Downloads** | Pause/resume/retry, background service, SAF folder choice, user-confirmed APK install |
| **Private Browsing** | Isolated sessions, no history/search/bookmark saving, auto-wipe on close |
| **Desktop Site** | Per-tab toggle and global default setting |
| **Find in Page** | Active-page text search overlay |
| **Website Permissions** | Per-origin controls + Android OS runtime permission checks |
| **Sharing & Shortcuts** | Android share sheet, pinned Home Screen shortcuts, standalone web app windows |
| **Navigation Controls** | Back, forward, reload/stop, Home button (toggleable), customizable toolbar shortcut |

---

## 7. Privacy & Security Features

- **Ad Blocking & Private DNS (Premium):** Encrypted DNS-over-HTTPS (DoH) + domain blocklists + allowlists inside VEYRA only. Does not change system-wide Android Private DNS.
- **Enhanced Tracking Protection:** GeckoView cross-site tracker blocking and first-party cookie isolation (Total Cookie Protection when third-party cookies are blocked).
- **HTTPS-First:** Upgrades `http://` navigations to `https://` and warns before proceeding over unencrypted HTTP.
- **Safe Browsing:** Warns about phishing, malware, and harmful downloads (`Enhanced`, `Standard`, or `Off`).
- **Do Not Track:** Sends the DNT header when enabled; compliance by websites is voluntary.
- **Biometric Locks:** Hardware-backed BiometricPrompt with optional PIN fallback for Private/Ghost sessions, Saved Passwords Vault, and Private Storage.
- **Encrypted Local Storage:**
  - **Saved Passwords Vault:** AES-256-GCM encrypted using Android Keystore.
  - **VEYRA Private Storage:** AES-256 encrypted file vault.
  - **AI Chat History:** Encrypted using SQLCipher and excluded from cloud backups.
- **Honest Limitations:** Standard browsing history, bookmarks, downloads, cached weather, and preferences are stored unencrypted in app-private storage (some are not yet excluded from Android Auto Backup). Third-party favicon requests send visited domain names to external favicon services. Neither Private Mode nor Ghost Mode hides your IP address from websites, your ISP, or your network administrator.

---

## 8. AI Features

- **Local Offline Engine:** Runs **Gemma 4 E2B** locally on compatible `arm64-v8a` Android devices after downloading the model package in `Settings → Advanced → AI Services → AI Helper Download Center`.
- **Capabilities:** Conversational chat, page summarization, text explanation, translation, page Q&A, local text/code document reading, photo analysis (up to 4 JPEG/PNG/WEBP images), and video key-frame visual analysis (MP4/MOV/WebM up to 250 MB).
- **No Audio Input:** Microphone/audio transcription is **not** supported inside AI Helper in v1.0.1.
- **Hybrid Web Search:** When web search is used inside AI Helper, search queries are sent to DuckDuckGo HTML search and retrieved pages are processed locally.
- **Privacy Controls:** AI conversations are stored strictly locally in an encrypted database and can be cleared at any time.

---

## 9. Premium Features

**VEYRA Premium** unlocks four verified feature suites via server-verified Monthly or Yearly subscription plans (processed through external **Razorpay** checkout links/subscriptions — requires signing in first):

| Premium Feature | What It Unlocks | UI Location |
|---|---|---|
| **Ghost Mode Pro Suite** | Biometric Ghost Lock, self-destruct timers, isolated identities, Ghost Shield analytics | `Settings → Privacy & Security → Ghost Security → VEYRA Ghost Mode Control Center` |
| **VEYRA Private Encrypted Storage** | Permanent AES-256 encrypted vault integrated with Android Files | `Settings → Privacy & Security → Secure Storage → VEYRA Private Storage` |
| **Private DNS & Advanced Ad Blocker** | Encrypted DoH presets/custom URL, tracker blocking, filter lists, allowlists | `Settings → Privacy & Security → Tracking Protection → VEYRA Private DNS` |
| **Pro Accent Palettes & Wallpapers** | Custom accent colors and Start Page wallpapers | `Settings → Appearance & UX` |

**Plan Pricing & Availability:** Pricing is retrieved dynamically from the live subscription service (no hardcoded prices in the app). Subscriptions require an internet connection for verification; client return alone never unlocks Premium until verified server-side. Users can check status, cancel recurring plans at cycle end, or verify a payment ID from `Settings → Account → Account → VEYRA Premium`.

*Free core features:* Browsing, tabs, search engines, bookmarks, history, downloads, Private (Incognito) Mode, Safe Browsing, HTTPS-First, Enhanced Tracking Protection, Saved Passwords Vault, Passkeys, Website Permissions, Reading Mode, Voice Search, and offline AI Helper.

---

## 10. Settings Directory

### Account
| Setting | UI Location | Purpose | Options / Values | Effect |
|---|---|---|---|---|
| **Sign in / Profile** | `Settings → Account → Account` | Manage sign-in, view profile, log out, delete account | Google, Email/Password, Guest | Opens login or profile screen |
| **VEYRA Premium** | `Settings → Account → Account` | View plan, upgrade, verify payment, cancel subscription | Monthly / Yearly plans | Unlocks Premium suites after server verification |

### Basics
| Setting | UI Location | Purpose | Options / Values | Effect |
|---|---|---|---|---|
| **Search Engine** | `Settings → Basics → Search` | Choose default search provider | VEYRA Search, Google, Bing, DuckDuckGo, Yahoo, Brave Search, Yandex, Custom | Changes address bar search destination |
| **Save Passwords** | `Settings → Basics → Passwords & Autofill` | Offer to save website logins | On / Off | Controls save-password prompt |
| **Autofill Forms & Logins** | `Settings → Basics → Passwords & Autofill` | Autofill credentials via Android Autofill | On / Off | Enables/disables autofill |
| **Manage Saved Entries & Passkeys** | `Settings → Basics → Passwords & Autofill` | View passkey capabilities & open Android settings | Action | Opens OS passkey/autofill settings |
| **Saved Passwords Vault** | `Settings → Basics → Passwords & Autofill` | Manage encrypted on-device logins | Action | Opens biometric/PIN-protected vault |
| **Homepage** | `Settings → Basics → Homepage & Startup` | Enable custom homepage toggle | On / Off | Controls homepage behavior |
| **Homepage Address** | `Settings → Basics → Homepage & Startup` | Set custom homepage URL | URL string | Target for Home button & startup |
| **Show Home Button** | `Settings → Basics → Homepage & Startup` | Toggle Home icon in toolbar | On / Off | Shows/hides toolbar Home icon |
| **On Startup** | `Settings → Basics → Homepage & Startup` | Choose launch destination | Open New Tab Page, Open Custom Homepage, Restore Last Session | Changes first screen on app start |
| **Open External Links in New Tab** | `Settings → Basics → Tab Behaviour` | Open incoming links in a new tab | On / Off | Preserves current tab when opening links |

### Privacy & Security
| Setting | UI Location | Purpose | Options / Values | Effect |
|---|---|---|---|---|
| **Delete Browsing Data** | `Settings → Privacy & Security → Browsing Data & Protection` | Wipe selected local browsing data | History, cookies, cache, site settings | Permanently clears selected local records |
| **Safe Browsing** | `Settings → Privacy & Security → Browsing Data & Protection` | Threat protection level | Enhanced, Standard, No protection | Adjusts phishing/malware warnings |
| **Always Use Secure Connections** | `Settings → Privacy & Security → Browsing Data & Protection` | HTTPS-First upgrade & HTTP warning | On / Off | Upgrades HTTP URLs to HTTPS |
| **Send a Do Not Track Request** | `Settings → Privacy & Security → Browsing Data & Protection` | Add DNT HTTP header | On / Off | Requests sites not to track (voluntary) |
| **VEYRA Private DNS** *(Premium)* | `Settings → Privacy & Security → Tracking Protection` | Configure encrypted DoH & ad blocker | Automatic, Presets, Custom DoH, Off | Filters DNS/tracker requests in VEYRA |
| **Enhanced Tracking Protection** | `Settings → Privacy & Security → Tracking Protection` | Block cross-site trackers in GeckoView | On / Off | Enables/disables anti-tracking |
| **Private (Incognito) Mode** | `Settings → Privacy & Security → Private Browsing` | Toggle private session | On / Off | Switches to isolated dark session |
| **End Incognito Session** | `Settings → Privacy & Security → Private Browsing` | Close all open private tabs *(shown when active)* | Action | Closes tabs and wipes private data |
| **Biometric Lock for Private Browsing** | `Settings → Privacy & Security → Private Browsing` | Require biometric/PIN for private tabs | On / Off | Gates resuming private/Ghost tabs |
| **VEYRA Ghost Mode Control Center** *(Premium)* | `Settings → Privacy & Security → Ghost Security` | Advanced Ghost Mode controls | Action | Opens Ghost Pro Control Center |
| **VEYRA Private Storage** *(Premium)* | `Settings → Privacy & Security → Secure Storage` | Encrypted file vault | Action | Opens biometric/PIN-protected vault |
| **Biometric Lock for Saved Passwords** | `Settings → Privacy & Security → Secure Storage` | Require biometric/PIN for vault | On / Off | Gates opening Saved Passwords Vault |
| **AI Chat Storage: Local Only** | `Settings → Privacy & Security → Secure Storage` | View/clear encrypted local AI chats | Action | Opens AI privacy dialog & wipe option |

### Appearance & UX
| Setting | UI Location | Purpose | Options / Values | Effect |
|---|---|---|---|---|
| **Theme** | `Settings → Appearance & UX → Theme & Colors` | App color theme | Dark, Light, System default | Changes UI brightness theme |
| **Accent Color** *(Premium)* | `Settings → Appearance & UX → Theme & Colors` | Highlight color palette | Veyra Blue, Sky Azure, Mint Teal, Neon Violet | Changes accent color across UI |
| **Text Scaling** | `Settings → Appearance & UX → Text & Display` | Default webpage zoom/text scale | `50%` – `200%` | Adjusts default page zoom |
| **Force Enable Zoom** | `Settings → Appearance & UX → Text & Display` | Override disabled pinch-to-zoom | On / Off | Lets users zoom restricted sites |
| **Toolbar Shortcut** | `Settings → Appearance & UX → Toolbar & Navigation` | Customize quick toolbar action | Home, New tab, Share, Voice search, Desktop / PC mode, Bookmark | Changes quick action button |
| **Desktop Site by Default** | `Settings → Appearance & UX → Website Display` | Request desktop sites in new tabs | On / Off | Sets default layout mode |
| **Homepage Background** *(Premium)* | `Settings → Appearance & UX → Homepage Customization` | Start Page wallpaper | Midnight Navy, Deep Horizon, Clean Minimal | Changes Home screen background |
| **Show Shortcuts on New Tab Page** | `Settings → Appearance & UX → Homepage Customization` | Show pinned shortcuts | On / Off | Shows/hides shortcut grid on Home |
| **Show Bookmarks on New Tab Page** | `Settings → Appearance & UX → Homepage Customization` | Show bookmarks strip on Home | On / Off | Shows/hides bookmarks strip |

### Advanced
| Setting | UI Location | Purpose | Options / Values | Effect |
|---|---|---|---|---|
| **Site Settings** | `Settings → Advanced → Website Controls` | Manage per-site & global permissions | Action | Opens Website Permissions manager |
| **Download Location** | `Settings → Advanced → Downloads` | Set default folder for downloads | Downloads/VEYRA, App-Scoped, Custom Folder | Changes where new files save |
| **Ask Where to Save Files** | `Settings → Advanced → Downloads` | Prompt before each download | On / Off | Asks folder before downloading |
| **Languages** | `Settings → Advanced → Language & Translation` | Set preferred language | System default / language list | Updates language preference |
| **Offer to Translate Pages** | `Settings → Advanced → Language & Translation` | Suggest translation on foreign pages | On / Off | Controls translation prompt |
| **Notifications** | `Settings → Advanced → Notifications` | Manage notification center & channels | Action | Opens Notification Center / Settings |
| **Allow Media Autoplay** | `Settings → Advanced → Browser & Application` | Allow sites to autoplay audio/video | On / Off | Controls autoplay behavior |
| **About VEYRA** | `Settings → Advanced → Browser & Application` | Show app & GeckoView version info | Info | Displays version details |
| **Diagnostics & Legal** | `Settings → Advanced → Diagnostics & Legal` | View redacted events & inline legal notices | Info | Shows diagnostics & legal summary |
| **AI Helper Download Center** | `Settings → Advanced → AI Services` | Download/manage offline Gemma 4 E2B model | Action | Opens AI model installer |
| **Local AI Runtime (Phase 1 Diagnostic)** | `Settings → Advanced → AI Services` | Verify native AI runtime & RAM | Action | Runs local diagnostic check |
| **Reset All Settings to Default** | `Settings → Advanced → Reset` | Restore preferences & site overrides | Destructive action | Resets browser preferences |

---

## 11. Troubleshooting

- **Google Sign-In fails or shows no account:** Check internet connectivity and confirm a Google account is added under Android Settings → Accounts.
- **Website will not load or shows SSL warning:** Check network connectivity, try toggling `Always Use Secure Connections` only for trusted local pages, or verify your device date/time is accurate.
- **Ad Blocker / Private DNS blocks a needed website:** Open the page's Site Info sheet or `Private DNS & Ad Blocker` and temporarily pause filtering or add the domain to your allowlist.
- **Offline AI Helper says model is missing:** Open `Settings → Advanced → AI Services → AI Helper Download Center` to download and verify the Gemma 4 E2B model package.
- **Photo or video analysis unavailable in AI Helper:** Download the optional visual projector addon in the **AI Helper Download Center**.
- **Premium still shows Free after paying:** Return to `Settings → Account → Account → VEYRA Premium` with an active internet connection to refresh verification, or use the manual Payment ID verification dialog with your `pay_...` ID.
- **Downloaded APK will not install:** Enable "Allow from this source" for VEYRA in Android Settings when prompted, and confirm the package is compatible with your device (`arm64-v8a`).
- **Website camera/mic/location not working:** Check **both** Android OS app permissions (System Settings → Apps → VEYRA → Permissions) **and** per-site permissions (`Settings → Advanced → Website Controls → Site Settings`).
- **Weather shows no location:** Grant Approximate Location permission, or select your city manually inside the weather panel.

---

## 12. Frequently Asked Questions (FAQ)

- **Is VEYRA free?** Yes. Core browsing, tabs, search, bookmarks, history, downloads, Private (Incognito) Mode, Safe Browsing, HTTPS-First, Tracking Protection, Saved Passwords Vault, and offline AI Helper are free. Optional **VEYRA Premium** unlocks Ghost Mode Pro, Private Encrypted Storage, Private DNS & Ad Blocker, and Pro Appearance customizations.
- **Is an account required?** No. You can browse as a guest without signing in. An account is only required for VEYRA Premium subscriptions and Webmaster Tools.
- **How do I sign in to VEYRA?** Go to `Settings → Account → Account → Sign in / Profile`, then choose **Continue with Google** or sign in with Email & Password.
- **Where is Ghost Mode?** Go to `Settings → Privacy & Security → Ghost Security → VEYRA Ghost Mode Control Center` (Premium feature).
- **How do I change my search engine?** Go to `Settings → Basics → Search → Search Engine` and choose VEYRA Search, Google, Bing, DuckDuckGo, Yahoo, Brave Search, Yandex, or a Custom URL template.
- **How do I enable private browsing?** Open the Tabs switcher and start a Private tab, or go to `Settings → Privacy & Security → Private Browsing → Private (Incognito) Mode`.
- **Where are my downloaded files?** Open `Library → Downloads` (or `VEYRA Search → Profile → Downloads`). By default files save under `Downloads/VEYRA` unless you choose a different location in `Settings → Advanced → Downloads`.
- **Where are bookmarks?** Open `Library → Bookmarks` or enable `Show Bookmarks on New Tab Page` under `Settings → Appearance & UX → Homepage Customization`.
- **How do I enable biometric protection?** Go to `Settings → Privacy & Security` and turn on `Biometric Lock for Private Browsing` and/or `Biometric Lock for Saved Passwords`.
- **Does VEYRA support offline AI?** Yes. After downloading the Gemma 4 E2B package in `Settings → Advanced → AI Services → AI Helper Download Center`, AI Helper runs locally on compatible `arm64-v8a` Android devices.
- **Where can I manage website permissions?** Tap the Site Info icon in the address bar on any site, or open `Settings → Advanced → Website Controls → Site Settings`.
- **How do I activate Premium?** Sign in, then open `Settings → Account → Account → VEYRA Premium`, select a Monthly or Yearly plan, complete checkout via Razorpay, and return to the app so verification can complete.
- **How do I delete my account?** Go to `Settings → Account → Account → Sign in / Profile → Delete Account`, tap **Continue**, and follow the instructions on `https://veyra.auracommunityact.me/delete-account/`.

---

## 13. Feature Availability Table

| Feature | Status | Limitations / Notes |
|---|---|---|
| Core GeckoView Browsing & Tabs | **IMPLEMENTED** | Standard and isolated Private tabs |
| Unified Address Bar & 8 Search Options | **IMPLEMENTED** | Includes Custom URL template |
| Browser Voice Search | **IMPLEMENTED** | Uses Android speech recognition service |
| Bookmarks, History & Closed Tabs | **IMPLEMENTED** | Local-only storage (no cloud sync yet) |
| Background Download Manager & APK Installer | **IMPLEMENTED** | APK install requires explicit Android OS approval |
| Discover News Feed & Native Ad Slots | **IMPLEMENTED** | Hidden in Private/Ghost modes; ads require consent review before live production |
| Live Home Weather | **IMPLEMENTED** | Requires location permission or manual city; uses third-party APIs |
| Google Sign-In & Email/Password Auth | **IMPLEMENTED** | Optional; guest browsing stays local |
| Account Deletion Flow | **PARTIALLY IMPLEMENTED** | App redirects to official website; server-side deletion cascade requires publisher confirmation |
| Private (Incognito) Mode | **IMPLEMENTED** | Does not hide IP address from websites or ISP |
| Safe Browsing, HTTPS-First & ETP | **IMPLEMENTED** | Standard/Enhanced/Off Safe Browsing |
| Saved Passwords Vault & Passkeys | **IMPLEMENTED** | On-device encrypted vault + Android Credential Manager bridge |
| Biometric Locks | **IMPLEMENTED** | BiometricPrompt with optional PIN fallback |
| Ghost Mode Pro Suite | **IMPLEMENTED** *(Premium)* | Requires active server-verified subscription |
| VEYRA Private Encrypted Storage | **IMPLEMENTED** *(Premium)* | Permanent on-device AES-256 vault |
| Private DNS & Ad Blocker | **IMPLEMENTED** *(Premium)* | In-browser DoH only (not OS-wide) |
| Pro Accent Colors & Wallpapers | **IMPLEMENTED** *(Premium)* | Requires active subscription |
| AI Helper (Text & Local Docs) | **IMPLEMENTED** | Requires downloading Gemma 4 E2B package |
| AI Helper (Photos & Video Frames) | **PARTIALLY IMPLEMENTED** | Requires optional visual projector download; no audio transcription |
| AI Helper (Audio / Voice Input) | **PLANNED / NOT IMPLEMENTED** | Not supported in v1.0.1 |
| VEYRA Search & Webmaster Hub | **IMPLEMENTED** | Webmaster requires sign-in and live service connectivity |
| PC Mode (Ubuntu Desktop Shell) | **PARTIALLY IMPLEMENTED** | Hidden behind release flag in v1.0.1 |
| Diagnostics & Legal Full Pages | **PARTIALLY IMPLEMENTED** | Inline summaries shown; no in-app links to full hosted legal docs |
| Cloud Sync for Bookmarks / History | **PLANNED / NOT IMPLEMENTED** | Not wired in v1.0.1 client |

---

## 14. Glossary

- **DoH (DNS-over-HTTPS):** Encrypts domain name lookups over HTTPS so intermediaries cannot easily read or modify DNS queries.
- **Enhanced Tracking Protection (ETP):** Browser-level blocking of known cross-site trackers and isolation of third-party cookies.
- **GeckoView:** Mozilla's native Android web rendering engine used by VEYRA to display webpages.
- **HTTPS-First:** Automatically upgrades unencrypted `http://` links to encrypted `https://` and warns if a site only supports HTTP.
- **On-Device AI (Offline LLM):** An artificial intelligence model stored and executed locally on your phone's processor rather than on a cloud server.
- **Passkey / WebAuthn:** Cryptographic sign-in method replacing traditional passwords via Android's Credential Manager.
- **Private / Incognito Mode:** A temporary isolated browsing session that does not save local history or cookies after closing.
- **SAF (Storage Access Framework):** Android's official permission-minimized file and folder picker.

---

## 15. Documentation Information

| Field | Value |
|---|---|
| **Documentation Version** | 1.0.1 |
| **Last Verified Date** | December 27, 2026 |
| **Product Name** | VEYRA Browser (Android v1.0.1, build 2) |
| **Publisher** | AURA COMMUNITY ACT |
| **Official Website** | https://veyra.auracommunityact.me/ |
