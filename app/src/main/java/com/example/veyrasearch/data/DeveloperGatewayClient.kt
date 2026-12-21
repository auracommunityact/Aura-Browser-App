package com.example.veyrasearch.data

import com.example.BuildConfig
import com.example.ai.browsing.SafeHttpClient
import com.example.ai.browsing.UrlSecurityValidator
import com.example.veyrasearch.model.DeveloperApiKeyRecord
import com.example.veyrasearch.model.DeveloperApiLogEntry
import com.example.veyrasearch.model.DeveloperDocsInfo
import com.example.veyrasearch.model.DeveloperUsageSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

sealed interface DeveloperGatewayResult<out T> {
    data class Success<T>(val data: T) : DeveloperGatewayResult<T>
    data class WorkerNotConfigured(val message: String) : DeveloperGatewayResult<Nothing>
    data class Failure(
        val httpCode: Int,
        val message: String,
        val errorCode: String? = null
    ) : DeveloperGatewayResult<Nothing>
}

data class DeveloperKeysListResponse(
    val keys: List<DeveloperApiKeyRecord>,
    val maxActiveKeysPerUser: Int,
    val defaultRateLimitPerMinute: Int,
    val defaultQuotaPerDay: Int
)

data class DeveloperKeySecretResponse(
    val apiKey: String,
    val oneTimeSecretNotice: String,
    val key: DeveloperApiKeyRecord
)

data class DeveloperUsageResponse(
    val summary: DeveloperUsageSummary,
    val perKey: List<DeveloperApiKeyRecord>,
    val recentLogs: List<DeveloperApiLogEntry>
)

/**
 * Authenticated HTTPS client for the VEYRA Developer Gateway & API Key Management API
 * served by the existing Cloudflare Worker (`backend/veyra-webmaster-worker.js`).
 */
