package com.example.veyrasearch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.auth.AuthSessionState
import com.example.homepage.discover.DiscoverCategory
import com.example.homepage.discover.DiscoverLanguage
import com.example.homepage.discover.DiscoverUiState
import com.example.designsystem.VeyraLogoMark
import com.example.veyrasearch.ui.devcenter.DevCenterSection
import com.example.veyrasearch.ui.devcenter.VeyraDeveloperCenterScreen
import com.example.veyrasearch.model.VeyraSafeSearchLevel
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchTab
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.model.VeyraSortOrder
import com.example.veyrasearch.model.VeyraTimeRange
import com.example.search.SearchEngineType
import com.example.search.SearchResultCategory
import com.example.veyrasearch.model.WebmasterVerificationMethod
import org.mozilla.geckoview.GeckoView

@Composable
fun VeyraSearchShellScreen(
    uiState: VeyraSearchUiState,
    authSessionState: AuthSessionState,
    isAuthBusy: Boolean,
    authError: String?,
    onBackToBrowser: () -> Unit,
    onSelectTab: (VeyraSearchTab) -> Unit,
    onHandleInternalBack: () -> Boolean,
    onHomeQueryChange: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: (String, VeyraSearchCategory, Int) -> Unit,
    onSelectCategory: (VeyraSearchCategory) -> Unit,
    onToggleFiltersPanel: () -> Unit,
    onUpdateSafeSearch: (VeyraSafeSearchLevel) -> Unit,
    onUpdateTimeRange: (VeyraTimeRange) -> Unit,
    onUpdateSortOrder: (VeyraSortOrder) -> Unit,
    onUpdateRegionCode: (String) -> Unit,
    onSelectPage: (Int) -> Unit,
    onToggleSaveSearch: (String, VeyraSearchCategory) -> Unit,
    onRemoveSavedSearch: (String) -> Unit,
    onToggleSaveSearchHistory: (Boolean) -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onOpenUrlInBrowser: (String) -> Unit,
    // Webmaster actions
    onSetWebmasterAddFormVisible: (Boolean) -> Unit,
    onUpdateWebmasterDomainInput: (String) -> Unit,
    onSubmitWebsiteDraft: (WebmasterVerificationMethod) -> Unit,
    onSelectSubmittedSite: (String) -> Unit,
    onSelectVerificationMethod: (String, WebmasterVerificationMethod) -> Unit,
    onUpdateSitemapInput: (String) -> Unit,
    onSubmitSitemapDraft: () -> Unit,
    onUpdateInspectionUrl: (String) -> Unit,
    onSubmitUrlInspection: () -> Unit,
    onRequestCrawl: () -> Unit,
    onCopyText: (String, String) -> Unit,
    // Auth & Profile actions
    onContinueWithGoogle: () -> Unit,
    onOpenEmailLogin: () -> Unit,
    onOpenSignup: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onSignOut: () -> Unit,
    onRequestApiKey: (String) -> Unit,
    onDismissDevPortalNotice: () -> Unit,
    onVerifyWebsite: () -> Unit = {},
    onRegenerateToken: () -> Unit = {},
    onRetryWebmasterSync: () -> Unit = {},
    onDismissWebmasterBanner: () -> Unit = {},
    onRefreshSearch: () -> Unit = {},
    onUpdateRemovalTargetUrl: (String) -> Unit = {},
    onUpdateRemovalReason: (String) -> Unit = {},
    onSubmitRemovalRequest: () -> Unit = {},
    onRunCrawler: () -> Unit = {},
    onRetryFailedJobs: () -> Unit = {},
    onRefreshIndexStatus: () -> Unit = {},
    onOpenBrowserHome: (() -> Unit)? = null,
    onOpenUrlInNewTab: ((String) -> Unit)? = null,
    onRefreshDeveloperPortal: () -> Unit = {},
    onRevokeApiKey: (String) -> Unit = {},
    onRegenerateApiKey: (String) -> Unit = {},
    onDismissNewApiKeySecret: () -> Unit = {},
    onToggleDeveloperDocs: () -> Unit = {},
    onCreateDeveloperAccount: (String) -> Unit = {},
    onLoadAdminDashboard: () -> Unit = {},
    onLoadAdminUsers: (String) -> Unit = {},
    onSetAdminUserStatus: (String, String) -> Unit = { _, _ -> },
    onLoadAdminDevelopers: (String) -> Unit = {},
    onSetAdminDeveloperStatus: (String, String) -> Unit = { _, _ -> },
    onLoadAdminApiKeys: () -> Unit = {},
    onRevokeAdminApiKey: (String) -> Unit = {},
    onLoadAdminAuditLogs: () -> Unit = {},
    onDismissAccountAdminNotice: () -> Unit = {},
    onVoiceSearchClick: () -> Unit = {},
    selectedSearchEngine: SearchEngineType = SearchEngineType.VEYRA,
    customSearchEngineUrl: String = "",
    activeProviderCategory: SearchResultCategory = SearchResultCategory.ALL,
    providerResultsUrl: String? = null,
    providerResultsTabId: String? = null,
    providerLoadingProgress: Int = 0,
    providerIsLoading: Boolean = false,
    providerIsOffline: Boolean = false,
    providerErrorMessage: String? = null,
    onSubmitProviderSearch: ((String, SearchResultCategory) -> Unit)? = null,
    onSelectProviderCategory: ((SearchResultCategory) -> Unit)? = null,
    onAttachGeckoView: ((String, GeckoView) -> Unit)? = null,
    onDetachGeckoView: ((GeckoView) -> Unit)? = null,
    onReloadProviderResults: (() -> Unit)? = null,
    onOpenProviderInFullBrowser: (() -> Unit)? = null,
    // My Profile integrations
    onOpenAppSettings: () -> Unit = onOpenAccountSettings,
    onOpenFavourites: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenDisplaySettings: () -> Unit = onOpenAppSettings,
    onOpenSubscription: () -> Unit = {},
    onClearCache: () -> Unit = {},
    onClearHistory: () -> Unit = onClearRecentSearches,
    preferredLanguage: String = "System default",
    onUpdatePreferredLanguage: (String) -> Unit = {},
    subscriptionStatusLabel: String? = null,
    discoverUiState: DiscoverUiState = DiscoverUiState(isInitialLoading = false),
    onToggleFeedInterest: (DiscoverCategory, Boolean) -> Unit = { _, _ -> },
    onToggleFeedLanguage: (DiscoverLanguage, Boolean) -> Unit = { _, _ -> },
    onResetFeedPersonalization: () -> Unit = {},
    onUpdateDisplayName: ((String, onSuccess: () -> Unit, onFailure: (String) -> Unit) -> Unit)? = null,
    onShowMessage: (String) -> Unit = {},
    isSuperAdmin: Boolean = false,
    onOpenAdminControlCenter: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var openDevCenterSection by rememberSaveable { mutableStateOf<DevCenterSection?>(null) }

    val handleTabSelection: (VeyraSearchTab) -> Unit = { tab ->
        if (tab == VeyraSearchTab.HOME && onOpenBrowserHome != null) {
            onOpenBrowserHome()
        } else {
            onSelectTab(tab)
        }
    }

    val devCenterTarget = openDevCenterSection
    if (devCenterTarget != null) {
        VeyraDeveloperCenterScreen(
            gatewayState = uiState.developerGateway,
            isAuthenticated = authSessionState is AuthSessionState.Authenticated,
            initialSection = devCenterTarget,
            onCopy = onCopyText,
            onClose = { openDevCenterSection = null },
            modifier = modifier
        )
        return
    }

    BackHandler {
        if (onOpenBrowserHome != null) {
            onOpenBrowserHome()
        } else if (!onHandleInternalBack()) {
            onBackToBrowser()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("veyra_search_shell_root")
    ) {
        val isDesktopLayout = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (isDesktopLayout) {
                    VeyraSearchDesktopTopBar(
                        activeTab = uiState.activeTab,
                        onSelectTab = handleTabSelection,
                        onBackToBrowser = onOpenBrowserHome ?: onBackToBrowser
                    )
                } else if (uiState.activeTab != VeyraSearchTab.WEBMASTER &&
                    uiState.activeTab != VeyraSearchTab.SEARCH &&
                    uiState.activeTab != VeyraSearchTab.PROFILE
                ) {
                    VeyraSearchMobileTopBar(
                        activeTab = uiState.activeTab,
                        onBack = {
                            if (onOpenBrowserHome != null) {
                                onOpenBrowserHome()
                            } else if (!onHandleInternalBack()) {
                                onBackToBrowser()
                            }
                        }
                    )
                }
            },
            bottomBar = {
                if (!isDesktopLayout) {
                    VeyraSearchMobileBottomNav(
                        activeTab = uiState.activeTab,
                        onSelectTab = handleTabSelection
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            ) {
                AnimatedContent(
                    targetState = uiState.activeTab,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
                    },
                    label = "veyra_search_tab_transition"
                ) { currentTab ->
                    when (currentTab) {
                        VeyraSearchTab.HOME -> VeyraSearchHomeTab(
                            uiState = uiState,
                            isDesktopLayout = isDesktopLayout,
                            onQueryChange = onHomeQueryChange,
                            onSubmitSearch = { query, cat -> onSubmitSearch(query, cat, 1) },
                            onOpenWebmaster = { onSelectTab(VeyraSearchTab.WEBMASTER) },
                            onOpenProfile = { onSelectTab(VeyraSearchTab.PROFILE) }
                        )

                        VeyraSearchTab.SEARCH -> VeyraSearchResultsTab(
                            uiState = uiState,
                            isDesktopLayout = isDesktopLayout,
                            onQueryChange = onSearchQueryChange,
                            onSubmitSearch = { query -> onSubmitSearch(query, uiState.activeCategory, 1) },
                            onVoiceSearchClick = onVoiceSearchClick,
                            onSelectCategory = onSelectCategory,
                            onToggleFiltersPanel = onToggleFiltersPanel,
                            onUpdateSafeSearch = onUpdateSafeSearch,
                            onUpdateTimeRange = onUpdateTimeRange,
                            onUpdateSortOrder = onUpdateSortOrder,
                            onUpdateRegionCode = onUpdateRegionCode,
                            onSelectPage = onSelectPage,
                            onToggleSaveSearch = { onToggleSaveSearch(uiState.searchQuery, uiState.activeCategory) },
                            onOpenUrlInBrowser = onOpenUrlInBrowser,
                            onOpenUrlInNewTab = onOpenUrlInNewTab,
                            onOpenWebmaster = { onSelectTab(VeyraSearchTab.WEBMASTER) },
                            onRefreshSearch = onRefreshSearch,
                            selectedSearchEngine = selectedSearchEngine,
                            customSearchEngineUrl = customSearchEngineUrl,
                            activeProviderCategory = activeProviderCategory,
                            providerResultsUrl = providerResultsUrl,
                            providerResultsTabId = providerResultsTabId,
                            providerLoadingProgress = providerLoadingProgress,
                            providerIsLoading = providerIsLoading,
                            providerIsOffline = providerIsOffline,
                            providerErrorMessage = providerErrorMessage,
                            onSubmitProviderSearch = onSubmitProviderSearch,
                            onSelectProviderCategory = onSelectProviderCategory,
                            onAttachGeckoView = onAttachGeckoView,
                            onDetachGeckoView = onDetachGeckoView,
                            onReloadProviderResults = onReloadProviderResults,
                            onOpenProviderInFullBrowser = onOpenProviderInFullBrowser
                        )

                        VeyraSearchTab.WEBMASTER -> VeyraWebmasterTab(
                            uiState = uiState,
                            authSessionState = authSessionState,
                            isDesktopLayout = isDesktopLayout,
                            onSetAddFormVisible = onSetWebmasterAddFormVisible,
                            onUpdateDomainInput = onUpdateWebmasterDomainInput,
                            onSubmitWebsiteDraft = onSubmitWebsiteDraft,
                            onSelectSubmittedSite = onSelectSubmittedSite,
                            onSelectVerificationMethod = onSelectVerificationMethod,
                            onUpdateSitemapInput = onUpdateSitemapInput,
                            onSubmitSitemapDraft = onSubmitSitemapDraft,
                            onUpdateInspectionUrl = onUpdateInspectionUrl,
                            onSubmitUrlInspection = onSubmitUrlInspection,
                            onRequestCrawl = onRequestCrawl,
                            onCopyText = onCopyText,
                            onOpenProfileForAuth = { onSelectTab(VeyraSearchTab.PROFILE) },
                            onVerifyWebsite = onVerifyWebsite,
                            onRegenerateToken = onRegenerateToken,
                            onRetrySync = onRetryWebmasterSync,
                            onDismissBanner = onDismissWebmasterBanner,
                            onUpdateRemovalTargetUrl = onUpdateRemovalTargetUrl,
                            onUpdateRemovalReason = onUpdateRemovalReason,
                            onSubmitRemovalRequest = onSubmitRemovalRequest,
                            onRunCrawler = onRunCrawler,
                            onRetryFailedJobs = onRetryFailedJobs,
                            onRefreshIndexStatus = onRefreshIndexStatus
                        )

                        VeyraSearchTab.PROFILE -> VeyraProfileTab(
                            uiState = uiState,
                            authSessionState = authSessionState,
                            isAuthBusy = isAuthBusy,
                            authError = authError,
                            isDesktopLayout = isDesktopLayout,
                            onContinueWithGoogle = onContinueWithGoogle,
                            onOpenEmailLogin = onOpenEmailLogin,
                            onOpenSignup = onOpenSignup,
                            onOpenAccountSettings = onOpenAccountSettings,
                            onSignOut = onSignOut,
                            onToggleSaveSearchHistory = onToggleSaveSearchHistory,
                            onRunSearch = { q, cat -> onSubmitSearch(q, cat, 1) },
                            onRemoveRecentSearch = onRemoveRecentSearch,
                            onClearRecentSearches = onClearRecentSearches,
                            onRemoveSavedSearch = onRemoveSavedSearch,
                            onOpenWebmaster = { onSelectTab(VeyraSearchTab.WEBMASTER) },
                            onRequestApiKey = onRequestApiKey,
                            onDismissDevPortalNotice = onDismissDevPortalNotice,
                            onRefreshDeveloperPortal = onRefreshDeveloperPortal,
                            onRevokeApiKey = onRevokeApiKey,
                            onRegenerateApiKey = onRegenerateApiKey,
                            onDismissNewApiKeySecret = onDismissNewApiKeySecret,
                            onToggleDeveloperDocs = onToggleDeveloperDocs,
                            onCopyText = onCopyText,
                            onCreateDeveloperAccount = onCreateDeveloperAccount,
                            onLoadAdminDashboard = onLoadAdminDashboard,
                            onLoadAdminUsers = onLoadAdminUsers,
                            onSetAdminUserStatus = onSetAdminUserStatus,
                            onLoadAdminDevelopers = onLoadAdminDevelopers,
                            onSetAdminDeveloperStatus = onSetAdminDeveloperStatus,
                            onLoadAdminApiKeys = onLoadAdminApiKeys,
                            onRevokeAdminApiKey = onRevokeAdminApiKey,
                            onLoadAdminAuditLogs = onLoadAdminAuditLogs,
                            onDismissAccountAdminNotice = onDismissAccountAdminNotice,
                            onOpenDeveloperCenter = { section -> openDevCenterSection = section },
                            onBack = {
                                if (onOpenBrowserHome != null) {
                                    onOpenBrowserHome()
                                } else if (!onHandleInternalBack()) {
                                    onBackToBrowser()
                                }
                            },
                            onOpenAppSettings = onOpenAppSettings,
                            onOpenFavourites = onOpenFavourites,
                            onOpenDownloads = onOpenDownloads,
                            onOpenDisplaySettings = onOpenDisplaySettings,
                            onOpenSubscription = onOpenSubscription,
                            onClearCache = onClearCache,
                            onClearHistory = onClearHistory,
                            preferredLanguage = preferredLanguage,
                            onUpdatePreferredLanguage = onUpdatePreferredLanguage,
                            currentRegionCode = uiState.filters.regionCode,
                            onUpdateRegionCode = onUpdateRegionCode,
                            subscriptionStatusLabel = subscriptionStatusLabel,
                            discoverUiState = discoverUiState,
                            onToggleFeedInterest = onToggleFeedInterest,
                            onToggleFeedLanguage = onToggleFeedLanguage,
                            onResetFeedPersonalization = onResetFeedPersonalization,
                            onUpdateDisplayName = onUpdateDisplayName,
                            onShowMessage = onShowMessage,
                            isSuperAdmin = isSuperAdmin,
                            onOpenAdminControlCenter = onOpenAdminControlCenter
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VeyraSearchDesktopTopBar(
    activeTab: VeyraSearchTab,
    onSelectTab: (VeyraSearchTab) -> Unit,
    onBackToBrowser: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .testTag("veyra_search_desktop_top_nav")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconButton(
                    onClick = onBackToBrowser,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("veyra_search_back_to_browser")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to VEYRA Browser",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VeyraLogoMark(size = 34.dp, cornerRadius = 10.dp, showBorder = false)
                    Column {
                        Text(
                            text = "VEYRA Search",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Text(
                            text = "AURA COMMUNITY ACT",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VeyraSearchTab.entries.forEach { tab ->
                        val selected = tab == activeTab
                        Surface(
                            onClick = { onSelectTab(tab) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = if (selected) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                            } else {
                                null
                            },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("veyra_nav_tab_${tab.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = tabIcon(tab, selected),
                                    contentDescription = tab.label,
                                    tint = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun VeyraSearchMobileTopBar(
    activeTab: VeyraSearchTab,
    onBack: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .testTag("veyra_search_mobile_top_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("veyra_search_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (activeTab == VeyraSearchTab.HOME) {
                            "Back to VEYRA Browser"
                        } else {
                            "Back to VEYRA Search Home"
                        },
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                VeyraLogoMark(size = 28.dp, cornerRadius = 8.dp, showBorder = false)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "VEYRA Search",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Independent Global Engine • ${activeTab.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun VeyraSearchMobileBottomNav(
    activeTab: VeyraSearchTab,
    onSelectTab: (VeyraSearchTab) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("veyra_search_mobile_bottom_nav")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                windowInsets = WindowInsets.navigationBars,
                tonalElevation = 0.dp
            ) {
                VeyraSearchTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { onSelectTab(tab) },
                        icon = {
                            Icon(
                                imageVector = tabIcon(tab, selected),
                                contentDescription = tab.label,
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.testTag("veyra_nav_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }
    }
}

private fun tabIcon(tab: VeyraSearchTab, selected: Boolean): ImageVector {
    return when (tab) {
        VeyraSearchTab.HOME -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
        VeyraSearchTab.SEARCH -> if (selected) Icons.Filled.Search else Icons.Outlined.Search
        VeyraSearchTab.WEBMASTER -> if (selected) Icons.Filled.Public else Icons.Outlined.Public
        VeyraSearchTab.PROFILE -> if (selected) Icons.Filled.Person else Icons.Outlined.Person
    }
}

@Composable
internal fun VeyraWrapRow(
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = 8.dp,
    verticalSpacing: Dp = 8.dp,
    content: @Composable () -> Unit
) {
    Layout(
        content = content,
        modifier = modifier
    ) { measurables, constraints ->
        val hGap = horizontalSpacing.roundToPx()
        val vGap = verticalSpacing.roundToPx()
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)

        val rows = mutableListOf<MutableList<androidx.compose.ui.layout.Placeable>>()
        val rowWidths = mutableListOf<Int>()
        val rowHeights = mutableListOf<Int>()

        var currentRow = mutableListOf<androidx.compose.ui.layout.Placeable>()
        var currentWidth = 0
        var currentHeight = 0

        measurables.forEach { measurable ->
            val placeable = measurable.measure(childConstraints)
            val nextWidth = if (currentRow.isEmpty()) placeable.width else currentWidth + hGap + placeable.width
            if (currentRow.isNotEmpty() && nextWidth > maxWidth) {
                rows.add(currentRow)
                rowWidths.add(currentWidth)
                rowHeights.add(currentHeight)
                currentRow = mutableListOf(placeable)
                currentWidth = placeable.width
                currentHeight = placeable.height
            } else {
                currentRow.add(placeable)
                currentWidth = nextWidth
                currentHeight = maxOf(currentHeight, placeable.height)
            }
        }
        if (currentRow.isNotEmpty()) {
            rows.add(currentRow)
            rowWidths.add(currentWidth)
            rowHeights.add(currentHeight)
        }

        val totalWidth = (rowWidths.maxOrNull() ?: 0).coerceIn(constraints.minWidth, constraints.maxWidth)
        val totalHeight = if (rows.isEmpty()) {
            0
        } else {
            rowHeights.sum() + vGap * (rows.size - 1)
        }.coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(totalWidth, totalHeight) {
            var y = 0
            rows.forEachIndexed { rowIndex, row ->
                var x = 0
                val rowHeight = rowHeights[rowIndex]
                row.forEach { placeable ->
                    val yOffset = (rowHeight - placeable.height) / 2
                    placeable.placeRelative(x, y + yOffset)
                    x += placeable.width + hGap
                }
                y += rowHeight + vGap
            }
        }
    }
}
