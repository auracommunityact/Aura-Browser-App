package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MediaAspectRatio
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/** Play build alias binding Discover native ad slots to AdMob's [NativeAd]. */
typealias NativeAdPayload = NativeAd

/**
 * Render state for a single Discover feed native ad slot.
 */
sealed interface NativeAdSlotState {
    data object Loading : NativeAdSlotState
    data class Loaded(val nativeAd: NativeAdPayload) : NativeAdSlotState
    data class Failed(val errorCode: Int, val message: String) : NativeAdSlotState
}

/**
 * Lifecycle-aware controller that loads, caches, deduplicates, and destroys
 * Google AdMob [NativeAd] instances for the Home Discover news feed.
 *
 * Guarantees:
 * - Zero duplicate ad requests across Compose recompositions and scrolling.
 * - Asynchronous non-blocking loading after [VeyraAdMobManager] initializes.
 * - Proper main-thread [NativeAd.destroy] on slot pruning, replacement, eviction, and disposal.
 * - Safe handling of late callbacks arriving after [releaseAll].
 */
class DiscoverNativeAdController(context: Context) {

    private val appContext: Context = context.applicationContext
    private val contextRef: WeakReference<Context> = WeakReference(context.findActivity() ?: appContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _slotStates = mutableStateMapOf<String, NativeAdSlotState>()
    private val requestedSlotKeys = HashSet<String>()
    private val loadedSlotOrder = ArrayDeque<String>()

    @Volatile
    private var isReleased = false

    fun stateFor(slotKey: String): NativeAdSlotState? = _slotStates[slotKey]

    /**
     * Requests a native ad for [slotKey] at most once per active feed lifecycle.
     */
    fun requestAdIfNeeded(slotKey: String) {
        if (isReleased) return
        if (slotKey in requestedSlotKeys) return

        val adUnitId = AdMobConfig.resolveNativeAdUnitId()
        if (adUnitId == null) {
            Log.i(AdMobConfig.LOG_TAG, "Skipping ad slot=$slotKey: no active native ad unit ID.")
            requestedSlotKeys.add(slotKey)
            _slotStates[slotKey] = NativeAdSlotState.Failed(
                errorCode = -1,
                message = "Native ads disabled or missing ad unit ID"
            )
            return
        }

        requestedSlotKeys.add(slotKey)
        _slotStates[slotKey] = NativeAdSlotState.Loading

        scope.launch {
            val ready = VeyraAdMobManager.awaitInitialized(appContext)
            if (isReleased || slotKey !in requestedSlotKeys) return@launch

            if (!ready) {
                Log.w(
                    AdMobConfig.LOG_TAG,
                    "MobileAds SDK not ready; hiding slot=$slotKey."
                )
                _slotStates[slotKey] = NativeAdSlotState.Failed(
                    errorCode = -2,
                    message = "MobileAds initialization unavailable"
                )
                return@launch
            }

            startAdLoad(slotKey = slotKey, adUnitId = adUnitId)
        }
    }

    private fun startAdLoad(slotKey: String, adUnitId: String) {
        if (isReleased || slotKey !in requestedSlotKeys) return

        val loaderContext = contextRef.get()?.takeUnless {
            it is Activity && (it.isFinishing || it.isDestroyed)
        } ?: appContext

        try {
            val nativeAdOptions = NativeAdOptions.Builder()
                .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
                .setReturnUrlsForImageAssets(false)
                .setMediaAspectRatio(MediaAspectRatio.LANDSCAPE)
                .build()

            val adLoader = AdLoader.Builder(loaderContext, adUnitId)
                .withNativeAdOptions(nativeAdOptions)
                .forNativeAd { nativeAd ->
                    runOnMain {
                        if (isReleased || slotKey !in requestedSlotKeys) {
                            safeDestroy(nativeAd)
                            return@runOnMain
                        }

                        // Replace any previous ad safely to avoid leaking instances
                        (_slotStates[slotKey] as? NativeAdSlotState.Loaded)?.let { previous ->
                            safeDestroy(previous.nativeAd)
                        }
                        loadedSlotOrder.remove(slotKey)
                        loadedSlotOrder.addLast(slotKey)
                        _slotStates[slotKey] = NativeAdSlotState.Loaded(nativeAd)
                        enforceCacheLimit(protectedKey = slotKey)
                    }
                }
                .withAdListener(object : AdListener() {
                    override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                        VeyraAdMobManager.logLoadFailure(slotKey, adUnitId, loadAdError)
                        runOnMain {
                            if (isReleased || slotKey !in requestedSlotKeys) return@runOnMain
                            _slotStates[slotKey] = NativeAdSlotState.Failed(
                                errorCode = loadAdError.code,
                                message = loadAdError.message
                            )
                        }
                    }

                    override fun onAdImpression() {
                        Log.d(AdMobConfig.LOG_TAG, "Native ad impression recorded [slot=$slotKey].")
                    }

                    override fun onAdClicked() {
                        Log.d(AdMobConfig.LOG_TAG, "Native ad clicked [slot=$slotKey].")
                    }
                })
                .build()

            Log.d(
                AdMobConfig.LOG_TAG,
                "Requesting native test ad [slot=$slotKey, testMode=${AdMobConfig.TEST_MODE}]."
            )
            adLoader.loadAd(AdRequest.Builder().build())
        } catch (t: Throwable) {
            Log.e(
                AdMobConfig.LOG_TAG,
                "Unexpected error building/loading native ad [slot=$slotKey]: ${t.javaClass.simpleName}: ${t.message}",
                t
            )
            _slotStates[slotKey] = NativeAdSlotState.Failed(
                errorCode = -3,
                message = t.message ?: "Unexpected ad load failure"
            )
        }
    }

