# VEYRA Browser Privacy Policy

**Effective Date:** Version 1.0.0  
**Publisher:** Aura Community ACT  
**Application:** VEYRA Browser (`com.veyra.aurastudio`)

---

## 1. Privacy Philosophy

VEYRA Browser is designed with a **local-first** architecture. We do not require an account to browse the web, we do not collect unnecessary personal information, and we **never** upload your browsing history, bookmarks, or open tabs to Aura Community ACT servers.

## 2. Data Stored Locally on Your Device

To provide core browser functionality, VEYRA Browser stores the following data strictly on your Android device using Room (SQLite) and Jetpack DataStore:

- **Browsing History** (Standard mode only): Page titles, URLs, and visit timestamps. You can delete individual items or clear all history anytime.
- **Bookmarks & Start Page Shortcuts**: Websites you save and organize into folders.
- **Download Records**: File names, source URLs, and download status references from Android's DownloadManager.
- **Website Permissions**: Per-origin choices (Allow, Block, Ask) for Camera, Microphone, Location, Notifications, JavaScript, Images, and Popups.
- **Browser Preferences**: Theme, accent color, default search engine, toolbar position, tracking protection, and zoom settings.

You can clear browsing data, cookies, cache, site storage, and history at any time via **Settings → Privacy & Security → Clear Browsing Data**.

## 3. Private Browsing Mode

When you open a **Private Tab**:
- VEYRA creates an isolated Mozilla GeckoView private session (`usePrivateMode(true)`).
- Browsing history and new bookmarks are not saved to local storage.
- Private cookies and temporary session permissions are cleared when private tabs are closed.

**Important Limitation:** Private browsing protects your local activity on this device only. It **does not** make you anonymous online—your Internet Service Provider (ISP), Wi-Fi network administrator, employer, and the websites you visit can still observe your network traffic and IP address.

## 4. Permissions & Hardware Access

VEYRA Browser requests Android runtime permissions strictly on demand:
- **Internet & Network State**: Required to load webpages you navigate to.
- **Camera, Microphone, Location, Notifications**: Never requested during onboarding or startup. Requested only when an HTTPS website asks for access and you approve VEYRA's website permission dialog first.
- **File Uploads**: Uses Android's built-in system document picker (`ACTION_GET_CONTENT`) with zero broad storage permissions.

## 5. Third-Party Websites & Search Engines

When you search or visit external websites, your queries and requests are sent directly from Mozilla GeckoView to the search engine or website you chose. Those third parties operate under their own privacy policies.

## 6. Future Optional Features

Any future cloud sync or optional connected features introduced by Aura Community ACT will remain strictly opt-in and require transparent user consent before enabling.

## 7. Contact

For privacy questions or security reports, contact **Aura Community ACT** via the official project repository.
