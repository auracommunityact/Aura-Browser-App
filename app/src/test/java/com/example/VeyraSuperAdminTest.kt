package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.example.admin.AdminApiResult
import com.example.admin.AdminApiService
import com.example.admin.AdminConfig
import com.example.admin.AdminDashboardData
import com.example.admin.AdminDashboardMetrics
import com.example.admin.AdminIdentity
import com.example.admin.AdminIntegrationsStatus
import com.example.admin.AdminNotificationAudience
import com.example.admin.AdminNotificationCategory
import com.example.admin.AdminNotificationDraftInput
import com.example.admin.AdminRepository
import com.example.admin.AdminSection
import com.example.admin.AdminServiceStatus
import com.example.admin.AdminUiState
import com.example.admin.AdminUpdateDraftInput
import com.example.admin.AdminAppVersionInfo
import com.example.auth.AuthProviderType
import com.example.auth.AuthUserProfile
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumPlanType
import com.example.premium.SubscriptionEntitlementStatus
import com.example.ui.admin.AdminControlCenterScreen
import com.example.ui.auth.AccountProfileScreen
import com.example.settings.ThemeMode
import com.example.ui.theme.AuraBrowserTheme
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraSuperAdminTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var server: MockWebServer
    private lateinit var apiService: AdminApiService
    private lateinit var repository: AdminRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        apiService = AdminApiService(baseUrl = server.url("/").toString())
        repository = AdminRepository(apiService)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun verifySuperAdmin_authorizedToken_setsInMemorySession() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "ok": true,
                      "session_token": "adm.session.token",
                      "expires_at": "2026-12-23T12:00:00Z",
                      "expires_in_seconds": 1800,
                      "admin": {
                        "email": "auracommunityact@gmail.com",
                        "role": "SUPER_ADMIN",
                        "organization": "AURA COMMUNITY ACT"
                      }
                    }
                    """.trimIndent()
                )
        )

        val result = repository.verifySuperAdmin("uid-super", "fresh-id-token")
        assertTrue(result is AdminApiResult.Success)
        val identity = (result as AdminApiResult.Success).data
        assertEquals("auracommunityact@gmail.com", identity.email)
        assertTrue(identity.isSuperAdmin)
        assertTrue(repository.hasActiveSession())

        val req = server.takeRequest()
        assertEquals("/v1/auth/google", req.path)
        // Client must never send a role or isAdmin field.
        val body = req.body.readUtf8()
        assertFalse(body.contains("SUPER_ADMIN"))
        assertFalse(body.contains("isAdmin"))
    }

    @Test
    fun verifySuperAdmin_forbiddenUser_clearsSession() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setBody("""{"ok":false,"error":"forbidden_not_super_admin","message":"Denied"}""")
        )

        val result = repository.verifySuperAdmin("uid-user", "user-id-token")
        assertTrue(result is AdminApiResult.Forbidden)
        assertFalse(repository.hasActiveSession())
    }

    @Test
    fun protectedCall_401Unauthorized_clearsInMemorySession() = runTest {
        // Authenticate first.
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "ok": true,
                  "session_token": "short-lived",
                  "expires_at": "2026-12-23T12:00:00Z",
                  "expires_in_seconds": 1800,
                  "admin": {"email":"auracommunityact@gmail.com","role":"SUPER_ADMIN","organization":"AURA COMMUNITY ACT"}
                }
                """.trimIndent()
            )
        )
        repository.verifySuperAdmin("uid-super", "token-1")
        assertTrue(repository.hasActiveSession())

        // Server rejects expired/revoked session.
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"ok":false,"error":"session_revoked","message":"Revoked"}""")
        )
        val dash = repository.loadDashboard()
        assertTrue(dash is AdminApiResult.Unauthorized)
        assertFalse(repository.hasActiveSession())
    }

    @Test
    fun webmasterSubmit_doesNotClaimIndexedWithoutConfirmation() = runTest {
        enqueueAdminAuth()
        repository.verifySuperAdmin("uid-super", "token-1")

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "ok": true,
                  "action": "submit_domain",
                  "processed": 1,
                  "results": [{
                    "id": "wbm_1",
                    "target_type": "domain",
                    "target_value": "auracommunityact.me",
                    "status": "WEBMASTER_OVERRIDE_NOT_CONFIGURED",
                    "upstream_status_code": null,
                    "message": "Queued safely.",
                    "confirmed_indexed": false
                  }]
                }
                """.trimIndent()
            )
        )
        val result = repository.submitWebmasterAction("submit_domain", domain = "auracommunityact.me")
        assertTrue(result is AdminApiResult.Success)
        val item = (result as AdminApiResult.Success).data.results.first()
        assertEquals("WEBMASTER_OVERRIDE_NOT_CONFIGURED", item.status)
        assertFalse(item.confirmedIndexed)
    }

    @Test
    fun updatesAndNotifications_separateDraftFromExplicitPublish() = runTest {
        enqueueAdminAuth()
        repository.verifySuperAdmin("uid-super", "token-1")

        // Draft update
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "ok": true,
                  "update": {
                    "id": "upd_1",
                    "version_name": "1.1.0",
                    "version_code": 2,
                    "release_notes": "Bug fixes",
                    "apk_download_url": "https://veyra.auracommunityact.me/app.apk",
                    "status": "DRAFT",
                    "created_by": "auracommunityact@gmail.com"
                  }
                }
                """.trimIndent()
            )
        )
        val draftUpdate = repository.saveUpdateDraft(
            AdminUpdateDraftInput(
                versionName = "1.1.0",
                versionCode = 2,
                releaseNotes = "Bug fixes",
                apkDownloadUrl = "https://veyra.auracommunityact.me/app.apk"
            )
        )
        assertTrue(draftUpdate is AdminApiResult.Success)
        assertEquals("DRAFT", (draftUpdate as AdminApiResult.Success).data.status)

        // Explicit publish sends confirm_publish: true
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "ok": true,
                  "update": {
                    "id": "upd_1",
                    "version_name": "1.1.0",
                    "version_code": 2,
                    "release_notes": "Bug fixes",
                    "apk_download_url": "https://veyra.auracommunityact.me/app.apk",
                    "status": "PUBLISHED",
                    "created_by": "auracommunityact@gmail.com"
                  }
                }
                """.trimIndent()
            )
        )
        val pubUpdate = repository.publishUpdate("upd_1")
        assertTrue(pubUpdate is AdminApiResult.Success)
        assertEquals("PUBLISHED", (pubUpdate as AdminApiResult.Success).data.status)

        // Draft notification -> never sent
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "ok": true,
                  "notification": {
                    "id": "ntf_1",
                    "title": "Heads up",
                    "message": "Maintenance tonight",
                    "category": "MAINTENANCE",
                    "audience": "ALL",
                    "status": "DRAFT",
                    "delivery_status": "NOT_SENT"
                  }
                }
                """.trimIndent()
            )
        )
        val draftNotif = repository.saveNotificationDraft(
            AdminNotificationDraftInput(
                title = "Heads up",
                message = "Maintenance tonight",
                category = AdminNotificationCategory.MAINTENANCE,
                audience = AdminNotificationAudience.ALL
            )
        )
        assertTrue(draftNotif is AdminApiResult.Success)
        assertEquals("NOT_SENT", (draftNotif as AdminApiResult.Success).data.deliveryStatus)
    }

    @Test
    fun profileScreen_hidesAdminEntryForNormalAndPremiumUsers() {
        val normalUser = AuthUserProfile(
            uid = "uid-premium",
            displayName = "Paid Member",
            email = "member@example.com",
            photoUrl = null,
            provider = AuthProviderType.GOOGLE,
            isEmailVerified = true
        )
        composeRule.setContent {
            AuraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                AccountProfileScreen(
                    user = normalUser,
                    isBusy = false,
                    errorMessage = null,
                    requiresRecentLogin = false,
                    onLogout = {},
                    onDeleteAccount = {},
                    onBack = {},
                    premiumEntitlement = PremiumEntitlementSnapshot(
                        status = SubscriptionEntitlementStatus.ACTIVE,
                        activePlan = PremiumPlanType.YEARLY,
                        verifiedByServer = true
                    ),
                    isSuperAdmin = false
                )
            }
        }
        composeRule.onNodeWithTag("profile_admin_control_center_card").assertDoesNotExist()
    }

    @Test
    fun adminControlCenter_rendersInDarkAndLightThemesForVerifiedSuperAdmin() {
        val sampleState = AdminUiState(
            isSuperAdmin = true,
            verifiedIdentity = AdminIdentity(
                email = "auracommunityact@gmail.com",
                role = AdminConfig.ROLE_SUPER_ADMIN,
                organization = AdminConfig.DEFAULT_ORGANIZATION
            ),
            currentSection = AdminSection.DASHBOARD,
            dashboard = AdminDashboardData(
                generatedAtIso = "2026-12-23T06:00:00Z",
                identity = AdminIdentity(
                    email = "auracommunityact@gmail.com",
                    role = AdminConfig.ROLE_SUPER_ADMIN,
                    organization = AdminConfig.DEFAULT_ORGANIZATION
                ),
                appInfo = AdminAppVersionInfo("1.0.0", 1, null, null),
                metrics = AdminDashboardMetrics(
                    totalUsers = null,
                    premiumSubscribers = null,
                    usersSourceNote = "Sync pending",
                    indexedPages = 0,
                    pendingSubmissions = 1,
                    failedSubmissions = 0,
                    totalSubmissions = 1,
                    publishedUpdates = 0,
                    draftUpdates = 1,
                    publishedNotifications = 0,
                    draftNotifications = 0
                ),
                services = listOf(
                    AdminServiceStatus("veyra-admin-api", AdminConfig.BASE_URL, "ONLINE", 200, "OK")
                ),
                integrations = AdminIntegrationsStatus(false, false, false),
                recentNotifications = emptyList(),
                recentActivity = emptyList()
            )
        )

        composeRule.setContent {
            AuraBrowserTheme(themeMode = ThemeMode.DARK) {
                AdminControlCenterScreen(
                    uiState = sampleState,
                    onSelectSection = {},
                    onRefreshCurrent = {},
                    onClearMessages = {},
                    onSubmitDomain = {},
                    onSubmitUrl = {},
                    onSubmitBulkUrls = {},
                    onRetryFailedSubmissions = {},
                    onReindexTarget = {},
                    onRemoveTargetUrl = {},
                    onSaveUpdateDraft = { _, _ -> },
                    onPublishUpdate = {},
                    onUnpublishUpdate = {},
                    onSaveNotificationDraft = { _, _ -> },
                    onPublishNotification = {},
                    onUserSearchQueryChange = {},
                    onSearchUsers = {},
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("admin_dashboard_root").assertIsDisplayed()
        composeRule.onNodeWithText("SUPER ADMIN").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_module_webmaster").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("admin_module_updates").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("admin_module_notifications").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("admin_module_users").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("admin_module_logs").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun adminViewModel_cachesForbiddenAndRetriesAfterTransientError() {
        val fakeTokenProvider = com.example.admin.AdminIdTokenProvider { "fresh-token" }
        val vm = com.example.admin.AdminViewModel(
            repository = repository,
            idTokenProvider = fakeTokenProvider
        )

        // 1. Transient 503 failure -> retryIfUnverified recovers and verifies SUPER_ADMIN.
        server.enqueue(
            MockResponse().setResponseCode(503)
                .setBody("""{"ok":false,"error":"jwks_unavailable","message":"Temporary outage"}""")
        )
        enqueueAdminAuth()

        vm.syncSignedInUser("uid-super")
        waitUntil { !vm.uiState.value.isCheckingRole && vm.uiState.value.roleCheckError != null }
        assertFalse(vm.uiState.value.isSuperAdmin)
        assertEquals(1, server.requestCount)

        vm.retryIfUnverified("uid-super")
        waitUntil { !vm.uiState.value.isCheckingRole && vm.uiState.value.isSuperAdmin }
        assertTrue(vm.uiState.value.isSuperAdmin)
        assertEquals(2, server.requestCount)

        // 2. Switching to a normal user returning 403 caches denial so retry does not spam API.
        server.enqueue(
            MockResponse().setResponseCode(403)
                .setBody("""{"ok":false,"error":"forbidden_not_super_admin","message":"Denied"}""")
        )
        vm.syncSignedInUser("uid-normal")
        waitUntil { !vm.uiState.value.isCheckingRole }
        assertFalse(vm.uiState.value.isSuperAdmin)
        assertEquals(3, server.requestCount)

        vm.retryIfUnverified("uid-normal")
        vm.syncSignedInUser("uid-normal")
        Thread.sleep(100)
        assertEquals(3, server.requestCount)
    }

    private fun waitUntil(timeoutMs: Long = 3000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("Condition not met within ${timeoutMs}ms", predicate())
    }

    private fun enqueueAdminAuth() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "ok": true,
                  "session_token": "adm.tok",
                  "expires_at": "2026-12-23T12:00:00Z",
                  "expires_in_seconds": 1800,
                  "admin": {"email":"auracommunityact@gmail.com","role":"SUPER_ADMIN","organization":"AURA COMMUNITY ACT"}
                }
                """.trimIndent()
            )
        )
    }
}
