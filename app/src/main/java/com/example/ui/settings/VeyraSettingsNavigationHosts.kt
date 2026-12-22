package com.example.ui.settings

import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.assistant.AiAssistantViewModel
import com.example.auth.AuthUserProfile
import com.example.auth.AuthViewModel
import com.example.permissions.OriginNormalizer
import com.example.premium.PremiumUiState
import com.example.premium.PremiumViewModel
import com.example.settings.BrowserInputMode
import com.example.tabs.BrowserTab
import com.example.navigation.AuraDestination
import com.example.ui.BrowserViewModel
import com.example.ui.ghost.formatStorageBytes
import com.example.ui.permissions.SiteSettingsSheet
import com.example.ui.permissions.WebsitePermissionsScreen

/**
 * Modular host composable for the Settings destination so [MainActivity]'s root Scaffold lambda
 * stays compact and well within JVM bytecode size limits.
 */
@Composable
fun VeyraSettingsDestinationHost(
    viewModel: BrowserViewModel,
    authViewModel: AuthViewModel,
    premiumViewModel: PremiumViewModel,
    premiumUiState: PremiumUiState,
    signedInUser: AuthUserProfile?,
    isPrivateActive: Boolean,
    incognitoTabCount: Int,
    customFolderPickerLauncher: ManagedActivityResultLauncher<Uri?, Uri?>,
    onPcModeToggled: (Boolean) -> Unit,
    onInputModeSelected: (BrowserInputMode) -> Unit,
    aiAssistantViewModel: AiAssistantViewModel? = null
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val unreadNotificationCount by viewModel.unreadNotificationCount.collectAsStateWithLifecycle()
    val adBlockerUiState by viewModel.adBlockerUiState.collectAsStateWithLifecycle()
    val ghostSession by viewModel.ghostSession.collectAsStateWithLifecycle()
    val ghostShield by viewModel.ghostShield.collectAsStateWithLifecycle()
    val ghostSecurityConfig by viewModel.ghostSecurityConfig.collectAsStateWithLifecycle()
    val privateStorageUsage by viewModel.privateStorageUsage.collectAsStateWithLifecycle()
    val savedPasswordCount by viewModel.savedPasswordCount.collectAsStateWithLifecycle()
    val initialCategoryId = androidx.compose.runtime.remember { viewModel.consumePendingSettingsCategoryId() }

    SettingsScreen(
        initialCategoryId = initialCategoryId,
        preferences = preferences,
        engineInfo = viewModel.getEngineInfo(),
        passkeyCapabilities = viewModel.getPasskeyCapabilities(),
        unreadNotificationCount = unreadNotificationCount,
        accountTitle = signedInUser?.displayName?.ifBlank { signedInUser.email },
        accountSubtitle = signedInUser?.let { "${it.email} • ${it.provider.displayLabel}" },
        onOpenAccount = {
            authViewModel.clearFormError()
            if (signedInUser != null) {
                viewModel.navigateTo(AuraDestination.AccountProfile)
            } else {
                viewModel.navigateTo(AuraDestination.Login)
            }
        },
        onSearchEngineSelected = { viewModel.updateSearchEngine(it) },
        onCustomSearchEngineSaved = { viewModel.updateCustomSearchEngineUrl(it) },
        onSavePasswordsChanged = { viewModel.updateSavePasswordsEnabled(it) },
        onAutofillEnabledChanged = { viewModel.updateAutofillEnabled(it) },
        onHomepageEnabledChanged = { viewModel.updateHomepageEnabled(it) },
        onStartupBehaviorSelected = { viewModel.updateStartupBehavior(it) },
        onDefaultHomepageSaved = { viewModel.updateDefaultHomepage(it) },
        onShowHomeButtonChanged = { viewModel.updateShowHomeButton(it) },
        onOpenLinksInNewTabChanged = { viewModel.updateOpenLinksInNewTab(it) },
        onSafeBrowsingLevelSelected = { viewModel.updateSafeBrowsingLevel(it) },
        onSendDoNotTrackChanged = { viewModel.updateSendDoNotTrack(it) },
        onThemeModeSelected = { viewModel.updateThemeMode(it) },
        onAccentPresetSelected = { viewModel.updateAccentPreset(it) },
        onHomeWallpaperSelected = { viewModel.updateHomeWallpaper(it) },
        onShowShortcutsChanged = { viewModel.updateShowShortcuts(it) },
        onShowBookmarksOnHomeChanged = { viewModel.updateShowBookmarksOnHome(it) },
        onForceEnableZoomChanged = { viewModel.updateForceEnableZoom(it) },
        onToolbarShortcutSelected = { viewModel.updateToolbarShortcut(it) },
        onPreferredLanguageSelected = { viewModel.updatePreferredLanguage(it) },
        onOfferTranslatePagesChanged = { viewModel.updateOfferTranslatePages(it) },
        onResetAllSettings = { viewModel.resetAllSettingsToDefaults() },
        onTrackingProtectionChanged = { viewModel.updateTrackingProtection(it) },
        onHttpsOnlyChanged = { viewModel.updateHttpsOnly(it) },
        onAcceptCookiesChanged = { viewModel.updateAcceptCookies(it) },
        onBlockThirdPartyCookiesChanged = { viewModel.updateBlockThirdPartyCookies(it) },
        onDesktopModeDefaultChanged = { viewModel.updateDesktopModeDefault(it) },
        onPcModeToggled = onPcModeToggled,
        onInputModeSelected = onInputModeSelected,
        onPcPointerModeSelected = { viewModel.updatePcPointerMode(it) },
        onPcCursorSizePxChanged = { viewModel.updatePcCursorSizePx(it) },
        onPcCursorSensitivityChanged = { viewModel.updatePcCursorSensitivity(it) },
        onPageZoomChanged = { viewModel.updatePageZoomPercent(it) },
        onAskBeforeDownloadChanged = { viewModel.updateAskBeforeDownload(it) },
        onAutoplayAllowedChanged = { viewModel.updateAutoplayAllowed(it) },
        onDefaultDownloadLocationSelected = { viewModel.updateDefaultDownloadLocation(it) },
        onPickCustomDownloadFolder = {
            runCatching { customFolderPickerLauncher.launch(null) }
        },
        onAskWhereToSaveChanged = { viewModel.updateAskWhereToSave(it) },
        onMaxSimultaneousDownloadsChanged = { viewModel.updateMaxSimultaneousDownloads(it) },
        onDownloadOverMobileDataChanged = { viewModel.updateDownloadOverMobileData(it) },
        onWifiOnlyDownloadsChanged = { viewModel.updateWifiOnlyDownloads(it) },
        onAutoRetryDownloadsChanged = { viewModel.updateAutoRetryDownloads(it) },
        onDownloadNotificationsChanged = { viewModel.updateDownloadNotificationsEnabled(it) },
        onDownloadCompletionNotificationsChanged = { viewModel.updateDownloadCompletionNotificationsEnabled(it) },
        onPauseDownloadsOnBatterySaverChanged = { viewModel.updatePauseDownloadsOnBatterySaver(it) },
        onAskBeforeLargeDownloadChanged = { viewModel.updateAskBeforeLargeDownload(it) },
        onLargeFileThresholdMbChanged = { viewModel.updateLargeFileThresholdMb(it) },
        onClearCompletedDownloads = { viewModel.clearCompletedDownloads() },
        onClearBrowsingData = { viewModel.clearBrowsingData(it) },
        onClearCacheOnly = { viewModel.clearCacheOnly() },
        onOpenNewPrivateTab = { viewModel.openNewTab(isIncognito = true) },
        isPrivateModeActive = isPrivateActive,
        incognitoTabCount = incognitoTabCount,
        onTogglePrivateMode = { enabled -> viewModel.setPrivateIncognitoMode(enabled) },
        onEndIncognitoSession = { viewModel.endIncognitoSession() },
        onOpenSystemDownloads = { viewModel.openSystemDownloads() },
        onOpenAutofillSettings = { viewModel.openSystemAutofillSettings() },
        onOpenWebsitePermissions = {
            viewModel.clearFocusedSiteHostname()
            viewModel.navigateTo(AuraDestination.WebsitePermissions)
        },
        onOpenNotificationSettings = { viewModel.navigateTo(AuraDestination.NotificationSettings) },
        onOpenNotificationCenter = { viewModel.navigateTo(AuraDestination.NotificationCenter) },
        adBlockerStatusSummary = if (adBlockerUiState.config.isProtectionActive) {
            "${adBlockerUiState.health.activeProviderName} • ${adBlockerUiState.stats.totalBlocked} blocked"
        } else {
            "Off • Built-in DNS and request ad blocking disabled"
        },
        adBlockerTrailingBadge = if (adBlockerUiState.config.isProtectionActive) {
            adBlockerUiState.config.mode.displayName
        } else {
            "Off"
        },
        onOpenPrivateDnsAdBlocker = {
            viewModel.navigateTo(AuraDestination.PrivateDnsAdBlocker)
        },
        ghostModeSummary = if (ghostSession.isActive) {
            "Active • ${ghostShield.sessionTrackersBlocked} blocked • ${ghostSession.identities.size} identity"
        } else {
            "Ghost Shield • Self-Destruct • Isolated Identities • Ghost Lock"
        },
        privateStorageSummary = if (privateStorageUsage.totalFileCount > 0) {
            "${privateStorageUsage.totalFileCount} encrypted files • ${formatStorageBytes(privateStorageUsage.totalUsedBytes)} • Android Files integrated"
        } else {
            "Permanent AES-256 encrypted storage • Android Files integrated"
        },
        onOpenGhostControlCenter = { viewModel.openGhostControlCenter() },
        onOpenPrivateStorage = { viewModel.openPrivateStorage() },
        savedPasswordsSummary = buildString {
            if (savedPasswordCount > 0) {
                append("$savedPasswordCount saved login${if (savedPasswordCount == 1) "" else "s"} • ")
            } else {
                append("Encrypted on-device logins • ")
            }
            append(if (ghostSecurityConfig.savedPasswordsLockEnabled) "Biometric lock on" else "Lock off")
        },
        savedPasswordsCount = savedPasswordCount,
        privateBiometricLockEnabled = ghostSecurityConfig.biometricLockEnabled,
        savedPasswordsLockEnabled = ghostSecurityConfig.savedPasswordsLockEnabled,
        securityAuthManager = viewModel.securityAuthManager,
        pinConfigured = ghostSecurityConfig.pinConfigured,
        onOpenSavedPasswords = { viewModel.openSavedPasswords() },
        onPrivateBiometricLockChanged = { viewModel.setPrivateBrowsingBiometricLockEnabled(it) },
        onSavedPasswordsLockChanged = { viewModel.setSavedPasswordsLockEnabled(it) },
        premiumEntitlement = premiumUiState.entitlement,
        onOpenPremium = { feature ->
            premiumViewModel.setHighlightedFeature(feature)
            viewModel.navigateTo(AuraDestination.Premium(feature))
        },
        onOpenAiDownloadCenter = {
            viewModel.navigateTo(AuraDestination.AiDownloadCenter)
        },
        onClearAllLocalAiChats = {
            aiAssistantViewModel?.clearAllConversations()
        },
        onBack = { viewModel.returnToMainView() }
    )
}

