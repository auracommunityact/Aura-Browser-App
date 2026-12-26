# VEYRA Browser — Google Play Console Data Safety & Compliance Guide

> **Document Purpose:** Practical Google Play Console reference built directly from a read-only source-code audit of `VEYRA Browser`.  
> **Note:** No source code was modified during the audit. Re-audit before production submission if you change SDKs, turn off `AdMobConfig.TEST_MODE`, or deploy backend changes.

---

## 1. App Snapshot

| Field | Value | Source |
|---|---|---|
| **App Name** | VEYRA | `app/src/main/res/values/strings.xml:2` |
| **Application ID / Package Name** | `com.veyra.aurastudio` | `app/build.gradle.kts:15` |
| **Version** | `1.0.0` (`versionCode = 1`) | `app/build.gradle.kts:18-19` |
| **SDK Levels** | `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36.1` | `app/build.gradle.kts:11,16-17` |
| **Build Toolchain** | AGP `9.1.1`, Kotlin `2.4.21`, ABI `arm64-v8a` | `gradle/libs.versions.toml:2,11`; `app/build.gradle.kts:46` |
| **Release Minification** | `isMinifyEnabled = false` | `app/build.gradle.kts:81` |
| **Official Website** | `https://veyra.auracommunityact.me/` | `app/src/main/java/com/example/links/VeyraAppLinks.kt:23` |
| **Account Deletion URL** | `https://veyra.auracommunityact.me/delete-account/` | `app/src/main/java/com/example/links/VeyraAppLinks.kt:24` |
| **Privacy Policy URL (in app)** | **NOT FOUND in source code** | Checked all `.kt` files and `strings.xml` |

---

## 2. Key SDKs & Backend Services Included in Build

| SDK / Service | Version / Endpoint | Status in APK | Evidence |
|---|---|---|---|
| **Firebase Auth** | BoM `35.1.0` (`firebase-auth`) | Active | `app/build.gradle.kts:134,161`; `FirebaseAuthRepository.kt` |
| **Google Sign-In / Credential Manager** | `credentials:1.5.0`, `googleid:1.1.1`, `play-services-fido:21.3.0` | Active | `app/build.gradle.kts:162-164,167` |
| **Cloud Firestore** | `firebase-firestore` (BoM `35.1.0`) | Active (Webmaster collections only in client) | `FirestoreWebmasterRepository.kt:246-430,607-1102` |
| **Google Mobile Ads (AdMob)** | `play-services-ads:25.6.0` | Active (`TEST_MODE = true`, test IDs) | `app/build.gradle.kts:181`; `VeyraApplication.kt:20`; `AdMobConfig.kt:15,21,24` |
| **Google Play Services Location** | `play-services-location:21.3.0` | Active (Home Weather) | `app/build.gradle.kts:180`; `VeyraLocationProvider.kt:52-155` |
| **Mozilla GeckoView** | `153.0.20260810162159` | Active (Browser engine) | `app/build.gradle.kts:166`; `GeckoRuntimeProvider.kt` |
| **Networking / HTML / Images** | `okhttp:4.10.0`, `retrofit:2.12.0`, `jsoup:1.18.3`, `coil-compose:2.7.0` | Active | `app/build.gradle.kts:157,178,179,182` |
| **Local Storage / Encryption** | `room:2.7.0`, `datastore-preferences:1.1.7`, `sqlcipher-android:4.13.0`, `biometric:1.1.0` | Active | `app/build.gradle.kts:148,153-156,168` |
| **Cloudflare Workers** | `veyra-webmaster-api.auralearning.workers.dev`<br>`veyra-payments-api.auralearning.workers.dev`<br>`veyra-admin-api.auralearning.workers.dev` | Referenced in code | `app/build.gradle.kts:39`; `PremiumModels.kt:21`; `AdminApiService.kt:18` |
| **Commented-Out / Not Included** | `firebase-ai`, `razorpay-checkout`, `firebase-appcheck-*`, `camera-*` | **Not compiled** | `app/build.gradle.kts:137-140,159,171-173` |
| **Analytics / Crash / Consent SDKs** | `FirebaseAnalytics`, `Crashlytics`, `FCM`, `Sentry`, `UMP` | **Not present** | Verified across `app/` and `gradle/` |

---

## 3. Google Play Console — Top-Level Data Safety Answers

