package com.example.ui.settings

/**
 * Pure searchable metadata for every setting item inside [SettingsScreen].
 * Kept independent of Compose so search matching is fast, deterministic, and unit-testable.
 */
data class SettingsSearchEntry(
    val id: String,
    val section: String,
    val title: String,
    val subtitle: String,
    val keywords: String,
    val categoryId: String = "",
    val groupTitle: String = ""
)

object SettingsSearchMatcher {

    /**
     * Multi-token case-insensitive matching across title, subtitle, category/section,
     * group title, and synonym keywords.
     * All whitespace-separated query tokens must match at least one searchable field.
     */
    fun matches(entry: SettingsSearchEntry, rawQuery: String): Boolean {
        val tokens = rawQuery
            .trim()
            .lowercase()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }

        if (tokens.isEmpty()) return true

        val searchableBlob = buildString {
            append(entry.title.lowercase())
            append(' ')
            append(entry.subtitle.lowercase())
            append(' ')
            append(entry.section.lowercase())
            append(' ')
            append(entry.groupTitle.lowercase())
            append(' ')
            append(entry.keywords.lowercase())
        }

        return tokens.all { token -> searchableBlob.contains(token) }
    }

    fun <T> filter(
        items: List<T>,
        rawQuery: String,
        selector: (T) -> SettingsSearchEntry
    ): List<T> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return items
        return items.filter { matches(selector(it), trimmed) }
    }
}
