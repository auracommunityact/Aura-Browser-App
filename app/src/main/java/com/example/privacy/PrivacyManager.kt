package com.example.privacy

import android.content.Context
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import com.example.browser.WebAuthDiagnostics
import com.example.permissions.OriginNormalizer
import com.example.permissions.PermissionState
import com.example.permissions.WebsitePermissionType
import com.example.settings.BrowserPreferences

enum class DeleteBrowsingTimeRange(val label: String, val durationMs: Long?) {
    LAST_15_MINUTES("Last 15 minutes", 15L * 60L * 1000L),
    LAST_HOUR("Last hour", 60L * 60L * 1000L),
    LAST_24_HOURS("Last 24 hours", 24L * 60L * 60L * 1000L),
    LAST_7_DAYS("Last 7 days", 7L * 24L * 60L * 60L * 1000L),
    ALL_TIME("All time", null);

    fun cutoffEpochMs(nowMs: Long = System.currentTimeMillis()): Long? =
        durationMs?.let { (nowMs - it).coerceAtLeast(0L) }
}

data class ClearDataOptions(
    val clearHistory: Boolean = true,
    val clearCookies: Boolean = true,
    val clearCache: Boolean = true,
    val clearSiteStorage: Boolean = true,
    val clearSiteSettings: Boolean = false,
    val clearClosedTabs: Boolean = false,
    val timeRange: DeleteBrowsingTimeRange = DeleteBrowsingTimeRange.ALL_TIME
)

object PrivacyManager {

    const val MOBILE_USER_AGENT_SUFFIX = " AuraBrowser/1.0"
    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 AuraBrowser/1.0"

    // VEYRA runs on Mozilla GeckoView, not Android System WebView. Track whether any legacy
    // android.webkit.WebView was ever attached so we never boot Chromium singletons (CookieManager,
    // WebStorage, WebViewDatabase) unnecessarily during lifecycle or cleanup calls.
    @Volatile
    private var isLegacyWebViewInitialized: Boolean = false

    fun applySecureWebViewSettings(
        webView: WebView,
        preferences: BrowserPreferences,
        isIncognito: Boolean,
        isDesktopMode: Boolean
    ) {
        isLegacyWebViewInitialized = true
        val settings = webView.settings

        // Core web compatibility required for login, signup, OTP, and SPA auth flows
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        @Suppress("DEPRECATION")
        settings.databaseEnabled = !isIncognito

        // Strictly harden file & content access (never enable globally)
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        @Suppress("DEPRECATION")
        settings.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        settings.allowUniversalAccessFromFileURLs = false

        // Enable real multi-window / popup support so WebChromeClient.onCreateWindow()
        // preserves window.opener for login, SSO, OTP, and payment verification popups.
        // Unsolicited non-gesture ad popups are filtered inside onCreateWindow().
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true

        settings.setGeolocationEnabled(true)
        settings.loadsImagesAutomatically = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true

        // Never enable MIXED_CONTENT_ALWAYS_ALLOW globally
        settings.mixedContentMode = if (preferences.httpsOnly) {
            WebSettings.MIXED_CONTENT_NEVER_ALLOW
        } else {
            WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }

        settings.cacheMode = if (isIncognito) {
            WebSettings.LOAD_NO_CACHE
        } else {
            WebSettings.LOAD_DEFAULT
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.safeBrowsingEnabled = true
        }

        val defaultUa = WebSettings.getDefaultUserAgent(webView.context)
        settings.userAgentString = if (isDesktopMode) {
            DESKTOP_USER_AGENT
        } else {
            "$defaultUa$MOBILE_USER_AGENT_SUFFIX"
        }

        // CRITICAL FIX: CookieManager.setAcceptCookie() is process-global across all WebViews.
        // Never disable global cookies just because an Incognito tab is created, otherwise
        // every normal tab's login sessions break immediately.
        try {
            val cookieManager = CookieManager.getInstance()
            if (!isIncognito) {
                cookieManager.setAcceptCookie(preferences.acceptCookies)
            }
            cookieManager.setAcceptThirdPartyCookies(
                webView,
                !isIncognito && preferences.acceptCookies && !preferences.blockThirdPartyCookies
            )
        } catch (e: Exception) {
            WebAuthDiagnostics.logCookieIssue("Failed to configure CookieManager: ${e.message}")
        }
    }

    /**
     * Persists in-memory WebView cookies to disk so normal login sessions survive app restarts.
     */
    fun flushCookies() {
        if (!isLegacyWebViewInitialized) return
        try {
            CookieManager.getInstance().flush()
        } catch (e: Exception) {
            WebAuthDiagnostics.logCookieIssue("Failed to flush cookies: ${e.message}")
        }
    }

