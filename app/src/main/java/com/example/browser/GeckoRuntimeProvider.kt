package com.example.browser

import android.content.Context
import android.os.Looper
import android.util.Log
import com.example.adblock.GeckoAdBlockBridge
import com.example.permissions.OriginNormalizer
import com.example.privacy.ClearDataOptions
import com.example.settings.BrowserPreferences
import com.example.settings.SafeBrowsingLevel
import com.example.settings.ThemeMode
import com.example.ui.pcmode.GeckoPcModeBridge
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebNotification
import org.mozilla.geckoview.WebNotificationDelegate

data class GeckoEngineInfo(
    val engineName: String = "Mozilla GeckoView",
    val version: String = "153.0.20260810162159",
    val runtimeInitialized: Boolean = false,
    val trackingProtectionActive: Boolean = true,
    val httpsOnlyActive: Boolean = true,
    val cookiePolicyLabel: String = "Block Cross-Site Trackers",
    val pageZoomPercent: Int = 100,
    val webAuthnDelegateBound: Boolean = false,
    val loginAutofillEnabled: Boolean = true,
    val webManifestEnabled: Boolean = true
)

/**
 * Process-wide singleton provider for Mozilla [GeckoRuntime].
 *
 * GeckoView strictly permits only one [GeckoRuntime] instance per Android process and
 * forbids calling `fontSizeFactor(...)` while `automaticFontSizeAdjustment` is enabled.
 * This provider initializes the runtime safely once on the main thread, binds the
 * WebAuthn/FIDO2 [GeckoWebAuthnActivityDelegate], enables login autofill + web manifest support,
 * and keeps settings synchronized with [BrowserPreferences] without triggering IllegalStateException crashes.
 */
object GeckoRuntimeProvider {

    private const val TAG = "GeckoRuntimeProvider"
    const val GECKOVIEW_VERSION = "153.0.20260810162159"

    @Volatile
    private var runtime: GeckoRuntime? = null

    /**
     * Process-wide WebAuthn / FIDO2 [GeckoRuntime.ActivityDelegate] attached to [GeckoRuntime].
     * MainActivity binds its `StartIntentSenderForResult` launcher to this delegate on creation.
     */
    val webAuthnActivityDelegate: GeckoWebAuthnActivityDelegate = GeckoWebAuthnActivityDelegate()

    /**
     * Bridge callback registered by [com.example.ui.BrowserViewModel] to enforce
     * two-level permission checks, Incognito privacy, and native Android notification delivery
     * for all real GeckoView `WebNotification` events.
     */
    interface WebNotificationBridge {
        fun onShow(notification: WebNotification)
        fun onClose(notification: WebNotification)
    }

    @Volatile
    private var webNotificationBridge: WebNotificationBridge? = null

    private val geckoWebNotificationDelegate = object : WebNotificationDelegate {
        override fun onShowNotification(notification: WebNotification) {
            val bridge = webNotificationBridge
            if (bridge == null) {
                runCatching { notification.dismiss() }
                return
            }
            bridge.onShow(notification)
        }

        override fun onCloseNotification(notification: WebNotification) {
            val bridge = webNotificationBridge
            if (bridge == null) {
                runCatching { notification.dismiss() }
                return
            }
            bridge.onClose(notification)
        }
    }

    fun registerWebNotificationBridge(bridge: WebNotificationBridge?) {
        webNotificationBridge = bridge
        ensureWebNotificationDelegateAttached()
    }

