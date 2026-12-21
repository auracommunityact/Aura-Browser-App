package com.example.veyrasearch.data

import android.net.Uri
import com.example.ai.browsing.SafeHttpClient
import com.example.ai.browsing.UrlSecurityValidator
import com.example.veyrasearch.model.SubmittedWebsiteRecord
import com.example.veyrasearch.model.VeyraDiscoveryCard
import com.example.veyrasearch.model.VeyraDiscoveryTopic
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchFilters
import com.example.veyrasearch.model.VeyraImageResult
import com.example.veyrasearch.model.VeyraIndexStats
import com.example.veyrasearch.model.VeyraNewsResult
import com.example.veyrasearch.model.VeyraWebResult
import com.example.veyrasearch.model.WebmasterVerificationMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

sealed interface VeyraSearchApiResponse {
    data class Success(
        val webResults: List<VeyraWebResult> = emptyList(),
        val imageResults: List<VeyraImageResult> = emptyList(),
        val newsResults: List<VeyraNewsResult> = emptyList(),
        val totalResults: Int = 0,
        val page: Int = 1,
        val totalPages: Int = 1,
        val hasNextPage: Boolean = false
    ) : VeyraSearchApiResponse

    data object Empty : VeyraSearchApiResponse
    data class NotConfigured(val reason: String) : VeyraSearchApiResponse
    data class Error(val message: String) : VeyraSearchApiResponse
}

/**
 * Clean backend contract for VEYRA Search's independent crawling & indexing engine.
 * Intentionally excludes Google, Bing, DuckDuckGo, Brave, and Yandex providers.
 */
interface VeyraSearchApiClient {
    val isConfigured: Boolean
    suspend fun search(
        query: String,
        category: VeyraSearchCategory,
        filters: VeyraSearchFilters,
        page: Int
    ): VeyraSearchApiResponse

    suspend fun suggest(query: String): List<String> = emptyList()

    suspend fun fetchIndexStats(): VeyraIndexStats? = null
}

/**
 * Honest unconfigured client for Phase 1 when no VEYRA Search API server endpoint
 * is provisioned. Never fabricates mock search results or calls third-party engines.
 */
class UnconfiguredVeyraSearchApiClient : VeyraSearchApiClient {
    override val isConfigured: Boolean = false

    override suspend fun search(
        query: String,
        category: VeyraSearchCategory,
        filters: VeyraSearchFilters,
        page: Int
    ): VeyraSearchApiResponse {
        return VeyraSearchApiResponse.NotConfigured(
            reason = "The independent VEYRA Search Index API is not connected yet in this Phase 1 release. " +
                "Your query, category (${category.label}), and filter preferences are ready for the live VEYRA backend."
        )
    }
}

/**
 * Ready-to-connect REST client for the independent VEYRA Search Index API (`SafeHttpClient`-backed).
 */
