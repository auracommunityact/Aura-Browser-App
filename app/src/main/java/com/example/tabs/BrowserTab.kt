package com.example.tabs

import android.graphics.Bitmap
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.SslErrorHandler
import android.webkit.WebView
import java.util.UUID

data class WebErrorState(
    val errorCode: Int,
    val description: String,
    val failingUrl: String
)

data class PendingSslError(
    val url: String,
    val errorSummary: String,
    val handler: SslErrorHandler
)

data class PendingGoogleOAuthPrompt(
    val id: String = UUID.randomUUID().toString(),
    val tabId: String,
    val oauthUrl: String,
    val parentUrl: String?,
    val preferredSiteUrl: String,
    val siteDisplayHost: String,
    val isYouTube: Boolean,
    val isFromPopup: Boolean
)

data class ActivePopupWindow(
    val id: String = UUID.randomUUID().toString(),
    val parentTabId: String,
    val webView: WebView,
    val url: String = "",
    val title: String = "Sign-In Window",
    val progress: Int = 15,
    val isLoading: Boolean = true
)

sealed class PendingJsDialog {
    abstract val id: String
    abstract val originHost: String
    abstract val message: String

    data class Alert(
        override val id: String = UUID.randomUUID().toString(),
        override val originHost: String,
        override val message: String,
        val result: JsResult
    ) : PendingJsDialog()

    data class Confirm(
        override val id: String = UUID.randomUUID().toString(),
        override val originHost: String,
        override val message: String,
        val result: JsResult
    ) : PendingJsDialog()

    data class Prompt(
        override val id: String = UUID.randomUUID().toString(),
        override val originHost: String,
        override val message: String,
        val defaultValue: String,
        val result: JsPromptResult
    ) : PendingJsDialog()
}

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = "",
    val title: String = "New Tab",
    val isIncognito: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isHomePage: Boolean = true,
    val favicon: Bitmap? = null,
    val previewBitmap: Bitmap? = null,
    val errorState: WebErrorState? = null,
    val pendingSslError: PendingSslError? = null,
    val lastUpdatedAt: Long = System.currentTimeMillis()
)