/**
 * Modular host composable for the Full Site Settings Manager destination.
 */
@Composable
fun VeyraWebsitePermissionsDestinationHost(
    viewModel: BrowserViewModel
) {
    val androidPermissionStatus by viewModel.androidPermissionStatus.collectAsStateWithLifecycle()
    val savedWebsitePermissions by viewModel.allWebsitePermissions.collectAsStateWithLifecycle()
    val siteControllerState by viewModel.siteControllerState.collectAsStateWithLifecycle()
    val focusedSiteHostname by viewModel.focusedSiteHostname.collectAsStateWithLifecycle()

    WebsitePermissionsScreen(
        androidStatus = androidPermissionStatus,
        savedPermissions = savedWebsitePermissions,
        siteControllerState = siteControllerState,
        initialHostname = focusedSiteHostname,
        onRequestAndroidPermissions = { viewModel.requestAndroidPermissionsManually(it) },
        onOpenAndroidAppSettings = { viewModel.openAndroidAppSettings() },
        onUpdateWebsitePermission = { origin, type, state ->
            viewModel.setSitePermission(origin, type, state, isIncognito = false)
        },
        onSetSiteCategoryPermission = { origin, category, state ->
            viewModel.setSiteCategoryPermission(origin, category, state, isIncognito = false)
        },
        onSetSiteDesktopMode = { origin, desktop ->
            viewModel.setSiteDesktopModeOverride(origin, desktop, isIncognito = false)
        },
        onSetSiteZoom = { origin, zoom ->
            viewModel.setSiteZoomOverride(origin, zoom, isIncognito = false)
        },
        onClearSiteData = { origin ->
            viewModel.clearSiteData(origin)
        },
        onSetGlobalCategoryDefault = { category, state ->
            viewModel.setGlobalSiteCategoryDefault(category, state)
        },
        onAddSiteException = { category, domain, state ->
            viewModel.addSiteCategoryException(category, domain, state)
        },
        onRemoveSiteException = { category, domain ->
            viewModel.removeSiteCategoryException(category, domain)
        },
        onResetOriginPermissions = { origin ->
            viewModel.resetSitePermissions(origin, isIncognito = false)
        },
        onResetAllPermissions = { viewModel.resetAllWebsitePermissions() },
        onBack = {
            val wasDeepLinked = focusedSiteHostname != null
            viewModel.clearFocusedSiteHostname()
            if (wasDeepLinked) {
                viewModel.returnToMainView()
            } else {
                viewModel.navigateTo(AuraDestination.Settings)
            }
        }
    )
}

