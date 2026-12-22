package com.example.premium

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent

/**
 * Launches allowlisted VEYRA Razorpay Payment Links and server-created recurring Subscription
 * checkout URLs securely via Chrome Custom Tabs (with safe external browser fallback).
 *
 * Security invariants:
 * - Payment Link mode strictly allows ONLY `https://rzp.io/rzp/r4S9hTKY` and `https://rzp.io/rzp/dQdoEXA`.
 * - Recurring Subscription checkout mode strictly requires HTTPS + allowlisted Razorpay host
 *   (`rzp.io`, `api.razorpay.com`, `checkout.razorpay.com`).
 * - Zero Razorpay secrets or client-side activation callbacks exist in the launcher.
 */
object RazorpayCheckoutLauncher {

    private const val VEYRA_SPACE_BG = 0xFF060B17.toInt()

    fun resolveSafePaymentLinkUri(request: PaymentLinkLaunchRequest): Result<Uri> {
        val url = request.paymentLinkUrl.trim()
        if (request.isRecurringSubscriptionCheckout) {
            return resolveSafeSubscriptionCheckoutUri(url)
        }
        if (!PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl(url) || url != request.plan.paymentLinkUrl) {
            return Result.failure(
                SecurityException("Blocked mismatched or untrusted payment URL for ${request.plan.displayTitle}.")
            )
        }
        val uri = Uri.parse(url)
        if (!uri.scheme.equals("https", ignoreCase = true) || !uri.host.equals("rzp.io", ignoreCase = true)) {
            return Result.failure(
                SecurityException("Payment link must use HTTPS on rzp.io.")
            )
        }
        return Result.success(uri)
    }

    fun resolveSafeSubscriptionCheckoutUri(rawUrl: String): Result<Uri> {
        val url = rawUrl.trim()
        if (url.isEmpty()) {
            return Result.failure(IllegalArgumentException("Missing Razorpay checkout URL."))
        }
        val uri = runCatching { Uri.parse(url) }.getOrNull()
            ?: return Result.failure(SecurityException("Malformed checkout URL."))
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return Result.failure(SecurityException("Razorpay checkout URL must use HTTPS."))
        }
        if (!PremiumBillingConfig.isTrustedSubscriptionCheckoutHost(uri.host)) {
            return Result.failure(
                SecurityException("Blocked untrusted checkout host: ${uri.host.orEmpty()}.")
            )
        }
        return Result.success(uri)
    }

    fun openPaymentLink(
        activity: Activity,
        request: PaymentLinkLaunchRequest
    ): Result<Unit> {
        val uri = resolveSafePaymentLinkUri(request).getOrElse { return Result.failure(it) }
        return openTrustedUri(activity, uri)
    }

    fun openTrustedUri(activity: Activity, uri: Uri): Result<Unit> {
        return runCatching {
            val colorParams = CustomTabColorSchemeParams.Builder()
                .setToolbarColor(VEYRA_SPACE_BG)
                .setSecondaryToolbarColor(Color.BLACK)
                .build()

            val customTabsIntent = CustomTabsIntent.Builder()
                .setDefaultColorSchemeParams(colorParams)
                .setShowTitle(true)
                .setUrlBarHidingEnabled(false)
                .build()

            try {
                customTabsIntent.launchUrl(activity, uri)
            } catch (_: Throwable) {
                val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
                activity.startActivity(fallbackIntent)
            }
        }
    }
}
