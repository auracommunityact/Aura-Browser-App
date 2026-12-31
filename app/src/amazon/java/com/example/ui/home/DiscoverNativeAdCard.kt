package com.example.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.ads.NativeAdPayload

/**
 * Zero-ad no-op composable for Amazon Appstore build variants.
 * Renders nothing because advertising SDKs are excluded from Amazon builds.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DiscoverNativeAdLoadingCard(
    slotKey: String,
    modifier: Modifier = Modifier
) {
    // Intentionally empty in Amazon builds.
}

/**
 * Zero-ad no-op composable for Amazon Appstore build variants.
 * Renders nothing because advertising SDKs are excluded from Amazon builds.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DiscoverNativeAdCard(
    slotKey: String,
    nativeAd: NativeAdPayload,
    modifier: Modifier = Modifier
) {
    // Intentionally empty in Amazon builds.
}