/**
 * Modular host composable for the Quick Site Control Sheet overlay.
 */
@Composable
fun VeyraSiteSettingsSheetHost(
    viewModel: BrowserViewModel,
    activeTab: BrowserTab?
) {
    val isSiteSettingsSheetOpen by viewModel.isSiteSettingsSheetOpen.collectAsStateWithLifecycle()
    if (!isSiteSettingsSheetOpen || activeTab == null || activeTab.isHomePage || activeTab.url.isBlank()) {
        return
    }

    val activeSitePermissions by viewModel.activeSitePermissions.collectAsStateWithLifecycle()
    val androidPermissionStatus by viewModel.androidPermissionStatus.collectAsStateWithLifecycle()
    val siteControllerState by viewModel.siteControllerState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val adBlockerUiState by viewModel.adBlockerUiState.collectAsStateWithLifecycle()

    val origin = OriginNormalizer.normalizeOrigin(activeTab.url) ?: activeTab.url
    SiteSettingsSheet(
        tab = activeTab,
        sitePermissions = activeSitePermissions,
        androidStatus = androidPermissionStatus,
        siteControllerState = siteControllerState,
        globalZoomPercent = preferences.pageZoomPercent,
        onChangePermission = { type, state ->
            viewModel.setSitePermission(
                origin = origin,
                type = type,
                state = state,
                isIncognito = activeTab.isIncognito
            )
        },
        onChangeSiteCategory = { category, state ->
            viewModel.setSiteCategoryPermission(
                origin = origin,
                category = category,
                state = state,
                isIncognito = activeTab.isIncognito,
                reloadNow = false
            )
        },
        onToggleSiteDesktopMode = { enabled ->
            viewModel.setSiteDesktopModeOverride(
                origin = origin,
                desktopMode = enabled,
                isIncognito = activeTab.isIncognito,
                reloadNow = false
            )
        },
        onChangeSiteZoom = { zoom ->
            viewModel.setSiteZoomOverride(
                origin = origin,
                zoomPercent = zoom,
                isIncognito = activeTab.isIncognito
            )
        },
        onTogglePinchZoomLock = { locked ->
            viewModel.setSitePinchZoomLocked(
                origin = origin,
                locked = locked,
                isIncognito = activeTab.isIncognito
            )
        },
        onReloadPage = { viewModel.reloadOrStop() },
        onResetSitePermissions = {
            viewModel.resetSitePermissions(origin, isIncognito = activeTab.isIncognito)
        },
        onBlockAllSitePermissions = {
            viewModel.blockAllSitePermissions(origin, isIncognito = activeTab.isIncognito)
        },
        onClearSiteCookies = { viewModel.clearSiteCookies(origin) },
        onClearSiteData = { viewModel.clearSiteData(origin) },
        onOpenGlobalPermissions = {
            viewModel.clearFocusedSiteHostname()
            viewModel.closeSiteSettingsSheet()
            viewModel.navigateTo(AuraDestination.WebsitePermissions)
        },
        onOpenSiteSettingsForDomain = { host ->
            viewModel.openSiteSettingsForDomain(host)
        },
        isAdBlockerEnabled = adBlockerUiState.config.isProtectionActive,
        siteWhitelistEntry = viewModel.privateDnsController.getWhitelistEntryForUrl(activeTab.url),
        onPauseAdBlockForSite = { viewModel.pauseAdBlockForSite(activeTab.url) },
        onAllowlistSite = { viewModel.addAdBlockWhitelistDomain(activeTab.url) },
        onRestoreAdBlockForSite = { viewModel.restoreAdBlockForSite(activeTab.url) },
        onOpenPrivateDnsSettings = { viewModel.navigateTo(AuraDestination.PrivateDnsAdBlocker) },
        cookiePolicySummary = viewModel.getActiveCookiePolicySummary(),
        onDismiss = { viewModel.closeSiteSettingsSheet() }
    )
}

