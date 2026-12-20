package com.example.veyrasearch.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.AuthSessionState
import com.example.auth.AuthViewModel
import com.example.navigation.AuraDestination
import com.example.ui.BrowserViewModel
import com.example.veyrasearch.model.VeyraSearchTab
import com.example.veyrasearch.viewmodel.VeyraSearchViewModel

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
    val uiState by veyraSearchViewModel.uiState.collectAsStateWithLifecycle()
    val signedInUser = (authSessionState as? AuthSessionState.Authenticated)?.user

    LaunchedEffect(signedInUser?.uid) {
        veyraSearchViewModel.bindAuthenticatedUser(signedInUser?.uid)
    }

    LaunchedEffect(Unit) {
        veyraSearchViewModel.refreshIndexStats()
    }

    LaunchedEffect(destination.initialQuery) {
        if (destination.initialQuery.isNotBlank()) {
            veyraSearchViewModel.applyInitialRoute(
                tab = destination.initialTab,
                initialQuery = destination.initialQuery
            )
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
        onVerifyWebsite = veyraSearchViewModel::verifySelectedWebsite,
        onRegenerateToken = veyraSearchViewModel::regenerateTokenForSelectedSite,
        onRetryWebmasterSync = veyraSearchViewModel::retryWebmasterSync,
        onDismissWebmasterBanner = veyraSearchViewModel::dismissWebmasterBanner,
        onUpdateRemovalTargetUrl = veyraSearchViewModel::updateRemovalTargetUrl,
        onUpdateRemovalReason = veyraSearchViewModel::updateRemovalReason,
        onSubmitRemovalRequest = veyraSearchViewModel::submitRemovalRequest,
        onRunCrawler = veyraSearchViewModel::runCrawlerForSelectedSite,
        onRetryFailedJobs = veyraSearchViewModel::retryFailedJobsForSelectedSite,
        onRefreshIndexStatus = veyraSearchViewModel::refreshIndexStats
    )
}
