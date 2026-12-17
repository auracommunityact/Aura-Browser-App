package com.example.ai.runtime

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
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
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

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
 * Manages local llama.cpp model lifecycle, background single-thread execution,
 * raw byte-split part reconstruction with SHA-256 verification, memory pressure
 * unloading, and cooperative cancellation for Phase 1 diagnostics.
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

    private val prefs by lazy {
        runCatching { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()
    }

    init {
        runCatching { appContext.registerComponentCallbacks(memoryCallback) }
        val discovered = discoverSavedLocalModelFile()
        val discoveredMmproj = discoverSavedMmprojFile()
        if (discovered != null || discoveredMmproj != null) {
            _uiState.update {
                it.copy(
                    selectedModelPath = discovered?.absolutePath,
                    selectedModelName = discovered?.name,
                    visionProjectorPath = discoveredMmproj?.absolutePath,
                    isInstalledFromDownloadCenter = discovered?.let(::isInsideDownloadCenterDir) == true
                )
            }
        }
    }

    fun refreshDiagnostics() {
        val report = capabilityProvider(appContext)
        val discovered = discoverSavedLocalModelFile()
        val discoveredMmproj = discoverSavedMmprojFile()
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
                },
                selectedModelPath = discovered?.absolutePath,
                selectedModelName = discovered?.name,
                visionProjectorPath = discoveredMmproj?.absolutePath,
                isInstalledFromDownloadCenter = discovered?.let(::isInsideDownloadCenterDir) == true
            )
        }
    }

    /**
     * Registers a verified model downloaded via the VEYRA AI Download Center without
     * loading multi-gigabyte weights into RAM until the user explicitly opens AI Assistant
     * or triggers a diagnostic load.
     */
    fun markInstalledModelAvailable(
        modelFile: File,
        mmprojFile: File?,
        verifiedSha256: String
    ) {
        if (!isCandidateGgufFile(modelFile)) return
        runCatching {
            prefs?.edit()?.apply {
                putString(KEY_LAST_MODEL_PATH, modelFile.absolutePath)
                if (mmprojFile != null && mmprojFile.exists()) {
                    putString(KEY_LAST_MMPROJ_PATH, mmprojFile.absolutePath)
                } else {
                    remove(KEY_LAST_MMPROJ_PATH)
                }
                if (verifiedSha256.isNotBlank()) {
                    putString(KEY_LAST_MODEL_SHA256, verifiedSha256)
                }
                apply()
            }
        }
        val report = capabilityProvider(appContext)
        _uiState.update {
            it.copy(
                capability = report,
                selectedModelPath = modelFile.absolutePath,
                selectedModelName = modelFile.name,
                visionProjectorPath = mmprojFile?.takeIf { f -> f.exists() }?.absolutePath,
                isInstalledFromDownloadCenter = isInsideDownloadCenterDir(modelFile),
                memoryPressureNotice = null
            )
        }
    }

    fun clearInstalledDownloadCenterModel() {
        val currentState = _uiState.value.modelState
        val loadedPath = (currentState as? ModelLoadState.Ready)?.model?.filePath
        val installedRoot = File(appContext.filesDir, AI_INSTALL_DIR_NAME).absolutePath
        if (loadedPath != null && loadedPath.startsWith(installedRoot)) {
            activeTaskJob?.cancel()
            activeTaskJob = scope.launch {
                unloadModelInternal()
            }
        }
        runCatching {
            val savedPath = prefs?.getString(KEY_LAST_MODEL_PATH, null).orEmpty()
            val savedMmproj = prefs?.getString(KEY_LAST_MMPROJ_PATH, null).orEmpty()
            prefs?.edit()?.apply {
                if (savedPath.startsWith(installedRoot)) {
                    remove(KEY_LAST_MODEL_PATH)
                    remove(KEY_LAST_MODEL_SHA256)
                }
                if (savedMmproj.startsWith(installedRoot)) {
                    remove(KEY_LAST_MMPROJ_PATH)
                }
                apply()
            }
        }
        val fallback = discoverSavedLocalModelFile()
        _uiState.update {
            it.copy(
                capability = capabilityProvider(appContext),
                selectedModelPath = fallback?.absolutePath,
                selectedModelName = fallback?.name,
                visionProjectorPath = discoverSavedMmprojFile()?.absolutePath,
                isInstalledFromDownloadCenter = fallback?.let(::isInsideDownloadCenterDir) == true,
                generationState = if (loadedPath?.startsWith(installedRoot) == true) GenerationState.Idle else it.generationState
            )
        }
    }

    fun discoverSavedLocalModelPath(): String? = discoverSavedLocalModelFile()?.absolutePath

    private fun isInsideDownloadCenterDir(file: File): Boolean {
        val aiRoot = runCatching { File(appContext.filesDir, AI_INSTALL_DIR_NAME).canonicalPath }
            .getOrNull() ?: return false
        val target = runCatching { file.canonicalPath }.getOrNull() ?: return false
        return target.startsWith(aiRoot + File.separator)
    }

    private fun discoverSavedMmprojFile(): File? {
        val saved = prefs?.getString(KEY_LAST_MMPROJ_PATH, null)?.trim()
        if (!saved.isNullOrEmpty()) {
            val f = File(saved)
            if (f.exists() && f.isFile && f.canRead() && f.length() >= 1024L) return f
        }
        val mmproj = File(File(File(appContext.filesDir, AI_INSTALL_DIR_NAME), "mmproj"), VeyraModelReleaseManifest.MMPROJ_FILENAME)
        return mmproj.takeIf { it.exists() && it.isFile && it.canRead() && it.length() >= 1024L }
    }

    private fun discoverSavedLocalModelFile(): File? {
        val savedPath = prefs?.getString(KEY_LAST_MODEL_PATH, null)?.trim()
        if (!savedPath.isNullOrEmpty()) {
            val savedFile = File(savedPath)
            if (isCandidateGgufFile(savedFile)) {
                return savedFile
            }
        }
        val aiDir = File(appContext.filesDir, AI_INSTALL_DIR_NAME)
        if (aiDir.exists() && aiDir.isDirectory) {
            val aiCandidates = aiDir.listFiles()?.filter { isCandidateGgufFile(it) }.orEmpty()
            val primary = aiCandidates.firstOrNull {
                it.name.equals(VeyraModelReleaseManifest.BASE_MODEL_FILENAME, ignoreCase = true)
            } ?: aiCandidates.maxByOrNull { it.lastModified() }
            if (primary != null) return primary
        }
        val diagDir = File(appContext.filesDir, DIAGNOSTIC_DIR_NAME)
        if (!diagDir.exists() || !diagDir.isDirectory) return null
        val candidates = diagDir.listFiles()?.filter { isCandidateGgufFile(it) }.orEmpty()
        return candidates.firstOrNull {
            it.name.equals(VeyraModelReleaseManifest.BASE_MODEL_FILENAME, ignoreCase = true)
        } ?: candidates.maxByOrNull { it.lastModified() }
    }

    private fun isCandidateGgufFile(file: File): Boolean {
        val name = file.name.lowercase()
        return file.exists() &&
            file.isFile &&
            file.canRead() &&
            file.length() >= 1024L &&
            name.endsWith(".gguf") &&
            !name.contains("mmproj") &&
            !name.endsWith(".part") &&
            !name.endsWith(".assembling")
    }

    fun loadSavedModelIfPresent(): Boolean {
        val currentState = _uiState.value.modelState
        if (currentState is ModelLoadState.Ready && nativeHandle.get() != 0L) {
            return true
        }
        if (currentState is ModelLoadState.Loading || currentState is ModelLoadState.Staging) {
            return true
        }
        val candidate = discoverSavedLocalModelFile() ?: return false
        loadLocalFile(candidate.absolutePath)
        return true
    }

    fun stageAndLoadFromUri(uri: Uri) {
        stageAndLoadFromUris(listOf(uri))
    }

    fun stageAndLoadFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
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
                            ModelErrorKind.NATIVE_UNAVAILABLE,
                            "Native runtime (libveyra_llama_jni.so) could not load on this device: ${bridge.loadFailureReason ?: "unsupported ABI"}."
                        )
                    )
                }
                return@launch
            }

            if (!report.canAttemptLoad) {
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            insufficientErrorKindForReport(report),
                            report.summaryMessage
                        )
                    )
                }
                return@launch
            }

            val staged = withContext(ioDispatcher) {
                if (uris.size == 1) {
                    copySingleUriToDiagnosticStorage(uris.first(), report.freeAppStorageBytes)
                } else {
                    reconstructSplitPartsToDiagnosticStorage(uris, report.freeAppStorageBytes)
                }
            } ?: return@launch

            loadModelFileInternal(
                file = staged.file,
                sha256 = staged.sha256,
                verificationNote = staged.verificationNote,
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
                            ModelErrorKind.NATIVE_UNAVAILABLE,
                            "Native runtime unavailable: ${bridge.loadFailureReason ?: "unknown error"}"
                        )
                    )
                }
                return@launch
            }

            if (!report.canAttemptLoad) {
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            insufficientErrorKindForReport(report),
                            report.summaryMessage
                        )
                    )
                }
                return@launch
            }

            val file = File(filePath)
            if (!file.exists() || !file.isFile || !file.canRead()) {
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                            "Selected GGUF file '${file.name}' is missing or unreadable."
                        )
                    )
                }
                return@launch
            }

            val validation = withContext(ioDispatcher) {
                validateCompleteLocalGgufFile(file)
            }
            if (validation.errorKind != null) {
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            validation.errorKind,
                            validation.errorMessage ?: "Model validation failed."
                        )
                    )
                }
                return@launch
            }

            loadModelFileInternal(
                file = file,
                sha256 = validation.sha256,
                verificationNote = validation.verificationNote,
                report = report
            )
        }
    }

    private data class StagedModelResult(
        val file: File,
        val sha256: String,
        val verificationNote: String
    )

    internal data class LocalValidationResult(
        val sha256: String = "",
        val verificationNote: String = "",
        val errorKind: ModelErrorKind? = null,
        val errorMessage: String? = null
    )

    internal fun validateCompleteLocalGgufFile(file: File): LocalValidationResult {
        val exactName = validateExactFileName(file.name)
            ?: return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "Invalid filename '${file.name}'."
            )

        val splitMatch = SPLIT_PART_REGEX.matchEntire(exactName)
        if (splitMatch != null) {
            return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "'$exactName' is a raw byte-split chunk, not a complete GGUF model. Reconstruct '${splitMatch.groupValues[1]}.gguf' or select all split parts together."
            )
        }

        if (!exactName.lowercase().endsWith(".gguf")) {
            return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "Unsupported file '$exactName'. Select a complete .gguf model file or select all split .part-00 / .part-01 chunks together."
            )
        }

        if (exactName.equals(VeyraModelReleaseManifest.MMPROJ_FILENAME, ignoreCase = true) ||
            exactName.lowercase().contains("mmproj")
        ) {
            return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "'$exactName' is a vision projector (mmproj), not the Gemma 4 text LLM weights."
            )
        }

        if (file.length() < 1024L) {
            return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "'$exactName' is empty or truncated (${file.length()} bytes)."
            )
        }

        val header = ByteArray(4)
        val headerRead = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(-1)
        if (headerRead < 4 || !hasGgufMagic(header)) {
            return LocalValidationResult(
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "'$exactName' does not start with a valid GGUF header (found ${header.joinToString("") { "%02x".format(it) }})."
            )
        }

        val sha256 = runCatching { computeFileSha256(file) }.getOrElse {
            return LocalValidationResult(
                errorKind = ModelErrorKind.STAGING_FAILED,
                errorMessage = "Failed computing SHA-256 for '$exactName': ${it.message}"
            )
        }

        return verifySingleModelDigest(exactName, sha256)
    }

    private fun verifySingleModelDigest(fileName: String, sha256: String): LocalValidationResult {
        if (sha256.equals(VeyraModelReleaseManifest.MMPROJ_SHA256, ignoreCase = true)) {
            return LocalValidationResult(
                sha256 = sha256,
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "File SHA-256 matches the vision projector (${VeyraModelReleaseManifest.MMPROJ_FILENAME}), not the Gemma 4 LLM weights."
            )
        }

        if (sha256.equals(VeyraModelReleaseManifest.PART_00_SHA256, ignoreCase = true)) {
            return LocalValidationResult(
                sha256 = sha256,
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "File SHA-256 matches incomplete chunk '${VeyraModelReleaseManifest.PART_00_FILENAME}'. Reconstruct with '${VeyraModelReleaseManifest.PART_01_FILENAME}' before loading."
            )
        }

        val expectedForExactName = VeyraModelReleaseManifest.KNOWN_FULL_MODEL_SHA256[fileName]
        if (expectedForExactName != null && !sha256.equals(expectedForExactName, ignoreCase = true)) {
            return LocalValidationResult(
                sha256 = sha256,
                errorKind = ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                errorMessage = "SHA-256 mismatch for '$fileName'. Expected $expectedForExactName, got $sha256. Re-verify or re-reconstruct the file."
            )
        }

        val note = if (sha256.equals(VeyraModelReleaseManifest.BASE_MODEL_SHA256, ignoreCase = true)) {
            "SHA-256 verified against VEYRA Gemma 4 E2B Q4_0 release ($sha256)"
        } else {
            "SHA-256 computed: $sha256 (custom local GGUF)"
        }
        return LocalValidationResult(sha256 = sha256, verificationNote = note)
    }

    private suspend fun copySingleUriToDiagnosticStorage(uri: Uri, freeBytes: Long): StagedModelResult? {
        val resolver = appContext.contentResolver
        val (rawName, declaredSize) = resolveUriMetadata(uri)
        val exactName = validateExactFileName(rawName) ?: run {
            _uiState.update {
                it.copy(
                    modelState = ModelLoadState.Error(
                        ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                        "Unsafe or invalid filename '$rawName'."
                    )
                )
            }
            return null
        }

        val splitMatch = SPLIT_PART_REGEX.matchEntire(exactName)
        if (splitMatch != null) {
            _uiState.update {
                it.copy(
                    modelState = ModelLoadState.Error(
                        ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                        "'$exactName' is a raw byte-split chunk. Select ALL chunks (${splitMatch.groupValues[1]}.part-00 and .part-01) together, or select the already reconstructed .gguf file."
                    )
                )
            }
            return null
        }

        if (!exactName.lowercase().endsWith(".gguf")) {
            _uiState.update {
                it.copy(
                    modelState = ModelLoadState.Error(
                        ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                        "Unsupported file '$exactName'. Select a valid .gguf model file or select all split .part-00 / .part-01 chunks."
                    )
                )
            }
            return null
        }

        if (exactName.equals(VeyraModelReleaseManifest.MMPROJ_FILENAME, ignoreCase = true) ||
            exactName.lowercase().contains("mmproj")
        ) {
            _uiState.update {
                it.copy(
                    modelState = ModelLoadState.Error(
                        ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                        "'$exactName' is the vision projector (mmproj), not the Gemma 4 LLM weights."
                    )
                )
            }
            return null
        }

        if (declaredSize > 0L && freeBytes > 0L && declaredSize + STORAGE_HEADROOM_BYTES > freeBytes) {
            _uiState.update {
                it.copy(
                    modelState = ModelLoadState.Error(
                        ModelErrorKind.STAGING_FAILED,
                        "Insufficient app storage to stage $exactName (${DeviceCapabilityChecker.formatGiB(declaredSize)} needed, ${DeviceCapabilityChecker.formatGiB(freeBytes)} free)."
                    )
                )
            }
            return null
        }

        val diagDir = File(appContext.filesDir, DIAGNOSTIC_DIR_NAME).apply { mkdirs() }
        diagDir.listFiles()?.forEach { old -> old.delete() }
        val tempFile = File(diagDir, "$exactName.part")
        val finalFile = File(diagDir, exactName)

        return try {
            _uiState.update {
                it.copy(
                    selectedModelName = exactName,
                    modelState = ModelLoadState.Staging(exactName, 0L, declaredSize)
                )
            }

            val input = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Unable to open selected file stream.")

            val fullDigest = MessageDigest.getInstance("SHA-256")
            val header = ByteArray(4)
            var headerFilled = 0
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
                        if (headerFilled < 4) {
                            val toCopy = minOf(4 - headerFilled, read)
                            System.arraycopy(buffer, 0, header, headerFilled, toCopy)
                            headerFilled += toCopy
                        }
                        dst.write(buffer, 0, read)
                        fullDigest.update(buffer, 0, read)
                        copied += read
                        val now = System.currentTimeMillis()
                        if (now - lastUiEmit >= 120L) {
                            lastUiEmit = now
                            _uiState.update {
                                it.copy(modelState = ModelLoadState.Staging(exactName, copied, declaredSize))
                            }
                        }
                    }
                    dst.fd.sync()
                }
            }

            if (tempFile.length() < 1024L || headerFilled < 4 || !hasGgufMagic(header)) {
                tempFile.delete()
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                            "Selected file '$exactName' is empty, truncated, or missing GGUF header magic."
                        )
                    )
                }
                return null
            }

            val sha256 = fullDigest.digest().toHexLower()
            val digestCheck = verifySingleModelDigest(exactName, sha256)
            if (digestCheck.errorKind != null) {
                tempFile.delete()
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            digestCheck.errorKind,
                            digestCheck.errorMessage ?: "SHA-256 validation failed."
                        )
                    )
                }
                return null
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.delete()
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            ModelErrorKind.STAGING_FAILED,
                            "Failed finalizing staged GGUF file."
                        )
                    )
                }
                return null
            }

            _uiState.update {
                it.copy(
                    selectedModelPath = finalFile.absolutePath,
                    selectedModelName = exactName
                )
            }
            StagedModelResult(finalFile, sha256, digestCheck.verificationNote)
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
                        ModelErrorKind.STAGING_FAILED,
                        "Failed staging GGUF file: ${t.message ?: t.javaClass.simpleName}"
                    )
                )
            }
            null
        }
    }

    /**
     * Reconstructs ordered raw byte-split chunks (e.g. gemma-4-E2B_q4_0-it.part-00 + .part-01)
     * into exact <prefix>.gguf while computing per-part AND full-file SHA-256 digests.
     */
    private suspend fun reconstructSplitPartsToDiagnosticStorage(
        uris: List<Uri>,
        freeBytes: Long
    ): StagedModelResult? {
        val parts = mutableListOf<SplitPartEntry>()
        for (uri in uris) {
            val (rawName, size) = resolveUriMetadata(uri)
            val exactName = validateExactFileName(rawName)
            val match = exactName?.let { SPLIT_PART_REGEX.matchEntire(it) }
            if (exactName == null || match == null) {
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                            "Multi-file selection expects matching split chunks named '<model>.part-00', '<model>.part-01', ... (unexpected file: '$rawName')."
                        )
                    )
                }
                return null
            }
            val basePrefix = match.groupValues[1]
            val idx = match.groupValues[2].toIntOrNull() ?: -1
            if (idx < 0) {
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                            "Invalid split part index in '$exactName'."
                        )
                    )
                }
                return null
            }
            parts.add(SplitPartEntry(uri, exactName, size, basePrefix, idx))
        }

        val distinctPrefixes = parts.map { it.basePrefix }.distinct()
        if (distinctPrefixes.size != 1) {
            _uiState.update {
                it.copy(
                    modelState = ModelLoadState.Error(
                        ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                        "Selected split parts belong to different models: ${distinctPrefixes.joinToString()}."
                    )
                )
            }
            return null
        }

        val sortedParts = parts.sortedBy { it.partIndex }
        for (expectedIdx in sortedParts.indices) {
            if (sortedParts[expectedIdx].partIndex != expectedIdx) {
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                            "Missing or duplicate split part: expected index ${expectedIdx.toString().padStart(2, '0')}, found ${sortedParts.map { p -> p.fileName }.joinToString()}."
                        )
                    )
                }
                return null
            }
        }

        val targetFileName = "${distinctPrefixes.first()}.gguf"
        val declaredTotal = if (sortedParts.all { it.declaredSize > 0L }) {
            sortedParts.sumOf { it.declaredSize }
        } else {
            -1L
        }

        if (declaredTotal > 0L && freeBytes > 0L && declaredTotal + STORAGE_HEADROOM_BYTES > freeBytes) {
            _uiState.update {
                it.copy(
                    modelState = ModelLoadState.Error(
                        ModelErrorKind.STAGING_FAILED,
                        "Insufficient app storage to reconstruct $targetFileName (${DeviceCapabilityChecker.formatGiB(declaredTotal)} needed, ${DeviceCapabilityChecker.formatGiB(freeBytes)} free)."
                    )
                )
            }
            return null
        }

        val diagDir = File(appContext.filesDir, DIAGNOSTIC_DIR_NAME).apply { mkdirs() }
        diagDir.listFiles()?.forEach { old -> old.delete() }
        val tempFile = File(diagDir, "$targetFileName.assembling")
        val finalFile = File(diagDir, targetFileName)

        return try {
            val overallDigest = MessageDigest.getInstance("SHA-256")
            val header = ByteArray(4)
            var headerFilled = 0
            var totalCopied = 0L
            var lastUiEmit = 0L

            FileOutputStream(tempFile).use { dst ->
                val buffer = ByteArray(DEFAULT_COPY_BUFFER_BYTES)
                for (part in sortedParts) {
                    val partDigest = MessageDigest.getInstance("SHA-256")
                    val input = appContext.contentResolver.openInputStream(part.uri)
                        ?: throw IllegalStateException("Unable to open stream for '${part.fileName}'.")

                    input.use { src ->
                        while (true) {
                            if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
                                throw kotlinx.coroutines.CancellationException("Reconstruction cancelled")
                            }
                            val read = src.read(buffer)
                            if (read < 0) break
                            if (headerFilled < 4) {
                                val toCopy = minOf(4 - headerFilled, read)
                                System.arraycopy(buffer, 0, header, headerFilled, toCopy)
                                headerFilled += toCopy
                            }
                            dst.write(buffer, 0, read)
                            partDigest.update(buffer, 0, read)
                            overallDigest.update(buffer, 0, read)
                            totalCopied += read
                            val now = System.currentTimeMillis()
                            if (now - lastUiEmit >= 120L) {
                                lastUiEmit = now
                                _uiState.update {
                                    it.copy(
                                        modelState = ModelLoadState.Staging(
                                            "Reconstructing ${part.fileName} -> $targetFileName",
                                            totalCopied,
                                            declaredTotal
                                        )
                                    )
                                }
                            }
                        }
                    }

                    val actualPartSha = partDigest.digest().toHexLower()
                    val expectedPartSha = VeyraModelReleaseManifest.KNOWN_PART_SHA256[part.fileName]
                    if (expectedPartSha != null && !actualPartSha.equals(expectedPartSha, ignoreCase = true)) {
                        throw IllegalStateException(
                            "SHA-256 mismatch for '${part.fileName}'. Expected $expectedPartSha, got $actualPartSha."
                        )
                    }
                }
                dst.fd.sync()
            }

            if (headerFilled < 4 || !hasGgufMagic(header)) {
                tempFile.delete()
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                            "Reconstructed '$targetFileName' does not start with valid GGUF header magic."
                        )
                    )
                }
                return null
            }

            val finalSha = overallDigest.digest().toHexLower()
            val expectedFinalSha = VeyraModelReleaseManifest.KNOWN_FULL_MODEL_SHA256[targetFileName]
            if (expectedFinalSha != null && !finalSha.equals(expectedFinalSha, ignoreCase = true)) {
                tempFile.delete()
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                            "Reconstructed '$targetFileName' failed SHA-256 verification. Expected $expectedFinalSha, got $finalSha. Make sure all release parts (part-00 & part-01) were selected."
                        )
                    )
                }
                return null
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.delete()
                _uiState.update {
                    it.copy(
                        modelState = ModelLoadState.Error(
                            ModelErrorKind.STAGING_FAILED,
                            "Failed renaming reconstructed model to '$targetFileName'."
                        )
                    )
                }
                return null
            }

            _uiState.update {
                it.copy(
                    selectedModelPath = finalFile.absolutePath,
                    selectedModelName = targetFileName
                )
            }
            val note = if (finalSha.equals(VeyraModelReleaseManifest.BASE_MODEL_SHA256, ignoreCase = true)) {
                "Reconstructed ${sortedParts.size} parts & SHA-256 verified ($finalSha)"
            } else {
                "Reconstructed ${sortedParts.size} parts • SHA-256: $finalSha"
            }
            StagedModelResult(finalFile, finalSha, note)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            tempFile.delete()
            _uiState.update { it.copy(modelState = ModelLoadState.Unloaded) }
            null
        } catch (t: Throwable) {
            tempFile.delete()
            finalFile.delete()
            val kind = if (t.message?.contains("SHA-256 mismatch") == true) {
                ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL
            } else {
                ModelErrorKind.STAGING_FAILED
            }
            _uiState.update {
                it.copy(
                    modelState = ModelLoadState.Error(
                        kind,
                        t.message ?: "Failed reconstructing split model parts."
                    )
                )
            }
            null
        }
    }

    private suspend fun loadModelFileInternal(
        file: File,
        sha256: String,
        verificationNote: String,
        report: DeviceCapabilityReport
    ) {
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

        loadOutcome.onSuccess { metadata ->
            runCatching {
                prefs?.edit()?.putString(KEY_LAST_MODEL_PATH, metadata.filePath)?.apply()
            }
            _uiState.update {
                it.copy(
                    capability = capabilityProvider(appContext),
                    selectedModelPath = metadata.filePath,
                    selectedModelName = metadata.fileName,
                    modelState = ModelLoadState.Ready(metadata)
                )
            }
        }.onFailure { err ->
            val msg = err.message ?: "Failed loading model into llama.cpp"
            val kind = classifyNativeLoadErrorKind(msg)
            Log.e(LOG_TAG, "Model load failure [$kind]: $msg")
            _uiState.update {
                it.copy(
                    capability = capabilityProvider(appContext),
                    modelState = ModelLoadState.Error(kind, msg.removePrefix("[OOM]").trim())
                )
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

    private fun insufficientErrorKindForReport(report: DeviceCapabilityReport): ModelErrorKind {
        return when (report.level) {
            CompatibilityLevel.INCOMPATIBLE_ABI -> ModelErrorKind.NATIVE_UNAVAILABLE
            CompatibilityLevel.INCOMPATIBLE_LOW_RAM -> ModelErrorKind.INSUFFICIENT_MEMORY
            CompatibilityLevel.SUPPORTED,
            CompatibilityLevel.CAUTION_MEMORY_TIGHT -> ModelErrorKind.MODEL_LOAD_FAILED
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
            val responseFilter = ReasoningResponseFilter()
            var tokenCount = 0
            var latestStats = InferenceStats(0, 0, 0L, 0L)

            val callback = object : TokenStreamCallback {
                override fun onTokenBytes(bytes: ByteArray) {
                    val textChunk = utf8Decoder.append(bytes)
                    val visibleSnapshot = if (textChunk.isNotEmpty()) {
                        responseFilter.appendChunk(textChunk)
                    } else {
                        responseFilter.currentVisibleText()
                    }
                    tokenCount++
                    val countSnapshot = tokenCount
                    _uiState.update {
                        it.copy(generationState = GenerationState.Generating(visibleSnapshot, countSnapshot))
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
                responseFilter.appendChunk(tail)
            }
            val finalOutput = responseFilter.finalizeOutput()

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

    data class AssistantGenerationResult(
        val outputText: String,
        val stats: InferenceStats,
        val wasCancelled: Boolean,
        val errorMessage: String? = null,
        val rawOutputText: String = outputText
    )

    /**
     * Suspends through a single on-device llama.cpp turn for the Phase 2 AI Assistant while
     * reusing the active loaded model handle and honoring cooperative cancellation.
     */
    suspend fun runAssistantGeneration(
        userPrompt: String,
        systemPrompt: String,
        maxTokens: Int = 384,
        temperature: Float = 0.25f,
        imagePayload: RgbImagePayload? = null,
        onStreamingText: (String, Int) -> Unit
    ): AssistantGenerationResult {
        val trimmed = userPrompt.trim()
        if (trimmed.isEmpty()) {
            val msg = "Enter a message first."
            _uiState.update { it.copy(generationState = GenerationState.Failed(msg)) }
            return AssistantGenerationResult("", InferenceStats(0, 0, 0L, 0L), false, msg)
        }

        val handle = nativeHandle.get()
        if (handle == 0L || _uiState.value.modelState !is ModelLoadState.Ready) {
            val msg = "Load the local Gemma 4 GGUF model before sending a message."
            _uiState.update { it.copy(generationState = GenerationState.Failed(msg)) }
            return AssistantGenerationResult("", InferenceStats(0, 0, 0L, 0L), false, msg)
        }

        if (_uiState.value.generationState is GenerationState.Generating) {
            val msg = "Another local AI response is already generating."
            return AssistantGenerationResult("", InferenceStats(0, 0, 0L, 0L), false, msg)
        }

        var resolvedMmprojPath: String? = null
        var keepMmprojLoaded = false
        if (imagePayload != null) {
            val mmproj = _uiState.value.visionProjectorPath
                ?.let { File(it) }
                ?.takeIf { it.isFile && it.length() > 4L }
                ?: discoverSavedMmprojFile()
            if (mmproj == null) {
                val msg = "Gemma 4 vision projector (gemma-4-E2B-it-mmproj.gguf) is not installed yet. Download it in VEYRA AI Download Center to analyze images."
                _uiState.update { it.copy(generationState = GenerationState.Failed(msg)) }
                return AssistantGenerationResult("", InferenceStats(0, 0, 0L, 0L), false, msg)
            }
            resolvedMmprojPath = mmproj.absolutePath
            val cap = capabilityProvider(appContext)
            keepMmprojLoaded = !cap.isLowMemorySystemState && cap.availableRamBytes >= 3_758_096_384L
        }

        generationCancelled.set(false)
        _uiState.update { it.copy(generationState = GenerationState.Generating("", 0)) }

        val utf8Decoder = IncrementalUtf8Decoder()
        val rawAccumulated = StringBuilder()
        val responseFilter = ReasoningResponseFilter()
        var tokenCount = 0
        var latestStats = InferenceStats(0, 0, 0L, 0L)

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
                _uiState.update {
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

        val resultCode = withContext(inferenceDispatcher) {
            runCatching {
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
        }

        val tail = utf8Decoder.flush()
        if (tail.isNotEmpty()) {
            synchronized(rawAccumulated) { rawAccumulated.append(tail) }
            responseFilter.appendChunk(tail)
        }
        val rawOutput = synchronized(rawAccumulated) { rawAccumulated.toString() }
        val finalOutput = responseFilter.finalizeOutput()

        return when {
            resultCode == 0 && !generationCancelled.get() -> {
                _uiState.update {
                    it.copy(generationState = GenerationState.Completed(finalOutput, latestStats))
                }
                AssistantGenerationResult(
                    outputText = finalOutput,
                    stats = latestStats,
                    wasCancelled = false,
                    rawOutputText = rawOutput
                )
            }
            resultCode == 1 || generationCancelled.get() -> {
                _uiState.update {
                    it.copy(generationState = GenerationState.Cancelled(finalOutput, latestStats))
                }
                AssistantGenerationResult(
                    outputText = finalOutput,
                    stats = latestStats,
                    wasCancelled = true,
                    rawOutputText = rawOutput
                )
            }
            else -> {
                val errMsg = withContext(inferenceDispatcher) {
                    bridge.getLastError().ifBlank { "Native inference returned error code $resultCode" }
                }
                _uiState.update {
                    it.copy(generationState = GenerationState.Failed(errMsg))
                }
                AssistantGenerationResult(
                    outputText = finalOutput,
                    stats = latestStats,
                    wasCancelled = false,
                    errorMessage = errMsg,
                    rawOutputText = rawOutput
                )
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
                runCatching { prefs?.edit()?.remove(KEY_LAST_MODEL_PATH)?.apply() }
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

    fun unloadVisionProjector() {
        val handle = nativeHandle.get()
        if (handle != 0L) {
            scope.launch(inferenceDispatcher) {
                runCatching { bridge.unloadVisionProjector(handle) }
            }
        }
    }

    internal fun handleTrimMemory(level: Int) {
        val isSevere = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        val isBackgrounded = level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        val isModerate = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE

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
        } else if (isModerate) {
            unloadVisionProjector()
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

    fun release() {
        runCatching { appContext.unregisterComponentCallbacks(memoryCallback) }
        onDiagnosticScreenExited()
    }

    companion object {
        private const val LOG_TAG = "GemmaRuntimeManager"
        private const val PREFS_NAME = "veyra_local_ai_prefs"
        private const val KEY_LAST_MODEL_PATH = "last_verified_gguf_path"
        private const val KEY_LAST_MMPROJ_PATH = "last_verified_mmproj_path"
        private const val KEY_LAST_MODEL_SHA256 = "last_verified_gguf_sha256"
        private const val DIAGNOSTIC_DIR_NAME = "veyra_ai_diag"
        private const val AI_INSTALL_DIR_NAME = "veyra_ai"
        private const val DEFAULT_COPY_BUFFER_BYTES = 256 * 1024
        private const val STORAGE_HEADROOM_BYTES = 128L * 1024L * 1024L
        private val SPLIT_PART_REGEX = Regex("^(.+)\\.part-(\\d{2,})$", RegexOption.IGNORE_CASE)

        internal fun validateExactFileName(rawName: String): String? {
            val base = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
            if (base.isEmpty() || base == "." || base == ".." || base.contains("..")) return null
            if (base.any { it.code < 32 }) return null
            return base
        }

        internal fun hasGgufMagic(bytes: ByteArray): Boolean {
            return bytes.size >= 4 &&
                bytes[0] == 'G'.code.toByte() &&
                bytes[1] == 'G'.code.toByte() &&
                bytes[2] == 'U'.code.toByte() &&
                bytes[3] == 'F'.code.toByte()
        }

        internal fun computeFileSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(DEFAULT_COPY_BUFFER_BYTES)
            FileInputStream(file).use { src ->
                while (true) {
                    val read = src.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().toHexLower()
        }

        private fun ByteArray.toHexLower(): String {
            val hex = StringBuilder(size * 2)
            for (b in this) {
                hex.append("%02x".format(b.toInt() and 0xff))
            }
            return hex.toString()
        }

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
