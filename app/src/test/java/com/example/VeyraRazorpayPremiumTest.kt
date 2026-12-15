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
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.auth.AuthProviderType
import com.example.auth.AuthUserProfile
import com.example.premium.FirebaseIdTokenProvider
import com.example.premium.PaymentLinkLaunchRequest
import com.example.premium.PremiumBillingConfig
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumEntitlementStore
import com.example.premium.PremiumFeature
import com.example.premium.PremiumPlanType
import com.example.premium.PremiumUiState
import com.example.premium.PremiumViewModel
import com.example.premium.RazorpayCheckoutLauncher
import com.example.premium.SubscriptionEntitlementStatus
import com.example.premium.VeyraPaymentsApiClient
import com.example.ui.premium.PremiumCrownBadge
import com.example.ui.premium.VeyraPremiumScreen
import com.example.ui.theme.VeyraBrowserTheme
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
    fun billingConfig_matchesExactPaymentLinksValidityAndAllowlist() {
        assertEquals("https://veyra-payments-api.auralearning.workers.dev", PremiumBillingConfig.WORKER_BASE_URL)
        assertEquals("gen-lang-client-0843144820", PremiumBillingConfig.FIREBASE_PROJECT_ID)

        assertEquals("https://rzp.io/rzp/r4S9hTKY", PremiumPlanType.MONTHLY.paymentLinkUrl)
        assertEquals(30, PremiumPlanType.MONTHLY.validityDays)
        assertEquals(30L * 24L * 60L * 60L * 1000L, PremiumPlanType.MONTHLY.validityDurationMs)

        assertEquals("https://rzp.io/rzp/dQdoEXA", PremiumPlanType.YEARLY.paymentLinkUrl)
        assertEquals(365, PremiumPlanType.YEARLY.validityDays)
        assertEquals(365L * 24L * 60L * 60L * 1000L, PremiumPlanType.YEARLY.validityDurationMs)

        // Allowlist permits ONLY the two official HTTPS Razorpay Payment Links
        assertTrue(PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl("https://rzp.io/rzp/r4S9hTKY"))
        assertTrue(PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl("https://rzp.io/rzp/dQdoEXA"))
        assertFalse(PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl("http://rzp.io/rzp/r4S9hTKY"))
        assertFalse(PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl("https://rzp.io/rzp/evil1234"))
        assertFalse(PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl("https://evil.example/rzp/r4S9hTKY"))
        assertFalse(PremiumBillingConfig.isTrustedRazorpayPaymentLinkUrl("javascript:alert(1)"))

        // Payment ID validation
        assertTrue(PremiumBillingConfig.isValidRazorpayPaymentId("pay_P1a2B3c4D5e6F7"))
        assertFalse(PremiumBillingConfig.isValidRazorpayPaymentId("sub_1234567890"))
        assertFalse(PremiumBillingConfig.isValidRazorpayPaymentId("pay_short"))
        assertFalse(PremiumBillingConfig.isValidRazorpayPaymentId("pay_bad!chars#123"))
    }

    @Test
    fun checkoutLauncher_allowsOfficialLinksAndBlocksUntrustedUrls() {
        val monthlyUri = RazorpayCheckoutLauncher.resolveSafePaymentLinkUri(
            PaymentLinkLaunchRequest(
                plan = PremiumPlanType.MONTHLY,
                paymentLinkUrl = PremiumBillingConfig.MONTHLY_PAYMENT_LINK_URL,
                intentId = "int_monthly_1"
            )
        )
        assertTrue(monthlyUri.isSuccess)
        assertEquals("https://rzp.io/rzp/r4S9hTKY", monthlyUri.getOrNull().toString())

        val yearlyUri = RazorpayCheckoutLauncher.resolveSafePaymentLinkUri(
            PaymentLinkLaunchRequest(
                plan = PremiumPlanType.YEARLY,
                paymentLinkUrl = PremiumBillingConfig.YEARLY_PAYMENT_LINK_URL,
                intentId = "int_yearly_1"
            )
        )
        assertTrue(yearlyUri.isSuccess)
        assertEquals("https://rzp.io/rzp/dQdoEXA", yearlyUri.getOrNull().toString())

        val untrusted = RazorpayCheckoutLauncher.resolveSafePaymentLinkUri(
            PaymentLinkLaunchRequest(
                plan = PremiumPlanType.MONTHLY,
                paymentLinkUrl = "https://phishing.example/pay",
                intentId = null
            )
        )
        assertTrue(untrusted.isFailure)
    }

    @Test
    fun paymentsApiClient_parsesPlansEnforcesZeroTrustAndComputesEarlyRenewalExtension() {
        val client = VeyraPaymentsApiClient()

        val plansJson = JSONObject(
            """
            {
              "plans": {
                "monthly": {
                  "payment_link_url": "https://rzp.io/rzp/r4S9hTKY",
                  "amount": 9900,
                  "currency": "INR",
                  "validity_days": 30,
                  "manual_renewal": true
                },
                "yearly": {
                  "payment_link_url": "https://rzp.io/rzp/dQdoEXA",
                  "amount": 99900,
                  "currency": "INR",
                  "validity_days": 365,
                  "manual_renewal": true
                }
              }
            }
            """.trimIndent()
        )
        val plans = client.parsePlansPayload(plansJson)
        assertTrue(plans.getValue(PremiumPlanType.MONTHLY).isPricingLoadedFromServer)
        assertNotNull(plans.getValue(PremiumPlanType.MONTHLY).formattedPrice)
        assertEquals(30, plans.getValue(PremiumPlanType.MONTHLY).validityDays)
        assertEquals(365, plans.getValue(PremiumPlanType.YEARLY).validityDays)
        assertEquals("https://rzp.io/rzp/dQdoEXA", plans.getValue(PremiumPlanType.YEARLY).paymentLinkUrl)

        // Unverified active payload MUST NOT unlock Premium
        val unverifiedActive = client.parseEntitlementPayload(
            JSONObject("""{"verified": false, "status": "active", "plan": "monthly"}"""),
            defaultVerifiedFlag = false
        )
        assertFalse(unverifiedActive.verified)
        assertEquals(SubscriptionEntitlementStatus.PENDING_VERIFICATION, unverifiedActive.status)

        // Expired timestamp must automatically downgrade ACTIVE -> EXPIRED
        val nowMs = 1_800_000_000_000L
        val expiredSnapshot = PremiumEntitlementSnapshot(
            firebaseUid = testUser.uid,
            status = SubscriptionEntitlementStatus.ACTIVE,
            activePlan = PremiumPlanType.MONTHLY,
            activatedAtEpochMs = nowMs - 31L * 86_400_000L,
            currentPeriodEndEpochMs = nowMs - 60_000L,
            verifiedByServer = true
        )
        assertFalse(expiredSnapshot.isPremiumUnlocked(nowMs))
        assertEquals(
            SubscriptionEntitlementStatus.EXPIRED,
            expiredSnapshot.normalizedForCurrentTime(nowMs).status
        )

        // Early renewal MUST extend existing expiry instead of resetting from now
        val activeExpiry = nowMs + 10L * 86_400_000L
        val activeSnapshot = PremiumEntitlementSnapshot(
            firebaseUid = testUser.uid,
            status = SubscriptionEntitlementStatus.ACTIVE,
            activePlan = PremiumPlanType.MONTHLY,
            activatedAtEpochMs = nowMs - 20L * 86_400_000L,
            currentPeriodEndEpochMs = activeExpiry,
            verifiedByServer = true
        )
        assertEquals(
            activeExpiry + PremiumPlanType.MONTHLY.validityDurationMs,
            activeSnapshot.projectedExpiryAfterRenewal(PremiumPlanType.MONTHLY, nowMs)
        )
        assertEquals(
            activeExpiry + PremiumPlanType.YEARLY.validityDurationMs,
            activeSnapshot.projectedExpiryAfterRenewal(PremiumPlanType.YEARLY, nowMs)
        )
    }

    @Test
    fun premiumViewModel_launchesExactLinks_neverUnlocksOnReturn_verifiesViaBackend_andSupportsEarlyRenewalAndExpiry() = runBlocking {
        var backendStatusJson = """{"uid":"${testUser.uid}","verified":false,"status":"free","auto_renew":false}"""
        val capturedInitiateBodies = mutableListOf<String>()
        val capturedVerifyBodies = mutableListOf<String>()
        val nowMs = System.currentTimeMillis()
        val firstActivatedMs = nowMs
        val firstExpiryMs = nowMs + PremiumPlanType.MONTHLY.validityDurationMs
        val extendedExpiryMs = firstExpiryMs + PremiumPlanType.YEARLY.validityDurationMs

        val mockClient = buildMockApiClient { path, body ->
            when (path) {
                "/health" -> 200 to """{"ok":true}"""
                "/api/auth/verify" -> 200 to """{"ok":true,"uid":"${testUser.uid}"}"""
                "/api/subscriptions/plans" -> 200 to """{"plans":{"monthly":{"amount":9900,"currency":"INR","validity_days":30},"yearly":{"amount":99900,"currency":"INR","validity_days":365}}}"""
                "/api/subscriptions/status" -> 200 to backendStatusJson
                "/api/payment-links/initiate" -> {
                    capturedInitiateBodies.add(body)
                    val plan = JSONObject(body).getString("plan")
                    val link = if (plan == "yearly") {
                        PremiumBillingConfig.YEARLY_PAYMENT_LINK_URL
                    } else {
                        PremiumBillingConfig.MONTHLY_PAYMENT_LINK_URL
                    }
                    200 to """{"intent_id":"int_live_101","plan":"$plan","payment_link_url":"$link"}"""
                }
                "/api/payment-links/verify" -> {
                    capturedVerifyBodies.add(body)
                    val req = JSONObject(body)
                    when (req.getString("payment_id")) {
                        "pay_MonthlyValid01" -> {
                            backendStatusJson = """{"uid":"${testUser.uid}","verified":true,"status":"active","plan":"monthly","activated_at":$firstActivatedMs,"expires_at":$firstExpiryMs,"last_payment_id":"pay_MonthlyValid01","auto_renew":false}"""
                            200 to """{"uid":"${testUser.uid}","verified":true,"status":"active","plan":"monthly","activated_at":$firstActivatedMs,"expires_at":$firstExpiryMs,"last_payment_id":"pay_MonthlyValid01","auto_renew":false,"duplicate_ignored":false,"extended_from_existing_expiry":false}"""
                        }
                        "pay_YearlyEarly02" -> {
                            backendStatusJson = """{"uid":"${testUser.uid}","verified":true,"status":"active","plan":"yearly","activated_at":$firstActivatedMs,"expires_at":$extendedExpiryMs,"last_payment_id":"pay_YearlyEarly02","auto_renew":false}"""
                            200 to """{"uid":"${testUser.uid}","verified":true,"status":"active","plan":"yearly","activated_at":$firstActivatedMs,"expires_at":$extendedExpiryMs,"last_payment_id":"pay_YearlyEarly02","auto_renew":false,"duplicate_ignored":false,"extended_from_existing_expiry":true}"""
                        }
                        else -> 403 to """{"error":"Payment verification failed."}"""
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
            networkCheck = { true }
        )

        // 1. Selecting Subscribe Monthly opens confirmation dialog — NEVER opens link immediately
        vm.requestSubscribeConfirmation(PremiumPlanType.MONTHLY, testUser)
        assertEquals(PremiumPlanType.MONTHLY, vm.uiState.value.pendingConfirmationPlan)
        assertNull(vm.uiState.value.pendingPaymentLinkLaunch)

        // 2. Confirming initiates on backend and emits exact Monthly Razorpay Payment Link
        vm.confirmAndOpenPaymentLink(testUser)
        waitUntil { vm.uiState.value.pendingPaymentLinkLaunch != null }

        assertEquals(1, capturedInitiateBodies.size)
        assertEquals("monthly", JSONObject(capturedInitiateBodies.first()).getString("plan"))
        assertEquals(PremiumBillingConfig.MONTHLY_PAYMENT_LINK_URL, vm.uiState.value.pendingPaymentLinkLaunch?.paymentLinkUrl)
        assertEquals(PremiumPlanType.MONTHLY, vm.uiState.value.awaitingReturnVerificationPlan)
        vm.consumePendingPaymentLinkLaunch()

        // 3. CRITICAL: Returning from the Razorpay Payment Link page MUST NOT activate Premium!
        vm.onReturnedFromPaymentLink(testUser)
        waitUntil { !vm.uiState.value.isRefreshingStatus }
        assertFalse("Returning from payment page must NEVER unlock Premium locally", vm.uiState.value.isPremiumActive)
        assertEquals(SubscriptionEntitlementStatus.FREE, vm.uiState.value.entitlement.status)

        // 4. Server-verified Monthly payment unlocks Premium with 30-day expiry & manual renewal
        vm.verifyPaymentIdOnServer("pay_MonthlyValid01", testUser)
        waitUntil { !vm.uiState.value.isVerifyingPayment && vm.uiState.value.isPremiumActive }

        assertTrue(vm.uiState.value.isPremiumActive)
        assertEquals(PremiumPlanType.MONTHLY, vm.uiState.value.entitlement.activePlan)
        assertEquals(firstActivatedMs, vm.uiState.value.entitlement.activatedAtEpochMs)
        assertEquals(firstExpiryMs, vm.uiState.value.entitlement.currentPeriodEndEpochMs)
        assertFalse(vm.uiState.value.entitlement.autoRenewEnabled)

        // 5. Active Premium user can manually renew early with Yearly link & extend existing expiry
        vm.requestSubscribeConfirmation(PremiumPlanType.YEARLY, testUser)
        assertEquals(PremiumPlanType.YEARLY, vm.uiState.value.pendingConfirmationPlan)
        vm.confirmAndOpenPaymentLink(testUser)
        waitUntil { vm.uiState.value.pendingPaymentLinkLaunch != null }
        assertEquals(PremiumBillingConfig.YEARLY_PAYMENT_LINK_URL, vm.uiState.value.pendingPaymentLinkLaunch?.paymentLinkUrl)
        vm.consumePendingPaymentLinkLaunch()

        vm.verifyPaymentIdOnServer("pay_YearlyEarly02", testUser)
        waitUntil { !vm.uiState.value.isVerifyingPayment && vm.uiState.value.entitlement.currentPeriodEndEpochMs == extendedExpiryMs }
        assertEquals(extendedExpiryMs, vm.uiState.value.entitlement.currentPeriodEndEpochMs)
        assertEquals(PremiumPlanType.YEARLY, vm.uiState.value.entitlement.activePlan)

        // 6. Signing out immediately revokes cached Premium access back to Free locked state
        vm.syncForUser(null)
        assertFalse(vm.uiState.value.isPremiumActive)
        assertEquals(SubscriptionEntitlementStatus.FREE, vm.uiState.value.entitlement.status)
    }

    @Test
    fun veyraPremiumScreen_rendersEggzyPaywall_defaultsMonthly_updatesDynamicCta_andSwitchesDarkAndLightThemes() {
        val selectedPlanState = androidx.compose.runtime.mutableStateOf(PremiumUiState().selectedPlan)
        val themeModeState = androidx.compose.runtime.mutableStateOf(com.example.settings.ThemeMode.DARK)
        val requestedPlans = mutableListOf<PremiumPlanType>()
        var restoreCount = 0
        var openVerifyCount = 0

        // Default selection MUST be Monthly Premium
        assertEquals(PremiumPlanType.MONTHLY, selectedPlanState.value)

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = themeModeState.value) {
                VeyraPremiumScreen(
                    uiState = PremiumUiState(
                        selectedPlan = selectedPlanState.value,
                        highlightedFeature = PremiumFeature.PRIVATE_STORAGE
                    ),
                    signedInUser = testUser,
                    themeMode = themeModeState.value,
                    onThemeModeChange = { themeModeState.value = it },
                    onBack = {},
                    onSelectPlan = { selectedPlanState.value = it },
                    onRequestSubscribe = { requestedPlans.add(it) },
                    onConfirmLivePaymentLink = {},
                    onDismissSubscribeConfirmation = {},
                    onCheckOrRestoreStatus = { restoreCount++ },
                    onOpenVerifyPaymentId = { openVerifyCount++ },
                    onDismissVerifyPaymentId = {},
                    onSubmitVerifyPaymentId = {},
                    onOpenSignIn = {},
                    onClearNotice = {}
                )
            }
        }

        // Top controls, crown branding, GO PREMIUM heading, and dark theme active
        composeRule.onNodeWithTag("veyra_premium_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_bg_dark").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_back_button").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_restore_button").assertIsDisplayed().performClick()
        assertEquals(1, restoreCount)
        composeRule.onNodeWithTag("premium_crown_branding").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_heading_go_premium").assertIsDisplayed()
        composeRule.onNodeWithText("GO PREMIUM").assertIsDisplayed()

        // All 6 real implemented VEYRA Premium benefits
        listOf(
            "Ghost Mode Pro",
            "Permanent AES-256 Encrypted Private Storage",
            "Private DNS & Ad Blocker",
            "Advanced Privacy Protection",
            "Pro Customization",
            "Premium Browser Experience"
        ).forEach { featureText ->
            composeRule.onNodeWithText(featureText).assertIsDisplayed()
        }

        // Default selection is Monthly -> blue checkmark on Monthly, CTA says "Subscribe Monthly"
        composeRule.onNodeWithTag("plan_card_monthly").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("plan_card_monthly_selected_check", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("premium_best_value_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("premium_subscribe_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Subscribe Monthly").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_subscribe_button").performClick()

        // Switch to Yearly -> blue checkmark moves to Yearly, CTA updates to "Subscribe Yearly"
        composeRule.onNodeWithTag("plan_card_yearly").performScrollTo().performClick()
        assertEquals(PremiumPlanType.YEARLY, selectedPlanState.value)
        composeRule.onNodeWithTag("plan_card_yearly_selected_check", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Subscribe Yearly").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_subscribe_button").performScrollTo().performClick()

        assertEquals(listOf(PremiumPlanType.MONTHLY, PremiumPlanType.YEARLY), requestedPlans)

        // Verify Payment ID secondary action + bottom terms
        composeRule.onNodeWithTag("premium_verify_payment_id_button").performScrollTo().performClick()
        assertEquals(1, openVerifyCount)
        composeRule.onNodeWithTag("premium_subscription_terms").performScrollTo().assertIsDisplayed()

        // Switch Dark -> Light theme via theme toggle button and verify full screen switches
        composeRule.onNodeWithTag("premium_theme_toggle_button").performClick()
        assertEquals(com.example.settings.ThemeMode.LIGHT, themeModeState.value)
        composeRule.onNodeWithTag("premium_bg_light").assertIsDisplayed()

        // Switch Light -> Dark theme
        composeRule.onNodeWithTag("premium_theme_toggle_button").performClick()
        assertEquals(com.example.settings.ThemeMode.DARK, themeModeState.value)
        composeRule.onNodeWithTag("premium_bg_dark").assertIsDisplayed()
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
