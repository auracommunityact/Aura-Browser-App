package com.example.veyrasearch.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.veyrasearch.model.AccountAdminUiState
import com.example.veyrasearch.model.AdminApiKeyMetadata
import com.example.veyrasearch.model.AdminAuditLogEntry
import com.example.veyrasearch.model.AdminDeveloperRecord
import com.example.veyrasearch.model.AdminUserRecord
import com.example.veyrasearch.model.VeyraAccountInfo
import com.example.veyrasearch.ui.VeyraWrapRow

private enum class AdminSection(val label: String) {
    OVERVIEW("Dashboard"),
    USERS("Users"),
    DEVELOPERS("Developers"),
    API_KEYS("API Keys"),
    AUDIT_LOGS("Audit Logs")
}

@Composable
fun AdminDashboard(
    palette: ProfilePalette,
    accountInfo: VeyraAccountInfo,
    state: AccountAdminUiState,
    onRefreshDashboard: () -> Unit,
    onLoadUsers: (String) -> Unit,
    onSetUserStatus: (String, String) -> Unit,
    onLoadDevelopers: (String) -> Unit,
    onSetDeveloperStatus: (String, String) -> Unit,
    onLoadApiKeys: () -> Unit,
    onRevokeApiKey: (String) -> Unit,
    onLoadAuditLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeSection by rememberSaveable { mutableStateOf(AdminSection.OVERVIEW) }
    var userSearch by rememberSaveable { mutableStateOf("") }
    var devSearch by rememberSaveable { mutableStateOf("") }

    ProfileCardSurface(
        palette = palette,
        modifier = modifier.testTag("veyra_admin_control_center_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = palette.primary, modifier = Modifier.size(22.dp))
                Column {
                    Text(
                        text = "Admin Control Center",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Server-verified ${accountInfo.role.displayLabel} access",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                }
            }
            IconButton(
                onClick = {
                    when (activeSection) {
                        AdminSection.OVERVIEW -> onRefreshDashboard()
                        AdminSection.USERS -> onLoadUsers(userSearch)
                        AdminSection.DEVELOPERS -> onLoadDevelopers(devSearch)
                        AdminSection.API_KEYS -> onLoadApiKeys()
                        AdminSection.AUDIT_LOGS -> onLoadAuditLogs()
                    }
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh admin view", tint = palette.primary)
            }
        }

        VeyraWrapRow(horizontalSpacing = 8.dp, verticalSpacing = 4.dp) {
            AdminSection.entries.forEach { section ->
                FilterChip(
                    selected = activeSection == section,
                    onClick = {
                        activeSection = section
                        when (section) {
                            AdminSection.OVERVIEW -> onRefreshDashboard()
                            AdminSection.USERS -> onLoadUsers(userSearch)
                            AdminSection.DEVELOPERS -> onLoadDevelopers(devSearch)
                            AdminSection.API_KEYS -> onLoadApiKeys()
                            AdminSection.AUDIT_LOGS -> onLoadAuditLogs()
                        }
                    },
                    label = { Text(section.label) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }

        HorizontalDivider(color = palette.border)

        when (activeSection) {
            AdminSection.OVERVIEW -> {
                val m = state.adminMetrics
                if (m == null) {
                    Text(
                        text = "Tap refresh to load live system metrics.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                } else {
                    VeyraWrapRow(horizontalSpacing = 10.dp, verticalSpacing = 10.dp) {
                        AdminStatCard(palette, "Total Users", m.totalUsers.toString())
                        AdminStatCard(palette, "Active Users", m.activeUsers.toString())
                        AdminStatCard(palette, "Suspended", m.suspendedAccounts.toString())
                        AdminStatCard(palette, "Developers", m.registeredDevelopers.toString())
                        AdminStatCard(palette, "Active Keys", m.activeApiKeys.toString())
                        AdminStatCard(palette, "Status", m.systemStatus.uppercase())
                    }
                }
            }

            AdminSection.USERS -> UserManagementScreen(
                palette = palette,
                users = state.adminUsers,
                query = userSearch,
                canManageUsers = accountInfo.canManageUsers,
                isMutating = state.isMutating,
                onQueryChange = { userSearch = it },
                onSearch = { onLoadUsers(userSearch) },
                onSetStatus = onSetUserStatus
            )

            AdminSection.DEVELOPERS -> DeveloperManagementScreen(
                palette = palette,
                developers = state.adminDevelopers,
                query = devSearch,
                canManageDevelopers = accountInfo.canManageDevelopers,
                isMutating = state.isMutating,
                onQueryChange = { devSearch = it },
                onSearch = { onLoadDevelopers(devSearch) },
                onSetStatus = onSetDeveloperStatus
            )

            AdminSection.API_KEYS -> ApiManagementScreen(
                palette = palette,
                apiKeys = state.adminApiKeys,
                canRevokeKeys = accountInfo.canRevokeApiKeys,
                isMutating = state.isMutating,
                onRevokeKey = onRevokeApiKey
            )

            AdminSection.AUDIT_LOGS -> AuditLogScreen(
                palette = palette,
                logs = state.adminAuditLogs
            )
        }
    }
}

@Composable
fun AdminStatCard(
    palette: ProfilePalette,
    label: String,
    value: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.cardSubtle,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = palette.textPrimary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary
            )
        }
    }
}

@Composable
fun UserManagementScreen(
    palette: ProfilePalette,
    users: List<AdminUserRecord>,
    query: String,
    canManageUsers: Boolean,
    isMutating: Boolean,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSetStatus: (String, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Search users by email, name, or UID") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onSearch, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Search, contentDescription = "Search users", tint = palette.primary)
            }
        }
        if (users.isEmpty()) {
            Text("No users loaded.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        } else {
            users.forEach { user ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.cardSubtle,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = user.displayName.ifBlank { user.email },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            ProfilePill(
                                text = user.status,
                                bgColor = if (user.status == "ACTIVE") palette.successContainer else palette.errorContainer,
                                fgColor = if (user.status == "ACTIVE") palette.success else palette.error
                            )
                        }
                        Text(user.email, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        Text("UID: ${user.uid} • Role: ${user.role.name}", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        if (canManageUsers) {
                            val nextStatus = if (user.status == "ACTIVE") "SUSPENDED" else "ACTIVE"
                            OutlinedButton(
                                onClick = { onSetStatus(user.uid, nextStatus) },
                                enabled = !isMutating,
                                border = BorderStroke(1.dp, palette.border),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(if (user.status == "ACTIVE") "Suspend Account" else "Activate Account")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeveloperManagementScreen(
    palette: ProfilePalette,
    developers: List<AdminDeveloperRecord>,
    query: String,
    canManageDevelopers: Boolean,
    isMutating: Boolean,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSetStatus: (String, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Search developer accounts") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onSearch, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Search, contentDescription = "Search developers", tint = palette.primary)
            }
        }
        if (developers.isEmpty()) {
            Text("No registered developer accounts found.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        } else {
            developers.forEach { dev ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.cardSubtle,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dev.developerName,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            ProfilePill(
                                text = dev.status,
                                bgColor = if (dev.status == "ACTIVE") palette.successContainer else palette.errorContainer,
                                fgColor = if (dev.status == "ACTIVE") palette.success else palette.error
                            )
                        }
                        Text("${dev.developerId} • ${dev.developerEmail}", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        Text("Active API Keys: ${dev.activeApiKeysCount} • Apps: ${dev.registeredAppsCount}", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        if (canManageDevelopers) {
                            val nextStatus = if (dev.status == "ACTIVE") "SUSPENDED" else "ACTIVE"
                            OutlinedButton(
                                onClick = { onSetStatus(dev.developerId, nextStatus) },
                                enabled = !isMutating,
                                border = BorderStroke(1.dp, palette.border),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(if (dev.status == "ACTIVE") "Suspend Developer" else "Activate Developer")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ApiManagementScreen(
    palette: ProfilePalette,
    apiKeys: List<AdminApiKeyMetadata>,
    canRevokeKeys: Boolean,
    isMutating: Boolean,
    onRevokeKey: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Only masked key prefixes and usage metadata are shown. Key hashes and plaintext secrets are never exposed.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
        if (apiKeys.isEmpty()) {
            Text("No API keys found.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        } else {
            apiKeys.forEach { key ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.cardSubtle,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = key.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            ProfilePill(
                                text = key.status,
                                bgColor = if (key.status == "ACTIVE") palette.successContainer else palette.errorContainer,
                                fgColor = if (key.status == "ACTIVE") palette.success else palette.error
                            )
                        }
                        Text("Prefix: ${key.keyPrefix}••• • Owner: ${key.ownerUid}", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        Text("Rate Limit: ${key.rateLimitPerMinute}/min • Quota: ${key.quotaPerDay}/day", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        if (canRevokeKeys && key.status == "ACTIVE") {
                            OutlinedButton(
                                onClick = { onRevokeKey(key.keyId) },
                                enabled = !isMutating,
                                border = BorderStroke(1.dp, palette.error.copy(alpha = 0.5f)),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Revoke Key", color = palette.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AuditLogScreen(
    palette: ProfilePalette,
    logs: List<AdminAuditLogEntry>
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (logs.isEmpty()) {
            Text("No audit log entries recorded yet.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        } else {
            logs.forEach { entry ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.cardSubtle,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = entry.action,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.textPrimary
                            )
                            Text(
                                text = entry.result,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.success
                            )
                        }
                        Text("Actor: ${entry.actorUid} (${entry.actorRole}) • Target: ${entry.targetAccount}", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        Text(entry.detail, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                        Text(entry.timestamp, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                    }
                }
            }
        }
    }
}
