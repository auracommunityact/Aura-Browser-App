package com.example.history

import com.example.cloud.CloudHistoryItem
import com.example.cloud.CloudSyncRepository
import com.example.database.HistoryDao
import com.example.database.HistoryEntity
import com.example.search.SearchUrlResolver
import kotlinx.coroutines.flow.Flow

class HistoryRepository(
    private val historyDao: HistoryDao,
    private val cloudSync: CloudSyncRepository
) {
    val allHistory: Flow<List<HistoryEntity>> = historyDao.observeAll()
    val recentHistory: Flow<List<HistoryEntity>> = historyDao.observeRecent(8)

    fun searchHistory(query: String): Flow<List<HistoryEntity>> =
        if (query.isBlank()) allHistory else historyDao.search(query)

    suspend fun recordVisit(title: String, url: String) {
        if (url.isBlank() || url.startsWith("about:")) return
        val existing = historyDao.getByUrl(url)
        val nextCount = (existing?.visitCount ?: 0) + 1
        val resolvedTitle = title.trim().ifBlank { SearchUrlResolver.extractHost(url) }
        val favicon = existing?.faviconUrl ?: SearchUrlResolver.buildFaviconUrl(url)

        val entity = HistoryEntity(
            id = existing?.id ?: 0L,
            title = resolvedTitle,
            url = url,
            faviconUrl = favicon,
            visitedAt = System.currentTimeMillis(),
            visitCount = nextCount,
            cloudDocId = cloudSync.stableDocId("hist", url)
        )
        historyDao.upsert(entity)
        cloudSync.upsertHistory(resolvedTitle, url, favicon, nextCount)
    }

    suspend fun mergeFromCloud(items: List<CloudHistoryItem>) {
        items.forEach { cloud ->
            if (cloud.url.isNotBlank()) {
                val local = historyDao.getByUrl(cloud.url)
                val cloudTime = cloud.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                if (local == null || cloudTime > local.visitedAt) {
                    historyDao.upsert(
                        HistoryEntity(
                            id = local?.id ?: 0L,
                            title = cloud.title.ifBlank { SearchUrlResolver.extractHost(cloud.url) },
                            url = cloud.url,
                            faviconUrl = cloud.faviconUrl ?: SearchUrlResolver.buildFaviconUrl(cloud.url),
                            visitedAt = cloudTime,
                            visitCount = maxOf(local?.visitCount ?: 1, cloud.visitCount.toInt()),
                            cloudDocId = cloud.id
                        )
                    )
                }
            }
        }
    }

    suspend fun deleteEntry(entry: HistoryEntity) {
        historyDao.deleteById(entry.id)
        cloudSync.deleteHistoryByUrl(entry.url)
    }

    suspend fun clearAll() {
        historyDao.clearAll()
        cloudSync.clearAllCloudHistory()
    }
}
