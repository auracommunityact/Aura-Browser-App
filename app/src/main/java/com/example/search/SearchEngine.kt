package com.example.search

import android.net.Uri
import android.util.Patterns

/**
 * Extensible descriptor for any search engine endpoint so future search providers
 * can be added without modifying browser navigation or URL encoding logic.
 */
data class SearchEngineConfig(
    val id: String,
    val displayName: String,
    val scheme: String = "https",
    val authority: String,
    val pathSegments: List<String>,
    val queryParameter: String,
    val homeUrl: String
)

enum class SearchEngineType(
    val displayName: String,
    val baseSearchUrl: String,
    val homeUrl: String,
    val config: SearchEngineConfig
) {
    VEYRA(
        displayName = "VEYRA Search",
        baseSearchUrl = "https://veyra.auracommunityact.me/?q=",
        homeUrl = "https://veyra.auracommunityact.me",
        config = SearchEngineConfig(
            id = "veyra",
            displayName = "VEYRA Search",
            authority = "veyra.auracommunityact.me",
            pathSegments = emptyList(),
            queryParameter = "q",
            homeUrl = "https://veyra.auracommunityact.me"
        )
    ),
    GOOGLE(
        displayName = "Google",
        baseSearchUrl = "https://www.google.com/search?q=",
        homeUrl = "https://www.google.com",
        config = SearchEngineConfig(
            id = "google",
            displayName = "Google",
            authority = "www.google.com",
            pathSegments = listOf("search"),
            queryParameter = "q",
            homeUrl = "https://www.google.com"
        )
    ),
    BING(
        displayName = "Bing",
        baseSearchUrl = "https://www.bing.com/search?q=",
        homeUrl = "https://www.bing.com",
        config = SearchEngineConfig(
            id = "bing",
            displayName = "Bing",
            authority = "www.bing.com",
            pathSegments = listOf("search"),
            queryParameter = "q",
            homeUrl = "https://www.bing.com"
        )
    ),
    DUCKDUCKGO(
        displayName = "DuckDuckGo",
        baseSearchUrl = "https://duckduckgo.com/?q=",
        homeUrl = "https://duckduckgo.com",
        config = SearchEngineConfig(
            id = "duckduckgo",
            displayName = "DuckDuckGo",
            authority = "duckduckgo.com",
            pathSegments = emptyList(),
            queryParameter = "q",
            homeUrl = "https://duckduckgo.com"
        )
    ),
    YAHOO(
        displayName = "Yahoo",
        baseSearchUrl = "https://search.yahoo.com/search?p=",
        homeUrl = "https://search.yahoo.com",
        config = SearchEngineConfig(
            id = "yahoo",
            displayName = "Yahoo",
            authority = "search.yahoo.com",
            pathSegments = listOf("search"),
            queryParameter = "p",
            homeUrl = "https://search.yahoo.com"
        )
    ),
    BRAVE(
        displayName = "Brave Search",
        baseSearchUrl = "https://search.brave.com/search?q=",
        homeUrl = "https://search.brave.com",
        config = SearchEngineConfig(
            id = "brave",
            displayName = "Brave Search",
            authority = "search.brave.com",
            pathSegments = listOf("search"),
            queryParameter = "q",
            homeUrl = "https://search.brave.com"
        )
    ),
    YANDEX(
        displayName = "Yandex",
        baseSearchUrl = "https://yandex.com/search/?text=",
        homeUrl = "https://yandex.com",
        config = SearchEngineConfig(
            id = "yandex",
            displayName = "Yandex",
            authority = "yandex.com",
            pathSegments = listOf("search"),
            queryParameter = "text",
            homeUrl = "https://yandex.com"
        )
    ),
    CUSTOM(
        displayName = "Custom Search Engine",
        baseSearchUrl = "https://www.google.com/search?q=",
        homeUrl = "https://www.google.com",
        config = SearchEngineConfig(
            id = "custom",
            displayName = "Custom Search Engine",
            authority = "www.google.com",
            pathSegments = listOf("search"),
            queryParameter = "q",
            homeUrl = "https://www.google.com"
        )
    );

    companion object {
        fun fromRaw(raw: String?): SearchEngineType =
            entries.firstOrNull {
                it.name.equals(raw, ignoreCase = true) ||
                    it.config.id.equals(raw, ignoreCase = true)
            } ?: GOOGLE

        /**
         * Resolves a custom search template (such as `https://kagi.com/search?q=%s` or
         * `https://startpage.com/sp/search?q=`) into a [SearchEngineConfig], falling back
         * safely to [GOOGLE] when invalid.
         */
        fun resolveConfig(engine: SearchEngineType, customUrlTemplate: String = ""): SearchEngineConfig {
            if (engine != CUSTOM || customUrlTemplate.isBlank()) return engine.config
            val cleaned = customUrlTemplate.trim().let { raw ->
                if (raw.contains("://")) raw else "https://$raw"
            }
            return runCatching {
                val parsed = Uri.parse(cleaned.replace("%s", "QUERY_PLACEHOLDER"))
                val scheme = parsed.scheme?.takeIf { it == "http" || it == "https" } ?: "https"
                val authority = parsed.encodedAuthority?.takeIf { it.isNotBlank() } ?: return engine.config
                val pathSegs = parsed.pathSegments ?: emptyList()
                val queryParam = parsed.queryParameterNames.firstOrNull { name ->
                    parsed.getQueryParameter(name)?.contains("QUERY_PLACEHOLDER") == true
                } ?: parsed.queryParameterNames.firstOrNull() ?: "q"
                SearchEngineConfig(
                    id = "custom",
                    displayName = "Custom ($authority)",
                    scheme = scheme,
                    authority = authority,
                    pathSegments = pathSegs,
                    queryParameter = queryParam,
                    homeUrl = "$scheme://$authority"
                )
            }.getOrDefault(GOOGLE.config)
        }
    }
}

