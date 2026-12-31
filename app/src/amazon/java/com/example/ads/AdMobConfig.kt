package com.example.ads

/**
 * Zero-ad configuration for Amazon Appstore build variants.
 * Contains no advertising SDK identifiers or unit IDs.
 */
object AdMobConfig {

    const val TEST_MODE: Boolean = false

    const val NATIVE_FEED_ADS_ENABLED: Boolean = false

    const val NEWS_ITEMS_PER_NATIVE_AD: Int = 4

    const val MAX_CACHED_NATIVE_ADS: Int = 0

    const val LOG_TAG: String = "VeyraFeed"

    fun resolveNativeAdUnitId(): String? = null
}
