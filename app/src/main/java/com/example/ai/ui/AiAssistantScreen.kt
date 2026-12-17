package com.example.ai.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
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
import com.example.ai.assistant.AiActivityState
import com.example.ai.assistant.AiAssistantUiState
import com.example.ai.assistant.AttachmentProcessingState
import com.example.ai.data.AiModelIdentifiers
import com.example.ai.data.ConversationEntity
import com.example.ai.data.MessageEntity
import com.example.ai.data.MessageGenerationStatus
import com.example.ai.runtime.AIRuntimeDiagnostics
import com.example.ai.runtime.ImagePreprocessor
import com.example.ai.runtime.ModelLoadState
import com.example.ai.runtime.Phase1RuntimeUiState
import com.example.database.AiConversationEntity
import com.example.database.AiMessageEntity
import com.example.designsystem.VeyraLogoMark
import com.example.ui.theme.VeyraSuccessGreen
import kotlinx.coroutines.launch

@Composable
fun AiAssistantScreen(
    uiState: AiAssistantUiState,
    runtimeState: Phase1RuntimeUiState,
    conversations: List<ConversationEntity>,
    activeConversation: ConversationEntity?,
    messages: List<MessageEntity>,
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
    onStageAndLoadModelUris: (List<Uri>) -> Unit,
    onUnloadModel: () -> Unit,
    onSummarizeActivePage: () -> Unit,
    onAskAboutActivePage: () -> Unit,
    onConsumeDraftOnError: () -> Unit,
    onDismissBanners: () -> Unit,
    onOpenDownloadCenter: () -> Unit = {},
    onCopiedMessageFeedback: () -> Unit = {},
    hasOlderMessages: Boolean = false,
    canLoadMoreConversations: Boolean = false,
    onLoadOlderMessages: () -> Unit = {},
    onLoadMoreConversations: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onRenameConversation: (Long, String) -> Unit = { _, _ -> },
    onClearAllConversations: () -> Unit = {},
    onBeginEditMessage: (MessageEntity) -> Unit = {},
    onCancelEditMessage: () -> Unit = {},
    onRegenerateResponse: (MessageEntity) -> Unit = {},
    onAttachLocalFile: (Uri) -> Unit = {},
    onClearPendingAttachment: () -> Unit = {},
    onAttachPhotoUri: (Uri) -> Unit = {},
    onAttachPhotoUris: ((List<Uri>) -> Unit)? = null,
    onRemovePendingImageAt: ((Int) -> Unit)? = null,
    onClearPendingImageAttachment: () -> Unit = {},
    onAttachVideoUri: (Uri) -> Unit = {},
    onClearPendingVideoAttachment: () -> Unit = {},
    onRetryPendingAttachment: () -> Unit = {},
    onDismissAttachmentError: () -> Unit = {},
    onOpenSafeUrl: ((String) -> Unit)? = null,
    runtimeDiagnostics: AIRuntimeDiagnostics? = null
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    BackHandler {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else {
            onBack()
        }
    }

    val focusManager = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    var inputText by rememberSaveable { mutableStateOf("") }
    var isMoreMenuOpen by remember { mutableStateOf(false) }
    var showRenameActiveDialog by remember { mutableStateOf(false) }
    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onStageAndLoadModelUris(uris)
        }
    }

    val documentAttachmentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onAttachLocalFile(uri)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(ImagePreprocessor.MAX_MULTI_IMAGE_COUNT)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val batchCallback = onAttachPhotoUris
            if (batchCallback != null) {
                batchCallback(uris)
            } else {
                onAttachPhotoUri(uris.first())
            }
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachVideoUri(uri)
        }
    }

    LaunchedEffect(uiState.lastDraftOnError) {
        val draft = uiState.lastDraftOnError
        if (!draft.isNullOrBlank() && inputText.isBlank()) {
            inputText = draft
            onConsumeDraftOnError()
        }
    }

    LaunchedEffect(uiState.editingMessage?.id) {
        val editing = uiState.editingMessage
        if (editing != null) {
            inputText = editing.content
        }
    }

    val showStreamingInThisConversation = uiState.isGenerating &&
        (uiState.activeGenerationConversationId == null ||
            uiState.activeGenerationConversationId == activeConversation?.id)

    val displayedMessages = remember(messages, showStreamingInThisConversation, uiState.activeStreamingMessageId) {
        if (!showStreamingInThisConversation) {
            messages
        } else {
            val activeStreamId = uiState.activeStreamingMessageId
            messages.filterNot { msg ->
                (activeStreamId != null && msg.id == activeStreamId) ||
                    MessageGenerationStatus.fromDb(msg.generationStatus) == MessageGenerationStatus.STREAMING
            }
        }
    }

    val isNearBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            if (total <= 1) {
                true
            } else {
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 2
            }
        }
    }

    LaunchedEffect(displayedMessages.size, showStreamingInThisConversation) {
        val targetIndex = displayedMessages.size + (if (showStreamingInThisConversation) 1 else 0) +
            (if (hasOlderMessages) 1 else 0) - 1
        if (targetIndex >= 0 && isNearBottom) {
            runCatching { listState.animateScrollToItem(targetIndex) }
        }
    }

    val effectivePendingImages = remember(uiState.pendingImageAttachments, uiState.pendingImageAttachment) {
        uiState.pendingImageAttachments.ifEmpty { listOfNotNull(uiState.pendingImageAttachment) }
    }
    val pendingVideo = uiState.pendingVideoAttachment

    fun submitInput() {
        val clean = inputText.trim()
        val hasMedia = effectivePendingImages.isNotEmpty() || pendingVideo != null
        val isProcessingMedia = uiState.attachmentProcessing is AttachmentProcessingState.Processing
        if ((clean.isEmpty() && !hasMedia) || uiState.isGenerating || isProcessingMedia) return
        inputText = ""
        focusManager.clearFocus()
        onSendMessage(clean)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AiNavigationDrawerSheet(
                conversations = conversations,
                activeConversationId = activeConversation?.id,
                searchQuery = uiState.conversationSearchQuery,
                canLoadMoreConversations = canLoadMoreConversations,
                onSearchQueryChange = onSearchQueryChange,
                onNewChat = onNewChat,
                onSelectConversation = onSelectConversation,
                onRenameConversation = onRenameConversation,
                onDeleteConversation = onDeleteConversation,
                onClearAllConversations = onClearAllConversations,
                onLoadMoreConversations = onLoadMoreConversations,
                onCloseDrawer = { scope.launch { drawerState.close() } }
            )
        }
    ) {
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
                    .widthIn(max = 820.dp)
                    .navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            ) {
                // Top Navigation Bar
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
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("ai_drawer_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Open conversation drawer"
                                )
                            }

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

                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                VeyraLogoMark(size = 28.dp, cornerRadius = 8.dp)
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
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
                                        val statusBadgeLabel = when {
                                            uiState.isGenerating -> "Generating…"
                                            runtimeState.modelState is ModelLoadState.Loading ||
                                                runtimeState.modelState is ModelLoadState.Staging -> "Initializing…"
                                            runtimeState.modelState is ModelLoadState.Ready -> "AI Ready"
                                            else -> "Hybrid"
                                        }
                                        val isStatusAccent = uiState.isGenerating ||
                                            runtimeState.modelState is ModelLoadState.Loading ||
                                            runtimeState.modelState is ModelLoadState.Staging
                                        val badgeTint = if (isStatusAccent) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            VeyraSuccessGreen
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = badgeTint.copy(alpha = 0.14f),
                                            modifier = Modifier.testTag("ai_offline_privacy_badge")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Lock,
                                                    contentDescription = null,
                                                    tint = badgeTint,
                                                    modifier = Modifier.size(10.dp)
                                                )
                                                Text(
                                                    text = statusBadgeLabel,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                                    color = badgeTint
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = uiState.activeModelDisplayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("ai_top_model_label")
                                    )
                                }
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
                                    if (activeConversation != null) {
                                        DropdownMenuItem(
                                            text = { Text("Rename conversation") },
                                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                            onClick = {
                                                isMoreMenuOpen = false
                                                showRenameActiveDialog = true
                                            },
                                            modifier = Modifier.testTag("ai_rename_chat_menu_item")
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ai_assistant_clear_chat)) },
                                        leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                                        enabled = displayedMessages.isNotEmpty(),
                                        onClick = {
                                            isMoreMenuOpen = false
                                            onClearConversation()
                                        },
                                        modifier = Modifier.testTag("ai_clear_chat_menu_item")
                                    )
                                    if (hasActiveWebTab) {
                                        DropdownMenuItem(
                                            text = { Text("Summarize active webpage") },
                                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                                            onClick = {
                                                isMoreMenuOpen = false
                                                onSummarizeActivePage()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Ask AI about active webpage") },
                                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                                            onClick = {
                                                isMoreMenuOpen = false
                                                onAskAboutActivePage()
                                            }
                                        )
                                    }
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
                                    DropdownMenuItem(
                                        text = { Text("AI Chat Privacy & Storage") },
                                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                                        onClick = {
                                            isMoreMenuOpen = false
                                            showPrivacyDialog = true
                                        },
                                        modifier = Modifier.testTag("ai_privacy_info_menu_item")
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }

                // Clean Context / Alert Banners (technical runtime controls stay in Settings -> AI Diagnostics)
                val pageText = activeConversation?.pageContextText
                val bannerMsg = uiState.errorBanner ?: uiState.statusBanner
                val showNonGenPill = !uiState.isGenerating &&
                    (uiState.activityState == AiActivityState.SEARCHING ||
                        uiState.activityState == AiActivityState.READING_PAGE)

                if (!pageText.isNullOrBlank() || showNonGenPill || !bannerMsg.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!pageText.isNullOrBlank() && activeConversation != null) {
                            WebpageContextAttachmentCard(
                                pageTitle = activeConversation.pageTitle,
                                pageUrl = activeConversation.pageUrl,
                                pageTextLength = pageText.length,
                                onDetachContext = onDetachWebpageContext
                            )
                        }

                        if (showNonGenPill) {
                            AiActivityStatusPill(
                                activityState = uiState.activityState,
                                activityDetail = uiState.activityDetail
                            )
                        }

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
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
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
                }

                // Messages + Scroll-to-Bottom Floating CTA
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("ai_message_list"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (hasOlderMessages) {
                            item(key = "load_older_messages") {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    OutlinedButton(
                                        onClick = onLoadOlderMessages,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("ai_load_older_messages_button")
                                    ) {
                                        Text("Load older messages")
                                    }
                                }
                            }
                        }

                        if (displayedMessages.isEmpty() && !showStreamingInThisConversation) {
                            item(key = "welcome_empty") {
                                AiEmptyWelcomeView(
                                    hasActiveWebTab = hasActiveWebTab,
                                    activeTabTitle = activeTabTitle,
                                    isModelAvailableOnDevice = !runtimeState.selectedModelPath.isNullOrBlank() ||
                                        runtimeState.isInstalledFromDownloadCenter,
                                    onQuickPromptClick = { prompt ->
                                        inputText = ""
                                        onSendMessage(prompt)
                                    },
                                    onSummarizeActivePage = onSummarizeActivePage,
                                    onAskAboutActivePage = onAskAboutActivePage,
                                    onOpenDownloadCenter = onOpenDownloadCenter
                                )
                            }
                        } else {
                            items(displayedMessages, key = { it.id }) { msg ->
                                AiChatBubbleItem(
                                    message = msg,
                                    isGenerating = uiState.isGenerating,
                                    onCopyText = { textToCopy ->
                                        clipboard.setText(AnnotatedString(textToCopy))
                                        onCopiedMessageFeedback()
                                    },
                                    onCopyCode = { code ->
                                        clipboard.setText(AnnotatedString(code))
                                        onCopiedMessageFeedback()
                                    },
                                    onEditMessage = onBeginEditMessage,
                                    onRegenerateResponse = onRegenerateResponse,
                                    onOpenSafeUrl = onOpenSafeUrl
                                )
                            }

                            if (showStreamingInThisConversation) {
                                item(key = "streaming_bubble") {
                                    AiStreamingBubble(
                                        streamingText = uiState.streamingResponseText,
                                        tokenCount = uiState.streamingTokenCount,
                                        activityState = uiState.activityState,
                                        activityDetail = uiState.activityDetail,
                                        onCopyCode = { code ->
                                            clipboard.setText(AnnotatedString(code))
                                            onCopiedMessageFeedback()
                                        },
                                        onOpenSafeUrl = onOpenSafeUrl
                                    )
                                }
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isNearBottom && (displayedMessages.isNotEmpty() || showStreamingInThisConversation),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp)
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                scope.launch {
                                    val target = displayedMessages.size + (if (showStreamingInThisConversation) 1 else 0) +
                                        (if (hasOlderMessages) 1 else 0) - 1
                                    if (target >= 0) {
                                        runCatching { listState.animateScrollToItem(target) }
                                    }
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("ai_scroll_to_bottom_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = "Scroll to bottom"
                            )
                        }
                    }
                }

                // Bottom ChatGPT-style Composer
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        AnimatedVisibility(visible = uiState.editingMessage != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Editing message (replaces replies below)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        onCancelEditMessage()
                                        inputText = ""
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("ai_cancel_edit_button")
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }

                        val attachmentProcessing = uiState.attachmentProcessing
                        AnimatedVisibility(visible = attachmentProcessing is AttachmentProcessingState.Processing) {
                            val proc = attachmentProcessing as? AttachmentProcessingState.Processing
                            if (proc != null) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                        .testTag("ai_attachment_progress_bar"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = proc.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (proc.progress != null) {
                                        LinearProgressIndicator(
                                            progress = { proc.progress.coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = attachmentProcessing is AttachmentProcessingState.Failed) {
                            val fail = attachmentProcessing as? AttachmentProcessingState.Failed
                            if (fail != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.errorContainer)
                                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                                        .testTag("ai_attachment_error_bar"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = fail.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (fail.canRetry) {
                                        TextButton(
                                            onClick = onRetryPendingAttachment,
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("ai_retry_attachment_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text("Retry")
                                        }
                                    }
                                    IconButton(
                                        onClick = onDismissAttachmentError,
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            .testTag("ai_dismiss_attachment_error_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Dismiss attachment error",
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = effectivePendingImages.isNotEmpty()) {
                            if (effectivePendingImages.size == 1) {
                                val pendingImage = effectivePendingImages.first()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                                        .testTag("ai_pending_image_preview_bar"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    LocalFileThumbnailImage(
                                        filePath = pendingImage.localPreviewPath,
                                        contentDescription = "Selected photo preview",
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pendingImage.displayName,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${pendingImage.width}×${pendingImage.height} • Gemma 4 Vision",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (onRemovePendingImageAt != null && uiState.pendingImageAttachments.isNotEmpty()) {
                                                onRemovePendingImageAt(0)
                                            } else {
                                                onClearPendingImageAttachment()
                                            }
                                        },
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            .testTag("ai_remove_pending_image_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove attached photo",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else if (effectivePendingImages.size > 1) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                                        .testTag("ai_pending_image_preview_bar"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${effectivePendingImages.size} photos attached • Gemma 4 Vision",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        TextButton(
                                            onClick = onClearPendingImageAttachment,
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("ai_remove_pending_image_button")
                                        ) {
                                            Text("Clear all")
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        effectivePendingImages.forEachIndexed { idx, img ->
                                            Box(
                                                modifier = Modifier.testTag("ai_pending_image_thumb_$idx")
                                            ) {
                                                LocalFileThumbnailImage(
                                                    filePath = img.localPreviewPath,
                                                    contentDescription = img.displayName,
                                                    modifier = Modifier
                                                        .size(56.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                )
                                                IconButton(
                                                    onClick = {
                                                        if (onRemovePendingImageAt != null) {
                                                            onRemovePendingImageAt(idx)
                                                        } else {
                                                            onClearPendingImageAttachment()
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                        .testTag("ai_remove_pending_image_$idx")
                                                ) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = Color.Black.copy(alpha = 0.65f)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Close,
                                                            contentDescription = "Remove ${img.displayName}",
                                                            tint = Color.White,
                                                            modifier = Modifier
                                                                .padding(3.dp)
                                                                .size(12.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = pendingVideo != null) {
                            if (pendingVideo != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                                        .testTag("ai_pending_video_preview_bar"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box {
                                        LocalFileThumbnailImage(
                                            filePath = pendingVideo.localThumbnailPath,
                                            contentDescription = "Selected video preview",
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color.Black.copy(alpha = 0.72f),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(2.dp)
                                        ) {
                                            Text(
                                                text = pendingVideo.durationLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Videocam,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = pendingVideo.displayName,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = "${pendingVideo.durationLabel} • ${pendingVideo.frames.size} frames • Gemma 4 Vision",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    IconButton(
                                        onClick = onClearPendingVideoAttachment,
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            .testTag("ai_remove_pending_video_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove attached video",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        val attachment = uiState.pendingAttachment
                        AnimatedVisibility(visible = attachment != null) {
                            if (attachment != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AttachFile,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "${attachment.fileName} (${attachment.charCount} chars)",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = onClearPendingAttachment,
                                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove attachment",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(
                                onClick = { showAttachmentSheet = true },
                                enabled = !uiState.isGenerating,
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("ai_attachment_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Attach webpage, media, or local file"
                                )
                            }

                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                placeholder = {
                                    Text(
                                        text = when {
                                            uiState.editingMessage != null -> "Edit your message…"
                                            !activeConversation?.pageContextText.isNullOrBlank() -> "Ask about this webpage…"
                                            pendingVideo != null -> "Ask about this video…"
                                            effectivePendingImages.isNotEmpty() -> "Ask about attached photo(s)…"
                                            else -> "Message VEYRA AI or paste a URL…"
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
                                val canSend = (inputText.isNotBlank() ||
                                    effectivePendingImages.isNotEmpty() ||
                                    pendingVideo != null) &&
                                    attachmentProcessing !is AttachmentProcessingState.Processing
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
        }
    }

    if (showAttachmentSheet) {
        AiAttachmentOptionsSheet(
            hasActiveWebTab = hasActiveWebTab,
            activeTabTitle = activeTabTitle,
            hasVisionProjectorInstalled = !runtimeState.visionProjectorPath.isNullOrBlank(),
            onAttachActiveWebpage = onAskAboutActivePage,
            onPickLocalDocument = {
                documentAttachmentLauncher.launch(
                    arrayOf("text/*", "application/json", "application/xml", "*/*")
                )
            },
            onPickPhoto = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onPickVideo = {
                videoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
            },
            onOpenDownloadCenter = onOpenDownloadCenter,
            onDismiss = { showAttachmentSheet = false }
        )
    }

    if (showRenameActiveDialog && activeConversation != null) {
        RenameConversationDialog(
            initialTitle = activeConversation.title,
            onConfirm = { updated ->
                onRenameConversation(activeConversation.id, updated)
                showRenameActiveDialog = false
            },
            onDismiss = { showRenameActiveDialog = false }
        )
    }

    if (showPrivacyDialog) {
        AiPrivacyInfoDialog(
            onClearAllChats = onClearAllConversations,
            onDismiss = { showPrivacyDialog = false }
        )
    }
}

@JvmName("AiAssistantScreenLegacy")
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
    onStageAndLoadModelUris: (List<Uri>) -> Unit,
    onUnloadModel: () -> Unit,
    onSummarizeActivePage: () -> Unit,
    onAskAboutActivePage: () -> Unit,
    onConsumeDraftOnError: () -> Unit,
    onDismissBanners: () -> Unit,
    onOpenDownloadCenter: () -> Unit = {},
    onCopiedMessageFeedback: () -> Unit = {}
) {
    val mappedConvs = remember(conversations) {
        conversations.map { conv ->
            ConversationEntity(
                id = conv.id,
                title = conv.title,
                modelId = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
                createdAt = conv.createdAt,
                updatedAt = conv.updatedAt,
                pageUrl = conv.pageUrl,
                pageTitle = conv.pageTitle,
                pageContextText = conv.pageContextText,
                lastMessagePreview = conv.lastMessagePreview,
                messageCount = conv.messageCount
            )
        }
    }
    val mappedActive = remember(activeConversation) {
        activeConversation?.let { conv ->
            ConversationEntity(
                id = conv.id,
                title = conv.title,
                modelId = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
                createdAt = conv.createdAt,
                updatedAt = conv.updatedAt,
                pageUrl = conv.pageUrl,
                pageTitle = conv.pageTitle,
                pageContextText = conv.pageContextText,
                lastMessagePreview = conv.lastMessagePreview,
                messageCount = conv.messageCount
            )
        }
    }
    val mappedMessages = remember(messages) {
        messages.map { msg ->
            MessageEntity(
                id = msg.id,
                conversationId = msg.conversationId,
                role = msg.role,
                content = msg.content,
                modelId = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
                generationStatus = if (msg.isCancelled) {
                    MessageGenerationStatus.STOPPED.dbValue
                } else {
                    MessageGenerationStatus.COMPLETED.dbValue
                },
                actionType = msg.actionType,
                sourceSnippet = msg.sourceSnippet,
                targetLanguage = msg.targetLanguage,
                promptTokens = msg.promptTokens,
                generatedTokens = msg.generatedTokens,
                prefillMs = msg.prefillMs,
                decodeMs = msg.decodeMs,
                isCancelled = msg.isCancelled,
                timestamp = msg.timestamp
            )
        }
    }

    AiAssistantScreen(
        uiState = uiState,
        runtimeState = runtimeState,
        conversations = mappedConvs,
        activeConversation = mappedActive,
        messages = mappedMessages,
        hasActiveWebTab = hasActiveWebTab,
        activeTabTitle = activeTabTitle,
        onBack = onBack,
        onSendMessage = onSendMessage,
        onStopGeneration = onStopGeneration,
        onNewChat = onNewChat,
        onClearConversation = onClearConversation,
        onSelectConversation = onSelectConversation,
        onDeleteConversation = onDeleteConversation,
        onDetachWebpageContext = onDetachWebpageContext,
        onLoadSavedModel = onLoadSavedModel,
        onStageAndLoadModelUris = onStageAndLoadModelUris,
        onUnloadModel = onUnloadModel,
        onSummarizeActivePage = onSummarizeActivePage,
        onAskAboutActivePage = onAskAboutActivePage,
        onConsumeDraftOnError = onConsumeDraftOnError,
        onDismissBanners = onDismissBanners,
        onOpenDownloadCenter = onOpenDownloadCenter,
        onCopiedMessageFeedback = onCopiedMessageFeedback
    )
}
