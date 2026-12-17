package com.example.ai.runtime

import android.os.Debug
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Process-scoped lifecycle states for the persistent VEYRA on-device AI runtime.
 */
enum class AIRuntimeLifecycleState(val uiStatusLabel: String) {
    NOT_LOADED("Model Unloaded"),
    LOADING("Loading AI Model..."),
    READY("AI Ready"),
    GENERATING("Generating Response..."),
    ERROR("Model Error"),
    UNLOADING("Unloading Model...")
}

/**
 * Diagnostic telemetry exposed to UI components and automated tests.
 */
data class AIRuntimeDiagnostics(
    val lifecycleState: AIRuntimeLifecycleState = AIRuntimeLifecycleState.NOT_LOADED,
    val statusLabel: String = AIRuntimeLifecycleState.NOT_LOADED.uiStatusLabel,
    val isInitializing: Boolean = false,
    val modelInitDurationMs: Long = 0L,
    val modelLoadCountPerProcess: Int = 0,
    val modelReuseCount: Int = 0,
    val lastInferenceDurationMs: Long = 0L,
    val totalInferenceCount: Int = 0,
    val queuedInferenceRequests: Int = 0,
    val nativeHeapAllocatedBytes: Long = 0L,
    val jvmHeapUsedBytes: Long = 0L,
    val totalRuntimeMemoryBytes: Long = 0L,
    val estimatedModelFootprintBytes: Long = 0L,
    val activeModelPath: String? = null,
    val activeModelName: String? = null,
    val isModelResidentInMemory: Boolean = false,
    val lastUnloadReason: String? = null,
    val lastErrorMessage: String? = null
) {
    fun formattedSummary(): String {
        val memGiB = DeviceCapabilityChecker.formatGiB(totalRuntimeMemoryBytes)
        val footprintGiB = DeviceCapabilityChecker.formatGiB(estimatedModelFootprintBytes)
        return "State: ${lifecycleState.name} • Loads: $modelLoadCountPerProcess • Reuses: $modelReuseCount • Init: ${modelInitDurationMs} ms • Last inference: ${lastInferenceDurationMs} ms • Mem: $memGiB (weights $footprintGiB)"
    }
}

/**
 * Owns synchronized runtime StateFlows ([lifecycleState], [diagnostics], and backward-compatible
 * [uiState]) for the persistent process-scoped AI runtime.
 */
