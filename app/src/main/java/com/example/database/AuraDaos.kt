package com.example.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY visitedAt DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE title LIKE '%' || :query || '%' OR url LIKE '%' || :query || '%' ORDER BY visitedAt DESC")
    fun search(query: String): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE url = :url LIMIT 1")
    suspend fun getByUrl(url: String): HistoryEntity?

    @Query("SELECT * FROM history ORDER BY visitedAt DESC")
    suspend fun getAllSnapshot(): List<HistoryEntity>

    @Query("UPDATE history SET faviconUrl = :faviconUrl WHERE id = :id")
    suspend fun updateFaviconById(id: Long, faviconUrl: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: HistoryEntity): Long

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history WHERE visitedAt >= :sinceEpochMs")
    suspend fun deleteSince(sinceEpochMs: Long)

    @Query("DELETE FROM history")
    suspend fun clearAll()
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE url = :url LIMIT 1")
    suspend fun getByUrl(url: String): BookmarkEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE url = :url)")
    fun observeIsBookmarked(url: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: BookmarkEntity): Long

    @Query("UPDATE bookmarks SET title = :title, url = :url, folder = :folder WHERE id = :id")
    suspend fun updateBookmark(id: Long, title: String, url: String, folder: String)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bookmarks WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM bookmarks")
    suspend fun clearAll()
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    suspend fun getAllSnapshot(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'CONNECTING', 'DOWNLOADING') ORDER BY queueOrder ASC, createdAt ASC")
    suspend fun getInFlightDownloads(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE url = :url AND status IN ('QUEUED', 'CONNECTING', 'DOWNLOADING', 'PAUSED', 'COMPLETED') ORDER BY createdAt DESC LIMIT 1")
    suspend fun findRecentDuplicateByUrl(url: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: DownloadEntity): Long

    @Query("UPDATE downloads SET status = :status, localPath = :localPath WHERE systemDownloadId = :systemDownloadId")
    suspend fun updateStatus(systemDownloadId: Long, status: String, localPath: String)

    @Query(
        """
        UPDATE downloads
        SET status = :status,
            downloadedBytes = :downloadedBytes,
            totalBytes = :totalBytes,
            progressPercent = :progressPercent,
            speedBytesPerSec = :speedBytesPerSec,
            etaSeconds = :etaSeconds,
            acceptsRanges = :acceptsRanges,
            segmentsCount = :segmentsCount,
            eTag = :eTag,
            lastModified = :lastModified,
            tempFilePath = :tempFilePath,
            errorMessage = :errorMessage
        WHERE id = :id
        """
    )
    suspend fun updateProgress(
        id: Long,
        status: String,
        downloadedBytes: Long,
        totalBytes: Long,
        progressPercent: Int,
        speedBytesPerSec: Long,
        etaSeconds: Long,
        acceptsRanges: Boolean,
        segmentsCount: Int,
        eTag: String,
        lastModified: String,
        tempFilePath: String,
        errorMessage: String?
    )

    @Query(
        """
        UPDATE downloads
        SET status = :status,
            speedBytesPerSec = 0,
            etaSeconds = -1,
            errorMessage = :errorMessage,
            retryCount = :retryCount
        WHERE id = :id
        """
    )
    suspend fun updateState(
        id: Long,
        status: String,
        errorMessage: String? = null,
        retryCount: Int = 0
    )

    @Query(
        """
        UPDATE downloads
        SET status = 'COMPLETED',
            fileName = :fileName,
            mimeType = :mimeType,
            downloadedBytes = :finalBytes,
            totalBytes = :finalBytes,
            progressPercent = 100,
            speedBytesPerSec = 0,
            etaSeconds = 0,
            destinationUri = :destinationUri,
            localPath = :localPath,
            tempFilePath = '',
            completedAt = :completedAt,
            errorMessage = NULL
        WHERE id = :id
        """
    )
    suspend fun markCompleted(
        id: Long,
        fileName: String,
        mimeType: String,
        finalBytes: Long,
        destinationUri: String,
        localPath: String,
        completedAt: Long
    )

    @Query("UPDATE downloads SET fileName = :fileName, mimeType = :mimeType, totalBytes = :totalBytes, destinationUri = :destinationUri, tempFilePath = :tempFilePath WHERE id = :id")
    suspend fun updateMetadata(
        id: Long,
        fileName: String,
        mimeType: String,
        totalBytes: Long,
        destinationUri: String,
        tempFilePath: String
    )

    @Query("DELETE FROM downloads WHERE status = 'COMPLETED'")
    suspend fun clearCompleted()

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads")
    suspend fun clearAll()
}

