package com.example.ai.runtime

import android.content.Context
import android.net.Uri
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.VeyraLlamaNative
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.Executors

/**
 * Exact asset manifest published at:
 * https://github.com/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/tag/veyra-ai-gemma4-e2b-v1
 *
 * part-00 + part-01 are raw byte-split chunks (NOT native llama-gguf-split shards) and must
 * be reconstructed sequentially and verified via SHA-256 before passing to llama.cpp.
 */
object VeyraModelReleaseManifest {
    const val BASE_MODEL_FILENAME = "gemma-4-E2B_q4_0-it.gguf"
    const val BASE_MODEL_SIZE_BYTES = 3_349_516_256L
    const val BASE_MODEL_SHA256 = "fa401b55b07ee70a54c6dae3903c783a6e65064312529ea57175cb5f8dec6634"

    const val PART_00_FILENAME = "gemma-4-E2B_q4_0-it.part-00"
    const val PART_00_SIZE_BYTES = 1_887_436_800L
    const val PART_00_SHA256 = "3b7f2acd13d24260f2e2a797bce19a1f06d0405c21cf52cda91a6594b9967b8e"

    const val PART_01_FILENAME = "gemma-4-E2B_q4_0-it.part-01"
    const val PART_01_SIZE_BYTES = 1_462_079_456L
    const val PART_01_SHA256 = "d69e858704263d4bff0c4dcec79f51a4d20cdb0ca5877ddbf4b781a494d1c746"

    const val MMPROJ_FILENAME = "gemma-4-E2B-it-mmproj.gguf"
    const val MMPROJ_SIZE_BYTES = 986_833_664L
    const val MMPROJ_SHA256 = "021059cce659fe7f9170d5599761d7bbaf644b798dab9503aca30dc43e6beb14"

    val KNOWN_PART_SHA256 = mapOf(
        PART_00_FILENAME to PART_00_SHA256,
        PART_01_FILENAME to PART_01_SHA256
    )

    val KNOWN_FULL_MODEL_SHA256 = mapOf(
        BASE_MODEL_FILENAME to BASE_MODEL_SHA256
    )
}

enum class ModelErrorKind(val uiTitle: String) {
    INSUFFICIENT_MEMORY("Insufficient Memory"),
    INVALID_OR_INCOMPLETE_MODEL("Invalid or Incomplete Model Asset"),
    MODEL_LOAD_FAILED("Native Model Load Failed"),
    STAGING_FAILED("Model Staging Failed"),
    NATIVE_UNAVAILABLE("Native Runtime Unavailable")
}

data class LoadedModelMetadata(
    val fileName: String,
    val filePath: String,
    val architecture: String,
    val description: String,
    val parameterCount: Long,
    val modelSizeBytes: Long,
    val sha256: String,
    val verificationNote: String,
    val contextTokens: Int,
    val threadCount: Int
)

sealed interface ModelLoadState {
    data object Unloaded : ModelLoadState
    data class Staging(val fileName: String, val bytesCopied: Long, val totalBytes: Long) : ModelLoadState
    data class Loading(val fileName: String) : ModelLoadState
    data class Ready(val model: LoadedModelMetadata) : ModelLoadState
    data class Error(val kind: ModelErrorKind, val message: String) : ModelLoadState
}

data class InferenceStats(
    val promptTokens: Int,
    val generatedTokens: Int,
    val prefillMs: Long,
    val decodeMs: Long
) {
    val tokensPerSecond: Double
        get() = if (decodeMs <= 0L || generatedTokens <= 0) 0.0
        else (generatedTokens.toDouble() * 1000.0) / decodeMs.toDouble()
}

sealed interface GenerationState {
    data object Idle : GenerationState
    data class Generating(val outputText: String, val tokenCount: Int) : GenerationState
    data class Completed(val outputText: String, val stats: InferenceStats) : GenerationState
    data class Cancelled(val outputText: String, val stats: InferenceStats) : GenerationState
    data class Failed(val message: String) : GenerationState
}

data class RgbImagePayload(
    val rgbBytes: ByteArray,
    val width: Int,
    val height: Int
)

data class Phase1RuntimeUiState(
    val capability: DeviceCapabilityReport,
    val nativeLibraryLoaded: Boolean,
    val nativeRuntimeInfo: String,
    val pinnedCommitSha: String = VeyraLlamaNative.PINNED_LLAMA_CPP_COMMIT,
    val selectedModelPath: String? = null,
    val selectedModelName: String? = null,
    val visionProjectorPath: String? = null,
    val isInstalledFromDownloadCenter: Boolean = false,
    val modelState: ModelLoadState = ModelLoadState.Unloaded,
    val generationState: GenerationState = GenerationState.Idle,
    val memoryPressureNotice: String? = null
)

internal data class SplitPartEntry(
    val uri: Uri,
    val fileName: String,
    val declaredSize: Long,
    val basePrefix: String,
    val partIndex: Int
)

/**
 * Compatibility facade backed by the process-scoped [VeyraAIManager] runtime architecture
 * ([AIModelRuntime], [AIModelRepository], [AIStateManager], [AIInferenceQueue]).
 *
 * Production callers share the single process-scoped [VeyraAIManager] via [getInstance];
 * isolated instances constructed in unit tests delegate cleanly without registering duplicate
 * global managers or sharing native handles across tests.
 */
