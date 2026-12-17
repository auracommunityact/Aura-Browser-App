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
    private val httpClient: OkHttpClient = SafeHttpClient.buildClient(),
    private val searchEndpointBase: String = "https://html.duckduckgo.com/html/",
    private val allowLocalhostForTesting: Boolean = false
) : SearchProvider {

    override suspend fun search(query: String, maxResults: Int): List<SearchResult> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val encoded = Uri.encode(clean)
        val separator = if (searchEndpointBase.contains("?")) "&" else "?"
        val url = "${searchEndpointBase}${separator}q=$encoded"

        if (!UrlSecurityValidator.isSafeUrl(url, allowLocalhostForTesting)) return@withContext emptyList()

        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept", "text/html,application/xhtml+xml")
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val body = response.body ?: return@use emptyList()
                val rawBytes = body.source().use { source ->
                    source.request(SafeHttpClient.MAX_RESPONSE_BYTES)
                    val buffered = source.buffer
                    val readLen = minOf(buffered.size, SafeHttpClient.MAX_RESPONSE_BYTES)
                    buffered.readByteArray(readLen)
                }
                val html = rawBytes.toString(Charsets.UTF_8)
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

                    if (title.isNotEmpty() && link.isNotEmpty() &&
                        UrlSecurityValidator.isSafeUrl(link, allowLocalhostForTesting)
                    ) {
                        val domain = runCatching { Uri.parse(link).host.orEmpty() }.getOrDefault("")
                        list.add(SearchResult(title = title, url = link, snippet = snippet, sourceDomain = domain))
                    }
                }
                list
            }
        }.getOrDefault(emptyList())
    }

    private fun parseDuckDuckGoLink(href: String): String {
        val normalized = if (href.startsWith("//")) "https:$href" else href
        if (normalized.contains("uddg=")) {
            val uriToParse = if (normalized.startsWith("http://") || normalized.startsWith("https://")) {
                normalized
            } else {
                "https://duckduckgo.com$normalized"
            }
            val decoded = runCatching { Uri.parse(uriToParse).getQueryParameter("uddg") }.getOrNull()
            if (!decoded.isNullOrBlank()) return decoded
        }
        return normalized
    }

    override suspend fun searchImages(query: String, maxResults: Int): List<SearchImageResult> = emptyList()
}
