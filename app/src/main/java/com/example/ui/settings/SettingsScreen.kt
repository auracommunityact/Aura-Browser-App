package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewCompact
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.browser.GeckoEngineInfo
import com.example.browser.PasskeyCapabilityReport
import com.example.browser.WebAuthDiagnostics
import com.example.designsystem.VeyraLogoMark
import com.example.ui.pcmode.drawDesktopArrowPointer
import com.example.designsystem.VeyraPrimaryButton
import com.example.designsystem.VeyraSettingsItem
import com.example.designsystem.VeyraTopBar
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumFeature
import com.example.privacy.ClearDataOptions
import com.example.search.SearchEngineType
import com.example.settings.AccentPreset
import com.example.settings.BrowserInputMode
import com.example.settings.BrowserPreferences
import com.example.settings.HomeWallpaper
import com.example.settings.PcModeStore
import com.example.settings.PcPointerMode
import com.example.settings.StartupBehavior
import com.example.settings.ThemeMode
import com.example.ui.premium.PremiumCrownBadge
import com.example.ui.premium.VeyraPremiumEntryCard
import com.example.ui.theme.AccentAzureDark
import com.example.ui.theme.AccentCyanDark
import com.example.ui.theme.AccentTealDark
import com.example.ui.theme.AccentVioletDark
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraErrorRed
import java.util.Locale
import kotlin.math.roundToInt

private data class SearchableSettingRow(
    val entry: SettingsSearchEntry,
    val content: @Composable () -> Unit
)

private enum class SettingsDialogType {
    NONE,
    SEARCH_ENGINE,
    STARTUP_BEHAVIOR,
    DEFAULT_HOMEPAGE,
    THEME_MODE,
    ACCENT_COLOR,
    WALLPAPER,
    PAGE_ZOOM,
    DOWNLOAD_LOCATION,
    MAX_SIMULTANEOUS_DOWNLOADS,
    LARGE_FILE_THRESHOLD,
    CLEAR_DATA,
    BROWSER_INPUT_MODE,
    PC_POINTER_MODE,
    PC_CURSOR_SIZE,
    PC_CURSOR_SENSITIVITY,
    PASSKEYS_AND_AUTOFILL,
    ENGINE_INFO,
    DEBUG_INFO,
    OPEN_SOURCE,
    PRIVACY_POLICY,
    TERMS,
    CONTACT_SUPPORT
}

