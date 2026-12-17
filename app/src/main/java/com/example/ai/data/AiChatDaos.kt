package com.example.ai.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM ai_conversations ORDER BY updatedAt DESC LIMIT :limit")
    fun observeConversations(limit: Int = 100): Flow<List<ConversationEntity>>

    @Query(
        """
        SELECT DISTINCT c.* FROM ai_conversations c
        LEFT JOIN ai_messages m ON m.conversationId = c.id
        WHERE c.title LIKE '%' || :escapedQuery || '%' ESCAPE '\'
           OR c.lastMessagePreview LIKE '%' || :escapedQuery || '%' ESCAPE '\'
           OR m.content LIKE '%' || :escapedQuery || '%' ESCAPE '\'
        ORDER BY c.updatedAt DESC
        LIMIT :limit
        """
    )
    fun searchConversations(escapedQuery: String, limit: Int = 80): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM ai_conversations ORDER BY updatedAt DESC LIMIT :limit OFFSET :offset")
    suspend fun getConversationsPaged(limit: Int, offset: Int): List<ConversationEntity>

    @Query("SELECT * FROM ai_conversations WHERE id = :conversationId LIMIT 1")
    fun observeConversationById(conversationId: Long): Flow<ConversationEntity?>

    @Query("SELECT * FROM ai_conversations WHERE id = :conversationId LIMIT 1")
    suspend fun getConversationById(conversationId: Long): ConversationEntity?

    @Query("SELECT * FROM ai_conversations ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestConversation(): ConversationEntity?

    @Query("SELECT COUNT(*) FROM ai_conversations")
    suspend fun getConversationCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: ConversationEntity): Long

    @Query("UPDATE ai_conversations SET title = :title, updatedAt = :updatedAt WHERE id = :conversationId")
    suspend fun renameConversation(conversationId: Long, title: String, updatedAt: Long)

    @Query(
        """
        UPDATE ai_conversations
        SET title = :title,
            updatedAt = :updatedAt,
            lastMessagePreview = :preview,
            messageCount = :messageCount,
            modelId = :modelId
        WHERE id = :conversationId
        """
    )
    suspend fun updateConversationSummary(
        conversationId: Long,
        title: String,
        updatedAt: Long,
        preview: String,
        messageCount: Int,
        modelId: String
    )

    @Query(
        """
        UPDATE ai_conversations
        SET pageUrl = :pageUrl,
            pageTitle = :pageTitle,
            pageContextText = :pageContextText,
            updatedAt = :updatedAt
        WHERE id = :conversationId
        """
    )
    suspend fun updateConversationPageContext(
        conversationId: Long,
        pageUrl: String?,
        pageTitle: String?,
        pageContextText: String?,
        updatedAt: Long
    )

    @Query("DELETE FROM ai_conversations WHERE id = :conversationId")
    suspend fun deleteConversation(conversationId: Long)

    @Query("DELETE FROM ai_conversations")
    suspend fun deleteAllConversations()
}

@Dao
interface MessageDao {
    @Query(
        """
        SELECT * FROM (
            SELECT * FROM ai_messages
            WHERE conversationId = :conversationId
            ORDER BY timestamp DESC, id DESC
            LIMIT :limit
        ) sub
        ORDER BY sub.timestamp ASC, sub.id ASC
        """
    )
    fun observeRecentMessagesWindow(conversationId: Long, limit: Int): Flow<List<MessageEntity>>

    @Query("SELECT * FROM ai_messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    fun observeMessagesForConversation(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM ai_messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    suspend fun getMessagesForConversation(conversationId: Long): List<MessageEntity>

    @Query(
        """
        SELECT * FROM ai_messages
        WHERE conversationId = :conversationId
        ORDER BY timestamp DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getMessagesPagedDescending(conversationId: Long, limit: Int, offset: Int): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM ai_messages WHERE conversationId = :conversationId")
    suspend fun getMessageCount(conversationId: Long): Int

    @Query("SELECT * FROM ai_messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageById(messageId: Long): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity): Long

    @Query(
        """
        UPDATE ai_messages
        SET content = :content,
            generationStatus = :generationStatus,
            modelId = :modelId,
            sourcesJson = :sourcesJson,
            webImageUrlsJson = :webImageUrlsJson,
            promptTokens = :promptTokens,
            generatedTokens = :generatedTokens,
            prefillMs = :prefillMs,
            decodeMs = :decodeMs,
            isCancelled = :isCancelled
        WHERE id = :messageId
        """
    )
    suspend fun updateMessageResult(
        messageId: Long,
        content: String,
        generationStatus: String,
        modelId: String,
        sourcesJson: String? = null,
        webImageUrlsJson: String? = null,
        promptTokens: Int,
        generatedTokens: Int,
        prefillMs: Long,
        decodeMs: Long,
        isCancelled: Boolean
    )

    @Query("UPDATE ai_messages SET content = :content, editedAt = :editedAt WHERE id = :messageId")
    suspend fun updateUserMessageEdited(messageId: Long, content: String, editedAt: Long)

    @Query(
        """
        DELETE FROM ai_messages
        WHERE conversationId = :conversationId
          AND (timestamp > :anchorTimestamp OR (timestamp = :anchorTimestamp AND id > :anchorId))
        """
    )
    suspend fun deleteMessagesStrictlyAfter(
        conversationId: Long,
        anchorTimestamp: Long,
        anchorId: Long
    )

    @Query(
        """
        DELETE FROM ai_messages
        WHERE conversationId = :conversationId
          AND (timestamp > :anchorTimestamp OR (timestamp = :anchorTimestamp AND id >= :anchorId))
        """
    )
    suspend fun deleteMessagesFromInclusive(
        conversationId: Long,
        anchorTimestamp: Long,
        anchorId: Long
    )

    @Query(
        """
        UPDATE ai_messages
        SET generationStatus = :stoppedStatus,
            isCancelled = 1,
            content = CASE WHEN TRIM(content) = '' THEN :fallbackNotice ELSE content END
        WHERE generationStatus IN ('PENDING', 'STREAMING')
        """
    )
    suspend fun markInterruptedGenerations(
        stoppedStatus: String = MessageGenerationStatus.STOPPED.dbValue,
        fallbackNotice: String = "[Generation interrupted]"
    ): Int

    @Query("DELETE FROM ai_messages WHERE conversationId = :conversationId")
    suspend fun clearMessagesForConversation(conversationId: Long)
}
