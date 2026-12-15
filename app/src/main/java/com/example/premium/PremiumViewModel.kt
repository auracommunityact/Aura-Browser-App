package com.example.premium

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.AuthUserProfile
import com.example.search.SearchManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Isolated ViewModel managing VEYRA Premium manual-renewal Razorpay Payment Links
 * and zero-trust server-verified entitlements.
 *
 * Security & correctness invariants:
 * - Supports Monthly (30 days, https://rzp.io/rzp/r4S9hTKY) and Yearly (365 days, https://rzp.io/rzp/dQdoEXA).
 * - Manual renewal only — NO automatic recurring billing.
 * - Allows early manual renewals so active users can extend their existing expiry date.
 * - NEVER activates Premium merely because the user returns from a Razorpay payment link.
 * - Only unlocks Premium from server-verified responses (`verified == true`, `status == ACTIVE`,
 *   and `currentPeriodEndEpochMs > now`).
 * - Automatically expires Premium locally and on server sync once the expiry timestamp is reached.
 * - Clears cached entitlements immediately when the signed-in Firebase user signs out or switches.
 */
class PremiumViewModel(
    private val appContext: Context,
    private val apiClient: VeyraPaymentsApiClient = VeyraPaymentsApiClient(),
    private val entitlementStore: PremiumEntitlementStore = PremiumEntitlementStore(appContext),
    private val tokenProvider: FirebaseIdTokenProvider = DefaultFirebaseIdTokenProvider(),
    private val networkCheck: () -> Boolean = { SearchManager.isNetworkAvailable(appContext) },
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val _uiState = MutableStateFlow(PremiumUiState())
    val uiState: StateFlow<PremiumUiState> = _uiState.asStateFlow()

    private val initiateRequestLock = AtomicBoolean(false)
    private val verifyRequestLock = AtomicBoolean(false)
    private val refreshRequestLock = AtomicBoolean(false)

    @Volatile
    private var activeSignedInUid: String? = null

    fun selectPlan(plan: PremiumPlanType) {
        _uiState.update { it.copy(selectedPlan = plan) }
    }

    fun setHighlightedFeature(feature: PremiumFeature?) {
        _uiState.update { it.copy(highlightedFeature = feature) }
    }

    fun clearStatusNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    fun dismissPaymentConfirmation() {
        _uiState.update { it.copy(pendingConfirmationPlan = null) }
    }

    fun consumePendingPaymentLinkLaunch() {
        _uiState.update { it.copy(pendingPaymentLinkLaunch = null) }
    }

    fun openVerifyPaymentIdDialog() {
        _uiState.update { it.copy(showVerifyPaymentIdDialog = true) }
    }

    fun dismissVerifyPaymentIdDialog() {
        _uiState.update { it.copy(showVerifyPaymentIdDialog = false) }
    }

    /**
     * Re-evaluates cached expiry against current clock so expired Premium locks automatically
     * even before the next network sync.
     */
    fun checkAutomaticExpiry() {
        val now = clockMs()
        val current = _uiState.value.entitlement
        val normalized = current.normalizedForCurrentTime(now)
        if (normalized != current) {
            entitlementStore.saveVerifiedSnapshot(normalized)
            _uiState.update { it.copy(entitlement = normalized) }
        }
    }

    /**
     * Synchronizes entitlement state whenever Firebase Authentication changes.
     * Signing out immediately reverts Premium features to locked Free state.
     */
    fun syncForUser(user: AuthUserProfile?) {
        val nextUid = user?.uid?.trim()?.takeIf { it.isNotEmpty() }
        val uidChanged = nextUid != activeSignedInUid
        activeSignedInUid = nextUid

        if (nextUid == null) {
            entitlementStore.clear()
            _uiState.update {
                it.copy(
                    entitlement = PremiumEntitlementSnapshot(),
                    pendingConfirmationPlan = null,
                    pendingPaymentLinkLaunch = null,
                    awaitingReturnVerificationPlan = null,
                    showVerifyPaymentIdDialog = false,
                    isInitiatingPaymentLink = false,
                    isVerifyingPayment = false
                )
            }
            return
        }

        if (uidChanged) {
            val cached = entitlementStore.loadForUid(nextUid, clockMs())
            _uiState.update { it.copy(entitlement = cached) }
        }
        refreshPremiumStatusAndPlans(user = user, userInitiated = false)
    }

    /**
     * Opens the explicit LIVE Payment confirmation dialog for the selected plan
     * (Monthly = 30 days, Yearly = 365 days; manual renewal only).
     * Active Premium users are permitted to renew early to extend their existing expiry date.
     */
    fun requestSubscribeConfirmation(
        plan: PremiumPlanType,
        signedInUser: AuthUserProfile?
    ) {
        if (signedInUser == null) {
            _uiState.update {
                it.copy(
                    selectedPlan = plan,
                    statusNotice = PremiumStatusNotice(
                        title = "Sign In Required",
                        message = "Please sign in with Google first so your verified VEYRA Premium purchase is securely linked to your account.",
                        severity = PremiumNoticeSeverity.WARNING
                    )
                )
            }
            return
        }
        if (_uiState.value.isBusy) return
        _uiState.update {
            it.copy(
                selectedPlan = plan,
                pendingConfirmationPlan = plan,
                statusNotice = null
            )
        }
    }

    /**
     * Executes only AFTER explicit user confirmation:
     * 1. Acquires duplicate-request lock.
     * 2. Fetches a fresh Firebase ID token.
     * 3. Registers an authenticated checkout intent on the Cloudflare Worker
     *    (`POST /api/payment-links/initiate`) so verified webhooks associate cleanly with this user.
     * 4. Emits one-shot [PaymentLinkLaunchRequest] with the strict allowlisted Razorpay Payment Link URL.
     */
    fun confirmAndOpenPaymentLink(signedInUser: AuthUserProfile?) {
        val plan = _uiState.value.pendingConfirmationPlan ?: _uiState.value.selectedPlan
        _uiState.update { it.copy(pendingConfirmationPlan = null) }

        if (signedInUser == null) {
            _uiState.update {
                it.copy(
                    statusNotice = PremiumStatusNotice(
                        title = "Sign In Required",
                        message = "Sign in with Google before opening a Razorpay Payment Link.",
                        severity = PremiumNoticeSeverity.ERROR
                    )
                )
            }
            return
        }
        if (!networkCheck()) {
            _uiState.update {
                it.copy(
                    statusNotice = PremiumStatusNotice(
                        title = "You Are Offline",
                        message = "Connect to the internet to open Razorpay Checkout for VEYRA Premium.",
                        severity = PremiumNoticeSeverity.ERROR
                    )
                )
            }
            return
        }
        if (!initiateRequestLock.compareAndSet(false, true)) return

        _uiState.update {
            it.copy(
                isInitiatingPaymentLink = true,
                statusNotice = PremiumStatusNotice(
                    title = "Preparing Secure Payment Link",
                    message = "Linking your Google account (${signedInUser.email}) before opening Razorpay ${plan.displayTitle}...",
                    severity = PremiumNoticeSeverity.INFO
                )
            )
        }

        viewModelScope.launch {
            try {
                val idToken = tokenProvider.getIdToken(forceRefresh = true).getOrElse { err ->
                    _uiState.update {
                        it.copy(
                            isInitiatingPaymentLink = false,
                            statusNotice = PremiumStatusNotice(
                                title = "Authentication Required",
                                message = err.message ?: "Unable to verify your Google sign-in session. Please sign in again.",
                                severity = PremiumNoticeSeverity.ERROR
                            )
                        )
                    }
                    return@launch
                }

                when (val initResult = apiClient.initiatePaymentLink(idToken, plan)) {
                    is PaymentsApiResult.Success -> {
                        val data = initResult.data
                        val safeUrl = if (
                            data.paymentLinkUrl.trim() == plan.paymentLinkUrl &&
                            PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl(data.paymentLinkUrl)
                        ) {
                            data.paymentLinkUrl.trim()
                        } else {
                            plan.paymentLinkUrl
                        }
                        _uiState.update {
                            it.copy(
                                isInitiatingPaymentLink = false,
                                awaitingReturnVerificationPlan = plan,
                                backendReadiness = it.backendReadiness.copy(initiateEndpointAvailable = true),
                                pendingPaymentLinkLaunch = PaymentLinkLaunchRequest(
                                    plan = plan,
                                    paymentLinkUrl = safeUrl,
                                    intentId = data.intentId,
                                    userEmail = signedInUser.email.takeIf { e -> e.isNotBlank() }
                                ),
                                statusNotice = null
                            )
                        }
                    }

                    is PaymentsApiResult.EndpointNotImplemented -> {
                        // Still sync verified auth session if available, then open the canonical official Razorpay Payment Link.
                        // Premium remains STRICTLY LOCKED until backend verification succeeds.
                        apiClient.verifyAuth(idToken)
                        _uiState.update {
                            it.copy(
                                isInitiatingPaymentLink = false,
                                awaitingReturnVerificationPlan = plan,
                                backendReadiness = it.backendReadiness.copy(initiateEndpointAvailable = false),
                                pendingPaymentLinkLaunch = PaymentLinkLaunchRequest(
                                    plan = plan,
                                    paymentLinkUrl = plan.paymentLinkUrl,
                                    intentId = null,
                                    userEmail = signedInUser.email.takeIf { e -> e.isNotBlank() }
                                ),
                                statusNotice = PremiumStatusNotice(
                                    title = "Opening Official Razorpay Link",
                                    message = "Use your signed-in email (${signedInUser.email}) on Razorpay so backend verification matches your account.",
                                    severity = PremiumNoticeSeverity.INFO
                                )
                            )
                        }
                    }

                    is PaymentsApiResult.Unauthorized -> {
                        _uiState.update {
                            it.copy(
                                isInitiatingPaymentLink = false,
                                statusNotice = PremiumStatusNotice(
                                    title = "Session Expired",
                                    message = initResult.message,
                                    severity = PremiumNoticeSeverity.ERROR
                                )
                            )
                        }
                    }

                    is PaymentsApiResult.NetworkError -> {
                        _uiState.update {
                            it.copy(
                                isInitiatingPaymentLink = false,
                                statusNotice = PremiumStatusNotice(
                                    title = "Network Error",
                                    message = initResult.message,
                                    severity = PremiumNoticeSeverity.ERROR
                                )
                            )
                        }
                    }

                    is PaymentsApiResult.ServerError -> {
                        _uiState.update {
                            it.copy(
                                isInitiatingPaymentLink = false,
                                statusNotice = PremiumStatusNotice(
                                    title = "Unable to Prepare Checkout",
                                    message = initResult.message,
                                    severity = PremiumNoticeSeverity.ERROR
                                )
                            )
                        }
                    }
                }
            } finally {
                initiateRequestLock.set(false)
            }
        }
    }

    fun onPaymentLinkLaunchFailed(message: String) {
        _uiState.update {
            it.copy(
                awaitingReturnVerificationPlan = null,
                pendingPaymentLinkLaunch = null,
                statusNotice = PremiumStatusNotice(
                    title = "Unable to Open Payment Link",
                    message = message,
                    severity = PremiumNoticeSeverity.ERROR
                )
            )
        }
    }

    /**
     * Called when the user returns to VEYRA after opening a Razorpay Payment Link.
     *
     * CRITICAL SECURITY RULE:
     * NEVER activates Premium simply because the user returned from the payment page!
     * Instead, it preserves locked/existing entitlement state and queries the backend for
     * authoritative Razorpay webhook/API verification.
     */
    fun onReturnedFromPaymentLink(signedInUser: AuthUserProfile?) {
        val pendingPlan = _uiState.value.awaitingReturnVerificationPlan ?: return
        _uiState.update {
            it.copy(
                awaitingReturnVerificationPlan = null,
                statusNotice = PremiumStatusNotice(
                    title = "Checking Verified Payment Status",
                    message = "Returned from Razorpay (${pendingPlan.displayTitle}). Checking VEYRA servers for verified payment confirmation — Premium activates only after backend verification.",
                    severity = PremiumNoticeSeverity.INFO
                )
            )
        }
        refreshPremiumStatusAndPlans(
            user = signedInUser,
            userInitiated = false,
            triggeredByPaymentReturn = true
        )
    }

    /**
     * Submits a Razorpay Payment ID (`pay_...`) to `POST /api/payment-links/verify` so the
     * Cloudflare Worker can independently fetch and verify the captured payment against Razorpay
     * REST APIs (validating status, amount, currency, payment-link identity, and account email).
     */
    fun verifyPaymentIdOnServer(
        rawPaymentId: String,
        signedInUser: AuthUserProfile?
    ) {
        val paymentId = rawPaymentId.trim()
        if (signedInUser == null) {
            _uiState.update {
                it.copy(
                    showVerifyPaymentIdDialog = false,
                    statusNotice = PremiumStatusNotice(
                        title = "Sign In Required",
                        message = "Sign in with Google before verifying a Razorpay Payment ID.",
                        severity = PremiumNoticeSeverity.WARNING
                    )
                )
            }
            return
        }
        if (!PremiumBillingConfig.isValidRazorpayPaymentId(paymentId)) {
            _uiState.update {
                it.copy(
                    statusNotice = PremiumStatusNotice(
                        title = "Invalid Payment ID",
                        message = "Enter the Razorpay Payment ID from your receipt (for example: pay_Qx1234567890ab).",
                        severity = PremiumNoticeSeverity.ERROR
                    )
                )
            }
            return
        }
        if (!networkCheck()) {
            _uiState.update {
                it.copy(
                    statusNotice = PremiumStatusNotice(
                        title = "You Are Offline",
                        message = "Connect to the internet to verify your Razorpay payment on VEYRA servers.",
                        severity = PremiumNoticeSeverity.ERROR
                    )
                )
            }
            return
        }
        if (!verifyRequestLock.compareAndSet(false, true)) return

        _uiState.update {
            it.copy(
                showVerifyPaymentIdDialog = false,
                isVerifyingPayment = true,
                statusNotice = PremiumStatusNotice(
                    title = "Verifying Payment on Server",
                    message = "Confirming $paymentId directly with Razorpay APIs on VEYRA servers...",
                    severity = PremiumNoticeSeverity.INFO
                )
            )
        }

        viewModelScope.launch {
            try {
                val idToken = tokenProvider.getIdToken(forceRefresh = true).getOrElse { err ->
                    _uiState.update {
                        it.copy(
                            isVerifyingPayment = false,
                            statusNotice = PremiumStatusNotice(
                                title = "Authentication Required",
                                message = err.message ?: "Unable to verify your Google session. Please sign in again.",
                                severity = PremiumNoticeSeverity.ERROR
                            )
                        )
                    }
                    return@launch
                }

                when (val verifyResult = apiClient.verifyPaymentLinkPayment(idToken, paymentId)) {
                    is PaymentsApiResult.Success -> {
                        val data = verifyResult.data
                        val notice = when {
                            data.verified && data.status == SubscriptionEntitlementStatus.ACTIVE && data.duplicateIgnored ->
                                PremiumStatusNotice(
                                    title = "Payment Already Applied",
                                    message = "Payment $paymentId was already verified and applied to your account. Duplicate processing is prevented.",
                                    severity = PremiumNoticeSeverity.INFO
                                )
                            data.verified && data.status == SubscriptionEntitlementStatus.ACTIVE && data.extendedFromExistingExpiry ->
                                PremiumStatusNotice(
                                    title = "VEYRA Premium Extended",
                                    message = "Your ${data.plan?.displayTitle ?: "Premium"} renewal was verified on VEYRA servers and added to your existing expiry date.",
                                    severity = PremiumNoticeSeverity.SUCCESS
                                )
                            data.verified && data.status == SubscriptionEntitlementStatus.ACTIVE ->
                                PremiumStatusNotice(
                                    title = "VEYRA Premium Activated",
                                    message = "Payment $paymentId has been verified via Razorpay APIs. Your ${data.plan?.displayTitle ?: "Premium"} access is now active.",
                                    severity = PremiumNoticeSeverity.SUCCESS
                                )
                            else ->
                                PremiumStatusNotice(
                                    title = "Verification Pending",
                                    message = data.message
                                        ?: "Payment $paymentId has not yet settled as captured. Please check again shortly.",
                                    severity = PremiumNoticeSeverity.WARNING
                                )
                        }
                        applyServerEntitlement(
                            response = data,
                            fallbackUid = signedInUser.uid,
                            successNotice = notice
                        )
                        _uiState.update {
                            it.copy(
                                isVerifyingPayment = false,
                                backendReadiness = it.backendReadiness.copy(verificationEndpointAvailable = true)
                            )
                        }
                    }

                    is PaymentsApiResult.EndpointNotImplemented -> {
                        _uiState.update {
                            it.copy(
                                isVerifyingPayment = false,
                                backendReadiness = it.backendReadiness.copy(verificationEndpointAvailable = false),
                                statusNotice = PremiumStatusNotice(
                                    title = "Backend Verification Endpoint Pending",
                                    message = "POST /api/payment-links/verify is not yet deployed on the Cloudflare Worker. Deploy the updated Worker to enable instant Payment ID verification.",
                                    severity = PremiumNoticeSeverity.WARNING
                                )
                            )
                        }
                    }

                    is PaymentsApiResult.Unauthorized -> {
                        _uiState.update {
                            it.copy(
                                isVerifyingPayment = false,
                                statusNotice = PremiumStatusNotice(
                                    title = "Session Expired",
                                    message = verifyResult.message,
                                    severity = PremiumNoticeSeverity.ERROR
                                )
                            )
                        }
                    }

                    is PaymentsApiResult.NetworkError -> {
                        _uiState.update {
                            it.copy(
                                isVerifyingPayment = false,
                                statusNotice = PremiumStatusNotice(
                                    title = "Verification Interrupted",
                                    message = verifyResult.message,
                                    severity = PremiumNoticeSeverity.WARNING
                                )
                            )
                        }
                    }

                    is PaymentsApiResult.ServerError -> {
                        _uiState.update {
                            it.copy(
                                isVerifyingPayment = false,
                                statusNotice = PremiumStatusNotice(
                                    title = "Verification Rejected",
                                    message = verifyResult.message,
                                    severity = PremiumNoticeSeverity.ERROR
                                )
                            )
                        }
                    }
                }
            } finally {
                verifyRequestLock.set(false)
            }
        }
    }

    /**
     * Checks Cloudflare `/health`, loads live Payment Link pricing (`/api/subscriptions/plans`),
     * verifies Firebase auth (`/api/auth/verify`), and syncs authoritative entitlement status
     * (`/api/subscriptions/status`).
     */
    fun refreshPremiumStatusAndPlans(
        user: AuthUserProfile?,
        userInitiated: Boolean,
        triggeredByPaymentReturn: Boolean = false
    ) {
        checkAutomaticExpiry()
        if (!networkCheck()) {
            if (userInitiated || triggeredByPaymentReturn) {
                _uiState.update {
                    it.copy(
                        statusNotice = PremiumStatusNotice(
                            title = "Offline",
                            message = "Connect to the internet to check your verified VEYRA Premium status.",
                            severity = PremiumNoticeSeverity.WARNING
                        )
                    )
                }
            }
            return
        }
        if (!refreshRequestLock.compareAndSet(false, true)) return

        _uiState.update { it.copy(isRefreshingStatus = true) }

        viewModelScope.launch {
            try {
                val healthOk = apiClient.checkHealth() is PaymentsApiResult.Success
                _uiState.update {
                    it.copy(backendReadiness = it.backendReadiness.copy(healthReachable = healthOk))
                }

                val idToken = if (user != null) {
                    tokenProvider.getIdToken(forceRefresh = userInitiated || triggeredByPaymentReturn).getOrNull()
                } else {
                    null
                }

                when (val plansRes = apiClient.fetchTrustedPlans(idToken)) {
                    is PaymentsApiResult.Success -> {
                        _uiState.update {
                            it.copy(
                                plans = plansRes.data,
                                backendReadiness = it.backendReadiness.copy(plansEndpointAvailable = true)
                            )
                        }
                    }
                    is PaymentsApiResult.EndpointNotImplemented -> {
                        _uiState.update {
                            it.copy(backendReadiness = it.backendReadiness.copy(plansEndpointAvailable = false))
                        }
                    }
                    else -> Unit
                }

                if (user == null || idToken == null) {
                    if (userInitiated && user == null) {
                        _uiState.update {
                            it.copy(
                                statusNotice = PremiumStatusNotice(
                                    title = "Sign In to Check Premium Status",
                                    message = "Sign in with Google to check or restore your VEYRA Premium entitlement.",
                                    severity = PremiumNoticeSeverity.INFO
                                )
                            )
                        }
                    }
                    return@launch
                }

                val authVerifyRes = apiClient.verifyAuth(idToken)
                val authVerified = authVerifyRes is PaymentsApiResult.Success
                _uiState.update {
                    it.copy(backendReadiness = it.backendReadiness.copy(authVerified = authVerified))
                }
                if (authVerifyRes is PaymentsApiResult.Unauthorized) {
                    if (userInitiated || triggeredByPaymentReturn) {
                        _uiState.update {
                            it.copy(
                                statusNotice = PremiumStatusNotice(
                                    title = "Sign-In Verification Failed",
                                    message = authVerifyRes.message,
                                    severity = PremiumNoticeSeverity.ERROR
                                )
                            )
                        }
                    }
                    return@launch
                }

                val previousExpiry = _uiState.value.entitlement.currentPeriodEndEpochMs
                when (val statusRes = apiClient.fetchPremiumStatus(idToken)) {
                    is PaymentsApiResult.Success -> {
                        val data = statusRes.data
                        val expiryAdvanced = data.currentPeriodEndEpochMs != null &&
                            (previousExpiry == null || data.currentPeriodEndEpochMs > previousExpiry)
                        val shouldShowNotice = userInitiated || triggeredByPaymentReturn
                        val notice = if (shouldShowNotice) {
                            when {
                                data.verified && data.status == SubscriptionEntitlementStatus.ACTIVE -> {
                                    if (triggeredByPaymentReturn && previousExpiry != null && expiryAdvanced) {
                                        PremiumStatusNotice(
                                            title = "VEYRA Premium Renewed",
                                            message = "Your ${data.plan?.displayTitle ?: "Premium"} payment was verified and your expiry date has been extended.",
                                            severity = PremiumNoticeSeverity.SUCCESS
                                        )
                                    } else {
                                        PremiumStatusNotice(
                                            title = "VEYRA Premium Verified",
                                            message = "Your ${data.plan?.displayTitle ?: "Premium"} access is active and server-verified.",
                                            severity = PremiumNoticeSeverity.SUCCESS
                                        )
                                    }
                                }
                                data.status == SubscriptionEntitlementStatus.EXPIRED ->
                                    PremiumStatusNotice(
                                        title = "Premium Expired",
                                        message = "Your previous Premium validity period has ended. Purchase Monthly (30 days) or Yearly (365 days) manually to renew.",
                                        severity = PremiumNoticeSeverity.WARNING
                                    )
                                triggeredByPaymentReturn ->
                                    PremiumStatusNotice(
                                        title = "Awaiting Backend Payment Confirmation",
                                        message = "No newly verified payment has arrived from Razorpay yet. Wait a few seconds and tap Check Premium Status, or tap Verify with Payment ID.",
                                        severity = PremiumNoticeSeverity.INFO
                                    )
                                else ->
                                    PremiumStatusNotice(
                                        title = "No Active Premium Plan",
                                        message = "No active VEYRA Premium entitlement is linked to ${user.email.ifBlank { "this account" }}.",
                                        severity = PremiumNoticeSeverity.INFO
                                    )
                            }
                        } else {
                            null
                        }
                        applyServerEntitlement(
                            response = data,
                            fallbackUid = user.uid,
                            successNotice = notice
                        )
                        _uiState.update {
                            it.copy(backendReadiness = it.backendReadiness.copy(statusEndpointAvailable = true))
                        }
                    }

                    is PaymentsApiResult.EndpointNotImplemented -> {
                        _uiState.update {
                            it.copy(
                                backendReadiness = it.backendReadiness.copy(statusEndpointAvailable = false),
                                statusNotice = if (userInitiated || triggeredByPaymentReturn) {
                                    PremiumStatusNotice(
                                        title = "Entitlement Sync Endpoint Pending",
                                        message = "Cloudflare Worker auth is healthy, but GET /api/subscriptions/status is not deployed yet. Premium stays locked until backend verification is live.",
                                        severity = PremiumNoticeSeverity.WARNING
                                    )
                                } else {
                                    it.statusNotice
                                }
                            )
                        }
                    }

                    is PaymentsApiResult.Unauthorized -> {
                        if (userInitiated || triggeredByPaymentReturn) {
                            _uiState.update {
                                it.copy(
                                    statusNotice = PremiumStatusNotice(
                                        title = "Session Expired",
                                        message = statusRes.message,
                                        severity = PremiumNoticeSeverity.ERROR
                                    )
                                )
                            }
                        }
                    }

                    is PaymentsApiResult.NetworkError -> {
                        if (userInitiated || triggeredByPaymentReturn) {
                            _uiState.update {
                                it.copy(
                                    statusNotice = PremiumStatusNotice(
                                        title = "Network Error",
                                        message = statusRes.message,
                                        severity = PremiumNoticeSeverity.ERROR
                                    )
                                )
                            }
                        }
                    }

                    is PaymentsApiResult.ServerError -> {
                        if (userInitiated || triggeredByPaymentReturn) {
                            _uiState.update {
                                it.copy(
                                    statusNotice = PremiumStatusNotice(
                                        title = "Could Not Check Status",
                                        message = statusRes.message,
                                        severity = PremiumNoticeSeverity.ERROR
                                    )
                                )
                            }
                        }
                    }
                }
            } finally {
                refreshRequestLock.set(false)
                _uiState.update { it.copy(isRefreshingStatus = false) }
            }
        }
    }

    private fun applyServerEntitlement(
        response: ServerEntitlementResponse,
        fallbackUid: String?,
        successNotice: PremiumStatusNotice?
    ) {
        val resolvedUid = response.uid?.takeIf { it.isNotBlank() } ?: fallbackUid
        val now = clockMs()
        val snapshot = PremiumEntitlementSnapshot(
            firebaseUid = resolvedUid,
            status = response.status,
            activePlan = response.plan,
            lastPaymentId = response.lastPaymentId,
            razorpayStatusRaw = response.razorpayStatusRaw,
            activatedAtEpochMs = response.activatedAtEpochMs,
            currentPeriodEndEpochMs = response.currentPeriodEndEpochMs,
            autoRenewEnabled = false,
            verifiedByServer = response.verified,
            lastSyncedAtEpochMs = now
        ).normalizedForCurrentTime(now)

        entitlementStore.saveVerifiedSnapshot(snapshot)
        _uiState.update {
            it.copy(
                entitlement = snapshot,
                statusNotice = successNotice ?: it.statusNotice
            )
        }
    }
}
