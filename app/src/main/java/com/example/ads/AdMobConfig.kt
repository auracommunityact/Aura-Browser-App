package com.example.ads

import com.example.homepage.data.DiscoverArticleEntity

/**
 * Centralized Google AdMob configuration for VEYRA Browser.
 *
 * TEST_MODE MUST remain `true` during development and testing so only Google's
 * official Android test IDs are ever requested. Never request or click live ads
 * during testing.
 */
object AdMobConfig {

    /** Active testing guard. Keep `true` until production release approval. */
    const val TEST_MODE: Boolean = true

    /** Master toggle for Discover feed native ads (no banner/interstitial/rewarded/app-open). */
    const val NATIVE_FEED_ADS_ENABLED: Boolean = true

    /** Official Google Mobile Ads Android TEST Application ID (matches AndroidManifest.xml). */
    const val TEST_APP_ID: String = "ca-app-pub-3940256099942544~3347511713"

    /** Official Google Mobile Ads Android TEST Native Ad Unit ID. */
    const val TEST_NATIVE_AD_UNIT_ID: String = "ca-app-pub-3940256099942544/2247696110"

    /**
     * Future production Native Ad Unit ID placeholder.
     * Intentionally blank while [TEST_MODE] is active.
     */
    const val PRODUCTION_NATIVE_AD_UNIT_ID: String = ""

    /** Display one native ad card after approximately every 4 news feed items. */
    const val NEWS_ITEMS_PER_NATIVE_AD: Int = 4

    /** Upper bound of simultaneously retained NativeAd instances to keep memory bounded. */
    const val MAX_CACHED_NATIVE_ADS: Int = 8

    /** Structured logcat tag for AdMob initialization, requests, and errors. */
    const val LOG_TAG: String = "VeyraAdMob"

    /**
     * Resolves the Native Ad Unit ID safely.
     *
     * Always returns [TEST_NATIVE_AD_UNIT_ID] while [TEST_MODE] is `true`.
     * Fails closed (`null`) if ads are disabled or production mode lacks a real unit ID.
     */
    fun resolveNativeAdUnitId(): String? {
        if (!NATIVE_FEED_ADS_ENABLED) return null
        return if (TEST_MODE) {
            TEST_NATIVE_AD_UNIT_ID
        } else {
            PRODUCTION_NATIVE_AD_UNIT_ID
                .trim()
                .takeIf { it.isNotEmpty() && it != TEST_NATIVE_AD_UNIT_ID }
        }
    }
}

/**
 * Interleaved Discover feed entries combining regular editorial articles with
 * clearly labeled native ad slots.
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
 * Builds the Discover feed sequence by inserting one native ad slot after every
 * [itemsPerAd] regular news items.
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
