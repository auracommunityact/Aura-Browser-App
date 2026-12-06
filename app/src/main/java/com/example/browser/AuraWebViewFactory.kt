package com.example.browser

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Message
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.notifications.WebsiteNotificationManager
import com.example.permissions.OriginNormalizer
import com.example.privacy.PrivacyManager
import com.example.settings.BrowserPreferences
import com.example.tabs.ActivePopupWindow
import com.example.tabs.PendingJsDialog
import com.example.tabs.PendingSslError
import com.example.tabs.WebErrorState
import java.util.UUID

interface WebViewEventCallbacks {
    fun onPageStarted(tabId: String, url: String)
    fun onPageFinished(tabId: String, url: String, title: String, canGoBack: Boolean, canGoForward: Boolean, preview: Bitmap?)
    fun onProgressChanged(tabId: String, progress: Int)
    fun onTitleReceived(tabId: String, title: String)
    fun onFaviconReceived(tabId: String, icon: Bitmap?)
    fun onNetworkError(tabId: String, error: WebErrorState)
    fun onHttpAuthError(tabId: String, url: String, statusCode: Int)
    fun onSslError(tabId: String, sslError: PendingSslError)
    fun onRenderProcessCrashed(tabId: String)
    fun onGoogleOAuthDetected(tabId: String, oauthUrl: String, parentUrl: String?, isFromPopup: Boolean)
    fun onOAuthCallbackRedirect(tabId: String, callbackUri: Uri)
    fun onPopupWindowOpened(popup: ActivePopupWindow)
    fun onPopupWindowUpdated(popupId: String, url: String?, title: String?, progress: Int?, isLoading: Boolean?)
    fun onPopupWindowClosed(popupId: String)
    fun onJsDialogRequested(dialog: PendingJsDialog)
    fun onDownloadRequested(
        tabId: String,
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String,
        isIncognito: Boolean
    )
    fun onFileChooserRequested(
        callback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams?
    ): Boolean
    fun onPermissionRequest(tabId: String, request: PermissionRequest, isIncognito: Boolean)
    fun onPermissionRequestCanceled(tabId: String, request: PermissionRequest)
    fun onGeolocationPermissionsShowPrompt(
        tabId: String,
        origin: String?,
        callback: GeolocationPermissions.Callback?,
        isIncognito: Boolean
    )
    fun onGeolocationPermissionsHidePrompt(tabId: String)
    fun onOriginReady(tabId: String, webView: WebView, url: String, isIncognito: Boolean)
    fun onNotificationPermissionRequested(
        tabId: String,
        webView: WebView,
        reqId: String,
        isIncognito: Boolean
    )
    fun onWebsiteNotificationPosted(
        tabId: String,
        webView: WebView,
        title: String,
        body: String,
        targetUrl: String,
        isIncognito: Boolean
    )
}

/**
 * Strictly scoped, hardened JavaScript bridge exposing ONLY Notification API delegation.
 * Never trusts origins from JavaScript; always resolves authoritative webView.url on the main thread.
 */
private class ScopedNotificationBridge(
    private val tabId: String,
    private val webView: WebView,
    private val isIncognito: Boolean,
    private val callbacks: WebViewEventCallbacks
) {
    @JavascriptInterface
    fun requestPermission(reqId: String?) {
        val safeReqId = reqId?.take(32)?.filter { it.isLetterOrDigit() || it == '_' } ?: return
        webView.post {
            callbacks.onNotificationPermissionRequested(tabId, webView, safeReqId, isIncognito)
        }
    }

    @JavascriptInterface
    fun postNotification(title: String?, body: String?, targetUrl: String?) {
        val safeTitle = title.orEmpty().take(140)
        val safeBody = body.orEmpty().take(420)
        val safeUrl = targetUrl.orEmpty().take(1024)
        webView.post {
            callbacks.onWebsiteNotificationPosted(tabId, webView, safeTitle, safeBody, safeUrl, isIncognito)
        }
    }
}

object AuraWebViewFactory {

    private val allowedWebSchemes = setOf("http", "https")
    private val externalIntentSchemes = setOf("mailto", "tel")

