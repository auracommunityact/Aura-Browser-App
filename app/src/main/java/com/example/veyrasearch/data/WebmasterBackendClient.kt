package com.example.veyrasearch.data

import com.example.BuildConfig
import com.example.ai.browsing.SafeHttpClient
import com.example.ai.browsing.UrlSecurityValidator
import com.example.veyrasearch.model.WebmasterVerificationMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

sealed interface WebmasterBackendResult<out T> {
    data class Success<T>(val data: T) : WebmasterBackendResult<T>
    data class WorkerNotConfigured(val message: String) : WebmasterBackendResult<Nothing>
    data class Failure(
        val httpCode: Int,
        val message: String,
        val errorCode: String? = null
    ) : WebmasterBackendResult<Nothing>
}

data class RegisterWebsiteServerWebsite(
    val websiteId: String,
    val domain: String,
    val normalizedDomain: String,
    val verificationStatus: String,
    val verificationMethod: String,
    val robotsUrl: String,
    val sitemapUrl: String?,
    val robotsStatus: String?,
    val crawlDelaySeconds: Int?,
    val sitemapDiscoveryStatus: String?,
    val verificationFailureReason: String?
)

data class RegisterWebsiteServerResponse(
    val code: String,
    val existing: Boolean,
    val tokenRotated: Boolean,
    val generatedVerificationToken: String?,
    val message: String,
    val website: RegisterWebsiteServerWebsite
)

data class VerifyWebsiteServerResponse(
    val verified: Boolean,
    val verificationStatus: String,
    val robotsStatus: String?,
    val discoveredSitemaps: List<String>,
    val message: String
)

data class SitemapDiscoveryServerResponse(
    val robotsStatus: String,
    val crawlDelaySeconds: Int?,
    val discoveredSitemapCount: Int,
    val queuedCrawlJobs: Int,
    val blockedByRobotsCount: Int
)

data class UrlInspectionServerResponse(
    val targetUrl: String,
    val canonicalUrl: String,
    val robotsAllowed: Boolean,
    val httpStatus: Int,
    val title: String?,
    val indexStatus: String,
    val crawlStatus: String,
    val note: String
)

data class CrawlRunServerResponse(
    val websiteId: String,
    val processed: Int,
    val indexed: Int,
    val failed: Int,
    val retrying: Int,
    val blockedRobots: Int,
    val noindex: Int,
    val deferred: Int
)

data class RetryFailedServerResponse(
    val websiteId: String,
    val requeuedCount: Int
)

data class WebsiteStatsServerResponse(
    val websiteId: String,
    val discoveredUrlsCount: Int,
    val pendingJobsCount: Int,
    val crawlingJobsCount: Int,
    val indexedPagesCount: Int,
    val failedJobsCount: Int,
    val blockedJobsCount: Int,
    val noindexJobsCount: Int,
    val sitemapsCount: Int,
    val lastCrawledAt: String?,
    val sitemapDiscoveryStatus: String
)

/**
 * Authenticated HTTPS client communicating with the VEYRA Webmaster Verification Worker
 * (`backend/veyra-webmaster-worker.js`). Never verifies ownership client-side.
 */
