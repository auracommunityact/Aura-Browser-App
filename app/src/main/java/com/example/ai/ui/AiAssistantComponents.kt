package com.example.ai.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.data.AiActionType
import com.example.ai.data.AiMessageRole
import com.example.ai.runtime.DeviceCapabilityChecker
import com.example.ai.runtime.ModelLoadState
import com.example.ai.runtime.Phase1RuntimeUiState
import com.example.database.AiConversationEntity
import com.example.database.AiMessageEntity
import com.example.search.SearchUrlResolver
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen
import java.text.DateFormat
import java.util.Date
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
        is ModelLoadState.Ready -> VeyraSuccessGreen.copy(alpha = 0.45f)
        is ModelLoadState.Error -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_model_status_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    modifier = Modifier.size(20.dp)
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
                                "Local ${modelState.model.architecture} • ${modelState.model.contextTokens} ctx • ${modelState.model.threadCount} threads • Offline"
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
                                    "Tap Load or send a message to initialize Gemma 4 locally."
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
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.4.dp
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
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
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
    message: AiMessageEntity,
    onCopyText: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isUser = AiMessageRole.fromDb(message.role) == AiMessageRole.USER
    val actionType = AiActionType.fromDb(message.actionType)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag(if (isUser) "ai_user_message_bubble" else "ai_assistant_message_bubble"),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        if (isUser) {
            Surface(
                modifier = Modifier.widthIn(max = 310.dp),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 6.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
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
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (!message.sourceSnippet.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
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
        } else {
            Surface(
                modifier = Modifier.widthIn(max = 336.dp),
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "VEYRA AI",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (message.isCancelled) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = "Stopped",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(end = 6.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val tokPerSec = if (message.decodeMs > 0L && message.generatedTokens > 0) {
                            String.format(
                                Locale.US,
                                "%.1f tok/s • %d tok",
                                (message.generatedTokens * 1000.0) / message.decodeMs.toDouble(),
                                message.generatedTokens
                            )
                        } else {
                            "Local inference"
                        }
                        Text(
                            text = tokPerSec,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        )
                        IconButton(
                            onClick = { onCopyText(message.content) },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy response",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AiStreamingBubble(
    streamingText: String,
    tokenCount: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_streaming_bubble"),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 336.dp),
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = if (tokenCount > 0) "Generating locally • $tokenCount tok" else "Thinking locally…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = if (streamingText.isNotEmpty()) "$streamingText ▌" else "Preparing Gemma 4 context…",
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
internal fun AiEmptyWelcomeView(
    hasActiveWebTab: Boolean,
    activeTabTitle: String?,
    onQuickPromptClick: (String) -> Unit,
    onSummarizeActivePage: () -> Unit,
    onAskAboutActivePage: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp, horizontal = 8.dp)
            .testTag("ai_empty_welcome"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        }
        Text(
            text = "VEYRA Private Local AI",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Powered on-device by Google Gemma 4 E2B and llama.cpp ARM64. Your prompts, chats, and webpage text never leave your phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 420.dp)
        )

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
                    text = "Offline Inference • Zero Cloud Transmission",
                    style = MaterialTheme.typography.labelMedium,
                    color = VeyraSuccessGreen
                )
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
                text = "Try asking locally:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            listOf(
                "Explain DNS-over-HTTPS in simple terms",
                "Write 3 privacy tips for safer everyday browsing",
                "Draft a concise study plan to learn Kotlin coroutines"
            ).forEach { prompt ->
                SuggestionChip(
                    onClick = { onQuickPromptClick(prompt) },
                    label = {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2
                        )
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiConversationHistorySheet(
    conversations: List<AiConversationEntity>,
    activeConversationId: Long?,
    onSelectConversation: (Long) -> Unit,
    onDeleteConversation: (Long) -> Unit,
    onNewChat: () -> Unit,
    onDismiss: () -> Unit
) {
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("ai_history_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Local Chat History",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
                Button(
                    onClick = {
                        onNewChat()
                        onDismiss()
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("ai_history_new_chat_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New chat")
                }
            }

            if (conversations.isEmpty()) {
                Text(
                    text = "No saved local conversations yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(conversations, key = { it.id }) { conv ->
                        val isSelected = conv.id == activeConversationId
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectConversation(conv.id)
                                    onDismiss()
                                }
                                .testTag("ai_history_item_${conv.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = conv.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (conv.lastMessagePreview.isNotBlank()) {
                                        Text(
                                            text = conv.lastMessagePreview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "${conv.messageCount} msgs • ${dateFormat.format(Date(conv.updatedAt))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteConversation(conv.id) },
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("ai_history_delete_${conv.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete conversation",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

enum class WebpageTextAiMode {
    EXPLAIN,
    TRANSLATE
}

@Composable
fun WebpageTextAiDialog(
    mode: WebpageTextAiMode,
    initialText: String,
    pageTitle: String?,
    onDismiss: () -> Unit,
    onConfirmExplain: (String) -> Unit,
    onConfirmTranslate: (String, String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var textValue by remember(initialText, mode) { mutableStateOf(initialText) }
    var targetLanguage by remember(mode) { mutableStateOf("Hindi") }
    val presetLanguages = remember {
        listOf("Hindi", "English", "Spanish", "French", "German", "Japanese", "Arabic", "Tamil", "Bengali")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (mode == WebpageTextAiMode.TRANSLATE) {
                    Icons.Default.Translate
                } else {
                    Icons.Default.AutoAwesome
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (mode == WebpageTextAiMode.TRANSLATE) {
                    "Translate Text Locally"
                } else {
                    "Explain Text Locally"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!pageTitle.isNullOrBlank()) {
                    Text(
                        text = "Page: ${pageTitle.take(60)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    label = { Text("Selected or pasted text") },
                    placeholder = { Text("Highlight text on the page or paste it here…") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_text_action_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = {
                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                            if (clip.isNotEmpty()) {
                                textValue = clip
                            }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Paste")
                    }
                }
                if (mode == WebpageTextAiMode.TRANSLATE) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "Target language",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presetLanguages.forEach { lang ->
                            FilterChip(
                                selected = targetLanguage.equals(lang, ignoreCase = true),
                                onClick = { targetLanguage = lang },
                                label = { Text(lang) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = targetLanguage,
                        onValueChange = { targetLanguage = it },
                        label = { Text("Or enter language") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_translate_language_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = textValue.trim()
                    if (clean.isNotEmpty()) {
                        if (mode == WebpageTextAiMode.TRANSLATE) {
                            onConfirmTranslate(clean, targetLanguage.trim().ifBlank { "English" })
                        } else {
                            onConfirmExplain(clean)
                        }
                    }
                },
                enabled = textValue.isNotBlank(),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("ai_text_action_confirm")
            ) {
                Text(if (mode == WebpageTextAiMode.TRANSLATE) "Translate Offline" else "Explain Offline")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
