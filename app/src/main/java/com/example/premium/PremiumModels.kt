package com.example.premium

import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * Trusted configuration for VEYRA Browser LIVE Razorpay Subscriptions & Payment Links
 * backed by Cloudflare Workers.
 *
 * Security Invariants:
 * - Razorpay Key Secret and Webhook Secret MUST NEVER exist in Android code, BuildConfig, or APK.
 * - Client-side checkout return NEVER unlocks Premium; server-side verification via
 *   Razorpay REST APIs, HMAC-SHA256 signatures, and signed webhooks is the sole source of truth.
 */
object PremiumBillingConfig {
    const val APP_NAME = "VEYRA Browser"
    const val PUBLISHER_NAME = "Aura Community ACT"
    const val PAYMENT_MODE = "LIVE"
    const val RENEWAL_MODE = "Manual Renewal Only"
    const val WORKER_BASE_URL = "https://veyra-payments-api.auralearning.workers.dev"
    const val FIREBASE_PROJECT_ID = "gen-lang-client-0843144820"

    // Recurring Razorpay Subscription Plan IDs (LIVE MODE)
    const val MONTHLY_RAZORPAY_PLAN_ID = "plan_UAhPh8vJKD9Q12"
    const val YEARLY_RAZORPAY_PLAN_ID = "plan_UAhRPaNcy1lpQh"

    // Existing official Razorpay Payment Links (backward-compatible manual renewal)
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
    const val ENDPOINT_SUBSCRIPTION_CREATE = "/api/subscriptions/create"
    const val ENDPOINT_SUBSCRIPTION_VERIFY = "/api/subscriptions/verify"
    const val ENDPOINT_SUBSCRIPTION_CANCEL = "/api/subscriptions/cancel"
    const val ENDPOINT_SUBSCRIPTION_HISTORY = "/api/subscriptions/history"
    const val ENDPOINT_PAYMENT_LINK_INITIATE = "/api/payment-links/initiate"
    const val ENDPOINT_PAYMENT_LINK_VERIFY = "/api/payment-links/verify"
    const val ENDPOINT_PREMIUM_STATUS = "/api/subscriptions/status"
    const val ENDPOINT_INVOICES = "/api/invoices"

    private val TRUSTED_PAYMENT_LINK_URLS = setOf(
        MONTHLY_PAYMENT_LINK_URL,
        YEARLY_PAYMENT_LINK_URL
    )

    private val TRUSTED_SUBSCRIPTION_CHECKOUT_HOSTS = setOf(
        "rzp.io",
        "api.razorpay.com",
        "checkout.razorpay.com"
    )

    private val RAZORPAY_PAYMENT_ID_REGEX = Regex("^pay_[A-Za-z0-9]{8,40}$")
    private val RAZORPAY_SUBSCRIPTION_ID_REGEX = Regex("^sub_[A-Za-z0-9]{8,40}$")

    fun isTrustedRazorpayPaymentLinkUrl(candidate: String?): Boolean {
        val clean = candidate?.trim().orEmpty()
        return clean in TRUSTED_PAYMENT_LINK_URLS
    }

    fun isTrustedSubscriptionCheckoutHost(host: String?): Boolean {
        val clean = host?.trim()?.lowercase(Locale.US).orEmpty()
        return clean in TRUSTED_SUBSCRIPTION_CHECKOUT_HOSTS
    }

    fun isValidRazorpayPaymentId(candidate: String?): Boolean {
        val clean = candidate?.trim().orEmpty()
        return RAZORPAY_PAYMENT_ID_REGEX.matches(clean)
    }

    fun isValidRazorpaySubscriptionId(candidate: String?): Boolean {
        val clean = candidate?.trim().orEmpty()
        return RAZORPAY_SUBSCRIPTION_ID_REGEX.matches(clean)
    }
}

enum class PremiumPlanType(
    val apiValue: String,
    val razorpayPlanId: String,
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
        razorpayPlanId = PremiumBillingConfig.MONTHLY_RAZORPAY_PLAN_ID,
        paymentLinkUrl = PremiumBillingConfig.MONTHLY_PAYMENT_LINK_URL,
        shortCode = PremiumBillingConfig.MONTHLY_SHORT_CODE,
        validityDays = PremiumBillingConfig.MONTHLY_VALIDITY_DAYS,
        validityDurationMs = PremiumBillingConfig.MONTHLY_VALIDITY_MS,
        displayTitle = "Monthly Premium",
        subscribeButtonLabel = "Subscribe Monthly",
        billingCycleSummary = "Recurring monthly billing • Cancel anytime",
        intervalSuffix = "/ month"
    ),
    YEARLY(
        apiValue = "yearly",
        razorpayPlanId = PremiumBillingConfig.YEARLY_RAZORPAY_PLAN_ID,
        paymentLinkUrl = PremiumBillingConfig.YEARLY_PAYMENT_LINK_URL,
        shortCode = PremiumBillingConfig.YEARLY_SHORT_CODE,
        validityDays = PremiumBillingConfig.YEARLY_VALIDITY_DAYS,
        validityDurationMs = PremiumBillingConfig.YEARLY_VALIDITY_MS,
        displayTitle = "Yearly Premium",
        subscribeButtonLabel = "Subscribe Yearly",
        billingCycleSummary = "Recurring yearly billing • Cancel anytime",
        intervalSuffix = "/ year"
    );

    companion object {
        fun fromRaw(raw: String?): PremiumPlanType? {
            val normalized = raw?.trim().orEmpty()
            if (normalized.isEmpty()) return null
            return entries.firstOrNull {
                it.apiValue.equals(normalized, ignoreCase = true) ||
                    it.razorpayPlanId.equals(normalized, ignoreCase = true) ||
                    it.shortCode.equals(normalized, ignoreCase = true) ||
                    it.paymentLinkUrl.equals(normalized, ignoreCase = true) ||
                    it.name.equals(normalized, ignoreCase = true)
            }
        }
    }
}

