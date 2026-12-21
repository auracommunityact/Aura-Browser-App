package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import com.example.search.SearchEngineType
import com.example.search.SearchManager
import com.example.search.SearchResolutionResult
import com.example.settings.BrowserPreferences
import com.example.ui.home.HomeScreen
import com.example.ui.theme.VeyraBrowserTheme
import com.example.veyrasearch.data.Phase1LocalWebmasterRepository
import com.example.veyrasearch.data.VeyraSearchApiClient
import com.example.veyrasearch.data.VeyraSearchApiResponse
import com.example.veyrasearch.model.VeyraIndexStats
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchFilters
import com.example.veyrasearch.model.VeyraSearchResultState
import com.example.veyrasearch.model.VeyraSearchTab
import com.example.veyrasearch.model.VeyraWebResult
import com.example.veyrasearch.viewmodel.VeyraSearchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class VeyraSearchUnifiedIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun searchEngines_includeAllRequiredEnginesAndResolveYahooAndVeyra() {
        val names = SearchEngineType.entries.map { it.displayName }.toSet()
        assertTrue(names.contains("VEYRA Search"))
        assertTrue(names.contains("Google"))
        assertTrue(names.contains("Bing"))
        assertTrue(names.contains("DuckDuckGo"))
        assertTrue(names.contains("Yahoo"))
        assertTrue(names.contains("Brave Search"))
        assertTrue(names.contains("Yandex"))
        assertTrue(names.contains("Custom Search Engine"))

        val yahooResolved = SearchManager.resolveSearchOrUrl(
            rawInput = "veyra browser",
            engine = SearchEngineType.YAHOO,
            preferHttps = true
        ) as SearchResolutionResult.Resolved
        assertFalse(yahooResolved.isDirectUrl)
        assertEquals("https://search.yahoo.com/search?p=veyra%20browser", yahooResolved.targetUrl)

        val veyraQuery = SearchManager.resolveSearchOrUrl(
            rawInput = "privacy roadmap",
            engine = SearchEngineType.VEYRA,
            preferHttps = true
        ) as SearchResolutionResult.Resolved
        assertFalse(veyraQuery.isDirectUrl)
        assertEquals("privacy roadmap", veyraQuery.normalizedInput)

        val veyraUrl = SearchManager.resolveSearchOrUrl(
            rawInput = "https://auracommunityact.me",
            engine = SearchEngineType.VEYRA,
            preferHttps = true
        ) as SearchResolutionResult.Resolved
        assertTrue(veyraUrl.isDirectUrl)
        assertEquals("https://auracommunityact.me", veyraUrl.targetUrl)

        assertEquals(SearchEngineType.VEYRA, SearchEngineType.fromRaw("VEYRA"))
        assertEquals(SearchEngineType.YAHOO, SearchEngineType.fromRaw("YAHOO"))
    }

    @Test
    fun viewModel_handlesOfflineStateRelatedSearchesIncognitoHistoryAndOmniboxSuggestions() = runTest {
        val recordedHistory = mutableListOf<String>()
        var isOnline = false

        val fakeClient = object : VeyraSearchApiClient {
            override val isConfigured: Boolean = true

            override suspend fun search(
                query: String,
                category: VeyraSearchCategory,
                filters: VeyraSearchFilters,
                page: Int
            ): VeyraSearchApiResponse {
                return VeyraSearchApiResponse.Success(
                    webResults = listOf(
                        VeyraWebResult(
                            id = "1",
                            title = "VEYRA Browser — Privacy Architecture",
                            url = "https://auracommunityact.me/privacy",
                            displayDomain = "auracommunityact.me",
                            snippet = "Privacy-first architecture built on GeckoView."
                        ),
                        VeyraWebResult(
                            id = "2",
                            title = "VEYRA Browser | Release Roadmap",
                            url = "https://auracommunityact.me/roadmap",
                            displayDomain = "auracommunityact.me",
                            snippet = "Independent search roadmap and milestones."
                        )
                    ),
                    totalResults = 2,
                    page = page,
                    totalPages = 1,
                    hasNextPage = false
                )
            }

            override suspend fun suggest(query: String): List<String> {
                return listOf("Privacy Architecture", "Release Roadmap")
            }

            override suspend fun fetchIndexStats(): VeyraIndexStats? = null
        }

        val vm = VeyraSearchViewModel(
            searchApiClient = fakeClient,
            webmasterRepository = Phase1LocalWebmasterRepository(),
            onRecordRecentSearch = { recordedHistory += it },
            isOnlineCheck = { isOnline }
        )

        // Offline search reports dedicated offline state
        vm.submitSearch("privacy", recordHistory = true)
        advanceUntilIdle()
        val offlineState = vm.uiState.value.resultsState
        assertTrue(offlineState is VeyraSearchResultState.Error)
        assertTrue((offlineState as VeyraSearchResultState.Error).isOffline)

        // Online incognito search returns results + real-title related searches without recording history
        isOnline = true
        recordedHistory.clear()
        vm.submitSearch("privacy", recordHistory = false)
        advanceUntilIdle()
        val successState = vm.uiState.value.resultsState
        assertTrue(successState is VeyraSearchResultState.Success)
        val ok = successState as VeyraSearchResultState.Success
        assertEquals(2, ok.webResults.size)
        assertTrue(ok.relatedSearches.any { it.contains("Privacy Architecture") || it.contains("Release Roadmap") })
        assertTrue(recordedHistory.isEmpty())

        // Live omnibox suggestions return backend results when online
        val suggestions = vm.fetchSuggestionsForOmnibox("pr")
        assertEquals(listOf("Privacy Architecture", "Release Roadmap"), suggestions)
    }

    @Test
    fun homeScreen_rendersUnifiedFourSectionNavWithoutStandaloneLaunchButtonOrBottomBar() {
        val clickedTabs = mutableListOf<VeyraSearchTab>()
        val submitted = mutableListOf<String>()

        composeRule.setContent {
            VeyraBrowserTheme {
                HomeScreen(
                    preferences = BrowserPreferences(searchEngine = SearchEngineType.VEYRA),
                    isPrivate = false,
                    tabCount = 1,
                    recentHistory = emptyList(),
                    bookmarks = emptyList(),
                    unreadNotificationCount = 0,
                    onSearchSubmit = {
                        submitted += it
                        true
                    },
                    onVoiceSearchClick = {},
                    onOpenUrl = {},
                    onNewTab = {},
                    onOpenTabs = {},
                    onOpenLibrary = {},
                    onOpenNotificationCenter = {},
                    onOpenWebsitePermissions = {},
                    onOpenSettings = {},
                    onOpenVeyraSection = { clickedTabs += it },
                    veyraSearchSuggestions = listOf("VEYRA Privacy", "VEYRA Roadmap")
                )
            }
        }

        // Old standalone button & duplicate bottom bars must not exist
        composeRule.onNodeWithTag("home_veyra_search_button").assertDoesNotExist()
        composeRule.onNodeWithTag("bottom_nav_home").assertDoesNotExist()
        composeRule.onNodeWithTag("veyra_search_mobile_bottom_nav").assertDoesNotExist()

        // Unified 4-section bottom nav bar is displayed, anchored below the feed list, and dispatches tabs
        composeRule.onNodeWithTag("home_unified_nav_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("home_unified_nav_home").assertIsDisplayed().assertIsSelected()

        val initialBarBounds = composeRule.onNodeWithTag("home_unified_nav_strip").getUnclippedBoundsInRoot()
        val feedBounds = composeRule.onNodeWithTag("home_v2_feed_list").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected bottom nav top (${initialBarBounds.top}) to sit at or below feed bottom (${feedBounds.bottom})",
            initialBarBounds.top >= feedBounds.bottom
        )

        // Scrolling the homepage feed must not move the fixed bottom navigation bar
        composeRule.onNodeWithTag("home_v2_feed_list").performScrollToIndex(3)
        composeRule.waitForIdle()
        val scrolledBarBounds = composeRule.onNodeWithTag("home_unified_nav_strip").getUnclippedBoundsInRoot()
        assertEquals(initialBarBounds.top, scrolledBarBounds.top)
        assertEquals(initialBarBounds.bottom, scrolledBarBounds.bottom)

        composeRule.onNodeWithTag("home_unified_nav_search").performClick()
        composeRule.onNodeWithTag("home_unified_nav_webmaster").performClick()
        composeRule.onNodeWithTag("home_unified_nav_profile").performClick()
        assertEquals(
            listOf(VeyraSearchTab.SEARCH, VeyraSearchTab.WEBMASTER, VeyraSearchTab.PROFILE),
            clickedTabs
        )

        // Scroll back to top to verify search bar placeholder & suggestions still work
        composeRule.onNodeWithTag("home_v2_feed_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Search with VEYRA Search or type URL").assertIsDisplayed()
        composeRule.onNodeWithTag("home_search_input").performTextInput("vey")
        composeRule.onNodeWithText("VEYRA Privacy").assertIsDisplayed()
        composeRule.onAllNodesWithTag("ntp_veyra_suggestion_row")[0].performClick()
        assertEquals(listOf("VEYRA Privacy"), submitted)
    }
}
