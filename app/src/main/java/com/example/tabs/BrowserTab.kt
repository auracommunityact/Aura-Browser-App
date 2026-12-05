package com.example.tabs

import android.graphics.Bitmap
import android.webkit.SslErrorHandler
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
