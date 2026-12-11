package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.browser.GeckoEngineInfo
import com.example.navigation.AuraDestination
import com.example.settings.BrowserInputMode
import com.example.settings.BrowserPreferences
import com.example.settings.PcModeStore
import com.example.ui.home.HomeScreen
import com.example.ui.pcmode.PcModeActivationManager
import com.example.ui.pcmode.PcModeTransitionResult
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.VeyraBrowserTheme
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
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraPcModeFeatureFlagTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FeatureFlags.setPcModeOverrideForTesting(null)
    }

    @After
    fun tearDown() {
        FeatureFlags.setPcModeOverrideForTesting(null)
    }

    @Test
    fun featureFlag_defaultsToFalseForV100Release() {
        assertFalse("PC_MODE_ENABLED must default to false for v1.0.0", FeatureFlags.PC_MODE_ENABLED)
        assertFalse("isPcModeEnabled must evaluate to false by default", FeatureFlags.isPcModeEnabled)
    }

    @Test
    fun pcModeStore_andActivationManager_blockPcModeWhenDisabledAndRestoreWhenEnabled() {
        // Simulate pre-existing saved PC Mode preference from an earlier build
        PcModeStore.setPcModeEnabled(context, true)

        // While PC_MODE_ENABLED = false, reads must safely force mobile touch mode
        assertFalse(PcModeStore.isPcModeEnabled(context))
        assertEquals(BrowserInputMode.TOUCH_MOBILE, PcModeStore.getInputMode(context))
        assertFalse(PcModeStore.consumePendingBootSplash(context))

        // Activation transitions into PC Mode must be blocked cleanly without committing UI state
        val manager = PcModeActivationManager()
        var committed = false
        val result = manager.executeTransition(
            context = context,
            targetEnabled = true,
            currentPcModeActive = false,
            requestedInputMode = BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
            activeTabId = "tab-1",
            activeTabIsHomePage = false,
            tabCount = 1,
            currentDestination = AuraDestination.Browser,
            bypassDebounce = true,
            onPersistAndSyncEngine = { _, _ -> committed = true },
            onCommitUiState = { _, _ -> committed = true },
            onFallbackToMobileUi = {}
        )
        assertTrue(result is PcModeTransitionResult.IgnoredDuplicate)
        assertFalse(committed)

        // Future re-activation via feature flag restores saved PC Mode preference cleanly
        FeatureFlags.setPcModeOverrideForTesting(true)
        assertTrue(PcModeStore.isPcModeEnabled(context))
        assertTrue(PcModeStore.getInputMode(context).requiresPcMode)
    }

    @Test
    fun homeScreen_hidesPcModeChipAndMenuCardWhenDisabled_andRestoresWhenEnabled() {
        composeRule.setContent {
            VeyraBrowserTheme {
                HomeScreen(
                    preferences = BrowserPreferences(),
                    isPrivate = false,
                    tabCount = 1,
                    recentHistory = emptyList(),
                    bookmarks = emptyList(),
                    unreadNotificationCount = 0,
                    onSearchSubmit = { true },
                    onVoiceSearchClick = {},
                    onOpenUrl = {},
                    onNewTab = {},
                    onOpenTabs = {},
                    onOpenLibrary = {},
                    onOpenNotificationCenter = {},
                    onOpenWebsitePermissions = {},
                    onOpenSettings = {},
                    onAddCustomShortcut = { _, _ -> },
                    onRemoveCustomShortcut = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Home shortcut chip is hidden, normal search engine chip stays visible
        composeRule.onNodeWithTag("home_search_engine_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("home_pc_mode_chip").assertDoesNotExist()

        // Open VEYRA menu -> PC Mode card is hidden, Private Mode remains available
        composeRule.onNodeWithTag("home_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_menu_pc_mode_card").assertDoesNotExist()
        composeRule.onNodeWithTag("home_menu_private_mode_toggle").assertIsDisplayed()
    }

    @Test
    fun homeScreen_restoresPcModeEntryPointsWhenFlagEnabled() {
        FeatureFlags.setPcModeOverrideForTesting(true)

        composeRule.setContent {
            VeyraBrowserTheme {
                HomeScreen(
                    preferences = BrowserPreferences(),
                    isPrivate = false,
                    tabCount = 1,
                    recentHistory = emptyList(),
                    bookmarks = emptyList(),
                    unreadNotificationCount = 0,
                    onSearchSubmit = { true },
                    onVoiceSearchClick = {},
                    onOpenUrl = {},
                    onNewTab = {},
                    onOpenTabs = {},
                    onOpenLibrary = {},
                    onOpenNotificationCenter = {},
                    onOpenWebsitePermissions = {},
                    onOpenSettings = {},
                    onAddCustomShortcut = { _, _ -> },
                    onRemoveCustomShortcut = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home_pc_mode_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("home_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_menu_pc_mode_card").assertIsDisplayed()
    }

    @Test
    fun settingsScreen_hidesAllPcModeSettingsAndSearchMatchesWhenDisabled() {
        composeRule.setContent {
            VeyraBrowserTheme {
                SettingsScreen(
                    preferences = BrowserPreferences(),
                    engineInfo = GeckoEngineInfo(),
                    unreadNotificationCount = 0,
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
                    onOpenSystemDownloads = {},
                    onOpenWebsitePermissions = {},
                    onOpenNotificationSettings = {},
                    onOpenNotificationCenter = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // PC Mode settings and header are hidden; normal Account section appears immediately
        composeRule.onNodeWithTag("settings_pc_mode_toggle").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_browser_input_mode").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_pc_pointer_mode").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_pc_arrow_size").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_pc_cursor_sensitivity").assertDoesNotExist()
        composeRule.onNodeWithText("PC MODE").assertDoesNotExist()
        composeRule.onNodeWithText("ACCOUNT").assertIsDisplayed()

        // Searching Settings for "PC Mode" yields no PC Mode toggle
        composeRule.onNodeWithTag("settings_search_input").performTextInput("PC Mode")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_pc_mode_toggle").assertDoesNotExist()
    }
}
