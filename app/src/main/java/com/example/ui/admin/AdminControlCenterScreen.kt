package com.example.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.admin.AdminConfig
import com.example.admin.AdminDashboardData
import com.example.admin.AdminInvoiceSummary
import com.example.admin.AdminNotificationDraftInput
import com.example.admin.AdminSection
import com.example.admin.AdminServiceStatus
import com.example.admin.AdminUiState
import com.example.admin.AdminUpdateDraftInput
import com.example.designsystem.VeyraTopBar
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber

/**
 * Profile entry card rendered strictly when backend role verification returns SUPER_ADMIN.
 */
@Composable
fun AdminControlCenterEntryCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTagName: String = "profile_admin_control_center_card"
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTagName)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AdminPanelSettings,
                    contentDescription = "Super Admin Control Center",
                    tint = colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Admin Control Center",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSurface
                )
                Text(
                    text = "${AdminConfig.DEFAULT_ORGANIZATION} • SUPER ADMIN",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Open Admin Control Center",
                tint = colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun AdminControlCenterScreen(
    uiState: AdminUiState,
    onSelectSection: (AdminSection) -> Unit,
    onRefreshCurrent: () -> Unit,
    onClearMessages: () -> Unit,
    onSubmitDomain: (String) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onSubmitBulkUrls: (String) -> Unit,
    onRetryFailedSubmissions: (String?) -> Unit,
    onReindexTarget: (String) -> Unit,
    onRemoveTargetUrl: (String) -> Unit,
    onSaveUpdateDraft: (AdminUpdateDraftInput, () -> Unit) -> Unit,
    onPublishUpdate: (String) -> Unit,
    onUnpublishUpdate: (String) -> Unit,
    onSaveNotificationDraft: (AdminNotificationDraftInput, () -> Unit) -> Unit,
    onPublishNotification: (String) -> Unit,
    onUserSearchQueryChange: (String) -> Unit,
    onSearchUsers: (String) -> Unit,
    onInvoiceSearchQueryChange: (String) -> Unit = {},
    onSearchInvoices: () -> Unit = {},
    onSelectInvoiceStatusFilter: (String) -> Unit = {},
    onOpenInvoiceDetail: (String) -> Unit = {},
    onDismissInvoiceDetail: () -> Unit = {},
    onDownloadInvoicePdf: (AdminInvoiceSummary) -> Unit = {},
    onDownloadRefundPdf: (invoiceId: String, invoiceNumber: String, refundId: String) -> Unit = { _, _, _ -> },
    onResendInvoiceEmail: (AdminInvoiceSummary) -> Unit = {},
    onBack: () -> Unit
) {
    // Handle back cleanly between sub-sections before leaving Admin Control Center.
    BackHandler {
        if (uiState.currentSection != AdminSection.DASHBOARD) {
            onSelectSection(AdminSection.DASHBOARD)
        } else {
            onBack()
        }
    }

    if (!uiState.isSuperAdmin && !uiState.isCheckingRole) {
        AdminAccessDeniedView(
            message = uiState.roleCheckError
                ?: "This section is restricted to verified Super Admin accounts.",
            onBack = onBack
        )
        return
    }

    val topTitle = when (uiState.currentSection) {
        AdminSection.DASHBOARD -> "Admin Control Center"
        AdminSection.WEBMASTER -> "Webmaster Control"
        AdminSection.UPDATES -> "APK Updates"
        AdminSection.NOTIFICATIONS -> "Notifications"
        AdminSection.INVOICES -> "Invoices & Billing"
        AdminSection.USERS -> "Users Directory"
        AdminSection.LOGS -> "Activity Logs"
    }

    val topSubtitle = uiState.verifiedIdentity?.let {
        "${it.organization} • ${it.email}"
    } ?: AdminConfig.DEFAULT_ORGANIZATION

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            VeyraTopBar(
                title = topTitle,
                subtitle = topSubtitle,
                onBack = {
                    if (uiState.currentSection != AdminSection.DASHBOARD) {
                        onSelectSection(AdminSection.DASHBOARD)
                    } else {
                        onBack()
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefreshCurrent,
                        enabled = !uiState.isLoading && !uiState.isSubmitting,
                        modifier = Modifier.testTag("admin_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh admin data",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            when (uiState.currentSection) {
                AdminSection.DASHBOARD -> AdminDashboardContent(
                    uiState = uiState,
                    onSelectSection = onSelectSection,
                    onRetry = onRefreshCurrent,
                    onClearMessages = onClearMessages
                )
                AdminSection.WEBMASTER -> AdminWebmasterScreen(
                    uiState = uiState,
                    onClearMessages = onClearMessages,
                    onSubmitDomain = onSubmitDomain,
                    onSubmitUrl = onSubmitUrl,
                    onSubmitBulkUrls = onSubmitBulkUrls,
                    onRetryFailed = onRetryFailedSubmissions,
                    onReindex = onReindexTarget,
                    onRemove = onRemoveTargetUrl
                )
                AdminSection.UPDATES -> AdminUpdatesScreen(
                    uiState = uiState,
                    onClearMessages = onClearMessages,
                    onSaveDraft = onSaveUpdateDraft,
                    onPublish = onPublishUpdate,
                    onUnpublish = onUnpublishUpdate
                )
                AdminSection.NOTIFICATIONS -> AdminNotificationsScreen(
                    uiState = uiState,
                    onClearMessages = onClearMessages,
                    onSaveDraft = onSaveNotificationDraft,
                    onPublish = onPublishNotification
                )
                AdminSection.INVOICES -> AdminInvoicesScreen(
                    uiState = uiState,
                    onClearMessages = onClearMessages,
                    onQueryChange = onInvoiceSearchQueryChange,
                    onSearch = onSearchInvoices,
                    onSelectStatusFilter = onSelectInvoiceStatusFilter,
                    onOpenDetail = onOpenInvoiceDetail,
                    onDismissDetail = onDismissInvoiceDetail,
                    onDownloadPdf = onDownloadInvoicePdf,
                    onDownloadRefundPdf = onDownloadRefundPdf,
                    onResendEmail = onResendInvoiceEmail
                )
                AdminSection.USERS -> AdminUsersScreen(
                    uiState = uiState,
                    onClearMessages = onClearMessages,
                    onQueryChange = onUserSearchQueryChange,
                    onSearch = onSearchUsers
                )
                AdminSection.LOGS -> AdminLogsScreen(
                    uiState = uiState,
                    onClearMessages = onClearMessages
                )
            }
        }
    }
}

@Composable
private fun AdminAccessDeniedView(
    message: String,
    onBack: () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            VeyraTopBar(
                title = "Access Restricted",
                subtitle = AdminConfig.DEFAULT_ORGANIZATION,
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .testTag("admin_access_denied_card")
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = VeyraErrorRed,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "Super Admin Access Required",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onBack,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("admin_denied_back_button")
                    ) {
                        Text("Return to Profile")
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminDashboardContent(
    uiState: AdminUiState,
    onSelectSection: (AdminSection) -> Unit,
    onRetry: () -> Unit,
    onClearMessages: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val dashboard = uiState.dashboard

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag("admin_dashboard_root"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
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

            // Hero Identity Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_identity_card")
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    colorScheme.primaryContainer.copy(alpha = 0.85f),
                                    colorScheme.surfaceContainerHigh
                                )
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(colorScheme.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AdminPanelSettings,
                                    contentDescription = "Super Admin Badge",
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = uiState.verifiedIdentity?.organization
                                        ?: AdminConfig.DEFAULT_ORGANIZATION,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = uiState.verifiedIdentity?.email.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            AdminStatusBadge(
                                text = "SUPER ADMIN",
                                containerColor = colorScheme.primary,
                                contentColor = colorScheme.onPrimary
                            )
                        }
                        if (dashboard != null) {
                            Text(
                                text = "App v${dashboard.appInfo.currentVersionName} (${dashboard.appInfo.currentVersionCode})" +
                                    (dashboard.appInfo.latestPublishedVersionName?.let {
                                        " • Latest published: v$it"
                                    } ?: " • No remote update published yet"),
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (uiState.isLoading && dashboard == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (dashboard == null) {
                AdminEmptyStateCard(
                    icon = Icons.Default.CloudDone,
                    title = "Dashboard data unavailable",
                    body = uiState.errorMessage ?: "Tap refresh to load live metrics from veyra-admin-api.",
                    actionLabel = "Retry",
                    onAction = onRetry
                )
            } else {
                AdminMetricsSection(dashboard)
                AdminServicesSection(dashboard.services)
            }

            // Management Modules Grid
            Text(
                text = "Management Modules",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colorScheme.onSurface
            )

            AdminModuleCard(
                icon = Icons.Default.Language,
                title = "Webmaster Control",
                subtitle = "Submit domains/URLs, bulk submit, retry failed, re-index, remove",
                testTag = "admin_module_webmaster",
                onClick = { onSelectSection(AdminSection.WEBMASTER) }
            )
            AdminModuleCard(
                icon = Icons.Default.SystemUpdate,
                title = "APK Update Manager",
                subtitle = "Save release drafts, validate HTTPS APK links, publish updates",
                testTag = "admin_module_updates",
                onClick = { onSelectSection(AdminSection.UPDATES) }
            )
            AdminModuleCard(
                icon = Icons.Default.Campaign,
                title = "Notifications Manager",
                subtitle = "Draft & publish across 6 categories with audience targeting",
                testTag = "admin_module_notifications",
                onClick = { onSelectSection(AdminSection.NOTIFICATIONS) }
            )
            AdminModuleCard(
                icon = Icons.Default.ReceiptLong,
                title = "Invoices & Billing",
                subtitle = "Search invoices, view refunds, download PDFs, resend receipt emails",
                testTag = "admin_module_invoices",
                onClick = { onSelectSection(AdminSection.INVOICES) }
            )
            AdminModuleCard(
                icon = Icons.Default.Group,
                title = "Users Directory",
                subtitle = "Read-only search, account & verified Premium status",
                testTag = "admin_module_users",
                onClick = { onSelectSection(AdminSection.USERS) }
            )
            AdminModuleCard(
                icon = Icons.Default.History,
                title = "Immutable Activity Logs",
                subtitle = "Review append-only authentication & admin action history",
                testTag = "admin_module_logs",
                onClick = { onSelectSection(AdminSection.LOGS) }
            )

            if (dashboard != null && dashboard.recentActivity.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Recent Activity",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurface
                        )
                        dashboard.recentActivity.take(4).forEachIndexed { idx, entry ->
                            if (idx > 0) {
                                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = entry.summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = "${entry.action} • ${entry.outcome} • ${entry.createdAtIso ?: "—"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun AdminMetricsSection(dashboard: AdminDashboardData) {
    val metrics = dashboard.metrics
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Live Overview",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AdminMetricTile(
                label = "Total Users",
                value = metrics.totalUsers?.toString() ?: "—",
                modifier = Modifier.weight(1f)
            )
            AdminMetricTile(
                label = "Premium Active",
                value = metrics.premiumSubscribers?.toString() ?: "—",
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AdminMetricTile(
                label = "Indexed URLs",
                value = metrics.indexedPages.toString(),
                modifier = Modifier.weight(1f)
            )
            AdminMetricTile(
                label = "Pending / Failed",
                value = "${metrics.pendingSubmissions} / ${metrics.failedSubmissions}",
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AdminMetricTile(
                label = "Published Updates",
                value = metrics.publishedUpdates.toString(),
                modifier = Modifier.weight(1f)
            )
            AdminMetricTile(
                label = "Notifications Sent",
                value = metrics.publishedNotifications.toString(),
                modifier = Modifier.weight(1f)
            )
        }
        if (metrics.totalUsers == null && !metrics.usersSourceNote.isNullOrBlank()) {
            Text(
                text = metrics.usersSourceNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AdminServicesSection(services: List<AdminServiceStatus>) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Backend Service Status",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            services.forEachIndexed { idx, svc ->
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = svc.service,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!svc.detail.isNullOrBlank()) {
                            Text(
                                text = svc.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    val badgeColor = when (svc.status.uppercase()) {
                        "ONLINE" -> VeyraSuccessGreen
                        "DEGRADED" -> VeyraWarningAmber
                        else -> VeyraErrorRed
                    }
                    AdminStatusBadge(
                        text = svc.status,
                        containerColor = badgeColor.copy(alpha = 0.16f),
                        contentColor = badgeColor
                    )
                }
            }
        }
    }
}

@Composable
internal fun AdminMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AdminModuleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 68.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
internal fun AdminFeedbackBanners(
    errorMessage: String?,
    statusMessage: String?,
    onDismiss: () -> Unit
) {
    if (!errorMessage.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("admin_error_banner")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onDismiss) {
                    Text("Dismiss", color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
    }
    if (!statusMessage.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = VeyraSuccessGreen.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, VeyraSuccessGreen.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("admin_status_banner")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = VeyraSuccessGreen,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onDismiss) { Text("OK") }
            }
        }
    }
}

@Composable
internal fun AdminStatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
internal fun AdminEmptyStateCard(
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onAction != null) {
                Button(
                    onClick = onAction,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
