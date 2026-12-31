package com.example.ads

import android.content.Context

/** Placeholder type for Amazon build variants where no advertising SDK exists. */
class NativeAdPayload private constructor()

/**
 * Render state for a single Discover feed native ad slot.
 */
sealed interface NativeAdSlotState {
    data object Loading : NativeAdSlotState
    data class Loaded(val nativeAd: NativeAdPayload) : NativeAdSlotState
    data class Failed(val errorCode: Int, val message: String) : NativeAdSlotState
}

/**
 * Zero-ad no-op controller for Amazon Appstore build variants.
 * Contains no advertising SDK imports, requests, or caching.
 */
@Suppress("UNUSED_PARAMETER")
class DiscoverNativeAdController(context: Context) {

    fun stateFor(slotKey: String): NativeAdSlotState? = null

    fun requestAdIfNeeded(slotKey: String) {
        // No-op: advertising is excluded from Amazon builds.
    }

    fun pruneUnusedSlots(activeSlotKeys: Set<String>) {
        // No-op.
    }

    fun releaseAll() {
        // No-op.
    }
}
