package com.example.ai.browsing

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String,
    val sourceDomain: String
)

data class SearchImageResult(
    val imageUrl: String,
    val title: String,
    val sourcePageUrl: String
)

interface SearchProvider {
    suspend fun search(query: String, maxResults: Int = 5): List<SearchResult>
    suspend fun searchImages(query: String, maxResults: Int = 4): List<SearchImageResult>
}

/**
     * Unconfigured search provider returning empty results honestly when no API endpoint is configured.
     */
class UnconfiguredSearchProvider : SearchProvider {
    override suspend fun search(query: String, maxResults: Int): List<SearchResult> = emptyList()
    override suspend fun searchImages(query: String, maxResults: Int): List<SearchImageResult> = emptyList()
}

/**
     * JSON API search provider using SafeHttpClient to fetch structured search results.
     */
class ConfiguredJsonSearchProvider(
    private val endpointUrlTemplate: String,
    private val allowLocalhostForTesting: Boolean = false,
    private val httpClient: OkHttpClient = SafeHttpClient.buildClient(allowLocalhostForTesting)
) : SearchProvider {

    override suspend fun search(query: String, maxResults: Int): List<SearchResult> = withContext(Dispatchers.IO) {
        if (query.isBlank() || endpointUrlTemplate.isBlank()) return@withContext emptyList()
        val encodedQuery = Uri.encode(query.trim())
        val url = endpointUrlTemplate.replace("{query}", encodedQuery)

        if (!UrlSecurityValidator.isSafeUrl(url, allowLocalhostForTesting)) return@withContext emptyList()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "VEYRA-SearchClient/1.0")
            .header("Accept", "application/json")
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val bodyStr = response.body?.string().orEmpty()
                if (bodyStr.isBlank()) return@use emptyList()

                val json = JSONObject(bodyStr)
                val resultsArray = json.optJSONArray("results") ?: json.optJSONArray("items") ?: JSONArray()
                val list = mutableListOf<SearchResult>()

                for (i in 0 until resultsArray.length()) {
                    if (list.size >= maxResults) break
                    val item = resultsArray.optJSONObject(i) ?: continue
                    val title = item.optString("title").trim()
                    val link = item.optString("url").trim().takeIf { UrlSecurityValidator.isSafeUrl(it, allowLocalhostForTesting) } ?: continue
                    val snippet = item.optString("snippet").trim().ifBlank { item.optString("content").trim() }
                    val domain = runCatching { Uri.parse(link).host.orEmpty() }.getOrDefault("")

                    if (title.isNotEmpty() && link.isNotEmpty()) {
                        list.add(SearchResult(title = title, url = link, snippet = snippet, sourceDomain = domain))
                    }
                }
                list
            }
        }.getOrElse { err ->
            if (err !is IOException) {
                // Ignore
            }
            emptyList()
        }
    }

    override suspend fun searchImages(query: String, maxResults: Int): List<SearchImageResult> = withContext(Dispatchers.IO) {
        emptyList()
    }
}
