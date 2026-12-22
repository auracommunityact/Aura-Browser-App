package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.search.ProviderSearchUrlResult
import com.example.search.SearchEngineType
import com.example.search.SearchProviderCategoryResolver
import com.example.search.SearchResultCategory
import com.example.settings.ThemeMode
import com.example.ui.theme.VeyraBrowserTheme
import com.example.veyrasearch.model.VeyraAiOverview
import com.example.veyrasearch.model.VeyraAiOverviewSource
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchResultState
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.model.VeyraWebResult
import com.example.veyrasearch.ui.VeyraSearchResultsTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class VeyraSearchResultsRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun supportedCategories_matchRealProviderCapabilities() {
        assertEquals(
            listOf(
                SearchResultCategory.ALL,
                SearchResultCategory.IMAGES,
                SearchResultCategory.NEWS,
                SearchResultCategory.SHOPPING,
                SearchResultCategory.VIDEOS,
                SearchResultCategory.MAPS
            ),
            SearchProviderCategoryResolver.supportedCategories(SearchEngineType.GOOGLE)
        )
        assertEquals(
            SearchProviderCategoryResolver.supportedCategories(SearchEngineType.GOOGLE),
            SearchProviderCategoryResolver.supportedCategories(SearchEngineType.BING)
        )
        assertEquals(
            listOf(
                SearchResultCategory.ALL,
                SearchResultCategory.IMAGES,
                SearchResultCategory.NEWS,
                SearchResultCategory.VIDEOS,
                SearchResultCategory.MAPS
            ),
            SearchProviderCategoryResolver.supportedCategories(SearchEngineType.DUCKDUCKGO)
        )
        assertEquals(
            SearchProviderCategoryResolver.supportedCategories(SearchEngineType.DUCKDUCKGO),
            SearchProviderCategoryResolver.supportedCategories(SearchEngineType.YANDEX)
        )
        assertEquals(
            listOf(
                SearchResultCategory.ALL,
                SearchResultCategory.IMAGES,
                SearchResultCategory.NEWS,
                SearchResultCategory.VIDEOS
            ),
            SearchProviderCategoryResolver.supportedCategories(SearchEngineType.BRAVE)
        )
        assertEquals(
            SearchProviderCategoryResolver.supportedCategories(SearchEngineType.BRAVE),
            SearchProviderCategoryResolver.supportedCategories(SearchEngineType.YAHOO)
        )
        assertEquals(
            listOf(
                SearchResultCategory.ALL,
                SearchResultCategory.IMAGES,
                SearchResultCategory.NEWS
            ),
            SearchProviderCategoryResolver.supportedCategories(SearchEngineType.VEYRA)
        )
        assertEquals(
            listOf(SearchResultCategory.ALL),
            SearchProviderCategoryResolver.supportedCategories(SearchEngineType.CUSTOM)
        )
    }

    @Test
    fun buildCategorySearchUrl_encodesQueryAndRespectsSelectedEngineWithoutGoogleFallback() {
        val query = "kotlin compose & coroutines"

        val google = SearchProviderCategoryResolver.buildCategorySearchUrl(
            rawQuery = query,
            engine = SearchEngineType.GOOGLE,
            requestedCategory = SearchResultCategory.SHOPPING
        ) as ProviderSearchUrlResult.Resolved
        assertTrue(google.url.startsWith("https://www.google.com/search?"))
        assertTrue(google.url.contains("tbm=shop"))
        assertTrue(google.url.contains("kotlin+compose+%26+coroutines") || google.url.contains("kotlin%20compose%20%26%20coroutines"))

        val yandex = SearchProviderCategoryResolver.buildCategorySearchUrl(
            rawQuery = query,
            engine = SearchEngineType.YANDEX,
            requestedCategory = SearchResultCategory.SHOPPING
        ) as ProviderSearchUrlResult.Resolved
        assertEquals(SearchResultCategory.ALL, yandex.category)
        assertTrue(yandex.url.startsWith("https://yandex.com/search?"))
        assertFalse(yandex.url.contains("google.com"))

        val ddg = SearchProviderCategoryResolver.buildCategorySearchUrl(
            rawQuery = query,
            engine = SearchEngineType.DUCKDUCKGO,
            requestedCategory = SearchResultCategory.IMAGES
        ) as ProviderSearchUrlResult.Resolved
        assertTrue(ddg.url.startsWith("https://duckduckgo.com/?"))
        assertTrue(ddg.url.contains("iax=images"))

        val bing = SearchProviderCategoryResolver.buildCategorySearchUrl(
            rawQuery = query,
            engine = SearchEngineType.BING,
            requestedCategory = SearchResultCategory.VIDEOS
        ) as ProviderSearchUrlResult.Resolved
        assertTrue(bing.url.startsWith("https://www.bing.com/videos/search?"))

        val brave = SearchProviderCategoryResolver.buildCategorySearchUrl(
            rawQuery = query,
            engine = SearchEngineType.BRAVE,
            requestedCategory = SearchResultCategory.NEWS
        ) as ProviderSearchUrlResult.Resolved
        assertTrue(brave.url.startsWith("https://search.brave.com/news?"))

        val customTemplate = SearchProviderCategoryResolver.buildCategorySearchUrl(
            rawQuery = "android test",
            engine = SearchEngineType.CUSTOM,
            requestedCategory = SearchResultCategory.IMAGES,
            customUrlTemplate = "https://search.example.org/find?q=%s"
        ) as ProviderSearchUrlResult.Resolved
        assertEquals(SearchResultCategory.ALL, customTemplate.category)
        assertEquals("https://search.example.org/find?q=android%20test", customTemplate.url)
        assertFalse(customTemplate.url.contains("google.com"))

        val customParam = SearchProviderCategoryResolver.buildCategorySearchUrl(
            rawQuery = "android",
            engine = SearchEngineType.CUSTOM,
            customUrlTemplate = "https://search.example.org/find?term=old&lang=en"
        ) as ProviderSearchUrlResult.Resolved
        assertTrue(customParam.url.startsWith("https://search.example.org/find?"))
        assertTrue(customParam.url.contains("term=android"))
        assertTrue(customParam.url.contains("lang=en"))

        val emptyCustom = SearchProviderCategoryResolver.buildCategorySearchUrl(
            rawQuery = "android",
            engine = SearchEngineType.CUSTOM,
            customUrlTemplate = "   "
        )
        assertTrue(emptyCustom is ProviderSearchUrlResult.InvalidConfiguration)

        val invalidCustom = SearchProviderCategoryResolver.buildCategorySearchUrl(
            rawQuery = "android",
            engine = SearchEngineType.CUSTOM,
            customUrlTemplate = "javascript:alert(1)"
        )
        assertTrue(invalidCustom is ProviderSearchUrlResult.InvalidConfiguration)
    }

    @Test
    fun isSearchResultsUrlForEngine_distinguishesSerpFromDestinationLinks() {
        assertTrue(
            SearchProviderCategoryResolver.isSearchResultsUrlForEngine(
                "https://www.google.com/search?q=kotlin",
                SearchEngineType.GOOGLE
            )
        )
        assertFalse(
            SearchProviderCategoryResolver.isSearchResultsUrlForEngine(
                "https://kotlinlang.org/docs/home.html",
                SearchEngineType.GOOGLE
            )
        )
        assertTrue(
            SearchProviderCategoryResolver.isSearchResultsUrlForEngine(
                "https://yandex.com/images/search?text=cats",
                SearchEngineType.YANDEX
            )
        )
        assertFalse(
            SearchProviderCategoryResolver.isSearchResultsUrlForEngine(
                "https://en.wikipedia.org/wiki/Cat",
                SearchEngineType.YANDEX
            )
        )
        assertTrue(
            SearchProviderCategoryResolver.isSearchResultsUrlForEngine(
                "https://search.brave.com/news?q=ai",
                SearchEngineType.BRAVE
            )
        )
        assertFalse(
            SearchProviderCategoryResolver.isSearchResultsUrlForEngine(
                "https://www.bing.com/search?q=ai",
                SearchEngineType.BRAVE
            )
        )
        assertTrue(
            SearchProviderCategoryResolver.isSearchResultsUrlForEngine(
                "https://search.example.org/find?q=test",
                SearchEngineType.CUSTOM,
                customUrlTemplate = "https://search.example.org/find?q=%s"
            )
        )
        assertFalse(
            SearchProviderCategoryResolver.isSearchResultsUrlForEngine(
                "https://destination.example.net/article",
                SearchEngineType.CUSTOM,
                customUrlTemplate = "https://search.example.org/find?q=%s"
            )
        )
    }

    @Test(timeout = 20_000L)
    fun veyraResults_hidesAiOverviewWhenNull_andSupportsExpandAndNewTabMenu() {
        var openedUrl: String? = null
        var openedInNewTabUrl: String? = null
        val sampleResult = VeyraWebResult(
            id = "res-1",
            title = "Kotlin Coroutines Guide",
            url = "https://kotlinlang.org/docs/coroutines-guide.html",
            displayDomain = "kotlinlang.org",
            snippet = "Short summary about structured concurrency in Kotlin.",
            description = "Detailed documentation covering dispatchers, Flow, channels, cancellation, and exception handling."
        )
        val uiState = VeyraSearchUiState(
            searchQuery = "kotlin coroutines",
            activeCategory = VeyraSearchCategory.WEB,
            resultsState = VeyraSearchResultState.Success(
                query = "kotlin coroutines",
                category = VeyraSearchCategory.WEB,
                webResults = listOf(sampleResult),
                totalResults = 1,
                page = 1,
                totalPages = 1,
                aiOverview = null
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraSearchResultsTab(
                    uiState = uiState,
                    isDesktopLayout = false,
                    onQueryChange = {},
                    onSubmitSearch = {},
                    onSelectCategory = {},
                    onToggleFiltersPanel = {},
                    onUpdateSafeSearch = {},
                    onUpdateTimeRange = {},
                    onUpdateSortOrder = {},
                    onUpdateRegionCode = {},
                    onSelectPage = {},
                    onToggleSaveSearch = {},
                    onOpenUrlInBrowser = { openedUrl = it },
                    onOpenUrlInNewTab = { openedInNewTabUrl = it },
                    onOpenWebmaster = {},
                    selectedSearchEngine = SearchEngineType.VEYRA
                )
            }
        }
        composeRule.waitForIdle()

        // AI Overview must stay hidden when no real provider supplies it
        assertTrue(composeRule.onAllNodesWithTag("veyra_search_ai_overview").fetchSemanticsNodes().isEmpty())
        // Category strip displays VEYRA-supported verticals only (All, Images, News)
        composeRule.onNodeWithTag("veyra_search_category_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_category_all").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_category_images").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_category_news").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("veyra_search_category_shopping").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("veyra_search_category_videos").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("veyra_search_category_maps").fetchSemanticsNodes().isEmpty())

        // Expandable Show more/less reveals extra description text
        composeRule.onNodeWithText("Show more").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_result_expanded_snippet").assertIsDisplayed()
        composeRule.onNodeWithText("Show less").assertIsDisplayed()

        // Three-dot menu opens link in new tab
        composeRule.onNodeWithTag("veyra_result_menu_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_result_open_new_tab").performClick()
        composeRule.waitForIdle()
        assertEquals(sampleResult.url, openedInNewTabUrl)

        // Clicking title opens in browser
        composeRule.onNodeWithText("Kotlin Coroutines Guide").performClick()
        assertEquals(sampleResult.url, openedUrl)
    }

    @Test(timeout = 20_000L)
    fun aiOverviewAndDarkTheme_renderWhenRealProviderSuppliesContent() {
        var openedSource: String? = null
        var audioPlayed = false
        val uiState = VeyraSearchUiState(
            searchQuery = "jetpack compose",
            activeCategory = VeyraSearchCategory.WEB,
            resultsState = VeyraSearchResultState.Success(
                query = "jetpack compose",
                category = VeyraSearchCategory.WEB,
                webResults = emptyList(),
                totalResults = 0,
                aiOverview = VeyraAiOverview(
                    summary = "Jetpack Compose is Android's modern declarative UI toolkit built with Kotlin.",
                    emphasizedPhrases = listOf("declarative UI toolkit"),
                    sources = listOf(
                        VeyraAiOverviewSource(
                            title = "Android Developers",
                            url = "https://developer.android.com/compose",
                            domain = "developer.android.com"
                        )
                    ),
                    supportsAudioPlayback = true
                )
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                VeyraSearchResultsTab(
                    uiState = uiState,
                    isDesktopLayout = false,
                    onQueryChange = {},
                    onSubmitSearch = {},
                    onSelectCategory = {},
                    onToggleFiltersPanel = {},
                    onUpdateSafeSearch = {},
                    onUpdateTimeRange = {},
                    onUpdateSortOrder = {},
                    onUpdateRegionCode = {},
                    onSelectPage = {},
                    onToggleSaveSearch = {},
                    onOpenUrlInBrowser = { openedSource = it },
                    onOpenWebmaster = {},
                    onPlayAiOverviewAudio = { audioPlayed = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("veyra_search_ai_overview").assertIsDisplayed()
        composeRule.onNodeWithText("AI Overview").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_ai_overview_audio").performClick()
        assertTrue(audioPlayed)
        composeRule.onNodeWithText("Android Developers").performClick()
        assertEquals("https://developer.android.com/compose", openedSource)
    }

    @Test(timeout = 20_000L)
    fun externalProviderMode_showsSupportedCategoriesAndPreservesQuery_andCustomErrorWithoutGoogleFallback() {
        var selectedEngine by mutableStateOf(SearchEngineType.DUCKDUCKGO)
        var providerError by mutableStateOf<String?>(null)
        var providerUrl by mutableStateOf<String?>("https://duckduckgo.com/?q=privacy+tools")
        var lastCategorySwitch: Pair<String, SearchResultCategory>? = null
        val uiState = VeyraSearchUiState(searchQuery = "privacy tools")

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraSearchResultsTab(
                    uiState = uiState,
                    isDesktopLayout = false,
                    onQueryChange = {},
                    onSubmitSearch = {},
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
                    selectedSearchEngine = selectedEngine,
                    activeProviderCategory = SearchResultCategory.ALL,
                    providerResultsUrl = providerUrl,
                    providerResultsTabId = null,
                    providerErrorMessage = providerError,
                    onSubmitProviderSearch = { _, _ -> },
                    onSelectProviderCategory = { cat -> lastCategorySwitch = uiState.searchQuery to cat }
                )
            }
        }
        composeRule.waitForIdle()

        // DuckDuckGo exposes All, Images, News, Videos, Maps (no Shopping)
        composeRule.onNodeWithTag("veyra_search_category_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_category_videos").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_category_maps").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("veyra_search_category_shopping").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag("veyra_search_category_videos").performClick()
        assertEquals("privacy tools" to SearchResultCategory.VIDEOS, lastCategorySwitch)

        // Switching to invalid Custom Search URL shows configuration error instead of falling back to Google
        composeRule.runOnIdle {
            selectedEngine = SearchEngineType.CUSTOM
            providerUrl = null
            providerError = "No Custom Search URL is configured. Set one in Settings → Basics → Search Engine."
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_search_error_state").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("veyra_search_category_images").fetchSemanticsNodes().isEmpty())
    }
}
