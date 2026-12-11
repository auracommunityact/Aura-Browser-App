package com.example.premium

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface PaymentsApiResult<out T> {
    data class Success<T>(val data: T) : PaymentsApiResult<T>
    data class EndpointNotImplemented(val endpoint: String, val httpCode: Int) : PaymentsApiResult<Nothing>
    data class Unauthorized(val message: String) : PaymentsApiResult<Nothing>
    data class NetworkError(val message: String) : PaymentsApiResult<Nothing>
    data class ServerError(val httpCode: Int, val message: String) : PaymentsApiResult<Nothing>
}

data class AuthVerifyResult(
    val ok: Boolean,
    val uid: String?
)

data class CreateSubscriptionResult(
    val subscriptionId: String,
    val plan: PremiumPlanType,
    val planId: String?,
    val razorpayKeyId: String?,
    val status: String?
)

data class ServerEntitlementResponse(
    val verified: Boolean,
    val status: SubscriptionEntitlementStatus,
    val plan: PremiumPlanType?,
    val subscriptionId: String?,
    val razorpayStatusRaw: String?,
    val currentPeriodEndEpochMs: Long?,
    val autoRenewEnabled: Boolean?,
    val uid: String?,
    val message: String?
)

/**
 * Production HTTP client communicating exclusively over HTTPS with the VEYRA Cloudflare Workers
 * payments backend (`https://veyra-payments-api.auralearning.workers.dev`).
 *
 * Security guarantees:
 * - Authenticates user requests strictly via `Authorization: Bearer <FIREBASE_ID_TOKEN>`.
 * - Never sends client-asserted Firebase UID or client-asserted `isPremium` flags.
 * - Never logs Bearer tokens, payment signatures, or private customer data.
 * - Cleanly distinguishes missing backend verification routes (404/405) from verified entitlements.
 */
