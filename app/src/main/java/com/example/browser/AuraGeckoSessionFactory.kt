package com.example.browser

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import com.example.adblock.BlockDecision
import com.example.downloads.IncomingDownloadRequest
import com.example.favicons.FaviconDomainKey
import com.example.permissions.OriginNormalizer
import com.example.search.SearchUrlResolver
import com.example.security.SafeBrowsingVerdict
import com.example.security.SiteSecurityEvaluator
import com.example.security.SiteSecurityLevel
import com.example.security.SiteSecurityState
import com.example.security.WebErrorCategory
import com.example.settings.BrowserPreferences
import com.example.settings.PcModeStore
import com.example.tabs.ActivePopupWindow
import com.example.tabs.FedCmAccountOption
import com.example.tabs.FedCmProviderOption
import com.example.tabs.GeckoChoiceOption
import com.example.tabs.PendingFileUploadRequest
import com.example.tabs.PendingGeckoPrompt
import com.example.tabs.WebContextMenuRequest
import com.example.tabs.WebErrorState
import com.example.ui.pcmode.DesktopSpoofInjector
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

interface GeckoSessionEventCallbacks {
    fun onLocationChanged(tabId: String, url: String)
    fun onPageStarted(tabId: String, url: String)
    fun onProgressChanged(tabId: String, progress: Int)
    fun onPageStopped(tabId: String, success: Boolean)
    fun onSecurityChanged(tabId: String, isSecure: Boolean)
    fun onSecurityStateChanged(tabId: String, securityState: SiteSecurityState) {
        onSecurityChanged(tabId, securityState.isVerifiedHttps)
    }
    fun onTitleChanged(tabId: String, title: String)
    fun onFaviconDiscovered(tabId: String, pageUrl: String, iconUrl: String) {}
    fun onWebAppManifestDiscovered(tabId: String, pageUrl: String, manifest: JSONObject) {}
    fun onNavigationStateChanged(tabId: String, canGoBack: Boolean?, canGoForward: Boolean?)
    fun onLoadError(tabId: String, error: WebErrorState)
    fun onSessionCrashed(tabId: String)
    fun onCloseTabRequested(tabId: String)
    fun onOAuthCallbackRedirect(tabId: String, callbackUri: Uri)
    fun onPopupWindowOpened(popup: ActivePopupWindow)
    fun onPopupWindowUpdated(
        popupId: String,
        url: String? = null,
        title: String? = null,
        progress: Int? = null,
        isLoading: Boolean? = null,
        isSecure: Boolean? = null,
        canGoBack: Boolean? = null
    )
    fun onPopupWindowClosed(popupId: String)
    fun onOpenChildSessionInNewTab(
        tabId: String,
        session: GeckoSession,
        initialUri: String,
        isIncognito: Boolean,
        isDesktopMode: Boolean,
        ghostContextId: String? = null
    ) {}
    fun onContextMenuRequested(request: WebContextMenuRequest) {}
    fun onPromptRequested(prompt: PendingGeckoPrompt)
    fun onFileUploadRequested(request: PendingFileUploadRequest): Boolean
    fun onDownloadRequested(
        tabId: String,
        request: IncomingDownloadRequest
    )
    fun onAndroidPermissionsRequest(
        permissions: Array<out String>,
        callback: GeckoSession.PermissionDelegate.Callback
    )
    fun onContentPermissionRequest(
        tabId: String,
        perm: GeckoSession.PermissionDelegate.ContentPermission,
        isIncognito: Boolean
    ): GeckoResult<Int>
    fun onMediaPermissionRequest(
        tabId: String,
        uri: String,
        video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
        audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
        callback: GeckoSession.PermissionDelegate.MediaCallback,
        isIncognito: Boolean
    )
    fun onScrollChanged(tabId: String, scrollX: Int, scrollY: Int) {}
    fun onSessionStateChanged(tabId: String, serializedState: String) {}
}

/**
 * Factory configuring Mozilla [GeckoSession] instances for Aura Browser tabs and login popups.
 *
 * Implements:
 * - [GeckoSession.NavigationDelegate] (URL bar updates, back/forward state, safe redirects, login popups via onNewSession)
 * - [GeckoSession.ProgressDelegate] (page start/stop, loading progress bar, HTTPS security indicator)
 * - [GeckoSession.ContentDelegate] (page title, window.close(), file downloads, crash recovery)
 * - [GeckoSession.PromptDelegate] (JS alert/confirm/prompt, HTML <select> choices, file uploads, popups, HTTP auth)
 * - [GeckoSession.PermissionDelegate] (two-level Android OS + per-origin website permissions)
 */
object AuraGeckoSessionFactory {

    fun createTabSession(
        context: Context,
        runtime: GeckoRuntime,
        tabId: String,
        isIncognito: Boolean,
        isDesktopMode: Boolean,
        sessionContextId: String? = null,
        preferencesProvider: () -> BrowserPreferences,
        isPopupsAllowedForOrigin: (String) -> Boolean,
        callbacks: GeckoSessionEventCallbacks,
        evaluateNavigationRequest: ((requestUrl: String, currentPageUrl: String?) -> BlockDecision)? = null,
        evaluateSafeBrowsing: ((requestUrl: String) -> SafeBrowsingVerdict)? = null,
        onContentBlocked: ((uri: String, isAntiTrackingAdOrTracker: Boolean, isSafeBrowsingThreat: Boolean) -> Unit)? = null
    ): GeckoSession {
        val effectiveDesktop = isDesktopMode ||
            preferencesProvider().pcModeEnabled ||
            PcModeStore.isPcModeEnabled(context)
        val settings = buildSessionSettings(
            isIncognito = isIncognito,
            isDesktopMode = effectiveDesktop,
            trackingProtection = isIncognito || preferencesProvider().trackingProtectionEnabled,
            sessionContextId = sessionContextId
        )
        val session = GeckoSession(settings)
        var currentUrl = ""

        attachDelegates(
            context = context.applicationContext,
            session = session,
            tabId = tabId,
            popupId = null,
            isIncognito = isIncognito,
            initialDesktopMode = effectiveDesktop,
            sessionContextId = sessionContextId,
            currentUrlProvider = { currentUrl },
            onCurrentUrlUpdated = { currentUrl = it },
            preferencesProvider = preferencesProvider,
            isPopupsAllowedForOrigin = isPopupsAllowedForOrigin,
            callbacks = callbacks,
            evaluateNavigationRequest = evaluateNavigationRequest,
            evaluateSafeBrowsing = evaluateSafeBrowsing,
            onContentBlocked = onContentBlocked
        )

        session.open(runtime)
        return session
    }

