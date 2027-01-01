package com.example.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.adblock.DnsProviderPreset
import com.example.adblock.PrivateDnsConfig
import com.example.adblock.PrivateDnsMode
import com.example.adblock.ProtectionStats
import com.example.adblock.WhitelistEntry
import com.example.search.SearchEngineType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.veyraPrefsDataStore by preferencesDataStore(name = "veyra_browser_prefs")

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System default")
}

enum class AccentPreset(val label: String) {
    ELECTRIC_CYAN("Veyra Blue"),
    SKY_AZURE("Sky Azure"),
    MINT_TEAL("Mint Teal"),
    NEON_VIOLET("Neon Violet")
}

enum class StartupBehavior(val label: String) {
    OPEN_HOME("Open New Tab Page"),
    OPEN_HOMEPAGE("Open Custom Homepage"),
    RESTORE_LAST_SESSION("Restore Last Session")
}

enum class HomeWallpaper(val label: String) {
    MIDNIGHT_GRID("Midnight Navy"),
    DEEP_OCEAN("Deep Horizon"),
    CLEAN_MINIMAL("Clean Minimal")
}

enum class NotificationLockScreenVisibility(val displayName: String) {
    PUBLIC("Show Full"),
    PRIVATE("Hide Content"),
    SECRET("Hidden")
}

enum class SafeBrowsingLevel(val label: String, val subtitle: String) {
    ENHANCED(
        label = "Enhanced protection",
        subtitle = "Faster, proactive protection against dangerous websites, downloads, and trackers"
    ),
    STANDARD(
        label = "Standard protection",
        subtitle = "Standard protection against phishing, malware, and harmful sites"
    ),
    OFF(
        label = "No protection (not recommended)",
        subtitle = "Does not warn you about dangerous sites or downloads"
    )
}

enum class ToolbarShortcutAction(val label: String, val subtitle: String) {
    HOME("Home", "Jump straight to your Homepage or New Tab Page"),
    NEW_TAB("New tab", "Open a fresh tab in 1 tap"),
    SHARE("Share", "Share the current page link"),
    VOICE("Voice search", "Start hands-free voice search"),
    PC_MODE("Desktop / PC mode", "Toggle desktop site mode for this page"),
    BOOKMARK("Bookmark", "Add or remove the current page from Bookmarks")
}

data class HomeShortcut(
    val title: String,
    val url: String,
    val faviconUrl: String? = null
) {
    val badge: String
        get() = title.trim().take(2).uppercase().ifBlank { "W" }
}

val DefaultHomeShortcuts: List<HomeShortcut> = listOf(
    HomeShortcut("Wikipedia", "https://www.wikipedia.org"),
    HomeShortcut("GitHub", "https://github.com"),
    HomeShortcut("YouTube", "https://m.youtube.com"),
    HomeShortcut("MDN Docs", "https://developer.mozilla.org"),
    HomeShortcut("DuckDuckGo", "https://duckduckgo.com"),
    HomeShortcut("Reddit", "https://www.reddit.com"),
    HomeShortcut("Hacker News", "https://news.ycombinator.com")
)

data class BrowserPreferences(
    val onboardingCompleted: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentPreset: AccentPreset = AccentPreset.ELECTRIC_CYAN,
    val searchEngine: SearchEngineType = SearchEngineType.GOOGLE,
    val customSearchEngineUrl: String = "",
    val savePasswordsEnabled: Boolean = true,
    val autofillEnabled: Boolean = true,
    val startupBehavior: StartupBehavior = StartupBehavior.RESTORE_LAST_SESSION,
    val homepageEnabled: Boolean = true,
    val defaultHomepageUrl: String = "",
    val showHomeButton: Boolean = true,
    val openLinksInNewTab: Boolean = false,
    val toolbarAtBottom: Boolean = false,
    val toolbarShortcut: ToolbarShortcutAction = ToolbarShortcutAction.HOME,
    val homeWallpaper: HomeWallpaper = HomeWallpaper.CLEAN_MINIMAL,
    val showShortcutsOnHome: Boolean = true,
    val showBookmarksOnHome: Boolean = true,
    val trackingProtectionEnabled: Boolean = true,
    val safeBrowsingLevel: SafeBrowsingLevel = SafeBrowsingLevel.STANDARD,
    val sendDoNotTrack: Boolean = false,
    val acceptCookies: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val httpsOnly: Boolean = true,
    val askBeforeDownload: Boolean = false,
    val desktopModeDefault: Boolean = false,
    val pcModeEnabled: Boolean = false,
    val pcOnboardingCompleted: Boolean = true,
    val inputMode: BrowserInputMode = BrowserInputMode.TOUCH_MOBILE,
    val pcPointerMode: PcPointerMode = PcPointerMode.CLASSIC,
    val touchpadSettings: TouchpadSettings = TouchpadSettings(),
    val pcCursorSensitivity: Float = PcModeStore.DEFAULT_SENSITIVITY,
    val pcCursorSizePercent: Int = PcModeStore.DEFAULT_CURSOR_SIZE_PERCENT,
    val pcCursorSizePx: Int = PcModeStore.DEFAULT_CURSOR_SIZE_PX,
    val pageZoomPercent: Int = 100,
    val forceEnableZoom: Boolean = false,
    val preferredLanguage: String = "System default",
    val offerTranslatePages: Boolean = true,
    val autoplayAllowed: Boolean = true,
    val websiteNotificationsEnabled: Boolean = true,
    val notificationSoundEnabled: Boolean = true,
    val notificationVibrationEnabled: Boolean = true,
    val notificationLockScreenVisibility: NotificationLockScreenVisibility = NotificationLockScreenVisibility.PRIVATE,
    val savedSessionUrls: List<String> = emptyList(),
    val customShortcuts: List<HomeShortcut> = DefaultHomeShortcuts,
    val defaultDownloadLocation: String = "Downloads/VEYRA",
    val customDownloadTreeUri: String = "",
    val askWhereToSave: Boolean = false,
    val maxSimultaneousDownloads: Int = 3,
    val downloadOverMobileData: Boolean = true,
    val wifiOnlyDownloads: Boolean = false,
    val autoRetryDownloads: Boolean = true,
    val downloadNotificationsEnabled: Boolean = true,
    val downloadCompletionNotificationsEnabled: Boolean = true,
    val pauseDownloadsOnBatterySaver: Boolean = false,
    val askBeforeLargeDownload: Boolean = false,
    val largeFileThresholdMb: Int = 50,
    val privateDnsConfig: PrivateDnsConfig = PrivateDnsConfig(),
    val adBlockWhitelist: List<WhitelistEntry> = emptyList(),
    val persistedProtectionStats: ProtectionStats = ProtectionStats(),
    val readingModeAppearance: com.example.reader.ReadingModeAppearance = com.example.reader.ReadingModeAppearance()
) {
    val restoreSessionOnStart: Boolean
        get() = startupBehavior == StartupBehavior.RESTORE_LAST_SESSION
}