class VeyraPaymentsApiClient(
    private val baseUrl: String = PremiumBillingConfig.WORKER_BASE_URL,
    private val httpClient: OkHttpClient = defaultOkHttpClient()
) {

    suspend fun checkHealth(): PaymentsApiResult<Boolean> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_HEALTH))
            .get()
            .header("Accept", "application/json")
            .build()
        executeRequest(request, PremiumBillingConfig.ENDPOINT_HEALTH) { bodyText ->
            val json = parseJsonOrNull(bodyText)
            val ok = json?.optBoolean("ok", true)
                ?: (json?.optString("status")?.equals("ok", ignoreCase = true) ?: true)
            PaymentsApiResult.Success(ok)
        }
    }

    suspend fun verifyAuth(firebaseIdToken: String): PaymentsApiResult<AuthVerifyResult> =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_AUTH_VERIFY))
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .header("Authorization", "Bearer $firebaseIdToken")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build()
            executeRequest(request, PremiumBillingConfig.ENDPOINT_AUTH_VERIFY) { bodyText ->
                val json = parseJsonOrNull(bodyText)
                val uid = json?.firstNonBlankString("uid", "userId", "firebaseUid")
                    ?: json?.optJSONObject("user")?.firstNonBlankString("uid", "id")
                PaymentsApiResult.Success(AuthVerifyResult(ok = true, uid = uid))
            }
        }

    suspend fun createSubscription(
        firebaseIdToken: String,
        plan: PremiumPlanType
    ): PaymentsApiResult<CreateSubscriptionResult> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("plan", plan.apiValue)
        }
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_SUBSCRIPTIONS_CREATE))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .build()

        executeRequest(request, PremiumBillingConfig.ENDPOINT_SUBSCRIPTIONS_CREATE) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Unexpected response from subscription creation service."
                )
            val nested = json.optJSONObject("subscription") ?: json.optJSONObject("data")
            val subscriptionId = json.firstNonBlankString("subscription_id", "subscriptionId", "id")
                ?: nested?.firstNonBlankString("subscription_id", "subscriptionId", "id")
            if (subscriptionId.isNullOrBlank()) {
                return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Subscription service did not return a Razorpay subscription ID."
                )
            }
            val keyId = json.firstNonBlankString("key_id", "keyId", "razorpay_key_id", "razorpayKeyId")
                ?: nested?.firstNonBlankString("key_id", "keyId")
            val planId = json.firstNonBlankString("plan_id", "planId")
                ?: nested?.firstNonBlankString("plan_id", "planId")
            val status = json.firstNonBlankString("status")
                ?: nested?.firstNonBlankString("status")

            PaymentsApiResult.Success(
                CreateSubscriptionResult(
                    subscriptionId = subscriptionId,
                    plan = plan,
                    planId = planId,
                    razorpayKeyId = keyId,
                    status = status
                )
            )
        }
    }

    suspend fun fetchTrustedPlans(
        firebaseIdToken: String?
    ): PaymentsApiResult<Map<PremiumPlanType, TrustedPlanPricing>> = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_SUBSCRIPTIONS_PLANS))
            .get()
            .header("Accept", "application/json")
        if (!firebaseIdToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $firebaseIdToken")
        }
        executeRequest(builder.build(), PremiumBillingConfig.ENDPOINT_SUBSCRIPTIONS_PLANS) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Invalid plan pricing response."
                )
            val parsed = parsePlansPayload(json)
            PaymentsApiResult.Success(parsed)
        }
    }

    suspend fun verifySubscriptionPayment(
        firebaseIdToken: String,
        paymentId: String,
        subscriptionId: String,
        signature: String
    ): PaymentsApiResult<ServerEntitlementResponse> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("razorpay_payment_id", paymentId)
            put("razorpay_subscription_id", subscriptionId)
            put("razorpay_signature", signature)
        }
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_SUBSCRIPTIONS_VERIFY))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .build()

        executeRequest(request, PremiumBillingConfig.ENDPOINT_SUBSCRIPTIONS_VERIFY) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Invalid payment verification response."
                )
            PaymentsApiResult.Success(parseEntitlementPayload(json, defaultVerifiedFlag = false))
        }
    }

    suspend fun fetchSubscriptionStatus(
        firebaseIdToken: String
    ): PaymentsApiResult<ServerEntitlementResponse> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_SUBSCRIPTIONS_STATUS))
            .get()
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Accept", "application/json")
            .build()

        executeRequest(request, PremiumBillingConfig.ENDPOINT_SUBSCRIPTIONS_STATUS) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Invalid subscription status response."
                )
            PaymentsApiResult.Success(parseEntitlementPayload(json, defaultVerifiedFlag = false))
        }
    }

    private fun <T> executeRequest(
        request: Request,
        endpoint: String,
        onSuccessBody: (String) -> PaymentsApiResult<T>
    ): PaymentsApiResult<T> {
        return try {
            httpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                when (response.code) {
                    in 200..299 -> onSuccessBody(bodyText)
                    401, 403 -> PaymentsApiResult.Unauthorized(
                        extractErrorMessage(bodyText) ?: "Authentication expired. Please sign in with Google again."
                    )
                    404, 405, 501 -> PaymentsApiResult.EndpointNotImplemented(
                        endpoint = endpoint,
                        httpCode = response.code
                    )
                    else -> PaymentsApiResult.ServerError(
                        httpCode = response.code,
                        message = extractErrorMessage(bodyText)
                            ?: "Payment service returned error (${response.code}). Please try again."
                    )
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Network error calling $endpoint: ${e.javaClass.simpleName}")
            PaymentsApiResult.NetworkError(
                "Unable to reach VEYRA payment server. Check your internet connection and try again."
            )
        } catch (e: Throwable) {
            Log.e(TAG, "Unexpected error calling $endpoint: ${e.javaClass.simpleName}")
            PaymentsApiResult.ServerError(500, "Unexpected payment service error. Please try again.")
        }
    }

    private fun buildEndpointUrl(endpoint: String): String {
        val cleanBase = baseUrl.trimEnd('/')
        val cleanPath = if (endpoint.startsWith("/")) endpoint else "/$endpoint"
        return "$cleanBase$cleanPath"
    }

    internal fun parsePlansPayload(json: JSONObject): Map<PremiumPlanType, TrustedPlanPricing> {
        val result = linkedMapOf(
            PremiumPlanType.MONTHLY to TrustedPlanPricing(PremiumPlanType.MONTHLY),
            PremiumPlanType.YEARLY to TrustedPlanPricing(PremiumPlanType.YEARLY)
        )

        val plansObj = json.optJSONObject("plans")
        if (plansObj != null) {
            plansObj.optJSONObject("monthly")?.let {
                result[PremiumPlanType.MONTHLY] = parseSinglePlan(PremiumPlanType.MONTHLY, it)
            }
            plansObj.optJSONObject("yearly")?.let {
                result[PremiumPlanType.YEARLY] = parseSinglePlan(PremiumPlanType.YEARLY, it)
            }
            return result
        }

        val plansArray: JSONArray? = json.optJSONArray("plans") ?: json.optJSONArray("items")
        if (plansArray != null) {
            for (i in 0 until plansArray.length()) {
                val item = plansArray.optJSONObject(i) ?: continue
                val key = item.firstNonBlankString("plan", "key", "plan_id", "planId", "id")
                val planType = PremiumPlanType.fromRaw(key) ?: continue
                result[planType] = parseSinglePlan(planType, item)
            }
        }
        return result
    }

    private fun parseSinglePlan(planType: PremiumPlanType, obj: JSONObject): TrustedPlanPricing {
        val itemObj = obj.optJSONObject("item")
        val amountSubunits = obj.optLongOrNull("amount_subunits", "amount")
            ?: itemObj?.optLongOrNull("amount")
        val currency = obj.firstNonBlankString("currency")
            ?: itemObj?.firstNonBlankString("currency")
        val formatted = obj.firstNonBlankString("formatted_price", "formattedPrice", "display_price")
        val planId = obj.firstNonBlankString("plan_id", "planId", "id") ?: planType.razorpayPlanId
        val totalCount = obj.optInt("total_count", planType.totalCount).takeIf { it > 0 } ?: planType.totalCount

        return TrustedPlanPricing(
            planType = planType,
            razorpayPlanId = planId,
            totalCount = totalCount,
            amountSubunits = amountSubunits,
            currency = currency,
            serverFormattedPrice = formatted,
            isPricingLoadedFromServer = amountSubunits != null || !formatted.isNullOrBlank()
        )
    }

    internal fun parseEntitlementPayload(
        json: JSONObject,
        defaultVerifiedFlag: Boolean
    ): ServerEntitlementResponse {
        val subObj = json.optJSONObject("subscription") ?: json.optJSONObject("entitlement")
        val verified = when {
            json.has("verified") -> json.optBoolean("verified", false)
            subObj?.has("verified") == true -> subObj.optBoolean("verified", false)
            json.has("premium") -> json.optBoolean("premium", false)
            json.has("isPremium") -> json.optBoolean("isPremium", false)
            else -> defaultVerifiedFlag
        }
        val rawStatus = json.firstNonBlankString("status", "subscription_status", "razorpay_status")
            ?: subObj?.firstNonBlankString("status", "razorpay_status")
        val parsedStatus = SubscriptionEntitlementStatus.fromServerStatus(rawStatus)
        val effectiveStatus = if (!verified && parsedStatus == SubscriptionEntitlementStatus.ACTIVE) {
            SubscriptionEntitlementStatus.PENDING_VERIFICATION
        } else {
            parsedStatus
        }

        val planRaw = json.firstNonBlankString("plan", "plan_id", "planId")
            ?: subObj?.firstNonBlankString("plan", "plan_id", "planId")
        val subId = json.firstNonBlankString("subscription_id", "subscriptionId")
            ?: subObj?.firstNonBlankString("subscription_id", "subscriptionId", "id")
        val rawExpiry = json.optLongOrNull("current_period_end", "current_end", "currentPeriodEnd", "expires_at", "expiresAt")
            ?: subObj?.optLongOrNull("current_period_end", "current_end", "currentPeriodEnd", "expires_at", "expiresAt")
        val expiryMs = rawExpiry?.let { value ->
            // Razorpay timestamps are Unix seconds; normalize to milliseconds if < 10^12
            if (value in 1L..999_999_999_999L) value * 1000L else value
        }
        val autoRenew = when {
            json.has("auto_renew") -> json.optBoolean("auto_renew")
            subObj?.has("auto_renew") == true -> subObj.optBoolean("auto_renew")
            else -> null
        }
        val uid = json.firstNonBlankString("uid", "firebaseUid")
            ?: subObj?.firstNonBlankString("uid", "firebaseUid")
        val message = json.firstNonBlankString("message")

        return ServerEntitlementResponse(
            verified = verified,
            status = effectiveStatus,
            plan = PremiumPlanType.fromRaw(planRaw),
            subscriptionId = subId,
            razorpayStatusRaw = rawStatus,
            currentPeriodEndEpochMs = expiryMs,
            autoRenewEnabled = autoRenew,
            uid = uid,
            message = message
        )
    }

    private fun parseJsonOrNull(text: String): JSONObject? = runCatching {
        if (text.isBlank()) null else JSONObject(text)
    }.getOrNull()

    private fun extractErrorMessage(bodyText: String): String? {
        val json = parseJsonOrNull(bodyText) ?: return null
        return json.firstNonBlankString("error", "message", "detail")
            ?: json.optJSONObject("error")?.firstNonBlankString("description", "message")
    }

    private fun JSONObject.firstNonBlankString(vararg keys: String): String? {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val value = optString(key, "").trim()
            if (value.isNotEmpty()) return value
        }
        return null
    }

    private fun JSONObject.optLongOrNull(vararg keys: String): Long? {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val value = optLong(key, -1L)
            if (value > 0L) return value
        }
        return null
    }

    companion object {
        private const val TAG = "VeyraPaymentsApi"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