| Question | Recommended Answer | Notes & Evidence |
|---|---|---|
| **Does your app collect or share any of the required user data types?** | **Yes** | Location, Name, Email, User IDs, Purchase history, App interactions, Search queries (AI web search), Visited hostnames (favicon APIs), Device/Ad IDs. |
| **Is all of the user data collected by your app encrypted in transit?** | **No** *(strictly speaking)* | All VEYRA API/Firebase/AdMob/weather calls use HTTPS, **but** `AndroidManifest.xml:56` sets `android:usesCleartextTraffic="true"` and `RealConnectivityMonitor.kt:116,118` probes cleartext `http://connectivitycheck.gstatic.com/generate_204` & `http://neverssl.com/`. |
| **Do you provide a way for users to request that their data is deleted?** | **Yes** | Redirects to `https://veyra.auracommunityact.me/delete-account/` (`VeyraAppLinks.kt:24`). **Confirm webpage is live and actually deletes backend data.** |
| **Account deletion available?** | **Yes** (Web URL) | `Settings > Account > Account > Sign in / Profile > Delete Account` (`AccountProfileScreen.kt:344-372`, `MainActivity.kt:1881`). |
| **Does your app use the Advertising ID (`AD_ID`)?** | **Yes** | Declared in `AndroidManifest.xml:27`; used by `play-services-ads:25.6.0`. |
| **Do you have a Privacy Policy URL?** | **Required before publishing** | Add in Play Console and link inside the app (not currently linked in source code). |
| **Do any third-party SDKs collect data independently?** | **Yes** | Google Mobile Ads SDK (`play-services-ads:25.6.0`) and Firebase Auth/Firestore. |

---

## 4. Google Play Console — Checkbox-by-Checkbox Table

| Play Console Category / Data Type | Collected | Shared | Processed Ephemerally | Optional or Required | Purpose(s) | Explanation & Evidence |
|---|---|---|---|---|---|---|
| **Location — Approximate location** | **Yes** | **Yes** | **Yes** *(not stored on VEYRA server; cached locally)* | Optional | App functionality | Sent to Open-Meteo & BigDataCloud for Home Weather (`VeyraLocationProvider.kt:34-183`; `OpenMeteoApiService.kt:12-39`). |
| **Location — Precise location** | **Yes** | **Yes** | **Yes** | Optional | App functionality | Used only if fine location granted without coarse (`VeyraLocationProvider.kt:61,109-113`). Consider removing `ACCESS_FINE_LOCATION` if coarse weather is sufficient. |
| **Personal info — Name** | **Yes** | **No** *(Firebase = service provider)* | No | Optional | Account management | Firebase Auth `displayName` (`FirebaseAuthRepository.kt:211-214,389`). |
| **Personal info — Email address** | **Yes** | **No** | No | Optional | Account management, Security/Fraud prevention | Firebase Auth, Cloudflare Workers, Admin D1 `admin_sessions` (`FirebaseAuthRepository.kt:390`; `backend/veyra-admin-api/schema.sql:7`). |
| **Personal info — User IDs** | **Yes** | **No** | No | Optional | Account management, App functionality, Security | Firebase `uid` sent to Workers & Firestore (`FirestoreWebmasterRepository.kt:607`; `VeyraPaymentsApiClient.kt`). |
| **Personal info — Address / Phone / Race / Politics / Religion / Sexual orientation / Other** | **No** | **No** | N/A | N/A | N/A | Not collected in source code. |
| **Financial info — Purchase history** | **Yes** | **Yes** (Razorpay) | No | Optional | App functionality (Premium), Fraud prevention | Subscription/payment IDs stored/verified via `veyra-payments-api` & Razorpay (`VeyraPaymentsApiClient.kt:136-373`). |
| **Financial info — Payment info (card/UPI/bank)** | **No** *(entered externally on Razorpay checkout)* | **No** | N/A | N/A | N/A | `razorpay-checkout` SDK is commented out (`app/build.gradle.kts:171`); opens `rzp.io` / `checkout.razorpay.com`. Verify Razorpay external flow compliance. |
| **Messages / Contacts / Calendar / Health & Fitness** | **No** | **No** | N/A | N/A | N/A | None present. |
| **Photos and videos** | **No** *(local-only)* | **No** | N/A | N/A | N/A | Photo Picker saves avatar & AI image attachments on-device only (`ProfileAvatarStorage.kt:13-20`; `VeyraAiChatDatabase.kt:38`). Remote Google `photoUrl` loaded via Coil, not uploaded. |
| **Audio files / Files and documents** | **No** | **No** | N/A | N/A | N/A | Downloads & Private Storage remain on device. |
| **App activity — App interactions** | **Yes** | **Yes** (AdMob) | No / **Unknown** | Required (while ads enabled) | Advertising, Analytics, Fraud prevention | AdMob native ad impressions/clicks (`DiscoverNativeAdController.kt:146-159`). |
| **App activity — In-app search history** | **Yes** | **Yes** (DuckDuckGo) | **Unknown** | Optional | App functionality | Local history stays on device, but AI Web Search queries go to `html.duckduckgo.com` (`DuckDuckGoSearchProvider.kt:16`). |
| **App activity — Other user-generated content** | **Yes** | **No** | No | Optional | App functionality | Webmaster domains, sitemaps & URL removal requests stored in Firestore (`FirestoreWebmasterRepository.kt:607,1102`). |
| **Web browsing — Web browsing history** | **Yes** *(visited hostnames)* | **Yes** (Google & DuckDuckGo) | **Unknown** | Required (while third-party favicon fetch enabled) | App functionality | Full URLs stay local in `aura_browser.db`, **but visited domains (`$host`) are sent to `www.google.com/s2/favicons` & `icons.duckduckgo.com/ip3/`** (`FaviconModels.kt:252-253`). |
| **App info and performance — Crash logs / Diagnostics / Other** | **Yes (AdMob SDK)** / **Unknown** | **Yes** (AdMob) | **Unknown** | Automatic with AdMob | Advertising, Diagnostics | No custom crash SDK; Google Mobile Ads SDK collects diagnostics/performance independently. |
| **Device or other IDs** | **Yes** | **Yes** (AdMob) | No | Automatic with AdMob | Advertising, Fraud prevention | `AD_ID` permission + `play-services-ads:25.6.0` (`AndroidManifest.xml:27`). |

