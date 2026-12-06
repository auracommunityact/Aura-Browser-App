package com.example.tabs

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import com.example.browser.AuraWebViewFactory
import com.example.browser.WebViewEventCallbacks
import com.example.permissions.OriginNormalizer
import com.example.permissions.PermissionState
import com.example.permissions.WebsitePermissionType
import com.example.privacy.PrivacyManager
import com.example.search.SearchUrlResolver
import com.example.settings.BrowserPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class TabManager(
    private val context: Context,
    private val onVisitRecorded: (title: String, url: String) -> Unit,
    private val onClosedTabSaved: (title: String, url: String) -> Unit,
    private val onSessionChanged: (normalUrls: List<String>) -> Unit,
    private val onDownloadRequested: (
        tabId: String,
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String,
        isIncognito: Boolean
    ) -> Unit,
    private val onFileChooserRequested: (
        ValueCallback<Array<Uri>>,
        WebChromeClient.FileChooserParams?
    ) -> Boolean,
    private val onWebPermissionRequest: (tabId: String, request: PermissionRequest, isIncognito: Boolean) -> Unit = { _, req, _ -> req.deny() },
    private val onWebPermissionRequestCanceled: (tabId: String, request: PermissionRequest) -> Unit = { _, _ -> },
    private val onGeolocationPrompt: (tabId: String, origin: String?, callback: GeolocationPermissions.Callback?, isIncognito: Boolean) -> Unit = { _, origin, cb, _ ->
        if (origin != null) cb?.invoke(origin, false, false)
    },
    private val onGeolocationHidePrompt: (tabId: String) -> Unit = {},
    private val onOriginNavigated: (tabId: String, oldOrigin: String?, newOrigin: String?) -> Unit = { _, _, _ -> },
    private val onOriginReady: (tabId: String, webView: WebView, url: String, isIncognito: Boolean) -> Unit = { _, _, _, _ -> },
    private val onNotificationPermissionRequested: (tabId: String, webView: WebView, reqId: String, isIncognito: Boolean) -> Unit = { _, _, _, _ -> },
    private val onWebsiteNotificationPosted: (tabId: String, webView: WebView, title: String, body: String, targetUrl: String, isIncognito: Boolean) -> Unit = { _, _, _, _, _, _ -> },
    private val onGoogleOAuthDetected: (tabId: String, oauthUrl: String, parentUrl: String?, isFromPopup: Boolean) -> Unit = { _, _, _, _ -> },
    private val onOAuthCallbackRedirect: (tabId: String, callbackUri: Uri) -> Unit = { _, _ -> },
    private val onJsDialogRequested: (PendingJsDialog) -> Unit = { dialog ->
        when (dialog) {
            is PendingJsDialog.Alert -> dialog.result.cancel()
            is PendingJsDialog.Confirm -> dialog.result.cancel()
            is PendingJsDialog.Prompt -> dialog.result.cancel()
        }
    },
    private val onHttpAuthError: (tabId: String, url: String, statusCode: Int) -> Unit = { _, _, _ -> },
    private val onTabSwitchedCallback: (previousTabId: String?) -> Unit = {},
    private val onTabClosedCallback: (tabId: String) -> Unit = {},
    private val onIncognitoSessionEnded: () -> Unit = {}
) {
    private val webViews = LinkedHashMap<String, WebView>()
    private val lastOriginsByTab = HashMap<String, String>()
    private val popupsAllowedOrigins = HashSet<String>()
    private var currentPreferences: BrowserPreferences = BrowserPreferences()

    private val _tabs = MutableStateFlow<List<BrowserTab>>(emptyList())
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    private val _activePopupWindow = MutableStateFlow<ActivePopupWindow?>(null)
    val activePopupWindow: StateFlow<ActivePopupWindow?> = _activePopupWindow.asStateFlow()

    private val callbacks = object : WebViewEventCallbacks {
        override fun onPageStarted(tabId: String, url: String) {
            val newOrigin = OriginNormalizer.normalizeOrigin(url)
            val oldOrigin = lastOriginsByTab[tabId]
            if (newOrigin != null) {
                lastOriginsByTab[tabId] = newOrigin
            }
            if (oldOrigin != null && oldOrigin != newOrigin) {
                onOriginNavigated(tabId, oldOrigin, newOrigin)
            }
            updateTab(tabId) { tab ->
                tab.copy(
                    url = url,
                    isHomePage = false,
                    isLoading = true,
                    progress = 10,
                    errorState = null,
                    lastUpdatedAt = System.currentTimeMillis()
                )
            }
        }

        override fun onPageFinished(
            tabId: String,
            url: String,
            title: String,
            canGoBack: Boolean,
            canGoForward: Boolean,
            preview: Bitmap?
        ) {
            val targetTab = _tabs.value.firstOrNull { it.id == tabId }
            updateTab(tabId) { tab ->
                tab.copy(
                    url = url.ifBlank { tab.url },
                    title = title.ifBlank { tab.title },
                    isHomePage = false,
                    isLoading = false,
                    progress = 100,
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    previewBitmap = preview ?: tab.previewBitmap,
                    lastUpdatedAt = System.currentTimeMillis()
                )
            }
            if (targetTab != null && !targetTab.isIncognito && url.isNotBlank() && !url.startsWith("about:")) {
                onVisitRecorded(title, url)
                notifyNormalSessionChanged()
            }
        }

        override fun onProgressChanged(tabId: String, progress: Int) {
            updateTab(tabId) { tab ->
                tab.copy(
                    progress = progress,
                    isLoading = progress in 1..99
                )
            }
        }

        override fun onTitleReceived(tabId: String, title: String) {
            updateTab(tabId) { tab -> tab.copy(title = title) }
        }

        override fun onFaviconReceived(tabId: String, icon: Bitmap?) {
            if (icon != null) {
                updateTab(tabId) { tab -> tab.copy(favicon = icon) }
            }
        }

        override fun onNetworkError(tabId: String, error: WebErrorState) {
            updateTab(tabId) { tab ->
                tab.copy(
                    isLoading = false,
                    progress = 0,
                    errorState = error
                )
            }
        }

        override fun onHttpAuthError(tabId: String, url: String, statusCode: Int) {
            this@TabManager.onHttpAuthError(tabId, url, statusCode)
        }

        override fun onSslError(tabId: String, sslError: PendingSslError) {
            updateTab(tabId) { tab ->
                tab.copy(
                    isLoading = false,
                    pendingSslError = sslError
                )
            }
        }

        override fun onRenderProcessCrashed(tabId: String) {
            val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
            destroyWebView(tabId, tab.isIncognito)
            updateTab(tabId) {
                it.copy(
                    isLoading = false,
                    errorState = WebErrorState(
                        errorCode = -999,
                        description = "This webpage renderer stopped unexpectedly. Tap Retry to reload safely.",
                        failingUrl = it.url
                    )
                )
            }
        }

        override fun onGoogleOAuthDetected(
            tabId: String,
            oauthUrl: String,
            parentUrl: String?,
            isFromPopup: Boolean
        ) {
            this@TabManager.onGoogleOAuthDetected(tabId, oauthUrl, parentUrl, isFromPopup)
        }

        override fun onOAuthCallbackRedirect(tabId: String, callbackUri: Uri) {
            this@TabManager.onOAuthCallbackRedirect(tabId, callbackUri)
        }

        override fun onPopupWindowOpened(popup: ActivePopupWindow) {
            closeActivePopup()
            _activePopupWindow.value = popup
        }

        override fun onPopupWindowUpdated(
            popupId: String,
            url: String?,
            title: String?,
            progress: Int?,
            isLoading: Boolean?
        ) {
            _activePopupWindow.update { current ->
                if (current == null || current.id != popupId) {
                    current
                } else {
                    current.copy(
                        url = url ?: current.url,
                        title = title?.takeIf { it.isNotBlank() } ?: current.title,
                        progress = progress ?: current.progress,
                        isLoading = isLoading ?: current.isLoading
                    )
                }
            }
        }

        override fun onPopupWindowClosed(popupId: String) {
            if (_activePopupWindow.value?.id == popupId) {
                closeActivePopup()
            }
        }

        override fun onJsDialogRequested(dialog: PendingJsDialog) {
            this@TabManager.onJsDialogRequested(dialog)
        }

        override fun onDownloadRequested(
            tabId: String,
            url: String,
            userAgent: String,
            contentDisposition: String,
            mimeType: String,
            isIncognito: Boolean
        ) {
            this@TabManager.onDownloadRequested(
                tabId,
                url,
                userAgent,
                contentDisposition,
                mimeType,
                isIncognito
            )
        }

        override fun onFileChooserRequested(
            callback: ValueCallback<Array<Uri>>,
            params: WebChromeClient.FileChooserParams?
        ): Boolean {
            return this@TabManager.onFileChooserRequested(callback, params)
        }

        override fun onPermissionRequest(tabId: String, request: PermissionRequest, isIncognito: Boolean) {
            onWebPermissionRequest(tabId, request, isIncognito)
        }

        override fun onPermissionRequestCanceled(tabId: String, request: PermissionRequest) {
            onWebPermissionRequestCanceled(tabId, request)
        }

        override fun onGeolocationPermissionsShowPrompt(
            tabId: String,
            origin: String?,
            callback: GeolocationPermissions.Callback?,
            isIncognito: Boolean
        ) {
            onGeolocationPrompt(tabId, origin, callback, isIncognito)
        }

        override fun onGeolocationPermissionsHidePrompt(tabId: String) {
            onGeolocationHidePrompt(tabId)
        }

        override fun onOriginReady(tabId: String, webView: WebView, url: String, isIncognito: Boolean) {
            this@TabManager.onOriginReady(tabId, webView, url, isIncognito)
        }

        override fun onNotificationPermissionRequested(
            tabId: String,
            webView: WebView,
            reqId: String,
            isIncognito: Boolean
        ) {
            this@TabManager.onNotificationPermissionRequested(tabId, webView, reqId, isIncognito)
        }

        override fun onWebsiteNotificationPosted(
            tabId: String,
            webView: WebView,
            title: String,
            body: String,
            targetUrl: String,
            isIncognito: Boolean
        ) {
            this@TabManager.onWebsiteNotificationPosted(tabId, webView, title, body, targetUrl, isIncognito)
        }
    }

    init {
        createTab(isIncognito = false)
    }

    fun updatePreferences(preferences: BrowserPreferences) {
        currentPreferences = preferences
        _tabs.value.forEach { tab ->
            webViews[tab.id]?.let { wv ->
                PrivacyManager.applySecureWebViewSettings(
                    webView = wv,
                    preferences = preferences,
                    isIncognito = tab.isIncognito,
                    isDesktopMode = tab.isDesktopMode
                )
            }
        }
        _activePopupWindow.value?.let { popup ->
            val parentTab = _tabs.value.firstOrNull { it.id == popup.parentTabId }
            PrivacyManager.applySecureWebViewSettings(
                webView = popup.webView,
                preferences = preferences,
                isIncognito = parentTab?.isIncognito == true,
                isDesktopMode = parentTab?.isDesktopMode == true
            )
        }
    }

    fun getActiveTab(): BrowserTab? {
        val id = _activeTabId.value
        return _tabs.value.firstOrNull { it.id == id } ?: _tabs.value.firstOrNull()
    }

    fun getOrCreateWebView(tabId: String): WebView? {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return null
        return webViews.getOrPut(tabId) {
            AuraWebViewFactory.createWebView(
                context = context,
                tabId = tab.id,
                isIncognito = tab.isIncognito,
                isDesktopMode = tab.isDesktopMode,
                preferencesProvider = { currentPreferences },
                isPopupsAllowedForOrigin = { rawUrl ->
                    val origin = OriginNormalizer.normalizeOrigin(rawUrl)
                    origin != null && origin in popupsAllowedOrigins
                },
                callbacks = callbacks
            )
        }
    }

    fun allWebViews(): Collection<WebView> = webViews.values

    fun closeActivePopup() {
        val popup = _activePopupWindow.value ?: return
        _activePopupWindow.value = null
        try {
            popup.webView.stopLoading()
            (popup.webView.parent as? ViewGroup)?.removeView(popup.webView)
            popup.webView.destroy()
        } catch (_: Exception) {
        }
    }

    fun navigateBackInPopup(): Boolean {
        val popup = _activePopupWindow.value ?: return false
        return if (popup.webView.canGoBack()) {
            popup.webView.goBack()
            true
        } else {
            closeActivePopup()
            true
        }
    }

    fun createTab(
        initialUrl: String? = null,
        isIncognito: Boolean = false,
        switchToNewTab: Boolean = true
    ): BrowserTab {
        val safeUrl = initialUrl?.takeIf { it.isNotBlank() }
        val tab = BrowserTab(
            url = safeUrl.orEmpty(),
            title = if (safeUrl != null) SearchUrlResolver.extractHost(safeUrl) else if (isIncognito) "Incognito Tab" else "New Tab",
            isIncognito = isIncognito,
            isDesktopMode = currentPreferences.desktopModeDefault,
            isHomePage = safeUrl == null
        )
        _tabs.update { it + tab }
        if (switchToNewTab || _activeTabId.value == null) {
            _activeTabId.value = tab.id
        }
        if (safeUrl != null) {
            val wv = getOrCreateWebView(tab.id)
            wv?.loadUrl(safeUrl)
        }
        if (!isIncognito) notifyNormalSessionChanged()
        return tab
    }

    fun selectTab(tabId: String) {
        if (_tabs.value.any { it.id == tabId }) {
            val previousId = _activeTabId.value
            if (previousId != null && previousId != tabId) {
                if (_activePopupWindow.value?.parentTabId == previousId) {
                    closeActivePopup()
                }
                onTabSwitchedCallback(previousId)
                webViews[previousId]?.let { prevWv ->
                    val preview = AuraWebViewFactory.capturePreviewBitmap(prevWv)
                    if (preview != null) {
                        updateTab(previousId) { it.copy(previewBitmap = preview) }
                    }
                }
            }
            _activeTabId.value = tabId
        }
    }

    fun loadUrlInTab(tabId: String, url: String) {
        if (_activePopupWindow.value?.parentTabId == tabId) {
            closeActivePopup()
        }
        val oldOrigin = lastOriginsByTab[tabId]
        val newOrigin = OriginNormalizer.normalizeOrigin(url)
        if (oldOrigin != null && oldOrigin != newOrigin) {
            onOriginNavigated(tabId, oldOrigin, newOrigin)
        }
        if (newOrigin != null) {
            lastOriginsByTab[tabId] = newOrigin
        }
        updateTab(tabId) {
            it.copy(
                url = url,
                isHomePage = false,
                errorState = null,
                isLoading = true,
                progress = 12
            )
        }
        val wv = getOrCreateWebView(tabId)
        wv?.loadUrl(url)
    }

    fun setTabHomePage(tabId: String) {
        if (_activePopupWindow.value?.parentTabId == tabId) {
            closeActivePopup()
        }
        val oldOrigin = lastOriginsByTab.remove(tabId)
        if (oldOrigin != null) {
            onOriginNavigated(tabId, oldOrigin, null)
        }
        webViews[tabId]?.stopLoading()
        updateTab(tabId) {
            it.copy(
                isHomePage = true,
                isLoading = false,
                progress = 0,
                errorState = null,
                pendingSslError = null
            )
        }
    }

    fun applySitePermissionsForOrigin(
        origin: String,
        permissions: Map<WebsitePermissionType, PermissionState>,
        reloadMatchingTabs: Boolean = false
    ) {
        val normalized = OriginNormalizer.normalizeOrigin(origin) ?: return
        val popupsState = permissions[WebsitePermissionType.POPUPS] ?: WebsitePermissionType.POPUPS.defaultState
        if (popupsState == PermissionState.ALLOW) {
            popupsAllowedOrigins.add(normalized)
        } else {
            popupsAllowedOrigins.remove(normalized)
        }

        val notifState = permissions[WebsitePermissionType.NOTIFICATIONS] ?: PermissionState.ASK
        val jsPerm = when (notifState) {
            PermissionState.ALLOW -> "granted"
            PermissionState.BLOCK -> "denied"
            PermissionState.ASK -> "default"
        }
        _tabs.value.forEach { tab ->
            if (!tab.isHomePage && OriginNormalizer.isSameOrigin(tab.url, normalized)) {
                webViews[tab.id]?.let { wv ->
                    PrivacyManager.applySiteContentPermissions(wv, permissions)
                    if (wv.settings.javaScriptEnabled) {
                        wv.evaluateJavascript(
                            "if(window.__auraSetNotificationPermission){window.__auraSetNotificationPermission('$jsPerm');}",
                            null
                        )
                    }
                    if (reloadMatchingTabs) {
                        wv.reload()
                    }
                }
            }
        }
    }

    fun goBack(tabId: String): Boolean {
        val wv = webViews[tabId] ?: return false
        if (wv.canGoBack()) {
            wv.goBack()
            updateTab(tabId) {
                it.copy(
                    canGoBack = wv.canGoBack(),
                    canGoForward = wv.canGoForward(),
                    errorState = null
                )
            }
            return true
        }
        return false
    }

    fun goForward(tabId: String): Boolean {
        val wv = webViews[tabId] ?: return false
        if (wv.canGoForward()) {
            wv.goForward()
            updateTab(tabId) {
                it.copy(
                    canGoBack = wv.canGoBack(),
                    canGoForward = wv.canGoForward(),
                    errorState = null
                )
            }
            return true
        }
        return false
    }

    fun reload(tabId: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        updateTab(tabId) { it.copy(errorState = null, isLoading = true, progress = 15) }
        val wv = getOrCreateWebView(tabId)
        if (wv != null && !wv.url.isNullOrBlank()) {
            wv.reload()
        } else if (tab.url.isNotBlank()) {
            wv?.loadUrl(tab.url)
        }
    }

    fun stopLoading(tabId: String) {
        webViews[tabId]?.stopLoading()
        updateTab(tabId) { it.copy(isLoading = false, progress = 0) }
    }

    fun toggleDesktopMode(tabId: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val nextDesktop = !tab.isDesktopMode
        updateTab(tabId) { it.copy(isDesktopMode = nextDesktop) }
        webViews[tabId]?.let { wv ->
            PrivacyManager.applySecureWebViewSettings(
                webView = wv,
                preferences = currentPreferences,
                isIncognito = tab.isIncognito,
                isDesktopMode = nextDesktop
            )
            if (!tab.isHomePage && tab.url.isNotBlank()) {
                wv.reload()
            }
        }
    }

    fun resolveSslError(tabId: String, proceed: Boolean) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val ssl = tab.pendingSslError ?: return
        if (proceed) {
            ssl.handler.proceed()
        } else {
            ssl.handler.cancel()
        }
        updateTab(tabId) { it.copy(pendingSslError = null) }
    }

    fun findInPage(tabId: String, query: String) {
        val wv = webViews[tabId] ?: return
        if (query.isBlank()) {
            wv.clearMatches()
        } else {
            wv.findAllAsync(query)
        }
    }

    fun findNext(tabId: String, forward: Boolean) {
        webViews[tabId]?.findNext(forward)
    }

    fun clearFind(tabId: String) {
        webViews[tabId]?.clearMatches()
    }

    fun captureCurrentTabScreenshot(): Bitmap? {
        val id = _activeTabId.value ?: return null
        val wv = webViews[id] ?: return null
        return AuraWebViewFactory.captureFullViewportBitmap(wv)
    }

    fun closeTab(tabId: String) {
        val list = _tabs.value
        val index = list.indexOfFirst { it.id == tabId }
        if (index == -1) return
        val removed = list[index]

        if (_activePopupWindow.value?.parentTabId == tabId) {
            closeActivePopup()
        }
        onTabClosedCallback(tabId)
        lastOriginsByTab.remove(tabId)

        if (!removed.isIncognito && !removed.isHomePage && removed.url.isNotBlank()) {
            onClosedTabSaved(removed.title, removed.url)
        }

        destroyWebView(tabId, removed.isIncognito)

        val remaining = list.filterNot { it.id == tabId }
        if (removed.isIncognito && remaining.none { it.isIncognito }) {
            PrivacyManager.endIncognitoSession(context)
            onIncognitoSessionEnded()
        }

        if (remaining.isEmpty()) {
            _tabs.value = emptyList()
            createTab(isIncognito = false)
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                val nextIndex = (index - 1).coerceAtLeast(0).coerceAtMost(remaining.lastIndex)
                _activeTabId.value = remaining[nextIndex].id
            }
            if (!removed.isIncognito) notifyNormalSessionChanged()
        }
    }

    fun closeAllTabs(incognitoMode: Boolean) {
        closeActivePopup()
        val toClose = _tabs.value.filter { it.isIncognito == incognitoMode }
        toClose.forEach { tab ->
            onTabClosedCallback(tab.id)
            lastOriginsByTab.remove(tab.id)
            if (!tab.isIncognito && !tab.isHomePage && tab.url.isNotBlank()) {
                onClosedTabSaved(tab.title, tab.url)
            }
            destroyWebView(tab.id, tab.isIncognito)
        }
        if (incognitoMode) {
            PrivacyManager.endIncognitoSession(context)
            onIncognitoSessionEnded()
        }
        val remaining = _tabs.value.filter { it.isIncognito != incognitoMode }
        if (remaining.isEmpty()) {
            _tabs.value = emptyList()
            createTab(isIncognito = false)
        } else {
            _tabs.value = remaining
            if (_activeTabId.value !in remaining.map { it.id }) {
                _activeTabId.value = remaining.first().id
            }
            notifyNormalSessionChanged()
        }
    }

    fun restoreNormalSession(urls: List<String>) {
        val validUrls = urls.filter { it.startsWith("http://") || it.startsWith("https://") }
        if (validUrls.isEmpty()) return
        val currentNormal = _tabs.value.filter { !it.isIncognito }
        val onlyBlankHome = currentNormal.size == 1 && currentNormal.first().isHomePage
        if (onlyBlankHome) {
            val firstId = currentNormal.first().id
            loadUrlInTab(firstId, validUrls.first())
            validUrls.drop(1).forEach { url ->
                createTab(initialUrl = url, isIncognito = false, switchToNewTab = false)
            }
        } else {
            validUrls.forEach { url ->
                createTab(initialUrl = url, isIncognito = false, switchToNewTab = false)
            }
        }
    }

    fun onPause() {
        webViews.values.forEach { it.onPause() }
        _activePopupWindow.value?.webView?.onPause()
        PrivacyManager.flushCookies()
    }

    fun onResume() {
        webViews.values.forEach { it.onResume() }
        _activePopupWindow.value?.webView?.onResume()
    }

    fun destroyAll() {
        closeActivePopup()
        val hasIncognito = _tabs.value.any { it.isIncognito }
        _tabs.value.forEach { onTabClosedCallback(it.id) }
        lastOriginsByTab.clear()
        webViews.forEach { (id, wv) ->
            val isIncognito = _tabs.value.firstOrNull { it.id == id }?.isIncognito == true
            if (isIncognito) {
                PrivacyManager.clearIncognitoWebView(context, wv)
            }
            wv.stopLoading()
            wv.destroy()
        }
        webViews.clear()
        if (hasIncognito) {
            PrivacyManager.endIncognitoSession(context)
            onIncognitoSessionEnded()
        } else {
            PrivacyManager.flushCookies()
        }
    }

    private fun destroyWebView(tabId: String, isIncognito: Boolean) {
        webViews.remove(tabId)?.let { wv ->
            if (isIncognito) {
                PrivacyManager.clearIncognitoWebView(context, wv)
            }
            wv.stopLoading()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.destroy()
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _tabs.update { current ->
            current.map { tab -> if (tab.id == tabId) transform(tab) else tab }
        }
    }

    private fun notifyNormalSessionChanged() {
        val urls = _tabs.value
            .filter { !it.isIncognito && !it.isHomePage && it.url.isNotBlank() }
            .map { it.url }
        onSessionChanged(urls)
    }
}