    /**
     * Releases any loaded [NativeAd] whose slot key is no longer present in the current feed.
     */
    fun pruneUnusedSlots(activeSlotKeys: Set<String>) {
        if (isReleased) return
        val staleKeys = requestedSlotKeys.filterNot { it in activeSlotKeys }
        if (staleKeys.isEmpty()) return

        staleKeys.forEach { key ->
            requestedSlotKeys.remove(key)
            loadedSlotOrder.remove(key)
            val removed = _slotStates.remove(key)
            if (removed is NativeAdSlotState.Loaded) {
                safeDestroy(removed.nativeAd)
            }
        }
    }

    /**
     * Destroys all retained [NativeAd] objects and cancels pending work.
     */
    fun releaseAll() {
        if (isReleased) return
        isReleased = true
        scope.cancel()
        runOnMain {
            _slotStates.values.forEach { state ->
                if (state is NativeAdSlotState.Loaded) {
                    safeDestroy(state.nativeAd)
                }
            }
            _slotStates.clear()
            requestedSlotKeys.clear()
            loadedSlotOrder.clear()
        }
    }

    private fun enforceCacheLimit(protectedKey: String) {
        while (loadedSlotOrder.size > AdMobConfig.MAX_CACHED_NATIVE_ADS) {
            val candidateKey = loadedSlotOrder.firstOrNull() ?: break
            if (candidateKey == protectedKey) break
            loadedSlotOrder.removeFirst()
            val evicted = _slotStates[candidateKey]
            if (evicted is NativeAdSlotState.Loaded) {
                safeDestroy(evicted.nativeAd)
                // Mark as Failed so scrolling back does not trigger duplicate requests for evicted slots
                _slotStates[candidateKey] = NativeAdSlotState.Failed(
                    errorCode = -4,
                    message = "Evicted to preserve memory"
                )
            }
        }
    }

    private fun safeDestroy(nativeAd: NativeAd) {
        runCatching { nativeAd.destroy() }.onFailure { error ->
            Log.w(
                AdMobConfig.LOG_TAG,
                "Failed to destroy NativeAd cleanly: ${error.javaClass.simpleName}: ${error.message}"
            )
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findActivity()
    else -> null
}