class HttpVeyraSearchApiClient(
    private val baseUrl: String,
    private val allowLocalhostForTesting: Boolean = false,
    private val httpClient: OkHttpClient = SafeHttpClient.buildClient(allowLocalhostForTesting)
) : VeyraSearchApiClient {

    override val isConfigured: Boolean = baseUrl.trim().isNotBlank() &&
        UrlSecurityValidator.isSafeUrl(baseUrl.trim(), allowLocalhostForTesting)

    override suspend fun search(
        query: String,
        category: VeyraSearchCategory,
        filters: VeyraSearchFilters,
        page: Int
    ): VeyraSearchApiResponse = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext VeyraSearchApiResponse.Empty
        if (!isConfigured) {
            return@withContext VeyraSearchApiResponse.NotConfigured(
                "No valid VEYRA Search Index base URL is configured."
            )
        }

        val endpointUri = runCatching {
            Uri.parse(baseUrl.trim().trimEnd('/'))
                .buildUpon()
                .appendPath("v1")
                .appendPath("search")
                .appendQueryParameter("q", cleanQuery)
                .appendQueryParameter("category", category.name.lowercase(Locale.ROOT))
                .appendQueryParameter("page", page.coerceAtLeast(1).toString())
                .appendQueryParameter("limit", DEFAULT_PAGE_SIZE.toString())
                .appendQueryParameter("safe", filters.safeSearch.name.lowercase(Locale.ROOT))
                .appendQueryParameter("time", filters.timeRange.name.lowercase(Locale.ROOT))
                .appendQueryParameter("sort", filters.sortOrder.name.lowercase(Locale.ROOT))
                .appendQueryParameter("region", filters.regionCode)
                .build()
                .toString()
        }.getOrNull() ?: return@withContext VeyraSearchApiResponse.Error("Unable to construct search request URL.")

        if (!UrlSecurityValidator.isSafeUrl(endpointUri, allowLocalhostForTesting)) {
            return@withContext VeyraSearchApiResponse.Error("Blocked unsafe search endpoint URL.")
        }

        val request = Request.Builder()
            .url(endpointUri)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "VEYRA-Search-Client/1.0")
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val serverError = runCatching {
                        JSONObject(body).optString("error").trim()
                    }.getOrNull()?.takeIf { it.isNotEmpty() }
                    return@use VeyraSearchApiResponse.Error(
                        serverError ?: "VEYRA Search API returned HTTP ${response.code}."
                    )
                }
                if (body.isBlank()) return@use VeyraSearchApiResponse.Empty
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return@use VeyraSearchApiResponse.Error("Malformed response from VEYRA Search API.")
                parseApiPayload(json, category, page)
            }
        }.getOrElse { err ->
            VeyraSearchApiResponse.Error("Could not reach VEYRA Search API: ${err.message ?: err.javaClass.simpleName}")
        }
    }

    override suspend fun suggest(query: String): List<String> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2 || !isConfigured) return@withContext emptyList()
        val endpointUri = runCatching {
            Uri.parse(baseUrl.trim().trimEnd('/'))
                .buildUpon()
                .appendPath("v1")
                .appendPath("search")
                .appendPath("suggest")
                .appendQueryParameter("q", cleanQuery)
                .build()
                .toString()
        }.getOrNull() ?: return@withContext emptyList()
        if (!UrlSecurityValidator.isSafeUrl(endpointUri, allowLocalhostForTesting)) {
            return@withContext emptyList()
        }
        val request = Request.Builder()
            .url(endpointUri)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "VEYRA-Search-Client/1.0")
            .get()
            .build()
        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@use emptyList()
                val arr = JSONObject(body).optJSONArray("suggestions") ?: return@use emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    override suspend fun fetchIndexStats(): VeyraIndexStats? = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext null
        val endpointUri = runCatching {
            Uri.parse(baseUrl.trim().trimEnd('/'))
                .buildUpon()
                .appendPath("v1")
                .appendPath("index")
                .appendPath("stats")
                .build()
                .toString()
        }.getOrNull() ?: return@withContext null
        if (!UrlSecurityValidator.isSafeUrl(endpointUri, allowLocalhostForTesting)) {
            return@withContext null
        }
        val request = Request.Builder()
            .url(endpointUri)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "VEYRA-Search-Client/1.0")
            .get()
            .build()
        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                val json = JSONObject(body)
                VeyraIndexStats(
                    indexedPagesCount = json.optInt("indexedPagesCount", 0),
                    queuedCrawlJobs = json.optInt("queuedCrawlJobs", 0),
                    crawlingJobsCount = json.optInt("crawlingJobsCount", 0),
                    failedJobsCount = json.optInt("failedJobsCount", 0),
                    blockedJobsCount = json.optInt("blockedJobsCount", 0),
                    noindexJobsCount = json.optInt("noindexJobsCount", 0),
                    discoveredJobsCount = json.optInt("discoveredJobsCount", 0),
                    sitemapsCount = json.optInt("sitemapsCount", 0),
                    status = json.optString("status", "operational")
                )
            }
        }.getOrNull()
    }

    private fun parseApiPayload(
        json: JSONObject,
        category: VeyraSearchCategory,
        requestedPage: Int
    ): VeyraSearchApiResponse {
        val page = json.optInt("page", requestedPage).coerceAtLeast(1)
        val totalPages = json.optInt("totalPages", 1).coerceAtLeast(1)
        val hasNextPage = json.optBoolean("hasNextPage", page < totalPages)
        val arr = json.optJSONArray("results") ?: json.optJSONArray("items") ?: JSONArray()
        val totalResults = json.optInt("totalResults", arr.length()).coerceAtLeast(0)

        return when (category) {
            VeyraSearchCategory.WEB -> {
                val seenCanonicalKeys = HashSet<String>()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val url = obj.optString("url").trim()
                            .takeIf { UrlSecurityValidator.isSafeUrl(it, allowLocalhostForTesting) }
                            ?: continue
                        val canonicalUrl = obj.optString("canonicalUrl").trim()
                            .takeIf { it.isNotEmpty() }
                        val dedupeKey = normalizeDedupeKey(canonicalUrl ?: url)
                        if (!seenCanonicalKeys.add(dedupeKey)) continue
                        val title = obj.optString("title").trim().ifBlank { url }
                        val domain = obj.optString("domain").trim()
                            .ifBlank { Uri.parse(url).host?.removePrefix("www.").orEmpty() }
                        val description = obj.optString("description").trim()
                        val snippet = obj.optString("snippet").trim()
                            .ifBlank { description }
                        val lastCrawledAt = obj.optString("lastCrawledAt")
                            .takeIf { it.isNotBlank() && it != "null" }
                        val publishedAt = obj.optString("publishedAt")
                            .takeIf { it.isNotBlank() && it != "null" }
                            ?: lastCrawledAt
                        add(
                            VeyraWebResult(
                                id = obj.optString("id").ifBlank { "web_$i" },
                                title = title,
                                url = url,
                                displayDomain = domain,
                                snippet = snippet,
                                description = description,
                                canonicalUrl = canonicalUrl,
                                lastCrawledAt = lastCrawledAt,
                                score = obj.optInt("score", 0),
                                publishedAt = publishedAt,
                                faviconUrl = obj.optString("faviconUrl").takeIf { it.isNotBlank() && it != "null" }
                            )
                        )
                    }
                }
                if (list.isEmpty()) VeyraSearchApiResponse.Empty
                else VeyraSearchApiResponse.Success(
                    webResults = list,
                    totalResults = totalResults.coerceAtLeast(list.size),
                    page = page,
                    totalPages = totalPages,
                    hasNextPage = hasNextPage
                )
            }

            VeyraSearchCategory.IMAGES -> {
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val imageUrl = obj.optString("imageUrl").trim()
                            .takeIf { UrlSecurityValidator.isSafeUrl(it, allowLocalhostForTesting) }
                            ?: continue
                        val pageUrl = obj.optString("sourcePageUrl").trim()
                            .takeIf { UrlSecurityValidator.isSafeUrl(it, allowLocalhostForTesting) }
                            ?: imageUrl
                        val domain = Uri.parse(pageUrl).host?.removePrefix("www.").orEmpty()
                        add(
                            VeyraImageResult(
                                id = obj.optString("id").ifBlank { "img_$i" },
                                title = obj.optString("title").trim().ifBlank { domain },
                                imageUrl = imageUrl,
                                sourcePageUrl = pageUrl,
                                sourceDomain = domain,
                                width = obj.optInt("width", 0),
                                height = obj.optInt("height", 0)
                            )
                        )
                    }
                }
                if (list.isEmpty()) VeyraSearchApiResponse.Empty
                else VeyraSearchApiResponse.Success(
                    imageResults = list,
                    totalResults = totalResults.coerceAtLeast(list.size),
                    page = page,
                    totalPages = totalPages,
                    hasNextPage = hasNextPage
                )
            }

            VeyraSearchCategory.NEWS -> {
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val url = obj.optString("url").trim()
                            .takeIf { UrlSecurityValidator.isSafeUrl(it, allowLocalhostForTesting) }
                            ?: continue
                        val domain = Uri.parse(url).host?.removePrefix("www.").orEmpty()
                        add(
                            VeyraNewsResult(
                                id = obj.optString("id").ifBlank { "news_$i" },
                                headline = obj.optString("headline").trim()
                                    .ifBlank { obj.optString("title").trim().ifBlank { url } },
                                url = url,
                                publisherName = obj.optString("publisherName").trim().ifBlank { domain },
                                summary = obj.optString("summary").trim()
                                    .ifBlank { obj.optString("snippet").trim() },
                                publishedAt = obj.optString("publishedAt").trim()
                            )
                        )
                    }
                }
                if (list.isEmpty()) VeyraSearchApiResponse.Empty
                else VeyraSearchApiResponse.Success(
                    newsResults = list,
                    totalResults = totalResults.coerceAtLeast(list.size),
                    page = page,
                    totalPages = totalPages,
                    hasNextPage = hasNextPage
                )
            }
        }
    }

    private fun normalizeDedupeKey(rawUrl: String): String {
        val parsed = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return rawUrl.trim().lowercase(Locale.ROOT)
        val scheme = parsed.scheme?.lowercase(Locale.ROOT).orEmpty()
        val host = parsed.host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
        val rawPath = parsed.encodedPath.orEmpty().trimEnd('/')
        val query = parsed.encodedQuery?.takeIf { it.isNotEmpty() }?.let { "?$it" }.orEmpty()
        return "$scheme://$host$rawPath$query"
    }

    companion object {
        const val DEFAULT_PAGE_SIZE = 10
    }
}

