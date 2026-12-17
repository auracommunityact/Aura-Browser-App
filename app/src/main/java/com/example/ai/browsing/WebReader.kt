package com.example.ai.browsing

import android.util.LruCache
import com.example.reader.ExtractedArticle
import com.example.reader.ArticleHtmlExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale

/**
     * WebReader fetches and parses webpage content into clean structured text and ExtractedArticle objects
     * with caching and SPA shell detection.
     */
class WebReader(
    private val httpClient: OkHttpClient = SafeHttpClient.buildClient()
) {
    private val cache = LruCache<String, ExtractedArticle>(24)

    suspend fun readWebpage(url: String, allowLocalhostForTesting: Boolean = false): ExtractedArticle? = withContext(Dispatchers.IO) {
        val safeUrl = url.trim()
        if (!UrlSecurityValidator.isSafeUrl(safeUrl, allowLocalhostForTesting)) return@withContext null

        cache.get(safeUrl)?.let { return@withContext it }

        val request = Request.Builder()
            .url(safeUrl)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
            .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
            .get()
            .build()

        val extracted = runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                if (contentType.isNotEmpty() && !contentType.contains("html") && !contentType.contains("xml")) {
                    return@use null
                }
                val body = response.body ?: return@use null
                val rawBytes = body.source().use { source ->
                    source.request(SafeHttpClient.MAX_RESPONSE_BYTES)
                    val buffered = source.buffer
                    val readLen = minOf(buffered.size, SafeHttpClient.MAX_RESPONSE_BYTES)
                    buffered.readByteArray(readLen)
                }
                val html = rawBytes.toString(Charsets.UTF_8)
                ArticleHtmlExtractor.extract(html = html, pageUrl = response.request.url.toString())
            }
        }.getOrNull()

        if (extracted != null) {
            cache.put(safeUrl, extracted)
        }
        extracted
    }

    fun clearCache() {
        cache.evictAll()
    }
}
