package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.browser.WebAuthDetector
import com.example.cloud.AuraAiMode
import com.example.cloud.AuraAuthManager
import com.example.cloud.configureAppCheck
import com.example.navigation.AuraDestination
import com.example.notifications.WebsiteNotificationManager
import com.example.permissions.OriginNormalizer
import com.example.permissions.WebsitePermissionType
import com.example.privacy.PrivacyManager
import com.example.ui.BrowserViewModel
import com.example.ui.auth.AuraAuthScreen
import com.example.ui.browser.BrowserScreen
import com.example.ui.browser.GoogleOAuthPromptDialog
import com.example.ui.browser.JsWebDialog
import com.example.ui.browser.PopupWebViewOverlay
import com.example.ui.components.AuraAiSheet
import com.example.ui.home.HomeScreen
import com.example.ui.library.LibraryScreen
import com.example.ui.notifications.NotificationCenterScreen
import com.example.ui.notifications.NotificationSettingsScreen
import com.example.ui.permissions.SiteSettingsSheet
import com.example.ui.permissions.WebsitePermissionDialog
import com.example.ui.permissions.WebsitePermissionsScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.tabs.TabManagerScreen
import com.example.ui.theme.AuraBrowserTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

class MainActivity : ComponentActivity() {

    private var activeViewModel: BrowserViewModel? = null
    private val pendingNotificationUrl = MutableStateFlow<String?>(null)
    private val pendingOAuthCallbackUri = MutableStateFlow<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch Intent BEFORE any UI, ViewModels, or Firebase operations.
        configureAppCheck(this, intent)

        extractSafeNotificationUrl(intent)?.let { pendingNotificationUrl.value = it }
        extractOAuthCallbackUri(intent)?.let { pendingOAuthCallbackUri.value = it }

        enableEdgeToEdge()

        setContent {
            val notifUrl by pendingNotificationUrl.collectAsStateWithLifecycle()
            val oauthCallback by pendingOAuthCallbackUri.collectAsStateWithLifecycle()
            AuraBrowserRoot(
                pendingNotificationUrl = notifUrl,
                onConsumeNotificationUrl = { pendingNotificationUrl.value = null },
                pendingOAuthCallbackUri = oauthCallback,
                onConsumeOAuthCallbackUri = { pendingOAuthCallbackUri.value = null },
                onBindViewModel = { vm -> activeViewModel = vm }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSafeNotificationUrl(intent)?.let { safeUrl ->
            pendingNotificationUrl.value = safeUrl
        }
        extractOAuthCallbackUri(intent)?.let { oauthUri ->
            pendingOAuthCallbackUri.value = oauthUri
        }
    }

    override fun onPause() {
        super.onPause()
        activeViewModel?.tabManager?.onPause()
    }

    override fun onStop() {
        super.onStop()
        PrivacyManager.flushCookies()
    }

    override fun onResume() {
        super.onResume()
        activeViewModel?.tabManager?.onResume()
        activeViewModel?.refreshAndroidPermissionStatus()
    }

    private fun extractSafeNotificationUrl(intent: Intent?): String? {
        if (intent?.action != WebsiteNotificationManager.ACTION_OPEN_WEBSITE_NOTIFICATION) return null
        val candidate = intent.getStringExtra(WebsiteNotificationManager.EXTRA_NOTIFICATION_URL)
        return candidate?.takeIf { OriginNormalizer.isSafeNavigationUrl(it) }
    }

    private fun extractOAuthCallbackUri(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val data = intent.data ?: return null
        return data.takeIf { WebAuthDetector.isAppOAuthCallbackUri(it) }
    }
}

@Composable
private fun AuraBrowserRoot(
    pendingNotificationUrl: String?,
    onConsumeNotificationUrl: () -> Unit,
    pendingOAuthCallbackUri: Uri?,
    onConsumeOAuthCallbackUri: () -> Unit,
    onBindViewModel: (BrowserViewModel?) -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (user == null) {
        LaunchedEffect(Unit) { onBindViewModel(null) }
        AuraBrowserTheme {
            AuraAuthScreen(
                onAuthSuccess = { currentUser = Firebase.auth.currentUser }
            )
        }
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedAuraBrowser(
                currentUser = user,
                pendingNotificationUrl = pendingNotificationUrl,
                onConsumeNotificationUrl = onConsumeNotificationUrl,
                pendingOAuthCallbackUri = pendingOAuthCallbackUri,
                onConsumeOAuthCallbackUri = onConsumeOAuthCallbackUri,
                onBindViewModel = onBindViewModel
            )
        }
    }
}

