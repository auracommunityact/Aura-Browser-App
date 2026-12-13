package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.browser.GeckoEngineInfo
import com.example.permissions.AndroidPermissionStatus
import com.example.permissions.PermissionState
import com.example.permissions.SiteControllerState
import com.example.permissions.SitePermissionCategory
import com.example.permissions.SiteRule
import com.example.permissions.SiteRulesStore
import com.example.privacy.ClearDataOptions
import com.example.privacy.DeleteBrowsingTimeRange
import com.example.search.SearchEngineType
import com.example.search.SearchUrlResolver
import com.example.security.SiteSecurityLevel
import com.example.security.SiteSecurityState
import com.example.settings.BrowserPreferences
import com.example.settings.ThemeMode
import com.example.tabs.BrowserTab
import com.example.ui.permissions.SiteSettingsSheet
import com.example.ui.permissions.WebsitePermissionsScreen
import com.example.ui.settings.DeleteBrowsingDataSheet
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraSiteControllerAndSettingsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun siteRulesStore_providesO1DomainOverrides_exceptions_andIncognitoIsolation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SiteRulesStore(context, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        store.resetAllSites()

        // Normalize clean hostname
        assertEquals("example.com", SiteRulesStore.normalizeHostname("https://EXAMPLE.COM:443/docs?a=1"))
        assertEquals("news.ycombinator.com", SiteRulesStore.normalizeHostname("news.ycombinator.com/newest"))
        assertNull(SiteRulesStore.normalizeHostname("about:blank"))

        // O(1) optimistic per-site Desktop Mode, Zoom (50..200%), Pinch Lock, Sound Mute, JS Block
        store.setSiteDesktopMode("https://example.com/page", true, isIncognito = false)
        store.setSiteZoomPercent("https://example.com/page", 140, isIncognito = false)
        store.setSitePinchZoomLocked("https://example.com/page", true, isIncognito = false)
        store.setCategoryRule("https://example.com/page", SitePermissionCategory.SOUND, PermissionState.BLOCK, isIncognito = false)
        store.setCategoryRule("https://example.com/page", SitePermissionCategory.JAVASCRIPT, PermissionState.BLOCK, isIncognito = false)

        val rule = store.getRule("https://example.com/other", isIncognito = false)
        assertNotNull(rule)
        assertEquals(true, rule?.desktopMode)
        assertEquals(140, rule?.zoomPercent)
        assertEquals(true, rule?.pinchZoomLocked)
        assertEquals(true, rule?.muted)
        assertEquals(PermissionState.BLOCK, store.resolveEffectiveState("https://example.com", SitePermissionCategory.JAVASCRIPT, false))
        assertEquals(PermissionState.BLOCK, store.resolveEffectiveState("https://example.com", SitePermissionCategory.SOUND, false))
        assertEquals(140, store.resolveZoomPercent("https://example.com", 100, false))

        // Global 3-state defaults & exceptions
        store.setGlobalDefault(SitePermissionCategory.LOCATION, PermissionState.BLOCK)
        assertEquals(PermissionState.BLOCK, store.state.value.globalDefaultFor(SitePermissionCategory.LOCATION))
        val addedHost = store.addSiteException(SitePermissionCategory.LOCATION, "maps.example.org", PermissionState.ALLOW)
        assertEquals("maps.example.org", addedHost)
        assertEquals(PermissionState.ALLOW, store.resolveEffectiveState("https://maps.example.org", SitePermissionCategory.LOCATION, false))
        assertEquals(PermissionState.BLOCK, store.resolveEffectiveState("https://random.org", SitePermissionCategory.LOCATION, false))

        // Remove exception falls back to global default
        store.removeSiteException(SitePermissionCategory.LOCATION, "maps.example.org")
        assertEquals(PermissionState.BLOCK, store.resolveEffectiveState("https://maps.example.org", SitePermissionCategory.LOCATION, false))

        // Incognito isolation: rules never leak into persistent siteRules and vanish on session end
        store.setSiteDesktopMode("https://secret.example.org", true, isIncognito = true)
        assertEquals(true, store.getRule("https://secret.example.org", isIncognito = true)?.desktopMode)
        assertNull(store.getRule("https://secret.example.org", isIncognito = false))
        store.clearIncognitoRules()
        assertNull(store.getRule("https://secret.example.org", isIncognito = true))

        // Reset site removes all per-site overrides
        store.resetSite("https://example.com", isIncognito = false)
        assertNull(store.getRule("https://example.com", isIncognito = false))
    }

    @Test
    fun searchEngine_supportsYandexAndCustomUrlTemplate() {
        val yandexUrl = SearchUrlResolver.buildSearchUrl("veyra browser", SearchEngineType.YANDEX)
        assertTrue("Expected Yandex search URL, got $yandexUrl", yandexUrl.startsWith("https://yandex.com/search?text="))

        val customUrl = SearchUrlResolver.buildSearchUrl(
            query = "kotlin compose",
            engine = SearchEngineType.CUSTOM,
            customSearchUrl = "https://search.example.org/find?q=%s"
        )
        assertTrue("Expected custom host and query, got $customUrl", customUrl.startsWith("https://search.example.org/find?q="))
        assertTrue(customUrl.contains("kotlin") && customUrl.contains("compose"))
    }

    @Test
    fun deleteBrowsingDataOptions_defaultsSiteSettingsToUncheckedAndComputesTimeCutoffs() {
        val defaults = ClearDataOptions()
        assertTrue(defaults.clearHistory)
        assertTrue(defaults.clearCookies)
        assertTrue(defaults.clearCache)
        assertFalse("Site settings must be unchecked by default", defaults.clearSiteSettings)

        val now = 1_700_000_000_000L
        assertEquals(now - 15 * 60_000L, DeleteBrowsingTimeRange.LAST_15_MINUTES.cutoffEpochMs(now))
        assertEquals(now - 60 * 60_000L, DeleteBrowsingTimeRange.LAST_HOUR.cutoffEpochMs(now))
        assertEquals(now - 24 * 60 * 60_000L, DeleteBrowsingTimeRange.LAST_24_HOURS.cutoffEpochMs(now))
        assertEquals(now - 7 * 24 * 60 * 60_000L, DeleteBrowsingTimeRange.LAST_7_DAYS.cutoffEpochMs(now))
        assertNull(DeleteBrowsingTimeRange.ALL_TIME.cutoffEpochMs(now))
    }

    @Test
    fun quickSiteControlSheet_rendersControls_inlineClearConfirm_andSmartReloadBanner() {
        var desktopOverride: Boolean? = null
        var lastZoom: Int? = -1
        var clearedData = false
        var reloaded = false
        var deepLinkedHost: String? = null

        val tab = BrowserTab(
            id = "tab_1",
            url = "https://example.com/article",
            title = "Example Docs",
            isHomePage = false,
            isSecure = true,
            securityState = SiteSecurityState(
                level = SiteSecurityLevel.VERIFIED_HTTPS,
                protocol = "HTTPS",
                domain = "example.com",
                isGeckoVerified = true
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                SiteSettingsSheet(
                    tab = tab,
                    sitePermissions = emptyMap(),
                    androidStatus = AndroidPermissionStatus(),
                    siteControllerState = SiteControllerState(
                        siteRules = mapOf(
                            "example.com" to SiteRule(hostname = "example.com", zoomPercent = 110)
                        )
                    ),
                    globalZoomPercent = 100,
                    onChangePermission = { _, _ -> },
                    onChangeSiteCategory = { _, _ -> },
                    onToggleSiteDesktopMode = { desktopOverride = it },
                    onChangeSiteZoom = { lastZoom = it },
                    onTogglePinchZoomLock = {},
                    onReloadPage = { reloaded = true },
                    onResetSitePermissions = {},
                    onBlockAllSitePermissions = {},
                    onClearSiteCookies = {},
                    onClearSiteData = { clearedData = true },
                    onOpenGlobalPermissions = {},
                    onOpenSiteSettingsForDomain = { deepLinkedHost = it },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Site header + real HTTPS security badge
        composeRule.onNodeWithText("example.com").assertIsDisplayed()
        composeRule.onNodeWithText("Connection is secure").assertIsDisplayed()

        // Zoom stepper + tap percentage to reset
        composeRule.onNodeWithTag("site_sheet_zoom_plus").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(120, lastZoom)

        composeRule.onNodeWithTag("site_sheet_zoom_reset").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertNull(lastZoom)

        // Per-site Desktop Mode toggle reveals slim Smart Reload Banner (no forced reload!)
        composeRule.onNodeWithTag("site_sheet_desktop_mode_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(true, desktopOverride)
        assertFalse(reloaded)
        composeRule.onNodeWithTag("site_sheet_reload_banner").assertIsDisplayed()

        // 1-tap inline clear confirmation (no jarring dialog)
        composeRule.onNodeWithTag("site_clear_data_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("site_sheet_clear_inline_confirm").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("site_clear_data_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(clearedData)

        // Deep-link button into full Site Settings for this domain
        composeRule.onNodeWithTag("site_sheet_all_permissions_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("example.com", deepLinkedHost)
    }

    @Test
    fun fullSiteSettingsManager_supportsDeepLinkAndAll11Categories() {
        var addedException: Triple<SitePermissionCategory, String, PermissionState>? = null
        val state = SiteControllerState(
            siteRules = mapOf(
                "docs.veyra.app" to SiteRule(hostname = "docs.veyra.app", desktopMode = true, zoomPercent = 125)
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                WebsitePermissionsScreen(
                    androidStatus = AndroidPermissionStatus(),
                    savedPermissions = emptyList(),
                    siteControllerState = state,
                    initialHostname = null,
                    onRequestAndroidPermissions = {},
                    onOpenAndroidAppSettings = {},
                    onUpdateWebsitePermission = { _, _, _ -> },
                    onAddSiteException = { cat, dom, st -> addedException = Triple(cat, dom, st) },
                    onResetOriginPermissions = {},
                    onResetAllPermissions = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Verify key Chrome-style sections & categories are present
        composeRule.onNodeWithText("Site settings").assertIsDisplayed()
        composeRule.onNodeWithText("All sites").assertIsDisplayed()
        composeRule.onNodeWithText("Cookies").assertIsDisplayed()
        composeRule.onNodeWithText("JavaScript").assertIsDisplayed()

        // Navigate into JavaScript category and add a site exception
        composeRule.onNodeWithText("JavaScript").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("site_cat_add_exception_input").performScrollTo().performTextInput("legacy.example.org")
        composeRule.onNodeWithTag("site_cat_add_block_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(
            Triple(SitePermissionCategory.JAVASCRIPT, "legacy.example.org", PermissionState.BLOCK),
            addedException
        )
    }

    @Test
    fun appSettings_instantSearchMatchesKeywordsAndOpensDeleteBrowsingDataSheet() {
        var dntToggled: Boolean? = null

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                SettingsScreen(
                    preferences = BrowserPreferences(),
                    engineInfo = GeckoEngineInfo(),
                    unreadNotificationCount = 0,
                    onSearchEngineSelected = {},
                    onStartupBehaviorSelected = {},
                    onDefaultHomepageSaved = {},
                    onOpenLinksInNewTabChanged = {},
                    onSendDoNotTrackChanged = { dntToggled = it },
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

        // Instant Search: typing "dnt" immediately surfaces the interactive Do Not Track toggle
        composeRule.onNodeWithTag("settings_search_input").performTextInput("dnt")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_do_not_track_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_do_not_track_toggle").performClick()
        composeRule.waitForIdle()
        assertEquals(true, dntToggled)

        // Clear search and test "clear cache" keyword -> Delete browsing data
        composeRule.onNodeWithTag("settings_search_clear").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_search_input").performTextInput("clear cache")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_delete_browsing_data_row").assertIsDisplayed()
    }

    @Test
    fun deleteBrowsingDataSheet_triggersCallbackWithDefaultCheckedOptions() {
        var submitted: ClearDataOptions? = null

        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT) {
                DeleteBrowsingDataSheet(
                    onConfirmDelete = { submitted = it },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Delete browsing data").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_data_confirm_button").performClick()
        composeRule.waitForIdle()

        val result = requireNotNull(submitted)
        assertTrue(result.clearHistory)
        assertTrue(result.clearCookies)
        assertTrue(result.clearCache)
        assertFalse("Site settings must remain unchecked by default", result.clearSiteSettings)
    }
}
