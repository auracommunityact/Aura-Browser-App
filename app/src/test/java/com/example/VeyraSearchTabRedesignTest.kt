package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.AuthSessionState
import com.example.settings.ThemeMode
import com.example.ui.theme.VeyraBrowserTheme
import com.example.veyrasearch.data.VeyraSearchApiClient
import com.example.veyrasearch.data.VeyraSearchApiResponse
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchFilters
import com.example.veyrasearch.model.VeyraSearchResultState
import com.example.veyrasearch.model.VeyraSearchTab
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.ui.VeyraSearchResultsTab
import com.example.veyrasearch.ui.VeyraSearchShellScreen
import com.example.veyrasearch.viewmodel.VeyraSearchViewModel
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class VeyraSearchTabRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeSuggestClient(
        private val suggestionsByQuery: Map<String, List<String>> = emptyMap(),
        private val shouldFail: Boolean = false,
        private val delayMs: Long = 0L
    ) : VeyraSearchApiClient {
        override val isConfigured: Boolean = true
        var lastSearchedQuery: String? = null

        override suspend fun search(
            query: String,
            category: VeyraSearchCategory,
            filters: VeyraSearchFilters,
            page: Int
        ): VeyraSearchApiResponse {
            lastSearchedQuery = query
            return VeyraSearchApiResponse.Success(
                page = page,
                totalResults = 0,
                totalPages = 1,
                hasNextPage = false
            )
        }

        override suspend fun suggest(query: String): List<String> {
            if (delayMs > 0L) delay(delayMs)
            if (shouldFail) throw IllegalStateException("Network error")
            return suggestionsByQuery[query.lowercase()].orEmpty()
        }
    }

    @Test(timeout = 20_000L)
    fun mobileSearchTab_hidesHeaderAndDisplaysOnlySearchInputAndVoiceIcon() {
        val viewModel = VeyraSearchViewModel()
        viewModel.selectTab(VeyraSearchTab.SEARCH)
        var voiceClicked = false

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
                    onDismissDevPortalNotice = viewModel::dismissDeveloperPortalNotice,
                    onVoiceSearchClick = { voiceClicked = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Header / back button / toolbar completely removed on Search tab
        composeRule.onNodeWithTag("veyra_search_mobile_top_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("veyra_search_back_button").assertDoesNotExist()

        // Search bar starts right at the top with "Search" placeholder and mic icon
        val barBounds = composeRule.onNodeWithTag("veyra_search_bar_container").getUnclippedBoundsInRoot()
        assertTrue("Search bar should start at the top", barBounds.top <= 24.dp)
        composeRule.onNode(
            androidx.compose.ui.test.hasText("Search") and
                androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("veyra_search_bar_container")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_voice_btn").assertIsDisplayed().performClick()
        assertTrue(voiceClicked)

        // Forbidden extra controls must not exist
        composeRule.onNodeWithTag("veyra_search_save_query_btn").assertDoesNotExist()
        composeRule.onNodeWithTag("veyra_search_filters_toggle").assertDoesNotExist()
        composeRule.onNodeWithTag("veyra_search_tab_submit").assertDoesNotExist()
        composeRule.onNodeWithTag("veyra_search_category_web").assertDoesNotExist()

        // Empty history state shown cleanly when there are no recent searches
        composeRule.onNodeWithTag("veyra_search_history_empty").assertIsDisplayed()
        composeRule.onNodeWithText("No recent searches").assertIsDisplayed()
    }

    @Test(timeout = 20_000L)
    fun emptyInputShowsRecentHistoryAndTappingItemExecutesSearch() {
        val fakeClient = FakeSuggestClient()
        var submitted: String? = null
        val uiState = VeyraSearchUiState(
            activeTab = VeyraSearchTab.SEARCH,
            searchQuery = "",
            recentSearches = listOf("kotlin compose", "open source browser"),
            resultsState = VeyraSearchResultState.Idle
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                VeyraSearchResultsTab(
                    uiState = uiState,
                    isDesktopLayout = false,
                    onQueryChange = {},
                    onSubmitSearch = { submitted = it },
                    onSelectCategory = {},
                    onToggleFiltersPanel = {},
                    onUpdateSafeSearch = {},
                    onUpdateTimeRange = {},
                    onUpdateSortOrder = {},
                    onUpdateRegionCode = {},
                    onSelectPage = {},
                    onToggleSaveSearch = {},
                    onOpenUrlInBrowser = {},
                    onOpenWebmaster = {},
                    onVoiceSearchClick = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("veyra_search_recent_history").assertIsDisplayed()
        val rows = composeRule.onAllNodesWithTag("veyra_search_history_row")
        assertEquals(2, rows.fetchSemanticsNodes().size)
        composeRule.onNodeWithText("kotlin compose").assertIsDisplayed().performClick()
        assertEquals("kotlin compose", submitted)
        assertEquals(null, fakeClient.lastSearchedQuery)
    }

    @Test(timeout = 20_000L)
    fun typingReplacesHistoryWithSuggestionsLoadingEmptyAndErrorStates() {
        var state by mutableStateOf(
            VeyraSearchUiState(
                activeTab = VeyraSearchTab.SEARCH,
                searchQuery = "",
                recentSearches = listOf("saved history item"),
                resultsState = VeyraSearchResultState.Idle
            )
        )
        var submittedQuery: String? = null

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraSearchResultsTab(
                    uiState = state,
                    isDesktopLayout = false,
                    onQueryChange = { q -> state = state.copy(searchQuery = q) },
                    onSubmitSearch = { q ->
                        submittedQuery = q
                        state = state.copy(
                            searchQuery = q,
                            resultsState = VeyraSearchResultState.Loading(q, VeyraSearchCategory.WEB)
                        )
                    },
                    onSelectCategory = {},
                    onToggleFiltersPanel = {},
                    onUpdateSafeSearch = {},
                    onUpdateTimeRange = {},
                    onUpdateSortOrder = {},
                    onUpdateRegionCode = {},
                    onSelectPage = {},
                    onToggleSaveSearch = {},
                    onOpenUrlInBrowser = {},
                    onOpenWebmaster = {},
                    onVoiceSearchClick = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("saved history item").assertIsDisplayed()

        // 1. Typing + loading state
        state = state.copy(searchQuery = "ve", isSuggestionsLoading = true, searchSuggestions = emptyList())
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_search_suggestions_loading").assertIsDisplayed()
        composeRule.onNodeWithText("saved history item").assertDoesNotExist()

        // 2. Suggestions returned -> tapping executes search
        state = state.copy(
            isSuggestionsLoading = false,
            searchSuggestions = listOf("veyra browser", "veyra search engine")
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_search_suggestions_list").assertIsDisplayed()
        composeRule.onNodeWithText("veyra search engine").assertIsDisplayed().performClick()
        assertEquals("veyra search engine", submittedQuery)

        // 3. Clearing returns to history; empty suggestions shows clean empty state
        composeRule.onNodeWithTag("veyra_search_tab_input").performTextClearance()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("saved history item").assertIsDisplayed()

        composeRule.onNodeWithTag("veyra_search_tab_input").performTextInput("zzzz")
        state = state.copy(isSuggestionsLoading = false, searchSuggestions = emptyList(), suggestionsError = null)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_search_suggestions_empty").assertIsDisplayed()
        composeRule.onNodeWithText("No suggestions found").assertIsDisplayed()

        // 4. Failed suggestions handled gracefully while keyboard submit still works
        state = state.copy(suggestionsError = "Suggestions unavailable right now")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_search_suggestions_error").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_tab_input").performImeAction()
        assertEquals("zzzz", submittedQuery)
    }
}
