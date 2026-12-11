package com.example.premium

import com.example.BuildConfig
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * Trusted configuration for VEYRA Browser LIVE Razorpay Subscriptions backed by Cloudflare Workers.
 *
 * Security notes:
 * - Only non-secret public identifiers and endpoints are declared here.
 * - Razorpay Key Secret and Webhook Secret MUST NEVER exist in Android code, BuildConfig, or APK.
 * - The public Live Razorpay Key ID (`rzp_live_...`) is supplied separately via Secrets / BuildConfig.
 */
object PremiumBillingConfig {
    const val APP_NAME = "VEYRA Browser"
    const val PUBLISHER_NAME = "Aura Community ACT"
    const val PAYMENT_MODE = "LIVE"
    const val WORKER_BASE_URL = "https://veyra-payments-api.auralearning.workers.dev"
    const val FIREBASE_PROJECT_ID = "gen-lang-client-0843144820"

    const val MONTHLY_PLAN_ID = "plan_UAhPh8vJKD9Q12"
    const val MONTHLY_TOTAL_COUNT = 12

    const val YEARLY_PLAN_ID = "plan_UAhRPaNcy1lpQh"
    const val YEARLY_TOTAL_COUNT = 1

    const val ENDPOINT_HEALTH = "/health"
    const val ENDPOINT_AUTH_VERIFY = "/api/auth/verify"
    const val ENDPOINT_SUBSCRIPTIONS_CREATE = "/api/subscriptions/create"
    const val ENDPOINT_SUBSCRIPTIONS_PLANS = "/api/subscriptions/plans"
    const val ENDPOINT_SUBSCRIPTIONS_VERIFY = "/api/subscriptions/verify"
    const val ENDPOINT_SUBSCRIPTIONS_STATUS = "/api/subscriptions/status"

    private const val PLACEHOLDER_KEY_VALUE = "RAZORPAY_LIVE_KEY_ID_PLACEHOLDER"

    /**
     * Resolves a validated LIVE Razorpay public Key ID (`rzp_live_...`).
     * Prefers the separately configured [BuildConfig.RAZORPAY_KEY_ID] (from Secrets panel),
     * falling back to a backend-provided public `key_id` only if it is a valid live public key.
     * Never accepts placeholder values, blank strings, or test keys in LIVE mode.
     */
    fun resolveLivePublicKeyId(
        configuredKeyId: String = BuildConfig.RAZORPAY_KEY_ID,
        backendKeyId: String? = null
    ): String? {
        val local = configuredKeyId.trim()
        if (isValidLivePublicKeyId(local)) return local
        val remote = backendKeyId?.trim().orEmpty()
        if (isValidLivePublicKeyId(remote)) return remote
        return null
    }

    fun isValidLivePublicKeyId(candidate: String): Boolean {
        if (candidate.isBlank()) return false
        if (candidate.equals(PLACEHOLDER_KEY_VALUE, ignoreCase = true)) return false
        return candidate.startsWith("rzp_live_") && candidate.length >= 14
    }
}

enum class PremiumPlanType(
    val apiValue: String,
    val razorpayPlanId: String,
    val totalCount: Int,
    val displayTitle: String,
    val billingCycleSummary: String,
    val intervalSuffix: String
) {
    MONTHLY(
        apiValue = "monthly",
        razorpayPlanId = PremiumBillingConfig.MONTHLY_PLAN_ID,
        totalCount = PremiumBillingConfig.MONTHLY_TOTAL_COUNT,
        displayTitle = "Monthly",
        billingCycleSummary = "12 monthly billing cycles",
        intervalSuffix = "/ month"
    ),
    YEARLY(
        apiValue = "yearly",
        razorpayPlanId = PremiumBillingConfig.YEARLY_PLAN_ID,
        totalCount = PremiumBillingConfig.YEARLY_TOTAL_COUNT,
        displayTitle = "Yearly",
        billingCycleSummary = "1 annual billing cycle",
        intervalSuffix = "/ year"
    );

    companion object {
        fun fromRaw(raw: String?): PremiumPlanType? {
            val normalized = raw?.trim().orEmpty()
            if (normalized.isEmpty()) return null
            return entries.firstOrNull {
                it.apiValue.equals(normalized, ignoreCase = true) ||
                    it.razorpayPlanId.equals(normalized, ignoreCase = true) ||
                    it.name.equals(normalized, ignoreCase = true)
            }
        }
    }
}

