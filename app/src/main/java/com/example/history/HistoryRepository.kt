package com.example.history

import com.example.database.HistoryDao
import com.example.database.HistoryEntity
import kotlinx.coroutines.flow.Flow

/**
 * Local-first Browsing History repository backed by Room.
 * Strictly never sends browsing history to external servers and never records Private mode visits.
 */
class HistoryRepository(
    private val historyDao: HistoryDao
) {
    fun observeAll(): Flow<List<HistoryEntity>> = historyDao.observeAll()

    fun observeRecent(limit: Int = 8): Flow<List<HistoryEntity>> = historyDao.observeRecent(limit)

    fun search(query: String): Flow<List<HistoryEntity>> = historyDao.search(query)

    suspend fun recordVisit(url: String, title: String, isIncognito: Boolean) {
        if (isIncognito) return
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl.startsWith("about:") || cleanUrl.startsWith("javascript:")) return

        val existing = historyDao.getByUrl(cleanUrl)
        val now = System.currentTimeMillis()
        val entry = if (existing != null) {
            existing.copy(
                title = title.ifBlank { existing.title.ifBlank { cleanUrl } },
                visitedAt = now,
                visitCount = existing.visitCount + 1
            )
        } else {
            HistoryEntity(
                url = cleanUrl,
                title = title.ifBlank { cleanUrl },
                visitedAt = now,
                visitCount = 1
            )
        }
        historyDao.upsert(entry)
    }

    suspend fun deleteEntry(id: Long) {
        historyDao.deleteById(id)
    }

    suspend fun clearAll() {
        historyDao.clearAll()
    }
}
