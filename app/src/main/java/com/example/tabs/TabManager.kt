package com.example.tabs

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.browser.AuraGeckoSessionFactory
import com.example.browser.GeckoRuntimeProvider
import com.example.browser.GeckoSessionEventCallbacks
import com.example.permissions.OriginNormalizer
import com.example.permissions.PermissionState
import com.example.permissions.WebsitePermissionType
import com.example.search.SearchUrlResolver
import com.example.settings.BrowserPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import java.lang.ref.WeakReference

/**
 * Manages browser tabs, live [GeckoSession] instances, incognito/private sessions,
 * popup login sessions, navigation controls, find-in-page, and viewport screenshots.
 */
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
    private val onFileUploadRequested: (PendingFileUploadRequest) -> Boolean,
    private val onGeckoAndroidPermissionsRequest: (
        permissions: Array<out String>,
        callback: GeckoSession.PermissionDelegate.Callback
    ) -> Unit = { _, cb -> cb.reject() },
    private val onGeckoContentPermissionRequest: (
        tabId: String,
        perm: GeckoSession.PermissionDelegate.ContentPermission,
        isIncognito: Boolean
    ) -> GeckoResult<Int> = { _, _, _ ->
        GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
    },
    private val onGeckoMediaPermissionRequest: (
        tabId: String,
        uri: String,
        video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
        audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
        callback: GeckoSession.PermissionDelegate.MediaCallback,
        isIncognito: Boolean
    ) -> Unit = { _, _, _, _, cb, _ -> cb.reject() },
    private val onOriginNavigated: (tabId: String, oldOrigin: String?, newOrigin: String?) -> Unit = { _, _, _ -> },
    private val onOAuthCallbackRedirect: (tabId: String, callbackUri: Uri) -> Unit = { _, _ -> },
    private val onPromptRequested: (PendingGeckoPrompt) -> Unit = { prompt -> prompt.dismiss() },
    private val onTabSwitchedCallback: (previousTabId: String?) -> Unit = {},
    private val onTabClosedCallback: (tabId: String) -> Unit = {},
    private val onIncognitoSessionEnded: () -> Unit = {}
) {
    private val sessions = LinkedHashMap<String, GeckoSession>()
    private val lastOriginsByTab = HashMap<String, String>()
    private val popupsAllowedOrigins = HashSet<String>()
    private var currentPreferences: BrowserPreferences = BrowserPreferences()
    private var activeGeckoViewRef: WeakReference<GeckoView>? = null
    private var lastFindQuery: String = ""

    private val _tabs = MutableStateFlow<List<BrowserTab>>(emptyList())
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    private val _activePopupWindow = MutableStateFlow<ActivePopupWindow?>(null)
    val activePopupWindow: StateFlow<ActivePopupWindow?> = _activePopupWindow.asStateFlow()

    private val callbacks = object : GeckoSessionEventCallbacks {
        override fun onLocationChanged(tabId: String, url: String) {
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
                    isSecure = SearchUrlResolver.isSecureUrl(url),
                    errorState = null,
                    lastUpdatedAt = System.currentTimeMillis()
                )
            }
        }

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
                    progress = 12,
                    isSecure = SearchUrlResolver.isSecureUrl(url),
                    errorState = null,
                    lastUpdatedAt = System.currentTimeMillis()
                )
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

        override fun onPageStopped(tabId: String, success: Boolean) {
            val targetTab = _tabs.value.firstOrNull { it.id == tabId }
            updateTab(tabId) { tab ->
                tab.copy(
                    isLoading = false,
                    progress = if (success) 100 else 0,
                    lastUpdatedAt = System.currentTimeMillis()
                )
            }
            val latest = _tabs.value.firstOrNull { it.id == tabId } ?: targetTab
            if (success && latest != null && !latest.isIncognito && latest.url.isNotBlank() && !latest.url.startsWith("about:")) {
                val displayTitle = latest.title.takeIf { it.isNotBlank() }
                    ?: SearchUrlResolver.extractHost(latest.url)
                onVisitRecorded(displayTitle, latest.url)
                notifyNormalSessionChanged()
            }
        }

        override fun onSecurityChanged(tabId: String, isSecure: Boolean) {
            updateTab(tabId) { tab -> tab.copy(isSecure = isSecure) }
        }

        override fun onTitleChanged(tabId: String, title: String) {
            updateTab(tabId) { tab -> tab.copy(title = title) }
        }

        override fun onNavigationStateChanged(
            tabId: String,
            canGoBack: Boolean?,
            canGoForward: Boolean?
        ) {
            updateTab(tabId) { tab ->
                tab.copy(
                    canGoBack = canGoBack ?: tab.canGoBack,
                    canGoForward = canGoForward ?: tab.canGoForward
                )
            }
        }

        override fun onLoadError(tabId: String, error: WebErrorState) {
            updateTab(tabId) { tab ->
                tab.copy(
                    isLoading = false,
                    progress = 0,
                    errorState = error
                )
            }
        }

        override fun onSessionCrashed(tabId: String) {
            val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
            closeSession(tabId)
            updateTab(tabId) {
                it.copy(
                    isLoading = false,
                    progress = 0,
                    errorState = WebErrorState(
                        errorCode = -999,
                        description = "This webpage process stopped unexpectedly. Tap Retry to reload safely.",
                        failingUrl = it.url
                    )
                )
            }
        }

        override fun onCloseTabRequested(tabId: String) {
            closeTab(tabId)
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
            isLoading: Boolean?,
            isSecure: Boolean?,
            canGoBack: Boolean?
        ) {
            _activePopupWindow.update { current ->
                if (current == null || current.id != popupId) {
                    current
                } else {
                    current.copy(
                        url = url ?: current.url,
                        title = title?.takeIf { it.isNotBlank() } ?: current.title,
                        progress = progress ?: current.progress,
                        isLoading = isLoading ?: current.isLoading,
                        isSecure = isSecure ?: current.isSecure,
                        canGoBack = canGoBack ?: current.canGoBack
                    )
                }
            }
        }

        override fun onPopupWindowClosed(popupId: String) {
            if (_activePopupWindow.value?.id == popupId) {
                closeActivePopup()
            }
        }

        override fun onPromptRequested(prompt: PendingGeckoPrompt) {
            this@TabManager.onPromptRequested(prompt)
        }

        override fun onFileUploadRequested(request: PendingFileUploadRequest): Boolean {
            return this@TabManager.onFileUploadRequested(request)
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

        override fun onAndroidPermissionsRequest(
            permissions: Array<out String>,
            callback: GeckoSession.PermissionDelegate.Callback
        ) {
            onGeckoAndroidPermissionsRequest(permissions, callback)
        }

        override fun onContentPermissionRequest(
            tabId: String,
            perm: GeckoSession.PermissionDelegate.ContentPermission,
            isIncognito: Boolean
        ): GeckoResult<Int> {
            return onGeckoContentPermissionRequest(tabId, perm, isIncognito)
        }

        override fun onMediaPermissionRequest(
            tabId: String,
            uri: String,
            video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
            audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
            callback: GeckoSession.PermissionDelegate.MediaCallback,
            isIncognito: Boolean
        ) {
            onGeckoMediaPermissionRequest(tabId, uri, video, audio, callback, isIncognito)
        }
    }

    init {
        createTab(isIncognito = false)
    }

    fun registerActiveGeckoView(geckoView: GeckoView?) {
        activeGeckoViewRef = geckoView?.let { WeakReference(it) }
    }

    fun updatePreferences(preferences: BrowserPreferences) {
        currentPreferences = preferences
        GeckoRuntimeProvider.applyPreferences(preferences)
    }

    fun getActiveTab(): BrowserTab? {
        val id = _activeTabId.value
        return _tabs.value.firstOrNull { it.id == id } ?: _tabs.value.firstOrNull()
    }

    fun getOrCreateSession(tabId: String): GeckoSession? {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return null
        val existing = sessions[tabId]
        if (existing != null && existing.isOpen) {
            return existing
        }
        if (existing != null) {
            sessions.remove(tabId)
        }
        val runtime = GeckoRuntimeProvider.getRuntime(context, currentPreferences)
        val created = AuraGeckoSessionFactory.createTabSession(
            context = context,
            runtime = runtime,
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
        sessions[tabId] = created
        return created
    }

    fun closeActivePopup() {
        val popup = _activePopupWindow.value ?: return
        _activePopupWindow.value = null
        try {
            popup.session.stop()
            popup.session.close()
        } catch (_: Exception) {
        }
    }

    fun navigateBackInPopup(): Boolean {
        val popup = _activePopupWindow.value ?: return false
        return if (popup.canGoBack) {
            popup.session.goBack()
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
            isSecure = safeUrl?.let { SearchUrlResolver.isSecureUrl(it) } == true,
            isHomePage = safeUrl == null
        )
        _tabs.update { it + tab }
        if (switchToNewTab || _activeTabId.value == null) {
            val prevId = _activeTabId.value
            if (prevId != null && prevId != tab.id) {
                sessions[prevId]?.setActive(false)
            }
            _activeTabId.value = tab.id
        }
        if (safeUrl != null) {
            val session = getOrCreateSession(tab.id)
            session?.setActive(switchToNewTab || _activeTabId.value == tab.id)
            session?.loadUri(safeUrl)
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
                captureActiveTabPreviewAsync(previousId)
                sessions[previousId]?.setActive(false)
            }
            _activeTabId.value = tabId
            sessions[tabId]?.setActive(true)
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
                isSecure = SearchUrlResolver.isSecureUrl(url),
                errorState = null,
                isLoading = true,
                progress = 12
            )
        }
        val session = getOrCreateSession(tabId)
        session?.setActive(true)
        session?.loadUri(url)
    }

    fun setTabHomePage(tabId: String) {
        if (_activePopupWindow.value?.parentTabId == tabId) {
            closeActivePopup()
        }
        val oldOrigin = lastOriginsByTab.remove(tabId)
        if (oldOrigin != null) {
            onOriginNavigated(tabId, oldOrigin, null)
        }
        sessions[tabId]?.stop()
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

        val jsAllowed = (permissions[WebsitePermissionType.JAVASCRIPT] ?: PermissionState.ALLOW) != PermissionState.BLOCK
        _tabs.value.forEach { tab ->
            if (!tab.isHomePage && OriginNormalizer.isSameOrigin(tab.url, normalized)) {
                sessions[tab.id]?.let { session ->
                    session.settings.allowJavascript = jsAllowed
                    if (reloadMatchingTabs) {
                        session.reload()
                    }
                }
            }
        }
    }

    fun goBack(tabId: String): Boolean {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return false
        val session = sessions[tabId] ?: return false
        if (tab.canGoBack) {
            session.goBack()
            updateTab(tabId) { it.copy(errorState = null) }
            return true
        }
        return false
    }

    fun goForward(tabId: String): Boolean {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return false
        val session = sessions[tabId] ?: return false
        if (tab.canGoForward) {
            session.goForward()
            updateTab(tabId) { it.copy(errorState = null) }
            return true
        }
        return false
    }

    fun reload(tabId: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        updateTab(tabId) { it.copy(errorState = null, isLoading = true, progress = 15) }
        val existing = sessions[tabId]
        if (existing != null && existing.isOpen && tab.url.isNotBlank()) {
            existing.reload()
        } else if (tab.url.isNotBlank()) {
            val fresh = getOrCreateSession(tabId)
            fresh?.setActive(true)
            fresh?.loadUri(tab.url)
        }
    }

    fun stopLoading(tabId: String) {
        sessions[tabId]?.stop()
        updateTab(tabId) { it.copy(isLoading = false, progress = 0) }
    }

    fun toggleDesktopMode(tabId: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val nextDesktop = !tab.isDesktopMode
        updateTab(tabId) { it.copy(isDesktopMode = nextDesktop) }
        sessions[tabId]?.let { session ->
            AuraGeckoSessionFactory.applyDesktopMode(session, nextDesktop)
            if (!tab.isHomePage && tab.url.isNotBlank()) {
                session.reload()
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
        lastFindQuery = query
        val session = sessions[tabId] ?: return
        if (query.isBlank()) {
            session.finder.clear()
        } else {
            session.finder.find(query, 0)
        }
    }

    fun findNext(tabId: String, forward: Boolean) {
        val session = sessions[tabId] ?: return
        if (lastFindQuery.isBlank()) return
        val flags = if (forward) 0 else GeckoSession.FINDER_FIND_BACKWARDS
        session.finder.find(lastFindQuery, flags)
    }

    fun clearFind(tabId: String) {
        lastFindQuery = ""
        sessions[tabId]?.finder?.clear()
    }

    fun captureCurrentTabScreenshot(onCaptured: (Bitmap?) -> Unit) {
        val view = activeGeckoViewRef?.get()
        if (view == null || view.session == null) {
            onCaptured(null)
            return
        }
        try {
            view.capturePixels().accept(
                { bitmap -> onCaptured(bitmap) },
                { _ -> onCaptured(null) }
            )
        } catch (_: Exception) {
            onCaptured(null)
        }
    }

    private fun captureActiveTabPreviewAsync(tabId: String) {
        val view = activeGeckoViewRef?.get() ?: return
        val session = sessions[tabId] ?: return
        if (view.session !== session) return
        try {
            view.capturePixels().accept(
                { bitmap ->
                    if (bitmap != null) {
                        val scaled = Bitmap.createScaledBitmap(
                            bitmap,
                            (bitmap.width / 3).coerceAtLeast(160),
                            (bitmap.height / 3).coerceAtLeast(240),
                            true
                        )
                        updateTab(tabId) { it.copy(previewBitmap = scaled) }
                    }
                },
                { _ -> }
            )
        } catch (_: Exception) {
        }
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

        closeSession(tabId)

        val remaining = list.filterNot { it.id == tabId }
        if (removed.isIncognito && remaining.none { it.isIncognito }) {
            onIncognitoSessionEnded()
        }

        if (remaining.isEmpty()) {
            _tabs.value = emptyList()
            createTab(isIncognito = false)
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                val nextIndex = (index - 1).coerceAtLeast(0).coerceAtMost(remaining.lastIndex)
                val nextId = remaining[nextIndex].id
                _activeTabId.value = nextId
                sessions[nextId]?.setActive(true)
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
            closeSession(tab.id)
        }
        if (incognitoMode) {
            onIncognitoSessionEnded()
        }
        val remaining = _tabs.value.filter { it.isIncognito != incognitoMode }
        if (remaining.isEmpty()) {
            _tabs.value = emptyList()
            createTab(isIncognito = false)
        } else {
            _tabs.value = remaining
            if (_activeTabId.value !in remaining.map { it.id }) {
                val nextId = remaining.first().id
                _activeTabId.value = nextId
                sessions[nextId]?.setActive(true)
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
        sessions.values.forEach { runCatching { it.setActive(false) } }
        _activePopupWindow.value?.session?.let { runCatching { it.setActive(false) } }
    }

    fun onResume() {
        val activeId = _activeTabId.value
        if (activeId != null) {
            sessions[activeId]?.let { runCatching { it.setActive(true) } }
        }
        _activePopupWindow.value?.session?.let { runCatching { it.setActive(true) } }
    }

    fun destroyAll() {
        closeActivePopup()
        val hasIncognito = _tabs.value.any { it.isIncognito }
        _tabs.value.forEach { onTabClosedCallback(it.id) }
        lastOriginsByTab.clear()
        sessions.values.forEach { session ->
            try {
                session.stop()
                session.close()
            } catch (_: Exception) {
            }
        }
        sessions.clear()
        activeGeckoViewRef = null
        if (hasIncognito) {
            onIncognitoSessionEnded()
        }
    }

    private fun closeSession(tabId: String) {
        sessions.remove(tabId)?.let { session ->
            try {
                if (activeGeckoViewRef?.get()?.session === session) {
                    activeGeckoViewRef?.get()?.releaseSession()
                }
                session.stop()
                session.close()
            } catch (_: Exception) {
            }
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
