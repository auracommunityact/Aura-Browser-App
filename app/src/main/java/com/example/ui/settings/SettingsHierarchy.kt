package com.example.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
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
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.BuildConfig
import com.example.FeatureFlags
import com.example.browser.GeckoEngineInfo
import com.example.premium.PremiumEntitlementSnapshot
import com.example.search.SearchEngineType
import com.example.settings.BrowserPreferences
import com.example.settings.StartupBehavior
import java.util.Locale

internal enum class SettingsCategory(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val keywords: String
) {
    ACCOUNT(
        id = "account",
        title = "Account",
        subtitle = "Profile, sign-in & VEYRA Premium",
        icon = Icons.Default.AccountCircle,
        keywords = "account profile login sign in google email premium subscription billing"
    ),
    BASICS(
        id = "basics",
        title = "Basics",
        subtitle = "Search, passwords, homepage & tabs",
        icon = Icons.Default.Tune,
        keywords = "basics search engine passwords autofill passkeys homepage startup tabs"
    ),
    PRIVACY(
        id = "privacy",
        title = "Privacy & Security",
        subtitle = "Data clearing, tracking, private mode & vault",
        icon = Icons.Default.Shield,
        keywords = "privacy security safe browsing https tracking dns adblock incognito ghost storage biometric lock"
    ),
    APPEARANCE(
        id = "appearance",
        title = "Appearance & UX",
        subtitle = "Theme, colors, text size & homepage layout",
        icon = Icons.Default.Palette,
        keywords = "appearance ux theme dark light accent color zoom text scaling toolbar desktop wallpaper shortcuts"
    ),
    ADVANCED(
        id = "advanced",
        title = "Advanced",
        subtitle = "Site permissions, downloads, languages & AI",
        icon = Icons.Default.Code,
        keywords = "advanced site settings downloads language translate notifications autoplay about diagnostics legal ai reset"
    );

    companion object {
        fun fromId(id: String?): SettingsCategory? = entries.firstOrNull { it.id == id }
    }
}

internal data class SettingsItemMeta(
    val id: String,
    val category: SettingsCategory,
    val groupTitle: String,
    val title: String,
    val subtitle: String,
    val keywords: String,
    val icon: ImageVector,
    val valueLabel: String? = null,
    val isPremiumFeature: Boolean = false,
    val isDestructive: Boolean = false,
    val useAiBrandIcon: Boolean = false,
    val rowTestTag: String = "settings_item_$id",
    val crownBadgeTestTag: String? = null
) {
    fun toSearchEntry(): SettingsSearchEntry = SettingsSearchEntry(
        id = id,
        section = category.title,
        title = title,
        subtitle = subtitle,
        keywords = keywords,
        categoryId = category.id,
        groupTitle = groupTitle
    )
}

internal data class SettingsGroupMeta(
    val title: String,
    val items: List<SettingsItemMeta>
)

internal data class SettingsCategoryCatalog(
    val category: SettingsCategory,
    val groups: List<SettingsGroupMeta>
) {
    val allItems: List<SettingsItemMeta> = groups.flatMap { it.items }
    val itemCount: Int get() = allItems.size
}

/**
 * Resolves the live value summary and conditional visibility for every setting across all
 * five hierarchical categories without duplicating or altering preference storage.
 */
