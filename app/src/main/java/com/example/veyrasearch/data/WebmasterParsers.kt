package com.example.veyrasearch.data

import android.net.Uri
import com.example.ai.browsing.UrlSecurityValidator
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.IDN
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/**
 * Canonical domain normalization and SSRF-safe scope validation for VEYRA Webmaster Console.
 */
object WebmasterDomainNormalizer {
    private val DOMAIN_REGEX =
        Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$")
    private val IPV4_LITERAL_REGEX = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$")

    fun normalizeDomain(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val candidateUrl = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val parsedUri = runCatching { URI(candidateUrl) }.getOrNull() ?: return null
        val scheme = parsedUri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return null
        if (!parsedUri.userInfo.isNullOrBlank()) return null

        val rawHost = (
            parsedUri.host
                ?: parsedUri.rawAuthority
                    ?.takeIf { it.isNotBlank() && !it.contains('@') && !it.contains('[') && !it.contains(']') }
                    ?.substringBefore(':')
            )?.trim()?.trimEnd('.') ?: return null
        if (rawHost.isBlank()) return null

        val asciiHost = runCatching {
            IDN.toASCII(rawHost, IDN.ALLOW_UNASSIGNED)
        }.getOrNull()?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return null

        if (asciiHost.length < 3 || asciiHost.length > 253) return null
        if (
            asciiHost == "localhost" ||
            asciiHost.endsWith(".local") ||
            asciiHost.endsWith(".internal") ||
            asciiHost == "metadata.google.internal"
        ) {
            return null
        }
        if (
            IPV4_LITERAL_REGEX.matches(asciiHost) ||
            asciiHost.contains(':') ||
            asciiHost.all { it.isDigit() }
        ) {
            return null
        }
        if (!DOMAIN_REGEX.matches(asciiHost)) return null
        val tld = asciiHost.substringAfterLast('.')
        if (tld.length < 2 || tld.all { it.isDigit() }) return null
        return asciiHost
    }

    fun deterministicWebsiteId(domainInput: String): String {
        val canonical = normalizeDomain(domainInput)
            ?: domainInput.trim().trimEnd('.').lowercase(Locale.ROOT).removePrefix("www.")
        val hash = WebmasterTokenCrypto.sha256Hex("veyra-site:$canonical")
        return "site_${hash.take(32)}"
    }

    fun isHostWithinDomainScope(candidateHost: String, rootDomain: String): Boolean {
        val cleanHost = candidateHost.trim().trimEnd('.').lowercase(Locale.ROOT)
        val cleanRoot = rootDomain.trim().trimEnd('.').lowercase(Locale.ROOT)
        if (cleanHost.isBlank() || cleanRoot.isBlank()) return false
        return cleanHost == cleanRoot || cleanHost.endsWith(".$cleanRoot")
    }

    fun isUrlWithinVerifiedDomain(
        rawUrl: String,
        normalizedDomain: String,
        allowLocalhostForTesting: Boolean = false
    ): Boolean {
        val trimmed = rawUrl.trim()
        if (!UrlSecurityValidator.isSafeUrl(trimmed, allowLocalhostForTesting)) return false
        if (allowLocalhostForTesting) return true
        val host = runCatching { URI(trimmed).host }.getOrNull().orEmpty()
        return isHostWithinDomainScope(host, normalizedDomain)
    }

    fun resolveCandidateUrl(rawInput: String, normalizedDomain: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return null
        return when {
            trimmed.startsWith("/") -> "https://$normalizedDomain$trimmed"
            trimmed.contains("://") -> trimmed
            else -> "https://$normalizedDomain/$trimmed"
        }
    }
}

/**
 * Cryptographically random Webmaster token generator + SHA-256 hash helpers.
 * Only [sha256Hex] hashes are persisted in Cloud Firestore; plaintext tokens remain strictly
 * on-device in the owner's local vault.
 */
object WebmasterTokenCrypto {
    private val secureRandom = SecureRandom()

    fun generateVerificationToken(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return "veyra-verify-$hex"
    }

