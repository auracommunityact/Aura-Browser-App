package com.example.browser

import android.net.Uri
import android.util.Log
import android.webkit.ConsoleMessage

/**
 * Redacted structured diagnostics for WebView authentication, console, cookie, redirect, and popup events.
 *
 * SECURITY INVARIANT:
 * - Never logs passwords, OAuth access/id/refresh tokens, authorization codes, state secrets, OTPs, or cookies.
 * - All URLs are stripped to scheme://host/path with query strings and fragments redacted.
 */
object WebAuthDiagnostics {

    private const val TAG = "AuraWebAuth"

    private val sensitivePattern = Regex(
        pattern = "(?i)(access_token|id_token|refresh_token|authorization|bearer|password|passwd|pwd|secret|code|state|cookie|set-cookie|session|token|otp|apikey|api_key|jwt)\\s*([=:]\\s*)?[^\\s&,;\"']+",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun sanitizeUrl(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return "<empty>"
        return try {
            val uri = Uri.parse(rawUrl)
            val scheme = uri.scheme?.lowercase() ?: "unknown"
            val host = uri.host ?: "unknown-host"
            val portSuffix = if (uri.port != -1) ":${uri.port}" else ""
            val path = uri.path.orEmpty().take(120)
            val queryRedacted = if (!uri.encodedQuery.isNullOrBlank()) "?[REDACTED]" else ""
            "$scheme://$host$portSuffix$path$queryRedacted"
        } catch (_: Exception) {
            "<malformed-url>"
        }
    }

    fun sanitizeText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.take(300)
        return sensitivePattern.replace(trimmed) { match ->
            val key = match.groupValues[1]
            "$key=[REDACTED]"
        }
    }

    fun logAuthNavigationError(tabId: String, rawUrl: String?, errorCode: Int, description: String?) {
        Log.w(
            TAG,
            "[AuthNavError] tab=$tabId code=$errorCode url=${sanitizeUrl(rawUrl)} desc=${sanitizeText(description)}"
        )
    }

    fun logHttpAuthError(tabId: String, rawUrl: String?, statusCode: Int, reason: String?) {
        Log.w(
            TAG,
            "[HttpError] tab=$tabId status=$statusCode url=${sanitizeUrl(rawUrl)} reason=${sanitizeText(reason)}"
        )
    }

    fun logConsoleMessage(tabId: String, message: ConsoleMessage) {
        val level = message.messageLevel()
        if (level != ConsoleMessage.MessageLevel.ERROR && level != ConsoleMessage.MessageLevel.WARNING) {
            return
        }
        val safeMsg = sanitizeText(message.message())
        val safeSrc = sanitizeUrl(message.sourceId())
        val line = message.lineNumber()
        if (level == ConsoleMessage.MessageLevel.ERROR) {
            Log.e(TAG, "[JSConsoleError] tab=$tabId src=$safeSrc:$line msg=$safeMsg")
        } else {
            Log.w(TAG, "[JSConsoleWarn] tab=$tabId src=$safeSrc:$line msg=$safeMsg")
        }
    }

    fun logCookieIssue(contextMessage: String, rawUrl: String? = null) {
        Log.w(TAG, "[CookieIssue] msg=${sanitizeText(contextMessage)} url=${sanitizeUrl(rawUrl)}")
    }

    fun logRedirectFailure(tabId: String, rawUrl: String?, reason: String) {
        Log.w(TAG, "[RedirectFailure] tab=$tabId url=${sanitizeUrl(rawUrl)} reason=${sanitizeText(reason)}")
    }

    fun logPopupEvent(tabId: String, status: String, rawUrl: String? = null, isDialog: Boolean = false, isUserGesture: Boolean = false) {
        Log.i(
            TAG,
            "[Popup] tab=$tabId status=$status dialog=$isDialog gesture=$isUserGesture url=${sanitizeUrl(rawUrl)}"
        )
    }

    fun logGoogleOAuthIntercept(tabId: String, oauthUrl: String?, parentUrl: String?, fromPopup: Boolean) {
        Log.i(
            TAG,
            "[GoogleOAuth] tab=$tabId fromPopup=$fromPopup oauth=${sanitizeUrl(oauthUrl)} parent=${sanitizeUrl(parentUrl)}"
        )
    }

    fun logAuthEvent(category: String, message: String, url: String? = null) {
        Log.i(
            TAG,
            "[$category] msg=${sanitizeText(message)} url=${sanitizeUrl(url)}"
        )
    }

    fun logAuthError(category: String, message: String, url: String? = null) {
        Log.w(
            TAG,
            "[$category] error=${sanitizeText(message)} url=${sanitizeUrl(url)}"
        )
    }
}
