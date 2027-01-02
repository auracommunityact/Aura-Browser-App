package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.adblock.AdBlockerUiState
import com.example.adblock.BlockCategory
import com.example.adblock.DnsProviderPreset
import com.example.adblock.DnsValidationResult
import com.example.adblock.PrivateDnsMode
import com.example.adblock.VeyraPrivateDnsController
import com.example.bookmarks.BookmarkRepository
import com.example.browser.CustomTabAuthLauncher
import com.example.browser.GeckoEngineInfo
import com.example.browser.GeckoRuntimeProvider
import com.example.browser.OAuthCallbackResult
import com.example.browser.OAuthPkceManager
import com.example.browser.PasskeyCapabilityReport
import com.example.browser.WebAuthnSecurityPolicy
import com.example.database.AuraDatabase
import com.example.database.BookmarkEntity
import com.example.database.ClosedTabEntity
import com.example.database.DownloadEntity
import com.example.database.HistoryEntity
import com.example.database.WebsiteNotificationEntity
import com.example.database.WebsitePermissionEntity
import com.example.downloads.AndroidNetworkPolicyChecker
import com.example.downloads.ApkInspectionResult
import com.example.downloads.ApkInstallEvent
import com.example.downloads.ApkInstallResultReceiver
import com.example.downloads.AuraDownloadManager
import com.example.downloads.DownloadFormatter
import com.example.downloads.DownloadManagerRepository
import com.example.downloads.DownloadProgressSnapshot
import com.example.downloads.IncomingDownloadRequest
import com.example.downloads.PendingDownloadConfirmation
import com.example.downloads.VeyraApkInstaller
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconManager
import com.example.favicons.FaviconState
import com.example.favicons.HttpUrlConnectionFaviconFetcher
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
import com.example.ghost.GhostDownloadEntry
import com.example.ghost.GhostDownloadVault
import com.example.ghost.GhostModeController
import com.example.ghost.GhostSecurityConfig
import com.example.ghost.GhostSelfDestructDuration
import com.example.ghost.GhostSessionSnapshot
import com.example.ghost.GhostShieldState
import com.example.ghost.VeyraSecurityAuthManager
import com.example.privacy.ClearDataOptions
import com.example.privacy.PrivacyManager
import com.example.privatestorage.PrivateStorageFolder
import com.example.privatestorage.PrivateStorageRepository
import com.example.privatestorage.PrivateStorageUsageSummary
import com.example.privatestorage.PrivateVaultNode
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.FileProvider
import com.example.browser.WebAuthDiagnostics
import java.io.File
import com.example.network.ConnectionStatus
import com.example.network.HttpConnectivityProbeExecutor
import com.example.network.NetworkSnapshot
import com.example.network.PreconnectAndPrefetchManager
import com.example.network.RealConnectivityMonitor
import com.example.search.RecentSearchesStore
import com.example.search.SearchEngineType
import com.example.search.SearchManager
import com.example.search.SearchResolutionResult
import com.example.search.SearchSubmissionGuard
import com.example.search.SearchUrlResolver
import com.example.security.SafeBrowsingChecker
import com.example.permissions.SiteControllerState
import com.example.permissions.SitePermissionCategory
import com.example.permissions.SiteRulesStore
import com.example.settings.AccentPreset
import com.example.settings.BrowserPreferences
import com.example.settings.BrowserPreferencesRepository
import com.example.settings.HomeShortcut
import com.example.settings.HomeWallpaper
import com.example.settings.NotificationLockScreenVisibility
import com.example.settings.SafeBrowsingLevel
import com.example.settings.StartupBehavior
import com.example.settings.ThemeMode
import com.example.settings.ToolbarShortcutAction
import com.example.shortcuts.PwaInstallEligibility
import com.example.shortcuts.ShortcutIconRenderer
import com.example.shortcuts.ShortcutKind
import com.example.shortcuts.ShortcutPinOutcome
import com.example.shortcuts.ShortcutPinResultReceiver
import com.example.shortcuts.ShortcutSheetUiState
import com.example.shortcuts.VeyraShortcutManager
import com.example.shortcuts.WebAppManifestInspector
import com.example.tabs.ActivePopupWindow
import com.example.tabs.BrowserTab
import com.example.tabs.PendingFileUploadRequest
import com.example.tabs.PendingGeckoPrompt
import com.example.tabs.PendingGoogleOAuthPrompt
import com.example.tabs.TabManager
import com.example.tabs.TabSessionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

