package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.homepage.data.CachedWeatherEntity
import com.example.homepage.data.DiscoverArticleEntity
import com.example.homepage.discover.DiscoverCategory
import com.example.homepage.discover.DiscoverLanguage
import com.example.homepage.discover.DiscoverUiState
import com.example.homepage.weather.WeatherUiState
import com.example.settings.BrowserPreferences
import com.example.settings.ThemeMode
import com.example.ui.home.HomeScreen
import com.example.ui.theme.VeyraBrowserTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class HomePageRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleWeather = CachedWeatherEntity(
        id = 1,
        latitude = 12.9716,
        longitude = 77.5946,
        cityName = "Bengaluru",
        regionName = "Karnataka",
        countryName = "India",
        temperatureC = 25.6,
        feelsLikeC = 27.0,
        weatherCode = 2,
        conditionLabel = "Partly cloudy",
        isDay = true,
        updatedAt = System.currentTimeMillis()
    )

    private val sampleArticle = DiscoverArticleEntity(
        canonicalUrl = "https://example.org/home-redesign-story",
        rawUrl = "https://example.org/home-redesign-story",
        title = "Global Search Engines Focus on Clean Typography",
        titleFingerprint = "global_search_clean_typography",
        description = "Minimal editorial interfaces prioritize clarity and readability.",
        publisherName = "Tech Daily",
        publisherDomain = "example.org",
        category = DiscoverCategory.TECHNOLOGY.id,
        language = DiscoverLanguage.ENGLISH.code,
        publishedAt = System.currentTimeMillis() - 30 * 60_000L,
        fetchedAt = System.currentTimeMillis()
    )

    private fun assertControlsShareSingleHorizontalRowBelowSearchBar() {
        val searchBounds = composeRule.onNodeWithTag("ntp_search_pill").getUnclippedBoundsInRoot()
        val aiBounds = composeRule.onNodeWithTag("home_ai_helper_button").getUnclippedBoundsInRoot()
        val incognitoBounds = composeRule.onNodeWithTag("home_private_mode_toggle").getUnclippedBoundsInRoot()
        val weatherBounds = composeRule.onNodeWithTag("home_weather_card").getUnclippedBoundsInRoot()

        // Strictly below the search bar (not in the top bar)
        assertTrue(aiBounds.top >= searchBounds.bottom - 1.dp)
        assertTrue(incognitoBounds.top >= searchBounds.bottom - 1.dp)
        assertTrue(weatherBounds.top >= searchBounds.bottom - 1.dp)

        // Left-to-right order in ONE single horizontal row with no horizontal overlap
        assertTrue(aiBounds.right <= incognitoBounds.left + 1.dp)
        assertTrue(incognitoBounds.right <= weatherBounds.left + 1.dp)

        // Vertically aligned on the same row
        val aiCenterY = (aiBounds.top + aiBounds.bottom) / 2
        val incCenterY = (incognitoBounds.top + incognitoBounds.bottom) / 2
        val weatherCenterY = (weatherBounds.top + weatherBounds.bottom) / 2
        assertTrue("Expected AI & Incognito on same row", kotlin.math.abs(aiCenterY.value - incCenterY.value) < 6f)
        assertTrue("Expected Incognito & Weather on same row", kotlin.math.abs(incCenterY.value - weatherCenterY.value) < 6f)
    }

    @Test(timeout = 20_000L)
    @Config(qualifiers = "w320dp-h720dp-xhdpi")
    fun narrowPhone_lightTheme_keepsAllThreeControlsOnSingleHorizontalRow() {
        var aiClicks = 0
        var isPrivate by mutableStateOf(false)
        var submittedQuery: String? = null
        var openedArticleUrl: String? = null

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT, isPrivate = isPrivate) {
                Box(modifier = Modifier.width(320.dp)) {
                    HomeScreen(
                        preferences = BrowserPreferences(themeMode = ThemeMode.LIGHT),
                        isPrivate = isPrivate,
                        tabCount = 3,
                        recentHistory = emptyList(),
                        bookmarks = emptyList(),
                        unreadNotificationCount = 0,
                        onSearchSubmit = {
                            submittedQuery = it
                            true
                        },
                        onVoiceSearchClick = {},
                        onOpenUrl = { openedArticleUrl = it },
                        onNewTab = {},
                        onOpenTabs = {},
                        onOpenLibrary = {},
                        onOpenNotificationCenter = {},
                        onOpenWebsitePermissions = {},
                        onOpenSettings = {},
                        onTogglePrivateMode = { isPrivate = it },
                        onOpenAiAssistant = { aiClicks++ },
                        weatherUiState = WeatherUiState.Ready(weather = sampleWeather),
                        discoverUiState = DiscoverUiState(
                            articles = listOf(sampleArticle),
                            totalAvailableCount = 1,
                            isInitialLoading = false
                        )
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // Advance animation clock past the staggered drop & damped pendulum settle
        composeRule.mainClock.advanceTimeBy(2500L)
        composeRule.waitForIdle()

        // VEYRA wordmark text branding displayed
        composeRule.onNodeWithTag("ntp_veyra_brand_header").assertIsDisplayed()
        composeRule.onNodeWithText("VEYRA").assertIsDisplayed()

        // All 3 controls share a single horizontal row directly below search bar
        composeRule.onNodeWithTag("home_primary_controls_row").assertIsDisplayed()
        assertControlsShareSingleHorizontalRowBelowSearchBar()

        // Top-bar right actions still present
        composeRule.onNodeWithTag("home_tabs_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_menu_button").assertIsDisplayed()

        // Search works
        composeRule.onNodeWithTag("home_search_input").performTextInput("veyra home")
        composeRule.onNodeWithTag("home_search_submit").performClick()
        assertEquals("veyra home", submittedQuery)

        // AI Helper works
        composeRule.onNodeWithTag("home_ai_helper_button").performClick()
        assertEquals(1, aiClicks)

        // Discover feed card works
        composeRule.onNodeWithText("Global Search Engines Focus on Clean Typography")
            .assertIsDisplayed()
            .performClick()
        assertEquals("https://example.org/home-redesign-story", openedArticleUrl)

        // Incognito toggle works and provides exit buttons
        composeRule.onNodeWithTag("home_private_mode_toggle").performClick()
        composeRule.waitForIdle()
        assertTrue(isPrivate)
        composeRule.onNodeWithTag("home_exit_incognito_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_close_incognito_tabs_button").assertIsDisplayed()
    }

    @Test(timeout = 20_000L)
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun standardPhone_darkTheme_showsCachedWeatherAndSingleRowControls() {
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK, isPrivate = false) {
                Box(modifier = Modifier.width(360.dp)) {
                    HomeScreen(
                        preferences = BrowserPreferences(themeMode = ThemeMode.DARK),
                        isPrivate = false,
                        tabCount = 2,
                        recentHistory = emptyList(),
                        bookmarks = emptyList(),
                        unreadNotificationCount = 0,
                        onSearchSubmit = { true },
                        onVoiceSearchClick = {},
                        onOpenUrl = {},
                        onNewTab = {},
                        onOpenTabs = {},
                        onOpenLibrary = {},
                        onOpenNotificationCenter = {},
                        onOpenWebsitePermissions = {},
                        onOpenSettings = {},
                        onOpenAiAssistant = {},
                        weatherUiState = WeatherUiState.Ready(
                            weather = sampleWeather,
                            isStaleOffline = true
                        ),
                        discoverUiState = DiscoverUiState(
                            articles = listOf(sampleArticle),
                            totalAvailableCount = 5,
                            isInitialLoading = false
                        )
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(2500L)
        composeRule.waitForIdle()

        assertControlsShareSingleHorizontalRowBelowSearchBar()
        composeRule.onNodeWithTag("home_weather_offline_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("26°", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test(timeout = 20_000L)
    @Config(qualifiers = "w900dp-h1024dp-xhdpi")
    fun tabletWideLayout_rendersSingleRowControlsAndPermissionAction() {
        var permissionRequested = false
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT, isPrivate = false) {
                Box(modifier = Modifier.width(900.dp)) {
                    HomeScreen(
                        preferences = BrowserPreferences(themeMode = ThemeMode.LIGHT),
                        isPrivate = false,
                        tabCount = 1,
                        recentHistory = emptyList(),
                        bookmarks = emptyList(),
                        unreadNotificationCount = 0,
                        onSearchSubmit = { true },
                        onVoiceSearchClick = {},
                        onOpenUrl = {},
                        onNewTab = {},
                        onOpenTabs = {},
                        onOpenLibrary = {},
                        onOpenNotificationCenter = {},
                        onOpenWebsitePermissions = {},
                        onOpenSettings = {},
                        onOpenAiAssistant = {},
                        onLocationPermissionResult = { permissionRequested = true },
                        weatherUiState = WeatherUiState.PermissionRequired(),
                        discoverUiState = DiscoverUiState(
                            articles = listOf(sampleArticle),
                            totalAvailableCount = 1,
                            isInitialLoading = false
                        )
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(2500L)
        composeRule.waitForIdle()

        assertControlsShareSingleHorizontalRowBelowSearchBar()
        composeRule.onNodeWithText("AI Helper", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Incognito", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Weather", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("home_weather_card").assertIsDisplayed()
        assertTrue(!permissionRequested)
    }
}
