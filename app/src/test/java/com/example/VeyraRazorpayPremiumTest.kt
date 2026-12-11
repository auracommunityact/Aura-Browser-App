package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.auth.AuthProviderType
import com.example.auth.AuthUserProfile
import com.example.premium.CheckoutLaunchRequest
import com.example.premium.FirebaseIdTokenProvider
import com.example.premium.PaymentsApiResult
import com.example.premium.PremiumBillingConfig
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumEntitlementStore
import com.example.premium.PremiumFeature
import com.example.premium.PremiumPlanType
import com.example.premium.PremiumUiState
import com.example.premium.PremiumViewModel
import com.example.premium.RazorpayCheckoutCallback
import com.example.premium.RazorpayCheckoutLauncher
import com.example.premium.SubscriptionEntitlementStatus
import com.example.premium.VeyraPaymentsApiClient
import com.example.ui.premium.PremiumCrownBadge
import com.example.ui.premium.VeyraPremiumScreen
import com.example.ui.theme.VeyraBrowserTheme
import com.razorpay.Checkout
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraRazorpayPremiumTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    private val testUser = AuthUserProfile(
        uid = "uid_veyra_tester_01",
        displayName = "Aarav Verma",
        email = "aarav@example.com",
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
    fun billingConfig_matchesExactLiveWorkerAndPlanIds_andRejectsInvalidKeys() {
        assertEquals("https://veyra-payments-api.auralearning.workers.dev", PremiumBillingConfig.WORKER_BASE_URL)
        assertEquals("gen-lang-client-0843144820", PremiumBillingConfig.FIREBASE_PROJECT_ID)
        assertEquals("plan_UAhPh8vJKD9Q12", PremiumPlanType.MONTHLY.razorpayPlanId)
        assertEquals(12, PremiumPlanType.MONTHLY.totalCount)
        assertEquals("plan_UAhRPaNcy1lpQh", PremiumPlanType.YEARLY.razorpayPlanId)
        assertEquals(1, PremiumPlanType.YEARLY.totalCount)

        assertFalse(PremiumBillingConfig.isValidLivePublicKeyId(""))
        assertFalse(PremiumBillingConfig.isValidLivePublicKeyId("RAZORPAY_LIVE_KEY_ID_PLACEHOLDER"))
        assertFalse(PremiumBillingConfig.isValidLivePublicKeyId("rzp_test_1234567890abcd"))
        assertTrue(PremiumBillingConfig.isValidLivePublicKeyId("rzp_live_1234567890abcd"))
        assertNull(PremiumBillingConfig.resolveLivePublicKeyId("rzp_test_1234567890abcd", null))
        assertEquals(
            "rzp_live_abcdef123456",
            PremiumBillingConfig.resolveLivePublicKeyId("RAZORPAY_LIVE_KEY_ID_PLACEHOLDER", "rzp_live_abcdef123456")
        )
    }

    @Test
    fun paymentsApiClient_parsesPlansAndEnforcesZeroTrustVerificationAndExpiry() {
        val client = VeyraPaymentsApiClient()

        val plansJson = JSONObject(
            """
            {
              "plans": {
                "monthly": { "plan_id": "plan_UAhPh8vJKD9Q12", "amount": 9900, "currency": "INR", "total_count": 12 },
                "yearly": { "plan_id": "plan_UAhRPaNcy1lpQh", "amount": 99900, "currency": "INR", "total_count": 1 }
              }
            }
            """.trimIndent()
        )
        val plans = client.parsePlansPayload(plansJson)
        assertTrue(plans.getValue(PremiumPlanType.MONTHLY).isPricingLoadedFromServer)
        assertNotNull(plans.getValue(PremiumPlanType.MONTHLY).formattedPrice)
        assertEquals(99900L, plans.getValue(PremiumPlanType.YEARLY).amountSubunits)

        // Unverified active payload MUST NOT unlock Premium
        val unverifiedActive = client.parseEntitlementPayload(
            JSONObject("""{"verified": false, "status": "active", "plan": "monthly"}"""),
            defaultVerifiedFlag = false
        )
        assertFalse(unverifiedActive.verified)
        assertEquals(SubscriptionEntitlementStatus.PENDING_VERIFICATION, unverifiedActive.status)

        // Expired timestamp must downgrade ACTIVE -> EXPIRED
        val expiredSnapshot = PremiumEntitlementSnapshot(
            firebaseUid = testUser.uid,
            status = SubscriptionEntitlementStatus.ACTIVE,
            activePlan = PremiumPlanType.MONTHLY,
            currentPeriodEndEpochMs = System.currentTimeMillis() - 60_000L,
            verifiedByServer = true
        )
        assertFalse(expiredSnapshot.isPremiumUnlocked())
        assertEquals(
            SubscriptionEntitlementStatus.EXPIRED,
            expiredSnapshot.normalizedForCurrentTime().status
        )
    }

    @Test
    fun checkoutLauncher_buildsOfficialOptionsAndParsesCancellationAndNetworkErrors() {
        val req = CheckoutLaunchRequest(
            subscriptionId = "sub_Live123456",
            razorpayKeyId = "rzp_live_9876543210abcd",
            plan = PremiumPlanType.YEARLY,
            userEmail = testUser.email,
            userName = testUser.displayName
        )
        val options = RazorpayCheckoutLauncher.buildSubscriptionCheckoutOptions(req)
        assertEquals("VEYRA Browser", options.getString("name"))
        assertEquals("sub_Live123456", options.getString("subscription_id"))
        assertEquals("#00CFFF", options.getJSONObject("theme").getString("color"))
        assertEquals(testUser.email, options.getJSONObject("prefill").getString("email"))
        assertFalse(options.toString().contains("secret", ignoreCase = true))

        val cancelled = RazorpayCheckoutLauncher.parseErrorCallback(Checkout.PAYMENT_CANCELED, null)
        assertTrue(cancelled is RazorpayCheckoutCallback.Cancelled)

        val networkErr = RazorpayCheckoutLauncher.parseErrorCallback(Checkout.NETWORK_ERROR, null)
        assertTrue(networkErr is RazorpayCheckoutCallback.Error)
    }

    @Test
    fun premiumViewModel_requiresExplicitConfirmation_neverUnlocksWithoutServerVerification_andUnlocksWhenVerified() = runBlocking {
        var verifyEndpointReturnsSuccess = false
        val capturedCreateBodies = mutableListOf<String>()

        val mockClient = buildMockApiClient { path, body ->
            when (path) {
                "/health" -> 200 to """{"ok":true}"""
                "/api/auth/verify" -> 200 to """{"ok":true,"uid":"${testUser.uid}"}"""
                "/api/subscriptions/plans" -> 404 to """{"error":"Not Found"}"""
                "/api/subscriptions/status" -> 404 to """{"error":"Not Found"}"""
                "/api/subscriptions/create" -> {
                    capturedCreateBodies.add(body)
                    200 to """{"subscription_id":"sub_TestLive777","status":"created"}"""
                }
                "/api/subscriptions/verify" -> {
                    if (!verifyEndpointReturnsSuccess) {
                        404 to """{"error":"Not Found"}"""
                    } else {
                        val futureEndMs = System.currentTimeMillis() + 86_400_000L * 30L
                        200 to """{"uid":"${testUser.uid}","verified":true,"status":"active","plan":"yearly","subscription_id":"sub_TestLive777","current_period_end":$futureEndMs}"""
                    }
                }
                else -> 404 to """{"error":"Not Found"}"""
            }
        }

        val fakeTokenProvider = object : FirebaseIdTokenProvider {
            override fun currentUid(): String = testUser.uid
            override suspend fun getIdToken(forceRefresh: Boolean): Result<String> = Result.success("fake_firebase_jwt_token")
        }

        val vm = PremiumViewModel(
            appContext = context,
            apiClient = mockClient,
            entitlementStore = PremiumEntitlementStore(context),
            tokenProvider = fakeTokenProvider,
            configuredPublicKeyIdProvider = { "rzp_live_validpublickey99" },
            networkCheck = { true }
        )

        // 1. Requesting subscription opens confirmation dialog only — NEVER auto-launches checkout
        vm.requestSubscribeConfirmation(PremiumPlanType.YEARLY, testUser)
        assertEquals(PremiumPlanType.YEARLY, vm.uiState.value.pendingConfirmationPlan)
        assertNull(vm.uiState.value.pendingCheckoutLaunch)

        // 2. Confirming calls POST /api/subscriptions/create with {"plan":"yearly"} and emits CheckoutLaunchRequest
        vm.confirmAndCreateLiveSubscription(testUser)
        waitUntil { vm.uiState.value.pendingCheckoutLaunch != null }

        assertEquals(1, capturedCreateBodies.size)
        assertEquals("yearly", JSONObject(capturedCreateBodies.first()).getString("plan"))
        assertEquals("sub_TestLive777", vm.uiState.value.pendingCheckoutLaunch?.subscriptionId)
        assertEquals("rzp_live_validpublickey99", vm.uiState.value.pendingCheckoutLaunch?.razorpayKeyId)
        vm.consumePendingCheckoutLaunch()

        // 3. Razorpay client success callback MUST NOT unlock Premium when backend verify route is 404!
        vm.handleRazorpayCallback(
            RazorpayCheckoutCallback.Success(
                paymentId = "pay_Live001",
                subscriptionId = "sub_TestLive777",
                signature = "sig_hmac_test"
            )
        )
        waitUntil { !vm.uiState.value.isVerifyingPayment }

        assertFalse("Premium must stay locked without server verification", vm.uiState.value.isPremiumActive)
        assertFalse(vm.uiState.value.backendReadiness.verificationEndpointAvailable)

        // 4. Once backend /api/subscriptions/verify confirms signature + active status, Premium unlocks!
        verifyEndpointReturnsSuccess = true
        vm.handleRazorpayCallback(
            RazorpayCheckoutCallback.Success(
                paymentId = "pay_Live002",
                subscriptionId = "sub_TestLive777",
                signature = "sig_hmac_valid"
            )
        )
        waitUntil { !vm.uiState.value.isVerifyingPayment && vm.uiState.value.isPremiumActive }

        assertTrue(vm.uiState.value.isPremiumActive)
        assertEquals(PremiumPlanType.YEARLY, vm.uiState.value.entitlement.activePlan)
        assertTrue(vm.uiState.value.entitlement.verifiedByServer)

        // 5. Signing out immediately revokes Premium access back to Free locked state
        vm.syncForUser(null)
        assertFalse(vm.uiState.value.isPremiumActive)
        assertEquals(SubscriptionEntitlementStatus.FREE, vm.uiState.value.entitlement.status)
    }

    @Test
    fun veyraPremiumScreen_andCrownBadge_renderPlansConfirmationAndLockStates() {
        var subscribeRequestedPlan: PremiumPlanType? = null
        val uiState = PremiumUiState(
            selectedPlan = PremiumPlanType.MONTHLY,
            pendingConfirmationPlan = null,
            highlightedFeature = PremiumFeature.PRIVATE_STORAGE
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                VeyraPremiumScreen(
                    uiState = uiState,
                    signedInUser = testUser,
                    onBack = {},
                    onSelectPlan = {},
                    onRequestSubscribe = { subscribeRequestedPlan = it },
                    onConfirmLiveSubscribe = {},
                    onDismissSubscribeConfirmation = {},
                    onCheckOrRestoreStatus = {},
                    onOpenSignIn = {},
                    onClearNotice = {}
                )
            }
        }

        composeRule.onNodeWithTag("veyra_premium_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_premium_list")
            .performScrollToNode(hasTestTag("plan_card_yearly"))
        composeRule.onNodeWithTag("plan_card_yearly").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_premium_list")
            .performScrollToNode(hasTestTag("plan_card_monthly"))
        composeRule.onNodeWithTag("plan_card_monthly").assertIsDisplayed()
        composeRule.onNodeWithText("Plan ID: plan_UAhPh8vJKD9Q12").assertIsDisplayed()
        composeRule.onNodeWithText("Plan ID: plan_UAhRPaNcy1lpQh").assertIsDisplayed()

        composeRule.onNodeWithTag("veyra_premium_list")
            .performScrollToNode(hasTestTag("premium_subscribe_button"))
        composeRule.onNodeWithTag("premium_subscribe_button").performClick()
        assertEquals(PremiumPlanType.MONTHLY, subscribeRequestedPlan)
    }

    @Test
    fun premiumCrownBadge_distinguishesLockedAndUnlockedStates() {
        composeRule.setContent {
            VeyraBrowserTheme {
                androidx.compose.foundation.layout.Column {
                    PremiumCrownBadge(isLocked = true, testTagName = "badge_locked")
                    PremiumCrownBadge(isLocked = false, testTagName = "badge_unlocked")
                }
            }
        }

        composeRule.onNodeWithTag("badge_locked").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Premium feature locked").assertIsDisplayed()
        composeRule.onNodeWithTag("badge_unlocked").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Premium feature unlocked").assertIsDisplayed()
    }

    private fun buildMockApiClient(
        responder: (path: String, requestBody: String) -> Pair<Int, String>
    ): VeyraPaymentsApiClient {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val buffer = okio.Buffer()
            req.body?.writeTo(buffer)
            val (code, jsonBody) = responder(req.url.encodedPath, buffer.readUtf8())
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(jsonBody.toResponseBody("application/json".toMediaType()))
                .build()
        }
        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        return VeyraPaymentsApiClient(
            baseUrl = PremiumBillingConfig.WORKER_BASE_URL,
            httpClient = http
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
