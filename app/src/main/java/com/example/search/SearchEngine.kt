package com.example.search

import android.net.Uri
import android.util.Patterns
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class SearchEngineType(
    val displayName: String,
    val baseSearchUrl: String,
    val homeUrl: String
) {
    GOOGLE(
        displayName = "Google",
        baseSearchUrl = "https://www.google.com/search?q=",
        homeUrl = "https://www.google.com"
    ),
    DUCKDUCKGO(
        displayName = "DuckDuckGo",
        baseSearchUrl = "https://duckduckgo.com/?q=",
        homeUrl = "https://duckduckgo.com"
    ),
    BING(
        displayName = "Bing",
        baseSearchUrl = "https://www.bing.com/search?q=",
        homeUrl = "https://www.bing.com"
    ),
    BRAVE(
        displayName = "Brave Search",
        baseSearchUrl = "https://search.brave.com/search?q=",
        homeUrl = "https://search.brave.com"
    );

    companion object {
        fun fromRaw(raw: String?): SearchEngineType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GOOGLE
    }
}

object SearchUrlResolver {

    private val blockedSchemes = setOf("javascript", "file", "content", "data", "vbscript")

    fun resolveInput(
        rawInput: String,
        engine: SearchEngineType = SearchEngineType.GOOGLE,
        preferHttps: Boolean = true
    ): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return engine.homeUrl

        val lower = trimmed.lowercase()
        val scheme = Uri.parse(trimmed).scheme?.lowercase()
        if (scheme != null && scheme in blockedSchemes) {
            return buildSearchUrl(trimmed, engine)
        }

        if (lower.startsWith("https://")) {
            return trimmed
        }
        if (lower.startsWith("http://")) {
            return if (preferHttps) {
                "https://" + trimmed.removePrefix("http://").removePrefix("HTTP://")
            } else {
                trimmed
            }
        }

        val hasWhitespace = trimmed.any { it.isWhitespace() }
        if (!hasWhitespace && isLikelyUrl(trimmed)) {
            return "https://$trimmed"
        }

        return buildSearchUrl(trimmed, engine)
    }

    fun buildSearchUrl(query: String, engine: SearchEngineType = SearchEngineType.GOOGLE): String {
        val encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.toString())
        return "${engine.baseSearchUrl}$encoded"
    }

    fun isLikelyUrl(input: String): Boolean {
        if (input.contains(" ")) return false
        if (Patterns.WEB_URL.matcher(input).matches()) return true
        if (input.startsWith("localhost") || input.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$"))) {
            return true
        }
        val dotIndex = input.indexOf('.')
        return dotIndex > 0 && dotIndex < input.length - 1 && !input.endsWith(".")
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
                "https://www.google.com/s2/favicons?domain=$host&sz=128"
            } else null
        } catch (_: Exception) {
            null
        }
    }

    fun isSecureUrl(url: String): Boolean = url.startsWith("https://", ignoreCase = true)
}
