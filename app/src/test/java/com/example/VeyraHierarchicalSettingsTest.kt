package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.browser.GeckoEngineInfo
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumFeature
import com.example.premium.PremiumPlanType
import com.example.premium.SubscriptionEntitlementStatus
import com.example.settings.AccentPreset
import com.example.settings.BrowserPreferences
import com.example.settings.ThemeMode
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.VeyraBrowserTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraHierarchicalSettingsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        FeatureFlags.setPcModeOverrideForTesting(null)
    }

    private fun renderSettings(
        preferences: BrowserPreferences = BrowserPreferences(),
        incognitoTabCount: Int = 0,
        premiumEntitlement: PremiumEntitlementSnapshot = PremiumEntitlementSnapshot(),
        onThemeModeSelected: (ThemeMode) -> Unit = {},
        onAccentPresetSelected: (AccentPreset) -> Unit = {},
        onOpenPremium: (PremiumFeature?) -> Unit = {},
        onEndIncognitoSession: () -> Unit = {},
        onBack: () -> Unit = {}
    ) {
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                SettingsScreen(
                    preferences = preferences,
                    engineInfo = GeckoEngineInfo(),
                    unreadNotificationCount = 0,
                    incognitoTabCount = incognitoTabCount,
                    premiumEntitlement = premiumEntitlement,
                    onSearchEngineSelected = {},
                    onStartupBehaviorSelected = {},
                    onDefaultHomepageSaved = {},
                    onOpenLinksInNewTabChanged = {},
                    onThemeModeSelected = onThemeModeSelected,
                    onAccentPresetSelected = onAccentPresetSelected,
                    onHomeWallpaperSelected = {},
                    onShowShortcutsChanged = {},
                    onShowBookmarksOnHomeChanged = {},
                    onTrackingProtectionChanged = {},
                    onHttpsOnlyChanged = {},
                    onAcceptCookiesChanged = {},
                    onBlockThirdPartyCookiesChanged = {},
                    onDesktopModeDefaultChanged = {},
                    onPageZoomChanged = {},
                    onAskBeforeDownloadChanged = {},
                    onAutoplayAllowedChanged = {},
                    onClearBrowsingData = {},
                    onClearCacheOnly = {},
                    onOpenNewPrivateTab = {},
                    onEndIncognitoSession = onEndIncognitoSession,
                    onOpenSystemDownloads = {},
                    onOpenWebsitePermissions = {},
                    onOpenNotificationSettings = {},
                    onOpenNotificationCenter = {},
                    onOpenPremium = onOpenPremium,
                    onBack = onBack
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun mainPage_showsOnlyFiveCategoriesAndHidesIndividualSettings() {
        renderSettings()

        composeRule.onNodeWithTag("settings_category_account").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_category_basics").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_category_privacy").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_category_appearance").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_category_advanced").assertIsDisplayed()

        // Individual settings should NOT be shown directly on the main page
        composeRule.onNodeWithTag("settings_theme_row").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_search_engine_row").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_delete_browsing_data_row").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_reset_all_row").assertDoesNotExist()
    }

    @Test
    fun appearanceCategory_navigatesToThemeDetailAndPersistsSelectionAndBackStack() {
        var selectedTheme: ThemeMode? = null
        var exitedRoot = false
        renderSettings(
            preferences = BrowserPreferences(themeMode = ThemeMode.DARK),
            onThemeModeSelected = { selectedTheme = it },
            onBack = { exitedRoot = true }
        )

        // Level 1 -> Level 2: Appearance & UX
        composeRule.onNodeWithTag("settings_category_appearance").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_category_page_appearance").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_breadcrumb_bar").assertIsDisplayed()

        // Level 2 -> Level 3: Theme detail page
        composeRule.onNodeWithTag("settings_theme_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_detail_screen_theme_mode").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_mode_opt_light").performClick()
        composeRule.waitForIdle()
        assertEquals(ThemeMode.LIGHT, selectedTheme)

        // Back: Detail -> Category -> Main -> Exit
        composeRule.onNodeWithTag("settings_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_category_page_appearance").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_main_categories_list").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_back_button").performClick()
        composeRule.waitForIdle()
        assertTrue(exitedRoot)
    }

    @Test
    fun accentColorDetail_enforcesPremiumLockAndAllowsSelectionWhenUnlocked() {
        var upgradeFeature: PremiumFeature? = null
        var chosenAccent: AccentPreset? = null
        var entitlement by mutableStateOf(
            PremiumEntitlementSnapshot(status = SubscriptionEntitlementStatus.FREE)
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                SettingsScreen(
                    preferences = BrowserPreferences(),
                    engineInfo = GeckoEngineInfo(),
                    unreadNotificationCount = 0,
                    premiumEntitlement = entitlement,
                    onSearchEngineSelected = {},
                    onStartupBehaviorSelected = {},
                    onDefaultHomepageSaved = {},
                    onOpenLinksInNewTabChanged = {},
                    onThemeModeSelected = {},
                    onAccentPresetSelected = { chosenAccent = it },
                    onHomeWallpaperSelected = {},
                    onShowShortcutsChanged = {},
                    onShowBookmarksOnHomeChanged = {},
                    onTrackingProtectionChanged = {},
                    onHttpsOnlyChanged = {},
                    onAcceptCookiesChanged = {},
                    onBlockThirdPartyCookiesChanged = {},
                    onDesktopModeDefaultChanged = {},
                    onPageZoomChanged = {},
                    onAskBeforeDownloadChanged = {},
                    onAutoplayAllowedChanged = {},
                    onClearBrowsingData = {},
                    onClearCacheOnly = {},
                    onOpenNewPrivateTab = {},
                    onOpenSystemDownloads = {},
                    onOpenWebsitePermissions = {},
                    onOpenNotificationSettings = {},
                    onOpenNotificationCenter = {},
                    onOpenPremium = { upgradeFeature = it },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_category_appearance").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_accent_color_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_detail_upgrade_button").assertIsDisplayed().performClick()
        assertEquals(PremiumFeature.PRO_APPEARANCE, upgradeFeature)

        // Upgrade entitlement live
        entitlement = PremiumEntitlementSnapshot(
            status = SubscriptionEntitlementStatus.ACTIVE,
            activePlan = PremiumPlanType.MONTHLY,
            verifiedByServer = true,
            currentPeriodEndEpochMs = System.currentTimeMillis() + 86_400_000L
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("accent_color_opt_neon_violet").performClick()
        assertEquals(AccentPreset.NEON_VIOLET, chosenAccent)
    }

    @Test
    fun incognitoConditionalVisibility_hidesWhenZeroAndShowsWhenOpen() {
        var tabCount by mutableIntStateOf(0)
        var ended = false

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                SettingsScreen(
                    preferences = BrowserPreferences(),
                    engineInfo = GeckoEngineInfo(),
                    unreadNotificationCount = 0,
                    incognitoTabCount = tabCount,
                    onSearchEngineSelected = {},
                    onStartupBehaviorSelected = {},
                    onDefaultHomepageSaved = {},
                    onOpenLinksInNewTabChanged = {},
                    onThemeModeSelected = {},
                    onAccentPresetSelected = {},
                    onHomeWallpaperSelected = {},
                    onShowShortcutsChanged = {},
                    onShowBookmarksOnHomeChanged = {},
                    onTrackingProtectionChanged = {},
                    onHttpsOnlyChanged = {},
                    onAcceptCookiesChanged = {},
                    onBlockThirdPartyCookiesChanged = {},
                    onDesktopModeDefaultChanged = {},
                    onPageZoomChanged = {},
                    onAskBeforeDownloadChanged = {},
                    onAutoplayAllowedChanged = {},
                    onClearBrowsingData = {},
                    onClearCacheOnly = {},
                    onOpenNewPrivateTab = {},
                    onEndIncognitoSession = { ended = true },
                    onOpenSystemDownloads = {},
                    onOpenWebsitePermissions = {},
                    onOpenNotificationSettings = {},
                    onOpenNotificationCenter = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_category_privacy").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_end_incognito_session_row").assertDoesNotExist()

        tabCount = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_end_incognito_session_row").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_end_incognito_session").assertIsDisplayed().performClick()
        assertTrue(ended)
    }

    @Test
    fun pcModeConditionalGroup_hiddenWhenDisabled() {
        FeatureFlags.setPcModeOverrideForTesting(false)
        renderSettings()
        composeRule.onNodeWithTag("settings_category_appearance").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_pc_mode_row").assertDoesNotExist()
    }

    @Test
    fun pcModeConditionalGroup_shownWhenEnabled() {
        FeatureFlags.setPcModeOverrideForTesting(true)
        renderSettings()
        composeRule.onNodeWithTag("settings_category_appearance").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_category_page_appearance")
            .performScrollToNode(hasTestTag("settings_pc_mode_row"))
        composeRule.onNodeWithTag("settings_pc_mode_row").assertIsDisplayed()
    }

    @Test
    fun search_matchesNestedGroupAndNavigatesDirectlyToDetail() {
        renderSettings()
        composeRule.onNodeWithTag("settings_search_input").performTextInput("Ghost Security")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_ghost_control_center").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_detail_screen_ghost_control_center").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1080dp-h800dp-land")
    fun largeDisplay_showsPersistentSidebarAndThreePaneLayout() {
        renderSettings()
        composeRule.onNodeWithTag("settings_sidebar").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_sidebar_appearance").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_category_page_appearance").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_theme_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_detail_screen_theme_mode").assertIsDisplayed()
    }
}
