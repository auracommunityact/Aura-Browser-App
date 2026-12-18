package com.example.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.assistant.AiAssistantViewModel
import com.example.navigation.AuraDestination
import com.example.ui.BrowserViewModel

@Composable
fun AiAssistantDestinationHost(
    viewModel: BrowserViewModel,
    aiAssistantViewModel: AiAssistantViewModel,
    onSummarizeActivePage: () -> Unit,
    onAskAboutActivePage: () -> Unit
) {
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val uiState by aiAssistantViewModel.uiState.collectAsStateWithLifecycle()
    val runtimeState by aiAssistantViewModel.runtimeState.collectAsStateWithLifecycle()
    val runtimeDiagnostics by aiAssistantViewModel.runtimeDiagnostics.collectAsStateWithLifecycle()
    val conversations by aiAssistantViewModel.conversations.collectAsStateWithLifecycle()
    val activeConversation by aiAssistantViewModel.activeConversation.collectAsStateWithLifecycle()
    val messages by aiAssistantViewModel.messages.collectAsStateWithLifecycle()
    val hasOlderMessages by aiAssistantViewModel.hasOlderMessages.collectAsStateWithLifecycle()
    val canLoadMoreConversations by aiAssistantViewModel.canLoadMoreConversations.collectAsStateWithLifecycle()
    val faviconStates by viewModel.faviconStates.collectAsStateWithLifecycle()

    val tab = activeTab
    val hasWebTab = tab != null &&
        !tab.isHomePage &&
        (tab.url.startsWith("http://", ignoreCase = true) ||
            tab.url.startsWith("https://", ignoreCase = true))

    LaunchedEffect(Unit) {
        aiAssistantViewModel.onAiScreenOpened()
    }

    AiAssistantScreen(
        uiState = uiState,
        runtimeState = runtimeState,
        runtimeDiagnostics = runtimeDiagnostics,
        conversations = conversations,
        activeConversation = activeConversation,
        messages = messages,
        hasActiveWebTab = hasWebTab,
        activeTabTitle = tab?.title?.takeIf { it.isNotBlank() },
        onBack = { viewModel.returnToMainView() },
        onSendMessage = { aiAssistantViewModel.sendUserMessage(it) },
        onStopGeneration = { aiAssistantViewModel.stopGeneration() },
        onNewChat = { aiAssistantViewModel.startNewChat() },
        onClearConversation = { aiAssistantViewModel.clearActiveConversation() },
        onSelectConversation = { aiAssistantViewModel.selectConversation(it) },
        onDeleteConversation = { aiAssistantViewModel.deleteConversation(it) },
        onDetachWebpageContext = { aiAssistantViewModel.detachActiveWebpageContext() },
        onLoadSavedModel = { aiAssistantViewModel.loadSavedOrDiscoveredModel() },
        onStageAndLoadModelUris = { uris ->
            aiAssistantViewModel.stageAndLoadModelUris(uris)
        },
        onUnloadModel = { aiAssistantViewModel.unloadModel() },
        onSummarizeActivePage = onSummarizeActivePage,
        onAskAboutActivePage = onAskAboutActivePage,
        onConsumeDraftOnError = { aiAssistantViewModel.consumeLastDraftOnError() },
        onDismissBanners = { aiAssistantViewModel.dismissBanners() },
        onOpenDownloadCenter = { viewModel.navigateTo(AuraDestination.AiDownloadCenter) },
        onCopiedMessageFeedback = { viewModel.showMessage("Copied to clipboard") },
        hasOlderMessages = hasOlderMessages,
        canLoadMoreConversations = canLoadMoreConversations,
        onLoadOlderMessages = { aiAssistantViewModel.loadOlderMessages() },
        onLoadMoreConversations = { aiAssistantViewModel.loadMoreConversations() },
        onSearchQueryChange = { aiAssistantViewModel.updateConversationSearchQuery(it) },
        onRenameConversation = { id, newTitle ->
            aiAssistantViewModel.renameConversation(id, newTitle)
        },
        onClearAllConversations = { aiAssistantViewModel.clearAllConversations() },
        onBeginEditMessage = { message -> aiAssistantViewModel.beginEditingMessage(message) },
        onCancelEditMessage = { aiAssistantViewModel.cancelEditingMessage() },
        onRegenerateResponse = { assistantMessage ->
            aiAssistantViewModel.regenerateResponse(assistantMessage.id)
        },
        onAttachLocalFile = { uri -> aiAssistantViewModel.attachLocalTextFile(uri) },
        onClearPendingAttachment = { aiAssistantViewModel.clearPendingAttachment() },
        onAttachPhotoUri = { uri -> aiAssistantViewModel.attachImageUri(uri) },
        onAttachPhotoUris = { uris -> aiAssistantViewModel.attachImageUris(uris) },
        onRemovePendingImageAt = { index -> aiAssistantViewModel.removePendingImageAttachment(index) },
        onClearPendingImageAttachment = { aiAssistantViewModel.clearPendingImageAttachment() },
        onAttachVideoUri = { uri -> aiAssistantViewModel.attachVideoUri(uri) },
        onClearPendingVideoAttachment = { aiAssistantViewModel.clearPendingVideoAttachment() },
        onRetryPendingAttachment = { aiAssistantViewModel.retryPendingAttachment() },
        onDismissAttachmentError = { aiAssistantViewModel.dismissAttachmentError() },
        onOpenSafeUrl = { url ->
            viewModel.openUrl(url, inNewTab = true)
            viewModel.returnToMainView()
        },
        faviconStates = faviconStates,
        onRequestFavicons = { citations ->
            val urls = citations.map { it.url }
            val preferred = citations.mapNotNull { c ->
                c.faviconUrl?.let { c.url to it }
            }.toMap()
            viewModel.faviconManager.prefetchForUrls(urls = urls, preferredIconUrls = preferred)
        }
    )
}

@Composable
fun AiWebpageTextDialogHost(
    pendingDialog: Pair<WebpageTextAiMode, String>?,
    viewModel: BrowserViewModel,
    aiAssistantViewModel: AiAssistantViewModel,
    onDismiss: () -> Unit
) {
    val (mode, initialText) = pendingDialog ?: return
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()

    WebpageTextAiDialog(
        mode = mode,
        initialText = initialText,
        pageTitle = activeTab?.takeIf { !it.isHomePage }?.title,
        onDismiss = onDismiss,
        onConfirmExplain = { textToExplain ->
            val tab = activeTab
            onDismiss()
            aiAssistantViewModel.explainSelectedText(
                selectedText = textToExplain,
                pageUrl = tab?.url,
                pageTitle = tab?.title
            )
            viewModel.navigateTo(AuraDestination.AiAssistant)
        },
        onConfirmTranslate = { textToTranslate, language ->
            val tab = activeTab
            onDismiss()
            aiAssistantViewModel.translateSelectedText(
                selectedText = textToTranslate,
                targetLanguage = language,
                pageUrl = tab?.url,
                pageTitle = tab?.title
            )
            viewModel.navigateTo(AuraDestination.AiAssistant)
        }
    )
}
