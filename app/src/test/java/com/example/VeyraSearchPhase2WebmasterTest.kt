package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.AuthProviderType
import com.example.auth.AuthSessionState
import com.example.auth.AuthUserProfile
import com.example.settings.ThemeMode
import com.example.ui.theme.VeyraBrowserTheme
import com.example.veyrasearch.data.CloudWebmasterDataSource
import com.example.veyrasearch.data.RegisterWebsiteServerResponse
import com.example.veyrasearch.data.RegisterWebsiteServerWebsite
import com.example.veyrasearch.data.RobotsTxtParser
import com.example.veyrasearch.data.SitemapDiscoveryServerResponse
import com.example.veyrasearch.data.SitemapDocumentKind
import com.example.veyrasearch.data.SitemapXmlParser
import com.example.veyrasearch.data.UrlInspectionServerResponse
import com.example.veyrasearch.data.VerifyWebsiteServerResponse
import com.example.veyrasearch.data.WebmasterBackendClient
import com.example.veyrasearch.data.WebmasterBackendResult
import com.example.veyrasearch.data.WebmasterDomainNormalizer
import com.example.veyrasearch.data.WebmasterRegistrationException
import com.example.veyrasearch.data.WebmasterRegistrationOutcome
import com.example.veyrasearch.data.WebmasterTokenCrypto
import com.example.veyrasearch.model.CrawlJobItem
import com.example.veyrasearch.model.CrawlLogItem
import com.example.veyrasearch.model.IndexedPageItem
import com.example.veyrasearch.model.RemovalRequestItem
import com.example.veyrasearch.model.SubmittedWebsiteRecord
import com.example.veyrasearch.model.VeyraSearchTab
import com.example.veyrasearch.model.WebmasterErrorCode
import com.example.veyrasearch.model.WebmasterSitemapItem
import com.example.veyrasearch.model.WebmasterVerificationMethod
import com.example.veyrasearch.model.WebmasterVerificationStatus
import com.example.veyrasearch.model.WebsiteVerificationLogItem
import com.example.veyrasearch.ui.VeyraSearchShellScreen
import com.example.veyrasearch.viewmodel.VeyraSearchViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraSearchPhase2WebmasterTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun domainNormalizer_canonicalizesDomainsAndBlocksLocalOrIpHosts() {
        assertEquals("auracommunity.org", WebmasterDomainNormalizer.normalizeDomain("HTTPS://www.AuraCommunity.org/docs"))
        assertEquals("auracommunity.org", WebmasterDomainNormalizer.normalizeDomain("http://www.auracommunity.org.:8443/path?x=1#frag"))
        assertEquals("auracommunity.org", WebmasterDomainNormalizer.normalizeDomain("auracommunity.org..."))
        assertEquals("docs.veyra.example", WebmasterDomainNormalizer.normalizeDomain("docs.veyra.example"))
        assertEquals(
            WebmasterDomainNormalizer.deterministicWebsiteId("auracommunity.org"),
            WebmasterDomainNormalizer.deterministicWebsiteId("www.auracommunity.org")
        )
        assertNull(WebmasterDomainNormalizer.normalizeDomain("localhost"))
        assertNull(WebmasterDomainNormalizer.normalizeDomain("127.0.0.1"))
        assertNull(WebmasterDomainNormalizer.normalizeDomain("192.168.1.10"))
        assertNull(WebmasterDomainNormalizer.normalizeDomain("dev.local"))
        assertNull(WebmasterDomainNormalizer.normalizeDomain("metadata.google.internal"))
        assertNull(WebmasterDomainNormalizer.normalizeDomain("not a domain"))
        assertTrue(WebmasterDomainNormalizer.isUrlWithinVerifiedDomain("https://blog.auracommunity.org/post", "auracommunity.org"))
        assertFalse(WebmasterDomainNormalizer.isUrlWithinVerifiedDomain("https://evil.com/post", "auracommunity.org"))
    }

    @Test
    fun tokenCrypto_generatesSecureRandomTokensAndMatchesSha256ConstantTime() {
        val tok1 = WebmasterTokenCrypto.generateVerificationToken()
        val tok2 = WebmasterTokenCrypto.generateVerificationToken()
        assertTrue(tok1.startsWith("veyra-verify-"))
        assertTrue(tok1.length >= 40)
        assertNotEquals(tok1, tok2)

        val hash = WebmasterTokenCrypto.sha256Hex(tok1)
        assertEquals(64, hash.length)
        assertTrue(WebmasterTokenCrypto.matchesTokenHash(tok1, hash))
        assertFalse(WebmasterTokenCrypto.matchesTokenHash(tok2, hash))
        assertFalse(WebmasterTokenCrypto.matchesTokenHash(tok1, "short-hash"))
    }

    @Test
    fun webmasterBackendClient_handlesVerificationSuccessFailureAndDiscovery() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val client = WebmasterBackendClient(
                baseUrl = server.url("/").toString(),
                allowLocalhostForTesting = true
            )
            assertTrue(client.isConfigured)

            // 1. Live verification success (HTML Meta Tag)
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "verified": true,
                          "verificationStatus": "VERIFIED",
                          "robotsStatus": "Fetched (200 OK)",
                          "discoveredSitemaps": ["https://auracommunity.org/sitemap.xml"]
                        }
                        """.trimIndent()
                    )
            )
            val ok = client.verifyWebsite(
                firebaseIdToken = "fake-id-token",
                websiteId = "site_1",
                method = WebmasterVerificationMethod.HTML_META_TAG,
                rawToken = "veyra-verify-1234"
            )
            val recordedVerify = server.takeRequest()
            assertEquals("/v1/webmaster/verify", recordedVerify.path)
            assertEquals("Bearer fake-id-token", recordedVerify.getHeader("Authorization"))
            assertTrue(ok is WebmasterBackendResult.Success)
            val okData = (ok as WebmasterBackendResult.Success).data
            assertTrue(okData.verified)
            assertEquals("VERIFIED", okData.verificationStatus)
            assertEquals(listOf("https://auracommunity.org/sitemap.xml"), okData.discoveredSitemaps)

            // 2. Live verification failure (422)
            server.enqueue(
                MockResponse()
                    .setResponseCode(422)
                    .setBody("""{"error":"DNS TXT record missing expected veyra-verification token."}""")
            )
            val fail = client.verifyWebsite(
                firebaseIdToken = "fake-id-token",
                websiteId = "site_1",
                method = WebmasterVerificationMethod.DNS_TXT,
                rawToken = "veyra-verify-1234"
            )
            server.takeRequest()
            assertTrue(fail is WebmasterBackendResult.Failure)
            assertEquals(422, (fail as WebmasterBackendResult.Failure).httpCode)
            assertTrue((fail).message.contains("DNS TXT", ignoreCase = true))

            // 3. URL Inspection
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "targetUrl": "https://auracommunity.org/about",
                          "canonicalUrl": "https://auracommunity.org/about",
                          "robotsAllowed": true,
                          "httpStatus": 200,
                          "title": "About Aura",
                          "indexStatus": "NOT_INDEXED",
                          "crawlStatus": "CRAWL_PENDING",
                          "note": "Eligible for indexing; crawl queued."
                        }
                        """.trimIndent()
                    )
            )
            val inspected = client.inspectUrl("fake-id-token", "site_1", "https://auracommunity.org/about")
            server.takeRequest()
            assertTrue(inspected is WebmasterBackendResult.Success)
            val inspData = (inspected as WebmasterBackendResult.Success).data
            assertTrue(inspData.robotsAllowed)
            assertEquals(200, inspData.httpStatus)
            assertEquals("NOT_INDEXED", inspData.indexStatus)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun webmasterBackendClient_registerWebsite_handlesSuccessContinuationAndTypedErrors() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val client = WebmasterBackendClient(
                baseUrl = server.url("/").toString(),
                allowLocalhostForTesting = true
            )

            // 1. New domain registration
            server.enqueue(
                MockResponse()
                    .setResponseCode(201)
                    .setBody(
                        """
                        {
                          "code": "REGISTERED",
                          "existing": false,
                          "tokenRotated": false,
                          "message": "Website example.org registered.",
                          "website": {
                            "websiteId": "site_123",
                            "domain": "example.org",
                            "normalizedDomain": "example.org",
                            "verificationStatus": "PENDING_VERIFICATION",
                            "verificationMethod": "DNS_TXT",
                            "robotsUrl": "https://example.org/robots.txt"
                          }
                        }
                        """.trimIndent()
                    )
            )
            val created = client.registerWebsite(
                firebaseIdToken = "token-1",
                normalizedDomain = "example.org",
                method = WebmasterVerificationMethod.DNS_TXT,
                verificationTokenHash = "a".repeat(64)
            )
            val req1 = server.takeRequest()
            assertEquals("/v1/webmaster/register", req1.path)
            assertEquals("Bearer token-1", req1.getHeader("Authorization"))
            assertTrue(created is WebmasterBackendResult.Success)
            assertEquals("REGISTERED", (created as WebmasterBackendResult.Success).data.code)
            assertFalse(created.data.existing)

            // 2. Same owner already verified
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "code": "DOMAIN_ALREADY_VERIFIED_BY_YOU",
                          "existing": true,
                          "tokenRotated": false,
                          "message": "You already own and verified example.org.",
                          "website": {
                            "websiteId": "site_123",
                            "domain": "example.org",
                            "normalizedDomain": "example.org",
                            "verificationStatus": "VERIFIED",
                            "verificationMethod": "DNS_TXT",
                            "robotsUrl": "https://example.org/robots.txt"
                          }
                        }
                        """.trimIndent()
                    )
            )
            val verifiedRes = client.registerWebsite(
                firebaseIdToken = "token-1",
                normalizedDomain = "example.org",
                method = WebmasterVerificationMethod.HTML_META_TAG,
                verificationTokenHash = "b".repeat(64)
            )
            server.takeRequest()
            assertTrue(verifiedRes is WebmasterBackendResult.Success)
            assertEquals("DOMAIN_ALREADY_VERIFIED_BY_YOU", (verifiedRes as WebmasterBackendResult.Success).data.code)
            assertTrue(verifiedRes.data.existing)

            // 3. Domain claimed by another owner (409)
            server.enqueue(
                MockResponse()
                    .setResponseCode(409)
                    .setBody("""{"code":"DOMAIN_ALREADY_CLAIMED","error":"This domain is already claimed by another verified or pending owner."}""")
            )
            val claimedRes = client.registerWebsite(
                firebaseIdToken = "token-2",
                normalizedDomain = "claimed.org",
                method = WebmasterVerificationMethod.DNS_TXT,
                verificationTokenHash = "c".repeat(64)
            )
            server.takeRequest()
            assertTrue(claimedRes is WebmasterBackendResult.Failure)
            assertEquals(409, (claimedRes as WebmasterBackendResult.Failure).httpCode)
            assertEquals("DOMAIN_ALREADY_CLAIMED", claimedRes.errorCode)

            // 4. Auth required (401)
            server.enqueue(
                MockResponse()
                    .setResponseCode(401)
                    .setBody("""{"code":"AUTH_REQUIRED","error":"Sign in with Firebase Auth first."}""")
            )
            val authFail = client.registerWebsite(
                firebaseIdToken = "",
                normalizedDomain = "example.org",
                method = WebmasterVerificationMethod.HTML_META_TAG,
                verificationTokenHash = "d".repeat(64)
            )
            server.takeRequest()
            assertTrue(authFail is WebmasterBackendResult.Failure)
            assertEquals("AUTH_REQUIRED", (authFail as WebmasterBackendResult.Failure).errorCode)

            // 5. Permission denied (403) and registration failed (500)
            server.enqueue(
                MockResponse()
                    .setResponseCode(403)
                    .setBody("""{"code":"PERMISSION_DENIED","error":"Cloud backend lacks Firestore permission."}""")
            )
            val permFail = client.registerWebsite("t", "example.org", WebmasterVerificationMethod.HTML_META_TAG, "e".repeat(64))
            server.takeRequest()
            assertEquals("PERMISSION_DENIED", (permFail as WebmasterBackendResult.Failure).errorCode)

            server.enqueue(
                MockResponse()
                    .setResponseCode(500)
                    .setBody("""{"code":"REGISTRATION_FAILED","error":"Temporary Firestore outage."}""")
            )
            val regFail = client.registerWebsite("t", "example.org", WebmasterVerificationMethod.HTML_META_TAG, "f".repeat(64))
            server.takeRequest()
            assertEquals("REGISTRATION_FAILED", (regFail as WebmasterBackendResult.Failure).errorCode)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun sitemapXmlParser_parsesUrlsetSitemapIndexFiltersExternalAndRejectsDoctype() {
        val urlsetXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
              <url>
                <loc>https://auracommunity.org/docs</loc>
                <lastmod>2026-12-01</lastmod>
              </url>
              <url>
                <loc>https://sub.auracommunity.org/api</loc>
              </url>
              <url>
                <loc>https://evil-third-party.com/spam</loc>
              </url>
            </urlset>
        """.trimIndent()

        val parsedUrlset = SitemapXmlParser.parse(urlsetXml, "auracommunity.org")
        assertEquals(SitemapDocumentKind.URLSET, parsedUrlset.kind)
        assertEquals(2, parsedUrlset.urls.size)
        assertEquals("https://auracommunity.org/docs", parsedUrlset.urls[0].loc)
        assertEquals("2026-12-01", parsedUrlset.urls[0].lastmod)
        assertTrue(parsedUrlset.urls.none { it.loc.contains("evil-third-party.com") })

        val indexXml = """
            <sitemapindex xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
              <sitemap>
                <loc>https://auracommunity.org/sitemap-pages.xml</loc>
                <lastmod>2026-12-10</lastmod>
              </sitemap>
            </sitemapindex>
        """.trimIndent()
        val parsedIndex = SitemapXmlParser.parse(indexXml, "auracommunity.org")
        assertEquals(SitemapDocumentKind.SITEMAP_INDEX, parsedIndex.kind)
        assertEquals(1, parsedIndex.childSitemaps.size)

        val xxeXml = """
            <?xml version="1.0"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <urlset><url><loc>https://auracommunity.org/</loc></url></urlset>
        """.trimIndent()
        var threwSecurity = false
        try {
            SitemapXmlParser.parse(xxeXml, "auracommunity.org")
        } catch (_: SecurityException) {
            threwSecurity = true
        }
        assertTrue("Expected SecurityException for XML DOCTYPE", threwSecurity)
    }

    @Test
    fun robotsTxtParser_respectsVeyraBotPrecedenceLongestMatchAndSitemaps() {
        val raw = """
            User-agent: *
            Disallow: /

            User-agent: VEYRABot
            Disallow: /admin
            Allow: /admin/public-guide
            Crawl-delay: 5

            Sitemap: https://auracommunity.org/sitemap.xml
            Sitemap: https://outside.example.com/sitemap.xml
        """.trimIndent()

        val policy = RobotsTxtParser.parse(raw, rootDomain = "auracommunity.org")
        assertEquals("VEYRABot", policy.matchedAgent)
        assertEquals(5, policy.crawlDelaySeconds)
        assertEquals(listOf("https://auracommunity.org/sitemap.xml"), policy.sitemaps)

        assertTrue(RobotsTxtParser.isUrlAllowed(policy, "https://auracommunity.org/"))
        assertFalse(RobotsTxtParser.isUrlAllowed(policy, "https://auracommunity.org/admin/secret"))
        assertTrue(RobotsTxtParser.isUrlAllowed(policy, "https://auracommunity.org/admin/public-guide"))
    }

    @Test(timeout = 20_000L)
    fun viewModel_withCloudWebmasterRepository_handlesSyncVerificationInspectionAndSignOut() {
        val fakeRepo = FakeCloudWebmasterRepository()
        val viewModel = VeyraSearchViewModel(cloudWebmasterRepository = fakeRepo)

        viewModel.bindAuthenticatedUser("user_abc")
        composeRule.waitForIdle()
        assertTrue(viewModel.uiState.value.isWebmasterCloudConnected)

        // Submit website
        viewModel.updateWebmasterDomainInput("auracommunity.org")
        viewModel.submitWebsiteDraft(WebmasterVerificationMethod.DNS_TXT)
        composeRule.waitForIdle()

        assertEquals(1, viewModel.uiState.value.submittedSites.size)
        val site = viewModel.uiState.value.submittedSites.first()
        assertEquals("auracommunity.org", site.domain)
        assertFalse(site.isVerified)

        // Same-account www.auracommunity.org submission continues existing pending registration cleanly
        viewModel.updateWebmasterDomainInput("www.auracommunity.org")
        viewModel.submitWebsiteDraft(WebmasterVerificationMethod.HTML_META_TAG)
        composeRule.waitForIdle()
        assertNull(viewModel.uiState.value.webmasterDomainError)
        assertEquals(WebmasterErrorCode.PENDING_VERIFICATION_EXISTS, viewModel.uiState.value.webmasterRegistrationCode)
        assertEquals(1, viewModel.uiState.value.submittedSites.size)
        assertFalse(viewModel.uiState.value.webmasterAddFormVisible)

        // Claimed by another account surfaces DOMAIN_ALREADY_CLAIMED clearly
        fakeRepo.claimedByOtherDomains.add("other-owner.org")
        viewModel.setWebmasterAddFormVisible(true)
        viewModel.updateWebmasterDomainInput("https://www.other-owner.org/docs")
        viewModel.submitWebsiteDraft(WebmasterVerificationMethod.DNS_TXT)
        composeRule.waitForIdle()
        assertEquals(WebmasterErrorCode.DOMAIN_ALREADY_CLAIMED, viewModel.uiState.value.webmasterRegistrationCode)
        assertTrue(viewModel.uiState.value.webmasterDomainError?.contains("claimed by another owner", ignoreCase = true) == true)
        viewModel.setWebmasterAddFormVisible(false)

        // Live verification
        viewModel.verifySelectedWebsite()
        composeRule.waitForIdle()
        val verifiedSite = viewModel.uiState.value.submittedSites.first()
        assertTrue(verifiedSite.isVerified)
        assertEquals(WebmasterVerificationStatus.VERIFIED, verifiedSite.verificationStatus)

        // Live URL Inspection
        viewModel.updateInspectionUrl("https://auracommunity.org/docs")
        viewModel.submitUrlInspection()
        composeRule.waitForIdle()
        assertEquals("INDEXED", viewModel.uiState.value.urlInspection.indexStatusLabel)
        assertEquals(true, viewModel.uiState.value.urlInspection.robotsAllowed)

        // URL Removal request
        viewModel.updateRemovalTargetUrl("https://auracommunity.org/old-page")
        viewModel.updateRemovalReason("Outdated archive page")
        viewModel.submitRemovalRequest()
        composeRule.waitForIdle()
        assertEquals(1, viewModel.uiState.value.webmasterRemovalRequests.size)
        assertEquals("PENDING_REVIEW", viewModel.uiState.value.webmasterRemovalRequests.first().status)

        // Sign out clears all cloud state
        viewModel.bindAuthenticatedUser(null)
        composeRule.waitForIdle()
        assertFalse(viewModel.uiState.value.isWebmasterCloudConnected)
        assertTrue(viewModel.uiState.value.submittedSites.isEmpty())
        assertTrue(viewModel.uiState.value.webmasterRemovalRequests.isEmpty())
    }

    @Test(timeout = 20_000L)
    fun webmasterUi_displaysStatusBadgesRetryBannerRegenerateTokenAndRemovalForm() {
        val fakeRepo = FakeCloudWebmasterRepository(workerConfigured = false)
        val siteId = WebmasterDomainNormalizer.deterministicWebsiteId("no-local-token.org")
        fakeRepo.websitesFlow.value = listOf(
            SubmittedWebsiteRecord(
                id = siteId,
                domain = "no-local-token.org",
                verificationToken = "",
                hasLocalRawToken = false,
                selectedMethod = WebmasterVerificationMethod.HTML_FILE,
                isVerified = false,
                verificationStatus = WebmasterVerificationStatus.VERIFICATION_FAILED,
                verificationFailureReason = "Verification file returned HTTP 404.",
                ownerUid = "user_ui_1",
                robotsStatus = "Not fetched yet"
            )
        )

        val viewModel = VeyraSearchViewModel(cloudWebmasterRepository = fakeRepo).apply {
            selectTab(VeyraSearchTab.WEBMASTER)
            bindAuthenticatedUser("user_ui_1")
        }
        val authUser = AuthUserProfile(
            uid = "user_ui_1",
            displayName = "Owner",
            email = "owner@no-local-token.org",
            provider = AuthProviderType.GOOGLE,
            isEmailVerified = true
        )

        composeRule.setContent {
            val uiState = viewModel.uiState.collectAsStateWithLifecycle().value
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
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
                    onDismissDevPortalNotice = viewModel::dismissDeveloperPortalNotice,
                    onVerifyWebsite = viewModel::verifySelectedWebsite,
                    onRegenerateToken = viewModel::regenerateTokenForSelectedSite,
                    onRetryWebmasterSync = viewModel::retryWebmasterSync,
                    onDismissWebmasterBanner = viewModel::dismissWebmasterBanner,
                    onUpdateRemovalTargetUrl = viewModel::updateRemovalTargetUrl,
                    onUpdateRemovalReason = viewModel::updateRemovalReason,
                    onSubmitRemovalRequest = viewModel::submitRemovalRequest
                )
            }
        }
        composeRule.waitForIdle()

        // Shows failed status + failure reason + Regenerate Token button
        composeRule.onNodeWithTag("veyra_search_webmaster_tab")
            .performScrollToNode(hasTestTag("veyra_webmaster_status_pill"))
        composeRule.onNodeWithText("Verification Status: Verification failed").assertIsDisplayed()
        composeRule.onNodeWithText("Verification file returned HTTP 404.").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_search_webmaster_tab")
            .performScrollToNode(hasTestTag("veyra_webmaster_regenerate_token_btn"))
        composeRule.onNodeWithTag("veyra_webmaster_regenerate_token_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_webmaster_regenerate_token_btn").performClick()
        composeRule.waitForIdle()

        // Regenerating token generates local snippet + verify button remains usable
        composeRule.onNodeWithTag("veyra_search_webmaster_tab")
            .performScrollToNode(hasTestTag("veyra_webmaster_verify_btn"))
        composeRule.onNodeWithTag("veyra_webmaster_verify_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_webmaster_verify_btn").performClick()
        composeRule.waitForIdle()
        // Honest unconfigured Worker banner shown
        assertTrue(viewModel.uiState.value.webmasterActionBanner?.contains("not configured", ignoreCase = true) == true)

        // Submit a URL removal request via UI
        composeRule.onNodeWithTag("veyra_search_webmaster_tab")
            .performScrollToNode(hasTestTag("veyra_webmaster_removal_card"))
        composeRule.onNodeWithTag("veyra_webmaster_removal_url_input")
            .performTextInput("https://no-local-token.org/deprecated")
        composeRule.onNodeWithTag("veyra_webmaster_removal_reason_input")
            .performTextInput("Page removed")
        composeRule.onNodeWithTag("veyra_webmaster_removal_submit_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_search_webmaster_tab")
            .performScrollToNode(hasText("Status: PENDING_REVIEW • Page removed"))
        composeRule.onNodeWithText("Status: PENDING_REVIEW • Page removed").assertIsDisplayed()
    }

    @Test(timeout = 20_000L)
    fun viewModel_webmasterRegistration_coversAllEightScenariosAndConcurrentDuplicates() = runBlocking {
        // Scenario 1 & 6: New domain registration with www normalization
        val fakeRepo = FakeCloudWebmasterRepository(authenticatedUid = "user_a")
        val viewModel = VeyraSearchViewModel(cloudWebmasterRepository = fakeRepo)
        viewModel.bindAuthenticatedUser("user_a")
        composeRule.waitForIdle()

        viewModel.updateWebmasterDomainInput("https://www.NewSite.ORG./welcome?a=1#top")
        viewModel.submitWebsiteDraft(WebmasterVerificationMethod.DNS_TXT)
        composeRule.waitForIdle()
        assertNull(viewModel.uiState.value.webmasterDomainError)
        assertEquals(1, viewModel.uiState.value.submittedSites.size)
        val firstSite = viewModel.uiState.value.submittedSites.first()
        assertEquals("newsite.org", firstSite.domain)
        assertEquals(WebmasterVerificationStatus.PENDING_VERIFICATION, firstSite.verificationStatus)

        // Scenario 2 & 5: Registering same domain twice using same account continues pending registration
        val originalToken = firstSite.verificationToken
        viewModel.updateWebmasterDomainInput("newsite.org")
        viewModel.submitWebsiteDraft(WebmasterVerificationMethod.HTML_META_TAG)
        composeRule.waitForIdle()
        assertEquals(WebmasterErrorCode.PENDING_VERIFICATION_EXISTS, viewModel.uiState.value.webmasterRegistrationCode)
        assertEquals(1, viewModel.uiState.value.submittedSites.size)
        assertEquals(originalToken, viewModel.uiState.value.submittedSites.first().verificationToken)

        // Scenario 5b: Continuing existing pending registration when local raw token is missing rotates token safely
        val missingTokenDomain = "pending-no-token.org"
        val missingTokenId = WebmasterDomainNormalizer.deterministicWebsiteId(missingTokenDomain)
        fakeRepo.websitesFlow.value = fakeRepo.websitesFlow.value + SubmittedWebsiteRecord(
            id = missingTokenId,
            domain = missingTokenDomain,
            verificationToken = "",
            hasLocalRawToken = false,
            selectedMethod = WebmasterVerificationMethod.HTML_FILE,
            isVerified = false,
            verificationStatus = WebmasterVerificationStatus.PENDING_VERIFICATION,
            ownerUid = "user_a"
        )
        viewModel.updateWebmasterDomainInput("www.$missingTokenDomain")
        viewModel.submitWebsiteDraft(WebmasterVerificationMethod.HTML_FILE)
        composeRule.waitForIdle()
        assertEquals(WebmasterErrorCode.PENDING_VERIFICATION_EXISTS, viewModel.uiState.value.webmasterRegistrationCode)
        val continuedSite = viewModel.uiState.value.submittedSites.first { it.id == missingTokenId }
        assertTrue(continuedSite.hasLocalRawToken)
        assertTrue(continuedSite.verificationToken.startsWith("veyra-verify-"))

        // Scenario 3: Registering an already verified domain using same account
        fakeRepo.verifyWebsiteLive(firstSite.id, WebmasterVerificationMethod.DNS_TXT)
        composeRule.waitForIdle()
        viewModel.updateWebmasterDomainInput("www.newsite.org")
        viewModel.submitWebsiteDraft(WebmasterVerificationMethod.DNS_TXT)
        composeRule.waitForIdle()
        assertEquals(WebmasterErrorCode.DOMAIN_ALREADY_VERIFIED_BY_YOU, viewModel.uiState.value.webmasterRegistrationCode)
        assertTrue(viewModel.uiState.value.webmasterActionBanner?.contains("already own and verified", ignoreCase = true) == true)

        // Scenario 4: Registering domain owned by another account
        fakeRepo.claimedByOtherDomains.add("rival-domain.org")
        viewModel.updateWebmasterDomainInput("rival-domain.org")
        viewModel.submitWebsiteDraft(WebmasterVerificationMethod.HTML_META_TAG)
        composeRule.waitForIdle()
        assertEquals(WebmasterErrorCode.DOMAIN_ALREADY_CLAIMED, viewModel.uiState.value.webmasterRegistrationCode)
        assertNull(fakeRepo.websitesFlow.value.firstOrNull { it.domain == "rival-domain.org" })

        // Scenario 7: Missing / invalid Firebase auth
        viewModel.bindAuthenticatedUser(null)
        composeRule.waitForIdle()
        viewModel.updateWebmasterDomainInput("auth-check.org")
        viewModel.submitWebsiteDraft(WebmasterVerificationMethod.HTML_META_TAG)
        composeRule.waitForIdle()
        assertEquals(WebmasterErrorCode.AUTH_REQUIRED, viewModel.uiState.value.webmasterRegistrationCode)
        assertTrue(viewModel.uiState.value.webmasterDomainError?.contains("Sign in", ignoreCase = true) == true)

        // Direct repo check for INVALID_DOMAIN & PERMISSION_DENIED
        fakeRepo.authenticatedUid = null
        val repoAuthFail = fakeRepo.registerWebsite("example.org", WebmasterVerificationMethod.DNS_TXT)
        assertEquals(WebmasterErrorCode.AUTH_REQUIRED, (repoAuthFail as WebmasterRegistrationOutcome.Failure).code)

        fakeRepo.authenticatedUid = "user_a"
        val invalidOutcome = fakeRepo.registerWebsite("not a valid host", WebmasterVerificationMethod.DNS_TXT)
        assertEquals(WebmasterErrorCode.INVALID_DOMAIN, (invalidOutcome as WebmasterRegistrationOutcome.Failure).code)

        fakeRepo.simulatePermissionDenied = true
        val permOutcome = fakeRepo.registerWebsite("perm-fail.org", WebmasterVerificationMethod.DNS_TXT)
        assertEquals(WebmasterErrorCode.PERMISSION_DENIED, (permOutcome as WebmasterRegistrationOutcome.Failure).code)
        fakeRepo.simulatePermissionDenied = false

        // Scenario 8: Concurrent duplicate registration attempts produce 1 record and safe continuation
        val concurrentRepo = FakeCloudWebmasterRepository(
            authenticatedUid = "user_a",
            registerDelayMs = 15L
        )
        val concurrentResults = listOf(
            async { concurrentRepo.registerWebsite("concurrent-test.org", WebmasterVerificationMethod.DNS_TXT) },
            async { concurrentRepo.registerWebsite("www.concurrent-test.org", WebmasterVerificationMethod.DNS_TXT) }
        ).awaitAll()
        assertEquals(1, concurrentResults.count { it is WebmasterRegistrationOutcome.Created })
        assertEquals(1, concurrentResults.count { it is WebmasterRegistrationOutcome.PendingVerificationExists })
        assertEquals(
            1,
            concurrentRepo.websitesFlow.value.count { it.domain == "concurrent-test.org" }
        )
    }

    @Test(timeout = 20_000L)
    fun webmasterUi_showsClearClaimedErrorAndSameOwnerPendingBanner() {
        val fakeRepo = FakeCloudWebmasterRepository(authenticatedUid = "user_ui_2")
        fakeRepo.claimedByOtherDomains.add("taken-by-other.org")
        val existingId = WebmasterDomainNormalizer.deterministicWebsiteId("my-pending-site.org")
        val existingToken = WebmasterTokenCrypto.generateVerificationToken()
        fakeRepo.websitesFlow.value = listOf(
            SubmittedWebsiteRecord(
                id = existingId,
                domain = "my-pending-site.org",
                verificationToken = existingToken,
                hasLocalRawToken = true,
                selectedMethod = WebmasterVerificationMethod.DNS_TXT,
                isVerified = false,
                verificationStatus = WebmasterVerificationStatus.PENDING_VERIFICATION,
                ownerUid = "user_ui_2",
                verificationTokenHash = WebmasterTokenCrypto.sha256Hex(existingToken)
            )
        )
        val viewModel = VeyraSearchViewModel(cloudWebmasterRepository = fakeRepo).apply {
            selectTab(VeyraSearchTab.WEBMASTER)
            bindAuthenticatedUser("user_ui_2")
        }
        val authUser = AuthUserProfile(
            uid = "user_ui_2",
            displayName = "Owner",
            email = "owner@my-pending-site.org",
            provider = AuthProviderType.GOOGLE,
            isEmailVerified = true
        )

        composeRule.setContent {
            val uiState = viewModel.uiState.collectAsStateWithLifecycle().value
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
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
                    onDismissDevPortalNotice = viewModel::dismissDeveloperPortalNotice,
                    onVerifyWebsite = viewModel::verifySelectedWebsite,
                    onRegenerateToken = viewModel::regenerateTokenForSelectedSite,
                    onRetryWebmasterSync = viewModel::retryWebmasterSync,
                    onDismissWebmasterBanner = viewModel::dismissWebmasterBanner,
                    onUpdateRemovalTargetUrl = viewModel::updateRemovalTargetUrl,
                    onUpdateRemovalReason = viewModel::updateRemovalReason,
                    onSubmitRemovalRequest = viewModel::submitRemovalRequest
                )
            }
        }
        composeRule.waitForIdle()

        // Try registering a domain owned by another account
        composeRule.onNodeWithTag("veyra_webmaster_add_site_btn").performClick()
        composeRule.onNodeWithTag("veyra_webmaster_domain_input").performTextInput("taken-by-other.org")
        composeRule.onNodeWithTag("veyra_webmaster_submit_site_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_webmaster_domain_error", useUnmergedTree = true).assertIsDisplayed()

        // Registering own domain with www prefix continues pending verification and shows banner
        viewModel.updateWebmasterDomainInput("www.my-pending-site.org")
        composeRule.onNodeWithTag("veyra_webmaster_submit_site_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_webmaster_action_banner").assertIsDisplayed()
    }

    private class FakeCloudWebmasterRepository(
        private val workerConfigured: Boolean = true,
        var authenticatedUid: String? = "user_default",
        private val registerDelayMs: Long = 0L
    ) : CloudWebmasterDataSource {
        val websitesFlow = MutableStateFlow<List<SubmittedWebsiteRecord>>(emptyList())
        val verificationsFlow = MutableStateFlow<List<WebsiteVerificationLogItem>>(emptyList())
        val sitemapsFlow = MutableStateFlow<List<WebmasterSitemapItem>>(emptyList())
        val indexedPagesFlow = MutableStateFlow<List<IndexedPageItem>>(emptyList())
        val crawlJobsFlow = MutableStateFlow<List<CrawlJobItem>>(emptyList())
        val crawlLogsFlow = MutableStateFlow<List<CrawlLogItem>>(emptyList())
        val removalRequestsFlow = MutableStateFlow<List<RemovalRequestItem>>(emptyList())
        val claimedByOtherDomains = mutableSetOf<String>()
        var simulatePermissionDenied: Boolean = false
        private val registrationMutex = Mutex()

        override val isBackendWorkerConfigured: Boolean
            get() = workerConfigured

        override fun observeWebsites(uid: String): Flow<List<SubmittedWebsiteRecord>> = websitesFlow
        override fun observeVerifications(uid: String): Flow<List<WebsiteVerificationLogItem>> = verificationsFlow
        override fun observeSitemaps(uid: String): Flow<List<WebmasterSitemapItem>> = sitemapsFlow
        override fun observeIndexedPages(uid: String): Flow<List<IndexedPageItem>> = indexedPagesFlow
        override fun observeCrawlJobs(uid: String): Flow<List<CrawlJobItem>> = crawlJobsFlow
        override fun observeCrawlLogs(uid: String): Flow<List<CrawlLogItem>> = crawlLogsFlow
        override fun observeRemovalRequests(uid: String): Flow<List<RemovalRequestItem>> = removalRequestsFlow

        override suspend fun registerWebsite(
            domainInput: String,
            method: WebmasterVerificationMethod
        ): WebmasterRegistrationOutcome {
            val uid = authenticatedUid?.takeIf { it.isNotBlank() }
                ?: return WebmasterRegistrationOutcome.Failure(
                    code = WebmasterErrorCode.AUTH_REQUIRED,
                    message = "Sign in with Firebase Auth before registering a website."
                )
            val normalized = WebmasterDomainNormalizer.normalizeDomain(domainInput)
                ?: return WebmasterRegistrationOutcome.Failure(
                    code = WebmasterErrorCode.INVALID_DOMAIN,
                    message = "Enter a valid public domain such as example.com."
                )
            if (simulatePermissionDenied) {
                return WebmasterRegistrationOutcome.Failure(
                    code = WebmasterErrorCode.PERMISSION_DENIED,
                    message = "Firestore permission denied while registering $normalized."
                )
            }
            return registrationMutex.withLock {
                if (registerDelayMs > 0L) {
                    delay(registerDelayMs)
                }
                if (claimedByOtherDomains.contains(normalized)) {
                    return@withLock WebmasterRegistrationOutcome.Failure(
                        code = WebmasterErrorCode.DOMAIN_ALREADY_CLAIMED,
                        message = "$normalized is already claimed by another owner."
                    )
                }
                val id = WebmasterDomainNormalizer.deterministicWebsiteId(normalized)
                val existing = websitesFlow.value.firstOrNull { it.id == id }
                if (existing != null) {
                    if (existing.isVerified) {
                        return@withLock WebmasterRegistrationOutcome.AlreadyVerifiedByYou(
                            website = existing,
                            message = "You already own and verified $normalized."
                        )
                    }
                    val tokenMissing = !existing.hasLocalRawToken || existing.verificationToken.isBlank()
                    val resolvedToken = if (tokenMissing) {
                        WebmasterTokenCrypto.generateVerificationToken()
                    } else {
                        existing.verificationToken
                    }
                    val updated = existing.copy(
                        verificationToken = resolvedToken,
                        hasLocalRawToken = true,
                        selectedMethod = method,
                        verificationTokenHash = WebmasterTokenCrypto.sha256Hex(resolvedToken)
                    )
                    websitesFlow.value = websitesFlow.value.map { if (it.id == id) updated else it }
                    return@withLock WebmasterRegistrationOutcome.PendingVerificationExists(
                        website = updated,
                        tokenRegenerated = tokenMissing,
                        message = if (tokenMissing) {
                            "Pending registration for $normalized resumed with a refreshed verification token."
                        } else {
                            "Resumed your pending verification for $normalized."
                        }
                    )
                }
                val token = WebmasterTokenCrypto.generateVerificationToken()
                val record = SubmittedWebsiteRecord(
                    id = id,
                    domain = normalized,
                    verificationToken = token,
                    hasLocalRawToken = true,
                    selectedMethod = method,
                    isVerified = false,
                    verificationStatus = WebmasterVerificationStatus.PENDING_VERIFICATION,
                    ownerUid = uid,
                    verificationTokenHash = WebmasterTokenCrypto.sha256Hex(token)
                )
                websitesFlow.value = listOf(record) + websitesFlow.value
                WebmasterRegistrationOutcome.Created(
                    website = record,
                    message = "Website $normalized saved (Pending verification). Place the token below and tap Verify."
                )
            }
        }

        override suspend fun submitWebsite(
            domainInput: String,
            method: WebmasterVerificationMethod
        ): Result<SubmittedWebsiteRecord> {
            return when (val outcome = registerWebsite(domainInput, method)) {
                is WebmasterRegistrationOutcome.Created -> Result.success(outcome.website)
                is WebmasterRegistrationOutcome.AlreadyVerifiedByYou -> Result.success(outcome.website)
                is WebmasterRegistrationOutcome.PendingVerificationExists -> Result.success(outcome.website)
                is WebmasterRegistrationOutcome.Failure -> Result.failure(
                    WebmasterRegistrationException(outcome.code, outcome.message, outcome.cause)
                )
            }
        }

        override suspend fun updateVerificationMethod(
            websiteId: String,
            method: WebmasterVerificationMethod
        ): Result<Unit> {
            websitesFlow.value = websitesFlow.value.map {
                if (it.id == websiteId) it.copy(selectedMethod = method) else it
            }
            return Result.success(Unit)
        }

        override suspend fun regenerateVerificationToken(websiteId: String): Result<String> {
            val fresh = WebmasterTokenCrypto.generateVerificationToken()
            websitesFlow.value = websitesFlow.value.map {
                if (it.id == websiteId) {
                    it.copy(
                        verificationToken = fresh,
                        hasLocalRawToken = true,
                        verificationTokenHash = WebmasterTokenCrypto.sha256Hex(fresh)
                    )
                } else it
            }
            return Result.success(fresh)
        }

        override suspend fun saveSitemapDraftUrl(
            websiteId: String,
            domain: String,
            rawSitemapUrl: String
        ): Result<String> = Result.success(rawSitemapUrl)

        override suspend fun verifyWebsiteLive(
            websiteId: String,
            method: WebmasterVerificationMethod
        ): WebmasterBackendResult<VerifyWebsiteServerResponse> {
            if (!workerConfigured) {
                return WebmasterBackendResult.WorkerNotConfigured("Verification worker endpoint is not configured yet.")
            }
            websitesFlow.value = websitesFlow.value.map {
                if (it.id == websiteId) {
                    it.copy(
                        isVerified = true,
                        verificationStatus = WebmasterVerificationStatus.VERIFIED,
                        robotsStatus = "Fetched (200 OK)"
                    )
                } else it
            }
            return WebmasterBackendResult.Success(
                VerifyWebsiteServerResponse(
                    verified = true,
                    verificationStatus = "VERIFIED",
                    robotsStatus = "Fetched (200 OK)",
                    discoveredSitemaps = listOf("https://auracommunity.org/sitemap.xml"),
                    message = "Domain ownership verified successfully."
                )
            )
        }

        override suspend fun discoverSitemapsLive(
            websiteId: String,
            sitemapUrl: String?
        ): WebmasterBackendResult<SitemapDiscoveryServerResponse> {
            if (!workerConfigured) {
                return WebmasterBackendResult.WorkerNotConfigured("Verification worker endpoint is not configured yet.")
            }
            return WebmasterBackendResult.Success(
                SitemapDiscoveryServerResponse("Fetched (200 OK)", 2, 1, 5, 0)
            )
        }

        override suspend fun requestCrawlLive(
            websiteId: String,
            targetUrl: String
        ): WebmasterBackendResult<UrlInspectionServerResponse> {
            if (!workerConfigured) {
                return WebmasterBackendResult.WorkerNotConfigured("Verification worker endpoint is not configured yet.")
            }
            return WebmasterBackendResult.Success(
                UrlInspectionServerResponse(targetUrl, targetUrl, true, 200, null, "NOT_INDEXED", "CRAWL_PENDING", "Queued.")
            )
        }

        override suspend fun inspectUrlLive(
            websiteId: String,
            targetUrl: String
        ): WebmasterBackendResult<UrlInspectionServerResponse> {
            if (!workerConfigured) {
                return WebmasterBackendResult.WorkerNotConfigured("Verification worker endpoint is not configured yet.")
            }
            return WebmasterBackendResult.Success(
                UrlInspectionServerResponse(targetUrl, targetUrl, true, 200, "Docs", "INDEXED", "COMPLETED", "URL is indexed.")
            )
        }

        override suspend fun submitRemovalRequest(
            websiteId: String,
            domain: String,
            rawTargetUrl: String,
            reason: String
        ): Result<RemovalRequestItem> {
            val item = RemovalRequestItem(
                requestId = "rem_${removalRequestsFlow.value.size + 1}",
                websiteId = websiteId,
                targetUrl = rawTargetUrl.trim(),
                reason = reason.trim(),
                status = "PENDING_REVIEW",
                createdAtEpochMs = System.currentTimeMillis()
            )
            removalRequestsFlow.value = listOf(item) + removalRequestsFlow.value
            return Result.success(item)
        }
    }
}
