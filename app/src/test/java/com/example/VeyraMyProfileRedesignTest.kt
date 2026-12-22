package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.auth.AuthProviderType
import com.example.auth.AuthSessionState
import com.example.auth.AuthUserProfile
import com.example.homepage.discover.DiscoverCategory
import com.example.homepage.discover.DiscoverLanguage
import com.example.homepage.discover.DiscoverUiState
import com.example.settings.ThemeMode
import com.example.ui.theme.VeyraBrowserTheme
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.ui.VeyraProfileTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class VeyraMyProfileRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val signedInUser = AuthUserProfile(
        uid = "uid_real_user",
        displayName = "Riya Sharma",
        email = "riya.sharma@example.org",
        provider = AuthProviderType.GOOGLE,
        isEmailVerified = true
    )

    @Test(timeout = 25_000L)
    fun myProfile_lightTheme_rendersHeaderDetailsMenuAndDynamicVersion() {
        var backClicked = false
        var settingsClicked = false
        var favsClicked = false
        var downloadsClicked = false
        var displayClicked = false
        var subscriptionClicked = false

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraProfileTab(
                    uiState = VeyraSearchUiState(),
                    authSessionState = AuthSessionState.Authenticated(signedInUser),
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
                    onDismissDevPortalNotice = {},
                    onBack = { backClicked = true },
                    onOpenAppSettings = { settingsClicked = true },
                    onOpenFavourites = { favsClicked = true },
                    onOpenDownloads = { downloadsClicked = true },
                    onOpenDisplaySettings = { displayClicked = true },
                    onOpenSubscription = { subscriptionClicked = true },
                    subscriptionStatusLabel = "Free"
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("my_profile_top_header").assertIsDisplayed()
        composeRule.onNodeWithText("My Profile").assertIsDisplayed()
        composeRule.onNodeWithTag("my_profile_display_name").assertIsDisplayed()
        composeRule.onNodeWithText("Riya Sharma").assertIsDisplayed()
        composeRule.onNodeWithText("riya.sharma@example.org").assertIsDisplayed()
        composeRule.onNodeWithTag("my_profile_avatar").assertIsDisplayed()
        composeRule.onNodeWithTag("my_profile_camera_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("my_profile_edit_btn").assertIsDisplayed()

        composeRule.onNodeWithTag("my_profile_back_btn").performClick()
        composeRule.onNodeWithTag("my_profile_settings_btn").performClick()
        composeRule.onNodeWithTag("my_profile_row_favourites").performClick()
        composeRule.onNodeWithTag("my_profile_row_downloads").performClick()
        composeRule.onNodeWithTag("my_profile_row_display").performClick()
        composeRule.onNodeWithTag("my_profile_row_subscription").performClick()

        assertTrue(backClicked)
        assertTrue(settingsClicked)
        assertTrue(favsClicked)
        assertTrue(downloadsClicked)
        assertTrue(displayClicked)
        assertTrue(subscriptionClicked)

        // Scroll to bottom footer and confirm dynamic versionName from BuildConfig
        composeRule.onNodeWithTag("veyra_search_profile_tab")
            .performScrollToNode(hasTestTag("my_profile_version_footer"))
        composeRule.onNodeWithText("App version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
    }

    @Test(timeout = 25_000L)
    fun myProfile_editProfileSheet_validatesNameAndKeepsEmailReadOnly() {
        var savedName: String? = null

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                VeyraProfileTab(
                    uiState = VeyraSearchUiState(),
                    authSessionState = AuthSessionState.Authenticated(signedInUser),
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
                    onDismissDevPortalNotice = {},
                    onUpdateDisplayName = { name, onSuccess, _ ->
                        savedName = name
                        onSuccess()
                    }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("my_profile_edit_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("my_profile_edit_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("my_profile_edit_email_readonly").assertIsNotEnabled()

        // Empty name validation blocks save
        composeRule.onNodeWithTag("my_profile_edit_name_input").performTextClearance()
        composeRule.onNodeWithTag("my_profile_edit_save_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("my_profile_edit_error").assertIsDisplayed()

        // Valid name saves cleanly
        composeRule.onNodeWithTag("my_profile_edit_name_input").performTextInput("Riya K Sharma")
        composeRule.onNodeWithTag("my_profile_edit_save_btn").performClick()
        composeRule.waitForIdle()
        assertEquals("Riya K Sharma", savedName)
    }

    @Test(timeout = 25_000L)
    fun myProfile_preferencesAndPrivacyDialogs_triggerRealCallbacks() {
        var selectedLanguage: String? = null
        var selectedRegion: String? = null
        var toggledInterest: Pair<DiscoverCategory, Boolean>? = null
        var toggledFeedLang: Pair<DiscoverLanguage, Boolean>? = null
        var cacheCleared = false
        var historyCleared = false
        var signedOut = false

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK) {
                VeyraProfileTab(
                    uiState = VeyraSearchUiState(),
                    authSessionState = AuthSessionState.Authenticated(signedInUser),
                    isAuthBusy = false,
                    authError = null,
                    isDesktopLayout = false,
                    onContinueWithGoogle = {},
                    onOpenEmailLogin = {},
                    onOpenSignup = {},
                    onOpenAccountSettings = {},
                    onSignOut = { signedOut = true },
                    onToggleSaveSearchHistory = {},
                    onRunSearch = { _, _ -> },
                    onRemoveRecentSearch = {},
                    onClearRecentSearches = {},
                    onRemoveSavedSearch = {},
                    onOpenWebmaster = {},
                    onRequestApiKey = {},
                    onDismissDevPortalNotice = {},
                    onUpdatePreferredLanguage = { selectedLanguage = it },
                    onUpdateRegionCode = { selectedRegion = it },
                    discoverUiState = DiscoverUiState(isInitialLoading = false),
                    onToggleFeedInterest = { c, s -> toggledInterest = c to s },
                    onToggleFeedLanguage = { l, s -> toggledFeedLang = l to s },
                    onClearCache = { cacheCleared = true },
                    onClearHistory = { historyCleared = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Language picker
        composeRule.onNodeWithTag("my_profile_row_language").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("my_profile_language_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("English (India)").performClick()
        composeRule.waitForIdle()
        assertEquals("English (India)", selectedLanguage)

        // Manual region picker (zero GPS)
        composeRule.onNodeWithTag("my_profile_row_location").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("my_profile_location_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("India").performClick()
        composeRule.waitForIdle()
        assertEquals("India", selectedRegion)

        // Feed preference sheet
        composeRule.onNodeWithTag("my_profile_row_feed").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("my_profile_feed_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Technology").performClick()
        composeRule.onNodeWithText("Hindi (हिन्दी)").performClick()
        composeRule.onNodeWithText("Done").performClick()
        composeRule.waitForIdle()
        assertEquals(DiscoverCategory.TECHNOLOGY to false, toggledInterest)
        assertEquals(DiscoverLanguage.HINDI to true, toggledFeedLang)

        // Clear Cache confirmation
        composeRule.onNodeWithTag("my_profile_row_clear_cache").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("my_profile_confirm_dialog_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(cacheCleared)

        // Clear History confirmation
        composeRule.onNodeWithTag("my_profile_row_clear_history").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("my_profile_confirm_dialog_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(historyCleared)

        // Log Out confirmation
        composeRule.onNodeWithTag("my_profile_row_logout").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("my_profile_confirm_dialog_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(signedOut)
    }

    @Test(timeout = 25_000L)
    fun myProfile_signedOut_showsSignInAndHidesLogoutRow() {
        var googleSignInClicked = false

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraProfileTab(
                    uiState = VeyraSearchUiState(),
                    authSessionState = AuthSessionState.Unauthenticated,
                    isAuthBusy = false,
                    authError = null,
                    isDesktopLayout = false,
                    onContinueWithGoogle = { googleSignInClicked = true },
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
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Sign in to VEYRA").assertIsDisplayed()
        composeRule.onNodeWithTag("veyra_profile_google_signin_btn").performClick()
        assertTrue(googleSignInClicked)
        composeRule.onNodeWithTag("my_profile_row_logout").assertDoesNotExist()
    }
}
