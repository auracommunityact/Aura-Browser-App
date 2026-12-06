package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.browser.GeckoRuntimeProvider
import com.example.search.SearchEngineType
import com.example.search.SearchManager
import com.example.search.SearchResolutionResult
import com.example.search.SearchSubmissionGuard
import com.example.settings.BrowserPreferences
import com.example.tabs.BrowserTab
import com.example.ui.browser.BrowserScreen
import com.example.ui.home.HomeScreen
import com.example.ui.theme.VeyraBrowserTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraSearchCrashAndManagerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `GeckoRuntimeProvider buildRuntimeSettings does not throw IllegalStateException at default 100 percent zoom`() {
        // Regression test for the primary Home screen search crash:
        // Previously calling automaticFontSizeAdjustment(true).fontSizeFactor(1.0f) threw
        // IllegalStateException("Not allowed when automatic font size adjustment is enabled").
        val defaultPrefs = BrowserPreferences(pageZoomPercent = 100)
        val settings = GeckoRuntimeProvider.buildRuntimeSettings(defaultPrefs)

        assertTrue(settings.automaticFontSizeAdjustment)
    }

    @Test
    fun `GeckoRuntimeProvider buildRuntimeSettings applies custom zoom factors safely`() {
        for (zoom in listOf(75, 115, 125, 150)) {
            val settings = GeckoRuntimeProvider.buildRuntimeSettings(BrowserPreferences(pageZoomPercent = zoom))
            assertFalse(settings.automaticFontSizeAdjustment)
            assertEquals(zoom / 100f, settings.fontSizeFactor, 0.001f)
        }
    }

    @Test
    fun `SearchManager resolves Google, YouTube, Hindi, Hinglish, spaces, and special characters safely`() {
        val googleQuery = SearchManager.resolveSearchOrUrl("google", SearchEngineType.GOOGLE)
        assertTrue(googleQuery is SearchResolutionResult.Resolved)
        assertEquals(
            "https://www.google.com/search?q=google",
            (googleQuery as SearchResolutionResult.Resolved).targetUrl
        )

        val youtubeQuery = SearchManager.resolveSearchOrUrl("youtube", SearchEngineType.GOOGLE)
        assertTrue(youtubeQuery is SearchResolutionResult.Resolved)
        assertEquals("youtube", Uri.parse((youtubeQuery as SearchResolutionResult.Resolved).targetUrl).getQueryParameter("q"))

        val youtubeUrl = SearchManager.resolveSearchOrUrl("youtube.com", SearchEngineType.GOOGLE)
        assertTrue(youtubeUrl is SearchResolutionResult.Resolved)
        assertEquals("https://youtube.com", (youtubeUrl as SearchResolutionResult.Resolved).targetUrl)
        assertTrue(youtubeUrl.isDirectUrl)

        val hindiQuery = SearchManager.resolveSearchOrUrl("भारत का मौसम समाचार", SearchEngineType.GOOGLE)
        assertTrue(hindiQuery is SearchResolutionResult.Resolved)
        val hindiParsed = Uri.parse((hindiQuery as SearchResolutionResult.Resolved).targetUrl)
        assertEquals("भारत का मौसम समाचार", hindiParsed.getQueryParameter("q"))

        val hinglishQuery = SearchManager.resolveSearchOrUrl("aaj ka cricket match score", SearchEngineType.GOOGLE)
        assertTrue(hinglishQuery is SearchResolutionResult.Resolved)
        val hinglishParsed = Uri.parse((hinglishQuery as SearchResolutionResult.Resolved).targetUrl)
        assertEquals("aaj ka cricket match score", hinglishParsed.getQueryParameter("q"))

        val specialChars = "c++ & rust? #1 100% / test=yes"
        val specialResult = SearchManager.resolveSearchOrUrl(specialChars, SearchEngineType.GOOGLE)
        assertTrue(specialResult is SearchResolutionResult.Resolved)
        val specialParsed = Uri.parse((specialResult as SearchResolutionResult.Resolved).targetUrl)
        assertEquals(specialChars, specialParsed.getQueryParameter("q"))
    }

    @Test
    fun `SearchManager rejects empty input, bounds very long queries, and neutralizes unsafe schemes`() {
        assertEquals(SearchResolutionResult.Empty, SearchManager.resolveSearchOrUrl(""))
        assertEquals(SearchResolutionResult.Empty, SearchManager.resolveSearchOrUrl("   \n\t  "))

        val hugeQuery = "veyra ".repeat(1000)
        val longResult = SearchManager.resolveSearchOrUrl(hugeQuery, SearchEngineType.GOOGLE)
        assertTrue(longResult is SearchResolutionResult.Resolved)
        val resolved = longResult as SearchResolutionResult.Resolved
        assertTrue(resolved.normalizedInput.length <= SearchManager.MAX_QUERY_LENGTH)

        val jsAttempt = SearchManager.resolveSearchOrUrl("javascript:alert(1)", SearchEngineType.GOOGLE)
        assertTrue(jsAttempt is SearchResolutionResult.Resolved)
        assertFalse((jsAttempt as SearchResolutionResult.Resolved).isDirectUrl)
        assertTrue(jsAttempt.targetUrl.startsWith("https://www.google.com/search"))
    }

    @Test
    fun `SearchManager supports Google, Bing, DuckDuckGo, and Brave Search`() {
        val query = "privacy browser"
        val expectedAuthorities = mapOf(
            SearchEngineType.GOOGLE to "www.google.com",
            SearchEngineType.BING to "www.bing.com",
            SearchEngineType.DUCKDUCKGO to "duckduckgo.com",
            SearchEngineType.BRAVE to "search.brave.com"
        )
        expectedAuthorities.forEach { (engine, authority) ->
            val result = SearchManager.resolveSearchOrUrl(query, engine) as SearchResolutionResult.Resolved
            val parsed = Uri.parse(result.targetUrl)
            assertEquals("https", parsed.scheme)
            assertEquals(authority, parsed.authority)
            assertEquals(query, parsed.getQueryParameter("q"))
        }
    }

    @Test
    fun `SearchSubmissionGuard prevents rapid repeated duplicate submissions`() {
        var clockMs = 1_000L
        val guard = SearchSubmissionGuard(duplicateWindowMs = 350L, nowProvider = { clockMs })

        assertTrue(guard.tryAcquire("youtube"))
        // While in flight, duplicate or even another query is blocked
        assertFalse(guard.tryAcquire("youtube"))
        guard.release()

        // Immediately repeating the same query within 350ms is debounced
        clockMs += 100L
        assertFalse(guard.tryAcquire("youtube"))

        // After the debounce window passes, submission is allowed again
        clockMs += 400L
        assertTrue(guard.tryAcquire("youtube"))
        guard.release()
    }

    @Test
    fun `SearchManager detects offline connectivity state cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        shadowOf(cm).setDefaultNetworkActive(false)
        shadowOf(cm).setActiveNetworkInfo(null)
        // Even if Robolectric network mock reports offline or unavailable, method never throws
        val result = runCatching { SearchManager.isNetworkAvailable(context) }
        assertTrue(result.isSuccess)
    }

    @Test
    fun `HomeScreen search bar handles typing, clear, submit, engine switching, and state restoration`() {
        val restorationTester = StateRestorationTester(composeRule)
        var submittedQueries = mutableListOf<String>()
        var selectedEngine = SearchEngineType.GOOGLE

        restorationTester.setContent {
            VeyraBrowserTheme {
                HomeScreen(
                    preferences = BrowserPreferences(searchEngine = selectedEngine),
                    isPrivate = false,
                    tabCount = 1,
                    recentHistory = emptyList(),
                    bookmarks = emptyList(),
                    unreadNotificationCount = 0,
                    onSearchEngineSelected = { selectedEngine = it },
                    onSearchSubmit = { q ->
                        if (q.isNotBlank()) {
                            submittedQueries.add(q)
                            true
                        } else {
                            false
                        }
                    },
                    onVoiceSearchClick = {},
                    onOpenUrl = {},
                    onNewTab = {},
                    onOpenTabs = {},
                    onOpenLibrary = {},
                    onOpenNotificationCenter = {},
                    onOpenWebsitePermissions = {},
                    onOpenSettings = {},
                    onAddCustomShortcut = { _, _ -> },
                    onRemoveCustomShortcut = {}
                )
            }
        }

        // Type query, simulate Activity recreation / state restoration, then submit
        composeRule.onNodeWithTag("home_search_input").performTextInput("भारत news")
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag("home_search_clear").assertIsDisplayed()
        composeRule.onNodeWithTag("home_search_submit").performClick()

        assertEquals(listOf("भारत news"), submittedQueries)

        // Open search engine picker chip and switch to Brave Search
        composeRule.onNodeWithTag("home_search_engine_chip").performClick()
        composeRule.onNodeWithTag("search_engine_option_brave").performClick()
        assertEquals(SearchEngineType.BRAVE, selectedEngine)

        // Confirm top-only controls exist and bottom navigation bar is completely removed
        composeRule.onNodeWithTag("home_tabs_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_home").assertDoesNotExist()
        composeRule.onNodeWithTag("bottom_nav_tabs").assertDoesNotExist()
    }

    @Test
    fun `BrowserScreen renders top-only toolbar without bottom bar or back forward buttons`() {
        var homeClicked = false
        var tabsClicked = false
        val sampleTab = BrowserTab(
            id = "tab-1",
            title = "Mozilla",
            url = "https://www.mozilla.org",
            isHomePage = false,
            isSecure = true,
            canGoBack = true,
            canGoForward = true
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                BrowserScreen(
                    tab = sampleTab,
                    tabCount = 3,
                    isBookmarked = false,
                    isFindInPageVisible = false,
                    unreadNotificationCount = 0,
                    onAttachGeckoView = { _, _ -> },
                    onDetachGeckoView = {},
                    onSubmitUrl = {},
                    onGoBack = { false },
                    onGoHome = { homeClicked = true },
                    onReloadOrStop = {},
                    onToggleBookmark = {},
                    onToggleDesktopMode = {},
                    onOpenTabs = { tabsClicked = true },
                    onNewTab = {},
                    onOpenLibrary = {},
                    onOpenSettings = {},
                    onOpenSiteSettings = {},
                    onOpenNotificationCenter = {},
                    onToggleFindInPage = {},
                    onUpdateFindQuery = {},
                    onFindNext = {},
                    onResolveSslError = {},
                    onOpenInCustomTab = {}
                )
            }
        }

        // Top toolbar controls are present
        composeRule.onNodeWithTag("browser_top_toolbar").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_home_button").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_url_input").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_tabs_button").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_menu_button").assertIsDisplayed()

        // Permanently removed Back/Forward buttons and bottom toolbar do not exist
        composeRule.onNodeWithTag("browser_back_button").assertDoesNotExist()
        composeRule.onNodeWithTag("browser_forward_button").assertDoesNotExist()
        composeRule.onNodeWithTag("bottom_nav_home").assertDoesNotExist()

        composeRule.onNodeWithTag("browser_home_button").performClick()
        composeRule.onNodeWithTag("browser_tabs_button").performClick()
        assertTrue(homeClicked)
        assertTrue(tabsClicked)
    }
}