/**
 * Trusted plan pricing metadata loaded from the backend Razorpay API.
 * Prices are NEVER fabricated client-side; when unavailable from the server,
 * [formattedPrice] remains null.
 */
data class TrustedPlanPricing(
    val planType: PremiumPlanType,
    val razorpayPlanId: String = planType.razorpayPlanId,
    val paymentLinkUrl: String = planType.paymentLinkUrl,
    val paymentLinkId: String? = null,
    val validityDays: Int = planType.validityDays,
    val amountSubunits: Long? = null,
    val currency: String? = null,
    val serverFormattedPrice: String? = null,
    val isRecurring: Boolean = true,
    val isPricingLoadedFromServer: Boolean = false
) {
    val formattedPrice: String?
        get() {
            if (!serverFormattedPrice.isNullOrBlank()) return serverFormattedPrice
            val subunits = amountSubunits ?: return null
            val curr = currency?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 3 } ?: return null
            return formatCurrencyAmount(subunits, curr)
        }
}

fun formatCurrencyAmount(subunits: Long, currencyCode: String): String {
    val curr = currencyCode.trim().uppercase(Locale.US)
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

/**
 * Complete canonical subscription lifecycle states matching the Cloudflare Worker backend.
 * Includes [PENDING_VERIFICATION] for strict zero-trust compatibility when server flags
 * an unverified response.
 */
enum class SubscriptionEntitlementStatus(val label: String) {
    FREE("Free Plan"),
    PENDING("Payment Pending"),
    PENDING_VERIFICATION("Verification Pending"),
    ACTIVE("Premium Active"),
    AUTHENTICATION_REQUIRED("Authentication Required"),
    PAYMENT_FAILED("Payment Failed"),
    CANCELLED("Cancelled"),
    EXPIRED("Premium Expired"),
    HALTED("Subscription Halted"),
    PAST_DUE("Past Due");

    companion object {
        fun fromServerStatus(raw: String?): SubscriptionEntitlementStatus {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "active", "paid", "captured" -> ACTIVE
                "authenticated", "authentication_required" -> AUTHENTICATION_REQUIRED
                "created", "pending" -> PENDING
                "pending_verification" -> PENDING_VERIFICATION
                "payment_failed", "failed" -> PAYMENT_FAILED
                "expired", "completed" -> EXPIRED
                "cancelled", "canceled", "paused" -> CANCELLED
                "halted" -> HALTED
                "past_due" -> PAST_DUE
                else -> FREE
            }
        }
    }
}

data class PaymentHistoryEntry(
    val paymentId: String,
    val subscriptionId: String? = null,
    val plan: PremiumPlanType? = null,
    val amountSubunits: Long? = null,
    val currency: String? = null,
    val status: String = "unknown",
    val paidAtEpochMs: Long? = null,
    val source: String = "subscription"
) {
    val formattedAmount: String?
        get() {
            val subunits = amountSubunits ?: return null
            val curr = currency?.takeIf { it.length == 3 } ?: return null
            return formatCurrencyAmount(subunits, curr)
        }
}

/**
 * Customer-facing billing invoice summary returned by `GET /api/invoices`.
 * Original PDFs are downloaded privately via Firebase Bearer auth (never public URLs).
 */
data class InvoiceSummary(
    val invoiceId: String,
    val invoiceNumber: String,
    val orderNumber: String,
    val productName: String,
    val durationLabel: String?,
    val amountSubunits: Long,
    val finalCostSubunits: Long,
    val totalRefundSubunits: Long,
    val currency: String,
    val status: String,
    val razorpayPaymentId: String?,
    val paymentSource: String,
    val orderDateEpochMs: Long?,
    val emailDeliveryStatus: String,
    val refundCount: Int
) {
    val formattedAmount: String
        get() = formatCurrencyAmount(amountSubunits, currency)

    val formattedRefund: String
        get() = formatCurrencyAmount(totalRefundSubunits, currency)
}

