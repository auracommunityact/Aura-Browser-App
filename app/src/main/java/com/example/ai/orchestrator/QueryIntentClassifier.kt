package com.example.ai.orchestrator

import com.example.ai.browsing.UrlExtractor

object QueryIntentClassifier {
    private val SEARCH_REGEX = Regex(
        "\\b(search|find|latest|news|favicon|website|url|online|current|weather|official|price|veyra|app|version|who is|browse|internet|release|github|apk|download)\\b",
        RegexOption.IGNORE_CASE
    )

    fun containsDirectUrl(query: String, allowLocalhostForTesting: Boolean = false): Boolean {
        val extracted = UrlExtractor.extractUrls(query, allowLocalhostForTesting)
        return extracted.safeUrls.isNotEmpty() || extracted.blockedUrls.isNotEmpty()
    }

    fun shouldSearch(query: String, userToggledWebSearch: Boolean): Boolean {
        if (userToggledWebSearch) return true
        val clean = query.trim()
        if (containsDirectUrl(clean)) return true
        return SEARCH_REGEX.containsMatchIn(clean)
    }
}