class BrowserPreferencesRepository(private val context: Context) {

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val STARTUP_BEHAVIOR = stringPreferencesKey("startup_behavior")
        val DEFAULT_HOMEPAGE_URL = stringPreferencesKey("default_homepage_url")
        val SHOW_HOME_BUTTON = booleanPreferencesKey("show_home_button")
        val OPEN_LINKS_IN_NEW_TAB = booleanPreferencesKey("open_links_in_new_tab")
        val TOOLBAR_AT_BOTTOM = booleanPreferencesKey("toolbar_at_bottom")
        val HOME_WALLPAPER = stringPreferencesKey("home_wallpaper")
        val SHOW_SHORTCUTS = booleanPreferencesKey("show_shortcuts_on_home")
        val SHOW_BOOKMARKS = booleanPreferencesKey("show_bookmarks_on_home")
        val TRACKING_PROTECTION = booleanPreferencesKey("tracking_protection_enabled")
        val ACCEPT_COOKIES = booleanPreferencesKey("accept_cookies")
        val BLOCK_THIRD_PARTY_COOKIES = booleanPreferencesKey("block_third_party_cookies")
        val HTTPS_ONLY = booleanPreferencesKey("https_only")
        val ASK_BEFORE_DOWNLOAD = booleanPreferencesKey("ask_before_download")
        val DESKTOP_MODE_DEFAULT = booleanPreferencesKey("desktop_mode_default")
        val PC_MODE_ENABLED = booleanPreferencesKey("pc_mode_enabled")
        val BROWSER_INPUT_MODE = stringPreferencesKey("browser_input_mode")
        val PC_POINTER_MODE = stringPreferencesKey("pc_pointer_mode")
        val PC_CURSOR_SENSITIVITY = floatPreferencesKey("pc_cursor_sensitivity")
        val TP_POINTER_SPEED = floatPreferencesKey("tp_pointer_speed")
        val TP_TAP_TO_CLICK = booleanPreferencesKey("tp_tap_to_click")
        val TP_NATURAL_SCROLLING = booleanPreferencesKey("tp_natural_scrolling")
        val TP_TWO_FINGER_SCROLLING = booleanPreferencesKey("tp_two_finger_scrolling")
        val TP_RIGHT_CLICK_GESTURE = booleanPreferencesKey("tp_right_click_gesture")
        val TP_DRAG_AND_DROP = booleanPreferencesKey("tp_drag_and_drop")
        val TP_SHOW_CLICK_BUTTONS = booleanPreferencesKey("tp_show_click_buttons")
        val TP_THREE_FINGER_HOLD_EXIT = booleanPreferencesKey("tp_three_finger_hold_exit")
        val PC_ONBOARDING_COMPLETED = booleanPreferencesKey("pc_onboarding_completed")
        val PC_CURSOR_SIZE_PERCENT = intPreferencesKey("pc_cursor_size_percent")
        val PC_CURSOR_SIZE_PX = intPreferencesKey("pc_cursor_size_px")
        val PAGE_ZOOM_PERCENT = intPreferencesKey("page_zoom_percent")
        val AUTOPLAY_ALLOWED = booleanPreferencesKey("autoplay_allowed")
        val WEBSITE_NOTIFICATIONS_ENABLED = booleanPreferencesKey("website_notifications_enabled")
        val NOTIFICATION_SOUND = booleanPreferencesKey("notification_sound_enabled")
        val NOTIFICATION_VIBRATION = booleanPreferencesKey("notification_vibration_enabled")
        val NOTIFICATION_LOCK_VISIBILITY = stringPreferencesKey("notification_lock_visibility")
        val SAVED_SESSION_URLS = stringPreferencesKey("saved_session_urls")
        val CUSTOM_SHORTCUTS = stringPreferencesKey("custom_shortcuts_v1")
        val DEFAULT_DOWNLOAD_LOCATION = stringPreferencesKey("default_download_location")
        val CUSTOM_DOWNLOAD_TREE_URI = stringPreferencesKey("custom_download_tree_uri")
        val ASK_WHERE_TO_SAVE = booleanPreferencesKey("ask_where_to_save")
        val MAX_SIMULTANEOUS_DOWNLOADS = intPreferencesKey("max_simultaneous_downloads")
        val DOWNLOAD_OVER_MOBILE_DATA = booleanPreferencesKey("download_over_mobile_data")
        val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
        val AUTO_RETRY_DOWNLOADS = booleanPreferencesKey("auto_retry_downloads")
        val DOWNLOAD_NOTIFICATIONS_ENABLED = booleanPreferencesKey("download_notifications_enabled")
        val DOWNLOAD_COMPLETION_NOTIFICATIONS_ENABLED = booleanPreferencesKey("download_completion_notifications_enabled")
        val PAUSE_DOWNLOADS_ON_BATTERY_SAVER = booleanPreferencesKey("pause_downloads_on_battery_saver")
        val ASK_BEFORE_LARGE_DOWNLOAD = booleanPreferencesKey("ask_before_large_download")
        val LARGE_FILE_THRESHOLD_MB = intPreferencesKey("large_file_threshold_mb")

