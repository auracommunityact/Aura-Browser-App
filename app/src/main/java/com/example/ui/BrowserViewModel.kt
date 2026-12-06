package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bookmarks.BookmarkRepository
import com.example.browser.CustomTabAuthLauncher
import com.example.browser.OAuthCallbackResult
import com.example.browser.OAuthPkceManager
import com.example.browser.WebAuthDetector
import com.example.cloud.AuraAiMode
import com.example.cloud.AuraAiService
import com.example.cloud.AuraAiUiState
import com.example.cloud.CloudSyncRepository
import com.example.cloud.CloudSyncRepository.Companion.toResolvedEnums
import com.example.database.AuraDatabase
import com.example.database.BookmarkEntity
import com.example.database.ClosedTabEntity
import com.example.database.DownloadEntity
import com.example.database.HistoryEntity
import com.example.database.WebsiteNotificationEntity
import com.example.database.WebsitePermissionEntity
import com.example.downloads.AuraDownloadManager
import com.example.history.HistoryRepository
import com.example.navigation.AuraDestination
import com.example.navigation.LibrarySection
import com.example.notifications.WebNotificationCapabilities
import com.example.notifications.WebsiteNotificationManager
import com.example.permissions.AndroidPermissionChecker
import com.example.permissions.AndroidPermissionStatus
import com.example.permissions.OriginNormalizer
import com.example.permissions.PendingPermissionPrompt
import com.example.permissions.PermissionDecision
import com.example.permissions.PermissionState
import com.example.permissions.WebViewPermissionManager
import com.example.permissions.WebsitePermissionRepository
import com.example.permissions.WebsitePermissionType
import com.example.privacy.ClearDataOptions
import com.example.privacy.PrivacyManager
import com.example.search.SearchEngineType
import com.example.search.SearchUrlResolver
import com.example.settings.BrowserPreferences
import com.example.settings.HomeBackground
import com.example.settings.NotificationLockScreenVisibility
import com.example.settings.SettingsRepository
import com.example.settings.ThemeMode
import com.example.tabs.ActivePopupWindow
import com.example.tabs.BrowserTab
import com.example.tabs.PendingGoogleOAuthPrompt
import com.example.tabs.PendingJsDialog
import com.example.tabs.TabManager
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class QuickShortcut(
    val title: String,
    val url: String,
    val badgeText: String,
    val accentHex: Long
)