/**
 * Trusted plan pricing metadata loaded from the backend Razorpay Plan API.
 * Prices are NEVER fabricated client-side; when unavailable from the server,
 * [formattedPrice] remains null and the UI shows the official Razorpay Plan ID instead.
 */
data class TrustedPlanPricing(
    val planType: PremiumPlanType,
    val razorpayPlanId: String = planType.razorpayPlanId,
    val totalCount: Int = planType.totalCount,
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
 * Paid features gated by verified VEYRA Premium subscription entitlement.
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
    EXPIRED("Subscription Expired"),
    CANCELLED("Subscription Cancelled"),
    HALTED("Payment Action Needed");

    companion object {
        fun fromServerStatus(raw: String?): SubscriptionEntitlementStatus {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "active", "authenticated" -> ACTIVE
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
 * Client-side Checkout callbacks NEVER set [verifiedByServer] to true.
 */
data class PremiumEntitlementSnapshot(
    val firebaseUid: String? = null,
    val status: SubscriptionEntitlementStatus = SubscriptionEntitlementStatus.FREE,
    val activePlan: PremiumPlanType? = null,
    val subscriptionId: String? = null,
    val razorpayStatusRaw: String? = null,
    val currentPeriodEndEpochMs: Long? = null,
    val autoRenewEnabled: Boolean? = null,
    val verifiedByServer: Boolean = false,
    val lastSyncedAtEpochMs: Long? = null
) {
    fun isPremiumUnlocked(nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        if (!verifiedByServer) return false
        if (status != SubscriptionEntitlementStatus.ACTIVE) return false
        val expiry = currentPeriodEndEpochMs
        if (expiry != null && expiry <= nowEpochMs) return false
        return true
    }

    fun normalizedForCurrentTime(nowEpochMs: Long = System.currentTimeMillis()): PremiumEntitlementSnapshot {
        val expiry = currentPeriodEndEpochMs
        if (status == SubscriptionEntitlementStatus.ACTIVE && expiry != null && expiry <= nowEpochMs) {
            return copy(status = SubscriptionEntitlementStatus.EXPIRED)
        }
        return this
    }
}

data class CheckoutLaunchRequest(
    val subscriptionId: String,
    val razorpayKeyId: String,
    val plan: PremiumPlanType,
    val userEmail: String?,
    val userName: String?,
    val userContact: String? = null
)

sealed interface RazorpayCheckoutCallback {
    data class Success(
        val paymentId: String,
        val subscriptionId: String,
        val signature: String
    ) : RazorpayCheckoutCallback

    data class Cancelled(val message: String) : RazorpayCheckoutCallback
    data class Error(val code: Int, val message: String) : RazorpayCheckoutCallback
}

data class BackendReadinessInfo(
    val healthReachable: Boolean? = null,
    val authVerified: Boolean? = null,
    val plansEndpointAvailable: Boolean = true,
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
    val selectedPlan: PremiumPlanType = PremiumPlanType.YEARLY,
    val plans: Map<PremiumPlanType, TrustedPlanPricing> = mapOf(
        PremiumPlanType.MONTHLY to TrustedPlanPricing(PremiumPlanType.MONTHLY),
        PremiumPlanType.YEARLY to TrustedPlanPricing(PremiumPlanType.YEARLY)
    ),
    val entitlement: PremiumEntitlementSnapshot = PremiumEntitlementSnapshot(),
    val isRefreshingStatus: Boolean = false,
    val isCreatingSubscription: Boolean = false,
    val isCheckoutActive: Boolean = false,
    val isVerifyingPayment: Boolean = false,
    val pendingConfirmationPlan: PremiumPlanType? = null,
    val pendingCheckoutLaunch: CheckoutLaunchRequest? = null,
    val highlightedFeature: PremiumFeature? = null,
    val statusNotice: PremiumStatusNotice? = null,
    val backendReadiness: BackendReadinessInfo = BackendReadinessInfo()
) {
    val isBusy: Boolean
        get() = isRefreshingStatus || isCreatingSubscription || isCheckoutActive || isVerifyingPayment

    val isPremiumActive: Boolean
        get() = entitlement.isPremiumUnlocked()
}
