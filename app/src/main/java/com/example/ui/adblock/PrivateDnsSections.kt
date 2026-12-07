package com.example.ui.adblock

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.adblock.AdBlockerUiState
import com.example.adblock.BlockCategory
import com.example.adblock.BlocklistMetadata
import com.example.adblock.DnsConnectionStatus
import com.example.adblock.DnsHealthState
import com.example.adblock.DnsProviderPreset
import com.example.adblock.PrivateDnsConfig
import com.example.adblock.PrivateDnsMode
import com.example.adblock.ProtectionStats
import com.example.adblock.WhitelistEntry
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun PrivateDnsHeroCard(
    config: PrivateDnsConfig,
    health: DnsHealthState,
    onMasterToggle: (Boolean) -> Unit,
    onTestConnectivity: () -> Unit
) {
    val active = config.isProtectionActive
    val statusAccent by animateColorAsState(
        targetValue = when (health.status) {
            DnsConnectionStatus.CONNECTED -> VeyraSuccessGreen
            DnsConnectionStatus.CHECKING -> MaterialTheme.colorScheme.primary
            DnsConnectionStatus.DEGRADED, DnsConnectionStatus.OFFLINE -> VeyraWarningAmber
            DnsConnectionStatus.ERROR -> VeyraErrorRed
            DnsConnectionStatus.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "dns_status_accent"
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (active) statusAccent.copy(alpha = 0.42f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("private_dns_hero_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            statusAccent.copy(alpha = if (active) 0.14f else 0.04f),
                            MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(statusAccent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (active) Icons.Filled.GppGood else Icons.Filled.GppBad,
                            contentDescription = null,
                            tint = statusAccent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.private_dns_adblocker_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (active) {
                                health.activeProviderName
                            } else {
                                stringResource(R.string.private_dns_protection_disabled)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = active,
                        onCheckedChange = onMasterToggle,
                        modifier = Modifier.testTag("private_dns_master_switch")
                    )
                }

                // Live DNS connection status bar
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (health.isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = when (health.status) {
                                    DnsConnectionStatus.CONNECTED -> Icons.Filled.Lock
                                    DnsConnectionStatus.DEGRADED, DnsConnectionStatus.OFFLINE -> Icons.Filled.WarningAmber
                                    DnsConnectionStatus.ERROR -> Icons.Filled.ErrorOutline
                                    else -> Icons.Filled.Dns
                                },
                                contentDescription = null,
                                tint = statusAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = health.status.label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = statusAccent,
                                    modifier = Modifier.testTag("private_dns_status_label")
                                )
                                if (health.networkTypeLabel.isNotBlank()) {
                                    Text(
                                        text = "• ${health.networkTypeLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = health.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (active) {
                            OutlinedButton(
                                onClick = onTestConnectivity,
                                enabled = !health.isTesting,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("private_dns_test_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NetworkCheck,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.private_dns_test_action))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProtectionStatsCard(
    stats: ProtectionStats,
    isProtectionActive: Boolean,
    onResetStats: () -> Unit
) {
    val numberFmt = NumberFormat.getIntegerInstance(Locale.getDefault())

    PrivateDnsSectionCard(
        title = stringResource(R.string.private_dns_stats_section),
        trailingAction = {
            if (stats.totalBlocked > 0L) {
                TextButton(
                    onClick = onResetStats,
                    modifier = Modifier.testTag("private_dns_reset_stats_button")
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset")
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatMetricTile(
                    label = stringResource(R.string.private_dns_stat_ads),
                    value = numberFmt.format(stats.adsBlocked),
                    icon = Icons.Filled.Block,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("stat_ads_blocked")
                )
                StatMetricTile(
                    label = stringResource(R.string.private_dns_stat_trackers),
                    value = numberFmt.format(stats.trackersBlocked),
                    icon = Icons.Filled.Shield,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("stat_trackers_blocked")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatMetricTile(
                    label = stringResource(R.string.private_dns_stat_malicious),
                    value = numberFmt.format(stats.maliciousBlocked),
                    icon = Icons.Filled.Security,
                    tint = VeyraErrorRed,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("stat_malicious_blocked")
                )
                StatMetricTile(
                    label = stringResource(R.string.private_dns_stat_total),
                    value = numberFmt.format(stats.totalBlocked),
                    icon = Icons.Filled.VerifiedUser,
                    tint = VeyraSuccessGreen,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("stat_total_blocked")
                )
            }

            if (stats.lastBlockedDomain.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Block,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Latest blocked: ${stats.lastBlockedDomain}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Text(
                    text = if (isProtectionActive) {
                        stringResource(R.string.private_dns_stats_empty_active)
                    } else {
                        stringResource(R.string.private_dns_stats_empty_off)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StatMetricTile(
    label: String,
    value: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = JetBrainsMonoFamily
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun PrivateDnsModeConfigCard(
    config: PrivateDnsConfig,
    customInput: String,
    customInputError: String?,
    isTesting: Boolean,
    onModeSelected: (PrivateDnsMode) -> Unit,
    onPresetSelected: (DnsProviderPreset) -> Unit,
    onCustomInputChanged: (String) -> Unit,
    onSaveCustomProvider: () -> Unit,
    onTestCustomProvider: () -> Unit
) {
    PrivateDnsSectionCard(title = stringResource(R.string.private_dns_mode_section)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            PrivateDnsMode.entries.forEachIndexed { index, mode ->
                val selected = config.mode == mode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { onModeSelected(mode) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("private_dns_mode_${mode.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { onModeSelected(mode) }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = mode.displayName,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = mode.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (index < PrivateDnsMode.entries.lastIndex) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            // Custom DNS Provider Configuration Panel
            AnimatedVisibility(
                visible = config.mode == PrivateDnsMode.CUSTOM,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = stringResource(R.string.private_dns_presets_label),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DnsProviderPreset.entries.forEach { preset ->
                            val isSelected = config.customProviderInput.equals(preset.dohUrl, ignoreCase = true) ||
                                (config.customProviderInput.isBlank() && config.selectedPreset == preset)
                            FilterChip(
                                selected = isSelected,
                                onClick = { onPresetSelected(preset) },
                                label = { Text(preset.displayName) },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.testTag("dns_preset_${preset.name.lowercase()}")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = customInput,
                        onValueChange = onCustomInputChanged,
                        label = { Text(stringResource(R.string.private_dns_hostname_label)) },
                        placeholder = { Text("dns.adguard-dns.com or https://…/dns-query") },
                        singleLine = true,
                        isError = !customInputError.isNullOrBlank(),
                        supportingText = {
                            Text(
                                text = customInputError
                                    ?: stringResource(R.string.private_dns_hostname_hint),
                                color = if (!customInputError.isNullOrBlank()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { onSaveCustomProvider() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("private_dns_hostname_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onTestCustomProvider,
                            enabled = !isTesting && customInput.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("private_dns_test_custom_button")
                        ) {
                            Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test DNS")
                        }
                        Button(
                            onClick = onSaveCustomProvider,
                            enabled = customInput.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("private_dns_save_custom_button")
                        ) {
                            Text("Save Provider", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProtectionCategoriesCard(
    config: PrivateDnsConfig,
    blocklist: BlocklistMetadata,
    onCategoryToggled: (BlockCategory, Boolean) -> Unit,
    onStrictDohToggled: (Boolean) -> Unit,
    onRefreshBlocklists: () -> Unit
) {
    val enabled = config.isProtectionActive
    PrivateDnsSectionCard(title = stringResource(R.string.private_dns_protection_section)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            CategoryToggleRow(
                title = "Block Advertising Domains",
                subtitle = "Stop banner, video, and pop-up ad networks before they load",
                checked = config.blockAds,
                enabled = enabled,
                testTag = "toggle_block_ads",
                onCheckedChange = { onCategoryToggled(BlockCategory.ADS, it) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
            CategoryToggleRow(
                title = "Block Tracking Domains",
                subtitle = "Prevent cross-site behavioral beacons and fingerprinting scripts",
                checked = config.blockTrackers,
                enabled = enabled,
                testTag = "toggle_block_trackers",
                onCheckedChange = { onCategoryToggled(BlockCategory.TRACKERS, it) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
            CategoryToggleRow(
                title = "Block Analytics Scripts",
                subtitle = "Filter third-party session telemetry without breaking websites",
                checked = config.blockAnalytics,
                enabled = enabled,
                testTag = "toggle_block_analytics",
                onCheckedChange = { onCategoryToggled(BlockCategory.ANALYTICS, it) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
            CategoryToggleRow(
                title = "Block Malicious Domains",
                subtitle = "Stop cryptojacking, exploit kits, and malware hosts",
                checked = config.blockMalicious,
                enabled = enabled,
                testTag = "toggle_block_malicious",
                onCheckedChange = { onCategoryToggled(BlockCategory.MALICIOUS, it) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
            CategoryToggleRow(
                title = "Block Known Phishing Domains",
                subtitle = "Guard credentials against deceptive login traps",
                checked = config.blockPhishing,
                enabled = enabled,
                testTag = "toggle_block_phishing",
                onCheckedChange = { onCategoryToggled(BlockCategory.PHISHING, it) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
            CategoryToggleRow(
                title = "Strict DoH-Only Mode",
                subtitle = "Never fall back to unencrypted network DNS if provider is unreachable",
                checked = config.strictDohOnly,
                enabled = enabled,
                testTag = "toggle_strict_doh",
                onCheckedChange = onStrictDohToggled
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))

            // Maintained Blocklists Status & Update Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = blocklist.sourceLabel,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val updatedLabel = if (blocklist.lastUpdatedAt > 0L) {
                        val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
                        "Updated ${fmt.format(Date(blocklist.lastUpdatedAt))}"
                    } else {
                        "Bundled baseline active"
                    }
                    Text(
                        text = "${NumberFormat.getIntegerInstance().format(blocklist.totalRules)} active rules • $updatedLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onRefreshBlocklists,
                    enabled = !blocklist.isUpdating,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("private_dns_update_lists_button")
                ) {
                    if (blocklist.isUpdating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (blocklist.isUpdating) "Updating…" else "Update")
                }
            }
        }
    }
}

@Composable
private fun CategoryToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
internal fun WhitelistManagementCard(
    currentSiteDomain: String?,
    currentSiteEntry: WhitelistEntry?,
    whitelist: List<WhitelistEntry>,
    whitelistInput: String,
    onWhitelistInputChanged: (String) -> Unit,
    onAddWhitelist: () -> Unit,
    onPauseCurrentSite: (String) -> Unit,
    onAllowlistCurrentSite: (String) -> Unit,
    onRemoveEntry: (String) -> Unit,
    onRestoreAllTemporary: () -> Unit
) {
    val hasTemporary = whitelist.any { it.isTemporary }

    PrivateDnsSectionCard(
        title = stringResource(R.string.private_dns_whitelist_section),
        trailingAction = {
            if (hasTemporary) {
                TextButton(
                    onClick = onRestoreAllTemporary,
                    modifier = Modifier.testTag("whitelist_restore_all_temp_button")
                ) {
                    Text("Restore Paused")
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Quick control for currently open website
            if (!currentSiteDomain.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Current site: $currentSiteDomain",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (currentSiteEntry != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (currentSiteEntry.isTemporary) {
                                        "Paused (${currentSiteEntry.remainingMinutes()}m left)"
                                    } else {
                                        "Allowlisted permanently"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VeyraWarningAmber
                                )
                                Button(
                                    onClick = { onRemoveEntry(currentSiteEntry.domain) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("whitelist_restore_current_button")
                                ) {
                                    Text("Restore Protection")
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onPauseCurrentSite(currentSiteDomain) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("whitelist_pause_current_button")
                                ) {
                                    Icon(Icons.Filled.PauseCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pause 30m", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onAllowlistCurrentSite(currentSiteDomain) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("whitelist_allow_current_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Allowlist", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Add domain input
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = whitelistInput,
                    onValueChange = onWhitelistInputChanged,
                    placeholder = { Text("Add website (e.g. example.com)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { onAddWhitelist() }),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("whitelist_domain_input")
                )
                Button(
                    onClick = onAddWhitelist,
                    enabled = whitelistInput.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .testTag("whitelist_add_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add domain to allowlist")
                }
            }

            if (whitelist.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.GppGood,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.private_dns_whitelist_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    whitelist.forEach { entry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(
                                            (if (entry.isTemporary) VeyraWarningAmber else MaterialTheme.colorScheme.primary)
                                                .copy(alpha = 0.16f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (entry.isTemporary) Icons.Filled.Timer else Icons.Filled.Language,
                                        contentDescription = null,
                                        tint = if (entry.isTemporary) VeyraWarningAmber else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.domain,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (entry.isTemporary) {
                                            "Temporary pause • ${entry.remainingMinutes()} min remaining"
                                        } else {
                                            "Always allowlisted"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (entry.isTemporary) VeyraWarningAmber else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveEntry(entry.domain) },
                                    modifier = Modifier.testTag("whitelist_remove_${entry.domain}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Restore protection for ${entry.domain}",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PrivateDnsSectionCard(
    title: String,
    trailingAction: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            trailingAction?.invoke()
        }
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            content()
        }
    }
}
