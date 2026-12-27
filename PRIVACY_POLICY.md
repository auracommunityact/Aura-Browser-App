# Privacy Policy — VEYRA Browser

> **Draft Notice for Publisher Review:** This Privacy Policy is generated from a source-level audit of VEYRA Browser for Android (version 1.0.1, build 2). It accurately describes the app's technical data flows as implemented in version 1.0.1. Items marked **`[PUBLISHER TO CONFIRM]`** or **`[LEGAL REVIEW REQUIRED]`** must be completed and reviewed by qualified legal counsel before formal publication or store submission.

- **Application:** VEYRA Browser (Android)
- **Version Audited:** 1.0.1 (Build 2)
- **Package Identifier:** `com.veyra.aurastudio`
- **Publisher:** AURA COMMUNITY ACT
- **Official Website:** [https://veyra.auracommunityact.me/](https://veyra.auracommunityact.me/)
- **Account Deletion Page:** [https://veyra.auracommunityact.me/delete-account/](https://veyra.auracommunityact.me/delete-account/)
- **Effective Date:** `[PUBLISHER TO CONFIRM]`
- **Last Updated:** December 27, 2026

---

## 1. Introduction

AURA COMMUNITY ACT ("we," "us," or "our") develops and publishes **VEYRA Browser**, an Android web browser designed around private browsing tools, customizable search, media/download utilities, optional account features, optional Premium subscriptions, and an optional on-device AI Helper.

This Privacy Policy explains what information VEYRA Browser collects, stores locally, transmits to third-party services, or does not collect; how we use and protect information; and the choices and rights available to you.

Please read this Privacy Policy together with our [Terms of Service](TERMS_OF_SERVICE.md) and our product reference guide ([Documentation](DOCUMENTATION.md)).

---

## 2. Scope of the Policy

This Privacy Policy applies to:

- The **VEYRA Browser** Android application (version 1.0.1, build 2, supporting Android 8.0 / API 26 and newer, `arm64-v8a` devices).
- Optional features accessed inside the application, including account sign-in, Home Weather, Discover feed, Private DNS (Premium), Premium subscription verification, optional AI Helper, and the VEYRA Search & Webmaster Hub.

This Privacy Policy does **not** govern:

- **Third-party websites** you visit inside VEYRA Browser. Those websites operate independently under their own privacy policies and terms.
- **External search engines, DNS providers, weather providers, RSS news publishers, AI model hosting repositories, or payment processors** once data leaves the app to fulfill your request.
- **Internal or server-side policies** for the VEYRA website (`veyra.auracommunityact.me`) beyond the account deletion and documentation links referenced here (`[PUBLISHER TO CONFIRM: confirm whether the website uses separate cookies or analytics]`).

---

## 3. Information Collected

VEYRA Browser operates differently depending on which features you choose to use. You can browse as a guest without creating an account. To avoid ambiguity, we separate data into four categories:

### 3.1 Information You Choose to Provide (Optional Account & Services)

| Feature | Information Involved | Purpose | Where Processed / Stored |
| --- | --- | --- | --- |
| **Account Sign-In (Google Sign-In or Email/Password)** | Display name, email address, unique user identifier, profile photo URL (from Google, if present), authentication provider, email verification status | Authenticate your optional account, display your profile, and link optional Premium or Webmaster access | Handled by our cloud authentication service provider; basic profile fields are cached locally for display |
| **Custom Profile Photo (Optional)** | Photo selected via the zero-permission Android Photo Picker | Personalize your in-app profile avatar | **Device-local only**; not uploaded to our servers by the app |
| **Premium Subscriptions (Optional)** | Selected plan identifier, subscription/payment reference IDs, verification status, timestamps | Verify active Premium entitlements across app restarts | Payment method details are collected directly on **Razorpay's** hosted checkout page; subscription verification records are stored by our subscription service |
| **VEYRA Search & Webmaster Hub (Optional)** | Submitted domain names, sitemap URLs, crawl requests, URL removal requests, signed-in account identifiers | Enable verified website owners to manage indexing on VEYRA Search | Transmitted over HTTPS to VEYRA Search / Webmaster services when you actively submit a request |
| **AI Helper Prompts & Attachments (Optional)** | Text prompts, attached local documents, up to 4 selected photos, or frames extracted from user-selected MP4/MOV/WebM videos | Generate responses using the downloaded on-device AI model | **Processed on-device**; encrypted locally inside the app |

### 3.2 Information Processed Automatically for App Functionality

| Data Type | Purpose | Recipient |
| --- | --- | --- |
| **Advertising ID (`AD_ID`), device/OS metadata, IP address, ad impressions/clicks, and SDK diagnostics** | Load and measure native sponsored cards inside the Home Discover feed (suppressed inside Private/Ghost browsing sessions) | **Google Mobile Ads (AdMob)** *(see Section 10.1 for important test-mode and consent-dialog disclosures)* |
| **Approximate Location (and Precise Location only if you grant fine-only permission without coarse)** or **manually typed city names** | Fetch current weather conditions and city name for the optional Home Weather widget | **Open-Meteo** (forecast & geocoding), Android Geocoder, and **BigDataCloud** (fallback reverse geocoding if Android Geocoder is unavailable). Not stored on VEYRA servers; cached locally for display |
| **Visited website hostnames** (domain/host only, not full page paths or query strings) | Retrieve website icons (favicons) for tabs, history, bookmarks, and quick access | **Google** favicon service and **DuckDuckGo** favicon service |
| **Search queries** | Return web search results | The search engine you select (VEYRA Search, Google, Bing, DuckDuckGo, Yahoo, Brave Search, Yandex, or your custom search URL) |
| **AI Helper web-search queries** (only when you trigger optional web grounding) | Fetch live web snippets to inform an AI Helper reply | **DuckDuckGo** HTML search |
| **DNS queries** (only if Private DNS is enabled — Premium) | Resolve domain names over encrypted DNS-over-HTTPS (DoH) | The DoH provider you select (AdGuard DNS, Mullvad, Control D, Quad9, Cloudflare Security, NextDNS, or a custom DoH endpoint) |
| **Standard HTTP request metadata (IP address, User-Agent)** | Fetch RSS news feeds, ad/tracker filter lists, AI model downloads, and connectivity status checks | Public RSS feed hosts, filter-list maintainers, **GitHub** (AI model download host), and standard network connectivity check endpoints |

### 3.3 Information Stored Only on Your Device

Unless you explicitly export a file, share content, or use a feature listed above, the following stay on your device:

- Browsing history, bookmarks, reading/saved entries, open and closed tabs, and recent searches
- Downloaded files and download manager metadata
- Saved passwords (encrypted locally using Android Keystore AES-256-GCM)
- VEYRA Private Encrypted Storage files (Premium; encrypted locally with AES-256)
- On-device AI Helper conversations (encrypted locally using SQLCipher)
- App preferences (theme, search engine, startup behavior, toolbar shortcuts, ad-blocker settings, Private DNS choice)
- Cached weather snapshots and favicons

### 3.4 Information Collected by Websites You Visit

When you open a website, submit a form, play media, or sign into a third-party service inside VEYRA Browser, **that website** receives your IP address, browser User-Agent, cookies, local storage data, and any information you submit to it. VEYRA does not control or receive those submissions.

---

## 4. Information Not Collected

Based on a source-level audit of VEYRA Browser version 1.0.1, the app does **not** collect or include SDKs for:

- Phone numbers, device contacts, call logs, or SMS/text messages
- Calendar events, health data, or fitness/activity metrics
- Microphone/audio recordings for VEYRA services (the `RECORD_AUDIO` permission is requested only if you grant a specific website access to your microphone)
- Camera photos/videos captured for VEYRA servers (the `CAMERA` permission is requested only if you grant a specific website access to your camera; AI Helper photos/videos come from the zero-permission Android Photo Picker and stay on-device)
- Voice/audio input for the AI Helper (not implemented in version 1.0.1)
- Payment card numbers, bank account numbers, CVVs, or UPI PINs inside the app binary (all payments occur on Razorpay's external hosted checkout)
- Third-party crash reporting SDKs (no Crashlytics or equivalent)
- Third-party behavioral analytics SDKs (no Firebase Analytics or equivalent)
- Push notification registration tokens (no cloud push messaging service such as FCM is integrated)

---

## 5. Browser Activity and Browsing Data

- **History, Bookmarks & Tabs:** Stored locally on your device inside app-private storage. VEYRA Browser version 1.0.1 does **not** sync browsing history, bookmarks, or open tabs to the cloud.
- **Third-Party Favicon Lookups:** To show website icons cleanly across tabs, bookmarks, and history, VEYRA may send the **hostname** (for example, `example.com`) of visited or saved sites to **Google** and **DuckDuckGo** favicon services. Full page URLs, query parameters, and page contents are not sent in these icon requests.
- **Connectivity Checks:** To detect captive portals or offline network conditions, the app performs standard connectivity probes, including a cleartext HTTP check that contains no personal browsing history or account tokens.
- **Private & Ghost Browsing Modes:** Private browsing sessions isolate cookies and site data and avoid saving browsing history to your normal history list when closed. Ghost Mode (Premium) adds extra session privacy controls. Native Discover ads are hidden in Private/Ghost sessions. **However, no browser mode hides your IP address or traffic from your ISP, Wi-Fi operator, DNS resolver, or the websites you visit.**
- **Android App Links:** Official links under `https://veyra.auracommunityact.me/` may open directly inside VEYRA Browser via Android Verified App Links without redirecting through unrelated external apps.

---

## 6. Authentication Information

Signing in is **optional**. You can use VEYRA Browser's core browsing features without creating an account.

- **Supported Sign-In Methods:**
  - **Google Sign-In** (via Android Credential Manager)
  - **Email and Password** authentication
- **Data Processed:** Display name, email address, unique user identifier, profile photo URL (if provided by Google), authentication provider, and email verification status.
- **Passkeys / WebAuthn:** VEYRA supports website passkey/origin credential interactions through Android Credential Manager when you choose to use them on compatible sites.
- **Custom Profile Image:** Selecting a custom avatar uses Android's Photo Picker and saves the image only on your device.
- **Sign Out & Account Management:** Located at **Settings → Account → Account → Sign in / Profile**.

---

## 7. Local Storage

VEYRA stores browser data inside Android app-private storage, with different levels of protection depending on the data type:

- **Encrypted Local Vaults:**
  - **Saved Passwords:** Encrypted on-device using **Android Keystore (AES-256-GCM)**.
  - **VEYRA Private Encrypted Storage (Premium):** User-selected vault files encrypted on-device with **AES-256**.
  - **AI Helper Conversations:** Stored in an on-device **SQLCipher-encrypted** database and excluded from Android cloud backups.
- **Standard App-Private Storage:**
  - Regular browser databases (such as history, bookmarks, tab state, downloads metadata), preferences, cached weather data, and some auxiliary metadata are stored inside Android's sandboxed app-private directory **without additional app-layer encryption**.
- **Android Cloud Backup Disclosure:** While AI Helper chats and sensitive encrypted vaults are intended to remain local, **Android Auto Backup exclusion rules in version 1.0.1 do not exclude every single standard local browser database and preference file** on devices where Android device backup is enabled. If you do not want Android to back up app-private data to your Google account backup, you can adjust device backup settings in Android System Settings.

`[PUBLISHER TO CONFIRM: review whether Android Auto Backup should be disabled globally or updated with full exclusions in a future release.]`

---

## 8. AI Functionality and AI Data Handling

VEYRA Browser includes an optional **AI Helper** powered by a locally downloaded **on-device language model** (Gemma 4 E2B, with an optional visual projector module for image and video-frame understanding).

- **Local Processing:** Prompts, pasted text, attached local documents, selected photos (up to 4 per message), and extracted frames from selected videos (MP4/MOV/WebM) are processed **on your device**. VEYRA does not transmit your AI chats or attachments to VEYRA cloud servers.
- **No Audio / Voice Input:** The AI Helper does not record or process audio or voice input in version 1.0.1.
- **Model Downloads:** When you explicitly choose to download or update the AI model files, the app connects over HTTPS to **GitHub** (which receives your IP address and standard HTTP download headers).
- **Optional Web Search Grounding:** When web search grounding is used for a prompt, the derived search query is transmitted over HTTPS to **DuckDuckGo** HTML search to retrieve snippets. You should avoid including sensitive personal information in prompts when web search is enabled.
- **Encrypted Storage & Deletion:** AI Helper conversation history is encrypted locally via SQLCipher, excluded from Android cloud backups, and can be cleared inside the AI Helper interface.
- **Accuracy Notice:** On-device AI outputs may be inaccurate or incomplete. See the [Terms of Service](TERMS_OF_SERVICE.md) for usage limitations.

---

## 9. Cookies and Website Technologies

- **Website Cookies & DOM Storage:** VEYRA's browser engine (Mozilla GeckoView) stores cookies, cache, IndexedDB, LocalStorage, and session tokens for websites you visit so those sites work properly.
- **Third-Party Tracking Controls:** VEYRA provides ad/tracker blocking controls and cookie/site-data clearing tools in Settings.
- **Private & Ghost Sessions:** Private/Ghost tabs use isolated session storage intended to be cleared when the private session ends.
- **Clearing Cookies & Cache:** You can delete cookies, cache, history, and site data manually via **Settings → Privacy & Security → Delete Browsing Data** (or Clear Cache / Clear History controls).

---

## 10. Third-Party Services

Depending on which features you use, VEYRA Browser connects to the following third-party services. Each operates under its own privacy terms:

### 10.1 Advertising — Google Mobile Ads (AdMob)

- **Where Used:** Native sponsored cards displayed inside the Home **Discover** feed. Ads are **hidden** in Private and Ghost browsing sessions.
- **Data Potentially Processed by AdMob:** Android Advertising ID (`AD_ID`), IP address, device and operating system details, ad interaction/impression metrics, and SDK diagnostic signals.
- **Current Build Status (Important Transparency Note):** In version 1.0.1, the ad integration is configured in **test mode**, and **no Google User Messaging Platform (UMP) / GDPR consent dialog is currently integrated inside the app**.
- `[PUBLISHER / LEGAL REVIEW REQUIRED: Implement a compliant consent management flow (e.g., UMP) and verify regional ad personalization disclosures (EEA/UK/US) before enabling live production ads.]`

### 10.2 Authentication & Cloud Profile Data

- Optional Google Sign-In (Android Credential Manager) and Email/Password sign-in rely on our cloud authentication and database service providers to verify identity and store basic account/subscription records.

### 10.3 Payments & Subscriptions — Razorpay

- Optional Premium subscriptions use **Razorpay**'s hosted checkout to process payments externally. Payment card, bank, or UPI credentials are entered directly with Razorpay and never pass through VEYRA's app code.
- VEYRA's subscription verification service receives and validates subscription/payment status, plan identifiers, and timestamps.

### 10.4 Weather & Geocoding — Open-Meteo & BigDataCloud

- When you enable the optional Home Weather widget and grant location permission (or enter a city manually), coordinates or city names are sent over HTTPS to **Open-Meteo** for weather forecasts and geocoding.
- If the Android platform Geocoder is unavailable, coordinates are sent to **BigDataCloud** for reverse geocoding to derive a readable city/region name.

### 10.5 Search Engines & Web Grounding

- Search queries go directly to your chosen search engine: **VEYRA Search**, **Google**, **Bing**, **DuckDuckGo**, **Yahoo**, **Brave Search**, **Yandex**, or a **custom URL** you configure.
- Optional AI Helper web grounding queries go to **DuckDuckGo** HTML search.

### 10.6 Favicon Services — Google & DuckDuckGo

- Visited/saved site hostnames (not full URLs or page paths) are requested from **Google** and **DuckDuckGo** favicon endpoints to display website icons.

### 10.7 Private DNS (DoH) Providers (Premium)

- When Private DNS is enabled, DNS queries are sent over encrypted HTTPS to the provider you select (**AdGuard DNS**, **Mullvad**, **Control D**, **Quad9**, **Cloudflare Security**, **NextDNS**, or a custom DoH server URL).

### 10.8 News Feeds, Blocklists & Model Downloads

- **Discover News Feeds:** Standard HTTPS requests to configured public RSS publishers.
- **Filter/Ad-Blocker Lists:** Standard HTTPS updates from public filter-list providers.
- **AI Model Hosting:** Large on-device model files are downloaded over HTTPS from **GitHub** only when you initiate a download.

---

## 11. Data Sharing and Disclosure

We do **not** sell your personal browsing history, saved passwords, private vault files, or on-device AI conversations.

Information may be shared or disclosed only in these limited situations:

1. **At Your Direction / Feature Operation:** To the third-party services described in Section 10 when you use optional sign-in, search, weather, Private DNS, Discover feeds, favicon loading, AI model downloads, AI web search, Webmaster tools, or Razorpay checkout.
2. **Advertising SDK:** To **Google Mobile Ads (AdMob)** for native Discover feed ads as disclosed in Section 10.1.
3. **Service Providers & Infrastructure:** To hosting, authentication, database, and payment verification providers operating on our behalf to keep accounts and Premium subscriptions functioning.
4. **Legal Compliance & Safety:** Where required by applicable law, valid court order, or governmental request, or when reasonably necessary to investigate fraud, abuse, or security threats (`[LEGAL REVIEW REQUIRED]`).
5. **Organizational Changes:** In connection with a merger, transfer, or reorganization of AURA COMMUNITY ACT, subject to appropriate confidentiality and notice (`[LEGAL REVIEW REQUIRED]`).

---

## 12. Data Security

We implement practical safeguards appropriate for a consumer mobile browser, including:

- **HTTPS** for authentication, API calls, weather, search, Private DNS (DoH), AI model downloads, and payment checkout.
- **On-device AES-256-GCM encryption** (backed by Android Keystore) for saved passwords.
- **On-device AES-256 encryption** for VEYRA Private Encrypted Storage (Premium).
- **SQLCipher encryption** and backup exclusion for local AI Helper chats.
- **Per-site permission prompts** before exposing camera, microphone, or location to websites.
- **Zero-permission Android Photo Picker** for local profile photos and AI attachments.

**Important Limitations:** No method of electronic storage or internet transmission is 100% secure. As noted in Section 7, standard browser databases and preferences are kept in sandboxed app-private storage without additional app-layer encryption, and Android device backup exclusions are not exhaustive in version 1.0.1. Additionally, VEYRA Browser is **not** a VPN and cannot guarantee complete online anonymity.

---

## 13. Data Retention

- **Local Device Data:** Remains on your device until you clear it inside the app, delete specific items, clear app storage in Android Settings, or uninstall VEYRA Browser.
- **Weather Cache:** Cached locally for display and refreshed periodically when you use the Weather widget; not retained on VEYRA servers.
- **Account, Subscription & Webmaster Server Data:** Retained for as long as needed to maintain your account, verify active/historical Premium entitlements, fulfill Webmaster submissions, comply with legal or tax obligations, or prevent abuse.
- **Exact Server Retention Periods:** **`[PUBLISHER TO CONFIRM]`** — please specify exact retention timelines (for example, how long deleted-account logs, payment verification records, and Webmaster submissions are kept after deletion or cancellation).

---

## 14. User Privacy Rights

Depending on where you live, you may have rights under applicable privacy laws (such as GDPR/UK GDPR, CCPA/CPRA, India's DPDP Act, or similar laws), including rights to:

- Access or request a copy of personal data held about you.
- Correct inaccurate account information.
- Request deletion of your account and associated server-side data.
- Restrict or object to certain processing (such as personalized advertising or optional location access).
- Withdraw previously granted Android permissions (Location, Camera, Microphone, Notifications) at any time via Android System Settings.
- Opt out of or reset your Android Advertising ID via Android System Settings.

`[LEGAL REVIEW REQUIRED: add region-specific statutory notices, supervisory authority complaint rights, and response timelines once target markets are finalized.]`

To exercise privacy rights or ask questions, contact us using the publisher contact details in Section 19.

---

## 15. Data Deletion and Account Deletion

### 15.1 Deleting Local Browser Data (In-App)

You can remove data stored on your device directly inside VEYRA Browser:

- **Browsing history, cookies, cache & site data:** **Settings → Privacy & Security → Delete Browsing Data** (plus Clear History / Clear Cache options).
- **Saved passwords:** Manage or delete entries in the Password Manager.
- **Private Encrypted Storage files:** Delete files inside the Private Storage feature.
- **AI Helper chats & downloaded model:** Clear conversations or remove downloaded model files inside AI Helper settings.
- **Everything local:** Clearing app storage in Android Settings or uninstalling the app removes local app-private data.

### 15.2 Deleting Your Account

1. Open **Settings → Account → Account → Sign in / Profile**.
2. Tap **Delete Account**.
3. You will be redirected to our official account deletion page:  
   **[https://veyra.auracommunityact.me/delete-account/](https://veyra.auracommunityact.me/delete-account/)**

The app does **not** pass your user ID or authentication tokens in the redirect URL.

**Important Disclosure:** Deleting your account via the web portal is handled outside the Android app binary. **`[PUBLISHER TO CONFIRM: confirm the exact server-side deletion cascade across authentication, subscription/billing records, and Webmaster submissions, plus the completion timeframe and any records retained for legal/tax compliance.]`**

---

## 16. Children's Privacy

VEYRA Browser is a general-audience web browser and is not intentionally directed at young children.

`[LEGAL REVIEW REQUIRED: specify the minimum age threshold (e.g., 13, 16, or 18 depending on target jurisdictions such as COPPA, GDPR, and DPDP Act), parental consent rules, and procedures for deleting accounts created by underage users.]`

---

## 17. International Data Processing

Because VEYRA Browser connects to global third-party services (such as search engines, Google Mobile Ads, cloud authentication/database infrastructure, GitHub, Open-Meteo, BigDataCloud, Razorpay, and DNS-over-HTTPS providers), your data may be processed in countries other than your own, where privacy laws may differ.

`[LEGAL REVIEW REQUIRED: specify primary data hosting regions, applicable transfer safeguards (such as Standard Contractual Clauses where relevant), and cross-border compliance notices.]`

---

## 18. Android Permissions Summary

VEYRA Browser requests the following Android permissions strictly to support its features:

| Permission Type | Permission | Purpose |
| --- | --- | --- |
| **Normal / Install-Time** | `INTERNET`, `ACCESS_NETWORK_STATE` | Web browsing, search, RSS, weather, DoH, updates, and connectivity checks |
| **Normal / Install-Time** | `VIBRATE` | Subtle haptic feedback for UI interactions |
| **Normal / Install-Time** | `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_DATA_SYNC`, `RECEIVE_BOOT_COMPLETED` | Maintain reliable background downloads and resume tasks after reboot |
| **Normal / Install-Time** | `USE_BIOMETRIC` | Lock/unlock protected local vaults and password manager |
| **Normal / Install-Time** | `CREDENTIAL_MANAGER_SET_ORIGIN` | Website passkey / WebAuthn credential support |
| **Advertising** | `AD_ID` | Native Discover feed advertising via Google Mobile Ads (AdMob) |
| **Special (User-Confirmed)** | `REQUEST_INSTALL_PACKAGES` | Allow you to install APK files you intentionally download and confirm |
| **Runtime (Optional)** | `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION` | Optional Home Weather widget and websites you grant location access to |
| **Runtime (Optional)** | `CAMERA` / `RECORD_AUDIO` | Forwarded solely to websites you explicitly grant per-site permission |
| **Runtime (Optional)** | `POST_NOTIFICATIONS` | Download progress and completion notifications |

You can revoke runtime permissions at any time through **Android System Settings → Apps → VEYRA → Permissions**.

---

## 19. Policy Changes

We may update this Privacy Policy as VEYRA Browser adds features, updates third-party services (such as moving advertising out of test mode or introducing consent dialogs), or adapts to legal requirements. When we make changes, we will update the **Last Updated** date at the top of this document and publish the revised version on our official website and repository.

`[PUBLISHER TO CONFIRM: define how users will be notified of material changes (e.g., in-app notice or website banner).]`

---

## 20. Contact Information & Dates

- **Publisher:** AURA COMMUNITY ACT
- **Official Website:** [https://veyra.auracommunityact.me/](https://veyra.auracommunityact.me/)
- **Account Deletion Page:** [https://veyra.auracommunityact.me/delete-account/](https://veyra.auracommunityact.me/delete-account/)
- **Privacy / Support Contact Email:** `[PUBLISHER TO CONFIRM]`
- **Registered Postal Address / Legal Entity Details:** `[PUBLISHER TO CONFIRM]`
- **Effective Date:** `[PUBLISHER TO CONFIRM]`
- **Last Updated:** December 27, 2026
