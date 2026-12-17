package com.example.ai.orchestrator

object QueryIntentClassifier {
    private val SEARCH_REGEX = Regex(
        "\\b(search|find|latest|news|favicon|website|url|online|current|weather|official|price|veyra|app|version|who is|browse|internet)\\b",
        RegexOption.IGNORE_CASE
    )

    fun shouldSearch(query: String, userToggledWebSearch: Boolean): Boolean {
        if (userToggledWebSearch) return true
        val clean = query.trim()
        if (clean.contains("http://") || clean.contains("https://") || clean.contains("www.")) return true
        return SEARCH_REGEX.containsMatchIn(clean)
    }
}
