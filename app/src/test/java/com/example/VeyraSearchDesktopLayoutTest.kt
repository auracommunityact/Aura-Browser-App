package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.AuthSessionState
import com.example.settings.ThemeMode
import com.example.ui.theme.VeyraBrowserTheme
import com.example.veyrasearch.model.VeyraSearchTab
import com.example.veyrasearch.ui.VeyraSearchShellScreen
import com.example.veyrasearch.viewmodel.VeyraSearchViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1024dp-h768dp-land")
class VeyraSearchDesktopLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test(timeout = 20_000L)
    fun desktopShell_rendersTopNavBarInsteadOfBottomNavAndSwitchesAllTabs() {
        val viewModel = VeyraSearchViewModel()

        composeRule.setContent {
            val uiState = viewModel.uiState.collectAsStateWithLifecycle().value
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraSearchShellScreen(
                    uiState = uiState,
                    authSessionState = AuthSessionState.Unauthenticated,
                    isAuthBusy = false,
                    authError = null,
                    onBackToBrowser = {},
                    onSelectTab = viewModel::selectTab,
                    onHandleInternalBack = viewModel::handleBackPress,
                    onHomeQueryChange = viewModel::updateHomeDraftQuery,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onSubmitSearch = viewModel::submitSearch,
                    onSelectCategory = viewModel::selectSearchCategory,
                    onToggleFiltersPanel = viewModel::toggleFiltersPanel,
                    onUpdateSafeSearch = viewModel::updateSafeSearch,
                    onUpdateTimeRange = viewModel::updateTimeRange,
                    onUpdateSortOrder = viewModel::updateSortOrder,
                    onUpdateRegionCode = viewModel::updateRegionCode,
                    onSelectPage = viewModel::selectPage,
                    onToggleSaveSearch = viewModel::toggleSaveSearch,
                    onRemoveSavedSearch = viewModel::removeSavedSearch,
                    onToggleSaveSearchHistory = viewModel::setSaveSearchHistoryEnabled,
                    onRemoveRecentSearch = viewModel::removeRecentSearchItem,
                    onClearRecentSearches = viewModel::clearAllRecentSearches,
                    onOpenUrlInBrowser = {},
                    onSetWebmasterAddFormVisible = viewModel::setWebmasterAddFormVisible,
                    onUpdateWebmasterDomainInput = viewModel::updateWebmasterDomainInput,
                    onSubmitWebsiteDraft = viewModel::submitWebsiteDraft,
                    onSelectSubmittedSite = viewModel::selectSubmittedSite,
                    onSelectVerificationMethod = viewModel::selectVerificationMethod,
                    onUpdateSitemapInput = viewModel::updateSitemapInput,
                    onSubmitSitemapDraft = viewModel::submitSitemapDraft,
                    onUpdateInspectionUrl = viewModel::updateInspectionUrl,
                    onSubmitUrlInspection = viewModel::submitUrlInspection,
                    onRequestCrawl = viewModel::requestCrawlForSelectedSite,
                    onCopyText = { _, _ -> },
                    onContinueWithGoogle = {},
                    onOpenEmailLogin = {},
                    onOpenSignup = {},
                    onOpenAccountSettings = {},
                    onSignOut = {},
                    onRequestApiKey = viewModel::requestDeveloperApiKey,
                    onDismissDevPortalNotice = viewModel::dismissDeveloperPortalNotice
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("veyra_search_desktop_top_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_mobile_bottom_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("veyra_nav_tab_home").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_nav_tab_search").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_nav_tab_webmaster").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_nav_tab_profile").assertIsDisplayed()

        composeRule.onNodeWithTag("veyra_nav_tab_webmaster").performClick()
        composeRule.waitForIdle()
        assertEquals(VeyraSearchTab.WEBMASTER, viewModel.uiState.value.activeTab)
        composeRule.onNodeWithTag("veyra_search_webmaster_tab").assertIsDisplayed()
    }
}