@Composable
fun SettingsScreen(
    preferences: BrowserPreferences,
    engineInfo: GeckoEngineInfo,
    passkeyCapabilities: PasskeyCapabilityReport? = null,
    unreadNotificationCount: Int,
    accountTitle: String? = null,
    accountSubtitle: String? = null,
    onOpenAccount: () -> Unit = {},
    onSearchEngineSelected: (SearchEngineType) -> Unit,
    onStartupBehaviorSelected: (StartupBehavior) -> Unit,
    onDefaultHomepageSaved: (String) -> Unit,
    onShowHomeButtonChanged: (Boolean) -> Unit = {},
    onOpenLinksInNewTabChanged: (Boolean) -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onAccentPresetSelected: (AccentPreset) -> Unit,
    onHomeWallpaperSelected: (HomeWallpaper) -> Unit,
    onShowShortcutsChanged: (Boolean) -> Unit,
    onShowBookmarksOnHomeChanged: (Boolean) -> Unit,
    onTrackingProtectionChanged: (Boolean) -> Unit,
    onHttpsOnlyChanged: (Boolean) -> Unit,
    onAcceptCookiesChanged: (Boolean) -> Unit,
    onBlockThirdPartyCookiesChanged: (Boolean) -> Unit,
    onDesktopModeDefaultChanged: (Boolean) -> Unit,
    onPcModeToggled: (Boolean) -> Unit = {},
    onInputModeSelected: (BrowserInputMode) -> Unit = {},
    onPcPointerModeSelected: (PcPointerMode) -> Unit = {},
    onPcCursorSizePxChanged: (Int) -> Unit = {},
    onPcCursorSensitivityChanged: (Float) -> Unit = {},
    onPageZoomChanged: (Int) -> Unit,
    onAskBeforeDownloadChanged: (Boolean) -> Unit,
    onAutoplayAllowedChanged: (Boolean) -> Unit,
    onDefaultDownloadLocationSelected: (String) -> Unit = {},
    onPickCustomDownloadFolder: () -> Unit = {},
    onAskWhereToSaveChanged: (Boolean) -> Unit = {},
    onMaxSimultaneousDownloadsChanged: (Int) -> Unit = {},
    onDownloadOverMobileDataChanged: (Boolean) -> Unit = {},
    onWifiOnlyDownloadsChanged: (Boolean) -> Unit = {},
    onAutoRetryDownloadsChanged: (Boolean) -> Unit = {},
    onDownloadNotificationsChanged: (Boolean) -> Unit = {},
    onDownloadCompletionNotificationsChanged: (Boolean) -> Unit = {},
    onPauseDownloadsOnBatterySaverChanged: (Boolean) -> Unit = {},
    onAskBeforeLargeDownloadChanged: (Boolean) -> Unit = {},
    onLargeFileThresholdMbChanged: (Int) -> Unit = {},
    onClearCompletedDownloads: () -> Unit = {},
    onClearBrowsingData: (ClearDataOptions) -> Unit,
    onClearCacheOnly: () -> Unit,
    onOpenNewPrivateTab: () -> Unit,
    isPrivateModeActive: Boolean = false,
    incognitoTabCount: Int = 0,
    onTogglePrivateMode: (Boolean) -> Unit = { if (it) onOpenNewPrivateTab() },
    onEndIncognitoSession: () -> Unit = {},
    onOpenSystemDownloads: () -> Unit,
    onOpenAutofillSettings: () -> Unit = {},
    onOpenWebsitePermissions: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenNotificationCenter: () -> Unit,
    adBlockerStatusSummary: String = "Automatic • AdGuard DNS",
    adBlockerTrailingBadge: String = "On",
    onOpenPrivateDnsAdBlocker: () -> Unit = {},
    ghostModeSummary: String = "Ghost Shield • Self-Destruct • Isolated Identities • Ghost Lock",
    privateStorageSummary: String = "Permanent AES-256 encrypted storage • Android Files integrated",
    onOpenGhostControlCenter: () -> Unit = {},
    onOpenPrivateStorage: () -> Unit = {},
    premiumEntitlement: PremiumEntitlementSnapshot = PremiumEntitlementSnapshot(),
    onOpenPremium: (PremiumFeature?) -> Unit = {},
    onBack: () -> Unit
) {
    val isPremiumLocked = !premiumEntitlement.isPremiumUnlocked()
    val focusManager = LocalFocusManager.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeDialog by remember { mutableStateOf(SettingsDialogType.NONE) }

    BackHandler {
        if (searchQuery.isNotEmpty()) {
            searchQuery = ""
            focusManager.clearFocus()
        } else {
            onBack()
        }
    }

    val pcModeTitle = stringResource(R.string.pc_mode_title)
    val pcModeSubtitle = stringResource(R.string.pc_mode_subtitle)
    val privateDnsTitle = stringResource(R.string.private_dns_screen_title)
    val passkeysTitle = stringResource(R.string.passkeys_and_autofill_title)
    val passkeysSubtitle = passkeyCapabilities?.summaryLabel
        ?: stringResource(R.string.passkeys_and_autofill_subtitle)
    val downloadsSection = stringResource(R.string.download_settings_section)
    val accountResolvedTitle = accountTitle?.ifBlank { null } ?: "Sign in to VEYRA"
    val accountResolvedSubtitle = accountSubtitle?.ifBlank { null }
        ?: "Continue with Google or Email • Guest browsing remains available"
    val locationLabel = when (preferences.defaultDownloadLocation) {
        "custom" -> if (preferences.customDownloadTreeUri.isNotBlank()) "Custom Folder (SAF)" else "Downloads / VEYRA"
        "app_private" -> "App-Scoped Downloads"
        else -> "Downloads / VEYRA"
    }
    val notificationsSubtitle = if (unreadNotificationCount > 0) {
        "$unreadNotificationCount unread alerts"
    } else {
        "Channel & per-site alerts"
    }

    val allSettings = buildList {
        // 0. PC MODE (Temporarily hidden for v1.0.0 release via FeatureFlags.PC_MODE_ENABLED)
        if (com.example.FeatureFlags.isPcModeEnabled) {
            add(
                SearchableSettingRow(
                    entry = SettingsSearchEntry(
                        id = "pc_mode",
                        section = "PC MODE",
                        title = pcModeTitle,
                        subtitle = pcModeSubtitle,
                        keywords = "pc mode pcmode ubuntu desktop xfce linux computer virtual mouse cursor trackpad landscape 1280px fullscreen"
                    )
                ) {
                    VeyraSettingsItem(
                        icon = Icons.Default.Computer,
                        title = pcModeTitle,
                        subtitle = pcModeSubtitle,
                        checked = preferences.pcModeEnabled,
                        onCheckedChange = onPcModeToggled,
                        modifier = Modifier.testTag("settings_pc_mode_toggle")
                    )
                }
            )
            add(
                SearchableSettingRow(
                    entry = SettingsSearchEntry(
                        id = "browser_input_mode",
                        section = "PC MODE",
                        title = "Input Control Mode",
                        subtitle = preferences.inputMode.shortDescription,
                        keywords = "input mode touch pc touchscreen virtual touchpad external mouse bluetooth usb four mode"
                    )
                ) {
                    VeyraSettingsItem(
                        icon = Icons.Default.Mouse,
                        title = "Input Control Mode",
                        subtitle = preferences.inputMode.shortDescription,
                        trailingText = preferences.inputMode.shortLabel,
                        onClick = { activeDialog = SettingsDialogType.BROWSER_INPUT_MODE },
                        modifier = Modifier.testTag("settings_browser_input_mode")
                    )
                }
            )
            add(
                SearchableSettingRow(
                    entry = SettingsSearchEntry(
                        id = "pc_pointer_mode",
                        section = "PC MODE",
                        title = "PC Pointer / Cursor Mode",
                        subtitle = preferences.pcPointerMode.shortDescription,
                        keywords = "pointer cursor mode normal classic advance trackpad mouse touchpad gesture"
                    )
                ) {
                    VeyraSettingsItem(
                        icon = Icons.Default.Mouse,
                        title = "PC Pointer / Cursor Mode",
                        subtitle = preferences.pcPointerMode.shortDescription,
                        trailingText = preferences.pcPointerMode.label,
                        onClick = { activeDialog = SettingsDialogType.PC_POINTER_MODE },
                        modifier = Modifier.testTag("settings_pc_pointer_mode")
                    )
                }
            )
            add(
                SearchableSettingRow(
                    entry = SettingsSearchEntry(
                        id = "pc_cursor_size",
                        section = "PC MODE",
                        title = "PC Arrow Size",
                        subtitle = "Virtual cursor scale (16px – 48px, default 24px) with live preview",
                        keywords = "pc arrow size cursor scale pointer size mouse arrow 16px 24px 48px"
                    )
                ) {
                    VeyraSettingsItem(
                        icon = Icons.Default.Mouse,
                        title = "PC Arrow Size",
                        subtitle = "Virtual cursor scale (16px – 48px • Default 24px)",
                        trailingText = "${preferences.pcCursorSizePx}px",
                        onClick = { activeDialog = SettingsDialogType.PC_CURSOR_SIZE },
                        modifier = Modifier.testTag("settings_pc_arrow_size")
                    )
                }
            )
            add(
                SearchableSettingRow(
                    entry = SettingsSearchEntry(
                        id = "pc_cursor_sensitivity",
                        section = "PC MODE",
                        title = "PC Cursor Sensitivity",
                        subtitle = "Speed multiplier for Classic Trackpad & Advance full-screen touchpad",
                        keywords = "cursor sensitivity speed mouse trackpad touchpad pointer"
                    )
                ) {
                    VeyraSettingsItem(
                        icon = Icons.Default.Tune,
                        title = "PC Cursor Sensitivity",
                        subtitle = "Speed multiplier for Classic Trackpad & Advance full-screen touchpad",
                        trailingText = String.format(Locale.US, "%.2fx", preferences.pcCursorSensitivity),
                        onClick = { activeDialog = SettingsDialogType.PC_CURSOR_SENSITIVITY },
                        modifier = Modifier.testTag("settings_pc_cursor_sensitivity")
                    )
                }
            )
        }

        // 1. ACCOUNT
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "account",
                    section = "ACCOUNT",
                    title = accountResolvedTitle,
                    subtitle = accountResolvedSubtitle,
                    keywords = "account profile login sign in google email guest sync"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.AccountCircle,
                    title = accountResolvedTitle,
                    subtitle = accountResolvedSubtitle,
                    trailingText = if (!accountTitle.isNullOrBlank()) "Profile" else "Sign In",
                    onClick = onOpenAccount
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "veyra_premium",
                    section = "ACCOUNT",
                    title = "VEYRA Premium",
                    subtitle = if (isPremiumLocked) {
                        "Monthly & Yearly Razorpay LIVE plans • Ghost Pro, Encrypted Vault & Private DNS"
                    } else {
                        "Active • ${premiumEntitlement.activePlan?.displayTitle ?: "Premium"} subscription verified"
                    },
                    keywords = "premium subscription razorpay pro crown upgrade billing monthly yearly restore"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Security,
                    title = "VEYRA Premium",
                    subtitle = if (isPremiumLocked) {
                        "Upgrade for Ghost Pro, Encrypted Vault & Private DNS"
                    } else {
                        "Verified ${premiumEntitlement.activePlan?.displayTitle ?: "Premium"} plan active"
                    },
                    trailingBadge = {
                        PremiumCrownBadge(
                            isLocked = isPremiumLocked,
                            testTagName = "settings_premium_row_crown_badge"
                        )
                    },
                    onClick = { onOpenPremium(null) },
                    modifier = Modifier.testTag("settings_veyra_premium_row")
                )
            }
        )

        // 2. GENERAL
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "default_homepage",
                    section = "GENERAL",
                    title = "Default Homepage",
                    subtitle = preferences.defaultHomepageUrl.ifBlank { "VEYRA Start Page" },
                    keywords = "home page start url launch"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Home,
                    title = "Homepage",
                    subtitle = preferences.defaultHomepageUrl.ifBlank { "Veyra New Tab Page" },
                    onClick = { activeDialog = SettingsDialogType.DEFAULT_HOMEPAGE }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "show_home_button",
                    section = "GENERAL",
                    title = "Show Home button",
                    subtitle = "Display the Home button in the top browser toolbar",
                    keywords = "home button toolbar top bar show hide homepage"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Home,
                    title = "Show Home button",
                    subtitle = "Display the Home button in the top browser toolbar",
                    checked = preferences.showHomeButton,
                    onCheckedChange = onShowHomeButtonChanged,
                    modifier = Modifier.testTag("settings_show_home_button")
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "search_engine",
                    section = "GENERAL",
                    title = "Default Search Engine",
                    subtitle = "Used for address bar and voice queries",
                    keywords = "google duckduckgo bing brave yahoo search engine omnibox"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Search,
                    title = "Default Search Engine",
                    subtitle = "Used for address bar and voice queries",
                    trailingText = preferences.searchEngine.displayName,
                    onClick = { activeDialog = SettingsDialogType.SEARCH_ENGINE }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "open_links_new_tab",
                    section = "GENERAL",
                    title = "Open External Links in New Tab",
                    subtitle = "Keep your current tab open when launching external web links",
                    keywords = "external links tabs open new tab"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.OpenInNew,
                    title = "Open External Links in New Tab",
                    subtitle = "Keep your current tab open when launching external web links",
                    checked = preferences.openLinksInNewTab,
                    onCheckedChange = onOpenLinksInNewTabChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "startup_preference",
                    section = "GENERAL",
                    title = "Startup Preference",
                    subtitle = preferences.startupBehavior.label,
                    keywords = "startup launch resume tabs start page"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.PowerSettingsNew,
                    title = "Startup Preference",
                    subtitle = preferences.startupBehavior.label,
                    onClick = { activeDialog = SettingsDialogType.STARTUP_BEHAVIOR }
                )
            }
        )

        // 3. APPEARANCE
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "theme_mode",
                    section = "APPEARANCE",
                    title = "Theme Mode",
                    subtitle = "Dark-first Midnight Navy or Ice Light",
                    keywords = "dark mode darkmode light mode lightmode theme system midnight navy ice appearance"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.DarkMode,
                    title = "Theme Mode",
                    subtitle = "Dark-first Midnight Navy or Ice Light",
                    trailingText = preferences.themeMode.label,
                    onClick = { activeDialog = SettingsDialogType.THEME_MODE }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "accent_color",
                    section = "APPEARANCE",
                    title = "Accent Color",
                    subtitle = "Highlight tone across controls and indicators",
                    keywords = "accent color cyan azure teal violet highlight palette"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Palette,
                    title = "Accent Color",
                    subtitle = "Highlight tone across controls and indicators",
                    trailingText = preferences.accentPreset.label,
                    trailingBadge = {
                        PremiumCrownBadge(
                            isLocked = isPremiumLocked,
                            testTagName = "settings_accent_crown_badge"
                        )
                    },
                    onClick = {
                        if (isPremiumLocked) {
                            onOpenPremium(PremiumFeature.PRO_APPEARANCE)
                        } else {
                            activeDialog = SettingsDialogType.ACCENT_COLOR
                        }
                    },
                    modifier = Modifier.testTag("settings_accent_color_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "homepage_background",
                    section = "APPEARANCE",
                    title = "Homepage Background",
                    subtitle = "Start Page visual backdrop style",
                    keywords = "wallpaper background backdrop home screen"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Wallpaper,
                    title = "Homepage Background",
                    subtitle = "Start Page visual backdrop style",
                    trailingText = preferences.homeWallpaper.label,
                    trailingBadge = {
                        PremiumCrownBadge(
                            isLocked = isPremiumLocked,
                            testTagName = "settings_wallpaper_crown_badge"
                        )
                    },
                    onClick = {
                        if (isPremiumLocked) {
                            onOpenPremium(PremiumFeature.PRO_APPEARANCE)
                        } else {
                            activeDialog = SettingsDialogType.WALLPAPER
                        }
                    },
                    modifier = Modifier.testTag("settings_wallpaper_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "show_shortcuts_home",
                    section = "APPEARANCE",
                    title = "Show Shortcuts on Start Page",
                    subtitle = "Display quick website tiles on home screen",
                    keywords = "shortcuts pinned sites home start page"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Home,
                    title = "Show Shortcuts on Start Page",
                    checked = preferences.showShortcutsOnHome,
                    onCheckedChange = onShowShortcutsChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "show_bookmarks_home",
                    section = "APPEARANCE",
                    title = "Show Bookmarks on Start Page",
                    subtitle = "Display saved bookmarks section on home screen",
                    keywords = "bookmarks start page home favorites"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Home,
                    title = "Show Bookmarks on Start Page",
                    checked = preferences.showBookmarksOnHome,
                    onCheckedChange = onShowBookmarksOnHomeChanged
                )
            }
        )

        // 4. PRIVACY & SECURITY
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "private_dns_adblocker",
                    section = "PRIVACY & SECURITY",
                    title = privateDnsTitle,
                    subtitle = adBlockerStatusSummary,
                    keywords = "adblock adblocker ad blocker private dns doh adguard block ads trackers malware phishing"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Dns,
                    title = privateDnsTitle,
                    subtitle = adBlockerStatusSummary,
                    trailingText = adBlockerTrailingBadge,
                    trailingBadge = {
                        PremiumCrownBadge(
                            isLocked = isPremiumLocked,
                            testTagName = "settings_private_dns_crown_badge"
                        )
                    },
                    onClick = onOpenPrivateDnsAdBlocker
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "tracking_protection",
                    section = "PRIVACY & SECURITY",
                    title = "Enhanced Tracking Protection",
                    subtitle = "Block known cross-site trackers inside Mozilla GeckoView",
                    keywords = "etp tracker privacy geckoview anti tracking"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Shield,
                    title = "Enhanced Tracking Protection",
                    subtitle = "Block known cross-site trackers inside Mozilla GeckoView",
                    checked = preferences.trackingProtectionEnabled,
                    onCheckedChange = onTrackingProtectionChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "website_permissions",
                    section = "PRIVACY & SECURITY",
                    title = "Website Permissions",
                    subtitle = "Manage Camera, Mic, Location, Popups & JS per website",
                    keywords = "camera microphone location gps popups javascript site permissions"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Security,
                    title = "Website Permissions",
                    subtitle = "Manage Camera, Mic, Location, Popups & JS per website",
                    onClick = onOpenWebsitePermissions
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "accept_cookies",
                    section = "PRIVACY & SECURITY",
                    title = "Accept Website Cookies",
                    subtitle = "Required for signing into websites and keeping sessions",
                    keywords = "cookies session login"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Cookie,
                    title = "Accept Website Cookies",
                    subtitle = "Required for signing into websites and keeping sessions",
                    checked = preferences.acceptCookies,
                    onCheckedChange = onAcceptCookiesChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "block_third_party_cookies",
                    section = "PRIVACY & SECURITY",
                    title = "Block Third-Party Tracking Cookies",
                    subtitle = "Limit cross-site tracking cookies while keeping logins working",
                    keywords = "third party 3p cookies trackers"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Cookie,
                    title = "Block Third-Party Tracking Cookies",
                    subtitle = "Limit cross-site tracking cookies while keeping logins working",
                    checked = preferences.blockThirdPartyCookies,
                    onCheckedChange = onBlockThirdPartyCookiesChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "https_only",
                    section = "PRIVACY & SECURITY",
                    title = "HTTPS-Only Mode",
                    subtitle = "Automatically upgrade insecure HTTP connections to HTTPS",
                    keywords = "https ssl tls security encryption lock"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Lock,
                    title = "HTTPS-Only Mode",
                    subtitle = "Automatically upgrade insecure HTTP connections to HTTPS",
                    checked = preferences.httpsOnly,
                    onCheckedChange = onHttpsOnlyChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "passkeys_autofill",
                    section = "PRIVACY & SECURITY",
                    title = passkeysTitle,
                    subtitle = passkeysSubtitle,
                    keywords = "passkey webauthn fido2 credential manager autofill passwords biometrics"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Key,
                    title = passkeysTitle,
                    subtitle = passkeysSubtitle,
                    onClick = { activeDialog = SettingsDialogType.PASSKEYS_AND_AUTOFILL }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "clear_browsing_data",
                    section = "PRIVACY & SECURITY",
                    title = "Clear Browsing Data",
                    subtitle = "Delete history, cookies, cache, or site storage",
                    keywords = "delete wipe reset history cookies cache site storage closed tabs"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.DeleteSweep,
                    title = "Clear Browsing Data",
                    subtitle = "Delete history, cookies, cache, or site storage",
                    iconTint = VeyraErrorRed,
                    onClick = { activeDialog = SettingsDialogType.CLEAR_DATA }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "private_incognito_mode",
                    section = "PRIVACY & SECURITY",
                    title = "Private (Incognito) Mode",
                    subtitle = "Private mode = Incognito mode • Dark theme, no history, screen privacy",
                    keywords = "incognito private tab anonymous dark secret session"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Shield,
                    title = "Private (Incognito) Mode",
                    subtitle = if (isPrivateModeActive) {
                        "Active • Dark incognito theme, screen capture blocked, no history saved"
                    } else {
                        "Private mode = Incognito mode • Switch to dark isolated session"
                    },
                    checked = isPrivateModeActive,
                    onCheckedChange = onTogglePrivateMode,
                    modifier = Modifier.testTag("settings_private_mode_toggle")
                )
            }
        )
        if (incognitoTabCount > 0) {
            add(
                SearchableSettingRow(
                    entry = SettingsSearchEntry(
                        id = "end_incognito_session",
                        section = "PRIVACY & SECURITY",
                        title = "End Incognito Session",
                        subtitle = "Close all $incognitoTabCount Private / Incognito tab(s) and wipe session data",
                        keywords = "close private incognito tabs wipe clear session"
                    )
                ) {
                    VeyraSettingsItem(
                        icon = Icons.Default.DeleteSweep,
                        title = "End Incognito Session ($incognitoTabCount open)",
                        subtitle = "Close all Private / Incognito tabs and clear private cookies & permissions",
                        iconTint = VeyraErrorRed,
                        onClick = onEndIncognitoSession,
                        modifier = Modifier.testTag("settings_end_incognito_session")
                    )
                }
            )
        }
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "ghost_control_center",
                    section = "PRIVACY & SECURITY",
                    title = "VEYRA Ghost Mode Control Center",
                    subtitle = ghostModeSummary,
                    keywords = "ghost mode lock biometric pin self destruct timer shield tracker panic identity"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Security,
                    title = "VEYRA Ghost Mode Control Center",
                    subtitle = ghostModeSummary,
                    trailingText = if (isPrivateModeActive) "Active" else "Manage",
                    trailingBadge = {
                        PremiumCrownBadge(
                            isLocked = isPremiumLocked,
                            testTagName = "settings_ghost_crown_badge"
                        )
                    },
                    onClick = onOpenGhostControlCenter,
                    modifier = Modifier.testTag("settings_ghost_control_center")
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "veyra_private_storage",
                    section = "PRIVACY & SECURITY",
                    title = "VEYRA Private Storage",
                    subtitle = privateStorageSummary,
                    keywords = "private storage vault encrypted files android documents provider photos videos bookmarks"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Lock,
                    title = "VEYRA Private Storage",
                    subtitle = privateStorageSummary,
                    trailingText = "Vault",
                    trailingBadge = {
                        PremiumCrownBadge(
                            isLocked = isPremiumLocked,
                            testTagName = "settings_private_storage_crown_badge"
                        )
                    },
                    onClick = onOpenPrivateStorage,
                    modifier = Modifier.testTag("settings_private_storage")
                )
            }
        )

        // 5. BROWSING
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "desktop_site_default",
                    section = "BROWSING",
                    title = "Desktop Site by Default",
                    subtitle = "Request desktop layouts for newly opened tabs",
                    keywords = "desktop site user agent mobile"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.DesktopWindows,
                    title = "Desktop Site by Default",
                    subtitle = "Request desktop layouts for newly opened tabs",
                    checked = preferences.desktopModeDefault,
                    onCheckedChange = onDesktopModeDefaultChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "page_zoom",
                    section = "BROWSING",
                    title = "Page Zoom & Text Scaling",
                    subtitle = "Adjust GeckoView webpage font scale",
                    keywords = "font size text scaling zoom readability accessibility"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.TextFields,
                    title = "Page Zoom & Text Scaling",
                    subtitle = "Adjust GeckoView webpage font scale",
                    trailingText = "${preferences.pageZoomPercent}%",
                    onClick = { activeDialog = SettingsDialogType.PAGE_ZOOM }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "media_autoplay",
                    section = "BROWSING",
                    title = "Allow Media Autoplay",
                    subtitle = "Permit websites to automatically play video and audio",
                    keywords = "video audio sound autoplay mute media"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.PlayCircle,
                    title = "Allow Media Autoplay",
                    subtitle = "Permit websites to automatically play video and audio",
                    checked = preferences.autoplayAllowed,
                    onCheckedChange = onAutoplayAllowedChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "website_notifications",
                    section = "BROWSING",
                    title = "Website Notifications",
                    subtitle = notificationsSubtitle,
                    keywords = "notifications alerts push channels sound vibration"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Notifications,
                    title = "Website Notifications",
                    subtitle = notificationsSubtitle,
                    onClick = onOpenNotificationSettings
                )
            }
        )

        // 6. DOWNLOADS
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "download_location",
                    section = downloadsSection,
                    title = "Default Download Location",
                    subtitle = locationLabel,
                    keywords = "download folder directory path storage saf"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Download,
                    title = "Default Download Location",
                    subtitle = locationLabel,
                    onClick = { activeDialog = SettingsDialogType.DOWNLOAD_LOCATION }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "ask_where_to_save",
                    section = downloadsSection,
                    title = "Ask Where to Save Each File",
                    subtitle = "Prompt to choose destination folder before downloading",
                    keywords = "save as prompt destination folder"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Download,
                    title = "Ask Where to Save Each File",
                    subtitle = "Prompt to choose destination folder before downloading",
                    checked = preferences.askWhereToSave,
                    onCheckedChange = onAskWhereToSaveChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "ask_before_download",
                    section = downloadsSection,
                    title = "Confirm Website Download Requests",
                    subtitle = "Ask permission before websites initiate file downloads",
                    keywords = "confirm prompt download permission"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Download,
                    title = "Confirm Website Download Requests",
                    subtitle = "Ask permission before websites initiate file downloads",
                    checked = preferences.askBeforeDownload,
                    onCheckedChange = onAskBeforeDownloadChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "max_simultaneous_downloads",
                    section = downloadsSection,
                    title = "Maximum Simultaneous Downloads",
                    subtitle = "Concurrent active transfers (queued items start automatically)",
                    keywords = "concurrent parallel queue speed limit"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.ViewCompact,
                    title = "Maximum Simultaneous Downloads",
                    subtitle = "Concurrent active transfers (queued items start automatically)",
                    trailingText = "${preferences.maxSimultaneousDownloads}",
                    onClick = { activeDialog = SettingsDialogType.MAX_SIMULTANEOUS_DOWNLOADS }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "wifi_only_downloads",
                    section = downloadsSection,
                    title = "Wi-Fi Only Downloads",
                    subtitle = "Pause downloads automatically when switched to cellular data",
                    keywords = "wifi cellular data saver pause"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Download,
                    title = "Wi-Fi Only Downloads",
                    subtitle = "Pause downloads automatically when switched to cellular data",
                    checked = preferences.wifiOnlyDownloads,
                    onCheckedChange = onWifiOnlyDownloadsChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "mobile_data_downloads",
                    section = downloadsSection,
                    title = "Download Over Mobile Data",
                    subtitle = "Allow active transfers over cellular networks when Wi-Fi Only is off",
                    keywords = "mobile data 4g 5g cellular"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Download,
                    title = "Download Over Mobile Data",
                    subtitle = "Allow active transfers over cellular networks when Wi-Fi Only is off",
                    checked = preferences.downloadOverMobileData,
                    onCheckedChange = onDownloadOverMobileDataChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "auto_retry_downloads",
                    section = downloadsSection,
                    title = "Automatic Retry on Network Drops",
                    subtitle = "Retry transient connection errors with exponential backoff",
                    keywords = "retry reconnect resume network"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Download,
                    title = "Automatic Retry on Network Drops",
                    subtitle = "Retry transient connection errors with exponential backoff",
                    checked = preferences.autoRetryDownloads,
                    onCheckedChange = onAutoRetryDownloadsChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "download_progress_notifs",
                    section = downloadsSection,
                    title = "Download Progress Notifications",
                    subtitle = "Show real-time speed, ETA & pause/cancel controls in status bar",
                    keywords = "progress speed eta status bar notifications"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Notifications,
                    title = "Download Progress Notifications",
                    subtitle = "Show real-time speed, ETA & pause/cancel controls in status bar",
                    checked = preferences.downloadNotificationsEnabled,
                    onCheckedChange = onDownloadNotificationsChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "download_completion_notifs",
                    section = downloadsSection,
                    title = "Completion & Failure Alerts",
                    subtitle = "Notify when downloads finish or need retry",
                    keywords = "finished failed download alerts"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Notifications,
                    title = "Completion & Failure Alerts",
                    subtitle = "Notify when downloads finish or need retry",
                    checked = preferences.downloadCompletionNotificationsEnabled,
                    onCheckedChange = onDownloadCompletionNotificationsChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "pause_battery_saver",
                    section = downloadsSection,
                    title = "Pause Downloads in Battery Saver",
                    subtitle = "Hold background transfers while Android Battery Saver is active",
                    keywords = "battery saver power optimization"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.PowerSettingsNew,
                    title = "Pause Downloads in Battery Saver",
                    subtitle = "Hold background transfers while Android Battery Saver is active",
                    checked = preferences.pauseDownloadsOnBatterySaver,
                    onCheckedChange = onPauseDownloadsOnBatterySaverChanged
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "warn_large_downloads",
                    section = downloadsSection,
                    title = "Warn Before Large Downloads",
                    subtitle = "Ask confirmation for files larger than ${preferences.largeFileThresholdMb} MB",
                    keywords = "large file warning mb size"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Shield,
                    title = "Warn Before Large Downloads",
                    subtitle = "Ask confirmation for files larger than ${preferences.largeFileThresholdMb} MB",
                    checked = preferences.askBeforeLargeDownload,
                    onCheckedChange = onAskBeforeLargeDownloadChanged
                )
            }
        )
        if (preferences.askBeforeLargeDownload || searchQuery.isNotBlank()) {
            add(
                SearchableSettingRow(
                    entry = SettingsSearchEntry(
                        id = "large_file_threshold",
                        section = downloadsSection,
                        title = "Large File Warning Threshold",
                        subtitle = "Prompt before starting files above this size",
                        keywords = "mb size threshold limit download"
                    )
                ) {
                    VeyraSettingsItem(
                        icon = Icons.Default.Download,
                        title = "Large File Warning Threshold",
                        subtitle = "Prompt before starting files above this size",
                        trailingText = "${preferences.largeFileThresholdMb} MB",
                        onClick = { activeDialog = SettingsDialogType.LARGE_FILE_THRESHOLD }
                    )
                }
            )
        }
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "clear_completed_downloads",
                    section = downloadsSection,
                    title = "Clear Completed Downloads History",
                    subtitle = "Remove completed entries from VEYRA Downloads list",
                    keywords = "clear completed remove downloads list"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.DeleteSweep,
                    title = "Clear Completed Downloads History",
                    subtitle = "Remove completed entries from VEYRA Downloads list",
                    onClick = onClearCompletedDownloads
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "open_device_downloads",
                    section = downloadsSection,
                    title = "Open Device Downloads Folder",
                    subtitle = "View saved files in Android Downloads",
                    keywords = "files android downloads folder storage"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Download,
                    title = "Open Device Downloads Folder",
                    subtitle = "View saved files in Android Downloads",
                    onClick = onOpenSystemDownloads
                )
            }
        )

        // 7. ADVANCED
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "clear_cache",
                    section = "ADVANCED",
                    title = "Clear GeckoView Cache",
                    subtitle = "Free temporary page files without signing out of websites",
                    keywords = "clear cache free storage memory geckoview"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.CleaningServices,
                    title = "Clear GeckoView Cache",
                    subtitle = "Free temporary page files without signing out of websites",
                    onClick = onClearCacheOnly
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "website_data_controls",
                    section = "ADVANCED",
                    title = "Website Data & Site Controls",
                    subtitle = "Inspect and reset saved site permissions & storage",
                    keywords = "site data controls permissions storage"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Security,
                    title = "Website Data & Site Controls",
                    subtitle = "Inspect and reset saved site permissions & storage",
                    onClick = onOpenWebsitePermissions
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "engine_info",
                    section = "ADVANCED",
                    title = "Browser Engine Information",
                    subtitle = "${engineInfo.engineName} ${engineInfo.version}",
                    keywords = "mozilla geckoview engine version runtime"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Memory,
                    title = "Browser Engine Information",
                    subtitle = "${engineInfo.engineName} ${engineInfo.version}",
                    onClick = { activeDialog = SettingsDialogType.ENGINE_INFO }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "diagnostics_debug",
                    section = "ADVANCED",
                    title = "Diagnostics & Debug Info",
                    subtitle = "Package, runtime state & redacted navigation logs",
                    keywords = "debug logs diagnostics version package id bug"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.BugReport,
                    title = "Diagnostics & Debug Info",
                    subtitle = "Package, runtime state & redacted navigation logs",
                    onClick = { activeDialog = SettingsDialogType.DEBUG_INFO }
                )
            }
        )

        // 8. ABOUT
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "open_source_notices",
                    section = "ABOUT",
                    title = "Open-Source Notices",
                    subtitle = "Mozilla GeckoView (MPL-2.0), AndroidX, Kotlin & libraries",
                    keywords = "open source licenses mpl apache about"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Code,
                    title = "Open-Source Notices",
                    subtitle = "Mozilla GeckoView (MPL-2.0), AndroidX, Kotlin & libraries",
                    onClick = { activeDialog = SettingsDialogType.OPEN_SOURCE }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "privacy_policy",
                    section = "ABOUT",
                    title = "Privacy Policy",
                    subtitle = "How VEYRA handles local browsing data & permissions",
                    keywords = "privacy policy aura legal"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Policy,
                    title = "Privacy Policy",
                    subtitle = "How VEYRA handles local browsing data & permissions",
                    onClick = { activeDialog = SettingsDialogType.PRIVACY_POLICY }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "terms_conditions",
                    section = "ABOUT",
                    title = "Terms & Conditions",
                    subtitle = "Software usage terms for VEYRA Browser",
                    keywords = "terms conditions legal"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Gavel,
                    title = "Terms & Conditions",
                    subtitle = "Software usage terms for VEYRA Browser",
                    onClick = { activeDialog = SettingsDialogType.TERMS }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "contact_support",
                    section = "ABOUT",
                    title = "Contact & Support",
                    subtitle = "Published by Aura Community ACT",
                    keywords = "support help contact feedback aura community act version"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.SupportAgent,
                    title = "Contact & Support",
                    subtitle = "Published by Aura Community ACT",
                    onClick = { activeDialog = SettingsDialogType.CONTACT_SUPPORT }
                )
            }
        )
        add(
            SearchableSettingRow(
                entry = SettingsSearchEntry(
                    id = "notification_history",
                    section = "ABOUT",
                    title = "Notification History",
                    subtitle = "Review alerts saved in VEYRA Notification Center",
                    keywords = "notification center history alerts"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Notifications,
                    title = "Notification History",
                    subtitle = "Review alerts saved in VEYRA Notification Center",
                    onClick = onOpenNotificationCenter
                )
            }
        )
    }

    val filteredRows = remember(searchQuery, allSettings) {
        SettingsSearchMatcher.filter(allSettings, searchQuery) { it.entry }
    }
    val groupedRows = remember(filteredRows) {
        filteredRows.groupBy { it.entry.section }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            VeyraTopBar(
                title = stringResource(R.string.settings_title),
                subtitle = "VEYRA Browser • v${BuildConfig.VERSION_NAME}",
                onBack = {
                    if (searchQuery.isNotEmpty()) {
                        searchQuery = ""
                        focusManager.clearFocus()
                    } else {
                        onBack()
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Sticky Real-Time Settings Search Bar
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (searchQuery.isNotEmpty()) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .defaultMinSize(minHeight = 50.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.settings_search_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                searchQuery = ""
                                focusManager.clearFocus()
                            },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("settings_search_clear")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.settings_search_clear_desc),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                if (searchQuery.isBlank()) {
                    item(key = "settings_premium_hero_card") {
                        VeyraPremiumEntryCard(
                            entitlement = premiumEntitlement,
                            onClick = { onOpenPremium(null) },
                            testTagName = "settings_premium_entry_card"
                        )
                    }
                }

                if (searchQuery.isNotBlank()) {
                    item(key = "search_summary") {
                        Text(
                            text = if (filteredRows.isEmpty()) {
                                stringResource(R.string.settings_search_empty_title)
                            } else {
                                "${filteredRows.size} setting${if (filteredRows.size == 1) "" else "s"} found"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .testTag("settings_search_result_count")
                        )
                    }
                }

                if (groupedRows.isEmpty()) {
                    item(key = "search_empty_state") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_search_empty_state")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(34.dp)
                                )
                                Text(
                                    text = stringResource(R.string.settings_search_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(R.string.settings_search_empty_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                VeyraPrimaryButton(
                                    text = stringResource(R.string.settings_search_clear_button),
                                    onClick = {
                                        searchQuery = ""
                                        focusManager.clearFocus()
                                    },
                                    testTag = "settings_search_empty_clear"
                                )
                            }
                        }
                    }
                } else {
                    groupedRows.forEach { (sectionTitle, sectionItems) ->
                        item(key = "section_$sectionTitle") {
                            SettingsSectionCard(title = sectionTitle) {
                                if (sectionTitle == "ABOUT" && searchQuery.isBlank()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        VeyraLogoMark(size = 52.dp, cornerRadius = 14.dp)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.app_name),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Version ${BuildConfig.VERSION_NAME} • ${stringResource(R.string.developer_name)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = stringResource(R.string.app_tagline),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    SettingsDivider()
                                }
                                sectionItems.forEachIndexed { idx, row ->
                                    if (idx > 0) SettingsDivider()
                                    row.content()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialogs
    when (activeDialog) {
        SettingsDialogType.NONE -> Unit

        SettingsDialogType.DEFAULT_HOMEPAGE -> {
            var input by remember { mutableStateOf(preferences.defaultHomepageUrl) }
            AlertDialog(
                onDismissRequest = { activeDialog = SettingsDialogType.NONE },
                title = { Text("Default Homepage") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Leave blank to use the built-in VEYRA Start Page.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = { Text("https://www.wikipedia.org") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = "Save",
                        onClick = {
                            onDefaultHomepageSaved(input.trim())
                            activeDialog = SettingsDialogType.NONE
                        }
                    )
                },
                dismissButton = {
                    TextButton(onClick = { activeDialog = SettingsDialogType.NONE }) { Text("Cancel") }
                }
            )
        }

        SettingsDialogType.SEARCH_ENGINE -> {
            SingleChoiceDialog(
                title = "Default Search Engine",
                options = SearchEngineType.entries,
                selected = preferences.searchEngine,
                labelOf = { it.displayName },
                onSelect = {
                    onSearchEngineSelected(it)
                    activeDialog = SettingsDialogType.NONE
                },
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }

        SettingsDialogType.STARTUP_BEHAVIOR -> {
            SingleChoiceDialog(
                title = "Startup Preference",
                options = StartupBehavior.entries,
                selected = preferences.startupBehavior,
                labelOf = { it.label },
                onSelect = {
                    onStartupBehaviorSelected(it)
                    activeDialog = SettingsDialogType.NONE
                },
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }

        SettingsDialogType.THEME_MODE -> {
            SingleChoiceDialog(
                title = "Theme Mode",
                options = ThemeMode.entries,
                selected = preferences.themeMode,
                labelOf = { it.label },
                onSelect = {
                    onThemeModeSelected(it)
                    activeDialog = SettingsDialogType.NONE
                },
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }

        SettingsDialogType.ACCENT_COLOR -> {
            AlertDialog(
                onDismissRequest = { activeDialog = SettingsDialogType.NONE },
                title = { Text("Accent Color") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentPreset.entries.forEach { preset ->
                            val swatch = when (preset) {
                                AccentPreset.ELECTRIC_CYAN -> AccentCyanDark
                                AccentPreset.SKY_AZURE -> AccentAzureDark
                                AccentPreset.MINT_TEAL -> AccentTealDark
                                AccentPreset.NEON_VIOLET -> AccentVioletDark
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onAccentPresetSelected(preset)
                                        activeDialog = SettingsDialogType.NONE
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                                )
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                RadioButton(
                                    selected = preset == preferences.accentPreset,
                                    onClick = {
                                        onAccentPresetSelected(preset)
                                        activeDialog = SettingsDialogType.NONE
                                    }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { activeDialog = SettingsDialogType.NONE }) { Text("Close") }
                }
            )
        }

        SettingsDialogType.WALLPAPER -> {
            SingleChoiceDialog(
                title = "Homepage Background",
                options = HomeWallpaper.entries,
                selected = preferences.homeWallpaper,
                labelOf = { it.label },
                onSelect = {
                    onHomeWallpaperSelected(it)
                    activeDialog = SettingsDialogType.NONE
                },
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }

        SettingsDialogType.PAGE_ZOOM -> {
            var sliderVal by remember { mutableStateOf(preferences.pageZoomPercent.toFloat()) }
            AlertDialog(
                onDismissRequest = { activeDialog = SettingsDialogType.NONE },
                title = { Text("Page Zoom & Text Scaling") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${sliderVal.roundToInt()}%",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Slider(
                            value = sliderVal,
                            onValueChange = { sliderVal = it },
                            valueRange = 75f..150f,
                            steps = 14
                        )
                        Text(
                            text = "Applies directly to Mozilla GeckoView text & page scaling.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = "Apply",
                        onClick = {
                            onPageZoomChanged(sliderVal.roundToInt())
                            activeDialog = SettingsDialogType.NONE
                        }
                    )
                },
                dismissButton = {
                    TextButton(onClick = { activeDialog = SettingsDialogType.NONE }) { Text("Cancel") }
                }
            )
        }

        SettingsDialogType.BROWSER_INPUT_MODE -> {
            if (!com.example.FeatureFlags.isPcModeEnabled) {
                activeDialog = SettingsDialogType.NONE
            } else {
                SingleChoiceDialog(
                    title = "Input Control Mode",
                    options = BrowserInputMode.entries,
                    selected = preferences.inputMode,
                    labelOf = { "${it.label} — ${it.shortDescription}" },
                    onSelect = {
                        onInputModeSelected(it)
                        activeDialog = SettingsDialogType.NONE
                    },
                    onDismiss = { activeDialog = SettingsDialogType.NONE }
                )
            }
        }

        SettingsDialogType.PC_POINTER_MODE -> {
            if (!com.example.FeatureFlags.isPcModeEnabled) {
                activeDialog = SettingsDialogType.NONE
            } else {
                SingleChoiceDialog(
                    title = "PC Pointer / Cursor Mode",
                    options = PcPointerMode.entries,
                    selected = preferences.pcPointerMode,
                    labelOf = { "${it.label} — ${it.shortDescription}" },
                    onSelect = {
                        onPcPointerModeSelected(it)
                        activeDialog = SettingsDialogType.NONE
                    },
                    onDismiss = { activeDialog = SettingsDialogType.NONE }
                )
            }
        }

        SettingsDialogType.PC_CURSOR_SIZE -> {
            if (!com.example.FeatureFlags.isPcModeEnabled) {
                activeDialog = SettingsDialogType.NONE
            } else {
            var sizePxSlider by remember { mutableStateOf(preferences.pcCursorSizePx) }
            val previewScale = PcModeStore.cursorSizePxToScale(sizePxSlider)
            AlertDialog(
                onDismissRequest = { activeDialog = SettingsDialogType.NONE },
                title = { Text("PC Arrow Size") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 88.dp, height = 74.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(Color(0xFF1E2638), Color(0xFF111520))
                                        )
                                    )
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                    .testTag("settings_pc_arrow_size_preview"),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val unitPx = (24f / 21.5f).dp.toPx() * previewScale
                                    val arrowW = 13.5f * unitPx
                                    val arrowH = 21.5f * unitPx
                                    val tip = Offset(
                                        x = (size.width - arrowW) * 0.5f,
                                        y = (size.height - arrowH) * 0.46f
                                    )
                                    drawDesktopArrowPointer(tip = tip, cursorScale = previewScale)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${sizePxSlider}px",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Slider(
                                    value = sizePxSlider.toFloat(),
                                    onValueChange = { raw ->
                                        sizePxSlider = raw.roundToInt().coerceIn(
                                            PcModeStore.MIN_CURSOR_SIZE_PX,
                                            PcModeStore.MAX_CURSOR_SIZE_PX
                                        )
                                    },
                                    valueRange = PcModeStore.MIN_CURSOR_SIZE_PX.toFloat()..
                                        PcModeStore.MAX_CURSOR_SIZE_PX.toFloat(),
                                    modifier = Modifier.testTag("settings_pc_arrow_size_slider")
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("16px", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("24px", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("48px", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        Text(
                            text = "Dynamically scales the PC Mode virtual cursor arrow (16px to 48px, default 24px) and saves across sessions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = "Apply",
                        onClick = {
                            onPcCursorSizePxChanged(sizePxSlider)
                            activeDialog = SettingsDialogType.NONE
                        }
                    )
                },
                dismissButton = {
                    TextButton(onClick = { activeDialog = SettingsDialogType.NONE }) { Text("Cancel") }
                }
            )
            }
        }

        SettingsDialogType.PC_CURSOR_SENSITIVITY -> {
            if (!com.example.FeatureFlags.isPcModeEnabled) {
                activeDialog = SettingsDialogType.NONE
            } else {
            var sensSlider by remember { mutableStateOf(preferences.pcCursorSensitivity) }
            AlertDialog(
                onDismissRequest = { activeDialog = SettingsDialogType.NONE },
                title = { Text("PC Cursor Sensitivity") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = String.format(Locale.US, "%.2fx", sensSlider),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Slider(
                            value = sensSlider,
                            onValueChange = { sensSlider = (it * 20f).roundToInt() / 20f },
                            valueRange = PcModeStore.MIN_SENSITIVITY..PcModeStore.MAX_SENSITIVITY
                        )
                        Text(
                            text = "Controls movement responsiveness for both Classic Trackpad and Advance full-screen gestures.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = "Apply",
                        onClick = {
                            onPcCursorSensitivityChanged(sensSlider)
                            activeDialog = SettingsDialogType.NONE
                        }
                    )
                },
                dismissButton = {
                    TextButton(onClick = { activeDialog = SettingsDialogType.NONE }) { Text("Cancel") }
                }
            )
            }
        }

        SettingsDialogType.DOWNLOAD_LOCATION -> {
            AlertDialog(
                onDismissRequest = { activeDialog = SettingsDialogType.NONE },
                title = { Text("Default Download Location") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "public_downloads" to "Downloads / VEYRA (Recommended)",
                            "app_private" to "App-Scoped VEYRA Folder",
                            "custom" to "Custom Folder (Android Picker)"
                        ).forEach { (key, label) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (key == "custom") {
                                            activeDialog = SettingsDialogType.NONE
                                            onPickCustomDownloadFolder()
                                        } else {
                                            onDefaultDownloadLocationSelected(key)
                                            activeDialog = SettingsDialogType.NONE
                                        }
                                    }
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = preferences.defaultDownloadLocation == key,
                                    onClick = {
                                        if (key == "custom") {
                                            activeDialog = SettingsDialogType.NONE
                                            onPickCustomDownloadFolder()
                                        } else {
                                            onDefaultDownloadLocationSelected(key)
                                            activeDialog = SettingsDialogType.NONE
                                        }
                                    }
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(text = label, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { activeDialog = SettingsDialogType.NONE }) { Text("Close") }
                }
            )
        }

        SettingsDialogType.MAX_SIMULTANEOUS_DOWNLOADS -> {
            SingleChoiceDialog(
                title = "Maximum Simultaneous Downloads",
                options = listOf(1, 2, 3, 4, 5),
                selected = preferences.maxSimultaneousDownloads,
                labelOf = { "$it simultaneous download${if (it == 1) "" else "s"}" },
                onSelect = {
                    onMaxSimultaneousDownloadsChanged(it)
                    activeDialog = SettingsDialogType.NONE
                },
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }

        SettingsDialogType.LARGE_FILE_THRESHOLD -> {
            SingleChoiceDialog(
                title = "Large File Warning Threshold",
                options = listOf(25, 50, 100, 250, 500),
                selected = preferences.largeFileThresholdMb,
                labelOf = { "$it MB" },
                onSelect = {
                    onLargeFileThresholdMbChanged(it)
                    activeDialog = SettingsDialogType.NONE
                },
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }

        SettingsDialogType.CLEAR_DATA -> {
            var clearHistory by remember { mutableStateOf(true) }
            var clearCookies by remember { mutableStateOf(true) }
            var clearCache by remember { mutableStateOf(true) }
            var clearStorage by remember { mutableStateOf(true) }
            var clearClosed by remember { mutableStateOf(false) }

            AlertDialog(
                onDismissRequest = { activeDialog = SettingsDialogType.NONE },
                title = { Text("Clear Browsing Data") },
                text = {
                    Column {
                        ClearCheckRow("Browsing history", clearHistory) { clearHistory = it }
                        ClearCheckRow("Cookies & active sessions", clearCookies) { clearCookies = it }
                        ClearCheckRow("Cached pages & media", clearCache) { clearCache = it }
                        ClearCheckRow("Site storage (localStorage / IndexedDB)", clearStorage) { clearStorage = it }
                        ClearCheckRow("Recently closed tabs", clearClosed) { clearClosed = it }
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = "Clear Data",
                        onClick = {
                            onClearBrowsingData(
                                ClearDataOptions(
                                    clearHistory = clearHistory,
                                    clearCookies = clearCookies,
                                    clearCache = clearCache,
                                    clearSiteStorage = clearStorage,
                                    clearClosedTabs = clearClosed
                                )
                            )
                            activeDialog = SettingsDialogType.NONE
                        }
                    )
                },
                dismissButton = {
                    TextButton(onClick = { activeDialog = SettingsDialogType.NONE }) { Text("Cancel") }
                }
            )
        }

        SettingsDialogType.PASSKEYS_AND_AUTOFILL -> {
            val report = passkeyCapabilities
            AlertDialog(
                onDismissRequest = { activeDialog = SettingsDialogType.NONE },
                title = { Text(stringResource(R.string.passkeys_and_autofill_title)) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = buildString {
                                if (report != null) {
                                    appendLine("Android API Level: ${report.androidApiLevel}")
                                    appendLine("GeckoView WebAuthn Bridge: ${if (report.geckoActivityDelegateBound) "Active" else "Waiting"}")
                                    appendLine("Android Credential Manager (API 34+): ${if (report.credentialManagerApiAvailable) "Available" else "Using FIDO2 Bridge"}")
                                    appendLine("CREDENTIAL_MANAGER_SET_ORIGIN: ${if (report.setOriginPermissionDeclared) "Declared" else "Missing"}")
                                    appendLine("Play Services FIDO2 Client: ${if (report.fido2LibraryAvailable) "Bundled" else "Unavailable"}")
                                    appendLine("Device Screen Lock / Biometrics: ${if (report.deviceScreenLockConfigured) "Configured" else "Not Set"}")
                                    appendLine("Android Autofill Service: ${if (report.autofillEnabled) "Enabled" else if (report.autofillSupported) "Supported (Off in Android)" else "Unavailable"}")
                                    appendLine("Login Autofill & FedCM: Enabled")
                                    appendLine("HTTPS-Only Auth Protection: Active")
                                } else {
                                    appendLine("GeckoView WebAuthn/FIDO2 Bridge & Autofill are enabled.")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = report?.privilegedBrowserAllowlistNotice
                                ?: "Third-party Android browsers require privileged-browser allowlisting by Google Password Manager (or your selected passkey provider) to bind website origins via setOrigin().",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = stringResource(R.string.manage_android_passkey_providers),
                        onClick = {
                            activeDialog = SettingsDialogType.NONE
                            onOpenAutofillSettings()
                        }
                    )
                },
                dismissButton = {
                    TextButton(onClick = { activeDialog = SettingsDialogType.NONE }) { Text("Close") }
                }
            )
        }

        SettingsDialogType.ENGINE_INFO -> {
            InfoTextDialog(
                title = "Browser Engine Information",
                body = buildString {
                    appendLine("Engine: ${engineInfo.engineName}")
                    appendLine("Version: ${engineInfo.version}")
                    appendLine("Runtime Active: ${if (engineInfo.runtimeInitialized) "Yes" else "Lazy (Ready)"}")
                    appendLine("WebAuthn Activity Bridge: ${if (engineInfo.webAuthnDelegateBound) "Bound" else "Standby"}")
                    appendLine("Login Autofill: ${if (engineInfo.loginAutofillEnabled) "Enabled" else "Off"}")
                    appendLine("Web Manifest Icons: ${if (engineInfo.webManifestEnabled) "Enabled" else "Off"}")
                    appendLine("Tracking Protection: ${if (engineInfo.trackingProtectionActive) "Enabled" else "Off"}")
                    appendLine("HTTPS-Only Mode: ${if (engineInfo.httpsOnlyActive) "Enabled" else "Standard"}")
                    appendLine("Cookie Policy: ${engineInfo.cookiePolicyLabel}")
                    appendLine("Page Zoom: ${engineInfo.pageZoomPercent}%")
                },
                mono = true,
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }

        SettingsDialogType.DEBUG_INFO -> {
            val recentEvents = WebAuthDiagnostics.getRecentEvents().takeLast(8)
            InfoTextDialog(
                title = "Diagnostics & Debug Info",
                body = buildString {
                    appendLine("App: VEYRA Browser ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    appendLine("Package: ${BuildConfig.APPLICATION_ID}")
                    appendLine("Engine: Mozilla GeckoView ${engineInfo.version}")
                    appendLine("Storage: Room + Jetpack DataStore (Local-Only)")
                    appendLine()
                    appendLine("Recent Redacted Events (${recentEvents.size}):")
                    if (recentEvents.isEmpty()) {
                        appendLine("No recent diagnostic events recorded.")
                    } else {
                        recentEvents.forEach { ev ->
                            appendLine("• [${ev.category}] ${ev.message}")
                        }
                    }
                },
                mono = true,
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }

        SettingsDialogType.OPEN_SOURCE -> {
            InfoTextDialog(
                title = "Open-Source Notices",
                body = """
VEYRA Browser uses open-source software:

• Mozilla GeckoView (${engineInfo.version}) — Mozilla Public License 2.0 (MPL-2.0)
• Kotlin Standard Library & Coroutines — Apache License 2.0
• AndroidX Jetpack Compose, Room, DataStore & Browser — Apache License 2.0
• Coil Image Loading — Apache License 2.0
• Space Grotesk & Inter Fonts — SIL Open Font License 1.1

All trademarks belong to their respective owners.
                """.trimIndent(),
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }

        SettingsDialogType.PRIVACY_POLICY -> {
            InfoTextDialog(
                title = "VEYRA Privacy Policy",
                body = """
VEYRA Browser is built with a local-first privacy architecture by Aura Community ACT.

1. Local Storage Only: Your bookmarks, browsing history, preferences, and per-site permissions are stored locally on your device using Room and Android DataStore. VEYRA never uploads browsing history to external servers.

2. Private Browsing: Private tabs run in isolated GeckoView private sessions that do not persist history or new bookmarks locally and clear session cookies when closed. Private browsing does not hide your IP address or traffic from your internet service provider, network administrator, or visited websites.

3. Permissions: Camera, Microphone, Location, and Notifications are requested only when you explicitly approve a website prompt. File uploads use Android's system document picker without broad storage permissions.

4. Third-Party Websites: Websites and search engines you visit operate under their own privacy policies.
                """.trimIndent(),
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }

        SettingsDialogType.TERMS -> {
            InfoTextDialog(
                title = "Terms & Conditions",
                body = """
VEYRA Browser — Published by Aura Community ACT.

By using VEYRA Browser, you acknowledge that VEYRA is a web browser client that renders third-party websites using Mozilla GeckoView. Aura Community ACT does not control and is not responsible for the content, security, or policies of external websites you choose to visit.

This software is provided "as is" without warranty of any kind. You are responsible for complying with applicable laws when accessing or downloading content from the web.
                """.trimIndent(),
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }

        SettingsDialogType.CONTACT_SUPPORT -> {
            InfoTextDialog(
                title = "Contact & Support",
                body = """
Publisher: Aura Community ACT
Application: VEYRA Browser (v${BuildConfig.VERSION_NAME})
Package ID: ${BuildConfig.APPLICATION_ID}
Tagline: Explore Beyond Limits.

For bug reports, security disclosures, or feature feedback, contact Aura Community ACT through the official project repository or support channel.
                """.trimIndent(),
                onDismiss = { activeDialog = SettingsDialogType.NONE }
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun ClearCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun <T> SingleChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { opt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(opt) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = opt == selected, onClick = { onSelect(opt) })
                        Spacer(Modifier.width(8.dp))
                        Text(text = labelOf(opt), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun InfoTextDialog(
    title: String,
    body: String,
    mono: Boolean = false,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = body,
                    style = if (mono) {
                        MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily)
                    } else {
                        MaterialTheme.typography.bodySmall
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
