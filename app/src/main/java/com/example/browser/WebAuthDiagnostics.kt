package com.example.browser

import android.net.Uri
import android.util.Log
import android.webkit.ConsoleMessage

data class DiagnosticEvent(
    val timestampMs: Long,
    val category: String,
    val message: String
)

/**
 * Redacted structured diagnostics for GeckoView/browser authentication, console, cookie, redirect, and popup events.
 *
 * SECURITY INVARIANT:
 * - Never logs passwords, OAuth access/id/refresh tokens, authorization codes, state secrets, OTPs, or cookies.
 * - All URLs are stripped to scheme://host/path with query strings and fragments redacted.
 */
object WebAuthDiagnostics {

    private const val TAG = "VeyraWebAuth"
    private const val MAX_EVENTS = 40
    private val recentEvents = ArrayDeque<DiagnosticEvent>(MAX_EVENTS)

    private val sensitivePattern = Regex(
        pattern = "(?i)(access_token|id_token|refresh_token|authorization|bearer|password|passwd|pwd|secret|code|state|cookie|set-cookie|session|token|otp|totp|verification_code|backup_code|recovery_code|passcode|pin|challenge|clientdatajson|attestationobject|authenticatordata|credential|passkey|assertion|signature|private_key|fido2_credential_extra|apikey|api_key|jwt)\\s*([=:]\\s*)?[^\\s&,;\"']+",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private fun recordEvent(category: String, message: String) {
        synchronized(recentEvents) {
            if (recentEvents.size >= MAX_EVENTS) {
                recentEvents.removeFirst()
            }
            recentEvents.addLast(
                DiagnosticEvent(
                    timestampMs = System.currentTimeMillis(),
                    category = category,
                    message = message
                )
            )
        }
    }

    fun getRecentEvents(): List<DiagnosticEvent> {
        return synchronized(recentEvents) { recentEvents.toList() }
    }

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
        val msg = "code=$errorCode url=${sanitizeUrl(rawUrl)} desc=${sanitizeText(description)}"
        recordEvent("AuthNavError", msg)
        Log.w(TAG, "[AuthNavError] tab=$tabId $msg")
    }

    fun logHttpAuthError(tabId: String, rawUrl: String?, statusCode: Int, reason: String?) {
        val msg = "status=$statusCode url=${sanitizeUrl(rawUrl)} reason=${sanitizeText(reason)}"
        recordEvent("HttpError", msg)
        Log.w(TAG, "[HttpError] tab=$tabId $msg")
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
            recordEvent("JSConsoleError", "$safeSrc:$line $safeMsg")
            Log.e(TAG, "[JSConsoleError] tab=$tabId src=$safeSrc:$line msg=$safeMsg")
        } else {
            Log.w(TAG, "[JSConsoleWarn] tab=$tabId src=$safeSrc:$line msg=$safeMsg")
        }
    }

    fun logCookieIssue(contextMessage: String, rawUrl: String? = null) {
        val msg = "${sanitizeText(contextMessage)} (${sanitizeUrl(rawUrl)})"
        recordEvent("CookieIssue", msg)
        Log.w(TAG, "[CookieIssue] $msg")
    }

    fun logRedirectFailure(tabId: String, rawUrl: String?, reason: String) {
        val msg = "url=${sanitizeUrl(rawUrl)} reason=${sanitizeText(reason)}"
        recordEvent("RedirectFailure", msg)
        Log.w(TAG, "[RedirectFailure] tab=$tabId $msg")
    }

    fun logPopupEvent(tabId: String, status: String, rawUrl: String? = null, isDialog: Boolean = false, isUserGesture: Boolean = false) {
        val msg = "status=$status dialog=$isDialog gesture=$isUserGesture url=${sanitizeUrl(rawUrl)}"
        recordEvent("Popup", msg)
        Log.i(TAG, "[Popup] tab=$tabId $msg")
    }

    fun logGoogleOAuthIntercept(tabId: String, oauthUrl: String?, parentUrl: String?, fromPopup: Boolean) {
        val msg = "fromPopup=$fromPopup oauth=${sanitizeUrl(oauthUrl)}"
        recordEvent("GoogleOAuth", msg)
        Log.i(TAG, "[GoogleOAuth] tab=$tabId $msg parent=${sanitizeUrl(parentUrl)}")
    }

    fun logAuthEvent(category: String, message: String, url: String? = null) {
        val safe = "${sanitizeText(message)} (${sanitizeUrl(url)})"
        recordEvent(category, safe)
        Log.i(TAG, "[$category] $safe")
    }

    fun logAuthError(category: String, message: String, url: String? = null) {
        val safe = "${sanitizeText(message)} (${sanitizeUrl(url)})"
        recordEvent(category, safe)
        Log.w(TAG, "[$category] error=$safe")
    }
}
