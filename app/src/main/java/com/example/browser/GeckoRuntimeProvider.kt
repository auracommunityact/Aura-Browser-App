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

/**
 * Process-wide singleton provider for Mozilla [GeckoRuntime].
 *
 * GeckoView strictly permits only one [GeckoRuntime] instance per Android process.
 * This provider initializes it lazily on first use with Aura Browser's security,
 * privacy, cookie, and theme defaults, and keeps runtime settings in sync with
 * [BrowserPreferences].
 */
object GeckoRuntimeProvider {

    private const val TAG = "GeckoRuntimeProvider"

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

    private fun createRuntime(
        appContext: Context,
        preferences: BrowserPreferences
    ): GeckoRuntime {
        val contentBlockingSettings = ContentBlocking.Settings.Builder()
            .antiTracking(ContentBlocking.AntiTracking.DEFAULT)
            .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
            .cookieBehavior(resolveCookieBehavior(preferences))
            .build()

        val settings = GeckoRuntimeSettings.Builder()
            .javaScriptEnabled(true)
            .consoleOutput(false) // Prevent site JS logs from leaking sensitive tokens/passwords to logcat
            .doubleTapZoomingEnabled(true)
            .automaticFontSizeAdjustment(true)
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
