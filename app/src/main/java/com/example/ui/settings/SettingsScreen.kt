package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Code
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
import androidx.compose.material.icons.filled.ViewCompact
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.browser.GeckoEngineInfo
import com.example.browser.PasskeyCapabilityReport
import com.example.browser.WebAuthDiagnostics
import com.example.designsystem.VeyraLogoMark
import com.example.designsystem.VeyraPrimaryButton
import com.example.designsystem.VeyraSettingsItem
import com.example.designsystem.VeyraTopBar
import com.example.privacy.ClearDataOptions
import com.example.search.SearchEngineType
import com.example.settings.AccentPreset
import com.example.settings.BrowserPreferences
import com.example.settings.HomeWallpaper
import com.example.settings.StartupBehavior
import com.example.settings.ThemeMode
import com.example.ui.theme.AccentAzureDark
import com.example.ui.theme.AccentCyanDark
import com.example.ui.theme.AccentTealDark
import com.example.ui.theme.AccentVioletDark
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraErrorRed
import kotlin.math.roundToInt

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
    onOpenSystemDownloads: () -> Unit,
    onOpenAutofillSettings: () -> Unit = {},
    onOpenWebsitePermissions: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenNotificationCenter: () -> Unit,
    adBlockerStatusSummary: String = "Automatic • AdGuard DNS",
    adBlockerTrailingBadge: String = "On",
    onOpenPrivateDnsAdBlocker: () -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var activeDialog by remember { mutableStateOf(SettingsDialogType.NONE) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            VeyraTopBar(
                title = stringResource(R.string.settings_title),
                subtitle = "VEYRA Browser • v${BuildConfig.VERSION_NAME}",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // 0. ACCOUNT
                item {
                    SettingsSectionCard(title = "ACCOUNT") {
                        VeyraSettingsItem(
                            icon = Icons.Default.AccountCircle,
                            title = accountTitle?.ifBlank { null } ?: "Sign in to VEYRA",
                            subtitle = accountSubtitle?.ifBlank { null }
                                ?: "Continue with Google or Email • Guest browsing remains available",
                            trailingText = if (!accountTitle.isNullOrBlank()) "Profile" else "Sign In",
                            onClick = onOpenAccount
                        )
                    }
                }

                // 1. GENERAL
                item {
                    SettingsSectionCard(title = "GENERAL") {
                        VeyraSettingsItem(
                            icon = Icons.Default.Home,
                            title = "Default Homepage",
                            subtitle = preferences.defaultHomepageUrl.ifBlank { "VEYRA Start Page" },
                            onClick = { activeDialog = SettingsDialogType.DEFAULT_HOMEPAGE }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Search,
                            title = "Default Search Engine",
                            subtitle = "Used for address bar and voice queries",
                            trailingText = preferences.searchEngine.displayName,
                            onClick = { activeDialog = SettingsDialogType.SEARCH_ENGINE }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.OpenInNew,
                            title = "Open External Links in New Tab",
                            subtitle = "Keep your current tab open when launching external web links",
                            checked = preferences.openLinksInNewTab,
                            onCheckedChange = onOpenLinksInNewTabChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.PowerSettingsNew,
                            title = "Startup Preference",
                            subtitle = preferences.startupBehavior.label,
                            onClick = { activeDialog = SettingsDialogType.STARTUP_BEHAVIOR }
                        )
                    }
                }

                // 2. APPEARANCE
                item {
                    SettingsSectionCard(title = "APPEARANCE") {
                        VeyraSettingsItem(
                            icon = Icons.Default.DarkMode,
                            title = "Theme Mode",
                            subtitle = "Dark-first Midnight Navy or Ice Light",
                            trailingText = preferences.themeMode.label,
                            onClick = { activeDialog = SettingsDialogType.THEME_MODE }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Palette,
                            title = "Accent Color",
                            subtitle = "Highlight tone across controls and indicators",
                            trailingText = preferences.accentPreset.label,
                            onClick = { activeDialog = SettingsDialogType.ACCENT_COLOR }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Wallpaper,
                            title = "Homepage Background",
                            subtitle = "Start Page visual backdrop style",
                            trailingText = preferences.homeWallpaper.label,
                            onClick = { activeDialog = SettingsDialogType.WALLPAPER }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Home,
                            title = "Show Shortcuts on Start Page",
                            checked = preferences.showShortcutsOnHome,
                            onCheckedChange = onShowShortcutsChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Home,
                            title = "Show Bookmarks on Start Page",
                            checked = preferences.showBookmarksOnHome,
                            onCheckedChange = onShowBookmarksOnHomeChanged
                        )
                    }
                }

                // 3. PRIVACY AND SECURITY
                item {
                    SettingsSectionCard(title = "PRIVACY & SECURITY") {
                        VeyraSettingsItem(
                            icon = Icons.Default.Dns,
                            title = stringResource(R.string.private_dns_screen_title),
                            subtitle = adBlockerStatusSummary,
                            trailingText = adBlockerTrailingBadge,
                            onClick = onOpenPrivateDnsAdBlocker
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Shield,
                            title = "Enhanced Tracking Protection",
                            subtitle = "Block known cross-site trackers inside Mozilla GeckoView",
                            checked = preferences.trackingProtectionEnabled,
                            onCheckedChange = onTrackingProtectionChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Security,
                            title = "Website Permissions",
                            subtitle = "Manage Camera, Mic, Location, Popups & JS per website",
                            onClick = onOpenWebsitePermissions
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Cookie,
                            title = "Accept Website Cookies",
                            subtitle = "Required for signing into websites and keeping sessions",
                            checked = preferences.acceptCookies,
                            onCheckedChange = onAcceptCookiesChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Cookie,
                            title = "Block Third-Party Tracking Cookies",
                            subtitle = "Limit cross-site tracking cookies while keeping logins working",
                            checked = preferences.blockThirdPartyCookies,
                            onCheckedChange = onBlockThirdPartyCookiesChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Lock,
                            title = "HTTPS-Only Mode",
                            subtitle = "Automatically upgrade insecure HTTP connections to HTTPS",
                            checked = preferences.httpsOnly,
                            onCheckedChange = onHttpsOnlyChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Key,
                            title = stringResource(R.string.passkeys_and_autofill_title),
                            subtitle = passkeyCapabilities?.summaryLabel
                                ?: stringResource(R.string.passkeys_and_autofill_subtitle),
                            onClick = { activeDialog = SettingsDialogType.PASSKEYS_AND_AUTOFILL }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.DeleteSweep,
                            title = "Clear Browsing Data",
                            subtitle = "Delete history, cookies, cache, or site storage",
                            iconTint = VeyraErrorRed,
                            onClick = { activeDialog = SettingsDialogType.CLEAR_DATA }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Shield,
                            title = "Open New Private Tab",
                            subtitle = "Browse without saving local history or new bookmarks",
                            onClick = onOpenNewPrivateTab
                        )
                    }
                }

                // 4. BROWSING
                item {
                    SettingsSectionCard(title = "BROWSING") {
                        VeyraSettingsItem(
                            icon = Icons.Default.DesktopWindows,
                            title = "Desktop Site by Default",
                            subtitle = "Request desktop layouts for newly opened tabs",
                            checked = preferences.desktopModeDefault,
                            onCheckedChange = onDesktopModeDefaultChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.TextFields,
                            title = "Page Zoom & Text Scaling",
                            subtitle = "Adjust GeckoView webpage font scale",
                            trailingText = "${preferences.pageZoomPercent}%",
                            onClick = { activeDialog = SettingsDialogType.PAGE_ZOOM }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.PlayCircle,
                            title = "Allow Media Autoplay",
                            subtitle = "Permit websites to automatically play video and audio",
                            checked = preferences.autoplayAllowed,
                            onCheckedChange = onAutoplayAllowedChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Notifications,
                            title = "Website Notifications",
                            subtitle = if (unreadNotificationCount > 0) "$unreadNotificationCount unread alerts" else "Channel & per-site alerts",
                            onClick = onOpenNotificationSettings
                        )
                    }
                }

                // 4B. DOWNLOAD MANAGER SETTINGS
                item {
                    val locationLabel = when (preferences.defaultDownloadLocation) {
                        "custom" -> if (preferences.customDownloadTreeUri.isNotBlank()) "Custom Folder (SAF)" else "Downloads / VEYRA"
                        "app_private" -> "App-Scoped Downloads"
                        else -> "Downloads / VEYRA"
                    }
                    SettingsSectionCard(title = stringResource(R.string.download_settings_section)) {
                        VeyraSettingsItem(
                            icon = Icons.Default.Download,
                            title = "Default Download Location",
                            subtitle = locationLabel,
                            onClick = { activeDialog = SettingsDialogType.DOWNLOAD_LOCATION }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Download,
                            title = "Ask Where to Save Each File",
                            subtitle = "Prompt to choose destination folder before downloading",
                            checked = preferences.askWhereToSave,
                            onCheckedChange = onAskWhereToSaveChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Download,
                            title = "Confirm Website Download Requests",
                            subtitle = "Ask permission before websites initiate file downloads",
                            checked = preferences.askBeforeDownload,
                            onCheckedChange = onAskBeforeDownloadChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.ViewCompact,
                            title = "Maximum Simultaneous Downloads",
                            subtitle = "Concurrent active transfers (queued items start automatically)",
                            trailingText = "${preferences.maxSimultaneousDownloads}",
                            onClick = { activeDialog = SettingsDialogType.MAX_SIMULTANEOUS_DOWNLOADS }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Download,
                            title = "Wi-Fi Only Downloads",
                            subtitle = "Pause downloads automatically when switched to cellular data",
                            checked = preferences.wifiOnlyDownloads,
                            onCheckedChange = onWifiOnlyDownloadsChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Download,
                            title = "Download Over Mobile Data",
                            subtitle = "Allow active transfers over cellular networks when Wi-Fi Only is off",
                            checked = preferences.downloadOverMobileData,
                            onCheckedChange = onDownloadOverMobileDataChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Download,
                            title = "Automatic Retry on Network Drops",
                            subtitle = "Retry transient connection errors with exponential backoff",
                            checked = preferences.autoRetryDownloads,
                            onCheckedChange = onAutoRetryDownloadsChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Notifications,
                            title = "Download Progress Notifications",
                            subtitle = "Show real-time speed, ETA & pause/cancel controls in status bar",
                            checked = preferences.downloadNotificationsEnabled,
                            onCheckedChange = onDownloadNotificationsChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Notifications,
                            title = "Completion & Failure Alerts",
                            subtitle = "Notify when downloads finish or need retry",
                            checked = preferences.downloadCompletionNotificationsEnabled,
                            onCheckedChange = onDownloadCompletionNotificationsChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.PowerSettingsNew,
                            title = "Pause Downloads in Battery Saver",
                            subtitle = "Hold background transfers while Android Battery Saver is active",
                            checked = preferences.pauseDownloadsOnBatterySaver,
                            onCheckedChange = onPauseDownloadsOnBatterySaverChanged
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Shield,
                            title = "Warn Before Large Downloads",
                            subtitle = "Ask confirmation for files larger than ${preferences.largeFileThresholdMb} MB",
                            checked = preferences.askBeforeLargeDownload,
                            onCheckedChange = onAskBeforeLargeDownloadChanged
                        )
                        if (preferences.askBeforeLargeDownload) {
                            SettingsDivider()
                            VeyraSettingsItem(
                                icon = Icons.Default.Download,
                                title = "Large File Warning Threshold",
                                subtitle = "Prompt before starting files above this size",
                                trailingText = "${preferences.largeFileThresholdMb} MB",
                                onClick = { activeDialog = SettingsDialogType.LARGE_FILE_THRESHOLD }
                            )
                        }
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.DeleteSweep,
                            title = "Clear Completed Downloads History",
                            subtitle = "Remove completed entries from VEYRA Downloads list",
                            onClick = onClearCompletedDownloads
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Download,
                            title = "Open Device Downloads Folder",
                            subtitle = "View saved files in Android Downloads",
                            onClick = onOpenSystemDownloads
                        )
                    }
                }

                // 5. ADVANCED
                item {
                    SettingsSectionCard(title = "ADVANCED") {
                        VeyraSettingsItem(
                            icon = Icons.Default.CleaningServices,
                            title = "Clear GeckoView Cache",
                            subtitle = "Free temporary page files without signing out of websites",
                            onClick = onClearCacheOnly
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Security,
                            title = "Website Data & Site Controls",
                            subtitle = "Inspect and reset saved site permissions & storage",
                            onClick = onOpenWebsitePermissions
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Memory,
                            title = "Browser Engine Information",
                            subtitle = "${engineInfo.engineName} ${engineInfo.version}",
                            onClick = { activeDialog = SettingsDialogType.ENGINE_INFO }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.BugReport,
                            title = "Diagnostics & Debug Info",
                            subtitle = "Package, runtime state & redacted navigation logs",
                            onClick = { activeDialog = SettingsDialogType.DEBUG_INFO }
                        )
                    }
                }

                // 6. ABOUT
                item {
                    SettingsSectionCard(title = "ABOUT") {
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
                        VeyraSettingsItem(
                            icon = Icons.Default.Code,
                            title = "Open-Source Notices",
                            subtitle = "Mozilla GeckoView (MPL-2.0), AndroidX, Kotlin & libraries",
                            onClick = { activeDialog = SettingsDialogType.OPEN_SOURCE }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Policy,
                            title = "Privacy Policy",
                            subtitle = "How VEYRA handles local browsing data & permissions",
                            onClick = { activeDialog = SettingsDialogType.PRIVACY_POLICY }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Gavel,
                            title = "Terms & Conditions",
                            subtitle = "Software usage terms for VEYRA Browser",
                            onClick = { activeDialog = SettingsDialogType.TERMS }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.SupportAgent,
                            title = "Contact & Support",
                            subtitle = "Published by Aura Community ACT",
                            onClick = { activeDialog = SettingsDialogType.CONTACT_SUPPORT }
                        )
                        SettingsDivider()
                        VeyraSettingsItem(
                            icon = Icons.Default.Notifications,
                            title = "Notification History",
                            subtitle = "Review alerts saved in VEYRA Notification Center",
                            onClick = onOpenNotificationCenter
                        )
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
