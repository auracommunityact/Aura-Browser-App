package com.example.ai.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object AiModelIdentifiers {
    const val GEMMA_4_E2B_Q4_0 = "gemma-4-e2b-it-q4_0"
    const val GEMMA_4_E2B_DISPLAY = "Gemma 4 E2B · Q4_0"
}

enum class MessageGenerationStatus(val dbValue: String) {
    PENDING("PENDING"),
    STREAMING("STREAMING"),
    COMPLETED("COMPLETED"),
    STOPPED("STOPPED"),
    ERROR("ERROR");

    companion object {
        fun fromDb(raw: String?): MessageGenerationStatus {
            return entries.firstOrNull { it.dbValue == raw } ?: COMPLETED
        }
    }
}

@Entity(
    tableName = "ai_conversations",
    indices = [
        Index(value = ["updatedAt"])
    ]
)
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val modelId: String = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val pageUrl: String? = null,
    val pageTitle: String? = null,
    val pageContextText: String? = null,
    val lastMessagePreview: String = "",
    val messageCount: Int = 0
)

@Entity(
    tableName = "ai_messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["conversationId"]),
        Index(value = ["timestamp"]),
        Index(value = ["generationStatus"])
    ]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val conversationId: Long,
    val role: String,
    val content: String,
    val modelId: String = AiModelIdentifiers.GEMMA_4_E2B_Q4_0,
    val generationStatus: String = MessageGenerationStatus.COMPLETED.dbValue,
    val actionType: String = "CHAT",
    val sourceSnippet: String? = null,
    val targetLanguage: String? = null,
    val attachmentLabel: String? = null,
    val attachmentImageUri: String? = null,
    val sourcesJson: String? = null,
    val webImageUrlsJson: String? = null,
    val promptTokens: Int = 0,
    val generatedTokens: Int = 0,
    val prefillMs: Long = 0L,
    val decodeMs: Long = 0L,
    val isCancelled: Boolean = false,
    val editedAt: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
)
