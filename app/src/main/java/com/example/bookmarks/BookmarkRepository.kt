package com.example.bookmarks

import com.example.database.BookmarkDao
import com.example.database.BookmarkEntity
import kotlinx.coroutines.flow.Flow

/**
 * Local-first Bookmark repository backed by Room.
 * Never uploads user bookmarks to external servers without explicit opt-in.
 */
class BookmarkRepository(
    private val bookmarkDao: BookmarkDao
) {
    fun observeBookmarks(): Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()

    fun observeIsBookmarked(url: String): Flow<Boolean> = bookmarkDao.observeIsBookmarked(url)

    suspend fun toggleBookmark(
        url: String,
        title: String,
        folder: String = "General"
    ): Boolean {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl.startsWith("about:")) return false

        val existing = bookmarkDao.getByUrl(cleanUrl)
        return if (existing != null) {
            bookmarkDao.deleteById(existing.id)
            false
        } else {
            val entity = BookmarkEntity(
                url = cleanUrl,
                title = title.ifBlank { cleanUrl },
                folder = folder.ifBlank { "General" },
                createdAt = System.currentTimeMillis()
            )
            bookmarkDao.upsert(entity)
            true
        }
    }

    suspend fun addBookmark(
        url: String,
        title: String,
        folder: String = "General"
    ) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val existing = bookmarkDao.getByUrl(cleanUrl)
        val entity = BookmarkEntity(
            id = existing?.id ?: 0,
            url = cleanUrl,
            title = title.ifBlank { cleanUrl },
            folder = folder.ifBlank { "General" },
            createdAt = existing?.createdAt ?: System.currentTimeMillis()
        )
        bookmarkDao.upsert(entity)
    }

    suspend fun updateBookmark(
        id: Long,
        title: String,
        url: String,
        folder: String
    ) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        bookmarkDao.updateBookmark(
            id = id,
            title = title.ifBlank { cleanUrl },
            url = cleanUrl,
            folder = folder.ifBlank { "General" }
        )
    }

    suspend fun deleteBookmark(item: BookmarkEntity) {
        bookmarkDao.deleteById(item.id)
    }
}
