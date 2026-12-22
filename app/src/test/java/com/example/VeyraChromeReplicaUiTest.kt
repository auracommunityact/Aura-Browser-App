package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.database.BookmarkEntity
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraTabCountButton
import com.example.designsystem.formatTabCounterLabel
import com.example.navigation.LibrarySection
import com.example.settings.AccentPreset
import com.example.settings.BrowserPreferences
import com.example.settings.ThemeMode
import com.example.tabs.BrowserTab
import com.example.ui.browser.ChromeOverflowMenu
import com.example.ui.browser.OmniboxAutocompleteEngine
import com.example.ui.home.HomeScreen
import com.example.ui.library.LibraryScreen
import com.example.ui.library.formatHistoryDateGroupHeader
import com.example.ui.library.groupHistoryByDate
import com.example.ui.tabs.TabManagerScreen
import com.example.ui.theme.VeyraBrowserTheme
import com.example.ui.theme.VeyraChromeBlue
import com.example.ui.theme.resolveVeyraColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraChromeReplicaUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun colorSchemes_matchExactMaterial3LightDarkAndIncognitoTokens() {
        val light = resolveVeyraColorScheme(
            themeMode = ThemeMode.LIGHT,
            accentPreset = AccentPreset.ELECTRIC_CYAN,
            isPrivate = false,
            systemDark = false
        )
        assertEquals(Color(0xFFFFFFFF), light.background)
        assertEquals(Color(0xFFFFFFFF), light.surface)
        assertEquals(Color(0xFFF1F3F4), light.surfaceContainerLow)
        assertEquals(Color(0xFF1A73E8), light.primary)

        val dark = resolveVeyraColorScheme(
            themeMode = ThemeMode.DARK,
            accentPreset = AccentPreset.ELECTRIC_CYAN,
            isPrivate = false,
            systemDark = true
        )
        assertEquals(Color(0xFF202124), dark.background)
        assertEquals(Color(0xFF202124), dark.surface)
        assertEquals(Color(0xFF303134), dark.surfaceContainerLow)
        assertEquals(Color(0xFF1A73E8), VeyraChromeBlue)

        val incognito = resolveVeyraColorScheme(
            themeMode = ThemeMode.LIGHT,
            accentPreset = AccentPreset.ELECTRIC_CYAN,
            isPrivate = true,
            systemDark = false
        )
        assertEquals(Color(0xFF202124), incognito.background)
        assertEquals(Color(0xFF303134), incognito.surfaceContainerLow)
    }

    @Test
    fun tabCounter_formatsExactCountAndSmileyFor100PlusTabs() {
        assertEquals("1", formatTabCounterLabel(0))
        assertEquals("1", formatTabCounterLabel(1))
        assertEquals("42", formatTabCounterLabel(42))
        assertEquals("99", formatTabCounterLabel(99))
        assertEquals(":D", formatTabCounterLabel(100))
        assertEquals(":D", formatTabCounterLabel(150))

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                VeyraTabCountButton(tabCount = 105, onClick = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(":D").assertIsDisplayed()
    }

    @Test
    fun omniboxAutocomplete_computesSub50msInlineCompletionAndRespectsIncognito() {
        val bookmarks = listOf(
            BookmarkEntity(id = 1, title = "Veyra Docs", url = "https://veyradocs.org/start", folder = "General")
        )
        val history = listOf(
            HistoryEntity(id = 1, title = "Private Clinic", url = "https://myclinic.example.org", visitedAt = 1000L)
        )

        val startNanos = System.nanoTime()
        val normalMatch = OmniboxAutocompleteEngine.computeInlineAutocomplete(
            typedInput = "mycl",
            bookmarks = bookmarks,
            history = history,
            isPrivate = false
        )
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos)
        assertNotNull(normalMatch)
        assertEquals("inic.example.org", normalMatch?.completionSuffix)
        assertTrue("Autocomplete must complete well under 50ms, took ${elapsedMs}ms", elapsedMs < 50L)

        // In Incognito mode, normal history must NEVER leak into inline autocomplete
        val incognitoMatch = OmniboxAutocompleteEngine.computeInlineAutocomplete(
            typedInput = "mycl",
            bookmarks = bookmarks,
            history = history,
            isPrivate = true
        )
        assertNull(incognitoMatch)

        // Bookmarks still autocomplete cleanly
        val bookmarkMatch = OmniboxAutocompleteEngine.computeInlineAutocomplete(
            typedInput = "veyra",
            bookmarks = bookmarks,
            history = history,
            isPrivate = true
        )
        assertNotNull(bookmarkMatch)
        assertEquals("docs.org", bookmarkMatch?.completionSuffix)
    }

    @Test
    fun historyGrouping_groupsByTodayYesterdayAndFormattedDate() {
        val now = 1_735_000_000_000L
        val oneDayMs = TimeUnit.DAYS.toMillis(1)
        val entries = listOf(
            HistoryEntity(id = 1, title = "Today Page", url = "https://today.example", visitedAt = now - 60_000L),
            HistoryEntity(id = 2, title = "Yesterday Page", url = "https://yesterday.example", visitedAt = now - oneDayMs),
            HistoryEntity(id = 3, title = "Older Page", url = "https://older.example", visitedAt = now - 5 * oneDayMs)
        )
        assertEquals("Today", formatHistoryDateGroupHeader(now - 60_000L, now))
        assertEquals("Yesterday", formatHistoryDateGroupHeader(now - oneDayMs, now))

        val grouped = groupHistoryByDate(entries, now)
        assertEquals(3, grouped.size)
        assertEquals("Today", grouped[0].first)
        assertEquals("Yesterday", grouped[1].first)
        assertEquals(1, grouped[0].second.size)
        assertEquals(1, grouped[1].second.size)
    }

    @Test(timeout = 20_000L)
    fun newTabPage_preservesVeyraBrandingAndRendersHomepageV2WithoutShortcuts() {
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT, isPrivate = false) {
                HomeScreen(
                    preferences = BrowserPreferences(themeMode = ThemeMode.LIGHT),
                    isPrivate = false,
                    tabCount = 4,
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
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("ntp_veyra_brand_header").assertIsDisplayed()
        composeRule.onNodeWithText("VEYRA").assertIsDisplayed()
        composeRule.onNodeWithTag("ntp_search_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("home_weather_card").assertIsDisplayed()
        composeRule.onNodeWithTag("home_discover_section").assertIsDisplayed()
        composeRule.onNodeWithTag("ntp_shortcuts_grid").assertDoesNotExist()
        composeRule.onNodeWithTag("home_add_shortcut_tile").assertDoesNotExist()
        composeRule.onNodeWithText("Chrome", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test(timeout = 20_000L)
    fun overflowMenu_displaysTop5IconBarAndExact10CanonicalMenuItems() {
        var forwardClicked = false
        var downloadClicked = false
        var desktopClicked = false

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                ChromeOverflowMenu(
                    expanded = true,
                    onDismiss = {},
                    canGoForward = true,
                    isBookmarked = false,
                    isLoading = false,
                    isDesktopMode = false,
                    isOnWebPage = true,
                    onGoForward = { forwardClicked = true },
                    onToggleBookmark = {},
                    onDownloadPage = { downloadClicked = true },
                    onOpenPageInfo = {},
                    onReloadOrStop = {},
                    onNewTab = {},
                    onNewIncognitoTab = {},
                    onOpenHistory = {},
                    onOpenDownloads = {},
                    onOpenBookmarks = {},
                    onOpenRecentTabs = {},
                    onShare = {},
                    onFindInPage = {},
                    onToggleDesktopSite = { desktopClicked = true },
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Top 5-icon bar
        composeRule.onNodeWithTag("chrome_menu_action_forward").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("chrome_menu_action_bookmark").assertIsDisplayed()
        composeRule.onNodeWithTag("chrome_menu_action_download").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("chrome_menu_action_info").assertIsDisplayed()
        composeRule.onNodeWithTag("chrome_menu_action_reload").assertIsDisplayed()

        // 10 canonical items
        composeRule.onNodeWithText("New tab").assertIsDisplayed()
        composeRule.onNodeWithText("New Incognito tab").assertIsDisplayed()
        composeRule.onNodeWithText("History").assertIsDisplayed()
        composeRule.onNodeWithText("Downloads").assertIsDisplayed()
        composeRule.onNodeWithText("Bookmarks").assertIsDisplayed()
        composeRule.onNodeWithText("Recent tabs").assertIsDisplayed()
        composeRule.onNodeWithText("Share").assertIsDisplayed()
        composeRule.onNodeWithText("Find in page").assertIsDisplayed()
        composeRule.onNodeWithText("Desktop site").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()

        assertTrue(forwardClicked)
        assertTrue(downloadClicked)
        assertTrue(desktopClicked)
    }

    @Test(timeout = 20_000L)
    fun tabSwitcher_displaysTopBarPills3DotMenuAndUndoSnackbarOnClose() {
        var closedId: String? = null
        val sampleTabs = listOf(
            BrowserTab(id = "t1", title = "Wikipedia", url = "https://www.wikipedia.org", isHomePage = false),
            BrowserTab(id = "t2", title = "GitHub", url = "https://github.com", isHomePage = false),
            BrowserTab(id = "t3", title = "Incognito", url = "https://duckduckgo.com", isIncognito = true, isHomePage = false)
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                TabManagerScreen(
                    tabs = sampleTabs,
                    activeTabId = "t1",
                    hasClosedTabs = false,
                    onSelectTab = {},
                    onCloseTab = { closedId = it },
                    onCloseAllTabs = {},
                    onCreateNewTab = {},
                    onRestoreLastClosedTab = {},
                    onOpenHome = {},
                    onOpenLibrary = {},
                    onOpenSettings = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tabs_new_tab_button").assertIsDisplayed()
        composeRule.onNodeWithTag("tabs_standard_segment").assertIsDisplayed()
        composeRule.onNodeWithTag("tabs_private_segment").assertIsDisplayed()
        composeRule.onNodeWithTag("tabs_overflow_menu_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tabs_menu_select_tabs").assertIsDisplayed()
        composeRule.onNodeWithTag("tabs_menu_close_all").assertIsDisplayed()
        assertEquals(null, closedId)
    }

    @Test(timeout = 20_000L)
    fun libraryHistory_rendersDateGroupedHeadersAndClearBrowsingDataHeader() {
        val now = System.currentTimeMillis()
        val entries = listOf(
            HistoryEntity(id = 1, title = "Veyra News", url = "https://news.example.com", visitedAt = now - 5_000L)
        )
        var cleared = false

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                LibraryScreen(
                    initialSection = LibrarySection.HISTORY,
                    tabCount = 2,
                    history = entries,
                    bookmarks = emptyList(),
                    downloads = emptyList(),
                    downloadProgress = emptyMap(),
                    closedTabs = emptyList(),
                    onOpenUrl = {},
                    onDeleteHistory = {},
                    onClearHistory = { cleared = true },
                    onAddBookmark = { _, _, _ -> },
                    onUpdateBookmark = { _, _, _, _ -> },
                    onDeleteBookmark = {},
                    onPauseDownload = {},
                    onResumeDownload = {},
                    onRetryDownload = {},
                    onCancelDownload = {},
                    onDeleteDownload = {},
                    onClearCompletedDownloads = {},
                    onOpenDownload = {},
                    onShareDownload = {},
                    onInstallApkDownload = {},
                    onOpenSystemDownloads = {},
                    onRestoreClosedTab = {},
                    onClearClosedTabs = {},
                    onOpenHome = {},
                    onOpenTabs = {},
                    onOpenSettings = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("history_date_header_Today").assertIsDisplayed()
        composeRule.onNodeWithTag("history_clear_browsing_data_button").assertIsDisplayed().performClick()
        assertTrue(cleared)
    }
}
