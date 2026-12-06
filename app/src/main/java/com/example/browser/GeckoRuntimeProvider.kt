package com.example.browser

import android.content.Context
import android.util.Log
import com.example.permissions.OriginNormalizer
import com.example.privacy.ClearDataOptions
import com.example.settings.BrowserPreferences
import com.example.settings.ThemeMode
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.StorageController

data class GeckoEngineInfo(
    val engineName: String = "Mozilla GeckoView",
    val version: String = "135.0.20250216192613",
    val runtimeInitialized: Boolean = false,
    val trackingProtectionActive: Boolean = true,
    val httpsOnlyActive: Boolean = true,
    val cookiePolicyLabel: String = "Block Cross-Site Trackers",
    val pageZoomPercent: Int = 100
)

/**
 * Process-wide singleton provider for Mozilla [GeckoRuntime].
 *
 * GeckoView strictly permits only one [GeckoRuntime] instance per Android process.
 * This provider initializes it lazily on first use with VEYRA Browser's security,
 * privacy, tracking protection, zoom, cookie, and theme defaults, and keeps runtime
 * settings in sync with [BrowserPreferences].
 */
object GeckoRuntimeProvider {

    private const val TAG = "GeckoRuntimeProvider"
    const val GECKOVIEW_VERSION = "135.0.20250216192613"

    @Volatile
    private var runtime: GeckoRuntime? = null

    fun getRuntime(
        context: Context,
        initialPreferences: BrowserPreferences = BrowserPreferences()
    ): GeckoRuntime {
        runtime?.let { return it }
        return synchronized(this) {
            runtime ?: createRuntime(context.applicationContext, initialPreferences).also {
                runtime = it
            }
        }
    }

    fun getRuntimeOrNull(): GeckoRuntime? = runtime

    fun getEngineInfo(preferences: BrowserPreferences): GeckoEngineInfo {
        val cookieLabel = when {
            !preferences.acceptCookies -> "All Cookies Blocked"
            preferences.blockThirdPartyCookies -> "Block Third-Party Trackers"
            else -> "Accept Standard Cookies"
        }
        return GeckoEngineInfo(
            engineName = "Mozilla GeckoView",
            version = GECKOVIEW_VERSION,
            runtimeInitialized = runtime != null,
            trackingProtectionActive = preferences.trackingProtectionEnabled,
            httpsOnlyActive = preferences.httpsOnly,
            cookiePolicyLabel = cookieLabel,
            pageZoomPercent = preferences.pageZoomPercent
        )
    }

    private fun createRuntime(
        appContext: Context,
        preferences: BrowserPreferences
    ): GeckoRuntime {
        val contentBlockingSettings = ContentBlocking.Settings.Builder()
            .antiTracking(resolveAntiTracking(preferences))
            .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
            .cookieBehavior(resolveCookieBehavior(preferences))
            .build()

        val useAutoFont = preferences.pageZoomPercent == 100
        val fontFactor = (preferences.pageZoomPercent / 100f).coerceIn(0.75f, 1.5f)

        val settings = GeckoRuntimeSettings.Builder()
            .javaScriptEnabled(true)
            .consoleOutput(false) // Prevent site JS logs from leaking sensitive tokens/passwords to logcat
            .doubleTapZoomingEnabled(true)
            .automaticFontSizeAdjustment(useAutoFont)
            .fontSizeFactor(fontFactor)
            .preferredColorScheme(resolveColorScheme(preferences.themeMode))
            .allowInsecureConnections(
                if (preferences.httpsOnly) {
                    GeckoRuntimeSettings.HTTPS_ONLY
                } else {
                    GeckoRuntimeSettings.ALLOW_ALL
                }
            )
            .contentBlocking(contentBlockingSettings)
            .build()

        return GeckoRuntime.create(appContext, settings)
    }

