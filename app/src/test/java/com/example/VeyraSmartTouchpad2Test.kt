package com.example

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.settings.BrowserInputMode
import com.example.settings.BrowserPreferences
import com.example.settings.PcPointerMode
import com.example.settings.TouchpadSettings
import com.example.tabs.BrowserTab
import com.example.ui.pcmode.PcGestureTutorialLesson
import com.example.ui.pcmode.UbuntuDesktopShell
import com.example.ui.theme.VeyraBrowserTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end UI regression suite for VEYRA PC Mode — Transparent Full-Screen Smart Touchpad 2.0:
 * 1. First-time PC Mode onboarding prompt ("Welcome to VEYRA PC Mode"), mode selection cards,
 *    animated 8-gesture interactive tutorial, and persistence.
 * 2. Direct Touch Mode selection hides virtual mouse cursor and skips full-screen touchpad.
 * 3. Precision Touchpad Mode renders 100% transparent full-screen gesture layer with ZERO visible
 *    Left Click / Right Click / Exit buttons or floating panels, preserving live browser underneath,
 *    and exits cleanly via Android Back without closing or resetting tabs.
 * 4. Subsequent PC Mode launches skip onboarding automatically.
 * 5. PC Mode Settings provides Three-Finger Hold Exit, Replay Tutorial, and Reset Onboarding.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land")
class VeyraSmartTouchpad2Test {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleTab() = BrowserTab(
        id = "tab_1",
        title = "New Tab",
        url = "",
        isHomePage = true,
        isDesktopMode = true
    )

