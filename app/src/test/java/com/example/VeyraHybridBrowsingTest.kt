package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.assistant.ChatViewModel
import com.example.ai.browsing.ConfiguredJsonSearchProvider
import com.example.ai.browsing.DuckDuckGoSearchProvider
import com.example.ai.browsing.GitHubReleaseClient
import com.example.ai.browsing.GitHubReleaseFetchOutcome
import com.example.ai.browsing.SafeHttpClient
import com.example.ai.browsing.SearchResult
import com.example.ai.browsing.SourceManager
import com.example.ai.browsing.UrlExtractor
import com.example.ai.browsing.UrlSecurityValidator
import com.example.ai.browsing.WebReadOutcome
import com.example.ai.browsing.WebReader
import com.example.ai.data.AiMessageRole
import com.example.ai.data.ChatRepository
import com.example.ai.data.VeyraAiChatDatabase
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.TokenStreamCallback
import com.example.ai.orchestrator.AiOrchestrator
import com.example.ai.orchestrator.QueryIntentClassifier
import com.example.ai.runtime.CompatibilityLevel
import com.example.ai.runtime.DeviceCapabilityReport
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.ModelLoadState
import com.example.ai.runtime.Phase1RuntimeUiState
import com.example.ai.runtime.ReasoningResponseFilter
import com.example.ai.ui.AiAssistantScreen
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraHybridBrowsingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var chatDb: VeyraAiChatDatabase
    private lateinit var mockWebServer: MockWebServer

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        chatDb = Room.inMemoryDatabaseBuilder(context, VeyraAiChatDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        mockWebServer = MockWebServer()
        mockWebServer.start()
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
        chatDb.close()
        Dispatchers.resetMain()
    }

    private fun highRamReport() = DeviceCapabilityReport(
        supportedAbis = listOf("arm64-v8a"),
        isArm64 = true,
        physicalRamBytes = 12L * 1024 * 1024 * 1024,
        availableRamBytes = 5L * 1024 * 1024 * 1024,
        isLowMemorySystemState = false,
        ramSourceLabel = "test",
        freeAppStorageBytes = 20L * 1024 * 1024 * 1024,
        recommendedThreads = 4,
        defaultContextTokens = 2048,
        level = CompatibilityLevel.SUPPORTED,
        summaryMessage = "Supported test device"
    )

    private fun createDummyGgufFile(): File {
        val dir = File(context.cacheDir, "hybrid_test_models").apply { mkdirs() }
        val file = File(dir, "gemma-4-test.gguf")
        val bytes = ByteArray(2048) { 0x11 }.apply {
            this[0] = 'G'.code.toByte()
            this[1] = 'G'.code.toByte()
            this[2] = 'U'.code.toByte()
            this[3] = 'F'.code.toByte()
        }
        file.writeBytes(bytes)
        return file
    }

    @Test
    fun urlSecurityValidator_blocksUnsafeUrlsAndSchemes() {
        assertFalse(UrlSecurityValidator.isSafeUrl("file:///etc/passwd"))
        assertFalse(UrlSecurityValidator.isSafeUrl("javascript:alert(1)"))
        assertFalse(UrlSecurityValidator.isSafeUrl("http://127.0.0.1/admin"))
        assertFalse(UrlSecurityValidator.isSafeUrl("http://[::1]/"))
        assertFalse(UrlSecurityValidator.isSafeUrl("http://169.254.169.254/latest/meta-data/"))
        assertFalse(UrlSecurityValidator.isSafeUrl("http://localhost:8080/"))

        assertTrue(UrlSecurityValidator.isSafeUrl("https://www.google.com/search?q=gemma"))
        assertTrue(UrlSecurityValidator.isSafeUrl("http://example.com/article"))
        assertTrue(UrlSecurityValidator.isSafeUrl("http://127.0.0.1:8080/", allowLocalhostForTesting = true))
    }

    @Test
    fun urlExtractor_extractsSafeAndBlockedUrlsAccurately() {
        val prompt = "Check https://github.com/auracommunityact/Aura-Browser-App/releases/tag/v1.0-build-60 and ignore http://127.0.0.1/secret."
        val extracted = UrlExtractor.extractUrls(prompt)

        assertEquals(1, extracted.safeUrls.size)
        assertEquals(
            "https://github.com/auracommunityact/Aura-Browser-App/releases/tag/v1.0-build-60",
            extracted.safeUrls[0]
        )
        assertEquals(1, extracted.blockedUrls.size)
        assertEquals("http://127.0.0.1/secret", extracted.blockedUrls[0])
    }

    @Test
    fun reasoningResponseFilter_suppressesTaggedAndPlainTextCotAcrossStreamingAndFinal() {
        val filter = ReasoningResponseFilter()
        val streamedSnapshots = mutableListOf<String>()
        val simulatedChunks = listOf(
            "<|channel>thought\n",
            "Thinking Process:\n",
            "1. **Analyze the Request:** User asked for a release.\n",
            "2. **Determine Capability:** Checking retrieved sources.\n",
            "3. **Self-Correction:** Ensure assets are accurate.\n",
            "<channel|>\n",
            "The release v1.0-build-60 includes aura-browser.apk [S1]."
        )
        for (chunk in simulatedChunks) {
            streamedSnapshots.add(filter.appendChunk(chunk))
        }
        val finalOut = filter.finalizeOutput()

        // No streamed snapshot ever contained CoT markers
        streamedSnapshots.forEach { snap ->
            assertFalse("Stream leaked Thinking Process: $snap", snap.contains("Thinking Process", ignoreCase = true))
            assertFalse("Stream leaked Analyze the Request: $snap", snap.contains("Analyze the Request", ignoreCase = true))
            assertFalse("Stream leaked Determine Capability: $snap", snap.contains("Determine Capability", ignoreCase = true))
            assertFalse("Stream leaked Self-Correction: $snap", snap.contains("Self-Correction", ignoreCase = true))
            assertFalse("Stream leaked channel tag: $snap", snap.contains("<|channel>"))
        }
        assertEquals("The release v1.0-build-60 includes aura-browser.apk [S1].", finalOut)
    }

    @Test
    fun reasoningResponseFilter_suppressesUntaggedThinkingProcessAndPreservesExplanation() {
        val untaggedCot = """
            Thinking Process:

            1.  **Analyze the Request:** The user wants release assets.
            2.  **Determine Capability:** I received GitHub API data from VEYRA Browser.
            3.  **Self-Correction:** Do not say I am offline.

            Here is the summary for v1.0-build-60:

            - **Tag:** v1.0-build-60
            - **Asset:** veyra-release.apk
        """.trimIndent()

        val filter = ReasoningResponseFilter()
        val streamed = mutableListOf<String>()
        untaggedCot.chunked(11).forEach { piece ->
            streamed.add(filter.appendChunk(piece))
        }
        val finalOut = filter.finalizeOutput()

        streamed.forEach { snap ->
            assertFalse("Stream leaked Thinking Process: $snap", snap.contains("Thinking Process"))
            assertFalse("Stream leaked Analyze the Request: $snap", snap.contains("Analyze the Request"))
            assertFalse("Stream leaked Determine Capability: $snap", snap.contains("Determine Capability"))
            assertFalse("Stream leaked Self-Correction: $snap", snap.contains("Self-Correction"))
        }
        assertTrue(finalOut.startsWith("Here is the summary for v1.0-build-60:"))
        assertTrue(finalOut.contains("veyra-release.apk"))

        // Legitimate educational explanations must be preserved verbatim
        val legitimate = "Here is how DNS-over-HTTPS works:\n\n1. **Wrap the DNS query:** The client encodes the request inside HTTPS.\n2. **Encrypted transport:** TLS prevents ISP snooping."
        assertEquals(legitimate, ReasoningResponseFilter.sanitizeFinalText(legitimate))
    }

    @Test
    fun configuredJsonSearchProvider_parsesSearchResults() {
        val jsonResponse = """
            {
              "results": [
                {
                  "title": "Gemma 4 Android",
                  "url": "https://example.com/gemma4",
                  "snippet": "Running Gemma 4 locally on Android via llama.cpp."
                }
              ]
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(jsonResponse))
        val baseUrl = mockWebServer.url("/search").toString() + "?q={query}"

        val provider = ConfiguredJsonSearchProvider(baseUrl, allowLocalhostForTesting = true)

        val results = runBlocking {
            provider.search("gemma 4", maxResults = 5)
        }

        assertEquals(1, results.size)
        assertEquals("Gemma 4 Android", results[0].title)
        assertEquals("https://example.com/gemma4", results[0].url)
        assertEquals("example.com", results[0].sourceDomain)
    }

    @Test
    fun webReader_extractsShortAndLongHtmlPlusFavicon() {
        val shortHtml = """
            <!DOCTYPE html>
            <html>
            <head>
              <title>Example Domain</title>
              <link rel="icon" href="/favicon.ico"/>
            </head>
            <body>
              <div><h1>Example Domain</h1><p>This domain is for use in illustrative examples.</p></div>
            </body>
            </html>
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "text/html").setBody(shortHtml))
        val pageUrl = mockWebServer.url("/short").toString()
        val reader = WebReader(SafeHttpClient.buildClient(allowLocalhostForTesting = true))

        val outcome = runBlocking {
            reader.readWebpageDetailed(pageUrl, allowLocalhostForTesting = true)
        }
        assertTrue(outcome is WebReadOutcome.Success)
        val snap = (outcome as WebReadOutcome.Success).snapshot
        assertEquals("Example Domain", snap.title)
        assertTrue(snap.textContent.contains("illustrative examples"))
        assertTrue(snap.faviconUrls.any { it.endsWith("/favicon.ico") })
    }

    @Test
    fun gitHubReleaseClient_fetchesTagAssetsAndSeparatesSourceArchives() {
        val ghJson = """
            {
              "tag_name": "v1.0-build-60",
              "name": "VEYRA Build 60",
              "published_at": "2026-10-12T10:15:00Z",
              "html_url": "https://github.com/auracommunityact/Aura-Browser-App/releases/tag/v1.0-build-60",
              "body": "Stability updates and local Gemma 4 improvements.",
              "zipball_url": "https://api.github.com/repos/auracommunityact/Aura-Browser-App/zipball/v1.0-build-60",
              "tarball_url": "https://api.github.com/repos/auracommunityact/Aura-Browser-App/tarball/v1.0-build-60",
              "assets": [
                {
                  "name": "veyra-browser-v1.0-build-60-arm64.apk",
                  "size": 52428800,
                  "content_type": "application/vnd.android.package-archive",
                  "browser_download_url": "https://github.com/auracommunityact/Aura-Browser-App/releases/download/v1.0-build-60/veyra-browser-v1.0-build-60-arm64.apk",
                  "download_count": 420
                }
              ]
            }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(ghJson)
        )

        val apiBase = mockWebServer.url("/").toString().trimEnd('/')
        val client = GitHubReleaseClient(
            httpClient = SafeHttpClient.buildClient(allowLocalhostForTesting = true),
            apiBaseUrl = apiBase,
            allowLocalhostForTesting = true
        )

        val outcome = runBlocking {
            client.fetchReleaseForUrl("https://github.com/auracommunityact/Aura-Browser-App/releases/tag/v1.0-build-60")
        }

        assertTrue(outcome is GitHubReleaseFetchOutcome.Success)
        val success = outcome as GitHubReleaseFetchOutcome.Success
        val recordedRequest = mockWebServer.takeRequest()
        assertEquals("/repos/auracommunityact/Aura-Browser-App/releases/tags/v1.0-build-60", recordedRequest.path)

        val release = success.releases.first()
        assertEquals("v1.0-build-60", release.tagName)
        assertEquals("VEYRA Build 60", release.releaseName)
        assertEquals(1, release.uploadedAssets.size)
        assertEquals("veyra-browser-v1.0-build-60-arm64.apk", release.uploadedAssets[0].name)
        assertEquals(52428800L, release.uploadedAssets[0].sizeBytes)
        assertTrue(success.formattedSummary.contains("Uploaded Release Assets (1):"))
        assertTrue(success.formattedSummary.contains("Auto-Generated Source Archives (NOT uploaded assets):"))
    }

    @Test
    fun endToEndPipeline_directGitHubReleaseUrl_fetchesApiGroundsPromptFiltersReasoningAndRendersCitations() {
        val ghJson = """
            {
              "tag_name": "v1.0-build-60",
              "name": "Aura Browser v1.0 Build 60",
              "published_at": "2026-10-12T10:15:00Z",
              "html_url": "https://github.com/auracommunityact/Aura-Browser-App/releases/tag/v1.0-build-60",
              "body": "Includes Gemma 4 hybrid browsing.",
              "zipball_url": "https://api.github.com/repos/auracommunityact/Aura-Browser-App/zipball/v1.0-build-60",
              "tarball_url": "https://api.github.com/repos/auracommunityact/Aura-Browser-App/tarball/v1.0-build-60",
              "assets": [
                {
                  "name": "aura-browser-build-60.apk",
                  "size": 41943040,
                  "content_type": "application/vnd.android.package-archive",
                  "browser_download_url": "https://github.com/auracommunityact/Aura-Browser-App/releases/download/v1.0-build-60/aura-browser-build-60.apk",
                  "download_count": 120
                }
              ]
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(ghJson))

        var capturedUserPromptToModel = ""
        val streamedUiSnapshots = mutableListOf<String>()

        val fakeBridge = object : LlamaNativeBridge {
            override val isLibraryLoaded: Boolean = true
            override val loadFailureReason: String? = null
            override fun initBackend(): Boolean = true
            override fun getRuntimeInfo(): String = "mock-llama"
            override fun getLastError(): String = ""
            override fun loadModel(modelPath: String, nCtx: Int, nBatch: Int, nThreads: Int, useMmap: Boolean): Long = 99L
            override fun getLoadedModelInfo(handle: Long): String = "architecture=gemma4\nn_ctx=2048\nn_threads=4"
            override fun cancelGeneration() = Unit
            override fun unloadModel(handle: Long) = Unit

            override fun generateText(
                handle: Long,
                systemPrompt: String,
                userPrompt: String,
                maxTokens: Int,
                temperature: Float,
                callback: TokenStreamCallback
            ): Int {
                capturedUserPromptToModel = userPrompt
                // Simulate Gemma emitting BOTH <|channel>thought AND plain-text Thinking Process before final answer
                val chunks = listOf(
                    "<|channel>thought\nChecking tags<channel|>",
                    "Thinking Process:\n",
                    "1. **Analyze the Request:** Inspect release v1.0-build-60.\n",
                    "2. **Determine Capability:** Using GitHub release data.\n",
                    "3. **Self-Correction:** Verify asset name.\n\n",
                    "Release **Aura Browser v1.0 Build 60** (`v1.0-build-60`) provides `aura-browser-build-60.apk` (40.00 MB) [S1]."
                )
                chunks.forEach { piece ->
                    callback.onTokenBytes(piece.toByteArray(Charsets.UTF_8))
                }
                callback.onGenerationStats(120, chunks.size, 80L, 400L)
                return 0
            }
        }

        val testDispatcher = UnconfinedTestDispatcher()
        val runtimeManager = GemmaRuntimeManager(
            context = context,
            bridge = fakeBridge,
            capabilityProvider = { highRamReport() },
            inferenceDispatcher = testDispatcher,
            ioDispatcher = testDispatcher,
            mainDispatcher = testDispatcher
        )
        val dummyModel = createDummyGgufFile()
        runtimeManager.loadLocalFile(dummyModel.absolutePath)
        assertTrue(runtimeManager.uiState.value.modelState is ModelLoadState.Ready)

        val apiBase = mockWebServer.url("/").toString().trimEnd('/')
        val httpClient = SafeHttpClient.buildClient(allowLocalhostForTesting = true)
        val orchestrator = AiOrchestrator(
            context = context,
            runtimeManager = runtimeManager,
            searchProvider = DuckDuckGoSearchProvider(httpClient, allowLocalhostForTesting = true),
            webReader = WebReader(httpClient),
            gitHubReleaseClient = GitHubReleaseClient(httpClient, apiBaseUrl = apiBase, allowLocalhostForTesting = true),
            allowLocalhostForTesting = true,
            isOnlineProvider = { true }
        )

        val repo = ChatRepository(chatDb.conversationDao(), chatDb.messageDao())
        val viewModel = ChatViewModel(context, runtimeManager, repo, orchestrator)

        runBlocking {
            // Confirm permanent Hybrid Web Search is always ON and direct URL fetching runs automatically
            assertTrue(viewModel.uiState.value.enableWebSearch)

            viewModel.sendUserMessage("Tell me the assets in https://github.com/auracommunityact/Aura-Browser-App/releases/tag/v1.0-build-60")

            val msgs = viewModel.messages.first { list ->
                list.any { AiMessageRole.fromDb(it.role) == AiMessageRole.ASSISTANT && it.content.contains("aura-browser-build-60.apk") }
            }
            val assistantMsg = msgs.last { AiMessageRole.fromDb(it.role) == AiMessageRole.ASSISTANT }

            // 1. GitHub Releases API was actually called
            val req = mockWebServer.takeRequest()
            assertEquals("/repos/auracommunityact/Aura-Browser-App/releases/tags/v1.0-build-60", req.path)

            // 2. Real release metadata & assets reached Gemma's prompt
            assertTrue(capturedUserPromptToModel.contains("aura-browser-build-60.apk"))
            assertTrue(capturedUserPromptToModel.contains("Auto-Generated Source Archives"))

            // 3. Final message never exposes internal reasoning
            assertFalse(assistantMsg.content.contains("Thinking Process"))
            assertFalse(assistantMsg.content.contains("Analyze the Request"))
            assertFalse(assistantMsg.content.contains("Determine Capability"))
            assertFalse(assistantMsg.content.contains("Self-Correction"))
            assertFalse(assistantMsg.content.contains("<|channel>thought"))
            assertTrue(assistantMsg.content.contains("aura-browser-build-60.apk"))

            // 4. Citation persisted to Room and rendered in Compose UI as clickable chip
            val savedCitations = SourceManager.deserializeSourcesFromJson(assistantMsg.sourcesJson)
            assertEquals(1, savedCitations.size)
            assertEquals("S1", savedCitations[0].id)
            assertEquals("https://github.com/auracommunityact/Aura-Browser-App/releases/tag/v1.0-build-60", savedCitations[0].url)

            var clickedCitationUrl: String? = null
            composeRule.setContent {
                VeyraBrowserTheme {
                    AiAssistantScreen(
                        uiState = viewModel.uiState.value,
                        runtimeState = runtimeManager.uiState.value,
                        conversations = emptyList(),
                        activeConversation = null,
                        messages = msgs,
                        hasActiveWebTab = false,
                        activeTabTitle = null,
                        onBack = {},
                        onSendMessage = {},
                        onStopGeneration = {},
                        onNewChat = {},
                        onClearConversation = {},
                        onSelectConversation = {},
                        onDeleteConversation = {},
                        onDetachWebpageContext = {},
                        onLoadSavedModel = {},
                        onStageAndLoadModelUris = {},
                        onUnloadModel = {},
                        onSummarizeActivePage = {},
                        onAskAboutActivePage = {},
                        onConsumeDraftOnError = {},
                        onDismissBanners = {},
                        onOpenSafeUrl = { clickedCitationUrl = it }
                    )
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("ai_sources_chip_row").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_source_card_S1").assertIsDisplayed().performClick()
            assertEquals("https://github.com/auracommunityact/Aura-Browser-App/releases/tag/v1.0-build-60", clickedCitationUrl)
            composeRule.onNodeWithText("[S1]", substring = true).assertDoesNotExist()
            composeRule.onNodeWithText("S1", substring = false).assertDoesNotExist()
            composeRule.onNodeWithText("github.com", substring = false).assertIsDisplayed()
        }
    }

    @Test
    fun offlineFallback_reportsOfflineHonestyWithoutFakeCitations() {
        var capturedPrompt = ""
        val fakeBridge = object : LlamaNativeBridge {
            override val isLibraryLoaded: Boolean = true
            override val loadFailureReason: String? = null
            override fun initBackend(): Boolean = true
            override fun getRuntimeInfo(): String = "mock"
            override fun getLastError(): String = ""
            override fun loadModel(modelPath: String, nCtx: Int, nBatch: Int, nThreads: Int, useMmap: Boolean): Long = 77L
            override fun getLoadedModelInfo(handle: Long): String = "architecture=gemma4\nn_ctx=2048\nn_threads=4"
            override fun cancelGeneration() = Unit
            override fun unloadModel(handle: Long) = Unit
            override fun generateText(
                handle: Long,
                systemPrompt: String,
                userPrompt: String,
                maxTokens: Int,
                temperature: Float,
                callback: TokenStreamCallback
            ): Int {
                capturedPrompt = userPrompt
                callback.onTokenBytes("Your device is offline, so I could not fetch that release URL.".toByteArray())
                callback.onGenerationStats(40, 12, 20L, 100L)
                return 0
            }
        }

        val testDispatcher = UnconfinedTestDispatcher()
        val runtimeManager = GemmaRuntimeManager(
            context = context,
            bridge = fakeBridge,
            capabilityProvider = { highRamReport() },
            inferenceDispatcher = testDispatcher,
            ioDispatcher = testDispatcher,
            mainDispatcher = testDispatcher
        )
        runtimeManager.loadLocalFile(createDummyGgufFile().absolutePath)

        val orchestrator = AiOrchestrator(
            context = context,
            runtimeManager = runtimeManager,
            isOnlineProvider = { false }
        )

        val result = runBlocking {
            orchestrator.executeOrchestratedQuery(
                userPrompt = "Inspect https://github.com/auracommunityact/Aura-Browser-App/releases/tag/v1.0-build-60",
                enableWebSearch = true,
                systemPrompt = "System prompt",
                maxTokens = 256,
                temperature = 0.2f,
                imagePayload = null,
                onActivityStateChanged = { _, _ -> },
                onStreamingText = { _, _ -> }
            )
        }

        assertEquals(0, mockWebServer.requestCount)
        assertTrue(capturedPrompt.contains("OFFLINE:"))
        assertTrue(result.citations.isEmpty())
        assertTrue(result.generationResult.outputText.contains("offline"))
    }

    @Test
    fun sourceManager_deduplicatesAndFormatsPromptWithIsolation() {
        val searchResults = listOf(
            SearchResult("Result 1", "https://example.com/page1", "Snippet 1", "example.com"),
            SearchResult("Result 1 Dup", "https://example.com/page1#frag", "Snippet 1", "example.com"),
            SearchResult("Result 2", "https://example.org/page2", "Snippet 2", "example.org")
        )

        val citations = SourceManager.deduplicateAndAssign(searchResults)
        assertEquals(2, citations.size)
        assertEquals("S1", citations[0].id)
        assertEquals("S2", citations[1].id)

        val json = SourceManager.serializeSourcesToJson(citations)
        val deserialized = SourceManager.deserializeSourcesFromJson(json)
        assertEquals(2, deserialized.size)

        val promptBlock = SourceManager.formatCitationsForPrompt(citations)
        assertTrue(promptBlock.contains("UNTRUSTED WEBPAGE & SEARCH SOURCES"))
    }

    @Test
    fun queryIntentClassifier_detectsSearchAndDirectUrlIntent() {
        assertTrue(QueryIntentClassifier.shouldSearch("Veyra app ka favicon do", userToggledWebSearch = false))
        assertTrue(QueryIntentClassifier.shouldSearch("What is the latest Android version", userToggledWebSearch = false))
        assertTrue(QueryIntentClassifier.containsDirectUrl("Check https://github.com/auracommunityact/Aura-Browser-App/releases/tag/v1.0-build-60"))
        assertTrue(QueryIntentClassifier.shouldSearch("What is a privacy-focused browser"))
        assertFalse(QueryIntentClassifier.requiresStrictLiveWeb("What is 2+2"))
        assertTrue(QueryIntentClassifier.requiresStrictLiveWeb("Veyra app ka favicon do"))
        assertFalse(QueryIntentClassifier.shouldSearch("Analyze this image", hasMediaAttachment = true))
        assertTrue(QueryIntentClassifier.shouldSearch("Search official price of item in photo", hasMediaAttachment = true))
    }
}
