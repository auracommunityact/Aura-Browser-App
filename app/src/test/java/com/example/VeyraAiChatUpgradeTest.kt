package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import android.graphics.Bitmap
import android.media.ExifInterface
import androidx.compose.material3.lightColorScheme
import com.example.ai.assistant.AiActivityState
import com.example.ai.assistant.AiAssistantUiState
import com.example.ai.assistant.ChatViewModel
import com.example.ai.assistant.ConversationDateBucket
import com.example.ai.data.AiActionType
import com.example.ai.data.AiChatKeyManager
import com.example.ai.data.AiMessageRole
import com.example.ai.data.AiModelIdentifiers
import com.example.ai.data.ChatRepository
import com.example.ai.data.ConversationEntity
import com.example.ai.data.MessageEntity
import com.example.ai.data.MessageGenerationStatus
import com.example.ai.data.TestAiChatMasterKeyProvider
import com.example.ai.data.VeyraAiChatDatabase
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.TokenStreamCallback
import com.example.ai.nativebridge.VeyraLlamaNative
import com.example.ai.runtime.CompatibilityLevel
import com.example.ai.runtime.DeviceCapabilityReport
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.ImagePreprocessor
import com.example.ai.runtime.ModelLoadState
import com.example.ai.runtime.PendingImageAttachment
import com.example.ai.runtime.Phase1RuntimeUiState
import com.example.ai.runtime.RgbImagePayload
import com.example.ai.ui.AiAssistantScreen
import com.example.ai.ui.AiMarkdownParser
import com.example.ai.ui.MarkdownBlock
import com.example.ai.ui.buildMarkdownInlineAnnotatedString
import com.example.browser.GeckoEngineInfo
import com.example.settings.BrowserPreferences
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraAiChatUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var chatDb: VeyraAiChatDatabase

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        File(context.noBackupFilesDir, "veyra_ai_vault").deleteRecursively()
        chatDb = Room.inMemoryDatabaseBuilder(context, VeyraAiChatDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        chatDb.close()
        File(context.noBackupFilesDir, "veyra_ai_vault").deleteRecursively()
        Dispatchers.resetMain()
    }

    private fun createValidGgufHeaderBytes(totalBytes: Int = 2048): ByteArray {
        return ByteArray(totalBytes) { 0x17 }.apply {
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

    private fun parseXmlPaths(resId: Int): List<String> {
        val paths = mutableListOf<String>()
        val parser = context.resources.getXml(resId)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                for (i in 0 until parser.attributeCount) {
                    if (parser.getAttributeName(i) == "path") {
                        paths.add(parser.getAttributeValue(i))
                    }
                }
            }
            event = parser.next()
        }
        return paths
    }

    @Test
    fun keyManager_wrapsUnwrapsDeterministicallyAndIsolatesFromBrowserDb() {
        val keyManager = AiChatKeyManager(context, TestAiChatMasterKeyProvider())
        assertFalse(keyManager.hasPersistedKeyBlob())

        val firstKey = keyManager.getOrCreateDatabaseKeyBytes()
        assertEquals(32, firstKey.size)
        assertTrue(firstKey.any { it.toInt() != 0 })
        assertTrue(keyManager.hasPersistedKeyBlob())

        val secondKey = keyManager.getOrCreateDatabaseKeyBytes()
        assertArrayEquals(firstKey, secondKey)

        // Separate database name from browser database
        assertEquals("veyra_ai_chat.db", VeyraAiChatDatabase.DATABASE_NAME)
        assertNotEquals("aura_browser.db", VeyraAiChatDatabase.DATABASE_NAME)

        // Verify cloud backup & device transfer exclusions include AI DB and key vault
        val backupPaths = parseXmlPaths(R.xml.backup_rules)
        val extractionPaths = parseXmlPaths(R.xml.data_extraction_rules)
        assertTrue(backupPaths.contains("veyra_ai_chat.db"))
        assertTrue(backupPaths.contains("veyra_ai_vault"))
        assertTrue(extractionPaths.contains("veyra_ai_chat.db"))
        assertTrue(extractionPaths.contains("veyra_ai_vault"))
    }

    @Test
    fun chatRepository_supportsPaginationSearchEscapingRenameEditRegenerateAndRecovery() = runBlocking {
        val repo = ChatRepository(chatDb.conversationDao(), chatDb.messageDao())

        val convA = repo.createConversation()
        val u1 = repo.appendMessage(convA, AiMessageRole.USER, "Explain 100% private_key security")
        val a1 = repo.appendMessage(convA, AiMessageRole.ASSISTANT, "First answer about AES-256.")
        val u2 = repo.appendMessage(convA, AiMessageRole.USER, "Follow up question")
        val a2 = repo.appendMessage(convA, AiMessageRole.ASSISTANT, "Second answer.")

        // Auto-title from first user message
        val loadedA = repo.getConversation(convA)
        assertNotNull(loadedA)
        assertTrue(loadedA!!.title.contains("100% private_key"))
        assertEquals(4, loadedA.messageCount)

        // Windowed recent messages & descending paging
        val recent2 = repo.observeRecentMessages(convA, windowLimit = 2).first()
        assertEquals(listOf(u2, a2), recent2.map { it.id })
        val olderPage = repo.getMessagesPageDescending(convA, limit = 2, offset = 2)
        assertEquals(listOf(a1, u1), olderPage.map { it.id })

        // SQL LIKE escaping: "%_%" literal should match convA and NOT a second unrelated conv
        val convB = repo.createConversation()
        repo.appendMessage(convB, AiMessageRole.USER, "Normal gardening advice")
        val exactMatch = repo.searchConversations("100% private_key").first()
        assertEquals(listOf(convA), exactMatch.map { it.id })

        // Rename conversation
        repo.renameConversation(convA, "AES Key Deep Dive")
        assertEquals("AES Key Deep Dive", repo.getConversation(convA)!!.title)

        // Regenerate turn deletes target assistant message + downstream turns
        val regen = repo.prepareRegenerateTurn(convA, a1)
        assertNotNull(regen)
        assertEquals(u1, regen!!.first.id)
        assertEquals(listOf(u1), repo.getAllMessages(convA).map { it.id })

        // Append reply then test Edit User Message deletes downstream turns
        repo.appendMessage(convA, AiMessageRole.ASSISTANT, "Old regenerated reply")
        val edited = repo.prepareEditUserMessage(convA, u1, "Updated prompt on SQLCipher")
        assertNotNull(edited)
        assertEquals("Updated prompt on SQLCipher", edited!!.first.content)
        assertNotNull(edited.first.editedAt)
        assertEquals(1, repo.getAllMessages(convA).size)

        // Interrupted STREAMING recovery marks as STOPPED
        val streamId = repo.appendMessage(
            conversationId = convB,
            role = AiMessageRole.ASSISTANT,
            content = "",
            generationStatus = MessageGenerationStatus.STREAMING
        )
        val recovered = repo.recoverInterruptedGenerations()
        assertTrue(recovered >= 1)
        val recoveredMsg = chatDb.messageDao().getMessageById(streamId)
        assertEquals(MessageGenerationStatus.STOPPED.dbValue, recoveredMsg!!.generationStatus)
        assertTrue(recoveredMsg.isCancelled)

        // Delete single and delete all
        repo.deleteConversation(convB)
        assertNull(repo.getConversation(convB))
        repo.deleteAllConversations()
        assertEquals(0, repo.observeConversations().first().size)
    }

    @Test(timeout = 25_000L)
    fun chatViewModel_streamsStopsEditsRegeneratesGroupsByDateAndPersistsAcrossRestart() {
        val modelFile = File.createTempFile("gemma4-upgrade-test", ".gguf", context.cacheDir).apply {
            writeBytes(createValidGgufHeaderBytes())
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
        val repo = ChatRepository(chatDb.conversationDao(), chatDb.messageDao())
        val viewModel = ChatViewModel(
            appContext = context,
            runtimeManager = runtimeManager,
            repository = repo
        )

        try {
            // Load model
            runtimeManager.loadLocalFile(modelFile.absolutePath)
            val loadDeadline = System.currentTimeMillis() + 3_000L
            while (runtimeManager.uiState.value.modelState !is ModelLoadState.Ready &&
                System.currentTimeMillis() < loadDeadline
            ) {
                Thread.sleep(15)
            }
            assertTrue(runtimeManager.uiState.value.modelState is ModelLoadState.Ready)

            // 1. Send message -> generates streamed markdown response
            fakeBridge.nextReply = "## Local Summary\n```kotlin\nval private = true\n```"
            viewModel.sendUserMessage("Show Kotlin privacy snippet")
            waitUntil { viewModel.activeConversationId.value != null }
            val convId = viewModel.activeConversationId.value!!
            waitUntil {
                val msgs = runBlocking { repo.getAllMessages(convId) }
                msgs.size == 2 &&
                    msgs[1].generationStatus == MessageGenerationStatus.COMPLETED.dbValue &&
                    !viewModel.uiState.value.isGenerating
            }

            val initialMsgs = runBlocking { repo.getAllMessages(convId) }
            assertEquals(2, initialMsgs.size)
            assertTrue(initialMsgs[1].content.contains("val private = true"))

            // 2. Regenerate assistant response replaces reply cleanly
            fakeBridge.nextReply = "Regenerated concise response."
            viewModel.regenerateResponse(initialMsgs[1].id)
            waitUntil {
                val msgs = runBlocking { repo.getAllMessages(convId) }
                msgs.size == 2 && msgs[1].content == "Regenerated concise response." && !viewModel.uiState.value.isGenerating
            }

            // 3. Edit user message replaces downstream reply
            fakeBridge.nextReply = "Answer to edited question."
            viewModel.beginEditingMessage(initialMsgs[0])
            assertNotNull(viewModel.uiState.value.editingMessage)
            viewModel.sendUserMessage("Edited privacy question")
            waitUntil {
                val msgs = runBlocking { repo.getAllMessages(convId) }
                msgs.size == 2 && msgs[0].content == "Edited privacy question" &&
                    msgs[1].content == "Answer to edited question." && !viewModel.uiState.value.isGenerating
            }

            // 4. Stop generation mid-stream
            fakeBridge.enableBlockingStream = true
            viewModel.sendUserMessage("Long streaming prompt")
            assertTrue(fakeBridge.streamStartedLatch.await(3, TimeUnit.SECONDS))
            viewModel.stopGeneration()
            waitUntil { !viewModel.uiState.value.isGenerating }
            assertTrue(fakeBridge.cancelCalled.get())

            // 5. Simulate restart: fresh ChatViewModel restores conversation & messages
            val restartedVm = ChatViewModel(
                appContext = context,
                runtimeManager = runtimeManager,
                repository = repo
            )
            waitUntil { restartedVm.activeConversationId.value == convId }
            val persistedMsgs = runBlocking { repo.getAllMessages(convId) }
            assertEquals(4, persistedMsgs.size)

            // 6. Date grouping buckets
            val now = 1_750_000_000_000L
            val day = 86_400_000L
            val grouped = ChatViewModel.groupConversationsByDate(
                conversations = listOf(
                    ConversationEntity(id = 1, title = "Now", updatedAt = now),
                    ConversationEntity(id = 2, title = "Yest", updatedAt = now - day),
                    ConversationEntity(id = 3, title = "Week", updatedAt = now - 4 * day),
                    ConversationEntity(id = 4, title = "Month", updatedAt = now - 15 * day),
                    ConversationEntity(id = 5, title = "Old", updatedAt = now - 60 * day)
                ),
                nowMillis = now
            )
            assertEquals(
                listOf(
                    ConversationDateBucket.TODAY,
                    ConversationDateBucket.YESTERDAY,
                    ConversationDateBucket.PREVIOUS_7_DAYS,
                    ConversationDateBucket.PREVIOUS_30_DAYS,
                    ConversationDateBucket.OLDER
                ),
                grouped.map { it.bucket }
            )
        } finally {
            runtimeManager.release()
            modelFile.delete()
        }
    }

    @Test
    fun markdownParser_parsesCodeBlocksTablesQuotesListsAndStreamingUnclosedFence() {
        val md = """
            # Architecture
            - Local **SQLCipher** store
            1. First step
            > Privacy note

            | Layer | Status |
            | --- | --- |
            | DB | Encrypted |

            ```kotlin
            fun greet() = "hi"
            ```
        """.trimIndent()

        val blocks = AiMarkdownParser.parse(md)
        assertTrue(blocks.any { it is MarkdownBlock.Heading && it.text == "Architecture" })
        assertTrue(blocks.any { it is MarkdownBlock.BulletItem })
        assertTrue(blocks.any { it is MarkdownBlock.OrderedItem })
        assertTrue(blocks.any { it is MarkdownBlock.Quote && it.text.contains("Privacy note") })
        assertTrue(blocks.any { it is MarkdownBlock.Table && it.headers == listOf("Layer", "Status") })
        assertTrue(blocks.any { it is MarkdownBlock.CodeBlock && it.language == "kotlin" && it.isClosed })

        val unclosed = AiMarkdownParser.parse("```python\nprint(1)")
        val codeBlock = unclosed.single() as MarkdownBlock.CodeBlock
        assertEquals("python", codeBlock.language)
        assertFalse(codeBlock.isClosed)
    }

    @Test
    fun composeUi_drawerMarkdownActionsAndAttachmentSheetWork() {
        val now = System.currentTimeMillis()
        var renamedTitle: String? = null
        var clearedAll = false
        var regeneratedId: Long? = null
        var editingId: Long? = null
        var copiedCodeValue: String? = null

        val convs = listOf(
            ConversationEntity(
                id = 10L,
                title = "Kotlin Coroutines Help",
                lastMessagePreview = "Use suspendCancellableCoroutine",
                updatedAt = now,
                messageCount = 2
            ),
            ConversationEntity(
                id = 11L,
                title = "Yesterday Privacy Notes",
                lastMessagePreview = "Zero cloud telemetry",
                updatedAt = now - 86_400_000L,
                messageCount = 1
            )
        )
        val msgs = listOf(
            MessageEntity(
                id = 101L,
                conversationId = 10L,
                role = AiMessageRole.USER.dbValue,
                content = "Show a Kotlin block and table",
                actionType = AiActionType.CHAT.dbValue,
                timestamp = now - 2000L
            ),
            MessageEntity(
                id = 102L,
                conversationId = 10L,
                role = AiMessageRole.ASSISTANT.dbValue,
                content = "Here you go:\n```kotlin\nval safe = true\n```\n| Key | Mode |\n| --- | --- |\n| AES | 256 |",
                actionType = AiActionType.CHAT.dbValue,
                modelId = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
                generatedTokens = 12,
                decodeMs = 1000L,
                timestamp = now - 1000L
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                AiAssistantScreen(
                    uiState = AiAssistantUiState(activeModelDisplayName = AiModelIdentifiers.GEMMA_4_E2B_DISPLAY),
                    runtimeState = Phase1RuntimeUiState(
                        capability = highRamReport(),
                        nativeLibraryLoaded = true,
                        nativeRuntimeInfo = "test"
                    ),
                    conversations = convs,
                    activeConversation = convs.first(),
                    messages = msgs,
                    hasActiveWebTab = true,
                    activeTabTitle = "Android Privacy Docs",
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
                    onCopiedMessageFeedback = {},
                    onRenameConversation = { _, newTitle -> renamedTitle = newTitle },
                    onClearAllConversations = { clearedAll = true },
                    onBeginEditMessage = { editingId = it.id },
                    onRegenerateResponse = { regeneratedId = it.id }
                )
            }
        }

        composeRule.waitForIdle()
        // Top navigation & model label + Markdown rendering
        composeRule.onNodeWithTag("ai_offline_privacy_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_top_model_label").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_markdown_code_block").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_markdown_table").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_code_copy_button").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(2_000L)
        composeRule.waitForIdle()

        // User edit & assistant regenerate actions
        composeRule.onNodeWithTag("ai_user_edit_101").performClick()
        assertEquals(101L, editingId)
        composeRule.onNodeWithTag("ai_assistant_regenerate_102").performClick()
        assertEquals(102L, regeneratedId)

        // Attachment sheet opens
        composeRule.onNodeWithTag("ai_attachment_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_attachment_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_attach_webpage_option").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_attach_local_file_option").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_attach_webpage_option").performClick()
        composeRule.mainClock.advanceTimeBy(1_000L)
        composeRule.waitForIdle()

        // Open Navigation Drawer and verify date sections, rename, and clear all
        composeRule.onNodeWithTag("ai_drawer_button").performClick()
        composeRule.mainClock.advanceTimeBy(1_000L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_navigation_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_drawer_section_today").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_drawer_section_yesterday").assertIsDisplayed()
        composeRule.onNodeWithText("Chat Storage: Local Only").assertIsDisplayed()

        // Rename active conversation from drawer menu
        composeRule.onNodeWithTag("ai_drawer_item_menu_10").performClick()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("ai_drawer_rename_10").performClick()
        repeat(6) {
            composeRule.mainClock.advanceTimeByFrame()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        composeRule.onNodeWithTag("ai_rename_dialog_input").performTextReplacement("Kotlin Coroutines Help Renamed")
        repeat(3) {
            composeRule.mainClock.advanceTimeByFrame()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        composeRule.onNodeWithTag("ai_rename_dialog_confirm").performClick()
        repeat(4) {
            composeRule.mainClock.advanceTimeByFrame()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals("Kotlin Coroutines Help Renamed", renamedTitle)

        // Clear all from drawer
        composeRule.onNodeWithTag("ai_drawer_clear_all_button").performClick()
        composeRule.onNodeWithTag("ai_clear_all_confirm_button").performClick()
        assertTrue(clearedAll)
    }

    @Test
    fun settingsScreen_exposesLocalOnlyAiChatPrivacyRowAndWipeDialog() {
        var clearedFromSettings = false

        composeRule.setContent {
            VeyraBrowserTheme {
                SettingsScreen(
                    preferences = BrowserPreferences(),
                    engineInfo = GeckoEngineInfo(
                        engineName = "Mozilla GeckoView",
                        version = "130.0",
                        runtimeInitialized = true,
                        trackingProtectionActive = true,
                        httpsOnlyActive = true,
                        cookiePolicyLabel = "Standard",
                        pageZoomPercent = 100
                    ),
                    unreadNotificationCount = 0,
                    onSearchEngineSelected = {},
                    onStartupBehaviorSelected = {},
                    onDefaultHomepageSaved = {},
                    onOpenLinksInNewTabChanged = {},
                    onThemeModeSelected = {},
                    onAccentPresetSelected = {},
                    onHomeWallpaperSelected = {},
                    onShowShortcutsChanged = {},
                    onShowBookmarksOnHomeChanged = {},
                    onTrackingProtectionChanged = {},
                    onHttpsOnlyChanged = {},
                    onAcceptCookiesChanged = {},
                    onBlockThirdPartyCookiesChanged = {},
                    onDesktopModeDefaultChanged = {},
                    onPageZoomChanged = {},
                    onAskBeforeDownloadChanged = {},
                    onAutoplayAllowedChanged = {},
                    onClearBrowsingData = {},
                    onClearCacheOnly = {},
                    onOpenNewPrivateTab = {},
                    onOpenSystemDownloads = {},
                    onOpenWebsitePermissions = {},
                    onOpenNotificationSettings = {},
                    onOpenNotificationCenter = {},
                    onClearAllLocalAiChats = { clearedFromSettings = true },
                    onBack = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_search_input").performTextInput("AI Chat Storage")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_ai_chat_privacy_row").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_ai_chat_privacy_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_ai_chat_privacy_clear_button").performClick()
        composeRule.onNodeWithTag("settings_ai_chat_privacy_confirm_clear_button").performClick()
        assertTrue(clearedFromSettings)
    }

    @Test
    fun imagePreprocessor_downscalesRotatesSavesPreviewAndPacksRgb() {
        val raw = Bitmap.createBitmap(1600, 800, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(12, 34, 56))
        }
        val directRgb = ImagePreprocessor.bitmapToRgbPayload(
            Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
                eraseColor(android.graphics.Color.rgb(12, 34, 56))
            }
        )
        assertEquals(12, directRgb.rgbBytes[0].toInt() and 0xFF)
        assertEquals(34, directRgb.rgbBytes[1].toInt() and 0xFF)
        assertEquals(56, directRgb.rgbBytes[2].toInt() and 0xFF)

        val attachment = ImagePreprocessor.processBitmap(
            context = context,
            decoded = raw,
            exifOrientation = ExifInterface.ORIENTATION_ROTATE_90,
            displayName = "receipt.jpg",
            maxDimensionPx = 784
        )
        try {
            // After 90-degree rotation of 1600x800, height should be 784 and width 392
            assertEquals(392, attachment.width)
            assertEquals(784, attachment.height)
            assertEquals(attachment.width * attachment.height * 3, attachment.rgbPayload.rgbBytes.size)
            val savedFile = File(attachment.localPreviewPath)
            assertTrue(savedFile.exists() && savedFile.length() > 0L)

            val reloaded = ImagePreprocessor.loadRgbPayloadFromLocalPath(attachment.localPreviewPath).getOrThrow()
            assertEquals(attachment.width, reloaded.width)
            assertEquals(attachment.height, reloaded.height)
        } finally {
            ImagePreprocessor.clearSavedImages(context)
        }
    }

    @Test
    fun markdown_handlesStreamingCodeFencesCachingAndBareHttpLinks() {
        val md = """
            ## Summary
            Visit https://example.org/docs for details or `snake_case_id` here.
            | Engine | Status |
            | --- | --- |
            | **Gemma 4** | [Docs](https://example.org) |

            ```kotlin
            val x = 1
        """.trimIndent()

        val first = AiMarkdownParser.parseCached(md)
        val second = AiMarkdownParser.parseCached(md)
        assertTrue(first === second) // Bounded LruCache hit
        val codeBlock = first.filterIsInstance<MarkdownBlock.CodeBlock>().single()
        assertFalse(codeBlock.isClosed)
        assertEquals("kotlin", codeBlock.language)

        var openedUrl: String? = null
        val annotated = buildMarkdownInlineAnnotatedString(
            text = "Check https://veyra.invalid/test. and `my_var_name`",
            colorScheme = lightColorScheme(),
            onOpenSafeUrl = { openedUrl = it },
            appendStreamingCursor = true
        )
        assertTrue(annotated.text.contains("https://veyra.invalid/test"))
        assertTrue(annotated.text.endsWith("▌"))
        val links = annotated.getLinkAnnotations(0, annotated.length)
        assertEquals(1, links.size)
        assertEquals("https://veyra.invalid/test", (links.first().item as? androidx.compose.ui.text.LinkAnnotation.Url)?.url)
        assertNull(openedUrl)
    }

    @Test
    fun composeUi_displaysLiveActivityStateAndPendingImagePreview() {
        val previewFile = File(context.cacheDir, "composer_preview_test.jpg").apply {
            val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 80, out) }
            bmp.recycle()
        }
        var removedPendingImage = false

        try {
            composeRule.setContent {
                VeyraBrowserTheme {
                    AiAssistantScreen(
                        uiState = AiAssistantUiState(
                            isGenerating = true,
                            activityState = AiActivityState.SEARCHING,
                            activityDetail = "Searching web for offline privacy...",
                            streamingResponseText = "",
                            pendingImageAttachment = PendingImageAttachment(
                                displayName = "chart.jpg",
                                localPreviewPath = previewFile.absolutePath,
                                width = 640,
                                height = 480,
                                rgbPayload = RgbImagePayload(ByteArray(32 * 32 * 3), 32, 32)
                            )
                        ),
                        runtimeState = Phase1RuntimeUiState(
                            capability = highRamReport(),
                            nativeLibraryLoaded = true,
                            nativeRuntimeInfo = "test"
                        ),
                        conversations = emptyList(),
                        activeConversation = null,
                        messages = emptyList(),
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
                        onClearPendingImageAttachment = { removedPendingImage = true }
                    )
                }
            }

            composeRule.waitForIdle()
            composeRule.onNodeWithTag("ai_pending_image_preview_bar").assertIsDisplayed()
            composeRule.onNodeWithText("chart.jpg").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_streaming_status_label").assertIsDisplayed()
            composeRule.onNodeWithText("Searching the web…", substring = true).assertIsDisplayed()
            composeRule.onNodeWithTag("ai_remove_pending_image_button").performClick()
            assertTrue(removedPendingImage)
        } finally {
            previewFile.delete()
        }
    }

    private fun waitUntil(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            Thread.sleep(15)
        }
        assertTrue("Condition timed out after ${timeoutMs}ms", condition())
    }

    private class FakeLlamaBridge : LlamaNativeBridge {
        override val isLibraryLoaded: Boolean = true
        override val loadFailureReason: String? = null

        var enableBlockingStream = false
        var nextReply = "Local reply ready"
        var streamStartedLatch = CountDownLatch(1)
        val cancelCalled = AtomicBoolean(false)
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
                callback.onTokenBytes(nextReply.toByteArray(Charsets.UTF_8))
                callback.onGenerationStats(promptTokens = 18, generatedTokens = 6, prefillMs = 110, decodeMs = 240)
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

        override fun unloadModel(handle: Long) = Unit
    }
}
