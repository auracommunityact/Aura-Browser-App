package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.admin.AdminNotificationAudience
import com.example.admin.AdminNotificationCategory
import com.example.admin.AdminNotificationDraftInput
import com.example.admin.AdminNotificationRecord
import com.example.admin.AdminUiState
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber

@Composable
fun AdminNotificationsScreen(
    uiState: AdminUiState,
    onClearMessages: () -> Unit,
    onSaveDraft: (AdminNotificationDraftInput, () -> Unit) -> Unit,
    onPublish: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val data = uiState.notificationsData

    var title by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var actionUrl by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(AdminNotificationCategory.ANNOUNCEMENT) }
    var selectedAudience by rememberSaveable { mutableStateOf(AdminNotificationAudience.ALL) }
    var pendingPublish by remember { mutableStateOf<AdminNotificationRecord?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag("admin_notifications_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            AdminFeedbackBanners(
                errorMessage = uiState.errorMessage,
                statusMessage = uiState.statusBannerMessage,
                onDismiss = onClearMessages
            )

            if (data != null && !data.fcmConfigured) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VeyraWarningAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, VeyraWarningAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = VeyraWarningAmber,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "FCM push secrets are not configured yet. Published notifications are saved in D1 and logged honestly as PENDING_FCM_CONFIG.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurface
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Compose Notification Draft",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = "Category",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AdminNotificationCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.label) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }

                    Text(
                        text = "Target Audience",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AdminNotificationAudience.entries.forEach { aud ->
                            FilterChip(
                                selected = selectedAudience == aud,
                                onClick = { selectedAudience = aud },
                                label = { Text(aud.label) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title (max 120 chars)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_notif_title_input")
                    )
                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text("Message (max 1000 chars)") },
                        minLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_notif_message_input")
                    )
                    OutlinedTextField(
                        value = actionUrl,
                        onValueChange = { actionUrl = it },
                        label = { Text("Action URL (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (title.isNotBlank() && message.isNotBlank()) {
                                val idempotencyKey = "adm_${System.currentTimeMillis()}_${title.hashCode()}"
                                onSaveDraft(
                                    AdminNotificationDraftInput(
                                        title = title.trim(),
                                        message = message.trim(),
                                        category = selectedCategory,
                                        audience = selectedAudience,
                                        actionUrl = actionUrl.trim().takeIf { it.isNotBlank() },
                                        idempotencyKey = idempotencyKey
                                    )
                                ) {
                                    title = ""
                                    message = ""
                                    actionUrl = ""
                                }
                            }
                        },
                        enabled = !uiState.isSubmitting && title.isNotBlank() && message.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("admin_notif_save_draft_button")
                    ) {
                        Text("Save Draft")
                    }
                }
            }

            if (uiState.isLoading && data == null) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (data == null || data.notifications.isEmpty()) {
                AdminEmptyStateCard(
                    icon = Icons.Default.Campaign,
                    title = "No notifications yet",
                    body = "Draft a message above. Notifications are never sent until explicitly published."
                )
            } else {
                Text(
                    text = "Notifications (${data.notifications.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                data.notifications.forEach { n ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = n.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.weight(1f)
                                )
                                val badgeColor = when (n.status.uppercase()) {
                                    "PUBLISHED" -> VeyraSuccessGreen
                                    else -> VeyraWarningAmber
                                }
                                AdminStatusBadge(
                                    text = n.status,
                                    containerColor = badgeColor.copy(alpha = 0.14f),
                                    contentColor = badgeColor
                                )
                            }
                            Text(
                                text = "${n.category.label} • Audience: ${n.audience.label} • Delivery: ${n.deliveryStatus}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.primary
                            )
                            Text(
                                text = n.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                            if (n.status.equals("DRAFT", ignoreCase = true)) {
                                Button(
                                    onClick = { pendingPublish = n },
                                    enabled = !uiState.isSubmitting,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("admin_notif_publish_${n.id}")
                                ) {
                                    Text("Publish Notification")
                                }
                            }
                        }
                    }
                }

                if (data.deliveries.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Delivery Logs",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                            data.deliveries.take(10).forEachIndexed { idx, d ->
                                if (idx > 0) HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                                val statusColor = when (d.status.uppercase()) {
                                    "SENT" -> VeyraSuccessGreen
                                    "FAILED" -> VeyraErrorRed
                                    else -> VeyraWarningAmber
                                }
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${d.channel} • ${d.audience}",
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                                        )
                                        Text(
                                            text = d.status,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusColor
                                        )
                                    }
                                    if (!d.errorMessage.isNullOrBlank()) {
                                        Text(
                                            text = d.errorMessage,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    pendingPublish?.let { notif ->
        AlertDialog(
            onDismissRequest = { pendingPublish = null },
            title = { Text("Publish notification?") },
            text = {
                Text(
                    "Confirm publishing \"${notif.title}\" (${notif.category.label}) to ${notif.audience.label}."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingPublish = null
                        onPublish(notif.id)
                    },
                    modifier = Modifier.testTag("admin_notif_confirm_publish")
                ) {
                    Text("Confirm Publish")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPublish = null }) { Text("Cancel") }
            }
        )
    }
}