> **Websites visited in GeckoView:** Data collected directly by user-visited websites (cookies, form inputs, IPs, site analytics) is independent third-party website activity—not VEYRA app collection. The declarations above cover VEYRA's own SDKs, APIs, and background requests (favicon CDNs, weather, DoH, AdMob).

---

## 5. Third-Party Services Receiving Data

| Third-Party Service | Data Sent | Endpoint / SDK |
|---|---|---|
| **Google Mobile Ads (AdMob)** | Advertising ID (`AD_ID`), IP, device/OS metadata, ad impressions/clicks, diagnostics | `play-services-ads:25.6.0` (initialized in `VeyraApplication.onCreate()`) |
| **Google / Firebase Auth & Credential Manager** | Name, email, Google ID token, password (email sign-in/up), UID | `firebase-auth`, `androidx.credentials`, `googleid` |
| **Google Cloud Firestore** | UID, Webmaster domains, sitemap URLs, verification token hashes, removal requests | `firebase-firestore` (`FirestoreWebmasterRepository.kt`) |
| **Razorpay** | External checkout payment fields; server-side subscription/payment IDs & status | `https://rzp.io/...`, `checkout.razorpay.com`, `https://api.razorpay.com` (via Worker) |
| **Open-Meteo** | Latitude, longitude, searched city names, IP | `https://api.open-meteo.com/v1/forecast`, `https://geocoding-api.open-meteo.com/v1/search` |
| **BigDataCloud** | Latitude, longitude, IP (fallback reverse geocoding) | `https://api.bigdatacloud.net/data/reverse-geocode-client` |
| **Google & DuckDuckGo Favicon APIs** | **Visited website hostnames (`$host`)**, IP | `https://www.google.com/s2/favicons?domain=$host&sz=128`, `https://icons.duckduckgo.com/ip3/$host.ico` |
| **DuckDuckGo HTML Search** | AI Assistant web search queries, IP | `https://html.duckduckgo.com/html/` |
| **DoH DNS Providers** | DNS domain queries, IP | `dns.adguard-dns.com`, `adblock.dns.mullvad.net`, `freedns.controld.com`, `dns.quad9.net`, `security.cloudflare-dns.com`, `dns.nextdns.io` |
| **RSS Feeds & Blocklists** | Standard HTTPS request metadata (IP, User-Agent) | `pgl.yoyo.org`, `urlhaus.abuse.ch`, BBC, Ars Technica, Times of India, Navbharat Times, Variety, ESPN, The Verge, The Hindu, The Guardian, LiveMint, ScienceDaily, Polygon, FeedBurner |
| **GitHub API / Releases** | Standard HTTPS request metadata (IP, User-Agent) | `https://api.github.com`, `https://github.com` (Local AI model downloads) |
| **Connectivity Probes** | Cleartext HTTP probe (no user payload) | `http://connectivitycheck.gstatic.com/generate_204`, `http://neverssl.com/` |

---

## 6. Local-Only vs. Encrypted Data Storage

