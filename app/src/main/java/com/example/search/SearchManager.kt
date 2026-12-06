package com.example.search

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import com.example.browser.WebAuthDiagnostics

sealed interface SearchResolutionResult {
    data object Empty : SearchResolutionResult
    data class Invalid(val userMessage: String) : SearchResolutionResult
    data class Resolved(
        val targetUrl: String,
        val normalizedInput: String,
        val isDirectUrl: Boolean,
        val engineName: String
    ) : SearchResolutionResult
}

/**
 * Centralized, crash-safe search query resolver and submission coordinator for VEYRA Browser.
 *
 * Uses Android's [Uri.Builder] and [Uri.Builder.appendQueryParameter] for all search query
 * encoding (English, Hindi, Hinglish, Unicode, spaces, symbols) and never concatenates
 * raw user input directly into URLs.
 */
class SearchSubmissionGuard(
    private val duplicateWindowMs: Long = 350L,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private var lastNormalizedQuery: String? = null
    private var lastSubmissionTimeMs: Long = 0L
    private var inFlight: Boolean = false

    @Synchronized
    fun tryAcquire(rawInput: String): Boolean {
        val normalized = rawInput.trim()
        if (normalized.isEmpty()) return false
        val now = nowProvider()
        if (inFlight) return false
        if (normalized == lastNormalizedQuery && (now - lastSubmissionTimeMs) < duplicateWindowMs) {
            return false
        }
        inFlight = true
        lastNormalizedQuery = normalized
        lastSubmissionTimeMs = now
        return true
    }

    @Synchronized
    fun release() {
        inFlight = false
    }

    @Synchronized
    fun reset() {
        inFlight = false
        lastNormalizedQuery = null
        lastSubmissionTimeMs = 0L
    }
}

object SearchManager {

    private const val TAG = "VeyraSearchManager"
    const val MAX_QUERY_LENGTH = 2048
    private val blockedSchemes = setOf("javascript", "file", "content", "data", "vbscript", "blob")

    /**
     * Resolves user input from the Home search bar or browser address bar into a safe,
     * properly encoded HTTPS/HTTP navigation target using [Uri.Builder].
     */
    fun resolveSearchOrUrl(
        rawInput: String?,
        engine: SearchEngineType = SearchEngineType.GOOGLE,
        preferHttps: Boolean = true
    ): SearchResolutionResult = resolveSearchOrUrl(rawInput, engine.config, preferHttps)

    fun resolveSearchOrUrl(
        rawInput: String?,
        engineConfig: SearchEngineConfig,
        preferHttps: Boolean = true
    ): SearchResolutionResult {
        val trimmed = rawInput
            ?.replace('\n', ' ')
            ?.replace('\r', ' ')
            ?.trim()
            .orEmpty()

        if (trimmed.isEmpty()) {
            return SearchResolutionResult.Empty
        }

        val bounded = if (trimmed.length > MAX_QUERY_LENGTH) {
            trimmed.take(MAX_QUERY_LENGTH).trim()
        } else {
            trimmed
        }

        val lower = bounded.lowercase()
        val parsedScheme = runCatching { Uri.parse(bounded).scheme?.lowercase() }.getOrNull()

        // Route blocked/script schemes safely as plain search queries instead of executing them.
        if (parsedScheme != null && parsedScheme in blockedSchemes) {
            return SearchResolutionResult.Resolved(
                targetUrl = buildSearchUrl(bounded, engineConfig),
                normalizedInput = bounded,
                isDirectUrl = false,
                engineName = engineConfig.displayName
            )
        }

        // Explicit HTTPS URL
        if (lower.startsWith("https://")) {
            val validUri = validateExplicitHttpUri(bounded)
            if (validUri != null) {
                return SearchResolutionResult.Resolved(
                    targetUrl = validUri,
                    normalizedInput = bounded,
                    isDirectUrl = true,
                    engineName = engineConfig.displayName
                )
            }
        }

        // Explicit HTTP URL (respect HTTPS-Only except localhost/loopback)
        if (lower.startsWith("http://")) {
            val validUri = validateExplicitHttpUri(bounded)
            if (validUri != null) {
                val host = runCatching { Uri.parse(validUri).host }.getOrNull()
                val isLocal = host.equals("localhost", ignoreCase = true) ||
                    host == "127.0.0.1" ||
                    host == "::1"
                val finalUrl = if (preferHttps && !isLocal) {
                    "https://" + validUri.substringAfter("://")
                } else {
                    validUri
                }
                return SearchResolutionResult.Resolved(
                    targetUrl = finalUrl,
                    normalizedInput = bounded,
                    isDirectUrl = true,
                    engineName = engineConfig.displayName
                )
            }
        }

        // Bare domain / localhost / IPv4 without whitespace
        if (!bounded.any { it.isWhitespace() } && SearchUrlResolver.isLikelyUrl(bounded)) {
            val isLocal = bounded.startsWith("localhost", ignoreCase = true) ||
                bounded.startsWith("127.0.0.1")
            val scheme = if (isLocal) "http" else "https"
            val candidate = "$scheme://$bounded"
            val validUri = validateExplicitHttpUri(candidate)
            if (validUri != null) {
                return SearchResolutionResult.Resolved(
                    targetUrl = validUri,
                    normalizedInput = bounded,
                    isDirectUrl = true,
                    engineName = engineConfig.displayName
                )
            }
        }

        // Standard text query (English, Hindi, Hinglish, Unicode, spaces, special characters)
        return try {
            val url = buildSearchUrl(bounded, engineConfig)
            SearchResolutionResult.Resolved(
                targetUrl = url,
                normalizedInput = bounded,
                isDirectUrl = false,
                engineName = engineConfig.displayName
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to build search URL", e)
            WebAuthDiagnostics.logAuthError("SearchManager", "Search URL construction failed: ${e.javaClass.simpleName}")
            SearchResolutionResult.Invalid("Unable to build a valid search link for that query.")
        }
    }

    /**
     * Constructs a properly UTF-8 percent-encoded search URL using [Uri.Builder] and
     * [Uri.Builder.appendQueryParameter]. Never uses raw string concatenation.
     */
    fun buildSearchUrl(
        query: String,
        engine: SearchEngineType = SearchEngineType.GOOGLE
    ): String = buildSearchUrl(query, engine.config)

    fun buildSearchUrl(
        query: String,
        engineConfig: SearchEngineConfig
    ): String {
        val normalized = query
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
            .take(MAX_QUERY_LENGTH)

        val builder = Uri.Builder()
            .scheme(engineConfig.scheme)
            .authority(engineConfig.authority)

        if (engineConfig.pathSegments.isEmpty()) {
            builder.path("/")
        } else {
            engineConfig.pathSegments.forEach { segment ->
                builder.appendPath(segment)
            }
        }

        builder.appendQueryParameter(engineConfig.queryParameter, normalized)
        return builder.build().toString()
    }

    fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(network) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Exception) {
            Log.w(TAG, "Connectivity check unavailable: ${e.javaClass.simpleName}")
            true
        }
    }

    private fun validateExplicitHttpUri(candidate: String): String? {
        return try {
            val parsed = Uri.parse(candidate)
            val scheme = parsed.scheme?.lowercase()
            val host = parsed.host
            if ((scheme == "http" || scheme == "https") && !host.isNullOrBlank() && !host.any { it.isWhitespace() }) {
                parsed.toString()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }
}