    /**
     * Creates a child [GeckoSession] for a newly spawned desktop tab (`target="_blank"` / `window.open()`)
     * to be returned from [GeckoSession.NavigationDelegate.onNewSession].
     *
     * CRITICAL GeckoView rule: Do NOT call `childSession.open(runtime)` here — GeckoView opens
     * the returned session automatically and links `window.opener` / `window.postMessage`.
     */
    private fun createChildTabSession(
        context: Context,
        childTabId: String,
        isIncognito: Boolean,
        isDesktopMode: Boolean,
        sessionContextId: String? = null,
        initialUri: String,
        preferencesProvider: () -> BrowserPreferences,
        isPopupsAllowedForOrigin: (String) -> Boolean,
        callbacks: GeckoSessionEventCallbacks,
        evaluateNavigationRequest: ((requestUrl: String, currentPageUrl: String?) -> BlockDecision)? = null,
        evaluateSafeBrowsing: ((requestUrl: String) -> SafeBrowsingVerdict)? = null,
        onContentBlocked: ((uri: String, isAntiTrackingAdOrTracker: Boolean, isSafeBrowsingThreat: Boolean) -> Unit)? = null
    ): GeckoSession {
        val effectiveDesktop = isDesktopMode ||
            preferencesProvider().pcModeEnabled ||
            PcModeStore.isPcModeEnabled(context)
        val settings = buildSessionSettings(
            isIncognito = isIncognito,
            isDesktopMode = effectiveDesktop,
            trackingProtection = isIncognito || preferencesProvider().trackingProtectionEnabled,
            sessionContextId = sessionContextId
        )
        val childSession = GeckoSession(settings)
        var childUrl = initialUri

        attachDelegates(
            context = context.applicationContext,
            session = childSession,
            tabId = childTabId,
            popupId = null,
            isIncognito = isIncognito,
            initialDesktopMode = effectiveDesktop,
            sessionContextId = sessionContextId,
            currentUrlProvider = { childUrl },
            onCurrentUrlUpdated = { childUrl = it },
            preferencesProvider = preferencesProvider,
            isPopupsAllowedForOrigin = isPopupsAllowedForOrigin,
            callbacks = callbacks,
            evaluateNavigationRequest = evaluateNavigationRequest,
            evaluateSafeBrowsing = evaluateSafeBrowsing,
            onContentBlocked = onContentBlocked
        )
        return childSession
    }

    /**
     * Creates a child [GeckoSession] to be returned from [GeckoSession.NavigationDelegate.onNewSession].
     *
     * CRITICAL GeckoView rule: Do NOT call `childSession.open(runtime)` here — GeckoView opens
     * the returned session automatically and links `window.opener` / `window.postMessage`.
     */
    private fun createPopupSession(
        context: Context,
        parentTabId: String,
        isIncognito: Boolean,
        isDesktopMode: Boolean,
        sessionContextId: String? = null,
        initialUri: String,
        preferencesProvider: () -> BrowserPreferences,
        isPopupsAllowedForOrigin: (String) -> Boolean,
        callbacks: GeckoSessionEventCallbacks,
        evaluateNavigationRequest: ((requestUrl: String, currentPageUrl: String?) -> BlockDecision)? = null,
        evaluateSafeBrowsing: ((requestUrl: String) -> SafeBrowsingVerdict)? = null,
        onContentBlocked: ((uri: String, isAntiTrackingAdOrTracker: Boolean, isSafeBrowsingThreat: Boolean) -> Unit)? = null
    ): Pair<String, GeckoSession> {
        val popupId = UUID.randomUUID().toString()
        val effectiveDesktop = isDesktopMode ||
            preferencesProvider().pcModeEnabled ||
            PcModeStore.isPcModeEnabled(context)
        val settings = buildSessionSettings(
            isIncognito = isIncognito,
            isDesktopMode = effectiveDesktop,
            trackingProtection = isIncognito || preferencesProvider().trackingProtectionEnabled,
            sessionContextId = sessionContextId
        )
        val childSession = GeckoSession(settings)
        var popupUrl = initialUri

        attachDelegates(
            context = context.applicationContext,
            session = childSession,
            tabId = parentTabId,
            popupId = popupId,
            isIncognito = isIncognito,
            initialDesktopMode = effectiveDesktop,
            sessionContextId = sessionContextId,
            currentUrlProvider = { popupUrl },
            onCurrentUrlUpdated = { popupUrl = it },
            preferencesProvider = preferencesProvider,
            isPopupsAllowedForOrigin = isPopupsAllowedForOrigin,
            callbacks = callbacks,
            evaluateNavigationRequest = evaluateNavigationRequest,
            evaluateSafeBrowsing = evaluateSafeBrowsing,
            onContentBlocked = onContentBlocked
        )

        return popupId to childSession
    }

    fun applyDesktopMode(session: GeckoSession, isDesktopMode: Boolean) {
        DesktopSpoofInjector.applyToLiveSession(session, isDesktopMode)
    }

    private fun buildSessionSettings(
        isIncognito: Boolean,
        isDesktopMode: Boolean,
        trackingProtection: Boolean = true,
        sessionContextId: String? = null
    ): GeckoSessionSettings {
        val builder = GeckoSessionSettings.Builder()
            .usePrivateMode(isIncognito)
            .useTrackingProtection(trackingProtection)
            .allowJavascript(true)
        if (!sessionContextId.isNullOrBlank()) {
            builder.contextId(sessionContextId)
        }
        return DesktopSpoofInjector
            .applyToSessionSettingsBuilder(builder, isDesktopMode)
            .build()
    }

