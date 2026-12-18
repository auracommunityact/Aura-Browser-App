package com.example

import android.content.ComponentCallbacks2
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.assistant.AiAssistantUiState
import com.example.ai.assistant.ChatViewModel
import com.example.ai.data.AiConversationRepository
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.TokenStreamCallback
import com.example.ai.nativebridge.VeyraLlamaNative
import com.example.ai.runtime.AIRuntimeLifecycleState
import com.example.ai.runtime.CompatibilityLevel
import com.example.ai.runtime.DeviceCapabilityReport
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.ModelLoadState
import com.example.ai.runtime.VeyraAIManager
import com.example.ai.ui.AiAssistantScreen
import com.example.database.AuraDatabase
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraPersistentAiRuntimeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var testDb: AuraDatabase
    private lateinit var tempModelFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testDb = Room.inMemoryDatabaseBuilder(context, AuraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val aiDir = File(context.filesDir, "veyra_ai").apply { mkdirs() }
        tempModelFile = File(aiDir, "gemma4-persistent-test.gguf").apply {
            writeBytes(createValidGgufHeaderBytes())
        }
    }

    @After
    fun tearDown() {
        testDb.close()
        tempModelFile.delete()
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
            this[5] = 0
            this[6] = 0
            this[7] = 0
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
        summaryMessage = "Supported persistent runtime test device"
    )

    @Test
    fun scenario1And2_firstInitLoadsOnce_andReopeningScreenReusesWithoutReloading() {
        val bridge = FakePersistentBridge()
        val aiManager = VeyraAIManager.createIsolatedForTesting(
            context = context,
            bridge = bridge,
            capabilityProvider = { highRamReport() }
        )

        try {
            // 1. Initial state is NOT_LOADED -> first load initializes once
            assertEquals(AIRuntimeLifecycleState.NOT_LOADED, aiManager.lifecycleState.value)
            assertTrue(aiManager.ensureModelLoadedOnce())
            assertEquals(AIRuntimeLifecycleState.READY, aiManager.lifecycleState.value)
            assertEquals(1, bridge.loadCallCount.get())
            assertEquals(1, aiManager.diagnostics.value.modelLoadCountPerProcess)
            assertEquals(0, bridge.unloadCount.get())

            // 2. Reopening AI screen multiple times reuses existing native context with 0 reloads
            repeat(4) {
                val state = aiManager.onAiScreenOpened()
                assertEquals(AIRuntimeLifecycleState.READY, state)
            }
            assertTrue(aiManager.ensureModelLoadedOnce())
            assertEquals(1, bridge.loadCallCount.get())
            assertEquals(1, aiManager.diagnostics.value.modelLoadCountPerProcess)
            assertEquals(5, aiManager.diagnostics.value.modelReuseCount)
            assertEquals("AI Ready", aiManager.diagnostics.value.statusLabel)
        } finally {
            aiManager.shutdownIsolatedTestRuntime()
        }
    }

    @Test(timeout = 15_000L)
    fun scenario3And5_navigatingBetweenScreensAndRecreatingViewModelOrComposePreservesReadyModel() {
        val bridge = FakePersistentBridge()
        val aiManager = VeyraAIManager.createIsolatedForTesting(
            context = context,
            bridge = bridge,
            capabilityProvider = { highRamReport() }
        )
        val facade = GemmaRuntimeManager(aiManager)
        val repo = AiConversationRepository(testDb.aiAssistantDao())

        try {
            // Simulate opening AI Chat screen -> loads once
            val vm1 = ChatViewModel(context, facade, repo)
            vm1.onAiScreenOpened()
            assertEquals(AIRuntimeLifecycleState.READY, aiManager.lifecycleState.value)
            assertEquals(1, bridge.loadCallCount.get())

            // Simulate user opening Diagnostic screen then closing it, navigating Home/Settings/Downloads
            facade.onDiagnosticScreenExited()
            assertEquals(0, bridge.unloadCount.get())
            assertEquals(AIRuntimeLifecycleState.READY, aiManager.lifecycleState.value)

            // Simulate navigating back to AI Chat with a fresh ViewModel (e.g. destination/config recreation)
            val vm2 = ChatViewModel(context, facade, repo)
            var mountScreen by mutableStateOf(true)
            composeRule.setContent {
                VeyraBrowserTheme {
                    if (mountScreen) {
                        val rt by vm2.runtimeState.collectAsStateWithLifecycle()
                        val diag by vm2.runtimeDiagnostics.collectAsStateWithLifecycle()
                        AiAssistantScreen(
                            uiState = AiAssistantUiState(),
                            runtimeState = rt,
                            runtimeDiagnostics = diag,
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
                            onDismissBanners = {}
                        )
                    }
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("ai_offline_privacy_badge").assertIsDisplayed()
            composeRule.onAllNodesWithText("AI Helper").onFirst().assertIsDisplayed()
            composeRule.onNodeWithText("AI Ready").assertDoesNotExist()
            composeRule.onNodeWithTag("ai_model_status_card").assertDoesNotExist()
            composeRule.onNodeWithTag("ai_model_load_saved_button").assertDoesNotExist()
            composeRule.onNodeWithTag("ai_web_search_switch").assertDoesNotExist()

            // Simulate unmount (navigating away to Browser Home / Settings / rotation) and remount
            mountScreen = false
            composeRule.waitForIdle()
            vm2.onAiScreenOpened()
            mountScreen = true
            composeRule.waitForIdle()

            assertEquals(1, bridge.loadCallCount.get())
            assertEquals(0, bridge.unloadCount.get())
            composeRule.onAllNodesWithText("AI Helper").onFirst().assertIsDisplayed()
        } finally {
            aiManager.shutdownIsolatedTestRuntime()
        }
    }

    @Test(timeout = 15_000L)
    fun scenario4_concurrentAndSequentialPromptsExecuteSeriallyInQueueWithZeroDuplicateLoads() = runBlocking {
        val bridge = FakePersistentBridge().apply {
            perCallDelayMs = 20L
        }
        val aiManager = VeyraAIManager.createIsolatedForTesting(
            context = context,
            bridge = bridge,
            capabilityProvider = { highRamReport() },
            inferenceDispatcher = Dispatchers.IO,
            ioDispatcher = Dispatchers.IO,
            mainDispatcher = Dispatchers.Main.immediate
        )

        try {
            assertTrue(aiManager.ensureModelLoadedOnceSuspending())
            assertEquals(1, bridge.loadCallCount.get())

            // Fire 4 concurrent prompts through AIInferenceQueue
            val results = (1..4).map { idx ->
                async {
                    aiManager.runAssistantGeneration(
                        userPrompt = "Prompt #$idx",
                        systemPrompt = "You are VEYRA AI.",
                        onStreamingText = { _, _ -> }
                    )
                }
            }.awaitAll()

            assertEquals(4, results.size)
            assertTrue(results.all { it.errorMessage == null && !it.wasCancelled })
            assertEquals(4, bridge.generateCallCount.get())
            assertEquals(1, bridge.maxConcurrentGenerateCalls.get())
            assertEquals(1, bridge.loadCallCount.get())
            assertEquals(4, aiManager.diagnostics.value.totalInferenceCount)
            assertEquals(AIRuntimeLifecycleState.READY, aiManager.lifecycleState.value)
        } finally {
            aiManager.shutdownIsolatedTestRuntime()
        }
    }

    @Test
    fun scenario6And7_uiHiddenDoesNotUnload_criticalMemoryUnloadsCleanlyAndRestoresOnDemand() {
        val bridge = FakePersistentBridge()
        val aiManager = VeyraAIManager.createIsolatedForTesting(
            context = context,
            bridge = bridge,
            capabilityProvider = { highRamReport() }
        )

        try {
            assertTrue(aiManager.ensureModelLoadedOnce())
            assertEquals(AIRuntimeLifecycleState.READY, aiManager.lifecycleState.value)

            // 6. UI hidden / background / moderate trims must NOT unload persistent model weights
            aiManager.handleTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
            aiManager.handleTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
            aiManager.handleTrimMemory(ComponentCallbacks2.TRIM_MEMORY_MODERATE)
            assertEquals(AIRuntimeLifecycleState.READY, aiManager.lifecycleState.value)
            assertEquals(0, bridge.unloadCount.get())
            assertTrue(aiManager.isModelLoaded())

            // 7. Critical OS memory pressure cleanly unloads resident model
            aiManager.handleTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
            assertEquals(AIRuntimeLifecycleState.NOT_LOADED, aiManager.lifecycleState.value)
            assertEquals(1, bridge.unloadCount.get())
            assertFalse(aiManager.isModelLoaded())
            assertTrue(aiManager.uiState.value.modelState is ModelLoadState.Unloaded)

            // Next AI session restores cleanly on demand
            assertTrue(aiManager.ensureModelLoadedOnce())
            assertEquals(AIRuntimeLifecycleState.READY, aiManager.lifecycleState.value)
            assertEquals(2, bridge.loadCallCount.get())
            assertEquals(2, aiManager.diagnostics.value.modelLoadCountPerProcess)
        } finally {
            aiManager.shutdownIsolatedTestRuntime()
        }
    }

    @Test
    fun scenario8_freshProcessSimulationReloadsOnlyWhenNeededOnNextAiSession() {
        val bridgeProcess1 = FakePersistentBridge()
        val process1 = VeyraAIManager.createIsolatedForTesting(
            context = context,
            bridge = bridgeProcess1,
            capabilityProvider = { highRamReport() }
        )
        assertTrue(process1.ensureModelLoadedOnce())
        assertEquals(1, bridgeProcess1.loadCallCount.get())
        process1.shutdownIsolatedTestRuntime()

        // New process instance starts NOT_LOADED (zero eager load on app launch), then loads once on demand
        val bridgeProcess2 = FakePersistentBridge()
        val process2 = VeyraAIManager.createIsolatedForTesting(
            context = context,
            bridge = bridgeProcess2,
            capabilityProvider = { highRamReport() }
        )
        try {
            assertEquals(AIRuntimeLifecycleState.NOT_LOADED, process2.lifecycleState.value)
            assertEquals(0, bridgeProcess2.loadCallCount.get())

            assertEquals(AIRuntimeLifecycleState.READY, run {
                assertTrue(process2.ensureModelLoadedOnce())
                process2.lifecycleState.value
            })
            assertEquals(1, bridgeProcess2.loadCallCount.get())
        } finally {
            process2.shutdownIsolatedTestRuntime()
        }
    }

    private class FakePersistentBridge : LlamaNativeBridge {
        override val isLibraryLoaded: Boolean = true
        override val loadFailureReason: String? = null

        val loadCallCount = AtomicInteger(0)
        val unloadCount = AtomicInteger(0)
        val generateCallCount = AtomicInteger(0)
        val activeGenerateCalls = AtomicInteger(0)
        val maxConcurrentGenerateCalls = AtomicInteger(0)
        val cancelled = AtomicBoolean(false)
        var perCallDelayMs: Long = 0L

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
            return 101L
        }

        override fun getLoadedModelInfo(handle: Long): String = buildString {
            appendLine("architecture=gemma4")
            appendLine("description=Gemma 4 E2B Q4_0")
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
            val nowActive = activeGenerateCalls.incrementAndGet()
            maxConcurrentGenerateCalls.updateAndGet { prev -> maxOf(prev, nowActive) }
            try {
                if (perCallDelayMs > 0L) Thread.sleep(perCallDelayMs)
                val idx = generateCallCount.incrementAndGet()
                callback.onTokenBytes("Persistent ok #$idx".toByteArray(Charsets.UTF_8))
                callback.onGenerationStats(promptTokens = 10, generatedTokens = 3, prefillMs = 20, decodeMs = 30)
                return 0
            } finally {
                activeGenerateCalls.decrementAndGet()
            }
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
        ): Int = generateText(handle, systemPrompt, userPrompt, maxTokens, temperature, callback)

        override fun cancelGeneration() {
            cancelled.set(true)
        }

        override fun unloadModel(handle: Long) {
            unloadCount.incrementAndGet()
        }
    }
}
