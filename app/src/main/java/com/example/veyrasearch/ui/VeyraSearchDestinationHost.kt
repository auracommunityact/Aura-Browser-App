package com.example.veyrasearch.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.AuthSessionState
import com.example.auth.AuthViewModel
import com.example.homepage.discover.DiscoverUiState
import com.example.network.ConnectionStatus
import com.example.navigation.AuraDestination
import com.example.navigation.LibrarySection
import com.example.privacy.ClearDataOptions
import com.example.privacy.DeleteBrowsingTimeRange
import com.example.search.ProviderSearchUrlResult
import com.example.search.SearchEngineType
import com.example.search.SearchProviderCategoryResolver
import com.example.search.SearchResultCategory
import com.example.ui.BrowserViewModel
import com.example.ui.home.HomeFeedViewModel
import com.example.veyrasearch.model.VeyraSearchTab
import com.example.veyrasearch.viewmodel.VeyraSearchViewModel
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun VeyraSearchDestinationHost(
    destination: AuraDestination.VeyraSearch,
    browserViewModel: BrowserViewModel,
    authViewModel: AuthViewModel,
    veyraSearchViewModel: VeyraSearchViewModel,
    authSessionState: AuthSessionState,
    isAuthBusy: Boolean,
    authFormError: String?,
    onSetReturnToVeyraSearchProfileAfterAuth: (Boolean) -> Unit,
    homeFeedViewModel: HomeFeedViewModel? = null,
    subscriptionStatusLabel: String? = null,
    isSuperAdmin: Boolean = false,
    onEnsureAdminRoleChecked: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by veyraSearchViewModel.uiState.collectAsStateWithLifecycle()
    val preferences by browserViewModel.preferences.collectAsStateWithLifecycle()
    val activeTab by browserViewModel.activeTab.collectAsStateWithLifecycle()
    val networkSnapshot by browserViewModel.networkSnapshot.collectAsStateWithLifecycle()
    val discoverUiState = homeFeedViewModel?.discoverUiState?.collectAsStateWithLifecycle()?.value
        ?: DiscoverUiState(isInitialLoading = false)
    val signedInUser = (authSessionState as? AuthSessionState.Authenticated)?.user

    val selectedEngine = preferences.searchEngine
    val customSearchUrl = preferences.customSearchEngineUrl
    val isExternalEngine = selectedEngine != SearchEngineType.VEYRA

    var activeProviderCategoryName by rememberSaveable(selectedEngine) {
        mutableStateOf(SearchResultCategory.ALL.name)
    }
    val activeProviderCategory = runCatching {
        SearchResultCategory.valueOf(activeProviderCategoryName)
    }.getOrDefault(SearchResultCategory.ALL)
    var providerResultsUrl by rememberSaveable(selectedEngine, customSearchUrl) { mutableStateOf<String?>(null) }
    var providerErrorMessage by rememberSaveable(selectedEngine, customSearchUrl) { mutableStateOf<String?>(null) }
    var lastSubmittedProviderKey by rememberSaveable(selectedEngine, customSearchUrl) { mutableStateOf<String?>(null) }
    var hasObservedProviderPage by rememberSaveable(providerResultsUrl) { mutableStateOf(false) }

    val executeProviderSearch: (String, SearchResultCategory) -> Unit = { rawQuery, requestedCategory ->
        val cleanQuery = rawQuery.trim()
        if (cleanQuery.isNotEmpty()) {
            val resolved = SearchProviderCategoryResolver.buildCategorySearchUrl(
                rawQuery = cleanQuery,
                engine = selectedEngine,
                requestedCategory = requestedCategory,
                customUrlTemplate = customSearchUrl
            )
            when (resolved) {
                is ProviderSearchUrlResult.InvalidConfiguration -> {
                    providerResultsUrl = null
                    providerErrorMessage = resolved.message
                    lastSubmittedProviderKey = null
                    hasObservedProviderPage = false
                }
                is ProviderSearchUrlResult.Resolved -> {
                    val dedupKey = "${selectedEngine.name}|${resolved.category.name}|$cleanQuery"
                    activeProviderCategoryName = resolved.category.name
                    providerErrorMessage = null
                    providerResultsUrl = resolved.url
                    if (dedupKey != lastSubmittedProviderKey) {
                        lastSubmittedProviderKey = dedupKey
                        hasObservedProviderPage = false
                        val isIncognito = activeTab?.isIncognito == true
                        if (!isIncognito) {
                            browserViewModel.recordSearchHistory(cleanQuery)
                        }
                        browserViewModel.loadUrlInActiveTabWithoutLeaving(resolved.url)
                    }
                }
            }
        }
    }

    // If the user clicked a result link inside the embedded GeckoView and navigated off
    // the search results page, transition cleanly into VEYRA's full Browser view without
    // bouncing back when returning from Browser.
    LaunchedEffect(activeTab?.url, providerResultsUrl, selectedEngine, customSearchUrl) {
        val tabUrl = activeTab?.url.orEmpty()
        val hasActiveProviderSession = isExternalEngine && !providerResultsUrl.isNullOrBlank()
        if (!hasActiveProviderSession || tabUrl.isBlank() || tabUrl.equals("about:blank", ignoreCase = true)) {
            return@LaunchedEffect
        }
        val onProviderResultsSurface =
            tabUrl.equals(providerResultsUrl, ignoreCase = true) ||
                SearchProviderCategoryResolver.isSearchResultsUrlForEngine(tabUrl, selectedEngine, customSearchUrl)
        if (onProviderResultsSurface) {
            hasObservedProviderPage = true
        } else if (hasObservedProviderPage) {
            hasObservedProviderPage = false
            providerResultsUrl = null
            lastSubmittedProviderKey = null
            browserViewModel.navigateTo(AuraDestination.Browser)
        }
    }

    LaunchedEffect(signedInUser?.uid) {
        veyraSearchViewModel.bindAuthenticatedUser(signedInUser?.uid)
    }

    LaunchedEffect(Unit) {
        veyraSearchViewModel.syncIndexIfNeeded(force = true)
    }

    LaunchedEffect(uiState.activeTab, signedInUser?.uid) {
        if (uiState.activeTab == VeyraSearchTab.PROFILE) {
            if (signedInUser != null) {
                veyraSearchViewModel.loadDeveloperPortal(force = true)
                veyraSearchViewModel.loadAccountAndAdmin(force = true)
                onEnsureAdminRoleChecked()
            }
        } else if (uiState.activeTab == VeyraSearchTab.HOME || uiState.activeTab == VeyraSearchTab.SEARCH) {
            veyraSearchViewModel.syncIndexIfNeeded(force = false)
            while (true) {
                delay(60_000L)
                veyraSearchViewModel.syncIndexIfNeeded(force = false)
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                veyraSearchViewModel.syncIndexIfNeeded(force = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(destination.initialQuery, destination.initialTab, selectedEngine) {
        if (destination.initialQuery.isNotBlank()) {
            if (isExternalEngine) {
                veyraSearchViewModel.selectTab(VeyraSearchTab.SEARCH)
                veyraSearchViewModel.updateSearchQuery(destination.initialQuery)
                executeProviderSearch(destination.initialQuery, activeProviderCategory)
            } else {
                veyraSearchViewModel.applyInitialRoute(
                    tab = destination.initialTab,
                    initialQuery = destination.initialQuery
                )
            }
        }
    }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                if (isExternalEngine) {
                    veyraSearchViewModel.updateSearchQuery(spoken)
                    executeProviderSearch(spoken, activeProviderCategory)
                } else {
                    veyraSearchViewModel.submitSearch(
                        rawQuery = spoken,
                        category = uiState.activeCategory,
                        page = 1
                    )
                }
            }
        }
    }

    val launchVoiceSearch: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search")
        }
        try {
            voiceSearchLauncher.launch(intent)
        } catch (_: Exception) {
            browserViewModel.showMessage("Voice search is not available on this device")
        }
    }

    VeyraSearchShellScreen(
        uiState = uiState,
        authSessionState = authSessionState,
        isAuthBusy = isAuthBusy,
        authError = authFormError,
        onBackToBrowser = {
            onSetReturnToVeyraSearchProfileAfterAuth(false)
            browserViewModel.returnToMainView()
        },
        onOpenBrowserHome = {
            onSetReturnToVeyraSearchProfileAfterAuth(false)
            browserViewModel.navigateTo(AuraDestination.Home)
        },
        onOpenUrlInNewTab = { targetUrl ->
            browserViewModel.openUrl(targetUrl, inNewTab = true)
        },
        onSelectTab = veyraSearchViewModel::selectTab,
        onHandleInternalBack = veyraSearchViewModel::handleBackPress,
        onHomeQueryChange = veyraSearchViewModel::updateHomeDraftQuery,
        onSearchQueryChange = veyraSearchViewModel::updateSearchQuery,
        onSubmitSearch = { query, category, page ->
            if (isExternalEngine) {
                val mappedCat = SearchResultCategory.fromVeyraCategory(category)
                veyraSearchViewModel.updateSearchQuery(query)
                executeProviderSearch(query, mappedCat)
            } else {
                veyraSearchViewModel.submitSearch(query, category, page)
            }
        },
        onSelectCategory = veyraSearchViewModel::selectSearchCategory,
        onToggleFiltersPanel = veyraSearchViewModel::toggleFiltersPanel,
        onUpdateSafeSearch = veyraSearchViewModel::updateSafeSearch,
        onUpdateTimeRange = veyraSearchViewModel::updateTimeRange,
        onUpdateSortOrder = veyraSearchViewModel::updateSortOrder,
        onUpdateRegionCode = veyraSearchViewModel::updateRegionCode,
        onSelectPage = veyraSearchViewModel::selectPage,
        onToggleSaveSearch = veyraSearchViewModel::toggleSaveSearch,
        onRemoveSavedSearch = veyraSearchViewModel::removeSavedSearch,
        onToggleSaveSearchHistory = veyraSearchViewModel::setSaveSearchHistoryEnabled,
        onRemoveRecentSearch = veyraSearchViewModel::removeRecentSearchItem,
        onClearRecentSearches = veyraSearchViewModel::clearAllRecentSearches,
        onOpenUrlInBrowser = { targetUrl ->
            browserViewModel.openUrl(targetUrl, inNewTab = false)
        },
        onSetWebmasterAddFormVisible = veyraSearchViewModel::setWebmasterAddFormVisible,
        onUpdateWebmasterDomainInput = veyraSearchViewModel::updateWebmasterDomainInput,
        onSubmitWebsiteDraft = veyraSearchViewModel::submitWebsiteDraft,
        onSelectSubmittedSite = veyraSearchViewModel::selectSubmittedSite,
        onSelectVerificationMethod = veyraSearchViewModel::selectVerificationMethod,
        onUpdateSitemapInput = veyraSearchViewModel::updateSitemapInput,
        onSubmitSitemapDraft = veyraSearchViewModel::submitSitemapDraft,
        onUpdateInspectionUrl = veyraSearchViewModel::updateInspectionUrl,
        onSubmitUrlInspection = veyraSearchViewModel::submitUrlInspection,
        onRequestCrawl = veyraSearchViewModel::requestCrawlForSelectedSite,
        onCopyText = { label, value ->
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
            browserViewModel.showMessage("$label copied to clipboard")
        },
        onContinueWithGoogle = {
            authViewModel.clearFormError()
            authViewModel.continueWithGoogle(context) {
                browserViewModel.showMessage("Signed in to VEYRA account")
            }
        },
        onOpenEmailLogin = {
            authViewModel.clearFormError()
            onSetReturnToVeyraSearchProfileAfterAuth(true)
            browserViewModel.navigateTo(AuraDestination.Login)
        },
        onOpenSignup = {
            authViewModel.clearFormError()
            onSetReturnToVeyraSearchProfileAfterAuth(true)
            browserViewModel.navigateTo(AuraDestination.Signup)
        },
        onOpenAccountSettings = {
            if (signedInUser != null) {
                onSetReturnToVeyraSearchProfileAfterAuth(true)
                browserViewModel.navigateTo(AuraDestination.AccountProfile)
            } else {
                browserViewModel.navigateTo(AuraDestination.Settings)
            }
        },
        onSignOut = {
            authViewModel.logout {
                browserViewModel.showMessage("Signed out of VEYRA account")
            }
        },
        onRequestApiKey = veyraSearchViewModel::requestDeveloperApiKey,
        onDismissDevPortalNotice = veyraSearchViewModel::dismissDeveloperPortalNotice,
        onRefreshDeveloperPortal = { veyraSearchViewModel.loadDeveloperPortal(force = true) },
        onRevokeApiKey = veyraSearchViewModel::revokeDeveloperApiKey,
        onRegenerateApiKey = veyraSearchViewModel::regenerateDeveloperApiKey,
        onDismissNewApiKeySecret = veyraSearchViewModel::dismissNewlyCreatedApiKey,
        onToggleDeveloperDocs = veyraSearchViewModel::toggleDeveloperDocsExpanded,
        onVerifyWebsite = veyraSearchViewModel::verifySelectedWebsite,
        onRegenerateToken = veyraSearchViewModel::regenerateTokenForSelectedSite,
        onRetryWebmasterSync = veyraSearchViewModel::retryWebmasterSync,
        onDismissWebmasterBanner = veyraSearchViewModel::dismissWebmasterBanner,
        onUpdateRemovalTargetUrl = veyraSearchViewModel::updateRemovalTargetUrl,
        onUpdateRemovalReason = veyraSearchViewModel::updateRemovalReason,
        onSubmitRemovalRequest = veyraSearchViewModel::submitRemovalRequest,
        onRunCrawler = veyraSearchViewModel::runCrawlerForSelectedSite,
        onRetryFailedJobs = veyraSearchViewModel::retryFailedJobsForSelectedSite,
        onRefreshIndexStatus = veyraSearchViewModel::refreshIndexStats,
        onRefreshSearch = veyraSearchViewModel::refreshCurrentSearch,
        onCreateDeveloperAccount = veyraSearchViewModel::createDeveloperAccount,
        onLoadAdminDashboard = veyraSearchViewModel::loadAdminDashboard,
        onLoadAdminUsers = veyraSearchViewModel::loadAdminUsers,
        onSetAdminUserStatus = veyraSearchViewModel::setAdminUserStatus,
        onLoadAdminDevelopers = veyraSearchViewModel::loadAdminDevelopers,
        onSetAdminDeveloperStatus = veyraSearchViewModel::setAdminDeveloperStatus,
        onLoadAdminApiKeys = veyraSearchViewModel::loadAdminApiKeys,
        onRevokeAdminApiKey = veyraSearchViewModel::revokeAdminApiKey,
        onLoadAdminAuditLogs = veyraSearchViewModel::loadAdminAuditLogs,
        onDismissAccountAdminNotice = veyraSearchViewModel::dismissAccountAdminNotice,
        onVoiceSearchClick = launchVoiceSearch,
        selectedSearchEngine = selectedEngine,
        customSearchEngineUrl = customSearchUrl,
        activeProviderCategory = activeProviderCategory,
        providerResultsUrl = providerResultsUrl,
        providerResultsTabId = activeTab?.id,
        providerLoadingProgress = activeTab?.progress ?: 0,
        providerIsLoading = activeTab?.isLoading == true,
        providerIsOffline = networkSnapshot.status == ConnectionStatus.OFFLINE,
        providerErrorMessage = providerErrorMessage,
        onSubmitProviderSearch = executeProviderSearch,
        onSelectProviderCategory = { cat ->
            val q = uiState.searchQuery.trim()
            if (q.isNotEmpty()) {
                executeProviderSearch(q, cat)
            } else {
                activeProviderCategoryName = cat.name
            }
        },
        onAttachGeckoView = browserViewModel::attachGeckoView,
        onDetachGeckoView = browserViewModel::detachGeckoView,
        onReloadProviderResults = {
            val url = providerResultsUrl
            if (!url.isNullOrBlank()) {
                providerErrorMessage = null
                browserViewModel.loadUrlInActiveTabWithoutLeaving(url)
            }
        },
        onOpenProviderInFullBrowser = {
            val url = providerResultsUrl
            if (!url.isNullOrBlank()) {
                browserViewModel.openUrl(url, inNewTab = false)
            }
        },
        onOpenAppSettings = {
            browserViewModel.navigateTo(AuraDestination.Settings)
        },
        onOpenFavourites = {
            browserViewModel.navigateTo(AuraDestination.Library(LibrarySection.BOOKMARKS))
        },
        onOpenDownloads = {
            browserViewModel.navigateTo(AuraDestination.Library(LibrarySection.DOWNLOADS))
        },
        onOpenDisplaySettings = {
            browserViewModel.openSettingsCategory("appearance")
        },
        onOpenSubscription = {
            browserViewModel.navigateTo(AuraDestination.Premium())
        },
        onClearCache = {
            browserViewModel.clearCacheOnly()
        },
        onClearHistory = {
            browserViewModel.clearBrowsingData(
                ClearDataOptions(
                    clearHistory = true,
                    clearCookies = false,
                    clearCache = false,
                    clearSiteStorage = false,
                    clearSiteSettings = false,
                    clearClosedTabs = false,
                    timeRange = DeleteBrowsingTimeRange.ALL_TIME
                )
            )
            veyraSearchViewModel.clearAllRecentSearches()
        },
        preferredLanguage = preferences.preferredLanguage,
        onUpdatePreferredLanguage = browserViewModel::updatePreferredLanguage,
        subscriptionStatusLabel = subscriptionStatusLabel,
        discoverUiState = discoverUiState,
        onToggleFeedInterest = { category, selected ->
            homeFeedViewModel?.onToggleInterest(category, selected)
        },
        onToggleFeedLanguage = { language, selected ->
            homeFeedViewModel?.onToggleLanguage(language, selected)
        },
        onResetFeedPersonalization = {
            homeFeedViewModel?.onResetPersonalization()
        },
        onUpdateDisplayName = { name, onSuccess, onFailure ->
            authViewModel.updateDisplayName(
                displayName = name,
                onSuccess = { onSuccess() },
                onFailure = onFailure
            )
        },
        onShowMessage = { message ->
            browserViewModel.showMessage(message)
        },
        isSuperAdmin = isSuperAdmin,
        onOpenAdminControlCenter = {
            browserViewModel.navigateTo(AuraDestination.AdminControlCenter)
        }
    )
}
