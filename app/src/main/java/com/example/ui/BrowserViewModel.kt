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
import com.example.downloads.AuraDownloadManager
import com.example.history.HistoryRepository
import com.example.navigation.AuraDestination
import com.example.navigation.LibrarySection
import com.example.privacy.ClearDataOptions
import com.example.privacy.PrivacyManager
import com.example.search.SearchEngineType
import com.example.search.SearchUrlResolver
import com.example.settings.BrowserPreferences
import com.example.settings.HomeBackground
import com.example.settings.SettingsRepository
import com.example.settings.ThemeMode
import com.example.tabs.BrowserTab
import com.example.tabs.TabManager
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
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

    private var fileChooserLauncher: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Boolean)? = null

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
        onDownloadRequested = { url, userAgent, contentDisposition, mimeType, isIncognito ->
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
        },
        onFileChooserRequested = { callback, params ->
            fileChooserLauncher?.invoke(callback, params) ?: run {
                callback.onReceiveValue(null)
                false
            }
        }
    )

    val tabs: StateFlow<List<BrowserTab>> = tabManager.tabs
    val activeTabId: StateFlow<String?> = tabManager.activeTabId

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

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun consumeMessage() {
        _snackbarMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        tabManager.destroyAll()
    }
}
