package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.auth.AuthProviderType
import com.example.auth.AuthSessionState
import com.example.auth.AuthUserProfile
import com.example.settings.ThemeMode
import com.example.ui.theme.VeyraBrowserTheme
import com.example.veyrasearch.data.HttpVeyraSearchApiClient
import com.example.veyrasearch.data.Phase1LocalWebmasterRepository
import com.example.veyrasearch.data.UnconfiguredVeyraSearchApiClient
import com.example.veyrasearch.data.VeyraSearchApiResponse
import com.example.veyrasearch.data.WebmasterActionOutcome
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchFilters
import com.example.veyrasearch.model.VeyraSearchResultState
import com.example.veyrasearch.model.VeyraSearchTab
import com.example.veyrasearch.model.WebmasterVerificationMethod
import com.example.veyrasearch.ui.VeyraSearchShellScreen
import com.example.veyrasearch.viewmodel.VeyraSearchViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraSearchPhase1Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun unconfiguredSearchClient_reportsHonestBackendNotConfiguredWithoutThirdPartyEngines() = runBlocking {
        val client = UnconfiguredVeyraSearchApiClient()
        assertFalse(client.isConfigured)

        val response = client.search(
            query = "open web standards",
            category = VeyraSearchCategory.WEB,
            filters = VeyraSearchFilters(),
            page = 1
        )
        assertTrue(response is VeyraSearchApiResponse.NotConfigured)
        val reason = (response as VeyraSearchApiResponse.NotConfigured).reason
        assertTrue(reason.contains("VEYRA Search Index API", ignoreCase = true))
        assertFalse(reason.contains("Google", ignoreCase = true))
        assertFalse(reason.contains("Bing", ignoreCase = true))
        assertFalse(reason.contains("DuckDuckGo", ignoreCase = true))
        assertFalse(reason.contains("Brave", ignoreCase = true))
        assertFalse(reason.contains("Yandex", ignoreCase = true))
    }

    @Test
    fun httpVeyraSearchClient_queriesIndependentEndpointAndParsesWebImagesNews() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "page": 2,
                          "totalPages": 4,
                          "hasNextPage": true,
                          "results": [
                            {
                              "id": "w1",
                              "title": "AURA Community Open Web",
                              "url": "${server.url("/doc/1")}",
                              "domain": "auracommunity.org",
                              "snippet": "Independent indexing architecture."
                            }
                          ]
                        }
                        """.trimIndent()
                    )
            )

            val client = HttpVeyraSearchApiClient(
                baseUrl = server.url("/").toString(),
                allowLocalhostForTesting = true
            )
            assertTrue(client.isConfigured)

            val res = client.search(
                query = "independent indexing",
                category = VeyraSearchCategory.WEB,
                filters = VeyraSearchFilters(),
                page = 2
            )
            val recorded = server.takeRequest()
            val reqUrl = recorded.requestUrl!!
            assertEquals("/v1/search", reqUrl.encodedPath)
            assertEquals("independent indexing", reqUrl.queryParameter("q"))
            assertEquals("web", reqUrl.queryParameter("category"))
            assertEquals("2", reqUrl.queryParameter("page"))

            assertTrue(res is VeyraSearchApiResponse.Success)
            val success = res as VeyraSearchApiResponse.Success
            assertEquals(1, success.webResults.size)
            assertEquals("AURA Community Open Web", success.webResults.first().title)
            assertEquals(2, success.page)
            assertEquals(4, success.totalPages)
            assertTrue(success.hasNextPage)

            // News parsing
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "page": 1,
                          "totalPages": 1,
                          "hasNextPage": false,
                          "results": [
                            {
                              "id": "n1",
                              "headline": "VEYRA Index Update",
                              "url": "${server.url("/news/1")}",
                              "publisherName": "Open Tech Wire",
                              "summary": "Crawler specification released.",
                              "publishedAt": "Today"
                            }
                          ]
                        }
                        """.trimIndent()
                    )
            )
            val newsRes = client.search("crawler", VeyraSearchCategory.NEWS, VeyraSearchFilters(), 1)
            assertTrue(newsRes is VeyraSearchApiResponse.Success)
            assertEquals("VEYRA Index Update", (newsRes as VeyraSearchApiResponse.Success).newsResults.first().headline)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun webmasterRepository_normalizesDomainsAndLeavesVerificationUnverifiedInPhase1() {
        val repo = Phase1LocalWebmasterRepository()
        assertFalse(repo.isCloudSyncConnected)

        assertEquals("docs.example.org", repo.normalizeWebsiteDomain("https://www.docs.example.org/path"))
        assertNull(repo.normalizeWebsiteDomain("invalid domain"))

        val draftOutcome = repo.createDraftWebsite("https://example.org", WebmasterVerificationMethod.DNS_TXT)
        assertTrue(draftOutcome is WebmasterActionOutcome.DraftSaved)
        val site = (draftOutcome as WebmasterActionOutcome.DraftSaved).site
        assertEquals("example.org", site.domain)
        assertFalse(site.isVerified)
        assertNull(site.indexedPagesCount)
        assertTrue(site.verificationToken.startsWith("veyra-verify-"))
    }

    @Test(timeout = 20_000L)
    fun mobileShell_rendersBottomNavAndPreservesStateAcrossAllFourTabs() {
        val viewModel = VeyraSearchViewModel()
        val openedUrls = mutableListOf<String>()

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
                    onOpenUrlInBrowser = { openedUrls.add(it) },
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

        // Mobile shows bottom bar, not desktop top nav
        composeRule.onNodeWithTag("veyra_search_mobile_bottom_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_desktop_top_nav").assertDoesNotExist()
        composeRule.onNodeWithTag("veyra_search_home_tab").assertIsDisplayed()
        composeRule.onAllNodesWithText("VEYRA Search", substring = true).onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("AURA COMMUNITY ACT", substring = true).assertIsDisplayed()

        // Enter query on Home and submit -> moves to Search tab with BackendNotConfigured honest state
        composeRule.onNodeWithTag("veyra_search_home_input").performTextInput("quantum computing")
        composeRule.onNodeWithTag("veyra_search_home_submit").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("veyra_search_results_tab").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_unconfigured_state").assertIsDisplayed()

        // Redesigned Search Tab removes header/toolbar and filter/save controls
        composeRule.onNodeWithTag("veyra_search_mobile_top_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("veyra_search_voice_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_filters_toggle").assertDoesNotExist()
        composeRule.onNodeWithTag("veyra_search_save_query_btn").assertDoesNotExist()

        // Switch to Webmaster & add website
        composeRule.onNodeWithTag("veyra_nav_tab_webmaster").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_search_webmaster_tab").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_webmaster_add_site_btn").performClick()
        composeRule.onNodeWithTag("veyra_webmaster_domain_input").performTextInput("aurastudio.org")
        composeRule.onNodeWithTag("veyra_webmaster_submit_site_btn").performClick()
        composeRule.waitForIdle()

        assertEquals(1, viewModel.uiState.value.submittedSites.size)
        assertEquals("aurastudio.org", viewModel.uiState.value.submittedSites.first().domain)
        composeRule.onNodeWithTag("veyra_search_webmaster_tab")
            .performScrollToNode(hasTestTag("veyra_webmaster_verification_card"))
        composeRule.onNodeWithTag("veyra_webmaster_method_dns_txt").performClick()
        composeRule.waitForIdle()
        assertEquals(WebmasterVerificationMethod.DNS_TXT, viewModel.uiState.value.submittedSites.first().selectedMethod)

        // Switch to Profile tab
        composeRule.onNodeWithTag("veyra_nav_tab_profile").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_search_profile_tab").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_profile_google_signin_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_profile_tab")
            .performScrollToNode(hasTestTag("veyra_profile_developer_portal_card"))
        composeRule.onNodeWithTag("veyra_profile_request_apikey_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(viewModel.uiState.value.developerPortalNotice?.contains("label") == true)

        // Switch back to Search tab -> query and results state preserved without reload
        composeRule.onNodeWithTag("veyra_nav_tab_search").performClick()
        composeRule.waitForIdle()
        assertEquals("quantum computing", viewModel.uiState.value.searchQuery)
        assertTrue(viewModel.uiState.value.resultsState is VeyraSearchResultState.BackendNotConfigured)
    }

    @Test(timeout = 20_000L)
    fun profileTab_darkMode_rendersAuthenticatedUserAndSignOut() {
        val viewModel = VeyraSearchViewModel().apply {
            selectTab(VeyraSearchTab.PROFILE)
        }
        val authUser = AuthUserProfile(
            uid = "uid_1",
            displayName = "Aarav Verma",
            email = "aarav@aurastudio.org",
            provider = AuthProviderType.GOOGLE,
            isEmailVerified = true
        )

        composeRule.setContent {
            val uiState = viewModel.uiState.collectAsStateWithLifecycle().value
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                VeyraSearchShellScreen(
                    uiState = uiState,
                    authSessionState = AuthSessionState.Authenticated(authUser),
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

        composeRule.onAllNodesWithText("Aarav Verma").onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_profile_tab")
            .performScrollToNode(hasTestTag("my_profile_row_logout"))
        composeRule.onNodeWithText("Log Out").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_profile_tab")
            .performScrollToNode(hasTestTag("veyra_profile_developer_portal_card"))
        composeRule.onNodeWithText("Developer Portal & API Key Management").assertIsDisplayed()
    }
}