internal fun buildSettingsCatalog(
    preferences: BrowserPreferences,
    engineInfo: GeckoEngineInfo,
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
    passkeySummary: String,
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
    optAutoplay: Boolean
): List<SettingsCategoryCatalog> {
    val isPremiumLocked = !premiumEntitlement.isPremiumUnlocked()
    val accountResolvedTitle = accountTitle?.ifBlank { null } ?: "Sign in / Profile"
    val accountResolvedSubtitle = accountSubtitle?.ifBlank { null }
        ?: "Continue with Google or Email • Guest browsing stays local"

    val searchEngineLabel = if (
        preferences.searchEngine == SearchEngineType.CUSTOM &&
        preferences.customSearchEngineUrl.isNotBlank()
    ) {
        SearchEngineType.resolveConfig(SearchEngineType.CUSTOM, preferences.customSearchEngineUrl).displayName
    } else {
        preferences.searchEngine.displayName
    }

    val startupLabel = when (preferences.startupBehavior) {
        StartupBehavior.OPEN_HOME -> "Open New Tab Page"
        StartupBehavior.RESTORE_LAST_SESSION -> "Continue where you left off"
        StartupBehavior.OPEN_HOMEPAGE -> "Open custom homepage"
    }

    val downloadLocationLabel = when (preferences.defaultDownloadLocation) {
        "custom" -> if (preferences.customDownloadTreeUri.isNotBlank()) "Custom Folder (SAF)" else "Downloads / VEYRA"
        "app_private" -> "App-Scoped Downloads"
        else -> "Downloads / VEYRA"
    }

    val notificationsSubtitle = if (unreadNotificationCount > 0) {
        "$unreadNotificationCount unread alerts"
    } else {
        "Channel & per-site alerts"
    }

    fun onOff(enabled: Boolean): String = if (enabled) "On" else "Off"

    val accountCatalog = SettingsCategoryCatalog(
        category = SettingsCategory.ACCOUNT,
        groups = listOf(
            SettingsGroupMeta(
                title = "Account",
                items = listOf(
                    SettingsItemMeta(
                        id = "account",
                        category = SettingsCategory.ACCOUNT,
                        groupTitle = "Account",
                        title = accountResolvedTitle,
                        subtitle = accountResolvedSubtitle,
                        keywords = "account profile login sign in google email guest sync",
                        icon = Icons.Default.AccountCircle,
                        valueLabel = if (!accountTitle.isNullOrBlank()) "Profile" else "Sign in",
                        rowTestTag = "settings_account_row"
                    ),
                    SettingsItemMeta(
                        id = "veyra_premium",
                        category = SettingsCategory.ACCOUNT,
                        groupTitle = "Account",
                        title = "VEYRA Premium",
                        subtitle = if (isPremiumLocked) {
                            "Ghost Pro, Encrypted Vault & Private DNS"
                        } else {
                            "Active • ${premiumEntitlement.activePlan?.displayTitle ?: "Premium"}"
                        },
                        keywords = "premium subscription razorpay pro crown upgrade billing",
                        icon = Icons.Default.Security,
                        valueLabel = if (isPremiumLocked) "Upgrade" else "Active",
                        isPremiumFeature = true,
                        rowTestTag = "settings_veyra_premium_row",
                        crownBadgeTestTag = "settings_premium_row_crown_badge"
                    )
                )
            )
        )
    )

    val basicsCatalog = SettingsCategoryCatalog(
        category = SettingsCategory.BASICS,
        groups = listOf(
            SettingsGroupMeta(
                title = "Search",
                items = listOf(
                    SettingsItemMeta(
                        id = "search_engine",
                        category = SettingsCategory.BASICS,
                        groupTitle = "Search",
                        title = "Search Engine",
                        subtitle = "Default search provider for the address bar",
                        keywords = "default search engine google yandex duckduckgo bing brave custom url omnibox",
                        icon = Icons.Default.Search,
                        valueLabel = searchEngineLabel,
                        rowTestTag = "settings_search_engine_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Passwords & Autofill",
                items = listOf(
                    SettingsItemMeta(
                        id = "save_passwords",
                        category = SettingsCategory.BASICS,
                        groupTitle = "Passwords & Autofill",
                        title = "Save Passwords",
                        subtitle = "Offer to save website login credentials",
                        keywords = "passwords autofill credentials login manager save prompt",
                        icon = Icons.Default.Key,
                        valueLabel = onOff(optSavePasswords),
                        rowTestTag = "settings_save_passwords_row"
                    ),
                    SettingsItemMeta(
                        id = "autofill_forms",
                        category = SettingsCategory.BASICS,
                        groupTitle = "Passwords & Autofill",
                        title = "Autofill Forms & Logins",
                        subtitle = "Fill saved credentials automatically via Android Autofill",
                        keywords = "passwords autofill passkeys fido2 webauthn saved entries forms",
                        icon = Icons.Default.Key,
                        valueLabel = onOff(optAutofill),
                        rowTestTag = "settings_autofill_row"
                    ),
                    SettingsItemMeta(
                        id = "manage_passkeys",
                        category = SettingsCategory.BASICS,
                        groupTitle = "Passwords & Autofill",
                        title = "Manage Saved Entries & Passkeys",
                        subtitle = passkeySummary,
                        keywords = "manage passwords passkeys autofill credential manager",
                        icon = Icons.Default.Key,
                        rowTestTag = "settings_manage_passkeys_row"
                    ),
                    SettingsItemMeta(
                        id = "saved_passwords_vault",
                        category = SettingsCategory.BASICS,
                        groupTitle = "Passwords & Autofill",
                        title = "Saved Passwords Vault",
                        subtitle = savedPasswordsSummary,
                        keywords = "saved passwords vault biometric fingerprint lock logins credentials",
                        icon = Icons.Default.Fingerprint,
                        valueLabel = if (savedPasswordsCount > 0) "$savedPasswordsCount" else "Open",
                        rowTestTag = "settings_saved_passwords_vault_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Homepage & Startup",
                items = listOf(
                    SettingsItemMeta(
                        id = "homepage_toggle",
                        category = SettingsCategory.BASICS,
                        groupTitle = "Homepage & Startup",
                        title = "Homepage",
                        subtitle = if (!optHomepageEnabled) "Off" else preferences.defaultHomepageUrl.ifBlank { "VEYRA New Tab Page" },
                        keywords = "homepage home button custom url new tab page start page",
                        icon = Icons.Default.Home,
                        valueLabel = onOff(optHomepageEnabled),
                        rowTestTag = "settings_homepage_row"
                    ),
                    SettingsItemMeta(
                        id = "homepage_address",
                        category = SettingsCategory.BASICS,
                        groupTitle = "Homepage & Startup",
                        title = "Homepage Address",
                        subtitle = preferences.defaultHomepageUrl.ifBlank { "VEYRA New Tab Page" },
                        keywords = "homepage url custom address start page web address",
                        icon = Icons.Default.Language,
                        rowTestTag = "settings_homepage_url_row"
                    ),
                    SettingsItemMeta(
                        id = "show_home_button",
                        category = SettingsCategory.BASICS,
                        groupTitle = "Homepage & Startup",
                        title = "Show Home Button",
                        subtitle = "Display the Home button in the top browser toolbar",
                        keywords = "home button toolbar top bar show hide homepage",
                        icon = Icons.Default.Home,
                        valueLabel = onOff(optShowHomeBtn),
                        rowTestTag = "settings_show_home_button_row"
                    ),
                    SettingsItemMeta(
                        id = "startup_behavior",
                        category = SettingsCategory.BASICS,
                        groupTitle = "Homepage & Startup",
                        title = "On Startup",
                        subtitle = startupLabel,
                        keywords = "startup behavior launch open new tab continue where you left off restore session",
                        icon = Icons.Default.PowerSettingsNew,
                        rowTestTag = "settings_startup_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Tab Behaviour",
                items = listOf(
                    SettingsItemMeta(
                        id = "open_links_new_tab",
                        category = SettingsCategory.BASICS,
                        groupTitle = "Tab Behaviour",
                        title = "Open External Links in New Tab",
                        subtitle = "Keep your active tab open when opening external URLs",
                        keywords = "external links new tab behaviour behavior",
                        icon = Icons.AutoMirrored.Filled.OpenInNew,
                        valueLabel = onOff(optOpenLinksNewTab),
                        rowTestTag = "settings_open_links_new_tab_row"
                    )
                )
            )
        )
    )

    val privateBrowsingItems = buildList {
        add(
            SettingsItemMeta(
                id = "private_incognito_mode",
                category = SettingsCategory.PRIVACY,
                groupTitle = "Private Browsing",
                title = "Private (Incognito) Mode",
                subtitle = if (isPrivateModeActive) "Active • Isolated dark session" else "Switch to dark isolated session",
                keywords = "incognito private tab anonymous dark secret session",
                icon = Icons.Default.Shield,
                valueLabel = onOff(isPrivateModeActive),
                rowTestTag = "settings_private_mode_row"
            )
        )
        if (incognitoTabCount > 0) {
            add(
                SettingsItemMeta(
                    id = "end_incognito_session",
                    category = SettingsCategory.PRIVACY,
                    groupTitle = "Private Browsing",
                    title = "End Incognito Session",
                    subtitle = "Close all $incognitoTabCount private tab(s) and wipe session data",
                    keywords = "close private incognito tabs wipe clear session end",
                    icon = Icons.Default.DeleteSweep,
                    valueLabel = "$incognitoTabCount open",
                    isDestructive = true,
                    rowTestTag = "settings_end_incognito_session_row"
                )
            )
        }
        add(
            SettingsItemMeta(
                id = "biometric_lock_private",
                category = SettingsCategory.PRIVACY,
                groupTitle = "Private Browsing",
                title = "Biometric Lock for Private Browsing",
                subtitle = if (privateBiometricLockEnabled) {
                    "Require biometrics or PIN to resume private sessions"
                } else {
                    "Private tabs resume without prompting"
                },
                keywords = "biometric fingerprint face unlock lock private incognito ghost session",
                icon = Icons.Default.Fingerprint,
                valueLabel = onOff(privateBiometricLockEnabled),
                rowTestTag = "settings_private_biometric_lock_row"
            )
        )
    }

    val privacyCatalog = SettingsCategoryCatalog(
        category = SettingsCategory.PRIVACY,
        groups = listOf(
            SettingsGroupMeta(
                title = "Browsing Data & Protection",
                items = listOf(
                    SettingsItemMeta(
                        id = "delete_browsing_data",
                        category = SettingsCategory.PRIVACY,
                        groupTitle = "Browsing Data & Protection",
                        title = "Delete Browsing Data",
                        subtitle = "Clear history, cookies, cache, and site settings",
                        keywords = "delete clear browsing data history cookies cache clear cache wipe reset",
                        icon = Icons.Default.DeleteSweep,
                        isDestructive = true,
                        rowTestTag = "settings_delete_browsing_data_row"
                    ),
                    SettingsItemMeta(
                        id = "safe_browsing",
                        category = SettingsCategory.PRIVACY,
                        groupTitle = "Browsing Data & Protection",
                        title = "Safe Browsing",
                        subtitle = preferences.safeBrowsingLevel.subtitle,
                        keywords = "safe browsing standard enhanced off phishing malware threat security protection",
                        icon = Icons.Default.Shield,
                        valueLabel = preferences.safeBrowsingLevel.label,
                        rowTestTag = "settings_safe_browsing_row"
                    ),
                    SettingsItemMeta(
                        id = "https_first",
                        category = SettingsCategory.PRIVACY,
                        groupTitle = "Browsing Data & Protection",
                        title = "Always Use Secure Connections",
                        subtitle = "Upgrade sites to HTTPS and warn before loading HTTP (HTTPS-First)",
                        keywords = "https first https only secure connections ssl tls lock encryption",
                        icon = Icons.Default.Lock,
                        valueLabel = onOff(optHttpsFirst),
                        rowTestTag = "settings_https_first_row"
                    ),
                    SettingsItemMeta(
                        id = "do_not_track",
                        category = SettingsCategory.PRIVACY,
                        groupTitle = "Browsing Data & Protection",
                        title = "Send a Do Not Track Request",
                        subtitle = "Include a Do Not Track header with your browsing traffic",
                        keywords = "do not track dnt privacy header tracking",
                        icon = Icons.Default.VisibilityOff,
                        valueLabel = onOff(optDoNotTrack),
                        rowTestTag = "settings_do_not_track_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Tracking Protection",
                items = listOf(
                    SettingsItemMeta(
                        id = "private_dns_adblocker",
                        category = SettingsCategory.PRIVACY,
                        groupTitle = "Tracking Protection",
                        title = privateDnsTitle,
                        subtitle = adBlockerStatusSummary,
                        keywords = "adblock adblocker ads block ads private dns doh adguard trackers",
                        icon = Icons.Default.Dns,
                        valueLabel = adBlockerTrailingBadge,
                        isPremiumFeature = true,
                        rowTestTag = "settings_private_dns_row",
                        crownBadgeTestTag = "settings_private_dns_crown_badge"
                    ),
                    SettingsItemMeta(
                        id = "tracking_protection",
                        category = SettingsCategory.PRIVACY,
                        groupTitle = "Tracking Protection",
                        title = "Enhanced Tracking Protection",
                        subtitle = "Block cross-site trackers inside Mozilla GeckoView",
                        keywords = "etp tracker privacy geckoview anti tracking",
                        icon = Icons.Default.Shield,
                        valueLabel = onOff(optTrackingProtection),
                        rowTestTag = "settings_tracking_protection_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Private Browsing",
                items = privateBrowsingItems
            ),
            SettingsGroupMeta(
                title = "Ghost Security",
                items = listOf(
                    SettingsItemMeta(
                        id = "ghost_control_center",
                        category = SettingsCategory.PRIVACY,
                        groupTitle = "Ghost Security",
                        title = "VEYRA Ghost Mode Control Center",
                        subtitle = ghostModeSummary,
                        keywords = "ghost mode lock biometric pin self destruct timer shield panic",
                        icon = Icons.Default.Security,
                        valueLabel = if (isPrivateModeActive) "Active" else "Manage",
                        isPremiumFeature = true,
                        rowTestTag = "settings_ghost_control_center",
                        crownBadgeTestTag = "settings_ghost_crown_badge"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Secure Storage",
                items = listOf(
                    SettingsItemMeta(
                        id = "veyra_private_storage",
                        category = SettingsCategory.PRIVACY,
                        groupTitle = "Secure Storage",
                        title = "VEYRA Private Storage",
                        subtitle = privateStorageSummary,
                        keywords = "private storage vault encrypted files android documents",
                        icon = Icons.Default.Lock,
                        valueLabel = "Vault",
                        isPremiumFeature = true,
                        rowTestTag = "settings_private_storage",
                        crownBadgeTestTag = "settings_private_storage_crown_badge"
                    ),
                    SettingsItemMeta(
                        id = "biometric_lock_passwords",
                        category = SettingsCategory.PRIVACY,
                        groupTitle = "Secure Storage",
                        title = "Biometric Lock for Saved Passwords",
                        subtitle = if (savedPasswordsLockEnabled) {
                            "Require biometrics or PIN to open saved passwords"
                        } else {
                            "Saved passwords open without prompting"
                        },
                        keywords = "biometric fingerprint face unlock lock saved passwords vault credentials",
                        icon = Icons.Default.Fingerprint,
                        valueLabel = onOff(savedPasswordsLockEnabled),
                        rowTestTag = "settings_passwords_biometric_lock_row"
                    ),
                    SettingsItemMeta(
                        id = "ai_chat_storage_privacy",
                        category = SettingsCategory.PRIVACY,
                        groupTitle = "Secure Storage",
                        title = "AI Chat Storage: Local Only",
                        subtitle = "Encrypted on-device SQLCipher vault • Never synced or backed up",
                        keywords = "ai chat storage local only privacy encrypted sqlcipher keystore gemma wipe clear",
                        icon = Icons.Default.Lock,
                        valueLabel = "Local Only",
                        rowTestTag = "settings_ai_chat_privacy_row"
                    )
                )
            )
        )
    )

    val appearanceGroups = buildList {
        add(
            SettingsGroupMeta(
                title = "Theme & Colors",
                items = listOf(
                    SettingsItemMeta(
                        id = "theme_mode",
                        category = SettingsCategory.APPEARANCE,
                        groupTitle = "Theme & Colors",
                        title = "Theme",
                        subtitle = "Choose Dark, Light, or System Default appearance",
                        keywords = "dark mode darkmode light mode lightmode theme system default appearance",
                        icon = Icons.Default.DarkMode,
                        valueLabel = preferences.themeMode.label,
                        rowTestTag = "settings_theme_row"
                    ),
                    SettingsItemMeta(
                        id = "accent_color",
                        category = SettingsCategory.APPEARANCE,
                        groupTitle = "Theme & Colors",
                        title = "Accent Color",
                        subtitle = "Highlight palette for controls and focus states",
                        keywords = "accent color palette highlight cyan azure teal violet",
                        icon = Icons.Default.Palette,
                        valueLabel = preferences.accentPreset.label,
                        isPremiumFeature = true,
                        rowTestTag = "settings_accent_color_row",
                        crownBadgeTestTag = "settings_accent_crown_badge"
                    )
                )
            )
        )
        add(
            SettingsGroupMeta(
                title = "Text & Display",
                items = listOf(
                    SettingsItemMeta(
                        id = "text_scaling",
                        category = SettingsCategory.APPEARANCE,
                        groupTitle = "Text & Display",
                        title = "Text Scaling",
                        subtitle = "Default webpage zoom & text scale (50% to 200%)",
                        keywords = "text scaling font size zoom page zoom accessibility readability",
                        icon = Icons.Default.TextFields,
                        valueLabel = "${preferences.pageZoomPercent}%",
                        rowTestTag = "settings_text_scaling_row"
                    ),
                    SettingsItemMeta(
                        id = "force_enable_zoom",
                        category = SettingsCategory.APPEARANCE,
                        groupTitle = "Text & Display",
                        title = "Force Enable Zoom",
                        subtitle = "Override website restrictions that block pinch-to-zoom",
                        keywords = "force enable zoom pinch zoom accessibility scale",
                        icon = Icons.Default.ZoomIn,
                        valueLabel = onOff(optForceZoom),
                        rowTestTag = "settings_force_zoom_row"
                    )
                )
            )
        )
        add(
            SettingsGroupMeta(
                title = "Toolbar & Navigation",
                items = listOf(
                    SettingsItemMeta(
                        id = "toolbar_shortcut",
                        category = SettingsCategory.APPEARANCE,
                        groupTitle = "Toolbar & Navigation",
                        title = "Toolbar Shortcut",
                        subtitle = "Quick action button shown in the toolbar",
                        keywords = "toolbar shortcut quick action button new tab share voice bookmark",
                        icon = Icons.Default.TouchApp,
                        valueLabel = preferences.toolbarShortcut.label,
                        rowTestTag = "settings_toolbar_shortcut_row"
                    )
                )
            )
        )
        add(
            SettingsGroupMeta(
                title = "Website Display",
                items = listOf(
                    SettingsItemMeta(
                        id = "desktop_site_default",
                        category = SettingsCategory.APPEARANCE,
                        groupTitle = "Website Display",
                        title = "Desktop Site by Default",
                        subtitle = "Request desktop layouts for newly opened tabs",
                        keywords = "desktop site user agent mobile layout",
                        icon = Icons.Default.DesktopWindows,
                        valueLabel = onOff(optDesktopDefault),
                        rowTestTag = "settings_desktop_site_row"
                    )
                )
            )
        )
        add(
            SettingsGroupMeta(
                title = "Homepage Customization",
                items = listOf(
                    SettingsItemMeta(
                        id = "homepage_background",
                        category = SettingsCategory.APPEARANCE,
                        groupTitle = "Homepage Customization",
                        title = "Homepage Background",
                        subtitle = "Backdrop wallpaper for the New Tab Page",
                        keywords = "wallpaper background backdrop home",
                        icon = Icons.Default.Wallpaper,
                        valueLabel = preferences.homeWallpaper.label,
                        isPremiumFeature = true,
                        rowTestTag = "settings_wallpaper_row",
                        crownBadgeTestTag = "settings_wallpaper_crown_badge"
                    ),
                    SettingsItemMeta(
                        id = "show_shortcuts_home",
                        category = SettingsCategory.APPEARANCE,
                        groupTitle = "Homepage Customization",
                        title = "Show Shortcuts on New Tab Page",
                        subtitle = "Display quick website icons on start page",
                        keywords = "shortcuts pinned sites home start page",
                        icon = Icons.Default.Home,
                        valueLabel = onOff(optShowShortcuts),
                        rowTestTag = "settings_show_shortcuts_row"
                    ),
                    SettingsItemMeta(
                        id = "show_bookmarks_home",
                        category = SettingsCategory.APPEARANCE,
                        groupTitle = "Homepage Customization",
                        title = "Show Bookmarks on New Tab Page",
                        subtitle = "Display saved bookmarks on home screen",
                        keywords = "bookmarks start page home favorites",
                        icon = Icons.Default.Home,
                        valueLabel = onOff(optShowBookmarks),
                        rowTestTag = "settings_show_bookmarks_row"
                    )
                )
            )
        )
        if (FeatureFlags.isPcModeEnabled) {
            add(
                SettingsGroupMeta(
                    title = "PC Mode",
                    items = listOf(
                        SettingsItemMeta(
                            id = "pc_mode",
                            category = SettingsCategory.APPEARANCE,
                            groupTitle = "PC Mode",
                            title = "PC Mode",
                            subtitle = "Desktop viewport & virtual trackpad",
                            keywords = "pc mode pcmode desktop virtual mouse cursor trackpad",
                            icon = Icons.Default.Computer,
                            valueLabel = onOff(preferences.pcModeEnabled),
                            rowTestTag = "settings_pc_mode_row"
                        ),
                        SettingsItemMeta(
                            id = "pc_cursor_size",
                            category = SettingsCategory.APPEARANCE,
                            groupTitle = "PC Mode",
                            title = "PC Arrow Size",
                            subtitle = "Virtual cursor scale (16px – 48px)",
                            keywords = "pc arrow size cursor scale mouse pointer",
                            icon = Icons.Default.Mouse,
                            valueLabel = "${preferences.pcCursorSizePx}px",
                            rowTestTag = "settings_pc_arrow_size"
                        ),
                        SettingsItemMeta(
                            id = "pc_cursor_sensitivity",
                            category = SettingsCategory.APPEARANCE,
                            groupTitle = "PC Mode",
                            title = "PC Cursor Sensitivity",
                            subtitle = "Trackpad & touchpad pointer speed",
                            keywords = "cursor sensitivity speed trackpad touchpad",
                            icon = Icons.Default.Tune,
                            valueLabel = String.format(Locale.US, "%.2fx", preferences.pcCursorSensitivity),
                            rowTestTag = "settings_pc_cursor_sensitivity"
                        )
                    )
                )
            )
        }
    }

    val appearanceCatalog = SettingsCategoryCatalog(
        category = SettingsCategory.APPEARANCE,
        groups = appearanceGroups
    )

    val advancedCatalog = SettingsCategoryCatalog(
        category = SettingsCategory.ADVANCED,
        groups = listOf(
            SettingsGroupMeta(
                title = "Website Controls",
                items = listOf(
                    SettingsItemMeta(
                        id = "site_settings",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "Website Controls",
                        title = "Site Settings",
                        subtitle = "All sites, cookies, camera, mic, location, JS, pop-ups & ads",
                        keywords = "site settings website permissions cookies camera mic location javascript popups ads sound",
                        icon = Icons.Default.Tune,
                        rowTestTag = "settings_site_settings_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Downloads",
                items = listOf(
                    SettingsItemMeta(
                        id = "download_location",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "Downloads",
                        title = "Download Location",
                        subtitle = downloadLocationLabel,
                        keywords = "downloads default download location folder directory storage saf",
                        icon = Icons.Default.Download,
                        rowTestTag = "settings_download_location_row"
                    ),
                    SettingsItemMeta(
                        id = "ask_where_to_save",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "Downloads",
                        title = "Ask Where to Save Files",
                        subtitle = "Prompt for destination folder before each download",
                        keywords = "ask where to save files downloads prompt folder",
                        icon = Icons.Default.Download,
                        valueLabel = onOff(optAskWhereToSave),
                        rowTestTag = "settings_ask_where_to_save_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Language & Translation",
                items = listOf(
                    SettingsItemMeta(
                        id = "preferred_language",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "Language & Translation",
                        title = "Languages",
                        subtitle = preferences.preferredLanguage,
                        keywords = "languages display language locale translation",
                        icon = Icons.Default.Language,
                        rowTestTag = "settings_language_row"
                    ),
                    SettingsItemMeta(
                        id = "offer_translate",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "Language & Translation",
                        title = "Offer to Translate Pages",
                        subtitle = "Suggest translating pages not in your preferred language",
                        keywords = "translate pages languages offer translation",
                        icon = Icons.Default.Translate,
                        valueLabel = onOff(optOfferTranslate),
                        rowTestTag = "settings_offer_translate_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Notifications",
                items = listOf(
                    SettingsItemMeta(
                        id = "website_notifications",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "Notifications",
                        title = "Notifications",
                        subtitle = notificationsSubtitle,
                        keywords = "notifications alerts push channels sound vibration",
                        icon = Icons.Default.Notifications,
                        valueLabel = if (unreadNotificationCount > 0) "$unreadNotificationCount" else null,
                        rowTestTag = "settings_notifications_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Browser & Application",
                items = listOf(
                    SettingsItemMeta(
                        id = "media_autoplay",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "Browser & Application",
                        title = "Allow Media Autoplay",
                        subtitle = "Permit websites to automatically play audio and video",
                        keywords = "video audio sound autoplay mute media",
                        icon = Icons.Default.PlayCircle,
                        valueLabel = onOff(optAutoplay),
                        rowTestTag = "settings_media_autoplay_row"
                    ),
                    SettingsItemMeta(
                        id = "engine_info",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "Browser & Application",
                        title = "About VEYRA",
                        subtitle = "Version ${BuildConfig.VERSION_NAME} • Mozilla GeckoView ${engineInfo.version}",
                        keywords = "about veyra version engine geckoview info build",
                        icon = Icons.Default.Info,
                        rowTestTag = "settings_about_veyra_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Diagnostics & Legal",
                items = listOf(
                    SettingsItemMeta(
                        id = "diagnostics",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "Diagnostics & Legal",
                        title = "Diagnostics & Legal",
                        subtitle = "Engine logs, privacy policy, terms & open-source licenses",
                        keywords = "debug diagnostics open source licenses privacy policy terms support",
                        icon = Icons.Default.BugReport,
                        rowTestTag = "settings_diagnostics_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "AI Services",
                items = listOf(
                    SettingsItemMeta(
                        id = "ai_download_center",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "AI Services",
                        title = "AI Helper Download Center",
                        subtitle = "Download, verify, and install Gemma 4 E2B offline model",
                        keywords = "ai helper veyra ai download center gemma gemma4 offline model installer gguf",
                        icon = Icons.Default.Memory,
                        useAiBrandIcon = true,
                        rowTestTag = "settings_ai_download_center_row"
                    ),
                    SettingsItemMeta(
                        id = "local_ai_diagnostic",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "AI Services",
                        title = "Local AI Runtime (Phase 1 Diagnostic)",
                        subtitle = "ARM64 llama.cpp runtime, RAM check & local .gguf test",
                        keywords = "local ai gemma gemma4 gguf llama llama.cpp native runtime diagnostic inference offline",
                        icon = Icons.Default.Memory,
                        rowTestTag = "settings_local_ai_diagnostic_row"
                    )
                )
            ),
            SettingsGroupMeta(
                title = "Reset",
                items = listOf(
                    SettingsItemMeta(
                        id = "reset_all_settings",
                        category = SettingsCategory.ADVANCED,
                        groupTitle = "Reset",
                        title = "Reset All Settings to Default",
                        subtitle = "Restore preferences & per-site overrides to defaults",
                        keywords = "reset all settings default factory restore clear preferences",
                        icon = Icons.Default.RestartAlt,
                        isDestructive = true,
                        rowTestTag = "settings_reset_all_row"
                    )
                )
            )
        )
    )

    return listOf(accountCatalog, basicsCatalog, privacyCatalog, appearanceCatalog, advancedCatalog)
}