    fun applyPreferences(preferences: BrowserPreferences) {
        val rt = runtime ?: return
        try {
            rt.settings.javaScriptEnabled = true
            rt.settings.preferredColorScheme = resolveColorScheme(preferences.themeMode)
            rt.settings.allowInsecureConnections = if (preferences.httpsOnly) {
                GeckoRuntimeSettings.HTTPS_ONLY
            } else {
                GeckoRuntimeSettings.ALLOW_ALL
            }
            rt.settings.automaticFontSizeAdjustment = preferences.pageZoomPercent == 100
            rt.settings.fontSizeFactor = (preferences.pageZoomPercent / 100f).coerceIn(0.75f, 1.5f)
            rt.settings.contentBlocking.setAntiTracking(resolveAntiTracking(preferences))
            rt.settings.contentBlocking.setCookieBehavior(resolveCookieBehavior(preferences))
        } catch (e: Exception) {
            Log.w(TAG, "Unable to apply GeckoRuntime preferences: ${e.message}")
        }
    }

    fun clearSiteCookiesForOrigin(origin: String) {
        val rt = runtime ?: return
        val host = OriginNormalizer.extractDisplayHost(origin).takeIf { it.isNotBlank() } ?: return
        try {
            rt.storageController.clearDataFromHost(host, StorageController.ClearFlags.COOKIES)
        } catch (e: Exception) {
            Log.w(TAG, "Failed clearing Gecko cookies for host: ${e.message}")
        }
    }

    fun clearSiteDataForOrigin(origin: String) {
        val rt = runtime ?: return
        val host = OriginNormalizer.extractDisplayHost(origin).takeIf { it.isNotBlank() } ?: return
        try {
            val flags = StorageController.ClearFlags.COOKIES or
                StorageController.ClearFlags.SITE_DATA or
                StorageController.ClearFlags.SITE_SETTINGS or
                StorageController.ClearFlags.DOM_STORAGES
            rt.storageController.clearDataFromHost(host, flags)
        } catch (e: Exception) {
            Log.w(TAG, "Failed clearing Gecko site data for host: ${e.message}")
        }
    }

    fun clearBrowsingData(options: ClearDataOptions) {
        val rt = runtime ?: return
        var flags = 0L
        if (options.clearCookies) {
            flags = flags or StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.AUTH_SESSIONS
        }
        if (options.clearCache) {
            flags = flags or StorageController.ClearFlags.ALL_CACHES
        }
        if (options.clearSiteStorage) {
            flags = flags or StorageController.ClearFlags.SITE_DATA or StorageController.ClearFlags.DOM_STORAGES
        }
        if (flags != 0L) {
            try {
                rt.storageController.clearData(flags)
            } catch (e: Exception) {
                Log.w(TAG, "Failed clearing Gecko browsing data: ${e.message}")
            }
        }
    }

    fun clearCacheOnly() {
        clearBrowsingData(
            ClearDataOptions(
                clearHistory = false,
                clearCookies = false,
                clearCache = true,
                clearSiteStorage = false,
                clearClosedTabs = false
            )
        )
    }

    internal fun resolveAntiTracking(preferences: BrowserPreferences): Int {
        return if (preferences.trackingProtectionEnabled) {
            ContentBlocking.AntiTracking.DEFAULT
        } else {
            ContentBlocking.AntiTracking.NONE
        }
    }

    internal fun resolveCookieBehavior(preferences: BrowserPreferences): Int {
        return when {
            !preferences.acceptCookies -> ContentBlocking.CookieBehavior.ACCEPT_NONE
            preferences.blockThirdPartyCookies -> ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS
            else -> ContentBlocking.CookieBehavior.ACCEPT_ALL
        }
    }

    internal fun resolveColorScheme(themeMode: ThemeMode): Int {
        return when (themeMode) {
            ThemeMode.DARK -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
            ThemeMode.LIGHT -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
            ThemeMode.SYSTEM -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
        }
    }
}
