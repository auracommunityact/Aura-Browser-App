package com.example.favicons

import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

enum class FaviconSource {
    GECKO_MANIFEST,
    SITE_HTML,
    SITE_ROOT_ICO,
    FALLBACK_SERVICE,
    LOCAL_DISK_CACHE
}

/**
 * UI-ready favicon state strictly bound to a normalized [domainKey] so icons are never
 * reused across different websites.
 */
sealed class FaviconState {
    data object Loading : FaviconState()

    data class Available(
        val domainKey: String,
        val localFilePath: String?,
        val sourceUrl: String?,
        val source: FaviconSource,
        val updatedAt: Long = System.currentTimeMillis()
    ) : FaviconState()

    data object Unavailable : FaviconState()
}

/**
 * Pure domain normalization, GeckoView manifest icon parsing, HTML `<link rel="icon">`
 * extraction, and safe URL resolution helpers.
 */
object FaviconDomainKey {

    private val LINK_TAG_REGEX = Regex(
        pattern = "<link\\b[^>]*>",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val ATTR_REGEX = Regex(
        pattern = "([a-zA-Z0-9_-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val SIZE_REGEX = Regex("(\\d+)\\s*x\\s*(\\d+)", RegexOption.IGNORE_CASE)

    /**
     * Normalizes any HTTP(S) website URL to a strict domain key (e.g. "wikipedia.org",
     * "developer.mozilla.org", "news.ycombinator.com", "localhost:8080").
     *
     * Strips only the leading `www.` prefix while keeping all other subdomains distinct
     * so different websites never collide or share the wrong favicon.
     */
    fun normalize(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return null

        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return null

        val rawHost = uri.host?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (rawHost.isBlank() || rawHost.contains(' ')) return null
        if (!rawHost.contains('.') && rawHost != "localhost") return null

        val normalizedHost = rawHost.removePrefix("www.").ifBlank { rawHost }
        val port = uri.port
        val isDefaultPort = port <= 0 ||
            (scheme == "https" && port == 443) ||
            (scheme == "http" && port == 80)

        return if (isDefaultPort) normalizedHost else "$normalizedHost:$port"
    }

    /**
     * Extracts the raw lowercase host (preserving `www.` if present) for network requests.
     */
    fun extractRequestHost(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return null
        return uri.host?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
    }

    /**
     * Builds the canonical origin (scheme + host + optional non-default port) for a URL.
     */
    fun buildOrigin(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
        val port = uri.port
        val isDefaultPort = port <= 0 ||
            (scheme == "https" && port == 443) ||
            (scheme == "http" && port == 80)
        return if (isDefaultPort) "$scheme://$host" else "$scheme://$host:$port"
    }

    /**
     * Resolves an absolute, protocol-relative, or relative icon href safely against [baseUrl].
     * Only allows `http://` and `https://` targets.
     */
    fun resolveRelativeUrl(baseUrl: String, iconHref: String?): String? {
        val cleanHref = iconHref?.trim().orEmpty()
        if (cleanHref.isBlank()) return null
        val lower = cleanHref.lowercase(Locale.ROOT)
        if (lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("about:")) {
            return null
        }

        val normalizedBase = if (baseUrl.contains("://")) baseUrl.trim() else "https://${baseUrl.trim()}"
        return runCatching {
            val resolved = URL(URL(normalizedBase), cleanHref).toURI().normalize().toString()
            val scheme = URI(resolved).scheme?.lowercase(Locale.ROOT)
            if (scheme == "http" || scheme == "https") resolved else null
        }.getOrNull()
    }

    /**
     * Extracts the highest-quality raster icon URL from GeckoView's
     * `GeckoSession.ContentDelegate.onWebAppManifest(session, manifest)` payload.
     */
    fun extractBestIconFromWebAppManifest(manifest: JSONObject?, pageUrl: String): String? {
        if (manifest == null || pageUrl.isBlank()) return null
        val icons = manifest.optJSONArray("icons") ?: return null
        if (icons.length() == 0) return null

        data class Candidate(val url: String, val score: Int)

        val candidates = mutableListOf<Candidate>()
        for (i in 0 until icons.length()) {
            val obj = icons.optJSONObject(i) ?: continue
            val src = obj.optString("src").trim()
            if (src.isBlank()) continue
            val resolved = resolveRelativeUrl(pageUrl, src) ?: continue
            val mime = obj.optString("type").lowercase(Locale.ROOT)
            val sizesRaw = obj.optString("sizes")
            val purpose = obj.optString("purpose").lowercase(Locale.ROOT)

            // Android BitmapFactory cannot decode raw SVG without extra decoders
            if (mime.contains("svg") || resolved.substringBefore('?').endsWith(".svg", ignoreCase = true)) {
                continue
            }

            val sizeScore = parseBestDimension(sizesRaw)?.let { dim ->
                when {
                    dim in 64..192 -> 1000 - kotlin.math.abs(128 - dim)
                    dim in 32..63 -> 700 + dim
                    dim in 193..512 -> 800 - (dim - 192) / 4
                    else -> 200
                }
            } ?: 500

            val formatBonus = when {
                mime.contains("png") || resolved.contains(".png", ignoreCase = true) -> 120
                mime.contains("webp") || resolved.contains(".webp", ignoreCase = true) -> 100
                mime.contains("icon") || resolved.contains(".ico", ignoreCase = true) -> 60
                else -> 40
            }
            val maskablePenalty = if (purpose.contains("monochrome")) -150 else 0
            candidates.add(Candidate(resolved, sizeScore + formatBonus + maskablePenalty))
        }

        return candidates.maxByOrNull { it.score }?.url
    }

    /**
     * Parses HTML `<head>` link tags for `apple-touch-icon`, `icon`, and `shortcut icon`,
     * returning prioritized raster icon URLs resolved against [baseUrl].
     */
    fun extractFaviconCandidatesFromHtml(htmlHead: String, baseUrl: String): List<String> {
        if (htmlHead.isBlank() || baseUrl.isBlank()) return emptyList()

        data class ScoredHref(val url: String, val score: Int)
        val found = mutableListOf<ScoredHref>()

        for (match in LINK_TAG_REGEX.findAll(htmlHead)) {
            val tag = match.value
            val attrs = HashMap<String, String>()
            for (attrMatch in ATTR_REGEX.findAll(tag)) {
                val key = attrMatch.groupValues[1].lowercase(Locale.ROOT)
                val value = attrMatch.groupValues[2].ifEmpty {
                    attrMatch.groupValues[3].ifEmpty { attrMatch.groupValues[4] }
                }.trim()
                attrs[key] = value
            }

            val rel = attrs["rel"]?.lowercase(Locale.ROOT).orEmpty()
            val href = attrs["href"].orEmpty()
            if (rel.isBlank() || href.isBlank()) continue

            val relTokens = rel.split(Regex("\\s+")).toSet()
            val isAppleTouch = "apple-touch-icon" in relTokens || "apple-touch-icon-precomposed" in relTokens
            val isStandardIcon = "icon" in relTokens
            if (!isAppleTouch && !isStandardIcon) continue

            val resolved = resolveRelativeUrl(baseUrl, href) ?: continue
            val type = attrs["type"]?.lowercase(Locale.ROOT).orEmpty()
            if (type.contains("svg") || resolved.substringBefore('?').endsWith(".svg", ignoreCase = true)) {
                continue
            }

            val baseScore = when {
                isStandardIcon && !isAppleTouch && "shortcut" !in relTokens -> 1500
                isAppleTouch -> 1000
                "shortcut" in relTokens -> 700
                else -> 800
            }
            val sizeBonus = parseBestDimension(attrs["sizes"])?.let { dim ->
                when {
                    dim in 64..192 -> 200 - kotlin.math.abs(128 - dim) / 2
                    dim in 32..63 -> 100
                    dim in 193..512 -> 120
                    else -> 20
                }
            } ?: 40
            val formatBonus = when {
                type.contains("png") || resolved.substringBefore('?').endsWith(".png", ignoreCase = true) -> 60
                type.contains("webp") || resolved.substringBefore('?').endsWith(".webp", ignoreCase = true) -> 50
                else -> 20
            }

            found.add(ScoredHref(resolved, baseScore + sizeBonus + formatBonus))
        }

        return found
            .sortedByDescending { it.score }
            .map { it.url }
            .distinct()
    }

    /**
     * Reliable fallback favicon providers used when a site does not expose a usable icon
     * directly or blocks direct HTML/ICO probes.
     */
    fun buildFallbackServiceUrls(siteUrl: String): List<String> {
        val domainKey = normalize(siteUrl) ?: return emptyList()
        val host = domainKey.substringBefore(':')
        return listOf(
            "https://www.google.com/s2/favicons?domain=$host&sz=128",
            "https://icons.duckduckgo.com/ip3/$host.ico"
        )
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }

    private fun parseBestDimension(sizesRaw: String?): Int? {
        if (sizesRaw.isNullOrBlank()) return null
        return SIZE_REGEX.findAll(sizesRaw)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .maxOrNull()
    }
}