@Composable
private fun AuthenticatedAuraBrowser(
    currentUser: FirebaseUser,
    pendingNotificationUrl: String?,
    onConsumeNotificationUrl: () -> Unit,
    pendingOAuthCallbackUri: Uri?,
    onConsumeOAuthCallbackUri: () -> Unit,
    onBindViewModel: (BrowserViewModel?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: BrowserViewModel = viewModel(
        key = currentUser.uid,
        factory = viewModelFactory {
            initializer {
                BrowserViewModel(
                    appContext = context.applicationContext,
                    currentUserId = currentUser.uid
                )
            }
        }
    )

    DisposableEffect(viewModel) {
        onBindViewModel(viewModel)
        onDispose { onBindViewModel(null) }
    }

    LaunchedEffect(pendingNotificationUrl) {
        if (!pendingNotificationUrl.isNullOrBlank()) {
            viewModel.openNotificationTargetUrl(pendingNotificationUrl)
            onConsumeNotificationUrl()
        }
    }

    LaunchedEffect(pendingOAuthCallbackUri) {
        if (pendingOAuthCallbackUri != null) {
            viewModel.handleOAuthCallbackUri(pendingOAuthCallbackUri)
            onConsumeOAuthCallbackUri()
        }
    }

    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val destination by viewModel.currentDestination.collectAsStateWithLifecycle()
    val history by viewModel.historyList.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val closedTabs by viewModel.closedTabs.collectAsStateWithLifecycle()
    val isBookmarked by viewModel.isCurrentUrlBookmarked.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val cloudSyncError by viewModel.cloudSyncError.collectAsStateWithLifecycle()
    val isFindVisible by viewModel.isFindInPageVisible.collectAsStateWithLifecycle()
    val isAiSheetOpen by viewModel.isAiSheetOpen.collectAsStateWithLifecycle()
    val selectedAiMode by viewModel.selectedAiMode.collectAsStateWithLifecycle()
    val aiUiState by viewModel.aiUiState.collectAsStateWithLifecycle()
    val selectedAiImage by viewModel.selectedAiImage.collectAsStateWithLifecycle()

    // Permission & Notification Center States
    val activePermissionPrompt by viewModel.activePermissionPrompt.collectAsStateWithLifecycle()
    val androidPermissionStatus by viewModel.androidPermissionStatus.collectAsStateWithLifecycle()
    val savedWebsitePermissions by viewModel.allWebsitePermissions.collectAsStateWithLifecycle()
    val websiteNotifications by viewModel.websiteNotifications.collectAsStateWithLifecycle()
    val unreadNotificationCount by viewModel.unreadNotificationCount.collectAsStateWithLifecycle()
    val isSiteSettingsSheetOpen by viewModel.isSiteSettingsSheetOpen.collectAsStateWithLifecycle()
    val activeSitePermissions by viewModel.activeSitePermissions.collectAsStateWithLifecycle()

    // Web Auth, Popup Windows & JS Dialogs
    val activePopupWindow by viewModel.activePopupWindow.collectAsStateWithLifecycle()
    val pendingGoogleOAuthPrompt by viewModel.pendingGoogleOAuthPrompt.collectAsStateWithLifecycle()
    val pendingJsDialog by viewModel.pendingJsDialog.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessage()
        }
    }

    // Real Android Runtime Permissions Launcher (Level A) via Activity Result APIs
    var pendingAndroidPermCallback by remember { mutableStateOf<((Map<String, Boolean>) -> Unit)?>(null) }
    val androidPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val cb = pendingAndroidPermCallback
        pendingAndroidPermCallback = null
        viewModel.refreshAndroidPermissionStatus()
        cb?.invoke(result)
    }

    DisposableEffect(viewModel, androidPermissionsLauncher) {
        viewModel.registerAndroidPermissionRequester { permissions, callback ->
            pendingAndroidPermCallback?.invoke(emptyMap())
            pendingAndroidPermCallback = callback
            try {
                androidPermissionsLauncher.launch(permissions.toTypedArray())
            } catch (_: Exception) {
                pendingAndroidPermCallback = null
                callback(emptyMap())
            }
        }
        onDispose {
            pendingAndroidPermCallback?.invoke(emptyMap())
            pendingAndroidPermCallback = null
            viewModel.registerAndroidPermissionRequester(null)
        }
    }

    // Real Website File Upload Support (WebChromeClient.onShowFileChooser — single & multi-file, zero storage permissions)
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback != null) {
            val uris = if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                val clipData = data?.clipData
                when {
                    clipData != null && clipData.itemCount > 0 -> {
                        Array(clipData.itemCount) { idx -> clipData.getItemAt(idx).uri }
                    }
                    else -> {
                        WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
                            ?: data?.data?.let { arrayOf(it) }
                    }
                }
            } else {
                null
            }
            callback.onReceiveValue(uris)
        }
    }

    DisposableEffect(viewModel, fileChooserLauncher) {
        viewModel.registerFileChooserHandler { callback, params ->
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = callback
            val allowMultiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
            val acceptedMimeTypes = params?.acceptTypes
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() && it.contains("/") }
                .orEmpty()
            val chooserIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = if (acceptedMimeTypes.size == 1) acceptedMimeTypes.first() else "*/*"
                if (acceptedMimeTypes.size > 1) {
                    putExtra(Intent.EXTRA_MIME_TYPES, acceptedMimeTypes.toTypedArray())
                }
                if (allowMultiple) {
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
            }
            try {
                fileChooserLauncher.launch(Intent.createChooser(chooserIntent, "Choose file to upload"))
                true
            } catch (_: Exception) {
                pendingFileCallback = null
                callback.onReceiveValue(null)
                false
            }
        }
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            viewModel.registerFileChooserHandler(null)
        }
    }

    // Real Voice Search Support via RecognizerIntent (Zero dangerous permissions needed)
    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                viewModel.submitQueryOrUrl(spoken)
            }
        }
    }

    fun launchVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search in Aura Browser")
        }
        try {
            voiceSearchLauncher.launch(intent)
        } catch (_: Exception) {
            viewModel.showMessage("Voice recognition is not available on this device")
        }
    }

    val isIncognitoActive = activeTab?.isIncognito == true

    AuraBrowserTheme(
        themeMode = preferences.themeMode,
        isIncognito = isIncognitoActive
    ) {
        Scaffold(
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        ) { _ ->
            Box(modifier = Modifier.fillMaxSize()) {
                when (val dest = destination) {
                    AuraDestination.Home -> {
                        HomeScreen(
                            preferences = preferences,
                            isIncognito = isIncognitoActive,
                            tabCount = tabs.size,
                            recentHistory = recentHistory,
                            bookmarks = bookmarks,
                            onSearchSubmit = { viewModel.submitQueryOrUrl(it) },
                            onVoiceSearchClick = ::launchVoiceSearch,
                            onOpenUrl = { viewModel.openUrl(it) },
                            onOpenTabs = { viewModel.navigateTo(AuraDestination.Tabs) },
                            onOpenIncognitoTab = { viewModel.openNewTab(isIncognito = true) },
                            onOpenLibrary = { section -> viewModel.navigateTo(AuraDestination.Library(section)) },
                            onOpenNotificationCenter = { viewModel.navigateTo(AuraDestination.NotificationCenter) },
                            unreadNotificationCount = unreadNotificationCount,
                            onOpenSettings = { viewModel.navigateTo(AuraDestination.Settings) },
                            onOpenAiAssist = { mode -> viewModel.openAiSheet(mode) }
                        )
                    }

                    AuraDestination.Browser -> {
                        val currentTab = activeTab
                        if (currentTab != null) {
                            BrowserScreen(
                                tab = currentTab,
                                tabCount = tabs.size,
                                isBookmarked = isBookmarked,
                                isFindInPageVisible = isFindVisible,
                                getOrCreateWebView = viewModel::getOrCreateWebView,
                                onSubmitUrl = { viewModel.submitQueryOrUrl(it) },
                                onGoBack = { viewModel.goBack() },
                                onGoForward = { viewModel.goForward() },
                                onGoHome = { viewModel.goHomeInActiveTab() },
                                onReloadOrStop = { viewModel.reloadOrStop() },
                                onToggleBookmark = { viewModel.toggleCurrentPageBookmark() },
                                onToggleDesktopMode = { viewModel.toggleDesktopMode() },
                                onOpenTabs = { viewModel.navigateTo(AuraDestination.Tabs) },
                                onNewTab = { incognito -> viewModel.openNewTab(incognito) },
                                onOpenLibrary = { section -> viewModel.navigateTo(AuraDestination.Library(section)) },
                                onOpenSettings = { viewModel.navigateTo(AuraDestination.Settings) },
                                onOpenSiteSettings = { viewModel.openSiteSettingsSheet() },
                                onOpenNotificationCenter = { viewModel.navigateTo(AuraDestination.NotificationCenter) },
                                unreadNotificationCount = unreadNotificationCount,
                                onOpenAiAssist = { viewModel.openAiSheet(AuraAiMode.WEB_SEARCH) },
                                onCapturePageForVisualLens = { viewModel.captureActivePageForVisualLens() },
                                onToggleFindInPage = { viewModel.toggleFindInPage(it) },
                                onUpdateFindQuery = { viewModel.updateFindQuery(it) },
                                onFindNext = { viewModel.findNextMatch(it) },
                                onResolveSslError = { viewModel.resolveSslError(it) },
                                onOpenInCustomTab = { viewModel.openActiveTabInCustomTab(context) }
                            )
                        }
                    }

                    AuraDestination.Tabs -> {
                        TabManagerScreen(
                            tabs = tabs,
                            activeTabId = activeTabId,
                            hasClosedTabs = closedTabs.isNotEmpty(),
                            onSelectTab = { viewModel.selectTab(it) },
                            onCloseTab = { viewModel.closeTab(it) },
                            onCloseAllTabs = { incognito -> viewModel.closeAllTabs(incognito) },
                            onCreateNewTab = { incognito -> viewModel.openNewTab(incognito) },
                            onRestoreLastClosedTab = { viewModel.restoreLatestClosedTab() },
                            onBack = { viewModel.returnToMainView() }
                        )
                    }

                    is AuraDestination.Library -> {
                        LibraryScreen(
                            initialSection = dest.initialSection,
                            history = history,
                            bookmarks = bookmarks,
                            downloads = downloads,
                            closedTabs = closedTabs,
                            onOpenUrl = { viewModel.openUrl(it) },
                            onDeleteHistory = { viewModel.deleteHistoryEntry(it) },
                            onClearHistory = { viewModel.clearAllHistory() },
                            onAddBookmark = { t, u, f -> viewModel.saveCustomBookmark(t, u, f) },
                            onDeleteBookmark = { viewModel.deleteBookmark(it) },
                            onRefreshDownloads = { viewModel.refreshDownloads() },
                            onOpenSystemDownloads = { viewModel.openSystemDownloads() },
                            onDeleteDownload = { viewModel.deleteDownload(it) },
                            onRestoreClosedTab = { viewModel.restoreClosedTab(it) },
                            onClearClosedTabs = { viewModel.clearClosedTabs() },
                            onBack = { viewModel.returnToMainView() }
                        )
                    }

                    AuraDestination.Settings -> {
                        SettingsScreen(
                            preferences = preferences,
                            currentUser = currentUser,
                            cloudSyncError = cloudSyncError,
                            onSearchEngineSelected = { viewModel.updateSearchEngine(it) },
                            onThemeModeSelected = { viewModel.updateThemeMode(it) },
                            onHomeBackgroundSelected = { viewModel.updateHomeBackground(it) },
                            onHttpsOnlyChanged = { viewModel.updateHttpsOnly(it) },
                            onAcceptCookiesChanged = { viewModel.updateAcceptCookies(it) },
                            onBlockThirdPartyCookiesChanged = { viewModel.updateBlockThirdPartyCookies(it) },
                            onDesktopModeDefaultChanged = { viewModel.updateDesktopModeDefault(it) },
                            onRestoreSessionChanged = { viewModel.updateRestoreSession(it) },
                            onShowShortcutsChanged = { viewModel.updateShowShortcuts(it) },
                            onShowBookmarksOnHomeChanged = { viewModel.updateShowBookmarksOnHome(it) },
                            onClearBrowsingData = { viewModel.clearBrowsingData(it) },
                            onOpenSystemDownloads = { viewModel.openSystemDownloads() },
                            onOpenWebsitePermissions = { viewModel.navigateTo(AuraDestination.WebsitePermissions) },
                            onOpenNotificationSettings = { viewModel.navigateTo(AuraDestination.NotificationSettings) },
                            onOpenNotificationCenter = { viewModel.navigateTo(AuraDestination.NotificationCenter) },
                            unreadNotificationCount = unreadNotificationCount,
                            onSignOut = {
                                AuraAuthManager.signOut(
                                    credentialManager = credentialManager,
                                    scope = scope
                                )
                            },
                            onBack = { viewModel.returnToMainView() }
                        )
                    }

                    AuraDestination.WebsitePermissions -> {
                        WebsitePermissionsScreen(
                            androidStatus = androidPermissionStatus,
                            savedPermissions = savedWebsitePermissions,
                            onRequestAndroidPermissions = { viewModel.requestAndroidPermissionsManually(it) },
                            onOpenAndroidAppSettings = { viewModel.openAndroidAppSettings() },
                            onUpdateWebsitePermission = { origin, type, state ->
                                viewModel.setSitePermission(origin, type, state, isIncognito = false)
                            },
                            onResetOriginPermissions = { origin ->
                                viewModel.resetSitePermissions(origin, isIncognito = false)
                            },
                            onResetAllPermissions = { viewModel.resetAllWebsitePermissions() },
                            onBack = { viewModel.navigateTo(AuraDestination.Settings) }
                        )
                    }

                    AuraDestination.NotificationCenter -> {
                        NotificationCenterScreen(
                            notifications = websiteNotifications,
                            unreadCount = unreadNotificationCount,
                            onOpenNotification = { item ->
                                viewModel.openNotificationTargetUrl(item.targetUrl, item.id)
                            },
                            onMarkRead = { viewModel.markNotificationRead(it) },
                            onMarkAllRead = { viewModel.markAllNotificationsRead() },
                            onDeleteNotification = { viewModel.deleteNotification(it) },
                            onClearAll = { viewModel.clearAllNotifications() },
                            onOpenNotificationSettings = { viewModel.navigateTo(AuraDestination.NotificationSettings) },
                            onBack = { viewModel.returnToMainView() }
                        )
                    }

                    AuraDestination.NotificationSettings -> {
                        NotificationSettingsScreen(
                            preferences = preferences,
                            androidStatus = androidPermissionStatus,
                            capabilities = viewModel.webNotificationCapabilities,
                            savedPermissions = savedWebsitePermissions,
                            onToggleWebsiteNotifications = { viewModel.updateWebsiteNotificationsEnabled(it) },
                            onToggleSound = { viewModel.updateNotificationSoundEnabled(it) },
                            onToggleVibration = { viewModel.updateNotificationVibrationEnabled(it) },
                            onSelectLockScreenVisibility = { viewModel.updateNotificationLockScreenVisibility(it) },
                            onRequestAndroidNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    viewModel.requestAndroidPermissionsManually(listOf(Manifest.permission.POST_NOTIFICATIONS))
                                } else {
                                    viewModel.openAndroidAppSettings()
                                }
                            },
                            onOpenNotificationChannelSettings = { viewModel.openNotificationChannelSettings() },
                            onUpdateSiteNotificationPermission = { origin, state ->
                                viewModel.setSitePermission(
                                    origin = origin,
                                    type = WebsitePermissionType.NOTIFICATIONS,
                                    state = state,
                                    isIncognito = false
                                )
                            },
                            onClearNotificationHistory = { viewModel.clearAllNotifications() },
                            onOpenNotificationCenter = { viewModel.navigateTo(AuraDestination.NotificationCenter) },
                            onBack = { viewModel.navigateTo(AuraDestination.Settings) }
                        )
                    }
                }
            }
        }

        // Custom Aura Browser Website Permission Dialog (Level B)
        activePermissionPrompt?.let { prompt ->
            WebsitePermissionDialog(
                prompt = prompt,
                onDecision = { decision ->
                    viewModel.submitPermissionDecision(prompt.id, decision)
                }
            )
        }

        // Website Settings Dashboard (Site Information Sheet)
        val currentTab = activeTab
        if (isSiteSettingsSheetOpen && currentTab != null && !currentTab.isHomePage && currentTab.url.isNotBlank()) {
            val origin = OriginNormalizer.normalizeOrigin(currentTab.url) ?: currentTab.url
            SiteSettingsSheet(
                tab = currentTab,
                sitePermissions = activeSitePermissions,
                androidStatus = androidPermissionStatus,
                onChangePermission = { type, state ->
                    viewModel.setSitePermission(
                        origin = origin,
                        type = type,
                        state = state,
                        isIncognito = currentTab.isIncognito
                    )
                },
                onResetSitePermissions = {
                    viewModel.resetSitePermissions(origin, isIncognito = currentTab.isIncognito)
                },
                onBlockAllSitePermissions = {
                    viewModel.blockAllSitePermissions(origin, isIncognito = currentTab.isIncognito)
                },
                onClearSiteCookies = { viewModel.clearSiteCookies(origin) },
                onClearSiteData = { viewModel.clearSiteData(origin) },
                onOpenGlobalPermissions = { viewModel.navigateTo(AuraDestination.WebsitePermissions) },
                onDismiss = { viewModel.closeSiteSettingsSheet() }
            )
        }

        if (isAiSheetOpen) {
            AuraAiSheet(
                selectedMode = selectedAiMode,
                uiState = aiUiState,
                selectedImage = selectedAiImage,
                hasActiveWebPage = activeTab?.let { !it.isHomePage && it.url.isNotBlank() } == true,
                onSelectMode = { viewModel.selectAiMode(it) },
                onImageSelected = { viewModel.setAiImage(it) },
                onCaptureCurrentPage = { viewModel.captureActivePageForVisualLens() },
                onSubmitQuery = { viewModel.runAiQuery(it) },
                onOpenUrlInTab = { url -> viewModel.openUrl(url, inNewTab = true) },
                onDismiss = { viewModel.closeAiSheet() }
            )
        }

        // Live Popup WebView Overlay (preserves window.opener / postMessage for popup logins & OTP)
        activePopupWindow?.let { popup ->
            PopupWebViewOverlay(
                popup = popup,
                onNavigateBack = { viewModel.navigateBackInPopup() },
                onClose = { viewModel.closeActivePopup() }
            )
        }

        // Transparent Google OAuth / YouTube Google Login handoff to Chrome Custom Tab
        pendingGoogleOAuthPrompt?.let { oauthPrompt ->
            GoogleOAuthPromptDialog(
                prompt = oauthPrompt,
                onOpenWebsiteInCustomTab = {
                    viewModel.openGoogleOAuthInCustomTab(context, openWebsiteRoot = true)
                },
                onOpenAuthUrlInCustomTab = {
                    viewModel.openGoogleOAuthInCustomTab(context, openWebsiteRoot = false)
                },
                onDismiss = { viewModel.dismissGoogleOAuthPrompt() }
            )
        }

        // Website JavaScript Alert / Confirm / Prompt Dialog (for signup, OTP, and password reset flows)
        pendingJsDialog?.let { jsDialog ->
            JsWebDialog(
                dialog = jsDialog,
                onConfirm = { promptVal -> viewModel.resolveJsDialog(confirmed = true, promptValue = promptVal) },
                onCancel = { viewModel.resolveJsDialog(confirmed = false) }
            )
        }
    }
}
