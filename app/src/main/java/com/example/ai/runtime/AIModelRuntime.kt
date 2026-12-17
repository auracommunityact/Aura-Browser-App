package com.example.ai.runtime

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.TokenStreamCallback
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Owns the native llama.cpp model handle & multimodal projector state for the application process.
 * Prevents duplicate model loads, prevents use-after-free via [AIInferenceQueue] serialization,
 * and ensures safe cancellation and explicit unloading.
 */
class AIModelRuntime(
    context: Context,
    private val bridge: LlamaNativeBridge,
    private val capabilityProvider: (Context) -> DeviceCapabilityReport,
    private val stateManager: AIStateManager,
    private val inferenceQueue: AIInferenceQueue
) {
    private val appContext = context.applicationContext
    private val nativeHandle = AtomicLong(0L)
    private val generationCancelled = AtomicBoolean(false)

    @Volatile
    private var loadedMetadata: LoadedModelMetadata? = null

    fun isLibraryLoaded(): Boolean = bridge.isLibraryLoaded

    fun libraryLoadFailureReason(): String? = bridge.loadFailureReason

    fun currentHandle(): Long = nativeHandle.get()

    fun currentLoadedMetadata(): LoadedModelMetadata? = loadedMetadata

    fun isModelReady(): Boolean = nativeHandle.get() != 0L && loadedMetadata != null

    fun isSameModelResident(targetPath: String): Boolean {
        val meta = loadedMetadata ?: return false
        if (nativeHandle.get() == 0L) return false
        val currentCanonical = runCatching { File(meta.filePath).canonicalPath }.getOrDefault(meta.filePath)
        val targetCanonical = runCatching { File(targetPath).canonicalPath }.getOrDefault(targetPath)
        return currentCanonical == targetCanonical
    }

    fun readRuntimeInfo(): String {
        return if (bridge.isLibraryLoaded) {
            runCatching {
                bridge.initBackend()
                bridge.getRuntimeInfo()
            }.getOrElse { "Runtime info unavailable: ${it.message}" }
        } else {
            "Native library unavailable: ${bridge.loadFailureReason ?: "Unsupported ABI/environment"}"
        }
    }

    /**
     * Loads [file] into native llama.cpp inside the serialized [inferenceQueue] lifecycle lock.
     * If the identical model path is already resident in memory, reuses the existing handle without
     * reloading from disk.
     */
    suspend fun loadModelExclusive(
        file: File,
        sha256: String,
        verificationNote: String,
        report: DeviceCapabilityReport,
        savePathCallback: (String) -> Unit
    ): Result<LoadedModelMetadata> {
        if (isSameModelResident(file.absolutePath)) {
            val existing = loadedMetadata!!
            stateManager.recordModelReuse("Same model already resident")
            stateManager.updateUiState {
                it.copy(
                    capability = report,
                    selectedModelPath = existing.filePath,
                    selectedModelName = existing.fileName,
                    modelState = ModelLoadState.Ready(existing),
                    memoryPressureNotice = null
                )
            }
            return Result.success(existing)
        }

        // Unload any previously resident different model atomically before loading new weights.
        if (nativeHandle.get() != 0L) {
            unloadModelOnWorker(reason = "Replacing loaded model with ${file.name}")
        }

        stateManager.updateUiState {
            it.copy(
                selectedModelPath = file.absolutePath,
                selectedModelName = file.name,
                modelState = ModelLoadState.Loading(file.name),
                memoryPressureNotice = null
            )
        }

        val startMs = SystemClock.elapsedRealtime()
        val loadOutcome = inferenceQueue.run {
            enqueueNativeLoad(file, sha256, verificationNote, report)
        }
        val elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)

        loadOutcome.onSuccess { metadata ->
            loadedMetadata = metadata
            savePathCallback(metadata.filePath)
            stateManager.updateUiState {
                it.copy(
                    capability = capabilityProvider(appContext),
                    selectedModelPath = metadata.filePath,
                    selectedModelName = metadata.fileName,
                    modelState = ModelLoadState.Ready(metadata)
                )
            }
            stateManager.onModelLoaded(initDurationMs = elapsedMs, metadata = metadata)
        }.onFailure { err ->
            val msg = err.message ?: "Failed loading model into llama.cpp"
            val kind = classifyNativeLoadErrorKind(msg)
            Log.e(LOG_TAG, "Model load failure [$kind]: $msg")
            stateManager.updateUiState {
                it.copy(
                    capability = capabilityProvider(appContext),
                    modelState = ModelLoadState.Error(kind, msg.removePrefix("[OOM]").trim())
                )
            }
        }
        return loadOutcome
    }

    private suspend fun AIInferenceQueue.enqueueNativeLoad(
        file: File,
        sha256: String,
        verificationNote: String,
        report: DeviceCapabilityReport
    ): Result<LoadedModelMetadata> = enqueue {
        runCatching {
            val staleHandle = nativeHandle.getAndSet(0L)
            if (staleHandle != 0L) {
                runCatching { bridge.unloadModel(staleHandle) }
            }
            stateManager.onBackendInitializing()
            bridge.initBackend()
            val handle = bridge.loadModel(
                modelPath = file.absolutePath,
                nCtx = report.defaultContextTokens,
                nBatch = DeviceCapabilityChecker.PHASE1_DEFAULT_BATCH_SIZE,
                nThreads = report.recommendedThreads,
                useMmap = true
            )
            if (handle == 0L) {
                val nativeErr = bridge.getLastError().ifBlank {
                    "Failed to load GGUF model (insufficient memory or incompatible model file)."
                }
                Result.failure(IllegalStateException(nativeErr))
            } else {
                val rawMeta = bridge.getLoadedModelInfo(handle)
                val meta = parseLoadedModelInfo(
                    file = file,
                    rawInfo = rawMeta,
                    sha256 = sha256,
                    verificationNote = verificationNote,
                    nCtx = report.defaultContextTokens,
                    nThreads = report.recommendedThreads
                )
                nativeHandle.set(handle)
                Result.success(meta)
            }
        }.getOrElse { Result.failure(it) }
    }

    suspend fun unloadModelOnWorker(reason: String) {
        cancelActiveGeneration()
        val existingHandle = nativeHandle.get()
        if (existingHandle != 0L) {
            stateManager.onUnloadingStarted()
            inferenceQueue.enqueue {
                val handle = nativeHandle.getAndSet(0L)
                loadedMetadata = null
                if (handle != 0L) {
                    runCatching { bridge.unloadModel(handle) }
                }
            }
        } else {
            loadedMetadata = null
        }
        stateManager.updateUiState { it.copy(modelState = ModelLoadState.Unloaded) }
        stateManager.onModelUnloaded(reason)
    }

    suspend fun unloadVisionProjectorIfIdle() {
        val handle = nativeHandle.get()
        if (handle != 0L) {
            inferenceQueue.runOnNativeWorkerIfIdle {
                runCatching { bridge.unloadVisionProjector(handle) }
            }
        }
    }

    fun cancelActiveGeneration() {
        generationCancelled.set(true)
        bridge.cancelGeneration()
    }

    suspend fun executeGeneration(
        userPrompt: String,
        systemPrompt: String,
        maxTokens: Int,
        temperature: Float,
        imagePayload: RgbImagePayload?,
        resolvedMmprojPath: String?,
        keepMmprojLoaded: Boolean,
        onStreamingText: (String, Int) -> Unit
    ): GemmaRuntimeManager.AssistantGenerationResult {
        val trimmed = userPrompt.trim()
        if (trimmed.isEmpty()) {
            val msg = "Enter a message first."
            stateManager.updateUiState { it.copy(generationState = GenerationState.Failed(msg)) }
            return GemmaRuntimeManager.AssistantGenerationResult("", InferenceStats(0, 0, 0L, 0L), false, msg)
        }

        // Serialized FIFO queue prevents concurrent native context access and duplicate loads.
        return inferenceQueue.enqueue {
            val handle = nativeHandle.get()
            if (handle == 0L || loadedMetadata == null) {
                val msg = "Load the local Gemma 4 GGUF model before sending a message."
                stateManager.updateUiState { it.copy(generationState = GenerationState.Failed(msg)) }
                return@enqueue GemmaRuntimeManager.AssistantGenerationResult("", InferenceStats(0, 0, 0L, 0L), false, msg)
            }

            generationCancelled.set(false)
            stateManager.updateUiState { it.copy(generationState = GenerationState.Generating("", 0)) }

            val utf8Decoder = IncrementalUtf8Decoder()
            val rawAccumulated = StringBuilder()
            val responseFilter = ReasoningResponseFilter()
            var tokenCount = 0
            var latestStats = InferenceStats(0, 0, 0L, 0L)
            val startMs = SystemClock.elapsedRealtime()

            val callback = object : TokenStreamCallback {
                override fun onTokenBytes(bytes: ByteArray) {
                    val textChunk = utf8Decoder.append(bytes)
                    val visibleSnapshot = if (textChunk.isNotEmpty()) {
                        synchronized(rawAccumulated) {
                            rawAccumulated.append(textChunk)
                        }
                        responseFilter.appendChunk(textChunk)
                    } else {
                        responseFilter.currentVisibleText()
                    }
                    tokenCount++
                    val countSnapshot = tokenCount
                    stateManager.updateUiState {
                        it.copy(generationState = GenerationState.Generating(visibleSnapshot, countSnapshot))
                    }
                    onStreamingText(visibleSnapshot, countSnapshot)
                }

                override fun onGenerationStats(
                    promptTokens: Int,
                    generatedTokens: Int,
                    prefillMs: Long,
                    decodeMs: Long
                ) {
                    latestStats = InferenceStats(
                        promptTokens = promptTokens,
                        generatedTokens = generatedTokens,
                        prefillMs = prefillMs,
                        decodeMs = decodeMs
                    )
                }
            }

            val resultCode = runCatching {
                if (imagePayload != null && resolvedMmprojPath != null) {
                    bridge.generateWithImage(
                        handle = handle,
                        mmprojPath = resolvedMmprojPath,
                        rgbBytes = imagePayload.rgbBytes,
                        imageWidth = imagePayload.width,
                        imageHeight = imagePayload.height,
                        systemPrompt = systemPrompt,
                        userPrompt = trimmed,
                        maxTokens = maxTokens.coerceIn(16, 1024),
                        temperature = temperature.coerceIn(0f, 1.5f),
                        keepMmprojLoaded = keepMmprojLoaded,
                        callback = callback
                    )
                } else {
                    bridge.generateText(
                        handle = handle,
                        systemPrompt = systemPrompt,
                        userPrompt = trimmed,
                        maxTokens = maxTokens.coerceIn(16, 1024),
                        temperature = temperature.coerceIn(0f, 1.5f),
                        callback = callback
                    )
                }
            }.getOrElse { -99 }

            val elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
            val tail = utf8Decoder.flush()
            if (tail.isNotEmpty()) {
                synchronized(rawAccumulated) { rawAccumulated.append(tail) }
                responseFilter.appendChunk(tail)
            }
            val rawOutput = synchronized(rawAccumulated) { rawAccumulated.toString() }
            val finalOutput = responseFilter.finalizeOutput()

            when {
                resultCode == 0 && !generationCancelled.get() -> {
                    stateManager.updateUiState {
                        it.copy(generationState = GenerationState.Completed(finalOutput, latestStats))
                    }
                    stateManager.onInferenceCompleted(elapsedMs)
                    GemmaRuntimeManager.AssistantGenerationResult(
                        outputText = finalOutput,
                        stats = latestStats,
                        wasCancelled = false,
                        rawOutputText = rawOutput
                    )
                }
                resultCode == 1 || generationCancelled.get() -> {
                    stateManager.updateUiState {
                        it.copy(generationState = GenerationState.Cancelled(finalOutput, latestStats))
                    }
                    stateManager.onInferenceCompleted(elapsedMs)
                    GemmaRuntimeManager.AssistantGenerationResult(
                        outputText = finalOutput,
                        stats = latestStats,
                        wasCancelled = true,
                        rawOutputText = rawOutput
                    )
                }
                else -> {
                    val errMsg = bridge.getLastError().ifBlank { "Native inference returned error code $resultCode" }
                    stateManager.updateUiState {
                        it.copy(generationState = GenerationState.Failed(errMsg))
                    }
                    GemmaRuntimeManager.AssistantGenerationResult(
                        outputText = finalOutput,
                        stats = latestStats,
                        wasCancelled = false,
                        errorMessage = errMsg,
                        rawOutputText = rawOutput
                    )
                }
            }
        }
    }

    internal fun classifyNativeLoadErrorKind(errorMessage: String): ModelErrorKind {
        val lower = errorMessage.lowercase()
        return if (lower.startsWith("[oom]") ||
            lower.contains("insufficient ram") ||
            lower.contains("out of memory") ||
            lower.contains("bad_alloc") ||
            lower.contains("failed to allocate") ||
            lower.contains("llama_init_from_model failed")
        ) {
            ModelErrorKind.INSUFFICIENT_MEMORY
        } else {
            ModelErrorKind.MODEL_LOAD_FAILED
        }
    }

    internal fun parseLoadedModelInfo(
        file: File,
        rawInfo: String,
        sha256: String,
        verificationNote: String,
        nCtx: Int,
        nThreads: Int
    ): LoadedModelMetadata {
        val map = rawInfo.lineSequence()
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
            }
            .toMap()

        return LoadedModelMetadata(
            fileName = file.name,
            filePath = file.absolutePath,
            architecture = map["architecture"].orEmpty().ifBlank { "unknown" },
            description = map["description"].orEmpty().ifBlank { file.name },
            parameterCount = map["params"]?.toLongOrNull() ?: 0L,
            modelSizeBytes = map["size_bytes"]?.toLongOrNull()?.takeIf { it > 0L } ?: file.length(),
            sha256 = sha256,
            verificationNote = verificationNote,
            contextTokens = map["n_ctx"]?.toIntOrNull() ?: nCtx,
            threadCount = map["n_threads"]?.toIntOrNull() ?: nThreads
        )
    }

    companion object {
        private const val LOG_TAG = "AIModelRuntime"
    }
}
