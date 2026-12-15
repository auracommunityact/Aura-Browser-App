package com.example.premium

import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * Trusted configuration for VEYRA Browser LIVE Razorpay Payment Links backed by Cloudflare Workers.
 *
 * Billing & Security Invariants:
 * - Manual renewal only via two official Razorpay Payment Links (NO automatic recurring billing).
 * - Monthly Premium: https://rzp.io/rzp/r4S9hTKY (30 days validity).
 * - Yearly Premium:  https://rzp.io/rzp/dQdoEXA  (365 days validity).
 * - Razorpay Key Secret and Webhook Secret MUST NEVER exist in Android code, BuildConfig, or APK.
 * - Client-side return from a payment page NEVER unlocks Premium; backend verification via
 *   Razorpay REST APIs and signed webhooks is the sole source of truth.
 */
object PremiumBillingConfig {
    const val APP_NAME = "VEYRA Browser"
    const val PUBLISHER_NAME = "Aura Community ACT"
    const val PAYMENT_MODE = "LIVE"
    const val RENEWAL_MODE = "Manual Renewal Only"
    const val WORKER_BASE_URL = "https://veyra-payments-api.auralearning.workers.dev"
    const val FIREBASE_PROJECT_ID = "gen-lang-client-0843144820"

    const val MONTHLY_PAYMENT_LINK_URL = "https://rzp.io/rzp/r4S9hTKY"
    const val MONTHLY_SHORT_CODE = "r4S9hTKY"
    const val MONTHLY_VALIDITY_DAYS = 30
    const val MONTHLY_VALIDITY_MS = 30L * 24L * 60L * 60L * 1000L

    const val YEARLY_PAYMENT_LINK_URL = "https://rzp.io/rzp/dQdoEXA"
    const val YEARLY_SHORT_CODE = "dQdoEXA"
    const val YEARLY_VALIDITY_DAYS = 365
    const val YEARLY_VALIDITY_MS = 365L * 24L * 60L * 60L * 1000L

    const val ENDPOINT_HEALTH = "/health"
    const val ENDPOINT_AUTH_VERIFY = "/api/auth/verify"
    const val ENDPOINT_PLANS = "/api/subscriptions/plans"
    const val ENDPOINT_PAYMENT_LINK_INITIATE = "/api/payment-links/initiate"
    const val ENDPOINT_PAYMENT_LINK_VERIFY = "/api/payment-links/verify"
    const val ENDPOINT_PREMIUM_STATUS = "/api/subscriptions/status"

    private val TRUSTED_PAYMENT_LINK_URLS = setOf(
        MONTHLY_PAYMENT_LINK_URL,
        YEARLY_PAYMENT_LINK_URL
    )

    private val RAZORPAY_PAYMENT_ID_REGEX = Regex("^pay_[A-Za-z0-9]{8,40}$")

    /**
     * Strict allowlist ensuring the Android client ONLY ever opens the two official
     * VEYRA Razorpay Payment Links and can never be redirected to untrusted URLs.
     */
    fun isTrustedRazorpayPaymentLinkUrl(candidate: String?): Boolean {
        val clean = candidate?.trim().orEmpty()
        return clean in TRUSTED_PAYMENT_LINK_URLS
    }

    fun isValidRazorpayPaymentId(candidate: String?): Boolean {
        val clean = candidate?.trim().orEmpty()
        return RAZORPAY_PAYMENT_ID_REGEX.matches(clean)
    }
}

