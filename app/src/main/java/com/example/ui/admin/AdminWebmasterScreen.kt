package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.admin.AdminUiState
import com.example.admin.AdminWebmasterSite
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber

@Composable
fun AdminWebmasterScreen(
    uiState: AdminUiState,
    onClearMessages: () -> Unit,
    onSubmitDomain: (String) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onSubmitBulkUrls: (String) -> Unit,
    onRetryFailed: (String?) -> Unit,
    onReindex: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val data = uiState.webmasterData

    var domainInput by rememberSaveable { mutableStateOf("") }
    var urlInput by rememberSaveable { mutableStateOf("") }
    var bulkInput by rememberSaveable { mutableStateOf("") }
    var pendingRemoval by remember { mutableStateOf<AdminWebmasterSite?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag("admin_webmaster_screen"),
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

            // Honest scope notice when Webmaster override secret is not wired yet
            if (data != null && !data.webmasterOverrideConfigured) {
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
                            text = "Existing veyra-webmaster-api is untouched. Submissions are stored safely in Admin DB until WEBMASTER_ADMIN_SECRET and the opt-in override route are enabled. Targets are never marked INDEXED without upstream confirmation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurface
                        )
                    }
                }
            }

            // Domain Submission
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Submit Domain",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    OutlinedTextField(
                        value = domainInput,
                        onValueChange = { domainInput = it },
                        label = { Text("Public domain (e.g., auracommunityact.me)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_webmaster_domain_input")
                    )
                    Button(
                        onClick = {
                            if (domainInput.isNotBlank()) {
                                onSubmitDomain(domainInput.trim())
                                domainInput = ""
                            }
                        },
                        enabled = !uiState.isSubmitting && domainInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("admin_webmaster_submit_domain_button")
                    ) {
                        Text("Submit Domain")
                    }
                }
            }

            // Single URL Submission
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Submit Single URL",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("https://example.com/page") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_webmaster_url_input")
                    )
                    Button(
                        onClick = {
                            if (urlInput.isNotBlank()) {
                                onSubmitUrl(urlInput.trim())
                                urlInput = ""
                            }
                        },
                        enabled = !uiState.isSubmitting && urlInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("admin_webmaster_submit_url_button")
                    ) {
                        Text("Submit URL")
                    }
                }
            }

            // Bulk URL Submission + Retry Failed
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Bulk URL Submission",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    OutlinedTextField(
                        value = bulkInput,
                        onValueChange = { bulkInput = it },
                        label = { Text("One public URL per line (max 50)") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_webmaster_bulk_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                if (bulkInput.isNotBlank()) {
                                    onSubmitBulkUrls(bulkInput)
                                    bulkInput = ""
                                }
                            },
                            enabled = !uiState.isSubmitting && bulkInput.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("admin_webmaster_bulk_submit_button")
                        ) {
                            Text("Submit Bulk")
                        }
                        OutlinedButton(
                            onClick = { onRetryFailed(null) },
                            enabled = !uiState.isSubmitting,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("admin_webmaster_retry_failed_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("Retry Failed")
                        }
                    }
                }
            }

            if (uiState.isLoading && data == null) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (data == null || data.sites.isEmpty()) {
                AdminEmptyStateCard(
                    icon = Icons.Default.Language,
                    title = "No tracked submissions yet",
                    body = "Submit a domain or public URL above to track indexing requests and history."
                )
            } else {
                Text(
                    text = "Tracked Domains & URLs (${data.sites.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                data.sites.forEach { site ->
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = site.targetValue,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    modifier = Modifier.weight(1f)
                                )
                                val color = when (site.status.uppercase()) {
                                    "INDEXED" -> VeyraSuccessGreen
                                    "FAILED", "REMOVED" -> VeyraErrorRed
                                    else -> VeyraWarningAmber
                                }
                                AdminStatusBadge(
                                    text = site.status,
                                    containerColor = color.copy(alpha = 0.14f),
                                    contentColor = color
                                )
                            }
                            if (!site.upstreamMessage.isNullOrBlank()) {
                                Text(
                                    text = site.upstreamMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onReindex(site.targetValue) },
                                    enabled = !uiState.isSubmitting,
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Re-index")
                                }
                                OutlinedButton(
                                    onClick = { pendingRemoval = site },
                                    enabled = !uiState.isSubmitting,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = VeyraErrorRed),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text("Remove")
                                }
                            }
                        }
                    }
                }

                if (data.history.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Submission History",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                            data.history.take(10).forEachIndexed { idx, h ->
                                if (idx > 0) HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Column {
                                    Text(
                                        text = "${h.action.uppercase()} • ${h.targetValue}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                                    )
                                    Text(
                                        text = "${h.resultStatus} • ${h.createdAtIso ?: "—"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    pendingRemoval?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text("Remove URL from Webmaster?") },
            text = { Text("Request removal for ${target.targetValue}. This action is recorded in the immutable audit log.") },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRemoval = null
                        onRemove(target.targetValue)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VeyraErrorRed),
                    modifier = Modifier.testTag("admin_webmaster_confirm_remove")
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoval = null }) { Text("Cancel") }
            }
        )
    }
}