    @Test(timeout = 25_000L)
    fun firstTimePcModeOnboarding_precisionTouchpadFlow_launchesTransparentZeroButtonTouchpad() {
        var inputMode by mutableStateOf(BrowserInputMode.PC_TOUCHSCREEN)
        var onboardingDone by mutableStateOf(false)
        var completedMode: BrowserInputMode? = null
        var touchpadReported by mutableStateOf(false)
        var backDispatcher: OnBackPressedDispatcher? = null

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            VeyraBrowserTheme {
                Box(modifier = Modifier.size(960.dp, 540.dp)) {
                    UbuntuDesktopShell(
                        tabs = listOf(sampleTab()),
                        activeTab = sampleTab(),
                        preferences = BrowserPreferences(
                            pcModeEnabled = true,
                            inputMode = inputMode,
                            pcOnboardingCompleted = onboardingDone,
                            touchpadSettings = TouchpadSettings()
                        ),
                        isBookmarked = false,
                        recentSearches = emptyList(),
                        history = emptyList(),
                        bookmarks = emptyList(),
                        downloads = emptyList(),
                        downloadProgress = emptyMap(),
                        closedTabs = emptyList(),
                        faviconStates = emptyMap(),
                        adBlockerSummary = "Active",
                        pointerMode = PcPointerMode.NORMAL,
                        inputMode = inputMode,
                        touchpadSettings = TouchpadSettings(),
                        cursorSensitivity = 1.6f,
                        cursorSizePx = 24,
                        onSelectInputMode = { inputMode = it },
                        onToggleVirtualMouse = {},
                        onSelectPointerMode = {},
                        onCursorSensitivityChanged = {},
                        onCursorSizePxChanged = {},
                        onSearchEngineSelected = {},
                        onThemeModeSelected = {},
                        onTrackingProtectionChanged = {},
                        onHttpsOnlyChanged = {},
                        onPageZoomChanged = {},
                        onClearCacheOnly = {},
                        onAttachGeckoView = { _, _ -> },
                        onDetachGeckoView = {},
                        onSubmitUrl = {},
                        onOpenUrl = {},
                        onSelectTab = {},
                        onCloseTab = {},
                        onNewTab = {},
                        onRestoreLastClosedTab = {},
                        onGoBack = { false },
                        onGoForward = { false },
                        onReloadOrStop = {},
                        onGoHome = {},
                        onToggleBookmark = {},
                        onDeleteBookmark = {},
                        onDeleteHistory = {},
                        onClearAllHistory = {},
                        onOpenDownload = {},
                        onShareDownload = {},
                        onPauseDownload = {},
                        onResumeDownload = {},
                        onRetryDownload = {},
                        onDeleteDownload = {},
                        onOpenSystemDownloads = {},
                        onVoiceSearchClick = {},
                        onRequestExitPcMode = {},
                        onFullScreenTouchpadActiveChanged = { touchpadReported = it },
                        onCompletePcOnboarding = { selected ->
                            completedMode = selected
                            inputMode = selected
                            onboardingDone = true
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. First-time PC Mode MUST show welcome prompt and MUST NOT immediately activate touchpad
        composeRule.onNodeWithTag("pc_mode_onboarding_root").assertIsDisplayed()
        composeRule.onNodeWithText("Welcome to VEYRA PC Mode").assertIsDisplayed()
        composeRule.onNodeWithTag("pc_onboarding_card_precision_touchpad").assertIsDisplayed()
        composeRule.onNodeWithTag("pc_onboarding_card_direct_touch").assertIsDisplayed()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_root").assertDoesNotExist()
        assertFalse(touchpadReported)

        // 2. Select Precision Touchpad Mode & tap Continue -> Interactive 8-Gesture Tutorial
        composeRule.onNodeWithTag("pc_onboarding_card_precision_touchpad").performClick()
        composeRule.onNodeWithTag("pc_onboarding_continue_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pc_tutorial_step_counter").assertIsDisplayed()
        composeRule.onNodeWithTag("pc_tutorial_animation_card").assertIsDisplayed()
        composeRule.onNodeWithTag("pc_tutorial_practice_pad").assertIsDisplayed()
        assertEquals(8, PcGestureTutorialLesson.entries.size)

        // Advance through all 7 Next steps to final step (Pinch Zoom) -> Start PC Mode
        repeat(PcGestureTutorialLesson.entries.size - 1) {
            composeRule.onNodeWithTag("pc_tutorial_next_button").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("pc_tutorial_finish_button").assertIsDisplayed()
        composeRule.onNodeWithTag("pc_tutorial_finish_button").performClick()
        composeRule.waitForIdle()

        // 3. Onboarding completes, persists Precision Touchpad Mode, and activates Transparent Smart Touchpad 2.0
        assertEquals(BrowserInputMode.PC_VIRTUAL_TOUCHPAD, completedMode)
        assertTrue(onboardingDone)
        assertTrue(touchpadReported)
        composeRule.onNodeWithTag("pc_mode_onboarding_root").assertDoesNotExist()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_root").assertExists()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_surface").assertExists()
        composeRule.onNodeWithTag("pc_mode_virtual_cursor_overlay").assertExists()

        // Strictly ZERO visible buttons or floating touchpad panels
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_left_click").assertDoesNotExist()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_right_click").assertDoesNotExist()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_exit_btn").assertDoesNotExist()
        composeRule.onNodeWithTag("pc_mode_floating_action_ball").assertDoesNotExist()

        // Live browser shell remains mounted underneath without reload/unmount
        composeRule.onNodeWithTag("pc_mode_desktop_shell").assertExists()

        // 4. Invisible exit via Android System Back restores normal PC controls
        composeRule.runOnUiThread { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        assertFalse(touchpadReported)
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_root").assertDoesNotExist()
    }

    @Test(timeout = 25_000L)
    fun firstTimePcModeOnboarding_directTouchSelection_hidesCursorAndSkipsTouchpad() {
        var inputMode by mutableStateOf(BrowserInputMode.PC_VIRTUAL_TOUCHPAD)
        var onboardingDone by mutableStateOf(false)
        var completedMode: BrowserInputMode? = null

        composeRule.setContent {
            VeyraBrowserTheme {
                Box(modifier = Modifier.size(960.dp, 540.dp)) {
                    UbuntuDesktopShell(
                        tabs = listOf(sampleTab()),
                        activeTab = sampleTab(),
                        preferences = BrowserPreferences(
                            pcModeEnabled = true,
                            inputMode = inputMode,
                            pcOnboardingCompleted = onboardingDone
                        ),
                        isBookmarked = false,
                        recentSearches = emptyList(),
                        history = emptyList(),
                        bookmarks = emptyList(),
                        downloads = emptyList(),
                        downloadProgress = emptyMap(),
                        closedTabs = emptyList(),
                        faviconStates = emptyMap(),
                        adBlockerSummary = "Active",
                        pointerMode = PcPointerMode.CLASSIC,
                        inputMode = inputMode,
                        touchpadSettings = TouchpadSettings(),
                        cursorSensitivity = 1.6f,
                        cursorSizePx = 24,
                        onSelectInputMode = { inputMode = it },
                        onToggleVirtualMouse = {},
                        onSelectPointerMode = {},
                        onCursorSensitivityChanged = {},
                        onCursorSizePxChanged = {},
                        onSearchEngineSelected = {},
                        onThemeModeSelected = {},
                        onTrackingProtectionChanged = {},
                        onHttpsOnlyChanged = {},
                        onPageZoomChanged = {},
                        onClearCacheOnly = {},
                        onAttachGeckoView = { _, _ -> },
                        onDetachGeckoView = {},
                        onSubmitUrl = {},
                        onOpenUrl = {},
                        onSelectTab = {},
                        onCloseTab = {},
                        onNewTab = {},
                        onRestoreLastClosedTab = {},
                        onGoBack = { false },
                        onGoForward = { false },
                        onReloadOrStop = {},
                        onGoHome = {},
                        onToggleBookmark = {},
                        onDeleteBookmark = {},
                        onDeleteHistory = {},
                        onClearAllHistory = {},
                        onOpenDownload = {},
                        onShareDownload = {},
                        onPauseDownload = {},
                        onResumeDownload = {},
                        onRetryDownload = {},
                        onDeleteDownload = {},
                        onOpenSystemDownloads = {},
                        onVoiceSearchClick = {},
                        onRequestExitPcMode = {},
                        onCompletePcOnboarding = { selected ->
                            completedMode = selected
                            inputMode = selected
                            onboardingDone = true
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pc_onboarding_card_direct_touch").performClick()
        composeRule.onNodeWithTag("pc_onboarding_continue_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Jump directly to final lesson via dot 8 (1-indexed) and start PC Mode
        composeRule.onNodeWithTag("pc_tutorial_dot_8").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_tutorial_finish_button").performClick()
        composeRule.waitForIdle()

        assertEquals(BrowserInputMode.PC_TOUCHSCREEN, completedMode)
        assertTrue(onboardingDone)
        composeRule.onNodeWithTag("pc_mode_onboarding_root").assertDoesNotExist()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_root").assertDoesNotExist()
        composeRule.onNodeWithTag("pc_mode_virtual_cursor_overlay").assertDoesNotExist()
    }

    @Test(timeout = 25_000L)
    fun pcSettings_supportsReplayTutorial_resetOnboarding_andThreeFingerExitToggle() {
        var inputMode by mutableStateOf(BrowserInputMode.PC_TOUCHSCREEN)
        var tpSettings by mutableStateOf(TouchpadSettings(threeFingerHoldExit = true))
        var onboardingDone by mutableStateOf(true)
        var resetCalls = 0

        composeRule.setContent {
            VeyraBrowserTheme {
                Box(modifier = Modifier.size(960.dp, 540.dp)) {
                    UbuntuDesktopShell(
                        tabs = listOf(sampleTab()),
                        activeTab = sampleTab(),
                        preferences = BrowserPreferences(
                            pcModeEnabled = true,
                            inputMode = inputMode,
                            pcOnboardingCompleted = onboardingDone,
                            touchpadSettings = tpSettings
                        ),
                        isBookmarked = false,
                        recentSearches = emptyList(),
                        history = emptyList(),
                        bookmarks = emptyList(),
                        downloads = emptyList(),
                        downloadProgress = emptyMap(),
                        closedTabs = emptyList(),
                        faviconStates = emptyMap(),
                        adBlockerSummary = "Active",
                        pointerMode = PcPointerMode.NORMAL,
                        inputMode = inputMode,
                        touchpadSettings = tpSettings,
                        cursorSensitivity = 1.6f,
                        cursorSizePx = 24,
                        onSelectInputMode = { inputMode = it },
                        onUpdateTouchpadSettings = { tpSettings = it },
                        onToggleVirtualMouse = {},
                        onSelectPointerMode = {},
                        onCursorSensitivityChanged = {},
                        onCursorSizePxChanged = {},
                        onSearchEngineSelected = {},
                        onThemeModeSelected = {},
                        onTrackingProtectionChanged = {},
                        onHttpsOnlyChanged = {},
                        onPageZoomChanged = {},
                        onClearCacheOnly = {},
                        onAttachGeckoView = { _, _ -> },
                        onDetachGeckoView = {},
                        onSubmitUrl = {},
                        onOpenUrl = {},
                        onSelectTab = {},
                        onCloseTab = {},
                        onNewTab = {},
                        onRestoreLastClosedTab = {},
                        onGoBack = { false },
                        onGoForward = { false },
                        onReloadOrStop = {},
                        onGoHome = {},
                        onToggleBookmark = {},
                        onDeleteBookmark = {},
                        onDeleteHistory = {},
                        onClearAllHistory = {},
                        onOpenDownload = {},
                        onShareDownload = {},
                        onPauseDownload = {},
                        onResumeDownload = {},
                        onRetryDownload = {},
                        onDeleteDownload = {},
                        onOpenSystemDownloads = {},
                        onVoiceSearchClick = {},
                        onRequestExitPcMode = {},
                        onResetPcOnboarding = {
                            resetCalls++
                            onboardingDone = false
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Subsequent launch skips onboarding automatically
        composeRule.onNodeWithTag("pc_mode_onboarding_root").assertDoesNotExist()

        // Open Settings -> Mouse & Cursor
        composeRule.onNodeWithTag("pc_mode_hamburger_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_menu_mouse_settings").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Removed Click Buttons toggle must not exist; Three-Finger Hold Exit toggle exists and toggles cleanly
        composeRule.onNodeWithTag("pc_settings_tp_show_click_buttons").assertDoesNotExist()
        composeRule.onNodeWithTag("pc_settings_tp_three_finger_exit").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertFalse(tpSettings.threeFingerHoldExit)

        // Replay Tutorial opens interactive tutorial directly and closes cleanly
        composeRule.onNodeWithTag("pc_settings_replay_tutorial").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_tutorial_step_counter").assertIsDisplayed()
        composeRule.onNodeWithTag("pc_tutorial_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_mode_onboarding_root").assertDoesNotExist()

        // Re-open Settings -> Reset Onboarding re-opens first-time Welcome prompt
        composeRule.onNodeWithTag("pc_mode_hamburger_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_menu_mouse_settings").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_settings_reset_onboarding").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(1, resetCalls)
        assertFalse(onboardingDone)
        composeRule.onNodeWithTag("pc_mode_onboarding_root").assertIsDisplayed()
        composeRule.onNodeWithText("Welcome to VEYRA PC Mode").assertIsDisplayed()
    }
}
