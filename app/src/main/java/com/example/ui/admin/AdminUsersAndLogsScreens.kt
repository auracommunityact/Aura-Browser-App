package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.admin.AdminUiState
import com.example.admin.AdminUserRecord
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber

@Composable
fun AdminUsersScreen(
    uiState: AdminUiState,
    onClearMessages: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val data = uiState.usersData
    var selectedUser by remember { mutableStateOf<AdminUserRecord?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag("admin_users_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AdminFeedbackBanners(
                errorMessage = uiState.errorMessage,
                statusMessage = uiState.statusBannerMessage,
                onDismiss = onClearMessages
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = uiState.userSearchQuery,
                    onValueChange = onQueryChange,
                    label = { Text("Search email, name, or UID") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("admin_users_search_input")
                )
                Button(
                    onClick = { onSearch(uiState.userSearchQuery) },
                    enabled = !uiState.isLoading,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 52.dp)
                        .testTag("admin_users_search_button")
                ) {
                    Text("Search")
                }
            }

            if (data != null && !data.note.isNullOrBlank()) {
                Text(
                    text = data.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }

            if (uiState.isLoading && data == null) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (data == null || data.users.isEmpty()) {
                AdminEmptyStateCard(
                    icon = Icons.Default.Group,
                    title = "No matching users",
                    body = data?.note ?: "Read-only directory. Passwords, tokens, and arbitrary deletion are disabled."
                )
            } else {
                data.users.forEach { user ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedUser = user }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = user.displayName?.takeIf { it.isNotBlank() } ?: user.email,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Text(
                                    text = user.email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Status: ${user.accountStatus}" +
                                        (user.registeredAtIso?.let { " • Joined: $it" } ?: ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            AdminStatusBadge(
                                text = if (user.isPremium) "PREMIUM" else "FREE",
                                containerColor = (if (user.isPremium) VeyraSuccessGreen else colorScheme.surfaceContainerHigh),
                                contentColor = if (user.isPremium) MaterialTheme.colorScheme.surface else colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    selectedUser?.let { user ->
        AlertDialog(
            onDismissRequest = { selectedUser = null },
            title = { Text(user.displayName?.ifBlank { user.email } ?: user.email) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("UID: ${user.userId}")
                    Text("Email: ${user.email}")
                    Text("Account Status: ${user.accountStatus}")
                    Text("Premium: ${if (user.isPremium) "Active" else "Free"}")
                    if (!user.subscriptionPlan.isNullOrBlank()) {
                        Text("Plan: ${user.subscriptionPlan}")
                    }
                    if (!user.subscriptionStatus.isNullOrBlank()) {
                        Text("Subscription Status: ${user.subscriptionStatus}")
                    }
                    if (!user.registeredAtIso.isNullOrBlank()) {
                        Text("Registered: ${user.registeredAtIso}")
                    }
                    if (!user.lastSeenAtIso.isNullOrBlank()) {
                        Text("Last Seen: ${user.lastSeenAtIso}")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedUser = null }) { Text("Close") }
            }
        )
    }
}

@Composable
fun AdminLogsScreen(
    uiState: AdminUiState,
    onClearMessages: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val data = uiState.logsData

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag("admin_logs_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AdminFeedbackBanners(
                errorMessage = uiState.errorMessage,
                statusMessage = uiState.statusBannerMessage,
                onDismiss = onClearMessages
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.primaryContainer.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Append-only audit trail. Records cannot be edited or deleted from the Admin Control Center.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurface,
                    modifier = Modifier.padding(14.dp)
                )
            }

            if (uiState.isLoading && data == null) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (data == null || data.logs.isEmpty()) {
                AdminEmptyStateCard(
                    icon = Icons.Default.History,
                    title = "No audit logs recorded yet",
                    body = "Authentication attempts and all admin actions appear here automatically."
                )
            } else {
                data.logs.forEach { entry ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = entry.action,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colorScheme.onSurface
                                )
                                val outcomeColor = when (entry.outcome.uppercase()) {
                                    "SUCCESS" -> VeyraSuccessGreen
                                    "DENIED", "FAILED" -> VeyraErrorRed
                                    else -> VeyraWarningAmber
                                }
                                AdminStatusBadge(
                                    text = entry.outcome,
                                    containerColor = outcomeColor.copy(alpha = 0.14f),
                                    contentColor = outcomeColor
                                )
                            }
                            Text(
                                text = entry.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = "${entry.actorEmail} • ${entry.createdAtIso ?: "—"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