        // VEYRA Private DNS & Built-in Ad Blocker (stored in existing unified preferences DataStore)
        val PRIVATE_DNS_MODE = stringPreferencesKey("private_dns_mode")
        val PRIVATE_DNS_PRESET = stringPreferencesKey("private_dns_preset")
        val PRIVATE_DNS_CUSTOM_INPUT = stringPreferencesKey("private_dns_custom_input")
        val PRIVATE_DNS_STRICT_DOH = booleanPreferencesKey("private_dns_strict_doh")
        val ADBLOCK_BLOCK_ADS = booleanPreferencesKey("adblock_block_ads")
        val ADBLOCK_BLOCK_TRACKERS = booleanPreferencesKey("adblock_block_trackers")
        val ADBLOCK_BLOCK_ANALYTICS = booleanPreferencesKey("adblock_block_analytics")
        val ADBLOCK_BLOCK_MALICIOUS = booleanPreferencesKey("adblock_block_malicious")
        val ADBLOCK_BLOCK_PHISHING = booleanPreferencesKey("adblock_block_phishing")
        val ADBLOCK_WHITELIST = stringPreferencesKey("adblock_whitelist_v1")
        val ADBLOCK_STATS_ADS = longPreferencesKey("adblock_stats_ads")
        val ADBLOCK_STATS_TRACKERS = longPreferencesKey("adblock_stats_trackers")
        val ADBLOCK_STATS_MALICIOUS = longPreferencesKey("adblock_stats_malicious")
        val ADBLOCK_STATS_TOTAL = longPreferencesKey("adblock_stats_total")

        // Chrome-style Settings expansion keys
        val CUSTOM_SEARCH_ENGINE_URL = stringPreferencesKey("custom_search_engine_url")
        val SAVE_PASSWORDS_ENABLED = booleanPreferencesKey("save_passwords_enabled")
        val AUTOFILL_ENABLED = booleanPreferencesKey("autofill_enabled")
        val HOMEPAGE_ENABLED = booleanPreferencesKey("homepage_enabled")
        val SAFE_BROWSING_LEVEL = stringPreferencesKey("safe_browsing_level")
        val SEND_DO_NOT_TRACK = booleanPreferencesKey("send_do_not_track")
        val FORCE_ENABLE_ZOOM = booleanPreferencesKey("force_enable_zoom")
        val TOOLBAR_SHORTCUT = stringPreferencesKey("toolbar_shortcut")
        val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
        val OFFER_TRANSLATE_PAGES = booleanPreferencesKey("offer_translate_pages")

