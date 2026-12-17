package com.example.ai.runtime

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.util.Log
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.VeyraLlamaNative
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.Executors

/**
 * Process-scoped persistent AI manager owned at [Application] level.
 *
 * Ensures Google Gemma 4 E2B initializes only once per application process and stays resident in
 * memory across Activity recreation, Compose navigation, and screen changes until explicit user
 * unload, genuine critical OS memory pressure, or process termination.
 */
class VeyraAIManager internal constructor(
    context: Context,
    private val bridge: LlamaNativeBridge = VeyraLlamaNative,
    private val capabilityProvider: (Context) -> DeviceCapabilityReport = { DeviceCapabilityChecker.inspect(it) },
    private val inferenceDispatcher: CoroutineDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "VeyraLlamaWorker").apply { isDaemon = true }
    }.asCoroutineDispatcher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val registerSystemMemoryCallbacks: Boolean = true
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val lifecycleOperationMutex = Mutex()
    private var activeTaskJob: Job? = null

    val modelRepository = AIModelRepository(appContext, ioDispatcher)

    private lateinit var internalStateManager: AIStateManager
    val stateManager: AIStateManager get() = internalStateManager

    val inferenceQueue = AIInferenceQueue(
        nativeDispatcher = inferenceDispatcher,
        onQueueDepthChanged = { depth ->
            if (::internalStateManager.isInitialized) {
                internalStateManager.onQueueDepthChanged(depth)
            }
        }
    )

    val modelRuntime: AIModelRuntime

    val lifecycleState: StateFlow<AIRuntimeLifecycleState>
    val diagnostics: StateFlow<AIRuntimeDiagnostics>
    val uiState: StateFlow<Phase1RuntimeUiState>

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
        val discovered = modelRepository.discoverSavedLocalModelFile()
        val discoveredMmproj = modelRepository.discoverSavedMmprojFile()
        val initialReport = capabilityProvider(appContext)
        val initialUiState = Phase1RuntimeUiState(
            capability = initialReport,
            nativeLibraryLoaded = bridge.isLibraryLoaded,
            nativeRuntimeInfo = if (bridge.isLibraryLoaded) {
                runCatching {
                    bridge.initBackend()
                    bridge.getRuntimeInfo()
                }.getOrElse { "Runtime info unavailable: ${it.message}" }
            } else {
                "Native library unavailable: ${bridge.loadFailureReason ?: "Unsupported ABI/environment"}"
            },
            selectedModelPath = discovered?.absolutePath,
            selectedModelName = discovered?.name,
            visionProjectorPath = discoveredMmproj?.absolutePath,
            isInstalledFromDownloadCenter = discovered?.let(modelRepository::isInsideDownloadCenterDir) == true
        )
        internalStateManager = AIStateManager(initialUiState)
        lifecycleState = internalStateManager.lifecycleState
        diagnostics = internalStateManager.diagnostics
        uiState = internalStateManager.uiState

        modelRuntime = AIModelRuntime(
            context = appContext,
            bridge = bridge,
            capabilityProvider = capabilityProvider,
            stateManager = internalStateManager,
            inferenceQueue = inferenceQueue
        )

        if (registerSystemMemoryCallbacks) {
            runCatching { appContext.registerComponentCallbacks(memoryCallback) }
        }
    }

    fun isModelLoaded(): Boolean = modelRuntime.isModelReady()

    fun refreshDiagnostics() {
        val report = capabilityProvider(appContext)
        val discovered = modelRepository.discoverSavedLocalModelFile()
        val discoveredMmproj = modelRepository.discoverSavedMmprojFile()
        internalStateManager.updateUiState {
            it.copy(
                capability = report,
                nativeLibraryLoaded = bridge.isLibraryLoaded,
                nativeRuntimeInfo = modelRuntime.readRuntimeInfo(),
                selectedModelPath = discovered?.absolutePath,
                selectedModelName = discovered?.name,
                visionProjectorPath = discoveredMmproj?.absolutePath,
                isInstalledFromDownloadCenter = discovered?.let(modelRepository::isInsideDownloadCenterDir) == true
            )
        }
        internalStateManager.refreshMemoryMetrics()
    }

    /**
     * Called when an AI interface attaches/reopens. If the model is already resident in memory,
     * increments the reuse counter and refreshes diagnostics without triggering a reload.
     */
    fun onAiScreenOpened(): AIRuntimeLifecycleState {
        if (modelRuntime.isModelReady()) {
            internalStateManager.recordModelReuse("AI screen opened with resident model")
        }
        refreshDiagnostics()
        return lifecycleState.value
    }

    /**
     * Idempotent one-time loader: initializes the model once per process if a verified model
     * is present on device, or immediately reuses the already-loaded native model and context.
     */
    fun ensureModelLoadedOnce(): Boolean {
        if (modelRuntime.isModelReady()) {
            internalStateManager.recordModelReuse("ensureModelLoadedOnce reuse")
            return true
        }
        val currentState = uiState.value.modelState
        if (currentState is ModelLoadState.Loading || currentState is ModelLoadState.Staging) {
            return true
        }
        val candidate = modelRepository.discoverSavedLocalModelFile() ?: return false
        loadLocalFile(candidate.absolutePath)
        return true
    }

    /**
     * Suspend variant of [ensureModelLoadedOnce] that serializes concurrent initialization calls
     * cleanly and guarantees at most one native load for the active process.
     */
    suspend fun ensureModelLoadedOnceSuspending(): Boolean {
        if (modelRuntime.isModelReady()) {
            internalStateManager.recordModelReuse("Suspending check reused resident model")
            return true
        }
        return lifecycleOperationMutex.withLock {
            if (modelRuntime.isModelReady()) {
                internalStateManager.recordModelReuse("Coalesced concurrent initialization request")
                return@withLock true
            }
            val candidate = modelRepository.discoverSavedLocalModelFile() ?: return@withLock false
            loadLocalFileInternal(candidate.absolutePath)
            modelRuntime.isModelReady()
        }
    }

    fun markInstalledModelAvailable(
        modelFile: File,
        mmprojFile: File?,
        verifiedSha256: String
    ) {
        if (!modelRepository.markInstalledModelAvailable(modelFile, mmprojFile, verifiedSha256)) return
        val report = capabilityProvider(appContext)
        internalStateManager.updateUiState {
            it.copy(
                capability = report,
                selectedModelPath = modelFile.absolutePath,
                selectedModelName = modelFile.name,
                visionProjectorPath = mmprojFile?.takeIf { f -> f.exists() }?.absolutePath,
                isInstalledFromDownloadCenter = modelRepository.isInsideDownloadCenterDir(modelFile),
                memoryPressureNotice = null
            )
        }
    }

    fun clearInstalledDownloadCenterModel() {
        val currentState = uiState.value.modelState
        val loadedPath = (currentState as? ModelLoadState.Ready)?.model?.filePath
        val installedRoot = modelRepository.getDownloadCenterRootPath()
        if (loadedPath != null && loadedPath.startsWith(installedRoot)) {
            activeTaskJob?.cancel()
            activeTaskJob = scope.launch {
                lifecycleOperationMutex.withLock {
                    modelRuntime.unloadModelOnWorker("Installed Download Center model deleted")
                }
            }
        }
        modelRepository.clearDownloadCenterPrefs(installedRoot)
        val fallback = modelRepository.discoverSavedLocalModelFile()
        internalStateManager.updateUiState {
            it.copy(
                capability = capabilityProvider(appContext),
                selectedModelPath = fallback?.absolutePath,
                selectedModelName = fallback?.name,
                visionProjectorPath = modelRepository.discoverSavedMmprojFile()?.absolutePath,
                isInstalledFromDownloadCenter = fallback?.let(modelRepository::isInsideDownloadCenterDir) == true,
                generationState = if (loadedPath?.startsWith(installedRoot) == true) GenerationState.Idle else it.generationState
            )
        }
    }

    fun discoverSavedLocalModelPath(): String? = modelRepository.discoverSavedLocalModelFile()?.absolutePath

    fun stageAndLoadFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        activeTaskJob?.cancel()
        activeTaskJob = scope.launch {
            lifecycleOperationMutex.withLock {
                val report = capabilityProvider(appContext)
                internalStateManager.updateUiState {
                    it.copy(
                        capability = report,
                        generationState = GenerationState.Idle,
                        memoryPressureNotice = null
                    )
                }

                if (!bridge.isLibraryLoaded) {
                    internalStateManager.updateUiState {
                        it.copy(
                            modelState = ModelLoadState.Error(
                                ModelErrorKind.NATIVE_UNAVAILABLE,
                                "Native runtime (libveyra_llama_jni.so) could not load on this device: ${bridge.loadFailureReason ?: "unsupported ABI"}."
                            )
                        )
                    }
                    return@withLock
                }

                if (!report.canAttemptLoad) {
                    internalStateManager.updateUiState {
                        it.copy(
                            modelState = ModelLoadState.Error(
                                insufficientErrorKindForReport(report),
                                report.summaryMessage
                            )
                        )
                    }
                    return@withLock
                }

                val stagingOutcome = modelRepository.stageUrisToDiagnosticStorage(
                    uris = uris,
                    freeBytes = report.freeAppStorageBytes
                ) { fileName, copied, total ->
                    internalStateManager.updateUiState {
                        it.copy(
                            selectedModelName = fileName,
                            modelState = ModelLoadState.Staging(fileName, copied, total)
                        )
                    }
                }

                when (stagingOutcome) {
                    is AIModelRepository.StagingOutcome.Success -> {
                        val staged = stagingOutcome.result
                        internalStateManager.updateUiState {
                            it.copy(
                                selectedModelPath = staged.file.absolutePath,
                                selectedModelName = staged.file.name
                            )
                        }
                        modelRuntime.loadModelExclusive(
                            file = staged.file,
                            sha256 = staged.sha256,
                            verificationNote = staged.verificationNote,
                            report = capabilityProvider(appContext),
                            savePathCallback = modelRepository::saveLastModelPath
                        )
                    }
                    is AIModelRepository.StagingOutcome.Failure -> {
                        internalStateManager.updateUiState {
                            it.copy(
                                modelState = ModelLoadState.Error(
                                    stagingOutcome.kind,
                                    stagingOutcome.message
                                )
                            )
                        }
                    }
                    AIModelRepository.StagingOutcome.Cancelled -> {
                        if (!modelRuntime.isModelReady()) {
                            internalStateManager.updateUiState { it.copy(modelState = ModelLoadState.Unloaded) }
                        }
                    }
                }
            }
        }
    }

    fun loadLocalFile(filePath: String) {
        if (modelRuntime.isSameModelResident(filePath)) {
            internalStateManager.recordModelReuse("loadLocalFile reused already-resident model")
            return
        }
        activeTaskJob?.cancel()
        activeTaskJob = scope.launch {
            lifecycleOperationMutex.withLock {
                loadLocalFileInternal(filePath)
            }
        }
    }

    private suspend fun loadLocalFileInternal(filePath: String) {
        if (modelRuntime.isSameModelResident(filePath)) {
            internalStateManager.recordModelReuse("Reused resident model inside lock")
            return
        }

        val report = capabilityProvider(appContext)
        internalStateManager.updateUiState {
            it.copy(
                capability = report,
                generationState = GenerationState.Idle,
                memoryPressureNotice = null
            )
        }

        if (!bridge.isLibraryLoaded) {
            modelRuntime.unloadModelOnWorker("Native library unavailable")
            internalStateManager.updateUiState {
                it.copy(
                    modelState = ModelLoadState.Error(
                        ModelErrorKind.NATIVE_UNAVAILABLE,
                        "Native runtime unavailable: ${bridge.loadFailureReason ?: "unknown error"}"
                    )
                )
            }
            return
        }

        if (!report.canAttemptLoad) {
            modelRuntime.unloadModelOnWorker("Insufficient device capability")
            internalStateManager.updateUiState {
                it.copy(
                    modelState = ModelLoadState.Error(
                        insufficientErrorKindForReport(report),
                        report.summaryMessage
                    )
                )
            }
            return
        }

        val file = File(filePath)
        if (!file.exists() || !file.isFile || !file.canRead()) {
            internalStateManager.updateUiState {
                it.copy(
                    modelState = ModelLoadState.Error(
                        ModelErrorKind.INVALID_OR_INCOMPLETE_MODEL,
                        "Selected GGUF file '${file.name}' is missing or unreadable."
                    )
                )
            }
            return
        }

        val validation = modelRepository.validateLocalGgufFile(file)
        if (validation.errorKind != null) {
            internalStateManager.updateUiState {
                it.copy(
                    modelState = ModelLoadState.Error(
                        validation.errorKind,
                        validation.errorMessage ?: "Model validation failed."
                    )
                )
            }
            return
        }

        modelRuntime.loadModelExclusive(
            file = file,
            sha256 = validation.sha256,
            verificationNote = validation.verificationNote,
            report = report,
            savePathCallback = modelRepository::saveLastModelPath
        )
    }

    fun generateText(
        userPrompt: String,
        systemPrompt: String = "You are VEYRA AI running offline on Android. Answer concisely and accurately.",
        maxTokens: Int = 256,
        temperature: Float = 0.2f
    ) {
        val trimmed = userPrompt.trim()
        if (trimmed.isEmpty()) {
            internalStateManager.updateUiState {
                it.copy(generationState = GenerationState.Failed("Enter a test prompt first."))
            }
            return
        }
        if (!modelRuntime.isModelReady()) {
            internalStateManager.updateUiState {
                it.copy(generationState = GenerationState.Failed("Load a compatible local GGUF model before generating."))
            }
            return
        }
        activeTaskJob = scope.launch {
            modelRuntime.executeGeneration(
                userPrompt = trimmed,
                systemPrompt = systemPrompt,
                maxTokens = maxTokens,
                temperature = temperature,
                imagePayload = null,
                resolvedMmprojPath = null,
                keepMmprojLoaded = false,
                onStreamingText = { _, _ -> }
            )
        }
    }

    suspend fun runAssistantGeneration(
        userPrompt: String,
        systemPrompt: String,
        maxTokens: Int = 384,
        temperature: Float = 0.25f,
        imagePayload: RgbImagePayload? = null,
        onStreamingText: (String, Int) -> Unit
    ): GemmaRuntimeManager.AssistantGenerationResult {
        val trimmed = userPrompt.trim()
        if (trimmed.isEmpty()) {
            val msg = "Enter a message first."
            internalStateManager.updateUiState { it.copy(generationState = GenerationState.Failed(msg)) }
            return GemmaRuntimeManager.AssistantGenerationResult("", InferenceStats(0, 0, 0L, 0L), false, msg)
        }

        if (!modelRuntime.isModelReady()) {
            val msg = "Load the local Gemma 4 GGUF model before sending a message."
            internalStateManager.updateUiState { it.copy(generationState = GenerationState.Failed(msg)) }
            return GemmaRuntimeManager.AssistantGenerationResult("", InferenceStats(0, 0, 0L, 0L), false, msg)
        }

        var resolvedMmprojPath: String? = null
        var keepMmprojLoaded = false
        if (imagePayload != null) {
            val mmproj = uiState.value.visionProjectorPath
                ?.let { File(it) }
                ?.takeIf { it.isFile && it.length() > 4L }
                ?: modelRepository.discoverSavedMmprojFile()
            if (mmproj == null) {
                val msg = "Gemma 4 vision projector (gemma-4-E2B-it-mmproj.gguf) is not installed yet. Download it in VEYRA AI Download Center to analyze images."
                internalStateManager.updateUiState { it.copy(generationState = GenerationState.Failed(msg)) }
                return GemmaRuntimeManager.AssistantGenerationResult("", InferenceStats(0, 0, 0L, 0L), false, msg)
            }
            resolvedMmprojPath = mmproj.absolutePath
            val cap = capabilityProvider(appContext)
            keepMmprojLoaded = !cap.isLowMemorySystemState && cap.availableRamBytes >= 3_758_096_384L
        }

        return modelRuntime.executeGeneration(
            userPrompt = trimmed,
            systemPrompt = systemPrompt,
            maxTokens = maxTokens,
            temperature = temperature,
            imagePayload = imagePayload,
            resolvedMmprojPath = resolvedMmprojPath,
            keepMmprojLoaded = keepMmprojLoaded,
            onStreamingText = onStreamingText
        )
    }

    fun cancelGeneration() {
        modelRuntime.cancelActiveGeneration()
    }

    fun unloadModel(reason: String = "Explicitly unloaded by user") {
        activeTaskJob?.cancel()
        activeTaskJob = scope.launch {
            lifecycleOperationMutex.withLock {
                modelRuntime.unloadModelOnWorker(reason)
                internalStateManager.updateUiState {
                    it.copy(
                        capability = capabilityProvider(appContext),
                        generationState = GenerationState.Idle
                    )
                }
            }
        }
    }

    fun clearStagedFiles() {
        activeTaskJob?.cancel()
        activeTaskJob = scope.launch {
            lifecycleOperationMutex.withLock {
                modelRuntime.unloadModelOnWorker("Staged diagnostic files deleted")
                kotlinx.coroutines.withContext(ioDispatcher) {
                    modelRepository.clearDiagnosticStorageAndPrefs()
                }
                internalStateManager.updateUiState {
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
    }

    /**
     * Navigation away from diagnostic/AI screens must NEVER destroy the persistent model.
     * Cancels only an in-flight diagnostic streaming run if requested while preserving loaded weights.
     */
    fun onUiScreenExited(cancelStreamingIfDiagnostic: Boolean = false) {
        if (cancelStreamingIfDiagnostic) {
            modelRuntime.cancelActiveGeneration()
        }
        Log.d(LOG_TAG, "UI screen exited; keeping persistent Gemma 4 runtime resident (loaded=${isModelLoaded()})")
    }

    fun unloadVisionProjector() {
        scope.launch {
            modelRuntime.unloadVisionProjectorIfIdle()
        }
    }

    /**
     * Distinguishes UI-hidden/background trims from true critical OS memory pressure:
     * - [ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN] (20) and [ComponentCallbacks2.TRIM_MEMORY_BACKGROUND] (40)
     *   do NOT unload the model so navigating or switching tabs keeps AI instantaneously ready.
     * - [ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE] (5) / [ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW] (10)
     *   release only the optional vision projector (mmproj) if idle.
     * - [ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL] (15) or [ComponentCallbacks2.TRIM_MEMORY_COMPLETE] (80)
     *   safely unload the full model weights to prevent OOM process kills.
     */
    fun handleTrimMemory(level: Int) {
        val isCriticalTrim = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE

        val isLightOrModerateRunningTrim = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW

        when {
            isCriticalTrim -> {
                if (modelRuntime.isModelReady()) {
                    modelRuntime.cancelActiveGeneration()
                    scope.launch {
                        lifecycleOperationMutex.withLock {
                            modelRuntime.unloadModelOnWorker("Critical OS memory pressure (level $level)")
                            internalStateManager.updateUiState {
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
            level == ComponentCallbacks2.TRIM_MEMORY_MODERATE -> {
                val cap = capabilityProvider(appContext)
                if (cap.isLowMemorySystemState) {
                    unloadVisionProjector()
                }
            }
            isLightOrModerateRunningTrim -> {
                unloadVisionProjector()
            }
            else -> {
                // TRIM_MEMORY_UI_HIDDEN / TRIM_MEMORY_BACKGROUND -> preserve resident model weights
                internalStateManager.refreshMemoryMetrics()
            }
        }
    }

    internal fun shutdownIsolatedTestRuntime() {
        if (registerSystemMemoryCallbacks) {
            runCatching { appContext.unregisterComponentCallbacks(memoryCallback) }
        }
        modelRuntime.cancelActiveGeneration()
        activeTaskJob?.cancel()
        scope.launch {
            lifecycleOperationMutex.withLock {
                modelRuntime.unloadModelOnWorker("Test instance shutdown")
            }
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

    companion object {
        private const val LOG_TAG = "VeyraAIManager"

        @Volatile
        private var processInstance: VeyraAIManager? = null

        fun initialize(application: Application): VeyraAIManager {
            return getInstance(application.applicationContext)
        }

        fun getInstance(context: Context): VeyraAIManager {
            return processInstance ?: synchronized(this) {
                processInstance ?: VeyraAIManager(context.applicationContext).also {
                    processInstance = it
                }
            }
        }

        /**
         * Creates an isolated non-singleton [VeyraAIManager] instance for deterministic Robolectric / unit tests
         * simulating fresh processes or custom native bridges.
         */
        internal fun createIsolatedForTesting(
            context: Context,
            bridge: LlamaNativeBridge,
            capabilityProvider: (Context) -> DeviceCapabilityReport = { DeviceCapabilityChecker.inspect(it) },
            inferenceDispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
            ioDispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
            mainDispatcher: CoroutineDispatcher = Dispatchers.Unconfined
        ): VeyraAIManager {
            return VeyraAIManager(
                context = context,
                bridge = bridge,
                capabilityProvider = capabilityProvider,
                inferenceDispatcher = inferenceDispatcher,
                ioDispatcher = ioDispatcher,
                mainDispatcher = mainDispatcher,
                registerSystemMemoryCallbacks = false
            )
        }
    }
}
