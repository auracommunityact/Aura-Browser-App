package com.example.search

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/**
 * Lightweight, privacy-respecting persistent store for recent browser search queries.
 * Backed by SharedPreferences JSON array so recent searches survive restarts cleanly
 * and are automatically wiped when the user clears browsing history.
 */
class RecentSearchesStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _recentSearches = MutableStateFlow(loadStoredSearches())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    @Synchronized
    fun recordSearch(rawQuery: String) {
        val cleaned = rawQuery
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
            .take(MAX_QUERY_CHARS)
        if (cleaned.isEmpty()) return

        val updated = buildList {
            add(cleaned)
            _recentSearches.value
                .filterNot { it.equals(cleaned, ignoreCase = true) }
                .take(MAX_RECENT_SEARCHES - 1)
                .forEach { add(it) }
        }
        persist(updated)
    }

    @Synchronized
    fun removeSearch(query: String) {
        val updated = _recentSearches.value.filterNot { it.equals(query, ignoreCase = true) }
        persist(updated)
    }

    @Synchronized
    fun clearAll() {
        persist(emptyList())
    }

    private fun loadStoredSearches(): List<String> {
        val raw = prefs.getString(KEY_RECENT_SEARCHES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val value = array.optString(i).trim()
                    if (value.isNotEmpty()) add(value)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist(items: List<String>) {
        val json = JSONArray()
        items.forEach { json.put(it) }
        prefs.edit().putString(KEY_RECENT_SEARCHES, json.toString()).apply()
        _recentSearches.value = items
    }

    companion object {
        private const val PREFS_NAME = "veyra_recent_searches_prefs"
        private const val KEY_RECENT_SEARCHES = "recent_search_queries"
        private const val MAX_RECENT_SEARCHES = 12
        private const val MAX_QUERY_CHARS = 180
    }
}