/**
 * Modular host composable for the biometric-protected Saved Passwords Vault destination.
 */
@Composable
fun VeyraSavedPasswordsDestinationHost(
    viewModel: BrowserViewModel
) {
    val securityConfig by viewModel.ghostSecurityConfig.collectAsStateWithLifecycle()
    val isUnlocked by viewModel.isSavedPasswordsUnlocked.collectAsStateWithLifecycle()
    val entries by viewModel.savedPasswordEntries.collectAsStateWithLifecycle()

    com.example.ui.passwords.SavedPasswordsScreen(
        authManager = viewModel.securityAuthManager,
        securityConfig = securityConfig,
        isUnlocked = isUnlocked,
        entries = entries,
        onUnlocked = { viewModel.unlockSavedPasswords() },
        onLockNow = { viewModel.lockSavedPasswords() },
        onToggleBiometricLock = { viewModel.setSavedPasswordsLockEnabled(it) },
        onSaveEntry = { entry -> viewModel.savePasswordEntry(entry) },
        onDeleteEntry = { id -> viewModel.deletePasswordEntry(id) },
        onSavePin = { pin -> viewModel.securityAuthManager.setPin(pin) },
        onClearPin = { viewModel.securityAuthManager.clearPin() },
        onShowMessage = { msg -> viewModel.showMessage(msg) },
        onBack = { viewModel.navigateTo(AuraDestination.Settings) }
    )
}
