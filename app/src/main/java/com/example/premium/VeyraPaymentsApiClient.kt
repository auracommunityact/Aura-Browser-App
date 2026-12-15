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

data class InitiatePaymentLinkResult(
    val intentId: String?,
    val plan: PremiumPlanType,
    val paymentLinkUrl: String,
    val validityDays: Int
)

data class ServerEntitlementResponse(
    val verified: Boolean,
    val status: SubscriptionEntitlementStatus,
    val plan: PremiumPlanType?,
    val lastPaymentId: String?,
    val razorpayStatusRaw: String?,
    val activatedAtEpochMs: Long?,
    val currentPeriodEndEpochMs: Long?,
    val autoRenewEnabled: Boolean,
    val uid: String?,
    val duplicateIgnored: Boolean = false,
    val extendedFromExistingExpiry: Boolean = false,
    val message: String? = null
)

/**
 * Production HTTP client communicating exclusively over HTTPS with the VEYRA Cloudflare Workers
 * payments backend (`https://veyra-payments-api.auralearning.workers.dev`).
 *
 * Security guarantees:
 * - Authenticates user requests strictly via `Authorization: Bearer <FIREBASE_ID_TOKEN>`.
 * - Never sends client-asserted Firebase UID or client-asserted `isPremium` flags.
 * - Never opens or accepts untrusted payment URLs outside the two official Razorpay Payment Links.
 * - Never logs Bearer tokens, payment credentials, or private customer data.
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

    suspend fun fetchTrustedPlans(
        firebaseIdToken: String?
    ): PaymentsApiResult<Map<PremiumPlanType, TrustedPlanPricing>> = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_PLANS))
            .get()
            .header("Accept", "application/json")
        if (!firebaseIdToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $firebaseIdToken")
        }
        executeRequest(builder.build(), PremiumBillingConfig.ENDPOINT_PLANS) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Invalid plan pricing response."
                )
            PaymentsApiResult.Success(parsePlansPayload(json))
        }
    }

    /**
     * Registers an authenticated payment-link checkout intent on the Cloudflare Worker before
     * opening the official Razorpay Payment Link so the backend can associate verified webhook
     * payments with the signed-in user's account.
     */
    suspend fun initiatePaymentLink(
        firebaseIdToken: String,
        plan: PremiumPlanType
    ): PaymentsApiResult<InitiatePaymentLinkResult> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("plan", plan.apiValue)
        }
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_PAYMENT_LINK_INITIATE))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .build()

        executeRequest(request, PremiumBillingConfig.ENDPOINT_PAYMENT_LINK_INITIATE) { bodyText ->
            val json = parseJsonOrNull(bodyText)
            val returnedUrl = json?.firstNonBlankString("payment_link_url", "paymentLinkUrl", "url")
            val safeUrl = if (PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl(returnedUrl)) {
                returnedUrl!!
            } else {
                plan.paymentLinkUrl
            }
            val intentId = json?.firstNonBlankString("intent_id", "intentId")
            val validityDays = json?.optInt("validity_days", plan.validityDays)
                ?.takeIf { it > 0 }
                ?: plan.validityDays

            PaymentsApiResult.Success(
                InitiatePaymentLinkResult(
                    intentId = intentId,
                    plan = plan,
                    paymentLinkUrl = safeUrl,
                    validityDays = validityDays
                )
            )
        }
    }

    /**
     * Submits a Razorpay Payment ID (`pay_...`) for authoritative server-side verification via
     * Razorpay REST APIs. The backend independently validates payment status, amount, currency,
     * payment-link identity, account ownership, and duplicate protection.
     */
    suspend fun verifyPaymentLinkPayment(
        firebaseIdToken: String,
        paymentId: String,
        planHint: PremiumPlanType? = null
    ): PaymentsApiResult<ServerEntitlementResponse> = withContext(Dispatchers.IO) {
        val cleanPaymentId = paymentId.trim()
        if (!PremiumBillingConfig.isValidRazorpayPaymentId(cleanPaymentId)) {
            return@withContext PaymentsApiResult.ServerError(
                400,
                "Please enter a valid Razorpay Payment ID (starts with pay_)."
            )
        }
        val payload = JSONObject().apply {
            put("payment_id", cleanPaymentId)
            if (planHint != null) {
                put("plan", planHint.apiValue)
            }
        }
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_PAYMENT_LINK_VERIFY))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .build()

        executeRequest(request, PremiumBillingConfig.ENDPOINT_PAYMENT_LINK_VERIFY) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Invalid payment verification response."
                )
            PaymentsApiResult.Success(parseEntitlementPayload(json, defaultVerifiedFlag = false))
        }
    }

    suspend fun fetchPremiumStatus(
        firebaseIdToken: String
    ): PaymentsApiResult<ServerEntitlementResponse> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_PREMIUM_STATUS))
            .get()
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Accept", "application/json")
            .build()

        executeRequest(request, PremiumBillingConfig.ENDPOINT_PREMIUM_STATUS) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Invalid premium status response."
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
                    401 -> PaymentsApiResult.Unauthorized(
                        extractErrorMessage(bodyText) ?: "Authentication expired. Please sign in with Google again."
                    )
                    403 -> PaymentsApiResult.ServerError(
                        httpCode = 403,
                        message = extractErrorMessage(bodyText)
                            ?: "Payment verification was rejected by VEYRA servers."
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
                val key = item.firstNonBlankString("plan", "key", "short_code", "payment_link_url")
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
        val linkId = obj.firstNonBlankString("payment_link_id", "paymentLinkId")
        val returnedUrl = obj.firstNonBlankString("payment_link_url", "paymentLinkUrl")
        val safeUrl = if (PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl(returnedUrl)) {
            returnedUrl!!
        } else {
            planType.paymentLinkUrl
        }
        val validityDays = obj.optInt("validity_days", planType.validityDays)
            .takeIf { it > 0 }
            ?: planType.validityDays

        return TrustedPlanPricing(
            planType = planType,
            paymentLinkUrl = safeUrl,
            paymentLinkId = linkId,
            validityDays = validityDays,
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
        val subObj = json.optJSONObject("entitlement") ?: json.optJSONObject("subscription")
        val verified = when {
            json.has("verified") -> json.optBoolean("verified", false)
            subObj?.has("verified") == true -> subObj.optBoolean("verified", false)
            json.has("is_premium") -> json.optBoolean("is_premium", false)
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

        val planRaw = json.firstNonBlankString("plan", "payment_link_url")
            ?: subObj?.firstNonBlankString("plan", "payment_link_url")
        val paymentId = json.firstNonBlankString("last_payment_id", "payment_id", "subscription_id")
            ?: subObj?.firstNonBlankString("last_payment_id", "payment_id", "subscription_id")
        val rawActivated = json.optLongOrNull("activated_at", "activatedAt", "current_start")
            ?: subObj?.optLongOrNull("activated_at", "activatedAt", "current_start")
        val activatedMs = rawActivated?.let { normalizeEpochMs(it) }
        val rawExpiry = json.optLongOrNull("expires_at", "expiresAt", "current_period_end", "currentPeriodEnd", "current_end")
            ?: subObj?.optLongOrNull("expires_at", "expiresAt", "current_period_end", "currentPeriodEnd", "current_end")
        val expiryMs = rawExpiry?.let { normalizeEpochMs(it) }
        val uid = json.firstNonBlankString("uid", "firebaseUid")
            ?: subObj?.firstNonBlankString("uid", "firebaseUid")
        val duplicateIgnored = json.optBoolean("duplicate_ignored", false)
        val extended = json.optBoolean("extended_from_existing_expiry", false)
        val message = json.firstNonBlankString("message")

        return ServerEntitlementResponse(
            verified = verified,
            status = effectiveStatus,
            plan = PremiumPlanType.fromRaw(planRaw),
            lastPaymentId = paymentId,
            razorpayStatusRaw = rawStatus,
            activatedAtEpochMs = activatedMs,
            currentPeriodEndEpochMs = expiryMs,
            autoRenewEnabled = false,
            uid = uid,
            duplicateIgnored = duplicateIgnored,
            extendedFromExistingExpiry = extended,
            message = message
        )
    }

    private fun normalizeEpochMs(value: Long): Long =
        if (value in 1L..999_999_999_999L) value * 1000L else value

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