class AIStateManager(
    initialUiState: Phase1RuntimeUiState
) {
    private val loadCountCounter = AtomicInteger(0)
    private val reuseCountCounter = AtomicInteger(0)
    private val inferenceCountCounter = AtomicInteger(0)
    private val lastInitDurationMs = AtomicLong(0L)
    private val lastInferenceDurationMs = AtomicLong(0L)

    private val _lifecycleState = MutableStateFlow(AIRuntimeLifecycleState.NOT_LOADED)
    val lifecycleState: StateFlow<AIRuntimeLifecycleState> = _lifecycleState.asStateFlow()

    private val _diagnostics = MutableStateFlow(
        captureDiagnosticsSnapshot(
            base = AIRuntimeDiagnostics(),
            lifecycle = AIRuntimeLifecycleState.NOT_LOADED,
            statusLabel = AIRuntimeLifecycleState.NOT_LOADED.uiStatusLabel,
            activeModelPath = initialUiState.selectedModelPath,
            activeModelName = initialUiState.selectedModelName
        )
    )
    val diagnostics: StateFlow<AIRuntimeDiagnostics> = _diagnostics.asStateFlow()

    private val _uiState = MutableStateFlow(initialUiState)
    val uiState: StateFlow<Phase1RuntimeUiState> = _uiState.asStateFlow()

    fun updateUiState(transform: (Phase1RuntimeUiState) -> Phase1RuntimeUiState) {
        var nextStateSnapshot: Phase1RuntimeUiState? = null
        _uiState.update { prev ->
            transform(prev).also { nextStateSnapshot = it }
        }
        nextStateSnapshot?.let { syncFromUiState(it) }
    }

    fun onModelLoaded(initDurationMs: Long, metadata: LoadedModelMetadata) {
        lastInitDurationMs.set(initDurationMs.coerceAtLeast(0L))
        loadCountCounter.incrementAndGet()
        syncDiagnostics(
            lifecycle = AIRuntimeLifecycleState.READY,
            statusLabel = AIRuntimeLifecycleState.READY.uiStatusLabel,
            isInitializing = false,
            activeModelPath = metadata.filePath,
            activeModelName = metadata.fileName,
            estimatedFootprint = metadata.modelSizeBytes,
            isResident = true,
            lastError = null
        )
    }

    fun recordModelReuse(reason: String? = null) {
        reuseCountCounter.incrementAndGet()
        val current = _uiState.value
        val readyModel = (current.modelState as? ModelLoadState.Ready)?.model
        syncDiagnostics(
            lifecycle = if (current.generationState is GenerationState.Generating) {
                AIRuntimeLifecycleState.GENERATING
            } else if (readyModel != null) {
                AIRuntimeLifecycleState.READY
            } else {
                _lifecycleState.value
            },
            statusLabel = if (current.generationState is GenerationState.Generating) {
                AIRuntimeLifecycleState.GENERATING.uiStatusLabel
            } else if (readyModel != null) {
                AIRuntimeLifecycleState.READY.uiStatusLabel
            } else {
                _diagnostics.value.statusLabel
            },
            isInitializing = false,
            activeModelPath = readyModel?.filePath ?: current.selectedModelPath,
            activeModelName = readyModel?.fileName ?: current.selectedModelName,
            estimatedFootprint = readyModel?.modelSizeBytes ?: _diagnostics.value.estimatedModelFootprintBytes,
            isResident = readyModel != null,
            lastUnloadReason = if (reason != null && readyModel == null) reason else _diagnostics.value.lastUnloadReason
        )
    }

    fun onBackendInitializing() {
        syncDiagnostics(
            lifecycle = AIRuntimeLifecycleState.LOADING,
            statusLabel = "Initializing...",
            isInitializing = true
        )
    }

    fun onInferenceCompleted(durationMs: Long) {
        lastInferenceDurationMs.set(durationMs.coerceAtLeast(0L))
        inferenceCountCounter.incrementAndGet()
        syncFromUiState(_uiState.value)
    }

    fun onQueueDepthChanged(queuedRequests: Int) {
        _diagnostics.update {
            it.copy(queuedInferenceRequests = queuedRequests.coerceAtLeast(0))
        }
    }

    fun onUnloadingStarted() {
        syncDiagnostics(
            lifecycle = AIRuntimeLifecycleState.UNLOADING,
            statusLabel = AIRuntimeLifecycleState.UNLOADING.uiStatusLabel,
            isInitializing = false
        )
    }

    fun onModelUnloaded(reason: String) {
        syncDiagnostics(
            lifecycle = AIRuntimeLifecycleState.NOT_LOADED,
            statusLabel = AIRuntimeLifecycleState.NOT_LOADED.uiStatusLabel,
            isInitializing = false,
            estimatedFootprint = 0L,
            isResident = false,
            lastUnloadReason = reason
        )
    }

    fun refreshMemoryMetrics() {
        _diagnostics.update { current ->
            val mem = sampleProcessMemory()
            current.copy(
                nativeHeapAllocatedBytes = mem.nativeHeapBytes,
                jvmHeapUsedBytes = mem.jvmUsedBytes,
                totalRuntimeMemoryBytes = mem.nativeHeapBytes + mem.jvmUsedBytes + current.estimatedModelFootprintBytes
            )
        }
    }

    private fun syncFromUiState(state: Phase1RuntimeUiState) {
        val readyModel = (state.modelState as? ModelLoadState.Ready)?.model
        val isGenerating = state.generationState is GenerationState.Generating
        val (lifecycle, label, initializing) = when (val ms = state.modelState) {
            is ModelLoadState.Staging -> Triple(
                AIRuntimeLifecycleState.LOADING,
                "Initializing...",
                true
            )
            is ModelLoadState.Loading -> Triple(
                AIRuntimeLifecycleState.LOADING,
                AIRuntimeLifecycleState.LOADING.uiStatusLabel,
                false
            )
            is ModelLoadState.Ready -> if (isGenerating) {
                Triple(
                    AIRuntimeLifecycleState.GENERATING,
                    AIRuntimeLifecycleState.GENERATING.uiStatusLabel,
                    false
                )
            } else {
                Triple(
                    AIRuntimeLifecycleState.READY,
                    AIRuntimeLifecycleState.READY.uiStatusLabel,
                    false
                )
            }
            is ModelLoadState.Error -> Triple(
                AIRuntimeLifecycleState.ERROR,
                ms.kind.uiTitle,
                false
            )
            ModelLoadState.Unloaded -> Triple(
                AIRuntimeLifecycleState.NOT_LOADED,
                AIRuntimeLifecycleState.NOT_LOADED.uiStatusLabel,
                false
            )
        }

        val errMsg = (state.modelState as? ModelLoadState.Error)?.message
            ?: (state.generationState as? GenerationState.Failed)?.message

        syncDiagnostics(
            lifecycle = lifecycle,
            statusLabel = label,
            isInitializing = initializing,
            activeModelPath = readyModel?.filePath ?: state.selectedModelPath,
            activeModelName = readyModel?.fileName ?: state.selectedModelName,
            estimatedFootprint = readyModel?.modelSizeBytes ?: 0L,
            isResident = readyModel != null,
            lastError = errMsg
        )
    }

    private fun syncDiagnostics(
        lifecycle: AIRuntimeLifecycleState,
        statusLabel: String,
        isInitializing: Boolean,
        activeModelPath: String? = _diagnostics.value.activeModelPath,
        activeModelName: String? = _diagnostics.value.activeModelName,
        estimatedFootprint: Long = _diagnostics.value.estimatedModelFootprintBytes,
        isResident: Boolean = _diagnostics.value.isModelResidentInMemory,
        lastUnloadReason: String? = _diagnostics.value.lastUnloadReason,
        lastError: String? = _diagnostics.value.lastErrorMessage
    ) {
        _lifecycleState.value = lifecycle
        _diagnostics.update { prev ->
            captureDiagnosticsSnapshot(
                base = prev,
                lifecycle = lifecycle,
                statusLabel = statusLabel,
                isInitializing = isInitializing,
                activeModelPath = activeModelPath,
                activeModelName = activeModelName,
                estimatedFootprint = estimatedFootprint,
                isResident = isResident,
                lastUnloadReason = lastUnloadReason,
                lastError = lastError
            )
        }
    }

    private fun captureDiagnosticsSnapshot(
        base: AIRuntimeDiagnostics,
        lifecycle: AIRuntimeLifecycleState,
        statusLabel: String,
        isInitializing: Boolean = false,
        activeModelPath: String? = base.activeModelPath,
        activeModelName: String? = base.activeModelName,
        estimatedFootprint: Long = base.estimatedModelFootprintBytes,
        isResident: Boolean = base.isModelResidentInMemory,
        lastUnloadReason: String? = base.lastUnloadReason,
        lastError: String? = base.lastErrorMessage
    ): AIRuntimeDiagnostics {
        val mem = sampleProcessMemory()
        val footprint = if (isResident) estimatedFootprint.coerceAtLeast(0L) else 0L
        return base.copy(
            lifecycleState = lifecycle,
            statusLabel = statusLabel,
            isInitializing = isInitializing,
            modelInitDurationMs = lastInitDurationMs.get(),
            modelLoadCountPerProcess = loadCountCounter.get(),
            modelReuseCount = reuseCountCounter.get(),
            lastInferenceDurationMs = lastInferenceDurationMs.get(),
            totalInferenceCount = inferenceCountCounter.get(),
            nativeHeapAllocatedBytes = mem.nativeHeapBytes,
            jvmHeapUsedBytes = mem.jvmUsedBytes,
            totalRuntimeMemoryBytes = mem.nativeHeapBytes + mem.jvmUsedBytes + footprint,
            estimatedModelFootprintBytes = footprint,
            activeModelPath = activeModelPath,
            activeModelName = activeModelName,
            isModelResidentInMemory = isResident,
            lastUnloadReason = lastUnloadReason,
            lastErrorMessage = lastError
        )
    }

    private data class ProcessMemSample(
        val nativeHeapBytes: Long,
        val jvmUsedBytes: Long
    )

    private fun sampleProcessMemory(): ProcessMemSample {
        val nativeHeap = runCatching { Debug.getNativeHeapAllocatedSize() }.getOrDefault(0L).coerceAtLeast(0L)
        val runtime = Runtime.getRuntime()
        val jvmUsed = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
        return ProcessMemSample(nativeHeap, jvmUsed)
    }
}
