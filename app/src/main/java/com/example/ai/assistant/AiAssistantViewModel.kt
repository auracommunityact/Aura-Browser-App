package com.example.ai.assistant

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.data.AiActionType
import com.example.ai.data.AiConversationRepository
import com.example.ai.data.AiMessageRole
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.ModelLoadState
import com.example.ai.runtime.Phase1RuntimeUiState
import com.example.database.AiConversationEntity
import com.example.database.AiMessageEntity
import com.example.database.AuraDatabase
import com.example.reader.ExtractedArticle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AiAssistantUiState(
    val isGenerating: Boolean = false,
    val activeGenerationConversationId: Long? = null,
    val streamingResponseText: String = "",
    val streamingTokenCount: Int = 0,
    val pendingAutoLoadNotice: String? = null,
    val errorBanner: String? = null,
    val statusBanner: String? = null,
    val lastDraftOnError: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class AiAssistantViewModel(
    appContext: Context,
    private val runtimeManager: GemmaRuntimeManager = GemmaRuntimeManager.getInstance(appContext),
    private val repository: AiConversationRepository = AiConversationRepository(
        AuraDatabase.getInstance(appContext).aiAssistantDao()
    )
) : ViewModel() {

    private val _activeConversationId = MutableStateFlow<Long?>(null)
    val activeConversationId: StateFlow<Long?> = _activeConversationId.asStateFlow()

    val conversations: StateFlow<List<AiConversationEntity>> = repository.observeConversations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val activeConversation: StateFlow<AiConversationEntity?> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else repository.observeConversation(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    val messages: StateFlow<List<AiMessageEntity>> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observeMessages(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val runtimeState: StateFlow<Phase1RuntimeUiState> = runtimeManager.uiState

    private val _uiState = MutableStateFlow(AiAssistantUiState())
    val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

    private var activeGenerationJob: Job? = null

    init {
        runtimeManager.refreshDiagnostics()
        viewModelScope.launch {
            if (_activeConversationId.value == null) {
                val latest = repository.getLatestConversation()
                if (latest != null) {
                    _activeConversationId.value = latest.id
                }
            }
        }
    }

    fun refreshRuntimeStatus() {
        runtimeManager.refreshDiagnostics()
    }

    fun loadSavedOrDiscoveredModel() {
        _uiState.update { it.copy(errorBanner = null) }
        val started = runtimeManager.loadSavedModelIfPresent()
        if (!started) {
            _uiState.update {
                it.copy(
                    errorBanner = "No staged Gemma 4 GGUF model found yet. Select the local .gguf file or .part-00 + .part-01 split chunks."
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

    fun startNewChat() {
        viewModelScope.launch {
            val newId = repository.createConversation()
            _activeConversationId.value = newId
            _uiState.update { it.copy(errorBanner = null, lastDraftOnError = null) }
        }
    }

    fun selectConversation(conversationId: Long) {
        _activeConversationId.value = conversationId
        _uiState.update { it.copy(errorBanner = null) }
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
                _activeConversationId.value = fallback?.id
            }
            _uiState.update { it.copy(statusBanner = "Conversation deleted") }
        }
    }

    fun clearActiveConversation() {
        val convId = _activeConversationId.value ?: return
        viewModelScope.launch {
            if (_uiState.value.activeGenerationConversationId == convId) {
                stopGeneration()
            }
            repository.clearConversationMessages(convId)
            _uiState.update { it.copy(statusBanner = "Conversation cleared") }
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

    fun sendUserMessage(rawPrompt: String) {
        val clean = rawPrompt.trim()
        if (clean.isEmpty()) return
        if (_uiState.value.isGenerating) {
            _uiState.update {
                it.copy(statusBanner = "Please wait or tap Stop before sending another message.")
            }
            return
        }

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val existingConv = _activeConversationId.value?.let { repository.getConversation(it) }
            val convId = existingConv?.id ?: repository.createConversation().also {
                _activeConversationId.value = it
            }
            val conv = repository.getConversation(convId)
            val hasPageContext = !conv?.pageContextText.isNullOrBlank()
            val actionType = if (hasPageContext) AiActionType.ASK_PAGE else AiActionType.CHAT

            val priorMessages = repository.getMessages(convId)
            val builtPrompt = if (hasPageContext && conv != null) {
                LocalAiPromptBuilder.buildAskAboutPagePrompt(
                    question = clean,
                    pageTitle = conv.pageTitle,
                    pageUrl = conv.pageUrl,
                    pageText = conv.pageContextText.orEmpty(),
                    pageHistoryMessages = priorMessages
                )
            } else {
                LocalAiPromptBuilder.buildChatPrompt(
                    userMessage = clean,
                    historyMessages = priorMessages
                )
            }

            executeLocalInferenceTurn(
                conversationId = convId,
                userDisplayContent = clean,
                actionType = actionType,
                builtPrompt = builtPrompt,
                restoreDraftIfUnready = clean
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
            _activeConversationId.value = convId

            val built = LocalAiPromptBuilder.buildSummarizePagePrompt(
                pageTitle = cleanTitle,
                pageUrl = pageUrl,
                pageText = formattedText
            )

            executeLocalInferenceTurn(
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
            _uiState.update { it.copy(statusBanner = "Wait for current response or tap Stop first.") }
            return
        }

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            // Keep selected-text tools separated cleanly from general chat history
            val convId = repository.createConversation(
                title = "Explain: ${cleanText.take(42)}",
                pageUrl = pageUrl,
                pageTitle = pageTitle,
                pageContextText = null
            )
            _activeConversationId.value = convId

            val built = LocalAiPromptBuilder.buildExplainTextPrompt(
                selectedText = cleanText,
                pageTitle = pageTitle
            )

            executeLocalInferenceTurn(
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
            _uiState.update { it.copy(statusBanner = "Wait for current response or tap Stop first.") }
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
            _activeConversationId.value = convId

            val built = LocalAiPromptBuilder.buildTranslateTextPrompt(
                selectedText = cleanText,
                targetLanguage = cleanLang
            )

            executeLocalInferenceTurn(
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

    private suspend fun executeLocalInferenceTurn(
        conversationId: Long,
        userDisplayContent: String,
        actionType: AiActionType,
        builtPrompt: BuiltLocalPrompt,
        sourceSnippet: String? = null,
        targetLanguage: String? = null,
        restoreDraftIfUnready: String? = null
    ) {
        _uiState.update { it.copy(errorBanner = null, statusBanner = null) }

        val ready = ensureModelReadyForTurn()
        if (!ready) {
            val latestState = runtimeManager.uiState.value.modelState
            val errMsg = when (latestState) {
                is ModelLoadState.Error -> "${latestState.kind.uiTitle}: ${latestState.message}"
                else -> "Local Gemma 4 model is not loaded. Select your local GGUF model file or split parts to chat offline."
            }
            _uiState.update {
                it.copy(
                    errorBanner = errMsg,
                    lastDraftOnError = restoreDraftIfUnready,
                    pendingAutoLoadNotice = null
                )
            }
            return
        }

        repository.appendMessage(
            conversationId = conversationId,
            role = AiMessageRole.USER,
            content = userDisplayContent,
            actionType = actionType,
            sourceSnippet = sourceSnippet,
            targetLanguage = targetLanguage
        )

        _uiState.update {
            it.copy(
                isGenerating = true,
                activeGenerationConversationId = conversationId,
                streamingResponseText = "",
                streamingTokenCount = 0,
                pendingAutoLoadNotice = null,
                errorBanner = null
            )
        }

        try {
            val result = runtimeManager.runAssistantGeneration(
                userPrompt = builtPrompt.userPrompt,
                systemPrompt = builtPrompt.systemPrompt,
                maxTokens = builtPrompt.maxTokens,
                temperature = builtPrompt.temperature,
                onStreamingText = { partialText, count ->
                    _uiState.update {
                        it.copy(
                            streamingResponseText = partialText,
                            streamingTokenCount = count
                        )
                    }
                }
            )

            when {
                result.errorMessage != null -> {
                    if (result.outputText.isNotBlank()) {
                        repository.appendMessage(
                            conversationId = conversationId,
                            role = AiMessageRole.ASSISTANT,
                            content = result.outputText,
                            actionType = actionType,
                            promptTokens = result.stats.promptTokens,
                            generatedTokens = result.stats.generatedTokens,
                            prefillMs = result.stats.prefillMs,
                            decodeMs = result.stats.decodeMs,
                            isCancelled = true
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            activeGenerationConversationId = null,
                            streamingResponseText = "",
                            streamingTokenCount = 0,
                            errorBanner = result.errorMessage
                        )
                    }
                }

                result.wasCancelled -> {
                    val savedText = result.outputText.ifBlank { "[Generation stopped]" }
                    repository.appendMessage(
                        conversationId = conversationId,
                        role = AiMessageRole.ASSISTANT,
                        content = savedText,
                        actionType = actionType,
                        promptTokens = result.stats.promptTokens,
                        generatedTokens = result.stats.generatedTokens,
                        prefillMs = result.stats.prefillMs,
                        decodeMs = result.stats.decodeMs,
                        isCancelled = true
                    )
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            activeGenerationConversationId = null,
                            streamingResponseText = "",
                            streamingTokenCount = 0,
                            statusBanner = "Generation stopped"
                        )
                    }
                }

                else -> {
                    val finalContent = result.outputText.trim().ifBlank {
                        "No response tokens were generated for that prompt."
                    }
                    repository.appendMessage(
                        conversationId = conversationId,
                        role = AiMessageRole.ASSISTANT,
                        content = finalContent,
                        actionType = actionType,
                        promptTokens = result.stats.promptTokens,
                        generatedTokens = result.stats.generatedTokens,
                        prefillMs = result.stats.prefillMs,
                        decodeMs = result.stats.decodeMs,
                        isCancelled = false
                    )
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            activeGenerationConversationId = null,
                            streamingResponseText = "",
                            streamingTokenCount = 0
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            _uiState.update {
                it.copy(
                    isGenerating = false,
                    activeGenerationConversationId = null,
                    streamingResponseText = "",
                    streamingTokenCount = 0
                )
            }
            throw ce
        } catch (t: Throwable) {
            _uiState.update {
                it.copy(
                    isGenerating = false,
                    activeGenerationConversationId = null,
                    streamingResponseText = "",
                    streamingTokenCount = 0,
                    errorBanner = t.message ?: "Local inference failed unexpectedly."
                )
            }
        }
    }

    private suspend fun ensureModelReadyForTurn(): Boolean {
        val current = runtimeManager.uiState.value.modelState
        if (current is ModelLoadState.Ready) return true
        if (current is ModelLoadState.Unloaded) {
            val started = runtimeManager.loadSavedModelIfPresent()
            if (!started) return false
            _uiState.update { it.copy(pendingAutoLoadNotice = "Loading local Gemma 4 model into memory…") }
        } else if (current is ModelLoadState.Error) {
            return false
        }

        // Wait for ongoing Staging / Loading transition to finish cleanly
        val settled = runtimeManager.uiState.first {
            it.modelState is ModelLoadState.Ready ||
                it.modelState is ModelLoadState.Error ||
                it.modelState is ModelLoadState.Unloaded
        }
        return settled.modelState is ModelLoadState.Ready
    }
}