class WebmasterBackendClient(
    baseUrl: String = BuildConfig.VEYRA_WEBMASTER_API_URL,
    private val allowLocalhostForTesting: Boolean = false,
    private val httpClient: OkHttpClient = SafeHttpClient.buildClient(allowLocalhostForTesting)
) {
    private val resolvedBaseUrl: String = baseUrl.trim().trimEnd('/')

    val isConfigured: Boolean
        get() = resolvedBaseUrl.isNotEmpty() &&
            UrlSecurityValidator.isSafeUrl(resolvedBaseUrl, allowLocalhostForTesting)

    suspend fun registerWebsite(
        firebaseIdToken: String,
        normalizedDomain: String,
        method: WebmasterVerificationMethod,
        verificationTokenHash: String,
        existingTokenHash: String? = null,
        regenerateToken: Boolean = false
    ): WebmasterBackendResult<RegisterWebsiteServerResponse> = postAuthenticated(
        endpoint = "/v1/webmaster/register",
        firebaseIdToken = firebaseIdToken,
        payload = JSONObject().apply {
            put("domain", normalizedDomain)
            put("verificationMethod", method.name)
            put("verificationTokenHash", verificationTokenHash)
            if (!existingTokenHash.isNullOrBlank()) {
                put("existingTokenHash", existingTokenHash)
            }
            if (regenerateToken) {
                put("regenerateToken", true)
            }
        }
    ) { json ->
        val siteObj = json.optJSONObject("website") ?: JSONObject()
        val domainVal = siteObj.optString("normalizedDomain", normalizedDomain).ifBlank { normalizedDomain }
        RegisterWebsiteServerResponse(
            code = json.optString("code", "REGISTERED"),
            existing = json.optBoolean("existing", false),
            tokenRotated = json.optBoolean("tokenRotated", false),
            generatedVerificationToken = json.optString("generatedVerificationToken").takeIf { it.isNotBlank() },
            message = json.optString("message").takeIf { it.isNotBlank() }
                ?: "Website $domainVal registered.",
            website = RegisterWebsiteServerWebsite(
                websiteId = siteObj.optString("websiteId"),
                domain = siteObj.optString("domain", domainVal).ifBlank { domainVal },
                normalizedDomain = domainVal,
                verificationStatus = siteObj.optString("verificationStatus", "PENDING_VERIFICATION"),
                verificationMethod = siteObj.optString("verificationMethod", method.name),
                robotsUrl = siteObj.optString("robotsUrl", "https://$domainVal/robots.txt"),
                sitemapUrl = siteObj.optString("sitemapUrl").takeIf { it.isNotBlank() && it != "null" },
                robotsStatus = siteObj.optString("robotsStatus").takeIf { it.isNotBlank() && it != "null" },
                crawlDelaySeconds = if (siteObj.has("crawlDelaySeconds") && !siteObj.isNull("crawlDelaySeconds")) {
                    siteObj.optInt("crawlDelaySeconds")
                } else null,
                sitemapDiscoveryStatus = siteObj.optString("sitemapDiscoveryStatus").takeIf { it.isNotBlank() && it != "null" },
                verificationFailureReason = siteObj.optString("verificationFailureReason").takeIf { it.isNotBlank() && it != "null" }
            )
        )
    }

    suspend fun verifyWebsite(
        firebaseIdToken: String,
        websiteId: String,
        method: WebmasterVerificationMethod,
        rawToken: String
    ): WebmasterBackendResult<VerifyWebsiteServerResponse> = postAuthenticated(
        endpoint = "/v1/webmaster/verify",
        firebaseIdToken = firebaseIdToken,
        payload = JSONObject().apply {
            put("websiteId", websiteId)
            put("method", method.name)
            put("verificationToken", rawToken)
        }
    ) { json ->
        val sitemapsArr = json.optJSONArray("discoveredSitemaps")
        val sitemaps = buildList {
            if (sitemapsArr != null) {
                for (i in 0 until sitemapsArr.length()) {
                    sitemapsArr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }
        VerifyWebsiteServerResponse(
            verified = json.optBoolean("verified", false),
            verificationStatus = json.optString("verificationStatus", "VERIFICATION_FAILED"),
            robotsStatus = json.optString("robotsStatus").takeIf { it.isNotBlank() },
            discoveredSitemaps = sitemaps,
            message = json.optString("error").takeIf { it.isNotBlank() }
                ?: "Domain ownership verified successfully."
        )
    }

    suspend fun discoverSitemaps(
        firebaseIdToken: String,
        websiteId: String,
        sitemapUrl: String?
    ): WebmasterBackendResult<SitemapDiscoveryServerResponse> = postAuthenticated(
        endpoint = "/v1/webmaster/discover-sitemaps",
        firebaseIdToken = firebaseIdToken,
        payload = JSONObject().apply {
            put("websiteId", websiteId)
            if (!sitemapUrl.isNullOrBlank()) {
                put("sitemapUrl", sitemapUrl.trim())
            }
        }
    ) { json ->
        val sitemapsArr = json.optJSONArray("discoveredSitemaps")
        SitemapDiscoveryServerResponse(
            robotsStatus = json.optString("robotsStatus", "Fetched"),
            crawlDelaySeconds = if (json.has("crawlDelaySeconds") && !json.isNull("crawlDelaySeconds")) {
                json.optInt("crawlDelaySeconds")
            } else null,
            discoveredSitemapCount = sitemapsArr?.length() ?: 0,
            queuedCrawlJobs = json.optInt("queuedCrawlJobs", 0),
            blockedByRobotsCount = json.optInt("blockedByRobotsCount", 0)
        )
    }

    suspend fun requestCrawl(
        firebaseIdToken: String,
        websiteId: String,
        targetUrl: String
    ): WebmasterBackendResult<UrlInspectionServerResponse> = postAuthenticated(
        endpoint = "/v1/webmaster/request-crawl",
        firebaseIdToken = firebaseIdToken,
        payload = JSONObject().apply {
            put("websiteId", websiteId)
            put("targetUrl", targetUrl.trim())
        }
    ) { json -> parseInspectionJson(json) }

    suspend fun inspectUrl(
        firebaseIdToken: String,
        websiteId: String,
        targetUrl: String
    ): WebmasterBackendResult<UrlInspectionServerResponse> = postAuthenticated(
        endpoint = "/v1/webmaster/inspect-url",
        firebaseIdToken = firebaseIdToken,
        payload = JSONObject().apply {
            put("websiteId", websiteId)
            put("targetUrl", targetUrl.trim())
        }
    ) { json -> parseInspectionJson(json) }

    suspend fun runCrawl(
        firebaseIdToken: String,
        websiteId: String,
        maxJobs: Int = 5
    ): WebmasterBackendResult<CrawlRunServerResponse> = postAuthenticated(
        endpoint = "/v1/webmaster/run-crawl",
        firebaseIdToken = firebaseIdToken,
        payload = JSONObject().apply {
            put("websiteId", websiteId)
            put("maxJobs", maxJobs.coerceIn(1, 10))
        }
    ) { json ->
        CrawlRunServerResponse(
            websiteId = json.optString("websiteId", websiteId),
            processed = json.optInt("processed", 0),
            indexed = json.optInt("indexed", 0),
            failed = json.optInt("failed", 0),
            retrying = json.optInt("retrying", 0),
            blockedRobots = json.optInt("blockedRobots", 0),
            noindex = json.optInt("noindex", 0),
            deferred = json.optInt("deferred", 0)
        )
    }

    suspend fun retryFailedJobs(
        firebaseIdToken: String,
        websiteId: String
    ): WebmasterBackendResult<RetryFailedServerResponse> = postAuthenticated(
        endpoint = "/v1/webmaster/retry-failed",
        firebaseIdToken = firebaseIdToken,
        payload = JSONObject().apply {
            put("websiteId", websiteId)
        }
    ) { json ->
        RetryFailedServerResponse(
            websiteId = json.optString("websiteId", websiteId),
            requeuedCount = json.optInt("requeuedCount", 0)
        )
    }

    suspend fun getWebsiteStats(
        firebaseIdToken: String,
        websiteId: String
    ): WebmasterBackendResult<WebsiteStatsServerResponse> = getAuthenticated(
        endpoint = "/v1/webmaster/stats?websiteId=${java.net.URLEncoder.encode(websiteId, "UTF-8")}",
        firebaseIdToken = firebaseIdToken
    ) { json ->
        WebsiteStatsServerResponse(
            websiteId = json.optString("websiteId", websiteId),
            discoveredUrlsCount = json.optInt("discoveredUrlsCount", 0),
            pendingJobsCount = json.optInt("pendingJobsCount", 0),
            crawlingJobsCount = json.optInt("crawlingJobsCount", 0),
            indexedPagesCount = json.optInt("indexedPagesCount", 0),
            failedJobsCount = json.optInt("failedJobsCount", 0),
            blockedJobsCount = json.optInt("blockedJobsCount", 0),
            noindexJobsCount = json.optInt("noindexJobsCount", 0),
            sitemapsCount = json.optInt("sitemapsCount", 0),
            lastCrawledAt = json.optString("lastCrawledAt").takeIf { it.isNotBlank() && it != "null" },
            sitemapDiscoveryStatus = json.optString("sitemapDiscoveryStatus", "Not submitted")
        )
    }

    private fun parseInspectionJson(json: JSONObject): UrlInspectionServerResponse {
        return UrlInspectionServerResponse(
            targetUrl = json.optString("targetUrl"),
            canonicalUrl = json.optString("canonicalUrl", json.optString("targetUrl")),
            robotsAllowed = json.optBoolean("robotsAllowed", true),
            httpStatus = json.optInt("httpStatus", 0),
            title = json.optString("title").takeIf { it.isNotBlank() },
            indexStatus = json.optString("indexStatus", "NOT_INDEXED"),
            crawlStatus = json.optString("crawlStatus", "CRAWL_PENDING"),
            note = json.optString("note")
        )
    }

    private suspend fun <T> getAuthenticated(
        endpoint: String,
        firebaseIdToken: String,
        parser: (JSONObject) -> T
    ): WebmasterBackendResult<T> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext WebmasterBackendResult.WorkerNotConfigured(
                "Verification worker endpoint is not configured yet. Deploy backend/veyra-webmaster-worker.js " +
                    "and set VEYRA_WEBMASTER_API_URL in AI Studio Secrets."
            )
        }
        val targetUrl = "$resolvedBaseUrl$endpoint"
        if (!UrlSecurityValidator.isSafeUrl(targetUrl, allowLocalhostForTesting)) {
            return@withContext WebmasterBackendResult.Failure(400, "Blocked unsafe verification worker URL.")
        }

        val request = Request.Builder()
            .url(targetUrl)
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Accept", "application/json")
            .get()
            .build()

        executeJsonRequest(request, parser)
    }

    private fun <T> executeJsonRequest(
        request: Request,
        parser: (JSONObject) -> T
    ): WebmasterBackendResult<T> {
        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(rawBody) }.getOrNull()
                if (!response.isSuccessful) {
                    val serverMsg = json?.optString("error")?.takeIf { it.isNotBlank() }
                        ?: "Verification service returned HTTP ${response.code}."
                    val serverCode = json?.optString("code")?.takeIf { it.isNotBlank() }
                    return@use WebmasterBackendResult.Failure(response.code, serverMsg, errorCode = serverCode)
                }
                if (json == null) {
                    return@use WebmasterBackendResult.Failure(502, "Malformed JSON response from Webmaster backend.")
                }
                WebmasterBackendResult.Success(parser(json))
            }
        }.getOrElse { err ->
            WebmasterBackendResult.Failure(
                0,
                "Could not reach Webmaster verification backend: ${err.message ?: err.javaClass.simpleName}"
            )
        }
    }

    private suspend fun <T> postAuthenticated(
        endpoint: String,
        firebaseIdToken: String,
        payload: JSONObject,
        parser: (JSONObject) -> T
    ): WebmasterBackendResult<T> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext WebmasterBackendResult.WorkerNotConfigured(
                "Verification worker endpoint is not configured yet. Deploy backend/veyra-webmaster-worker.js " +
                    "and set VEYRA_WEBMASTER_API_URL in AI Studio Secrets."
            )
        }
        val targetUrl = "$resolvedBaseUrl$endpoint"
        if (!UrlSecurityValidator.isSafeUrl(targetUrl, allowLocalhostForTesting)) {
            return@withContext WebmasterBackendResult.Failure(400, "Blocked unsafe verification worker URL.")
        }

        val request = Request.Builder()
            .url(targetUrl)
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(rawBody) }.getOrNull()
                if (!response.isSuccessful) {
                    val serverMsg = json?.optString("error")?.takeIf { it.isNotBlank() }
                        ?: "Verification service returned HTTP ${response.code}."
                    val serverCode = json?.optString("code")?.takeIf { it.isNotBlank() }
                    return@use WebmasterBackendResult.Failure(response.code, serverMsg, errorCode = serverCode)
                }
                if (json == null) {
                    return@use WebmasterBackendResult.Failure(502, "Malformed JSON response from Webmaster backend.")
                }
                WebmasterBackendResult.Success(parser(json))
            }
        }.getOrElse { err ->
            WebmasterBackendResult.Failure(
                0,
                "Could not reach Webmaster verification backend: ${err.message ?: err.javaClass.simpleName}"
            )
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
