package com.example.ai.browsing

import android.net.Uri
import android.util.Log
import java.net.InetAddress
import java.net.URI
import java.util.Locale

/**
     * Strict SSRF and URL validation for VEYRA AI hybrid browsing.
     * Blocks loopback, private IP ranges, link-local metadata endpoints, and dangerous URI schemes.
     */
object UrlSecurityValidator {
    private const val TAG = "UrlSecurityValidator"
    private val ALLOWED_SCHEMES = setOf("https", "http")

    fun isSafeUrl(urlStr: String, allowLocalhostForTesting: Boolean = false): Boolean {
        val trimmed = urlStr.trim()
        if (trimmed.isEmpty() || trimmed.length > 4096) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme !in ALLOWED_SCHEMES) return false

        val host = uri.host?.lowercase(Locale.US) ?: return false
        if (host.isBlank() || host.any { it.isWhitespace() }) return false

        // Check explicit local/loopback/metadata hosts unless testing override is enabled
        if (!allowLocalhostForTesting) {
            if (isUnsafeHost(host)) {
                return false
            }
            // Resolve IP addresses to prevent DNS rebinding SSRF
            val isIpUnsafe = runCatching {
                val addresses = InetAddress.getAllByName(host)
                addresses.any { addr ->
                    isUnsafeIpAddress(addr)
                }
            }.getOrDefault(false)

            if (isIpUnsafe) {
                Log.w(TAG, "Blocked SSRF attempt targeting unsafe IP address for host: $host")
                return false
            }
        }
        return true
    }

    private fun isUnsafeHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return true
        if (host == "127.0.0.1" || host == "::1" || host == "0.0.0.0") return true
        if (host == "169.254.169.254" || host == "metadata.google.internal") return true
        return false
    }

    fun isUnsafeIpAddress(addr: InetAddress): Boolean {
        if (addr.isLoopbackAddress || addr.isAnyLocalAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress) {
            // Allow public site-local check only if explicitly not private, but standard RFC1918 / loopback / link-local are blocked
            if (addr.isLoopbackAddress || addr.isAnyLocalAddress || addr.isLinkLocalAddress) {
                return true
            }
            val bytes = addr.address
            if (bytes.size == 4) {
                val b0 = bytes[0].toInt() and 0xFF
                val b1 = bytes[1].toInt() and 0xFF
                // 10.0.0.0/8
                if (b0 == 10) return true
                // 172.16.0.0/12
                if (b0 == 172 && b1 in 16..31) return true
                // 192.168.0.0/16
                if (b0 == 192 && b1 == 168) return true
                // 169.254.0.0/16 (Link-local / AWS metadata)
                if (b0 == 169 && b1 == 254) return true
                // 100.64.0.0/10 (Carrier-grade NAT)
                if (b0 == 100 && b1 in 64..127) return true
                // 127.0.0.0/8 (Loopback)
                if (b0 == 127) return true
            } else if (bytes.size == 16) {
                // IPv6 loopback / unique local / link local
                if (addr.isLoopbackAddress || addr.isLinkLocalAddress) return true
                // fc00::/7 (Unique Local Address)
                val b0 = bytes[0].toInt() and 0xFF
                if ((b0 and 0xFE) == 0xFC) return true
            }
        }
        return false
    }
}
