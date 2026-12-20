package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.browser.GeckoEngineInfo
import com.example.browser.PasskeyCapabilityReport
import com.example.designsystem.VeyraAIIcon
import com.example.designsystem.VeyraLogoMark
import com.example.designsystem.VeyraPrimaryButton
import com.example.designsystem.VeyraSettingsItem
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumFeature
import com.example.privacy.ClearDataOptions
import com.example.search.SearchEngineType
import com.example.settings.AccentPreset
import com.example.settings.BrowserInputMode
import com.example.settings.BrowserPreferences
import com.example.settings.HomeWallpaper
import com.example.settings.PcPointerMode
import com.example.settings.SafeBrowsingLevel
import com.example.settings.StartupBehavior
import com.example.settings.ThemeMode
import com.example.settings.ToolbarShortcutAction
import com.example.ui.premium.PremiumCrownBadge
import com.example.ui.theme.VeyraErrorRed
import java.util.Locale

private data class SearchableSettingRow(
    val entry: SettingsSearchEntry,
    val content: @Composable () -> Unit
)

private const val SECTION_ACCOUNT = "Account"
private const val SECTION_BASICS = "Basics"
private const val SECTION_PRIVACY = "Privacy & Security"
private const val SECTION_APPEARANCE = "Appearance & UX"
private const val SECTION_ADVANCED = "Advanced"

