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
    val shortUrl: String?,
    val keyId: String?,
    val plan: PremiumPlanType,
    val planId: String,
    val status: SubscriptionEntitlementStatus,
    val amountSubunits: Long?,
    val currency: String?,
    val isUpgrade: Boolean = false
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
    val subscriptionId: String? = null,
    val shortUrl: String? = null,
    val lastPaymentId: String?,
    val lastPaymentStatus: String? = null,
    val razorpayStatusRaw: String?,
    val activatedAtEpochMs: Long?,
    val nextBillingAtEpochMs: Long? = null,
    val currentPeriodEndEpochMs: Long?,
    val autoRenewEnabled: Boolean,
    val cancelAtCycleEnd: Boolean = false,
    val cancellationStatus: String = "none",
    val cancelledAtEpochMs: Long? = null,
    val paymentHistory: List<PaymentHistoryEntry> = emptyList(),
    val uid: String?,
    val duplicateIgnored: Boolean = false,
    val extendedFromExistingExpiry: Boolean = false,
    val signatureVerified: Boolean = false,
    val message: String? = null
)

/**
 * Production HTTPS client communicating with the VEYRA Cloudflare Workers payments backend
 * (`https://veyra-payments-api.auralearning.workers.dev`).
 *
 * Security invariants:
 * - Authenticates user requests strictly via `Authorization: Bearer <FIREBASE_ID_TOKEN>`.
 * - Never sends client-asserted `isPremium` or client-asserted UID flags.
 * - Never logs Bearer tokens, signatures, secrets, or sensitive customer data.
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

    suspend fun createSubscription(
        firebaseIdToken: String,
        plan: PremiumPlanType,
        isUpgrade: Boolean = false
    ): PaymentsApiResult<CreateSubscriptionResult> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("plan", plan.apiValue)
            put("plan_id", plan.razorpayPlanId)
            if (isUpgrade) {
                put("upgrade", true)
            }
        }
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_SUBSCRIPTION_CREATE))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .build()

        executeRequest(request, PremiumBillingConfig.ENDPOINT_SUBSCRIPTION_CREATE) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Invalid subscription creation response."
                )
            val subId = json.firstNonBlankString("subscription_id", "subscriptionId", "id")
            if (subId.isNullOrBlank() || !PremiumBillingConfig.isValidRazorpaySubscriptionId(subId)) {
                return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Backend returned an invalid Razorpay subscription ID."
                )
            }
            PaymentsApiResult.Success(
                CreateSubscriptionResult(
                    subscriptionId = subId,
                    shortUrl = json.firstNonBlankString("short_url", "shortUrl"),
                    keyId = json.firstNonBlankString("key_id", "keyId"),
                    plan = PremiumPlanType.fromRaw(json.firstNonBlankString("plan", "plan_id")) ?: plan,
                    planId = json.firstNonBlankString("plan_id", "planId") ?: plan.razorpayPlanId,
                    status = SubscriptionEntitlementStatus.fromServerStatus(
                        json.firstNonBlankString("status")
                    ),
                    amountSubunits = json.optLongOrNull("amount_subunits", "amount"),
                    currency = json.firstNonBlankString("currency"),
                    isUpgrade = json.optBoolean("upgrade", isUpgrade)
                )
            )
        }
    }

    suspend fun verifySubscriptionPayment(
        firebaseIdToken: String,
        subscriptionId: String,
        paymentId: String? = null,
        signature: String? = null
    ): PaymentsApiResult<ServerEntitlementResponse> = withContext(Dispatchers.IO) {
        val cleanSubId = subscriptionId.trim()
        if (!PremiumBillingConfig.isValidRazorpaySubscriptionId(cleanSubId)) {
            return@withContext PaymentsApiResult.ServerError(
                400,
                "Invalid Razorpay Subscription ID."
            )
        }
        val cleanPayId = paymentId?.trim().orEmpty()
        if (cleanPayId.isNotEmpty() && !PremiumBillingConfig.isValidRazorpayPaymentId(cleanPayId)) {
            return@withContext PaymentsApiResult.ServerError(
                400,
                "Please enter a valid Razorpay Payment ID (starts with pay_)."
            )
        }
        val payload = JSONObject().apply {
            put("razorpay_subscription_id", cleanSubId)
            if (cleanPayId.isNotEmpty()) put("razorpay_payment_id", cleanPayId)
            if (!signature.isNullOrBlank()) put("razorpay_signature", signature.trim())
        }
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_SUBSCRIPTION_VERIFY))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .build()

        executeRequest(request, PremiumBillingConfig.ENDPOINT_SUBSCRIPTION_VERIFY) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Invalid subscription verification response."
                )
            PaymentsApiResult.Success(parseEntitlementPayload(json, defaultVerifiedFlag = false))
        }
    }

    suspend fun cancelSubscription(
        firebaseIdToken: String,
        subscriptionId: String,
        cancelAtCycleEnd: Boolean = true
    ): PaymentsApiResult<ServerEntitlementResponse> = withContext(Dispatchers.IO) {
        val cleanSubId = subscriptionId.trim()
        if (!PremiumBillingConfig.isValidRazorpaySubscriptionId(cleanSubId)) {
            return@withContext PaymentsApiResult.ServerError(
                400,
                "No recurring Razorpay subscription found to cancel."
            )
        }
        val payload = JSONObject().apply {
            put("subscription_id", cleanSubId)
            put("cancel_at_cycle_end", cancelAtCycleEnd)
        }
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_SUBSCRIPTION_CANCEL))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .build()

        executeRequest(request, PremiumBillingConfig.ENDPOINT_SUBSCRIPTION_CANCEL) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.ServerError(
                    502,
                    "Invalid cancellation response."
                )
            PaymentsApiResult.Success(parseEntitlementPayload(json, defaultVerifiedFlag = false))
        }
    }

    suspend fun fetchPaymentHistory(
        firebaseIdToken: String
    ): PaymentsApiResult<List<PaymentHistoryEntry>> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_SUBSCRIPTION_HISTORY))
            .get()
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Accept", "application/json")
            .build()
        executeRequest(request, PremiumBillingConfig.ENDPOINT_SUBSCRIPTION_HISTORY) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.Success(emptyList())
            PaymentsApiResult.Success(parsePaymentHistory(json.optJSONArray("payment_history")))
        }
    }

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

    suspend fun fetchCustomerInvoices(
        firebaseIdToken: String
    ): PaymentsApiResult<List<InvoiceSummary>> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildEndpointUrl(PremiumBillingConfig.ENDPOINT_INVOICES))
            .get()
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Accept", "application/json")
            .build()

        executeRequest(request, PremiumBillingConfig.ENDPOINT_INVOICES) { bodyText ->
            val json = parseJsonOrNull(bodyText)
                ?: return@executeRequest PaymentsApiResult.Success(emptyList())
            val arr = json.optJSONArray("invoices") ?: JSONArray()
            val list = mutableListOf<InvoiceSummary>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.firstNonBlankString("invoice_id") ?: continue
                list.add(
                    InvoiceSummary(
                        invoiceId = id,
                        invoiceNumber = obj.firstNonBlankString("invoice_number") ?: id,
                        orderNumber = obj.firstNonBlankString("order_number") ?: id,
                        productName = obj.firstNonBlankString("product_name") ?: "VEYRA Premium",
                        durationLabel = obj.firstNonBlankString("duration_label"),
                        amountSubunits = obj.optLong("amount_subunits", 0L),
                        finalCostSubunits = obj.optLong("final_cost_subunits", 0L),
                        totalRefundSubunits = obj.optLong("total_refund_subunits", 0L),
                        currency = obj.firstNonBlankString("currency") ?: "INR",
                        status = obj.firstNonBlankString("status") ?: "PENDING",
                        razorpayPaymentId = obj.firstNonBlankString("razorpay_payment_id"),
                        paymentSource = obj.firstNonBlankString("payment_source") ?: "Razorpay",
                        orderDateEpochMs = obj.optLongOrNull("order_date", "created_at")
                            ?.let { normalizeEpochMs(it) },
                        emailDeliveryStatus = obj.firstNonBlankString("email_delivery_status")
                            ?: "PENDING_EMAIL_CONFIG",
                        refundCount = obj.optInt("refund_count", 0)
                    )
                )
            }
            PaymentsApiResult.Success(list)
        }
    }

    suspend fun downloadCustomerInvoicePdf(
        firebaseIdToken: String,
        invoiceId: String
    ): PaymentsApiResult<ByteArray> = downloadBinaryPdf(
        endpoint = "${PremiumBillingConfig.ENDPOINT_INVOICES}/${invoiceId.trim()}/pdf",
        firebaseIdToken = firebaseIdToken
    )

    suspend fun downloadCustomerRefundPdf(
        firebaseIdToken: String,
        invoiceId: String,
        refundId: String
    ): PaymentsApiResult<ByteArray> = downloadBinaryPdf(
        endpoint = "${PremiumBillingConfig.ENDPOINT_INVOICES}/${invoiceId.trim()}/refunds/${refundId.trim()}/pdf",
        firebaseIdToken = firebaseIdToken
    )

    private suspend fun downloadBinaryPdf(
        endpoint: String,
        firebaseIdToken: String
    ): PaymentsApiResult<ByteArray> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildEndpointUrl(endpoint))
            .get()
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Accept", "application/pdf")
            .build()
        try {
            httpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> {
                        val bytes = response.body?.bytes()
                            ?: return@use PaymentsApiResult.ServerError(502, "Empty PDF response.")
                        PaymentsApiResult.Success(bytes)
                    }
                    401 -> PaymentsApiResult.Unauthorized(
                        "Authentication expired. Please sign in with Google again."
                    )
                    403 -> PaymentsApiResult.ServerError(
                        403,
                        "You are not authorized to download this invoice."
                    )
                    404 -> PaymentsApiResult.EndpointNotImplemented(endpoint, 404)
                    else -> PaymentsApiResult.ServerError(
                        response.code,
                        "Unable to download invoice PDF (HTTP ${response.code})."
                    )
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Network error downloading PDF $endpoint: ${e.javaClass.simpleName}")
            PaymentsApiResult.NetworkError("Unable to download invoice PDF. Check your connection.")
        } catch (e: Throwable) {
            Log.e(TAG, "Unexpected PDF download error $endpoint: ${e.javaClass.simpleName}")
            PaymentsApiResult.ServerError(500, "Unexpected error downloading invoice PDF.")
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
                        extractErrorMessage(bodyText)
                            ?: "Authentication expired. Please sign in with Google again."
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
                val key = item.firstNonBlankString("plan", "plan_id", "key", "short_code", "payment_link_url")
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
        val planId = obj.firstNonBlankString("plan_id", "planId") ?: planType.razorpayPlanId
        val returnedUrl = obj.firstNonBlankString("payment_link_url", "paymentLinkUrl")
        val safeUrl = if (PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl(returnedUrl)) {
            returnedUrl!!
        } else {
            planType.paymentLinkUrl
        }
        val validityDays = obj.optInt("validity_days", planType.validityDays)
            .takeIf { it > 0 }
            ?: planType.validityDays
        val isRecurring = if (obj.has("auto_renew")) {
            obj.optBoolean("auto_renew", true)
        } else {
            !obj.optBoolean("manual_renewal", false)
        }

        return TrustedPlanPricing(
            planType = planType,
            razorpayPlanId = planId,
            paymentLinkUrl = safeUrl,
            paymentLinkId = linkId,
            validityDays = validityDays,
            amountSubunits = amountSubunits,
            currency = currency,
            serverFormattedPrice = formatted,
            isRecurring = isRecurring,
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
        val cancelAtCycleEnd = json.optBoolean("cancel_at_cycle_end", false) ||
            subObj?.optBoolean("cancel_at_cycle_end", false) == true
        val effectiveStatus = if (
            !verified &&
            parsedStatus == SubscriptionEntitlementStatus.ACTIVE
        ) {
            SubscriptionEntitlementStatus.PENDING_VERIFICATION
        } else {
            parsedStatus
        }

        val planRaw = json.firstNonBlankString("plan", "plan_id", "payment_link_url")
            ?: subObj?.firstNonBlankString("plan", "plan_id", "payment_link_url")
        val subscriptionId = json.firstNonBlankString("subscription_id", "subscriptionId")
            ?: subObj?.firstNonBlankString("subscription_id", "subscriptionId")
        val shortUrl = json.firstNonBlankString("short_url", "shortUrl")
            ?: subObj?.firstNonBlankString("short_url", "shortUrl")
        val paymentId = json.firstNonBlankString("last_payment_id", "payment_id")
            ?: subObj?.firstNonBlankString("last_payment_id", "payment_id")
        val lastPaymentStatus = json.firstNonBlankString("last_payment_status")
            ?: subObj?.firstNonBlankString("last_payment_status")
        val rawActivated = json.optLongOrNull("activated_at", "activatedAt", "current_start")
            ?: subObj?.optLongOrNull("activated_at", "activatedAt", "current_start")
        val activatedMs = rawActivated?.let { normalizeEpochMs(it) }
        val rawNextBilling = json.optLongOrNull("next_billing_at", "nextBillingAt", "charge_at")
            ?: subObj?.optLongOrNull("next_billing_at", "nextBillingAt", "charge_at")
        val nextBillingMs = rawNextBilling?.let { normalizeEpochMs(it) }
        val rawExpiry = json.optLongOrNull(
            "expires_at", "expiresAt", "current_period_end", "currentPeriodEnd", "current_end"
        ) ?: subObj?.optLongOrNull(
            "expires_at", "expiresAt", "current_period_end", "currentPeriodEnd", "current_end"
        )
        val expiryMs = rawExpiry?.let { normalizeEpochMs(it) }
        val rawCancelled = json.optLongOrNull("cancelled_at", "cancelledAt")
            ?: subObj?.optLongOrNull("cancelled_at", "cancelledAt")
        val cancelledMs = rawCancelled?.let { normalizeEpochMs(it) }
        val autoRenew = json.optBoolean("auto_renew", false) && !cancelAtCycleEnd
        val cancellationStatus = json.firstNonBlankString("cancellation_status")
            ?: subObj?.firstNonBlankString("cancellation_status")
            ?: if (effectiveStatus == SubscriptionEntitlementStatus.CANCELLED) {
                if (cancelAtCycleEnd) "scheduled_at_cycle_end" else "cancelled"
            } else {
                "none"
            }
        val uid = json.firstNonBlankString("uid", "firebaseUid")
            ?: subObj?.firstNonBlankString("uid", "firebaseUid")
        val history = parsePaymentHistory(
            json.optJSONArray("payment_history") ?: subObj?.optJSONArray("payment_history")
        )

        return ServerEntitlementResponse(
            verified = verified,
            status = effectiveStatus,
            plan = PremiumPlanType.fromRaw(planRaw),
            subscriptionId = subscriptionId,
            shortUrl = shortUrl,
            lastPaymentId = paymentId,
            lastPaymentStatus = lastPaymentStatus,
            razorpayStatusRaw = rawStatus,
            activatedAtEpochMs = activatedMs,
            nextBillingAtEpochMs = if (autoRenew) nextBillingMs else null,
            currentPeriodEndEpochMs = expiryMs,
            autoRenewEnabled = autoRenew,
            cancelAtCycleEnd = cancelAtCycleEnd,
            cancellationStatus = cancellationStatus,
            cancelledAtEpochMs = cancelledMs,
            paymentHistory = history,
            uid = uid,
            duplicateIgnored = json.optBoolean("duplicate_ignored", false),
            extendedFromExistingExpiry = json.optBoolean("extended_from_existing_expiry", false),
            signatureVerified = json.optBoolean("signature_verified", false),
            message = json.firstNonBlankString("message")
        )
    }

    private fun parsePaymentHistory(array: JSONArray?): List<PaymentHistoryEntry> {
        if (array == null || array.length() == 0) return emptyList()
        val entries = mutableListOf<PaymentHistoryEntry>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val paymentId = obj.firstNonBlankString("payment_id", "paymentId", "id") ?: continue
            entries.add(
                PaymentHistoryEntry(
                    paymentId = paymentId,
                    subscriptionId = obj.firstNonBlankString("subscription_id", "subscriptionId"),
                    plan = PremiumPlanType.fromRaw(obj.firstNonBlankString("plan", "plan_id")),
                    amountSubunits = obj.optLongOrNull("amount_subunits", "amount"),
                    currency = obj.firstNonBlankString("currency"),
                    status = obj.firstNonBlankString("status") ?: "unknown",
                    paidAtEpochMs = obj.optLongOrNull("paid_at", "paidAt", "created_at")
                        ?.let { normalizeEpochMs(it) },
                    source = obj.firstNonBlankString("source") ?: "subscription"
                )
            )
        }
        return entries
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
