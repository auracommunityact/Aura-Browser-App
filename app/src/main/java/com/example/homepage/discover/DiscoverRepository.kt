package com.example.homepage.discover

import android.content.Context
import android.util.Log
import com.example.homepage.data.DiscoverArticleEntity
import com.example.homepage.data.DiscoverDao
import com.example.homepage.data.DiscoverInterestEntity
import com.example.homepage.data.DiscoverLanguageEntity
import com.example.homepage.data.DiscoverSignalEntity
import com.example.search.SearchManager
import com.example.search.SearchUrlResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class DiscoverRefreshResult(
    val fetchedCount: Int,
    val succeededFeeds: Int,
    val attemptedFeeds: Int,
    val isOffline: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Local-first VEYRA Discover Repository:
 * - Fetches public RSS & Atom feeds directly from publishers via OkHttp with strict timeouts and bounded concurrency.
 * - Normalizes URLs, deduplicates articles, preserves user flags (saved/opened/hidden/reported) in Room.
 * - Stores all personalization signals strictly on-device—never uploaded externally.
 */
class DiscoverRepository(
    private val context: Context,
    private val discoverDao: DiscoverDao,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val refreshMutex = Mutex()
    private val fetchSemaphore = Semaphore(permits = 4)

    val visibleArticlesFlow: Flow<List<DiscoverArticleEntity>> = discoverDao.observeVisibleArticles(400)
    val savedArticlesFlow: Flow<List<DiscoverArticleEntity>> = discoverDao.observeSavedArticles()
    val signalsFlow: Flow<List<DiscoverSignalEntity>> = discoverDao.observeSignals()

    val selectedInterestsFlow: Flow<Set<DiscoverCategory>> = discoverDao.observeInterests().map { rows ->
        if (rows.isEmpty()) {
            DiscoverCategory.entries.toSet()
        } else {
            rows.filter { it.isSelected }
                .mapNotNull { DiscoverCategory.fromId(it.category) }
                .toSet()
                .ifEmpty { DiscoverCategory.entries.toSet() }
        }
    }

    val selectedLanguagesFlow: Flow<Set<DiscoverLanguage>> = discoverDao.observeLanguages().map { rows ->
        if (rows.isEmpty()) {
            setOf(DiscoverLanguage.ENGLISH)
        } else {
            rows.filter { it.isSelected }
                .mapNotNull { DiscoverLanguage.fromCode(it.languageCode) }
                .toSet()
                .ifEmpty { setOf(DiscoverLanguage.ENGLISH) }
        }
    }

    suspend fun ensureDefaultsInitialized() = withContext(Dispatchers.IO) {
        if (discoverDao.getInterests().isEmpty()) {
            val now = nowProvider()
            discoverDao.upsertInterests(
                DiscoverCategory.entries.map { cat ->
                    DiscoverInterestEntity(category = cat.id, isSelected = true, updatedAt = now)
                }
            )
        }
        if (discoverDao.getLanguages().isEmpty()) {
            val now = nowProvider()
            discoverDao.upsertLanguages(
                listOf(
                    DiscoverLanguageEntity(languageCode = DiscoverLanguage.ENGLISH.code, isSelected = true, updatedAt = now),
                    DiscoverLanguageEntity(languageCode = DiscoverLanguage.HINDI.code, isSelected = false, updatedAt = now)
                )
            )
        }
    }

    suspend fun refreshIfStale(force: Boolean = false): DiscoverRefreshResult = refreshMutex.withLock {
        ensureDefaultsInitialized()
        val now = nowProvider()
        val lastFetched = withContext(Dispatchers.IO) { discoverDao.getLastFetchedAt() }

        if (!force && lastFetched != null && (now - lastFetched) < STALE_FEED_THRESHOLD_MS) {
            return DiscoverRefreshResult(fetchedCount = 0, succeededFeeds = 0, attemptedFeeds = 0)
        }

        if (!SearchManager.isNetworkAvailable(context)) {
            return DiscoverRefreshResult(
                fetchedCount = 0,
                succeededFeeds = 0,
                attemptedFeeds = 0,
                isOffline = true,
                errorMessage = "You're offline. Showing saved and cached stories."
            )
        }

        val activeInterests = withContext(Dispatchers.IO) {
            discoverDao.getInterests()
                .filter { it.isSelected }
                .mapNotNull { DiscoverCategory.fromId(it.category) }
                .toSet()
                .ifEmpty { DiscoverCategory.entries.toSet() }
        }
        val activeLanguages = withContext(Dispatchers.IO) {
            discoverDao.getLanguages()
                .filter { it.isSelected }
                .mapNotNull { DiscoverLanguage.fromCode(it.languageCode) }
                .toSet()
                .ifEmpty { setOf(DiscoverLanguage.ENGLISH) }
        }

        val targetFeeds = DiscoverFeedRegistry.selectFeedsFor(
            languages = activeLanguages,
            categories = activeInterests,
            includeTrendingExploration = true
        )
        if (targetFeeds.isEmpty()) {
            return DiscoverRefreshResult(fetchedCount = 0, succeededFeeds = 0, attemptedFeeds = 0)
        }

        val existingFlags = withContext(Dispatchers.IO) {
            discoverDao.getExistingArticleFlags().associateBy { it.canonicalUrl }
        }

        val fetchedLists = withContext(Dispatchers.IO) {
            coroutineScope {
                targetFeeds.map { source ->
                    async {
                        fetchSemaphore.withPermit {
                            fetchSingleFeedWithRetry(source, now, existingFlags)
                        }
                    }
                }.awaitAll()
            }
        }

        val succeededFeeds = fetchedLists.count { it != null }
        val mergedByCanonical = LinkedHashMap<String, DiscoverArticleEntity>()
        for (list in fetchedLists) {
            if (list == null) continue
            for (article in list) {
                val existing = mergedByCanonical[article.canonicalUrl]
                if (existing == null || (existing.imageUrl.isNullOrBlank() && !article.imageUrl.isNullOrBlank())) {
                    mergedByCanonical[article.canonicalUrl] = article
                }
            }
        }

        val toPersist = mergedByCanonical.values.toList()
        if (toPersist.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                discoverDao.upsertArticles(toPersist)
                discoverDao.pruneOldUnsavedArticles(now - CACHE_RETENTION_MS)
            }
        }

        DiscoverRefreshResult(
            fetchedCount = toPersist.size,
            succeededFeeds = succeededFeeds,
            attemptedFeeds = targetFeeds.size,
            isOffline = false,
            errorMessage = if (succeededFeeds == 0) {
                "Couldn't refresh news feeds right now. Pull down or tap retry."
            } else {
                null
            }
        )
    }

    private suspend fun fetchSingleFeedWithRetry(
        source: DiscoverFeedSource,
        fetchedAtMs: Long,
        existingFlags: Map<String, com.example.homepage.data.ArticleUserFlags>
    ): List<DiscoverArticleEntity>? {
        for (attempt in 0..1) {
            val xml = executeFeedGet(source.feedUrl)
            if (xml != null) {
                val parsedItems = RssAtomFeedParser.parse(xml, maxItems = 18, nowMs = fetchedAtMs)
                val iconUrl = SearchUrlResolver.buildFaviconUrl("https://${source.publisherDomain}")
                return parsedItems.map { item ->
                    val flags = existingFlags[item.canonicalUrl]
                    DiscoverArticleEntity(
                        canonicalUrl = item.canonicalUrl,
                        rawUrl = item.rawUrl,
                        title = item.title,
                        titleFingerprint = item.titleFingerprint,
                        description = item.description,
                        publisherName = source.publisherName,
                        publisherDomain = source.publisherDomain,
                        publisherIconUrl = iconUrl,
                        imageUrl = item.imageUrl,
                        category = source.category.id,
                        language = source.language.code,
                        publishedAt = item.publishedAt,
                        fetchedAt = fetchedAtMs,
                        isTrending = source.isTrendingFeed,
                        isSaved = flags?.isSaved ?: false,
                        isOpened = flags?.isOpened ?: false,
                        openedAt = flags?.openedAt,
                        isHidden = flags?.isHidden ?: false,
                        isReported = flags?.isReported ?: false
                    )
                }
            }
            if (attempt == 0) {
                delay(450L)
            }
        }
        return null
    }

    private fun executeFeedGet(url: String): String? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "VeyraBrowser/1.0 (Android; RSS Discover)")
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.5")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val source = body.source()
                source.request(MAX_FEED_BYTES.toLong())
                val buffer = source.buffer
                val len = minOf(buffer.size, MAX_FEED_BYTES.toLong())
                buffer.readByteArray(len).toString(Charsets.UTF_8)
            }
        }.onFailure {
            Log.d(TAG, "Feed fetch failed for $url: ${it.javaClass.simpleName}")
        }.getOrNull()
    }

    // ==================== ON-DEVICE PERSONALIZATION ACTIONS ====================

    suspend fun onArticleOpened(article: DiscoverArticleEntity) = withContext(Dispatchers.IO) {
        val now = nowProvider()
        discoverDao.markOpened(article.canonicalUrl, now)
        adjustSignal(DiscoverRanker.SIGNAL_TYPE_TOPIC, article.category, delta = +4.5f, now = now)
        adjustSignal(DiscoverRanker.SIGNAL_TYPE_SOURCE, article.publisherDomain, delta = +2.5f, now = now)
    }

    suspend fun toggleSaveArticle(article: DiscoverArticleEntity): Boolean = withContext(Dispatchers.IO) {
        val nextSaved = !article.isSaved
        discoverDao.setSaved(article.canonicalUrl, nextSaved)
        if (nextSaved) {
            val now = nowProvider()
            adjustSignal(DiscoverRanker.SIGNAL_TYPE_TOPIC, article.category, delta = +8.0f, now = now)
            adjustSignal(DiscoverRanker.SIGNAL_TYPE_SOURCE, article.publisherDomain, delta = +5.0f, now = now)
        }
        nextSaved
    }

    suspend fun hideStory(article: DiscoverArticleEntity) = withContext(Dispatchers.IO) {
        discoverDao.markHidden(article.canonicalUrl)
        adjustSignal(DiscoverRanker.SIGNAL_TYPE_TOPIC, article.category, delta = -5.0f, now = nowProvider())
    }

    suspend fun markNotInterestedInTopic(article: DiscoverArticleEntity) = withContext(Dispatchers.IO) {
        val now = nowProvider()
        discoverDao.markHidden(article.canonicalUrl)
        adjustSignal(DiscoverRanker.SIGNAL_TYPE_TOPIC, article.category, delta = -36.0f, now = now)
    }

    suspend fun lessFromSource(article: DiscoverArticleEntity) = withContext(Dispatchers.IO) {
        val now = nowProvider()
        discoverDao.markHidden(article.canonicalUrl)
        adjustSignal(DiscoverRanker.SIGNAL_TYPE_SOURCE, article.publisherDomain, delta = -42.0f, now = now)
    }

    suspend fun moreFromTopic(article: DiscoverArticleEntity) = withContext(Dispatchers.IO) {
        val now = nowProvider()
        discoverDao.upsertInterest(DiscoverInterestEntity(category = article.category, isSelected = true, updatedAt = now))
        adjustSignal(DiscoverRanker.SIGNAL_TYPE_TOPIC, article.category, delta = +20.0f, now = now)
    }

    suspend fun reportContent(article: DiscoverArticleEntity) = withContext(Dispatchers.IO) {
        val now = nowProvider()
        discoverDao.markReported(article.canonicalUrl)
        adjustSignal(DiscoverRanker.SIGNAL_TYPE_SOURCE, article.publisherDomain, delta = -25.0f, now = now)
    }

    suspend fun setInterestSelected(category: DiscoverCategory, selected: Boolean) = withContext(Dispatchers.IO) {
        val now = nowProvider()
        discoverDao.upsertInterest(
            DiscoverInterestEntity(category = category.id, isSelected = selected, updatedAt = now)
        )
        if (selected) {
            val existing = discoverDao.getSignal(DiscoverRanker.topicSignalKey(category.id))
            if (existing != null && existing.weight < 0f) {
                discoverDao.upsertSignal(existing.copy(weight = 0f, updatedAt = now))
            }
        }
    }

    suspend fun setLanguageSelected(language: DiscoverLanguage, selected: Boolean): Boolean = withContext(Dispatchers.IO) {
        val current = discoverDao.getLanguages()
            .filter { it.isSelected }
            .mapNotNull { DiscoverLanguage.fromCode(it.languageCode) }
            .toMutableSet()
            .ifEmpty { mutableSetOf(DiscoverLanguage.ENGLISH) }

        if (!selected && current.size <= 1 && language in current) {
            return@withContext false // Always keep at least one active language
        }
        discoverDao.upsertLanguage(
            DiscoverLanguageEntity(languageCode = language.code, isSelected = selected, updatedAt = nowProvider())
        )
        true
    }

    suspend fun resetPersonalization() = withContext(Dispatchers.IO) {
        val now = nowProvider()
        discoverDao.clearSignals()
        discoverDao.resetArticleInteractions()
        discoverDao.upsertInterests(
            DiscoverCategory.entries.map { cat ->
                DiscoverInterestEntity(category = cat.id, isSelected = true, updatedAt = now)
            }
        )
        discoverDao.upsertLanguages(
            listOf(
                DiscoverLanguageEntity(languageCode = DiscoverLanguage.ENGLISH.code, isSelected = true, updatedAt = now),
                DiscoverLanguageEntity(languageCode = DiscoverLanguage.HINDI.code, isSelected = false, updatedAt = now)
            )
        )
    }

    private suspend fun adjustSignal(type: String, target: String, delta: Float, now: Long) {
        val normalizedTarget = target.lowercase()
        val key = "$type:$normalizedTarget"
        val existing = discoverDao.getSignal(key)
        val updatedWeight = ((existing?.weight ?: 0f) + delta).coerceIn(-80f, 60f)
        discoverDao.upsertSignal(
            DiscoverSignalEntity(
                signalKey = key,
                signalType = type,
                targetKey = normalizedTarget,
                weight = updatedWeight,
                updatedAt = now
            )
        )
    }

    companion object {
        private const val TAG = "VeyraDiscoverRepo"
        const val STALE_FEED_THRESHOLD_MS = 20 * 60 * 1000L // 20 minutes
        private const val CACHE_RETENTION_MS = 7L * 24 * 60 * 60 * 1000L // 7 days
        private const val MAX_FEED_BYTES = 1_500_000 // 1.5 MB XML safety cap

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .callTimeout(12, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }
    }
}
