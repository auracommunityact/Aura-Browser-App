package com.example.history

import com.example.database.HistoryDao
import com.example.database.HistoryEntity
import com.example.favicons.FaviconDomainKey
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

    suspend fun recordVisit(
        url: String,
        title: String,
        isIncognito: Boolean,
        faviconUrl: String? = null
    ) {
        if (isIncognito) return
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl.startsWith("about:") || cleanUrl.startsWith("javascript:")) return

        val existing = historyDao.getByUrl(cleanUrl)
        val now = System.currentTimeMillis()
        val resolvedFavicon = faviconUrl?.takeIf { it.isNotBlank() } ?: existing?.faviconUrl
        val entry = if (existing != null) {
            existing.copy(
                title = title.ifBlank { existing.title.ifBlank { cleanUrl } },
                faviconUrl = resolvedFavicon,
                visitedAt = now,
                visitCount = existing.visitCount + 1
            )
        } else {
            HistoryEntity(
                url = cleanUrl,
                title = title.ifBlank { cleanUrl },
                faviconUrl = resolvedFavicon,
                visitedAt = now,
                visitCount = 1
            )
        }
        historyDao.upsert(entry)
    }

    /**
     * Updates persisted favicon URLs only for history records whose normalized domain matches
     * [domainKey], preventing any cross-domain favicon contamination.
     */
    suspend fun updateFaviconForDomain(domainKey: String, faviconUrl: String) {
        if (domainKey.isBlank() || faviconUrl.isBlank()) return
        val rows = historyDao.getAllSnapshot()
        rows.forEach { row ->
            if (FaviconDomainKey.normalize(row.url) == domainKey && row.faviconUrl != faviconUrl) {
                historyDao.updateFaviconById(row.id, faviconUrl)
            }
        }
    }

    suspend fun deleteEntry(id: Long) {
        historyDao.deleteById(id)
    }

    suspend fun deleteSince(sinceEpochMs: Long) {
        historyDao.deleteSince(sinceEpochMs)
    }

    suspend fun clearAll() {
        historyDao.clearAll()
    }
}