    /**
     * Applies per-origin content permissions (JavaScript, Images) to a WebView.
     * Note: Pop-up filtering is enforced inside WebChromeClient.onCreateWindow() so that
     * user-initiated login/OAuth/OTP popups are never silently broken by default settings.
     */
    fun applySiteContentPermissions(
        webView: WebView,
        permissions: Map<WebsitePermissionType, PermissionState>
    ) {
        isLegacyWebViewInitialized = true
        val settings = webView.settings
        val jsState = permissions[WebsitePermissionType.JAVASCRIPT]
            ?: WebsitePermissionType.JAVASCRIPT.defaultState
        val imagesState = permissions[WebsitePermissionType.IMAGES]
            ?: WebsitePermissionType.IMAGES.defaultState

        settings.javaScriptEnabled = jsState != PermissionState.BLOCK
        settings.loadsImagesAutomatically = imagesState != PermissionState.BLOCK
        // Keep multiple windows enabled so WebChromeClient.onCreateWindow can selectively
        // allow auth/user-gesture popups and block unsolicited popups per-origin.
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
    }

    /**
     * Clears cookies scoped specifically to the target origin without wiping unrelated websites.
     */
    fun clearSiteCookiesForOrigin(origin: String) {
        if (!isLegacyWebViewInitialized) return
        val normalized = OriginNormalizer.normalizeOrigin(origin) ?: return
        val host = OriginNormalizer.extractDisplayHost(normalized)
        val cookieManager = CookieManager.getInstance()
        val rawCookies = cookieManager.getCookie(normalized).orEmpty()
        if (rawCookies.isNotBlank()) {
            rawCookies.split(";").forEach { pair ->
                val name = pair.substringBefore("=").trim()
                if (name.isNotBlank()) {
                    cookieManager.setCookie(normalized, "$name=; Max-Age=0; path=/")
                    cookieManager.setCookie(normalized, "$name=; Max-Age=0; domain=$host; path=/")
                    cookieManager.setCookie(normalized, "$name=; Max-Age=0; domain=.$host; path=/")
                }
            }
            cookieManager.flush()
        }
    }

    /**
     * Clears WebStorage (localStorage, IndexedDB, WebSQL) scoped strictly to the target origin.
     */
    fun clearSiteDataForOrigin(origin: String) {
        if (!isLegacyWebViewInitialized) return
        val normalized = OriginNormalizer.normalizeOrigin(origin) ?: return
        WebStorage.getInstance().deleteOrigin(normalized)
    }

    fun clearIncognitoWebView(context: Context, webView: WebView) {
        isLegacyWebViewInitialized = true
        webView.stopLoading()
        webView.clearCache(true)
        @Suppress("DEPRECATION")
        webView.clearFormData()
        webView.clearHistory()
        webView.clearMatches()
        @Suppress("DEPRECATION")
        WebViewDatabase.getInstance(context).clearFormData()
        @Suppress("DEPRECATION")
        WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword()
    }

    fun endIncognitoSession(context: Context) {
        if (!isLegacyWebViewInitialized) return
        try {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeSessionCookies(null)
            cookieManager.flush()
        } catch (e: Exception) {
            WebAuthDiagnostics.logCookieIssue("Failed to clear incognito session cookies: ${e.message}")
        }
        @Suppress("DEPRECATION")
        WebViewDatabase.getInstance(context).clearFormData()
        @Suppress("DEPRECATION")
        WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword()
    }

    fun clearBrowsingData(
        context: Context,
        activeWebViews: Collection<WebView>,
        options: ClearDataOptions
    ) {
        val shouldTouchWebViewSingletons = isLegacyWebViewInitialized || activeWebViews.isNotEmpty()
        if (options.clearCookies && shouldTouchWebViewSingletons) {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
        }
        if (options.clearCache) {
            activeWebViews.forEach { it.clearCache(true) }
            try {
                context.cacheDir.listFiles()?.forEach { file ->
                    if (file.name.contains("webview", ignoreCase = true) || file.name.contains("http", ignoreCase = true)) {
                        file.deleteRecursively()
                    }
                }
            } catch (_: Exception) {
            }
        }
        if (options.clearSiteStorage && shouldTouchWebViewSingletons) {
            WebStorage.getInstance().deleteAllData()
            @Suppress("DEPRECATION")
            WebViewDatabase.getInstance(context).clearFormData()
            @Suppress("DEPRECATION")
            WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword()
        }
        if (options.clearHistory) {
            activeWebViews.forEach { it.clearHistory() }
        }
    }
}
