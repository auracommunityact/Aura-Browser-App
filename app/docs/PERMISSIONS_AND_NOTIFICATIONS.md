# Website Permissions & Native Notifications

VEYRA Browser implements a real two-level website permission engine and native Android notification delivery pipeline built on its active **Mozilla GeckoView** engine (with legacy `WebChromeClient` wrappers maintained in `WebViewPermissionManager`).

## Architecture Overview

### 1. Origin Identity & Security (`OriginNormalizer`)
- Every permission and notification decision is keyed by the exact normalized origin: `scheme + hostname + port`.
- Trailing dots are stripped (`example.com.` → `example.com`) and default ports (`:443` for HTTPS, `:80` for HTTP) are normalized while custom ports (`:8443`, `:8080`) stay strictly isolated.
- JavaScript-supplied domain strings are never trusted; origins come exclusively from engine permission/notification callbacks.
- `http://`, `https://`, custom ports, and subdomains never share permission grants.

### 2. Two-Level Permission Engine (`WebViewPermissionManager`, `WebsitePermissionRepository`)
- **Level A (Android OS runtime):** Checked on every request via `AndroidPermissionChecker` (`CAMERA`, `RECORD_AUDIO`, `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION`, `POST_NOTIFICATIONS` on Android 13+).
- **Level B (Per-origin consent):** Persisted in Room (`website_permissions` table) for Normal browsing and kept strictly in memory for Incognito browsing.
- **Default behavior:** `DENY` / `ASK` (never auto-grants).
- **Scopes & Revocation:**
  - Supports **Allow this visit** (session-only; cleared on tab close or origin change), **Allow while using** (persisted), **Ask**, and **Block**.
  - Blocking/resetting permissions or clearing site data immediately cancels pending prompts (`revokePendingForOrigin*`), dismisses active OS notifications, and removes tracked origin subscriptions.
- **Standalone PWA (`WebAppActivity`):** Enforces a strict default-deny `GeckoSession.PermissionDelegate`.
- **Site Settings Manager (`WebsitePermissionsScreen`):** Keeps exact `scheme + host + port` origins distinct, provides 3-state `Allow / Ask / Block` chips for ask-capable categories, shows scope/timestamp metadata and `"Android permission revoked"` warnings, includes **Revoke all permissions** and **Clear permissions**, and exposes the honest **Platform & Engine Capabilities** matrix.

### 3. Native Website Notifications (`GeckoRuntimeProvider`, `WebsiteNotificationManager`)
- Real `GeckoRuntime.webNotificationDelegate` events route through `BrowserViewModel` into `WebsiteNotificationManager`.
- Enforces:
  1. Global website notifications preference.
  2. Valid normalized secure origin (HTTPS or localhost loopback).
  3. Strict Incognito suppression (never persists to Room or exposes private content on the OS notification shade/lock screen).
  4. Explicit per-origin `ALLOW` consent.
  5. Android 13+ `POST_NOTIFICATIONS` runtime check **before** persisting, subscribing, or returning `true`.
  6. Per-origin burst rate limit (5 notifications per 60 seconds).
  7. Control/BiDi character stripping (`U+202A..202E`, `U+2066..2069`, `U+200E`, `U+200F`, ASCII `< 0x20`/`0x7F`).
  8. Same-origin safe `http(s)` target URL enforcement and HTTPS-only bounded favicon loading (≤128 KB, ≤128px, 2.5s timeout).
- Tracks normal-mode subscription metadata in `WebsiteNotificationSubscriptionStore` (no sensitive payloads stored).
- Uses Android `NotificationChannel` (`aura_website_notifications`), `NotificationCompat`, and immutable `PendingIntent`s routed via `NotificationTabRouter` (focuses exact open normal tab with zero reload, reuses same-origin or blank Home tab, otherwise opens one new normal tab, and blocks unsafe schemes).

## Manifest Permission Minimization
VEYRA does **not** declare or request:
- `READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` (file/photo uploads use zero-permission Android system picker).
- `BLUETOOTH`, `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT` (Web Bluetooth is unsupported in the engine).

## Engine & Platform Limitations

| Capability | Status | Details |
| :--- | :--- | :--- |
| Camera / Microphone | Supported | Gated by GeckoView/WebView callbacks + Android OS runtime permission. |
| Geolocation | Supported | Per-origin prompt + Android Location permission. |
| Foreground & Active-Session Notifications | Supported | Delivered natively via `GeckoRuntime.webNotificationDelegate` + `NotificationManager`. |
| File & Photo Selection | System Picker | Zero-permission Android system picker on explicit user tap. |
| Protected Media (DRM) | Supported | Per-origin gated via `PERMISSION_MEDIA_KEY_SYSTEM_ACCESS` / `RESOURCE_PROTECTED_MEDIA_ID`. |
| Clipboard | Restricted | Browser-enforced secure context & user-gesture rules; silent background reads blocked. |
| Web Bluetooth | Not Supported | Not exposed by Mozilla GeckoView or Android System WebView; honestly disabled. |
| Closed-App Background Web Push | Requires Push Relay | Arbitrary-website closed-app Web Push requires a dedicated VAPID / Mozilla Autopush / FCM relay server and background push client (`firebase-messaging`). Without that infrastructure, VEYRA reports `supportsBackgroundWebPush = false` rather than simulating push delivery. |
