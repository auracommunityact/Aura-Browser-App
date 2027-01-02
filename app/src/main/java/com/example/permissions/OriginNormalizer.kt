package com.example.permissions

import java.net.URI
import java.util.Locale

object OriginNormalizer {

    private val allowedWebSchemes = setOf("http", "https")
    private val localLoopbackHosts = setOf("localhost", "127.0.0.1", "[::1]", "::1")

    /**
     * Normalizes a URL or origin string into an exact canonical origin:
     * `scheme://hostname` or `scheme://hostname:port` (when port is non-default).
     * Returns null for invalid, opaque, or non-http(s) inputs.
     */
    fun normalizeOrigin(rawUrlOrOrigin: String?): String? {
        if (rawUrlOrOrigin.isNullOrBlank()) return null
        return try {
            val uri = URI(rawUrlOrOrigin.trim())
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            if (scheme !in allowedWebSchemes) return null
            val rawHost = uri.host?.lowercase(Locale.US)?.trimEnd('.')?.takeIf { it.isNotBlank() } ?: return null
            val port = uri.port
            val isDefaultPort = (scheme == "https" && port == 443) || (scheme == "http" && port == 80) || port == -1
            if (isDefaultPort) {
                "$scheme://$rawHost"
            } else {
                "$scheme://$rawHost:$port"
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts the exact hostname (and optional non-default port) for UI display.
     */
    fun extractDisplayHost(rawUrlOrOrigin: String?): String {
        val normalized = normalizeOrigin(rawUrlOrOrigin) ?: return "Unknown website"
        return try {
            val uri = URI(normalized)
            val host = uri.host ?: return normalized
            val port = uri.port
            if (port != -1) "$host:$port" else host
        } catch (_: Exception) {
            normalized
        }
    }

    /**
     * Enforces W3C Secure Context rules for sensitive permissions:
     * Only HTTPS origins or local loopback origins are considered secure.
     */
    fun isSecureOrigin(rawUrlOrOrigin: String?): Boolean {
        val normalized = normalizeOrigin(rawUrlOrOrigin) ?: return false
        return try {
            val uri = URI(normalized)
            val scheme = uri.scheme?.lowercase(Locale.US)
            val host = uri.host?.lowercase(Locale.US)
            when {
                scheme == "https" && !host.isNullOrBlank() -> true
                scheme == "http" && host in localLoopbackHosts -> true
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Validates that a notification or click target URL is a safe http/https URL
     * and cannot trigger javascript:, file:, content:, data:, or intent: execution.
     */
    fun isSafeNavigationUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return try {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase(Locale.US)
            scheme in allowedWebSchemes && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Verifies strict exact-origin equality (scheme + hostname + port).
     */
    fun isSameOrigin(urlA: String?, urlB: String?): Boolean {
        val originA = normalizeOrigin(urlA) ?: return false
        val originB = normalizeOrigin(urlB) ?: return false
        return originA == originB
    }
}
