package com.example.ai.runtime

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.provider.OpenableColumns
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.TokenStreamCallback
import com.example.ai.nativebridge.VeyraLlamaNative
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class LoadedModelMetadata(
    val fileName: String,
    val filePath: String,
    val architecture: String,
    val description: String,
    val parameterCount: Long,
    val modelSizeBytes: Long,
    val contextTokens: Int,
    val threadCount: Int
)

sealed interface ModelLoadState {
    data object Unloaded : ModelLoadState
    data class Staging(val fileName: String, val bytesCopied: Long, val totalBytes: Long) : ModelLoadState
    data class Loading(val fileName: String) : ModelLoadState
    data class Ready(val model: LoadedModelMetadata) : ModelLoadState
    data class Error(val message: String) : ModelLoadState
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

data class Phase1RuntimeUiState(
    val capability: DeviceCapabilityReport,
    val nativeLibraryLoaded: Boolean,
    val nativeRuntimeInfo: String,
    val pinnedCommitSha: String = VeyraLlamaNative.PINNED_LLAMA_CPP_COMMIT,
    val selectedModelPath: String? = null,
    val selectedModelName: String? = null,
    val modelState: ModelLoadState = ModelLoadState.Unloaded,
    val generationState: GenerationState = GenerationState.Idle,
    val memoryPressureNotice: String? = null
)

/**
 * Manages local llama.cpp model lifecycle, background single-thread execution,
 * memory pressure unloading, and cooperative cancellation for Phase 1 diagnostics.
 */
class GemmaRuntimeManager(
    context: Context,
    private val bridge: LlamaNativeBridge = VeyraLlamaNative,
    private val capabilityProvider: (Context) -> DeviceCapabilityReport = { DeviceCapabilityChecker.inspect(it) },
    private val inferenceDispatcher: CoroutineDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "VeyraLlamaWorker").apply { isDaemon = true }
    }.asCoroutineDispatcher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private val nativeHandle = AtomicLong(0L)
    private val generationCancelled = AtomicBoolean(false)
    private var activeTaskJob: Job? = null

    private val _uiState = MutableStateFlow(
        Phase1RuntimeUiState(
            capability = capabilityProvider(appContext),
            nativeLibraryLoaded = bridge.isLibraryLoaded,
            nativeRuntimeInfo = if (bridge.isLibraryLoaded) {
                runCatching {
                    bridge.initBackend()
                    bridge.getRuntimeInfo()
                }.getOrElse { "Runtime info unavailable: ${it.message}" }
            } else {
                "Native library unavailable: ${bridge.loadFailureReason ?: "Unsupported ABI/environment"}"
            }
        )
    )
    val uiState: StateFlow<Phase1RuntimeUiState> = _uiState.asStateFlow()

    private val memoryCallback = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) {
            handleTrimMemory(level)
        }

        override fun onConfigurationChanged(newConfig: Configuration) = Unit

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() {
            handleTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        }
    }

    init {
        runCatching { appContext.registerComponentCallbacks(memoryCallback) }
    }

    fun refreshDiagnostics() {
        val report = capabilityProvider(appContext)
        _uiState.update {
            it.copy(
                capability = report,
                nativeLibraryLoaded = bridge.isLibraryLoaded,
                nativeRuntimeInfo = if (bridge.isLibraryLoaded) {
                    runCatching {
                        bridge.initBackend()
                        bridge.getRuntimeInfo()
                    }.getOrElse { err -> "Runtime info error: ${err.message}" }
                } else {
                    "Native library unavailable: ${bridge.loadFailureReason ?: "Unsupported ABI/environment"}"
                }
            )
        }
    }

    fun stageAndLoadFromUri(uri: Uri) {
        activeTaskJob?.cancel()
        activeTaskJob = scope.launch {
            unloadModelInternal()
            val report = capabilityProvider(appContext)
            _uiState.update {
                it.copy(
                    capability = report,
                    generationState = GenerationState.Idle,
                    memoryPressureNotice = null
                )
            }

            if (!bridge.isLibraryLoaded) {
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            "Native runtime (libveyra_llama_jni.so) could not load on this device: ${bridge.loadFailureReason ?: "unsupported ABI"}."
                        )
                    )
                }
                return@launch
            }

            if (!report.canAttemptLoad) {
                _uiState.update {
                    it.copy(modelState = ModelLoadState.Error(report.summaryMessage))
                }
                return@launch
            }

            val stagedFile = withContext(ioDispatcher) {
                copyUriToDiagnosticStorage(uri, report.freeAppStorageBytes)
            }
            if (stagedFile == null) {
                return@launch
            }

            loadModelFileInternal(
                file = stagedFile,
                report = capabilityProvider(appContext)
            )
        }
    }

    fun loadLocalFile(filePath: String) {
        activeTaskJob?.cancel()
        activeTaskJob = scope.launch {
            unloadModelInternal()
            val report = capabilityProvider(appContext)
            _uiState.update {
                it.copy(
                    capability = report,
                    generationState = GenerationState.Idle,
                    memoryPressureNotice = null
                )
            }

            if (!bridge.isLibraryLoaded) {
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            "Native runtime unavailable: ${bridge.loadFailureReason ?: "unknown error"}"
                        )
                    )
                }
                return@launch
            }

            if (!report.canAttemptLoad) {
                _uiState.update { it.copy(modelState = ModelLoadState.Error(report.summaryMessage)) }
                return@launch
            }

            val file = File(filePath)
            if (!file.exists() || !file.isFile || !file.canRead()) {
                _uiState.update {
                    it.copy(modelState = ModelLoadState.Error("Selected GGUF file is missing or unreadable."))
                }
                return@launch
            }
            loadModelFileInternal(file, report)
        }
    }

    private suspend fun copyUriToDiagnosticStorage(uri: Uri, freeBytes: Long): File? {
        val resolver = appContext.contentResolver
        val (displayName, declaredSize) = resolveUriMetadata(uri)
        if (!displayName.lowercase().endsWith(".gguf")) {
            _uiState.update {
                it.copy(
                    modelState = ModelLoadState.Error(
                        "Unsupported file '$displayName'. Select a valid .gguf model file."
                    )
                )
            }
            return null
        }

        if (declaredSize > 0L && freeBytes > 0L && declaredSize + (128L * 1024L * 1024L) > freeBytes) {
            _uiState.update {
                it.copy(
                    modelState = ModelLoadState.Error(
                        "Insufficient app storage to stage $displayName (${DeviceCapabilityChecker.formatGiB(declaredSize)} needed, ${DeviceCapabilityChecker.formatGiB(freeBytes)} free)."
                    )
                )
            }
            return null
        }

        val diagDir = File(appContext.filesDir, DIAGNOSTIC_DIR_NAME).apply { mkdirs() }
        // Keep only one staged diagnostic GGUF in Phase 1 so storage isn't leaked across retries
        diagDir.listFiles()?.forEach { old -> old.delete() }
        val sanitizedName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val tempFile = File(diagDir, "$sanitizedName.part")
        val finalFile = File(diagDir, sanitizedName)

        return try {
            _uiState.update {
                it.copy(
                    selectedModelName = sanitizedName,
                    modelState = ModelLoadState.Staging(sanitizedName, 0L, declaredSize)
                )
            }

            val input = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Unable to open selected file stream.")

            var copied = 0L
            var lastUiEmit = 0L
            input.use { src ->
                FileOutputStream(tempFile).use { dst ->
                    val buffer = ByteArray(DEFAULT_COPY_BUFFER_BYTES)
                    while (true) {
                        if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
                            throw kotlinx.coroutines.CancellationException("File staging cancelled")
                        }
                        val read = src.read(buffer)
                        if (read < 0) break
                        dst.write(buffer, 0, read)
                        copied += read
                        val now = System.currentTimeMillis()
                        if (now - lastUiEmit >= 120L) {
                            lastUiEmit = now
                            _uiState.update {
                                it.copy(modelState = ModelLoadState.Staging(sanitizedName, copied, declaredSize))
                            }
                        }
                    }
                    dst.fd.sync()
                }
            }

            if (tempFile.length() < 1024L) {
                tempFile.delete()
                _uiState.update {
                    it.copy(modelState = ModelLoadState.Error("Selected GGUF file is empty or truncated."))
                }
                return null
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.delete()
                _uiState.update {
                    it.copy(modelState = ModelLoadState.Error("Failed finalizing staged GGUF file."))
                }
                return null
            }

            _uiState.update {
                it.copy(
                    selectedModelPath = finalFile.absolutePath,
                    selectedModelName = sanitizedName
                )
            }
            finalFile
        } catch (ce: kotlinx.coroutines.CancellationException) {
            tempFile.delete()
            _uiState.update { it.copy(modelState = ModelLoadState.Unloaded) }
            null
        } catch (t: Throwable) {
            tempFile.delete()
            finalFile.delete()
            _uiState.update {
                it.copy(
                    modelState = ModelLoadState.Error(
                        "Failed staging GGUF file: ${t.message ?: t.javaClass.simpleName}"
                    )
                )
            }
            null
        }
    }

    private suspend fun loadModelFileInternal(file: File, report: DeviceCapabilityReport) {
        _uiState.update {
            it.copy(
                selectedModelPath = file.absolutePath,
                selectedModelName = file.name,
                modelState = ModelLoadState.Loading(file.name)
            )
        }

        val loadOutcome = withContext(inferenceDispatcher) {
            runCatching {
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
                    Result.failure<LoadedModelMetadata>(IllegalStateException(nativeErr))
                } else {
                    val rawMeta = bridge.getLoadedModelInfo(handle)
                    val meta = parseLoadedModelInfo(
                        file = file,
                        rawInfo = rawMeta,
                        nCtx = report.defaultContextTokens,
                        nThreads = report.recommendedThreads
                    )
                    nativeHandle.set(handle)
                    Result.success(meta)
                }
            }.getOrElse { Result.failure(it) }
        }

        loadOutcome.onSuccess { metadata ->
            _uiState.update {
                it.copy(
                    capability = capabilityProvider(appContext),
                    modelState = ModelLoadState.Ready(metadata)
                )
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    capability = capabilityProvider(appContext),
                    modelState = ModelLoadState.Error(
                        err.message ?: "Failed loading model into llama.cpp"
                    )
                )
            }
        }
    }

    fun generateText(
        userPrompt: String,
        systemPrompt: String = "You are VEYRA AI running offline on Android. Answer concisely and accurately.",
        maxTokens: Int = 256,
        temperature: Float = 0.2f
    ) {
        val trimmed = userPrompt.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(generationState = GenerationState.Failed("Enter a test prompt first.")) }
            return
        }

        val handle = nativeHandle.get()
        if (handle == 0L || _uiState.value.modelState !is ModelLoadState.Ready) {
            _uiState.update {
                it.copy(generationState = GenerationState.Failed("Load a compatible local GGUF model before generating."))
            }
            return
        }

        if (_uiState.value.generationState is GenerationState.Generating) {
            return
        }

        generationCancelled.set(false)
        activeTaskJob = scope.launch {
            _uiState.update { it.copy(generationState = GenerationState.Generating("", 0)) }

            val utf8Decoder = IncrementalUtf8Decoder()
            val accumulated = StringBuilder()
            var tokenCount = 0
            var latestStats = InferenceStats(0, 0, 0L, 0L)

            val callback = object : TokenStreamCallback {
                override fun onTokenBytes(bytes: ByteArray) {
                    val textChunk = utf8Decoder.append(bytes)
                    if (textChunk.isNotEmpty()) {
                        synchronized(accumulated) {
                            accumulated.append(textChunk)
                        }
                    }
                    tokenCount++
                    val snapshot = synchronized(accumulated) { accumulated.toString() }
                    val countSnapshot = tokenCount
                    _uiState.update {
                        it.copy(generationState = GenerationState.Generating(snapshot, countSnapshot))
                    }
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

            val resultCode = withContext(inferenceDispatcher) {
                runCatching {
                    bridge.generateText(
                        handle = handle,
                        systemPrompt = systemPrompt,
                        userPrompt = trimmed,
                        maxTokens = maxTokens.coerceIn(16, 1024),
                        temperature = temperature.coerceIn(0f, 1.5f),
                        callback = callback
                    )
                }.getOrElse { -99 }
            }

            val tail = utf8Decoder.flush()
            if (tail.isNotEmpty()) {
                synchronized(accumulated) { accumulated.append(tail) }
            }
            val finalOutput = synchronized(accumulated) { accumulated.toString() }

            when {
                resultCode == 0 && !generationCancelled.get() -> {
                    _uiState.update {
                        it.copy(generationState = GenerationState.Completed(finalOutput, latestStats))
                    }
                }
                resultCode == 1 || generationCancelled.get() -> {
                    _uiState.update {
                        it.copy(generationState = GenerationState.Cancelled(finalOutput, latestStats))
                    }
                }
                else -> {
                    val errMsg = withContext(inferenceDispatcher) {
                        bridge.getLastError().ifBlank { "Native inference returned error code $resultCode" }
                    }
                    _uiState.update {
                        it.copy(generationState = GenerationState.Failed(errMsg))
                    }
                }
            }
        }
    }

    fun cancelGeneration() {
        generationCancelled.set(true)
        bridge.cancelGeneration()
    }

    fun unloadModel() {
        activeTaskJob?.cancel()
        activeTaskJob = scope.launch {
            unloadModelInternal()
            _uiState.update {
                it.copy(
                    capability = capabilityProvider(appContext),
                    generationState = GenerationState.Idle
                )
            }
        }
    }

    fun clearStagedFiles() {
        activeTaskJob?.cancel()
        activeTaskJob = scope.launch {
            unloadModelInternal()
            withContext(ioDispatcher) {
                File(appContext.filesDir, DIAGNOSTIC_DIR_NAME).deleteRecursively()
            }
            _uiState.update {
                it.copy(
                    capability = capabilityProvider(appContext),
                    selectedModelPath = null,
                    selectedModelName = null,
                    modelState = ModelLoadState.Unloaded,
                    generationState = GenerationState.Idle
                )
            }
        }
    }

    /**
     * Releases active generation & model weights when leaving the diagnostic screen or under memory pressure.
     */
    fun onDiagnosticScreenExited() {
        generationCancelled.set(true)
        bridge.cancelGeneration()
        activeTaskJob?.cancel()
        scope.launch {
            unloadModelInternal()
        }
    }

    internal fun handleTrimMemory(level: Int) {
        val isSevere = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        val isBackgrounded = level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN

        if (isSevere || isBackgrounded) {
            if (nativeHandle.get() != 0L) {
                generationCancelled.set(true)
                bridge.cancelGeneration()
                scope.launch {
                    unloadModelInternal()
                    _uiState.update {
                        it.copy(
                            capability = capabilityProvider(appContext),
                            memoryPressureNotice = "Unloaded local AI model cleanly to free memory (trim level $level).",
                            generationState = GenerationState.Idle
                        )
                    }
                }
            }
        }
    }

    private suspend fun unloadModelInternal() {
        generationCancelled.set(true)
        bridge.cancelGeneration()
        val handle = nativeHandle.getAndSet(0L)
        if (handle != 0L) {
            withContext(inferenceDispatcher) {
                runCatching { bridge.unloadModel(handle) }
            }
        }
        _uiState.update { it.copy(modelState = ModelLoadState.Unloaded) }
    }

    private fun resolveUriMetadata(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "model.gguf"
        var size = -1L
        runCatching {
            appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        val queried = cursor.getString(nameIdx)
                        if (!queried.isNullOrBlank()) name = queried
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        return name to size
    }

    internal fun parseLoadedModelInfo(
        file: File,
        rawInfo: String,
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
            contextTokens = map["n_ctx"]?.toIntOrNull() ?: nCtx,
            threadCount = map["n_threads"]?.toIntOrNull() ?: nThreads
        )
    }

    fun release() {
        runCatching { appContext.unregisterComponentCallbacks(memoryCallback) }
        onDiagnosticScreenExited()
    }

    companion object {
        private const val DIAGNOSTIC_DIR_NAME = "veyra_ai_diag"
        private const val DEFAULT_COPY_BUFFER_BYTES = 256 * 1024

        @Volatile
        private var instance: GemmaRuntimeManager? = null

        fun getInstance(context: Context): GemmaRuntimeManager {
            return instance ?: synchronized(this) {
                instance ?: GemmaRuntimeManager(context.applicationContext).also { instance = it }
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
