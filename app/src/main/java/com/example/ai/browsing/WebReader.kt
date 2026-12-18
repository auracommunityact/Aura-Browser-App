package com.example.ai.browsing

import android.util.LruCache
import com.example.reader.ArticleBlock
import com.example.reader.ArticleHtmlExtractor
import com.example.reader.ExtractedArticle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URI
import java.util.Locale

data class WebPageSnapshot(
    val url: String,
    val title: String,
    val siteName: String,
    val textContent: String,
    val faviconUrls: List<String>,
    val article: ExtractedArticle,
    val description: String = ""
)

sealed interface WebReadOutcome {
    data class Success(val snapshot: WebPageSnapshot) : WebReadOutcome
    data class Error(val url: String, val reason: String) : WebReadOutcome
}

/**
 * WebReader fetches and parses webpage content into clean structured text, favicon links,
 * and ExtractedArticle objects using SafeHttpClient (SSRF-guarded, 2 MB bounded reads).
 */
class WebReader(
    private val httpClient: OkHttpClient = SafeHttpClient.buildClient()
) {
    private val articleCache = LruCache<String, WebPageSnapshot>(24)

    suspend fun readWebpage(url: String, allowLocalhostForTesting: Boolean = false): ExtractedArticle? {
        return when (val outcome = readWebpageDetailed(url, allowLocalhostForTesting)) {
            is WebReadOutcome.Success -> outcome.snapshot.article
            is WebReadOutcome.Error -> null
        }
    }

    suspend fun readWebpageDetailed(
        url: String,
        allowLocalhostForTesting: Boolean = false
    ): WebReadOutcome = withContext(Dispatchers.IO) {
        val safeUrl = url.trim()
        if (!UrlSecurityValidator.isSafeUrl(safeUrl, allowLocalhostForTesting)) {
            return@withContext WebReadOutcome.Error(safeUrl, "Blocked unsafe or invalid URL.")
        }

        articleCache.get(safeUrl)?.let { return@withContext WebReadOutcome.Success(it) }

        val request = Request.Builder()
            .url(safeUrl)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept", "text/html,application/xhtml+xml,application/json,text/plain;q=0.9,*/*;q=0.8")
            .get()
            .build()

        val outcome = runCatching {
            httpClient.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                if (!response.isSuccessful) {
                    return@use WebReadOutcome.Error(finalUrl, "HTTP ${response.code} ${response.message}".trim())
                }

                val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                val isSupportedTextType = contentType.isEmpty() ||
                    contentType.contains("html") ||
                    contentType.contains("xml") ||
                    contentType.contains("json") ||
                    contentType.contains("text/plain")
                if (!isSupportedTextType) {
                    return@use WebReadOutcome.Error(finalUrl, "Unsupported content type: $contentType")
                }

                val body = response.body ?: return@use WebReadOutcome.Error(finalUrl, "Empty response body.")
                val rawBytes = body.source().use { source ->
                    source.request(SafeHttpClient.MAX_RESPONSE_BYTES)
                    val buffered = source.buffer
                    val readLen = minOf(buffered.size, SafeHttpClient.MAX_RESPONSE_BYTES)
                    buffered.readByteArray(readLen)
                }
                val rawText = rawBytes.toString(Charsets.UTF_8)
                if (rawText.isBlank()) {
                    return@use WebReadOutcome.Error(finalUrl, "Page returned empty content.")
                }

                val snapshot = if (contentType.contains("json") || contentType.contains("text/plain")) {
                    buildPlainTextSnapshot(finalUrl, rawText)
                } else {
                    buildHtmlSnapshot(finalUrl, rawText, allowLocalhostForTesting)
                }

                if (snapshot == null) {
                    WebReadOutcome.Error(finalUrl, "No readable text found on page.")
                } else {
                    WebReadOutcome.Success(snapshot)
                }
            }
        }.getOrElse { err ->
            WebReadOutcome.Error(safeUrl, err.message ?: err.javaClass.simpleName)
        }

        if (outcome is WebReadOutcome.Success) {
            articleCache.put(safeUrl, outcome.snapshot)
        }
        outcome
    }

    private fun buildPlainTextSnapshot(url: String, text: String): WebPageSnapshot {
        val host = extractHost(url)
        val trimmed = text.trim().take(3_200)
        val article = ExtractedArticle(
            url = url,
            title = host.ifBlank { url },
            siteName = host,
            byline = null,
            publishedDate = null,
            leadImageUrl = null,
            wordCount = trimmed.split(Regex("\\s+")).count { it.isNotBlank() },
            blocks = listOf(ArticleBlock.Paragraph(trimmed))
        )
        return WebPageSnapshot(
            url = url,
            title = article.title,
            siteName = host,
            textContent = trimmed,
            faviconUrls = emptyList(),
            article = article
        )
    }

    private fun buildHtmlSnapshot(
        url: String,
        html: String,
        allowLocalhostForTesting: Boolean
    ): WebPageSnapshot? {
        val doc = Jsoup.parse(html, url)
        val faviconUrls = extractFaviconUrls(doc, url, allowLocalhostForTesting)
        val metaDescription = doc.selectFirst("meta[name=description], meta[property=og:description]")
            ?.attr("content")?.trim().orEmpty()

        val readability = ArticleHtmlExtractor.extract(html = html, pageUrl = url)
        if (readability != null) {
            val combinedText = buildString {
                if (readability.title.isNotBlank()) append(readability.title).append('\n')
                readability.blocks.forEach { block ->
                    val piece = when (block) {
                        is ArticleBlock.Heading -> "## ${block.text}"
                        is ArticleBlock.Paragraph -> block.text
                        is ArticleBlock.Quote -> "> ${block.text}"
                        is ArticleBlock.CodeBlock -> block.text.take(400)
                        is ArticleBlock.ListBlock -> block.items.joinToString("\n") { "- $it" }
                        is ArticleBlock.ImageBlock -> ""
                    }
                    if (piece.isNotBlank()) append(piece).append('\n')
                }
            }.trim().take(3_400)

            val firstParagraph = readability.blocks
                .filterIsInstance<ArticleBlock.Paragraph>()
                .firstOrNull { it.text.isNotBlank() }
                ?.text
                .orEmpty()
            val cleanDesc = metaDescription.ifBlank { firstParagraph }.trim().take(220)

            return WebPageSnapshot(
                url = url,
                title = readability.title,
                siteName = readability.siteName,
                textContent = combinedText,
                faviconUrls = faviconUrls,
                article = readability,
                description = cleanDesc
            )
        }

        // Jsoup fallback for short/minimal valid HTML pages (e.g. example.com with < 25 words)
        doc.select("script, style, noscript, svg, template").remove()
        val pageTitle = doc.title().trim()
            .ifBlank { doc.selectFirst("h1")?.text()?.trim().orEmpty() }
            .ifBlank { extractHost(url) }
        val mainElement = doc.selectFirst("main, article") ?: doc.body()
        val bodyParagraphs = mainElement?.select("h1, h2, h3, p, li")
            ?.mapNotNull { el -> el.text().trim().takeIf { it.length >= 2 } }
            ?.distinct()
            .orEmpty()
        val fallbackBodyText = if (bodyParagraphs.isNotEmpty()) {
            bodyParagraphs.joinToString("\n")
        } else {
            mainElement?.text()?.trim().orEmpty()
        }
        val combined = listOfNotNull(
            metaDescription.takeIf { it.isNotBlank() },
            fallbackBodyText.takeIf { it.isNotBlank() }
        ).joinToString("\n\n").trim().take(3_400)

        if (combined.isBlank() && pageTitle.isBlank() && faviconUrls.isEmpty()) {
            return null
        }

        val effectiveText = combined.ifBlank { pageTitle }
        val blocks = effectiveText.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(30)
            .map { ArticleBlock.Paragraph(it) }
            .ifEmpty { listOf(ArticleBlock.Paragraph(pageTitle)) }
        val siteName = (
            doc.selectFirst("meta[property=og:site_name]")?.attr("content")?.trim()
                ?: doc.selectFirst("meta[name=application-name]")?.attr("content")?.trim()
                ?: doc.selectFirst("meta[name=publisher]")?.attr("content")?.trim()
            )?.takeIf { it.isNotBlank() } ?: extractHost(url)

        val fallbackArticle = ExtractedArticle(
            url = url,
            title = pageTitle,
            siteName = siteName,
            byline = null,
            publishedDate = null,
            leadImageUrl = null,
            wordCount = effectiveText.split(Regex("\\s+")).count { it.isNotBlank() },
            blocks = blocks
        )
        val cleanDesc = metaDescription
            .ifBlank { bodyParagraphs.firstOrNull { !it.equals(pageTitle, ignoreCase = true) }.orEmpty() }
            .trim()
            .take(220)
        return WebPageSnapshot(
            url = url,
            title = pageTitle,
            siteName = siteName,
            textContent = effectiveText,
            faviconUrls = faviconUrls,
            article = fallbackArticle,
            description = cleanDesc
        )
    }

    private fun extractFaviconUrls(
        doc: org.jsoup.nodes.Document,
        baseUrl: String,
        allowLocalhostForTesting: Boolean
    ): List<String> {
        val found = LinkedHashSet<String>()
        val headHtml = doc.head()?.html().orEmpty().ifBlank { doc.html() }
        val prioritized = com.example.favicons.FaviconDomainKey.extractFaviconCandidatesFromHtml(
            htmlHead = headHtml,
            baseUrl = baseUrl
        )
        for (candidate in prioritized) {
            if (UrlSecurityValidator.isSafeUrl(candidate, allowLocalhostForTesting)) {
                found.add(candidate)
            }
        }
        if (found.isEmpty()) {
            runCatching {
                val uri = URI(baseUrl)
                val rootFavicon = "${uri.scheme}://${uri.authority}/favicon.ico"
                if (UrlSecurityValidator.isSafeUrl(rootFavicon, allowLocalhostForTesting)) {
                    found.add(rootFavicon)
                }
            }
        }
        return found.toList().take(4)
    }

    private fun extractHost(url: String): String {
        return runCatching { URI(url).host?.removePrefix("www.").orEmpty() }.getOrDefault("")
    }

    fun clearCache() {
        articleCache.evictAll()
    }
}