@Dao
interface ClosedTabDao {
    @Query("SELECT * FROM closed_tabs ORDER BY closedAt DESC LIMIT 30")
    fun observeAll(): Flow<List<ClosedTabEntity>>

    @Query("SELECT * FROM closed_tabs ORDER BY closedAt DESC LIMIT 1")
    suspend fun getLatest(): ClosedTabEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ClosedTabEntity): Long

    @Query("DELETE FROM closed_tabs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM closed_tabs")
    suspend fun clearAll()
}

@Dao
interface WebsitePermissionDao {
    @Query("SELECT * FROM website_permissions ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<WebsitePermissionEntity>>

    @Query("SELECT * FROM website_permissions WHERE origin = :origin ORDER BY permissionType ASC")
    fun observeByOrigin(origin: String): Flow<List<WebsitePermissionEntity>>

    @Query("SELECT * FROM website_permissions WHERE permissionType = :permissionType ORDER BY updatedAt DESC")
    fun observeByType(permissionType: String): Flow<List<WebsitePermissionEntity>>

    @Query("SELECT * FROM website_permissions WHERE origin = :origin AND permissionType = :permissionType LIMIT 1")
    suspend fun getPermission(origin: String, permissionType: String): WebsitePermissionEntity?

    @Query("SELECT * FROM website_permissions WHERE origin = :origin")
    suspend fun getAllForOrigin(origin: String): List<WebsitePermissionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WebsitePermissionEntity): Long

    @Query("DELETE FROM website_permissions WHERE origin = :origin AND permissionType = :permissionType")
    suspend fun deleteByOriginAndType(origin: String, permissionType: String)

    @Query("DELETE FROM website_permissions WHERE origin = :origin")
    suspend fun deleteByOrigin(origin: String)

    @Query("DELETE FROM website_permissions WHERE sessionOnly = 1")
    suspend fun deleteAllSessionOnly()

    @Query("DELETE FROM website_permissions WHERE expiresAt IS NOT NULL AND expiresAt <= :now")
    suspend fun deleteExpired(now: Long)

    @Query("DELETE FROM website_permissions")
    suspend fun clearAll()
}

@Dao
interface WebsiteNotificationDao {
    @Query("SELECT * FROM website_notifications ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<WebsiteNotificationEntity>>

    @Query("SELECT COUNT(*) FROM website_notifications WHERE isRead = 0")
    fun observeUnreadCount(): Flow<Int>

    @Query("SELECT * FROM website_notifications WHERE origin = :origin ORDER BY timestamp DESC")
    fun observeByOrigin(origin: String): Flow<List<WebsiteNotificationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: WebsiteNotificationEntity): Long

    @Query("UPDATE website_notifications SET isRead = 1 WHERE id = :id")
    suspend fun markAsRead(id: Long)

    @Query("UPDATE website_notifications SET isRead = 1")
    suspend fun markAllAsRead()

    @Query("DELETE FROM website_notifications WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM website_notifications WHERE origin = :origin")
    suspend fun deleteByOrigin(origin: String)

    @Query("DELETE FROM website_notifications")
    suspend fun clearAll()
}

@Dao
interface AiAssistantDao {
    @Query("SELECT * FROM ai_conversations ORDER BY updatedAt DESC")
    fun observeConversations(): Flow<List<AiConversationEntity>>

