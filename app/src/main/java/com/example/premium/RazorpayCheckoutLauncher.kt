package com.example.premium

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent

/**
 * Launches the two official, allowlisted VEYRA Razorpay Payment Links securely via
 * Chrome Custom Tabs (with safe external browser fallback).
 *
 * Security invariants:
 * - Strictly enforces [PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl] so ONLY
 *   `https://rzp.io/rzp/r4S9hTKY` (Monthly) and `https://rzp.io/rzp/dQdoEXA` (Yearly) can open.
 * - Contains ZERO Razorpay secret keys or client-side payment success callbacks.
 * - Returning from the payment page NEVER activates Premium; all activation occurs exclusively
 *   through backend Razorpay API and signed webhook verification.
 */
object RazorpayCheckoutLauncher {

    private const val VEYRA_SPACE_BG = 0xFF060B17.toInt()

    fun resolveSafePaymentLinkUri(request: PaymentLinkLaunchRequest): Result<Uri> {
        val url = request.paymentLinkUrl.trim()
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

    fun openPaymentLink(
        activity: Activity,
        request: PaymentLinkLaunchRequest
    ): Result<Unit> {
        val uri = resolveSafePaymentLinkUri(request).getOrElse { return Result.failure(it) }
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
