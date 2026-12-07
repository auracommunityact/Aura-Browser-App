package com.example.adblock

import java.net.URI
import java.util.Locale

/**
 * Strictly validates and normalizes user-supplied Private DNS hostnames, DoH URLs,
 * and allowlist website domains.
 *
 * Security invariants:
 * - Enforces HTTPS-only DNS-over-HTTPS (DoH) endpoints; rejects http://, file://, etc.
 * - Rejects embedded credentials, control characters, and loopback/private/link-local addresses.
 * - Redacts sensitive custom DoH path tokens when formatting logs or diagnostics.
 */
object PrivateDnsValidator {

    private val HOST_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    /**
     * Validates either a DNS provider hostname (e.g. `dns.adguard-dns.com`)
     * or a full HTTPS DoH endpoint URL (e.g. `https://dns.nextdns.io/abc123`).
     */
    fun validateProviderInput(rawInput: String): DnsValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return DnsValidationResult.Invalid("Enter a Private DNS hostname or HTTPS DoH URL.")
        }
        if (trimmed.length > 255) {
            return DnsValidationResult.Invalid("Provider address is too long.")
        }
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) {
            return DnsValidationResult.Invalid("Provider hostname cannot contain spaces or control characters.")
        }

        val hasScheme = trimmed.contains("://")
        val candidateUrl = if (hasScheme) {
            trimmed
        } else {
            val cleanHostPath = trimmed.trimEnd('/')
            if (cleanHostPath.contains("/")) {
                "https://$cleanHostPath"
            } else {
                "https://$cleanHostPath/dns-query"
            }
        }

        val parsed = runCatching { URI(candidateUrl) }.getOrNull()
            ?: return DnsValidationResult.Invalid("Invalid DNS provider format.")

        val scheme = parsed.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme != "https") {
            return DnsValidationResult.Invalid("Only secure HTTPS (DoH) DNS providers are allowed.")
        }

        if (!parsed.rawUserInfo.isNullOrEmpty()) {
            return DnsValidationResult.Invalid("Embedded credentials are not allowed in DNS endpoints.")
        }

        if (parsed.port != -1 && parsed.port != 443) {
            return DnsValidationResult.Invalid("Custom non-443 DNS ports are not supported for DoH.")
        }

        val host = parsed.host?.lowercase(Locale.US)?.trimEnd('.').orEmpty()
        if (host.isEmpty()) {
            return DnsValidationResult.Invalid("Enter a valid DNS provider hostname.")
        }

        if (isDisallowedHost(host)) {
            return DnsValidationResult.Invalid("Local, loopback, or private network addresses cannot be used.")
        }

        if (!isValidFqdn(host)) {
            return DnsValidationResult.Invalid("Enter a valid domain hostname such as dns.adguard-dns.com.")
        }

        val normalizedPath = parsed.rawPath.orEmpty().ifBlank { "/dns-query" }
        if (normalizedPath.contains("..")) {
            return DnsValidationResult.Invalid("Invalid path in DoH endpoint.")
        }

        // Preserve any custom path (e.g. /p2 for Control D or /profileId for NextDNS) without fragments
        val querySuffix = parsed.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
        val finalDohUrl = "https://$host$normalizedPath$querySuffix"

        return DnsValidationResult.Valid(
            hostname = host,
            dohUrl = finalDohUrl
        )
    }

    /**
     * Normalizes a user-entered website or full URL into a canonical lowercase domain
     * suitable for allowlist matching (e.g. `https://www.Example.com/news` -> `example.com`).
     */
    fun normalizeAllowlistDomain(rawInput: String): String? {
        val trimmed = rawInput.trim().lowercase(Locale.US)
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.code < 0x20 }) {
            return null
        }

        val host = if (trimmed.contains("://")) {
            runCatching { URI(trimmed).host }.getOrNull()
        } else {
            val withoutPath = trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
            withoutPath.substringBefore(':')
        }?.lowercase(Locale.US)?.trimEnd('.') ?: return null

        val stripped = host.removePrefix("www.")
        if (stripped.isEmpty()) return null
        if (!isValidFqdn(stripped)) return null
        return stripped
    }

    /**
     * Extracts canonical lowercase host from an HTTP/HTTPS URL.
     */
    fun extractHostFromUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val trimmed = rawUrl.trim()
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        return parsed.host?.lowercase(Locale.US)?.trimEnd('.')?.takeIf { it.isNotBlank() }
    }

    /**
     * Strips path tokens and queries from a DoH endpoint so custom provider IDs are never logged.
     */
    fun redactEndpointForLogging(dohUrl: String?): String {
        if (dohUrl.isNullOrBlank()) return "none"
        val host = runCatching { URI(dohUrl).host }.getOrNull()
        return if (!host.isNullOrBlank()) "https://$host/***" else "redacted"
    }

    internal fun isValidFqdn(host: String): Boolean {
        if (host.length > 253 || !host.contains('.')) return false
        val labels = host.split('.')
        if (labels.size < 2) return false
        val tld = labels.last()
        if (tld.length < 2 || tld.all { it.isDigit() }) return false
        return labels.all { label -> HOST_LABEL_REGEX.matches(label) }
    }

    internal fun isDisallowedHost(host: String): Boolean {
        val lower = host.lowercase(Locale.US).trim('[', ']')
        if (lower == "localhost" || lower.endsWith(".localhost") || lower.endsWith(".local")) {
            return true
        }
        // Block raw IPv6 literals (especially ::1, fe80::, fc00::/fd00::)
        if (lower.contains(':')) return true

        val ipv4 = IPV4_REGEX.matchEntire(lower)
        if (ipv4 != null) {
            val a = ipv4.groupValues[1].toIntOrNull() ?: return true
            val b = ipv4.groupValues[2].toIntOrNull() ?: return true
            val c = ipv4.groupValues[3].toIntOrNull() ?: return true
            val d = ipv4.groupValues[4].toIntOrNull() ?: return true
            if (a !in 0..255 || b !in 0..255 || c !in 0..255 || d !in 0..255) return true
            // Reject all raw IPv4 literals for DoH hostnames (TLS certificate hostname validation & SSRF safety)
            return true
        }
        return false
    }
}
