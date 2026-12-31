package com.example.ads

import com.example.BuildConfig

/**
 * Centralized Google AdMob configuration for VEYRA Browser (Google Play variants only).
 *
 * TEST_MODE MUST remain `true` during development and testing so only Google's
 * official Android test IDs are ever requested. Never request or click live ads
 * during testing.
 */
object AdMobConfig {

    /** Active testing guard. Keep `true` until production release approval. */
    const val TEST_MODE: Boolean = true

    /** Master toggle for Discover feed native ads (controlled by BuildConfig.ADS_ENABLED). */
    val NATIVE_FEED_ADS_ENABLED: Boolean = BuildConfig.ADS_ENABLED

    /** Official Google Mobile Ads Android TEST Application ID (matches src/playAds/AndroidManifest.xml). */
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