data class InvoiceRefundEntry(
    val refundId: String,
    val refundNumber: String,
    val amountSubunits: Long,
    val currency: String,
    val status: String,
    val refundedTo: String?,
    val createdAtEpochMs: Long?
) {
    val formattedAmount: String
        get() = formatCurrencyAmount(amountSubunits, currency)
}

data class InvoiceDetail(
    val summary: InvoiceSummary,
    val customerName: String?,
    val customerEmail: String?,
    val billingAddress: String?,
    val razorpayOrderId: String?,
    val razorpaySubscriptionId: String?,
    val paymentLinkId: String?,
    val transactionReference: String?,
    val approvalStatus: String?,
    val taxLabel: String?,
    val taxAmountSubunits: Long,
    val refunds: List<InvoiceRefundEntry>
)

/**
 * Authoritative entitlement snapshot derived exclusively from server-verified responses.
 */
data class PremiumEntitlementSnapshot(
    val firebaseUid: String? = null,
    val status: SubscriptionEntitlementStatus = SubscriptionEntitlementStatus.FREE,
    val activePlan: PremiumPlanType? = null,
    val razorpaySubscriptionId: String? = null,
    val shortUrl: String? = null,
    val lastPaymentId: String? = null,
    val lastPaymentStatus: String? = null,
    val razorpayStatusRaw: String? = null,
    val activatedAtEpochMs: Long? = null,
    val nextBillingAtEpochMs: Long? = null,
    val currentPeriodEndEpochMs: Long? = null,
    val autoRenewEnabled: Boolean = false,
    val cancelAtCycleEnd: Boolean = false,
    val cancellationStatus: String = "none",
    val cancelledAtEpochMs: Long? = null,
    val paymentHistory: List<PaymentHistoryEntry> = emptyList(),
    val verifiedByServer: Boolean = false,
    val lastSyncedAtEpochMs: Long? = null
) {
    val isRecurringSubscription: Boolean
        get() = !razorpaySubscriptionId.isNullOrBlank() &&
            PremiumBillingConfig.isValidRazorpaySubscriptionId(razorpaySubscriptionId)

    fun isPremiumUnlocked(nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        if (!verifiedByServer) return false
        val withinGraceAfterCancel =
            status == SubscriptionEntitlementStatus.CANCELLED && cancelAtCycleEnd
        if (status != SubscriptionEntitlementStatus.ACTIVE && !withinGraceAfterCancel) return false
        val expiry = currentPeriodEndEpochMs ?: return false
        return expiry > nowEpochMs
    }

    fun normalizedForCurrentTime(nowEpochMs: Long = System.currentTimeMillis()): PremiumEntitlementSnapshot {
        val expiry = currentPeriodEndEpochMs
        val isActiveLike = status == SubscriptionEntitlementStatus.ACTIVE ||
            (status == SubscriptionEntitlementStatus.CANCELLED && cancelAtCycleEnd)
        if (isActiveLike && expiry != null && expiry <= nowEpochMs) {
            return copy(
                status = SubscriptionEntitlementStatus.EXPIRED,
                verifiedByServer = false,
                autoRenewEnabled = false
            )
        }
        return this
    }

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
    val subscriptionId: String? = null,
    val isRecurringSubscriptionCheckout: Boolean = false,
    val userEmail: String? = null
)

data class BackendReadinessInfo(
    val healthReachable: Boolean? = null,
    val authVerified: Boolean? = null,
    val plansEndpointAvailable: Boolean = true,
    val createSubscriptionEndpointAvailable: Boolean = true,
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
    val isCancellingSubscription: Boolean = false,
    val awaitingReturnVerificationPlan: PremiumPlanType? = null,
    val awaitingReturnSubscriptionId: String? = null,
    val isVerifyingPayment: Boolean = false,
    val pendingConfirmationPlan: PremiumPlanType? = null,
    val pendingUpgradeConfirmation: Boolean = false,
    val showCancelConfirmationDialog: Boolean = false,
    val pendingPaymentLinkLaunch: PaymentLinkLaunchRequest? = null,
    val showVerifyPaymentIdDialog: Boolean = false,
    val highlightedFeature: PremiumFeature? = null,
    val statusNotice: PremiumStatusNotice? = null,
    val backendReadiness: BackendReadinessInfo = BackendReadinessInfo(),
    val invoices: List<InvoiceSummary> = emptyList(),
    val isLoadingInvoices: Boolean = false,
    val downloadingInvoiceId: String? = null,
    val invoiceErrorMessage: String? = null
) {
    val isBusy: Boolean
        get() = isRefreshingStatus || isInitiatingPaymentLink || isVerifyingPayment || isCancellingSubscription

    val isPremiumActive: Boolean
        get() = entitlement.isPremiumUnlocked()
}
