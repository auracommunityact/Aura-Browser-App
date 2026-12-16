package com.example

import android.content.ComponentCallbacks2
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.TokenStreamCallback
import com.example.ai.nativebridge.VeyraLlamaNative
import com.example.ai.runtime.CompatibilityLevel
import com.example.ai.runtime.DeviceCapabilityChecker
import com.example.ai.runtime.DeviceCapabilityReport
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.GenerationState
import com.example.ai.runtime.IncrementalUtf8Decoder
import com.example.ai.runtime.MemorySnapshot
import com.example.ai.runtime.ModelLoadState
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraPhase1LocalAiRuntimeTest {

    @Test
    fun pinnedCommitSha_isExact40CharHex() {
        assertTrue(Regex("^[0-9a-f]{40}$").matches(VeyraLlamaNative.PINNED_LLAMA_CPP_COMMIT))
        assertEquals("04eb4c446d22b63449d5dc41c038987d4d8cc3a6", VeyraLlamaNative.PINNED_LLAMA_CPP_COMMIT)
    }

    @Test
    fun deviceCapabilityChecker_parsesProcMemInfoAndExcludesSwap() {
        val sampleProcMem = """
            MemTotal:        7654320 kB
            MemFree:          412000 kB
            MemAvailable:    2457600 kB
            Buffers:          120000 kB
            SwapTotal:       8388608 kB
            SwapFree:        8388608 kB
        """.trimIndent()

        val parsed = DeviceCapabilityChecker.parseProcMemInfo(sampleProcMem)
        assertNotNull(parsed)
        assertEquals(7654320L * 1024L, parsed!!.first)
        assertEquals(2457600L * 1024L, parsed.second)
    }

    @Test
    fun deviceCapabilityChecker_classifiesRamAndAbiAccurately() {
        val gib = 1024L * 1024L * 1024L

        val nonArm64 = DeviceCapabilityChecker.evaluate(
            supportedAbis = listOf("armeabi-v7a"),
            memorySnapshot = MemorySnapshot(12L * gib, 6L * gib, false, "test"),
            freeAppStorageBytes = 20L * gib,
            recommendedThreads = 4
        )
        assertEquals(CompatibilityLevel.INCOMPATIBLE_ABI, nonArm64.level)
        assertFalse(nonArm64.canAttemptLoad)

        val lowRam4Gb = DeviceCapabilityChecker.evaluate(
            supportedAbis = listOf("arm64-v8a"),
            memorySnapshot = MemorySnapshot(4L * gib, 1500L * 1024L * 1024L, false, "test"),
            freeAppStorageBytes = 20L * gib,
            recommendedThreads = 4
        )
        assertEquals(CompatibilityLevel.INCOMPATIBLE_LOW_RAM, lowRam4Gb.level)
        assertFalse(lowRam4Gb.canAttemptLoad)

        val tightRam8Gb = DeviceCapabilityChecker.evaluate(
            supportedAbis = listOf("arm64-v8a"),
            memorySnapshot = MemorySnapshot((7.5 * gib).toLong(), (2.1 * gib).toLong(), false, "test"),
            freeAppStorageBytes = 20L * gib,
            recommendedThreads = 4
        )
        assertEquals(CompatibilityLevel.CAUTION_MEMORY_TIGHT, tightRam8Gb.level)
        assertTrue(tightRam8Gb.canAttemptLoad)
        assertEquals(2048, tightRam8Gb.defaultContextTokens)

        val highRam12Gb = DeviceCapabilityChecker.evaluate(
            supportedAbis = listOf("arm64-v8a"),
            memorySnapshot = MemorySnapshot(12L * gib, 5L * gib, false, "test"),
            freeAppStorageBytes = 20L * gib,
            recommendedThreads = 6
        )
        assertEquals(CompatibilityLevel.SUPPORTED, highRam12Gb.level)
        assertTrue(highRam12Gb.canAttemptLoad)
        assertEquals(4, highRam12Gb.recommendedThreads)
    }

    @Test
    fun incrementalUtf8Decoder_handlesSplitMultiByteSequencesCleanly() {
        val decoder = IncrementalUtf8Decoder()
        val original = "VEYRA 🚀 हिन्दी café"
        val utf8 = original.toByteArray(Charsets.UTF_8)

        val out = StringBuilder()
        // Feed 1 byte at a time across multi-byte boundaries
        for (b in utf8) {
            out.append(decoder.append(byteArrayOf(b)))
        }
        out.append(decoder.flush())

        assertEquals(original, out.toString())
    }

    @Test
    fun runtimeManager_loadsStreamsCancelsAndCleansUpUnderMemoryPressure() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = File.createTempFile("gemma4-e2b-test", ".gguf", context.cacheDir).apply {
            writeBytes(ByteArray(2048) { 0x47 })
        }

        val fakeBridge = FakeLlamaBridge()
        val manager = GemmaRuntimeManager(
            context = context,
            bridge = fakeBridge,
            capabilityProvider = {
                DeviceCapabilityReport(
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
            },
            inferenceDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined
        )

        try {
            // 1. Load model
            manager.loadLocalFile(tempFile.absolutePath)
            val ready = manager.uiState.value.modelState as? ModelLoadState.Ready
            assertNotNull(ready)
            assertEquals("gemma4", ready!!.model.architecture)
            assertEquals(2048, ready.model.contextTokens)
            assertEquals(4, ready.model.threadCount)

            // 2. Streaming generation + stats
            manager.generateText("Hello Gemma")
            val completed = manager.uiState.value.generationState as? GenerationState.Completed
            assertNotNull(completed)
            assertEquals("Offline ok", completed!!.outputText)
            assertEquals(12, completed.stats.promptTokens)
            assertEquals(2, completed.stats.generatedTokens)

            // 3. Cooperative cancellation
            fakeBridge.enableBlockingStream = true
            val worker = Thread {
                manager.generateText("Cancel me")
            }
            worker.start()
            assertTrue(fakeBridge.streamStartedLatch.await(2, TimeUnit.SECONDS))
            manager.cancelGeneration()
            worker.join(2000)

            assertTrue(fakeBridge.cancelCalled.get())
            val cancelled = manager.uiState.value.generationState as? GenerationState.Cancelled
            assertNotNull(cancelled)

            // 4. Trim memory auto-unloads active model
            manager.handleTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
            assertTrue(manager.uiState.value.modelState is ModelLoadState.Unloaded)
            assertTrue(fakeBridge.unloadCount.get() >= 1)
            assertNotNull(manager.uiState.value.memoryPressureNotice)
        } finally {
            manager.release()
            tempFile.delete()
        }
    }

    @Test
    fun runtimeManager_reportsNativeLoadFailureCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = File.createTempFile("bad-gemma", ".gguf", context.cacheDir).apply {
            writeBytes(ByteArray(2048) { 0x11 })
        }

        val fakeBridge = FakeLlamaBridge().apply {
            failLoadWithError = "Failed allocating llama_context (n_ctx=2048)"
        }
        val manager = GemmaRuntimeManager(
            context = context,
            bridge = fakeBridge,
            capabilityProvider = {
                DeviceCapabilityReport(
                    supportedAbis = listOf("arm64-v8a"),
                    isArm64 = true,
                    physicalRamBytes = 8L * 1024 * 1024 * 1024,
                    availableRamBytes = 2500L * 1024 * 1024,
                    isLowMemorySystemState = false,
                    ramSourceLabel = "test",
                    freeAppStorageBytes = 10L * 1024 * 1024 * 1024,
                    recommendedThreads = 4,
                    defaultContextTokens = 2048,
                    level = CompatibilityLevel.CAUTION_MEMORY_TIGHT,
                    summaryMessage = "Caution test device"
                )
            },
            inferenceDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined
        )

        try {
            manager.loadLocalFile(tempFile.absolutePath)
            val err = manager.uiState.value.modelState as? ModelLoadState.Error
            assertNotNull(err)
            assertTrue(err!!.message.contains("llama_context"))
        } finally {
            manager.release()
            tempFile.delete()
        }
    }

    private class FakeLlamaBridge : LlamaNativeBridge {
        override val isLibraryLoaded: Boolean = true
        override val loadFailureReason: String? = null

        var failLoadWithError: String? = null
        var lastErr = ""
        var enableBlockingStream = false
        var streamStartedLatch = CountDownLatch(1)
        val cancelCalled = AtomicBoolean(false)
        val unloadCount = AtomicInteger(0)

        override fun initBackend(): Boolean = true
        override fun getRuntimeInfo(): String = "commit=${VeyraLlamaNative.PINNED_LLAMA_CPP_COMMIT}\nsystem=NEON"
        override fun getLastError(): String = lastErr

        override fun loadModel(
            modelPath: String,
            nCtx: Int,
            nBatch: Int,
            nThreads: Int,
            useMmap: Boolean
        ): Long {
            val err = failLoadWithError
            if (err != null) {
                lastErr = err
                return 0L
            }
            return 42L
        }

        override fun getLoadedModelInfo(handle: Long): String = buildString {
            appendLine("architecture=gemma4")
            appendLine("description=gemma4 2B Q4_0")
            appendLine("params=2234567890")
            appendLine("size_bytes=1600000000")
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
                callback.onTokenBytes("Offline".toByteArray(Charsets.UTF_8))
                callback.onTokenBytes(" ok".toByteArray(Charsets.UTF_8))
                callback.onGenerationStats(promptTokens = 12, generatedTokens = 2, prefillMs = 150, decodeMs = 200)
                return 0
            }

            cancelCalled.set(false)
            callback.onTokenBytes("Partial".toByteArray(Charsets.UTF_8))
            streamStartedLatch.countDown()
            val deadline = System.currentTimeMillis() + 2000L
            while (!cancelCalled.get() && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }
            callback.onGenerationStats(promptTokens = 10, generatedTokens = 1, prefillMs = 80, decodeMs = 50)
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
