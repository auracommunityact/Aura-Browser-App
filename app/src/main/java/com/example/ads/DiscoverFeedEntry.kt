package com.example.ads

import com.example.homepage.data.DiscoverArticleEntity

/**
 * Interleaved Discover feed entries combining regular editorial articles with
 * optional sponsored slot markers (never populated when ads are disabled, such as
 * Private Mode or Amazon Appstore builds).
 */
sealed interface DiscoverFeedEntry {
    val stableKey: String

    data class Article(val entity: DiscoverArticleEntity) : DiscoverFeedEntry {
        override val stableKey: String = entity.canonicalUrl
    }

    data class NativeAdSlot(val slotKey: String) : DiscoverFeedEntry {
        override val stableKey: String = slotKey
    }
}

/**
 * Builds the Discover feed sequence by inserting one slot marker after every
 * [itemsPerAd] regular news items when [includeAds] is enabled.
 */
fun buildDiscoverFeedEntries(
    articles: List<DiscoverArticleEntity>,
    includeAds: Boolean,
    itemsPerAd: Int = AdMobConfig.NEWS_ITEMS_PER_NATIVE_AD
): List<DiscoverFeedEntry> {
    if (articles.isEmpty()) return emptyList()
    if (!includeAds || itemsPerAd <= 0) {
        return articles.map { DiscoverFeedEntry.Article(it) }
    }

    val entries = ArrayList<DiscoverFeedEntry>(articles.size + (articles.size / itemsPerAd))
    var adSlotIndex = 0
    articles.forEachIndexed { index, article ->
        entries.add(DiscoverFeedEntry.Article(article))
        val positionOneBased = index + 1
        if (positionOneBased % itemsPerAd == 0) {
            entries.add(DiscoverFeedEntry.NativeAdSlot(slotKey = "discover_native_ad_$adSlotIndex"))
            adSlotIndex++
        }
    }
    return entries
}
