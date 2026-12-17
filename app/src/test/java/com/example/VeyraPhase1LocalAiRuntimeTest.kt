package com.example

import android.content.ComponentCallbacks2
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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
import com.example.ai.runtime.ModelErrorKind
import com.example.ai.runtime.ModelLoadState
import com.example.ai.runtime.RgbImagePayload
import com.example.ai.runtime.VeyraModelReleaseManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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

    private fun createValidHeaderBytes(totalBytes: Int = 2048, fill: Byte = 0x22): ByteArray {
        return ByteArray(totalBytes) { fill }.apply {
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
    fun pinnedCommitSha_isExact40CharHex() {
        assertTrue(Regex("^[0-9a-f]{40}$").matches(VeyraLlamaNative.PINNED_LLAMA_CPP_COMMIT))
        assertEquals("04eb4c446d22b63449d5dc41c038987d4d8cc3a6", VeyraLlamaNative.PINNED_LLAMA_CPP_COMMIT)
    }

    @Test
    fun releaseManifest_preservesExactAssetNamesAndSha256() {
        assertEquals("gemma-4-E2B_q4_0-it.gguf", VeyraModelReleaseManifest.BASE_MODEL_FILENAME)
        assertEquals("gemma-4-E2B_q4_0-it.part-00", VeyraModelReleaseManifest.PART_00_FILENAME)
        assertEquals("gemma-4-E2B_q4_0-it.part-01", VeyraModelReleaseManifest.PART_01_FILENAME)
        assertEquals("gemma-4-E2B-it-mmproj.gguf", VeyraModelReleaseManifest.MMPROJ_FILENAME)
        assertEquals(
            VeyraModelReleaseManifest.BASE_MODEL_SIZE_BYTES,
            VeyraModelReleaseManifest.PART_00_SIZE_BYTES + VeyraModelReleaseManifest.PART_01_SIZE_BYTES
        )
        assertEquals(64, VeyraModelReleaseManifest.BASE_MODEL_SHA256.length)
        assertEquals(64, VeyraModelReleaseManifest.PART_00_SHA256.length)
        assertEquals(64, VeyraModelReleaseManifest.PART_01_SHA256.length)
        assertEquals(64, VeyraModelReleaseManifest.MMPROJ_SHA256.length)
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

        val zeroAvailRam = DeviceCapabilityChecker.evaluate(
            supportedAbis = listOf("arm64-v8a"),
            memorySnapshot = MemorySnapshot(8L * gib, 0L, false, "/proc/meminfo"),
            freeAppStorageBytes = 20L * gib,
            recommendedThreads = 4
        )
        assertEquals(CompatibilityLevel.INCOMPATIBLE_LOW_RAM, zeroAvailRam.level)
        assertFalse(zeroAvailRam.canAttemptLoad)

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
        for (b in utf8) {
            out.append(decoder.append(byteArrayOf(b)))
        }
        out.append(decoder.flush())

        assertEquals(original, out.toString())
    }

    @Test
    fun runtimeManager_rejectsSingleSplitChunkMmprojAndCorruptReleaseDigest() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeBridge = FakeLlamaBridge()
        val manager = GemmaRuntimeManager(
            context = context,
            bridge = fakeBridge,
            capabilityProvider = { highRamReport() },
            inferenceDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined
        )

        val chunkFile = File(context.cacheDir, VeyraModelReleaseManifest.PART_00_FILENAME).apply {
            writeBytes(createValidHeaderBytes())
        }
        val mmprojFile = File(context.cacheDir, VeyraModelReleaseManifest.MMPROJ_FILENAME).apply {
            writeBytes(createValidHeaderBytes())
        }
        val badMagicFile = File(context.cacheDir, "invalid.gguf").apply {
            writeBytes(ByteArray(2048) { 0x11 })
        }
        val badReleaseDigestFile = File(context.cacheDir, VeyraModelReleaseManifest.BASE_MODEL_FILENAME).apply {
            writeBytes(createValidHeaderBytes())
        }

        try {
            // 1. Single split chunk must never load silently
            manager.loadLocalFile(chunkFile.absolutePath)
            val chunkErr = manager.uiState.value.modelState as? ModelLoadState.Error
            assertNotNull(chunkErr)
            assertEquals(ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL, chunkErr!!.kind)
            assertEquals(0, fakeBridge.loadCallCount.get())

            // 2. Vision projector mmproj must be rejected as non-LLM weights
            manager.loadLocalFile(mmprojFile.absolutePath)
            val mmprojErr = manager.uiState.value.modelState as? ModelLoadState.Error
            assertNotNull(mmprojErr)
            assertEquals(ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL, mmprojErr!!.kind)
            assertEquals(0, fakeBridge.loadCallCount.get())

            // 3. Non-GGUF magic must be rejected before native load
            manager.loadLocalFile(badMagicFile.absolutePath)
            val magicErr = manager.uiState.value.modelState as? ModelLoadState.Error
            assertNotNull(magicErr)
            assertEquals(ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL, magicErr!!.kind)
            assertEquals(0, fakeBridge.loadCallCount.get())

            // 4. Exact release filename with wrong SHA-256 must fail verification
            manager.loadLocalFile(badReleaseDigestFile.absolutePath)
            val shaErr = manager.uiState.value.modelState as? ModelLoadState.Error
            assertNotNull(shaErr)
            assertEquals(ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL, shaErr!!.kind)
            assertTrue(shaErr.message.contains("SHA-256 mismatch"))
            assertEquals(0, fakeBridge.loadCallCount.get())
        } finally {
            manager.release()
            chunkFile.delete()
            mmprojFile.delete()
            badMagicFile.delete()
            badReleaseDigestFile.delete()
        }
    }

    @Test
    fun runtimeManager_reconstructsSplitPartsAndPreservesFilenameAndSha256() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeBridge = FakeLlamaBridge()
        val manager = GemmaRuntimeManager(
            context = context,
            bridge = fakeBridge,
            capabilityProvider = { highRamReport() },
            inferenceDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined
        )

        val part0File = File(context.cacheDir, "custom-gemma-test.part-00").apply {
            writeBytes(createValidHeaderBytes(1024, 0x31))
        }
        val part1File = File(context.cacheDir, "custom-gemma-test.part-01").apply {
            writeBytes(ByteArray(1024) { 0x32 })
        }

        try {
            // Select in reverse order (part-01 first, part-00 second) to verify deterministic sorting
            manager.stageAndLoadFromUris(listOf(Uri.fromFile(part1File), Uri.fromFile(part0File)))

            val ready = manager.uiState.value.modelState as? ModelLoadState.Ready
            assertNotNull(ready)
            assertEquals("custom-gemma-test.gguf", ready!!.model.fileName)
            assertEquals(2048L, ready.model.modelSizeBytes)
            assertEquals(64, ready.model.sha256.length)
            assertTrue(ready.model.verificationNote.contains("Reconstructed 2 parts"))
            assertEquals(1, fakeBridge.loadCallCount.get())
        } finally {
            manager.clearStagedFiles()
            manager.release()
            part0File.delete()
            part1File.delete()
        }
    }

    @Test
    fun runtimeManager_loadsStreamsCancelsAndCleansUpUnderMemoryPressure() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = File.createTempFile("gemma4-e2b-test", ".gguf", context.cacheDir).apply {
            writeBytes(createValidHeaderBytes())
        }

        val fakeBridge = FakeLlamaBridge()
        val manager = GemmaRuntimeManager(
            context = context,
            bridge = fakeBridge,
            capabilityProvider = { highRamReport() },
            inferenceDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined
        )

        try {
            manager.loadLocalFile(tempFile.absolutePath)
            val ready = manager.uiState.value.modelState as? ModelLoadState.Ready
            assertNotNull(ready)
            assertEquals("gemma4", ready!!.model.architecture)
            assertEquals(2048, ready.model.contextTokens)
            assertEquals(4, ready.model.threadCount)
            assertEquals(64, ready.model.sha256.length)

            manager.generateText("Hello Gemma")
            val completed = manager.uiState.value.generationState as? GenerationState.Completed
            assertNotNull(completed)
            assertEquals("Offline ok", completed!!.outputText)
            assertEquals(12, completed.stats.promptTokens)
            assertEquals(2, completed.stats.generatedTokens)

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
    fun runtimeManager_distinguishesInsufficientMemoryFromModelLoadFailure() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = File.createTempFile("bad-gemma", ".gguf", context.cacheDir).apply {
            writeBytes(createValidHeaderBytes())
        }

        val fakeBridge = FakeLlamaBridge()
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
            // 1. OOM failure from native context allocation
            fakeBridge.failLoadWithError = "[OOM] llama_init_from_model failed (insufficient RAM for KV cache)"
            manager.loadLocalFile(tempFile.absolutePath)
            val oomErr = manager.uiState.value.modelState as? ModelLoadState.Error
            assertNotNull(oomErr)
            assertEquals(ModelErrorKind.INSUFFICIENT_MEMORY, oomErr!!.kind)
            assertFalse(oomErr.message.startsWith("[OOM]"))

            // 2. Non-OOM native model format error
            fakeBridge.failLoadWithError = "llama_model_load_from_file failed. Detail: unknown model architecture"
            manager.loadLocalFile(tempFile.absolutePath)
            val modelErr = manager.uiState.value.modelState as? ModelLoadState.Error
            assertNotNull(modelErr)
            assertEquals(ModelErrorKind.MODEL_LOAD_FAILED, modelErr!!.kind)
            assertTrue(modelErr.message.contains("unknown model architecture"))
        } finally {
            manager.release()
            tempFile.delete()
        }
    }

    @Test
    fun runtimeManager_generateWithImageRequiresMmprojAndStreamsWhenPresent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val modelFile = File.createTempFile("gemma4-vision-test", ".gguf", context.cacheDir).apply {
            writeBytes(createValidHeaderBytes())
        }
        val mmprojDir = File(File(context.filesDir, "veyra_ai"), "mmproj").apply { mkdirs() }
        val mmprojFile = File(mmprojDir, VeyraModelReleaseManifest.MMPROJ_FILENAME)
        mmprojFile.delete()

        val fakeBridge = FakeLlamaBridge()
        val manager = GemmaRuntimeManager(
            context = context,
            bridge = fakeBridge,
            capabilityProvider = { highRamReport() },
            inferenceDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined
        )

        val rgb = RgbImagePayload(rgbBytes = ByteArray(14 * 14 * 3) { 0x40 }, width = 14, height = 14)

        try {
            manager.loadLocalFile(modelFile.absolutePath)
            assertTrue(manager.uiState.value.modelState is ModelLoadState.Ready)

            // 1. Missing mmproj must report explicit error without invoking generateWithImage
            val missingResult = runBlocking {
                manager.runAssistantGeneration(
                    userPrompt = "Describe this photo",
                    systemPrompt = "You are VEYRA AI.",
                    imagePayload = rgb,
                    onStreamingText = { _, _ -> }
                )
            }
            assertNotNull(missingResult.errorMessage)
            assertTrue(missingResult.errorMessage!!.contains("mmproj", ignoreCase = true))
            assertEquals(0, fakeBridge.imageCallCount.get())

            // 2. Installed mmproj enables native generateWithImage streaming
            mmprojFile.writeBytes(createValidHeaderBytes())
            val okResult = runBlocking {
                manager.runAssistantGeneration(
                    userPrompt = "Describe this photo",
                    systemPrompt = "You are VEYRA AI.",
                    imagePayload = rgb,
                    onStreamingText = { _, _ -> }
                )
            }
            assertEquals(null, okResult.errorMessage)
            assertFalse(okResult.wasCancelled)
            assertEquals("Vision ok", okResult.outputText)
            assertEquals(1, fakeBridge.imageCallCount.get())
            assertEquals(mmprojFile.absolutePath, fakeBridge.lastMmprojPath)
        } finally {
            manager.release()
            modelFile.delete()
            mmprojFile.delete()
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
        val loadCallCount = AtomicInteger(0)
        val imageCallCount = AtomicInteger(0)
        var lastMmprojPath: String? = null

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
            loadCallCount.incrementAndGet()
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
            imageCallCount.incrementAndGet()
            lastMmprojPath = mmprojPath
            callback.onTokenBytes("Vision".toByteArray(Charsets.UTF_8))
            callback.onTokenBytes(" ok".toByteArray(Charsets.UTF_8))
            callback.onGenerationStats(promptTokens = 24, generatedTokens = 2, prefillMs = 210, decodeMs = 180)
            return 0
        }

        override fun cancelGeneration() {
            cancelCalled.set(true)
        }

        override fun unloadModel(handle: Long) {
            unloadCount.incrementAndGet()
        }
    }
}
