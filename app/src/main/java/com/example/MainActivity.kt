package com.example

import android.app.Activity
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.padding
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
import com.example.cloud.AuraAiMode
import com.example.cloud.AuraAuthManager
import com.example.cloud.configureAppCheck
import com.example.navigation.AuraDestination
import com.example.ui.BrowserViewModel
import com.example.ui.auth.AuraAuthScreen
import com.example.ui.browser.BrowserScreen
import com.example.ui.components.AuraAiSheet
import com.example.ui.home.HomeScreen
import com.example.ui.library.LibraryScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.tabs.TabManagerScreen
import com.example.ui.theme.AuraBrowserTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import java.util.Locale

class MainActivity : ComponentActivity() {

    private var activeViewModel: BrowserViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch Intent BEFORE any UI, ViewModels, or Firebase operations.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            AuraBrowserRoot(
                onBindViewModel = { vm -> activeViewModel = vm }
            )
        }
    }

    override fun onPause() {
        super.onPause()
        activeViewModel?.tabManager?.onPause()
    }

    override fun onResume() {
        super.onResume()
        activeViewModel?.tabManager?.onResume()
    }
}

@Composable
private fun AuraBrowserRoot(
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
                onBindViewModel = onBindViewModel
            )
        }
    }
}

@Composable
private fun AuthenticatedAuraBrowser(
    currentUser: FirebaseUser,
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

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessage()
        }
    }

    // Real Website File Upload Support (WebChromeClient.onShowFileChooser)
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback != null) {
            val uris = if (result.resultCode == Activity.RESULT_OK) {
                WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
                    ?: result.data?.data?.let { arrayOf(it) }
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
            val chooserIntent = try {
                params?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
            } catch (_: Exception) {
                Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
            }
            try {
                fileChooserLauncher.launch(chooserIntent)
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
                                onOpenAiAssist = { viewModel.openAiSheet(AuraAiMode.WEB_SEARCH) },
                                onCapturePageForVisualLens = { viewModel.captureActivePageForVisualLens() },
                                onToggleFindInPage = { viewModel.toggleFindInPage(it) },
                                onUpdateFindQuery = { viewModel.updateFindQuery(it) },
                                onFindNext = { viewModel.findNextMatch(it) },
                                onResolveSslError = { viewModel.resolveSslError(it) }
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
                            onSignOut = {
                                AuraAuthManager.signOut(
                                    credentialManager = credentialManager,
                                    scope = scope
                                )
                            },
                            onBack = { viewModel.returnToMainView() }
                        )
                    }
                }
            }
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
    }
}