sealed interface WebmasterActionOutcome {
    data class DraftSaved(val site: SubmittedWebsiteRecord, val note: String) : WebmasterActionOutcome
    data class BackendPending(val message: String) : WebmasterActionOutcome
    data class ValidationError(val message: String) : WebmasterActionOutcome
}

/**
 * Clean integration boundary for VEYRA Webmaster Console operations.
 * Designed to persist sites, DNS/HTML verification records, sitemaps, and crawl requests
 * into Cloud Firestore once Firebase Auth + Firestore collections are deployed.
 */
interface VeyraWebmasterRepository {
    val isCloudSyncConnected: Boolean
    fun normalizeWebsiteDomain(rawInput: String): String?
    fun generateVerificationToken(domain: String): String
    fun createDraftWebsite(domain: String, method: WebmasterVerificationMethod): WebmasterActionOutcome
    fun validateSitemapUrl(domain: String, rawSitemapUrl: String): WebmasterActionOutcome
    fun validateInspectionUrl(rawUrl: String): WebmasterActionOutcome
}

class Phase1LocalWebmasterRepository : VeyraWebmasterRepository {
    override val isCloudSyncConnected: Boolean = false

    override fun normalizeWebsiteDomain(rawInput: String): String? =
        WebmasterDomainNormalizer.normalizeDomain(rawInput)

