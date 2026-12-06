package com.example.shortcuts

import android.graphics.Color
import android.net.Uri
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconHttpFetcher
import com.example.favicons.HttpUrlConnectionFaviconFetcher
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/**
 * Evaluates real W3C Web App Manifest & PWA installation eligibility for websites
 * loaded inside VEYRA Browser (Mozilla GeckoView).
 *
 * Detection pipeline:
 * 1. Primary: Uses the live [JSONObject] delivered by GeckoView's `ContentDelegate.onWebAppManifest`.
 * 2. Fallback: Scans the current page's bounded HTML `<head>` for `<link rel="manifest" href="...">`
 *    and fetches + parses the manifest JSON over HTTP(S).
 *
 * Security rules:
 * - Only HTTPS origins (or localhost/loopback for local testing) are eligible for PWA installation.
 * - Manifest `start_url` and `scope` must resolve to the same origin as the website (blocking
 *   cross-origin hijacking, `javascript:`, `data:`, and `file:` schemes).
 */
class WebAppManifestInspector(
    private val fetcher: FaviconHttpFetcher = HttpUrlConnectionFaviconFetcher()
) {

    /**
     * Parses a W3C Web App Manifest JSON object (either from GeckoView's `onWebAppManifest` or
     * fetched directly from `<link rel="manifest">`) and validates security boundaries.
     */
    fun parseManifestJson(
        manifestJson: JSONObject,
        pageUrl: String,
        manifestUrl: String? = null
    ): WebAppManifestInfo? {
        val baseForResolution = manifestUrl?.takeIf { it.isNotBlank() } ?: pageUrl
        val rawName = manifestJson.optString("name", "").trim()
        val rawShortName = manifestJson.optString("short_name", "").trim()
        if (rawName.isBlank() && rawShortName.isBlank()) {
            return null
        }

        val rawStartUrl = manifestJson.optString("start_url", "").trim()
        val resolvedStartUrl = if (rawStartUrl.isNotBlank()) {
            resolveSameOriginHttpUrl(baseForResolution, rawStartUrl, pageUrl) ?: return null
        } else {
            normalizeHttpUrl(pageUrl) ?: return null
        }

        val rawScope = manifestJson.optString("scope", "").trim()
        val resolvedScope = if (rawScope.isNotBlank()) {
            resolveSameOriginHttpUrl(baseForResolution, rawScope, pageUrl)
                ?: defaultScopeFor(resolvedStartUrl)
        } else {
            defaultScopeFor(resolvedStartUrl)
        }

        val display = manifestJson.optString("display", "browser").trim().lowercase()
        val themeColor = parseCssHexColor(manifestJson.optString("theme_color", ""))
        val bgColor = parseCssHexColor(manifestJson.optString("background_color", ""))
        val bestIconUrl = extractBestManifestIconUrl(manifestJson, baseForResolution)

        return WebAppManifestInfo(
            name = rawName.ifBlank { rawShortName },
            shortName = rawShortName.ifBlank { rawName },
            startUrl = resolvedStartUrl,
            scopeUrl = resolvedScope,
            display = display,
            themeColor = themeColor,
            backgroundColor = bgColor,
            iconUrl = bestIconUrl,
            manifestUrl = manifestUrl,
            pageUrl = pageUrl
        )
    }

    /**
     * Evaluates whether a parsed [WebAppManifestInfo] meets W3C PWA installability criteria.
     */
    fun evaluateEligibility(
        pageUrl: String,
        manifest: WebAppManifestInfo?,
        alreadyPinned: Boolean = false
    ): PwaInstallEligibility {
        if (!isHttpOrHttpsUrl(pageUrl)) {
            return PwaInstallEligibility.NotSupported(
                "Open a website to check whether it supports web app installation."
            )
        }
        if (!isSecurePwaOrigin(pageUrl)) {
            return PwaInstallEligibility.NotSupported(
                "Web app installation requires a secure HTTPS connection. You can still create a home screen shortcut below."
            )
        }
        if (manifest == null) {
            return PwaInstallEligibility.NotSupported(
                "This website does not publish a Web App Manifest. You can still add it using Create Shortcut below."
            )
        }
        if (!manifest.isStandaloneDisplay) {
            return PwaInstallEligibility.NotSupported(
                "\"${manifest.displayLabel}\" is configured for standard browser view rather than standalone app mode. Use Create Shortcut below to pin it."
            )
        }
        if (manifest.iconUrl.isNullOrBlank()) {
            return PwaInstallEligibility.NotSupported(
                "\"${manifest.displayLabel}\" does not declare an app icon in its manifest. Use Create Shortcut below to pin it."
            )
        }
        return PwaInstallEligibility.Eligible(
            manifest = manifest,
            alreadyPinned = alreadyPinned
        )
    }

    /**
     * Fallback manifest discovery when GeckoView has not yet emitted `onWebAppManifest`:
     * scans the page's HTML `<head>` for `<link rel="manifest" href="...">` and fetches the JSON.
     */
    suspend fun discoverManifestFromNetwork(pageUrl: String): WebAppManifestInfo? {
        if (!isSecurePwaOrigin(pageUrl)) return null
        val htmlResponse = fetcher.fetchBytes(pageUrl, maxBytes = HTML_SCAN_MAX_BYTES) ?: return null
        if (!htmlResponse.contentType.contains("text/html", ignoreCase = true) &&
            !htmlResponse.contentType.contains("application/xhtml", ignoreCase = true)
        ) {
            return null
        }

        val htmlHead = runCatching { String(htmlResponse.body, Charsets.UTF_8) }.getOrNull() ?: return null
        val manifestHref = extractManifestHrefFromHtml(htmlHead) ?: return null
        val resolvedManifestUrl = FaviconDomainKey.resolveRelativeUrl(htmlResponse.finalUrl, manifestHref)
            ?: return null

        val manifestResponse = fetcher.fetchBytes(resolvedManifestUrl, maxBytes = MANIFEST_MAX_BYTES)
            ?: return null
        val jsonText = runCatching { String(manifestResponse.body, Charsets.UTF_8) }.getOrNull()
            ?: return null
        val manifestJson = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null

        return parseManifestJson(
            manifestJson = manifestJson,
            pageUrl = htmlResponse.finalUrl,
            manifestUrl = manifestResponse.finalUrl
        )
    }

    internal fun extractManifestHrefFromHtml(htmlHead: String): String? {
        val linkRegex = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
        val relRegex = Regex("""rel\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
        val hrefRegex = Regex("""href\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)

        for (match in linkRegex.findAll(htmlHead)) {
            val tag = match.value
            val relMatch = relRegex.find(tag) ?: continue
            val relValue = (relMatch.groupValues[1].ifBlank {
                relMatch.groupValues[2].ifBlank { relMatch.groupValues[3] }
            }).lowercase()
            val relTokens = relValue.split(Regex("\\s+")).filter { it.isNotBlank() }
            if ("manifest" !in relTokens) continue

            val hrefMatch = hrefRegex.find(tag) ?: continue
            val href = hrefMatch.groupValues[1].ifBlank {
                hrefMatch.groupValues[2].ifBlank { hrefMatch.groupValues[3] }
            }.trim()
            if (href.isNotBlank()) return href
        }
        return null
    }

    internal fun extractBestManifestIconUrl(manifest: JSONObject, baseUrl: String): String? {
        val icons: JSONArray = manifest.optJSONArray("icons") ?: return null
        var bestUrl: String? = null
        var bestScore = Int.MIN_VALUE

        for (i in 0 until icons.length()) {
            val obj = icons.optJSONObject(i) ?: continue
            val src = obj.optString("src", "").trim()
            if (src.isBlank()) continue
            val resolved = FaviconDomainKey.resolveRelativeUrl(baseUrl, src) ?: continue
            val type = obj.optString("type", "").lowercase()
            val purpose = obj.optString("purpose", "").lowercase()
            val sizes = obj.optString("sizes", "").lowercase()

            // Prefer raster formats (PNG/WebP) that Android BitmapFactory decodes reliably
            val isSvg = type.contains("svg") || resolved.lowercase().substringBefore('?').endsWith(".svg")
            var score = 0
            if (isSvg) score -= 500
            if (type.contains("png") || resolved.lowercase().contains(".png")) score += 40
            if (type.contains("webp") || resolved.lowercase().contains(".webp")) score += 30
            if (purpose.contains("maskable")) score += 25

            val maxDim = parseLargestIconDimension(sizes)
            score += when {
                maxDim in 192..512 -> 200 + maxDim / 4
                maxDim > 512 -> 180
                maxDim in 128..191 -> 120
                maxDim > 0 -> maxDim
                else -> 50
            }

            if (score > bestScore) {
                bestScore = score
                bestUrl = resolved
            }
        }
        return bestUrl
    }

    private fun parseLargestIconDimension(sizes: String): Int {
        if (sizes.isBlank() || sizes == "any") return 256
        return sizes.split(Regex("\\s+")).maxOfOrNull { token ->
            val parts = token.split("x", ignoreCase = true)
            val w = parts.getOrNull(0)?.toIntOrNull() ?: 0
            val h = parts.getOrNull(1)?.toIntOrNull() ?: 0
            maxOf(w, h)
        } ?: 0
    }

    internal fun parseCssHexColor(raw: String?): Int? {
        val trimmed = raw?.trim().orEmpty()
        if (!trimmed.startsWith("#")) return null
        val normalized = when (trimmed.length) {
            4 -> {
                // #RGB -> #RRGGBB
                val r = trimmed[1]
                val g = trimmed[2]
                val b = trimmed[3]
                "#$r$r$g$g$b$b"
            }
            7, 9 -> trimmed
            else -> return null
        }
        return runCatching { Color.parseColor(normalized) }.getOrNull()
    }

    private fun resolveSameOriginHttpUrl(
        baseUrl: String,
        candidate: String,
        pageUrl: String
    ): String? {
        val resolved = runCatching {
            URI(baseUrl).resolve(candidate).toString()
        }.getOrNull() ?: return null
        if (!isHttpOrHttpsUrl(resolved)) return null
        val pageOrigin = extractOrigin(pageUrl) ?: return null
        val resolvedOrigin = extractOrigin(resolved) ?: return null
        return if (pageOrigin.equals(resolvedOrigin, ignoreCase = true)) resolved else null
    }

    private fun normalizeHttpUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        return trimmed.takeIf { isHttpOrHttpsUrl(it) }
    }

    private fun defaultScopeFor(startUrl: String): String {
        val uri = runCatching { Uri.parse(startUrl) }.getOrNull() ?: return startUrl
        val origin = extractOrigin(startUrl) ?: return startUrl
        val path = uri.encodedPath.orEmpty()
        val lastSlash = path.lastIndexOf('/')
        val parentPath = if (lastSlash >= 0) path.substring(0, lastSlash + 1) else "/"
        return "$origin$parentPath"
    }

    companion object {
        private const val HTML_SCAN_MAX_BYTES = 96_000
        private const val MANIFEST_MAX_BYTES = 128_000

        fun isHttpOrHttpsUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val scheme = runCatching { Uri.parse(url.trim()).scheme?.lowercase() }.getOrNull()
            return scheme == "http" || scheme == "https"
        }

        fun isSecurePwaOrigin(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
            val scheme = parsed.scheme?.lowercase() ?: return false
            val host = parsed.host?.lowercase()?.trimEnd('.') ?: return false
            if (host.isBlank()) return false
            return when (scheme) {
                "https" -> true
                "http" -> host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]"
                else -> false
            }
        }

        fun extractOrigin(url: String?): String? {
            if (url.isNullOrBlank()) return null
            val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return null
            val scheme = parsed.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = parsed.host?.lowercase()?.trimEnd('.') ?: return null
            if (host.isBlank()) return null
            val port = parsed.port
            val isDefaultPort = (scheme == "http" && port == 80) || (scheme == "https" && port == 443)
            return if (port > 0 && !isDefaultPort) "$scheme://$host:$port" else "$scheme://$host"
        }

        /**
         * Checks whether [candidateUrl] remains within the installed web app's [scopeUrl].
         */
        fun isUrlInScope(candidateUrl: String?, scopeUrl: String?): Boolean {
            if (candidateUrl.isNullOrBlank() || scopeUrl.isNullOrBlank()) return false
            val candidateOrigin = extractOrigin(candidateUrl) ?: return false
            val scopeOrigin = extractOrigin(scopeUrl) ?: return false
            if (!candidateOrigin.equals(scopeOrigin, ignoreCase = true)) return false
            val candidatePath = runCatching { Uri.parse(candidateUrl).encodedPath.orEmpty().ifBlank { "/" } }
                .getOrDefault("/")
            val scopePath = runCatching { Uri.parse(scopeUrl).encodedPath.orEmpty().ifBlank { "/" } }
                .getOrDefault("/")
            return candidatePath.startsWith(scopePath)
        }
    }
}
