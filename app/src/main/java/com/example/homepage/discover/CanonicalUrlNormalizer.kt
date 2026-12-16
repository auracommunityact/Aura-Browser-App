package com.example.homepage.discover

import java.net.URI
import java.util.Locale

/**
 * Normalizes article URLs into canonical keys for reliable deduplication across syndication feeds,
 * and computes normalized headline fingerprints to catch mirrored/re-syndicated duplicates.
 */
object CanonicalUrlNormalizer {

    private val trackingParams = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "utm_id",
        "fbclid", "gclid", "dclid", "msclkid", "mc_cid", "mc_eid",
        "ref", "ref_src", "ref_url", "ocid", "ns_mchannel", "ns_source", "ns_campaign",
        "at_medium", "at_campaign", "at_custom1", "at_custom2", "taid", "src", "source",
        "igshid", "s", "si", "ved", "usg"
    )

    private val nonWordRegex = Regex("""[^\p{L}\p{N}\s]""")
    private val multiSpaceRegex = Regex("""\s+""")

    fun normalize(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val uri = URI(trimmed)
            val rawScheme = uri.scheme?.lowercase(Locale.US) ?: return null
            if (rawScheme != "http" && rawScheme != "https") return null
            val rawHost = uri.host?.lowercase(Locale.US)?.removePrefix("www.")?.removePrefix("m.")
                ?: return null
            if (rawHost.isBlank()) return null

            val normalizedPath = (uri.rawPath ?: "")
                .replace(Regex("/+"), "/")
                .trimEnd('/')

            val filteredQuery = uri.rawQuery
                ?.split('&')
                ?.mapNotNull { pair ->
                    val idx = pair.indexOf('=')
                    val key = (if (idx >= 0) pair.substring(0, idx) else pair).lowercase(Locale.US)
                    if (key.isBlank() || key in trackingParams || key.startsWith("utm_")) {
                        null
                    } else {
                        pair
                    }
                }
                ?.sorted()
                ?.joinToString("&")
                ?.takeIf { it.isNotEmpty() }

            buildString {
                append("https://")
                append(rawHost)
                if (normalizedPath.isNotEmpty()) {
                    append(normalizedPath)
                }
                if (filteredQuery != null) {
                    append('?')
                    append(filteredQuery)
                }
            }
        }.getOrNull()
    }

    fun extractDomain(rawUrl: String): String {
        return runCatching {
            URI(rawUrl.trim()).host?.lowercase(Locale.US)?.removePrefix("www.").orEmpty()
        }.getOrDefault("")
    }

    fun computeTitleFingerprint(title: String): String {
        val cleaned = nonWordRegex.replace(title.lowercase(Locale.US), " ")
        val tokens = multiSpaceRegex.split(cleaned.trim())
            .filter { it.length >= 2 }
            .take(12)
        return tokens.joinToString("_")
    }
}