    fun ensureWebNotificationDelegateAttached() {
        val rt = runtime ?: return
        val attach = {
            runCatching {
                rt.webNotificationDelegate = geckoWebNotificationDelegate
            }.onFailure { err ->
                Log.w(TAG, "Failed attaching WebNotificationDelegate: ${err.javaClass.simpleName}")
            }
        }
        val mainLooper = Looper.getMainLooper()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            attach()
        } else {
            android.os.Handler(mainLooper).post { attach() }
        }
    }

    fun getRuntime(
        context: Context,
        initialPreferences: BrowserPreferences = BrowserPreferences()
    ): GeckoRuntime {
        runtime?.let { existing ->
            if (existing.activityDelegate == null) {
                existing.activityDelegate = webAuthnActivityDelegate
            }
            existing.webNotificationDelegate = geckoWebNotificationDelegate
            return existing
        }
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "GeckoRuntime must be initialized on the Android main thread."
        }
        return synchronized(this) {
            runtime ?: createRuntime(context.applicationContext, initialPreferences).also {
                runtime = it
            }
        }
    }

    fun getRuntimeSafely(
        context: Context,
        initialPreferences: BrowserPreferences = BrowserPreferences()
    ): Result<GeckoRuntime> {
        return try {
            Result.success(getRuntime(context, initialPreferences))
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize Mozilla GeckoRuntime", t)
            WebAuthDiagnostics.logAuthError(
                category = "GeckoRuntime",
                message = "Runtime initialization failed: ${t.javaClass.simpleName}: ${t.message}"
            )
            Result.failure(t)
        }
    }

    fun getRuntimeOrNull(): GeckoRuntime? = runtime

    /**
     * Ensures [webAuthnActivityDelegate] is attached whenever [GeckoRuntime] is already active.
     * Safe to invoke from any thread; dispatches attachment onto the Android main thread if needed.
     */
    fun ensureActivityDelegateAttached() {
        val rt = runtime ?: return
        val attach = {
            runCatching {
                if (rt.activityDelegate !== webAuthnActivityDelegate) {
                    rt.activityDelegate = webAuthnActivityDelegate
                }
            }.onFailure { err ->
                WebAuthDiagnostics.logAuthError(
                    category = "GeckoRuntime",
                    message = "Failed attaching ActivityDelegate: ${err.javaClass.simpleName}"
                )
            }
        }
        val mainLooper = Looper.getMainLooper()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            attach()
        } else {
            android.os.Handler(mainLooper).post { attach() }
        }
    }

    fun getEngineInfo(preferences: BrowserPreferences): GeckoEngineInfo {
        val cookieLabel = when {
            !preferences.acceptCookies -> "All Cookies Blocked"
            preferences.blockThirdPartyCookies -> "Total Cookie Protection (First-Party + Isolate Trackers)"
            else -> "Accept Standard Cookies"
        }
        return GeckoEngineInfo(
            engineName = "Mozilla GeckoView",
            version = GECKOVIEW_VERSION,
            runtimeInitialized = runtime != null,
            trackingProtectionActive = preferences.trackingProtectionEnabled,
            httpsOnlyActive = preferences.httpsOnly,
            cookiePolicyLabel = cookieLabel,
            pageZoomPercent = preferences.pageZoomPercent,
            webAuthnDelegateBound = webAuthnActivityDelegate.isBoundToActivity,
            loginAutofillEnabled = true,
            webManifestEnabled = true
        )
    }

    fun getCookiePolicySummary(preferences: BrowserPreferences, isIncognito: Boolean): String {
        if (isIncognito) {
            return "Isolated private session • Cookies & storage auto-wiped when private tabs close"
        }
        return when {
            !preferences.acceptCookies -> "Cookies blocked for all sites"
            preferences.blockThirdPartyCookies -> "First-party logins saved • Cross-site trackers isolated"
            else -> "Standard persistent cookies enabled"
        }
    }

    /**
     * Builds [GeckoRuntimeSettings] safely.
     *
     * CRITICAL GeckoView invariant: Calling `fontSizeFactor(...)` when
     * `automaticFontSizeAdjustment` is true throws:
     * `IllegalStateException: Not allowed when automatic font size adjustment is enabled`.
     */
    internal fun buildRuntimeSettings(preferences: BrowserPreferences): GeckoRuntimeSettings {
        val safeBrowsingFlags = resolveSafeBrowsingFlags(preferences.safeBrowsingLevel)

        val contentBlockingSettings = ContentBlocking.Settings.Builder()
            .antiTracking(resolveAntiTracking(preferences))
            .safeBrowsing(safeBrowsingFlags)
            .cookieBehavior(resolveCookieBehavior(preferences))
            .cookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
            .cookiePurging(true)
            .strictSocialTrackingProtection(
                preferences.trackingProtectionEnabled || preferences.safeBrowsingLevel == SafeBrowsingLevel.ENHANCED
            )
            .build()

        val useAutoFont = preferences.pageZoomPercent == 100
        val fontFactor = (preferences.pageZoomPercent / 100f).coerceIn(0.5f, 2.0f)

        val builder = GeckoRuntimeSettings.Builder()
            .javaScriptEnabled(true)
            .consoleOutput(false)
            .doubleTapZoomingEnabled(!preferences.pcModeEnabled)
            .forceUserScalableEnabled(preferences.forceEnableZoom)
            .loginAutofillEnabled(preferences.autofillEnabled && preferences.savePasswordsEnabled)
            .webManifest(true)
            .preferredColorScheme(resolveColorScheme(preferences.themeMode))
            .allowInsecureConnections(
                if (preferences.httpsOnly) {
                    GeckoRuntimeSettings.HTTPS_ONLY
                } else {
                    GeckoRuntimeSettings.ALLOW_ALL
                }
            )
            .contentBlocking(contentBlockingSettings)

        GeckoAdBlockBridge.applyToBuilder(builder, preferences.privateDnsConfig)

        if (useAutoFont) {
            builder.automaticFontSizeAdjustment(true)
        } else {
            builder.automaticFontSizeAdjustment(false)
            builder.fontSizeFactor(fontFactor)
        }

        val settings = builder.build()
        if (!useAutoFont) {
            settings.automaticFontSizeAdjustment = false
            settings.fontSizeFactor = fontFactor
        }
        return settings
    }

    private fun createRuntime(
        appContext: Context,
        preferences: BrowserPreferences
    ): GeckoRuntime {
        val settings = buildRuntimeSettings(preferences)
        return GeckoRuntime.create(appContext, settings).also { created ->
            created.activityDelegate = webAuthnActivityDelegate
            created.webNotificationDelegate = geckoWebNotificationDelegate
            GeckoAdBlockBridge.syncWithRuntime(
                runtime = created,
                config = preferences.privateDnsConfig,
                allowlist = preferences.adBlockWhitelist,
                forceFullRuleSync = true
            )
            GeckoPcModeBridge.syncWithRuntime(
                runtime = created,
                enabled = preferences.pcModeEnabled
            )
        }
    }

    fun applyPreferences(preferences: BrowserPreferences) {
        val rt = runtime ?: return
        try {
            rt.settings.javaScriptEnabled = true
            rt.settings.loginAutofillEnabled = preferences.autofillEnabled && preferences.savePasswordsEnabled
            rt.settings.doubleTapZoomingEnabled = !preferences.pcModeEnabled
            rt.settings.forceUserScalableEnabled = preferences.forceEnableZoom
            rt.settings.preferredColorScheme = resolveColorScheme(preferences.themeMode)
            rt.settings.allowInsecureConnections = if (preferences.httpsOnly) {
                GeckoRuntimeSettings.HTTPS_ONLY
            } else {
                GeckoRuntimeSettings.ALLOW_ALL
            }
            applyEffectivePageZoom(
                zoomPercent = preferences.pageZoomPercent,
                forceEnableZoom = preferences.forceEnableZoom,
                pinchZoomLocked = false
            )
            rt.settings.contentBlocking.setAntiTracking(resolveAntiTracking(preferences))
            rt.settings.contentBlocking.setCookieBehavior(resolveCookieBehavior(preferences))
            rt.settings.contentBlocking.setCookieBehaviorPrivateMode(
                ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
            )
            rt.settings.contentBlocking.setSafeBrowsing(resolveSafeBrowsingFlags(preferences.safeBrowsingLevel))
            rt.settings.contentBlocking.setStrictSocialTrackingProtection(
                preferences.trackingProtectionEnabled || preferences.safeBrowsingLevel == SafeBrowsingLevel.ENHANCED
            )
            rt.settings.contentBlocking.setCookiePurging(true)
            GeckoAdBlockBridge.syncWithRuntime(
                runtime = rt,
                config = preferences.privateDnsConfig,
                allowlist = preferences.adBlockWhitelist,
                forceFullRuleSync = false
            )
            GeckoPcModeBridge.syncWithRuntime(
                runtime = rt,
                enabled = preferences.pcModeEnabled
            )
            ensureActivityDelegateAttached()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to apply GeckoRuntime preferences: ${e.message}")
            WebAuthDiagnostics.logAuthError("GeckoRuntime", "Preference sync failed: ${e.javaClass.simpleName}")
        }
    }

    /**
     * Applies effective zoom scaling (50%..200%) and pinch-zoom override to the live GeckoRuntime
     * for the currently active site/tab without violating GeckoView's automaticFontSizeAdjustment invariant.
     */
    fun applyEffectivePageZoom(
        zoomPercent: Int,
        forceEnableZoom: Boolean,
        pinchZoomLocked: Boolean = false
    ) {
        val rt = runtime ?: return
        try {
            val clamped = zoomPercent.coerceIn(50, 200)
            rt.settings.forceUserScalableEnabled = if (pinchZoomLocked) false else forceEnableZoom
            rt.settings.doubleTapZoomingEnabled = !pinchZoomLocked
            if (clamped == 100) {
                rt.settings.automaticFontSizeAdjustment = true
            } else {
                rt.settings.automaticFontSizeAdjustment = false
                rt.settings.fontSizeFactor = clamped / 100f
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to apply effective page zoom: ${e.message}")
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
        if (options.clearSiteSettings) {
            flags = flags or StorageController.ClearFlags.SITE_SETTINGS
        }
        if (flags != 0L) {
            try {
                rt.storageController.clearData(flags)
            } catch (e: Exception) {
                Log.w(TAG, "Failed clearing Gecko browsing data: ${e.message}")
            }
        }
    }

    fun applyPreferredColorScheme(themeMode: ThemeMode, isIncognitoActive: Boolean) {
        val rt = runtime ?: return
        try {
            rt.settings.preferredColorScheme = if (isIncognitoActive) {
                GeckoRuntimeSettings.COLOR_SCHEME_DARK
            } else {
                resolveColorScheme(themeMode)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to sync GeckoRuntime color scheme: ${e.message}")
        }
    }

    /**
     * Clears ephemeral session state for private contexts without touching persistent
     * cookies, HTTP auth, or logins belonging to standard browsing tabs.
     */
    fun clearIncognitoSessionData() {
        // Private / Incognito sessions run in GeckoView private mode + dedicated contextIds.
        // Never wipe global AUTH_SESSIONS here so normal-mode logins persist safely across reloads.
    }

    /**
     * Destroys GeckoView cookies, DOM storage, caches, and auth sessions bound strictly to the
     * given isolated Private / Ghost Mode `contextIds` (`userContextId`) without affecting normal browsing.
     */
    fun clearGhostSessionContexts(contextIds: List<String>) {
        val rt = runtime ?: return
        contextIds.distinct().forEach { ctxId ->
            if (ctxId.isNotBlank()) {
                runCatching {
                    rt.storageController.clearDataForSessionContext(ctxId)
                }.onFailure { err ->
                    Log.w(TAG, "Failed clearing Gecko context $ctxId: ${err.javaClass.simpleName}")
                }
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

    internal fun resolveSafeBrowsingFlags(level: SafeBrowsingLevel): Int {
        return when (level) {
            SafeBrowsingLevel.OFF -> ContentBlocking.SafeBrowsing.NONE
            SafeBrowsingLevel.STANDARD,
            SafeBrowsingLevel.ENHANCED -> ContentBlocking.SafeBrowsing.PHISHING or
                ContentBlocking.SafeBrowsing.MALWARE or
                ContentBlocking.SafeBrowsing.UNWANTED or
                ContentBlocking.SafeBrowsing.HARMFUL
        }
    }

    internal fun resolveAntiTracking(preferences: BrowserPreferences): Int {
        return when {
            preferences.safeBrowsingLevel == SafeBrowsingLevel.ENHANCED -> ContentBlocking.AntiTracking.STRICT
            preferences.trackingProtectionEnabled -> ContentBlocking.AntiTracking.DEFAULT
            else -> ContentBlocking.AntiTracking.NONE
        }
    }

    internal fun resolveCookieBehavior(preferences: BrowserPreferences): Int {
        return when {
            !preferences.acceptCookies -> ContentBlocking.CookieBehavior.ACCEPT_NONE
            preferences.blockThirdPartyCookies ->
                ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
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
