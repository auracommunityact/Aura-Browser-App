package com.example.homepage.discover

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Pure Android XmlPullParser supporting RSS 2.0 and Atom 1.0 syndication feeds.
 * Extracts only publisher-provided headline, concise summary snippet, image URL, and link—
 * never copying full copyrighted article bodies.
 */
object RssAtomFeedParser {

    private val htmlTagRegex = Regex("""<[^>]+>""")
    private val imgSrcRegex = Regex("""<img[^>]+src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val multiSpaceRegex = Regex("""\s+""")

    private val datePatterns = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm Z",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd"
    )

    fun parse(
        xmlContent: String,
        maxItems: Int = 25,
        nowMs: Long = System.currentTimeMillis()
    ): List<ParsedFeedItem> {
        if (xmlContent.isBlank()) return emptyList()
        val sanitizedXml = xmlContent.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(sanitizedXml))

            val results = mutableListOf<ParsedFeedItem>()
            val seenCanonical = HashSet<String>()

            var inItem = false
            var isAtomEntry = false

            var title = ""
            var link = ""
            var description = ""
            var imageUrl: String? = null
            var pubDateRaw = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT && results.size < maxItems) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.orEmpty().lowercase(Locale.US)
                        when {
                            tag == "item" || tag == "entry" -> {
                                inItem = true
                                isAtomEntry = tag == "entry"
                                title = ""
                                link = ""
                                description = ""
                                imageUrl = null
                                pubDateRaw = ""
                            }

                            inItem -> {
                                when (tag) {
                                    "title" -> title = readTextSafely(parser)
                                    "link" -> {
                                        val href = parser.getAttributeValue(null, "href")?.trim().orEmpty()
                                        val rel = parser.getAttributeValue(null, "rel")?.trim().orEmpty()
                                        val type = parser.getAttributeValue(null, "type")?.trim().orEmpty()
                                        if (href.isNotEmpty()) {
                                            if (type.startsWith("image/") && imageUrl == null) {
                                                imageUrl = sanitizeHttpImageUrl(href)
                                            } else if (rel.isEmpty() || rel.equals("alternate", ignoreCase = true)) {
                                                if (link.isEmpty()) link = href
                                            }
                                            skipTagBody(parser)
                                        } else {
                                            val textLink = readTextSafely(parser).trim()
                                            if (textLink.isNotEmpty() && link.isEmpty()) {
                                                link = textLink
                                            }
                                        }
                                    }

                                    "guid" -> {
                                        val guidText = readTextSafely(parser).trim()
                                        if (link.isEmpty() && (guidText.startsWith("https://") || guidText.startsWith("http://"))) {
                                            link = guidText
                                        }
                                    }

                                    "description", "summary" -> {
                                        val raw = readTextSafely(parser)
                                        if (imageUrl == null) {
                                            imageUrl = extractFirstImageFromHtml(raw)
                                        }
                                        if (description.isBlank()) {
                                            description = cleanSnippet(raw)
                                        }
                                    }

                                    "content", "content:encoded" -> {
                                        val raw = readTextSafely(parser)
                                        if (imageUrl == null) {
                                            imageUrl = extractFirstImageFromHtml(raw)
                                        }
                                        if (description.isBlank()) {
                                            description = cleanSnippet(raw)
                                        }
                                    }

                                    "pubdate", "published", "updated", "dc:date" -> {
                                        val rawDate = readTextSafely(parser).trim()
                                        if (pubDateRaw.isBlank() && rawDate.isNotBlank()) {
                                            pubDateRaw = rawDate
                                        }
                                    }

                                    "media:content", "media:thumbnail", "enclosure" -> {
                                        val urlAttr = parser.getAttributeValue(null, "url")?.trim().orEmpty()
                                        val typeAttr = parser.getAttributeValue(null, "type")?.trim().orEmpty()
                                        val mediumAttr = parser.getAttributeValue(null, "medium")?.trim().orEmpty()
                                        val looksImage = tag == "media:thumbnail" ||
                                            mediumAttr.equals("image", ignoreCase = true) ||
                                            typeAttr.startsWith("image/", ignoreCase = true) ||
                                            urlAttr.lowercase(Locale.US).let {
                                                it.contains(".jpg") || it.contains(".jpeg") ||
                                                    it.contains(".png") || it.contains(".webp") ||
                                                    it.contains("ichef.bbci.co.uk") || it.contains("images")
                                            }
                                        if (looksImage && urlAttr.isNotEmpty()) {
                                            val candidate = sanitizeHttpImageUrl(urlAttr)
                                            if (candidate != null && (imageUrl == null || tag == "media:content")) {
                                                imageUrl = candidate
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.orEmpty().lowercase(Locale.US)
                        if (inItem && ((isAtomEntry && tag == "entry") || (!isAtomEntry && tag == "item"))) {
                            inItem = false
                            val cleanTitle = cleanTitle(title)
                            val canonical = CanonicalUrlNormalizer.normalize(link)
                            if (cleanTitle.length >= 6 && canonical != null && seenCanonical.add(canonical)) {
                                val parsedTime = parseDateMillis(pubDateRaw, nowMs)
                                results.add(
                                    ParsedFeedItem(
                                        rawUrl = link.trim(),
                                        canonicalUrl = canonical,
                                        title = cleanTitle,
                                        titleFingerprint = CanonicalUrlNormalizer.computeTitleFingerprint(cleanTitle),
                                        description = description,
                                        imageUrl = imageUrl,
                                        publishedAt = parsedTime
                                    )
                                )
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
            results
        }.getOrDefault(emptyList())
    }

    private fun readTextSafely(parser: XmlPullParser): String {
        return runCatching {
            if (parser.next() == XmlPullParser.TEXT) {
                val text = parser.text.orEmpty()
                parser.nextTag()
                text
            } else {
                ""
            }
        }.getOrDefault("")
    }

    private fun skipTagBody(parser: XmlPullParser) {
        runCatching {
            if (parser.eventType != XmlPullParser.START_TAG) return
            var depth = 1
            while (depth > 0) {
                when (parser.next()) {
                    XmlPullParser.START_TAG -> depth++
                    XmlPullParser.END_TAG -> depth--
                    XmlPullParser.END_DOCUMENT -> depth = 0
                }
            }
        }
    }

    private fun cleanTitle(raw: String): String {
        val noTags = htmlTagRegex.replace(raw, " ")
        return multiSpaceRegex.replace(decodeEntities(noTags).trim(), " ").take(200)
    }

    private fun cleanSnippet(raw: String): String {
        val noTags = htmlTagRegex.replace(raw, " ")
        val decoded = multiSpaceRegex.replace(decodeEntities(noTags).trim(), " ")
        return if (decoded.length > 220) {
            decoded.take(217).trimEnd() + "…"
        } else {
            decoded
        }
    }

    private fun extractFirstImageFromHtml(html: String): String? {
        val match = imgSrcRegex.find(html) ?: return null
        return sanitizeHttpImageUrl(match.groupValues[1])
    }

    private fun sanitizeHttpImageUrl(raw: String?): String? {
        val trimmed = decodeEntities(raw.orEmpty().trim())
        if (trimmed.isEmpty()) return null
        val normalized = if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
        return if (normalized.startsWith("https://", ignoreCase = true) ||
            normalized.startsWith("http://", ignoreCase = true)
        ) {
            normalized
        } else {
            null
        }
    }

    internal fun parseDateMillis(raw: String, fallbackMs: Long): Long {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return fallbackMs
        for (pattern in datePatterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = true
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(trimmed)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) {
                return parsed.coerceAtMost(fallbackMs + 60_000L)
            }
        }
        return fallbackMs
    }

    private fun decodeEntities(input: String): String {
        if (!input.contains('&')) return input
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&rdquo;", "”")
            .replace("&ldquo;", "“")
            .replace("&#8217;", "’")
            .replace("&#8216;", "‘")
            .replace("&#8220;", "“")
            .replace("&#8221;", "”")
            .replace("&#8211;", "–")
            .replace("&#8212;", "—")
    }
}
