package com.example.homepage.discover

import com.example.homepage.data.DiscoverArticleEntity
import com.example.homepage.data.DiscoverSignalEntity
import kotlin.math.exp

/**
 * 100% On-Device Personalization & Ranking Engine for VEYRA Discover.
 *
 * Ranks articles strictly locally using:
 * 1. Selected user topic interests
 * 2. Explicit local signals (More from topic, Not interested, Less from source, Saved/Opened affinities)
 * 3. Freshness time-decay curve (half-life ~14h)
 * 4. Duplicate headline fingerprint & hidden/reported filtering
 * 5. Already-read demotion
 * 6. Source diversity interleaving (prevents consecutive publisher flooding)
 * 7. Trending exploration injection so the feed stays fresh and non-repetitive
 */
object DiscoverRanker {

    const val SIGNAL_TYPE_TOPIC = "topic"
    const val SIGNAL_TYPE_SOURCE = "source"

    fun topicSignalKey(categoryId: String): String = "$SIGNAL_TYPE_TOPIC:${categoryId.lowercase()}"
    fun sourceSignalKey(domain: String): String = "$SIGNAL_TYPE_SOURCE:${domain.lowercase()}"

    fun rankArticles(
        articles: List<DiscoverArticleEntity>,
        selectedInterests: Set<DiscoverCategory>,
        selectedLanguages: Set<DiscoverLanguage>,
        signals: List<DiscoverSignalEntity>,
        filter: DiscoverFilter,
        nowMs: Long = System.currentTimeMillis()
    ): List<DiscoverArticleEntity> {
        if (articles.isEmpty()) return emptyList()

        val activeLangCodes = selectedLanguages
            .ifEmpty { setOf(DiscoverLanguage.ENGLISH) }
            .map { it.code }
            .toSet()

        val signalWeights = signals.associate { it.signalKey to it.weight }
        val interestIds = selectedInterests.map { it.id }.toSet()

        // 1. Filter hidden, reported, language, and active tab filter
        val filtered = articles.filter { article ->
            if (article.isHidden || article.isReported) return@filter false
            when (filter) {
                DiscoverFilter.Saved -> article.isSaved
                is DiscoverFilter.Category -> {
                    article.category.equals(filter.category.id, ignoreCase = true) &&
                        article.language in activeLangCodes
                }
                DiscoverFilter.ForYou -> article.language in activeLangCodes
            }
        }

        if (filter == DiscoverFilter.Saved) {
            return filtered.sortedByDescending { it.publishedAt }
        }

        // 2. Deduplicate near-identical headlines across multiple publishers/feeds
        val deduped = deduplicateByHeadline(filtered)

        // 3. Score each candidate locally
        val scored = deduped.map { article ->
            article to computeArticleScore(
                article = article,
                interestIds = interestIds,
                signalWeights = signalWeights,
                filter = filter,
                nowMs = nowMs
            )
        }.sortedByDescending { it.second }

        // 4. Separate personalized candidates and diverse trending exploration candidates
        val mainPool = scored.map { it.first }.toMutableList()
        if (filter == DiscoverFilter.ForYou) {
            return applyDiversityAndTrendingMix(
                rankedPool = mainPool,
                interestIds = interestIds,
                signalWeights = signalWeights
            )
        }

        return applySourceDiversity(mainPool)
    }

    internal fun computeArticleScore(
        article: DiscoverArticleEntity,
        interestIds: Set<String>,
        signalWeights: Map<String, Float>,
        filter: DiscoverFilter,
        nowMs: Long
    ): Double {
        var score = 0.0

        // Freshness decay: max +42 points for brand-new articles, half-life ~14 hours
        val ageHours = ((nowMs - article.publishedAt).coerceAtLeast(0L) / 3_600_000.0)
        val freshnessScore = 42.0 * exp(-0.0495 * ageHours)
        score += freshnessScore

        // Selected topic interest boost
        val inSelectedInterests = article.category in interestIds
        if (filter == DiscoverFilter.ForYou) {
            score += if (inSelectedInterests) 28.0 else 4.0
        }

        // Editorial richness (cards with verified publisher images look & scan better)
        if (!article.imageUrl.isNullOrBlank()) {
            score += 7.0
        }
        if (article.description.length >= 40) {
            score += 3.0
        }

        // Explicit local topic & source preference signals
        val topicWeight = signalWeights[topicSignalKey(article.category)] ?: 0f
        val sourceWeight = signalWeights[sourceSignalKey(article.publisherDomain)] ?: 0f
        score += topicWeight.toDouble()
        score += sourceWeight.toDouble()

        // Trending boost for timely broad-interest discovery
        if (article.isTrending && topicWeight > -20f && sourceWeight > -20f) {
            score += 8.0
        }

        // Saved stories retain gentle boost; already-opened articles sink so unread news stays on top
        if (article.isSaved) {
            score += 6.0
        }
        if (article.isOpened) {
            score -= 32.0
        }

        return score
    }

