package com.example.veyrasearch.data

import com.example.BuildConfig
import com.example.ai.browsing.SafeHttpClient
import com.example.ai.browsing.UrlSecurityValidator
import com.example.veyrasearch.model.AdminApiKeyMetadata
import com.example.veyrasearch.model.AdminAuditLogEntry
import com.example.veyrasearch.model.AdminDashboardMetrics
import com.example.veyrasearch.model.AdminDeveloperRecord
import com.example.veyrasearch.model.AdminUserRecord
import com.example.veyrasearch.model.DeveloperAccountProfile
import com.example.veyrasearch.model.DeveloperServiceEntry
import com.example.veyrasearch.model.VeyraAccountInfo
import com.example.veyrasearch.model.VeyraUserRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Authenticated HTTPS client for VEYRA Account, Developer Account, Service Registry,
 * and server-verified Admin RBAC endpoints hosted on the existing Cloudflare Worker.
 */
class AccountAdminClient(
    baseUrl: String = BuildConfig.VEYRA_WEBMASTER_API_URL,
    private val allowLocalhostForTesting: Boolean = false,
    private val httpClient: OkHttpClient = SafeHttpClient.buildClient(allowLocalhostForTesting)
) {
    private val resolvedBaseUrl: String = baseUrl.trim().trimEnd('/')
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    val isConfigured: Boolean
        get() = resolvedBaseUrl.isNotEmpty() &&
            UrlSecurityValidator.isSafeUrl(resolvedBaseUrl, allowLocalhostForTesting)

    suspend fun getMyAccount(idToken: String): DeveloperGatewayResult<VeyraAccountInfo> =
        executeGet("/v1/account/me", idToken) { json ->
            val obj = json.getJSONObject("account")
            VeyraAccountInfo(
                uid = obj.optString("uid"),
                email = obj.optString("email"),
                displayName = obj.optString("displayName"),
                emailVerified = obj.optBoolean("emailVerified", false),
                role = VeyraUserRole.fromRaw(obj.optString("role")),
                permissions = jsonArrayToStrings(obj.optJSONArray("permissions")).toSet(),
                status = obj.optString("status", "ACTIVE"),
                createdAt = obj.optString("createdAt").takeIf { it.isNotBlank() },
                lastSeenAt = obj.optString("lastSeenAt").takeIf { it.isNotBlank() }
            )
        }

    suspend fun getDeveloperAccount(idToken: String): DeveloperGatewayResult<DeveloperAccountProfile?> =
        executeGet("/v1/developer/account", idToken) { json ->
            val obj = json.optJSONObject("developerAccount") ?: return@executeGet null
            parseDeveloperAccount(obj)
        }

    suspend fun createDeveloperAccount(
        idToken: String,
        developerName: String
    ): DeveloperGatewayResult<DeveloperAccountProfile> {
        val body = JSONObject().put("developerName", developerName.trim())
        return executePost("/v1/developer/account", idToken, body) { json ->
            parseDeveloperAccount(json.getJSONObject("developerAccount"))
        }
    }

    suspend fun listServices(idToken: String): DeveloperGatewayResult<List<DeveloperServiceEntry>> =
        executeGet("/v1/developer/services", idToken) { json ->
            val arr = json.optJSONArray("services") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        DeveloperServiceEntry(
                            serviceId = obj.optString("serviceId"),
                            name = obj.optString("name"),
                            description = obj.optString("description"),
                            status = obj.optString("status", "ACTIVE"),
                            category = obj.optString("category", "SERVICE"),
                            available = obj.optBoolean("available", false),
                            launchTarget = obj.optString("launchTarget").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }

    suspend fun getAdminDashboard(idToken: String): DeveloperGatewayResult<AdminDashboardMetrics> =
        executeGet("/v1/admin/dashboard", idToken) { json ->
            val m = json.getJSONObject("metrics")
            AdminDashboardMetrics(
                totalUsers = m.optInt("totalUsers", 0),
                activeUsers = m.optInt("activeUsers", 0),
                suspendedAccounts = m.optInt("suspendedAccounts", 0),
                registeredDevelopers = m.optInt("registeredDevelopers", 0),
                activeDevelopers = m.optInt("activeDevelopers", 0),
                registeredApplications = m.optInt("registeredApplications", 0),
                activeApiKeys = m.optInt("activeApiKeys", 0),
                systemStatus = m.optString("systemStatus", "operational")
            )
        }

    suspend fun listAdminUsers(
        idToken: String,
        query: String = ""
    ): DeveloperGatewayResult<List<AdminUserRecord>> {
        val suffix = if (query.isBlank()) "" else "?q=${URLEncoder.encode(query.trim(), "UTF-8")}"
        return executeGet("/v1/admin/users$suffix", idToken) { json ->
            val arr = json.optJSONArray("users") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        AdminUserRecord(
                            uid = obj.optString("uid"),
                            email = obj.optString("email"),
                            displayName = obj.optString("displayName"),
                            role = VeyraUserRole.fromRaw(obj.optString("role")),
                            status = obj.optString("status", "ACTIVE"),
                            emailVerified = obj.optBoolean("emailVerified", false),
                            createdAt = obj.optString("createdAt").takeIf { it.isNotBlank() },
                            lastSeenAt = obj.optString("lastSeenAt").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }
    }

    suspend fun setAdminUserStatus(
        idToken: String,
        targetUid: String,
        nextStatus: String
    ): DeveloperGatewayResult<String> {
        val encoded = URLEncoder.encode(targetUid, "UTF-8")
        return executePost(
            "/v1/admin/users/$encoded/status",
            idToken,
            JSONObject().put("status", nextStatus)
        ) { json -> json.optString("status", nextStatus) }
    }

    suspend fun listAdminDevelopers(
        idToken: String,
        query: String = ""
    ): DeveloperGatewayResult<List<AdminDeveloperRecord>> {
        val suffix = if (query.isBlank()) "" else "?q=${URLEncoder.encode(query.trim(), "UTF-8")}"
        return executeGet("/v1/admin/developers$suffix", idToken) { json ->
            val arr = json.optJSONArray("developers") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        AdminDeveloperRecord(
                            developerId = obj.optString("developerId"),
                            ownerUid = obj.optString("ownerUid"),
                            developerName = obj.optString("developerName"),
                            developerEmail = obj.optString("developerEmail"),
                            verificationStatus = obj.optString("verificationStatus", "PENDING"),
                            status = obj.optString("status", "ACTIVE"),
                            registeredAppsCount = obj.optInt("registeredAppsCount", 0),
                            activeApiKeysCount = obj.optInt("activeApiKeysCount", 0),
                            createdAt = obj.optString("createdAt").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }
    }

    suspend fun setAdminDeveloperStatus(
        idToken: String,
        developerId: String,
        nextStatus: String
    ): DeveloperGatewayResult<String> {
        val encoded = URLEncoder.encode(developerId, "UTF-8")
        return executePost(
            "/v1/admin/developers/$encoded/status",
            idToken,
            JSONObject().put("status", nextStatus)
        ) { json -> json.optString("status", nextStatus) }
    }

    suspend fun listAdminApiKeys(idToken: String): DeveloperGatewayResult<List<AdminApiKeyMetadata>> =
        executeGet("/v1/admin/api-keys", idToken) { json ->
            val arr = json.optJSONArray("apiKeys") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        AdminApiKeyMetadata(
                            keyId = obj.optString("keyId"),
                            ownerUid = obj.optString("ownerUid"),
                            label = obj.optString("label", "API Key"),
                            keyPrefix = obj.optString("keyPrefix", "vy_live_"),
                            status = obj.optString("status", "ACTIVE"),
                            rateLimitPerMinute = obj.optInt("rateLimitPerMinute", 60),
                            quotaPerDay = obj.optInt("quotaPerDay", 1000),
                            createdAt = obj.optString("createdAt").takeIf { it.isNotBlank() },
                            lastUsedAt = obj.optString("lastUsedAt").takeIf { it.isNotBlank() },
                            revokedAt = obj.optString("revokedAt").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }

    suspend fun revokeAdminApiKey(
        idToken: String,
        keyId: String
    ): DeveloperGatewayResult<String> {
        val encoded = URLEncoder.encode(keyId, "UTF-8")
        return executePost("/v1/admin/api-keys/$encoded/revoke", idToken, JSONObject()) { json ->
            json.optString("status", "REVOKED")
        }
    }

    suspend fun listAdminAuditLogs(idToken: String): DeveloperGatewayResult<List<AdminAuditLogEntry>> =
        executeGet("/v1/admin/audit-logs", idToken) { json ->
            val arr = json.optJSONArray("auditLogs") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        AdminAuditLogEntry(
                            logId = obj.optString("logId"),
                            actorUid = obj.optString("actorUid"),
                            actorRole = obj.optString("actorRole"),
                            action = obj.optString("action"),
                            targetAccount = obj.optString("targetAccount"),
                            timestamp = obj.optString("timestamp"),
                            result = obj.optString("result"),
                            detail = obj.optString("detail")
                        )
                    )
                }
            }
        }

    private suspend fun <T> executeGet(
        path: String,
        idToken: String,
        parser: (JSONObject) -> T
    ): DeveloperGatewayResult<T> = executeRequest(
        Request.Builder()
            .url("$resolvedBaseUrl$path")
            .header("Authorization", "Bearer $idToken")
            .header("Accept", "application/json")
            .get()
            .build(),
        parser
    )

    private suspend fun <T> executePost(
        path: String,
        idToken: String,
        body: JSONObject,
        parser: (JSONObject) -> T
    ): DeveloperGatewayResult<T> = executeRequest(
        Request.Builder()
            .url("$resolvedBaseUrl$path")
            .header("Authorization", "Bearer $idToken")
            .header("Accept", "application/json")
            .post(body.toString().toRequestBody(jsonMediaType))
            .build(),
        parser
    )

    private suspend fun <T> executeRequest(
        request: Request,
        parser: (JSONObject) -> T
    ): DeveloperGatewayResult<T> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext DeveloperGatewayResult.WorkerNotConfigured(
                "VEYRA Account & Admin API endpoint is not configured."
            )
        }
        try {
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val json = try {
                    if (raw.isBlank()) JSONObject() else JSONObject(raw)
                } catch (_: Exception) {
                    JSONObject()
                }
                if (!response.isSuccessful) {
                    val serverMsg = json.optString("error").takeIf { it.isNotBlank() }
                    val serverCode = json.optString("code").takeIf { it.isNotBlank() }
                    val path = request.url.encodedPath
                    android.util.Log.w(
                        "VeyraAccountApi",
                        "endpoint=$path http=${response.code} code=${serverCode ?: "none"}"
                    )
                    val fallback = when (response.code) {
                        401 -> "Session expired. Please sign in again."
                        403 -> "Access denied. Server permissions are required."
                        404 -> "Service endpoint not deployed yet on the Worker."
                        else -> "Request failed (HTTP ${response.code})."
                    }
                    return@withContext DeveloperGatewayResult.Failure(
                        httpCode = response.code,
                        message = serverMsg ?: fallback,
                        errorCode = serverCode
                    )
                }
                DeveloperGatewayResult.Success(parser(json))
            }
        } catch (e: Exception) {
            android.util.Log.w(
                "VeyraAccountApi",
                "endpoint=${request.url.encodedPath} errorClass=${e.javaClass.simpleName}"
            )
            DeveloperGatewayResult.Failure(
                httpCode = -1,
                message = e.message?.take(120) ?: "Unable to connect to VEYRA account service."
            )
        }
    }

    private fun parseDeveloperAccount(obj: JSONObject): DeveloperAccountProfile = DeveloperAccountProfile(
        developerId = obj.optString("developerId"),
        ownerUid = obj.optString("ownerUid"),
        developerName = obj.optString("developerName"),
        developerEmail = obj.optString("developerEmail"),
        verificationStatus = obj.optString("verificationStatus", "PENDING"),
        status = obj.optString("status", "ACTIVE"),
        registeredAppsCount = obj.optInt("registeredAppsCount", 0),
        activeApiKeysCount = obj.optInt("activeApiKeysCount", 0),
        createdAt = obj.optString("createdAt").takeIf { it.isNotBlank() },
        updatedAt = obj.optString("updatedAt").takeIf { it.isNotBlank() }
    )

    private fun jsonArrayToStrings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i)
                if (value.isNotBlank()) add(value)
            }
        }
    }
}
