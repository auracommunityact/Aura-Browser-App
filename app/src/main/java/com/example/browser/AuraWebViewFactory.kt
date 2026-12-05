package com.example.browser

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.notifications.WebsiteNotificationManager
import com.example.privacy.PrivacyManager
import com.example.settings.BrowserPreferences
import com.example.tabs.PendingSslError
import com.example.tabs.WebErrorState

interface WebViewEventCallbacks {
    fun onPageStarted(tabId: String, url: String)
    fun onPageFinished(tabId: String, url: String, title: String, canGoBack: Boolean, canGoForward: Boolean, preview: Bitmap?)
    fun onProgressChanged(tabId: String, progress: Int)
    fun onTitleReceived(tabId: String, title: String)
    fun onFaviconReceived(tabId: String, icon: Bitmap?)
    fun onNetworkError(tabId: String, error: WebErrorState)
    fun onSslError(tabId: String, sslError: PendingSslError)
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
        preferences: BrowserPreferences,
        callbacks: WebViewEventCallbacks
    ): WebView {
        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(android.graphics.Color.parseColor("#111827"))
            PrivacyManager.applySecureWebViewSettings(
                webView = this,
                preferences = preferences,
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
                    val scheme = uri.scheme?.lowercase() ?: return true

                    if (scheme in allowedWebSchemes) {
                        if (preferences.httpsOnly && scheme == "http" && request.isForMainFrame) {
                            val upgraded = uri.buildUpon().scheme("https").build().toString()
                            view?.loadUrl(upgraded)
                            return true
                        }
                        return false
                    }

                    if (scheme in externalIntentSchemes) {
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        } catch (_: Exception) {
                        }
                        return true
                    }

                    // Block unsafe or arbitrary schemes such as javascript:, file:, content:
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
                    if (request?.isForMainFrame == true) {
                        callbacks.onNetworkError(
                            tabId,
                            WebErrorState(
                                errorCode = error?.errorCode ?: -1,
                                description = error?.description?.toString()
                                    ?: "Unable to load this webpage.",
                                failingUrl = request.url?.toString().orEmpty()
                            )
                        )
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
                    callbacks.onSslError(
                        tabId,
                        PendingSslError(
                            url = error?.url ?: view?.url.orEmpty(),
                            errorSummary = summary,
                            handler = handler
                        )
                    )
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