class BrowserViewModel(
    private val appContext: Context
) : ViewModel() {

    private val database = AuraDatabase.getInstance(appContext)
    private val historyRepo = HistoryRepository(database.historyDao())
    private val bookmarkRepo = BookmarkRepository(database.bookmarkDao())
    private val downloadManager = AuraDownloadManager(appContext, database.downloadDao())
    private val settingsRepo = BrowserPreferencesRepository(appContext)
    private val tabSessionRepo = TabSessionRepository(
        context = appContext,
        dao = database.tabSessionDao()
    )
    val faviconManager = FaviconManager(appContext, viewModelScope)
    val oauthPkceManager = OAuthPkceManager()
    private val shortcutManager = VeyraShortcutManager(appContext)
    private val shortcutIconFetcher = HttpUrlConnectionFaviconFetcher()
    private val manifestInspector = WebAppManifestInspector(shortcutIconFetcher)
    private var shortcutInspectionJob: Job? = null

    val privateDnsController = VeyraPrivateDnsController(
        appContext = appContext,
        settingsRepo = settingsRepo,
        scope = viewModelScope,
        onStatusFeedback = { msg -> showMessage(msg) }
    )
    val adBlockerUiState: StateFlow<AdBlockerUiState> = privateDnsController.uiState

    val preconnectManager = PreconnectAndPrefetchManager(
        context = appContext,
        scope = viewModelScope
    )

    val connectivityMonitor: RealConnectivityMonitor = RealConnectivityMonitor(
        context = appContext,
        scope = viewModelScope,
        onVerifiedOnlineRestored = {
            viewModelScope.launch(Dispatchers.Main) {
                val reloaded = tabManager.reloadActiveFailedTabOnConnectivityRestored()
                if (reloaded) {
                    showMessage("Connection verified — reloading page automatically")
                }
            }
        }
    )
    val networkSnapshot: StateFlow<NetworkSnapshot> = connectivityMonitor.snapshot

    val securityAuthManager = VeyraSecurityAuthManager(appContext)
    val privateStorageRepo: PrivateStorageRepository = PrivateStorageRepository.getInstance(appContext)
    val savedPasswordsRepo: com.example.passwords.SavedPasswordsRepository =
        com.example.passwords.SavedPasswordsRepository.getInstance(appContext)
    val ghostDownloadVault = GhostDownloadVault(appContext)

    private val androidPermissionChecker = AndroidPermissionChecker(appContext)
    val permissionRepository = WebsitePermissionRepository(database.websitePermissionDao())
    val notificationManager = WebsiteNotificationManager(
        context = appContext,
        notificationDao = database.websiteNotificationDao(),
        permissionRepository = permissionRepository,
        androidChecker = androidPermissionChecker
    )

    private var fileUploadLauncher: ((PendingFileUploadRequest) -> Boolean)? = null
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

    val tabManager: TabManager = TabManager(
        context = appContext,
        onVisitRecorded = { title, url ->
            viewModelScope.launch(Dispatchers.IO) {
                val cachedIcon = faviconManager.getCachedSourceUrl(url)
                historyRepo.recordVisit(
                    url = url,
                    title = title,
                    isIncognito = false,
                    faviconUrl = cachedIcon
                )
                faviconManager.requestFavicon(
                    siteUrl = url,
                    preferredIconUrl = cachedIcon,
                    forceRefresh = false
                ) { domainKey, resolvedUrl ->
                    if (!resolvedUrl.isNullOrBlank()) {
                        persistResolvedFavicon(domainKey, resolvedUrl)
                    }
                }
            }
        },
        onClosedTabSaved = { title, url ->
            viewModelScope.launch(Dispatchers.IO) {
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
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepo.saveNormalSessionUrls(normalUrls)
            }
        },
        onSessionSnapshotChanged = { snapshot, immediate ->
            if (immediate) {
                tabSessionRepo.flushAsync(snapshot, wasCleanExit = false)
            } else {
                tabSessionRepo.scheduleSave(snapshot)
            }
        },
        onTabSessionStateCaptured = { tabId, serializedState, isIncognito ->
            tabSessionRepo.saveTabSessionStateAsync(
                tabId = tabId,
                rawSessionStateJson = serializedState,
                isIncognito = isIncognito
            )
        },
        readSavedTabSessionState = { tabId, storedPath ->
            tabSessionRepo.readTabSessionState(tabId, storedPath)
        },
        onTabStateDeleted = { tabId ->
            tabSessionRepo.deleteTabStateAsync(tabId)
        },
        onTabPreviewCaptured = { tabId, bitmap, isIncognito, isSensitive, onSaved ->
            tabSessionRepo.saveTabPreviewAsync(
                tabId = tabId,
                bitmap = bitmap,
                isIncognito = isIncognito,
                isSensitive = isSensitive,
                onSaved = onSaved
            )
        },
        readTabPreviewTimestamp = { tabId ->
            tabSessionRepo.getPreviewTimestamp(tabId)
        },
        isWindowFlagSecureProvider = {
            isPrivateModeActive.value
        },
        onDownloadRequested = { tabId, request ->
            val pageOrigin = tabs.value.firstOrNull { it.id == tabId }?.url?.ifBlank { request.url } ?: request.url
            val guessedFileName = DownloadFormatter.resolveSafeFileName(
                url = request.url,
                contentDisposition = request.contentDisposition,
                mimeType = request.mimeType,
                suggestedFileName = request.suggestedFileName
            )
            if (preferences.value.askBeforeDownload) {
                permissionManager.handleAutoDownloadRequest(
                    tabId = tabId,
                    rawOrigin = pageOrigin,
                    fileName = guessedFileName,
                    isIncognito = request.isIncognito
                ) { allowed ->
                    if (allowed) {
                        initiateDownloadWithChecks(request)
                    } else {
                        runCatching { request.geckoBodyStream?.close() }
                    }
                }
            } else {
                initiateDownloadWithChecks(request)
            }
        },
        onFileUploadRequested = { request ->
            fileUploadLauncher?.invoke(request) ?: run {
                request.onFilesSelected(null)
                false
            }
        },
        onGeckoAndroidPermissionsRequest = { permissions, callback ->
            permissionManager.handleGeckoAndroidPermissionsRequest(permissions, callback)
        },
        onGeckoContentPermissionRequest = { tabId, perm, isIncognito ->
            val prefs = preferences.value
            permissionManager.handleGeckoContentPermissionRequest(
                tabId = tabId,
                perm = perm,
                isIncognito = isIncognito,
                globalNotificationsEnabled = prefs.websiteNotificationsEnabled,
                autoplayAllowed = prefs.autoplayAllowed
            )
        },
        onGeckoMediaPermissionRequest = { tabId, uri, video, audio, callback, isIncognito ->
            permissionManager.handleGeckoMediaPermissionRequest(
                tabId = tabId,
                uri = uri,
                video = video,
                audio = audio,
                callback = callback,
                isIncognito = isIncognito
            )
        },
        onOriginNavigated = { tabId, oldOrigin, newOrigin ->
            permissionManager.onTabNavigated(tabId, oldOrigin, newOrigin)
        },
        onOAuthCallbackRedirect = { _, callbackUri ->
            handleOAuthCallbackUri(callbackUri)
        },
        onPromptRequested = { prompt ->
            dismissPendingGeckoPrompt()
            _pendingGeckoPrompt.value = prompt
        },
        onTabSwitchedCallback = { previousTabId ->
            permissionManager.onTabSwitched(previousTabId)
        },
        onTabClosedCallback = { tabId ->
            permissionManager.onTabClosed(tabId)
        },
        onIncognitoSessionEnded = {
            ghostController.onAllGhostTabsClosed()
        },
        onFaviconDiscovered = { pageUrl, iconUrl ->
            faviconManager.registerGeckoViewIcon(pageUrl, iconUrl) { domainKey, resolvedUrl ->
                persistResolvedFavicon(domainKey, resolvedUrl)
            }
        },
        evaluateNavigationRequest = { requestUrl, currentPageUrl ->
            privateDnsController.evaluateNavigationRequest(requestUrl, currentPageUrl)
        },
        evaluateSafeBrowsing = { requestUrl ->
            SafeBrowsingChecker.evaluatePreNavigation(
                rawUrl = requestUrl,
                blocklistEngine = privateDnsController.blocklistEngine
            )
        },
        onContentBlocked = { uri, antiTracking, safeBrowsing ->
            privateDnsController.onGeckoContentBlocked(uri, antiTracking, safeBrowsing)
        },
        onLoadErrorObserved = { _, error ->
            if (error.category.isRecoverableNetworkError) {
                connectivityMonitor.triggerVerificationProbe("page_load_error")
            }
        },
        onGeckoRuntimeReady = {
            privateDnsController.onGeckoRuntimeReady()
            val runtime = com.example.browser.GeckoRuntimeProvider.getRuntimeOrNull()
            com.example.ui.pcmode.GeckoPcModeBridge.syncWithRuntime(
                runtime = runtime,
                enabled = com.example.settings.PcModeStore.isPcModeEnabled(appContext)
            )
            com.example.reader.GeckoReaderBridge.ensureInstalled(runtime)
        }
    )

    val tabs: StateFlow<List<BrowserTab>> = tabManager.tabs
    val activeTabId: StateFlow<String?> = tabManager.activeTabId
    val activePopupWindow: StateFlow<ActivePopupWindow?> = tabManager.activePopupWindow
    val activeWebContextMenu: StateFlow<com.example.tabs.WebContextMenuRequest?> = tabManager.activeWebContextMenu
    val faviconStates: StateFlow<Map<String, FaviconState>> = faviconManager.states

    fun dismissWebContextMenu() {
        tabManager.dismissWebContextMenu()
    }

    fun setProtectedSplitTabId(tabId: String?) {
        tabManager.setProtectedSplitTabId(tabId)
    }

    private val _pendingGoogleOAuthPrompt = MutableStateFlow<PendingGoogleOAuthPrompt?>(null)
    val pendingGoogleOAuthPrompt: StateFlow<PendingGoogleOAuthPrompt?> = _pendingGoogleOAuthPrompt.asStateFlow()

    private val _pendingGeckoPrompt = MutableStateFlow<PendingGeckoPrompt?>(null)
    val pendingGeckoPrompt: StateFlow<PendingGeckoPrompt?> = _pendingGeckoPrompt.asStateFlow()

    private val _shortcutSheetState = MutableStateFlow(ShortcutSheetUiState())
    val shortcutSheetState: StateFlow<ShortcutSheetUiState> = _shortcutSheetState.asStateFlow()

    private val _readingModeState = MutableStateFlow<com.example.reader.ReadingModeUiState>(
        com.example.reader.ReadingModeUiState.Inactive
    )
    val readingModeState: StateFlow<com.example.reader.ReadingModeUiState> = _readingModeState.asStateFlow()
    private var readingModeJob: kotlinx.coroutines.Job? = null

    val activeTab: StateFlow<BrowserTab?> = combine(tabs, activeTabId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val isPrivateModeActive: StateFlow<Boolean> = activeTab
        .map { it?.isIncognito == true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val incognitoTabCount: StateFlow<Int> = tabs
        .map { list -> list.count { it.isIncognito } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    val ghostController: GhostModeController = GhostModeController(
        context = appContext,
        scope = viewModelScope,
        authManager = securityAuthManager,
        downloadVault = ghostDownloadVault,
        privateStorageRepo = privateStorageRepo,
        privateDnsController = privateDnsController,
        onCloseAllGhostTabs = { tabManager.closeAllTabs(incognitoMode = true) },
        onClearIncognitoPermissions = { permissionRepository.clearIncognitoPermissions() },
        onNavigateToNormalHome = {
            val active = tabManager.getActiveTab()
            if (active != null && active.isIncognito) {
                tabManager.switchToBrowsingMode(isIncognito = false)
            }
            _currentDestination.value = AuraDestination.Home
        },
        onStatusFeedback = { msg -> showMessage(msg) }
    )

    val ghostSession: StateFlow<GhostSessionSnapshot> = ghostController.session
    val ghostShield: StateFlow<GhostShieldState> = ghostController.shield
    val ghostSecurityConfig: StateFlow<GhostSecurityConfig> = securityAuthManager.config
    val isPrivateStorageUnlocked: StateFlow<Boolean> = securityAuthManager.isPrivateStorageUnlocked
    val isSavedPasswordsUnlocked: StateFlow<Boolean> = securityAuthManager.isSavedPasswordsUnlocked
    val savedPasswordEntries: StateFlow<List<com.example.passwords.SavedPasswordEntry>> = savedPasswordsRepo.entries
    val savedPasswordCount: StateFlow<Int> = savedPasswordsRepo.entryCount
    val privateStorageNodes: StateFlow<Map<String, PrivateVaultNode>> = privateStorageRepo.nodes
    val privateStorageUsage: StateFlow<PrivateStorageUsageSummary> = privateStorageRepo.usageSummary

    private val _preferencesLoaded = MutableStateFlow(false)
    val preferencesLoaded: StateFlow<Boolean> = _preferencesLoaded.asStateFlow()

    val preferences: StateFlow<BrowserPreferences> = settingsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), BrowserPreferences())

    private val recentSearchesStore = RecentSearchesStore(appContext)
    val recentSearches: StateFlow<List<String>> = recentSearchesStore.recentSearches

    val historyList: StateFlow<List<HistoryEntity>> = historyRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val recentHistory: StateFlow<List<HistoryEntity>> = historyRepo.observeRecent(10)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val bookmarks: StateFlow<List<BookmarkEntity>> = bookmarkRepo.observeBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val downloads: StateFlow<List<DownloadEntity>> = downloadManager.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val downloadProgress: StateFlow<Map<Long, DownloadProgressSnapshot>> = downloadManager.liveProgress

    private val _pendingDownloadConfirmation = MutableStateFlow<PendingDownloadConfirmation?>(null)
    val pendingDownloadConfirmation: StateFlow<PendingDownloadConfirmation?> =
        _pendingDownloadConfirmation.asStateFlow()

    private val _pendingApkInspection = MutableStateFlow<ApkInspectionResult?>(null)
    val pendingApkInspection: StateFlow<ApkInspectionResult?> = _pendingApkInspection.asStateFlow()

    private val _isLaunchingApkInstaller = MutableStateFlow(false)
    val isLaunchingApkInstaller: StateFlow<Boolean> = _isLaunchingApkInstaller.asStateFlow()

    private val _highlightedDownloadId = MutableStateFlow<Long?>(null)
    val highlightedDownloadId: StateFlow<Long?> = _highlightedDownloadId.asStateFlow()

    private val _shouldPromptNotificationPermission = MutableStateFlow(false)
    val shouldPromptNotificationPermission: StateFlow<Boolean> = _shouldPromptNotificationPermission.asStateFlow()

    val closedTabs: StateFlow<List<ClosedTabEntity>> = database.closedTabDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val isCurrentUrlBookmarked: StateFlow<Boolean> = combine(activeTab, bookmarks) { tab, list ->
        val url = tab?.url.orEmpty()
        url.isNotBlank() && list.any { it.url == url }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val activePermissionPrompt: StateFlow<PendingPermissionPrompt?> = permissionManager.activePrompt
    val androidPermissionStatus: StateFlow<AndroidPermissionStatus> = permissionManager.androidStatus

    val allWebsitePermissions: StateFlow<List<WebsitePermissionEntity>> = permissionRepository.allPersistentPermissions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val websiteNotifications: StateFlow<List<WebsiteNotificationEntity>> = notificationManager.allNotifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val unreadNotificationCount: StateFlow<Int> = notificationManager.unreadCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    val webNotificationCapabilities: WebNotificationCapabilities = notificationManager.inspectCapabilities()

    val siteRulesStore = SiteRulesStore(
        context = appContext,
        scope = viewModelScope
    )
    val siteControllerState: StateFlow<SiteControllerState> = siteRulesStore.state

    private val _focusedSiteHostname = MutableStateFlow<String?>(null)
    val focusedSiteHostname: StateFlow<String?> = _focusedSiteHostname.asStateFlow()

    private val _isSiteSettingsSheetOpen = MutableStateFlow(false)
    val isSiteSettingsSheetOpen: StateFlow<Boolean> = _isSiteSettingsSheetOpen.asStateFlow()

    private val _activeSitePermissions = MutableStateFlow<Map<WebsitePermissionType, PermissionState>>(emptyMap())
    val activeSitePermissions: StateFlow<Map<WebsitePermissionType, PermissionState>> = _activeSitePermissions.asStateFlow()

    private val _currentDestination = MutableStateFlow<AuraDestination>(AuraDestination.Home)
    val currentDestination: StateFlow<AuraDestination> = _currentDestination.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _isFindInPageVisible = MutableStateFlow(false)
    val isFindInPageVisible: StateFlow<Boolean> = _isFindInPageVisible.asStateFlow()

    val activeTabScrollY: StateFlow<Int> = tabManager.activeTabScrollY
    val findMatchState: StateFlow<Pair<Int, Int>> = tabManager.findMatchState

    private val searchSubmissionGuard = SearchSubmissionGuard()
    private val _isSearchSubmitting = MutableStateFlow(false)
    val isSearchSubmitting: StateFlow<Boolean> = _isSearchSubmitting.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    init {
        tabManager.setSiteRuleLookup { url, isIncognito ->
            siteRulesStore.getRule(url, isIncognito)
        }
        GeckoRuntimeProvider.registerWebNotificationBridge(
            object : GeckoRuntimeProvider.WebNotificationBridge {
                override fun onShow(notification: org.mozilla.geckoview.WebNotification) {
                    val authoritativeOrigin = notification.source
                    val isPrivate = notification.privateBrowsing
                    val handle = object : com.example.notifications.LiveWebNotificationHandle {
                        override fun notifyShown() {
                            viewModelScope.launch(Dispatchers.Main) {
                                runCatching { notification.show() }
                            }
                        }

                        override fun notifyClicked() {
                            viewModelScope.launch(Dispatchers.Main) {
                                runCatching { notification.click() }
                            }
                        }

                        override fun notifyDismissed() {
                            viewModelScope.launch(Dispatchers.Main) {
                                runCatching { notification.dismiss() }
                            }
                        }
                    }
                    viewModelScope.launch {
                        val active = tabManager.getActiveTab()
                        notificationManager.postWebsiteNotification(
                            rawOrigin = authoritativeOrigin,
                            websiteName = OriginNormalizer.extractDisplayHost(authoritativeOrigin),
                            title = notification.title.orEmpty(),
                            body = notification.text.orEmpty(),
                            rawTargetUrl = authoritativeOrigin,
                            tabId = active?.id.orEmpty(),
                            isIncognito = isPrivate,
                            preferences = preferences.value,
                            rawTag = notification.tag,
                            rawIconUrl = notification.imageUrl,
                            liveHandle = handle
                        )
                    }
                }

                override fun onClose(notification: org.mozilla.geckoview.WebNotification) {
                    notificationManager.onEngineNotificationClosed(
                        rawOrigin = notification.source,
                        rawTag = notification.tag
                    )
                    runCatching { notification.dismiss() }
                }
            }
        )
        viewModelScope.launch {
            permissionRepository.cleanupSessionAndExpiredOnStartup()
            downloadManager.recoverInterruptedDownloads()
        }
        viewModelScope.launch {
            ApkInstallResultReceiver.events.collect { event ->
                _isLaunchingApkInstaller.value = false
                when (event) {
                    is ApkInstallEvent.Success ->
                        showMessage("Installed ${event.fileName} successfully")
                    is ApkInstallEvent.Cancelled ->
                        showMessage("Installation of ${event.fileName} was cancelled")
                    is ApkInstallEvent.Failed ->
                        showMessage("Install failed: ${event.reason}")
                }
            }
        }
        viewModelScope.launch {
            GeckoRuntimeProvider.webAuthnActivityDelegate.userFeedbackEvents.collect { feedback ->
                if (feedback.message.isNotBlank()) {
                    showMessage(feedback.message)
                }
            }
        }
        viewModelScope.launch {
            ShortcutPinResultReceiver.events.collect { pinned ->
                when (pinned.kind) {
                    ShortcutKind.INSTALLED_WEB_APP ->
                        showMessage("\"${pinned.label}\" installed to Home Screen")
                    ShortcutKind.HOME_SCREEN_SHORTCUT ->
                        showMessage("Shortcut \"${pinned.label}\" added to Home Screen")
                }
            }
        }
        connectivityMonitor.start()
        observePreferencesForEngine()
        observeFaviconsForHomeData()
        observeIncognitoColorSchemeSync()
        observeGhostModeTelemetry()
    }

    private fun observeGhostModeTelemetry() {
        privateDnsController.onRequestBlockedObserver = { domain, category ->
            if (isPrivateModeActive.value) {
                ghostController.recordRealGhostBlockedRequest(domain, category)
            }
        }
        viewModelScope.launch {
            activeTab.collect { tab ->
                if (tab != null && tab.isIncognito) {
                    ghostController.updateActiveSiteHost(tab.url)
                }
            }
        }
    }

    private fun observeIncognitoColorSchemeSync() {
        viewModelScope.launch {
            combine(preferences, isPrivateModeActive) { prefs, isPrivate ->
                prefs.themeMode to isPrivate
            }.collect { (themeMode, isPrivate) ->
                GeckoRuntimeProvider.applyPreferredColorScheme(
                    themeMode = themeMode,
                    isIncognitoActive = isPrivate
                )
            }
        }
    }

    private fun observeFaviconsForHomeData() {
        viewModelScope.launch {
            combine(preferences, recentHistory, bookmarks) { prefs, recent, savedBookmarks ->
                val urls = LinkedHashSet<String>()
                val preferred = HashMap<String, String?>()
                prefs.customShortcuts.forEach { shortcut ->
                    urls.add(shortcut.url)
                    if (!shortcut.faviconUrl.isNullOrBlank()) {
                        preferred[shortcut.url] = shortcut.faviconUrl
                    }
                }
                recent.forEach { entry ->
                    urls.add(entry.url)
                    if (!entry.faviconUrl.isNullOrBlank()) {
                        preferred[entry.url] = entry.faviconUrl
                    }
                }
                savedBookmarks.take(12).forEach { bm ->
                    urls.add(bm.url)
                    if (!bm.faviconUrl.isNullOrBlank()) {
                        preferred[bm.url] = bm.faviconUrl
                    }
                }
                urls to preferred
            }.collect { (urls, preferred) ->
                if (urls.isNotEmpty()) {
                    faviconManager.prefetchForUrls(urls, preferred)
                }
            }
        }
    }

    private fun persistResolvedFavicon(domainKey: String, resolvedIconUrl: String) {
        viewModelScope.launch(Dispatchers.IO) {
            historyRepo.updateFaviconForDomain(domainKey, resolvedIconUrl)
            withContext(Dispatchers.Main) {
                tabManager.updateTabFavicon(pageUrl = "https://$domainKey", iconUrl = resolvedIconUrl)
            }
            val currentShortcuts = preferences.value.customShortcuts
            var updatedAny = false
            val nextShortcuts = currentShortcuts.map { shortcut ->
                if (FaviconDomainKey.normalize(shortcut.url) == domainKey && shortcut.faviconUrl != resolvedIconUrl) {
                    updatedAny = true
                    shortcut.copy(faviconUrl = resolvedIconUrl)
                } else {
                    shortcut
                }
            }
            if (updatedAny) {
                settingsRepo.saveCustomShortcuts(nextShortcuts)
            }
        }
    }

    private fun observePreferencesForEngine() {
        viewModelScope.launch {
            var startupApplied = false
            settingsRepo.preferencesFlow.collect { prefs ->
                _preferencesLoaded.value = true
                DownloadManagerRepository.updateCachedPreferences(prefs)
                privateDnsController.onPreferencesUpdated(
                    config = prefs.privateDnsConfig,
                    whitelist = prefs.adBlockWhitelist,
                    persistedStats = prefs.persistedProtectionStats
                )
                tabManager.updatePreferences(prefs)
                if (!startupApplied) {
                    startupApplied = true
                    when (prefs.startupBehavior) {
                        StartupBehavior.RESTORE_LAST_SESSION -> {
                            val restored = tabSessionRepo.loadSessionOnStartup(
                                legacyFallbackUrls = prefs.savedSessionUrls
                            )
                            val restoredActive = tabManager.restorePersistedSession(restored)
                            if (restoredActive != null &&
                                _currentDestination.value == AuraDestination.Home &&
                                !restoredActive.isHomePage &&
                                (restoredActive.url.isNotBlank() || restoredActive.lastValidUrl.isNotBlank())
                            ) {
                                _currentDestination.value = AuraDestination.Browser
                            }
                        }
                        StartupBehavior.OPEN_HOMEPAGE -> {
                            tabManager.markPersistenceReady()
                            if (prefs.defaultHomepageUrl.isNotBlank()) {
                                openUrl(prefs.defaultHomepageUrl, inNewTab = false)
                            }
                        }
                        StartupBehavior.OPEN_HOME -> {
                            tabManager.markPersistenceReady()
                        }
                    }
                }
            }
        }
    }

    fun getEngineInfo(): GeckoEngineInfo = GeckoRuntimeProvider.getEngineInfo(preferences.value)

    fun getPasskeyCapabilities(): PasskeyCapabilityReport {
        return WebAuthnSecurityPolicy.inspectCapabilities(
            context = appContext,
            httpsOnlyEnabled = preferences.value.httpsOnly,
            activityDelegateBound = GeckoRuntimeProvider.webAuthnActivityDelegate.isBoundToActivity
        )
    }

    fun openSystemAutofillSettings() {
        if (!WebAuthnSecurityPolicy.openSystemAutofillAndPasskeySettings(appContext)) {
            showMessage("Open Android Settings → Passwords & accounts to manage passkey providers")
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            settingsRepo.setOnboardingCompleted(true)
        }
    }

    fun registerFileUploadHandler(handler: ((PendingFileUploadRequest) -> Boolean)?) {
        fileUploadLauncher = handler
    }

    fun getOrCreateGeckoSession(tabId: String): GeckoSession? = tabManager.getOrCreateSession(tabId)

    fun attachGeckoView(tabId: String, geckoView: GeckoView) {
        tabManager.attachSessionToView(tabId, geckoView)
    }

    fun detachGeckoView(geckoView: GeckoView) {
        tabManager.detachGeckoView(geckoView)
    }

    fun registerActiveGeckoView(geckoView: GeckoView?) {
        tabManager.registerActiveGeckoView(geckoView)
    }

    fun clearSearchError() {
        _searchError.value = null
    }

    private var pendingSettingsCategoryId: String? = null

    fun navigateTo(destination: AuraDestination) {
        if (destination == AuraDestination.Tabs && _currentDestination.value == AuraDestination.Browser) {
            tabManager.captureActiveTabPreviewNow(force = true)
        }
        _isFindInPageVisible.value = false
        _currentDestination.value = destination
    }

    fun openSettingsCategory(categoryId: String) {
        pendingSettingsCategoryId = categoryId
        navigateTo(AuraDestination.Settings)
    }

    fun consumePendingSettingsCategoryId(): String? {
        val next = pendingSettingsCategoryId
        pendingSettingsCategoryId = null
        return next
    }

    fun returnToMainView() {
        val tab = tabManager.getActiveTab()
        _currentDestination.value = if (tab != null && !tab.isHomePage && tab.url.isNotBlank()) {
            AuraDestination.Browser
        } else {
            AuraDestination.Home
        }
    }

    fun submitQueryOrUrl(rawInput: String, openInNewTab: Boolean = false): Boolean {
        val prefs = preferences.value
        val resolvedEngineConfig = SearchEngineType.resolveConfig(
            engine = prefs.searchEngine,
            customUrlTemplate = prefs.customSearchEngineUrl
        )
        val resolution = SearchManager.resolveSearchOrUrl(
            rawInput = rawInput,
            engineConfig = resolvedEngineConfig,
            preferHttps = prefs.httpsOnly
        )
        return when (resolution) {
            SearchResolutionResult.Empty -> {
                _searchError.value = "Enter a search term or website address"
                false
            }
            is SearchResolutionResult.Invalid -> {
                _searchError.value = resolution.userMessage
                showMessage(resolution.userMessage)
                false
            }
            is SearchResolutionResult.Resolved -> {
                if (!searchSubmissionGuard.tryAcquire(resolution.normalizedInput)) {
                    return false
                }
                _searchError.value = null
                _isSearchSubmitting.value = true
                try {
                    val currentActiveTab = tabManager.getActiveTab()
                    val activeIsIncognito = currentActiveTab?.isIncognito == true
                    // Async off-main-thread DNS prefetch + TCP preconnect for lower first-byte latency
                    preconnectManager.preconnectForUrl(
                        rawUrl = resolution.targetUrl,
                        isIncognito = activeIsIncognito
                    )
                    when (networkSnapshot.value.status) {
                        ConnectionStatus.OFFLINE -> {
                            connectivityMonitor.triggerVerificationProbe("navigation_while_offline")
                            showMessage("No internet connection — page will reload automatically once online.")
                        }
                        ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE -> {
                            connectivityMonitor.triggerVerificationProbe("navigation_captive_or_unstable")
                        }
                        ConnectionStatus.VERIFIED_ONLINE -> Unit
                    }
                    if (!activeIsIncognito && !resolution.isDirectUrl) {
                        viewModelScope.launch(Dispatchers.IO) {
                            recentSearchesStore.recordSearch(resolution.normalizedInput)
                        }
                    }
                    if (openInNewTab) {
                        val ghostId = if (activeIsIncognito) {
                            currentActiveTab?.ghostIdentityId ?: ghostController.getActiveGhostIdentity().id
                        } else null
                        val ghostCtx = if (activeIsIncognito) {
                            currentActiveTab?.ghostContextId ?: ghostController.getActiveGhostIdentity().contextId
                        } else null
                        tabManager.createTab(
                            initialUrl = resolution.targetUrl,
                            isIncognito = activeIsIncognito,
                            switchToNewTab = true,
                            ghostIdentityId = ghostId,
                            ghostContextId = ghostCtx
                        )
                    } else {
                        val active = currentActiveTab ?: tabManager.createTab()
                        tabManager.loadUrlInTab(active.id, resolution.targetUrl)
                    }
                    _currentDestination.value = AuraDestination.Browser
                    true
                } catch (e: Throwable) {
                    Log.e("VeyraBrowserVM", "Search submission failed safely", e)
                    WebAuthDiagnostics.logAuthError("BrowserVM", "Search submission error: ${e.javaClass.simpleName}")
                    val message = "Unable to start search right now. Please try again."
                    _searchError.value = message
                    showMessage(message)
                    false
                } finally {
                    _isSearchSubmitting.value = false
                    searchSubmissionGuard.release()
                }
            }
        }
    }

    fun openUrl(url: String, inNewTab: Boolean = false) {
        val resolution = SearchManager.resolveSearchOrUrl(
            rawInput = url,
            engine = preferences.value.searchEngine,
            preferHttps = preferences.value.httpsOnly
        )
        val resolved = when (resolution) {
            is SearchResolutionResult.Resolved -> resolution.targetUrl
            is SearchResolutionResult.Invalid -> {
                showMessage(resolution.userMessage)
                return
            }
            SearchResolutionResult.Empty -> return
        }
        try {
            val activeTabNow = tabManager.getActiveTab()
            val isPrivate = activeTabNow?.isIncognito == true
            preconnectManager.preconnectForUrl(rawUrl = resolved, isIncognito = isPrivate)
            if (inNewTab) {
                val ghostId = if (isPrivate) activeTabNow?.ghostIdentityId ?: ghostController.getActiveGhostIdentity().id else null
                val ghostCtx = if (isPrivate) activeTabNow?.ghostContextId ?: ghostController.getActiveGhostIdentity().contextId else null
                tabManager.createTab(
                    initialUrl = resolved,
                    isIncognito = isPrivate,
                    switchToNewTab = true,
                    ghostIdentityId = ghostId,
                    ghostContextId = ghostCtx
                )
            } else {
                val active = activeTabNow ?: tabManager.createTab()
                tabManager.loadUrlInTab(active.id, resolved)
            }
            _currentDestination.value = AuraDestination.Browser
        } catch (e: Throwable) {
            Log.e("VeyraBrowserVM", "openUrl failed safely", e)
            showMessage("Unable to open that link right now.")
        }
    }

    /**
     * Records a search query in local recent search history only when the active tab is not Incognito.
     */
    fun recordSearchHistory(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        if (tabManager.getActiveTab()?.isIncognito == true) return
        viewModelScope.launch(Dispatchers.IO) {
            recentSearchesStore.recordSearch(clean)
        }
    }

    /**
     * Loads a URL (such as the selected search engine's results page) inside the active GeckoView
     * tab session without leaving the current destination. Preserves cookies, auth state, and
     * Incognito isolation via TabManager.
     */
    fun loadUrlInActiveTabWithoutLeaving(url: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        try {
            val activeTabNow = tabManager.getActiveTab()
            val isPrivate = activeTabNow?.isIncognito == true
            preconnectManager.preconnectForUrl(rawUrl = clean, isIncognito = isPrivate)
            val targetTab = activeTabNow ?: tabManager.createTab(isIncognito = isPrivate)
            tabManager.loadUrlInTab(targetTab.id, clean)
        } catch (e: Throwable) {
            Log.e("VeyraBrowserVM", "loadUrlInActiveTabWithoutLeaving failed safely", e)
            showMessage("Unable to load search results right now.")
        }
    }

    fun retryActivePageWithConnectivityCheck() {
        connectivityMonitor.triggerVerificationProbe("user_retry")
        val active = tabManager.getActiveTab() ?: return
        tabManager.reload(active.id)
    }

    fun openCaptivePortalLogin() {
        val portalUrl = networkSnapshot.value.captivePortalUrl
            ?: HttpConnectivityProbeExecutor.DEFAULT_CAPTIVE_LOGIN_URL
        val active = tabManager.getActiveTab() ?: tabManager.createTab()
        tabManager.loadUrlInTab(active.id, portalUrl)
        _currentDestination.value = AuraDestination.Browser
    }

    fun goBackToSafety() {
        val active = tabManager.getActiveTab()
        if (active == null) {
            _currentDestination.value = AuraDestination.Home
            return
        }
        val wentBack = tabManager.goBack(active.id)
        if (!wentBack) {
            tabManager.setTabHomePage(active.id)
            _currentDestination.value = AuraDestination.Home
        }
    }

    fun getActiveCookiePolicySummary(): String {
        val isPrivate = activeTab.value?.isIncognito == true
        return GeckoRuntimeProvider.getCookiePolicySummary(preferences.value, isPrivate)
    }

    fun openUrlInGhostMode(url: String) {
        val clean = url.trim()
        if (!OriginNormalizer.isSafeNavigationUrl(clean)) {
            showMessage("Blocked unsafe URL")
            return
        }
        val identity = ghostController.ensureGhostSessionStarted()
        tabManager.createTab(
            initialUrl = clean,
            isIncognito = true,
            switchToNewTab = true,
            ghostIdentityId = identity.id,
            ghostContextId = identity.contextId
        )
        _currentDestination.value = AuraDestination.Browser
    }

    fun openExternalLink(url: String) {
        openUrl(url, inNewTab = preferences.value.openLinksInNewTab)
    }

    fun openNewTab(isIncognito: Boolean = false) {
        if (isIncognito) {
            val identity = ghostController.ensureGhostSessionStarted()
            tabManager.createTab(
                initialUrl = null,
                isIncognito = true,
                switchToNewTab = true,
                ghostIdentityId = identity.id,
                ghostContextId = identity.contextId
            )
        } else {
            tabManager.createTab(initialUrl = null, isIncognito = false, switchToNewTab = true)
        }
        _currentDestination.value = AuraDestination.Home
    }

    /**
     * Spawns a new Ghost Mode tab in a brand-new isolated GeckoView session `contextId`,
     * enabling multiple independent accounts on the same website simultaneously.
     */
    fun openNewIsolatedGhostIdentityTab(customName: String? = null) {
        val identity = ghostController.createIsolatedGhostIdentity(customName)
        tabManager.createTab(
            initialUrl = null,
            isIncognito = true,
            switchToNewTab = true,
            ghostIdentityId = identity.id,
            ghostContextId = identity.contextId
        )
        _currentDestination.value = AuraDestination.Home
    }

    /**
     * Toggles VEYRA GHOST MODE (Private / Incognito) ON or OFF.
     * Preserves standard tabs when entering Ghost Mode and starts the Ghost session engine.
     */
    fun setPrivateIncognitoMode(enabled: Boolean) {
        val switched = if (enabled) {
            val identity = ghostController.ensureGhostSessionStarted()
            tabManager.switchToBrowsingMode(
                isIncognito = true,
                ghostIdentityId = identity.id,
                ghostContextId = identity.contextId
            )
        } else {
            tabManager.switchToBrowsingMode(isIncognito = false)
        }
        _currentDestination.value = if (!switched.isHomePage && switched.url.isNotBlank()) {
            AuraDestination.Browser
        } else {
            AuraDestination.Home
        }
        showMessage(
            if (enabled) {
                "VEYRA Ghost Mode active — isolated session, zero history"
            } else {
                "Switched back to Standard browsing"
            }
        )
    }

    fun togglePrivateIncognitoMode() {
        setPrivateIncognitoMode(enabled = !isPrivateModeActive.value)
    }

    /**
     * Closes all active Ghost Mode / Incognito tabs, destroys temporary cookies/downloads/keys,
     * and returns cleanly to standard browsing without touching VEYRA Private Storage.
     */
    fun endIncognitoSession() {
        siteRulesStore.clearIncognitoRules()
        val hadIncognito = tabs.value.any { it.isIncognito }
        if (hadIncognito || ghostSession.value.isActive) {
            ghostController.destroyActiveGhostSession(expiredByTimer = false)
        } else {
            tabManager.switchToBrowsingMode(isIncognito = false)
            _currentDestination.value = AuraDestination.Home
        }
    }

    /**
     * Emergency Ghost Panic: immediately wipes temporary Ghost tabs, contexts, downloads, and
     * ephemeral encryption keys while preserving permanent VEYRA Private Storage intact.
     */
    fun executeGhostPanic() {
        ghostController.executeGhostPanic()
    }

    fun openPrivateStorage() {
        privateStorageRepo.refreshFromDisk()
        securityAuthManager.checkPrivateStorageUnlocked()
        navigateTo(AuraDestination.PrivateStorage)
    }

    fun openSavedPasswords() {
        val unlocked = securityAuthManager.checkSavedPasswordsUnlocked()
        if (unlocked) {
            savedPasswordsRepo.loadUnlockedEntries()
        } else {
            savedPasswordsRepo.clearInMemoryCache()
        }
        navigateTo(AuraDestination.SavedPasswords)
    }

    fun unlockSavedPasswords() {
        securityAuthManager.markSavedPasswordsUnlocked()
        savedPasswordsRepo.loadUnlockedEntries()
            .onFailure { err ->
                showMessage(err.message ?: "Unable to decrypt saved passwords.")
            }
    }

    fun lockSavedPasswords() {
        securityAuthManager.lockSavedPasswords()
        savedPasswordsRepo.clearInMemoryCache()
    }

    fun setSavedPasswordsLockEnabled(enabled: Boolean) {
        securityAuthManager.updateConfig { it.copy(savedPasswordsLockEnabled = enabled) }
        if (enabled && !securityAuthManager.checkSavedPasswordsUnlocked()) {
            savedPasswordsRepo.clearInMemoryCache()
        } else if (!enabled) {
            savedPasswordsRepo.loadUnlockedEntries()
        }
        showMessage(
            if (enabled) "Biometric lock enabled for saved passwords"
            else "Biometric lock disabled for saved passwords"
        )
    }

    fun setPrivateBrowsingBiometricLockEnabled(enabled: Boolean) {
        ghostController.setBiometricLockEnabled(enabled)
        showMessage(
            if (enabled) "Biometric lock enabled for private browsing"
            else "Biometric lock disabled for private browsing"
        )
    }

    fun savePasswordEntry(entry: com.example.passwords.SavedPasswordEntry): Result<com.example.passwords.SavedPasswordEntry> {
        if (!securityAuthManager.checkSavedPasswordsUnlocked()) {
            return Result.failure(IllegalStateException("Unlock saved passwords first."))
        }
        return savedPasswordsRepo.addOrUpdate(entry)
    }

    fun deletePasswordEntry(entryId: String): Result<Unit> {
        if (!securityAuthManager.checkSavedPasswordsUnlocked()) {
            return Result.failure(IllegalStateException("Unlock saved passwords first."))
        }
        return savedPasswordsRepo.delete(entryId)
    }

    fun openGhostControlCenter() {
        navigateTo(AuraDestination.GhostControlCenter)
    }

    fun onAppEnteredBackground() {
        flushTabSessionNow(wasCleanExit = true)
        val hasGhostTabs = tabs.value.any { it.isIncognito }
        ghostController.onAppEnteredBackground(hasOpenGhostTabs = hasGhostTabs)
        if (!securityAuthManager.isSavedPasswordsUnlocked.value) {
            savedPasswordsRepo.clearInMemoryCache()
        }
    }

    fun flushTabSessionNow(wasCleanExit: Boolean = false) {
        if (!tabManager.isPersistenceReady()) return
        tabSessionRepo.flushAsync(
            snapshot = tabManager.exportNormalSessionSnapshot(),
            wasCleanExit = wasCleanExit
        )
    }

    fun onMemoryPressure(isCritical: Boolean) {
        tabSessionRepo.trimPreviewMemory(isCritical = isCritical)
        tabManager.onMemoryPressure(isCritical = isCritical)
        flushTabSessionNow(wasCleanExit = false)
    }

    fun lockGhostModeManually() {
        ghostController.lockGhostSessionManually()
    }

    fun unlockGhostMode() {
        ghostController.markGhostSessionUnlocked()
    }

    fun unlockPrivateStorage() {
        securityAuthManager.markPrivateStorageUnlocked()
        privateStorageRepo.refreshFromDisk()
    }

    fun lockPrivateStorage() {
        securityAuthManager.lockPrivateStorage()
    }

    fun setGhostSelfDestructDuration(duration: GhostSelfDestructDuration) {
        ghostController.setSelfDestructDuration(duration)
    }

    fun saveActiveWebpageToPrivateStorage() {
        val tab = tabManager.getActiveTab()
        if (tab == null || tab.isHomePage || tab.url.isBlank()) {
            showMessage("Open a webpage first to save it to VEYRA Private Storage")
            return
        }
        val targetUrl = tab.url
        val targetTitle = tab.title.ifBlank { SearchUrlResolver.extractHost(targetUrl) }
        showMessage("Encrypting webpage to VEYRA Private Storage...")
        viewModelScope.launch(Dispatchers.IO) {
            val fetchedHtml = runCatching {
                val client = okhttp3.OkHttpClient.Builder()
                    .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                val req = okhttp3.Request.Builder().url(targetUrl).get().build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string().orEmpty().take(2_500_000) else ""
                }
            }.getOrDefault("")
            val saved = privateStorageRepo.saveWebPageSnapshot(
                title = targetTitle,
                url = targetUrl,
                htmlContent = fetchedHtml
            )
            withContext(Dispatchers.Main) {
                saved.onSuccess { node ->
                    showMessage("Saved permanently in VEYRA Private Storage: ${node.displayName}")
                }.onFailure { err ->
                    showMessage("Could not save page: ${err.message ?: "Storage error"}")
                }
            }
        }
    }

    fun saveActiveBookmarkToPrivateStorage() {
        val tab = tabManager.getActiveTab()
        if (tab == null || tab.isHomePage || tab.url.isBlank()) {
            showMessage("Open a webpage first to save a private bookmark")
            return
        }
        viewModelScope.launch {
            val res = privateStorageRepo.savePrivateBookmark(
                title = tab.title.ifBlank { SearchUrlResolver.extractHost(tab.url) },
                url = tab.url
            )
            res.onSuccess { node ->
                showMessage("Private bookmark saved to VEYRA Private Storage: ${node.displayName}")
            }.onFailure { err ->
                showMessage("Could not save private bookmark: ${err.message ?: "Storage error"}")
            }
        }
    }

    fun promoteGhostDownloadToPrivateStorage(entry: GhostDownloadEntry) {
        viewModelScope.launch {
            ghostController.promoteGhostDownloadToPrivateStorage(entry)
        }
    }

    fun exportGhostDownloadToUri(entry: GhostDownloadEntry, destinationUri: Uri) {
        viewModelScope.launch {
            ghostController.exportGhostDownloadToUri(entry, destinationUri)
                .onSuccess {
                    showMessage("Exported Ghost download safely to selected destination")
                }
                .onFailure { err ->
                    showMessage("Export failed: ${err.message ?: "Write error"}")
                }
        }
    }

    fun saveNormalDownloadToPrivateStorage(download: DownloadEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val targetFolder = PrivateStorageFolder.suggestForMimeType(download.mimeType).folderId
                val stream = when {
                    download.localPath.isNotBlank() && File(download.localPath).exists() ->
                        File(download.localPath).inputStream()
                    download.destinationUri.isNotBlank() ->
                        appContext.contentResolver.openInputStream(Uri.parse(download.destinationUri))
                    else -> null
                } ?: error("Downloaded file is no longer available on disk")
                privateStorageRepo.importStream(
                    parentId = targetFolder,
                    displayName = download.fileName,
                    mimeType = download.mimeType,
                    inputStream = stream,
                    sourceOrigin = download.sourceHost
                ).getOrThrow()
            }
            withContext(Dispatchers.Main) {
                result.onSuccess { node ->
                    showMessage("Encrypted copy saved to VEYRA Private Storage: ${node.displayName}")
                }.onFailure { err ->
                    showMessage("Could not save to Private Storage: ${err.message ?: "Error"}")
                }
            }
        }
    }

    fun importUrisToPrivateStorage(uris: List<Uri>, targetFolderId: String) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            var importedCount = 0
            var lastError: String? = null
            for (uri in uris) {
                runCatching {
                    val (name, mime) = resolveUriNameAndMime(uri)
                    val destFolder = if (targetFolderId == PrivateStorageFolder.ROOT_DOCUMENT_ID) {
                        PrivateStorageFolder.suggestForMimeType(mime).folderId
                    } else {
                        targetFolderId
                    }
                    val stream = appContext.contentResolver.openInputStream(uri)
                        ?: error("Cannot read selected file")
                    privateStorageRepo.importStream(
                        parentId = destFolder,
                        displayName = name,
                        mimeType = mime,
                        inputStream = stream,
                        sourceOrigin = "Imported from device"
                    ).getOrThrow()
                    importedCount++
                }.onFailure { err ->
                    lastError = err.message
                }
            }
            withContext(Dispatchers.Main) {
                if (importedCount > 0) {
                    showMessage("Encrypted $importedCount file${if (importedCount == 1) "" else "s"} into VEYRA Private Storage")
                } else {
                    showMessage("Import failed: ${lastError ?: "Unable to read file"}")
                }
            }
        }
    }

    fun exportPrivateNodeToUri(documentId: String, destinationUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val out = appContext.contentResolver.openOutputStream(destinationUri)
                    ?: error("Cannot open destination for export")
                out.use { stream ->
                    privateStorageRepo.exportToStream(documentId, stream).getOrThrow()
                }
            }
            withContext(Dispatchers.Main) {
                result.onSuccess {
                    showMessage("Exported file safely to chosen device location")
                }.onFailure { err ->
                    showMessage("Export failed: ${err.message ?: "Write error"}")
                }
            }
        }
    }

    suspend fun prepareAuthorizedPrivateFileIntent(documentId: String, forShare: Boolean): Result<Intent> =
        withContext(Dispatchers.IO) {
            runCatching {
                val node = privateStorageRepo.getNode(documentId)
                    ?: error("Encrypted file not found")
                val plaintext = privateStorageRepo.decryptDocumentBytes(documentId).getOrThrow()
                val tmpDir = File(appContext.cacheDir, "veyra_private_share_tmp").apply { mkdirs() }
                val tmpFile = File(tmpDir, "${documentId.take(8)}_${node.displayName}")
                try {
                    tmpFile.writeBytes(plaintext)
                } finally {
                    plaintext.fill(0)
                }
                val uri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    tmpFile
                )
                if (forShare) {
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = node.mimeType
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        },
                        "Share ${node.displayName}"
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                } else {
                    Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, node.mimeType)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
            }
        }

    private fun resolveUriNameAndMime(uri: Uri): Pair<String, String> {
        val resolver = appContext.contentResolver
        val mime = resolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
        var name: String? = null
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = cursor.getString(idx)
                }
            }
        }
        val finalName = name?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "private_import_${System.currentTimeMillis()}"
        return finalName to mime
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
        showMessage(if (incognitoMode) "All Private / Incognito tabs closed and session cleared" else "All standard tabs closed")
    }

    fun reorderTabs(orderedIds: List<String>, isIncognito: Boolean) {
        tabManager.applyTabOrder(orderedIds = orderedIds, isIncognito = isIncognito)
    }

    fun getCachedTabPreview(tabId: String): android.graphics.Bitmap? =
        tabSessionRepo.getCachedTabPreview(tabId)

    suspend fun loadTabPreview(tabId: String): android.graphics.Bitmap? =
        tabSessionRepo.loadTabPreview(tabId)

    fun goHomeInActiveTab() {
        val active = tabManager.getActiveTab() ?: return
        val homepage = preferences.value.defaultHomepageUrl.trim()
        if (homepage.isNotBlank()) {
            openUrl(homepage, inNewTab = false)
        } else {
            tabManager.setTabHomePage(active.id)
            _currentDestination.value = AuraDestination.Home
        }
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
        tabManager.getActiveTab()?.let { tabManager.goForward(it.id) }
    }

    fun reloadOrStop() {
        val active = tabManager.getActiveTab() ?: return
        if (active.isLoading) tabManager.stopLoading(active.id) else tabManager.reload(active.id)
    }

    fun reloadActiveTabIfWeb() {
        val active = tabManager.getActiveTab() ?: return
        if (!active.isHomePage && active.url.isNotBlank()) {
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
        tabManager.getActiveTab()?.let { tabManager.resolveSslError(it.id, proceed) }
    }

    // Customizable Home Shortcuts
    fun addCustomShortcut(title: String, rawUrl: String) {
        val resolved = SearchUrlResolver.resolveInput(
            rawInput = rawUrl,
            engine = preferences.value.searchEngine,
            preferHttps = preferences.value.httpsOnly
        )
        val next = preferences.value.customShortcuts.toMutableList()
        if (next.none { it.url.equals(resolved, ignoreCase = true) }) {
            val cachedIcon = faviconManager.getCachedSourceUrl(resolved)
            next.add(
                HomeShortcut(
                    title = title.trim().ifBlank { SearchUrlResolver.extractHost(resolved) },
                    url = resolved,
                    faviconUrl = cachedIcon
                )
            )
            viewModelScope.launch {
                settingsRepo.saveCustomShortcuts(next)
                showMessage("Shortcut added to Start Page")
                faviconManager.requestFavicon(siteUrl = resolved, preferredIconUrl = cachedIcon) { domainKey, resolvedUrl ->
                    if (!resolvedUrl.isNullOrBlank()) {
                        persistResolvedFavicon(domainKey, resolvedUrl)
                    }
                }
            }
        }
    }

    fun removeCustomShortcut(shortcut: HomeShortcut) {
        val next = preferences.value.customShortcuts.filterNot { it.url == shortcut.url && it.title == shortcut.title }
        viewModelScope.launch {
            settingsRepo.saveCustomShortcuts(next)
            showMessage("Removed shortcut \"${shortcut.title}\"")
        }
    }

    fun editCustomShortcut(original: HomeShortcut, newTitle: String, newRawUrl: String) {
        val resolved = SearchUrlResolver.resolveInput(
            rawInput = newRawUrl,
            engine = preferences.value.searchEngine,
            preferHttps = preferences.value.httpsOnly
        )
        val cleanTitle = newTitle.trim().ifBlank { SearchUrlResolver.extractHost(resolved) }
        val next = preferences.value.customShortcuts.map { item ->
            if (item.url == original.url && item.title == original.title) {
                item.copy(
                    title = cleanTitle,
                    url = resolved,
                    faviconUrl = faviconManager.getCachedSourceUrl(resolved) ?: item.faviconUrl
                )
            } else {
                item
            }
        }
        viewModelScope.launch {
            settingsRepo.saveCustomShortcuts(next)
            showMessage("Updated shortcut \"$cleanTitle\"")
        }
    }

    fun closeMultipleTabs(tabIds: Set<String>) {
        if (tabIds.isEmpty()) return
        tabManager.closeMultipleTabs(tabIds)
        showMessage("Closed ${tabIds.size} tab${if (tabIds.size == 1) "" else "s"}")
    }

    fun downloadCurrentPage() {
        val active = tabManager.getActiveTab()
        if (active == null || active.isHomePage || active.url.isBlank()) {
            showMessage("Open a webpage first to download")
            return
        }
        val safeTitle = active.title
            .replace(Regex("[^a-zA-Z0-9._ -]"), "")
            .trim()
            .take(48)
            .ifBlank { SearchUrlResolver.extractHost(active.url).ifBlank { "page" } }
        val fileName = if (safeTitle.endsWith(".html", ignoreCase = true)) safeTitle else "$safeTitle.html"
        initiateDownloadWithChecks(
            IncomingDownloadRequest(
                url = active.url,
                suggestedFileName = fileName,
                mimeType = "text/html",
                isIncognito = active.isIncognito
            )
        )
    }

    fun updateShowHomeButton(show: Boolean) = viewModelScope.launch {
        settingsRepo.setShowHomeButton(show)
    }

    // Bookmarks
    fun toggleCurrentPageBookmark() {
        val active = tabManager.getActiveTab() ?: return
        if (active.isHomePage || active.url.isBlank()) return
        if (active.isIncognito) {
            showMessage("Bookmarks are not saved during Private browsing")
            return
        }
        viewModelScope.launch {
            val added = bookmarkRepo.toggleBookmark(url = active.url, title = active.title)
            showMessage(if (added) "Bookmarked \"${active.title.take(28)}\"" else "Removed from bookmarks")
        }
    }

    fun saveCustomBookmark(title: String, url: String, folder: String) {
        viewModelScope.launch {
            val resolvedUrl = SearchUrlResolver.resolveInput(url, preferences.value.searchEngine, preferences.value.httpsOnly)
            bookmarkRepo.addBookmark(url = resolvedUrl, title = title, folder = folder)
            showMessage("Bookmark saved")
        }
    }

    fun updateBookmark(id: Long, title: String, url: String, folder: String) {
        viewModelScope.launch {
            val resolvedUrl = SearchUrlResolver.resolveInput(url, preferences.value.searchEngine, preferences.value.httpsOnly)
            bookmarkRepo.updateBookmark(id = id, title = title, url = resolvedUrl, folder = folder)
            showMessage("Bookmark updated")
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
            historyRepo.deleteEntry(entry.id)
        }
    }

    fun recordRecentSearch(query: String) {
        val activeIsIncognito = tabManager.getActiveTab()?.isIncognito == true
        if (!activeIsIncognito) {
            recentSearchesStore.recordSearch(query)
        }
    }

    fun removeRecentSearch(query: String) {
        recentSearchesStore.removeSearch(query)
    }

    fun clearRecentSearches() {
        recentSearchesStore.clearAll()
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            historyRepo.clearAll()
            recentSearchesStore.clearAll()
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

    // Advanced Download Manager
    private fun initiateDownloadWithChecks(
        request: IncomingDownloadRequest,
        skipDuplicateCheck: Boolean = false,
        skipLargeFileCheck: Boolean = false,
        skipAskWhereToSave: Boolean = false
    ) {
        // STRICT GHOST MODE ISOLATION: route private downloads exclusively into the temporary
        // AES-256-GCM GhostDownloadVault — NEVER into Room's normal downloads table or public Downloads!
        if (request.isIncognito) {
            ghostController.enqueueGhostDownload(request)
            return
        }
        viewModelScope.launch {
            val prefs = preferences.value
            val resolvedName = DownloadFormatter.resolveSafeFileName(
                url = request.url,
                contentDisposition = request.contentDisposition,
                mimeType = request.mimeType,
                suggestedFileName = request.suggestedFileName
            )
            val resolvedMime = DownloadFormatter.resolveMimeType(resolvedName, request.mimeType)

            if (!skipDuplicateCheck) {
                val existing = downloadManager.findRecentDuplicate(request.url)
                if (existing != null) {
                    _pendingDownloadConfirmation.value = PendingDownloadConfirmation.DuplicateWarning(
                        request = request,
                        resolvedFileName = resolvedName,
                        existingDownload = existing
                    )
                    return@launch
                }
            }

            if (!skipLargeFileCheck && prefs.askBeforeLargeDownload && request.contentLength > 0L) {
                val thresholdBytes = prefs.largeFileThresholdMb.toLong() * 1024L * 1024L
                if (request.contentLength >= thresholdBytes) {
                    val netChecker = AndroidNetworkPolicyChecker(appContext)
                    _pendingDownloadConfirmation.value = PendingDownloadConfirmation.LargeFileWarning(
                        request = request,
                        resolvedFileName = resolvedName,
                        sizeBytes = request.contentLength,
                        thresholdMb = prefs.largeFileThresholdMb,
                        onMobileData = !netChecker.isUnmeteredWifi()
                    )
                    return@launch
                }
            }

            if (!skipAskWhereToSave && prefs.askWhereToSave && request.customDestinationUri.isNullOrBlank()) {
                _pendingDownloadConfirmation.value = PendingDownloadConfirmation.AskWhereToSave(
                    request = request,
                    resolvedFileName = resolvedName,
                    mimeType = resolvedMime
                )
                return@launch
            }

            enqueueConfirmedDownload(request)
        }
    }

    fun confirmPendingDownload(customDestinationUri: String? = null) {
        val pending = _pendingDownloadConfirmation.value ?: return
        _pendingDownloadConfirmation.value = null
        val updatedReq = if (!customDestinationUri.isNullOrBlank()) {
            pending.request.copy(customDestinationUri = customDestinationUri)
        } else {
            pending.request
        }
        when (pending) {
            is PendingDownloadConfirmation.DuplicateWarning ->
                initiateDownloadWithChecks(updatedReq, skipDuplicateCheck = true)
            is PendingDownloadConfirmation.LargeFileWarning ->
                initiateDownloadWithChecks(updatedReq, skipDuplicateCheck = true, skipLargeFileCheck = true)
            is PendingDownloadConfirmation.AskWhereToSave ->
                viewModelScope.launch { enqueueConfirmedDownload(updatedReq) }
        }
    }

    fun dismissPendingDownloadConfirmation() {
        val pending = _pendingDownloadConfirmation.value
        _pendingDownloadConfirmation.value = null
        runCatching { pending?.request?.geckoBodyStream?.close() }
    }

    private suspend fun enqueueConfirmedDownload(request: IncomingDownloadRequest) {
        if (preferences.value.downloadNotificationsEnabled &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            !androidPermissionChecker.isGranted(android.Manifest.permission.POST_NOTIFICATIONS)
        ) {
            _shouldPromptNotificationPermission.value = true
        }
        val result = downloadManager.enqueueDownload(request)
        result.onSuccess { entity ->
            showMessage("Downloading ${entity.fileName}")
        }.onFailure { err ->
            showMessage(err.localizedMessage ?: "Download could not be started")
        }
    }

    fun consumeNotificationPermissionPrompt() {
        _shouldPromptNotificationPermission.value = false
    }

    fun openDownloadFromNotification(downloadId: Long, triggerApkReview: Boolean) {
        _currentDestination.value = AuraDestination.Library(LibrarySection.DOWNLOADS)
        if (downloadId > 0L) {
            _highlightedDownloadId.value = downloadId
            if (triggerApkReview) {
                viewModelScope.launch {
                    val entity = downloadManager.getDownloadById(downloadId)
                    if (entity != null) {
                        inspectApkForInstall(entity)
                    }
                }
            }
        }
    }

    fun consumeHighlightedDownload() {
        _highlightedDownloadId.value = null
    }

    fun pauseDownload(downloadId: Long) {
        viewModelScope.launch { downloadManager.pauseDownload(downloadId) }
    }

    fun resumeDownload(downloadId: Long) {
        viewModelScope.launch { downloadManager.resumeDownload(downloadId) }
    }

    fun retryDownload(downloadId: Long) {
        viewModelScope.launch { downloadManager.retryDownload(downloadId) }
    }

    fun cancelDownload(item: DownloadEntity) {
        viewModelScope.launch {
            downloadManager.cancelDownload(item)
            showMessage("Download cancelled")
        }
    }

    fun deleteDownload(item: DownloadEntity) {
        viewModelScope.launch {
            downloadManager.deleteDownload(item, deleteFileFromStorage = true)
            showMessage("Download removed")
        }
    }

    fun clearCompletedDownloads() {
        viewModelScope.launch {
            downloadManager.clearCompleted()
            showMessage("Completed downloads cleared")
        }
    }

    fun openDownload(item: DownloadEntity) {
        if (!downloadManager.verifyFileExists(item)) {
            showMessage("File was moved or deleted from device storage")
            return
        }
        if (!downloadManager.openDownloadedFile(item)) {
            showMessage("No app found to open \"${item.fileName}\"")
        }
    }

    fun shareDownload(item: DownloadEntity) {
        if (!downloadManager.verifyFileExists(item)) {
            showMessage("File is no longer available to share")
            return
        }
        if (!downloadManager.shareDownloadedFile(item)) {
            showMessage("Unable to share \"${item.fileName}\"")
        }
    }

    fun inspectApkForInstall(item: DownloadEntity) {
        viewModelScope.launch {
            val result = VeyraApkInstaller.inspectPackage(appContext, item)
            result.onSuccess { inspection ->
                _pendingApkInspection.value = inspection
            }.onFailure { err ->
                showMessage(err.localizedMessage ?: "Package file could not be verified")
            }
        }
    }

    fun refreshApkInstallPermissionState() {
        val current = _pendingApkInspection.value ?: return
        _pendingApkInspection.value = current.copy(
            canRequestPackageInstalls = VeyraApkInstaller.canRequestPackageInstalls(appContext)
        )
    }

    fun openUnknownSourcesInstallSettings() {
        val intent = VeyraApkInstaller.buildManageUnknownSourcesIntent(appContext)
        runCatching { appContext.startActivity(intent) }.onFailure {
            showMessage("Open Android Settings → Install unknown apps → VEYRA")
        }
    }

    fun confirmAndLaunchApkInstaller() {
        val inspection = _pendingApkInspection.value ?: return
        viewModelScope.launch {
            _isLaunchingApkInstaller.value = true
            val result = VeyraApkInstaller.launchOfficialInstall(appContext, inspection)
            result.onSuccess {
                _pendingApkInspection.value = null
            }.onFailure { err ->
                _isLaunchingApkInstaller.value = false
                showMessage(err.localizedMessage ?: "Could not start Android Package Installer")
            }
        }
    }

    fun dismissApkInstallDialog() {
        _pendingApkInspection.value = null
        _isLaunchingApkInstaller.value = false
    }

    fun openSystemDownloads() {
        val intent = Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatching {
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!opened) {
            showMessage("Unable to open device Downloads folder")
        }
    }

    // Privacy & Settings
    fun clearBrowsingData(options: ClearDataOptions) {
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                GeckoRuntimeProvider.clearBrowsingData(options)
                PrivacyManager.clearBrowsingData(appContext, emptyList(), options)
            }
            if (options.clearCache) {
                faviconManager.clearCache()
                preconnectManager.clearHttpCacheAsync()
            }
            if (options.clearHistory) {
                val cutoff = options.timeRange.cutoffEpochMs()
                if (cutoff != null) {
                    historyRepo.deleteSince(cutoff)
                } else {
                    historyRepo.clearAll()
                }
                recentSearchesStore.clearAll()
            }
            if (options.clearSiteSettings) {
                siteRulesStore.resetAllSites()
                permissionRepository.resetAllPersistentPermissions()
                refreshActiveSitePermissions()
            }
            if (options.clearClosedTabs) {
                database.closedTabDao().clearAll()
            }
            withContext(Dispatchers.Main) {
                showMessage("Deleted browsing data (${options.timeRange.label})")
            }
        }
    }

    fun clearCacheOnly() {
        GeckoRuntimeProvider.clearCacheOnly()
        faviconManager.clearCache()
        preconnectManager.clearHttpCacheAsync()
        showMessage("GeckoView cache cleared")
    }

    fun updateSearchEngine(engine: SearchEngineType) = viewModelScope.launch { settingsRepo.setSearchEngine(engine) }
    fun updateCustomSearchEngineUrl(url: String) = viewModelScope.launch {
        settingsRepo.setCustomSearchEngineUrl(url)
        if (url.isNotBlank()) {
            settingsRepo.setSearchEngine(SearchEngineType.CUSTOM)
        }
        showMessage("Custom search engine saved")
    }
    fun updateSavePasswordsEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepo.setSavePasswordsEnabled(enabled) }
    fun updateAutofillEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepo.setAutofillEnabled(enabled) }
    fun updateHomepageEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepo.setHomepageEnabled(enabled) }
    fun updateSafeBrowsingLevel(level: SafeBrowsingLevel) = viewModelScope.launch { settingsRepo.setSafeBrowsingLevel(level) }
    fun updateSendDoNotTrack(enabled: Boolean) = viewModelScope.launch { settingsRepo.setSendDoNotTrack(enabled) }
    fun updateForceEnableZoom(enabled: Boolean) = viewModelScope.launch { settingsRepo.setForceEnableZoom(enabled) }
    fun updateToolbarShortcut(action: ToolbarShortcutAction) = viewModelScope.launch { settingsRepo.setToolbarShortcut(action) }
    fun updatePreferredLanguage(language: String) = viewModelScope.launch { settingsRepo.setPreferredLanguage(language) }
    fun updateOfferTranslatePages(enabled: Boolean) = viewModelScope.launch { settingsRepo.setOfferTranslatePages(enabled) }
    fun resetAllSettingsToDefaults() = viewModelScope.launch {
        settingsRepo.resetAllSettingsToDefaults()
        siteRulesStore.resetAllSites()
        permissionRepository.resetAllPersistentPermissions()
        refreshActiveSitePermissions()
        showMessage("All settings reset to default")
    }
    fun updateStartupBehavior(behavior: StartupBehavior) = viewModelScope.launch { settingsRepo.setStartupBehavior(behavior) }
    fun updateDefaultHomepage(url: String) = viewModelScope.launch {
        val clean = if (url.isBlank()) "" else SearchUrlResolver.resolveInput(
            rawInput = url,
            engine = preferences.value.searchEngine,
            preferHttps = preferences.value.httpsOnly,
            customSearchUrl = preferences.value.customSearchEngineUrl
        )
        settingsRepo.setDefaultHomepageUrl(clean)
        showMessage(if (clean.isBlank()) "Homepage reset to VEYRA Start Page" else "Homepage updated")
    }
    fun updateOpenLinksInNewTab(enabled: Boolean) = viewModelScope.launch { settingsRepo.setOpenLinksInNewTab(enabled) }
    fun updateThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    fun updateReadingModeTheme(theme: com.example.reader.ReadingModeTheme) =
        viewModelScope.launch { settingsRepo.setReadingModeTheme(theme) }
    fun updateReadingModeFontFamily(fontFamily: com.example.reader.ReadingModeFontFamily) =
        viewModelScope.launch { settingsRepo.setReadingModeFontFamily(fontFamily) }
    fun updateReadingModeFontSizePercent(percent: Int) =
        viewModelScope.launch { settingsRepo.setReadingModeFontSizePercent(percent) }
    fun updateReadingModeLineSpacing(lineSpacing: com.example.reader.ReadingModeLineSpacing) =
        viewModelScope.launch { settingsRepo.setReadingModeLineSpacing(lineSpacing) }

    fun toggleReadingMode() {
        val current = _readingModeState.value
        val tab = tabManager.getActiveTab()
        if (current.isActive && current.activeTabId == tab?.id) {
            exitReadingMode()
        } else {
            enterReadingMode()
        }
    }

    fun exitReadingMode() {
        readingModeJob?.cancel()
        readingModeJob = null
        _readingModeState.value = com.example.reader.ReadingModeUiState.Inactive
    }

    fun enterReadingMode() {
        val tab = tabManager.getActiveTab() ?: return
        val url = tab.url.trim()
        if (tab.isHomePage || url.isBlank() || (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true))) {
            showMessage("Reading mode is available on webpages")
            return
        }

        readingModeJob?.cancel()
        _readingModeState.value = com.example.reader.ReadingModeUiState.Loading(
            tabId = tab.id,
            url = url,
            pageTitle = tab.title.ifBlank { com.example.reader.ArticleHtmlExtractor.extractHost(url) }
        )

        readingModeJob = viewModelScope.launch {
            val extracted = com.example.reader.GeckoReaderBridge.extractArticleForPage(
                runtime = com.example.browser.GeckoRuntimeProvider.getRuntimeOrNull(),
                pageUrl = url,
                fallbackTitle = tab.title
            )
            // Ensure tab hasn't changed away while extracting
            val latestTab = tabManager.getActiveTab()
            if (latestTab?.id != tab.id) {
                _readingModeState.value = com.example.reader.ReadingModeUiState.Inactive
                return@launch
            }
            if (extracted != null && extracted.blocks.isNotEmpty()) {
                _readingModeState.value = com.example.reader.ReadingModeUiState.Ready(
                    tabId = tab.id,
                    article = extracted
                )
            } else {
                _readingModeState.value = com.example.reader.ReadingModeUiState.Unavailable(
                    tabId = tab.id,
                    url = url,
                    pageTitle = tab.title.ifBlank { com.example.reader.ArticleHtmlExtractor.extractHost(url) },
                    reason = "Simplified view isn't available for this page. It may not contain a readable article."
                )
            }
        }
    }

    suspend fun extractActiveWebpageForAi(): Pair<BrowserTab, com.example.reader.ExtractedArticle>? {
        val tab = tabManager.getActiveTab() ?: return null
        val url = tab.url.trim()
        if (tab.isHomePage ||
            url.isBlank() ||
            (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true))
        ) {
            return null
        }
        val extracted = com.example.reader.GeckoReaderBridge.extractArticleForPage(
            runtime = com.example.browser.GeckoRuntimeProvider.getRuntimeOrNull(),
            pageUrl = url,
            fallbackTitle = tab.title
        ) ?: return null
        if (extracted.blocks.isEmpty()) return null
        return tab to extracted
    }

    suspend fun extractActiveSelectionForAi(): String? {
        val tab = tabManager.getActiveTab() ?: return null
        val url = tab.url.trim()
        if (tab.isHomePage ||
            url.isBlank() ||
            (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true))
        ) {
            return null
        }
        return com.example.reader.GeckoReaderBridge.extractSelectedText(
            runtime = com.example.browser.GeckoRuntimeProvider.getRuntimeOrNull(),
            pageUrl = url
        )
    }

    fun updateAccentPreset(preset: AccentPreset) = viewModelScope.launch { settingsRepo.setAccentPreset(preset) }
    fun updateHomeWallpaper(wallpaper: HomeWallpaper) = viewModelScope.launch { settingsRepo.setHomeWallpaper(wallpaper) }
    fun updateToolbarAtBottom(atBottom: Boolean) = viewModelScope.launch { settingsRepo.setToolbarAtBottom(atBottom) }
    fun updateShowShortcuts(enabled: Boolean) = viewModelScope.launch { settingsRepo.setShowShortcutsOnHome(enabled) }
    fun updateShowBookmarksOnHome(enabled: Boolean) = viewModelScope.launch { settingsRepo.setShowBookmarksOnHome(enabled) }
    fun updateTrackingProtection(enabled: Boolean) = viewModelScope.launch { settingsRepo.setTrackingProtectionEnabled(enabled) }
    fun updateHttpsOnly(enabled: Boolean) = viewModelScope.launch { settingsRepo.setHttpsOnly(enabled) }
    fun updateAcceptCookies(enabled: Boolean) = viewModelScope.launch { settingsRepo.setAcceptCookies(enabled) }
    fun updateBlockThirdPartyCookies(enabled: Boolean) = viewModelScope.launch { settingsRepo.setBlockThirdPartyCookies(enabled) }
    fun updateDesktopModeDefault(enabled: Boolean) = viewModelScope.launch { settingsRepo.setDesktopModeDefault(enabled) }
    suspend fun updatePcModeEnabled(enabled: Boolean) {
        com.example.settings.PcModeStore.setPcModeEnabled(appContext, enabled)
        settingsRepo.setPcModeEnabled(enabled)
        tabManager.applyPcModeGlobally(enabled = enabled, reloadActiveWebTab = true)
        com.example.ui.pcmode.GeckoPcModeBridge.syncWithRuntime(
            runtime = com.example.browser.GeckoRuntimeProvider.getRuntimeOrNull(),
            enabled = enabled
        )
    }

    fun setPcModeInstant(
        enabled: Boolean,
        resolvedInputMode: com.example.settings.BrowserInputMode? = null
    ) {
        if (enabled && !com.example.FeatureFlags.isPcModeEnabled) return
        com.example.settings.PcModeStore.setPcModeEnabledSeamlessly(
            context = appContext,
            enabled = enabled,
            resolvedInputMode = resolvedInputMode
        )
        tabManager.applyPcModeGlobally(
            enabled = enabled,
            reloadActiveWebTab = false,
            deferReloadUntilNextAttach = true
        )
        com.example.ui.pcmode.GeckoPcModeBridge.syncWithRuntime(
            runtime = com.example.browser.GeckoRuntimeProvider.getRuntimeOrNull(),
            enabled = enabled
        )
        viewModelScope.launch {
            runCatching {
                if (resolvedInputMode != null && enabled) {
                    settingsRepo.setInputMode(resolvedInputMode)
                } else {
                    settingsRepo.setPcModeEnabled(enabled)
                }
            }.onFailure { err ->
                com.example.ui.pcmode.PcModeCrashLogger.logError(
                    phase = "datastore_persist_pc_mode",
                    message = "Failed persisting PC Mode preference to DataStore",
                    throwable = err
                )
            }
        }
        showMessage(if (enabled) "PC Mode enabled" else "Switched to Mobile Mode")
    }

    fun togglePcSpeedBoost() {
        val currentlyActive = preferences.value.trackingProtectionEnabled &&
            adBlockerUiState.value.config.isProtectionActive
        val nextEnabled = !currentlyActive
        viewModelScope.launch {
            settingsRepo.setTrackingProtectionEnabled(nextEnabled)
        }
        privateDnsController.setMasterEnabled(nextEnabled)
        showMessage(
            if (nextEnabled) "Speed Boost ON — trackers & heavy ad scripts blocked"
            else "Speed Boost OFF"
        )
    }

    fun saveImageFromUrl(imageUrl: String) {
        val clean = imageUrl.trim()
        if (!clean.startsWith("http://", ignoreCase = true) &&
            !clean.startsWith("https://", ignoreCase = true)
        ) {
            showMessage("Only HTTP/HTTPS images can be saved directly")
            return
        }
        val active = tabManager.getActiveTab()
        initiateDownloadWithChecks(
            IncomingDownloadRequest(
                url = clean,
                userAgent = if (com.example.settings.PcModeStore.isPcModeEnabled(appContext)) {
                    com.example.ui.pcmode.DesktopSpoofInjector.DESKTOP_CHROME_USER_AGENT
                } else {
                    ""
                },
                mimeType = "image/*",
                isIncognito = active?.isIncognito == true
            )
        )
    }

    fun openViewSourceForActiveTab() {
        val active = tabManager.getActiveTab()
        val url = active?.url?.trim().orEmpty()
        if (active == null || active.isHomePage || url.isBlank()) {
            showMessage("Open a webpage first to view its source")
            return
        }
        val sourceUrl = if (url.startsWith("view-source:", ignoreCase = true)) url else "view-source:$url"
        tabManager.createTab(
            initialUrl = sourceUrl,
            isIncognito = active.isIncognito,
            switchToNewTab = true,
            ghostIdentityId = active.ghostIdentityId,
            ghostContextId = active.ghostContextId
        )
        _currentDestination.value = AuraDestination.Browser
    }
    fun selectInputMode(mode: com.example.settings.BrowserInputMode) {
        if (mode.requiresPcMode && !com.example.FeatureFlags.isPcModeEnabled) return
        val wasPcEnabled = com.example.settings.PcModeStore.isPcModeEnabled(appContext)
        val willBePcEnabled = mode.requiresPcMode
        com.example.settings.PcModeStore.setInputMode(appContext, mode)
        if (wasPcEnabled != willBePcEnabled) {
            tabManager.applyPcModeGlobally(
                enabled = willBePcEnabled,
                reloadActiveWebTab = false,
                deferReloadUntilNextAttach = true
            )
            com.example.ui.pcmode.GeckoPcModeBridge.syncWithRuntime(
                runtime = com.example.browser.GeckoRuntimeProvider.getRuntimeOrNull(),
                enabled = willBePcEnabled
            )
        }
        viewModelScope.launch {
            runCatching {
                settingsRepo.setInputMode(mode)
            }.onFailure { err ->
                com.example.ui.pcmode.PcModeCrashLogger.logError(
                    phase = "datastore_persist_input_mode",
                    message = "Failed persisting BrowserInputMode to DataStore",
                    throwable = err
                )
            }
        }
        showMessage("Input Mode: ${mode.label}")
    }

    fun updateTouchpadSettings(settings: com.example.settings.TouchpadSettings) {
        val clean = settings.sanitized()
        com.example.settings.PcModeStore.setTouchpadSettings(appContext, clean)
        viewModelScope.launch {
            settingsRepo.setTouchpadSettings(clean)
        }
    }

    fun completePcOnboarding(selectedMode: com.example.settings.BrowserInputMode) {
        if (!com.example.FeatureFlags.isPcModeEnabled) return
        val resolvedMode = if (selectedMode.requiresPcMode) {
            selectedMode
        } else {
            com.example.settings.BrowserInputMode.PC_VIRTUAL_TOUCHPAD
        }
        com.example.settings.PcModeStore.setPcOnboardingCompleted(appContext, true)
        selectInputMode(resolvedMode)
        viewModelScope.launch {
            runCatching {
                settingsRepo.setPcOnboardingCompleted(true)
            }.onFailure { err ->
                com.example.ui.pcmode.PcModeCrashLogger.logError(
                    phase = "datastore_persist_pc_onboarding",
                    message = "Failed persisting PC Mode onboarding completion",
                    throwable = err
                )
            }
        }
    }

    fun resetPcOnboarding() {
        com.example.settings.PcModeStore.resetPcOnboarding(appContext)
        viewModelScope.launch {
            runCatching {
                settingsRepo.setPcOnboardingCompleted(false)
            }.onFailure { err ->
                com.example.ui.pcmode.PcModeCrashLogger.logError(
                    phase = "datastore_reset_pc_onboarding",
                    message = "Failed resetting PC Mode onboarding state",
                    throwable = err
                )
            }
        }
        showMessage("PC Mode onboarding preferences reset")
    }

    fun updatePcPointerMode(mode: com.example.settings.PcPointerMode) = viewModelScope.launch {
        settingsRepo.setPcPointerMode(mode)
    }
    fun updatePcCursorSensitivity(sensitivity: Float) = viewModelScope.launch {
        settingsRepo.setPcCursorSensitivity(sensitivity)
    }
    fun updatePcCursorSizePercent(percent: Int) = viewModelScope.launch {
        settingsRepo.setPcCursorSizePercent(percent)
    }
    fun updatePcCursorSizePx(sizePx: Int) = viewModelScope.launch {
        settingsRepo.setPcCursorSizePx(sizePx)
    }
    fun setPcVirtualMouseEnabled(enabled: Boolean) = viewModelScope.launch {
        val targetMode = if (enabled) {
            com.example.settings.PcModeStore.getLastActiveVirtualPointerMode(appContext)
        } else {
            com.example.settings.PcPointerMode.NORMAL
        }
        settingsRepo.setPcPointerMode(targetMode)
    }
    fun updatePageZoomPercent(percent: Int) = viewModelScope.launch { settingsRepo.setPageZoomPercent(percent) }
    fun updateAskBeforeDownload(enabled: Boolean) = viewModelScope.launch { settingsRepo.setAskBeforeDownload(enabled) }
    fun updateAutoplayAllowed(allowed: Boolean) = viewModelScope.launch { settingsRepo.setAutoplayAllowed(allowed) }
    fun updateDefaultDownloadLocation(locationKey: String, customTreeUri: String = "") = viewModelScope.launch {
        settingsRepo.setDefaultDownloadLocation(locationKey, customTreeUri)
        showMessage("Default download location updated")
    }
    fun updateAskWhereToSave(enabled: Boolean) = viewModelScope.launch { settingsRepo.setAskWhereToSave(enabled) }
    fun updateMaxSimultaneousDownloads(count: Int) = viewModelScope.launch {
        settingsRepo.setMaxSimultaneousDownloads(count)
        DownloadManagerRepository.getInstance(appContext).scheduleNextDownloads()
    }
    fun updateDownloadOverMobileData(enabled: Boolean) = viewModelScope.launch { settingsRepo.setDownloadOverMobileData(enabled) }
    fun updateWifiOnlyDownloads(enabled: Boolean) = viewModelScope.launch { settingsRepo.setWifiOnlyDownloads(enabled) }
    fun updateAutoRetryDownloads(enabled: Boolean) = viewModelScope.launch { settingsRepo.setAutoRetryDownloads(enabled) }
    fun updateDownloadNotificationsEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepo.setDownloadNotificationsEnabled(enabled) }
    fun updateDownloadCompletionNotificationsEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepo.setDownloadCompletionNotificationsEnabled(enabled) }
    fun updatePauseDownloadsOnBatterySaver(enabled: Boolean) = viewModelScope.launch { settingsRepo.setPauseDownloadsOnBatterySaver(enabled) }
    fun updateAskBeforeLargeDownload(enabled: Boolean) = viewModelScope.launch { settingsRepo.setAskBeforeLargeDownload(enabled) }
    fun updateLargeFileThresholdMb(thresholdMb: Int) = viewModelScope.launch { settingsRepo.setLargeFileThresholdMb(thresholdMb) }

    // Website Permissions & Android Runtime Permissions
    fun registerAndroidPermissionRequester(requester: ((List<String>, (Map<String, Boolean>) -> Unit) -> Unit)?) {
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
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", appContext.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { appContext.startActivity(fallback) }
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

    fun openSiteSettingsForDomain(rawUrlOrHost: String?) {
        _focusedSiteHostname.value = SiteRulesStore.normalizeHostname(rawUrlOrHost)
        _isSiteSettingsSheetOpen.value = false
        navigateTo(AuraDestination.WebsitePermissions)
    }

    fun clearFocusedSiteHostname() {
        _focusedSiteHostname.value = null
    }

    fun setSiteCategoryPermission(
        origin: String,
        category: SitePermissionCategory,
        state: PermissionState,
        isIncognito: Boolean = false,
        reloadNow: Boolean = false
    ) {
        if (category.requiresSecureOrigin && state == PermissionState.ALLOW && !OriginNormalizer.isSecureOrigin(origin)) {
            showMessage("${category.displayName} requires a secure HTTPS connection")
            return
        }
        // Optimistic 0ms O(1) dictionary update
        siteRulesStore.setCategoryRule(origin, category, state, isIncognito)
        if (category == SitePermissionCategory.SOUND) {
            tabManager.setMutedForOrigin(origin, state == PermissionState.BLOCK)
        }
        if (category == SitePermissionCategory.INTRUSIVE_ADS) {
            if (state == PermissionState.ALLOW) {
                addAdBlockWhitelistDomain(origin)
            } else {
                restoreAdBlockForSite(origin)
            }
        }
        category.mappedWebsitePermission?.let { mapped ->
            setSitePermission(
                origin = origin,
                type = mapped,
                state = state,
                isIncognito = isIncognito,
                reloadNow = reloadNow
            )
        }
    }

    fun setSiteDesktopModeOverride(
        origin: String,
        desktopMode: Boolean,
        isIncognito: Boolean = false,
        reloadNow: Boolean = false
    ) {
        // Optimistic 0ms O(1) dictionary update; never force-reload unless explicitly requested
        siteRulesStore.setSiteDesktopMode(origin, desktopMode, isIncognito)
        tabManager.setDesktopModeForOrigin(origin, desktopMode, reloadMatchingTabs = reloadNow)
    }

    fun setSiteZoomOverride(
        origin: String,
        zoomPercent: Int?,
        isIncognito: Boolean = false
    ) {
        siteRulesStore.setSiteZoomPercent(origin, zoomPercent, isIncognito)
        val effective = zoomPercent ?: preferences.value.pageZoomPercent
        val pinchLocked = siteRulesStore.getRule(origin, isIncognito)?.pinchZoomLocked == true
        GeckoRuntimeProvider.applyEffectivePageZoom(
            zoomPercent = effective,
            forceEnableZoom = preferences.value.forceEnableZoom,
            pinchZoomLocked = pinchLocked
        )
    }

    fun setSitePinchZoomLocked(
        origin: String,
        locked: Boolean,
        isIncognito: Boolean = false
    ) {
        siteRulesStore.setSitePinchZoomLocked(origin, locked, isIncognito)
        val effective = siteRulesStore.resolveZoomPercent(origin, preferences.value.pageZoomPercent, isIncognito)
        GeckoRuntimeProvider.applyEffectivePageZoom(
            zoomPercent = effective,
            forceEnableZoom = preferences.value.forceEnableZoom,
            pinchZoomLocked = locked
        )
    }

    fun setGlobalSiteCategoryDefault(category: SitePermissionCategory, state: PermissionState) {
        siteRulesStore.setGlobalDefault(category, state)
        when (category) {
            SitePermissionCategory.COOKIES -> updateAcceptCookies(state != PermissionState.BLOCK)
            SitePermissionCategory.NOTIFICATIONS -> updateWebsiteNotificationsEnabled(state != PermissionState.BLOCK)
            else -> Unit
        }
    }

    fun addSiteCategoryException(category: SitePermissionCategory, rawDomain: String, state: PermissionState) {
        val addedHost = siteRulesStore.addSiteException(category, rawDomain, state)
        if (addedHost == null) {
            showMessage("Enter a valid website domain (e.g. example.com)")
            return
        }
        val syntheticOrigin = "https://$addedHost"
        category.mappedWebsitePermission?.let { mapped ->
            setSitePermission(syntheticOrigin, mapped, state, isIncognito = false, reloadNow = false)
        }
        if (category == SitePermissionCategory.INTRUSIVE_ADS) {
            if (state == PermissionState.ALLOW) addAdBlockWhitelistDomain(syntheticOrigin)
            else restoreAdBlockForSite(syntheticOrigin)
        }
        showMessage("${state.displayName}ed ${category.displayName.lowercase()} for $addedHost")
    }

    fun removeSiteCategoryException(category: SitePermissionCategory, rawDomain: String) {
        val host = SiteRulesStore.normalizeHostname(rawDomain) ?: return
        siteRulesStore.removeSiteException(category, host)
        val syntheticOrigin = "https://$host"
        category.mappedWebsitePermission?.let { mapped ->
            setSitePermission(
                origin = syntheticOrigin,
                type = mapped,
                state = mapped.defaultState,
                isIncognito = false,
                reloadNow = false
            )
        }
    }

    fun setSitePermission(
        origin: String,
        type: WebsitePermissionType,
        state: PermissionState,
        isIncognito: Boolean = false,
        reloadNow: Boolean = false
    ) {
        siteRulesStore.syncFromWebsitePermission(origin, type, state, isIncognito)
        if (state != PermissionState.ALLOW) {
            permissionManager.revokePendingForOriginAndType(origin, type)
            if (type == WebsitePermissionType.NOTIFICATIONS && !isIncognito) {
                notificationManager.revokeOriginNotifications(origin)
            }
        }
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
            withContext(Dispatchers.Main) {
                tabManager.applySitePermissionsForOrigin(origin, updated, reloadMatchingTabs = reloadNow)
            }
        }
    }

    fun resetSitePermissions(origin: String, isIncognito: Boolean = false) {
        siteRulesStore.resetSite(origin, isIncognito)
        permissionManager.revokePendingForOrigin(origin)
        if (!isIncognito) {
            notificationManager.revokeOriginNotifications(origin)
        }
        tabManager.setMutedForOrigin(origin, false)
        tabManager.setDesktopModeForOrigin(
            origin = origin,
            isDesktopMode = preferences.value.pcModeEnabled || preferences.value.desktopModeDefault,
            reloadMatchingTabs = false
        )
        GeckoRuntimeProvider.applyEffectivePageZoom(
            zoomPercent = preferences.value.pageZoomPercent,
            forceEnableZoom = preferences.value.forceEnableZoom,
            pinchZoomLocked = false
        )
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
        SitePermissionCategory.entries.forEach { cat ->
            siteRulesStore.setCategoryRule(origin, cat, PermissionState.BLOCK, isIncognito)
        }
        permissionManager.revokePendingForOrigin(origin)
        if (!isIncognito) {
            notificationManager.revokeOriginNotifications(origin)
        }
        tabManager.setMutedForOrigin(origin, true)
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
                tabManager.applySitePermissionsForOrigin(origin, updated, reloadMatchingTabs = false)
            }
            showMessage("Blocked all permissions for ${OriginNormalizer.extractDisplayHost(origin)}")
        }
    }

    fun clearSiteCookies(origin: String) {
        GeckoRuntimeProvider.clearSiteCookiesForOrigin(origin)
        PrivacyManager.clearSiteCookiesForOrigin(origin)
        showMessage("Cookies cleared for ${OriginNormalizer.extractDisplayHost(origin)}")
    }

    fun clearSiteData(origin: String) {
        GeckoRuntimeProvider.clearSiteDataForOrigin(origin)
        PrivacyManager.clearSiteDataForOrigin(origin)
        PrivacyManager.clearSiteCookiesForOrigin(origin)
        notificationManager.revokeOriginNotifications(origin)
        showMessage("Site data cleared for ${OriginNormalizer.extractDisplayHost(origin)}")
    }

    fun resetAllWebsitePermissions() {
        siteRulesStore.resetAllSites()
        permissionManager.revokeAllPending()
        notificationManager.revokeAllOriginNotifications()
        viewModelScope.launch {
            permissionRepository.resetAllPersistentPermissions()
            refreshActiveSitePermissions()
            showMessage("All website permissions reset to defaults")
        }
    }

    // Notifications
    fun openNotificationTargetUrl(
        url: String?,
        notificationId: Long? = null,
        origin: String? = null,
        tag: String? = null
    ) {
        if (origin != null && tag != null) {
            notificationManager.onNotificationClicked(origin, tag)
        }
        if (notificationId != null) {
            viewModelScope.launch { notificationManager.markAsRead(notificationId) }
        }
        val action = com.example.notifications.NotificationTabRouter.resolve(
            rawUrl = url,
            openTabs = tabs.value.map {
                com.example.notifications.NotificationRoutableTab(
                    id = it.id,
                    url = it.url,
                    isIncognito = it.isIncognito,
                    isHomePage = it.isHomePage
                )
            }
        )
        when (action) {
            com.example.notifications.NotificationRouteAction.BlockUnsafe -> {
                showMessage("Blocked unsafe notification link")
                return
            }
            is com.example.notifications.NotificationRouteAction.FocusExistingNoReload -> {
                tabManager.selectTab(action.tabId)
            }
            is com.example.notifications.NotificationRouteAction.NavigateExistingTab -> {
                tabManager.selectTab(action.tabId)
                tabManager.loadUrlInTab(action.tabId, action.url)
            }
            is com.example.notifications.NotificationRouteAction.OpenNewTab -> {
                tabManager.createTab(initialUrl = action.url, isIncognito = false, switchToNewTab = true)
            }
        }
        _currentDestination.value = AuraDestination.Browser
    }

    fun markNotificationRead(id: Long) = viewModelScope.launch { notificationManager.markAsRead(id) }
    fun markAllNotificationsRead() = viewModelScope.launch {
        notificationManager.markAllAsRead()
        showMessage("All notifications marked as read")
    }
    fun deleteNotification(id: Long) = viewModelScope.launch { notificationManager.deleteNotification(id) }
    fun clearAllNotifications() = viewModelScope.launch {
        notificationManager.clearAllNotifications()
        showMessage("Notification history cleared")
    }

    fun updateWebsiteNotificationsEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepo.setWebsiteNotificationsEnabled(enabled)
        notificationManager.ensureNotificationChannel(preferences.value.copy(websiteNotificationsEnabled = enabled))
    }

    fun updateNotificationSoundEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepo.setNotificationSoundEnabled(enabled)
        notificationManager.ensureNotificationChannel(preferences.value.copy(notificationSoundEnabled = enabled))
    }

    fun updateNotificationVibrationEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepo.setNotificationVibrationEnabled(enabled)
        notificationManager.ensureNotificationChannel(preferences.value.copy(notificationVibrationEnabled = enabled))
    }

    fun updateNotificationLockScreenVisibility(visibility: NotificationLockScreenVisibility) = viewModelScope.launch {
        settingsRepo.setNotificationLockScreenVisibility(visibility)
        notificationManager.ensureNotificationChannel(
            preferences.value.copy(notificationLockScreenVisibility = visibility)
        )
    }

    fun openNotificationChannelSettings() {
        if (!notificationManager.openChannelSettings()) {
            showMessage("Unable to open Android notification channel settings")
        }
    }

    // Custom Tabs, Popups & Prompts
    fun openUrlInCustomTab(launcherContext: Context, rawUrl: String) {
        val result = CustomTabAuthLauncher.launchSecureTab(launcherContext, rawUrl)
        result.onFailure { err ->
            showMessage(err.localizedMessage ?: "Unable to open Android Custom Tab")
        }
    }

    fun openActiveTabInCustomTab(launcherContext: Context) {
        val url = activeTab.value?.url?.takeIf { it.isNotBlank() && !activeTab.value!!.isHomePage }
        if (url == null) {
            showMessage("Open a website first to launch it in a Custom Tab")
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

    fun dismissPendingGeckoPrompt() {
        val existing = _pendingGeckoPrompt.value ?: return
        _pendingGeckoPrompt.value = null
        runCatching { existing.dismiss() }
    }

    fun clearPendingGeckoPromptAfterResolve(promptId: String) {
        if (_pendingGeckoPrompt.value?.id == promptId) {
            _pendingGeckoPrompt.value = null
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
            is OAuthCallbackResult.Failure -> showMessage(result.userMessage)
        }
    }

    // Shortcut & PWA Installation ("Shortcut" menu feature)
    fun openShortcutSheet() {
        val tab = activeTab.value
        val pageUrl = tab?.url?.trim().orEmpty()
        if (tab == null || tab.isHomePage || !WebAppManifestInspector.isHttpOrHttpsUrl(pageUrl)) {
            showMessage("Open a website first to install an app or create a Home Screen shortcut.")
            return
        }

        val host = SearchUrlResolver.extractHost(pageUrl).ifBlank { pageUrl }
        val defaultTitle = tab.title.trim().takeIf {
            it.isNotBlank() && !it.equals("New Tab", ignoreCase = true)
        } ?: host
        val domainKey = FaviconDomainKey.normalize(pageUrl)
        val cachedFaviconPath = domainKey?.let {
            (faviconManager.states.value[it] as? FaviconState.Available)?.localFilePath
        }
        val initialFaviconBitmap = tab.favicon ?: ShortcutIconRenderer.decodeLocalIconFile(cachedFaviconPath)
        val launcherSupported = shortcutManager.isPinShortcutSupported()
        val shortcutAlreadyPinned = shortcutManager.isAlreadyPinned(pageUrl, ShortcutKind.HOME_SCREEN_SHORTCUT)

        _shortcutSheetState.value = ShortcutSheetUiState(
            isVisible = true,
            pageUrl = pageUrl,
            pageTitle = defaultTitle,
            displayHost = host,
            editableShortcutName = defaultTitle,
            faviconBitmap = initialFaviconBitmap,
            faviconLocalPath = cachedFaviconPath,
            pwaEligibility = PwaInstallEligibility.Checking,
            isShortcutAlreadyPinned = shortcutAlreadyPinned,
            isPinSupportedByLauncher = launcherSupported,
            isSubmitting = false
        )

        shortcutInspectionJob?.cancel()
        shortcutInspectionJob = viewModelScope.launch {
            // 1. Ensure website favicon is resolved/decoded asynchronously if not already in memory
            val resolvedFaviconJob = if (initialFaviconBitmap == null) {
                launch {
                    val deferred = faviconManager.requestFavicon(siteUrl = pageUrl, forceRefresh = false)
                    val state = deferred?.await()
                        ?: domainKey?.let { faviconManager.states.value[it] }
                    val localPath = (state as? FaviconState.Available)?.localFilePath
                    val decoded = withContext(Dispatchers.IO) {
                        ShortcutIconRenderer.decodeLocalIconFile(localPath)
                    }
                    if (_shortcutSheetState.value.isVisible && _shortcutSheetState.value.pageUrl == pageUrl) {
                        _shortcutSheetState.value = _shortcutSheetState.value.copy(
                            faviconBitmap = decoded ?: _shortcutSheetState.value.faviconBitmap,
                            faviconLocalPath = localPath ?: _shortcutSheetState.value.faviconLocalPath
                        )
                    }
                }
            } else {
                null
            }

            // 2. Inspect PWA Web App Manifest (live GeckoView manifest first, then HTML/network fallback)
            val manifest = tab.webAppManifest ?: withContext(Dispatchers.IO) {
                manifestInspector.discoverManifestFromNetwork(pageUrl)
            }
            val alreadyPinnedApp = manifest?.let {
                shortcutManager.isAlreadyPinned(it.startUrl, ShortcutKind.INSTALLED_WEB_APP)
            } ?: false

            var eligibility = manifestInspector.evaluateEligibility(
                pageUrl = pageUrl,
                manifest = manifest,
                alreadyPinned = alreadyPinnedApp
            )

            // 3. If eligible, decode the real manifest app icon asynchronously
            if (eligibility is PwaInstallEligibility.Eligible) {
                val manifestIconUrl = eligibility.manifest.iconUrl
                val appIconBitmap = withContext(Dispatchers.IO) {
                    if (!manifestIconUrl.isNullOrBlank()) {
                        val response = shortcutIconFetcher.fetchBytes(manifestIconUrl, maxBytes = 1_500_000)
                        if (response != null && !response.contentType.contains("svg", ignoreCase = true)) {
                            ShortcutIconRenderer.decodeBitmapBytes(response.body)
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                }
                eligibility = eligibility.copy(
                    iconBitmap = appIconBitmap ?: _shortcutSheetState.value.faviconBitmap
                )
            }

            resolvedFaviconJob?.join()
            if (_shortcutSheetState.value.isVisible && _shortcutSheetState.value.pageUrl == pageUrl) {
                val finalEligibility = if (eligibility is PwaInstallEligibility.Eligible && eligibility.iconBitmap == null) {
                    eligibility.copy(iconBitmap = _shortcutSheetState.value.faviconBitmap)
                } else {
                    eligibility
                }
                _shortcutSheetState.value = _shortcutSheetState.value.copy(
                    pwaEligibility = finalEligibility
                )
            }
        }
    }

    fun updateShortcutSheetName(newName: String) {
        if (!_shortcutSheetState.value.isVisible) return
        _shortcutSheetState.value = _shortcutSheetState.value.copy(editableShortcutName = newName)
    }

    fun dismissShortcutSheet() {
        shortcutInspectionJob?.cancel()
        shortcutInspectionJob = null
        _shortcutSheetState.value = _shortcutSheetState.value.copy(isVisible = false, isSubmitting = false)
    }

    fun installCurrentWebApp() {
        val current = _shortcutSheetState.value
        val eligible = current.pwaEligibility as? PwaInstallEligibility.Eligible
        if (eligible == null) {
            showMessage("This website does not support web app installation.")
            return
        }
        _shortcutSheetState.value = current.copy(isSubmitting = true)
        val outcome = shortcutManager.installWebApp(
            manifest = eligible.manifest,
            iconBitmap = eligible.iconBitmap ?: current.faviconBitmap
        )
        handleShortcutPinOutcome(outcome)
    }

    fun createCurrentWebsiteShortcut() {
        val current = _shortcutSheetState.value
        if (current.pageUrl.isBlank()) {
            showMessage("No active website URL to pin.")
            return
        }
        _shortcutSheetState.value = current.copy(isSubmitting = true)
        val outcome = shortcutManager.createWebsiteShortcut(
            exactUrl = current.pageUrl,
            customLabel = current.editableShortcutName.ifBlank { current.pageTitle },
            faviconBitmap = current.faviconBitmap
        )
        handleShortcutPinOutcome(outcome)
    }

    private fun handleShortcutPinOutcome(outcome: ShortcutPinOutcome) {
        when (outcome) {
            is ShortcutPinOutcome.PinRequested -> {
                dismissShortcutSheet()
                val verb = if (outcome.kind == ShortcutKind.INSTALLED_WEB_APP) "install" else "add"
                showMessage("Confirm on your Home Screen to $verb \"${outcome.label}\"")
            }
            is ShortcutPinOutcome.AlreadyPinnedUpdated -> {
                dismissShortcutSheet()
                val noun = if (outcome.kind == ShortcutKind.INSTALLED_WEB_APP) "Web app" else "Shortcut"
                showMessage("$noun \"${outcome.label}\" is already on your Home Screen and has been updated")
            }
            is ShortcutPinOutcome.UnsupportedLauncher -> {
                _shortcutSheetState.value = _shortcutSheetState.value.copy(
                    isSubmitting = false,
                    isPinSupportedByLauncher = false
                )
                showMessage(outcome.message)
            }
            is ShortcutPinOutcome.Failed -> {
                _shortcutSheetState.value = _shortcutSheetState.value.copy(isSubmitting = false)
                showMessage(outcome.message)
            }
        }
    }

    // VEYRA Private DNS & Built-in Ad Blocker controls
    fun setAdBlockerMasterEnabled(enabled: Boolean) {
        privateDnsController.setMasterEnabled(enabled)
    }

    fun setPrivateDnsMode(mode: PrivateDnsMode) {
        privateDnsController.setMode(mode)
    }

    fun selectPrivateDnsPreset(preset: DnsProviderPreset) {
        privateDnsController.selectPreset(preset)
    }

    fun saveCustomPrivateDnsProvider(rawInput: String): DnsValidationResult {
        return privateDnsController.saveCustomProvider(rawInput)
    }

    fun testPrivateDnsConnectivity(overrideInput: String? = null) {
        privateDnsController.testCurrentDnsConnectivity(overrideInput = overrideInput, silent = false)
    }

    fun setPrivateDnsStrictDohOnly(strict: Boolean) {
        privateDnsController.setStrictDohOnly(strict)
    }

    fun setAdBlockCategoryEnabled(category: BlockCategory, enabled: Boolean) {
        privateDnsController.setCategoryEnabled(category, enabled)
    }

    fun addAdBlockWhitelistDomain(rawInput: String): Boolean {
        val added = privateDnsController.addWhitelistDomain(rawInput)
        if (added) reloadMatchingTabIfAffected(rawInput)
        return added
    }

    fun pauseAdBlockForSite(rawUrlOrDomain: String, durationMinutes: Int = VeyraPrivateDnsController.DEFAULT_TEMP_PAUSE_MINUTES): Boolean {
        val paused = privateDnsController.temporarilyPauseForSite(rawUrlOrDomain, durationMinutes)
        if (paused) reloadMatchingTabIfAffected(rawUrlOrDomain)
        return paused
    }

    fun restoreAdBlockForSite(rawUrlOrDomain: String) {
        privateDnsController.removeWhitelistDomain(rawUrlOrDomain)
        reloadMatchingTabIfAffected(rawUrlOrDomain)
    }

    fun restoreAllTemporarilyPausedSites() {
        privateDnsController.restoreAllTemporaryPauses()
    }

    fun refreshAdBlockLists() {
        privateDnsController.refreshBlocklists()
    }

    fun resetAdBlockStatistics() {
        privateDnsController.resetStatistics()
    }

    private fun reloadMatchingTabIfAffected(rawUrlOrDomain: String) {
        val current = activeTab.value ?: return
        if (current.isHomePage || current.url.isBlank()) return
        val tabHost = com.example.adblock.PrivateDnsValidator.normalizeAllowlistDomain(current.url) ?: return
        val targetHost = com.example.adblock.PrivateDnsValidator.normalizeAllowlistDomain(rawUrlOrDomain) ?: return
        if (tabHost == targetHost || tabHost.endsWith(".$targetHost")) {
            tabManager.reload(current.id)
        }
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun consumeMessage() {
        _snackbarMessage.value = null
    }

    override fun onCleared() {
        flushTabSessionNow(wasCleanExit = true)
        super.onCleared()
        connectivityMonitor.stop()
        ghostController.cleanup()
        privateDnsController.cleanup()
        dismissPendingGeckoPrompt()
        GeckoRuntimeProvider.registerWebNotificationBridge(null)
        permissionManager.revokeAllPending()
        tabManager.destroyAll(skipFlush = true)
    }
}
