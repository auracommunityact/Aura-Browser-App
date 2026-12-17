package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.assistant.AiAssistantUiState
import com.example.ai.assistant.AttachmentProcessingState
import com.example.ai.assistant.ChatViewModel
import com.example.ai.browsing.DuckDuckGoSearchProvider
import com.example.ai.browsing.SafeHttpClient
import com.example.ai.browsing.SearchImageResult
import com.example.ai.browsing.SearchProvider
import com.example.ai.browsing.SearchResult
import com.example.ai.browsing.WebReader
import com.example.ai.data.AiMessageRole
import com.example.ai.data.ChatRepository
import com.example.ai.data.VeyraAiChatDatabase
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.TokenStreamCallback
import com.example.ai.nativebridge.VeyraLlamaNative
import com.example.ai.orchestrator.AiOrchestrator
import com.example.ai.runtime.AIRuntimeLifecycleState
import com.example.ai.runtime.CompatibilityLevel
import com.example.ai.runtime.DeviceCapabilityReport
import com.example.ai.runtime.ExtractedVideoFrame
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.ImagePreprocessor
import com.example.ai.runtime.PendingImageAttachment
import com.example.ai.runtime.PendingVideoAttachment
import com.example.ai.runtime.Phase1RuntimeUiState
import com.example.ai.runtime.RgbImagePayload
import com.example.ai.runtime.VeyraAIManager
import com.example.ai.runtime.VideoFrameExtractor
import com.example.ai.ui.AiAssistantScreen
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraMultimodalAndChatCleanupTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var chatDb: VeyraAiChatDatabase
    private lateinit var tempModelFile: File
    private lateinit var tempMmprojFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        chatDb = Room.inMemoryDatabaseBuilder(context, VeyraAiChatDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val aiDir = File(context.filesDir, "veyra_ai").apply { mkdirs() }
        val mmprojDir = File(aiDir, "mmproj").apply { mkdirs() }
        tempModelFile = File(aiDir, "gemma-4-E2B-it-Q4_0.gguf").apply {
            writeBytes(createValidGgufHeaderBytes())
        }
        tempMmprojFile = File(mmprojDir, com.example.ai.runtime.VeyraModelReleaseManifest.MMPROJ_FILENAME).apply {
            writeBytes(createValidGgufHeaderBytes())
        }
        Robolectric.buildContentProvider(SingleReadPickerContentProvider::class.java)
            .create("com.example.test.singlepicker")
        SingleReadPickerContentProvider.reset()
    }

    @After
    fun tearDown() {
        VideoFrameExtractor.retrieverFactoryOverride = null
        chatDb.close()
        tempModelFile.delete()
        tempMmprojFile.delete()
        ImagePreprocessor.clearSavedImages(context)
        context.getSharedPreferences("veyra_local_ai_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    private fun createValidGgufHeaderBytes(totalBytes: Int = 2048): ByteArray {
        return ByteArray(totalBytes) { 0x2A }.apply {
            this[0] = 'G'.code.toByte()
            this[1] = 'G'.code.toByte()
            this[2] = 'U'.code.toByte()
            this[3] = 'F'.code.toByte()
            this[4] = 3
        }
    }

    private fun highRamReport() = DeviceCapabilityReport(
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
        summaryMessage = "Supported multimodal test device"
    )

    private fun encodeSampleBitmap(format: Bitmap.CompressFormat, quality: Int = 90): ByteArray {
        val bmp = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(24, 120, 210))
        }
        return ByteArrayOutputStream().use { out ->
            bmp.compress(format, quality, out)
            bmp.recycle()
            out.toByteArray()
        }
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate()) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("Timed out after ${timeoutMs}ms waiting for condition")
            }
            Thread.sleep(15L)
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }

    @Test
    fun scenario6_singleUseContentProviderImageSucceedsForJpegPngAndWebp() {
        val formats = listOf(
            Triple("photo.jpg", "image/jpeg", encodeSampleBitmap(Bitmap.CompressFormat.JPEG)),
            Triple("screenshot.png", "image/png", encodeSampleBitmap(Bitmap.CompressFormat.PNG)),
            Triple("sticker.webp", "image/webp", encodeSampleBitmap(Bitmap.CompressFormat.WEBP_LOSSY))
        )

        formats.forEachIndexed { idx, (name, mime, bytes) ->
            val uri = Uri.parse("content://com.example.test.singlepicker/media/$idx/$name")
            SingleReadPickerContentProvider.registerPayload(uri, name, mime, bytes)

            val result = ImagePreprocessor.preprocessUri(context, uri)
            assertTrue("Expected $name ($mime) to succeed cleanly: ${result.exceptionOrNull()}", result.isSuccess)
            val attachment = result.getOrThrow()
            assertEquals(name, attachment.displayName)
            assertTrue(attachment.width >= 16 && attachment.height >= 16)
            assertEquals(attachment.width * attachment.height * 3, attachment.rgbPayload.rgbBytes.size)
            assertTrue(File(attachment.localPreviewPath).exists())
            assertEquals(
                "Must open transient Picker content:// URI only ONCE",
                1,
                SingleReadPickerContentProvider.openCount(uri)
            )
        }
    }

    @Test
    fun scenario8And9_corruptOrUnsupportedFileFailsClearlyAndRetryRecovers() {
        val uri = Uri.parse("content://com.example.test.singlepicker/media/corrupt.jpg")
        // Register HTML payload masquerading as image
        SingleReadPickerContentProvider.registerPayload(
            uri = uri,
            displayName = "not_an_image.html",
            mimeType = "text/html",
            bytes = "<html><body>broken</body></html>".toByteArray()
        )

        val aiManager = VeyraAIManager.createIsolatedForTesting(
            context = context,
            bridge = FakeMultimodalBridge(),
            capabilityProvider = { highRamReport() }
        )
        val facade = GemmaRuntimeManager(aiManager)
        val repo = ChatRepository(chatDb.conversationDao(), chatDb.messageDao())
        val vm = ChatViewModel(context, facade, repo)

        try {
            vm.attachImageUri(uri)
            waitUntil { vm.uiState.value.attachmentProcessing is AttachmentProcessingState.Failed }
            val failedState = vm.uiState.value.attachmentProcessing as AttachmentProcessingState.Failed
            assertTrue(failedState.canRetry)
            assertTrue(
                failedState.message.contains("Unsupported", ignoreCase = true) ||
                    failedState.message.contains("not a valid", ignoreCase = true)
            )

            // Replace URI payload with valid JPEG and invoke Retry
            SingleReadPickerContentProvider.registerPayload(
                uri = uri,
                displayName = "recovered.jpg",
                mimeType = "image/jpeg",
                bytes = encodeSampleBitmap(Bitmap.CompressFormat.JPEG)
            )
            vm.retryPendingAttachment()
            waitUntil {
                vm.uiState.value.attachmentProcessing is AttachmentProcessingState.Idle &&
                    vm.uiState.value.pendingImageAttachments.isNotEmpty()
            }

            assertTrue(vm.uiState.value.attachmentProcessing is AttachmentProcessingState.Idle)
            assertEquals(1, vm.uiState.value.pendingImageAttachments.size)
            assertEquals("recovered.jpg", vm.uiState.value.pendingImageAttachments.first().displayName)
        } finally {
            aiManager.shutdownIsolatedTestRuntime()
        }
    }

    @Test
    fun scenario7_videoFrameExtractorHandlesValidFramesAndRejectsCorruptStreams() {
        val videoUri = Uri.parse("content://com.example.test.singlepicker/media/clip.mp4")
        SingleReadPickerContentProvider.registerPayload(
            uri = videoUri,
            displayName = "demo_clip.mp4",
            mimeType = "video/mp4",
            bytes = ByteArray(1024) { 0x11 }
        )

        val validResult = VideoFrameExtractor.extractVideoFrames(
            context = context,
            uri = videoUri,
            maxFrames = 3,
            retrieverFactory = {
                object : VideoFrameExtractor.FrameRetrieverAdapter {
                    override fun setDataSource(context: Context, uri: Uri): Boolean = true
                    override fun setDataSource(file: File): Boolean = true
                    override fun hasVideoTrack(): Boolean = true
                    override fun extractDurationMs(): Long = 18_000L
                    override fun extractMimeType(): String = "video/mp4"
                    override fun frameAtTimeUs(timeUs: Long): Bitmap {
                        return Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888).apply {
                            eraseColor(Color.rgb(90, 140, 200))
                        }
                    }
                    override fun release() = Unit
                }
            }
        )

        assertTrue(validResult.isSuccess)
        val video = validResult.getOrThrow()
        assertEquals("demo_clip.mp4", video.displayName)
        assertEquals("00:18", video.durationLabel)
        assertEquals(3, video.frames.size)
        assertTrue(File(video.localThumbnailPath).exists())

        val corruptUri = Uri.parse("content://com.example.test.singlepicker/media/corrupt.mp4")
        SingleReadPickerContentProvider.registerPayload(
            uri = corruptUri,
            displayName = "corrupt.mp4",
            mimeType = "video/mp4",
            bytes = ByteArray(128) { 0x00 }
        )
        val corruptResult = VideoFrameExtractor.extractVideoFrames(
            context = context,
            uri = corruptUri,
            retrieverFactory = {
                object : VideoFrameExtractor.FrameRetrieverAdapter {
                    override fun setDataSource(context: Context, uri: Uri): Boolean = true
                    override fun setDataSource(file: File): Boolean = true
                    override fun hasVideoTrack(): Boolean = false
                    override fun extractDurationMs(): Long = 0L
                    override fun extractMimeType(): String? = null
                    override fun frameAtTimeUs(timeUs: Long): Bitmap? = null
                    override fun release() = Unit
                }
            }
        )
        assertTrue(corruptResult.isFailure)
        assertTrue(corruptResult.exceptionOrNull()?.message?.contains("video track", ignoreCase = true) == true)
    }

    @Test(timeout = 15_000L)
    fun scenario4And5_permanentHybridSearchUsesWebOnlineAndCleanLocalKnowledgeOffline() {
        val bridge = FakeMultimodalBridge()
        val aiManager = VeyraAIManager.createIsolatedForTesting(
            context = context,
            bridge = bridge,
            capabilityProvider = { highRamReport() }
        )
        val facade = GemmaRuntimeManager(aiManager)
        aiManager.ensureModelLoadedOnce()

        var onlineSearchCalls = 0
        val fakeSearch = object : SearchProvider {
            override suspend fun search(query: String, maxResults: Int): List<SearchResult> {
                onlineSearchCalls++
                return listOf(
                    SearchResult(
                        title = "Veyra Browser Info",
                        url = "https://example.org/veyra",
                        snippet = "Official Veyra Browser summary from web",
                        sourceDomain = "example.org"
                    )
                )
            }

            override suspend fun searchImages(query: String, maxResults: Int): List<SearchImageResult> = emptyList()
        }

        val httpClient = SafeHttpClient.buildClient(allowLocalhostForTesting = true)

        try {
            // 1. Offline mode + pure local knowledge query ("What is 2+2"): NO "OFFLINE:" noise
            val offlineOrchestrator = AiOrchestrator(
                context = context,
                runtimeManager = facade,
                searchProvider = fakeSearch,
                webReader = WebReader(httpClient),
                allowLocalhostForTesting = true,
                isOnlineProvider = { false }
            )
            val offlineMath = runBlocking {
                offlineOrchestrator.executeOrchestratedQuery(
                    userPrompt = "What is 2+2?",
                    enableWebSearch = true,
                    systemPrompt = "You are VEYRA AI.",
                    maxTokens = 128,
                    temperature = 0.2f,
                    imagePayload = null,
                    onActivityStateChanged = { _, _ -> },
                    onStreamingText = { _, _ -> }
                )
            }
            assertEquals(0, onlineSearchCalls)
            assertFalse(offlineMath.effectivePromptSentToModel.contains("OFFLINE:"))
            assertTrue(offlineMath.citations.isEmpty())

            // 2. Online mode: automatically invokes Hybrid Search with zero toggle
            val onlineOrchestrator = AiOrchestrator(
                context = context,
                runtimeManager = facade,
                searchProvider = fakeSearch,
                webReader = WebReader(httpClient),
                allowLocalhostForTesting = true,
                isOnlineProvider = { true }
            )
            val onlineAnswer = runBlocking {
                onlineOrchestrator.executeOrchestratedQuery(
                    userPrompt = "Tell me about Veyra Browser features",
                    enableWebSearch = true,
                    systemPrompt = "You are VEYRA AI.",
                    maxTokens = 128,
                    temperature = 0.2f,
                    imagePayload = null,
                    onActivityStateChanged = { _, _ -> },
                    onStreamingText = { _, _ -> }
                )
            }
            assertEquals(1, onlineSearchCalls)
            assertTrue(onlineAnswer.citations.isNotEmpty())
            assertEquals("S1", onlineAnswer.citations.first().id)
        } finally {
            aiManager.shutdownIsolatedTestRuntime()
        }
    }

    @Test(timeout = 15_000L)
    fun scenario6And7_multiImageAndVideoTurnsInvokeRealMmprojVisionForEveryFrame() {
        val bridge = FakeMultimodalBridge()
        val aiManager = VeyraAIManager.createIsolatedForTesting(
            context = context,
            bridge = bridge,
            capabilityProvider = { highRamReport() }
        )
        val facade = GemmaRuntimeManager(aiManager)
        val repo = ChatRepository(chatDb.conversationDao(), chatDb.messageDao())
        val vm = ChatViewModel(context, facade, repo)

        try {
            aiManager.markInstalledModelAvailable(tempModelFile, tempMmprojFile, "test-sha")
            vm.onAiScreenOpened()
            assertEquals(AIRuntimeLifecycleState.READY, aiManager.lifecycleState.value)
            assertNotNull(aiManager.uiState.value.visionProjectorPath)

            // Attach 2 images via SingleReadPickerContentProvider
            val uri1 = Uri.parse("content://com.example.test.singlepicker/media/m1.png")
            val uri2 = Uri.parse("content://com.example.test.singlepicker/media/m2.jpg")
            SingleReadPickerContentProvider.registerPayload(uri1, "img1.png", "image/png", encodeSampleBitmap(Bitmap.CompressFormat.PNG))
            SingleReadPickerContentProvider.registerPayload(uri2, "img2.jpg", "image/jpeg", encodeSampleBitmap(Bitmap.CompressFormat.JPEG))

            vm.attachImageUris(listOf(uri1, uri2))
            waitUntil {
                vm.uiState.value.attachmentProcessing is AttachmentProcessingState.Idle &&
                    vm.uiState.value.pendingImageAttachments.size == 2
            }
            assertEquals(2, vm.uiState.value.pendingImageAttachments.size)

            vm.sendUserMessage("Compare these two images")
            waitUntil {
                !vm.uiState.value.isGenerating &&
                    bridge.imageGenerateCallCount.get() >= 2 &&
                    vm.activeConversationId.value != null &&
                    runBlocking { repo.getAllMessages(vm.activeConversationId.value!!) }
                        .any { AiMessageRole.fromDb(it.role) == AiMessageRole.ASSISTANT && it.content.isNotBlank() }
            }
            assertEquals("Each of the 2 images must execute generateWithImage + mmproj", 2, bridge.imageGenerateCallCount.get())

            // Now test end-to-end video frame extraction + multimodal inference turn
            bridge.imageGenerateCallCount.set(0)
            val videoUri = Uri.parse("content://com.example.test.singlepicker/media/clip2.mp4")
            SingleReadPickerContentProvider.registerPayload(videoUri, "clip2.mp4", "video/mp4", ByteArray(256))
            VideoFrameExtractor.retrieverFactoryOverride = {
                object : VideoFrameExtractor.FrameRetrieverAdapter {
                    override fun setDataSource(context: Context, uri: Uri): Boolean = true
                    override fun setDataSource(file: File): Boolean = true
                    override fun hasVideoTrack(): Boolean = true
                    override fun extractDurationMs(): Long = 12_000L
                    override fun extractMimeType(): String = "video/mp4"
                    override fun frameAtTimeUs(timeUs: Long): Bitmap {
                        return Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888).apply {
                            eraseColor(Color.rgb(50, 90, 140))
                        }
                    }
                    override fun release() = Unit
                }
            }

            vm.attachVideoUri(videoUri)
            waitUntil {
                vm.uiState.value.attachmentProcessing is AttachmentProcessingState.Idle &&
                    vm.uiState.value.pendingVideoAttachment != null
            }
            val attachedVideo = vm.uiState.value.pendingVideoAttachment!!
            assertEquals(3, attachedVideo.frames.size)
            assertEquals("00:12", attachedVideo.durationLabel)

            vm.sendUserMessage("What happens in this video?")
            waitUntil {
                !vm.uiState.value.isGenerating &&
                    bridge.imageGenerateCallCount.get() >= 3 &&
                    runBlocking { repo.getAllMessages(vm.activeConversationId.value!!) }
                        .count { AiMessageRole.fromDb(it.role) == AiMessageRole.ASSISTANT && it.content.isNotBlank() } >= 2
            }
            val updatedMsgs = runBlocking { repo.getAllMessages(vm.activeConversationId.value!!) }
            assertEquals("Each of the 3 extracted video frames must invoke generateWithImage + mmproj", 3, bridge.imageGenerateCallCount.get())
            assertTrue(updatedMsgs.any { it.attachmentLabel?.contains("clip2.mp4") == true })
        } finally {
            VideoFrameExtractor.retrieverFactoryOverride = null
            aiManager.shutdownIsolatedTestRuntime()
        }
    }

    @Test
    fun scenario1_cleanChatScreenRemovesTechnicalCardAndToggleAndRendersMultimodalComposer() {
        val preview1 = File(context.cacheDir, "clean_thumb1.jpg").apply {
            writeBytes(encodeSampleBitmap(Bitmap.CompressFormat.JPEG))
        }
        val preview2 = File(context.cacheDir, "clean_thumb2.jpg").apply {
            writeBytes(encodeSampleBitmap(Bitmap.CompressFormat.JPEG))
        }
        val rgb = RgbImagePayload(ByteArray(32 * 32 * 3), 32, 32)

        var removedIdx = -1
        var retried = false

        try {
            composeRule.setContent {
                VeyraBrowserTheme {
                    AiAssistantScreen(
                        uiState = AiAssistantUiState(
                            pendingImageAttachments = listOf(
                                PendingImageAttachment("one.jpg", preview1.absolutePath, 64, 48, rgb),
                                PendingImageAttachment("two.jpg", preview2.absolutePath, 64, 48, rgb)
                            ),
                            attachmentProcessing = AttachmentProcessingState.Failed(
                                message = "Corrupt image header",
                                canRetry = true
                            )
                        ),
                        runtimeState = Phase1RuntimeUiState(
                            capability = highRamReport(),
                            nativeLibraryLoaded = true,
                            nativeRuntimeInfo = "test",
                            selectedModelPath = tempModelFile.absolutePath,
                            selectedModelName = tempModelFile.name,
                            visionProjectorPath = tempMmprojFile.absolutePath,
                            memoryPressureNotice = "Unloaded local AI model cleanly to free memory"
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
                        onRemovePendingImageAt = { removedIdx = it },
                        onRetryPendingAttachment = { retried = true }
                    )
                }
            }

            composeRule.waitForIdle()

            // Technical cards & toggle MUST NOT exist on main chat screen
            composeRule.onNodeWithTag("ai_model_status_card").assertDoesNotExist()
            composeRule.onNodeWithTag("ai_model_load_saved_button").assertDoesNotExist()
            composeRule.onNodeWithTag("ai_web_search_switch").assertDoesNotExist()
            composeRule.onNodeWithText("Tap Load or send a prompt to initialize Gemma 4 locally", substring = true)
                .assertDoesNotExist()
            composeRule.onNodeWithText("Unloaded local AI model cleanly to free memory", substring = true)
                .assertDoesNotExist()

            // Multi-image thumbnails + Retry banner work cleanly
            composeRule.onNodeWithTag("ai_pending_image_preview_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_pending_image_thumb_0").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_pending_image_thumb_1").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_remove_pending_image_1").performClick()
            assertEquals(1, removedIdx)

            composeRule.onNodeWithTag("ai_attachment_error_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_retry_attachment_button").performClick()
            assertTrue(retried)

            // Attachment sheet exposes multi-photo and video options
            composeRule.onNodeWithTag("ai_attachment_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("ai_attach_photo_option").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("ai_attach_video_option").performScrollTo().assertIsDisplayed()
        } finally {
            preview1.delete()
            preview2.delete()
        }
    }

    @Test
    fun scenario1b_videoPreviewCardAndProcessingProgressRenderInComposer() {
        val thumb = File(context.cacheDir, "video_thumb_test.jpg").apply {
            writeBytes(encodeSampleBitmap(Bitmap.CompressFormat.JPEG))
        }
        val rgb = RgbImagePayload(ByteArray(32 * 32 * 3), 32, 32)
        val pendingVideo = PendingVideoAttachment(
            displayName = "sample_clip.mp4",
            durationMs = 14_000L,
            durationLabel = "00:14",
            localThumbnailPath = thumb.absolutePath,
            width = 32,
            height = 32,
            frames = listOf(
                ExtractedVideoFrame(0, 0L, "00:00", rgb),
                ExtractedVideoFrame(1, 7_000L, "00:07", rgb),
                ExtractedVideoFrame(2, 13_500L, "00:13", rgb)
            ),
            totalSizeBytes = 1024L * 512L
        )
        var clearedVideo = false

        try {
            composeRule.setContent {
                VeyraBrowserTheme {
                    AiAssistantScreen(
                        uiState = AiAssistantUiState(
                            pendingVideoAttachment = pendingVideo,
                            attachmentProcessing = AttachmentProcessingState.Processing(
                                label = "Extracting frame 2/3…",
                                progress = 0.66f
                            )
                        ),
                        runtimeState = Phase1RuntimeUiState(
                            capability = highRamReport(),
                            nativeLibraryLoaded = true,
                            nativeRuntimeInfo = "test",
                            selectedModelPath = tempModelFile.absolutePath,
                            selectedModelName = tempModelFile.name,
                            visionProjectorPath = tempMmprojFile.absolutePath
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
                        onClearPendingVideoAttachment = { clearedVideo = true }
                    )
                }
            }

            composeRule.waitForIdle()
            composeRule.onNodeWithTag("ai_attachment_progress_bar").assertIsDisplayed()
            composeRule.onNodeWithText("Extracting frame 2/3…").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_pending_video_preview_bar").assertIsDisplayed()
            composeRule.onNodeWithText("sample_clip.mp4").assertIsDisplayed()
            composeRule.onNodeWithText("00:14").assertIsDisplayed()
            composeRule.onNodeWithText("00:14 • 3 frames • Gemma 4 Vision").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_remove_pending_video_button").performClick()
            assertTrue(clearedVideo)
        } finally {
            thumb.delete()
        }
    }

    private class FakeMultimodalBridge : LlamaNativeBridge {
        override val isLibraryLoaded: Boolean = true
        override val loadFailureReason: String? = null
        val imageGenerateCallCount = AtomicInteger(0)

        override fun initBackend(): Boolean = true
        override fun getRuntimeInfo(): String = "commit=${VeyraLlamaNative.PINNED_LLAMA_CPP_COMMIT}"
        override fun getLastError(): String = ""
        override fun loadModel(modelPath: String, nCtx: Int, nBatch: Int, nThreads: Int, useMmap: Boolean): Long = 123L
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
            callback.onTokenBytes("Synthesized final response.".toByteArray(Charsets.UTF_8))
            callback.onGenerationStats(20, 4, 15, 25)
            return 0
        }

        override fun generateWithImage(
            handle: Long,
            mmprojPath: String,
            rgbBytes: ByteArray,
            imageWidth: Int,
            imageHeight: Int,
            systemPrompt: String,
            userPrompt: String,
            maxTokens: Int,
            temperature: Float,
            keepMmprojLoaded: Boolean,
            callback: TokenStreamCallback
        ): Int {
            val n = imageGenerateCallCount.incrementAndGet()
            callback.onTokenBytes("Observed multimodal content #$n.".toByteArray(Charsets.UTF_8))
            callback.onGenerationStats(30, 5, 25, 35)
            return 0
        }
    }

    /**
     * Simulates strict Android 11-15 Photo Picker content:// behavior:
     * a URI stream may only be opened ONCE; subsequent openInputStream calls fail!
     */
    class SingleReadPickerContentProvider : ContentProvider() {
        private data class Entry(val name: String, val mime: String, val bytes: ByteArray)

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            val entry = entries[uri]
            val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            val cursor = MatrixCursor(cols)
            if (entry != null) {
                val row = Array<Any?>(cols.size) { index ->
                    when (cols[index]) {
                        OpenableColumns.DISPLAY_NAME -> entry.name
                        OpenableColumns.SIZE -> entry.bytes.size.toLong()
                        else -> null
                    }
                }
                cursor.addRow(row)
            }
            return cursor
        }

        override fun getType(uri: Uri): String? = entries[uri]?.mime

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val count = openCounts.getOrPut(uri) { AtomicInteger(0) }.incrementAndGet()
            if (count > 1) {
                throw FileNotFoundException("Transient Picker URI grant expired after first read!")
            }
            val entry = entries[uri] ?: throw FileNotFoundException("Unknown URI: $uri")
            val pipe = ParcelFileDescriptor.createPipe()
            val writeStream = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
            writeStream.use { it.write(entry.bytes) }
            return pipe[0]
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

        companion object {
            private val entries = mutableMapOf<Uri, Entry>()
            private val openCounts = mutableMapOf<Uri, AtomicInteger>()

            fun registerPayload(uri: Uri, displayName: String, mimeType: String, bytes: ByteArray) {
                entries[uri] = Entry(displayName, mimeType, bytes)
                openCounts[uri] = AtomicInteger(0)
            }

            fun openCount(uri: Uri): Int = openCounts[uri]?.get() ?: 0

            fun reset() {
                entries.clear()
                openCounts.clear()
            }
        }
    }
}