/**
 * Clean, flat, ultra-fast Chrome-style App Settings screen with:
 * - Sticky header (`<- Settings`) and instant in-memory search bar (`Search settings...`).
 * - Optimistic 0ms interactive toggles right inside both normal view and search results.
 * - Chrome-structured sections: Basics, Privacy & Security, Appearance & UX, Advanced (+ Account).
 * - Responsive two-pane sidebar + content layout on landscape/wide viewports (>= 720.dp)
 *   and crisp single-column layout on portrait phones.
 */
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
    onCustomSearchEngineSaved: (String) -> Unit = {},
    onSavePasswordsChanged: (Boolean) -> Unit = {},
    onAutofillEnabledChanged: (Boolean) -> Unit = {},
    onHomepageEnabledChanged: (Boolean) -> Unit = {},
    onStartupBehaviorSelected: (StartupBehavior) -> Unit,
    onDefaultHomepageSaved: (String) -> Unit,
    onShowHomeButtonChanged: (Boolean) -> Unit = {},
    onOpenLinksInNewTabChanged: (Boolean) -> Unit,
    onSafeBrowsingLevelSelected: (SafeBrowsingLevel) -> Unit = {},
    onSendDoNotTrackChanged: (Boolean) -> Unit = {},
    onThemeModeSelected: (ThemeMode) -> Unit,
    onAccentPresetSelected: (AccentPreset) -> Unit,
    onHomeWallpaperSelected: (HomeWallpaper) -> Unit,
    onShowShortcutsChanged: (Boolean) -> Unit,
    onShowBookmarksOnHomeChanged: (Boolean) -> Unit,
    onForceEnableZoomChanged: (Boolean) -> Unit = {},
    onToolbarShortcutSelected: (ToolbarShortcutAction) -> Unit = {},
    onPreferredLanguageSelected: (String) -> Unit = {},
    onOfferTranslatePagesChanged: (Boolean) -> Unit = {},
    onResetAllSettings: () -> Unit = {},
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
    savedPasswordsSummary: String = "Encrypted on-device logins • Biometric lock",
    savedPasswordsCount: Int = 0,
    privateBiometricLockEnabled: Boolean = true,
    savedPasswordsLockEnabled: Boolean = true,
    securityAuthManager: com.example.ghost.VeyraSecurityAuthManager? = null,
    pinConfigured: Boolean = false,
    onOpenSavedPasswords: () -> Unit = {},
    onPrivateBiometricLockChanged: (Boolean) -> Unit = {},
    onSavedPasswordsLockChanged: (Boolean) -> Unit = {},
    premiumEntitlement: PremiumEntitlementSnapshot = PremiumEntitlementSnapshot(),
    onOpenPremium: (PremiumFeature?) -> Unit = {},
    onOpenAiDownloadCenter: () -> Unit = {},
    onClearAllLocalAiChats: () -> Unit = {},
    onBack: () -> Unit
) {
    val isPremiumLocked = !premiumEntitlement.isPremiumUnlocked()
    val focusManager = LocalFocusManager.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeDialog by remember { mutableStateOf(SettingsDialogType.NONE) }
    var showDeleteDataSheet by remember { mutableStateOf(false) }
    var selectedSidebarSection by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDisableLockTarget by remember { mutableStateOf<String?>(null) }

    // Optimistic local state for 0ms visual toggle feedback
    var optSavePasswords by remember(preferences.savePasswordsEnabled) { mutableStateOf(preferences.savePasswordsEnabled) }
    var optAutofill by remember(preferences.autofillEnabled) { mutableStateOf(preferences.autofillEnabled) }
    var optHomepageEnabled by remember(preferences.homepageEnabled) { mutableStateOf(preferences.homepageEnabled) }
    var optShowHomeBtn by remember(preferences.showHomeButton) { mutableStateOf(preferences.showHomeButton) }
    var optHttpsFirst by remember(preferences.httpsOnly) { mutableStateOf(preferences.httpsOnly) }
    var optDoNotTrack by remember(preferences.sendDoNotTrack) { mutableStateOf(preferences.sendDoNotTrack) }
    var optTrackingProtection by remember(preferences.trackingProtectionEnabled) { mutableStateOf(preferences.trackingProtectionEnabled) }
    var optForceZoom by remember(preferences.forceEnableZoom) { mutableStateOf(preferences.forceEnableZoom) }
    var optAskWhereToSave by remember(preferences.askWhereToSave) { mutableStateOf(preferences.askWhereToSave) }
    var optOfferTranslate by remember(preferences.offerTranslatePages) { mutableStateOf(preferences.offerTranslatePages) }
    var optDesktopDefault by remember(preferences.desktopModeDefault) { mutableStateOf(preferences.desktopModeDefault) }
    var optAutoplay by remember(preferences.autoplayAllowed) { mutableStateOf(preferences.autoplayAllowed) }
    var optOpenLinksNewTab by remember(preferences.openLinksInNewTab) { mutableStateOf(preferences.openLinksInNewTab) }
    var optShowShortcuts by remember(preferences.showShortcutsOnHome) { mutableStateOf(preferences.showShortcutsOnHome) }
    var optShowBookmarks by remember(preferences.showBookmarksOnHome) { mutableStateOf(preferences.showBookmarksOnHome) }

    BackHandler {
        if (searchQuery.isNotEmpty()) {
            searchQuery = ""
            focusManager.clearFocus()
        } else {
            onBack()
        }
    }

    val privateDnsTitle = stringResource(R.string.private_dns_screen_title)
    val accountResolvedTitle = accountTitle?.ifBlank { null } ?: "Sign in to Veyra"
    val accountResolvedSubtitle = accountSubtitle?.ifBlank { null }
        ?: "Continue with Google or Email • Guest browsing stays local"
    val searchEngineLabel = if (preferences.searchEngine == SearchEngineType.CUSTOM && preferences.customSearchEngineUrl.isNotBlank()) {
        SearchEngineType.resolveConfig(SearchEngineType.CUSTOM, preferences.customSearchEngineUrl).displayName
    } else {
        preferences.searchEngine.displayName
    }
    val locationLabel = when (preferences.defaultDownloadLocation) {
        "custom" -> if (preferences.customDownloadTreeUri.isNotBlank()) "Custom Folder (SAF)" else "Downloads / VEYRA"
        "app_private" -> "App-Scoped Downloads"
        else -> "Downloads / VEYRA"
    }
    val startupLabel = when (preferences.startupBehavior) {
        StartupBehavior.OPEN_HOME -> "Open New Tab Page"
        StartupBehavior.RESTORE_LAST_SESSION -> "Continue where you left off"
        StartupBehavior.OPEN_HOMEPAGE -> "Open custom homepage"
    }
    val notificationsSubtitle = if (unreadNotificationCount > 0) {
        "$unreadNotificationCount unread alerts"
    } else {
        "Channel & per-site alerts"
    }

    // Flat searchable registry of every setting item (sub-millisecond in-memory filtering!)
    val allSettings = buildList {
        // ACCOUNT
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "account",
                    section = SECTION_ACCOUNT,
                    title = accountResolvedTitle,
                    subtitle = accountResolvedSubtitle,
                    keywords = "account profile login sign in google email guest sync"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.AccountCircle,
                    title = accountResolvedTitle,
                    subtitle = accountResolvedSubtitle,
                    trailingText = if (!accountTitle.isNullOrBlank()) "Profile" else "Sign in",
                    onClick = onOpenAccount
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "veyra_premium",
                    section = SECTION_ACCOUNT,
                    title = "Veyra Premium",
                    subtitle = if (isPremiumLocked) "Ghost Pro, Encrypted Vault & Private DNS" else "Active subscription verified",
                    keywords = "premium subscription razorpay pro crown upgrade billing"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Security,
                    title = "Veyra Premium",
                    subtitle = if (isPremiumLocked) {
                        "Upgrade for Ghost Pro, Encrypted Vault & Private DNS"
                    } else {
                        "Active • ${premiumEntitlement.activePlan?.displayTitle ?: "Premium"}"
                    },
                    trailingBadge = {
                        PremiumCrownBadge(isLocked = isPremiumLocked, testTagName = "settings_premium_row_crown_badge")
                    },
                    onClick = { onOpenPremium(null) },
                    modifier = Modifier.testTag("settings_veyra_premium_row")
                )
            }
        )

        // 1. BASICS
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "search_engine",
                    section = SECTION_BASICS,
                    title = "Search engine",
                    subtitle = searchEngineLabel,
                    keywords = "default search engine google yandex duckduckgo bing brave custom url omnibox"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Search,
                    title = "Search engine",
                    subtitle = searchEngineLabel,
                    onClick = { activeDialog = SettingsDialogType.SEARCH_ENGINE },
                    modifier = Modifier.testTag("settings_search_engine_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "save_passwords",
                    section = SECTION_BASICS,
                    title = "Save passwords",
                    subtitle = "Offer to save website login credentials",
                    keywords = "passwords autofill credentials login manager save prompt"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Key,
                    title = "Save passwords",
                    subtitle = "Offer to save website login credentials",
                    checked = optSavePasswords,
                    onCheckedChange = {
                        optSavePasswords = it
                        onSavePasswordsChanged(it)
                    },
                    modifier = Modifier.testTag("settings_save_passwords_toggle")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "autofill_forms",
                    section = SECTION_BASICS,
                    title = "Autofill & passkeys",
                    subtitle = if (optAutofill) "Autofill enabled • Manage saved entries & providers" else "Autofill paused",
                    keywords = "passwords autofill passkeys fido2 webauthn saved entries forms"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Key,
                    title = "Autofill forms & logins",
                    subtitle = "Fill saved credentials automatically via Android Autofill",
                    checked = optAutofill,
                    onCheckedChange = {
                        optAutofill = it
                        onAutofillEnabledChanged(it)
                    },
                    modifier = Modifier.testTag("settings_autofill_toggle")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "manage_passkeys",
                    section = SECTION_BASICS,
                    title = "Manage passwords & passkeys",
                    subtitle = passkeyCapabilities?.summaryLabel ?: "Android Credential Manager & saved entries",
                    keywords = "manage passwords passkeys autofill credential manager"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Key,
                    title = "Manage saved entries & passkeys",
                    subtitle = passkeyCapabilities?.summaryLabel ?: "Android Password Manager & passkey providers",
                    onClick = { activeDialog = SettingsDialogType.PASSKEYS_AND_AUTOFILL },
                    modifier = Modifier.testTag("settings_manage_passkeys_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "saved_passwords_vault",
                    section = SECTION_BASICS,
                    title = "Saved passwords vault",
                    subtitle = savedPasswordsSummary,
                    keywords = "saved passwords vault biometric fingerprint lock logins credentials"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Fingerprint,
                    title = "Saved passwords vault",
                    subtitle = savedPasswordsSummary,
                    trailingText = if (savedPasswordsCount > 0) "$savedPasswordsCount" else "Open",
                    onClick = onOpenSavedPasswords,
                    modifier = Modifier.testTag("settings_saved_passwords_vault_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "homepage_toggle",
                    section = SECTION_BASICS,
                    title = "Homepage",
                    subtitle = if (!optHomepageEnabled) "Off" else preferences.defaultHomepageUrl.ifBlank { "Veyra New Tab Page" },
                    keywords = "homepage home button custom url new tab page start page"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Home,
                    title = "Homepage",
                    subtitle = if (!optHomepageEnabled) "Off" else preferences.defaultHomepageUrl.ifBlank { "Veyra New Tab Page" },
                    checked = optHomepageEnabled,
                    onCheckedChange = {
                        optHomepageEnabled = it
                        optShowHomeBtn = it
                        onHomepageEnabledChanged(it)
                    },
                    modifier = Modifier.testTag("settings_homepage_toggle")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "homepage_address",
                    section = SECTION_BASICS,
                    title = "Homepage web address",
                    subtitle = preferences.defaultHomepageUrl.ifBlank { "Veyra New Tab Page" },
                    keywords = "homepage url custom address start page"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Language,
                    title = "Homepage address",
                    subtitle = preferences.defaultHomepageUrl.ifBlank { "Veyra New Tab Page" },
                    onClick = { activeDialog = SettingsDialogType.DEFAULT_HOMEPAGE },
                    modifier = Modifier.testTag("settings_homepage_url_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "show_home_button",
                    section = SECTION_BASICS,
                    title = "Show Home button",
                    subtitle = "Display the Home button in the top browser toolbar",
                    keywords = "home button toolbar top bar show hide homepage"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Home,
                    title = "Show Home button",
                    subtitle = "Display the Home button in the top browser toolbar",
                    checked = optShowHomeBtn,
                    onCheckedChange = {
                        optShowHomeBtn = it
                        onShowHomeButtonChanged(it)
                    },
                    modifier = Modifier.testTag("settings_show_home_button")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "startup_behavior",
                    section = SECTION_BASICS,
                    title = "On startup",
                    subtitle = startupLabel,
                    keywords = "startup behavior launch open new tab continue where you left off restore session"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.PowerSettingsNew,
                    title = "On startup",
                    subtitle = startupLabel,
                    onClick = { activeDialog = SettingsDialogType.STARTUP_BEHAVIOR },
                    modifier = Modifier.testTag("settings_startup_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "open_links_new_tab",
                    section = SECTION_BASICS,
                    title = "Open external links in new tab",
                    subtitle = "Keep your active tab open when opening external URLs",
                    keywords = "external links new tab"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    title = "Open external links in new tab",
                    subtitle = "Keep your active tab open when opening external URLs",
                    checked = optOpenLinksNewTab,
                    onCheckedChange = {
                        optOpenLinksNewTab = it
                        onOpenLinksInNewTabChanged(it)
                    }
                )
            }
        )

        // 2. PRIVACY & SECURITY
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "delete_browsing_data",
                    section = SECTION_PRIVACY,
                    title = "Delete browsing data",
                    subtitle = "Clear history, cookies, cache, and site settings",
                    keywords = "delete clear browsing data history cookies cache clear cache wipe reset"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.DeleteSweep,
                    title = "Delete browsing data",
                    subtitle = "Clear history, cookies, cached images & files",
                    iconTint = VeyraErrorRed,
                    onClick = { showDeleteDataSheet = true },
                    modifier = Modifier.testTag("settings_delete_browsing_data_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "safe_browsing",
                    section = SECTION_PRIVACY,
                    title = "Safe Browsing",
                    subtitle = preferences.safeBrowsingLevel.label,
                    keywords = "safe browsing standard enhanced off phishing malware threat security protection"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Shield,
                    title = "Safe Browsing",
                    subtitle = preferences.safeBrowsingLevel.label,
                    onClick = { activeDialog = SettingsDialogType.SAFE_BROWSING },
                    modifier = Modifier.testTag("settings_safe_browsing_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "https_first",
                    section = SECTION_PRIVACY,
                    title = "Always use secure connections",
                    subtitle = "Upgrade sites to HTTPS and warn before loading HTTP (HTTPS-First)",
                    keywords = "https first https only secure connections ssl tls lock encryption"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Lock,
                    title = "Always use secure connections",
                    subtitle = "HTTPS-First mode • Upgrade insecure connections automatically",
                    checked = optHttpsFirst,
                    onCheckedChange = {
                        optHttpsFirst = it
                        onHttpsOnlyChanged(it)
                    },
                    modifier = Modifier.testTag("settings_https_first_toggle")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "do_not_track",
                    section = SECTION_PRIVACY,
                    title = "Send a \"Do Not Track\" request",
                    subtitle = "Include a Do Not Track header with your browsing traffic",
                    keywords = "do not track dnt privacy header tracking"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.VisibilityOff,
                    title = "Send a \"Do Not Track\" request",
                    subtitle = "Request that websites not track your browsing activity",
                    checked = optDoNotTrack,
                    onCheckedChange = {
                        optDoNotTrack = it
                        onSendDoNotTrackChanged(it)
                    },
                    modifier = Modifier.testTag("settings_do_not_track_toggle")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "private_dns_adblocker",
                    section = SECTION_PRIVACY,
                    title = privateDnsTitle,
                    subtitle = adBlockerStatusSummary,
                    keywords = "adblock adblocker ads block ads private dns doh adguard trackers"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Dns,
                    title = privateDnsTitle,
                    subtitle = adBlockerStatusSummary,
                    trailingText = adBlockerTrailingBadge,
                    trailingBadge = {
                        PremiumCrownBadge(isLocked = isPremiumLocked, testTagName = "settings_private_dns_crown_badge")
                    },
                    onClick = onOpenPrivateDnsAdBlocker
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "tracking_protection",
                    section = SECTION_PRIVACY,
                    title = "Enhanced Tracking Protection",
                    subtitle = "Block cross-site trackers inside Mozilla GeckoView",
                    keywords = "etp tracker privacy geckoview anti tracking"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Shield,
                    title = "Enhanced Tracking Protection",
                    subtitle = "Block cross-site trackers and social scripts",
                    checked = optTrackingProtection,
                    onCheckedChange = {
                        optTrackingProtection = it
                        onTrackingProtectionChanged(it)
                    }
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "private_incognito_mode",
                    section = SECTION_PRIVACY,
                    title = "Private (Incognito) Mode",
                    subtitle = if (isPrivateModeActive) "Active • Isolated dark session" else "Switch to dark isolated session",
                    keywords = "incognito private tab anonymous dark secret session"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Shield,
                    title = "Private (Incognito) Mode",
                    subtitle = if (isPrivateModeActive) "Active • No history saved" else "Switch to dark isolated session",
                    checked = isPrivateModeActive,
                    onCheckedChange = onTogglePrivateMode,
                    modifier = Modifier.testTag("settings_private_mode_toggle")
                )
            }
        )
        if (incognitoTabCount > 0) {
            add(
                SearchableSettingRow(
                    SettingsSearchEntry(
                        id = "end_incognito_session",
                        section = SECTION_PRIVACY,
                        title = "End Incognito Session",
                        subtitle = "Close all $incognitoTabCount private tab(s) and wipe session data",
                        keywords = "close private incognito tabs wipe clear session"
                    )
                ) {
                    VeyraSettingsItem(
                        icon = Icons.Default.DeleteSweep,
                        title = "End Incognito Session ($incognitoTabCount open)",
                        subtitle = "Close all private tabs and wipe session cookies",
                        iconTint = VeyraErrorRed,
                        onClick = onEndIncognitoSession,
                        modifier = Modifier.testTag("settings_end_incognito_session")
                    )
                }
            )
        }
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "ghost_control_center",
                    section = SECTION_PRIVACY,
                    title = "Veyra Ghost Mode Control Center",
                    subtitle = ghostModeSummary,
                    keywords = "ghost mode lock biometric pin self destruct timer shield panic"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Security,
                    title = "Veyra Ghost Mode Control Center",
                    subtitle = ghostModeSummary,
                    trailingText = if (isPrivateModeActive) "Active" else "Manage",
                    trailingBadge = {
                        PremiumCrownBadge(isLocked = isPremiumLocked, testTagName = "settings_ghost_crown_badge")
                    },
                    onClick = onOpenGhostControlCenter,
                    modifier = Modifier.testTag("settings_ghost_control_center")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "veyra_private_storage",
                    section = SECTION_PRIVACY,
                    title = "Veyra Private Storage",
                    subtitle = privateStorageSummary,
                    keywords = "private storage vault encrypted files android documents"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Lock,
                    title = "Veyra Private Storage",
                    subtitle = privateStorageSummary,
                    trailingText = "Vault",
                    trailingBadge = {
                        PremiumCrownBadge(isLocked = isPremiumLocked, testTagName = "settings_private_storage_crown_badge")
                    },
                    onClick = onOpenPrivateStorage,
                    modifier = Modifier.testTag("settings_private_storage")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "biometric_lock_private",
                    section = SECTION_PRIVACY,
                    title = "Biometric lock for private browsing",
                    subtitle = if (privateBiometricLockEnabled) "Require biometrics or PIN to resume private sessions" else "Private tabs resume without prompting",
                    keywords = "biometric fingerprint face unlock lock private incognito ghost session"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Fingerprint,
                    title = "Biometric lock for private browsing",
                    subtitle = if (privateBiometricLockEnabled) "Require biometrics or PIN to resume private sessions" else "Private tabs resume without prompting",
                    checked = privateBiometricLockEnabled,
                    onCheckedChange = { enable ->
                        val auth = securityAuthManager
                        if (!enable && auth != null && auth.hasAnyAuthenticationMethod()) {
                            pendingDisableLockTarget = "private"
                        } else {
                            onPrivateBiometricLockChanged(enable)
                        }
                    },
                    modifier = Modifier.testTag("settings_private_biometric_lock_toggle")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "biometric_lock_passwords",
                    section = SECTION_PRIVACY,
                    title = "Biometric lock for saved passwords",
                    subtitle = if (savedPasswordsLockEnabled) "Require biometrics or PIN to open saved passwords" else "Saved passwords open without prompting",
                    keywords = "biometric fingerprint face unlock lock saved passwords vault credentials"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Fingerprint,
                    title = "Biometric lock for saved passwords",
                    subtitle = if (savedPasswordsLockEnabled) "Require biometrics or PIN to open saved passwords" else "Saved passwords open without prompting",
                    checked = savedPasswordsLockEnabled,
                    onCheckedChange = { enable ->
                        val auth = securityAuthManager
                        if (!enable && auth != null && auth.isSavedPasswordsLockRequired()) {
                            pendingDisableLockTarget = "passwords"
                        } else {
                            onSavedPasswordsLockChanged(enable)
                        }
                    },
                    modifier = Modifier.testTag("settings_passwords_biometric_lock_toggle")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "ai_chat_storage_privacy",
                    section = SECTION_PRIVACY,
                    title = "AI Chat Storage: Local Only",
                    subtitle = "Encrypted on-device SQLCipher vault • Never synced or backed up",
                    keywords = "ai chat storage local only privacy encrypted sqlcipher keystore gemma wipe clear"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Lock,
                    title = "AI Chat Storage: Local Only",
                    subtitle = "Encrypted on-device SQLCipher vault • Never synced or backed up",
                    trailingText = "Local Only",
                    onClick = { activeDialog = SettingsDialogType.AI_CHAT_PRIVACY },
                    modifier = Modifier.testTag("settings_ai_chat_privacy_row")
                )
            }
        )

        // 3. APPEARANCE & UX
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "theme_mode",
                    section = SECTION_APPEARANCE,
                    title = "Theme",
                    subtitle = preferences.themeMode.label,
                    keywords = "dark mode darkmode light mode lightmode theme system default appearance"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.DarkMode,
                    title = "Theme",
                    subtitle = preferences.themeMode.label,
                    onClick = { activeDialog = SettingsDialogType.THEME_MODE },
                    modifier = Modifier.testTag("settings_theme_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "text_scaling",
                    section = SECTION_APPEARANCE,
                    title = "Text scaling",
                    subtitle = "${preferences.pageZoomPercent}% (50% to 200% with live preview)",
                    keywords = "text scaling font size zoom page zoom accessibility readability"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.TextFields,
                    title = "Text scaling",
                    subtitle = "Default webpage zoom & text scale",
                    trailingText = "${preferences.pageZoomPercent}%",
                    onClick = { activeDialog = SettingsDialogType.TEXT_SCALING },
                    modifier = Modifier.testTag("settings_text_scaling_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "force_enable_zoom",
                    section = SECTION_APPEARANCE,
                    title = "Force enable zoom",
                    subtitle = "Override a website's request to prevent zooming in",
                    keywords = "force enable zoom pinch zoom accessibility scale"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.ZoomIn,
                    title = "Force enable zoom",
                    subtitle = "Override website restrictions that block pinch-to-zoom",
                    checked = optForceZoom,
                    onCheckedChange = {
                        optForceZoom = it
                        onForceEnableZoomChanged(it)
                    },
                    modifier = Modifier.testTag("settings_force_zoom_toggle")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "toolbar_shortcut",
                    section = SECTION_APPEARANCE,
                    title = "Toolbar shortcut",
                    subtitle = preferences.toolbarShortcut.label,
                    keywords = "toolbar shortcut quick action button new tab share voice pc mode bookmark"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.TouchApp,
                    title = "Toolbar shortcut",
                    subtitle = preferences.toolbarShortcut.label,
                    onClick = { activeDialog = SettingsDialogType.TOOLBAR_SHORTCUT },
                    modifier = Modifier.testTag("settings_toolbar_shortcut_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "desktop_site_default",
                    section = SECTION_APPEARANCE,
                    title = "Desktop site by default",
                    subtitle = "Request desktop layouts for newly opened tabs",
                    keywords = "desktop site user agent pc mode mobile"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.DesktopWindows,
                    title = "Desktop site by default",
                    subtitle = "Request desktop layouts for new tabs",
                    checked = optDesktopDefault,
                    onCheckedChange = {
                        optDesktopDefault = it
                        onDesktopModeDefaultChanged(it)
                    }
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "accent_color",
                    section = SECTION_APPEARANCE,
                    title = "Accent color",
                    subtitle = preferences.accentPreset.label,
                    keywords = "accent color palette highlight"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Palette,
                    title = "Accent color",
                    subtitle = preferences.accentPreset.label,
                    trailingBadge = {
                        PremiumCrownBadge(isLocked = isPremiumLocked, testTagName = "settings_accent_crown_badge")
                    },
                    onClick = {
                        if (isPremiumLocked) onOpenPremium(PremiumFeature.PRO_APPEARANCE)
                        else activeDialog = SettingsDialogType.ACCENT_COLOR
                    },
                    modifier = Modifier.testTag("settings_accent_color_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "homepage_background",
                    section = SECTION_APPEARANCE,
                    title = "Homepage background",
                    subtitle = preferences.homeWallpaper.label,
                    keywords = "wallpaper background backdrop home"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Wallpaper,
                    title = "Homepage background",
                    subtitle = preferences.homeWallpaper.label,
                    trailingBadge = {
                        PremiumCrownBadge(isLocked = isPremiumLocked, testTagName = "settings_wallpaper_crown_badge")
                    },
                    onClick = {
                        if (isPremiumLocked) onOpenPremium(PremiumFeature.PRO_APPEARANCE)
                        else activeDialog = SettingsDialogType.WALLPAPER
                    },
                    modifier = Modifier.testTag("settings_wallpaper_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "show_shortcuts_home",
                    section = SECTION_APPEARANCE,
                    title = "Show shortcuts on New Tab Page",
                    subtitle = "Display quick website icons on start page",
                    keywords = "shortcuts pinned sites home start page"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Home,
                    title = "Show shortcuts on New Tab Page",
                    checked = optShowShortcuts,
                    onCheckedChange = {
                        optShowShortcuts = it
                        onShowShortcutsChanged(it)
                    }
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "show_bookmarks_home",
                    section = SECTION_APPEARANCE,
                    title = "Show bookmarks on New Tab Page",
                    subtitle = "Display saved bookmarks on home screen",
                    keywords = "bookmarks start page home favorites"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Home,
                    title = "Show bookmarks on New Tab Page",
                    checked = optShowBookmarks,
                    onCheckedChange = {
                        optShowBookmarks = it
                        onShowBookmarksOnHomeChanged(it)
                    }
                )
            }
        )
        if (com.example.FeatureFlags.isPcModeEnabled) {
            add(
                SearchableSettingRow(
                    SettingsSearchEntry(
                        id = "pc_mode",
                        section = SECTION_APPEARANCE,
                        title = "PC Mode",
                        subtitle = "Desktop viewport & virtual trackpad",
                        keywords = "pc mode pcmode desktop virtual mouse cursor trackpad"
                    )
                ) {
                    VeyraSettingsItem(
                        icon = Icons.Default.Computer,
                        title = "PC Mode",
                        subtitle = "Desktop viewport & virtual trackpad",
                        checked = preferences.pcModeEnabled,
                        onCheckedChange = onPcModeToggled,
                        modifier = Modifier.testTag("settings_pc_mode_toggle")
                    )
                }
            )
            add(
                SearchableSettingRow(
                    SettingsSearchEntry(
                        id = "pc_cursor_size",
                        section = SECTION_APPEARANCE,
                        title = "PC Arrow Size",
                        subtitle = "${preferences.pcCursorSizePx}px",
                        keywords = "pc arrow size cursor scale mouse pointer"
                    )
                ) {
                    VeyraSettingsItem(
                        icon = Icons.Default.Mouse,
                        title = "PC Arrow Size",
                        subtitle = "Virtual cursor scale (16px – 48px)",
                        trailingText = "${preferences.pcCursorSizePx}px",
                        onClick = { activeDialog = SettingsDialogType.PC_CURSOR_SIZE },
                        modifier = Modifier.testTag("settings_pc_arrow_size")
                    )
                }
            )
            add(
                SearchableSettingRow(
                    SettingsSearchEntry(
                        id = "pc_cursor_sensitivity",
                        section = SECTION_APPEARANCE,
                        title = "PC Cursor Sensitivity",
                        subtitle = String.format(Locale.US, "%.2fx", preferences.pcCursorSensitivity),
                        keywords = "cursor sensitivity speed trackpad touchpad"
                    )
                ) {
                    VeyraSettingsItem(
                        icon = Icons.Default.Tune,
                        title = "PC Cursor Sensitivity",
                        subtitle = "Trackpad & touchpad pointer speed",
                        trailingText = String.format(Locale.US, "%.2fx", preferences.pcCursorSensitivity),
                        onClick = { activeDialog = SettingsDialogType.PC_CURSOR_SENSITIVITY },
                        modifier = Modifier.testTag("settings_pc_cursor_sensitivity")
                    )
                }
            )
        }

        // 4. ADVANCED
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "site_settings",
                    section = SECTION_ADVANCED,
                    title = "Site settings",
                    subtitle = "All sites, cookies, camera, mic, location, JS, pop-ups & ads",
                    keywords = "site settings website permissions cookies camera mic location javascript popups ads sound"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Tune,
                    title = "Site settings",
                    subtitle = "All sites, permissions, exceptions & on-device data",
                    onClick = onOpenWebsitePermissions,
                    modifier = Modifier.testTag("settings_site_settings_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "download_location",
                    section = SECTION_ADVANCED,
                    title = "Downloads",
                    subtitle = "Download location: $locationLabel",
                    keywords = "downloads default download location folder directory storage"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Download,
                    title = "Download location",
                    subtitle = locationLabel,
                    onClick = { activeDialog = SettingsDialogType.DOWNLOAD_LOCATION },
                    modifier = Modifier.testTag("settings_download_location_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "ask_where_to_save",
                    section = SECTION_ADVANCED,
                    title = "Ask where to save files",
                    subtitle = "Prompt for destination folder before each download",
                    keywords = "ask where to save files downloads prompt folder"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Download,
                    title = "Ask where to save files",
                    subtitle = "Prompt for folder before downloading",
                    checked = optAskWhereToSave,
                    onCheckedChange = {
                        optAskWhereToSave = it
                        onAskWhereToSaveChanged(it)
                    },
                    modifier = Modifier.testTag("settings_ask_where_to_save_toggle")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "preferred_language",
                    section = SECTION_ADVANCED,
                    title = "Languages",
                    subtitle = "Display language: ${preferences.preferredLanguage}",
                    keywords = "languages display language locale translation"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Language,
                    title = "Languages",
                    subtitle = preferences.preferredLanguage,
                    onClick = { activeDialog = SettingsDialogType.PREFERRED_LANGUAGE },
                    modifier = Modifier.testTag("settings_language_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "offer_translate",
                    section = SECTION_ADVANCED,
                    title = "Offer to translate pages",
                    subtitle = "Suggest translating pages written in other languages",
                    keywords = "translate pages languages offer translation"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Translate,
                    title = "Offer to translate pages",
                    subtitle = "Suggest translating pages not in your preferred language",
                    checked = optOfferTranslate,
                    onCheckedChange = {
                        optOfferTranslate = it
                        onOfferTranslatePagesChanged(it)
                    },
                    modifier = Modifier.testTag("settings_offer_translate_toggle")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "website_notifications",
                    section = SECTION_ADVANCED,
                    title = "Notifications",
                    subtitle = notificationsSubtitle,
                    keywords = "notifications alerts push channels sound vibration"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Notifications,
                    title = "Notifications",
                    subtitle = notificationsSubtitle,
                    onClick = onOpenNotificationSettings
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "media_autoplay",
                    section = SECTION_ADVANCED,
                    title = "Allow media autoplay",
                    subtitle = "Permit websites to automatically play audio and video",
                    keywords = "video audio sound autoplay mute media"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.PlayCircle,
                    title = "Allow media autoplay",
                    subtitle = "Permit sites to auto-play video and audio",
                    checked = optAutoplay,
                    onCheckedChange = {
                        optAutoplay = it
                        onAutoplayAllowedChanged(it)
                    }
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "engine_info",
                    section = SECTION_ADVANCED,
                    title = "About Veyra",
                    subtitle = "Version ${BuildConfig.VERSION_NAME} • Mozilla GeckoView ${engineInfo.version}",
                    keywords = "about veyra version engine geckoview info build"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Info,
                    title = "About Veyra",
                    subtitle = "Version ${BuildConfig.VERSION_NAME} • GeckoView ${engineInfo.version}",
                    onClick = { activeDialog = SettingsDialogType.ENGINE_INFO },
                    modifier = Modifier.testTag("settings_about_veyra_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "diagnostics",
                    section = SECTION_ADVANCED,
                    title = "Diagnostics & open-source notices",
                    subtitle = "Debug logs, privacy policy, terms & support",
                    keywords = "debug diagnostics open source licenses privacy policy terms support"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.BugReport,
                    title = "Diagnostics & legal",
                    subtitle = "Engine logs, privacy policy & open-source licenses",
                    onClick = { activeDialog = SettingsDialogType.DEBUG_INFO }
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "ai_download_center",
                    section = SECTION_ADVANCED,
                    title = "AI Helper Download Center",
                    subtitle = "Download, verify, and install Gemma 4 E2B offline model",
                    keywords = "ai helper veyra ai download center gemma gemma4 offline model installer gguf"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Memory,
                    title = "AI Helper Download Center",
                    subtitle = "One-click offline AI package download & install",
                    leadingContent = { VeyraAIIcon(size = 20.dp) },
                    onClick = onOpenAiDownloadCenter,
                    modifier = Modifier.testTag("settings_ai_download_center_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "local_ai_diagnostic",
                    section = SECTION_ADVANCED,
                    title = "Local AI Runtime (Phase 1 Diagnostic)",
                    subtitle = "Gemma 4 / llama.cpp ARM64 runtime, RAM check & local GGUF test",
                    keywords = "local ai gemma gemma4 gguf llama llama.cpp native runtime diagnostic inference offline"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.Memory,
                    title = "Local AI Runtime (Phase 1 Diagnostic)",
                    subtitle = "ARM64 llama.cpp runtime, RAM check & local .gguf test",
                    onClick = { activeDialog = SettingsDialogType.LOCAL_AI_DIAGNOSTIC },
                    modifier = Modifier.testTag("settings_local_ai_diagnostic_row")
                )
            }
        )
        add(
            SearchableSettingRow(
                SettingsSearchEntry(
                    id = "reset_all_settings",
                    section = SECTION_ADVANCED,
                    title = "Reset all settings to default",
                    subtitle = "Restore Veyra preferences and site rules to defaults",
                    keywords = "reset all settings default factory restore clear preferences"
                )
            ) {
                VeyraSettingsItem(
                    icon = Icons.Default.RestartAlt,
                    title = "Reset all settings to default",
                    subtitle = "Restore preferences & per-site overrides to defaults",
                    iconTint = VeyraErrorRed,
                    onClick = { activeDialog = SettingsDialogType.RESET_ALL_SETTINGS },
                    modifier = Modifier.testTag("settings_reset_all_row")
                )
            }
        )
    }

    val filteredRows = remember(allSettings, searchQuery, selectedSidebarSection) {
        val searchMatches = SettingsSearchMatcher.filter(allSettings, searchQuery) { it.entry }
        if (searchQuery.isNotBlank() || selectedSidebarSection == null) {
            searchMatches
        } else {
            searchMatches.filter { it.entry.section == selectedSidebarSection }
        }
    }

    val groupedRows = remember(filteredRows) {
        filteredRows.groupBy { it.entry.section }.entries.toList()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen")
    ) {
        val isTwoPane = maxWidth >= 720.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Sticky Header (`<- Settings`) + Instant Search Bar (`Search settings...`)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("settings_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back_desc)
                            )
                        }
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Instant Search Bar
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 46.dp)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search settings…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                        .size(32.dp)
                                        .testTag("settings_search_clear")
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            }

            if (isTwoPane) {
                Row(modifier = Modifier.fillMaxSize()) {
                    SettingsSidebar(
                        selectedSection = if (searchQuery.isNotBlank()) null else selectedSidebarSection,
                        onSelectSection = { section ->
                            searchQuery = ""
                            selectedSidebarSection = section
                        },
                        modifier = Modifier
                            .width(248.dp)
                            .fillMaxHeight()
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    SettingsContentList(
                        searchQuery = searchQuery,
                        filteredCount = filteredRows.size,
                        groupedRows = groupedRows,
                        onClearSearch = {
                            searchQuery = ""
                            focusManager.clearFocus()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            } else {
                SettingsContentList(
                    searchQuery = searchQuery,
                    filteredCount = filteredRows.size,
                    groupedRows = groupedRows,
                    onClearSearch = {
                        searchQuery = ""
                        focusManager.clearFocus()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    if (showDeleteDataSheet) {
        DeleteBrowsingDataSheet(
            onConfirmDelete = onClearBrowsingData,
            onDismiss = { showDeleteDataSheet = false }
        )
    }

    SettingsDialogHost(
        activeDialog = activeDialog,
        preferences = preferences,
        engineInfo = engineInfo,
        passkeyCapabilities = passkeyCapabilities,
        onSearchEngineSelected = onSearchEngineSelected,
        onCustomSearchEngineSaved = onCustomSearchEngineSaved,
        onStartupBehaviorSelected = onStartupBehaviorSelected,
        onDefaultHomepageSaved = onDefaultHomepageSaved,
        onSafeBrowsingSelected = onSafeBrowsingLevelSelected,
        onThemeModeSelected = onThemeModeSelected,
        onAccentPresetSelected = onAccentPresetSelected,
        onHomeWallpaperSelected = onHomeWallpaperSelected,
        onPageZoomChanged = onPageZoomChanged,
        onToolbarShortcutSelected = onToolbarShortcutSelected,
        onPreferredLanguageSelected = onPreferredLanguageSelected,
        onDefaultDownloadLocationSelected = onDefaultDownloadLocationSelected,
        onPickCustomDownloadFolder = onPickCustomDownloadFolder,
        onMaxSimultaneousDownloadsChanged = onMaxSimultaneousDownloadsChanged,
        onLargeFileThresholdMbChanged = onLargeFileThresholdMbChanged,
        onResetAllSettingsConfirmed = onResetAllSettings,
        onInputModeSelected = onInputModeSelected,
        onPcPointerModeSelected = onPcPointerModeSelected,
        onPcCursorSizePxChanged = onPcCursorSizePxChanged,
        onPcCursorSensitivityChanged = onPcCursorSensitivityChanged,
        onOpenAutofillSettings = onOpenAutofillSettings,
        onOpenSavedPasswords = onOpenSavedPasswords,
        onClearAllLocalAiChats = onClearAllLocalAiChats,
        onDismiss = { activeDialog = SettingsDialogType.NONE }
    )

    val authForConfirm = securityAuthManager
    if (pendingDisableLockTarget != null && authForConfirm != null) {
        val disablingPasswords = pendingDisableLockTarget == "passwords"
        com.example.ui.ghost.SecurityReauthConfirmDialog(
            title = "Confirm Identity",
            subtitle = if (disablingPasswords) {
                "Authenticate to disable biometric lock for saved passwords."
            } else {
                "Authenticate to disable biometric lock for private browsing sessions."
            },
            authManager = authForConfirm,
            biometricEnabled = if (disablingPasswords) savedPasswordsLockEnabled else privateBiometricLockEnabled,
            pinConfigured = pinConfigured,
            onConfirmed = {
                if (disablingPasswords) {
                    onSavedPasswordsLockChanged(false)
                } else {
                    onPrivateBiometricLockChanged(false)
                }
                pendingDisableLockTarget = null
            },
            onDismiss = { pendingDisableLockTarget = null }
        )
    }
}

@Composable
private fun SettingsSidebar(
    selectedSection: String?,
    onSelectSection: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val items = listOf(
        Triple(null, "All settings", Icons.Default.Tune),
        Triple(SECTION_BASICS, SECTION_BASICS, Icons.Default.Search),
        Triple(SECTION_PRIVACY, SECTION_PRIVACY, Icons.Default.Shield),
        Triple(SECTION_APPEARANCE, SECTION_APPEARANCE, Icons.Default.Palette),
        Triple(SECTION_ADVANCED, SECTION_ADVANCED, Icons.Default.Code),
        Triple(SECTION_ACCOUNT, SECTION_ACCOUNT, Icons.Default.AccountCircle)
    )
    LazyColumn(
        modifier = modifier.padding(vertical = 8.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEach { (sectionKey, label, icon) ->
            item(key = label) {
                val selected = selectedSection == sectionKey
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .clickable { onSelectSection(sectionKey) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsContentList(
    searchQuery: String,
    filteredCount: Int,
    groupedRows: List<Map.Entry<String, List<SearchableSettingRow>>>,
    onClearSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (searchQuery.isNotBlank()) {
                item(key = "search_result_count") {
                    Text(
                        text = "$filteredCount matching setting${if (filteredCount == 1) "" else "s"}",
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
                        shape = RoundedCornerShape(16.dp),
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
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "No matching settings",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Try searching for \"dark mode\", \"clear cache\", \"zoom\", \"ads\", or \"search engine\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(4.dp))
                            VeyraPrimaryButton(
                                text = "Clear search",
                                onClick = onClearSearch,
                                testTag = "settings_search_empty_clear"
                            )
                        }
                    }
                }
            } else {
                groupedRows.forEach { (sectionTitle, sectionItems) ->
                    item(key = "section_$sectionTitle") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = sectionTitle,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    if (sectionTitle == SECTION_ADVANCED && searchQuery.isBlank()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            VeyraLogoMark(size = 40.dp, cornerRadius = 11.dp)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(R.string.app_name),
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = "Version ${BuildConfig.VERSION_NAME} • ${stringResource(R.string.developer_name)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                    }
                                    sectionItems.forEachIndexed { idx, row ->
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                                modifier = Modifier.padding(horizontal = 16.dp)
                                            )
                                        }
                                        row.content()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
