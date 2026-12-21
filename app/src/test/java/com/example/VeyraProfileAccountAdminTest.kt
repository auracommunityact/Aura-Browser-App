package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.auth.AuthProviderType
import com.example.auth.AuthSessionState
import com.example.auth.AuthUserProfile
import com.example.auth.DeviceAccountRegistry
import com.example.search.SearchEngineType
import com.example.settings.BrowserPreferences
import com.example.settings.ThemeMode
import com.example.ui.home.HomeScreen
import com.example.ui.theme.VeyraBrowserTheme
import com.example.veyrasearch.model.AccountAdminUiState
import com.example.veyrasearch.model.AdminApiKeyMetadata
import com.example.veyrasearch.model.AdminDashboardMetrics
import com.example.veyrasearch.model.AdminDeveloperRecord
import com.example.veyrasearch.model.AdminUserRecord
import com.example.veyrasearch.model.DeveloperAccountProfile
import com.example.veyrasearch.model.VeyraAccountInfo
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.model.VeyraUserRole
import com.example.veyrasearch.ui.VeyraProfileTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class VeyraProfileAccountAdminTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val normalUser = AuthUserProfile(
        uid = "user_normal_1",
        displayName = "Aarav Verma",
        email = "admin@example.com", // Email alone must NEVER grant admin access
        provider = AuthProviderType.GOOGLE,
        isEmailVerified = true,
        photoUrl = null
    )

    private val normalServerAccount = VeyraAccountInfo(
        uid = normalUser.uid,
        email = normalUser.email,
        displayName = normalUser.displayName,
        emailVerified = true,
        role = VeyraUserRole.NORMAL_USER,
        permissions = emptySet(),
        status = "ACTIVE"
    )

    private val adminUser = AuthUserProfile(
        uid = "user_admin_1",
        displayName = "AURA Super Admin",
        email = "ops@auracommunityact.me",
        provider = AuthProviderType.GOOGLE,
        isEmailVerified = true,
        photoUrl = null
    )

    private val adminServerAccount = VeyraAccountInfo(
        uid = adminUser.uid,
        email = adminUser.email,
        displayName = adminUser.displayName,
        emailVerified = true,
        role = VeyraUserRole.SUPER_ADMIN,
        permissions = setOf(
            "admin.dashboard.view",
            "users.view",
            "users.manage_status",
            "developers.view",
            "developers.manage",
            "api_keys.view",
            "api_keys.revoke",
            "audit_logs.view"
        ),
        status = "ACTIVE"
    )

    @Test(timeout = 20_000L)
    fun homeScreen_doesNotRenderTopBarProfileIcon() {
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                HomeScreen(
                    preferences = BrowserPreferences(searchEngine = SearchEngineType.VEYRA),
                    isPrivate = false,
                    tabCount = 1,
                    recentHistory = emptyList(),
                    bookmarks = emptyList(),
                    unreadNotificationCount = 0,
                    accountTitle = "Aarav Verma",
                    accountInitials = "AV",
                    onSearchSubmit = { true },
                    onVoiceSearchClick = {},
                    onOpenUrl = {},
                    onNewTab = {},
                    onOpenTabs = {},
                    onOpenLibrary = {},
                    onOpenNotificationCenter = {},
                    onOpenWebsitePermissions = {},
                    onOpenSettings = {},
                    onOpenVeyraSection = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_account_button").assertDoesNotExist()
        composeRule.onNodeWithTag("home_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("home_unified_nav_profile").assertIsDisplayed()
    }

    @Test(timeout = 20_000L)
    fun profileTab_signedOut_showsGoogleSignInAndHidesAdminCenter() {
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraProfileTab(
                    uiState = VeyraSearchUiState(),
                    authSessionState = AuthSessionState.Unauthenticated,
                    isAuthBusy = false,
                    authError = null,
                    isDesktopLayout = false,
                    onContinueWithGoogle = {},
                    onOpenEmailLogin = {},
                    onOpenSignup = {},
                    onOpenAccountSettings = {},
                    onSignOut = {},
                    onToggleSaveSearchHistory = {},
                    onRunSearch = { _, _ -> },
                    onRemoveRecentSearch = {},
                    onClearRecentSearches = {},
                    onRemoveSavedSearch = {},
                    onOpenWebmaster = {},
                    onRequestApiKey = {},
                    onDismissDevPortalNotice = {}
                )
            }
        }

        composeRule.onNodeWithTag("veyra_search_profile_tab").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_profile_google_signin_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_admin_control_center_card").assertDoesNotExist()
    }

    @Test(timeout = 25_000L)
    fun profileTab_normalUser_evenWithAdminEmail_hidesAdminCenterAndSupportsDeveloperAccountFlow() {
        var openedWebmaster = false
        var submittedDevName: String? = null

        val uiState = VeyraSearchUiState(
            accountAdmin = AccountAdminUiState(
                accountInfo = normalServerAccount,
                hasLoadedAccount = true
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraProfileTab(
                    uiState = uiState,
                    authSessionState = AuthSessionState.Authenticated(normalUser),
                    isAuthBusy = false,
                    authError = null,
                    isDesktopLayout = false,
                    onContinueWithGoogle = {},
                    onOpenEmailLogin = {},
                    onOpenSignup = {},
                    onOpenAccountSettings = {},
                    onSignOut = {},
                    onToggleSaveSearchHistory = {},
                    onRunSearch = { _, _ -> },
                    onRemoveRecentSearch = {},
                    onClearRecentSearches = {},
                    onRemoveSavedSearch = {},
                    onOpenWebmaster = { openedWebmaster = true },
                    onRequestApiKey = {},
                    onDismissDevPortalNotice = {},
                    onCreateDeveloperAccount = { submittedDevName = it }
                )
            }
        }

        composeRule.onAllNodesWithText("Aarav Verma")[0].assertIsDisplayed()
        composeRule.onNodeWithText("Verified").assertIsDisplayed()

        // Admin Control Center must NEVER appear for a normal user even with admin@ email
        composeRule.onNodeWithTag("veyra_admin_control_center_card").assertDoesNotExist()

        // Developer Center -> Webmaster action works
        composeRule.onNodeWithTag("veyra_search_profile_tab")
            .performScrollToNode(hasTestTag("veyra_profile_webmaster_access_card"))
        composeRule.onNodeWithText("OPEN WEBMASTER").performClick()
        assertTrue(openedWebmaster)

        // Separate Developer Account registration flow
        composeRule.onNodeWithTag("veyra_search_profile_tab")
            .performScrollToNode(hasTestTag("veyra_developer_account_card"))
        composeRule.onNodeWithTag("veyra_dev_account_name_input").performTextInput(" Studio")
        composeRule.onNodeWithTag("veyra_create_developer_account_btn").performClick()
        assertTrue(!submittedDevName.isNullOrBlank())
    }

    @Test(timeout = 25_000L)
    @Config(sdk = [34], qualifiers = "w1280dp-h900dp")
    fun profileTab_serverVerifiedAdmin_showsAdminControlCenterAndMaskedApiKeys() {
        val uiState = VeyraSearchUiState(
            accountAdmin = AccountAdminUiState(
                accountInfo = adminServerAccount,
                hasLoadedAccount = true,
                developerAccount = DeveloperAccountProfile(
                    developerId = "dev_001",
                    ownerUid = adminUser.uid,
                    developerName = "AURA Labs",
                    developerEmail = adminUser.email,
                    verificationStatus = "VERIFIED",
                    status = "ACTIVE",
                    registeredAppsCount = 2,
                    activeApiKeysCount = 1
                ),
                adminMetrics = AdminDashboardMetrics(
                    totalUsers = 42,
                    activeUsers = 40,
                    suspendedAccounts = 2,
                    registeredDevelopers = 6,
                    activeDevelopers = 5,
                    registeredApplications = 9,
                    activeApiKeys = 4,
                    systemStatus = "operational"
                ),
                adminUsers = listOf(
                    AdminUserRecord(
                        uid = "u_10",
                        email = "member@example.com",
                        displayName = "Member One",
                        role = VeyraUserRole.NORMAL_USER,
                        status = "ACTIVE",
                        emailVerified = true
                    )
                ),
                adminDevelopers = listOf(
                    AdminDeveloperRecord(
                        developerId = "dev_001",
                        ownerUid = adminUser.uid,
                        developerName = "AURA Labs",
                        developerEmail = adminUser.email,
                        verificationStatus = "VERIFIED",
                        status = "ACTIVE",
                        registeredAppsCount = 2,
                        activeApiKeysCount = 1
                    )
                ),
                adminApiKeys = listOf(
                    AdminApiKeyMetadata(
                        keyId = "k_1",
                        ownerUid = adminUser.uid,
                        label = "Prod Search Key",
                        keyPrefix = "vy_live_ab12",
                        status = "ACTIVE"
                    )
                )
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                VeyraProfileTab(
                    uiState = uiState,
                    authSessionState = AuthSessionState.Authenticated(adminUser),
                    isAuthBusy = false,
                    authError = null,
                    isDesktopLayout = true,
                    onContinueWithGoogle = {},
                    onOpenEmailLogin = {},
                    onOpenSignup = {},
                    onOpenAccountSettings = {},
                    onSignOut = {},
                    onToggleSaveSearchHistory = {},
                    onRunSearch = { _, _ -> },
                    onRemoveRecentSearch = {},
                    onClearRecentSearches = {},
                    onRemoveSavedSearch = {},
                    onOpenWebmaster = {},
                    onRequestApiKey = {},
                    onDismissDevPortalNotice = {}
                )
            }
        }

        composeRule.onNodeWithTag("veyra_search_profile_tab")
            .performScrollToNode(hasTestTag("veyra_admin_control_center_card"))
        composeRule.onNodeWithTag("veyra_admin_control_center_card").assertIsDisplayed()
        composeRule.onNodeWithText("Admin Control Center").assertIsDisplayed()
        composeRule.onNodeWithText("42").assertIsDisplayed()

        // Switch to API Keys view and verify only masked prefix is displayed
        composeRule.onNodeWithText("API Keys").performClick()
        composeRule.onNodeWithText("Prod Search Key").assertIsDisplayed()
        composeRule.onNodeWithText("Prefix: vy_live_ab12•••", substring = true).assertIsDisplayed()
    }

    @Test
    fun deviceAccountRegistry_storesDisplayMetadataAndRemovesOnlyLocalEntry() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val registry = DeviceAccountRegistry(context)
        val first = AuthUserProfile(
            uid = "acc_1",
            displayName = "First User",
            email = "first@example.com",
            provider = AuthProviderType.GOOGLE,
            isEmailVerified = true
        )
        val second = AuthUserProfile(
            uid = "acc_2",
            displayName = "Second User",
            email = "second@example.com",
            provider = AuthProviderType.EMAIL_PASSWORD,
            isEmailVerified = false
        )

        registry.recordAuthenticatedAccount(first)
        val afterSecond = registry.recordAuthenticatedAccount(second)
        assertEquals(2, afterSecond.size)
        assertTrue(afterSecond.any { it.uid == "acc_1" })
        assertTrue(afterSecond.any { it.uid == "acc_2" })

        val afterRemove = registry.removeAccountFromDevice("acc_1")
        assertEquals(1, afterRemove.size)
        assertFalse(afterRemove.any { it.uid == "acc_1" })
        assertEquals("acc_2", afterRemove.first().uid)
    }
}