    fun createWebView(
        context: Context,
        tabId: String,
        isIncognito: Boolean,
        isDesktopMode: Boolean,
        preferencesProvider: () -> BrowserPreferences,
        isPopupsAllowedForOrigin: (String?) -> Boolean,
        callbacks: WebViewEventCallbacks
    ): WebView {
        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundColor(android.graphics.Color.parseColor("#111827"))

            PrivacyManager.applySecureWebViewSettings(
                webView = this,
                preferences = preferencesProvider(),
                isIncognito = isIncognito,
                isDesktopMode = isDesktopMode
            )

            addJavascriptInterface(
                ScopedNotificationBridge(
                    tabId = tabId,
                    webView = this,
                    isIncognito = isIncognito,
                    callbacks = callbacks
                ),
                WebsiteNotificationManager.BRIDGE_NAME
            )

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val urlString = uri.toString()
                    val scheme = uri.scheme?.lowercase() ?: return true

                    // 1. Registered OAuth 2.0 / PKCE callback redirect URI
                    if (WebAuthDetector.isAppOAuthCallbackUri(uri)) {
                        callbacks.onOAuthCallbackRedirect(tabId, uri)
                        return true
                    }

                    // 2. Standard http/https navigation
                    if (scheme in allowedWebSchemes) {
                        val prefs = preferencesProvider()

                        // Intercept Google OAuth / Google Sign-In on main frame (blocked by Google inside embedded WebView)
                        if (request.isForMainFrame && WebAuthDetector.isGoogleOAuthOrSignInUrl(urlString)) {
                            val parentUrl = view?.url
                            WebAuthDiagnostics.logGoogleOAuthIntercept(tabId, urlString, parentUrl, fromPopup = false)
                            callbacks.onGoogleOAuthDetected(
                                tabId = tabId,
                                oauthUrl = urlString,
                                parentUrl = parentUrl,
                                isFromPopup = false
                            )
                            return true
                        }

                        // Only upgrade main-frame GET navigations on non-loopback hosts so POST login/signup forms
                        // and local test servers are never broken by HTTPS-Only redirects.
                        val isGetMethod = request.method.equals("GET", ignoreCase = true)
                        if (prefs.httpsOnly &&
                            scheme == "http" &&
                            request.isForMainFrame &&
                            isGetMethod &&
                            !WebAuthDetector.isLocalOrLoopbackHost(uri.host)
                        ) {
                            val upgraded = uri.buildUpon().scheme("https").build().toString()
                            view?.loadUrl(upgraded)
                            return true
                        }

                        return false
                    }

                    // 3. Safe mailto:/tel: handoff (e.g. support / verification links)
                    if (scheme in externalIntentSchemes) {
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            WebAuthDiagnostics.logRedirectFailure(tabId, urlString, "External scheme launch failed: ${e.message}")
                        }
                        return true
                    }

                    // 4. Safe browser_fallback_url extraction from intent:// links
                    if (scheme == "intent") {
                        val fallbackUrl = WebAuthDetector.extractSafeIntentFallbackUrl(urlString)
                        if (fallbackUrl != null) {
                            view?.loadUrl(fallbackUrl)
                            return true
                        }
                        WebAuthDiagnostics.logRedirectFailure(tabId, urlString, "Blocked intent:// URL without safe http(s) fallback")
                        return true
                    }