enum class PremiumPlanType(
    val apiValue: String,
    val paymentLinkUrl: String,
    val shortCode: String,
    val validityDays: Int,
    val validityDurationMs: Long,
    val displayTitle: String,
    val subscribeButtonLabel: String,
    val billingCycleSummary: String,
    val intervalSuffix: String
) {
    MONTHLY(
        apiValue = "monthly",
        paymentLinkUrl = PremiumBillingConfig.MONTHLY_PAYMENT_LINK_URL,
        shortCode = PremiumBillingConfig.MONTHLY_SHORT_CODE,
        validityDays = PremiumBillingConfig.MONTHLY_VALIDITY_DAYS,
        validityDurationMs = PremiumBillingConfig.MONTHLY_VALIDITY_MS,
        displayTitle = "Monthly Premium",
        subscribeButtonLabel = "Subscribe Monthly",
        billingCycleSummary = "30 days validity • Manual renewal only • No auto-billing",
        intervalSuffix = "/ 30 days"
    ),
    YEARLY(
        apiValue = "yearly",
        paymentLinkUrl = PremiumBillingConfig.YEARLY_PAYMENT_LINK_URL,
        shortCode = PremiumBillingConfig.YEARLY_SHORT_CODE,
        validityDays = PremiumBillingConfig.YEARLY_VALIDITY_DAYS,
        validityDurationMs = PremiumBillingConfig.YEARLY_VALIDITY_MS,
        displayTitle = "Yearly Premium",
        subscribeButtonLabel = "Subscribe Yearly",
        billingCycleSummary = "365 days validity • Manual renewal only • No auto-billing",
        intervalSuffix = "/ 365 days"
    );

    companion object {
        fun fromRaw(raw: String?): PremiumPlanType? {
            val normalized = raw?.trim().orEmpty()
            if (normalized.isEmpty()) return null
            return entries.firstOrNull {
                it.apiValue.equals(normalized, ignoreCase = true) ||
                    it.shortCode.equals(normalized, ignoreCase = true) ||
                    it.paymentLinkUrl.equals(normalized, ignoreCase = true) ||
                    it.name.equals(normalized, ignoreCase = true)
            }
        }
    }
}

/**
 * Trusted plan pricing metadata loaded from the backend Razorpay Payment Links API.
 * Prices are NEVER fabricated client-side; when unavailable from the server,
 * [formattedPrice] remains null and the UI directs the user to view the live price on Razorpay.
 */
data class TrustedPlanPricing(
    val planType: PremiumPlanType,
    val paymentLinkUrl: String = planType.paymentLinkUrl,
    val paymentLinkId: String? = null,
    val validityDays: Int = planType.validityDays,
    val amountSubunits: Long? = null,
    val currency: String? = null,
    val serverFormattedPrice: String? = null,
    val isPricingLoadedFromServer: Boolean = false
) {
    val formattedPrice: String?
        get() {
            if (!serverFormattedPrice.isNullOrBlank()) return serverFormattedPrice
            val subunits = amountSubunits ?: return null
            val curr = currency?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 3 } ?: return null
            return runCatching {
                val major = subunits / 100.0
                val formatter = NumberFormat.getCurrencyInstance(
                    if (curr == "INR") Locale("en", "IN") else Locale.US
                )
                formatter.currency = Currency.getInstance(curr)
                if (subunits % 100L == 0L) {
                    formatter.maximumFractionDigits = 0
                }
                formatter.format(major)
            }.getOrElse {
                val major = subunits / 100.0
                "$curr ${String.format(Locale.US, "%.2f", major)}"
            }
        }
}

/**
 * Paid features gated by verified VEYRA Premium entitlement.
 * Core browsing, tabs, search, bookmarks, downloads, history, settings, basic Incognito tab,
 * and Google authentication remain 100% free.
 */
enum class PremiumFeature(
    val id: String,
    val title: String,
    val shortBenefit: String
) {
    GHOST_CONTROL_CENTER(
        id = "ghost_control_center",
        title = "Ghost Mode Pro Suite",
        shortBenefit = "Biometric Ghost Lock, self-destruct timers, isolated identities & Ghost Shield analytics"
    ),
    PRIVATE_STORAGE(
        id = "private_storage",
        title = "VEYRA Private Encrypted Storage",
        shortBenefit = "Permanent AES-256-GCM encrypted vault integrated directly with Android Files"
    ),
    PRIVATE_DNS_AD_BLOCKER(
        id = "private_dns_ad_blocker",
        title = "Private DNS & Advanced Ad Blocker",
        shortBenefit = "Encrypted AdGuard/NextDNS DoH protection, tracker blocking & custom filter lists"
    ),
    PRO_APPEARANCE(
        id = "pro_appearance",
        title = "Pro Accent Palettes & Wallpapers",
        shortBenefit = "Custom futuristic accent colors and signature Start Page wallpapers"
    )
}

enum class SubscriptionEntitlementStatus(val label: String) {
    FREE("Free Plan"),
    ACTIVE("Premium Active"),
    PENDING_VERIFICATION("Verification Pending"),
    EXPIRED("Premium Expired"),
    CANCELLED("Cancelled"),
    HALTED("Payment Action Needed");

    companion object {
        fun fromServerStatus(raw: String?): SubscriptionEntitlementStatus {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "active", "authenticated", "paid", "captured" -> ACTIVE
                "created", "pending", "pending_verification" -> PENDING_VERIFICATION
                "expired", "completed" -> EXPIRED
                "cancelled", "canceled" -> CANCELLED
                "halted", "paused" -> HALTED
                else -> FREE
            }
        }
    }
}

