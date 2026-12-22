package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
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
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.FeatureFlags
import com.example.R
import com.example.browser.GeckoEngineInfo
import com.example.browser.PasskeyCapabilityReport
import com.example.browser.WebAuthDiagnostics
import com.example.designsystem.VeyraLogoMark
import com.example.designsystem.VeyraPrimaryButton
import com.example.premium.PremiumEntitlementSnapshot
import com.example.premium.PremiumFeature
import com.example.privacy.ClearDataOptions
import com.example.search.SearchEngineType
import com.example.settings.AccentPreset
import com.example.settings.BrowserPreferences
import com.example.settings.HomeWallpaper
import com.example.settings.PcModeStore
import com.example.settings.SafeBrowsingLevel
import com.example.settings.StartupBehavior
import com.example.settings.ThemeMode
import com.example.settings.ToolbarShortcutAction
import com.example.ui.theme.AuraDangerRed
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Renders the dedicated detail screen for any selected setting inside the hierarchical
 * VEYRA Settings experience while binding directly to the existing preference callbacks.
 */
@Composable
internal fun SettingsDetailPage(
    settingId: String,
    preferences: BrowserPreferences,
    engineInfo: GeckoEngineInfo,
    passkeyCapabilities: PasskeyCapabilityReport?,
    unreadNotificationCount: Int,
    accountTitle: String?,
    accountSubtitle: String?,
    privateDnsTitle: String,
    adBlockerStatusSummary: String,
    adBlockerTrailingBadge: String,
    ghostModeSummary: String,
    privateStorageSummary: String,
    savedPasswordsSummary: String,
    savedPasswordsCount: Int,
    isPrivateModeActive: Boolean,
    incognitoTabCount: Int,
    privateBiometricLockEnabled: Boolean,
    savedPasswordsLockEnabled: Boolean,
    premiumEntitlement: PremiumEntitlementSnapshot,
    optSavePasswords: Boolean,
    optAutofill: Boolean,
    optHomepageEnabled: Boolean,
    optShowHomeBtn: Boolean,
    optOpenLinksNewTab: Boolean,
    optHttpsFirst: Boolean,
    optDoNotTrack: Boolean,
    optTrackingProtection: Boolean,
    optForceZoom: Boolean,
    optDesktopDefault: Boolean,
    optShowShortcuts: Boolean,
    optShowBookmarks: Boolean,
    optAskWhereToSave: Boolean,
    optOfferTranslate: Boolean,
    optAutoplay: Boolean,
    onOpenAccount: () -> Unit,
    onOpenPremium: (PremiumFeature?) -> Unit,
    onSearchEngineSelected: (SearchEngineType) -> Unit,
    onCustomSearchEngineSaved: (String) -> Unit,
    onSavePasswordsChanged: (Boolean) -> Unit,
    onAutofillEnabledChanged: (Boolean) -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenSavedPasswords: () -> Unit,
    onHomepageEnabledChanged: (Boolean) -> Unit,
    onDefaultHomepageSaved: (String) -> Unit,
    onShowHomeButtonChanged: (Boolean) -> Unit,
    onStartupBehaviorSelected: (StartupBehavior) -> Unit,
    onOpenLinksInNewTabChanged: (Boolean) -> Unit,
    onClearBrowsingData: (ClearDataOptions) -> Unit,
    onSafeBrowsingLevelSelected: (SafeBrowsingLevel) -> Unit,
    onHttpsOnlyChanged: (Boolean) -> Unit,
    onSendDoNotTrackChanged: (Boolean) -> Unit,
    onOpenPrivateDnsAdBlocker: () -> Unit,
    onTrackingProtectionChanged: (Boolean) -> Unit,
    onTogglePrivateMode: (Boolean) -> Unit,
    onOpenNewPrivateTab: () -> Unit,
    onEndIncognitoSession: () -> Unit,
    onRequestPrivateBiometricLockChange: (Boolean) -> Unit,
    onOpenGhostControlCenter: () -> Unit,
    onOpenPrivateStorage: () -> Unit,
    onRequestSavedPasswordsLockChange: (Boolean) -> Unit,
    onClearAllLocalAiChats: () -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onAccentPresetSelected: (AccentPreset) -> Unit,
    onPageZoomChanged: (Int) -> Unit,
    onForceEnableZoomChanged: (Boolean) -> Unit,
    onToolbarShortcutSelected: (ToolbarShortcutAction) -> Unit,
    onDesktopModeDefaultChanged: (Boolean) -> Unit,
    onHomeWallpaperSelected: (HomeWallpaper) -> Unit,
    onShowShortcutsChanged: (Boolean) -> Unit,
    onShowBookmarksOnHomeChanged: (Boolean) -> Unit,
    onPcModeToggled: (Boolean) -> Unit,
    onPcCursorSizePxChanged: (Int) -> Unit,
    onPcCursorSensitivityChanged: (Float) -> Unit,
    onOpenWebsitePermissions: () -> Unit,
    onDefaultDownloadLocationSelected: (String) -> Unit,
    onPickCustomDownloadFolder: () -> Unit,
    onAskWhereToSaveChanged: (Boolean) -> Unit,
    onPreferredLanguageSelected: (String) -> Unit,
    onOfferTranslatePagesChanged: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenNotificationCenter: () -> Unit,
    onAutoplayAllowedChanged: (Boolean) -> Unit,
    onOpenAiDownloadCenter: () -> Unit,
    onLaunchLocalAiDiagnostic: () -> Unit,
    onResetAllSettings: () -> Unit,
    onAfterEndIncognito: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPremiumLocked = !premiumEntitlement.isPremiumUnlocked()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_detail_screen_$settingId"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "detail_content_$settingId") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (settingId) {
                    "account" -> {
                        val resolvedTitle = accountTitle?.ifBlank { null } ?: "Sign in to VEYRA"
                        val resolvedSubtitle = accountSubtitle?.ifBlank { null }
                            ?: "Continue with Google or Email. Guest browsing stays local on this device."
                        DetailHeaderSummary(
                            icon = Icons.Default.AccountCircle,
                            title = resolvedTitle,
                            description = resolvedSubtitle,
                            badgeText = if (!accountTitle.isNullOrBlank()) "Signed in" else "Guest mode"
                        )
                        VeyraPrimaryButton(
                            text = if (!accountTitle.isNullOrBlank()) "Open Profile & Account" else "Sign in / Create Account",
                            onClick = onOpenAccount,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_detail_open_account_button"
                        )
                    }

                    "veyra_premium" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Security,
                            title = "VEYRA Premium",
                            description = if (isPremiumLocked) {
                                "Upgrade to unlock Ghost Pro, Encrypted Private Storage, Private DNS & Ad Blocker, and Pro Appearance themes."
                            } else {
                                "Your ${premiumEntitlement.activePlan?.displayTitle ?: "Premium"} subscription is active and verified."
                            },
                            badgeText = if (isPremiumLocked) "Upgrade available" else "Active",
                            isPremiumLocked = isPremiumLocked,
                            premiumCrownTag = "settings_premium_row_crown_badge"
                        )
                        VeyraPrimaryButton(
                            text = if (isPremiumLocked) "Explore VEYRA Premium" else "Manage Subscription",
                            onClick = { onOpenPremium(null) },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_detail_open_premium_button"
                        )
                    }

                    "search_engine" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Search,
                            title = "Search Engine",
                            description = "Choose the default provider used when searching from the address bar or New Tab Page.",
                            badgeText = preferences.searchEngine.displayName
                        )
                        SearchEngineDetailBody(
                            preferences = preferences,
                            onSearchEngineSelected = onSearchEngineSelected,
                            onCustomSearchEngineSaved = onCustomSearchEngineSaved
                        )
                    }

                    "save_passwords" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Key,
                            title = "Save Passwords",
                            description = "Let VEYRA offer to securely save your usernames and passwords when you sign in on websites."
                        )
                        DetailTogglePanel(
                            title = "Offer to save passwords",
                            subtitle = if (optSavePasswords) "Enabled for website sign-ins" else "Disabled",
                            checked = optSavePasswords,
                            onCheckedChange = onSavePasswordsChanged,
                            testTag = "settings_save_passwords_toggle"
                        )
                    }

                    "autofill_forms" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Key,
                            title = "Autofill Forms & Logins",
                            description = "Fill saved credentials and form details automatically through Android Autofill."
                        )
                        DetailTogglePanel(
                            title = "Autofill forms & logins",
                            subtitle = if (optAutofill) "Android Autofill enabled" else "Autofill paused",
                            checked = optAutofill,
                            onCheckedChange = onAutofillEnabledChanged,
                            testTag = "settings_autofill_toggle"
                        )
                        OutlinedButton(
                            onClick = onOpenAutofillSettings,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Open Android Autofill Settings")
                        }
                    }

                    "manage_passkeys" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Key,
                            title = stringResource(R.string.passkeys_and_autofill_title),
                            description = passkeyCapabilities?.summaryLabel ?: "Android Credential Manager & saved entries"
                        )
                        DetailGroupLabel("Capability status")
                        DetailPanel {
                            if (passkeyCapabilities != null) {
                                DetailInfoRow("Android API Level", "${passkeyCapabilities.androidApiLevel}", mono = true)
                                DetailDivider()
                                DetailInfoRow("WebAuthn Bridge", if (passkeyCapabilities.geckoActivityDelegateBound) "Active" else "Waiting")
                                DetailDivider()
                                DetailInfoRow("Credential Manager", if (passkeyCapabilities.credentialManagerApiAvailable) "Available" else "FIDO2 Bridge")
                                DetailDivider()
                                DetailInfoRow("Screen Lock / Biometrics", if (passkeyCapabilities.deviceScreenLockConfigured) "Configured" else "Not Set")
                                DetailDivider()
                                DetailInfoRow(
                                    "Android Autofill",
                                    if (passkeyCapabilities.autofillEnabled) "Enabled"
                                    else if (passkeyCapabilities.autofillSupported) "Supported (Off)"
                                    else "Unavailable"
                                )
                            } else {
                                Text(
                                    text = "GeckoView WebAuthn/FIDO2 Bridge & Autofill are ready.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                        VeyraPrimaryButton(
                            text = stringResource(R.string.manage_android_passkey_providers),
                            onClick = onOpenAutofillSettings,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = onOpenSavedPasswords,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("passkeys_dialog_open_vault_button")
                        ) {
                            Text("Open Saved Passwords Vault")
                        }
                    }

                    "saved_passwords_vault" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Fingerprint,
                            title = "Saved Passwords Vault",
                            description = savedPasswordsSummary,
                            badgeText = if (savedPasswordsCount > 0) "$savedPasswordsCount saved" else "Empty"
                        )
                        VeyraPrimaryButton(
                            text = "Open Saved Passwords Vault",
                            onClick = onOpenSavedPasswords,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_detail_open_passwords_vault_button"
                        )
                    }

                    "homepage_toggle" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Home,
                            title = "Homepage",
                            description = "Enable or disable the custom homepage destination used by the Home toolbar button."
                        )
                        DetailTogglePanel(
                            title = "Enable Homepage",
                            subtitle = if (!optHomepageEnabled) "Off" else preferences.defaultHomepageUrl.ifBlank { "VEYRA New Tab Page" },
                            checked = optHomepageEnabled,
                            onCheckedChange = onHomepageEnabledChanged,
                            testTag = "settings_homepage_toggle"
                        )
                    }

                    "homepage_address" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Language,
                            title = "Homepage Address",
                            description = "Choose whether the Home button opens the VEYRA New Tab Page or a custom web address."
                        )
                        HomepageAddressDetailBody(
                            preferences = preferences,
                            onDefaultHomepageSaved = onDefaultHomepageSaved
                        )
                    }

                    "show_home_button" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Home,
                            title = "Show Home Button",
                            description = "Display a quick Home button directly in the top browser toolbar."
                        )
                        DetailTogglePanel(
                            title = "Show Home button in toolbar",
                            subtitle = if (optShowHomeBtn) "Visible" else "Hidden",
                            checked = optShowHomeBtn,
                            onCheckedChange = onShowHomeButtonChanged,
                            testTag = "settings_show_home_button"
                        )
                    }

                    "startup_behavior" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.PowerSettingsNew,
                            title = "On Startup",
                            description = "Choose what VEYRA opens when you launch the browser."
                        )
                        DetailGroupLabel("Launch behaviour")
                        DetailPanel {
                            StartupBehavior.entries.forEachIndexed { idx, behavior ->
                                if (idx > 0) DetailDivider()
                                val label = when (behavior) {
                                    StartupBehavior.OPEN_HOME -> "Open the New Tab Page"
                                    StartupBehavior.RESTORE_LAST_SESSION -> "Continue where you left off"
                                    StartupBehavior.OPEN_HOMEPAGE -> "Open custom homepage"
                                }
                                DetailRadioRow(
                                    title = label,
                                    selected = preferences.startupBehavior == behavior,
                                    onClick = { onStartupBehaviorSelected(behavior) },
                                    testTag = "startup_behavior_opt_${behavior.name.lowercase()}"
                                )
                            }
                        }
                    }

                    "open_links_new_tab" -> {
                        DetailHeaderSummary(
                            icon = Icons.AutoMirrored.Filled.OpenInNew,
                            title = "Open External Links in New Tab",
                            description = "Keep your currently active tab intact when links open from other apps."
                        )
                        DetailTogglePanel(
                            title = "Open external links in new tab",
                            subtitle = if (optOpenLinksNewTab) "Opens in a new tab" else "Reuses current tab",
                            checked = optOpenLinksNewTab,
                            onCheckedChange = onOpenLinksInNewTabChanged,
                            testTag = "settings_open_links_new_tab_toggle"
                        )
                    }

                    "delete_browsing_data" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.DeleteSweep,
                            title = "Delete Browsing Data",
                            description = "Select a time range and data categories to remove from this device.",
                            isDestructive = true
                        )
                        DeleteBrowsingDataDetailBody(onConfirmDelete = onClearBrowsingData)
                    }

                    "safe_browsing" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Shield,
                            title = "Safe Browsing",
                            description = "Protect against phishing, malware, and dangerous downloads.",
                            badgeText = preferences.safeBrowsingLevel.label
                        )
                        DetailGroupLabel("Protection level")
                        DetailPanel {
                            SafeBrowsingLevel.entries.forEachIndexed { idx, level ->
                                if (idx > 0) DetailDivider()
                                DetailRadioRow(
                                    title = level.label,
                                    subtitle = level.subtitle,
                                    selected = preferences.safeBrowsingLevel == level,
                                    onClick = { onSafeBrowsingLevelSelected(level) },
                                    testTag = "safe_browsing_opt_${level.name.lowercase()}"
                                )
                            }
                        }
                    }

                    "https_first" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Lock,
                            title = "Always Use Secure Connections",
                            description = "Automatically upgrade sites to HTTPS and warn before loading insecure HTTP pages (HTTPS-First mode)."
                        )
                        DetailTogglePanel(
                            title = "HTTPS-First Mode",
                            subtitle = if (optHttpsFirst) "Upgrading insecure connections" else "Standard connection handling",
                            checked = optHttpsFirst,
                            onCheckedChange = onHttpsOnlyChanged,
                            testTag = "settings_https_first_toggle"
                        )
                    }

                    "do_not_track" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.VisibilityOff,
                            title = "Send a Do Not Track Request",
                            description = "Include a Do Not Track (DNT) header with your browsing traffic to ask sites not to track you."
                        )
                        DetailTogglePanel(
                            title = "Send \"Do Not Track\" request",
                            subtitle = if (optDoNotTrack) "DNT header enabled" else "Disabled",
                            checked = optDoNotTrack,
                            onCheckedChange = onSendDoNotTrackChanged,
                            testTag = "settings_do_not_track_toggle"
                        )
                    }

                    "private_dns_adblocker" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Dns,
                            title = privateDnsTitle,
                            description = adBlockerStatusSummary,
                            badgeText = adBlockerTrailingBadge,
                            isPremiumLocked = isPremiumLocked,
                            premiumCrownTag = "settings_private_dns_crown_badge"
                        )
                        if (isPremiumLocked) {
                            DetailPremiumLockCard(
                                featureLabel = "Private DNS & Ad Blocker",
                                onUpgrade = { onOpenPremium(PremiumFeature.PRIVATE_DNS_AD_BLOCKER) }
                            )
                        }
                        VeyraPrimaryButton(
                            text = "Open Private DNS & Ad Blocker",
                            onClick = onOpenPrivateDnsAdBlocker,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_detail_open_private_dns_button"
                        )
                    }

                    "tracking_protection" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Shield,
                            title = "Enhanced Tracking Protection",
                            description = "Block cross-site trackers, fingerprinting attempts, and social scripts inside Mozilla GeckoView."
                        )
                        DetailTogglePanel(
                            title = "Enhanced Tracking Protection",
                            subtitle = if (optTrackingProtection) "Actively blocking cross-site trackers" else "Paused",
                            checked = optTrackingProtection,
                            onCheckedChange = onTrackingProtectionChanged,
                            testTag = "settings_tracking_protection_toggle"
                        )
                    }

                    "private_incognito_mode" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Shield,
                            title = "Private (Incognito) Mode",
                            description = "Browse in an isolated dark session that does not save history or cookies after closing.",
                            badgeText = if (isPrivateModeActive) "Active" else "Off"
                        )
                        DetailTogglePanel(
                            title = "Private (Incognito) Mode",
                            subtitle = if (isPrivateModeActive) "Active • Isolated dark session" else "Switch to dark isolated session",
                            checked = isPrivateModeActive,
                            onCheckedChange = onTogglePrivateMode,
                            testTag = "settings_private_mode_toggle"
                        )
                        OutlinedButton(
                            onClick = onOpenNewPrivateTab,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Open New Private Tab")
                        }
                    }

                    "end_incognito_session" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.DeleteSweep,
                            title = "End Incognito Session",
                            description = "Close all $incognitoTabCount open private tab(s) and wipe session cookies and temporary data immediately.",
                            badgeText = "$incognitoTabCount open",
                            isDestructive = true
                        )
                        Button(
                            onClick = {
                                onEndIncognitoSession()
                                onAfterEndIncognito()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AuraDangerRed, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 50.dp)
                                .testTag("settings_end_incognito_session")
                        ) {
                            Text("End Incognito Session ($incognitoTabCount open)", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    "biometric_lock_private" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Fingerprint,
                            title = "Biometric Lock for Private Browsing",
                            description = "Require device biometrics or your configured PIN before resuming private tabs."
                        )
                        DetailTogglePanel(
                            title = "Require authentication",
                            subtitle = if (privateBiometricLockEnabled) "Biometrics or PIN required" else "Private tabs resume without prompting",
                            checked = privateBiometricLockEnabled,
                            onCheckedChange = onRequestPrivateBiometricLockChange,
                            testTag = "settings_private_biometric_lock_toggle"
                        )
                    }

                    "ghost_control_center" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Security,
                            title = "VEYRA Ghost Mode Control Center",
                            description = ghostModeSummary,
                            badgeText = if (isPrivateModeActive) "Active" else "Manage",
                            isPremiumLocked = isPremiumLocked,
                            premiumCrownTag = "settings_ghost_crown_badge"
                        )
                        if (isPremiumLocked) {
                            DetailPremiumLockCard(
                                featureLabel = "Ghost Mode Pro controls",
                                onUpgrade = { onOpenPremium(PremiumFeature.GHOST_CONTROL_CENTER) }
                            )
                        }
                        VeyraPrimaryButton(
                            text = "Open Ghost Control Center",
                            onClick = onOpenGhostControlCenter,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_detail_open_ghost_button"
                        )
                    }

                    "veyra_private_storage" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Lock,
                            title = "VEYRA Private Storage",
                            description = privateStorageSummary,
                            badgeText = "AES-256 Vault",
                            isPremiumLocked = isPremiumLocked,
                            premiumCrownTag = "settings_private_storage_crown_badge"
                        )
                        if (isPremiumLocked) {
                            DetailPremiumLockCard(
                                featureLabel = "Encrypted Private Storage",
                                onUpgrade = { onOpenPremium(PremiumFeature.PRIVATE_STORAGE) }
                            )
                        }
                        VeyraPrimaryButton(
                            text = "Open Private Storage Vault",
                            onClick = onOpenPrivateStorage,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_detail_open_storage_button"
                        )
                    }

                    "biometric_lock_passwords" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Fingerprint,
                            title = "Biometric Lock for Saved Passwords",
                            description = "Require device biometrics or your configured PIN before viewing saved website logins."
                        )
                        DetailTogglePanel(
                            title = "Lock saved passwords vault",
                            subtitle = if (savedPasswordsLockEnabled) "Biometrics or PIN required" else "Opens without prompting",
                            checked = savedPasswordsLockEnabled,
                            onCheckedChange = onRequestSavedPasswordsLockChange,
                            testTag = "settings_passwords_biometric_lock_toggle"
                        )
                    }

                    "ai_chat_storage_privacy" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Lock,
                            title = "AI Chat Storage: Local Only",
                            description = "Encrypted on-device SQLCipher vault. Never synced or backed up.",
                            badgeText = "Local Only"
                        )
                        AiChatPrivacyDetailBody(onClearAllLocalAiChats = onClearAllLocalAiChats)
                    }

                    "theme_mode" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.DarkMode,
                            title = "Theme",
                            description = "Select how VEYRA looks across menus, pages, and controls.",
                            badgeText = preferences.themeMode.label
                        )
                        DetailGroupLabel("Appearance mode")
                        DetailPanel {
                            ThemeMode.entries.forEachIndexed { idx, mode ->
                                if (idx > 0) DetailDivider()
                                val sub = when (mode) {
                                    ThemeMode.DARK -> "Low-glare dark interface"
                                    ThemeMode.LIGHT -> "Crisp bright daytime interface"
                                    ThemeMode.SYSTEM -> "Follow Android system setting"
                                }
                                DetailRadioRow(
                                    title = mode.label,
                                    subtitle = sub,
                                    selected = preferences.themeMode == mode,
                                    onClick = { onThemeModeSelected(mode) },
                                    testTag = "theme_mode_opt_${mode.name.lowercase()}"
                                )
                            }
                        }
                    }

                    "accent_color" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Palette,
                            title = "Accent Color",
                            description = "Personalize the highlight palette used across VEYRA.",
                            badgeText = preferences.accentPreset.label,
                            isPremiumLocked = isPremiumLocked,
                            premiumCrownTag = "settings_accent_crown_badge"
                        )
                        AccentColorDetailBody(
                            preferences = preferences,
                            isPremiumLocked = isPremiumLocked,
                            onAccentPresetSelected = onAccentPresetSelected,
                            onUpgrade = { onOpenPremium(PremiumFeature.PRO_APPEARANCE) }
                        )
                    }

                    "text_scaling" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.TextFields,
                            title = "Text Scaling",
                            description = "Adjust default webpage zoom and text size from 50% to 200% with a live preview.",
                            badgeText = "${preferences.pageZoomPercent}%"
                        )
                        TextScalingDetailBody(
                            preferences = preferences,
                            onPageZoomChanged = onPageZoomChanged
                        )
                    }

                    "force_enable_zoom" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.ZoomIn,
                            title = "Force Enable Zoom",
                            description = "Override websites that attempt to block pinch-to-zoom gestures for improved readability."
                        )
                        DetailTogglePanel(
                            title = "Force enable pinch-to-zoom",
                            subtitle = if (optForceZoom) "Override active" else "Respect site zoom limits",
                            checked = optForceZoom,
                            onCheckedChange = onForceEnableZoomChanged,
                            testTag = "settings_force_zoom_toggle"
                        )
                    }

                    "toolbar_shortcut" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.TouchApp,
                            title = "Toolbar Shortcut",
                            description = "Customize the quick-action shortcut button available in the browser toolbar.",
                            badgeText = preferences.toolbarShortcut.label
                        )
                        DetailGroupLabel("Shortcut action")
                        DetailPanel {
                            ToolbarShortcutAction.entries.forEachIndexed { idx, action ->
                                if (idx > 0) DetailDivider()
                                DetailRadioRow(
                                    title = action.label,
                                    subtitle = action.subtitle,
                                    selected = preferences.toolbarShortcut == action,
                                    onClick = { onToolbarShortcutSelected(action) },
                                    testTag = "toolbar_shortcut_opt_${action.name.lowercase()}"
                                )
                            }
                        }
                    }

                    "desktop_site_default" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.DesktopWindows,
                            title = "Desktop Site by Default",
                            description = "Automatically request desktop layouts whenever you open a new tab."
                        )
                        DetailTogglePanel(
                            title = "Request desktop sites by default",
                            subtitle = if (optDesktopDefault) "Desktop layout for new tabs" else "Mobile layout for new tabs",
                            checked = optDesktopDefault,
                            onCheckedChange = onDesktopModeDefaultChanged,
                            testTag = "settings_desktop_site_toggle"
                        )
                    }

                    "homepage_background" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Wallpaper,
                            title = "Homepage Background",
                            description = "Choose the backdrop wallpaper displayed on the New Tab Page.",
                            badgeText = preferences.homeWallpaper.label,
                            isPremiumLocked = isPremiumLocked,
                            premiumCrownTag = "settings_wallpaper_crown_badge"
                        )
                        if (isPremiumLocked) {
                            DetailPremiumLockCard(
                                featureLabel = "custom Homepage Backgrounds",
                                onUpgrade = { onOpenPremium(PremiumFeature.PRO_APPEARANCE) }
                            )
                        }
                        DetailGroupLabel("Wallpapers")
                        DetailPanel {
                            HomeWallpaper.entries.forEachIndexed { idx, wallpaper ->
                                if (idx > 0) DetailDivider()
                                DetailRadioRow(
                                    title = wallpaper.label,
                                    selected = preferences.homeWallpaper == wallpaper,
                                    enabled = !isPremiumLocked,
                                    onClick = { onHomeWallpaperSelected(wallpaper) },
                                    testTag = "wallpaper_opt_${wallpaper.name.lowercase()}"
                                )
                            }
                        }
                    }

                    "show_shortcuts_home" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Home,
                            title = "Show Shortcuts on New Tab Page",
                            description = "Display quick pinned website shortcuts on the start page."
                        )
                        DetailTogglePanel(
                            title = "Show shortcuts",
                            subtitle = if (optShowShortcuts) "Visible on start page" else "Hidden",
                            checked = optShowShortcuts,
                            onCheckedChange = onShowShortcutsChanged,
                            testTag = "settings_show_shortcuts_toggle"
                        )
                    }

                    "show_bookmarks_home" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Home,
                            title = "Show Bookmarks on New Tab Page",
                            description = "Display saved bookmarks directly on the home screen."
                        )
                        DetailTogglePanel(
                            title = "Show bookmarks",
                            subtitle = if (optShowBookmarks) "Visible on home screen" else "Hidden",
                            checked = optShowBookmarks,
                            onCheckedChange = onShowBookmarksOnHomeChanged,
                            testTag = "settings_show_bookmarks_toggle"
                        )
                    }

                    "pc_mode" -> if (FeatureFlags.isPcModeEnabled) {
                        DetailHeaderSummary(
                            icon = Icons.Default.Computer,
                            title = "PC Mode",
                            description = "Enable desktop viewport rendering with virtual mouse cursor and trackpad support."
                        )
                        DetailTogglePanel(
                            title = "Enable PC Mode",
                            subtitle = if (preferences.pcModeEnabled) "Active" else "Off",
                            checked = preferences.pcModeEnabled,
                            onCheckedChange = onPcModeToggled,
                            testTag = "settings_pc_mode_toggle"
                        )
                    }

                    "pc_cursor_size" -> if (FeatureFlags.isPcModeEnabled) {
                        DetailHeaderSummary(
                            icon = Icons.Default.Mouse,
                            title = "PC Arrow Size",
                            description = "Adjust virtual cursor scale between 16px and 48px.",
                            badgeText = "${preferences.pcCursorSizePx}px"
                        )
                        PcCursorSizeDetailBody(
                            preferences = preferences,
                            onPcCursorSizePxChanged = onPcCursorSizePxChanged
                        )
                    }

                    "pc_cursor_sensitivity" -> if (FeatureFlags.isPcModeEnabled) {
                        var sensSlider by remember(preferences.pcCursorSensitivity) {
                            mutableFloatStateOf(preferences.pcCursorSensitivity)
                        }
                        DetailHeaderSummary(
                            icon = Icons.Default.Tune,
                            title = "PC Cursor Sensitivity",
                            description = "Adjust trackpad and touchpad pointer speed.",
                            badgeText = String.format(Locale.US, "%.2fx", sensSlider)
                        )
                        DetailPanel {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            }
                        }
                        VeyraPrimaryButton(
                            text = "Apply sensitivity",
                            onClick = { onPcCursorSensitivityChanged(sensSlider) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    "site_settings" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Tune,
                            title = "Site Settings",
                            description = "Manage permissions and overrides across all sites: cookies, camera, microphone, location, JavaScript, pop-ups, ads, and sound."
                        )
                        VeyraPrimaryButton(
                            text = "Open Site Settings Manager",
                            onClick = onOpenWebsitePermissions,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_detail_open_site_settings_button"
                        )
                    }

                    "download_location" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Download,
                            title = "Download Location",
                            description = "Choose where downloaded files are saved on your device."
                        )
                        DetailGroupLabel("Default folder")
                        DetailPanel {
                            val options = listOf(
                                Triple("public_downloads", "Downloads / VEYRA (Recommended)", "Accessible in the Android Files app"),
                                Triple("app_private", "App-Scoped VEYRA Folder", "Stored inside app-private storage"),
                                Triple("custom", "Custom Folder (Android Picker)", "Select any folder with Storage Access Framework")
                            )
                            options.forEachIndexed { idx, (key, title, subtitle) ->
                                if (idx > 0) DetailDivider()
                                DetailRadioRow(
                                    title = title,
                                    subtitle = subtitle,
                                    selected = preferences.defaultDownloadLocation == key,
                                    onClick = {
                                        if (key == "custom") onPickCustomDownloadFolder()
                                        else onDefaultDownloadLocationSelected(key)
                                    },
                                    testTag = "download_location_opt_$key"
                                )
                            }
                        }
                    }

                    "ask_where_to_save" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Download,
                            title = "Ask Where to Save Files",
                            description = "Prompt for a destination folder before each download starts."
                        )
                        DetailTogglePanel(
                            title = "Ask before saving",
                            subtitle = if (optAskWhereToSave) "Folder prompt enabled" else "Saves to default location automatically",
                            checked = optAskWhereToSave,
                            onCheckedChange = onAskWhereToSaveChanged,
                            testTag = "settings_ask_where_to_save_toggle"
                        )
                    }

                    "preferred_language" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Language,
                            title = "Languages",
                            description = "Select the preferred display language for VEYRA.",
                            badgeText = preferences.preferredLanguage
                        )
                        DetailGroupLabel("Display language")
                        DetailPanel {
                            SupportedDisplayLanguages.forEachIndexed { idx, lang ->
                                if (idx > 0) DetailDivider()
                                DetailRadioRow(
                                    title = lang,
                                    selected = preferences.preferredLanguage == lang,
                                    onClick = { onPreferredLanguageSelected(lang) },
                                    testTag = "language_opt_$idx"
                                )
                            }
                        }
                    }

                    "offer_translate" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Translate,
                            title = "Offer to Translate Pages",
                            description = "Show a translation prompt when visiting webpages not in your preferred language."
                        )
                        DetailTogglePanel(
                            title = "Offer to translate pages",
                            subtitle = if (optOfferTranslate) "Enabled" else "Off",
                            checked = optOfferTranslate,
                            onCheckedChange = onOfferTranslatePagesChanged,
                            testTag = "settings_offer_translate_toggle"
                        )
                    }

                    "website_notifications" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Notifications,
                            title = "Notifications",
                            description = "Configure browser notification channels, sound/vibration, and per-site push alerts.",
                            badgeText = if (unreadNotificationCount > 0) "$unreadNotificationCount unread" else null
                        )
                        VeyraPrimaryButton(
                            text = "Open Notification Settings",
                            onClick = onOpenNotificationSettings,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_detail_open_notifications_button"
                        )
                        OutlinedButton(
                            onClick = onOpenNotificationCenter,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Open Notification Center")
                        }
                    }

                    "media_autoplay" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.PlayCircle,
                            title = "Allow Media Autoplay",
                            description = "Allow websites to automatically start playing audio and video content."
                        )
                        DetailTogglePanel(
                            title = "Allow media autoplay",
                            subtitle = if (optAutoplay) "Sites may autoplay audio and video" else "Autoplay restricted",
                            checked = optAutoplay,
                            onCheckedChange = onAutoplayAllowedChanged,
                            testTag = "settings_media_autoplay_toggle"
                        )
                    }

                    "engine_info" -> {
                        DetailPanel {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                VeyraLogoMark(size = 44.dp, cornerRadius = 11.dp)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Text(
                                        text = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • ${stringResource(R.string.developer_name)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        DetailGroupLabel("Browser engine information")
                        DetailPanel {
                            DetailInfoRow("Engine", engineInfo.engineName)
                            DetailDivider()
                            DetailInfoRow("Version", engineInfo.version, mono = true)
                            DetailDivider()
                            DetailInfoRow("Runtime Active", if (engineInfo.runtimeInitialized) "Yes" else "Lazy (Ready)")
                            DetailDivider()
                            DetailInfoRow("Tracking Protection", if (engineInfo.trackingProtectionActive) "Enabled" else "Off")
                            DetailDivider()
                            DetailInfoRow("HTTPS-First Mode", if (engineInfo.httpsOnlyActive) "Enabled" else "Standard")
                            DetailDivider()
                            DetailInfoRow("Cookie Policy", engineInfo.cookiePolicyLabel)
                            DetailDivider()
                            DetailInfoRow("Text Scaling", "${engineInfo.pageZoomPercent}%")
                        }
                    }

                    "diagnostics" -> {
                        val recentEvents = remember { WebAuthDiagnostics.getRecentEvents().takeLast(8) }
                        DetailHeaderSummary(
                            icon = Icons.Default.BugReport,
                            title = "Diagnostics & Legal",
                            description = "Inspect redacted engine events, privacy policy, terms, open-source notices, and support details."
                        )
                        DetailGroupLabel("Diagnostics")
                        DetailPanel {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = buildString {
                                        appendLine("App: VEYRA Browser ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                                        appendLine("Package: ${BuildConfig.APPLICATION_ID}")
                                        appendLine("Engine: Mozilla GeckoView ${engineInfo.version}")
                                        appendLine("Recent Redacted Events (${recentEvents.size}):")
                                        if (recentEvents.isEmpty()) {
                                            append("No recent diagnostic events recorded.")
                                        } else {
                                            recentEvents.forEach { ev -> appendLine("• [${ev.category}] ${ev.message}") }
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        DetailGroupLabel("Legal & support")
                        DetailPanel {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Privacy Policy", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text(
                                    "VEYRA Browser is built with a local-first privacy architecture by Aura Community ACT. Bookmarks, history, preferences, and per-site rules are stored locally on your device. Private / Incognito sessions run in isolated GeckoView private contexts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                DetailDivider()
                                Text("Terms & Conditions", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text(
                                    "VEYRA Browser — Published by Aura Community ACT. VEYRA renders third-party websites using Mozilla GeckoView and is not responsible for external site content or policies.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                DetailDivider()
                                Text("Open-Source Notices", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text(
                                    "Uses Mozilla GeckoView (${engineInfo.version}) under MPL-2.0, AndroidX Jetpack Compose, Room, DataStore, Kotlin Coroutines, and Coil under Apache 2.0.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                DetailDivider()
                                Text("Contact & Support", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Text(
                                    "Publisher: Aura Community ACT • VEYRA Browser v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    "ai_download_center" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Memory,
                            title = "AI Helper Download Center",
                            description = "Download, verify, and install the offline Gemma 4 E2B model package for on-device AI assistance."
                        )
                        VeyraPrimaryButton(
                            text = "Open AI Helper Download Center",
                            onClick = onOpenAiDownloadCenter,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_detail_open_ai_download_button"
                        )
                    }

                    "local_ai_diagnostic" -> {
                        DetailHeaderSummary(
                            icon = Icons.Default.Memory,
                            title = "Local AI Runtime (Phase 1 Diagnostic)",
                            description = "Inspect ARM64 llama.cpp runtime status, device RAM compatibility, and run local .gguf inference tests."
                        )
                        VeyraPrimaryButton(
                            text = "Launch Runtime Diagnostic",
                            onClick = onLaunchLocalAiDiagnostic,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "settings_detail_launch_ai_diagnostic_button"
                        )
                    }

                    "reset_all_settings" -> {
                        var confirmReset by remember { mutableStateOf(false) }
                        var didReset by remember { mutableStateOf(false) }
                        DetailHeaderSummary(
                            icon = Icons.Default.RestartAlt,
                            title = "Reset All Settings to Default",
                            description = "Restores your search engine, homepage, theme, text scaling, privacy toggles, toolbar shortcut, and per-site overrides back to VEYRA defaults. Bookmarks and downloads are kept.",
                            isDestructive = true
                        )
                        DetailPanel {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (!confirmReset) {
                                    Button(
                                        onClick = {
                                            confirmReset = true
                                            didReset = false
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = AuraDangerRed, contentColor = Color.White),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 50.dp)
                                            .testTag("settings_reset_initiate_button")
                                    ) {
                                        Text("Reset all settings to default", fontWeight = FontWeight.SemiBold)
                                    }
                                } else {
                                    Text(
                                        text = "Confirm resetting all preferences and per-site overrides back to defaults?",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AuraDangerRed
                                    )
                                    Button(
                                        onClick = {
                                            onResetAllSettings()
                                            confirmReset = false
                                            didReset = true
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = AuraDangerRed, contentColor = Color.White),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 50.dp)
                                            .testTag("settings_reset_all_confirm_button")
                                    ) {
                                        Text("Confirm Reset", fontWeight = FontWeight.SemiBold)
                                    }
                                    OutlinedButton(
                                        onClick = { confirmReset = false },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                                if (didReset) {
                                    Text(
                                        text = "All settings have been reset to defaults.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
