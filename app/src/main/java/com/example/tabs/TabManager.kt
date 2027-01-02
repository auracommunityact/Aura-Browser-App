package com.example.tabs

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.adblock.BlockDecision
import com.example.browser.AuraGeckoSessionFactory
import com.example.browser.GeckoRuntimeProvider
import com.example.browser.GeckoSessionEventCallbacks
import com.example.browser.WebAuthDiagnostics
import com.example.downloads.IncomingDownloadRequest
import com.example.permissions.OriginNormalizer
import com.example.permissions.PermissionState
import com.example.permissions.SitePermissionCategory
import com.example.permissions.SiteRule
import com.example.permissions.WebsitePermissionType
import com.example.search.SearchUrlResolver
import com.example.security.SafeBrowsingVerdict
import com.example.security.SiteSecurityEvaluator
import com.example.security.SiteSecurityState
import com.example.settings.BrowserPreferences
import com.example.settings.PcModeStore
import com.example.shortcuts.WebAppManifestInspector
import com.example.ui.pcmode.DesktopSpoofInjector
import com.example.ui.pcmode.SmartTabMemoryPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import org.json.JSONObject
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.PanZoomController
import org.mozilla.geckoview.ScreenLength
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
        request: IncomingDownloadRequest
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
    private val onIncognitoSessionEnded: () -> Unit = {},
    private val onFaviconDiscovered: (pageUrl: String, iconUrl: String) -> Unit = { _, _ -> },
    private val evaluateNavigationRequest: (requestUrl: String, currentPageUrl: String?) -> BlockDecision = { _, _ -> BlockDecision.Allow },
    private val evaluateSafeBrowsing: (requestUrl: String) -> SafeBrowsingVerdict = { SafeBrowsingVerdict.Safe },
    private val onContentBlocked: (uri: String, isAntiTrackingAdOrTracker: Boolean, isSafeBrowsingThreat: Boolean) -> Unit = { _, _, _ -> },
    private val onLoadErrorObserved: (tabId: String, error: WebErrorState) -> Unit = { _, _ -> },
    private val onGeckoRuntimeReady: () -> Unit = {},
    private val onSessionSnapshotChanged: (snapshot: NormalSessionSnapshot, immediate: Boolean) -> Unit = { _, _ -> },
    private val onTabSessionStateCaptured: (tabId: String, serializedState: String, isIncognito: Boolean) -> Unit = { _, _, _ -> },
    private val readSavedTabSessionState: (tabId: String, storedPath: String?) -> String? = { _, _ -> null },
    private val onTabStateDeleted: (tabId: String) -> Unit = {},
    private val onTabPreviewCaptured: (
        tabId: String,
        bitmap: Bitmap,
        isIncognito: Boolean,
        isSensitive: Boolean,
        onSaved: (Long) -> Unit
    ) -> Unit = { _, _, _, _, _ -> },
    private val readTabPreviewTimestamp: (tabId: String) -> Long = { 0L },
    private val isWindowFlagSecureProvider: () -> Boolean = { false }
) {
    private val sessions = LinkedHashMap<String, GeckoSession>()
    private val activeMediaSessions = HashMap<String, org.mozilla.geckoview.MediaSession>()
    private val pendingAutoOpenSessionIds = HashSet<String>()
    private val pendingRestoreTabIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val pendingScrollRestoreByTab = java.util.Collections.synchronizedMap(HashMap<String, Int>())
    private val lastPreviewCaptureKeyByTab = HashMap<String, String>()
    private val lastPreviewCaptureTimeByTab = HashMap<String, Long>()
    private var pendingPreviewCaptureRunnable: Runnable? = null
    private var pendingPreviewCaptureTabId: String? = null
    private val sessionViewOwners = HashMap<String, WeakReference<GeckoView>>()
    private val lastOriginsByTab = HashMap<String, String>()
    private val popupsAllowedOrigins = HashSet<String>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val manifestInspector = WebAppManifestInspector()
    @Volatile
    private var isPersistenceEnabled: Boolean = false
    @Volatile
    private var hasUserModifiedTabsBeforeRestore: Boolean = false
    @Volatile
    private var lastPersistedScrollY: Int = 0
    // Seed synchronously from PcModeStore so even the very first tab inherits isPcModeEnabled immediately
    private var currentPreferences: BrowserPreferences = BrowserPreferences(
        pcModeEnabled = PcModeStore.isPcModeEnabled(context)
    )
    private var activeGeckoViewRef: WeakReference<GeckoView>? = null
    private var protectedSplitTabId: String? = null
    private var lastFindQuery: String = ""

    private val _tabs = MutableStateFlow<List<BrowserTab>>(emptyList())
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    private val _activePopupWindow = MutableStateFlow<ActivePopupWindow?>(null)
    val activePopupWindow: StateFlow<ActivePopupWindow?> = _activePopupWindow.asStateFlow()

    private val _activeWebContextMenu = MutableStateFlow<WebContextMenuRequest?>(null)
    val activeWebContextMenu: StateFlow<WebContextMenuRequest?> = _activeWebContextMenu.asStateFlow()

    private val _activeTabScrollY = MutableStateFlow(0)
    val activeTabScrollY: StateFlow<Int> = _activeTabScrollY.asStateFlow()

    private val _findMatchState = MutableStateFlow(0 to 0)
    val findMatchState: StateFlow<Pair<Int, Int>> = _findMatchState.asStateFlow()

    private val callbacks = object : GeckoSessionEventCallbacks {
        override fun onLocationChanged(tabId: String, url: String) {
            val newOrigin = OriginNormalizer.normalizeOrigin(url)
            val oldOrigin = lastOriginsByTab[tabId]
            if (newOrigin != null) {
                lastOriginsByTab[tabId] = newOrigin
            }
            val originChanged = oldOrigin != null && oldOrigin != newOrigin
            if (originChanged) {
                onOriginNavigated(tabId, oldOrigin, newOrigin)
            }
            val validUrl = TabSessionStateSanitizer.sanitizeNavigableUrl(url)
            var isNormal = false
            updateTab(tabId) { tab ->
                isNormal = !tab.isIncognito
                val nextSecurity = if (originChanged || !tab.securityState.isGeckoVerified) {
                    SiteSecurityEvaluator.initialStateForNavigation(url)
                } else {
                    tab.securityState
                }
                tab.copy(
                    url = url,
                    lastValidUrl = validUrl ?: tab.lastValidUrl,
                    isHomePage = false,
                    isSecure = nextSecurity.isVerifiedHttps,
                    securityState = nextSecurity,
                    errorState = null,
                    webAppManifest = if (originChanged) null else tab.webAppManifest,
                    lastUpdatedAt = System.currentTimeMillis()
                )
            }
            if (isNormal) {
                emitNormalSnapshot(immediate = false)
            }
        }

        override fun onPageStarted(tabId: String, url: String) {
            pendingAutoOpenSessionIds.remove(tabId)
            val newOrigin = OriginNormalizer.normalizeOrigin(url)
            val oldOrigin = lastOriginsByTab[tabId]
            if (newOrigin != null) {
                lastOriginsByTab[tabId] = newOrigin
            }
            val originChanged = oldOrigin != null && oldOrigin != newOrigin
            if (originChanged) {
                onOriginNavigated(tabId, oldOrigin, newOrigin)
            }
            val initialSecurity = SiteSecurityEvaluator.initialStateForNavigation(url)
            val tabSnapshot = _tabs.value.firstOrNull { it.id == tabId }
            val siteRule = tabSnapshot?.let { siteRuleLookup?.invoke(url, it.isIncognito) }
            val resolvedDesktop = siteRule?.desktopMode
                ?: (tabSnapshot?.isDesktopMode == true || currentPreferences.pcModeEnabled || currentPreferences.desktopModeDefault)
            updateTab(tabId) { tab ->
                tab.copy(
                    url = url,
                    isHomePage = false,
                    isSuspended = false,
                    isDesktopMode = resolvedDesktop,
                    isLoading = true,
                    progress = 0,
                    isSecure = false,
                    securityState = initialSecurity,
                    errorState = null,
                    webAppManifest = if (originChanged) null else tab.webAppManifest,
                    lastUpdatedAt = System.currentTimeMillis()
                )
            }
            if (tabSnapshot != null) {
                if (!tabSnapshot.isIncognito) {
                    emitNormalSnapshot(immediate = false)
                }
                applyPerSiteRuleToSession(
                    tabId = tabId,
                    url = url,
                    isIncognito = tabSnapshot.isIncognito,
                    rule = siteRule,
                    isActiveTab = _activeTabId.value == tabId
                )
            }
        }

        override fun onProgressChanged(tabId: String, progress: Int) {
            val clamped = progress.coerceIn(0, 100)
            updateTab(tabId) { tab ->
                tab.copy(
                    progress = clamped,
                    isLoading = clamped in 1..99
                )
            }
        }

        override fun onPageStopped(tabId: String, success: Boolean) {
            pendingRestoreTabIds.remove(tabId)
            val targetTab = _tabs.value.firstOrNull { it.id == tabId }
            updateTab(tabId) { tab ->
                val validOnSuccess = if (success) {
                    TabSessionStateSanitizer.sanitizeNavigableUrl(tab.url)
                } else {
                    null
                }
                tab.copy(
                    isLoading = false,
                    progress = if (success) 100 else 0,
                    lastValidUrl = validOnSuccess ?: tab.lastValidUrl,
                    lastUpdatedAt = System.currentTimeMillis()
                )
            }
            val latest = _tabs.value.firstOrNull { it.id == tabId } ?: targetTab
            val pendingScrollY = pendingScrollRestoreByTab.remove(tabId)
            if (success && pendingScrollY != null && pendingScrollY > 0) {
                val liveSession = sessions[tabId]
                if (liveSession != null) {
                    runCatching {
                        liveSession.panZoomController.scrollTo(
                            ScreenLength.fromPixels(0.0),
                            ScreenLength.fromPixels(pendingScrollY.toDouble()),
                            PanZoomController.SCROLL_BEHAVIOR_AUTO
                        )
                    }.onFailure { err ->
                        Log.w(TAG, "Scroll restore failed for tab $tabId: ${err.javaClass.simpleName}")
                    }
                }
            }
            if (success && latest != null && !latest.isIncognito && latest.url.isNotBlank() && !latest.url.startsWith("about:")) {
                val displayTitle = latest.title.takeIf { it.isNotBlank() }
                    ?: SearchUrlResolver.extractHost(latest.url)
                onVisitRecorded(displayTitle, latest.url)
                notifyNormalSessionChanged(immediate = true)
                if (tabId == _activeTabId.value) {
                    schedulePreviewCaptureAfterLoad(tabId)
                }
            }
        }

        override fun onSecurityChanged(tabId: String, isSecure: Boolean) {
            updateTab(tabId) { tab -> tab.copy(isSecure = isSecure) }
        }

        override fun onSecurityStateChanged(tabId: String, securityState: SiteSecurityState) {
            updateTab(tabId) { tab ->
                tab.copy(
                    isSecure = securityState.isVerifiedHttps,
                    securityState = securityState
                )
            }
        }

        override fun onTitleChanged(tabId: String, title: String) {
            var isNormal = false
            var changed = false
            updateTab(tabId) { tab ->
                isNormal = !tab.isIncognito
                if (tab.title != title) {
                    changed = true
                    tab.copy(title = title, lastUpdatedAt = System.currentTimeMillis())
                } else {
                    tab
                }
            }
            if (isNormal && changed) {
                emitNormalSnapshot(immediate = false)
            }
        }

        override fun onFaviconDiscovered(tabId: String, pageUrl: String, iconUrl: String) {
            val tab = _tabs.value.firstOrNull { it.id == tabId }
            if (tab != null && !tab.isIncognito) {
                val cleanIcon = TabSessionStateSanitizer.sanitizeFaviconUrl(iconUrl)
                if (cleanIcon != null && tab.faviconUrl != cleanIcon) {
                    updateTab(tabId) { it.copy(faviconUrl = cleanIcon) }
                    emitNormalSnapshot(immediate = false)
                }
                onFaviconDiscovered(pageUrl, iconUrl)
            }
        }

        override fun onWebAppManifestDiscovered(tabId: String, pageUrl: String, manifest: JSONObject) {
            val parsed = manifestInspector.parseManifestJson(manifest, pageUrl) ?: return
            updateTab(tabId) { tab ->
                tab.copy(webAppManifest = parsed)
            }
        }

        override fun onNavigationStateChanged(
            tabId: String,
            canGoBack: Boolean?,
            canGoForward: Boolean?
        ) {
            var isNormal = false
            var changed = false
            updateTab(tabId) { tab ->
                isNormal = !tab.isIncognito
                val nextBack = canGoBack ?: tab.canGoBack
                val nextForward = canGoForward ?: tab.canGoForward
                if (nextBack != tab.canGoBack || nextForward != tab.canGoForward) {
                    changed = true
                    tab.copy(canGoBack = nextBack, canGoForward = nextForward)
                } else {
                    tab
                }
            }
            if (isNormal && changed) {
                emitNormalSnapshot(immediate = false)
            }
        }

        override fun onLoadError(tabId: String, error: WebErrorState) {
            updateTab(tabId) { tab ->
                // Preserve lastValidUrl so recovery can restore the last known working page
                tab.copy(
                    isLoading = false,
                    progress = 0,
                    errorState = error
                )
            }
            onLoadErrorObserved(tabId, error)
        }

        override fun onSessionCrashed(tabId: String) {
            val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
            closeSession(tabId)
            // Keep saved SessionState & lastValidUrl intact so reload/restore recovers cleanly
            if (!tab.isIncognito && !tab.isHomePage && (tab.url.isNotBlank() || tab.lastValidUrl.isNotBlank())) {
                pendingRestoreTabIds.add(tabId)
            }
            val safeRecoveryUrl = tab.lastValidUrl.ifBlank { tab.url }
            updateTab(tabId) {
                it.copy(
                    isLoading = false,
                    progress = 0,
                    isSuspended = false,
                    errorState = WebErrorState(
                        errorCode = -999,
                        description = "This webpage process stopped unexpectedly. Tap Retry to restore safely.",
                        failingUrl = safeRecoveryUrl
                    )
                )
            }
            if (!tab.isIncognito) {
                emitNormalSnapshot(immediate = true)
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

        override fun onOpenChildSessionInNewTab(
            tabId: String,
            session: GeckoSession,
            initialUri: String,
            isIncognito: Boolean,
            isDesktopMode: Boolean,
            ghostContextId: String?
        ) {
            runOnMainThread {
                val now = System.currentTimeMillis()
                val safeUrl = initialUri.trim()
                val newTab = BrowserTab(
                    id = tabId,
                    url = safeUrl,
                    title = SearchUrlResolver.extractHost(safeUrl).ifBlank { "New Desktop Tab" },
                    isIncognito = isIncognito,
                    isDesktopMode = isDesktopMode || currentPreferences.pcModeEnabled,
                    isLoading = true,
                    progress = 0,
                    isSecure = false,
                    securityState = SiteSecurityEvaluator.initialStateForNavigation(safeUrl),
                    isHomePage = false,
                    isSuspended = false,
                    ghostContextId = if (isIncognito) (ghostContextId ?: generatePrivateContextId()) else null,
                    lastUpdatedAt = now,
                    lastAccessedAt = now
                )
                sessions[tabId] = session
                pendingAutoOpenSessionIds.add(tabId)
                val previousId = _activeTabId.value
                if (previousId != null && previousId != tabId) {
                    throttleBackgroundSession(sessions[previousId])
                }
                promoteActiveSession(session)
                _tabs.update { it + newTab }
                _activeTabId.value = tabId
                enforceSmartTabMemoryLimit()
                if (!isIncognito) notifyNormalSessionChanged()
            }
        }

        override fun onContextMenuRequested(request: WebContextMenuRequest) {
            _activeWebContextMenu.value = request
        }

        override fun onPromptRequested(prompt: PendingGeckoPrompt) {
            this@TabManager.onPromptRequested(prompt)
        }

        override fun onFileUploadRequested(request: PendingFileUploadRequest): Boolean {
            return this@TabManager.onFileUploadRequested(request)
        }

        override fun onDownloadRequested(
            tabId: String,
            request: IncomingDownloadRequest
        ) {
            this@TabManager.onDownloadRequested(tabId, request)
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

        override fun onScrollChanged(tabId: String, scrollX: Int, scrollY: Int) {
            val clampedY = scrollY.coerceAtLeast(0)
            if (tabId == _activeTabId.value) {
                _activeTabScrollY.value = clampedY
            }
            var isNormal = false
            updateTab(tabId) { tab ->
                isNormal = !tab.isIncognito
                if (tab.scrollY != clampedY) tab.copy(scrollY = clampedY) else tab
            }
            if (isNormal && tabId == _activeTabId.value && kotlin.math.abs(clampedY - lastPersistedScrollY) >= 64) {
                lastPersistedScrollY = clampedY
                emitNormalSnapshot(immediate = false)
            }
        }

        override fun onSessionStateChanged(tabId: String, serializedState: String) {
            val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
            if (tab.isIncognito || tab.isHomePage) return
            onTabSessionStateCaptured(tabId, serializedState, false)
        }
    }

    init {
        createTabInternal(isIncognito = false, markUserModified = false)
    }

    private fun runOnMainThread(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }

    private val deferredModeReloadTabIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun registerActiveGeckoView(geckoView: GeckoView?) {
        activeGeckoViewRef = geckoView?.let { WeakReference(it) }
    }

    fun attachSessionToView(tabId: String, geckoView: GeckoView): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnMainThread { attachSessionToView(tabId, geckoView) }
            return true
        }
        val previousActiveView = activeGeckoViewRef?.get()
        registerActiveGeckoView(geckoView)
        val session = getOrCreateSession(tabId) ?: return false
        return try {
            val previousOwner = sessionViewOwners[tabId]?.get()
            if (previousOwner != null && previousOwner !== geckoView && previousOwner.session === session) {
                runCatching { previousOwner.releaseSession() }.onFailure { err ->
                    com.example.ui.pcmode.PcModeCrashLogger.logWarning(
                        phase = "geckoview_release_prev_owner",
                        message = "Error releasing previous GeckoView owner during handoff",
                        throwable = err
                    )
                }
            }
            if (previousActiveView != null &&
                previousActiveView !== geckoView &&
                previousActiveView !== previousOwner &&
                previousActiveView.session === session
            ) {
                runCatching { previousActiveView.releaseSession() }.onFailure { err ->
                    com.example.ui.pcmode.PcModeCrashLogger.logWarning(
                        phase = "geckoview_release_prev_active",
                        message = "Error releasing previous active GeckoView during handoff",
                        throwable = err
                    )
                }
            }
            if (geckoView.session !== session) {
                if (geckoView.session != null) {
                    runCatching { geckoView.releaseSession() }.onFailure { err ->
                        com.example.ui.pcmode.PcModeCrashLogger.logWarning(
                            phase = "geckoview_release_target",
                            message = "Error releasing stale session on target GeckoView",
                            throwable = err
                        )
                    }
                }
                geckoView.setSession(session)
            }
            sessionViewOwners[tabId] = WeakReference(geckoView)
            // Bind Mozilla GeckoView's native Android SelectionActionDelegate so long-press text
            // selection handles and native Copy / Cut / Paste / Select All menus work seamlessly
            // in both Direct Touch Mode and Precision Touchpad Mode without custom clipboard buttons.
            val hostActivity = com.example.ui.pcmode.PcModeActivationManager.findValidHostActivity(geckoView.context)
            if (hostActivity != null) {
                runCatching {
                    val selectionDelegate = org.mozilla.geckoview.BasicSelectionActionDelegate(hostActivity, true)
                    session.selectionActionDelegate = selectionDelegate
                }.onFailure { err ->
                    com.example.ui.pcmode.PcModeCrashLogger.logWarning(
                        phase = "geckoview_selection_delegate",
                        message = "Unable to bind BasicSelectionActionDelegate to GeckoSession",
                        throwable = err
                    )
                }
            }
            promoteActiveSession(session)

            // If a seamless Mobile <-> PC Mode switch deferred a desktop/mobile UA refresh until
            // the new GeckoView surface was cleanly bound, execute it safely on the next UI frame.
            if (deferredModeReloadTabIds.remove(tabId)) {
                val pcEnabled = currentPreferences.pcModeEnabled
                mainHandler.post {
                    val liveSession = sessions[tabId]
                    val currentOwner = sessionViewOwners[tabId]?.get()
                    val tab = _tabs.value.firstOrNull { it.id == tabId }
                    if (liveSession != null &&
                        liveSession.isOpen &&
                        currentOwner === geckoView &&
                        tab != null &&
                        !tab.isHomePage &&
                        tab.url.isNotBlank()
                    ) {
                        val rewritten = if (pcEnabled) {
                            DesktopSpoofInjector.rewriteMobileSubdomainToDesktop(tab.url)
                        } else null
                        runCatching {
                            if (rewritten != null && rewritten != tab.url) {
                                liveSession.loadUri(rewritten)
                            } else {
                                liveSession.reload()
                            }
                        }.onFailure { reloadErr ->
                            com.example.ui.pcmode.PcModeCrashLogger.logWarning(
                                phase = "geckoview_deferred_reload",
                                message = "Deferred post-handoff reload failed",
                                throwable = reloadErr
                            )
                        }
                    }
                }
            }
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to attach GeckoSession to GeckoView for tab $tabId", t)
            com.example.ui.pcmode.PcModeCrashLogger.logError(
                phase = "geckoview_attach_session",
                message = "Failed to attach GeckoSession to GeckoView surface",
                throwable = t
            )
            WebAuthDiagnostics.logAuthError("GeckoView", "Session attach failed: ${t.javaClass.simpleName}")
            updateTab(tabId) {
                it.copy(
                    isLoading = false,
                    progress = 0,
                    errorState = WebErrorState(
                        errorCode = -1002,
                        description = "Browser rendering surface could not be attached. Tap Reload Page to retry.",
                        failingUrl = it.url
                    )
                )
            }
            false
        }
    }

    fun detachGeckoView(geckoView: GeckoView) {
        runOnMainThread {
            try {
                // Only release if this exact GeckoView still holds a session; if a newer
                // PcModeGeckoView/GeckoView already took ownership, releasing is a safe no-op.
                val heldSession = geckoView.session
                if (heldSession != null) {
                    val isStillCurrentOwner = sessionViewOwners.values.any { it.get() === geckoView }
                    if (isStillCurrentOwner || activeGeckoViewRef?.get() === geckoView) {
                        geckoView.releaseSession()
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Error releasing GeckoView session: ${t.message}", t)
                com.example.ui.pcmode.PcModeCrashLogger.logWarning(
                    phase = "geckoview_detach",
                    message = "Error releasing GeckoView session during view disposal",
                    throwable = t
                )
            }
            val keysToRemove = sessionViewOwners.entries
                .filter { it.value.get() === geckoView || it.value.get() == null }
                .map { it.key }
            keysToRemove.forEach { sessionViewOwners.remove(it) }
            if (activeGeckoViewRef?.get() === geckoView) {
                activeGeckoViewRef = null
            }
        }
    }

    fun dismissWebContextMenu() {
        _activeWebContextMenu.value = null
    }

    @Volatile
    private var siteRuleLookup: ((rawUrl: String, isIncognito: Boolean) -> SiteRule?)? = null

    fun setSiteRuleLookup(lookup: (rawUrl: String, isIncognito: Boolean) -> SiteRule?) {
        siteRuleLookup = lookup
    }

    fun setProtectedSplitTabId(tabId: String?) {
        protectedSplitTabId = tabId
        if (tabId != null) {
            runOnMainThread {
                val tab = _tabs.value.firstOrNull { it.id == tabId }
                if (tab != null && tab.isSuspended && tab.url.isNotBlank() && !tab.isHomePage) {
                    wakeSuspendedTab(tabId)
                }
            }
        }
    }

    fun updatePreferences(preferences: BrowserPreferences) {
        val wasPcMode = currentPreferences.pcModeEnabled
        currentPreferences = preferences
        runOnMainThread {
            GeckoRuntimeProvider.applyPreferences(preferences)
            if (preferences.pcModeEnabled != wasPcMode) {
                applyPcModeGlobally(preferences.pcModeEnabled, reloadActiveWebTab = false)
            }
        }
    }

    fun applyPcModeGlobally(
        enabled: Boolean,
        reloadActiveWebTab: Boolean = true,
        deferReloadUntilNextAttach: Boolean = false
    ) {
        val effectiveEnabled = enabled && com.example.FeatureFlags.isPcModeEnabled
        currentPreferences = currentPreferences.copy(pcModeEnabled = effectiveEnabled)
        runOnMainThread {
            GeckoRuntimeProvider.applyPreferences(currentPreferences)
            val targetDesktop = effectiveEnabled || currentPreferences.desktopModeDefault
            _tabs.update { list -> list.map { it.copy(isDesktopMode = targetDesktop) } }
            sessions.values.toList().forEach { session ->
                runCatching {
                    AuraGeckoSessionFactory.applyDesktopMode(session, targetDesktop)
                }.onFailure { err ->
                    com.example.ui.pcmode.PcModeCrashLogger.logWarning(
                        phase = "apply_desktop_mode_session",
                        message = "Failed updating desktop mode on an existing GeckoSession",
                        throwable = err
                    )
                }
            }
            val active = getActiveTab()
            if (active != null && !active.isHomePage && active.url.isNotBlank()) {
                if (deferReloadUntilNextAttach) {
                    // Wait until the destination GeckoView / PcModeGeckoView finishes attaching
                    // so we NEVER call GeckoSession.reload() while tearing down the old surface.
                    deferredModeReloadTabIds.add(active.id)
                } else if (reloadActiveWebTab) {
                    deferredModeReloadTabIds.remove(active.id)
                    val activeSession = sessions[active.id]
                    if (activeSession != null && activeSession.isOpen) {
                        val rewritten = if (enabled) {
                            DesktopSpoofInjector.rewriteMobileSubdomainToDesktop(active.url)
                        } else null
                        runCatching {
                            if (rewritten != null && rewritten != active.url) {
                                activeSession.loadUri(rewritten)
                            } else {
                                // Reload preserves full session back/forward browsing history!
                                activeSession.reload()
                            }
                        }.onFailure { err ->
                            com.example.ui.pcmode.PcModeCrashLogger.logWarning(
                                phase = "apply_pc_mode_reload",
                                message = "Failed reloading active GeckoSession on PC Mode toggle",
                                throwable = err
                            )
                        }
                    }
                }
            }
        }
    }

    fun enforceDesktopModeForAllTabs() {
        applyPcModeGlobally(enabled = true, reloadActiveWebTab = false)
    }

    fun getActiveTab(): BrowserTab? {
        val id = _activeTabId.value
        return _tabs.value.firstOrNull { it.id == id } ?: _tabs.value.firstOrNull()
    }

    fun getOrCreateSession(tabId: String): GeckoSession? {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return null
        val existing = sessions[tabId]
        if (existing != null && (existing.isOpen || tabId in pendingAutoOpenSessionIds)) {
            if (existing.isOpen) {
                pendingAutoOpenSessionIds.remove(tabId)
            }
            if (currentPreferences.pcModeEnabled) {
                AuraGeckoSessionFactory.applyDesktopMode(existing, true)
            }
            return existing
        }
        if (existing != null) {
            sessions.remove(tabId)
        }
        val runtimeResult = GeckoRuntimeProvider.getRuntimeSafely(context, currentPreferences)
        val runtime = runtimeResult.getOrElse { error ->
            updateTab(tabId) {
                it.copy(
                    isLoading = false,
                    progress = 0,
                    errorState = WebErrorState(
                        errorCode = -1001,
                        description = "Browser engine could not start (${error.javaClass.simpleName}). Tap Reload Page to retry.",
                        failingUrl = it.url
                    )
                )
            }
            return null
        }
        return try {
            onGeckoRuntimeReady()
            val effectiveDesktop = tab.isDesktopMode ||
                currentPreferences.pcModeEnabled ||
                PcModeStore.isPcModeEnabled(context)
            val created = AuraGeckoSessionFactory.createTabSession(
                context = context,
                runtime = runtime,
                tabId = tab.id,
                isIncognito = tab.isIncognito,
                isDesktopMode = effectiveDesktop,
                sessionContextId = tab.ghostContextId,
                preferencesProvider = { currentPreferences },
                isPopupsAllowedForOrigin = { rawUrl ->
                    val origin = OriginNormalizer.normalizeOrigin(rawUrl)
                    origin != null && origin in popupsAllowedOrigins
                },
                callbacks = callbacks,
                evaluateNavigationRequest = evaluateNavigationRequest,
                evaluateSafeBrowsing = evaluateSafeBrowsing,
                onContentBlocked = onContentBlocked
            )
            created.mediaSessionDelegate = object : org.mozilla.geckoview.MediaSession.Delegate {
                override fun onActivated(
                    session: GeckoSession,
                    mediaSession: org.mozilla.geckoview.MediaSession
                ) {
                    activeMediaSessions[tabId] = mediaSession
                    val liveTab = _tabs.value.firstOrNull { it.id == tabId }
                    val rule = if (liveTab != null && !liveTab.isHomePage && liveTab.url.isNotBlank()) {
                        siteRuleLookup?.invoke(liveTab.url, liveTab.isIncognito)
                    } else null
                    if (rule?.muted == true) {
                        runCatching { mediaSession.muteAudio(true) }
                    }
                }

                override fun onDeactivated(
                    session: GeckoSession,
                    mediaSession: org.mozilla.geckoview.MediaSession
                ) {
                    if (activeMediaSessions[tabId] === mediaSession) {
                        activeMediaSessions.remove(tabId)
                    }
                }
            }
            sessions[tabId] = created
            val wasPendingRestore = pendingRestoreTabIds.remove(tabId)
            val needsRestore = tab.isSuspended || wasPendingRestore
            if (needsRestore) {
                restoreTabStateOrFallback(tab = tab, session = created)
            }
            enforceSmartTabMemoryLimit()
            created
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to create GeckoSession for tab $tabId", t)
            WebAuthDiagnostics.logAuthError("GeckoSession", "Session creation failed: ${t.javaClass.simpleName}")
            updateTab(tabId) {
                it.copy(
                    isLoading = false,
                    progress = 0,
                    errorState = WebErrorState(
                        errorCode = -1001,
                        description = "Could not open a browser session right now. Tap Reload Page to retry.",
                        failingUrl = it.url
                    )
                )
            }
            null
        }
    }

    private fun wakeSuspendedTab(tabId: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (!tab.isSuspended) return
        val session = getOrCreateSession(tabId)
        val shouldBeActive = tabId == _activeTabId.value || tabId == protectedSplitTabId
        if (shouldBeActive) {
            promoteActiveSession(session)
        } else {
            throttleBackgroundSession(session)
        }
    }

    /**
     * Suspends idle background tabs (beyond [SmartTabMemoryPolicy.MAX_WARM_SESSIONS] or
     * inactive longer than [idleThresholdMs]) to keep CPU and RAM usage low while preserving
     * URL/title/preview for smooth instant wake on focus.
     */
    fun enforceSmartTabMemoryLimit(
        idleThresholdMs: Long = SmartTabMemoryPolicy.DEFAULT_IDLE_SUSPEND_MS
    ) {
        val activeId = _activeTabId.value
        val splitId = protectedSplitTabId
        val tabMap = _tabs.value.associateBy { it.id }
        val candidates = sessions.keys.mapNotNull { id ->
            val tab = tabMap[id] ?: return@mapNotNull null
            SmartTabMemoryPolicy.TabSessionCandidate(
                tabId = id,
                lastAccessedAt = tab.lastAccessedAt,
                isActive = id == activeId,
                isLoading = tab.isLoading || id in pendingAutoOpenSessionIds,
                isProtected = id == splitId
            )
        }
        val toSuspend = SmartTabMemoryPolicy.selectTabIdsToSuspend(
            openSessions = candidates,
            idleThresholdMs = idleThresholdMs
        )
        toSuspend.forEach { suspendId ->
            closeSession(suspendId)
            val suspendedTab = _tabs.value.firstOrNull { it.id == suspendId }
            if (suspendedTab != null && !suspendedTab.isIncognito && !suspendedTab.isHomePage) {
                pendingRestoreTabIds.add(suspendId)
            }
            updateTab(suspendId) { it.copy(isSuspended = true, isLoading = false, progress = 0) }
        }
    }

    /**
     * Attempts to restore a tab's serialized GeckoView `SessionState` first; falls back to
     * loading its last valid URL if state is absent, corrupted, or `restoreState` throws.
     * Never causes duplicate reloads or blank screens.
     */
    private fun restoreTabStateOrFallback(tab: BrowserTab, session: GeckoSession) {
        if (tab.isHomePage) {
            updateTab(tab.id) { it.copy(isSuspended = false, isLoading = false, progress = 0) }
            return
        }
        val fallbackUrl = TabSessionStateSanitizer.sanitizeNavigableUrl(tab.url)
            ?: TabSessionStateSanitizer.sanitizeNavigableUrl(tab.lastValidUrl)

        var stateRestored = false
        if (!tab.isIncognito) {
            val savedJson = runCatching {
                readSavedTabSessionState(tab.id, tab.sessionStatePath)
            }.getOrNull()
            if (!savedJson.isNullOrBlank() && TabSessionStateSanitizer.isValidRestorableStateJson(savedJson)) {
                val parsedState = runCatching {
                    GeckoSession.SessionState.fromString(savedJson)
                }.getOrNull()
                if (parsedState != null) {
                    stateRestored = runCatching {
                        session.restoreState(parsedState)
                        true
                    }.onFailure { err ->
                        Log.w(TAG, "GeckoSession.restoreState failed for tab ${tab.id}; falling back to URL: ${err.javaClass.simpleName}")
                    }.getOrDefault(false)
                }
            }
        }

        if (stateRestored) {
            pendingScrollRestoreByTab.remove(tab.id)
            updateTab(tab.id) {
                it.copy(
                    isSuspended = false,
                    errorState = null,
                    lastAccessedAt = System.currentTimeMillis()
                )
            }
        } else if (fallbackUrl != null) {
            if (tab.scrollY > 0) {
                pendingScrollRestoreByTab[tab.id] = tab.scrollY
            } else {
                pendingScrollRestoreByTab.remove(tab.id)
            }
            updateTab(tab.id) {
                it.copy(
                    url = fallbackUrl,
                    lastValidUrl = it.lastValidUrl.ifBlank { fallbackUrl },
                    isSuspended = false,
                    isLoading = true,
                    progress = 0,
                    errorState = null,
                    lastAccessedAt = System.currentTimeMillis()
                )
            }
            runCatching {
                session.loadUri(fallbackUrl)
            }.onFailure { err ->
                pendingScrollRestoreByTab.remove(tab.id)
                Log.w(TAG, "Fallback loadUri failed for tab ${tab.id}: ${err.javaClass.simpleName}")
                updateTab(tab.id) {
                    it.copy(
                        isLoading = false,
                        progress = 0,
                        errorState = WebErrorState(
                            errorCode = -1004,
                            description = "Could not restore this page right now. Tap Retry to reload.",
                            failingUrl = fallbackUrl
                        )
                    )
                }
            }
        } else {
            updateTab(tab.id) {
                it.copy(
                    isHomePage = true,
                    isSuspended = false,
                    isLoading = false,
                    progress = 0,
                    errorState = null
                )
            }
        }
    }

    private fun promoteActiveSession(session: GeckoSession?) {
        if (session == null) return
        runCatching {
            session.setPriorityHint(GeckoSession.PRIORITY_HIGH)
            session.setActive(true)
        }.onFailure { err ->
            com.example.ui.pcmode.PcModeCrashLogger.logWarning(
                phase = "geckoview_set_active",
                message = "Unable to activate GeckoSession",
                throwable = err
            )
        }
    }

    private fun throttleBackgroundSession(session: GeckoSession?) {
        if (session == null) return
        runCatching {
            session.setActive(false)
            session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT)
        }
    }

    private fun generatePrivateContextId(): String = "veyra_private_${UUID.randomUUID()}"

    fun closeActivePopup() {
        val popup = _activePopupWindow.value ?: return
        _activePopupWindow.value = null
        try {
            popup.session.stop()
            popup.session.close()
        } catch (e: Exception) {
            Log.w(TAG, "Failed closing popup session: ${e.message}")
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
        switchToNewTab: Boolean = true,
        ghostIdentityId: String? = null,
        ghostContextId: String? = null
    ): BrowserTab = createTabInternal(
        initialUrl = initialUrl,
        isIncognito = isIncognito,
        switchToNewTab = switchToNewTab,
        ghostIdentityId = ghostIdentityId,
        ghostContextId = ghostContextId,
        markUserModified = true
    )

    private fun createTabInternal(
        initialUrl: String? = null,
        isIncognito: Boolean = false,
        switchToNewTab: Boolean = true,
        ghostIdentityId: String? = null,
        ghostContextId: String? = null,
        markUserModified: Boolean = true
    ): BrowserTab {
        if (markUserModified) {
            hasUserModifiedTabsBeforeRestore = true
        }
        val rawSafeUrl = initialUrl?.takeIf { it.isNotBlank() }
        val pcActive = currentPreferences.pcModeEnabled || PcModeStore.isPcModeEnabled(context)
        val safeUrl = if (rawSafeUrl != null && pcActive) {
            DesktopSpoofInjector.rewriteMobileSubdomainToDesktop(rawSafeUrl) ?: rawSafeUrl
        } else {
            rawSafeUrl
        }
        val now = System.currentTimeMillis()
        val resolvedPrivateContext = if (isIncognito) {
            ghostContextId?.takeIf { it.isNotBlank() } ?: generatePrivateContextId()
        } else null
        val initialSecurity = if (safeUrl != null) {
            SiteSecurityEvaluator.initialStateForNavigation(safeUrl)
        } else {
            SiteSecurityState()
        }
        val sanitizedInitialUrl = TabSessionStateSanitizer.sanitizeNavigableUrl(safeUrl).orEmpty()
        val tab = BrowserTab(
            url = safeUrl.orEmpty(),
            title = if (safeUrl != null) SearchUrlResolver.extractHost(safeUrl) else if (isIncognito) "Ghost Tab" else "New Tab",
            isIncognito = isIncognito,
            isDesktopMode = currentPreferences.desktopModeDefault || pcActive,
            isSecure = false,
            securityState = initialSecurity,
            isHomePage = safeUrl == null,
            isSuspended = false,
            ghostIdentityId = if (isIncognito) ghostIdentityId else null,
            ghostContextId = resolvedPrivateContext,
            lastValidUrl = sanitizedInitialUrl,
            createdAt = now,
            lastUpdatedAt = now,
            lastAccessedAt = now
        )
        _tabs.update { it + tab }
        if (switchToNewTab || _activeTabId.value == null) {
            val prevId = _activeTabId.value
            if (prevId != null && prevId != tab.id && prevId != protectedSplitTabId) {
                throttleBackgroundSession(sessions[prevId])
            }
            _activeTabId.value = tab.id
        }
        if (safeUrl != null) {
            val session = getOrCreateSession(tab.id)
            if (switchToNewTab || _activeTabId.value == tab.id) {
                promoteActiveSession(session)
            } else {
                throttleBackgroundSession(session)
            }
            session?.loadUri(safeUrl)
        }
        if (!isIncognito) notifyNormalSessionChanged(immediate = true)
        return tab
    }

    fun selectTab(tabId: String) {
        val target = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val previousId = _activeTabId.value
        val activeChanged = previousId != tabId
        if (previousId != null && previousId != tabId) {
            if (_activePopupWindow.value?.parentTabId == previousId) {
                closeActivePopup()
            }
            onTabSwitchedCallback(previousId)
            captureActiveTabPreviewAsync(previousId, force = true)
            if (previousId != protectedSplitTabId) {
                throttleBackgroundSession(sessions[previousId])
            }
        }
        _activeTabId.value = tabId
        _activeTabScrollY.value = target.scrollY
        lastPersistedScrollY = target.scrollY
        updateTab(tabId) { it.copy(lastAccessedAt = System.currentTimeMillis()) }
        if (target.isSuspended && !target.isHomePage && (target.url.isNotBlank() || target.lastValidUrl.isNotBlank())) {
            wakeSuspendedTab(tabId)
        } else {
            promoteActiveSession(sessions[tabId])
        }
        // Automatically apply saved per-site desktopMode, zoom, and mute when switching tabs
        if (!target.isHomePage && target.url.isNotBlank()) {
            val rule = siteRuleLookup?.invoke(target.url, target.isIncognito)
            applyPerSiteRuleToSession(
                tabId = tabId,
                url = target.url,
                isIncognito = target.isIncognito,
                rule = rule,
                isActiveTab = true
            )
        } else {
            GeckoRuntimeProvider.applyEffectivePageZoom(
                zoomPercent = currentPreferences.pageZoomPercent,
                forceEnableZoom = currentPreferences.forceEnableZoom,
                pinchZoomLocked = false
            )
        }
        enforceSmartTabMemoryLimit()
        if (activeChanged && !target.isIncognito) {
            emitNormalSnapshot(immediate = true)
        } else if (activeChanged) {
            // Keep persisted active normal tab unchanged when temporarily viewing Ghost mode
            emitNormalSnapshot(immediate = false)
        }
    }

    /**
     * Switches cleanly between Private / Incognito browsing and Standard browsing without
     * closing tabs in the opposite mode. Reuses the most recently accessed tab in the target
     * mode, or opens a fresh tab if none exists yet.
     */
    fun switchToBrowsingMode(
        isIncognito: Boolean,
        ghostIdentityId: String? = null,
        ghostContextId: String? = null
    ): BrowserTab {
        val current = getActiveTab()
        if (current != null && current.isIncognito == isIncognito) {
            return current
        }
        val existingTarget = _tabs.value
            .filter { it.isIncognito == isIncognito }
            .maxByOrNull { it.lastAccessedAt }
        return if (existingTarget != null) {
            selectTab(existingTarget.id)
            getActiveTab() ?: existingTarget
        } else {
            createTab(
                initialUrl = null,
                isIncognito = isIncognito,
                switchToNewTab = true,
                ghostIdentityId = ghostIdentityId,
                ghostContextId = ghostContextId
            )
        }
    }

    fun loadUrlInTab(tabId: String, url: String) {
        if (url.isBlank()) return
        hasUserModifiedTabsBeforeRestore = true
        pendingRestoreTabIds.remove(tabId)
        val pcActive = currentPreferences.pcModeEnabled || PcModeStore.isPcModeEnabled(context)
        val effectiveUrl = if (pcActive) {
            DesktopSpoofInjector.rewriteMobileSubdomainToDesktop(url) ?: url
        } else {
            url
        }
        if (_activePopupWindow.value?.parentTabId == tabId) {
            closeActivePopup()
        }
        val oldOrigin = lastOriginsByTab[tabId]
        val newOrigin = OriginNormalizer.normalizeOrigin(effectiveUrl)
        if (oldOrigin != null && oldOrigin != newOrigin) {
            onOriginNavigated(tabId, oldOrigin, newOrigin)
        }
        if (newOrigin != null) {
            lastOriginsByTab[tabId] = newOrigin
        }
        val now = System.currentTimeMillis()
        val initialSecurity = SiteSecurityEvaluator.initialStateForNavigation(effectiveUrl)
        val tabBeforeLoad = _tabs.value.firstOrNull { it.id == tabId }
        val savedRule = tabBeforeLoad?.let { siteRuleLookup?.invoke(effectiveUrl, it.isIncognito) }
        val resolvedDesktop = savedRule?.desktopMode
            ?: (pcActive || currentPreferences.desktopModeDefault)
        updateTab(tabId) {
            it.copy(
                url = effectiveUrl,
                lastValidUrl = TabSessionStateSanitizer.sanitizeNavigableUrl(it.lastValidUrl)
                    ?: TabSessionStateSanitizer.sanitizeNavigableUrl(effectiveUrl).orEmpty(),
                isHomePage = false,
                isSuspended = false,
                isDesktopMode = resolvedDesktop,
                isSecure = false,
                securityState = initialSecurity,
                errorState = null,
                isLoading = true,
                progress = 0,
                lastUpdatedAt = now,
                lastAccessedAt = now
            )
        }
        if (tabBeforeLoad != null && !tabBeforeLoad.isIncognito) {
            emitNormalSnapshot(immediate = true)
        }
        runOnMainThread {
            val session = getOrCreateSession(tabId) ?: return@runOnMainThread
            try {
                AuraGeckoSessionFactory.applyDesktopMode(session, resolvedDesktop)
                if (tabBeforeLoad != null) {
                    applyPerSiteRuleToSession(
                        tabId = tabId,
                        url = effectiveUrl,
                        isIncognito = tabBeforeLoad.isIncognito,
                        rule = savedRule,
                        isActiveTab = _activeTabId.value == tabId
                    )
                }
                promoteActiveSession(session)
                session.loadUri(effectiveUrl)
            } catch (t: Throwable) {
                Log.e(TAG, "GeckoSession.loadUri failed for tab $tabId", t)
                WebAuthDiagnostics.logAuthError("GeckoNavigation", "loadUri failed: ${t.javaClass.simpleName}", effectiveUrl)
                updateTab(tabId) {
                    it.copy(
                        isLoading = false,
                        progress = 0,
                        errorState = WebErrorState(
                            errorCode = -1003,
                            description = "Unable to navigate to this address right now. Tap Reload Page to try again.",
                            failingUrl = effectiveUrl
                        )
                    )
                }
            }
        }
    }

    fun setTabHomePage(tabId: String) {
        if (_activePopupWindow.value?.parentTabId == tabId) {
            closeActivePopup()
        }
        pendingRestoreTabIds.remove(tabId)
        val oldOrigin = lastOriginsByTab.remove(tabId)
        if (oldOrigin != null) {
            onOriginNavigated(tabId, oldOrigin, null)
        }
        sessions[tabId]?.stop()
        var isNormal = false
        updateTab(tabId) {
            isNormal = !it.isIncognito
            it.copy(
                url = "",
                lastValidUrl = "",
                title = if (it.isIncognito) "Ghost Tab" else "New Tab",
                faviconUrl = null,
                sessionStatePath = null,
                previewBitmap = null,
                previewUpdatedAt = 0L,
                scrollY = 0,
                isHomePage = true,
                isLoading = false,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                errorState = null,
                pendingSslError = null,
                webAppManifest = null,
                lastUpdatedAt = System.currentTimeMillis()
            )
        }
        lastPreviewCaptureKeyByTab.remove(tabId)
        lastPreviewCaptureTimeByTab.remove(tabId)
        cancelPendingPreviewCapture(tabId)
        if (isNormal) {
            onTabStateDeleted(tabId)
            emitNormalSnapshot(immediate = true)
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

    /**
     * Applies per-site desktop mode override without forcing an immediate reload when toggled
     * from the Quick Site Control Sheet (the Smart Reload Bar lets the user reload on demand).
     */
    fun setDesktopModeForOrigin(
        origin: String,
        isDesktopMode: Boolean,
        reloadMatchingTabs: Boolean = false
    ) {
        val targetHost = com.example.permissions.SiteRulesStore.normalizeHostname(origin) ?: return
        runOnMainThread {
            _tabs.value.forEach { tab ->
                if (!tab.isHomePage && com.example.permissions.SiteRulesStore.normalizeHostname(tab.url) == targetHost) {
                    updateTab(tab.id) { it.copy(isDesktopMode = isDesktopMode) }
                    sessions[tab.id]?.let { session ->
                        runCatching {
                            AuraGeckoSessionFactory.applyDesktopMode(session, isDesktopMode)
                            if (reloadMatchingTabs) session.reload()
                        }
                    }
                }
            }
        }
    }

    /**
     * Applies per-site audio mute state immediately to any live GeckoView MediaSession on that domain.
     */
    fun setMutedForOrigin(origin: String, muted: Boolean) {
        val targetHost = com.example.permissions.SiteRulesStore.normalizeHostname(origin) ?: return
        runOnMainThread {
            _tabs.value.forEach { tab ->
                if (!tab.isHomePage && com.example.permissions.SiteRulesStore.normalizeHostname(tab.url) == targetHost) {
                    activeMediaSessions[tab.id]?.let { mediaSession ->
                        runCatching { mediaSession.muteAudio(muted) }
                    }
                }
            }
        }
    }

    private fun applyPerSiteRuleToSession(
        tabId: String,
        url: String,
        isIncognito: Boolean,
        rule: SiteRule?,
        isActiveTab: Boolean
    ) {
        runOnMainThread {
            val session = sessions[tabId]
            val targetDesktop = rule?.desktopMode
                ?: (currentPreferences.pcModeEnabled || currentPreferences.desktopModeDefault)
            if (session != null) {
                runCatching {
                    AuraGeckoSessionFactory.applyDesktopMode(session, targetDesktop)
                }
                val jsState = rule?.getCategoryState(SitePermissionCategory.JAVASCRIPT)
                if (jsState != null) {
                    runCatching {
                        session.settings.allowJavascript = jsState != PermissionState.BLOCK
                    }
                }
            }
            val isMuted = rule?.muted == true
            activeMediaSessions[tabId]?.let { mediaSession ->
                runCatching {
                    mediaSession.muteAudio(isMuted)
                }
            }
            if (isActiveTab) {
                val effectiveZoom = rule?.zoomPercent ?: currentPreferences.pageZoomPercent
                GeckoRuntimeProvider.applyEffectivePageZoom(
                    zoomPercent = effectiveZoom,
                    forceEnableZoom = currentPreferences.forceEnableZoom,
                    pinchZoomLocked = rule?.pinchZoomLocked == true
                )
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
        updateTab(tabId) {
            it.copy(
                errorState = null,
                isLoading = true,
                progress = 0,
                securityState = SiteSecurityEvaluator.initialStateForNavigation(it.url),
                isSecure = false
            )
        }
        runOnMainThread {
            val existing = sessions[tabId]
            if (existing != null && existing.isOpen && tab.url.isNotBlank()) {
                existing.reload()
            } else if (tab.url.isNotBlank()) {
                val fresh = getOrCreateSession(tabId)
                promoteActiveSession(fresh)
                fresh?.loadUri(tab.url)
            }
        }
    }

    /**
     * Automatically reloads the active tab when verified internet connectivity returns
     * after a recoverable network / offline / captive-portal load failure.
     * Never auto-bypasses SSL certificate errors or Safe Browsing blocks.
     */
    fun reloadActiveFailedTabOnConnectivityRestored(): Boolean {
        val active = getActiveTab() ?: return false
        val err = active.errorState ?: return false
        if (active.isHomePage || active.url.isBlank()) return false
        if (!err.category.isRecoverableNetworkError) return false
        reload(active.id)
        return true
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
        val session = sessions[tabId] ?: run {
            _findMatchState.value = 0 to 0
            return
        }
        if (query.isBlank()) {
            session.finder.clear()
            _findMatchState.value = 0 to 0
        } else {
            session.finder.find(query, 0).accept(
                { result ->
                    if (result != null && result.found) {
                        _findMatchState.value = result.current to result.total
                    } else {
                        _findMatchState.value = 0 to 0
                    }
                },
                { _ ->
                    _findMatchState.value = 0 to 0
                }
            )
        }
    }

    fun findNext(tabId: String, forward: Boolean) {
        val session = sessions[tabId] ?: return
        if (lastFindQuery.isBlank()) return
        val flags = if (forward) 0 else GeckoSession.FINDER_FIND_BACKWARDS
        session.finder.find(lastFindQuery, flags).accept(
            { result ->
                if (result != null && result.found) {
                    _findMatchState.value = result.current to result.total
                } else {
                    _findMatchState.value = 0 to 0
                }
            },
            { _ -> }
        )
    }

    fun clearFind(tabId: String) {
        lastFindQuery = ""
        _findMatchState.value = 0 to 0
        sessions[tabId]?.finder?.clear()
    }

    fun captureCurrentTabScreenshot(onCaptured: (Bitmap?) -> Unit) {
        val active = getActiveTab()
        if (active?.isIncognito == true) {
            onCaptured(null)
            return
        }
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

    /**
     * Captures the currently active normal tab's visible viewport immediately (for example,
     * right before opening the Tab Manager or entering the background) without reloading.
     */
    fun captureActiveTabPreviewNow(force: Boolean = false) {
        val activeId = _activeTabId.value ?: return
        captureActiveTabPreviewAsync(activeId, force = force)
    }

    private fun schedulePreviewCaptureAfterLoad(tabId: String) {
        cancelPendingPreviewCapture()
        val runnable = Runnable {
            pendingPreviewCaptureRunnable = null
            pendingPreviewCaptureTabId = null
            if (_activeTabId.value == tabId) {
                captureActiveTabPreviewAsync(tabId, force = false)
            }
        }
        pendingPreviewCaptureRunnable = runnable
        pendingPreviewCaptureTabId = tabId
        mainHandler.postDelayed(runnable, PREVIEW_CAPTURE_SETTLE_DELAY_MS)
    }

    private fun cancelPendingPreviewCapture(onlyForTabId: String? = null) {
        if (onlyForTabId == null || pendingPreviewCaptureTabId == onlyForTabId) {
            pendingPreviewCaptureRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingPreviewCaptureRunnable = null
            pendingPreviewCaptureTabId = null
        }
    }

    private fun captureActiveTabPreviewAsync(tabId: String, force: Boolean = false) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (tab.isIncognito) {
            // Never retain preview pixel bitmaps for Private / Incognito tabs.
            if (tab.previewBitmap != null || tab.previewUpdatedAt != 0L) {
                updateTab(tabId) { it.copy(previewBitmap = null, previewUpdatedAt = 0L) }
            }
            return
        }
        val isFlagSecure = runCatching { isWindowFlagSecureProvider() }.getOrDefault(false)
        val canCapture = TabPreviewPolicy.shouldCapturePreview(
            url = tab.url,
            isIncognito = tab.isIncognito,
            isHomePage = tab.isHomePage,
            hasError = tab.errorState != null,
            hasPendingSslError = tab.pendingSslError != null,
            isWindowFlagSecure = isFlagSecure
        )
        if (!canCapture) {
            return
        }
        val captureKey = "${tab.url}|${tab.title}"
        val now = System.currentTimeMillis()
        val prevKey = lastPreviewCaptureKeyByTab[tabId]
        val prevTime = lastPreviewCaptureTimeByTab[tabId] ?: 0L
        if (!force && prevKey == captureKey && (now - prevTime) < PREVIEW_CAPTURE_MIN_INTERVAL_MS) {
            return
        }
        val view = activeGeckoViewRef?.get() ?: return
        val session = sessions[tabId] ?: return
        if (view.session !== session) return
        try {
            view.capturePixels().accept(
                { bitmap ->
                    if (bitmap != null && !bitmap.isRecycled) {
                        val currentTab = _tabs.value.firstOrNull { it.id == tabId } ?: return@accept
                        val stillAllowed = TabPreviewPolicy.shouldCapturePreview(
                            url = currentTab.url,
                            isIncognito = currentTab.isIncognito,
                            isHomePage = currentTab.isHomePage,
                            hasError = currentTab.errorState != null,
                            hasPendingSslError = currentTab.pendingSslError != null,
                            isWindowFlagSecure = runCatching { isWindowFlagSecureProvider() }.getOrDefault(false)
                        )
                        if (!stillAllowed) return@accept
                        lastPreviewCaptureKeyByTab[tabId] = "${currentTab.url}|${currentTab.title}"
                        lastPreviewCaptureTimeByTab[tabId] = System.currentTimeMillis()
                        onTabPreviewCaptured(
                            tabId,
                            bitmap,
                            false,
                            false
                        ) { savedTimestamp ->
                            updateTab(tabId) {
                                if (!it.isIncognito && !it.isHomePage) {
                                    it.copy(previewUpdatedAt = savedTimestamp)
                                } else {
                                    it
                                }
                            }
                        }
                    }
                },
                { _ -> }
            )
        } catch (_: Exception) {
        }
    }

    /**
     * Reorders tabs within the matching mode (standard or incognito) by moving [fromTabId]
     * to the position currently occupied by [toTabId]. Preserves all stable tab IDs,
     * active tab selection, live GeckoSessions, and opposite-mode tabs.
     * Persists the updated order immediately for normal tabs.
     */
    fun reorderTabs(fromTabId: String, toTabId: String): Boolean {
        if (fromTabId == toTabId) return false
        val current = _tabs.value
        val fromTab = current.firstOrNull { it.id == fromTabId } ?: return false
        val toTab = current.firstOrNull { it.id == toTabId } ?: return false
        if (fromTab.isIncognito != toTab.isIncognito) return false

        val sameModeIds = current
            .filter { it.isIncognito == fromTab.isIncognito }
            .map { it.id }
            .toMutableList()
        val fromIndex = sameModeIds.indexOf(fromTabId)
        val toIndex = sameModeIds.indexOf(toTabId)
        if (fromIndex == -1 || toIndex == -1 || fromIndex == toIndex) return false

        val moved = sameModeIds.removeAt(fromIndex)
        sameModeIds.add(toIndex, moved)
        return applyTabOrder(orderedIds = sameModeIds, isIncognito = fromTab.isIncognito)
    }

    /**
     * Applies an explicit display order for tabs in the given mode (`isIncognito`).
     * Unknown IDs are ignored and any omitted same-mode tabs are safely appended so
     * no tab can ever be lost during drag-and-drop gestures.
     * Never destroys or reloads live GeckoSessions and persists immediately for normal tabs.
     */
    fun applyTabOrder(orderedIds: List<String>, isIncognito: Boolean): Boolean {
        var changed = false
        _tabs.update { current ->
            val targetTabs = current.filter { it.isIncognito == isIncognito }
            if (targetTabs.size <= 1) return@update current
            val targetById = targetTabs.associateBy { it.id }
            val reorderedTarget = ArrayList<BrowserTab>(targetTabs.size)
            val seen = HashSet<String>(targetTabs.size)
            orderedIds.forEach { id ->
                val tab = targetById[id]
                if (tab != null && seen.add(id)) {
                    reorderedTarget.add(tab)
                }
            }
            targetTabs.forEach { tab ->
                if (seen.add(tab.id)) {
                    reorderedTarget.add(tab)
                }
            }
            val oldIds = targetTabs.map { it.id }
            val newIds = reorderedTarget.map { it.id }
            if (oldIds == newIds) {
                return@update current
            }
            changed = true
            val reorderedIter = reorderedTarget.iterator()
            current.map { tab ->
                if (tab.isIncognito == isIncognito) reorderedIter.next() else tab
            }
        }
        if (changed && !isIncognito) {
            emitNormalSnapshot(immediate = true)
        }
        return changed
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
        pendingRestoreTabIds.remove(tabId)
        pendingScrollRestoreByTab.remove(tabId)
        lastPreviewCaptureKeyByTab.remove(tabId)
        lastPreviewCaptureTimeByTab.remove(tabId)
        cancelPendingPreviewCapture(tabId)

        if (!removed.isIncognito && !removed.isHomePage && removed.url.isNotBlank()) {
            onClosedTabSaved(removed.title, removed.url)
        }

        closeSession(tabId)

        val remaining = list.filterNot { it.id == tabId }
        if (removed.isIncognito) {
            val removedCtx = removed.ghostContextId
            val ctxStillInUse = !removedCtx.isNullOrBlank() &&
                remaining.any { it.isIncognito && it.ghostContextId == removedCtx }
            if (!removedCtx.isNullOrBlank() && !ctxStillInUse) {
                GeckoRuntimeProvider.clearGhostSessionContexts(listOf(removedCtx))
            }
            if (remaining.none { it.isIncognito }) {
                onIncognitoSessionEnded()
            }
        }

        if (remaining.isEmpty()) {
            _tabs.value = emptyList()
            if (!removed.isIncognito) {
                onTabStateDeleted(tabId)
            }
            createTabInternal(isIncognito = false, markUserModified = true)
        } else {
            _tabs.value = remaining
            if (!removed.isIncognito) {
                onTabStateDeleted(tabId)
            }
            if (_activeTabId.value == tabId) {
                val nextIndex = (index - 1).coerceAtLeast(0).coerceAtMost(remaining.lastIndex)
                val nextId = remaining[nextIndex].id
                _activeTabId.value = nextId
                val nextTab = remaining[nextIndex]
                _activeTabScrollY.value = nextTab.scrollY
                lastPersistedScrollY = nextTab.scrollY
                if (nextTab.isSuspended && !nextTab.isHomePage && (nextTab.url.isNotBlank() || nextTab.lastValidUrl.isNotBlank())) {
                    wakeSuspendedTab(nextId)
                } else {
                    promoteActiveSession(sessions[nextId])
                }
            }
            if (!removed.isIncognito) notifyNormalSessionChanged(immediate = true)
        }
    }

    fun closeAllTabs(incognitoMode: Boolean) {
        closeActivePopup()
        val toClose = _tabs.value.filter { it.isIncognito == incognitoMode }
        val closedPrivateContexts = if (incognitoMode) {
            toClose.mapNotNull { it.ghostContextId?.takeIf { ctx -> ctx.isNotBlank() } }.distinct()
        } else emptyList()
        toClose.forEach { tab ->
            onTabClosedCallback(tab.id)
            lastOriginsByTab.remove(tab.id)
            pendingRestoreTabIds.remove(tab.id)
            pendingScrollRestoreByTab.remove(tab.id)
            lastPreviewCaptureKeyByTab.remove(tab.id)
            lastPreviewCaptureTimeByTab.remove(tab.id)
            cancelPendingPreviewCapture(tab.id)
            if (!tab.isIncognito) {
                onTabStateDeleted(tab.id)
                if (!tab.isHomePage && tab.url.isNotBlank()) {
                    onClosedTabSaved(tab.title, tab.url)
                }
            }
            closeSession(tab.id)
        }
        if (incognitoMode) {
            if (closedPrivateContexts.isNotEmpty()) {
                GeckoRuntimeProvider.clearGhostSessionContexts(closedPrivateContexts)
            }
            onIncognitoSessionEnded()
        }
        val remaining = _tabs.value.filter { it.isIncognito != incognitoMode }
        if (remaining.isEmpty()) {
            _tabs.value = emptyList()
            createTabInternal(isIncognito = false, markUserModified = true)
        } else {
            _tabs.value = remaining
            if (_activeTabId.value !in remaining.map { it.id }) {
                val nextTab = remaining.first()
                _activeTabId.value = nextTab.id
                if (nextTab.isSuspended && !nextTab.isHomePage && (nextTab.url.isNotBlank() || nextTab.lastValidUrl.isNotBlank())) {
                    wakeSuspendedTab(nextTab.id)
                } else {
                    promoteActiveSession(sessions[nextTab.id])
                }
            }
            if (!incognitoMode) {
                notifyNormalSessionChanged(immediate = true)
            }
        }
    }

    fun closeMultipleTabs(tabIds: Set<String>) {
        if (tabIds.isEmpty()) return
        tabIds.forEach { id -> closeTab(id) }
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

    /**
     * Enables persistent session auto-saving once the initial startup restore check completes
     * (prevents the blank placeholder tab created in [init] from wiping a saved session).
     */
    fun markPersistenceReady() {
        isPersistenceEnabled = true
    }

    fun isPersistenceReady(): Boolean = isPersistenceEnabled

    /**
     * Restores the persisted normal browsing session in exact saved tab order and activates
     * the exact saved active tab without reloading background tabs unnecessarily.
     *
     * Returns the restored active [BrowserTab], or `null` if no restorable session existed
     * or the user already opened/navigated a tab before startup loading finished.
     */
    fun restorePersistedSession(restored: RestoredBrowserSession): BrowserTab? {
        if (!restored.hasRestorableTabs) {
            isPersistenceEnabled = true
            return null
        }

        val currentTabs = _tabs.value
        val onlyInitialPlaceholder = currentTabs.size == 1 &&
            !currentTabs.first().isIncognito &&
            currentTabs.first().isHomePage &&
            currentTabs.first().url.isBlank()

        val mergeWithUserTabs = hasUserModifiedTabsBeforeRestore && !onlyInitialPlaceholder

        val restoredBrowserTabs = restored.tabs.map { record ->
            val fallbackUrl = record.resolveFallbackUrl().orEmpty()
            val effectiveHome = record.isHomePage || fallbackUrl.isBlank()
            BrowserTab(
                id = record.tabId,
                url = if (effectiveHome) "" else record.url.ifBlank { fallbackUrl },
                lastValidUrl = if (effectiveHome) "" else record.lastValidUrl.ifBlank { fallbackUrl },
                title = record.title.ifBlank {
                    if (effectiveHome) "New Tab" else SearchUrlResolver.extractHost(fallbackUrl)
                },
                faviconUrl = if (effectiveHome) null else record.faviconUrl,
                sessionStatePath = if (effectiveHome) null else record.sessionStatePath,
                isIncognito = false,
                isDesktopMode = record.isDesktopMode || currentPreferences.desktopModeDefault || currentPreferences.pcModeEnabled,
                isLoading = false,
                progress = 0,
                isSecure = !effectiveHome && fallbackUrl.startsWith("https://", ignoreCase = true),
                securityState = if (effectiveHome) {
                    SiteSecurityState()
                } else {
                    SiteSecurityEvaluator.initialStateForNavigation(fallbackUrl)
                },
                canGoBack = if (effectiveHome) false else record.canGoBack,
                canGoForward = if (effectiveHome) false else record.canGoForward,
                isHomePage = effectiveHome,
                // Keep all restored web tabs lazy so background tabs never reload unnecessarily
                isSuspended = !effectiveHome,
                previewUpdatedAt = if (effectiveHome) 0L else readTabPreviewTimestamp(record.tabId),
                scrollY = record.scrollY,
                createdAt = record.createdAt,
                lastUpdatedAt = record.lastUpdatedAt,
                lastAccessedAt = record.lastAccessedAt
            )
        }

        if (restoredBrowserTabs.isEmpty()) {
            isPersistenceEnabled = true
            return null
        }

        if (mergeWithUserTabs) {
            // Preserve tabs opened via deep link / user interaction during startup AND merge saved
            // tabs ahead of them so no previously open tabs are ever lost on the next snapshot save.
            val existingIds = currentTabs.mapTo(HashSet()) { it.id }
            val existingNormalTabs = currentTabs.filter { !it.isIncognito }
            val existingIncognito = currentTabs.filter { it.isIncognito }
            val tabsToPrepend = restoredBrowserTabs.filter { it.id !in existingIds }
            if (tabsToPrepend.isNotEmpty()) {
                _tabs.value = tabsToPrepend + existingNormalTabs + existingIncognito
                tabsToPrepend.forEach { tab ->
                    if (!tab.isHomePage && (tab.url.isNotBlank() || tab.lastValidUrl.isNotBlank())) {
                        pendingRestoreTabIds.add(tab.id)
                    }
                }
            }
            if (_activeTabId.value == null) {
                _activeTabId.value = existingNormalTabs.firstOrNull()?.id
                    ?: currentTabs.firstOrNull()?.id
                    ?: tabsToPrepend.firstOrNull()?.id
            }
            isPersistenceEnabled = true
            emitNormalSnapshot(immediate = false)
            return null
        }

        val placeholderIds = if (onlyInitialPlaceholder) currentTabs.map { it.id } else emptyList()
        placeholderIds.forEach { closeSession(it) }

        val targetActiveId = restored.activeTabId
            ?.takeIf { id -> restoredBrowserTabs.any { it.id == id } }
            ?: restoredBrowserTabs.maxByOrNull { it.lastAccessedAt }?.id
            ?: restoredBrowserTabs.first().id

        // Preserve any incognito tabs somehow created before restore finished
        val existingIncognito = currentTabs.filter { it.isIncognito }
        _tabs.value = restoredBrowserTabs + existingIncognito
        _activeTabId.value = targetActiveId

        val activeTab = restoredBrowserTabs.first { it.id == targetActiveId }
        _activeTabScrollY.value = activeTab.scrollY
        lastPersistedScrollY = activeTab.scrollY

        restoredBrowserTabs.forEach { tab ->
            if (!tab.isHomePage && (tab.url.isNotBlank() || tab.lastValidUrl.isNotBlank())) {
                pendingRestoreTabIds.add(tab.id)
            }
        }

        isPersistenceEnabled = true
        emitNormalSnapshot(immediate = false)
        return activeTab
    }

    /**
     * Updates stored favicon URL on any open normal tab matching the given page URL/domain.
     */
    fun updateTabFavicon(pageUrl: String, iconUrl: String) {
        val cleanIcon = TabSessionStateSanitizer.sanitizeFaviconUrl(iconUrl) ?: return
        val targetOrigin = OriginNormalizer.normalizeOrigin(pageUrl) ?: return
        var updatedAny = false
        _tabs.update { current ->
            current.map { tab ->
                if (!tab.isIncognito &&
                    !tab.isHomePage &&
                    OriginNormalizer.normalizeOrigin(tab.url) == targetOrigin &&
                    tab.faviconUrl != cleanIcon
                ) {
                    updatedAny = true
                    tab.copy(faviconUrl = cleanIcon)
                } else {
                    tab
                }
            }
        }
        if (updatedAny) {
            emitNormalSnapshot(immediate = false)
        }
    }

    /**
     * Builds an immutable snapshot of all normal (non-incognito) tabs for persistence.
     */
    fun exportNormalSessionSnapshot(): NormalSessionSnapshot {
        val normalTabs = _tabs.value.filter { !it.isIncognito }
        val activeId = _activeTabId.value
            ?.takeIf { id -> normalTabs.any { it.id == id } }
            ?: normalTabs.maxByOrNull { it.lastAccessedAt }?.id
            ?: normalTabs.firstOrNull()?.id

        val records = normalTabs.mapIndexed { index, tab ->
            val cleanUrl = TabSessionStateSanitizer.sanitizeNavigableUrl(tab.url).orEmpty()
            val cleanLastValid = TabSessionStateSanitizer.sanitizeNavigableUrl(tab.lastValidUrl)
                ?: cleanUrl
            val isHome = tab.isHomePage || (cleanUrl.isBlank() && cleanLastValid.isBlank())
            PersistedTabRecord(
                tabId = tab.id,
                url = if (isHome) "" else cleanUrl,
                lastValidUrl = if (isHome) "" else cleanLastValid,
                title = TabSessionStateSanitizer.sanitizeTitle(tab.title, cleanLastValid.ifBlank { cleanUrl }, isHome),
                faviconUrl = if (isHome) null else TabSessionStateSanitizer.sanitizeFaviconUrl(tab.faviconUrl),
                sessionStatePath = if (isHome) null else tab.sessionStatePath,
                tabOrder = index,
                isHomePage = isHome,
                isDesktopMode = tab.isDesktopMode,
                canGoBack = if (isHome) false else tab.canGoBack,
                canGoForward = if (isHome) false else tab.canGoForward,
                scrollY = tab.scrollY.coerceAtLeast(0),
                isSuspended = tab.isSuspended,
                createdAt = tab.createdAt,
                lastUpdatedAt = tab.lastUpdatedAt,
                lastAccessedAt = tab.lastAccessedAt
            )
        }
        return NormalSessionSnapshot(
            tabs = records,
            activeTabId = activeId,
            capturedAt = System.currentTimeMillis()
        )
    }

    /**
     * Releases background GeckoSessions under OS memory pressure while keeping all tab
     * metadata and saved session states intact for instant restoration on return.
     */
    fun onMemoryPressure(isCritical: Boolean) {
        val activeId = _activeTabId.value
        val splitId = protectedSplitTabId
        sessions.keys.toList().forEach { tabId ->
            val isProtected = tabId == activeId || tabId == splitId
            if (!isProtected || isCritical) {
                val tab = _tabs.value.firstOrNull { it.id == tabId }
                if (tab != null && !isProtected) {
                    closeSession(tabId)
                    if (!tab.isIncognito && !tab.isHomePage) {
                        pendingRestoreTabIds.add(tabId)
                    }
                    updateTab(tabId) { it.copy(isSuspended = true, isLoading = false, progress = 0) }
                }
            }
        }
        emitNormalSnapshot(immediate = true)
    }

    fun onPause() {
        if (GeckoRuntimeProvider.webAuthnActivityDelegate.hasPendingRequest()) {
            return
        }
        // Capture active normal tab viewport before throttling session so thumbnail is fresh
        captureActiveTabPreviewNow(force = true)
        cancelPendingPreviewCapture()
        sessions.values.forEach { throttleBackgroundSession(it) }
        _activePopupWindow.value?.session?.let { throttleBackgroundSession(it) }
        // Keep up to MAX_WARM_SESSIONS alive on routine backgrounding so returning from
        // Home or Recent Apps never reloads recently viewed tabs just because time passed.
        enforceSmartTabMemoryLimit(idleThresholdMs = Long.MAX_VALUE)
        emitNormalSnapshot(immediate = true)
    }

    fun onResume() {
        val activeId = _activeTabId.value
        if (activeId != null) {
            promoteActiveSession(sessions[activeId])
        }
        _activePopupWindow.value?.session?.let { promoteActiveSession(it) }
    }

    fun destroyAll(skipFlush: Boolean = false) {
        if (!skipFlush) {
            emitNormalSnapshot(immediate = true)
        }
        closeActivePopup()
        val hasIncognito = _tabs.value.any { it.isIncognito }
        _tabs.value.forEach { onTabClosedCallback(it.id) }
        lastOriginsByTab.clear()
        pendingRestoreTabIds.clear()
        pendingScrollRestoreByTab.clear()
        lastPreviewCaptureKeyByTab.clear()
        lastPreviewCaptureTimeByTab.clear()
        cancelPendingPreviewCapture()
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
        activeMediaSessions.remove(tabId)
        val ownerView = sessionViewOwners.remove(tabId)?.get()
        sessions.remove(tabId)?.let { session ->
            try {
                if (ownerView?.session === session) {
                    ownerView.releaseSession()
                }
                if (activeGeckoViewRef?.get()?.session === session) {
                    activeGeckoViewRef?.get()?.releaseSession()
                }
                session.stop()
                session.close()
            } catch (e: Exception) {
                Log.w(TAG, "Error closing GeckoSession for tab $tabId: ${e.message}")
            }
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _tabs.update { current ->
            current.map { tab -> if (tab.id == tabId) transform(tab) else tab }
        }
    }

    private fun emitNormalSnapshot(immediate: Boolean) {
        if (!isPersistenceEnabled) return
        onSessionSnapshotChanged(exportNormalSessionSnapshot(), immediate)
    }

    private fun notifyNormalSessionChanged(immediate: Boolean = false) {
        val urls = _tabs.value
            .filter { !it.isIncognito && !it.isHomePage && it.url.isNotBlank() }
            .map { it.url }
        onSessionChanged(urls)
        emitNormalSnapshot(immediate = immediate)
    }

    companion object {
        private const val TAG = "VeyraTabManager"
        private const val PREVIEW_CAPTURE_SETTLE_DELAY_MS = 450L
        private const val PREVIEW_CAPTURE_MIN_INTERVAL_MS = 4_000L
    }
}
