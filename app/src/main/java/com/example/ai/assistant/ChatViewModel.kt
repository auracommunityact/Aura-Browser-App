package com.example.ai.assistant

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.data.AiActionType
import com.example.ai.data.AiConversationRepository
import com.example.ai.data.AiMessageRole
import com.example.ai.data.AiModelIdentifiers
import com.example.ai.data.ChatRepository
import com.example.ai.data.ConversationEntity
import com.example.ai.data.MessageEntity
import com.example.ai.data.MessageGenerationStatus
import com.example.ai.data.VeyraAiChatDatabase
import com.example.ai.orchestrator.AiOrchestrator
import com.example.ai.runtime.AIRuntimeDiagnostics
import com.example.ai.runtime.AIRuntimeLifecycleState
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.ImagePreprocessor
import com.example.ai.runtime.ModelLoadState
import com.example.ai.runtime.PendingImageAttachment
import com.example.ai.runtime.PendingVideoAttachment
import com.example.ai.runtime.Phase1RuntimeUiState
import com.example.ai.runtime.RgbImagePayload
import com.example.ai.runtime.VideoFrameExtractor
import com.example.reader.ExtractedArticle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Calendar

enum class ConversationDateBucket(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    PREVIOUS_7_DAYS("Previous 7 Days"),
    PREVIOUS_30_DAYS("Previous 30 Days"),
    OLDER("Older")
}

data class ConversationDateSection(
    val bucket: ConversationDateBucket,
    val items: List<ConversationEntity>
)

data class LocalDocumentAttachment(
    val fileName: String,
    val textContent: String,
    val charCount: Int,
    val byteSize: Long
)

enum class AiActivityState(val label: String) {
    IDLE("Ready"),
    THINKING("Thinking…"),
    SEARCHING("Searching the web…"),
    READING_PAGE("Reading webpage…"),
    PROCESSING_IMAGE("Processing media…"),
    GENERATING("Generating…"),
    COMPLETED("Completed"),
    ERROR("Error"),
    CANCELLED("Stopped")
}

sealed interface AttachmentProcessingState {
    data object Idle : AttachmentProcessingState
    data class Processing(
        val label: String,
        val progress: Float? = null
    ) : AttachmentProcessingState
    data class Failed(
        val message: String,
        val canRetry: Boolean = false
    ) : AttachmentProcessingState
}

data class AiAssistantUiState(
    val isGenerating: Boolean = false,
    val activityState: AiActivityState = AiActivityState.IDLE,
    val activityDetail: String? = null,
    val activeGenerationConversationId: Long? = null,
    val activeStreamingMessageId: Long? = null,
    val streamingResponseText: String = "",
    val streamingTokenCount: Int = 0,
    val pendingAutoLoadNotice: String? = null,
    val errorBanner: String? = null,
    val statusBanner: String? = null,
    val lastDraftOnError: String? = null,
    val conversationSearchQuery: String = "",
    val editingMessage: MessageEntity? = null,
    val pendingAttachment: LocalDocumentAttachment? = null,
    val pendingImageAttachment: PendingImageAttachment? = null,
    val pendingImageAttachments: List<PendingImageAttachment> = emptyList(),
    val pendingVideoAttachment: PendingVideoAttachment? = null,
    val attachmentProcessing: AttachmentProcessingState = AttachmentProcessingState.Idle,
    val activeModelDisplayName: String = AiModelIdentifiers.GEMMA_4_E2B_DISPLAY,
    val enableWebSearch: Boolean = true
)