/**
 * Authoritative entitlement snapshot derived exclusively from server-verified responses.
 * Returning from a Razorpay Payment Link NEVER sets [verifiedByServer] to true.
 */
data class PremiumEntitlementSnapshot(
    val firebaseUid: String? = null,
    val status: SubscriptionEntitlementStatus = SubscriptionEntitlementStatus.FREE,
    val activePlan: PremiumPlanType? = null,
    val lastPaymentId: String? = null,
    val razorpayStatusRaw: String? = null,
    val activatedAtEpochMs: Long? = null,
    val currentPeriodEndEpochMs: Long? = null,
    val autoRenewEnabled: Boolean = false,
    val verifiedByServer: Boolean = false,
    val lastSyncedAtEpochMs: Long? = null
) {
    fun isPremiumUnlocked(nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        if (!verifiedByServer) return false
        if (status != SubscriptionEntitlementStatus.ACTIVE) return false
        val expiry = currentPeriodEndEpochMs ?: return false
        if (expiry <= nowEpochMs) return false
        return true
    }

    fun normalizedForCurrentTime(nowEpochMs: Long = System.currentTimeMillis()): PremiumEntitlementSnapshot {
        val expiry = currentPeriodEndEpochMs
        if (status == SubscriptionEntitlementStatus.ACTIVE && expiry != null && expiry <= nowEpochMs) {
            return copy(status = SubscriptionEntitlementStatus.EXPIRED, verifiedByServer = false)
        }
        return this
    }

    /**
     * Calculates the projected expiry timestamp if this user completes a verified purchase now:
     * - Early renewal (active & expiry > now): extends existing expiry by +30d or +365d.
     * - New or expired purchase: starts from now + 30d or +365d.
     */
    fun projectedExpiryAfterRenewal(
        plan: PremiumPlanType,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Long {
        val currentExpiry = currentPeriodEndEpochMs
        return if (isPremiumUnlocked(nowEpochMs) && currentExpiry != null && currentExpiry > nowEpochMs) {
            currentExpiry + plan.validityDurationMs
        } else {
            nowEpochMs + plan.validityDurationMs
        }
    }
}

data class PaymentLinkLaunchRequest(
    val plan: PremiumPlanType,
    val paymentLinkUrl: String,
    val intentId: String? = null,
    val userEmail: String? = null
)

data class BackendReadinessInfo(
    val healthReachable: Boolean? = null,
    val authVerified: Boolean? = null,
    val plansEndpointAvailable: Boolean = true,
    val initiateEndpointAvailable: Boolean = true,
    val verificationEndpointAvailable: Boolean = true,
    val statusEndpointAvailable: Boolean = true
)

enum class PremiumNoticeSeverity {
    INFO,
    SUCCESS,
    WARNING,
    ERROR
}

data class PremiumStatusNotice(
    val title: String,
    val message: String,
    val severity: PremiumNoticeSeverity
)

data class PremiumUiState(
    val selectedPlan: PremiumPlanType = PremiumPlanType.MONTHLY,
    val plans: Map<PremiumPlanType, TrustedPlanPricing> = mapOf(
        PremiumPlanType.MONTHLY to TrustedPlanPricing(PremiumPlanType.MONTHLY),
        PremiumPlanType.YEARLY to TrustedPlanPricing(PremiumPlanType.YEARLY)
    ),
    val entitlement: PremiumEntitlementSnapshot = PremiumEntitlementSnapshot(),
    val isRefreshingStatus: Boolean = false,
    val isInitiatingPaymentLink: Boolean = false,
    val awaitingReturnVerificationPlan: PremiumPlanType? = null,
    val isVerifyingPayment: Boolean = false,
    val pendingConfirmationPlan: PremiumPlanType? = null,
    val pendingPaymentLinkLaunch: PaymentLinkLaunchRequest? = null,
    val showVerifyPaymentIdDialog: Boolean = false,
    val highlightedFeature: PremiumFeature? = null,
    val statusNotice: PremiumStatusNotice? = null,
    val backendReadiness: BackendReadinessInfo = BackendReadinessInfo()
) {
    val isBusy: Boolean
        get() = isRefreshingStatus || isInitiatingPaymentLink || isVerifyingPayment

    val isPremiumActive: Boolean
        get() = entitlement.isPremiumUnlocked()
}
