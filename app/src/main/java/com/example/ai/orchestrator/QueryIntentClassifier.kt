package com.example.ai.orchestrator

import com.example.ai.browsing.UrlExtractor

object QueryIntentClassifier {
    private val SEARCH_REGEX = Regex(
        "\\b(search|find|latest|news|favicon|website|url|online|current|weather|official|price|veyra|app|version|who is|what is the latest|browse|internet|release|github|apk|download|today|live)\\b",
        RegexOption.IGNORE_CASE
    )

    fun containsDirectUrl(query: String, allowLocalhostForTesting: Boolean = false): Boolean {
        val extracted = UrlExtractor.extractUrls(query, allowLocalhostForTesting)
        return extracted.safeUrls.isNotEmpty() || extracted.blockedUrls.isNotEmpty()
    }

    /**
     * Returns true when the prompt explicitly asks for live web/URL/real-time/external information
     * that cannot be satisfied reliably without connectivity.
     */
    fun requiresStrictLiveWeb(query: String, allowLocalhostForTesting: Boolean = false): Boolean {
        val clean = query.trim()
        if (clean.isEmpty()) return false
        if (containsDirectUrl(clean, allowLocalhostForTesting)) return true
        return SEARCH_REGEX.containsMatchIn(clean)
    }

    /**
     * Permanent hybrid search decision:
     * - When hybrid mode is active (default always ON), online text queries trigger live web enrichment,
     *   while multimodal image/video queries only trigger web search when the prompt explicitly asks
     *   for URLs or live external facts.
     */
    fun shouldSearch(
        query: String,
        userToggledWebSearch: Boolean = true,
        hasMediaAttachment: Boolean = false
    ): Boolean {
        val clean = query.trim()
        if (clean.isEmpty()) return false
        if (containsDirectUrl(clean)) return true
        if (hasMediaAttachment) {
            return SEARCH_REGEX.containsMatchIn(clean)
        }
        if (userToggledWebSearch) return true
        return SEARCH_REGEX.containsMatchIn(clean)
    }
}