    @Query("SELECT * FROM ai_conversations ORDER BY updatedAt ASC")
    suspend fun getAllConversationsForMigration(): List<AiConversationEntity>

    @Query("SELECT * FROM ai_conversations WHERE id = :conversationId LIMIT 1")
    fun observeConversationById(conversationId: Long): Flow<AiConversationEntity?>

    @Query("SELECT * FROM ai_conversations WHERE id = :conversationId LIMIT 1")
    suspend fun getConversationById(conversationId: Long): AiConversationEntity?

    @Query("SELECT * FROM ai_conversations ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestConversation(): AiConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: AiConversationEntity): Long

    @Query(
        """
        UPDATE ai_conversations
        SET title = :title,
            updatedAt = :updatedAt,
            lastMessagePreview = :preview,
            messageCount = :messageCount
        WHERE id = :conversationId
        """
    )
    suspend fun updateConversationSummary(
        conversationId: Long,
        title: String,
        updatedAt: Long,
        preview: String,
        messageCount: Int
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

    @Query("SELECT * FROM ai_messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    fun observeMessagesForConversation(conversationId: Long): Flow<List<AiMessageEntity>>

    @Query("SELECT * FROM ai_messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    suspend fun getMessagesForConversation(conversationId: Long): List<AiMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: AiMessageEntity): Long

    @Query("DELETE FROM ai_messages WHERE conversationId = :conversationId")
    suspend fun clearMessagesForConversation(conversationId: Long)
}

@Dao
interface TabSessionDao {
    @Query("SELECT * FROM persisted_tabs ORDER BY tabOrder ASC")
    fun observeAllTabs(): Flow<List<PersistedTabEntity>>

    @Query("SELECT * FROM persisted_tabs ORDER BY tabOrder ASC")
    suspend fun getAllTabsSnapshot(): List<PersistedTabEntity>

    @Query("SELECT * FROM browser_session_meta WHERE id = 1 LIMIT 1")
    fun observeSessionMeta(): Flow<BrowserSessionMetaEntity?>

    @Query("SELECT * FROM browser_session_meta WHERE id = 1 LIMIT 1")
    suspend fun getSessionMeta(): BrowserSessionMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTabs(tabs: List<PersistedTabEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTab(tab: PersistedTabEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSessionMeta(meta: BrowserSessionMetaEntity)

    @Query("UPDATE persisted_tabs SET sessionStatePath = :path, lastUpdatedAt = :updatedAt WHERE tabId = :tabId")
    suspend fun updateSessionStatePath(tabId: String, path: String?, updatedAt: Long)

    @Query("UPDATE browser_session_meta SET activeTabId = :activeTabId, lastSavedAt = :savedAt, wasCleanExit = :wasCleanExit WHERE id = 1")
    suspend fun updateSessionMetaStatus(activeTabId: String?, savedAt: Long, wasCleanExit: Boolean)

    @Query("DELETE FROM persisted_tabs WHERE tabId NOT IN (:keepIds)")
    suspend fun deleteTabsNotIn(keepIds: List<String>)

    @Query("DELETE FROM persisted_tabs WHERE tabId = :tabId")
    suspend fun deleteTabById(tabId: String)

    @Query("DELETE FROM persisted_tabs")
    suspend fun clearAllTabs()

    @Query("DELETE FROM browser_session_meta")
    suspend fun clearSessionMeta()

    @androidx.room.Transaction
    suspend fun replaceSessionSnapshot(
        tabs: List<PersistedTabEntity>,
        meta: BrowserSessionMetaEntity
    ) {
        if (tabs.isEmpty()) {
            clearAllTabs()
        } else {
            val keepIds = tabs.map { it.tabId }
            deleteTabsNotIn(keepIds)
            upsertTabs(tabs)
        }
        upsertSessionMeta(meta)
    }
}