                    // 5. Block unsafe schemes such as javascript:, file:, content:, data:
                    WebAuthDiagnostics.logRedirectFailure(tabId, urlString, "Blocked unsupported scheme: $scheme")
                    return true
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (!url.isNullOrBlank()) {
                        callbacks.onPageStarted(tabId, url)
                        if (view != null) {
                            callbacks.onOriginReady(tabId, view, url, isIncognito)
                        }
                    }
                    if (favicon != null) {
                        callbacks.onFaviconReceived(tabId, favicon)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val resolvedUrl = url.orEmpty()
                    if (!isIncognito) {
                        PrivacyManager.flushCookies()
                    }
                    if (view != null && resolvedUrl.isNotBlank()) {
                        callbacks.onOriginReady(tabId, view, resolvedUrl, isIncognito)
                    }
                    val resolvedTitle = view?.title?.takeIf { it.isNotBlank() } ?: resolvedUrl
                    val preview = view?.let { capturePreviewBitmap(it) }
                    callbacks.onPageFinished(
                        tabId = tabId,
                        url = resolvedUrl,
                        title = resolvedTitle,
                        canGoBack = view?.canGoBack() == true,
                        canGoForward = view?.canGoForward() == true,
                        preview = preview
                    )
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    val failingUrl = request?.url?.toString().orEmpty()
                    val code = error?.errorCode ?: -1
                    val desc = error?.description?.toString() ?: "Unable to load this webpage."
                    if (request?.isForMainFrame == true) {
                        WebAuthDiagnostics.logAuthNavigationError(tabId, failingUrl, code, desc)
                        callbacks.onNetworkError(
                            tabId,
                            WebErrorState(
                                errorCode = code,
                                description = desc,
                                failingUrl = failingUrl
                            )
                        )
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?
                ) {
                    super.onReceivedHttpError(view, request, errorResponse)
                    val status = errorResponse?.statusCode ?: return
                    val reqUrl = request?.url?.toString().orEmpty()
                    if (request?.isForMainFrame == true && status >= 400) {
                        WebAuthDiagnostics.logHttpAuthError(tabId, reqUrl, status, errorResponse.reasonPhrase)
                        if (status == 401 || status == 403 || status >= 500) {
                            callbacks.onHttpAuthError(tabId, reqUrl, status)
                        }
                    }
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: SslErrorHandler?,
                    error: SslError?
                ) {
                    if (handler == null) return
                    val summary = when (error?.primaryError) {
                        SslError.SSL_EXPIRED -> "The website's security certificate has expired."
                        SslError.SSL_IDMISMATCH -> "The certificate hostname does not match this website."
                        SslError.SSL_UNTRUSTED -> "The certificate authority is not trusted."
                        SslError.SSL_NOTYETVALID -> "The certificate is not yet valid."
                        else -> "A secure encrypted connection could not be verified."
                    }
                    WebAuthDiagnostics.logAuthNavigationError(tabId, error?.url ?: view?.url, error?.primaryError ?: -1, summary)
                    callbacks.onSslError(
                        tabId,
                        PendingSslError(
                            url = error?.url ?: view?.url.orEmpty(),
                            errorSummary = summary,
                            handler = handler
                        )
                    )
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    WebAuthDiagnostics.logAuthNavigationError(
                        tabId = tabId,
                        rawUrl = view?.url,
                        errorCode = -999,
                        description = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && detail?.didCrash() == true) {
                            "WebView renderer crashed"
                        } else {
                            "WebView renderer terminated by system"
                        }
                    )
                    callbacks.onRenderProcessCrashed(tabId)
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    callbacks.onProgressChanged(tabId, newProgress)
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        callbacks.onTitleReceived(tabId, title)
                    }
                }

                override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                    if (icon != null) {
                        callbacks.onFaviconReceived(tabId, icon)
                    }
                }

                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if (consoleMessage != null) {
                        WebAuthDiagnostics.logConsoleMessage(tabId, consoleMessage)
                    }
                    return super.onConsoleMessage(consoleMessage)
                }

                override fun onJsAlert(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?
                ): Boolean {
                    if (result == null) return false
                    callbacks.onJsDialogRequested(
                        PendingJsDialog.Alert(
                            originHost = OriginNormalizer.extractDisplayHost(url ?: view?.url.orEmpty()).ifBlank { "Website" },
                            message = message.orEmpty(),
                            result = result
                        )
                    )
                    return true
                }

                override fun onJsConfirm(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?
                ): Boolean {
                    if (result == null) return false
                    callbacks.onJsDialogRequested(
                        PendingJsDialog.Confirm(
                            originHost = OriginNormalizer.extractDisplayHost(url ?: view?.url.orEmpty()).ifBlank { "Website" },
                            message = message.orEmpty(),
                            result = result
                        )
                    )
                    return true
                }

                override fun onJsPrompt(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: JsPromptResult?
                ): Boolean {
                    if (result == null) return false
                    callbacks.onJsDialogRequested(
                        PendingJsDialog.Prompt(
                            originHost = OriginNormalizer.extractDisplayHost(url ?: view?.url.orEmpty()).ifBlank { "Website" },
                            message = message.orEmpty(),
                            defaultValue = defaultValue.orEmpty(),
                            result = result
                        )
                    )
                    return true
                }

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?
                ): Boolean {
                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                    val parentUrl = view?.url
                    val sitePopupsAllowed = isPopupsAllowedForOrigin(parentUrl)

                    // Block unsolicited non-user-gesture background ad popups unless explicitly allowed for this site.
                    // Always permit user-gesture popups and dialog windows (required for OAuth/SSO/OTP popups).
                    if (!isUserGesture && !isDialog && !sitePopupsAllowed) {
                        WebAuthDiagnostics.logPopupEvent(tabId, "blocked_unsolicited", parentUrl, isDialog, isUserGesture)
                        return false
                    }

                    val popupId = UUID.randomUUID().toString()
                    val popupWebView = createPopupWebView(
                        context = context,
                        popupId = popupId,
                        parentTabId = tabId,
                        parentUrl = parentUrl,
                        isIncognito = isIncognito,
                        isDesktopMode = isDesktopMode,
                        preferencesProvider = preferencesProvider,
                        callbacks = callbacks
                    )

                    WebAuthDiagnostics.logPopupEvent(tabId, "created", parentUrl, isDialog, isUserGesture)
                    callbacks.onPopupWindowOpened(
                        ActivePopupWindow(
                            id = popupId,
                            parentTabId = tabId,
                            webView = popupWebView,
                            url = "",
                            title = "Sign-In Window",
                            progress = 15,
                            isLoading = true
                        )
                    )

                    transport.webView = popupWebView
                    resultMsg.sendToTarget()
                    return true
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    if (filePathCallback == null) return false
                    return callbacks.onFileChooserRequested(filePathCallback, fileChooserParams)
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    if (request != null) {
                        callbacks.onPermissionRequest(tabId, request, isIncognito)
                    }
                }

                override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                    if (request != null) {
                        callbacks.onPermissionRequestCanceled(tabId, request)
                    }
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: GeolocationPermissions.Callback?
                ) {
                    callbacks.onGeolocationPermissionsShowPrompt(tabId, origin, callback, isIncognito)
                }

                override fun onGeolocationPermissionsHidePrompt() {
                    callbacks.onGeolocationPermissionsHidePrompt(tabId)
                }
            }

            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                callbacks.onDownloadRequested(
                    tabId = tabId,
                    url = url,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                    mimeType = mimeType,
                    isIncognito = isIncognito
                )
            }
        }
    }

    /**
     * Creates a child popup WebView connected via WebViewTransport so window.opener and
     * window.postMessage remain intact for popup-based logins, SSO, and OTP verification.
     */
    private fun createPopupWebView(
        context: Context,
        popupId: String,
        parentTabId: String,
        parentUrl: String?,
        isIncognito: Boolean,
        isDesktopMode: Boolean,
        preferencesProvider: () -> BrowserPreferences,
        callbacks: WebViewEventCallbacks
    ): WebView {
        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundColor(android.graphics.Color.parseColor("#111827"))

            PrivacyManager.applySecureWebViewSettings(
                webView = this,
                preferences = preferencesProvider(),
                isIncognito = isIncognito,
                isDesktopMode = isDesktopMode
            )

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val urlString = uri.toString()
                    val scheme = uri.scheme?.lowercase() ?: return true

                    if (WebAuthDetector.isAppOAuthCallbackUri(uri)) {
                        callbacks.onPopupWindowClosed(popupId)
                        callbacks.onOAuthCallbackRedirect(parentTabId, uri)
                        return true
                    }

                    if (scheme in allowedWebSchemes) {
                        if (request.isForMainFrame && WebAuthDetector.isGoogleOAuthOrSignInUrl(urlString)) {
                            WebAuthDiagnostics.logGoogleOAuthIntercept(parentTabId, urlString, parentUrl, fromPopup = true)
                            callbacks.onPopupWindowClosed(popupId)
                            callbacks.onGoogleOAuthDetected(
                                tabId = parentTabId,
                                oauthUrl = urlString,
                                parentUrl = parentUrl,
                                isFromPopup = true
                            )
                            return true
                        }
                        return false
                    }

                    if (scheme == "intent") {
                        val fallback = WebAuthDetector.extractSafeIntentFallbackUrl(urlString)
                        if (fallback != null) {
                            view?.loadUrl(fallback)
                            return true
                        }
                    }

                    WebAuthDiagnostics.logRedirectFailure(parentTabId, urlString, "Popup blocked unsupported scheme: $scheme")
                    return true
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (!url.isNullOrBlank()) {
                        // Also catch initial popup URLs that load directly without triggering shouldOverrideUrlLoading
                        if (WebAuthDetector.isGoogleOAuthOrSignInUrl(url)) {
                            view?.stopLoading()
                            WebAuthDiagnostics.logGoogleOAuthIntercept(parentTabId, url, parentUrl, fromPopup = true)
                            callbacks.onPopupWindowClosed(popupId)
                            callbacks.onGoogleOAuthDetected(
                                tabId = parentTabId,
                                oauthUrl = url,
                                parentUrl = parentUrl,
                                isFromPopup = true
                            )
                            return
                        }
                        callbacks.onPopupWindowUpdated(
                            popupId = popupId,
                            url = url,
                            title = null,
                            progress = 20,
                            isLoading = true
                        )
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (!isIncognito) {
                        PrivacyManager.flushCookies()
                    }
                    callbacks.onPopupWindowUpdated(
                        popupId = popupId,
                        url = url,
                        title = view?.title,
                        progress = 100,
                        isLoading = false
                    )
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        WebAuthDiagnostics.logAuthNavigationError(
                            parentTabId,
                            request.url?.toString(),
                            error?.errorCode ?: -1,
                            error?.description?.toString()
                        )
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onCloseWindow(window: WebView?) {
                    WebAuthDiagnostics.logPopupEvent(parentTabId, "closed_by_script", window?.url)
                    if (!isIncognito) {
                        PrivacyManager.flushCookies()
                    }
                    callbacks.onPopupWindowClosed(popupId)
                }

                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    callbacks.onPopupWindowUpdated(
                        popupId = popupId,
                        url = null,
                        title = null,
                        progress = newProgress,
                        isLoading = newProgress in 1..99
                    )
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        callbacks.onPopupWindowUpdated(
                            popupId = popupId,
                            url = null,
                            title = title,
                            progress = null,
                            isLoading = null
                        )
                    }
                }

                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if (consoleMessage != null) {
                        WebAuthDiagnostics.logConsoleMessage(parentTabId, consoleMessage)
                    }
                    return super.onConsoleMessage(consoleMessage)
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    if (filePathCallback == null) return false
                    return callbacks.onFileChooserRequested(filePathCallback, fileChooserParams)
                }

                override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    if (result == null) return false
                    callbacks.onJsDialogRequested(
                        PendingJsDialog.Alert(
                            originHost = OriginNormalizer.extractDisplayHost(url ?: view?.url.orEmpty()).ifBlank { "Website" },
                            message = message.orEmpty(),
                            result = result
                        )
                    )
                    return true
                }

                override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    if (result == null) return false
                    callbacks.onJsDialogRequested(
                        PendingJsDialog.Confirm(
                            originHost = OriginNormalizer.extractDisplayHost(url ?: view?.url.orEmpty()).ifBlank { "Website" },
                            message = message.orEmpty(),
                            result = result
                        )
                    )
                    return true
                }

                override fun onJsPrompt(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: JsPromptResult?
                ): Boolean {
                    if (result == null) return false
                    callbacks.onJsDialogRequested(
                        PendingJsDialog.Prompt(
                            originHost = OriginNormalizer.extractDisplayHost(url ?: view?.url.orEmpty()).ifBlank { "Website" },
                            message = message.orEmpty(),
                            defaultValue = defaultValue.orEmpty(),
                            result = result
                        )
                    )
                    return true
                }
            }
        }
    }

    fun capturePreviewBitmap(webView: WebView, targetWidth: Int = 360): Bitmap? {
        val width = webView.width
        val height = webView.height
        if (width <= 0 || height <= 0) return null
        return try {
            val scale = targetWidth.toFloat() / width.toFloat()
            val scaledHeight = (height * scale).toInt().coerceIn(200, 640)
            val bitmap = Bitmap.createBitmap(targetWidth, scaledHeight, Bitmap.Config.RGB_565)
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            webView.draw(canvas)
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    fun captureFullViewportBitmap(webView: WebView): Bitmap? {
        val width = webView.width
        val height = webView.height
        if (width <= 0 || height <= 0) return null
        return try {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            webView.draw(canvas)
            bitmap
        } catch (_: Exception) {
            null
        }
    }
}