        // Chrome Reading Mode typography preferences
        val READING_MODE_THEME = stringPreferencesKey("reading_mode_theme")
        val READING_MODE_FONT_FAMILY = stringPreferencesKey("reading_mode_font_family")
        val READING_MODE_FONT_SIZE_PERCENT = intPreferencesKey("reading_mode_font_size_percent")
        val READING_MODE_LINE_SPACING = stringPreferencesKey("reading_mode_line_spacing")
    }

    val preferencesFlow: Flow<BrowserPreferences> = context.veyraPrefsDataStore.data.map { prefs ->
        mapPreferences(prefs)
    }

    private fun mapPreferences(prefs: Preferences): BrowserPreferences {
        return BrowserPreferences(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            accentPreset = prefs[Keys.ACCENT_PRESET]?.let { runCatching { AccentPreset.valueOf(it) }.getOrNull() }
                ?: AccentPreset.ELECTRIC_CYAN,
            searchEngine = SearchEngineType.fromRaw(prefs[Keys.SEARCH_ENGINE]),
            customSearchEngineUrl = prefs[Keys.CUSTOM_SEARCH_ENGINE_URL] ?: "",
            savePasswordsEnabled = prefs[Keys.SAVE_PASSWORDS_ENABLED] ?: true,
            autofillEnabled = prefs[Keys.AUTOFILL_ENABLED] ?: true,
            startupBehavior = prefs[Keys.STARTUP_BEHAVIOR]?.let { runCatching { StartupBehavior.valueOf(it) }.getOrNull() }
                ?: StartupBehavior.RESTORE_LAST_SESSION,
            homepageEnabled = prefs[Keys.HOMEPAGE_ENABLED] ?: true,
            defaultHomepageUrl = prefs[Keys.DEFAULT_HOMEPAGE_URL] ?: "",
            showHomeButton = prefs[Keys.SHOW_HOME_BUTTON] ?: true,
            openLinksInNewTab = prefs[Keys.OPEN_LINKS_IN_NEW_TAB] ?: false,
            toolbarAtBottom = prefs[Keys.TOOLBAR_AT_BOTTOM] ?: false,
            toolbarShortcut = prefs[Keys.TOOLBAR_SHORTCUT]?.let { runCatching { ToolbarShortcutAction.valueOf(it) }.getOrNull() }
                ?: ToolbarShortcutAction.HOME,
            homeWallpaper = prefs[Keys.HOME_WALLPAPER]?.let { runCatching { HomeWallpaper.valueOf(it) }.getOrNull() }
                ?: HomeWallpaper.CLEAN_MINIMAL,
            showShortcutsOnHome = prefs[Keys.SHOW_SHORTCUTS] ?: true,
            showBookmarksOnHome = prefs[Keys.SHOW_BOOKMARKS] ?: true,
            trackingProtectionEnabled = prefs[Keys.TRACKING_PROTECTION] ?: true,
            safeBrowsingLevel = prefs[Keys.SAFE_BROWSING_LEVEL]?.let { runCatching { SafeBrowsingLevel.valueOf(it) }.getOrNull() }
                ?: SafeBrowsingLevel.STANDARD,
            sendDoNotTrack = prefs[Keys.SEND_DO_NOT_TRACK] ?: false,
            acceptCookies = prefs[Keys.ACCEPT_COOKIES] ?: true,
            blockThirdPartyCookies = prefs[Keys.BLOCK_THIRD_PARTY_COOKIES] ?: true,
            httpsOnly = prefs[Keys.HTTPS_ONLY] ?: true,
            askBeforeDownload = prefs[Keys.ASK_BEFORE_DOWNLOAD] ?: false,
            desktopModeDefault = prefs[Keys.DESKTOP_MODE_DEFAULT] ?: false,
            pcModeEnabled = if (com.example.FeatureFlags.isPcModeEnabled) {
                prefs[Keys.PC_MODE_ENABLED] ?: PcModeStore.isPcModeEnabled(context)
            } else {
                false
            },
            pcOnboardingCompleted = prefs[Keys.PC_ONBOARDING_COMPLETED] ?: PcModeStore.isPcOnboardingCompleted(context),
            inputMode = run {
                if (!com.example.FeatureFlags.isPcModeEnabled) {
                    return@run BrowserInputMode.TOUCH_MOBILE
                }
                val pcEnabled = prefs[Keys.PC_MODE_ENABLED] ?: PcModeStore.isPcModeEnabled(context)
                val ptrMode = prefs[Keys.PC_POINTER_MODE]?.let { PcPointerMode.fromRaw(it) }
                    ?: PcModeStore.getPointerMode(context)
                val raw = prefs[Keys.BROWSER_INPUT_MODE] ?: PcModeStore.getInputMode(context).storageKey
                BrowserInputMode.resolve(raw, pcEnabled, ptrMode)
            },
            pcPointerMode = prefs[Keys.PC_POINTER_MODE]?.let { PcPointerMode.fromRaw(it) }
                ?: PcModeStore.getPointerMode(context),
            touchpadSettings = run {
                val fallback = PcModeStore.getTouchpadSettings(context)
                TouchpadSettings(
                    pointerSpeed = prefs[Keys.TP_POINTER_SPEED] ?: fallback.pointerSpeed,
                    pointerSensitivity = prefs[Keys.PC_CURSOR_SENSITIVITY] ?: fallback.pointerSensitivity,
                    tapToClick = prefs[Keys.TP_TAP_TO_CLICK] ?: fallback.tapToClick,
                    naturalScrolling = prefs[Keys.TP_NATURAL_SCROLLING] ?: fallback.naturalScrolling,
                    twoFingerScrolling = prefs[Keys.TP_TWO_FINGER_SCROLLING] ?: fallback.twoFingerScrolling,
                    rightClickGesture = prefs[Keys.TP_RIGHT_CLICK_GESTURE] ?: fallback.rightClickGesture,
                    dragAndDrop = prefs[Keys.TP_DRAG_AND_DROP] ?: fallback.dragAndDrop,
                    showClickButtons = prefs[Keys.TP_SHOW_CLICK_BUTTONS] ?: fallback.showClickButtons,
                    threeFingerHoldExit = prefs[Keys.TP_THREE_FINGER_HOLD_EXIT] ?: fallback.threeFingerHoldExit
                ).sanitized()
            },
            pcCursorSensitivity = (prefs[Keys.PC_CURSOR_SENSITIVITY]
                ?: PcModeStore.getCursorSensitivity(context))
                .coerceIn(PcModeStore.MIN_SENSITIVITY, PcModeStore.MAX_SENSITIVITY),
            pcCursorSizePercent = (prefs[Keys.PC_CURSOR_SIZE_PERCENT]
                ?: PcModeStore.getCursorSizePercent(context))
                .coerceIn(PcModeStore.MIN_CURSOR_SIZE_PERCENT, PcModeStore.MAX_CURSOR_SIZE_PERCENT),
            pcCursorSizePx = (prefs[Keys.PC_CURSOR_SIZE_PX]
                ?: PcModeStore.getCursorSizePx(context))
                .coerceIn(PcModeStore.MIN_CURSOR_SIZE_PX, PcModeStore.MAX_CURSOR_SIZE_PX),
            pageZoomPercent = (prefs[Keys.PAGE_ZOOM_PERCENT] ?: 100).coerceIn(50, 200),
            forceEnableZoom = prefs[Keys.FORCE_ENABLE_ZOOM] ?: false,
            preferredLanguage = prefs[Keys.PREFERRED_LANGUAGE]?.ifBlank { "System default" } ?: "System default",
            offerTranslatePages = prefs[Keys.OFFER_TRANSLATE_PAGES] ?: true,
            autoplayAllowed = prefs[Keys.AUTOPLAY_ALLOWED] ?: true,
            websiteNotificationsEnabled = prefs[Keys.WEBSITE_NOTIFICATIONS_ENABLED] ?: true,
            notificationSoundEnabled = prefs[Keys.NOTIFICATION_SOUND] ?: true,
            notificationVibrationEnabled = prefs[Keys.NOTIFICATION_VIBRATION] ?: true,
            notificationLockScreenVisibility = prefs[Keys.NOTIFICATION_LOCK_VISIBILITY]
                ?.let { runCatching { NotificationLockScreenVisibility.valueOf(it) }.getOrNull() }
                ?: NotificationLockScreenVisibility.PRIVATE,
            savedSessionUrls = prefs[Keys.SAVED_SESSION_URLS]
                ?.lines()
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?: emptyList(),
            customShortcuts = parseShortcuts(prefs[Keys.CUSTOM_SHORTCUTS]),
            defaultDownloadLocation = prefs[Keys.DEFAULT_DOWNLOAD_LOCATION]?.ifBlank { "Downloads/VEYRA" } ?: "Downloads/VEYRA",
            customDownloadTreeUri = prefs[Keys.CUSTOM_DOWNLOAD_TREE_URI] ?: "",
            askWhereToSave = prefs[Keys.ASK_WHERE_TO_SAVE] ?: false,
            maxSimultaneousDownloads = (prefs[Keys.MAX_SIMULTANEOUS_DOWNLOADS] ?: 3).coerceIn(1, 5),
            downloadOverMobileData = prefs[Keys.DOWNLOAD_OVER_MOBILE_DATA] ?: true,
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY_DOWNLOADS] ?: false,
            autoRetryDownloads = prefs[Keys.AUTO_RETRY_DOWNLOADS] ?: true,
            downloadNotificationsEnabled = prefs[Keys.DOWNLOAD_NOTIFICATIONS_ENABLED] ?: true,
            downloadCompletionNotificationsEnabled = prefs[Keys.DOWNLOAD_COMPLETION_NOTIFICATIONS_ENABLED] ?: true,
            pauseDownloadsOnBatterySaver = prefs[Keys.PAUSE_DOWNLOADS_ON_BATTERY_SAVER] ?: false,
            askBeforeLargeDownload = prefs[Keys.ASK_BEFORE_LARGE_DOWNLOAD] ?: false,
            largeFileThresholdMb = (prefs[Keys.LARGE_FILE_THRESHOLD_MB] ?: 50).coerceIn(10, 1024),
            privateDnsConfig = PrivateDnsConfig(
                mode = prefs[Keys.PRIVATE_DNS_MODE]?.let { runCatching { PrivateDnsMode.valueOf(it) }.getOrNull() }
                    ?: PrivateDnsMode.AUTOMATIC,
                selectedPreset = prefs[Keys.PRIVATE_DNS_PRESET]?.let { runCatching { DnsProviderPreset.valueOf(it) }.getOrNull() }
                    ?: DnsProviderPreset.ADGUARD_DEFAULT,
                customProviderInput = prefs[Keys.PRIVATE_DNS_CUSTOM_INPUT] ?: "",
                strictDohOnly = prefs[Keys.PRIVATE_DNS_STRICT_DOH] ?: false,
                blockAds = prefs[Keys.ADBLOCK_BLOCK_ADS] ?: true,
                blockTrackers = prefs[Keys.ADBLOCK_BLOCK_TRACKERS] ?: true,
                blockAnalytics = prefs[Keys.ADBLOCK_BLOCK_ANALYTICS] ?: true,
                blockMalicious = prefs[Keys.ADBLOCK_BLOCK_MALICIOUS] ?: true,
                blockPhishing = prefs[Keys.ADBLOCK_BLOCK_PHISHING] ?: true
            ),
            adBlockWhitelist = parseWhitelist(prefs[Keys.ADBLOCK_WHITELIST]),
            persistedProtectionStats = ProtectionStats(
                adsBlocked = (prefs[Keys.ADBLOCK_STATS_ADS] ?: 0L).coerceAtLeast(0L),
                trackersBlocked = (prefs[Keys.ADBLOCK_STATS_TRACKERS] ?: 0L).coerceAtLeast(0L),
                maliciousBlocked = (prefs[Keys.ADBLOCK_STATS_MALICIOUS] ?: 0L).coerceAtLeast(0L),
                totalBlocked = (prefs[Keys.ADBLOCK_STATS_TOTAL] ?: 0L).coerceAtLeast(0L)
            ),
            readingModeAppearance = com.example.reader.ReadingModeAppearance(
                theme = com.example.reader.ReadingModeTheme.fromRaw(prefs[Keys.READING_MODE_THEME]),
                fontFamily = com.example.reader.ReadingModeFontFamily.fromRaw(prefs[Keys.READING_MODE_FONT_FAMILY]),
                fontSizePercent = (prefs[Keys.READING_MODE_FONT_SIZE_PERCENT]
                    ?: com.example.reader.ReadingModeAppearance.DEFAULT_FONT_SIZE_PERCENT)
                    .coerceIn(
                        com.example.reader.ReadingModeAppearance.MIN_FONT_SIZE_PERCENT,
                        com.example.reader.ReadingModeAppearance.MAX_FONT_SIZE_PERCENT
                    ),
                lineSpacing = com.example.reader.ReadingModeLineSpacing.fromRaw(prefs[Keys.READING_MODE_LINE_SPACING])
            )
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.veyraPrefsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.veyraPrefsDataStore.edit { it[Keys.ACCENT_PRESET] = preset.name }
    }

    suspend fun setSearchEngine(engine: SearchEngineType) {
        context.veyraPrefsDataStore.edit { it[Keys.SEARCH_ENGINE] = engine.name }
    }

    suspend fun setStartupBehavior(behavior: StartupBehavior) {
        context.veyraPrefsDataStore.edit { it[Keys.STARTUP_BEHAVIOR] = behavior.name }
    }

    suspend fun setDefaultHomepageUrl(url: String) {
        context.veyraPrefsDataStore.edit { it[Keys.DEFAULT_HOMEPAGE_URL] = url.trim() }
    }

    suspend fun setShowHomeButton(show: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.SHOW_HOME_BUTTON] = show }
    }

    suspend fun setOpenLinksInNewTab(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.OPEN_LINKS_IN_NEW_TAB] = enabled }
    }

    suspend fun setToolbarAtBottom(atBottom: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.TOOLBAR_AT_BOTTOM] = atBottom }
    }

    suspend fun setHomeWallpaper(wallpaper: HomeWallpaper) {
        context.veyraPrefsDataStore.edit { it[Keys.HOME_WALLPAPER] = wallpaper.name }
    }

    suspend fun setShowShortcutsOnHome(show: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.SHOW_SHORTCUTS] = show }
    }

    suspend fun setShowBookmarksOnHome(show: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.SHOW_BOOKMARKS] = show }
    }

    suspend fun setTrackingProtectionEnabled(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.TRACKING_PROTECTION] = enabled }
    }

    suspend fun setAcceptCookies(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.ACCEPT_COOKIES] = enabled }
    }

    suspend fun setBlockThirdPartyCookies(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.BLOCK_THIRD_PARTY_COOKIES] = enabled }
    }

    suspend fun setHttpsOnly(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.HTTPS_ONLY] = enabled }
    }

    suspend fun setAskBeforeDownload(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.ASK_BEFORE_DOWNLOAD] = enabled }
    }

    suspend fun setDesktopModeDefault(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.DESKTOP_MODE_DEFAULT] = enabled }
    }

    suspend fun setPcModeEnabled(enabled: Boolean) {
        PcModeStore.setPcModeEnabled(context, enabled)
        val resolvedInputMode = PcModeStore.getInputMode(context)
        context.veyraPrefsDataStore.edit {
            it[Keys.PC_MODE_ENABLED] = enabled
            it[Keys.BROWSER_INPUT_MODE] = resolvedInputMode.storageKey
        }
    }

    suspend fun setInputMode(mode: BrowserInputMode) {
        PcModeStore.setInputMode(context, mode)
        context.veyraPrefsDataStore.edit {
            it[Keys.BROWSER_INPUT_MODE] = mode.storageKey
            it[Keys.PC_MODE_ENABLED] = mode.requiresPcMode
            if (mode.requiresPcMode) {
                it[Keys.PC_POINTER_MODE] = mode.toCompatiblePointerMode().storageKey
            }
        }
    }

    suspend fun setTouchpadSettings(settings: TouchpadSettings) {
        val clean = settings.sanitized()
        PcModeStore.setTouchpadSettings(context, clean)
        context.veyraPrefsDataStore.edit {
            it[Keys.TP_POINTER_SPEED] = clean.pointerSpeed
            it[Keys.PC_CURSOR_SENSITIVITY] = clean.pointerSensitivity
            it[Keys.TP_TAP_TO_CLICK] = clean.tapToClick
            it[Keys.TP_NATURAL_SCROLLING] = clean.naturalScrolling
            it[Keys.TP_TWO_FINGER_SCROLLING] = clean.twoFingerScrolling
            it[Keys.TP_RIGHT_CLICK_GESTURE] = clean.rightClickGesture
            it[Keys.TP_DRAG_AND_DROP] = clean.dragAndDrop
            it[Keys.TP_SHOW_CLICK_BUTTONS] = clean.showClickButtons
            it[Keys.TP_THREE_FINGER_HOLD_EXIT] = clean.threeFingerHoldExit
        }
    }

    suspend fun setPcOnboardingCompleted(completed: Boolean) {
        PcModeStore.setPcOnboardingCompleted(context, completed)
        context.veyraPrefsDataStore.edit {
            it[Keys.PC_ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun setPcPointerMode(mode: PcPointerMode) {
        PcModeStore.setPointerMode(context, mode)
        val syncedInput = PcModeStore.getInputMode(context)
        context.veyraPrefsDataStore.edit {
            it[Keys.PC_POINTER_MODE] = mode.storageKey
            it[Keys.BROWSER_INPUT_MODE] = syncedInput.storageKey
        }
    }

    suspend fun setPcCursorSensitivity(sensitivity: Float) {
        val clamped = sensitivity.coerceIn(PcModeStore.MIN_SENSITIVITY, PcModeStore.MAX_SENSITIVITY)
        PcModeStore.setCursorSensitivity(context, clamped)
        context.veyraPrefsDataStore.edit { it[Keys.PC_CURSOR_SENSITIVITY] = clamped }
    }

    suspend fun setPcCursorSizePercent(percent: Int) {
        val clamped = percent.coerceIn(PcModeStore.MIN_CURSOR_SIZE_PERCENT, PcModeStore.MAX_CURSOR_SIZE_PERCENT)
        PcModeStore.setCursorSizePercent(context, clamped)
        context.veyraPrefsDataStore.edit { it[Keys.PC_CURSOR_SIZE_PERCENT] = clamped }
    }

    suspend fun setPcCursorSizePx(sizePx: Int) {
        val clamped = sizePx.coerceIn(PcModeStore.MIN_CURSOR_SIZE_PX, PcModeStore.MAX_CURSOR_SIZE_PX)
        PcModeStore.setCursorSizePx(context, clamped)
        context.veyraPrefsDataStore.edit { it[Keys.PC_CURSOR_SIZE_PX] = clamped }
    }

    suspend fun setPageZoomPercent(percent: Int) {
        context.veyraPrefsDataStore.edit { it[Keys.PAGE_ZOOM_PERCENT] = percent.coerceIn(50, 200) }
    }

    suspend fun setCustomSearchEngineUrl(url: String) {
        context.veyraPrefsDataStore.edit { it[Keys.CUSTOM_SEARCH_ENGINE_URL] = url.trim() }
    }

    suspend fun setSavePasswordsEnabled(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.SAVE_PASSWORDS_ENABLED] = enabled }
    }

    suspend fun setAutofillEnabled(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.AUTOFILL_ENABLED] = enabled }
    }

    suspend fun setHomepageEnabled(enabled: Boolean) {
        context.veyraPrefsDataStore.edit {
            it[Keys.HOMEPAGE_ENABLED] = enabled
            it[Keys.SHOW_HOME_BUTTON] = enabled
        }
    }

    suspend fun setSafeBrowsingLevel(level: SafeBrowsingLevel) {
        context.veyraPrefsDataStore.edit { it[Keys.SAFE_BROWSING_LEVEL] = level.name }
    }

    suspend fun setSendDoNotTrack(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.SEND_DO_NOT_TRACK] = enabled }
    }

    suspend fun setForceEnableZoom(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.FORCE_ENABLE_ZOOM] = enabled }
    }

    suspend fun setToolbarShortcut(action: ToolbarShortcutAction) {
        context.veyraPrefsDataStore.edit { it[Keys.TOOLBAR_SHORTCUT] = action.name }
    }

    suspend fun setPreferredLanguage(language: String) {
        context.veyraPrefsDataStore.edit { it[Keys.PREFERRED_LANGUAGE] = language.trim().ifBlank { "System default" } }
    }

    suspend fun setOfferTranslatePages(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.OFFER_TRANSLATE_PAGES] = enabled }
    }

    suspend fun resetAllSettingsToDefaults() {
        context.veyraPrefsDataStore.edit { prefs ->
            val onboardingDone = prefs[Keys.ONBOARDING_COMPLETED] ?: true
            prefs.clear()
            prefs[Keys.ONBOARDING_COMPLETED] = onboardingDone
        }
    }

    suspend fun setAutoplayAllowed(allowed: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.AUTOPLAY_ALLOWED] = allowed }
    }

    suspend fun setWebsiteNotificationsEnabled(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.WEBSITE_NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setNotificationSoundEnabled(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.NOTIFICATION_SOUND] = enabled }
    }

    suspend fun setNotificationVibrationEnabled(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.NOTIFICATION_VIBRATION] = enabled }
    }

    suspend fun setNotificationLockScreenVisibility(visibility: NotificationLockScreenVisibility) {
        context.veyraPrefsDataStore.edit { it[Keys.NOTIFICATION_LOCK_VISIBILITY] = visibility.name }
    }

    suspend fun saveNormalSessionUrls(urls: List<String>) {
        val clean = urls.map { it.trim() }.filter { it.isNotBlank() }.take(15).joinToString("\n")
        context.veyraPrefsDataStore.edit { it[Keys.SAVED_SESSION_URLS] = clean }
    }

    suspend fun saveCustomShortcuts(shortcuts: List<HomeShortcut>) {
        val serialized = shortcuts.joinToString("\n") { shortcut ->
            val safeTitle = shortcut.title.replace("|", " ").replace("\n", " ").trim()
            val safeUrl = shortcut.url.replace("|", "").replace("\n", "").trim()
            val safeFavicon = shortcut.faviconUrl?.replace("|", "")?.replace("\n", "")?.trim().orEmpty()
            if (safeFavicon.isNotBlank()) "$safeTitle|$safeUrl|$safeFavicon" else "$safeTitle|$safeUrl"
        }
        context.veyraPrefsDataStore.edit { it[Keys.CUSTOM_SHORTCUTS] = serialized }
    }

    suspend fun setDefaultDownloadLocation(label: String, treeUri: String = "") {
        context.veyraPrefsDataStore.edit {
            it[Keys.DEFAULT_DOWNLOAD_LOCATION] = label.trim().ifBlank { "Downloads/VEYRA" }
            it[Keys.CUSTOM_DOWNLOAD_TREE_URI] = treeUri.trim()
        }
    }

    suspend fun setAskWhereToSave(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.ASK_WHERE_TO_SAVE] = enabled }
    }

    suspend fun setMaxSimultaneousDownloads(count: Int) {
        context.veyraPrefsDataStore.edit { it[Keys.MAX_SIMULTANEOUS_DOWNLOADS] = count.coerceIn(1, 5) }
    }

    suspend fun setDownloadOverMobileData(enabled: Boolean) {
        context.veyraPrefsDataStore.edit {
            it[Keys.DOWNLOAD_OVER_MOBILE_DATA] = enabled
            if (!enabled) {
                it[Keys.WIFI_ONLY_DOWNLOADS] = true
            }
        }
    }

    suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        context.veyraPrefsDataStore.edit {
            it[Keys.WIFI_ONLY_DOWNLOADS] = enabled
            if (enabled) {
                it[Keys.DOWNLOAD_OVER_MOBILE_DATA] = false
            }
        }
    }

    suspend fun setAutoRetryDownloads(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.AUTO_RETRY_DOWNLOADS] = enabled }
    }

    suspend fun setDownloadNotificationsEnabled(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.DOWNLOAD_NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setDownloadCompletionNotificationsEnabled(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.DOWNLOAD_COMPLETION_NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setPauseDownloadsOnBatterySaver(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.PAUSE_DOWNLOADS_ON_BATTERY_SAVER] = enabled }
    }

    suspend fun setAskBeforeLargeDownload(enabled: Boolean) {
        context.veyraPrefsDataStore.edit { it[Keys.ASK_BEFORE_LARGE_DOWNLOAD] = enabled }
    }

    suspend fun setLargeFileThresholdMb(thresholdMb: Int) {
        context.veyraPrefsDataStore.edit { it[Keys.LARGE_FILE_THRESHOLD_MB] = thresholdMb.coerceIn(10, 1024) }
    }

    suspend fun savePrivateDnsConfig(config: PrivateDnsConfig) {
        context.veyraPrefsDataStore.edit { prefs ->
            prefs[Keys.PRIVATE_DNS_MODE] = config.mode.name
            prefs[Keys.PRIVATE_DNS_PRESET] = config.selectedPreset.name
            prefs[Keys.PRIVATE_DNS_CUSTOM_INPUT] = config.customProviderInput.trim()
            prefs[Keys.PRIVATE_DNS_STRICT_DOH] = config.strictDohOnly
            prefs[Keys.ADBLOCK_BLOCK_ADS] = config.blockAds
            prefs[Keys.ADBLOCK_BLOCK_TRACKERS] = config.blockTrackers
            prefs[Keys.ADBLOCK_BLOCK_ANALYTICS] = config.blockAnalytics
            prefs[Keys.ADBLOCK_BLOCK_MALICIOUS] = config.blockMalicious
            prefs[Keys.ADBLOCK_BLOCK_PHISHING] = config.blockPhishing
        }
    }

    suspend fun saveAdBlockWhitelist(entries: List<WhitelistEntry>) {
        val serialized = entries.joinToString("\n") { entry ->
            val safeDomain = entry.domain.replace("|", "").replace("\n", "").trim().lowercase()
            val exp = entry.expiresAt ?: 0L
            "$safeDomain|${entry.addedAt}|$exp"
        }
        context.veyraPrefsDataStore.edit { it[Keys.ADBLOCK_WHITELIST] = serialized }
    }

    suspend fun saveProtectionStats(stats: ProtectionStats) {
        context.veyraPrefsDataStore.edit { prefs ->
            prefs[Keys.ADBLOCK_STATS_ADS] = stats.adsBlocked.coerceAtLeast(0L)
            prefs[Keys.ADBLOCK_STATS_TRACKERS] = stats.trackersBlocked.coerceAtLeast(0L)
            prefs[Keys.ADBLOCK_STATS_MALICIOUS] = stats.maliciousBlocked.coerceAtLeast(0L)
            prefs[Keys.ADBLOCK_STATS_TOTAL] = stats.totalBlocked.coerceAtLeast(0L)
        }
    }

    suspend fun setReadingModeTheme(theme: com.example.reader.ReadingModeTheme) {
        context.veyraPrefsDataStore.edit { it[Keys.READING_MODE_THEME] = theme.name }
    }

    suspend fun setReadingModeFontFamily(fontFamily: com.example.reader.ReadingModeFontFamily) {
        context.veyraPrefsDataStore.edit { it[Keys.READING_MODE_FONT_FAMILY] = fontFamily.name }
    }

    suspend fun setReadingModeFontSizePercent(percent: Int) {
        val clamped = percent.coerceIn(
            com.example.reader.ReadingModeAppearance.MIN_FONT_SIZE_PERCENT,
            com.example.reader.ReadingModeAppearance.MAX_FONT_SIZE_PERCENT
        )
        context.veyraPrefsDataStore.edit { it[Keys.READING_MODE_FONT_SIZE_PERCENT] = clamped }
    }

    suspend fun setReadingModeLineSpacing(lineSpacing: com.example.reader.ReadingModeLineSpacing) {
        context.veyraPrefsDataStore.edit { it[Keys.READING_MODE_LINE_SPACING] = lineSpacing.name }
    }

    companion object {
        internal fun parseShortcuts(raw: String?): List<HomeShortcut> {
            if (raw == null) return DefaultHomeShortcuts
            if (raw.isBlank()) return emptyList()
            return raw.lines().mapNotNull { line ->
                val parts = line.split("|", limit = 3)
                if (parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    val favicon = parts.getOrNull(2)?.trim()?.takeIf { it.isNotBlank() }
                    HomeShortcut(
                        title = parts[0].trim(),
                        url = parts[1].trim(),
                        faviconUrl = favicon
                    )
                } else {
                    null
                }
            }
        }

        internal fun parseWhitelist(raw: String?): List<WhitelistEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.lines().mapNotNull { line ->
                val parts = line.split("|")
                val domain = parts.getOrNull(0)?.trim()?.lowercase().orEmpty()
                if (domain.isBlank()) return@mapNotNull null
                val addedAt = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                val rawExpires = parts.getOrNull(2)?.toLongOrNull() ?: 0L
                WhitelistEntry(
                    domain = domain,
                    addedAt = addedAt,
                    expiresAt = rawExpires.takeIf { it > 0L }
                )
            }
        }
    }
}
