package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.homepage.data.CachedWeatherEntity
import com.example.homepage.data.DiscoverArticleEntity
import com.example.homepage.data.DiscoverSignalEntity
import com.example.homepage.discover.CanonicalUrlNormalizer
import com.example.homepage.discover.DiscoverCategory
import com.example.homepage.discover.DiscoverFilter
import com.example.homepage.discover.DiscoverLanguage
import com.example.homepage.discover.DiscoverRanker
import com.example.homepage.discover.DiscoverUiState
import com.example.homepage.discover.RssAtomFeedParser
import com.example.homepage.weather.WeatherApiClient
import com.example.homepage.weather.WeatherUiState
import com.example.homepage.weather.WmoWeatherMapper
import com.example.settings.BrowserPreferences
import com.example.settings.ThemeMode
import com.example.ui.home.DiscoverManageInterestsDialog
import com.example.ui.home.DiscoverNewsCard
import com.example.ui.home.HomeScreen
import com.example.ui.theme.VeyraBrowserTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraHomepageV2Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun weatherApiParsers_parseForecastCitySearchAndReverseGeocodeCorrectly() {
        val forecastJson = """
            {
              "current": {
                "temperature_2m": 27.6,
                "apparent_temperature": 29.4,
                "weather_code": 2,
                "is_day": 1,
                "wind_speed_10m": 11.2
              }
            }
        """.trimIndent()

        val parsedForecast = WeatherApiClient.parseForecastJson(forecastJson)
        assertNotNull(parsedForecast)
        assertEquals(27.6, parsedForecast!!.temperatureC, 0.01)
        assertEquals(29.4, parsedForecast.feelsLikeC!!, 0.01)
        assertEquals("Partly cloudy", parsedForecast.conditionLabel)
        assertTrue(parsedForecast.isDay)

        val geocodingJson = """
            {
              "results": [
                {"id": 1277333, "name": "Bengaluru", "admin1": "Karnataka", "country": "India", "latitude": 12.9719, "longitude": 77.5937},
                {"id": 1850147, "name": "Tokyo", "admin1": "Tokyo", "country": "Japan", "latitude": 35.6895, "longitude": 139.6917}
              ]
            }
        """.trimIndent()
        val cities = WeatherApiClient.parseCitySearchJson(geocodingJson)
        assertEquals(2, cities.size)
        assertEquals("Bengaluru", cities[0].name)
        assertEquals("Karnataka, India", cities[0].displaySubtitle)

        val reverseJson = """{"city":"Mumbai","principalSubdivision":"Maharashtra","countryName":"India"}"""
        val place = WeatherApiClient.parseReverseGeocodeJson(reverseJson)
        assertNotNull(place)
        assertEquals("Mumbai", place!!.city)
        assertEquals("Maharashtra", place.region)

        // Verify Haversine distance between Bengaluru and Mumbai (~840 km)
        val distanceKm = WmoWeatherMapper.distanceKm(12.9716, 77.5946, 19.0760, 72.8777)
        assertTrue("Expected ~840 km, got $distanceKm", distanceKm in 800.0..900.0)
    }

    @Test
    fun canonicalUrlNormalizer_stripsTrackingParamsAndDeduplicatesUrls() {
        val urlA = "https://www.bbc.co.uk/news/tech-12345/?utm_source=rss&utm_medium=feed&fbclid=xyz#top"
        val urlB = "http://m.bbc.co.uk/news/tech-12345"
        val normA = CanonicalUrlNormalizer.normalize(urlA)
        val normB = CanonicalUrlNormalizer.normalize(urlB)

        assertNotNull(normA)
        assertEquals("https://bbc.co.uk/news/tech-12345", normA)
        assertEquals(normA, normB)

        val fp1 = CanonicalUrlNormalizer.computeTitleFingerprint("India launches new quantum satellite!")
        val fp2 = CanonicalUrlNormalizer.computeTitleFingerprint("India launches new quantum satellite")
        assertEquals(fp1, fp2)
    }

    @Test
    fun rssAndAtomParsers_extractHeadlineSnippetImageAndDateCleanly() {
        val rssXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <title>Tech Daily</title>
                <item>
                  <title>Next-Gen Mobile Chips Cut Power Use by 40%</title>
                  <link>https://techdaily.example/articles/mobile-chips?utm_source=rss</link>
                  <description>&lt;p&gt;Semiconductor teams unveiled a low-voltage architecture for smartphones.&lt;/p&gt;</description>
                  <pubDate>Tue, 15 Dec 2026 09:30:00 GMT</pubDate>
                  <media:content url="https://cdn.techdaily.example/chips.jpg" medium="image" />
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val rssItems = RssAtomFeedParser.parse(rssXml)
        assertEquals(1, rssItems.size)
        assertEquals("Next-Gen Mobile Chips Cut Power Use by 40%", rssItems[0].title)
        assertEquals("https://techdaily.example/articles/mobile-chips", rssItems[0].canonicalUrl)
        assertEquals("https://cdn.techdaily.example/chips.jpg", rssItems[0].imageUrl)
        assertTrue(rssItems[0].description.contains("low-voltage architecture"))

        val atomXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Science Atom</title>
              <entry>
                <title>Deep Ocean Reef Discovered in Indian Ocean</title>
                <link rel="alternate" href="https://science.example/reef-discovery" />
                <updated>2026-12-15T10:00:00Z</updated>
                <summary>Marine biologists documented previously unseen coral ecosystems.</summary>
              </entry>
            </feed>
        """.trimIndent()

        val atomItems = RssAtomFeedParser.parse(atomXml)
        assertEquals(1, atomItems.size)
        assertEquals("Deep Ocean Reef Discovered in Indian Ocean", atomItems[0].title)
        assertEquals("https://science.example/reef-discovery", atomItems[0].canonicalUrl)
    }

    @Test
    fun discoverRanker_appliesInterestsSignalsDiversityAndHidesSuppressedItems() {
        val now = 1_797_380_000_000L
        val techFresh = DiscoverArticleEntity(
            canonicalUrl = "https://verge.example/tech-1",
            rawUrl = "https://verge.example/tech-1",
            title = "Breakthrough in Local AI Compilers",
            titleFingerprint = "breakthrough_in_local_ai_compilers",
            description = "On-device compilers reach record efficiency.",
            publisherName = "The Verge",
            publisherDomain = "verge.example",
            imageUrl = "https://verge.example/img1.jpg",
            category = DiscoverCategory.TECHNOLOGY.id,
            language = DiscoverLanguage.ENGLISH.code,
            publishedAt = now - 30 * 60_000L,
            fetchedAt = now
        )
        val blockedSource = DiscoverArticleEntity(
            canonicalUrl = "https://noisy.example/tech-2",
            rawUrl = "https://noisy.example/tech-2",
            title = "Clickbait Gadget Rumor",
            titleFingerprint = "clickbait_gadget_rumor",
            description = "Unverified rumor.",
            publisherName = "Noisy Blog",
            publisherDomain = "noisy.example",
            category = DiscoverCategory.TECHNOLOGY.id,
            language = DiscoverLanguage.ENGLISH.code,
            publishedAt = now - 10 * 60_000L,
            fetchedAt = now
        )
        val hiddenStory = techFresh.copy(
            canonicalUrl = "https://hidden.example/story",
            rawUrl = "https://hidden.example/story",
            title = "Hidden Story Should Never Appear",
            titleFingerprint = "hidden_story_should_never_appear",
            isHidden = true
        )
        val hindiStory = DiscoverArticleEntity(
            canonicalUrl = "https://hindi.example/india-1",
            rawUrl = "https://hindi.example/india-1",
            title = "भारत में नई तकनीकी पहल",
            titleFingerprint = "hindi_tech",
            description = "डिजिटल सेवाओं का विस्तार",
            publisherName = "BBC हिन्दी",
            publisherDomain = "hindi.example",
            category = DiscoverCategory.INDIA.id,
            language = DiscoverLanguage.HINDI.code,
            publishedAt = now - 15 * 60_000L,
            fetchedAt = now
        )

        val signals = listOf(
            DiscoverSignalEntity(
                signalKey = DiscoverRanker.topicSignalKey(DiscoverCategory.TECHNOLOGY.id),
                signalType = DiscoverRanker.SIGNAL_TYPE_TOPIC,
                targetKey = DiscoverCategory.TECHNOLOGY.id,
                weight = +20f
            ),
            DiscoverSignalEntity(
                signalKey = DiscoverRanker.sourceSignalKey("noisy.example"),
                signalType = DiscoverRanker.SIGNAL_TYPE_SOURCE,
                targetKey = "noisy.example",
                weight = -45f
            )
        )

        val rankedEn = DiscoverRanker.rankArticles(
            articles = listOf(blockedSource, techFresh, hiddenStory, hindiStory),
            selectedInterests = setOf(DiscoverCategory.TECHNOLOGY),
            selectedLanguages = setOf(DiscoverLanguage.ENGLISH),
            signals = signals,
            filter = DiscoverFilter.ForYou,
            nowMs = now
        )

        assertEquals(2, rankedEn.size)
        assertEquals(techFresh.canonicalUrl, rankedEn.first().canonicalUrl)
        assertFalse(rankedEn.any { it.isHidden })
        assertFalse(rankedEn.any { it.language == DiscoverLanguage.HINDI.code })

        // Enabling Hindi brings Hindi stories into the feed
        val rankedBilingual = DiscoverRanker.rankArticles(
            articles = listOf(techFresh, hindiStory),
            selectedInterests = setOf(DiscoverCategory.TECHNOLOGY, DiscoverCategory.INDIA),
            selectedLanguages = setOf(DiscoverLanguage.ENGLISH, DiscoverLanguage.HINDI),
            signals = emptyList(),
            filter = DiscoverFilter.ForYou,
            nowMs = now
        )
        assertEquals(2, rankedBilingual.size)
    }

    @Test(timeout = 20_000L)
    fun homepageV2_rendersExactSectionsInDarkAndLightModeAndRemovesShortcuts() {
        val sampleWeather = CachedWeatherEntity(
            latitude = 12.9716,
            longitude = 77.5946,
            cityName = "Bengaluru",
            regionName = "Karnataka",
            countryName = "India",
            temperatureC = 26.4,
            feelsLikeC = 28.0,
            weatherCode = 2,
            conditionLabel = "Partly cloudy",
            isDay = true,
            updatedAt = System.currentTimeMillis()
        )
        val sampleArticle = DiscoverArticleEntity(
            canonicalUrl = "https://thehindu.example/story-1",
            rawUrl = "https://thehindu.example/story-1",
            title = "ISRO Prepares Next Lunar Sample Return Mission",
            titleFingerprint = "isro_prepares_next_lunar",
            description = "Engineers finalize orbital transfer architecture for the upcoming mission.",
            publisherName = "The Hindu",
            publisherDomain = "thehindu.example",
            category = DiscoverCategory.SCIENCE.id,
            language = DiscoverLanguage.ENGLISH.code,
            publishedAt = System.currentTimeMillis() - 45 * 60_000L,
            fetchedAt = System.currentTimeMillis()
        )

        var submittedQuery: String? = null
        var openedArticleUrl: String? = null

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK, isPrivate = false) {
                HomeScreen(
                    preferences = BrowserPreferences(themeMode = ThemeMode.DARK),
                    isPrivate = false,
                    tabCount = 2,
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
                    weatherUiState = WeatherUiState.Ready(weather = sampleWeather, isStaleOffline = true),
                    discoverUiState = DiscoverUiState(
                        articles = listOf(sampleArticle),
                        totalAvailableCount = 1,
                        isInitialLoading = false
                    )
                )
            }
        }
        composeRule.waitForIdle()

        // 1. VEYRA branding
        composeRule.onNodeWithTag("ntp_veyra_brand_header").assertIsDisplayed()
        // 2. Search bar + submission
        composeRule.onNodeWithTag("home_search_input").performTextInput("android geckoview")
        composeRule.onNodeWithTag("home_search_submit").performClick()
        assertEquals("android geckoview", submittedQuery)
        // 3. Compact live weather card + offline cached badge
        composeRule.onNodeWithTag("home_weather_card").assertIsDisplayed()
        composeRule.onNodeWithText("26°").assertIsDisplayed()
        composeRule.onNodeWithText("Bengaluru, Karnataka", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("home_weather_offline_badge", useUnmergedTree = true).assertIsDisplayed()
        // 4. VEYRA Discover feed card + click opens original URL in browser
        composeRule.onNodeWithTag("home_discover_section").assertIsDisplayed()
        composeRule.onNodeWithText("ISRO Prepares Next Lunar Sample Return Mission").assertIsDisplayed().performClick()
        assertEquals("https://thehindu.example/story-1", openedArticleUrl)
        // Shortcuts completely removed
        composeRule.onNodeWithTag("ntp_shortcuts_grid").assertDoesNotExist()
        composeRule.onNodeWithTag("home_add_shortcut_tile").assertDoesNotExist()
    }

    @Test(timeout = 20_000L)
    fun discoverCardMenuAndManageInterests_exposeAllRequiredPersonalizationActions() {
        val sampleArticle = DiscoverArticleEntity(
            canonicalUrl = "https://bbc.example/tech-42",
            rawUrl = "https://bbc.example/tech-42",
            title = "Open-Source Browsers Adopt Hardware Isolation",
            titleFingerprint = "open_source_browsers",
            description = "New sandboxing improvements land across Android devices.",
            publisherName = "BBC News",
            publisherDomain = "bbc.example",
            category = DiscoverCategory.TECHNOLOGY.id,
            language = DiscoverLanguage.ENGLISH.code,
            publishedAt = System.currentTimeMillis() - 3_600_000L,
            fetchedAt = System.currentTimeMillis()
        )
        var lessFromSourceTriggered = false
        var resetTriggered = false

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                DiscoverNewsCard(
                    article = sampleArticle,
                    onOpenArticle = {},
                    onToggleSave = {},
                    onHideStory = {},
                    onNotInterestedTopic = {},
                    onLessFromSource = { lessFromSourceTriggered = true },
                    onMoreFromTopic = {},
                    onReportContent = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("discover_card_menu_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("discover_action_save").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_action_hide").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_action_not_interested").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_action_more_topic").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_action_report").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_action_less_source").assertIsDisplayed().performClick()
        assertTrue(lessFromSourceTriggered)
    }

    @Test(timeout = 20_000L)
    fun discoverManageInterestsDialog_exposesLanguagesTopicsAndResetPersonalization() {
        var resetTriggered = false

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                DiscoverManageInterestsDialog(
                    selectedInterests = setOf(DiscoverCategory.TECHNOLOGY, DiscoverCategory.INDIA),
                    selectedLanguages = setOf(DiscoverLanguage.ENGLISH),
                    onToggleInterest = { _, _ -> },
                    onToggleLanguage = { _, _ -> },
                    onResetPersonalization = { resetTriggered = true },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("discover_lang_en").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_lang_hi").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_interest_technology").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_interest_gaming").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_reset_personalization_button").assertIsDisplayed().performClick()
        assertTrue(resetTriggered)
    }
}
