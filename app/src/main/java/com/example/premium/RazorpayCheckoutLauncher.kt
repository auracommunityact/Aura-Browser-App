package com.example.premium

import android.app.Activity
import android.content.Context
import android.util.Log
import com.razorpay.Checkout
import com.razorpay.PaymentData
import org.json.JSONObject

/**
 * Encapsulates official Razorpay Android Checkout SDK initialization, payload construction,
 * and callback normalization for VEYRA Browser LIVE subscriptions.
 */
object RazorpayCheckoutLauncher {

    private const val TAG = "VeyraRazorpayCheckout"
    private const val VEYRA_THEME_HEX = "#00CFFF"

    fun preloadSafely(context: Context) {
        runCatching {
            Checkout.preload(context.applicationContext)
        }.onFailure { err ->
            Log.w(TAG, "Razorpay preload skipped: ${err.javaClass.simpleName}")
        }
    }

    /**
     * Builds the official Razorpay Subscription Checkout options payload.
     * Uses ONLY the backend-generated `subscription_id` and public presentation options.
     */
    fun buildSubscriptionCheckoutOptions(request: CheckoutLaunchRequest): JSONObject {
        return JSONObject().apply {
            put("name", PremiumBillingConfig.APP_NAME)
            put("description", "VEYRA Premium • ${request.plan.displayTitle}")
            put("subscription_id", request.subscriptionId)
            put("send_sms_hash", true)
            put(
                "theme",
                JSONObject().apply {
                    put("color", VEYRA_THEME_HEX)
                }
            )
            put(
                "retry",
                JSONObject().apply {
                    put("enabled", true)
                    put("max_count", 2)
                }
            )
            val prefill = JSONObject().apply {
                request.userEmail?.trim()?.takeIf { it.isNotEmpty() }?.let { put("email", it) }
                request.userName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("name", it) }
                request.userContact?.trim()?.takeIf { it.isNotEmpty() }?.let { put("contact", it) }
            }
            if (prefill.length() > 0) {
                put("prefill", prefill)
            }
            put(
                "notes",
                JSONObject().apply {
                    put("app", PremiumBillingConfig.APP_NAME)
                    put("publisher", PremiumBillingConfig.PUBLISHER_NAME)
                    put("plan", request.plan.apiValue)
                    put("plan_id", request.plan.razorpayPlanId)
                }
            )
        }
    }

    fun openCheckout(
        activity: Activity,
        request: CheckoutLaunchRequest
    ): Result<Unit> {
        if (!PremiumBillingConfig.isValidLivePublicKeyId(request.razorpayKeyId)) {
            return Result.failure(
                IllegalStateException(
                    "Razorpay LIVE public Key ID (rzp_live_...) is not configured. Set RAZORPAY_KEY_ID in Secrets."
                )
            )
        }
        if (request.subscriptionId.isBlank()) {
            return Result.failure(IllegalArgumentException("Missing Razorpay subscription ID."))
        }
        return runCatching {
            val checkout = Checkout()
            checkout.setKeyID(request.razorpayKeyId)
            val options = buildSubscriptionCheckoutOptions(request)
            checkout.open(activity, options)
        }
    }

    /**
     * Extracts Razorpay subscription payment callback details from [PaymentData].
     * Never unlocks Premium locally — caller MUST verify signature server-side.
     */
    fun parseSuccessCallback(
        razorpayPaymentId: String?,
        paymentData: PaymentData?,
        expectedSubscriptionId: String?
    ): RazorpayCheckoutCallback {
        val rawData = paymentData?.data
        val paymentId = paymentData?.paymentId?.trim()?.takeIf { it.isNotEmpty() }
            ?: razorpayPaymentId?.trim()?.takeIf { it.isNotEmpty() }
            ?: rawData?.optString("razorpay_payment_id")?.trim()?.takeIf { it.isNotEmpty() }
            .orEmpty()

        val subscriptionId = rawData?.optString("razorpay_subscription_id")?.trim()?.takeIf { it.isNotEmpty() }
            ?: expectedSubscriptionId?.trim()?.takeIf { it.isNotEmpty() }
            .orEmpty()

        val signature = paymentData?.signature?.trim()?.takeIf { it.isNotEmpty() }
            ?: rawData?.optString("razorpay_signature")?.trim()?.takeIf { it.isNotEmpty() }
            .orEmpty()

        if (paymentId.isBlank() || subscriptionId.isBlank() || signature.isBlank()) {
            return RazorpayCheckoutCallback.Error(
                code = -1,
                message = "Checkout completed without full verification parameters. Tap Check Subscription Status to sync."
            )
        }
        return RazorpayCheckoutCallback.Success(
            paymentId = paymentId,
            subscriptionId = subscriptionId,
            signature = signature
        )
    }

    fun parseErrorCallback(
        code: Int,
        rawResponse: String?
    ): RazorpayCheckoutCallback {
        val extractedDescription = runCatching {
            if (rawResponse.isNullOrBlank()) null
            else {
                val root = JSONObject(rawResponse)
                root.optJSONObject("error")?.optString("description")?.takeIf { it.isNotBlank() }
                    ?: root.optString("description").takeIf { it.isNotBlank() }
            }
        }.getOrNull()

        return when (code) {
            Checkout.PAYMENT_CANCELED -> RazorpayCheckoutCallback.Cancelled(
                "Payment was cancelled before completion. Your account has not been charged."
            )
            Checkout.NETWORK_ERROR -> RazorpayCheckoutCallback.Error(
                code = code,
                message = "Network error during Razorpay Checkout. Check your connection and try again."
            )
            Checkout.TLS_ERROR -> RazorpayCheckoutCallback.Error(
                code = code,
                message = "Secure connection (TLS) error during Checkout. Please update Android System WebView and retry."
            )
            Checkout.INVALID_OPTIONS -> RazorpayCheckoutCallback.Error(
                code = code,
                message = extractedDescription
                    ?: "Checkout configuration rejected by Razorpay. Verify your LIVE Key ID matches the backend."
            )
            else -> RazorpayCheckoutCallback.Error(
                code = code,
                message = extractedDescription
                    ?: "Payment could not be completed (code $code). You can retry safely."
            )
        }
    }
}
