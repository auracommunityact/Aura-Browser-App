package com.example

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.database.HistoryEntity
import com.example.designsystem.VeyraAddressBar
import com.example.privacy.IncognitoSessionPrivacy
import com.example.settings.AccentPreset
import com.example.settings.BrowserPreferences
import com.example.settings.PcPointerMode
import com.example.settings.ThemeMode
import com.example.tabs.BrowserTab
import com.example.ui.browser.ChromeStyleUrlSearchOverlay
import com.example.ui.home.HomeScreen
import com.example.ui.pcmode.DesktopBrowserTopChrome
import com.example.ui.theme.VeyraBrowserTheme
import com.example.ui.theme.VeyraPrivateBackground
import com.example.ui.theme.VeyraPrivateColorScheme
import com.example.ui.theme.resolveVeyraColorScheme
import com.example.ui.theme.resolveVeyraDarkState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class IncognitoPrivacyModeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun incognitoPolicy_enforcesStrictSessionPrivacyInvariants() {
        val privatePolicy = IncognitoSessionPrivacy.policyFor(isIncognito = true)
        assertTrue(privatePolicy.isIncognito)
        assertFalse(privatePolicy.persistHistory)
        assertFalse(privatePolicy.persistRecentSearches)
        assertFalse(privatePolicy.persistClosedTabs)
        assertFalse(privatePolicy.persistNewBookmarks)
        assertFalse(privatePolicy.persistFavicons)
        assertFalse(privatePolicy.captureTabPreview)
        assertFalse(privatePolicy.enableAutofill)
        assertTrue(privatePolicy.enforceWindowFlagSecure)
        assertTrue(privatePolicy.forceDarkTheme)

        val standardPolicy = IncognitoSessionPrivacy.policyFor(isIncognito = false)
        assertFalse(standardPolicy.isIncognito)
        assertTrue(standardPolicy.persistHistory)
        assertTrue(standardPolicy.persistRecentSearches)
        assertTrue(standardPolicy.persistClosedTabs)
        assertTrue(standardPolicy.persistNewBookmarks)
        assertTrue(standardPolicy.persistFavicons)
        assertTrue(standardPolicy.captureTabPreview)
        assertTrue(standardPolicy.enableAutofill)
        assertFalse(standardPolicy.enforceWindowFlagSecure)
        assertFalse(standardPolicy.forceDarkTheme)
    }

    @Test
    fun applyWindowPrivacyFlag_setsAndClearsFlagSecureOnActivityWindow() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val window = activity.window

        assertFalse(IncognitoSessionPrivacy.isWindowFlagSecureSet(window))

        assertTrue(IncognitoSessionPrivacy.applyWindowPrivacyFlag(window, isPrivateIncognitoActive = true))
        assertTrue(IncognitoSessionPrivacy.isWindowFlagSecureSet(window))
        assertTrue((window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0)

        assertTrue(IncognitoSessionPrivacy.applyWindowPrivacyFlag(window, isPrivateIncognitoActive = false))
        assertFalse(IncognitoSessionPrivacy.isWindowFlagSecureSet(window))
        assertEquals(0, window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
    }

    @Test
    fun darkThemedIncognitoColorScheme_overridesLightAndSystemModes() {
        // Light mode + non-dark system MUST still resolve to dark Incognito palette when isPrivate = true
        assertTrue(resolveVeyraDarkState(ThemeMode.LIGHT, isPrivate = true, systemDark = false))
        val incognitoFromLight = resolveVeyraColorScheme(
            themeMode = ThemeMode.LIGHT,
            accentPreset = AccentPreset.ELECTRIC_CYAN,
            isPrivate = true,
            systemDark = false
        )
        assertEquals(VeyraPrivateColorScheme, incognitoFromLight)
        assertEquals(VeyraPrivateBackground, incognitoFromLight.background)

        // System light mode MUST also resolve to dark Incognito palette when isPrivate = true
        assertTrue(resolveVeyraDarkState(ThemeMode.SYSTEM, isPrivate = true, systemDark = false))
        val incognitoFromSystem = resolveVeyraColorScheme(
            themeMode = ThemeMode.SYSTEM,
            accentPreset = AccentPreset.MINT_TEAL,
            isPrivate = true,
            systemDark = false
        )
        assertEquals(VeyraPrivateColorScheme, incognitoFromSystem)

        // Exiting Private/Incognito restores Light mode when configured
        assertFalse(resolveVeyraDarkState(ThemeMode.LIGHT, isPrivate = false, systemDark = false))
        val restoredLight = resolveVeyraColorScheme(
            themeMode = ThemeMode.LIGHT,
            accentPreset = AccentPreset.ELECTRIC_CYAN,
            isPrivate = false,
            systemDark = false
        )
        assertNotEquals(VeyraPrivateColorScheme, restoredLight)
    }

    @Test(timeout = 20_000L)
    fun homeScreen_privateToggleSwitchesToDarkIncognitoStateAndExposesSessionActions() {
        var isPrivate by mutableStateOf(false)
        var endedIncognitoCount = 0
        var resolvedBackground by mutableStateOf(Color.Unspecified)

        composeRule.setContent {
            VeyraBrowserTheme(
                themeMode = ThemeMode.LIGHT,
                isPrivate = isPrivate
            ) {
                resolvedBackground = MaterialTheme.colorScheme.background
                HomeScreen(
                    preferences = BrowserPreferences(themeMode = ThemeMode.LIGHT),
                    isPrivate = isPrivate,
                    tabCount = 2,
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
                    onRemoveCustomShortcut = {},
                    incognitoTabCount = if (isPrivate) 1 else 0,
                    onTogglePrivateMode = { enabled -> isPrivate = enabled },
                    onEndIncognitoSession = {
                        endedIncognitoCount++
                        isPrivate = false
                    }
                )
            }
        }
        composeRule.waitForIdle()

        assertNotEquals(VeyraPrivateBackground, resolvedBackground)
        composeRule.onNodeWithTag("home_incognito_privacy_card").assertDoesNotExist()

        // Tap the unified Private/Incognito toggle
        composeRule.onNodeWithTag("home_private_mode_toggle").performClick()
        composeRule.waitForIdle()

        assertTrue(isPrivate)
        assertEquals(VeyraPrivateBackground, resolvedBackground)
        composeRule.onNodeWithTag("home_incognito_privacy_card").assertIsDisplayed()
        composeRule.onNodeWithTag("home_exit_incognito_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_close_incognito_tabs_button").assertIsDisplayed()

        // Tap Close & Clear to end the Incognito session
        composeRule.onNodeWithTag("home_close_incognito_tabs_button").performClick()
        composeRule.waitForIdle()

        assertFalse(isPrivate)
        assertEquals(1, endedIncognitoCount)
        assertNotEquals(VeyraPrivateBackground, resolvedBackground)
    }

    @Test(timeout = 20_000L)
    fun urlSearchOverlay_hidesNormalHistoryAndRecentSearchesInIncognito() {
        val secretRecentSearch = "private-medical-query-normal-mode"
        val normalHistoryTitle = "My Normal Mode History Entry"
        val normalHistoryUrl = "https://normal-history-only.example"

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT, isPrivate = true) {
                ChromeStyleUrlSearchOverlay(
                    currentUrl = "",
                    currentTitle = "",
                    isPrivate = true,
                    searchEngineName = "DuckDuckGo",
                    recentSearches = listOf(secretRecentSearch),
                    history = listOf(
                        HistoryEntity(
                            id = 1L,
                            title = normalHistoryTitle,
                            url = normalHistoryUrl,
                            visitedAt = 1000L
                        )
                    ),
                    bookmarks = emptyList(),
                    faviconStates = emptyMap(),
                    onSubmitQueryOrUrl = {},
                    onVoiceSearchClick = {},
                    onRemoveRecentSearch = {},
                    onClearRecentSearches = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("url_search_incognito_banner").assertIsDisplayed()
        composeRule.onNodeWithText(secretRecentSearch).assertDoesNotExist()
        composeRule.onNodeWithText(normalHistoryTitle).assertDoesNotExist()
    }

    @Test(timeout = 20_000L)
    fun veyraAddressBar_displaysIncognitoBadgeOnlyInPrivateMode() {
        var isPrivate by mutableStateOf(false)

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT, isPrivate = isPrivate) {
                VeyraAddressBar(
                    url = "https://example.com",
                    title = "Example",
                    isSecure = true,
                    isLoading = false,
                    isPrivate = isPrivate,
                    onAddressClick = {},
                    onAddressLongPress = {},
                    onSiteInfoClick = {},
                    onReloadOrStop = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browser_incognito_badge").assertDoesNotExist()

        isPrivate = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browser_incognito_badge").assertIsDisplayed()
    }

    @Test(timeout = 20_000L)
    @Config(qualifiers = "w960dp-h540dp-land")
    fun desktopBrowserTopChrome_privateTogglePillTriggersToggleCallback() {
        var isPrivate by mutableStateOf(false)
        val standardTab = BrowserTab(
            id = "std_1",
            title = "Standard Desktop",
            url = "https://example.com",
            isIncognito = false,
            isHomePage = false,
            isDesktopMode = true
        )
        val incognitoTab = BrowserTab(
            id = "inc_1",
            title = "Incognito Desktop",
            url = "https://duckduckgo.com",
            isIncognito = true,
            isHomePage = false,
            isDesktopMode = true
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT, isPrivate = isPrivate) {
                Box(modifier = Modifier.size(960.dp, 120.dp)) {
                    val focusRequester = remember { FocusRequester() }
                    DesktopBrowserTopChrome(
                        tabs = listOf(standardTab, incognitoTab),
                        activeTab = if (isPrivate) incognitoTab else standardTab,
                        faviconStates = emptyMap(),
                        omniboxValue = TextFieldValue(if (isPrivate) incognitoTab.url else standardTab.url),
                        isOmniboxFocused = false,
                        omniboxFocusRequester = focusRequester,
                        isBookmarked = false,
                        isHamburgerMenuOpen = false,
                        pointerMode = PcPointerMode.NORMAL,
                        isNetworkOnline = true,
                        batteryPercent = 90,
                        timeLabel = "12:00",
                        onOmniboxValueChange = {},
                        onOmniboxFocusChanged = {},
                        onOmniboxSubmit = {},
                        onAddressLongPress = {},
                        onSelectTab = {},
                        onCloseTab = {},
                        onNewTab = {},
                        onOpenTabSwitcher = {},
                        onOpenMouseSettings = {},
                        onGoBack = {},
                        onGoForward = {},
                        onReloadOrStop = {},
                        onGoHome = {},
                        onToggleBookmark = {},
                        onTogglePrivateMode = { enabled -> isPrivate = enabled },
                        onToggleHamburgerMenu = {},
                        onExitPcMode = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pc_mode_incognito_toggle_pill").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(isPrivate)

        composeRule.onNodeWithTag("pc_mode_incognito_toggle_pill").performClick()
        composeRule.waitForIdle()
        assertFalse(isPrivate)
    }
}