    fun sha256Hex(rawValue: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(rawValue.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun matchesTokenHash(rawToken: String, expectedSha256Hex: String): Boolean {
        val cleanExpected = expectedSha256Hex.trim().lowercase(Locale.ROOT)
        if (cleanExpected.length != 64) return false
        val actual = sha256Hex(rawToken.trim()).toByteArray(Charsets.UTF_8)
        val expected = cleanExpected.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(actual, expected)
    }
}

data class RobotsPolicy(
    val matchedAgent: String,
    val allowRules: List<String>,
    val disallowRules: List<String>,
    val crawlDelaySeconds: Int?,
    val sitemaps: List<String>
)

/**
 * RFC 9309 compliant robots.txt parser & evaluator targeting VEYRABot/1.0 (with * fallback).
 */
object RobotsTxtParser {
    private const val CRAWLER_TOKEN = "veyrabot"

    private data class AgentGroup(
        val agents: MutableList<String> = mutableListOf(),
        val allow: MutableList<String> = mutableListOf(),
        val disallow: MutableList<String> = mutableListOf(),
        var crawlDelaySeconds: Int? = null
    )

    fun parse(rawText: String, rootDomain: String? = null): RobotsPolicy {
        val groups = mutableListOf<AgentGroup>()
        val sitemaps = linkedSetOf<String>()
        var currentGroup: AgentGroup? = null
        var lastWasUserAgent = false

        rawText.lineSequence().forEach { rawLine ->
            val clean = rawLine.substringBefore('#').trim()
            if (clean.isEmpty()) {
                lastWasUserAgent = false
                return@forEach
            }
            val colonIdx = clean.indexOf(':')
            if (colonIdx <= 0) return@forEach

            val field = clean.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
            val value = clean.substring(colonIdx + 1).trim()

            when (field) {
                "sitemap" -> {
                    if (value.isNotEmpty()) {
                        if (rootDomain == null) {
                            sitemaps.add(value)
                        } else if (WebmasterDomainNormalizer.isUrlWithinVerifiedDomain(value, rootDomain)) {
                            sitemaps.add(value)
                        }
                    }
                    lastWasUserAgent = false
                }

                "user-agent" -> {
                    if (currentGroup == null || !lastWasUserAgent) {
                        currentGroup = AgentGroup().also { groups.add(it) }
                    }
                    if (value.isNotEmpty()) {
                        currentGroup.agents.add(value.lowercase(Locale.ROOT))
                    }
                    lastWasUserAgent = true
                }

                "allow" -> {
                    lastWasUserAgent = false
                    if (value.isNotEmpty()) currentGroup?.allow?.add(value)
                }

                "disallow" -> {
                    lastWasUserAgent = false
                    if (value.isNotEmpty()) currentGroup?.disallow?.add(value)
                }

                "crawl-delay" -> {
                    lastWasUserAgent = false
                    val seconds = value.toDoubleOrNull()
                    if (seconds != null && seconds >= 0.0) {
                        currentGroup?.crawlDelaySeconds = seconds.toInt().coerceIn(0, 86400)
                    }
                }

                else -> lastWasUserAgent = false
            }
        }

        val specificGroups = groups.filter { grp ->
            grp.agents.any { it == CRAWLER_TOKEN || it == "$CRAWLER_TOKEN/1.0" }
        }
        val activeGroups = specificGroups.ifEmpty {
            groups.filter { "*" in it.agents }
        }

        val allow = linkedSetOf<String>()
        val disallow = linkedSetOf<String>()
        var crawlDelay: Int? = null

        activeGroups.forEach { grp ->
            allow.addAll(grp.allow)
            disallow.addAll(grp.disallow)
            grp.crawlDelaySeconds?.let { d ->
                crawlDelay = crawlDelay?.let { maxOf(it, d) } ?: d
            }
        }

        val matchedAgent = when {
            specificGroups.isNotEmpty() -> "VEYRABot"
            activeGroups.isNotEmpty() -> "*"
            else -> "default-allow"
        }

        return RobotsPolicy(
            matchedAgent = matchedAgent,
            allowRules = allow.toList(),
            disallowRules = disallow.toList(),
            crawlDelaySeconds = crawlDelay,
            sitemaps = sitemaps.toList()
        )
    }

    fun isUrlAllowed(policy: RobotsPolicy, targetUrl: String): Boolean {
        val uri = runCatching { Uri.parse(targetUrl) }.getOrNull() ?: return false
        val pathWithQuery = buildString {
            append(uri.encodedPath?.takeIf { it.isNotEmpty() } ?: "/")
            if (!uri.encodedQuery.isNullOrEmpty()) {
                append("?")
                append(uri.encodedQuery)
            }
        }

        var bestMatchLen = -1
        var bestIsAllow = true

        policy.disallowRules.forEach { pattern ->
            if (pattern.isNotEmpty() && compilePattern(pattern).containsMatchIn(pathWithQuery)) {
                if (pattern.length > bestMatchLen) {
                    bestMatchLen = pattern.length
                    bestIsAllow = false
                }
            }
        }

        policy.allowRules.forEach { pattern ->
            if (pattern.isNotEmpty() && compilePattern(pattern).containsMatchIn(pathWithQuery)) {
                if (pattern.length >= bestMatchLen) {
                    bestMatchLen = pattern.length
                    bestIsAllow = true
                }
            }
        }

        return bestIsAllow
    }

    private fun compilePattern(pattern: String): Regex {
        val anchored = pattern.endsWith("$")
        val raw = if (anchored) pattern.dropLast(1) else pattern
        val sb = StringBuilder("^")
        raw.forEach { ch ->
            when (ch) {
                '*' -> sb.append(".*")
                '.', '+', '?', '^', '$', '(', ')', '[', ']', '{', '}', '|', '\\' -> {
                    sb.append('\\').append(ch)
                }
                else -> sb.append(ch)
            }
        }
        if (anchored) sb.append("$")
        return Regex(sb.toString())
    }
}

enum class SitemapDocumentKind {
    URLSET,
    SITEMAP_INDEX
}

data class SitemapUrlEntry(
    val loc: String,
    val canonicalUrl: String,
    val lastmod: String? = null
)

data class ParsedSitemapDocument(
    val kind: SitemapDocumentKind,
    val childSitemaps: List<SitemapUrlEntry> = emptyList(),
    val urls: List<SitemapUrlEntry> = emptyList()
)

/**
 * XXE-safe XML sitemap & sitemapindex parser filtering entries strictly to the verified domain.
 */
object SitemapXmlParser {
    private val DOCTYPE_OR_ENTITY_REGEX = Regex("<!DOCTYPE\\b|<!ENTITY\\b", RegexOption.IGNORE_CASE)

    fun parse(xmlText: String, rootDomain: String): ParsedSitemapDocument {
        val clean = xmlText.trim()
        require(clean.isNotEmpty()) { "Sitemap XML cannot be empty." }
        if (DOCTYPE_OR_ENTITY_REGEX.containsMatchIn(clean)) {
            throw SecurityException("XML DOCTYPE and ENTITY declarations are forbidden.")
        }

        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val parser = factory.newPullParser().apply {
            setInput(StringReader(clean))
        }

        var kind: SitemapDocumentKind? = null
        val urls = mutableListOf<SitemapUrlEntry>()
        val childSitemaps = mutableListOf<SitemapUrlEntry>()
        val seenLocs = linkedSetOf<String>()

        var insideEntryTag: String? = null
        var currentLoc: String? = null
        var currentLastmod: String? = null
        var currentTextTag: String? = null

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name?.lowercase(Locale.ROOT).orEmpty()
                    when (name) {
                        "urlset" -> kind = kind ?: SitemapDocumentKind.URLSET
                        "sitemapindex" -> kind = kind ?: SitemapDocumentKind.SITEMAP_INDEX
                        "url" -> {
                            insideEntryTag = "url"
                            currentLoc = null
                            currentLastmod = null
                        }
                        "sitemap" -> {
                            insideEntryTag = "sitemap"
                            currentLoc = null
                            currentLastmod = null
                        }
                        "loc", "lastmod" -> {
                            if (insideEntryTag != null) currentTextTag = name
                        }
                    }
                }

                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (insideEntryTag != null && text.isNotEmpty()) {
                        when (currentTextTag) {
                            "loc" -> currentLoc = (currentLoc.orEmpty() + text).trim()
                            "lastmod" -> currentLastmod = (currentLastmod.orEmpty() + text).trim()
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val name = parser.name?.lowercase(Locale.ROOT).orEmpty()
                    if (name == currentTextTag) {
                        currentTextTag = null
                    }
                    if (name == "url" && insideEntryTag == "url") {
                        val loc = currentLoc?.trim().orEmpty()
                        if (loc.isNotEmpty() &&
                            WebmasterDomainNormalizer.isUrlWithinVerifiedDomain(loc, rootDomain) &&
                            seenLocs.add(loc)
                        ) {
                            urls.add(
                                SitemapUrlEntry(
                                    loc = loc,
                                    canonicalUrl = loc,
                                    lastmod = currentLastmod?.takeIf { it.isNotBlank() }
                                )
                            )
                        }
                        insideEntryTag = null
                    } else if (name == "sitemap" && insideEntryTag == "sitemap") {
                        val loc = currentLoc?.trim().orEmpty()
                        if (loc.isNotEmpty() &&
                            WebmasterDomainNormalizer.isUrlWithinVerifiedDomain(loc, rootDomain) &&
                            seenLocs.add(loc)
                        ) {
                            childSitemaps.add(
                                SitemapUrlEntry(
                                    loc = loc,
                                    canonicalUrl = loc,
                                    lastmod = currentLastmod?.takeIf { it.isNotBlank() }
                                )
                            )
                        }
                        insideEntryTag = null
                    }
                }
            }
            eventType = parser.next()
        }

        val resolvedKind = kind
            ?: throw IllegalArgumentException("Document is neither a valid <urlset> nor <sitemapindex>.")

        return ParsedSitemapDocument(
            kind = resolvedKind,
            childSitemaps = childSitemaps,
            urls = urls
        )
    }
}
