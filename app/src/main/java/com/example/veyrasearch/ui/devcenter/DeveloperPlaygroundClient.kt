package com.example.veyrasearch.ui.devcenter

import com.example.ai.browsing.SafeHttpClient
import com.example.ai.browsing.UrlSecurityValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Live OkHttp client for the VEYRA API Playground.
 *
 * Security design:
 * - Sends API keys strictly in request headers (never in URL query parameters).
 * - Never logs API keys, Authorization headers, or secrets.
 * - Uses SafeHttpClient + UrlSecurityValidator to enforce HTTPS and block unsafe hosts.
 */
class DeveloperPlaygroundClient(
    private val allowLocalhostForTesting: Boolean = false,
    private val httpClient: OkHttpClient = SafeHttpClient.buildClient(allowLocalhostForTesting)
) {
    suspend fun execute(
        config: PlaygroundRequestConfig,
        inMemoryApiKey: String
    ): PlaygroundResponseState = withContext(Dispatchers.IO) {
        val url = config.buildSafeUrl()
        if (!UrlSecurityValidator.isSafeUrl(url, allowLocalhostForTesting)) {
            return@withContext PlaygroundResponseState(
                isLoading = false,
                isError = true,
                errorSummary = "Target URL rejected by HTTPS safety policy."
            )
        }

        val reqBuilder = Request.Builder()
            .url(url)
            .header(
                "Accept",
                if (config.endpoint.isXml) "application/opensearchdescription+xml, application/xml, text/xml"
                else "application/json"
            )
            .get()

        val cleanKey = inMemoryApiKey.trim()
        if (config.endpoint.requiresApiKey && cleanKey.isNotEmpty()) {
            reqBuilder.header(
                config.authScheme.headerName,
                config.authScheme.formatHeaderValue(cleanKey)
            )
        }

        config.sanitizedCustomHeaders().forEach { (k, v) ->
            reqBuilder.header(k, v)
        }

        val startNanos = System.nanoTime()
        try {
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                val rawBody = response.body?.string().orEmpty()
                val bytes = rawBody.toByteArray(Charsets.UTF_8).size
                val contentType = response.header("Content-Type") ?: ""
                val rateHeaders = PlaygroundRateLimitHeaders(
                    limitMinute = response.header("X-RateLimit-Limit-Minute"),
                    remainingMinute = response.header("X-RateLimit-Remaining-Minute"),
                    limitDay = response.header("X-RateLimit-Limit-Day"),
                    remainingDay = response.header("X-RateLimit-Remaining-Day"),
                    resetEpochSec = response.header("X-RateLimit-Reset"),
                    retryAfterSec = response.header("Retry-After")
                )

                val trimmed = rawBody.trim()
                val parsedJsonPretty = when {
                    trimmed.startsWith("{") -> runCatching { JSONObject(trimmed).toString(2) }.getOrNull()
                    trimmed.startsWith("[") -> runCatching { JSONArray(trimmed).toString(2) }.getOrNull()
                    else -> null
                }
                val isJson = parsedJsonPretty != null
                val errorSummary = if (!response.isSuccessful) {
                    runCatching {
                        val obj = JSONObject(trimmed)
                        val code = obj.optString("code")
                        val msg = obj.optString("error")
                        listOf(code, msg).filter { it.isNotBlank() }.joinToString(" — ").ifBlank { null }
                    }.getOrNull() ?: "HTTP ${response.code} ${response.message}"
                } else null

                PlaygroundResponseState(
                    isLoading = false,
                    statusCode = response.code,
                    statusMessage = response.message.ifBlank { defaultStatusText(response.code) },
                    latencyMs = elapsedMs,
                    sizeBytes = bytes,
                    contentType = contentType,
                    bodyPretty = parsedJsonPretty ?: rawBody,
                    bodyCompact = trimmed,
                    isJson = isJson,
                    isError = !response.isSuccessful,
                    errorSummary = errorSummary,
                    rateLimitHeaders = rateHeaders
                )
            }
        } catch (e: Exception) {
            val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
            PlaygroundResponseState(
                isLoading = false,
                latencyMs = elapsedMs,
                isError = true,
                errorSummary = e.message?.take(140) ?: "Network request failed. Check connectivity and try again."
            )
        }
    }

    private fun defaultStatusText(code: Int): String = when (code) {
        200 -> "OK"
        201 -> "Created"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        409 -> "Conflict"
        429 -> "Too Many Requests"
        500 -> "Internal Server Error"
        else -> ""
    }
}
