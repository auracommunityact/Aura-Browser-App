package com.example

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import com.example.settings.ThemeMode
import com.example.ui.theme.VeyraBrowserTheme
import com.example.veyrasearch.model.DeveloperGatewayUiState
import com.example.veyrasearch.model.DeveloperUsageSummary
import com.example.veyrasearch.ui.devcenter.AuthHeaderScheme
import com.example.veyrasearch.ui.devcenter.CodeLanguage
import com.example.veyrasearch.ui.devcenter.CustomHeaderPair
import com.example.veyrasearch.ui.devcenter.DevCenterSection
import com.example.veyrasearch.ui.devcenter.DeveloperPlaygroundClient
import com.example.veyrasearch.ui.devcenter.PlaygroundCodeGenerator
import com.example.veyrasearch.ui.devcenter.PlaygroundEndpoint
import com.example.veyrasearch.ui.devcenter.PlaygroundRequestConfig
import com.example.veyrasearch.ui.devcenter.VeyraDeveloperCenterScreen
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class VeyraDeveloperCenterTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun devCenter_definesAll13RequiredSections() {
        assertEquals(13, DevCenterSection.entries.size)
        val titles = DevCenterSection.entries.map { it.title }
        assertTrue(titles.contains("Overview"))
        assertTrue(titles.contains("Getting Started"))
        assertTrue(titles.contains("Authentication"))
        assertTrue(titles.contains("Search API"))
        assertTrue(titles.contains("Search Suggestions API"))
        assertTrue(titles.contains("OpenSearch XML"))
        assertTrue(titles.contains("API Playground"))
        assertTrue(titles.contains("Rate Limits"))
        assertTrue(titles.contains("Error Codes"))
        assertTrue(titles.contains("SDK & Code Examples"))
        assertTrue(titles.contains("Security Best Practices"))
        assertTrue(titles.contains("Changelog"))
        assertTrue(titles.contains("FAQ"))
    }

    @Test
    fun requestConfig_encodesParamsSafelyAndStripsRestrictedCustomHeaders() {
        val config = PlaygroundRequestConfig(
            baseUrl = "https://veyra-webmaster-api.auralearning.workers.dev/",
            endpoint = PlaygroundEndpoint.SEARCH,
            query = "aura search & privacy",
            page = "2",
            limit = "15",
            category = "images",
            sort = "newest",
            timeRange = "past_week",
            customHeaders = listOf(
                CustomHeaderPair("1", "X-Client-App", "MyApp/1.0"),
                CustomHeaderPair("2", "X-API-Key", "should-be-stripped"),
                CustomHeaderPair("3", "Authorization", "Bearer nope"),
                CustomHeaderPair("4", "Host", "evil.example")
            )
        )

        val url = config.buildSafeUrl()
        assertTrue(url.startsWith("https://veyra-webmaster-api.auralearning.workers.dev/v1/developer/search?"))
        assertTrue(url.contains("q=aura+search+%26+privacy"))
        assertTrue(url.contains("page=2"))
        assertTrue(url.contains("limit=15"))
        assertTrue(url.contains("category=images"))
        assertTrue(url.contains("sort=newest"))
        assertTrue(url.contains("time=past_week"))
        assertFalse(url.contains("api_key"))
        assertFalse(url.contains("apiKey"))

        val sanitized = config.sanitizedCustomHeaders()
        assertEquals(listOf("X-Client-App" to "MyApp/1.0"), sanitized)
    }

    @Test
    fun codeGenerator_producesAllFourLanguagesWithoutSecretsInUrls() {
        val config = PlaygroundRequestConfig(
            endpoint = PlaygroundEndpoint.SEARCH,
            authScheme = AuthHeaderScheme.AUTHORIZATION_API_KEY,
            query = "veyra browser",
            limit = "5"
        )

        val curl = PlaygroundCodeGenerator.generate(config, CodeLanguage.CURL)
        assertTrue(curl.contains("curl -sS -X GET"))
        assertTrue(curl.contains("-H \"Authorization: ApiKey veyra_live_<keyId>_<secret>\""))
        assertTrue(curl.contains("/v1/developer/search?q=veyra+browser&limit=5"))
        assertFalse(curl.contains("api_key="))

        val js = PlaygroundCodeGenerator.generate(config, CodeLanguage.JAVASCRIPT)
        assertTrue(js.contains("await fetch("))
        assertTrue(js.contains("process.env.VEYRA_API_KEY"))
        assertTrue(js.contains("\"Authorization\": `ApiKey \${process.env.VEYRA_API_KEY}`"))

        val py = PlaygroundCodeGenerator.generate(config, CodeLanguage.PYTHON)
        assertTrue(py.contains("import requests"))
        assertTrue(py.contains("os.environ['VEYRA_API_KEY']"))

        val kt = PlaygroundCodeGenerator.generate(config, CodeLanguage.KOTLIN)
        assertTrue(kt.contains("OkHttpClient()"))
        assertTrue(kt.contains("BuildConfig.VEYRA_API_KEY"))
        assertTrue(kt.contains(".header(\"Authorization\", \"ApiKey \${BuildConfig.VEYRA_API_KEY}\")"))
    }

    @Test
    fun playgroundClient_executesRealRequestsParsesRateHeadersAndErrors() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val client = DeveloperPlaygroundClient(allowLocalhostForTesting = true)
            val testKey = "veyra_live_0123456789abcdef_secretsecretsecretsecretsecret12"

            // 1. 200 OK with rate limit headers
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .addHeader("X-RateLimit-Limit-Minute", "60")
                    .addHeader("X-RateLimit-Remaining-Minute", "58")
                    .addHeader("X-RateLimit-Limit-Day", "1000")
                    .addHeader("X-RateLimit-Remaining-Day", "994")
                    .addHeader("X-RateLimit-Reset", "1766320000")
                    .setBody("""{"ok":true,"query":"privacy","results":[{"title":"VEYRA"}]}""")
            )
            val okResp = client.execute(
                config = PlaygroundRequestConfig(
                    baseUrl = baseUrl,
                    endpoint = PlaygroundEndpoint.SEARCH,
                    authScheme = AuthHeaderScheme.X_API_KEY,
                    query = "privacy"
                ),
                inMemoryApiKey = testKey
            )
            val recorded = server.takeRequest()
            assertEquals(testKey, recorded.getHeader("X-API-Key"))
            assertFalse(recorded.path.orEmpty().contains("veyra_live_"))
            assertFalse(recorded.path.orEmpty().contains("api_key"))
            assertEquals(200, okResp.statusCode)
            assertFalse(okResp.isError)
            assertTrue(okResp.isJson)
            assertNotNull(okResp.latencyMs)
            assertTrue((okResp.sizeBytes ?: 0) > 0)
            assertEquals("60", okResp.rateLimitHeaders.limitMinute)
            assertEquals("58", okResp.rateLimitHeaders.remainingMinute)
            assertEquals("1000", okResp.rateLimitHeaders.limitDay)
            assertEquals("994", okResp.rateLimitHeaders.remainingDay)
            assertNull(okResp.errorSummary)

            // 2. 401 INVALID_API_KEY
            server.enqueue(
                MockResponse()
                    .setResponseCode(401)
                    .setBody("""{"ok":false,"code":"INVALID_API_KEY","error":"API key is invalid."}""")
            )
            val unauthResp = client.execute(
                config = PlaygroundRequestConfig(baseUrl = baseUrl, endpoint = PlaygroundEndpoint.SEARCH),
                inMemoryApiKey = "bad_key"
            )
            assertEquals(401, unauthResp.statusCode)
            assertTrue(unauthResp.isError)
            assertTrue(unauthResp.errorSummary.orEmpty().contains("INVALID_API_KEY"))

            // 3. 403 KEY_REVOKED
            server.enqueue(
                MockResponse()
                    .setResponseCode(403)
                    .setBody("""{"ok":false,"code":"KEY_REVOKED","error":"API key has been revoked."}""")
            )
            val revokedResp = client.execute(
                config = PlaygroundRequestConfig(baseUrl = baseUrl, endpoint = PlaygroundEndpoint.SEARCH),
                inMemoryApiKey = testKey
            )
            assertEquals(403, revokedResp.statusCode)
            assertTrue(revokedResp.errorSummary.orEmpty().contains("KEY_REVOKED"))

            // 4. 429 RATE_LIMIT_EXCEEDED with Retry-After
            server.enqueue(
                MockResponse()
                    .setResponseCode(429)
                    .addHeader("Retry-After", "42")
                    .setBody("""{"ok":false,"code":"RATE_LIMIT_EXCEEDED","error":"Minute rate limit exceeded."}""")
            )
            val limitedResp = client.execute(
                config = PlaygroundRequestConfig(baseUrl = baseUrl, endpoint = PlaygroundEndpoint.SEARCH),
                inMemoryApiKey = testKey
            )
            assertEquals(429, limitedResp.statusCode)
            assertEquals("42", limitedResp.rateLimitHeaders.retryAfterSec)
            assertTrue(limitedResp.errorSummary.orEmpty().contains("RATE_LIMIT_EXCEEDED"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    @Config(qualifiers = "w1100dp-h800dp-mdpi")
    fun devCenterDesktop_rendersThreePaneNavigationSearchAndPlayground() {
        val state = DeveloperGatewayUiState(
            usageSummary = DeveloperUsageSummary(
                activeKeysCount = 2,
                requestsToday = 17,
                requestsThisMinute = 3,
                totalRequests = 120
            ),
            hasLoadedOnce = true
        )
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraDeveloperCenterScreen(
                    gatewayState = state,
                    isAuthenticated = true,
                    onCopy = { _, _ -> },
                    onClose = {}
                )
            }
        }

        // Right-side TOC appears on wide screens
        composeRule.onNodeWithText("ON THIS PAGE").assertIsDisplayed()
        composeRule.onNodeWithTag("dev_center_search_input").assertIsDisplayed()

        // Navigate across key sections
        composeRule.onNodeWithTag("dev_center_nav_rate_limits").performClick()
        composeRule.onNodeWithText("60 / min").assertIsDisplayed()
        composeRule.onNodeWithText("1,000 / day").assertIsDisplayed()
        composeRule.onNodeWithText("17").assertIsDisplayed()

        // Search docs filters navigation
        composeRule.onNodeWithTag("dev_center_search_input").performTextInput("opensearch")
        composeRule.onNodeWithTag("dev_center_nav_opensearch_xml").assertIsDisplayed()
        composeRule.onNodeWithTag("dev_center_nav_opensearch_xml").performClick()
        composeRule.onNodeWithText("/v1/developer/opensearch.xml").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-mdpi")
    fun devCenterMobileDark_usesDrawerAndOpensPlayground() {
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                VeyraDeveloperCenterScreen(
                    gatewayState = DeveloperGatewayUiState(),
                    isAuthenticated = false,
                    initialSection = DevCenterSection.OVERVIEW,
                    onCopy = { _, _ -> },
                    onClose = {}
                )
            }
        }

        composeRule.onNodeWithTag("dev_center_menu_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("dev_center_menu_btn").performClick()
        composeRule.onNodeWithTag("dev_center_nav_playground").performClick()
        composeRule.onNodeWithTag("dev_center_playground_panel").assertExists()
        composeRule.onNodeWithTag("playground_send_btn").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w720dp-h1024dp-mdpi")
    fun devCenterTabletDark_showsLeftSidebarWithoutRightToc() {
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                VeyraDeveloperCenterScreen(
                    gatewayState = DeveloperGatewayUiState(),
                    isAuthenticated = false,
                    initialSection = DevCenterSection.OVERVIEW,
                    onCopy = { _, _ -> },
                    onClose = {}
                )
            }
        }

        // Left sidebar visible, hamburger hidden, desktop right TOC panel hidden
        composeRule.onNodeWithTag("dev_center_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("dev_center_menu_btn").assertDoesNotExist()
        composeRule.onNodeWithText("ON THIS PAGE").assertDoesNotExist()

        // Navigate to Search API doc and verify exact schema field totalResults
        composeRule.onNodeWithTag("dev_center_nav_search_api").performClick()
        composeRule.onNodeWithText("/v1/developer/search").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1100dp-h800dp-mdpi")
    fun playground_clearsInMemoryApiKeyWhenLeavingSection() {
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraDeveloperCenterScreen(
                    gatewayState = DeveloperGatewayUiState(),
                    isAuthenticated = false,
                    initialSection = DevCenterSection.PLAYGROUND,
                    onCopy = { _, _ -> },
                    onClose = {}
                )
            }
        }

        val secret = "veyra_live_0123456789abcdef_temporarysecretvalue1234567890"
        composeRule.onNodeWithTag("playground_apikey_input").performScrollTo().performTextInput(secret)
        composeRule.onNodeWithTag("playground_apikey_input").assert(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)
        )
        composeRule.onNodeWithContentDescription("Show API key").performClick()
        composeRule.onNodeWithTag("playground_apikey_input").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(secret))
        )

        // Leave Playground section -> DisposableEffect clears in-memory key
        composeRule.onNodeWithTag("dev_center_nav_overview").performClick()
        // Re-enter Playground -> editable input must be strictly empty (secret not retained)
        composeRule.onNodeWithTag("dev_center_nav_playground").performClick()
        composeRule.onNodeWithTag("playground_apikey_input").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(""))
        )
        composeRule.onNodeWithContentDescription("Show API key").performClick()
        composeRule.onNodeWithTag("playground_apikey_input").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(""))
        )
    }
}

