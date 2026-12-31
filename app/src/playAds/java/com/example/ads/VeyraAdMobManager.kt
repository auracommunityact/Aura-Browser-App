package com.example.ads

import android.content.Context
import android.util.Log
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

enum class AdSdkInitState {
    IDLE,
    INITIALIZING,
    READY,
    FAILED
}

/**
 * Process-wide safe initializer for the Google Mobile Ads SDK (Google Play variants only).
 *
 * Runs initialization off the main thread so app cold start and the Home screen
 * are never blocked. Ensures `MobileAds.initialize` is invoked at most once.
 */
object VeyraAdMobManager {

    private const val INIT_TIMEOUT_MS = 12_000L

    private val initStarted = AtomicBoolean(false)
    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _initState = MutableStateFlow(AdSdkInitState.IDLE)
    val initState: StateFlow<AdSdkInitState> = _initState.asStateFlow()

    /**
     * Triggers one-time asynchronous initialization of the Google Mobile Ads SDK.
     * Safe to invoke from [android.app.Application.onCreate].
     */
    fun initializeAsync(context: Context) {
        if (!AdMobConfig.NATIVE_FEED_ADS_ENABLED) {
            Log.i(AdMobConfig.LOG_TAG, "Native feed ads disabled via AdMobConfig.")
            return
        }
        if (!initStarted.compareAndSet(false, true)) {
            return
        }

        val appContext = context.applicationContext
        _initState.value = AdSdkInitState.INITIALIZING

        if (AdMobConfig.TEST_MODE) {
            Log.i(
                AdMobConfig.LOG_TAG,
                "Initializing Google Mobile Ads SDK in TEST_MODE (test app ID active)."
            )
        }

        initScope.launch {
            try {
                MobileAds.initialize(appContext) { status ->
                    _initState.value = AdSdkInitState.READY
                    val adapterSummary = status.adapterStatusMap.entries.joinToString { (name, st) ->
                        "${name.substringAfterLast('.')}=${st.initializationState}"
                    }
                    Log.i(
                        AdMobConfig.LOG_TAG,
                        "MobileAds initialized (TEST_MODE=${AdMobConfig.TEST_MODE}): $adapterSummary"
                    )
                }
            } catch (t: Throwable) {
                _initState.value = AdSdkInitState.FAILED
                Log.e(
                    AdMobConfig.LOG_TAG,
                    "MobileAds initialization failed: ${t.javaClass.simpleName}: ${t.message}",
                    t
                )
            }
        }
    }

    /**
     * Suspends until MobileAds finishes initializing or returns `false` on failure/timeout.
     */
    suspend fun awaitInitialized(context: Context): Boolean {
        if (_initState.value == AdSdkInitState.READY) return true
        if (_initState.value == AdSdkInitState.IDLE) {
            initializeAsync(context)
        }
        val finalState = withTimeoutOrNull(INIT_TIMEOUT_MS) {
            _initState.first { it == AdSdkInitState.READY || it == AdSdkInitState.FAILED }
        }
        if (finalState == null) {
            Log.w(
                AdMobConfig.LOG_TAG,
                "Timed out waiting for MobileAds initialization after ${INIT_TIMEOUT_MS}ms."
            )
            return false
        }
        return finalState == AdSdkInitState.READY
    }

    fun logLoadFailure(slotKey: String, adUnitId: String, error: LoadAdError) {
        Log.w(
            AdMobConfig.LOG_TAG,
            "Native ad failed to load " +
                "[slot=$slotKey, unitId=$adUnitId, testMode=${AdMobConfig.TEST_MODE}, " +
                "code=${error.code}, domain=${error.domain}, message=${error.message}, " +
                "responseId=${error.responseInfo?.responseId}]"
        )
    }
}