class BrowserViewModel(
    private val appContext: Context,
    val currentUserId: String
) : ViewModel() {

    companion object {
        private const val TAG = "BrowserViewModel"

        val defaultShortcuts = listOf(
            QuickShortcut("Google", "https://www.google.com", "G", 0xFF2585ED),
            QuickShortcut("YouTube", "https://m.youtube.com", "YT", 0xFFEF4444),
            QuickShortcut("Wikipedia", "https://en.m.wikipedia.org", "W", 0xFF64748B),
            QuickShortcut("GitHub", "https://github.com", "GH", 0xFF334155),
            QuickShortcut("News", "https://news.google.com", "N", 0xFF10B981),
            QuickShortcut("Maps", "https://maps.google.com", "M", 0xFFF59E0B),
            QuickShortcut("Android", "https://developer.android.com", "A", 0xFF0866D9),
            QuickShortcut("Translate", "https://translate.google.com", "T", 0xFF6366F1)
        )
    }

    private val database = AuraDatabase.getInstance(appContext)
    private val cloudSync = CloudSyncRepository(appContext)
    private val historyRepo = HistoryRepository(database.historyDao(), cloudSync)
    private val bookmarkRepo = BookmarkRepository(database.bookmarkDao(), cloudSync)
    private val downloadManager = AuraDownloadManager(appContext, database.downloadDao())
    private val settingsRepo = SettingsRepository(appContext)
    private val aiService = AuraAiService()
    val oauthPkceManager = OAuthPkceManager()

    private val androidPermissionChecker = AndroidPermissionChecker(appContext)
    val permissionRepository = WebsitePermissionRepository(database.websitePermissionDao())
    val notificationManager = WebsiteNotificationManager(
        context = appContext,
        notificationDao = database.websiteNotificationDao(),
        permissionRepository = permissionRepository,
        androidChecker = androidPermissionChecker
    )

    private var fileChooserLauncher: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Boolean)? = null
    private var androidPermissionRequester: ((List<String>, (Map<String, Boolean>) -> Unit) -> Unit)? = null

    val permissionManager = WebViewPermissionManager(
        repository = permissionRepository,
        androidChecker = androidPermissionChecker,
        scope = viewModelScope,
        onRequestAndroidPermissions = { perms, callback ->
            val requester = androidPermissionRequester
            if (requester != null) {
                requester(perms, callback)
            } else {
                callback(perms.associateWith { androidPermissionChecker.isGranted(it) })
            }
        },
        onStatusFeedback = { msg -> showMessage(msg) }
    )

    val tabManager = TabManager(
        context = appContext,
        onVisitRecorded = { title, url ->
            viewModelScope.launch {
                historyRepo.recordVisit(title, url)
            }
        },
        onClosedTabSaved = { title, url ->
            viewModelScope.launch {
                database.closedTabDao().insert(
                    ClosedTabEntity(
                        title = title,
                        url = url,
                        faviconUrl = SearchUrlResolver.buildFaviconUrl(url)
                    )
                )
            }
        },
        onSessionChanged = { normalUrls ->
            viewModelScope.launch {
                settingsRepo.saveNormalSessionUrls(normalUrls)
            }
        },
        onDownloadRequested = { tabId, url, userAgent, contentDisposition, mimeType, isIncognito ->
            val pageOrigin = tabs.value.firstOrNull { it.id == tabId }?.url?.ifBlank { url } ?: url
            val guessedFileName = android.webkit.URLUtil.guessFileName(url, contentDisposition, mimeType)
            permissionManager.handleAutoDownloadRequest(
                tabId = tabId,
                rawOrigin = pageOrigin,
                fileName = guessedFileName,
                isIncognito = isIncognito
            ) { allowed ->
                if (allowed) {
                    viewModelScope.launch {
                        val result = downloadManager.enqueueDownload(
                            url = url,
                            userAgent = userAgent,
                            contentDisposition = contentDisposition,
                            mimeType = mimeType,
                            isIncognito = isIncognito
                        )
                        result.onSuccess {
                            showMessage("Downloading ${it.fileName}")
                        }.onFailure { err ->
                            showMessage(err.localizedMessage ?: "Download could not be started")
                        }
                    }
                }
            }
        },
        onFileChooserRequested = { callback, params ->
            fileChooserLauncher?.invoke(callback, params) ?: run {
                callback.onReceiveValue(null)
                false
            }
        },
        onWebPermissionRequest = { tabId, request, isIncognito ->
            permissionManager.handleWebPermissionRequest(tabId, request, isIncognito)
        },
        onWebPermissionRequestCanceled = { tabId, request ->
            permissionManager.handleWebPermissionRequestCanceled(tabId, request)
        },
        onGeolocationPrompt = { tabId, origin, callback, isIncognito ->
            permissionManager.handleGeolocationPrompt(tabId, origin, callback, isIncognito)
        },
        onGeolocationHidePrompt = { tabId ->
            permissionManager.handleGeolocationHidePrompt(tabId)
        },
        onOriginNavigated = { tabId, oldOrigin, newOrigin ->
            permissionManager.onTabNavigated(tabId, oldOrigin, newOrigin)
        },
        onOriginReady = { tabId, webView, url, isIncognito ->
            viewModelScope.launch {
                val effective = permissionRepository.getEffectiveSitePermissions(url, tabId, isIncognito)
                val notifState = effective[WebsitePermissionType.NOTIFICATIONS] ?: PermissionState.ASK
                val effectiveNotif = if (preferences.value.websiteNotificationsEnabled) notifState else PermissionState.BLOCK
                withContext(Dispatchers.Main) {
                    PrivacyManager.applySiteContentPermissions(webView, effective)
                    if (webView.settings.javaScriptEnabled && OriginNormalizer.isSecureOrigin(url)) {
                        webView.evaluateJavascript(
                            WebsiteNotificationManager.buildNotificationShimJs(effectiveNotif),
                            null
                        )
                    }
                }
            }
        },
        onNotificationPermissionRequested = { tabId, webView, reqId, isIncognito ->
            val authoritativeUrl = webView.url
            permissionManager.handleWebsiteNotificationPermissionRequest(
                tabId = tabId,
                rawOrigin = authoritativeUrl,
                isIncognito = isIncognito,
                globalNotificationsEnabled = preferences.value.websiteNotificationsEnabled
            ) { resolvedState ->
                val jsState = when (resolvedState) {
                    PermissionState.ALLOW -> "granted"
                    PermissionState.BLOCK -> "denied"
                    PermissionState.ASK -> "default"
                }
                webView.evaluateJavascript(
                    "if(window.__auraResolveNotificationPermission){window.__auraResolveNotificationPermission('$reqId','$jsState');}",
                    null
                )
            }
        },
        onWebsiteNotificationPosted = { tabId, webView, title, body, targetUrl, isIncognito ->
            val authoritativeUrl = webView.url
            val siteName = webView.title?.takeIf { it.isNotBlank() }
                ?: OriginNormalizer.extractDisplayHost(authoritativeUrl.orEmpty())
            viewModelScope.launch {
                notificationManager.postWebsiteNotification(
                    rawOrigin = authoritativeUrl,
                    websiteName = siteName,
                    title = title,
                    body = body,
                    rawTargetUrl = targetUrl,
                    tabId = tabId,
                    isIncognito = isIncognito,
                    preferences = preferences.value
                )
            }
        },
        onGoogleOAuthDetected = { tabId, oauthUrl, parentUrl, isFromPopup ->
            val preferredSite = WebAuthDetector.resolvePreferredCustomTabSiteUrl(oauthUrl, parentUrl)
            val isYouTube = WebAuthDetector.isYouTubeSignIn(oauthUrl, parentUrl)
            val displayHost = OriginNormalizer.extractDisplayHost(preferredSite).ifBlank {
                OriginNormalizer.extractDisplayHost(oauthUrl)
            }
            _pendingGoogleOAuthPrompt.value = PendingGoogleOAuthPrompt(
                tabId = tabId,
                oauthUrl = oauthUrl,
                parentUrl = parentUrl,
                preferredSiteUrl = preferredSite,
                siteDisplayHost = displayHost,
                isYouTube = isYouTube,
                isFromPopup = isFromPopup
            )
        },
        onOAuthCallbackRedirect = { _, callbackUri ->
            handleOAuthCallbackUri(callbackUri)
        },
        onJsDialogRequested = { dialog ->
            cancelPendingJsDialog()
            _pendingJsDialog.value = dialog
        },
        onHttpAuthError = { _, _, statusCode ->
            when (statusCode) {
                401 -> showMessage("Authentication required (HTTP 401). Please sign in again.")
                403 -> showMessage("Access denied by website (HTTP 403).")
                in 500..599 -> showMessage("Website server error (HTTP $statusCode). Please retry.")
            }
        },
        onTabSwitchedCallback = { previousTabId ->
            permissionManager.onTabSwitched(previousTabId)
        },
        onTabClosedCallback = { tabId ->
            permissionManager.onTabClosed(tabId)
        },
        onIncognitoSessionEnded = {
            permissionRepository.clearIncognitoPermissions()
        }
    )

    val tabs: StateFlow<List<BrowserTab>> = tabManager.tabs
    val activeTabId: StateFlow<String?> = tabManager.activeTabId
    val activePopupWindow: StateFlow<ActivePopupWindow?> = tabManager.activePopupWindow

    private val _pendingGoogleOAuthPrompt = MutableStateFlow<PendingGoogleOAuthPrompt?>(null)
    val pendingGoogleOAuthPrompt: StateFlow<PendingGoogleOAuthPrompt?> = _pendingGoogleOAuthPrompt.asStateFlow()

    private val _pendingJsDialog = MutableStateFlow<PendingJsDialog?>(null)
    val pendingJsDialog: StateFlow<PendingJsDialog?> = _pendingJsDialog.asStateFlow()

    val activeTab: StateFlow<BrowserTab?> = combine(tabs, activeTabId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val preferences: StateFlow<BrowserPreferences> = settingsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), BrowserPreferences())

    val historyList: StateFlow<List<HistoryEntity>> = historyRepo.allHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val recentHistory: StateFlow<List<HistoryEntity>> = historyRepo.recentHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val bookmarks: StateFlow<List<BookmarkEntity>> = bookmarkRepo.allBookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val downloads: StateFlow<List<DownloadEntity>> = downloadManager.allDownloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val closedTabs: StateFlow<List<ClosedTabEntity>> = database.closedTabDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val isCurrentUrlBookmarked: StateFlow<Boolean> = combine(activeTab, bookmarks) { tab, list ->
        val url = tab?.url.orEmpty()
        url.isNotBlank() && list.any { it.url == url }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    // Website Permissions & Notification Center StateFlows
    val activePermissionPrompt: StateFlow<PendingPermissionPrompt?> = permissionManager.activePrompt
    val androidPermissionStatus: StateFlow<AndroidPermissionStatus> = permissionManager.androidStatus

    val allWebsitePermissions: StateFlow<List<WebsitePermissionEntity>> = permissionRepository.allPersistentPermissions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val incognitoWebsitePermissions: StateFlow<List<WebsitePermissionEntity>> = permissionRepository.incognitoPermissions

    val websiteNotifications: StateFlow<List<WebsiteNotificationEntity>> = notificationManager.allNotifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val unreadNotificationCount: StateFlow<Int> = notificationManager.unreadCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    val webNotificationCapabilities: WebNotificationCapabilities = notificationManager.inspectCapabilities()

    private val _isSiteSettingsSheetOpen = MutableStateFlow(false)
    val isSiteSettingsSheetOpen: StateFlow<Boolean> = _isSiteSettingsSheetOpen.asStateFlow()

    private val _activeSitePermissions = MutableStateFlow<Map<WebsitePermissionType, PermissionState>>(emptyMap())
    val activeSitePermissions: StateFlow<Map<WebsitePermissionType, PermissionState>> = _activeSitePermissions.asStateFlow()

    private val _currentDestination = MutableStateFlow<AuraDestination>(AuraDestination.Home)
    val currentDestination: StateFlow<AuraDestination> = _currentDestination.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _cloudSyncError = MutableStateFlow<String?>(null)
    val cloudSyncError: StateFlow<String?> = _cloudSyncError.asStateFlow()

    private val _isFindInPageVisible = MutableStateFlow(false)
    val isFindInPageVisible: StateFlow<Boolean> = _isFindInPageVisible.asStateFlow()

    // Aura AI Assistant State (Search Grounding, Maps Grounding, Image Analyzer, Deep Think)
    private val _isAiSheetOpen = MutableStateFlow(false)
    val isAiSheetOpen: StateFlow<Boolean> = _isAiSheetOpen.asStateFlow()

    private val _selectedAiMode = MutableStateFlow(AuraAiMode.WEB_SEARCH)
    val selectedAiMode: StateFlow<AuraAiMode> = _selectedAiMode.asStateFlow()

    private val _aiUiState = MutableStateFlow<AuraAiUiState>(AuraAiUiState.Idle)
    val aiUiState: StateFlow<AuraAiUiState> = _aiUiState.asStateFlow()

    private val _selectedAiImage = MutableStateFlow<Bitmap?>(null)
    val selectedAiImage: StateFlow<Bitmap?> = _selectedAiImage.asStateFlow()

    init {
        viewModelScope.launch {
            permissionRepository.cleanupSessionAndExpiredOnStartup()
        }
        observePreferencesForWebViews()
        startCloudSyncListeners()
    }

    private fun observePreferencesForWebViews() {
        viewModelScope.launch {
            var sessionRestored = false
            settingsRepo.preferencesFlow.collect { prefs ->
                tabManager.updatePreferences(prefs)
                if (!sessionRestored) {
                    sessionRestored = true
                    if (prefs.restoreSessionOnStart && prefs.savedSessionUrls.isNotEmpty()) {
                        tabManager.restoreNormalSession(prefs.savedSessionUrls)
                    }
                }
            }
        }
    }

    private fun startCloudSyncListeners() {
        if (currentUserId.isBlank()) return

        viewModelScope.launch {
            cloudSync.observeBookmarks()
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val root = firestoreError ?: error
                    _cloudSyncError.value = root.message ?: "Bookmark sync unavailable"
                }
                .collect { items ->
                    _cloudSyncError.value = null
                    bookmarkRepo.mergeFromCloud(items)
                }
        }

        viewModelScope.launch {
            cloudSync.observeHistory()
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val root = firestoreError ?: error
                    _cloudSyncError.value = root.message ?: "History sync unavailable"
                }
                .collect { items ->
                    _cloudSyncError.value = null
                    historyRepo.mergeFromCloud(items)
                }
        }

        viewModelScope.launch {
            cloudSync.observePreferences()
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val root = firestoreError ?: error
                    _cloudSyncError.value = root.message ?: "Settings sync unavailable"
                }
                .collect { cloudPrefs ->
                    if (cloudPrefs != null) {
                        val (engine, theme, bg) = cloudPrefs.toResolvedEnums()
                        settingsRepo.applyCloudPreferences(
                            searchEngine = engine,
                            themeMode = theme,
                            homeBackground = bg,
                            httpsOnly = cloudPrefs.httpsOnly,
                            blockThirdPartyCookies = cloudPrefs.blockThirdPartyCookies,
                            desktopModeDefault = cloudPrefs.desktopModeDefault
                        )
                    }
                }
        }
    }

    fun registerFileChooserHandler(
        handler: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Boolean)?
    ) {
        fileChooserLauncher = handler
    }

    fun getOrCreateWebView(tabId: String): WebView? = tabManager.getOrCreateWebView(tabId)

    fun navigateTo(destination: AuraDestination) {
        _isFindInPageVisible.value = false
        _currentDestination.value = destination
        if (destination is AuraDestination.Library && destination.initialSection == LibrarySection.DOWNLOADS) {
            refreshDownloads()
        }
    }

    fun returnToMainView() {
        val tab = tabManager.getActiveTab()
        _currentDestination.value = if (tab != null && !tab.isHomePage && tab.url.isNotBlank()) {
            AuraDestination.Browser
        } else {
            AuraDestination.Home
        }
    }

    fun submitQueryOrUrl(rawInput: String, openInNewTab: Boolean = false) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        val prefs = preferences.value
        val resolvedUrl = SearchUrlResolver.resolveInput(
            rawInput = trimmed,
            engine = prefs.searchEngine,
            preferHttps = prefs.httpsOnly
        )
        if (openInNewTab) {
            val isIncog = tabManager.getActiveTab()?.isIncognito == true
            tabManager.createTab(initialUrl = resolvedUrl, isIncognito = isIncog, switchToNewTab = true)
        } else {
            val active = tabManager.getActiveTab() ?: tabManager.createTab()
            tabManager.loadUrlInTab(active.id, resolvedUrl)
        }
        _currentDestination.value = AuraDestination.Browser
    }

    fun openUrl(url: String, inNewTab: Boolean = false) {
        val resolved = SearchUrlResolver.resolveInput(
            rawInput = url,
            engine = preferences.value.searchEngine,
            preferHttps = preferences.value.httpsOnly
        )
        if (inNewTab) {
            val isIncog = tabManager.getActiveTab()?.isIncognito == true
            tabManager.createTab(initialUrl = resolved, isIncognito = isIncog, switchToNewTab = true)
        } else {
            val active = tabManager.getActiveTab() ?: tabManager.createTab()
            tabManager.loadUrlInTab(active.id, resolved)
        }
        _currentDestination.value = AuraDestination.Browser
    }

    fun openNewTab(isIncognito: Boolean = false) {
        tabManager.createTab(initialUrl = null, isIncognito = isIncognito, switchToNewTab = true)
        _currentDestination.value = AuraDestination.Home
    }

    fun selectTab(tabId: String) {
        tabManager.selectTab(tabId)
        val tab = tabManager.getActiveTab()
        _currentDestination.value = if (tab != null && !tab.isHomePage && tab.url.isNotBlank()) {
            AuraDestination.Browser
        } else {
            AuraDestination.Home
        }
    }

    fun closeTab(tabId: String) {
        tabManager.closeTab(tabId)
    }

    fun closeAllTabs(incognitoMode: Boolean) {
        tabManager.closeAllTabs(incognitoMode)
        showMessage(if (incognitoMode) "All Incognito tabs closed and session cleared" else "All normal tabs closed")
    }

    fun goHomeInActiveTab() {
        val active = tabManager.getActiveTab() ?: return
        tabManager.setTabHomePage(active.id)
        _currentDestination.value = AuraDestination.Home
    }

    fun goBack(): Boolean {
        val active = tabManager.getActiveTab() ?: return false
        return if (tabManager.goBack(active.id)) {
            true
        } else if (!active.isHomePage) {
            tabManager.setTabHomePage(active.id)
            _currentDestination.value = AuraDestination.Home
            true
        } else {
            false
        }
    }

    fun goForward() {
        val active = tabManager.getActiveTab() ?: return
        tabManager.goForward(active.id)
    }

    fun reloadOrStop() {
        val active = tabManager.getActiveTab() ?: return
        if (active.isLoading) {
            tabManager.stopLoading(active.id)
        } else {
            tabManager.reload(active.id)
        }
    }

    fun toggleDesktopMode() {
        val active = tabManager.getActiveTab() ?: return
        tabManager.toggleDesktopMode(active.id)
        val next = !active.isDesktopMode
        showMessage(if (next) "Desktop site enabled" else "Mobile site enabled")
    }

    fun toggleFindInPage(show: Boolean) {
        _isFindInPageVisible.value = show
        if (!show) {
            tabManager.getActiveTab()?.let { tabManager.clearFind(it.id) }
        }
    }

    fun updateFindQuery(query: String) {
        tabManager.getActiveTab()?.let { tabManager.findInPage(it.id, query) }
    }

    fun findNextMatch(forward: Boolean) {
        tabManager.getActiveTab()?.let { tabManager.findNext(it.id, forward) }
    }

    fun resolveSslError(proceed: Boolean) {
        val active = tabManager.getActiveTab() ?: return
        tabManager.resolveSslError(active.id, proceed)
    }

    // Bookmarks
    fun toggleCurrentPageBookmark() {
        val active = tabManager.getActiveTab() ?: return
        if (active.isHomePage || active.url.isBlank()) return
        viewModelScope.launch {
            val added = bookmarkRepo.toggleBookmark(active.title, active.url)
            showMessage(if (added) "Bookmarked \"${active.title.take(28)}\"" else "Removed from bookmarks")
        }
    }

    fun saveCustomBookmark(title: String, url: String, folder: String) {
        viewModelScope.launch {
            val resolvedUrl = SearchUrlResolver.resolveInput(url, preferences.value.searchEngine, preferences.value.httpsOnly)
            bookmarkRepo.addOrUpdateBookmark(title, resolvedUrl, folder)
            showMessage("Bookmark saved")
        }
    }

    fun deleteBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch {
            bookmarkRepo.deleteBookmark(bookmark)
            showMessage("Bookmark deleted")
        }
    }

    // History
    fun deleteHistoryEntry(entry: HistoryEntity) {
        viewModelScope.launch {
            historyRepo.deleteEntry(entry)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            historyRepo.clearAll()
            showMessage("Browsing history cleared")
        }
    }

    // Closed Tabs
    fun restoreClosedTab(closedTab: ClosedTabEntity) {
        viewModelScope.launch {
            database.closedTabDao().deleteById(closedTab.id)
            tabManager.createTab(initialUrl = closedTab.url, isIncognito = false, switchToNewTab = true)
            _currentDestination.value = AuraDestination.Browser
        }
    }

    fun restoreLatestClosedTab() {
        viewModelScope.launch {
            val latest = database.closedTabDao().getLatest()
            if (latest != null) {
                restoreClosedTab(latest)
                showMessage("Restored \"${latest.title.take(28)}\"")
            } else {
                showMessage("No recently closed tabs to restore")
            }
        }
    }

    fun clearClosedTabs() {
        viewModelScope.launch {
            database.closedTabDao().clearAll()
            showMessage("Recently closed tabs cleared")
        }
    }

    // Downloads
    fun refreshDownloads() {
        viewModelScope.launch {
            downloadManager.refreshDownloadStatuses(downloads.value)
        }
    }

    fun openSystemDownloads() {
        if (!downloadManager.openSystemDownloads()) {
            showMessage("Unable to open system Downloads folder")
        }
    }

    fun deleteDownload(item: DownloadEntity) {
        viewModelScope.launch {
            downloadManager.deleteRecord(item)
            showMessage("Download removed")
        }
    }

    // Privacy & Settings
    fun clearBrowsingData(options: ClearDataOptions) {
        viewModelScope.launch {
            PrivacyManager.clearBrowsingData(appContext, tabManager.allWebViews(), options)
            if (options.clearHistory) {
                historyRepo.clearAll()
            }
            if (options.clearClosedTabs) {
                database.closedTabDao().clearAll()
            }
            showMessage("Selected browsing data cleared")
        }
    }

    fun updateSearchEngine(engine: SearchEngineType) {
        viewModelScope.launch {
            settingsRepo.setSearchEngine(engine)
            syncPrefsToCloud()
        }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            settingsRepo.setThemeMode(mode)
            syncPrefsToCloud()
        }
    }

    fun updateHomeBackground(bg: HomeBackground) {
        viewModelScope.launch {
            settingsRepo.setHomeBackground(bg)
            syncPrefsToCloud()
        }
    }

    fun updateHttpsOnly(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setHttpsOnly(enabled)
            syncPrefsToCloud()
        }
    }

    fun updateBlockThirdPartyCookies(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setBlockThirdPartyCookies(enabled)
            syncPrefsToCloud()
        }
    }

    fun updateAcceptCookies(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setAcceptCookies(enabled)
        }
    }

    fun updateDesktopModeDefault(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setDesktopModeDefault(enabled)
            syncPrefsToCloud()
        }
    }

    fun updateRestoreSession(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setRestoreSessionOnStart(enabled)
        }
    }

    fun updateShowShortcuts(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setShowShortcutsOnHome(enabled)
        }
    }

    fun updateShowBookmarksOnHome(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setShowBookmarksOnHome(enabled)
        }
    }

    fun updateDownloadSubfolder(subfolder: String) {
        viewModelScope.launch {
            settingsRepo.setDownloadSubfolder(subfolder.trim().ifBlank { "Downloads/AuraBrowser" })
        }
    }

    private suspend fun syncPrefsToCloud() {
        val latest = settingsRepo.preferencesFlow.first()
        cloudSync.savePreferences(latest)
    }

    // Aura AI Assistant Controls
    fun openAiSheet(mode: AuraAiMode = AuraAiMode.WEB_SEARCH) {
        _selectedAiMode.value = mode
        _isAiSheetOpen.value = true
    }

    fun closeAiSheet() {
        _isAiSheetOpen.value = false
    }

    fun selectAiMode(mode: AuraAiMode) {
        _selectedAiMode.value = mode
        _aiUiState.value = AuraAiUiState.Idle
    }

    fun setAiImage(bitmap: Bitmap?) {
        _selectedAiImage.value = bitmap
    }

    fun captureActivePageForVisualLens() {
        val shot = tabManager.captureCurrentTabScreenshot()
        if (shot != null) {
            _selectedAiImage.value = shot
            _selectedAiMode.value = AuraAiMode.VISUAL_LENS
            _isAiSheetOpen.value = true
        } else {
            showMessage("Open a webpage first to capture it for Visual Lens")
        }
    }

    fun runAiQuery(prompt: String) {
        val trimmed = prompt.trim()
        val mode = _selectedAiMode.value
        if (mode != AuraAiMode.VISUAL_LENS && trimmed.isEmpty()) return

        viewModelScope.launch {
            _aiUiState.value = AuraAiUiState.Loading
            try {
                when (mode) {
                    AuraAiMode.WEB_SEARCH -> {
                        val (text, sources) = aiService.runSearchGroundedQuery(trimmed) { partial, partialSources ->
                            _aiUiState.value = AuraAiUiState.Streaming(partial, partialSources)
                        }
                        if (text.isNotBlank()) {
                            _aiUiState.value = AuraAiUiState.Success(text, sources)
                        } else {
                            _aiUiState.value = AuraAiUiState.Error("No search answer returned. Please try again.")
                        }
                    }

                    AuraAiMode.MAPS_PLACES -> {
                        val (text, sources) = aiService.runMapsGroundedQuery(trimmed) { partial, partialSources ->
                            _aiUiState.value = AuraAiUiState.Streaming(partial, partialSources)
                        }
                        if (text.isNotBlank()) {
                            _aiUiState.value = AuraAiUiState.Success(text, sources)
                        } else {
                            _aiUiState.value = AuraAiUiState.Error("No Maps results returned. Try adding a city or area name.")
                        }
                    }

                    AuraAiMode.VISUAL_LENS -> {
                        val bitmap = _selectedAiImage.value
                        if (bitmap == null) {
                            _aiUiState.value = AuraAiUiState.Error("Select a photo or capture the current webpage first.")
                            return@launch
                        }
                        val text = aiService.analyzeImage(bitmap, trimmed) { partial ->
                            _aiUiState.value = AuraAiUiState.Streaming(partial)
                        }
                        if (text.isNotBlank()) {
                            _aiUiState.value = AuraAiUiState.Success(text)
                        } else {
                            _aiUiState.value = AuraAiUiState.Error("Could not analyze this image. Please try another photo.")
                        }
                    }

                    AuraAiMode.DEEP_THINK -> {
                        val pageCtx = activeTab.value?.takeIf { !it.isHomePage && it.url.isNotBlank() }
                            ?.let { "${it.title} (${it.url})" }
                        val text = aiService.runDeepThinkingQuery(trimmed, pageCtx) { partial ->
                            _aiUiState.value = AuraAiUiState.Streaming(partial)
                        }
                        if (text.isNotBlank()) {
                            _aiUiState.value = AuraAiUiState.Success(text)
                        } else {
                            _aiUiState.value = AuraAiUiState.Error("Deep Think returned an empty response.")
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI query timed out", e)
                _aiUiState.value = AuraAiUiState.Error("Request timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI query failed", e)
                _aiUiState.value = AuraAiUiState.Error(e.localizedMessage ?: "AI request failed.")
            }
        }
    }

    // =========================================================================
    // Website Permissions & Android Runtime Permissions Management
    // =========================================================================

    fun registerAndroidPermissionRequester(
        requester: ((List<String>, (Map<String, Boolean>) -> Unit) -> Unit)?
    ) {
        androidPermissionRequester = requester
    }

    fun refreshAndroidPermissionStatus() {
        permissionManager.refreshAndroidPermissionStatus()
    }

    fun submitPermissionDecision(promptId: String, decision: PermissionDecision) {
        permissionManager.onUserDecision(promptId, decision)
        refreshActiveSitePermissions()
    }

    fun requestAndroidPermissionsManually(permissions: List<String>) {
        if (permissions.isEmpty()) return
        val requester = androidPermissionRequester
        if (requester != null) {
            requester(permissions) { _ ->
                permissionManager.refreshAndroidPermissionStatus()
            }
        } else {
            openAndroidAppSettings()
        }
    }

    fun openAndroidAppSettings() {
        if (!androidPermissionChecker.openAppSettings()) {
            showMessage("Unable to open Android app permission settings")
        }
    }

    fun openSiteSettingsSheet() {
        val tab = tabManager.getActiveTab() ?: return
        if (tab.isHomePage || tab.url.isBlank()) {
            showMessage("Open a website first to view site permissions")
            return
        }
        refreshActiveSitePermissions()
        _isSiteSettingsSheetOpen.value = true
    }

    fun closeSiteSettingsSheet() {
        _isSiteSettingsSheetOpen.value = false
    }

    private fun refreshActiveSitePermissions() {
        val tab = tabManager.getActiveTab() ?: return
        if (tab.isHomePage || tab.url.isBlank()) return
        viewModelScope.launch {
            _activeSitePermissions.value = permissionRepository.getEffectiveSitePermissions(
                rawOrigin = tab.url,
                tabId = tab.id,
                isIncognito = tab.isIncognito
            )
        }
    }

    fun setSitePermission(
        origin: String,
        type: WebsitePermissionType,
        state: PermissionState,
        isIncognito: Boolean = false
    ) {
        viewModelScope.launch {
            if (type.requiresSecureOrigin && state == PermissionState.ALLOW && !OriginNormalizer.isSecureOrigin(origin)) {
                showMessage("${type.displayName} requires a secure HTTPS connection")
                return@launch
            }
            val active = tabManager.getActiveTab()
            permissionRepository.setPermissionState(
                rawOrigin = origin,
                type = type,
                state = state,
                tabId = active?.id,
                isIncognito = isIncognito
            )
            val updated = permissionRepository.getEffectiveSitePermissions(
                rawOrigin = origin,
                tabId = active?.id.orEmpty(),
                isIncognito = isIncognito
            )
            if (active != null && !active.isHomePage && OriginNormalizer.isSameOrigin(active.url, origin)) {
                _activeSitePermissions.value = updated
            }
            val requiresReload = type == WebsitePermissionType.JAVASCRIPT || type == WebsitePermissionType.IMAGES
            withContext(Dispatchers.Main) {
                tabManager.applySitePermissionsForOrigin(
                    origin = origin,
                    permissions = updated,
                    reloadMatchingTabs = requiresReload
                )
            }
            if (state == PermissionState.ALLOW) {
                val missingOs = androidPermissionChecker.missingPermissionsFor(listOf(type))
                if (missingOs.isNotEmpty()) {
                    showMessage("Also grant Android ${type.displayName} permission in System Settings or when prompted")
                }
            }
        }
    }

    fun resetSitePermissions(origin: String, isIncognito: Boolean = false) {
        viewModelScope.launch {
            permissionRepository.resetOrigin(origin, isIncognito)
            val active = tabManager.getActiveTab()
            val updated = permissionRepository.getEffectiveSitePermissions(
                rawOrigin = origin,
                tabId = active?.id.orEmpty(),
                isIncognito = isIncognito
            )
            if (active != null && !active.isHomePage && OriginNormalizer.isSameOrigin(active.url, origin)) {
                _activeSitePermissions.value = updated
            }
            withContext(Dispatchers.Main) {
                tabManager.applySitePermissionsForOrigin(origin, updated, reloadMatchingTabs = false)
            }
            showMessage("Permissions reset for ${OriginNormalizer.extractDisplayHost(origin)}")
        }
    }

    fun blockAllSitePermissions(origin: String, isIncognito: Boolean = false) {
        viewModelScope.launch {
            permissionRepository.blockAllForOrigin(origin, isIncognito)
            val active = tabManager.getActiveTab()
            val updated = permissionRepository.getEffectiveSitePermissions(
                rawOrigin = origin,
                tabId = active?.id.orEmpty(),
                isIncognito = isIncognito
            )
            if (active != null && !active.isHomePage && OriginNormalizer.isSameOrigin(active.url, origin)) {
                _activeSitePermissions.value = updated
            }
            withContext(Dispatchers.Main) {
                tabManager.applySitePermissionsForOrigin(origin, updated, reloadMatchingTabs = true)
            }
            showMessage("Blocked all permissions for ${OriginNormalizer.extractDisplayHost(origin)}")
        }
    }

    fun clearSiteCookies(origin: String) {
        PrivacyManager.clearSiteCookiesForOrigin(origin)
        showMessage("Cookies cleared for ${OriginNormalizer.extractDisplayHost(origin)}")
    }

    fun clearSiteData(origin: String) {
        PrivacyManager.clearSiteDataForOrigin(origin)
        PrivacyManager.clearSiteCookiesForOrigin(origin)
        showMessage("Site data cleared for ${OriginNormalizer.extractDisplayHost(origin)}")
    }

    fun resetAllWebsitePermissions() {
        viewModelScope.launch {
            permissionRepository.resetAllPersistentPermissions()
            refreshActiveSitePermissions()
            showMessage("All website permissions reset to defaults")
        }
    }

    // =========================================================================
    // Website Notification Center & Notification Settings
    // =========================================================================

    fun openNotificationTargetUrl(url: String?, notificationId: Long? = null) {
        if (notificationId != null) {
            viewModelScope.launch {
                notificationManager.markAsRead(notificationId)
            }
        }
        if (url.isNullOrBlank() || !OriginNormalizer.isSafeNavigationUrl(url)) {
            showMessage("Blocked unsafe notification link")
            return
        }
        openUrl(url, inNewTab = false)
    }

    fun markNotificationRead(id: Long) {
        viewModelScope.launch {
            notificationManager.markAsRead(id)
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            notificationManager.markAllAsRead()
            showMessage("All notifications marked as read")
        }
    }

    fun deleteNotification(id: Long) {
        viewModelScope.launch {
            notificationManager.deleteNotification(id)
        }
    }

    fun clearAllNotifications() {
        viewModelScope.launch {
            notificationManager.clearAllNotifications()
            showMessage("Notification history cleared")
        }
    }

    fun updateWebsiteNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setWebsiteNotificationsEnabled(enabled)
            notificationManager.ensureNotificationChannel(preferences.value.copy(websiteNotificationsEnabled = enabled))
        }
    }

    fun updateNotificationSoundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setNotificationSoundEnabled(enabled)
            notificationManager.ensureNotificationChannel(preferences.value.copy(notificationSoundEnabled = enabled))
        }
    }

    fun updateNotificationVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setNotificationVibrationEnabled(enabled)
            notificationManager.ensureNotificationChannel(preferences.value.copy(notificationVibrationEnabled = enabled))
        }
    }

    fun updateNotificationLockScreenVisibility(visibility: NotificationLockScreenVisibility) {
        viewModelScope.launch {
            settingsRepo.setNotificationLockScreenVisibility(visibility)
            notificationManager.ensureNotificationChannel(
                preferences.value.copy(notificationLockScreenVisibility = visibility)
            )
        }
    }

    fun openNotificationChannelSettings() {
        if (!notificationManager.openChannelSettings()) {
            showMessage("Unable to open Android notification channel settings")
        }
    }

    // =========================================================================
    // Website Auth, Chrome Custom Tabs, Popup Windows & JS Dialogs
    // =========================================================================

    fun openUrlInCustomTab(launcherContext: Context, rawUrl: String) {
        val result = CustomTabAuthLauncher.launchSecureTab(launcherContext, rawUrl)
        result.onFailure { err ->
            showMessage(err.localizedMessage ?: "Unable to open Chrome Custom Tab")
        }
    }

    fun openActiveTabInCustomTab(launcherContext: Context) {
        val url = activeTab.value?.url?.takeIf { it.isNotBlank() && !activeTab.value!!.isHomePage }
        if (url == null) {
            showMessage("Open a website first to launch it in a Chrome Custom Tab")
            return
        }
        openUrlInCustomTab(launcherContext, url)
    }

    fun openGoogleOAuthInCustomTab(launcherContext: Context, openWebsiteRoot: Boolean) {
        val prompt = _pendingGoogleOAuthPrompt.value ?: return
        _pendingGoogleOAuthPrompt.value = null
        val target = if (openWebsiteRoot) prompt.preferredSiteUrl else prompt.oauthUrl
        openUrlInCustomTab(launcherContext, target)
    }

    fun dismissGoogleOAuthPrompt() {
        _pendingGoogleOAuthPrompt.value = null
    }

    fun closeActivePopup() {
        tabManager.closeActivePopup()
    }

    fun navigateBackInPopup(): Boolean = tabManager.navigateBackInPopup()

    fun resolveJsDialog(confirmed: Boolean, promptValue: String? = null) {
        val dialog = _pendingJsDialog.value ?: return
        _pendingJsDialog.value = null
        when (dialog) {
            is PendingJsDialog.Alert -> if (confirmed) dialog.result.confirm() else dialog.result.cancel()
            is PendingJsDialog.Confirm -> if (confirmed) dialog.result.confirm() else dialog.result.cancel()
            is PendingJsDialog.Prompt -> {
                if (confirmed) {
                    dialog.result.confirm(promptValue.orEmpty())
                } else {
                    dialog.result.cancel()
                }
            }
        }
    }

    private fun cancelPendingJsDialog() {
        val existing = _pendingJsDialog.value ?: return
        _pendingJsDialog.value = null
        try {
            when (existing) {
                is PendingJsDialog.Alert -> existing.result.cancel()
                is PendingJsDialog.Confirm -> existing.result.cancel()
                is PendingJsDialog.Prompt -> existing.result.cancel()
            }
        } catch (_: Exception) {
        }
    }

    fun handleOAuthCallbackUri(callbackUri: Uri) {
        when (val result = oauthPkceManager.validateCallback(callbackUri)) {
            is OAuthCallbackResult.Success -> {
                showMessage("Authentication callback verified securely.")
                val returnUrl = result.returnPageUrl
                if (!returnUrl.isNullOrBlank() && OriginNormalizer.isSafeNavigationUrl(returnUrl)) {
                    openUrl(returnUrl, inNewTab = false)
                }
            }

            is OAuthCallbackResult.Failure -> {
                showMessage(result.userMessage)
            }
        }
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun consumeMessage() {
        _snackbarMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        cancelPendingJsDialog()
        permissionManager.revokeAllPending()
        tabManager.destroyAll()
    }
}
