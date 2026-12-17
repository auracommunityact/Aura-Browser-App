package com.example.ai.browsing

/**
 * Extracts and cleans candidate HTTP/HTTPS URLs from user messages while guarding against
 * trailing sentence punctuation and validating each candidate via UrlSecurityValidator.
 */
object UrlExtractor {

    private val EXPLICIT_URL_RE = Regex(
        "https?://[^\\s<>\"'`]+",
        RegexOption.IGNORE_CASE
    )

    private val BARE_GITHUB_OR_WWW_RE = Regex(
        "(?:^|\\s)((?:www\\.[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}|github\\.com/[a-zA-Z0-9._-]+/[a-zA-Z0-9._-]+)(?:/[^\\s<>\"'`]*)?)",
        RegexOption.IGNORE_CASE
    )

    data class ExtractedUrls(
        val safeUrls: List<String>,
        val blockedUrls: List<String>
    )

    fun extractUrls(text: String, allowLocalhostForTesting: Boolean = false): ExtractedUrls {
        if (text.isBlank()) return ExtractedUrls(emptyList(), emptyList())

        val candidates = LinkedHashSet<String>()

        for (match in EXPLICIT_URL_RE.findAll(text)) {
            val cleaned = trimTrailingPunctuation(match.value)
            if (cleaned.isNotBlank()) {
                candidates.add(cleaned)
            }
        }

        for (match in BARE_GITHUB_OR_WWW_RE.findAll(text)) {
            val raw = trimTrailingPunctuation(match.groupValues[1])
            if (raw.isNotBlank()) {
                val withScheme = "https://$raw"
                if (candidates.none { it.equals(withScheme, ignoreCase = true) || it.equals("http://$raw", ignoreCase = true) }) {
                    candidates.add(withScheme)
                }
            }
        }

        val safe = mutableListOf<String>()
        val blocked = mutableListOf<String>()
        for (url in candidates) {
            if (UrlSecurityValidator.isSafeUrl(url, allowLocalhostForTesting)) {
                safe.add(url)
            } else {
                blocked.add(url)
            }
        }
        return ExtractedUrls(safeUrls = safe, blockedUrls = blocked)
    }

    private fun trimTrailingPunctuation(raw: String): String {
        var s = raw.trim()
        while (s.isNotEmpty()) {
            val last = s.last()
            val shouldStrip = when (last) {
                '.', ',', ';', ':', '!', '?' -> {
                    // Preserve query string '?' only if followed by params (impossible as last char)
                    true
                }
                ')' -> s.count { it == '(' } < s.count { it == ')' }
                ']' -> s.count { it == '[' } < s.count { it == ']' }
                '}' -> s.count { it == '{' } < s.count { it == '}' }
                '"', '\'', '>' -> true
                else -> false
            }
            if (!shouldStrip) break
            s = s.dropLast(1)
        }
        return s
    }
}