    private fun deduplicateByHeadline(articles: List<DiscoverArticleEntity>): List<DiscoverArticleEntity> {
        val seenFingerprints = HashSet<String>()
        val result = ArrayList<DiscoverArticleEntity>(articles.size)
        // Prefer articles with images and newer timestamps when duplicates exist
        val prioritized = articles.sortedWith(
            compareByDescending<DiscoverArticleEntity> { !it.imageUrl.isNullOrBlank() }
                .thenByDescending { it.publishedAt }
        )
        for (article in prioritized) {
            val fp = article.titleFingerprint
            if (fp.isBlank() || seenFingerprints.add(fp)) {
                result.add(article)
            }
        }
        return result
    }

    /**
     * Prevents publisher clustering (max 1 consecutive card from the same publisher when alternatives exist)
     * and weaves diverse trending exploration stories every ~4th position so the feed never feels repetitive.
     */
    private fun applyDiversityAndTrendingMix(
        rankedPool: MutableList<DiscoverArticleEntity>,
        interestIds: Set<String>,
        signalWeights: Map<String, Float>
    ): List<DiscoverArticleEntity> {
        if (rankedPool.size <= 3) return rankedPool

        // Diverse trending candidates that aren't suppressed by negative user signals
        val trendingCandidates = rankedPool.filter { article ->
            article.isTrending &&
                !article.isOpened &&
                (signalWeights[topicSignalKey(article.category)] ?: 0f) >= -10f &&
                (signalWeights[sourceSignalKey(article.publisherDomain)] ?: 0f) >= -10f &&
                (article.category !in interestIds || interestIds.size == DiscoverCategory.entries.size)
        }.toMutableList()

        val result = ArrayList<DiscoverArticleEntity>(rankedPool.size)
        val usedUrls = HashSet<String>(rankedPool.size)
        val remaining = rankedPool.toMutableList()
        val domainCounts = HashMap<String, Int>()
        var lastDomain: String? = null
        var lastCategory: String? = null

        while (remaining.isNotEmpty()) {
            val position = result.size
            // Every 4th slot (index 3, 7, 11...), try injecting a diverse trending story
            val injectedTrending = if (position > 0 && position % 4 == 3 && trendingCandidates.isNotEmpty()) {
                val candidate = trendingCandidates.firstOrNull { cand ->
                    cand.canonicalUrl !in usedUrls &&
                        cand.publisherDomain != lastDomain &&
                        cand.category != lastCategory
                }
                if (candidate != null) {
                    trendingCandidates.remove(candidate)
                    remaining.removeAll { it.canonicalUrl == candidate.canonicalUrl }
                    candidate
                } else {
                    null
                }
            } else {
                null
            }

            val chosen = injectedTrending ?: run {
                val window = minOf(remaining.size, 8)
                var bestIdx = 0
                var bestPenalty = Int.MAX_VALUE
                for (i in 0 until window) {
                    val item = remaining[i]
                    var penalty = i * 2
                    if (item.publisherDomain == lastDomain) penalty += 20
                    if (item.category == lastCategory) penalty += 6
                    val seenFromDomain = domainCounts[item.publisherDomain] ?: 0
                    penalty += seenFromDomain * 3
                    if (penalty < bestPenalty) {
                        bestPenalty = penalty
                        bestIdx = i
                    }
                }
                remaining.removeAt(bestIdx)
            }

            if (usedUrls.add(chosen.canonicalUrl)) {
                result.add(chosen)
                lastDomain = chosen.publisherDomain
                lastCategory = chosen.category
                domainCounts[chosen.publisherDomain] = (domainCounts[chosen.publisherDomain] ?: 0) + 1
            }
        }
        return result
    }

    private fun applySourceDiversity(pool: MutableList<DiscoverArticleEntity>): List<DiscoverArticleEntity> {
        if (pool.size <= 2) return pool
        val result = ArrayList<DiscoverArticleEntity>(pool.size)
        val remaining = pool.toMutableList()
        var lastDomain: String? = null
        while (remaining.isNotEmpty()) {
            val idx = remaining.indexOfFirst { it.publisherDomain != lastDomain }.takeIf { it >= 0 } ?: 0
            val chosen = remaining.removeAt(idx)
            result.add(chosen)
            lastDomain = chosen.publisherDomain
        }
        return result
    }
}
