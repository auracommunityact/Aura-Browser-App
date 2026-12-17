package com.example.ai.data

import com.example.database.AiConversationEntity
import com.example.database.AiMessageEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Local-first encrypted Room repository for VEYRA Browser's built-in AI Assistant.
 *
 * All reads and writes stay strictly off the main thread and strictly on-device inside
 * `veyra_ai_chat.db` (encrypted via SQLCipher + Android Keystore). Zero prompts or responses
 * are ever uploaded to cloud storage, analytics, or external servers.
 */
class ChatRepository(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val supportsInPlaceUpdates: Boolean = true
) {
    fun observeConversations(limit: Int = DEFAULT_CONVERSATION_PAGE_SIZE): Flow<List<ConversationEntity>> =
        conversationDao.observeConversations(limit.coerceAtLeast(1))

    fun searchConversations(query: String, limit: Int = 80): Flow<List<ConversationEntity>> {
        val clean = query.trim()
        if (clean.isEmpty()) return observeConversations(limit)
        val escaped = escapeSqlLike(clean)
        return conversationDao.searchConversations(escaped, limit.coerceAtLeast(1))
    }

    fun observeConversation(conversationId: Long): Flow<ConversationEntity?> =
        conversationDao.observeConversationById(conversationId)

    fun observeRecentMessages(
        conversationId: Long,
        windowLimit: Int = DEFAULT_MESSAGE_PAGE_SIZE
    ): Flow<List<MessageEntity>> =
        messageDao.observeRecentMessagesWindow(conversationId, windowLimit.coerceAtLeast(1))

    fun observeTotalMessageCount(conversationId: Long): Flow<Int> =
        conversationDao.observeConversationById(conversationId).map { it?.messageCount ?: 0 }

    suspend fun getConversation(conversationId: Long): ConversationEntity? = withContext(ioDispatcher) {
        conversationDao.getConversationById(conversationId)
    }

    suspend fun getLatestConversation(): ConversationEntity? = withContext(ioDispatcher) {
        conversationDao.getLatestConversation()
    }

    suspend fun getAllMessages(conversationId: Long): List<MessageEntity> = withContext(ioDispatcher) {
        messageDao.getMessagesForConversation(conversationId)
    }

    suspend fun getMessageCount(conversationId: Long): Int = withContext(ioDispatcher) {
        messageDao.getMessageCount(conversationId)
    }

    suspend fun getMessagesPageDescending(
        conversationId: Long,
        limit: Int,
        offset: Int
    ): List<MessageEntity> = withContext(ioDispatcher) {
        messageDao.getMessagesPagedDescending(conversationId, limit, offset)
    }

    suspend fun getConversationsPaged(
        limit: Int,
        offset: Int
    ): List<ConversationEntity> = withContext(ioDispatcher) {
        conversationDao.getConversationsPaged(limit, offset)
    }

    suspend fun createConversation(
        title: String = DEFAULT_CONVERSATION_TITLE,
        modelId: String = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
        pageUrl: String? = null,
        pageTitle: String? = null,
        pageContextText: String? = null
    ): Long = withContext(ioDispatcher) {
        val now = System.currentTimeMillis()
        val cleanTitle = title.trim().ifBlank { DEFAULT_CONVERSATION_TITLE }.take(72)
        conversationDao.insertConversation(
            ConversationEntity(
                title = cleanTitle,
                modelId = modelId,
                createdAt = now,
                updatedAt = now,
                pageUrl = pageUrl?.trim()?.takeIf { it.isNotEmpty() },
                pageTitle = pageTitle?.trim()?.takeIf { it.isNotEmpty() },
                pageContextText = pageContextText?.trim()?.takeIf { it.isNotEmpty() },
                lastMessagePreview = "",
                messageCount = 0
            )
        )
    }

    suspend fun renameConversation(conversationId: Long, newTitle: String) = withContext(ioDispatcher) {
        val clean = newTitle.trim().take(72)
        if (clean.isEmpty()) return@withContext
        conversationDao.renameConversation(
            conversationId = conversationId,
            title = clean,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun attachOrClearPageContext(
        conversationId: Long,
        pageUrl: String?,
        pageTitle: String?,
        pageContextText: String?
    ) = withContext(ioDispatcher) {
        conversationDao.updateConversationPageContext(
            conversationId = conversationId,
            pageUrl = pageUrl?.trim()?.takeIf { it.isNotEmpty() },
            pageTitle = pageTitle?.trim()?.takeIf { it.isNotEmpty() },
            pageContextText = pageContextText?.trim()?.takeIf { it.isNotEmpty() },
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun appendMessage(
        conversationId: Long,
        role: AiMessageRole,
        content: String,
        modelId: String = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
        generationStatus: MessageGenerationStatus = MessageGenerationStatus.COMPLETED,
        actionType: AiActionType = AiActionType.CHAT,
        sourceSnippet: String? = null,
        targetLanguage: String? = null,
        attachmentLabel: String? = null,
        attachmentImageUri: String? = null,
        sourcesJson: String? = null,
        webImageUrlsJson: String? = null,
        promptTokens: Int = 0,
        generatedTokens: Int = 0,
        prefillMs: Long = 0L,
        decodeMs: Long = 0L,
        isCancelled: Boolean = false
    ): Long = withContext(ioDispatcher) {
        val now = System.currentTimeMillis()
        val messageId = messageDao.insertMessage(
            MessageEntity(
                conversationId = conversationId,
                role = role.dbValue,
                content = content,
                modelId = modelId,
                generationStatus = generationStatus.dbValue,
                actionType = actionType.dbValue,
                sourceSnippet = sourceSnippet?.takeIf { it.isNotBlank() },
                targetLanguage = targetLanguage?.takeIf { it.isNotBlank() },
                attachmentLabel = attachmentLabel?.takeIf { it.isNotBlank() },
                attachmentImageUri = attachmentImageUri?.takeIf { it.isNotBlank() },
                sourcesJson = sourcesJson?.takeIf { it.isNotBlank() },
                webImageUrlsJson = webImageUrlsJson?.takeIf { it.isNotBlank() },
                promptTokens = promptTokens,
                generatedTokens = generatedTokens,
                prefillMs = prefillMs,
                decodeMs = decodeMs,
                isCancelled = isCancelled,
                timestamp = now
            )
        )
        refreshConversationSummary(conversationId, modelId, now)
        messageId
    }

    suspend fun updateMessageResult(
        conversationId: Long,
        messageId: Long,
        content: String,
        generationStatus: MessageGenerationStatus,
        modelId: String = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
        sourcesJson: String? = null,
        webImageUrlsJson: String? = null,
        promptTokens: Int = 0,
        generatedTokens: Int = 0,
        prefillMs: Long = 0L,
        decodeMs: Long = 0L,
        isCancelled: Boolean = false
    ) = withContext(ioDispatcher) {
        messageDao.updateMessageResult(
            messageId = messageId,
            content = content,
            generationStatus = generationStatus.dbValue,
            modelId = modelId,
            sourcesJson = sourcesJson?.takeIf { it.isNotBlank() },
            webImageUrlsJson = webImageUrlsJson?.takeIf { it.isNotBlank() },
            promptTokens = promptTokens,
            generatedTokens = generatedTokens,
            prefillMs = prefillMs,
            decodeMs = decodeMs,
            isCancelled = isCancelled
        )
        refreshConversationSummary(conversationId, modelId, System.currentTimeMillis())
    }

    suspend fun beginAssistantPlaceholder(
        conversationId: Long,
        modelId: String = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
        actionType: AiActionType = AiActionType.CHAT
    ): Long? {
        if (!supportsInPlaceUpdates) return null
        return appendMessage(
            conversationId = conversationId,
            role = AiMessageRole.ASSISTANT,
            content = "",
            modelId = modelId,
            generationStatus = MessageGenerationStatus.STREAMING,
            actionType = actionType
        )
    }

    suspend fun finalizeAssistantPlaceholder(
        conversationId: Long,
        placeholderMessageId: Long?,
        content: String,
        generationStatus: MessageGenerationStatus,
        modelId: String = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
        actionType: AiActionType = AiActionType.CHAT,
        sourcesJson: String? = null,
        webImageUrlsJson: String? = null,
        promptTokens: Int = 0,
        generatedTokens: Int = 0,
        prefillMs: Long = 0L,
        decodeMs: Long = 0L,
        isCancelled: Boolean = false
    ) {
        if (placeholderMessageId != null && supportsInPlaceUpdates) {
            updateMessageResult(
                conversationId = conversationId,
                messageId = placeholderMessageId,
                content = content,
                generationStatus = generationStatus,
                modelId = modelId,
                sourcesJson = sourcesJson,
                webImageUrlsJson = webImageUrlsJson,
                promptTokens = promptTokens,
                generatedTokens = generatedTokens,
                prefillMs = prefillMs,
                decodeMs = decodeMs,
                isCancelled = isCancelled
            )
        } else {
            appendMessage(
                conversationId = conversationId,
                role = AiMessageRole.ASSISTANT,
                content = content,
                modelId = modelId,
                generationStatus = generationStatus,
                actionType = actionType,
                sourcesJson = sourcesJson,
                webImageUrlsJson = webImageUrlsJson,
                promptTokens = promptTokens,
                generatedTokens = generatedTokens,
                prefillMs = prefillMs,
                decodeMs = decodeMs,
                isCancelled = isCancelled
            )
        }
    }

    suspend fun prepareRegenerateTurn(
        conversationId: Long,
        assistantMessageId: Long
    ): Pair<MessageEntity, List<MessageEntity>>? = withContext(ioDispatcher) {
        val target = messageDao.getMessageById(assistantMessageId) ?: return@withContext null
        val all = messageDao.getMessagesForConversation(conversationId)
        val idx = all.indexOfFirst { it.id == assistantMessageId }
        if (idx <= 0) return@withContext null
        val precedingUser = all.subList(0, idx)
            .lastOrNull { AiMessageRole.fromDb(it.role) == AiMessageRole.USER }
            ?: return@withContext null

        messageDao.deleteMessagesFromInclusive(
            conversationId = conversationId,
            anchorTimestamp = target.timestamp,
            anchorId = target.id
        )
        refreshConversationSummary(conversationId, target.modelId, System.currentTimeMillis())
        val priorHistory = messageDao.getMessagesForConversation(conversationId)
            .filter { it.id != precedingUser.id }
        precedingUser to priorHistory
    }

    suspend fun prepareEditUserMessage(
        conversationId: Long,
        userMessageId: Long,
        updatedContent: String
    ): Pair<MessageEntity, List<MessageEntity>>? = withContext(ioDispatcher) {
        val clean = updatedContent.trim()
        if (clean.isEmpty()) return@withContext null
        val existing = messageDao.getMessageById(userMessageId) ?: return@withContext null
        if (AiMessageRole.fromDb(existing.role) != AiMessageRole.USER) return@withContext null

        val now = System.currentTimeMillis()
        messageDao.updateUserMessageEdited(
            messageId = userMessageId,
            content = clean,
            editedAt = now
        )
        messageDao.deleteMessagesStrictlyAfter(
            conversationId = conversationId,
            anchorTimestamp = existing.timestamp,
            anchorId = existing.id
        )
        refreshConversationSummary(conversationId, existing.modelId, now)

        val updatedUser = messageDao.getMessageById(userMessageId) ?: return@withContext null
        val priorHistory = messageDao.getMessagesForConversation(conversationId)
            .filter { it.id != userMessageId }
        updatedUser to priorHistory
    }

    suspend fun recoverInterruptedGenerations(): Int = withContext(ioDispatcher) {
        messageDao.markInterruptedGenerations()
    }

    suspend fun clearConversationMessages(conversationId: Long) = withContext(ioDispatcher) {
        messageDao.clearMessagesForConversation(conversationId)
        val existing = conversationDao.getConversationById(conversationId)
        val resetTitle = existing?.pageTitle?.takeIf { it.isNotBlank() }?.let {
            "Page: ${it.take(48)}"
        } ?: DEFAULT_CONVERSATION_TITLE
        conversationDao.updateConversationSummary(
            conversationId = conversationId,
            title = resetTitle,
            updatedAt = System.currentTimeMillis(),
            preview = "",
            messageCount = 0,
            modelId = existing?.modelId ?: AiModelIdentifiers.GEMMA_4_E2B_Q4_0
        )
    }

    suspend fun deleteConversation(conversationId: Long) = withContext(ioDispatcher) {
        conversationDao.deleteConversation(conversationId)
    }

    suspend fun deleteAllConversations() = withContext(ioDispatcher) {
        conversationDao.deleteAllConversations()
    }

    private suspend fun refreshConversationSummary(
        conversationId: Long,
        modelId: String,
        timestamp: Long
    ) {
        val existing = conversationDao.getConversationById(conversationId)
        val allMessages = messageDao.getMessagesForConversation(conversationId)
        val nextTitle = resolveConversationTitle(
            currentTitle = existing?.title.orEmpty(),
            pageTitle = existing?.pageTitle,
            messages = allMessages
        )
        val lastNonBlank = allMessages.lastOrNull { it.content.isNotBlank() }?.content.orEmpty()
        val preview = lastNonBlank.trim().replace(Regex("\\s+"), " ").take(96)
        conversationDao.updateConversationSummary(
            conversationId = conversationId,
            title = nextTitle,
            updatedAt = timestamp,
            preview = preview,
            messageCount = allMessages.size,
            modelId = modelId
        )
    }

    private fun resolveConversationTitle(
        currentTitle: String,
        pageTitle: String?,
        messages: List<MessageEntity>
    ): String {
        val isGeneric = currentTitle.isBlank() || currentTitle == DEFAULT_CONVERSATION_TITLE
        if (!isGeneric) return currentTitle
        val firstUser = messages.firstOrNull { it.role == AiMessageRole.USER.dbValue }
        if (firstUser != null) {
            val cleaned = firstUser.content.trim().replace(Regex("\\s+"), " ")
            if (cleaned.isNotEmpty()) return cleaned.take(52)
        }
        if (!pageTitle.isNullOrBlank()) {
            return "Page: ${pageTitle.trim().take(46)}"
        }
        return DEFAULT_CONVERSATION_TITLE
    }

    private fun escapeSqlLike(raw: String): String {
        return raw
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
    }

    companion object {
        const val DEFAULT_CONVERSATION_TITLE = "New local chat"
        const val DEFAULT_CONVERSATION_PAGE_SIZE = 100
        const val DEFAULT_MESSAGE_PAGE_SIZE = 40

        internal fun fromLegacyRepository(legacy: AiConversationRepository): ChatRepository {
            val adapter = LegacyRepositoryDaoAdapter(legacy)
            return ChatRepository(adapter, adapter, supportsInPlaceUpdates = false)
        }
    }
}

private class LegacyRepositoryDaoAdapter(
    private val legacy: AiConversationRepository
) : ConversationDao, MessageDao {

    private fun AiConversationEntity.toConv() = ConversationEntity(
        id = id,
        title = title,
        modelId = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
        createdAt = createdAt,
        updatedAt = updatedAt,
        pageUrl = pageUrl,
        pageTitle = pageTitle,
        pageContextText = pageContextText,
        lastMessagePreview = lastMessagePreview,
        messageCount = messageCount
    )

    private fun AiMessageEntity.toMsg() = MessageEntity(
        id = id,
        conversationId = conversationId,
        role = role,
        content = content,
        modelId = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
        generationStatus = if (isCancelled) MessageGenerationStatus.STOPPED.dbValue else MessageGenerationStatus.COMPLETED.dbValue,
        actionType = actionType,
        sourceSnippet = sourceSnippet,
        targetLanguage = targetLanguage,
        promptTokens = promptTokens,
        generatedTokens = generatedTokens,
        prefillMs = prefillMs,
        decodeMs = decodeMs,
        isCancelled = isCancelled,
        timestamp = timestamp
    )

    override fun observeConversations(limit: Int): Flow<List<ConversationEntity>> =
        legacy.observeConversations().map { list -> list.take(limit).map { it.toConv() } }

    override fun searchConversations(escapedQuery: String, limit: Int): Flow<List<ConversationEntity>> {
        val unescaped = escapedQuery.replace("\\_", "_").replace("\\%", "%").replace("\\\\", "\\")
        return legacy.observeConversations().map { list ->
            list.filter {
                it.title.contains(unescaped, ignoreCase = true) ||
                    it.lastMessagePreview.contains(unescaped, ignoreCase = true)
            }.take(limit).map { it.toConv() }
        }
    }

    override suspend fun getConversationsPaged(limit: Int, offset: Int): List<ConversationEntity> = emptyList()

    override fun observeConversationById(conversationId: Long): Flow<ConversationEntity?> =
        legacy.observeConversation(conversationId).map { it?.toConv() }

    override suspend fun getConversationById(conversationId: Long): ConversationEntity? =
        legacy.getConversation(conversationId)?.toConv()

    override suspend fun getLatestConversation(): ConversationEntity? =
        legacy.getLatestConversation()?.toConv()

    override suspend fun getConversationCount(): Int = 0

    override suspend fun insertConversation(conversation: ConversationEntity): Long =
        legacy.createConversation(
            title = conversation.title,
            pageUrl = conversation.pageUrl,
            pageTitle = conversation.pageTitle,
            pageContextText = conversation.pageContextText
        )

    override suspend fun renameConversation(conversationId: Long, title: String, updatedAt: Long) = Unit

    override suspend fun updateConversationSummary(
        conversationId: Long,
        title: String,
        updatedAt: Long,
        preview: String,
        messageCount: Int,
        modelId: String
    ) = Unit

    override suspend fun updateConversationPageContext(
        conversationId: Long,
        pageUrl: String?,
        pageTitle: String?,
        pageContextText: String?,
        updatedAt: Long
    ) = legacy.attachOrClearPageContext(conversationId, pageUrl, pageTitle, pageContextText)

    override suspend fun deleteConversation(conversationId: Long) = legacy.deleteConversation(conversationId)

    override suspend fun deleteAllConversations() = legacy.deleteAllConversations()

    override fun observeRecentMessagesWindow(conversationId: Long, limit: Int): Flow<List<MessageEntity>> =
        legacy.observeMessages(conversationId).map { msgs ->
            if (msgs.size <= limit) msgs.map { it.toMsg() }
            else msgs.takeLast(limit).map { it.toMsg() }
        }

    override fun observeMessagesForConversation(conversationId: Long): Flow<List<MessageEntity>> =
        legacy.observeMessages(conversationId).map { msgs -> msgs.map { it.toMsg() } }

    override suspend fun getMessagesForConversation(conversationId: Long): List<MessageEntity> =
        legacy.getMessages(conversationId).map { it.toMsg() }

    override suspend fun getMessagesPagedDescending(conversationId: Long, limit: Int, offset: Int): List<MessageEntity> {
        val all = legacy.getMessages(conversationId).asReversed().map { it.toMsg() }
        return all.drop(offset).take(limit)
    }

    override suspend fun getMessageCount(conversationId: Long): Int =
        legacy.getMessages(conversationId).size

    override suspend fun getMessageById(messageId: Long): MessageEntity? = null

    override suspend fun insertMessage(message: MessageEntity): Long =
        legacy.appendMessage(
            conversationId = message.conversationId,
            role = AiMessageRole.fromDb(message.role),
            content = message.content,
            actionType = AiActionType.fromDb(message.actionType),
            sourceSnippet = message.sourceSnippet,
            targetLanguage = message.targetLanguage,
            promptTokens = message.promptTokens,
            generatedTokens = message.generatedTokens,
            prefillMs = message.prefillMs,
            decodeMs = message.decodeMs,
            isCancelled = message.isCancelled
        )

    override suspend fun updateMessageResult(
        messageId: Long,
        content: String,
        generationStatus: String,
        modelId: String,
        sourcesJson: String?,
        webImageUrlsJson: String?,
        promptTokens: Int,
        generatedTokens: Int,
        prefillMs: Long,
        decodeMs: Long,
        isCancelled: Boolean
    ) = Unit

    override suspend fun updateUserMessageEdited(messageId: Long, content: String, editedAt: Long) = Unit

    override suspend fun deleteMessagesStrictlyAfter(conversationId: Long, anchorTimestamp: Long, anchorId: Long) = Unit

    override suspend fun deleteMessagesFromInclusive(conversationId: Long, anchorTimestamp: Long, anchorId: Long) = Unit

    override suspend fun markInterruptedGenerations(stoppedStatus: String, fallbackNotice: String): Int = 0

    override suspend fun clearMessagesForConversation(conversationId: Long) =
        legacy.clearConversationMessages(conversationId)
}
