package com.example.tabs

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import com.example.browser.AuraWebViewFactory
import com.example.browser.WebViewEventCallbacks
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
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String,
        isIncognito: Boolean
    ) -> Unit,
    private val onFileChooserRequested: (
        ValueCallback<Array<Uri>>,
        WebChromeClient.FileChooserParams?
    ) -> Boolean
) {
    private val webViews = LinkedHashMap<String, WebView>()
    private var currentPreferences: BrowserPreferences = BrowserPreferences()

    private val _tabs = MutableStateFlow<List<BrowserTab>>(emptyList())
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    private val callbacks = object : WebViewEventCallbacks {
        override fun onPageStarted(tabId: String, url: String) {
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

        override fun onSslError(tabId: String, sslError: PendingSslError) {
            updateTab(tabId) { tab ->
                tab.copy(
                    isLoading = false,
                    pendingSslError = sslError
                )
            }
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
                preferences = currentPreferences,
                callbacks = callbacks
            )
        }
    }

    fun allWebViews(): Collection<WebView> = webViews.values

    fun createTab(
        initialUrl: String? = null,
        isIncognito: Boolean = false,
        switchToNewTab: Boolean = true
    ): BrowserTab {
        val hasUrl = !initialUrl.isNullOrBlank()
        val tab = BrowserTab(
            url = initialUrl.orEmpty(),
            title = if (hasUrl) SearchUrlResolver.extractHost(initialUrl!!) else if (isIncognito) "Incognito Tab" else "New Tab",
            isIncognito = isIncognito,
            isDesktopMode = currentPreferences.desktopModeDefault,
            isHomePage = !hasUrl
        )
        _tabs.update { it + tab }
        if (switchToNewTab || _activeTabId.value == null) {
            _activeTabId.value = tab.id
        }
        if (hasUrl) {
            val wv = getOrCreateWebView(tab.id)
            wv?.loadUrl(initialUrl!!)
        }
        if (!isIncognito) notifyNormalSessionChanged()
        return tab
    }

    fun selectTab(tabId: String) {
        if (_tabs.value.any { it.id == tabId }) {
            _activeTabId.value?.let { previousId ->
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
        if (!wv?.url.isNullOrBlank()) {
            wv?.reload()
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

        if (!removed.isIncognito && !removed.isHomePage && removed.url.isNotBlank()) {
            onClosedTabSaved(removed.title, removed.url)
        }

        destroyWebView(tabId, removed.isIncognito)

        val remaining = list.filterNot { it.id == tabId }
        if (removed.isIncognito && remaining.none { it.isIncognito }) {
            PrivacyManager.endIncognitoSession(context)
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
        val toClose = _tabs.value.filter { it.isIncognito == incognitoMode }
        toClose.forEach { tab ->
            if (!tab.isIncognito && !tab.isHomePage && tab.url.isNotBlank()) {
                onClosedTabSaved(tab.title, tab.url)
            }
            destroyWebView(tab.id, tab.isIncognito)
        }
        if (incognitoMode) {
            PrivacyManager.endIncognitoSession(context)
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
    }

    fun onResume() {
        webViews.values.forEach { it.onResume() }
    }

    fun destroyAll() {
        val hasIncognito = _tabs.value.any { it.isIncognito }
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
        }
    }

    private fun destroyWebView(tabId: String, isIncognito: Boolean) {
        webViews.remove(tabId)?.let { wv ->
            if (isIncognito) {
                PrivacyManager.clearIncognitoWebView(context, wv)
            }
            wv.stopLoading()
            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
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