    private fun attachDelegates(
        context: Context,
        session: GeckoSession,
        tabId: String,
        popupId: String?,
        isIncognito: Boolean,
        initialDesktopMode: Boolean,
        sessionContextId: String? = null,
        currentUrlProvider: () -> String,
        onCurrentUrlUpdated: (String) -> Unit,
        preferencesProvider: () -> BrowserPreferences,
        isPopupsAllowedForOrigin: (String) -> Boolean,
        callbacks: GeckoSessionEventCallbacks,
        evaluateNavigationRequest: ((requestUrl: String, currentPageUrl: String?) -> BlockDecision)? = null,
        evaluateSafeBrowsing: ((requestUrl: String) -> SafeBrowsingVerdict)? = null,
        onContentBlocked: ((uri: String, isAntiTrackingAdOrTracker: Boolean, isSafeBrowsingThreat: Boolean) -> Unit)? = null
    ) {
        val isPopup = popupId != null
        val rewrittenMobileHosts = HashSet<String>()
        fun diagUrl(raw: String?): String? = if (isIncognito) null else raw

        fun isGlobalPcModeActive(): Boolean {
            return preferencesProvider().pcModeEnabled || PcModeStore.isPcModeEnabled(context)
        }

        fun isEffectiveDesktop(): Boolean {
            return isGlobalPcModeActive() ||
                session.settings.userAgentMode == GeckoSessionSettings.USER_AGENT_MODE_DESKTOP ||
                initialDesktopMode
        }

        // 1. NavigationDelegate — URL bar updates, back/forward state, redirects, login popups
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                val safeUrl = url.orEmpty()
                if (safeUrl.isBlank() || safeUrl == "about:blank") return
                onCurrentUrlUpdated(safeUrl)
                if (isPopup) {
                    callbacks.onPopupWindowUpdated(
                        popupId = popupId!!,
                        url = safeUrl,
                        // Never assume secure from URL string alone; await onSecurityChange
                        isSecure = false
                    )
                } else {
                    callbacks.onLocationChanged(tabId, safeUrl)
                }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                if (isPopup) {
                    callbacks.onPopupWindowUpdated(popupId = popupId!!, canGoBack = canGoBack)
                } else {
                    callbacks.onNavigationStateChanged(tabId, canGoBack = canGoBack, canGoForward = null)
                }
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                if (!isPopup) {
                    callbacks.onNavigationStateChanged(tabId, canGoBack = null, canGoForward = canGoForward)
                }
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                val targetUri = request.uri
                val parsed = runCatching { Uri.parse(targetUri) }.getOrNull()
                val scheme = parsed?.scheme?.lowercase().orEmpty()

                // Handle Aura Browser's own OAuth PKCE callback URI
                if (parsed != null && WebAuthDetector.isAppOAuthCallbackUri(parsed)) {
                    WebAuthDiagnostics.logAuthEvent("OAuthCallback", "Handled app OAuth callback", diagUrl(targetUri))
                    callbacks.onOAuthCallbackRedirect(tabId, parsed)
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }

                // Allow standard web & browser internal schemes directly in GeckoView
                if (scheme in setOf("http", "https", "about", "blob", "data", "javascript", "view-source")) {
                    val pcModeActive = isGlobalPcModeActive()
                    if (pcModeActive) {
                        // Lock Windows Desktop Chrome UA + Desktop Viewport on EVERY link click & redirect!
                        DesktopSpoofInjector.applyToLiveSession(session, true)
                    }

                    // Pre-navigation Safe Browsing threat check BEFORE rendering
                    if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT) {
                        val safeVerdict = evaluateSafeBrowsing?.invoke(targetUri)
                        if (safeVerdict is SafeBrowsingVerdict.Threat) {
                            onContentBlocked?.invoke(targetUri, false, true)
                            if (!isPopup) {
                                val threatHost = parsed?.host.orEmpty()
                                val threatState = SiteSecurityState(
                                    level = SiteSecurityLevel.SAFE_BROWSING_THREAT,
                                    protocol = scheme.uppercase(),
                                    domain = threatHost,
                                    isGeckoVerified = false,
                                    safeBrowsingStatus = safeVerdict.threatType,
                                    errorReason = safeVerdict.description,
                                    errorCode = safeVerdict.errorCode
                                )
                                callbacks.onSecurityStateChanged(tabId, threatState)
                                callbacks.onLoadError(
                                    tabId = tabId,
                                    error = WebErrorState(
                                        errorCode = safeVerdict.errorCode,
                                        description = safeVerdict.description,
                                        failingUrl = targetUri,
                                        category = WebErrorCategory.SAFE_BROWSING_THREAT,
                                        title = safeVerdict.title,
                                        technicalDetails = "Matched Safe Browsing indicator: ${safeVerdict.matchedIndicator} (${safeVerdict.threatType})",
                                        threatType = safeVerdict.threatType
                                    )
                                )
                            }
                            return GeckoResult.fromValue(AllowOrDeny.DENY)
                        }
                    }

                    if (scheme == "http" || scheme == "https") {
                        // Block active mixed-content subframes (http:// inside https:// page)
                        val activePageUrl = currentUrlProvider()
                        if (scheme == "http" &&
                            activePageUrl.startsWith("https://", ignoreCase = true) &&
                            request.target != GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT &&
                            !WebAuthDetector.isLocalOrLoopbackHost(parsed?.host)
                        ) {
                            WebAuthDiagnostics.logAuthEvent(
                                "MixedContent",
                                "Blocked insecure HTTP active subframe inside HTTPS page",
                                diagUrl(targetUri)
                            )
                            return GeckoResult.fromValue(AllowOrDeny.DENY)
                        }

                        val decision = evaluateNavigationRequest?.invoke(targetUri, activePageUrl)
                        if (decision is BlockDecision.Block) {
                            return GeckoResult.fromValue(AllowOrDeny.DENY)
                        }

                        // Prevent mobile subdomain redirects (m. / mobile. / *.m.wikipedia.org) while PC Mode is ON
                        if (pcModeActive &&
                            request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT &&
                            !request.isDirectNavigation
                        ) {
                            val mobileHost = parsed?.host?.lowercase().orEmpty()
                            val rewritten = DesktopSpoofInjector.rewriteMobileSubdomainToDesktop(targetUri)
                            if (rewritten != null && rewritten != targetUri && mobileHost !in rewrittenMobileHosts) {
                                rewrittenMobileHosts.add(mobileHost)
                                WebAuthDiagnostics.logAuthEvent(
                                    "PcModeDesktopLock",
                                    "Rewriting mobile subdomain to desktop URL",
                                    diagUrl(rewritten)
                                )
                                session.loadUri(rewritten)
                                return GeckoResult.fromValue(AllowOrDeny.DENY)
                            }
                        }
                    }

                    // Enforce HTTPS-Only for global HTTPS-Only preference AND for sensitive auth/2SV/passkey URLs
                    val prefs = preferencesProvider()
                    val isSensitiveAuthFlow = WebAuthDetector.isLikelyAuthFlowUrl(targetUri)
                    if (
                        scheme == "http" &&
                        (prefs.httpsOnly || isSensitiveAuthFlow) &&
                        !request.isDirectNavigation &&
                        request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT &&
                        !WebAuthDetector.isLocalOrLoopbackHost(parsed?.host)
                    ) {
                        val upgraded = targetUri.replaceFirst("http://", "https://", ignoreCase = true)
                        WebAuthDiagnostics.logAuthEvent("Navigation", "Upgrading HTTP request to HTTPS", diagUrl(upgraded))
                        session.loadUri(upgraded)
                        return GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                }

                // Safely extract HTTPS fallback from intent:// URLs (common on mobile login redirects)
                if (scheme == "intent") {
                    val fallback = WebAuthDetector.extractSafeIntentFallbackUrl(targetUri)
                    if (!fallback.isNullOrBlank()) {
                        WebAuthDiagnostics.logAuthEvent("Navigation", "Using safe intent fallback URL", diagUrl(fallback))
                        session.loadUri(fallback)
                        return GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                }

                // Hand off safe external schemes (mailto:, tel:, sms:) to Android
                if (scheme in setOf("mailto", "tel", "sms")) {
                    runCatching {
                        val externalIntent = Intent(Intent.ACTION_VIEW, parsed).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(externalIntent)
                    }
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }

                WebAuthDiagnostics.logAuthEvent("Navigation", "Blocked unsupported URI scheme: $scheme", diagUrl(targetUri))
                return GeckoResult.fromValue(AllowOrDeny.DENY)
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError
            ): GeckoResult<String>? {
                val failingUrl = uri.orEmpty()
                val (errorCategory, friendlyMessage, errorSecurityState) =
                    SiteSecurityEvaluator.classifyWebRequestError(
                        failingUrl = failingUrl,
                        category = error.category,
                        code = error.code,
                        certificate = error.certificate
                    )
                WebAuthDiagnostics.logAuthError(
                    category = "GeckoLoadError",
                    message = "category=${error.category} code=${error.code} classified=$errorCategory: $friendlyMessage",
                    url = diagUrl(failingUrl)
                )
                if (!isPopup) {
                    if (errorSecurityState != null) {
                        callbacks.onSecurityStateChanged(tabId, errorSecurityState)
                    }
                    val errorTitle = when (errorCategory) {
                        WebErrorCategory.SSL_CERTIFICATE_ERROR -> "Your Connection Is Not Private"
                        WebErrorCategory.SAFE_BROWSING_THREAT -> "Dangerous Site Ahead"
                        WebErrorCategory.OFFLINE -> "No Internet Connection"
                        WebErrorCategory.CAPTIVE_PORTAL_OR_UNSTABLE -> "Wi-Fi Sign-In Required or Unstable Network"
                        WebErrorCategory.NETWORK_TIMEOUT -> "Connection Timed Out"
                        WebErrorCategory.DNS_NOT_FOUND -> "Site Could Not Be Reached"
                        else -> "Page Could Not Be Loaded"
                    }
                    val technicalSummary = buildString {
                        append("GeckoView Error category=${error.category}, code=${error.code}")
                        errorSecurityState?.certificate?.let { cert ->
                            append("\nCertificate Subject: ${cert.subjectCommonName}")
                            append("\nCertificate Issuer: ${cert.issuerCommonName}")
                        }
                    }
                    callbacks.onLoadError(
                        tabId = tabId,
                        error = WebErrorState(
                            errorCode = error.code,
                            description = friendlyMessage,
                            failingUrl = failingUrl,
                            category = errorCategory,
                            title = errorTitle,
                            technicalDetails = technicalSummary,
                            threatType = if (errorCategory == WebErrorCategory.SAFE_BROWSING_THREAT) {
                                errorSecurityState?.safeBrowsingStatus
                            } else null,
                            certificate = errorSecurityState?.certificate
                        )
                    )
                }
                return null
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String
            ): GeckoResult<GeckoSession> {
                val safeUri = uri.trim()
                val parentUrl = currentUrlProvider()
                val pcModeActive = isGlobalPcModeActive()
                val inheritDesktop = pcModeActive || isEffectiveDesktop()
                val isAuthPopup = WebAuthDetector.isLikelyAuthFlowUrl(safeUri) ||
                    WebAuthDetector.isGoogleOAuthOrSignInUrl(safeUri)
                val originAllowed = isPopupsAllowedForOrigin(parentUrl)

                // CRITICAL PC MODE FIX: In PC Mode, target="_blank" links & standard window.open()
                // MUST open inside a new Desktop Tab inheriting isPcModeEnabled — NEVER drop into a
                // mobile popup overlay! Reserve modal popup overlays strictly for OAuth/SSO login flows.
                if (pcModeActive && !isAuthPopup) {
                    val newTabId = UUID.randomUUID().toString()
                    val desktopUri = DesktopSpoofInjector.rewriteMobileSubdomainToDesktop(safeUri) ?: safeUri
                    val childTabSession = createChildTabSession(
                        context = context,
                        childTabId = newTabId,
                        isIncognito = isIncognito,
                        isDesktopMode = true,
                        sessionContextId = sessionContextId,
                        initialUri = desktopUri,
                        preferencesProvider = preferencesProvider,
                        isPopupsAllowedForOrigin = isPopupsAllowedForOrigin,
                        callbacks = callbacks,
                        evaluateNavigationRequest = evaluateNavigationRequest,
                        evaluateSafeBrowsing = evaluateSafeBrowsing,
                        onContentBlocked = onContentBlocked
                    )
                    callbacks.onOpenChildSessionInNewTab(
                        tabId = newTabId,
                        session = childTabSession,
                        initialUri = desktopUri,
                        isIncognito = isIncognito,
                        isDesktopMode = true,
                        ghostContextId = sessionContextId
                    )
                    // IMPORTANT: Do NOT call childTabSession.open(runtime) — GeckoView opens it automatically
                    return GeckoResult.fromValue(childTabSession)
                }

                WebAuthDiagnostics.logAuthEvent(
                    category = "GeckoPopup",
                    message = "Opening child GeckoSession (auth=$isAuthPopup, originAllowed=$originAllowed, desktop=$inheritDesktop)",
                    url = diagUrl(safeUri)
                )

                val (childPopupId, childSession) = createPopupSession(
                    context = context,
                    parentTabId = tabId,
                    isIncognito = isIncognito,
                    isDesktopMode = inheritDesktop,
                    sessionContextId = sessionContextId,
                    initialUri = safeUri,
                    preferencesProvider = preferencesProvider,
                    isPopupsAllowedForOrigin = isPopupsAllowedForOrigin,
                    callbacks = callbacks,
                    evaluateNavigationRequest = evaluateNavigationRequest,
                    evaluateSafeBrowsing = evaluateSafeBrowsing,
                    onContentBlocked = onContentBlocked
                )

                val hostTitle = SearchUrlResolver.extractHost(safeUri).ifBlank { "Sign-In Window" }
                callbacks.onPopupWindowOpened(
                    ActivePopupWindow(
                        id = childPopupId,
                        parentTabId = tabId,
                        session = childSession,
                        url = safeUri,
                        title = hostTitle,
                        progress = 0,
                        isLoading = true,
                        isSecure = false,
                        canGoBack = false
                    )
                )

                // IMPORTANT: Do NOT call childSession.open(runtime) — GeckoView opens it automatically
                return GeckoResult.fromValue(childSession)
            }
        }

