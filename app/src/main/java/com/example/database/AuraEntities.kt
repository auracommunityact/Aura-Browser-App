package com.example.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "history",
    indices = [Index(value = ["url"], unique = true)]
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val faviconUrl: String? = null,
    val visitedAt: Long = System.currentTimeMillis(),
    val visitCount: Int = 1,
    val cloudDocId: String = ""
)

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["url"], unique = true)]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val folder: String = "General",
    val faviconUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val cloudDocId: String = ""
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val systemDownloadId: Long = -1L,
    val fileName: String,
    val url: String,
    val mimeType: String = "application/octet-stream",
    val status: String = "QUEUED",
    val localPath: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val progressPercent: Int = 0,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val destinationUri: String = "",
    val tempFilePath: String = "",
    val eTag: String = "",
    val lastModified: String = "",
    val acceptsRanges: Boolean = false,
    val segmentsCount: Int = 1,
    val completedAt: Long? = null,
    val errorMessage: String? = null,
    val sourceHost: String = "",
    val isIncognito: Boolean = false,
    val queueOrder: Int = 0,
    val retryCount: Int = 0
)

@Entity(tableName = "closed_tabs")
data class ClosedTabEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val faviconUrl: String? = null,
    val closedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "website_permissions",
    indices = [Index(value = ["origin", "permissionType"], unique = true)]
)
data class WebsitePermissionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val origin: String,
    val permissionType: String,
    val permissionState: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val expiresAt: Long? = null,
    val sessionOnly: Boolean = false
)

@Entity(
    tableName = "website_notifications",
    indices = [Index(value = ["origin"])]
)
data class WebsiteNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val origin: String,
    val websiteName: String,
    val faviconUrl: String? = null,
    val title: String,
    val message: String,
    val targetUrl: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isRead: Boolean = false
)

@Entity(
    tableName = "ai_conversations",
    indices = [Index(value = ["updatedAt"])]
)
data class AiConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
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
        androidx.room.ForeignKey(
            entity = AiConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = androidx.room.ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["conversationId"]),
        Index(value = ["timestamp"])
    ]
)
data class AiMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val conversationId: Long,
    val role: String,
    val content: String,
    val actionType: String = "CHAT",
    val sourceSnippet: String? = null,
    val targetLanguage: String? = null,
    val promptTokens: Int = 0,
    val generatedTokens: Int = 0,
    val prefillMs: Long = 0L,
    val decodeMs: Long = 0L,
    val isCancelled: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "persisted_tabs",
    indices = [
        Index(value = ["tabOrder"]),
        Index(value = ["lastAccessedAt"])
    ]
)
data class PersistedTabEntity(
    @PrimaryKey val tabId: String,
    val url: String,
    val lastValidUrl: String,
    val title: String,
    val faviconUrl: String? = null,
    val sessionStatePath: String? = null,
    val tabOrder: Int,
    val isHomePage: Boolean = false,
    val isDesktopMode: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val scrollY: Int = 0,
    val isSuspended: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val lastAccessedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "browser_session_meta")
data class BrowserSessionMetaEntity(
    @PrimaryKey val id: Int = 1,
    val activeTabId: String? = null,
    val schemaVersion: Int = 1,
    val lastSavedAt: Long = System.currentTimeMillis(),
    val wasCleanExit: Boolean = false
)
