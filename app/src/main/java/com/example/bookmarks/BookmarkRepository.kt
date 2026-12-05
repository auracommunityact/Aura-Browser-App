package com.example.bookmarks

import com.example.cloud.CloudBookmark
import com.example.cloud.CloudSyncRepository
import com.example.database.BookmarkDao
import com.example.database.BookmarkEntity
import com.example.search.SearchUrlResolver
import kotlinx.coroutines.flow.Flow

class BookmarkRepository(
    private val bookmarkDao: BookmarkDao,
    private val cloudSync: CloudSyncRepository
) {
    val allBookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()

    fun observeIsBookmarked(url: String): Flow<Boolean> = bookmarkDao.observeIsBookmarked(url)

    suspend fun addOrUpdateBookmark(
        title: String,
        url: String,
        folder: String = "General"
    ): Boolean {
        if (url.isBlank() || url.startsWith("about:")) return false
        val existing = bookmarkDao.getByUrl(url)
        val safeTitle = title.trim().ifBlank { SearchUrlResolver.extractHost(url) }
        val favicon = existing?.faviconUrl ?: SearchUrlResolver.buildFaviconUrl(url)
        val safeFolder = folder.trim().ifBlank { "General" }

        bookmarkDao.upsert(
            BookmarkEntity(
                id = existing?.id ?: 0L,
                title = safeTitle,
                url = url,
                folder = safeFolder,
                faviconUrl = favicon,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                cloudDocId = cloudSync.stableDocId("bm", url)
            )
        )
        cloudSync.upsertBookmark(safeTitle, url, safeFolder, favicon)
        return true
    }

    suspend fun toggleBookmark(title: String, url: String): Boolean {
        if (url.isBlank() || url.startsWith("about:")) return false
        val existing = bookmarkDao.getByUrl(url)
        return if (existing != null) {
            bookmarkDao.deleteById(existing.id)
            cloudSync.deleteBookmarkByUrl(url)
            false
        } else {
            addOrUpdateBookmark(title, url)
            true
        }
    }

    suspend fun deleteBookmark(bookmark: BookmarkEntity) {
        bookmarkDao.deleteById(bookmark.id)
        cloudSync.deleteBookmarkByUrl(bookmark.url)
    }

    suspend fun mergeFromCloud(items: List<CloudBookmark>) {
        items.forEach { cloud ->
            if (cloud.url.isNotBlank()) {
                val local = bookmarkDao.getByUrl(cloud.url)
                if (local == null) {
                    bookmarkDao.upsert(
                        BookmarkEntity(
                            title = cloud.title.ifBlank { SearchUrlResolver.extractHost(cloud.url) },
                            url = cloud.url,
                            folder = cloud.folder.ifBlank { "General" },
                            faviconUrl = cloud.faviconUrl ?: SearchUrlResolver.buildFaviconUrl(cloud.url),
                            createdAt = cloud.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                            cloudDocId = cloud.id
                        )
                    )
                }
            }
        }
    }
}
