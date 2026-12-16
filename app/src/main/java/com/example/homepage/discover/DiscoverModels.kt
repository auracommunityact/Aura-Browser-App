package com.example.homepage.discover

import com.example.homepage.data.DiscoverArticleEntity
import java.util.concurrent.TimeUnit

enum class DiscoverCategory(val id: String, val displayName: String, val hindiLabel: String) {
    TECHNOLOGY("technology", "Technology", "तकनीक"),
    INDIA("india", "India", "भारत"),
    WORLD("world", "World", "दुनिया"),
    BUSINESS("business", "Business", "व्यापार"),
    SCIENCE("science", "Science", "विज्ञान"),
    GAMING("gaming", "Gaming", "गेमिंग"),
    SPORTS("sports", "Sports", "खेल"),
    ENTERTAINMENT("entertainment", "Entertainment", "मनोरंजन");

    companion object {
        fun fromId(raw: String?): DiscoverCategory? {
            return entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
        }
    }
}

enum class DiscoverLanguage(val code: String, val displayName: String, val nativeName: String) {
    ENGLISH("en", "English", "English"),
    HINDI("hi", "Hindi", "हिन्दी");

    companion object {
        fun fromCode(raw: String?): DiscoverLanguage? {
            return entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) }
        }
    }
}

sealed interface DiscoverFilter {
    data object ForYou : DiscoverFilter
    data object Saved : DiscoverFilter
    data class Category(val category: DiscoverCategory) : DiscoverFilter
}

data class DiscoverFeedSource(
    val id: String,
    val publisherName: String,
    val publisherDomain: String,
    val feedUrl: String,
    val category: DiscoverCategory,
    val language: DiscoverLanguage,
    val isTrendingFeed: Boolean = false
)

data class ParsedFeedItem(
    val rawUrl: String,
    val canonicalUrl: String,
    val title: String,
    val titleFingerprint: String,
    val description: String,
    val imageUrl: String?,
    val publishedAt: Long
)

data class DiscoverUiState(
    val articles: List<DiscoverArticleEntity> = emptyList(),
    val visibleCount: Int = INITIAL_PAGE_SIZE,
    val totalAvailableCount: Int = 0,
    val selectedFilter: DiscoverFilter = DiscoverFilter.ForYou,
    val selectedInterests: Set<DiscoverCategory> = DiscoverCategory.entries.toSet(),
    val selectedLanguages: Set<DiscoverLanguage> = setOf(DiscoverLanguage.ENGLISH),
    val savedCount: Int = 0,
    val isInitialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isOffline: Boolean = false,
    val errorMessage: String? = null,
    val lastUpdatedAt: Long? = null
) {
    val paginatedArticles: List<DiscoverArticleEntity>
        get() = articles.take(visibleCount)

    val hasMorePages: Boolean
        get() = visibleCount < articles.size

    companion object {
        const val INITIAL_PAGE_SIZE = 12
        const val PAGE_INCREMENT = 12
    }
}

object DiscoverTimeFormatter {
    fun formatRelativeTime(publishedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (publishedAtMs <= 0L) return "Recent"
        val diffMs = (nowMs - publishedAtMs).coerceAtLeast(0L)
        val minutes = TimeUnit.MILLISECONDS.toMinutes(diffMs)
        val hours = TimeUnit.MILLISECONDS.toHours(diffMs)
        val days = TimeUnit.MILLISECONDS.toDays(diffMs)
        return when {
            minutes < 2 -> "Just now"
            minutes < 60 -> "${minutes}m ago"
            hours < 24 -> "${hours}h ago"
            days < 7 -> "${days}d ago"
            else -> "${days / 7}w ago"
        }
    }
}
