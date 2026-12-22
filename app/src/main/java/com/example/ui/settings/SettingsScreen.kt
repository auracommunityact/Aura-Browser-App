package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.ui.LocalAiDiagnosticDialog
import com.example.browser.GeckoEngineInfo
import com.example.browser.PasskeyCapabilityReport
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

/**
 * Hierarchical multi-level VEYRA Settings experience:
 * - Main page displays ONLY the 5 major categories: Account, Basics, Privacy & Security,
 *   Appearance & UX, and Advanced (each with icon, title, subtitle, count badge, and chevron).
 * - Tapping a category opens its dedicated grouped category page.
 * - Tapping any setting opens its dedicated detail page with breadcrumb trail and back navigation.
 * - Instant in-memory search works across categories, nested groups, titles, descriptions & keywords,
 *   jumping directly to the matching setting's detail page.
 * - Adaptive layout: single-column on phones, 2-pane (`720.dp–999.dp`) and 3-pane (`>= 1000.dp`)
 *   with a persistent category sidebar on wide screens/tablets.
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
    initialCategoryId: String? = null,
    onBack: () -> Unit
) {
    val isPremiumLocked = !premiumEntitlement.isPremiumUnlocked()
    val focusManager = LocalFocusManager.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable(initialCategoryId) { mutableStateOf(initialCategoryId) }
    var selectedSettingId by rememberSaveable { mutableStateOf<String?>(null) }
    var showLocalAiDiagnostic by remember { mutableStateOf(false) }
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

    val privateDnsTitle = stringResource(R.string.private_dns_screen_title)
    val passkeySummary = passkeyCapabilities?.summaryLabel ?: "Android Password Manager & passkey providers"

    val catalog = remember(
        preferences,
        engineInfo,
        unreadNotificationCount,
        accountTitle,
        accountSubtitle,
        privateDnsTitle,
        adBlockerStatusSummary,
        adBlockerTrailingBadge,
        ghostModeSummary,
        privateStorageSummary,
        savedPasswordsSummary,
        savedPasswordsCount,
        passkeySummary,
        isPrivateModeActive,
        incognitoTabCount,
        privateBiometricLockEnabled,
        savedPasswordsLockEnabled,
        premiumEntitlement,
        optSavePasswords,
        optAutofill,
        optHomepageEnabled,
        optShowHomeBtn,
        optOpenLinksNewTab,
        optHttpsFirst,
        optDoNotTrack,
        optTrackingProtection,
        optForceZoom,
        optDesktopDefault,
        optShowShortcuts,
        optShowBookmarks,
        optAskWhereToSave,
        optOfferTranslate,
        optAutoplay
    ) {
        buildSettingsCatalog(
            preferences = preferences,
            engineInfo = engineInfo,
            unreadNotificationCount = unreadNotificationCount,
            accountTitle = accountTitle,
            accountSubtitle = accountSubtitle,
            privateDnsTitle = privateDnsTitle,
            adBlockerStatusSummary = adBlockerStatusSummary,
            adBlockerTrailingBadge = adBlockerTrailingBadge,
            ghostModeSummary = ghostModeSummary,
            privateStorageSummary = privateStorageSummary,
            savedPasswordsSummary = savedPasswordsSummary,
            savedPasswordsCount = savedPasswordsCount,
            passkeySummary = passkeySummary,
            isPrivateModeActive = isPrivateModeActive,
            incognitoTabCount = incognitoTabCount,
            privateBiometricLockEnabled = privateBiometricLockEnabled,
            savedPasswordsLockEnabled = savedPasswordsLockEnabled,
            premiumEntitlement = premiumEntitlement,
            optSavePasswords = optSavePasswords,
            optAutofill = optAutofill,
            optHomepageEnabled = optHomepageEnabled,
            optShowHomeBtn = optShowHomeBtn,
            optOpenLinksNewTab = optOpenLinksNewTab,
            optHttpsFirst = optHttpsFirst,
            optDoNotTrack = optDoNotTrack,
            optTrackingProtection = optTrackingProtection,
            optForceZoom = optForceZoom,
            optDesktopDefault = optDesktopDefault,
            optShowShortcuts = optShowShortcuts,
            optShowBookmarks = optShowBookmarks,
            optAskWhereToSave = optAskWhereToSave,
            optOfferTranslate = optOfferTranslate,
            optAutoplay = optAutoplay
        )
    }

    val allItems = remember(catalog) { catalog.flatMap { it.allItems } }
    val selectedCategory = SettingsCategory.fromId(selectedCategoryId)
    val selectedCategoryCatalog = remember(catalog, selectedCategory) {
        catalog.firstOrNull { it.category == selectedCategory }
    }
    val selectedSettingMeta = remember(allItems, selectedSettingId) {
        allItems.firstOrNull { it.id == selectedSettingId }
    }

    // Automatically clear stale conditional detail routes (e.g., incognito tabs dropped to 0 or PC Mode disabled)
    LaunchedEffect(selectedSettingId, allItems) {
        if (selectedSettingId != null && allItems.none { it.id == selectedSettingId }) {
            selectedSettingId = null
        }
    }

    val matchingCategories = remember(catalog, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else {
            val tokens = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
            catalog.filter { catCatalog ->
                val blob = "${catCatalog.category.title.lowercase()} ${catCatalog.category.subtitle.lowercase()} ${catCatalog.category.keywords}"
                tokens.all { blob.contains(it) }
            }
        }
    }
    val matchingItems = remember(allItems, searchQuery) {
        SettingsSearchMatcher.filter(allItems, searchQuery) { it.toSearchEntry() }
    }

    val handleNavigateUp: () -> Unit = {
        when {
            searchQuery.isNotEmpty() -> {
                searchQuery = ""
                focusManager.clearFocus()
            }
            selectedSettingId != null -> {
                selectedSettingId = null
            }
            selectedCategoryId != null -> {
                selectedCategoryId = null
            }
            else -> onBack()
        }
    }

    BackHandler(onBack = handleNavigateUp)

    val topBarTitle = when {
        searchQuery.isNotBlank() -> "Search Settings"
        selectedSettingMeta != null -> selectedSettingMeta.title
        selectedCategory != null -> selectedCategory.title
        else -> "Settings"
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
        val isThreePane = maxWidth >= 1000.dp

        val navigateToCategory: (SettingsCategory) -> Unit = { category ->
            searchQuery = ""
            focusManager.clearFocus()
            selectedCategoryId = category.id
            selectedSettingId = null
        }

        val navigateToSetting: (SettingsItemMeta) -> Unit = { item ->
            searchQuery = ""
            focusManager.clearFocus()
            selectedCategoryId = item.category.id
            selectedSettingId = item.id
        }

        val renderDetail: @Composable (SettingsItemMeta, Modifier) -> Unit = { meta, mod ->
            SettingsDetailPage(
                settingId = meta.id,
                preferences = preferences,
                engineInfo = engineInfo,
                passkeyCapabilities = passkeyCapabilities,
                unreadNotificationCount = unreadNotificationCount,
                accountTitle = accountTitle,
                accountSubtitle = accountSubtitle,
                privateDnsTitle = privateDnsTitle,
                adBlockerStatusSummary = adBlockerStatusSummary,
                adBlockerTrailingBadge = adBlockerTrailingBadge,
                ghostModeSummary = ghostModeSummary,
                privateStorageSummary = privateStorageSummary,
                savedPasswordsSummary = savedPasswordsSummary,
                savedPasswordsCount = savedPasswordsCount,
                isPrivateModeActive = isPrivateModeActive,
                incognitoTabCount = incognitoTabCount,
                privateBiometricLockEnabled = privateBiometricLockEnabled,
                savedPasswordsLockEnabled = savedPasswordsLockEnabled,
                premiumEntitlement = premiumEntitlement,
                optSavePasswords = optSavePasswords,
                optAutofill = optAutofill,
                optHomepageEnabled = optHomepageEnabled,
                optShowHomeBtn = optShowHomeBtn,
                optOpenLinksNewTab = optOpenLinksNewTab,
                optHttpsFirst = optHttpsFirst,
                optDoNotTrack = optDoNotTrack,
                optTrackingProtection = optTrackingProtection,
                optForceZoom = optForceZoom,
                optDesktopDefault = optDesktopDefault,
                optShowShortcuts = optShowShortcuts,
                optShowBookmarks = optShowBookmarks,
                optAskWhereToSave = optAskWhereToSave,
                optOfferTranslate = optOfferTranslate,
                optAutoplay = optAutoplay,
                onOpenAccount = onOpenAccount,
                onOpenPremium = onOpenPremium,
                onSearchEngineSelected = onSearchEngineSelected,
                onCustomSearchEngineSaved = onCustomSearchEngineSaved,
                onSavePasswordsChanged = {
                    optSavePasswords = it
                    onSavePasswordsChanged(it)
                },
                onAutofillEnabledChanged = {
                    optAutofill = it
                    onAutofillEnabledChanged(it)
                },
                onOpenAutofillSettings = onOpenAutofillSettings,
                onOpenSavedPasswords = onOpenSavedPasswords,
                onHomepageEnabledChanged = {
                    optHomepageEnabled = it
                    optShowHomeBtn = it
                    onHomepageEnabledChanged(it)
                },
                onDefaultHomepageSaved = onDefaultHomepageSaved,
                onShowHomeButtonChanged = {
                    optShowHomeBtn = it
                    onShowHomeButtonChanged(it)
                },
                onStartupBehaviorSelected = onStartupBehaviorSelected,
                onOpenLinksInNewTabChanged = {
                    optOpenLinksNewTab = it
                    onOpenLinksInNewTabChanged(it)
                },
                onClearBrowsingData = onClearBrowsingData,
                onSafeBrowsingLevelSelected = onSafeBrowsingLevelSelected,
                onHttpsOnlyChanged = {
                    optHttpsFirst = it
                    onHttpsOnlyChanged(it)
                },
                onSendDoNotTrackChanged = {
                    optDoNotTrack = it
                    onSendDoNotTrackChanged(it)
                },
                onOpenPrivateDnsAdBlocker = onOpenPrivateDnsAdBlocker,
                onTrackingProtectionChanged = {
                    optTrackingProtection = it
                    onTrackingProtectionChanged(it)
                },
                onTogglePrivateMode = onTogglePrivateMode,
                onOpenNewPrivateTab = onOpenNewPrivateTab,
                onEndIncognitoSession = onEndIncognitoSession,
                onRequestPrivateBiometricLockChange = { enable ->
                    val auth = securityAuthManager
                    if (!enable && auth != null && auth.hasAnyAuthenticationMethod()) {
                        pendingDisableLockTarget = "private"
                    } else {
                        onPrivateBiometricLockChanged(enable)
                    }
                },
                onOpenGhostControlCenter = onOpenGhostControlCenter,
                onOpenPrivateStorage = onOpenPrivateStorage,
                onRequestSavedPasswordsLockChange = { enable ->
                    val auth = securityAuthManager
                    if (!enable && auth != null && auth.isSavedPasswordsLockRequired()) {
                        pendingDisableLockTarget = "passwords"
                    } else {
                        onSavedPasswordsLockChanged(enable)
                    }
                },
                onClearAllLocalAiChats = onClearAllLocalAiChats,
                onThemeModeSelected = onThemeModeSelected,
                onAccentPresetSelected = onAccentPresetSelected,
                onPageZoomChanged = onPageZoomChanged,
                onForceEnableZoomChanged = {
                    optForceZoom = it
                    onForceEnableZoomChanged(it)
                },
                onToolbarShortcutSelected = onToolbarShortcutSelected,
                onDesktopModeDefaultChanged = {
                    optDesktopDefault = it
                    onDesktopModeDefaultChanged(it)
                },
                onHomeWallpaperSelected = onHomeWallpaperSelected,
                onShowShortcutsChanged = {
                    optShowShortcuts = it
                    onShowShortcutsChanged(it)
                },
                onShowBookmarksOnHomeChanged = {
                    optShowBookmarks = it
                    onShowBookmarksOnHomeChanged(it)
                },
                onPcModeToggled = onPcModeToggled,
                onPcCursorSizePxChanged = onPcCursorSizePxChanged,
                onPcCursorSensitivityChanged = onPcCursorSensitivityChanged,
                onOpenWebsitePermissions = onOpenWebsitePermissions,
                onDefaultDownloadLocationSelected = onDefaultDownloadLocationSelected,
                onPickCustomDownloadFolder = onPickCustomDownloadFolder,
                onAskWhereToSaveChanged = {
                    optAskWhereToSave = it
                    onAskWhereToSaveChanged(it)
                },
                onPreferredLanguageSelected = onPreferredLanguageSelected,
                onOfferTranslatePagesChanged = {
                    optOfferTranslate = it
                    onOfferTranslatePagesChanged(it)
                },
                onOpenNotificationSettings = onOpenNotificationSettings,
                onOpenNotificationCenter = onOpenNotificationCenter,
                onAutoplayAllowedChanged = {
                    optAutoplay = it
                    onAutoplayAllowedChanged(it)
                },
                onOpenAiDownloadCenter = onOpenAiDownloadCenter,
                onLaunchLocalAiDiagnostic = { showLocalAiDiagnostic = true },
                onResetAllSettings = onResetAllSettings,
                onAfterEndIncognito = { selectedSettingId = null },
                modifier = mod
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Sticky Header + Instant Search Bar + Interactive Breadcrumb Trail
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
                            onClick = handleNavigateUp,
                            modifier = Modifier.testTag("settings_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back_desc)
                            )
                        }
                        Text(
                            text = topBarTitle,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Instant Search Bar (always accessible)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 46.dp)
                                .padding(start = 14.dp, end = 4.dp),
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
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_search_clear")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Clear search",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (searchQuery.isBlank() && selectedCategory != null) {
                        SettingsBreadcrumbBar(
                            selectedCategory = selectedCategory,
                            selectedGroupTitle = selectedSettingMeta?.groupTitle,
                            selectedSettingTitle = selectedSettingMeta?.title,
                            onClickRoot = {
                                selectedSettingId = null
                                selectedCategoryId = null
                            },
                            onClickCategory = {
                                selectedSettingId = null
                            }
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            }

            if (isTwoPane) {
                val activeCatCatalog = selectedCategoryCatalog ?: catalog.first()
                Row(modifier = Modifier.fillMaxSize()) {
                    SettingsSidebar(
                        catalog = catalog,
                        selectedCategory = if (searchQuery.isNotBlank()) null else activeCatCatalog.category,
                        onSelectCategory = navigateToCategory,
                        modifier = Modifier
                            .width(248.dp)
                            .fillMaxHeight()
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    if (searchQuery.isNotBlank()) {
                        SettingsSearchResultsView(
                            matchingCategories = matchingCategories,
                            matchingItems = matchingItems,
                            isPremiumLocked = isPremiumLocked,
                            onSelectCategory = navigateToCategory,
                            onSelectSetting = navigateToSetting,
                            onClearSearch = {
                                searchQuery = ""
                                focusManager.clearFocus()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    } else if (isThreePane) {
                        SettingsCategoryGroupsView(
                            categoryCatalog = activeCatCatalog,
                            selectedSettingId = selectedSettingMeta?.id,
                            isPremiumLocked = isPremiumLocked,
                            onSelectSetting = navigateToSetting,
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight()
                        )
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        val detailMeta = selectedSettingMeta ?: activeCatCatalog.allItems.firstOrNull()
                        if (detailMeta != null) {
                            renderDetail(
                                detailMeta,
                                Modifier
                                    .weight(1.1f)
                                    .fillMaxHeight()
                            )
                        }
                    } else {
                        if (selectedSettingMeta != null) {
                            renderDetail(
                                selectedSettingMeta,
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        } else {
                            SettingsCategoryGroupsView(
                                categoryCatalog = activeCatCatalog,
                                selectedSettingId = null,
                                isPremiumLocked = isPremiumLocked,
                                onSelectSetting = navigateToSetting,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
            } else {
                // Single-column mobile navigation stack: Main (5 categories) -> Category -> Setting Detail
                val navKey = when {
                    searchQuery.isNotBlank() -> "search"
                    selectedSettingMeta != null -> "detail_${selectedSettingMeta.id}"
                    selectedCategoryCatalog != null -> "category_${selectedCategoryCatalog.category.id}"
                    else -> "main"
                }

                AnimatedContent(
                    targetState = navKey,
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInHorizontally(tween(200)) { it / 16 })
                            .togetherWith(fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { -it / 20 })
                    },
                    label = "settings_hierarchy_transition",
                    modifier = Modifier.fillMaxSize()
                ) { target ->
                    when {
                        target == "search" -> SettingsSearchResultsView(
                            matchingCategories = matchingCategories,
                            matchingItems = matchingItems,
                            isPremiumLocked = isPremiumLocked,
                            onSelectCategory = navigateToCategory,
                            onSelectSetting = navigateToSetting,
                            onClearSearch = {
                                searchQuery = ""
                                focusManager.clearFocus()
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        target.startsWith("detail_") && selectedSettingMeta != null -> renderDetail(
                            selectedSettingMeta,
                            Modifier.fillMaxSize()
                        )
                        target.startsWith("category_") && selectedCategoryCatalog != null -> SettingsCategoryGroupsView(
                            categoryCatalog = selectedCategoryCatalog,
                            selectedSettingId = null,
                            isPremiumLocked = isPremiumLocked,
                            onSelectSetting = navigateToSetting,
                            modifier = Modifier.fillMaxSize()
                        )
                        else -> SettingsMainCategoriesView(
                            catalog = catalog,
                            onSelectCategory = navigateToCategory,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }

    if (showLocalAiDiagnostic) {
        LocalAiDiagnosticDialog(onDismiss = { showLocalAiDiagnostic = false })
    }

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
