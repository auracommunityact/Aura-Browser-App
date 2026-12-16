package com.example.reader

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Pure-Kotlin Readability-grade HTML article extractor and HTTP fallback fetcher.
 *
 * Security & correctness invariants:
 * - Only accepts `http://` and `https://` URLs (never `file:`, `javascript:`, `content:`, `data:`).
 * - Caps downloaded response body to 2 MB to prevent memory exhaustion.
 * - Strips scripts, styles, nav/header/footer/aside/form/iframe/svg noise before extracting text.
 * - Decodes HTML entities cleanly and sanitizes image URLs to `http`/`https` only.
 */
object ArticleHtmlExtractor {

    private const val MAX_HTML_BYTES = 2 * 1024 * 1024
    private const val MIN_ARTICLE_WORDS = 25

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val COMMENT_RE = Regex("<!--.*?-->", setOf(RegexOption.DOT_MATCHES_ALL))
    private val NOISE_BLOCK_RE = Regex(
        "<(script|style|noscript|svg|canvas|iframe|form|nav|footer|aside|template|dialog|menu)\\b[^>]*>.*?</\\1>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val HEADER_TAG_RE = Regex(
        "<header\\b[^>]*>.*?</header>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val ARTICLE_CONTAINER_RE = Regex(
        "<(article|main)\\b[^>]*>(.*?)</\\1>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val BODY_RE = Regex(
        "<body\\b[^>]*>(.*?)</body>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val TITLE_TAG_RE = Regex(
        "<title\\b[^>]*>(.*?)</title>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val H1_TAG_RE = Regex(
        "<h1\\b[^>]*>(.*?)</h1>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val META_TAG_RE = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val ATTR_RE = Regex(
        """([a-zA-Z0-9_:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))"""
    )
    private val BLOCK_ELEMENT_RE = Regex(
        "<(h[1-4]|p|blockquote|pre|ul|ol|figure)\\b[^>]*>(.*?)</\\1>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val LI_RE = Regex(
        "<li\\b[^>]*>(.*?)</li>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val IMG_TAG_RE = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val FIGCAPTION_RE = Regex(
        "<figcaption\\b[^>]*>(.*?)</figcaption>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val ANCHOR_RE = Regex(
        "<a\\b[^>]*>(.*?)</a>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val STRIP_TAGS_RE = Regex("<[^>]+>")
    private val WHITESPACE_RE = Regex("[ \\t\\r\\n]+")
    private val NUMERIC_ENTITY_RE = Regex("&#(x?[0-9a-fA-F]+);")

    suspend fun fetchAndExtract(
        pageUrl: String,
        fallbackTitle: String = "",
        client: OkHttpClient = httpClient
    ): ExtractedArticle? = withContext(Dispatchers.IO) {
        val safeUrl = resolveSafeHttpUrl(pageUrl, pageUrl) ?: return@withContext null
        val request = Request.Builder()
            .url(safeUrl)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
            .get()
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                if (contentType.isNotEmpty() && !contentType.contains("html") && !contentType.contains("xml")) {
                    return@use null
                }
                val body = response.body ?: return@use null
                val rawBytes = body.source().use { source ->
                    source.request(MAX_HTML_BYTES.toLong())
                    val buffered = source.buffer
                    val readLen = minOf(buffered.size, MAX_HTML_BYTES.toLong())
                    buffered.readByteArray(readLen)
                }
                val html = rawBytes.toString(Charsets.UTF_8)
                extract(html = html, pageUrl = response.request.url.toString(), fallbackTitle = fallbackTitle)
            }
        }.getOrNull()
    }

    /**
     * Pure deterministic Readability-style HTML extraction usable both at runtime and in unit tests.
     */
    fun extract(
        html: String,
        pageUrl: String,
        fallbackTitle: String = ""
    ): ExtractedArticle? {
        if (html.isBlank()) return null

        val metaMap = parseMetaTags(html)
        val noComments = COMMENT_RE.replace(html, " ")
        val cleanedFull = NOISE_BLOCK_RE.replace(noComments, " ")

        val rawTitle = metaMap["og:title"]
            ?: metaMap["twitter:title"]
            ?: H1_TAG_RE.find(cleanedFull)?.groupValues?.getOrNull(1)?.let(::stripAndClean)
            ?: TITLE_TAG_RE.find(cleanedFull)?.groupValues?.getOrNull(1)?.let(::stripAndClean)
            ?: fallbackTitle.trim()

        val title = rawTitle.ifBlank { extractHost(pageUrl) }
        val byline = (metaMap["author"] ?: metaMap["article:author"])?.takeIf { it.isNotBlank() }
        val publishedDate = (
            metaMap["article:published_time"]
                ?: metaMap["pubdate"]
                ?: metaMap["publish-date"]
                ?: metaMap["date"]
            )?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
                val isoMatch = Regex("""^(\d{4}-\d{2}-\d{2})T""").find(raw)
                isoMatch?.groupValues?.getOrNull(1) ?: raw
            }
        val siteName = (metaMap["og:site_name"] ?: metaMap["application-name"])
            ?.takeIf { it.isNotBlank() }
            ?: extractHost(pageUrl)
        val leadImageUrl = (metaMap["og:image"] ?: metaMap["twitter:image"])
            ?.let { resolveSafeHttpUrl(it, pageUrl) }

        val contentScope = selectBestContentScope(cleanedFull)
        val blocks = mutableListOf<ArticleBlock>()
        val seenKeys = LinkedHashSet<String>()

        fun addUnique(key: String, block: ArticleBlock) {
            if (blocks.size >= 240) return
            if (seenKeys.add(key)) {
                blocks.add(block)
            }
        }

        for (match in BLOCK_ELEMENT_RE.findAll(contentScope)) {
            val tag = match.groupValues[1].lowercase(Locale.US)
            val inner = match.groupValues[2]
            when (tag) {
                "h1", "h2", "h3", "h4" -> {
                    val text = stripAndClean(inner)
                    if (text.length >= 2 && !text.equals(title, ignoreCase = true)) {
                        val level = tag.removePrefix("h").toIntOrNull()?.coerceIn(1, 4) ?: 2
                        addUnique("h:${text.take(100)}", ArticleBlock.Heading(level, text))
                    }
                }
                "p" -> {
                    val text = stripAndClean(inner)
                    if (text.length >= 24 && computeLinkDensity(inner, text.length) < 0.72f) {
                        addUnique("p:${text.take(120)}", ArticleBlock.Paragraph(text))
                    }
                }
                "blockquote" -> {
                    val text = stripAndClean(inner)
                    if (text.length >= 16) {
                        addUnique("q:${text.take(120)}", ArticleBlock.Quote(text))
                    }
                }
                "pre" -> {
                    val codeText = decodeEntities(STRIP_TAGS_RE.replace(inner, "")).trim()
                    if (codeText.length >= 4) {
                        addUnique("c:${codeText.take(120)}", ArticleBlock.CodeBlock(codeText.take(4000)))
                    }
                }
                "ul", "ol" -> {
                    val items = LI_RE.findAll(inner)
                        .map { stripAndClean(it.groupValues[1]) }
                        .filter { it.length >= 3 }
                        .take(40)
                        .toList()
                    val combinedLen = items.sumOf { it.length }
                    if (items.isNotEmpty() && computeLinkDensity(inner, combinedLen) < 0.75f) {
                        addUnique(
                            "l:${items.first().take(100)}",
                            ArticleBlock.ListBlock(ordered = tag == "ol", items = items)
                        )
                    }
                }
                "figure" -> {
                    val imgTag = IMG_TAG_RE.find(inner)?.value
                    val attrs = imgTag?.let(::parseAttributes).orEmpty()
                    val src = (attrs["src"] ?: attrs["data-src"])
                        ?.let { resolveSafeHttpUrl(it, pageUrl) }
                    if (src != null) {
                        val caption = FIGCAPTION_RE.find(inner)?.groupValues?.getOrNull(1)
                            ?.let(::stripAndClean)
                            ?.ifBlank { attrs["alt"].orEmpty().trim() }
                            ?: attrs["alt"].orEmpty().trim()
                        addUnique("i:$src", ArticleBlock.ImageBlock(url = src, caption = caption))
                    }
                }
            }
        }

        val wordCount = blocks.sumOf { block ->
            when (block) {
                is ArticleBlock.Heading -> countWords(block.text)
                is ArticleBlock.Paragraph -> countWords(block.text)
                is ArticleBlock.Quote -> countWords(block.text)
                is ArticleBlock.CodeBlock -> countWords(block.text)
                is ArticleBlock.ListBlock -> block.items.sumOf(::countWords)
                is ArticleBlock.ImageBlock -> 0
            }
        }

        if (blocks.isEmpty() || wordCount < MIN_ARTICLE_WORDS) {
            return null
        }

        return ExtractedArticle(
            url = pageUrl,
            title = title,
            siteName = siteName,
            byline = byline,
            publishedDate = publishedDate,
            leadImageUrl = leadImageUrl,
            wordCount = wordCount,
            blocks = blocks
        )
    }

    private fun selectBestContentScope(cleanedHtml: String): String {
        val candidates = ARTICLE_CONTAINER_RE.findAll(cleanedHtml)
            .map { it.groupValues[2] }
            .toList()
        val bestArticle = candidates.maxByOrNull { candidate ->
            val stripped = stripAndClean(candidate)
            stripped.length
        }
        if (bestArticle != null && stripAndClean(bestArticle).length >= 160) {
            return bestArticle
        }
        val body = BODY_RE.find(cleanedHtml)?.groupValues?.getOrNull(1) ?: cleanedHtml
        return HEADER_TAG_RE.replace(body, " ")
    }

    private fun parseMetaTags(html: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (match in META_TAG_RE.findAll(html)) {
            val attrs = parseAttributes(match.value)
            val key = (attrs["property"] ?: attrs["name"])?.lowercase(Locale.US)?.trim()
            val content = attrs["content"]?.let(::decodeEntities)?.let(::collapseWhitespace)
            if (!key.isNullOrBlank() && !content.isNullOrBlank() && !map.containsKey(key)) {
                map[key] = content
            }
        }
        return map
    }

    private fun parseAttributes(tag: String): Map<String, String> {
        val attrs = LinkedHashMap<String, String>()
        for (m in ATTR_RE.findAll(tag)) {
            val name = m.groupValues[1].lowercase(Locale.US)
            val value = m.groupValues[2].ifEmpty {
                m.groupValues[3].ifEmpty { m.groupValues[4] }
            }
            attrs[name] = value
        }
        return attrs
    }

    private fun computeLinkDensity(innerHtml: String, totalTextLen: Int): Float {
        if (totalTextLen <= 0) return 1f
        val linkChars = ANCHOR_RE.findAll(innerHtml).sumOf { stripAndClean(it.groupValues[1]).length }
        return linkChars.toFloat() / totalTextLen.toFloat()
    }

    private fun stripAndClean(htmlFragment: String): String {
        val noTags = STRIP_TAGS_RE.replace(htmlFragment, " ")
        return collapseWhitespace(decodeEntities(noTags))
    }

    private fun collapseWhitespace(text: String): String {
        return WHITESPACE_RE.replace(text.replace('\u00A0', ' '), " ").trim()
    }

    private fun decodeEntities(input: String): String {
        val named = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&rdquo;", "”")
            .replace("&ldquo;", "“")
            .replace("&hellip;", "…")

        return NUMERIC_ENTITY_RE.replace(named) { match ->
            val raw = match.groupValues[1]
            val codePoint = runCatching {
                if (raw.startsWith("x", ignoreCase = true)) {
                    raw.substring(1).toInt(16)
                } else {
                    raw.toInt(10)
                }
            }.getOrNull()
            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                String(Character.toChars(codePoint))
            } else {
                match.value
            }
        }
    }

    internal fun resolveSafeHttpUrl(rawUrl: String, baseUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val base = URI(baseUrl.trim())
            val resolved = base.resolve(trimmed)
            val scheme = resolved.scheme?.lowercase(Locale.US)
            if (scheme == "https" || scheme == "http") {
                resolved.toString()
            } else {
                null
            }
        }.getOrNull()
    }

    internal fun extractHost(url: String): String {
        return runCatching {
            URI(url.trim()).host?.removePrefix("www.").orEmpty()
        }.getOrDefault("").ifBlank { url }
    }

    private fun countWords(text: String): Int {
        if (text.isBlank()) return 0
        return text.trim().split(WHITESPACE_RE).count { it.isNotBlank() }
    }
}