        // 2. ProgressDelegate — real page load progress bar, start/stop events, genuine TLS security state
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                if (url.isBlank() || url == "about:blank") return
                if (isGlobalPcModeActive()) {
                    DesktopSpoofInjector.applyToLiveSession(session, true)
                }
                onCurrentUrlUpdated(url)
                if (isPopup) {
                    callbacks.onPopupWindowUpdated(
                        popupId = popupId!!,
                        url = url,
                        progress = 0,
                        isLoading = true,
                        isSecure = false
                    )
                } else {
                    callbacks.onPageStarted(tabId, url)
                }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                val clamped = progress.coerceIn(0, 100)
                if (isPopup) {
                    callbacks.onPopupWindowUpdated(
                        popupId = popupId!!,
                        progress = clamped,
                        isLoading = clamped in 1..99
                    )
                } else {
                    callbacks.onProgressChanged(tabId, clamped)
                }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                if (isPopup) {
                    callbacks.onPopupWindowUpdated(
                        popupId = popupId!!,
                        progress = if (success) 100 else 0,
                        isLoading = false
                    )
                } else {
                    callbacks.onPageStopped(tabId, success)
                }
            }

            override fun onSecurityChange(
                session: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
            ) {
                val evaluated = SiteSecurityEvaluator.fromGeckoSecurityInfo(
                    pageUrl = currentUrlProvider(),
                    securityInfo = securityInfo
                )
                if (isPopup) {
                    callbacks.onPopupWindowUpdated(
                        popupId = popupId!!,
                        isSecure = evaluated.isVerifiedHttps
                    )
                } else {
                    callbacks.onSecurityStateChanged(tabId, evaluated)
                }
            }

            override fun onSessionStateChange(
                session: GeckoSession,
                sessionState: GeckoSession.SessionState
            ) {
                if (isPopup || isIncognito) return
                val serialized = runCatching { sessionState.toString() }.getOrNull()
                if (!serialized.isNullOrBlank()) {
                    callbacks.onSessionStateChanged(tabId, serialized)
                }
            }
        }

        // 3. ContentDelegate — title updates, window.close(), external downloads, crash recovery
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                val cleanTitle = title?.trim().orEmpty()
                if (cleanTitle.isEmpty()) return
                if (isPopup) {
                    callbacks.onPopupWindowUpdated(popupId = popupId!!, title = cleanTitle)
                } else {
                    callbacks.onTitleChanged(tabId, cleanTitle)
                }
            }

            override fun onWebAppManifest(session: GeckoSession, manifest: JSONObject) {
                if (isPopup) return
                val pageUrl = currentUrlProvider()
                if (pageUrl.isBlank()) return
                callbacks.onWebAppManifestDiscovered(tabId, pageUrl, manifest)
                if (!isIncognito) {
                    val bestIconUrl = FaviconDomainKey.extractBestIconFromWebAppManifest(manifest, pageUrl)
                    if (!bestIconUrl.isNullOrBlank()) {
                        callbacks.onFaviconDiscovered(tabId, pageUrl, bestIconUrl)
                    }
                }
            }

            override fun onCloseRequest(session: GeckoSession) {
                if (isPopup) {
                    WebAuthDiagnostics.logAuthEvent("GeckoPopup", "Popup closed via window.close()", diagUrl(currentUrlProvider()))
                    callbacks.onPopupWindowClosed(popupId!!)
                } else {
                    callbacks.onCloseTabRequested(tabId)
                }
            }

            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement
            ) {
                if (isPopup) return
                val isImage = element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE
                val linkUri = element.linkUri?.trim()?.takeIf { it.isNotBlank() }
                val mediaUri = element.srcUri?.trim()?.takeIf { it.isNotBlank() }
                if (linkUri == null && mediaUri == null) return
                callbacks.onContextMenuRequested(
                    WebContextMenuRequest(
                        tabId = tabId,
                        screenX = screenX,
                        screenY = screenY,
                        linkUri = linkUri,
                        linkTitle = element.title?.trim()?.takeIf { it.isNotBlank() },
                        mediaUri = mediaUri,
                        isImage = isImage,
                        pageUri = currentUrlProvider()
                    )
                )
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val downloadUrl = response.uri
                if (downloadUrl.isBlank()) return

                fun headerIgnoreCase(name: String): String {
                    return response.headers.entries
                        .firstOrNull { it.key.equals(name, ignoreCase = true) }
                        ?.value
                        .orEmpty()
                }

                val contentDisposition = headerIgnoreCase("content-disposition")
                val mimeType = headerIgnoreCase("content-type")
                    .substringBefore(';')
                    .trim()
                val contentLength = headerIgnoreCase("content-length").trim().toLongOrNull() ?: -1L
                val eTag = headerIgnoreCase("etag").trim()
                val lastModified = headerIgnoreCase("last-modified").trim()
                val acceptRanges = headerIgnoreCase("accept-ranges")
                    .contains("bytes", ignoreCase = true)
                val referer = currentUrlProvider().takeIf {
                    it.startsWith("http://", ignoreCase = true) ||
                        it.startsWith("https://", ignoreCase = true)
                }.orEmpty()
                val userAgent = if (isEffectiveDesktop()) {
                    DesktopSpoofInjector.DESKTOP_CHROME_USER_AGENT
                } else {
                    IncomingDownloadRequest.DEFAULT_USER_AGENT
                }

                callbacks.onDownloadRequested(
                    tabId = tabId,
                    request = IncomingDownloadRequest(
                        url = downloadUrl,
                        contentDisposition = contentDisposition,
                        mimeType = mimeType,
                        contentLength = contentLength,
                        eTag = eTag,
                        lastModified = lastModified,
                        acceptsRanges = acceptRanges,
                        statusCode = response.statusCode,
                        userAgent = userAgent,
                        referer = referer,
                        isIncognito = isIncognito,
                        geckoBodyStream = response.body
                    )
                )
            }

            override fun onCrash(session: GeckoSession) {
                WebAuthDiagnostics.logAuthError("GeckoContent", "Content process crashed", diagUrl(currentUrlProvider()))
                if (isPopup) {
                    callbacks.onPopupWindowClosed(popupId!!)
                } else {
                    callbacks.onSessionCrashed(tabId)
                }
            }

            override fun onKill(session: GeckoSession) {
                WebAuthDiagnostics.logAuthError("GeckoContent", "Content process killed by OS", diagUrl(currentUrlProvider()))
                if (isPopup) {
                    callbacks.onPopupWindowClosed(popupId!!)
                } else {
                    callbacks.onSessionCrashed(tabId)
                }
            }
        }

        // 4. PromptDelegate — JS alerts/confirm/prompt, HTML <select>, file uploads, popups, HTTP auth
        session.promptDelegate = object : GeckoSession.PromptDelegate {
            private fun hostLabel(): String {
                val url = currentUrlProvider()
                return OriginNormalizer.extractDisplayHost(url).ifBlank { "Website" }
            }

            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                val completeOnce: () -> Unit = {
                    if (resolved.compareAndSet(false, true)) {
                        result.complete(prompt.dismiss())
                    }
                }
                callbacks.onPromptRequested(
                    PendingGeckoPrompt.Alert(
                        originHost = hostLabel(),
                        title = prompt.title?.takeIf { it.isNotBlank() } ?: hostLabel(),
                        message = prompt.message.orEmpty(),
                        onDismissCallback = completeOnce
                    )
                )
                return result
            }

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                val completeOnce: (Boolean) -> Unit = { accepted ->
                    if (resolved.compareAndSet(false, true)) {
                        val response = if (accepted) {
                            prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE)
                        } else {
                            prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE)
                        }
                        result.complete(response)
                    }
                }
                callbacks.onPromptRequested(
                    PendingGeckoPrompt.Confirm(
                        originHost = hostLabel(),
                        title = prompt.title?.takeIf { it.isNotBlank() } ?: hostLabel(),
                        message = prompt.message.orEmpty(),
                        onResult = completeOnce
                    )
                )
                return result
            }

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                val completeOnce: (String?) -> Unit = { value ->
                    if (resolved.compareAndSet(false, true)) {
                        val response = if (value != null) {
                            prompt.confirm(value)
                        } else {
                            prompt.dismiss()
                        }
                        result.complete(response)
                    }
                }
                callbacks.onPromptRequested(
                    PendingGeckoPrompt.TextInput(
                        originHost = hostLabel(),
                        title = prompt.title?.takeIf { it.isNotBlank() } ?: hostLabel(),
                        message = prompt.message.orEmpty(),
                        defaultValue = prompt.defaultValue.orEmpty(),
                        onResult = completeOnce
                    )
                )
                return result
            }

            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ChoicePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                val flatChoices = flattenChoices(prompt.choices)
                val isMultiple = prompt.type == GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE

                val onConfirmIds: (List<String>) -> Unit = { ids ->
                    if (resolved.compareAndSet(false, true)) {
                        val response = if (ids.isEmpty()) {
                            prompt.dismiss()
                        } else if (isMultiple) {
                            prompt.confirm(ids.toTypedArray())
                        } else {
                            prompt.confirm(ids.first())
                        }
                        result.complete(response)
                    }
                }
                val onDismiss: () -> Unit = {
                    if (resolved.compareAndSet(false, true)) {
                        result.complete(prompt.dismiss())
                    }
                }

                callbacks.onPromptRequested(
                    PendingGeckoPrompt.Choice(
                        originHost = hostLabel(),
                        title = prompt.title?.takeIf { it.isNotBlank() } ?: "Select an option",
                        message = prompt.message.orEmpty(),
                        options = flatChoices,
                        isMultiple = isMultiple,
                        onConfirmIds = onConfirmIds,
                        onDismissCallback = onDismiss
                    )
                )
                return result
            }

            override fun onFilePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FilePrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                val allowMultiple = prompt.type == GeckoSession.PromptDelegate.FilePrompt.Type.MULTIPLE
                val normalizedMimeTypes = normalizeAcceptMimeTypes(prompt.mimeTypes)

                val request = PendingFileUploadRequest(
                    mimeTypes = normalizedMimeTypes,
                    allowMultiple = allowMultiple,
                    onFilesSelected = { uris ->
                        if (resolved.compareAndSet(false, true)) {
                            val response = when {
                                uris.isNullOrEmpty() -> prompt.dismiss()
                                allowMultiple -> prompt.confirm(context, uris)
                                else -> prompt.confirm(context, uris.first())
                            }
                            result.complete(response)
                        }
                    }
                )

                val launched = callbacks.onFileUploadRequested(request)
                if (!launched && resolved.compareAndSet(false, true)) {
                    result.complete(prompt.dismiss())
                }
                return result
            }

            override fun onPopupPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.PopupPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val targetUri = prompt.targetUri.orEmpty()
                val parentUrl = currentUrlProvider()
                val autoAllow = isPopupsAllowedForOrigin(parentUrl) ||
                    WebAuthDetector.isLikelyAuthFlowUrl(targetUri) ||
                    WebAuthDetector.isGoogleOAuthOrSignInUrl(targetUri)

                if (autoAllow) {
                    WebAuthDiagnostics.logAuthEvent("GeckoPopup", "Auto-allowing login/permitted popup", diagUrl(targetUri))
                    return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
                }

                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                val targetHost = SearchUrlResolver.extractHost(targetUri).ifBlank { hostLabel() }
                callbacks.onPromptRequested(
                    PendingGeckoPrompt.Confirm(
                        originHost = hostLabel(),
                        title = "Allow Pop-up Window?",
                        message = "${hostLabel()} wants to open a pop-up window ($targetHost).",
                        positiveLabel = "Allow",
                        negativeLabel = "Block",
                        onResult = { allow ->
                            if (resolved.compareAndSet(false, true)) {
                                result.complete(
                                    prompt.confirm(if (allow) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                                )
                            }
                        }
                    )
                )
                return result
            }

            override fun onBeforeUnloadPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                callbacks.onPromptRequested(
                    PendingGeckoPrompt.Confirm(
                        originHost = hostLabel(),
                        title = "Leave this page?",
                        message = "Changes you made on this form may not be saved.",
                        positiveLabel = "Leave",
                        negativeLabel = "Stay",
                        onResult = { leave ->
                            if (resolved.compareAndSet(false, true)) {
                                result.complete(
                                    prompt.confirm(if (leave) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                                )
                            }
                        }
                    )
                )
                return result
            }

            override fun onRepostConfirmPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                callbacks.onPromptRequested(
                    PendingGeckoPrompt.Confirm(
                        originHost = hostLabel(),
                        title = "Confirm Form Resubmission",
                        message = "To display this page, VEYRA Browser must resend information you already submitted.",
                        positiveLabel = "Resend",
                        negativeLabel = "Cancel",
                        onResult = { resend ->
                            if (resolved.compareAndSet(false, true)) {
                                result.complete(
                                    prompt.confirm(if (resend) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
                                )
                            }
                        }
                    )
                )
                return result
            }

            override fun onAuthPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AuthPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                val passwordOnly =
                    (prompt.authOptions.flags and GeckoSession.PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD) != 0

                callbacks.onPromptRequested(
                    PendingGeckoPrompt.BasicAuth(
                        originHost = hostLabel(),
                        title = prompt.title?.takeIf { it.isNotBlank() } ?: "Sign in to ${hostLabel()}",
                        message = prompt.message?.takeIf { it.isNotBlank() }
                            ?: "This server requires authentication.",
                        passwordOnly = passwordOnly,
                        initialUsername = prompt.authOptions.username.orEmpty(),
                        onConfirmCredentials = { username, password ->
                            if (resolved.compareAndSet(false, true)) {
                                val response = if (passwordOnly) {
                                    prompt.confirm(password)
                                } else {
                                    prompt.confirm(username, password)
                                }
                                result.complete(response)
                            }
                        },
                        onDismissCallback = {
                            if (resolved.compareAndSet(false, true)) {
                                result.complete(prompt.dismiss())
                            }
                        }
                    )
                )
                return result
            }

            override fun onSelectIdentityCredentialProvider(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.ProviderSelectorPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                val providers = prompt.providers.map { p ->
                    FedCmProviderOption(
                        id = p.id,
                        name = p.name.orEmpty().ifBlank { p.domain.orEmpty() },
                        domain = p.domain.orEmpty()
                    )
                }
                if (providers.isEmpty()) {
                    return GeckoResult.fromValue(prompt.dismiss())
                }
                WebAuthDiagnostics.logAuthEvent("FedCM", "Identity provider selector requested", diagUrl(currentUrlProvider()))
                callbacks.onPromptRequested(
                    PendingGeckoPrompt.FedCmProviderSelector(
                        originHost = hostLabel(),
                        title = "Sign in to ${hostLabel()}",
                        message = "Choose an identity provider to continue signing in.",
                        providers = providers,
                        onSelectProvider = { providerId ->
                            if (resolved.compareAndSet(false, true)) {
                                result.complete(prompt.confirm(providerId))
                            }
                        },
                        onDismissCallback = {
                            if (resolved.compareAndSet(false, true)) {
                                result.complete(prompt.dismiss())
                            }
                        }
                    )
                )
                return result
            }

            override fun onSelectIdentityCredentialAccount(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.AccountSelectorPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                val accounts = prompt.accounts.map { acct ->
                    FedCmAccountOption(
                        id = acct.id,
                        name = acct.name.orEmpty(),
                        email = acct.email.orEmpty()
                    )
                }
                if (accounts.isEmpty()) {
                    return GeckoResult.fromValue(prompt.dismiss())
                }
                val providerDomain = prompt.provider?.domain.orEmpty()
                val providerName = prompt.provider?.name.orEmpty().ifBlank { providerDomain.ifBlank { "Identity Provider" } }
                WebAuthDiagnostics.logAuthEvent("FedCM", "Identity account selector requested", diagUrl(currentUrlProvider()))
                callbacks.onPromptRequested(
                    PendingGeckoPrompt.FedCmAccountSelector(
                        originHost = hostLabel(),
                        title = "Choose an account",
                        message = "Sign in to ${hostLabel()} using $providerName",
                        providerName = providerName,
                        providerDomain = providerDomain,
                        accounts = accounts,
                        onSelectAccount = { accountId ->
                            if (resolved.compareAndSet(false, true)) {
                                result.complete(prompt.confirm(accountId))
                            }
                        },
                        onDismissCallback = {
                            if (resolved.compareAndSet(false, true)) {
                                result.complete(prompt.dismiss())
                            }
                        }
                    )
                )
                return result
            }

            override fun onShowPrivacyPolicyIdentityCredential(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.PrivacyPolicyPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val resolved = AtomicBoolean(false)
                val targetHost = prompt.host?.takeIf { it.isNotBlank() } ?: hostLabel()
                val providerDomain = prompt.providerDomain.orEmpty()
                WebAuthDiagnostics.logAuthEvent("FedCM", "Identity privacy confirmation requested", diagUrl(currentUrlProvider()))
                callbacks.onPromptRequested(
                    PendingGeckoPrompt.FedCmPrivacyPolicy(
                        originHost = targetHost,
                        title = "Continue to $targetHost",
                        message = "By continuing, $providerDomain will share your account identifier with $targetHost to sign you in.",
                        providerDomain = providerDomain,
                        privacyPolicyUrl = prompt.privacyPolicyUrl?.takeIf { WebAuthnSecurityPolicy.isSecureWebAuthnOrigin(it) },
                        termsOfServiceUrl = prompt.termsOfServiceUrl?.takeIf { WebAuthnSecurityPolicy.isSecureWebAuthnOrigin(it) },
                        onDecision = { accepted ->
                            if (resolved.compareAndSet(false, true)) {
                                result.complete(prompt.confirm(accepted))
                            }
                        }
                    )
                )
                return result
            }
        }

        // 5. PermissionDelegate — bridges to Aura Browser's Two-Level Permission system
        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                if (permissions.isNullOrEmpty()) {
                    callback.grant()
                    return
                }
                callbacks.onAndroidPermissionsRequest(permissions, callback)
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int> {
                return callbacks.onContentPermissionRequest(tabId, perm, isIncognito)
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback
            ) {
                callbacks.onMediaPermissionRequest(tabId, uri, video, audio, callback, isIncognito)
            }
        }

        // 6. ContentBlocking.Delegate — reports real GeckoView anti-tracking & SafeBrowsing blocks
        session.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(
                session: GeckoSession,
                event: ContentBlocking.BlockEvent
            ) {
                if (!event.isBlocking) return
                val antiTracking = event.antiTrackingCategory != ContentBlocking.AntiTracking.NONE
                val safeBrowsing = event.safeBrowsingCategory != ContentBlocking.SafeBrowsing.NONE
                if (antiTracking || safeBrowsing) {
                    onContentBlocked?.invoke(event.uri, antiTracking, safeBrowsing)
                }
            }
        }

        // 7. ScrollDelegate — emits real viewport scrollY for Chrome-style toolbar auto-hide & pull-to-refresh
        if (!isPopup) {
            session.scrollDelegate = object : GeckoSession.ScrollDelegate {
                override fun onScrollChanged(
                    session: GeckoSession,
                    scrollX: Int,
                    scrollY: Int
                ) {
                    callbacks.onScrollChanged(tabId, scrollX, scrollY)
                }
            }
        }
    }

    private fun flattenChoices(
        choices: Array<GeckoSession.PromptDelegate.ChoicePrompt.Choice>
    ): List<GeckoChoiceOption> {
        val list = mutableListOf<GeckoChoiceOption>()
        for (choice in choices) {
            val subItems = choice.items
            if (!subItems.isNullOrEmpty()) {
                // Optgroup header
                list.add(
                    GeckoChoiceOption(
                        id = choice.id,
                        label = choice.label,
                        selected = false,
                        disabled = true,
                        isSeparator = true
                    )
                )
                subItems.forEach { child ->
                    list.add(
                        GeckoChoiceOption(
                            id = child.id,
                            label = child.label,
                            selected = child.selected,
                            disabled = child.disabled,
                            isSeparator = child.separator
                        )
                    )
                }
            } else {
                list.add(
                    GeckoChoiceOption(
                        id = choice.id,
                        label = choice.label,
                        selected = choice.selected,
                        disabled = choice.disabled,
                        isSeparator = choice.separator
                    )
                )
            }
        }
        return list
    }

    internal fun normalizeAcceptMimeTypes(rawTypes: Array<out String>?): List<String> {
        if (rawTypes.isNullOrEmpty()) return emptyList()
        val mimeMap = MimeTypeMap.getSingleton()
        val resolved = LinkedHashSet<String>()
        for (raw in rawTypes) {
            val trimmed = raw.trim().lowercase()
            if (trimmed.isEmpty()) continue
            when {
                trimmed.contains("/") -> resolved.add(trimmed)
                trimmed.startsWith(".") -> {
                    val ext = trimmed.removePrefix(".")
                    mimeMap.getMimeTypeFromExtension(ext)?.let { resolved.add(it) }
                }
            }
        }
        return resolved.toList()
    }

    internal fun describeGeckoError(error: WebRequestError): String {
        return when (error.category) {
            WebRequestError.ERROR_CATEGORY_SECURITY ->
                "Secure connection (HTTPS/TLS) could not be verified for this website."
            WebRequestError.ERROR_CATEGORY_NETWORK -> when (error.code) {
                WebRequestError.ERROR_UNKNOWN_HOST ->
                    "Server not found. Check the website address or your internet connection."
                WebRequestError.ERROR_NET_TIMEOUT ->
                    "Connection timed out while waiting for the website to respond."
                WebRequestError.ERROR_CONNECTION_REFUSED ->
                    "The website refused the connection."
                WebRequestError.ERROR_OFFLINE ->
                    "You appear to be offline. Reconnect to the internet and try again."
                WebRequestError.ERROR_REDIRECT_LOOP ->
                    "This page isn't redirecting properly. Clearing site cookies may help."
                else -> "Network error while loading this page."
            }
            WebRequestError.ERROR_CATEGORY_URI ->
                "The web address format is invalid or unsupported."
            WebRequestError.ERROR_CATEGORY_CONTENT ->
                "This page contains corrupted or unreadable content."
            else -> "Unable to load this webpage right now."
        }
    }
}
