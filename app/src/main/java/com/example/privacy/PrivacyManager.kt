package com.example.privacy

import android.content.Context
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import com.example.settings.BrowserPreferences

data class ClearDataOptions(
    val clearHistory: Boolean = true,
    val clearCookies: Boolean = true,
    val clearCache: Boolean = true,
    val clearSiteStorage: Boolean = true,
    val clearClosedTabs: Boolean = false
)

object PrivacyManager {

    const val MOBILE_USER_AGENT_SUFFIX = " AuraBrowser/1.0"
    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 AuraBrowser/1.0"

    fun applySecureWebViewSettings(
        webView: WebView,
        preferences: BrowserPreferences,
        isIncognito: Boolean,
        isDesktopMode: Boolean
    ) {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = !isIncognito
        settings.databaseEnabled = !isIncognito
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        @Suppress("DEPRECATION")
        settings.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        settings.allowUniversalAccessFromFileURLs = false
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.setGeolocationEnabled(true)
        settings.loadsImagesAutomatically = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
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

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(!isIncognito && preferences.acceptCookies)
        cookieManager.setAcceptThirdPartyCookies(
            webView,
            !isIncognito && preferences.acceptCookies && !preferences.blockThirdPartyCookies
        )
    }

    /**
     * Applies per-origin content permissions (JavaScript, Images, Pop-ups) directly to a WebView.
     */
    fun applySiteContentPermissions(
        webView: WebView,
        permissions: Map<com.example.permissions.WebsitePermissionType, com.example.permissions.PermissionState>
    ) {
        val settings = webView.settings
        val jsState = permissions[com.example.permissions.WebsitePermissionType.JAVASCRIPT]
            ?: com.example.permissions.WebsitePermissionType.JAVASCRIPT.defaultState
        val imagesState = permissions[com.example.permissions.WebsitePermissionType.IMAGES]
            ?: com.example.permissions.WebsitePermissionType.IMAGES.defaultState
        val popupsState = permissions[com.example.permissions.WebsitePermissionType.POPUPS]
            ?: com.example.permissions.WebsitePermissionType.POPUPS.defaultState

        settings.javaScriptEnabled = jsState != com.example.permissions.PermissionState.BLOCK
        settings.loadsImagesAutomatically = imagesState != com.example.permissions.PermissionState.BLOCK
        settings.javaScriptCanOpenWindowsAutomatically = popupsState == com.example.permissions.PermissionState.ALLOW
    }

    /**
     * Clears cookies scoped specifically to the target origin without wiping unrelated websites.
     */
    fun clearSiteCookiesForOrigin(origin: String) {
        val normalized = com.example.permissions.OriginNormalizer.normalizeOrigin(origin) ?: return
        val host = com.example.permissions.OriginNormalizer.extractDisplayHost(normalized)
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
        val normalized = com.example.permissions.OriginNormalizer.normalizeOrigin(origin) ?: return
        WebStorage.getInstance().deleteOrigin(normalized)
    }

    fun clearIncognitoWebView(context: Context, webView: WebView) {
        webView.stopLoading()
        webView.clearCache(true)
        webView.clearFormData()
        webView.clearHistory()
        webView.clearMatches()
        WebViewDatabase.getInstance(context).clearFormData()
        WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword()
    }

    fun endIncognitoSession(context: Context) {
        CookieManager.getInstance().removeSessionCookies(null)
        CookieManager.getInstance().flush()
        WebViewDatabase.getInstance(context).clearFormData()
        WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword()
    }

    fun clearBrowsingData(
        context: Context,
        activeWebViews: Collection<WebView>,
        options: ClearDataOptions
    ) {
        if (options.clearCookies) {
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
        if (options.clearSiteStorage) {
            WebStorage.getInstance().deleteAllData()
            WebViewDatabase.getInstance(context).clearFormData()
            WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword()
        }
        if (options.clearHistory) {
            activeWebViews.forEach { it.clearHistory() }
        }
    }
}