class DeveloperGatewayClient(
    baseUrl: String = BuildConfig.VEYRA_WEBMASTER_API_URL,
    private val allowLocalhostForTesting: Boolean = false,
    private val httpClient: OkHttpClient = SafeHttpClient.buildClient(allowLocalhostForTesting)
) {
    private val resolvedBaseUrl: String = baseUrl.trim().trimEnd('/')

    val isConfigured: Boolean
        get() = resolvedBaseUrl.isNotEmpty() &&
            UrlSecurityValidator.isSafeUrl(resolvedBaseUrl, allowLocalhostForTesting)

    val publicBaseUrl: String
        get() = resolvedBaseUrl

    suspend fun listKeys(idToken: String): DeveloperGatewayResult<DeveloperKeysListResponse> {
        return executeJson(
            path = "/v1/developer/keys",
            method = "GET",
            idToken = idToken
        ) { json ->
            val limits = json.optJSONObject("limits")
            DeveloperKeysListResponse(
                keys = parseKeyArray(json.optJSONArray("keys")),
                maxActiveKeysPerUser = limits?.optInt("maxActiveKeysPerUser", 10) ?: 10,
                defaultRateLimitPerMinute = limits?.optInt("defaultRateLimitPerMinute", 60) ?: 60,
                defaultQuotaPerDay = limits?.optInt("defaultQuotaPerDay", 1000) ?: 1000
            )
        }
    }

    suspend fun createKey(
        idToken: String,
        label: String
    ): DeveloperGatewayResult<DeveloperKeySecretResponse> {
        val body = JSONObject().put("label", label.trim())
        return executeJson(
            path = "/v1/developer/keys",
            method = "POST",
            idToken = idToken,
            bodyJson = body
        ) { json ->
            val keyObj = json.optJSONObject("key")
                ?: throw IllegalStateException("Server response missing key metadata.")
            val secret = json.optString("apiKey", "").trim()
            if (secret.isEmpty()) {
                throw IllegalStateException("Server response missing generated API key.")
            }
            DeveloperKeySecretResponse(
                apiKey = secret,
                oneTimeSecretNotice = json.optString(
                    "oneTimeSecretNotice",
                    "Copy and store this API key securely now. It will not be shown again."
                ),
                key = parseKeyRecord(keyObj)
            )
        }
    }

    suspend fun revokeKey(
        idToken: String,
        keyId: String
    ): DeveloperGatewayResult<DeveloperApiKeyRecord> {
        return executeJson(
            path = "/v1/developer/keys/${keyId.trim()}/revoke",
            method = "POST",
            idToken = idToken,
            bodyJson = JSONObject()
        ) { json ->
            val keyObj = json.optJSONObject("key")
                ?: throw IllegalStateException("Server response missing updated key metadata.")
            parseKeyRecord(keyObj)
        }
    }

    suspend fun regenerateKey(
        idToken: String,
        keyId: String
    ): DeveloperGatewayResult<DeveloperKeySecretResponse> {
        return executeJson(
            path = "/v1/developer/keys/${keyId.trim()}/regenerate",
            method = "POST",
            idToken = idToken,
            bodyJson = JSONObject()
        ) { json ->
            val keyObj = json.optJSONObject("key")
                ?: throw IllegalStateException("Server response missing rotated key metadata.")
            val secret = json.optString("apiKey", "").trim()
            if (secret.isEmpty()) {
                throw IllegalStateException("Server response missing rotated API key.")
            }
            DeveloperKeySecretResponse(
                apiKey = secret,
                oneTimeSecretNotice = json.optString(
                    "oneTimeSecretNotice",
                    "Your previous key secret is invalidated. Copy this new key now."
                ),
                key = parseKeyRecord(keyObj)
            )
        }
    }

    suspend fun getUsage(idToken: String): DeveloperGatewayResult<DeveloperUsageResponse> {
        return executeJson(
            path = "/v1/developer/usage",
            method = "GET",
            idToken = idToken
        ) { json ->
            val s = json.optJSONObject("summary")
            val summary = DeveloperUsageSummary(
                activeKeysCount = s?.optInt("activeKeysCount", 0) ?: 0,
                revokedKeysCount = s?.optInt("revokedKeysCount", 0) ?: 0,
                totalRequests = s?.optInt("totalRequests", 0) ?: 0,
                requestsToday = s?.optInt("requestsToday", 0) ?: 0,
                requestsThisMinute = s?.optInt("requestsThisMinute", 0) ?: 0,
                dailyQuotaPerKey = s?.optInt("dailyQuotaPerKey", 1000) ?: 1000,
                rateLimitPerMinutePerKey = s?.optInt("rateLimitPerMinutePerKey", 60) ?: 60
            )
            DeveloperUsageResponse(
                summary = summary,
                perKey = parseKeyArray(json.optJSONArray("perKey")),
                recentLogs = parseLogArray(json.optJSONArray("recentLogs"))
            )
        }
    }

    suspend fun fetchDocs(): DeveloperGatewayResult<DeveloperDocsInfo> {
        return executeJson(
            path = "/v1/developer/docs",
            method = "GET",
            idToken = null
        ) { json ->
            val origin = json.optString("baseUrl", resolvedBaseUrl).trimEnd('/')
            val browser = json.optJSONObject("browserIntegration")
            val examples = json.optJSONObject("examples")
            val rateLimits = json.optJSONObject("rateLimits")
            DeveloperDocsInfo(
                baseUrl = origin,
                searchEndpoint = "$origin/v1/developer/search",
                suggestEndpoint = "$origin/v1/developer/search/suggest",
                searchUrlTemplate = browser?.optString(
                    "searchUrlTemplate",
                    "$origin/v1/developer/search?q={searchTerms}&page={startPage?}"
                ) ?: "$origin/v1/developer/search?q={searchTerms}&page={startPage?}",
                openSearchUrl = browser?.optString(
                    "openSearchDescriptorUrl",
                    "$origin/v1/developer/opensearch.xml"
                ) ?: "$origin/v1/developer/opensearch.xml",
                rateLimitPerMinute = rateLimits?.optInt("perMinutePerKey", 60) ?: 60,
                quotaPerDay = rateLimits?.optInt("perDayPerKey", 1000) ?: 1000,
                curlExample = examples?.optString("curl", "").orEmpty(),
                kotlinExample = examples?.optString("kotlinAndroid", "").orEmpty(),
                isLiveFromServer = true
            )
        }
    }

    private suspend fun <T> executeJson(
        path: String,
        method: String,
        idToken: String?,
        bodyJson: JSONObject? = null,
        parser: (JSONObject) -> T
    ): DeveloperGatewayResult<T> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext DeveloperGatewayResult.WorkerNotConfigured(
                "VEYRA Developer Gateway URL is not configured."
            )
        }

        val url = "$resolvedBaseUrl$path"
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")

        if (!idToken.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer ${idToken.trim()}")
        }

        if (method == "POST") {
            val payload = (bodyJson ?: JSONObject()).toString()
            reqBuilder.post(payload.toRequestBody(JSON_MEDIA_TYPE))
        } else {
            reqBuilder.get()
        }

        try {
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val json = runCatching {
                    if (rawBody.isNotBlank()) JSONObject(rawBody) else JSONObject()
                }.getOrNull() ?: JSONObject()

                if (!response.isSuccessful) {
                    val code = json.optString("code", "").takeIf { it.isNotBlank() }
                    val msg = when {
                        response.code == 404 && code == null ->
                            "Developer Gateway route ($path) is not live on the deployed Worker yet. Deploy the updated Cloudflare Worker to enable this endpoint."
                        json.optString("error", "").isNotBlank() ->
                            json.optString("error")
                        else -> "Developer Gateway request failed (HTTP ${response.code})."
                    }
                    return@withContext DeveloperGatewayResult.Failure(
                        httpCode = response.code,
                        message = msg,
                        errorCode = code
                    )
                }

                val parsed = parser(json)
                DeveloperGatewayResult.Success(parsed)
            }
        } catch (e: Exception) {
            DeveloperGatewayResult.Failure(
                httpCode = 0,
                message = e.message?.takeIf { it.isNotBlank() }
                    ?: "Network error contacting VEYRA Developer Gateway."
            )
        }
    }

    private fun parseKeyArray(arr: JSONArray?): List<DeveloperApiKeyRecord> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(parseKeyRecord(it)) }
            }
        }
    }

    private fun parseKeyRecord(obj: JSONObject): DeveloperApiKeyRecord {
        return DeveloperApiKeyRecord(
            keyId = obj.optString("keyId", ""),
            label = obj.optString("label", "Unnamed Key"),
            keyPrefix = obj.optString("keyPrefix", "veyra_live_..."),
            status = obj.optString("status", "ACTIVE"),
            rateLimitPerMinute = obj.optInt("rateLimitPerMinute", 60),
            quotaPerDay = obj.optInt("quotaPerDay", 1000),
            secretVersion = obj.optInt("secretVersion", 1),
            createdAt = obj.optString("createdAt", "").takeIf { it.isNotBlank() },
            lastUsedAt = obj.optString("lastUsedAt", "").takeIf { it.isNotBlank() },
            revokedAt = obj.optString("revokedAt", "").takeIf { it.isNotBlank() },
            totalRequests = obj.optInt("totalRequests", 0),
            requestsThisMinute = obj.optInt("requestsThisMinute", 0),
            requestsToday = obj.optInt("requestsToday", 0)
        )
    }

    private fun parseLogArray(arr: JSONArray?): List<DeveloperApiLogEntry> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    DeveloperApiLogEntry(
                        logId = obj.optString("logId", ""),
                        keyId = obj.optString("keyId", ""),
                        endpoint = obj.optString("endpoint", ""),
                        method = obj.optString("method", "GET"),
                        statusCode = obj.optInt("statusCode", 0),
                        queryLength = obj.optInt("queryLength", 0),
                        resultCount = obj.optInt("resultCount", 0),
                        latencyMs = obj.optInt("latencyMs", 0),
                        createdAt = obj.optString("createdAt", "").takeIf { it.isNotBlank() }
                    )
                )
            }
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun buildLocalDocsContract(baseUrl: String): DeveloperDocsInfo {
            val clean = baseUrl.trim().trimEnd('/').ifEmpty { "https://veyra-webmaster-api.auralearning.workers.dev" }
            return DeveloperDocsInfo(
                baseUrl = clean,
                searchEndpoint = "$clean/v1/developer/search",
                suggestEndpoint = "$clean/v1/developer/search/suggest",
                searchUrlTemplate = "$clean/v1/developer/search?q={searchTerms}&page={startPage?}",
                openSearchUrl = "$clean/v1/developer/opensearch.xml",
                rateLimitPerMinute = 60,
                quotaPerDay = 1000,
                curlExample = "curl -H \"X-API-Key: veyra_live_<keyId>_<secret>\" \"$clean/v1/developer/search?q=privacy&limit=10\"",
                kotlinExample = "val request = Request.Builder()\n    .url(\"$clean/v1/developer/search?q=privacy&limit=10\")\n    .header(\"X-API-Key\", BuildConfig.VEYRA_API_KEY)\n    .build()",
                isLiveFromServer = false
            )
        }
    }
}
