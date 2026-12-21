package com.example.veyrasearch.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.veyrasearch.model.DeveloperApiKeyRecord
import com.example.veyrasearch.model.DeveloperGatewayUiState
import com.example.veyrasearch.ui.devcenter.DevCenterSection

@Composable
fun DeveloperPortalCard(
    apiKeyLabelInput: String,
    onApiKeyLabelChange: (String) -> Unit,
    isAuthenticated: Boolean,
    gatewayState: DeveloperGatewayUiState,
    notice: String?,
    onCreateApiKey: (String) -> Unit,
    onRefresh: () -> Unit,
    onRevokeKey: (String) -> Unit,
    onRegenerateKey: (String) -> Unit,
    onDismissNewSecret: () -> Unit,
    onToggleDocs: () -> Unit,
    onCopyText: (String, String) -> Unit,
    onDismissNotice: () -> Unit,
    onOpenDeveloperCenter: ((DevCenterSection) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("veyra_profile_developer_portal_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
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
                    Icon(
                        imageVector = Icons.Default.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Developer Portal & API Key Management",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = !gatewayState.isLoading && !gatewayState.isMutating,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("veyra_dev_refresh_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Developer Portal",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = "Create and manage server-hashed API keys for VEYRA Search. Secrets are shown once and never stored in plaintext.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // One-time Secret Display
            val oneTimeKey = gatewayState.newlyCreatedApiKey
            if (!oneTimeKey.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("veyra_dev_onetime_secret_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "One-Time API Key (${gatewayState.newlyCreatedKeyLabel.orEmpty()})",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = gatewayState.oneTimeSecretNotice
                                ?: "Copy and store this key securely now. It will not be shown again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = oneTimeKey,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onCopyText("VEYRA API Key", oneTimeKey) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("veyra_dev_copy_secret_btn")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy Key")
                            }
                            TextButton(
                                onClick = onDismissNewSecret,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("I've saved it")
                            }
                        }
                    }
                }
            }

            // Create API Key Form
            OutlinedTextField(
                value = apiKeyLabelInput,
                onValueChange = onApiKeyLabelChange,
                label = { Text("API Key Label (e.g. Production App)") },
                singleLine = true,
                enabled = !gatewayState.isMutating,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("veyra_dev_label_input")
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onCreateApiKey(apiKeyLabelInput) },
                    enabled = !gatewayState.isMutating,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("veyra_profile_request_apikey_btn")
                ) {
                    if (gatewayState.isMutating) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(17.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Create API Key")
                }

                if (gatewayState.isLoading) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                }
            }

            // Notice / Error banner
            val bannerText = notice ?: gatewayState.errorMessage
            if (!bannerText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("veyra_dev_notice_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onDismissNotice,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Dismiss")
                        }
                    }
                }
            }

            // Usage Summary Row (when signed in)
            if (isAuthenticated) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UsageStatChip(
                        label = "Active Keys",
                        value = "${gatewayState.keys.count { it.status == "ACTIVE" }}/${gatewayState.maxActiveKeysPerUser}",
                        modifier = Modifier.weight(1f)
                    )
                    UsageStatChip(
                        label = "Today",
                        value = "${gatewayState.usageSummary.requestsToday}",
                        modifier = Modifier.weight(1f)
                    )
                    UsageStatChip(
                        label = "Total",
                        value = "${gatewayState.usageSummary.totalRequests}",
                        modifier = Modifier.weight(1f)
                    )
                }

                // API Key List
                if (gatewayState.keys.isEmpty() && gatewayState.hasLoadedOnce && !gatewayState.isLoading) {
                    Text(
                        text = "No API keys created yet. Enter a label above and tap Create API Key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        gatewayState.keys.forEach { key ->
                            DeveloperKeyRow(
                                keyRecord = key,
                                enabled = !gatewayState.isMutating,
                                onRegenerate = { onRegenerateKey(key.keyId) },
                                onRevoke = { onRevokeKey(key.keyId) }
                            )
                        }
                    }
                }

                // Recent Access Logs
                if (gatewayState.recentLogs.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "Recent API Access (${gatewayState.recentLogs.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        gatewayState.recentLogs.take(5).forEach { log ->
                            Text(
                                text = "${log.method} ${log.endpoint} • HTTP ${log.statusCode} • ${log.resultCount} results • ${log.latencyMs}ms",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Expandable API Documentation & Full Developer Center
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (onOpenDeveloperCenter != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onOpenDeveloperCenter(DevCenterSection.OVERVIEW) },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_dev_open_center_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Developer Center",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { onOpenDeveloperCenter(DevCenterSection.PLAYGROUND) },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_dev_open_playground_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "API Playground",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = onToggleDocs,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("veyra_dev_toggle_docs_btn")
            ) {
                Text(
                    text = if (gatewayState.isDocsExpanded) "Hide API Documentation" else "View API Documentation",
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (gatewayState.isDocsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null
                )
            }

            val docs = gatewayState.docs
            if (gatewayState.isDocsExpanded && docs != null) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("veyra_dev_docs_section")
                ) {
                    Text(
                        text = "Auth Header: X-API-Key: veyra_live_<keyId>_<secret> (never pass keys in URLs)",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Rate Limits: ${docs.rateLimitPerMinute}/min • ${docs.quotaPerDay}/day per key",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    DocSnippetRow("Search Endpoint", docs.searchEndpoint, onCopyText)
                    DocSnippetRow("Suggest Endpoint", docs.suggestEndpoint, onCopyText)
                    DocSnippetRow("OpenSearch XML", docs.openSearchUrl, onCopyText)
                    DocSnippetRow("Search URL Template", docs.searchUrlTemplate, onCopyText)
                    if (docs.curlExample.isNotBlank()) {
                        DocSnippetRow("cURL Example", docs.curlExample, onCopyText)
                    }
                    if (docs.kotlinExample.isNotBlank()) {
                        DocSnippetRow("Android Kotlin Example", docs.kotlinExample, onCopyText)
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DeveloperKeyRow(
    keyRecord: DeveloperApiKeyRecord,
    enabled: Boolean,
    onRegenerate: () -> Unit,
    onRevoke: () -> Unit
) {
    val isActive = keyRecord.status == "ACTIVE"
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("veyra_dev_key_row_${keyRecord.keyId}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = keyRecord.label,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isActive) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    }
                ) {
                    Text(
                        text = keyRecord.status,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = keyRecord.keyPrefix,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Requests: ${keyRecord.totalRequests} (${keyRecord.requestsToday} today) • Last used: ${keyRecord.lastUsedAt ?: "Never"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isActive) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onRegenerate,
                        enabled = enabled,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_dev_regen_btn_${keyRecord.keyId}")
                    ) {
                        Text("Regenerate")
                    }
                    TextButton(
                        onClick = onRevoke,
                        enabled = enabled,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_dev_revoke_btn_${keyRecord.keyId}")
                    ) {
                        Text("Revoke", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun DocSnippetRow(
    label: String,
    value: String,
    onCopyText: (String, String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = { onCopyText(label, value) },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy $label",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
