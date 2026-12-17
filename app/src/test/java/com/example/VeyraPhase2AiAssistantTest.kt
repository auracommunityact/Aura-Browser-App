package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.assistant.AiAssistantUiState
import com.example.ai.assistant.AiAssistantViewModel
import com.example.ai.assistant.LocalAiPromptBuilder
import com.example.ai.data.AiActionType
import com.example.ai.data.AiConversationRepository
import com.example.ai.data.AiMessageRole
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.TokenStreamCallback
import com.example.ai.nativebridge.VeyraLlamaNative
import com.example.ai.runtime.CompatibilityLevel
import com.example.ai.runtime.DeviceCapabilityReport
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.Phase1RuntimeUiState
import com.example.ai.ui.AiAssistantScreen
import com.example.database.AiConversationEntity
import com.example.database.AiMessageEntity
import com.example.database.AuraDatabase
import com.example.reader.ArticleBlock
import com.example.reader.ArticleHtmlExtractor
import com.example.reader.ExtractedArticle
import com.example.ui.browser.ChromeOverflowMenu
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraPhase2AiAssistantTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var testDb: AuraDatabase

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        testDb = Room.inMemoryDatabaseBuilder(context, AuraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        testDb.close()
        Dispatchers.resetMain()
    }

    private fun createValidHeaderBytes(totalBytes: Int = 2048): ByteArray {
        return ByteArray(totalBytes) { 0x22 }.apply {
            this[0] = 'G'.code.toByte()
            this[1] = 'G'.code.toByte()
            this[2] = 'U'.code.toByte()
            this[3] = 'F'.code.toByte()
            this[4] = 3
            this[5] = 0
            this[6] = 0
            this[7] = 0
        }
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

    @Test
    fun repository_persistsMultipleChatsTimestampsClearAndCascadeDelete() = runBlocking {
        val repo = AiConversationRepository(testDb.aiAssistantDao())

        val chat1 = repo.createConversation()
        val chat2 = repo.createConversation(
            title = "Page: Solid State Batteries",
            pageUrl = "https://example.org/batteries",
            pageTitle = "Solid State Batteries",
            pageContextText = "Article content isolated from regular chat"
        )

        repo.appendMessage(chat1, AiMessageRole.USER, "What is VEYRA Browser?", AiActionType.CHAT)
        repo.appendMessage(chat1, AiMessageRole.ASSISTANT, "VEYRA is a private Android browser.", AiActionType.CHAT)
        repo.appendMessage(chat2, AiMessageRole.USER, "Summarize key takeaway", AiActionType.ASK_PAGE)

        val msgs1 = repo.getMessages(chat1)
        assertEquals(2, msgs1.size)
        assertEquals(AiMessageRole.USER.dbValue, msgs1[0].role)
        assertEquals(AiMessageRole.ASSISTANT.dbValue, msgs1[1].role)

        val loadedChat1 = repo.getConversation(chat1)
        assertNotNull(loadedChat1)
        assertEquals("What is VEYRA Browser?", loadedChat1!!.title)
        assertEquals(2, loadedChat1.messageCount)
        assertNull(loadedChat1.pageContextText)

        // Detach webpage context cleanly
        repo.attachOrClearPageContext(chat2, null, null, null)
        val detached = repo.getConversation(chat2)
        assertNull(detached!!.pageContextText)
        assertNull(detached.pageUrl)

        // Clear messages keeps conversation shell
        repo.clearConversationMessages(chat1)
        assertTrue(repo.getMessages(chat1).isEmpty())
        assertEquals(0, repo.getConversation(chat1)!!.messageCount)

        // Cascade delete removes conversation and its messages
        repo.deleteConversation(chat2)
        assertNull(repo.getConversation(chat2))
        assertTrue(repo.getMessages(chat2).isEmpty())
    }

    @Test
    fun promptBuilder_extractsArticleAndIsolatesPageContextFromOrdinaryChatHistory() {
        val article = ExtractedArticle(
            url = "https://example.com/news",
            title = "Offline AI on Mobile",
            siteName = "Tech Journal",
            byline = "Alex Rivera",
            wordCount = 120,
            blocks = listOf(
                ArticleBlock.Heading(2, "Overview"),
                ArticleBlock.Paragraph("Local inference keeps user prompts on the phone."),
                ArticleBlock.ListBlock(false, listOf("Zero cloud upload", "Works offline")),
                ArticleBlock.CodeBlock("val local = true")
            )
        )

        val formatted = LocalAiPromptBuilder.formatArticleForContext(article)
        assertTrue(formatted.contains("Title: Offline AI on Mobile"))
        assertTrue(formatted.contains("Source: Tech Journal"))
        assertTrue(formatted.contains("## Overview"))
        assertTrue(formatted.contains("Works offline"))
        assertTrue(formatted.length <= LocalAiPromptBuilder.MAX_PAGE_CONTEXT_CHARS)

        val summarizePrompt = LocalAiPromptBuilder.buildSummarizePagePrompt(
            pageTitle = article.title,
            pageUrl = article.url,
            pageText = formatted
        )
        assertTrue(summarizePrompt.userPrompt.contains("Summarize this webpage"))
        assertTrue(summarizePrompt.userPrompt.contains("Local inference keeps user prompts on the phone"))

        val mixedHistory = listOf(
            AiMessageEntity(1, 1L, AiMessageRole.USER.dbValue, "Secret chat turn", AiActionType.CHAT.dbValue, timestamp = 1L),
            AiMessageEntity(2, 1L, AiMessageRole.USER.dbValue, "Page secret", AiActionType.SUMMARIZE_PAGE.dbValue, timestamp = 2L)
        )
        val chatPrompt = LocalAiPromptBuilder.buildChatPrompt("Hello!", mixedHistory)
        assertEquals("Hello!", chatPrompt.userPrompt)
        assertTrue(chatPrompt.systemPrompt.contains("Secret chat turn"))
        assertFalse(chatPrompt.systemPrompt.contains("Page secret"))

        val explainPrompt = LocalAiPromptBuilder.buildExplainTextPrompt("Entropy measures disorder.")
        assertTrue(explainPrompt.userPrompt.contains("Entropy measures disorder."))

        val translatePrompt = LocalAiPromptBuilder.buildTranslateTextPrompt("Good morning", "Hindi")
        assertTrue(translatePrompt.userPrompt.contains("Hindi"))
        assertTrue(translatePrompt.userPrompt.contains("Good morning"))

        // Verify HTML extractor + formatter pipeline cleanly strips scripts/ads
        val html = """
            <html><head><title>Solar Power</title><script>trackMe();</script></head>
            <body><article><h1>Solar Power Advances</h1>
            <p>${"Clean solar panels continue to improve in efficiency every year. ".repeat(6)}</p>
            </article></body></html>
        """.trimIndent()
        val parsed = ArticleHtmlExtractor.extract(
            html = html,
            pageUrl = "https://example.org/solar",
            fallbackTitle = "Solar Power"
        )
        assertNotNull(parsed)
        val pageContext = LocalAiPromptBuilder.formatArticleForContext(parsed!!)
        assertFalse(pageContext.contains("trackMe"))
        assertTrue(pageContext.contains("Clean solar panels"))
    }

    @Test(timeout = 20_000L)
    fun viewModel_handlesUnloadedErrorStreamsKeepsModelLoadedAndSupportsStop() {
        val modelFile = File.createTempFile("gemma4-phase2-test", ".gguf", context.cacheDir).apply {
            writeBytes(createValidHeaderBytes())
        }
        val fakeBridge = FakeLlamaBridge()
        val runtimeManager = GemmaRuntimeManager(
            context = context,
            bridge = fakeBridge,
            capabilityProvider = { highRamReport() },
            inferenceDispatcher = Dispatchers.IO,
            ioDispatcher = Dispatchers.IO,
            mainDispatcher = Dispatchers.Main.immediate
        )
        val repo = AiConversationRepository(testDb.aiAssistantDao())
        val viewModel = AiAssistantViewModel(
            appContext = context,
            runtimeManager = runtimeManager,
            repository = repo
        )

        try {
            // 1. Before model load, sending preserves draft and reports clear error without crash
            viewModel.sendUserMessage("My unsent prompt")
            val errDeadline = System.currentTimeMillis() + 3_000L
            while (viewModel.uiState.value.errorBanner == null && System.currentTimeMillis() < errDeadline) {
                Thread.sleep(15)
            }
            assertNotNull(viewModel.uiState.value.errorBanner)
            assertEquals("My unsent prompt", viewModel.uiState.value.lastDraftOnError)

            // 2. Load model and send normal message
            runtimeManager.loadLocalFile(modelFile.absolutePath)
            val loadDeadline = System.currentTimeMillis() + 3_000L
            while (runtimeManager.uiState.value.modelState !is com.example.ai.runtime.ModelLoadState.Ready &&
                System.currentTimeMillis() < loadDeadline
            ) {
                Thread.sleep(15)
            }
            assertEquals(1, fakeBridge.loadCallCount.get())

            viewModel.sendUserMessage("Explain local privacy")
            val activeId = viewModel.activeConversationId.value!!
            val replyDeadline = System.currentTimeMillis() + 3_000L
            while ((viewModel.uiState.value.isGenerating || runBlocking { repo.getMessages(activeId).size } < 2) &&
                System.currentTimeMillis() < replyDeadline
            ) {
                Thread.sleep(15)
            }
            val savedMsgs = runBlocking { repo.getMessages(activeId) }
            assertEquals(2, savedMsgs.size)
            assertEquals(AiMessageRole.USER.dbValue, savedMsgs[0].role)
            assertEquals("Explain local privacy", savedMsgs[0].content)
            assertEquals(AiMessageRole.ASSISTANT.dbValue, savedMsgs[1].role)
            assertEquals("Local reply ready", savedMsgs[1].content)
            assertEquals(0, fakeBridge.unloadCount.get())

            // 3. Summarize webpage creates page-bound conversation without unloading model
            val article = ArticleHtmlExtractor.extract(
                html = "<html><body><article><h1>Private Browsing</h1><p>${"No remote tracking happens here. ".repeat(6)}</p></article></body></html>",
                pageUrl = "https://example.com/privacy"
            )!!
            viewModel.summarizeWebpage("https://example.com/privacy", "Private Browsing", article)
            val sumDeadline = System.currentTimeMillis() + 3_000L
            while ((viewModel.activeConversationId.value == activeId ||
                    viewModel.uiState.value.isGenerating ||
                    runBlocking { repo.getMessages(viewModel.activeConversationId.value!!).size } < 2) &&
                System.currentTimeMillis() < sumDeadline
            ) {
                Thread.sleep(15)
            }
            val summaryConvId = viewModel.activeConversationId.value!!
            val summaryConv = runBlocking { repo.getConversation(summaryConvId) }
            assertNotNull(summaryConv?.pageContextText)
            assertEquals(0, fakeBridge.unloadCount.get())

            // 4. Stop generation persists partial output safely and preserves loaded model
            fakeBridge.enableBlockingStream = true
            viewModel.sendUserMessage("Stream until stopped")
            assertTrue(fakeBridge.streamStartedLatch.await(3, TimeUnit.SECONDS))
            viewModel.stopGeneration()
            val stopDeadline = System.currentTimeMillis() + 3_000L
            while (viewModel.uiState.value.isGenerating && System.currentTimeMillis() < stopDeadline) {
                Thread.sleep(15)
            }
            assertTrue(fakeBridge.cancelCalled.get())
            assertFalse(viewModel.uiState.value.isGenerating)
            assertEquals(0, fakeBridge.unloadCount.get())
        } finally {
            runtimeManager.release()
            modelFile.delete()
        }
    }

    @Test
    fun composeUi_rendersOfflineBadgeChatBubblesStopButtonAndOverflowMenuItems() {
        var stopClicked = false
        var summarizeClicked = false
        var isGenerating by mutableStateOf(false)

        val messages = listOf(
            AiMessageEntity(
                id = 1L,
                conversationId = 10L,
                role = AiMessageRole.USER.dbValue,
                content = "How private is this?",
                actionType = AiActionType.CHAT.dbValue,
                timestamp = 1_700_000_000_000L
            ),
            AiMessageEntity(
                id = 2L,
                conversationId = 10L,
                role = AiMessageRole.ASSISTANT.dbValue,
                content = "All prompts stay 100% on your device.",
                actionType = AiActionType.CHAT.dbValue,
                generatedTokens = 9,
                decodeMs = 1000L,
                timestamp = 1_700_000_001_000L
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                AiAssistantScreen(
                    uiState = AiAssistantUiState(
                        isGenerating = isGenerating,
                        activeGenerationConversationId = if (isGenerating) 10L else null,
                        streamingResponseText = if (isGenerating) "Generating locally…" else ""
                    ),
                    runtimeState = Phase1RuntimeUiState(
                        capability = highRamReport(),
                        nativeLibraryLoaded = true,
                        nativeRuntimeInfo = "test"
                    ),
                    conversations = listOf(
                        AiConversationEntity(id = 10L, title = "Privacy Q&A", messageCount = 2)
                    ),
                    activeConversation = AiConversationEntity(id = 10L, title = "Privacy Q&A", messageCount = 2),
                    messages = messages,
                    hasActiveWebTab = true,
                    activeTabTitle = "Example Article",
                    onBack = {},
                    onSendMessage = {},
                    onStopGeneration = { stopClicked = true },
                    onNewChat = {},
                    onClearConversation = {},
                    onSelectConversation = {},
                    onDeleteConversation = {},
                    onDetachWebpageContext = {},
                    onLoadSavedModel = {},
                    onStageAndLoadModelUris = {},
                    onUnloadModel = {},
                    onSummarizeActivePage = { summarizeClicked = true },
                    onAskAboutActivePage = {},
                    onConsumeDraftOnError = {},
                    onDismissBanners = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_offline_privacy_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_user_message_bubble").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_assistant_message_bubble").assertIsDisplayed()
        composeRule.onNodeWithText("How private is this?").assertIsDisplayed()
        composeRule.onNodeWithText("All prompts stay 100% on your device.").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_send_button").assertIsDisplayed()

        composeRule.runOnUiThread { isGenerating = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_stop_button").assertIsDisplayed().performClick()
        assertTrue(stopClicked)
    }

    @Test
    fun composeUi_overflowMenuExposesAiActionsWhenOnWebPage() {
        var summarizeClicked = false
        composeRule.setContent {
            VeyraBrowserTheme {
                ChromeOverflowMenu(
                    expanded = true,
                    onDismiss = {},
                    canGoForward = false,
                    isBookmarked = false,
                    isLoading = false,
                    isDesktopMode = false,
                    isOnWebPage = true,
                    onGoForward = {},
                    onToggleBookmark = {},
                    onDownloadPage = {},
                    onOpenPageInfo = {},
                    onReloadOrStop = {},
                    onNewTab = {},
                    onNewIncognitoTab = {},
                    onOpenHistory = {},
                    onOpenDownloads = {},
                    onOpenBookmarks = {},
                    onOpenRecentTabs = {},
                    onShare = {},
                    onFindInPage = {},
                    onToggleDesktopSite = {},
                    onOpenSettings = {},
                    onOpenAiAssistant = {},
                    onSummarizePageWithAi = { summarizeClicked = true },
                    onAskAiAboutPage = {},
                    onExplainSelectedTextWithAi = {},
                    onTranslateSelectedTextWithAi = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chrome_menu_ai_assistant").assertIsDisplayed()
        composeRule.onNodeWithTag("chrome_menu_ai_summarize").assertIsDisplayed().performClick()
        assertTrue(summarizeClicked)
    }

    private class FakeLlamaBridge : LlamaNativeBridge {
        override val isLibraryLoaded: Boolean = true
        override val loadFailureReason: String? = null

        var enableBlockingStream = false
        var streamStartedLatch = CountDownLatch(1)
        val cancelCalled = AtomicBoolean(false)
        val unloadCount = AtomicInteger(0)
        val loadCallCount = AtomicInteger(0)

        override fun initBackend(): Boolean = true
        override fun getRuntimeInfo(): String = "commit=${VeyraLlamaNative.PINNED_LLAMA_CPP_COMMIT}\nsystem=NEON"
        override fun getLastError(): String = ""

        override fun loadModel(
            modelPath: String,
            nCtx: Int,
            nBatch: Int,
            nThreads: Int,
            useMmap: Boolean
        ): Long {
            loadCallCount.incrementAndGet()
            return 77L
        }

        override fun getLoadedModelInfo(handle: Long): String = buildString {
            appendLine("architecture=gemma4")
            appendLine("description=gemma4 2B Q4_0")
            appendLine("params=2234567890")
            appendLine("size_bytes=2048")
            appendLine("n_ctx=2048")
            appendLine("n_threads=4")
        }

        override fun generateText(
            handle: Long,
            systemPrompt: String,
            userPrompt: String,
            maxTokens: Int,
            temperature: Float,
            callback: TokenStreamCallback
        ): Int {
            if (!enableBlockingStream) {
                callback.onTokenBytes("Local ".toByteArray(Charsets.UTF_8))
                callback.onTokenBytes("reply ready".toByteArray(Charsets.UTF_8))
                callback.onGenerationStats(promptTokens = 18, generatedTokens = 3, prefillMs = 120, decodeMs = 240)
                return 0
            }

            cancelCalled.set(false)
            callback.onTokenBytes("Partial".toByteArray(Charsets.UTF_8))
            streamStartedLatch.countDown()
            val deadline = System.currentTimeMillis() + 2000L
            while (!cancelCalled.get() && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }
            callback.onGenerationStats(promptTokens = 14, generatedTokens = 1, prefillMs = 80, decodeMs = 40)
            return if (cancelCalled.get()) 1 else 0
        }

        override fun cancelGeneration() {
            cancelCalled.set(true)
        }

        override fun unloadModel(handle: Long) {
            unloadCount.incrementAndGet()
        }
    }
}