    override fun generateVerificationToken(domain: String): String =
        WebmasterTokenCrypto.generateVerificationToken()

    override fun createDraftWebsite(
        domain: String,
        method: WebmasterVerificationMethod
    ): WebmasterActionOutcome {
        val normalized = normalizeWebsiteDomain(domain)
            ?: return WebmasterActionOutcome.ValidationError("Enter a valid domain such as example.org or docs.example.org.")
        val token = generateVerificationToken(normalized)
        val record = SubmittedWebsiteRecord(
            id = WebmasterDomainNormalizer.deterministicWebsiteId(normalized),
            domain = normalized,
            verificationToken = token,
            selectedMethod = method,
            isVerified = false,
            backendStatus = "Pending verification",
            robotsStatus = "Not fetched yet (https://$normalized/robots.txt)",
            indexedPagesCount = null,
            crawlHistoryNote = "Awaiting backend submission",
            verificationTokenHash = WebmasterTokenCrypto.sha256Hex(token)
        )
        return WebmasterActionOutcome.DraftSaved(
            site = record,
            note = "Website prepared locally. Live ownership verification requires Firebase Auth + Cloud Firestore backend deployment."
        )
    }

    override fun validateSitemapUrl(domain: String, rawSitemapUrl: String): WebmasterActionOutcome {
        val trimmed = rawSitemapUrl.trim()
        if (trimmed.isBlank()) {
            return WebmasterActionOutcome.ValidationError("Enter a sitemap URL (for example https://$domain/sitemap.xml).")
        }
        val candidate = when {
            trimmed.startsWith("/") -> "https://$domain$trimmed"
            trimmed.contains("://") -> trimmed
            else -> "https://$domain/$trimmed"
        }
        if (!UrlSecurityValidator.isSafeUrl(candidate, allowLocalhostForTesting = false)) {
            return WebmasterActionOutcome.ValidationError("Enter a valid HTTPS/HTTP sitemap URL.")
        }
        return WebmasterActionOutcome.BackendPending(
            "Sitemap $candidate validated locally. Submission to VEYRA Crawler queue requires Cloud Firestore backend."
        )
    }