| Storage | Contents | Encrypted at Rest? | Excluded from Auto Backup? |
|---|---|---|---|
| `veyra_ai_chat.db` | On-device Gemma 4 AI conversations & image attachment URIs | **Yes** (SQLCipher AES-256) | Yes (`backup_rules.xml:7-9`) |
| `veyra_passwords_vault/passwords.enc` | Saved website logins | **Yes** (Android Keystore AES-256-GCM + AAD) | **No** *(fix recommended)* |
| `VeyraPrivateStorage` | User encrypted private files | **Yes** (AES-256) | Cloud backup: Yes; Device transfer: **No** (`data_extraction_rules.xml:15-25`) |
| `aura_browser.db` | History, bookmarks, downloads, closed tabs, site permissions, notifications, legacy AI chats | **No** | **No** *(fix recommended)* |
| `veyra_homepage_discover.db` | Cached weather, discover signals/interests/languages | **No** | **No** |
| `veyra_browser_prefs` (DataStore) | Browser settings | **No** | **No** |
| `veyra_device_accounts_metadata` | Account switcher metadata (`uid`, `displayName`, `email`, `photoUrl`) | **No** | **No** |
| `veyra_webmaster_token_vault` | Raw Webmaster verification tokens | **No** *(plaintext SharedPrefs)* | **No** *(fix recommended)* |
| `veyra_recent_searches_prefs` | Recent searches | **No** | **No** |
| `veyra_premium_entitlement_cache` | Cached subscription status | **No** | **No** |
| `filesDir/profile_avatars/` + `veyra_profile_local_avatars` | User-picked profile avatar JPEGs | **No** | **No** |

---

## 7. Android Permissions Declaration Reference

| Permission | Classification | Play Console Action / Usage |
|---|---|---|
| `REQUEST_INSTALL_PACKAGES` | **High-Risk / Restricted** | Requires **Play Console Declaration Form**. Used for user-initiated APK/APKS/XAPK installs via `VeyraApkInstaller` (`VeyraApkInstaller.kt:48-164`). |
| `com.google.android.gms.permission.AD_ID` | **Advertising ID** | Must declare **Yes** in Play Console Advertising ID declaration while `play-services-ads` is active. |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | Runtime (Dangerous) | Home Weather (`VeyraLocationProvider.kt`) + website permission prompts. |
| `CAMERA`, `RECORD_AUDIO` | Runtime (Dangerous) | Granted only to websites requesting camera/mic through GeckoView permissions. |
| `POST_NOTIFICATIONS` | Runtime (Dangerous) | Download progress & website notifications (`MainActivity.kt:347`). |
| `CREDENTIAL_MANAGER_SET_ORIGIN` | Normal / Special | WebAuthn / Passkey origin binding. |
| `USE_BIOMETRIC` | Normal | `BiometricPrompt` lock for Ghost Mode, Private Storage, Saved Passwords. |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `VIBRATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `RECEIVE_BOOT_COMPLETED` | Normal / Install-time | Standard networking, downloads foreground service, boot cleanup/recovery. |

---

## 8. Privacy Policy Must-Include Disclosures

Make sure the live privacy policy hosted for `VEYRA` explicitly covers:
1. **Account Data:** Name, email, Firebase UID, and profile photo URL (via Firebase Auth & Google Sign-In).
2. **Location Data:** Approximate (and optional precise) location sent to **Open-Meteo** and **BigDataCloud** for Home Weather.
3. **Advertising & Identifiers:** Google **AdMob** usage (`AD_ID`, device/IP info, ad impressions/clicks) and personalized vs. non-personalized ad behavior.
4. **Subscriptions & Payments:** External **Razorpay** checkout handling and server-side storage/verification of subscription IDs, payment IDs, plan types, and status on Cloudflare Workers.
5. **Browsing & AI Disclosures:** Local-only storage of browsing history, bookmarks, downloads, Saved Passwords Vault, Private Storage, and on-device Gemma 4 AI chats; **third-party transmission of visited hostnames** to Google & DuckDuckGo favicon services; DNS lookups to chosen DoH providers; AI web-search queries sent to DuckDuckGo; and independent collection by visited websites.
6. **Webmaster & Admin Data:** Submitted domains, sitemaps, URL removal requests, API key metadata/usage logs, and hashed IP addresses (`client_ip_hash`) for Super Admin sessions.
7. **Account & Data Deletion:** Direct link to `https://veyra.auracommunityact.me/delete-account/` and explanation of what is deleted vs. retained for billing/legal compliance.

---

## 9. Account Deletion & App Links Compliance

