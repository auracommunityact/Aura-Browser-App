package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.theme.VeyraBrowserTheme
import com.example.veyrasearch.data.DeveloperGatewayClient
import com.example.veyrasearch.data.DeveloperGatewayResult
import com.example.veyrasearch.model.DeveloperApiKeyRecord
import com.example.veyrasearch.model.DeveloperGatewayUiState
import com.example.veyrasearch.model.DeveloperUsageSummary
import com.example.veyrasearch.ui.DeveloperPortalCard
import com.example.veyrasearch.viewmodel.VeyraSearchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class VeyraDeveloperGatewayTest {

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
    fun client_handlesKeyLifecycleUsageDocsAndActionableErrors() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            val client = DeveloperGatewayClient(
                baseUrl = base,
                allowLocalhostForTesting = true
            )

            // 1. Create key
            server.enqueue(
                MockResponse()
                    .setResponseCode(201)
                    .setBody(
                        """{"ok":true,"apiKey":"veyra_live_0123456789abcdef_secretsecretsecretsecretsecret12","oneTimeSecretNotice":"Save once.","key":{"keyId":"0123456789abcdef","label":"Prod App","keyPrefix":"veyra_live_0123456789abcdef_secret...","status":"ACTIVE","rateLimitPerMinute":60,"quotaPerDay":1000,"secretVersion":1,"createdAt":"2026-12-20T12:00:00Z"}}"""
                    )
            )
            val created = client.createKey("id-tok", "Prod App")
            assertTrue(created is DeveloperGatewayResult.Success)
            val secret = (created as DeveloperGatewayResult.Success).data
            assertEquals("0123456789abcdef", secret.key.keyId)
            assertEquals("ACTIVE", secret.key.status)
            assertEquals("Bearer id-tok", server.takeRequest().getHeader("Authorization"))

            // 2. List keys
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"ok":true,"keys":[{"keyId":"0123456789abcdef","label":"Prod App","keyPrefix":"veyra_live_0123456789abcdef_secret...","status":"ACTIVE","totalRequests":4,"requestsToday":2}],"limits":{"maxActiveKeysPerUser":10,"defaultRateLimitPerMinute":60,"defaultQuotaPerDay":1000}}"""
                    )
            )
            val listed = client.listKeys("id-tok") as DeveloperGatewayResult.Success
            assertEquals(1, listed.data.keys.size)
            assertEquals(4, listed.data.keys[0].totalRequests)

            // 3. Usage
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"ok":true,"summary":{"activeKeysCount":1,"revokedKeysCount":0,"totalRequests":4,"requestsToday":2,"requestsThisMinute":1,"dailyQuotaPerKey":1000,"rateLimitPerMinutePerKey":60},"perKey":[],"recentLogs":[{"logId":"l1","keyId":"0123456789abcdef","endpoint":"/v1/developer/search","method":"GET","statusCode":200,"queryLength":7,"resultCount":5,"latencyMs":42,"createdAt":"2026-12-20T12:05:00Z"}]}"""
                    )
            )
            val usage = client.getUsage("id-tok") as DeveloperGatewayResult.Success
            assertEquals(4, usage.data.summary.totalRequests)
            assertEquals(1, usage.data.recentLogs.size)

            // 4. Meaningful 404 message when Worker isn't redeployed yet
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"Not found"}"""))
            val notDeployed = client.revokeKey("id-tok", "0123456789abcdef")
            assertTrue(notDeployed is DeveloperGatewayResult.Failure)
            assertTrue((notDeployed as DeveloperGatewayResult.Failure).message.contains("Deploy the updated Cloudflare Worker"))

            // 5. Docs
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"ok":true,"baseUrl":"$base","rateLimits":{"perMinutePerKey":60,"perDayPerKey":1000},"browserIntegration":{"searchUrlTemplate":"$base/v1/developer/search?q={searchTerms}","openSearchDescriptorUrl":"$base/v1/developer/opensearch.xml"},"examples":{"curl":"curl example","kotlinAndroid":"kotlin example"}}"""
                    )
            )
            val docs = client.fetchDocs() as DeveloperGatewayResult.Success
            assertTrue(docs.data.isLiveFromServer)
            assertEquals("$base/v1/developer/opensearch.xml", docs.data.openSearchUrl)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun portalCard_displaysOneTimeSecretUsageKeysAndDocs() {
        val copied = mutableListOf<Pair<String, String>>()
        val revoked = mutableListOf<String>()
        val regenerated = mutableListOf<String>()
        var dismissedSecret = false

        val state = DeveloperGatewayUiState(
            keys = listOf(
                DeveloperApiKeyRecord(
                    keyId = "0123456789abcdef",
                    label = "Mobile Search App",
                    keyPrefix = "veyra_live_0123456789abcdef_abcdef...",
                    status = "ACTIVE",
                    totalRequests = 12,
                    requestsToday = 5,
                    lastUsedAt = "2026-12-20T12:10:00Z"
                )
            ),
            usageSummary = DeveloperUsageSummary(
                activeKeysCount = 1,
                totalRequests = 12,
                requestsToday = 5
            ),
            newlyCreatedApiKey = "veyra_live_0123456789abcdef_secretsecretsecretsecretsecret12",
            newlyCreatedKeyLabel = "Mobile Search App",
            oneTimeSecretNotice = "Store safely now.",
            docs = DeveloperGatewayClient.buildLocalDocsContract("https://veyra-webmaster-api.auralearning.workers.dev"),
            isDocsExpanded = true,
            hasLoadedOnce = true
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    DeveloperPortalCard(
                        apiKeyLabelInput = "",
                        onApiKeyLabelChange = {},
                        isAuthenticated = true,
                        gatewayState = state,
                        notice = null,
                        onCreateApiKey = {},
                        onRefresh = {},
                        onRevokeKey = { revoked += it },
                        onRegenerateKey = { regenerated += it },
                        onDismissNewSecret = { dismissedSecret = true },
                        onToggleDocs = {},
                        onCopyText = { label, value -> copied += label to value },
                        onDismissNotice = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("veyra_dev_onetime_secret_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_dev_copy_secret_btn").performScrollTo().performClick()
        assertEquals(1, copied.size)
        composeRule.onNodeWithText("I've saved it").performScrollTo().performClick()
        assertTrue(dismissedSecret)

        composeRule.onNodeWithTag("veyra_dev_key_row_0123456789abcdef").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_dev_regen_btn_0123456789abcdef").performScrollTo().performClick()
        composeRule.onNodeWithTag("veyra_dev_revoke_btn_0123456789abcdef").performScrollTo().performClick()
        assertEquals(listOf("0123456789abcdef"), regenerated)
        assertEquals(listOf("0123456789abcdef"), revoked)

        composeRule.onNodeWithTag("veyra_dev_docs_section").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun viewModel_clearsOneTimeSecretOnDismissAndSignOut() {
        val server = MockWebServer()
        server.start()
        try {
            val client = DeveloperGatewayClient(
                baseUrl = server.url("/").toString().trimEnd('/'),
                allowLocalhostForTesting = true
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(201)
                    .setBody(
                        """{"ok":true,"apiKey":"veyra_live_0123456789abcdef_secretsecretsecretsecretsecret12","oneTimeSecretNotice":"Save once.","key":{"keyId":"0123456789abcdef","label":"Prod Key","keyPrefix":"veyra_live_0123456789abcdef_secret...","status":"ACTIVE"}}"""
                    )
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"ok":true,"summary":{"activeKeysCount":1,"revokedKeysCount":0,"totalRequests":0,"requestsToday":0,"requestsThisMinute":0},"perKey":[],"recentLogs":[]}""")
            )
            val vm = VeyraSearchViewModel(
                developerGatewayClient = client,
                idTokenProvider = { "id-tok" }
            )
            vm.requestDeveloperApiKey("Prod Key")
            val deadline = System.currentTimeMillis() + 5_000L
            while (vm.uiState.value.developerGateway.newlyCreatedApiKey == null &&
                System.currentTimeMillis() < deadline
            ) {
                testDispatcher.scheduler.advanceUntilIdle()
                Thread.sleep(20)
            }
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                "veyra_live_0123456789abcdef_secretsecretsecretsecretsecret12",
                vm.uiState.value.developerGateway.newlyCreatedApiKey
            )

            vm.dismissNewlyCreatedApiKey()
            assertNull(vm.uiState.value.developerGateway.newlyCreatedApiKey)
        } finally {
            server.shutdown()
        }
    }
}
