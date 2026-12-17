package com.example.ai.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ai.runtime.CompatibilityLevel
import com.example.ai.runtime.DeviceCapabilityChecker
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.GenerationState
import com.example.ai.runtime.ModelErrorKind
import com.example.ai.runtime.ModelLoadState
import com.example.designsystem.VeyraPrimaryButton
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.Locale

@Composable
fun LocalAiDiagnosticDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val runtimeManager = remember(context) { GemmaRuntimeManager.getInstance(context) }
    val state by runtimeManager.uiState.collectAsStateWithLifecycle()
    val diagnostics by runtimeManager.diagnostics.collectAsStateWithLifecycle()

    var promptText by rememberSaveable {
        mutableStateOf("Explain in two short sentences what a privacy-focused web browser does.")
    }

    LaunchedEffect(Unit) {
        runtimeManager.refreshDiagnostics()
    }

    val ggufPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            runtimeManager.stageAndLoadFromUris(uris)
        }
    }

    val handleClose = {
        onDismiss()
    }

    Dialog(
        onDismissRequest = handleClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = handleClose)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("ai_diag_screen"),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = handleClose,
                            modifier = Modifier.testTag("ai_diag_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back_desc)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.local_ai_diagnostic_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.local_ai_diagnostic_subtitle),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { runtimeManager.refreshDiagnostics() },
                            modifier = Modifier.testTag("ai_diag_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh device diagnostics"
                            )
                        }
                        IconButton(
                            onClick = handleClose,
                            modifier = Modifier.testTag("ai_diag_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close diagnostic runner"
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. Native Runtime Card
                    DiagnosticCard(title = "Native llama.cpp Runtime") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (state.nativeLibraryLoaded) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (state.nativeLibraryLoaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (state.nativeLibraryLoaded) {
                                    "libveyra_llama_jni.so loaded (arm64-v8a)"
                                } else {
                                    "Native library failed to load"
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Pinned commit: ${state.pinnedCommitSha}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("ai_diag_commit_sha")
                        )
                        Text(
                            text = state.nativeRuntimeInfo,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("ai_diag_runtime_info")
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Text(
                            text = buildString {
                                appendLine("Persistent Lifecycle: ${diagnostics.lifecycleState.name} (${diagnostics.statusLabel})")
                                appendLine("Process Loads: ${diagnostics.modelLoadCountPerProcess} • Screen Reuses: ${diagnostics.modelReuseCount}")
                                appendLine("Init Duration: ${diagnostics.modelInitDurationMs} ms • Last Inference: ${diagnostics.lastInferenceDurationMs} ms")
                                appendLine("Runtime Footprint: ${DeviceCapabilityChecker.formatGiB(diagnostics.totalRuntimeMemoryBytes)}")
                            }.trimEnd(),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("ai_diag_persistence_metrics")
                        )
                    }

                    // 2. Hardware & Memory Preflight Card
                    val cap = state.capability
                    val compatColor = when (cap.level) {
                        CompatibilityLevel.SUPPORTED -> MaterialTheme.colorScheme.primary
                        CompatibilityLevel.CAUTION_MEMORY_TIGHT -> Color(0xFFD97706)
                        CompatibilityLevel.INCOMPATIBLE_LOW_RAM,
                        CompatibilityLevel.INCOMPATIBLE_ABI -> MaterialTheme.colorScheme.error
                    }
                    val compatIcon = when (cap.level) {
                        CompatibilityLevel.SUPPORTED -> Icons.Default.CheckCircle
                        CompatibilityLevel.CAUTION_MEMORY_TIGHT -> Icons.Default.Warning
                        CompatibilityLevel.INCOMPATIBLE_LOW_RAM,
                        CompatibilityLevel.INCOMPATIBLE_ABI -> Icons.Default.ErrorOutline
                    }

                    DiagnosticCard(title = "Device Capability & RAM Check") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = compatIcon,
                                contentDescription = null,
                                tint = compatColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = cap.level.name.replace('_', ' '),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = compatColor,
                                modifier = Modifier.testTag("ai_diag_compat_level")
                            )
                        }
                        Text(
                            text = cap.summaryMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Text(
                            text = buildString {
                                appendLine("ABIs: ${cap.supportedAbis.joinToString().ifBlank { "none" }}")
                                appendLine("Physical RAM: ${DeviceCapabilityChecker.formatGiB(cap.physicalRamBytes)}")
                                appendLine("Available RAM: ${DeviceCapabilityChecker.formatGiB(cap.availableRamBytes)}")
                                appendLine("RAM Source: ${cap.ramSourceLabel}")
                                appendLine("Free App Storage: ${DeviceCapabilityChecker.formatGiB(cap.freeAppStorageBytes)}")
                                appendLine("Context / Batch / Threads: ${cap.defaultContextTokens} ctx • ${DeviceCapabilityChecker.PHASE1_DEFAULT_BATCH_SIZE} batch • ${cap.recommendedThreads} threads")
                            }.trimEnd(),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("ai_diag_hardware_metrics")
                        )
                        if (!state.memoryPressureNotice.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = state.memoryPressureNotice.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }

                    // 3. Local GGUF Model Loader Card (Phase 1: user-selected local GGUF or split parts)
                    val modelState = state.modelState
                    val isBusy = modelState is ModelLoadState.Staging ||
                        modelState is ModelLoadState.Loading ||
                        state.generationState is GenerationState.Generating

                    DiagnosticCard(title = "Local GGUF Model Test (Phase 1)") {
                        Text(
                            text = "Select either a reconstructed 'gemma-4-E2B_q4_0-it.gguf' file OR multi-select both release chunks ('gemma-4-E2B_q4_0-it.part-00' and '.part-01') to reconstruct & verify SHA-256 locally. No network download occurs in Phase 1.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VeyraPrimaryButton(
                                text = "Select .gguf / Parts",
                                onClick = { ggufPicker.launch(arrayOf("*/*")) },
                                enabled = state.nativeLibraryLoaded && cap.canAttemptLoad && !isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ai_diag_select_gguf_button")
                            )
                            if (modelState is ModelLoadState.Ready) {
                                OutlinedButton(
                                    onClick = { runtimeManager.unloadModel() },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("ai_diag_unload_button")
                                ) {
                                    Text("Unload")
                                }
                            }
                        }

                        if (!state.selectedModelPath.isNullOrBlank() && !isBusy) {
                            OutlinedButton(
                                onClick = { runtimeManager.clearStagedFiles() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("ai_diag_clear_staged_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Delete Staged Diagnostic File")
                            }
                        }

                        when (modelState) {
                            is ModelLoadState.Unloaded -> {
                                Text(
                                    text = "Model state: Unloaded",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            is ModelLoadState.Staging -> {
                                val pct = if (modelState.totalBytes > 0L) {
                                    (modelState.bytesCopied.toFloat() / modelState.totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    null
                                }
                                Text(
                                    text = "Staging ${modelState.fileName}: ${DeviceCapabilityChecker.formatGiB(modelState.bytesCopied)}" +
                                        if (modelState.totalBytes > 0L) " / ${DeviceCapabilityChecker.formatGiB(modelState.totalBytes)}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (pct != null) {
                                    LinearProgressIndicator(
                                        progress = { pct },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                            is ModelLoadState.Loading -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = "Loading ${modelState.fileName} into llama.cpp (mmap, 2048 ctx)…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            is ModelLoadState.Ready -> {
                                val m = modelState.model
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = buildString {
                                            appendLine("Status: Ready")
                                            appendLine("File: ${m.fileName}")
                                            appendLine("Architecture: ${m.architecture}")
                                            appendLine("Model Desc: ${m.description}")
                                            appendLine("Parameters: ${if (m.parameterCount > 0L) String.format(Locale.US, "%,d", m.parameterCount) else "n/a"}")
                                            appendLine("Size: ${DeviceCapabilityChecker.formatGiB(m.modelSizeBytes)}")
                                            appendLine("Verification: ${m.verificationNote}")
                                            appendLine("Context / Threads: ${m.contextTokens} tokens • ${m.threadCount} threads")
                                        }.trimEnd(),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .padding(12.dp)
                                            .testTag("ai_diag_loaded_model_info")
                                    )
                                }
                            }
                            is ModelLoadState.Error -> {
                                val containerColor = when (modelState.kind) {
                                    ModelErrorKind.INSUFFICIENT_MEMORY -> Color(0xFF7C2D12).copy(alpha = 0.14f)
                                    else -> MaterialTheme.colorScheme.errorContainer
                                }
                                val contentColor = when (modelState.kind) {
                                    ModelErrorKind.INSUFFICIENT_MEMORY -> Color(0xFFB45309)
                                    else -> MaterialTheme.colorScheme.onErrorContainer
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = containerColor,
                                    border = BorderStroke(1.dp, contentColor.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = modelState.kind.uiTitle,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = contentColor,
                                            modifier = Modifier.testTag("ai_diag_model_error_kind")
                                        )
                                        Text(
                                            text = modelState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = contentColor,
                                            modifier = Modifier.testTag("ai_diag_model_error")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4. Local Inference Test Card
                    val genState = state.generationState
                    val isGenerating = genState is GenerationState.Generating
                    val canGenerate = modelState is ModelLoadState.Ready && !isGenerating

                    DiagnosticCard(title = "Streaming Text Inference Test") {
                        OutlinedTextField(
                            value = promptText,
                            onValueChange = { promptText = it },
                            label = { Text("Local test prompt") },
                            enabled = !isGenerating,
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_diag_prompt_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { runtimeManager.generateText(userPrompt = promptText) },
                                enabled = canGenerate,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("ai_diag_generate_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Generate")
                            }
                            Button(
                                onClick = { runtimeManager.cancelGeneration() },
                                enabled = isGenerating,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("ai_diag_cancel_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Cancel")
                            }
                        }

                        when (genState) {
                            is GenerationState.Idle -> {
                                Text(
                                    text = "No generation started yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            is GenerationState.Generating -> {
                                Text(
                                    text = "Streaming (${genState.tokenCount} tokens)…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                OutputConsoleBox(
                                    text = genState.outputText.ifEmpty { "Waiting for prefill and first token…" }
                                )
                            }
                            is GenerationState.Completed -> {
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "Inference Succeeded • Prompt: %d tok (%d ms) • Generated: %d tok (%d ms, %.2f tok/s)",
                                        genState.stats.promptTokens,
                                        genState.stats.prefillMs,
                                        genState.stats.generatedTokens,
                                        genState.stats.decodeMs,
                                        genState.stats.tokensPerSecond
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("ai_diag_stats_text")
                                )
                                OutputConsoleBox(text = genState.outputText)
                            }
                            is GenerationState.Cancelled -> {
                                Text(
                                    text = "Cancelled cleanly (${genState.stats.generatedTokens} tokens emitted before stop).",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = Color(0xFFD97706),
                                    modifier = Modifier.testTag("ai_diag_stats_text")
                                )
                                if (genState.outputText.isNotEmpty()) {
                                    OutputConsoleBox(text = genState.outputText)
                                }
                            }
                            is GenerationState.Failed -> {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Inference Error: ${genState.message}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun DiagnosticCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Memory,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

@Composable
private fun OutputConsoleBox(text: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(12.dp)
                .testTag("ai_diag_output_text")
        )
    }
}