- **In-app flow:** `Settings > Account > Account > Sign in / Profile > Delete Account` displays confirmation dialog (**Delete Account** / **Cancel** / **Continue**) and redirects to `https://veyra.auracommunityact.me/delete-account/` (`AccountProfileScreen.kt:344-372`, `MainActivity.kt:1881`, `VeyraAppLinks.kt:24`).
- **Loop-free redirect:** Uses `DomainVerificationManager` when verified; otherwise opens an external Custom Tab/browser excluding `com.veyra.aurastudio` (`VeyraAppLinks.kt:71-167`).
- **Manual steps required:**
  1. Host `https://veyra.auracommunityact.me/.well-known/assetlinks.json` (HTTPS, HTTP 200, `Content-Type: application/json`, no redirects) with package `com.veyra.aurastudio` and both Play App Signing SHA-256 and upload key SHA-256 fingerprints.
  2. Verify on a device via: `adb shell pm get-app-links com.veyra.aurastudio`.
  3. Confirm `https://veyra.auracommunityact.me/delete-account/` is live and actually cascade-deletes backend data (Firebase Auth, Firestore Webmaster docs, Developer API keys, Admin D1 `admin_sessions`, and Razorpay mappings — **no deletion endpoint exists in `backend/`**).

---

## 10. Pre-Launch Security & Compliance Action Items

| Priority | Issue | Location | Recommended Fix |
|---|---|---|---|
| **HIGH** | Missing UMP consent flow for AdMob | `VeyraApplication.kt:20`, `AdMobConfig.kt:15-18` | Integrate Google UMP SDK and collect EEA/UK/GDPR consent before initializing AdMob / requesting live ads. |
| **HIGH** | Missing Privacy Policy URL in app & no backend deletion cascade | `strings.xml`, `backend/` | Add Privacy Policy link in Settings/About/Auth and implement verified server-side deletion endpoint behind `/delete-account/`. |
| **MEDIUM** | Incomplete Android Auto Backup exclusions | `AndroidManifest.xml:47`, `backup_rules.xml`, `data_extraction_rules.xml` | Exclude `aura_browser.db`, `veyra_webmaster_token_vault`, `veyra_passwords_vault`, `veyra_device_accounts_metadata`, `veyra_recent_searches_prefs`, `veyra_premium_entitlement_cache`, `veyra_browser_prefs`, and `profile_avatars` (or set `android:allowBackup="false"`). |
| **MEDIUM** | Plaintext Webmaster verification tokens | `FirestoreWebmasterRepository.kt:42-65` | Encrypt `veyra_webmaster_token_vault` with `PrivateStorageCryptoEngine` (Android Keystore AES-256-GCM). |
| **MEDIUM** | Visited hostnames sent to third-party favicon APIs | `FaviconModels.kt:252-253` | Fetch favicons directly from visited origins, or disclose **Web browsing history** sharing in Play Data Safety. |
| **MEDIUM** | Release minification disabled | `app/build.gradle.kts:81` | Enable R8 minification (`isMinifyEnabled = true`) with tested keep rules for GeckoView, SQLCipher, Room, and AdMob. |
| **LOW** | Dead in-app `deleteAccount()` method | `FirebaseAuthRepository.kt:259-284` | Remove unused method if account deletion is strictly web-based. |
| **LOW** | Cleartext connectivity probe | `RealConnectivityMonitor.kt:116,118` | Switch `http://connectivitycheck.gstatic.com/generate_204` to HTTPS. |
| **INFO** | Secrets check | `app/google-services.json:32` | Only standard public Firebase Android API key present (`AIzaSyCf***REDACTED***`, len=39) — restrict by package name & SHA-1 in Google Cloud Console. No private keys, Razorpay secrets, or `.env` secrets found. |

---

## 11. Manual Verification Checklist (`UNKNOWN` Items)

- [ ] Confirm live **AdMob** production Data Safety disclosures once `AdMobConfig.TEST_MODE` is changed from `true` to `false`.
- [ ] Verify deployed **Cloudflare Worker** retention policies and edge IP access logs outside this repository.
- [ ] Verify exact customer fields collected/retained on **Razorpay** hosted checkout (`rzp.io/rzp/r4S9hTKY`, `rzp.io/rzp/dQdoEXA`).
- [ ] Verify both your **Privacy Policy URL** and **`https://veyra.auracommunityact.me/delete-account/`** are live, accessible, and functional.
- [ ] Complete Play Console declarations for **`REQUEST_INSTALL_PACKAGES`** and **Advertising ID (`AD_ID`)**.
