package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.auth.AuthProviderType
import com.example.auth.AuthSessionState
import com.example.auth.AuthUserProfile
import com.example.settings.ThemeMode
import com.example.ui.theme.VeyraBrowserTheme
import com.example.veyrasearch.model.CrawlJobItem
import com.example.veyrasearch.model.IndexedPageItem
import com.example.veyrasearch.model.SubmittedWebsiteRecord
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.model.WebmasterSitemapItem
import com.example.veyrasearch.model.WebmasterVerificationMethod
import com.example.veyrasearch.model.WebmasterVerificationStatus
import com.example.veyrasearch.ui.VeyraWebmasterTab
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class VeyraWebmasterGscRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleUser = AuthUserProfile(
        uid = "owner_1",
        displayName = "AURA Webmaster",
        email = "owner@auracommunityact.me",
        provider = AuthProviderType.GOOGLE,
        isEmailVerified = true
    )

    private val sampleSite = SubmittedWebsiteRecord(
        id = "site_1",
        domain = "veyra.auracommunityact.me",
        verificationToken = "veyra-verify-test-token",
        selectedMethod = WebmasterVerificationMethod.DNS_TXT,
        isVerified = true,
        verificationStatus = WebmasterVerificationStatus.VERIFIED,
        sitemapDiscoveryStatus = "DISCOVERED",
        robotsStatus = "Fetched (200 OK)"
    )

    private fun sampleState(): VeyraSearchUiState = VeyraSearchUiState(
        isWebmasterCloudConnected = true,
        isWebmasterBackendWorkerConfigured = true,
        submittedSites = listOf(sampleSite),
        selectedSiteId = sampleSite.id,
        webmasterSitemaps = listOf(
            WebmasterSitemapItem(
                sitemapId = "sm_1",
                websiteId = sampleSite.id,
                normalizedDomain = sampleSite.domain,
                sitemapUrl = "https://veyra.auracommunityact.me/sitemap.xml",
                kind = "URLSET",
                discoveryStatus = "DISCOVERED",
                discoveredUrlCount = 12,
                childSitemapCount = 0
            )
        ),
        webmasterIndexedPages = listOf(
            IndexedPageItem(
                pageId = "pg_1",
                websiteId = sampleSite.id,
                url = "https://veyra.auracommunityact.me/",
                canonicalUrl = "https://veyra.auracommunityact.me/",
                title = "VEYRA Home",
                status = "INDEXED",
                robotsAllowed = true,
                httpStatus = 200
            )
        ),
        webmasterCrawlJobs = listOf(
            CrawlJobItem(
                jobId = "job_1",
                websiteId = sampleSite.id,
                targetUrl = "https://veyra.auracommunityact.me/about",
                source = "SITEMAP",
                status = "CRAWL_PENDING",
                robotsAllowed = true
            )
        )
    )

    @Test(timeout = 20_000L)
    @Config(qualifiers = "w1280dp-h800dp")
    fun desktopLayout_rendersPersistentCollapsibleSidebarAndSwitchesSections() {
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraWebmasterTab(
                    uiState = sampleState(),
                    authSessionState = AuthSessionState.Authenticated(sampleUser),
                    isDesktopLayout = true,
                    onSetAddFormVisible = {},
                    onUpdateDomainInput = {},
                    onSubmitWebsiteDraft = {},
                    onSelectSubmittedSite = {},
                    onSelectVerificationMethod = { _, _ -> },
                    onUpdateSitemapInput = {},
                    onSubmitSitemapDraft = {},
                    onUpdateInspectionUrl = {},
                    onSubmitUrlInspection = {},
                    onRequestCrawl = {},
                    onCopyText = { _, _ -> },
                    onOpenProfileForAuth = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("webmaster_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("webmaster_sidebar_content").assertIsDisplayed()
        composeRule.onNodeWithTag("webmaster_property_selector").assertIsDisplayed()
        composeRule.onNodeWithText("Monitor your website's presence in VEYRA Search.").assertIsDisplayed()
        composeRule.onNodeWithText("Total Indexed Pages").assertIsDisplayed()

        // Navigate to Sitemaps section
        composeRule.onNodeWithTag("webmaster_nav_sitemaps").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Add a new sitemap").assertIsDisplayed()
        composeRule.onNodeWithText("SUBMIT").assertIsDisplayed()

        // Navigate to URL Inspection section
        composeRule.onNodeWithTag("webmaster_nav_url_inspection").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("INSPECT").assertIsDisplayed()
        composeRule.onNodeWithText("REQUEST INDEXING").assertIsDisplayed()

        // Navigate to Request Indexing section
        composeRule.onNodeWithTag("webmaster_nav_request_indexing").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Request submitted").assertIsDisplayed()

        // Navigate to HTTPS Report (computed from real URLs)
        composeRule.onNodeWithTag("webmaster_nav_https_report").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("HTTPS URLs").assertIsDisplayed()

        // Collapse sidebar
        composeRule.onNodeWithTag("webmaster_sidebar_toggle_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("webmaster_sidebar_content").assertDoesNotExist()
    }

    @Test(timeout = 20_000L)
    @Config(qualifiers = "w412dp-h915dp")
    fun mobileDarkTheme_opensNavigationDrawerAndShowsDomainVerification() {
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                VeyraWebmasterTab(
                    uiState = sampleState(),
                    authSessionState = AuthSessionState.Authenticated(sampleUser),
                    isDesktopLayout = false,
                    onSetAddFormVisible = {},
                    onUpdateDomainInput = {},
                    onSubmitWebsiteDraft = {},
                    onSelectSubmittedSite = {},
                    onSelectVerificationMethod = { _, _ -> },
                    onUpdateSitemapInput = {},
                    onSubmitSitemapDraft = {},
                    onUpdateInspectionUrl = {},
                    onSubmitUrlInspection = {},
                    onRequestCrawl = {},
                    onCopyText = { _, _ -> },
                    onOpenProfileForAuth = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("webmaster_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("webmaster_sidebar_toggle_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("webmaster_drawer_content").assertIsDisplayed()
        composeRule.onNodeWithTag("webmaster_nav_domain_verification").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("veyra_webmaster_verification_card").assertIsDisplayed()
        composeRule.onNodeWithText("Verification Status: Verified").assertIsDisplayed()
    }
}