    override fun validateInspectionUrl(rawUrl: String): WebmasterActionOutcome {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            return WebmasterActionOutcome.ValidationError("Enter a webpage URL to inspect.")
        }
        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        if (!UrlSecurityValidator.isSafeUrl(candidate, allowLocalhostForTesting = false)) {
            return WebmasterActionOutcome.ValidationError("Enter a valid public HTTPS/HTTP URL.")
        }
        return WebmasterActionOutcome.BackendPending(
            "Inspection queued for $candidate. Live index & crawl diagnostics require the VEYRA Crawler API."
        )
    }
}

object VeyraSearchCuratedDiscovery {
    val trendingTopics: List<VeyraDiscoveryTopic> = listOf(
        VeyraDiscoveryTopic(query = "Independent web standards", categoryLabel = "Open Web"),
        VeyraDiscoveryTopic(query = "On-device AI privacy Android", categoryLabel = "Privacy Tech"),
        VeyraDiscoveryTopic(query = "Rust systems programming", categoryLabel = "Engineering"),
        VeyraDiscoveryTopic(query = "Open source browsers Gecko", categoryLabel = "Software"),
        VeyraDiscoveryTopic(query = "Digital public infrastructure", categoryLabel = "Research"),
        VeyraDiscoveryTopic(query = "Renewable energy microgrids", categoryLabel = "Science")
    )

    val popularDiscoveries: List<VeyraDiscoveryCard> = listOf(
        VeyraDiscoveryCard(
            title = "Independent Web Standards",
            description = "Explore open web specifications, HTML semantics, and decentralized publishing.",
            query = "Independent web standards W3C",
            badge = "Open Web"
        ),
        VeyraDiscoveryCard(
            title = "Privacy & Cryptography",
            description = "DNS-over-HTTPS, zero-knowledge proofs, and local-first device security.",
            query = "Privacy cryptography DNS-over-HTTPS",
            badge = "Security"
        ),
        VeyraDiscoveryCard(
            title = "VEYRA Webmaster Guidelines",
            description = "Prepare robots.txt, clean canonical metadata, and XML sitemaps for VEYRA indexing.",
            query = "Sitemap XML robots.txt webmaster standards",
            badge = "Webmasters"
        ),
        VeyraDiscoveryCard(
            title = "Science & Open Knowledge",
            description = "Peer-reviewed open access journals, physics archives, and global climate datasets.",
            query = "Open access scientific knowledge archives",
            badge = "Knowledge"
        )
    )
}
