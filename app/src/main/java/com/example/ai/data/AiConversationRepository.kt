package com.example.ai.data

import com.example.database.AiAssistantDao
import com.example.database.AiConversationEntity
import com.example.database.AiMessageEntity
import kotlinx.coroutines.flow.Flow

enum class AiMessageRole(val dbValue: String) {
    USER("user"),
    ASSISTANT("assistant");

    companion object {
        fun fromDb(raw: String): AiMessageRole {
            return entries.firstOrNull { it.dbValue == raw } ?: ASSISTANT
        }
    }
}

enum class AiActionType(val dbValue: String, val badgeLabel: String) {
    CHAT("CHAT", "Chat"),
    SUMMARIZE_PAGE("SUMMARIZE_PAGE", "Page Summary"),
    EXPLAIN_TEXT("EXPLAIN_TEXT", "Explanation"),
    TRANSLATE_TEXT("TRANSLATE_TEXT", "Translation"),
    ASK_PAGE("ASK_PAGE", "Page Q&A");

    companion object {
        fun fromDb(raw: String): AiActionType {
            return entries.firstOrNull { it.dbValue == raw } ?: CHAT
        }
    }
}

/**
 * Local Room-backed repository for AI conversations and messages.
 *
 * All data remains strictly on device inside `aura_browser.db` and is never uploaded externally.
 * Extracted webpage context is persisted cleanly on the conversation record separately from
 * ordinary user/assistant messages.
 */
class AiConversationRepository(
    private val dao: AiAssistantDao
) {
    fun observeConversations(): Flow<List<AiConversationEntity>> = dao.observeConversations()

    fun observeConversation(conversationId: Long): Flow<AiConversationEntity?> =
        dao.observeConversationById(conversationId)

    fun observeMessages(conversationId: Long): Flow<List<AiMessageEntity>> =
        dao.observeMessagesForConversation(conversationId)

    suspend fun getConversation(conversationId: Long): AiConversationEntity? =
        dao.getConversationById(conversationId)

    suspend fun getLatestConversation(): AiConversationEntity? = dao.getLatestConversation()

    suspend fun getMessages(conversationId: Long): List<AiMessageEntity> =
        dao.getMessagesForConversation(conversationId)

    suspend fun createConversation(
        title: String = DEFAULT_CONVERSATION_TITLE,
        pageUrl: String? = null,
        pageTitle: String? = null,
        pageContextText: String? = null
    ): Long {
        val now = System.currentTimeMillis()
        val cleanTitle = title.trim().ifBlank { DEFAULT_CONVERSATION_TITLE }.take(64)
        return dao.insertConversation(
            AiConversationEntity(
                title = cleanTitle,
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

    suspend fun attachOrClearPageContext(
        conversationId: Long,
        pageUrl: String?,
        pageTitle: String?,
        pageContextText: String?
    ) {
        dao.updateConversationPageContext(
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
        actionType: AiActionType = AiActionType.CHAT,
        sourceSnippet: String? = null,
        targetLanguage: String? = null,
        promptTokens: Int = 0,
        generatedTokens: Int = 0,
        prefillMs: Long = 0L,
        decodeMs: Long = 0L,
        isCancelled: Boolean = false
    ): Long {
        val now = System.currentTimeMillis()
        val messageId = dao.insertMessage(
            AiMessageEntity(
                conversationId = conversationId,
                role = role.dbValue,
                content = content,
                actionType = actionType.dbValue,
                sourceSnippet = sourceSnippet?.takeIf { it.isNotBlank() },
                targetLanguage = targetLanguage?.takeIf { it.isNotBlank() },
                promptTokens = promptTokens,
                generatedTokens = generatedTokens,
                prefillMs = prefillMs,
                decodeMs = decodeMs,
                isCancelled = isCancelled,
                timestamp = now
            )
        )

        val existing = dao.getConversationById(conversationId)
        val allMessages = dao.getMessagesForConversation(conversationId)
        val nextTitle = resolveConversationTitle(
            currentTitle = existing?.title.orEmpty(),
            pageTitle = existing?.pageTitle,
            messages = allMessages
        )
        val preview = content.trim().replace(Regex("\\s+"), " ").take(96)
        dao.updateConversationSummary(
            conversationId = conversationId,
            title = nextTitle,
            updatedAt = now,
            preview = preview,
            messageCount = allMessages.size
        )
        return messageId
    }

    suspend fun clearConversationMessages(conversationId: Long) {
        dao.clearMessagesForConversation(conversationId)
        val existing = dao.getConversationById(conversationId)
        val resetTitle = existing?.pageTitle?.takeIf { it.isNotBlank() }?.let {
            "Page: ${it.take(48)}"
        } ?: DEFAULT_CONVERSATION_TITLE
        dao.updateConversationSummary(
            conversationId = conversationId,
            title = resetTitle,
            updatedAt = System.currentTimeMillis(),
            preview = "",
            messageCount = 0
        )
    }

    suspend fun deleteConversation(conversationId: Long) {
        dao.deleteConversation(conversationId)
    }

    suspend fun deleteAllConversations() {
        dao.deleteAllConversations()
    }

    private fun resolveConversationTitle(
        currentTitle: String,
        pageTitle: String?,
        messages: List<AiMessageEntity>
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

    companion object {
        const val DEFAULT_CONVERSATION_TITLE = "New local chat"
    }
}
