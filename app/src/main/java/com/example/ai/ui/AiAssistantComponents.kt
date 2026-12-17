package com.example.ai.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.assistant.AiActivityState
import com.example.ai.data.AiActionType
import com.example.ai.data.AiMessageRole
import com.example.ai.data.AiModelIdentifiers
import com.example.ai.data.MessageEntity
import com.example.ai.data.MessageGenerationStatus
import com.example.ai.runtime.DeviceCapabilityChecker
import com.example.ai.runtime.ModelLoadState
import com.example.ai.runtime.Phase1RuntimeUiState
import com.example.designsystem.VeyraLogoMark
import com.example.search.SearchUrlResolver
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraSuccessGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
internal fun AiModelStatusCard(
    runtimeState: Phase1RuntimeUiState,
    onLoadSavedModel: () -> Unit,
    onSelectModelFiles: () -> Unit,
    onUnloadModel: () -> Unit,
    onOpenDownloadCenter: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val modelState = runtimeState.modelState
    val borderColor = when (modelState) {
        is ModelLoadState.Ready -> VeyraSuccessGreen.copy(alpha = 0.42f)
        is ModelLoadState.Error -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_model_status_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = when (modelState) {
                        is ModelLoadState.Ready -> Icons.Default.CheckCircle
                        is ModelLoadState.Error -> Icons.Default.ErrorOutline
                        else -> Icons.Default.Memory
                    },
                    contentDescription = null,
                    tint = when (modelState) {
                        is ModelLoadState.Ready -> VeyraSuccessGreen
                        is ModelLoadState.Error -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (modelState) {
                            is ModelLoadState.Ready -> "Model Ready • ${modelState.model.fileName}"
                            is ModelLoadState.Loading -> "Loading ${modelState.fileName}…"
                            is ModelLoadState.Staging -> "Preparing ${modelState.fileName}…"
                            is ModelLoadState.Error -> modelState.kind.uiTitle
                            ModelLoadState.Unloaded -> if (!runtimeState.selectedModelName.isNullOrBlank()) {
                                "Model on device (${runtimeState.selectedModelName})"
                            } else {
                                "Local Gemma 4 model not loaded"
                            }
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when (modelState) {
                            is ModelLoadState.Ready ->
                                "${modelState.model.architecture} • ${modelState.model.contextTokens} ctx • ${modelState.model.threadCount} threads • Local"
                            is ModelLoadState.Loading ->
                                "Mapping weights on ARM64 llama.cpp runtime…"
                            is ModelLoadState.Staging -> {
                                val done = DeviceCapabilityChecker.formatGiB(modelState.bytesCopied)
                                val total = if (modelState.totalBytes > 0L) {
                                    " / ${DeviceCapabilityChecker.formatGiB(modelState.totalBytes)}"
                                } else ""
                                "Copying & verifying SHA-256: $done$total"
                            }
                            is ModelLoadState.Error -> modelState.message
                            ModelLoadState.Unloaded ->
                                if (!runtimeState.selectedModelPath.isNullOrBlank()) {
                                    "Tap Load or send a prompt to initialize Gemma 4 locally."
                                } else {
                                    "Download Gemma 4 inside VEYRA AI Download Center or select local files."
                                }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (modelState is ModelLoadState.Error) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when (modelState) {
                    is ModelLoadState.Ready -> {
                        TextButton(
                            onClick = onUnloadModel,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ai_model_unload_button")
                        ) {
                            Text("Unload")
                        }
                    }

                    is ModelLoadState.Loading, is ModelLoadState.Staging -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.2.dp
                        )
                    }

                    ModelLoadState.Unloaded, is ModelLoadState.Error -> {
                        if (!runtimeState.selectedModelPath.isNullOrBlank() && runtimeState.capability.canAttemptLoad) {
                            Button(
                                onClick = onLoadSavedModel,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("ai_model_load_saved_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Load")
                            }
                        } else if (onOpenDownloadCenter != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Button(
                                    onClick = onOpenDownloadCenter,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("ai_model_download_center_button")
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Download AI")
                                }
                                IconButton(
                                    onClick = onSelectModelFiles,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("ai_model_select_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FolderOpen,
                                        contentDescription = "Select local GGUF model files"
                                    )
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = onSelectModelFiles,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("ai_model_select_button")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Select")
                            }
                        }
                    }
                }
            }

            if (modelState is ModelLoadState.Staging) {
                if (modelState.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { (modelState.bytesCopied.toFloat() / modelState.totalBytes.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            if (!runtimeState.memoryPressureNotice.isNullOrBlank()) {
                Text(
                    text = runtimeState.memoryPressureNotice,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun WebpageContextAttachmentCard(
    pageTitle: String?,
    pageUrl: String?,
    pageTextLength: Int,
    onDetachContext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val host = remember(pageUrl) {
        pageUrl?.let { SearchUrlResolver.extractHost(it) }.orEmpty()
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_webpage_context_banner"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Page context: ${pageTitle?.ifBlank { host } ?: host.ifBlank { "Webpage" }}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${host.ifBlank { "Local page snapshot" }} • $pageTextLength chars grounded on device",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDetachContext,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("ai_detach_page_context_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Detach webpage context",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun AiChatBubbleItem(
    message: MessageEntity,
    isGenerating: Boolean,
    onCopyText: (String) -> Unit,
    onCopyCode: (String) -> Unit,
    onEditMessage: (MessageEntity) -> Unit,
    onRegenerateResponse: (MessageEntity) -> Unit,
    onOpenSafeUrl: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isUser = AiMessageRole.fromDb(message.role) == AiMessageRole.USER
    val actionType = AiActionType.fromDb(message.actionType)
    val status = MessageGenerationStatus.fromDb(message.generationStatus)
    var copiedMessageJustNow by remember(message.id) { mutableStateOf(false) }

    LaunchedEffect(copiedMessageJustNow) {
        if (copiedMessageJustNow) {
            delay(1800L)
            copiedMessageJustNow = false
        }
    }

    if (isUser) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .testTag("ai_user_message_bubble"),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 324.dp),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (actionType != AiActionType.CHAT || !message.attachmentLabel.isNullOrBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (actionType != AiActionType.CHAT) {
                                val chipLabel = if (actionType == AiActionType.TRANSLATE_TEXT && !message.targetLanguage.isNullOrBlank()) {
                                    "${actionType.badgeLabel} • ${message.targetLanguage}"
                                } else {
                                    actionType.badgeLabel
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = chipLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (!message.attachmentLabel.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AttachFile,
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = message.attachmentLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!message.attachmentImageUri.isNullOrBlank()) {
                        LocalFileThumbnailImage(
                            filePath = message.attachmentImageUri,
                            contentDescription = "Attached photo for VEYRA AI Vision",
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 96.dp, max = 210.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .testTag("ai_message_image_preview")
                        )
                    }

                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )

                    if (!message.sourceSnippet.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.48f)
                        ) {
                            Text(
                                text = "\"${message.sourceSnippet}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                if (message.editedAt != null) {
                    Text(
                        text = "Edited",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }
                IconButton(
                    onClick = {
                        onCopyText(message.content)
                        copiedMessageJustNow = true
                    },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = if (copiedMessageJustNow) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = "Copy prompt",
                        tint = if (copiedMessageJustNow) VeyraSuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(
                    onClick = { onEditMessage(message) },
                    enabled = !isGenerating,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("ai_user_edit_${message.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit and resend message",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .testTag("ai_assistant_message_bubble"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Assistant Header (Avatar + VEYRA AI + Model + Status)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VeyraLogoMark(size = 24.dp, cornerRadius = 7.dp)
                Text(
                    text = "VEYRA AI",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = formatShortModelBadge(message.modelId),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                if (status == MessageGenerationStatus.STOPPED || message.isCancelled) {
                    StatusChip(label = "Stopped", isError = false)
                } else if (status == MessageGenerationStatus.ERROR) {
                    StatusChip(label = "Error", isError = true)
                }
            }

            // Markdown Body
            Box(modifier = Modifier.padding(start = 2.dp)) {
                AiMarkdownContent(
                    markdown = message.content,
                    textColor = if (status == MessageGenerationStatus.ERROR) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    onCopyCode = onCopyCode,
                    onOpenSafeUrl = onOpenSafeUrl,
                    isStreaming = false
                )
            }

            AiSourcesChipRow(
                sourcesJson = message.sourcesJson,
                onOpenUrl = { url -> onOpenSafeUrl?.invoke(url) }
            )

            // Footer Actions & Telemetry
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val metricsLabel = if (message.decodeMs > 0L && message.generatedTokens > 0) {
                    String.format(
                        Locale.US,
                        "%.1f tok/s • %d tok",
                        (message.generatedTokens * 1000.0) / message.decodeMs.toDouble(),
                        message.generatedTokens
                    )
                } else {
                    "Local on-device inference"
                }
                Text(
                    text = metricsLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            onCopyText(message.content)
                            copiedMessageJustNow = true
                        },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("ai_assistant_copy_${message.id}")
                    ) {
                        Icon(
                            imageVector = if (copiedMessageJustNow) Icons.Default.Check else Icons.Default.ContentCopy,
                            contentDescription = "Copy response",
                            tint = if (copiedMessageJustNow) VeyraSuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = { onRegenerateResponse(message) },
                        enabled = !isGenerating,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("ai_assistant_regenerate_${message.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Regenerate response",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(label: String, isError: Boolean) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun AiActivityStatusPill(
    activityState: AiActivityState,
    activityDetail: String?,
    modifier: Modifier = Modifier
) {
    val icon = when (activityState) {
        AiActivityState.SEARCHING -> Icons.Default.Search
        AiActivityState.READING_PAGE -> Icons.Default.Language
        AiActivityState.PROCESSING_IMAGE -> Icons.Default.Image
        else -> Icons.Default.Memory
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_activity_status_pill")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = activityDetail?.takeIf { it.isNotBlank() } ?: activityState.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun AiStreamingBubble(
    streamingText: String,
    tokenCount: Int,
    activityState: AiActivityState = AiActivityState.GENERATING,
    activityDetail: String? = null,
    onCopyCode: (String) -> Unit,
    onOpenSafeUrl: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val pulseTransition = rememberInfiniteTransition(label = "streaming_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val statusText = when {
        tokenCount > 0 && activityState == AiActivityState.GENERATING ->
            "Generating locally • $tokenCount tok"
        activityState != AiActivityState.IDLE && activityState != AiActivityState.COMPLETED ->
            activityState.label
        else -> "Thinking locally…"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("ai_streaming_bubble"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VeyraLogoMark(size = 24.dp, cornerRadius = 7.dp)
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .alpha(pulseAlpha)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("ai_streaming_status_label")
            )
        }

        if (streamingText.isNotEmpty()) {
            AiMarkdownContent(
                markdown = streamingText,
                onCopyCode = onCopyCode,
                onOpenSafeUrl = onOpenSafeUrl,
                isStreaming = true
            )
        } else {
            Text(
                text = activityDetail?.takeIf { it.isNotBlank() }
                    ?: "Preparing Gemma 4 E2B context on your device…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun AiEmptyWelcomeView(
    hasActiveWebTab: Boolean,
    activeTabTitle: String?,
    isModelAvailableOnDevice: Boolean,
    onQuickPromptClick: (String) -> Unit,
    onSummarizeActivePage: () -> Unit,
    onAskAboutActivePage: () -> Unit,
    onOpenDownloadCenter: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp, horizontal = 4.dp)
            .testTag("ai_empty_welcome"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        VeyraLogoMark(size = 56.dp, cornerRadius = 16.dp)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "What can I help with privately?",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Runs 100% locally on Google Gemma 4 E2B + llama.cpp ARM64. Encrypted chats stay on your phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 380.dp)
            )
        }

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = VeyraSuccessGreen.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, VeyraSuccessGreen.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = VeyraSuccessGreen,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Local-First Vault • Zero Cloud Transmission",
                    style = MaterialTheme.typography.labelMedium,
                    color = VeyraSuccessGreen
                )
            }
        }

        if (!isModelAvailableOnDevice) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Install Gemma 4 E2B on Device",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = "Download & verify offline weights inside VEYRA Browser.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onOpenDownloadCenter,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Install")
                    }
                }
            }
        }

        if (hasActiveWebTab) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Active tab: ${activeTabTitle?.take(48).orEmpty().ifBlank { "Current webpage" }}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onSummarizeActivePage,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ai_welcome_summarize_page_btn")
                        ) {
                            Text("Summarize page", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onAskAboutActivePage,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ai_welcome_ask_page_btn")
                        ) {
                            Text("Ask about page", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Suggested prompts",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            listOf(
                "Explain DNS-over-HTTPS and show an Android OkHttp example" to "Privacy & Networking",
                "Write a clean Kotlin coroutine retry helper with exponential backoff" to "Code & Kotlin",
                "Compare local on-device AI vs cloud LLMs in a concise table" to "Architecture"
            ).forEach { (prompt, category) ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onQuickPromptClick(prompt) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = category,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LocalFileThumbnailImage(
    filePath: String,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val imageBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = filePath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(filePath)
                if (file.isFile && file.canRead()) {
                    BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                } else {
                    null
                }
            }.getOrNull()
        }
    }
    val bmp = imageBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Image,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun formatShortModelBadge(modelId: String): String {
    val clean = modelId.trim()
    return when {
        clean.isBlank() || clean == AiModelIdentifiers.GEMMA_4_E2B_Q4_0 -> AiModelIdentifiers.GEMMA_4_E2B_DISPLAY
        clean.length > 26 -> clean.removeSuffix(".gguf").take(26)
        else -> clean.removeSuffix(".gguf")
    }
}

@Composable
internal fun AiSourcesChipRow(
    sourcesJson: String?,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val citations = remember(sourcesJson) {
        com.example.ai.browsing.SourceManager.deserializeSourcesFromJson(sourcesJson)
    }
    if (citations.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .testTag("ai_sources_chip_row"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "Web Sources (${citations.size})",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            citations.forEach { citation ->
                Surface(
                    onClick = { onOpenUrl(citation.url) },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .testTag("ai_source_chip_${citation.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            modifier = Modifier.size(16.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = citation.id,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Text(
                            text = citation.domain.ifBlank { citation.title },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 120.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AiWebsearchToggleBar(
    enableWebSearch: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_web_search_toggle_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                tint = if (enableWebSearch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Hybrid Web Search",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (enableWebSearch) {
                        "Live DuckDuckGo & direct URL browsing active"
                    } else {
                        "Direct URLs active; toggle on for general web search"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            androidx.compose.material3.Switch(
                checked = enableWebSearch,
                onCheckedChange = onToggle,
                modifier = Modifier.testTag("ai_web_search_switch")
            )
        }
    }
}

