package com.example.ads

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AdSdkInitState {
    IDLE,
    INITIALIZING,
    READY,
    FAILED
}

/**
 * Zero-ad no-op implementation for Amazon Appstore build variants.
 * Contains no advertising SDK imports, initialization, or network calls.
 */
object VeyraAdMobManager {

    private val _initState = MutableStateFlow(AdSdkInitState.IDLE)
    val initState: StateFlow<AdSdkInitState> = _initState.asStateFlow()

    @Suppress("UNUSED_PARAMETER")
    fun initializeAsync(context: Context) {
        // Advertising SDKs are completely excluded from Amazon builds.
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun awaitInitialized(context: Context): Boolean = false
}
