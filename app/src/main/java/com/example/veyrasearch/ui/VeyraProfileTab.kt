package com.example.veyrasearch.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.auth.AuthSessionState
import com.example.auth.DeviceAccountRegistry
import com.example.auth.SavedDeviceAccount
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.ui.devcenter.DevCenterSection
import com.example.veyrasearch.ui.profile.AccountSwitcher
import com.example.veyrasearch.ui.profile.AdminDashboard
import com.example.veyrasearch.ui.profile.DeveloperAccountCard
import com.example.veyrasearch.ui.profile.DeveloperServiceCard
import com.example.veyrasearch.ui.profile.ProfileCardSurface
import com.example.veyrasearch.ui.profile.ProfileGroupLabel
import com.example.veyrasearch.ui.profile.ProfileHeader
import com.example.veyrasearch.ui.profile.rememberProfilePalette
import kotlinx.coroutines.launch

@Composable
fun VeyraProfileTab(
    uiState: VeyraSearchUiState,
    authSessionState: AuthSessionState,
    isAuthBusy: Boolean,
    authError: String?,
    isDesktopLayout: Boolean,
    onContinueWithGoogle: () -> Unit,
    onOpenEmailLogin: () -> Unit,
    onOpenSignup: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onSignOut: () -> Unit,
    onToggleSaveSearchHistory: (Boolean) -> Unit,
    onRunSearch: (String, VeyraSearchCategory) -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onRemoveSavedSearch: (String) -> Unit,
    onOpenWebmaster: () -> Unit,
    onRequestApiKey: (String) -> Unit,
    onDismissDevPortalNotice: () -> Unit,
    onRefreshDeveloperPortal: () -> Unit = {},
    onRevokeApiKey: (String) -> Unit = {},
    onRegenerateApiKey: (String) -> Unit = {},
    onDismissNewApiKeySecret: () -> Unit = {},
    onToggleDeveloperDocs: () -> Unit = {},
    onCopyText: (String, String) -> Unit = { _, _ -> },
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
    onOpenDeveloperCenter: (DevCenterSection) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = rememberProfilePalette()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var apiKeyLabelInput by rememberSaveable { mutableStateOf("") }
    val registry = remember(context) { DeviceAccountRegistry(context) }
    var deviceAccounts by remember { mutableStateOf(registry.loadAccounts()) }

    val authedUser = (authSessionState as? AuthSessionState.Authenticated)?.user
    val isSignedIn = authedUser != null
    val accountAdmin = uiState.accountAdmin
    val serverAccount = accountAdmin.accountInfo
    val hasBanner = !accountAdmin.notice.isNullOrBlank() || !accountAdmin.errorMessage.isNullOrBlank()
    val devPortalIndex = if (hasBanner) 9 else 8

    LaunchedEffect(authedUser?.uid, authedUser?.photoUrl, authedUser?.displayName, authedUser?.isEmailVerified) {
        if (authedUser != null) {
            deviceAccounts = registry.recordAuthenticatedAccount(authedUser)
        } else {
            deviceAccounts = registry.loadAccounts()
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .testTag("veyra_search_profile_tab"),
        contentPadding = PaddingValues(
            horizontal = if (isDesktopLayout) 32.dp else 16.dp,
            vertical = 16.dp
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (hasBanner) {
            item(key = "profile_admin_banner") {
                val isError = !accountAdmin.errorMessage.isNullOrBlank()
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isError) palette.errorContainer else palette.primaryContainer,
                    border = BorderStroke(1.dp, if (isError) palette.error.copy(alpha = 0.35f) else palette.primary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 860.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = accountAdmin.errorMessage ?: accountAdmin.notice.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissAccountAdminNotice, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss notice", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // ==================== PROFILE ====================
        item(key = "group_profile") {
            ProfileGroupLabel(
                palette = palette,
                text = "PROFILE • PERSONAL INFORMATION",
                modifier = Modifier.widthIn(max = 860.dp)
            )
        }

        item(key = "profile_auth_card") {
            ProfileHeader(
                palette = palette,
                authSessionState = authSessionState,
                serverAccount = serverAccount,
                isAuthBusy = isAuthBusy,
                authError = authError,
                onContinueWithGoogle = onContinueWithGoogle,
                onOpenEmailLogin = onOpenEmailLogin,
                onOpenSignup = onOpenSignup,
                onOpenAccountSettings = onOpenAccountSettings,
                onSignOut = onSignOut,
                modifier = Modifier.widthIn(max = 860.dp)
            )
        }

        item(key = "profile_accounts_switcher") {
            AccountSwitcher(
                palette = palette,
                activeUid = authedUser?.uid,
                accounts = deviceAccounts,
                onAddAccount = onContinueWithGoogle,
                onSwitchAccount = { _: SavedDeviceAccount ->
                    onContinueWithGoogle()
                },
                onRemoveAccountFromDevice = { uid ->
                    deviceAccounts = registry.removeAccountFromDevice(uid)
                },
                onSignOutActive = onSignOut,
                modifier = Modifier.widthIn(max = 860.dp)
            )
        }

        item(key = "profile_account_settings") {
            ProfileCardSurface(
                palette = palette,
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .testTag("veyra_profile_settings_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                    Text(
                        text = "Account Security & Preferences",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textPrimary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Save Local Search History",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Stores recent queries on-device for faster suggestions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                    Switch(
                        checked = uiState.saveSearchHistoryEnabled,
                        onCheckedChange = onToggleSaveSearchHistory
                    )
                }
                HorizontalDivider(color = palette.border)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { onOpenAccountSettings() }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Browser Theme, Privacy & Preferences",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Open settings",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        item(key = "profile_history_and_saved") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProfileCardSurface(
                    palette = palette,
                    modifier = Modifier.testTag("veyra_profile_history_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.History, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                            Text(
                                text = "Search History",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.textPrimary
                            )
                        }
                        if (uiState.recentSearches.isNotEmpty()) {
                            TextButton(onClick = onClearRecentSearches, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.size(4.dp))
                                Text("Clear")
                            }
                        }
                    }
                    if (uiState.recentSearches.isEmpty()) {
                        Text("No recent searches recorded yet.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    } else {
                        uiState.recentSearches.take(8).forEach { query ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { onRunSearch(query, VeyraSearchCategory.WEB) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(query, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                IconButton(onClick = { onRemoveRecentSearch(query) }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove search history item", modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    }
                }

                ProfileCardSurface(
                    palette = palette,
                    modifier = Modifier.testTag("veyra_profile_saved_searches_card")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Bookmark, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Saved Searches",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.textPrimary
                        )
                    }
                    if (uiState.savedSearches.isEmpty()) {
                        Text("Bookmark any query in the Search tab to keep it here.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    } else {
                        uiState.savedSearches.forEach { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { onRunSearch(entry.query, entry.category) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.query, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.category.label, style = MaterialTheme.typography.labelSmall, color = palette.primary)
                                }
                                IconButton(onClick = { onRemoveSavedSearch(entry.id) }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove saved search", modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // ==================== DEVELOPER CENTER ====================
        item(key = "group_developer") {
            ProfileGroupLabel(
                palette = palette,
                text = "DEVELOPER • SERVICES & INTEGRATIONS",
                modifier = Modifier.widthIn(max = 860.dp)
            )
        }

        item(key = "profile_developer_center") {
            ProfileCardSurface(
                palette = palette,
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .testTag("veyra_profile_webmaster_access_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Code, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                    Column {
                        Text(
                            text = "Developer Center",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Manage your VEYRA developer services and integrations.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                }

                accountAdmin.services.filter { it.available }.forEach { service ->
                    when (service.launchTarget) {
                        "WEBMASTER" -> DeveloperServiceCard(
                            palette = palette,
                            service = service,
                            statusDetail = if (isSignedIn) {
                                "Connected: ${authedUser.email} • Properties: ${uiState.submittedSites.size} • Verified: ${uiState.submittedSites.count { it.isVerified }}"
                            } else {
                                "Sign in to manage verified properties, indexing, and sitemaps."
                            },
                            primaryButtonLabel = "OPEN WEBMASTER",
                            onPrimaryClick = onOpenWebmaster
                        )

                        "SEARCH_API" -> DeveloperServiceCard(
                            palette = palette,
                            service = service,
                            statusDetail = "Active API Keys: ${uiState.developerGateway.usageSummary.activeKeysCount} • Total Requests: ${uiState.developerGateway.usageSummary.totalRequests}",
                            primaryButtonLabel = "Manage API Keys",
                            onPrimaryClick = {
                                scope.launch { listState.animateScrollToItem(index = devPortalIndex) }
                            },
                            secondaryActions = listOf(
                                "API Documentation" to { onOpenDeveloperCenter(DevCenterSection.OVERVIEW) },
                                "API Playground" to { onOpenDeveloperCenter(DevCenterSection.PLAYGROUND) },
                                "Refresh Usage" to onRefreshDeveloperPortal
                            )
                        )

                        else -> DeveloperServiceCard(
                            palette = palette,
                            service = service,
                            statusDetail = "Service status: ${service.status}"
                        )
                    }
                }
            }
        }

        item(key = "profile_developer_account") {
            DeveloperAccountCard(
                palette = palette,
                isAuthenticated = isSignedIn,
                isMutating = accountAdmin.isMutating,
                developerAccount = accountAdmin.developerAccount,
                defaultName = authedUser?.displayName.orEmpty(),
                onCreateDeveloperAccount = onCreateDeveloperAccount,
                modifier = Modifier.widthIn(max = 860.dp)
            )
        }

        item(key = "profile_developer_portal") {
            DeveloperPortalCard(
                apiKeyLabelInput = apiKeyLabelInput,
                onApiKeyLabelChange = { apiKeyLabelInput = it },
                isAuthenticated = isSignedIn,
                gatewayState = uiState.developerGateway,
                notice = uiState.developerPortalNotice,
                onCreateApiKey = { label -> onRequestApiKey(label) },
                onRefresh = onRefreshDeveloperPortal,
                onRevokeKey = onRevokeApiKey,
                onRegenerateKey = onRegenerateApiKey,
                onDismissNewSecret = onDismissNewApiKeySecret,
                onToggleDocs = onToggleDeveloperDocs,
                onCopyText = onCopyText,
                onDismissNotice = onDismissDevPortalNotice,
                onOpenDeveloperCenter = onOpenDeveloperCenter,
                modifier = Modifier.widthIn(max = 860.dp)
            )
        }

        // ==================== ADMINISTRATION (strictly server-verified) ====================
        if (serverAccount != null && serverAccount.canAccessAdmin) {
            item(key = "group_admin") {
                ProfileGroupLabel(
                    palette = palette,
                    text = "ADMINISTRATION • VERIFIED ACCESS",
                    modifier = Modifier.widthIn(max = 860.dp)
                )
            }
            item(key = "profile_admin_control_center") {
                AdminDashboard(
                    palette = palette,
                    accountInfo = serverAccount,
                    state = accountAdmin,
                    onRefreshDashboard = onLoadAdminDashboard,
                    onLoadUsers = onLoadAdminUsers,
                    onSetUserStatus = onSetAdminUserStatus,
                    onLoadDevelopers = onLoadAdminDevelopers,
                    onSetDeveloperStatus = onSetAdminDeveloperStatus,
                    onLoadApiKeys = onLoadAdminApiKeys,
                    onRevokeApiKey = onRevokeAdminApiKey,
                    onLoadAuditLogs = onLoadAdminAuditLogs,
                    modifier = Modifier.widthIn(max = 860.dp)
                )
            }
        }

        item(key = "profile_brand_footer") {
            Text(
                text = "VEYRA • A PRODUCT BY AURA COMMUNITY ACT",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
    }
}
