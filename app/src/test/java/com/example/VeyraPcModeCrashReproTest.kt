package com.example

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.database.BookmarkEntity
import com.example.database.ClosedTabEntity
import com.example.database.DownloadEntity
import com.example.database.HistoryEntity
import com.example.settings.BrowserInputMode
import com.example.settings.BrowserPreferences
import com.example.settings.HomeShortcut
import com.example.settings.PcPointerMode
import com.example.settings.TouchpadSettings
import com.example.tabs.BrowserTab
import com.example.ui.pcmode.UbuntuBootSplashScreen
import com.example.ui.pcmode.UbuntuDesktopShell
import com.example.ui.theme.VeyraBrowserTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land")
class VeyraPcModeCrashReproTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test(timeout = 20_000L)
    fun ubuntuBootSplashScreen_rendersAndCompletesWithoutCrash() {
        composeRule.setContent {
            VeyraBrowserTheme {
                UbuntuBootSplashScreen(onFinished = {})
            }
        }
        composeRule.waitForIdle()
    }

    @Test(timeout = 25_000L)
    fun ubuntuDesktopShell_homeAndAllOverlaysAndFullScreenTouchpad_doNotCrash() {
        val homeTab = BrowserTab(
            id = "tab_home",
            title = "New Tab",
            url = "",
            isHomePage = true,
            isDesktopMode = true
        )
        val secondTab = BrowserTab(
            id = "tab_second",
            title = "Second Tab",
            url = "",
            isHomePage = true,
            isDesktopMode = true
        )
        var tabs by mutableStateOf(listOf(homeTab, secondTab))
        var activeTab by mutableStateOf<BrowserTab?>(homeTab)
        var prefs by mutableStateOf(
            BrowserPreferences(
                pcModeEnabled = true,
                inputMode = BrowserInputMode.PC_TOUCHSCREEN,
                pcPointerMode = PcPointerMode.NORMAL,
                pageZoomPercent = 200,
                customShortcuts = listOf(
                    HomeShortcut(title = "Example 1", url = "https://example.com"),
                    HomeShortcut(title = "Example Dup", url = "https://example.com")
                )
            )
        )
        var findVisible by mutableStateOf(false)
        var backDispatcher: OnBackPressedDispatcher? = null

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            VeyraBrowserTheme {
                Box(modifier = Modifier.size(960.dp, 540.dp)) {
                    UbuntuDesktopShell(
                        tabs = tabs,
                        activeTab = activeTab,
                        preferences = prefs,
                        isBookmarked = false,
                        recentSearches = listOf("photopea", "github"),
                        history = listOf(
                            HistoryEntity(id = 1L, title = "Example", url = "https://example.com", visitedAt = 1000L)
                        ),
                        bookmarks = listOf(
                            BookmarkEntity(id = 1L, title = "Example", url = "https://example.com", createdAt = 1000L)
                        ),
                        downloads = listOf(
                            DownloadEntity(
                                id = 1L,
                                fileName = "demo.pdf",
                                url = "https://example.com/demo.pdf",
                                mimeType = "application/pdf",
                                totalBytes = 1024L,
                                downloadedBytes = 1024L,
                                status = "COMPLETED",
                                createdAt = 1000L
                            )
                        ),
                        downloadProgress = emptyMap(),
                        closedTabs = listOf(
                            ClosedTabEntity(id = 1L, title = "Old Tab", url = "https://old.example.com", closedAt = 1000L)
                        ),
                        faviconStates = emptyMap(),
                        adBlockerSummary = "AdGuard DNS • 5 blocked",
                        pointerMode = prefs.pcPointerMode,
                        inputMode = prefs.inputMode,
                        touchpadSettings = prefs.touchpadSettings,
                        cursorSensitivity = prefs.pcCursorSensitivity,
                        cursorSizePx = prefs.pcCursorSizePx,
                        onSelectInputMode = { mode ->
                            prefs = prefs.copy(inputMode = mode)
                        },
                        onUpdateTouchpadSettings = { tp ->
                            prefs = prefs.copy(touchpadSettings = tp)
                        },
                        onToggleVirtualMouse = {},
                        onSelectPointerMode = { pm -> prefs = prefs.copy(pcPointerMode = pm) },
                        onCursorSensitivityChanged = { s -> prefs = prefs.copy(pcCursorSensitivity = s) },
                        onCursorSizePxChanged = { px -> prefs = prefs.copy(pcCursorSizePx = px) },
                        onSearchEngineSelected = {},
                        onThemeModeSelected = {},
                        onTrackingProtectionChanged = {},
                        onHttpsOnlyChanged = {},
                        onPageZoomChanged = { z -> prefs = prefs.copy(pageZoomPercent = z) },
                        onClearCacheOnly = {},
                        onAttachGeckoView = { _, _ -> },
                        onDetachGeckoView = {},
                        onSubmitUrl = {},
                        onOpenUrl = {},
                        onSelectTab = { id -> activeTab = tabs.firstOrNull { it.id == id } },
                        onCloseTab = {},
                        onNewTab = {},
                        onRestoreLastClosedTab = {},
                        onGoBack = { false },
                        onGoForward = { false },
                        onReloadOrStop = {},
                        onGoHome = { activeTab = homeTab },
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
                        isFindInPageVisible = findVisible,
                        onToggleFindInPage = { findVisible = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Hamburger menu -> Settings modal -> visit ALL 4 settings sections (with pageZoomPercent = 200)
        composeRule.onNodeWithTag("pc_mode_hamburger_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_menu_settings").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_settings_nav_general").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_settings_nav_privacy").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_settings_nav_appearance").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_settings_nav_mouse_cursor").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_modal_settings_close").performClick()
        composeRule.waitForIdle()

        // 2. Open History, Downloads, Saves, Tabs modals
        composeRule.onNodeWithTag("pc_mode_hamburger_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_menu_history").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_modal_history_close").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pc_mode_hamburger_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_menu_downloads").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_modal_downloads_close").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pc_mode_hamburger_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_menu_saves").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_modal_saves_close").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pc_mode_hamburger_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_menu_tab_switcher").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_modal_tabs_close").performClick()
        composeRule.waitForIdle()

        // 3. Toggle Transparent Full-Screen Smart Touchpad ON, verify zero visible buttons, and Exit via Back
        composeRule.onNodeWithTag("pc_mode_toolbar_touchpad_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_root").assertExists()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_left_click").assertDoesNotExist()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_right_click").assertDoesNotExist()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_exit_btn").assertDoesNotExist()
        composeRule.runOnUiThread { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_mode_fullscreen_touchpad_root").assertDoesNotExist()

        // 4. Toggle Virtual PC Keyboard ON -> close
        composeRule.onNodeWithTag("pc_mode_top_keyboard_pill").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_virtual_keyboard_overlay").assertExists()
        composeRule.onNodeWithTag("pc_kb_close").performClick()
        composeRule.waitForIdle()

        // 5. Toggle Split-View ON -> OFF
        composeRule.onNodeWithTag("pc_mode_hamburger_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_menu_split_view").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("win12_split_view_close").performClick()
        composeRule.waitForIdle()

        // 6. Switch between tabs cleanly and toggle Find-in-Page without crash
        composeRule.onNodeWithTag("pc_window_tab_tab_second").performClick()
        composeRule.waitForIdle()
        findVisible = true
        composeRule.waitForIdle()
        findVisible = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_window_tab_tab_home").performClick()
        composeRule.waitForIdle()
    }

    @Test(timeout = 20_000L)
    fun ubuntuDesktopShell_tinyViewportAndPortrait_doNotCrash() {
        val homeTab = BrowserTab(
            id = "tab_home",
            title = "New Tab",
            url = "",
            isHomePage = true,
            isDesktopMode = true
        )
        var boxWidth by mutableStateOf(30.dp)
        var boxHeight by mutableStateOf(30.dp)

        composeRule.setContent {
            VeyraBrowserTheme {
                Box(modifier = Modifier.size(boxWidth, boxHeight)) {
                    UbuntuDesktopShell(
                        tabs = listOf(homeTab),
                        activeTab = homeTab,
                        preferences = BrowserPreferences(pcModeEnabled = true),
                        isBookmarked = false,
                        recentSearches = emptyList(),
                        history = emptyList(),
                        bookmarks = emptyList(),
                        downloads = emptyList(),
                        downloadProgress = emptyMap(),
                        closedTabs = emptyList(),
                        faviconStates = emptyMap(),
                        adBlockerSummary = "Off",
                        pointerMode = PcPointerMode.CLASSIC,
                        inputMode = BrowserInputMode.PC_VIRTUAL_TOUCHPAD,
                        touchpadSettings = TouchpadSettings(),
                        cursorSensitivity = 1.6f,
                        cursorSizePx = 24,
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
                        onRequestExitPcMode = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Resize to portrait then landscape
        boxWidth = 360.dp
        boxHeight = 780.dp
        composeRule.waitForIdle()

        boxWidth = 780.dp
        boxHeight = 360.dp
        composeRule.waitForIdle()
    }
}