class GemmaRuntimeManager internal constructor(
    internal val coreManager: VeyraAIManager
) {
    constructor(
        context: Context,
        bridge: LlamaNativeBridge = VeyraLlamaNative,
        capabilityProvider: (Context) -> DeviceCapabilityReport = { DeviceCapabilityChecker.inspect(it) },
        inferenceDispatcher: CoroutineDispatcher = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "VeyraLlamaWorker").apply { isDaemon = true }
        }.asCoroutineDispatcher(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
    ) : this(
        VeyraAIManager.createIsolatedForTesting(
            context = context,
            bridge = bridge,
            capabilityProvider = capabilityProvider,
            inferenceDispatcher = inferenceDispatcher,
            ioDispatcher = ioDispatcher,
            mainDispatcher = mainDispatcher
        )
    )

    val uiState: StateFlow<Phase1RuntimeUiState> get() = coreManager.uiState
    val lifecycleState: StateFlow<AIRuntimeLifecycleState> get() = coreManager.lifecycleState
    val diagnostics: StateFlow<AIRuntimeDiagnostics> get() = coreManager.diagnostics

    fun isModelLoaded(): Boolean = coreManager.isModelLoaded()

    fun refreshDiagnostics() = coreManager.refreshDiagnostics()

    fun onAiScreenOpened(): AIRuntimeLifecycleState = coreManager.onAiScreenOpened()

    fun markInstalledModelAvailable(
        modelFile: File,
        mmprojFile: File?,
        verifiedSha256: String
    ) = coreManager.markInstalledModelAvailable(modelFile, mmprojFile, verifiedSha256)

    fun clearInstalledDownloadCenterModel() = coreManager.clearInstalledDownloadCenterModel()

    fun discoverSavedLocalModelPath(): String? = coreManager.discoverSavedLocalModelPath()

    fun loadSavedModelIfPresent(): Boolean = coreManager.ensureModelLoadedOnce()

    fun stageAndLoadFromUri(uri: Uri) = coreManager.stageAndLoadFromUris(listOf(uri))

    fun stageAndLoadFromUris(uris: List<Uri>) = coreManager.stageAndLoadFromUris(uris)

    fun loadLocalFile(filePath: String) = coreManager.loadLocalFile(filePath)

    fun generateText(
        userPrompt: String,
        systemPrompt: String = "You are VEYRA AI running offline on Android. Answer concisely and accurately.",
        maxTokens: Int = 256,
        temperature: Float = 0.2f
    ) = coreManager.generateText(userPrompt, systemPrompt, maxTokens, temperature)

    data class AssistantGenerationResult(
        val outputText: String,
        val stats: InferenceStats,
        val wasCancelled: Boolean,
        val errorMessage: String? = null,
        val rawOutputText: String = outputText
    )

    suspend fun runAssistantGeneration(
        userPrompt: String,
        systemPrompt: String,
        maxTokens: Int = 384,
        temperature: Float = 0.25f,
        imagePayload: RgbImagePayload? = null,
        onStreamingText: (String, Int) -> Unit
    ): AssistantGenerationResult = coreManager.runAssistantGeneration(
        userPrompt = userPrompt,
        systemPrompt = systemPrompt,
        maxTokens = maxTokens,
        temperature = temperature,
        imagePayload = imagePayload,
        onStreamingText = onStreamingText
    )

    fun cancelGeneration() = coreManager.cancelGeneration()

    fun unloadModel() = coreManager.unloadModel("Explicitly unloaded by user")

    fun clearStagedFiles() = coreManager.clearStagedFiles()

    /**
     * Leaving the diagnostic or AI screen preserves the persistent resident model in memory.
     * Cancels only an in-flight diagnostic stream without unloading weights.
     */
    fun onDiagnosticScreenExited() = coreManager.onUiScreenExited(cancelStreamingIfDiagnostic = true)

    fun unloadVisionProjector() = coreManager.unloadVisionProjector()

    internal fun handleTrimMemory(level: Int) = coreManager.handleTrimMemory(level)

    fun release() = coreManager.shutdownIsolatedTestRuntime()

    companion object {
        internal fun validateExactFileName(rawName: String): String? =
            AIModelRepository.validateExactFileName(rawName)

        internal fun hasGgufMagic(bytes: ByteArray): Boolean =
            AIModelRepository.hasGgufMagic(bytes)

        internal fun computeFileSha256(file: File): String =
            AIModelRepository.computeFileSha256(file)

        @Volatile
        private var instance: GemmaRuntimeManager? = null

        fun getInstance(context: Context): GemmaRuntimeManager {
            return instance ?: synchronized(this) {
                instance ?: GemmaRuntimeManager(
                    VeyraAIManager.getInstance(context.applicationContext)
                ).also { instance = it }
            }
        }
    }
}

/**
 * Safely decodes streamed UTF-8 token byte slices across multi-byte character boundaries.
 */
internal class IncrementalUtf8Decoder {
    private val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
    private var pendingBytes = ByteArray(0)

    fun append(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val combined = if (pendingBytes.isEmpty()) bytes else pendingBytes + bytes
        val inBuf = ByteBuffer.wrap(combined)
        val outBuf = CharBuffer.allocate(combined.size + 4)
        decoder.decode(inBuf, outBuf, false)
        outBuf.flip()
        pendingBytes = if (inBuf.hasRemaining()) {
            ByteArray(inBuf.remaining()).also { inBuf.get(it) }
        } else {
            ByteArray(0)
        }
        return outBuf.toString()
    }

    fun flush(): String {
        val inBuf = ByteBuffer.wrap(pendingBytes)
        val outBuf = CharBuffer.allocate(pendingBytes.size + 8)
        decoder.decode(inBuf, outBuf, true)
        decoder.flush(outBuf)
        outBuf.flip()
        pendingBytes = ByteArray(0)
        decoder.reset()
        return outBuf.toString()
    }
}
