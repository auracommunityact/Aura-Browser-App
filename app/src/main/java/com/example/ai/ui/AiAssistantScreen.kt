package com.example.ai.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.assistant.AiAssistantUiState
import com.example.ai.runtime.Phase1RuntimeUiState
import com.example.database.AiConversationEntity
import com.example.database.AiMessageEntity
import com.example.ui.theme.VeyraSuccessGreen

@Composable
fun AiAssistantScreen(
    uiState: AiAssistantUiState,
    runtimeState: Phase1RuntimeUiState,
    conversations: List<AiConversationEntity>,
    activeConversation: AiConversationEntity?,
    messages: List<AiMessageEntity>,
    hasActiveWebTab: Boolean,
    activeTabTitle: String?,
    onBack: () -> Unit,
    onSendMessage: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onNewChat: () -> Unit,
    onClearConversation: () -> Unit,
    onSelectConversation: (Long) -> Unit,
    onDeleteConversation: (Long) -> Unit,
    onDetachWebpageContext: () -> Unit,
    onLoadSavedModel: () -> Unit,
    onStageAndLoadModelUris: (List<android.net.Uri>) -> Unit,
    onUnloadModel: () -> Unit,
    onSummarizeActivePage: () -> Unit,
    onAskAboutActivePage: () -> Unit,
    onConsumeDraftOnError: () -> Unit,
    onDismissBanners: () -> Unit,
    onOpenDownloadCenter: () -> Unit = {},
    onCopiedMessageFeedback: () -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val focusManager = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    var inputText by rememberSaveable { mutableStateOf("") }
    var isHistoryOpen by remember { mutableStateOf(false) }
    var isMoreMenuOpen by remember { mutableStateOf(false) }

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onStageAndLoadModelUris(uris)
        }
    }

    LaunchedEffect(uiState.lastDraftOnError) {
        val draft = uiState.lastDraftOnError
        if (!draft.isNullOrBlank() && inputText.isBlank()) {
            inputText = draft
            onConsumeDraftOnError()
        }
    }

    val showStreamingInThisConversation = uiState.isGenerating &&
        (uiState.activeGenerationConversationId == null ||
            uiState.activeGenerationConversationId == activeConversation?.id)

    LaunchedEffect(messages.size, showStreamingInThisConversation, uiState.streamingResponseText.length) {
        val targetIndex = messages.size + (if (showStreamingInThisConversation) 1 else 0) - 1
        if (targetIndex >= 0) {
            runCatching { listState.animateScrollToItem(targetIndex) }
        }
    }

    fun submitInput() {
        val clean = inputText.trim()
        if (clean.isEmpty() || uiState.isGenerating) return
        inputText = ""
        focusManager.clearFocus()
        onSendMessage(clean)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .testTag("ai_assistant_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .navigationBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            // Top App Bar with Privacy Badge & Actions
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .defaultMinSize(minHeight = 60.dp)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("ai_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back_desc)
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.ai_assistant_title),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = VeyraSuccessGreen.copy(alpha = 0.14f),
                                    modifier = Modifier.testTag("ai_offline_privacy_badge")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = null,
                                            tint = VeyraSuccessGreen,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = "Offline",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = VeyraSuccessGreen
                                        )
                                    }
                                }
                            }
                            Text(
                                text = activeConversation?.title?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.ai_assistant_offline_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = { isHistoryOpen = true },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("ai_history_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = stringResource(R.string.ai_assistant_history)
                            )
                        }

                        IconButton(
                            onClick = onNewChat,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("ai_new_chat_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddComment,
                                contentDescription = stringResource(R.string.ai_assistant_new_chat)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { isMoreMenuOpen = true },
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("ai_more_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.more_options_desc)
                                )
                            }
                            DropdownMenu(
                                expanded = isMoreMenuOpen,
                                onDismissRequest = { isMoreMenuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ai_assistant_clear_chat)) },
                                    leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                                    enabled = messages.isNotEmpty(),
                                    onClick = {
                                        isMoreMenuOpen = false
                                        onClearConversation()
                                    },
                                    modifier = Modifier.testTag("ai_clear_chat_menu_item")
                                )
                                DropdownMenuItem(
                                    text = { Text("AI Download Center") },
                                    leadingIcon = { Icon(Icons.Default.CloudDownload, contentDescription = null) },
                                    onClick = {
                                        isMoreMenuOpen = false
                                        onOpenDownloadCenter()
                                    },
                                    modifier = Modifier.testTag("ai_download_center_menu_item")
                                )
                                DropdownMenuItem(
                                    text = { Text("Select local GGUF / parts") },
                                    leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                                    onClick = {
                                        isMoreMenuOpen = false
                                        modelPickerLauncher.launch(arrayOf("*/*"))
                                    },
                                    modifier = Modifier.testTag("ai_select_gguf_menu_item")
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            // Status / Context / Alert Banners
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiModelStatusCard(
                    runtimeState = runtimeState,
                    onLoadSavedModel = onLoadSavedModel,
                    onSelectModelFiles = { modelPickerLauncher.launch(arrayOf("*/*")) },
                    onUnloadModel = onUnloadModel,
                    onOpenDownloadCenter = onOpenDownloadCenter
                )

                val pageText = activeConversation?.pageContextText
                if (!pageText.isNullOrBlank()) {
                    WebpageContextAttachmentCard(
                        pageTitle = activeConversation.pageTitle,
                        pageUrl = activeConversation.pageUrl,
                        pageTextLength = pageText.length,
                        onDetachContext = onDetachWebpageContext
                    )
                }

                val bannerMsg = uiState.errorBanner ?: uiState.pendingAutoLoadNotice ?: uiState.statusBanner
                if (!bannerMsg.isNullOrBlank()) {
                    val isErr = uiState.errorBanner != null
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isErr) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_status_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = bannerMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isErr) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissBanners,
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss notice",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Messages or Empty Welcome Screen
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("ai_message_list"),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (messages.isEmpty() && !showStreamingInThisConversation) {
                    item(key = "welcome_empty") {
                        AiEmptyWelcomeView(
                            hasActiveWebTab = hasActiveWebTab,
                            activeTabTitle = activeTabTitle,
                            onQuickPromptClick = { prompt ->
                                inputText = ""
                                onSendMessage(prompt)
                            },
                            onSummarizeActivePage = onSummarizeActivePage,
                            onAskAboutActivePage = onAskAboutActivePage
                        )
                    }
                } else {
                    items(messages, key = { it.id }) { msg ->
                        AiChatBubbleItem(
                            message = msg,
                            onCopyText = { textToCopy ->
                                clipboard.setText(AnnotatedString(textToCopy))
                                onCopiedMessageFeedback()
                            }
                        )
                    }

                    if (showStreamingInThisConversation) {
                        item(key = "streaming_bubble") {
                            AiStreamingBubble(
                                streamingText = uiState.streamingResponseText,
                                tokenCount = uiState.streamingTokenCount
                            )
                        }
                    }
                }
            }

            // Bottom Input Composer + Send / Stop Generation CTA
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = if (!activeConversation?.pageContextText.isNullOrBlank()) {
                                    "Ask about this webpage offline…"
                                } else {
                                    "Ask Gemma 4 offline…"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        maxLines = 5,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Send
                        ),
                        keyboardActions = KeyboardActions(onSend = { submitInput() }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_chat_input")
                    )

                    if (uiState.isGenerating) {
                        Surface(
                            onClick = onStopGeneration,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("ai_stop_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = stringResource(R.string.ai_assistant_stop),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    } else {
                        val canSend = inputText.isNotBlank()
                        Surface(
                            onClick = { submitInput() },
                            enabled = canSend,
                            shape = CircleShape,
                            color = if (canSend) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("ai_send_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = stringResource(R.string.ai_assistant_send),
                                    tint = if (canSend) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isHistoryOpen) {
        AiConversationHistorySheet(
            conversations = conversations,
            activeConversationId = activeConversation?.id,
            onSelectConversation = onSelectConversation,
            onDeleteConversation = onDeleteConversation,
            onNewChat = onNewChat,
            onDismiss = { isHistoryOpen = false }
        )
    }
}