typealias ChatUiState = AiAssistantUiState

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel private constructor(
    private val appContext: Context,
    private val runtimeManager: GemmaRuntimeManager,
    private val repository: ChatRepository,
    private val runLegacyMigrationOnInit: Boolean,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    customOrchestrator: AiOrchestrator? = null
) : ViewModel() {

    constructor(
        appContext: Context,
        runtimeManager: GemmaRuntimeManager = GemmaRuntimeManager.getInstance(appContext),
        repository: ChatRepository = VeyraAiChatDatabase.getInstance(appContext).let { db ->
            ChatRepository(db.conversationDao(), db.messageDao())
        }
    ) : this(
        appContext = appContext.applicationContext,
        runtimeManager = runtimeManager,
        repository = repository,
        runLegacyMigrationOnInit = true
    )

    constructor(
        appContext: Context,
        runtimeManager: GemmaRuntimeManager,
        repository: ChatRepository,
        aiOrchestrator: AiOrchestrator
    ) : this(
        appContext = appContext.applicationContext,
        runtimeManager = runtimeManager,
        repository = repository,
        runLegacyMigrationOnInit = false,
        customOrchestrator = aiOrchestrator
    )

    constructor(
        appContext: Context,
        runtimeManager: GemmaRuntimeManager,
        repository: AiConversationRepository
    ) : this(
        appContext = appContext.applicationContext,
        runtimeManager = runtimeManager,
        repository = ChatRepository.fromLegacyRepository(repository),
        runLegacyMigrationOnInit = false
    )

    private val _activeConversationId = MutableStateFlow<Long?>(null)
    val activeConversationId: StateFlow<Long?> = _activeConversationId.asStateFlow()

    private val _conversationSearchQuery = MutableStateFlow("")
    private val _conversationLimit = MutableStateFlow(CONVERSATION_PAGE_SIZE)
    private val _messageWindowLimit = MutableStateFlow(MESSAGE_PAGE_SIZE)

    val conversations: StateFlow<List<ConversationEntity>> = combine(
        _conversationSearchQuery,
        _conversationLimit
    ) { query, limit -> query to limit }
        .flatMapLatest { (query, limit) ->
            if (query.isBlank()) {
                repository.observeConversations(limit)
            } else {
                repository.searchConversations(query, limit)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val activeConversation: StateFlow<ConversationEntity?> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else repository.observeConversation(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    val messages: StateFlow<List<MessageEntity>> = combine(
        _activeConversationId,
        _messageWindowLimit
    ) { id, window -> id to window }
        .flatMapLatest { (id, window) ->
            if (id == null) flowOf(emptyList()) else repository.observeRecentMessages(id, window)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val totalMessageCount: StateFlow<Int> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(0) else repository.observeTotalMessageCount(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)

    val hasOlderMessages: StateFlow<Boolean> = combine(messages, totalMessageCount) { loaded, total ->
        total > loaded.size
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    val canLoadMoreConversations: StateFlow<Boolean> = combine(
        conversations,
        _conversationLimit
    ) { list, limit ->
        list.size >= limit
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    val runtimeState: StateFlow<Phase1RuntimeUiState> = runtimeManager.uiState
    val lifecycleState: StateFlow<AIRuntimeLifecycleState> = runtimeManager.lifecycleState
    val runtimeDiagnostics: StateFlow<AIRuntimeDiagnostics> = runtimeManager.diagnostics

    private val _uiState = MutableStateFlow(AiAssistantUiState())
    val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

    private val aiOrchestrator = customOrchestrator ?: AiOrchestrator(appContext, runtimeManager)

    private var activeGenerationJob: Job? = null
    private var attachmentProcessingJob: Job? = null
    private var lastRetryAction: (() -> Unit)? = null

    override fun onCleared() {
        attachmentProcessingJob?.cancel()
        super.onCleared()
    }

    init {
        runtimeManager.refreshDiagnostics()
        viewModelScope.launch {
            if (runLegacyMigrationOnInit) {
                runCatching {
                    val encryptedDb = VeyraAiChatDatabase.getInstance(appContext)
                    VeyraAiChatDatabase.migrateLegacyChatsIfNeeded(appContext, encryptedDb)
                }
            }
            runCatching { repository.recoverInterruptedGenerations() }
            if (_activeConversationId.value == null) {
                val latest = repository.getLatestConversation()
                if (latest != null) {
                    _activeConversationId.value = latest.id
                }
            }
        }
    }

    fun onAiScreenOpened() {
        val currentLifecycle = runtimeManager.onAiScreenOpened()
        val rt = runtimeManager.uiState.value
        if (currentLifecycle == AIRuntimeLifecycleState.NOT_LOADED &&
            !rt.selectedModelPath.isNullOrBlank() &&
            rt.capability.canAttemptLoad
        ) {
            runtimeManager.loadSavedModelIfPresent()
        }
        val modelLabel = when (val st = runtimeManager.uiState.value.modelState) {
            is ModelLoadState.Ready -> st.model.fileName.removeSuffix(".gguf")
            else -> AiModelIdentifiers.GEMMA_4_E2B_DISPLAY
        }
        _uiState.update { it.copy(activeModelDisplayName = modelLabel) }
    }

    fun refreshRuntimeStatus() {
        runtimeManager.refreshDiagnostics()
        val modelLabel = when (val st = runtimeManager.uiState.value.modelState) {
            is ModelLoadState.Ready -> st.model.fileName.removeSuffix(".gguf")
            else -> AiModelIdentifiers.GEMMA_4_E2B_DISPLAY
        }
        _uiState.update { it.copy(activeModelDisplayName = modelLabel) }
    }

    fun loadSavedOrDiscoveredModel() {
        _uiState.update { it.copy(errorBanner = null) }
        val started = runtimeManager.loadSavedModelIfPresent()
        if (!started) {
            _uiState.update {
                it.copy(
                    errorBanner = "Offline AI model is not installed yet. Download it via AI Helper Download Center."
                )
            }
        }
    }

    fun stageAndLoadModelUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _uiState.update { it.copy(errorBanner = null) }
        runtimeManager.stageAndLoadFromUris(uris)
    }

    fun unloadModel() {
        stopGeneration()
        runtimeManager.unloadModel()
    }

    fun dismissBanners() {
        _uiState.update { it.copy(errorBanner = null, statusBanner = null, pendingAutoLoadNotice = null) }
    }

    fun updateConversationSearchQuery(query: String) {
        _conversationSearchQuery.value = query
        _uiState.update { it.copy(conversationSearchQuery = query) }
    }

    fun loadMoreConversations() {
        _conversationLimit.update { it + CONVERSATION_PAGE_SIZE }
    }

    fun loadOlderMessages() {
        _messageWindowLimit.update { it + MESSAGE_PAGE_SIZE }
    }

    fun startNewChat() {
        viewModelScope.launch {
            val currentId = _activeConversationId.value
            val current = currentId?.let { repository.getConversation(it) }
            if (current != null && current.messageCount == 0 && current.pageContextText.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        errorBanner = null,
                        lastDraftOnError = null,
                        editingMessage = null,
                        pendingAttachment = null,
                        pendingImageAttachment = null,
                        pendingImageAttachments = emptyList(),
                        pendingVideoAttachment = null,
                        attachmentProcessing = AttachmentProcessingState.Idle,
                        activityState = if (it.isGenerating) it.activityState else AiActivityState.IDLE,
                        activityDetail = if (it.isGenerating) it.activityDetail else null
                    )
                }
                return@launch
            }
            val newId = repository.createConversation()
            _messageWindowLimit.value = MESSAGE_PAGE_SIZE
            _activeConversationId.value = newId
            _uiState.update {
                it.copy(
                    errorBanner = null,
                    lastDraftOnError = null,
                    editingMessage = null,
                    pendingAttachment = null,
                    pendingImageAttachment = null,
                    pendingImageAttachments = emptyList(),
                    pendingVideoAttachment = null,
                    attachmentProcessing = AttachmentProcessingState.Idle,
                    activityState = if (it.isGenerating) it.activityState else AiActivityState.IDLE,
                    activityDetail = if (it.isGenerating) it.activityDetail else null
                )
            }
        }
    }

    fun selectConversation(conversationId: Long) {
        _messageWindowLimit.value = MESSAGE_PAGE_SIZE
        _activeConversationId.value = conversationId
        _uiState.update {
            it.copy(
                errorBanner = null,
                editingMessage = null,
                pendingAttachment = null,
                pendingImageAttachment = null,
                pendingImageAttachments = emptyList(),
                pendingVideoAttachment = null,
                attachmentProcessing = AttachmentProcessingState.Idle
            )
        }
    }

    fun renameConversation(conversationId: Long, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.renameConversation(conversationId, clean)
            _uiState.update { it.copy(statusBanner = "Conversation renamed") }
        }
    }

    fun deleteConversation(conversationId: Long) {
        viewModelScope.launch {
            val deletingActive = _activeConversationId.value == conversationId
            if (deletingActive && _uiState.value.activeGenerationConversationId == conversationId) {
                stopGeneration()
            }
            repository.deleteConversation(conversationId)
            if (deletingActive) {
                val fallback = repository.getLatestConversation()
                _messageWindowLimit.value = MESSAGE_PAGE_SIZE
                _activeConversationId.value = fallback?.id
            }
            _uiState.update {
                it.copy(
                    editingMessage = if (it.editingMessage?.conversationId == conversationId) null else it.editingMessage,
                    statusBanner = "Conversation deleted"
                )
            }
        }
    }

    fun clearActiveConversation() {
        val convId = _activeConversationId.value ?: return
        viewModelScope.launch {
            if (_uiState.value.activeGenerationConversationId == convId) {
                stopGeneration()
            }
            repository.clearConversationMessages(convId)
            _messageWindowLimit.value = MESSAGE_PAGE_SIZE
            _uiState.update {
                it.copy(
                    editingMessage = null,
                    statusBanner = "Conversation cleared"
                )
            }
        }
    }

    fun clearAllConversations() {
        viewModelScope.launch {
            if (_uiState.value.isGenerating) {
                stopGeneration()
            }
            activeGenerationJob?.cancel()
            withContext(ioDispatcher) {
                repository.deleteAllConversations()
                ImagePreprocessor.clearSavedImages(appContext)
            }
            _activeConversationId.value = null
            _messageWindowLimit.value = MESSAGE_PAGE_SIZE
            _uiState.update {
                it.copy(
                    isGenerating = false,
                    activityState = AiActivityState.IDLE,
                    activityDetail = null,
                    activeGenerationConversationId = null,
                    activeStreamingMessageId = null,
                    streamingResponseText = "",
                    streamingTokenCount = 0,
                    editingMessage = null,
                    pendingAttachment = null,
                    pendingImageAttachment = null,
                    pendingImageAttachments = emptyList(),
                    pendingVideoAttachment = null,
                    attachmentProcessing = AttachmentProcessingState.Idle,
                    errorBanner = null,
                    statusBanner = "All local AI conversations deleted"
                )
            }
        }
    }

    fun attachActiveWebpageContext(
        pageUrl: String,
        pageTitle: String,
        article: ExtractedArticle?
    ) {
        val cleanUrl = pageUrl.trim()
        if (cleanUrl.isBlank()) return
        if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            return
        }
        viewModelScope.launch {
            val cleanTitle = pageTitle.trim()
                .ifBlank { article?.title?.trim().orEmpty() }
                .ifBlank {
                    com.example.search.SearchUrlResolver.extractHost(cleanUrl)
                        .ifBlank { "Current webpage" }
                }
            val extractedText = article?.let { LocalAiPromptBuilder.formatArticleForContext(it) }.orEmpty()
            val contextText = extractedText.ifBlank {
                "Active browser page: $cleanTitle\nURL: $cleanUrl"
            }

            val currentId = _activeConversationId.value
            val current = currentId?.let { repository.getConversation(it) }
            if (current != null &&
                (current.messageCount == 0 || current.pageUrl.equals(cleanUrl, ignoreCase = true))
            ) {
                repository.attachOrClearPageContext(
                    conversationId = current.id,
                    pageUrl = cleanUrl,
                    pageTitle = cleanTitle,
                    pageContextText = contextText
                )
            } else {
                val newId = repository.createConversation(
                    title = "Page: ${cleanTitle.take(46)}",
                    pageUrl = cleanUrl,
                    pageTitle = cleanTitle,
                    pageContextText = contextText
                )
                _messageWindowLimit.value = MESSAGE_PAGE_SIZE
                _activeConversationId.value = newId
            }
            _uiState.update {
                it.copy(
                    errorBanner = null,
                    statusBanner = null
                )
            }
        }
    }

    fun detachActiveWebpageContext() {
        val convId = _activeConversationId.value ?: return
        viewModelScope.launch {
            repository.attachOrClearPageContext(
                conversationId = convId,
                pageUrl = null,
                pageTitle = null,
                pageContextText = null
            )
            _uiState.update { it.copy(statusBanner = "Webpage context detached") }
        }
    }

    fun attachLocalTextFile(uri: Uri) {
        viewModelScope.launch {
            val loaded = withContext(ioDispatcher) {
                readBoundedLocalTextAttachment(appContext, uri)
            }
            loaded.onSuccess { attachment ->
                _uiState.update {
                    it.copy(
                        pendingAttachment = attachment,
                        errorBanner = null,
                        statusBanner = "Attached \"${attachment.fileName}\" locally (${attachment.charCount} chars)"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorBanner = err.message ?: "Could not read attached local file.")
                }
            }
        }
    }

    fun clearPendingAttachment() {
        _uiState.update { it.copy(pendingAttachment = null) }
    }

    fun attachImageUri(uri: Uri) {
        attachImageUris(listOf(uri))
    }

    fun attachImageUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        attachmentProcessingJob?.cancel()
        lastRetryAction = { attachImageUris(uris) }
        attachmentProcessingJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activityState = AiActivityState.PROCESSING_IMAGE,
                    activityDetail = "Preparing ${if (uris.size > 1) "${uris.size} photos" else "photo"}…",
                    attachmentProcessing = AttachmentProcessingState.Processing(
                        label = if (uris.size > 1) "Preparing ${uris.size} photos…" else "Preparing photo…",
                        progress = 0.05f
                    ),
                    errorBanner = null
                )
            }

            val processed = withContext(ioDispatcher) {
                ImagePreprocessor.preprocessMultipleUris(
                    context = appContext,
                    uris = uris
                ) { completed, total, currentName ->
                    val frac = if (total > 0) (completed.toFloat() / total.toFloat()).coerceIn(0.05f, 0.95f) else null
                    _uiState.update {
                        it.copy(
                            activityDetail = "Preparing $currentName (${completed + 1}/$total)…",
                            attachmentProcessing = AttachmentProcessingState.Processing(
                                label = "Preparing $currentName…",
                                progress = frac
                            )
                        )
                    }
                }
            }

            processed.onSuccess { batch ->
                val merged = (_uiState.value.pendingImageAttachments + batch.attachments)
                    .distinctBy { it.localPreviewPath }
                    .take(ImagePreprocessor.MAX_MULTI_IMAGE_COUNT)
                val warningBanner = if (batch.failures.isNotEmpty()) {
                    "Skipped ${batch.failures.size} file(s): ${batch.failures.first()}"
                } else {
                    null
                }
                _uiState.update {
                    it.copy(
                        pendingImageAttachments = merged,
                        pendingImageAttachment = merged.firstOrNull(),
                        pendingVideoAttachment = null,
                        attachmentProcessing = AttachmentProcessingState.Idle,
                        activityState = if (it.isGenerating) it.activityState else AiActivityState.IDLE,
                        activityDetail = null,
                        errorBanner = warningBanner
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val message = err.message ?: "Unable to process selected image."
                _uiState.update {
                    it.copy(
                        activityState = if (it.isGenerating) it.activityState else AiActivityState.IDLE,
                        activityDetail = null,
                        attachmentProcessing = AttachmentProcessingState.Failed(
                            message = message,
                            canRetry = true
                        ),
                        errorBanner = null
                    )
                }
            }
        }
    }

    fun attachVideoUri(uri: Uri) {
        attachmentProcessingJob?.cancel()
        lastRetryAction = { attachVideoUri(uri) }
        attachmentProcessingJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activityState = AiActivityState.PROCESSING_IMAGE,
                    activityDetail = "Extracting video keyframes…",
                    attachmentProcessing = AttachmentProcessingState.Processing(
                        label = "Extracting video frames…",
                        progress = 0.05f
                    ),
                    errorBanner = null
                )
            }

            val extracted = withContext(ioDispatcher) {
                VideoFrameExtractor.extractVideoFrames(
                    context = appContext,
                    uri = uri,
                    onProgress = { step, total, detail ->
                        val frac = if (total > 0) (step.toFloat() / total.toFloat()).coerceIn(0.05f, 0.95f) else null
                        _uiState.update {
                            it.copy(
                                activityDetail = detail,
                                attachmentProcessing = AttachmentProcessingState.Processing(
                                    label = detail,
                                    progress = frac
                                )
                            )
                        }
                    }
                )
            }

            extracted.onSuccess { videoAttachment ->
                _uiState.update {
                    it.copy(
                        pendingVideoAttachment = videoAttachment,
                        pendingImageAttachments = emptyList(),
                        pendingImageAttachment = null,
                        attachmentProcessing = AttachmentProcessingState.Idle,
                        activityState = if (it.isGenerating) it.activityState else AiActivityState.IDLE,
                        activityDetail = null,
                        errorBanner = null
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val message = err.message ?: "Unable to process selected video."
                _uiState.update {
                    it.copy(
                        activityState = if (it.isGenerating) it.activityState else AiActivityState.IDLE,
                        activityDetail = null,
                        attachmentProcessing = AttachmentProcessingState.Failed(
                            message = message,
                            canRetry = true
                        ),
                        errorBanner = null
                    )
                }
            }
        }
    }

    fun retryPendingAttachment() {
        val retry = lastRetryAction ?: return
        retry()
    }

    fun dismissAttachmentError() {
        lastRetryAction = null
        attachmentProcessingJob?.cancel()
        _uiState.update {
            it.copy(
                attachmentProcessing = AttachmentProcessingState.Idle,
                activityState = if (it.isGenerating) it.activityState else AiActivityState.IDLE,
                activityDetail = null
            )
        }
    }

    fun removePendingImageAttachment(index: Int) {
        _uiState.update { current ->
            val currentList = current.pendingImageAttachments.ifEmpty {
                listOfNotNull(current.pendingImageAttachment)
            }
            val updated = currentList.filterIndexed { i, _ -> i != index }
            current.copy(
                pendingImageAttachments = updated,
                pendingImageAttachment = updated.firstOrNull()
            )
        }
    }

    fun clearPendingImageAttachment() {
        _uiState.update {
            it.copy(
                pendingImageAttachments = emptyList(),
                pendingImageAttachment = null
            )
        }
    }

    fun clearPendingVideoAttachment() {
        _uiState.update { it.copy(pendingVideoAttachment = null) }
    }

    fun beginEditingMessage(message: MessageEntity) {
        if (_uiState.value.isGenerating) return
        if (AiMessageRole.fromDb(message.role) != AiMessageRole.USER) return
        _uiState.update {
            it.copy(
                editingMessage = message,
                errorBanner = null
            )
        }
    }

    fun cancelEditingMessage() {
        _uiState.update { it.copy(editingMessage = null) }
    }

    fun submitEditedUserMessage(userMessageId: Long, updatedContent: String) {
        val clean = updatedContent.trim()
        if (clean.isEmpty()) return
        if (_uiState.value.isGenerating) {
            _uiState.update {
                it.copy(statusBanner = "Wait for current response to finish or tap Stop first.")
            }
            return
        }
        val convId = _activeConversationId.value ?: return

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            _uiState.update { it.copy(editingMessage = null, errorBanner = null, statusBanner = null) }
            val ready = ensureModelReadyForTurn()
            if (!ready) {
                _uiState.update {
                    it.copy(
                        errorBanner = modelNotReadyErrorMessage(),
                        lastDraftOnError = clean
                    )
                }
                return@launch
            }

            val prepared = repository.prepareEditUserMessage(
                conversationId = convId,
                userMessageId = userMessageId,
                updatedContent = clean
            ) ?: return@launch
            val (updatedUser, priorHistory) = prepared
            val conv = repository.getConversation(convId)
            val builtPrompt = buildPromptForMessage(
                promptText = updatedUser.content,
                conversation = conv,
                priorHistory = priorHistory,
                attachment = _uiState.value.pendingAttachment
            )
            _uiState.update { it.copy(pendingAttachment = null) }
            executeAssistantReplyTurn(
                conversationId = convId,
                actionType = AiActionType.fromDb(updatedUser.actionType),
                builtPrompt = builtPrompt
            )
        }
    }

    fun regenerateResponse(assistantMessageId: Long) {
        if (_uiState.value.isGenerating) {
            _uiState.update {
                it.copy(statusBanner = "Wait for current response to finish or tap Stop first.")
            }
            return
        }
        val convId = _activeConversationId.value ?: return

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            _uiState.update { it.copy(errorBanner = null, statusBanner = null) }
            val ready = ensureModelReadyForTurn()
            if (!ready) {
                _uiState.update { it.copy(errorBanner = modelNotReadyErrorMessage()) }
                return@launch
            }

            val prepared = repository.prepareRegenerateTurn(
                conversationId = convId,
                assistantMessageId = assistantMessageId
            ) ?: return@launch
            val (precedingUser, priorHistory) = prepared
            val conv = repository.getConversation(convId)
            val action = AiActionType.fromDb(precedingUser.actionType)
            val pageContext = conv?.pageContextText
            val builtPrompt = when {
                action == AiActionType.SUMMARIZE_PAGE && !pageContext.isNullOrBlank() -> {
                    LocalAiPromptBuilder.buildSummarizePagePrompt(
                        pageTitle = conv.pageTitle,
                        pageUrl = conv.pageUrl,
                        pageText = pageContext
                    )
                }
                action == AiActionType.EXPLAIN_TEXT && !precedingUser.sourceSnippet.isNullOrBlank() -> {
                    LocalAiPromptBuilder.buildExplainTextPrompt(
                        selectedText = precedingUser.sourceSnippet,
                        pageTitle = conv?.pageTitle
                    )
                }
                action == AiActionType.TRANSLATE_TEXT && !precedingUser.sourceSnippet.isNullOrBlank() -> {
                    LocalAiPromptBuilder.buildTranslateTextPrompt(
                        selectedText = precedingUser.sourceSnippet,
                        targetLanguage = precedingUser.targetLanguage ?: "English"
                    )
                }
                else -> buildPromptForMessage(
                    promptText = precedingUser.content,
                    conversation = conv,
                    priorHistory = priorHistory,
                    attachment = null
                )
            }

            val reloadImagePayload = if (!precedingUser.attachmentImageUri.isNullOrBlank()) {
                withContext(ioDispatcher) {
                    ImagePreprocessor.loadRgbPayloadFromLocalPath(precedingUser.attachmentImageUri).getOrNull()
                }
            } else {
                null
            }

            executeAssistantReplyTurn(
                conversationId = convId,
                actionType = action,
                builtPrompt = builtPrompt,
                imagePayload = reloadImagePayload
            )
        }
    }

    fun sendUserMessage(rawPrompt: String) {
        val stateSnapshot = _uiState.value
        val pendingImages = stateSnapshot.pendingImageAttachments.ifEmpty {
            listOfNotNull(stateSnapshot.pendingImageAttachment)
        }
        val pendingVideo = stateSnapshot.pendingVideoAttachment

        val clean = rawPrompt.trim().ifBlank {
            when {
                pendingVideo != null -> "Analyze this video and describe what happens across the sampled frames."
                pendingImages.size > 1 -> "Analyze and describe these ${pendingImages.size} images concisely."
                pendingImages.size == 1 -> "Analyze and describe this image concisely."
                else -> ""
            }
        }
        if (clean.isEmpty()) return

        val editing = stateSnapshot.editingMessage
        if (editing != null) {
            submitEditedUserMessage(editing.id, clean)
            return
        }

        if (stateSnapshot.isGenerating) {
            _uiState.update {
                it.copy(statusBanner = "Please wait or tap Stop before sending another message.")
            }
            return
        }

        val attachment = stateSnapshot.pendingAttachment

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val existingConv = _activeConversationId.value?.let { repository.getConversation(it) }
            val convId = existingConv?.id ?: repository.createConversation().also {
                _activeConversationId.value = it
            }
            val conv = repository.getConversation(convId)
            val hasPageContext = !conv?.pageContextText.isNullOrBlank()
            val actionType = if (hasPageContext) AiActionType.ASK_PAGE else AiActionType.CHAT

            val priorMessages = repository.getAllMessages(convId)
            val builtPrompt = buildPromptForMessage(
                promptText = clean,
                conversation = conv,
                priorHistory = priorMessages,
                attachment = attachment
            )

            val mediaLabel = when {
                pendingVideo != null -> "${pendingVideo.displayName} (${pendingVideo.durationLabel}, ${pendingVideo.frames.size} frames)"
                pendingImages.size > 1 -> "${pendingImages.size} photos (${pendingImages.first().displayName})"
                pendingImages.size == 1 -> pendingImages.first().displayName
                else -> attachment?.fileName
            }
            val mediaPreviewPath = pendingVideo?.localThumbnailPath ?: pendingImages.firstOrNull()?.localPreviewPath

            executeNewUserAndAssistantTurn(
                conversationId = convId,
                userDisplayContent = clean,
                actionType = actionType,
                builtPrompt = builtPrompt,
                attachmentLabel = mediaLabel,
                attachmentImageUri = mediaPreviewPath,
                imagePayloads = pendingImages.map { it.rgbPayload },
                videoAttachment = pendingVideo,
                restoreDraftIfUnready = rawPrompt.trim()
            )
        }
    }

    fun summarizeWebpage(
        pageUrl: String,
        pageTitle: String,
        article: ExtractedArticle
    ) {
        if (_uiState.value.isGenerating) {
            _uiState.update {
                it.copy(statusBanner = "Wait for current response to finish or tap Stop first.")
            }
            return
        }
        val formattedText = LocalAiPromptBuilder.formatArticleForContext(article)
        if (formattedText.isBlank()) {
            _uiState.update { it.copy(errorBanner = "Could not extract readable text from this webpage.") }
            return
        }

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val cleanTitle = pageTitle.ifBlank { article.title }.ifBlank { "Webpage" }
            val convId = repository.createConversation(
                title = "Summary: ${cleanTitle.take(44)}",
                pageUrl = pageUrl,
                pageTitle = cleanTitle,
                pageContextText = formattedText
            )
            _messageWindowLimit.value = MESSAGE_PAGE_SIZE
            _activeConversationId.value = convId

            val built = LocalAiPromptBuilder.buildSummarizePagePrompt(
                pageTitle = cleanTitle,
                pageUrl = pageUrl,
                pageText = formattedText
            )

            executeNewUserAndAssistantTurn(
                conversationId = convId,
                userDisplayContent = "Summarize this page ($cleanTitle)",
                actionType = AiActionType.SUMMARIZE_PAGE,
                builtPrompt = built
            )
        }
    }

    fun prepareAskAboutPage(
        pageUrl: String,
        pageTitle: String,
        article: ExtractedArticle,
        initialQuestion: String? = null
    ) {
        val formattedText = LocalAiPromptBuilder.formatArticleForContext(article)
        if (formattedText.isBlank()) {
            _uiState.update { it.copy(errorBanner = "Could not extract readable text from this webpage.") }
            return
        }
        viewModelScope.launch {
            val cleanTitle = pageTitle.ifBlank { article.title }.ifBlank { "Webpage" }
            val convId = repository.createConversation(
                title = "Page: ${cleanTitle.take(46)}",
                pageUrl = pageUrl,
                pageTitle = cleanTitle,
                pageContextText = formattedText
            )
            _messageWindowLimit.value = MESSAGE_PAGE_SIZE
            _activeConversationId.value = convId
            if (!initialQuestion.isNullOrBlank()) {
                sendUserMessage(initialQuestion)
            } else {
                _uiState.update {
                    it.copy(statusBanner = "Webpage attached locally — ask any question about \"$cleanTitle\".")
                }
            }
        }
    }

    fun explainSelectedText(
        selectedText: String,
        pageUrl: String? = null,
        pageTitle: String? = null
    ) {
        val cleanText = selectedText.trim()
        if (cleanText.isEmpty()) {
            _uiState.update { it.copy(errorBanner = "Select or enter some text to explain.") }
            return
        }
        if (_uiState.value.isGenerating) {
            _uiState.update { it.copy(statusBanner = "Wait for current response to finish or tap Stop first.") }
            return
        }

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val convId = repository.createConversation(
                title = "Explain: ${cleanText.take(42)}",
                pageUrl = pageUrl,
                pageTitle = pageTitle,
                pageContextText = null
            )
            _messageWindowLimit.value = MESSAGE_PAGE_SIZE
            _activeConversationId.value = convId

            val built = LocalAiPromptBuilder.buildExplainTextPrompt(
                selectedText = cleanText,
                pageTitle = pageTitle
            )

            executeNewUserAndAssistantTurn(
                conversationId = convId,
                userDisplayContent = "Explain selected text",
                actionType = AiActionType.EXPLAIN_TEXT,
                builtPrompt = built,
                sourceSnippet = cleanText.take(1_600)
            )
        }
    }

    fun translateSelectedText(
        selectedText: String,
        targetLanguage: String,
        pageUrl: String? = null,
        pageTitle: String? = null
    ) {
        val cleanText = selectedText.trim()
        val cleanLang = targetLanguage.trim().ifBlank { "English" }
        if (cleanText.isEmpty()) {
            _uiState.update { it.copy(errorBanner = "Select or enter some text to translate.") }
            return
        }
        if (_uiState.value.isGenerating) {
            _uiState.update { it.copy(statusBanner = "Wait for current response to finish or tap Stop first.") }
            return
        }

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val convId = repository.createConversation(
                title = "Translate ($cleanLang): ${cleanText.take(32)}",
                pageUrl = pageUrl,
                pageTitle = pageTitle,
                pageContextText = null
            )
            _messageWindowLimit.value = MESSAGE_PAGE_SIZE
            _activeConversationId.value = convId

            val built = LocalAiPromptBuilder.buildTranslateTextPrompt(
                selectedText = cleanText,
                targetLanguage = cleanLang
            )

            executeNewUserAndAssistantTurn(
                conversationId = convId,
                userDisplayContent = "Translate to $cleanLang",
                actionType = AiActionType.TRANSLATE_TEXT,
                builtPrompt = built,
                sourceSnippet = cleanText.take(1_600),
                targetLanguage = cleanLang
            )
        }
    }

    fun stopGeneration() {
        runtimeManager.cancelGeneration()
    }

    fun consumeLastDraftOnError() {
        _uiState.update { it.copy(lastDraftOnError = null) }
    }

    private fun buildPromptForMessage(
        promptText: String,
        conversation: ConversationEntity?,
        priorHistory: List<MessageEntity>,
        attachment: LocalDocumentAttachment?
    ): BuiltLocalPrompt {
        val pageContext = conversation?.pageContextText
        return if (!pageContext.isNullOrBlank()) {
            LocalAiPromptBuilder.buildAskAboutPagePrompt(
                question = promptText,
                pageTitle = conversation.pageTitle,
                pageUrl = conversation.pageUrl,
                pageText = pageContext,
                pageHistoryMessages = priorHistory,
                attachedDocumentLabel = attachment?.fileName,
                attachedDocumentText = attachment?.textContent
            )
        } else {
            LocalAiPromptBuilder.buildChatPrompt(
                userMessage = promptText,
                historyMessages = priorHistory,
                attachedDocumentLabel = attachment?.fileName,
                attachedDocumentText = attachment?.textContent
            )
        }
    }

    private suspend fun executeNewUserAndAssistantTurn(
        conversationId: Long,
        userDisplayContent: String,
        actionType: AiActionType,
        builtPrompt: BuiltLocalPrompt,
        sourceSnippet: String? = null,
        targetLanguage: String? = null,
        attachmentLabel: String? = null,
        attachmentImageUri: String? = null,
        imagePayload: RgbImagePayload? = null,
        imagePayloads: List<RgbImagePayload> = emptyList(),
        videoAttachment: PendingVideoAttachment? = null,
        restoreDraftIfUnready: String? = null
    ) {
        _uiState.update {
            it.copy(
                errorBanner = null,
                statusBanner = null,
                activityState = AiActivityState.THINKING,
                activityDetail = "Preparing context…"
            )
        }

        val ready = ensureModelReadyForTurn()
        if (!ready) {
            _uiState.update {
                it.copy(
                    activityState = AiActivityState.ERROR,
                    activityDetail = null,
                    errorBanner = modelNotReadyErrorMessage(),
                    lastDraftOnError = restoreDraftIfUnready,
                    pendingAutoLoadNotice = null
                )
            }
            return
        }

        val resolvedImages = if (imagePayloads.isNotEmpty()) imagePayloads else listOfNotNull(imagePayload)
        if ((resolvedImages.isNotEmpty() || videoAttachment != null) &&
            runtimeManager.uiState.value.visionProjectorPath.isNullOrBlank()
        ) {
            _uiState.update {
                it.copy(
                    activityState = AiActivityState.ERROR,
                    activityDetail = null,
                    errorBanner = "Visual analysis addon is not installed yet. Download it in AI Helper Download Center to analyze images or videos.",
                    lastDraftOnError = restoreDraftIfUnready
                )
            }
            return
        }

        val activeModelId = activeModelId()
        repository.appendMessage(
            conversationId = conversationId,
            role = AiMessageRole.USER,
            content = userDisplayContent,
            modelId = activeModelId,
            generationStatus = MessageGenerationStatus.COMPLETED,
            actionType = actionType,
            sourceSnippet = sourceSnippet,
            targetLanguage = targetLanguage,
            attachmentLabel = attachmentLabel,
            attachmentImageUri = attachmentImageUri
        )
        _uiState.update {
            it.copy(
                pendingAttachment = null,
                pendingImageAttachment = null,
                pendingImageAttachments = emptyList(),
                pendingVideoAttachment = null,
                attachmentProcessing = AttachmentProcessingState.Idle
            )
        }

        executeAssistantReplyTurn(
            conversationId = conversationId,
            actionType = actionType,
            builtPrompt = builtPrompt,
            modelId = activeModelId,
            imagePayloads = resolvedImages,
            videoAttachment = videoAttachment
        )
    }

    private suspend fun executeAssistantReplyTurn(
        conversationId: Long,
        actionType: AiActionType,
        builtPrompt: BuiltLocalPrompt,
        modelId: String = activeModelId(),
        imagePayload: RgbImagePayload? = null,
        imagePayloads: List<RgbImagePayload> = emptyList(),
        videoAttachment: PendingVideoAttachment? = null
    ) {
        val resolvedImages = if (imagePayloads.isNotEmpty()) imagePayloads else listOfNotNull(imagePayload)
        val hasMedia = resolvedImages.isNotEmpty() || videoAttachment != null

        val placeholderId = repository.beginAssistantPlaceholder(
            conversationId = conversationId,
            modelId = modelId,
            actionType = actionType
        )

        _uiState.update {
            it.copy(
                isGenerating = true,
                activityState = if (hasMedia) {
                    AiActivityState.PROCESSING_IMAGE
                } else {
                    AiActivityState.THINKING
                },
                activityDetail = when {
                    videoAttachment != null -> "Analyzing ${videoAttachment.frames.size} video frames…"
                    resolvedImages.size > 1 -> "Analyzing ${resolvedImages.size} photos…"
                    resolvedImages.size == 1 -> "Analyzing photo…"
                    else -> "Thinking…"
                },
                activeGenerationConversationId = conversationId,
                activeStreamingMessageId = placeholderId,
                streamingResponseText = "",
                streamingTokenCount = 0,
                pendingAutoLoadNotice = null,
                errorBanner = null
            )
        }

        try {
            val orchestrated = when {
                videoAttachment != null -> executeVideoMultimodalOrchestration(
                    video = videoAttachment,
                    builtPrompt = builtPrompt
                )
                resolvedImages.size > 1 -> executeMultiImageOrchestration(
                    images = resolvedImages,
                    builtPrompt = builtPrompt
                )
                else -> aiOrchestrator.executeOrchestratedQuery(
                    userPrompt = builtPrompt.userPrompt,
                    enableWebSearch = true,
                    systemPrompt = builtPrompt.systemPrompt,
                    maxTokens = builtPrompt.maxTokens,
                    temperature = builtPrompt.temperature,
                    imagePayload = resolvedImages.firstOrNull(),
                    onActivityStateChanged = { st, detail ->
                        _uiState.update {
                            it.copy(activityState = st, activityDetail = detail)
                        }
                    },
                    onStreamingText = { partialText, count ->
                        _uiState.update {
                            if (partialText.isNotEmpty()) {
                                it.copy(
                                    activityState = AiActivityState.GENERATING,
                                    activityDetail = null,
                                    streamingResponseText = partialText,
                                    streamingTokenCount = count
                                )
                            } else {
                                it.copy(
                                    streamingResponseText = "",
                                    streamingTokenCount = count
                                )
                            }
                        }
                    }
                )
            }

            val result = orchestrated.generationResult
            val sourcesJson = com.example.ai.browsing.SourceManager.serializeSourcesToJson(orchestrated.citations)

            when {
                result.errorMessage != null -> {
                    if (result.outputText.isNotBlank()) {
                        repository.finalizeAssistantPlaceholder(
                            conversationId = conversationId,
                            placeholderMessageId = placeholderId,
                            content = result.outputText,
                            generationStatus = MessageGenerationStatus.ERROR,
                            modelId = modelId,
                            actionType = actionType,
                            sourcesJson = sourcesJson,
                            promptTokens = result.stats.promptTokens,
                            generatedTokens = result.stats.generatedTokens,
                            prefillMs = result.stats.prefillMs,
                            decodeMs = result.stats.decodeMs,
                            isCancelled = true
                        )
                    } else if (placeholderId != null) {
                        repository.finalizeAssistantPlaceholder(
                            conversationId = conversationId,
                            placeholderMessageId = placeholderId,
                            content = result.errorMessage,
                            generationStatus = MessageGenerationStatus.ERROR,
                            modelId = modelId,
                            actionType = actionType,
                            sourcesJson = sourcesJson,
                            isCancelled = false
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            activityState = AiActivityState.ERROR,
                            activityDetail = null,
                            activeGenerationConversationId = null,
                            activeStreamingMessageId = null,
                            streamingResponseText = "",
                            streamingTokenCount = 0,
                            errorBanner = result.errorMessage
                        )
                    }
                }

                result.wasCancelled -> {
                    val savedText = result.outputText.ifBlank { "[Generation stopped]" }
                    repository.finalizeAssistantPlaceholder(
                        conversationId = conversationId,
                        placeholderMessageId = placeholderId,
                        content = savedText,
                        generationStatus = MessageGenerationStatus.STOPPED,
                        modelId = modelId,
                        actionType = actionType,
                        sourcesJson = sourcesJson,
                        promptTokens = result.stats.promptTokens,
                        generatedTokens = result.stats.generatedTokens,
                        prefillMs = result.stats.prefillMs,
                        decodeMs = result.stats.decodeMs,
                        isCancelled = true
                    )
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            activityState = AiActivityState.CANCELLED,
                            activityDetail = null,
                            activeGenerationConversationId = null,
                            activeStreamingMessageId = null,
                            streamingResponseText = "",
                            streamingTokenCount = 0,
                            statusBanner = "Generation stopped"
                        )
                    }
                }

                else -> {
                    val sanitizedContent = com.example.ai.runtime.ReasoningResponseFilter
                        .sanitizeFinalText(result.outputText)
                        .ifBlank {
                            "No response tokens were generated for that prompt."
                        }
                    repository.finalizeAssistantPlaceholder(
                        conversationId = conversationId,
                        placeholderMessageId = placeholderId,
                        content = sanitizedContent,
                        generationStatus = MessageGenerationStatus.COMPLETED,
                        modelId = modelId,
                        actionType = actionType,
                        sourcesJson = sourcesJson,
                        promptTokens = result.stats.promptTokens,
                        generatedTokens = result.stats.generatedTokens,
                        prefillMs = result.stats.prefillMs,
                        decodeMs = result.stats.decodeMs,
                        isCancelled = false
                    )
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            activityState = AiActivityState.COMPLETED,
                            activityDetail = null,
                            activeGenerationConversationId = null,
                            activeStreamingMessageId = null,
                            streamingResponseText = "",
                            streamingTokenCount = 0
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            if (placeholderId != null) {
                runCatching {
                    val partial = _uiState.value.streamingResponseText.ifBlank { "[Generation stopped]" }
                    repository.finalizeAssistantPlaceholder(
                        conversationId = conversationId,
                        placeholderMessageId = placeholderId,
                        content = partial,
                        generationStatus = MessageGenerationStatus.STOPPED,
                        modelId = modelId,
                        actionType = actionType,
                        isCancelled = true
                    )
                }
            }
            _uiState.update {
                it.copy(
                    isGenerating = false,
                    activityState = AiActivityState.CANCELLED,
                    activityDetail = null,
                    activeGenerationConversationId = null,
                    activeStreamingMessageId = null,
                    streamingResponseText = "",
                    streamingTokenCount = 0
                )
            }
            throw ce
        } catch (t: Throwable) {
            if (placeholderId != null) {
                runCatching {
                    repository.finalizeAssistantPlaceholder(
                        conversationId = conversationId,
                        placeholderMessageId = placeholderId,
                        content = t.message ?: "Local inference failed unexpectedly.",
                        generationStatus = MessageGenerationStatus.ERROR,
                        modelId = modelId,
                        actionType = actionType
                    )
                }
            }
            _uiState.update {
                it.copy(
                    isGenerating = false,
                    activityState = AiActivityState.ERROR,
                    activityDetail = null,
                    activeGenerationConversationId = null,
                    activeStreamingMessageId = null,
                    streamingResponseText = "",
                    streamingTokenCount = 0,
                    errorBanner = t.message ?: "Local inference failed unexpectedly."
                )
            }
        }
    }

    private suspend fun executeMultiImageOrchestration(
        images: List<RgbImagePayload>,
        builtPrompt: BuiltLocalPrompt
    ): com.example.ai.orchestrator.OrchestratedResult {
        val observations = mutableListOf<String>()
        for ((index, img) in images.withIndex()) {
            _uiState.update {
                it.copy(
                    activityState = AiActivityState.PROCESSING_IMAGE,
                    activityDetail = "Analyzing photo ${index + 1}/${images.size}…"
                )
            }
            val perImageResult = runtimeManager.runAssistantGeneration(
                userPrompt = "Describe all key objects, text, colors, and details visible in photo ${index + 1} accurately in 2-4 factual sentences.",
                systemPrompt = "You are VEYRA AI vision analyzer. Describe strictly what appears in this photo. Output only the direct description with no internal thinking.",
                maxTokens = 160,
                temperature = 0.15f,
                imagePayload = img,
                onStreamingText = { _, _ -> }
            )
            if (perImageResult.errorMessage != null || perImageResult.wasCancelled) {
                return com.example.ai.orchestrator.OrchestratedResult(
                    generationResult = perImageResult,
                    citations = emptyList()
                )
            }
            val cleanNote = com.example.ai.runtime.ReasoningResponseFilter.sanitizeFinalText(perImageResult.outputText)
            observations.add("Photo ${index + 1}: ${cleanNote.ifBlank { "(no description extracted)" }}")
        }

        val synthesisPrompt = buildString {
            appendLine(builtPrompt.userPrompt.trim())
            appendLine()
            appendLine("=== VISUAL OBSERVATIONS FROM ${images.size} ATTACHED PHOTOS ===")
            observations.forEach { appendLine(it) }
            appendLine("=== END VISUAL OBSERVATIONS ===")
            append("Answer the user's request accurately by synthesizing all photos above.")
        }

        return aiOrchestrator.executeOrchestratedQuery(
            userPrompt = synthesisPrompt,
            enableWebSearch = true,
            systemPrompt = builtPrompt.systemPrompt,
            maxTokens = builtPrompt.maxTokens,
            temperature = builtPrompt.temperature,
            imagePayload = null,
            hasMediaContext = true,
            onActivityStateChanged = { st, detail ->
                _uiState.update { it.copy(activityState = st, activityDetail = detail) }
            },
            onStreamingText = { partialText, count ->
                _uiState.update {
                    if (partialText.isNotEmpty()) {
                        it.copy(
                            activityState = AiActivityState.GENERATING,
                            activityDetail = null,
                            streamingResponseText = partialText,
                            streamingTokenCount = count
                        )
                    } else {
                        it.copy(streamingResponseText = "", streamingTokenCount = count)
                    }
                }
            }
        )
    }

    private suspend fun executeVideoMultimodalOrchestration(
        video: PendingVideoAttachment,
        builtPrompt: BuiltLocalPrompt
    ): com.example.ai.orchestrator.OrchestratedResult {
        val frameNotes = mutableListOf<String>()
        val total = video.frames.size
        for ((idx, frame) in video.frames.withIndex()) {
            _uiState.update {
                it.copy(
                    activityState = AiActivityState.PROCESSING_IMAGE,
                    activityDetail = "Analyzing video frame ${idx + 1}/$total (${frame.timestampLabel})…"
                )
            }
            val frameResult = runtimeManager.runAssistantGeneration(
                userPrompt = "Describe what is visible in this video frame captured at ${frame.timestampLabel} (out of total video duration ${video.durationLabel}). Be concrete and concise (2-3 sentences). User question context: ${builtPrompt.userPrompt.take(180)}",
                systemPrompt = "You are VEYRA AI video frame analyzer. Describe strictly what is visible in this extracted frame. Do not invent unseen motion. Output only the direct visual description.",
                maxTokens = 150,
                temperature = 0.15f,
                imagePayload = frame.rgbPayload,
                onStreamingText = { _, _ -> }
            )
            if (frameResult.errorMessage != null || frameResult.wasCancelled) {
                return com.example.ai.orchestrator.OrchestratedResult(
                    generationResult = frameResult,
                    citations = emptyList()
                )
            }
            val cleanNote = com.example.ai.runtime.ReasoningResponseFilter.sanitizeFinalText(frameResult.outputText)
            frameNotes.add("[${frame.timestampLabel}] ${cleanNote.ifBlank { "(unclear frame)" }}")
        }

        val synthesisPrompt = buildString {
            appendLine(builtPrompt.userPrompt.trim())
            appendLine()
            appendLine("=== EXTRACTED VIDEO FRAMES SUMMARY (${video.displayName}, Duration: ${video.durationLabel}, Frames sampled: $total) ===")
            frameNotes.forEach { appendLine(it) }
            appendLine("=== END EXTRACTED VIDEO FRAMES ===")
            append("Answer based strictly on the extracted video frames and timestamps above. Mention relevant timestamps naturally and do not invent events outside the sampled frames.")
        }

        return aiOrchestrator.executeOrchestratedQuery(
            userPrompt = synthesisPrompt,
            enableWebSearch = true,
            systemPrompt = builtPrompt.systemPrompt,
            maxTokens = builtPrompt.maxTokens,
            temperature = builtPrompt.temperature,
            imagePayload = null,
            hasMediaContext = true,
            onActivityStateChanged = { st, detail ->
                _uiState.update { it.copy(activityState = st, activityDetail = detail) }
            },
            onStreamingText = { partialText, count ->
                _uiState.update {
                    if (partialText.isNotEmpty()) {
                        it.copy(
                            activityState = AiActivityState.GENERATING,
                            activityDetail = null,
                            streamingResponseText = partialText,
                            streamingTokenCount = count
                        )
                    } else {
                        it.copy(streamingResponseText = "", streamingTokenCount = count)
                    }
                }
            }
        )
    }

    private fun activeModelId(): String {
        val ready = runtimeManager.uiState.value.modelState as? ModelLoadState.Ready
        return ready?.model?.fileName?.ifBlank { AiModelIdentifiers.GEMMA_4_E2B_Q4_0 }
            ?: AiModelIdentifiers.GEMMA_4_E2B_Q4_0
    }

    private fun modelNotReadyErrorMessage(): String {
        return when (val latestState = runtimeManager.uiState.value.modelState) {
            is ModelLoadState.Error -> "${latestState.kind.uiTitle}: ${latestState.message}"
            else -> "Offline AI Helper is not ready yet. Install it in AI Helper Download Center."
        }
    }

    private suspend fun ensureModelReadyForTurn(): Boolean {
        val current = runtimeManager.uiState.value.modelState
        if (current is ModelLoadState.Ready) return true
        if (current is ModelLoadState.Unloaded) {
            val started = runtimeManager.loadSavedModelIfPresent()
            if (!started) return false
        } else if (current is ModelLoadState.Error) {
            return false
        }

        val settled = runtimeManager.uiState.first {
            it.modelState is ModelLoadState.Ready ||
                it.modelState is ModelLoadState.Error ||
                it.modelState is ModelLoadState.Unloaded
        }
        return settled.modelState is ModelLoadState.Ready
    }

    companion object {
        const val CONVERSATION_PAGE_SIZE = 40
        const val MESSAGE_PAGE_SIZE = 40
        private const val MAX_ATTACHMENT_READ_BYTES = 48 * 1024
        private const val MAX_ATTACHMENT_CHARS = 12_000

        fun groupConversationsByDate(
            conversations: List<ConversationEntity>,
            nowMillis: Long = System.currentTimeMillis()
        ): List<ConversationDateSection> {
            if (conversations.isEmpty()) return emptyList()
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startOfToday = cal.timeInMillis
            val dayMs = 86_400_000L
            val startOfYesterday = startOfToday - dayMs
            val startOf7Days = startOfToday - (7L * dayMs)
            val startOf30Days = startOfToday - (30L * dayMs)

            val grouped = conversations.groupBy { conv ->
                val ts = conv.updatedAt
                when {
                    ts >= startOfToday -> ConversationDateBucket.TODAY
                    ts >= startOfYesterday -> ConversationDateBucket.YESTERDAY
                    ts >= startOf7Days -> ConversationDateBucket.PREVIOUS_7_DAYS
                    ts >= startOf30Days -> ConversationDateBucket.PREVIOUS_30_DAYS
                    else -> ConversationDateBucket.OLDER
                }
            }
            return ConversationDateBucket.entries.mapNotNull { bucket ->
                val list = grouped[bucket].orEmpty()
                if (list.isEmpty()) null else ConversationDateSection(bucket, list)
            }
        }

        internal fun readBoundedLocalTextAttachment(
            context: Context,
            uri: Uri
        ): Result<LocalDocumentAttachment> = runCatching {
            val resolver = context.contentResolver
            var displayName = "attachment.txt"
            var declaredSize = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        displayName = c.getString(nameIdx)?.trim()?.ifBlank { displayName } ?: displayName
                    }
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) {
                        declaredSize = c.getLong(sizeIdx)
                    }
                }
            }

            val bytes = resolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (total < MAX_ATTACHMENT_READ_BYTES) {
                    val toRead = minOf(buf.size, MAX_ATTACHMENT_READ_BYTES - total)
                    val n = input.read(buf, 0, toRead)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                out.toByteArray()
            } ?: error("Unable to open selected document.")

            if (bytes.isEmpty()) {
                error("Selected document is empty.")
            }
            val nulCount = bytes.count { it == 0.toByte() }
            if (nulCount > 4) {
                error("Binary files cannot be attached as text prompts yet. Select a .txt, .md, .json, .csv, or source code file.")
            }

            val text = bytes.toString(Charsets.UTF_8).trim().take(MAX_ATTACHMENT_CHARS)
            if (text.isBlank()) {
                error("Selected document contains no readable text.")
            }
            LocalDocumentAttachment(
                fileName = displayName.take(72),
                textContent = text,
                charCount = text.length,
                byteSize = if (declaredSize > 0L) declaredSize else bytes.size.toLong()
            )
        }
    }
}
