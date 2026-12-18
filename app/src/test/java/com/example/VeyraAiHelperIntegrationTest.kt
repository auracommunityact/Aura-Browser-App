package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.assistant.AiActivityState
import com.example.ai.assistant.AiAssistantUiState
import com.example.ai.assistant.ChatViewModel
import com.example.ai.data.AiActionType
import com.example.ai.data.AiMessageRole
import com.example.ai.data.AiModelIdentifiers
import com.example.ai.data.ChatRepository
import com.example.ai.data.ConversationEntity
import com.example.ai.data.MessageEntity
import com.example.ai.data.VeyraAiChatDatabase
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.TokenStreamCallback
import com.example.ai.nativebridge.VeyraLlamaNative
import com.example.ai.runtime.CompatibilityLevel
import com.example.ai.runtime.DeviceCapabilityReport
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.ModelLoadState
import com.example.ai.runtime.Phase1RuntimeUiState
import com.example.ai.runtime.VeyraAIManager
import com.example.ai.ui.AiAssistantScreen
import com.example.reader.ArticleBlock
import com.example.reader.ExtractedArticle
import com.example.settings.BrowserPreferences
import com.example.settings.ThemeMode
import com.example.tabs.BrowserTab
import com.example.ui.browser.BrowserScreen
import com.example.ui.home.HomeScreen
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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
@Config(sdk = [34])
class VeyraAiHelperIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var chatDb: VeyraAiChatDatabase
    private lateinit var tempModelFile: File

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        chatDb = Room.inMemoryDatabaseBuilder(context, VeyraAiChatDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempModelFile = File(context.cacheDir, "ai_helper_test_model.gguf").apply {
            writeText("GGUF-TEST")
        }
    }

    @After
    fun tearDown() {
        chatDb.close()
        tempModelFile.delete()
        Dispatchers.resetMain()
    }

    private fun highRamReport(): DeviceCapabilityReport = DeviceCapabilityReport(
        supportedAbis = listOf("arm64-v8a"),
        isArm64 = true,
        physicalRamBytes = 12L * 1024 * 1024 * 1024,
        availableRamBytes = 6L * 1024 * 1024 * 1024,
        isLowMemorySystemState = false,
        ramSourceLabel = "test",
        freeAppStorageBytes = 20L * 1024 * 1024 * 1024,
        recommendedThreads = 4,
        defaultContextTokens = 2048,
        level = CompatibilityLevel.SUPPORTED,
        summaryMessage = "Supported test device"
    )

    @Test(timeout = 20_000L)
    fun homeScreen_rendersAiHelperBelowSearchBarAndRemovesOverflowMenuEntry() {
        var aiHelperOpened = false
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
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
                    onOpenAiAssistant = { aiHelperOpened = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Home Page AI Helper button directly below search pill
        composeRule.onNodeWithTag("ntp_search_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("home_ai_helper_button").assertIsDisplayed()
        composeRule.onNodeWithText("AI Helper").assertIsDisplayed()
        composeRule.onNodeWithTag("home_ai_helper_button").performClick()
        assertTrue(aiHelperOpened)

        // Overflow menu no longer contains a duplicate AI Assistant / AI Helper navigation item
        composeRule.onNodeWithTag("home_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chrome_overflow_menu").assertIsDisplayed()
        composeRule.onNodeWithTag("chrome_menu_ai_assistant").assertDoesNotExist()
        composeRule.onNodeWithText("VEYRA AI Assistant").assertDoesNotExist()
    }

    @Test(timeout = 20_000L)
    fun browserScreen_rendersCompactVIconAlongsideAddressBarAndPreservesAddressBarControls() {
        var aiHelperOpened = false
        var siteInfoClicked = false
        var readingModeClicked = false
        val activeWebTab = BrowserTab(
            id = "tab-ai-1",
            title = "Android Developers",
            url = "https://developer.android.com/compose",
            isHomePage = false,
            isSecure = true,
            isLoading = false,
            canGoBack = true,
            canGoForward = false
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                BrowserScreen(
                    tab = activeWebTab,
                    tabCount = 2,
                    isBookmarked = false,
                    isFindInPageVisible = false,
                    unreadNotificationCount = 0,
                    onAttachGeckoView = { _, _ -> },
                    onDetachGeckoView = {},
                    onSubmitUrl = {},
                    onGoBack = { false },
                    onGoHome = {},
                    onReloadOrStop = {},
                    onToggleBookmark = {},
                    onToggleDesktopMode = {},
                    onOpenTabs = {},
                    onNewTab = {},
                    onOpenLibrary = {},
                    onOpenSettings = {},
                    onOpenSiteSettings = { siteInfoClicked = true },
                    onOpenNotificationCenter = {},
                    onToggleFindInPage = {},
                    onUpdateFindQuery = {},
                    onFindNext = {},
                    onResolveSslError = {},
                    onOpenInCustomTab = {},
                    onToggleReadingMode = { readingModeClicked = true },
                    onOpenAiAssistant = { aiHelperOpened = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Existing address bar controls remain functional
        composeRule.onNodeWithTag("browser_url_input").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_site_info_button").assertIsDisplayed().performClick()
        assertTrue(siteInfoClicked)
        composeRule.onNodeWithTag("browser_reading_mode_button").assertIsDisplayed().performClick()
        assertTrue(readingModeClicked)

        // Compact V-style AI Helper button is visible alongside address bar and opens AI Helper
        composeRule.onNodeWithTag("browser_ai_helper_button").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Open AI Helper", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("browser_ai_helper_button").performClick()
        assertTrue(aiHelperOpened)
    }

    @Test(timeout = 20_000L)
    fun chatViewModel_attachActiveWebpageContext_attachesUrlAndContextWithoutDuplicateEmptyChats() {
        val repo = ChatRepository(chatDb.conversationDao(), chatDb.messageDao())
        val bridge = DummyBridge()
        val aiManager = VeyraAIManager.createIsolatedForTesting(
            context = context,
            bridge = bridge,
            capabilityProvider = { highRamReport() }
        )
        val facade = GemmaRuntimeManager(aiManager)
        val vm = ChatViewModel(
            appContext = context,
            runtimeManager = facade,
            repository = repo
        )
        try {
            val convId1 = runBlocking { repo.createConversation() }
            vm.selectConversation(convId1)

            val article = ExtractedArticle(
                url = "https://example.org/privacy-guide",
                title = "Privacy Guide",
                byline = "Editorial",
                siteName = "example.org",
                blocks = listOf(ArticleBlock.Paragraph("Private browsing keeps trackers away."))
            )
            vm.attachActiveWebpageContext(
                pageUrl = "https://example.org/privacy-guide",
                pageTitle = "Privacy Guide",
                article = article
            )

            // Wait for coroutine attachment on existing empty conversation
            val deadline = System.currentTimeMillis() + 3_000L
            var updatedConv: ConversationEntity? = null
            while (System.currentTimeMillis() < deadline) {
                val c = runBlocking { repo.getConversation(convId1) }
                if (c?.pageUrl == "https://example.org/privacy-guide") {
                    updatedConv = c
                    break
                }
                Thread.sleep(20L)
            }
            assertNotNull(updatedConv)
            assertEquals("Privacy Guide", updatedConv?.pageTitle)
            assertTrue(updatedConv?.pageContextText.orEmpty().contains("Private browsing keeps trackers away."))

            // Should reuse existing empty conversation instead of creating a duplicate
            assertEquals(1, runBlocking { repo.getConversationsPaged(10, 0).size })

            // Fallback when article extraction is unavailable still passes URL + title context
            vm.attachActiveWebpageContext(
                pageUrl = "https://news.example.com/live",
                pageTitle = "Live News",
                article = null
            )
            val deadline2 = System.currentTimeMillis() + 3_000L
            var fallbackConv: ConversationEntity? = null
            while (System.currentTimeMillis() < deadline2) {
                val c = runBlocking { repo.getConversation(convId1) }
                if (c?.pageUrl == "https://news.example.com/live") {
                    fallbackConv = c
                    break
                }
                Thread.sleep(20L)
            }
            assertNotNull(fallbackConv)
            assertTrue(fallbackConv?.pageContextText.orEmpty().contains("https://news.example.com/live"))
            assertEquals(1, runBlocking { repo.getConversationsPaged(10, 0).size })
        } finally {
            aiManager.shutdownIsolatedTestRuntime()
        }
    }

    @Test(timeout = 20_000L)
    fun aiAssistantScreen_usesAiHelperBrandingAndHidesInternalModelAndLoadingStatuses() {
        val conv = ConversationEntity(
            id = 5L,
            title = "Webpage Help",
            messageCount = 2
        )
        val messages = listOf(
            MessageEntity(
                id = 1L,
                conversationId = 5L,
                role = AiMessageRole.USER.dbValue,
                content = "Summarize this article",
                actionType = AiActionType.CHAT.dbValue,
                timestamp = 1_700_000_000_000L
            ),
            MessageEntity(
                id = 2L,
                conversationId = 5L,
                role = AiMessageRole.ASSISTANT.dbValue,
                content = "Here is a concise summary.",
                modelId = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
                actionType = AiActionType.CHAT.dbValue,
                generatedTokens = 24,
                decodeMs = 1200L,
                timestamp = 1_700_000_002_000L
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                AiAssistantScreen(
                    uiState = AiAssistantUiState(
                        activeModelDisplayName = AiModelIdentifiers.GEMMA_4_E2B_DISPLAY,
                        isGenerating = true,
                        activeGenerationConversationId = 5L,
                        activityState = AiActivityState.THINKING,
                        streamingResponseText = ""
                    ),
                    runtimeState = Phase1RuntimeUiState(
                        capability = highRamReport(),
                        nativeLibraryLoaded = true,
                        nativeRuntimeInfo = "test",
                        selectedModelPath = tempModelFile.absolutePath,
                        selectedModelName = tempModelFile.name,
                        modelState = ModelLoadState.Ready(
                            com.example.ai.runtime.LoadedModelMetadata(
                                fileName = "gemma-4-E2B-it-Q4_0.gguf",
                                filePath = tempModelFile.absolutePath,
                                architecture = "gemma4",
                                description = "Gemma 4 E2B",
                                parameterCount = 2_300_000_000L,
                                modelSizeBytes = 1024L,
                                sha256 = "abc123",
                                verificationNote = "Verified",
                                contextTokens = 2048,
                                threadCount = 4
                            )
                        )
                    ),
                    conversations = listOf(conv),
                    activeConversation = conv,
                    messages = messages,
                    hasActiveWebTab = true,
                    activeTabTitle = "Example Page",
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
                    onDismissBanners = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Clean AI Helper branding is shown in top header, bubble header, and streaming indicator
        composeRule.onNodeWithTag("ai_top_bar_title").assertIsDisplayed()
        composeRule.onAllNodesWithText("AI Helper").onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag("ai_streaming_bubble").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_streaming_status_label").assertIsDisplayed()

        // Internal model names, quantization, telemetry, and technical statuses are hidden
        composeRule.onNodeWithText("Gemma 4", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText(".gguf", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("tok/s", substring = true, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText("AI Ready", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Initializing", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("VEYRA AI", substring = false).assertDoesNotExist()

        // Overflow menu also removes "Select local GGUF / parts"
        composeRule.onNodeWithTag("ai_more_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_select_gguf_menu_item").assertDoesNotExist()
    }

    private class DummyBridge : LlamaNativeBridge {
        override val isLibraryLoaded: Boolean = true
        override val loadFailureReason: String? = null
        override fun initBackend(): Boolean = true
        override fun getRuntimeInfo(): String = "commit=${VeyraLlamaNative.PINNED_LLAMA_CPP_COMMIT}"
        override fun getLastError(): String = ""
        override fun loadModel(modelPath: String, nCtx: Int, nBatch: Int, nThreads: Int, useMmap: Boolean): Long = 1L
        override fun getLoadedModelInfo(handle: Long): String = "architecture=gemma4"
        override fun generateText(
            handle: Long,
            systemPrompt: String,
            userPrompt: String,
            maxTokens: Int,
            temperature: Float,
            callback: TokenStreamCallback
        ): Int = 0
        override fun cancelGeneration() = Unit
        override fun unloadModel(handle: Long) = Unit
    }
}
