package com.example.ai.browsing

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
     * Live DuckDuckGo HTML Search Provider using SafeHttpClient and Jsoup.
     * Performs genuine web searches and extracts clean search results (titles, URLs, snippets, source domains)
     * without requiring any API keys.
     */
class DuckDuckGoSearchProvider(
    private val httpClient: OkHttpClient = SafeHttpClient.buildClient()
) : SearchProvider {

    override suspend fun search(query: String, maxResults: Int): List<SearchResult> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val encoded = Uri.encode(clean)
        val url = "https://html.duckduckgo.com/html/?q=$encoded"

        if (!UrlSecurityValidator.isSafeUrl(url)) return@withContext emptyList()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
            .header("Accept", "text/html,application/xhtml+xml")
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val html = response.body?.string().orEmpty()
                if (html.isBlank()) return@use emptyList()

                val doc = org.jsoup.Jsoup.parse(html)
                val elements = doc.select("div.result")
                val list = mutableListOf<SearchResult>()

                for (el in elements) {
                    if (list.size >= maxResults) break
                    val titleEl = el.selectFirst("a.result__a")
                    val snippetEl = el.selectFirst("a.result__snippet") ?: el.selectFirst("td.result__snippet")
                    val title = titleEl?.text()?.trim().orEmpty()
                    val rawLink = titleEl?.attr("href").orEmpty()
                    val link = parseDuckDuckGoLink(rawLink)
                    val snippet = snippetEl?.text()?.trim().orEmpty()

                    if (title.isNotEmpty() && link.isNotEmpty() && UrlSecurityValidator.isSafeUrl(link)) {
                        val domain = runCatching { Uri.parse(link).host.orEmpty() }.getOrDefault("")
                        list.add(SearchResult(title = title, url = link, snippet = snippet, sourceDomain = domain))
                    }
                }
                list
            }
        }.getOrDefault(emptyList())
    }

    private fun parseDuckDuckGoLink(href: String): String {
        if (href.startsWith("http://") || href.startsWith("https://")) return href
        if (href.contains("uddg=")) {
            val decoded = runCatching {
                Uri.parse("https://duckduckgo.com$href").getQueryParameter("uddg")
            }.getOrNull()
            if (!decoded.isNullOrBlank()) return decoded
        }
        return href
    }

    override suspend fun searchImages(query: String, maxResults: Int): List<SearchImageResult> = emptyList()
}