object SearchUrlResolver {

    fun resolveInput(
        rawInput: String,
        engine: SearchEngineType = SearchEngineType.GOOGLE,
        preferHttps: Boolean = true,
        customSearchUrl: String = ""
    ): String {
        val config = SearchEngineType.resolveConfig(engine, customSearchUrl)
        return when (val result = SearchManager.resolveSearchOrUrl(rawInput, config, preferHttps)) {
            is SearchResolutionResult.Resolved -> result.targetUrl
            is SearchResolutionResult.Empty -> config.homeUrl
            is SearchResolutionResult.Invalid -> config.homeUrl
        }
    }

    fun buildSearchUrl(
        query: String,
        engine: SearchEngineType = SearchEngineType.GOOGLE,
        customSearchUrl: String = ""
    ): String {
        val config = SearchEngineType.resolveConfig(engine, customSearchUrl)
        return SearchManager.buildSearchUrl(query, config)
    }

    fun isLikelyUrl(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        if (trimmed.startsWith("localhost", ignoreCase = true) ||
            trimmed.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$"))
        ) {
            return true
        }
        val patternsMatch = runCatching { Patterns.WEB_URL.matcher(trimmed).matches() }.getOrDefault(false)
        if (patternsMatch && trimmed.contains('.')) {
            val hostCandidate = trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
            val tld = hostCandidate.substringAfterLast('.', "")
            if (tld.length >= 2 && tld.all { it.isLetter() }) return true
        }
        val hostPart = trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
        val dotIndex = hostPart.indexOf('.')
        if (dotIndex <= 0 || dotIndex >= hostPart.length - 1 || hostPart.endsWith(".")) return false
        val tld = hostPart.substringAfterLast('.')
        return tld.length in 2..24 &&
            tld.all { it.isLetter() } &&
            hostPart.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == ':' }
    }

    fun extractHost(url: String): String {
        return try {
            val host = Uri.parse(url).host.orEmpty()
            host.removePrefix("www.").ifBlank { url }
        } catch (_: Exception) {
            url
        }
    }

    fun buildFaviconUrl(url: String): String? {
        return try {
            val host = Uri.parse(url).host
            if (!host.isNullOrBlank()) {
                Uri.Builder()
                    .scheme("https")
                    .authority("www.google.com")
                    .appendPath("s2")
                    .appendPath("favicons")
                    .appendQueryParameter("domain", host)
                    .appendQueryParameter("sz", "128")
                    .build()
                    .toString()
            } else null
        } catch (_: Exception) {
            null
        }
    }

    fun isSecureUrl(url: String): Boolean = url.startsWith("https://", ignoreCase = true)
}
