package com.example.premium

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.auth.AuthUserProfile
import com.example.search.SearchManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Isolated ViewModel managing VEYRA Premium subscriptions, Razorpay LIVE Checkout orchestration,
 * and zero-trust server-verified entitlements.
 *
 * Security & correctness invariants:
 * - Never initiates a live payment automatically; requires explicit user confirmation.
 * - Prevents duplicate concurrent subscription creations via [createRequestLock].
 * - Never unlocks Premium from an Android Checkout callback alone; always calls server-side
 *   signature + Razorpay subscription verification (`POST /api/subscriptions/verify`) and
 *   entitlement sync (`GET /api/subscriptions/status`).
 * - Immediately clears cached entitlements when the signed-in Firebase user signs out or changes.
 */
class PremiumViewModel(
    private val appContext: Context,
    private val apiClient: VeyraPaymentsApiClient = VeyraPaymentsApiClient(),
    private val entitlementStore: PremiumEntitlementStore = PremiumEntitlementStore(appContext),
    private val tokenProvider: FirebaseIdTokenProvider = DefaultFirebaseIdTokenProvider(),
    private val configuredPublicKeyIdProvider: () -> String = { BuildConfig.RAZORPAY_KEY_ID },
    private val networkCheck: () -> Boolean = { SearchManager.isNetworkAvailable(appContext) }
) : ViewModel() {

    private val _uiState = MutableStateFlow(PremiumUiState())
    val uiState: StateFlow<PremiumUiState> = _uiState.asStateFlow()

    private val createRequestLock = AtomicBoolean(false)
    private val refreshRequestLock = AtomicBoolean(false)

    @Volatile
    private var activeCheckoutSubscriptionId: String? = null

    @Volatile
    private var activeCheckoutPlan: PremiumPlanType? = null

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

    fun dismissCheckoutConfirmation() {
        _uiState.update { it.copy(pendingConfirmationPlan = null) }
    }

    fun consumePendingCheckoutLaunch() {
        _uiState.update { it.copy(pendingCheckoutLaunch = null) }
    }

    fun currentExpectedCheckoutSubscriptionId(): String? = activeCheckoutSubscriptionId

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
            activeCheckoutSubscriptionId = null
            activeCheckoutPlan = null
            _uiState.update {
                it.copy(
                    entitlement = PremiumEntitlementSnapshot(),
                    pendingConfirmationPlan = null,
                    pendingCheckoutLaunch = null,
                    isCheckoutActive = false,
                    isVerifyingPayment = false
                )
            }
            return
        }

        if (uidChanged) {
            val cached = entitlementStore.loadForUid(nextUid)
            _uiState.update { it.copy(entitlement = cached) }
        }
        refreshSubscriptionAndPlans(user = user, userInitiated = false)
    }

    /**
     * Opens the explicit Live Payment confirmation modal before any network call or Checkout SDK launch.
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
                        message = "Please sign in with Google first so your VEYRA Premium subscription is securely tied to your account.",
                        severity = PremiumNoticeSeverity.WARNING
                    )
                )
            }
            return
        }
        if (_uiState.value.isBusy) return
        if (_uiState.value.isPremiumActive && _uiState.value.entitlement.activePlan == plan) {
            _uiState.update {
                it.copy(
                    statusNotice = PremiumStatusNotice(
                        title = "Already Subscribed",
                        message = "Your ${plan.displayTitle} VEYRA Premium subscription is already active.",
                        severity = PremiumNoticeSeverity.INFO
                    )
                )
            }
            return
        }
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
     * 2. Fetches fresh Firebase ID token.
     * 3. Calls Cloudflare Worker `POST /api/subscriptions/create`.
     * 4. Validates LIVE Razorpay public Key ID (`rzp_live_...`).
     * 5. Emits one-shot [CheckoutLaunchRequest] for MainActivity to open Razorpay Checkout.
     */
    fun confirmAndCreateLiveSubscription(signedInUser: AuthUserProfile?) {
        val plan = _uiState.value.pendingConfirmationPlan ?: _uiState.value.selectedPlan
        _uiState.update { it.copy(pendingConfirmationPlan = null) }

        if (signedInUser == null) {
            _uiState.update {
                it.copy(
                    statusNotice = PremiumStatusNotice(
                        title = "Sign In Required",
                        message = "Sign in with Google before starting a LIVE subscription.",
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
                        message = "Connect to the internet to create your VEYRA Premium subscription.",
                        severity = PremiumNoticeSeverity.ERROR
                    )
                )
            }
            return
        }
        if (!createRequestLock.compareAndSet(false, true)) {
            return
        }

        _uiState.update {
            it.copy(
                isCreatingSubscription = true,
                statusNotice = PremiumStatusNotice(
                    title = "Preparing LIVE Checkout",
                    message = "Creating your ${plan.displayTitle} subscription securely with VEYRA Payments...",
                    severity = PremiumNoticeSeverity.INFO
                )
            )
        }

        viewModelScope.launch {
            try {
                val idToken = tokenProvider.getIdToken(forceRefresh = true).getOrElse { err ->
                    _uiState.update {
                        it.copy(
                            isCreatingSubscription = false,
                            statusNotice = PremiumStatusNotice(
                                title = "Authentication Required",
                                message = err.message ?: "Unable to verify your Google sign-in session. Please sign in again.",
                                severity = PremiumNoticeSeverity.ERROR
                            )
                        )
                    }
                    return@launch
                }

                when (val createResult = apiClient.createSubscription(idToken, plan)) {
                    is PaymentsApiResult.Success -> {
                        val data = createResult.data
                        val resolvedKeyId = PremiumBillingConfig.resolveLivePublicKeyId(
                            configuredKeyId = configuredPublicKeyIdProvider(),
                            backendKeyId = data.razorpayKeyId
                        )
                        if (resolvedKeyId == null) {
                            _uiState.update {
                                it.copy(
                                    isCreatingSubscription = false,
                                    statusNotice = PremiumStatusNotice(
                                        title = "Razorpay LIVE Key ID Missing",
                                        message = "Subscription (${data.subscriptionId}) was created on the backend, but RAZORPAY_KEY_ID (rzp_live_...) is not configured in Secrets yet.",
                                        severity = PremiumNoticeSeverity.WARNING
                                    )
                                )
                            }
                            return@launch
                        }

                        activeCheckoutSubscriptionId = data.subscriptionId
                        activeCheckoutPlan = plan
                        _uiState.update {
                            it.copy(
                                isCreatingSubscription = false,
                                isCheckoutActive = true,
                                pendingCheckoutLaunch = CheckoutLaunchRequest(
                                    subscriptionId = data.subscriptionId,
                                    razorpayKeyId = resolvedKeyId,
                                    plan = plan,
                                    userEmail = signedInUser.email.takeIf { e -> e.isNotBlank() },
                                    userName = signedInUser.displayName.takeIf { n -> n.isNotBlank() }
                                ),
                                statusNotice = null
                            )
                        }
                    }

                    is PaymentsApiResult.Unauthorized -> {
                        _uiState.update {
                            it.copy(
                                isCreatingSubscription = false,
                                statusNotice = PremiumStatusNotice(
                                    title = "Session Expired",
                                    message = createResult.message,
                                    severity = PremiumNoticeSeverity.ERROR
                                )
                            )
                        }
                    }

                    is PaymentsApiResult.NetworkError -> {
                        _uiState.update {
                            it.copy(
                                isCreatingSubscription = false,
                                statusNotice = PremiumStatusNotice(
                                    title = "Network Error",
                                    message = createResult.message,
                                    severity = PremiumNoticeSeverity.ERROR
                                )
                            )
                        }
                    }

                    is PaymentsApiResult.EndpointNotImplemented -> {
                        _uiState.update {
                            it.copy(
                                isCreatingSubscription = false,
                                statusNotice = PremiumStatusNotice(
                                    title = "Service Unavailable",
                                    message = "Endpoint ${createResult.endpoint} returned HTTP ${createResult.httpCode}.",
                                    severity = PremiumNoticeSeverity.ERROR
                                )
                            )
                        }
                    }

                    is PaymentsApiResult.ServerError -> {
                        _uiState.update {
                            it.copy(
                                isCreatingSubscription = false,
                                statusNotice = PremiumStatusNotice(
                                    title = "Subscription Creation Failed",
                                    message = createResult.message,
                                    severity = PremiumNoticeSeverity.ERROR
                                )
                            )
                        }
                    }
                }
            } finally {
                createRequestLock.set(false)
            }
        }
    }

    fun onCheckoutLaunchFailed(message: String) {
        activeCheckoutSubscriptionId = null
        activeCheckoutPlan = null
        _uiState.update {
            it.copy(
                isCheckoutActive = false,
                pendingCheckoutLaunch = null,
                statusNotice = PremiumStatusNotice(
                    title = "Unable to Open Checkout",
                    message = message,
                    severity = PremiumNoticeSeverity.ERROR
                )
            )
        }
    }

    /**
     * Handles callbacks from Razorpay Android Checkout (`PaymentResultWithDataListener`).
     * CRITICAL SECURITY RULE: A client success callback NEVER unlocks Premium on its own.
     * It immediately submits the payment ID, subscription ID, and signature to the server
     * for cryptographic HMAC-SHA256 verification and live Razorpay subscription status check.
     */
    fun handleRazorpayCallback(callback: RazorpayCheckoutCallback) {
        when (callback) {
            is RazorpayCheckoutCallback.Cancelled -> {
                activeCheckoutSubscriptionId = null
                activeCheckoutPlan = null
                _uiState.update {
                    it.copy(
                        isCheckoutActive = false,
                        isVerifyingPayment = false,
                        statusNotice = PremiumStatusNotice(
                            title = "Checkout Cancelled",
                            message = callback.message,
                            severity = PremiumNoticeSeverity.INFO
                        )
                    )
                }
            }

            is RazorpayCheckoutCallback.Error -> {
                activeCheckoutSubscriptionId = null
                activeCheckoutPlan = null
                _uiState.update {
                    it.copy(
                        isCheckoutActive = false,
                        isVerifyingPayment = false,
                        statusNotice = PremiumStatusNotice(
                            title = "Payment Not Completed",
                            message = callback.message,
                            severity = PremiumNoticeSeverity.ERROR
                        )
                    )
                }
            }

            is RazorpayCheckoutCallback.Success -> {
                verifyCheckoutPaymentOnServer(
                    paymentId = callback.paymentId,
                    subscriptionId = callback.subscriptionId,
                    signature = callback.signature
                )
            }
        }
    }

    private fun verifyCheckoutPaymentOnServer(
        paymentId: String,
        subscriptionId: String,
        signature: String
    ) {
        val expectedPlan = activeCheckoutPlan
        val currentUid = activeSignedInUid ?: tokenProvider.currentUid()

        // Mark pending verification — Premium remains LOCKED until server confirms signature & status!
        val pendingSnapshot = _uiState.value.entitlement.copy(
            firebaseUid = currentUid,
            status = SubscriptionEntitlementStatus.PENDING_VERIFICATION,
            activePlan = expectedPlan ?: _uiState.value.entitlement.activePlan,
            subscriptionId = subscriptionId,
            verifiedByServer = false,
            lastSyncedAtEpochMs = System.currentTimeMillis()
        )
        _uiState.update {
            it.copy(
                isCheckoutActive = false,
                isVerifyingPayment = true,
                entitlement = pendingSnapshot,
                statusNotice = PremiumStatusNotice(
                    title = "Verifying Payment on Server",
                    message = "Payment received ($paymentId). Confirming Razorpay signature and subscription activation on VEYRA servers...",
                    severity = PremiumNoticeSeverity.INFO
                )
            )
        }

        viewModelScope.launch {
            try {
                val idToken = tokenProvider.getIdToken(forceRefresh = true).getOrElse {
                    _uiState.update { state ->
                        state.copy(
                            isVerifyingPayment = false,
                            statusNotice = PremiumStatusNotice(
                                title = "Verification Pending",
                                message = "Payment submitted ($paymentId), but your sign-in session could not be refreshed. Tap Check Subscription Status once signed in.",
                                severity = PremiumNoticeSeverity.WARNING
                            )
                        )
                    }
                    return@launch
                }

                when (val verifyResult = apiClient.verifySubscriptionPayment(
                    firebaseIdToken = idToken,
                    paymentId = paymentId,
                    subscriptionId = subscriptionId,
                    signature = signature
                )) {
                    is PaymentsApiResult.Success -> {
                        applyServerEntitlement(
                            response = verifyResult.data,
                            fallbackUid = currentUid,
                            successNotice = if (verifyResult.data.verified &&
                                verifyResult.data.status == SubscriptionEntitlementStatus.ACTIVE
                            ) {
                                PremiumStatusNotice(
                                    title = "VEYRA Premium Activated",
                                    message = "Your subscription has been cryptographically verified on VEYRA servers. All Premium features are unlocked.",
                                    severity = PremiumNoticeSeverity.SUCCESS
                                )
                            } else {
                                PremiumStatusNotice(
                                    title = "Verification Pending",
                                    message = verifyResult.data.message
                                        ?: "Your payment is being confirmed by Razorpay webhook events. Tap Check Subscription Status shortly.",
                                    severity = PremiumNoticeSeverity.INFO
                                )
                            }
                        )
                        _uiState.update {
                            it.copy(
                                isVerifyingPayment = false,
                                backendReadiness = it.backendReadiness.copy(verificationEndpointAvailable = true)
                            )
                        }
                    }

                    is PaymentsApiResult.EndpointNotImplemented -> {
                        // Honest zero-trust behavior: NEVER unlock Premium locally when verification route is missing!
                        _uiState.update {
                            it.copy(
                                isVerifyingPayment = false,
                                backendReadiness = it.backendReadiness.copy(verificationEndpointAvailable = false),
                                statusNotice = PremiumStatusNotice(
                                    title = "Server Verification Endpoint Required",
                                    message = "Payment reference $paymentId was returned by Razorpay, but POST /api/subscriptions/verify is not yet deployed on the Cloudflare Worker. Premium stays locked until server-side signature & webhook verification is live.",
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
                                    title = "Re-authentication Needed",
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
                                    message = "Payment reference $paymentId could not be verified due to a network error. Tap Check Subscription Status when back online.",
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
                                    title = "Verification Failed",
                                    message = verifyResult.message,
                                    severity = PremiumNoticeSeverity.ERROR
                                )
                            )
                        }
                    }
                }
            } finally {
                activeCheckoutSubscriptionId = null
                activeCheckoutPlan = null
            }
        }
    }

    /**
     * Checks Cloudflare `/health`, loads trusted plan pricing (`/api/subscriptions/plans`),
     * verifies Firebase auth (`/api/auth/verify`), and syncs authoritative entitlement status
     * (`/api/subscriptions/status`). Used for both automatic startup sync and "Restore / Check Status".
     */
    fun refreshSubscriptionAndPlans(
        user: AuthUserProfile?,
        userInitiated: Boolean
    ) {
        if (!networkCheck()) {
            if (userInitiated) {
                _uiState.update {
                    it.copy(
                        statusNotice = PremiumStatusNotice(
                            title = "Offline",
                            message = "Connect to the internet to check your verified subscription status.",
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
                // 1. Check Cloudflare Worker health
                val healthOk = apiClient.checkHealth() is PaymentsApiResult.Success
                _uiState.update {
                    it.copy(backendReadiness = it.backendReadiness.copy(healthReachable = healthOk))
                }

                // 2. Fetch Firebase ID token if signed in
                val idToken = if (user != null) {
                    tokenProvider.getIdToken(forceRefresh = userInitiated).getOrNull()
                } else {
                    null
                }

                // 3. Fetch trusted plan pricing from backend (never invent prices!)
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
                                    title = "Sign In to Restore Subscription",
                                    message = "Sign in with Google to check or restore your VEYRA Premium subscription.",
                                    severity = PremiumNoticeSeverity.INFO
                                )
                            )
                        }
                    }
                    return@launch
                }

                // 4. Verify Firebase token against existing POST /api/auth/verify
                val authVerifyRes = apiClient.verifyAuth(idToken)
                val authVerified = authVerifyRes is PaymentsApiResult.Success
                _uiState.update {
                    it.copy(backendReadiness = it.backendReadiness.copy(authVerified = authVerified))
                }
                if (authVerifyRes is PaymentsApiResult.Unauthorized) {
                    if (userInitiated) {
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

                // 5. Fetch authoritative subscription entitlement from GET /api/subscriptions/status
                when (val statusRes = apiClient.fetchSubscriptionStatus(idToken)) {
                    is PaymentsApiResult.Success -> {
                        val notice = if (userInitiated) {
                            when {
                                statusRes.data.verified && statusRes.data.status == SubscriptionEntitlementStatus.ACTIVE ->
                                    PremiumStatusNotice(
                                        title = "VEYRA Premium Verified",
                                        message = "Your ${statusRes.data.plan?.displayTitle ?: ""} subscription is active and verified.",
                                        severity = PremiumNoticeSeverity.SUCCESS
                                    )
                                statusRes.data.status == SubscriptionEntitlementStatus.EXPIRED ||
                                    statusRes.data.status == SubscriptionEntitlementStatus.CANCELLED ->
                                    PremiumStatusNotice(
                                        title = statusRes.data.status.label,
                                        message = "Your previous subscription is no longer active. Subscribe again to unlock Premium features.",
                                        severity = PremiumNoticeSeverity.WARNING
                                    )
                                statusRes.data.status == SubscriptionEntitlementStatus.PENDING_VERIFICATION ->
                                    PremiumStatusNotice(
                                        title = "Verification In Progress",
                                        message = "Waiting for Razorpay payment confirmation webhook. Check again in a moment.",
                                        severity = PremiumNoticeSeverity.INFO
                                    )
                                else ->
                                    PremiumStatusNotice(
                                        title = "No Active Subscription Found",
                                        message = "No active VEYRA Premium subscription is linked to ${user.email.ifBlank { "this account" }}.",
                                        severity = PremiumNoticeSeverity.INFO
                                    )
                            }
                        } else {
                            null
                        }
                        applyServerEntitlement(
                            response = statusRes.data,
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
                                statusNotice = if (userInitiated) {
                                    PremiumStatusNotice(
                                        title = "Entitlement Sync Endpoint Pending",
                                        message = "Cloudflare Worker auth is healthy, but GET /api/subscriptions/status is not deployed yet. Deploy the verification & status endpoints to enable live entitlement syncing.",
                                        severity = PremiumNoticeSeverity.WARNING
                                    )
                                } else {
                                    it.statusNotice
                                }
                            )
                        }
                    }

                    is PaymentsApiResult.Unauthorized -> {
                        if (userInitiated) {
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
                        if (userInitiated) {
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
                        if (userInitiated) {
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
        val snapshot = PremiumEntitlementSnapshot(
            firebaseUid = resolvedUid,
            status = response.status,
            activePlan = response.plan,
            subscriptionId = response.subscriptionId,
            razorpayStatusRaw = response.razorpayStatusRaw,
            currentPeriodEndEpochMs = response.currentPeriodEndEpochMs,
            autoRenewEnabled = response.autoRenewEnabled,
            verifiedByServer = response.verified,
            lastSyncedAtEpochMs = System.currentTimeMillis()
        ).normalizedForCurrentTime()

        entitlementStore.saveVerifiedSnapshot(snapshot)
        _uiState.update {
            it.copy(
                entitlement = snapshot,
                statusNotice = successNotice ?: it.statusNotice
            )
        }
    }
}
