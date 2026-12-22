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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.AuthSessionState
import com.example.auth.AuthViewModel
import com.example.navigation.AuraDestination
import com.example.ui.BrowserViewModel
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
    onSetReturnToVeyraSearchProfileAfterAuth: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by veyraSearchViewModel.uiState.collectAsStateWithLifecycle()
    val signedInUser = (authSessionState as? AuthSessionState.Authenticated)?.user

    LaunchedEffect(signedInUser?.uid) {
        veyraSearchViewModel.bindAuthenticatedUser(signedInUser?.uid)
    }

    LaunchedEffect(Unit) {
        veyraSearchViewModel.syncIndexIfNeeded(force = true)
    }

    LaunchedEffect(uiState.activeTab, signedInUser?.uid) {
        if (uiState.activeTab == VeyraSearchTab.PROFILE) {
            veyraSearchViewModel.loadDeveloperPortal(force = true)
            veyraSearchViewModel.loadAccountAndAdmin(force = true)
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

    LaunchedEffect(destination.initialQuery, destination.initialTab) {
        if (destination.initialQuery.isNotBlank()) {
            veyraSearchViewModel.applyInitialRoute(
                tab = destination.initialTab,
                initialQuery = destination.initialQuery
            )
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
                veyraSearchViewModel.submitSearch(
                    rawQuery = spoken,
                    category = uiState.activeCategory,
                    page = 1
                )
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
        onSubmitSearch = veyraSearchViewModel::submitSearch,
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
        onVoiceSearchClick = launchVoiceSearch
    )
}
