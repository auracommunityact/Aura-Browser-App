package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.auth.AuthProviderType
import com.example.auth.AuthUserProfile
import com.example.premium.FirebaseIdTokenProvider
import com.example.premium.PaymentHistoryEntry
import com.example.premium.PremiumBillingConfig
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumEntitlementStore
import com.example.premium.PremiumPlanType
import com.example.premium.PremiumUiState
import com.example.premium.PremiumViewModel
import com.example.premium.RazorpayCheckoutLauncher
import com.example.premium.SubscriptionEntitlementStatus
import com.example.premium.VeyraPaymentsApiClient
import com.example.ui.premium.VeyraPremiumScreen
import com.example.ui.theme.VeyraBrowserTheme
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Comprehensive test suite verifying all 15 production subscription scenarios:
 * 1. Monthly recurring purchase
 * 2. Yearly recurring purchase
 * 3. Server signature verification (valid + rejected)
 * 4. Failed payment state
 * 5. Cancelled checkout return (never unlocks locally)
 * 6. Duplicate callback idempotency
 * 7. Webhook activation reflected via status refresh
 * 8. Renewal extending/updating next billing date
 * 9. Server-verified cancellation (never simulated locally on backend error)
 * 10. Automatic expiry
 * 11. Logout / login restoring authoritative state
 * 12. App restart restoring UID-bound cache + server refresh
 * 13. Multiple accounts isolated cleanly
 * 14. Unauthorized access rejected cleanly
 * 15. Backend unavailable / offline handling
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraSubscriptionSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    private val alice = AuthUserProfile(
        uid = "uid_alice_prod",
        displayName = "Alice",
        email = "alice@example.com",
        photoUrl = null,
        provider = AuthProviderType.GOOGLE,
        isEmailVerified = true
    )
    private val bob = AuthUserProfile(
        uid = "uid_bob_prod",
        displayName = "Bob",
        email = "bob@example.com",
        photoUrl = null,
        provider = AuthProviderType.GOOGLE,
        isEmailVerified = true
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PremiumEntitlementStore(context).clear()
    }

    @Test
    fun scenarios_1_to_6_monthlyYearlyCreateVerifyFailedCancelledAndDuplicate() {
        val nowMs = System.currentTimeMillis()
        val monthlyEndMs = nowMs + 30L * 86_400_000L
        val yearlyEndMs = nowMs + 365L * 86_400_000L
        var currentStatusJson = """{"uid":"${alice.uid}","verified":false,"status":"free","auto_renew":false}"""
        val capturedPlans = mutableListOf<String>()

        val vm = buildVm(
            tokenProvider = tokenFor(alice),
            responder = { path, body ->
                when (path) {
                    "/health" -> 200 to """{"ok":true}"""
                    "/api/auth/verify" -> 200 to """{"ok":true,"uid":"${alice.uid}"}"""
                    "/api/subscriptions/plans" -> 200 to """{"plans":{"monthly":{"plan_id":"plan_UAhPh8vJKD9Q12","amount":9900,"currency":"INR","validity_days":30,"auto_renew":true},"yearly":{"plan_id":"plan_UAhRPaNcy1lpQh","amount":99900,"currency":"INR","validity_days":365,"auto_renew":true}}}"""
                    "/api/subscriptions/status" -> 200 to currentStatusJson
                    "/api/subscriptions/create" -> {
                        val req = JSONObject(body)
                        val plan = req.getString("plan")
                        capturedPlans.add(plan)
                        val subId = if (plan == "yearly") "sub_Yearly000002" else "sub_Monthly00001"
                        200 to """{"subscription_id":"$subId","short_url":"https://rzp.io/i/$subId","key_id":"rzp_live_pub","plan":"$plan","plan_id":"${req.getString("plan_id")}","status":"pending","auto_renew":true}"""
                    }
                    "/api/subscriptions/verify" -> {
                        val req = JSONObject(body)
                        val sig = req.optString("razorpay_signature")
                        val subId = req.getString("razorpay_subscription_id")
                        when {
                            sig == "bad_sig" -> 403 to """{"error":"Invalid payment signature."}"""
                            sig == "dup_sig" -> 200 to """{"uid":"${alice.uid}","verified":true,"status":"active","plan":"monthly","subscription_id":"$subId","activated_at":$nowMs,"next_billing_at":$monthlyEndMs,"expires_at":$monthlyEndMs,"auto_renew":true,"duplicate_ignored":true}"""
                            sig == "fail_sig" -> {
                                currentStatusJson = """{"uid":"${alice.uid}","verified":false,"status":"payment_failed","plan":"monthly","subscription_id":"$subId","last_payment_status":"failed","auto_renew":false}"""
                                200 to currentStatusJson
                            }
                            subId == "sub_Monthly00001" && sig.isNotEmpty() -> {
                                currentStatusJson = """{"uid":"${alice.uid}","verified":true,"status":"active","plan":"monthly","subscription_id":"$subId","last_payment_id":"pay_MonValid001","last_payment_status":"captured","activated_at":$nowMs,"next_billing_at":$monthlyEndMs,"expires_at":$monthlyEndMs,"auto_renew":true,"signature_verified":true,"payment_history":[{"payment_id":"pay_MonValid001","subscription_id":"$subId","plan":"monthly","amount":9900,"currency":"INR","status":"captured","paid_at":$nowMs}]}"""
                                200 to currentStatusJson
                            }
                            subId == "sub_Yearly000002" && sig.isNotEmpty() -> {
                                currentStatusJson = """{"uid":"${alice.uid}","verified":true,"status":"active","plan":"yearly","subscription_id":"$subId","last_payment_id":"pay_YrValid0002","last_payment_status":"captured","activated_at":$nowMs,"next_billing_at":$yearlyEndMs,"expires_at":$yearlyEndMs,"auto_renew":true,"signature_verified":true}"""
                                200 to currentStatusJson
                            }
                            else -> 200 to currentStatusJson
                        }
                    }
                    else -> 404 to """{"error":"Not found"}"""
                }
            }
        )

        // Scenario 1: Monthly recurring purchase create -> safe URL -> cancelled checkout return never unlocks
        vm.requestSubscribeConfirmation(PremiumPlanType.MONTHLY, alice)
        vm.confirmAndStartSubscription(alice)
        waitUntil { vm.uiState.value.pendingPaymentLinkLaunch != null }
        val monthlyLaunch = vm.uiState.value.pendingPaymentLinkLaunch!!
        assertTrue(monthlyLaunch.isRecurringSubscriptionCheckout)
        assertEquals("sub_Monthly00001", monthlyLaunch.subscriptionId)
        assertTrue(RazorpayCheckoutLauncher.resolveSafeSubscriptionCheckoutUri(monthlyLaunch.paymentLinkUrl).isSuccess)
        vm.consumePendingPaymentLinkLaunch()

        // Scenario 5: Returning without payment verification keeps Premium locked
        vm.onReturnedFromPaymentLink(alice)
        waitUntil { !vm.uiState.value.isVerifyingPayment }
        assertFalse(vm.uiState.value.isPremiumActive)

        // Scenario 3: Invalid signature rejected by server
        vm.verifySubscriptionPaymentOnServer("sub_Monthly00001", "pay_MonValid001", "bad_sig", alice)
        waitUntil { !vm.uiState.value.isVerifyingPayment }
        assertFalse(vm.uiState.value.isPremiumActive)

        // Scenario 4: Failed payment state reflected cleanly
        vm.verifySubscriptionPaymentOnServer("sub_Monthly00001", "pay_MonFailed01", "fail_sig", alice)
        waitUntil { !vm.uiState.value.isVerifyingPayment && vm.uiState.value.entitlement.status == SubscriptionEntitlementStatus.PAYMENT_FAILED }
        assertEquals(SubscriptionEntitlementStatus.PAYMENT_FAILED, vm.uiState.value.entitlement.status)
        assertFalse(vm.uiState.value.isPremiumActive)

        // Scenario 1 + 3: Valid signature activates Monthly Premium with history
        vm.verifySubscriptionPaymentOnServer("sub_Monthly00001", "pay_MonValid001", "valid_sig", alice)
        waitUntil { !vm.uiState.value.isVerifyingPayment && vm.uiState.value.isPremiumActive }
        assertTrue(vm.uiState.value.isPremiumActive)
        assertEquals(PremiumPlanType.MONTHLY, vm.uiState.value.entitlement.activePlan)
        assertTrue(vm.uiState.value.entitlement.autoRenewEnabled)
        assertEquals(1, vm.uiState.value.entitlement.paymentHistory.size)

        // Scenario 6: Duplicate callback handled idempotently
        vm.verifySubscriptionPaymentOnServer("sub_Monthly00001", "pay_MonValid001", "dup_sig", alice)
        waitUntil { !vm.uiState.value.isVerifyingPayment && vm.uiState.value.statusNotice?.title == "Payment Already Applied" }
        assertTrue(vm.uiState.value.isPremiumActive)

        // Scenario 2: Upgrade to Yearly recurring subscription
        vm.requestUpgradeToYearly(alice)
        vm.confirmAndStartSubscription(alice)
        waitUntil { vm.uiState.value.pendingPaymentLinkLaunch?.subscriptionId == "sub_Yearly000002" }
        vm.consumePendingPaymentLinkLaunch()
        vm.verifySubscriptionPaymentOnServer("sub_Yearly000002", "pay_YrValid0002", "valid_yr_sig", alice)
        waitUntil { !vm.uiState.value.isVerifyingPayment && vm.uiState.value.entitlement.activePlan == PremiumPlanType.YEARLY }
        assertEquals(PremiumPlanType.YEARLY, vm.uiState.value.entitlement.activePlan)
        assertEquals(listOf("monthly", "yearly"), capturedPlans)
    }

    @Test
    fun scenarios_7_to_10_webhookRenewalCancellationAndExpiry() {
        val nowMs = System.currentTimeMillis()
        val end1 = nowMs + 30L * 86_400_000L
        val end2 = nowMs + 60L * 86_400_000L
        var cancelShouldFail = true
        var statusJson = """{"uid":"${alice.uid}","verified":true,"status":"active","plan":"monthly","subscription_id":"sub_Webhook00001","activated_at":$nowMs,"next_billing_at":$end1,"expires_at":$end1,"auto_renew":true}"""

        val vm = buildVm(
            tokenProvider = tokenFor(alice),
            responder = { path, _ ->
                when (path) {
                    "/health" -> 200 to """{"ok":true}"""
                    "/api/auth/verify" -> 200 to """{"ok":true,"uid":"${alice.uid}"}"""
                    "/api/subscriptions/plans" -> 200 to """{"plans":{}}"""
                    "/api/subscriptions/status" -> 200 to statusJson
                    "/api/subscriptions/cancel" -> {
                        if (cancelShouldFail) {
                            502 to """{"error":"Unable to cancel with Razorpay."}"""
                        } else {
                            statusJson = """{"uid":"${alice.uid}","verified":true,"status":"cancelled","plan":"monthly","subscription_id":"sub_Webhook00001","activated_at":$nowMs,"expires_at":$end2,"auto_renew":false,"cancel_at_cycle_end":true,"cancellation_status":"scheduled_at_cycle_end"}"""
                            200 to statusJson
                        }
                    }
                    else -> 404 to """{"error":"Not found"}"""
                }
            }
        )

        // Scenario 7: Webhook activation picked up on refresh
        vm.refreshPremiumStatusAndPlans(alice, userInitiated = true)
        waitUntil { !vm.uiState.value.isRefreshingStatus && vm.uiState.value.isPremiumActive }
        assertEquals(end1, vm.uiState.value.entitlement.nextBillingAtEpochMs)

        // Scenario 8: Renewal advances nextBillingAt / expiresAt
        statusJson = """{"uid":"${alice.uid}","verified":true,"status":"active","plan":"monthly","subscription_id":"sub_Webhook00001","activated_at":$nowMs,"next_billing_at":$end2,"expires_at":$end2,"auto_renew":true}"""
        vm.refreshPremiumStatusAndPlans(alice, userInitiated = true)
        waitUntil { !vm.uiState.value.isRefreshingStatus && vm.uiState.value.entitlement.currentPeriodEndEpochMs == end2 }
        assertEquals(end2, vm.uiState.value.entitlement.nextBillingAtEpochMs)

        // Scenario 9a: Failed backend cancellation NEVER simulates cancellation locally
        vm.cancelSubscriptionOnServer(alice)
        waitUntil { !vm.uiState.value.isCancellingSubscription }
        assertEquals(SubscriptionEntitlementStatus.ACTIVE, vm.uiState.value.entitlement.status)
        assertTrue(vm.uiState.value.entitlement.autoRenewEnabled)

        // Scenario 9b: Successful backend cancellation turns off auto-renew, keeps grace access until cycle end
        cancelShouldFail = false
        vm.cancelSubscriptionOnServer(alice)
        waitUntil { !vm.uiState.value.isCancellingSubscription && vm.uiState.value.entitlement.status == SubscriptionEntitlementStatus.CANCELLED }
        assertEquals(SubscriptionEntitlementStatus.CANCELLED, vm.uiState.value.entitlement.status)
        assertFalse(vm.uiState.value.entitlement.autoRenewEnabled)
        assertTrue(vm.uiState.value.entitlement.isPremiumUnlocked(nowMs))

        // Scenario 10: Once period end passes, entitlement auto-expires and locks
        assertFalse(vm.uiState.value.entitlement.isPremiumUnlocked(end2 + 1_000L))
        assertEquals(
            SubscriptionEntitlementStatus.EXPIRED,
            vm.uiState.value.entitlement.normalizedForCurrentTime(end2 + 1_000L).status
        )
    }

    @Test
    fun scenarios_11_to_15_logoutRestartMultiAccountUnauthorizedAndOffline() {
        val nowMs = System.currentTimeMillis()
        val futureMs = nowMs + 30L * 86_400_000L
        var networkOnline = true
        var force401 = false
        var serverDown = false

        val store = PremiumEntitlementStore(context)
        // Scenario 12: Seed cached entitlement as if before app restart
        store.saveVerifiedSnapshot(
            PremiumEntitlementSnapshot(
                firebaseUid = alice.uid,
                status = SubscriptionEntitlementStatus.ACTIVE,
                activePlan = PremiumPlanType.MONTHLY,
                razorpaySubscriptionId = "sub_Restart00001",
                activatedAtEpochMs = nowMs,
                nextBillingAtEpochMs = futureMs,
                currentPeriodEndEpochMs = futureMs,
                autoRenewEnabled = true,
                verifiedByServer = true
            )
        )

        var currentTestUid = alice.uid
        val dynamicTokenProvider = object : FirebaseIdTokenProvider {
            override fun currentUid(): String? = currentTestUid
            override suspend fun getIdToken(forceRefresh: Boolean): Result<String> =
                Result.success("fake_token_${currentTestUid}")
        }

        val vm = buildVm(
            store = store,
            networkCheck = { networkOnline },
            tokenProvider = dynamicTokenProvider,
            responder = { path, _ ->
                if (serverDown) return@buildVm 503 to """{"error":"Service unavailable"}"""
                if (force401) return@buildVm 401 to """{"error":"Unauthorized"}"""
                when (path) {
                    "/health" -> 200 to """{"ok":true}"""
                    "/api/auth/verify" -> 200 to """{"ok":true}"""
                    "/api/subscriptions/plans" -> 200 to """{"plans":{}}"""
                    "/api/subscriptions/status" -> {
                        if (currentTestUid == bob.uid) {
                            200 to """{"uid":"${bob.uid}","verified":false,"status":"free","auto_renew":false}"""
                        } else {
                            200 to """{"uid":"${alice.uid}","verified":true,"status":"active","plan":"monthly","subscription_id":"sub_Restart00001","activated_at":$nowMs,"next_billing_at":$futureMs,"expires_at":$futureMs,"auto_renew":true}"""
                        }
                    }
                    else -> 404 to """{"error":"Not found"}"""
                }
            }
        )

        // Scenario 12: Sync loads persisted snapshot cleanly across restart
        vm.syncForUser(alice)
        assertTrue(vm.uiState.value.isPremiumActive)
        waitUntil { !vm.uiState.value.isRefreshingStatus }
        assertTrue(vm.uiState.value.isPremiumActive)

        // Scenario 11 & 13: Switching to Bob / logging out clears Alice's cached entitlement immediately
        vm.syncForUser(null)
        assertFalse(vm.uiState.value.isPremiumActive)
        assertEquals(SubscriptionEntitlementStatus.FREE, vm.uiState.value.entitlement.status)

        currentTestUid = bob.uid
        vm.syncForUser(bob)
        assertFalse(vm.uiState.value.isPremiumActive)
        waitUntil { !vm.uiState.value.isRefreshingStatus }
        assertFalse(vm.uiState.value.isPremiumActive)

        // Scenario 14: Unauthorized 401 surfaces session expired notice
        currentTestUid = alice.uid
        force401 = true
        vm.refreshPremiumStatusAndPlans(alice, userInitiated = true)
        waitUntil { !vm.uiState.value.isRefreshingStatus && vm.uiState.value.statusNotice != null }
        assertEquals("Sign-In Verification Failed", vm.uiState.value.statusNotice?.title)

        // Scenario 15a: Backend unavailable 503 fails safely
        force401 = false
        serverDown = true
        vm.refreshPremiumStatusAndPlans(alice, userInitiated = true)
        waitUntil { !vm.uiState.value.isRefreshingStatus && vm.uiState.value.statusNotice != null }
        assertNotNull(vm.uiState.value.statusNotice)

        // Scenario 15b: Offline surfaces clear Offline notice
        serverDown = false
        networkOnline = false
        vm.refreshPremiumStatusAndPlans(alice, userInitiated = true)
        assertEquals("Offline", vm.uiState.value.statusNotice?.title)
    }

    @Test
    fun managementCard_displaysSubscriptionDetailsHistoryAndTriggersActions() {
        val nowMs = System.currentTimeMillis()
        var upgradeClicked = 0
        var cancelClicked = 0
        var manageClicked = 0

        val activeUi = PremiumUiState(
            entitlement = PremiumEntitlementSnapshot(
                firebaseUid = alice.uid,
                status = SubscriptionEntitlementStatus.ACTIVE,
                activePlan = PremiumPlanType.MONTHLY,
                razorpaySubscriptionId = "sub_UiCard00001",
                lastPaymentId = "pay_UiHist00001",
                lastPaymentStatus = "captured",
                activatedAtEpochMs = nowMs - 5L * 86_400_000L,
                nextBillingAtEpochMs = nowMs + 25L * 86_400_000L,
                currentPeriodEndEpochMs = nowMs + 25L * 86_400_000L,
                autoRenewEnabled = true,
                paymentHistory = listOf(
                    PaymentHistoryEntry(
                        paymentId = "pay_UiHist00001",
                        subscriptionId = "sub_UiCard00001",
                        plan = PremiumPlanType.MONTHLY,
                        amountSubunits = 9900,
                        currency = "INR",
                        status = "captured",
                        paidAtEpochMs = nowMs - 5L * 86_400_000L
                    )
                ),
                verifiedByServer = true
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                VeyraPremiumScreen(
                    uiState = activeUi,
                    signedInUser = alice,
                    onBack = {},
                    onSelectPlan = {},
                    onRequestSubscribe = {},
                    onConfirmLivePaymentLink = {},
                    onDismissSubscribeConfirmation = {},
                    onCheckOrRestoreStatus = {},
                    onOpenVerifyPaymentId = {},
                    onDismissVerifyPaymentId = {},
                    onSubmitVerifyPaymentId = {},
                    onOpenSignIn = {},
                    onClearNotice = {},
                    onUpgradeToYearly = { upgradeClicked++ },
                    onManageSubscription = { manageClicked++ },
                    onRequestCancelSubscription = { cancelClicked++ }
                )
            }
        }

        composeRule.onNodeWithTag("premium_account_management_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("sub_UiCard00001").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_payment_history_list").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("pay_UiHist00001").assertIsDisplayed()

        composeRule.onNodeWithTag("premium_upgrade_to_yearly_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("premium_manage_subscription_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("premium_cancel_subscription_button").performScrollTo().performClick()

        assertEquals(1, upgradeClicked)
        assertEquals(1, manageClicked)
        assertEquals(1, cancelClicked)
    }

    private fun tokenFor(user: AuthUserProfile): FirebaseIdTokenProvider = object : FirebaseIdTokenProvider {
        override fun currentUid(): String = user.uid
        override suspend fun getIdToken(forceRefresh: Boolean): Result<String> = Result.success("fake_token_${user.uid}")
    }

    private fun buildVm(
        store: PremiumEntitlementStore = PremiumEntitlementStore(context),
        networkCheck: () -> Boolean = { true },
        tokenProvider: FirebaseIdTokenProvider,
        responder: (path: String, body: String) -> Pair<Int, String>
    ): PremiumViewModel {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val buf = okio.Buffer()
            req.body?.writeTo(buf)
            val (code, body) = responder(req.url.encodedPath, buf.readUtf8())
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
        val apiClient = VeyraPaymentsApiClient(
            baseUrl = PremiumBillingConfig.WORKER_BASE_URL,
            httpClient = OkHttpClient.Builder().addInterceptor(interceptor).build()
        )
        return PremiumViewModel(
            appContext = context,
            apiClient = apiClient,
            entitlementStore = store,
            tokenProvider = tokenProvider,
            networkCheck = networkCheck
        )
    }

    private fun waitUntil(timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
}
